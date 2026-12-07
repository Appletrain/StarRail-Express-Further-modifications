package com.habitrain.core.client.mixin;

import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiLoadingFramePumper;
import com.habitrain.core.client.title.HabiMinecraftRunTickAccess;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import net.exmo.sre.loading.StarRailExpressTitleScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes screen transitions on {@link Minecraft} so {@link HabiWorldEntrySession} stays
 * seamlessly alive across the world-entry screen chain, exposes {@code runTick(boolean)} for
 * loading frame pumping, and smooths {@code doWorldLoad}'s blind spin and double sleep.
 */
@Environment(EnvType.CLIENT)
@Mixin(Minecraft.class)
public abstract class WorldEntryMinecraftMixin implements HabiMinecraftRunTickAccess {

    @Shadow private boolean clientLevelTeardownInProgress;

    @Invoker("runTick")
    @Override
    public abstract void habitrain$invokeRunTick(boolean renderLevel);

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private @Nullable Screen habitrain$redirectTitleScreen(@Nullable Screen screen) {
        Minecraft mc = (Minecraft) (Object) this;
        if (HabiKineticUiController.shouldRedirectToAppleTrainTitle(
                screen, mc.level != null, this.clientLevelTeardownInProgress)) {
            return new StarRailExpressTitleScreen();
        }
        return screen;
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void habitrain$onSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        HabiWorldEntrySession.getInstance().onScreenChanged((Minecraft) (Object) this, screen);
    }

    @Inject(method = "forceSetScreen", at = @At("HEAD"))
    private void habitrain$onForceSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        HabiWorldEntrySession.getInstance().onScreenChanged((Minecraft) (Object) this, screen);
    }

    @Redirect(
            method = "runTick",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I")
    )
    private int habitrain$capLoadingCatchupTicks(int a, int b) {
        return HabiLoadingFramePumper.capCatchupTicks((Minecraft) (Object) this, a, b);
    }

    @Inject(method = "doWorldLoad", at = @At("HEAD"))
    private void habitrain$ensureTunnelOnDoWorldLoad(
            LevelStorageSource.LevelStorageAccess levelStorage,
            PackRepository packRepository,
            WorldStem worldStem,
            boolean newWorld,
            CallbackInfo ci
    ) {
        String worldName = worldStem != null && worldStem.worldData() != null
                ? worldStem.worldData().getLevelName()
                : (levelStorage != null ? levelStorage.getLevelId() : null);
        String routeSub = newWorld ? "NEW WORLD // SPAWN RAIL" : "LOCAL WORLD // SPAWN RAIL";
        HabiWorldEntrySession.getInstance().ensureActiveForWorldScreen(
                (Minecraft) (Object) this, worldName, routeSub);
    }

    @Redirect(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V")
    )
    private void habitrain$pumpDuringDoWorldLoadSpin() {
        HabiLoadingFramePumper.onDoWorldLoadProgressYield((Minecraft) (Object) this);
    }

    @Inject(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
    )
    private void habitrain$markDoWorldLoadFrameStart(CallbackInfo ci) {
        HabiLoadingFramePumper.markDoWorldLoadFrameStart();
    }

    @Redirect(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V")
    )
    private void habitrain$adaptiveDoWorldLoadSleep(long millis) throws InterruptedException {
        HabiLoadingFramePumper.onDoWorldLoadSleep((Minecraft) (Object) this, millis);
    }
}
