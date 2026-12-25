package com.habitrain.core.client.cache;

import com.habitrain.core.config.MenuGateService;
import com.habitrain.core.network.MenuGateAdminPackets;
import com.habitrain.core.network.MenuGateAdminPackets.Action;
import com.habitrain.core.network.MenuGateAdminPackets.ActionRequest;
import com.habitrain.core.network.MenuGateAdminPackets.OnlinePlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.PlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.Snapshot;
import com.habitrain.core.network.MenuGateAdminPackets.Status;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client-side session cache for the Mod Menu Permissions page.
 *
 * <p>Uses {@link MenuGateAdminPackets} when connected to a server (integrated or dedicated),
 * and transparently falls back to direct local {@link MenuGateService} editing on the offline title screen.</p>
 */
@Environment(EnvType.CLIENT)
public final class ClientMenuGateAdminSession {
    private static final long TIMEOUT_MS = 10_000L;

    public interface Listener {
        void onPermissionsUpdated();
    }

    private static Listener listener;
    private static Snapshot latest;
    private static UUID pendingRequestId;
    private static long pendingDeadlineMs;
    private static boolean offlineMode;
    private static String statusMessage = "";
    private static boolean statusError = false;

    private ClientMenuGateAdminSession() {}

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void clear() {
        listener = null;
        latest = null;
        pendingRequestId = null;
        pendingDeadlineMs = 0L;
        offlineMode = false;
        statusMessage = "";
        statusError = false;
    }

