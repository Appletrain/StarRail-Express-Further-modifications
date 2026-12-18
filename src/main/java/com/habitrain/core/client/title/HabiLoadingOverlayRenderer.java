package com.habitrain.core.client.title;

import net.exmo.sre.loading.StarRailExpressTitleScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.Optional;

@Environment(EnvType.CLIENT)
public final class HabiLoadingOverlayRenderer {
    private static final java.util.Map<LoadingOverlay, HabiLoadingOverlayRenderer> RENDERERS = new java.util.WeakHashMap<>();

    public static boolean render(LoadingOverlay overlay, GuiGraphics graphics, int mouseX, int mouseY) {
        if (!HabiKineticUiController.isKineticLoadingEnabled()) return false;
        var renderer = RENDERERS.computeIfAbsent(overlay, ignored -> new HabiLoadingOverlayRenderer());
        renderer.renderFrame(overlay, graphics, mouseX, mouseY);
        return true;
    }

    private boolean initialized;
    private boolean initialBoot;
    private boolean finished;
    private long completeMillis = -1L;
    private long startNanos;
    private long lastFrameNanos;
    private HabiRealProgressTracker standaloneTracker;

    private void renderFrame(LoadingOverlay overlay, GuiGraphics g, int mouseX, int mouseY) {
        Minecraft minecraft = Minecraft.getInstance();
        long now = Util.getMillis();
        long nowNanos = System.nanoTime();
        if (!this.initialized) {
            this.initialized = true;
            this.initialBoot = HabiKineticUiController.isInitialBootOverlay(minecraft, overlay.fadeIn);
            HabiKineticAtlas.getInstance().ensureZeroPrepared();
            nowNanos = System.nanoTime();
            this.startNanos = nowNanos;
            this.lastFrameNanos = nowNanos;
            if (this.initialBoot) {
                HabiBootSession.getInstance().beginInitialBoot(minecraft, overlay.reload);
            } else {
                this.standaloneTracker = new HabiRealProgressTracker(HabiRealProgressTracker.BOOT_STAGES);
                HabiLoadingPerfMonitor.getInstance().beginSession(
                        HabiLoadingPerfMonitor.SessionKind.RESOURCE_RELOAD, "StandaloneReload");
            }
        }
        if (!this.finished && overlay.reload.isDone()) {
            this.finished = true;
            this.completeMillis = now;
            try {
                overlay.reload.checkExceptions();
                overlay.onFinish.accept(Optional.empty());
            } catch (Throwable t) {
                overlay.onFinish.accept(Optional.of(t));
            }
            if (minecraft.screen != null) {
                minecraft.screen.init(minecraft, g.guiWidth(), g.guiHeight());
            }
        }
        if (this.initialBoot) {
            boolean readyToHandoff = HabiKineticUiController.getInstance()
                    .renderInitialBootOverlay(minecraft, overlay.reload, mouseX, mouseY);
            if (this.finished && readyToHandoff) {
                if (minecraft.screen instanceof TitleScreen) {
                    minecraft.setScreen(new HabiTitleScreen());
                }
                if (minecraft.screen instanceof StarRailExpressTitleScreen) {
                    HabiBootSession.getInstance().markOverlayHandedOff();
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.GAME_BOOT, "overlay_handoff");
                    minecraft.setOverlay(null);
                } else if (this.completeMillis >= 0L && (now - this.completeMillis) >= 950L) {
                    HabiBootSession.getInstance().onLeaveTitleFlow();
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.GAME_BOOT, "completed_fallback");
                    minecraft.setOverlay(null);
                }
            }
            return;
        }
        double dt = Math.min(0.1, Math.max(0.001, (nowNanos - this.lastFrameNanos) / 1_000_000_000.0));
        this.lastFrameNanos = nowNanos;
        double elapsedSec = Math.max(0.0, (nowNanos - this.startNanos) / 1_000_000_000.0);
        double fadeAlpha = 1.0;
        if (this.finished && this.completeMillis >= 0L) {
            long exitElapsed = now - (this.completeMillis + 420L);
            if (exitElapsed >= 0L) {
                fadeAlpha = 1.0 - HabiKineticGfx.sstep(0.0, 1.0, exitElapsed / 450.0);
                if (exitElapsed >= 450L) {
                    HabiLoadingPerfMonitor.getInstance().finishSession(
                            HabiLoadingPerfMonitor.SessionKind.RESOURCE_RELOAD, "completed");
                    minecraft.setOverlay(null);
                    if (minecraft.level != null
                            && HabiBootSession.getInstance().getPhase() == HabiBootSession.Phase.IDLE
                            && !HabiWorldEntrySession.getInstance().isActive()) {
                        HabiKineticAtlas.getInstance().dispose();
                    }
                    return;
                }
            }
        }
        HabiKineticUiController.getInstance().renderStandaloneReloadOverlay(
                minecraft, this.standaloneTracker, overlay.reload,
                this.finished, elapsedSec, dt, fadeAlpha);
    }
}
