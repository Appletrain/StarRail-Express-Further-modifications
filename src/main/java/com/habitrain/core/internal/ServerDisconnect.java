package com.habitrain.core.internal;

import com.habitrain.core.game.sre.match.ServerMatchContext;
import com.habitrain.core.game.sre.match.SingleMatchGate;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.resources.ResourceLocation;

/** Serialize server-owned cleanup with ticks, preserving Fabric listener registration order. */
public final class ServerDisconnect {
    private ServerDisconnect() {}

    public static void connection(ServerPlayConnectionEvents.Disconnect callback) {
        register(Event.DEFAULT_PHASE, false, callback);
    }

    public static void round(ServerPlayConnectionEvents.Disconnect callback) {
        register(Event.DEFAULT_PHASE, true, callback);
    }

    public static void orderAfterDefault(ResourceLocation phase) {
        ServerPlayConnectionEvents.DISCONNECT.addPhaseOrdering(Event.DEFAULT_PHASE, phase);
    }

    public static void round(ResourceLocation phase, ServerPlayConnectionEvents.Disconnect callback) {
        register(phase == null ? Event.DEFAULT_PHASE : phase, true, callback);
    }

    static boolean owns(SingleMatchGate gate, SingleMatchGate.Snapshot before, boolean inRound) {
        var current = gate.snapshot();
        if (!before.serverId().equals(current.serverId())) return false;
        // A lobby callback also expires when an intervening round has already ended.
        return !inRound || before == current || gate.isCurrent(before);
    }

    private static void register(ResourceLocation phase, boolean inRound, ServerPlayConnectionEvents.Disconnect callback) {
        ServerPlayConnectionEvents.DISCONNECT.register(phase, (handler, server) -> {
            var player = handler.player;
            if (player == null) return;
            var level = player.serverLevel();
            var gate = ServerMatchContext.GATE;
            var before = gate.snapshot();
            // channelInactive may run on a network thread. Resolve the UUID only on the server thread.
            server.execute(() -> {
                if (!server.isSameThread() || handler.player != player || player.connection != handler) return;
                if (!owns(gate, before, inRound)) return;
                if (inRound && (player.level() != level || server.getLevel(level.dimension()) != level)) return;
                var current = server.getPlayerList().getPlayer(player.getUUID());
                if (current == null || current == player) callback.onPlayDisconnect(handler, server);
            });
        });
    }
}
