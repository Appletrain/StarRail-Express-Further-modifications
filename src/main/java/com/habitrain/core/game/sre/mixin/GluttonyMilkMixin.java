package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.role.sins.component.GluttonyComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MilkBucketItem.class)
public abstract class GluttonyMilkMixin {
    // Milk skips Player.eat. Roll only after vanilla finishes removing effects.
    @Inject(method = "finishUsingItem", at = @At("RETURN"))
    private void habitrain$afterMilk(ItemStack stack, Level level, LivingEntity user,
                                     CallbackInfoReturnable<ItemStack> cir) {
        if (user instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()) {
            GluttonyComponent.onSuccessfulEat(player);
        }
    }
}
