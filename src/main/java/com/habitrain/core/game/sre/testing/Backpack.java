package com.habitrain.core.game.sre.testing;

import com.habitrain.core.scene.item.HabiAdminItems;
import io.wifi.starrailexpress.cca.ExtraSlotComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Move, never copy, the original stacks across the two SRE resets and role callbacks. */
final class Backpack implements AutoCloseable {
    private final ServerPlayer player;
    private final Map<Integer, ItemStack> slots = new HashMap<>();
    private final Map<ResourceLocation, ItemStack> extras = new HashMap<>();
    private final int selected;

    Backpack(ServerPlayer player, boolean toolOnly) {
        this.player = player;
        var inventory = player.getInventory();
        selected = inventory.selected;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (!stack.isEmpty() && (!toolOnly || stack.is(HabiAdminItems.ROLE_TESTER))) {
                slots.put(i, inventory.removeItemNoUpdate(i));
            }
        }
        if (!toolOnly) {
            var extra = ExtraSlotComponent.KEY.get(player);
            extras.putAll(extra.SLOTS);
            extra.clear();
        }
    }

    @Override public void close() {
        var inventory = player.getInventory();
        var displaced = new ArrayList<ItemStack>();
        slots.forEach((slot, stack) -> {
            displaced.add(inventory.removeItemNoUpdate(slot));
            inventory.setItem(slot, stack);
        });
        var extra = ExtraSlotComponent.KEY.get(player);
        extras.forEach((slot, stack) -> {
            if (extra.hasItem(slot)) displaced.add(extra.getItem(slot));
            extra.setItem(slot, stack);
        });
        if (!extras.isEmpty()) extra.fullSync();
        inventory.selected = selected;
        for (var stack : displaced) if (!stack.isEmpty()) inventory.placeItemBackInInventory(stack);
        inventory.setChanged();
        player.containerMenu.broadcastChanges();
    }
}
