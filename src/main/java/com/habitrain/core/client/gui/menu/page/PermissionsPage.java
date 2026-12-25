package com.habitrain.core.client.gui.menu.page;

import com.habitrain.core.client.cache.ClientMenuGateAdminSession;
import com.habitrain.core.client.gui.menu.ConfigMenuScreen;
import com.habitrain.core.client.gui.menu.ConfigPage;
import com.habitrain.core.client.gui.menu.MenuPermissions;
import com.habitrain.core.client.gui.menu.MenuSounds;
import com.habitrain.core.client.gui.menu.MenuTheme;
import com.habitrain.core.client.gui.menu.ui.EditBoxInputRouter;
import com.habitrain.core.client.gui.menu.ui.PillToggle;
import com.habitrain.core.client.gui.menu.ui.ScrollArea;
import com.habitrain.core.network.MenuGateAdminPackets;
import com.habitrain.core.network.MenuGateAdminPackets.OnlinePlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.PlayerEntry;
import com.habitrain.core.network.MenuGateAdminPackets.Snapshot;
import com.habitrain.core.network.MenuGateAdminPackets.Status;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Mod Menu 第五项「权限设置」：单页平铺管理整体 Mod 菜单门控（/habi_api menugate）
 * 与背包地图设置门控（/habi_api mapgate，覆盖投票/按人数抽图/可投票地图/预览图/服务器地图配置）。
 *
 * <p>仅允许 OP3+ 且已通过控制台整体菜单授权的玩家（或单机/离线本地）查看与修改。</p>
 */
@Environment(EnvType.CLIENT)
public class PermissionsPage implements ConfigPage, ClientMenuGateAdminSession.Listener {
    private static final int PAD = 12;
    private static final int TOP_BAR_H = 38;
    private static final int ROW_H = 22;
    private static final int ROW_GAP = 2;
    private static final int CARD_GAP = 10;

    private final Font font;
    private final ScrollArea area = new ScrollArea(0, 0, 1, 1);
    private final EditBox fullAddBox;
    private final EditBox mapAddBox;
    private final EditBoxInputRouter inputRouter;

    private final List<ClickHit> topHits = new ArrayList<>();
    private final List<ClickHit> scrollHits = new ArrayList<>();

    private boolean requestedInitial = false;
    private int lastClipTop = 0;
    private int lastClipBot = 0;

    private record ClickHit(int x, int y, int w, int h, Runnable action) {}

    public PermissionsPage(ConfigMenuScreen root, Font font) {
        this.font = font;
        this.fullAddBox = MenuTheme.editBox(font, 0, 0, 140, 18, Component.literal(""));
        this.fullAddBox.setMaxLength(MenuGateAdminPackets.MAX_TARGET_LENGTH);
        this.fullAddBox.setHint(Component.translatable("gui.habitrain_core.permissions.input_hint"));

        this.mapAddBox = MenuTheme.editBox(font, 0, 0, 140, 18, Component.literal(""));
        this.mapAddBox.setMaxLength(MenuGateAdminPackets.MAX_TARGET_LENGTH);
        this.mapAddBox.setHint(Component.translatable("gui.habitrain_core.permissions.input_hint"));

        this.inputRouter = new EditBoxInputRouter(this.fullAddBox, this.mapAddBox);
    }

    @Override
    public boolean canSave() {
        // 权限变更即时通过专用 C2S 通道原子写入 habitrain_menu_gate.json，不走主配置保存栏
        return false;
    }

    @Override
    public boolean skipAutoSaveOnClose() {
        return true;
    }

    @Override
    public void save() {}

    @Override
    public void flushPending() {}

