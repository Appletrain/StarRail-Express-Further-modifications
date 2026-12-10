package com.habitrain.core.mixin;

import com.bawnorton.mixinsquared.api.MixinCanceller;

import java.util.List;

/**
 * Cancels legacy upstream UI overlay mixins that are superseded by {@code habitrain_core}'s
 * integrated Sleeper-Train UI components.
 *
 * <p>Lives in the non-managed {@code com.habitrain.core.mixin} plugin package (alongside
 * {@link HabiMixinPlugin}) and never imports or references {@code @Mixin} classes directly.</p>
 */
public final class HabiUpstreamUiMixinCanceller implements MixinCanceller {

    public static final String UPSTREAM_INVENTORY_INTRO_MIXIN =
            "org.agmas.noellesroles.mixin.client.general.InventoryIntroductionRenderer";

    @Override
    public boolean shouldCancel(List<String> targetClassNames, String mixinClassName) {
        return UPSTREAM_INVENTORY_INTRO_MIXIN.equals(mixinClassName);
    }
}
