package com.habitrain.core.game.sre.mixin;


import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.habitrain.core.game.sre.role.sins.component.GluttonyComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class CorePlayerAdapterMixin {

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void habitrain$restingPlayersCannotAttackPlayers(Entity target, CallbackInfo ci) {
        if (!(target instanceof Player)) {
            return;
        }
        if ((Object) this instanceof ServerPlayer self
                && EliminatedRestAreaService.isResting(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "getDefaultDimensions", at = @At("RETURN"), cancellable = true)
    private void habitrain$sleepingBody(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        if (pose == Pose.SLEEPING && SlothComponent.isSleepingSloth((Player) (Object) this)) {
            cir.setReturnValue(EntityDimensions.scalable(0.6F, 0.6F).withEyeHeight(0.4F));
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void habitrain$ignoreMeleeDamage(DamageSource source, float amount,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
                && WrathComponent.isMeleeImmune((Player) (Object) this)) {
            cir.setReturnValue(false);
        }
    }


    @Inject(
            method = "eat(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/food/FoodProperties;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN")
    )
    private void habitrain$gluttonyOnEat(Level world, ItemStack stack, FoodProperties food,
                                         CallbackInfoReturnable<ItemStack> cir) {
        if (world == null || world.isClientSide()) return;
        if (food == null) return;
        if (!((Object) this instanceof ServerPlayer serverPlayer)) return;
        if (serverPlayer.isSpectator() || !serverPlayer.isAlive()) return;
        GluttonyComponent.onSuccessfulEat(serverPlayer);
    }

    @Inject(method = "stopSleepInBed", at = @At("HEAD"), cancellable = true)
    private void habitrain$preventWake(boolean immediately, boolean updateLevel, CallbackInfo ci) {
        if (SlothComponent.isSleepingSloth((Player) (Object) this)) {
            ci.cancel();
        }
    }
}