    @Override
    public void onPermissionsUpdated() {
        // Rendered immediately from ClientMenuGateAdminSession on next frame.
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int h) {
        ClientMenuGateAdminSession.setListener(this);
        if (!requestedInitial) {
            requestedInitial = true;
            ClientMenuGateAdminSession.requestRefresh();
        }

        topHits.clear();
        scrollHits.clear();
        fullAddBox.visible = false;
        mapAddBox.visible = false;

        if (!MenuPermissions.canAccessPermissionPage()) {
            renderDeniedBanner(g, x, y, w, h,
                    Component.translatable("gui.habitrain_core.permissions.denied_detail").getString());
            return;
        }

        Snapshot snap = ClientMenuGateAdminSession.snapshot();
        boolean busy = ClientMenuGateAdminSession.isBusy();

        // ---- 顶部状态与刷新条（不随内容滚动）----
        int barX = x + PAD;
        int barW = Math.max(120, w - PAD * 2);
        int barY = y + 4;
        renderTopStatusBar(g, mx, my, barX, barY, barW, snap, busy);

        int scrollY = y + TOP_BAR_H + 6;
        int scrollH = Math.max(1, h - TOP_BAR_H - 8);
        lastClipTop = scrollY;
        lastClipBot = scrollY + scrollH;
        area.setBounds(x, scrollY, w, scrollH);

        if (snap != null && snap.status() == Status.DENIED) {
            String reason = snap.message().isBlank()
                    ? Component.translatable("gui.habitrain_core.permissions.denied_detail").getString()
                    : snap.message();
            renderDeniedBanner(g, x, scrollY, w, scrollH, reason);
            return;
        }

        if (snap == null) {
            String loading = busy
                    ? Component.translatable("gui.habitrain_core.permissions.loading").getString()
                    : Component.translatable("gui.habitrain_core.permissions.no_data").getString();
            g.drawString(font, font.plainSubstrByWidth(loading, barW),
                    x + Math.max(PAD, (w - font.width(loading)) / 2),
                    scrollY + Math.max(14, scrollH / 3),
                    MenuTheme.TEXT_SECONDARY, false);
            return;
        }

        boolean interactive = !busy;
        fullAddBox.setEditable(interactive);
        mapAddBox.setEditable(interactive);

        g.enableScissor(x, scrollY, x + w, scrollY + scrollH);
        try {
            int contentStartY = area.getContentY();
            int cy = contentStartY;
            int cardX = x + PAD;
            int cardW = Math.max(160, w - PAD * 2 - 8);

            Set<String> fullUuidSet = collectUuids(snap.allowed());
            Set<String> mapUuidSet = collectUuids(snap.mapAllowed());
            String selfUuid = localPlayerUuid();

            // ---- 区块 1：整体 Mod 菜单权限 ----
            cy = renderFullGateCard(g, mx, my, delta, cardX, cy, cardW,
                    snap, fullUuidSet, selfUuid, interactive);
            cy += CARD_GAP;

            // ---- 区块 2：背包地图设置权限 ----
            cy = renderMapGateCard(g, mx, my, delta, cardX, cy, cardW,
                    snap, fullUuidSet, mapUuidSet, interactive);
            cy += 8;

            area.setContentHeight(cy - contentStartY);
            area.render(g);
        } finally {
            g.disableScissor();
        }
    }

