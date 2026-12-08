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
import net.minecraft.client.renderer.ShaderInstance;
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
 * 午夜卧铺 · 列车长机密乘务卷宗（方案 A 完整像素级叙事化重构版）。
 *
 * <p>100% 保留经单元测试验证的响应式三栏折叠求解器（{@link #solveColumns}）、页签自适应宽度分配器
 * （{@link #solveTabWidths}）、拼音/ID 实时检索与历史跳转栈；同时将视觉表皮彻底统一至
 * {@code habitrain_core} 母体铁道设计体系（{@link RailArt} + {@link TicketArt} + {@link StampArt} + {@code ticket_paper.fsh}）：</p>
 * <ul>
 *   <li><b>第一层（台账底板）</b>：胡桃木检票桌面 + 左上角车削黄铜阅读灯漫射暖光 + 午夜蓝摩洛哥皮革双开卷宗夹（鞍形缝线、书脊中缝、四角拉丝黄铜包角）；</li>
 *   <li><b>第二层（左栏书签 + 中栏车票 + 右栏档案纸）</b>：左侧探出式燕尾雕花黄铜书签夹、选中态罗纹蓝丝带与双铆钉铜压扣；中栏象牙白与勃艮第红防伪打孔窄条车票（叠入底部阶梯斜口缝线皮革插兜，选中切换头等金票并咔哒打孔）；右栏顶部五阶梯放射纹黄铜大夹扣固定的叠层象牙微黄档案纸（{@code 0xFFF4EAD2}）与深棕印刷油墨正文（{@code 0xFF2A2114}）；</li>
 *   <li><b>第三层（齿孔邮票肖像 + 朱红波浪邮戳 + 撕票补给）</b>：提取角色标志性道具装裱入齿孔邮票框破解 50+ 角色脸盲症，右上角加盖半透明朱红双圈波浪铁路邮戳与斜向状态印章（{@code [本班次停运]} / {@code [特种乘务]}），同屏集成 2×2 Art Deco 装裱道具卡与底部联排齿孔撕票补给存根。</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class AppleRoleArchiveScreen extends Screen implements RoleIntroduceScreenRefreshAccess {

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final String MANIFEST_SUBTITLE = "STAR-NIGHT EXPRESS  \u00B7  CONDUCTOR CONFIDENTIAL DOSSIER";

    private static final long OPEN_MS = 280L;
    private static final long CLOSE_MS = 190L;
    private static final long SHEET_SWITCH_MS = 260L;
    private static final long STAMP_SLAM_MS = 220L;

    private static final int BTN_BACK = 0;
    private static final int BTN_PERF = 1;
    private static final int BTN_CLOSE = 2;

    /**
     * 纯函数响应式布局结果（支持未选定浏览态、选定后左栏收起+名录压缩态、以及左栏展开态的连续插值）。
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
        int margin = compact ? 6 : 18;
        int stageW = Math.max(280, Math.min(screenW - margin * 2, 924));
        int stageX = (screenW - stageW) / 2;

        int headerY = compact ? 3 : 7;
        int headerH = compact ? 17 : 22;
        int panelY = headerY + headerH + (compact ? 3 : 6);
        int footerH = compact ? 10 : 15;
        int panelH = Math.max(110, screenH - panelY - footerH - 3);

        int colGap = compact ? 4 : 8;
        int usable = Math.max(240, stageW - colGap * 2);
        int expandW = compact ? 16 : (stageW >= 780 ? 22 : 20);

        int fullFilterW = Mth.clamp(Math.round(usable * (compact ? 0.265f : 0.215f)), compact ? 106 : 142, 198);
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
    private final PaperCanvas dossierCanvas = new PaperCanvas(true);
    private final PaperSheet dossierSheet = new PaperSheet();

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

    // 动画状态（全部收敛为阻尼瞬态，静止阅读期 0 循环动画）
    private int currentAccent = DecoArt.BRASS_BRIGHT;
    private float displayCount = -1.0f;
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

    // 皮革台账外框、左栏书签探出量与右栏档案纸几何
    private int tabProtrude;
    private int pocketX, pocketW;
    private int pocketLipH;
    private int sheetX, sheetY, sheetW, sheetH;

    // 左栏（所有的分类条件）
    private int collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH;
    private int resetX, resetY, resetW, resetH;
    private int searchX, searchY, searchW, searchH, clearX, clearY, clearSize;
    private int modeAreaX, modeAreaY, modeAreaW, modeAreaH, modeRowH;
    private int catSubLabelY;
    private int catListX, catListY, catListW, catListH, catSbX, catRowH, catGap;

    // 中栏（打孔车票列表）
    private int listX, listY, listW, listH, listSbX, cardH, cardGap;
    private int emptyResetX, emptyResetY, emptyResetW, emptyResetH;

    // 右栏（象牙档案纸详情区）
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
        this.filterDrawerExpanded = true;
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

        if (selectedEntry == null) {
            SRERole liveRole = RoleArchiveCatalog.currentPlayerRole(this.minecraft);
            if (liveRole != null) {
                Object normLive = catalog.normalizeEntry(liveRole);
                if (catalog.filteredEntries().contains(normLive)) {
                    selectedEntry = normLive;
                }
            }
            if (selectedEntry == null && !catalog.filteredEntries().isEmpty()) {
                selectedEntry = pickFeaturedInitialEntry(catalog.filteredEntries());
            }
        }

        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (!catalog.filteredEntries().contains(selectedEntry)
                    && catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
                catalog.refresh(this.minecraft);
            }
            if (!catalog.filteredEntries().contains(selectedEntry)) {
                selectedEntry = catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().getFirst();
            }
        }

        boolean smallScreen = this.height <= 275 || this.width <= 470;
        if (smallScreen && selectedEntry != null) {
            filterDrawerExpanded = false;
        } else {
            filterDrawerExpanded = true;
        }

        displayedDetailEntry = selectedEntry;
        filterCollapse = (selectedEntry != null && !filterDrawerExpanded) ? 1.0f : 0.0f;
        selectionExpand = (selectedEntry != null && (smallScreen || !filterDrawerExpanded)) ? 1.0f : 0.0f;
        edgeFx.onEntryChanged(selectedEntry, Util.getMillis());

        computeLayout();
        initSearchBoxes();
        syncSearchBoxGeometry();

        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        rebuildTabs(Mth.clamp(activeTabIndex, 0, 15), false);
        scrollCategoryIntoView(true);
        scrollSelectedIntoView(true);
    }

    private static Object pickFeaturedInitialEntry(List<Object> entries) {
        for (Object e : entries) {
            if (e instanceof SRERole role && !RoleArchiveCatalog.isDisabled(role)) {
                List<?> shop = LimitedInventoryScreen.getRoleShopEntries(role);
                if (shop != null && shop.size() >= 2) {
                    return role;
                }
            }
        }
        return entries.getFirst();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 由 RoleArchiveBackdrop 直接绘制不透明胡桃木检票台与车厢阅读灯漫射，省去原版全屏高斯模糊开销与顶栏遮黑带
    }

    @Override
    public void removed() {
        dossierCanvas.close();
        super.removed();
    }

    private boolean keepThreeColumnsOpen() {
        return !compact && this.width >= 560;
    }

    /** 编程选择指定条目并对齐列表视野（供自动化实机采样与外部跳转复用）。 */
    void selectAndScrollForShowcase(@Nullable Object target, float extraScrollRows) {
        if (target == null) return;
        selectEntry(target, false, false);
        scrollSelectedIntoView(true);
        if (Math.abs(extraScrollRows) > 0.01f) {
            listTargetScroll = Mth.clamp(listTargetScroll + extraScrollRows * (cardH + cardGap), 0.0f, maxListScroll);
            listScroll = listTargetScroll;
        }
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

        // ---- 左栏：探出皮套左缘的燕尾黄铜书签耳片 + 皮革竖向护封插袋 ----
        tabProtrude = compact ? 8 : 19;
        pocketX = filterX + tabProtrude;
        pocketW = Math.max(64, filterW - tabProtrude);
        int pPad = compact ? 5 : 7;

        collapseBtnH = compact ? 11 : 12;
        collapseBtnW = selectedEntry != null ? (compact ? 13 : 15) : 0;
        collapseBtnX = pocketX + pocketW - pPad - collapseBtnW;
        collapseBtnY = panelY + pad + (colHeadH - collapseBtnH) / 2 + 2;

        Component resetLabel = Component.translatable("screen.habitrain_core.role_archive.reset");
        resetW = this.font.width(resetLabel) + 10;
        resetH = compact ? 11 : 12;
        resetX = (collapseBtnW > 0 ? collapseBtnX - 3 : pocketX + pocketW - pPad) - resetW;
        resetY = collapseBtnY;

        searchX = pocketX + pPad;
        searchY = panelY + pad + colHeadH + (compact ? 4 : 6);
        searchW = Math.max(40, pocketW - pPad * 2);
        searchH = compact ? 14 : 16;
        clearSize = 10;
        clearX = searchX + searchW - clearSize - 2;
        clearY = searchY + (searchH - clearSize) / 2;

        modeRowH = compact ? 13 : 14;
        modeAreaX = pocketX + pPad;
        modeAreaY = searchY + searchH + (compact ? 3 : 4);
        modeAreaW = searchW;
        modeAreaH = modeRowH * 2 + (compact ? 2 : 3);

        catSubLabelY = modeAreaY + modeAreaH + (compact ? 3 : 5);
        int catHeaderSpan = compact ? 10 : 12;
        catListX = filterX;
        catListY = catSubLabelY + catHeaderSpan;
        catListH = Math.max(36, panelY + panelH - pad - 5 - catListY);
        int nCats = RoleArchiveCatalog.CATEGORIES.size();
        catGap = compact ? 1 : 2;
        int minCatH = compact ? 14 : 16;
        int maxCatH = compact ? 18 : 22;
        catRowH = Mth.clamp((catListH - (nCats - 1) * catGap) / nCats, minCatH, maxCatH);
        boolean catNeedsScroll = nCats * (catRowH + catGap) - catGap > catListH;
        catSbX = pocketX + pocketW - pPad - SCROLL_W;
        catListW = Math.max(50, filterW - pPad - (catNeedsScroll ? SCROLL_W + 3 : 0));

        // ---- 中栏：打孔防伪窄条车票名录（向下延伸插入底部阶梯斜口皮革插兜！） ----
        int fullCardH = compact ? 25 : 31;
        int compactCardH = compact ? 19 : 24;
        cardH = Math.round(Mth.lerp(easedSe, fullCardH, compactCardH));
        cardGap = compact ? 2 : 3;
        int rPad = easedSe > 0.5f ? Math.max(4, pad - 1) : pad;
        pocketLipH = compact ? 11 : 19;
        listX = rosterX + rPad;
        listY = panelY + pad + colHeadH + (compact ? 3 : 5);
        listW = Math.max(44, rosterW - rPad * 2 - SCROLL_W - 3);
        listH = Math.max(40, panelY + panelH - 6 - listY);
        listSbX = rosterX + rosterW - rPad - SCROLL_W;

        emptyResetW = Math.min(listW - 4, this.font.width(resetLabel) + 18);
        emptyResetH = 15;
        emptyResetX = listX + (listW - emptyResetW) / 2;
        emptyResetY = listY + listH / 2 + 18;

        // ---- 右栏：五阶梯放射纹黄铜大夹扣固定的叠层象牙档案纸 ----
        int sheetMarginX = compact ? 4 : 8;
        int sheetMarginTop = compact ? 5 : 9;
        int sheetMarginBot = compact ? 5 : 9;
        sheetX = detailX + sheetMarginX;
        sheetY = panelY + sheetMarginTop;
        sheetW = Math.max(96, detailW - sheetMarginX * 2 - 6);
        sheetH = Math.max(88, panelH - sheetMarginTop - sheetMarginBot - 3);

        int innerMargin = compact ? 8 : 13;
        int clampClearance = compact ? 7 : 10;
        heroX = sheetX + innerMargin;
        heroY = sheetY + clampClearance;
        heroW = Math.max(72, sheetW - innerMargin * 2);
        heroH = compact ? 42 : 58;

        tabX = heroX;
        tabY = heroY + heroH + (compact ? 2 : 4);
        tabW = heroW;
        tabH = compact ? 14 : 16;

        wellX = heroX;
        wellY = tabY + tabH;
        wellW = heroW;
        wellH = Math.max(36, sheetY + sheetH - (compact ? 7 : 11) - wellY);

        contentX = wellX + 4;
        contentY = wellY + 5;
        contentW = Math.max(40, wellW - 8 - SCROLL_W - 3);
        contentH = Math.max(20, wellH - 8);
        detailSbX = wellX + wellW - 2 - SCROLL_W;
        shopChipW = 0;

        // ---- 顶栏按钮 ----
        btnH = compact ? 15 : 16;
        btnY = headerY + (headerH - btnH) / 2;
        closeW = btnH;
        closeX = stageX + stageW - closeW;
        refreshHeaderButtonWidths();

        // ---- 标签筛选台账弹窗 ----
        fModalW = Math.min(stageW - 16, 348);
        fModalH = Math.min(this.height - 20, 272);
        fModalX = Math.max(8, (this.width - fModalW) / 2);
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
        perfW = Math.max(54, this.font.width(perfLabel) + 14);
        perfX = closeX - perfW - 4;
        Component backLabel = Component.translatable("screen.habitrain_core.role_archive.back",
                Math.max(1, catalog.historyDepth()));
        backW = Math.max(52, this.font.width(backLabel) + 14);
        backX = perfX - backW - 4;
    }

    private void initSearchBoxes() {
        String existing = searchBox != null ? searchBox.getValue() : catalog.searchQuery();
        if (searchBox != null) removeWidget(searchBox);
        searchBox = new EditBox(this.font, searchX + 14, searchY + (searchH - 8) / 2,
                Math.max(20, searchW - 28), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.GRAY));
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
        filterSearchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.GRAY));
        filterSearchBox.setTextColor(DecoArt.PAPER_INK_TITLE);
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
                selectEntry(catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().getFirst(), false, false);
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
        searchBox.setTextColor(emptySearch ? 0xFFFF9A8E : DecoArt.INK_BRIGHT);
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
            Object fallback = catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().getFirst();
            selectEntry(fallback, false, false);
        } else if (selectedEntry == null && !catalog.filteredEntries().isEmpty()) {
            selectEntry(catalog.filteredEntries().getFirst(), false, false);
        }
        scrollSelectedIntoView(true);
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
        int count = catalog.filteredEntries().size();
        int totalH = count == 0 ? 0 : (count * stride - cardGap + pocketLipH);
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
            if (!keepThreeColumnsOpen()) {
                filterDrawerExpanded = false;
            }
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
        displayedDetailEntry = normalized;
        selectedAtMs = now;
        tabUnderX = -1.0f;
        edgeFx.onEntryChanged(normalized, now);
        if (playSound && normalized != null) {
            if (pushHistory) {
                ArchiveSounds.link();
            } else {
                ArchiveSounds.select(Math.max(0, catalog.filteredEntries().indexOf(normalized)));
            }
            if (RoleArchiveCatalog.isDisabled(normalized)) {
                ArchiveSounds.stamp();
            }
        }
        if (normalized != null) {
            rebuildTabs(0, false);
        } else {
            detailTabs.clear();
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
        if (selectedEntry != null && !keepThreeColumnsOpen()) {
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
            if (!keepThreeColumnsOpen()) {
                filterDrawerExpanded = false;
            }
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
        float visibleH = Math.max(cardH, listH - pocketLipH);
        if (top < listTargetScroll) {
            listTargetScroll = top;
        } else if (bottom > listTargetScroll + visibleH) {
            listTargetScroll = bottom - visibleH;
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
            listChangedAtMs = now;
            selectedAtMs = now;
            tabSwitchedAtMs = now;
            if (anim) ArchiveSounds.open();
        }
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        lastFrameMs = now;
        long t = now - openedAtMs;
        float timeSec = t / 1000.0f;

        float openProgress = anim ? DecoArt.easeOutCubic(DecoArt.window(t, 0L, OPEN_MS)) : 1.0f;
        float closeProgress = 0.0f;
        if (closingAtMs >= 0L) {
            long ct = now - closingAtMs;
            closeProgress = anim ? DecoArt.easeInCubic(DecoArt.window(ct, 0L, CLOSE_MS)) : 1.0f;
            if (ct >= CLOSE_MS && !closeDispatched && this.minecraft != null) {
                this.minecraft.tell(this::finishClose);
            }
        }
        float overlay = openProgress * (1.0f - closeProgress);

        Object accentTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        currentAccent = DecoArt.mix(currentAccent, RoleArchiveCatalog.accentColor(accentTarget), Math.min(1.0f, dt * 12.0f));
        int targetCount = catalog.filteredEntries().size();
        displayCount = (displayCount < 0.0f || !anim) ? targetCount : DecoArt.approach(displayCount, targetCount, dt, 15.0f);
        filterAnim = anim ? DecoArt.approach(filterAnim, filterOpen ? 1.0f : 0.0f, dt, 16.0f) : (filterOpen ? 1.0f : 0.0f);

        float targetFc = (selectedEntry != null && !filterDrawerExpanded) ? 1.0f : 0.0f;
        float targetSe = (selectedEntry != null && (!keepThreeColumnsOpen() || !filterDrawerExpanded)) ? 1.0f : 0.0f;
        float nextFc = anim ? approachPrecise(filterCollapse, targetFc, dt, 14.5f) : targetFc;
        float nextSe = anim ? approachPrecise(selectionExpand, targetSe, dt, 14.5f) : targetSe;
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
            }
            recomputeCategoryScrollBounds();
            recomputeListScrollBounds();
            recomputeDetailScrollBounds();
        }
        stepScrolls(dt);

        float easedFc = DecoArt.easeInOutCubic(filterCollapse);
        float easedSe = DecoArt.easeInOutCubic(selectionExpand);

        // ---- 1) 胡桃木检票书桌与左上角黄铜阅读灯漫射暖光（0 循环干扰动画） ----
        this.renderBackground(g, mouseX, mouseY, delta);
        RoleArchiveBackdrop.render(g, this.width, this.height, timeSec, overlay, 0.0f, 0.0f,
                currentAccent, detailX + detailW * 0.5f, panelY + panelH * 0.45f, 1.0f, openProgress, lightweight);
        edgeFx.renderUnderlay(g, this.width, this.height, now, timeSec, overlay, lightweight);

        // ---- 2) 双开午夜蓝摩洛哥皮革台账 + 三栏实体纸票架构 ----
        if (overlay > 0.01f) {
            boolean live = interactive();
            int hmx = live ? mouseX : -10000;
            int hmy = live ? mouseY : -10000;

            int liftY = Math.round((1.0f - overlay) * 6.0f);
            pushOffset(g, 0, liftY);
            try {
                int adjMy = hmy - liftY;
                renderHeader(g, hmx, adjMy, dt, overlay);

                float openBinderLeft = stageX + tabProtrude;
                float collapsedBinderLeft = stageX + expandW;
                float binderX = Mth.lerp(easedFc, openBinderLeft, collapsedBinderLeft);
                float binderW = (stageX + stageW) - binderX;
                float spineX = detailX - colGap * 0.5f;
                DecoArt.drawOpenLedger(g, binderX, panelY, binderW, panelH, spineX, overlay, lightweight);

                if (easedFc > 0.02f) {
                    float expandAlpha = overlay * Mth.clamp((easedFc - 0.12f) / 0.88f, 0.0f, 1.0f);
                    renderExpandFilterButton(g, hmx, adjMy, dt, expandAlpha);
                }

                float filterAlpha = overlay * (1.0f - easedFc * 0.94f);
                if (filterAlpha > 0.01f && filterX + filterW > 0) {
                    renderFilterColumn(g, hmx, adjMy, delta, dt, filterAlpha);
                }

                renderRosterColumn(g, hmx, adjMy, now, dt, overlay, easedSe);

                renderDetailColumn(g, hmx, adjMy, now, dt, overlay);

                renderFooter(g, overlay);
            } finally {
                popOffset(g, 0, liftY);
            }

            if (live && selectedEntry != null && activeTabIndex >= 0 && activeTabIndex < detailTabs.size()) {
                detailTabs.get(activeTabIndex).renderOverlay(pageCtx(g, mouseX, mouseY, 1.0f, now, true));
            }
        }

        // ---- 3) 标签多选台账弹窗 ----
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
        catScroll = DecoArt.approach(catScroll, catTargetScroll, dt, 18.0f);
        if (Math.abs(catTargetScroll - catScroll) < 0.25f) catScroll = catTargetScroll;
        listScroll = DecoArt.approach(listScroll, listTargetScroll, dt, 18.0f);
        if (Math.abs(listTargetScroll - listScroll) < 0.25f) listScroll = listTargetScroll;
        detailScroll = DecoArt.approach(detailScroll, detailTargetScroll, dt, 18.0f);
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

    // ==================== 顶栏：星夜快车黄铜铭牌抬头（让出左上角台灯纯木桌空间） ====================

    private void renderHeader(GuiGraphics g, int mx, int my, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        refreshHeaderButtonWidths();

        float cx = stageX + stageW * 0.5f;
        float midY = headerY + headerH * 0.5f;

        String titleText = this.title.getString();
        float scale = compact ? 1.0f : TicketArt.crisp(1.25f);
        float titleW = this.font.width(titleText) * scale;
        float ty = headerY + (compact ? (headerH - 8) / 2.0f : 1.5f);

        GuiGeo wings = GuiGeo.begin(g);
        RailArt.drawTitleWings(wings, cx, ty + 4.0f * scale, titleW * 0.5f + 8.0f,
                compact ? 26.0f : 48.0f, RailArt.BRASS, 0.85f * alpha);
        wings.end();

        TransitionFx.drawTracked(g, this.font, titleText, cx, ty, scale, 1.2f,
                DecoArt.a(RailArt.CHAMPAGNE, alpha), 1.0f, 0.0f);

        if (!compact) {
            float ss = TicketArt.crispAscii(0.5f);
            Component subComp = DecoArt.oswald(MANIFEST_SUBTITLE);
            float sw = this.font.width(subComp) * ss;
            DecoArt.scaled(g, this.font, subComp, cx - sw * 0.5f, headerY + 15.0f, ss,
                    DecoArt.a(DecoArt.BRASS_MID, 0.90f * alpha), false);
        }

        // 名册计数徽标对齐至中栏名录左缘，彻底避开左上角黄铜阅读灯底座！
        float emblemX = Math.max(stageX + tabProtrude + 62.0f, rosterX + 4.0f);
        if (emblemX + 76.0f < cx - titleW * 0.5f - (compact ? 30.0f : 56.0f)) {
            GuiGeo leftGeo = GuiGeo.begin(g);
            leftGeo.diamondOutline(emblemX, midY, 4.2f, 4.2f, 0.85f, DecoArt.a(DecoArt.BRASS_BRIGHT, 0.9f * alpha));
            leftGeo.diamond(emblemX, midY, 2.0f, 2.0f, DecoArt.a(DecoArt.BRASS_HI, alpha));
            leftGeo.end();

            float ns = compact ? 1.0f : TicketArt.crisp(1.1f);
            String num = String.format(Locale.ROOT, "NO.%03d", Mth.clamp(Math.round(displayCount), 0, 999));
            Component numComp = DecoArt.bebas(num);
            float numX = emblemX + 8.0f;
            float numW = this.font.width(numComp) * ns;
            float numY = headerY + (headerH - 8.0f * ns) / 2.0f;
            DecoArt.scaled(g, this.font, numComp, numX, numY, ns, DecoArt.a(DecoArt.BRASS_HI, alpha), false);

            float tiny = TicketArt.crispAscii(0.5f);
            Component totalComp = DecoArt.oswald("/ " + catalog.totalVisibleInAllCategories() + "  " + catalog.mode().name());
            DecoArt.scaled(g, this.font, totalComp, numX + numW + 4.5f, midY - 2.0f, tiny,
                    DecoArt.a(DecoArt.INK_SOFT, 0.88f * alpha), false);
        }

        boolean hasBack = catalog.hasHistory();
        backAnim = smooth(backAnim, hasBack ? 1.0f : 0.0f, dt, 16.0f);

        boolean live = interactive();
        btnHover[BTN_BACK] = smooth(btnHover[BTN_BACK], live && hasBack && inRect(mx, my, backX, btnY, backW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_PERF] = smooth(btnHover[BTN_PERF], live && inRect(mx, my, perfX, btnY, perfW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_CLOSE] = smooth(btnHover[BTN_CLOSE], live && inRect(mx, my, closeX, btnY, closeW, btnH) ? 1.0f : 0.0f, dt, 18.0f);

        if (backAnim > 0.01f) {
            DecoArt.drawBrassPlateButton(g, this.font, backX, btnY, backW, btnH,
                    Component.translatable("screen.habitrain_core.role_archive.back", Math.max(1, catalog.historyDepth())),
                    btnHover[BTN_BACK], DecoArt.BRASS_BRIGHT, alpha * backAnim, false);
        }
        DecoArt.drawBrassPlateButton(g, this.font, perfX, btnY, perfW, btnH, Component.translatable(lightweight
                        ? "screen.habitrain_core.role_archive.mode_light"
                        : "screen.habitrain_core.role_archive.mode_full"),
                btnHover[BTN_PERF], DecoArt.BRASS_BRIGHT, alpha, false);
        DecoArt.drawBrassPlateButton(g, this.font, closeX, btnY, closeW, btnH,
                null, btnHover[BTN_CLOSE], DecoArt.POSTMARK_RED, alpha, false);

        GuiGeo xGeo = GuiGeo.begin(g);
        float ccx = closeX + closeW * 0.5f;
        float ccy = btnY + btnH * 0.5f;
        int xc = DecoArt.a(DecoArt.mix(DecoArt.INK_BRIGHT, 0xFFFF9A8E, btnHover[BTN_CLOSE]), alpha);
        float r = 2.7f;
        xGeo.line(ccx - r, ccy - r, ccx + r, ccy + r, 1.1f, xc);
        xGeo.line(ccx - r, ccy + r, ccx + r, ccy - r, 1.1f, xc);
        xGeo.end();
    }

    // ==================== 左栏：皮革护封插袋 + 探出式燕尾黄铜书签夹 ====================

    private void renderExpandFilterButton(GuiGraphics g, int mx, int my, float dt, float alpha) {
        if (alpha <= 0.01f || expandW <= 2) return;
        boolean live = interactive() && filterCollapse > 0.35f;
        boolean hov = live && inRect(mx, my, expandX, panelY, expandW, panelH);
        expandBtnHover = smooth(expandBtnHover, hov ? 1.0f : 0.0f, dt, 18.0f);
        DecoArt.drawCollapsedBookmarkPull(g, this.font, expandX, panelY, expandW, panelH,
                expandBtnHover, catalog.hasActiveFilters(), alpha);
    }

    private void renderFilterColumn(GuiGraphics g, int mx, int my, float delta, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        boolean live = interactive() && filterCollapse < 0.35f;

        DecoArt.drawLeatherSpinePocket(g, pocketX, panelY + 2, pocketW, panelH - 4, alpha);

        int pPad = compact ? 5 : 7;
        float headTextY = collapseBtnY + (collapseBtnH - 8) / 2.0f;
        boolean canReset = catalog.hasActiveFilters();
        int titleX = pocketX + pPad + (compact ? 6 : 10);
        int rightBound = canReset ? resetX - 3 : (collapseBtnW > 0 ? collapseBtnX - 3 : pocketX + pocketW - pPad);
        int headMaxW = Math.max(18, rightBound - titleX);
        Component colTitle = TicketArt.fit(this.font,
                Component.translatable("screen.habitrain_core.role_archive.col_filters"), headMaxW);
        DecoArt.text(g, this.font, colTitle, titleX, headTextY + 1.0f,
                DecoArt.a(DecoArt.BRASS_HI, alpha), false);

        resetHover = smooth(resetHover, live && canReset && inRect(mx, my, resetX, resetY, resetW, resetH) ? 1.0f : 0.0f, dt, 18.0f);
        if (canReset) {
            DecoArt.drawBrassPlateButton(g, this.font, resetX, resetY, resetW, resetH,
                    Component.translatable("screen.habitrain_core.role_archive.reset"),
                    resetHover, DecoArt.POSTMARK_RED, alpha, false);
        }
        collapseBtnHover = smooth(collapseBtnHover,
                live && collapseBtnW > 0 && inRect(mx, my, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH) ? 1.0f : 0.0f,
                dt, 18.0f);
        if (collapseBtnW > 0) {
            DecoArt.drawBrassPlateButton(g, this.font, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH,
                    null, collapseBtnHover, DecoArt.BRASS_BRIGHT, alpha, false);
            GuiGeo cGeo = GuiGeo.begin(g);
            float ccx = collapseBtnX + collapseBtnW * 0.5f;
            float ccy = collapseBtnY + collapseBtnH * 0.5f;
            int cc = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.BRASS_HI, collapseBtnHover), alpha);
            cGeo.line(ccx + 1.4f, ccy - 2.3f, ccx - 1.4f, ccy, 1.0f, cc);
            cGeo.line(ccx + 1.4f, ccy + 2.3f, ccx - 1.4f, ccy, 1.0f, cc);
            cGeo.end();
        }

        boolean focused = searchBox != null && searchBox.isFocused();
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchFocusAnim = smooth(searchFocusAnim, focused ? 1.0f : 0.0f, dt, 16.0f);

        GuiGeo sGeo = GuiGeo.begin(g);
        int rim = emptySearch ? DecoArt.POSTMARK_RED
                : DecoArt.mix(DecoArt.BRASS_DARK, DecoArt.BRASS_HI, 0.35f + 0.65f * searchFocusAnim);
        sGeo.rect(searchX, searchY, searchX + searchW, searchY + searchH, DecoArt.a(0xFF091020, 0.92f * alpha));
        sGeo.rectOutline(searchX, searchY, searchX + searchW, searchY + searchH, 0.8f, DecoArt.a(rim, 0.92f * alpha));
        float gx = searchX + 6.5f;
        float gy = searchY + searchH * 0.5f - 0.5f;
        int gcol = DecoArt.a(focused ? DecoArt.BRASS_HI : DecoArt.BRASS_MID, 0.92f * alpha);
        sGeo.ring(gx, gy, 2.0f, 2.9f, gcol);
        sGeo.line(gx + 2.0f, gy + 2.0f, gx + 4.3f, gy + 4.3f, 0.95f, gcol);

        if (!catalog.searchQuery().isEmpty()) {
            boolean hc = live && inRect(mx, my, clearX, clearY, clearSize, clearSize);
            float ccx = clearX + clearSize * 0.5f;
            float ccy = clearY + clearSize * 0.5f;
            int cc = DecoArt.a(hc ? 0xFFFF9A8E : DecoArt.INK_MUTED, alpha);
            sGeo.line(ccx - 2.2f, ccy - 2.2f, ccx + 2.2f, ccy + 2.2f, 1.0f, cc);
            sGeo.line(ccx - 2.2f, ccy + 2.2f, ccx + 2.2f, ccy - 2.2f, 1.0f, cc);
        }
        sGeo.end();

        if (searchBox != null && alpha > 0.45f) {
            searchBox.render(g, mx, my, delta);
        }

        renderModeMatrix(g, mx, my, dt, alpha);

        Component catHeader = Component.translatable("screen.habitrain_core.role_archive.col_categories");
        DecoArt.text(g, this.font, catHeader, pocketX + pPad + 1, catSubLabelY,
                DecoArt.a(DecoArt.INK_MUTED, 0.94f * alpha), false);
        int chW = this.font.width(catHeader);
        GuiGeo div = GuiGeo.begin(g);
        DecoArt.brassRule(div, pocketX + pPad + chW + 5.0f, pocketX + pocketW - pPad,
                catSubLabelY + 4.2f, DecoArt.BRASS_MID, 0.68f * alpha, false);
        div.end();

        renderCategoryBookmarks(g, mx, my, dt, alpha);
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

            int bgTop = act ? DecoArt.mix(0xFF263B63, m.color, 0.36f)
                    : DecoArt.mix(0xFF101C33, 0xFF1D2F52, hv);
            int bgBot = act ? DecoArt.mix(0xFF15233E, m.color, 0.18f) : 0xFF0A1324;
            int rim = act ? DecoArt.BRASS_HI : DecoArt.mix(DecoArt.BRASS_DARK, DecoArt.BRASS_BRIGHT, hv);

            geo.rectV(rx, ry, rx + rw, ry + rh, DecoArt.a(bgTop, 0.95f * alpha), DecoArt.a(bgBot, 0.95f * alpha));
            geo.rectOutline(rx, ry, rx + rw, ry + rh, act ? 0.85f : 0.65f, DecoArt.a(rim, (act ? 0.95f : 0.68f + 0.25f * hv) * alpha));
            float dotX = rx + 4.8f;
            float dotY = ry + rh * 0.5f;
            geo.diamond(dotX, dotY, 1.8f, 1.8f, DecoArt.a(act ? DecoArt.BRASS_HI : m.color, (act ? 1.0f : 0.72f) * alpha));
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
            int col = act ? DecoArt.BRASS_HI : DecoArt.mix(DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, modeHover[ord]);
            Component fitted = TicketArt.fit(this.font, label, Math.max(12, rw - 11));
            DecoArt.centered(g, this.font, fitted, rx + 3.5f + (rw - 3.5f) * 0.5f,
                    ry + (rh - 8) / 2.0f, DecoArt.a(col, alpha), false);
        }
    }

    private void renderCategoryBookmarks(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        int stride = catRowH + catGap;
        int active = catalog.categoryIndex();
        boolean live = interactive();
        float countScale = TicketArt.crispAscii(0.6f);

        // 左缘多留 9px Scissor 空间，使选中行的午夜蓝罗纹燕尾丝带完整探出至胡桃木桌面上！
        scissor(g, Math.max(0, catListX - 9), catListY - 2, catListX + catListW + 2, catListY + catListH + 2);
        try {
            GuiGeo bg = GuiGeo.begin(g);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                boolean act = i == active;
                boolean hov = live && mx >= catListX - 6 && mx < catListX + catListW
                        && my >= Math.max(catListY, ry) && my < Math.min(catListY + catListH, ry + catRowH);
                catHover[i] = smooth(catHover[i], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
                RoleArchiveCatalog.Category cat = cats.get(i);

                DecoArt.drawBrassBookmarkRow(bg, catListX, ry, catListW, catRowH,
                        i, act, catHover[i], cat.accentColor(), alpha);
            }

            float tabW = Math.min(25.0f, catListW * 0.24f);
            float iconCx = catListX + tabW + (compact ? 9.5f : 12.0f);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                RoleArchiveCatalog.Category cat = cats.get(i);
                if (RoleArchiveCatalog.categorySprite(cat.id()) != null) continue;
                boolean act = i == active;
                int gCol = act ? DecoArt.BRASS_HI : DecoArt.mix(DecoArt.INK_MUTED, DecoArt.BRASS_BRIGHT, catHover[i]);
                DecoArt.categoryGlyph(bg, cat.id(), iconCx, ry + catRowH * 0.5f,
                        compact ? 3.2f : 3.8f, DecoArt.a(gCol, alpha));
            }
            bg.end();

            float spriteH = compact ? 11.0f : 13.0f;
            int textLeft = Math.round(iconCx + (compact ? 8.0f : 9.5f));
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
                            alpha * (act ? 1.0f : 0.78f + 0.22f * hv));
                }

                int count = catalog.countForCategory(cat);
                Component countComp = DecoArt.oswald(String.valueOf(count));
                float countW = this.font.width(countComp) * countScale;
                float countX = catListX + catListW - 6.5f - countW;
                int availW = Math.max(16, Math.round(countX) - textLeft - 3);

                Component label = TicketArt.fit(this.font, Component.translatable(cat.labelKey()), availW);
                int labelCol = act ? DecoArt.BRASS_HI
                        : DecoArt.mix(count == 0 ? DecoArt.INK_FAINT : DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv);
                float ty = ry + (catRowH - 8) / 2.0f;
                DecoArt.text(g, this.font, label, textLeft, ty, DecoArt.a(labelCol, alpha), false);

                int countCol = count == 0 ? DecoArt.INK_FAINT : (act ? DecoArt.BRASS_HI : DecoArt.INK_MUTED);
                DecoArt.scaled(g, this.font, countComp, countX, ty + 1.0f, countScale, DecoArt.a(countCol, alpha), false);
            }
        } finally {
            endScissor(g);
        }

        int totalH = Math.max(1, n * stride - catGap);
        renderScrollbar(g, catSbX, catListY, catListH, catScroll, maxCatScroll, totalH,
                mx, my, draggingCatSb, alpha, false);
    }

    // ==================== 中栏：打孔防伪窄条车票堆叠 + 底部皮革插兜 ====================

    private void renderRosterColumn(GuiGraphics g, int mx, int my, long now,
                                    float dt, float alpha, float compressRatio) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();
        int rPad = compressRatio > 0.5f ? Math.max(4, pad - 1) : pad;

        GuiGeo headGeo = GuiGeo.begin(g);
        DecoArt.brassRule(headGeo, rosterX + rPad, rosterX + rosterW - rPad,
                panelY + pad + colHeadH + 1.2f, DecoArt.BRASS_MID, 0.72f * alpha, true);
        headGeo.end();

        int countNum = Math.max(0, Math.round(displayCount));
        Component countLabel = rosterW < 118
                ? DecoArt.oswald(String.valueOf(countNum))
                : Component.translatable("screen.habitrain_core.role_archive.count_unit", countNum);
        int badgeW = this.font.width(countLabel) + 8;
        int badgeX = rosterX + rosterW - rPad - badgeW;
        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f + 1.0f;

        Component rosterHeading = catalog.categoryIndex() == 0
                ? Component.translatable("screen.habitrain_core.role_archive.col_roster")
                : Component.translatable(catalog.currentCategory().labelKey());
        int headMaxW = Math.max(18, badgeX - 4 - (rosterX + rPad + 2));
        DecoArt.text(g, this.font, TicketArt.fit(this.font, rosterHeading, headMaxW),
                rosterX + rPad + 2, headTextY, DecoArt.a(DecoArt.BRASS_HI, alpha), false);
        DecoArt.text(g, this.font, countLabel, badgeX + 4, headTextY,
                DecoArt.a(DecoArt.INK_SOFT, 0.92f * alpha), false);

        List<Object> entries = catalog.filteredEntries();
        int stride = cardH + cardGap;
        int selIdx = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
        int first = Math.max(0, (int) (listScroll / stride) - 1);
        int last = Math.min(entries.size() - 1, (int) ((listScroll + listH) / stride) + 1);
        long sinceChange = now - listChangedAtMs;
        int pocketTopCutoff = panelY + panelH - 5 - pocketLipH;

        scissor(g, listX - 2, listY - 1, listX + listW + 4, listY + listH);
        try {
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                boolean selected = i == selIdx;
                boolean hov = live && mx >= listX && mx < listX + listW
                        && my >= Math.max(listY, y) && my < Math.min(pocketTopCutoff, y + cardH);
                float hv = cardHover.getOrDefault(entry, 0.0f);
                hv = smooth(hv, hov && !selected ? 1.0f : 0.0f, dt, 18.0f);
                cardHover.put(entry, hv);

                float in = cardIntro(sinceChange, i - first);
                float pullX = selected ? 2.0f : hv * 1.2f;
                float x = listX + (1.0f - in) * -6.0f + pullX;

                DecoArt.drawRosterTicket(g, this.font, entry, i, x, y, listW - 2.0f, cardH,
                        selected, hv, compressRatio, alpha * in, lightweight);
            }
        } finally {
            endScissor(g);
        }

        // 底部阶梯斜口缝线皮革插兜唇边直接盖在车票流下沿之上，形成车票插入皮革袋的真实层次！
        DecoArt.drawTicketPocketLip(g, rosterX + 2, panelY + panelH - 5, rosterW - 4 - SCROLL_W - 2, pocketLipH, alpha);

        if (entries.isEmpty()) {
            int cx = listX + listW / 2;
            int cy = listY + listH / 2 - 20;
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty"),
                    cx, cy + 4, DecoArt.a(0xFFFFA598, alpha), false);
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty.2"),
                    cx, cy + 16, DecoArt.a(DecoArt.INK_MUTED, alpha), false);

            boolean canReset = catalog.hasActiveFilters();
            emptyResetHover = smooth(emptyResetHover,
                    live && canReset && inRect(mx, my, emptyResetX, emptyResetY, emptyResetW, emptyResetH) ? 1.0f : 0.0f,
                    dt, 18.0f);
            if (canReset) {
                DecoArt.drawBrassPlateButton(g, this.font, emptyResetX, emptyResetY, emptyResetW, emptyResetH,
                        Component.translatable("screen.habitrain_core.role_archive.reset"),
                        emptyResetHover, DecoArt.BRASS_BRIGHT, alpha, false);
            }
        }

        int totalH = Math.max(1, entries.size() * stride - cardGap + pocketLipH);
        renderScrollbar(g, listSbX, listY, listH - 4, listScroll, maxListScroll, totalH,
                mx, my, draggingListSb, alpha, false);
    }

    private float cardIntro(long sinceChange, int visibleIndex) {
        if (!animated() || sinceChange >= 260L) return 1.0f;
        int k = Mth.clamp(visibleIndex, 0, 10);
        return DecoArt.easeOutCubic(DecoArt.window(sinceChange, k * 14L, 200L));
    }

    // ==================== 右栏：叠层象牙档案纸 + 纸纤维着色器 + 黄铜大夹扣 + 邮票与邮戳 ====================

    private void renderDetailColumn(GuiGraphics g, int mx, int my, long now, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;

        DecoArt.drawDossierBackingStack(g, sheetX, sheetY, sheetW, sheetH, alpha);

        long sinceSwitch = selectedAtMs < 0L ? 10_000L : Math.max(0L, now - selectedAtMs);
        boolean switching = animated() && sinceSwitch < SHEET_SWITCH_MS;
        float switchT = switching ? DecoArt.easeOutCubic(sinceSwitch / (float) SHEET_SWITCH_MS) : 1.0f;
        float rem = 1.0f - switchT;

        ShaderInstance paperShader = (!lightweight && closingAtMs < 0L && filterAnim <= 0.01f && offX == 0 && offY == 0)
                ? TicketShaders.paper()
                : null;

        boolean usedCanvas = false;
        if (paperShader != null) {
            try {
                dossierCanvas.begin(g);
                renderDossierSheetFace(g, detailTarget, mx, my, now, dt, 1.0f);
                dossierCanvas.end(g);
                usedCanvas = dossierCanvas.ready() && dossierCanvas.textureId() != 0;
            } catch (Throwable ignored) {
                usedCanvas = false;
            }
        }

        if (usedCanvas) {
            float cx = sheetX + sheetW * 0.5f + rem * 6.0f;
            float cy = sheetY + sheetH * 0.5f + rem * 1.2f;
            PaperSheet.Pose pose = switching
                    ? new PaperSheet.Pose(cx, cy, 1.0f, 0.0f, -0.025f * rem, 0.02f * rem,
                    0.12f, 0.028f * rem, 0.045f * rem, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)
                    : PaperSheet.Pose.rest(sheetX + sheetW * 0.5f, sheetY + sheetH * 0.5f);

            int seed = RoleArchiveCatalog.entrySeed(detailTarget);
            dossierSheet.layout(this.width, this.height, sheetX, sheetY, sheetW, sheetH, pose, null, seed);

            paperShader.safeGetUniform("TicketRect").set(
                    PaperCanvas.u(sheetX), PaperCanvas.v(sheetY),
                    PaperCanvas.u(sheetX + sheetW), PaperCanvas.v(sheetY + sheetH));
            paperShader.safeGetUniform("TicketSize").set((float) sheetW, (float) sheetH);
            paperShader.safeGetUniform("Time").set(0.0f);
            paperShader.safeGetUniform("Age").set(0.075f);
            paperShader.safeGetUniform("Burn").set(0.0f);
            paperShader.safeGetUniform("Front").set(2.0f);
            paperShader.safeGetUniform("Seed").set((Math.abs(seed) % 997) * 0.013f);
            paperShader.safeGetUniform("Tear").set(1.0f, 0.0f, 0.0f, 0.0f);
            paperShader.safeGetUniform("Smolder").set(0.0f);
            paperShader.safeGetUniform("Lamp").set(0.14f, 0.08f, 0.36f, 0.14f);
            paperShader.safeGetUniform("Exposure").set(1.02f);

            dossierSheet.draw(g, dossierCanvas.textureId(), paperShader, alpha);
        } else {
            int slideDx = Math.round(rem * 6.0f);
            pushOffset(g, slideDx, 0);
            try {
                renderDossierSheetFace(g, detailTarget, mx - slideDx, my, now, dt, alpha);
            } finally {
                popOffset(g, slideDx, 0);
            }
        }

        // 顶部正中央五阶梯放射折扇古董黄铜大夹扣压在档案纸最顶层（高出皮革封套上沿，1:1 复刻概念图）
        float clampW = Mth.clamp(sheetW * 0.32f, 68.0f, 128.0f);
        DecoArt.drawBrassClipboardClamp(g, sheetX + sheetW * 0.5f, sheetY, clampW, alpha);
    }

    private void renderDossierSheetFace(GuiGraphics g, @Nullable Object detailTarget,
                                        int mx, int my, long now, float dt, float alpha) {
        int seed = RoleArchiveCatalog.entrySeed(detailTarget);
        DecoArt.drawDossierMainSheet(g, sheetX, sheetY, sheetW, sheetH, seed, alpha, lightweight);

        if (detailTarget == null) {
            Component emptyMsg = Component.translatable("screen.habitrain_core.role_archive.empty_dossier");
            DecoArt.drawAngledStatusStamp(g, this.font, sheetX + sheetW * 0.5f, sheetY + sheetH * 0.48f,
                    emptyMsg, "NO DOSSIER RECORD", -8.0f, 1.0f, DecoArt.POSTMARK_RED, alpha * 0.8f, 17);
            return;
        }

        renderHero(g, detailTarget, mx, my, now, dt, alpha);
        renderTabStrip(g, mx, my, dt, alpha);
        renderWell(g, mx, my, now, alpha);
    }

    private void renderHero(GuiGraphics g, Object target, int mx, int my, long now, float dt, float alpha) {
        shopChipW = 0;
        shopChipH = 0;
        boolean anim = animated();
        long sinceSel = selectedAtMs < 0L ? 10_000L : Math.max(0L, now - selectedAtMs);
        float slam = anim ? DecoArt.window(sinceSel, 35L, STAMP_SLAM_MS) : 1.0f;

        boolean disabled = RoleArchiveCatalog.isDisabled(target);
        int wax = RoleArchiveCatalog.waxColorOnPaper(target);
        int seed = RoleArchiveCatalog.entrySeed(target);

        // 1) 右上角半透明朱红双圈圆形铁路波浪邮戳（完整露出，不被矩形状态印章遮挡！）
        float postR = compact ? 12.5f : 17.5f;
        float postCx = heroX + heroW - postR - (compact ? 3.0f : 5.0f);
        float postCy = heroY + postR + (compact ? 1.5f : 2.5f);
        DecoArt.drawCircularPostmark(g, postCx, postCy, postR, slam, alpha, seed);

        // 2) 左侧齿孔邮票角色肖像框（承载标志性代表道具 + 右下角阵营火漆漆印）
        float stampH = heroH - 4.0f;
        float stampW = Math.round(stampH * 0.86f);
        float stampX = heroX + 2.0f;
        float stampY = heroY + (heroH - stampH) * 0.5f;
        DecoArt.drawRolePostageStamp(g, this.font, target, stampX, stampY, stampW, stampH, alpha, lightweight);

        // 3) 中部深棕油墨乘员卷宗抬头
        float tx = stampX + stampW + (compact ? 9.0f : 13.0f);
        float rightEdge = heroX + heroW - 4.0f;
        float postLeftEdge = postCx - postR * 2.95f;
        float titleRightBound = Math.max(tx + 44.0f, postLeftEdge - 6.0f);

        String id = RoleArchiveCatalog.safeIdentifierString(target);
        String serialLine = "DOSSIER " + RoleArchiveCatalog.serialCode(id)
                + "  \u00B7  " + RoleArchiveCatalog.factionEnglishCode(target)
                + (compact ? "" : "  \u00B7  " + id);
        float codeScale = TicketArt.crispAscii(0.52f);
        Component codeComp = TicketArt.fit(this.font, DecoArt.oswald(serialLine), (titleRightBound - tx) / codeScale);
        DecoArt.scaled(g, this.font, codeComp, tx, heroY + (compact ? 2.5f : 4.5f), codeScale,
                DecoArt.a(DecoArt.PAPER_INK_MUTED, alpha), false);

        Component rawName = RoleUtils.getRoleOrModifierOrItemName(target);
        Component cleanName = Component.literal(rawName.getString()).withStyle(ChatFormatting.BOLD);
        float availTitleW = Math.max(40.0f, titleRightBound - tx);
        float nameScale = 1.0f;
        if (!compact) {
            float big = TicketArt.crisp(1.75f);
            float mid = TicketArt.crisp(1.40f);
            if (this.font.width(cleanName) * big <= availTitleW) nameScale = big;
            else if (this.font.width(cleanName) * mid <= availTitleW) nameScale = mid;
        }
        float nameY = compact ? heroY + 11.5f : heroY + 14.5f + (1.75f - Math.min(1.75f, nameScale)) * 3.0f;
        Component fittedName = nameScale > 1.0f ? cleanName : TicketArt.fit(this.font, cleanName, availTitleW);
        DecoArt.scaled(g, this.font, fittedName, tx, nameY, nameScale,
                DecoArt.a(DecoArt.PAPER_INK_TITLE, alpha), false);
        float drawnNameEnd = tx + this.font.width(fittedName) * nameScale;

        // 4) 名称下方 1px 古董铜细分割线 + 台账印签行
        float ruleY = heroY + heroH - (compact ? 13.5f : 16.5f);
        GuiGeo ruleGeo = GuiGeo.begin(g);
        ruleGeo.line(tx, ruleY, rightEdge - 2.0f, ruleY, 0.65f, DecoArt.a(DecoArt.PAPER_RULE, 0.75f * alpha));
        ruleGeo.diamond(tx + 1.5f, ruleY, 1.5f, 1.5f, DecoArt.a(wax, 0.9f * alpha));
        ruleGeo.end();

        Component factionComp = RoleArchiveCatalog.factionLabel(target);
        String factionPlain = factionComp.getString().isEmpty()
                ? RoleUtils.getRoleOrModifierOrItemTypeName(target).getString()
                : factionComp.getString();
        float metaY = ruleY + (compact ? 2.5f : 4.0f);
        float metaScale = TicketArt.crisp(0.82f);
        float cursorX = tx;

        Component facTag = Component.literal("\u25C6 " + factionPlain).withStyle(ChatFormatting.BOLD);
        DecoArt.scaled(g, this.font, facTag, cursorX, metaY, metaScale, DecoArt.a(wax, alpha), false);
        cursorX += this.font.width(facTag) * metaScale + 9.0f;

        if (target instanceof SRERole role) {
            boolean rnd = role.canBeRandomedDefination();
            Component rndText = Component.translatable(rnd
                    ? "screen.habitrain_core.role_archive.stub_random_yes"
                    : "screen.habitrain_core.role_archive.stub_random_no");
            DecoArt.scaled(g, this.font, rndText, cursorX, metaY, metaScale,
                    DecoArt.a(rnd ? DecoArt.PAPER_INK_SEPIA : DecoArt.STAMP_STEEL, alpha), false);
            cursorX += this.font.width(rndText) * metaScale + 9.0f;

            int shopCount = LimitedInventoryScreen.getRoleShopEntries(role).size();
            if (shopCount > 0 && shopTabIndex >= 0) {
                Component shopLabel = Component.translatable("screen.habitrain_core.role_archive.stub_shop", shopCount);
                int swChip = Math.round(this.font.width(shopLabel) * metaScale) + 12;
                int chipH = compact ? 10 : 12;
                int chipY = Math.round(metaY - 1.5f);
                if (cursorX + swChip <= rightEdge) {
                    int chipX = Math.round(cursorX);
                    boolean canJump = interactive() && activeTabIndex != shopTabIndex;
                    boolean hovShop = canJump && inRect(mx, my, chipX, chipY, swChip, chipH);
                    shopChipHover = smooth(shopChipHover, hovShop ? 1.0f : 0.0f, dt, 18.0f);
                    shopChipX = chipX;
                    shopChipY = chipY;
                    shopChipW = swChip;
                    shopChipH = chipH;

                    // 暖黄铜双线补给票签（彻底消除冷灰底色）
                    GuiGeo cg = GuiGeo.begin(g);
                    cg.rectV(chipX, chipY, chipX + swChip, chipY + chipH,
                            DecoArt.a(DecoArt.mix(DecoArt.PAPER_CARD_TOP, 0xFFFFFBF0, shopChipHover), alpha),
                            DecoArt.a(DecoArt.mix(0xFFE7D6B1, 0xFFF3E4C2, shopChipHover), alpha));
                    cg.rectOutline(chipX, chipY, chipX + swChip, chipY + chipH, 0.7f,
                            DecoArt.a(DecoArt.mix(DecoArt.PAPER_RULE, DecoArt.BRASS_DARK, shopChipHover), 0.92f * alpha));
                    cg.disc(chipX, chipY + chipH * 0.5f, 1.3f, DecoArt.a(DecoArt.PAPER_CREAM, alpha));
                    cg.disc(chipX + swChip, chipY + chipH * 0.5f, 1.3f, DecoArt.a(DecoArt.PAPER_CREAM, alpha));
                    cg.end();
                    DecoArt.scaled(g, this.font, shopLabel, chipX + 6.0f, metaY, metaScale,
                            DecoArt.a(DecoArt.PAPER_INK_TITLE, alpha), false);
                }
            }

            // 5) 斜盖物理油墨业务印章：错位排布在圆形波浪邮戳左下方空白区，使圆戳波浪与方印双双清晰可读！
            float stampCx = Math.max(drawnNameEnd + 46.0f, postLeftEdge - 28.0f);
            stampCx = Math.min(stampCx, rightEdge - 46.0f);
            float stampCy = heroY + (compact ? 22.0f : 25.0f);
            if (disabled) {
                DecoArt.drawAngledStatusStamp(g, this.font, stampCx, stampCy,
                        Component.translatable("screen.habitrain_core.role_archive.stamp_suspended"),
                        "SUSPENDED", -9.5f, slam, DecoArt.POSTMARK_RED, alpha, seed);
            } else if (!rnd && !compact) {
                DecoArt.drawAngledStatusStamp(g, this.font, stampCx, stampCy,
                        Component.translatable("screen.habitrain_core.role_archive.stamp_restricted"),
                        "SPECIAL DUTY", -6.5f, slam, DecoArt.STAMP_STEEL, alpha * 0.90f, seed + 7);
            }
        } else if (disabled) {
            float stampCx = Math.min(Math.max(drawnNameEnd + 46.0f, postLeftEdge - 28.0f), rightEdge - 46.0f);
            DecoArt.drawAngledStatusStamp(g, this.font, stampCx, heroY + (compact ? 22.0f : 25.0f),
                    Component.translatable("screen.habitrain_core.role_archive.stamp_suspended"),
                    "SUSPENDED", -9.5f, slam, DecoArt.POSTMARK_RED, alpha, seed);
        }
    }

    private void renderTabStrip(GuiGraphics g, int mx, int my, float dt, float alpha) {
        int count = Math.min(detailTabs.size(), tabRectX.length);
        Arrays.fill(tabRectW, 0);
        if (count == 0) return;

        int innerX = tabX;
        int innerW = Math.max(20, tabW);
        int[] textWidths = new int[count];
        for (int i = 0; i < count; i++) {
            textWidths[i] = this.font.width(detailTabs.get(i).title());
        }
        int[] widths = solveTabWidths(textWidths, innerW, compact ? 10 : 14);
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
            tabUnderX = DecoArt.approach(tabUnderX, tabRectX[act], dt, 20.0f);
            tabUnderW = DecoArt.approach(tabUnderW, tabRectW[act], dt, 20.0f);
        }

        boolean live = interactive();
        int wax = detailTabs.get(act).accentColor();
        float baseLineY = tabY + tabH;

        GuiGeo dock = GuiGeo.begin(g);
        for (int i = 0; i < count; i++) {
            boolean active = i == act;
            boolean hov = live && inRect(mx, my, tabRectX[i], tabY, tabRectW[i], tabH);
            tabHover[i] = smooth(tabHover[i], hov && !active ? 1.0f : 0.0f, dt, 18.0f);
            if (active) continue;
            float tx0 = tabRectX[i] + 0.6f;
            float tw = Math.max(6.0f, tabRectW[i] - 1.2f);
            float ty0 = tabY + 2.0f - tabHover[i] * 0.8f;
            float[] poly = {tx0 + 2.0f, ty0, tx0 + tw - 2.0f, ty0, tx0 + tw, ty0 + 2.0f,
                    tx0 + tw, baseLineY, tx0, baseLineY, tx0, ty0 + 2.0f};
            int topCol = DecoArt.mix(0xFFE3D3B0, DecoArt.PAPER_CARD_TOP, tabHover[i] * 0.65f);
            dock.convexV(poly, ty0, baseLineY, DecoArt.a(topCol, 0.92f * alpha), DecoArt.a(0xFFD6C39C, 0.92f * alpha));
            dock.line(tx0 + 2.0f, ty0, tx0 + tw - 2.0f, ty0, 0.65f, DecoArt.a(DecoArt.PAPER_RULE, 0.72f * alpha));
            dock.line(tx0, ty0 + 2.0f, tx0, baseLineY, 0.6f, DecoArt.a(DecoArt.PAPER_RULE, 0.55f * alpha));
            dock.line(tx0 + tw, ty0 + 2.0f, tx0 + tw, baseLineY, 0.6f, DecoArt.a(DecoArt.PAPER_RULE, 0.55f * alpha));
        }

        float actX0 = tabRectX[act] + 0.5f;
        float actX1 = tabRectX[act] + tabRectW[act] - 0.5f;
        if (actX0 > tabX) {
            dock.line(tabX, baseLineY, actX0, baseLineY, 0.85f, DecoArt.a(DecoArt.PAPER_RULE, 0.90f * alpha));
        }
        if (actX1 < tabX + tabW) {
            dock.line(actX1, baseLineY, tabX + tabW, baseLineY, 0.85f, DecoArt.a(DecoArt.PAPER_RULE, 0.90f * alpha));
        }

        float[] actPoly = {actX0 + 2.2f, tabY, actX1 - 2.2f, tabY, actX1, tabY + 2.2f,
                actX1, baseLineY + 0.8f, actX0, baseLineY + 0.8f, actX0, tabY + 2.2f};
        dock.convexV(actPoly, tabY, baseLineY, DecoArt.a(DecoArt.PAPER_CARD_TOP, alpha), DecoArt.a(DecoArt.PAPER_CREAM, alpha));
        dock.line(actX0 + 2.2f, tabY, actX1 - 2.2f, tabY, 0.95f, DecoArt.a(DecoArt.PAPER_RULE, 0.95f * alpha));
        dock.rect(actX0 + 2.5f, tabY + 1.0f, actX1 - 2.5f, tabY + 2.3f, DecoArt.a(wax, 0.92f * alpha));
        dock.line(actX0, tabY + 2.2f, actX0, baseLineY, 0.85f, DecoArt.a(DecoArt.PAPER_RULE, 0.90f * alpha));
        dock.line(actX1, tabY + 2.2f, actX1, baseLineY, 0.85f, DecoArt.a(DecoArt.PAPER_RULE, 0.90f * alpha));
        dock.end();

        for (int i = 0; i < count; i++) {
            boolean active = i == act;
            Component raw = detailTabs.get(i).title();
            Component styled = active
                    ? Component.literal(raw.getString()).withStyle(ChatFormatting.BOLD)
                    : Component.literal(raw.getString());
            int col = active ? DecoArt.PAPER_INK_TITLE
                    : DecoArt.mix(DecoArt.PAPER_INK_SEPIA, DecoArt.PAPER_INK_TITLE, tabHover[i]);
            Component label = TicketArt.fit(this.font, styled, Math.max(10, tabRectW[i] - 4));
            DecoArt.centered(g, this.font, label, tabRectX[i] + tabRectW[i] * 0.5f,
                    tabY + (tabH - 8) / 2.0f + (active ? 0.5f : 1.5f), DecoArt.a(col, alpha), false);
        }
    }

    private void renderWell(GuiGraphics g, int mx, int my, long now, float alpha) {
        if (activeTabIndex < 0 || activeTabIndex >= detailTabs.size()) return;
        RoleArchiveTabs.Tab tab = detailTabs.get(activeTabIndex);
        recomputeDetailScrollBounds();

        scissor(g, contentX - 2, contentY, contentX + contentW + 3, contentY + contentH);
        try {
            tab.render(pageCtx(g, mx, my, alpha, now, interactive()));
            GuiGeo fade = GuiGeo.begin(g);
            if (detailScroll > 1.0f) {
                fade.rectV(contentX - 2, contentY, contentX + contentW + 2, contentY + 7,
                        DecoArt.a(DecoArt.PAPER_CREAM, 0.92f * alpha), DecoArt.a(DecoArt.PAPER_CREAM, 0.0f));
            }
            if (detailScroll < maxDetailScroll - 1.0f) {
                fade.rectV(contentX - 2, contentY + contentH - 8, contentX + contentW + 2, contentY + contentH,
                        DecoArt.a(DecoArt.PAPER_BOT, 0.0f), DecoArt.a(DecoArt.PAPER_BOT, 0.92f * alpha));
            }
            fade.end();
        } finally {
            endScissor(g);
        }
        renderScrollbar(g, detailSbX, contentY, contentH, detailScroll, maxDetailScroll,
                Math.max(1, tab.contentHeight()), mx, my, draggingDetailSb, alpha, true);
    }

    private RoleArchiveTabs.Ctx pageCtx(GuiGraphics g, int mx, int my, float alpha, long now, boolean live) {
        float revealMs = animated() ? (now - tabSwitchedAtMs) : 100000.0f;
        RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(contentX, contentY, contentW, contentH, detailScroll);
        return new RoleArchiveTabs.Ctx(g, this.font, this.minecraft, vp, mx, my, alpha, revealMs, !animated(), live);
    }

    private void renderScrollbar(GuiGraphics g, int x, int y, int h, float scroll, float maxScroll,
                                 int totalH, int mx, int my, boolean dragging, float alpha, boolean onPaper) {
        if (maxScroll <= 0.5f || alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);
        float cx = x + SCROLL_W * 0.5f;
        int trackCol = onPaper ? DecoArt.PAPER_RULE : DecoArt.BRASS_DARK;
        geo.rect(cx - 0.45f, y, cx + 0.45f, y + h, DecoArt.a(trackCol, 0.45f * alpha));

        float ratio = Math.min(1.0f, h / (float) Math.max(1, totalH));
        float thumbH = Math.max(SCROLL_MIN_THUMB, h * ratio);
        float thumbY = y + (h - thumbH) * Mth.clamp(scroll / maxScroll, 0.0f, 1.0f);
        boolean hl = dragging || (interactive() && mx >= x - 2 && mx <= x + SCROLL_W + 2
                && my >= thumbY && my <= thumbY + thumbH);

        int top = DecoArt.a(onPaper ? (hl ? DecoArt.BRASS_DARK : DecoArt.PAPER_INK_SEPIA)
                : (hl ? DecoArt.BRASS_HI : DecoArt.BRASS_BRIGHT), 0.92f * alpha);
        int bottom = DecoArt.a(onPaper ? DecoArt.PAPER_INK_TITLE : DecoArt.BRASS_MID, 0.90f * alpha);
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
        geo.diamond(cx - w * 0.5f - 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(DecoArt.BRASS_MID, 0.78f * alpha));
        geo.diamond(cx + w * 0.5f + 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(DecoArt.BRASS_MID, 0.78f * alpha));
        geo.end();
        DecoArt.centered(g, this.font, fitted, cx, y, DecoArt.a(DecoArt.INK_SOFT, 0.86f * alpha), false);
    }

    // ==================== 标签筛选公文抽屉（统一为象牙公文笺 + 黄铜边框） ====================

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
        Arrays.fill(fBtnHover, 0.0f);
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
        int oy = Math.round((1.0f - DecoArt.easeOutCubic(filterAnim)) * 10.0f);
        boolean live = filterOpen && closingAtMs < 0L;
        int mx = live ? mouseX : -10000;
        int my = live ? mouseY - oy : -10000;

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 300.0f);
        try {
            GuiGeo dim = GuiGeo.begin(g);
            dim.rect(0, 0, this.width, this.height, DecoArt.a(0xFF060403, 0.72f * p));
            dim.end();

            pushOffset(g, 0, oy);
            try {
                DecoArt.drawOpenLedger(g, fModalX - 4, fModalY - 4, fModalW + 8, fModalH + 8, -100, p, lightweight);
                DecoArt.drawDossierMainSheet(g, fModalX + 3, fModalY + 3, fModalW - 6, fModalH - 6, 91, p, lightweight);

                GuiGeo geo = GuiGeo.begin(g);
                DecoArt.brassRule(geo, fModalX + 12, fModalX + fModalW - 12, fModalY + 29.0f,
                        DecoArt.PAPER_RULE, 0.80f * p, true);
                geo.rect(fSearchX, fSearchY, fSearchX + fSearchW, fSearchY + fSearchH, DecoArt.a(DecoArt.PAPER_CARD_TOP, p));
                geo.rectOutline(fSearchX, fSearchY, fSearchX + fSearchW, fSearchY + fSearchH, 0.75f,
                        DecoArt.a(DecoArt.PAPER_RULE, 0.88f * p));
                float gx = fSearchX + 6.5f;
                float gy = fSearchY + fSearchH * 0.5f - 0.5f;
                geo.ring(gx, gy, 2.0f, 2.9f, DecoArt.a(DecoArt.PAPER_INK_SEPIA, p));
                geo.line(gx + 2.0f, gy + 2.0f, gx + 4.3f, gy + 4.3f, 0.95f, DecoArt.a(DecoArt.PAPER_INK_SEPIA, p));
                geo.end();

                Component title = Component.translatable("screen.filter_selection.title").copy().withStyle(ChatFormatting.BOLD);
                DecoArt.text(g, this.font, title, fModalX + 14.0f, fModalY + 13.0f,
                        DecoArt.a(DecoArt.PAPER_INK_TITLE, p), false);
                Component sel = Component.translatable("screen.habitrain_core.role_archive.filter_selected", draftFlags.size());
                DecoArt.text(g, this.font, sel, fModalX + fModalW - 14.0f - this.font.width(sel), fModalY + 13.0f,
                        DecoArt.a(DecoArt.POSTMARK_RED, p), false);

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
                        int bg = checked ? 0xFFE6D2A8 : (hover ? DecoArt.PAPER_CARD_TOP : DecoArt.PAPER_TINT);
                        int border = checked ? DecoArt.POSTMARK_RED : DecoArt.PAPER_RULE;
                        rows.rect(fListX + 1, ry, fListX + fListW - 9, ry + F_ROW_H, DecoArt.a(bg, (checked ? 0.92f : 0.65f) * p));
                        rows.rectOutline(fListX + 1, ry, fListX + fListW - 9, ry + F_ROW_H,
                                checked ? 0.85f : 0.6f, DecoArt.a(border, (checked ? 0.9f : 0.65f) * p));
                        float dx = fListX + 10.5f;
                        float dy = ry + F_ROW_H * 0.5f;
                        rows.rectOutline(dx - 3.2f, dy - 3.2f, dx + 3.2f, dy + 3.2f, 0.75f,
                                DecoArt.a(checked ? DecoArt.POSTMARK_RED : DecoArt.PAPER_INK_SEPIA, p));
                        if (checked) {
                            rows.diamond(dx, dy, 2.2f, 2.2f, DecoArt.a(DecoArt.POSTMARK_RED, p));
                        }
                    }
                    rows.end();

                    for (int i = 0; i < visibleFlagKeys.size(); i++) {
                        int ry = fListY + i * F_ROW_STRIDE - Math.round(filterScroll);
                        if (ry + F_ROW_H < fListY || ry > fListY + fListH) continue;
                        String key = visibleFlagKeys.get(i);
                        boolean checked = draftFlags.contains(key);
                        Component raw = allFlagOptions.getOrDefault(key, Component.literal(key));
                        Component label = RoleArchiveTabs.editorialInk(raw,
                                checked ? DecoArt.PAPER_INK_TITLE : DecoArt.PAPER_INK_BODY);
                        DecoArt.text(g, this.font, TicketArt.fit(this.font, label, fListW - 34),
                                fListX + 19, ry + 5, DecoArt.a(DecoArt.PAPER_INK_TITLE, p), false);
                    }
                } finally {
                    endScissor(g);
                }

                renderScrollbar(g, fListX + fListW - SCROLL_W - 2, fListY, fListH, filterScroll, filterMaxScroll,
                        Math.max(1, visibleFlagKeys.size() * F_ROW_STRIDE), live ? mouseX : -10000, my, false, p, true);

                int[] bx = {fBtnAllX, fBtnClearX, fBtnCancelX, fBtnApplyX};
                Component[] labels = {
                        Component.translatable("screen.filter_selection.select_all"),
                        Component.translatable("screen.filter_selection.deselect_all"),
                        Component.translatable("gui.cancel"),
                        Component.translatable("gui.done")
                };
                for (int i = 0; i < 4; i++) {
                    fBtnHover[i] = smooth(fBtnHover[i], inRect(mx, my, bx[i], fBtnY, fBtnW, fBtnH) ? 1.0f : 0.0f, dt, 18.0f);
                    DecoArt.drawBrassPlateButton(g, this.font, bx[i], fBtnY, fBtnW, fBtnH,
                            labels[i], fBtnHover[i], DecoArt.BRASS_BRIGHT, p, i == 3);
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

    // ==================== 交互输入（左书签 · 中车票 · 右卷宗 三栏独立响应） ====================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) return handleFilterClick(mx, my, button);
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = (int) mx;
        int y = (int) my;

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

        if (filterCollapse > 0.35f && inRect(x, y, expandX, panelY, expandW, panelH)) {
            expandFilterDrawer();
            return true;
        }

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
            if (inRect(x, y, catListX - 6, catListY, catListW + 6, catListH)) {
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

        if (catalog.filteredEntries().isEmpty() && catalog.hasActiveFilters()
                && inRect(x, y, emptyResetX, emptyResetY, emptyResetW, emptyResetH)) {
            resetAllFilters();
            return true;
        }
        int clickableListH = Math.max(24, listH - pocketLipH);
        if (inRect(x, y, listX, listY, listW, clickableListH)) {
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

        if (selectedEntry != null) {
            if (!keepThreeColumnsOpen() && inRect(x, y, detailX, panelY, detailW, panelH) && filterDrawerExpanded) {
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
            int totalH = Math.max(1, catalog.filteredEntries().size() * (cardH + cardGap) - cardGap + pocketLipH);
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
        if (filterCollapse < 0.35f && inRect(x, y, filterX - 6, panelY, filterW + 6, panelH)) {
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
        if (selectedEntry != null && inRect(x, y, detailX, panelY, detailW, panelH)) {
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
