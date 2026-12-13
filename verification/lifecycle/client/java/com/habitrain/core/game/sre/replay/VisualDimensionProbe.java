package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.network.replay.VisualPackets;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Server thread only. Exercise the real recorder and Fabric payloads in a disposable test world. */
public final class VisualDimensionProbe {
    private MatchVisualRecorder recorder;
    private Vec3 origin;

    public void start(ServerLevel world) {
        var player = world.players().getFirst();
        if (!ServerPlayNetworking.canSend(player, VisualPackets.Pause.TYPE)) {
            throw new AssertionError("Client did not register visual_pause");
        }
        origin = player.position();
        recorder = new MatchVisualRecorder(UUID.randomUUID(), new SceneBounds(0, 0, 0, 32, 32, 32));
        recorder.join(player);
    }

    public void leave(ServerLevel world) {
        var player = world.players().getFirst();
        player.teleportTo(world.getServer().getLevel(Level.NETHER), 0.5, 130, 0.5, 0, 0);
        recorder.leave(player, 1);
    }

    public void rejoin(ServerLevel world) {
        var player = world.getServer().getLevel(Level.NETHER).players().getFirst();
        player.teleportTo(world, origin.x, origin.y, origin.z, 0, 0);
        recorder.join(player);
    }

    public void finish(ServerLevel world) {
        recorder.stop(world, 3);
        recorder = null;
        origin = null;
    }
}
