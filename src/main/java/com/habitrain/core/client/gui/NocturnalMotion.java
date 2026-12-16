package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * Nocturnal Orient Express shared motion, mitered Art Deco geometry, HSL chroma-preserving ink,
 * anti-banding dithered vignette, and fixed {@code <= 2ms} sub-stepped spring primitives.
 */
@Environment(EnvType.CLIENT)
public final class NocturnalMotion {

    public static float easeOutCubic(float t) {
        float u = Mth.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - u;
        return 1.0f - inv * inv * inv;
    }

    /**
     * Exact trigonometric miter inset ratio {@code 2 - sqrt(2)} ({@code ~0.58578644f}) so offsetting a
     * 45-degree chamfered octagon inward by {@code inset} preserves 100% uniform perpendicular stroke
     * thickness along horizontal, vertical, and diagonal edges with zero corner bulge or pinch.
     */
    public static final float CHAMFER_INSET_K = 2.0f - (float) Math.sqrt(2.0);

    /** Minimum safe alpha channel threshold below which Minecraft's font renderer must not draw fading text. */
    public static final int MIN_SAFE_TEXT_ALPHA = 8;

    // Default Midnight Morocco Leather & Dual-Line Antique Brass palette tokens
    public static final int LEATHER_TOP = 0xF4121C34;
    public static final int LEATHER_BOTTOM = 0xF8080E1D;
    public static final int BRASS_OUTER_TOP = 0xFFF2D794;
    public static final int BRASS_OUTER_BOTTOM = 0xFF7B5B28;
    public static final int BRASS_INNER_TRIM = 0x7AD8AF60;
    public static final int VELVET_WELL_TOP = 0xA004070E;
    public static final int VELVET_WELL_BOTTOM = 0xB4060B16;
    public static final int VELVET_LIP_TOP = 0x448A6A35;
    public static final int VELVET_LIP_BOTTOM = 0x72D0A658;

    private NocturnalMotion() {
    }

    // ==================== 1. Precision Mitered 2D Octagon & Dual-Brass Geometry ====================

    /**
     * Computes the exact inner 45-degree chamfer cut when insetting an outer chamfer {@code c} inward by {@code inset}.
     */
    public static float innerChamfer(float c, float inset) {
        return Math.max(0.0f, c - inset * CHAMFER_INSET_K);
    }

    /**
     * Computes the exact outer 45-degree chamfer cut when expanding a chamfer {@code c} outward by {@code outset}.
     */
    public static float outerChamfer(float c, float outset) {
        return Math.max(0.0f, c + outset * CHAMFER_INSET_K);
    }

    /**
     * Returns the 8 clockwise {@code [x0, y0, ..., x7, y7]} vertices of a 45-degree chamfered octagon.
     */
    public static float[] miteredOctagonVertices(float x, float y, float w, float h, float cut) {
        float c = Math.max(0.0f, Math.min(cut, Math.min(w, h) * 0.5f));
        float x1 = x + w;
        float y1 = y + h;
        return new float[]{
                x + c, y,
                x1 - c, y,
                x1, y + c,
                x1, y1 - c,
                x1 - c, y1,
                x + c, y1,
                x, y1 - c,
                x, y + c
        };
    }

    /**
     * Computes the 4 clockwise trapezoid vertices {@code [topLeftX, topY, topRightX, topY, botRightX, botY, botLeftX, botY]}
     * for a top accent crown seated flush inside an outer {@code outerCut}-chamfered octagon inset by {@code inset}.
     * The left and right edges expand outward at exact 45-degree angles along the inner corner bevels so no
     * rectangular ears ever protrude past the mitered octagon corners.
     */
    public static float[] chamferTopCrownVertices(float x, float y, float w,
                                                  float outerCut, float inset, float crownH) {
        float t = Math.max(0.0f, Math.min(inset, Math.max(0.0f, w * 0.45f)));
        float iw = Math.max(0.0f, w - 2.0f * t);
        float oc = Math.max(0.0f, Math.min(outerCut, w * 0.5f));
        float ic = Math.min(innerChamfer(oc, t), iw * 0.5f);
        float bevelH = Math.max(0.0f, Math.min(crownH, ic));

        float ix0 = x + t;
        float ix1 = x + w - t;
        float iy0 = y + t;
        return new float[]{
                ix0 + ic, iy0,
                ix1 - ic, iy0,
                ix1 - ic + bevelH, iy0 + bevelH,
                ix0 + ic - bevelH, iy0 + bevelH
        };
    }

    /**
     * Draws a top accent crown clipped cleanly along the 45-degree inner corner chamfers of an octagon
     * inset by {@code inset} from {@code [x, y, w, *]}, preventing rectangular corner overhang.
     */
    public static void drawChamferTopCrown(GuiGeo geo, float x, float y, float w,
                                           float outerCut, float inset, float crownH,
                                           int topArgb, int botArgb) {
        if (geo == null || w <= 2.0f || crownH <= 1.0e-4f || (((topArgb | botArgb) >>> 24) == 0)) {
            return;
        }
        float t = Math.max(0.0f, Math.min(inset, w * 0.45f));
        float iw = Math.max(0.0f, w - 2.0f * t);
        if (iw <= 0.5f) {
            return;
        }
        float oc = Math.max(0.0f, Math.min(outerCut, w * 0.5f));
        float ic = Math.min(innerChamfer(oc, t), iw * 0.5f);
        float bevelH = Math.min(crownH, ic);
        float ix0 = x + t;
        float ix1 = x + w - t;
        float iy0 = y + t;

        if (bevelH > 1.0e-4f) {
            int bevelBotArgb = crownH > bevelH
                    ? GuiGeo.lerpColor(topArgb, botArgb, bevelH / crownH)
                    : botArgb;
            geo.quad(
                    ix0 + ic, iy0, topArgb,
                    ix0 + ic - bevelH, iy0 + bevelH, bevelBotArgb,
                    ix1 - ic + bevelH, iy0 + bevelH, bevelBotArgb,
                    ix1 - ic, iy0, topArgb
            );
            if (crownH > bevelH + 1.0e-4f) {
                geo.rectV(ix0, iy0 + bevelH, ix1, iy0 + crownH, bevelBotArgb, botArgb);
            }
        } else {
            geo.rectV(ix0, iy0, ix1, iy0 + crownH, topArgb, botArgb);
        }
    }