    public static boolean isConnected() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getConnection() != null;
    }

    public static boolean isConnectedAndSupported() {
        return isConnected() && ClientPlayNetworking.canSend(ActionRequest.TYPE);
    }

    public static boolean isOfflineLocalMode() {
        return offlineMode;
    }

    public static boolean isBusy() {
        checkTimeout();
        return pendingRequestId != null;
    }

    public static Snapshot snapshot() {
        checkTimeout();
        return latest;
    }

    public static String statusMessage() {
        checkTimeout();
        return statusMessage == null ? "" : statusMessage;
    }

    public static boolean isStatusError() {
        checkTimeout();
        return statusError;
    }

    public static void setLocalStatus(String msg, boolean error) {
        statusMessage = msg == null ? "" : msg;
        statusError = error;
        notifyListener();
    }

    public static void requestRefresh() {
        sendAction(Action.READ, false, "");
    }

    public static void setEnabled(boolean value) {
        sendAction(Action.SET_ENABLED, value, "");
    }

    public static void setMapGateEnabled(boolean value) {
        sendAction(Action.SET_MAP_GATE_ENABLED, value, "");
    }

    public static void addAllowed(String target) {
        sendAction(Action.ADD_ALLOWED, false, target);
    }

    public static void removeAllowed(String target) {
        sendAction(Action.REMOVE_ALLOWED, false, target);
    }

    public static void addMapAllowed(String target) {
        sendAction(Action.ADD_MAP_ALLOWED, false, target);
    }

    public static void removeMapAllowed(String target) {
        sendAction(Action.REMOVE_MAP_ALLOWED, false, target);
    }

    private static void sendAction(Action action, boolean boolValue, String target) {
        String safeTarget = target == null ? "" : target.trim();
        if (!isConnected()) {
            offlineMode = true;
            handleOfflineAction(action, boolValue, safeTarget);
            return;
        }
        offlineMode = false;
        if (!ClientPlayNetworking.canSend(ActionRequest.TYPE)) {
            statusMessage = "当前服务器版本不支持可视化权限管理，请升级服务端或使用后台命令";
            statusError = true;
            notifyListener();
            return;
        }
        UUID reqId = UUID.randomUUID();
        pendingRequestId = reqId;
        pendingDeadlineMs = Util.getMillis() + TIMEOUT_MS;
        statusMessage = action == Action.READ ? "正在同步服务器权限设置…" : "正在提交权限变更…";
        statusError = false;
        ClientPlayNetworking.send(new ActionRequest(reqId, action, boolValue, safeTarget));
        notifyListener();
    }

    public static void acceptSnapshot(Snapshot snapshot) {
        if (snapshot == null) return;
        boolean isPush = MenuGateAdminPackets.PUSH_REQUEST_ID.equals(snapshot.requestId());
        if (!isPush && pendingRequestId != null && !pendingRequestId.equals(snapshot.requestId())) {
            return;
        }
        if (!isPush) {
            pendingRequestId = null;
            pendingDeadlineMs = 0L;
        }
        offlineMode = false;
        boolean emptyTransientFailure = snapshot.status() == Status.FAILED
                && latest != null
                && latest.status() == Status.OK
                && snapshot.allowed().isEmpty()
                && snapshot.mapAllowed().isEmpty()
                && snapshot.onlinePlayers().isEmpty();
        if (!emptyTransientFailure) {
            latest = snapshot;
        }
        if (!isPush) {
            statusMessage = snapshot.message() == null ? "" : snapshot.message();
            statusError = snapshot.status() != Status.OK;
        }
        notifyListener();
    }

    private static void handleOfflineAction(Action action, boolean boolValue, String target) {
        MenuGateService.loadIfChanged();
        Status status = Status.OK;
        String msg = "";
        switch (action) {
            case READ -> msg = "离线本地配置模式（配置保存至 habitrain_menu_gate.json，仅专用服生效）";
            case SET_ENABLED -> {
                if (MenuGateService.setEnabled(boolValue)) {
                    msg = boolValue ? "已启用整体 Mod 菜单门控（本地）" : "已关闭整体 Mod 菜单门控（本地）";
                } else {
                    status = Status.FAILED;
                    msg = "保存本地权限配置失败";
                }
            }
            case SET_MAP_GATE_ENABLED -> {
                if (MenuGateService.setMapGateEnabled(boolValue)) {
                    msg = boolValue ? "已启用背包地图门控（本地）" : "已关闭背包地图门控（本地）";
                } else {
                    status = Status.FAILED;
                    msg = "保存本地权限配置失败";
                }
            }
            case ADD_ALLOWED -> {
                UUID parsed = MenuGateService.parseUuid(target);
                if (parsed == null) {
                    status = Status.FAILED;
                    msg = "离线模式添加玩家需输入完整 UUID";
                } else if (MenuGateService.add(parsed.toString(), parsed.toString())) {
                    msg = "已加入本地整体菜单白名单";
                } else if (MenuGateService.isAllowed(parsed, parsed.toString())) {
                    msg = "该 UUID 已在整体菜单白名单中";
                } else {
                    status = Status.FAILED;
                    msg = "保存本地整体菜单白名单失败";
                }
            }
            case REMOVE_ALLOWED -> {
                if (MenuGateService.remove(target)) {
                    msg = "已从本地整体菜单白名单移出 " + target;
                } else {
                    status = Status.FAILED;
                    msg = "未在本地整体菜单白名单中找到 " + target;
                }
            }
            case ADD_MAP_ALLOWED -> {
                UUID parsed = MenuGateService.parseUuid(target);
                if (parsed == null) {
                    status = Status.FAILED;
                    msg = "离线模式添加玩家需输入完整 UUID";
                } else if (MenuGateService.addMapAllowed(parsed.toString(), parsed.toString())) {
                    msg = "已加入本地背包地图白名单";
                } else if (MenuGateService.isInMapAllowed(parsed, parsed.toString())) {
                    msg = "该 UUID 已在背包地图白名单中";
                } else {
                    status = Status.FAILED;
                    msg = "保存本地背包地图白名单失败";
                }
            }
            case REMOVE_MAP_ALLOWED -> {
                if (MenuGateService.removeMapAllowed(target)) {
                    msg = "已从本地背包地图白名单移出 " + target;
                } else {
                    status = Status.FAILED;
                    msg = "未在本地背包地图白名单中找到 " + target;
                }
            }
        }
        MenuGateService.GateSnapshot gate = MenuGateService.snapshot();
        List<PlayerEntry> allowed = new ArrayList<>(gate.allowed().size());
        for (MenuGateService.AllowedPlayer ap : gate.allowed()) {
            allowed.add(new PlayerEntry(ap.getName(), ap.getUuid(), false));
        }
        List<PlayerEntry> mapAllowed = new ArrayList<>(gate.mapAllowed().size());
        for (MenuGateService.AllowedPlayer ap : gate.mapAllowed()) {
            mapAllowed.add(new PlayerEntry(ap.getName(), ap.getUuid(), false));
        }
        latest = new Snapshot(
                MenuGateAdminPackets.PUSH_REQUEST_ID,
                status,
                false,
                gate.enabled(),
                gate.mapGateEnabled(),
                List.copyOf(allowed),
                List.copyOf(mapAllowed),
                List.<OnlinePlayerEntry>of(),
                msg
        );
        statusMessage = msg;
        statusError = status != Status.OK;
        notifyListener();
    }

    private static void checkTimeout() {
        if (pendingRequestId != null && Util.getMillis() >= pendingDeadlineMs) {
            pendingRequestId = null;
            pendingDeadlineMs = 0L;
            statusMessage = "等待服务器权限响应超时，请点击刷新重试";
            statusError = true;
            notifyListener();
        }
    }

    private static void notifyListener() {
        Listener l = listener;
        if (l != null) {
            l.onPermissionsUpdated();
        }
    }
}
