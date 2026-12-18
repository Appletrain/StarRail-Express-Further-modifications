package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.PassengerManifestController;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Gui.class, priority = 1500)
public abstract class CoreGuiAdapterMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @WrapMethod(method = "renderTabList")
    private void habitrain$suppressVanillaTabWhenManifestActive(
            GuiGraphics guiGraphics,
            DeltaTracker deltaTracker,
            Operation<Void> original
    ) {
        if (PassengerManifestController.shouldTakeOverTab(this.minecraft)) {
            return;
        }
        original.call(guiGraphics, deltaTracker);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void habitrain$renderPassengerManifestHudPeek(
            GuiGraphics guiGraphics,
            DeltaTracker deltaTracker,
            CallbackInfo ci
    ) {
        PassengerManifestController.renderHudPeek(this.minecraft, guiGraphics, deltaTracker);
    }


    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void habitrain$suppressHudDuringWorldEntry(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (HabiWorldEntrySession.getInstance().shouldSuppressInGameHud()) {
            ci.cancel();
        }
    }
}
