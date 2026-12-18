package com.habitrain.core.game.sre.role;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HabiBoundItemsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void copiedStackKeepsBindingForAllTransferChecks() {
        var stack = new ItemStack(Items.APPLE);
        HabiBoundItems.INSTANCE.markPermanentBound(stack);
        HabiBoundItems.bindUntil(stack, 10);
        var copy = stack.copy();
        assertTrue(HabiBoundItems.INSTANCE.isDropOrContainerBlocked(copy));
        assertTrue(HabiBoundItems.isForbiddenInBundle(copy));
        assertTrue(HabiBoundItems.isBoundNoSteal(copy));
        assertFalse(HabiBoundItems.isBoundNoDrop(new ItemStack(Items.APPLE)));
    }

    @Test void expiryIsExclusiveAndOnlyExtends() {
        var stack = new ItemStack(Items.APPLE);
        HabiBoundItems.bindUntil(stack, 10);
        HabiBoundItems.bindUntil(stack, 5);
        assertTrue(HabiBoundItems.isMarkedAt(stack, 9));
        assertFalse(HabiBoundItems.isMarkedAt(stack, 10));
        assertThrows(IllegalArgumentException.class, () -> HabiBoundItems.INSTANCE.markTemporaryBound(stack, 0));
        assertThrows(IllegalStateException.class, () -> HabiBoundItems.INSTANCE.markTemporaryBound(stack, 1));
        assertThrows(IllegalArgumentException.class, () -> HabiBoundItems.INSTANCE.markPermanentBound(ItemStack.EMPTY));
    }
}
