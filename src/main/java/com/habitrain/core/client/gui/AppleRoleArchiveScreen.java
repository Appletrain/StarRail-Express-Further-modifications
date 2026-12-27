package com.habitrain.core.client.gui;

import com.mojang.math.Axis;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.client.util.ClientKeyEdgeGuard;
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
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 午夜卧铺 · 列车长机密乘务卷宗（纯净阵营栏 + 职业列表底部唯一搜索框 + 卡牌颜色/文本柔和淡入淡出 + 做旧锈蚀金属卡钳 + 边缘装饰真裁切 + 名字下方章节跳转标签版）。
 */
@Environment(EnvType.CLIENT)
public final class AppleRoleArchiveScreen extends Screen implements RoleIntroduceScreenRefreshAccess {

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final int MAX_BOOKMARKS = 16;
    private static final String MANIFEST_SUBTITLE = "STAR-NIGHT EXPRESS  \u00B7  CONDUCTOR CONFIDENTIAL DOSSIER";

    private static final long OPEN_MS = 280L;
    private static final long CLOSE_MS = 190L;
    static final long ROLE_SWITCH_MS = 340L;
    static final float ROLE_SWITCH_SWAP_POINT = 0.42f;
    private static final long CLAMP_CLICK_MS = 320L;
    private static final long STAMP_SLAM_MS = 220L;
    static final long EDGE_PEEK_DEBOUNCE_MS = 160L;
    private static final long ANCHOR_JUMP_SAFETY_MS = 2500L;
    static final float ANCHOR_JUMP_CONVERGE_EPS = 1.25f;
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

    record TagChipRect(int x, int w) {
    }

