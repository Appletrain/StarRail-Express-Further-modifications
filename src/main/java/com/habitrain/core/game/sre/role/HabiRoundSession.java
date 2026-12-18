package com.habitrain.core.game.sre.role;

import com.habitrain.core.api.match.MatchRoundId;
import com.habitrain.core.api.match.MatchStateApi;
import com.habitrain.core.game.sre.role.shop.AppleShopReconnectStore;
import com.habitrain.core.game.sre.role.sins.component.GreedReconnectStore;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothReconnectStore;
import com.habitrain.core.game.sre.role.sins.component.WrathReconnectStore;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-dimension round identity used to distinguish same-round reconnects from
 * stale player state / bound items left over from a previous round.
 */
public final class HabiRoundSession {
    private static final Logger LOGGER = LoggerFactory.getLogger(HabiRoundSession.class);
    private record Session(String token, @Nullable MatchRoundId round) {}
    private static final Map<ResourceKey<Level>, Session> ROUND_IDS = new ConcurrentHashMap<>();

    private HabiRoundSession() {}

    /**
     * Starts a fresh round in {@code level}, rotating its round ID and clearing
     * round-scoped reconnect snapshots from any previous round in this dimension.
     */
    public static String beginRound(ServerLevel level) {
        if (level == null) return null;
        return beginRound(level.dimension(), level);
    }

    static String beginRound(ResourceKey<Level> dimension, @Nullable ServerLevel level) {
        if (dimension == null) return null;
        MatchRoundId round = MatchStateApi.round(level).orElse(null);
        Session existing = ROUND_IDS.get(dimension);
        if (round != null && existing != null && round.equals(existing.round())) {
            return existing.token(); // A lazy read during startup already allocated this round.
        }
        clearDimensionSnapshots(dimension, level);
        String next = UUID.randomUUID().toString();
        ROUND_IDS.put(dimension, new Session(next, round));
        return next;
    }

    /** Returns the active round ID for {@code level}, allocating lazily if a round is active. */
    public static @Nullable String currentRoundId(@Nullable ServerLevel level) {
        if (level == null) return null;
        ResourceKey<Level> dim = level.dimension();
        if (dim == null) return null;
        Session existing = ROUND_IDS.get(dim);
        MatchRoundId round = MatchStateApi.round(level).orElse(null);
        if (existing != null) {
            if (round != null && existing.round() == null) {
                ROUND_IDS.replace(dim, existing, new Session(existing.token(), round));
            } else if (round != null && !round.equals(existing.round())) {
                LOGGER.warn("Reconnect session mismatch in {} (previous={}, current={})", dim,
                        existing.round(), round);
                // Do not clear reconnect stores on a failed read or during an unconfirmed vote.
                return isRoundActiveSafe(level) ? beginRound(dim, level) : null;
            }
            return existing.token();
        }
        if (isRoundActiveSafe(level)) {
            return ROUND_IDS.computeIfAbsent(dim, ignored -> new Session(UUID.randomUUID().toString(), round)).token();
        }
        return null;
    }

    /** Peeks the current round ID without consulting world components. */
    public static @Nullable String peekRoundId(@Nullable ResourceKey<Level> dimension) {
        Session existing = dimension == null ? null : ROUND_IDS.get(dimension);
        return existing == null ? null : existing.token();
    }

    /** Ends the round in {@code level} and discards its reconnect snapshots. */
    public static void endRound(@Nullable ServerLevel level) {
        if (level == null) return;
        endRound(level.dimension(), level);
    }

    static void endRound(@Nullable ResourceKey<Level> dimension, @Nullable ServerLevel level) {
        if (dimension == null) return;
        ROUND_IDS.remove(dimension);
        clearDimensionSnapshots(dimension, level);
    }

    /** Clears all dimensions' round tokens and reconnect stores (game end / server stop). */
    public static void clearAll() {
        ROUND_IDS.clear();
        try { GreedReconnectStore.clearAll(); } catch (Throwable ignored) {}
        try { WrathReconnectStore.clearAll(); } catch (Throwable ignored) {}
        try { SlothReconnectStore.clearAll(); } catch (Throwable ignored) {}
        try { AppleShopReconnectStore.clearAll(); } catch (Throwable ignored) {}
        try { com.habitrain.core.game.sre.task.MinigameRewardGuard.clearAll(); } catch (Throwable ignored) {}
    }

    private static void clearDimensionSnapshots(ResourceKey<Level> dimension, @Nullable ServerLevel level) {
        try { GreedReconnectStore.resetRound(dimension); } catch (Throwable ignored) {}
        try { WrathReconnectStore.resetRound(dimension); } catch (Throwable ignored) {}
        try {
            if (level != null) {
                SlothComponent.resetRound(level);
            } else {
                SlothReconnectStore.resetRound(dimension);
            }
        } catch (Throwable ignored) {}
        try { AppleShopReconnectStore.resetRound(dimension); } catch (Throwable ignored) {}
        try { com.habitrain.core.game.sre.task.MinigameRewardGuard.resetRound(dimension); } catch (Throwable ignored) {}
    }

    private static boolean isRoundActiveSafe(ServerLevel level) {
        try {
            SREGameWorldComponent gw = SREGameWorldComponent.KEY.get(level);
            if (gw == null) return false;
            var status = gw.getGameStatus();
            return status == SREGameWorldComponent.GameStatus.ACTIVE
                    || status == SREGameWorldComponent.GameStatus.STARTING;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
