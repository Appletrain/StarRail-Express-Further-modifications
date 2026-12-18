package com.habitrain.core.client.mixin;

import com.habitrain.core.api.client.input.ClientInputLockApi;
import net.minecraft.client.Minecraft;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.client.drone.DroneOperatorClient;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freezes local player body movement input while piloting the recon drone;
 * {@link DroneOperatorClient} reads raw {@code KeyMapping} states directly to fly the drone.
 */
@Mixin(KeyboardInput.class)
public abstract class DroneInputMixin extends Input {
    @Inject(method = "tick", at = @At("RETURN"))
    private void habitrain$lockBodyInputDuringFpv(CallbackInfo ci) {
        ClientInputLockApi.applyMovement(this);
        int mask = ClientInputLockApi.computeActiveLockMask(Minecraft.getInstance().player);
        if ((mask & ClientInputLockApi.LOCK_MOVEMENT) != 0) {
            leftImpulse = forwardImpulse = 0;
            up = down = left = right = false;
        }
        if ((mask & ClientInputLockApi.FORCE_JUMP) != 0) jumping = true;
        if ((mask & ClientInputLockApi.LOCK_JUMP) != 0) jumping = false;
        if (DroneOperatorClient.isPilotingFpv() || DollTailorClient.casting() || (mask & ClientInputLockApi.LOCK_SNEAK) != 0) shiftKeyDown = false;
        if ((mask & ClientInputLockApi.LOCK_FORCE_SNEAK) != 0) shiftKeyDown = true;
    }
}
