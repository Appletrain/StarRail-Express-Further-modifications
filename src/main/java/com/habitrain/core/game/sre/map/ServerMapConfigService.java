package com.habitrain.core.game.sre.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.config.MapVoteEntry;
import com.habitrain.core.config.ModeMapVoteSettings;
import com.habitrain.core.game.sre.config.SREIntegration;
import com.habitrain.core.network.ServerMapConfigPackets;
import com.habitrain.core.network.ServerMapConfigPackets.ListRequest;
import com.habitrain.core.network.ServerMapConfigPackets.ListSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.MapSummary;
import com.habitrain.core.network.ServerMapConfigPackets.ReadRequest;
import com.habitrain.core.network.ServerMapConfigPackets.ReadSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.SaveRequest;
import com.habitrain.core.network.ServerMapConfigPackets.SaveResult;
import com.habitrain.core.network.ServerMapConfigPackets.Status;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.game.MapContentVersion;
import io.wifi.starrailexpress.game.MapManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Server-authoritative manager for reading and updating upstream {@code <world>/train_maps/<mapId>.json}
 * map configurations.
 *
 * <p>Permission policy:
 * <ul>
 *   <li>Unified with the backpack map-settings / voting suite: OP2 (or singleplayer host) AND
 *       dedicated-server map-gate / full-menu-gate authorization when enabled.</li>
 *   <li>During an active match, saves persist atomically to disk and invalidate map caches without
 *       hot-reloading the live {@link AreasWorldComponent}.</li>
 * </ul></p>
 */
public final class ServerMapConfigService {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|ServerMapConfigService");
    private static final long MAX_DISK_JSON_BYTES = 8L * 1024L * 1024L;
    private static final Object FILE_IO_LOCK = new Object();

    private ServerMapConfigService() {}

    public static boolean canRead(boolean hasOp2, boolean singleplayerOwner) {
        return hasOp2 || singleplayerOwner;
    }

    public static boolean canWrite(boolean hasOp3, boolean singleplayerOwner) {
        return hasOp3 || singleplayerOwner;
    }

    /**
     * Unified permission predicate for server map configuration read &amp; write:
     * singleplayer owner is always permitted; otherwise requires OP2 and (on dedicated servers)
     * passing either the full Mod Menu gate or the backpack map-settings gate.
     */
    public static boolean canAccessMapConfig(
            boolean hasOp2,
            boolean singleplayerOwner,
            boolean dedicatedServer,
            boolean menuGateEnabled,
            boolean menuGateAllowed,
            boolean mapGateEnabled,
            boolean mapGateAllowed) {
        if (singleplayerOwner) {
            return true;
        }
        if (!hasOp2) {
            return false;
        }
        if (!dedicatedServer) {
            return true;
        }
        boolean fullMenuOk = !menuGateEnabled || menuGateAllowed;
        boolean mapGateOk = !mapGateEnabled || menuGateAllowed || mapGateAllowed;
        return fullMenuOk || mapGateOk;
    }

    private static boolean canPlayerAccess(MinecraftServer server, ServerPlayer player) {
        boolean owner = isSingleplayerOwner(server, player);
        return canAccessMapConfig(
                player.hasPermissions(2),
                owner,
                server != null && server.isDedicatedServer(),
                com.habitrain.core.config.MenuGateService.isEnabled(),
                com.habitrain.core.config.MenuGateService.isAllowed(player),
                com.habitrain.core.config.MenuGateService.isMapGateEnabled(),
                com.habitrain.core.config.MenuGateService.isMapAllowed(player));
    }

    private static String deniedReason(ServerPlayer player) {
        if (!player.hasPermissions(2)) {
            return "访问和修改服务器地图配置需要 OP2 权限";
        }
        return "访问和修改服务器地图配置需要地图设置权限（请在权限设置页或使用 /habi_api mapgate 授权）";
    }

    private static boolean isSingleplayerOwner(MinecraftServer server, ServerPlayer player) {
        return server != null && player != null && !server.isDedicatedServer()
                && server.isSingleplayerOwner(player.getGameProfile());
    }

