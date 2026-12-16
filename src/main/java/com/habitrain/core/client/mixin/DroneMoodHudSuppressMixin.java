package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.PassengerManifestController;
import io.wifi.starrailexpress.client.gui.HudMoodRenderer;
import io.wifi.utils.client.betterrender.FakeGuiGraphics;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Yields the top-left mood &amp; task bar ({@link HudMoodRenderer}) while operating the drone in FPV,
 * while the full-screen {@code Tab} Passenger Manifest is visible, or while the in-game 4-segment
 * {@code LimitedInventoryScreen} shop/docket overlay is open.
 */
@Mixin(value = HudMoodRenderer.class, remap = false)
public abstract class DroneMoodHudSuppressMixin {

    @Inject(method = "renderHud", at = @At("HEAD"), cancellable = true, remap = false)
    private static void habitrain$hidePlayerTasksInDroneFpv(
            Player player,
            Font textRenderer,
            FakeGuiGraphics context,
            DeltaTracker tickCounter,
            CallbackInfo ci
    ) {
        if (PassengerManifestController.shouldYieldTopLeftMoodHud()) {
            ci.cancel();
        }
    }
}