    public static void drawChamferTopCrown(GuiGraphics g, float x, float y, float w,
                                           float outerCut, float inset, float crownH,
                                           int topArgb, int botArgb) {
        if (g == null || w <= 2.0f || crownH <= 1.0e-4f || (((topArgb | botArgb) >>> 24) == 0)) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawChamferTopCrown(geo, x, y, w, outerCut, inset, crownH, topArgb, botArgb);
        geo.end();
    }

    /**
     * Fills a 45-degree chamfered octagon using 3 clean horizontal quad bands with exact vertical gradient
     * interpolation and zero triangle-fan center seams.
     */
    public static void drawMiteredChamferFill(GuiGeo geo, float x, float y, float w, float h, float cut,
                                              int topArgb, int botArgb) {
        if (geo == null || w <= 0.0f || h <= 0.0f || (((topArgb | botArgb) >>> 24) == 0)) {
            return;
        }
        float c = Math.max(0.0f, Math.min(cut, Math.min(w, h) * 0.5f));
        float x1 = x + w;
        float y1 = y + h;
        if (c <= 1.0e-4f) {
            geo.rectV(x, y, x1, y1, topArgb, botArgb);
            return;
        }
        int midTop = GuiGeo.lerpColor(topArgb, botArgb, c / h);
        int midBot = GuiGeo.lerpColor(topArgb, botArgb, (h - c) / h);
        // Upper chamfer trapezoid
        geo.quad(x + c, y, topArgb, x, y + c, midTop, x1, y + c, midTop, x1 - c, y, topArgb);
        // Center body band
        if (h > 2.0f * c + 1.0e-4f) {
            geo.quad(x, y + c, midTop, x, y1 - c, midBot, x1, y1 - c, midBot, x1, y + c, midTop);
        }
        // Lower chamfer trapezoid
        geo.quad(x, y1 - c, midBot, x + c, y1, botArgb, x1 - c, y1, botArgb, x1, y1 - c, midBot);
    }

    public static void drawMiteredChamferFill(GuiGraphics g, float x, float y, float w, float h, float cut,
                                              int topArgb, int botArgb) {
        if (g == null || w <= 0.0f || h <= 0.0f || (((topArgb | botArgb) >>> 24) == 0)) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawMiteredChamferFill(geo, x, y, w, h, cut, topArgb, botArgb);
        geo.end();
    }

    /**
     * Draws an 8-quad true mitered octagon border inset inward from {@code [x, y, w, h]} by {@code thickness},
     * using {@link #innerChamfer(float, float)} so all four 45-degree diagonal bevels have 100% uniform
     * perpendicular stroke thickness with zero corner overlap, bulge, or pinch.
     */
    public static void drawMiteredChamferRing(GuiGeo geo, float x, float y, float w, float h,
                                              float outerCut, float thickness,
                                              int outerTopArgb, int outerBotArgb,
                                              int innerTopArgb, int innerBotArgb) {
        if (geo == null || w <= 0.0f || h <= 0.0f || thickness <= 1.0e-4f) {
            return;
        }
        if ((((outerTopArgb | outerBotArgb | innerTopArgb | innerBotArgb) >>> 24) == 0)) {
            return;
        }
        float t = Math.min(thickness, Math.min(w, h) * 0.5f);
        if (t <= 1.0e-4f) {
            return;
        }
        float oc = Math.max(0.0f, Math.min(outerCut, Math.min(w, h) * 0.5f));
        float iw = Math.max(0.0f, w - 2.0f * t);
        float ih = Math.max(0.0f, h - 2.0f * t);
        float ic = Math.min(innerChamfer(oc, t), Math.min(iw, ih) * 0.5f);

        float[] outer = miteredOctagonVertices(x, y, w, h, oc);
        float[] inner = miteredOctagonVertices(x + t, y + t, iw, ih, ic);
        float invH = 1.0f / Math.max(1.0e-4f, h);

        for (int i = 0; i < 8; i++) {
            int n = (i + 1) & 7;
            float ox0 = outer[i * 2];
            float oy0 = outer[i * 2 + 1];
            float ox1 = outer[n * 2];
            float oy1 = outer[n * 2 + 1];
            float ix0 = inner[i * 2];
            float iy0 = inner[i * 2 + 1];
            float ix1 = inner[n * 2];
            float iy1 = inner[n * 2 + 1];

            int oc0 = GuiGeo.lerpColor(outerTopArgb, outerBotArgb, Mth.clamp((oy0 - y) * invH, 0.0f, 1.0f));
            int oc1 = GuiGeo.lerpColor(outerTopArgb, outerBotArgb, Mth.clamp((oy1 - y) * invH, 0.0f, 1.0f));
            int ic1 = GuiGeo.lerpColor(innerTopArgb, innerBotArgb, Mth.clamp((iy1 - y) * invH, 0.0f, 1.0f));
            int ic0 = GuiGeo.lerpColor(innerTopArgb, innerBotArgb, Mth.clamp((iy0 - y) * invH, 0.0f, 1.0f));
            geo.quad(ox0, oy0, oc0, ox1, oy1, oc1, ix1, iy1, ic1, ix0, iy0, ic0);
        }
    }

