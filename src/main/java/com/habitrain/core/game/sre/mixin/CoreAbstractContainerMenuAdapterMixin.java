package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.role.HabiBoundItems;
import com.habitrain.core.game.sre.role.HabiRoleItems;
import com.habitrain.core.game.sre.role.sins.item.GreedPouchItem;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
public abstract class CoreAbstractContainerMenuAdapterMixin {
    @Shadow public abstract ItemStack getCarried();

    @Inject(method = "clicked", at = @At("RETURN"))
    private void habitrain$capTransferredDroneBatteries(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer) {
            HabiRoleItems.enforceDroneBatteryCap(serverPlayer);
        }
    }

    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void habitrain$blockBoundItemExport(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        String carriedKey = HabiBoundItems.boundMessageKey(getCarried());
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
        if (blockedKey == null) return;

        ci.cancel();
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable(blockedKey), true);
            serverPlayer.containerMenu.broadcastChanges();
        }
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



    @Inject(
            method = "clicked(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void habitrain$blockGreedPouchExport(int slotId, int button, ClickType clickType,
                                                 Player player, CallbackInfo ci) {
        if (player == null || player.level().isClientSide()) return;
        if (!(player instanceof ServerPlayer sp)) return;

        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        ItemStack carried = getCarried();
        boolean carriedOwn = GreedPouchItem.isBoundPouchOf(sp, carried);

        // THROW with own pouch on cursor
        if (clickType == ClickType.THROW && carriedOwn) {
            cancel(sp, ci);
            return;
        }

        if (slotId < 0) {
            // outside click drops carried
            if (carriedOwn) {
                cancel(sp, ci);
            }
            return;
        }

        if (slotId >= menu.slots.size()) return;
        Slot slot = menu.slots.get(slotId);
        if (slot == null) return;

        ItemStack slotStack = slot.getItem();
        boolean slotOwn = GreedPouchItem.isBoundPouchOf(sp, slotStack);
        boolean slotIsPlayerInv = slot.container == sp.getInventory();

        // Moving own pouch into non-player container
        if (carriedOwn && !slotIsPlayerInv) {
            cancel(sp, ci);
            return;
        }

        // Shift-click own pouch out of player inv into other container.
        // The old `slots.size() > 46` heuristic missed small containers
        // (furnace/brewing stand/hopper), so detect any non-player slot instead.
        if (clickType == ClickType.QUICK_MOVE && slotOwn && slotIsPlayerInv) {
            boolean hasExternalContainer = false;
            for (Slot s : menu.slots) {
                if (s != null && s.container != sp.getInventory()) {
                    hasExternalContainer = true;
                    break;
                }
            }
            if (hasExternalContainer) {
                cancel(sp, ci);
                return;
            }
        }

        // THROW from slot (Q on slot)
        if (clickType == ClickType.THROW && slotOwn) {
            cancel(sp, ci);
            return;
        }

        // SWAP (hotbar keys 1-9 or offhand key F) with an external container slot
        if (clickType == ClickType.SWAP && (button >= 0 && button < 9 || button == 40)) {
            ItemStack swapped = sp.getInventory().getItem(button);
            boolean swappedOwn = GreedPouchItem.isBoundPouchOf(sp, swapped);
            if ((slotOwn || swappedOwn) && !slotIsPlayerInv) {
                cancel(sp, ci);
            }
        }
    }

    private static void cancel(ServerPlayer sp, CallbackInfo ci) {
        ci.cancel();
        sp.displayClientMessage(
                Component.translatable("message.habitrain_core.sin_greed.no_drop"),
                true
        );
        sp.containerMenu.broadcastChanges();
    }
}
