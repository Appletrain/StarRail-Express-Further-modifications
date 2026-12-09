package com.habitrain.core.client.gui;

import com.mojang.math.Axis;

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
 * 午夜卧铺 · 列车长机密乘务卷宗（2D 虚拟桌面镜头平移 + 原位抽纸展开 + 一体化连续长卷与右侧立体书签 + 70% 鼠标跟随台灯与丁达尔浮尘重构版）。
 */
@Environment(EnvType.CLIENT)
public final class AppleRoleArchiveScreen extends Screen implements RoleIntroduceScreenRefreshAccess {

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final int MAX_BOOKMARKS = 16;
    private static final String MANIFEST_SUBTITLE = "STAR-NIGHT EXPRESS  \u00B7  CONDUCTOR CONFIDENTIAL DOSSIER";

    private static final long OPEN_MS = 280L;
    private static final long CLOSE_MS = 190L;
    static final long DOSSIER_UNFOLD_MS = 360L;
    static final float UNFOLD_STAGE1_END = 0.38f;
    private static final long STAMP_SLAM_MS = 220L;
    static final long EDGE_PEEK_DEBOUNCE_MS = 70L;
    private static final float CAMERA_PAN_RATE = 9.5f;

    static float conductorTicketOffsetPx(int slot, float maxShiftPx) {
        float[] pattern = {0.42f, -0.78f, -0.52f, 0.64f, -0.36f, -0.70f, 0.48f, -0.58f};
        float base = pattern[Math.floorMod(slot, pattern.length)];
        float jitter = (DecoArt.hash(slot * 19 + 7) - 0.5f) * 0.26f;
        return Mth.clamp(base + jitter, -1.0f, 1.0f) * maxShiftPx;
    }

    static float conductorTicketAngleDeg(int slot) {
        float[] angles = {-3.30f, -1.35f, -2.55f, 3.15f, -3.75f, -4.15f, 2.45f, -2.10f};
        float base = angles[Math.floorMod(slot, angles.length)];
        float jitter = (DecoArt.hash(slot * 37 + 11) - 0.5f) * 0.85f;
        return Mth.clamp(base + jitter, -5.2f, 5.2f);
    }

    private static final int BTN_BACK = 0;
    private static final int BTN_PERF = 1;
    private static final int BTN_CLOSE = 2;

    record ColumnsLayout(
            boolean compact,
            int stageX, int stageW, int colGap,
            int headerY, int headerH,
            int panelY, int panelH, int footerH,
            int peekLipW, int bookmarkOutW,
            int filterX, int filterW,
            int rosterX, int rosterW,
            int detailX, int detailW,
            float detailStagePanX
    ) {
    }

    record UnfoldPose(
            float x, float y, float w, float h,
            float angleDeg,
            float foldCrease,
            float contactShadow,
            float contentAlpha,
            boolean underSelectedTicket
    ) {
    }

    /**
     * 固定宽幅虚拟桌面三栏几何排布（整体视野微后拉至约 0.89x，左上角与 3D 黄铜台灯旋削底座保留 >= 20px 胡桃木桌面净空）。
     */
    static ColumnsLayout solveColumns(int screenW, int screenH) {
        boolean compact = screenH <= 275 || screenW <= 470;
        float photoScale = RoleArchiveBackdrop.photoScale(screenW, screenH);

        int stageX;
        int headerY;
        int headerH;
        int footerH;
        int panelY;
        int panelH;
        if (compact) {
            stageX = 10;
            headerY = 3;
            headerH = 17;
            footerH = 10;
            panelY = headerY + headerH + 4;
            panelH = Math.max(110, screenH - panelY - footerH - 3);
        } else {
            int lampRight = Math.round(ArchiveLamp.baseOuterRightScreenX(screenW, screenH));
            int lampBottom = Math.round(ArchiveLamp.baseOuterBottomScreenY(screenW, screenH));
            stageX = Math.max(lampRight + 22, Math.round(photoScale * 172.0f));
            headerY = Math.max(9, Math.round(screenH * 0.024f));
            headerH = 22;
            footerH = 16;
            int baseTop = headerY + headerH + 7;
            int fullAvailH = Math.max(120, screenH - baseTop - footerH - 3);
            // 整体台账高度微缩至约 0.89x，释放顶部与底部胡桃木桌面呼吸空间，并在任何平移态下与台灯底座保持 >=19px 垂直净空
            panelH = Math.max(115, Math.round(fullAvailH * 0.89f));
            panelY = Math.max(lampBottom + 19, baseTop + Math.round((fullAvailH - panelH) * 0.58f));
            int maxFitH = Math.max(115, screenH - panelY - footerH - 4);
            if (panelH > maxFitH) {
                panelH = maxFitH;
            }
        }

        int colGap = compact ? 5 : 9;
        int peekLipW = compact ? 14 : (screenW >= 800 ? 28 : 24);
        int bookmarkOutW = compact ? 28 : (screenW >= 800 ? 48 : 40);
        int rightDeskPad = compact ? 6 : Math.max(16, Math.round(photoScale * 40.0f));

        int filterW = Mth.clamp(Math.round(screenW * (compact ? 0.265f : 0.240f)), compact ? 104 : 148, 220);
        int rosterW = Mth.clamp(Math.round(screenW * (compact ? 0.270f : 0.252f)), compact ? 108 : 156, 236);

        int detailBudget = screenW - peekLipW - colGap * 2 - rosterW - bookmarkOutW - rightDeskPad;
        if (detailBudget < (compact ? 120 : 180)) {
            int deficit = (compact ? 120 : 180) - detailBudget;
            rosterW = Math.max(compact ? 96 : 136, rosterW - deficit);
            detailBudget = screenW - peekLipW - colGap * 2 - rosterW - bookmarkOutW - rightDeskPad;
        }
        int detailW = Mth.clamp(detailBudget, compact ? 118 : 180, 568);
        if (!compact && detailW <= rosterW) {
            detailW = rosterW + 24;
        }

        // 确保首次进入态 (cameraPanX = 0) 下左侧筛选栏与车票名录完整落于当前屏幕视野内
        int leftTwoEnd = stageX + filterW + colGap + rosterW;
        int maxLeftTwoEnd = screenW - (compact ? 14 : 36);
        if (leftTwoEnd > maxLeftTwoEnd) {
            float k = Math.max(0.65f, (maxLeftTwoEnd - stageX - colGap) / (float) Math.max(1, filterW + rosterW));
            filterW = Math.max(compact ? 96 : 128, Math.round(filterW * k));
            rosterW = Math.max(compact ? 100 : 138, Math.round(rosterW * k));
        }

        int filterX = stageX;
        int rosterX = filterX + filterW + colGap;
        int detailX = rosterX + rosterW + colGap;
        int stageW = (detailX + detailW) - stageX;
        float detailStagePanX = Math.max(0.0f, (filterX + filterW) - peekLipW);

        return new ColumnsLayout(compact, stageX, stageW, colGap, headerY, headerH,
                panelY, panelH, footerH, peekLipW, bookmarkOutW,
                filterX, filterW, rosterX, rosterW, detailX, detailW, detailStagePanX);
    }

    static ColumnsLayout solveColumns(int screenW, int screenH, float unusedFilterCollapse, float unusedSelectionExpand) {
        return solveColumns(screenW, screenH);
    }

    /**
     * 纯函数求解两段式「从原位车票下方水平右抽 -> 平移并展开铺平」360ms 动效姿态。
     */
    static UnfoldPose solveUnfoldPose(float progress01,
                                      float pullOriginX, float pullOriginY, float pullOriginAngle,
                                      float foldedW, float foldedH, float rosterRightX,
                                      float sheetX, float sheetY, float sheetW, float sheetH) {
        float t = DecoArt.clamp01(progress01);
        float stage1X = Math.max(pullOriginX + 20.0f, rosterRightX + 34.0f - foldedW);
        float stage1Y = pullOriginY;

        if (t <= UNFOLD_STAGE1_END) {
            float p1 = DecoArt.easeOutCubic(t / UNFOLD_STAGE1_END);
            float x = Mth.lerp(p1, pullOriginX + 4.0f, stage1X);
            float angle = pullOriginAngle * (1.0f - p1);
            float contactShadow = 0.32f + 0.68f * p1;
            return new UnfoldPose(x, stage1Y, foldedW, foldedH, angle, 1.0f, contactShadow, 0.0f, true);
        }

        float p2 = DecoArt.easeInOutQuart((t - UNFOLD_STAGE1_END) / (1.0f - UNFOLD_STAGE1_END));
        float x = Mth.lerp(p2, stage1X, sheetX);
        float y = Mth.lerp(p2, stage1Y, sheetY);
        float w = Mth.lerp(p2, foldedW, sheetW);
        float h = Mth.lerp(p2, foldedH, sheetH);
        float foldCrease = 1.0f - p2;
        float contactShadow = (1.0f - p2) * 0.85f;
        float contentAlpha = Mth.clamp((p2 - 0.24f) / 0.70f, 0.0f, 1.0f);
        return new UnfoldPose(x, y, w, h, 0.0f, foldCrease, contactShadow, contentAlpha, false);
    }

    /**
     * 纯函数根据长卷当前纵向滚动位置判定激活的右侧章节书签索引（Scroll-Spy）。
     */
    static int resolveScrollSpySection(float scrollY, float maxScrollY, int viewportH,
                                       int[] sectionAnchors, int count) {
        if (count <= 1 || sectionAnchors == null || sectionAnchors.length == 0) return 0;
        int safeCount = Math.min(count, sectionAnchors.length);
        float baseProbe = Math.min(72.0f, viewportH * 0.32f);
        float bottomBias = 0.0f;
        if (maxScrollY > 2.0f && scrollY > maxScrollY - 32.0f) {
            float tailT = Mth.clamp((scrollY - (maxScrollY - 32.0f)) / 32.0f, 0.0f, 1.0f);
            bottomBias = tailT * Math.max(0.0f, (viewportH - 12.0f) - baseProbe);
        }
        float probeY = Math.max(0.0f, scrollY) + baseProbe + bottomBias;
        int matched = 0;
        for (int i = 0; i < safeCount; i++) {
            if (sectionAnchors[i] <= probeY + 0.5f) {
                matched = i;
            } else {
                break;
            }
        }
        return matched;
    }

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

    /**
     * 判定首次打开档案界面时是否直接切入右侧详细介绍视角。
     * 对局运行中且本地玩家拥有已分配身份（或旁观时正在查看/附身的有职业目标玩家）并解析到有效条目时，
     * 直接聚焦右侧详情长卷；大厅、主菜单或无目标的无身份旁观者保持默认左侧筛选分类视角。
     */
    static boolean shouldStartInDetailStage(boolean gameRunning, boolean hasPlayerRole, boolean hasSelectedEntry) {
        return gameRunning && hasPlayerRole && hasSelectedEntry;
    }

    static @Nullable Object findMatchingEntry(@Nullable List<?> entries, @Nullable Object target) {
        if (entries == null || target == null) return null;
        for (Object entry : entries) {
            if (target.equals(entry)) {
                return entry;
            }
        }
        if (target instanceof SRERole targetRole) {
            for (Object entry : entries) {
                if (entry instanceof SRERole candidate && RoleUtils.compareRole(candidate, targetRole)) {
                    return entry;
                }
            }
        }
        return null;
    }

    private final @Nullable Screen parent;
    private final @Nullable SRERole inspectedTargetRole;
    private final RoleArchiveCatalog catalog = new RoleArchiveCatalog();
    private final RoleArchiveBackdrop backdrop = new RoleArchiveBackdrop();
    private final RoleArchiveEdgeFx edgeFx = new RoleArchiveEdgeFx();

    private @Nullable Object selectedEntry;
    private @Nullable Object displayedDetailEntry;

