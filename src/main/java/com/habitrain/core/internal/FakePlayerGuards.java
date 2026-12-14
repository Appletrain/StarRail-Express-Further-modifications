package com.habitrain.core.internal;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Identifies synthetic server-only players (Carpet bots, QiHai training dummies, Fabric FakePlayer)
 * so JOIN network syncs and round lifecycle side effects do not treat them as real clients.
 */
public final class FakePlayerGuards {

    public static final String FAKE_PLAYER_TAG = "habitrain:fake_player";
    public static final String QIHAI_DUMMY_TAG = "qihai_training_dummy";
    static final String QIHAI_DUMMY_CLASS = "io.qihai.content.entity.TrainingDummyFakePlayer";
    static final String CARPET_FAKE_CLASS = "carpet.patches.EntityPlayerMPFake";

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
        if (QIHAI_DUMMY_CLASS.equals(className) || CARPET_FAKE_CLASS.equals(className)) {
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

    /**
     * Determines whether a synthetic fake player should be blocked as a role skill target.
     *
     * <p>Carpet test bots ({@code carpet.patches.EntityPlayerMPFake}) participate in matches for
     * testing and remain valid skill targets, while QiHai training dummies are blocked only during
     * real running matches (so training-ground practice remains targetable). Generic Fabric
     * {@link FakePlayer}s and {@code habitrain:fake_player}-tagged entities remain blocked.</p>
     */
    public static boolean shouldBlockAsSkillTarget(@Nullable Entity entity, boolean realMatchRunning) {
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        Set<String> tags = null;
        try {
            tags = player.getTags();
        } catch (Throwable ignored) {
        }
        String connectionClass = null;
        try {
            if (player.connection != null) {
                connectionClass = player.connection.getClass().getName();
            }
        } catch (Throwable ignored) {
        }
        return shouldBlockAsSkillTarget(
                player instanceof FakePlayer,
                tags,
                player.getClass().getName(),
                connectionClass,
                realMatchRunning);
    }

    public static boolean shouldBlockAsSkillTarget(
            boolean isFabricFakePlayer,
            @Nullable Set<String> tags,
            @Nullable String className,
            @Nullable String connectionClassName,
            boolean realMatchRunning) {
        if (CARPET_FAKE_CLASS.equals(className)) {
            return false;
        }
        boolean isTrainingDummy = QIHAI_DUMMY_CLASS.equals(className)
                || (tags != null && tags.contains(QIHAI_DUMMY_TAG))
                || (connectionClassName != null && connectionClassName.endsWith("DummyPlayPacketListener"));
        if (isTrainingDummy) {
            return realMatchRunning;
        }
        return isFabricFakePlayer || (tags != null && tags.contains(FAKE_PLAYER_TAG));
    }
}