    private void renderTopStatusBar(GuiGraphics g, int mx, int my, int x, int y, int w,
                                    Snapshot snap, boolean busy) {
        MenuTheme.recessedWell(g, x, y, w, TOP_BAR_H);

        int refreshW = 54;
        int refreshH = 16;
        int refreshX = x + w - refreshW - 6;
        int refreshY = y + 4;
        boolean refreshHover = !busy && MenuTheme.inBounds(mx, my, refreshX, refreshY, refreshW, refreshH);
        MenuTheme.button(g, font,
                Component.translatable("gui.habitrain_core.permissions.refresh").getString(),
                refreshX, refreshY, refreshW, refreshH,
                MenuTheme.ACCENT_VIOLET, !busy, refreshHover);
        topHits.add(new ClickHit(refreshX, refreshY, refreshW, refreshH, () -> {
            if (!ClientMenuGateAdminSession.isBusy()) {
                MenuSounds.playClick();
                ClientMenuGateAdminSession.requestRefresh();
            }
        }));

        String envText;
        int envColor;
        if (ClientMenuGateAdminSession.isOfflineLocalMode() || !ClientMenuGateAdminSession.isConnected()) {
            envText = Component.translatable("gui.habitrain_core.permissions.env_offline").getString();
            envColor = MenuTheme.BRASS_HI;
        } else if (snap != null && snap.dedicatedServer()) {
            envText = Component.translatable("gui.habitrain_core.permissions.env_dedicated").getString();
            envColor = MenuTheme.EMERALD_WAX;
        } else {
            envText = Component.translatable("gui.habitrain_core.permissions.env_singleplayer").getString();
            envColor = MenuTheme.ACCENT_BLUE;
        }
        int maxEnvW = Math.max(40, refreshX - x - 14);
        g.drawString(font, font.plainSubstrByWidth(envText, maxEnvW), x + 8, y + 7, envColor, false);

        String status = ClientMenuGateAdminSession.statusMessage();
        int statusColor;
        if (busy) {
            statusColor = MenuTheme.TUNGSTEN_GOLD;
        } else if (ClientMenuGateAdminSession.isStatusError()) {
            statusColor = MenuTheme.CORAL_WAX;
        } else if (!status.isBlank()) {
            statusColor = MenuTheme.EMERALD_WAX;
        } else {
            status = Component.translatable("gui.habitrain_core.permissions.cmd_hint").getString();
            statusColor = MenuTheme.TEXT_DIM;
        }
        g.drawString(font, font.plainSubstrByWidth(status, Math.max(40, w - 16)), x + 8, y + 23, statusColor, false);
    }