    // 2D 虚拟桌面连续水平镜头偏移系统（默认聚焦左栏 / 对局内有身份时直达右栏详情 -> 边角 70ms 防抖悬停微左拉窥视）
    private boolean hasEnteredDetailStage = false;
    private boolean initialStageResolved = false;
    private boolean edgePeekActive = false;
    private long edgeHoverSinceMs = -1L;
    private float cameraPanX = 0.0f;
    private float detailStagePanX = 0.0f;
    private float collapseBtnHover;

    private final List<RoleArchiveTabs.Tab> detailTabs = new ArrayList<>();
    private int activeTabIndex;
    private final int[] sectionAnchorY = new int[MAX_BOOKMARKS];
    private final int[] tabOffsetY = new int[MAX_BOOKMARKS];
    private int unifiedContentHeight;
    private int endMarkLocalY;
    private long anchorJumpLockUntilMs = -1L;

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
    private int currentAccent = DecoArt.BRASS_BRIGHT;
    private float displayCount = -1.0f;
    private float searchFocusAnim;
    private float backAnim;
    private float resetHover;
    private float emptyResetHover;
    private float shopChipHover;
    private float clampHover;
    private float stampHover;

    // 两段式原位抽纸 -> 向右展开铺平动效锚点（360ms）
    private long unfoldAtMs = -1L;
    private float pullOriginX;
    private float pullOriginY;
    private float pullOriginAngle;
    private int pullOriginSlot = -1;
    private boolean hadPreviousDossier;

    private float filterAnim;
    private final float[] catHover = new float[RoleArchiveCatalog.CATEGORIES.size()];
    private final float[] modeHover = new float[RoleArchiveCatalog.FilterMode.values().length];
    private final float[] bookmarkHover = new float[MAX_BOOKMARKS];
    private final float[] bookmarkActiveAnim = new float[MAX_BOOKMARKS];
    private int hoveredBookmarkIdx = -1;
    private final float[] btnHover = new float[3];
    private final float[] fBtnHover = new float[4];
    private final Map<Object, Float> cardHover = new HashMap<>();
    private final Map<Object, Float> cardSelectAnim = new HashMap<>();
    private boolean lightweight;
    private float motionScale = 1.0f;

    private float offX;
    private float offY;

    private EditBox searchBox;
    private boolean compact;
    private int stageX, stageW, colGap, headerY, headerH, footerH;
    private int panelY, panelH, pad, colHeadH;
    private int peekLipW, bookmarkOutW;
    private int filterX, filterW, rosterX, rosterW, detailX, detailW;

    private int tabProtrude;
    private int pocketX, pocketW;
    private int pocketLipH;
    private int sheetX, sheetY, sheetW, sheetH;

    // 左栏（固定宽幅桌面左翼）
    private int collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH;
    private int resetX, resetY, resetW, resetH;
    private int searchX, searchY, searchW, searchH, clearX, clearY, clearSize;
    private int modeAreaX, modeAreaY, modeAreaW, modeAreaH, modeRowH;
    private int catSubLabelY;
    private int catListX, catListY, catListW, catListH, catSbX, catRowH, catGap;

    // 中栏（固定顺序锯齿打孔车票名录）
    private int listX, listY, listW, listH, listSbX, cardH, cardGap;
    private int emptyResetX, emptyResetY, emptyResetW, emptyResetH;

    // 右栏（一体化连续滚动棉浆档案长卷 + 右侧边缘立体索引书签）
    private int heroW, heroH;
    private int shopChipLocalX, shopChipLocalY, shopChipW, shopChipH, shopTabIndex = -1;
    private int contentX, contentY, contentW, contentH, detailSbX;
    private int bookmarkStartY, bookmarkH, bookmarkGap, bookmarkBaseW;

    // 顶栏按钮（固定在屏幕空间右上角）
    private int backX, perfX, closeX, btnY, btnH, backW, perfW, closeW;

    private final int[] modeRectX = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectY = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectW = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectH = new int[RoleArchiveCatalog.FilterMode.values().length];

