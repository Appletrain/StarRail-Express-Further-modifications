package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.PassengerManifestController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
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

}
