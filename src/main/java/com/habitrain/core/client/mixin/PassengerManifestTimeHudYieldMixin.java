package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.PassengerManifestController;
import io.wifi.starrailexpress.client.gui.TimeRenderer;
import io.wifi.utils.client.betterrender.FakeGuiGraphics;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Yields the top-center SRE countdown HUD ({@link TimeRenderer}) while the Passenger &amp; Crew Manifest
 * overlay is visible (since the manifest's brass header plaque embeds the live {@code MM:SS} countdown,
 * preventing background text ghosting behind the top 3D brass clipboard clamp).
 */
@Environment(EnvType.CLIENT)
@Mixin(value = TimeRenderer.class, remap = false)
public abstract class PassengerManifestTimeHudYieldMixin {

    @Inject(method = "renderHud", at = @At("HEAD"), cancellable = true, remap = false)
    private static void habitrain$yieldTimerWhileManifestOpen(
            Font renderer,
            LocalPlayer player,
            FakeGuiGraphics context,
            float delta,
            CallbackInfo ci
    ) {
        if (PassengerManifestController.isManifestOverlayVisible()) {
            ci.cancel();
        }
    }
}
