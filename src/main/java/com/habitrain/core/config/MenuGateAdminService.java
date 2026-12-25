package com.habitrain.core.config;

import com.habitrain.core.network.MenuGateAdminPackets;
import com.habitrain.core.network.MenuGateAdminPackets.Action;
import com.habitrain.core.network.MenuGateAdminPackets.ActionRequest;
import com.habitrain.core.network.MenuGateAdminPackets.OnlinePlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.PlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.Snapshot;
import com.habitrain.core.network.MenuGateAdminPackets.Status;
import com.habitrain.core.network.MenuGatePayload;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 服务端权威的 Mod Menu「权限设置」页处理器。
 *
 * <p>仅允许 OP3+ 且已通过控制台整体菜单门控授权的玩家（或单机房主）查看和修改
 * 整体 Mod 菜单门控与背包地图设置门控；并在专用服务器上内置防自我锁死保护。</p>
 */
public final class MenuGateAdminService {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|MenuGateAdminService");

    private MenuGateAdminService() {}

    public static Snapshot handle(MinecraftServer server, ServerPlayer player, ActionRequest request) {
        UUID reqId = request == null || request.requestId() == null
                ? MenuGateAdminPackets.PUSH_REQUEST_ID : request.requestId();
        if (server == null || player == null) {
            return denied(reqId, "无权访问权限设置");
        }
        if (!MenuGateService.canManagePermissions(server, player)) {
            return denied(reqId, "权限设置页仅限已获控制台授权的 OP3+ 管理员访问");
        }
        Action action = request == null || request.action() == null ? Action.READ : request.action();
        if (action == Action.READ) {
            return buildSnapshot(server, reqId, Status.OK, "");
        }

        boolean dedicated = server.isDedicatedServer();
        String target = request.target() == null ? "" : request.target().trim();
        String message;
        Status status = Status.OK;
        boolean changed = false;

        switch (action) {
            case SET_ENABLED -> {
                boolean next = request.boolValue();
                boolean ok;
                if (next && dedicated) {
                    boolean selfWasAllowed = MenuGateService.isAllowed(player);
                    ok = MenuGateService.enableWithOperator(
                            player.getGameProfile().getName(),
                            player.getUUID().toString());
                    if (!ok) {
                        status = Status.FAILED;
                        message = "保存整体菜单门控失败";
                    } else {
                        changed = true;
                        message = selfWasAllowed
                                ? "已启用整体 Mod 菜单门控"
                                : "已启用整体 Mod 菜单门控（并已自动保留你的管理员授权）";
                    }
                } else {
                    ok = MenuGateService.setEnabled(next);
                    if (!ok) {
                        status = Status.FAILED;
                        message = "保存整体菜单门控失败";
                    } else {
                        changed = true;
                        message = next ? "已启用整体 Mod 菜单门控" : "已关闭整体 Mod 菜单门控：所有 OP2+ 可访问完整菜单";
                    }
                }
            }
            case SET_MAP_GATE_ENABLED -> {
                boolean next = request.boolValue();
                if (!MenuGateService.setMapGateEnabled(next)) {
                    status = Status.FAILED;
                    message = "保存背包地图门控失败";
                } else {
                    changed = true;
                    message = next
                            ? "已启用背包地图门控：未授权的 OP 无法从背包打开地图设置与地图配置"
                            : "已关闭背包地图门控：所有 OP2+ 均可从背包打开地图设置与地图配置";
                }
            }
            case ADD_ALLOWED -> {
                ResolvedPlayer resolved = resolvePlayerForAdd(server, target);
                if (resolved == null) {
                    status = Status.FAILED;
                    message = "无法解析玩家 UUID（离线添加需输入有效 UUID 或服务器已知玩家名）：" + target;
                } else if (MenuGateService.add(resolved.name(), resolved.uuid())) {
                    changed = true;
                    message = "已将 " + resolved.name() + " 加入整体菜单白名单";
                } else if (MenuGateService.isAllowed(UUID.fromString(resolved.uuid()), resolved.name())) {
                    changed = true;
                    message = resolved.name() + " 已在整体菜单白名单中";
                } else {
                    status = Status.FAILED;
                    message = "保存整体菜单白名单失败";
                }
            }
            case REMOVE_ALLOWED -> {
                if (target.isEmpty()) {
                    status = Status.FAILED;
                    message = "请输入要移出的玩家名或 UUID";
                } else if (dedicated && MenuGateService.isEnabled() && isSelfTarget(player, target)) {
                    status = Status.FAILED;
                    message = "整体门控开启时不能移除自己的完整菜单权限（请由服务器后台控制台执行）";
                } else if (MenuGateService.remove(target)) {
                    changed = true;
                    message = "已将 " + target + " 移出整体菜单白名单";
                } else {
                    status = Status.FAILED;
                    message = "未在整体菜单白名单中找到 " + target + "（或保存失败）";
                }
            }
            case ADD_MAP_ALLOWED -> {
                ResolvedPlayer resolved = resolvePlayerForAdd(server, target);
                if (resolved == null) {
                    status = Status.FAILED;
                    message = "无法解析玩家 UUID（离线添加需输入有效 UUID 或服务器已知玩家名）：" + target;
                } else if (MenuGateService.addMapAllowed(resolved.name(), resolved.uuid())) {
                    changed = true;
                    message = "已将 " + resolved.name() + " 加入背包地图白名单";
                } else if (MenuGateService.isInMapAllowed(UUID.fromString(resolved.uuid()), resolved.name())) {
                    changed = true;
                    message = resolved.name() + " 已在背包地图白名单中";
                } else {
                    status = Status.FAILED;
                    message = "保存背包地图白名单失败";
                }
            }
            case REMOVE_MAP_ALLOWED -> {
                if (target.isEmpty()) {
                    status = Status.FAILED;
                    message = "请输入要移出的玩家名或 UUID";
                } else if (MenuGateService.removeMapAllowed(target)) {
                    changed = true;
                    message = "已将 " + target + " 移出背包地图白名单";
                } else {
                    status = Status.FAILED;
                    message = "未在背包地图白名单中找到 " + target + "（或保存失败）";
                }
            }
            default -> message = "";
        }

        if (changed) {
            LOGGER.info("管理员 {} 执行权限操作 {} ({}): {}",
                    player.getGameProfile().getName(), action, target.isEmpty() ? request.boolValue() : target, message);
            MenuGatePayload.broadcastToAll(server);
            broadcastSnapshotToAdmins(server, player.getUUID());
        }
        return buildSnapshot(server, reqId, status, message);
    }

