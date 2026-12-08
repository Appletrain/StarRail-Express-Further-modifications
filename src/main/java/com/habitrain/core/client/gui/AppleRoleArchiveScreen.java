package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.utils.FlagUtils;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 星穹棱镜 · 乘员观测总览（全面重构替代旧版角色介绍界面）。
 *
 * <p>采用严格的从左至右「三栏式星穹观测台」信息架构与深空磨砂岩蓝 + 冷铂冰青棱镜视觉设计：</p>
 * <ul>
 *   <li><b>左栏（01 · 所有的分类与筛选条件）</b>：集成关键词/拼音实时检索、一键重置、范围与标签模式矩阵、
 *       以及完整纵向展开的九大阵营/类别导航栏（配局内左上角同源阵营标识、条目计数与占比微光条，零截断）。</li>
 *   <li><b>中栏（02 · 角色列表）</b>：高密度磁吸流式卡片，左侧六角棱镜舱直接承载局内左上角同款阵营像素标识（14:17 原生比例），
 *       配合弹性跟随光轨、阵营色点与禁用状态胶囊。</li>
 *   <li><b>右栏（03 · 角色具体详情）</b>：双层反向旋转星盘头像框、阵营大尺寸高清像素标识、内联状态/随机池/商店快捷胶囊、
 *       凹陷式滑动胶囊页签坞与模块化磨砂档案阅览舱。</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class AppleRoleArchiveScreen extends Screen implements RoleIntroduceScreenRefreshAccess {

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final String TELEMETRY_TAG = "ASTRAL CREW OBSERVATORY  //  REGISTRY";

    private static final long OPEN_SCAN_MS = 560L;
    private static final long CLOSE_MS = 210L;
    private static final long HERO_SWITCH_MS = 420L;

    private static final int BTN_BACK = 0;
    private static final int BTN_PERF = 1;
    private static final int BTN_CLOSE = 2;

    /**
     * 纯函数响应式布局结果（支持未选定浏览态、选定后左栏收起+名录压缩态、以及左栏临时重展开态的连续插值）。
     *
     * @param filterCollapse  0.0 = 左栏完整展开；1.0 = 左栏滑出屏幕左侧并停靠 {@code expandX/expandW} 展开钮
     * @param selectionExpand 0.0 = 未选定角色（右侧为空，中栏完整双行卡）；1.0 = 已选定角色（列表压缩至左侧，右栏最大化）
     */
    record ColumnsLayout(
            boolean compact,
            int stageX, int stageW, int colGap,
            int headerY, int headerH,
            int panelY, int panelH, int footerH,
            int expandX, int expandW,
            int filterX, int filterW,
            int rosterX, int rosterW,
            int detailX, int detailW
    ) {
    }

    static ColumnsLayout solveColumns(int screenW, int screenH) {
        return solveColumns(screenW, screenH, 0.0f, 0.0f);
    }

    static ColumnsLayout solveColumns(int screenW, int screenH, float filterCollapse, float selectionExpand) {
        float fc = DecoArt.clamp01(filterCollapse);
        float se = DecoArt.clamp01(selectionExpand);

        boolean compact = screenH <= 275 || screenW <= 470;
        int margin = compact ? 6 : 12;
        int stageW = Math.max(280, Math.min(screenW - margin * 2, 940));
        int stageX = (screenW - stageW) / 2;

        int headerY = compact ? 3 : 6;
        int headerH = compact ? 17 : 22;
        int panelY = headerY + headerH + (compact ? 3 : 5);
        int footerH = compact ? 10 : 14;
        int panelH = Math.max(110, screenH - panelY - footerH - 2);

        int colGap = compact ? 4 : 8;
        int usable = Math.max(240, stageW - colGap * 2);
        int expandW = compact ? 16 : (stageW >= 780 ? 22 : 20);

        int fullFilterW = Mth.clamp(Math.round(usable * (compact ? 0.265f : 0.215f)), compact ? 106 : 138, 196);
        int fullRosterW = Mth.clamp(Math.round(usable * (compact ? 0.315f : 0.275f)), compact ? 118 : 158, 248);
        if (fullFilterW + fullRosterW > usable - 115) {
            float k = Math.max(0.3f, (usable - 115) / (float) Math.max(1, fullFilterW + fullRosterW));
            fullFilterW = Math.max(68, Math.round(fullFilterW * k));
            fullRosterW = Math.max(78, Math.round(fullRosterW * k));
        }
        int compactRosterW = Math.min(fullRosterW,
                Mth.clamp(Math.round(usable * (compact ? 0.225f : 0.155f)), compact ? 88 : 114, 142));

        int filterW = fullFilterW;
        int filterX = Math.round(Mth.lerp(fc, stageX, -filterW - 8.0f));
        int expandX = Math.round(Mth.lerp(fc, -expandW - 6.0f, stageX));

        float rosterLeftOpen = stageX + filterW + colGap;
        float rosterLeftCollapsed = stageX + expandW + colGap;
        int rosterX = Math.round(Mth.lerp(fc, rosterLeftOpen, rosterLeftCollapsed));
        int rosterW = Math.round(Mth.lerp(se, fullRosterW, compactRosterW));

        int detailX = rosterX + rosterW + colGap;
        int detailW = Math.max(115, stageX + stageW - detailX);
        return new ColumnsLayout(compact, stageX, stageW, colGap, headerY, headerH,
                panelY, panelH, footerH, expandX, expandW, filterX, filterW, rosterX, rosterW, detailX, detailW);
    }

    /**
     * 页签宽度分配器：优先压缩各页签左右留白，确保「详细介绍」「初始物品」等四字页签绝不被均分截断。
     */
    static int[] solveTabWidths(int[] textWidths, int innerW, int idealPad) {
        int count = textWidths.length;
        int[] out = new int[count];
        if (count == 0) return out;
        int sumText = 0;
        for (int tw : textWidths) {
            sumText += Math.max(0, tw);
        }
        if (sumText + idealPad * count <= innerW) {
            for (int i = 0; i < count; i++) {
                out[i] = Math.max(8, textWidths[i] + idealPad);
            }
            return out;
        }
        int minPad = 6;
        if (sumText + minPad * count <= innerW) {
            int availPad = innerW - sumText;
            int basePad = availPad / count;
            int rem = availPad - basePad * count;
            for (int i = 0; i < count; i++) {
                out[i] = Math.max(8, textWidths[i] + basePad + (i < rem ? 1 : 0));
            }
            return out;
        }
        int totalWeight = Math.max(1, sumText + minPad * count);
        int used = 0;
        for (int i = 0; i < count; i++) {
            if (i == count - 1) {
                out[i] = Math.max(8, innerW - used);
            } else {
                int w = Math.max(8, Math.round(innerW * ((textWidths[i] + minPad) / (float) totalWeight)));
                out[i] = w;
                used += w;
            }
        }
        return out;
    }

    private final @Nullable Screen parent;
    private final RoleArchiveCatalog catalog = new RoleArchiveCatalog();
    private final RoleArchiveEdgeFx edgeFx = new RoleArchiveEdgeFx();

    private @Nullable Object selectedEntry;
    private @Nullable Object displayedDetailEntry;
    private boolean filterDrawerExpanded = true;
    private float filterCollapse;
    private float selectionExpand;
    private float expandBtnHover;
    private float collapseBtnHover;
    private final List<RoleArchiveTabs.Tab> detailTabs = new ArrayList<>();
    private int activeTabIndex;

    // 三栏独立平滑滚动
    private float catScroll;
    private float catTargetScroll;
    private float maxCatScroll;
    private float listScroll;
    private float listTargetScroll;
    private float maxListScroll;
    private float detailScroll;
    private float detailTargetScroll;
    private float maxDetailScroll;
    private boolean draggingCatSb;
    private boolean draggingListSb;
    private boolean draggingDetailSb;
    private double dragStartY;
    private float dragStartScroll;

    // 时钟
    private long openedAtMs = -1L;
    private long lastFrameMs = -1L;
    private long closingAtMs = -1L;
    private long selectedAtMs = -1L;
    private long tabSwitchedAtMs = -1L;
    private long listChangedAtMs = -1L;
    private boolean closeDispatched;

    // 动画状态
    private int currentAccent = DecoArt.CYAN;
    private float parallaxX;
    private float parallaxY;
    private float displayCount = -1.0f;
    private float catGliderY = -1.0f;
    private boolean snapCatGlider = true;
    private float gliderY = -1.0f;
    private boolean snapGlider = true;
    private float tabUnderX = -1.0f;
    private float tabUnderW;
    private float searchFocusAnim;
    private float backAnim;
    private float resetHover;
    private float emptyResetHover;
    private float shopChipHover;
    private float filterAnim;
    private final float[] catHover = new float[RoleArchiveCatalog.CATEGORIES.size()];
    private final float[] modeHover = new float[RoleArchiveCatalog.FilterMode.values().length];
    private final float[] tabHover = new float[16];
    private final float[] btnHover = new float[3];
    private final float[] fBtnHover = new float[4];
    private final Map<Object, Float> cardHover = new HashMap<>();
    private boolean lightweight;
    private float motionScale = 1.0f;

    // Pose 偏移同步（1.21.1 scissor 需叠加当前平移量）
    private int offX;
    private int offY;

    // 控件与三栏几何坐标
    private EditBox searchBox;
    private boolean compact;
    private int stageX, stageW, colGap, headerY, headerH, footerH;
    private int panelY, panelH, pad, colHeadH;
    private int expandX, expandW;
    private int filterX, filterW, rosterX, rosterW, detailX, detailW;

    // 左栏（所有的分类条件）
    private int collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH;
    private int resetX, resetY, resetW, resetH;
    private int searchX, searchY, searchW, searchH, clearX, clearY, clearSize;
    private int modeAreaX, modeAreaY, modeAreaW, modeAreaH, modeRowH;
    private int catSubLabelY;
    private int catListX, catListY, catListW, catListH, catSbX, catRowH, catGap;

    // 中栏（角色列表）
    private int listX, listY, listW, listH, listSbX, cardH, cardGap;
    private int emptyResetX, emptyResetY, emptyResetW, emptyResetH;

    // 右栏（角色具体详情）
    private int heroX, heroY, heroW, heroH;
    private int shopChipX, shopChipY, shopChipW, shopChipH, shopTabIndex = -1;
    private int tabX, tabY, tabW, tabH;
    private int wellX, wellY, wellW, wellH;
    private int contentX, contentY, contentW, contentH, detailSbX;

    // 顶栏按钮
    private int backX, perfX, closeX, btnY, btnH, backW, perfW, closeW;

    private final int[] modeRectX = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectY = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectW = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectH = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] tabRectX = new int[16];
    private final int[] tabRectW = new int[16];

    // 标签筛选抽屉面板
    private boolean filterOpen;
    private final LinkedHashMap<String, Component> allFlagOptions = new LinkedHashMap<>();
    private final List<String> visibleFlagKeys = new ArrayList<>();
    private final Set<String> draftFlags = new LinkedHashSet<>();
    private EditBox filterSearchBox;
    private float filterScroll;
    private float filterMaxScroll;
    private int fModalX, fModalY, fModalW, fModalH;
    private int fSearchX, fSearchY, fSearchW, fSearchH;
    private int fListX, fListY, fListW, fListH;
    private int fBtnAllX, fBtnClearX, fBtnCancelX, fBtnApplyX, fBtnY, fBtnW, fBtnH;
    private static final int F_ROW_H = 18;
    private static final int F_ROW_STRIDE = 20;

    public AppleRoleArchiveScreen(RoleIntroScreenRegistry.Request request) {
        super(Component.translatable("screen.habitrain_core.role_archive.title"));
        this.parent = request != null ? request.parent() : null;
        if (request != null) {
            if (request.initialRole() != null) {
                this.selectedEntry = catalog.normalizeEntry(request.initialRole());
            } else if (request.initialModifier() != null) {
                this.selectedEntry = request.initialModifier();
            }
            if (request.preferCurrentMode() && RoleArchiveCatalog.isGameRunning()) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.CURRENT);
            }
        }
        this.filterDrawerExpanded = (this.selectedEntry == null);
    }

    // ==================== 生命周期 ====================

    @Override
    protected void init() {
        super.init();
        lightweight = ClientVisualPreferences.isLightweightInventory();
        if (catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT
                && !RoleArchiveCatalog.canUseCurrentMode(this.minecraft)) {
            catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
        }

        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);

        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (!catalog.filteredEntries().contains(selectedEntry)
                    && catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
                catalog.refresh(this.minecraft);
            }
            if (!catalog.filteredEntries().contains(selectedEntry)) {
                selectedEntry = null;
                filterDrawerExpanded = true;
            }
        }

        displayedDetailEntry = selectedEntry;
        filterCollapse = (selectedEntry != null && !filterDrawerExpanded) ? 1.0f : 0.0f;
        selectionExpand = selectedEntry != null ? 1.0f : 0.0f;
        edgeFx.onEntryChanged(selectedEntry, Util.getMillis());

        computeLayout();
        initSearchBoxes();
        syncSearchBoxGeometry();

        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        rebuildTabs(Mth.clamp(activeTabIndex, 0, 15), false);
        scrollCategoryIntoView(true);
        scrollSelectedIntoView(true);
        snapCatGlider = true;
        snapGlider = true;
    }

    private void computeLayout() {
        float easedFc = DecoArt.easeInOutCubic(filterCollapse);
        float easedSe = DecoArt.easeInOutCubic(selectionExpand);
        ColumnsLayout cols = solveColumns(this.width, this.height, easedFc, easedSe);
        compact = cols.compact();
        stageX = cols.stageX();
        stageW = cols.stageW();
        colGap = cols.colGap();
        headerY = cols.headerY();
        headerH = cols.headerH();
        panelY = cols.panelY();
        panelH = cols.panelH();
        footerH = cols.footerH();
        expandX = cols.expandX();
        expandW = cols.expandW();
        filterX = cols.filterX();
        filterW = cols.filterW();
        rosterX = cols.rosterX();
        rosterW = cols.rosterW();
        detailX = cols.detailX();
        detailW = cols.detailW();

        pad = compact ? 5 : 7;
        colHeadH = compact ? 13 : 16;

        // ---- 左栏：01 分类与筛选控制台 ----
        collapseBtnH = compact ? 11 : 12;
        collapseBtnW = selectedEntry != null ? (compact ? 14 : 16) : 0;
        collapseBtnX = filterX + filterW - pad - collapseBtnW;
        collapseBtnY = panelY + pad + (colHeadH - collapseBtnH) / 2;

        Component resetLabel = Component.translatable("screen.habitrain_core.role_archive.reset");
        resetW = this.font.width(resetLabel) + 10;
        resetH = compact ? 11 : 12;
        resetX = (collapseBtnW > 0 ? collapseBtnX - 3 : filterX + filterW - pad) - resetW;
        resetY = panelY + pad + (colHeadH - resetH) / 2;

        searchX = filterX + pad;
        searchY = panelY + pad + colHeadH + (compact ? 2 : 4);
        searchW = filterW - pad * 2;
        searchH = compact ? 14 : 16;
        clearSize = 10;
        clearX = searchX + searchW - clearSize - 2;
        clearY = searchY + (searchH - clearSize) / 2;

        modeRowH = compact ? 13 : 15;
        modeAreaX = filterX + pad;
        modeAreaY = searchY + searchH + (compact ? 3 : 5);
        modeAreaW = filterW - pad * 2;
        modeAreaH = modeRowH * 2 + (compact ? 2 : 3);

        catSubLabelY = modeAreaY + modeAreaH + (compact ? 3 : 5);
        int catHeaderSpan = compact ? 10 : 12;
        catListX = filterX + pad;
        catListY = catSubLabelY + catHeaderSpan;
        catListH = Math.max(36, panelY + panelH - pad - catListY);
        int nCats = RoleArchiveCatalog.CATEGORIES.size();
        catGap = compact ? 1 : 2;
        int minCatH = compact ? 14 : 17;
        int maxCatH = compact ? 18 : 23;
        catRowH = Mth.clamp((catListH - (nCats - 1) * catGap) / nCats, minCatH, maxCatH);
        boolean catNeedsScroll = nCats * (catRowH + catGap) - catGap > catListH;
        catSbX = filterX + filterW - pad - SCROLL_W;
        catListW = Math.max(40, filterW - pad * 2 - (catNeedsScroll ? SCROLL_W + 3 : 0));

        // ---- 中栏：02 角色列表（随选定进度从完整双行卡平滑压缩为单行紧凑条） ----
        int fullCardH = compact ? 25 : 30;
        int compactCardH = compact ? 19 : 23;
        cardH = Math.round(Mth.lerp(easedSe, fullCardH, compactCardH));
        cardGap = compact ? 2 : (easedSe > 0.6f ? 2 : 3);
        int rPad = easedSe > 0.5f ? Math.max(4, pad - 1) : pad;
        listX = rosterX + rPad;
        listY = panelY + pad + colHeadH + (compact ? 2 : 4);
        listW = Math.max(44, rosterW - rPad * 2 - SCROLL_W - 3);
        listH = Math.max(40, panelY + panelH - pad - listY);
        listSbX = rosterX + rosterW - rPad - SCROLL_W;

        emptyResetW = Math.min(listW - 4, this.font.width(resetLabel) + 18);
        emptyResetH = 15;
        emptyResetX = listX + (listW - emptyResetW) / 2;
        emptyResetY = listY + listH / 2 + 18;

        // ---- 右栏：03 角色具体详情 ----
        heroX = detailX + pad;
        heroY = panelY + pad;
        heroW = detailW - pad * 2;
        heroH = compact ? 44 : 66;
        tabX = heroX;
        tabY = heroY + heroH + (compact ? 3 : 5);
        tabW = heroW;
        tabH = compact ? 15 : 18;
        wellX = heroX;
        wellY = tabY + tabH + (compact ? 3 : 5);
        wellW = heroW;
        wellH = Math.max(36, panelY + panelH - pad - wellY);
        contentX = wellX + 8;
        contentY = wellY + 6;
        contentW = Math.max(40, wellW - 16 - SCROLL_W - 3);
        contentH = Math.max(20, wellH - 12);
        detailSbX = wellX + wellW - 5 - SCROLL_W;
        shopChipW = 0;

        // ---- 顶栏按钮 ----
        btnH = compact ? 15 : 16;
        btnY = headerY + (headerH - btnH) / 2;
        closeW = btnH;
        closeX = stageX + stageW - closeW;
        refreshHeaderButtonWidths();

        // ---- 标签筛选磨砂抽屉 ----
        fModalW = Math.min(stageW - 16, 348);
        fModalH = Math.min(this.height - 20, 272);
        fModalX = Math.max(8, stageX + 6);
        if (fModalX + fModalW > stageX + stageW - 6) {
            fModalX = (this.width - fModalW) / 2;
        }
        fModalY = (this.height - fModalH) / 2;
        fSearchX = fModalX + 14;
        fSearchY = fModalY + 34;
        fSearchW = fModalW - 28;
        fSearchH = 15;
        fListX = fModalX + 12;
        fListY = fSearchY + fSearchH + 6;
        fListW = fModalW - 24;
        fBtnH = 16;
        fBtnY = fModalY + fModalH - fBtnH - 9;
        fListH = Math.max(40, fBtnY - 6 - fListY);
        fBtnW = (fModalW - 24 - 12) / 4;
        fBtnAllX = fModalX + 12;
        fBtnClearX = fBtnAllX + fBtnW + 4;
        fBtnCancelX = fBtnClearX + fBtnW + 4;
        fBtnApplyX = fBtnCancelX + fBtnW + 4;
    }

    private void syncSearchBoxGeometry() {
        if (searchBox == null) return;
        searchBox.setX(searchX + 14);
        searchBox.setY(searchY + (searchH - 8) / 2);
        searchBox.setWidth(Math.max(20, searchW - 28));
        boolean vis = filterCollapse < 0.82f;
        boolean act = filterCollapse < 0.25f;
        searchBox.visible = vis;
        searchBox.active = act;
        if (!act && searchBox.isFocused()) {
            searchBox.setFocused(false);
            if (getFocused() == searchBox) {
                setFocused(null);
            }
        }
    }

    private void refreshHeaderButtonWidths() {
        Component perfLabel = Component.translatable(lightweight
                ? "screen.habitrain_core.role_archive.mode_light"
                : "screen.habitrain_core.role_archive.mode_full");
        perfW = Math.max(52, this.font.width(perfLabel) + 12);
        perfX = closeX - perfW - 4;
        Component backLabel = Component.translatable("screen.habitrain_core.role_archive.back",
                Math.max(1, catalog.historyDepth()));
        backW = Math.max(52, this.font.width(backLabel) + 12);
        backX = perfX - backW - 4;
    }

    private void initSearchBoxes() {
        String existing = searchBox != null ? searchBox.getValue() : catalog.searchQuery();
        if (searchBox != null) removeWidget(searchBox);
        searchBox = new EditBox(this.font, searchX + 14, searchY + (searchH - 8) / 2,
                Math.max(20, searchW - 28), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setTextColor(DecoArt.INK_BRIGHT);
        searchBox.setValue(existing);
        searchBox.setResponder(this::onSearchChanged);
        addWidget(searchBox);

        String existingFilter = filterSearchBox != null ? filterSearchBox.getValue() : "";
        if (filterSearchBox != null) removeWidget(filterSearchBox);
        filterSearchBox = new EditBox(this.font, fSearchX + 15, fSearchY + (fSearchH - 8) / 2,
                Math.max(40, fSearchW - 20), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        filterSearchBox.setBordered(false);
        filterSearchBox.setMaxLength(48);
        filterSearchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.DARK_GRAY));
        filterSearchBox.setTextColor(DecoArt.INK_BRIGHT);
        filterSearchBox.setValue(existingFilter);
        filterSearchBox.setResponder(text -> refreshVisibleFlagKeys());
        filterSearchBox.visible = filterOpen;
        filterSearchBox.active = filterOpen;
        addWidget(filterSearchBox);
    }

    @Override
    public void habitrain$refreshRoleExtensions() {
        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);
        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (!catalog.filteredEntries().contains(selectedEntry)) {
                selectEntry(null, false, false);
                filterDrawerExpanded = true;
                return;
            }
            displayedDetailEntry = selectedEntry;
        }
        rebuildTabs(activeTabIndex, false);
    }

    @Override
    public void onClose() {
        if (filterOpen) {
            closeFilterModal();
            return;
        }
        beginClose();
    }

    private void beginClose() {
        if (closingAtMs >= 0L || !animated()) {
            finishClose();
            return;
        }
        closingAtMs = Util.getMillis();
        if (searchBox != null) searchBox.setFocused(false);
        draggingCatSb = false;
        draggingListSb = false;
        draggingDetailSb = false;
        ArchiveSounds.close();
    }

    private void finishClose() {
        if (closeDispatched) return;
        closeDispatched = true;
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.minecraft.setScreen(parent);
        }
    }

    private boolean animated() {
        return motionScale > 0.01f;
    }

    private boolean interactive() {
        return closingAtMs < 0L && !filterOpen;
    }

    // ==================== 数据联动 ====================

    private void onSearchChanged(String text) {
        catalog.setSearchQuery(text);
        applyListChange(true);
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchBox.setTextColor(emptySearch ? DecoArt.CORAL : DecoArt.INK_BRIGHT);
    }

    private void resetAllFilters() {
        if (!catalog.hasActiveFilters()) return;
        catalog.resetAllFilters();
        if (searchBox != null) {
            searchBox.setResponder(s -> {});
            searchBox.setValue("");
            searchBox.setTextColor(DecoArt.INK_BRIGHT);
            searchBox.setResponder(this::onSearchChanged);
        }
        applyListChange(true);
        scrollCategoryIntoView(false);
        ArchiveSounds.apply();
    }

    private void applyListChange(boolean clearHistory) {
        if (clearHistory) catalog.clearHistory();
        listTargetScroll = 0.0f;
        catalog.refresh(this.minecraft);
        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        listChangedAtMs = Util.getMillis();
        if (selectedEntry != null && !catalog.filteredEntries().contains(selectedEntry)) {
            catalog.clearHistory();
            filterDrawerExpanded = true;
            selectEntry(null, false, false);
        }
        scrollSelectedIntoView(true);
        snapGlider = true;
    }

    private void setCategory(int index) {
        if (index == catalog.categoryIndex()) return;
        catalog.setCategoryIndex(index);
        scrollCategoryIntoView(false);
        applyListChange(false);
        ArchiveSounds.category();
    }

    private void setMode(RoleArchiveCatalog.FilterMode mode) {
        if (mode == RoleArchiveCatalog.FilterMode.FILTER) {
            openFilterModal();
            return;
        }
        if (catalog.mode() == mode) return;
        catalog.setMode(mode);
        applyListChange(true);
        ArchiveSounds.toggle();
    }

    private void recomputeCategoryScrollBounds() {
        int n = RoleArchiveCatalog.CATEGORIES.size();
        int stride = catRowH + catGap;
        int totalH = Math.max(0, n * stride - catGap);
        maxCatScroll = Math.max(0.0f, totalH - catListH);
        catTargetScroll = Mth.clamp(catTargetScroll, 0.0f, maxCatScroll);
        catScroll = Mth.clamp(catScroll, 0.0f, maxCatScroll);
    }

    private void recomputeListScrollBounds() {
        int stride = cardH + cardGap;
        int totalH = Math.max(0, catalog.filteredEntries().size() * stride - cardGap);
        maxListScroll = Math.max(0.0f, totalH - listH);
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, maxListScroll);
        listScroll = Mth.clamp(listScroll, 0.0f, maxListScroll);
    }

    private void recomputeDetailScrollBounds() {
        if (activeTabIndex >= 0 && activeTabIndex < detailTabs.size()) {
            RoleArchiveTabs.Tab tab = detailTabs.get(activeTabIndex);
            tab.layout(this.font, contentW);
            maxDetailScroll = Math.max(0.0f, tab.contentHeight() - contentH);
        } else {
            maxDetailScroll = 0.0f;
        }
        detailTargetScroll = Mth.clamp(detailTargetScroll, 0.0f, maxDetailScroll);
        detailScroll = Mth.clamp(detailScroll, 0.0f, maxDetailScroll);
    }

    private void selectEntry(@Nullable Object next, boolean playSound, boolean pushHistory) {
        Object normalized = catalog.normalizeEntry(next);
        if (pushHistory && selectedEntry != null && normalized != null && !normalized.equals(selectedEntry)) {
            catalog.pushHistory(selectedEntry, activeTabIndex);
        }
        if (normalized != null) {
            filterDrawerExpanded = false;
        } else {
            filterDrawerExpanded = true;
        }
        boolean changed = normalized != null ? !normalized.equals(selectedEntry) : selectedEntry != null;
        long now = Util.getMillis();
        if (!changed) {
            if (normalized != null) {
                edgeFx.onEntryChanged(normalized, now);
            }
            return;
        }
        selectedEntry = normalized;
        if (normalized != null) {
            displayedDetailEntry = normalized;
        }
        selectedAtMs = now;
        tabUnderX = -1.0f;
        edgeFx.onEntryChanged(normalized, now);
        if (playSound && normalized != null) {
            if (pushHistory) {
                ArchiveSounds.link();
            } else {
                ArchiveSounds.select(Math.max(0, catalog.filteredEntries().indexOf(normalized)));
            }
        }
        if (normalized != null) {
            rebuildTabs(0, false);
        }
    }

    private void expandFilterDrawer() {
        if (filterDrawerExpanded) return;
        filterDrawerExpanded = true;
        ArchiveSounds.category();
    }

    private void collapseFilterDrawer() {
        if (!filterDrawerExpanded || selectedEntry == null) return;
        filterDrawerExpanded = false;
        if (searchBox != null) searchBox.setFocused(false);
        ArchiveSounds.category();
    }

    private void rebuildTabs(int desiredTab, boolean playSound) {
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        detailTabs.clear();
        shopTabIndex = -1;
        if (detailTarget != null) {
            detailTabs.addAll(RoleArchiveTabs.buildFor(detailTarget, this::navigateCrossLink));
            String shopTitle = Component.translatable("screen.roleintroduce.detail.shop").getString();
            for (int i = 0; i < detailTabs.size(); i++) {
                if (shopTitle.equals(detailTabs.get(i).title().getString())) {
                    shopTabIndex = i;
                    break;
                }
            }
        }
        activeTabIndex = detailTabs.isEmpty() ? 0 : Mth.clamp(desiredTab, 0, detailTabs.size() - 1);
        detailScroll = 0.0f;
        detailTargetScroll = 0.0f;
        tabUnderX = -1.0f;
        tabSwitchedAtMs = Math.max(tabSwitchedAtMs, Util.getMillis());
        recomputeDetailScrollBounds();
        if (playSound) ArchiveSounds.tab();
    }

    private void switchTab(int next) {
        if (selectedEntry != null) {
            filterDrawerExpanded = false;
        }
        if (next == activeTabIndex || next < 0 || next >= detailTabs.size()) return;
        activeTabIndex = next;
        detailScroll = 0.0f;
        detailTargetScroll = 0.0f;
        tabSwitchedAtMs = Util.getMillis();
        recomputeDetailScrollBounds();
        ArchiveSounds.tab();
    }

    private void navigateCrossLink(Object target) {
        if (target == null) return;
        selectEntry(target, true, true);
        scrollSelectedIntoView(false);
    }

    private void goBackHistory() {
        RoleArchiveCatalog.HistoryStep step = catalog.popHistory();
        if (step == null) return;
        selectedEntry = catalog.normalizeEntry(step.entry());
        if (selectedEntry != null) {
            displayedDetailEntry = selectedEntry;
            filterDrawerExpanded = false;
        }
        long now = Util.getMillis();
        selectedAtMs = now;
        edgeFx.onEntryChanged(selectedEntry, now);
        rebuildTabs(step.tabIndex(), false);
        scrollSelectedIntoView(false);
        ArchiveSounds.back();
    }

    private void scrollCategoryIntoView(boolean snap) {
        int idx = catalog.categoryIndex();
        float top = idx * (catRowH + catGap);
        float bottom = top + catRowH;
        if (top < catTargetScroll) {
            catTargetScroll = top;
        } else if (bottom > catTargetScroll + catListH) {
            catTargetScroll = bottom - catListH;
        }
        catTargetScroll = Mth.clamp(catTargetScroll, 0.0f, maxCatScroll);
        if (snap) catScroll = catTargetScroll;
    }

    private void scrollSelectedIntoView(boolean snap) {
        if (selectedEntry == null) return;
        int idx = catalog.filteredEntries().indexOf(selectedEntry);
        if (idx < 0) return;
        float top = idx * (cardH + cardGap);
        float bottom = top + cardH;
        if (top < listTargetScroll) {
            listTargetScroll = top;
        } else if (bottom > listTargetScroll + listH) {
            listTargetScroll = bottom - listH;
        }
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, maxListScroll);
        if (snap) listScroll = listTargetScroll;
    }

    private void toggleLightweightMode() {
        boolean next = !ClientVisualPreferences.isLightweightInventory();
        ClientVisualPreferences.setLightweightInventory(next);
        lightweight = next;
        refreshHeaderButtonWidths();
        ArchiveSounds.toggle();
    }

    // ==================== 渲染管线 ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        lightweight = ClientVisualPreferences.isLightweightInventory();
        motionScale = lightweight ? 0.0f : (this.minecraft != null
                ? this.minecraft.options.screenEffectScale().get().floatValue() : 1.0f);
        boolean anim = animated();

        if (openedAtMs < 0L) {
            openedAtMs = now;
            listChangedAtMs = now + (anim ? 70L : 0L);
            selectedAtMs = now + (anim ? 110L : 0L);
            tabSwitchedAtMs = now + (anim ? 180L : 0L);
            if (anim) ArchiveSounds.open();
        }
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        lastFrameMs = now;
        long t = now - openedAtMs;
        float timeSec = t / 1000.0f;

        // ---- 星穹棱镜展开 / 收拢时间轴 ----
        float scanProgress = anim ? DecoArt.window(t, 0L, OPEN_SCAN_MS) : 1.0f;
        float closeProgress = 0.0f;
        if (closingAtMs >= 0L) {
            long ct = now - closingAtMs;
            closeProgress = anim ? DecoArt.easeInCubic(DecoArt.window(ct, 0L, CLOSE_MS)) : 1.0f;
            if (ct >= CLOSE_MS && !closeDispatched && this.minecraft != null) {
                this.minecraft.tell(this::finishClose);
            }
        }
        float overlay = 1.0f - closeProgress;

        // ---- 连续平滑状态量与渐进式三栏折叠驱动 ----
        Object accentTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        currentAccent = DecoArt.mix(currentAccent, RoleArchiveCatalog.accentColor(accentTarget), Math.min(1.0f, dt * 9.5f));
        float tnx = Mth.clamp(mouseX / (float) Math.max(1, this.width) * 2.0f - 1.0f, -1.0f, 1.0f);
        float tny = Mth.clamp(mouseY / (float) Math.max(1, this.height) * 2.0f - 1.0f, -1.0f, 1.0f);
        parallaxX = DecoArt.approach(parallaxX, anim ? tnx : 0.0f, dt, 4.5f);
        parallaxY = DecoArt.approach(parallaxY, anim ? tny : 0.0f, dt, 4.5f);
        int targetCount = catalog.filteredEntries().size();
        displayCount = (displayCount < 0.0f || !anim) ? targetCount : DecoArt.approach(displayCount, targetCount, dt, 13.0f);
        filterAnim = anim ? DecoArt.approach(filterAnim, filterOpen ? 1.0f : 0.0f, dt, 16.0f) : (filterOpen ? 1.0f : 0.0f);

        float targetFc = (selectedEntry != null && !filterDrawerExpanded) ? 1.0f : 0.0f;
        float targetSe = selectedEntry != null ? 1.0f : 0.0f;
        float nextFc = anim ? approachPrecise(filterCollapse, targetFc, dt, 13.5f) : targetFc;
        float nextSe = anim ? approachPrecise(selectionExpand, targetSe, dt, 13.5f) : targetSe;
        if (Math.abs(nextFc - filterCollapse) > 1e-4f || Math.abs(nextSe - selectionExpand) > 1e-4f) {
            int prevStride = Math.max(1, cardH + cardGap);
            filterCollapse = nextFc;
            selectionExpand = nextSe;
            computeLayout();
            syncSearchBoxGeometry();
            int newStride = Math.max(1, cardH + cardGap);
            if (newStride != prevStride) {
                float scale = newStride / (float) prevStride;
                listScroll *= scale;
                listTargetScroll *= scale;
                if (gliderY >= 0.0f) {
                    gliderY *= scale;
                }
            }
            recomputeCategoryScrollBounds();
            recomputeListScrollBounds();
            recomputeDetailScrollBounds();
        }
        if (selectedEntry == null && selectionExpand <= 0.005f && displayedDetailEntry != null) {
            displayedDetailEntry = null;
            detailTabs.clear();
        }
        stepScrolls(dt);

        float easedFc = DecoArt.easeInOutCubic(filterCollapse);
        float easedSe = DecoArt.easeInOutCubic(selectionExpand);

        // ---- 1) 原版底层模糊/全景 + 2) 星穹观测台深空天幕 + 3) 阵营屏幕边缘氛围暗角 ----
        this.renderBackground(g, mouseX, mouseY, delta);
        float focusX = detailX + detailW * 0.42f;
        float focusY = panelY + panelH * 0.40f;
        RoleArchiveBackdrop.render(g, this.width, this.height, timeSec, overlay, parallaxX, parallaxY,
                currentAccent, focusX, focusY, easedSe, scanProgress, lightweight);
        edgeFx.renderUnderlay(g, this.width, this.height, now, timeSec, overlay, lightweight);

        // ---- 4) 渐进式主舞台（未选定时右侧留空；选定后左栏收起留展开钮、中栏压缩左移、右栏最大化） ----
        if (overlay > 0.01f) {
            boolean live = interactive();
            int hmx = live ? mouseX : -10000;
            int hmy = live ? mouseY : -10000;

            float headerIn = anim ? DecoArt.easeOutCubic(DecoArt.window(t, 0L, 320L)) : 1.0f;
            int hdy = Math.round(-(1.0f - headerIn) * 8.0f - closeProgress * 8.0f);
            pushOffset(g, 0, hdy);
            renderHeader(g, hmx, hmy - hdy, timeSec, dt, overlay * headerIn, headerIn, easedSe);
            popOffset(g, 0, hdy);

            // 左缘重展开筛选停靠钮（左栏收起后浮现于屏幕最左侧）
            float col1In = anim ? DecoArt.easeOutCubic(DecoArt.window(t, 35L, 360L)) : 1.0f;
            if (easedFc > 0.02f) {
                float expandAlpha = overlay * col1In * Mth.clamp((easedFc - 0.15f) / 0.85f, 0.0f, 1.0f);
                renderExpandFilterButton(g, hmx, hmy, dt, expandAlpha);
            }

            // 左栏（01 · 所有的分类条件）
            float filterAlpha = overlay * col1In * (1.0f - easedFc * 0.92f);
            if (filterAlpha > 0.01f && filterX + filterW > 0) {
                int c1dx = Math.round(-(1.0f - col1In) * 16.0f - closeProgress * 14.0f);
                pushOffset(g, c1dx, 0);
                renderFilterColumn(g, hmx - c1dx, hmy, delta, dt, filterAlpha);
                popOffset(g, c1dx, 0);
            }

            // 中栏（02 · 角色列表：选定后跟随左移并压缩为仅展示阵营标识+角色名）
            float col2In = anim ? DecoArt.easeOutCubic(DecoArt.window(t, 85L, 380L)) : 1.0f;
            int c2dy = Math.round((1.0f - col2In) * 12.0f + closeProgress * 10.0f);
            pushOffset(g, 0, c2dy);
            renderRosterColumn(g, hmx, hmy - c2dy, now, timeSec, dt, overlay * col2In, easedSe);
            popOffset(g, 0, c2dy);

            // 右栏（03 · 角色具体详情：未选定时右侧完全留空，选定后平滑展开至最大屏占比）
            float detailAlpha = overlay * easedSe;
            if (detailAlpha > 0.01f && (selectedEntry != null || displayedDetailEntry != null)) {
                float col3In = anim ? DecoArt.easeOutCubic(DecoArt.window(t, 135L, 420L)) : 1.0f;
                int c3dx = Math.round((1.0f - col3In) * 14.0f + (1.0f - easedSe) * 18.0f + closeProgress * 16.0f);
                pushOffset(g, c3dx, 0);
                renderDetailColumn(g, hmx - c3dx, hmy, now, timeSec, dt, detailAlpha * col3In);
                popOffset(g, c3dx, 0);

                if (live && selectedEntry != null && easedSe > 0.85f && c3dx == 0
                        && activeTabIndex >= 0 && activeTabIndex < detailTabs.size()) {
                    detailTabs.get(activeTabIndex).renderOverlay(pageCtx(g, mouseX, mouseY, 1.0f, now, true));
                }
            }

            renderFooter(g, overlay * headerIn);
        }

        // ---- 5) 阵营屏幕外框选定特征动效（低SAN血丝 / 卧铺廊灯 / 警长左轮雷达 / 鎏金齿轮 / 小丑提线色散） ----
        edgeFx.renderPerimeterOverlay(g, this.width, this.height, now, timeSec, overlay, lightweight);

        // ---- 6) 标签多选磨砂抽屉 ----
        if (filterAnim > 0.01f && overlay > 0.01f) {
            renderFilterModal(g, mouseX, mouseY, delta, dt, overlay);
        }
    }

    private void stepScrolls(float dt) {
        if (!animated()) {
            catScroll = catTargetScroll;
            listScroll = listTargetScroll;
            detailScroll = detailTargetScroll;
            return;
        }
        catScroll = DecoArt.approach(catScroll, catTargetScroll, dt, 16.0f);
        if (Math.abs(catTargetScroll - catScroll) < 0.25f) catScroll = catTargetScroll;
        listScroll = DecoArt.approach(listScroll, listTargetScroll, dt, 16.0f);
        if (Math.abs(listTargetScroll - listScroll) < 0.25f) listScroll = listTargetScroll;
        detailScroll = DecoArt.approach(detailScroll, detailTargetScroll, dt, 16.0f);
        if (Math.abs(detailTargetScroll - detailScroll) < 0.25f) detailScroll = detailTargetScroll;
    }

    private void pushOffset(GuiGraphics g, int ox, int oy) {
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0f);
        offX += ox;
        offY += oy;
    }

    private void popOffset(GuiGraphics g, int ox, int oy) {
        g.pose().popPose();
        offX -= ox;
        offY -= oy;
    }

    private void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.flush();
        int sx0 = x0 + offX;
        int sy0 = y0 + offY;
        int sx1 = Math.max(sx0, x1 + offX);
        int sy1 = Math.max(sy0, y1 + offY);
        g.enableScissor(sx0, sy0, sx1, sy1);
    }

    private void endScissor(GuiGraphics g) {
        g.flush();
        g.disableScissor();
    }

    private float smooth(float current, float target, float dt, float rate) {
        return animated() ? DecoArt.approach(current, target, dt, rate) : target;
    }

    private static float approachPrecise(float current, float target, float dt, float rate) {
        float k = 1.0f - (float) Math.exp(-rate * Math.max(0.0f, dt));
        float next = current + (target - current) * k;
        return Math.abs(target - next) < 0.0008f ? target : next;
    }

    // ==================== 顶栏：纯净观测台标题（移除两侧导轨线动效，适配阵营边缘动效） ====================

    private void renderHeader(GuiGraphics g, int mx, int my, float timeSec, float dt,
                              float alpha, float headerIn, float detailPresence) {
        if (alpha <= 0.01f) return;
        refreshHeaderButtonWidths();

        float cx = stageX + stageW * 0.5f;
        float midY = headerY + headerH * 0.5f;

        // 选定角色后，标题背后浮现与屏幕边缘动效同频呼吸的阵营柔光冕（无任何横线干扰顶缘动效）
        if (!lightweight && detailPresence > 0.02f) {
            float pulse = 0.82f + 0.18f * Mth.sin(timeSec * 2.2f);
            GuiGeo titleGlow = GuiGeo.glow(g);
            titleGlow.softGlow(cx, midY, compact ? 54.0f : 76.0f, headerH * 0.95f,
                    currentAccent, Math.round(30 * detailPresence * pulse * alpha));
            titleGlow.end();
        }

        String titleText = this.title.getString();
        float scale = compact ? 1.0f : TicketArt.crisp(1.25f);
        float tracking = Mth.lerp(DecoArt.easeOutCubic(headerIn), 3.6f, 1.0f);
        float ty = headerY + (compact ? (headerH - 8) / 2.0f : 2.0f);
        TransitionFx.drawTracked(g, this.font, titleText, cx, ty, scale, tracking,
                DecoArt.a(DecoArt.INK_BRIGHT, alpha), 1.0f, 0.0f);

        if (!compact) {
            Object focusEntry = selectedEntry != null ? selectedEntry : displayedDetailEntry;
            String telemetry = (focusEntry != null && detailPresence > 0.25f)
                    ? ("ASTRAL CREW OBSERVATORY  //  " + RoleArchiveCatalog.factionEnglishCode(focusEntry))
                    : TELEMETRY_TAG;
            float ss = TicketArt.crispAscii(0.5f);
            float sw = DecoArt.trackedWidth(this.font, telemetry, ss);
            int teleCol = DecoArt.mix(DecoArt.CYAN_SOFT, currentAccent, 0.58f * detailPresence);
            DecoArt.tracked(g, this.font, telemetry, cx - sw * 0.5f, headerY + 15.5f, ss,
                    DecoArt.a(teleCol, 0.78f * alpha));
        }

        // 左侧：星芒棱镜徽标 + 匹配条目实时计数器
        float emblemX = stageX + 6.0f;
        GuiGeo leftGeo = GuiGeo.begin(g);
        leftGeo.diamondOutline(emblemX, midY, 4.5f, 4.5f, 0.85f,
                DecoArt.a(DecoArt.mix(DecoArt.CYAN, currentAccent, 0.45f * detailPresence), 0.85f * alpha));
        DecoArt.starMote(leftGeo, emblemX, midY, 2.8f, DecoArt.a(currentAccent, 0.95f * alpha));
        leftGeo.end();

        float ns = compact ? 1.0f : TicketArt.crisp(1.15f);
        String num = String.format(Locale.ROOT, "%03d", Mth.clamp(Math.round(displayCount), 0, 999));
        float numX = stageX + 14.0f;
        float numW = this.font.width(num) * ns;
        float numY = headerY + (headerH - 8.0f * ns) / 2.0f;
        DecoArt.scaled(g, this.font, Component.literal(num), numX, numY, ns,
                DecoArt.a(DecoArt.mix(DecoArt.CYAN, currentAccent, 0.35f * detailPresence), alpha), false);

        float tiny = TicketArt.crispAscii(0.5f);
        String total = "/ " + catalog.totalVisibleInAllCategories();
        float tinyX = numX + numW + 4.0f;
        String activeModeCode = catalog.mode().name();
        DecoArt.tracked(g, this.font, activeModeCode, tinyX, midY - 5.0f, tiny,
                DecoArt.a(catalog.mode().color, 0.9f * alpha));
        DecoArt.tracked(g, this.font, total, tinyX, midY + 1.0f, tiny,
                DecoArt.a(DecoArt.INK_MUTED, 0.95f * alpha));

        boolean hasBack = catalog.hasHistory();
        backAnim = smooth(backAnim, hasBack ? 1.0f : 0.0f, dt, 14.0f);

        // 右侧自适应宽度胶囊按钮（绝不截断 F6 完整动效 / 返回文本）
        boolean live = interactive();
        btnHover[BTN_BACK] = smooth(btnHover[BTN_BACK], live && hasBack && inRect(mx, my, backX, btnY, backW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_PERF] = smooth(btnHover[BTN_PERF], live && inRect(mx, my, perfX, btnY, perfW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_CLOSE] = smooth(btnHover[BTN_CLOSE], live && inRect(mx, my, closeX, btnY, closeW, btnH) ? 1.0f : 0.0f, dt, 18.0f);

        if (backAnim > 0.01f) {
            actionCapsule(g, backX, btnY, backW, btnH,
                    Component.translatable("screen.habitrain_core.role_archive.back", Math.max(1, catalog.historyDepth())),
                    btnHover[BTN_BACK], DecoArt.EMERALD, alpha * backAnim, false);
        }
        actionCapsule(g, perfX, btnY, perfW, btnH, Component.translatable(lightweight
                        ? "screen.habitrain_core.role_archive.mode_light"
                        : "screen.habitrain_core.role_archive.mode_full"),
                btnHover[BTN_PERF], lightweight ? DecoArt.AMBER : DecoArt.CYAN, alpha, false);
        actionCapsule(g, closeX, btnY, closeW, btnH, null, btnHover[BTN_CLOSE], DecoArt.CORAL, alpha, false);

        GuiGeo xGeo = GuiGeo.begin(g);
        float ccx = closeX + closeW * 0.5f;
        float ccy = btnY + btnH * 0.5f;
        int xc = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.CORAL, btnHover[BTN_CLOSE]), alpha);
        float r = 2.8f + btnHover[BTN_CLOSE] * 0.5f;
        xGeo.line(ccx - r, ccy - r, ccx + r, ccy + r, 1.15f, xc);
        xGeo.line(ccx - r, ccy + r, ccx + r, ccy - r, 1.15f, xc);
        xGeo.end();
    }

    /** 磨砂棱镜胶囊按钮：冷灰蓝半透基底 + 冰银高光描边，filled=true 时为强调色高亮主操作钮。 */
    private void actionCapsule(GuiGraphics g, int x, int y, int w, int h, @Nullable Component label,
                               float hover, int accent, float alpha, boolean filled) {
        if (alpha <= 0.01f || w <= 2 || h <= 2) return;
        GuiGeo geo = GuiGeo.begin(g);
        int top = filled
                ? DecoArt.mix(accent, DecoArt.SPECULAR, 0.18f + 0.22f * hover)
                : DecoArt.mix(DecoArt.SLATE_2, accent, 0.10f + 0.24f * hover);
        int bottom = filled
                ? DecoArt.mix(DecoArt.SLATE_2, accent, 0.72f + 0.18f * hover)
                : DecoArt.mix(DecoArt.SLATE_0, accent, 0.04f + 0.12f * hover);
        int border = filled
                ? DecoArt.mix(accent, DecoArt.SPECULAR, 0.45f)
                : DecoArt.mix(DecoArt.EDGE_CRISP, accent, 0.25f + 0.70f * hover);
        DecoArt.glassPill(geo, x, y, w, h, 2.8f,
                DecoArt.a(top, 0.94f * alpha),
                DecoArt.a(bottom, 0.96f * alpha),
                DecoArt.a(border, (0.68f + 0.32f * hover) * alpha),
                0.85f);
        geo.line(x + 3.0f, y + 1.0f, x + w - 3.0f, y + 1.0f, 0.55f,
                DecoArt.a(DecoArt.SPECULAR, (filled ? 0.45f : 0.12f + 0.22f * hover) * alpha));
        geo.end();
        if (label != null) {
            int col = filled ? DecoArt.VOID_0 : DecoArt.mix(DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hover);
            DecoArt.centered(g, this.font, TicketArt.fit(this.font, label, w - 6),
                    x + w * 0.5f, y + (h - 8) / 2.0f, DecoArt.a(col, alpha), false);
        }
    }

    // ==================== 左缘重展开筛选停靠钮 & 左栏（01 · 所有的分类与筛选条件） ====================

    private void renderExpandFilterButton(GuiGraphics g, int mx, int my, float dt, float alpha) {
        if (alpha <= 0.01f || expandW <= 2) return;
        boolean live = interactive() && filterCollapse > 0.35f;
        boolean hov = live && inRect(mx, my, expandX, panelY, expandW, panelH);
        expandBtnHover = smooth(expandBtnHover, hov ? 1.0f : 0.0f, dt, 18.0f);
        float hv = expandBtnHover;
        boolean hasFilters = catalog.hasActiveFilters();
        int accent = hasFilters ? DecoArt.AMBER : DecoArt.mix(DecoArt.CYAN, currentAccent, 0.42f);

        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.glassPanel(geo, expandX, panelY, expandW, panelH, 4.0f, 4.0f,
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, accent, 0.14f + 0.24f * hv), (0.88f + 0.10f * hv) * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.VOID_1, accent, 0.05f + 0.10f * hv), 0.94f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, accent, 0.35f + 0.65f * hv), (0.74f + 0.26f * hv) * alpha),
                0.85f + 0.2f * hv, (0.20f + 0.25f * hv) * alpha);
        DecoArt.prismBar(geo, expandX + 0.9f, panelY + 6.0f, panelY + panelH - 6.0f,
                1.8f, accent, (0.55f + 0.45f * hv) * alpha);

        // 中部向右双箭头 » 指示展开筛选栏
        float cx = expandX + expandW * 0.5f + hv * 1.1f;
        float chevY = panelY + panelH * 0.5f - (compact ? 14.0f : 18.0f);
        int chevCol = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.SPECULAR, 0.35f + 0.65f * hv), alpha);
        geo.line(cx - 2.8f, chevY - 2.8f, cx - 0.2f, chevY, 1.05f, chevCol);
        geo.line(cx - 2.8f, chevY + 2.8f, cx - 0.2f, chevY, 1.05f, chevCol);
        geo.line(cx + 0.4f, chevY - 2.8f, cx + 3.0f, chevY, 1.05f, chevCol);
        geo.line(cx + 0.4f, chevY + 2.8f, cx + 3.0f, chevY, 1.05f, chevCol);

        if (hasFilters) {
            geo.diamond(expandX + expandW * 0.5f, panelY + panelH - 10.0f, 2.4f, 2.4f,
                    DecoArt.a(DecoArt.AMBER, alpha));
        }
        geo.end();

        float idxScale = TicketArt.crispAscii(0.5f);
        float idxW = DecoArt.trackedWidth(this.font, "01", idxScale);
        DecoArt.tracked(g, this.font, "01", expandX + (expandW - idxW) * 0.5f, panelY + 6.0f, idxScale,
                DecoArt.a(accent, 0.92f * alpha));

        String raw = Component.translatable("screen.habitrain_core.role_archive.expand_filters").getString();
        int textCol = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv), alpha);
        float midX = expandX + expandW * 0.5f;
        if (!raw.isEmpty() && raw.codePointCount(0, raw.length()) <= 3) {
            float yCursor = chevY + 8.0f;
            for (int i = 0; i < raw.length(); ) {
                int cp = raw.codePointAt(i);
                String ch = Character.toString(cp);
                DecoArt.centered(g, this.font, Component.literal(ch), midX, yCursor, textCol, false);
                yCursor += 10.0f;
                i += Character.charCount(cp);
            }
        } else {
            float sc = TicketArt.crispAscii(0.5f);
            String shortTag = "FLT";
            float sw = DecoArt.trackedWidth(this.font, shortTag, sc);
            DecoArt.tracked(g, this.font, shortTag, midX - sw * 0.5f, chevY + 9.0f, sc, textCol);
        }
    }

    private void renderFilterColumn(GuiGraphics g, int mx, int my, float delta, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        boolean live = interactive() && filterCollapse < 0.35f;
        float cut = compact ? 5.0f : 7.0f;

        GuiGeo frame = GuiGeo.begin(g);
        DecoArt.glassPanel(frame, filterX, panelY, filterW, panelH, cut, cut,
                DecoArt.a(DecoArt.SLATE_1, 0.90f * alpha),
                DecoArt.a(DecoArt.VOID_1, 0.94f * alpha),
                DecoArt.a(DecoArt.EDGE_CRISP, 0.72f * alpha),
                0.9f, 0.24f * alpha);
        DecoArt.techBrackets(frame, filterX, panelY, filterW, panelH, 6.0f, DecoArt.CYAN_SOFT, 0.50f * alpha);
        DecoArt.laserFade(frame, filterX + pad, filterX + filterW - pad,
                panelY + pad + colHeadH + 0.5f, 0.65f, DecoArt.EDGE_CRISP, 0.65f * alpha, true);
        frame.end();

        // 栏头：01 · 分类与筛选 + 一键重置胶囊 + 收起箭头钮（已选角色时）
        float idxScale = TicketArt.crispAscii(0.55f);
        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f;
        DecoArt.tracked(g, this.font, "01", filterX + pad + 1, headTextY + 1.5f, idxScale,
                DecoArt.a(DecoArt.CYAN, 0.92f * alpha));
        float idxW = DecoArt.trackedWidth(this.font, "01", idxScale);
        boolean canReset = catalog.hasActiveFilters();
        int rightBound = canReset ? resetX - 4 : (collapseBtnW > 0 ? collapseBtnX - 4 : filterX + filterW - pad);
        int headMaxW = Math.max(20, rightBound - Math.round(filterX + pad + idxW + 5));
        Component colTitle = TicketArt.fit(this.font,
                Component.translatable("screen.habitrain_core.role_archive.col_filters"), headMaxW);
        DecoArt.text(g, this.font, colTitle, filterX + pad + idxW + 5.0f, headTextY,
                DecoArt.a(DecoArt.INK_BRIGHT, alpha), false);

        resetHover = smooth(resetHover, live && canReset && inRect(mx, my, resetX, resetY, resetW, resetH) ? 1.0f : 0.0f, dt, 18.0f);
        if (canReset) {
            actionCapsule(g, resetX, resetY, resetW, resetH,
                    Component.translatable("screen.habitrain_core.role_archive.reset"),
                    resetHover, DecoArt.CORAL, alpha, false);
        }
        collapseBtnHover = smooth(collapseBtnHover,
                live && collapseBtnW > 0 && inRect(mx, my, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH) ? 1.0f : 0.0f,
                dt, 18.0f);
        if (collapseBtnW > 0) {
            actionCapsule(g, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH,
                    null, collapseBtnHover, DecoArt.CYAN, alpha, false);
            GuiGeo cGeo = GuiGeo.begin(g);
            float ccx = collapseBtnX + collapseBtnW * 0.5f;
            float ccy = collapseBtnY + collapseBtnH * 0.5f;
            int cc = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.CYAN, collapseBtnHover), alpha);
            cGeo.line(ccx + 1.4f, ccy - 2.4f, ccx - 1.4f, ccy, 1.0f, cc);
            cGeo.line(ccx + 1.4f, ccy + 2.4f, ccx - 1.4f, ccy, 1.0f, cc);
            cGeo.end();
        }

        // 凹陷式棱镜搜索舱（支持中文 / 拼音 / 注册名 ID）
        boolean focused = searchBox != null && searchBox.isFocused();
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchFocusAnim = smooth(searchFocusAnim, focused ? 1.0f : 0.0f, dt, 15.0f);
        int focusTint = emptySearch ? DecoArt.CORAL : DecoArt.CYAN;

        GuiGeo sGeo = GuiGeo.begin(g);
        int sBorder = DecoArt.mix(DecoArt.EDGE_CRISP, focusTint, emptySearch ? 0.9f : 0.25f + 0.75f * searchFocusAnim);
        DecoArt.glassPill(sGeo, searchX, searchY, searchW, searchH, 2.6f,
                DecoArt.a(DecoArt.VOID_0, 0.86f * alpha),
                DecoArt.a(DecoArt.SLATE_0, 0.88f * alpha),
                DecoArt.a(sBorder, (0.72f + 0.28f * searchFocusAnim) * alpha),
                0.85f);
        if (searchFocusAnim > 0.01f || emptySearch) {
            float half = (searchW - 6.0f) * 0.5f * (emptySearch ? 1.0f : searchFocusAnim);
            float midX = searchX + searchW * 0.5f;
            float uy = searchY + searchH - 0.8f;
            sGeo.rect(midX - half, uy - 0.5f, midX + half, uy + 0.5f, DecoArt.a(focusTint, 0.95f * alpha));
        }
        float gx = searchX + 6.5f;
        float gy = searchY + searchH * 0.5f - 0.5f;
        int gcol = DecoArt.a(focused ? DecoArt.CYAN : DecoArt.INK_MUTED, 0.95f * alpha);
        sGeo.ring(gx, gy, 2.1f, 3.0f, gcol);
        sGeo.line(gx + 2.1f, gy + 2.1f, gx + 4.4f, gy + 4.4f, 0.95f, gcol);

        if (!catalog.searchQuery().isEmpty()) {
            boolean hc = live && inRect(mx, my, clearX, clearY, clearSize, clearSize);
            float ccx = clearX + clearSize * 0.5f;
            float ccy = clearY + clearSize * 0.5f;
            int cc = DecoArt.a(hc ? DecoArt.CORAL : DecoArt.INK_MUTED, alpha);
            sGeo.line(ccx - 2.3f, ccy - 2.3f, ccx + 2.3f, ccy + 2.3f, 1.0f, cc);
            sGeo.line(ccx - 2.3f, ccy + 2.3f, ccx + 2.3f, ccy - 2.3f, 1.0f, cc);
        }
        sGeo.end();

        if (searchBox != null && alpha > 0.45f) {
            searchBox.render(g, mx, my, delta);
        }

        // 范围与标签筛选 2x2 矩阵（全部 / 当前角色 / 列车谋杀 / 标签多选）
        renderModeMatrix(g, mx, my, dt, alpha);

        // 阵营与类别副标题
        Component catHeader = Component.translatable("screen.habitrain_core.role_archive.col_categories");
        DecoArt.text(g, this.font, catHeader, filterX + pad + 1, catSubLabelY,
                DecoArt.a(DecoArt.INK_MUTED, 0.92f * alpha), false);
        int chW = this.font.width(catHeader);
        GuiGeo div = GuiGeo.begin(g);
        DecoArt.laserFade(div, filterX + pad + chW + 5.0f, filterX + filterW - pad,
                catSubLabelY + 4.0f, 0.6f, DecoArt.EDGE_CRISP, 0.65f * alpha, true);
        div.end();

        // 九大阵营/类别纵向全称导航轨（配左上角同源阵营标识 + 计数 + 微光占比条）
        renderCategoryRail(g, mx, my, dt, alpha);
    }

    private void renderModeMatrix(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.FilterMode> visible = new ArrayList<>();
        for (RoleArchiveCatalog.FilterMode m : RoleArchiveCatalog.FilterMode.values()) {
            if (m == RoleArchiveCatalog.FilterMode.CURRENT && !RoleArchiveCatalog.canUseCurrentMode(this.minecraft)) {
                continue;
            }
            visible.add(m);
        }
        Arrays.fill(modeRectW, 0);
        Arrays.fill(modeRectH, 0);
        if (visible.isEmpty()) return;

        int gapX = 3;
        int gapY = Math.max(2, modeAreaH - modeRowH * 2);
        int halfW = (modeAreaW - gapX) / 2;

        for (int idx = 0; idx < visible.size(); idx++) {
            RoleArchiveCatalog.FilterMode m = visible.get(idx);
            int ord = m.ordinal();
            int row = idx / 2;
            int col = idx % 2;
            boolean singleInRow = (row == 1 && visible.size() == 3) || visible.size() == 1;
            int rx = singleInRow ? modeAreaX : (col == 0 ? modeAreaX : modeAreaX + halfW + gapX);
            int rw = singleInRow ? modeAreaW : (col == 0 ? halfW : modeAreaW - halfW - gapX);
            int ry = modeAreaY + row * (modeRowH + gapY);
            modeRectX[ord] = rx;
            modeRectY[ord] = ry;
            modeRectW[ord] = rw;
            modeRectH[ord] = modeRowH;
        }

        boolean live = interactive();
        GuiGeo geo = GuiGeo.begin(g);
        for (RoleArchiveCatalog.FilterMode m : visible) {
            int ord = m.ordinal();
            int rx = modeRectX[ord];
            int ry = modeRectY[ord];
            int rw = modeRectW[ord];
            int rh = modeRectH[ord];
            boolean act = catalog.mode() == m;
            boolean hov = live && inRect(mx, my, rx, ry, rw, rh);
            modeHover[ord] = smooth(modeHover[ord], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
            float hv = modeHover[ord];

            int top = act
                    ? DecoArt.mix(DecoArt.SLATE_3, m.color, 0.34f)
                    : DecoArt.mix(DecoArt.SLATE_1, m.color, 0.14f * hv);
            int bottom = act
                    ? DecoArt.mix(DecoArt.SLATE_1, m.color, 0.16f)
                    : DecoArt.mix(DecoArt.VOID_1, DecoArt.SLATE_2, 0.25f * hv);
            int border = act
                    ? m.color
                    : DecoArt.mix(DecoArt.EDGE_SUBTLE, m.color, 0.25f + 0.55f * hv);
            DecoArt.glassPill(geo, rx, ry, rw, rh, 2.4f,
                    DecoArt.a(top, 0.94f * alpha),
                    DecoArt.a(bottom, 0.94f * alpha),
                    DecoArt.a(border, (act ? 0.92f : 0.65f + 0.30f * hv) * alpha),
                    act ? 0.9f : 0.7f);
            float dotX = rx + 5.0f;
            float dotY = ry + rh * 0.5f;
            if (act) {
                geo.diamond(dotX, dotY, 2.0f, 2.0f, DecoArt.a(m.color, alpha));
            } else {
                geo.diamondOutline(dotX, dotY, 1.7f, 1.7f, 0.65f,
                        DecoArt.a(DecoArt.mix(DecoArt.INK_FAINT, m.color, 0.5f + 0.5f * hv), alpha));
            }
        }
        geo.end();

        for (RoleArchiveCatalog.FilterMode m : visible) {
            int ord = m.ordinal();
            int rx = modeRectX[ord];
            int ry = modeRectY[ord];
            int rw = modeRectW[ord];
            int rh = modeRectH[ord];
            boolean act = catalog.mode() == m;
            Component label = Component.translatable(m.labelKey);
            if (m == RoleArchiveCatalog.FilterMode.FILTER && !catalog.filterFlags().isEmpty()) {
                label = Component.literal(label.getString() + " \u00B7 " + catalog.filterFlags().size());
            }
            int col = act ? DecoArt.INK_BRIGHT : DecoArt.mix(DecoArt.INK_MUTED, DecoArt.INK_SOFT, modeHover[ord]);
            Component fitted = TicketArt.fit(this.font, label, Math.max(12, rw - 13));
            DecoArt.centered(g, this.font, fitted, rx + 4.0f + (rw - 4.0f) * 0.5f,
                    ry + (rh - 8) / 2.0f, DecoArt.a(col, alpha), false);
        }
    }

    private void renderCategoryRail(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        int stride = catRowH + catGap;
        int active = catalog.categoryIndex();
        float targetGlider = active * stride;
        if (snapCatGlider || catGliderY < 0.0f || !animated()) {
            catGliderY = targetGlider;
            snapCatGlider = false;
        } else {
            catGliderY = DecoArt.approach(catGliderY, targetGlider, dt, 18.0f);
        }

        boolean live = interactive();
        int maxTotal = Math.max(1, catalog.totalVisibleInAllCategories());
        float countScale = TicketArt.crispAscii(0.6f);

        scissor(g, catListX - 1, catListY, catListX + catListW + 1, catListY + catListH);
        try {
            // 1) 行悬停底色 + 占比微光条 + 弹性选中滑块
            GuiGeo bg = GuiGeo.begin(g);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                boolean act = i == active;
                boolean hov = live && mx >= catListX && mx < catListX + catListW
                        && my >= Math.max(catListY, ry) && my < Math.min(catListY + catListH, ry + catRowH);
                catHover[i] = smooth(catHover[i], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
                float hv = catHover[i];
                RoleArchiveCatalog.Category cat = cats.get(i);

                if (hv > 0.01f && !act) {
                    DecoArt.glassPanel(bg, catListX, ry, catListW, catRowH, 2.5f, 2.5f,
                            DecoArt.a(DecoArt.mix(DecoArt.SLATE_1, cat.accentColor(), 0.14f), 0.72f * hv * alpha),
                            DecoArt.a(DecoArt.SLATE_0, 0.55f * hv * alpha),
                            DecoArt.a(DecoArt.mix(DecoArt.EDGE_SUBTLE, cat.accentColor(), 0.45f), 0.55f * hv * alpha),
                            0.65f, 0.0f);
                }

                // 底部类别条目占比微光轨
                int count = catalog.countForCategory(cat);
                if (count > 0 && i > 0) {
                    float ratio = Mth.clamp(count / (float) maxTotal, 0.04f, 1.0f);
                    float barX0 = catListX + (compact ? 18.0f : 21.0f);
                    float barMaxW = Math.max(10.0f, catListW - (compact ? 24.0f : 28.0f));
                    bg.rect(barX0, ry + catRowH - 1.3f, barX0 + barMaxW * ratio, ry + catRowH - 0.5f,
                            DecoArt.a(cat.accentColor(), (act ? 0.55f : 0.22f + 0.25f * hv) * alpha));
                }
            }

            // 选中滑轨
            RoleArchiveCatalog.Category actCat = cats.get(active);
            float gy = catListY + catGliderY - catScroll;
            DecoArt.glassPanel(bg, catListX, gy, catListW, catRowH, 3.0f, 3.0f,
                    DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, actCat.accentColor(), 0.26f), 0.94f * alpha),
                    DecoArt.a(DecoArt.mix(DecoArt.SLATE_0, actCat.accentColor(), 0.10f), 0.94f * alpha),
                    DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, actCat.accentColor(), 0.72f), 0.88f * alpha),
                    0.85f, 0.22f * alpha);
            DecoArt.prismBar(bg, catListX + 0.8f, gy + 2.8f, gy + catRowH - 2.8f, 2.0f, actCat.accentColor(), alpha);

            // 非阵营分类的矢量棱镜徽标
            float iconCx = catListX + (compact ? 9.0f : 11.0f);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                RoleArchiveCatalog.Category cat = cats.get(i);
                if (RoleArchiveCatalog.categorySprite(cat.id()) != null) continue;
                boolean act = i == active;
                int gCol = act
                        ? cat.accentColor()
                        : DecoArt.mix(DecoArt.INK_MUTED, cat.accentColor(), 0.40f + 0.60f * catHover[i]);
                DecoArt.categoryGlyph(bg, cat.id(), iconCx, ry + catRowH * 0.5f,
                        compact ? 3.4f : 4.0f, DecoArt.a(gCol, alpha));
            }
            bg.end();

            // 2) 五大角色阵营分类直接绘制局内左上角同源阵营像素标识 + 全称文字 + 数量
            float spriteH = compact ? 11.5f : 13.5f;
            int textLeft = catListX + (compact ? 18 : 22);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                RoleArchiveCatalog.Category cat = cats.get(i);
                boolean act = i == active;
                float hv = catHover[i];

                ResourceLocation catSprite = RoleArchiveCatalog.categorySprite(cat.id());
                if (catSprite != null) {
                    DecoArt.factionEmblem(g, catSprite, RoleArchiveCatalog.categoryTexture(cat.id()),
                            iconCx, ry + catRowH * 0.5f, spriteH,
                            alpha * (act ? 1.0f : 0.76f + 0.24f * hv));
                }

                int count = catalog.countForCategory(cat);
                String countStr = String.valueOf(count);
                float countW = DecoArt.trackedWidth(this.font, countStr, countScale);
                float countX = catListX + catListW - 4.5f - countW;
                int availW = Math.max(18, Math.round(countX) - textLeft - 3);

                Component label = TicketArt.fit(this.font, Component.translatable(cat.labelKey()), availW);
                int labelCol = act
                        ? DecoArt.INK_BRIGHT
                        : DecoArt.mix(count == 0 ? DecoArt.INK_FAINT : DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv * 0.85f);
                float ty = ry + (catRowH - 8) / 2.0f;
                DecoArt.text(g, this.font, label, textLeft, ty, DecoArt.a(labelCol, alpha), false);

                int countCol = count == 0
                        ? DecoArt.INK_FAINT
                        : (act ? cat.accentColor() : DecoArt.mix(DecoArt.INK_MUTED, cat.accentColor(), 0.35f + 0.45f * hv));
                DecoArt.tracked(g, this.font, countStr, countX, ty + 1.0f, countScale, DecoArt.a(countCol, alpha));
            }
        } finally {
            endScissor(g);
        }

        int totalH = Math.max(1, n * stride - catGap);
        renderScrollbar(g, catSbX, catListY, catListH, catScroll, maxCatScroll, totalH, mx, my, draggingCatSb, alpha);
    }

    // ==================== 中栏（02 · 角色列表：选定后压缩为仅保留阵营标识 + 角色名） ====================

    private void renderRosterColumn(GuiGraphics g, int mx, int my, long now, float timeSec,
                                    float dt, float alpha, float compressRatio) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();
        float cut = compact ? 5.0f : 7.0f;
        int rPad = compressRatio > 0.5f ? Math.max(4, pad - 1) : pad;

        GuiGeo frame = GuiGeo.begin(g);
        DecoArt.glassPanel(frame, rosterX, panelY, rosterW, panelH, cut, cut,
                DecoArt.a(DecoArt.SLATE_1, 0.90f * alpha),
                DecoArt.a(DecoArt.VOID_1, 0.94f * alpha),
                DecoArt.a(DecoArt.EDGE_CRISP, 0.74f * alpha),
                0.9f, 0.24f * alpha);
        DecoArt.techBrackets(frame, rosterX, panelY, rosterW, panelH, 6.0f, currentAccent, 0.55f * alpha);
        DecoArt.laserFade(frame, rosterX + rPad, rosterX + rosterW - rPad,
                panelY + pad + colHeadH + 0.5f, 0.65f, DecoArt.EDGE_CRISP, 0.65f * alpha, true);

        // 右上角条目计数微胶囊（紧凑模式下自动切换纯数字短标避免挤压栏头）
        int countNum = Math.max(0, Math.round(displayCount));
        Component countLabel = rosterW < 118
                ? Component.literal(String.valueOf(countNum))
                : Component.translatable("screen.habitrain_core.role_archive.count_unit", countNum);
        int badgeW = this.font.width(countLabel) + (rosterW < 118 ? 7 : 10);
        int badgeH = compact ? 11 : 12;
        int badgeX = rosterX + rosterW - rPad - badgeW;
        int badgeY = panelY + pad + (colHeadH - badgeH) / 2;
        DecoArt.glassPill(frame, badgeX, badgeY, badgeW, badgeH, 2.4f,
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, currentAccent, 0.20f), 0.92f * alpha),
                DecoArt.a(DecoArt.SLATE_0, 0.92f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, currentAccent, 0.50f), 0.78f * alpha),
                0.75f);
        frame.end();

        // 栏头：02 · 角色列表（或当前激活分类名）
        float idxScale = TicketArt.crispAscii(0.55f);
        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f;
        boolean showColIdx = rosterW >= 104;
        float titleStartX = rosterX + rPad + 1;
        if (showColIdx) {
            DecoArt.tracked(g, this.font, "02", titleStartX, headTextY + 1.5f, idxScale,
                    DecoArt.a(currentAccent, 0.95f * alpha));
            titleStartX += DecoArt.trackedWidth(this.font, "02", idxScale) + 4.5f;
        }
        Component rosterHeading = catalog.categoryIndex() == 0
                ? Component.translatable("screen.habitrain_core.role_archive.col_roster")
                : Component.translatable(catalog.currentCategory().labelKey());
        int headMaxW = Math.max(18, badgeX - 3 - Math.round(titleStartX));
        DecoArt.text(g, this.font, TicketArt.fit(this.font, rosterHeading, headMaxW),
                titleStartX, headTextY, DecoArt.a(DecoArt.INK_BRIGHT, alpha), false);
        DecoArt.centered(g, this.font, countLabel, badgeX + badgeW * 0.5f, badgeY + (badgeH - 8) / 2.0f,
                DecoArt.a(DecoArt.CYAN_SOFT, alpha), false);

        // 角色卡片滚动流
        List<Object> entries = catalog.filteredEntries();
        int stride = cardH + cardGap;
        int selIdx = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
        if (selIdx >= 0) {
            float target = selIdx * stride;
            if (snapGlider || gliderY < 0.0f || !animated()) {
                gliderY = target;
                snapGlider = false;
            } else {
                gliderY = DecoArt.approach(gliderY, target, dt, 18.0f);
            }
        } else {
            gliderY = -1.0f;
        }

        int first = Math.max(0, (int) (listScroll / stride) - 1);
        int last = Math.min(entries.size() - 1, (int) ((listScroll + listH) / stride) + 1);
        long sinceChange = now - listChangedAtMs;

        float podRx = Mth.lerp(compressRatio, compact ? 8.5f : 10.5f, compact ? 6.5f : 7.8f);
        float podRy = Mth.lerp(compressRatio, compact ? 10.0f : 12.2f, compact ? 7.4f : 8.9f);
        float spriteH = Mth.lerp(compressRatio, compact ? 13.5f : 17.0f, compact ? 10.8f : 13.5f);
        float podPadLeft = Mth.lerp(compressRatio, 5.0f, 3.2f);
        float subAlpha = DecoArt.clamp01(1.0f - compressRatio * 1.45f);

        scissor(g, listX - 2, listY, listX + listW + 2, listY + listH);
        try {
            // 第 1 遍：卡片磨砂底板 + 禁用警示斜纹
            GuiGeo bg = GuiGeo.begin(g);
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                boolean selected = i == selIdx;
                boolean hov = live && mx >= listX && mx < listX + listW
                        && my >= Math.max(listY, y) && my < Math.min(listY + listH, y + cardH);
                float hv = cardHover.getOrDefault(entry, 0.0f);
                hv = smooth(hv, hov && !selected ? 1.0f : 0.0f, dt, 18.0f);
                cardHover.put(entry, hv);
                float in = cardIntro(sinceChange, i - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -10.0f + hv * 1.4f;
                int acc = RoleArchiveCatalog.accentColor(entry);

                if (!selected) {
                    DecoArt.glassPanel(bg, x, y, listW, cardH, 3.0f, 3.0f,
                            DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, acc, 0.06f + 0.14f * hv), (0.58f + 0.28f * hv) * al),
                            DecoArt.a(DecoArt.mix(DecoArt.SLATE_0, acc, 0.04f * hv), (0.68f + 0.22f * hv) * al),
                            DecoArt.a(DecoArt.mix(DecoArt.EDGE_SUBTLE, acc, 0.20f + 0.50f * hv), (0.55f + 0.35f * hv) * al),
                            0.7f, 0.10f * hv * al);
                }
                if (RoleArchiveCatalog.isDisabled(entry)) {
                    for (float hx = x - cardH; hx < x + listW; hx += 7.0f) {
                        float x0 = Math.max(x + 2.0f, hx);
                        float x1 = Math.min(x + listW - 2.0f, hx + cardH);
                        if (x1 - x0 < 1.0f) continue;
                        bg.line(x0, y + cardH - 1.0f - (x0 - hx), x1, y + cardH - 1.0f - (x1 - hx),
                                0.6f, DecoArt.a(DecoArt.CORAL, 0.13f * al));
                    }
                }
            }
            bg.end();

            // 第 2 遍：磁吸选中棱镜舱（弹性跟随滑轨 + 阵营光柱）
            if (selIdx >= 0) {
                float gy = listY + gliderY - listScroll;
                float pulse = lightweight ? 1.0f : 0.90f + 0.10f * Mth.sin(timeSec * 3.2f);
                float in = cardIntro(sinceChange, selIdx - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -10.0f;
                int acc = currentAccent;

                GuiGeo gl = GuiGeo.begin(g);
                DecoArt.glassPanel(gl, x, gy, listW, cardH, 3.2f, 3.2f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_3, acc, 0.30f), 0.95f * pulse * al),
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_1, acc, 0.12f), 0.95f * al),
                        DecoArt.a(DecoArt.mix(acc, DecoArt.SPECULAR, 0.28f), 0.94f * al),
                        0.95f, 0.34f * al);
                DecoArt.prismBar(gl, x + 0.9f, gy + 3.0f, gy + cardH - 3.0f, 2.0f, acc, al);
                if (subAlpha > 0.05f) {
                    float ax = x + listW - 6.0f;
                    float ay = gy + cardH * 0.5f;
                    int chevCol = DecoArt.a(DecoArt.mix(acc, DecoArt.SPECULAR, 0.45f), 0.95f * subAlpha * al);
                    gl.line(ax - 2.2f, ay - 2.6f, ax + 0.6f, ay, 1.0f, chevCol);
                    gl.line(ax - 2.2f, ay + 2.6f, ax + 0.6f, ay, 1.0f, chevCol);
                }
                gl.end();
            }

            // 第 3 遍：六角棱镜头像底座 +（仅展开态绘制阵营色点与禁用文字胶囊）
            GuiGeo pods = GuiGeo.begin(g);
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                float in = cardIntro(sinceChange, i - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -10.0f + hv * 1.4f;
                boolean sel = i == selIdx;
                boolean disabled = RoleArchiveCatalog.isDisabled(entry);
                int accent = disabled && compressRatio > 0.5f
                        ? DecoArt.mix(RoleArchiveCatalog.accentColor(entry), DecoArt.CORAL, 0.45f)
                        : RoleArchiveCatalog.accentColor(entry);
                float podCx = x + podPadLeft + podRx;
                float podCy = y + cardH * 0.5f;
                DecoArt.hexPod(pods, podCx, podCy, podRx, podRy, accent, sel ? 1.0f : hv, al);

                if (subAlpha > 0.02f) {
                    int textX = Math.round(x + podPadLeft + podRx * 2.0f + 4.0f);
                    pods.diamond(textX + 2.2f, podCy + 5.0f, 1.8f, 1.8f,
                            DecoArt.a(accent, (sel ? 1.0f : 0.72f + 0.28f * hv) * subAlpha * al));

                    if (disabled) {
                        Component disTag = Component.translatable("screen.roleintroduce.disabled");
                        int disW = this.font.width(disTag) + 8;
                        int rightPad = sel ? 11 : 4;
                        int tx = Math.round(x + listW) - rightPad - disW;
                        int ty = Math.round(podCy - 5.5f);
                        DecoArt.glassPill(pods, tx, ty, disW, 11, 2.0f,
                                DecoArt.a(DecoArt.CORAL_DEEP, 0.94f * subAlpha * al),
                                DecoArt.a(DecoArt.VOID_0, 0.94f * subAlpha * al),
                                DecoArt.a(DecoArt.CORAL, 0.80f * subAlpha * al),
                                0.7f);
                    }
                }
            }
            pods.end();

            // 第 4 遍：阵营像素标识（14:17 原生比例） + 角色名（压缩态只保留此二者并垂直居中！）
            float idxScaleCard = TicketArt.crispAscii(0.5f);
            boolean showIndex = listW >= 116 && subAlpha > 0.02f;
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                float in = cardIntro(sinceChange, i - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -10.0f + hv * 1.4f;
                boolean sel = i == selIdx;
                int accent = RoleArchiveCatalog.accentColor(entry);
                float podCx = x + podPadLeft + podRx;
                float podCy = y + cardH * 0.5f;

                DecoArt.entryAvatar(g, entry, podCx, podCy, spriteH, 1.0f, al);

                boolean disabled = RoleArchiveCatalog.isDisabled(entry);
                int textX = Math.round(x + podPadLeft + podRx * 2.0f + Mth.lerp(compressRatio, 4.0f, 3.0f));
                int rightPad = subAlpha > 0.02f ? (sel ? 11 : 4) : 3;
                Component disTag = Component.translatable("screen.roleintroduce.disabled");
                int disW = (disabled && subAlpha > 0.02f) ? Math.round((this.font.width(disTag) + 8) * subAlpha) : 0;
                String idxText = String.format(Locale.ROOT, "#%02d", i + 1);
                float idxWCard = (showIndex && !disabled)
                        ? (DecoArt.trackedWidth(this.font, idxText, idxScaleCard) + 4) * subAlpha
                        : 0.0f;
                int maxW = Math.max(16, Math.round(x + listW) - textX - rightPad - disW - Math.round(idxWCard));

                Component name = RoleUtils.getRoleOrModifierOrItemName(entry);
                int nameCol = sel ? DecoArt.INK_BRIGHT : DecoArt.mix(DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv);
                float nameY = Mth.lerp(compressRatio, podCy - 9.0f, podCy - 4.0f);
                DecoArt.text(g, this.font, TicketArt.fit(this.font, name, maxW),
                        textX, nameY, DecoArt.a(nameCol, al), false);

                if (subAlpha > 0.02f) {
                    Component sub = RoleArchiveCatalog.factionLabel(entry);
                    String subText = sub.getString().isEmpty()
                            ? RoleUtils.getRoleOrModifierOrItemTypeName(entry).getString()
                            : sub.getString();
                    int subCol = DecoArt.mix(DecoArt.INK_MUTED, accent, sel ? 0.55f : 0.28f + 0.20f * hv);
                    DecoArt.text(g, this.font, TicketArt.fit(this.font, Component.literal(subText), Math.max(12, maxW - 7)),
                            textX + 6.5f, podCy + 1.0f, DecoArt.a(subCol, al * subAlpha), false);

                    if (disabled) {
                        int fullDisW = this.font.width(disTag) + 8;
                        int tx = Math.round(x + listW) - (sel ? 11 : 4) - fullDisW;
                        int ty = Math.round(podCy - 5.5f);
                        DecoArt.centered(g, this.font, disTag, tx + fullDisW * 0.5f, ty + 1.5f,
                                DecoArt.a(0xFFFFB8C6, al * subAlpha), false);
                    } else if (showIndex) {
                        float rawIdxW = DecoArt.trackedWidth(this.font, idxText, idxScaleCard) + 4;
                        DecoArt.tracked(g, this.font, idxText, x + listW - (sel ? 11 : 4) - rawIdxW + 2.0f, podCy - 2.0f,
                                idxScaleCard, DecoArt.a(sel ? DecoArt.CYAN_SOFT : DecoArt.INK_FAINT, al * subAlpha));
                    }
                }
            }

            // 滚动视口上下柔化渐隐遮罩
            GuiGeo fade = GuiGeo.begin(g);
            if (listScroll > 1.0f) {
                fade.rectV(listX - 2, listY, listX + listW + 2, listY + 9,
                        DecoArt.a(DecoArt.SLATE_1, 0.90f * alpha), DecoArt.a(DecoArt.SLATE_1, 0.0f));
            }
            if (listScroll < maxListScroll - 1.0f) {
                fade.rectV(listX - 2, listY + listH - 9, listX + listW + 2, listY + listH,
                        DecoArt.a(DecoArt.VOID_1, 0.0f), DecoArt.a(DecoArt.VOID_1, 0.90f * alpha));
            }
            fade.end();
        } finally {
            endScissor(g);
        }

        // 空检索结果引导 + 一键重置按钮
        if (entries.isEmpty()) {
            int cx = listX + listW / 2;
            int cy = listY + listH / 2 - 22;
            GuiGeo emptyGeo = GuiGeo.begin(g);
            emptyGeo.ring(cx, cy, 7.0f, 8.2f, DecoArt.a(DecoArt.CORAL, 0.80f * alpha));
            DecoArt.starMote(emptyGeo, cx, cy, 3.8f, DecoArt.a(DecoArt.CYAN_SOFT, 0.75f * alpha));
            emptyGeo.end();
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty"),
                    cx, cy + 12, DecoArt.a(DecoArt.CORAL, alpha), false);
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty.2"),
                    cx, cy + 23, DecoArt.a(DecoArt.INK_MUTED, alpha), false);

            boolean canReset = catalog.hasActiveFilters();
            emptyResetHover = smooth(emptyResetHover,
                    live && canReset && inRect(mx, my, emptyResetX, emptyResetY, emptyResetW, emptyResetH) ? 1.0f : 0.0f,
                    dt, 18.0f);
            if (canReset) {
                actionCapsule(g, emptyResetX, emptyResetY, emptyResetW, emptyResetH,
                        Component.translatable("screen.habitrain_core.role_archive.reset"),
                        emptyResetHover, DecoArt.CYAN, alpha, false);
            }
        }

        int totalH = Math.max(1, entries.size() * stride - cardGap);
        renderScrollbar(g, listSbX, listY, listH, listScroll, maxListScroll, totalH, mx, my, draggingListSb, alpha);
    }

    private float cardIntro(long sinceChange, int visibleIndex) {
        if (!animated()) return 1.0f;
        int k = Mth.clamp(visibleIndex, 0, 14);
        return DecoArt.easeOutCubic(DecoArt.window(sinceChange, k * 24L, 260L));
    }

    // ==================== 右栏（03 · 角色具体详情） ====================

    private void renderDetailColumn(GuiGraphics g, int mx, int my, long now, float timeSec, float dt, float alpha) {
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        if (alpha <= 0.01f || detailTarget == null) return;
        float cut = compact ? 6.0f : 8.0f;

        GuiGeo frame = GuiGeo.begin(g);
        DecoArt.glassPanel(frame, detailX, panelY, detailW, panelH, cut, cut,
                DecoArt.a(DecoArt.SLATE_1, 0.91f * alpha),
                DecoArt.a(DecoArt.VOID_1, 0.95f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, currentAccent, 0.32f), 0.78f * alpha),
                0.95f, 0.28f * alpha);
        DecoArt.techBrackets(frame, detailX, panelY, detailW, panelH, 7.0f, currentAccent, 0.62f * alpha);
        frame.end();

        renderHero(g, detailTarget, mx, my, now, timeSec, dt, alpha);
        renderTabStrip(g, mx, my, now, dt, alpha);
        renderWell(g, mx, my, now, alpha);
    }

    private void renderHero(GuiGraphics g, Object target, int mx, int my, long now, float timeSec, float dt, float alpha) {
        shopChipW = 0;
        shopChipH = 0;
        boolean anim = animated();
        boolean pending = anim && now < selectedAtMs;
        float sw = pending ? 0.0f : (anim ? DecoArt.window(now - selectedAtMs, 0L, HERO_SWITCH_MS) : 1.0f);
        int accent = currentAccent;
        boolean disabled = RoleArchiveCatalog.isDisabled(target);
        float medR = heroH * 0.36f;
        float mcx = heroX + (compact ? 8.0f : 13.0f) + medR;
        float mcy = heroY + heroH * 0.5f;
        float pop = pending ? 0.0f : (anim ? DecoArt.easeOutBack(DecoArt.window(now - selectedAtMs, 0L, 400L)) : 1.0f);
        float popScale = 0.76f + 0.24f * pop;

        GuiGeo bg = GuiGeo.begin(g);
        DecoArt.glassPanel(bg, heroX, heroY, heroW, heroH, 4.0f, 4.0f,
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, accent, 0.18f), 0.94f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.VOID_0, accent, 0.05f), 0.96f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, accent, 0.42f), 0.80f * alpha),
                0.85f, 0.30f * alpha);
        bg.end();

        // 档案头内部棱镜星云柔光与切换折射光束
        scissor(g, heroX + 1, heroY + 1, heroX + heroW - 1, heroY + heroH - 1);
        try {
            GuiGeo glow = GuiGeo.glow(g);
            glow.softGlow(mcx, mcy, medR * 3.4f, medR * 2.5f, accent, Math.round(62 * alpha));
            glow.softGlow(heroX + heroW * 0.78f, heroY + heroH * 0.22f, heroW * 0.35f, heroH * 0.7f,
                    DecoArt.CYAN, Math.round(20 * alpha));
            if (anim && sw > 0.0f && sw < 1.0f && !lightweight) {
                float p = DecoArt.easeInOutCubic(sw);
                float bx = heroX - 36.0f + (heroW + 72.0f) * p;
                int c = DecoArt.a(DecoArt.SPECULAR, 0.20f * DecoArt.bump(sw) * alpha);
                int z = DecoArt.a(DecoArt.SPECULAR, 0.0f);
                glow.quad(bx - 16, heroY + heroH, z, bx - 4, heroY, z, bx + 6, heroY, c, bx - 6, heroY + heroH, c);
                glow.quad(bx - 6, heroY + heroH, c, bx + 6, heroY, c, bx + 18, heroY, z, bx + 6, heroY + heroH, z);
            }
            glow.end();
        } finally {
            endScissor(g);
        }

        // 双层反向旋转星盘头像框 + 局内左上角同源高清阵营像素标识（1x=14x17 / 2x=28x34 整数倍像素对齐）
        GuiGeo astro = GuiGeo.begin(g);
        float bezelRot = lightweight ? 0.2f : timeSec * 0.42f + (1.0f - DecoArt.easeOutCubic(sw)) * 1.6f;
        DecoArt.astrolabeFrame(astro, mcx, mcy, medR * popScale, bezelRot, accent, disabled, alpha);
        astro.end();

        float heroSpriteH = compact ? 17.0f : 34.0f;
        DecoArt.entryAvatar(g, target, mcx, mcy, heroSpriteH, popScale, alpha * DecoArt.clamp01(pop));

        // 右侧档案信息区：遥测序列号 + 大字号角色名 + 内联磨砂状态/商店快捷胶囊
        float tx = mcx + medR + (compact ? 10.0f : 16.0f);
        float rightEdge = heroX + heroW - 8.0f;
        float avail = Math.max(36.0f, rightEdge - tx);
        float wipe = pending ? 0.0f : (anim ? DecoArt.easeOutCubic(DecoArt.window(now - selectedAtMs, 40L, 320L)) : 1.0f);
        float slide = (1.0f - wipe) * 7.0f;
        float textAlpha = alpha * wipe;

        String id = RoleArchiveCatalog.safeIdentifierString(target);
        String code = "03 // " + RoleArchiveCatalog.factionEnglishCode(target)
                + " \u00B7 " + RoleArchiveCatalog.serialCode(id);
        float codeScale = TicketArt.crispAscii(0.55f);
        float codeY = heroY + (compact ? 3.5f : 6.5f);
        DecoArt.tracked(g, this.font, code, tx + slide, codeY, codeScale,
                DecoArt.a(disabled ? DecoArt.CORAL : DecoArt.mix(accent, DecoArt.CYAN_SOFT, 0.35f), textAlpha));

        if (!compact) {
            float idScale = TicketArt.crispAscii(0.55f);
            float codeW = DecoArt.trackedWidth(this.font, code, codeScale);
            float idW = DecoArt.trackedWidth(this.font, id, idScale);
            if (tx + codeW + 12.0f + idW <= rightEdge) {
                DecoArt.tracked(g, this.font, id, rightEdge - idW, codeY, idScale,
                        DecoArt.a(DecoArt.INK_MUTED, 0.88f * textAlpha));
            }
        }

        Component name = RoleUtils.getRoleOrModifierOrItemName(target);
        float nameScale = 1.0f;
        if (!compact) {
            float big = TicketArt.crisp(1.85f);
            float mid = TicketArt.crisp(1.45f);
            if (this.font.width(name) * big <= avail) nameScale = big;
            else if (this.font.width(name) * mid <= avail) nameScale = mid;
        }
        float nameY = compact ? heroY + 12.0f : heroY + 16.5f + (1.85f - Math.min(1.85f, nameScale)) * 3.5f;
        Component fittedName = nameScale > 1.0f ? name : TicketArt.fit(this.font, name, avail);
        DecoArt.scaled(g, this.font, fittedName, tx + slide * 0.5f, nameY, nameScale,
                DecoArt.a(DecoArt.INK_BRIGHT, textAlpha), true);

        // 底部内联元数据胶囊列（阵营 / 启用状态 / 随机池 / 专属商店一键跳转）
        int pillH = compact ? 11 : 13;
        int pillY = Math.round(heroY + heroH - pillH - (compact ? 3.5f : 6.0f));
        int cursorX = Math.round(tx + slide * 0.35f);
        int maxPillRight = Math.round(rightEdge);

        Component factionComp = RoleArchiveCatalog.factionLabel(target);
        String factionPlain = factionComp.getString().isEmpty()
                ? RoleUtils.getRoleOrModifierOrItemTypeName(target).getString()
                : factionComp.getString();
        cursorX = drawMetaPill(g, cursorX, pillY, pillH, maxPillRight,
                Component.literal(factionPlain), accent, textAlpha, 0.0f, true);

        Component statusLabel = Component.translatable(disabled
                ? "screen.habitrain_core.role_archive.stub_disabled"
                : "screen.habitrain_core.role_archive.stub_enabled");
        cursorX = drawMetaPill(g, cursorX, pillY, pillH, maxPillRight,
                statusLabel, disabled ? DecoArt.CORAL : DecoArt.EMERALD, textAlpha, 0.0f, false);

        if (target instanceof SRERole role) {
            boolean rnd = role.canBeRandomedDefination();
            Component rndLabel = Component.translatable(rnd
                    ? "screen.habitrain_core.role_archive.stub_random_yes"
                    : "screen.habitrain_core.role_archive.stub_random_no");
            cursorX = drawMetaPill(g, cursorX, pillY, pillH, maxPillRight,
                    rndLabel, rnd ? DecoArt.CYAN_SOFT : DecoArt.AMBER, textAlpha, 0.0f, false);

            int shopCount = LimitedInventoryScreen.getRoleShopEntries(role).size();
            if (shopCount > 0) {
                Component shopLabel = Component.translatable("screen.habitrain_core.role_archive.stub_shop", shopCount);
                int swPill = this.font.width(shopLabel) + 12;
                if (cursorX + swPill <= maxPillRight) {
                    boolean canJump = interactive() && shopTabIndex >= 0 && activeTabIndex != shopTabIndex;
                    boolean hovShop = canJump && inRect(mx, my, cursorX, pillY, swPill, pillH);
                    shopChipHover = smooth(shopChipHover, hovShop ? 1.0f : 0.0f, dt, 18.0f);
                    if (shopTabIndex >= 0) {
                        shopChipX = cursorX;
                        shopChipY = pillY;
                        shopChipW = swPill;
                        shopChipH = pillH;
                    }
                    drawMetaPill(g, cursorX, pillY, pillH, maxPillRight,
                            shopLabel, DecoArt.AMBER, textAlpha, shopChipHover, true);
                } else {
                    shopChipHover = 0.0f;
                }
            } else {
                shopChipHover = 0.0f;
            }
        } else {
            shopChipHover = 0.0f;
            Component pagesLabel = Component.translatable("screen.habitrain_core.role_archive.stub_tabs", detailTabs.size());
            drawMetaPill(g, cursorX, pillY, pillH, maxPillRight,
                    pagesLabel, DecoArt.VIOLET, textAlpha, 0.0f, false);
        }
    }

    private int drawMetaPill(GuiGraphics g, int x, int y, int h, int maxRight,
                             Component label, int color, float alpha, float hover, boolean withDot) {
        int padText = withDot ? 14 : 10;
        int w = this.font.width(label) + padText;
        if (x + w > maxRight || alpha <= 0.01f) return x;
        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.glassPill(geo, x, y, w, h, 2.2f,
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, color, 0.18f + 0.20f * hover), 0.90f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.VOID_0, color, 0.08f + 0.10f * hover), 0.92f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, color, 0.55f + 0.45f * hover), (0.78f + 0.22f * hover) * alpha),
                0.75f);
        if (withDot) {
            geo.diamond(x + 5.0f, y + h * 0.5f, 1.8f, 1.8f, DecoArt.a(color, alpha));
        }
        geo.end();
        float textX = withDot ? x + 9.0f : x + (w - this.font.width(label)) * 0.5f;
        int textCol = DecoArt.mix(DecoArt.mix(color, DecoArt.INK_BRIGHT, 0.62f), DecoArt.INK_BRIGHT, hover);
        DecoArt.text(g, this.font, label, textX, y + (h - 8) / 2.0f, DecoArt.a(textCol, alpha), false);
        return x + w + (compact ? 3 : 4);
    }

    private void renderTabStrip(GuiGraphics g, int mx, int my, long now, float dt, float alpha) {
        int count = Math.min(detailTabs.size(), tabRectX.length);
        Arrays.fill(tabRectW, 0);
        if (count == 0) return;

        // 凹陷式胶囊页签坞（按字宽智能留白，确保「详细介绍」「初始物品」等四字页签完整显示）
        int innerX = tabX + 2;
        int innerW = Math.max(20, tabW - 4);
        int[] textWidths = new int[count];
        for (int i = 0; i < count; i++) {
            textWidths[i] = this.font.width(detailTabs.get(i).title());
        }
        int[] widths = solveTabWidths(textWidths, innerW, compact ? 12 : 16);
        int x = innerX;
        for (int i = 0; i < count; i++) {
            tabRectX[i] = x;
            tabRectW[i] = widths[i];
            x += widths[i];
        }

        int act = Mth.clamp(activeTabIndex, 0, count - 1);
        if (tabUnderX < 0.0f || !animated()) {
            tabUnderX = tabRectX[act];
            tabUnderW = tabRectW[act];
        } else {
            tabUnderX = DecoArt.approach(tabUnderX, tabRectX[act], dt, 18.0f);
            tabUnderW = DecoArt.approach(tabUnderW, tabRectW[act], dt, 18.0f);
        }

        long sinceSel = now - selectedAtMs;
        boolean live = interactive();
        int accent = detailTabs.get(act).accentColor();

        GuiGeo dock = GuiGeo.begin(g);
        DecoArt.glassPill(dock, tabX, tabY, tabW, tabH, 3.0f,
                DecoArt.a(DecoArt.VOID_0, 0.82f * alpha),
                DecoArt.a(DecoArt.SLATE_0, 0.85f * alpha),
                DecoArt.a(DecoArt.EDGE_SUBTLE, 0.80f * alpha),
                0.75f);

        // 激活页签的滑动棱镜胶囊
        float pillY = tabY + 1.5f;
        float pillH = Math.max(8.0f, tabH - 3.0f);
        DecoArt.glassPill(dock, tabUnderX, pillY, Math.max(6.0f, tabUnderW), pillH, 2.4f,
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_3, accent, 0.32f), 0.96f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.SLATE_1, accent, 0.14f), 0.96f * alpha),
                DecoArt.a(DecoArt.mix(accent, DecoArt.SPECULAR, 0.30f), 0.90f * alpha),
                0.85f);
        dock.rect(tabUnderX + 5.0f, pillY + pillH - 1.1f,
                Math.max(tabUnderX + 6.0f, tabUnderX + tabUnderW - 5.0f), pillY + pillH - 0.3f,
                DecoArt.a(accent, alpha));
        dock.end();

        for (int i = 0; i < count; i++) {
            boolean active = i == act;
            boolean hov = live && inRect(mx, my, tabRectX[i], tabY, tabRectW[i], tabH);
            tabHover[i] = smooth(tabHover[i], hov && !active ? 1.0f : 0.0f, dt, 18.0f);
            float in = animated() ? DecoArt.easeOutCubic(DecoArt.window(sinceSel, 50L + i * 32L, 240L)) : 1.0f;
            int col = active ? DecoArt.INK_BRIGHT : DecoArt.mix(DecoArt.INK_MUTED, DecoArt.INK_SOFT, tabHover[i]);
            Component label = TicketArt.fit(this.font, detailTabs.get(i).title(), Math.max(10, tabRectW[i] - 4));
            DecoArt.centered(g, this.font, label, tabRectX[i] + tabRectW[i] * 0.5f,
                    tabY + (tabH - 8) / 2.0f + (1.0f - in) * 3.0f, DecoArt.a(col, alpha * in), false);
        }
    }

    private void renderWell(GuiGraphics g, int mx, int my, long now, float alpha) {
        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.glassPanel(geo, wellX, wellY, wellW, wellH, 4.0f, 4.0f,
                DecoArt.a(DecoArt.SLATE_0, 0.92f * alpha),
                DecoArt.a(DecoArt.VOID_0, 0.96f * alpha),
                DecoArt.a(DecoArt.EDGE_SUBTLE, 0.85f * alpha),
                0.8f, 0.14f * alpha);
        geo.end();
        if (activeTabIndex < 0 || activeTabIndex >= detailTabs.size()) return;
        RoleArchiveTabs.Tab tab = detailTabs.get(activeTabIndex);
        recomputeDetailScrollBounds();

        scissor(g, contentX - 1, contentY, contentX + contentW + 2, contentY + contentH);
        try {
            tab.render(pageCtx(g, mx, my, alpha, now, interactive()));
            GuiGeo fade = GuiGeo.begin(g);
            if (detailScroll > 1.0f) {
                fade.rectV(contentX - 1, contentY, contentX + contentW + 2, contentY + 10,
                        DecoArt.a(DecoArt.SLATE_0, 0.94f * alpha), DecoArt.a(DecoArt.SLATE_0, 0.0f));
            }
            if (detailScroll < maxDetailScroll - 1.0f) {
                fade.rectV(contentX - 1, contentY + contentH - 11, contentX + contentW + 2, contentY + contentH,
                        DecoArt.a(DecoArt.VOID_0, 0.0f), DecoArt.a(DecoArt.VOID_0, 0.95f * alpha));
            }
            fade.end();
        } finally {
            endScissor(g);
        }
        renderScrollbar(g, detailSbX, contentY, contentH, detailScroll, maxDetailScroll,
                Math.max(1, tab.contentHeight()), mx, my, draggingDetailSb, alpha);
    }

    private RoleArchiveTabs.Ctx pageCtx(GuiGraphics g, int mx, int my, float alpha, long now, boolean live) {
        float revealMs = animated() ? (now - tabSwitchedAtMs) : 100000.0f;
        RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(contentX, contentY, contentW, contentH, detailScroll);
        return new RoleArchiveTabs.Ctx(g, this.font, this.minecraft, vp, mx, my, alpha, revealMs, !animated(), live);
    }

    /** 冷铂细轨 + 冰青棱镜滑块的统一滚动条（左/中/右三栏及筛选抽屉共用）。 */
    private void renderScrollbar(GuiGraphics g, int x, int y, int h, float scroll, float maxScroll,
                                 int totalH, int mx, int my, boolean dragging, float alpha) {
        if (maxScroll <= 0.5f || alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);
        float cx = x + SCROLL_W * 0.5f;
        geo.rect(cx - 0.5f, y, cx + 0.5f, y + h, DecoArt.a(DecoArt.EDGE_SUBTLE, 0.65f * alpha));
        float ratio = Math.min(1.0f, h / (float) Math.max(1, totalH));
        float thumbH = Math.max(SCROLL_MIN_THUMB, h * ratio);
        float thumbY = y + (h - thumbH) * Mth.clamp(scroll / maxScroll, 0.0f, 1.0f);
        boolean hl = dragging || (interactive() && mx >= x - 2 && mx <= x + SCROLL_W + 2 && my >= thumbY && my <= thumbY + thumbH);
        int top = DecoArt.a(hl ? DecoArt.SPECULAR : DecoArt.CYAN, 0.95f * alpha);
        int bottom = DecoArt.a(hl ? DecoArt.CYAN : DecoArt.EDGE_BRIGHT, 0.92f * alpha);
        float hw = SCROLL_W * 0.42f;
        geo.rectV(cx - hw, thumbY + hw, cx + hw, thumbY + thumbH - hw, top, bottom);
        geo.diamond(cx, thumbY + hw, hw, hw, top);
        geo.diamond(cx, thumbY + thumbH - hw, hw, hw, bottom);
        geo.end();
    }

    private void renderFooter(GuiGraphics g, float alpha) {
        if (alpha <= 0.01f) return;
        Component hint = Component.translatable("screen.habitrain_core.role_archive.footer_hint");
        Component fitted = TicketArt.fit(this.font, hint, stageW - 36);
        int w = this.font.width(fitted);
        float cx = this.width * 0.5f;
        float y = this.height - footerH + (footerH - 8) / 2.0f;
        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.starMote(geo, cx - w * 0.5f - 8.0f, y + 4.0f, 2.2f, DecoArt.a(DecoArt.CYAN, 0.72f * alpha));
        DecoArt.starMote(geo, cx + w * 0.5f + 8.0f, y + 4.0f, 2.2f, DecoArt.a(DecoArt.CYAN, 0.72f * alpha));
        geo.end();
        DecoArt.centered(g, this.font, fitted, cx, y, DecoArt.a(DecoArt.INK_MUTED, 0.88f * alpha), false);
    }

    // ==================== 标签筛选面板 ====================

    private void openFilterModal() {
        allFlagOptions.clear();
        allFlagOptions.put("inner.enable", Component.translatable("screen.roleintroduce.flag.inner.enable"));
        allFlagOptions.put("inner.disable", Component.translatable("screen.roleintroduce.flag.inner.disable"));
        for (String flag : FlagUtils.getAllFlagsSorted()) {
            allFlagOptions.put(flag, FlagUtils.getFlagName(flag));
        }
        draftFlags.clear();
        draftFlags.addAll(catalog.filterFlags());
        filterOpen = true;
        filterScroll = 0.0f;
        java.util.Arrays.fill(fBtnHover, 0.0f);
        if (searchBox != null) searchBox.setFocused(false);
        if (filterSearchBox != null) {
            filterSearchBox.setValue("");
            filterSearchBox.visible = true;
            filterSearchBox.active = true;
            filterSearchBox.setFocused(true);
            setFocused(filterSearchBox);
        }
        refreshVisibleFlagKeys();
        ArchiveSounds.toggle();
    }

    private void closeFilterModal() {
        filterOpen = false;
        if (filterSearchBox != null) {
            filterSearchBox.visible = false;
            filterSearchBox.active = false;
            filterSearchBox.setFocused(false);
        }
        ArchiveSounds.category();
    }

    private void applyFilterDraft() {
        catalog.setFilterFlags(draftFlags);
        catalog.setMode(draftFlags.isEmpty() ? RoleArchiveCatalog.FilterMode.ALL : RoleArchiveCatalog.FilterMode.FILTER);
        filterOpen = false;
        if (filterSearchBox != null) {
            filterSearchBox.visible = false;
            filterSearchBox.active = false;
            filterSearchBox.setFocused(false);
        }
        applyListChange(true);
        ArchiveSounds.apply();
    }

    private void refreshVisibleFlagKeys() {
        visibleFlagKeys.clear();
        String q = filterSearchBox != null ? filterSearchBox.getValue() : "";
        for (Map.Entry<String, Component> e : allFlagOptions.entrySet()) {
            if (RoleArchiveCatalog.matchesSearch(q, e.getValue().getString(), e.getKey(), PinYinUtils::contains)) {
                visibleFlagKeys.add(e.getKey());
            }
        }
        filterMaxScroll = Math.max(0.0f, visibleFlagKeys.size() * F_ROW_STRIDE - fListH);
        filterScroll = Mth.clamp(filterScroll, 0.0f, filterMaxScroll);
    }

    private void renderFilterModal(GuiGraphics g, int mouseX, int mouseY, float delta, float dt, float overlay) {
        float p = DecoArt.easeOutCubic(filterAnim) * overlay;
        int oy = Math.round((1.0f - DecoArt.easeOutCubic(filterAnim)) * 12.0f);
        boolean live = filterOpen && closingAtMs < 0L;
        int mx = live ? mouseX : -10000;
        int my = live ? mouseY - oy : -10000;

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 300.0f);
        try {
            GuiGeo dim = GuiGeo.begin(g);
            dim.rect(0, 0, this.width, this.height, DecoArt.a(DecoArt.VOID_0, 0.76f * p));
            dim.end();

            pushOffset(g, 0, oy);
            try {
                GuiGeo geo = GuiGeo.begin(g);
                DecoArt.glassPanel(geo, fModalX, fModalY, fModalW, fModalH, 7.0f, 7.0f,
                        DecoArt.a(DecoArt.SLATE_2, 0.97f * p),
                        DecoArt.a(DecoArt.VOID_1, 0.98f * p),
                        DecoArt.a(DecoArt.CYAN_SOFT, 0.85f * p),
                        1.0f, 0.34f * p);
                DecoArt.techBrackets(geo, fModalX, fModalY, fModalW, fModalH, 7.0f, DecoArt.CYAN, 0.72f * p);

                // 顶部星芒与搜索舱
                DecoArt.starMote(geo, fModalX + 16.0f, fModalY + 18.0f, 3.2f, DecoArt.a(DecoArt.AMBER, p));
                DecoArt.laserFade(geo, fModalX + 12.0f, fModalX + fModalW - 12.0f, fModalY + 29.0f,
                        0.65f, DecoArt.EDGE_CRISP, 0.75f * p, true);

                DecoArt.glassPill(geo, fSearchX, fSearchY, fSearchW, fSearchH, 2.6f,
                        DecoArt.a(DecoArt.VOID_0, 0.90f * p),
                        DecoArt.a(DecoArt.SLATE_0, 0.90f * p),
                        DecoArt.a(DecoArt.EDGE_BRIGHT, 0.78f * p),
                        0.85f);
                float gx = fSearchX + 6.5f;
                float gy = fSearchY + fSearchH * 0.5f - 0.5f;
                geo.ring(gx, gy, 2.1f, 3.0f, DecoArt.a(DecoArt.CYAN, p));
                geo.line(gx + 2.1f, gy + 2.1f, gx + 4.4f, gy + 4.4f, 0.95f, DecoArt.a(DecoArt.CYAN, p));
                geo.end();

                Component title = Component.translatable("screen.filter_selection.title");
                DecoArt.text(g, this.font, title, fModalX + 24.0f, fModalY + 14.0f,
                        DecoArt.a(DecoArt.INK_BRIGHT, p), false);
                Component sel = Component.translatable("screen.habitrain_core.role_archive.filter_selected", draftFlags.size());
                DecoArt.text(g, this.font, sel, fModalX + fModalW - 14.0f - this.font.width(sel), fModalY + 14.0f,
                        DecoArt.a(DecoArt.AMBER, p), false);

                if (filterSearchBox != null && p > 0.45f) {
                    filterSearchBox.render(g, mx, my, delta);
                }

                scissor(g, fListX, fListY, fListX + fListW, fListY + fListH);
                try {
                    GuiGeo rows = GuiGeo.begin(g);
                    for (int i = 0; i < visibleFlagKeys.size(); i++) {
                        int ry = fListY + i * F_ROW_STRIDE - Math.round(filterScroll);
                        if (ry + F_ROW_H < fListY || ry > fListY + fListH) continue;
                        boolean checked = draftFlags.contains(visibleFlagKeys.get(i));
                        boolean hover = inRect(mx, my, fListX, Math.max(fListY, ry), fListW - 8,
                                Math.min(fListY + fListH, ry + F_ROW_H) - Math.max(fListY, ry));
                        int top = checked
                                ? DecoArt.mix(DecoArt.SLATE_3, DecoArt.AMBER, 0.26f)
                                : (hover ? DecoArt.SLATE_2 : DecoArt.SLATE_1);
                        int border = checked
                                ? DecoArt.AMBER
                                : (hover ? DecoArt.EDGE_BRIGHT : DecoArt.EDGE_SUBTLE);
                        DecoArt.glassPill(rows, fListX + 1, ry, fListW - 10, F_ROW_H, 2.8f,
                                DecoArt.a(top, 0.94f * p),
                                DecoArt.a(DecoArt.SLATE_0, 0.94f * p),
                                DecoArt.a(border, (checked ? 0.92f : 0.72f) * p),
                                checked ? 0.9f : 0.7f);
                        float dx = fListX + 11.0f;
                        float dy = ry + F_ROW_H * 0.5f;
                        rows.diamondOutline(dx, dy, 4.0f, 4.0f, 0.85f,
                                DecoArt.a(checked ? DecoArt.AMBER : DecoArt.INK_MUTED, p));
                        if (checked) {
                            rows.diamond(dx, dy, 2.4f, 2.4f, DecoArt.a(DecoArt.AMBER, p));
                        }
                    }
                    rows.end();

                    for (int i = 0; i < visibleFlagKeys.size(); i++) {
                        int ry = fListY + i * F_ROW_STRIDE - Math.round(filterScroll);
                        if (ry + F_ROW_H < fListY || ry > fListY + fListH) continue;
                        String key = visibleFlagKeys.get(i);
                        boolean checked = draftFlags.contains(key);
                        Component label = allFlagOptions.getOrDefault(key, Component.literal(key));
                        DecoArt.text(g, this.font, TicketArt.fit(this.font, label, fListW - 34), fListX + 20, ry + 5,
                                DecoArt.a(checked ? DecoArt.INK_BRIGHT : DecoArt.INK_SOFT, p), false);
                    }
                } finally {
                    endScissor(g);
                }

                renderScrollbar(g, fListX + fListW - SCROLL_W, fListY, fListH, filterScroll, filterMaxScroll,
                        Math.max(1, visibleFlagKeys.size() * F_ROW_STRIDE), live ? mouseX : -10000, my, false, p);

                int[] bx = {fBtnAllX, fBtnClearX, fBtnCancelX, fBtnApplyX};
                Component[] labels = {
                        Component.translatable("screen.filter_selection.select_all"),
                        Component.translatable("screen.filter_selection.deselect_all"),
                        Component.translatable("gui.cancel"),
                        Component.translatable("gui.done")
                };
                int[] accents = {DecoArt.CYAN, DecoArt.CORAL, DecoArt.INK_MUTED, DecoArt.CYAN};
                for (int i = 0; i < 4; i++) {
                    fBtnHover[i] = smooth(fBtnHover[i], inRect(mx, my, bx[i], fBtnY, fBtnW, fBtnH) ? 1.0f : 0.0f, dt, 18.0f);
                    actionCapsule(g, bx[i], fBtnY, fBtnW, fBtnH, labels[i], fBtnHover[i], accents[i], p, i == 3);
                }
            } finally {
                popOffset(g, 0, oy);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private boolean handleFilterClick(double mx, double my, int button) {
        if (button != 0) return true;
        int x = (int) mx;
        int y = (int) my;
        if (!inRect(x, y, fModalX, fModalY, fModalW, fModalH)) {
            closeFilterModal();
            return true;
        }
        if (inRect(x, y, fSearchX, fSearchY, fSearchW, fSearchH)) {
            if (filterSearchBox != null) {
                filterSearchBox.setFocused(true);
                setFocused(filterSearchBox);
                filterSearchBox.mouseClicked(mx, my, button);
            }
            return true;
        }
        if (inRect(x, y, fBtnAllX, fBtnY, fBtnW, fBtnH)) {
            draftFlags.addAll(visibleFlagKeys);
            ArchiveSounds.toggle();
            return true;
        }
        if (inRect(x, y, fBtnClearX, fBtnY, fBtnW, fBtnH)) {
            draftFlags.clear();
            ArchiveSounds.toggle();
            return true;
        }
        if (inRect(x, y, fBtnCancelX, fBtnY, fBtnW, fBtnH)) {
            closeFilterModal();
            return true;
        }
        if (inRect(x, y, fBtnApplyX, fBtnY, fBtnW, fBtnH)) {
            applyFilterDraft();
            return true;
        }
        if (inRect(x, y, fListX, fListY, fListW - 8, fListH)) {
            int relY = y - fListY + Math.round(filterScroll);
            int idx = relY / F_ROW_STRIDE;
            if (relY >= 0 && idx < visibleFlagKeys.size() && (relY % F_ROW_STRIDE) < F_ROW_H) {
                String key = visibleFlagKeys.get(idx);
                if (!draftFlags.remove(key)) draftFlags.add(key);
                ArchiveSounds.toggle();
                return true;
            }
        }
        return true;
    }

    // ==================== 交互输入（左筛选 · 中名录 · 右详情 三栏独立响应） ====================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) return handleFilterClick(mx, my, button);
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = (int) mx;
        int y = (int) my;

        // 顶栏按钮
        if (inRect(x, y, closeX, btnY, closeW, btnH)) {
            beginClose();
            return true;
        }
        if (inRect(x, y, perfX, btnY, perfW, btnH)) {
            toggleLightweightMode();
            return true;
        }
        if (catalog.hasHistory() && inRect(x, y, backX, btnY, backW, btnH)) {
            goBackHistory();
            return true;
        }

        // 左缘重展开筛选按钮（左栏收起后响应点击）
        if (filterCollapse > 0.35f && inRect(x, y, expandX, panelY, expandW, panelH)) {
            expandFilterDrawer();
            return true;
        }

        // 左栏：仅在展开状态下响应（重置 + 收起钮 + 搜索舱 + 2x2 模式矩阵 + 纵向九大分类轨）
        if (filterCollapse < 0.35f) {
            if (collapseBtnW > 0 && inRect(x, y, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH)) {
                collapseFilterDrawer();
                return true;
            }
            if (catalog.hasActiveFilters() && inRect(x, y, resetX, resetY, resetW, resetH)) {
                resetAllFilters();
                return true;
            }
            if (!catalog.searchQuery().isEmpty() && inRect(x, y, clearX, clearY, clearSize, clearSize)) {
                if (searchBox != null) searchBox.setValue("");
                ArchiveSounds.toggle();
                return true;
            }
            if (inRect(x, y, searchX, searchY, searchW, searchH)) {
                if (searchBox != null) {
                    searchBox.setFocused(true);
                    setFocused(searchBox);
                    searchBox.mouseClicked(mx, my, button);
                }
                return true;
            } else if (searchBox != null) {
                searchBox.setFocused(false);
            }

            for (RoleArchiveCatalog.FilterMode m : RoleArchiveCatalog.FilterMode.values()) {
                int ord = m.ordinal();
                if (modeRectW[ord] > 0 && inRect(x, y, modeRectX[ord], modeRectY[ord], modeRectW[ord], modeRectH[ord])) {
                    setMode(m);
                    return true;
                }
            }
            if (inRect(x, y, catListX, catListY, catListW, catListH)) {
                float relY = (float) my - catListY + catScroll;
                int stride = catRowH + catGap;
                int idx = (int) (relY / stride);
                if (relY >= 0 && idx < RoleArchiveCatalog.CATEGORIES.size() && (relY % stride) < catRowH) {
                    setCategory(idx);
                    return true;
                }
            }
            if (maxCatScroll > 0.5f && inRect(x, y, catSbX - 2, catListY, SCROLL_W + 4, catListH)) {
                draggingCatSb = true;
                dragStartY = my;
                dragStartScroll = catTargetScroll;
                return true;
            }
        } else if (searchBox != null) {
            searchBox.setFocused(false);
        }

        // 中栏：空列表重置 + 角色列表卡 + 滚动条
        if (catalog.filteredEntries().isEmpty() && catalog.hasActiveFilters()
                && inRect(x, y, emptyResetX, emptyResetY, emptyResetW, emptyResetH)) {
            resetAllFilters();
            return true;
        }
        if (inRect(x, y, listX, listY, listW, listH)) {
            List<Object> entries = catalog.filteredEntries();
            float relY = (float) my - listY + listScroll;
            int stride = cardH + cardGap;
            int idx = (int) (relY / stride);
            if (relY >= 0 && idx < entries.size() && (relY % stride) < cardH) {
                catalog.clearHistory();
                selectEntry(entries.get(idx), true, false);
                return true;
            }
        }
        if (maxListScroll > 0.5f && inRect(x, y, listSbX - 2, listY, SCROLL_W + 4, listH)) {
            draggingListSb = true;
            dragStartY = my;
            dragStartScroll = listTargetScroll;
            return true;
        }

        // 右栏：仅在已选定具体角色后响应（点击详情区时若左栏临时展开则自动收起，最大化详情视口）
        if (selectedEntry != null && selectionExpand > 0.25f) {
            if (inRect(x, y, detailX, panelY, detailW, panelH) && filterDrawerExpanded) {
                filterDrawerExpanded = false;
            }
            if (shopChipW > 0 && shopTabIndex >= 0 && inRect(x, y, shopChipX, shopChipY, shopChipW, shopChipH)) {
                switchTab(shopTabIndex);
                return true;
            }
            int tabCount = Math.min(detailTabs.size(), tabRectX.length);
            for (int i = 0; i < tabCount; i++) {
                if (tabRectW[i] > 0 && inRect(x, y, tabRectX[i], tabY, tabRectW[i], tabH)) {
                    switchTab(i);
                    return true;
                }
            }
            if (maxDetailScroll > 0.5f && inRect(x, y, detailSbX - 2, contentY, SCROLL_W + 4, contentH)) {
                draggingDetailSb = true;
                dragStartY = my;
                dragStartScroll = detailTargetScroll;
                return true;
            }
            if (activeTabIndex >= 0 && activeTabIndex < detailTabs.size()
                    && inRect(x, y, contentX, contentY, contentW, contentH)) {
                RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(contentX, contentY, contentW, contentH, detailScroll);
                if (detailTabs.get(activeTabIndex).mouseClicked(mx, my, button, vp)) {
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (closingAtMs >= 0L) return true;
        if (draggingCatSb && maxCatScroll > 0.5f) {
            int totalH = Math.max(1, RoleArchiveCatalog.CATEGORIES.size() * (catRowH + catGap) - catGap);
            float thumbH = Math.max(SCROLL_MIN_THUMB, catListH * Math.min(1.0f, catListH / (float) totalH));
            float track = Math.max(1.0f, catListH - thumbH);
            catTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxCatScroll), 0.0f, maxCatScroll);
            catScroll = catTargetScroll;
            return true;
        }
        if (draggingListSb && maxListScroll > 0.5f) {
            int totalH = Math.max(1, catalog.filteredEntries().size() * (cardH + cardGap) - cardGap);
            float thumbH = Math.max(SCROLL_MIN_THUMB, listH * Math.min(1.0f, listH / (float) totalH));
            float track = Math.max(1.0f, listH - thumbH);
            listTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxListScroll), 0.0f, maxListScroll);
            listScroll = listTargetScroll;
            return true;
        }
        if (draggingDetailSb && maxDetailScroll > 0.5f && activeTabIndex < detailTabs.size()) {
            int totalH = Math.max(1, detailTabs.get(activeTabIndex).contentHeight());
            float thumbH = Math.max(SCROLL_MIN_THUMB, contentH * Math.min(1.0f, contentH / (float) totalH));
            float track = Math.max(1.0f, contentH - thumbH);
            detailTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxDetailScroll), 0.0f, maxDetailScroll);
            detailScroll = detailTargetScroll;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingCatSb = false;
        draggingListSb = false;
        draggingDetailSb = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            filterScroll = Mth.clamp(filterScroll - (float) scrollY * 26.0f, 0.0f, filterMaxScroll);
            return true;
        }
        int x = (int) mx;
        int y = (int) my;
        if (filterCollapse < 0.35f && inRect(x, y, filterX, panelY, filterW, panelH)) {
            if (maxCatScroll > 0.5f) {
                catTargetScroll = Mth.clamp(catTargetScroll - (float) scrollY * (catRowH + catGap) * 1.2f, 0.0f, maxCatScroll);
            } else {
                int next = Mth.clamp(catalog.categoryIndex() + (scrollY < 0 ? 1 : -1),
                        0, RoleArchiveCatalog.CATEGORIES.size() - 1);
                setCategory(next);
            }
            return true;
        }
        if (inRect(x, y, rosterX, panelY, rosterW, panelH)) {
            listTargetScroll = Mth.clamp(listTargetScroll - (float) scrollY * (cardH + cardGap) * 1.15f, 0.0f, maxListScroll);
            return true;
        }
        if (selectedEntry != null && selectionExpand > 0.25f && inRect(x, y, detailX, panelY, detailW, panelH)) {
            if (inRect(x, y, tabX, tabY, tabW, tabH) && !detailTabs.isEmpty()) {
                int next = Mth.clamp(activeTabIndex + (scrollY < 0 ? 1 : -1), 0, detailTabs.size() - 1);
                switchTab(next);
            } else {
                detailTargetScroll = Mth.clamp(detailTargetScroll - (float) scrollY * 34.0f, 0.0f, maxDetailScroll);
            }
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyFilterDraft();
                return true;
            }
            if (filterSearchBox != null) filterSearchBox.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        if ((keyCode == GLFW.GLFW_KEY_F && hasControlDown()) || (keyCode == GLFW.GLFW_KEY_SLASH && !searchFocused)) {
            filterDrawerExpanded = true;
            if (searchBox != null) {
                searchBox.visible = true;
                searchBox.active = true;
                searchBox.setFocused(true);
                setFocused(searchBox);
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F6) {
            toggleLightweightMode();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !searchFocused && catalog.hasHistory()) {
            goBackHistory();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) && selectedEntry != null) {
            if (!detailTabs.isEmpty()) {
                int d = keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
                switchTab(Math.floorMod(activeTabIndex + d, detailTabs.size()));
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
            List<Object> entries = catalog.filteredEntries();
            if (!entries.isEmpty()) {
                int cur = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
                int next = cur < 0
                        ? (keyCode == GLFW.GLFW_KEY_UP ? entries.size() - 1 : 0)
                        : Mth.clamp(cur + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1), 0, entries.size() - 1);
                catalog.clearHistory();
                selectEntry(entries.get(next), true, false);
                scrollSelectedIntoView(false);
            }
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) && !searchFocused) {
            int next = Mth.clamp(catalog.categoryIndex() + (keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1),
                    0, RoleArchiveCatalog.CATEGORIES.size() - 1);
            setCategory(next);
            return true;
        }
        if (searchFocused && searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            return filterSearchBox != null && filterSearchBox.charTyped(codePoint, modifiers);
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    private static boolean inRect(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