    public static ListSnapshot handleList(MinecraftServer server, ServerPlayer player, ListRequest request) {
        UUID reqId = request.requestId();
        boolean permitted = canPlayerAccess(server, player);
        if (!permitted) {
            return new ListSnapshot(reqId, Status.DENIED, List.of(), "", false, false,
                    deniedReason(player));
        }
        ServerLevel level = resolveTargetLevel(server, player);
        if (level == null) {
            return new ListSnapshot(reqId, Status.FAILED, List.of(), "", false, true,
                    "当前服务器世界未就绪");
        }
        Path worldRoot = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        String currentMapId = resolveCurrentMapId(level);
        boolean matchRunning = isMatchRunning(level);
        List<MapSummary> maps = listMapsOnDisk(worldRoot, currentMapId, mapId -> resolveDisplayName(level, mapId));
        return new ListSnapshot(reqId, Status.OK, maps, currentMapId, matchRunning, true, "");
    }

    public static ReadSnapshot handleRead(MinecraftServer server, ServerPlayer player, ReadRequest request) {
        UUID reqId = request.requestId();
        boolean permitted = canPlayerAccess(server, player);
        if (!permitted) {
            return new ReadSnapshot(reqId, Status.DENIED, safeTrim(request.mapId()), "", "",
                    false, false, false, deniedReason(player));
        }
        ServerLevel level = resolveTargetLevel(server, player);
        if (level == null) {
            return new ReadSnapshot(reqId, Status.FAILED, safeTrim(request.mapId()), "", "",
                    false, false, true, "当前服务器世界未就绪");
        }
        Path worldRoot = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        String currentMapId = resolveCurrentMapId(level);
        boolean matchRunning = isMatchRunning(level);
        return readMapFromDisk(worldRoot, request.mapId(), currentMapId, matchRunning, true, reqId);
    }

    public static SaveResult handleSave(MinecraftServer server, ServerPlayer player, SaveRequest request) {
        UUID reqId = request.requestId();
        boolean permitted = canPlayerAccess(server, player);
        ServerLevel level = resolveTargetLevel(server, player);
        if (!permitted) {
            return new SaveResult(reqId, Status.DENIED, safeTrim(request.mapId()), "",
                    false, level != null && isMatchRunning(level), deniedReason(player));
        }
        if (level == null) {
            return new SaveResult(reqId, Status.FAILED, safeTrim(request.mapId()), "",
                    false, false, "当前服务器世界未就绪");
        }
        Path worldRoot = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        String currentMapId = resolveCurrentMapId(level);
        boolean matchRunning = isMatchRunning(level);
        String normalizedId = normalizeAndValidateMapId(request.mapId());
        boolean currentLoaded = normalizedId != null && normalizedId.equals(currentMapId);

        SaveResult result = saveMapToDisk(
                worldRoot,
                request.mapId(),
                request.baseHash(),
                request.configJson(),
                true,
                currentLoaded,
                matchRunning,
                reqId,
                () -> {
                    if (normalizedId != null) {
                        MapContentVersion.markMapEdited(level, normalizedId);
                    }
                },
                () -> normalizedId != null && MapManager.loadMap(level, normalizedId)
        );
        if (result.status() == Status.SAVED_RELOADED || result.status() == Status.SAVED_DEFERRED) {
            LOGGER.info("Player {} saved server map config '{}' (reloaded={}, matchRunning={})",
                    player.getName().getString(), result.mapId(), result.reloaded(), result.matchRunning());
        }
        return result;
    }

