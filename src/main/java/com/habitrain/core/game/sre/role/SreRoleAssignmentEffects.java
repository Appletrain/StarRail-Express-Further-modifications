package com.habitrain.core.game.sre.role;

import com.habitrain.core.role.behavior.RoleEventDispatcher;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SRERoleWorldComponent;
import io.wifi.starrailexpress.contract.role.RoleAssignment;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Server-only adapter. The native component owns the write, rollback and publication. */
public final class SreRoleAssignmentEffects {
    private SreRoleAssignmentEffects() {}

    public static RoleAssignment stage(ServerPlayer player, @Nullable SRERole role) {
        return SRERoleWorldComponent.KEY.get(player.serverLevel()).stageRole(player, role);
    }

    public static void publish(ServerPlayer player, RoleAssignment assignment, boolean record, boolean addStats) {
        assignment.publish(record, addStats, action -> RoleEventDispatcher.runWithoutModdedRoleRemovedDispatch(player, action));
    }
}
