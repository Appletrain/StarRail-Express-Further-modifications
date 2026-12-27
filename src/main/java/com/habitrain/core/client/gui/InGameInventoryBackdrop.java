package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;


/**
 * Subtle 20% neutral-black screen-dimming backdrop for the in-game {@code LimitedInventoryScreen}.
 *
 * <p>Rendered at the outermost {@code render} entry before any {@code @At("HEAD")} role-pagination
 * hints, left-wing {@link AppleInventoryCrewDocket}, center hotbar strip, ticket shop, or bottom-right
 * {@link TicketMenuTray} postage album, without writing to the depth buffer.</p>
 */
@Environment(EnvType.CLIENT)
public final class InGameInventoryBackdrop {

    /** Exact 20.0% darkening opacity ({@code 51 / 255 == 0.20}). */
    public static final float TARGET_DIM_OPACITY = 0.20f;
    public static final int TARGET_DIM_ALPHA = 0x33;
    public static final int TARGET_DIM_ARGB = TARGET_DIM_ALPHA << 24;
    public static final long FADE_IN_MS = 110L;
    private static final float INITIAL_ANIMATED_FRACTION = 0.25f;

    private InGameInventoryBackdrop() {
    }

    /**
     * Computes the 8-bit alpha {@code [0..51]} for the in-game inventory backdrop.
     *
     * <p>Reaches exact {@code 51} ({@code 0x33}, {@code 20.0%}) immediately with effects
     * disabled or once {@code elapsedMs >= FADE_IN_MS} in both animated modes.</p>
     */
    public static int computeDimAlpha(long elapsedMs, boolean animated) {
        if (!animated || elapsedMs >= FADE_IN_MS) {
            return TARGET_DIM_ALPHA;
        }
        float progress = TransitionFx.clamp01(Math.max(0L, elapsedMs) / (float) FADE_IN_MS);
        float eased = INITIAL_ANIMATED_FRACTION
                + (1.0f - INITIAL_ANIMATED_FRACTION) * TransitionFx.easeOutCubic(progress);
        return Math.max(1, Math.min(TARGET_DIM_ALPHA, Math.round(TARGET_DIM_ALPHA * eased)));
    }

    /** Returns pure neutral-black {@code 0xAA000000} so dark sky and midtones dim by 20% with zero tint shift. */
    public static int computeBackdropArgb(long elapsedMs, boolean animated) {
        int alpha = computeDimAlpha(elapsedMs, animated);
        return alpha <= 0 ? 0 : (alpha << 24);
    }

    public static int computeBackdropArgb(long elapsedMs, boolean animated, float exitMultiplier) {
        int baseAlpha = computeDimAlpha(elapsedMs, animated);
        int scaled = Mth.clamp(Math.round(baseAlpha * Mth.clamp(exitMultiplier, 0.0f, 1.0f)), 0, TARGET_DIM_ALPHA);
        return scaled <= 0 ? 0 : (scaled << 24);
    }

    public static void render(GuiGraphics graphics, int width, int height, long elapsedMs, boolean animated) {
        render(graphics, width, height, elapsedMs, animated, 1.0f);
    }

    public static void render(GuiGraphics graphics, int width, int height, long elapsedMs, boolean animated,
                              float exitMultiplier) {
        if (graphics == null || width <= 0 || height <= 0) {
            return;
        }
        int argb = computeBackdropArgb(elapsedMs, animated, exitMultiplier);
        if ((argb >>> 24) == 0) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(graphics);
        geo.rect(0.0f, 0.0f, (float) width, (float) height, argb);
        geo.end();
        RenderSystem.enableDepthTest();
    }

    public static void notifyDocketScreenInit(AppleInventoryCrewDocket docket) {
        if (docket != null) docket.onScreenInit();
    }

    public static void notifyDocketTick(AppleInventoryCrewDocket docket, LimitedInventoryScreen screen) {
        if (docket != null) docket.tick(screen);
    }

    public static boolean notifyDocketMouseDragged(AppleInventoryCrewDocket docket,
                                                   double mouseX, double mouseY, int button,
                                                   double deltaX, double deltaY) {
        return docket != null && docket.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    public static boolean notifyDocketMouseReleased(AppleInventoryCrewDocket docket,
                                                    double mouseX, double mouseY, int button) {
        return docket != null && docket.mouseReleased(mouseX, mouseY, button);
    }
}
