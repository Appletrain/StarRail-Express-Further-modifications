package com.habitrain.core.client.gui.menu.page;

import com.habitrain.core.client.cache.ClientServerMapConfigSession;
import com.habitrain.core.client.gui.menu.MenuSounds;
import com.habitrain.core.client.gui.menu.MenuTheme;
import com.habitrain.core.client.gui.menu.ui.EditRow;
import com.habitrain.core.client.gui.menu.ui.FocusCycle;
import com.habitrain.core.client.gui.menu.ui.PillToggle;
import com.habitrain.core.client.gui.menu.ui.ScrollArea;
import com.habitrain.core.client.gui.menu.ui.SectionHeader;
import com.habitrain.core.client.gui.menu.ui.ServerMapSelectorDropdown;
import com.habitrain.core.client.gui.menu.ui.SubTabBar;
import com.habitrain.core.game.sre.map.ServerMapConfigModel;
import com.habitrain.core.game.sre.map.ServerMapConfigModel.AabbData;
import com.habitrain.core.game.sre.map.ServerMapConfigModel.BlockedBlockEntry;
import com.habitrain.core.game.sre.map.ServerMapConfigModel.PosOrientData;
import com.habitrain.core.game.sre.map.ServerMapConfigModel.Vec3Data;
import com.habitrain.core.network.ServerMapConfigPackets.MapSummary;
import com.habitrain.core.network.ServerMapConfigPackets.ReadSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.SaveResult;
import com.habitrain.core.network.ServerMapConfigPackets.Status;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.game.MapInitialItems;
import io.wifi.starrailexpress.game.data.MapStatusBarType;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Fifth sub-tab inside {@link OutGameVotePage}: full Nocturnal Sleeper editor for upstream
 * StarRailExpress server map configuration files ({@code <world>/train_maps/<mapId>.json}).
 */
@Environment(EnvType.CLIENT)
public final class OutGameServerMapConfigTab implements ClientServerMapConfigSession.Listener {

    public static final int SECTION_MAP_ACTION = 0;
    public static final int SECTION_VISUAL_SOUND = 1;
    public static final int SECTION_MEETING = 2;
    public static final int SECTION_ITEMS_RULES = 3;
    public static final int SECTION_LISTS = 4;
    public static final int SECTION_SPATIAL_ROOMS = 5;

    private static final String[] SECTION_LABELS = {
            "地图与操作", "视觉与音效", "紧急会议", "物品与规则", "禁用与名单", "空间与房间"
    };

    private static final int PAD = 10;
    private static final int ROW_H = 22;
    private static final int TOOLBAR_H = 38;
    private static final int ACCENT = MenuTheme.TUNGSTEN_GOLD;

    private static final Predicate<String> INT_FILTER = v -> v.isEmpty() || v.matches("-?\\d*");
    private static final Predicate<String> UINT_FILTER = v -> v.isEmpty() || v.matches("\\d*");
    private static final Predicate<String> DECIMAL_FILTER = v -> v.isEmpty() || v.matches("-?\\d*\\.?\\d*");

    private final Font font;
    private final ServerMapSelectorDropdown mapDropdown;
    private final SubTabBar sectionBar = new SubTabBar(SECTION_LABELS, ACCENT);
    private final ScrollArea[] scrollAreas = new ScrollArea[SECTION_LABELS.length];

    private int activeSection = SECTION_MAP_ACTION;
    private int sectionHitThisFrame = -1;
    private boolean initialized = false;
    private boolean requestedOnce = false;

    private String selectedMapId = "";
    private ServerMapConfigModel baseline;
    private ServerMapConfigModel draft;
    private String parseError;

    // Input widgets keyed by stable logical field key
    private final Map<String, EditBox> fieldBoxes = new LinkedHashMap<>();
    private final List<EditBox> renderedEditBoxes = new ArrayList<>();
    private final List<ClickHit> toolbarHits = new ArrayList<>();
    private final List<ClickHit> scrollHits = new ArrayList<>();
    private final List<TooltipRegion> tooltipRegions = new ArrayList<>();

    // Dynamic list composer boxes
    private EditBox addItemIdBox, addItemCountBox;
    private EditBox addEffectIdBox, addEffectAmpBox;
    private EditBox addBlockIdBox, addBlockInnoBox, addBlockKillerBox;
    private EditBox listFilterBox;
    private EditBox addCustomTaskBox, addCustomSceneTaskBox, addCustomRoleBox, addCustomModBox, addCustomModeBox;
    private EditBox addRoomIdBox, addRoomXBox, addRoomYBox, addRoomZBox;

    // Cached game registries for the 禁用与名单 section
    private List<ServerMapConfigDraftBinder.CatalogOption> cachedTasks;
    private List<ServerMapConfigDraftBinder.CatalogOption> cachedSceneTasks;
    private List<ServerMapConfigDraftBinder.CatalogOption> cachedRoles;
    private List<ServerMapConfigDraftBinder.CatalogOption> cachedModifiers;
    private List<ServerMapConfigDraftBinder.CatalogOption> cachedModes;

    private int lastViewportBottom = 0;

    private record ClickHit(int x, int y, int w, int h, Runnable action) {}
    private record TooltipRegion(int x, int y, int w, int h, String text) {}

    public OutGameServerMapConfigTab(Font font) {
        this.font = font;
        for (int i = 0; i < scrollAreas.length; i++) {
            scrollAreas[i] = new ScrollArea(0, 0, 1, 1);
        }
        this.mapDropdown = new ServerMapSelectorDropdown(font, this::onMapSelected);
    }

    public void onActivated() {
        ClientServerMapConfigSession.setListener(this);
        ensureWidgets();
        if (!ClientServerMapConfigSession.isConnectedAndSupported()) return;
        if (!requestedOnce || !ClientServerMapConfigSession.isListLoaded()) {
            requestedOnce = true;
            ClientServerMapConfigSession.requestList();
        } else if (draft == null && !ClientServerMapConfigSession.loadedMapId().isBlank()) {
            selectedMapId = ClientServerMapConfigSession.loadedMapId();
            baseline = ClientServerMapConfigSession.loadedModelCopy();
            draft = baseline == null ? null : baseline.copy();
            syncBoxesFromDraft();
        }
    }

    public void onDeactivated() {
        mapDropdown.close();
        clearAllFocus();
    }

    // ---------------- SaveBar integration ----------------

    public boolean canEditNow() {
        return ClientServerMapConfigSession.isConnectedAndSupported()
                && ClientServerMapConfigSession.canEdit()
                && draft != null
                && !selectedMapId.isBlank()
                && !ClientServerMapConfigSession.isBusy();
    }

    public boolean isSaveAllowed() {
        if (!canEditNow()) return false;
        return computeValidationError() == null;
    }

    public String saveBarButtonLabel() {
        if (!ClientServerMapConfigSession.isConnectedAndSupported()) return "需进入世界";
        if (!ClientServerMapConfigSession.canEdit()) return "无地图权限";
        if (ClientServerMapConfigSession.isSaving()) return "正在保存…";
        if (draft == null) return "未载入地图";
        if (computeValidationError() != null) return "修正错误";
        return "保存地图配置";
    }

    public String saveBarHint() {
        if (!ClientServerMapConfigSession.isConnectedAndSupported()) {
            return "进入世界并连接服务器后，可在此编辑 train_maps/<mapId>.json";
        }
        if (!ClientServerMapConfigSession.canEdit()) {
            return "只读浏览模式：保存服务器地图配置需要 OP2 及地图设置权限";
        }
        String err = computeValidationError();
        if (err != null) return err;
        if (!ClientServerMapConfigSession.statusMessage().isBlank()) {
            return ClientServerMapConfigSession.statusMessage();
        }
        if (selectedMapId.isBlank()) return "请选择一张服务器地图开始编辑";
        if (ClientServerMapConfigSession.isMatchRunning() && ClientServerMapConfigSession.isLoadedMapCurrent()) {
            return "当前对局进行中：保存将仅写入 train_maps/" + selectedMapId + ".json，下局生效";
        }
        return "保存后写入 train_maps/" + selectedMapId + ".json（当前地图非对局中自动热重载）";
    }

    public boolean isSaveHintError() {
        if (!ClientServerMapConfigSession.canEdit()) return true;
        if (computeValidationError() != null) return true;
        return ClientServerMapConfigSession.isStatusError();
    }

    public void saveFromBar() {
        if (!ClientServerMapConfigSession.isConnectedAndSupported()) {
            ClientServerMapConfigSession.setLocalStatus("需进入世界后保存地图配置", true);
            return;
        }
        if (!ClientServerMapConfigSession.canEdit()) {
            ClientServerMapConfigSession.setLocalStatus("保存服务器地图配置需要 OP2 及地图设置权限", true);
            return;
        }
        if (draft == null || selectedMapId.isBlank()) return;
        flushBoxesToDraft();
        String err = computeValidationError();
        if (err != null) {
            ClientServerMapConfigSession.setLocalStatus(err, true);
            return;
        }
        ClientServerMapConfigSession.requestSave(selectedMapId, draft);
    }

    // ---------------- Session listener callbacks ----------------

    @Override
    public void onListUpdated() {
        List<MapSummary> maps = ClientServerMapConfigSession.maps();
        if (maps.isEmpty()) {
            selectedMapId = "";
            baseline = null;
            draft = null;
            return;
        }
        boolean stillPresent = maps.stream().anyMatch(m -> m.mapId().equals(selectedMapId));
        if (!stillPresent) {
            String preferred = ClientServerMapConfigSession.currentServerMapId();
            if (preferred != null && !preferred.isBlank()
                    && maps.stream().anyMatch(m -> m.mapId().equals(preferred))) {
                selectedMapId = preferred;
            } else {
                selectedMapId = maps.getFirst().mapId();
            }
            baseline = null;
            draft = null;
            ClientServerMapConfigSession.requestRead(selectedMapId);
        } else if (draft == null && !ClientServerMapConfigSession.isReading()) {
            ClientServerMapConfigSession.requestRead(selectedMapId);
        }
    }

    @Override
    public void onMapLoaded(String mapId, ServerMapConfigModel model, ReadSnapshot snapshot) {
        this.selectedMapId = mapId;
        this.baseline = model.copy();
        this.draft = model.copy();
        this.parseError = null;
        ensureWidgets();
        syncBoxesFromDraft();
        refreshEditableFlags();
    }

    @Override
    public void onSaveCompleted(SaveResult result) {
        if (result != null && (result.status() == Status.SAVED_RELOADED
                || result.status() == Status.SAVED_DEFERRED) && draft != null) {
            baseline = draft.copy();
            ClientServerMapConfigSession.markSavedDraftBaseline(draft);
        }
        refreshEditableFlags();
    }

    private void onMapSelected(String mapId) {
        if (mapId == null || mapId.isBlank()) return;
        clearAllFocus();
        selectedMapId = mapId;
        baseline = null;
        draft = null;
        parseError = null;
        ClientServerMapConfigSession.requestRead(mapId);
    }