    public static void drawMiteredChamferRing(GuiGeo geo, float x, float y, float w, float h,
                                              float outerCut, float thickness,
                                              int topArgb, int botArgb) {
        drawMiteredChamferRing(geo, x, y, w, h, outerCut, thickness, topArgb, botArgb, topArgb, botArgb);
    }

    public static void drawMiteredChamferRing(GuiGeo geo, float x, float y, float w, float h,
                                              float outerCut, float thickness, int argb) {
        drawMiteredChamferRing(geo, x, y, w, h, outerCut, thickness, argb, argb, argb, argb);
    }

    public static void drawMiteredChamferRing(GuiGraphics g, float x, float y, float w, float h,
                                              float outerCut, float thickness, int topArgb, int botArgb) {
        if (g == null || w <= 0.0f || h <= 0.0f || thickness <= 1.0e-4f) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawMiteredChamferRing(geo, x, y, w, h, outerCut, thickness, topArgb, botArgb);
        geo.end();
    }

    /**
     * Draws a Midnight Morocco Leather panel framed by a precision dual-layer brushed antique brass mitered border.
     */
    public static void drawDualBrassLeatherBox(GuiGeo geo, float x, float y, float w, float h, float cut,
                                               float alpha, boolean lowMotion) {
        drawDualBrassLeatherBox(geo, x, y, w, h, cut,
                LEATHER_TOP, LEATHER_BOTTOM,
                BRASS_OUTER_TOP, BRASS_OUTER_BOTTOM,
                BRASS_INNER_TRIM, alpha, lowMotion);
    }

    public static void drawDualBrassLeatherBox(GuiGeo geo, float x, float y, float w, float h, float cut,
                                               int leatherTopArgb, int leatherBotArgb,
                                               int outerBrassTopArgb, int outerBrassBotArgb,
                                               int innerBrassArgb, float alpha, boolean lowMotion) {
        if (geo == null || w <= 4.0f || h <= 4.0f || alpha <= 0.005f) {
            return;
        }
        float a = Mth.clamp(alpha, 0.0f, 1.0f);
        float c = Math.max(0.0f, Math.min(cut, Math.min(w, h) * 0.45f));

        // 1. Outward mitered drop shadow
        if (lowMotion) {
            drawMiteredChamferFill(geo, x + 1.0f, y + 1.6f, w, h, c,
                    withScaledAlpha(0x46000000, a), withScaledAlpha(0x52000000, a));
        } else {
            for (int i = 3; i >= 1; i--) {
                float sp = i * 1.35f;
                float oc = outerChamfer(c, sp);
                drawMiteredChamferFill(geo,
                        x - sp + 0.5f, y - sp * 0.55f + 1.4f,
                        w + sp * 2.0f, h + sp * 1.75f, oc,
                        withScaledAlpha(0x1E000000, a), withScaledAlpha(0x28000000, a));
            }
        }

        // 2. Midnight Morocco leather fill
        drawMiteredChamferFill(geo, x, y, w, h, c,
                withScaledAlpha(leatherTopArgb, a), withScaledAlpha(leatherBotArgb, a));

        // 3. Outer brushed antique brass mitered ring (1.0f uniform perpendicular stroke)
        drawMiteredChamferRing(geo, x, y, w, h, c, 1.0f,
                withScaledAlpha(outerBrassTopArgb, a), withScaledAlpha(outerBrassBotArgb, a));

        // 4. Inner fine antique brass hairline ring + micro-rivets (omitted in F6 low-motion mode)
        if (!lowMotion && w > 10.0f && h > 10.0f) {
            float inset = 2.2f;
            float ic = innerChamfer(c, inset);
            int innerTop = withScaledAlpha(innerBrassArgb, a);
            int innerBot = withScaledAlpha(GuiGeo.lerpColor(innerBrassArgb, outerBrassBotArgb, 0.45f), a * 0.78f);
            drawMiteredChamferRing(geo, x + inset, y + inset, w - inset * 2.0f, h - inset * 2.0f,
                    ic, 0.65f, innerTop, innerBot);

            if (w >= 48.0f && h >= 32.0f) {
                float rOff = Math.max(4.4f, c * 0.72f + 2.2f);
                int rivetShadow = withScaledAlpha(0x8002040A, a);
                int rivetBrass = withScaledAlpha(0xD2D8AF60, a);
                float[][] pts = {
                        {x + rOff, y + rOff},
                        {x + w - rOff, y + rOff},
                        {x + rOff, y + h - rOff},
                        {x + w - rOff, y + h - rOff}
                };
                for (float[] pt : pts) {
                    geo.disc(pt[0], pt[1] + 0.35f, 1.15f, rivetShadow);
                    geo.disc(pt[0], pt[1], 0.95f, rivetBrass);
                }
            }
        }
    }

    public static void drawDualBrassLeatherBox(GuiGraphics g, float x, float y, float w, float h, float cut,
                                               float alpha, boolean lowMotion) {
        if (g == null || w <= 4.0f || h <= 4.0f || alpha <= 0.005f) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawDualBrassLeatherBox(geo, x, y, w, h, cut, alpha, lowMotion);
        geo.end();
    }

