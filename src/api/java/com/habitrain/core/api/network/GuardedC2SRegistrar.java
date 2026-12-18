package com.habitrain.core.api.network;

import com.habitrain.core.api.MatchRestStateApi;
import com.habitrain.core.api.role.v2.C2SValidationGuards;
import io.wifi.starrailexpress.contract.role.RoleCatalogBridgeSpi;
import io.wifi.starrailexpress.network.ServerPacketPreconditions;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Register after the payload codec. The handler must still check role, ownership, and action-specific
 * permissions. For block actions supply the same position the handler will operate on.
 */
public final class GuardedC2SRegistrar {
    private GuardedC2SRegistrar() {}

    public static <P extends CustomPacketPayload> void register(CustomPacketPayload.Type<P> type,
            C2SPolicy policy, BiConsumer<ServerPlayer, P> handler) {
        register(type, policy, null, handler);
    }

    public static <P extends CustomPacketPayload> void register(CustomPacketPayload.Type<P> type,
            C2SPolicy policy, Function<P, BlockPos> position, BiConsumer<ServerPlayer, P> handler) {
        Objects.requireNonNull(handler, "handler");
        if ((position != null) != (policy.maxInteractDistanceSq() > 0)) {
            throw new IllegalArgumentException("Position and positive squared distance must be supplied together");
        }
        String channel = type.id().toString();
        if (!ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
            ServerPlayer player = context.player();
            var server = context.server();
            server.execute(() -> {
                if (server.getPlayerList().getPlayer(player.getUUID()) != player || player.isRemoved()
                        || !player.isAlive() || player.isSpectator()) return;
                if (!C2SValidationGuards.allowRateLimited(player.getUUID(), channel, policy.minIntervalMs())) return;
                if (!MatchRestStateApi.isAvailable() || MatchRestStateApi.isResting(player)) return;
                if (!ServerPacketPreconditions.isInRunningMatchAlive(player)
                        && !(policy.access() == C2SPolicy.Access.ALLOW_IN_PLAY_ZONE
                        && RoleCatalogBridgeSpi.isInActivePlayZone(player))) return;
                if (position != null) {
                    BlockPos pos = position.apply(payload);
                    if (pos == null || !policy.permitsDistance(player.distanceToSqr(Vec3.atCenterOf(pos)))
                            || !player.serverLevel().isInWorldBounds(pos) || !player.serverLevel().isLoaded(pos)) return;
                }
                handler.accept(player, payload);
            });
        })) throw new IllegalStateException("Receiver already registered for " + channel);
    }
}
