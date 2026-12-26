package com.habitrain.core.game.sre.match;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.game.sre.map.MapVoteLoadCoordinator;
import com.habitrain.core.game.sre.mode.ForcedReadyJoinGate;
import com.habitrain.core.game.sre.rest.ClientRestingPlayersState;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.component.FlowerGirlComponent;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.game.sre.role.sins.SinDeathReasons;
import com.habitrain.core.game.sre.role.sins.component.LustRestrictionService;
import com.habitrain.core.game.sre.role.sins.component.PrideComponent;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import com.habitrain.core.game.sre.testing.TestRound;
import com.habitrain.core.role.behavior.RoleEventDispatcher;
import io.wifi.starrailexpress.contract.combat.PlayerEliminationEvents;
import io.wifi.starrailexpress.contract.combat.PlayerEliminationEvents.Kill;
import io.wifi.starrailexpress.contract.match.GameLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.component.DeathPenaltyComponent;

import java.util.Comparator;

public final class MatchLifecycleHooks {
    private MatchLifecycleHooks() {}

    public static void register() {
        GameLifecycleEvents.RESERVE_START.register((level, request, confirmation) -> {
            String dimension = ServerMatchContext.dimension(level);
            var gate = ServerMatchContext.GATE;
            boolean accepted = gate.reserveNative(dimension, request, confirmation);
            if (!accepted) HabiTrainCore.LOGGER.info("Rejected {} for {} during {} (request {})",
                    confirmation ? "confirmation" : "start", dimension, gate.snapshot().phase(), request);
            return accepted;
        });
        GameLifecycleEvents.START_RESOLVED.register(MatchLifecycleHooks::confirmed);
        GameLifecycleEvents.STATUS_CHANGED.register(MatchLifecycleHooks::onStatus);
        GameLifecycleEvents.ON_CONFIRMED_ROSTER.register(player -> ForcedReadyJoinGate.contains(player.getUUID()));
        GameLifecycleEvents.KEEP_START_POSITION.register(TestRound::opening);
        GameLifecycleEvents.RESET_IN_PLACE.register(player -> {
            if (!TestRound.ending(player.serverLevel())) return false;
            TestRound.resetInPlace(player);
            return true;
        });
        GameLifecycleEvents.ALLOW_REPLAY.register(level -> !TestRound.ending(level));
        GameLifecycleEvents.FINALIZE_ROUND.register(MatchEventBridge::beginNativeFinalization);
        GameLifecycleEvents.SETTLEMENT_ORDER.register(players ->
                players.sort(Comparator.comparing(p -> HabiRoles.isHabiRole(p, SevenSins.LUST))));
        GameLifecycleEvents.AFTER_WIN_STATS.register(level -> {
            RoleEventDispatcher.INSTANCE.applyPendingPostStatsWinPatch(level);
            MatchEventBridge.onAfterRecordWinStats(level);
        });

        PlayerEliminationEvents.IS_RESTING.register(player -> player instanceof ServerPlayer serverPlayer
                ? EliminatedRestAreaService.isResting(serverPlayer)
                : player.level() != null && player.level().isClientSide() && ClientRestingPlayersState.isResting(player.getUUID()));
        PlayerEliminationEvents.RETURN_FROM_REST_FOR_SKILL.register(player ->
                player instanceof ServerPlayer serverPlayer
                        && EliminatedRestAreaService.tryReturnToSpectatorForSkill(serverPlayer));
        PlayerEliminationEvents.BEFORE_KILL.register(MatchLifecycleHooks::guardWeapons);
        PlayerEliminationEvents.BEFORE_REVIVE.register(player -> {
            EliminatedRestAreaService.prepareUpstreamRevival(player);
            EliminatedRestAreaService.onExplicitUpstreamRevival(player);
        });
        PlayerEliminationEvents.AFTER_REVIVE.register(LustRestrictionService::onRevival);
        PlayerEliminationEvents.PENALTY_HANDLED.register(LustRestrictionService::onPenaltyHandled);
        PlayerEliminationEvents.PENALTY_CLEARED.register((player, message) -> {
            LustRestrictionService.adminExempt(DeathPenaltyComponent.KEY.get(player));
            return LustRestrictionService.adminFeedback(player);
        });
    }

    static final net.minecraft.resources.ResourceLocation DISCONNECT_DEATH_REASON =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("starrailexpress", "disconnected");

    static boolean shouldBlockDisconnectKill(java.util.UUID playerId,
                                             net.minecraft.resources.ResourceLocation reason,
                                             boolean recordedEliminatedInRunningMatch) {
        return playerId != null
                && recordedEliminatedInRunningMatch
                && DISCONNECT_DEATH_REASON.equals(reason);
    }

    private static Kill guardWeapons(Kill attempt) {
        if (attempt == null) return null;
        var victim = attempt.victim();
        var reason = attempt.reason();
        if (victim instanceof ServerPlayer serverVictim
                && shouldBlockDisconnectKill(serverVictim.getUUID(), reason,
                        EliminatedRestAreaService.isRecordedEliminatedInRunningMatch(serverVictim))) {
            return null;
        }
        if (attempt.forced() || reason == null) return attempt;
        if (WrathComponent.isMeleeImmune(victim) && SinDeathReasons.isMeleeWeapon(reason)) return null;
        if (PrideComponent.isPrideWeaponImmune(victim) && !SinDeathReasons.isForcePath(reason)
                && SinDeathReasons.isConventionalWeapon(reason)) {
            if (victim.getHealth() < victim.getMaxHealth()) victim.setHealth(victim.getMaxHealth());
            return null;
        }
        if (FlowerGirlComponent.isMeleeImmune(victim)) {
            String path = reason.getPath();
            if (path.contains("knife") || path.contains("bat") || path.contains("nunchuck")
                    || path.contains("nunchaku") || path.contains("fist") || path.contains("melee")) return null;
        }
        return attempt;
    }

    private static void confirmed(ServerLevel world, java.util.UUID request, boolean started) {
        var gate = ServerMatchContext.GATE;
        var reservation = gate.resolveNative(ServerMatchContext.dimension(world), request);
        if (reservation == null) return;
        try {
            MapVoteLoadCoordinator.onGameStartConfirmed(world, started);
        } catch (RuntimeException | LinkageError error) {
            HabiTrainCore.LOGGER.error("Game start confirmation failed", error);
            try {
                if (gate.isCurrent(reservation)) MapVoteLoadCoordinator.onGameStartConfirmed(world, false);
            } catch (RuntimeException | LinkageError abortError) {
                HabiTrainCore.LOGGER.error("Map vote abort failed", abortError);
            }
        } finally {
            if (!started && gate.isCurrent(reservation)) {
                HabiTrainCore.LOGGER.debug("Releasing aborted start {} round {}", request, reservation.roundId());
                gate.release(reservation);
                ForcedReadyJoinGate.clear();
            }
        }
    }

    private static void onStatus(ServerLevel level, String status) {
        try {
            if ("STOPPING".equals(status)) {
                if (!TestRound.ending(level)) GameEndTransitionCoordinator.onStatusStopping(level);
            } else {
                GameEndTransitionCoordinator.onStatusLeavingStopping(level);
                if ("INACTIVE".equals(status)) TestRound.restoreSettings(level);
            }
        } catch (RuntimeException | LinkageError error) {
            HabiTrainCore.LOGGER.error("Game-end transition notification failed for {}", status, error);
        }
    }
}