    private int renderFullGateCard(GuiGraphics g, int mx, int my, float delta,
                                   int x, int y, int w,
                                   Snapshot snap, Set<String> fullUuidSet, String selfUuid,
                                   boolean interactive) {
        List<PlayerEntry> allowed = snap.allowed();
        List<OnlinePlayerEntry> quickCandidates = new ArrayList<>();
        for (OnlinePlayerEntry op : snap.onlinePlayers()) {
            if (!fullUuidSet.contains(normUuid(op.uuid()))) {
                quickCandidates.add(op);
            }
        }

        int innerX = x + 10;
        int innerW = Math.max(120, w - 20);
        int quickRowsH = measureQuickChipsHeight(quickCandidates, innerW, false);
        int listH = allowed.isEmpty() ? 24 : allowed.size() * (ROW_H + ROW_GAP);
        int cardH = 12 + 12 + 13 + 24 + 26 + (quickRowsH > 0 ? quickRowsH + 6 : 0) + 14 + listH + 10;

        MenuTheme.panel(g, x, y, w, cardH);
        MenuTheme.drawAccentStripe(g, x, y + 2, cardH - 4, MenuTheme.ACCENT_VIOLET);

        int cy = y + 10;
        String title = Component.translatable("gui.habitrain_core.permissions.full.title").getString();
        String badge = Component.translatable("gui.habitrain_core.permissions.count_badge", allowed.size()).getString();
        int badgeW = font.width(badge) + 10;
        g.drawString(font, font.plainSubstrByWidth(title, Math.max(40, innerW - badgeW - 8)),
                innerX, cy, MenuTheme.BRASS_HI, false);
        drawPillBadge(g, x + w - 10 - badgeW, cy - 2, badgeW, badge,
                snap.enabled() ? MenuTheme.ACCENT_VIOLET : MenuTheme.TEXT_DIM);
        cy += 13;

        String desc = Component.translatable("gui.habitrain_core.permissions.full.desc").getString();
        g.drawString(font, font.plainSubstrByWidth(desc, innerW), innerX, cy, MenuTheme.TEXT_SECONDARY, false);
        cy += 13;

        // 整体门控开关
        int toggleW = Math.min(220, innerW);
        int toggleH = 18;
        String onLabel = Component.translatable("gui.habitrain_core.permissions.full.on").getString();
        String offLabel = Component.translatable("gui.habitrain_core.permissions.full.off").getString();
        PillToggle.render(g, font, innerX, cy, toggleW, toggleH, snap.enabled(), onLabel, offLabel);
        if (isVisible(cy, toggleH)) {
            boolean nextVal = !snap.enabled();
            scrollHits.add(new ClickHit(innerX, cy, toggleW, toggleH, () -> {
                if (!ClientMenuGateAdminSession.isBusy()) {
                    MenuSounds.playClick();
                    ClientMenuGateAdminSession.setEnabled(nextVal);
                }
            }));
        }
        cy += 24;

        // 添加输入框 + 按钮
        int addBtnW = 54;
        int boxW = Math.max(60, innerW - addBtnW - 6);
        if (isVisible(cy, 20)) {
            fullAddBox.visible = true;
            fullAddBox.setX(innerX);
            fullAddBox.setY(cy + 1);
            fullAddBox.setWidth(boxW);
            fullAddBox.render(g, mx, my, delta);
        }
        int addX = innerX + boxW + 6;
        boolean addHover = interactive && isVisible(cy, 20) && MenuTheme.inBounds(mx, my, addX, cy, addBtnW, 20);
        MenuTheme.button(g, font,
                Component.translatable("gui.habitrain_core.permissions.add_btn").getString(),
                addX, cy, addBtnW, 20, MenuTheme.EMERALD_WAX, interactive, addHover);
        if (isVisible(cy, 20)) {
            scrollHits.add(new ClickHit(addX, cy, addBtnW, 20, this::submitFullAdd));
        }
        cy += 26;

        // 在线快捷授权区
        if (!quickCandidates.isEmpty()) {
            cy = renderQuickChips(g, mx, my, innerX, cy, innerW, quickCandidates, false, interactive);
            cy += 6;
        }

        // 名单标题线
        g.fill(innerX, cy, innerX + innerW, cy + 1, MenuTheme.SEPARATOR);
        cy += 5;
        String listHeader = Component.translatable("gui.habitrain_core.permissions.full.list_header").getString();
        g.drawString(font, font.plainSubstrByWidth(listHeader, innerW), innerX, cy, MenuTheme.TEXT_DIM, false);
        cy += 11;

        if (allowed.isEmpty()) {
            String empty = Component.translatable(snap.enabled()
                    ? "gui.habitrain_core.permissions.full.empty_enabled"
                    : "gui.habitrain_core.permissions.full.empty_disabled").getString();
            g.drawString(font, font.plainSubstrByWidth(empty, innerW), innerX + 4, cy + 4, MenuTheme.TEXT_DIM, false);
            cy += 22;
        } else {
            for (int i = 0; i < allowed.size(); i++) {
                PlayerEntry entry = allowed.get(i);
                boolean protectSelf = snap.dedicatedServer() && snap.enabled()
                        && !selfUuid.isEmpty() && selfUuid.equalsIgnoreCase(entry.uuid());
                renderAllowRow(g, mx, my, innerX, cy, innerW, i, entry, protectSelf, interactive, () -> {
                    if (!ClientMenuGateAdminSession.isBusy()) {
                        MenuSounds.playClick();
                        String removeKey = entry.uuid().isBlank() ? entry.name() : entry.uuid();
                        ClientMenuGateAdminSession.removeAllowed(removeKey);
                    }
                });
                cy += ROW_H + ROW_GAP;
            }
        }
        return y + cardH;
    }

