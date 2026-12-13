package com.habitrain.core.game.sre.rest;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Client-side mirror of the server-authoritative set of players currently occupying the
 * eliminated-player rest area.
 *
 * <p>Intentionally kept free of {@code @Environment(EnvType.CLIENT)} and client-only imports so
 * common Mixins such as {@code RestAreaKillMixin} can query it on the client branch without
 * risking dedicated-server classloading failures, while strictly isolating server state
 * ({@link EliminatedRestAreaService}) from client state in singleplayer JVMs.</p>
 */
public final class ClientRestingPlayersState {

    private static volatile Set<UUID> restingPlayers = Set.of();

    private ClientRestingPlayersState() {
    }

    public static boolean isResting(@Nullable UUID playerId) {
        return playerId != null && restingPlayers.contains(playerId);
    }

    public static Set<UUID> snapshot() {
        return restingPlayers;
    }

    public static void update(@Nullable Collection<UUID> playerIds) {
        restingPlayers = (playerIds == null || playerIds.isEmpty())
                ? Set.of()
                : Set.copyOf(playerIds);
    }

    public static void clear() {
        restingPlayers = Set.of();
    }
}
