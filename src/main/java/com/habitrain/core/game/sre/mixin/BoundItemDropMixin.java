package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.role.HabiBoundItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class BoundItemDropMixin {
    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void habitrain$keepBoundSelectedItem(boolean entire, CallbackInfoReturnable<Boolean> cir) {
        if (HabiBoundItems.isBoundNoDrop(((ServerPlayer) (Object) this).getInventory().getSelected())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void habitrain$neverDropBoundItem(ItemStack stack, boolean random, boolean retain, CallbackInfoReturnable<ItemEntity> cir) {
        if (HabiBoundItems.isBoundNoDrop(stack)) {
            ServerPlayer self = (ServerPlayer) (Object) this;
            if (!stack.isEmpty() && self.isAlive() && !self.isSpectator() && !habitrain$containsStackReference(self, stack)) {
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
            cir.setReturnValue(null);
        }
    }

    private static boolean habitrain$containsStackReference(ServerPlayer player, ItemStack stack) {
        var inv = player.getInventory();
        for (ItemStack s : inv.items) if (s == stack) return true;
        for (ItemStack s : inv.armor) if (s == stack) return true;
        for (ItemStack s : inv.offhand) if (s == stack) return true;
        return false;
    }
}
