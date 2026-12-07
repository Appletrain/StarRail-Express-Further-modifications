package com.habitrain.core.client.mixin;

import com.habitrain.core.client.title.HabiBootSession;
import com.habitrain.core.client.title.HabiKineticAtlas;
import com.habitrain.core.client.title.HabiKineticGfx;
import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiLoadingPerfMonitor;
import com.habitrain.core.client.title.HabiRealProgressTracker;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import net.exmo.sre.loading.StarRailExpressTitleScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.Consumer;

@Environment(EnvType.CLIENT)
@Mixin(LoadingOverlay.class)
public class VanillaLoadingOverlayMixin {

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private Consumer<Optional<Throwable>> onFinish;
    @Shadow @Final private boolean fadeIn;

    @Unique private boolean habitrain$initialized;
    @Unique private boolean habitrain$initialBoot;
    @Unique private boolean habitrain$finished;
    @Unique private long habitrain$completeMillis = -1L;
    @Unique private long habitrain$startNanos;
    @Unique private long habitrain$lastFrameNanos;
    @Unique private HabiRealProgressTracker habitrain$standaloneTracker;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void habitrain$renderKineticBootOverlay(GuiGraphics g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!HabiKineticUiController.isKineticLoadingEnabled()) return;
        long now = Util.getMillis();
        long nowNanos = System.nanoTime();
        if (!this.habitrain$initialized) {
            this.habitrain$initialized = true;
            this.habitrain$initialBoot = HabiKineticUiController.isInitialBootOverlay(this.minecraft, this.fadeIn);
            HabiKineticAtlas.getInstance().ensureZeroPrepared();
            nowNanos = System.nanoTime();
            this.habitrain$startNanos = nowNanos;
            this.habitrain$lastFrameNanos = nowNanos;
            if (this.habitrain$initialBoot) {
                HabiBootSession.getInstance().beginInitialBoot(this.minecraft, this.reload);
            } else {
                this.habitrain$standaloneTracker = new HabiRealProgressTracker(HabiRealProgressTracker.BOOT_STAGES);
                HabiLoadingPerfMonitor.getInstance().beginSession(
                        HabiLoadingPerfMonitor.SessionKind.RESOURCE_RELOAD, "StandaloneReload");
            }
        }
        if (!this.habitrain$finished && this.reload.isDone()) {
            this.habitrain$finished = true;
            this.habitrain$completeMillis = now;
            try {
                this.reload.checkExceptions();
                this.onFinish.accept(Optional.empty());
            } catch (Throwable t) {
                this.onFinish.accept(Optional.of(t));
            }
            if (this.minecraft.screen != null) {
                this.minecraft.screen.init(this.minecraft, g.guiWidth(), g.guiHeight());
            }
        }
        if (this.habitrain$initialBoot) {
            boolean readyToHandoff = HabiKineticUiController.getInstance()
                    .renderInitialBootOverlay(this.minecraft, this.reload, mouseX, mouseY);
            if (this.habitrain$finished && readyToHandoff) {
                if (this.minecraft.screen instanceof TitleScreen) {
                    this.minecraft.setScreen(new StarRailExpressTitleScreen());
                }
                if (this.minecraft.screen instanceof StarRailExpressTitleScreen) {
                    HabiBootSession.getInstance().markOverlayHandedOff();
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.GAME_BOOT, "overlay_handoff");
                    this.minecraft.setOverlay(null);
                } else if (this.habitrain$completeMillis >= 0L && (now - this.habitrain$completeMillis) >= 950L) {
                    HabiBootSession.getInstance().onLeaveTitleFlow();
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.GAME_BOOT, "completed_fallback");
                    this.minecraft.setOverlay(null);
                }
            }
            ci.cancel();
            return;
        }
        double dt = Math.min(0.1, Math.max(0.001, (nowNanos - this.habitrain$lastFrameNanos) / 1_000_000_000.0));
        this.habitrain$lastFrameNanos = nowNanos;
        double elapsedSec = Math.max(0.0, (nowNanos - this.habitrain$startNanos) / 1_000_000_000.0);
        double fadeAlpha = 1.0;
        if (this.habitrain$finished && this.habitrain$completeMillis >= 0L) {
            long exitElapsed = now - (this.habitrain$completeMillis + 420L);
            if (exitElapsed >= 0L) {
                fadeAlpha = 1.0 - HabiKineticGfx.sstep(0.0, 1.0, exitElapsed / 450.0);
                if (exitElapsed >= 450L) {
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.RESOURCE_RELOAD, "completed");
                    this.minecraft.setOverlay(null);
                    if (this.minecraft.level != null
                            && HabiBootSession.getInstance().getPhase() == HabiBootSession.Phase.IDLE
                            && !HabiWorldEntrySession.getInstance().isActive()) {
                        HabiKineticAtlas.getInstance().dispose();
                    }
                    ci.cancel();
                    return;
                }
            }
        }
        HabiKineticUiController.getInstance().renderStandaloneReloadOverlay(
                this.minecraft, this.habitrain$standaloneTracker, this.reload,
                this.habitrain$finished, elapsedSec, dt, fadeAlpha);
        ci.cancel();
    }
}
