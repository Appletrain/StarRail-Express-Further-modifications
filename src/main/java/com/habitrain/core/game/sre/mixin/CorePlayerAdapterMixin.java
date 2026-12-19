package com.habitrain.core.game.sre.mixin;


import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

}
