package com.habitrain.core.client.gui.menu;

import com.habitrain.core.client.gui.LightMotion;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.menu.page.InGameBalancePage;
import com.habitrain.core.client.gui.menu.page.InGameEnvPage;
import com.habitrain.core.client.gui.menu.page.InGameMinigamesPage;
import com.habitrain.core.client.gui.menu.page.ModeTasksPage;
import com.habitrain.core.client.gui.menu.page.OtherPage;
import com.habitrain.core.client.gui.menu.page.OutGameLobbyEnvPage;
import com.habitrain.core.client.gui.menu.page.OutGameShaderPage;
import com.habitrain.core.client.gui.menu.page.OutGameTitlePanoramaPage;
import com.habitrain.core.client.gui.menu.page.OutGameVotePage;
import com.habitrain.core.client.gui.menu.page.PermissionsPage;
import com.habitrain.core.client.gui.menu.ui.SaveBar;
import com.habitrain.core.client.gui.menu.ui.SubTabBar;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.network.ConfigUpdateScope;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * HabiTrain Core Nocturnal Sleeper Express root control console.
 */
public class ConfigMenuScreen extends Screen {

    public static final int PANEL_INNER_INSET = 3;
    public static final int TOP_IN_GAME = 0;
    public static final int TOP_OUT_GAME = 1;
    public static final int TOP_MODE = 2;
    public static final int TOP_OTHER = 3;
    public static final int TOP_PERMISSIONS = 4;

    private static final int TOP_COUNT = 5;
    private static final int[] TOP_ACCENTS = {
        MenuTheme.TUNGSTEN_GOLD,
        MenuTheme.BRASS_HI,
        MenuTheme.ACCENT_BLUE,
        MenuTheme.EMERALD_WAX,
        MenuTheme.ACCENT_VIOLET
    };

    private static String topLabel(int idx) {
        return Component.translatable("gui.habitrain_core.menu.top." + idx).getString();
    }

    private static String topHint(int idx) {
        return Component.translatable("gui.habitrain_core.menu.top_hint." + idx).getString();
    }

    private static boolean hasSubBar(int top) {
        return top != TOP_OTHER && top != TOP_PERMISSIONS;
    }

    private static String[] subLabels(int top) {
        return switch (top) {
            case TOP_IN_GAME -> new String[]{"小游戏", "数值平衡", "环境", "移动场景"};
            case TOP_OUT_GAME -> new String[]{
                "投票", "大厅环境", "光影白名单",
                Component.translatable("screen.habitrain_core.title_panorama.tab").getString(),
                Component.translatable("screen.habitrain_core.scene_performance.tab").getString()
            };
            case TOP_MODE -> new String[]{"任务配置", "角色扩展"};
            default -> new String[0];
        };
    }

    private static String subLabel(int top, int sub) {
        String[] labels = subLabels(top);
        return (sub >= 0 && sub < labels.length) ? labels[sub] : "";
    }

    private static String pageHint(int top, int sub) {
        return switch (top) {
            case TOP_IN_GAME -> switch (sub) {
                case 0 -> "管理小游戏任务池、奖励与出现条件";
                case 1 -> "调整核心数值与全局对局开关";
                case 2 -> "控制对局、结算和动态天气";
                case 3 -> "配置列车窗外移动场景与几何资产";
                default -> "";
            };
            case TOP_OUT_GAME -> switch (sub) {
                case 0 -> "配置模式和地图投票流程";
                case 1 -> "设置大厅时间、天气与雾效";
                case 2 -> "限制服务器允许使用的光影包";
                case 3 -> Component.translatable("screen.habitrain_core.title_panorama.page_hint").getString();
                case 4 -> Component.translatable("screen.habitrain_core.scene_performance.page_hint").getString();
                default -> "";
            };
            case TOP_MODE -> switch (sub) {
                case 0 -> "按模式管理任务并编辑奖励与地图";
                case 1 -> "管理 V3 角色提供方、条目与冲突裁决";
                default -> "";
            };
            case TOP_PERMISSIONS -> Component.translatable("gui.habitrain_core.permissions.page_hint").getString();
            default -> "兼容、耐久与服务端自动行为";
        };
    }

    public enum AccessMode {
        FULL,
        TASK_SETTINGS_ONLY,
        MAP_VOTE_ONLY,
        SCENE_SETTINGS_ONLY
    }

    public record WorkspaceLayout(
            int navW,
            int headerH,
            int pad,
            int navTop,
            int navItemH,
            int navGap,
            int contentX,
            int contentY,
            int contentW,
            int contentH,
            int saveBarH,
            boolean compact
    ) {
        public static WorkspaceLayout compute(int screenW, int screenH, boolean hasSubBar, boolean showSaveBar) {
            return compute(screenW, screenH, hasSubBar, showSaveBar, 4);
        }

        public static WorkspaceLayout compute(int screenW, int screenH, boolean hasSubBar, boolean showSaveBar, int navCount) {
            boolean compact = screenH <= 285 || screenW <= 510;
            int navW = Math.max(compact ? 102 : 112, Math.min(compact ? 116 : 138, screenW / 5));
            int headerH = compact ? 38 : 46;
            int pad = compact ? 7 : 10;
            int navTop = compact ? 43 : 52;
            int navGap = compact ? 3 : 4;
            int baseNavItemH = compact ? 33 : 37;
            int safeCount = Math.max(1, navCount);
            int footerReserve = compact ? 30 : 34;
            int availNavH = Math.max(safeCount * 22, screenH - navTop - footerReserve - (safeCount - 1) * navGap);
            int navItemH = Math.min(baseNavItemH, Math.max(22, availNavH / safeCount));
            int saveBarH = showSaveBar ? SaveBar.adaptiveHeight(screenH) : 0;

            int contentX = navW + pad;
            int contentY = headerH + (hasSubBar ? (SubTabBar.H + (compact ? 4 : 6)) : (compact ? 3 : 5));
            int contentW = Math.max(1, screenW - contentX - pad);
            int bottomPad = showSaveBar ? 2 : pad;
            int contentH = Math.max(1, screenH - contentY - bottomPad - saveBarH);
            return new WorkspaceLayout(
                    navW, headerH, pad, navTop, navItemH, navGap,
                    contentX, contentY, contentW, contentH, saveBarH, compact
            );
        }
    }

