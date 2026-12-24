package com.habitrain.core.client.cache;

import com.habitrain.core.game.sre.map.ServerMapConfigModel;
import com.habitrain.core.network.ServerMapConfigPackets;
import com.habitrain.core.network.ServerMapConfigPackets.ListRequest;
import com.habitrain.core.network.ServerMapConfigPackets.ListSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.MapSummary;
import com.habitrain.core.network.ServerMapConfigPackets.ReadRequest;
import com.habitrain.core.network.ServerMapConfigPackets.ReadSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.SaveRequest;
import com.habitrain.core.network.ServerMapConfigPackets.SaveResult;
import com.habitrain.core.network.ServerMapConfigPackets.Status;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Client-side request/response session cache for the server map configuration editor tab.
 * Cleared on connection reset via {@link com.habitrain.core.client.ClientSessionResetPolicy}.
 */
@Environment(EnvType.CLIENT)
public final class ClientServerMapConfigSession {
    private static final long REQUEST_TIMEOUT_MS = 12_000L;

    public interface Listener {
        void onListUpdated();
        void onMapLoaded(String mapId, ServerMapConfigModel model, ReadSnapshot snapshot);
        void onSaveCompleted(SaveResult result);
    }

    private static List<MapSummary> maps = List.of();
    private static String currentServerMapId = "";
    private static boolean matchRunning = false;
    private static boolean canEdit = false;
    private static boolean listLoaded = false;

    private static UUID pendingListId;
    private static long pendingListSentAtMs;
    private static UUID pendingReadId;
    private static String pendingReadMapId = "";
    private static long pendingReadSentAtMs;
    private static UUID pendingSaveId;
    private static long pendingSaveSentAtMs;

    private static String loadedMapId = "";
    private static String loadedBaseHash = "";
    private static boolean loadedMapIsCurrent = false;
    private static ServerMapConfigModel loadedModel;
    private static String statusMessage = "";
    private static boolean statusError = false;
    private static boolean conflictDetected = false;

    private static Listener listener;

    private ClientServerMapConfigSession() {}

    public static void setListener(Listener next) {
        listener = next;
    }

    public static void clear() {
        maps = List.of();
        currentServerMapId = "";
        matchRunning = false;
        canEdit = false;
        listLoaded = false;
        pendingListId = null;
        pendingReadId = null;
        pendingReadMapId = "";
        pendingSaveId = null;
        loadedMapId = "";
        loadedBaseHash = "";
        loadedMapIsCurrent = false;
        loadedModel = null;
        statusMessage = "";
        statusError = false;
        conflictDetected = false;
        listener = null;
    }

