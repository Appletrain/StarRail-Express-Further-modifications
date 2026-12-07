package com.habitrain.core.api.spi;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;

import java.util.Set;
import java.util.UUID;

/**
 * 药水效果所有权追踪桥接接口（SPI）。
 *
 * <p>由 {@link com.habitrain.core.internal.CoreSpiRegistrar} 在 bootstrap 期装配，
 * 避免公开 API 包反向依赖 {@code com.habitrain.core.misc.EffectOwnershipTracker}。</p>
 */
public interface EffectOwnershipBridge {

    default void claim(UUID playerUuid, Holder<MobEffect> effect, String source) {
    }

    default boolean release(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return false;
    }

    default boolean releaseIfClaimed(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return false;
    }

    default boolean isClaimedBy(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return false;
    }

    default Set<String> getSources(UUID playerUuid, Holder<MobEffect> effect) {
        return Set.of();
    }

    default void forceClean(UUID playerUuid, String source) {
    }
}
