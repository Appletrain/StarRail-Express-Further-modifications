package com.habitrain.core.client.mixin;

import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Locale;
import java.util.function.BooleanSupplier;

@Environment(EnvType.CLIENT)
@Mixin(ReceivingLevelScreen.class)
public abstract class VanillaReceivingLevelScreenMixin extends Screen {

    @Shadow @Final private BooleanSupplier levelReceived;

    protected VanillaReceivingLevelScreenMixin(Component title) { super(title); }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void habitrain$renderKineticReceiving(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!HabiKineticUiController.isKineticLoadingEnabled()) return;
        String tag = habitrain$resolveRouteTag();
        HabiWorldEntrySession session = HabiWorldEntrySession.getInstance();
        session.ensureActiveForWorldScreen(this.minecraft, habitrain$resolveRouteName(), tag + " // EXPRESS 01");
        session.reportReceivingLevel(this.levelReceived != null && this.levelReceived.getAsBoolean(), tag);
        HabiKineticUiController.getInstance().renderWorldEntryScreen(this.minecraft, mouseX, mouseY);
        if (session.shouldCloseReceivingScreen() || !session.isActive()) {
            this.onClose();
        }
        ci.cancel();
    }

    @Unique
    private String habitrain$resolveRouteName() {
        if (this.minecraft != null) {
            if (this.minecraft.getCurrentServer() != null && this.minecraft.getCurrentServer().name != null
                    && !this.minecraft.getCurrentServer().name.isBlank()) {
                return this.minecraft.getCurrentServer().name.trim();
            }
            if (this.minecraft.getSingleplayerServer() != null) {
                return this.minecraft.getSingleplayerServer().getWorldData().getLevelName();
            }
        }
        return "星夜轨网";
    }

    @Unique
    private String habitrain$resolveRouteTag() {
        if (this.minecraft != null) {
            if (this.minecraft.getCurrentServer() != null && this.minecraft.getCurrentServer().name != null) {
                String srv = this.minecraft.getCurrentServer().name.trim();
                if (!srv.isEmpty() && srv.length() <= 22 && srv.chars().allMatch(c -> c >= 32 && c < 127)) {
                    return srv.toUpperCase(Locale.ROOT);
                }
                return "REMOTE SERVER";
            }
            if (this.minecraft.getSingleplayerServer() != null) {
                return "LOCAL WORLD";
            }
        }
        return "WORLD TRANSFER";
    }
}
