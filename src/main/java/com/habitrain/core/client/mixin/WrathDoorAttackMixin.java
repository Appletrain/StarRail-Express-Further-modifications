package com.habitrain.core.client.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import com.habitrain.core.api.client.input.ClientInputLockApi;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Adventure restrictions run BEFORE Fabric's AttackBlockCallback in Minecraft 1.21.1. */
@Mixin(MultiPlayerGameMode.class)
public abstract class WrathDoorAttackMixin {
    @WrapOperation(method = "startDestroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;blockActionRestricted(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/GameType;)Z"))
    private boolean habitrain$allowBerserkDoorAttack(LocalPlayer player, Level level, BlockPos pos,
                                                    GameType gameType, Operation<Boolean> original) {
        if (gameType == GameType.ADVENTURE && WrathComponent.canPryDoorWithBat(player, pos)) {
            return false;
        }
        return original.call(player, level, pos, gameType);
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void habitrain$deferAttack(Player player, Entity target, CallbackInfo ci) {
        var mode = (MultiPlayerGameMode) (Object) this;
        if (ClientInputLockApi.blocksItem(null) || ClientInputLockApi.defer(() -> mode.attack(player, target))) ci.cancel();
    }

    @Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
    private void habitrain$deferRelease(Player player, CallbackInfo ci) {
        var mode = (MultiPlayerGameMode) (Object) this;
        if (ClientInputLockApi.defer(() -> mode.releaseUsingItem(player))) ci.cancel();
    }

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void habitrain$deferUse(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        var mode = (MultiPlayerGameMode) (Object) this;
        if (ClientInputLockApi.blocksItem(hand) || ClientInputLockApi.defer(() -> mode.useItem(player, hand))) cir.setReturnValue(InteractionResult.PASS);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void habitrain$deferUseOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                     CallbackInfoReturnable<InteractionResult> cir) {
        var mode = (MultiPlayerGameMode) (Object) this;
        if (ClientInputLockApi.defer(() -> mode.useItemOn(player, hand, hit))) cir.setReturnValue(InteractionResult.PASS);
    }
}
