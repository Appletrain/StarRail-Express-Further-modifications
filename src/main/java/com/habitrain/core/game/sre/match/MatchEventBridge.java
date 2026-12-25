package com.habitrain.core.game.sre.match;

import io.wifi.starrailexpress.contract.match.GameLifecycleEvents.FinalizationScope;
import io.wifi.starrailexpress.contract.match.MatchCheckpointEvents;
import com.habitrain.core.api.match.MatchEvents;
import com.habitrain.core.api.match.MatchRollbackEvents;
import com.habitrain.core.api.match.MatchSettlement;
import com.habitrain.core.game.sre.map.MapVoteLoadCoordinator;
import com.habitrain.core.game.sre.mode.ForcedReadyJoinGate;
import com.habitrain.core.internal.FailurePolicy;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.event.OnGameEnd;
import io.wifi.starrailexpress.event.OnGameStarted;
import io.wifi.starrailexpress.game.GameUtils;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Bridges SRE {@code OnGameStarted}/{@code OnGameEnd} onto public {@link MatchEvents}.
 *
 * <p>When invoked inside {@code GameUtils.finalizeGame}, settlement construction is deferred
 * until immediately after {@code GameMode#recordWinStats} (and {@code LustFollowVictoryMixin})
 * so {@code SREGameRoundEndComponent#didWin} is populated while round-end CCA and roles are still live.</p>
 */
public final class MatchEventBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|MatchEventBridge");
    private static final Set<ResourceKey<Level>> FINALIZING_LEVELS = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceKey<Level>> PENDING_ROUND_END = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceKey<Level>> DELIVERED_ROUND_END = ConcurrentHashMap.newKeySet();
    /** Internal phases: winner observers run before any round-state cleanup. */
    public static final Event<MatchEvents.RoundEnded> WINNERS_FINALIZED = settlementEvent();
    public static final Event<RoundCleanup> CLEANUP = EventFactory.createArrayBacked(RoundCleanup.class,
            listeners -> (level, published) -> {
                for (RoundCleanup listener : listeners) {
                    try { listener.run(level, published); }
                    catch (Throwable failure) {
                        FailurePolicy.rethrowIfFatal(failure);
                        LOGGER.error("Internal round cleanup failed", failure);
                    }
                }
            });
    private static boolean registered;
    private static boolean checkpointBridgeRegistered;

    private MatchEventBridge() {}

    /** Bridges L1 {@link MatchCheckpointEvents} onto public L2 {@link MatchRollbackEvents}. */
    public static synchronized void registerCheckpointBridge() {
        if (checkpointBridgeRegistered) {
            return;
        }
        checkpointBridgeRegistered = true;
        MatchCheckpointEvents.CAPTURED.register((windowId, level) -> {
            if (com.habitrain.core.api.role.v3.state.RoleStateApi.instance()
                    instanceof com.habitrain.core.role.state.RoleStateServiceImpl stateSvc) {
                stateSvc.captureRollbackWindow(windowId);
            }
            MatchRollbackEvents.SNAPSHOT.invoker().onRollbackSnapshot(windowId, level);
        });
        MatchCheckpointEvents.RESTORED.register((windowId, level, restoredPlayers) -> {
            if (com.habitrain.core.api.role.v3.state.RoleStateApi.instance()
                    instanceof com.habitrain.core.role.state.RoleStateServiceImpl stateSvc) {
                stateSvc.restoreRollbackWindow(windowId, restoredPlayers);
            }
            MatchRollbackEvents.RESTORE.invoker().onRollbackRestore(windowId, level, restoredPlayers);
        });
        MatchCheckpointEvents.DISCARDED.register((windowId, level) -> {
            if (com.habitrain.core.api.role.v3.state.RoleStateApi.instance()
                    instanceof com.habitrain.core.role.state.RoleStateServiceImpl stateSvc) {
                stateSvc.discardRollbackWindow(windowId);
            }
            MatchRollbackEvents.DISCARD.invoker().onRollbackDiscard(windowId, level);
        });
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        try {
            registerCheckpointBridge();
            OnGameStarted.EVENT.register(level -> {
                if (level == null) {
                    return;
                }
                FINALIZING_LEVELS.remove(level.dimension());
                PENDING_ROUND_END.remove(level.dimension());
                DELIVERED_ROUND_END.remove(level.dimension());
                // SRE fires this during INITIATING; the ACTIVE tick releases the reconnect roster.
                MatchEvents.STARTED.invoker().onMatchStarted(level);
            });
            OnGameEnd.EVENT.register((level, game) -> {
                if (level == null) {
                    return;
                }
                ResourceKey<Level> dim = level.dimension();
                if (FINALIZING_LEVELS.contains(dim)) {
                    PENDING_ROUND_END.add(dim);
                    return;
                }
                var reservation = ServerMatchContext.nativeReservation(level);
                try { dispatchRoundEnded(level, game); }
                finally { ServerMatchContext.GATE.release(reservation); }
            });
            LOGGER.info("Registered MatchEvents bridge (OnGameStarted/OnGameEnd)");
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            LOGGER.error("Failed to register MatchEvents bridge", t);
        }
    }

    public static boolean beginNativeFinalization(ServerLevel level, FinalizationScope scope) {
        var dimension = level.dimension();
        var reservation = ServerMatchContext.nativeReservation(level);
        boolean initializing = reservation != null && reservation.phase() == SingleMatchGate.Phase.STARTING
                && !GameUtils.isGameStarted;
        if (!FINALIZING_LEVELS.add(dimension)) return false;
        scope.onFinish(completed -> {
            boolean ended = PENDING_ROUND_END.remove(dimension);
            try {
                if (reservation != null && !ServerMatchContext.GATE.isCurrent(reservation)) return;
                boolean aborted = initializing && !ended;
                try {
                    if (reservation != null) {
                        ForcedReadyJoinGate.clear();
                        MapVoteLoadCoordinator.finishNativeRound(level, aborted);
                    }
                } finally {
                    if (ended && completed) dispatchRoundEnded(level, null);
                    else if ((ended || reservation != null) && (DELIVERED_ROUND_END.add(dimension) || aborted)) {
                        CLEANUP.invoker().run(level, false);
                    }
                }
            } finally {
                FINALIZING_LEVELS.remove(dimension);
                ServerMatchContext.GATE.release(reservation);
            }
        });
        if (reservation != null) {
            ServerMatchContext.GATE.transition(reservation.dimension(), SingleMatchGate.Phase.SETTLING);
        }
        return true;
    }

    public static void onAfterRecordWinStats(ServerLevel level) {
        if (PENDING_ROUND_END.contains(level.dimension())) dispatchRoundEnded(level, null);
    }

    private static void dispatchRoundEnded(ServerLevel level, @Nullable SREGameWorldComponent game) {
        if (!DELIVERED_ROUND_END.add(level.dimension())) return;
        com.habitrain.core.role.behavior.RoleEventDispatcher.INSTANCE.applyPendingPostStatsWinPatch(level);
        dispatchSettlement(() -> MatchSettlementFactory.fromRecordedStats(level,
                game == null ? SREGameWorldComponent.KEY.get(level) : game), settlement -> {
            try { GameEndTransitionCoordinator.onWinStatsRecorded(level, settlement); }
            catch (Throwable failure) {
                FailurePolicy.rethrowIfFatal(failure);
                LOGGER.error("Could not update the settlement transition", failure);
            }
            WINNERS_FINALIZED.invoker().onRoundEnded(level, settlement);
            MatchEvents.ROUND_ENDED.invoker().onRoundEnded(level, settlement);
        }, published -> CLEANUP.invoker().run(level, published));
    }

    static void dispatchSettlement(Supplier<MatchSettlement> snapshot, Consumer<MatchSettlement> publish, Consumer<Boolean> cleanup) {
        boolean published = false;
        try {
            publish.accept(snapshot.get());
            published = true;
        } catch (Throwable failure) {
            FailurePolicy.rethrowIfFatal(failure);
            LOGGER.error("Could not publish native round settlement", failure);
        } finally {
            cleanup.accept(published);
        }
    }

    @FunctionalInterface
    public interface RoundCleanup {
        void run(ServerLevel level, boolean settlementPublished);
    }

    static Event<MatchEvents.RoundEnded> settlementEvent() {
        return EventFactory.createArrayBacked(MatchEvents.RoundEnded.class, listeners -> (level, settlement) -> {
            for (MatchEvents.RoundEnded listener : listeners) {
                try { listener.onRoundEnded(level, settlement); }
                catch (Throwable failure) {
                    com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(failure);
                    LOGGER.error("Internal settlement listener failed", failure);
                }
            }
        });
    }

    public static void resetAll() {
        FINALIZING_LEVELS.clear();
        PENDING_ROUND_END.clear();
        DELIVERED_ROUND_END.clear();
    }
}