    // ---------------- Widget initialization & syncing ----------------

    private void ensureWidgets() {
        if (initialized) return;
        initialized = true;

        // Section 0: map + action numeric fields
        createField("deadInDarknessTime", 6, UINT_FILTER);
        createField("gravityModifier", 10, DECIMAL_FILTER);
        createField("fallToDeathHeight", 5, UINT_FILTER);

        // Section 1: visual
        createField("fogEnd", 8, DECIMAL_FILTER);
        createField("time", 10, UINT_FILTER);

        // Section 2: meeting
        createField("meetingVoteProcessorGlowingTime", 6, UINT_FILTER);
        createField("meetingVoteProcessorFunction", 128, null);
        createField("meetingDiscussSeconds", 6, UINT_FILTER);
        createField("meetingCooldownSeconds", 6, UINT_FILTER);
        createField("meetingStartCooldown", 6, UINT_FILTER);
        createField("meetingSpeakCooldownSeconds", 6, UINT_FILTER);
        createField("bellMeetingStartCooldown", 6, UINT_FILTER);
        createField("bellMeetingCooldown", 6, UINT_FILTER);
        createVec3Fields("meetingPosition");
        createAabbFields("meetingChairScanBox");

        // Section 5: spatial & rooms
        createPosOrientFields("spawnPos");
        createPosOrientFields("spectatorSpawnPos");
        createVec3Fields("playAreaOffset");
        createAabbFields("readyArea");
        createAabbFields("playArea");
        createAabbFields("resetTemplateArea");
        createAabbFields("resetPasteArea");
        createAabbFields("sceneArea");
        createField("sceneId", 128, null);
        createVec3Fields("sceneDisplayOffset");
        createField("roomCount", 4, UINT_FILTER);

        // Section 3: dynamic list composers
        addItemIdBox = makeBox(96, null, "minecraft:bread");
        addItemCountBox = makeBox(4, UINT_FILTER, "1");
        addItemCountBox.setValue("1");

        addEffectIdBox = makeBox(96, null, "minecraft:speed");
        addEffectAmpBox = makeBox(4, UINT_FILTER, "0");
        addEffectAmpBox.setValue("0");

        addBlockIdBox = makeBox(96, null, "minecraft:water");
        addBlockInnoBox = makeBox(6, INT_FILTER, "20");
        addBlockInnoBox.setValue("20");
        addBlockKillerBox = makeBox(6, INT_FILTER, "-1");
        addBlockKillerBox.setValue("-1");

        // Section 4: list filter & custom composers
        listFilterBox = makeBox(64, null, "搜索名称或 ID…");
        addCustomTaskBox = makeBox(64, null, "自定义任务名");
        addCustomSceneTaskBox = makeBox(64, null, "自定义场景任务");
        addCustomRoleBox = makeBox(96, null, "namespace:role_id");
        addCustomModBox = makeBox(96, null, "namespace:modifier_id");
        addCustomModeBox = makeBox(64, null, "模式 ID");

        // Section 5: room composer
        addRoomIdBox = makeBox(4, UINT_FILTER, "1");
        addRoomIdBox.setValue("1");
        addRoomXBox = makeBox(12, DECIMAL_FILTER, "X");
        addRoomYBox = makeBox(12, DECIMAL_FILTER, "Y");
        addRoomZBox = makeBox(12, DECIMAL_FILTER, "Z");

        refreshEditableFlags();
    }

    private EditBox createField(String key, int maxLen, Predicate<String> filter) {
        EditBox box = makeBox(maxLen, filter, "");
        box.setResponder(v -> {
            if (draft != null) flushBoxesToDraft();
        });
        fieldBoxes.put(key, box);
        return box;
    }

    private void createVec3Fields(String prefix) {
        createField(prefix + ".x", 12, DECIMAL_FILTER);
        createField(prefix + ".y", 12, DECIMAL_FILTER);
        createField(prefix + ".z", 12, DECIMAL_FILTER);
    }

    private void createPosOrientFields(String prefix) {
        createVec3Fields(prefix);
        createField(prefix + ".yaw", 10, DECIMAL_FILTER);
        createField(prefix + ".pitch", 10, DECIMAL_FILTER);
    }

    private void createAabbFields(String prefix) {
        createField(prefix + ".minX", 12, DECIMAL_FILTER);
        createField(prefix + ".minY", 12, DECIMAL_FILTER);
        createField(prefix + ".minZ", 12, DECIMAL_FILTER);
        createField(prefix + ".maxX", 12, DECIMAL_FILTER);
        createField(prefix + ".maxY", 12, DECIMAL_FILTER);
        createField(prefix + ".maxZ", 12, DECIMAL_FILTER);
    }

    private EditBox makeBox(int maxLen, Predicate<String> filter, String hint) {
        EditBox box = MenuTheme.editBox(font, -10000, -10000, 60, 14, Component.empty());
        box.setMaxLength(maxLen);
        if (filter != null) box.setFilter(filter);
        if (hint != null && !hint.isEmpty()) box.setHint(Component.literal(hint));
        return box;
    }

    private void refreshEditableFlags() {
        boolean canEdit = ClientServerMapConfigSession.canEdit() && draft != null;
        for (EditBox box : fieldBoxes.values()) box.setEditable(canEdit);
        if (addItemIdBox != null) {
            addItemIdBox.setEditable(canEdit);
            addItemCountBox.setEditable(canEdit);
            addEffectIdBox.setEditable(canEdit);
            addEffectAmpBox.setEditable(canEdit);
            addBlockIdBox.setEditable(canEdit);
            addBlockInnoBox.setEditable(canEdit);
            addBlockKillerBox.setEditable(canEdit);
            listFilterBox.setEditable(true);
            addCustomTaskBox.setEditable(canEdit);
            addCustomSceneTaskBox.setEditable(canEdit);
            addCustomRoleBox.setEditable(canEdit);
            addCustomModBox.setEditable(canEdit);
            addCustomModeBox.setEditable(canEdit);
            addRoomIdBox.setEditable(canEdit);
            addRoomXBox.setEditable(canEdit);
            addRoomYBox.setEditable(canEdit);
            addRoomZBox.setEditable(canEdit);
        }
    }

    private boolean syncingFromModel = false;

    private void syncBoxesFromDraft() {
        if (draft == null) return;
        syncingFromModel = true;
        try {
            setBox("deadInDarknessTime", String.valueOf(draft.deadInDarknessTime));
            setBox("gravityModifier", ServerMapConfigDraftBinder.formatNumber(draft.gravityModifier));
            setBox("fallToDeathHeight", String.valueOf(draft.fallToDeathHeight));

            setBox("fogEnd", ServerMapConfigDraftBinder.formatFloat(draft.fogEnd));
            setBox("time", String.valueOf(draft.time));

            setBox("meetingVoteProcessorGlowingTime", String.valueOf(draft.meetingVoteProcessorGlowingTime));
            setBox("meetingVoteProcessorFunction",
                    draft.meetingVoteProcessorFunction == null ? "" : draft.meetingVoteProcessorFunction);
            setBox("meetingDiscussSeconds", String.valueOf(draft.meetingDiscussSeconds));
            setBox("meetingCooldownSeconds", String.valueOf(draft.meetingCooldownSeconds));
            setBox("meetingStartCooldown", String.valueOf(draft.meetingStartCooldown));
            setBox("meetingSpeakCooldownSeconds", String.valueOf(draft.meetingSpeakCooldownSeconds));
            setBox("bellMeetingStartCooldown", String.valueOf(draft.bellMeetingStartCooldown));
            setBox("bellMeetingCooldown", String.valueOf(draft.bellMeetingCooldown));
            syncVec3Boxes("meetingPosition", draft.meetingPosition);
            syncAabbBoxes("meetingChairScanBox", draft.meetingChairScanBox);

            syncPosOrientBoxes("spawnPos", draft.spawnPos);
            syncPosOrientBoxes("spectatorSpawnPos", draft.spectatorSpawnPos);
            syncVec3Boxes("playAreaOffset", draft.playAreaOffset);
            syncAabbBoxes("readyArea", draft.readyArea);
            syncAabbBoxes("playArea", draft.playArea);
            syncAabbBoxes("resetTemplateArea", draft.resetTemplateArea);
            syncAabbBoxes("resetPasteArea", draft.resetPasteArea);
            syncAabbBoxes("sceneArea", draft.sceneArea);
            setBox("sceneId", draft.sceneId == null ? "" : draft.sceneId);
            syncVec3Boxes("sceneDisplayOffset", draft.sceneDisplayOffset);
            setBox("roomCount", String.valueOf(draft.roomCount));
            parseError = null;
        } finally {
            syncingFromModel = false;
        }
    }

    private void setBox(String key, String value) {
        EditBox box = fieldBoxes.get(key);
        if (box != null) box.setValue(value == null ? "" : value);
    }

    private void syncVec3Boxes(String prefix, Vec3Data v) {
        Vec3Data safe = v == null ? new Vec3Data() : v;
        setBox(prefix + ".x", ServerMapConfigDraftBinder.formatNumber(safe.x));
        setBox(prefix + ".y", ServerMapConfigDraftBinder.formatNumber(safe.y));
        setBox(prefix + ".z", ServerMapConfigDraftBinder.formatNumber(safe.z));
    }

    private void syncPosOrientBoxes(String prefix, PosOrientData p) {
        PosOrientData safe = p == null ? new PosOrientData() : p;
        setBox(prefix + ".x", ServerMapConfigDraftBinder.formatNumber(safe.x));
        setBox(prefix + ".y", ServerMapConfigDraftBinder.formatNumber(safe.y));
        setBox(prefix + ".z", ServerMapConfigDraftBinder.formatNumber(safe.z));
        setBox(prefix + ".yaw", ServerMapConfigDraftBinder.formatFloat(safe.yaw));
        setBox(prefix + ".pitch", ServerMapConfigDraftBinder.formatFloat(safe.pitch));
    }

    private void syncAabbBoxes(String prefix, AabbData b) {
        AabbData safe = b == null ? new AabbData() : b;
        setBox(prefix + ".minX", ServerMapConfigDraftBinder.formatNumber(safe.minX));
        setBox(prefix + ".minY", ServerMapConfigDraftBinder.formatNumber(safe.minY));
        setBox(prefix + ".minZ", ServerMapConfigDraftBinder.formatNumber(safe.minZ));
        setBox(prefix + ".maxX", ServerMapConfigDraftBinder.formatNumber(safe.maxX));
        setBox(prefix + ".maxY", ServerMapConfigDraftBinder.formatNumber(safe.maxY));
        setBox(prefix + ".maxZ", ServerMapConfigDraftBinder.formatNumber(safe.maxZ));
    }

