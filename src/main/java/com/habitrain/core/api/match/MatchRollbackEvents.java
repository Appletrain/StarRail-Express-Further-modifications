package com.habitrain.core.api.match;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.UUID;

/**
 * 局内时间/状态回溯事件（供下游对局经济流水、统计等记录在「假世真界」等整体回溯时同步建立与还原检查点）。
 *
 * <p>监听器仅应在 {@code ModInitializer.onInitialize()} 中注册一次。</p>
 */
public final class MatchRollbackEvents {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|MatchRollbackEvents");

    private MatchRollbackEvents() {}

    @SuppressWarnings("removal")
    public static final Event<Snapshot> SNAPSHOT = EventFactory.createArrayBacked(
            Snapshot.class,
            listeners -> (windowId, level) -> {
                for (Snapshot listener : listeners) {
                    try {
                        listener.onRollbackSnapshot(windowId, level);
                    } catch (VirtualMachineError | ThreadDeath | LinkageError fatal) {
                        throw fatal;
                    } catch (Throwable t) {
                        LOGGER.error("MatchRollbackEvents.SNAPSHOT listener failed", t);
                    }
                }
            });

    @SuppressWarnings("removal")
    public static final Event<Restore> RESTORE = EventFactory.createArrayBacked(
            Restore.class,
            listeners -> (windowId, level, restoredPlayers) -> {
                Set<UUID> safePlayers = restoredPlayers == null ? Set.of() : Set.copyOf(restoredPlayers);
                for (Restore listener : listeners) {
                    try {
                        listener.onRollbackRestore(windowId, level, safePlayers);
                    } catch (VirtualMachineError | ThreadDeath | LinkageError fatal) {
                        throw fatal;
                    } catch (Throwable t) {
                        LOGGER.error("MatchRollbackEvents.RESTORE listener failed", t);
                    }
                }
            });

    @SuppressWarnings("removal")
    public static final Event<Discard> DISCARD = EventFactory.createArrayBacked(
            Discard.class,
            listeners -> (windowId, level) -> {
                for (Discard listener : listeners) {
                    try {
                        listener.onRollbackDiscard(windowId, level);
                    } catch (VirtualMachineError | ThreadDeath | LinkageError fatal) {
                        throw fatal;
                    } catch (Throwable t) {
                        LOGGER.error("MatchRollbackEvents.DISCARD listener failed", t);
                    }
                }
            });

    @FunctionalInterface
    public interface Snapshot {
        void onRollbackSnapshot(UUID windowId, ServerLevel level);
    }

    @FunctionalInterface
    public interface Restore {
        void onRollbackRestore(UUID windowId, ServerLevel level, Set<UUID> restoredPlayers);
    }

    @FunctionalInterface
    public interface Discard {
        void onRollbackDiscard(UUID windowId, @Nullable ServerLevel level);
    }
}