    /**
     * Draws a recessed velvet tray well with mitered sunken brass lip, inner top/left shadow,
     * and subtle sinusoidal security guilloche filigree (suppressed under {@code F6} low-motion).
     */
    public static void drawGuillocheVelvetWell(GuiGeo geo, float x, float y, float w, float h, float cut,
                                               float alpha, boolean lowMotion) {
        if (geo == null || w <= 4.0f || h <= 4.0f || alpha <= 0.005f) {
            return;
        }
        float a = Mth.clamp(alpha, 0.0f, 1.0f);
        float c = Math.max(0.0f, Math.min(cut, Math.min(w, h) * 0.45f));

        drawMiteredChamferFill(geo, x, y, w, h, c,
                withScaledAlpha(VELVET_WELL_TOP, a), withScaledAlpha(VELVET_WELL_BOTTOM, a));

        // Top & left recessed inner shadow
        if (w > c * 2.0f + 2.0f) {
            geo.rectV(x + c, y + 0.5f, x + w - c, y + Math.min(3.0f, h * 0.25f),
                    withScaledAlpha(0x68000000, a), 0x00000000);
        }
        if (h > c * 2.0f + 2.0f) {
            geo.rectH(x + 0.5f, y + c, x + Math.min(2.6f, w * 0.25f), y + h - c,
                    withScaledAlpha(0x4C000000, a), 0x00000000);
        }

        // Security guilloche sinusoidal filigree across velvet floor
        if (!lowMotion && w >= 28.0f && h >= 22.0f) {
            float gx = x + 4.0f;
            float gy = y + 3.0f;
            float gw = w - 8.0f;
            float gh = h - 6.0f;
            int lines = gh > 110.0f ? 6 : 4;
            int waveBlue = withScaledAlpha(0x158FB0FF, a);
            int waveBrass = withScaledAlpha(0x14D0A658, a);
            float step = Math.max(5.5f, gw / 26.0f);
            for (int k = 0; k < lines; k++) {
                float base = Mth.lerp((k + 0.5f) / lines, gy + 3.5f, gy + gh - 3.5f);
                float amp = Math.min(2.8f, gh * 0.04f + 0.7f);
                float phase = (k * 1.618f) + 0.45f;
                int ink = (k & 1) == 0 ? waveBlue : waveBrass;
                float prevX = gx;
                float prevY = base + Mth.sin(gx * 0.085f + phase) * amp;
                for (float cx = gx + step; cx <= gx + gw + 0.01f; cx += step) {
                    float clampedX = Math.min(gx + gw, cx);
                    float cy = base + Mth.sin(clampedX * 0.085f + phase) * amp
                            + Mth.sin(clampedX * 0.035f + phase * 1.55f) * (amp * 0.42f);
                    geo.line(prevX, prevY, clampedX, cy, 0.52f, ink);
                    prevX = clampedX;
                    prevY = cy;
                }
            }
        }

        // Mitered sunken brass lip ring (top shadow -> bottom catchlight)
        drawMiteredChamferRing(geo, x, y, w, h, c, 0.65f,
                withScaledAlpha(VELVET_LIP_TOP, a), withScaledAlpha(VELVET_LIP_BOTTOM, a));
    }

    public static void drawGuillocheVelvetWell(GuiGraphics g, float x, float y, float w, float h, float cut,
                                               float alpha, boolean lowMotion) {
        if (g == null || w <= 4.0f || h <= 4.0f || alpha <= 0.005f) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawGuillocheVelvetWell(geo, x, y, w, h, cut, alpha, lowMotion);
        geo.end();
    }

    // ==================== 2. Anti-Banding Micro-Dithered Nocturnal Vignette ====================

    /**
     * Renders a full-viewport nocturnal Pullman radial vignette subdivided with deterministic
     * interleaved-gradient micro-dithering to eliminate 8-bit dark Mach banding.
     */
    public static void drawDitheredVignette(GuiGraphics g, int width, int height, float alpha) {
        if (g == null || width <= 0 || height <= 0 || alpha <= 0.005f) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        drawDitheredVignette(geo, 0.0f, 0.0f, width, height, 0xA6070C1A, 0xEC02040A, alpha);
        geo.end();
    }

    public static void drawDitheredVignette(GuiGeo geo, float x, float y, float w, float h,
                                            int centerArgb, int edgeArgb, float alpha) {
        if (geo == null || w <= 0.0f || h <= 0.0f || alpha <= 0.005f) {
            return;
        }
        float a = Mth.clamp(alpha, 0.0f, 1.0f);
        int cols = 16;
        int rows = 10;
        int[][] gridColors = new int[rows + 1][cols + 1];

        for (int r = 0; r <= rows; r++) {
            float ny = (r / (float) rows) * 2.0f - 1.0f;
            for (int c = 0; c <= cols; c++) {
                float nx = (c / (float) cols) * 2.0f - 1.0f;
                // Elliptical radial distance biased slightly softer horizontally for widescreen train windows
                float distSq = nx * nx * 0.56f + ny * ny * 0.64f;
                float vig = Mth.clamp((float) Math.sqrt(distSq), 0.0f, 1.0f);
                float smoothVig = vig * vig * (3.0f - 2.0f * vig);
                int base = GuiGeo.lerpColor(centerArgb, edgeArgb, smoothVig);

                // Deterministic interleaved-gradient noise in [-0.5, +0.5] (+/- 1.5 LSB anti-banding dither)
                float ign = interleavedGradientNoise(c * 17 + 3, r * 23 + 7) - 0.5f;
                int dither = Math.round(ign * 3.0f);
                int ca = Mth.clamp(Math.round(((base >>> 24) & 0xFF) * a) + dither, 0, 255);
                int cr = Mth.clamp(((base >>> 16) & 0xFF) + dither, 0, 255);
                int cg = Mth.clamp(((base >>> 8) & 0xFF) + dither, 0, 255);
                int cb = Mth.clamp((base & 0xFF) + dither, 0, 255);
                gridColors[r][c] = (ca << 24) | (cr << 16) | (cg << 8) | cb;
            }
        }

        float cellW = w / cols;
        float cellH = h / rows;
        for (int r = 0; r < rows; r++) {
            float y0 = y + r * cellH;
            float y1 = (r == rows - 1) ? (y + h) : (y0 + cellH);
            for (int c = 0; c < cols; c++) {
                float x0 = x + c * cellW;
                float x1 = (c == cols - 1) ? (x + w) : (x0 + cellW);
                geo.quad(
                        x0, y0, gridColors[r][c],
                        x0, y1, gridColors[r + 1][c],
                        x1, y1, gridColors[r + 1][c + 1],
                        x1, y0, gridColors[r][c + 1]
                );
            }
        }
    }