    public void flushBoxesToDraft() {
        if (syncingFromModel || draft == null) return;
        StringBuilder err = new StringBuilder();
        draft.deadInDarknessTime = parseIntField("deadInDarknessTime", "黑暗中死亡时间", draft.deadInDarknessTime, err);
        draft.gravityModifier = parseDoubleField("gravityModifier", "额外重力参数", draft.gravityModifier, err);
        draft.fallToDeathHeight = parseIntField("fallToDeathHeight", "致死跌落高度", draft.fallToDeathHeight, err);

        draft.fogEnd = parseFloatField("fogEnd", "雾气可见距离", draft.fogEnd, err);
        draft.time = parseLongField("time", "时间 tick", draft.time, err);

        draft.meetingVoteProcessorGlowingTime = parseIntField(
                "meetingVoteProcessorGlowingTime", "会议发光时长", draft.meetingVoteProcessorGlowingTime, err);
        EditBox fnBox = fieldBoxes.get("meetingVoteProcessorFunction");
        if (fnBox != null) draft.meetingVoteProcessorFunction = fnBox.getValue().trim();
        draft.meetingDiscussSeconds = parseIntField("meetingDiscussSeconds", "讨论时长", draft.meetingDiscussSeconds, err);
        draft.meetingCooldownSeconds = parseIntField("meetingCooldownSeconds", "会议冷却", draft.meetingCooldownSeconds, err);
        draft.meetingStartCooldown = parseIntField("meetingStartCooldown", "开局冷却", draft.meetingStartCooldown, err);
        draft.meetingSpeakCooldownSeconds = parseIntField("meetingSpeakCooldownSeconds", "发言冷却", draft.meetingSpeakCooldownSeconds, err);
        draft.bellMeetingStartCooldown = parseIntField("bellMeetingStartCooldown", "摇铃开局冷却", draft.bellMeetingStartCooldown, err);
        draft.bellMeetingCooldown = parseIntField("bellMeetingCooldown", "摇铃冷却", draft.bellMeetingCooldown, err);
        parseVec3Fields("meetingPosition", "会议地点坐标", draft.meetingPosition, err);
        parseAabbFields("meetingChairScanBox", "椅子扫描矩阵", draft.meetingChairScanBox, err);

        parsePosOrientFields("spawnPos", "玩家出生点", draft.spawnPos, err);
        parsePosOrientFields("spectatorSpawnPos", "旁观者出生点", draft.spectatorSpawnPos, err);
        parseVec3Fields("playAreaOffset", "游玩区偏移", draft.playAreaOffset, err);
        parseAabbFields("readyArea", "准备区域", draft.readyArea, err);
        parseAabbFields("playArea", "游玩区域", draft.playArea, err);
        parseAabbFields("resetTemplateArea", "重置模板区域", draft.resetTemplateArea, err);
        parseAabbFields("resetPasteArea", "重置粘贴区域", draft.resetPasteArea, err);
        parseAabbFields("sceneArea", "场景区域", draft.sceneArea, err);
        EditBox sceneIdBox = fieldBoxes.get("sceneId");
        if (sceneIdBox != null) draft.sceneId = sceneIdBox.getValue().trim();
        parseVec3Fields("sceneDisplayOffset", "场景显示偏移", draft.sceneDisplayOffset, err);
        draft.roomCount = parseIntField("roomCount", "房间数量", draft.roomCount, err);

        parseError = err.isEmpty() ? null : err.toString();
    }

    private int parseIntField(String key, String label, int fallback, StringBuilder err) {
        EditBox box = fieldBoxes.get(key);
        if (box == null) return fallback;
        Integer parsed = ServerMapConfigDraftBinder.tryParseInt(box.getValue());
        if (parsed == null) {
            if (err.isEmpty()) err.append(label).append("必须是有效整数");
            return fallback;
        }
        return parsed;
    }

    private long parseLongField(String key, String label, long fallback, StringBuilder err) {
        EditBox box = fieldBoxes.get(key);
        if (box == null) return fallback;
        Long parsed = ServerMapConfigDraftBinder.tryParseLong(box.getValue());
        if (parsed == null) {
            if (err.isEmpty()) err.append(label).append("必须是有效整数");
            return fallback;
        }
        return parsed;
    }

    private float parseFloatField(String key, String label, float fallback, StringBuilder err) {
        EditBox box = fieldBoxes.get(key);
        if (box == null) return fallback;
        Float parsed = ServerMapConfigDraftBinder.tryParseFloat(box.getValue());
        if (parsed == null) {
            if (err.isEmpty()) err.append(label).append("必须是有效数字");
            return fallback;
        }
        return parsed;
    }

    private double parseDoubleField(String key, String label, double fallback, StringBuilder err) {
        EditBox box = fieldBoxes.get(key);
        if (box == null) return fallback;
        Double parsed = ServerMapConfigDraftBinder.tryParseDouble(box.getValue());
        if (parsed == null) {
            if (err.isEmpty()) err.append(label).append("必须是有效数字");
            return fallback;
        }
        return parsed;
    }

    private void parseVec3Fields(String prefix, String label, Vec3Data target, StringBuilder err) {
        if (target == null) return;
        target.x = parseDoubleField(prefix + ".x", label + " X", target.x, err);
        target.y = parseDoubleField(prefix + ".y", label + " Y", target.y, err);
        target.z = parseDoubleField(prefix + ".z", label + " Z", target.z, err);
    }

    private void parsePosOrientFields(String prefix, String label, PosOrientData target, StringBuilder err) {
        if (target == null) return;
        target.x = parseDoubleField(prefix + ".x", label + " X", target.x, err);
        target.y = parseDoubleField(prefix + ".y", label + " Y", target.y, err);
        target.z = parseDoubleField(prefix + ".z", label + " Z", target.z, err);
        target.yaw = parseFloatField(prefix + ".yaw", label + " Yaw", target.yaw, err);
        target.pitch = parseFloatField(prefix + ".pitch", label + " Pitch", target.pitch, err);
    }

    private void parseAabbFields(String prefix, String label, AabbData target, StringBuilder err) {
        if (target == null) return;
        target.minX = parseDoubleField(prefix + ".minX", label + " MinX", target.minX, err);
        target.minY = parseDoubleField(prefix + ".minY", label + " MinY", target.minY, err);
        target.minZ = parseDoubleField(prefix + ".minZ", label + " MinZ", target.minZ, err);
        target.maxX = parseDoubleField(prefix + ".maxX", label + " MaxX", target.maxX, err);
        target.maxY = parseDoubleField(prefix + ".maxY", label + " MaxY", target.maxY, err);
        target.maxZ = parseDoubleField(prefix + ".maxZ", label + " MaxZ", target.maxZ, err);
    }

    private String computeValidationError() {
        if (parseError != null) return parseError;
        return draft == null ? null : draft.validate();
    }

    // ---------------- Render ----------------

