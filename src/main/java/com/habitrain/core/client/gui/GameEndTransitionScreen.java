package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.mvp.MvpStillPose;
import com.habitrain.core.network.GameEndTransitionPayload;
import io.wifi.starrailexpress.index.TMMItems;
import io.wifi.starrailexpress.game.WinnerIds;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * 对局结束转场：几张泛黄、撕缺、被火燎过的残票和一张纪念车票一起从屏幕上方左右摇摆着飘落；
 * 残票各自掉出屏幕底边（其中一张从镜头前擦过，见 {@link TicketScraps}），只有纪念车票越飘越近，
 * 最后底边先贴上屏幕、上半张随之铺平。
 *
 * <p>《站台微光》的下行答句伴随落票，黄铜双翼在盖章前合拢。弦乐托住逐行出现的战绩，
 * 末和弦照亮 MVP 侧影和票根星徽。无 MVP 时，短尾奏直接落在星徽上。
 * 交还时车票迅速做旧、泛黄起皱，随后从底边燃起，烧穿处露出大厅。退出时机见 {@link #tick()}。</p>
 *
 * <p>车票整张先画进离屏画布（{@link PaperCanvas}），再由 {@link PaperSheet} 以可弯曲的网格贴回屏幕；
 * 灯光、做旧、燃烧与人影浮现由 {@link TicketShaders} 的着色器逐像素完成，火星与纸灰见 {@link TicketFire}。
 * 只展示一名 MVP（得分最高者）。</p>
 */
public final class GameEndTransitionScreen extends Screen {
    private static final List<ResourceLocation> KILLER_KNIFE_IDS = List.of(
            ResourceLocation.fromNamespaceAndPath("wathe", "knife"),
            ResourceLocation.fromNamespaceAndPath("trainmurdermystery", "knife"),
            ResourceLocation.fromNamespaceAndPath("starrailexpress", "knife"));
    private static final List<ResourceLocation> SHERIFF_REVOLVER_IDS = List.of(
            ResourceLocation.fromNamespaceAndPath("wathe", "revolver"),
            ResourceLocation.fromNamespaceAndPath("trainmurdermystery", "revolver"),
            ResourceLocation.fromNamespaceAndPath("starrailexpress", "revolver"));
    private static final List<ResourceLocation> NEUTRAL_CROWBAR_IDS = List.of(
            ResourceLocation.fromNamespaceAndPath("wathe", "crowbar"),
            ResourceLocation.fromNamespaceAndPath("trainmurdermystery", "crowbar"),
            ResourceLocation.fromNamespaceAndPath("starrailexpress", "crowbar"));

    // ---- 时间轴（毫秒，相对打开时刻） ----
    /** 车票从屏幕上方摇摆着飘落、贴到屏幕上。 */
    private static final long FLIGHT_MILLIS = 2_600L;
    /** 贴上屏幕后纸面被压平前的余颤。 */
    private static final long SETTLE_MILLIS = 650L;
    /** 胜方印章盖下。 */
    private static final long STAMP_AT = FLIGHT_MILLIS + 1_150L;
    private static final long STAMP_SLAM_MILLIS = 220L;
    /** 印泥顺着章框往下淌。 */
    private static final long DRIP_AT = STAMP_AT + 260L;
    private static final long DRIP_MILLIS = 2_600L;
    /** 模式与票面其余文字。 */
    private static final long DETAILS_AT = STAMP_AT + 450L;
    /** MVP 数据开始打字的计划时刻（MVP 数据晚到则顺延）。 */
    private static final long MVP_DATA_AT = STAMP_AT + 900L;
    // ---- MVP 阶段（相对 MVP 数据开始打字） ----
    /** 打完字停顿片刻，左下角的黑暗开始漫开、人影开始浮现。 */
    private static final long FIGURE_AT = 2_300L;
    private static final long FIGURE_RISE_MILLIS = 2_200L;
    /** 人影浮到头时完全显形。 */
    private static final long REVEALED_AT = FIGURE_AT + FIGURE_RISE_MILLIS;
    private static final long REVEAL_SECOND_BEAT_MILLIS = 300L;
    /** 显形时人影平滑地靠近镜头、显影到位。 */
    private static final long REVEAL_EASE_MILLIS = 520L;
    private static final long FIGURE_HOLD_MILLIS = 2_400L;
    /** 没有 MVP 时，印章盖下后停留多久。 */
    private static final long NO_MVP_HOLD_MILLIS = 2_600L;
    /** 尚无 MVP 阶段时 mvpElapsed 的取值（远小于任何时刻，且相减不会溢出）。 */
    static final long NO_MVP = Long.MIN_VALUE / 4L;
    // ---- 退场：做旧 → 燃烧（相对退场开始） ----
    private static final long AGE_MILLIS = 1_000L;
    static final long BURN_AT = 800L;
    private static final long BURN_MILLIS = 2_600L;
    private static final long EXIT_MILLIS = BURN_AT + BURN_MILLIS + 600L;
    /** 退场最后这段时间里残余的火星与纸灰淡出。 */
    private static final long EMBER_FADE_MILLIS = 500L;
    /** 投票层/HUD 可能写入深度；转场整体抬到更高深度绘制。 */
    private static final float LAYER_Z = 400.0f;

    // ---- 配色 ----
    private static final int VOID = RailArt.NIGHT_0;
    private static final int GOLD_DARK = RailArt.BRASS_DIM;
    private static final int GOLD = RailArt.BRASS;
    private static final int GOLD_BRIGHT = RailArt.BRASS_LIGHT;
    private static final int IVORY = RailArt.CHAMPAGNE;

    private long startedAtMillis = Util.getMillis();
    private final int serial = 100_000 + Math.floorMod((int) (Util.getMillis() / 1000L) * 7919, 900_000);
    private final float fireSeed = Math.floorMod(this.serial, 997) * 0.013f;
    private String winStatusName = "";
    private String modeId = "";
    private String customWinnerId = "";
    private int customWinnerColor = 0;
    private String customTitleJson = "";
    private String parsedTitleJson;
    private RegistryAccess parsedTitleRegistry;
    private MutableComponent parsedCustomTitle;
    private List<GameEndTransitionPayload.MvpPlayer> mvpPlayers = List.of();
    private long mvpAvailableAtMillis;
    private final Map<UUID, AbstractClientPlayer> previewPlayers = new LinkedHashMap<>();
    private ClientLevel previewLevel;
    private final Map<Integer, ItemStack> victoryWeaponTemplates = new LinkedHashMap<>();

    // ---- 纸面 ----
    private final PaperCanvas ticketCanvas = new PaperCanvas(false);
    private final PaperCanvas ghostCanvas = new PaperCanvas();
    private final PaperSheet sheet = new PaperSheet();
    private final GuiGeo.CachedMesh lightPaper = new GuiGeo.CachedMesh();
    private TicketArt.Shape lightPaperShape;
    private boolean lightPaperNoMvp;
    private final TicketFire fire = new TicketFire(this.fireSeed);
    private final TicketScraps scraps = new TicketScraps(this.fireSeed, this.serial);
    /** 车票在画布上的左上角（静止贴屏时即屏幕位置）。 */
    private float ticketX;
    private float ticketY;
    private boolean ghostReady;
    private boolean ghostSettled;
    private int lastGhostFbW;
    private int lastGhostFbH;
    private float lastGhostTicketX;
    private float lastGhostTicketY;
    private float lastGhostWidth;
    private float lastGhostHeight;
    private UUID lastGhostPlayerId;
    private int lastGhostRoleType = Integer.MIN_VALUE;
    private long lastFrameMillis;
    private boolean reducedMotion;
    private boolean lightTransition;
    // Anchor the existing stamp, text, portrait and sound cues to the actual landing.
    // Only the MVP reveal clock runs faster. Network readiness and fade use real time.
    record Timing(long stampAt, int mvpRate, long exitMillis) {
        long ticketTime(long elapsed) {
            return elapsed + (STAMP_AT - stampAt);
        }

        long mvpStart(long openedAt, long availableAt) {
            return Math.max(openedAt + stampAt + (MVP_DATA_AT - STAMP_AT), availableAt);
        }

        long earliestExit(long openedAt, boolean hasMvp, long availableAt) {
            return hasMvp
                    ? mvpStart(openedAt, availableAt) + (REVEALED_AT + FIGURE_HOLD_MILLIS) / mvpRate
                    : openedAt + stampAt + NO_MVP_HOLD_MILLIS;
        }
    }

    static final Timing FULL_TIMING = new Timing(STAMP_AT, 1, EXIT_MILLIS);
    static final Timing LIGHT_TIMING = new Timing(400L, 2, 650L);

    private Timing timing() {
        return lightTransition ? LIGHT_TIMING : FULL_TIMING;
    }

    /** 已经响过的音效节点。 */
    private final Set<String> cues = new HashSet<>();
    private final GameEndAudio audio;
    /** 本帧打字机已打出的字数，与上一次击键音时的字数。 */
    private int typedChars;
    private int typedHeard;
    private long lastTypeSoundMillis;
    private boolean environmentReady;
    private boolean exitStarted;
    private long exitStartAtMillis;
    private boolean completed;
    private boolean gameFinished;

    public GameEndTransitionScreen(GameEndTransitionPayload payload) {
        super(Component.translatable("gameend.habitrain_core.title"));
        this.applyPayload(payload);
        this.audio = new GameEndAudio(GameEndAudio.themeFor(this.winStatusName, this.customWinnerId),
                payload != null && !payload.environmentReady());
    }

    public static boolean isOccupyingScreen() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof GameEndTransitionScreen;
    }

    static boolean shouldYieldLobbyTopHud(
            boolean gameEndOverlayActive,
            boolean screenIsGameEnd,
            boolean auditEndRosterPreviewActive) {
        return gameEndOverlayActive || screenIsGameEnd || auditEndRosterPreviewActive;
    }

    public static boolean shouldYieldLobbyTopHud() {
        return shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(),
                isOccupyingScreen(),
                GameEndOverlayState.isAuditEndRosterPreviewActive());
    }

    static boolean resolveReducedMotion(boolean lowMotionPref, boolean lightweightInventory, double screenEffectScale) {
        return lowMotionPref || lightweightInventory || screenEffectScale <= 0.01;
    }

    private boolean currentReducedMotion() {
        double effectScale = (this.minecraft != null && this.minecraft.options != null)
                ? this.minecraft.options.screenEffectScale().get()
                : 1.0;
        return resolveReducedMotion(
                ClientVisualPreferences.isLowMotionEnabled(),
                ClientVisualPreferences.isLightweightInventory(),
                effectScale);
    }

    @Override
    protected void init() {
        super.init();
        this.reducedMotion = this.currentReducedMotion();
        this.lightTransition = LightMotion.enabled();
        if (this.reducedMotion) {
            this.fire.clear();
        }
        GameEndOverlayState.setActive(true);
        VoteLaunchOverlayState.scheduleGrace(0L);
        if (!this.auditLocked) {
            this.audio.start();
        }
    }

    private void applyPayload(GameEndTransitionPayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.winStatusName() != null && !payload.winStatusName().isBlank()) {
            this.winStatusName = payload.winStatusName();
        }
        if (payload.modeId() != null && !payload.modeId().isBlank()) {
            this.modeId = payload.modeId();
        }
        if (payload.customWinnerId() != null && !payload.customWinnerId().isBlank()) {
            this.customWinnerId = payload.customWinnerId();
        }
        if (payload.customWinnerColor() != 0) {
            this.customWinnerColor = payload.customWinnerColor();
        }
        if (payload.customTitleJson() != null && !payload.customTitleJson().isBlank()) {
            this.customTitleJson = payload.customTitleJson();
        }
        if (payload.mvpPlayers() != null) {
            List<GameEndTransitionPayload.MvpPlayer> nonNullMvps = payload.mvpPlayers().stream()
                    .filter(java.util.Objects::nonNull)
                    .toList();
            if (!nonNullMvps.isEmpty()) {
                if (this.mvpPlayers.isEmpty()) {
                    this.mvpAvailableAtMillis = Util.getMillis();
                }
                this.mvpPlayers = List.copyOf(nonNullMvps);
            } else {
                this.mvpPlayers = List.of();
            }
        }
        if (payload.environmentReady()) {
            this.environmentReady = true;
            this.gameFinished = true;
        }
    }

    public void markGameFinished() {
        this.gameFinished = true;
    }

    public boolean hasSettlementAudio() {
        return this.audio.isClaiming();
    }

    public void stopSettlementAudio() {
        this.audio.close();
    }

    public void update(GameEndTransitionPayload payload) {
        this.applyPayload(payload);
    }

    private boolean auditLocked;
    private long auditElapsedMs;
    private long auditMvpElapsedMs = -1L;
    private long auditExitElapsedMs = -1L;
    private boolean auditFirePrewarmPending;

    public static GameEndTransitionScreen createAuditEndScreen(
            GameEndTransitionPayload payload,
            long elapsedMs,
            long mvpElapsedMs,
            long exitElapsedMs) {
        GameEndTransitionScreen screen = new GameEndTransitionScreen(payload);
        screen.lockForAudit(elapsedMs, mvpElapsedMs, exitElapsedMs);
        return screen;
    }

    public void lockForAudit(long elapsedMs, long mvpElapsedMs, long exitElapsedMs) {
        boolean changedExit = !this.auditLocked || this.auditExitElapsedMs != exitElapsedMs;
        this.auditLocked = true;
        this.auditElapsedMs = elapsedMs;
        this.auditMvpElapsedMs = mvpElapsedMs;
        this.auditExitElapsedMs = exitElapsedMs;
        if (changedExit) {
            this.fire.clear();
            this.auditFirePrewarmPending = exitElapsedMs > BURN_AT;
        }
        this.stopSettlementAudio();
        this.applyAuditSeekTimestamps(Util.getMillis());
    }

    public void clearAuditLock() {
        this.auditLocked = false;
        this.auditFirePrewarmPending = false;
    }

    public boolean isAuditLocked() {
        return this.auditLocked;
    }

    int liveFireParticleCountForTest() {
        return this.fire.liveParticleCount();
    }

    private void applyAuditSeekTimestamps(long now) {
        this.startedAtMillis = now - this.auditElapsedMs;
        if (this.auditMvpElapsedMs >= 0L) {
            // Late MVP data starts its own reveal, including when seeking for an audit.
            this.mvpAvailableAtMillis = now - this.auditMvpElapsedMs;
        } else {
            this.mvpAvailableAtMillis = 0L;
        }
        this.exitStarted = this.auditExitElapsedMs >= 0L;
        this.exitStartAtMillis = this.auditExitElapsedMs >= 0L ? now - this.auditExitElapsedMs : 0L;
    }

    /** 仅供离线视觉自测定位精确结算帧与预热火线粒子（生产运行期不调用）。 */
    void seekForSelfTest(long elapsedMs, long mvpElapsedMs, long exitElapsedMs) {
        long now = Util.getMillis();
        this.startedAtMillis = now - elapsedMs;
        this.mvpAvailableAtMillis = mvpElapsedMs >= 0L ? now - mvpElapsedMs : 0L;
        this.exitStarted = exitElapsedMs >= 0L;
        this.exitStartAtMillis = exitElapsedMs >= 0L ? now - exitElapsedMs : 0L;
        this.ghostSettled = false;
        this.lastFrameMillis = now - 16L;
    }

    @Override
    public void tick() {
        if (this.auditLocked) {
            this.applyAuditSeekTimestamps(Util.getMillis());
            return;
        }
        long now = Util.getMillis();
        if (!this.exitStarted) {
            long minExitAt = this.earliestExit(timing());
            boolean normalRelease = this.environmentReady && this.gameFinished;
            // A shorter animation must not shorten the timeout for a delayed server packet.
            boolean environmentFallback = this.gameFinished && now >= earliestExit(FULL_TIMING) + 3000L;
            boolean hardRelease = !this.environmentReady && now >= this.startedAtMillis + 30000L;
            if (now >= minExitAt && (normalRelease || environmentFallback) || hardRelease) {
                this.startExit(now);
            }
        } else if (this.exitProgress() >= 1.0f) {
            this.completeTransition();
        }
    }

    private void startExit(long now) {
        if (this.exitStarted) {
            return;
        }
        this.exitStarted = true;
        this.exitStartAtMillis = now;
        this.audio.beginExit(now, lightTransition ? 580L : BURN_AT);
    }

    // ==================== 绘制 ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.width <= 0 || this.height <= 0) {
            return;
        }
        this.reducedMotion = this.currentReducedMotion();
        this.lightTransition = LightMotion.enabled();
        if (this.reducedMotion) {
            this.fire.clear();
        }
        long now = Util.getMillis();
        if (this.auditLocked) {
            this.applyAuditSeekTimestamps(now);
        }
        // An early ESC fades the currently visible contents, without revealing more rows.
        long presentationNow = lightTransition && exitStarted ? exitStartAtMillis : now;
        long elapsed = presentationNow - this.startedAtMillis;
        Timing timing = timing();
        long ticketElapsed = timing.ticketTime(elapsed);
        long mvpElapsed = this.mvpPlayers.isEmpty() ? NO_MVP
                : (presentationNow - timing.mvpStart(startedAtMillis, mvpAvailableAtMillis)) * timing.mvpRate();
        float dt = this.lastFrameMillis == 0L ? 0.016f : Mth.clamp((now - this.lastFrameMillis) / 1000.0f, 0.0f, 0.05f);
        this.lastFrameMillis = now;
        long exitElapsed = this.exitStarted ? now - this.exitStartAtMillis : 0L;
        float age = this.exitStarted ? TransitionFx.easeInOutCubic(exitElapsed / (float) AGE_MILLIS) : 0.0f;
        float burn = this.exitStarted ? burnProgress(exitElapsed) : 0.0f;
        if (!this.auditLocked) {
            this.playSounds(now, elapsed, mvpElapsed, exitElapsed);
        }
        float exposure = this.reducedMotion ? 1.0f : exposure(elapsed, mvpElapsed);

        TicketGeometry geo = computeTicketGeometry(this.width, this.height);
        float tw = geo.tw();
        float th = geo.th();
        TicketArt.Shape shape = geo.shape();
        float unit = geo.unit();
        this.ticketX = TicketArt.snap(geo.x());
        this.ticketY = TicketArt.snap(geo.y());

        // 1) 离屏：先画 MVP 人像，再画整张车票（人像合成进票面左下角肖像龛，sealPaper 后对打孔位做真实透明挖孔）
        this.renderGhostCanvas(g, shape, mvpElapsed);
        this.typedChars = 0;
        this.ticketCanvas.begin(g);
        try {
            g.pose().pushPose();
            try {
                g.pose().translate(this.ticketX, this.ticketY, 0.0f);
                this.renderTicket(g, shape, ticketElapsed, mvpElapsed);
                this.sealPaper(g, shape);
                this.cutStubPunchHole(g, shape, unit, ticketElapsed, mvpElapsed);
            } finally {
                g.pose().popPose();
            }
        } finally {
            this.ticketCanvas.end(g);
        }
        this.playTyping(now);

        // 2) 背景：随车票飘近逐渐压暗；推迟燃烧暗幕退场（burn ∈ [0, 0.62] 维持 0.94 -> 0.52 含暗角），防止正午亮天顶穿火焰
        float flight = this.reducedMotion ? 1.0f : TransitionFx.clamp01(elapsed / (float) FLIGHT_MILLIS);
        long fadeElapsed = lightTransition ? exitElapsed : exitElapsed - BURN_AT;
        float paperAlpha = lightTransition ? LightMotion.settlementAlpha(elapsed, fadeElapsed) : 1.0f;
        float cover = lightTransition
                ? LightMotion.enter(elapsed, 240) * (1 - LightMotion.enter(fadeElapsed, 650))
                : computeBackdropCover(flight, this.exitStarted, burn);
        g.pose().pushPose();
        try {
        g.pose().translate(0.0f, 0.0f, LAYER_Z);
        if (cover > 0.005f) {
            GuiGeo veil = GuiGeo.begin(g);
            float baseVeilAlpha = cover * (0.94f + 0.06f * (1.0f - exposure));
            // 烧穿开窗期（burn > 0.06）温和打开画面中央暗幕孔径，让底层 3D 车厢/车站实景从烧穿破洞中清晰透出，外框暗角继续托住火线反差
            float centerOpen = this.exitStarted ? 0.36f * smoothstep(0.06f, 0.56f, burn) : 0.0f;
            int centerVeil = RailArt.a(VOID, baseVeilAlpha * (1.0f - centerOpen));
            int edgeVeil = RailArt.a(VOID, baseVeilAlpha);
            float ew = this.width * 0.18f;
            float eh = this.height * 0.22f;
            veil.rect(ew, eh, this.width - ew, this.height - eh, centerVeil);
            drawMiteredRing(veil, this.width, this.height, ew, eh, edgeVeil, centerVeil);
            int rimDark = RailArt.a(0xFF03050C, Math.min(0.55f, cover * 0.42f));
            int rimClear = RailArt.a(0xFF03050C, 0.0f);
            drawMiteredRing(veil, this.width, this.height, ew, eh, rimDark, rimClear);
            veil.end();
            if (!this.reducedMotion) {
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow(this.width / 2.0f, this.height / 2.0f, this.width * 0.72f, this.height * 0.66f,
                        TransitionFx.mixRgb(0xFF1A1426, this.winColor(), 0.2f), Math.round(44 * cover * exposure));
                glow.end();
            }
        }

        // 3) 纸面：飘落时摇摆、弯折、起波纹；做旧时平滑微拱；燃烧处卷起。残票按远近夹在纪念车票前后
        float aspect = tw / th;
        // Only translate the flat quad. The canvas UVs and punch-hole coordinates stay fixed.
        int lightY = lightTransition
                ? Math.round(12 * (1 - LightMotion.enter(elapsed - 60, 340)) - 4 * age
                        - 8 * LightMotion.enter(fadeElapsed, 580)) : 0;
        PaperSheet.Pose pose = this.reducedMotion
                ? PaperSheet.Pose.rest(this.ticketX + tw / 2.0f, this.ticketY + th / 2.0f + lightY)
                : this.sheetPose(elapsed, age, this.ticketX + tw / 2.0f, this.ticketY + th / 2.0f);
        PaperSheet.Lift curl = (!this.reducedMotion && burn > 0.0f) ? (u, v) -> this.curl(u, v, aspect, burn) : null;
        this.sheet.layout(this.width, this.height, this.ticketX, this.ticketY, tw, th, pose, curl, this.serial);
        ShaderInstance shader = lightTransition ? null : TicketShaders.paper();
        float seconds = this.reducedMotion ? 0.0f : (now % 600_000L) / 1000.0f;
        if (shader != null) {
            shader.safeGetUniform("TicketRect").set(PaperCanvas.u(this.ticketX), PaperCanvas.v(this.ticketY),
                    PaperCanvas.u(this.ticketX + tw), PaperCanvas.v(this.ticketY + th));
            shader.safeGetUniform("TicketSize").set(tw, th);
            shader.safeGetUniform("Time").set(seconds);
        }
        if (!this.reducedMotion) {
            this.scraps.update(elapsed, this.width, this.height, th);
            this.scraps.draw(g, this.ticketCanvas.textureId(), shader, true, pose.depth(), cover,
                    this.width, this.height, this.ticketX, this.ticketY, tw, th);
        }
        float lift = (float) Math.pow(1.0f - flight, 0.8f);
        float shadowOffset = lightTransition ? 4.0f + 5.0f * (1 - paperAlpha) : 4.0f + 30.0f * lift;
        // 投影只在背景压暗后才明显，退场做旧与燃烧时迅速收敛，免得在明亮天空上拖出灰影
        float shadowAlpha = (0.55f * lift + 0.3f * (1.0f - lift)) * (0.15f + 0.85f * cover) * (1.0f - age);
        this.sheet.shadow(g, shadowOffset * 0.7f, shadowOffset, 0.01f + 0.05f * lift, shadowAlpha * paperAlpha);
        if (shader != null) {
            // 落地末段提前平滑点亮车厢吊灯，避免 18->19 落定瞬间明暗突变变平
            float lampIn = (this.reducedMotion ? 0.5f : TransitionFx.easeInOutCubic((elapsed - (FLIGHT_MILLIS - 520L)) / 980.0f))
                    * (1.0f - 0.45f * age);
            shader.safeGetUniform("Age").set(age);
            shader.safeGetUniform("Burn").set(burn);
            shader.safeGetUniform("Front").set(TicketFire.front(burn));
            shader.safeGetUniform("Seed").set(this.fireSeed);
            // 纪念车票不撕角、火势全亮（残票会改这两项，这里每帧复位）
            shader.safeGetUniform("Tear").set(1.0f, 0.0f, 0.0f, 0.0f);
            // F6 低动效模式下关闭火线闪烁与炽白火核（Smolder=0），仅以沉稳哑光碳化边缘溶出底层实景
            shader.safeGetUniform("Smolder").set(this.reducedMotion ? 0.0f : 1.0f);
            // 一盏吊灯挂在票面上方，随车厢缓缓晃动
            shader.safeGetUniform("Lamp").set(0.48f + (this.reducedMotion ? 0 : 0.025f * Mth.sin(elapsed * 0.0008f)), -0.15f, 1.05f, 0.46f * lampIn);
            shader.safeGetUniform("Exposure").set(exposure);
        }
        // 着色器不可用时退化为整体淡出
        float sheetAlpha = lightTransition ? paperAlpha : (shader != null ? 1.0f : 1.0f - TransitionFx.easeInCubic(burn));
        this.sheet.draw(g, this.ticketCanvas.textureId(), shader, sheetAlpha);
        if (!this.reducedMotion) {
            this.scraps.draw(g, this.ticketCanvas.textureId(), shader, false, pose.depth(), cover,
                    this.width, this.height, this.ticketX, this.ticketY, tw, th);
        }

        // 4) 盖章与尾奏只在画面边缘留下一层暖光
        if (!this.reducedMotion) {
            this.renderPulse(g, pulse(elapsed, mvpElapsed) * (1.0f - age));
        }

        // 5) 火光、微卷炭灰与火星（严格受 !reducedMotion 与 !ClientVisualPreferences.isLowMotionEnabled() 双重门控）
        if (!this.reducedMotion && !ClientVisualPreferences.isLowMotionEnabled()) {
            if (this.auditFirePrewarmPending && this.exitStarted && burn > 0.0f) {
                this.auditFirePrewarmPending = false;
                for (int step = 0; step < 16; step++) {
                    this.fire.update(0.028f, burn, shader != null, false, this.sheet, aspect, th / 400.0f);
                }
            }
            this.fire.update(dt, burn, this.exitStarted && shader != null, false, this.sheet, aspect, th / 400.0f);
            float embers = 1.0f - TransitionFx.clamp01((exitElapsed - (EXIT_MILLIS - EMBER_FADE_MILLIS)) / (float) EMBER_FADE_MILLIS);
            this.fire.render(g, Mth.sin(Mth.clamp(burn, 0.0f, 1.0f) * Mth.PI) * 0.6f + 0.4f, embers, cover);
        } else {
            this.auditFirePrewarmPending = false;
            this.fire.clear();
        }

        // 6) Diegetic 外置跳过提示与 F6 阅读进度条：紧贴车票底边下方居中/右下留白区，避免与收敛后的车票脱节
        if (lightTransition) {
            renderReadingRail(g, presentationNow, geo, paperAlpha);
        }
        this.renderExternalSkipHint(g, elapsed, exitElapsed, geo);
        } finally {
            g.pose().popPose();
        }
    }

    static final float REGULAR_TICKET_ASPECT = 2.02f;
    static final float COMPACT_TICKET_ASPECT = 1.96f;
    static final float REGULAR_MAX_TICKET_WIDTH = 504.0f;
    static final float TICKET_STUB_FRACTION = 0.78f;

    /** 单一几何源：统一驱动结算车票的渲染尺寸、外置控件锚点与纯 JVM 预算测试。 */
    record TicketGeometry(
            float x,
            float y,
            float tw,
            float th,
            float marginX,
            float marginY,
            TicketArt.Shape shape,
            float unit
    ) {
    }

    static boolean isCompactViewport(int screenW, int screenH) {
        return screenW <= 500 || screenH <= 285;
    }

    /**
     * 计算居中结算纪念票的逻辑几何：
     * <ul>
     *   <li>常规分辨率（{@code screenW > 500 && screenH > 285}）：锁定约 {@code 2.02:1} 修长比例、最大逻辑宽 {@code 504}，
     *       宽不超 {@code 71%}、高不超 {@code 66%}，在 {@code 640x360} 呈现约 {@code 71%×62.5%} 舞台画框感；</li>
     *   <li>紧凑分辨率兜底（如 {@code 480x270}）：保留约 {@code 83%×75%} 较高占屏比与 {@code 1.96:1} 比例，确保长标题与三栏战绩零溢出。</li>
     * </ul>
     */
    static TicketGeometry computeTicketGeometry(int screenW, int screenH) {
        float safeW = Math.max(1.0f, screenW);
        float safeH = Math.max(1.0f, screenH);
        boolean compact = isCompactViewport(screenW, screenH);
        float tw;
        float th;
        if (compact) {
            float targetW = safeW * 0.83f;
            float targetH = safeH * 0.76f;
            tw = Math.max(1.0f, Math.min(targetW, targetH * COMPACT_TICKET_ASPECT));
            th = Math.max(1.0f, tw / COMPACT_TICKET_ASPECT);
        } else {
            float targetW = Math.min(safeW * 0.71f, REGULAR_MAX_TICKET_WIDTH);
            float targetH = safeH * 0.66f;
            tw = Math.max(1.0f, Math.min(targetW, targetH * REGULAR_TICKET_ASPECT));
            th = Math.max(1.0f, tw / REGULAR_TICKET_ASPECT);
        }
        float marginX = Math.max(0.0f, (safeW - tw) * 0.5f);
        float marginY = Math.max(0.0f, (safeH - th) * 0.5f);
        TicketArt.Shape shape = TicketArt.Shape.of(tw, th, TICKET_STUB_FRACTION);
        float unit = Mth.clamp(shape.h() / 228.0f, 1.0f, 2.2f);
        return new TicketGeometry(marginX, marginY, tw, th, marginX, marginY, shape, unit);
    }

    /** 底部外置控件（F6 阅读条与按 ESC 跳过提示）共享的垂直基线，紧随车票底边下方并夹在屏幕安全区内。 */
    static float computeExternalControlsBandCenterY(int screenH, TicketGeometry geo) {
        return Math.min(screenH - 10.0f, geo.y() + geo.th() + Math.min(geo.marginY() * 0.45f, 16.0f));
    }

    /**
     * 底层暗幕覆盖曲线：在燃烧前中段（burn ∈ [0, 0.62]）保持 0.94 -> 0.52 的深色托底，
     * 仅在尾段（burn ∈ (0.62, 1.0]）平滑淡出至 0.0，避免白天浅蓝天空过早冲淡火焰与粒子对比。
     */
    static float computeBackdropCover(float flight, boolean exitStarted, float burn) {
        float base = TransitionFx.easeInOutCubic(flight / 0.92f);
        if (!exitStarted || burn <= 0.0f) {
            return base;
        }
        float b = Mth.clamp(burn, 0.0f, 1.0f);
        float retention;
        if (b <= 0.62f) {
            float t = b / 0.62f;
            retention = Mth.lerp(t * t, 1.0f, 0.52f / 0.94f);
        } else {
            float t = TransitionFx.easeInOutCubic((b - 0.62f) / 0.38f);
            retention = (0.52f / 0.94f) * (1.0f - t);
        }
        return base * retention;
    }

    // Keep the scores steady while a single brass marker crosses the lower margin.
    // After the reading interval it shuttles until the server releases the screen.
    private void renderReadingRail(GuiGraphics g, long now, TicketGeometry geo, float alpha) {
        long remaining = earliestExit(LIGHT_TIMING) - now;
        long hold = FIGURE_HOLD_MILLIS / LIGHT_TIMING.mvpRate();
        if (remaining >= hold || alpha < 0.01f) return;
        float opacity = alpha * LightMotion.enter(hold - remaining, 180);
        float progress = Math.abs(Math.floorMod(remaining + hold, 2 * hold) - hold) / (float) hold;
        float half = Math.min(86.0f, geo.tw() * 0.21f);
        float x = this.width * 0.5f;
        float bandCenterY = Math.min(this.height - 6.0f,
                this.ticketY + geo.th() + Math.min(geo.marginY() * 0.45f, 16.0f));
        float y = Math.round(bandCenterY);
        float marker = Mth.lerp(1 - progress, x - half, x + half);
        GuiGeo rail = GuiGeo.begin(g);
        rail.rect(x - half, y, x + half, y + 1, RailArt.a(GOLD, 0.32f * opacity));
        rail.rect(x - half, y, marker, y + 1, RailArt.a(GOLD, 0.80f * opacity));
        rail.diamond(marker, y + 0.5f, 2.6f, 2.6f, RailArt.a(GOLD_BRIGHT, opacity));
        rail.end();
    }

    private void renderExternalSkipHint(GuiGraphics g, long elapsed, long exitElapsed, TicketGeometry geo) {
        float appearFrom = lightTransition ? 340.0f : (this.reducedMotion ? 120.0f : (float) FLIGHT_MILLIS);
        float hintIn = TransitionFx.clamp01((elapsed - appearFrom) / 420.0f);
        if (this.exitStarted) {
            hintIn *= 1.0f - TransitionFx.clamp01((exitElapsed - (exitDuration() - 480L)) / 360.0f);
        }
        if (hintIn <= 0.02f) {
            return;
        }
        Component skip = Component.translatable("gameend.habitrain_core.skip_hint");
        float skipScale = TicketArt.crisp(Math.max(0.62f, 0.56f * geo.unit()));
        float textH = 8.0f * skipScale;
        float rightX = TicketArt.snap(Math.min(this.width - 8.0f, this.ticketX + geo.tw() - 2.0f));
        float bottomBandCenterY = Math.min(this.height - textH * 0.5f - 4.0f,
                this.ticketY + geo.th() + Math.min(geo.marginY() * 0.45f, 16.0f));
        float y = TicketArt.snap(Math.min(this.height - textH - 4.0f, bottomBandCenterY - textH * 0.5f));
        TicketArt.drawRight(g, this.font, skip, rightX, y, skipScale, TicketArt.fade(0xFFD8CEB8, 0.82f * hintIn));
    }

    /**
     * 纸面姿态：像落叶一样左右摆荡着下落、由远及近；滑翔时整张纸沿运动方向弯折，迎风边被压回、
     * 后缘甩起，摆到两端失速时拱起最明显，自由边上一直有细小的波纹。最后底边先贴上屏幕，
     * 上半张像被气垫托着一样一点点铺平，再轻颤两下压实。此后完全静止（与画布逐像素对齐），
     * 盖章的动效只作用于章框，保证票面文字稳定。做旧时整张起皱。
     */
    private PaperSheet.Pose sheetPose(long elapsed, float age, float restX, float restY) {
        // 仅施加平滑低频宏观受热微拱（<= 0.0045 * h），细节褶皱交由片元微法线完成
        float crumple = 0.0045f * age;
        if (elapsed >= FLIGHT_MILLIS + SETTLE_MILLIS) {
            return PaperSheet.Pose.rest(restX, restY).withCrumple(crumple);
        }
        float w = this.width;
        float h = this.height;
        float t = TransitionFx.clamp01(elapsed / (float) FLIGHT_MILLIS);
        float rest = 1.0f - t;
        float s = 1.0f - (float) Math.pow(rest, 1.25f);
        float phase = -Mth.HALF_PI + Mth.PI * 2.3f * s;
        float sway = Mth.sin(phase);
        float swing = Mth.cos(phase);
        float cx = restX + w * 0.18f * (float) Math.pow(rest, 1.3f) * sway;
        float fall = 1.0f - rest * rest;
        float cy = Mth.lerp(fall, -h * 0.25f, restY) - h * 0.07f * rest * sway * sway;
        float depth = 1.0f + 2.4f * (float) Math.pow(rest, 1.5f);
        float roll = 0.24f * (float) Math.pow(rest, 1.2f) * swing;
        float yaw = -0.36f * (float) Math.pow(rest, 1.2f) * swing;
        // 远处时明显后仰（像从斜上方看一张往下飘的纸），弯折才看得出来
        float pitch = -(0.85f * (float) Math.pow(rest, 1.1f) + 0.25f * rest * Mth.sin(phase * 2.0f + 0.8f));
        float amp = (float) Math.pow(rest, 0.7f);
        float land = smoothstep(0.62f, 0.88f, t);
        float free = amp * (1.0f - land);
        // 滑翔时沿票宽弯折、方向随摆动微微转；落地时转为沿票高，从下往上铺平
        float bendAngle = Mth.lerp(land, 0.4f * Mth.sin(phase * 0.5f + 0.6f), -Mth.HALF_PI + 0.35f);
        float bend = free * (0.22f + 0.10f * Mth.sin(phase * 2.0f + 0.9f));
        float curlAmount = free * 0.22f * Mth.cos(phase - 0.55f);
        float ripple = 0.035f * (float) Math.sqrt(amp);
        float twist = free * 0.14f * Mth.sin(phase + 1.4f);
        float hinge = 0.45f * land;
        float hingeAt = Mth.lerp(smoothstep(0.72f, 1.0f, t), -1.0f, 1.0f);
        if (elapsed > FLIGHT_MILLIS) {
            float tau = (elapsed - FLIGHT_MILLIS) / 1000.0f;
            float decay = (float) Math.exp(-tau * 7.5f);
            bend += 0.06f * Mth.sin(tau * 24.0f) * decay;
            ripple += 0.02f * decay * (1.0f - (float) Math.exp(-tau * 30.0f));
        }
        return new PaperSheet.Pose(cx, cy, depth, roll, pitch, yaw, bendAngle, bend, curlAmount, ripple,
                elapsed * 0.011f, twist, hinge, hingeAt, crumple);
    }

    /** 燃烧前沿附近的纸受热卷起，越靠近火线翘得越高。 */
    private float curl(float u, float v, float aspect, float burn) {
        float d = this.fire.field(u, v, aspect) - TicketFire.front(burn);
        if (d >= 0.22f) {
            return 0.0f;
        }
        float k = 1.0f - Math.max(0.0f, d) / 0.22f;
        return 0.05f * k * k;
    }

    /** 起火后火势略微加快，整体接近匀速地烧过票面。 */
    static float burnProgress(long exitElapsed) {
        float t = TransitionFx.clamp01((exitElapsed - BURN_AT) / (float) BURN_MILLIS);
        return t <= 0.0f ? 0.0f : (float) Math.pow(t, 1.15f);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = TransitionFx.clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }

    // ==================== 到站灯光 ====================

    /** 盖章前收拢，开场时向外展开的金线在终点回到中间。 */
    static float arrivalSpread(long elapsed) {
        return 1.0f - smoothstep(FLIGHT_MILLIS - 240L, STAMP_AT, elapsed);
    }

    /** 末和弦由实际打字时间触发。无 MVP 的短尾奏在盖章后 0.9 秒落下。 */
    static float cadenceLight(long elapsed, long mvpElapsed, boolean reduced) {
        if (reduced) return 0.0f;
        return mvpElapsed == NO_MVP ? chordGlow(elapsed - MVP_DATA_AT) : chordGlow(mvpElapsed - REVEALED_AT);
    }

    private static float chordGlow(long since) {
        return smoothstep(0, 145, since) * (1.0f - smoothstep(145, 1650, since));
    }

    static float exposure(long elapsed, long mvpElapsed) {
        float shade = smoothstep(FIGURE_AT, REVEALED_AT, mvpElapsed)
                * (1.0f - smoothstep(REVEALED_AT, REVEALED_AT + REVEAL_EASE_MILLIS, mvpElapsed));
        return 1.0f - 0.10f * shade + 0.045f * cadenceLight(elapsed, mvpElapsed, false);
    }

    private static float pulse(long elapsed, long mvpElapsed) {
        long stamp = elapsed - STAMP_AT;
        float strike = smoothstep(0, 105, stamp) * (1 - smoothstep(105, 880, stamp));
        return Math.max(strike, cadenceLight(elapsed, mvpElapsed, false));
    }

    private void renderPulse(GuiGraphics g, float pulse) {
        if (pulse <= 0.01f) {
            return;
        }
        int color = TransitionFx.mixRgb(GOLD, this.winColor(), 0.26f);
        int strong = RailArt.a(color, 0.15f * pulse);
        int clear = RailArt.a(color, 0.0f);
        float ew = this.width * 0.20f;
        float eh = this.height * 0.24f;
        GuiGeo geo = GuiGeo.begin(g);
        drawMiteredRing(geo, this.width, this.height, ew, eh, strong, clear);
        geo.end();
    }

    /** 互不重叠的 8 顶点斜接外框环：4 个梯形沿四角斜边严丝合缝拼接，外缘 outerColor、内缘 innerColor。 */
    private static void drawMiteredRing(GuiGeo geo, float w, float h, float ew, float eh,
                                        int outerColor, int innerColor) {
        float safeEw = Math.min(ew, w * 0.49f);
        float safeEh = Math.min(eh, h * 0.49f);
        float ix0 = safeEw;
        float iy0 = safeEh;
        float ix1 = w - safeEw;
        float iy1 = h - safeEh;
        // 左梯形
        geo.quad(0.0f, 0.0f, outerColor, 0.0f, h, outerColor, ix0, iy1, innerColor, ix0, iy0, innerColor);
        // 右梯形
        geo.quad(ix1, iy0, innerColor, ix1, iy1, innerColor, w, h, outerColor, w, 0.0f, outerColor);
        // 上梯形
        geo.quad(0.0f, 0.0f, outerColor, ix0, iy0, innerColor, ix1, iy0, innerColor, w, 0.0f, outerColor);
        // 下梯形
        geo.quad(ix0, iy1, innerColor, 0.0f, h, outerColor, w, h, outerColor, ix1, iy1, innerColor);
    }

    // ==================== 音效 ====================

    /** 节点到时只响一次。 */
    private boolean cue(String id, boolean due) {
        return due && this.cues.add(id);
    }

    private void playSounds(long now, long elapsed, long mvpElapsed, long exitElapsed) {
        if (!this.audio.isClaiming()) {
            return;
        }
        if (!this.exitStarted) {
            if (this.cue("flutter0", elapsed >= FLIGHT_MILLIS * 0.04f)) {
                this.audio.effect(GameEndAudio.Effect.PAPER, 0.88f, 0.108f);
            }
            if (!lightTransition && this.cue("flutter1", elapsed >= FLIGHT_MILLIS * 0.30f)) {
                this.audio.effect(GameEndAudio.Effect.PAPER, 0.95f, 0.093f);
            }
            if (!lightTransition && this.cue("flutter2", elapsed >= FLIGHT_MILLIS * 0.62f)) {
                this.audio.effect(GameEndAudio.Effect.PAPER, 1.0f, 0.102f);
            }
            if (!lightTransition && this.cue("scrap", elapsed >= 650L)) {
                this.audio.effect(GameEndAudio.Effect.PAPER, 0.72f, 0.072f);
            }
            if (this.cue("land", elapsed >= (lightTransition ? 280L : FLIGHT_MILLIS - 40L))) {
                this.audio.effect(GameEndAudio.Effect.LAND, 1.0f, 0.17f);
            }
            if (this.cue("stamp", elapsed >= timing().stampAt())) {
                this.audio.reveal(!this.mvpPlayers.isEmpty());
                this.audio.effect(GameEndAudio.Effect.STAMP, 1.0f, 0.17f);
            }
            if (!lightTransition && usesBloodDrips(this.winStatusName, this.customWinnerId, this.customWinnerColor)) {
                if (this.cue("drip0", elapsed >= DRIP_AT + 700L)) {
                    this.audio.effect(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 0.55f, 0.13f);
                }
                if (this.cue("drip1", elapsed >= DRIP_AT + 1_700L)) {
                    this.audio.effect(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 0.45f, 0.13f);
                }
            }
            if (this.cue("mvpPiano", mvpElapsed >= 0L)) {
                this.audio.beginMvp(now);
            }
            long sinceReveal = mvpElapsed - REVEALED_AT;
            if (this.cue("revealed", sinceReveal >= 0L && sinceReveal < REVEAL_SECOND_BEAT_MILLIS)) {
                this.audio.effect(GameEndAudio.Effect.HEARTBEAT, 1.0f, 0.118f);
            }
            if (this.cue("revealed2", sinceReveal >= REVEAL_SECOND_BEAT_MILLIS
                    && sinceReveal < 2L * REVEAL_SECOND_BEAT_MILLIS)) {
                this.audio.effect(GameEndAudio.Effect.HEARTBEAT, 1.0f, 0.072f);
            }
            return;
        }
        if (this.cue("crumple", exitElapsed < BURN_AT)) {
            this.audio.effect(GameEndAudio.Effect.PAPER, 0.67f, 0.124f);
        }
        if (!lightTransition && this.cue("ignite", exitElapsed >= BURN_AT && exitElapsed < BURN_AT + BURN_MILLIS)) {
            this.audio.ignite();
        }
    }

    /** 打字机击键：打出新字时响一下，太密时合并。 */
    private void playTyping(long now) {
        if (!this.audio.isClaiming() || this.typedChars <= this.typedHeard || this.exitStarted) {
            return;
        }
        if (now - this.lastTypeSoundMillis >= 80L) {
            this.lastTypeSoundMillis = now;
            this.typedHeard = this.typedChars;
            this.audio.effect(SoundEvents.UI_BUTTON_CLICK.value(),
                    1.7f + 0.4f * TicketArt.hash(this.typedChars * 13 + 5), 0.034f);
        }
    }

    /**
     * 画布上 GUI 的混合会把半透明叠层的 alpha 写进画布，在票面上留下「透明洞」；
     * 最后只写 alpha 通道，把整张票纸重新铺满为不透明。
     */
    private void sealPaper(GuiGraphics g, TicketArt.Shape s) {
        g.flush();
        RenderSystem.colorMask(false, false, false, true);
        try {
            TicketArt.paper(g, s, TicketArt.MIDNIGHT, TicketArt.Part.WHOLE, 1.0f);
            g.flush();
        } finally {
            RenderSystem.colorMask(true, true, true, true);
        }
    }

    /**
     * 在 {@link #sealPaper} 封合不透明纸底后，于票根打孔中心真正挖穿画布 alpha（预乘零乘法），
     * 保留外缘立体纸壁环的同时让孔心透出底层暗幕与大厅背景。
     */
    private void cutStubPunchHole(GuiGraphics g, TicketArt.Shape s, float unit, long elapsed, long mvpElapsed) {
        boolean punched = this.mvpPlayers.isEmpty() ? elapsed >= DETAILS_AT + 300L : mvpElapsed >= REVEALED_AT;
        if (!punched) {
            return;
        }
        long punchSince = this.mvpPlayers.isEmpty() ? elapsed - DETAILS_AT - 300L : mvpElapsed - REVEALED_AT;
        float holeIn = this.reducedMotion ? 1.0f : TicketArt.punchRebound(punchSince / 150.0f);
        float cutR = 3.2f * unit * holeIn * 0.82f;
        if (cutR <= 0.4f) {
            return;
        }
        float cx = stubPunchCenterX(s);
        float cy = stubPunchY(s, unit);
        punchAlphaCutout(g, cx, cy, cutR);
    }

    static float stubPunchCenterX(TicketArt.Shape s) {
        float left = s.stubLeft() + 2.5f;
        float right = s.w() - s.inset() - 3.0f;
        return (left + right) * 0.5f;
    }

    static float stubPunchY(TicketArt.Shape s, float unit) {
        return s.band() + 7.5f * unit;
    }

    private static void punchAlphaCutout(GuiGraphics g, float cx, float cy, float r) {
        g.flush();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        try {
            Matrix4f matrix = g.pose().last().pose();
            int solid = 0xFFFFFFFF;
            int soft = 0x00FFFFFF;
            float innerR = Math.max(0.1f, r - 0.55f);
            int segs = 24;
            BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            MeshData mesh = null;
            try {
                for (int i = 0; i < segs; i++) {
                    float a0 = i * Mth.TWO_PI / segs;
                    float a1 = (i + 1) * Mth.TWO_PI / segs;
                    float c0 = Mth.cos(a0);
                    float s0 = Mth.sin(a0);
                    float c1 = Mth.cos(a1);
                    float s1 = Mth.sin(a1);
                    // 核心完全挖穿
                    buffer.addVertex(matrix, cx, cy, 0.0f).setColor(solid);
                    buffer.addVertex(matrix, cx + c0 * innerR, cy + s0 * innerR, 0.0f).setColor(solid);
                    buffer.addVertex(matrix, cx + c1 * innerR, cy + s1 * innerR, 0.0f).setColor(solid);
                    buffer.addVertex(matrix, cx, cy, 0.0f).setColor(solid);
                    // 0.55px 抗锯齿羽化环
                    buffer.addVertex(matrix, cx + c0 * innerR, cy + s0 * innerR, 0.0f).setColor(solid);
                    buffer.addVertex(matrix, cx + c0 * r, cy + s0 * r, 0.0f).setColor(soft);
                    buffer.addVertex(matrix, cx + c1 * r, cy + s1 * r, 0.0f).setColor(soft);
                    buffer.addVertex(matrix, cx + c1 * innerR, cy + s1 * innerR, 0.0f).setColor(solid);
                }
                mesh = buffer.build();
                if (mesh != null) {
                    BufferUploader.drawWithShader(mesh);
                    mesh = null;
                }
            } finally {
                if (mesh != null) {
                    mesh.close();
                }
            }
        } finally {
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    /** 纪念车票：票纸 → 防伪底纹 → 票头 → 左侧肖像龛与人影 → 胜方印章与 MVP 数据 → 票根。 */
    private void renderTicket(GuiGraphics g, TicketArt.Shape s, long elapsed, long mvpElapsed) {
        TicketArt.Palette p = TicketArt.MIDNIGHT;
        boolean noMvp = this.mvpPlayers.isEmpty();
        if (lightTransition) {
            // Reuse the static stock, engraving and bevel. Keep results, punch holes and ink live.
            if (!lightPaper.ready() || !s.equals(lightPaperShape) || noMvp != lightPaperNoMvp) {
                GuiGeo paper = GuiGeo.record();
                TicketArt.paper(paper, s, p, TicketArt.Part.WHOLE, 1);
                TicketArt.details(paper, s, p, TicketArt.Part.WHOLE, 1, 2024, false, noMvp);
                TicketRelief.surface(paper, s, TicketArt.Part.WHOLE, false);
                TicketRelief.brassCorners(paper, s, TicketArt.Part.WHOLE, 0, 0.88f);
                lightPaper.upload(paper);
                lightPaperShape = s;
                lightPaperNoMvp = noMvp;
            }
            lightPaper.draw(g, 1, false);
        } else {
            TicketArt.paper(g, s, p, TicketArt.Part.WHOLE, 1.0f);
            TicketArt.details(g, s, p, TicketArt.Part.WHOLE, 1.0f, 2024, !this.reducedMotion, noMvp);
        }
        float unit = Mth.clamp(s.h() / 228.0f, 1.0f, 2.2f);
        float b = s.band();
        float in = s.inset();
        float left = in + 10.0f;
        float right = s.bodyRight() - 8.0f;
        float bandText = TicketArt.crisp(0.75f * unit);
        int win = this.winColor();

        // 票头：路徽 + 线路名 ／ 对局结束
        float emblemR = b * 0.27f;
        float emblemX = in + 5.0f + emblemR * 3.1f;
        RailArt.drawWingedWheel(g, emblemX, b / 2.0f, emblemR, 0.0f, 1.0f, 1.0f);
        float bandY = TicketArt.snap((b - 8.0f * bandText) / 2.0f + 0.5f);
        Component header = Component.translatable("gameend.habitrain_core.ticket.header").withStyle(ChatFormatting.BOLD);
        float headerX = emblemX + emblemR * 3.3f + 3.0f;
        TicketArt.drawScaled(g, this.font, header, headerX, bandY, bandText, p.bandInk());
        String headerSub = OptionVoteTexts.subtitle("gameend.habitrain_core.ticket.header");
        Component over = Component.translatable("gameend.habitrain_core.title");
        String overSub = OptionVoteTexts.subtitle("gameend.habitrain_core.title");
        float subDesired = 0.5f * unit;
        float headerEnd = headerX + this.font.width(header) * bandText;
        float overW = this.font.width(over) * bandText;
        // 票头放不下时先省略左侧英文，再省略右侧英文
        if (headerEnd + 5.0f + TicketArt.subWidth(this.font, headerSub, subDesired) + 10.0f
                > right - overW - 5.0f - TicketArt.subWidth(this.font, overSub, subDesired)) {
            headerSub = "";
        }
        if (headerEnd + 10.0f > right - overW - 5.0f - TicketArt.subWidth(this.font, overSub, subDesired)) {
            overSub = "";
        }
        TicketArt.drawSub(g, this.font, headerSub, headerEnd + 5.0f, bandY, bandText, subDesired,
                TicketArt.fade(p.bandInk(), 0.7f));
        float overSubW = overSub.isEmpty() ? 0.0f : TicketArt.subWidth(this.font, overSub, subDesired) + 5.0f;
        TicketArt.drawSub(g, this.font, overSub, right - overSubW + 5.0f, bandY, bandText, subDesired,
                TicketArt.fade(p.bandInk(), 0.7f));
        TicketArt.drawRight(g, this.font, over, right - overSubW, bandY, bandText, p.bandInk());
        // 票头下缘一道胜方色细线
        GuiGeo accent = GuiGeo.begin(g);
        accent.rectH(in, b, s.bodyRight(), b + 1.2f, RailArt.a(win, 0.95f), RailArt.a(win, 0.15f));
        accent.end();

        if (!this.reducedMotion) {
            this.renderArrivalSeal(g, s, elapsed, unit, left, right);
        }

        if (!noMvp) {
            this.renderPortraitNicheBackdrop(g, s, unit, elapsed, mvpElapsed);
            this.renderFigureLayer(g, s, mvpElapsed);
            this.renderPortraitNicheFrame(g, s, unit, elapsed, mvpElapsed);
            this.renderMvpLayout(g, s, p, left, right, unit, elapsed, mvpElapsed);
        } else {
            NoMvpVerdictLayout verdictLayout = solveNoMvpVerdictLayoutForBody(
                    b, in, s.bodyRight(), s.h(), this.winLine().getString());
            Component headlineOverride = verdictLayout.hasDetailClause()
                    ? Component.literal(verdictLayout.stampHeadline()).withStyle(this.winLine().getStyle())
                    : null;
            this.renderWinBlockWithOverride(
                    g, p, b,
                    verdictLayout.centerX(),
                    verdictLayout.stampCenterY(),
                    verdictLayout.maxStampWidth(),
                    unit, elapsed, true,
                    headlineOverride,
                    true);
            this.renderNoMvpChamberFiligreeAndDetail(g, verdictLayout, win, unit, elapsed);
            float thanksIn = TransitionFx.clamp01((elapsed - DETAILS_AT - 260L) / 520.0f);
            Component thanks = Component.translatable("gameend.habitrain_core.ticket.thanks");
            float thanksScale = TicketArt.crisp(Math.max(0.58f, 0.56f * unit));
            // 暖香槟象牙色提亮感谢语（深午夜蓝底对比度 > 10:1，远高于 >= 4.5:1 无障碍标准）
            TicketArt.drawCentered(g, this.font, TicketArt.fit(this.font, thanks, verdictLayout.maxContentWidth() / thanksScale),
                    verdictLayout.centerX(),
                    TicketArt.snap(verdictLayout.thanksY()),
                    thanksScale, TicketArt.fade(0xFFEBE0C8, thanksIn * 0.94f));
        }

        this.renderStub(g, s, p, unit, elapsed, mvpElapsed);
    }

    /** 从票头下的双轨到章心的倒影，只在空白票面上绘制，印章揭晓前完全隐去。 */
    private void renderArrivalSeal(GuiGraphics g, TicketArt.Shape s, long elapsed, float unit, float left, float right) {
        float strength = smoothstep(340, 1280, elapsed) * (1 - smoothstep(STAMP_AT - 480, STAMP_AT, elapsed));
        if (strength <= .005f || right - left < 104 * unit) return;
        float spread = arrivalSpread(elapsed);
        float x = (left + right) * .5f;
        float y = (s.band() + s.h() - s.inset()) * .5f;
        float radius = Math.min((right - left) * .112f, (s.h() - s.band() - s.inset()) * .19f)
                * (.81f + .19f * spread);
        if (radius < 8) return;
        float half = (right - left) * .46f;
        float reach = Mth.lerp(spread, radius * 1.15f, half * .90f);
        int gold = RailArt.a(GOLD_BRIGHT, .84f * strength);
        int dim = RailArt.a(GOLD, .42f * strength);
        int clear = RailArt.a(GOLD, 0);
        GuiGeo seal = GuiGeo.begin(g);
        seal.ring(x, y, radius - .7f, radius, dim);
        seal.ring(x, y, radius * .85f, radius * .87f, dim);
        for (int i = 0; i < 12; i++) {
            float a = Mth.TWO_PI * i / 12;
            float size = i % 3 == 0 ? 1.65f : .75f;
            seal.diamond(x + radius * Mth.cos(a), y + radius * Mth.sin(a), size * unit, size * unit, gold);
        }
        for (int side = -1; side <= 1; side += 2) {
            float tip = x + side * reach;
            seal.line(x + side * (radius + 3), y, tip, y, .75f * unit, dim, gold);
            seal.line(tip, y, x + side * half, y, .75f * unit, gold, clear);
            seal.diamond(tip, y, 1.85f * unit, 3.1f * unit, gold);
        }
        seal.end();
        RailArt.drawWingedWheel(g, x, y, radius * .24f, 0, 1, strength);
        GuiGeo glow = GuiGeo.glow(g);
        for (int side = -1; side <= 1; side += 2) {
            glow.softGlow(x + side * reach, y, 12 * unit, 6 * unit, GOLD_BRIGHT, Math.round(105 * strength));
        }
        glow.end();
    }

    // ==================== 胜方印章 ====================

    /**
     * 胜方印章：胜方色双线章框 + 粗体胜方文字 + 另一种语言的副标题；盖下时弹簧过冲回弹并沿外框放射溅墨。
     * 次级特效按阵营分流：暗黑/击杀系阵营触发有机曲折渗墨，乘客/中立非血腥阵营改为斜向烫金箔微光扫过 + 烫金微尘飘散。
     */
    public static final float NO_MVP_STAMP_SIDE_MARGIN_TOTAL = 28.0f;

    public record NoMvpVerdictLayout(
            String stampHeadline,
            String customDetailClause,
            float centerX,
            float stampCenterY,
            float detailPlaqueTopY,
            float thanksY,
            float maxContentWidth,
            float maxStampWidth
    ) {
        public boolean hasDetailClause() {
            return customDetailClause != null && !customDetailClause.isBlank();
        }
    }

    public static float computeNoMvpMaxStampWidth(float mainBodyWidth) {
        return Math.max(96.0f, mainBodyWidth - NO_MVP_STAMP_SIDE_MARGIN_TOTAL);
    }

    /**
     * Splits an optional multi-line custom verdict string into a centered stamp headline
     * and an optional centered lower detail clause so {@code No-MVP} tickets remain balanced and legible
     * even on compact {@code 480x270} viewports.
     */
    public static String[] splitCustomVerdictText(@org.jetbrains.annotations.Nullable String rawTitle) {
        if (rawTitle == null) {
            return new String[]{"", ""};
        }
        String normalized = rawTitle.replace("\\r\\n", "\n").replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.isEmpty()) {
            return new String[]{"", ""};
        }
        int nl = normalized.indexOf('\n');
        if (nl >= 0) {
            String head = normalized.substring(0, nl).trim();
            String tail = normalized.substring(nl + 1).replace('\n', ' ').trim();
            if (!head.isEmpty() && !tail.isEmpty()) {
                return new String[]{head, tail};
            }
            return new String[]{!head.isEmpty() ? head : tail, ""};
        }
        return new String[]{normalized, ""};
    }

    public static NoMvpVerdictLayout solveNoMvpVerdictLayoutForBody(
            float bandBottom,
            float inset,
            float bodyRight,
            float ticketHeight,
            @org.jetbrains.annotations.Nullable String rawWinLine
    ) {
        float mainBodyW = Math.max(124.0f, bodyRight - inset);
        float maxStampW = computeNoMvpMaxStampWidth(mainBodyW);
        float area = Math.max(80.0f, ticketHeight - inset - bandBottom);
        float cx = inset + mainBodyW * 0.5f;
        String[] parts = splitCustomVerdictText(rawWinLine);
        boolean hasDetail = !parts[1].isBlank();
        float stampCy = bandBottom + area * (hasDetail ? 0.375f : 0.43f);
        float detailTopY = hasDetail ? (bandBottom + area * 0.605f) : -1.0f;
        float thanksY = bandBottom + area * (hasDetail ? 0.865f : 0.82f);
        return new NoMvpVerdictLayout(parts[0], parts[1], cx, stampCy, detailTopY, thanksY, maxStampW, maxStampW);
    }

    public static NoMvpVerdictLayout solveNoMvpVerdictLayout(
            float bandBottom,
            float left,
            float right,
            float ticketHeight,
            float inset,
            @org.jetbrains.annotations.Nullable String rawWinLine
    ) {
        float span = Math.max(96.0f, right - left);
        float inferredMainBodyW = Math.max(span, (right + 8.0f) - inset);
        float maxStampW = Math.max(span, computeNoMvpMaxStampWidth(inferredMainBodyW));
        float area = Math.max(80.0f, ticketHeight - inset - bandBottom);
        float cx = left + span * 0.5f;
        String[] parts = splitCustomVerdictText(rawWinLine);
        boolean hasDetail = !parts[1].isBlank();
        float stampCy = bandBottom + area * (hasDetail ? 0.375f : 0.43f);
        float detailTopY = hasDetail ? (bandBottom + area * 0.605f) : -1.0f;
        float thanksY = bandBottom + area * (hasDetail ? 0.865f : 0.82f);
        return new NoMvpVerdictLayout(parts[0], parts[1], cx, stampCy, detailTopY, thanksY, span, maxStampW);
    }

    private void renderNoMvpChamberFiligreeAndDetail(
            GuiGraphics g, NoMvpVerdictLayout layout, int winArgb, float unit, long elapsed) {
        float detailIn = TransitionFx.clamp01((elapsed - DETAILS_AT - 140L) / 460.0f);
        if (detailIn <= 0.02f) {
            return;
        }
        float cx = layout.centerX();
        float maxW = layout.maxContentWidth();
        if (layout.hasDetailClause()) {
            float detailScale = TicketArt.crisp(Math.max(0.75f, 0.78f * unit));
            float plaqueMaxW = Math.max(92.0f, maxW - 18.0f);
            int wrapLogicalW = Math.max(64, (int) Math.floor((plaqueMaxW - 16.0f) / detailScale));
            List<net.minecraft.util.FormattedCharSequence> wrapped =
                    this.font.split(Component.literal(layout.customDetailClause()), wrapLogicalW);
            int lineCount = Math.min(2, wrapped.size());
            float lineH = 9.5f * detailScale;
            float contentW = 0.0f;
            for (int i = 0; i < lineCount; i++) {
                contentW = Math.max(contentW, this.font.width(wrapped.get(i)) * detailScale);
            }
            float boxW = Math.min(plaqueMaxW, Math.max(120.0f, contentW + 20.0f));
            float boxH = lineCount * lineH + 7.0f;
            float boxX = cx - boxW * 0.5f;
            float boxY = TicketArt.snap(layout.detailPlaqueTopY());

            GuiGeo geo = GuiGeo.begin(g);
            int fillTop = RailArt.a(0xFF0E1629, 0.72f * detailIn);
            int fillBot = RailArt.a(0xFF090E1C, 0.80f * detailIn);
            int rimCol = RailArt.a(TransitionFx.mixRgb(RailArt.BRASS, winArgb, 0.36f), 0.78f * detailIn);
            NocturnalMotion.drawMiteredChamferFill(geo, boxX, boxY, boxW, boxH, 2.2f, fillTop, fillBot);
            NocturnalMotion.drawMiteredChamferRing(geo, boxX, boxY, boxW, boxH, 2.2f, 0.65f, rimCol, rimCol);
            float wingSpan = Math.min(22.0f, Math.max(0.0f, (maxW - boxW) * 0.5f - 8.0f));
            if (wingSpan >= 6.0f) {
                float midY = boxY + boxH * 0.5f;
                geo.line(boxX - 4.0f - wingSpan, midY, boxX - 4.0f, midY, 0.55f, RailArt.a(RailArt.BRASS_DIM, 0.55f * detailIn));
                geo.line(boxX + boxW + 4.0f, midY, boxX + boxW + 4.0f + wingSpan, midY, 0.55f, RailArt.a(RailArt.BRASS_DIM, 0.55f * detailIn));
                geo.diamond(boxX - 4.0f, midY, 1.5f, 1.5f, RailArt.a(RailArt.BRASS_LIGHT, 0.80f * detailIn));
                geo.diamond(boxX + boxW + 4.0f, midY, 1.5f, 1.5f, RailArt.a(RailArt.BRASS_LIGHT, 0.80f * detailIn));
            }
            geo.end();

            int detailInk = TicketArt.fade(0xFFF3E7CE, detailIn * 0.95f);
            for (int i = 0; i < lineCount; i++) {
                net.minecraft.util.FormattedCharSequence seq = wrapped.get(i);
                float lw = this.font.width(seq) * detailScale;
                float lx = TicketArt.snap(cx - lw * 0.5f);
                float ly = TicketArt.snap(boxY + 4.0f + i * lineH);
                g.pose().pushPose();
                g.pose().translate(lx, ly, 0.0f);
                g.pose().scale(detailScale, detailScale, 1.0f);
                g.drawString(this.font, seq, 0, 0, detailInk, false);
                g.pose().popPose();
            }
        } else {
            // Symmetrical antique-brass divider rule between centered victory stamp and thanks footer
            float ruleY = TicketArt.snap(layout.thanksY() - 9.0f * unit);
            float halfSpan = Math.min(72.0f * unit, maxW * 0.30f);
            GuiGeo geo = GuiGeo.begin(g);
            int lineCol = RailArt.a(RailArt.BRASS_DIM, 0.48f * detailIn);
            int gemCol = RailArt.a(RailArt.BRASS_LIGHT, 0.78f * detailIn);
            geo.line(cx - halfSpan, ruleY, cx - 5.0f, ruleY, 0.55f, lineCol);
            geo.line(cx + 5.0f, ruleY, cx + halfSpan, ruleY, 0.55f, lineCol);
            geo.diamond(cx, ruleY, 2.0f, 1.4f, gemCol);
            geo.end();
        }
    }

    static String clampStampSubtitle(
            net.minecraft.client.gui.Font font, String sub, float textScale, float maxBoxWidth) {
        if (sub == null || sub.isBlank()) {
            return "";
        }
        float subScale = TicketArt.crispFor(sub, textScale * 0.42f);
        if (subScale <= 0.0f) {
            return "";
        }
        float availSubW = Math.max(24.0f, maxBoxWidth - TicketArt.STAMP_SUBTITLE_PAD);
        if (TransitionFx.trackedWidth(font, sub, 1.4f) * subScale <= availSubW) {
            return sub;
        }
        String trimmed = sub.trim();
        while (trimmed.length() > 1) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
            String candidate = trimmed + "...";
            if (TransitionFx.trackedWidth(font, candidate, 1.4f) * subScale <= availSubW) {
                return candidate;
            }
        }
        return "";
    }

    /**
     * Pure-JVM testable stamp width &amp; subtitle solver for No-MVP custom verdicts:
     * evaluates the exact {@code maxStampW = mainBodyW - 28} budget across {@code 960x540} ({@code guiScale=2}),
     * {@code 640x360} ({@code guiScale=3}) and {@code 480x270} ({@code guiScale=4}) using the shared
     * {@link #computeTicketGeometry} solver so custom subtitles like {@code "本局胜方 · DAWN SPECIAL OPERATIONS"}
     * fit 100% untruncated alongside the bold headline.
     */
    public static boolean fitsFullNoMvpStampBudget(
            int screenW,
            int screenH,
            double guiScale,
            int boldHeadlineLogicalPx,
            float trackedSubtitleLogicalPx
    ) {
        TicketGeometry geo = computeTicketGeometry(screenW, screenH);
        TicketArt.Shape shape = geo.shape();
        float unit = geo.unit();
        float mainBodyW = shape.bodyRight() - shape.inset();
        float maxStampW = computeNoMvpMaxStampWidth(mainBodyW);

        float textScale = quantizeCrispForScale(3.0f * unit, guiScale);
        float minHeadlineScale = quantizeCrispForScale(0.75f, guiScale);
        float minSubAssistScale = quantizeCrispForScale(1.5f, guiScale);
        float step = (float) Math.max(0.5, 1.0 / Math.max(1.0, guiScale));

        while (textScale > minHeadlineScale + 1.0e-4f) {
            float mainBoxW = boldHeadlineLogicalPx * textScale + TicketArt.stampMainPad(textScale);
            float subScale = quantizeCrispForScale(textScale * 0.42f, guiScale);
            float subBoxW = trackedSubtitleLogicalPx * subScale + TicketArt.STAMP_SUBTITLE_PAD;
            boolean mainOver = mainBoxW > maxStampW;
            boolean subOver = subBoxW > maxStampW && textScale > minSubAssistScale + 1.0e-4f;
            if (!mainOver && !subOver) {
                break;
            }
            float next = quantizeCrispForScale(textScale - step, guiScale);
            if (next >= textScale - 1.0e-4f) {
                break;
            }
            textScale = Math.max(minHeadlineScale, next);
        }
        float finalSubScale = quantizeCrispForScale(textScale * 0.42f, guiScale);
        float finalMainBoxW = boldHeadlineLogicalPx * textScale + TicketArt.stampMainPad(textScale);
        float finalSubBoxW = trackedSubtitleLogicalPx * finalSubScale + TicketArt.STAMP_SUBTITLE_PAD;
        return finalMainBoxW <= maxStampW + 1.0e-3f && finalSubBoxW <= maxStampW + 1.0e-3f;
    }

    private static float quantizeCrispForScale(float desiredScale, double guiScale) {
        if (guiScale <= 0.0) {
            return desiredScale;
        }
        double minimum = Math.min(1.0, 2.0 / guiScale);
        return (float) Math.max(minimum, Math.max(1L, Math.round(desiredScale * guiScale)) / guiScale);
    }

    private void renderWinBlock(GuiGraphics g, TicketArt.Palette p, float bandBottom, float cx, float cy,
                                float maxWidth, float unit, long elapsed, boolean large) {
        this.renderWinBlockWithOverride(g, p, bandBottom, cx, cy, maxWidth, unit, elapsed, large, null, false);
    }

    private void renderWinBlockWithOverride(GuiGraphics g, TicketArt.Palette p, float bandBottom, float cx, float cy,
                                            float maxWidth, float unit, long elapsed, boolean large,
                                            @org.jetbrains.annotations.Nullable Component headlineOverride,
                                            boolean fullNoMvpStampBudget) {
        Component winText = headlineOverride != null ? headlineOverride : this.winLine();
        String rawSub = this.winSubtitle();
        float textScale = TicketArt.crisp((large ? 3.0f : 2.0f) * unit);
        float minStampTextScale = TicketArt.crisp(0.75f);
        float minSubAssistScale = TicketArt.crisp(1.5f);
        float maxStampBoxW = fullNoMvpStampBudget ? Math.max(96.0f, maxWidth) : Math.max(64.0f, maxWidth - 4.0f);
        while (textScale > minStampTextScale + 1.0e-4f) {
            float mainBoxW = this.font.width(winText.copy().withStyle(ChatFormatting.BOLD)) * textScale
                    + TicketArt.stampMainPad(textScale);
            boolean mainOver = mainBoxW > maxStampBoxW;
            boolean subOver = fullNoMvpStampBudget
                    && rawSub != null
                    && !rawSub.isBlank()
                    && rawSub.length() <= 48
                    && textScale > minSubAssistScale + 1.0e-4f
                    && TicketArt.stampBox(this.font, winText, rawSub, textScale)[0] > maxStampBoxW;
            if (!mainOver && !subOver) {
                break;
            }
            float next = TicketArt.smallerCrisp(textScale);
            if (next >= textScale - 1.0e-4f) {
                break;
            }
            textScale = Math.max(minStampTextScale, next);
        }
        float headlineInnerLimit = Math.max(48.0f, maxStampBoxW - TicketArt.stampMainPad(textScale));
        if (this.font.width(winText.copy().withStyle(ChatFormatting.BOLD)) * textScale > headlineInnerLimit) {
            winText = TicketArt.fitAsciiDots(this.font, winText, headlineInnerLimit / textScale);
        }
        String sub = clampStampSubtitle(this.font, rawSub, textScale, maxStampBoxW);
        float[] box = TicketArt.stampBox(this.font, winText, sub, textScale);
        float modeIn = TransitionFx.clamp01((elapsed - DETAILS_AT) / 420.0f);
        Component mode = this.modeLine();
        if (modeIn > 0.02f && !mode.getString().isBlank()) {
            float modeScale = TicketArt.crisp(0.95f * unit);
            // 计入 -4° 倾斜印章右上角抬升量（sin 4° ≈ 0.0698），确保「本次列车 · XX」与倾斜印章上缘留足呼吸净空
            float rotHalfH = (box[0] * 0.0698f + box[1] * 0.9976f) * 0.5f;
            float gap = Math.max(7.5f, 9.5f * unit);
            float rawModeY = cy - rotHalfH - gap - 8.0f * modeScale
                    - (1.0f - TransitionFx.easeOutCubic(modeIn)) * 3.0f;
            float modeY = TicketArt.snap(Math.max(bandBottom + 4.5f, rawModeY));
            Component labelled = Component.translatable("gameend.habitrain_core.ticket.mode", mode);
            TicketArt.drawCentered(g, this.font, TicketArt.fit(this.font, labelled, maxWidth / modeScale), cx, modeY,
                    modeScale, TicketArt.fade(0xFFD6C9B0, modeIn * 0.92f));
        }
        float slam = TransitionFx.clamp01((elapsed - STAMP_AT) / (float) STAMP_SLAM_MILLIS);
        if (slam <= 0.0f) {
            return;
        }
        float sc = this.reducedMotion ? 1.0f : TicketArt.stampSpringScale(slam, 1.24f);
        int ink = TransitionFx.mixRgb(this.winColor(), IVORY, 0.08f);
        float stampAlpha = smoothstep(0, .63f, slam);
        boolean bloodyVerdict = usesBloodDrips(this.winStatusName, this.customWinnerId, this.customWinnerColor);
        int underGilt = bloodyVerdict ? 0xFFD49B42 : 0xFF8C621E;
        TicketArt.stamp(g, this.font, cx + 0.85f, cy + 0.95f, winText, sub, textScale, sc, -4.0f, underGilt,
                stampAlpha * 0.44f, p.paperTop(), 31);
        TicketArt.stamp(g, this.font, cx, cy, winText, sub, textScale, sc, -4.0f, ink,
                stampAlpha, p.paperTop(), 31);
        if (!this.reducedMotion) {
            long impactAt = STAMP_AT + (long) (STAMP_SLAM_MILLIS * 0.58f);
            TicketArt.inkSplash(g, cx, cy, box[0], box[1], -4.0f, ink, (elapsed - impactAt) / 460.0f, 57);
            if (usesBloodDrips(this.winStatusName, this.customWinnerId, this.customWinnerColor)) {
                TicketArt.stampDrips(g, cx, cy, box[0], box[1], -4.0f, (large ? 24.0f : 13.5f) * unit, ink,
                        (elapsed - DRIP_AT) / (float) DRIP_MILLIS, 31);
            } else {
                TicketArt.stampGiltSheen(g, cx, cy, box[0], box[1], -4.0f,
                        (elapsed - (STAMP_AT + STAMP_SLAM_MILLIS)) / 2_400.0f, 31);
            }
        }
    }

    /** 判定胜方是否属于暗黑/击杀系阵营（触发有机渗墨与滴落音效）；乘客/时间/恋人/赌徒/记录员等返回 false（使用烫金箔扫光）。 */
    static boolean usesBloodDrips(String winStatusName, String customWinnerId, int customWinnerColor) {
        if (winStatusName == null) {
            return false;
        }
        return switch (winStatusName) {
            case "KILLERS", "LOOSE_END", "NIAN_SHOU" -> true;
            case "CUSTOM", "CUSTOM_COMPONENT" -> {
                String id = customWinnerId == null ? "" : customWinnerId.toLowerCase(Locale.ROOT);
                if (id.contains("killer") || id.contains("murder") || id.contains("blood")
                        || id.contains("nian") || id.contains("loose") || id.contains("wolf")
                        || id.contains("assassin") || id.contains("butcher") || id.contains("executioner")
                        || id.contains("zombie") || id.contains("infected")) {
                    yield true;
                }
                if (customWinnerColor != 0) {
                    int r = (customWinnerColor >> 16) & 0xFF;
                    int gr = (customWinnerColor >> 8) & 0xFF;
                    int bl = customWinnerColor & 0xFF;
                    yield r >= 165 && gr < 115 && r > gr * 1.85f && r > bl * 1.75f;
                }
                yield false;
            }
            default -> false;
        };
    }

    // ==================== MVP ====================

    /** 有 MVP 时左侧 Art Deco 切角肖像龛几何（票面局部坐标），与右侧 60% 信息区组成 4:6 黄金分栏。 */
    record PortraitNiche(float x, float y, float w, float h, float cut) {
        static PortraitNiche of(TicketArt.Shape s) {
            float b = s.band();
            float in = s.inset();
            float left = in + 10.0f;
            float span = Math.max(60.0f, s.bodyRight() - 8.0f - left);
            float x0 = in + 6.0f;
            float x1 = left + span * 0.405f;
            float y0 = b + 6.0f;
            float y1 = s.h() - in - 6.0f;
            float w = Math.max(24.0f, x1 - x0);
            float h = Math.max(32.0f, y1 - y0);
            float cut = Mth.clamp(Math.min(w, h) * 0.045f, 3.0f, 5.5f);
            return new PortraitNiche(x0, y0, w, h, cut);
        }

        float centerX() {
            return x + w * 0.5f;
        }
    }

    /**
     * 人影裁剪与模型定位（票面局部坐标）：严丝合缝贴合 {@link PortraitNiche} 内框，
     * 模型居中于肖像龛并按龛体宽高自适应缩放，避免头顶或外展持械手臂被裁切。
     */
    record GhostFrame(float x0, float y0, float x1, float y1, float figureX, float feetY, float modelScale) {
        static GhostFrame of(TicketArt.Shape s) {
            PortraitNiche niche = PortraitNiche.of(s);
            float pad = 1.5f;
            float x0 = niche.x() + pad;
            float y0 = niche.y() + pad;
            float x1 = niche.x() + niche.w() - pad;
            float y1 = niche.y() + niche.h() - pad;
            // 右微移 1.5% 抵消左侧外展持械手臂，使整个人像外包络在肖像龛内左右视觉居中且不触及右侧羽化带
            float figureX = niche.x() + niche.w() * 0.515f;
            float modelScale = Math.min(niche.h() * 0.49f, niche.w() * 0.64f);
            float feetY = niche.y() + niche.h() * 1.14f;
            return new GhostFrame(x0, y0, x1, y1, figureX, feetY, modelScale);
        }
    }

    private float portraitNicheAlpha(long elapsed) {
        if (this.lightTransition) {
            return LightMotion.enter(elapsed - (STAMP_AT + 120L), 340.0f);
        }
        return TransitionFx.easeOutCubic((elapsed - (STAMP_AT + 200L)) / 480.0f);
    }

    /** 左侧切角肖像龛底衬：人像浮现前提供深海暗蓝舞台背底与极淡档案暗纹，消除空白死角。 */
    private void renderPortraitNicheBackdrop(GuiGraphics g, TicketArt.Shape s, float unit, long elapsed, long mvpElapsed) {
        float nicheIn = this.portraitNicheAlpha(elapsed);
        if (nicheIn <= 0.01f) {
            return;
        }
        PortraitNiche n = PortraitNiche.of(s);
        float pool = TransitionFx.easeInOutCubic((mvpElapsed - FIGURE_AT + 500L) / 1_600.0f);
        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, n.x(), n.y(), n.w(), n.h(), n.cut(),
                RailArt.a(0xFF0A1226, 0.44f * nicheIn),
                RailArt.a(0xFF050916, 0.64f * nicheIn));
        // 人像墨晕未漫开前的极淡暗金几何中轴与菱形底纹，随墨晕自然淡出退入后景
        float crestAlpha = nicheIn * (1.0f - pool * 0.85f);
        if (crestAlpha > 0.02f) {
            float cx = n.centerX();
            float cy = n.y() + n.h() * 0.44f;
            float rad = Math.min(n.w(), n.h()) * 0.17f;
            int lineCol = RailArt.a(GOLD, 0.14f * crestAlpha);
            int clearCol = RailArt.a(GOLD, 0.0f);
            geo.line(cx, n.y() + 14.0f, cx, cy - rad - 4.0f, 0.45f, clearCol, lineCol);
            geo.line(cx, cy + rad + 4.0f, cx, n.y() + n.h() - 20.0f, 0.45f, lineCol, clearCol);
            // 空心细菱形轮廓
            geo.line(cx, cy - rad, cx + rad * 0.72f, cy, 0.5f, lineCol);
            geo.line(cx + rad * 0.72f, cy, cx, cy + rad, 0.5f, lineCol);
            geo.line(cx, cy + rad, cx - rad * 0.72f, cy, 0.5f, lineCol);
            geo.line(cx - rad * 0.72f, cy, cx, cy - rad, 0.5f, lineCol);
            geo.diamond(cx, cy, 2.0f * unit, 2.0f * unit, RailArt.a(GOLD_BRIGHT, 0.22f * crestAlpha));
        }
        geo.end();
    }

    /** 左侧切角肖像龛前景画框：古董黄铜斜接细框 + 四角短角标与小菱形 + 底部宽字距水印底座。 */
    private void renderPortraitNicheFrame(GuiGraphics g, TicketArt.Shape s, float unit, long elapsed, long mvpElapsed) {
        float nicheIn = this.portraitNicheAlpha(elapsed);
        if (nicheIn <= 0.01f) {
            return;
        }
        PortraitNiche n = PortraitNiche.of(s);
        float light = this.reducedMotion ? 0.0f : cadenceLight(elapsed, mvpElapsed, false);
        float frameAlpha = (0.38f + 0.14f * light) * nicheIn;
        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferRing(geo, n.x(), n.y(), n.w(), n.h(), n.cut(), 0.55f,
                RailArt.a(GOLD_BRIGHT, frameAlpha),
                RailArt.a(GOLD_DARK, frameAlpha * 0.85f));
        // 四角短角标与小菱形
        float cornerInset = n.cut() + 2.4f;
        float tickLen = Math.min(6.5f * unit, Math.min(n.w(), n.h()) * 0.11f);
        int cornerCol = RailArt.a(GOLD, (0.42f + 0.14f * light) * nicheIn);
        int gemCol = RailArt.a(GOLD_BRIGHT, (0.56f + 0.18f * light) * nicheIn);
        float x0 = n.x();
        float y0 = n.y();
        float x1 = n.x() + n.w();
        float y1 = n.y() + n.h();
        // 左上 / 右上 / 左下 / 右下短角标
        geo.line(x0 + cornerInset, y0 + 2.0f, x0 + cornerInset + tickLen, y0 + 2.0f, 0.5f, cornerCol);
        geo.line(x0 + 2.0f, y0 + cornerInset, x0 + 2.0f, y0 + cornerInset + tickLen, 0.5f, cornerCol);
        geo.line(x1 - cornerInset - tickLen, y0 + 2.0f, x1 - cornerInset, y0 + 2.0f, 0.5f, cornerCol);
        geo.line(x1 - 2.0f, y0 + cornerInset, x1 - 2.0f, y0 + cornerInset + tickLen, 0.5f, cornerCol);
        geo.line(x0 + cornerInset, y1 - 2.0f, x0 + cornerInset + tickLen, y1 - 2.0f, 0.5f, cornerCol);
        geo.line(x0 + 2.0f, y1 - cornerInset - tickLen, x0 + 2.0f, y1 - cornerInset, 0.5f, cornerCol);
        geo.line(x1 - cornerInset - tickLen, y1 - 2.0f, x1 - cornerInset, y1 - 2.0f, 0.5f, cornerCol);
        geo.line(x1 - 2.0f, y1 - cornerInset - tickLen, x1 - 2.0f, y1 - cornerInset, 0.5f, cornerCol);
        float midCut = n.cut() * 0.5f;
        float gemR = 1.15f;
        geo.diamond(x0 + midCut, y0 + midCut, gemR, gemR, gemCol);
        geo.diamond(x1 - midCut, y0 + midCut, gemR, gemR, gemCol);
        geo.diamond(x0 + midCut, y1 - midCut, gemR, gemR, gemCol);
        geo.diamond(x1 - midCut, y1 - midCut, gemR, gemR, gemCol);

        // 底部前景水印底座两侧极细横线
        String tag = "MVP ARCHIVE";
        float tagScale = TicketArt.crispAscii(Math.max(0.38f, 0.38f * unit));
        float tagW = TransitionFx.trackedWidth(this.font, tag, 1.3f) * tagScale;
        float tagY = TicketArt.snap(y1 - 5.0f - 8.0f * tagScale);
        float tagMidY = tagY + 4.0f * tagScale;
        float wingMinX = x0 + n.cut() + 5.0f;
        float wingMaxX = x1 - n.cut() - 5.0f;
        float leftWingEnd = n.centerX() - tagW * 0.5f - 4.0f;
        float rightWingStart = n.centerX() + tagW * 0.5f + 4.0f;
        int wingInner = RailArt.a(GOLD, 0.28f * nicheIn);
        int wingOuter = RailArt.a(GOLD, 0.04f * nicheIn);
        if (leftWingEnd - wingMinX >= 4.0f) {
            geo.line(Math.max(wingMinX, leftWingEnd - 14.0f * unit), tagMidY, leftWingEnd, tagMidY, 0.45f, wingOuter, wingInner);
        }
        if (wingMaxX - rightWingStart >= 4.0f) {
            geo.line(rightWingStart, tagMidY, Math.min(wingMaxX, rightWingStart + 14.0f * unit), tagMidY, 0.45f, wingInner, wingOuter);
        }
        geo.end();

        if (tagW <= n.w() - 12.0f) {
            TransitionFx.drawTracked(g, this.font, tag, n.centerX(), tagY, tagScale, 1.3f,
                    TicketArt.fade(GOLD, 0.42f * nicheIn), 1.0f, 0.0f);
        }
    }

    /** 右上是胜方印章，中段是细黄铜分隔横线，右下是逐行打出的 MVP 数据；左侧是切角肖像龛与人影。 */
    private void renderMvpLayout(GuiGraphics g, TicketArt.Shape s, TicketArt.Palette p, float left, float right,
                                 float unit, long elapsed, long mvpElapsed) {
        float b = s.band();
        float in = s.inset();
        float span = right - left;
        float area = s.h() - in - b;
        float colX = TicketArt.snap(left + span * 0.44f);
        float colW = Math.max(72.0f, right - colX);
        float colCx = colX + colW * 0.5f;

        this.renderWinBlock(g, p, b, colCx, b + area * 0.285f, colW, unit, elapsed, false);

        // 胜负裁决与 MVP 战绩之间的细黄铜分隔横线（两端渐变透明 + 中央小菱形）
        float divIn = this.lightTransition
                ? LightMotion.enter(elapsed - DETAILS_AT, 340.0f)
                : TransitionFx.easeOutCubic((elapsed - DETAILS_AT) / 420.0f);
        float dividerY = TicketArt.snap(b + area * 0.495f);
        if (divIn > 0.02f) {
            GuiGeo div = GuiGeo.begin(g);
            int midCol = RailArt.a(GOLD, 0.56f * divIn);
            int endCol = RailArt.a(GOLD_DARK, 0.06f * divIn);
            div.line(colX, dividerY, colCx - 5.0f, dividerY, 0.55f, endCol, midCol);
            div.line(colCx + 5.0f, dividerY, right, dividerY, 0.55f, midCol, endCol);
            div.diamond(colCx, dividerY, 1.8f, 1.3f, RailArt.a(GOLD_BRIGHT, 0.76f * divIn));
            div.end();
        }

        if (mvpElapsed < 0L) {
            return;
        }
        GameEndTransitionPayload.MvpPlayer entry = this.mvpPlayers.get(0);
        String key = "gameend.habitrain_core.mvp.solo";
        float labelScale = TicketArt.crisp(0.75f * unit);
        float nameScale = TicketArt.crisp(1.5f * unit);
        float statScale = TicketArt.crisp(0.75f * unit);
        float scoreScale = TicketArt.crisp(1.25f * unit);
        Component label = Component.translatable(key).withStyle(ChatFormatting.BOLD);
        String name = entry.playerName().isBlank() ? "Player" : entry.playerName();
        Component nameText = TicketArt.fit(this.font, Component.literal(name).withStyle(ChatFormatting.BOLD), colW / nameScale);
        Component statsRaw = Component.translatable("gameend.habitrain_core.mvp.stats",
                entry.kills(), entry.survivalSeconds(), entry.itemUses());
        Component score = TicketArt.fit(this.font,
                Component.translatable("gameend.habitrain_core.mvp.score", entry.score()).withStyle(ChatFormatting.BOLD),
                (colW - 4.0f) / scoreScale);

        float y = TicketArt.snap(b + area * 0.545f);
        float nameY = TicketArt.snap(y + 8.0f * labelScale + 4.5f);
        float statsBarY = TicketArt.snap(nameY + 8.0f * nameScale + 5.5f);
        float statsBarH = 8.0f * statScale + 6.0f;
        float scoreY = TicketArt.snap(statsBarY + statsBarH + 6.5f);

        long labelDone = this.typeLine(g, label, colX, y, labelScale, GOLD_BRIGHT, mvpElapsed, 0L, 45L, 260L, false);
        float subIn = TransitionFx.clamp01((mvpElapsed - labelDone) / 300.0f);
        String mvpSub = OptionVoteTexts.subtitle(key);
        float mvpSubX = colX + this.font.width(label) * labelScale + 5.0f;
        if (subIn > 0.0f && !mvpSub.isBlank()
                && mvpSubX + TicketArt.subWidth(this.font, mvpSub, 0.5f * unit) <= right) {
            TicketArt.drawSub(g, this.font, mvpSub, mvpSubX,
                    y, labelScale, 0.5f * unit, TicketArt.fade(GOLD, subIn * 0.8f));
        }
        long nameDone = this.typeLine(g, nameText, colX, nameY, nameScale, IVORY, mvpElapsed, labelDone + 140L, 60L, 720L, false);
        long statsDone = this.typeStatsTriColumn(g, statsRaw, colX, statsBarY, colW, statsBarH, statScale,
                p.inkSoft(), mvpElapsed, nameDone + 140L, 22L, 700L);
        this.typeLine(g, score, colX, scoreY, scoreScale, GOLD, mvpElapsed, statsDone + 140L, 45L, 420L, true);
    }

    /** 将 {@code "击杀 X · 存活 Y秒 · 道具 Z"} 类三段战绩拆分为 3 个独立栏位文本；不符合三段格式则返回 {@code null}。 */
    static String[] splitMvpStatsSegments(@org.jetbrains.annotations.Nullable String formattedStats) {
        if (formattedStats == null || formattedStats.isBlank()) {
            return null;
        }
        String[] raw = formattedStats.split("\\s*·\\s*");
        if (raw.length != 3) {
            return null;
        }
        String[] cleaned = new String[3];
        for (int i = 0; i < 3; i++) {
            cleaned[i] = raw[i].trim();
            if (cleaned[i].isEmpty()) {
                return null;
            }
        }
        return cleaned;
    }

    /**
     * 票据三栏战绩渲染：底条 + 两条细黄铜竖向分隔线 + 等宽数字三栏居中排版；
     * 保留正常模式逐字打字机 + 光标，F6 模式整行柔和淡入，窄屏或非常规文案自动回退到单行 {@link #typeLine}。
     */
    private long typeStatsTriColumn(GuiGraphics g, Component statsRaw, float x, float barY, float colW, float barH,
                                    float scale, int textColor, long now, long start, long perChar, long maxMillis) {
        String[] segments = splitMvpStatsSegments(statsRaw.getString());
        net.minecraft.network.chat.Style style = statsRaw.getStyle();
        if (segments == null) {
            Component fitted = TicketArt.fit(this.font, statsRaw, (colW - 4.0f) / scale);
            return this.typeLine(g, fitted, x, TicketArt.snap(barY + 3.0f), scale, textColor,
                    now, start, perChar, maxMillis, true);
        }
        float[] segW = new float[3];
        int[] segCp = new int[3];
        int totalCp = 0;
        float minTotal = 0.0f;
        float cellPad = 3.5f;
        for (int i = 0; i < 3; i++) {
            segW[i] = measureTabularScaledWidth(this.font, segments[i], style, scale);
            segCp[i] = segments[i].codePointCount(0, segments[i].length());
            totalCp += segCp[i];
            minTotal += segW[i] + cellPad * 2.0f;
        }
        if (minTotal > colW || totalCp == 0) {
            Component fitted = TicketArt.fit(this.font, statsRaw, (colW - 4.0f) / scale);
            return this.typeLine(g, fitted, x, TicketArt.snap(barY + 3.0f), scale, textColor,
                    now, start, perChar, maxMillis, true);
        }
        long duration = lightTransition ? 340L : Math.min(maxMillis, perChar * totalCp);
        long end = start + duration;
        if (now < start) {
            return end;
        }
        int shown = (this.reducedMotion || now >= end)
                ? totalCp
                : (int) Math.min(totalCp, totalCp * (now - start) / Math.max(1L, duration) + 1);
        this.typedChars += shown;

        float barIn = lightTransition
                ? LightMotion.enter(now - start, duration)
                : TransitionFx.easeOutCubic((now - start) / 260.0f);
        float extraPerCell = (colW - minTotal) / 3.0f;
        float[] cellW = new float[3];
        for (int i = 0; i < 3; i++) {
            cellW[i] = segW[i] + cellPad * 2.0f + extraPerCell;
        }

        // 票据三栏底条 + 顶底极细暗金线 + 两道细黄铜竖向分隔线
        GuiGeo bar = GuiGeo.begin(g);
        bar.rectV(x, barY, x + colW, barY + barH,
                RailArt.a(0xFF0A1124, 0.44f * barIn),
                RailArt.a(0xFF070C1B, 0.56f * barIn));
        int borderCol = RailArt.a(GOLD_DARK, 0.34f * barIn);
        bar.line(x, barY, x + colW, barY, 0.45f, borderCol);
        bar.line(x, barY + barH, x + colW, barY + barH, 0.45f, borderCol);
        int sepCol = RailArt.a(GOLD, 0.38f * barIn);
        float div1 = TicketArt.snap(x + cellW[0]);
        float div2 = TicketArt.snap(x + cellW[0] + cellW[1]);
        bar.line(div1, barY + 2.2f, div1, barY + barH - 2.2f, 0.5f, sepCol);
        bar.line(div2, barY + 2.2f, div2, barY + barH - 2.2f, 0.5f, sepCol);
        bar.end();

        int drawColor = textColor;
        if (lightTransition) {
            drawColor = TicketArt.fade(textColor, barIn);
            if (!NocturnalMotion.isSafeTextAlpha(drawColor)) {
                return end;
            }
        }
        float textY = TicketArt.snap(barY + 3.0f);
        int remaining = shown;
        float cellX = x;
        float caretX = x;
        for (int i = 0; i < 3; i++) {
            int take = Math.min(remaining, segCp[i]);
            float textX = TicketArt.snap(cellX + (cellW[i] - segW[i]) * 0.5f);
            if (take > 0) {
                String sub = segments[i].substring(0, segments[i].offsetByCodePoints(0, take));
                float renderedW = drawTabularScaledText(g, this.font, sub, style, textX, textY, scale, drawColor);
                caretX = textX + renderedW + scale;
            }
            remaining -= take;
            cellX += cellW[i];
        }
        boolean cursor = !this.reducedMotion
                && (now < end || (now < end + 520L && ((now - end) / 130L & 1L) == 1L));
        if (cursor) {
            GuiGeo caret = GuiGeo.begin(g);
            caret.rect(caretX, textY, caretX + Math.max(1.0f, 0.9f * scale), textY + 8.0f * scale, RailArt.a(drawColor, 0.85f));
            caret.end();
        }
        return end;
    }

    static float measureTabularScaledWidth(Font font, String plain, net.minecraft.network.chat.Style style, float scale) {
        if (plain == null || plain.isEmpty()) {
            return 0.0f;
        }
        int digitCell = Math.max(6, font.width(Component.literal("8").withStyle(style)));
        float cursorX = 0.0f;
        int idx = 0;
        int len = plain.length();
        while (idx < len) {
            char ch = plain.charAt(idx);
            if (ch >= '0' && ch <= '9') {
                cursorX += digitCell;
                idx++;
            } else {
                int runStart = idx;
                while (idx < len) {
                    char c2 = plain.charAt(idx);
                    if (c2 >= '0' && c2 <= '9') {
                        break;
                    }
                    idx++;
                }
                Component chunk = Component.literal(plain.substring(runStart, idx)).withStyle(style);
                cursorX += font.width(chunk);
            }
        }
        return cursorX * scale;
    }

    /**
     * 打字机：从 start 起逐字打出，返回这一行打完的时刻；正在打的行尾跟着光标，打完后再闪两下熄掉。
     * {@code tabularDigits == true} 时对 ASCII 数字使用等宽字格对齐，确保 MVP 战绩与总分数字严整列对齐。
     */
    private long typeLine(GuiGraphics g, Component text, float x, float y, float scale, int color, long now,
                          long start, long perChar, long maxMillis, boolean tabularDigits) {
        String plain = text.getString();
        int total = plain.codePointCount(0, plain.length());
        // F6 reveals whole lines. Long names should not add a silent typewriter delay.
        long duration = lightTransition ? 340L : Math.min(maxMillis, perChar * total);
        long end = start + duration;
        if (now < start || total == 0) {
            return end;
        }
        int shown = (this.reducedMotion || now >= end)
                ? total
                : (int) Math.min(total, total * (now - start) / Math.max(1L, duration) + 1);
        this.typedChars += shown;
        if (lightTransition) {
            color = TicketArt.fade(color, LightMotion.enter(now - start, duration));
            if (!NocturnalMotion.isSafeTextAlpha(color)) return end;
        }
        String shownStr = plain.substring(0, plain.offsetByCodePoints(0, shown));
        float renderedW;
        if (tabularDigits) {
            renderedW = drawTabularScaledText(g, this.font, shownStr, text.getStyle(), x, y, scale, color);
        } else {
            Component part = Component.literal(shownStr).withStyle(text.getStyle());
            TicketArt.drawScaled(g, this.font, part, x, y, scale, color);
            renderedW = this.font.width(part) * scale;
        }
        boolean cursor = !this.reducedMotion
                && (now < end || (now < end + 520L && ((now - end) / 130L & 1L) == 1L));
        if (cursor) {
            float cx = x + renderedW + scale;
            GuiGeo caret = GuiGeo.begin(g);
            caret.rect(cx, y, cx + Math.max(1.0f, 0.9f * scale), y + 8.0f * scale, RailArt.a(color, 0.85f));
            caret.end();
        }
        return end;
    }

    static float drawTabularScaledText(GuiGraphics g, Font font, String plain, net.minecraft.network.chat.Style style,
                                       float x, float y, float scale, int color) {
        if (plain == null || plain.isEmpty() || !NocturnalMotion.isSafeTextAlpha(color)) {
            return 0.0f;
        }
        int digitCell = Math.max(6, font.width(Component.literal("8").withStyle(style)));
        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0.0f);
            g.pose().scale(scale, scale, 1.0f);
            float cursorX = 0.0f;
            int idx = 0;
            int len = plain.length();
            while (idx < len) {
                char ch = plain.charAt(idx);
                if (ch >= '0' && ch <= '9') {
                    Component digitComp = Component.literal(String.valueOf(ch)).withStyle(style);
                    int dw = font.width(digitComp);
                    int dx = Math.round(cursorX + (digitCell - dw) * 0.5f);
                    g.drawString(font, digitComp, dx, 0, color, false);
                    cursorX += digitCell;
                    idx++;
                } else {
                    int runStart = idx;
                    while (idx < len) {
                        char c2 = plain.charAt(idx);
                        if (c2 >= '0' && c2 <= '9') {
                            break;
                        }
                        idx++;
                    }
                    Component chunk = Component.literal(plain.substring(runStart, idx)).withStyle(style);
                    g.drawString(font, chunk, Math.round(cursorX), 0, color, false);
                    cursorX += font.width(chunk);
                }
            }
            return cursorX * scale;
        } finally {
            g.pose().popPose();
        }
    }

    /**
     * 左侧肖像龛内部：黑暗先像墨一样从底部漫开，人影从黑暗里浮上来，以半透明底纹合成进龛内。
     * 人像本身在 {@link #renderGhostCanvas} 里画进人像画布。
     */
    private void renderFigureLayer(GuiGraphics g, TicketArt.Shape s, long mvpElapsed) {
        float pool = TransitionFx.easeInOutCubic((mvpElapsed - FIGURE_AT + 500L) / 1_600.0f);
        if (pool <= 0.0f) {
            return;
        }
        PortraitNiche n = PortraitNiche.of(s);
        g.enableScissor(Math.round(this.ticketX + n.x() + 1.0f), Math.round(this.ticketY + n.y() + 1.0f),
                Math.round(this.ticketX + n.x() + n.w() - 1.0f), Math.round(this.ticketY + n.y() + n.h() - 1.0f));
        try {
            GuiGeo dark = GuiGeo.begin(g);
            dark.disc(n.centerX(), n.y() + n.h(), n.w() * 1.15f * (0.4f + 0.6f * pool),
                    n.h() * 1.18f * (0.4f + 0.6f * pool),
                    RailArt.a(VOID, 0.94f * pool), RailArt.a(VOID, 0.0f));
            dark.end();
        } finally {
            g.disableScissor();
        }
        if (!this.ghostReady) {
            return;
        }
        GhostFrame f = GhostFrame.of(s);
        float u0 = PaperCanvas.u(this.ticketX + f.x0());
        float v0 = PaperCanvas.v(this.ticketY + f.y0());
        float u1 = PaperCanvas.u(this.ticketX + f.x1());
        float v1 = PaperCanvas.v(this.ticketY + f.y1());
        float rise = TransitionFx.clamp01((mvpElapsed - FIGURE_AT) / (float) FIGURE_RISE_MILLIS);
        float reveal = smoothstep(0, 1, rise);
        float settle = TransitionFx.easeOutCubic((mvpElapsed - REVEALED_AT) / (float) REVEAL_EASE_MILLIS);
        ShaderInstance shader = TicketShaders.ghost();
        float alpha = 1.0f;
        if (shader != null) {
            Window window = Minecraft.getInstance().getWindow();
            int rim = TransitionFx.mixRgb(GOLD_BRIGHT, this.winColor(), 0.28f);
            shader.safeGetUniform("GhostRect").set(u0, v0, u1, v1);
            shader.safeGetUniform("TexelSize").set(1.0f / Math.max(1, window.getWidth()), 1.0f / Math.max(1, window.getHeight()));
            shader.safeGetUniform("Reveal").set(this.reducedMotion ? 1.0f : reveal);
            if (this.reducedMotion) alpha = reveal;
            float baseDevelop = 0.32f + 0.42f * rise;
            shader.safeGetUniform("Develop").set(Mth.lerp(settle, baseDevelop, 1.0f));
            shader.safeGetUniform("Gleam").set(this.reducedMotion ? 0.0f : chordGlow(mvpElapsed - REVEALED_AT));
            shader.safeGetUniform("Time").set(this.reducedMotion ? 0.0f : (mvpElapsed / 1000.0f));
            shader.safeGetUniform("Tint").set(1.0f, 0.94f, 0.82f, 0.32f);
            shader.safeGetUniform("Rim").set(((rim >> 16) & 0xFF) / 255.0f, ((rim >> 8) & 0xFF) / 255.0f,
                    (rim & 0xFF) / 255.0f, Mth.lerp(settle, 1.1f, 0.55f));
        } else {
            alpha = 0.7f * reveal;
        }
        PaperCanvas.blit(g, this.ghostCanvas.textureId(), shader, f.x0(), f.y0(), f.x1(), f.y1(), u0, v0, u1, v1, alpha);
    }

    /**
     * 把 MVP 人像画进人像画布（与票面同一坐标系）：固定姿势，自下而上缓缓升起；
     * 显形后人影平滑地向镜头靠近一点。画布就绪后 {@link #ghostReady} 为 true。
     */
    private void renderGhostCanvas(GuiGraphics g, TicketArt.Shape s, long mvpElapsed) {
        if (this.mvpPlayers.isEmpty() || mvpElapsed < FIGURE_AT) {
            this.ghostReady = false;
            this.ghostSettled = false;
            return;
        }
        GameEndTransitionPayload.MvpPlayer entry = this.mvpPlayers.get(0);
        AbstractClientPlayer player = this.previewPlayer(entry.playerId(), entry.playerName());
        if (player == null) {
            this.ghostReady = false;
            this.ghostSettled = false;
            return;
        }
        GhostFrame frame = GhostFrame.of(s);
        float area = s.h() - s.inset() - s.band();
        float rise = this.reducedMotion ? 1.0f
                : TransitionFx.easeOutCubic((mvpElapsed - FIGURE_AT) / (float) FIGURE_RISE_MILLIS);
        float closer = this.reducedMotion ? 1.0f
                : TransitionFx.easeOutCubic((mvpElapsed - REVEALED_AT) / (float) REVEAL_EASE_MILLIS);
        Window window = Minecraft.getInstance().getWindow();
        int fbW = window.getWidth();
        int fbH = window.getHeight();
        ItemStack weapon = this.victoryWeapon(entry.roleType());
        MvpStillPose.apply(player, !weapon.isEmpty());
        boolean settled = rise >= 1.0f && closer >= 1.0f;
        if (settled && this.ghostReady && this.ghostSettled
                && this.ghostCanvas.textureId() != 0
                && this.lastGhostFbW == fbW && this.lastGhostFbH == fbH
                && this.lastGhostTicketX == this.ticketX && this.lastGhostTicketY == this.ticketY
                && this.lastGhostWidth == s.w() && this.lastGhostHeight == s.h()
                && this.lastGhostRoleType == entry.roleType()
                && java.util.Objects.equals(this.lastGhostPlayerId, entry.playerId())) {
            return;
        }
        float scale = frame.modelScale() * (1.0f + 0.035f * closer);
        float feetY = frame.feetY() + (1.0f - rise) * area * 0.3f + closer * area * 0.021f;
        this.ghostReady = false;
        this.ghostCanvas.begin(g);
        try {
            g.pose().pushPose();
            try {
                g.pose().translate(this.ticketX, this.ticketY, 0.0f);
                this.drawModel(g, player, frame.figureX(), feetY, scale, weapon);
            } finally {
                g.pose().popPose();
            }
        } finally {
            this.ghostCanvas.end(g);
        }
        this.ghostReady = true;
        this.ghostSettled = settled;
        this.lastGhostFbW = fbW;
        this.lastGhostFbH = fbH;
        this.lastGhostTicketX = this.ticketX;
        this.lastGhostTicketY = this.ticketY;
        this.lastGhostWidth = s.w();
        this.lastGhostHeight = s.h();
        this.lastGhostPlayerId = entry.playerId();
        this.lastGhostRoleType = entry.roleType();
    }

    /**
     * 人物模型绘制：原版 {@code renderEntityInInventoryFollowsMouse} 自带的裁剪不适用于离屏画布，
     * 因此直接调用底层渲染并自己设置朝向。身体侧过一点，头由 {@link MvpStillPose} 转回来正对镜头。
     */
    private void drawModel(GuiGraphics g, AbstractClientPlayer player, float centerX, float feetY, float scale,

                           ItemStack held) {

        if (player == null || scale < 2.0f) {

            return;

        }

        ItemStack oldMain = player.getMainHandItem().copy();

        Pose oldPose = player.getPose();

        boolean oldInvisible = player.isInvisible();

        float oldBody = player.yBodyRot;

        float oldYRot = player.getYRot();

        float oldXRot = player.getXRot();

        float oldHeadO = player.yHeadRotO;

        float oldHead = player.yHeadRot;

        boolean pushed = false;

        try {

            player.setInvisible(false);

            player.setPose(Pose.STANDING);

            player.stopUsingItem();

            player.setItemSlot(EquipmentSlot.MAINHAND, held == null ? ItemStack.EMPTY : held.copy());

            player.walkAnimation.setSpeed(0.0f);

            float turn = MvpStillPose.BODY_TURN_DEGREES;

            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);

            Quaternionf camera = new Quaternionf().rotateX(-3.0f * Mth.DEG_TO_RAD);

            pose.mul(camera);

            player.yBodyRot = 180.0f + turn;

            player.setYRot(180.0f + turn);

            player.setXRot(0.0f);

            player.yHeadRot = player.getYRot();

            player.yHeadRotO = player.getYRot();

            float entityScale = player.getScale();

            float offset = player.getBbHeight() / 2.0f + 0.0625f * entityScale;

            float renderScale = scale / entityScale;

            g.pose().pushPose();

            pushed = true;

            g.pose().translate(0.0f, 0.0f, 150.0f);

            InventoryScreen.renderEntityInInventory(g, centerX, feetY - offset * renderScale, renderScale,

                    new Vector3f(0.0f, offset, 0.0f), pose, camera, player);

        } catch (Throwable ignored) {

            // 预览模型渲染失败不影响结算转场本身

        } finally {

            if (pushed) {

                g.pose().popPose();

            }

            player.stopUsingItem();

            player.setItemSlot(EquipmentSlot.MAINHAND, oldMain);

            player.setPose(oldPose);

            player.setInvisible(oldInvisible);

            player.yBodyRot = oldBody;

            player.setYRot(oldYRot);

            player.setXRot(oldXRot);

            player.yHeadRotO = oldHeadO;

            player.yHeadRot = oldHead;

        }

    }

    // ==================== 票根 ====================

    /** 票根纵向与居中几何（纯 JVM 可测），确保打孔、纪念章、标牌、暗金分隔线、编号与条码在各缩放下零重叠。 */
    record StubLayout(
            float left,
            float right,
            float stubSpan,
            float cx,
            float punchY,
            float punchR,
            float medalY,
            float medalR,
            float capY,
            float capScale,
            float honorY,
            float smallScale,
            float badgeBottomY,
            float dividerY,
            float serialY,
            float serialScale,
            float serialBottomY,
            float barcodeTopY,
            float barcodeH,
            float quiet
    ) {
        static StubLayout compute(TicketArt.Shape s, float unit, boolean hasMvp, double guiScale) {
            float b = s.band();
            float in = s.inset();
            float left = s.stubLeft() + 2.5f;
            float right = s.w() - in - 3.0f;
            float stubSpan = Math.max(12.0f, right - left);
            float cx = (left + right) * 0.5f;
            float area = Math.max(40.0f, s.h() - in - b);

            float punchY = stubPunchY(s, unit);
            float punchR = 3.2f * unit;
            float medalR = Math.min(stubSpan * 0.30f, area * 0.145f);
            float medalY = Math.max(b + area * 0.315f, punchY + punchR + medalR * 1.06f + 4.0f);

            float capScale = quantizeCrispForScale(0.68f * unit, guiScale);
            float smallScale = quantizeCrispForScale(0.5f * unit, guiScale);
            float serialScale = quantizeCrispForScale(0.75f * unit, guiScale);

            float capY = medalY + medalR * 1.06f + 3.5f;
            float honorY = capY + 8.0f * capScale + 2.5f;
            float badgeBottomY = hasMvp ? (honorY + 8.0f * smallScale) : (capY + 8.0f * capScale);

            float quiet = Math.max(3.5f, 3.5f * unit);
            float barcodeH = Math.max(7.5f, area * 0.105f);
            float barcodeTopY = s.h() - in - quiet - barcodeH;

            float serialBlockH = 8.0f * smallScale + 2.0f + 8.0f * serialScale;
            float maxSerialY = barcodeTopY - serialBlockH - Math.max(4.0f, 3.5f * unit);
            float minSerialY = badgeBottomY + Math.max(8.0f, 7.0f * unit);
            float serialY = Math.min(maxSerialY, Math.max(minSerialY, b + area * 0.70f));
            float serialBottomY = serialY + serialBlockH;
            float dividerY = (badgeBottomY + serialY) * 0.5f;
            return new StubLayout(
                    left, right, stubSpan, cx,
                    punchY, punchR, medalY, medalR,
                    capY, capScale, honorY, smallScale, badgeBottomY,
                    dividerY, serialY, serialScale, serialBottomY,
                    barcodeTopY, barcodeH, quiet);
        }
    }

    /** 票根：纪念票双语字样、多层高光黄铜纪念章 + 角色/终点标牌 + 暗金分隔线 + 唯一编号 + 留静区条码与下移真实打孔。 */
    private void renderStub(GuiGraphics g, TicketArt.Shape s, TicketArt.Palette p, float unit, long elapsed,
                            long mvpElapsed) {
        boolean hasMvp = !this.mvpPlayers.isEmpty();
        StubLayout st = StubLayout.compute(s, unit, hasMvp, TicketArt.safeGuiScale());
        float b = s.band();
        float in = s.inset();
        float stubSpan = st.stubSpan();
        float cx = st.cx();
        float small = st.smallScale();
        float bandText = TicketArt.crisp(0.75f * unit);
        String souvenirSub = OptionVoteTexts.subtitle("gameend.habitrain_core.ticket.souvenir");
        boolean showSouvenirSub = !souvenirSub.isBlank() && b >= 24.0f;
        float subScale = showSouvenirSub ? TicketArt.crispFor(souvenirSub, 0.38f * unit) : 0.0f;
        float headerBlockH = 8.0f * bandText + (showSouvenirSub ? 2.0f + 8.0f * subScale : 0.0f);
        float headerTop = TicketArt.snap((b - headerBlockH) / 2.0f + 0.5f);
        TicketArt.drawCentered(g, this.font, Component.translatable("gameend.habitrain_core.ticket.souvenir"), cx,
                headerTop, bandText, p.bandInk());
        if (showSouvenirSub) {
            TransitionFx.drawTracked(g, this.font, souvenirSub, cx, headerTop + 8.0f * bandText + 2.0f,
                    subScale, 1.0f, TicketArt.fade(p.bandInk(), 0.68f), 1.0f, 0.0f);
        }

        // 多层高光黄铜纪念章：下移避开打孔位，外圈珠边刻度 + 双层拉丝黄铜外圈 + 深海珐琅底 + 8 芒立体星徽
        float medalIn = this.lightTransition
                ? LightMotion.enter(elapsed - DETAILS_AT, 340.0f)
                : TransitionFx.easeOutCubic((elapsed - DETAILS_AT) / 500.0f);
        float r = st.medalR();
        float my = st.medalY();
        if (medalIn > 0.01f && r > 4.0f) {
            float mr = this.reducedMotion ? r : r * (0.90f + 0.10f * medalIn);
            int winCol = this.winColor();
            if (!this.reducedMotion) {
                GuiGeo halo = GuiGeo.glow(g);
                float light = cadenceLight(elapsed, mvpElapsed, false);
                halo.softGlow(cx, my, mr * 1.9f, mr * 1.9f, GOLD_BRIGHT, Math.round((18 + 70 * light) * medalIn));
                if (light > .01f) {
                    float ringR = mr * (1.10f + .12f * light);
                    halo.ring(cx, my, ringR - .85f, ringR, RailArt.a(GOLD_BRIGHT, .8f * light));
                    for (int side = -1; side <= 1; side += 2) {
                        halo.diamond(cx + side * ringR, my, 1.6f * unit, 3 * unit, RailArt.a(IVORY, light));
                    }
                }
                halo.end();
            }
            GuiGeo medal = GuiGeo.begin(g);
            // 外缘多层立体黄铜圈 + 顶部高光弧
            medal.disc(cx, my, mr * 1.06f, mr * 1.06f, RailArt.a(GOLD_DARK, medalIn * 0.9f), RailArt.a(0xFF3A2A12, medalIn));
            medal.disc(cx, my, mr, mr, RailArt.a(GOLD_BRIGHT, medalIn), RailArt.a(GOLD_DARK, medalIn));
            medal.arc(cx, my, mr * 0.88f, mr * 1.0f, 1.0f, -Mth.PI * 0.82f, -Mth.PI * 0.18f,
                    RailArt.a(0xFFFFF6D6, medalIn * 0.85f), RailArt.a(GOLD_BRIGHT, medalIn * 0.25f));
            // 深蓝珐琅内盘 + 双金细内环 + 12 颗黄铜刻度珠点
            medal.disc(cx, my, mr * 0.80f, mr * 0.80f, RailArt.a(0xFF1A274E, medalIn), RailArt.a(VOID, medalIn));
            medal.ring(cx, my, mr * 0.67f, mr * 0.72f, RailArt.a(GOLD, medalIn));
            medal.ring(cx, my, mr * 0.56f, mr * 0.59f, RailArt.a(GOLD_DARK, medalIn * 0.75f));
            for (int tick = 0; tick < 12; tick++) {
                float ang = tick * Mth.TWO_PI / 12.0f;
                float bx = cx + Mth.cos(ang) * mr * 0.90f;
                float by = my + Mth.sin(ang) * mr * 0.90f;
                float br = (tick % 3 == 0 ? 0.85f : 0.55f) * Math.max(0.8f, unit * 0.65f);
                medal.diamond(bx, by, br, br, RailArt.a(tick % 3 == 0 ? 0xFFFFF4D0 : GOLD_BRIGHT, medalIn * 0.9f));
            }
            medal.end();

            GuiGeo star = GuiGeo.glow(g);
            float sr = mr * 0.50f;
            float diag = sr * 0.34f;
            // 副斜芒 + 主十字芒 + 中心宝石亮芯
            star.quad(cx - diag, my - diag, RailArt.a(GOLD, medalIn * 0.75f),
                    cx - diag * 0.22f, my + diag * 0.22f, RailArt.a(GOLD_BRIGHT, medalIn * 0.85f),
                    cx + diag, my + diag, RailArt.a(GOLD, medalIn * 0.75f),
                    cx + diag * 0.22f, my - diag * 0.22f, RailArt.a(GOLD_BRIGHT, medalIn * 0.85f));
            star.quad(cx + diag, my - diag, RailArt.a(GOLD, medalIn * 0.75f),
                    cx - diag * 0.22f, my - diag * 0.22f, RailArt.a(GOLD_BRIGHT, medalIn * 0.85f),
                    cx - diag, my + diag, RailArt.a(GOLD, medalIn * 0.75f),
                    cx + diag * 0.22f, my + diag * 0.22f, RailArt.a(GOLD_BRIGHT, medalIn * 0.85f));
            star.diamond(cx, my, sr * 0.28f, sr, RailArt.a(winCol, medalIn));
            star.diamond(cx, my, sr, sr * 0.28f, RailArt.a(winCol, medalIn));
            star.diamond(cx, my, sr * 0.22f, sr * 0.22f, RailArt.a(IVORY, medalIn));
            star.end();

            // 票根标牌去重：MVP 模式下不再重复抄写主票面的 MVP + 分数，改为角色档案类型徽标 + 荣誉纪念章字样
            float capScale = st.capScale();
            float capY = TicketArt.snap(st.capY());
            if (hasMvp) {
                int roleType = this.mvpPlayers.get(0).roleType();
                Component roleBadge = roleBadgeLabel(roleType).copy().withStyle(ChatFormatting.BOLD);
                int badgeInk = TransitionFx.mixRgb(roleBadgeColor(roleType), GOLD_BRIGHT, 0.35f);
                TicketArt.drawCentered(g, this.font, TicketArt.fit(this.font, roleBadge, stubSpan / capScale),
                        cx, capY, capScale, TicketArt.fade(badgeInk, medalIn));
                Component honor = Component.translatable("gameend.habitrain_core.ticket.honor_seal");
                TicketArt.drawCentered(g, this.font, TicketArt.fit(this.font, honor, stubSpan / small),
                        cx, TicketArt.snap(st.honorY()), small, TicketArt.fade(p.inkSoft(), medalIn * 0.88f));
            } else {
                Component terminus = Component.translatable("gameend.habitrain_core.ticket.terminus").withStyle(ChatFormatting.BOLD);
                TicketArt.drawCentered(g, this.font, TicketArt.fit(this.font, terminus, stubSpan / capScale),
                        cx, capY, capScale, TicketArt.fade(GOLD_BRIGHT, medalIn));
            }

            // 角色标牌/荣誉章与 No. 编号之间的极细暗金分隔横线
            if (st.serialY() - st.badgeBottomY() >= 6.0f) {
                float divY = TicketArt.snap(st.dividerY());
                float halfW = Math.min(stubSpan * 0.38f, 24.0f * unit);
                GuiGeo stubDiv = GuiGeo.begin(g);
                int midCol = RailArt.a(GOLD, 0.44f * medalIn);
                int endCol = RailArt.a(GOLD_DARK, 0.05f * medalIn);
                stubDiv.line(cx - halfW, divY, cx - 3.5f, divY, 0.5f, endCol, midCol);
                stubDiv.line(cx + 3.5f, divY, cx + halfW, divY, 0.5f, midCol, endCol);
                stubDiv.diamond(cx, divY, 1.2f, 0.9f, RailArt.a(GOLD_BRIGHT, 0.62f * medalIn));
                stubDiv.end();
            }
        }

        float serialY = TicketArt.snap(st.serialY());
        TicketArt.drawCentered(g, this.font, Component.literal("No."), cx, serialY, small, p.inkSoft());
        TicketArt.drawCentered(g, this.font, Component.literal(String.format(Locale.ROOT, "%06d", this.serial))
                        .withStyle(ChatFormatting.BOLD), cx, TicketArt.snap(serialY + 8.0f * small + 2.0f),
                st.serialScale(), p.serial());

        // 条码四周确保 >= 3.5px 静区；打孔中心下移至 b + 7.5 * unit 彻底避开票头色缝，盖章前预印淡金虚线圈
        GuiGeo code = GuiGeo.begin(g);
        float quiet = st.quiet();
        float barLeft = s.stubLeft() + quiet;
        float barRight = s.w() - in - quiet;
        if (barRight - barLeft >= 10.0f) {
            TicketArt.barcode(code, barLeft, st.barcodeTopY(), barRight - barLeft, st.barcodeH(),
                    this.serial, TicketArt.fade(p.ink(), 0.88f));
        }
        float punchY = st.punchY();
        float punchR = st.punchR();
        boolean punched = !hasMvp ? elapsed >= DETAILS_AT + 300L : mvpElapsed >= REVEALED_AT;
        long punchSince = !hasMvp ? elapsed - DETAILS_AT - 300L : mvpElapsed - REVEALED_AT;
        if (!punched) {
            TicketArt.punchGuide(code, cx, punchY, punchR, TicketArt.fade(p.trim(), 0.42f));
        } else {
            float hole = this.reducedMotion ? 1.0f : TicketArt.punchRebound(punchSince / 150.0f);
            TicketArt.punchHole(code, cx, punchY, punchR * hole,
                    RailArt.a(VOID, 1.0f), TicketArt.fade(p.edge(), 0.95f), 0x58DFCFAF);
        }
        code.end();
    }

    private static Component roleBadgeLabel(int roleType) {
        String key = switch (roleType) {
            case GameEndTransitionPayload.ROLE_TYPE_KILLER -> "gameend.habitrain_core.stub.role_killer";
            case GameEndTransitionPayload.ROLE_TYPE_SHERIFF -> "gameend.habitrain_core.stub.role_sheriff";
            case GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_PRIMARY,
                    GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_SECONDARY -> "gameend.habitrain_core.stub.role_neutral";
            default -> "gameend.habitrain_core.stub.role_civilian";
        };
        return Component.translatable(key);
    }

    private static int roleBadgeColor(int roleType) {
        return switch (roleType) {
            case GameEndTransitionPayload.ROLE_TYPE_KILLER -> 0xFFF0545A;
            case GameEndTransitionPayload.ROLE_TYPE_SHERIFF -> 0xFF78B8FF;
            case GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_PRIMARY,
                    GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_SECONDARY -> 0xFFE6A44E;
            default -> 0xFFF2DEAA;
        };
    }

    // ==================== 文案 ====================

    /** 胜方副标题（另一种语言）：已知阵营取语言文件；自定义胜方用其 id 拼出。 */
    private String winSubtitle() {
        boolean custom = "CUSTOM".equals(this.winStatusName) || "CUSTOM_COMPONENT".equals(this.winStatusName);
        String id = custom
                ? this.customWinnerId.toLowerCase(Locale.ROOT)
                : ("TIME".equals(this.winStatusName) ? "time" : this.upstreamWinnerId());
        Language language = Language.getInstance();
        String key = WinnerIds.translationKey("gameend.habitrain_core.tag.", id);
        if (!id.isBlank() && language.has(key)) {
            return language.getOrDefault(key);
        }
        if (custom && !id.isBlank()) {
            return Component.translatable("gameend.habitrain_core.tag.custom",
                    id.replace('_', ' ').toUpperCase(Locale.ROOT)).getString();
        }
        return language.getOrDefault("gameend.habitrain_core.tag.unknown");
    }

    private String upstreamWinnerId() {
        return switch (this.winStatusName) {
            case "KILLERS" -> "killers";
            case "PASSENGERS", "TIME" -> "passengers";
            case "LOOSE_END" -> "loose_end";
            case "GAMBLER" -> "gambler";
            case "RECORDER" -> "recorder";
            case "NO_PLAYER" -> "noplayer";
            case "NONE" -> "none";
            case "NIAN_SHOU" -> "nianshou";
            case "LOVERS" -> "lovers";
            default -> "unknown";
        };
    }

    private Component winLine() {
        boolean customComponentWin = "CUSTOM_COMPONENT".equals(this.winStatusName);
        boolean customWin = "CUSTOM".equals(this.winStatusName) || customComponentWin;
        if (customComponentWin && !this.customTitleJson.isBlank()) {
            try {
                Minecraft client = Minecraft.getInstance();
                RegistryAccess access = (client != null && client.level != null)
                        ? client.level.registryAccess()
                        : RegistryAccess.EMPTY;
                if (!this.customTitleJson.equals(parsedTitleJson) || parsedTitleRegistry != access) {
                    parsedTitleJson = this.customTitleJson;
                    parsedTitleRegistry = access;
                    parsedCustomTitle = null;
                    parsedCustomTitle = Component.Serializer.fromJson(this.customTitleJson, (HolderLookup.Provider) access);
                }
                if (parsedCustomTitle != null && !parsedCustomTitle.getString().isBlank()) return parsedCustomTitle;
            } catch (RuntimeException failure) {
                com.habitrain.core.HabiTrainCore.LOGGER.warn("Invalid custom settlement title; using winner label", failure);
            }
        }
        if (customWin && !this.customWinnerId.isBlank()) {
            String winnerId = this.customWinnerId.toLowerCase(Locale.ROOT);
            String winKey = WinnerIds.translationKey("announcement.star.win.", winnerId);
            if (Language.getInstance().has(winKey)) {
                return Component.translatable(winKey);
            }
            String roleKey = WinnerIds.translationKey("announcement.star.role.", winnerId);
            if (Language.getInstance().has(roleKey)) {
                return Component.translatable("gameend.habitrain_core.win.custom", Component.translatable(roleKey));
            }
            return Component.translatable("gameend.habitrain_core.win.custom", Component.literal(winnerId));
        }
        String upstreamWinnerId = this.upstreamWinnerId();
        String winKey = "announcement.star.win." + upstreamWinnerId;
        if (Language.getInstance().has(winKey)) {
            return Component.translatable(winKey);
        }
        return Component.translatable("gameend.habitrain_core.win.custom", Component.literal(upstreamWinnerId));
    }

    private int winColor() {
        if ("CUSTOM_COMPONENT".equals(this.winStatusName) || "CUSTOM".equals(this.winStatusName)) {
            return this.customWinnerColor != 0 ? this.customWinnerColor | 0xFF000000 : 0xFFFFE1A0;
        }
        return switch (this.winStatusName) {
            case "KILLERS" -> 0xFFE0383E;
            case "PASSENGERS" -> 0xFFFFE1A0;
            case "TIME" -> 0xFFD9AE59;
            case "LOOSE_END" -> 0xFFD02A2A;
            case "GAMBLER" -> 0xFFC266E0;
            case "RECORDER", "NO_PLAYER", "NONE" -> 0xFFC0C0C0;
            case "NIAN_SHOU" -> 0xFFFF6A2A;
            case "LOVERS" -> 0xFFF38AFF;
            default -> 0xFFB8A995;
        };
    }

    private Component modeLine() {
        if (this.modeId.isBlank()) {
            return Component.empty();
        }
        return OptionVoteTexts.modeLabel(this.modeId);
    }

    // ==================== 模型 / 物品 ====================

    private AbstractClientPlayer previewPlayer(UUID id, String name) {
        Minecraft mc = Minecraft.getInstance();
        if (id == null || mc.level == null) {
            return null;
        }
        if (this.previewLevel != mc.level) {
            this.previewPlayers.clear();
            this.previewLevel = mc.level;
        }
        AbstractClientPlayer cached = this.previewPlayers.get(id);
        if (cached != null) {
            return cached;
        }
        String safeName = name == null || name.isBlank() ? "Player" : name;
        GameProfile profile = new GameProfile(id, safeName);
        AbstractClientPlayer source = mc.level.players().stream()
                .filter(player -> player.getUUID().equals(id)).findFirst().orElse(null);
        if (source != null) {
            profile.getProperties().putAll(source.getGameProfile().getProperties());
        }
        RemotePlayer created = new RemotePlayer(mc.level, profile);
        // Enable every skin layer on the preview only, once the client world exists.
        int layers = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            layers |= part.getMask();
        }
        created.getEntityData().set(Player.DATA_PLAYER_MODE_CUSTOMISATION, (byte) layers);
        MvpStillPose.apply(created);
        this.previewPlayers.put(id, created);
        return created;
    }

    private ItemStack victoryWeapon(int roleType) {
        if (roleType == GameEndTransitionPayload.ROLE_TYPE_CIVILIAN) {
            return ItemStack.EMPTY;
        }
        ItemStack cached = this.victoryWeaponTemplates.get(roleType);
        if (cached != null) {
            return cached;
        }
        try {
            Item direct = switch (roleType) {
                case GameEndTransitionPayload.ROLE_TYPE_KILLER -> TMMItems.KNIFE;
                case GameEndTransitionPayload.ROLE_TYPE_SHERIFF -> TMMItems.REVOLVER;
                case GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_PRIMARY,
                        GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_SECONDARY -> TMMItems.CROWBAR;
                default -> null;
            };
            if (direct != null && direct != Items.AIR) {
                ItemStack result = new ItemStack(direct);
                this.victoryWeaponTemplates.put(roleType, result);
                return result;
            }
        } catch (Throwable ignored) {
            // 注册表未就绪时回退到按命名空间候选查找
        }
        List<ResourceLocation> itemIds = switch (roleType) {
            case GameEndTransitionPayload.ROLE_TYPE_KILLER -> KILLER_KNIFE_IDS;
            case GameEndTransitionPayload.ROLE_TYPE_SHERIFF -> SHERIFF_REVOLVER_IDS;
            case GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_PRIMARY, GameEndTransitionPayload.ROLE_TYPE_NEUTRAL_SECONDARY -> NEUTRAL_CROWBAR_IDS;
            default -> List.of();
        };
        for (ResourceLocation id : itemIds) {
            try {
                Item item = BuiltInRegistries.ITEM.get(id);
                if (item == null || item == Items.AIR) {
                    continue;
                }
                ItemStack result = new ItemStack(item);
                this.victoryWeaponTemplates.put(roleType, result);
                return result;
            } catch (Throwable ignored) {
                // 注册表缺失该物品时尝试下一个候选
            }
        }
        this.victoryWeaponTemplates.put(roleType, ItemStack.EMPTY);
        return ItemStack.EMPTY;
    }

    private long earliestExit(Timing timing) {
        return timing.earliestExit(startedAtMillis, !mvpPlayers.isEmpty(), mvpAvailableAtMillis);
    }

    // ==================== 生命周期 / 输入 ====================

    private void completeTransition() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == this && !this.completed) {
            this.completed = true;
            GameEndOverlayState.scheduleGrace(4000L);
            mc.setScreen(null);
        }
    }

    @Override
    public void removed() {
        super.removed();
        this.stopSettlementAudio();
        if (!this.completed && GameEndOverlayState.isActive()) {
            GameEndOverlayState.scheduleGrace(0L);
        }
        this.previewPlayers.clear();
        this.previewLevel = null;
        this.ticketCanvas.close();
        this.lightPaper.close();
        this.ghostCanvas.close();
    }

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
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (this.exitStarted) {
                this.completeTransition();
            } else {
                this.startExit(Util.getMillis());
            }
            return true;
        }
        // 仅消费 ESC；其余按键放行给全局键（F2 截图/F3 调试/F11 全屏），
        // 否则约 7~14 秒的结算转场内全局键全部失效（review M11）。
        // shouldCloseOnEsc 已为 false，super 不会再触发关闭。
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private long exitDuration() {
        return timing().exitMillis();
    }

    private float exitProgress() {
        if (!this.exitStarted) {
            return 0.0f;
        }
        return Mth.clamp((Util.getMillis() - this.exitStartAtMillis) / (float) exitDuration(), 0.0f, 1.0f);
    }

}