    /** 向其他在线有权管理权限的管理员主动推送最新快照（例如控制台命令或另一位管理员修改后）。 */
    public static void broadcastSnapshotToAdmins(@Nullable MinecraftServer server, @Nullable UUID excludePlayerId) {
        if (server == null) return;
        Snapshot push = null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (excludePlayerId != null && excludePlayerId.equals(p.getUUID())) continue;
            if (!MenuGateService.canManagePermissions(server, p)) continue;
            if (!ServerPlayNetworking.canSend(p, Snapshot.TYPE)) continue;
            if (push == null) {
                push = buildSnapshot(server, MenuGateAdminPackets.PUSH_REQUEST_ID, Status.OK, "");
            }
            ServerPlayNetworking.send(p, push);
        }
    }

    public static Snapshot buildSnapshot(MinecraftServer server, UUID requestId, Status status, String message) {
        MenuGateService.GateSnapshot gate = MenuGateService.snapshot();
        List<PlayerEntry> allowed = toPlayerEntries(server, gate.allowed());
        List<PlayerEntry> mapAllowed = toPlayerEntries(server, gate.mapAllowed());
        List<OnlinePlayerEntry> online = collectOnlinePlayers(server);
        return new Snapshot(
                requestId,
                status,
                server != null && server.isDedicatedServer(),
                gate.enabled(),
                gate.mapGateEnabled(),
                allowed,
                mapAllowed,
                online,
                message == null ? "" : message
        );
    }

    public static Snapshot denied(UUID requestId, String message) {
        return new Snapshot(
                requestId,
                Status.DENIED,
                true,
                true,
                true,
                List.of(),
                List.of(),
                List.of(),
                message == null ? "" : message
        );
    }

    /** Pure check for self-lockout prevention when removing from the full menu allowlist. */
    static boolean isSelfTarget(UUID operatorUuid, String operatorName, String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) return false;
        String trimmed = rawTarget.trim();
        UUID parsed = MenuGateService.parseUuid(trimmed);
        if (parsed != null && operatorUuid != null) {
            return parsed.equals(operatorUuid);
        }
        return operatorName != null && operatorName.equalsIgnoreCase(trimmed);
    }

    private static boolean isSelfTarget(ServerPlayer player, String rawTarget) {
        return isSelfTarget(player.getUUID(), player.getGameProfile().getName(), rawTarget);
    }

    private record ResolvedPlayer(String name, String uuid) {}

    private static @Nullable ResolvedPlayer resolvePlayerForAdd(MinecraftServer server, String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return null;
        }
        String trimmed = rawTarget.trim();
        ServerPlayer online = findOnlinePlayer(server, trimmed);
        if (online != null) {
            return new ResolvedPlayer(online.getGameProfile().getName(), online.getUUID().toString());
        }
        UUID parsed = MenuGateService.parseUuid(trimmed);
        if (parsed != null) {
            ServerPlayer onlineByUuid = server.getPlayerList().getPlayer(parsed);
            if (onlineByUuid != null) {
                return new ResolvedPlayer(onlineByUuid.getGameProfile().getName(), parsed.toString());
            }
            String cachedName = lookupOfflineName(server, parsed);
            return new ResolvedPlayer(
                    (cachedName != null && !cachedName.isBlank()) ? cachedName : parsed.toString(),
                    parsed.toString());
        }
        UUID cachedUuid = lookupOfflineUuid(server, trimmed);
        if (cachedUuid == null) {
            return null;
        }
        String cachedName = lookupOfflineName(server, cachedUuid);
        return new ResolvedPlayer(
                (cachedName != null && !cachedName.isBlank()) ? cachedName : trimmed,
                cachedUuid.toString());
    }

    private static @Nullable ServerPlayer findOnlinePlayer(MinecraftServer server, String name) {
        if (server == null || name == null) return null;
        ServerPlayer exact = server.getPlayerList().getPlayerByName(name);
        if (exact != null) return exact;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (sp.getGameProfile().getName().equalsIgnoreCase(name)) return sp;
        }
        return null;
    }

    private static @Nullable UUID lookupOfflineUuid(MinecraftServer server, String name) {
        try {
            var cache = server.getProfileCache();
            if (cache == null) return null;
            var opt = cache.get(name);
            if (opt == null || opt.isEmpty()) return null;
            GameProfile gp = opt.get();
            return gp != null ? gp.getId() : null;
        } catch (Exception e) {
            LOGGER.debug("Offline UUID lookup failed for {}", name, e);
            return null;
        }
    }

    private static @Nullable String lookupOfflineName(MinecraftServer server, UUID id) {
        try {
            var cache = server.getProfileCache();
            if (cache == null) return null;
            var opt = cache.get(id);
            if (opt == null || opt.isEmpty()) return null;
            GameProfile gp = opt.get();
            return gp != null ? gp.getName() : null;
        } catch (Exception e) {
            LOGGER.debug("Offline name lookup failed for {}", id, e);
            return null;
        }
    }

    private static List<PlayerEntry> toPlayerEntries(MinecraftServer server, List<MenuGateService.AllowedPlayer> list) {
        List<PlayerEntry> out = new ArrayList<>(list.size());
        for (MenuGateService.AllowedPlayer ap : list) {
            boolean online = isOnline(server, ap);
            out.add(new PlayerEntry(ap.getName(), ap.getUuid(), online));
        }
        return List.copyOf(out);
    }

    private static boolean isOnline(@Nullable MinecraftServer server, MenuGateService.AllowedPlayer ap) {
        if (server == null) return false;
        if (ap.getUuid() != null && !ap.getUuid().isEmpty()) {
            UUID parsed = MenuGateService.parseUuid(ap.getUuid());
            if (parsed != null) {
                return server.getPlayerList().getPlayer(parsed) != null;
            }
        }
        return findOnlinePlayer(server, ap.getName()) != null;
    }

    private static List<OnlinePlayerEntry> collectOnlinePlayers(@Nullable MinecraftServer server) {
        if (server == null) return List.of();
        List<OnlinePlayerEntry> out = new ArrayList<>();
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            int op = 0;
            for (int lvl = 4; lvl >= 1; lvl--) {
                if (sp.hasPermissions(lvl)) {
                    op = lvl;
                    break;
                }
            }
            out.add(new OnlinePlayerEntry(sp.getGameProfile().getName(), sp.getUUID().toString(), op));
        }
        out.sort(Comparator.comparingInt(OnlinePlayerEntry::opLevel).reversed()
                .thenComparing(OnlinePlayerEntry::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(out);
    }
}
