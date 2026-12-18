package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.habitrain.core.game.sre.role.sins.component.LustRestrictionService;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Unique;
import com.habitrain.core.game.sre.replay.GlobalMatchSoundRecorder;
import com.habitrain.core.game.sre.role.HabiBoundItems;
import com.habitrain.core.game.sre.role.sins.item.GreedPouchItem;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class CoreServerPlayerAdapterMixin {
    @WrapMethod(method = "playNotifySound")
    private void habitrain$wrapNotifySound(SoundEvent sound, SoundSource source, float volume, float pitch,
                                           Operation<Void> original) {
        GlobalMatchSoundRecorder.enterLevelOrNotifySound();
        try {
            GlobalMatchSoundRecorder.onPlayNotifySound((ServerPlayer) (Object) this, sound, source, volume, pitch);
            original.call(sound, source, volume, pitch);
        } finally {
            GlobalMatchSoundRecorder.exitLevelOrNotifySound();
        }
    }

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


    /**
     * Hotbar Q / Ctrl-Q 入口：在 removeFromSelected 之前拦截。
     */
    @Inject(
            method = "drop(Z)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void habitrain$cancelGreedPouchHotbarDrop(boolean dropEntireStack,
                                                      CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        ItemStack selected = self.getInventory().getSelected();
        if (!GreedPouchItem.isBoundPouchOf(self, selected)) return;
        cir.setReturnValue(false);
        notifyNoDrop(self);
    }

    /**
     * 直接 drop(ItemStack) 路径（含 Inventory.dropAll / 其它调用方）：仍取消实体生成。
     * Hotbar Q 不能只靠这条，见上面 drop(Z)Z。
     */
    @Inject(
            method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void habitrain$cancelGreedPouchDrop(ItemStack stack, boolean throwRandomly,
                                                boolean retainOwnership,
                                                CallbackInfoReturnable<ItemEntity> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (!GreedPouchItem.isBoundPouchOf(self, stack)) return;
        cir.setReturnValue(null);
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

    @Unique private boolean habitrain$wasPhysicalSpectator;
    @Unique private boolean habitrain$wasResting;

    @Inject(method = "setGameMode", at = @At("HEAD"))
    private void habitrain$restoreMatchWorldBeforeUpstreamRevival(GameType gameType,
            CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        habitrain$wasPhysicalSpectator = player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
        habitrain$wasResting = EliminatedRestAreaService.isResting(player);
        if (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL) {
            EliminatedRestAreaService.prepareUpstreamRevival(player);
        }
    }

    // RETURN also covers the already-adventure early return. finishUpstreamRevival
    // is a no-op unless prepareUpstreamRevival marked REVIVING for this UUID.
    @Inject(method = "setGameMode", at = @At("RETURN"))
    private void habitrain$completeUpstreamRevival(GameType gameType, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL) {
            EliminatedRestAreaService.finishUpstreamRevival(player);
            if (habitrain$wasPhysicalSpectator && !EliminatedRestAreaService.isEnteringRest(player)) {
                EliminatedRestAreaService.clearEliminatedOnSpectatorToAdventureRevival(player);
            }
        }
        EliminatedRestAreaService.onPlayerGameModeChanged(player);
        if ((habitrain$wasPhysicalSpectator || habitrain$wasResting)
                && (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL)
                && player.isAlive() && !EliminatedRestAreaService.isEnteringRest(player)) {
            LustRestrictionService.onRevival(player);
        }
    }

    @Inject(method = "stopSleepInBed", at = @At("HEAD"), cancellable = true)
    private void habitrain$preventWake(boolean immediately, boolean updateLevel, CallbackInfo ci) {
        if (SlothComponent.isSleepingSloth((Player) (Object) this)) {
            ci.cancel();
        }
    }
}
