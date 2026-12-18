package com.habitrain.core.client.mixin;

import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.PassengerManifestController;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MouseHandler.class, priority = 450)
public abstract class CoreMouseHandlerAdapterMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    public abstract boolean isMouseGrabbed();

    @Shadow
    public abstract void grabMouse();

    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void habitrain$shieldMouseButtonsInDroneFpv(
            long window,
            int button,
            int action,
            int mods,
            CallbackInfo ci
    ) {
        if (window != this.minecraft.getWindow().getWindow()) {
            return;
        }
        if (this.minecraft.screen == null && DroneOperatorClient.isPilotingFpv()) {
            if (!this.isMouseGrabbed()) {
                if (action == GLFW.GLFW_PRESS && this.minecraft.isWindowActive()) {
                    DroneOperatorClient.latchCurrentButtonsBeforeRefocus();
                    this.grabMouse();
                }
                ci.cancel();
                return;
            }
            DroneOperatorClient.onRawMouseButton(button, action);
            ci.cancel();
        } else if (minecraft.screen == null && minecraft.player != null
                && ClientInputLockApi.MOUSE_BUTTON.invoker().consume(minecraft.player, button, action, mods)) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void habitrain$blockHotbarScrollInDroneFpv(
            long window,
            double xOffset,
            double yOffset,
            CallbackInfo ci
    ) {
        if (window == this.minecraft.getWindow().getWindow()
                && this.minecraft.screen == null
                && minecraft.player != null
                && (ClientInputLockApi.SCROLL.invoker().consume(minecraft.player, xOffset, yOffset)
                || ClientInputLockApi.isLocked(minecraft.player, ClientInputLockApi.LOCK_HOTBAR_SWITCH))) {
            ci.cancel();
        }
    }



    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void habitrain$unlockManifestOnMousePress(
            long window,
            int button,
            int action,
            int mods,
            CallbackInfo ci
    ) {
        if (PassengerManifestController.onRawMousePress(this.minecraft, window, button, action)) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void habitrain$scrollManifestDuringHudPeek(
            long window,
            double xOffset,
            double yOffset,
            CallbackInfo ci
    ) {
        if (PassengerManifestController.onRawMouseScroll(this.minecraft, window, yOffset)) {
            ci.cancel();
        }
    }

    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void habitrain$delayMovement(CallbackInfo ci) {
        if (minecraft.player == null || minecraft.screen != null) return;
        var adjusted = ClientInputLockApi.applyLook(accumulatedDX, accumulatedDY);
        if (adjusted != null) {
            accumulatedDX = adjusted[0];
            accumulatedDY = adjusted[1];
        }
    }
}