    /**
     * 固定宽幅虚拟桌面三栏几何排布（去除阵营左探书签与详情右探书签，将全部右缘富余宽度归还详情卷宗纸面）。
     */
    static ColumnsLayout solveColumns(int screenW, int screenH) {
        boolean compact = ArchiveLamp.isCompactViewport(screenW, screenH);
        float photoScale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        int lampRight = Math.max(0, Math.round(ArchiveLamp.baseOuterRightScreenX(screenW, screenH)));
        int lampBottom = Math.max(0, Math.round(ArchiveLamp.baseOuterBottomScreenY(screenW, screenH)));

        int stageX;
        int headerY;
        int headerH;
        int footerH;
        int panelY;
        int panelH;
        if (compact) {
            stageX = Math.max(18, lampRight + 10);
            headerY = 3;
            headerH = 16;
            footerH = 10;
            panelY = Math.max(headerY + headerH + 10, lampBottom + 10);
            panelH = Math.max(110, screenH - panelY - footerH - 3);
        } else {
            stageX = Math.max(lampRight + 22, Math.round(photoScale * 172.0f));
            headerY = Math.max(9, Math.round(screenH * 0.024f));
            headerH = 22;
            footerH = 16;
            int baseTop = headerY + headerH + 7;
            int fullAvailH = Math.max(120, screenH - baseTop - footerH - 3);
            panelH = Math.max(115, Math.round(fullAvailH * 0.89f));
            panelY = Math.max(lampBottom + 19, baseTop + Math.round((fullAvailH - panelH) * 0.58f));
            int maxFitH = Math.max(115, screenH - panelY - footerH - 4);
            if (panelH > maxFitH) {
                panelH = maxFitH;
            }
        }

        int colGap = compact ? 5 : 9;
        int peekLipW = compact ? 14 : (screenW >= 800 ? 28 : 24);
        int bookmarkOutW = 0;
        int rightDeskPad = compact ? 7 : Math.max(16, Math.round(photoScale * 40.0f));

        int filterW = Mth.clamp(Math.round(screenW * (compact ? 0.242f : 0.224f)), compact ? 96 : 136, 204);
        int rosterW = Mth.clamp(Math.round(screenW * (compact ? 0.268f : 0.252f)), compact ? 106 : 156, 236);

        // 确保首次进入态 (cameraPanX = 0) 下左侧筛选栏与车票名录完整落于当前屏幕视野内
        int leftTwoEnd = stageX + filterW + colGap + rosterW;
        int maxLeftTwoEnd = screenW - (compact ? 12 : 36);
        if (leftTwoEnd > maxLeftTwoEnd) {
            float k = Math.max(0.65f, (maxLeftTwoEnd - stageX - colGap) / (float) Math.max(1, filterW + rosterW));
            filterW = Math.max(compact ? 96 : 126, Math.round(filterW * k));
            rosterW = Math.max(compact ? 100 : 138, Math.round(rosterW * k));
        }

        int detailBudget = screenW - peekLipW - colGap * 2 - rosterW - rightDeskPad;
        if (detailBudget < (compact ? 136 : 210)) {
            int deficit = (compact ? 136 : 210) - detailBudget;
            rosterW = Math.max(compact ? 100 : 136, rosterW - deficit);
            detailBudget = screenW - peekLipW - colGap * 2 - rosterW - rightDeskPad;
        }
        int detailW = Mth.clamp(detailBudget, compact ? 132 : 210, 610);
        if (!compact && detailW <= rosterW) {
            detailW = rosterW + 28;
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
     * 求解右栏顶部 3D 黄铜大夹扣安全宽度，严格保证最高放射扇头不越过顶栏底界（留出 >= 2.5px 桌面净空）。
     */
    static float solveClipboardClampWidth(int sheetW, int sheetY, int headerBottom, boolean compact) {
        float desired = compact
                ? Mth.clamp(sheetW * 0.25f, 40.0f, 56.0f)
                : Mth.clamp(sheetW * 0.34f, 74.0f, 138.0f);
        // clipboardClampTopY = sheetY - drawH * 0.53f, where drawH = clampW * 1.16f * 0.50f = 0.58f * clampW
        float maxAvailRise = Math.max(8.0f, sheetY - (headerBottom + 2.5f));
        float maxSafeW = maxAvailRise / (1.16f * 0.50f * 0.53f);
        return Math.max(24.0f, Math.min(desired, maxSafeW));
    }

    static int solvePeekHotzoneRightX(int peekLipW, int colGap) {
        return peekLipW + Math.min(2, Math.max(0, colGap - 3));
    }

    static boolean hasAnchorJumpConverged(float currentScroll, float targetScroll) {
        return Math.abs(targetScroll - currentScroll) <= ANCHOR_JUMP_CONVERGE_EPS;
    }

    /**
     * 纯函数求解职业切换时的详情页文本淡出与淡入曲线（零纸张抽拉，纯文本柔和淡出 -> 金属卡钳张角峰值切换 -> 新文本淡入）：
     * {@code [0.00, 0.42)}: 旧角色文本从 {@code 1.0 -> 0.0} 平滑淡出；
     * {@code [0.42, 1.00]}: 新角色文本从 {@code 0.0 -> 1.0} 平滑淡入。
     */
    static float computeRoleTextFadeAlpha(float switchProgress01, boolean hadOutgoingRole) {
        float t = DecoArt.clamp01(switchProgress01);
        if (t >= 1.0f) return 1.0f;
        if (!hadOutgoingRole) {
            return DecoArt.easeOutCubic(t);
        }
        if (t < ROLE_SWITCH_SWAP_POINT) {
            float u = t / ROLE_SWITCH_SWAP_POINT;
            return 1.0f - u * u;
        }
        return DecoArt.easeOutCubic((t - ROLE_SWITCH_SWAP_POINT) / (1.0f - ROLE_SWITCH_SWAP_POINT));
    }

    static boolean isShowingOutgoingRoleDuringFade(float switchProgress01, boolean hadOutgoingRole) {
        return hadOutgoingRole && DecoArt.clamp01(switchProgress01) < ROLE_SWITCH_SWAP_POINT;
    }

    /**
     * 纯函数求解置于职业列表（中栏）底部空白皮革插袋区的唯一搜索框矩形 {@code [x, y, w, h]}。
     */
    static int[] solveRosterBottomSearchBox(int rosterX, int rosterW, int panelY, int panelH, boolean compact) {
        int sh = compact ? 14 : 16;
        int padX = compact ? 6 : 9;
        int sx = rosterX + padX;
        int sw = Math.max(48, rosterW - padX * 2);
        int pocketBot = Math.round(panelY + panelH - 5.5f);
        int sy = pocketBot - sh - (compact ? 4 : 6);
        return new int[]{sx, sy, sw, sh};
    }

    /**
     * 纯函数求解名字与阵营信息下方的章节跳转标签横排坐标（确保任意数量标签单排自适应不溢出 {@code contentW}）。
     */
    static List<TagChipRect> solveSectionTagStrip(int contentX, int contentW, int[] rawLabelWidths, boolean compact) {
        if (rawLabelWidths == null || rawLabelWidths.length == 0) return List.of();
        int n = rawLabelWidths.length;
        float textScale = compact ? TicketArt.crisp(0.76f) : TicketArt.crisp(0.84f);
        int gap = compact ? 3 : 5;
        int padX = compact ? 11 : 16;
        int minW = compact ? 24 : 34;
        int maxW = compact ? 66 : 92;

        int[] widths = new int[n];
        int totalW = (n - 1) * gap;
        for (int i = 0; i < n; i++) {
            widths[i] = Mth.clamp(Math.round(rawLabelWidths[i] * textScale) + padX, minW, maxW);
            totalW += widths[i];
        }
        if (totalW > contentW && n > 1) {
            gap = Math.max(2, gap - 2);
            int availForChips = Math.max(n * 14, contentW - (n - 1) * gap);
            int sumChipW = totalW - (n - 1) * (compact ? 3 : 5);
            float k = availForChips / (float) Math.max(1, sumChipW);
            for (int i = 0; i < n; i++) {
                widths[i] = Math.max(14, Math.round(widths[i] * k));
            }
        }
        List<TagChipRect> out = new ArrayList<>(n);
        int cx = contentX;
        for (int i = 0; i < n; i++) {
            int w = (i == n - 1) ? Math.min(widths[i], Math.max(12, contentX + contentW - cx)) : widths[i];
            out.add(new TagChipRect(cx, w));
            cx += w + gap;
        }
        return out;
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

    /**
     * 判定首次打开档案界面时是否直接切入右侧详细介绍视角。
     */
    static boolean shouldStartInDetailStage(boolean gameRunning, boolean hasPlayerRole, boolean hasSelectedEntry) {
        return gameRunning && hasPlayerRole && hasSelectedEntry;
    }

    static boolean shouldStartInDetailStage(boolean gameRunningOrPostRound,
                                            boolean hasPlayerOrInspectedRole,
                                            boolean hasExplicitTarget,
                                            boolean fromPassengerManifest,
                                            boolean hasSelectedEntry) {
        if (!hasSelectedEntry) {
            return false;
        }
        if (fromPassengerManifest && hasExplicitTarget) {
            return true;
        }
        return gameRunningOrPostRound && (hasPlayerOrInspectedRole || hasExplicitTarget);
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

    static boolean isTargetingOtherExplicitEntry(@Nullable SRERole requestedInitialRole,
                                                 boolean hasExplicitModifierTarget,
                                                 @Nullable SRERole liveRole) {
        return hasExplicitModifierTarget
                || (requestedInitialRole != null
                && (liveRole == null || !RoleUtils.compareRole(requestedInitialRole, liveRole)));
    }

    static RoleArchiveCatalog.FilterMode resolveInitialFilterMode(boolean canUseCurrentMode,
                                                                  boolean preferCurrentMode,
                                                                  boolean hasInspectedTarget,
                                                                  boolean targetsOtherExplicitEntry) {
        if (canUseCurrentMode && preferCurrentMode && !hasInspectedTarget && !targetsOtherExplicitEntry) {
            return RoleArchiveCatalog.FilterMode.CURRENT;
        }
        return RoleArchiveCatalog.FilterMode.ALL;
    }

    private final @Nullable Screen parent;
    private final @Nullable SRERole inspectedTargetRole;
    private final @Nullable SRERole requestedInitialRole;
    private final boolean hasExplicitModifierTarget;
    private final boolean hasExplicitTarget;
    private final boolean preferCurrentMode;
    private boolean initialModeResolved = false;
    private final RoleArchiveCatalog catalog = new RoleArchiveCatalog();
    private final RoleArchiveBackdrop backdrop = new RoleArchiveBackdrop();
    private final RoleArchiveEdgeFx edgeFx = new RoleArchiveEdgeFx();

    private @Nullable Object selectedEntry;
    private @Nullable Object displayedDetailEntry;

    // 2D 虚拟桌面连续水平镜头偏移系统（左缘 160ms 防抖悬停微左拉窥视，严格限制在 peekLipW+2 内不侵入中栏车票）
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
    private boolean jumpingToAnchor = false;
    private long anchorJumpSafetyUntilMs = -1L;

    // 340ms 纯文本淡出淡入过渡期间保留的上一角色文本快照（零抽纸动画）
    private @Nullable Object previousDetailEntry;
    private final List<RoleArchiveTabs.Tab> previousDetailTabs = new ArrayList<>();
    private final int[] previousTabOffsetY = new int[MAX_BOOKMARKS];
    private int previousEndMarkLocalY;
    private float previousDetailScroll;
    private int previousActiveTabIndex;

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
    private float clampHover;
    private float stampHover;

    // 角色切换纯文本淡出淡入与顶部做旧金属卡钳「打开 -> 页面切换 -> 闭合」机械时序
    private long roleSwitchAtMs = -1L;
    private long clampClickAtMs = -1L;
    private boolean hadPreviousDossier;

    private final float[] catHover = new float[RoleArchiveCatalog.CATEGORIES.size()];
    private final float[] bookmarkHover = new float[MAX_BOOKMARKS];
    private final float[] bookmarkActiveAnim = new float[MAX_BOOKMARKS];
    private int hoveredBookmarkIdx = -1;
    private final float[] btnHover = new float[3];
    private final Map<Object, Float> cardHover = new HashMap<>();
    private final Map<Object, Float> cardSelectAnim = new HashMap<>();
    private boolean lightweight;
    private boolean suppressHoverForShowcase;
    private float frozenUnfoldProgressForShowcase = -1.0f;
    private float motionScale = 1.0f;

    private float offX;
    private float offY;

    private EditBox searchBox;
    private boolean compact;
    private int stageX, stageW, colGap, headerY, headerH, footerH;
    private int panelY, panelH, pad, colHeadH;
    private int peekLipW, bookmarkOutW;
    private int filterX, filterW, rosterX, rosterW, detailX, detailW;

    private int pocketX, pocketW;
    private int pocketLipH;
    private int sheetX, sheetY, sheetW, sheetH;

    // 左栏（阵营分类护封 + 局内本局/全部模式切换条）
    private int collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH;
    private int resetX, resetY, resetW, resetH;
    private int modeBarX, modeBarY, modeBarW, modeBarH, modeCurW, modeAllW;
    private float modeCurHover, modeAllHover;
    private int catListX, catListY, catListW, catListH, catSbX, catRowH, catGap;

    // 中栏（固定顺序锯齿打孔车票名录 + 底部空白皮袋区的唯一搜索框 + 局内顶部本局/全部快捷切换钮）
    private int rosterModeBtnX, rosterModeBtnY, rosterModeBtnW, rosterModeBtnH;
    private float rosterModeHover;
    private int searchX, searchY, searchW, searchH, clearX, clearY, clearSize;
    private int listX, listY, listW, listH, listSbX, listScissorTop, cardH, cardGap;
    private int emptyResetX, emptyResetY, emptyResetW, emptyResetH;

    // 右栏（内廓真裁切棉浆档案长卷 + 名字与阵营下方的章节跳转标签栏）
    private int heroW, heroTopH, tagBarLocalY, tagBarH;
    private int idX, idY, idW, idH;
    private @Nullable SRERole displayedIdRole;
    private long copiedIdUntil;
    private List<TagChipRect> tagChipRects = List.of();
    private int contentX, contentY, contentW, contentH, detailSbX;

    // 顶栏按钮（固定在屏幕空间右上角，渲染与点击均位于最顶层 HUD）
    private int backX, perfX, closeX, btnY, btnH, backW, perfW, closeW;

    public AppleRoleArchiveScreen(RoleIntroScreenRegistry.Request request) {
        super(Component.translatable("screen.habitrain_core.role_archive.title"));
        this.parent = request != null ? request.parent() : null;
        this.requestedInitialRole = request != null && RoleArchiveCatalog.visible(request.initialRole())
                ? request.initialRole() : null;
        this.hasExplicitModifierTarget = request != null && request.initialModifier() != null;
        this.hasExplicitTarget = this.requestedInitialRole != null || this.hasExplicitModifierTarget;
        this.preferCurrentMode = request != null && request.preferCurrentMode();
        SRERole spectatorRole = RoleArchiveSpectatorTarget.resolve(request);
        if (!RoleArchiveCatalog.visible(spectatorRole)) spectatorRole = null;
        this.inspectedTargetRole = spectatorRole;
        catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
        if (spectatorRole != null) {
            catalog.setPinnedVisibleRole(spectatorRole);
            this.selectedEntry = catalog.normalizeEntry(spectatorRole);
        } else if (request != null) {
            if (request.initialRole() != null) {
                // 即使带有 parent（例如从乘员舱单点击直跳），也必须 pin 住目标角色，确保孤立/特殊动态角色可被解析定位
                catalog.setPinnedVisibleRole(request.initialRole());
                this.selectedEntry = catalog.normalizeEntry(request.initialRole());
            } else if (request.initialModifier() != null) {
                this.selectedEntry = request.initialModifier();
            }
        }
        this.hasEnteredDetailStage = false;
        this.edgePeekActive = false;
    }

    @Nullable Screen parentScreen() {
        return parent;
    }

    boolean isInDetailStageForTest() {
        return hasEnteredDetailStage && !edgePeekActive;
    }

    @Nullable Object selectedEntryForTest() {
        return selectedEntry;
    }

    RoleArchiveCatalog catalogForTest() {
        return catalog;
    }

    boolean isLampOnForTest() {
        return backdrop.lamp().isLampOn();
    }

    void setLampOnForShowcase(boolean on) {
        backdrop.lamp().setLampOn(on, true);
    }

    @Override
    protected void init() {
        super.init();
        lightweight = ClientVisualPreferences.isLowMotionEnabled();
        ClientPersonalLoadoutTracker.tick(this.minecraft);
        SRERole liveRole = RoleArchiveCatalog.currentPlayerRole(this.minecraft);
        boolean canCurrent = RoleArchiveCatalog.canUseCurrentMode(this.minecraft);
        if (!initialModeResolved) {
            initialModeResolved = true;
            boolean targetsOtherExplicitEntry = isTargetingOtherExplicitEntry(
                    requestedInitialRole, hasExplicitModifierTarget, liveRole);
            catalog.setMode(resolveInitialFilterMode(
                    canCurrent, preferCurrentMode, inspectedTargetRole != null, targetsOtherExplicitEntry));
        } else if (!canCurrent && catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT) {
            catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
        }

        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);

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
        clearPreviousDossierSnapshot();
        if (selectedEntry != null) {
            cardSelectAnim.put(selectedEntry, 1.0f);
        }
        edgeFx.onEntryChanged(selectedEntry, Util.getMillis());

        computeLayout();
        if (!initialStageResolved) {
            initialStageResolved = true;
            boolean hasFocusedRole = RoleArchiveCatalog.visible(liveRole) || matchedInspectedTarget;
            boolean gameOrPostRound = RoleArchiveCatalog.isGameRunning()
                    || io.wifi.starrailexpress.client.gui.RoundTextRenderer.endTime > 0;
            boolean fromManifest = parent instanceof ApplePassengerManifestScreen;
            if (shouldStartInDetailStage(gameOrPostRound, hasFocusedRole, hasExplicitTarget, fromManifest, selectedEntry != null)) {
                this.hasEnteredDetailStage = true;
                this.edgePeekActive = false;
                this.edgeHoverSinceMs = -1L;
            }
        }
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
        catalog.clearHistory();
        selectEntry(target, false, false);
        this.roleSwitchAtMs = -1L;
        this.clampClickAtMs = -1L;
        clearPreviousDossierSnapshot();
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

    void setCategoryForShowcase(int categoryIdx) {
        catalog.setCategoryIndex(Mth.clamp(categoryIdx, 0, RoleArchiveCatalog.CATEGORIES.size() - 1));
        applyListChange(true);
    }

    void navigateCrossLinkForShowcase(@Nullable Object target) {
        if (target == null) return;
        this.initialStageResolved = true;
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        this.cameraPanX = this.detailStagePanX;
        navigateCrossLink(target);
        this.roleSwitchAtMs = -1L;
        this.clampClickAtMs = -1L;
        clearPreviousDossierSnapshot();
    }

    void jumpToSectionImmediateForShowcase(int sectionIdx) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        if (sectionIdx < 0 || sectionIdx >= count) return;
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        this.cameraPanX = this.detailStagePanX;
        recomputeDetailScrollBounds();
        activeTabIndex = sectionIdx;
        detailTargetScroll = Mth.clamp(sectionAnchorY[sectionIdx], 0.0f, maxDetailScroll);
        detailScroll = detailTargetScroll;
        jumpingToAnchor = false;
    }

    void setSuppressHoverForShowcase(boolean suppress) {
        this.suppressHoverForShowcase = suppress;
    }

    void setDetailScrollImmediateForShowcase(float scrollPx) {
        recomputeDetailScrollBounds();
        this.detailTargetScroll = Mth.clamp(scrollPx, 0.0f, maxDetailScroll);
        this.detailScroll = this.detailTargetScroll;
        this.jumpingToAnchor = false;
    }

    void clearFrozenUnfoldForShowcase() {
        this.frozenUnfoldProgressForShowcase = -1.0f;
        this.roleSwitchAtMs = -1L;
        this.clampClickAtMs = -1L;
        clearPreviousDossierSnapshot();
    }

    void triggerMidUnfoldForShowcase(@Nullable Object nextTarget, float switchProgress01) {
        if (nextTarget == null) return;
        this.initialStageResolved = true;
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        this.cameraPanX = this.detailStagePanX;
        selectEntry(nextTarget, false, false);
        scrollSelectedIntoView(true);
        this.frozenUnfoldProgressForShowcase = Mth.clamp(switchProgress01, 0.02f, 0.95f);
        long elapsed = Math.round(this.frozenUnfoldProgressForShowcase * ROLE_SWITCH_MS);
        this.roleSwitchAtMs = Util.getMillis() - elapsed;
    }

    private void enterDetailStage() {
        this.hasEnteredDetailStage = true;
        this.edgePeekActive = false;
        this.edgeHoverSinceMs = -1L;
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

        // ---- 左栏：无左侧探出书签、无上半部搜索框与模式选择的纯净阵营分类栏 ----
        pocketX = filterX;
        pocketW = Math.max(64, filterW);
        int pPad = compact ? 5 : 8;

        collapseBtnH = compact ? 11 : 12;
        collapseBtnW = selectedEntry != null ? (compact ? 13 : 15) : 0;
        collapseBtnX = pocketX + pocketW - pPad - collapseBtnW;
        collapseBtnY = panelY + pad + (colHeadH - collapseBtnH) / 2 + 1;

        Component resetLabel = Component.translatable("screen.habitrain_core.role_archive.reset");
        resetW = this.font.width(resetLabel) + 10;
        resetH = compact ? 11 : 12;
        resetX = (collapseBtnW > 0 ? collapseBtnX - 3 : pocketX + pocketW - pPad) - resetW;
        resetY = collapseBtnY;

        boolean canCurrentMode = RoleArchiveCatalog.canUseCurrentMode(this.minecraft);
        if (canCurrentMode) {
            modeBarX = pocketX + pPad;
            modeBarY = panelY + pad + colHeadH + (compact ? 4 : 6);
            modeBarW = Math.max(48, pocketW - pPad * 2);
            modeBarH = compact ? 13 : 15;
            int modeGap = compact ? 2 : 3;
            modeCurW = Math.max(22, (modeBarW - modeGap) / 2);
            modeAllW = Math.max(22, modeBarW - modeGap - modeCurW);
        } else {
            modeBarX = pocketX + pPad;
            modeBarY = panelY + pad + colHeadH;
            modeBarW = 0;
            modeBarH = 0;
            modeCurW = 0;
            modeAllW = 0;
        }

        catListX = pocketX;
        catListY = panelY + pad + colHeadH + (compact ? 6 : 8) + (modeBarH > 0 ? modeBarH + (compact ? 4 : 5) : 0);
        catListH = Math.max(36, panelY + panelH - pad - 5 - catListY);
        int nCats = RoleArchiveCatalog.CATEGORIES.size();
        catGap = compact ? 2 : 3;
        int minCatH = compact ? 14 : 18;
        int maxCatH = compact ? 20 : 25;
        catRowH = Mth.clamp((catListH - (nCats - 1) * catGap) / nCats, minCatH, maxCatH);
        boolean catNeedsScroll = nCats * (catRowH + catGap) - catGap > catListH;
        catSbX = pocketX + pocketW - pPad - SCROLL_W;
        catListW = Math.max(50, pocketW - (catNeedsScroll ? SCROLL_W + 4 : 0));

        // ---- 中栏：固定顺序锯齿打孔车票名录 + 置于列表底部空白皮袋区的唯一搜索框 ----
        if (canCurrentMode) {
            Component toggleLabel = Component.translatable(catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT
                    ? "screen.habitrain_core.role_archive.mode_all_short"
                    : "screen.habitrain_core.role_archive.mode_current_short");
            rosterModeBtnH = compact ? 11 : 12;
            rosterModeBtnW = Math.min(Math.max(36, rosterW / 2 - 4), this.font.width(toggleLabel) + (compact ? 8 : 10));
            rosterModeBtnX = rosterX + rosterW - pad - rosterModeBtnW;
            rosterModeBtnY = panelY + pad + (colHeadH - rosterModeBtnH) / 2 + 1;
        } else {
            rosterModeBtnX = 0;
            rosterModeBtnY = 0;
            rosterModeBtnW = 0;
            rosterModeBtnH = 0;
        }
        listX = rosterX + pad;
        listScissorTop = Math.max(0, Math.round(panelY + pad + colHeadH + 2.8f));
        listY = panelY + pad + colHeadH + (compact ? 6 : 8);
        listW = Math.max(44, rosterW - pad * 2 - SCROLL_W - 4);
        cardH = Mth.clamp(Math.round(listW * 0.415f), compact ? 31 : 41, compact ? 42 : 55);
        cardGap = -Math.round(cardH * 0.255f);

        int[] sBox = solveRosterBottomSearchBox(rosterX, rosterW, panelY, panelH, compact);
        searchX = sBox[0];
        searchY = sBox[1];
        searchW = sBox[2];
        searchH = sBox[3];
        clearSize = 10;
        clearX = searchX + searchW - clearSize - 2;
        clearY = searchY + (searchH - clearSize) / 2;

        pocketLipH = Math.max(searchH + (compact ? 14 : 19), Math.round(cardH * (compact ? 0.96f : 1.08f)));
        listH = Math.max(40, searchY - (compact ? 4 : 6) - listY);
        listSbX = rosterX + rosterW - pad - SCROLL_W + 1;

        emptyResetW = Math.min(listW - 4, this.font.width(resetLabel) + 18);
        emptyResetH = 15;
        emptyResetX = listX + (listW - emptyResetW) / 2;
        emptyResetY = listY + Math.max(18, listH / 2 + 12);

        // ---- 右栏：内廓真裁切棉浆档案长卷 + 名字与阵营下方的章节跳转标签栏 ----
        int sheetMarginX = compact ? 4 : 8;
        int sheetMarginTop = compact ? 7 : 10;
        int sheetMarginBot = compact ? 6 : 10;
        sheetX = detailX + sheetMarginX;
        sheetY = panelY + sheetMarginTop;
        sheetW = Math.max(108, detailW - sheetMarginX * 2);
        sheetH = Math.max(84, panelH - sheetMarginTop - sheetMarginBot - 2);

        // 安全内边距避开四角内凹花饰与左右腰部菱形龛位，并为滚动条预留独立内轨
        int innerPadX = compact ? 13 : 19;
        int innerPadTop = compact ? 13 : 17;
        int innerPadBot = compact ? 12 : 17;
        contentX = sheetX + innerPadX;
        contentY = sheetY + innerPadTop;
        detailSbX = sheetX + sheetW - (compact ? 11 : 15) - SCROLL_W;
        contentW = Math.max(60, detailSbX - (compact ? 4 : 6) - contentX);
        contentH = Math.max(40, sheetY + sheetH - innerPadBot - contentY);

        heroW = contentW;
        heroTopH = compact ? 50 : 64;
        tagBarH = compact ? 13 : 16;
        tagBarLocalY = heroTopH + (compact ? 3 : 5);

        // ---- 顶栏按钮（锁定屏幕右上角，不受 cameraPanX 影响） ----
        btnH = compact ? 14 : 16;
        btnY = headerY + (headerH - btnH) / 2;
        closeW = btnH;
        int rightScreenMargin = compact ? 8 : 18;
        closeX = this.width - rightScreenMargin - closeW;
        refreshHeaderButtonWidths();
    }

    private void syncSearchBoxGeometry() {
        if (searchBox == null) return;
        searchBox.setX(searchX + 14);
        searchBox.setY(searchY + (searchH - 8) / 2);
        int fieldWidth = Math.max(20, searchW - 26);
        if (searchBox.getWidth() != fieldWidth) {
            searchBox.setWidth(fieldWidth);
            fitSearchHint();
        }
        boolean enabled = closingAtMs < 0L;
        searchBox.visible = true;
        searchBox.active = enabled;
    }

    private void refreshHeaderButtonWidths() {
        Component perfLabel = Component.translatable(lightweight
                ? "screen.habitrain_core.role_archive.mode_light"
                : "screen.habitrain_core.role_archive.mode_full");
        perfW = Math.max(compact ? 54 : 58, this.font.width(perfLabel) + (compact ? 12 : 16));
        perfX = closeX - perfW - (compact ? 4 : 5);
        Component backLabel = Component.translatable("screen.habitrain_core.role_archive.back",
                Math.max(1, catalog.historyDepth()));
        backW = Math.max(compact ? 50 : 54, this.font.width(backLabel) + (compact ? 12 : 16));
        backX = perfX - backW - (compact ? 4 : 5);
    }

    private void fitSearchHint() {
        // EditBox clips input but draws the translated hint at its full width.
        Component hint = Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.GRAY);
        searchBox.setHint(TicketArt.fit(this.font, hint, searchBox.getWidth()));
    }

    private void initSearchBoxes() {
        String existing = searchBox != null ? searchBox.getValue() : catalog.searchQuery();
        if (searchBox != null) removeWidget(searchBox);
        searchBox = new EditBox(this.font, searchX + 14, searchY + (searchH - 8) / 2,
                Math.max(20, searchW - 26), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(256);
        fitSearchHint();
        searchBox.setTextColor(DecoArt.INK_BRIGHT);
        searchBox.setValue(existing);
        searchBox.setResponder(this::onSearchChanged);
        addWidget(searchBox);
    }

    @Override
    public void habitrain$refreshRoleExtensions() {
        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);
        recomputeCategoryScrollBounds();
        recomputeListScrollBounds();
        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (selectedEntry == null) {
                displayedDetailEntry = null;
                clearPreviousDossierSnapshot();
            }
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
        clearPreviousDossierSnapshot();
        backdrop.close();
        super.removed();
    }

    @Override
    public void onClose() {
        beginClose();
    }

    private void beginClose() {
        if (closingAtMs >= 0L || (!animated() && !LightMotion.enabled())) {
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
        return closingAtMs < 0L;
    }

    // ==================== 数据联动 ====================

    private void onSearchChanged(String text) {
        catalog.setSearchQuery(text);
        applyListChange(true);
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
        Object first = catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().getFirst();
        if (searchBox != null) {
            searchBox.setTextColor(first == null && !catalog.searchQuery().isEmpty() ? 0xFFFF9A8E : DecoArt.INK_BRIGHT);
        }
        if (first instanceof SRERole role && RoleArchiveCatalog.identifierRank(catalog.searchQuery(), role.identifier()) < 2) {
            selectEntry(first, false, false);
            // The same role can remain selected after searching while another chapter is scrolled into view.
            if (detailTargetScroll > 0.0f || detailScroll > 0.0f) jumpToSection(0, false);
        } else if (selectedEntry != null && !catalog.filteredEntries().contains(selectedEntry)) {
            catalog.clearHistory();
            selectEntry(first, false, false);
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

    private void setFilterMode(RoleArchiveCatalog.FilterMode nextMode) {
        if (nextMode == null) return;
        if (nextMode == RoleArchiveCatalog.FilterMode.CURRENT && !RoleArchiveCatalog.canUseCurrentMode(this.minecraft)) {
            return;
        }
        ClientPersonalLoadoutTracker.tick(this.minecraft);
        if (catalog.mode() == nextMode) return;
        catalog.setMode(nextMode);
        if (nextMode == RoleArchiveCatalog.FilterMode.CURRENT) {
            catalog.setCategoryIndex(0);
            if (!catalog.searchQuery().isEmpty()) {
                catalog.setSearchQuery("");
                if (searchBox != null) {
                    searchBox.setResponder(s -> {});
                    searchBox.setValue("");
                    searchBox.setTextColor(DecoArt.INK_BRIGHT);
                    searchBox.setResponder(this::onSearchChanged);
                }
            }
        }
        computeLayout();
        applyListChange(false);
        if (nextMode == RoleArchiveCatalog.FilterMode.CURRENT) {
            SRERole liveRole = RoleArchiveCatalog.currentPlayerRole(this.minecraft);
            Object normLive = catalog.normalizeEntry(liveRole);
            Object matchedLive = findMatchingEntry(catalog.filteredEntries(), normLive);
            if (matchedLive != null && !matchedLive.equals(selectedEntry)) {
                selectEntry(matchedLive, false, false);
                scrollSelectedIntoView(true);
            }
        }
        scrollCategoryIntoView(false);
        backdrop.triggerCarriageShimmer();
        ArchiveSounds.category();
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
        float pocketClearBottom = Math.min(pocketMouthLeftY() + 6.0f, searchY - (compact ? 2.5f : 4.0f));
        return Math.max(cardH, pocketClearBottom - listY);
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
            tagChipRects = List.of();
            return;
        }
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        boolean showSectionTags = count > 1;
        if (showSectionTags) {
            int[] rawLabelW = new int[count];
            for (int i = 0; i < count; i++) {
                rawLabelW[i] = this.font.width(detailTabs.get(i).shortBookmarkTitle());
            }
            tagChipRects = solveSectionTagStrip(contentX, contentW, rawLabelW, compact);
        } else {
            tagChipRects = List.of();
        }

        int heroBlockSpan = showSectionTags
                ? (tagBarLocalY + tagBarH + (compact ? 9 : 13))
                : (heroTopH + (compact ? 8 : 12));
        int sectionGap = compact ? 13 : 19;
        int stickyOffset = showSectionTags ? (tagBarH + (compact ? 6 : 9)) : 4;
        int cursor = heroBlockSpan;
        for (int i = 0; i < count; i++) {
            RoleArchiveTabs.Tab tab = detailTabs.get(i);
            tab.layout(this.font, contentW);
            tabOffsetY[i] = cursor;
            sectionAnchorY[i] = (i == 0) ? 0 : Math.max(0, cursor - stickyOffset);
            cursor += tab.contentHeight() + (i + 1 < count ? sectionGap : 0);
        }
        endMarkLocalY = cursor + (compact ? 8 : 12);
        unifiedContentHeight = endMarkLocalY + (compact ? 10 : 16);
        maxDetailScroll = Math.max(0.0f, unifiedContentHeight - contentH);
        detailTargetScroll = Mth.clamp(detailTargetScroll, 0.0f, maxDetailScroll);
        detailScroll = Mth.clamp(detailScroll, 0.0f, maxDetailScroll);
    }

    private void snapshotPreviousDossier() {
        if (displayedDetailEntry == null || detailTabs.isEmpty()) {
            clearPreviousDossierSnapshot();
            return;
        }
        previousDetailEntry = displayedDetailEntry;
        previousDetailTabs.clear();
        previousDetailTabs.addAll(detailTabs);
        System.arraycopy(tabOffsetY, 0, previousTabOffsetY, 0, MAX_BOOKMARKS);
        previousEndMarkLocalY = endMarkLocalY;
        previousDetailScroll = detailScroll;
        previousActiveTabIndex = activeTabIndex;
        hadPreviousDossier = true;
    }

    private void clearPreviousDossierSnapshot() {
        previousDetailEntry = null;
        previousDetailTabs.clear();
        hadPreviousDossier = false;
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
        if (normalized != null && (animated() || LightMotion.enabled()) && openedAtMs >= 0L) {
            snapshotPreviousDossier();
            roleSwitchAtMs = now;
        } else {
            roleSwitchAtMs = -1L;
            clearPreviousDossierSnapshot();
        }

        selectedEntry = normalized;
        copiedIdUntil = 0L;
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
        if (detailTarget != null) {
            detailTabs.addAll(RoleArchiveTabs.buildFor(detailTarget, this::navigateCrossLink));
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
        jumpingToAnchor = false;
        if (playSound) ArchiveSounds.tab();
    }

    /** 点击右侧立体索引书签或快捷键跳转至长卷对应章节锚点（基于收敛阈值解锁 Scroll-Spy，杜绝长距回跳）。 */
    private void jumpToSection(int next, boolean playSound) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        if (next < 0 || next >= count) return;
        enterDetailStage();
        activeTabIndex = next;
        detailTargetScroll = Mth.clamp(sectionAnchorY[next], 0.0f, maxDetailScroll);
        if (!animated() || hasAnchorJumpConverged(detailScroll, detailTargetScroll)) {
            detailScroll = detailTargetScroll;
            jumpingToAnchor = false;
        } else {
            jumpingToAnchor = true;
            anchorJumpSafetyUntilMs = Util.getMillis() + ANCHOR_JUMP_SAFETY_MS;
        }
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
        if (animated() && openedAtMs >= 0L) {
            snapshotPreviousDossier();
            roleSwitchAtMs = Util.getMillis();
        } else {
            roleSwitchAtMs = -1L;
            clearPreviousDossierSnapshot();
        }
        selectedEntry = catalog.normalizeEntry(step.entry());
        if (selectedEntry != null) {
            displayedDetailEntry = selectedEntry;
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
        lightweight = ClientVisualPreferences.toggleLowMotion();
        refreshHeaderButtonWidths();
        ArchiveSounds.toggle();
    }

    private int peekHotzoneRightScreenX() {
        return solvePeekHotzoneRightX(peekLipW, colGap);
    }

    // ==================== 渲染管线 ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        lightweight = ClientVisualPreferences.isLowMotionEnabled();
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

        boolean light = lightweight && !LightMotion.disabled();
        float openProgress = light ? LightMotion.enter(t, 190) : anim ? DecoArt.easeOutCubic(DecoArt.window(t, 0L, OPEN_MS)) : 1.0f;
        float closeProgress = 0.0f;
        if (closingAtMs >= 0L) {
            long ct = now - closingAtMs;
            closeProgress = light ? LightMotion.enter(ct, CLOSE_MS) : anim ? DecoArt.easeInCubic(DecoArt.window(ct, 0L, CLOSE_MS)) : 1.0f;
            if (ct >= CLOSE_MS && !closeDispatched && this.minecraft != null) {
                this.minecraft.tell(this::finishClose);
            }
        }
        float overlay = openProgress * (1.0f - closeProgress);

        Object accentTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;
        currentAccent = DecoArt.mix(currentAccent, RoleArchiveCatalog.accentColor(accentTarget), Math.min(1.0f, dt * 12.0f));
        int detailFluoRgb = DecoArt.computeFluorescentPalette(accentTarget).neonRgb();
        ArchiveMaterial.setRenderContext(detailFluoRgb, 0.0f, 0.0f);
        int targetCount = catalog.filteredEntries().size();
        displayCount = (displayCount < 0.0f || !anim) ? targetCount : DecoArt.approach(displayCount, targetCount, dt, 15.0f);

        boolean live = interactive() && !suppressHoverForShowcase;
        int hmx = live ? mouseX : -10000;
        int hmy = live ? mouseY : -10000;

        // ---- 2D 虚拟桌面镜头平移与左缘 160ms 防抖悬停窥视控制 ----
        updateCameraEdgePeek(now, live, mouseX, mouseY);
        float targetPanX = (!hasEnteredDetailStage || edgePeekActive || selectedEntry == null) ? 0.0f : detailStagePanX;
        cameraPanX = anim ? approachPrecise(cameraPanX, targetPanX, dt, CAMERA_PAN_RATE) : targetPanX;
        syncSearchBoxGeometry();

        stepScrolls(now, dt);
        ArchiveHardware3D.updateCursor(hmx, hmy);

        // 单帧 3D 深度区间分配
        ArchiveHardware3D.beginFrame3D();
        try {
            // ---- 1) 远景：四角压暗的美国胡桃木桌面 + 3D 台灯实时方向与 70% 宽幅聚光场 / 关灯列车车窗动态月光场求值 ----
            this.renderBackground(g, mouseX, mouseY, delta);
            backdrop.renderDesk(g, this.width, this.height, hmx, hmy, dt, timeSec, openProgress, overlay, anim, lightweight);
            edgeFx.renderUnderlay(g, this.width, this.height, now, timeSec, overlay, lightweight);

            // ---- 2) 中景：虚拟桌面镜头平移台账层 + 做旧锈蚀金属五金 + 纯颜色淡入淡出车票堆 + 内廓真裁切连续长卷 ----
            if (overlay > 0.01f) {
                int liftY = light ? 0 : Math.round((1.0f - overlay) * 6.0f);
                int adjMy = hmy - liftY;

                int worldMx = live ? Math.round(mouseX + cameraPanX) : -10000;
                float panRatio = detailStagePanX > 1.0f ? Mth.clamp(cameraPanX / detailStagePanX, 0.0f, 1.0f) : 0.0f;
                float unlatchProgress = 1.0f - panRatio;

                boolean frozenSwitch = frozenUnfoldProgressForShowcase >= 0.0f && selectedEntry != null;
                long sinceSwitch = roleSwitchAtMs < 0L ? 10_000L : Math.max(0L, now - roleSwitchAtMs);
                long switchDuration = light ? 180L : ROLE_SWITCH_MS;
                boolean switching = frozenSwitch || ((anim || light) && sinceSwitch < switchDuration && selectedEntry != null);
                if (!switching && hadPreviousDossier) {
                    clearPreviousDossierSnapshot();
                }
                float rawSwitch01 = frozenSwitch
                        ? frozenUnfoldProgressForShowcase
                        : (switching ? (sinceSwitch / (float) switchDuration) : 1.0f);

                long sinceClampClick = clampClickAtMs < 0L ? 10_000L : Math.max(0L, now - clampClickAtMs);
                float clampCycle01 = switching
                        ? rawSwitch01
                        : ((anim && sinceClampClick < CLAMP_CLICK_MS) ? (sinceClampClick / (float) CLAMP_CLICK_MS) : 1.0f);

                pushFloatOffset(g, -cameraPanX, liftY);
                try {
                    float binderX = stageX;
                    float binderW = (stageX + stageW) - binderX;
                    float spineX = detailX - colGap * 0.5f;
                    DecoArt.drawOpenLedger(g, binderX, panelY, binderW, panelH, spineX, overlay, lightweight);

                    renderFilterColumn(g, worldMx, adjMy, dt, unlatchProgress, overlay);

                    renderRosterColumn(g, worldMx, adjMy, delta, now, dt, overlay);

                    renderDetailColumn(g, worldMx, adjMy, now, dt, overlay, rawSwitch01, clampCycle01);
                } finally {
                    popFloatOffset(g, -cameraPanX, liftY);
                }

                // ---- 2.4) 光路门控空气悬浮微尘丁达尔层（开灯态）与前方列车车窗月光空气薄雾（关灯态） ----
                backdrop.renderAtmosphericDust(g, this.width, this.height, dt, timeSec, overlay, lightweight);
                backdrop.renderNocturnalWindowAirShaft(g, this.width, this.height, overlay, lightweight);

                // ---- 2.5) 前景：悬挑 3D 旋压拉丝黄铜阅读台灯 ----
                backdrop.renderLampForeground(g, this.width, this.height, hmx, hmy, overlay);

                // ---- 2.6) 屏幕空间顶栏与底栏 HUD ----
                ArchiveHardware3D.clearDepthBarrier();
                pushFloatOffset(g, 0.0f, liftY);
                try {
                    renderHeader(g, hmx, adjMy, dt, overlay);
                    renderFooter(g, overlay);
                } finally {
                    popFloatOffset(g, 0.0f, liftY);
                }

                if (live) {
                    renderScreenTooltips(g, mouseX, mouseY, liftY);
                }
            }
        } finally {
            ArchiveHardware3D.endFrame3D();
        }
    }

    private void updateCameraEdgePeek(long now, boolean live, int screenMx, int screenMy) {
        if (!live || !hasEnteredDetailStage || selectedEntry == null || detailStagePanX <= 2.0f) {
            edgeHoverSinceMs = -1L;
            return;
        }
        int peekMaxX = peekHotzoneRightScreenX();
        if (!edgePeekActive) {
            boolean onLamp = backdrop.lamp().hitTest(screenMx, screenMy, this.width, this.height);
            boolean inLeftPeekBand = !onLamp
                    && screenMx >= 0 && screenMx <= peekMaxX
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
                float returnThresholdX = rosterX + Math.min(48.0f, rosterW * 0.34f);
                if (worldMx > returnThresholdX) {
                    edgePeekActive = false;
                    edgeHoverSinceMs = -1L;
                }
            }
        }
    }

    private void renderScreenTooltips(GuiGraphics g, int screenMx, int screenMy, int liftY) {
        if (backdrop.lamp().hitTest(screenMx, screenMy, this.width, this.height)) {
            return;
        }
        int x = Math.round(screenMx + cameraPanX);
        int y = screenMy - liftY;
        if (hitRoleId(x, y)) {
            Component tip = Component.literal(displayedIdRole.identifier().toString()).append("\n")
                    .append(Component.translatable(Util.getMillis() < copiedIdUntil
                            ? "screen.habitrain_core.role_archive.copied"
                            : "screen.habitrain_core.role_archive.copy_id").withStyle(ChatFormatting.GRAY));
            g.renderTooltip(font, font.split(tip, Math.max(72, width / 2 - 24)), screenMx, screenMy);
            return;
        }
        if (hitSearchAll(x, y)) {
            Component tip = Component.translatable("screen.habitrain_core.role_archive.filtered_hint");
            g.renderTooltip(font, font.split(tip, Math.max(72, width / 2 - 24)), screenMx, screenMy);
            return;
        }
        int ticket = rosterTicketAt(x, y);
        if (ticket >= 0 && catalog.filteredEntries().get(ticket) instanceof SRERole role
                && role.identifier() != null && RoleArchiveCatalog.visible(role)) {
            g.renderTooltip(font, font.split(Component.literal(role.identifier().toString()),
                    Math.max(72, width / 2 - 24)), screenMx, screenMy);
            return;
        }
        if (hoveredBookmarkIdx >= 0 && hoveredBookmarkIdx < detailTabs.size()) {
            RoleArchiveTabs.Tab hovTab = detailTabs.get(hoveredBookmarkIdx);
            if (!hovTab.title().getString().equals(hovTab.shortBookmarkTitle().getString())) {
                g.renderTooltip(this.font, hovTab.title(), screenMx, screenMy);
            }
            return;
        }
        int claspCenterY = panelY + liftY + panelH / 2;
        boolean cameraSettledOnDetail = Math.abs(cameraPanX - detailStagePanX) <= 1.5f;
        boolean onPeekClasp = hasEnteredDetailStage && !edgePeekActive && cameraSettledOnDetail
                && screenMx >= 0 && screenMx <= peekHotzoneRightScreenX()
                && Math.abs(screenMy - claspCenterY) <= 24
                && !backdrop.lamp().hitTest(screenMx, screenMy, this.width, this.height);
        if (onPeekClasp) {
            g.renderTooltip(this.font,
                    Component.translatable("screen.habitrain_core.role_archive.col_categories"),
                    screenMx, screenMy);
            return;
        }
        if (selectedEntry != null && !detailTabs.isEmpty()) {
            int screenContentX = Math.round(contentX - cameraPanX);
            int screenContentY = contentY + liftY;
            boolean stickyTags = detailTabs.size() > 1 && (contentY - Math.round(detailScroll) + tagBarLocalY) < contentY;
            int safeTopY = stickyTags ? (screenContentY + tagBarH + 3) : screenContentY;
            int safeH = Math.max(8, (screenContentY + contentH) - safeTopY);
            if (inRect(screenMx, screenMy, screenContentX, safeTopY, contentW, safeH)) {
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
            jumpingToAnchor = false;
        } else {
            catScroll = DecoArt.approach(catScroll, catTargetScroll, dt, 18.0f);
            if (Math.abs(catTargetScroll - catScroll) < 0.25f) catScroll = catTargetScroll;
            listScroll = DecoArt.approach(listScroll, listTargetScroll, dt, 18.0f);
            if (Math.abs(listTargetScroll - listScroll) < 0.25f) listScroll = listTargetScroll;
            detailScroll = DecoArt.approach(detailScroll, detailTargetScroll, dt, 16.5f);
            if (Math.abs(detailTargetScroll - detailScroll) < 0.25f) detailScroll = detailTargetScroll;
        }
        if (jumpingToAnchor) {
            if (hasAnchorJumpConverged(detailScroll, detailTargetScroll) || now >= anchorJumpSafetyUntilMs) {
                detailScroll = detailTargetScroll;
                jumpingToAnchor = false;
            }
        }
        if (!detailTabs.isEmpty() && !jumpingToAnchor) {
            activeTabIndex = resolveScrollSpySection(
                    detailScroll, maxDetailScroll, contentH, sectionAnchorY, Math.min(detailTabs.size(), MAX_BOOKMARKS));
        }
    }

    private void pushFloatOffset(GuiGraphics g, float ox, float oy) {
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0f);
        offX += ox;
        offY += oy;
        ArchiveMaterial.setRenderContext(ArchiveMaterial.detailFluorescentRgb(), offX, offY);
    }

    private void popFloatOffset(GuiGraphics g, float ox, float oy) {
        g.pose().popPose();
        offX -= ox;
        offY -= oy;
        ArchiveMaterial.setRenderContext(ArchiveMaterial.detailFluorescentRgb(), offX, offY);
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

    // ==================== 顶栏：黄铜铭牌抬头（完美避让左上角旋压黄铜台灯，位于最顶层 HUD） ====================

    private void renderHeader(GuiGraphics g, int mx, int my, float dt, float alpha) {
        if (alpha <= 0.01f) return;
        refreshHeaderButtonWidths();

        float lampSafeLeft = ArchiveLamp.baseOuterRightScreenX(this.width, this.height) + (compact ? 10.0f : 20.0f);
        float rightControlsLeft = (catalog.hasHistory() ? backX : perfX) - (compact ? 6.0f : 10.0f);
        float cx = Math.max(lampSafeLeft + (compact ? 42.0f : 60.0f), (lampSafeLeft + rightControlsLeft) * 0.5f);
        if (Math.abs(cx - this.width * 0.5f) < (compact ? 26.0f : 42.0f)
                && this.width * 0.5f + 46.0f < rightControlsLeft) {
            cx = this.width * 0.5f;
        }
        float midY = headerY + headerH * 0.5f;

        String titleText = this.title.getString();
        float scale = compact ? 1.0f : TicketArt.crisp(1.25f);
        float titleW = this.font.width(titleText) * scale;
        float ty = headerY + (compact ? (headerH - 8) / 2.0f : 1.0f);

        float dark = ArchiveMaterial.lampDarkness();
        float hudLum = 1.0f - 0.48f * dark;
        int titleCol = DecoArt.mix(RailArt.CHAMPAGNE, 0xFF9EB4D2, dark * 0.72f);
        int brassCol = DecoArt.mix(RailArt.BRASS, 0xFF6B82A4, dark * 0.76f);
        int subCol = DecoArt.mix(0xFFD6B472, 0xFF7B90B0, dark * 0.75f);

        float maxWingHalf = Math.max(0.0f, Math.min(cx - lampSafeLeft, rightControlsLeft - cx) - titleW * 0.5f - 8.0f);
        float wingSpan = Math.min(compact ? 20.0f : 46.0f, maxWingHalf);
        if (wingSpan >= 6.0f) {
            GuiGeo wings = GuiGeo.begin(g);
            RailArt.drawTitleWings(wings, cx, ty + 4.0f * scale, titleW * 0.5f + 8.0f,
                    wingSpan, brassCol, 0.88f * alpha * hudLum);
            wings.end();
        }

        if (cx + titleW * 0.5f <= rightControlsLeft + 2.0f) {
            TransitionFx.drawTracked(g, this.font, titleText, cx, ty, scale, 1.2f,
                    DecoArt.a(titleCol, alpha * (1.0f - 0.34f * dark)), 1.0f, 0.0f);
        }

        if (!compact) {
            float ss = DecoArt.oswaldScale(0.64f);
            Component subComp = DecoArt.oswald(MANIFEST_SUBTITLE);
            float sw = this.font.width(subComp) * ss;
            if (cx + sw * 0.5f < rightControlsLeft - 4.0f) {
                DecoArt.scaled(g, this.font, subComp, cx - sw * 0.5f, headerY + 14.2f, ss,
                        DecoArt.a(subCol, 0.90f * alpha * hudLum), true);
            }
        }

        // 名册计数徽标始终让出左上角 3D 黄铜台灯安全净空
        float emblemX = Math.max(lampSafeLeft + 4.0f, stageX);
        if (emblemX + 76.0f < cx - titleW * 0.5f - (wingSpan + 10.0f)) {
            int emblemHi = DecoArt.mix(DecoArt.BRASS_HI, 0xFF9EB4D2, dark * 0.74f);
            GuiGeo leftGeo = GuiGeo.begin(g);
            leftGeo.ring(emblemX, midY, 2.8f, 3.8f, DecoArt.a(brassCol, 0.86f * alpha * hudLum));
            leftGeo.diamond(emblemX, midY, 1.8f, 1.8f, DecoArt.a(emblemHi, alpha * hudLum));
            leftGeo.end();

            float ns = compact ? 1.0f : TicketArt.crisp(1.1f);
            String num = String.format(Locale.ROOT, "NO.%03d", Mth.clamp(Math.round(displayCount), 0, 999));
            Component numComp = DecoArt.bebas(num);
            float numX = emblemX + 8.0f;
            float numW = this.font.width(numComp) * ns;
            float numY = headerY + (headerH - 8.0f * ns) / 2.0f;
            DecoArt.scaled(g, this.font, numComp, numX, numY, ns, DecoArt.a(emblemHi, alpha * hudLum), true);

            float tiny = DecoArt.oswaldScale(0.64f);
            Component totalComp = DecoArt.oswald("/ " + catalog.totalVisibleInAllCategories());
            DecoArt.scaled(g, this.font, totalComp, numX + numW + 4.5f, midY - 2.6f, tiny,
                    DecoArt.a(DecoArt.mix(DecoArt.INK_BRIGHT, 0xFF8DA2C0, dark * 0.75f), 0.90f * alpha * hudLum), true);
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

    // ==================== 左栏（纯净阵营分类列表：无左探书签、无上半部搜索框与模式选择） ====================

    private void renderFilterColumn(GuiGraphics g, int mx, int my, float dt,
                                    float unlatchProgress, float alpha) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();
        int peekAllowance = Math.min(2, Math.max(0, colGap - 3));

        boolean hovClasp = live && (
                (collapseBtnW > 0 && inRect(mx, my, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH))
                        || inRect(mx, my, pocketX + pocketW - 8, panelY + panelH / 2 - 22, 10 + peekAllowance, 44)
                        || (hasEnteredDetailStage && !edgePeekActive && mx >= pocketX + pocketW - peekLipW - 2
                        && mx <= pocketX + pocketW + peekAllowance && my >= panelY && my < panelY + panelH));
        collapseBtnHover = smooth(collapseBtnHover, hovClasp ? 1.0f : 0.0f, dt, 18.0f);

        DecoArt.drawLeatherSpinePocket(g, pocketX, panelY + 4, pocketW, panelH - 8,
                unlatchProgress, collapseBtnHover, alpha);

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
        GuiGeo headRule = GuiGeo.begin(g);
        DecoArt.softOrnateRule(headRule, pocketX + pPad, pocketX + pocketW - pPad,
                panelY + pad + colHeadH + 1.2f, DecoArt.BRASS_MID, DecoArt.BRASS_HI, 0.76f * alpha, true);
        headRule.end();

        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f + 1.0f;
        boolean canReset = catalog.hasActiveFilters();
        int titleX = pocketX + pPad + 2;
        int rightBound = canReset ? resetX - 3 : (collapseBtnW > 0 ? collapseBtnX - 3 : pocketX + pocketW - pPad);
        int headMaxW = Math.max(18, rightBound - titleX);
        Component colTitle = TicketArt.fit(this.font,
                Component.translatable("screen.habitrain_core.role_archive.col_categories"), headMaxW);
        DecoArt.text(g, this.font, colTitle, titleX, headTextY,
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

        if (modeBarH > 0) {
            int modeGap = compact ? 2 : 3;
            int curX = modeBarX;
            int allX = modeBarX + modeCurW + modeGap;
            boolean curActive = catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT;
            boolean allActive = !curActive;
            boolean hovCur = live && inRect(mx, my, curX, modeBarY, modeCurW, modeBarH);
            boolean hovAll = live && inRect(mx, my, allX, modeBarY, modeAllW, modeBarH);
            modeCurHover = smooth(modeCurHover, hovCur ? 1.0f : 0.0f, dt, 18.0f);
            modeAllHover = smooth(modeAllHover, hovAll ? 1.0f : 0.0f, dt, 18.0f);
            Component curLabel = TicketArt.fit(this.font,
                    Component.translatable("screen.habitrain_core.role_archive.mode_current_short"),
                    Math.max(16, modeCurW - 6));
            Component allLabel = TicketArt.fit(this.font,
                    Component.translatable("screen.habitrain_core.role_archive.mode_all_short"),
                    Math.max(16, modeAllW - 6));
            DecoArt.drawBrassPlateButton(g, this.font, curX, modeBarY, modeCurW, modeBarH,
                    curLabel, curActive ? 1.0f : modeCurHover * 0.65f,
                    curActive ? 0xFF2E7D5B : DecoArt.BRASS_MID, alpha, false);
            DecoArt.drawBrassPlateButton(g, this.font, allX, modeBarY, modeAllW, modeBarH,
                    allLabel, allActive ? 1.0f : modeAllHover * 0.65f,
                    allActive ? DecoArt.BRASS_BRIGHT : DecoArt.BRASS_MID, alpha, false);
        }

        renderCategoryBookmarks(g, mx, my, dt, alpha);

        float dark = ArchiveMaterial.lampDarkness();
        if (dark > 0.005f) {
            GuiGeo leftNight = GuiGeo.begin(g);
            leftNight.rectV(pocketX + 0.5f, panelY + 4.5f, pocketX + pocketW + 2.5f, panelY + panelH - 4.5f,
                    DecoArt.a(0xFF040711, 0.30f * dark * alpha),
                    DecoArt.a(0xFF03050C, 0.38f * dark * alpha));
            leftNight.end();
        }
    }

    private void renderCategoryBookmarks(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        int stride = catRowH + catGap;
        int active = catalog.categoryIndex();
        boolean live = interactive();
        float countScale = DecoArt.oswaldScale(0.66f);

        scissor(g, catListX, catListY - 2, catListX + catListW + 2, catListY + catListH + 2);
        try {
            for (int i = 0; i < n; i++) {
                float ry = catListY + i * stride - catScroll;
                if (ry + catRowH < catListY - 2 || ry > catListY + catListH + 2) continue;
                boolean act = i == active;
                boolean hov = live && mx >= catListX && mx < catListX + catListW
                        && my >= Math.max(catListY, ry) && my < Math.min(catListY + catListH, ry + catRowH);
                catHover[i] = smooth(catHover[i], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
                RoleArchiveCatalog.Category cat = cats.get(i);

                DecoArt.drawExpandedBookmarkRow(g, catListX, ry, catListW, catRowH,
                        pocketX, i, act, catHover[i], cat.accentColor(), alpha);
            }

            float iconCx = pocketX + (compact ? 12.5f : 15.5f);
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
                float countX = catListX + catListW - 10.5f - countW;
                int availW = Math.max(16, Math.round(countX) - textLeft - 3);

                Component label = TicketArt.fit(this.font, Component.translatable(cat.labelKey()), availW);
                int labelCol = act ? DecoArt.BRASS_HI
                        : DecoArt.mix(count == 0 ? DecoArt.INK_FAINT : DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv);
                float ty = ry + (catRowH - 8) / 2.0f;
                DecoArt.text(g, this.font, label, textLeft, ty, DecoArt.a(labelCol, alpha), false);

                int countCol = count == 0 ? DecoArt.INK_FAINT : (act ? DecoArt.BRASS_HI : DecoArt.INK_MUTED);
                DecoArt.scaled(g, this.font, countComp, countX, ty + 0.8f, countScale, DecoArt.a(countCol, alpha), false);
            }
        } finally {
            endScissor(g);
        }

        int totalH = Math.max(1, n * stride - catGap);
        renderScrollbar(g, catSbX, catListY, catListH, catScroll, maxCatScroll, totalH,
                mx, my, draggingCatSb, alpha, false);
    }

    // ==================== 中栏：原位纯颜色淡入淡出车票瀑布 + 底部空白皮袋区的唯一搜索框 ====================

    private void renderRosterColumn(GuiGraphics g, int mx, int my, float delta, long now,
                                    float dt, float alpha) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();

        float dark = ArchiveMaterial.lampDarkness();
        int ruleMid = DecoArt.mix(DecoArt.BRASS_MID, 0xFF42628A, dark * 0.78f);
        int ruleHi = DecoArt.mix(DecoArt.BRASS_HI, 0xFF9AC2EC, dark * 0.72f);
        GuiGeo headGeo = GuiGeo.begin(g);
        DecoArt.softOrnateRule(headGeo, rosterX + pad, rosterX + rosterW - pad,
                panelY + pad + colHeadH + 1.2f, ruleMid, ruleHi, (0.76f - 0.16f * dark) * alpha, true);
        headGeo.end();

        int countNum = Math.max(0, Math.round(displayCount));
        Component countLabel = rosterW < 118
                ? DecoArt.oswald(String.valueOf(countNum))
                : Component.translatable("screen.habitrain_core.role_archive.count_unit", countNum);
        boolean showRosterModeToggle = rosterModeBtnW > 0 && RoleArchiveCatalog.canUseCurrentMode(this.minecraft);
        int badgeW = this.font.width(countLabel) + 8;
        int rightEdgeLimit = showRosterModeToggle ? (rosterModeBtnX - 3) : (rosterX + rosterW - pad);
        int badgeX = rightEdgeLimit - badgeW;
        float headTextY = panelY + pad + (colHeadH - 8) / 2.0f + 1.0f;

        Component rosterHeading = catalog.categoryIndex() == 0
                ? Component.translatable(catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT
                        ? "screen.habitrain_core.role_archive.mode_current_short"
                        : "screen.habitrain_core.role_archive.col_roster")
                : Component.translatable(catalog.currentCategory().labelKey());
        boolean showCount = !showRosterModeToggle || (badgeX - (rosterX + pad + 2) >= 34);
        int headMaxW = Math.max(18, (showCount ? badgeX - 4 : rightEdgeLimit - 3) - (rosterX + pad + 2));
        if (catalog.hasExcludedRoleMatches()) {
            int buttonW = rosterW - pad * 2;
            Component label = Component.translatable("screen.habitrain_core.role_archive.search_all");
            DecoArt.drawBrassPlateButton(g, font, rosterX + pad, panelY + pad, buttonW, colHeadH,
                    TicketArt.fit(font, label, buttonW - 8), hitSearchAll(mx, my) ? 1.0f : 0.0f,
                    DecoArt.BRASS_BRIGHT, alpha, false);
        } else {
            DecoArt.text(g, this.font, TicketArt.fit(this.font, rosterHeading, headMaxW),
                    rosterX + pad + 2, headTextY, DecoArt.a(ruleHi, alpha), false);
            if (showCount) {
                DecoArt.text(g, this.font, countLabel, badgeX + 4, headTextY,
                        DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, 0xFF8AA4C6, dark * 0.75f), (0.92f - 0.16f * dark) * alpha), false);
            }
            if (showRosterModeToggle) {
                boolean isCurrent = catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT;
                Component toggleLabel = TicketArt.fit(this.font,
                        Component.translatable(isCurrent
                                ? "screen.habitrain_core.role_archive.mode_all_short"
                                : "screen.habitrain_core.role_archive.mode_current_short"),
                        Math.max(18, rosterModeBtnW - 6));
                boolean hovToggle = live && inRect(mx, my, rosterModeBtnX, rosterModeBtnY, rosterModeBtnW, rosterModeBtnH);
                rosterModeHover = smooth(rosterModeHover, hovToggle ? 1.0f : 0.0f, dt, 18.0f);
                DecoArt.drawBrassPlateButton(g, this.font, rosterModeBtnX, rosterModeBtnY, rosterModeBtnW, rosterModeBtnH,
                        toggleLabel, rosterModeHover,
                        isCurrent ? DecoArt.BRASS_BRIGHT : 0xFF2E7D5B, alpha, false);
            }
        }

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

        int scTop = listScissorTop;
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

            for (int s = first; s <= last; s++) {
                if (s < 0 || s >= entries.size()) continue;
                Object entry = entries.get(s);
                float y = listY + s * stride - listScroll;
                if (y > pocketBotY || y + cardH < scTop - 4.0f) continue;

                boolean selected = (s == selIdx);
                boolean hov = (s == hoveredEntry) && !selected;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                hv = smooth(hv, hov ? 1.0f : 0.0f, dt, 18.0f);
                cardHover.put(entry, hv);

                float selAnim = cardSelectAnim.getOrDefault(entry, selected ? 1.0f : 0.0f);
                selAnim = smooth(selAnim, selected ? 1.0f : 0.0f, dt, 11.5f);
                cardSelectAnim.put(entry, selAnim);

                float in = cardIntro(sinceChange, s - first);
                // 零选中抽动位移：车票原位静止，仅由 selAnim 驱动金色票面与油墨柔和淡入淡出
                float x = ticketLeft(s) + hv * 1.4f - (1.0f - in) * 3.0f;
                float drawY = y - hv * 1.2f;
                float angle = ticketAngle(s);

                drawTicketStackShadow(g, x, drawY, w, cardH, angle,
                        (0.24f + 0.12f * selAnim + 0.08f * hv) * alpha * in);

                g.pose().pushPose();
                try {
                    g.pose().translate(x + w * 0.5f, drawY + cardH * 0.5f, 0.0f);
                    g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
                    g.pose().translate(-x - w * 0.5f, -drawY - cardH * 0.5f, 0.0f);
                    DecoArt.drawRosterTicket(g, this.font, entry, s, x, drawY,
                            w, cardH, selAnim, hv, 0.0f, alpha * in, lightweight, true,
                            entry instanceof SRERole && !catalog.searchQuery().isEmpty());
                } finally {
                    g.pose().popPose();
                }
            }
        } finally {
            endScissor(g);
        }

        DecoArt.drawTicketPocketLip(g, pocketX0, pocketBotY, pocketDrawW, pocketLipH, alpha);

        // 职业列表底部空白皮革插袋区的唯一搜索框（在筛选态与详情态下全程可见、即点即搜）
        renderRosterBottomSearchBox(g, mx, my, delta, dt, alpha);

        if (entries.isEmpty()) {
            int cx = listX + listW / 2;
            int cy = listY + listH / 2 - 18;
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

    private void renderRosterBottomSearchBox(GuiGraphics g, int mx, int my, float delta, float dt, float alpha) {
        boolean live = interactive();
        boolean focused = searchBox != null && searchBox.isFocused();
        boolean hovered = live && inRect(mx, my, searchX, searchY, searchW, searchH);
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchFocusAnim = smooth(searchFocusAnim, focused ? 1.0f : (hovered ? 0.35f : 0.0f), dt, 16.0f);

        float dark = ArchiveMaterial.lampDarkness();
        GuiGeo sGeo = GuiGeo.begin(g);
        int baseRim = DecoArt.mix(DecoArt.BRASS_DARK, DecoArt.BRASS_HI, 0.38f + 0.62f * searchFocusAnim);
        int nightRim = DecoArt.mix(0xFF2B466B, 0xFF56C8F5, 0.25f + 0.75f * searchFocusAnim);
        int rim = emptySearch ? DecoArt.POSTMARK_RED : DecoArt.mix(baseRim, nightRim, dark * 0.85f);
        DecoArt.softChamferBox(sGeo, searchX, searchY, searchW, searchH, 2.4f,
                DecoArt.a(DecoArt.mix(0xFF0A1322, 0xFF060B16, dark), 0.94f * alpha),
                DecoArt.a(DecoArt.mix(0xFF070D19, 0xFF04070F, dark), 0.96f * alpha),
                DecoArt.a(rim, 0.94f * alpha), alpha);
        float gx = searchX + 6.5f;
        float gy = searchY + searchH * 0.5f - 0.5f;
        int gcol = DecoArt.a(DecoArt.mix(focused ? DecoArt.BRASS_HI : DecoArt.BRASS_MID,
                focused ? 0xFF7AE8FF : 0xFF6080A8, dark * 0.85f), 0.92f * alpha);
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
        return Math.max(36.0f, listW - (compact ? 5.0f : 8.0f));
    }

    private float ticketLeft(int slot) {
        float maxShift = compact ? 1.8f : 3.6f;
        float centerBase = listX + (listW - ticketWidth()) * 0.5f - 1.5f;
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
        if (mx < rosterX || mx >= listX + listW + 4 || my < listScissorTop || my >= pocketBottomY() + 2) return -1;
        if (my >= Math.min(pocketLipContourY(mx), searchY - 2.0)) {
            return -1;
        }

        float w = ticketWidth();
        int cascadeCount = entries.size();
        int stride = Math.max(1, cardH + cardGap);
        int row = (int) ((my - listY + listScroll) / stride);
        for (int s = Math.min(row + 2, cascadeCount - 1); s >= Math.max(0, row - 2); s--) {
            double dx = mx - ticketLeft(s) - w * 0.5;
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

    // ==================== 右栏：静止棉浆底纸 + 纯文本柔和淡入淡出 + 名字下方章节标签栏 + 边缘装饰真裁切 + 做旧锈蚀卡钳 ====================

    private int currentTagBarDrawY() {
        int naturalY = contentY - Math.round(detailScroll) + tagBarLocalY;
        return Math.max(contentY, naturalY);
    }

    private int hitTestSectionJumpTag(int mx, int my) {
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);
        if (count <= 1 || tagChipRects.isEmpty()) return -1;
        int drawY = currentTagBarDrawY();
        if (my < drawY - 1 || my >= drawY + tagBarH + 1) return -1;
        int safeCount = Math.min(count, tagChipRects.size());
        for (int i = 0; i < safeCount; i++) {
            TagChipRect r = tagChipRects.get(i);
            if (mx >= r.x() && mx < r.x() + r.w()) {
                return i;
            }
        }
        return -1;
    }

    private void renderSectionJumpTagStrip(GuiGraphics g, List<RoleArchiveTabs.Tab> tabs, List<TagChipRect> rects,
                                           int activeIdx, int drawY, boolean stickyDocked,
                                           int mx, int my, float dt, float alpha, boolean interactiveTags) {
        int count = Math.min(Math.min(tabs.size(), MAX_BOOKMARKS), rects.size());
        if (interactiveTags) {
            hoveredBookmarkIdx = -1;
        }
        if (count <= 1 || alpha <= 0.01f) return;

        if (stickyDocked) {
            // 正文已在标签底线下方精确剪裁，此处不叠任何异色平涂色块，仅在吸顶标签底线投下一缕极轻柔的纸层微影
            GuiGeo veil = GuiGeo.begin(g);
            veil.rectV(contentX - 1.0f, drawY + tagBarH + 2.4f, contentX + contentW + 1.0f, drawY + tagBarH + 6.2f,
                    DecoArt.a(0xFF3A2814, 0.11f * alpha), DecoArt.a(0xFF3A2814, 0.0f));
            veil.end();
        }

        GuiGeo baseRule = GuiGeo.begin(g);
        DecoArt.taperedHorizQuad(baseRule, contentX, contentX + contentW,
                drawY + tagBarH + 2.2f, 0.34f, DecoArt.paperRuleCol(), 0.70f * alpha);
        baseRule.end();

        int hovIdx = (interactiveTags && interactive()) ? hitTestSectionJumpTag(mx, my) : -1;
        if (interactiveTags) {
            hoveredBookmarkIdx = hovIdx;
        }

        for (int i = 0; i < count; i++) {
            boolean act = (i == activeIdx);
            boolean hov = (i == hovIdx) && !act;
            float actAnim;
            float hovAnim;
            if (interactiveTags) {
                bookmarkHover[i] = smooth(bookmarkHover[i], hov ? 1.0f : 0.0f, dt, 18.0f);
                bookmarkActiveAnim[i] = smooth(bookmarkActiveAnim[i], act ? 1.0f : 0.0f, dt, 15.0f);
                actAnim = bookmarkActiveAnim[i];
                hovAnim = bookmarkHover[i];
            } else {
                actAnim = act ? 1.0f : 0.0f;
                hovAnim = 0.0f;
            }
            TagChipRect r = rects.get(i);
            RoleArchiveTabs.Tab tab = tabs.get(i);
            DecoArt.drawSectionJumpTag(g, this.font, r.x(), drawY, r.w(), tagBarH,
                    tab.shortBookmarkTitle(), tab.accentColor(), actAnim, hovAnim, alpha, compact);
        }
    }

    private void renderDetailColumn(GuiGraphics g, int mx, int my, long now, float dt,
                                    float alpha, float rawSwitch01, float clampCycle01) {
        displayedIdRole = null;
        if (alpha <= 0.01f) return;
        Object detailTarget = selectedEntry != null ? selectedEntry : displayedDetailEntry;

        // 1) 静止沉稳的棉浆卷宗底纸（开灯受黄铜台灯照耀，关灯受前方行进列车车窗动态偏移月光与窗棂明暗投影照亮）
        DecoArt.drawDossierStackedSheet(g, sheetX, sheetY, sheetW, sheetH, alpha);

        int outerClipX0 = sheetX + 3;
        int outerClipY0 = sheetY + 4;
        int outerClipX1 = sheetX + sheetW - 3;
        int outerClipY1 = sheetY + sheetH - 4;

        boolean hasOutgoing = hadPreviousDossier && previousDetailEntry != null && !previousDetailTabs.isEmpty();
        boolean showOutgoing = isShowingOutgoingRoleDuringFade(rawSwitch01, hasOutgoing);
        float textFadeAlpha;
        if (rawSwitch01 < 1.0f) {
            textFadeAlpha = computeRoleTextFadeAlpha(rawSwitch01, hasOutgoing);
        } else if (clampCycle01 < 1.0f) {
            // 主动点击卡钳：打开 -> 文本轻柔明暗切换呼吸 -> 合上咬紧
            textFadeAlpha = 1.0f - 0.55f * Mth.sin(DecoArt.clamp01(clampCycle01) * Mth.PI);
        } else {
            textFadeAlpha = 1.0f;
        }

        // 1.5) 关灯态专属底层阵营图标水印与双目荧光（严格绘制于棉浆底纸之上、一切正文与装裱卡之下；开灯态 fluo == 0 完全跳过）
        float fluo = ArchiveMaterial.fluorescenceStrength();
        Object watermarkTarget = showOutgoing ? previousDetailEntry : detailTarget;
        if (fluo > 0.004f && watermarkTarget != null) {
            ArchiveMaterial.setRenderContext(DecoArt.computeFluorescentPalette(watermarkTarget).neonRgb(), offX, offY);
            scissor(g, outerClipX0, outerClipY0, outerClipX1, outerClipY1);
            try {
                DecoArt.drawNocturnalFactionWatermark(g, watermarkTarget,
                        sheetX, sheetY, sheetW, sheetH, contentX, contentW,
                        fluo, alpha * textFadeAlpha, lightweight);
            } finally {
                endScissor(g);
            }
        }

        if (showOutgoing) {
            hoveredBookmarkIdx = -1;
            renderPreviousDossierSnapshot(g, previousDetailEntry, alpha * textFadeAlpha,
                    outerClipX0, outerClipY0, outerClipX1, outerClipY1);
        } else if (detailTarget == null) {
            hoveredBookmarkIdx = -1;
            Component emptyMsg = Component.translatable("screen.habitrain_core.role_archive.empty_dossier");
            DecoArt.drawAngledStatusStamp(g, this.font, sheetX + sheetW * 0.5f, sheetY + sheetH * 0.48f,
                    emptyMsg, "NO DOSSIER RECORD", -8.0f, 1.0f, DecoArt.POSTMARK_RED, alpha * 0.85f, 17,
                    compact ? 0.80f : 1.0f);
        } else {
            renderUnifiedContinuousScroll(g, detailTarget, mx, my, now, dt, alpha * textFadeAlpha,
                    outerClipX0, outerClipY0, outerClipX1, outerClipY1);
        }

        // 2) 非矩形边缘装饰真裁切遮罩（连同 3D 药水标本深度一并阻断并沿四角圆弧花饰及菱形内凹龛位精确裁切，不再叠加压黑正文的遮罩幕）
        ArchiveHardware3D.clearDepthBarrier();
        float dark = ArchiveMaterial.lampDarkness();
        DecoArt.drawDossierFrameClipMask(g, sheetX, sheetY, sheetW, sheetH, alpha);
        if (fluo > 0.004f && watermarkTarget != null) {
            renderNocturnalDossierFrameGlints(g, fluo, alpha);
        }

        if (detailTarget != null && !showOutgoing) {
            int sbTop = contentY + 4;
            int sbH = Math.max(24, contentH - 8);
            renderScrollbar(g, detailSbX, sbTop, sbH, detailScroll, maxDetailScroll,
                    Math.max(1, unifiedContentHeight), mx, my, draggingDetailSb, alpha * (1.0f - 0.14f * dark), true);
        }

        // 3) 顶部正中央程序化 3D 做旧锈蚀金属卡钳（打开 -> 页面文本切换 -> 闭合咬紧）
        float clampW = solveClipboardClampWidth(sheetW, sheetY, headerY + headerH, compact);
        float clampCx = sheetX + sheetW * 0.5f;
        int clampHitTop = Math.max(headerY + headerH + 1, Math.round(ArchiveHardware3D.clipboardClampTopY(sheetY, clampW)));
        boolean hovClamp = interactive() && inRect(mx, my,
                Math.round(clampCx - clampW * 0.52f), clampHitTop,
                Math.round(clampW * 1.04f), Math.max(12, sheetY + 14 - clampHitTop));
        clampHover = smooth(clampHover, hovClamp ? 1.0f : 0.0f, dt, 16.0f);
        DecoArt.drawBrassClipboardClamp(g, clampCx, sheetY, clampW, clampCycle01, clampHover, alpha);
    }

    /**
     * Whisper-faint UV security-ink phosphor glints seated inside the 4 Cove-Fillet corner medallions and 3 midpoint
     * diamond alcoves of {@code dossierTripleFrame} strictly when the reading lamp is OFF.
     */
    private void renderNocturnalDossierFrameGlints(GuiGraphics g, float fluo, float alpha) {
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        float faceW = sheetW + 1.4f;
        float faceH = sheetH + 1.4f;
        float cx = sheetX + sheetW * 0.5f;
        float cy = sheetY + sheetH * 0.5f;
        float hx = Math.max(8.0f, faceW * 0.5f - 5.2f);
        float hy = Math.max(8.0f, faceH * 0.5f - 5.2f);
        float rCove = Mth.clamp(Math.min(faceW, faceH) * 0.060f, 6.8f, 12.8f);
        float cornerDx = hx - rCove * 0.34f;
        float cornerDy = hy - rCove * 0.34f;
        int cornerA = Math.min(255, Math.round(22.0f * fluo * alpha));
        int alcoveA = Math.min(255, Math.round(18.0f * fluo * alpha));

        GuiGeo glow = GuiGeo.glow(g);
        glow.softGlow(cx - cornerDx, cy - cornerDy, 4.6f, 4.6f, fluoRgb, cornerA);
        glow.softGlow(cx + cornerDx, cy - cornerDy, 4.6f, 4.6f, fluoRgb, cornerA);
        glow.softGlow(cx - cornerDx, cy + cornerDy, 4.6f, 4.6f, fluoRgb, cornerA);
        glow.softGlow(cx + cornerDx, cy + cornerDy, 4.6f, 4.6f, fluoRgb, cornerA);
        glow.softGlow(cx - hx, cy, 4.0f, 4.0f, fluoRgb, alcoveA);
        glow.softGlow(cx + hx, cy, 4.0f, 4.0f, fluoRgb, alcoveA);
        glow.softGlow(cx, cy + hy, 4.0f, 4.0f, fluoRgb, alcoveA);
        glow.end();
    }

    private void renderPreviousDossierSnapshot(GuiGraphics g, Object oldTarget, float alpha,
                                               int clipX0, int clipY0, int clipX1, int clipY1) {
        if (alpha <= 0.02f || previousDetailTabs.isEmpty()) return;
        int baseY = contentY - Math.round(previousDetailScroll);
        int count = Math.min(previousDetailTabs.size(), MAX_BOOKMARKS);
        List<TagChipRect> oldTagRects = List.of();
        if (count > 1) {
            int[] rawW = new int[count];
            for (int i = 0; i < count; i++) {
                rawW[i] = this.font.width(previousDetailTabs.get(i).shortBookmarkTitle());
            }
            oldTagRects = solveSectionTagStrip(contentX, contentW, rawW, compact);
        }
        int naturalTagY = baseY + tagBarLocalY;
        boolean sticky = count > 1 && naturalTagY < contentY;
        int drawTagY = sticky ? contentY : naturalTagY;
        int heroClipY0 = Math.max(clipY0, contentY - 2);
        int heroClipY1 = count > 1 ? Math.min(clipY1, drawTagY - 1) : clipY1;
        if (heroClipY1 > heroClipY0 && baseY + heroTopH + 6 >= heroClipY0 && baseY - 4 <= heroClipY1) {
            scissor(g, clipX0, heroClipY0, clipX1, heroClipY1);
            try {
                renderHeroInScroll(g, oldTarget, contentX, baseY, -10000, -10000, openedAtMs + 5000L, 0.016f, alpha, false);
                if (count <= 1) {
                    GuiGeo divGeo = GuiGeo.begin(g);
                    DecoArt.taperedHorizQuad(divGeo, contentX, contentX + contentW,
                            baseY + heroTopH + (compact ? 3.5f : 5.5f), 0.34f, DecoArt.PAPER_RULE, 0.68f * alpha);
                    divGeo.end();
                }
            } finally {
                endScissor(g);
            }
        }
        int bodyClipY0 = count > 1 ? Math.max(clipY0, Math.round(drawTagY + tagBarH + 2.6f)) : clipY0;
        if (clipY1 > bodyClipY0) {
            scissor(g, clipX0, bodyClipY0, clipX1, clipY1);
            try {
                for (int i = 0; i < count; i++) {
                    RoleArchiveTabs.Tab tab = previousDetailTabs.get(i);
                    tab.layout(this.font, contentW);
                    int sectionTop = baseY + previousTabOffsetY[i];
                    int sectionBot = sectionTop + tab.contentHeight();
                    if (sectionBot < bodyClipY0 - 8 || sectionTop > clipY1 + 8) continue;
                    RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(
                            contentX, contentY, contentW, contentH, previousDetailScroll - previousTabOffsetY[i]);
                    RoleArchiveTabs.Ctx ctx = new RoleArchiveTabs.Ctx(
                            g, this.font, this.minecraft, vp, -10000, -10000, alpha, 100000.0f, true, false);
                    tab.render(ctx);
                }
                int endDrawY = baseY + previousEndMarkLocalY;
                if (endDrawY >= bodyClipY0 - 4 && endDrawY <= clipY1 + 6) {
                    GuiGeo endGeo = GuiGeo.begin(g);
                    DecoArt.endMark(endGeo, contentX + contentW * 0.5f, endDrawY,
                            RoleArchiveCatalog.waxColorOnPaper(oldTarget), 0.75f * alpha);
                    endGeo.end();
                }
            } finally {
                endScissor(g);
            }
        }
        if (count > 1) {
            ArchiveHardware3D.clearDepthBarrier();
            scissor(g, clipX0, Math.max(clipY0, contentY - 2), clipX1, clipY1);
            try {
                renderSectionJumpTagStrip(g, previousDetailTabs, oldTagRects, previousActiveTabIndex,
                        drawTagY, sticky, -10000, -10000, 0.016f, alpha, false);
            } finally {
                endScissor(g);
            }
        }
    }

    private void renderUnifiedContinuousScroll(GuiGraphics g, Object detailTarget,
                                               int mx, int my, long now, float dt, float alpha,
                                               int clipX0, int clipY0, int clipX1, int clipY1) {
        recomputeDetailScrollBounds();
        if (alpha <= 0.015f) {
            hoveredBookmarkIdx = -1;
            return;
        }
        int baseY = contentY - Math.round(detailScroll);
        boolean live = interactive();
        int count = Math.min(detailTabs.size(), MAX_BOOKMARKS);

        int naturalTagY = baseY + tagBarLocalY;
        boolean sticky = count > 1 && naturalTagY < contentY;
        int drawTagY = sticky ? contentY : naturalTagY;

        // 1) 长卷顶部抬头区（严格裁切于吸顶标签栏上界之上，下滚时自然隐入内框上沿，绝不透出至吸顶标签背后）
        int heroClipY0 = Math.max(clipY0, contentY - 2);
        int heroClipY1 = count > 1 ? Math.min(clipY1, drawTagY - 1) : clipY1;
        if (heroClipY1 > heroClipY0 && baseY + heroTopH + 6 >= heroClipY0 && baseY - 4 <= heroClipY1) {
            scissor(g, clipX0, heroClipY0, clipX1, heroClipY1);
            try {
                renderHeroInScroll(g, detailTarget, contentX, baseY, mx, my, now, dt, alpha, true);
                if (count <= 1) {
                    GuiGeo divGeo = GuiGeo.begin(g);
                    DecoArt.taperedHorizQuad(divGeo, contentX, contentX + contentW,
                            baseY + heroTopH + (compact ? 3.5f : 5.5f), 0.34f, DecoArt.PAPER_RULE, 0.72f * alpha);
                    divGeo.end();
                }
            } finally {
                endScissor(g);
            }
        }

        // 2) 长卷连续章节正文流（顶界精确锁在章节标签栏分割线下方，底界与左右边交由 DOSSIER_FRAME_CLIP_MASK 非矩形真裁切）
        int bodyClipY0 = count > 1 ? Math.max(clipY0, Math.round(drawTagY + tagBarH + 2.6f)) : clipY0;
        if (clipY1 > bodyClipY0) {
            scissor(g, clipX0, bodyClipY0, clipX1, clipY1);
            try {
                for (int i = 0; i < count; i++) {
                    RoleArchiveTabs.Tab tab = detailTabs.get(i);
                    int sectionTop = baseY + tabOffsetY[i];
                    int sectionBot = sectionTop + tab.contentHeight();
                    if (sectionBot < bodyClipY0 - 8 || sectionTop > clipY1 + 8) continue;

                    RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(
                            contentX, contentY, contentW, contentH, detailScroll - tabOffsetY[i]);
                    RoleArchiveTabs.Ctx ctx = new RoleArchiveTabs.Ctx(
                            g, this.font, this.minecraft, vp, mx, my, alpha, 100000.0f, !animated(), live);
                    tab.render(ctx);
                }

                int endDrawY = baseY + endMarkLocalY;
                if (endDrawY >= bodyClipY0 - 4 && endDrawY <= clipY1 + 6) {
                    float endFluo = ArchiveMaterial.fluorescenceStrength();
                    if (endFluo > 0.004f) {
                        GuiGeo endGlow = GuiGeo.glow(g);
                        endGlow.softGlow(contentX + contentW * 0.5f, endDrawY, 7.0f, 4.5f,
                                ArchiveMaterial.detailFluorescentRgb(),
                                Math.min(255, Math.round(24.0f * endFluo * alpha)));
                        endGlow.end();
                    }
                    GuiGeo endGeo = GuiGeo.begin(g);
                    DecoArt.endMark(endGeo, contentX + contentW * 0.5f, endDrawY,
                            RoleArchiveCatalog.waxColorOnPaper(detailTarget), 0.86f * alpha);
                    endGeo.end();
                }
            } finally {
                endScissor(g);
            }
        }

        // 3) 名字与阵营下方的章节跳转标签栏（直接悬浮于台灯动态受光的原生棉浆底纸之上，零异色遮挡块！）
        if (count > 1) {
            ArchiveHardware3D.clearDepthBarrier();
            scissor(g, clipX0, Math.max(clipY0, contentY - 2), clipX1, clipY1);
            try {
                renderSectionJumpTagStrip(g, detailTabs, tagChipRects, activeTabIndex,
                        drawTagY, sticky, mx, my, dt, alpha, true);
            } finally {
                endScissor(g);
            }
        } else {
            hoveredBookmarkIdx = -1;
        }
    }

    private void renderHeroInScroll(GuiGraphics g, Object target, int hx, int hy,
                                    int mx, int my, long now, float dt, float alpha, boolean bindInteractiveChips) {
        boolean anim = animated() && bindInteractiveChips;
        long sinceSel = selectedAtMs < 0L ? 10_000L : Math.max(0L, now - selectedAtMs);
        float slam = anim ? DecoArt.window(sinceSel, 35L, STAMP_SLAM_MS) : 1.0f;

        boolean disabled = RoleArchiveCatalog.isDisabled(target);
        int wax = RoleArchiveCatalog.waxColorOnPaper(target);
        int seed = RoleArchiveCatalog.entrySeed(target);

        // 1) 右上角克制干墨铁路邮戳（严格锁在 hx + heroW 安全右界之内，绝不触碰右侧滚动条或边缘装饰框线）
        boolean suppressPostmark = disabled && (compact || heroW < 250);
        float postR = suppressPostmark
                ? 0.0f
                : Math.min(compact ? 9.5f : 14.0f, Math.max(0.0f, (heroW - heroTopH * 0.88f - 104.0f) / 5.0f));
        float postCx = hx + heroW - postR * 1.14f - (compact ? 2.0f : 3.5f);
        float postCy = hy + postR * 1.05f + (compact ? 1.0f : 1.5f);
        if (postR >= 6.0f) {
            DecoArt.drawCircularPostmark(g, postCx, postCy, postR, slam, alpha * 0.80f, seed);
        }

        // 2) 左侧齿孔邮票肖像框 + 程序化 3D 标志性道具 + 右下角阵营火漆章（严控高度留出火漆章底界 5px+ 净空，绝不触碰下方标签栏！）
        float stampH = heroTopH - (compact ? 10.0f : 13.0f);
        float stampW = Math.round(stampH * 0.88f);
        float stampX = hx + 1.0f;
        float stampY = hy + 1.0f;
        boolean inViewport = bindInteractiveChips && my >= contentY && my < contentY + contentH;
        boolean hovStamp = bindInteractiveChips && interactive() && inViewport && inRect(mx, my,
                Math.round(stampX), Math.round(stampY), Math.round(stampW), Math.round(stampH));
        if (bindInteractiveChips) {
            stampHover = smooth(stampHover, hovStamp ? 1.0f : 0.0f, dt, 16.0f);
        }
        DecoArt.drawRolePostageStamp(g, this.font, target, stampX, stampY, stampW, stampH,
                bindInteractiveChips ? stampHover : 0.0f, 1.0f, alpha, lightweight || !bindInteractiveChips);

        // 3) 邮票右侧三层式排版：编号眉题 -> 醒目角色大标题（+ 右上角克制斜章） -> 阵营徽章与随机性同基线元数据行
        float tx = stampX + stampW + (compact ? 9.0f : 14.5f);
        float rightEdge = hx + heroW - 2.0f;
        float postLeftEdge = postR < 6.0f ? rightEdge : DecoArt.circularPostmarkLeftExtent(postCx, postR);
        float metaRowTopY = hy + heroTopH - (compact ? 14.5f : 18.0f);

        boolean rnd = !(target instanceof SRERole roleForRnd) || roleForRnd.canBeRandomedDefination();
        boolean wantStatusStamp = disabled || (!rnd && !compact && heroW >= 255);
        Component statusMain = disabled
                ? Component.translatable("screen.habitrain_core.role_archive.stamp_suspended")
                : Component.translatable("screen.habitrain_core.role_archive.stamp_restricted");
        String statusSub = disabled ? "SUSPENDED" : "SPECIAL DUTY";
        float statusRot = disabled ? (compact ? -6.0f : -7.5f) : -5.5f;
        float statusScale = compact ? 0.66f : (heroW < 280 ? 0.78f : 0.88f);
        float[] stampEnv = null;
        float statusCx = 0.0f;
        float statusCy = 0.0f;

        if (wantStatusStamp) {
            float maxUpperSpanH = Math.max(12.0f, (metaRowTopY - 2.0f) - (hy + 1.0f));
            stampEnv = DecoArt.angledStatusStampEnvelope(this.font, statusMain, statusSub, statusRot, statusScale);
            if (stampEnv[1] > maxUpperSpanH) {
                statusScale = Math.max(0.62f, statusScale * (maxUpperSpanH / stampEnv[1]));
                stampEnv = DecoArt.angledStatusStampEnvelope(this.font, statusMain, statusSub, statusRot, statusScale);
            }
            float rightAnchor = (postR >= 6.0f ? postLeftEdge - 5.0f : rightEdge - 2.0f);
            statusCx = rightAnchor - stampEnv[0] * 0.5f;
            float minLeftForTitle = tx + (compact ? 44.0f : 68.0f) + stampEnv[0] * 0.5f;
            if (!disabled && statusCx < minLeftForTitle) {
                wantStatusStamp = false;
                stampEnv = null;
            } else if (statusCx < minLeftForTitle) {
                statusScale = 0.62f;
                statusRot = -5.0f;
                stampEnv = DecoArt.angledStatusStampEnvelope(this.font, statusMain, null, statusRot, statusScale);
                statusCx = Math.max(tx + 36.0f + stampEnv[0] * 0.5f, rightAnchor - stampEnv[0] * 0.5f);
            }
            if (wantStatusStamp && stampEnv != null) {
                float idealCy = hy + (metaRowTopY - hy) * 0.52f;
                float minCy = hy + 1.0f + stampEnv[1] * 0.5f;
                float maxCy = metaRowTopY - 1.8f - stampEnv[1] * 0.5f;
                statusCy = maxCy >= minCy ? Mth.clamp(idealCy, minCy, maxCy) : (minCy + maxCy) * 0.5f;
            }
        }

        float titleRightBound = wantStatusStamp && stampEnv != null
                ? Math.max(tx + 36.0f, statusCx - stampEnv[0] * 0.5f - 5.0f)
                : Math.max(tx + 44.0f, postLeftEdge - 5.0f);
        float codeRightBound = target instanceof SRERole
                ? titleRightBound : Math.max(titleRightBound, postLeftEdge - 5.0f);

        // Tier 1: 档案序列号与注册 ID 眉题
        String id = RoleArchiveCatalog.safeIdentifierString(target);
        Component serialLine = target instanceof SRERole
                ? Component.literal("ID · " + id)
                : DecoArt.oswald("DOSSIER " + RoleArchiveCatalog.serialCode(id)
                        + "  \u00B7  " + RoleArchiveCatalog.factionEnglishCode(target)
                        + (compact ? "" : "  \u00B7  " + id));
        float codeScale = DecoArt.oswaldScale(0.65f);
        Component codeComp = TicketArt.fit(this.font, serialLine,
                Math.max(24.0f, (codeRightBound - tx) / codeScale));
        float codeY = hy + (compact ? 1.5f : 2.5f);
        if (bindInteractiveChips && target instanceof SRERole role && role.identifier() != null) {
            displayedIdRole = role;
            idX = Math.round(tx);
            idY = Math.round(codeY) - 1;
            idW = Math.round(font.width(codeComp) * codeScale);
            idH = Math.round(font.lineHeight * codeScale) + 2;
        }
        boolean hoverId = bindInteractiveChips && hitRoleId(mx, my);
        DecoArt.scaled(g, this.font, codeComp, tx, codeY, codeScale,
                DecoArt.a(hoverId ? DecoArt.paperInkTitle() : DecoArt.paperInkMuted(), 0.92f * alpha), false);

        // Tier 2: 醒目角色主标题
        Component rawName = RoleArchiveCatalog.displayNameOf(target);
        Component cleanName = Component.literal(rawName.getString()).withStyle(ChatFormatting.BOLD);
        float availTitleW = Math.max(32.0f, titleRightBound - tx);
        float nameScale = compact ? TicketArt.crisp(1.08f) : 1.0f;
        if (!compact) {
            float big = TicketArt.crisp(1.72f);
            float mid = TicketArt.crisp(1.38f);
            if (this.font.width(cleanName) * big <= availTitleW) nameScale = big;
            else if (this.font.width(cleanName) * mid <= availTitleW) nameScale = mid;
        } else if (this.font.width(cleanName) * nameScale > availTitleW) {
            nameScale = Math.max(0.80f, TicketArt.crisp(availTitleW / Math.max(1, this.font.width(cleanName))));
        }
        float nameY = compact ? hy + 13.0f : hy + 15.8f + (1.72f - Math.min(1.72f, nameScale)) * 3.0f;
        Component fittedName = this.font.width(cleanName) * nameScale <= availTitleW + 0.5f
                ? cleanName
                : TicketArt.fit(this.font, cleanName, availTitleW / nameScale);
        DecoArt.scaled(g, this.font, fittedName, tx, nameY, nameScale,
                DecoArt.a(DecoArt.paperInkTitle(), alpha), false);

        // Tier 3: 纯净阵营徽签 + 随机池属性同基线排版（彻底删除多余叠线与「不可随机」后方丑陋的按钮！）
        Component factionComp = RoleArchiveCatalog.factionLabel(target);
        String factionPlain = factionComp.getString().isEmpty()
                ? RoleUtils.getRoleOrModifierOrItemTypeName(target).getString()
                : factionComp.getString();
        float metaScale = compact ? TicketArt.crisp(0.76f) : TicketArt.crisp(0.84f);
        float badgeH = compact ? 11.0f : 13.0f;
        float badgeY = metaRowTopY;

        Component rndText = null;
        float rndW = 0.0f;
        if (target instanceof SRERole) {
            rndText = Component.translatable(rnd
                    ? "screen.habitrain_core.role_archive.stub_random_yes"
                    : "screen.habitrain_core.role_archive.stub_random_no");
            rndW = this.font.width(rndText) * metaScale;
        }

        float totalAvailMetaW = Math.max(44.0f, rightEdge - tx);
        float dotSpan = rndText != null ? (compact ? 10.0f : 14.0f) : 0.0f;
        float maxBadgeW = Math.max(compact ? 36.0f : 56.0f, totalAvailMetaW - (rndW + dotSpan));
        float badgePadL = compact ? 8.5f : 10.5f;
        float badgePadR = compact ? 4.5f : 6.0f;
        Component boldFac = Component.literal(factionPlain).withStyle(ChatFormatting.BOLD);
        Component fittedFac = TicketArt.fit(this.font, boldFac, Math.max(18.0f, (maxBadgeW - badgePadL - badgePadR) / metaScale));
        float badgeW = Math.min(maxBadgeW, badgePadL + this.font.width(fittedFac) * metaScale + badgePadR);

        float dark = ArchiveMaterial.lampDarkness();
        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        int badgeTop = DecoArt.mix(DecoArt.PAPER_CREAM, wax, 0.13f);
        int badgeBot = DecoArt.mix(DecoArt.PAPER_BOT, wax, 0.16f);
        int badgeStroke = DecoArt.mix(DecoArt.PAPER_RULE, wax, 0.55f);
        int badgePipCol = wax;
        int facTextCol = wax;
        if (dark > 0.004f) {
            badgeTop = DecoArt.mix(badgeTop, 0xFF131D30, dark * 0.86f);
            badgeBot = DecoArt.mix(badgeBot, 0xFF0D1524, dark * 0.88f);
            badgeStroke = DecoArt.mix(badgeStroke, DecoArt.mix(0xFF3E567C, fluoRgb, 0.55f), dark * 0.85f);
            badgePipCol = DecoArt.mix(wax, fluoRgb, fluo * 0.80f);
            facTextCol = DecoArt.mix(wax, DecoArt.mix(0xFFEAF2FC, fluoRgb, 0.42f), dark * 0.92f);
        }

        float badgePipX = tx + (compact ? 4.5f : 5.5f);
        float badgePipY = badgeY + badgeH * 0.5f;
        GuiGeo metaGeo = GuiGeo.begin(g);
        DecoArt.softChamferBox(metaGeo, tx, badgeY, badgeW, badgeH, 2.0f,
                DecoArt.a(badgeTop, 0.90f * alpha),
                DecoArt.a(badgeBot, 0.90f * alpha),
                DecoArt.a(badgeStroke, 0.78f * alpha), alpha);
        metaGeo.diamond(badgePipX, badgePipY, 1.55f, 1.55f, DecoArt.a(badgePipCol, 0.95f * alpha));

        float textY = badgeY + (badgeH - 8.0f * metaScale) * 0.5f + 0.2f;
        if (rndText != null) {
            float sepX = tx + badgeW + dotSpan * 0.5f;
            metaGeo.disc(sepX, badgeY + badgeH * 0.5f, 0.85f, DecoArt.a(DecoArt.paperRuleCol(), 0.72f * alpha));
        }
        metaGeo.end();
        if (fluo > 0.004f) {
            GuiGeo metaGlow = GuiGeo.glow(g);
            metaGlow.softGlow(badgePipX, badgePipY, 4.6f, 4.6f, fluoRgb,
                    Math.min(255, Math.round(38.0f * fluo * alpha)));
            metaGlow.softGlow(tx + badgeW * 0.5f, badgePipY, badgeW * 0.52f, badgeH * 0.65f, fluoRgb,
                    Math.min(255, Math.round(16.0f * fluo * alpha)));
            metaGlow.end();
        }

        DecoArt.scaled(g, this.font, fittedFac, tx + badgePadL, textY, metaScale,
                DecoArt.a(facTextCol, alpha), dark > 0.45f);
        if (rndText != null) {
            int rndCol = rnd ? DecoArt.paperInkSepia() : DecoArt.mix(DecoArt.STAMP_STEEL, 0xFF19355A, dark * 0.65f);
            DecoArt.scaled(g, this.font, rndText, tx + badgeW + dotSpan, textY, metaScale,
                    DecoArt.a(rndCol, 0.95f * alpha), false);
        }

        if (wantStatusStamp && stampEnv != null) {
            int stampColor = disabled ? DecoArt.POSTMARK_RED : DecoArt.STAMP_STEEL;
            float stampAlpha = disabled ? alpha * 0.92f : alpha * 0.84f;
            DecoArt.drawAngledStatusStamp(g, this.font, statusCx, statusCy,
                    statusMain, statusScale >= 0.86f ? statusSub : null,
                    statusRot, slam, stampColor, stampAlpha, disabled ? seed : seed + 7, statusScale);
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
        float dark = ArchiveMaterial.lampDarkness();
        float lum = 1.0f - 0.46f * dark;
        Component hint = Component.translatable("screen.habitrain_core.role_archive.footer_hint");
        Component fitted = TicketArt.fit(this.font, hint, Math.max(80, this.width - 28));
        int w = this.font.width(fitted);
        float cx = this.width * 0.5f;
        float y = this.height - footerH + (footerH - 8) / 2.0f;
        int pipCol = DecoArt.mix(DecoArt.BRASS_BRIGHT, 0xFF6B84A8, dark * 0.78f);
        int txtCol = DecoArt.mix(DecoArt.INK_BRIGHT, 0xFF96ACC8, dark * 0.76f);
        GuiGeo geo = GuiGeo.begin(g);
        geo.diamond(cx - w * 0.5f - 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(pipCol, 0.84f * alpha * lum));
        geo.diamond(cx + w * 0.5f + 7.0f, y + 4.0f, 2.0f, 1.6f, DecoArt.a(pipCol, 0.84f * alpha * lum));
        geo.end();
        DecoArt.centered(g, this.font, fitted, cx, y, DecoArt.a(txtCol, 0.88f * alpha * lum), true);
    }

    // ==================== 交互输入 ====================

    private boolean hitRoleId(int x, int y) {
        return displayedIdRole != null && displayedIdRole == selectedEntry
                && inRect(x, y, contentX, contentY, contentW, contentH) && inRect(x, y, idX, idY, idW, idH)
                && RoleArchiveCatalog.visible(displayedIdRole);
    }

    private boolean hitSearchAll(int x, int y) {
        return catalog.hasExcludedRoleMatches()
                && inRect(x, y, rosterX + pad, panelY + pad, rosterW - pad * 2, colHeadH);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closingAtMs >= 0L) return true;
        if (button != 0) return super.mouseClicked(mx, my, button);
        int sx = (int) mx;
        int sy = (int) my;

        // 1) 屏幕空间控件：顶栏按钮（与最顶层 HUD 渲染顺序完全一致）与前景 3D 黄铜阅读台灯开关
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

        // 屏幕左缘露出的筛选护封边角点击直接唤出左拉窥视（严格在 peekHotzoneRightScreenX 内，绝不误吞中栏车票）
        if (hasEnteredDetailStage && !edgePeekActive && cameraPanX > detailStagePanX * 0.45f
                && sx >= 0 && sx <= peekHotzoneRightScreenX() && sy >= panelY && sy < panelY + panelH) {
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

        if (hitRoleId(x, y)) {
            minecraft.keyboardHandler.setClipboard(displayedIdRole.identifier().toString());
            copiedIdUntil = Util.getMillis() + 1500L;
            ArchiveSounds.apply();
            return true;
        }
        if (hitSearchAll(x, y)) {
            catalog.clearSearchScope();
            computeLayout();
            applyListChange(true);
            scrollCategoryIntoView(false);
            ArchiveSounds.apply();
            return true;
        }
        if (!catalog.hasExcludedRoleMatches() && rosterModeBtnW > 0
                && RoleArchiveCatalog.canUseCurrentMode(this.minecraft)
                && inRect(x, y, rosterModeBtnX, rosterModeBtnY, rosterModeBtnW, rosterModeBtnH)) {
            setFilterMode(catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT
                    ? RoleArchiveCatalog.FilterMode.ALL
                    : RoleArchiveCatalog.FilterMode.CURRENT);
            return true;
        }

        // 职业列表底部的唯一搜索框（在所有机位下均可直接点击输入与清空）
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
        } else if (searchBox != null && searchBox.isFocused()) {
            searchBox.setFocused(false);
            if (getFocused() == searchBox) {
                setFocused(null);
            }
        }

        if (leftColumnOpen) {
            if ((collapseBtnW > 0 && inRect(x, y, collapseBtnX, collapseBtnY, collapseBtnW, collapseBtnH))
                    || inRect(x, y, pocketX + pocketW - 6, panelY + panelH / 2 - 20, 12, 40)) {
                if (selectedEntry != null) {
                    enterDetailStage();
                    ArchiveSounds.category();
                }
                return true;
            }
            if (catalog.hasActiveFilters() && inRect(x, y, resetX, resetY, resetW, resetH)) {
                resetAllFilters();
                computeLayout();
                enterDetailStage();
                return true;
            }
            if (modeBarH > 0 && inRect(x, y, modeBarX, modeBarY, modeBarW, modeBarH)) {
                int modeGap = compact ? 2 : 3;
                int allX = modeBarX + modeCurW + modeGap;
                if (x < modeBarX + modeCurW) {
                    setFilterMode(RoleArchiveCatalog.FilterMode.CURRENT);
                } else if (x >= allX) {
                    setFilterMode(RoleArchiveCatalog.FilterMode.ALL);
                }
                return true;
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
            float clampW = solveClipboardClampWidth(sheetW, sheetY, headerY + headerH, compact);
            float clampCx = sheetX + sheetW * 0.5f;
            int clampHitTop = Math.max(headerY + headerH + 1, Math.round(ArchiveHardware3D.clipboardClampTopY(sheetY, clampW)));
            if (inRect(x, y, Math.round(clampCx - clampW * 0.52f), clampHitTop,
                    Math.round(clampW * 1.04f), Math.max(12, sheetY + 14 - clampHitTop))) {
                enterDetailStage();
                long now = Util.getMillis();
                clampClickAtMs = now;
                selectedAtMs = now;
                if (detailTargetScroll > 1.0f) {
                    jumpToSection(0, false);
                }
                backdrop.triggerCarriageShimmer();
                ArchiveSounds.tab();
                return true;
            }

            if (maxDetailScroll > 0.5f && inRect(x, y, detailSbX - 2, contentY + 4, SCROLL_W + 4, Math.max(24, contentH - 8))) {
                draggingDetailSb = true;
                dragStartY = my;
                dragStartScroll = detailTargetScroll;
                jumpingToAnchor = false;
                return true;
            }

            // 名字下方的章节跳转标签点击（含下滚吸顶态优先命中）
            int tagIdx = hitTestSectionJumpTag(x, y);
            if (tagIdx >= 0) {
                jumpToSection(tagIdx, true);
                return true;
            }

            if (inRect(x, y, contentX, contentY, contentW, contentH)) {
                boolean stickyTags = detailTabs.size() > 1 && (contentY - Math.round(detailScroll) + tagBarLocalY) < contentY;
                if (stickyTags && y < contentY + tagBarH + 3) {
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
            int sbH = Math.max(24, contentH - 8);
            float thumbH = Math.max(SCROLL_MIN_THUMB, sbH * Math.min(1.0f, sbH / (float) totalH));
            float track = Math.max(1.0f, sbH - thumbH);
            detailTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxDetailScroll), 0.0f, maxDetailScroll);
            detailScroll = detailTargetScroll;
            jumpingToAnchor = false;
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
        int wx = (int) Math.round(mx + cameraPanX);
        int wy = (int) my;
        boolean leftColumnOpen = cameraPanX < Math.max(24.0f, detailStagePanX * 0.55f);

        if (leftColumnOpen && inRect(wx, wy, filterX - 4, panelY, filterW + 6, panelH)) {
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
        if (selectedEntry != null && inRect(wx, wy, detailX, panelY, detailW, panelH)) {
            jumpingToAnchor = false;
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
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        if ((keyCode == GLFW.GLFW_KEY_F && hasControlDown()) || (keyCode == GLFW.GLFW_KEY_SLASH && !searchFocused)) {
            if (searchBox != null) {
                searchBox.visible = true;
                searchBox.active = true;
                searchBox.setFocused(true);
                setFocused(searchBox);
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F6) {
            if (!ClientKeyEdgeGuard.isRepeatEvent()) {
                toggleLightweightMode();
            }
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
        if (searchBox != null && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    private static boolean inRect(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
