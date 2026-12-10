package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * The walnut desk, articulated 3D brass reading lamp, light-gated atmospheric Tyndall dust motes,
 * and shared 3D hardware/item caches share a 1600x900 design space.
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveBackdrop implements AutoCloseable {
    static final int DUST_MOTE_COUNT = 56;

    private final ArchiveLamp lamp = new ArchiveLamp();
    private final float[] dustU = new float[DUST_MOTE_COUNT];
    private final float[] dustV = new float[DUST_MOTE_COUNT];
    private final float[] dustVelX = new float[DUST_MOTE_COUNT];
    private final float[] dustVelY = new float[DUST_MOTE_COUNT];
    private final float[] dustRadius = new float[DUST_MOTE_COUNT];
    private final float[] dustPhaseA = new float[DUST_MOTE_COUNT];
    private final float[] dustPhaseB = new float[DUST_MOTE_COUNT];
    private final float[] dustTwinkleFreq = new float[DUST_MOTE_COUNT];
    private boolean dustSeeded;

    static float photoScale(int w, int h) {
        return Math.min(w / 1600.0f, h / 900.0f);
    }

    ArchiveLamp lamp() {
        return lamp;
    }

    void onScreenOpened(boolean animated) {
        lamp.onScreenOpened(animated);
        ensureDustSeeded();
    }

    void triggerCarriageShimmer() {
        lamp.triggerCarriageShimmer();
    }

    boolean mouseClicked(double mx, double my, int w, int h) {
        return lamp.onMouseClicked(mx, my, w, h);
    }

    private void ensureDustSeeded() {
        if (dustSeeded) return;
        dustSeeded = true;
        for (int i = 0; i < DUST_MOTE_COUNT; i++) {
            // Quasi-random golden-ratio distribution across the viewport
            dustU[i] = (i * 0.6180339887f + 0.137f) % 1.0f;
            dustV[i] = (DecoArt.hash(i * 31 + 11) * 0.85f + (i / (float) DUST_MOTE_COUNT) * 0.15f) % 1.0f;
            // Defocused bokeh sizes in [0.8px, 2.6px]
            float sizeCurve = (float) Math.pow(DecoArt.hash(i * 47 + 5), 1.35);
            dustRadius[i] = 0.80f + 1.80f * sizeCurve;
            // Slow thermal-convection drift speed in [3.0, 8.0] px/s
            float speed = 3.0f + 5.0f * DecoArt.hash(i * 73 + 19);
            float driftAng = (DecoArt.hash(i * 97 + 29) - 0.5f) * 2.1f - 0.42f;
            dustVelX[i] = Mth.cos(driftAng) * speed;
            dustVelY[i] = Mth.sin(driftAng) * speed;
            dustPhaseA[i] = DecoArt.hash(i * 59 + 3) * Mth.TWO_PI;
            dustPhaseB[i] = DecoArt.hash(i * 83 + 41) * Mth.TWO_PI;
            dustTwinkleFreq[i] = 1.15f + 1.85f * DecoArt.hash(i * 109 + 7);
        }
    }

    void renderDesk(GuiGraphics g, int w, int h, int mouseX, int mouseY, float dt,
                    float openProgress, float alpha, boolean animated, boolean lightweight) {
        renderDesk(g, w, h, mouseX, mouseY, dt, 0.0f, openProgress, alpha, animated, lightweight);
    }

    void renderDesk(GuiGraphics g, int w, int h, int mouseX, int mouseY, float dt, float timeSec,
                    float openProgress, float alpha, boolean animated, boolean lightweight) {
        if (alpha <= 0.01f) return;
        ArchiveMaterial.beginFrame(w, h, lightweight);
        lamp.step(w, h, mouseX, mouseY, dt, timeSec, openProgress, animated);
        ArchiveMaterial.draw(g, ArchiveMaterial.WALNUT_DESK, 0, 0, w, h, alpha);
    }

    /**
     * Renders light-gated atmospheric Tyndall dust motes & soft volumetric beam haze above the ledger/dossier
     * and strictly beneath {@link #renderLampForeground}. Zero texture-atlas pixels; additive warm-gold blending
     * ({@code GL_SRC_ALPHA, GL_ONE}); completely invisible in unlit dark regions and disabled in lightweight mode.
     */
    void renderAtmosphericDust(GuiGraphics g, int w, int h, float dt, float timeSec,
                               float alpha, boolean lightweight) {
        if (lightweight || alpha <= 0.01f || w <= 16 || h <= 16) return;
        ensureDustSeeded();

        float lx = lamp.lampScreenX();
        float ly = lamp.lampScreenY();
        float bx = lamp.beamDirX();
        float by = lamp.beamDirY();
        float bLen = Mth.sqrt(bx * bx + by * by);
        if (bLen > 1e-4f) {
            bx /= bLen;
            by /= bLen;
        } else {
            bx = 0.84f;
            by = 0.54f;
        }
        float filament = Mth.clamp(lamp.filamentIntensity(), 0.0f, 1.35f);
        if (filament <= 0.05f) return;

        float clampedDt = Mth.clamp(dt, 0.0f, 0.05f);
        float diag = Mth.sqrt((float) w * w + (float) h * h);
        float beamAngle = (float) Mth.atan2(by, bx);

        GuiGeo glow = GuiGeo.glow(g);

        // 1) Softly scattered, angularly & radially feathered Tyndall air veil (zero hard cone edges)
        drawScatteredBeamVeil(glow, lx, ly, beamAngle, 0.96f, 4.0f, diag * 0.74f,
                0.024f * filament * alpha, 0xFFFFCE86, 0xFFFFB862);

        // 2) 56 procedural defocused bokeh dust motes strictly gated by pow(beamField, 1.55) * smoothstep(0.08, 0.28, beamField)
        for (int i = 0; i < DUST_MOTE_COUNT; i++) {
            float brownianX = Mth.sin(timeSec * 0.75f + dustPhaseA[i]) * 2.1f
                    + Mth.cos(timeSec * 1.35f + dustPhaseB[i]) * 1.1f;
            float brownianY = Mth.cos(timeSec * 0.68f + dustPhaseB[i]) * 1.9f
                    + Mth.sin(timeSec * 1.22f + dustPhaseA[i]) * 0.9f;
            dustU[i] = wrapUnit(dustU[i] + ((dustVelX[i] + brownianX) * clampedDt) / w);
            dustV[i] = wrapUnit(dustV[i] + ((dustVelY[i] + brownianY) * clampedDt) / h);

            float px = (dustU[i] * 1.08f - 0.04f) * w;
            float py = (dustV[i] * 1.08f - 0.04f) * h;

            float beamField = ArchiveLamp.evalBeamField(px, py, lx, ly, bx, by, w, h);
            float lightGate = ArchiveLamp.computeDustLightGate(beamField);
            if (lightGate <= 0.002f) continue;

            float breathe = 0.56f + 0.44f * Mth.sin(timeSec * dustTwinkleFreq[i] + dustPhaseA[i])
                    * (0.76f + 0.24f * Mth.cos(timeSec * (dustTwinkleFreq[i] * 0.63f) + dustPhaseB[i]));
            float r = dustRadius[i];
            float sizeDensity = r >= 1.85f ? 0.42f : 0.62f;
            float moteAlpha = Mth.clamp(lightGate * filament * breathe * sizeDensity * alpha, 0.0f, 0.70f);
            if (moteAlpha <= 0.005f) continue;

            int alpha255 = Math.round(255.0f * moteAlpha);
            if (r >= 1.75f) {
                // Out-of-focus foreground bokeh mote: soft warm amber bokeh disc + luminous ring
                glow.softGlow(px, py, r * 1.65f, r * 1.65f, 0xFFFFC670, Math.round(alpha255 * 0.44f));
                glow.ring(px, py, r * 0.52f, r * 1.02f,
                        DecoArt.a(0xFFFFE5A8, moteAlpha * 0.36f));
            } else {
                // Focal-plane fine golden dust glint
                glow.softGlow(px, py, r * 1.55f, r * 1.55f, 0xFFFFDF9E, Math.round(alpha255 * 0.74f));
            }
        }
        glow.end();
    }

    /**
     * Renders a delicate cool-silver 3D volumetric air shaft slanting down from the single upper-front carriage window
     * strictly when the desk reading lamp is OFF ({@code lampDarkness > 0}). Sweeps unidirectionally right-to-left
     * across the 3-lamp periodic lattice so the outgoing left beam tail hands off seamlessly to the incoming right beam.
     */
    void renderNocturnalWindowAirShaft(GuiGraphics g, int w, int h, float alpha, boolean lightweight) {
        if (lightweight || alpha <= 0.01f || w <= 16 || h <= 16) return;
        float dark = ArchiveMaterial.lampDarkness();
        if (dark <= 0.01f) return;

        float phase = ArchiveMaterial.windowPhase();
        phase = phase - (float) Math.floor(phase);
        float pitch = ArchiveMaterial.windowLampPitch();
        if (pitch <= 0.5f) {
            pitch = ArchiveLamp.computeTrainLampPitch(w, h);
        }

        float nyTop = -0.16f;
        float nyBot = 0.98f;
        float topY = nyTop * h;
        float botY = nyBot * h;
        float depthTop = ArchiveLamp.WALL_BASE_DEPTH + ArchiveLamp.WALL_DEPTH_SLOPE * Mth.clamp(nyTop, -0.15f, 1.25f);
        float depthBot = ArchiveLamp.WALL_BASE_DEPTH + ArchiveLamp.WALL_DEPTH_SLOPE * Mth.clamp(nyBot, -0.15f, 1.25f);
        float perspTop = ArchiveLamp.PERSP_BASE + ArchiveLamp.PERSP_SLOPE * Mth.clamp(nyTop, -0.15f, 1.25f);
        float perspBot = ArchiveLamp.PERSP_BASE + ArchiveLamp.PERSP_SLOPE * Mth.clamp(nyBot, -0.15f, 1.25f);

        GuiGeo glow = GuiGeo.glow(g);
        for (int k = -1; k <= 1; k++) {
            float s = (phase - 0.5f + k) * pitch;
            float absS = Math.abs(s);
            float supportEnv = 1.0f - ArchiveLamp.smoothstepPublic(0.58f * pitch, 1.38f * pitch, absS);
            if (supportEnv <= 0.002f) continue;

            float s2 = Math.min(s * s, 2.4f);
            float lampPower = supportEnv / (float) Math.pow(1.0 + 0.38 * s2, 0.78);
            if (lampPower <= 0.01f) continue;

            float foreshorten = 1.0f - 0.22f * Math.min(1.15f, absS);
            float topCenter = w * 0.5f + (ArchiveLamp.WALL_PIVOT_AX - s * depthTop) * h;
            float botCenter = w * 0.5f + (ArchiveLamp.WALL_PIVOT_AX - s * depthBot) * h;
            float topHalfW = h * (ArchiveLamp.WIN_HALF_W * perspTop * foreshorten);
            float botHalfW = h * (ArchiveLamp.WIN_HALF_W * perspBot * foreshorten);

            int cTop = DecoArt.a(0xFFB8D4FF, 0.025f * dark * lampPower * alpha);
            int cEdgeTop = DecoArt.a(0xFF7EA6E8, 0.0f);
            int cBot = DecoArt.a(0xFF94B8F0, 0.0065f * dark * lampPower * alpha);
            int cEdgeBot = DecoArt.a(0xFF7EA6E8, 0.0f);

            // Left feathered volumetric window-pane flank
            glow.quad(
                    topCenter - topHalfW, topY, cEdgeTop,
                    botCenter - botHalfW, botY, cEdgeBot,
                    botCenter - botHalfW * 0.16f, botY, cBot,
                    topCenter - topHalfW * 0.16f, topY, cTop
            );
            // Right feathered volumetric window-pane flank (split softly around the central window mullion)
            glow.quad(
                    topCenter + topHalfW * 0.16f, topY, cTop,
                    botCenter + botHalfW * 0.16f, botY, cBot,
                    botCenter + botHalfW, botY, cEdgeBot,
                    topCenter + topHalfW, topY, cEdgeTop
            );
        }
        glow.end();
    }

    /**
     * Draws a wide, softly scattered volumetric air veil using a 20-slice angular cosine bell
     * (reaching exact 0 at both side edges) and 3-band radial attenuation to eliminate sharp cone edges.
     */
    private static void drawScatteredBeamVeil(GuiGeo glow, float lx, float ly,
                                              float beamAngle, float halfAngle,
                                              float rInner, float rOuter,
                                              float peakAlpha, int coreRgb, int outerRgb) {
        if (peakAlpha <= 0.0005f || rOuter <= rInner) return;
        final int slices = 20;
        float span = rOuter - rInner;
        float[] radii = {rInner, rInner + span * 0.24f, rInner + span * 0.58f, rOuter};
        float[] radW = {0.92f, 0.48f, 0.14f, 0.0f};
        int[] bandRgb = {
                coreRgb,
                DecoArt.mix(coreRgb, outerRgb, 0.35f),
                DecoArt.mix(coreRgb, outerRgb, 0.72f),
                outerRgb
        };

        for (int i = 0; i < slices; i++) {
            float u0 = (i / (float) slices) * 2.0f - 1.0f;
            float u1 = ((i + 1) / (float) slices) * 2.0f - 1.0f;
            float a0 = beamAngle + u0 * halfAngle;
            float a1 = beamAngle + u1 * halfAngle;
            float w0 = (i == 0) ? 0.0f
                    : (float) Math.pow(Math.max(0.0f, Mth.cos(u0 * Mth.HALF_PI)), 1.65);
            float w1 = (i + 1 == slices) ? 0.0f
                    : (float) Math.pow(Math.max(0.0f, Mth.cos(u1 * Mth.HALF_PI)), 1.65);
            if (w0 <= 1e-4f && w1 <= 1e-4f) continue;

            float c0 = Mth.cos(a0);
            float s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1);
            float s1 = Mth.sin(a1);

            for (int b = 0; b < 3; b++) {
                float rA = radii[b];
                float rB = radii[b + 1];
                int col00 = DecoArt.a(bandRgb[b], peakAlpha * w0 * radW[b]);
                int col01 = DecoArt.a(bandRgb[b + 1], peakAlpha * w0 * radW[b + 1]);
                int col11 = DecoArt.a(bandRgb[b + 1], peakAlpha * w1 * radW[b + 1]);
                int col10 = DecoArt.a(bandRgb[b], peakAlpha * w1 * radW[b]);
                glow.quad(
                        lx + c0 * rA, ly + s0 * rA, col00,
                        lx + c0 * rB, ly + s0 * rB, col01,
                        lx + c1 * rB, ly + s1 * rB, col11,
                        lx + c1 * rA, ly + s1 * rA, col10
                );
            }
        }
    }

    private static float wrapUnit(float v) {
        float m = v % 1.0f;
        return m < 0.0f ? m + 1.0f : m;
    }

    void renderLampForeground(GuiGraphics g, int w, int h, int mouseX, int mouseY, float alpha) {
        if (alpha <= 0.01f) return;
        lamp.draw(g, w, h, mouseX, mouseY, alpha);
    }

    @Override
    public void close() {
        lamp.close();
        ArchiveHardware3D.closeShared();
        ArchiveItemModel3D.closeShared();
    }
}
