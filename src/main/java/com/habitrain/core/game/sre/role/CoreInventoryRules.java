package com.habitrain.core.game.sre.role;

import com.habitrain.core.game.sre.role.HabiBoundItems;
import com.habitrain.core.game.sre.role.HabiRoleItems;
import com.habitrain.core.game.sre.role.drone.DroneRules;
import com.habitrain.core.game.sre.role.sins.item.GreedPouchItem;
import io.wifi.starrailexpress.api.registry.InventoryRules;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

/** Item identity and owner checks must also run for a non-owner trying to move a bound item. */
public final class CoreInventoryRules implements InventoryRules {
    @Override public boolean protectsItem(ItemStack stack) {
        return HabiBoundItems.isBoundNoDrop(stack) || GreedPouchItem.isGreedPouch(stack);
    }

    @Override public int capacity(Player player, ItemStack stack) {
        if (!(player instanceof ServerPlayer) || !HabiRoleItems.isDroneBattery(stack)) return stack.getCount();
        int held = HabiRoleItems.countDroneBatteries(player);
        if (player.containerMenu.getCarried() == stack) held -= stack.getCount();
        return DroneRules.spareBatterySpace(held);
    }

    @Override public void afterClick(ServerPlayer player) {
        HabiRoleItems.enforceDroneBatteryCap(player);
    }