    public void render(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int h) {
        ClientServerMapConfigSession.setListener(this);
        ClientServerMapConfigSession.checkTimeouts();
        ensureWidgets();
        refreshEditableFlags();
        toolbarHits.clear();
        scrollHits.clear();
        renderedEditBoxes.clear();
        tooltipRegions.clear();
        lastViewportBottom = y + h;

        if (!ClientServerMapConfigSession.isConnectedAndSupported()) {
            renderEmptyCard(g, x, y, w, h,
                    "服务器地图配置（需进入世界）",
                    "请先进入单人世界或连接支持哈比列车核心 2.2+ 协议的服务器，即可在此编辑 train_maps/*.json。",
                    false);
            return;
        }

        // Top toolbar
        renderToolbar(g, mx, my, x, y, w);

        int secBarY = y + TOOLBAR_H + 4;
        int secMouseX = mapDropdown.isOpen() ? -10000 : mx;
        int secMouseY = mapDropdown.isOpen() ? -10000 : my;
        sectionHitThisFrame = sectionBar.render(g, font, x, secBarY, w, activeSection, secMouseX, secMouseY);

        int bodyY = secBarY + SubTabBar.H + 4;
        int bodyH = Math.max(1, y + h - bodyY);

        if (ClientServerMapConfigSession.maps().isEmpty()) {
            String title = ClientServerMapConfigSession.isBusy() ? "正在同步服务器地图…" : "暂无可编辑的地图配置";
            String desc = !ClientServerMapConfigSession.statusMessage().isBlank()
                    ? ClientServerMapConfigSession.statusMessage()
                    : "服务器世界目录 train_maps/ 下未发现可用地图 JSON 文件，或当前账号缺少 OP2 权限。";
            renderEmptyCard(g, x, bodyY, w, bodyH, title, desc, ClientServerMapConfigSession.isStatusError());
        } else if (draft == null) {
            String title = ClientServerMapConfigSession.isReading() ? "正在读取地图配置…" : "未载入地图配置";
            String desc = !ClientServerMapConfigSession.statusMessage().isBlank()
                    ? ClientServerMapConfigSession.statusMessage()
                    : "点击上方下拉框选择一张地图，或点击“刷新”重新同步。";
            renderEmptyCard(g, x, bodyY, w, bodyH, title, desc, ClientServerMapConfigSession.isStatusError());
        } else {
            ScrollArea area = scrollAreas[activeSection];
            area.setBounds(x, bodyY, w, bodyH);
            g.enableScissor(x, bodyY, x + w, bodyY + bodyH);
            try {
                int contentX = x + PAD;
                int contentW = Math.max(60, w - PAD * 2 - 10);
                int startY = area.getContentY();
                int endY = switch (activeSection) {
                    case SECTION_MAP_ACTION -> renderMapAndAction(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                    case SECTION_VISUAL_SOUND -> renderVisualAndSound(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                    case SECTION_MEETING -> renderMeeting(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                    case SECTION_ITEMS_RULES -> renderItemsAndRules(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                    case SECTION_LISTS -> renderListsSection(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                    default -> renderSpatialAndRooms(g, secMouseX, secMouseY, delta, contentX, startY, contentW, bodyY, bodyY + bodyH);
                };
                area.setContentHeight(Math.max(0, endY - startY));
                area.render(g);
            } finally {
                g.disableScissor();
            }
        }
    }

    public boolean hasActiveOverlay() {
        return mapDropdown.isOpen();
    }

    /** Drawn after {@code ConfigMenuScreen} disables its content scissor so dropdowns and tooltips never clip. */
    public void renderOverlay(GuiGraphics g, int mx, int my, float delta) {
        int bottom = lastViewportBottom > 0 ? lastViewportBottom + 24 : Minecraft.getInstance().getWindow().getGuiScaledHeight() - 8;
        mapDropdown.renderOverlay(g, mx, my, delta, bottom);
        if (!mapDropdown.isOpen()) {
            for (TooltipRegion tip : tooltipRegions) {
                if (MenuTheme.inBounds(mx, my, tip.x(), tip.y(), tip.w(), tip.h())) {
                    List<FormattedCharSequence> lines = font.split(Component.literal(tip.text()), 240);
                    g.renderTooltip(font, lines, mx, my);
                    break;
                }
            }
        }
    }

    private void renderToolbar(GuiGraphics g, int mx, int my, int x, int y, int w) {
        MenuTheme.recessedWell(g, x, y, w, TOOLBAR_H);
        int innerX = x + 6;
        int innerW = Math.max(40, w - 12);
        int row1Y = y + 4;
        int btnH = 16;

        int revertW = 46;
        int refreshW = 46;
        int gap = 4;
        int dropW = Math.max(80, innerW - revertW - refreshW - gap * 2);

        mapDropdown.setEntries(ClientServerMapConfigSession.maps(), selectedMapId);
        mapDropdown.renderButton(g, mx, my, innerX, row1Y, dropW, btnH,
                !ClientServerMapConfigSession.maps().isEmpty());

        int refreshX = innerX + dropW + gap;
        boolean refreshHover = !mapDropdown.isOpen() && MenuTheme.inBounds(mx, my, refreshX, row1Y, refreshW, btnH);
        int refreshAccent = ClientServerMapConfigSession.hasConflict() ? MenuTheme.CORAL_WAX : MenuTheme.ACCENT_BLUE;
        MenuTheme.button(g, font, "刷新", refreshX, row1Y, refreshW, btnH,
                refreshAccent, !ClientServerMapConfigSession.isBusy(), refreshHover);
        toolbarHits.add(new ClickHit(refreshX, row1Y, refreshW, btnH, () -> {
            MenuSounds.playClick();
            ClientServerMapConfigSession.requestList();
            if (!selectedMapId.isBlank()) ClientServerMapConfigSession.requestRead(selectedMapId);
        }));

        int revertX = refreshX + refreshW + gap;
        boolean dirty = ServerMapConfigDraftBinder.isDirty(baseline, draft);
        boolean revertEnabled = dirty && ClientServerMapConfigSession.canEdit();
        boolean revertHover = !mapDropdown.isOpen() && revertEnabled
                && MenuTheme.inBounds(mx, my, revertX, row1Y, revertW, btnH);
        MenuTheme.button(g, font, "还原", revertX, row1Y, revertW, btnH,
                MenuTheme.BRASS_DIM, revertEnabled, revertHover);
        if (revertEnabled) {
            toolbarHits.add(new ClickHit(revertX, row1Y, revertW, btnH, () -> {
                MenuSounds.playClick();
                if (baseline != null) {
                    draft = baseline.copy();
                    syncBoxesFromDraft();
                    ClientServerMapConfigSession.setLocalStatus("已还原当前地图未保存的修改", false);
                }
            }));
        }

        // Row 2: concise status strip
        int row2Y = y + 23;
        int cursorX = innerX;
        int maxRight = innerX + innerW;
        cursorX = drawBadge(g, cursorX, row2Y, maxRight,
                ClientServerMapConfigSession.canEdit() ? "地图可写" : "只读 (无地图权限)",
                ClientServerMapConfigSession.canEdit() ? MenuTheme.EMERALD_WAX : MenuTheme.CORAL_WAX);
        if (!selectedMapId.isBlank()) {
            cursorX = drawBadge(g, cursorX, row2Y, maxRight,
                    ClientServerMapConfigSession.isLoadedMapCurrent() ? "★ 当前载入地图" : "非当前地图",
                    ClientServerMapConfigSession.isLoadedMapCurrent() ? MenuTheme.BRASS_HI : MenuTheme.TEXT_DIM);
        }
        if (ClientServerMapConfigSession.isMatchRunning()) {
            cursorX = drawBadge(g, cursorX, row2Y, maxRight, "对局中·仅写盘", MenuTheme.TUNGSTEN_GOLD);
        }
        if (dirty) {
            cursorX = drawBadge(g, cursorX, row2Y, maxRight, "● 未保存", MenuTheme.TUNGSTEN_GOLD);
        }
        String note = computeValidationError();
        boolean isErr = note != null;
        if (note == null) {
            note = ClientServerMapConfigSession.statusMessage();
            isErr = ClientServerMapConfigSession.isStatusError();
        }
        if (note != null && !note.isBlank() && maxRight - cursorX > 30) {
            String fit = font.plainSubstrByWidth(note, maxRight - cursorX);
            g.drawString(font, fit, cursorX, row2Y + 1, isErr ? MenuTheme.CORAL_WAX : MenuTheme.TEXT_SECONDARY, false);
        }
    }

    private int drawBadge(GuiGraphics g, int x, int y, int maxRight, String text, int color) {
        int tw = font.width(text);
        if (x + tw + 10 > maxRight) return x;
        g.fill(x, y, x + tw + 6, y + 11, MenuTheme.withAlpha(color, 0x28));
        g.drawString(font, text, x + 3, y + 1, color, false);
        return x + tw + 12;
    }

    private void renderEmptyCard(GuiGraphics g, int x, int y, int w, int h, String title, String desc, boolean error) {
        int cardW = Math.min(w - 20, 380);
        int cardH = 74;
        int cx = x + (w - cardW) / 2;
        int cy = y + Math.max(8, (h - cardH) / 2);
        MenuTheme.recessedWell(g, cx, cy, cardW, cardH);
        g.drawCenteredString(font, title, cx + cardW / 2, cy + 14, error ? MenuTheme.CORAL_WAX : MenuTheme.BRASS_HI);
        List<FormattedCharSequence> wrapped = font.split(Component.literal(desc), Math.max(60, cardW - 24));
        int ly = cy + 32;
        for (int i = 0; i < Math.min(3, wrapped.size()); i++) {
            g.drawCenteredString(font, wrapped.get(i), cx + cardW / 2, ly + i * 11, MenuTheme.TEXT_SECONDARY);
        }
    }

    // ---------------- Section 0: 地图与操作 ----------------

    private int renderMapAndAction(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        int cy = SectionHeader.render(g, font, x, y, w, "地图与重置", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "noReset", "跳过地图重置", draft.noReset,
                v -> draft.noReset = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "mustCopy", "重置时完整复制地图", draft.mustCopy,
                v -> draft.mustCopy = v, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "玩家移动与环境规则", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "canJump", "允许跳跃", draft.canJump,
                v -> draft.canJump = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "canInLava", "允许接触岩浆", draft.canInLava,
                v -> draft.canInLava = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "canSwim", "允许游泳（禁跳时水下上浮）", draft.canSwim,
                v -> draft.canSwim = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "canSimpleSwim", "允许简易溺水 1", draft.canSimpleSwim,
                v -> draft.canSimpleSwim = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "canUnderWater", "允许标准溺水 2", draft.canUnderWater,
                v -> draft.canUnderWater = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "allowInDeepWater", "允许严格溺水 3", draft.allowInDeepWater,
                v -> draft.allowInDeepWater = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "enableOxygenDrowning", "氧气耗尽溺亡", draft.enableOxygenDrowning,
                v -> draft.enableOxygenDrowning = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "killerNoDrowing", "狼人不会因缺氧窒息", draft.killerNoDrowing,
                v -> draft.killerNoDrowing = v, clipTop, clipBot);

        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "deadInDarknessTime", "黑暗中死亡时间 (tick, 0禁用)", 78, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "gravityModifier", "额外重力参数 (0为正常)", 78, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "fallToDeathHeight", "致死跌落高度 (0禁用)", 78, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "任务与状态栏", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "minigameQuestEnabled", "地图小游戏任务", draft.minigameQuestEnabled,
                v -> draft.minigameQuestEnabled = v, clipTop, clipBot);
        cy = drawEnumRow(g, mx, my, x, cy, w, "mapStatusBar", "地图状态栏类型",
                MapStatusBarType.values(), draft.mapStatusBar,
                val -> draft.mapStatusBar = val, clipTop, clipBot);
        return cy;
    }

    // ---------------- Section 1: 视觉与音效 ----------------

    private int renderVisualAndSound(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        int cy = SectionHeader.render(g, font, x, y, w, "天气与时间", ACCENT);
        cy = drawEnumRow(g, mx, my, x, cy, w, "weather", "天气",
                AreasSettings.MinecraftWeather.values(), draft.weather,
                val -> draft.weather = val, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "time", "时间 (tick, 默认 18000 午夜)", 86, clipTop, clipBot);

        // Time quick presets
        int presetH = 20;
        if (isVisible(cy, presetH, clipTop, clipBot)) {
            String[] presetLabels = {"黎明 0", "正午 6000", "黄昏 12000", "午夜 18000"};
            long[] presetTicks = {0L, 6000L, 12000L, 18000L};
            int gap = 4;
            int chipW = Math.max(44, (w - gap * 3) / 4);
            for (int i = 0; i < presetLabels.length; i++) {
                int bx = x + i * (chipW + gap);
                boolean active = draft.time == presetTicks[i];
                MenuTheme.chip(g, font, presetLabels[i], bx, cy, chipW, 16, ACCENT, active);
                long targetTick = presetTicks[i];
                addEditableClick(bx, cy, chipW, 16, () -> {
                    draft.time = targetTick;
                    setBox("time", String.valueOf(targetTick));
                });
            }
        }
        cy += presetH + 2;

        cy = drawToggleRow(g, mx, my, x, cy, w, "daylightCycle", "昼夜循环", draft.daylightCycle,
                v -> draft.daylightCycle = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "weatherCycle", "天气循环", draft.weatherCycle,
                v -> draft.weatherCycle = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "snowEnabled", "下雪效果", draft.snowEnabled,
                v -> draft.snowEnabled = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "sandEnabled", "沙尘暴效果", draft.sandEnabled,
                v -> draft.sandEnabled = v, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "全局雾效", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "fogEnabled", "雾气效果", draft.fogEnabled,
                v -> draft.fogEnabled = v, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "fogEnd", "雾气可见距离 (米)", 78, clipTop, clipBot);
        cy = drawEnumRow(g, mx, my, x, cy, w, "fogShape", "雾气形状",
                AreasSettings.FogShape.values(), draft.fogShape,
                val -> draft.fogShape = val, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "环境音效", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "haveOutsideSound", "外部环境音效", draft.haveOutsideSound,
                v -> draft.haveOutsideSound = v, clipTop, clipBot);
        cy = drawEnumRow(g, mx, my, x, cy, w, "sceneOutsideSound", "背景音效类型",
                AreasSettings.BackgroundAmbienceSound.values(), draft.sceneOutsideSound,
                val -> draft.sceneOutsideSound = val, clipTop, clipBot);
        return cy;
    }

    // ---------------- Section 2: 紧急会议 ----------------

    private int renderMeeting(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        int cy = SectionHeader.render(g, font, x, y, w, "会议与投票规则", ACCENT);
        cy = drawToggleRow(g, mx, my, x, cy, w, "meetingEnabled", "启用紧急会议系统", draft.meetingEnabled,
                v -> draft.meetingEnabled = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "meetingNoReporter", "会议不显示上报人", draft.meetingNoReporter,
                v -> draft.meetingNoReporter = v, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "meetingVoteEnabled", "启用会议投票", draft.meetingVoteEnabled,
                v -> draft.meetingVoteEnabled = v, clipTop, clipBot);
        cy = drawEnumRow(g, mx, my, x, cy, w, "meetingVoteProcessor", "投票结果处理方法",
                AreasSettings.VoteResultProcessor.values(), draft.meetingVoteProcessor,
                val -> draft.meetingVoteProcessor = val, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingVoteProcessorGlowingTime", "投票发光时长 (秒)", 74, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingVoteProcessorFunction", "投票处理函数 ID", Math.min(180, w / 2), clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "会议时长与摇铃冷却 (秒)", ACCENT);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingDiscussSeconds", "会议讨论时长", 74, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingCooldownSeconds", "会议冷却时间", 74, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingStartCooldown", "开局会议冷却", 74, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "meetingSpeakCooldownSeconds", "举手发言冷却", 74, clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "bellMeetingEnabled", "启用摇铃会议", draft.bellMeetingEnabled,
                v -> draft.bellMeetingEnabled = v, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "bellMeetingStartCooldown", "摇铃开局冷却", 74, clipTop, clipBot);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "bellMeetingCooldown", "摇铃会议冷却", 74, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "会议地点与椅子扫描矩阵", ACCENT);
        cy = drawVec3Card(g, mx, my, delta, x, cy, w, "meetingPosition", "会议地点坐标", true,
                () -> {
                    var pose = ServerMapConfigDraftBinder.currentPlayerPose();
                    if (pose != null) {
                        draft.meetingPosition.x = pose.x();
                        draft.meetingPosition.y = pose.y();
                        draft.meetingPosition.z = pose.z();
                        syncVec3Boxes("meetingPosition", draft.meetingPosition);
                    }
                }, clipTop, clipBot);
        cy = drawAabbCard(g, mx, my, delta, x, cy, w, "meetingChairScanBox",
                "椅子扫描矩阵（相对会议点，不宜过大）", false, clipTop, clipBot);
        return cy;
    }

    // ---------------- Section 3: 物品与规则 ----------------

    private int renderItemsAndRules(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        boolean canEdit = ClientServerMapConfigSession.canEdit();
        int cy = SectionHeader.render(g, font, x, y, w, "初始物品 (initialItems · 物品ID;数量)", ACCENT);

        // Add row for initialItems
        int composerH = 22;
        if (isVisible(cy, composerH, clipTop, clipBot)) {
            int btnW = 44;
            int cntW = 42;
            int idW = Math.max(60, w - btnW - cntW - 12);
            renderBox(g, mx, my, delta, addItemIdBox, x, cy + 3, idW);
            renderBox(g, mx, my, delta, addItemCountBox, x + idW + 4, cy + 3, cntW);
            int bx = x + idW + cntW + 8;
            MenuTheme.button(g, font, "添加", bx, cy + 2, btnW, 16, MenuTheme.EMERALD_WAX, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, cy + 2, btnW, 16));
            addEditableClick(bx, cy + 2, btnW, 16, () -> {
                String id = addItemIdBox.getValue().trim();
                String cnt = addItemCountBox.getValue().trim();
                String combined = id.contains(";") ? id : (id + ";" + (cnt.isEmpty() ? "1" : cnt));
                if (!MapInitialItems.validEntry(combined)) {
                    ClientServerMapConfigSession.setLocalStatus("初始物品格式无效，示例：minecraft:bread;2", true);
                    return;
                }
                draft.initialItems.add(combined);
                addItemIdBox.setValue("");
                addItemCountBox.setValue("1");
                ClientServerMapConfigSession.setLocalStatus("", false);
            });
        }
        cy += composerH + 2;

        if (draft.initialItems.isEmpty()) {
            cy = drawMutedHint(g, x, cy, "暂无初始物品条目", clipTop, clipBot);
        } else {
            for (int i = 0; i < draft.initialItems.size(); i++) {
                final int idx = i;
                String item = draft.initialItems.get(i);
                cy = drawRemovableRow(g, mx, my, x, cy, w, item, "移除", () -> draft.initialItems.remove(idx), clipTop, clipBot);
            }
        }

        cy += 6;
        cy = SectionHeader.render(g, font, x, cy, w, "场景药水效果 (mobEffects · 药水ID,等级)", ACCENT);
        if (isVisible(cy, composerH, clipTop, clipBot)) {
            int btnW = 44;
            int ampW = 42;
            int idW = Math.max(60, w - btnW - ampW - 12);
            renderBox(g, mx, my, delta, addEffectIdBox, x, cy + 3, idW);
            renderBox(g, mx, my, delta, addEffectAmpBox, x + idW + 4, cy + 3, ampW);
            int bx = x + idW + ampW + 8;
            MenuTheme.button(g, font, "添加", bx, cy + 2, btnW, 16, MenuTheme.EMERALD_WAX, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, cy + 2, btnW, 16));
            addEditableClick(bx, cy + 2, btnW, 16, () -> {
                String id = addEffectIdBox.getValue().trim();
                String amp = addEffectAmpBox.getValue().trim();
                String combined = id.contains(",") ? id : (id + "," + (amp.isEmpty() ? "0" : amp));
                String err = ServerMapConfigModel.validateMobEffectEntry(combined);
                if (err != null) {
                    ClientServerMapConfigSession.setLocalStatus(err, true);
                    return;
                }
                draft.mobEffects.add(combined);
                addEffectIdBox.setValue("");
                addEffectAmpBox.setValue("0");
                ClientServerMapConfigSession.setLocalStatus("", false);
            });
        }
        cy += composerH + 2;

        if (draft.mobEffects.isEmpty()) {
            cy = drawMutedHint(g, x, cy, "暂无场景药水效果", clipTop, clipBot);
        } else {
            for (int i = 0; i < draft.mobEffects.size(); i++) {
                final int idx = i;
                String effect = draft.mobEffects.get(i);
                cy = drawRemovableRow(g, mx, my, x, cy, w, effect, "移除", () -> draft.mobEffects.remove(idx), clipTop, clipBot);
            }
        }

        cy += 6;
        cy = SectionHeader.render(g, font, x, cy, w, "禁止踩踏方块 (bannedBlock · 方块ID / 非杀手 / 杀手 tick)", ACCENT);
        if (isVisible(cy, composerH, clipTop, clipBot)) {
            int btnW = 44;
            int tW = 42;
            int idW = Math.max(54, w - btnW - tW * 2 - 16);
            renderBox(g, mx, my, delta, addBlockIdBox, x, cy + 3, idW);
            renderBox(g, mx, my, delta, addBlockInnoBox, x + idW + 4, cy + 3, tW);
            renderBox(g, mx, my, delta, addBlockKillerBox, x + idW + tW + 8, cy + 3, tW);
            int bx = x + idW + tW * 2 + 12;
            MenuTheme.button(g, font, "添加", bx, cy + 2, btnW, 16, MenuTheme.EMERALD_WAX, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, cy + 2, btnW, 16));
            addEditableClick(bx, cy + 2, btnW, 16, () -> {
                String bid = addBlockIdBox.getValue().trim().toLowerCase(Locale.ROOT);
                Integer inno = ServerMapConfigDraftBinder.tryParseInt(addBlockInnoBox.getValue());
                Integer killer = ServerMapConfigDraftBinder.tryParseInt(addBlockKillerBox.getValue());
                if (bid.isEmpty() || !bid.contains(":") || inno == null || killer == null) {
                    ClientServerMapConfigSession.setLocalStatus("请填写有效方块 ID (namespace:path) 与整数 tick（-1 为禁用）", true);
                    return;
                }
                draft.bannedBlock.add(new BlockedBlockEntry(bid, inno, killer));
                addBlockIdBox.setValue("");
                ClientServerMapConfigSession.setLocalStatus("", false);
            });
        }
        cy += composerH + 2;

