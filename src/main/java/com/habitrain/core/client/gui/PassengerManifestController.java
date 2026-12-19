package com.habitrain.core.client.gui;

import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.MouseInterceptOutcome;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Stage;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.StageMachineState;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.agmas.noellesroles.game.roles.neutral.pelican.PelicanManager;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import pro.fazeclan.river.stupid_express.constants.SEModifiers;
import pro.fazeclan.river.stupid_express.modifier.refugee.cca.RefugeeComponent;
import pro.fazeclan.river.stupid_express.modifier.split_personality.cca.SplitPersonalityComponent;

/**
 * 午夜卧铺 · 列车乘员点名舱单双阶段生命周期与零跳变状态移交控制器。
 *
 * <ul>
 *   <li><b>Stage 1（按住 {@code Tab} 纯 HUD 速览）</b>：仅在对局内且本地玩家已被上游判定死亡后生效；
 *       绝不调用 {@code setScreen}、绝不释放鼠标（保持自由飞行与视角旋转），
 *       在 {@code Gui#render} 尾层直接驱动 {@link ApplePassengerManifestView}，滚轮在溢出时就地滚动列表。</li>
 *   <li><b>Stage 2（左/右键一键原位无缝解锁光标）</b>：在 {@code MouseHandler#onPress} 头部拦截左/右键按下，
 *       吞掉原始点击（防旁观附身、防休息区挥拳、防光标刚居中误触中央职业卡），将同一 {@link ApplePassengerManifestView}
 *       原位交给 {@link ApplePassengerManifestScreen}，0 跳变、0 闪烁继承全部动画与台灯光场。</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class PassengerManifestController {

    private static boolean initialized;
    private static @Nullable ApplePassengerManifestView sharedView;
    private static StageMachineState stageState = StageMachineState.INITIAL;
    /** Monotonic client tick epoch (20 Hz) used by {@link ApplePassengerManifestView} to avoid per-frame roster rebuilds. */
    private static long clientTickEpoch;
    /** 实机自动化测试用模拟 Tab 按住开关（默认关闭）。 */
    private static boolean simulatedTabHeld;

    private PassengerManifestController() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        ClientTickEvents.END_CLIENT_TICK.register(PassengerManifestController::tick);
    }

    public static ApplePassengerManifestView sharedView() {
        if (sharedView == null) {
            sharedView = new ApplePassengerManifestView();
        }
        return sharedView;
    }

    public static StageMachineState stageState() {
        return stageState;
    }

    public static long clientTickEpoch() {
        return clientTickEpoch;
    }

    public static void setSimulatedTabHeldForTest(boolean held) {
        simulatedTabHeld = held;
    }

    /**
     * 只读采集本地观察者权限快照（严守 {@code SparseRoleSlotKey#getNullable} 只读契约，零隐式槽位分配）。
     */
    public static @Nullable ViewerContext captureViewerContext(@Nullable Minecraft mc) {
        if (sharedView != null && sharedView.showcaseOverride() != null) {
            return sharedView.showcaseOverride().viewerContext();
        }
        if (mc == null || mc.player == null || mc.level == null) {
            return null;
        }
        LocalPlayer self = mc.player;
        SREGameWorldComponent game = RoleClient.game();
        WorldModifierComponent modComp = RoleClient.modifiers();

        boolean inLobby = RoleClient.inLobbyOrDisconnected();
        // 同时校验 getGameStatus() != INACTIVE，排除下游训练场客户端对 isRunning() 的本地伪造覆写
        boolean gameRunning = game != null
                && game.isRunning()
                && game.getGameStatus() != SREGameWorldComponent.GameStatus.INACTIVE;
        // 注意：上游 RoundTextRenderer 在任意环境按住 Tab 都会令 endTime = Math.max(2, endTime)，
        // 对局内绝不可将其视作赛后结算信号。
        int effectiveEndTicks = gameRunning ? 0 : RoundTextRenderer.endTime;
        boolean hasRetainedRoles = (game != null && !game.roleView().isEmpty())
                || (!gameRunning && !RoundTextRenderer.lastRole.isEmpty());

        boolean rawSpectator = self.isSpectator();
        boolean rawCreative = self.isCreative();
        boolean resting = EliminatedRestPromptState.isResting();
        boolean upstreamEliminated = EliminatedRestPromptState.isEliminated();

        boolean hasSplitMod = modComp != null && modComp.isModifier(self.getUUID(), SEModifiers.SPLIT_PERSONALITY);
        SplitPersonalityComponent sp = hasSplitMod ? SplitPersonalityComponent.KEY.getNullable(self) : null;
        boolean splitAliveOrReviving = false;
        if (hasSplitMod && gameRunning) {
            if (sp == null) {
                // 组件尚未完成首次同步时若处于旁观态，按防泄密默认视为双人格未彻底死亡
                splitAliveOrReviving = rawSpectator;
            } else {
                splitAliveOrReviving = !sp.isDeath() || sp.getTemporaryRevivalStartTick() > 0;
            }
        }

        boolean spectatingOrCreative = rawSpectator || rawCreative;
        // 兼容下游角色（如附身态）通过客户端钩子保留 SREClient.isPlayerAliveAndInSurvival() 的存活语义
        boolean aliveAndSurvival = !resting
                && ((!rawSpectator && !rawCreative) || RoleClient.isPlayerAliveAndInSurvival());

        DeathPenaltyComponent penaltyComp = DeathPenaltyComponent.KEY.getNullable(self);
        boolean hasDeathPenalty = penaltyComp != null && penaltyComp.hasPenalty();
        boolean hasLooseEndPenalty = RoleClient.getLooseEndPenalty();
        if (!hasLooseEndPenalty && gameRunning) {
            RefugeeComponent refugeeComp = RefugeeComponent.KEY.getNullable(mc.level);
            if (refugeeComp != null) {
                for (RefugeeComponent.RefugeeData data : refugeeComp.getPendingRevivals()) {
                    if (data != null && self.getUUID().equals(data.getUuid()) && !data.isRevive()) {
                        hasLooseEndPenalty = true;
                        break;
                    }
                }
            }
        }
        boolean pelicanStashed = PelicanManager.isStashed(self);
        boolean pilotingFpv = DroneOperatorClient.isPilotingFpv();

        boolean selfKillerTeam = game != null && game.isKillerTeam(self);
        boolean selfCanSeeTeammate = game != null && game.canSeeKillerTeammate(self);

        return new ViewerContext(
                self.getUUID(),
                inLobby,
                gameRunning,
                effectiveEndTicks,
                hasRetainedRoles,
                RoleClient.shouldRenderVanillaHud(),
                spectatingOrCreative,
                rawSpectator,
                rawCreative,
                aliveAndSurvival,
                resting,
                upstreamEliminated,
                hasDeathPenalty,
                hasLooseEndPenalty,
                pelicanStashed,
                splitAliveOrReviving,
                false,
                pilotingFpv,
                selfKillerTeam,
                selfCanSeeTeammate
        );
    }

    /** 判定当前是否由自定义乘员舱单接管原版 {@code Tab} 列表。 */
    public static boolean shouldTakeOverTab(@Nullable Minecraft mc) {
        return PassengerRoleVisibilityPolicy.shouldTakeOverTab(captureViewerContext(mc));
    }

    /** 当前是否正处于第一阶段按住 {@code Tab} 的纯 HUD 速览态。 */
    public static boolean isHudPeeking() {
        return stageState.stage() == Stage.HUD_PEEK;
    }

    /** 舱单覆盖层当前是否在屏幕上可见（供底层计时 HUD 与左上角心神/任务 HUD 主动让位，杜绝背景透字）。 */
    public static boolean isManifestOverlayVisible() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (mc.screen instanceof ApplePassengerManifestScreen
                || isChildArchiveOfManifest(mc.screen))) {
            return true;
        }
        if ((stageState.stage() == Stage.HUD_PEEK || stageState.stage() == Stage.HUD_CLOSING)
                && sharedView != null
                && sharedView.isOpened()
                && sharedView.lastOverlayAlpha() > 0.04f) {
            return true;
        }
        return mc != null
                && mc.screen == null
                && isTabKeyPhysicallyOrLogicallyDown(mc)
                && shouldTakeOverTab(mc);
    }

    /**
     * 纯函数判定：当处于无人机 FPV、全屏 {@code Tab} 乘员点名舱单可见（{@code r11_01}/{@code r11_02}），
     * 或对局内四段式 {@code LimitedInventoryScreen} 列车商店/乘务摘要页打开（{@code r11_03}/{@code r11_04}）时，
     * 左上角 {@code HudMoodRenderer} 与 {@code MiniGameHudRenderer} 必须让位隐藏，避免背景心神条与假任务签穿帮。
     */
    public static boolean shouldYieldTopLeftMoodHud(
            boolean droneCameraControlled,
            boolean manifestOverlayVisible,
            boolean inGameLimitedInventoryOpen
    ) {
        return droneCameraControlled || manifestOverlayVisible || inGameLimitedInventoryOpen;
    }

    public static boolean shouldYieldTopLeftMoodHud() {
        Minecraft mc = Minecraft.getInstance();
        boolean inGameLimitedInv = false;
        if (mc != null && mc.screen instanceof io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen) {
            SREGameWorldComponent game = RoleClient.game();
            inGameLimitedInv = !EliminatedRestPromptState.isResting()
                    && game != null
                    && game.isRunning();
        }
        return shouldYieldTopLeftMoodHud(
                DroneOperatorClient.isCameraControlledByDrone(),
                isManifestOverlayVisible(),
                inGameLimitedInv
        );
    }

    private static void markHudTextCacheDirtySafely() {
        try {
            io.wifi.utils.client.betterrender.OptimizedTextRenderer.INSTANCE.markTickDirty();
        } catch (Throwable ignored) {
        }
    }

    /** 检测玩家物理或逻辑 {@code Tab}（{@code options.keyPlayerList}）当前是否按住。 */
    public static boolean isTabKeyPhysicallyOrLogicallyDown(@Nullable Minecraft mc) {
        if (simulatedTabHeld) {
            return true;
        }
        if (mc == null || mc.options == null) {
            return false;
        }
        KeyMapping keyMapping = mc.options.keyPlayerList;
        if (mc.screen == null && keyMapping.isDown()) {
            return true;
        }
        return isPhysicalPlayerListKeyDown(mc);
    }

    /** 跨 {@code Minecraft#setScreen -> KeyMapping.releaseAll()} 直接检测底层 GLFW 物理按键按住态。 */
    public static boolean isPhysicalPlayerListKeyDown(@Nullable Minecraft mc) {
        if (simulatedTabHeld) {
            return true;
        }
        if (mc == null || mc.options == null || mc.getWindow() == null) {
            return false;
        }
        try {
            InputConstants.Key bound = KeyBindingHelper.getBoundKeyOf(mc.options.keyPlayerList);
            if (bound == null || bound.getValue() == InputConstants.UNKNOWN.getValue()) {
                return false;
            }
            long handle = mc.getWindow().getWindow();
            if (handle == 0L) {
                return false;
            }
            if (bound.getType() == InputConstants.Type.KEYSYM) {
                return InputConstants.isKeyDown(handle, bound.getValue());
            }
            if (bound.getType() == InputConstants.Type.MOUSE) {
                return GLFW.glfwGetMouseButton(handle, bound.getValue()) == GLFW.GLFW_PRESS;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean matchesPlayerListKey(@Nullable Minecraft mc, int keyCode, int scanCode) {
        if (mc == null || mc.options == null) {
            return keyCode == GLFW.GLFW_KEY_TAB;
        }
        return mc.options.keyPlayerList.matches(keyCode, scanCode);
    }

    /**
     * 在 {@code Gui#render} 末尾渲染第一阶段按住 {@code Tab} 的纯 HUD 速览层（以及松开 {@code Tab} 后的 160ms 合卷动效）。
     * <p>由于挂载在全部 HUD Callback 之后，其 Z 层序与第二阶段 {@link ApplePassengerManifestScreen#render} 完全一致，
     * 点击左/右键升级时画面 0 层序跳变。</p>
     */
    public static void renderHudPeek(Minecraft mc, GuiGraphics g, DeltaTracker deltaTracker) {
        if (mc == null || mc.options.hideGui) {
            return;
        }
        if (mc.screen instanceof ApplePassengerManifestScreen) {
            return;
        }
        // 若正在子级职业档案界面内（从乘员舱单跳入），保持舱单会话状态不重置，待返回时无缝衔接
        if (isChildArchiveOfManifest(mc.screen)) {
            return;
        }

        ViewerContext viewer = captureViewerContext(mc);
        boolean takeoverAllowed = PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer);
        boolean noBlockingScreen = mc.screen == null;
        boolean tabDown = noBlockingScreen && isTabKeyPhysicallyOrLogicallyDown(mc);
        long now = Util.getMillis();
        boolean closeDone = sharedView == null || sharedView.isCloseAnimationFinished(now);

        Stage prevStage = stageState.stage();
        stageState = PassengerRoleVisibilityPolicy.stepHudPeekGate(
                stageState, takeoverAllowed, noBlockingScreen, tabDown, closeDone);
        if (stageState.stage() != prevStage) {
            markHudTextCacheDirtySafely();
        }

        if (!takeoverAllowed || !noBlockingScreen) {
            if (sharedView != null && (sharedView.isOpened() || sharedView.hasCachedData())) {
                sharedView.resetSessionState();
            }
            return;
        }

        if (stageState.stage() == Stage.HUD_PEEK) {
            ApplePassengerManifestView view = sharedView();
            view.ensureOpened(prevStage == Stage.DORMANT);
            view.refreshDataIfNeeded(mc, viewer, clientTickEpoch);
            renderViewSafely(g, mc, view);
        } else if (stageState.stage() == Stage.HUD_CLOSING && sharedView != null) {
            sharedView.beginClosing(prevStage == Stage.HUD_PEEK);
            if (sharedView.isCloseAnimationFinished(now)) {
                sharedView.resetSessionState();
                stageState = StageMachineState.INITIAL;
            } else {
                renderViewSafely(g, mc, sharedView);
            }
        }
    }

    private static void renderViewSafely(GuiGraphics g, Minecraft mc, ApplePassengerManifestView view) {
        g.pose().pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        try {
            view.render(g, mc, g.guiWidth(), g.guiHeight(), -10000, -10000, false, null);
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.pose().popPose();
        }
    }

    /**
     * 拦截 {@code MouseHandler#onScroll}：当处于 Stage 1 HUD 速览且乘员卡片超出单屏高度时，
     * 滚轮直接平滑滚动舱单列表，不改变旁观飞行速度或快捷栏槽位。
     */
    public static boolean onRawMouseScroll(Minecraft mc, long window, double yOffset) {
        if (mc == null || mc.getWindow() == null || window != mc.getWindow().getWindow()) {
            return false;
        }
        if (mc.screen != null || stageState.stage() != Stage.HUD_PEEK || sharedView == null) {
            return false;
        }
        if (Math.abs(yOffset) <= 1.0e-5 || sharedView.maxScroll() <= 0.5f) {
            return false;
        }
        if (!PassengerRoleVisibilityPolicy.shouldTakeOverTab(captureViewerContext(mc))) {
            return false;
        }
        sharedView.scrollByWheel(yOffset);
        return true;
    }

    /**
     * 拦截 {@code MouseHandler#onPress}：当处于 Stage 1 HUD 速览且 {@code mc.screen == null} 时，
     * 按下左键或右键立即吞掉原始点击并无缝升级为 {@link ApplePassengerManifestScreen}。
     */
    public static boolean onRawMousePress(Minecraft mc, long window, int button, int action) {
        if (mc == null || mc.getWindow() == null || window != mc.getWindow().getWindow()) {
            return false;
        }
        if (mc.screen != null) {
            return false;
        }
        ViewerContext viewer = captureViewerContext(mc);
        boolean takeoverAllowed = PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer);
        boolean tabDown = isTabKeyPhysicallyOrLogicallyDown(mc);
        MouseInterceptOutcome outcome = PassengerRoleVisibilityPolicy.onRawMousePress(
                stageState, takeoverAllowed, true, tabDown, button, action);
        if (!outcome.consumeRawClick()) {
            return false;
        }

        stageState = outcome.nextState();
        drainGameplayClickKeys(mc);

        ApplePassengerManifestView view = sharedView();
        view.ensureOpened(false);
        view.refreshDataIfNeeded(mc, viewer, clientTickEpoch);
        ArchiveSounds.toggle();
        view.triggerUnlockPulse();

        if (outcome.openInteractiveScreen()) {
            mc.setScreen(new ApplePassengerManifestScreen(view, stageState.tabHeldOnEnter()));
        }
        return true;
    }

    private static void drainGameplayClickKeys(Minecraft mc) {
        if (mc.options == null) {
            return;
        }
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        while (mc.options.keyAttack.consumeClick()) {
            // 清空残留点击计数，杜绝旁观附身/打开 SpectatorGui 或休息区挥拳使用方块
        }
        while (mc.options.keyUse.consumeClick()) {
            // 清空残留右键计数
        }
    }

    /** 由 {@link ApplePassengerManifestScreen} 同步 {@code tabHeldOnEnter} 与关闭状态。 */
    static void notifyInteractiveScreenActive(boolean tabHeldOnEnter) {
        stageState = new StageMachineState(Stage.INTERACTIVE_SCREEN, tabHeldOnEnter);
        markHudTextCacheDirtySafely();
    }

    static void notifyScreenClosingStarted() {
        stageState = new StageMachineState(Stage.SCREEN_CLOSING, false);
        markHudTextCacheDirtySafely();
    }

    static void notifyInteractiveScreenClosedToGame() {
        stageState = StageMachineState.INITIAL;
        if (sharedView != null) {
            sharedView.resetSessionState();
        }
        markHudTextCacheDirtySafely();
    }

    public static void tick(Minecraft mc) {
        clientTickEpoch++;
        if (mc == null) {
            return;
        }
        ViewerContext viewer = captureViewerContext(mc);
        boolean takeoverAllowed = PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer);
        if (!takeoverAllowed) {
            // 对局结束或局中复活防作弊强退门禁：一旦不再满足对局内上游死亡条件（含子级从舱单跳入的档案页），立即强退释放回游戏
            if (mc.screen instanceof ApplePassengerManifestScreen
                    || isChildArchiveOfManifest(mc.screen)) {
                reset();
                mc.setScreen(null);
                return;
            }
            if (stageState.stage() != Stage.DORMANT
                    || (sharedView != null && sharedView.hasCachedData())) {
                reset();
            }
        }
    }

    private static boolean isChildArchiveOfManifest(@Nullable Screen screen) {
        return screen instanceof AppleRoleArchiveScreen archive
                && archive.parentScreen() instanceof ApplePassengerManifestScreen;
    }

    /** 对局开始/结束时立即重置状态并在舱单（或其子档案页）打开时强制关闭。 */
    public static void closeIfActive(@Nullable Minecraft mc) {
        reset();
        if (mc != null && (mc.screen instanceof ApplePassengerManifestScreen
                || isChildArchiveOfManifest(mc.screen))) {
            mc.setScreen(null);
        }
    }

    /** 连接切换、新局开始、对局结束或局中复活时彻底清空舱单会话状态。 */
    public static void reset() {
        simulatedTabHeld = false;
        stageState = StageMachineState.INITIAL;
        if (sharedView != null) {
            sharedView.setShowcaseOverride(null);
            sharedView.resetSessionState();
        }
    }

    /** 客户端退出时释放全部 GPU 纹理与台灯帧缓存资源。 */
    public static void shutdown() {
        reset();
        if (sharedView != null) {
            sharedView.close();
            sharedView = null;
        }
    }
}
