package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.role.RolePropCombatHelper;
import io.wifi.starrailexpress.network.original.GunShootPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.init.ModItems;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GunShootPayload.Receiver.class, remap = false)
public abstract class RolePropOnceRevolverMixin {
    // Runs on the authoritative gun packet once checks pass and before hurtAndBreak clears the 1-durability gun.
    @Inject(method = "receive(Lio/wifi/starrailexpress/network/original/GunShootPayload;Lnet/fabricmc/fabric/api/networking/v1/ServerPlayNetworking$Context;)V",
            at = @At(value = "FIELD", target = "Lio/wifi/starrailexpress/index/TMMSounds;ITEM_REVOLVER_SHOOT:Lnet/minecraft/sounds/SoundEvent;"))
    private void habitrain$onceRevolverRolePropHit(GunShootPayload payload, ServerPlayNetworking.Context context,
                                                   CallbackInfo ci) {
        ServerPlayer shooter = context.player();
        if (shooter.getMainHandItem().is(ModItems.ONCE_REVOLVER)) {
            RolePropCombatHelper.onRangedHit(shooter, payload.target(), 15.0D);
        }
    }
}