    private static float interleavedGradientNoise(int gx, int gy) {
        float dot = 0.06711056f * gx + 0.00583715f * gy;
        float f1 = dot - (float) Math.floor(dot);
        float p = 52.9829189f * f1;
        return p - (float) Math.floor(p);
    }

    // ==================== 3. HSL Chroma-Preserving Color Lift & Wet-Ink Synthesizer ====================

    /**
     * Three-stop wet-ink palette synthesized in HSL space so dark crimson/garnet stamps retain saturated
     * hue and body instead of washing out into chalky salmon/pink.
     */
    public record WetInkShades(int highlightArgb, int midInkArgb, int deepPoolArgb) {
    }

    /**
     * Lifts dark faction/accent colors in HSL space to at least {@code minL} lightness while clamping
     * chromatic saturation into {@code [minS, maxS]}, preserving original hue and preventing chalky RGB washout.
     * Preserves any non-zero incoming alpha byte (defaulting to {@code 0xFF} when alpha is {@code 0}).
     */
    public static int liftColorHsl(int rgb, float minL) {
        return liftColorHsl(rgb, minL, 0.28f, 0.88f);
    }

    public static int liftColorHsl(int rgb, float minL, float minS, float maxS) {
        int alphaMask = (rgb >>> 24) != 0 ? (rgb & 0xFF000000) : 0xFF000000;
        float loL = Mth.clamp(minL, 0.0f, 1.0f);
        float loS = Mth.clamp(minS, 0.0f, 1.0f);
        float hiS = Mth.clamp(Math.max(loS, maxS), 0.0f, 1.0f);

        float[] hsl = rgbToHsl(rgb);
        float h = hsl[0];
        float s = hsl[1];
        float l = hsl[2];

        float targetL = Mth.clamp(Math.max(l, loL), 0.0f, 1.0f);
        if (s < 1.0e-4f) {
            int gray = Mth.clamp(Math.round(targetL * 255.0f), 0, 255);
            return alphaMask | (gray << 16) | (gray << 8) | gray;
        }
        float targetS = Mth.clamp(s, loS, hiS);
        return alphaMask | (hslToRgb(h, targetS, targetL) & 0x00FFFFFF);
    }

    /**
     * Synthesizes a saturated wet-ink gradient ({@code highlight -> midInk -> deepPool}) in HSL space
     * for {@link StampArt} philatelic blocks and rubber stamps.
     */
    public static WetInkShades synthesizeWetInkShades(int baseRgb) {
        float[] hsl = rgbToHsl(baseRgb);
        float h = hsl[0];
        float s = hsl[1];
        float l = hsl[2];

        if (s < 0.06f) {
            float hiL = Mth.clamp(Math.max(l, 0.40f), 0.36f, 0.52f);
            float midL = Mth.clamp(hiL - 0.10f, 0.24f, 0.40f);
            float poolL = Mth.clamp(hiL - 0.20f, 0.14f, 0.28f);
            return new WetInkShades(
                    0xFF000000 | hslToRgb(0.0f, 0.0f, hiL),
                    0xFF000000 | hslToRgb(0.0f, 0.0f, midL),
                    0xFF000000 | hslToRgb(0.0f, 0.0f, poolL)
            );
        }

        // Keep crimson/garnet lightness bounded to [0.40, 0.54] with high chroma so wet ink never turns pink
        boolean crimsonBand = (h <= 0.07f || h >= 0.90f);
        float maxHiL = crimsonBand ? 0.50f : 0.55f;
        float minHiL = crimsonBand ? 0.40f : 0.42f;
        float hiL = Mth.clamp(Math.max(l, minHiL), minHiL, maxHiL);
        float midL = Mth.clamp(hiL - 0.11f, 0.27f, 0.43f);
        float poolL = Mth.clamp(hiL - 0.21f, 0.16f, 0.30f);

        float hiS = Mth.clamp(Math.max(s, 0.70f), 0.66f, 0.92f);
        float midS = Mth.clamp(Math.max(s, 0.74f), 0.70f, 0.94f);
        float poolS = Mth.clamp(Math.max(s, 0.76f), 0.72f, 0.95f);

        return new WetInkShades(
                0xFF000000 | hslToRgb(h, hiS, hiL),
                0xFF000000 | hslToRgb(h, midS, midL),
                0xFF000000 | hslToRgb(h, poolS, poolL)
        );
    }