    static List<MapSummary> listMapsOnDisk(Path worldRoot, String currentMapId,
                                           Function<String, String> displayNameResolver) {
        Path mapsDir = worldRoot.resolve("train_maps").toAbsolutePath().normalize();
        List<String> ids = new ArrayList<>();
        if (Files.isDirectory(mapsDir)) {
            collectMapIds(mapsDir, mapsDir, ids);
        }
        String normalizedCurrent = normalizeAndValidateMapId(currentMapId);
        ids.sort(Comparator.<String>comparingInt(id -> id.equals(normalizedCurrent) ? 0 : 1)
                .thenComparing(String::compareToIgnoreCase));
        List<MapSummary> out = new ArrayList<>(ids.size());
        for (String id : ids) {
            String displayName = "";
            if (displayNameResolver != null) {
                try {
                    String resolved = displayNameResolver.apply(id);
                    if (resolved != null && !resolved.isBlank()) displayName = resolved.trim();
                } catch (Throwable ignored) {}
            }
            if (displayName.length() > ServerMapConfigPackets.MAX_DISPLAY_NAME_LENGTH) {
                displayName = displayName.substring(0, ServerMapConfigPackets.MAX_DISPLAY_NAME_LENGTH);
            }
            out.add(new MapSummary(id, displayName, id.equals(normalizedCurrent)));
            if (out.size() >= ServerMapConfigPackets.MAX_MAP_LIST) break;
        }
        return out;
    }

    static ReadSnapshot readMapFromDisk(Path worldRoot, String rawMapId, String currentMapId,
                                        boolean matchRunning, boolean canEdit, UUID requestId) {
        String normalizedId = normalizeAndValidateMapId(rawMapId);
        if (normalizedId == null) {
            return new ReadSnapshot(requestId, Status.INVALID, safeTrim(rawMapId), "", "",
                    false, matchRunning, canEdit, "地图 ID 格式无效");
        }
        Path target = resolveSafeMapFile(worldRoot, normalizedId);
        if (target == null || !Files.isRegularFile(target)) {
            return new ReadSnapshot(requestId, Status.NOT_FOUND, normalizedId, "", "",
                    normalizedId.equals(normalizeAndValidateMapId(currentMapId)),
                    matchRunning, canEdit, "未找到地图配置文件：train_maps/" + normalizedId + ".json");
        }
        boolean currentLoaded = normalizedId.equals(normalizeAndValidateMapId(currentMapId));
        synchronized (FILE_IO_LOCK) {
            try {
                long size = Files.size(target);
                if (size > MAX_DISK_JSON_BYTES) {
                    return new ReadSnapshot(requestId, Status.FAILED, normalizedId, "", "",
                            currentLoaded, matchRunning, canEdit, "地图配置文件体积超过 8 MiB 上限");
                }
                byte[] bytes = Files.readAllBytes(target);
                String hash = sha256Hex(bytes);
                String rawJson = new String(bytes, StandardCharsets.UTF_8);
                ServerMapConfigModel model = ServerMapConfigModel.fromJsonString(rawJson);
                String canonical = model.toCanonicalJsonString();
                if (canonical.getBytes(StandardCharsets.UTF_8).length > ServerMapConfigPackets.MAX_JSON_BYTES
                        || canonical.length() > ServerMapConfigPackets.MAX_JSON_LENGTH) {
                    return new ReadSnapshot(requestId, Status.FAILED, normalizedId, hash, "",
                            currentLoaded, matchRunning, canEdit, "地图配置体积超出同步协议预算");
                }
                return new ReadSnapshot(requestId, Status.OK, normalizedId, hash, canonical,
                        currentLoaded, matchRunning, canEdit, "");
            } catch (Exception e) {
                LOGGER.warn("Failed reading map config '{}'", normalizedId, e);
                return new ReadSnapshot(requestId, Status.FAILED, normalizedId, "", "",
                        currentLoaded, matchRunning, canEdit,
                        "读取地图配置失败：" + safeMessage(e));
            }
        }
    }

