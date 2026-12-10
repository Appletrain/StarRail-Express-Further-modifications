package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.PassengerManifestController;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts LMB/RMB clicks and scroll-wheel events at high priority ({@code 450}, right after
 * {@code DroneMouseHandlerMixin} at {@code 400} and before upstream weapon/vanilla handlers at {@code 1000})
 * during Stage 1 {@code Tab} HUD peek:
 * <ul>
 *   <li>Swallows the unlocking LMB/RMB click so spectators don't possess/open {@code SpectatorGui},
 *       {@code /rest} players don't punch/interact, and frame-0 centered cursor doesn't trigger a card jump;</li>
 *   <li>Routes mouse-wheel scrolling to the manifest list whenever passenger cards overflow one page.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
@Mixin(value = MouseHandler.class, priority = 450)
public abstract class PassengerManifestMouseMixin {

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
