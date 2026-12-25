package com.habitrain.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.habitrain.core.persist.AtomicJsonFiles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Mod 菜单访问门控（服务端权威）。
 *
 * <p>在专用服务器上默认启用：未授权玩家打开受门控的 Mod 菜单页面时，客户端会用
 * 「当前为未授权的访问」覆盖层锁住整屏且无法修改数据，服务端 C2S 校验也会拒绝其
 * 配置保存请求。仅 OP 4 且非玩家（服务器后台控制台/命令方块等）可通过
 * {@code /habi_api menugate} 开关门控并维护允许访问的玩家列表。</p>
 *
 * <p>单机 / 局域网（非专用服务器）不生效：客户端直接放行，服务端 C2S 校验也跳过。</p>
 *
 * <p>状态持久化到独立文件 {@code config/habitrain_menu_gate.json}，不随主配置 JSON
 * 下发，避免被 OP 客户端经 C2S 覆盖，也不污染客户端本地配置盘。</p>
 */
public final class MenuGateService {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|MenuGateService");
    private static final String FILE_NAME = "habitrain_menu_gate.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Object LOCK = new Object();
    private static final List<AllowedPlayer> ALLOWED = new ArrayList<>();
    private static final List<AllowedPlayer> MAP_ALLOWED = new ArrayList<>();
    private static volatile boolean enabled = true;
    private static volatile boolean mapGateEnabled = true;
    /** 已成功从盘加载或成功写入过；坏档时据此保留内存中的上一份好配置。 */
    private static volatile boolean appliedFromDisk = false;
    private static volatile @Nullable Path fileOverride;
    private static @Nullable Path lastLoadedPath;
    private static long lastLoadedMtime = Long.MIN_VALUE;
    private static long lastLoadedSize = -1L;

    private MenuGateService() {}

    /** 允许访问的玩家条目：双方都有 UUID 时只比 UUID，避免同名/改名绕过。 */
    public static final class AllowedPlayer {
        private volatile String name;
        private volatile String uuid;

        public AllowedPlayer(String name, String uuid) {
            this.name = name == null ? "" : name;
            this.uuid = uuid == null ? "" : uuid;
        }

        public String getName() { return name; }

        public String getUuid() { return uuid; }
    }

    /** 权限配置一致性只读快照（用于管理端同步与原子读取）。 */
    public record GateSnapshot(
            boolean enabled,
            boolean mapGateEnabled,
            List<AllowedPlayer> allowed,
            List<AllowedPlayer> mapAllowed
    ) {}

    /** 测试注入落盘路径，并复位内存状态。生产路径仍读 Fabric config 目录。 */
    public static void setFileForTests(@Nullable Path path) {
        synchronized (LOCK) {
            fileOverride = path;
            ALLOWED.clear();
            MAP_ALLOWED.clear();
            enabled = true;
            mapGateEnabled = true;
            appliedFromDisk = false;
            lastLoadedPath = null;
            lastLoadedMtime = Long.MIN_VALUE;
            lastLoadedSize = -1L;
        }
    }

