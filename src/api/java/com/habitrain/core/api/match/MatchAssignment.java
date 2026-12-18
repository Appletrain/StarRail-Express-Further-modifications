package com.habitrain.core.api.match;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.function.Consumer;

/** Value-only token captured on the server thread before scheduling role-bound work. */
public record MatchAssignment(MatchRoundId round, UUID playerId, long sequence) {
    /** Synchronous check for a player already resolved on the server thread. */
    public boolean isRunningFor(ServerPlayer player) {
        return player != null && playerId.equals(player.getUUID())
                && MatchStateApi.stage(player.serverLevel()) == MatchStage.RUNNING
                && MatchStateApi.assignment(player).filter(this::equals).isPresent();
    }

    /** Re-resolve the player on the server thread. The action must use the supplied live player. */
    public void executeIfRunning(MinecraftServer server, Consumer<ServerPlayer> action) {
        if (server.isStopped()) return;
        server.execute(() -> {
            if (server.isStopped()) return;
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (isRunningFor(player)) action.accept(player);
        });
    }
}
