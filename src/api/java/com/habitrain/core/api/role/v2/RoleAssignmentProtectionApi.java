package com.habitrain.core.api.role.v2;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-round protection registry shared across role-assignment hooks during
 * {@code OnGamePlayerRolesConfirm}. Mods that guarantee an exact role or bound
 * companion (such as Lottery self-select cards or admin prebooks) register the
 * protected player UUIDs here so later confirmation listeners do not overwrite
 * their slots or strip their companions.
 *
 * <p>Core resets the registry around round start, round end and server stop.</p>
 */
public final class RoleAssignmentProtectionApi {

    private static final Set<UUID> PROTECTED_PLAYERS = ConcurrentHashMap.newKeySet();

    private RoleAssignmentProtectionApi() {
    }

    /** Marks a single player as protected for the current role-confirmation pass. */
    public static void markProtected(@Nullable UUID playerId) {
        if (playerId != null) {
            PROTECTED_PLAYERS.add(playerId);
        }
    }

    /** Marks every non-null UUID in {@code playerIds} as protected for the current pass. */
    public static void markAllProtected(@Nullable Collection<UUID> playerIds) {
        if (playerIds == null || playerIds.isEmpty()) {
            return;
        }
        for (UUID playerId : playerIds) {
            if (playerId != null) {
                PROTECTED_PLAYERS.add(playerId);
            }
        }
    }

    /** Returns {@code true} if {@code playerId} was protected during this pass. */
    public static boolean isProtected(@Nullable UUID playerId) {
        return playerId != null && PROTECTED_PLAYERS.contains(playerId);
    }

    /** Returns an immutable snapshot of all protected player UUIDs. */
    public static Set<UUID> snapshot() {
        return Set.copyOf(PROTECTED_PLAYERS);
    }

    /** Clears all protected player entries between rounds. */
    public static void clearRound() {
        PROTECTED_PLAYERS.clear();
    }
}