    /**
     * Converts 24/32-bit RGB to normalized HSL {@code [h, s, l]} each in {@code [0, 1]}.
     */
    public static float[] rgbToHsl(int rgb) {
        float rf = ((rgb >>> 16) & 0xFF) / 255.0f;
        float gf = ((rgb >>> 8) & 0xFF) / 255.0f;
        float bf = (rgb & 0xFF) / 255.0f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float l = (max + min) * 0.5f;
        float delta = max - min;
        if (delta < 1.0e-4f) {
            return new float[]{0.0f, 0.0f, l};
        }
        float s = l > 0.5f ? delta / (2.0f - max - min) : delta / (max + min);
        float h;
        if (max == rf) {
            h = ((gf - bf) / delta + (gf < bf ? 6.0f : 0.0f)) / 6.0f;
        } else if (max == gf) {
            h = ((bf - rf) / delta + 2.0f) / 6.0f;
        } else {
            h = ((rf - gf) / delta + 4.0f) / 6.0f;
        }
        return new float[]{h - (float) Math.floor(h), Mth.clamp(s, 0.0f, 1.0f), Mth.clamp(l, 0.0f, 1.0f)};
    }

    /**
     * Converts normalized HSL {@code (h, s, l)} in {@code [0, 1]} to 24-bit {@code 0xRRGGBB}.
     */
    public static int hslToRgb(float h, float s, float l) {
        float cs = Mth.clamp(s, 0.0f, 1.0f);
        float cl = Mth.clamp(l, 0.0f, 1.0f);
        if (cs <= 1.0e-4f) {
            int v = Mth.clamp(Math.round(cl * 255.0f), 0, 255);
            return (v << 16) | (v << 8) | v;
        }
        float ch = h - (float) Math.floor(h);
        float q = cl < 0.5f ? cl * (1.0f + cs) : cl + cs - cl * cs;
        float p = 2.0f * cl - q;
        int r = Mth.clamp(Math.round(hueToChannel(p, q, ch + 1.0f / 3.0f) * 255.0f), 0, 255);
        int g = Mth.clamp(Math.round(hueToChannel(p, q, ch) * 255.0f), 0, 255);
        int b = Mth.clamp(Math.round(hueToChannel(p, q, ch - 1.0f / 3.0f) * 255.0f), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static float hueToChannel(float p, float q, float t) {
        float u = t - (float) Math.floor(t);
        if (u < 1.0f / 6.0f) return p + (q - p) * 6.0f * u;
        if (u < 0.5f) return q;
        if (u < 2.0f / 3.0f) return p + (q - p) * (2.0f / 3.0f - u) * 6.0f;
        return p;
    }

    // ==================== 4. Fixed <= 2ms Sub-Stepped 2nd-Order Spring Primitives ====================

    /**
     * Second-order damped harmonic oscillator integrated in fixed {@code <= 2ms} ({@code 0.002f}s) RK4 substeps
     * for strict framerate invariance, continuous mid-flight target reversal, and {@code 0ms} snap under {@code F6}.
     */
    public static final class Spring1D {
        public static final float MAX_SUBSTEP_SEC = 0.002f;
        public static final float MAX_FRAME_DT_SEC = 0.100f;
        private static final float REST_POS_EPS = 1.0e-4f;
        private static final float REST_VEL_EPS = 1.0e-3f;

        private float pos;
        private float vel;

        public Spring1D() {
            this(0.0f);
        }

        public float value() {
            return this.pos;
        }

        public Spring1D(float initialPos) {
            this.pos = Float.isFinite(initialPos) ? initialPos : 0.0f;
            this.vel = 0.0f;
        }

        public float pos() {
            return pos;
        }

        public float vel() {
            return vel;
        }

        public void snap(float value) {
            if (Float.isFinite(value)) {
                this.pos = value;
            }
            this.vel = 0.0f;
        }

        public void impulse(float dv) {
            if (Float.isFinite(dv)) {
                this.vel += dv;
            }
        }

        public boolean isAtRest(float target) {
            return Math.abs(target - pos) <= REST_POS_EPS && Math.abs(vel) <= REST_VEL_EPS;
        }

        public float step(float target, float dtSec, float omega, float zeta, boolean lowMotion) {
            if (!Float.isFinite(target)) {
                return pos;
            }
            if (lowMotion || omega <= 0.0f) {
                snap(target);
                return pos;
            }
            if (!Float.isFinite(dtSec) || dtSec <= 0.0f) {
                return pos;
            }
            float clampedDt = Math.min(dtSec, MAX_FRAME_DT_SEC);
            float w = Math.max(0.001f, omega);
            float z = Math.max(0.0f, zeta);
            float w2 = w * w;
            float twoZW = 2.0f * z * w;

            int substeps = Math.max(1, (int) Math.ceil(clampedDt / MAX_SUBSTEP_SEC));
            float h = clampedDt / substeps;

            float x = this.pos;
            float v = this.vel;
            for (int i = 0; i < substeps; i++) {
                // 4-stage RK4 over each <= 2ms substep for machine-precision framerate invariance
                float k1x = v;
                float k1v = w2 * (target - x) - twoZW * v;

                float x2 = x + 0.5f * h * k1x;
                float v2 = v + 0.5f * h * k1v;
                float k2x = v2;
                float k2v = w2 * (target - x2) - twoZW * v2;

                float x3 = x + 0.5f * h * k2x;
                float v3 = v + 0.5f * h * k2v;
                float k3x = v3;
                float k3v = w2 * (target - x3) - twoZW * v3;

                float x4 = x + h * k3x;
                float v4 = v + h * k3v;
                float k4x = v4;
                float k4v = w2 * (target - x4) - twoZW * v4;

                x += (h / 6.0f) * (k1x + 2.0f * k2x + 2.0f * k3x + k4x);
                v += (h / 6.0f) * (k1v + 2.0f * k2v + 2.0f * k3v + k4v);
            }

            if (Math.abs(target - x) <= REST_POS_EPS && Math.abs(v) <= REST_VEL_EPS) {
                this.pos = target;
                this.vel = 0.0f;
            } else {
                this.pos = x;
                this.vel = v;
            }
            return this.pos;
        }
    }

    /**
     * Asymmetric modal panel choreography: spring-driven entrance ({@code omega=24, zeta=0.88}) with
     * staggered card cascade, paired with a crisp {@code 135ms} accelerating cubic exit and deterministic
     * {@link #seekForSelfTest(float, boolean)} keyframe locking for real-client screenshot audits.
     */
    public static final class PanelTransition {
        public static final float DEFAULT_ENTER_OMEGA = 24.0f;
        public static final float DEFAULT_ENTER_ZETA = 0.88f;
        public static final float DEFAULT_EXIT_DURATION_MS = 135.0f;
        public static final float DEFAULT_STAGGER_STEP_MS = 28.0f;
        public static final float DEFAULT_STAGGER_DUR_MS = 175.0f;
        public static final float ENTER_TIMELINE_MS = 330.0f;
        public static final float ENTER_SLIDE_PX = 15.2f;
        public static final float EXIT_SLIDE_PX = 8.6f;
        private static final float MAX_STAGGER_DELAY_MS = 224.0f;

        private final Spring1D spring = new Spring1D(0.0f);
        private final float enterOmega;
        private final float enterZeta;
        private final float exitDurationMs;

        private float elapsedEnterMs;
        private float exitElapsedMs;
        private float exitStartValue = 1.0f;
        private float progress;
        private boolean exiting;
        private boolean frozenForSelfTest;

        public PanelTransition() {
            this(DEFAULT_ENTER_OMEGA, DEFAULT_ENTER_ZETA, DEFAULT_EXIT_DURATION_MS);
        }

        public PanelTransition(float enterOmega, float enterZeta, float exitDurationMs) {
            this.enterOmega = Math.max(0.1f, enterOmega);
            this.enterZeta = Math.max(0.0f, enterZeta);
            this.exitDurationMs = Math.max(1.0f, exitDurationMs);
        }

        /**
         * Monotonically accelerating cubic close curve {@code 0.94*t + 0.06*t^3} so {@code 135ms} modal exit
         * begins immediately with zero dead hold and reaches mid-fade ({@code alpha ~ 0.42}, {@code +5px} drop)
         * at {@code t = 60%}.
         */
        public static float exitEaseIn(float normalizedTime) {
            float t = Mth.clamp(normalizedTime, 0.0f, 1.0f);
            return 0.94f * t + 0.06f * t * t * t;
        }

        public void reset(boolean lowMotion) {
            this.frozenForSelfTest = false;
            this.exiting = false;
            this.exitElapsedMs = 0.0f;
            this.exitStartValue = 1.0f;
            if (lowMotion) {
                this.spring.snap(1.0f);
                this.progress = 1.0f;
                this.elapsedEnterMs = ENTER_TIMELINE_MS * 4.0f;
            } else {
                this.spring.snap(0.0f);
                this.progress = 0.0f;
                this.elapsedEnterMs = 0.0f;
            }
        }

        public void beginExit(boolean lowMotion) {
            this.frozenForSelfTest = false;
            if (lowMotion) {
                this.exiting = true;
                this.exitStartValue = 0.0f;
                this.exitElapsedMs = exitDurationMs;
                this.progress = 0.0f;
                this.spring.snap(0.0f);
                return;
            }
            if (!this.exiting) {
                this.exiting = true;
                this.exitStartValue = Mth.clamp(this.progress, 0.0f, 1.0f);
                this.exitElapsedMs = 0.0f;
                if (this.exitStartValue <= 0.001f) {
                    this.exitElapsedMs = exitDurationMs;
                    this.progress = 0.0f;
                }
            }
        }

        public void cancelExit() {
            if (this.exiting) {
                this.exiting = false;
                this.exitElapsedMs = 0.0f;
                this.spring.snap(this.progress);
            }
        }

        public float update(float dtSec, boolean lowMotion) {
            if (this.frozenForSelfTest) {
                return this.progress;
            }
            if (lowMotion) {
                this.progress = this.exiting ? 0.0f : 1.0f;
                this.spring.snap(this.progress);
                if (this.exiting) {
                    this.exitElapsedMs = exitDurationMs;
                } else {
                    this.elapsedEnterMs = ENTER_TIMELINE_MS * 4.0f;
                }
                return this.progress;
            }
            float safeDt = Float.isFinite(dtSec) ? Mth.clamp(dtSec, 0.0f, Spring1D.MAX_FRAME_DT_SEC) : 0.0f;
            if (this.exiting) {
                this.exitElapsedMs += safeDt * 1000.0f;
                float t = Mth.clamp(this.exitElapsedMs / this.exitDurationMs, 0.0f, 1.0f);
                this.progress = this.exitStartValue * (1.0f - exitEaseIn(t));
                this.spring.snap(this.progress);
            } else {
                this.elapsedEnterMs += safeDt * 1000.0f;
                this.progress = this.spring.step(1.0f, safeDt, this.enterOmega, this.enterZeta, false);
            }
            return this.progress;
        }

        /**
         * Returns the per-item staggered reveal progress in {@code [0, 1]} for item {@code index}.
         */
        public float stagger(int index, float stepMs, float durMs) {
            if (this.exiting) {
                return Mth.clamp(this.progress, 0.0f, 1.0f);
            }
            int safeIndex = Math.max(0, index);
            float delay = Math.min(safeIndex * Math.max(0.0f, stepMs), MAX_STAGGER_DELAY_MS);
            float dur = Math.max(1.0f, durMs);
            float raw = Mth.clamp((this.elapsedEnterMs - delay) / dur, 0.0f, 1.0f);
            float inv = 1.0f - raw;
            return 1.0f - inv * inv * inv;
        }

        /**
         * Deterministically seeks and freezes the transition at normalized keyframe {@code targetProgress} in {@code [0, 1]}
         * (either along the entrance timeline when {@code exitingMode == false}, or along the {@code 135ms} close curve
         * when {@code exitingMode == true}) so multi-frame real-client screenshot audits capture exact motion keyframes.
         */
        public void seekForSelfTest(float targetProgress, boolean exitingMode) {
            float p = Mth.clamp(targetProgress, 0.0f, 1.0f);
            this.frozenForSelfTest = true;
            this.exiting = exitingMode;
            if (exitingMode) {
                this.elapsedEnterMs = ENTER_TIMELINE_MS * 2.0f;
                this.exitStartValue = 1.0f;
                this.exitElapsedMs = p * this.exitDurationMs;
                this.progress = 1.0f - exitEaseIn(p);
                this.spring.snap(this.progress);
            } else if (p >= 0.999f) {
                this.elapsedEnterMs = ENTER_TIMELINE_MS * 2.0f;
                this.exitElapsedMs = 0.0f;
                this.spring.snap(1.0f);
                this.progress = 1.0f;
            } else {
                this.exitElapsedMs = 0.0f;
                this.elapsedEnterMs = p * ENTER_TIMELINE_MS;
                this.spring.snap(0.0f);
                this.progress = this.spring.step(1.0f, this.elapsedEnterMs / 1000.0f,
                        this.enterOmega, this.enterZeta, false);
            }
        }

        public void unfreezeForSelfTest() {
            this.frozenForSelfTest = false;
        }

        public boolean isFrozenForSelfTest() {
            return frozenForSelfTest;
        }

        public boolean isExiting() {
            return exiting;
        }

        public boolean isExitComplete() {
            return exiting && !frozenForSelfTest
                    && (progress <= 0.001f || exitElapsedMs >= exitDurationMs);
        }

        public float progress() {
            return progress;
        }

        public float alpha() {
            return Mth.clamp(progress, 0.0f, 1.0f);
        }

        public float scale() {
            return 1.0f;
        }

        public float translateY() {
            float span = exiting ? EXIT_SLIDE_PX : ENTER_SLIDE_PX;
            return (1.0f - Mth.clamp(progress, 0.0f, 1.0f)) * span;
        }

        /**
         * Integer-pixel vertical offset ({@code +8px -> 0px} at {@code t=20%..100%} entry;
         * {@code 0px -> +5px -> +9px} along {@code 135ms} exit) preserving crisp {@code 1.0f} typography.
         */
        public int offsetYPx() {
            return Math.round(translateY());
        }

        public float elapsedEnterMs() {
            return elapsedEnterMs;
        }

        public float exitElapsedMs() {
            return exitElapsedMs;
        }
    }

    // ==================== 5. 1.0f Integer-Pixel Monospace Digit & Safe Alpha Typography ====================

    /**
     * Returns {@code true} iff {@code (argb >>> 24) >= 8}, guarding against Minecraft's low-alpha opaque text flash.
     */
    public static boolean isSafeTextAlpha(int argb) {
        return (argb >>> 24) >= MIN_SAFE_TEXT_ALPHA;
    }

    public static int withScaledAlpha(int argb, float factor) {
        int baseA = (argb >>> 24) & 0xFF;
        int scaledA = Mth.clamp(Math.round(baseA * Mth.clamp(factor, 0.0f, 1.0f)), 0, 255);
        return (scaledA << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * Measures the exact 1.0f pixel width of {@code text} when ASCII digits {@code '0'..'9'} use fixed tabular advance.
     */
    public static int measureMonospaceDigits(Font font, String text) {
        if (font == null || text == null || text.isEmpty()) {
            return 0;
        }
        int digitAdvance = Math.max(6, font.width("0"));
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '0' && ch <= '9') {
                total += digitAdvance;
            } else {
                total += font.width(String.valueOf(ch));
            }
        }
        return total;
    }

    /**
     * Draws {@code text} at strict {@code 1.0f} integer-pixel coordinates with tabular fixed-width alignment
     * on ASCII digits {@code '0'..'9'} and an automatic {@link #isSafeTextAlpha(int)} guard.
     */
    public static int drawMonospaceDigits(GuiGraphics g, Font font, String text,
                                          int x, int y, int argb, boolean shadow) {
        if (!isSafeTextAlpha(argb) || g == null || font == null || text == null || text.isEmpty()) {
            return x;
        }
        int digitAdvance = Math.max(6, font.width("0"));
        int cursorX = x;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String glyph = String.valueOf(ch);
            if (ch >= '0' && ch <= '9') {
                int glyphW = font.width(glyph);
                int drawX = cursorX + (digitAdvance - glyphW) / 2;
                g.drawString(font, glyph, drawX, y, argb, shadow);
                cursorX += digitAdvance;
            } else {
                g.drawString(font, glyph, cursorX, y, argb, shadow);
                cursorX += font.width(glyph);
            }
        }
        return cursorX;
    }
}