    static SaveResult saveMapToDisk(Path worldRoot, String rawMapId, String baseHash, String configJson,
                                    boolean allowWrite, boolean currentLoaded, boolean matchRunning,
                                    UUID requestId, Runnable onWrittenMarkEdited, BooleanSupplier onHotReload) {
        if (!allowWrite) {
            return new SaveResult(requestId, Status.DENIED, safeTrim(rawMapId), "",
                    false, matchRunning, "修改服务器地图配置需要 OP2 及地图设置权限");
        }
        String normalizedId = normalizeAndValidateMapId(rawMapId);
        if (normalizedId == null) {
            return new SaveResult(requestId, Status.INVALID, safeTrim(rawMapId), "",
                    false, matchRunning, "地图 ID 格式无效");
        }
        Path target = resolveSafeMapFile(worldRoot, normalizedId);
        if (target == null || !Files.isRegularFile(target)) {
            return new SaveResult(requestId, Status.NOT_FOUND, normalizedId, "",
                    false, matchRunning, "未找到地图配置文件：train_maps/" + normalizedId + ".json");
        }

        ServerMapConfigModel model;
        try {
            model = ServerMapConfigModel.fromJsonString(configJson);
        } catch (Exception e) {
            return new SaveResult(requestId, Status.INVALID, normalizedId, "",
                    false, matchRunning, "地图配置 JSON 格式无效：" + safeMessage(e));
        }
        String validationError = model.validate();
        if (validationError != null) {
            return new SaveResult(requestId, Status.INVALID, normalizedId, "",
                    false, matchRunning, validationError);
        }

        String newHash;
        synchronized (FILE_IO_LOCK) {
            try {
                byte[] existingBytes = Files.readAllBytes(target);
                String diskHash = sha256Hex(existingBytes);
                if (baseHash != null && !baseHash.isBlank() && !diskHash.equals(baseHash)) {
                    return new SaveResult(requestId, Status.CONFLICT, normalizedId, diskHash,
                            false, matchRunning, "该地图配置已被其他管理员或文件修改，请刷新后重试");
                }
                JsonObject existingRoot = null;
                try {
                    JsonElement parsed = JsonParser.parseString(new String(existingBytes, StandardCharsets.UTF_8));
                    if (parsed != null && parsed.isJsonObject()) {
                        existingRoot = parsed.getAsJsonObject();
                    }
                } catch (Exception ignored) {
                    existingRoot = new JsonObject();
                }

                String pretty = model.toPrettyMergedJson(existingRoot);
                byte[] outputBytes = pretty.getBytes(StandardCharsets.UTF_8);
                Path tmp = target.resolveSibling(target.getFileName() + ".habitrain." + UUID.randomUUID() + ".tmp");
                try {
                    Files.write(tmp, outputBytes);
                    atomicMove(tmp, target);
                } finally {
                    try {
                        Files.deleteIfExists(tmp);
                    } catch (IOException ignored) {}
                }
                newHash = sha256Hex(outputBytes);
            } catch (Exception e) {
                LOGGER.error("Failed writing server map config '{}'", normalizedId, e);
                return new SaveResult(requestId, Status.FAILED, normalizedId, "",
                        false, matchRunning, "写入地图配置失败：" + safeMessage(e));
            }
        }

        if (onWrittenMarkEdited != null) {
            try {
                onWrittenMarkEdited.run();
            } catch (Throwable t) {
                LOGGER.warn("Failed marking map '{}' edited after save", normalizedId, t);
            }
        }

        if (currentLoaded && !matchRunning && onHotReload != null) {
            boolean reloaded = false;
            try {
                reloaded = onHotReload.getAsBoolean();
            } catch (Throwable t) {
                LOGGER.warn("Hot reload failed for map '{}' after save", normalizedId, t);
            }
            if (reloaded) {
                return new SaveResult(requestId, Status.SAVED_RELOADED, normalizedId, newHash,
                        true, false, "已保存并热重载当前地图配置：" + normalizedId);
            }
            return new SaveResult(requestId, Status.SAVED_DEFERRED, normalizedId, newHash,
                    false, false, "已写入地图文件，但热重载失败，将在下次切图时生效");
        }
        if (currentLoaded && matchRunning) {
            return new SaveResult(requestId, Status.SAVED_DEFERRED, normalizedId, newHash,
                    false, true, "已写入地图文件；当前对局进行中，不立即重载，将在下局或切图时生效");
        }
        return new SaveResult(requestId, Status.SAVED_DEFERRED, normalizedId, newHash,
                false, matchRunning, "已保存地图配置，下次载入该地图时生效");
    }