    static Path file() {
        Path override = fileOverride;
        if (override != null) {
            return override;
        }
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    /** Skips redundant re-parsing on SERVER_STARTED when the file stamp matches the last load/save. */
    public static void loadIfChanged() {
        synchronized (LOCK) {
            if (appliedFromDisk && isFileStampUnchanged(file())) {
                return;
            }
        }
        load();
    }

    private static boolean isFileStampUnchanged(Path path) {
        if (lastLoadedPath == null || !lastLoadedPath.equals(path)) return false;
        try {
            if (!java.nio.file.Files.isRegularFile(path)) return false;
            return java.nio.file.Files.getLastModifiedTime(path).toMillis() == lastLoadedMtime
                    && java.nio.file.Files.size(path) == lastLoadedSize;
        } catch (java.io.IOException ignored) {
            return false;
        }
    }

    private static void recordFileStamp(Path path) {
        try {
            if (java.nio.file.Files.isRegularFile(path)) {
                lastLoadedPath = path;
                lastLoadedMtime = java.nio.file.Files.getLastModifiedTime(path).toMillis();
                lastLoadedSize = java.nio.file.Files.size(path);
                return;
            }
        } catch (java.io.IOException ignored) {
        }
        lastLoadedPath = null;
        lastLoadedMtime = Long.MIN_VALUE;
        lastLoadedSize = -1L;
    }

    public static void load() {
        synchronized (LOCK) {
            Path path = file();
            AtomicJsonFiles.JsonLoad<JsonObject> loaded = AtomicJsonFiles.readJsonValidated(
                    path, JsonObject.class, GSON, MenuGateService::parseValidated);
            if (loaded.ok()) {
                ParsedGate parsed = parseValidated(loaded.value());
                applyParsed(parsed);
                appliedFromDisk = true;
                if (loaded.usedBackup()) {
                    save();
                } else {
                    recordFileStamp(path);
                }
                LOGGER.info("已加载 Mod 菜单门控: enabled={}, 允许 {} 人; mapGateEnabled={}, 地图白名单 {} 人",
                        enabled, ALLOWED.size(), mapGateEnabled, MAP_ALLOWED.size());
                return;
            }
            if (loaded.isMissing()) {
                if (!appliedFromDisk) {
                    enabled = true;
                    mapGateEnabled = true;
                    ALLOWED.clear();
                    MAP_ALLOWED.clear();
                }
                if (save()) {
                    LOGGER.info("已写入默认 Mod 菜单门控: enabled={}, 允许 {} 人; mapGateEnabled={}, 地图白名单 {} 人",
                            enabled, ALLOWED.size(), mapGateEnabled, MAP_ALLOWED.size());
                }
                return;
            }
            LOGGER.error("加载 Mod 菜单门控失败（配置已隔离），不覆盖允许列表");
            if (!appliedFromDisk) {
                enabled = true;
                mapGateEnabled = true;
                ALLOWED.clear();
                MAP_ALLOWED.clear();
            }
        }
    }

    public static boolean save() {
        synchronized (LOCK) {
            Path path = file();
            JsonObject root = toJson();
            boolean ok = AtomicJsonFiles.writeJson(path, root, GSON, true);
            if (!ok) {
                LOGGER.error("保存 Mod 菜单门控失败");
                return false;
            }
            appliedFromDisk = true;
            recordFileStamp(path);
            return true;
        }
    }

    public static GateSnapshot snapshot() {
        synchronized (LOCK) {
            return new GateSnapshot(enabled, mapGateEnabled, copyList(ALLOWED), copyList(MAP_ALLOWED));
        }
    }

    public static boolean isEnabled() { return enabled; }

    public static boolean isMapGateEnabled() { return mapGateEnabled; }

    /**
     * Dedicated + gate enabled + player not allowed → blocked.
     * Null player, non-dedicated, or gate disabled → not blocked; unresolved server → blocked
     * (lottery {@code MenuGateServerBridge} semantics).
     */
    public static boolean isBlocked(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = resolveServer(player);
        return server == null || isBlockedOnDedicated(server.isDedicatedServer(), isAllowed(player));
    }

    /** Same blocking predicate without Minecraft dedicated-server objects. */
    static boolean isBlockedOnDedicated(boolean dedicatedServer, boolean allowed) {
        if (!dedicatedServer || !enabled) {
            return false;
        }
        return !allowed;
    }

    /**
     * 背包地图设置（含投票/按人数抽图/预览图/服务器地图配置）门控判定：
     * 专用服且 {@code mapGateEnabled} 开启时，要求玩家位于完整菜单白名单或地图独立白名单中。
     * 非专用服（单机/局域网）、地图门控关闭、或玩家为 {@code null} 时不拦截；无法解析服务端时保守拦截。
     */
    public static boolean isMapBlocked(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = resolveServer(player);
        return server == null || isMapBlockedOnDedicated(server.isDedicatedServer(), mapGateEnabled, isMapAllowed(player));
    }

    /** Same map-gate blocking predicate without Minecraft dedicated-server objects. */
    public static boolean isMapBlockedOnDedicated(boolean dedicatedServer, boolean mapGateOn, boolean effectiveMapAllowed) {
        if (!dedicatedServer || !mapGateOn) {
            return false;
        }
        return !effectiveMapAllowed;
    }

    /**
     * 权限管理页面及游戏内地图门控命令的执行权校验：
     * 单机房主直接放行；联机/专用服务器必须同时满足 OP3+ 且通过整体 Mod 菜单门控授权。
     */
    public static boolean canManagePermissions(@Nullable MinecraftServer server, @Nullable ServerPlayer player) {
        if (server == null || player == null) {
            return false;
        }
        boolean singleplayerOwner = !server.isDedicatedServer()
                && server.isSingleplayerOwner(player.getGameProfile());
        return canManagePermissions(
                player.hasPermissions(3),
                singleplayerOwner,
                server.isDedicatedServer(),
                enabled,
                isAllowed(player));
    }

    /** Pure predicate for permission-management authorization (OP3+ & full menu gate, or singleplayer owner). */
    public static boolean canManagePermissions(
            boolean hasOp3,
            boolean singleplayerOwner,
            boolean dedicatedServer,
            boolean fullGateEnabled,
            boolean fullGateAllowed) {
        if (singleplayerOwner) {
            return true;
        }
        if (!hasOp3) {
            return false;
        }
        return !dedicatedServer || !fullGateEnabled || fullGateAllowed;
    }

    private static @Nullable MinecraftServer resolveServer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null && player.level() != null) {
            server = player.level().getServer();
        }
        return server;
    }

    public static boolean setEnabled(boolean value) {
        synchronized (LOCK) {
            if (enabled == value) {
                return true;
            }
            boolean previous = enabled;
            enabled = value;
            if (save()) {
                return true;
            }
            enabled = previous;
            return false;
        }
    }

    /**
     * 开启整体门控并原子确保给定操作者位于完整白名单中（防止管理员在图形页开启门控时把自己反锁）。
     * 写盘失败时完整回滚开关与白名单。
     */
    public static boolean enableWithOperator(@Nullable String operatorName, @Nullable String operatorUuid) {
        synchronized (LOCK) {
            boolean previousEnabled = enabled;
            List<AllowedPlayer> previousAllowed = copyList(ALLOWED);
            if (operatorUuid != null && !operatorUuid.isBlank()) {
                UUID parsed = parseUuid(operatorUuid);
                if (parsed != null && !containsPlayer(ALLOWED, parsed, operatorName)) {
                    String safeName = (operatorName == null || operatorName.isBlank())
                            ? parsed.toString() : operatorName.trim();
                    ALLOWED.add(new AllowedPlayer(safeName, parsed.toString()));
                }
            }
            enabled = true;
            if (save()) {
                return true;
            }
            enabled = previousEnabled;
            ALLOWED.clear();
            ALLOWED.addAll(previousAllowed);
            return false;
        }
    }

    public static boolean setMapGateEnabled(boolean value) {
        synchronized (LOCK) {
            if (mapGateEnabled == value) {
                return true;
            }
            boolean previous = mapGateEnabled;
            mapGateEnabled = value;
            if (save()) {
                return true;
            }
            mapGateEnabled = previous;
            return false;
        }
    }

    public static boolean isAllowed(ServerPlayer player) {
        return player != null && isAllowed(player.getUUID(), player.getGameProfile().getName());
    }

    public static boolean isAllowed(UUID uuid, String name) {
        synchronized (LOCK) {
            return containsPlayer(ALLOWED, uuid, name);
        }
    }

    /** 纯查询：玩家是否位于独立地图白名单（不含完整菜单白名单继承）。 */
    public static boolean isInMapAllowed(ServerPlayer player) {
        return player != null && isInMapAllowed(player.getUUID(), player.getGameProfile().getName());
    }

    /** 纯查询：玩家是否位于独立地图白名单（不含完整菜单白名单继承）。 */
    public static boolean isInMapAllowed(UUID uuid, String name) {
        synchronized (LOCK) {
            return containsPlayer(MAP_ALLOWED, uuid, name);
        }
    }

    /** 有效地图权限名单查询：已在完整菜单白名单中的玩家自动拥有地图权限。 */
    public static boolean isMapAllowed(ServerPlayer player) {
        return player != null && isMapAllowed(player.getUUID(), player.getGameProfile().getName());
    }

    /** 有效地图权限名单查询：已在完整菜单白名单中的玩家自动拥有地图权限。 */
    public static boolean isMapAllowed(UUID uuid, String name) {
        synchronized (LOCK) {
            return containsPlayer(ALLOWED, uuid, name) || containsPlayer(MAP_ALLOWED, uuid, name);
        }
    }

    public static List<AllowedPlayer> getAllowed() {
        synchronized (LOCK) {
            return List.copyOf(ALLOWED);
        }
    }

    public static List<AllowedPlayer> getMapAllowed() {
        synchronized (LOCK) {
            return List.copyOf(MAP_ALLOWED);
        }
    }

    /**
     * 添加允许访问完整 Mod 菜单的玩家。必须带可解析 UUID；空 UUID 一律拒绝。
     * 已存在（同 UUID 或旧档无 UUID 的同名条目）时仅补齐信息并保存，返回 false；
     * 新增且落盘成功返回 true。保存失败会回滚内存变更。
     */
    public static boolean add(String name, String uuid) {
        return addToList(ALLOWED, name, uuid);
    }

    /**
     * 添加允许从背包打开地图设置的玩家。必须带可解析 UUID；空 UUID 一律拒绝。
     * 已存在时仅补齐信息并返回 false；新增且落盘成功返回 true。保存失败会回滚内存变更。
     */
    public static boolean addMapAllowed(String name, String uuid) {
        return addToList(MAP_ALLOWED, name, uuid);
    }

    /** 按名字（忽略大小写）移除完整菜单白名单成员，返回是否移除成功。 */
    public static boolean removeByName(String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        return removeMatching(ALLOWED, ap -> ap.name.equalsIgnoreCase(trimmed));
    }

    /** 按 UUID 移除完整菜单白名单成员，返回是否移除成功。 */
    public static boolean removeByUuid(UUID uuid) {
        if (uuid == null) return false;
        String us = uuid.toString();
        return removeMatching(ALLOWED, ap -> ap.uuid.equalsIgnoreCase(us));
    }

    /** 命令入口：名字或 UUID 均可；返回是否从完整菜单白名单移除成功。 */
    public static boolean remove(String nameOrUuid) {
        return removeFromList(ALLOWED, nameOrUuid);
    }

    /** 按名字（忽略大小写）移除地图白名单成员，返回是否移除成功。 */
    public static boolean removeMapAllowedByName(String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        return removeMatching(MAP_ALLOWED, ap -> ap.name.equalsIgnoreCase(trimmed));
    }

    /** 按 UUID 移除地图白名单成员，返回是否移除成功。 */
    public static boolean removeMapAllowedByUuid(UUID uuid) {
        if (uuid == null) return false;
        String us = uuid.toString();
        return removeMatching(MAP_ALLOWED, ap -> ap.uuid.equalsIgnoreCase(us));
    }

    /** 命令入口：名字或 UUID 均可；返回是否从地图白名单移除成功。 */
    public static boolean removeMapAllowed(String nameOrUuid) {
        return removeFromList(MAP_ALLOWED, nameOrUuid);
    }

    public static @Nullable UUID parseUuid(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean containsPlayer(List<AllowedPlayer> list, UUID uuid, String name) {
        String us = uuid == null ? "" : uuid.toString();
        for (AllowedPlayer ap : list) {
            boolean apHasUuid = ap.uuid != null && !ap.uuid.isEmpty();
            boolean usHasUuid = !us.isEmpty();
            if (apHasUuid && usHasUuid) {
                // 双方都有 UUID 时只认 UUID，避免同名/改名绕过。
                if (ap.uuid.equalsIgnoreCase(us)) return true;
                continue;
            }
            // 只有一方缺少 UUID 时，才允许按名字回退（旧档兼容）。
            if (ap.name != null && !ap.name.isEmpty() && name != null && ap.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean addToList(List<AllowedPlayer> targetList, String name, String uuid) {
        if (name == null || name.trim().isEmpty()) return false;
        name = name.trim();
        UUID parsed = parseUuid(uuid);
        if (parsed == null) return false;
        String us = parsed.toString();
        synchronized (LOCK) {
            // 第一遍优先按 UUID 精确匹配，避免同名条目抢先命中后覆写其他玩家的 UUID
            for (AllowedPlayer ap : targetList) {
                if (!ap.uuid.isEmpty() && ap.uuid.equalsIgnoreCase(us)) {
                    String oldName = ap.name;
                    if (!ap.name.equals(name)) {
                        ap.name = name;
                        if (!save()) {
                            ap.name = oldName;
                        }
                    }
                    return false;
                }
            }
            // 第二遍仅对缺少 UUID 的历史条目按名字补齐 UUID，不覆写已有不同 UUID 的授权玩家
            for (AllowedPlayer ap : targetList) {
                if (ap.uuid.isEmpty() && ap.name.equalsIgnoreCase(name)) {
                    String oldUuid = ap.uuid;
                    String oldName = ap.name;
                    ap.uuid = us;
                    ap.name = name;
                    if (!save()) {
                        ap.uuid = oldUuid;
                        ap.name = oldName;
                    }
                    return false;
                }
            }
            AllowedPlayer created = new AllowedPlayer(name, us);
            targetList.add(created);
            if (!save()) {
                targetList.remove(created);
                return false;
            }
            return true;
        }
    }

    private static boolean removeFromList(List<AllowedPlayer> targetList, String nameOrUuid) {
        if (nameOrUuid == null || nameOrUuid.trim().isEmpty()) return false;
        String s = nameOrUuid.trim();
        UUID parsed = parseUuid(s);
        if (parsed != null) {
            String us = parsed.toString();
            if (removeMatching(targetList, ap -> ap.uuid.equalsIgnoreCase(us))) {
                return true;
            }
        }
        return removeMatching(targetList, ap -> ap.name.equalsIgnoreCase(s));
    }

    private static boolean removeMatching(List<AllowedPlayer> targetList,
                                          java.util.function.Predicate<AllowedPlayer> match) {
        synchronized (LOCK) {
            List<AllowedPlayer> snapshot = copyList(targetList);
            boolean removed = targetList.removeIf(match);
            if (!removed) {
                return false;
            }
            if (save()) {
                return true;
            }
            targetList.clear();
            targetList.addAll(snapshot);
            return false;
        }
    }

    private static List<AllowedPlayer> copyList(List<AllowedPlayer> source) {
        List<AllowedPlayer> copy = new ArrayList<>(source.size());
        for (AllowedPlayer ap : source) {
            copy.add(new AllowedPlayer(ap.name, ap.uuid));
        }
        return copy;
    }

    private static JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("enabled", enabled);
        root.add("allowed", writeAllowedArray(ALLOWED));
        root.addProperty("mapGateEnabled", mapGateEnabled);
        root.add("mapAllowed", writeAllowedArray(MAP_ALLOWED));
        return root;
    }

    private static JsonArray writeAllowedArray(List<AllowedPlayer> entries) {
        JsonArray arr = new JsonArray();
        for (AllowedPlayer ap : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("name", ap.name);
            o.addProperty("uuid", ap.uuid);
            arr.add(o);
        }
        return arr;
    }

    private record ParsedGate(
            boolean enabled,
            List<AllowedPlayer> allowed,
            boolean mapGateEnabled,
            List<AllowedPlayer> mapAllowed
    ) {}

    private static ParsedGate parseValidated(JsonObject root) {
        if (root == null) {
            throw new IllegalArgumentException("MenuGate JSON root must be an object");
        }
        if (!root.has("enabled") || !root.get("enabled").isJsonPrimitive()
                || !root.get("enabled").getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("MenuGate 'enabled' must be a JSON boolean");
        }
        boolean parsedEnabled = root.get("enabled").getAsBoolean();
        if (!root.has("allowed") || !root.get("allowed").isJsonArray()) {
            throw new IllegalArgumentException("MenuGate 'allowed' must be a JSON array");
        }
        List<AllowedPlayer> parsedAllowed = parseAllowedArray(root.getAsJsonArray("allowed"), "allowed");

        boolean parsedMapGateEnabled = true;
        if (root.has("mapGateEnabled")) {
            if (!root.get("mapGateEnabled").isJsonPrimitive()
                    || !root.get("mapGateEnabled").getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("MenuGate 'mapGateEnabled' must be a JSON boolean");
            }
            parsedMapGateEnabled = root.get("mapGateEnabled").getAsBoolean();
        }

        List<AllowedPlayer> parsedMapAllowed;
        if (root.has("mapAllowed")) {
            if (!root.get("mapAllowed").isJsonArray()) {
                throw new IllegalArgumentException("MenuGate 'mapAllowed' must be a JSON array");
            }
            parsedMapAllowed = parseAllowedArray(root.getAsJsonArray("mapAllowed"), "mapAllowed");
        } else {
            parsedMapAllowed = List.of();
        }
        return new ParsedGate(parsedEnabled, parsedAllowed, parsedMapGateEnabled, parsedMapAllowed);
    }

    private static List<AllowedPlayer> parseAllowedArray(JsonArray arr, String fieldName) {
        List<AllowedPlayer> parsedList = new ArrayList<>(arr.size());
        java.util.Set<String> seenUuids = new java.util.HashSet<>();
        for (var el : arr) {
            if (el == null || !el.isJsonObject()) {
                throw new IllegalArgumentException("MenuGate '" + fieldName + "' entry must be a JSON object");
            }
            JsonObject o = el.getAsJsonObject();
            if (!o.has("uuid") || !o.get("uuid").isJsonPrimitive()
                    || !o.get("uuid").getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("MenuGate '" + fieldName + "' entry missing string uuid");
            }
            UUID parsedUuid = parseUuid(o.get("uuid").getAsString());
            if (parsedUuid == null) {
                throw new IllegalArgumentException("MenuGate '" + fieldName + "' entry has invalid uuid");
            }
            String name = "";
            if (o.has("name") && !o.get("name").isJsonNull()) {
                if (!o.get("name").isJsonPrimitive() || !o.get("name").getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("MenuGate '" + fieldName + "' entry 'name' must be a string");
                }
                name = o.get("name").getAsString();
            }
            if (name.isBlank()) {
                name = parsedUuid.toString();
            }
            String normalizedUuid = parsedUuid.toString();
            if (seenUuids.add(normalizedUuid)) {
                parsedList.add(new AllowedPlayer(name, normalizedUuid));
            }
        }
        return parsedList;
    }

    private static void applyParsed(ParsedGate parsed) {
        ALLOWED.clear();
        ALLOWED.addAll(parsed.allowed());
        enabled = parsed.enabled();
        MAP_ALLOWED.clear();
        MAP_ALLOWED.addAll(parsed.mapAllowed());
        mapGateEnabled = parsed.mapGateEnabled();
    }
}
