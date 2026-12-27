package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.network.OptionVotePayload;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 开局转场：一叠车票从四周飘落、铺满整个屏幕，最后一张「登车凭证」落在正中。
 *
 * <p>全程由服务端权威信号 + 本地 {@link VoteLaunchSession} 驱动：</p>
 * <ol>
 *   <li><b>重置地图</b>：投票结束后上游重置地图期间不开本屏，只在屏幕顶部挂
 *       {@link MapResetProgressHud} 进度牌，玩家可自由操作。</li>
 *   <li><b>判定点 A</b>：地图重置完成（{@code MapVoteStartConfirmedPayload}），约 3 秒后服务端传送玩家。
 *       此时打开本屏：十几张车票（落选地图的车票）从屏幕外打着旋飘进来，赶在传送前铺满画面；
 *       登车凭证最后落定，票面印着终点站、模式、人数与线路进度。hide 已锁定。
 *       玩家无法隐藏或跳过本屏，输入一律吞掉。</li>
 *   <li><b>判定点 B</b>：环境就绪（{@link #confirmLaunch}）后，登车凭证上「啪」地盖下「对局开始」章、
 *       票根打孔。</li>
 *   <li><b>交还</b>：SRE 进入 ACTIVE（{@link #markGameActive()}）后，四周车票被风吹散，
 *       登车凭证沿撕票线撕开——票根落下、票身飞走，游戏世界随之露出。</li>
 * </ol>
 *
 * <p>{@link #openSafetyCover}：判定点 B 时若本屏意外不在（被别的界面顶掉），立即铺满车票重新盖住，
 * 若 session 已 launchConfirmed 再盖章。</p>
 *
 * <p>交还时 SRE 原版黑场与开场相机动画仍在宽限期内被屏蔽（见
 * {@code VoteLaunchFadeBlockMixin} / {@code VoteLaunchCameraBlockMixin}）。</p>
 */
public final class VoteLaunchTransitionScreen extends Screen {
    private static final long MIN_LOADING_MILLIS = 400L;
    /** 票堆飘落铺满屏幕、登车凭证落定的总时长（可见路径）。 */
    private static final long ENTER_MILLIS = 1_700L;
    /** 盖章到标题停留开始的时长。 */
    private static final long CONTENT_SWITCH_MILLIS = 700L;
    /** 「对局开始」章盖下后的停留时长，之后进入巡航氛围。 */
    private static final long TITLE_HOLD_MILLIS = 1_500L;
    /** 车票吹散、登车凭证撕开并飞走的总时长。 */
    private static final long EXIT_MILLIS = 1_240L;
    /** 撕票预备张力时长（毫秒）：此窗口内主票与票根反向微扭拉伸，320ms 瞬间咬合撕裂。 */
    static final float TEAR_AT_MILLIS = 320.0f;
    /** 盖章前指南针旋转缩小淡出窗口（毫秒）。 */
    private static final long COMPASS_FADE_MILLIS = 180L;
    /** 巡航氛围过渡时长（毫秒）：等待提示淡入。 */
    private static final long CRUISE_TRANSITION_MILLIS = 1_500L;
    /**
     * 确认后仍未收到 ACTIVE 的极端兜底（毫秒）。
     *
     * <p>正常交还路径：成功由 {@link #markGameActive()}（ACTIVE）触发、失败由
     * {@link #markGameAborted()}（服务端开局中止信号）触发，二者都不应依赖此兜底。
     * 此值仅兜底"客户端丢了 ACTIVE 包/服务端状态异常"等极端情况。必须设得足够长，
     * 因为 SRE {@code initializeGame} 角色分配实测可耗时 30-34s（trueStartGame → ACTIVE）；
     * 收紧会导致动画在 ACTIVE 到达前被截断、SRE 相机 intro 时序错乱。</p>
     */
    private static final long GAME_ACTIVE_FALLBACK_MILLIS = 100_000L;
    /** 交还后仍屏蔽 SRE 相机 intro 的宽限期（毫秒）。相机 intro 默认 100 tick=5s，多留余量。 */
    private static final long CAMERA_BLOCK_GRACE_MILLIS = 7_000L;
    /**
     * 交还世界后继续阻止场景环境音启动的短宽限期。
     *
     * <p>开局时冒险模式、场景设置与传送位置不是一个原子客户端状态；给位置/区块判定
     * 额外半秒稳定下来，可避免旧大厅位置短暂满足“对局中且露天”而误启外部列车声。</p>
     */
    private static final long AMBIENT_SOUND_GRACE_MILLIS = 500L;
    /** 被覆盖的投票页含有带深度的文字；车票层整体抬到更高的深度绘制，并逐张递增。 */
    private static final float LAYER_Z = 400.0f;

    // ---- 登车凭证编排（相对飘落起点，可见路径时间轴） ----
    private static final long HERO_DELAY = 880L;
    private static final long HERO_FLIGHT = 800L;
    private static final long TICKET_STAGGER = 52L;
    private static final long STAMP_SLAM_MILLIS = 210L;

    private static final int VOID = RailArt.NIGHT_0;
    private static final int GOLD_DARK = RailArt.BRASS_DIM;

    /** 被车票覆盖的投票页，仅在飘落阶段作为背景渲染。 */
    private final Screen coveredScreen;
    /** 车票散去后真正交还的页面（已剥离 OptionVoteScreen）。 */
    private final Screen destination;
    private String winningMapId;
    private long startedAtMillis = Util.getMillis();

    // 服务端加载信息（由 Session / MapVoteProgressPayload 更新）
    private int progress = 0;
    private int playerCount = 0;
    private int killerCount = 0;
    private String modeId = "";
    /** 平滑后的显示进度：服务端进度是阶梯式跳变，直接绘制会一顿一顿。 */
    private float displayedProgress = -1.0f;
    private long lastFrameMillis;

    // 阶段状态
    private boolean launchConfirmed;
    private long launchConfirmedAtMillis;
    private boolean exitStarted;
    private long exitStartAtMillis;
    private boolean completed;
    private boolean gameActive; // OnGameStartedClient 已触发
    /**
     * 转场期间服务端要求关闭界面（SRE trueStartGame 的 CloseUiPayload，被 SlothScreenLockMixin 暂扣）。
     * 此时原界面（如每日终端的商店页）已被服务端判定作废：不再作为背景绘制，结束时交还空界面。
     */
    private boolean closeRequested;

    /** 保险开屏：车票已铺满，跳过飘落。 */
    private final boolean skipEnterAnimation;

    private final List<FlyTicket> pile = new ArrayList<>();
    private final List<GuiGeo.CachedMesh> pileMeshes = new ArrayList<>();
    private boolean reducedMotion;
    private final GuiGeo.CachedMesh lightPaper = new GuiGeo.CachedMesh();
    /** 音效只播一次；首帧把开屏前就已发生的节点标记为已播，避免保险开屏时补放一串。 */
    private boolean[] pileSounded = new boolean[0];
    private boolean soundsPrimed;
    private boolean heroSounded;
    private boolean stampSounded;
    private boolean tearSounded;
    private FlyTicket hero;
    private TicketArt.Shape heroShape;
    private final int serial;

    public VoteLaunchTransitionScreen(Screen destination, String winningMapId) {
        this(destination, winningMapId, false);
    }

    /** @param skipEnter true=车票直接铺满，不播飘落入场 */
    private VoteLaunchTransitionScreen(Screen destination, String winningMapId, boolean skipEnter) {
        super(OptionVoteTexts.transitionTitle());
        this.destination = OptionVoteScreen.sanitizeReturnScreen(destination);
        this.coveredScreen = (destination instanceof OptionVoteScreen) ? destination : this.destination;
        this.winningMapId = winningMapId == null ? "" : winningMapId;
        this.skipEnterAnimation = skipEnter;
        this.serial = 100_000 + Math.floorMod(this.winningMapId.hashCode() * 31 + (int) (startedAtMillis / 1000L), 900_000);
        pullFromSession();
    }

    /**
     * 本屏意外丢失时的保险全屏盖住（车票立即铺满）。若 session 已 launchConfirmed，再盖章。
     */
    public static VoteLaunchTransitionScreen openSafetyCover(Screen parent) {
        VoteLaunchTransitionScreen screen = new VoteLaunchTransitionScreen(
                parent,
                VoteLaunchSession.getWinningMapId(),
                true);
        if (VoteLaunchSession.isLaunchConfirmed()) {
            screen.confirmLaunch(VoteLaunchSession.getWinningMapId());
        }
        return screen;
    }

    @Override
    protected void init() {
        super.init();
        VoteLaunchOverlayState.setActive(true);
        if (destination != null) {
            destination.resize(minecraft, width, height);
        }
        if (coveredScreen != null && coveredScreen != destination) {
            coveredScreen.resize(minecraft, width, height);
        }
        layoutTickets();
    }

    @Override
    public void removed() {
        releasePile();
        super.removed();
        if (!completed) {
            VoteLaunchOverlayState.clear();
        }
    }

    private void releasePile() {
        pileMeshes.forEach(GuiGeo.CachedMesh::close);
        pileMeshes.clear();
        lightPaper.close();
    }

    /** 服务端加载进度更新（MapVoteProgressPayload / Session）。 */
    public void updateProgress(int prog, int players, int killers, String map, String mode) {
        this.progress = Math.max(this.progress, Mth.clamp(prog, 0, 100));
        if (players > 0) this.playerCount = players;
        if (killers >= 0) this.killerCount = killers;
        if (map != null && !map.isBlank()) this.winningMapId = map;
        if (mode != null && !mode.isBlank()) this.modeId = mode;
    }

    public void pullFromSession() {
        if (!VoteLaunchSession.isActive()) return;
        updateProgress(
                VoteLaunchSession.getProgress(),
                VoteLaunchSession.getPlayerCount(),
                VoteLaunchSession.getKillerCount(),
                VoteLaunchSession.getMapId(),
                VoteLaunchSession.getModeId());
        if (VoteLaunchSession.isGameActive()) {
            gameActive = true;
        }
        if (VoteLaunchSession.isLaunchConfirmed() && !launchConfirmed) {
            confirmLaunch(VoteLaunchSession.getWinningMapId());
        }
    }

    private boolean auditLocked;
    private long auditElapsedMs;
    private boolean auditConfirmed;
    private long auditConfirmedElapsedMs;
    private boolean auditActive;
    private long auditExitElapsedMs;
    private float auditDispProg;

    /** 仅供离线视觉自测定位精确动画时刻（生产运行期不调用）。 */
    void seekForSelfTest(long elapsedMs, boolean confirmed, long confirmedElapsedMs,
                         boolean active, long exitElapsedMs, float dispProg) {
        long now = Util.getMillis();
        this.startedAtMillis = now - elapsedMs;
        this.displayedProgress = dispProg;
        this.launchConfirmed = confirmed;
        this.launchConfirmedAtMillis = confirmed ? now - confirmedElapsedMs : 0L;
        this.gameActive = active;
        this.exitStarted = exitElapsedMs >= 0L;
        this.exitStartAtMillis = exitElapsedMs >= 0L ? now - exitElapsedMs : 0L;
    }

    public void lockForAudit(long elapsedMs, boolean confirmed, long confirmedElapsedMs,
                             boolean active, long exitElapsedMs, float dispProg) {
        this.auditLocked = true;
        this.auditElapsedMs = elapsedMs;
        this.auditConfirmed = confirmed;
        this.auditConfirmedElapsedMs = confirmedElapsedMs;
        this.auditActive = active;
        this.auditExitElapsedMs = exitElapsedMs;
        this.auditDispProg = dispProg;
        seekForSelfTest(elapsedMs, confirmed, confirmedElapsedMs, active, exitElapsedMs, dispProg);
    }

    public void clearAuditLock() {
        this.auditLocked = false;
    }

    /** 服务端确认 SRE 与 API 的对局环境均已应用（判定点 B）。 */
    public void confirmLaunch(String confirmedMapId) {
        if (confirmedMapId != null && !confirmedMapId.isBlank()) {
            winningMapId = confirmedMapId;
        }
        if (!launchConfirmed) {
            launchConfirmed = true;
            launchConfirmedAtMillis = Util.getMillis();
        }
    }

    /** 服务端要求关闭界面时由 SlothScreenLockMixin 调用：转场照常播完，但不再交还原界面。 */
    public void markCloseRequested() {
        closeRequested = true;
    }

    /** 服务端对局进入 ACTIVE（OnGameStartedClient）后由接收器调用，交还画面。 */
    public void markGameActive() {
        gameActive = true;
    }

    /** 服务端确认开局中止（如参与人数不足）后由接收器调用：立即交还画面，不再等待 ACTIVE。 */
    public void markGameAborted() {
        completeTransition(false);
    }

    @Override
    public void tick() {
        if (auditLocked) {
            seekForSelfTest(auditElapsedMs, auditConfirmed, auditConfirmedElapsedMs,
                    auditActive, auditExitElapsedMs, auditDispProg);
            return;
        }
        pullFromSession();
        long now = Util.getMillis();

        // 加载期最短停留
        if (!launchConfirmed && now - startedAtMillis < MIN_LOADING_MILLIS) {
            return;
        }
        if (!launchConfirmed) {
            // 本屏在判定点 A 才打开，之后的传送 + 角色分配（trueStartGame → ACTIVE）可能要 30 多秒，
            // 兜底必须同样宽松，否则会在玩家还没进入对局时提前交还画面。
            if (now - startedAtMillis >= GAME_ACTIVE_FALLBACK_MILLIS) {
                completeTransition(true);
            }
            return;
        }
        if (!exitStarted) {
            long minExitAt = stampAtMillis() + CONTENT_SWITCH_MILLIS + TITLE_HOLD_MILLIS;
            if (now >= minExitAt && (gameActive
                    || now - launchConfirmedAtMillis >= GAME_ACTIVE_FALLBACK_MILLIS)) {
                startExit(now);
            }
        } else if (exitProgress() >= 1.0f) {
            completeTransition(true);
        }
    }

    private void startExit(long now) {
        if (exitStarted) return;
        exitStarted = true;
        exitStartAtMillis = now;
    }

    // ==================== 时间轴 ====================

    /** 飘落编排的本地时钟（毫秒）；保险开屏跳过入场时视为早已落定。 */
    private float enterClock(long now) {
        if (skipEnterAnimation) {
            return ENTER_MILLIS + 10_000.0f;
        }
        return now - startedAtMillis;
    }

    private long heroLandedAtMillis() {
        if (skipEnterAnimation) {
            return startedAtMillis - 10_000L;
        }
        return startedAtMillis + HERO_DELAY + HERO_FLIGHT;
    }

    /** 「对局开始」章落下的时刻：登车凭证落定且开局已确认之后，预留 180ms 指南针平滑旋转退场。 */
    private long stampAtMillis() {
        return Math.max(launchConfirmedAtMillis, heroLandedAtMillis()) + COMPASS_FADE_MILLIS;
    }

    private float exitProgress() {
        if (!exitStarted) return 0.0f;
        return Mth.clamp((Util.getMillis() - exitStartAtMillis) / (float) EXIT_MILLIS, 0.0f, 1.0f);
    }

    // ==================== 车票编排 ====================

    /**
     * 生成票堆：3~4 列 × 4 行的网格（带抖动与小角度）保证铺满，再加几张大角度的散票打破规整，
     * 最后是正中的登车凭证。种子固定，同一屏尺寸下编排稳定。
     */
    private void layoutTickets() {
        releasePile();
        pile.clear();
        reducedMotion = ClientVisualPreferences.isLowMotionEnabled()
                || minecraft.options.screenEffectScale().get() <= 0.01;
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        float heroW = Math.max(60.0f, Math.min(Math.min(safeW * 0.86f, 470.0f), safeH * 0.8f * 2.05f));
        float heroH = Math.max(30.0f, heroW / 2.05f);
        heroShape = TicketArt.Shape.of(heroW, heroH, 0.78f);
        float diag = Math.max(1.0f, Mth.sqrt(safeW * safeW + safeH * safeH));
        hero = new FlyTicket(safeW / 2.0f, safeH / 2.0f + 2.0f, 0.0f, heroW, heroH, TicketArt.IVORY,
                -safeW * 0.25f, safeH + heroH, -24.0f, safeW * 0.18f, safeH * 0.62f,
                1.1f, 0.6f, 7, "", HERO_DELAY, HERO_FLIGHT, 0.0f, -1.0f, 0.0f, 0L);
        hero = hero.withStartDistance(diag);
        if (reducedMotion) return; // No pile, mesh handles or lost-map labels for one visible ticket.
        Rng rng = new Rng(0x5EED_1234L + safeW * 31L + safeH * 17L);
        int cols = safeW > safeH * 2.1f ? 4 : 3;
        int rows = 4;
        float cellW = safeW / (float) cols;
        float cellH = safeH / (float) rows;
        float th = cellH * 1.75f;
        float tw = Math.max(cellW * 1.45f, th * 1.9f);
        List<String> names = pileNames();
        List<FlyTicket> grid = new ArrayList<>();
        int nameIndex = 0;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                float tx = (col + 0.5f) * cellW + rng.range(-0.08f, 0.08f) * cellW;
                float ty = (row + 0.5f) * cellH + rng.range(-0.1f, 0.1f) * cellH;
                float rot = rng.range(-9.0f, 9.0f);
                grid.add(flyTicket(rng, tx, ty, rot, tw * rng.range(0.96f, 1.04f), th, names, nameIndex++));
            }
        }
        // 洗牌：飘落顺序随机，但外圈略早，整体由外向内铺满
        for (int i = grid.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            FlyTicket swap = grid.get(i);
            grid.set(i, grid.get(j));
            grid.set(j, swap);
        }
        pile.addAll(grid);
        for (int i = 0; i < 4; i++) {
            float tx = safeW * rng.range(0.12f, 0.88f);
            float ty = safeH * (i < 2 ? rng.range(0.1f, 0.35f) : rng.range(0.65f, 0.9f));
            pile.add(flyTicket(rng, tx, ty, rng.range(14.0f, 26.0f) * (rng.nextBoolean() ? 1 : -1),
                    tw * 0.9f, th * 0.9f, names, nameIndex++));
        }
        long delay = 0L;
        for (int i = 0; i < pile.size(); i++) {
            FlyTicket t = pile.get(i);
            pile.set(i, t.withTiming(delay, Math.round(rng.range(640.0f, 780.0f))));
            pileMeshes.add(new GuiGeo.CachedMesh());
            delay += TICKET_STAGGER;
        }
        // 退场：整体推迟至撕票触发时刻（TEAR_AT_MILLIS）之后，保证预备期背景稳定不提前漏出世界；
        // 320ms 撕裂瞬间由中心向外径向吹开，第一时间在画面中央让出车厢视野与登车报幕横幅
        float cx = safeW / 2.0f;
        float cy = safeH / 2.0f;
        float maxDist = Math.max(1.0f, Mth.sqrt(cx * cx + cy * cy));
        for (int i = 0; i < pile.size(); i++) {
            FlyTicket t = pile.get(i);
            float dist = Mth.sqrt((t.tx - cx) * (t.tx - cx) + (t.ty - cy) * (t.ty - cy));
            long exitDelay = Math.round(TEAR_AT_MILLIS
                    + Math.min(1.0f, dist / maxDist) * 105.0f + rng.range(0.0f, 28.0f));
            pile.set(i, t.withExitDelay(exitDelay));
        }
    }

    private FlyTicket flyTicket(Rng rng, float tx, float ty, float rot, float w, float h, List<String> names, int index) {
        int safeW = Math.max(1, width);
        int safeH = Math.max(1, height);
        float cx = safeW / 2.0f;
        float cy = safeH / 2.0f;
        float dx = tx - cx;
        float dy = ty - cy;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1.0f) {
            dx = rng.range(-1.0f, 1.0f);
            dy = -1.0f;
            len = Math.max(1.0e-4f, Mth.sqrt(dx * dx + dy * dy));
        }
        dx /= len;
        dy /= len;
        // 向外方向随机偏转 ±40°，再略偏向上方：像被风从高处吹落
        float ang = (float) Math.atan2(dy, dx) + rng.range(-0.7f, 0.7f);
        float ox = Mth.cos(ang);
        float oy = Mth.sin(ang) - 0.45f;
        float ol = Math.max(1.0e-4f, Mth.sqrt(ox * ox + oy * oy));
        ox /= ol;
        oy /= ol;
        float diag = Math.max(1.0f, Mth.sqrt(safeW * safeW + safeH * safeH));
        float distance = diag * rng.range(0.62f, 0.82f) + Math.max(w, h) * 0.5f;
        float sx = tx + ox * distance;
        float sy = ty + oy * distance;
        // 控制点：中点向一侧偏移，使轨迹成弧线
        float side = rng.nextBoolean() ? 1.0f : -1.0f;
        float ctrlX = (sx + tx) / 2.0f - oy * distance * 0.24f * side;
        float ctrlY = (sy + ty) / 2.0f + ox * distance * 0.24f * side;
        float startRot = rot + rng.range(28.0f, 70.0f) * (rng.nextBoolean() ? 1 : -1);
        TicketArt.Palette palette = TicketArt.PILE[rng.nextInt(TicketArt.PILE.length)];
        String name = names.isEmpty() ? "" : names.get(index % names.size());
        // 退场方向：沿中心向外，带些随机
        float exAng = (float) Math.atan2(ty - cy, tx - cx) + rng.range(-0.5f, 0.5f);
        return new FlyTicket(tx, ty, rot, w, h, palette, sx, sy, startRot, ctrlX, ctrlY,
                rng.range(1.2f, 2.2f), rng.range(0.0f, Mth.TWO_PI), rng.nextInt(10_000), name,
                0L, 700L, Mth.cos(exAng), Mth.sin(exAng), rng.range(30.0f, 90.0f) * (rng.nextBoolean() ? 1 : -1), 0L);
    }

    /** 票堆上印的站名：落选的候选地图；没有候选时用线路名。 */
    private List<String> pileNames() {
        List<String> names = new ArrayList<>();
        for (OptionVotePayload.Entry entry : OptionVoteState.getCandidates()) {
            if (!entry.optionId().equals(winningMapId)) {
                names.add(OptionVoteTexts.candidateLabel(entry.optionId(), entry.displayName()).getString());
            }
        }
        if (names.isEmpty()) {
            names.add(Component.translatable("vote.habitrain_core.transition.line").getString());
        }
        return names;
    }

    // ==================== 绘制 ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        boolean wasReduced = reducedMotion;
        reducedMotion = ClientVisualPreferences.isLowMotionEnabled()
                || (minecraft != null && minecraft.options.screenEffectScale().get() <= 0.01);
        if (hero == null || wasReduced != reducedMotion) layoutTickets();
        if (auditLocked) {
            seekForSelfTest(auditElapsedMs, auditConfirmed, auditConfirmedElapsedMs,
                    auditActive, auditExitElapsedMs, auditDispProg);
        } else {
            advanceDisplayedProgress();
        }
        long now = Util.getMillis();
        float clock = reducedMotion ? ENTER_MILLIS + 10_000 : enterClock(now);
        float exitClock = exitStarted ? now - exitStartAtMillis : -1.0f;
        var relaySnap = RoundWelcomeHudRenderer.syncWithLaunchTransition(exitStarted, exitClock, reducedMotion, now);
        playSounds(clock, now, exitClock);

        // 背景压暗：随车票铺开由透明变为不透明；320ms 撕裂瞬间迅速退散露出实机车厢与登车报幕横幅
        boolean light = reducedMotion && LightMotion.enabled();
        long elapsed = now - startedAtMillis;
        // Keep the previous screen behind the fade. A recovery cover must hide the world immediately.
        float cover = light && !skipEnterAnimation ? LightMotion.enter(elapsed, 140)
                : TransitionFx.easeInOutCubic(clock / 1300.0f);
        if (exitClock >= TEAR_AT_MILLIS) {
            cover *= 1.0f - TransitionFx.easeOutCubic((exitClock - TEAR_AT_MILLIS) / 520.0f);
        }

        if (coveredScreen != null && !closeRequested && !exitStarted && cover < 0.999f) {
            coveredScreen.render(g, mouseX, mouseY, partialTick);
        }
        g.flush();

        // 登车凭证落定时的一下轻震
        float landAge = now - heroLandedAtMillis();
        float shake = landAge >= 0.0f && landAge < 200.0f ? (1.0f - landAge / 200.0f) * 1.6f : 0.0f;
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, LAYER_Z);
            if (reducedMotion) {
                float relayAt = RoundStartRelayController.REDUCED_MOTION_REVEAL_AT_MILLIS;
                float veil = 1.0f - TransitionFx.easeInOutCubic((exitClock - relayAt) / 650.0f);
                if (light && !exitStarted) veil *= cover;
                renderBackdrop(g, veil);
                if (relaySnap.renderThroughTearNow()) {
                    g.pose().pushPose();
                    try {
                        g.pose().translate(0.0f, 0.0f, 0.5f);
                        RoundWelcomeHudRenderer.renderThroughTearOverlay(g);
                    } finally {
                        g.pose().popPose();
                    }
                }
                if (exitClock < relayAt) {
                    float opacity = light ? LightMotion.boardingAlpha(elapsed, exitClock, skipEnterAnimation)
                            : 1.0f - TransitionFx.easeInOutCubic(exitClock / relayAt);
                    if (opacity > 0.001f) {
                        int offset = light ? Math.round((exitStarted ? -9 : 12) * (1 - opacity)) : 0;
                        g.pose().pushPose();
                        try {
                            g.pose().translate(0, offset, 0);
                            renderHero(g, clock, -1, now, opacity);
                        } finally {
                            g.pose().popPose();
                        }
                        // Composite all ink, text, and graphics against the same matte without another FBO.
                        g.flush();
                        renderBackdrop(g, 1 - opacity);
                    }
                }
                return;
            }
            renderBackdrop(g, cover);

            // 撕票裂口光学接力层：位于背景暗幕之上、散开票堆与撕裂登车凭证之下，透出第 0 帧展开的黄铜羽翼报幕横幅
            if (relaySnap.renderThroughTearNow()) {
                g.pose().pushPose();
                try {
                    g.pose().translate(0.0f, 0.0f, 0.5f);
                    RoundWelcomeHudRenderer.renderThroughTearOverlay(g);
                } finally {
                    g.pose().popPose();
                }
            }

            g.pose().translate(shake * Mth.sin(landAge * 0.11f), shake * Mth.cos(landAge * 0.13f) * 0.6f, 0);
            for (int i = 0; i < pile.size(); i++) {
                g.pose().pushPose();
                try {
                    g.pose().translate(0.0f, 0.0f, 2.0f + i * 2.0f);
                    renderPileTicket(g, pile.get(i), pileMeshes.get(i), clock, exitClock, cover);
                } finally {
                    g.pose().popPose();
                }
            }

            // 车票铺满后压暗四周，把视线收向登车凭证；撕票触发后迅速消退以突出中央报幕
            float focus = TransitionFx.easeOutCubic((clock - HERO_DELAY - HERO_FLIGHT * 0.6f) / 600.0f);
            if (exitClock >= 0.0f) {
                focus *= 1.0f - TransitionFx.clamp01((exitClock - TEAR_AT_MILLIS * 0.45f) / 280.0f);
            }
            if (focus > 0.01f) {
                GuiGeo dim = GuiGeo.begin(g);
                dim.rect(-2, -2, width + 2, height + 2, RailArt.a(VOID, 0.58f * focus));
                int shade = RailArt.a(VOID, 0.52f * focus);
                dim.rectV(-2, -2, width + 2, height * 0.35f, shade, 0x0004060D);
                dim.rectV(-2, height * 0.65f, width + 2, height + 2, 0x0004060D, shade);
                dim.end();
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow(hero.tx, hero.ty, hero.w * 0.58f, hero.h * 0.85f, GOLD_DARK, Math.round(52 * focus));
                glow.end();
            }

            g.pose().pushPose();
            try {
                g.pose().translate(0.0f, 0.0f, pile.size() * 2.0f + 8.0f);
                renderHero(g, clock, exitClock, now, cover);
            } finally {
                g.pose().popPose();
            }
        } finally {
            g.pose().popPose();
        }
    }

    /** 每三张飘落的车票响一声纸声；登车凭证落定、盖章与撕票各一声。 */
    private void playSounds(float clock, long now, float exitClock) {
        if (pileSounded.length != pile.size()) {
            pileSounded = new boolean[pile.size()];
            soundsPrimed = false;
        }
        boolean stampDue = launchConfirmed && now >= stampAtMillis();
        if (!soundsPrimed) {
            soundsPrimed = true;
            for (int i = 0; i < pile.size(); i++) {
                pileSounded[i] = clock > pile.get(i).delay + pile.get(i).duration + 150.0f;
            }
            heroSounded = clock > HERO_DELAY + HERO_FLIGHT + 150.0f;
            stampSounded = stampDue && now > stampAtMillis() + 150L;
        }
        for (int i = 0; i < pile.size(); i++) {
            FlyTicket t = pile.get(i);
            if (!pileSounded[i] && clock >= t.delay + t.duration * 0.9f) {
                pileSounded[i] = true;
                if (i % 3 == 0) {
                    TicketSounds.flutter(0.85f + TicketArt.hash(t.seed) * 0.5f);
                }
            }
        }
        if (!heroSounded && clock >= HERO_DELAY + HERO_FLIGHT) {
            heroSounded = true;
            TicketSounds.land(1.05f);
        }
        if (!stampSounded && stampDue) {
            stampSounded = true;
            TicketSounds.stamp();
        }
        if (!reducedMotion && !tearSounded && exitClock >= TEAR_AT_MILLIS) {
            tearSounded = true;
            TicketSounds.tear(0.6f);
        }
    }

    private void renderBackdrop(GuiGraphics g, float cover) {
        if (cover <= 0.005f) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        if (reducedMotion) {
            geo.rectV(0, 0, width, height, RailArt.a(0xFF14223D, cover), RailArt.a(VOID, cover));
            geo.end();
            return;
        }
        geo.rect(0, 0, width, height, RailArt.a(VOID, cover));
        geo.end();
        GuiGeo warm = GuiGeo.glow(g);
        warm.softGlow(width / 2.0f, height / 2.0f, width * 0.7f, height * 0.6f, 0xFF2A3A6E, Math.round(70 * cover));
        warm.end();
    }

    private void renderPileTicket(GuiGraphics g, FlyTicket t, GuiGeo.CachedMesh mesh, float clock, float exitClock,
                                  float cover) {
        float p = TransitionFx.clamp01((clock - t.delay) / t.duration);
        if (p <= 0.0f) {
            return;
        }
        float e = TransitionFx.easeOutCubic(p);
        float air = 1.0f - e;
        float x = bezier(t.sx, t.ctrlX, t.tx, e);
        float y = bezier(t.sy, t.ctrlY, t.ty, e);
        float rot = Mth.lerp(e, t.startRot, t.rot) + Mth.sin(p * 9.0f * t.flutter + t.phase) * 14.0f * air * air;
        float lift = air;
        float departure = exitClock >= 0.0f ? TransitionFx.clamp01((exitClock - t.exitDelay) / 470.0f) : 0.0f;
        if (exitClock >= 0.0f) {
            if (departure >= 1.0f) {
                return;
            }
            float qe = 0.38f * TransitionFx.easeOutCubic(departure) + 0.62f * departure * departure;
            float reach = Mth.sqrt(width * width + height * height) * 0.98f + t.w;
            x += t.exDirX * reach * qe;
            y += t.exDirY * reach * qe - 28.0f * Mth.sin(departure * Mth.PI);
            rot += t.exSpin * qe;
            lift = Math.max(lift, departure * departure);
        }
        float scale = 1.0f + 0.12f * lift;
        TicketArt.Shape shape = TicketArt.Shape.of(t.w, t.h, 0.76f);
        var tilt = TicketUiGeometry.Tilt.flight(p, departure, t.phase, t.flutter);
        float shadowFade = exitClock >= 0.0f
                ? cover * (1.0f - departure) * (1.0f - departure)
                : (0.25f + 0.75f * cover);
        drawShadow(g, shape, TicketArt.Part.WHOLE, x, y, rot, scale, tilt, lift, shadowFade);
        g.pose().pushPose();
        try {
            poseTicket(g, shape, TicketArt.Part.WHOLE, x, y, rot, scale, tilt);
            if (!mesh.ready()) {
                GuiGeo paper = GuiGeo.record();
                TicketArt.paper(paper, shape, t.palette, TicketArt.Part.WHOLE, 1);
                TicketArt.details(paper, shape, t.palette, TicketArt.Part.WHOLE, 0.8f, t.seed, false);
                TicketRelief.surface(paper, shape, TicketArt.Part.WHOLE, t.palette == TicketArt.IVORY);
                mesh.upload(paper);
            }
            mesh.draw(g, 1, false);
            renderPileFace(g, shape, t);
        } finally {
            g.pose().popPose();
        }
    }

    private static void poseTicket(GuiGraphics graphics, TicketArt.Shape shape, TicketArt.Part part,
                                   float centerX, float centerY, float roll, float scale, TicketUiGeometry.Tilt tilt) {
        float pivot = part == TicketArt.Part.STUB ? (shape.stubX() + shape.w()) / 2 : shape.w() / 2;
        graphics.pose().translate(centerX, centerY, 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees(roll));
        graphics.pose().scale(scale, scale, 1);
        TicketRelief.tilt(graphics, tilt);
        graphics.pose().translate(-pivot, -shape.h() / 2, 0);
    }

    private void drawShadow(GuiGraphics g, TicketArt.Shape shape, TicketArt.Part part, float x, float y, float rot,
                            float scale, TicketUiGeometry.Tilt tilt, float lift, float shadowFade) {
        if (shadowFade <= 0.01f) {
            return;
        }
        g.pose().pushPose();
        try {
            poseTicket(g, shape, part, x + 2 + 16 * lift, y + 4 + 22 * lift, rot, scale, tilt);
            TicketArt.shadow(g, shape, part, 3 + 9 * lift, (0.8f - 0.36f * lift) * shadowFade);
        } finally {
            g.pose().popPose();
        }
    }

    /** 票堆车票的票面：线路名、终点站（落选地图）、座位与编号、竖排「ADMIT ONE」与条码。 */
    private void renderPileFace(GuiGraphics g, TicketArt.Shape s, FlyTicket t) {
        TicketArt.Palette p = t.palette;
        float b = s.band();
        float in = s.inset();
        float emblemSlot = b * 0.26f;
        RailArt.drawEmbossedWheel(g, in + 4.5f + emblemSlot * 3.1f, s.headerCenterY(), emblemSlot * 0.88f, 0.0f, 1.0f);
        float bandScale = TicketArt.crisp(Math.max(0.5f, b / 24.0f));
        float textX = in + 8.0f + emblemSlot * 6.2f;
        float textY = s.headerCenterY() - 4.0f * bandScale;
        TicketArt.drawScaled(g, font, Component.translatable("vote.habitrain_core.transition.line"),
                textX, textY, bandScale, p.bandInk());
        TicketArt.drawRight(g, font, Component.literal(String.format(Locale.ROOT, "No.%05d", t.seed)),
                s.bodyRight() - 3.0f, textY, bandScale, fadeTo(p.bandInk(), 0.75f));

        float bodyTop = b + 4.0f;
        float bodyH = s.h() - b - in;
        float label = TicketArt.crisp(Math.max(0.5f, s.h() / 200.0f));
        TicketArt.drawScaled(g, font, Component.translatable("vote.habitrain_core.transition.destination_label"),
                in + 8.0f, bodyTop + bodyH * 0.08f, label, p.inkSoft());
        float nameScale = TicketArt.crisp(Mth.clamp(s.h() / 70.0f, 1.0f, 3.0f));
        Component name = TicketArt.fit(font, Component.literal(t.name).withStyle(ChatFormatting.BOLD),
                (s.bodyRight() - in - 16.0f) / nameScale);
        TicketArt.drawScaled(g, font, name, in + 8.0f, bodyTop + bodyH * 0.08f + 10.0f * label + 2.0f, nameScale, p.ink());
        Component seat = Component.translatable("vote.habitrain_core.transition.seat",
                1 + t.seed % 9, 1 + (t.seed / 9) % 24, (char) ('A' + (t.seed / 7) % 4));
        TicketArt.drawScaled(g, font, seat, in + 8.0f, s.h() - in - 6.0f - 8.0f * label, label, p.inkSoft());

        // 票根
        float stubL = s.stubLeft();
        float stubR = s.w() - in - 2.0f;
        float stubCx = (stubL + stubR) / 2.0f;
        TicketArt.drawCentered(g, font, Component.literal(String.format(Locale.ROOT, "%06d", t.seed * 37 % 1_000_000)),
                stubCx, b + 4.0f, label, p.serial());
        float admit = TicketArt.crispAscii(Math.max(0.5f, s.h() / 200.0f));
        g.pose().pushPose();
        try {
        g.pose().translate(stubCx - 4.0f * admit, b + 6.0f + 10.0f * label, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(90.0f));
        TicketArt.drawTrackedLeft(g, font, "ADMIT ONE", 0.0f, -8.0f * admit, admit, fadeTo(p.ink(), 0.62f));
        } finally {
            g.pose().popPose();
        }
        GuiGeo code = GuiGeo.begin(g);
        float codeH = Math.max(5.0f, s.h() * 0.15f);
        // 压低票堆条码不透明度至 0.45 并留出 >= 3px 静区，突出中央象牙主角车票
        float barLeft = stubL + 3.0f;
        float barW = Math.max(4.0f, stubR - stubL - 6.0f);
        TicketArt.barcode(code, barLeft, s.h() - in - 3.5f - codeH, barW, codeH, t.seed,
                fadeTo(p.ink(), 0.45f));
        TicketRelief.light(g, code, s, TicketArt.Part.WHOLE);
        code.end();
    }

    // ==================== 登车凭证 ====================

    /** 正中的登车凭证：飘落 → 落定扫光 → 盖章 → 双向蓄力撕开并伴纸屑飞散。 */
    private void renderHero(GuiGraphics g, float clock, float exitClock, long now, float cover) {
        FlyTicket t = hero;
        TicketArt.Shape s = heroShape;
        float p = TransitionFx.clamp01((clock - t.delay) / t.duration);
        if (p <= 0.0f) {
            return;
        }
        float e = TransitionFx.easeOutCubic(p);
        float air = 1.0f - e;
        float x = bezier(t.sx, t.ctrlX, t.tx, e);
        float y = bezier(t.sy, t.ctrlY, t.ty, e);
        float rot = Mth.lerp(e, t.startRot, t.rot) + Mth.sin(p * 7.0f + t.phase) * 9.0f * air * air;
        var tilt = TicketUiGeometry.Tilt.flight(p, 0, t.phase, t.flutter);
        float scale = 1.0f + 0.16f * air;
        if (p >= 1.0f) {
            x = TicketArt.snap(x - s.w() / 2.0f) + s.w() / 2.0f;
            y = TicketArt.snap(y - s.h() / 2.0f) + s.h() / 2.0f;
        }
        // 盖章瞬间短促 2px 卡片下沉微震，强化实体打击感
        if (!reducedMotion && launchConfirmed) {
            long stampAge = now - stampAtMillis();
            if (stampAge >= 0L && stampAge < 190L) {
                float sinkEnv = 1.0f - stampAge / 190.0f;
                y += 2.0f * Mth.sin(Mth.clamp(stampAge / 135.0f, 0.0f, 1.0f) * Mth.PI) * sinkEnv;
                x += 0.65f * Mth.sin(stampAge * 0.17f) * sinkEnv;
            }
        }

        // 撕票退场：[0, 320ms) 双向力学张力蓄力拉伸，>= 320ms 互补锯齿咬合撕裂 + 纸屑飞散 + 加速清场
        float bodyDx = 0.0f;
        float bodyDy = 0.0f;
        float bodyRot = 0.0f;
        float bodyLift = 0.0f;
        float stubDx = 0.0f;
        float stubDy = 0.0f;
        float stubRot = 0.0f;
        float fall = 0.0f;
        float fly = 0.0f;
        float tension = 0.0f;
        boolean torn = false;
        if (exitClock >= 0.0f) {
            if (exitClock < TEAR_AT_MILLIS) {
                tension = TransitionFx.easeInOutCubic(exitClock / TEAR_AT_MILLIS);
                float quiver = 0.24f * tension * tension * Mth.sin(exitClock * 0.115f);
                bodyRot = -2.2f * tension + quiver;
                bodyDx = -2.2f * tension;
                bodyDy = -1.2f * tension;
                stubRot = 6.2f * tension - quiver * 1.35f;
                stubDx = 3.2f * tension;
                stubDy = 4.0f * tension;
            } else {
                torn = true;
                float tearAge = exitClock - TEAR_AT_MILLIS;
                fall = TransitionFx.clamp01(tearAge / 620.0f);
                float se = 0.40f * TransitionFx.easeOutCubic(fall) + 0.60f * fall * fall;
                stubDx = 3.2f + (width * 0.24f + 38.0f) * se;
                stubDy = 4.0f + (height * 0.64f + s.h() * 0.42f) * se * se;
                stubRot = 6.2f + 34.0f * se;
                fly = TransitionFx.clamp01(tearAge / 640.0f);
                float fe = 0.42f * TransitionFx.easeOutCubic(fly) + 0.58f * fly * fly;
                bodyDx = -2.2f - (width * 0.48f + s.w() * 0.26f) * fe;
                bodyDy = -1.2f - (height * 0.46f + s.h() * 0.24f) * fe;
                bodyRot = -2.2f - 17.5f * fe;
                bodyLift = fe;
            }
        }

        if (!torn) {
            float shadowFade = exitClock >= 0.0f ? cover : (0.25f + 0.75f * cover);
            drawShadow(g, s, TicketArt.Part.WHOLE, x, y, rot + bodyRot * 0.5f, scale, tilt, 1 - p, shadowFade);
            g.pose().pushPose();
            try {
                poseTicket(g, s, TicketArt.Part.WHOLE, x, y, rot, scale, tilt);
                if (tension > 0.001f) {
                    g.pose().pushPose();
                    try {
                        g.pose().translate(s.stubX() + bodyDx, s.h() * 0.5f + bodyDy, 0.0f);
                        g.pose().mulPose(Axis.ZP.rotationDegrees(bodyRot));
                        g.pose().translate(-s.stubX(), -s.h() * 0.5f, 0.0f);
                        renderHeroPart(g, s, TicketArt.Part.BODY, now, clock, exitClock);
                    } finally {
                        g.pose().popPose();
                    }
                    g.pose().pushPose();
                    try {
                        g.pose().translate(s.stubX() + stubDx, s.h() * 0.65f + stubDy, 0.0f);
                        g.pose().mulPose(Axis.ZP.rotationDegrees(stubRot));
                        g.pose().translate(-s.stubX(), -s.h() * 0.65f, 0.0f);
                        renderHeroPart(g, s, TicketArt.Part.STUB, now, clock, exitClock);
                    } finally {
                        g.pose().popPose();
                    }
                    // 蓄力绷紧的撕票线纤维折痕暗影与暖象牙应力高光
                    float r = s.notch();
                    float mx = s.stubX() + (bodyDx + stubDx) * 0.5f;
                    GuiGeo crease = GuiGeo.begin(g);
                    crease.rect(mx - 1.3f, r + 1.5f, mx + 1.3f, s.h() - r - 1.5f,
                            RailArt.a(0xFF3A2B16, 0.28f * tension));
                    crease.end();
                    GuiGeo seamGlow = GuiGeo.glow(g);
                    int hot = RailArt.a(0xFFFFF4D0, 0.78f * tension);
                    for (float sy = r + 2.0f; sy < s.h() - r - 2.0f; sy += 3.8f) {
                        seamGlow.rect(mx - 0.9f, sy, mx + 0.9f, Math.min(s.h() - r - 2.0f, sy + 2.4f), hot);
                    }
                    seamGlow.end();
                } else {
                    renderHeroPart(g, s, TicketArt.Part.WHOLE, now, clock, exitClock);
                }
            } finally {
                g.pose().popPose();
            }
            return;
        }

        // 票根（先画，被票身压在下面），退场投影乘 cover * (1 - fall)^2 迅速消散，不拖蓝天灰块
        float stubCx = x - s.w() / 2.0f + (s.stubX() + s.w()) / 2.0f + stubDx;
        float stubCy = y + stubDy;
        var stubTilt = new TicketUiGeometry.Tilt(-0.75f * Mth.sin(fall * Mth.PI), fall * 1.45f);
        drawShadow(g, s, TicketArt.Part.STUB, stubCx, stubCy, stubRot, 1, stubTilt, fall,
                cover * (1.0f - fall) * (1.0f - fall));
        g.pose().pushPose();
        try {
            poseTicket(g, s, TicketArt.Part.STUB, stubCx, stubCy, stubRot, 1, stubTilt);
            renderHeroPart(g, s, TicketArt.Part.STUB, now, clock, exitClock);
        } finally {
            g.pose().popPose();
        }

        float bodyScale = 1.0f + 0.08f * bodyLift;
        var bodyTilt = new TicketUiGeometry.Tilt(0.38f * fly, -1.1f * fly * fly);
        drawShadow(g, s, TicketArt.Part.BODY, x + bodyDx, y + bodyDy, bodyRot, bodyScale, bodyTilt, fly,
                cover * (1.0f - fly) * (1.0f - fly));
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, 2);
            poseTicket(g, s, TicketArt.Part.BODY, x + bodyDx, y + bodyDy, bodyRot, bodyScale, bodyTilt);
            renderHeroPart(g, s, TicketArt.Part.BODY, now, clock, exitClock);
        } finally {
            g.pose().popPose();
        }

        // 沿撕裂线短促飞散的 14 粒轻量象牙纸屑
        renderTearConfetti(g, s, x, y, exitClock - TEAR_AT_MILLIS);
    }

    private void renderTearConfetti(GuiGraphics g, TicketArt.Shape s, float centerX, float centerY, float tearAge) {
        if (reducedMotion || tearAge < 0.0f || tearAge >= 540.0f) {
            return;
        }
        float t = tearAge / 540.0f;
        float seamX = centerX - s.w() * 0.5f + s.stubX();
        float topY = centerY - s.h() * 0.5f + s.notch() + 3.0f;
        float spanH = Math.max(8.0f, s.h() - s.notch() * 2.0f - 6.0f);

        float light = RoundWelcomeHudRenderer.seamLight(tearAge);
        if (light > .01f) {
            GuiGeo seam = GuiGeo.glow(g);
            int gold = RailArt.a(0xFFFFE8AF, light * .86f);
            int clear = RailArt.a(0xFFFFE8AF, 0);
            seam.softGlow(seamX, centerY, 11, spanH * .62f, 0xFFFFCE78, Math.round(104 * light));
            seam.line(seamX, topY, seamX, centerY, 1.15f, clear, gold);
            seam.line(seamX, centerY, seamX, topY + spanH, 1.15f, gold, clear);
            seam.diamond(seamX, centerY, 2.3f, 6, gold);
            seam.diamond(seamX, centerY, 7, 1, gold);
            seam.end();
        }

        GuiGeo flecks = GuiGeo.begin(g);
        int count = 14;
        for (int i = 0; i < count; i++) {
            int seed = serial * 17 + i * 37;
            float life = 0.62f + TicketArt.hash(seed + 1) * 0.38f;
            float lt = t / life;
            if (lt >= 1.0f) {
                continue;
            }
            float ease = TransitionFx.easeOutCubic(lt);
            float originY = topY + spanH * ((i + 0.25f + TicketArt.hash(seed + 2) * 0.5f) / count);
            float vx = (TicketArt.hash(seed + 3) - 0.38f) * 44.0f;
            float vy = -18.0f + (TicketArt.hash(seed + 4) - 0.5f) * 32.0f;
            float fx = seamX + vx * ease;
            float fy = originY + vy * ease + 38.0f * lt * lt;
            float spin = TicketArt.hash(seed + 5) * Mth.TWO_PI + tearAge * 0.018f * ((i & 1) == 0 ? 1.0f : -1.0f);
            float w = (1.1f + TicketArt.hash(seed + 6) * 1.4f) * (0.4f + 0.6f * Math.abs(Mth.cos(spin * 1.4f)));
            float h = 0.55f + TicketArt.hash(seed + 7) * 0.65f;
            float alpha = (1.0f - lt) * (1.0f - lt) * 0.92f;
            int col = RailArt.a((i & 1) == 0 ? 0xFFF9F0D8 : 0xFFE6D2A6, alpha);
            float dx = Mth.cos(spin) * w;
            float dy = Mth.sin(spin) * w;
            float nx = -Mth.sin(spin) * h;
            float ny = Mth.cos(spin) * h;
            flecks.quad(fx - dx - nx, fy - dy - ny, col,
                    fx - dx + nx, fy - dy + ny, col,
                    fx + dx + nx, fy + dy + ny, col,
                    fx + dx - nx, fy + dy - ny, col);
        }
        flecks.end();
    }

    /** 登车凭证的一部分（票纸 + 票面内容），在票面局部坐标系中绘制。 */
    private void renderHeroPart(GuiGraphics g, TicketArt.Shape s, TicketArt.Part part, long now, float clock,
                                float exitClock) {
        TicketArt.Palette p = TicketArt.IVORY;
        if (reducedMotion) {
            if (!lightPaper.ready()) {
                GuiGeo mesh = GuiGeo.record();
                TicketArt.paper(mesh, s, p, part, 1);
                TicketArt.details(mesh, s, p, part, 0.85f, 4242, false);
                TicketRelief.surface(mesh, s, part, true);
                TicketRelief.brassCorners(mesh, s, part, 0, 1);
                lightPaper.upload(mesh);
            }
            lightPaper.draw(g, 1, false);
        } else {
            GuiGeo paper = GuiGeo.begin(g);
            TicketArt.paper(paper, s, p, part, 1);
            TicketArt.details(paper, s, p, part, 0.85f, 4242, true);
            TicketRelief.surface(paper, s, part, true);
            TicketRelief.light(g, paper, s, part);
            float tilt = g.pose().last().pose().m20();
            TicketRelief.brassCorners(paper, s, part, tilt, 1);
            paper.end();
        }
        if (part != TicketArt.Part.STUB) {
            // 落定后一道金色光泽扫过票面
            float sheen = (clock - HERO_DELAY - HERO_FLIGHT - 60.0f) / 760.0f;
            if (!reducedMotion && part == TicketArt.Part.WHOLE) TicketArt.sheen(g, s, sheen, 0.68f);
            renderHeroBody(g, s, p, now, exitClock);
        }
        if (part != TicketArt.Part.BODY) {
            renderHeroStub(g, s, p, now);
        }
    }

    private void renderHeroBody(GuiGraphics g, TicketArt.Shape s, TicketArt.Palette p, long now, float exitClock) {
        float b = s.band();
        float in = s.inset();
        float left = in + 9.0f;
        float right = s.bodyRight() - 7.0f;
        float span = right - left;
        float top = b;
        float area = s.h() - in - b;
        float unit = Mth.clamp(s.h() / 160.0f, 1.0f, 1.6f);
        float small = TicketArt.crisp(0.5f * unit);

        // 票头：路徽 + 线路名 ／ 登车凭证
        float emblemSlot = b * 0.27f;
        float emblemX = in + 5.5f + emblemSlot * 3.1f;
        RailArt.drawEmbossedWheel(g, emblemX, s.headerCenterY(), emblemSlot * 0.88f, 0.0f, 1.0f);
        float bandText = TicketArt.crisp(0.75f * unit);
        float bandY = TicketArt.snap(s.headerCenterY() - 4.0f * bandText);
        Component line = Component.translatable("vote.habitrain_core.transition.line").withStyle(ChatFormatting.BOLD);
        float lineX = in + 8.0f + emblemSlot * 6.4f;
        Component pass = Component.translatable("vote.habitrain_core.transition.boarding_pass");
        String lineSub = OptionVoteTexts.subtitle("vote.habitrain_core.transition.line");
        String passSub = OptionVoteTexts.subtitle("vote.habitrain_core.transition.boarding_pass");
        // 票头两组双语字样放不下时，先省略左侧英文，再省略右侧英文
        float lineW = font.width(line) * bandText;
        float passW = font.width(pass) * bandText;
        float subDesired = 0.5f * unit;
        if (lineX + lineW + 5.0f + TicketArt.subWidth(font, lineSub, subDesired) + 10.0f
                > right - passW - 5.0f - TicketArt.subWidth(font, passSub, subDesired)) {
            lineSub = "";
        }
        if (lineX + lineW + 10.0f > right - passW - 5.0f - TicketArt.subWidth(font, passSub, subDesired)) {
            passSub = "";
        }
        TicketArt.drawScaled(g, font, line, lineX, bandY, bandText, p.bandInk());
        TicketArt.drawSub(g, font, lineSub, lineX + lineW + 5.0f, bandY, bandText, subDesired, fadeTo(p.bandInk(), 0.7f));
        float passSubW = passSub.isEmpty() ? 0.0f : TicketArt.subWidth(font, passSub, subDesired) + 5.0f;
        TicketArt.drawSub(g, font, passSub, right - passSubW + 5.0f, bandY, bandText, subDesired, fadeTo(p.bandInk(), 0.7f));
        TicketArt.drawRight(g, font, pass, right - passSubW, bandY, bandText, p.bandInk());

        // 终点站与右上印章定位（确保旋转后印章下缘与下方 KILLERS 标签保持 >= 7.5px 净空）
        Component stampTitle = Component.translatable("vote.habitrain_core.transition.go_title");
        String stampSub = OptionVoteTexts.subtitle("vote.habitrain_core.transition.go_title");
        float stampText = TicketArt.crisp(1.25f * unit);
        float stampAngle = -9.0f;
        float[] stampBox = TicketArt.stampBox(font, stampTitle, stampSub, stampText);
        var stamp = TicketUiGeometry.launchStamp(left, right, top, area, stampBox[0], stampBox[1], stampAngle);
        float rad = Math.abs(stampAngle) * Mth.DEG_TO_RAD;
        float stampRotHalfH = 0.5f * (stampBox[1] * Mth.cos(rad) + stampBox[0] * Mth.sin(rad)) * stamp.scale() + 1.0f;
        float stampBottom = stamp.centerY() + stampRotHalfH;

        float labelY = TicketArt.snap(top + area * 0.075f);
        drawLabel(g, "vote.habitrain_core.transition.destination_label", left, labelY, 0.5f * unit, p, stamp.nameWidth());
        float nameScale = TicketArt.crisp(2.0f * unit);
        Component winner = winnerLabel().copy().withStyle(ChatFormatting.BOLD);
        while (nameScale > TicketArt.crisp(1.0f) && font.width(winner) * nameScale > stamp.nameWidth()) {
            nameScale = TicketArt.smallerCrisp(nameScale);
        }
        Component fittedName = TicketArt.fit(font, winner, stamp.nameWidth() / nameScale);
        float nameY = TicketArt.snap(labelY + 8.0f * small + 2.5f);
        TicketArt.drawScaled(g, font, fittedName, left, nameY, nameScale, p.ink());
        float ruleY = TicketArt.snap(Math.max(nameY + 8.0f * nameScale + 2.5f, top + area * 0.34f));
        GuiGeo rule = GuiGeo.begin(g);
        rule.rectH(left, ruleY, left + stamp.nameWidth(), ruleY + 0.8f, RailArt.a(p.trim(), 1.0f), RailArt.a(p.trim(), 0));
        rule.end();

        // 信息栏：模式 / 人数 / 杀手（三列竖分隔线左右严格各留 >= 5.5px 净空，且整体与印章底缘留足 >= 7.5px）
        float fieldY = TicketArt.snap(Math.max(ruleY + area * 0.048f, stampBottom + 7.5f));
        String[] keys = {
                "vote.habitrain_core.transition.mode",
                "vote.habitrain_core.transition.players",
                "vote.habitrain_core.transition.killers"};
        Component[] values = {
                modeLabel(),
                Component.literal(playerCount > 0 ? String.valueOf(playerCount) : "—"),
                Component.literal(playerCount > 0 ? String.valueOf(killerCount) : "—")};
        float divPad = 5.5f;
        float div1 = left + span * 0.50f;
        float div2 = left + span * 0.75f;
        float[] colStarts = {left, div1 + divPad, div2 + divPad};
        float[] colEnds = {div1 - divPad, div2 - divPad, right};
        float valueScale = TicketArt.crisp(1.0f * unit);
        GuiGeo sep = GuiGeo.begin(g);
        float sepH = 8.0f * small + 2.5f + 8.0f * valueScale;
        sep.rect(div1 - 0.35f, fieldY, div1 + 0.35f, fieldY + sepH, RailArt.a(p.trim(), 0.8f));
        sep.rect(div2 - 0.35f, fieldY, div2 + 0.35f, fieldY + sepH, RailArt.a(p.trim(), 0.8f));
        sep.end();
        for (int i = 0; i < 3; i++) {
            float colW = Math.max(12.0f, colEnds[i] - colStarts[i]);
            drawLabel(g, keys[i], colStarts[i], fieldY, 0.5f * unit, p, colW);
            Component value = TicketArt.fit(font, values[i].copy().withStyle(ChatFormatting.BOLD), colW / valueScale);
            TicketArt.drawScaled(g, font, value, colStarts[i], TicketArt.snap(fieldY + 8.0f * small + 2.5f), valueScale, p.ink());
        }

        // 盖章前 180ms 内指南针平滑加速旋转、缩小并淡出（无硬切跳变）
        long stampAt = stampAtMillis();
        boolean stamped = launchConfirmed && now >= stampAt;
        float shown = stamped ? 1.0f : Math.max(0.0f, displayedProgress) / 100.0f;
        if (!reducedMotion && !stamped) {
            float compassFade = launchConfirmed
                    ? TransitionFx.easeInOutCubic((stampAt - now) / (float) COMPASS_FADE_MILLIS)
                    : 1.0f;
            if (compassFade > 0.01f) {
                float baseR = Math.min(area * 0.138f, (span - stamp.nameWidth() - 6.0f) * 0.38f);
                float radius = baseR * (0.35f + 0.65f * compassFade);
                float spinProgress = shown + (1.0f - compassFade) * 0.42f;
                if (radius >= 2.0f) {
                    GuiGeo compass = GuiGeo.begin(g);
                    TicketRelief.compass(compass, stamp.centerX(), stamp.centerY(), radius, spinProgress, compassFade);
                    compass.end();
                }
            }
        }

        // 线路进度：右端内收 9px 防止穿透，车头灯光束严格裁剪在 bodyRight - 2px 内；statusY 保证不压火车烟囱
        float time = reducedMotion ? 0.0f : (now - startedAtMillis) / 1000.0f;
        float trainScale = 0.62f * unit;
        float fineY = TicketArt.snap(s.h() - in - 3.5f - 8.0f * small);
        float railY = TicketArt.snap(Math.min(top + area * 0.81f, fineY - 6.0f * unit));
        float pctScale = TicketArt.crisp(0.75f * unit);
        float statusTextH = Math.max(8.0f * small, 8.0f * pctScale);
        float chimneyTop = railY - 11.0f * trainScale;
        float statusY = TicketArt.snap(Math.min(railY - 9.5f * unit - statusTextH, chimneyTop - 3.5f - statusTextH));

        // 诚实清晰的巡航等待状态：已盖章但服务端仍在分配身份（!gameActive）时平滑切换为身份分配提示 + 脉动黄铜灯
        float exitTextFade = exitClock >= 0.0f ? 1.0f - TransitionFx.clamp01(exitClock / 140.0f) : 1.0f;
        boolean assigningRoles = stamped && !gameActive && (now - stampAt >= 520L);
        if (!stamped) {
            drawLabel(g, "vote.habitrain_core.transition.loading", left, statusY, 0.5f * unit, p, span * 0.74f);
        } else if (assigningRoles) {
            float assignIn = TransitionFx.easeOutCubic((now - stampAt - 520L) / 420.0f) * exitTextFade;
            if (assignIn > 0.02f) {
                float pulse = reducedMotion ? 0.85f : 0.55f + 0.45f * Mth.sin(time * 4.4f);
                float lampX = left + 2.6f * unit;
                float lampY = statusY + 4.0f * small;
                GuiGeo lamp = GuiGeo.begin(g);
                lamp.diamond(lampX, lampY, 2.2f * unit, 2.2f * unit, RailArt.a(p.trim(), assignIn * 0.9f));
                lamp.diamond(lampX, lampY, 1.3f * unit, 1.3f * unit, RailArt.a(0xFFD9822B, assignIn * (0.5f + 0.5f * pulse)));
                lamp.end();
                Component waitLine = assigningStatusLine(now - launchConfirmedAtMillis);
                TicketArt.drawScaled(g, font, TicketArt.fit(font, waitLine, (span * 0.78f - 8.0f * unit) / small),
                        left + 6.8f * unit, statusY, small, fadeTo(p.ink(), assignIn));
            }
        } else {
            drawLabel(g, "vote.habitrain_core.transition.boarding", left, statusY, 0.5f * unit, p, span * 0.76f);
        }
        Component percent = Component.literal(Math.round(shown * 100.0f) + "%").withStyle(ChatFormatting.BOLD);
        float pctY = TicketArt.snap(statusY + 8.0f * small - 8.0f * pctScale);
        TicketArt.drawRight(g, font, percent, right, pctY, pctScale, p.serial());

        float railL = left + 2.0f;
        float railR = right - 9.0f * unit;
        float headX = railL + (railR - railL) * shown;
        GuiGeo route = GuiGeo.begin(g);
        for (float sx = railL; sx < railR; sx += 4.0f) {
            route.rect(sx, railY - 0.8f, sx + 1.2f, railY + 1.8f, TicketArt.fade(p.inkSoft(), 0.45f));
        }
        route.rect(railL, railY, railR, railY + 0.9f, TicketArt.fade(p.inkSoft(), 0.8f));
        if (headX > railL + 0.5f) {
            route.rect(railL, railY - 0.2f, headX, railY + 1.1f, p.trim());
        }
        for (int i = 0; i <= 4; i++) {
            float frac = i / 4.0f;
            float sx = railL + (railR - railL) * frac;
            boolean reached = shown >= frac - 0.001f;
            route.disc(sx, railY + 0.4f, 3.0f, p.paperTop());
            route.ring(sx, railY + 0.4f, 2.0f, 3.0f, reached ? p.trim() : TicketArt.fade(p.inkSoft(), 0.8f));
            if (reached) {
                route.disc(sx, railY + 0.4f, 1.2f, p.serial());
            }
        }
        route.end();
        float maxBeamX = s.bodyRight() - in - 2.0f;
        RailArt.drawTrain(g, Math.max(railL + 52 * trainScale, headX), railY, trainScale, time, 1.0f, time * 9.0f, maxBeamX);

        // 底部票面细则：一旦开始撕票（exitStarted）立即平滑消退，绝不带着过期等待倒计时飞走
        if (exitTextFade > 0.02f) {
            Component fine = Component.translatable(assigningRoles
                    ? "vote.habitrain_core.transition.awaiting_sub"
                    : "vote.habitrain_core.transition.fine_print");
            float fineLeft = left;
            String author = ConfigManager.getInstance().getSyncedMapAuthor(winningMapId);
            if (!author.isBlank()) {
                Component credit = TicketArt.fit(font,
                        Component.translatable("vote.habitrain_core.transition.author", author), span * 0.48f / small);
                TicketArt.drawScaled(g, font, credit, left, fineY, small, fadeTo(p.ink(), exitTextFade));
                fineLeft += font.width(credit) * small + 8.0f * unit;
            }
            TicketArt.drawScaled(g, font, TicketArt.fit(font, fine, (right - fineLeft) / small), fineLeft, fineY, small,
                    fadeTo(p.inkSoft(), 0.88f * exitTextFade));
        }

        // 「对局开始」章：过冲弹簧下落 + 居中于印章的暖金冲击微闪 + 沿印章边缘放射水滴溅墨
        if (launchConfirmed) {
            long stampElapsed = now - stampAt;
            float slam = TransitionFx.clamp01(stampElapsed / (float) STAMP_SLAM_MILLIS);
            if (slam > 0.0f) {
                float impact = reducedMotion ? 1.0f : TicketArt.stampSpringScale(slam, 1.42f);
                if (!reducedMotion && stampElapsed >= 50L && stampElapsed < 310L) {
                    float flash = 1.0f - (stampElapsed - 50L) / 260.0f;
                    GuiGeo impactGlow = GuiGeo.glow(g);
                    impactGlow.softGlow(stamp.centerX(), stamp.centerY(),
                            stampBox[0] * stamp.scale() * 0.62f, stampBox[1] * stamp.scale() * 0.72f,
                            RailArt.BRASS_LIGHT, Math.round(92.0f * flash * flash));
                    impactGlow.end();
                }
                float stampAlpha = Math.min(1.0f, slam * 1.62f);
                // 暖金火漆压痕底衬 + 高对比深朱砂湿印油墨双层套印
                TicketArt.stamp(g, font, stamp.centerX() + 0.75f, stamp.centerY() + 0.85f, stampTitle, stampSub,
                        stampText, stamp.scale() * impact, stampAngle, 0xFFC89844,
                        stampAlpha * 0.38f, p.paperTop(), 77);
                TicketArt.stamp(g, font, stamp.centerX(), stamp.centerY(), stampTitle, stampSub,
                        stampText, stamp.scale() * impact, stampAngle, 0xFFA5241C,
                        stampAlpha, p.paperTop(), 77);
                float splash = (stampElapsed - STAMP_SLAM_MILLIS * 0.58f) / 420.0f;
                if (!reducedMotion) {
                    TicketArt.inkSplash(g, stamp.centerX(), stamp.centerY(),
                            stampBox[0] * stamp.scale(), stampBox[1] * stamp.scale(),
                            stampAngle, p.serial(), splash, 91);
                }
            }
        }
    }

    private void renderHeroStub(GuiGraphics g, TicketArt.Shape s, TicketArt.Palette p, long now) {
        float b = s.band();
        float in = s.inset();
        float frameLeft = s.stubLeft();
        float frameRight = s.w() - in;
        float left = frameLeft + 3.5f;
        float right = frameRight - 3.5f;
        float cx = (frameLeft + frameRight) / 2.0f;
        float unit = Mth.clamp(s.h() / 160.0f, 1.0f, 1.6f);
        float small = TicketArt.crisp(0.5f * unit);
        float bandText = TicketArt.crisp(0.75f * unit);

        // 票根表头：检票口 + GATE 双语副标（高度充足时上下双语排布）
        Component gate = Component.translatable("vote.habitrain_core.transition.gate");
        String gateSub = OptionVoteTexts.subtitle("vote.habitrain_core.transition.gate");
        float subAscii = TicketArt.crispFor(gateSub, 0.42f * unit);
        if (!gateSub.isBlank() && b >= 22.0f && TicketArt.trackedWidth(font, gateSub, subAscii) <= right - left) {
            float topY = TicketArt.snap(s.headerCenterY() - (8.0f * bandText + 7.0f * subAscii) * 0.5f);
            TicketArt.drawCentered(g, font, gate, cx, topY, bandText, p.bandInk());
            TransitionFx.drawTracked(g, font, gateSub, cx, topY + 8.0f * bandText + 1.0f, subAscii, 1.0f,
                    fadeTo(p.bandInk(), 0.72f), 1.0f, 0.0f);
        } else {
            TicketArt.drawCentered(g, font, gate,
                    cx, TicketArt.snap(s.headerCenterY() - 4.0f * bandText), bandText, p.bandInk());
        }

        float area = s.h() - in - b;
        float y = TicketArt.snap(b + area * 0.065f);
        TicketArt.drawCentered(g, font, Component.literal("No."), cx, y, small, p.inkSoft());
        Component serialText = Component.literal(String.format(Locale.ROOT, "%06d", serial)).withStyle(ChatFormatting.BOLD);
        float serialScale = Math.min(TicketArt.crispAscii(0.75f * unit), Math.max(0.5f, (right - left) / font.width(serialText)));
        TicketArt.drawCentered(g, font, serialText,
                cx, TicketArt.snap(y + 8.0f * small + 2.0f), serialScale, p.serial());

        // 席别 + CLASS 双语对齐
        float classY = TicketArt.snap(b + area * 0.34f);
        drawLabelCenteredWithSub(g, "vote.habitrain_core.transition.class", cx, classY, 0.5f * unit, p, right - left);
        TicketArt.drawCentered(g, font, Component.translatable("vote.habitrain_core.transition.class_first").withStyle(ChatFormatting.BOLD),
                cx, TicketArt.snap(classY + 8.0f * small + 2.5f), TicketArt.crisp(1.0f * unit), p.ink());

        GuiGeo code = GuiGeo.begin(g);
        // 条码四周保证 >= 3.5px 静区
        float codeH = Math.max(7.0f, area * 0.17f);
        float codeTop = s.h() - in - 4.0f - codeH;
        TicketArt.barcode(code, left, codeTop, Math.max(6.0f, right - left), codeH, serial, p.ink());

        // 检票打孔：盖章前预印淡金细虚线圈提示位；盖章后呈现带微回弹与纸厚断面的真实打孔
        float punchY = Mth.lerp(0.54f, classY + 8.0f * small + 8.0f * TicketArt.crisp(1.0f * unit), codeTop);
        float punchR = 3.2f * unit;
        long stampAt = stampAtMillis();
        if (!launchConfirmed || now < stampAt + 40L) {
            TicketArt.punchGuide(code, cx, punchY, punchR, TicketArt.fade(p.trim(), 0.45f));
        } else {
            float holeIn = reducedMotion ? 1.0f : TicketArt.punchRebound((now - stampAt - 40L) / 160.0f);
            TicketArt.punchHole(code, cx, punchY, punchR * holeIn,
                    RailArt.a(RailArt.NIGHT_1, 0.96f), TicketArt.fade(p.edge(), 0.95f),
                    RailArt.a(0xFFEAD9B5, 0.92f));
        }
        code.end();
    }

    /** 中文小标签 + 宽字距英文副标签；放不下时只留中文。desired 为期望缩放。 */
    private void drawLabel(GuiGraphics g, String key, float x, float y, float desired, TicketArt.Palette p, float maxWidth) {
        Component label = Component.translatable(key);
        float scale = TicketArt.crisp(desired);
        TicketArt.drawScaled(g, font, label, x, y, scale, p.inkSoft());
        String sub = OptionVoteTexts.subtitle(key);
        float labelW = font.width(label) * scale;
        if (!sub.isBlank() && labelW + 4.0f + TicketArt.subWidth(font, sub, desired) <= maxWidth) {
            TicketArt.drawSub(g, font, sub, x + labelW + 4.0f, y, scale, desired, fadeTo(p.inkSoft(), 0.7f));
        }
    }

    private void drawLabelCenteredWithSub(GuiGraphics g, String key, float cx, float y, float desired,
                                          TicketArt.Palette p, float maxWidth) {
        Component label = Component.translatable(key);
        float scale = TicketArt.crisp(desired);
        String sub = OptionVoteTexts.subtitle(key);
        float labelW = font.width(label) * scale;
        float subW = sub.isBlank() ? 0.0f : TicketArt.subWidth(font, sub, desired * 0.85f);
        if (subW > 0.0f && labelW + 3.5f + subW <= maxWidth) {
            float startX = cx - (labelW + 3.5f + subW) * 0.5f;
            TicketArt.drawScaled(g, font, label, startX, y, scale, p.inkSoft());
            TicketArt.drawSub(g, font, sub, startX + labelW + 3.5f, y, scale, desired * 0.85f, fadeTo(p.inkSoft(), 0.72f));
        } else {
            TicketArt.drawCentered(g, font, label, cx, y, scale, p.inkSoft());
        }
    }

    /** 「正在分配乘员身份 · 已等待 Ns」诚实巡航状态行。 */
    private Component assigningStatusLine(long elapsed) {
        long waitedSecs = Math.max(0L, elapsed / 1000L);
        if (waitedSecs <= 0L) {
            return Component.translatable("vote.habitrain_core.transition.assigning_roles");
        }
        return Component.translatable("vote.habitrain_core.transition.assigning_roles_elapsed", waitedSecs);
    }

    /** 每帧把显示进度指数逼近服务端进度。 */
    private void advanceDisplayedProgress() {
        long now = Util.getMillis();
        float seconds = lastFrameMillis <= 0L ? 0.0f
                : Mth.clamp((now - lastFrameMillis) / 1000.0f, 0.0f, 0.1f);
        lastFrameMillis = now;
        if (displayedProgress < 0.0f || progress < displayedProgress) {
            displayedProgress = progress;
            return;
        }
        displayedProgress += (progress - displayedProgress)
                * (1.0f - (float) Math.exp(-seconds * 6.0f));
    }

    private Component modeLabel() {
        if (modeId == null || modeId.isBlank()) {
            return Component.literal("—");
        }
        return OptionVoteTexts.modeLabel(modeId);
    }

    private Component winnerLabel() {
        for (var entry : OptionVoteState.getCandidates()) {
            if (winningMapId.equals(entry.optionId())) {
                return OptionVoteTexts.candidateLabel(entry.optionId(), entry.displayName());
            }
        }
        if (winningMapId == null || winningMapId.isBlank()) {
            return Component.literal("—");
        }
        return OptionVoteTexts.candidateLabel(winningMapId, winningMapId);
    }

    private void completeTransition(boolean keepGrace) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == this && !completed) {
            completed = true;
            VoteLaunchSession.clear();
            if (keepGrace) {
                VoteLaunchOverlayState.scheduleGrace(CAMERA_BLOCK_GRACE_MILLIS);
                VoteLaunchOverlayState.scheduleAmbientSoundGrace(AMBIENT_SOUND_GRACE_MILLIS);
            } else {
                VoteLaunchOverlayState.clear();
            }
            mc.setScreen(closeRequested ? null : destination);
        }
    }

    // 转场期间吞掉全部输入：本屏是服务端开局同步点前的遮罩，不能被 ESC/点击绕过。

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F2
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F3
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F11) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ==================== 工具 ====================

    private static float bezier(float a, float control, float b, float t) {
        float u = 1.0f - t;
        return u * u * a + 2.0f * u * t * control + t * t * b;
    }

    private static int fadeTo(int color, float factor) {
        return TicketArt.fade(color, factor);
    }

    private static String shortOptionId(String optionId) {
        if (optionId == null) return "";
        int split = optionId.lastIndexOf(':');
        return split >= 0 && split + 1 < optionId.length()
                ? optionId.substring(split + 1) : optionId;
    }

    /**
     * 一张飞行车票的编排参数。
     *
     * @param tx,ty,rot      落点中心与角度
     * @param sx,sy,startRot 起点（屏幕外）与起始角度
     * @param ctrlX,ctrlY    二次贝塞尔控制点
     * @param flutter,phase  翻飘频率与相位
     * @param delay,duration 飘落起始与时长（毫秒，可见路径时间轴）
     * @param exDirX,exDirY,exSpin,exitDelay 退场方向、旋转与延迟
     */
    private record FlyTicket(float tx, float ty, float rot, float w, float h, TicketArt.Palette palette,
                             float sx, float sy, float startRot, float ctrlX, float ctrlY,
                             float flutter, float phase, int seed, String name, long delay, long duration,
                             float exDirX, float exDirY, float exSpin, long exitDelay) {
        FlyTicket withTiming(long newDelay, long newDuration) {
            return new FlyTicket(tx, ty, rot, w, h, palette, sx, sy, startRot, ctrlX, ctrlY, flutter, phase, seed,
                    name, newDelay, newDuration, exDirX, exDirY, exSpin, exitDelay);
        }

        FlyTicket withExitDelay(long newExitDelay) {
            return new FlyTicket(tx, ty, rot, w, h, palette, sx, sy, startRot, ctrlX, ctrlY, flutter, phase, seed,
                    name, delay, duration, exDirX, exDirY, exSpin, newExitDelay);
        }

        /** 登车凭证：起点按屏幕对角线推远，保证从屏幕外飘入。 */
        FlyTicket withStartDistance(float diag) {
            float dx = sx - tx;
            float dy = sy - ty;
            float len = Math.max(1.0f, Mth.sqrt(dx * dx + dy * dy));
            float k = Math.max(1.0f, (diag * 0.75f + w * 0.5f) / len);
            return new FlyTicket(tx, ty, rot, w, h, palette, tx + dx * k, ty + dy * k, startRot, ctrlX, ctrlY,
                    flutter, phase, seed, name, delay, duration, exDirX, exDirY, exSpin, exitDelay);
        }
    }

    /** 固定种子的轻量随机数（编排可复现，不依赖全局 Random）。 */
    private static final class Rng {
        private long state;

        Rng(long seed) {
            this.state = seed ^ 0x9E3779B97F4A7C15L;
        }

        private int next(int bits) {
            state = state * 6364136223846793005L + 1442695040888963407L;
            return (int) (state >>> (64 - bits));
        }

        float nextFloat() {
            return next(24) / (float) (1 << 24);
        }

        float range(float min, float max) {
            return min + (max - min) * nextFloat();
        }

        int nextInt(int bound) {
            return Math.floorMod(next(31), Math.max(1, bound));
        }

        boolean nextBoolean() {
            return next(1) != 0;
        }
    }
}