    private int renderMapGateCard(GuiGraphics g, int mx, int my, float delta,
                                  int x, int y, int w,
                                  Snapshot snap, Set<String> fullUuidSet, Set<String> mapUuidSet,
                                  boolean interactive) {
        List<PlayerEntry> mapAllowed = snap.mapAllowed();
        List<PlayerEntry> inherited = snap.allowed();
        List<OnlinePlayerEntry> quickCandidates = new ArrayList<>();
        for (OnlinePlayerEntry op : snap.onlinePlayers()) {
            String u = normUuid(op.uuid());
            if (!fullUuidSet.contains(u) && !mapUuidSet.contains(u)) {
                quickCandidates.add(op);
            }
        }

        int innerX = x + 10;
        int innerW = Math.max(120, w - 20);
        int quickRowsH = measureQuickChipsHeight(quickCandidates, innerW, true);
        int listH = mapAllowed.isEmpty() ? 24 : mapAllowed.size() * (ROW_H + ROW_GAP);
        int inheritH = inherited.isEmpty() ? 0 : 18;
        int cardH = 12 + 12 + 13 + 24 + 26 + (quickRowsH > 0 ? quickRowsH + 6 : 0) + 14 + listH + inheritH + 10;

        MenuTheme.panel(g, x, y, w, cardH);
        MenuTheme.drawAccentStripe(g, x, y + 2, cardH - 4, MenuTheme.ACCENT_BLUE);

        int cy = y + 10;
        String title = Component.translatable("gui.habitrain_core.permissions.map.title").getString();
        String badge = Component.translatable("gui.habitrain_core.permissions.map.count_badge",
                mapAllowed.size(), inherited.size()).getString();
        int badgeW = font.width(badge) + 10;
        g.drawString(font, font.plainSubstrByWidth(title, Math.max(40, innerW - badgeW - 8)),
                innerX, cy, MenuTheme.BRASS_HI, false);
        drawPillBadge(g, x + w - 10 - badgeW, cy - 2, badgeW, badge,
                snap.mapGateEnabled() ? MenuTheme.ACCENT_BLUE : MenuTheme.TEXT_DIM);
        cy += 13;

        String desc = Component.translatable("gui.habitrain_core.permissions.map.desc").getString();
        g.drawString(font, font.plainSubstrByWidth(desc, innerW), innerX, cy, MenuTheme.TEXT_SECONDARY, false);
        cy += 13;

        // 地图门控开关
        int toggleW = Math.min(220, innerW);
        int toggleH = 18;
        String onLabel = Component.translatable("gui.habitrain_core.permissions.map.on").getString();
        String offLabel = Component.translatable("gui.habitrain_core.permissions.map.off").getString();
        PillToggle.render(g, font, innerX, cy, toggleW, toggleH, snap.mapGateEnabled(), onLabel, offLabel);
        if (isVisible(cy, toggleH)) {
            boolean nextVal = !snap.mapGateEnabled();
            scrollHits.add(new ClickHit(innerX, cy, toggleW, toggleH, () -> {
                if (!ClientMenuGateAdminSession.isBusy()) {
                    MenuSounds.playClick();
                    ClientMenuGateAdminSession.setMapGateEnabled(nextVal);
                }
            }));
        }
        cy += 24;

        // 添加输入框 + 按钮
        int addBtnW = 54;
        int boxW = Math.max(60, innerW - addBtnW - 6);
        if (isVisible(cy, 20)) {
            mapAddBox.visible = true;
            mapAddBox.setX(innerX);
            mapAddBox.setY(cy + 1);
            mapAddBox.setWidth(boxW);
            mapAddBox.render(g, mx, my, delta);
        }
        int addX = innerX + boxW + 6;
        boolean addHover = interactive && isVisible(cy, 20) && MenuTheme.inBounds(mx, my, addX, cy, addBtnW, 20);
        MenuTheme.button(g, font,
                Component.translatable("gui.habitrain_core.permissions.add_btn").getString(),
                addX, cy, addBtnW, 20, MenuTheme.EMERALD_WAX, interactive, addHover);
        if (isVisible(cy, 20)) {
            scrollHits.add(new ClickHit(addX, cy, addBtnW, 20, this::submitMapAdd));
        }
        cy += 26;

        // 在线快捷授权区
        if (!quickCandidates.isEmpty()) {
            cy = renderQuickChips(g, mx, my, innerX, cy, innerW, quickCandidates, true, interactive);
            cy += 6;
        }

        // 名单标题线
        g.fill(innerX, cy, innerX + innerW, cy + 1, MenuTheme.SEPARATOR);
        cy += 5;
        String listHeader = Component.translatable("gui.habitrain_core.permissions.map.list_header").getString();
        g.drawString(font, font.plainSubstrByWidth(listHeader, innerW), innerX, cy, MenuTheme.TEXT_DIM, false);
        cy += 11;

        if (mapAllowed.isEmpty()) {
            String empty = Component.translatable(snap.mapGateEnabled()
                    ? "gui.habitrain_core.permissions.map.empty_enabled"
                    : "gui.habitrain_core.permissions.map.empty_disabled").getString();
            g.drawString(font, font.plainSubstrByWidth(empty, innerW), innerX + 4, cy + 4, MenuTheme.TEXT_DIM, false);
            cy += 22;
        } else {
            for (int i = 0; i < mapAllowed.size(); i++) {
                PlayerEntry entry = mapAllowed.get(i);
                renderAllowRow(g, mx, my, innerX, cy, innerW, i, entry, false, interactive, () -> {
                    if (!ClientMenuGateAdminSession.isBusy()) {
                        MenuSounds.playClick();
                        String removeKey = entry.uuid().isBlank() ? entry.name() : entry.uuid();
                        ClientMenuGateAdminSession.removeMapAllowed(removeKey);
                    }
                });
                cy += ROW_H + ROW_GAP;
            }
        }

        if (!inherited.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < inherited.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(inherited.get(i).name());
            }
            String inheritLine = Component.translatable("gui.habitrain_core.permissions.map.inherited_fmt",
                    names.toString()).getString();
            g.drawString(font, font.plainSubstrByWidth(inheritLine, innerW), innerX + 2, cy + 4, MenuTheme.TEXT_DIM, false);
        }
        return y + cardH;
    }

    private void renderAllowRow(GuiGraphics g, int mx, int my, int x, int y, int w,
                                int index, PlayerEntry entry, boolean protectSelf,
                                boolean interactive, Runnable onRemove) {
        boolean visible = isVisible(y, ROW_H);
        boolean hover = visible && MenuTheme.inBounds(mx, my, x, y, w, ROW_H);
        MenuTheme.row(g, x, y, w, ROW_H, hover, false);

        String num = String.format(Locale.ROOT, "%02d", index + 1);
        g.drawString(font, num, x + 6, y + 7, MenuTheme.TEXT_DIM, false);
        g.drawString(font, entry.online() ? "●" : "○", x + 22, y + 7,
                entry.online() ? MenuTheme.EMERALD_WAX : MenuTheme.TEXT_DIM, false);

        int rightReserve = protectSelf ? 44 : 24;
        int nameX = x + 34;
        int availW = Math.max(40, w - (nameX - x) - rightReserve);
        String nameText = entry.name() == null || entry.name().isBlank() ? entry.uuid() : entry.name();
        String uuidText = entry.uuid() == null ? "" : entry.uuid();
        int nameW = font.width(nameText);
        if (!uuidText.isBlank() && !uuidText.equalsIgnoreCase(nameText) && availW - nameW > 64) {
            g.drawString(font, nameText, nameX, y + 7, MenuTheme.TEXT_PRIMARY, false);
            String shortUuid = font.plainSubstrByWidth("(" + uuidText + ")", availW - nameW - 6);
            g.drawString(font, shortUuid, nameX + nameW + 6, y + 7, MenuTheme.TEXT_DIM, false);
        } else {
            g.drawString(font, font.plainSubstrByWidth(nameText, availW), nameX, y + 7, MenuTheme.TEXT_PRIMARY, false);
        }

        if (protectSelf) {
            String selfTag = Component.translatable("gui.habitrain_core.permissions.self_tag").getString();
            int tagW = font.width(selfTag) + 6;
            drawPillBadge(g, x + w - tagW - 4, y + 4, tagW, selfTag, MenuTheme.TUNGSTEN_GOLD);
            return;
        }

        int delX = x + w - 20;
        int delY = y + 3;
        boolean delHover = interactive && visible && MenuTheme.inBounds(mx, my, delX, delY, 16, 16);
        if (delHover) {
            g.fill(delX, delY, delX + 16, delY + 16, 0x44E86A64);
        }
        g.drawString(font, "✕", delX + 5, delY + 4,
                delHover ? MenuTheme.CORAL_WAX : MenuTheme.TEXT_DIM, false);
        if (visible && interactive) {
            scrollHits.add(new ClickHit(delX, delY, 16, 16, onRemove));
        }
    }

    private int measureQuickChipsHeight(List<OnlinePlayerEntry> candidates, int maxW, boolean forMapGate) {
        if (candidates.isEmpty()) return 0;
        int rows = 1;
        int cursor = 0;
        int gap = 4;
        for (OnlinePlayerEntry op : candidates) {
            int chipW = Math.min(maxW, font.width(quickChipLabel(op, forMapGate)) + 12);
            if (cursor > 0 && cursor + chipW > maxW) {
                rows++;
                cursor = 0;
            }
            cursor += chipW + gap;
        }
        return 11 + rows * 18;
    }

    private int renderQuickChips(GuiGraphics g, int mx, int my, int x, int y, int maxW,
                                 List<OnlinePlayerEntry> candidates, boolean forMapGate,
                                 boolean interactive) {
        String label = Component.translatable("gui.habitrain_core.permissions.online_quick_add").getString();
        g.drawString(font, font.plainSubstrByWidth(label, maxW), x, y, MenuTheme.TEXT_DIM, false);
        int cy = y + 11;
        int cx = x;
        int chipH = 15;
        int gap = 4;
        for (OnlinePlayerEntry op : candidates) {
            String chipText = quickChipLabel(op, forMapGate);
            int chipW = Math.min(maxW, font.width(chipText) + 10);
            if (cx > x && cx + chipW > x + maxW) {
                cx = x;
                cy += 18;
            }
            int accent;
            if (forMapGate) {
                accent = op.opLevel() >= 2 ? MenuTheme.ACCENT_BLUE : MenuTheme.TUNGSTEN_GOLD;
            } else {
                accent = op.opLevel() >= 3 ? MenuTheme.ACCENT_VIOLET : MenuTheme.BRASS_MID;
            }
            boolean visible = isVisible(cy, chipH);
            boolean hover = interactive && visible && MenuTheme.inBounds(mx, my, cx, cy, chipW, chipH);
            MenuTheme.button(g, font, font.plainSubstrByWidth(chipText, chipW - 4),
                    cx, cy, chipW, chipH, accent, interactive, hover);
            if (visible && interactive) {
                String targetUuid = op.uuid();
                scrollHits.add(new ClickHit(cx, cy, chipW, chipH, () -> {
                    if (!ClientMenuGateAdminSession.isBusy()) {
                        MenuSounds.playClick();
                        if (forMapGate) {
                            ClientMenuGateAdminSession.addMapAllowed(targetUuid);
                        } else {
                            ClientMenuGateAdminSession.addAllowed(targetUuid);
                        }
                    }
                }));
            }
            cx += chipW + gap;
        }
        return cy + 18;
    }

    private String quickChipLabel(OnlinePlayerEntry op, boolean forMapGate) {
        String name = op.name() == null ? "" : op.name();
        if (op.opLevel() > 0) {
            return "+ " + name + " (OP" + op.opLevel() + ")";
        }
        return forMapGate ? "+ " + name + " (非OP)" : "+ " + name;
    }

    private void drawPillBadge(GuiGraphics g, int x, int y, int w, String text, int accent) {
        g.fill(x, y, x + w, y + 13, 0xCC0A1122);
        MenuTheme.outline(g, x, y, w, 13, accent);
        g.drawString(font, text, x + (w - font.width(text)) / 2, y + 3, accent, false);
    }

    private void renderDeniedBanner(GuiGraphics g, int x, int y, int w, int h, String reason) {
        int boxW = Math.min(360, Math.max(180, w - 24));
        int boxH = 74;
        int boxX = x + (w - boxW) / 2;
        int boxY = y + Math.max(12, (h - boxH) / 2);
        MenuTheme.panel(g, boxX, boxY, boxW, boxH);
        MenuTheme.drawAccentStripe(g, boxX, boxY + 2, boxH - 4, MenuTheme.CORAL_WAX);
        String title = Component.translatable("gui.habitrain_core.permissions.denied_title").getString();
        g.drawString(font, font.plainSubstrByWidth(title, boxW - 20),
                boxX + (boxW - Math.min(boxW - 20, font.width(title))) / 2,
                boxY + 18, MenuTheme.CORAL_WAX, false);
        String fitReason = font.plainSubstrByWidth(reason, boxW - 20);
        g.drawString(font, fitReason,
                boxX + (boxW - font.width(fitReason)) / 2,
                boxY + 42, MenuTheme.TEXT_SECONDARY, false);
    }

    private void submitFullAdd() {
        if (ClientMenuGateAdminSession.isBusy()) return;
        String value = fullAddBox.getValue().trim();
        if (value.isEmpty()) {
            ClientMenuGateAdminSession.setLocalStatus(
                    Component.translatable("gui.habitrain_core.permissions.empty_input").getString(), true);
            return;
        }
        MenuSounds.playClick();
        fullAddBox.setValue("");
        ClientMenuGateAdminSession.addAllowed(value);
    }

    private void submitMapAdd() {
        if (ClientMenuGateAdminSession.isBusy()) return;
        String value = mapAddBox.getValue().trim();
        if (value.isEmpty()) {
            ClientMenuGateAdminSession.setLocalStatus(
                    Component.translatable("gui.habitrain_core.permissions.empty_input").getString(), true);
            return;
        }
        MenuSounds.playClick();
        mapAddBox.setValue("");
        ClientMenuGateAdminSession.addMapAllowed(value);
    }

    private boolean isVisible(int itemY, int itemH) {
        return itemY + itemH >= lastClipTop && itemY <= lastClipBot;
    }

    private static Set<String> collectUuids(List<PlayerEntry> entries) {
        Set<String> set = new HashSet<>();
        if (entries != null) {
            for (PlayerEntry e : entries) {
                String u = normUuid(e.uuid());
                if (!u.isEmpty()) set.add(u);
            }
        }
        return set;
    }

    private static String normUuid(String uuid) {
        return uuid == null ? "" : uuid.trim().toLowerCase(Locale.ROOT);
    }

    private static String localPlayerUuid() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null ? mc.player.getUUID().toString() : "";
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn, int x, int y, int w, int h) {
        for (ClickHit hit : topHits) {
            if (MenuTheme.inBounds(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                hit.action().run();
                return true;
            }
        }
        if (my >= lastClipTop && my < lastClipBot) {
            if (inputRouter.mouseClicked(mx, my, btn)) {
                return true;
            }
            for (ClickHit hit : scrollHits) {
                if (MenuTheme.inBounds(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
                    hit.action().run();
                    return true;
                }
            }
        } else {
            inputRouter.clearFocus();
        }
        return area.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy, int x, int y, int w, int h) {
        return area.mouseDragged(my);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        return area.mouseReleased();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy, int x, int y, int w, int h) {
        return area.mouseScrolled(sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mod) {
        if (key == 257 || key == 335) {
            if (fullAddBox.isFocused()) {
                submitFullAdd();
                return true;
            }
            if (mapAddBox.isFocused()) {
                submitMapAdd();
                return true;
            }
        }
        return inputRouter.keyPressed(key, scan, mod);
    }

    @Override
    public boolean charTyped(char ch, int mod) {
        return inputRouter.charTyped(ch, mod);
    }
}
