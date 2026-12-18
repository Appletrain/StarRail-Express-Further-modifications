package com.habitrain.core.api.item;

import com.habitrain.core.api.spi.CoreSpi;
import net.minecraft.world.item.ItemStack;

/** Server-side binding. Marks survive stack copies and saves. Call after Core initialization. */
public final class BoundItemApi {
    private BoundItemApi() {}

    public static void markPermanentBound(ItemStack stack) {
        CoreSpi.boundItems().markPermanentBound(stack);
    }

    /** On the server thread, extend a binding by game time without shortening an existing one. */
    public static void markTemporaryBound(ItemStack stack, int durationTicks) {
        CoreSpi.boundItems().markTemporaryBound(stack, durationTicks);
    }

    public static boolean isDropOrContainerBlocked(ItemStack stack) {
        return CoreSpi.boundItems().isDropOrContainerBlocked(stack);
    }
}