    private final Screen parent;
    private final AccessMode accessMode;
    private final boolean remoteEditable;
    private String sceneMapKey = "";
    private int topTab = TOP_IN_GAME;
    private int subTab;

    private ConfigPage[][] pages;
    private PendingSceneSession pendingSceneSession;
    private final SubTabBar[] subBars = new SubTabBar[TOP_COUNT];
    private final SaveBar saveBar;
    private int subHitThisFrame = -1;
    private Button idiotVisuals, replayStorage;

    // Damped Spring1D sliding category indicator on left sidebar
    private final NocturnalMotion.Spring1D navIndicatorY = new NocturnalMotion.Spring1D(0.0f);
    private boolean navSpringInitialized;
    private long lastNavFrameMs = -1L;

    private record PendingSceneSession(
            String editorMapKey,
            String editorBackgroundId,
            String runtimeMapKey,
            String selectionMapKey,
            com.habitrain.core.api.scene.model.SceneProfile profile,
            com.habitrain.core.api.scene.model.SceneBounds selection,
            com.habitrain.core.api.scene.asset.SceneAssetDescriptor descriptor) {
    }

    public ConfigMenuScreen(Screen parent) {
        this(parent, AccessMode.FULL);
    }

    public ConfigMenuScreen(Screen parent, ConfigUpdateScope scope) {
        this(parent, mapScopeToAccessMode(scope));
        if (scope == ConfigUpdateScope.BACKPACK_TASKS) {
            this.topTab = TOP_MODE;
            this.subTab = 0;
        } else if (scope == ConfigUpdateScope.BACKPACK_MAP_VOTE) {
            this.topTab = TOP_OUT_GAME;
            this.subTab = 0;
        } else if (scope == ConfigUpdateScope.ADMIN_SCENE_TOOL) {
            this.topTab = TOP_IN_GAME;
            this.subTab = 3;
        }
    }

