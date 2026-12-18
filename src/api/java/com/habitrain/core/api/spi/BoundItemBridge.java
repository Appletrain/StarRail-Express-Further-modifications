package com.habitrain.core.api.spi;

import net.minecraft.world.item.ItemStack;

/** Shared policy used by the server's drop, inventory, bundle and theft checks. */
public interface BoundItemBridge {
    void markPermanentBound(ItemStack stack);
    void markTemporaryBound(ItemStack stack, int durationTicks);
    boolean isDropOrContainerBlocked(ItemStack stack);
}
