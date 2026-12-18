package com.habitrain.core.game.sre.role;

import com.habitrain.core.api.spi.BoundItemBridge;
import com.habitrain.core.role.state.RuntimeRoleServer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import com.habitrain.core.game.sre.role.idiot.IdiotEggItem;
import com.habitrain.core.game.sre.role.idiot.IdiotService;
import com.habitrain.core.game.sre.role.sins.item.GreedPouchItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Centralized bound-item policy for role-bound items so drop, external container,
 * vanilla bundle insertion, and theft protections stay consistent in one place.
 */
public final class HabiBoundItems implements BoundItemBridge {
    public static final HabiBoundItems INSTANCE = new HabiBoundItems();
    private static final String BOUND_UNTIL = "habitrain_core:bound_until";

    private HabiBoundItems() {}

    @Override public void markPermanentBound(ItemStack stack) {
        bindUntil(stack, Long.MAX_VALUE);
    }

    @Override public void markTemporaryBound(ItemStack stack, int durationTicks) {
        if (durationTicks <= 0) throw new IllegalArgumentException("durationTicks must be positive");
        var server = RuntimeRoleServer.INSTANCE.server();
        if (server == null || !server.isSameThread()) {
            throw new IllegalStateException("Temporary binding requires the server thread");
        }
        bindUntil(stack, Math.addExact(server.overworld().getGameTime(), durationTicks));
    }

    @Override public boolean isDropOrContainerBlocked(ItemStack stack) {
        return isBoundNoDrop(stack);
    }

    static void bindUntil(ItemStack stack, long exclusiveTick) {
        if (stack.isEmpty()) throw new IllegalArgumentException("Cannot bind an empty stack");
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag ->
                tag.putLong(BOUND_UNTIL, Math.max(tag.getLong(BOUND_UNTIL), exclusiveTick)));
    }

    static boolean isMarkedAt(ItemStack stack, long tick) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(BOUND_UNTIL) && data.copyTag().getLong(BOUND_UNTIL) > tick;
    }

    private static boolean isMarked(ItemStack stack) {
        // Only the server decides temporary expiry. Remote clients let the server correct predictions.
        var server = RuntimeRoleServer.INSTANCE.server();
        long now = server != null && server.isSameThread() ? server.overworld().getGameTime() : Long.MAX_VALUE - 1;
        return isMarkedAt(stack, now);
    }

    /**
     * Items that must never be dropped onto the ground or moved into external containers.
     */
    public static boolean isBoundNoDrop(@Nullable ItemStack stack) {
        return boundMessageKey(stack) != null;
    }

    /**
     * Returns the localization key to display when a bound item transfer/drop is blocked,
     * or {@code null} if the stack is not bound.
     */
    public static @Nullable String boundMessageKey(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        if (isMarked(stack)) return "item.habitrain_core.bound";
        if (IdiotService.isEgg(stack)) {
            return "item.habitrain_core.idiot_egg.bound";
        }
        if (HabiRoleItems.isDroneTerminal(stack) || HabiRoleItems.isDroneBattery(stack)) {
            return "item.habitrain_core.drone_terminal.bound";
        }
        return null;
    }

    /**
     * Items that must never be placed inside any {@code BundleItem} (vanilla bundle or Greed pouch),
     * preventing carry-cap bypasses and ensuring {@code reclaim*} cleanup always finds them.
     */
    public static boolean isForbiddenInBundle(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return isMarked(stack)
                || stack.getItem() instanceof IdiotEggItem
                || IdiotService.isEgg(stack)
                || GreedPouchItem.isGreedPouch(stack)
                || HabiRoleItems.isDroneTerminal(stack)
                || HabiRoleItems.isDroneBattery(stack)
                || HabiRoleItems.isDroneFakeKnife(stack)
                || HabiRoleItems.isScapegoatKnife(stack);
    }

    /**
     * Items that cannot be stolen by Thief-type skills.
     */
    public static boolean isBoundNoSteal(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return isMarked(stack)
                || stack.getItem() instanceof IdiotEggItem
                || IdiotService.isEgg(stack)
                || HabiRoleItems.isDroneTerminal(stack)
                || HabiRoleItems.isDroneBattery(stack);
    }
}