        if (draft.bannedBlock.isEmpty()) {
            cy = drawMutedHint(g, x, cy, "暂无禁止踩踏方块规则（-1 表示对应阵营不触发）", clipTop, clipBot);
        } else {
            for (int i = 0; i < draft.bannedBlock.size(); i++) {
                final int idx = i;
                BlockedBlockEntry entry = draft.bannedBlock.get(i);
                String text = entry.blockId + "   非杀手:" + entry.deathTimeForInnocent
                        + "t  杀手:" + entry.deathTimeForKillers + "t";
                cy = drawRemovableRow(g, mx, my, x, cy, w, text, "移除", () -> draft.bannedBlock.remove(idx), clipTop, clipBot);
            }
        }
        return cy;
    }

    // ---------------- Section 4: 禁用与名单 ----------------

    private int renderListsSection(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        ensureCatalogsLoaded();
        int cy = y;
        if (isVisible(cy, 20, clipTop, clipBot)) {
            g.drawString(font, "筛选:", x, cy + 4, MenuTheme.TEXT_SECONDARY, false);
            renderBox(g, mx, my, delta, listFilterBox, x + 34, cy + 2, Math.max(80, w - 34));
        }
        cy += 22;
        String filter = listFilterBox.getValue() == null ? "" : listFilterBox.getValue().trim().toLowerCase(Locale.ROOT);

        cy = SectionHeader.render(g, font, x, cy, w, "支持的游戏模式 (gameModes · 空=不限制)", ACCENT);
        cy = drawCatalogChecklist(g, mx, my, delta, x, cy, w, cachedModes, draft.gameModes,
                addCustomModeBox, filter, MenuTheme.EMERALD_WAX, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "禁用的常规任务 (disabledTasks)", ACCENT);
        cy = drawCatalogChecklist(g, mx, my, delta, x, cy, w, cachedTasks, draft.disabledTasks,
                addCustomTaskBox, filter, MenuTheme.CORAL_WAX, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "启用的场景任务 (enableSceneTask)", ACCENT);
        cy = drawCatalogChecklist(g, mx, my, delta, x, cy, w, cachedSceneTasks, draft.enableSceneTask,
                addCustomSceneTaskBox, filter, MenuTheme.EMERALD_WAX, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "禁用的职业 (disabledRoles · 已禁 " + draft.disabledRoles.size() + ")", ACCENT);
        cy = drawCatalogChecklist(g, mx, my, delta, x, cy, w, cachedRoles, draft.disabledRoles,
                addCustomRoleBox, filter, MenuTheme.CORAL_WAX, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "禁用的修饰符 (disabledModifiers · 已禁 " + draft.disabledModifiers.size() + ")", ACCENT);
        cy = drawCatalogChecklist(g, mx, my, delta, x, cy, w, cachedModifiers, draft.disabledModifiers,
                addCustomModBox, filter, MenuTheme.CORAL_WAX, clipTop, clipBot);
        return cy;
    }

    private void ensureCatalogsLoaded() {
        if (cachedTasks == null) cachedTasks = ServerMapConfigDraftBinder.discoverStandardTasks();
        if (cachedSceneTasks == null) cachedSceneTasks = ServerMapConfigDraftBinder.discoverSceneTasks();
        if (cachedRoles == null) cachedRoles = ServerMapConfigDraftBinder.discoverRoles();
        if (cachedModifiers == null) cachedModifiers = ServerMapConfigDraftBinder.discoverModifiers();
        if (cachedModes == null) cachedModes = ServerMapConfigDraftBinder.discoverGameModes();
    }

    private int drawCatalogChecklist(GuiGraphics g, int mx, int my, float delta, int x, int y, int w,
                                     List<ServerMapConfigDraftBinder.CatalogOption> catalog,
                                     List<String> targetList, EditBox customBox, String filter,
                                     int activeColor, int clipTop, int clipBot) {
        int cy = y;
        boolean canEdit = ClientServerMapConfigSession.canEdit();

        // Build unified list (catalog + any custom entries currently in targetList)
        List<ServerMapConfigDraftBinder.CatalogOption> display = new ArrayList<>();
        List<String> knownIds = new ArrayList<>();
        if (catalog != null) {
            for (var opt : catalog) {
                knownIds.add(opt.id());
                if (matchesFilter(opt.id(), opt.label(), filter)) display.add(opt);
            }
        }
        for (String existing : targetList) {
            if (!knownIds.contains(existing) && matchesFilter(existing, existing, filter)) {
                display.add(new ServerMapConfigDraftBinder.CatalogOption(existing, existing));
            }
        }

        // Grid of toggle chips
        int cols = Math.max(2, Math.min(4, w / 96));
        int gap = 4;
        int cellW = Math.max(40, (w - gap * (cols - 1)) / cols);
        int cellH = 18;
        int col = 0;
        for (var opt : display) {
            int cx = x + col * (cellW + gap);
            boolean active = containsId(targetList, opt.id());
            if (isVisible(cy, cellH, clipTop, clipBot)) {
                boolean hover = MenuTheme.inBounds(mx, my, cx, cy, cellW, cellH);
                MenuTheme.chip(g, font, opt.label(), cx, cy, cellW, cellH,
                        active ? activeColor : MenuTheme.BRASS_DIM, active);
                if (hover) {
                    tooltipRegions.add(new TooltipRegion(cx, cy, cellW, cellH,
                            opt.label() + "\nID: " + opt.id() + "\n状态: " + (active ? "已选中" : "未选中")));
                }
                addEditableClick(cx, cy, cellW, cellH, () -> toggleId(targetList, opt.id()));
            }
            col++;
            if (col >= cols) {
                col = 0;
                cy += cellH + 3;
            }
        }
        if (col > 0) cy += cellH + 3;
        if (display.isEmpty()) {
            cy = drawMutedHint(g, x, cy, "无匹配项", clipTop, clipBot);
        }

        // Custom add bar
        if (isVisible(cy, 20, clipTop, clipBot)) {
            int btnW = 46;
            int boxW = Math.max(60, w - btnW - 4);
            renderBox(g, mx, my, delta, customBox, x, cy + 2, boxW);
            int bx = x + boxW + 4;
            MenuTheme.button(g, font, "添加", bx, cy + 1, btnW, 16, MenuTheme.ACCENT_BLUE, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, cy + 1, btnW, 16));
            addEditableClick(bx, cy + 1, btnW, 16, () -> {
                String val = customBox.getValue().trim();
                if (!val.isEmpty() && !containsId(targetList, val)) {
                    targetList.add(val);
                    customBox.setValue("");
                }
            });
        }
        cy += 22;
        return cy;
    }

    private static boolean matchesFilter(String id, String label, String filter) {
        if (filter == null || filter.isEmpty()) return true;
        return (id != null && id.toLowerCase(Locale.ROOT).contains(filter))
                || (label != null && label.toLowerCase(Locale.ROOT).contains(filter));
    }

    private static boolean containsId(List<String> list, String id) {
        if (list == null || id == null) return false;
        if (list.contains(id)) return true;
        int colon = id.indexOf(':');
        if (colon >= 0) {
            String path = id.substring(colon + 1);
            return list.contains(path);
        }
        return false;
    }

    private static void toggleId(List<String> list, String id) {
        if (list.remove(id)) return;
        int colon = id.indexOf(':');
        if (colon >= 0 && list.remove(id.substring(colon + 1))) return;
        list.add(id);
    }

    // ---------------- Section 5: 空间与房间 ----------------

    private int renderSpatialAndRooms(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int clipTop, int clipBot) {
        boolean canEdit = ClientServerMapConfigSession.canEdit();
        int cy = SectionHeader.render(g, font, x, y, w, "出生点与游玩区偏移", ACCENT);
        cy = drawPosOrientCard(g, mx, my, delta, x, cy, w, "spawnPos", "玩家出生点 (spawnPos)", draft.spawnPos, clipTop, clipBot);
        cy = drawPosOrientCard(g, mx, my, delta, x, cy, w, "spectatorSpawnPos", "旁观者出生点 (spectatorSpawnPos)", draft.spectatorSpawnPos, clipTop, clipBot);
        cy = drawVec3Card(g, mx, my, delta, x, cy, w, "playAreaOffset", "游玩区偏移 (playAreaOffset)", false, null, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "地图区域边界 (AABB)", ACCENT);
        cy = drawAabbCard(g, mx, my, delta, x, cy, w, "readyArea", "准备区域 (readyArea)", true, clipTop, clipBot);
        cy = drawAabbCard(g, mx, my, delta, x, cy, w, "playArea", "游玩区域 (playArea)", true, clipTop, clipBot);
        cy = drawAabbCard(g, mx, my, delta, x, cy, w, "resetTemplateArea", "重置模板区域 (resetTemplateArea)", true, clipTop, clipBot);
        cy = drawAabbCard(g, mx, my, delta, x, cy, w, "resetPasteArea", "重置粘贴区域 (resetPasteArea)", true, clipTop, clipBot);

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "场景区域与滚动绑定", ACCENT);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "sceneId", "场景库 ID (scene · 非空优先于场景区)", Math.min(160, w / 2), clipTop, clipBot);
        cy = drawToggleRow(g, mx, my, x, cy, w, "sceneAreaConfigured", "启用地图内嵌场景区 (sceneArea)", draft.sceneAreaConfigured,
                v -> {
                    draft.sceneAreaConfigured = v;
                    if (v && draft.sceneScroll == AreasWorldComponent.ScrollAxis.NONE) {
                        draft.sceneScroll = AreasWorldComponent.ScrollAxis.X;
                    }
                }, clipTop, clipBot);
        if (draft.sceneAreaConfigured && (draft.sceneId == null || draft.sceneId.isBlank())) {
            cy = drawEnumRow(g, mx, my, x, cy, w, "sceneScroll", "场景滚动轴",
                    AreasWorldComponent.ScrollAxis.values(), draft.sceneScroll,
                    val -> draft.sceneScroll = val, clipTop, clipBot);
            cy = drawAabbCard(g, mx, my, delta, x, cy, w, "sceneArea", "场景区域 (sceneArea)", true, clipTop, clipBot);
            cy = drawVec3Card(g, mx, my, delta, x, cy, w, "sceneDisplayOffset", "场景显示偏移 (sceneDisplayOffset)", false, null, clipTop, clipBot);
        }

        cy += 4;
        cy = SectionHeader.render(g, font, x, cy, w, "房间配置 (roomCount / roomPositions)", ACCENT);
        cy = drawFieldRow(g, mx, my, delta, x, cy, w, "roomCount", "房间总数 (1–512)", 64, clipTop, clipBot);

        // Room add/update bar
        int cardH = 42;
        if (isVisible(cy, cardH, clipTop, clipBot)) {
            MenuTheme.recessedWell(g, x, cy, w, cardH);
            int ix = x + 6;
            int iw = w - 12;
            int ry1 = cy + 4;
            int fillW = 72;
            int saveW = 62;
            g.drawString(font, "添加/更新房间坐标", ix, ry1 + 3, MenuTheme.TEXT_SECONDARY, false);
            int fillX = ix + iw - fillW - saveW - 4;
            int saveX = ix + iw - saveW;
            MenuTheme.button(g, font, "填入当前", fillX, ry1, fillW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, fillX, ry1, fillW, 15));
            addEditableClick(fillX, ry1, fillW, 15, () -> {
                var pose = ServerMapConfigDraftBinder.currentPlayerPose();
                if (pose != null) {
                    addRoomXBox.setValue(String.valueOf(pose.blockX()));
                    addRoomYBox.setValue(String.valueOf(pose.blockY()));
                    addRoomZBox.setValue(String.valueOf(pose.blockZ()));
                }
            });
            MenuTheme.button(g, font, "写入房间", saveX, ry1, saveW, 15, MenuTheme.EMERALD_WAX, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, saveX, ry1, saveW, 15));
            addEditableClick(saveX, ry1, saveW, 15, () -> {
                Integer rid = ServerMapConfigDraftBinder.tryParseInt(addRoomIdBox.getValue());
                Double rx = ServerMapConfigDraftBinder.tryParseDouble(addRoomXBox.getValue());
                Double ry = ServerMapConfigDraftBinder.tryParseDouble(addRoomYBox.getValue());
                Double rz = ServerMapConfigDraftBinder.tryParseDouble(addRoomZBox.getValue());
                if (rid == null || rid < 1 || rid > Math.max(1, draft.roomCount)
                        || rx == null || ry == null || rz == null) {
                    ClientServerMapConfigSession.setLocalStatus(
                            "房间号须在 1–" + Math.max(1, draft.roomCount) + " 且 XYZ 为有效数字", true);
                    return;
                }
                draft.roomPositions.put(rid, new Vec3Data(rx, ry, rz));
                addRoomIdBox.setValue(String.valueOf(Math.min(Math.max(1, draft.roomCount), rid + 1)));
                ClientServerMapConfigSession.setLocalStatus("", false);
            });

            int ry2 = cy + 23;
            int idW = 36;
            int coordW = Math.max(36, (iw - idW - 44) / 3);
            g.drawString(font, "#", ix, ry2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, addRoomIdBox, ix + 8, ry2, idW);
            int cx = ix + 12 + idW;
            g.drawString(font, "X", cx, ry2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, addRoomXBox, cx + 9, ry2, coordW);
            cx += 13 + coordW;
            g.drawString(font, "Y", cx, ry2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, addRoomYBox, cx + 9, ry2, coordW);
            cx += 13 + coordW;
            g.drawString(font, "Z", cx, ry2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, addRoomZBox, cx + 9, ry2, coordW);
        }
        cy += cardH + 4;

        if (draft.roomPositions.isEmpty()) {
            cy = drawMutedHint(g, x, cy, "暂无房间坐标条目", clipTop, clipBot);
        } else {
            TreeMap<Integer, Vec3Data> sorted = new TreeMap<>(draft.roomPositions);
            for (var entry : sorted.entrySet()) {
                int rid = entry.getKey();
                Vec3Data pos = entry.getValue();
                if (isVisible(cy, ROW_H, clipTop, clipBot)) {
                    boolean hover = MenuTheme.inBounds(mx, my, x, cy, w, ROW_H - 2);
                    MenuTheme.row(g, x, cy, w, ROW_H - 2, hover, false);
                    boolean outOfRange = rid < 1 || rid > draft.roomCount;
                    String label = "房间 #" + rid + "  ("
                            + ServerMapConfigDraftBinder.formatNumber(pos.x) + ", "
                            + ServerMapConfigDraftBinder.formatNumber(pos.y) + ", "
                            + ServerMapConfigDraftBinder.formatNumber(pos.z) + ")"
                            + (outOfRange ? " [超出数量]" : "");
                    int delW = 38;
                    int setW = 58;
                    int delX = x + w - delW - 4;
                    int setX = delX - setW - 4;
                    g.drawString(font, font.plainSubstrByWidth(label, Math.max(30, setX - x - 10)),
                            x + 6, cy + 6, outOfRange ? MenuTheme.CORAL_WAX : MenuTheme.TEXT_PRIMARY, false);
                    MenuTheme.button(g, font, "设为当前", setX, cy + 2, setW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                            canEdit && MenuTheme.inBounds(mx, my, setX, cy + 2, setW, 15));
                    addEditableClick(setX, cy + 2, setW, 15, () -> {
                        var pose = ServerMapConfigDraftBinder.currentPlayerPose();
                        if (pose != null) {
                            draft.roomPositions.put(rid, new Vec3Data(pose.blockX(), pose.blockY(), pose.blockZ()));
                        }
                    });
                    MenuTheme.button(g, font, "删除", delX, cy + 2, delW, 15, MenuTheme.CORAL_WAX, canEdit,
                            canEdit && MenuTheme.inBounds(mx, my, delX, cy + 2, delW, 15));
                    addEditableClick(delX, cy + 2, delW, 15, () -> draft.roomPositions.remove(rid));
                }
                cy += ROW_H;
            }
        }
        return cy;
    }

    // ---------------- Reusable Nocturnal Brass form rows ----------------

    private int drawToggleRow(GuiGraphics g, int mx, int my, int x, int y, int w,
                              String settingKey, String fallbackLabel, boolean value,
                              Consumer<Boolean> setter, int clipTop, int clipBot) {
        if (isVisible(y, ROW_H, clipTop, clipBot)) {
            boolean hover = MenuTheme.inBounds(mx, my, x, y, w, ROW_H - 2);
            MenuTheme.row(g, x, y, w, ROW_H - 2, hover, false);
            String label = resolveSettingLabel(settingKey, fallbackLabel);
            int pillW = 74;
            int pillX = x + w - pillW - 6;
            g.drawString(font, font.plainSubstrByWidth(label, Math.max(30, pillX - x - 12)),
                    x + 7, y + 6, MenuTheme.TEXT_PRIMARY, false);
            PillToggle.render(g, font, pillX, y + 2, pillW, 16, value, "已开启", "已关闭");
            addEditableClick(x, y, w, ROW_H - 2, () -> setter.accept(!value));
            registerSettingTooltip(settingKey, x, y, w, ROW_H - 2);
        }
        return y + ROW_H;
    }

    private int drawFieldRow(GuiGraphics g, int mx, int my, float delta, int x, int y, int w,
                             String fieldKey, String fallbackLabel, int boxW, int clipTop, int clipBot) {
        EditBox box = fieldBoxes.get(fieldKey);
        if (isVisible(y, ROW_H, clipTop, clipBot)) {
            boolean hover = MenuTheme.inBounds(mx, my, x, y, w, ROW_H - 2);
            MenuTheme.row(g, x, y, w, ROW_H - 2, hover, false);
            String label = resolveSettingLabel(fieldKey, fallbackLabel);
            int actualW = Math.min(boxW, Math.max(46, w / 2));
            int bx = x + w - actualW - 6;
            g.drawString(font, font.plainSubstrByWidth(label, Math.max(30, bx - x - 12)),
                    x + 7, y + 6, MenuTheme.TEXT_PRIMARY, false);
            if (box != null) renderBox(g, mx, my, delta, box, bx, y + 3, actualW);
            registerSettingTooltip(fieldKey, x, y, Math.max(20, bx - x), ROW_H - 2);
        }
        return y + ROW_H;
    }

    private <E extends Enum<E>> int drawEnumRow(GuiGraphics g, int mx, int my, int x, int y, int w,
                                                String settingKey, String fallbackLabel,
                                                E[] constants, E current, Consumer<E> setter,
                                                int clipTop, int clipBot) {
        int gap = 4;
        int cols = Math.min(constants.length, Math.max(2, (w - 12) / 68));
        int rows = (constants.length + cols - 1) / cols;
        int totalH = 18 + rows * 19 + 4;
        if (isVisible(y, totalH, clipTop, clipBot)) {
            MenuTheme.recessedWell(g, x, y, w, totalH);
            String label = resolveSettingLabel(settingKey, fallbackLabel);
            g.drawString(font, font.plainSubstrByWidth(label, w - 14), x + 7, y + 5, MenuTheme.TEXT_SECONDARY, false);
            registerSettingTooltip(settingKey, x, y, w, 16);

            int chipAreaW = w - 14;
            int chipW = Math.max(40, (chipAreaW - gap * (cols - 1)) / cols);
            for (int i = 0; i < constants.length; i++) {
                E constant = constants[i];
                int r = i / cols;
                int c = i % cols;
                int cx = x + 7 + c * (chipW + gap);
                int cy = y + 18 + r * 19;
                boolean active = constant == current;
                String enumLabel = resolveEnumLabel(settingKey, constant);
                MenuTheme.chip(g, font, enumLabel, cx, cy, chipW, 16, ACCENT, active);
                addEditableClick(cx, cy, chipW, 16, () -> setter.accept(constant));
            }
        }
        return y + totalH + 3;
    }

    private int drawVec3Card(GuiGraphics g, int mx, int my, float delta, int x, int y, int w,
                             String prefix, String title, boolean allowFillCurrent,
                             Runnable onFillCurrent, int clipTop, int clipBot) {
        int cardH = 40;
        if (isVisible(y, cardH, clipTop, clipBot)) {
            boolean canEdit = ClientServerMapConfigSession.canEdit();
            MenuTheme.recessedWell(g, x, y, w, cardH);
            int ix = x + 7;
            int iw = w - 14;
            int btnW = allowFillCurrent ? 86 : 0;
            g.drawString(font, font.plainSubstrByWidth(title, Math.max(30, iw - btnW - 6)),
                    ix, y + 5, MenuTheme.TEXT_PRIMARY, false);
            if (allowFillCurrent && onFillCurrent != null) {
                int bx = ix + iw - btnW;
                MenuTheme.button(g, font, "填入当前坐标", bx, y + 3, btnW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                        canEdit && MenuTheme.inBounds(mx, my, bx, y + 3, btnW, 15));
                addEditableClick(bx, y + 3, btnW, 15, onFillCurrent);
            }
            int fy = y + 21;
            int cellW = Math.max(36, (iw - 38) / 3);
            drawAxisField(g, mx, my, delta, ix, fy, cellW, "X", prefix + ".x");
            drawAxisField(g, mx, my, delta, ix + cellW + 14, fy, cellW, "Y", prefix + ".y");
            drawAxisField(g, mx, my, delta, ix + (cellW + 14) * 2, fy, cellW, "Z", prefix + ".z");
        }
        return y + cardH + 3;
    }

    private int drawPosOrientCard(GuiGraphics g, int mx, int my, float delta, int x, int y, int w,
                                  String prefix, String title, PosOrientData target, int clipTop, int clipBot) {
        int cardH = 58;
        if (isVisible(y, cardH, clipTop, clipBot)) {
            boolean canEdit = ClientServerMapConfigSession.canEdit();
            MenuTheme.recessedWell(g, x, y, w, cardH);
            int ix = x + 7;
            int iw = w - 14;
            int btnW = 104;
            g.drawString(font, font.plainSubstrByWidth(title, Math.max(30, iw - btnW - 6)),
                    ix, y + 5, MenuTheme.TEXT_PRIMARY, false);
            int bx = ix + iw - btnW;
            MenuTheme.button(g, font, "填入位置与朝向", bx, y + 3, btnW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, y + 3, btnW, 15));
            addEditableClick(bx, y + 3, btnW, 15, () -> {
                var pose = ServerMapConfigDraftBinder.currentPlayerPose();
                if (pose != null && target != null) {
                    target.x = pose.x();
                    target.y = pose.y();
                    target.z = pose.z();
                    target.yaw = pose.yaw();
                    target.pitch = pose.pitch();
                    syncPosOrientBoxes(prefix, target);
                }
            });

            int fy1 = y + 21;
            int cellW = Math.max(36, (iw - 38) / 3);
            drawAxisField(g, mx, my, delta, ix, fy1, cellW, "X", prefix + ".x");
            drawAxisField(g, mx, my, delta, ix + cellW + 14, fy1, cellW, "Y", prefix + ".y");
            drawAxisField(g, mx, my, delta, ix + (cellW + 14) * 2, fy1, cellW, "Z", prefix + ".z");

            int fy2 = y + 39;
            int halfW = Math.max(46, (iw - 64) / 2);
            g.drawString(font, "Yaw", ix, fy2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, fieldBoxes.get(prefix + ".yaw"), ix + 24, fy2, halfW);
            int px = ix + 32 + halfW;
            g.drawString(font, "Pitch", px, fy2 + 3, MenuTheme.TEXT_DIM, false);
            renderBox(g, mx, my, delta, fieldBoxes.get(prefix + ".pitch"), px + 30, fy2, halfW);
        }
        return y + cardH + 3;
    }

    private int drawAabbCard(GuiGraphics g, int mx, int my, float delta, int x, int y, int w,
                             String prefix, String title, boolean allowFillCurrent, int clipTop, int clipBot) {
        int cardH = 58;
        if (isVisible(y, cardH, clipTop, clipBot)) {
            boolean canEdit = ClientServerMapConfigSession.canEdit();
            MenuTheme.recessedWell(g, x, y, w, cardH);
            int ix = x + 7;
            int iw = w - 14;
            int btnW = allowFillCurrent ? 54 : 0;
            int btnsTotal = allowFillCurrent ? btnW * 2 + 4 : 0;
            g.drawString(font, font.plainSubstrByWidth(title, Math.max(30, iw - btnsTotal - 6)),
                    ix, y + 5, MenuTheme.TEXT_PRIMARY, false);
            registerSettingTooltip(prefix, x, y, Math.max(30, iw - btnsTotal), 16);

            if (allowFillCurrent) {
                int minBtnX = ix + iw - btnsTotal;
                int maxBtnX = minBtnX + btnW + 4;
                MenuTheme.button(g, font, "设Min", minBtnX, y + 3, btnW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                        canEdit && MenuTheme.inBounds(mx, my, minBtnX, y + 3, btnW, 15));
                addEditableClick(minBtnX, y + 3, btnW, 15, () -> fillAabbCorner(prefix, true));
                MenuTheme.button(g, font, "设Max", maxBtnX, y + 3, btnW, 15, MenuTheme.ACCENT_BLUE, canEdit,
                        canEdit && MenuTheme.inBounds(mx, my, maxBtnX, y + 3, btnW, 15));
                addEditableClick(maxBtnX, y + 3, btnW, 15, () -> fillAabbCorner(prefix, false));
            }

            int labelW = 24;
            int coordW = Math.max(32, (iw - labelW - 36) / 3);
            int fy1 = y + 21;
            g.drawString(font, "Min", ix, fy1 + 3, MenuTheme.TEXT_SECONDARY, false);
            int sx = ix + labelW;
            drawAxisField(g, mx, my, delta, sx, fy1, coordW, "X", prefix + ".minX");
            drawAxisField(g, mx, my, delta, sx + coordW + 12, fy1, coordW, "Y", prefix + ".minY");
            drawAxisField(g, mx, my, delta, sx + (coordW + 12) * 2, fy1, coordW, "Z", prefix + ".minZ");

            int fy2 = y + 39;
            g.drawString(font, "Max", ix, fy2 + 3, MenuTheme.TEXT_SECONDARY, false);
            drawAxisField(g, mx, my, delta, sx, fy2, coordW, "X", prefix + ".maxX");
            drawAxisField(g, mx, my, delta, sx + coordW + 12, fy2, coordW, "Y", prefix + ".maxY");
            drawAxisField(g, mx, my, delta, sx + (coordW + 12) * 2, fy2, coordW, "Z", prefix + ".maxZ");
        }
        return y + cardH + 3;
    }

    private void fillAabbCorner(String prefix, boolean isMin) {
        var pose = ServerMapConfigDraftBinder.currentPlayerPose();
        if (pose == null) return;
        String suffix = isMin ? ".min" : ".max";
        setBox(prefix + suffix + "X", String.valueOf(pose.blockX()));
        setBox(prefix + suffix + "Y", String.valueOf(pose.blockY()));
        setBox(prefix + suffix + "Z", String.valueOf(pose.blockZ()));
        flushBoxesToDraft();
    }

    private void drawAxisField(GuiGraphics g, int mx, int my, float delta, int x, int y, int boxW,
                               String axis, String fieldKey) {
        g.drawString(font, axis, x, y + 3, MenuTheme.TEXT_DIM, false);
        renderBox(g, mx, my, delta, fieldBoxes.get(fieldKey), x + 9, y, Math.max(24, boxW - 9));
    }

    private int drawRemovableRow(GuiGraphics g, int mx, int my, int x, int y, int w,
                                 String label, String btnLabel, Runnable onRemove, int clipTop, int clipBot) {
        if (isVisible(y, ROW_H, clipTop, clipBot)) {
            boolean canEdit = ClientServerMapConfigSession.canEdit();
            boolean hover = MenuTheme.inBounds(mx, my, x, y, w, ROW_H - 2);
            MenuTheme.row(g, x, y, w, ROW_H - 2, hover, false);
            int btnW = 42;
            int bx = x + w - btnW - 4;
            g.drawString(font, font.plainSubstrByWidth(label, Math.max(30, bx - x - 10)),
                    x + 7, y + 6, MenuTheme.TEXT_PRIMARY, false);
            MenuTheme.button(g, font, btnLabel, bx, y + 2, btnW, 15, MenuTheme.CORAL_WAX, canEdit,
                    canEdit && MenuTheme.inBounds(mx, my, bx, y + 2, btnW, 15));
            addEditableClick(bx, y + 2, btnW, 15, onRemove);
        }
        return y + ROW_H;
    }

    private int drawMutedHint(GuiGraphics g, int x, int y, String text, int clipTop, int clipBot) {
        if (isVisible(y, 16, clipTop, clipBot)) {
            g.drawString(font, text, x + 4, y + 2, MenuTheme.TEXT_DIM, false);
        }
        return y + 18;
    }

    private void renderBox(GuiGraphics g, int mx, int my, float delta, EditBox box, int x, int y, int w) {
        if (box == null) return;
        EditRow.render(g, mx, my, delta, box, x, y, Math.max(20, w));
        renderedEditBoxes.add(box);
    }

    private void addEditableClick(int x, int y, int w, int h, Runnable action) {
        scrollHits.add(new ClickHit(x, y, w, h, () -> {
            MenuSounds.playClick();
            if (!ClientServerMapConfigSession.canEdit()) {
                ClientServerMapConfigSession.setLocalStatus("修改服务器地图配置需要 OP2 及地图设置权限", true);
                return;
            }
            action.run();
        }));
    }

    private boolean isVisible(int y, int h, int clipTop, int clipBot) {
        return y + h >= clipTop && y <= clipBot;
    }

    private String resolveSettingLabel(String key, String fallback) {
        String langKey = "sre.map_helper.settings." + key;
        if (I18n.exists(langKey)) {
            return Component.translatable(langKey).getString();
        }
        return fallback;
    }

    private String resolveEnumLabel(String settingKey, Enum<?> constant) {
        String langKey = "sre.map_helper.settings." + settingKey + "." + constant.name();
        if (I18n.exists(langKey)) {
            return Component.translatable(langKey).getString();
        }
        return switch (constant.name()) {
            case "flower_sea" -> "花海";
            case "indoor_music" -> "室内音乐";
            case "NONE" -> "无";
            default -> constant.name();
        };
    }

    private void registerSettingTooltip(String key, int x, int y, int w, int h) {
        String tipKey = "sre.map_helper.settings." + key + ".@tooltip";
        if (I18n.exists(tipKey)) {
            tooltipRegions.add(new TooltipRegion(x, y, w, h, Component.translatable(tipKey).getString()));
        } else {
            String altKey = "sre.map_helper.settings." + key + ".tooltip";
            if (I18n.exists(altKey)) {
                tooltipRegions.add(new TooltipRegion(x, y, w, h, Component.translatable(altKey).getString()));
            }
        }
    }

    // ---------------- Input routing ----------------

    public boolean mouseClicked(double mx, double my, int btn, int x, int y, int w, int h) {
        ensureWidgets();
        boolean dropdownActive = !ClientServerMapConfigSession.maps().isEmpty();
        if (mapDropdown.mouseClicked(mx, my, btn, dropdownActive)) {
            if (mapDropdown.isOpen()) clearAllFocus();
            MenuSounds.playClick();
            return true;
        }

        // Toolbar buttons
        int secBarY = y + TOOLBAR_H + 4;
        if (my >= y && my < secBarY) {
            clearAllFocus();
            for (ClickHit hit : toolbarHits) {
                if (MenuTheme.inBounds(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                    hit.action().run();
                    return true;
                }
            }
            return true;
        }

        // Section bar hit
        if (MenuTheme.inBounds(mx, my, x, secBarY, w, SubTabBar.H)) {
            if (sectionHitThisFrame >= 0) {
                MenuSounds.playClick();
                if (sectionHitThisFrame != activeSection) {
                    flushBoxesToDraft();
                    clearAllFocus();
                    activeSection = sectionHitThisFrame;
                }
            }
            return true;
        }

        int bodyY = secBarY + SubTabBar.H + 4;
        if (my < bodyY || my >= y + h) {
            clearAllFocus();
            return false;
        }

        // Scrollbar drag
        if (draft != null && scrollAreas[activeSection].mouseClicked(mx, my, btn)) {
            clearAllFocus();
            return true;
        }

        // Rendered EditBoxes inside scroll viewport
        for (EditBox box : renderedEditBoxes) {
            if (MenuTheme.inBounds(mx, my, box.getX(), box.getY(), box.getWidth(), box.getHeight())) {
                focusOnly(box);
                box.mouseClicked(mx, my, btn);
                return true;
            }
        }
        clearAllFocus();

        // Scroll content buttons & toggles
        for (ClickHit hit : scrollHits) {
            if (MenuTheme.inBounds(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int btn) {
        if (mapDropdown.isOpen()) return true;
        if (draft != null && scrollAreas[activeSection].mouseDragged(my)) return true;
        return false;
    }

    public boolean mouseReleased(double mx, double my, int btn) {
        return draft != null && scrollAreas[activeSection].mouseReleased();
    }

    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (mapDropdown.mouseScrolled(sy)) return true;
        if (draft != null && scrollAreas[activeSection].isInside(mx, my)) {
            return scrollAreas[activeSection].mouseScrolled(sy);
        }
        return false;
    }

    public boolean keyPressed(int key, int scan, int mod) {
        if (mapDropdown.isOpen()) return mapDropdown.keyPressed(key, scan, mod);
        if (key == 258 && !renderedEditBoxes.isEmpty()) {
            int dir = (mod & 1) != 0 ? -1 : 1;
            return FocusCycle.move(renderedEditBoxes.stream().map(box -> new FocusCycle.Target(
                    box::isFocused, () -> box.setFocused(true))).toList(), dir, this::clearAllFocus);
        }
        for (EditBox box : renderedEditBoxes) {
            if (box.isFocused() && box.keyPressed(key, scan, mod)) return true;
        }
        return false;
    }

    public boolean charTyped(char ch, int mod) {
        if (mapDropdown.isOpen()) return mapDropdown.charTyped(ch, mod);
        for (EditBox box : renderedEditBoxes) {
            if (box.isFocused() && box.charTyped(ch, mod)) return true;
        }
        return false;
    }

    private void focusOnly(EditBox target) {
        clearAllFocus();
        if (target != null) target.setFocused(true);
    }

    private void clearAllFocus() {
        for (EditBox box : fieldBoxes.values()) box.setFocused(false);
        if (addItemIdBox != null) {
            addItemIdBox.setFocused(false);
            addItemCountBox.setFocused(false);
            addEffectIdBox.setFocused(false);
            addEffectAmpBox.setFocused(false);
            addBlockIdBox.setFocused(false);
            addBlockInnoBox.setFocused(false);
            addBlockKillerBox.setFocused(false);
            listFilterBox.setFocused(false);
            addCustomTaskBox.setFocused(false);
            addCustomSceneTaskBox.setFocused(false);
            addCustomRoleBox.setFocused(false);
            addCustomModBox.setFocused(false);
            addCustomModeBox.setFocused(false);
            addRoomIdBox.setFocused(false);
            addRoomXBox.setFocused(false);
            addRoomYBox.setFocused(false);
            addRoomZBox.setFocused(false);
        }
    }
}
