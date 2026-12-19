package com.habitrain.core.game.sre.role;

import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.registry.RoleConversions;
import net.minecraft.server.level.ServerLevel;

/** Kept at the original skill call site so other kinds of role changes do not grant credits. */
public final class NecromancerReviveSupport {
    private NecromancerReviveSupport() {}

    public static boolean onKillerConvertedAway(ServerLevel level, SRERole oldRole, SRERole nextRole) {
        return RoleConversions.creditRevive(level, oldRole, nextRole);
    }
}
