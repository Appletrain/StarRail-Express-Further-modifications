package com.habitrain.core.client.mixin;

import com.habitrain.core.api.role.v2.EntitySoundSuppressionApi;
import com.habitrain.core.client.title.HabiBootAudioEngine;
import com.habitrain.core.client.title.HabiBootSession;
import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import com.habitrain.core.scene.client.replay.ReplayForegroundWorld;
import net.exmo.sre.loading.StarRailExpressTitleScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
public abstract class CoreSoundManagerAdapterMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void habitrain$muteSound(SoundInstance sound, CallbackInfo ci) {
        if (EntitySoundSuppressionApi.Client.PLAYBACK.invoker().suppress(sound)) ci.cancel();
    }

    @Inject(method={"play", "playDelayed"},at=@At("HEAD"),cancellable=true)
    private void habitrain$muteReplaySimulation(CallbackInfo ci) {
        if (ReplayForegroundWorld.rendering() && com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) ci.cancel();
    }


    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V")
    private void habitrain$filterSound(SoundInstance sound,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        var resolved = io.wifi.starrailexpress.contract.client.ClientWeaponEffectEvents.SOUND.invoker().replace(sound);
        if (resolved != null) original.call(resolved);
    }

    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void habitrain$suppressExternalBootSound(SoundInstance sound, CallbackInfo ci) {
        if (habitrain$shouldSuppress(sound)) {
            ci.cancel();
        }
    }

    @Inject(method = "playDelayed", at = @At("HEAD"), cancellable = true)
    private void habitrain$suppressExternalBootSoundDelayed(SoundInstance sound, int delay, CallbackInfo ci) {
        if (habitrain$shouldSuppress(sound)) {
            ci.cancel();
        }
    }

    @Unique
    private static boolean habitrain$shouldSuppress(SoundInstance sound) {
        if (sound == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        if (HabiWorldEntrySession.getInstance().isActive()
                && sound.getSource() == SoundSource.MUSIC) {
            return true;
        }
        if (mc.level != null) return false;
        if (!HabiKineticUiController.isKineticLoadingEnabled()
                && !HabiKineticUiController.isKineticTitleEnabled()) {
            return false;
        }
        boolean inBootOrTitleFlow = !mc.isGameLoadFinished()
                || mc.getOverlay() instanceof LoadingOverlay
                || mc.screen instanceof StarRailExpressTitleScreen
                || mc.screen instanceof GenericMessageScreen
                || HabiBootSession.getInstance().getPhase() != HabiBootSession.Phase.IDLE;
        if (!inBootOrTitleFlow) return false;
        return HabiBootAudioEngine.shouldSuppressExternalBootSound(
                sound.getLocation(),
                sound.getSource(),
                HabiBootAudioEngine.getInstance().isBlockingVanillaMusic()
        );
    }
}