    public static String normalizeAndValidateMapId(String raw) {
        if (raw == null) return null;
        String value = raw.trim().replace('\\', '/');
        if (value.endsWith(".json")) {
            value = value.substring(0, value.length() - 5);
        }
        if (value.isBlank() || value.length() > ServerMapConfigPackets.MAX_MAP_ID_LENGTH
                || value.startsWith("/") || value.endsWith("/")) {
            return null;
        }
        for (String segment : value.split("/", -1)) {
            if (segment.isBlank() || ".".equals(segment) || "..".equals(segment) || segment.contains(":")) {
                return null;
            }
        }
        if (SREIntegration.isReservedMapId(value)) {
            return null;
        }
        try {
            Path rel = Path.of(value).normalize();
            if (rel.isAbsolute() || rel.getNameCount() == 0) return null;
            String normalized = rel.toString().replace('\\', '/');
            for (String segment : normalized.split("/", -1)) {
                if (segment.isBlank() || ".".equals(segment) || "..".equals(segment) || segment.contains(":")) {
                    return null;
                }
            }
            return SREIntegration.isReservedMapId(normalized) ? null : normalized;
        } catch (Exception ignored) {
            return null;
        }
    }

    static Path resolveSafeMapFile(Path worldRoot, String normalizedMapId) {
        if (worldRoot == null || normalizedMapId == null) return null;
        Path mapsDir = worldRoot.resolve("train_maps").toAbsolutePath().normalize();
        Path candidate = mapsDir.resolve(normalizedMapId + ".json").normalize();
        return candidate.startsWith(mapsDir) ? candidate : null;
    }

    private static void collectMapIds(Path root, Path dir, List<String> out) {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (Files.isDirectory(entry)) {
                    String relDir = root.relativize(entry).toString().replace('\\', '/');
                    if (!SREIntegration.isReservedMapId(relDir)) {
                        collectMapIds(root, entry, out);
                    }
                } else if (Files.isRegularFile(entry)
                        && entry.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
                    String rel = root.relativize(entry).toString().replace('\\', '/');
                    String normalized = normalizeAndValidateMapId(rel);
                    if (normalized != null) {
                        out.add(normalized);
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Failed scanning train_maps directory {}", dir, e);
        }
    }

    private static ServerLevel resolveTargetLevel(MinecraftServer server, ServerPlayer player) {
        if (player != null && player.serverLevel() != null) return player.serverLevel();
        return server != null ? server.overworld() : null;
    }

    private static String resolveCurrentMapId(ServerLevel level) {
        try {
            AreasWorldComponent areas = AreasWorldComponent.KEY.get(level);
            if (areas != null && areas.mapName != null && !areas.mapName.isBlank()) {
                String normalized = normalizeAndValidateMapId(areas.mapName);
                return normalized == null ? "" : normalized;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static boolean isMatchRunning(ServerLevel level) {
        try {
            SREGameWorldComponent game = SREGameWorldComponent.KEY.get(level);
            return game != null && game.isRunning();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String resolveDisplayName(ServerLevel level, String mapId) {
        try {
            ModeMapVoteSettings vote = ConfigManager.getInstance().getModeMapVoteSettings();
            if (vote != null && vote.maps != null) {
                MapVoteEntry entry = vote.maps.get(mapId);
                if (entry != null && entry.displayName != null && !entry.displayName.isBlank()) {
                    return entry.displayName.trim();
                }
            }
        } catch (Throwable ignored) {}
        try {
            String upstream = MapManager.getVoteMapName(level, mapId);
            if (upstream != null && !upstream.isBlank() && !upstream.equals(mapId)) {
                return upstream.trim();
            }
        } catch (Throwable ignored) {}
        return "";
    }

    static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void atomicMove(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeMessage(Throwable t) {
        String msg = t == null ? "" : t.getMessage();
        return (msg == null || msg.isBlank()) ? (t == null ? "未知错误" : t.getClass().getSimpleName()) : msg;
    }
}
