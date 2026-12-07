package com.habitrain.core.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** INIT can run before Minecraft exposes the new play listener through getConnection(). */
@Environment(EnvType.CLIENT)
public final class ClientConnectionSession {
    private static volatile ClientPacketListener active;
    private ClientConnectionSession() {}
    public static synchronized void begin(ClientPacketListener handler) { active = handler; }
    public static boolean isCurrent(ClientPacketListener handler) { return active == handler; }
    public static synchronized boolean disconnect(ClientPacketListener handler) {
        if (active != handler) return false;
        active = null;
        return true;
    }
    public static boolean isDisconnected() { return active == null; }

    public static void executeIfConnected(ClientPlayNetworking.Context context, Runnable task) {
        var player = context.player();
        var expected = player != null ? player.connection : context.client().getConnection();
        if (expected == null) expected = active;
        final var target = expected;
        context.client().execute(() -> {
            if (target != null && isCurrent(target) && context.client().getConnection() == target
                    && target.getConnection().isConnected()) task.run();
        });
    }
}
