package com.habitrain.core.api.match;

/**
 * Grant / settlement faction bucket. Distinct from {@code RoleFaction} (which
 * includes vigilante/mafia tags used for queries).
 */
public enum MatchWinFaction {
    PASSENGER,
    KILLER,
    NEUTRAL;

    public static MatchWinFaction fromRoleFlags(
            boolean neutrals,
            boolean customWinner,
            boolean neutralForInnocent,
            boolean neutralForKiller,
            boolean killer,
            boolean killerTeam,
            boolean canUseKiller,
            boolean mafiaTeam) {
        if (neutrals
                || customWinner
                || (neutralForInnocent && neutralForKiller && !killerTeam && !canUseKiller)) {
            return NEUTRAL;
        }
        if (killer || killerTeam || canUseKiller || mafiaTeam) {
            return KILLER;
        }
        return PASSENGER;
    }
}
