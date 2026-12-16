package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.lang.reflect.Method;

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
     * <p>Reaches exact {@code 51} ({@code 0x33}, {@code 20.0%}) immediately in lightweight /
     * reduced-motion mode or once {@code elapsedMs >= FADE_IN_MS}.</p>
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

    // ---- Optional forward-compatible dispatch for concurrent AppleInventoryCrewDocket hooks ----

    private static volatile boolean docketHooksResolved;
    private static Method docketOnScreenInit;
    private static Method docketTick1;
    private static Method docketTick0;
    private static Method docketMouseDragged;
    private static Method docketMouseReleased;

    private static void resolveDocketHooks() {
        if (docketHooksResolved) {
            return;
        }
        synchronized (InGameInventoryBackdrop.class) {
            if (docketHooksResolved) {
                return;
            }
            for (Method m : AppleInventoryCrewDocket.class.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                switch (m.getName()) {
                    case "onScreenInit" -> {
                        if (p.length == 0) docketOnScreenInit = m;
                    }
                    case "tick" -> {
                        if (p.length == 1 && p[0].isAssignableFrom(LimitedInventoryScreen.class)) {
                            docketTick1 = m;
                        } else if (p.length == 0) {
                            docketTick0 = m;
                        }
                    }
                    case "mouseDragged" -> {
                        if (p.length == 5
                                && p[0] == double.class && p[1] == double.class
                                && p[2] == int.class
                                && p[3] == double.class && p[4] == double.class) {
                            docketMouseDragged = m;
                        }
                    }
                    case "mouseReleased" -> {
                        if (p.length == 3
                                && p[0] == double.class && p[1] == double.class
                                && p[2] == int.class) {
                            docketMouseReleased = m;
                        }
                    }
                    default -> {
                    }
                }
            }
            docketHooksResolved = true;
        }
    }

    public static void notifyDocketScreenInit(AppleInventoryCrewDocket docket) {
        if (docket == null) return;
        resolveDocketHooks();
        if (docketOnScreenInit != null) {
            try {
                docketOnScreenInit.invoke(docket);
            } catch (ReflectiveOperationException ignored) {
            }
        }
    }

    public static void notifyDocketTick(AppleInventoryCrewDocket docket, LimitedInventoryScreen screen) {
        if (docket == null) return;
        resolveDocketHooks();
        try {
            if (docketTick1 != null) {
                docketTick1.invoke(docket, screen);
            } else if (docketTick0 != null) {
                docketTick0.invoke(docket);
            }
        } catch (ReflectiveOperationException ignored) {
        }
    }

    public static boolean notifyDocketMouseDragged(AppleInventoryCrewDocket docket,
                                                   double mouseX, double mouseY, int button,
                                                   double deltaX, double deltaY) {
        if (docket == null) return false;
        resolveDocketHooks();
        if (docketMouseDragged != null) {
            try {
                Object res = docketMouseDragged.invoke(docket, mouseX, mouseY, button, deltaX, deltaY);
                return res instanceof Boolean b && b;
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return false;
    }

    public static boolean notifyDocketMouseReleased(AppleInventoryCrewDocket docket,
                                                    double mouseX, double mouseY, int button) {
        if (docket == null) return false;
        resolveDocketHooks();
        if (docketMouseReleased != null) {
            try {
                Object res = docketMouseReleased.invoke(docket, mouseX, mouseY, button);
                return res instanceof Boolean b && b;
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return false;
    }
}
