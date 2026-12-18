package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.modifier.virtue.ChastityVirtue;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.habitrain.core.game.sre.role.HabiActionLock;
import com.habitrain.core.game.sre.role.sins.component.GluttonyComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.level.Level;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class CoreLivingEntityAdapterMixin {

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void habitrain$restingPlayersCannotHurtOrBeHurt(DamageSource source, float amount,
            CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof Player victim)) {
            return;
        }
        if (victim instanceof ServerPlayer serverVictim
                && EliminatedRestAreaService.isResting(serverVictim)) {
            cir.setReturnValue(false);
            return;
        }
        Entity attacker = source != null ? source.getEntity() : null;
        if (attacker instanceof ServerPlayer serverAttacker
                && EliminatedRestAreaService.isResting(serverAttacker)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void habitrain$interruptRoleLockOnDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && amount > 0.0F && (Object) this instanceof ServerPlayer player) {
            HabiActionLock.onPlayerDamaged(player);
        }
    }

    @Inject(method = "stopSleeping", at = @At("HEAD"), cancellable = true)
    private void habitrain$keepInducedSleep(CallbackInfo ci) {
        if ((Object) this instanceof Player player && SlothComponent.isSleepingSloth(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), cancellable = true)
    private void habitrain$rejectEffectFromEntity(MobEffectInstance effect, Entity source,
                                                  CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof ServerPlayer player) || effect == null) return;
        var holder = effect.getEffect();
        if (GluttonyComponent.isOrdinaryDebuff(effect) && GluttonyComponent.isGluttony(player)) {
            cir.setReturnValue(false);
            return;
        }
        if (ChastityVirtue.isRegisteredPoison(holder) && ChastityVirtue.hasChastity(player)) {
            cir.setReturnValue(false);
        }
    }

    // Milk skips Player.eat and can consume the stack, so remember its type before finishing.
    @WrapOperation(method = "completeUsingItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;finishUsingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack habitrain$finishDrink(ItemStack stack, Level level, LivingEntity user, Operation<ItemStack> original) {
        boolean milk = stack.getItem() instanceof MilkBucketItem;
        ItemStack result = original.call(stack, level, user);
        if (milk && user instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()) {
            GluttonyComponent.onSuccessfulEat(player);
        }
        return result;
    }
}
