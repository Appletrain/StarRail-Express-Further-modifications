package com.habitrain.core.api.role.v2;

import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.network.ServerPacketPreconditions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Shared server-authoritative C2S validation helpers for HabiTrain ecosystem addons (v2.1).
 */
public final class C2SValidationGuards {

    private C2SValidationGuards() {}

    public static boolean allowRateLimited(UUID playerUuid, String channel, long minIntervalMs) {
        return playerUuid != null && channel != null
                && ServerPacketPreconditions.allowRateLimited(playerUuid, channel, minIntervalMs);
    }

    public static boolean isAliveSurvivalParticipant(@Nullable ServerPlayer player) {
        return player != null && !player.isRemoved() && GameUtils.isPlayerAliveAndSurvival(player);
    }

    public static <T extends BlockEntity> @Nullable T requireReachableBlockEntity(
            @Nullable ServerPlayer player, @Nullable BlockPos pos, Class<T> type, double maxDistance) {
        if (player == null || pos == null || type == null) return null;
        return ServerPacketPreconditions.requireLoadedReachableBlockEntity(player, pos, maxDistance, true, type);
    }
}
