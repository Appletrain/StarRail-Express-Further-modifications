package com.habitrain.core.client.mixin;

import com.habitrain.core.game.sre.role.component.FlowerGirlComponent;
import com.habitrain.core.game.sre.role.sins.component.PrideComponent;
import io.wifi.starrailexpress.game.GameUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class RoleHighlightMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void habitrain$roleHighlight(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() || !(entity instanceof Player target)
                || !GameUtils.isPlayerAliveAndSurvival(target)) return;
        Player viewer = Minecraft.getInstance().player;
        if (viewer == null) return;
        if (PrideComponent.KEY.get(target).isWeaponImmune()
                || (GameUtils.isPlayerAliveAndSurvival(viewer)
                    && FlowerGirlComponent.KEY.get(viewer).highlights(target.getUUID()))) {
            cir.setReturnValue(true);
        }
    }
}