    public static boolean isConnectedAndSupported() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null && mc.getConnection() != null
                && ClientPlayNetworking.canSend(ListRequest.TYPE);
    }

    public static void checkTimeouts() {
        long now = Util.getMillis();
        if (pendingListId != null && now - pendingListSentAtMs > REQUEST_TIMEOUT_MS) {
            pendingListId = null;
            statusMessage = "获取服务器地图列表超时，请点击刷新重试";
            statusError = true;
            if (listener != null) listener.onListUpdated();
        }
        if (pendingReadId != null && now - pendingReadSentAtMs > REQUEST_TIMEOUT_MS) {
            pendingReadId = null;
            pendingReadMapId = "";
            statusMessage = "读取地图配置超时，请重试";
            statusError = true;
            if (listener != null) listener.onListUpdated();
        }
        if (pendingSaveId != null && now - pendingSaveSentAtMs > REQUEST_TIMEOUT_MS) {
            pendingSaveId = null;
            statusMessage = "保存地图配置超时，请刷新确认服务器状态";
            statusError = true;
            if (listener != null) listener.onListUpdated();
        }
    }

    public static boolean requestList() {
        if (!isConnectedAndSupported()) {
            statusMessage = "需进入世界并连接支持此协议的服务器后才可编辑地图配置";
            statusError = true;
            return false;
        }
        UUID id = UUID.randomUUID();
        pendingListId = id;
        pendingListSentAtMs = Util.getMillis();
        statusMessage = "正在同步服务器地图列表…";
        statusError = false;
        ClientPlayNetworking.send(new ListRequest(id));
        return true;
    }

    public static boolean requestRead(String mapId) {
        if (!isConnectedAndSupported()) {
            statusMessage = "当前未连接到世界或服务端不支持此协议";
            statusError = true;
            return false;
        }
        if (mapId == null || mapId.isBlank()) return false;
        UUID id = UUID.randomUUID();
        pendingReadId = id;
        pendingReadMapId = mapId.trim();
        pendingReadSentAtMs = Util.getMillis();
        conflictDetected = false;
        statusMessage = "正在读取地图配置：" + pendingReadMapId + " …";
        statusError = false;
        ClientPlayNetworking.send(new ReadRequest(id, pendingReadMapId));
        return true;
    }

    public static boolean requestSave(String mapId, ServerMapConfigModel draft) {
        if (!isConnectedAndSupported()) {
            statusMessage = "当前未连接到世界或服务端不支持此协议";
            statusError = true;
            return false;
        }
        if (pendingSaveId != null) {
            statusMessage = "正在保存上一次提交，请稍候…";
            statusError = false;
            return false;
        }
        if (draft == null || mapId == null || mapId.isBlank()) return false;
        String err = draft.validate();
        if (err != null) {
            statusMessage = err;
            statusError = true;
            return false;
        }
        String json = draft.toCanonicalJsonString();
        UUID id = UUID.randomUUID();
        pendingSaveId = id;
        pendingSaveSentAtMs = Util.getMillis();
        conflictDetected = false;
        statusMessage = "正在保存地图配置：" + mapId + " …";
        statusError = false;
        ClientPlayNetworking.send(new SaveRequest(id, mapId, loadedBaseHash, json));
        return true;
    }

    public static void acceptList(ListSnapshot snapshot) {
        if (snapshot == null) return;
        if (pendingListId != null && !Objects.equals(pendingListId, snapshot.requestId())) {
            return;
        }
        pendingListId = null;
        listLoaded = true;
        currentServerMapId = snapshot.currentMapId() == null ? "" : snapshot.currentMapId();
        matchRunning = snapshot.matchRunning();
        canEdit = snapshot.canEdit();
        if (snapshot.status() == Status.OK) {
            maps = snapshot.maps() == null ? List.of() : List.copyOf(snapshot.maps());
            statusMessage = maps.isEmpty() ? "服务器 train_maps 目录中没有可用地图配置" : "";
            statusError = false;
        } else {
            maps = List.of();
            statusMessage = snapshot.message() == null || snapshot.message().isBlank()
                    ? "无法加载地图列表" : snapshot.message();
            statusError = true;
        }
        if (listener != null) listener.onListUpdated();
    }

    public static void acceptRead(ReadSnapshot snapshot) {
        if (snapshot == null) return;
        if (pendingReadId != null && !Objects.equals(pendingReadId, snapshot.requestId())) {
            return;
        }
        pendingReadId = null;
        pendingReadMapId = "";
        matchRunning = snapshot.matchRunning();
        canEdit = snapshot.canEdit();
        conflictDetected = false;
        if (snapshot.status() == Status.OK) {
            try {
                ServerMapConfigModel parsed = ServerMapConfigModel.fromJsonString(snapshot.configJson());
                loadedMapId = snapshot.mapId();
                loadedBaseHash = snapshot.baseHash() == null ? "" : snapshot.baseHash();
                loadedMapIsCurrent = snapshot.currentLoaded();
                loadedModel = parsed;
                statusMessage = "";
                statusError = false;
                if (listener != null) listener.onMapLoaded(loadedMapId, parsed.copy(), snapshot);
                return;
            } catch (Exception e) {
                statusMessage = "解析服务器地图配置失败：" + e.getMessage();
                statusError = true;
            }
        } else {
            statusMessage = snapshot.message() == null || snapshot.message().isBlank()
                    ? "读取地图配置失败" : snapshot.message();
            statusError = true;
        }
        if (listener != null) listener.onListUpdated();
    }

    public static void acceptSave(SaveResult result) {
        if (result == null) return;
        if (pendingSaveId != null && !Objects.equals(pendingSaveId, result.requestId())) {
            return;
        }
        pendingSaveId = null;
        matchRunning = result.matchRunning();
        if (result.status() == Status.SAVED_RELOADED || result.status() == Status.SAVED_DEFERRED) {
            if (Objects.equals(loadedMapId, result.mapId()) && result.newHash() != null && !result.newHash().isBlank()) {
                loadedBaseHash = result.newHash();
            }
            conflictDetected = false;
            statusMessage = result.message();
            statusError = false;
        } else if (result.status() == Status.CONFLICT) {
            conflictDetected = true;
            statusMessage = result.message();
            statusError = true;
        } else {
            statusMessage = result.message() == null || result.message().isBlank()
                    ? "保存失败" : result.message();
            statusError = true;
        }
        if (listener != null) listener.onSaveCompleted(result);
    }

    public static void markSavedDraftBaseline(ServerMapConfigModel savedDraft) {
        if (savedDraft != null) {
            loadedModel = savedDraft.copy();
        }
    }

    public static List<MapSummary> maps() { return maps; }
    public static String currentServerMapId() { return currentServerMapId; }
    public static boolean isMatchRunning() { return matchRunning; }
    public static boolean canEdit() { return canEdit; }
    public static boolean isListLoaded() { return listLoaded; }
    public static boolean isBusy() { return pendingListId != null || pendingReadId != null || pendingSaveId != null; }
    public static boolean isSaving() { return pendingSaveId != null; }
    public static boolean isReading() { return pendingReadId != null; }
    public static boolean hasConflict() { return conflictDetected; }
    public static String loadedMapId() { return loadedMapId; }
    public static boolean isLoadedMapCurrent() { return loadedMapIsCurrent; }
    public static ServerMapConfigModel loadedModelCopy() { return loadedModel == null ? null : loadedModel.copy(); }
    public static String statusMessage() { return statusMessage; }
    public static boolean isStatusError() { return statusError; }
    public static void setLocalStatus(String msg, boolean error) {
        statusMessage = msg == null ? "" : msg;
        statusError = error;
    }
}
