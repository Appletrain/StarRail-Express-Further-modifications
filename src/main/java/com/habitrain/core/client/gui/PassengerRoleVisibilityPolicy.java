package com.habitrain.core.client.gui;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * 纯函数乘员舱单可见性门禁、防侧信道过滤与双阶段交互状态机（零 Minecraft 渲染依赖，可直接单测）。
 *
 * <p>严格限定乘员舱单仅在<b>有效对局内且本地玩家已被上游判定为死亡淘汰</b>后开放，并区分三级可见权限：</p>
 * <ol>
 *   <li>{@link Tier#FULL_MANIFEST_VISIBLE}：有效对局运行中（非大厅、非训练场、非赛后结算）、已被上游判定死亡淘汰
 *       （{@code upstreamEliminated == true}，处于死亡旁观或 {@code /rest} 淘汰休息区，且非创造模式、非无人机 FPV、
 *       未被鹈鹕吞入腹中、非存活双人格后台），同时无上游死亡惩罚与难民待复活防窥锁时，可查看全场主职业与全部词条。</li>
 *   <li>{@link Tier#SCOPED_VISIBLE}：对局内已死亡但仍处于上游防窥惩罚期（如医师除颤期、阴谋家在场或难民待复活）时，
 *       仅对自身（主职业 + 非隐藏词条）可见，其余玩家严密盲封。</li>
 *   <li>{@link Tier#CLASSIFIED}：其余无权限目标一律盲封，统一象牙票面与火漆盲封条，不暴露词条数量，不响应点击，
 *       并自动隐藏顶栏阵营统计与阵营筛选耳片、屏蔽按隐藏身份检索的侧信道泄漏。</li>
 * </ol>
 */
public final class PassengerRoleVisibilityPolicy {

    private PassengerRoleVisibilityPolicy() {
    }

    /** 三级可见权限枚举。 */
    public enum Tier {
        FULL_MANIFEST_VISIBLE,
        SCOPED_VISIBLE,
        CLASSIFIED
    }

    /** 舱单顶栏筛选耳片分类。 */
    public enum FilterTab {
        ALL("screen.habitrain_core.passenger_manifest.filter.all", false),
        ALIVE("screen.habitrain_core.passenger_manifest.filter.alive", false),
        ELIMINATED("screen.habitrain_core.passenger_manifest.filter.eliminated", false),
        INNOCENT("screen.habitrain_core.passenger_manifest.filter.innocent", true),
        VIGILANTE("screen.habitrain_core.passenger_manifest.filter.vigilante", true),
        NEUTRAL("screen.habitrain_core.passenger_manifest.filter.neutral", true),
        KILLER("screen.habitrain_core.passenger_manifest.filter.killer", true),
        MODIFIED("screen.habitrain_core.passenger_manifest.filter.modified", true);

        private final String translationKey;
        private final boolean requiresFullManifest;

        FilterTab(String translationKey, boolean requiresFullManifest) {
            this.translationKey = translationKey;
            this.requiresFullManifest = requiresFullManifest;
        }

        public String translationKey() {
            return translationKey;
        }

        public boolean requiresFullManifest() {
            return requiresFullManifest;
        }
    }

    private static final List<FilterTab> FULL_FILTER_TABS = List.of(FilterTab.values());
    private static final List<FilterTab> SCOPED_SAFE_FILTER_TABS = List.of(
            FilterTab.ALL,
            FilterTab.ALIVE,
            FilterTab.ELIMINATED
    );

    /**
     * 本地观察者快照（全部字段在客户端调用侧仅通过只读 API / {@code SparseRoleSlotKey#getNullable} 采集）。
     */
    public record ViewerContext(
            @Nullable UUID selfUuid,
            boolean inLobby,
            boolean gameRunning,
            int roundEndBannerTicks,
            boolean hasRetainedRoles,
            boolean shouldRenderVanillaHud,
            boolean spectatingOrCreative,
            boolean rawSpectator,
            boolean rawCreative,
            boolean aliveAndSurvival,
            boolean resting,
            boolean upstreamEliminated,
            boolean hasDeathPenalty,
            boolean hasLooseEndPenalty,
            boolean pelicanStashed,
            boolean splitPersonalityAliveOrReviving,
            boolean splitPersonalityKeyBlocked,
            boolean pilotingDroneFpv,
            boolean selfIsKillerTeam,
            boolean selfCanSeeKillerTeammate
    ) {
    }

    /** 单个目标玩家的解析可见性结果。 */
    public record TargetAccess(
            Tier tier,
            boolean primaryRoleVisible,
            boolean allModifiersVisible,
            boolean displayableModifiersVisible
    ) {
        public static final TargetAccess CLASSIFIED =
                new TargetAccess(Tier.CLASSIFIED, false, false, false);
        public static final TargetAccess FULL =
                new TargetAccess(Tier.FULL_MANIFEST_VISIBLE, true, true, true);
        public static final TargetAccess SELF_SCOPED =
                new TargetAccess(Tier.SCOPED_VISIBLE, true, false, true);
        public static final TargetAccess KILLER_TEAMMATE_SCOPED =
                new TargetAccess(Tier.SCOPED_VISIBLE, true, false, false);

        public boolean canSeeModifier(boolean isHiddenModifier) {
            if (allModifiersVisible) {
                return true;
            }
            if (displayableModifiersVisible) {
                return !isHiddenModifier;
            }
            return false;
        }
    }

    /**
     * 判定本地玩家是否处于「有效对局运行中且已被上游权威判定为死亡淘汰」的合法观战/休息区态。
     *
     * <p>严格排除：大厅/赛前等待、赛后结算回看（{@code !gameRunning}）、创造模式（{@code rawCreative}）、
     * 存活参赛态（{@code aliveAndSurvival}）、未被上游判定死亡的非死亡旁观态（如鹈鹕吞咽、饕餮吞噬、起义者假死、
     * 苔原附身、存活双重人格后台、中途加入未参赛旁观、训练场等）以及无人机 FPV。</p>
     */
    public static boolean isUpstreamEliminatedInActiveMatch(@Nullable ViewerContext viewer) {
        if (viewer == null
                || viewer.selfUuid() == null
                || viewer.inLobby()
                || !viewer.gameRunning()
                || !viewer.upstreamEliminated()
                || viewer.rawCreative()
                || viewer.pilotingDroneFpv()
                || viewer.pelicanStashed()
                || viewer.splitPersonalityAliveOrReviving()
                || viewer.splitPersonalityKeyBlocked()) {
            return false;
        }
        return (viewer.rawSpectator() || viewer.resting())
                && (!viewer.aliveAndSurvival() || viewer.resting());
    }

    /**
     * 判定当前客户端是否应由 {@code PassengerManifestController} 接管原版 {@code Tab} 列表。
     * <p>仅当本地玩家在有效对局内被上游判定为死亡后才接管 {@code Tab}；
     * 一旦对局结束、处于大厅/创造/非死亡旁观，或在局中被复活回存活态，立即返回 {@code false}，
     * 驱动 HUD 速览与 {@code ApplePassengerManifestScreen} 瞬间安全退场。</p>
     */
    public static boolean shouldTakeOverTab(@Nullable ViewerContext viewer) {
        return isUpstreamEliminatedInActiveMatch(viewer);
    }

    /**
     * 评估全局明牌门禁：仅在对局内已被上游判定死亡且无死亡惩罚/难民待复活锁时返回
     * {@link Tier#FULL_MANIFEST_VISIBLE}，否则一律降级为 {@link Tier#SCOPED_VISIBLE}。
     */
    public static Tier evaluateGlobalTier(@Nullable ViewerContext viewer) {
        if (!isUpstreamEliminatedInActiveMatch(viewer)) {
            return Tier.SCOPED_VISIBLE;
        }
        if (!viewer.hasDeathPenalty() && !viewer.hasLooseEndPenalty()) {
            return Tier.FULL_MANIFEST_VISIBLE;
        }
        return Tier.SCOPED_VISIBLE;
    }

    /**
     * 逐目标玩家评估可见权限。
     */
    public static TargetAccess evaluateTargetAccess(@Nullable ViewerContext viewer,
                                                    Tier globalTier,
                                                    @Nullable UUID targetUuid,
                                                    boolean targetIsKillerTeamRole) {
        if (viewer == null || viewer.selfUuid() == null || targetUuid == null || viewer.pilotingDroneFpv()) {
            return TargetAccess.CLASSIFIED;
        }
        if (globalTier == Tier.FULL_MANIFEST_VISIBLE) {
            return TargetAccess.FULL;
        }
        if (targetUuid.equals(viewer.selfUuid())) {
            return TargetAccess.SELF_SCOPED;
        }
        // 杀手同伙互认：本地玩家仍属对局存活态（含被鹈鹕吞入腹中或双人格后台暂切旁观）、属杀手阵营且拥有查看同伙权限时，
        // 目标为杀手阵营角色仅公开主职业，词条仍严格保密
        boolean selfAliveInMatch = viewer.aliveAndSurvival()
                || viewer.pelicanStashed()
                || viewer.splitPersonalityAliveOrReviving();
        if (viewer.gameRunning()
                && selfAliveInMatch
                && !viewer.resting()
                && viewer.selfIsKillerTeam()
                && viewer.selfCanSeeKillerTeammate()
                && targetIsKillerTeamRole) {
            return TargetAccess.KILLER_TEAMMATE_SCOPED;
        }
        return TargetAccess.CLASSIFIED;
    }

    /** 顶栏阵营存活统计与阵营筛选耳片仅在 {@link Tier#FULL_MANIFEST_VISIBLE} 下开放，杜绝侧信道计数反推。 */
    public static boolean areFactionStatsAndFiltersVisible(Tier globalTier) {
        return globalTier == Tier.FULL_MANIFEST_VISIBLE;
    }

    public static List<FilterTab> visibleFilterTabs(Tier globalTier) {
        return areFactionStatsAndFiltersVisible(globalTier) ? FULL_FILTER_TABS : SCOPED_SAFE_FILTER_TABS;
    }

    public static FilterTab sanitizeFilterTab(Tier globalTier, @Nullable FilterTab requested) {
        if (requested == null) {
            return FilterTab.ALL;
        }
        if (requested.requiresFullManifest() && !areFactionStatsAndFiltersVisible(globalTier)) {
            return FilterTab.ALL;
        }
        return requested;
    }

    /**
     * 判定本地玩家是否可在交互态下对指定目标卡片展示并点击「👁 附身」微钮。
     * 仅对局内已被上游判定死亡的自由旁观者可见：本地 {@code rawSpectator}、非休息区、无死亡惩罚/难民锁，且目标存活且非自身。
     */
    public static boolean canPossessTarget(@Nullable ViewerContext viewer,
                                           @Nullable UUID targetUuid,
                                           boolean targetAliveAndInWorld) {
        if (viewer == null || viewer.selfUuid() == null || targetUuid == null) {
            return false;
        }
        if (targetUuid.equals(viewer.selfUuid()) || !targetAliveAndInWorld) {
            return false;
        }
        return isUpstreamEliminatedInActiveMatch(viewer)
                && viewer.rawSpectator()
                && !viewer.resting()
                && !viewer.hasDeathPenalty()
                && !viewer.hasLooseEndPenalty();
    }

    /**
     * 防侧信道多字段搜索匹配：
     * <ul>
     *   <li>始终允许匹配乘员名称、UUID 字符串及其拼音；</li>
     *   <li><b>仅当 {@code access.primaryRoleVisible()} 为真</b>时才匹配主职业名、主职业 ID 与阵营名；</li>
     *   <li><b>仅针对当前已通过权限过滤的 {@code visibleModifierTexts}</b> 匹配词条名与词条 ID；</li>
     *   <li>对 {@link Tier#CLASSIFIED} 目标绝不触碰其真实职业或隐藏词条，防止输入“杀手”过滤出盲封狼人。</li>
     * </ul>
     */
    public static boolean matchesManifestSearch(@Nullable String query,
                                                @Nullable String playerName,
                                                @Nullable String playerUuidStr,
                                                TargetAccess access,
                                                @Nullable String visibleRoleName,
                                                @Nullable String visibleRoleId,
                                                @Nullable String visibleFactionName,
                                                @Nullable List<String> visibleModifierTexts,
                                                @Nullable BiPredicate<String, String> pinyinMatcher) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String trimmed = query.trim();
        if (matchesSingleField(trimmed, playerName, playerUuidStr, pinyinMatcher)) {
            return true;
        }
        if (access != null && access.primaryRoleVisible()) {
            if (matchesSingleField(trimmed, visibleRoleName, visibleRoleId, pinyinMatcher)) {
                return true;
            }
            if (matchesSingleField(trimmed, visibleFactionName, null, pinyinMatcher)) {
                return true;
            }
        }
        if (access != null && visibleModifierTexts != null && !visibleModifierTexts.isEmpty()
                && (access.allModifiersVisible() || access.displayableModifiersVisible())) {
            for (String modText : visibleModifierTexts) {
                if (matchesSingleField(trimmed, modText, null, pinyinMatcher)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesSingleField(String query,
                                              @Nullable String displayText,
                                              @Nullable String idText,
                                              @Nullable BiPredicate<String, String> pinyinMatcher) {
        String needle = query.toLowerCase(Locale.ROOT);
        if (displayText != null && displayText.toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        if (idText != null && idText.toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        if (pinyinMatcher != null && displayText != null && !displayText.isBlank()) {
            try {
                return pinyinMatcher.test(query, displayText);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    // ==================== 双阶段交互状态机纯函数逻辑 ====================

    public enum Stage {
        DORMANT,
        HUD_PEEK,
        HUD_CLOSING,
        INTERACTIVE_SCREEN,
        SCREEN_CLOSING
    }

    public record StageMachineState(
            Stage stage,
            boolean tabHeldOnEnter
    ) {
        public static final StageMachineState INITIAL = new StageMachineState(Stage.DORMANT, false);

        public boolean isHudPeekingActive() {
            return stage == Stage.HUD_PEEK;
        }

        public boolean isScreenInteractive() {
            return stage == Stage.INTERACTIVE_SCREEN;
        }
    }

    public record MouseInterceptOutcome(
            StageMachineState nextState,
            boolean consumeRawClick,
            boolean openInteractiveScreen
    ) {
    }

    /** 每帧/每 tick 同步接管门禁与 HUD 速览按键状态。 */
    public static StageMachineState stepHudPeekGate(StageMachineState current,
                                                    boolean takeoverAllowed,
                                                    boolean noBlockingScreen,
                                                    boolean tabKeyDown,
                                                    boolean closeAnimationFinished) {
        if (!takeoverAllowed) {
            return StageMachineState.INITIAL;
        }
        if (current.stage() == Stage.INTERACTIVE_SCREEN) {
            boolean nextLatch = current.tabHeldOnEnter() && tabKeyDown;
            return new StageMachineState(Stage.INTERACTIVE_SCREEN, nextLatch);
        }
        if (current.stage() == Stage.SCREEN_CLOSING) {
            return closeAnimationFinished
                    ? StageMachineState.INITIAL
                    : current;
        }
        if (!noBlockingScreen) {
            return StageMachineState.INITIAL;
        }
        if (tabKeyDown) {
            return new StageMachineState(Stage.HUD_PEEK, false);
        }
        if (current.stage() == Stage.HUD_PEEK) {
            return new StageMachineState(Stage.HUD_CLOSING, false);
        }
        if (current.stage() == Stage.HUD_CLOSING) {
            return closeAnimationFinished
                    ? StageMachineState.INITIAL
                    : current;
        }
        return StageMachineState.INITIAL;
    }

    /**
     * 处理 {@code MouseHandler#onPress}：仅在 {@link Stage#HUD_PEEK} 且 {@code screen == null} 时，
     * 按下鼠标左键（0）或右键（1）立即吞掉原始点击并无缝升级到 {@link Stage#INTERACTIVE_SCREEN}。
     */
    public static MouseInterceptOutcome onRawMousePress(StageMachineState current,
                                                        boolean takeoverAllowed,
                                                        boolean noActiveScreen,
                                                        boolean tabKeyDown,
                                                        int button,
                                                        int action) {
        boolean isLeftOrRightPress = (button == 0 || button == 1) && action == 1;
        if (takeoverAllowed
                && noActiveScreen
                && current.stage() == Stage.HUD_PEEK
                && isLeftOrRightPress) {
            StageMachineState upgraded = new StageMachineState(Stage.INTERACTIVE_SCREEN, tabKeyDown);
            return new MouseInterceptOutcome(upgraded, true, true);
        }
        return new MouseInterceptOutcome(current, false, false);
    }

    /**
     * 处理交互屏幕内的 {@code Tab} 松开事件：首次松开仅复位 {@code tabHeldOnEnter = false}，绝不关闭界面。
     */
    public static StageMachineState onTabKeyReleasedInScreen(StageMachineState current) {
        if (current.stage() == Stage.INTERACTIVE_SCREEN && current.tabHeldOnEnter()) {
            return new StageMachineState(Stage.INTERACTIVE_SCREEN, false);
        }
        return current;
    }

    /**
     * 处理交互屏幕内的 {@code Tab} 按下（含键盘长按连发 {@code GLFW_REPEAT}）：
     * 若 {@code tabHeldOnEnter == true} 或搜索框聚焦，绝不关闭界面；
     * 仅在手指松开过进入时的那次 {@code Tab} 后再次按下 {@code Tab} 时触发 {@link Stage#SCREEN_CLOSING}。
     */
    public static StageMachineState onTabKeyPressedInScreen(StageMachineState current, boolean searchBoxFocused) {
        if (current.stage() != Stage.INTERACTIVE_SCREEN) {
            return current;
        }
        if (current.tabHeldOnEnter() || searchBoxFocused) {
            return current;
        }
        return new StageMachineState(Stage.SCREEN_CLOSING, false);
    }
}
