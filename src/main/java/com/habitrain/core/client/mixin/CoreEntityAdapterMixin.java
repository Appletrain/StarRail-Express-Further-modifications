package com.habitrain.core.client.mixin;

import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.game.sre.role.tailor.TailorDollEntity;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class CoreEntityAdapterMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void habitrain$useProtectedColor(CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof TailorDollEntity doll) {
            var color = DollTailorClient.highlight(doll);
            if (color.isPresent()) cir.setReturnValue(color.getAsInt());
        }
    }
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void habitrain$holdCamera(double yaw, double pitch, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if ((Object) this == net.minecraft.client.Minecraft.getInstance().player && DollTailorClient.casting()) ci.cancel();
    }

    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void habitrain$droneScanTeamColor(CallbackInfoReturnable<Integer> cir) {
        OptionalInt color = DroneOperatorClient.scanOutlineColor((Entity) (Object) this);
        if (color.isPresent()) {
            cir.setReturnValue(color.getAsInt());
        }
    }

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void habitrain$redirectMouseTurnToDrone(double yaw, double pitch, CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && DroneOperatorClient.isPilotingFpv()) {
            DroneOperatorClient.onMouseTurn(yaw, pitch);
            ci.cancel();
        } else if ((Object) this == Minecraft.getInstance().player && ClientInputLockApi.isLocked(
                Minecraft.getInstance().player, ClientInputLockApi.LOCK_CAMERA_ROTATION)) {
            ci.cancel();
        }
    }
}