    public static boolean isOccupyingTopHud() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && (mc.screen instanceof ConfigMenuScreen
                || mc.screen instanceof MinigameEditScreen
                || mc.screen instanceof TaskEditScreen
                || mc.screen instanceof MapVoteProfileScreen
                || mc.screen instanceof ModeAllowedMapsScreen
                || mc.screen instanceof PlayerSyncScreen || mc.screen instanceof ReplayArchiveSettingsScreen);
    }

    public void selectTabForAudit(int targetTop, int targetSub) {
        this.topTab = Mth.clamp(targetTop, 0, TOP_COUNT - 1);
        String[] subs = subLabels(this.topTab);
        this.subTab = subs.length == 0 ? 0 : Mth.clamp(targetSub, 0, subs.length - 1);
        this.navSpringInitialized = false;
    }

    private static AccessMode mapScopeToAccessMode(ConfigUpdateScope scope) {
        if (scope == null) {
            return AccessMode.FULL;
        }
        return switch (scope) {
            case FULL_MOD_MENU -> AccessMode.FULL;
            case BACKPACK_TASKS -> AccessMode.TASK_SETTINGS_ONLY;
            case BACKPACK_MAP_VOTE -> AccessMode.MAP_VOTE_ONLY;
            case ADMIN_SCENE_TOOL -> AccessMode.SCENE_SETTINGS_ONLY;
        };
    }

    private ConfigMenuScreen(Screen parent, AccessMode accessMode) {
        super(Component.translatable("gui.habitrain_core.menu.title"));
        ConfigManager.getInstance().beginClientEditing();
        this.parent = parent;
        this.accessMode = accessMode;
        ConfigUpdateContext.setCurrentScope(configUpdateScope());
        this.remoteEditable = MenuPermissions.canEditRemoteConfigs(configUpdateScope());
        this.saveBar = new SaveBar(remoteEditable);
        rebuildSubBars();
    }

    private void rebuildSubBars() {
        for (int i = 0; i < subBars.length; i++) {
            String[] labels = subLabels(i);
            subBars[i] = labels.length > 0 ? new SubTabBar(labels, TOP_ACCENTS[i]) : null;
        }
    }

    @Override
    protected void init() {
        super.init();
        com.habitrain.core.client.gui.scene.SceneOriginPlacementController.getInstance().reset();
        ConfigUpdateContext.activate(updateSession());
        ConfigManager.getInstance().beginClientEditing();
        rebuildSubBars();
        navSpringInitialized = false;

        WorkspaceLayout wl = currentLayout();
        int btnH = wl.compact() ? 14 : 16;
        int btnY = wl.compact() ? 4 : 6;
        int rightEdge = width - wl.pad();
        int idiotW = wl.compact() ? 68 : 84;
        idiotVisuals = addRenderableWidget(MenuTheme.brassButton(
                Component.translatable("screen.habitrain_core.idiot.visuals"),
                button -> Minecraft.getInstance().setScreen(new com.habitrain.core.client.idiot.IdiotVisualScreen(this)),
                Math.max(wl.contentX(), rightEdge - idiotW), btnY, idiotW, btnH,
                MenuTheme.BRASS_MID));

        if (accessMode == AccessMode.FULL) {
            int storageW = wl.compact() ? 78 : 96;
            replayStorage = addRenderableWidget(MenuTheme.brassButton(
                    Component.translatable("screen.habitrain_core.replay_storage.title"),
                    button -> minecraft.setScreen(new ReplayArchiveSettingsScreen(this)),
                    Math.max(wl.contentX(), idiotVisuals.getX() - 4 - storageW), btnY, storageW, btnH,
                    MenuTheme.ACCENT_BLUE));
        } else {
            replayStorage = null;
        }
    }

    @Override
    public void removed() {
        com.habitrain.core.client.cache.ClientServerMapConfigSession.setListener(null);
        com.habitrain.core.client.cache.ClientMenuGateAdminSession.setListener(null);
        ConfigManager.getInstance().endClientEditing();
        super.removed();
    }

    public static ConfigMenuScreen openVote(Screen parent) {
        ConfigMenuScreen screen = new ConfigMenuScreen(parent);
        screen.topTab = TOP_OUT_GAME;
        screen.subTab = 0;
        return screen;
    }

    public static ConfigMenuScreen openTaskSettings(Screen parent) {
        ConfigMenuScreen screen = new ConfigMenuScreen(parent, AccessMode.TASK_SETTINGS_ONLY);
        screen.topTab = TOP_MODE;
        screen.subTab = 0;
        return screen;
    }

    public static ConfigMenuScreen openMapSettings(Screen parent) {
        ConfigMenuScreen screen = new ConfigMenuScreen(parent, AccessMode.MAP_VOTE_ONLY);
        screen.topTab = TOP_OUT_GAME;
        screen.subTab = 0;
        return screen;
    }

    public static ConfigMenuScreen openSceneMotion(Screen parent, String editorMapKey, String runtimeMapKey,
                                                   String selectionMapKey,
                                                   com.habitrain.core.api.scene.model.SceneProfile profile,
                                                   com.habitrain.core.api.scene.model.SceneBounds selection,
                                                   com.habitrain.core.api.scene.asset.SceneAssetDescriptor descriptor) {
        return openSceneMotion(parent, editorMapKey, com.habitrain.core.api.scene.model.SceneBackgroundKey.DEFAULT_ID,
                runtimeMapKey, selectionMapKey, profile, selection, descriptor);
    }

    public static ConfigMenuScreen openSceneMotion(Screen parent, String editorMapKey, String editorBackgroundId,
                                                   String runtimeMapKey,
                                                   String selectionMapKey,
                                                   com.habitrain.core.api.scene.model.SceneProfile profile,
                                                   com.habitrain.core.api.scene.model.SceneBounds selection,
                                                   com.habitrain.core.api.scene.asset.SceneAssetDescriptor descriptor) {
        ConfigMenuScreen screen = new ConfigMenuScreen(parent, AccessMode.SCENE_SETTINGS_ONLY);
        screen.topTab = TOP_IN_GAME;
        screen.subTab = 3;
        screen.pendingSceneSession = new PendingSceneSession(
                editorMapKey, editorBackgroundId, runtimeMapKey, selectionMapKey, profile, selection, descriptor);
        screen.setSceneMapKey(editorMapKey);
        return screen;
    }

    private ConfigPage[][] ensurePages() {
        if (pages != null) return pages;
        pages = new ConfigPage[TOP_COUNT][];
        pages[TOP_IN_GAME] = new ConfigPage[]{
            new InGameMinigamesPage(this, font, remoteEditable),
            new InGameBalancePage(this, font, remoteEditable),
            new InGameEnvPage(this, font, remoteEditable),
            new com.habitrain.core.client.gui.menu.page.SceneMotionPage(this, font, remoteEditable)
        };
        pages[TOP_OUT_GAME] = new ConfigPage[]{
            new OutGameVotePage(this, font, remoteEditable),
            new OutGameLobbyEnvPage(this, font, remoteEditable),
            new OutGameShaderPage(this, font, remoteEditable),
            new OutGameTitlePanoramaPage(font),
            new com.habitrain.core.client.gui.menu.page.ScenePerformancePage(font)
        };
        pages[TOP_MODE] = new ConfigPage[]{
            new ModeTasksPage(this, font, remoteEditable),
            new com.habitrain.core.client.gui.menu.page.RoleExtensionsPage(this, font, remoteEditable)
        };
        pages[TOP_OTHER] = new ConfigPage[]{new OtherPage(this, font, remoteEditable)};
        pages[TOP_PERMISSIONS] = new ConfigPage[]{new PermissionsPage(this, font)};

        if (pendingSceneSession != null
                && pages[TOP_IN_GAME][3] instanceof com.habitrain.core.client.gui.menu.page.SceneMotionPage page) {
            page.setSessionData(
                    pendingSceneSession.editorMapKey(),
                    pendingSceneSession.editorBackgroundId(),
                    pendingSceneSession.runtimeMapKey(),
                    pendingSceneSession.selectionMapKey(),
                    pendingSceneSession.profile(),
                    pendingSceneSession.selection(),
                    pendingSceneSession.descriptor());
            pendingSceneSession = null;
        }
        return pages;
    }

    private void ensureValidTopTab() {
        if (topTab == TOP_PERMISSIONS && !isTopCategoryVisible(TOP_PERMISSIONS)) {
            topTab = TOP_IN_GAME;
            subTab = 0;
            navSpringInitialized = false;
        }
    }

    private ConfigPage currentPage() {
        ensureValidTopTab();
        ConfigPage[][] all = ensurePages();
        if (accessMode == AccessMode.TASK_SETTINGS_ONLY) return all[TOP_MODE][0];
        if (accessMode == AccessMode.MAP_VOTE_ONLY) return all[TOP_OUT_GAME][0];
        if (accessMode == AccessMode.SCENE_SETTINGS_ONLY) return all[TOP_IN_GAME][3];
        if (topTab == TOP_OTHER) return all[TOP_OTHER][0];
        if (topTab == TOP_PERMISSIONS) return all[TOP_PERMISSIONS][0];
        return all[topTab][subTab];
    }

    private WorkspaceLayout currentLayout() {
        ensureValidTopTab();
        boolean showSave = font != null && currentPage().canSave();
        return WorkspaceLayout.compute(width, height, hasSubBar(topTab), showSave, visibleTopCount());
    }

    public Screen getParent() {
        return parent;
    }

    public boolean canEdit() {
        return remoteEditable;
    }

    public ConfigUpdateContext.Session updateSession() {
        return new ConfigUpdateContext.Session(configUpdateScope(), sceneMapKey);
    }

    public String sceneMapKey() {
        return sceneMapKey;
    }

    public void setSceneMapKey(String mapKey) {
        this.sceneMapKey = mapKey == null ? "" : mapKey.trim();
        ConfigUpdateContext.activate(updateSession());
    }

    public com.habitrain.core.config.ConfigSaveResult saveConfigNow() {
        ConfigUpdateContext.Session session = updateSession();
        ConfigUpdateContext.activate(session);
        var result = ConfigManager.getInstance().save(session.scope(), session.sceneMapKey());
        com.habitrain.core.client.config.ClientConfigSubmission.show(result);
        return result;
    }

    public void refreshVoteMapEntry(String mapId) {
        ConfigPage[][] all = ensurePages();
        if (all[TOP_OUT_GAME][0] instanceof OutGameVotePage votePage) {
            votePage.refreshMapEntry(mapId);
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        // Zero vanilla double-blur; nocturnal sleeper backdrop is drawn cleanly inside render().
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        if (!isScreenAllowed()) {
            MenuTheme.drawBackdrop(g, width, height, MenuTheme.CORAL_WAX);
            drawLockedOverlay(g);
            if (idiotVisuals != null) idiotVisuals.render(g, mx, my, delta);
            if (replayStorage != null) replayStorage.render(g, mx, my, delta);
            return;
        }

        ensureValidTopTab();
        ConfigPage page = currentPage();
        boolean showSaveBar = page.canSave();
        WorkspaceLayout wl = WorkspaceLayout.compute(width, height, hasSubBar(topTab), showSaveBar, visibleTopCount());
        int accent = activeAccent();

        MenuTheme.drawBackdrop(g, width, height, accent);
        drawSidebar(g, mx, my, wl);
        drawWorkspaceHeader(g, wl, accent);

        if (hasSubBar(topTab)) {
            subHitThisFrame = accessMode == AccessMode.TASK_SETTINGS_ONLY
                    ? renderSingleLockedSubBar(g, wl.contentX(), wl.headerH(), wl.contentW(), subLabel(TOP_MODE, 0), TOP_ACCENTS[TOP_MODE], mx, my)
                    : accessMode == AccessMode.MAP_VOTE_ONLY
                            ? renderSingleLockedSubBar(g, wl.contentX(), wl.headerH(), wl.contentW(), subLabel(TOP_OUT_GAME, 0), TOP_ACCENTS[TOP_OUT_GAME], mx, my)
                            : accessMode == AccessMode.SCENE_SETTINGS_ONLY
                                    ? renderSingleLockedSubBar(g, wl.contentX(), wl.headerH(), wl.contentW(), subLabel(TOP_IN_GAME, 3), TOP_ACCENTS[TOP_IN_GAME], mx, my)
                                    : subBars[topTab].render(g, font, wl.contentX(), wl.headerH(), wl.contentW(), subTab, mx, my);
        } else {
            subHitThisFrame = -1;
        }

        MenuTheme.panel(g, wl.contentX(), wl.contentY(), wl.contentW(), wl.contentH());

        g.enableScissor(wl.contentX() + PANEL_INNER_INSET, wl.contentY() + PANEL_INNER_INSET,
                wl.contentX() + wl.contentW() - PANEL_INNER_INSET, wl.contentY() + wl.contentH() - PANEL_INNER_INSET);
        try {
            page.render(g, mx, my, delta,
                    wl.contentX() + PANEL_INNER_INSET, wl.contentY() + PANEL_INNER_INSET,
                    Math.max(1, wl.contentW() - PANEL_INNER_INSET * 2),
                    Math.max(1, wl.contentH() - PANEL_INNER_INSET * 2));
        } finally {
            g.disableScissor();
        }

        if (showSaveBar) {
            ConfigPage.SaveBarOverride ov = page.saveBarOverride();
            if (ov != null) {
                saveBar.renderOverride(g, font, wl.contentX(), wl.contentW(), height, ov, mx, my);
            } else {
                saveBar.render(g, font, wl.contentX(), wl.contentW(), height, accent,
                        page.isSaveAllowed(), mx, my);
                if (ConfigManager.getInstance().hasClientConfigConflict()) {
                    int barH = wl.saveBarH();
                    int reloadW = Math.min(118, Math.max(88, wl.contentW() / 3));
                    int reloadH = Math.min(20, barH - 8);
                    int reloadX = wl.contentX() + Math.max(4, wl.contentW() - 104 - reloadW);
                    int reloadY = height - barH + (barH - reloadH) / 2;
                    String reloadLabel = Component.translatable("gui.habitrain_core.menu.conflict_reload").getString();
                    MenuTheme.button(g, font, reloadLabel, reloadX, reloadY, reloadW, reloadH,
                            MenuTheme.TUNGSTEN_GOLD, true, MenuTheme.inBounds(mx, my, reloadX, reloadY, reloadW, reloadH));
                }
            }
        }
        if (idiotVisuals != null) idiotVisuals.render(g, mx, my, delta);
        if (replayStorage != null) replayStorage.render(g, mx, my, delta);
        page.renderOverlay(g, mx, my, delta);
    }

    private void drawSidebar(GuiGraphics g, int mx, int my, WorkspaceLayout wl) {
        int navW = wl.navW();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        long now = Util.getMillis();

        float targetNavY = wl.navTop() + topTab * (wl.navItemH() + wl.navGap());
        if (!navSpringInitialized || now - lastNavFrameMs > 400L) {
            navSpringInitialized = true;
            navIndicatorY.snap(targetNavY);
        } else {
            float dt = Mth.clamp((now - lastNavFrameMs) / 1000.0f, 0.0f, 0.1f);
            if (LightMotion.enabled()) LightMotion.approach(navIndicatorY, targetNavY, dt);
            else navIndicatorY.step(targetNavY, dt, 28.0f, 0.88f, lowMotion);
        }
        lastNavFrameMs = now;

        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(0, 0, navW, height, 0xF80B1224, 0xFC060A14);
        geo.rect(navW - 1.2f, 0, navW, height, MenuTheme.BRASS_DIM);
        geo.rect(navW - 2.2f, 0, navW - 1.2f, height, 0x55221A0E);
        geo.rectH(10, wl.navTop() - 7, navW - 10, wl.navTop() - 6, MenuTheme.BRASS_MID, MenuTheme.BRASS_DARK);

        int navCount = visibleTopCount();
        for (int i = 0; i < navCount; i++) {
            int y = wl.navTop() + i * (wl.navItemH() + wl.navGap());
            boolean enabled = isTopCategoryEnabled(i);
            boolean selected = enabled && i == topTab;
            boolean hover = enabled && MenuTheme.inBounds(mx, my, 6, y, navW - 12, wl.navItemH());
            if (!selected) {
                int topBg = !enabled ? 0x66070B14 : (hover ? MenuTheme.BG_ROW_HOVER : MenuTheme.VELVET_WELL_TOP);
                int botBg = !enabled ? 0x6605080F : (hover ? MenuTheme.BG_PANEL : MenuTheme.VELVET_WELL_BOT);
                NocturnalMotion.drawMiteredChamferFill(geo, 6, y, navW - 12, wl.navItemH(), 3.0f, topBg, botBg);
                NocturnalMotion.drawMiteredChamferRing(geo, 6, y, navW - 12, wl.navItemH(), 3.0f, 0.7f,
                        hover ? MenuTheme.BRASS_MID : MenuTheme.BRASS_DARK, 0x88322717);
            }
        }

        // Spring1D sliding Antique Brass category bezel
        float indY = navIndicatorY.pos();
        int activeAcc = TOP_ACCENTS[topTab];
        NocturnalMotion.drawMiteredChamferFill(geo, 6, indY, navW - 12, wl.navItemH(), 3.0f,
                0xF21E2D4F, 0xF6111A30);
        NocturnalMotion.drawMiteredChamferRing(geo, 6, indY, navW - 12, wl.navItemH(), 3.0f, 0.95f,
                MenuTheme.BRASS_HI, activeAcc);
        NocturnalMotion.drawMiteredChamferFill(geo, 7.8f, indY + 3.0f, 2.4f, wl.navItemH() - 6.0f, 0.9f,
                MenuTheme.BRASS_HI, activeAcc);
        geo.end();

        g.drawString(font, "HABITRAIN", 10, wl.compact() ? 8 : 11, MenuTheme.BRASS_HI, false);
        String brandSub = resolveBrandSubtitle(
                Component.translatable("gui.habitrain_core.menu.brand_subtitle").getString(),
                Component.translatable("gui.habitrain_core.menu.brand_subtitle_short").getString(),
                navW, font::width);
        g.drawString(font, brandSub, 10, wl.compact() ? 20 : 24, MenuTheme.TEXT_DIM, false);

        boolean showNavHint = wl.navItemH() >= 30;
        for (int i = 0; i < navCount; i++) {
            int y = wl.navTop() + i * (wl.navItemH() + wl.navGap());
            boolean enabled = isTopCategoryEnabled(i);
            boolean selected = enabled && i == topTab;
            int labelX = wl.compact() ? 28 : 32;
            int maxTextW = Math.max(32, navW - labelX - 8);

            String index = "0" + (i + 1);
            int labelY = showNavHint ? (y + (wl.compact() ? 5 : 6)) : (y + (wl.navItemH() - font.lineHeight) / 2);
            int indexY = showNavHint ? (y + (wl.compact() ? 6 : 7)) : labelY;
            NocturnalMotion.drawMonospaceDigits(g, font, index, 12, indexY,
                    selected ? TOP_ACCENTS[i] : MenuTheme.TEXT_DIM, false);
            g.drawString(font, font.plainSubstrByWidth(topLabel(i), maxTextW), labelX, labelY,
                    selected ? MenuTheme.TEXT_PRIMARY : (enabled ? MenuTheme.TEXT_SECONDARY : MenuTheme.TEXT_DIM), false);
            if (showNavHint) {
                g.drawString(font, font.plainSubstrByWidth(topHint(i), maxTextW), labelX, y + (wl.compact() ? 18 : 20),
                        selected ? MenuTheme.BRASS_MID : MenuTheme.TEXT_DIM, false);
            }
        }

        String state = Component.translatable(remoteEditable
                ? "gui.habitrain_core.menu.state_editable"
                : "gui.habitrain_core.menu.state_readonly").getString();
        int stateColor = remoteEditable ? MenuTheme.EMERALD_WAX : MenuTheme.CORAL_WAX;
        String esc = Component.translatable("gui.habitrain_core.menu.esc_back").getString();
        g.drawString(font, font.plainSubstrByWidth(state, navW - 16), 10, height - (wl.compact() ? 24 : 27), stateColor, false);
        g.drawString(font, font.plainSubstrByWidth(esc, navW - 16), 10, height - (wl.compact() ? 12 : 14), MenuTheme.TEXT_DIM, false);
    }

    public static String resolveBrandSubtitle(
            String fullSub,
            String shortSub,
            int navW,
            java.util.function.ToIntFunction<String> widthFn
    ) {
        int maxSubW = Math.max(24, navW - 18); // x = 10 + >= 8px right margin
        String safeFull = fullSub == null ? "" : fullSub;
        if (widthFn.applyAsInt(safeFull) <= maxSubW) {
            return safeFull;
        }
        String safeShort = (shortSub == null || shortSub.isBlank()) ? safeFull : shortSub;
        if (widthFn.applyAsInt(safeShort) <= maxSubW) {
            return safeShort;
        }
        int end = safeShort.length();
        while (end > 0 && widthFn.applyAsInt(safeShort.substring(0, end)) > maxSubW) {
            end--;
        }
        return safeShort.substring(0, end);
    }

    private boolean isTopCategoryVisible(int i) {
        if (i == TOP_PERMISSIONS) {
            return accessMode == AccessMode.FULL && MenuPermissions.canAccessPermissionPage();
        }
        return i >= 0 && i < TOP_COUNT;
    }

    private int visibleTopCount() {
        return isTopCategoryVisible(TOP_PERMISSIONS) ? TOP_COUNT : TOP_COUNT - 1;
    }

    private boolean isTopCategoryEnabled(int i) {
        if (!isTopCategoryVisible(i)) return false;
        if (accessMode == AccessMode.TASK_SETTINGS_ONLY) return i == TOP_MODE;
        if (accessMode == AccessMode.MAP_VOTE_ONLY) return i == TOP_OUT_GAME;
        if (accessMode == AccessMode.SCENE_SETTINGS_ONLY) return i == TOP_IN_GAME;
        return true;
    }

    private int renderSingleLockedSubBar(GuiGraphics g, int x, int y, int w,
                                         String label, int accent, int mx, int my) {
        int tabW = Math.max(60, Math.min(132, w));
        boolean hover = MenuTheme.inBounds(mx, my, x, y, tabW, SubTabBar.H);
        MenuTheme.chip(g, font, label, x, y, tabW, SubTabBar.H, accent, true);
        if (hover) MenuTheme.outline(g, x, y, tabW, SubTabBar.H, MenuTheme.BRASS_HI);
        return -1;
    }

    private void drawLockedOverlay(GuiGraphics g) {
        NocturnalMotion.drawDitheredVignette(g, width, height, 0.92f);
        int boxW = Math.min(396, width - 32);
        int boxH = 104;
        int boxX = (width - boxW) / 2;
        int boxY = (height - boxH) / 2;
        MenuTheme.panel(g, boxX, boxY, boxW, boxH);
        String lockedTitle = font.plainSubstrByWidth(
                Component.translatable("gui.habitrain_core.menu.locked_title").getString(), boxW - 24);
        String lockedSub = font.plainSubstrByWidth(
                Component.translatable("gui.habitrain_core.menu.locked_subtitle").getString(), boxW - 24);
        String lockedHint = font.plainSubstrByWidth(
                Component.translatable("gui.habitrain_core.menu.locked_hint").getString(), boxW - 24);
        String esc = Component.translatable("gui.habitrain_core.menu.esc_back").getString();
        g.drawString(font, lockedTitle, boxX + (boxW - font.width(lockedTitle)) / 2, boxY + 24, MenuTheme.CORAL_WAX, false);
        g.drawString(font, lockedSub, boxX + (boxW - font.width(lockedSub)) / 2, boxY + 48, MenuTheme.TEXT_SECONDARY, false);
        g.drawString(font, lockedHint, boxX + (boxW - font.width(lockedHint)) / 2, boxY + 66, MenuTheme.TEXT_DIM, false);
        g.drawString(font, esc, (width - font.width(esc)) / 2, height - 16, MenuTheme.TEXT_DIM, false);
    }

    private void drawWorkspaceHeader(GuiGraphics g, WorkspaceLayout wl, int accent) {
        int x = wl.contentX();
        int quickLeft = width - wl.pad();
        if (idiotVisuals != null && idiotVisuals.visible) {
            quickLeft = Math.min(quickLeft, idiotVisuals.getX() - 6);
        }
        if (replayStorage != null && replayStorage.visible) {
            quickLeft = Math.min(quickLeft, replayStorage.getX() - 6);
        }

        String label = activePageLabel();
        String breadcrumb = topLabel(topTab) + (!hasSubBar(topTab) ? "" : "  /  " + label);
        int titleY = wl.compact() ? 6 : 8;
        int hintY = wl.compact() ? 21 : 24;

        int maxTopRowW = Math.max(40, quickLeft - x);
        String fitLabel = font.plainSubstrByWidth(label, maxTopRowW);
        g.drawString(font, fitLabel, x, titleY, MenuTheme.BRASS_HI, false);

        int crumbAvail = quickLeft - (x + font.width(fitLabel) + 14);
        if (crumbAvail >= 48) {
            String fitCrumb = font.plainSubstrByWidth(breadcrumb, crumbAvail);
            g.drawString(font, fitCrumb, quickLeft - font.width(fitCrumb), titleY, MenuTheme.TEXT_DIM, false);
        }

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, hintY + 3, 16, 2.0f, 0.8f, MenuTheme.BRASS_HI, accent);
        geo.diamond(x + 19.5f, hintY + 4.0f, 1.8f, accent);
        geo.end();

        int maxHintW = Math.max(40, width - wl.pad() - (x + 25));
        String fitHint = font.plainSubstrByWidth(activePageHint(), maxHintW);
        g.drawString(font, fitHint, x + 25, hintY, MenuTheme.TEXT_SECONDARY, false);
    }

    private String activePageLabel() {
        if (accessMode == AccessMode.TASK_SETTINGS_ONLY) return "任务点设置";
        if (accessMode == AccessMode.SCENE_SETTINGS_ONLY) return "移动场景";
        if (topTab == TOP_OTHER) return "其他设置";
        if (topTab == TOP_PERMISSIONS) return topLabel(TOP_PERMISSIONS);
        return subLabel(topTab, subTab);
    }

    private String activePageHint() {
        if (accessMode == AccessMode.TASK_SETTINGS_ONLY) return "仅开放任务点设置，其他设置已锁定";
        if (accessMode == AccessMode.MAP_VOTE_ONLY) return pageHint(TOP_OUT_GAME, 0);
        if (accessMode == AccessMode.SCENE_SETTINGS_ONLY) return "管理员道具专用入口，仅编辑服务端当前地图";
        if (!hasSubBar(topTab)) return pageHint(topTab, 0);
        return pageHint(topTab, subTab);
    }

    private int activeAccent() {
        return TOP_ACCENTS[topTab];
    }

    private int contentX() {
        return currentLayout().contentX();
    }

    private int contentY() {
        return currentLayout().contentY();
    }

    private int contentW() {
        return currentLayout().contentW();
    }

    private int contentH() {
        return currentLayout().contentH();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (idiotVisuals != null && idiotVisuals.mouseClicked(mx, my, btn)) return true;
        if (replayStorage != null && replayStorage.mouseClicked(mx, my, btn)) return true;
        if (!isScreenAllowed()) return false;

        WorkspaceLayout wl = currentLayout();
        if (currentPage().hasActiveOverlay()) {
            return currentPage().mouseClicked(mx, my, btn,
                    wl.contentX() + PANEL_INNER_INSET, wl.contentY() + PANEL_INNER_INSET,
                    Math.max(1, wl.contentW() - PANEL_INNER_INSET * 2),
                    Math.max(1, wl.contentH() - PANEL_INNER_INSET * 2));
        }
        ConfigPage.SaveBarOverride activeOverride = currentPage().saveBarOverride();
        if (activeOverride == null && currentPage().canSave() && ConfigManager.getInstance().hasClientConfigConflict()) {
            int barH = wl.saveBarH();
            int reloadW = Math.min(118, Math.max(88, wl.contentW() / 3));
            int reloadH = Math.min(20, barH - 8);
            int reloadX = wl.contentX() + Math.max(4, wl.contentW() - 104 - reloadW);
            int reloadY = height - barH + (barH - reloadH) / 2;
            if (MenuTheme.inBounds(mx, my, reloadX, reloadY, reloadW, reloadH)) {
                if (pages != null && pages[TOP_IN_GAME][3] instanceof com.habitrain.core.client.gui.menu.page.SceneMotionPage scenePage
                        && scenePage.hasSessionContext()) {
                    pendingSceneSession = new PendingSceneSession(
                            scenePage.getSelectedMapKey(),
                            scenePage.getSelectedBackgroundId(),
                            scenePage.getRuntimeMapKey(),
                            scenePage.getSelectionMapKey(),
                            null,
                            scenePage.getCurrentSessionBounds(),
                            scenePage.getCurrentDescriptor());
                }
                ConfigManager.getInstance().reloadClientDraft();
                pages = null;
                return true;
            }
        }

        int navW = wl.navW();
        int navCount = visibleTopCount();
        for (int i = 0; i < navCount; i++) {
            int y = wl.navTop() + i * (wl.navItemH() + wl.navGap());
            if (MenuTheme.inBounds(mx, my, 6, y, navW - 12, wl.navItemH())) {
                if (!isTopCategoryEnabled(i)) return true;
                currentPage().flushPending();
                boolean switched = i != topTab;
                topTab = i;
                if (switched) {
                    subTab = 0;
                    if (topTab == TOP_PERMISSIONS) {
                        com.habitrain.core.client.cache.ClientMenuGateAdminSession.requestRefresh();
                    }
                }
                MenuSounds.playClick();
                return true;
            }
        }

        if (hasSubBar(topTab) && subHitThisFrame >= 0
                && my >= wl.headerH() && my < wl.headerH() + SubTabBar.H) {
            if (accessMode == AccessMode.TASK_SETTINGS_ONLY && subHitThisFrame != 0) return true;
            if (subHitThisFrame != subTab) currentPage().flushPending();
            subTab = subHitThisFrame;
            MenuSounds.playClick();
            return true;
        }

        if (currentPage().canSave()) {
            if (activeOverride != null) {
                if (saveBar.mouseClickedOverride(mx, my, wl.contentX(), wl.contentW(), height, activeOverride)) {
                    MenuSounds.playClick();
                    if (activeOverride.onSave() != null) activeOverride.onSave().run();
                    return true;
                }
            } else if (saveBar.mouseClicked(mx, my, wl.contentX(), wl.contentW(), height,
                    currentPage().isSaveAllowed())) {
                MenuSounds.playClick();
                if (!remoteEditable || !MenuPermissions.canEditRemoteConfigs(configUpdateScope())) {
                    MenuPermissions.showDeniedMessage();
                    return true;
                }
                ConfigPage page = currentPage();
                page.flushPending();
                page.save();
                saveConfigNow();
                return true;
            }
        }

        if (MenuTheme.inBounds(mx, my, wl.contentX(), wl.contentY(), wl.contentW(), wl.contentH())) {
            return currentPage().mouseClicked(mx, my, btn,
                    wl.contentX() + PANEL_INNER_INSET, wl.contentY() + PANEL_INNER_INSET,
                    Math.max(1, wl.contentW() - PANEL_INNER_INSET * 2),
                    Math.max(1, wl.contentH() - PANEL_INNER_INSET * 2));
        }
        return super.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (!isScreenAllowed()) return false;
        return currentPage().mouseDragged(mx, my, btn, dx, dy,
                contentX() + PANEL_INNER_INSET, contentY() + PANEL_INNER_INSET,
                Math.max(1, contentW() - PANEL_INNER_INSET * 2),
                Math.max(1, contentH() - PANEL_INNER_INSET * 2));
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (!isScreenAllowed()) return false;
        return currentPage().mouseReleased(mx, my, btn);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!isScreenAllowed()) return false;
        if (currentPage().hasActiveOverlay() || MenuTheme.inBounds(mx, my, contentX(), contentY(), contentW(), contentH())) {
            return currentPage().mouseScrolled(mx, my, sx, sy,
                    contentX() + PANEL_INNER_INSET, contentY() + PANEL_INNER_INSET,
                    Math.max(1, contentW() - PANEL_INNER_INSET * 2),
                    Math.max(1, contentH() - PANEL_INNER_INSET * 2));
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mod) {
        if (idiotVisuals != null && idiotVisuals.isFocused() && (key == 257 || key == 335 || key == 32)) {
            idiotVisuals.onPress();
            return true;
        }
        if (key == 258) return super.keyPressed(key, scan, mod);
        if (!isScreenAllowed()) {
            if (key == 256) {
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
            return false;
        }
        if (currentPage().keyPressed(key, scan, mod)) return true;
        if (key == 256) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mod);
    }

    @Override
    public boolean charTyped(char ch, int mod) {
        if (!isScreenAllowed()) return false;
        if (currentPage().charTyped(ch, mod)) return true;
        return super.charTyped(ch, mod);
    }

    @Override
    public void onClose() {
        ConfigPage page = currentPage();
        page.flushPending();
        if (!page.skipAutoSaveOnClose() && page.isSaveAllowed() && remoteEditable
                && MenuPermissions.canEditRemoteConfigs(configUpdateScope())) {
            page.save();
            saveConfigNow();
        }
        com.habitrain.core.client.cache.ClientServerMapConfigSession.setListener(null);
        com.habitrain.core.client.cache.ClientMenuGateAdminSession.setListener(null);
        ConfigManager.getInstance().endClientEditing();
        ConfigUpdateContext.setCurrentScope(ConfigUpdateScope.FULL_MOD_MENU);
        ConfigUpdateContext.setCurrentSceneMapKey("");
        Minecraft.getInstance().setScreen(parent);
    }

    public ConfigUpdateScope configUpdateScope() {
        return switch (accessMode) {
            case FULL -> ConfigUpdateScope.FULL_MOD_MENU;
            case TASK_SETTINGS_ONLY -> ConfigUpdateScope.BACKPACK_TASKS;
            case MAP_VOTE_ONLY -> ConfigUpdateScope.BACKPACK_MAP_VOTE;
            case SCENE_SETTINGS_ONLY -> ConfigUpdateScope.ADMIN_SCENE_TOOL;
        };
    }

    private boolean isScreenAllowed() {
        if (accessMode == AccessMode.FULL) {
            return MenuPermissions.canEditRemoteConfigs(ConfigUpdateScope.FULL_MOD_MENU);
        }
        if (accessMode == AccessMode.MAP_VOTE_ONLY) {
            return MenuPermissions.canEditRemoteConfigs(ConfigUpdateScope.BACKPACK_MAP_VOTE);
        }
        return true;
    }
}