    @Override public boolean handleBundle(ItemStack pouch, ItemStack other, Slot slot, Player player, SlotAccess cursor) {
        if (!GreedPouchItem.isGreedPouch(pouch)) {
            if (!HabiBoundItems.isForbiddenInBundle(other)) return false;
            String key = HabiBoundItems.boundMessageKey(other);
            if (!player.level().isClientSide()) player.displayClientMessage(Component.translatable(
                    key != null ? key : "item.habitrain_core.drone_terminal.bound"), true);
            return true;
        }
        if (!GreedPouchItem.isBoundPouchOf(player, pouch)) return true;
        if (other.isEmpty() && GreedPouchItem.storedCount(pouch) == 0) return false;
        if (!slot.allowModification(player)) return true;
        if (other.isEmpty()) {
            if (cursor != null) {
                cursor.set(GreedPouchItem.removeFirst(pouch));
            } else {
                var first = pouch.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY)
                        .itemCopyStream().findFirst().orElse(ItemStack.EMPTY);
                if (first.isEmpty() || !slot.mayPlace(first)) return true;
                ItemStack removed = GreedPouchItem.removeFirst(pouch);
                if (!removed.isEmpty()) slot.setByPlayer(removed);
            }
        } else if (!GreedPouchItem.canStore(other)) {
            if (!player.level().isClientSide()) player.displayClientMessage(
                    Component.translatable("message.habitrain_core.sin_greed.forbidden_item"), true);
            return true;
        } else {
            GreedPouchItem.insert(pouch, other);
        }
        slot.setChanged();
        return true;
    }

    @Override public boolean tooltip(ItemStack pouch, List<Component> lines) {
        if (!GreedPouchItem.isGreedPouch(pouch)) return false;
        lines.add(Component.translatable("item.habitrain_core.greed_pouch.count", GreedPouchItem.storedCount(pouch)));
        return true;
    }

    @Override public int barWidth(ItemStack pouch, int original) {
        return GreedPouchItem.isGreedPouch(pouch)
                ? Math.min(13, 1 + 12 * GreedPouchItem.storedCount(pouch) / GreedPouchItem.CAPACITY) : original;
    }

    @Override public float fullness(ItemStack pouch, float original) {
        return GreedPouchItem.isGreedPouch(pouch)
                ? Math.min(1.0F, (float) GreedPouchItem.storedCount(pouch) / GreedPouchItem.CAPACITY) : original;
    }

    @Override public boolean beforeClick(AbstractContainerMenu menu, Player player, int slotId, int button, ClickType type) {
        String carriedKey = HabiBoundItems.boundMessageKey(menu.getCarried());
        Slot slot = slotId >= 0 && slotId < menu.slots.size() ? menu.slots.get(slotId) : null;
        String slotKey = slot != null ? HabiBoundItems.boundMessageKey(slot.getItem()) : null;
        boolean external = slot != null && slot.container != player.getInventory();
        String swappedKey = (type == ClickType.SWAP && (button >= 0 && button < 9 || button == 40))
                ? HabiBoundItems.boundMessageKey(player.getInventory().getItem(button))
                : null;

        String blockedKey = null;
        if (external) {
            if (carriedKey != null) blockedKey = carriedKey;
            else if (slotKey != null) blockedKey = slotKey;
            else if (swappedKey != null) blockedKey = swappedKey;
        }
        if (blockedKey == null && carriedKey != null && (slotId < 0 || type == ClickType.QUICK_CRAFT)) {
            blockedKey = carriedKey;
        }
        if (blockedKey == null && type == ClickType.THROW && slotKey != null) {
            blockedKey = slotKey;
        }
        if (blockedKey == null && type == ClickType.QUICK_MOVE && slotKey != null
                && hasExternalSlot(menu, player.getInventory())) {
            blockedKey = slotKey;
        }
        if (blockedKey == null) {
            if (!(player instanceof ServerPlayer server) || !protectPouch(menu, server, slot, button, type)) return false;
            blockedKey = "message.habitrain_core.sin_greed.no_drop";
        }

        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable(blockedKey), true);
            serverPlayer.containerMenu.broadcastChanges();
        }
        return true;
    }

    private static boolean protectPouch(AbstractContainerMenu menu, ServerPlayer player, Slot slot, int button, ClickType type) {
        boolean carried = GreedPouchItem.isBoundPouchOf(player, menu.getCarried());
        if (slot == null) return carried;
        boolean own = GreedPouchItem.isBoundPouchOf(player, slot.getItem());
        boolean external = slot.container != player.getInventory();
        if (type == ClickType.THROW && (carried || own)) return true;
        if (external && carried) return true;
        if (type == ClickType.QUICK_MOVE && own && !external) return hasExternalSlot(menu, player.getInventory());
        return type == ClickType.SWAP && external && (button >= 0 && button < 9 || button == 40)
                && (own || GreedPouchItem.isBoundPouchOf(player, player.getInventory().getItem(button)));
    }

    private static boolean hasExternalSlot(AbstractContainerMenu menu, net.minecraft.world.Container playerInventory) {
        java.util.List<Slot> slots = menu.slots;
        for (int i = 0, n = slots.size(); i < n; i++) {
            if (slots.get(i).container != playerInventory) {
                return true;
            }
        }
        return false;
    }

    @Override public boolean blockDrop(ServerPlayer player, ItemStack stack, boolean selected, boolean random, boolean retain) {
        if (HabiBoundItems.isBoundNoDrop(stack)) return selected || restoreBound(player, stack);
        if (!GreedPouchItem.isBoundPouchOf(player, stack)) return false;
        if (selected) notifyNoDrop(player);
        else restorePouch(player, stack, random, retain);
        return true;
    }

    private static boolean restoreBound(ServerPlayer self, ItemStack stack) {
        if (HabiBoundItems.isBoundNoDrop(stack)) {
            if (!stack.isEmpty() && self.isAlive() && !self.isSpectator() && !containsStackReference(self, stack)) {
                ItemStack copy = stack.copy();
                var inv = self.getInventory();
                if (!inv.add(copy)) {
                    int targetSlot = -1;
                    for (int i = 0; i < inv.items.size(); i++) {
                        if (!HabiBoundItems.isBoundNoDrop(inv.items.get(i))) {
                            targetSlot = i;
                            break;
                        }
                    }
                    if (targetSlot >= 0) {
                        ItemStack displaced = inv.items.set(targetSlot, copy);
                        if (!displaced.isEmpty()) {
                            self.drop(displaced, false);
                        }
                    }
                }
                stack.setCount(0);
            }
            return true;
        }
        return false;
    }

    private static boolean containsStackReference(ServerPlayer player, ItemStack stack) {
        var inv = player.getInventory();
        for (ItemStack s : inv.items) if (s == stack) return true;
        for (ItemStack s : inv.armor) if (s == stack) return true;
        for (ItemStack s : inv.offhand) if (s == stack) return true;
        return false;
    }

    private static void restorePouch(ServerPlayer self, ItemStack stack, boolean throwRandomly, boolean retainOwnership) {
        int stillInSlot = -1;
        boolean hasOtherOwnPouch = false;
        for (int i = 0; i < self.getInventory().getContainerSize(); i++) {
            ItemStack s = self.getInventory().getItem(i);
            if (s == stack) {
                stillInSlot = i;
            } else if (GreedPouchItem.isBoundPouchOf(self, s)) {
                hasOtherOwnPouch = true;
            }
        }
        // Safety net: if caller already removed the stack from inv, or is about to clear
        // stillInSlot immediately after drop() returns (e.g. GameMode.killPlayer / dropAll), restore it.
        if (!hasOtherOwnPouch && !stack.isEmpty()) {
            ItemStack copy = stack.copy();
            int preferredSlot = stillInSlot >= 0 ? stillInSlot : 0;
            if (stillInSlot >= 0) {
                boolean rescued = false;
                // 1. Prefer an empty slot before stillInSlot (already visited by 0..N loops, never cleared again).
                for (int j = 0; j < stillInSlot; j++) {
                    if (self.getInventory().getItem(j).isEmpty()) {
                        self.getInventory().setItem(j, copy);
                        rescued = true;
                        break;
                    }
                }
                // 2. If stillInSlot == 0 (default slot) or 0..stillInSlot-1 are full, park in a slot > stillInSlot.
                //    If caller only clears stillInSlot, copy stays in j; if caller loops to j after clearing
                //    stillInSlot, step 1 will move copy back into stillInSlot (which is then empty and < j).
                if (!rescued) {
                    for (int j = stillInSlot + 1; j < self.getInventory().items.size(); j++) {
                        if (self.getInventory().items.get(j).isEmpty()) {
                            self.getInventory().items.set(j, copy);
                            rescued = true;
                            break;
                        }
                    }
                }
                if (!rescued && self.getInventory().offhand.get(0).isEmpty() && stillInSlot != 40) {
                    self.getInventory().offhand.set(0, copy);
                    rescued = true;
                }
                // 3. If all slots are occupied (e.g. stillInSlot == 0 and slots 1..35 + offhand are full),
                //    displace slot 1 so at i = 1 the pouch bounces back into slot 0.
                if (!rescued && self.getInventory().items.size() > 1) {
                    int targetSlot = stillInSlot == 0 ? 1 : 0;
                    ItemStack displaced = self.getInventory().items.get(targetSlot);
                    if (!displaced.isEmpty()) {
                        self.drop(displaced, throwRandomly, retainOwnership);
                    }
                    self.getInventory().items.set(targetSlot, copy);
                }
                if (self.getServer() != null) {
                    self.getServer().tell(new net.minecraft.server.TickTask(
                            self.getServer().getTickCount(),
                            () -> com.habitrain.core.game.sre.role.sins.component.GreedComponent
                                    .ensureSingleBoundPouch(self, copy, preferredSlot)));
                }
            } else if (self.getInventory().add(copy)) {
                stack.setCount(0);
            } else {
                // Inventory full: force the pouch back into slot 0 and preserve
                // the displaced item by dropping it, rather than letting the
                // pouch disappear.
                ItemStack displaced = self.getInventory().getItem(0);
                if (!displaced.isEmpty()) {
                    self.drop(displaced, false, false);
                }
                self.getInventory().setItem(0, copy);
                stack.setCount(0);
            }
        }
        notifyNoDrop(self);
    }

    private static void notifyNoDrop(Player self) {
        if (self instanceof ServerPlayer sp) {
            sp.displayClientMessage(
                    Component.translatable("message.habitrain_core.sin_greed.no_drop"),
                    true
            );
        }
    }
}
