package com.habitrain.core.misc;

import com.habitrain.core.api.spi.EffectOwnershipBridge;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;

import java.util.Set;
import java.util.UUID;

/** {@link EffectOwnershipBridge} 实现：转发至 {@link EffectOwnershipTracker}。 */
public final class EffectOwnershipBridgeImpl implements EffectOwnershipBridge {

    public static final EffectOwnershipBridgeImpl INSTANCE = new EffectOwnershipBridgeImpl();

    private EffectOwnershipBridgeImpl() {}

    @Override
    public void claim(UUID playerUuid, Holder<MobEffect> effect, String source) {
        EffectOwnershipTracker.claim(playerUuid, effect, source);
    }

    @Override
    public boolean release(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return EffectOwnershipTracker.release(playerUuid, effect, source);
    }

    @Override
    public boolean releaseIfClaimed(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return EffectOwnershipTracker.releaseIfClaimed(playerUuid, effect, source);
    }

    @Override
    public boolean isClaimedBy(UUID playerUuid, Holder<MobEffect> effect, String source) {
        return EffectOwnershipTracker.isClaimedBy(playerUuid, effect, source);
    }

    @Override
    public Set<String> getSources(UUID playerUuid, Holder<MobEffect> effect) {
        return EffectOwnershipTracker.getSources(playerUuid, effect);
    }

    @Override
    public void forceClean(UUID playerUuid, String source) {
        EffectOwnershipTracker.forceClean(playerUuid, source);
    }
}