    // 多标签筛选台账弹窗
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
        SRERole spectatorRole = RoleArchiveSpectatorTarget.resolve(request);
        this.inspectedTargetRole = spectatorRole;
        if (spectatorRole != null) {
            catalog.setPinnedVisibleRole(spectatorRole);
            this.selectedEntry = catalog.normalizeEntry(spectatorRole);
            catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
        } else if (request != null) {
            if (request.initialRole() != null) {
                this.selectedEntry = catalog.normalizeEntry(request.initialRole());
            } else if (request.initialModifier() != null) {
                this.selectedEntry = request.initialModifier();
            }
            if (request.preferCurrentMode() && RoleArchiveCatalog.isGameRunning()) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.CURRENT);
            }
        }
        this.hasEnteredDetailStage = false;
        this.edgePeekActive = false;
    }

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

        SRERole liveRole = RoleArchiveCatalog.currentPlayerRole(this.minecraft);
        if (selectedEntry == null) {
            if (liveRole != null) {
                Object normLive = catalog.normalizeEntry(liveRole);
                Object matchedLive = findMatchingEntry(catalog.filteredEntries(), normLive);
                if (matchedLive != null) {
                    selectedEntry = matchedLive;
                }
            }
            if (selectedEntry == null && !catalog.filteredEntries().isEmpty()) {
                selectedEntry = pickFeaturedInitialEntry(catalog.filteredEntries());
            }
        }

        boolean matchedInspectedTarget = false;
        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            Object matched = findMatchingEntry(catalog.filteredEntries(), selectedEntry);
            if (matched == null && catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
                catalog.refresh(this.minecraft);
                matched = findMatchingEntry(catalog.filteredEntries(), selectedEntry);
            }
            if (matched != null) {
                selectedEntry = matched;
                matchedInspectedTarget = inspectedTargetRole != null;
            } else {
                selectedEntry = catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().getFirst();
            }
        }

        displayedDetailEntry = selectedEntry;
        if (selectedEntry != null) {
            cardSelectAnim.put(selectedEntry, 1.0f);
        }
        edgeFx.onEntryChanged(selectedEntry, Util.getMillis());

        computeLayout();
        if (!initialStageResolved) {
            initialStageResolved = true;
            boolean hasFocusedRole = liveRole != null || matchedInspectedTarget;
            if (shouldStartInDetailStage(RoleArchiveCatalog.isGameRunning(), hasFocusedRole, selectedEntry != null)) {
                this.hasEnteredDetailStage = true;
                this.edgePeekActive = false;
                this.edgeHoverSinceMs = -1L;
            }
        }
        // 首次打开：对局内有身份时直接定位右侧详细介绍 (cameraPanX = detailStagePanX)，否则停留在左侧筛选视角；窗口缩放保持当前机位
        cameraPanX = (!hasEnteredDetailStage || edgePeekActive || selectedEntry == null) ? 0.0f : detailStagePanX;

        initSearchBoxes();
        syncSearchBoxGeometry();

        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        rebuildTabs(Mth.clamp(activeTabIndex, 0, MAX_BOOKMARKS - 1), false);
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
    }

    /** 编程选择指定条目、滚动位置与镜头机位（供自动化实机采样与外部跳转复用）。 */
    void selectAndScrollForShowcase(@Nullable Object target, float extraScrollRows) {
        if (target == null) return;
        this.initialStageResolved = true;
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        selectEntry(target, false, false);
        this.unfoldAtMs = -1L;
        this.cameraPanX = this.detailStagePanX;
        scrollSelectedIntoView(true);
        if (Math.abs(extraScrollRows) > 0.01f) {
            listTargetScroll = Mth.clamp(listTargetScroll + extraScrollRows * (cardH + cardGap), 0.0f, maxListScroll);
            listScroll = listTargetScroll;
        }
    }

    void setFilterDrawerExpandedForShowcase(boolean expanded) {
        this.initialStageResolved = true;
        if (expanded) {
            this.edgePeekActive = true;
            this.cameraPanX = 0.0f;
        } else {
            this.hasEnteredDetailStage = true;
            this.edgePeekActive = false;
            this.cameraPanX = this.detailStagePanX;
        }
        syncSearchBoxGeometry();
    }

    private void enterDetailStage() {
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        this.edgeHoverSinceMs = -1L;
        if (searchBox != null && searchBox.isFocused()) {
            searchBox.setFocused(false);
            if (getFocused() == searchBox) {
                setFocused(null);
            }
        }
    }

    private void computeLayout() {
        ColumnsLayout cols = solveColumns(this.width, this.height);
        compact = cols.compact();
        stageX = cols.stageX();
        stageW = cols.stageW();
        colGap = cols.colGap();
        headerY = cols.headerY();
        headerH = cols.headerH();
        panelY = cols.panelY();
        panelH = cols.panelH();
        footerH = cols.footerH();
        peekLipW = cols.peekLipW();
        bookmarkOutW = cols.bookmarkOutW();
        filterX = cols.filterX();
        filterW = cols.filterW();
        rosterX = cols.rosterX();
        rosterW = cols.rosterW();
        detailX = cols.detailX();
        detailW = cols.detailW();
        detailStagePanX = cols.detailStagePanX();

        pad = compact ? 5 : 8;
        colHeadH = compact ? 13 : 16;

        // ---- 左栏：探出皮套左缘的燕尾黄铜书签耳片 + 皮革竖向护封插袋 ----
        tabProtrude = compact ? 10 : 18;
        pocketX = filterX + tabProtrude;
        pocketW = Math.max(64, filterW - tabProtrude);
        int pPad = compact ? 5 : 8;

        collapseBtnH = compact ? 11 : 12;
        collapseBtnW = selectedEntry != null ? (compact ? 13 : 15) : 0;
        collapseBtnX = pocketX + pocketW - pPad - collapseBtnW;
        collapseBtnY = panelY + pad + (colHeadH - collapseBtnH) / 2 + 5;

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
        int minCatH = compact ? 13 : 15;
        int maxCatH = compact ? 18 : 21;
        catRowH = Mth.clamp((catListH - (nCats - 1) * catGap) / nCats, minCatH, maxCatH);
        boolean catNeedsScroll = nCats * (catRowH + catGap) - catGap > catListH;
        catSbX = pocketX + pocketW - pPad - SCROLL_W;
        catListW = Math.max(50, filterW - pPad - (catNeedsScroll ? SCROLL_W + 3 : 0));

        // ---- 中栏：固定顺序锯齿打孔车票名录 + 底部 45 度阶梯车缝摩洛哥皮革插兜 ----
        listX = rosterX + pad;
        listY = panelY + pad + colHeadH + (compact ? 3 : 5);
        listW = Math.max(44, rosterW - pad * 2 - SCROLL_W - 4);
        cardH = Mth.clamp(Math.round(listW * 0.415f), compact ? 31 : 41, compact ? 42 : 55);
        cardGap = -Math.round(cardH * 0.255f);
        pocketLipH = Math.round(cardH * (compact ? 1.05f : 1.15f));
        listH = Math.max(40, panelY + panelH - 6 - listY);
        listSbX = rosterX + rosterW - pad - SCROLL_W + 1;

        emptyResetW = Math.min(listW - 4, this.font.width(resetLabel) + 18);
        emptyResetH = 15;
        emptyResetX = listX + (listW - emptyResetW) / 2;
        emptyResetY = listY + listH / 2 + 18;

        // ---- 右栏：一体化连续滚动棉浆档案长卷 + 右侧边缘纵向阶梯立体索引书签 ----
        int sheetMarginX = compact ? 5 : 9;
        int sheetMarginTop = compact ? 6 : 10;
        int sheetMarginBot = compact ? 6 : 10;
        sheetX = detailX + sheetMarginX;
        sheetY = panelY + sheetMarginTop;
        sheetW = Math.max(96, detailW - sheetMarginX * 2 - 4);
        sheetH = Math.max(88, panelH - sheetMarginTop - sheetMarginBot - 2);

        int innerMargin = compact ? 8 : 14;
        int clampClearance = compact ? 9 : 14;
        contentX = sheetX + innerMargin;
        contentY = sheetY + clampClearance;
        contentW = Math.max(52, sheetW - innerMargin * 2 - SCROLL_W - 4);
        contentH = Math.max(36, sheetY + sheetH - (compact ? 8 : 13) - contentY);
        detailSbX = sheetX + sheetW - innerMargin - SCROLL_W + 1;

        heroW = contentW;
        heroH = compact ? 44 : 58;
        shopChipW = 0;
        shopChipH = 0;

        bookmarkBaseW = Math.max(24, bookmarkOutW - (compact ? 3 : 5));
        bookmarkStartY = sheetY + (compact ? 12 : 18);
        bookmarkGap = compact ? 3 : 4;
        bookmarkH = compact ? 15 : 20;

        // ---- 顶栏按钮（锁定屏幕右上角，不受 cameraPanX 影响） ----
        btnH = compact ? 15 : 16;
        btnY = headerY + (headerH - btnH) / 2;
        closeW = btnH;
        int rightScreenMargin = compact ? 8 : 18;
        closeX = this.width - rightScreenMargin - closeW;
        refreshHeaderButtonWidths();

        // ---- 标签筛选台账弹窗（锁定屏幕居中） ----
        fModalW = Math.min(this.width - 20, 348);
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
        boolean leftReadable = cameraPanX < Math.max(24.0f, detailStagePanX * 0.55f);
        searchBox.visible = leftReadable;
        searchBox.active = leftReadable;
        if (!leftReadable && searchBox.isFocused()) {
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
        perfW = Math.max(58, this.font.width(perfLabel) + 16);
        perfX = closeX - perfW - 5;
        Component backLabel = Component.translatable("screen.habitrain_core.role_archive.back",
                Math.max(1, catalog.historyDepth()));
        backW = Math.max(54, this.font.width(backLabel) + 16);
        backX = perfX - backW - 5;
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
    public void removed() {
        backdrop.close();
        super.removed();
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
        enterDetailStage();
        if (index == catalog.categoryIndex()) return;
        catalog.setCategoryIndex(index);
        scrollCategoryIntoView(false);
        applyListChange(false);
        backdrop.triggerCarriageShimmer();
        ArchiveSounds.category();
    }

    private void setMode(RoleArchiveCatalog.FilterMode mode) {
        if (mode == RoleArchiveCatalog.FilterMode.FILTER) {
            openFilterModal();
            return;
        }
        enterDetailStage();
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

    private float pocketBottomY() {
        return panelY + panelH - 5.5f;
    }

    private float pocketMouthLeftY() {
        return pocketBottomY() - pocketLipH * 0.80f + 1.0f;
    }

    private float clearCascadeHeight() {
        return Math.max(cardH, (pocketMouthLeftY() + 6.0f) - listY);
    }

    private int cascadeEntryCount(List<Object> entries) {
        return entries.size();
    }

    private int computeListScrollTotalHeight() {
        List<Object> entries = catalog.filteredEntries();
        int cascadeCount = cascadeEntryCount(entries);
        int stride = Math.max(1, cardH + cardGap);
        int pocketPad = Math.round(pocketLipH * 0.24f);
        return cascadeCount <= 0 ? 0 : ((cascadeCount - 1) * stride + cardH + pocketPad);
    }

    private int computeListScrollbarHeight() {
        return Math.max(24, Math.round(clearCascadeHeight()));
    }

    private void recomputeListScrollBounds() {
        int totalH = computeListScrollTotalHeight();
        float clearH = clearCascadeHeight();
        maxListScroll = Math.max(0.0f, totalH - clearH);
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, maxListScroll);
        listScroll = Mth.clamp(listScroll, 0.0f, maxListScroll);
    }

    private void recomputeDetailScrollBounds() {
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        if (detailTarget == null || detailTabs.isEmpty()) {
            unifiedContentHeight = 0;
            endMarkLocalY = 0;
            maxDetailScroll = 0.0f;
            detailTargetScroll = 0.0f;
            detailScroll = 0.0f;
            return;
        }
        int heroBlockSpan = heroH + (compact ? 7 : 11);
        int sectionGap = compact ? 11 : 16;
        int cursor = heroBlockSpan;
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        for (int i = 0; i < count; i++) {
            RoleArchiveTabs.Tab tab = detailTabs.get(i);
            tab.layout(this.font, contentW);
            tabOffsetY[i] = cursor;
            sectionAnchorY[i] = (i == 0) ? 0 : Math.max(0, cursor - 4);
            cursor += tab.contentHeight() + (i + 1 < count ? sectionGap : 0);
        }
        endMarkLocalY = cursor + (compact ? 8 : 12);
        unifiedContentHeight = endMarkLocalY + (compact ? 10 : 16);
        maxDetailScroll = Math.max(0.0f, unifiedContentHeight - contentH);
        detailTargetScroll = Mth.clamp(detailTargetScroll, 0.0f, maxDetailScroll);
        detailScroll = Mth.clamp(detailScroll, 0.0f, maxDetailScroll);

        int bCount = Math.max(1, count);
        int availBh = Math.max(48, sheetH - (compact ? 24 : 38) - (bCount - 1) * bookmarkGap);
        bookmarkH = Mth.clamp(availBh / bCount, compact ? 13 : 16, compact ? 18 : 22);
    }

    private void selectEntry(@Nullable Object next, boolean playSound, boolean pushHistory) {
        Object normalized = catalog.normalizeEntry(next);
        if (pushHistory && selectedEntry != null && normalized != null && !normalized.equals(selectedEntry)) {
            catalog.pushHistory(selectedEntry, activeTabIndex);
        }
        boolean changed = normalized != null ? !normalized.equals(selectedEntry) : selectedEntry != null;
        long now = Util.getMillis();
        if (!changed) {
            if (normalized != null) {
                edgeFx.onEntryChanged(normalized, now);
            }
            return;
        }

        List<Object> entries = catalog.filteredEntries();
        int nextSelIdx = normalized != null ? entries.indexOf(normalized) : -1;
        if (normalized != null && nextSelIdx >= 0 && animated() && openedAtMs >= 0L) {
            int stride = Math.max(1, cardH + cardGap);
            pullOriginSlot = nextSelIdx;
            pullOriginX = ticketLeft(nextSelIdx) + 6.0f;
            pullOriginY = Mth.clamp(listY + nextSelIdx * stride - listScroll,
                    listY - cardH * 0.15f, pocketMouthLeftY() - cardH * 0.35f);
            pullOriginAngle = ticketAngle(nextSelIdx);
            hadPreviousDossier = displayedDetailEntry != null;
            unfoldAtMs = now;
        } else {
            unfoldAtMs = -1L;
            pullOriginSlot = -1;
        }

        selectedEntry = normalized;
        displayedDetailEntry = normalized;
        selectedAtMs = now;
        edgeFx.onEntryChanged(normalized, now);
        recomputeListScrollBounds();
        if (playSound && normalized != null) {
            backdrop.triggerCarriageShimmer();
            if (pushHistory) {
                ArchiveSounds.link();
            } else {
                ArchiveSounds.select(Math.max(0, nextSelIdx));
            }
            if (RoleArchiveCatalog.isDisabled(normalized)) {
                ArchiveSounds.stamp();
            }
        }
        if (normalized != null) {
            rebuildTabs(0, false);
        } else {
            detailTabs.clear();
            recomputeDetailScrollBounds();
        }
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
        activeTabIndex = detailTabs.isEmpty() ? 0 : Mth.clamp(desiredTab, 0, Math.min(MAX_BOOKMARKS, detailTabs.size()) - 1);
        Arrays.fill(bookmarkActiveAnim, 0.0f);
        if (!detailTabs.isEmpty() && activeTabIndex < MAX_BOOKMARKS) {
            bookmarkActiveAnim[activeTabIndex] = 1.0f;
        }
        tabSwitchedAtMs = Math.max(tabSwitchedAtMs, Util.getMillis());
        recomputeDetailScrollBounds();
        float targetY = (!detailTabs.isEmpty() && activeTabIndex > 0)
                ? Mth.clamp(sectionAnchorY[activeTabIndex], 0.0f, maxDetailScroll)
                : 0.0f;
        detailScroll = targetY;
        detailTargetScroll = targetY;
        anchorJumpLockUntilMs = -1L;
        if (playSound) ArchiveSounds.tab();
    }

    /** 点击右侧立体索引书签或快捷键跳转至长卷对应章节锚点。 */
    private void jumpToSection(int next, boolean playSound) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        if (next < 0 || next >= count) return;
        enterDetailStage();
        activeTabIndex = next;
        detailTargetScroll = Mth.clamp(sectionAnchorY[next], 0.0f, maxDetailScroll);
        if (!animated()) {
            detailScroll = detailTargetScroll;
        }
        anchorJumpLockUntilMs = Util.getMillis() + 380L;
        if (playSound) ArchiveSounds.tab();
    }

    private void navigateCrossLink(Object target) {
        if (target == null) return;
        enterDetailStage();
        selectEntry(target, true, true);
        scrollSelectedIntoView(false);
    }

    private void goBackHistory() {
        RoleArchiveCatalog.HistoryStep step = catalog.popHistory();
        if (step == null) return;
        enterDetailStage();
        selectedEntry = catalog.normalizeEntry(step.entry());
        if (selectedEntry != null) {
            displayedDetailEntry = selectedEntry;
        }
        long now = Util.getMillis();
        selectedAtMs = now;
        unfoldAtMs = -1L;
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
        List<Object> entries = catalog.filteredEntries();
        int idx = entries.indexOf(selectedEntry);
        if (idx < 0) return;
        int cascadeCount = cascadeEntryCount(entries);
        if (cascadeCount <= 0) {
            listTargetScroll = 0.0f;
            if (snap) listScroll = 0.0f;
            return;
        }
        int nearSlot = Mth.clamp(idx, 0, cascadeCount - 1);
        int stride = Math.max(1, cardH + cardGap);
        float top = nearSlot * stride;
        float bottom = top + cardH;
        float visibleH = clearCascadeHeight();
        if (snap) {
            if (idx == 0) {
                listTargetScroll = 0.0f;
            } else {
                float raw = top - Math.max(0.0f, (visibleH - cardH) * 0.56f);
                listTargetScroll = Math.round(raw / stride) * (float) stride;
            }
        } else if (top < listTargetScroll) {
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
            backdrop.onScreenOpened(anim);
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

        boolean live = interactive();
        int hmx = live ? mouseX : -10000;
        int hmy = live ? mouseY : -10000;

        // ---- 2D 虚拟桌面镜头平移与左缘 70ms 防抖悬停窥视控制 ----
        updateCameraEdgePeek(now, live, mouseX, mouseY);
        float targetPanX = (!hasEnteredDetailStage || edgePeekActive || selectedEntry == null) ? 0.0f : detailStagePanX;
        cameraPanX = anim ? approachPrecise(cameraPanX, targetPanX, dt, CAMERA_PAN_RATE) : targetPanX;
        syncSearchBoxGeometry();

        stepScrolls(now, dt);
        ArchiveHardware3D.updateCursor(hmx, hmy);

        // ---- 1) 远景：四角压暗的美国胡桃木桌面 + 3D 台灯实时方向与 70% 宽幅聚光场求值 ----
        this.renderBackground(g, mouseX, mouseY, delta);
        backdrop.renderDesk(g, this.width, this.height, hmx, hmy, dt, openProgress, overlay, anim);
        edgeFx.renderUnderlay(g, this.width, this.height, now, timeSec, overlay, lightweight);

        // ---- 2) 中景：虚拟桌面镜头平移台账层 + 程序化 3D 黄铜五金 + 锁定顺序车票堆 + 一体化连续长卷 ----
        if (overlay > 0.01f) {
            int liftY = Math.round((1.0f - overlay) * 6.0f);
            int adjMy = hmy - liftY;

            // 顶栏与底栏锚定在屏幕空间，确保关闭/F6简洁切换/返回按钮始终可点
            pushFloatOffset(g, 0.0f, liftY);
            try {
                renderHeader(g, hmx, adjMy, dt, overlay);
            } finally {
                popFloatOffset(g, 0.0f, liftY);
            }

            // 桌面台账层统一执行 g.pose().translate(-cameraPanX, liftY, 0)，鼠标统一加回 cameraPanX 转换至桌面空间
            int worldMx = live ? Math.round(mouseX + cameraPanX) : -10000;
            float panRatio = detailStagePanX > 1.0f ? Mth.clamp(cameraPanX / detailStagePanX, 0.0f, 1.0f) : 0.0f;
            float unlatchProgress = 1.0f - panRatio;

            long sinceUnfold = unfoldAtMs < 0L ? 10_000L : Math.max(0L, now - unfoldAtMs);
            boolean unfolding = anim && sinceUnfold < DOSSIER_UNFOLD_MS && selectedEntry != null;
            float rawUnfold01 = unfolding ? (sinceUnfold / (float) DOSSIER_UNFOLD_MS) : 1.0f;
            UnfoldPose unfoldPose = unfolding
                    ? solveUnfoldPose(rawUnfold01, pullOriginX, pullOriginY, pullOriginAngle,
                    ticketWidth() * 0.96f, cardH * 0.94f, rosterX + rosterW,
                    sheetX, sheetY, sheetW, sheetH)
                    : null;

            pushFloatOffset(g, -cameraPanX, liftY);
            try {
                float binderX = stageX + tabProtrude;
                float binderW = (stageX + stageW) - binderX;
                float spineX = detailX - colGap * 0.5f;
                DecoArt.drawOpenLedger(g, binderX, panelY, binderW, panelH, spineX, overlay, lightweight);

                renderFilterColumn(g, worldMx, adjMy, delta, dt, unlatchProgress, overlay);

                renderRosterColumn(g, worldMx, adjMy, now, dt, overlay, unfoldPose);

                renderDetailColumn(g, worldMx, adjMy, now, dt, overlay, rawUnfold01, unfoldPose);
            } finally {
                popFloatOffset(g, -cameraPanX, liftY);
            }

            pushFloatOffset(g, 0.0f, liftY);
            try {
                renderFooter(g, overlay);
            } finally {
                popFloatOffset(g, 0.0f, liftY);
            }

            // ---- 2.4) 光路门控空气悬浮微尘丁达尔层（严格位于卷宗之上、3D 台灯前景之下，非 lightweight 启用） ----
            backdrop.renderAtmosphericDust(g, this.width, this.height, dt, timeSec, overlay, lightweight);

            // ---- 2.5) 前景：带轻微鼠标反向视差与双层桌面接触半影的悬挑 3D 旋压拉丝黄铜阅读台灯 ----
            backdrop.renderLampForeground(g, this.width, this.height, hmx, hmy, overlay);

            if (live) {
                renderScreenTooltips(g, mouseX, mouseY, liftY, now);
            }
        }

        // ---- 3) 标签多选台账弹窗 ----
        if (filterAnim > 0.01f && overlay > 0.01f) {
            renderFilterModal(g, mouseX, mouseY, delta, dt, overlay);
        }
    }

    private void updateCameraEdgePeek(long now, boolean live, int screenMx, int screenMy) {
        if (!live || !hasEnteredDetailStage || selectedEntry == null || detailStagePanX <= 2.0f) {
            edgeHoverSinceMs = -1L;
            return;
        }
        if (!edgePeekActive) {
            boolean onLamp = backdrop.lamp().hitTest(screenMx, screenMy, this.width, this.height);
            boolean inLeftPeekBand = !onLamp
                    && screenMx >= 0 && screenMx <= peekLipW + 16
                    && screenMy >= panelY && screenMy < panelY + panelH;
            if (inLeftPeekBand) {
                if (edgeHoverSinceMs < 0L) {
                    edgeHoverSinceMs = now;
                } else if (now - edgeHoverSinceMs >= EDGE_PEEK_DEBOUNCE_MS) {
                    edgePeekActive = true;
                    edgeHoverSinceMs = -1L;
                    ArchiveSounds.category();
                }
            } else {
                edgeHoverSinceMs = -1L;
            }
        } else {
            boolean searching = searchBox != null && searchBox.isFocused();
            if (!searching && !draggingCatSb) {
                float worldMx = screenMx + cameraPanX;
                float returnThresholdX = rosterX + Math.min(54.0f, rosterW * 0.36f);
                if (worldMx > returnThresholdX) {
                    edgePeekActive = false;
                    edgeHoverSinceMs = -1L;
                }
            }
        }
    }

    private void renderScreenTooltips(GuiGraphics g, int screenMx, int screenMy, int liftY, long now) {
        if (hoveredBookmarkIdx >= 0 && hoveredBookmarkIdx < detailTabs.size()) {
            g.renderTooltip(this.font, detailTabs.get(hoveredBookmarkIdx).title(), screenMx, screenMy);
            return;
        }
        boolean onPeekClasp = hasEnteredDetailStage && !edgePeekActive
                && cameraPanX > detailStagePanX * 0.5f
                && screenMx >= 0 && screenMx <= peekLipW + 16
                && screenMy >= panelY + liftY && screenMy < panelY + panelH + liftY
                && !backdrop.lamp().hitTest(screenMx, screenMy, this.width, this.height);
        if (onPeekClasp) {
            g.renderTooltip(this.font,
                    Component.translatable("screen.habitrain_core.role_archive.col_filters"),
                    screenMx, screenMy);
            return;
        }
        if (selectedEntry != null && !detailTabs.isEmpty()) {
            int screenContentX = Math.round(contentX - cameraPanX);
            int screenContentY = contentY + liftY;
            if (inRect(screenMx, screenMy, screenContentX, screenContentY, contentW, contentH)) {
                int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
                for (int i = 0; i < count; i++) {
                    RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(
                            screenContentX, screenContentY, contentW, contentH, detailScroll - tabOffsetY[i]);
                    RoleArchiveTabs.Ctx ctx = new RoleArchiveTabs.Ctx(
                            g, this.font, this.minecraft, vp, screenMx, screenMy, 1.0f, 100000.0f, !animated(), true);
                    detailTabs.get(i).renderOverlay(ctx);
                }
            }
        }
    }

    private void stepScrolls(long now, float dt) {
        if (!animated()) {
            catScroll = catTargetScroll;
            listScroll = listTargetScroll;
            detailScroll = detailTargetScroll;
        } else {
            catScroll = DecoArt.approach(catScroll, catTargetScroll, dt, 18.0f);
            if (Math.abs(catTargetScroll - catScroll) < 0.25f) catScroll = catTargetScroll;
            listScroll = DecoArt.approach(listScroll, listTargetScroll, dt, 18.0f);
            if (Math.abs(listTargetScroll - listScroll) < 0.25f) listScroll = listTargetScroll;
            detailScroll = DecoArt.approach(detailScroll, detailTargetScroll, dt, 16.5f);
            if (Math.abs(detailTargetScroll - detailScroll) < 0.25f) detailScroll = detailTargetScroll;
        }
        // 滚轮浏览长卷时实时 Scroll-Spy 自动同步右侧书签高亮
        if (!detailTabs.isEmpty() && now >= anchorJumpLockUntilMs) {
            activeTabIndex = resolveScrollSpySection(
                    detailScroll, maxDetailScroll, contentH, sectionAnchorY, Math.min(detailTabs.size(), MAX_BOOKMARKS));
        }
    }

    private void pushFloatOffset(GuiGraphics g, float ox, float oy) {
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0f);
        offX += ox;
        offY += oy;
    }

    private void popFloatOffset(GuiGraphics g, float ox, float oy) {
        g.pose().popPose();
        offX -= ox;
        offY -= oy;
    }

    private void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.flush();
        int sx0 = Math.round(x0 + offX);
        int sy0 = Math.round(y0 + offY);
        int sx1 = Math.max(sx0, Math.round(x1 + offX));
        int sy1 = Math.max(sy0, Math.round(y1 + offY));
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

    // ==================== 顶栏：黄铜铭牌抬头（完美避让左上角旋压黄铜台灯） ====================

    private void renderHeader(GuiGraphics g, int mx, int my, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        refreshHeaderButtonWidths();

        float lampSafeLeft = ArchiveLamp.baseOuterRightScreenX(this.width, this.height) + 20.0f;
        float rightControlsLeft = (catalog.hasHistory() ? backX : perfX) - 10.0f;
        float cx = Math.max(lampSafeLeft + 60.0f, (lampSafeLeft + rightControlsLeft) * 0.5f);
        if (Math.abs(cx - this.width * 0.5f) < 42.0f) {
            cx = this.width * 0.5f;
        }
        float midY = headerY + headerH * 0.5f;

        String titleText = this.title.getString();
        float scale = compact ? 1.0f : TicketArt.crisp(1.25f);
        float titleW = this.font.width(titleText) * scale;
        float ty = headerY + (compact ? (headerH - 8) / 2.0f : 1.0f);

        GuiGeo wings = GuiGeo.begin(g);
        RailArt.drawTitleWings(wings, cx, ty + 4.0f * scale, titleW * 0.5f + 8.0f,
                compact ? 24.0f : 46.0f, RailArt.BRASS, 0.88f * alpha);
        wings.end();

        TransitionFx.drawTracked(g, this.font, titleText, cx, ty, scale, 1.2f,
                DecoArt.a(RailArt.CHAMPAGNE, alpha), 1.0f, 0.0f);

        if (!compact) {
            float ss = TicketArt.crispAscii(0.5f);
            Component subComp = DecoArt.oswald(MANIFEST_SUBTITLE);
            float sw = this.font.width(subComp) * ss;
            DecoArt.scaled(g, this.font, subComp, cx - sw * 0.5f, headerY + 14.5f, ss,
                    DecoArt.a(0xFFD6B472, 0.90f * alpha), true);
        }

        // 名册计数徽标始终让出左上角 3D 黄铜台灯安全净空
        float emblemX = Math.max(lampSafeLeft + 4.0f, stageX);
        if (emblemX + 76.0f < cx - titleW * 0.5f - (compact ? 28.0f : 54.0f)) {
            GuiGeo leftGeo = GuiGeo.begin(g);
            leftGeo.ring(emblemX, midY, 2.8f, 3.8f, DecoArt.a(DecoArt.BRASS_BRIGHT, 0.86f * alpha));
            leftGeo.diamond(emblemX, midY, 1.8f, 1.8f, DecoArt.a(DecoArt.BRASS_HI, alpha));
            leftGeo.end();

            float ns = compact ? 1.0f : TicketArt.crisp(1.1f);
            String num = String.format(Locale.ROOT, "NO.%03d", Mth.clamp(Math.round(displayCount), 0, 999));
            Component numComp = DecoArt.bebas(num);
            float numX = emblemX + 8.0f;
            float numW = this.font.width(numComp) * ns;
            float numY = headerY + (headerH - 8.0f * ns) / 2.0f;
            DecoArt.scaled(g, this.font, numComp, numX, numY, ns, DecoArt.a(DecoArt.BRASS_HI, alpha), true);

            float tiny = TicketArt.crispAscii(0.5f);
            Component totalComp = DecoArt.oswald("/ " + catalog.totalVisibleInAllCategories() + "  " + catalog.mode().name());
            DecoArt.scaled(g, this.font, totalComp, numX + numW + 4.5f, midY - 2.0f, tiny,
                    DecoArt.a(DecoArt.INK_BRIGHT, 0.90f * alpha), true);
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
        int xc = DecoArt.a(DecoArt.mix(DecoArt.INK_BRIGHT, 0xFFFFB2A6, btnHover[BTN_CLOSE]), alpha);
        float r = 2.6f;
        xGeo.line(ccx - r, ccy - r, ccx + r, ccy + r, 1.15f, xc);
        xGeo.line(ccx - r, ccy + r, ccx + r, ccy - r, 1.15f, xc);
        xGeo.end();
    }

    // ==================== 左栏（固定宽幅桌面筛选护封与三阶黄铜搭扣窥视带） ====================

    private void renderFilterColumn(GuiGraphics g, int mx, int my, float delta, float dt,
                                    float unlatchProgress, float alpha) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();

        boolean hovClasp = live && (
                (collapseBtnW > 0 && inRect(mx, my, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH))
                        || inRect(mx, my, pocketX + pocketW - 8, panelY + panelH / 2 - 22, 24, 44)
                        || (hasEnteredDetailStage && !edgePeekActive && mx >= pocketX + pocketW - peekLipW - 4
                        && mx <= pocketX + pocketW + 14 && my >= panelY && my < panelY + panelH));
        collapseBtnHover = smooth(collapseBtnHover, hovClasp ? 1.0f : 0.0f, dt, 18.0f);

        DecoArt.drawLeatherSpinePocket(g, pocketX, panelY + 4, pocketW, panelH - 8,
                unlatchProgress, collapseBtnHover, alpha);

        // 右滑进入详情态时，在左缘露出的筛选护封边角绘制烫金压线与筛选状态火漆章提示
        float peekHintAlpha = alpha * Mth.clamp(1.0f - unlatchProgress * 1.4f, 0.0f, 1.0f);
        if (peekHintAlpha > 0.02f) {
            float rimX = pocketX + pocketW - peekLipW * 0.5f + 1.5f;
            GuiGeo peekGeo = GuiGeo.begin(g);
            int goldCol = DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, collapseBtnHover);
            peekGeo.diamond(rimX, panelY + 18.0f, 1.8f, 1.8f, DecoArt.a(goldCol, 0.85f * peekHintAlpha));
            peekGeo.diamond(rimX, panelY + panelH - 18.0f, 1.8f, 1.8f, DecoArt.a(goldCol, 0.85f * peekHintAlpha));
            peekGeo.end();
            if (catalog.hasActiveFilters()) {
                ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                        rimX - 4.5f, panelY + panelH - 34.0f, 9.0f, 9.0f, DecoArt.POSTMARK_RED, peekHintAlpha);
            }
        }

        int pPad = compact ? 5 : 8;
        float headTextY = collapseBtnY + (collapseBtnH - 8) / 2.0f;
        boolean canReset = catalog.hasActiveFilters();
        int titleX = pocketX + pPad + (compact ? 6 : 12);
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
        if (collapseBtnW > 0) {
            DecoArt.drawBrassPlateButton(g, this.font, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH,
                    null, collapseBtnHover, DecoArt.BRASS_BRIGHT, alpha, false);
            GuiGeo cGeo = GuiGeo.begin(g);
            float ccx = collapseBtnX + collapseBtnW * 0.5f;
            float ccy = collapseBtnY + collapseBtnH * 0.5f;
            int cc = DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.BRASS_HI, collapseBtnHover), alpha);
            boolean pointsRight = !hasEnteredDetailStage || edgePeekActive;
            float dir = pointsRight ? 1.3f : -1.3f;
            cGeo.line(ccx - dir, ccy - 2.2f, ccx + dir, ccy, 1.0f, cc);
            cGeo.line(ccx - dir, ccy + 2.2f, ccx + dir, ccy, 1.0f, cc);
            cGeo.end();
        }

        boolean focused = searchBox != null && searchBox.isFocused();
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchFocusAnim = smooth(searchFocusAnim, focused ? 1.0f : 0.0f, dt, 16.0f);

        GuiGeo sGeo = GuiGeo.begin(g);
        int rim = emptySearch ? DecoArt.POSTMARK_RED
                : DecoArt.mix(DecoArt.BRASS_DARK, DecoArt.BRASS_HI, 0.38f + 0.62f * searchFocusAnim);
        DecoArt.softChamferBox(sGeo, searchX, searchY, searchW, searchH, 2.4f,
                DecoArt.a(0xFF0B1424, 0.92f * alpha),
                DecoArt.a(0xFF080F1C, 0.94f * alpha),
                DecoArt.a(rim, 0.92f * alpha), alpha);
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

        if (searchBox != null && searchBox.visible && alpha > 0.45f) {
            searchBox.render(g, mx, my, delta);
        }

        renderModeMatrix(g, mx, my, dt, alpha);

        Component catHeader = Component.translatable("screen.habitrain_core.role_archive.col_categories");
        DecoArt.text(g, this.font, catHeader, pocketX + pPad + 1, catSubLabelY,
                DecoArt.a(DecoArt.INK_MUTED, 0.94f * alpha), false);
        int chW = this.font.width(catHeader);
        GuiGeo div = GuiGeo.begin(g);
        DecoArt.softOrnateRule(div, pocketX + pPad + chW + 5.0f, pocketX + pocketW - pPad,
                catSubLabelY + 4.2f, DecoArt.BRASS_MID, DecoArt.BRASS_HI, 0.72f * alpha, false);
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
        for (RoleArchiveCatalog.FilterMode m : visible) {
            int ord = m.ordinal();
            int rx = modeRectX[ord];
            int ry = modeRectY[ord];
            int rw = modeRectW[ord];
            int rh = modeRectH[ord];
            boolean act = catalog.mode() == m;
            boolean hov = live && inRect(mx, my, rx, ry, rw, rh);
            modeHover[ord] = smooth(modeHover[ord], hov && !act ? 1.0f : 0.0f, dt, 18.0f);

            Component label = Component.translatable(m.labelKey);
            if (m == RoleArchiveCatalog.FilterMode.FILTER && !catalog.filterFlags().isEmpty()) {
                label = Component.literal(label.getString() + " \u00B7 " + catalog.filterFlags().size());
            }
            DecoArt.drawBrassPlateButton(g, this.font, rx, ry, rw, rh,
                    label, act ? 1.0f : modeHover[ord], m.color, alpha, act);
        }
    }

    private void renderCategoryBookmarks(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        int stride = catRowH + catGap;
        int active = catalog.categoryIndex();
        boolean live = interactive();
        float countScale = TicketArt.crispAscii(0.6f);

        scissor(g, catListX - 10, catListY - 3, catListX + catListW + 2, catListY + catListH + 3);
        try {
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                boolean act = i == active;
                boolean hov = live && mx >= catListX - 6 && mx < catListX + catListW
                        && my >= Math.max(catListY, ry) && my < Math.min(catListY + catListH, ry + catRowH);
                catHover[i] = smooth(catHover[i], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
                RoleArchiveCatalog.Category cat = cats.get(i);

                DecoArt.drawExpandedBookmarkRow(g, catListX, ry, catListW, catRowH,
                        pocketX, i, act, catHover[i], cat.accentColor(), alpha);
            }

            float iconCx = pocketX + (compact ? 12.0f : 15.0f);
            GuiGeo glyphGeo = GuiGeo.begin(g);
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                RoleArchiveCatalog.Category cat = cats.get(i);
                if (RoleArchiveCatalog.categorySprite(cat.id()) != null) continue;
                boolean act = i == active;
                int gCol = act ? DecoArt.BRASS_HI : DecoArt.mix(DecoArt.INK_MUTED, DecoArt.BRASS_BRIGHT, catHover[i]);
                DecoArt.categoryGlyph(glyphGeo, cat.id(), iconCx, ry + catRowH * 0.5f,
                        compact ? 3.2f : 3.8f, DecoArt.a(gCol, alpha));
            }
            glyphGeo.end();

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
                float countX = catListX + catListW - 7.5f - countW;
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

    // ==================== 中栏：锁定顺序的错落打孔锯齿车票堆 + 原位烫金高亮右探 6px + 阶段一原位抽纸动效 ====================

    private void renderRosterColumn(GuiGraphics g, int mx, int my, long now,
                                    float dt, float alpha, @Nullable UnfoldPose unfoldPose) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();

        GuiGeo headGeo = GuiGeo.begin(g);
        DecoArt.softOrnateRule(headGeo, rosterX + pad, rosterX + rosterW - pad,
                panelY + pad + colHeadH + 1.2f, DecoArt.BRASS_MID, DecoArt.BRASS_HI, 0.76f * alpha, true);
        headGeo.end();

        int countNum = Math.max(0, Math.round(displayCount));
        Component countLabel = rosterW < 118
                ? DecoArt.oswald(String.valueOf(countNum))
                : Component.translatable("screen.habitrain_core.role_archive.count_unit", countNum);
        int badgeW = this.font.width(countLabel) + 8;
        int badgeX = rosterX + rosterW - pad - badgeW;
        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f + 1.0f;

        Component rosterHeading = catalog.categoryIndex() == 0
                ? Component.translatable("screen.habitrain_core.role_archive.col_roster")
                : Component.translatable(catalog.currentCategory().labelKey());
        int headMaxW = Math.max(18, badgeX - 4 - (rosterX + pad + 2));
        DecoArt.text(g, this.font, TicketArt.fit(this.font, rosterHeading, headMaxW),
                rosterX + pad + 2, headTextY, DecoArt.a(DecoArt.BRASS_HI, alpha), false);
        DecoArt.text(g, this.font, countLabel, badgeX + 4, headTextY,
                DecoArt.a(DecoArt.INK_SOFT, 0.92f * alpha), false);

        List<Object> entries = catalog.filteredEntries();
        int stride = Math.max(1, cardH + cardGap);
        int selIdx = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
        int cascadeCount = entries.size();
        float pocketBotY = pocketBottomY();
        float pocketDrawW = rosterW - 4.0f - SCROLL_W - 1.0f;
        float pocketX0 = rosterX + 2.0f;

        int first = Math.max(0, (int) (listScroll / stride) - 1);
        int last = Math.min(cascadeCount - 1, (int) ((listScroll + listH) / stride) + 2);
        long sinceChange = now - listChangedAtMs;
        int hoveredEntry = live ? rosterTicketAt(mx, my) : -1;
        float w = ticketWidth();

        float selectedDrawX = 0.0f;
        float selectedDrawY = 0.0f;
        float selectedDrawAngle = 0.0f;
        float selectedHover = 0.0f;
        float selectedIntro = 1.0f;
        boolean selectedVisibleInCascade = false;

        int scTop = Math.max(0, listY - 8);
        int scBot = Math.max(scTop + 8, Math.round(pocketBotY - 5.0f));
        scissor(g, rosterX, scTop, rosterX + rosterW - SCROLL_W + 4, scBot);
        try {
            if (!compact && cascadeCount >= 5) {
                float bgParallax = (listScroll % (stride * 2.0f)) * 0.22f;
                drawTuckedCollectorStub(g, ArchiveMaterial.TICKET_IVORY_A, 1,
                        listX + 7.5f, listY + stride * 1.18f - bgParallax, w, cardH, 7.6f, alpha * 0.94f);
                drawTuckedCollectorStub(g, ArchiveMaterial.TICKET_BURGUNDY, 2,
                        listX + 4.5f, listY + stride * 2.15f - bgParallax * 0.7f, w, cardH, 4.9f, alpha * 0.93f);
            }

            // 所有条目固定保持在原槽位 s，位置、conductorTicketOffsetPx 与 conductorTicketAngleDeg 绝对稳定不乱跳
            for (int s = first; s <= last; s++) {
                if (s < 0 || s >= entries.size()) continue;
                Object entry = entries.get(s);
                float y = listY + s * stride - listScroll;
                if (y > pocketBotY || y + cardH < listY - 8.0f) continue;

                boolean selected = (s == selIdx);
                boolean hov = (s == hoveredEntry) && !selected;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                hv = smooth(hv, hov ? 1.0f : 0.0f, dt, 18.0f);
                cardHover.put(entry, hv);

                float selAnim = cardSelectAnim.getOrDefault(entry, selected ? 1.0f : 0.0f);
                selAnim = smooth(selAnim, selected ? 1.0f : 0.0f, dt, 16.0f);
                cardSelectAnim.put(entry, selAnim);

                float in = cardIntro(sinceChange, s - first);
                // 选中车票在原槽位切换为 TICKET_GOLD_SELECTED 并平滑向右微探 6px，倾角保持原槽位不变
                float x = ticketLeft(s) + 6.0f * selAnim + hv * 2.0f - (1.0f - in) * 4.0f;
                float drawY = y - hv * 1.6f;
                float angle = ticketAngle(s);

                drawTicketStackShadow(g, x, drawY, w, cardH, angle,
                        (0.24f + 0.14f * selAnim + 0.08f * hv) * alpha * in);

                g.pose().pushPose();
                try {
                    g.pose().translate(x + w * 0.5f, drawY + cardH * 0.5f, 0.0f);
                    g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
                    g.pose().translate(-x - w * 0.5f, -drawY - cardH * 0.5f, 0.0f);
                    DecoArt.drawRosterTicket(g, this.font, entry, s, x, drawY,
                            w, cardH, selected, Math.max(hv, selAnim * 0.35f), 0.0f, alpha * in, lightweight);
                } finally {
                    g.pose().popPose();
                }

                if (selected) {
                    selectedDrawX = x;
                    selectedDrawY = drawY;
                    selectedDrawAngle = angle;
                    selectedHover = Math.max(hv, selAnim * 0.35f);
                    selectedIntro = in;
                    selectedVisibleInCascade = true;
                }
            }
        } finally {
            endScissor(g);
        }

        // 阶段一 (t in [0.0, 0.38])：从原位选中车票正下方沿 +X 方向水平抽出折叠态棉浆纸页（越过车票列右缘 ~34px，倾角摆正至 0 度）
        if (unfoldPose != null && unfoldPose.underSelectedTicket()) {
            g.pose().pushPose();
            try {
                float cx = unfoldPose.x() + unfoldPose.w() * 0.5f;
                float cy = unfoldPose.y() + unfoldPose.h() * 0.5f;
                g.pose().translate(cx, cy, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(unfoldPose.angleDeg()));
                g.pose().translate(-cx, -cy, 0.0f);
                DecoArt.drawUnfoldingDossierSheet(g,
                        unfoldPose.x(), unfoldPose.y(), unfoldPose.w(), unfoldPose.h(),
                        unfoldPose.foldCrease(), unfoldPose.contactShadow(), alpha);
            } finally {
                g.pose().popPose();
            }

            // 在抽出的折叠棉浆纸左端上方重绘原位烫金选中车票，形成「纸页真实从该车票下方水平抽出」的物理遮挡层级
            if (selectedVisibleInCascade && selIdx >= 0 && selIdx < entries.size()) {
                scissor(g, rosterX, scTop, rosterX + rosterW + 8, scBot);
                try {
                    drawTicketStackShadow(g, selectedDrawX, selectedDrawY, w, cardH, selectedDrawAngle,
                            0.38f * alpha * selectedIntro);
                    g.pose().pushPose();
                    try {
                        g.pose().translate(selectedDrawX + w * 0.5f, selectedDrawY + cardH * 0.5f, 0.0f);
                        g.pose().mulPose(Axis.ZP.rotationDegrees(selectedDrawAngle));
                        g.pose().translate(-selectedDrawX - w * 0.5f, -selectedDrawY - cardH * 0.5f, 0.0f);
                        DecoArt.drawRosterTicket(g, this.font, entries.get(selIdx), selIdx,
                                selectedDrawX, selectedDrawY, w, cardH, true, selectedHover,
                                0.0f, alpha * selectedIntro, lightweight);
                    } finally {
                        g.pose().popPose();
                    }
                } finally {
                    endScissor(g);
                }
            }
        }

        // 底部 45 度阶梯车缝线摩洛哥皮革插兜压覆在车票瀑布下沿
        DecoArt.drawTicketPocketLip(g, pocketX0, pocketBotY, pocketDrawW, pocketLipH, alpha);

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

        int totalH = Math.max(1, computeListScrollTotalHeight());
        renderScrollbar(g, listSbX, listY, computeListScrollbarHeight(), listScroll, maxListScroll, totalH,
                mx, my, draggingListSb, alpha, false);
    }

    private void drawTuckedCollectorStub(GuiGraphics g, ArchiveMaterial stock, int variant,
                                         float x, float y, float w, float h, float angleDeg, float alpha) {
        if (alpha <= 0.02f) return;
        g.pose().pushPose();
        try {
            g.pose().translate(x + w * 0.5f, y + h * 0.5f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(angleDeg));
            g.pose().translate(-x - w * 0.5f, -y - h * 0.5f, 0.0f);
            ArchiveMaterial.litVariant(g, stock, variant, x, y, w, h, 0.68f, 0.0f, alpha);
        } finally {
            g.pose().popPose();
        }
    }

    private void drawTicketStackShadow(GuiGraphics g, float x, float y, float w, float h,
                                       float angleDeg, float shadowAlpha) {
        if (shadowAlpha <= 0.01f) return;
        g.pose().pushPose();
        try {
            g.pose().translate(x + w * 0.5f + 1.4f, y + h * 0.5f + 2.1f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(angleDeg));
            GuiGeo sh = GuiGeo.begin(g);
            sh.rect(-w * 0.485f, -h * 0.46f, w * 0.485f, h * 0.48f, DecoArt.a(0xFF050302, shadowAlpha));
            sh.end();
        } finally {
            g.pose().popPose();
        }
    }

    private float cardIntro(long sinceChange, int visibleIndex) {
        if (!animated() || sinceChange >= 260L) return 1.0f;
        int k = Mth.clamp(visibleIndex, 0, 10);
        return DecoArt.easeOutCubic(DecoArt.window(sinceChange, k * 14L, 200L));
    }

    private float ticketWidth() {
        return Math.max(36.0f, listW - (compact ? 6.0f : 9.0f));
    }

    private float ticketLeft(int slot) {
        float maxShift = compact ? 2.0f : 4.0f;
        float centerBase = listX + (listW - ticketWidth()) * 0.5f - 2.0f;
        return centerBase + conductorTicketOffsetPx(slot, maxShift);
    }

    private float ticketAngle(int slot) {
        return conductorTicketAngleDeg(slot);
    }

    private float pocketLipContourY(double mx) {
        float pocketX0 = rosterX + 2.0f;
        float pocketDrawW = Math.max(20.0f, rosterW - 4.0f - SCROLL_W - 1.0f);
        float u = Mth.clamp((float) ((mx - pocketX0) / pocketDrawW), 0.0f, 1.0f);
        float t = Mth.clamp((u - 0.48f) / 0.18f, 0.0f, 1.0f);
        float stepCurve = t * t * (3.0f - 2.0f * t);
        return (pocketBottomY() - pocketLipH + 1.0f) + pocketLipH * (0.20f + 0.24f * stepCurve);
    }

    private int rosterTicketAt(double mx, double my) {
        List<Object> entries = catalog.filteredEntries();
        if (entries.isEmpty()) return -1;
        if (mx < rosterX || mx >= listX + listW + 9 || my < listY - 4 || my >= pocketBottomY() + 2) return -1;
        if (my >= pocketLipContourY(mx)) {
            return -1;
        }

        int selIdx = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
        float w = ticketWidth();
        int cascadeCount = entries.size();
        int stride = Math.max(1, cardH + cardGap);
        int row = (int) ((my - listY + listScroll) / stride);
        for (int s = Math.min(row + 2, cascadeCount - 1); s >= Math.max(0, row - 2); s--) {
            float selShift = (s == selIdx) ? 6.0f : 0.0f;
            double dx = mx - (ticketLeft(s) + selShift) - w * 0.5;
            double dy = my - (listY + s * stride - listScroll) - cardH * 0.5;
            double rad = Math.toRadians(ticketAngle(s));
            double u = dx * Math.cos(rad) + dy * Math.sin(rad);
            double v = dy * Math.cos(rad) - dx * Math.sin(rad);
            if (Math.abs(u) <= w * 0.49 && Math.abs(v) <= cardH * 0.47) {
                return s;
            }
        }
        return -1;
    }

    // ==================== 右栏：右侧立体索引书签 + 两段式展开棉浆长卷 + 一体化连续滚动卷宗页面 ====================

    private int hitTestRightBookmark(int mx, int my) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        if (count == 0) return -1;
        int rightEdge = sheetX + sheetW;
        if (mx < rightEdge - 3 || mx > rightEdge + bookmarkBaseW + 10) return -1;
        int stride = bookmarkH + bookmarkGap;
        int relY = my - bookmarkStartY;
        if (relY < 0) return -1;
        int idx = relY / stride;
        if (idx >= 0 && idx < count && (relY % stride) <= bookmarkH) {
            float extra = (idx == activeTabIndex) ? (compact ? 4.0f : 6.0f) : 0.0f;
            if (mx <= rightEdge + bookmarkBaseW + extra + 3.0f) {
                return idx;
            }
        }
        return -1;
    }

    private void renderRightEdgeBookmarks(GuiGraphics g, int mx, int my, float dt, float alpha) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        hoveredBookmarkIdx = -1;
        if (count <= 0 || alpha <= 0.01f) return;

        boolean live = interactive();
        hoveredBookmarkIdx = live ? hitTestRightBookmark(mx, my) : -1;
        int stride = bookmarkH + bookmarkGap;
        float sheetRightX = sheetX + sheetW;

        for (int i = 0; i < count; i++) {
            boolean act = (i == activeTabIndex);
            boolean hov = (i == hoveredBookmarkIdx) && !act;
            bookmarkHover[i] = smooth(bookmarkHover[i], hov ? 1.0f : 0.0f, dt, 18.0f);
            bookmarkActiveAnim[i] = smooth(bookmarkActiveAnim[i], act ? 1.0f : 0.0f, dt, 15.0f);

            RoleArchiveTabs.Tab tab = detailTabs.get(i);
            float by = bookmarkStartY + i * stride;
            DecoArt.drawRightSectionBookmark(g, this.font, i, sheetRightX, by,
                    bookmarkBaseW, bookmarkH, tab.title(), tab.accentColor(),
                    bookmarkActiveAnim[i], bookmarkHover[i], alpha, compact);
        }
    }

    private void renderDetailColumn(GuiGraphics g, int mx, int my, long now, float dt,
                                    float alpha, float rawUnfold01, @Nullable UnfoldPose unfoldPose) {
        if (alpha <= 0.01f) return;
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;

        // 1) 卷宗纸右侧边缘向外探出的纵向阶梯立体索引书签列（必须在主纸面之前绘制，使书签根部自然压入棉浆纸页右缘之下！）
        if (detailTarget != null) {
            float bmAlpha = (unfoldPose == null)
                    ? alpha
                    : alpha * (hadPreviousDossier ? 1.0f : Mth.clamp((rawUnfold01 - 0.35f) / 0.65f, 0.0f, 1.0f));
            renderRightEdgeBookmarks(g, mx, my, dt, bmAlpha);
        } else {
            hoveredBookmarkIdx = -1;
        }

        // 2) 棉浆卷宗纸与两段式展开铺平动效
        if (unfoldPose != null) {
            if (hadPreviousDossier) {
                // 底层保留被动垫底旧档案纸，承接上方飞入展开的新卷宗长纸
                DecoArt.drawDossierStackedSheet(g, sheetX, sheetY, sheetW, sheetH, alpha * 0.72f);
            }
            if (!unfoldPose.underSelectedTicket()) {
                // 阶段二 (t in (0.38, 1.0])：移向主卷宗定位区并水平/垂直同步展开至 sheetW x sheetH，折痕阴影随展开归零
                DecoArt.drawUnfoldingDossierSheet(g,
                        unfoldPose.x(), unfoldPose.y(), unfoldPose.w(), unfoldPose.h(),
                        unfoldPose.foldCrease(), unfoldPose.contactShadow(), alpha);
                if (detailTarget != null && unfoldPose.contentAlpha() > 0.02f) {
                    int clipX0 = Math.round(unfoldPose.x() + 5.0f);
                    int clipY0 = Math.round(unfoldPose.y() + 6.0f);
                    int clipX1 = Math.round(unfoldPose.x() + unfoldPose.w() - 5.0f);
                    int clipY1 = Math.round(unfoldPose.y() + unfoldPose.h() - 6.0f);
                    if (clipX1 > clipX0 + 12 && clipY1 > clipY0 + 12) {
                        renderUnifiedContinuousScroll(g, detailTarget, mx, my, now, dt,
                                alpha * unfoldPose.contentAlpha(), clipX0, clipY0, clipX1, clipY1);
                    }
                }
            }
        } else {
            DecoArt.drawDossierStackedSheet(g, sheetX, sheetY, sheetW, sheetH, alpha);
            if (detailTarget == null) {
                Component emptyMsg = Component.translatable("screen.habitrain_core.role_archive.empty_dossier");
                DecoArt.drawAngledStatusStamp(g, this.font, sheetX + sheetW * 0.5f, sheetY + sheetH * 0.48f,
                        emptyMsg, "NO DOSSIER RECORD", -8.0f, 1.0f, DecoArt.POSTMARK_RED, alpha * 0.85f, 17);
            } else {
                renderUnifiedContinuousScroll(g, detailTarget, mx, my, now, dt, alpha,
                        sheetX + 6, contentY, sheetX + sheetW - 6, contentY + contentH);
            }
        }

        // 3) 顶部正中央程序化 3D 可动五阶梯放射折扇铸造黄铜大夹扣（与 360ms 抽纸展开同步张开下颌并咬合新纸页上沿）
        float clampW = Mth.clamp(sheetW * 0.34f, 74.0f, 138.0f);
        float clampCx = sheetX + sheetW * 0.5f;
        boolean hovClamp = interactive() && inRect(mx, my,
                Math.round(clampCx - clampW * 0.52f), sheetY - 18, Math.round(clampW * 1.04f), 32);
        clampHover = smooth(clampHover, hovClamp ? 1.0f : 0.0f, dt, 16.0f);
        DecoArt.drawBrassClipboardClamp(g, clampCx, sheetY, clampW, rawUnfold01, clampHover, alpha);
    }

    private void renderUnifiedContinuousScroll(GuiGraphics g, Object detailTarget,
                                               int mx, int my, long now, float dt, float alpha,
                                               int clipX0, int clipY0, int clipX1, int clipY1) {
        recomputeDetailScrollBounds();
        int baseY = contentY - Math.round(detailScroll);
        boolean live = interactive();

        scissor(g, clipX0, clipY0, clipX1, clipY1);
        try {
            // 1) 长卷顶部：邮票肖像、干墨铁路邮戳与乘员卷宗抬头（与下方正文共享同一张连续滚动棉浆纸）
            if (baseY + heroH + 8 >= clipY0 && baseY - 4 <= clipY1) {
                renderHeroInScroll(g, detailTarget, contentX, baseY, mx, my, now, dt, alpha);
                float divY = baseY + heroH + (compact ? 3.0f : 5.0f);
                GuiGeo divGeo = GuiGeo.begin(g);
                DecoArt.softOrnateRule(divGeo, contentX + 2.0f, contentX + contentW - 2.0f, divY,
                        DecoArt.PAPER_RULE, RoleArchiveCatalog.waxColorOnPaper(detailTarget), 0.78f * alpha, true);
                divGeo.end();
            } else {
                shopChipW = 0;
                shopChipH = 0;
            }

            // 2) 长卷连续章节流：简介 -> 故事 -> 设定 -> 详细介绍 -> 专属商店 -> 初始物品（-> 关联内容 / Role v2 扩展页）
            int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
            float revealMs = animated() ? (now - tabSwitchedAtMs) : 100000.0f;
            for (int i = 0; i < count; i++) {
                RoleArchiveTabs.Tab tab = detailTabs.get(i);
                int sectionTop = baseY + tabOffsetY[i];
                int sectionBot = sectionTop + tab.contentHeight();
                if (sectionBot < clipY0 - 8 || sectionTop > clipY1 + 8) continue;

                if (i > 0) {
                    float breathY = sectionTop - (compact ? 5.5f : 8.0f);
                    GuiGeo sepGeo = GuiGeo.begin(g);
                    DecoArt.taperedHorizQuad(sepGeo,
                            contentX + contentW * 0.16f, contentX + contentW * 0.84f,
                            breathY, 0.30f, DecoArt.PAPER_RULE, 0.36f * alpha);
                    sepGeo.end();
                }

                RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(
                        contentX, contentY, contentW, contentH, detailScroll - tabOffsetY[i]);
                RoleArchiveTabs.Ctx ctx = new RoleArchiveTabs.Ctx(
                        g, this.font, this.minecraft, vp, mx, my, alpha, revealMs, !animated(), live);
                tab.render(ctx);
            }

            // 3) 整张连续长卷最底部的唯一收束终止印记
            int endDrawY = baseY + endMarkLocalY;
            if (endDrawY >= clipY0 - 6 && endDrawY <= clipY1 + 6) {
                GuiGeo endGeo = GuiGeo.begin(g);
                DecoArt.endMark(endGeo, contentX + contentW * 0.5f, endDrawY,
                        RoleArchiveCatalog.waxColorOnPaper(detailTarget), 0.86f * alpha);
                endGeo.end();
            }

            // 底部纸色柔和渐隐提示下方仍有可滚动章节
            if (detailScroll < maxDetailScroll - 1.5f) {
                GuiGeo fade = GuiGeo.begin(g);
                fade.rectV(contentX - 2, contentY + contentH - 7, contentX + contentW + 2, contentY + contentH,
                        DecoArt.a(0xFFE3D7BE, 0.0f), DecoArt.a(0xFFE0D3B8, 0.92f * alpha));
                fade.end();
            }
        } finally {
            endScissor(g);
        }

        renderScrollbar(g, detailSbX, contentY, contentH, detailScroll, maxDetailScroll,
                Math.max(1, unifiedContentHeight), mx, my, draggingDetailSb, alpha, true);
    }

    private void renderHeroInScroll(GuiGraphics g, Object target, int hx, int hy,
                                    int mx, int my, long now, float dt, float alpha) {
        shopChipW = 0;
        shopChipH = 0;
        boolean anim = animated();
        long sinceSel = selectedAtMs < 0L ? 10_000L : Math.max(0L, now - selectedAtMs);
        float slam = anim ? DecoArt.window(sinceSel, 35L, STAMP_SLAM_MS) : 1.0f;

        boolean disabled = RoleArchiveCatalog.isDisabled(target);
        int wax = RoleArchiveCatalog.waxColorOnPaper(target);
        int seed = RoleArchiveCatalog.entrySeed(target);

        // 1) 右上角做旧干墨朱红双圈菱星波浪铁路邮戳
        float postR = Math.min(compact ? 13.0f : 18.5f, Math.max(0, (heroW - heroH * 0.88f - 85.0f) / 4.3f));
        float postCx = hx + heroW - postR - (compact ? 3.0f : 6.0f);
        float postCy = hy + postR + (compact ? 1.5f : 2.5f);
        DecoArt.drawCircularPostmark(g, postCx, postCy, postR, slam, alpha, seed);

        // 2) 左侧齿孔邮票角色肖像框 + 程序化 3D 标志性道具 + 右下角 3D 浮雕阵营火漆印章
        float stampH = heroH - 4.0f;
        float stampW = Math.round(stampH * 0.88f);
        float stampX = hx + 2.0f;
        float stampY = hy + (heroH - stampH) * 0.5f;
        boolean inViewport = my >= contentY && my < contentY + contentH;
        boolean hovStamp = interactive() && inViewport && inRect(mx, my,
                Math.round(stampX), Math.round(stampY), Math.round(stampW), Math.round(stampH));
        stampHover = smooth(stampHover, hovStamp ? 1.0f : 0.0f, dt, 16.0f);
        float stampReveal01 = anim ? DecoArt.window(sinceSel, 0L, 320L) : 1.0f;
        DecoArt.drawRolePostageStamp(g, this.font, target, stampX, stampY, stampW, stampH,
                stampHover, stampReveal01, alpha, lightweight);

        // 3) 中部深棕钢笔油墨乘员卷宗抬头
        float tx = stampX + stampW + (compact ? 9.0f : 14.0f);
        float rightEdge = hx + heroW - 4.0f;
        float postLeftEdge = postR < 6.0f ? rightEdge : postCx - postR * 3.1f;
        float titleRightBound = Math.max(tx + 44.0f, postLeftEdge - 6.0f);

        String id = RoleArchiveCatalog.safeIdentifierString(target);
        String serialLine = "DOSSIER " + RoleArchiveCatalog.serialCode(id)
                + "  \u00B7  " + RoleArchiveCatalog.factionEnglishCode(target)
                + (compact ? "" : "  \u00B7  " + id);
        float codeScale = TicketArt.crispAscii(0.52f);
        Component codeComp = TicketArt.fit(this.font, DecoArt.oswald(serialLine), (titleRightBound - tx) / codeScale);
        DecoArt.scaled(g, this.font, codeComp, tx, hy + (compact ? 2.5f : 4.0f), codeScale,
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
        float nameY = compact ? hy + 11.5f : hy + 14.0f + (1.75f - Math.min(1.75f, nameScale)) * 3.0f;
        Component fittedName = nameScale > 1.0f ? cleanName : TicketArt.fit(this.font, cleanName, availTitleW);
        DecoArt.scaled(g, this.font, fittedName, tx, nameY, nameScale,
                DecoArt.a(DecoArt.PAPER_INK_TITLE, alpha), false);
        float drawnNameEnd = tx + this.font.width(fittedName) * nameScale;

        // 4) 名称下方有始有终的柔和古董装饰分割线 + 台账印签行
        float ruleY = hy + heroH - (compact ? 13.5f : 16.5f);
        GuiGeo ruleGeo = GuiGeo.begin(g);
        DecoArt.softOrnateRule(ruleGeo, tx, rightEdge - 2.0f, ruleY,
                DecoArt.PAPER_RULE, wax, 0.80f * alpha, false);
        ruleGeo.end();

        Component factionComp = RoleArchiveCatalog.factionLabel(target);
        String factionPlain = factionComp.getString().isEmpty()
                ? RoleUtils.getRoleOrModifierOrItemTypeName(target).getString()
                : factionComp.getString();
        float metaY = ruleY + (compact ? 2.5f : 3.8f);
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
                int chipDrawY = Math.round(metaY - 1.5f);
                if (cursorX + swChip <= rightEdge) {
                    int chipDrawX = Math.round(cursorX);
                    boolean hovShop = interactive() && inViewport && inRect(mx, my, chipDrawX, chipDrawY, swChip, chipH);
                    shopChipHover = smooth(shopChipHover, hovShop ? 1.0f : 0.0f, dt, 18.0f);
                    shopChipLocalX = chipDrawX;
                    shopChipLocalY = chipDrawY - (contentY - Math.round(detailScroll));
                    shopChipW = swChip;
                    shopChipH = chipH;

                    ArchiveMaterial.lit(g, ArchiveMaterial.ITEM_CARD_DECO, chipDrawX - 0.8f, chipDrawY - 0.6f,
                            swChip + 1.8f, chipH + 1.6f, 0.25f, shopChipHover * 0.45f, alpha);
                    DecoArt.scaled(g, this.font, shopLabel, chipDrawX + 6.0f, metaY, metaScale,
                            DecoArt.a(DecoArt.PAPER_INK_TITLE, alpha), false);
                }
            }

            float maxStampRight = postLeftEdge - 36.0f;
            float minStampLeft = drawnNameEnd + 36.0f;
            float stampCx = Math.min(Math.max(minStampLeft, maxStampRight), rightEdge - 52.0f);
            float stampCy = hy + (compact ? 21.0f : 23.0f);
            if (disabled) {
                DecoArt.drawAngledStatusStamp(g, this.font, stampCx, stampCy,
                        Component.translatable("screen.habitrain_core.role_archive.stamp_suspended"),
                        "SUSPENDED", -9.5f, slam, DecoArt.POSTMARK_RED, alpha, seed);
            } else if (!rnd && !compact && maxStampRight >= minStampLeft - 6.0f) {
                DecoArt.drawAngledStatusStamp(g, this.font, stampCx, stampCy,
                        Component.translatable("screen.habitrain_core.role_archive.stamp_restricted"),
                        "SPECIAL DUTY", -6.5f, slam, DecoArt.STAMP_STEEL, alpha * 0.90f, seed + 7);
            }
        } else if (disabled) {
            float stampCx = Math.min(Math.max(drawnNameEnd + 46.0f, postLeftEdge - 28.0f), rightEdge - 46.0f);
            DecoArt.drawAngledStatusStamp(g, this.font, stampCx, hy + (compact ? 22.0f : 24.0f),
                    Component.translatable("screen.habitrain_core.role_archive.stamp_suspended"),
                    "SUSPENDED", -9.5f, slam, DecoArt.POSTMARK_RED, alpha, seed);
        }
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
        geo.diamond(cx - w * 0.5f - 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(DecoArt.BRASS_BRIGHT, 0.84f * alpha));
        geo.diamond(cx + w * 0.5f + 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(DecoArt.BRASS_BRIGHT, 0.84f * alpha));
        geo.end();
        DecoArt.centered(g, this.font, fitted, cx, y, DecoArt.a(DecoArt.INK_BRIGHT, 0.88f * alpha), true);
    }

    // ==================== 多标签筛选台账弹窗 ====================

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
        enterDetailStage();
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

            pushFloatOffset(g, 0.0f, oy);
            try {
                DecoArt.drawOpenLedger(g, fModalX - 5, fModalY - 5, fModalW + 10, fModalH + 10, -100, p, lightweight);
                DecoArt.drawDossierStackedSheet(g, fModalX + 3, fModalY + 3, fModalW - 8, fModalH - 8, p);

                GuiGeo geo = GuiGeo.begin(g);
                DecoArt.softOrnateRule(geo, fModalX + 14, fModalX + fModalW - 14, fModalY + 29.0f,
                        DecoArt.PAPER_RULE, DecoArt.POSTMARK_RED, 0.82f * p, true);
                DecoArt.softChamferBox(geo, fSearchX, fSearchY, fSearchW, fSearchH, 2.4f,
                        DecoArt.a(DecoArt.PAPER_CARD_TOP, p),
                        DecoArt.a(DecoArt.PAPER_CARD_BOT, p),
                        DecoArt.a(DecoArt.PAPER_RULE, 0.86f * p), p);
                float gx = fSearchX + 6.5f;
                float gy = fSearchY + fSearchH * 0.5f - 0.5f;
                geo.ring(gx, gy, 2.0f, 2.9f, DecoArt.a(DecoArt.PAPER_INK_SEPIA, p));
                geo.line(gx + 2.0f, gy + 2.0f, gx + 4.3f, gy + 4.3f, 0.95f, DecoArt.a(DecoArt.PAPER_INK_SEPIA, p));
                geo.end();

                Component title = Component.translatable("screen.filter_selection.title").copy().withStyle(ChatFormatting.BOLD);
                DecoArt.text(g, this.font, title, fModalX + 15.0f, fModalY + 13.0f,
                        DecoArt.a(DecoArt.PAPER_INK_TITLE, p), false);
                Component sel = Component.translatable("screen.habitrain_core.role_archive.filter_selected", draftFlags.size());
                DecoArt.text(g, this.font, sel, fModalX + fModalW - 15.0f - this.font.width(sel), fModalY + 13.0f,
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
                        DecoArt.softChamferBox(rows, fListX + 1, ry, fListW - 10, F_ROW_H, 2.2f,
                                DecoArt.a(bg, (checked ? 0.92f : 0.65f) * p),
                                DecoArt.a(bg, (checked ? 0.88f : 0.58f) * p),
                                DecoArt.a(border, (checked ? 0.90f : 0.62f) * p), p);
                        float dx = fListX + 10.5f;
                        float dy = ry + F_ROW_H * 0.5f;
                        DecoArt.softChamferBox(rows, dx - 3.2f, dy - 3.2f, 6.4f, 6.4f, 1.3f,
                                0, 0, DecoArt.a(checked ? DecoArt.POSTMARK_RED : DecoArt.PAPER_INK_SEPIA, p), p);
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
                popFloatOffset(g, 0.0f, oy);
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

    // ==================== 交互输入 ====================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) return handleFilterClick(mx, my, button);
        if (button != 0) return super.mouseClicked(mx, my, button);
        int sx = (int) mx;
        int sy = (int) my;

        // 1) 屏幕空间控件：顶栏按钮与前景 3D 黄铜阅读台灯底座开关
        if (inRect(sx, sy, closeX, btnY, closeW, btnH)) {
            beginClose();
            return true;
        }
        if (inRect(sx, sy, perfX, btnY, perfW, btnH)) {
            toggleLightweightMode();
            return true;
        }
        if (catalog.hasHistory() && inRect(sx, sy, backX, btnY, backW, btnH)) {
            goBackHistory();
            return true;
        }
        if (backdrop.mouseClicked(mx, my, this.width, this.height)) {
            return true;
        }

        // 屏幕左缘露出的筛选护封边角 / 三阶黄铜搭扣点击直接唤出左拉窥视
        if (hasEnteredDetailStage && !edgePeekActive && cameraPanX > detailStagePanX * 0.45f
                && sx >= 0 && sx <= peekLipW + 16 && sy >= panelY && sy < panelY + panelH) {
            edgePeekActive = true;
            edgeHoverSinceMs = -1L;
            ArchiveSounds.category();
            return true;
        }

        // 2) 转换鼠标坐标至 2D 虚拟桌面世界空间 (worldMx = mx + cameraPanX)
        double worldMx = mx + cameraPanX;
        int x = (int) Math.round(worldMx);
        int y = sy;
        boolean leftColumnOpen = cameraPanX < Math.max(24.0f, detailStagePanX * 0.55f);

        if (leftColumnOpen) {
            if ((collapseBtnW > 0 && inRect(x, y, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH))
                    || inRect(x, y, pocketX + pocketW - 6, panelY + panelH / 2 - 20, 22, 40)) {
                if (selectedEntry != null) {
                    enterDetailStage();
                    ArchiveSounds.category();
                }
                return true;
            }
            if (catalog.hasActiveFilters() && inRect(x, y, resetX, resetY, resetW, resetH)) {
                resetAllFilters();
                enterDetailStage();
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
                    searchBox.mouseClicked(worldMx, my, button);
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
            if (inRect(x, y, catListX - 8, catListY, catListW + 8, catListH)) {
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
        int ticket = rosterTicketAt(worldMx, my);
        if (ticket >= 0) {
            catalog.clearHistory();
            enterDetailStage();
            selectEntry(catalog.filteredEntries().get(ticket), true, false);
            return true;
        }
        int listSbH = computeListScrollbarHeight();
        if (maxListScroll > 0.5f && inRect(x, y, listSbX - 2, listY, SCROLL_W + 4, listSbH)) {
            draggingListSb = true;
            dragStartY = my;
            dragStartScroll = listTargetScroll;
            return true;
        }

        if (selectedEntry != null) {
            int bmIdx = hitTestRightBookmark(x, y);
            if (bmIdx >= 0) {
                jumpToSection(bmIdx, true);
                return true;
            }

            float clampW = Mth.clamp(sheetW * 0.34f, 74.0f, 138.0f);
            float clampCx = sheetX + sheetW * 0.5f;
            if (inRect(x, y, Math.round(clampCx - clampW * 0.52f), sheetY - 18, Math.round(clampW * 1.04f), 32)) {
                enterDetailStage();
                selectedAtMs = Util.getMillis();
                backdrop.triggerCarriageShimmer();
                ArchiveSounds.tab();
                return true;
            }

            if (maxDetailScroll > 0.5f && inRect(x, y, detailSbX - 2, contentY, SCROLL_W + 4, contentH)) {
                draggingDetailSb = true;
                dragStartY = my;
                dragStartScroll = detailTargetScroll;
                anchorJumpLockUntilMs = -1L;
                return true;
            }

            if (inRect(x, y, contentX, contentY, contentW, contentH)) {
                int shopScreenY = contentY - Math.round(detailScroll) + shopChipLocalY;
                if (shopChipW > 0 && shopTabIndex >= 0
                        && inRect(x, y, shopChipLocalX, shopScreenY, shopChipW, shopChipH)) {
                    jumpToSection(shopTabIndex, true);
                    return true;
                }
                int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
                for (int i = 0; i < count; i++) {
                    RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(
                            contentX, contentY, contentW, contentH, detailScroll - tabOffsetY[i]);
                    if (detailTabs.get(i).mouseClicked(worldMx, my, button, vp)) {
                        return true;
                    }
                }
            }
        }
        return true;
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
            int totalH = Math.max(1, computeListScrollTotalHeight());
            int sbH = computeListScrollbarHeight();
            float thumbH = Math.max(SCROLL_MIN_THUMB, sbH * Math.min(1.0f, sbH / (float) totalH));
            float track = Math.max(1.0f, sbH - thumbH);
            listTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxListScroll), 0.0f, maxListScroll);
            listScroll = listTargetScroll;
            return true;
        }
        if (draggingDetailSb && maxDetailScroll > 0.5f && !detailTabs.isEmpty()) {
            int totalH = Math.max(1, unifiedContentHeight);
            float thumbH = Math.max(SCROLL_MIN_THUMB, contentH * Math.min(1.0f, contentH / (float) totalH));
            float track = Math.max(1.0f, contentH - thumbH);
            detailTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxDetailScroll), 0.0f, maxDetailScroll);
            detailScroll = detailTargetScroll;
            anchorJumpLockUntilMs = -1L;
            activeTabIndex = resolveScrollSpySection(
                    detailScroll, maxDetailScroll, contentH, sectionAnchorY, Math.min(detailTabs.size(), MAX_BOOKMARKS));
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
        int wx = (int) Math.round(mx + cameraPanX);
        int wy = (int) my;
        boolean leftColumnOpen = cameraPanX < Math.max(24.0f, detailStagePanX * 0.55f);

        if (leftColumnOpen && inRect(wx, wy, filterX - 10, panelY, filterW + 12, panelH)) {
            if (maxCatScroll > 0.5f) {
                catTargetScroll = Mth.clamp(catTargetScroll - (float) scrollY * (catRowH + catGap) * 1.2f, 0.0f, maxCatScroll);
            } else {
                int next = Mth.clamp(catalog.categoryIndex() + (scrollY < 0 ? 1 : -1),
                        0, RoleArchiveCatalog.CATEGORIES.size() - 1);
                setCategory(next);
            }
            return true;
        }
        if (inRect(wx, wy, rosterX, panelY, rosterW, panelH)) {
            listTargetScroll = Mth.clamp(listTargetScroll - (float) scrollY * (cardH + cardGap) * 1.15f, 0.0f, maxListScroll);
            return true;
        }
        if (selectedEntry != null && !detailTabs.isEmpty()
                && inRect(wx, wy, sheetX + sheetW - 2, panelY, bookmarkOutW + 12, panelH)) {
            int next = Mth.clamp(activeTabIndex + (scrollY < 0 ? 1 : -1), 0, Math.min(MAX_BOOKMARKS, detailTabs.size()) - 1);
            jumpToSection(next, true);
            return true;
        }
        if (selectedEntry != null && inRect(wx, wy, detailX, panelY, detailW + bookmarkOutW, panelH)) {
            anchorJumpLockUntilMs = -1L;
            detailTargetScroll = Mth.clamp(detailTargetScroll - (float) scrollY * 36.0f, 0.0f, maxDetailScroll);
            activeTabIndex = resolveScrollSpySection(
                    detailTargetScroll, maxDetailScroll, contentH, sectionAnchorY, Math.min(detailTabs.size(), MAX_BOOKMARKS));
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
            if (hasEnteredDetailStage) {
                edgePeekActive = true;
            }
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
            int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
            if (count > 0) {
                int d = keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
                jumpToSection(Math.floorMod(activeTabIndex + d, count), true);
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
                enterDetailStage();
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
