package com.habitrain.core.internal;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * Identifies synthetic server-only players (Carpet bots, QiHai training dummies, Fabric FakePlayer)
 * so JOIN network syncs and round lifecycle side effects do not treat them as real clients.
 */
public final class FakePlayerGuards {

    public static final String FAKE_PLAYER_TAG = "habitrain:fake_player";
    public static final String QIHAI_DUMMY_TAG = "qihai_training_dummy";

    private FakePlayerGuards() {}

    public static boolean isFakePlayer(@Nullable Entity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        if (player instanceof FakePlayer) {
            return true;
        }
        try {
            var tags = player.getTags();
            if (tags.contains(FAKE_PLAYER_TAG) || tags.contains(QIHAI_DUMMY_TAG)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        String className = player.getClass().getName();
        if ("io.qihai.content.entity.TrainingDummyFakePlayer".equals(className)
                || "carpet.patches.EntityPlayerMPFake".equals(className)) {
            return true;
        }
        try {
            if (player.connection != null
                    && player.connection.getClass().getName().endsWith("DummyPlayPacketListener")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
