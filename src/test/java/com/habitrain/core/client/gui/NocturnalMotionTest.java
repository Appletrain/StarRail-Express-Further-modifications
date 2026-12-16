package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Round 01 L2 motion, mitered 45-degree chamfer geometry, HSL chroma-preserving ink,
 * {@code < 8} text alpha guard, and unified {@code F6} low-motion preference bridge.
 */
class NocturnalMotionTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        ClientVisualPreferences.resetForTest(null);
    }

    @Test
    void chamferInsetKPreservesExactPerpendicularThicknessAcrossAllEightMiteredSides() {
        float expectedK = (float) (2.0 - Math.sqrt(2.0));
        assertEquals(expectedK, NocturnalMotion.CHAMFER_INSET_K, 1.0e-6f);
        assertEquals(0.58578644f, NocturnalMotion.CHAMFER_INSET_K, 1.0e-6f);

        float outerCut = 10.0f;
        float stroke = 3.5f;
        float innerCut = NocturnalMotion.innerChamfer(outerCut, stroke);
        assertEquals(outerCut - stroke * expectedK, innerCut, 1.0e-6f);
        assertEquals(0.0f, NocturnalMotion.innerChamfer(4.0f, 20.0f), 1.0e-6f,
                "Large insets must clamp inner chamfer cleanly at 0 without negative inversion");

        float w = 120.0f;
        float h = 80.0f;
        float[] outer = NocturnalMotion.miteredOctagonVertices(0.0f, 0.0f, w, h, outerCut);
        float[] inner = RailArt.chamferInset(0.0f, 0.0f, w, h, outerCut, stroke);

        for (int edge = 0; edge < 8; edge++) {
            int next = (edge + 1) & 7;
            float ox0 = outer[edge * 2];
            float oy0 = outer[edge * 2 + 1];
            float ox1 = outer[next * 2];
            float oy1 = outer[next * 2 + 1];

            float dx = ox1 - ox0;
            float dy = oy1 - oy0;
            float len = (float) Math.hypot(dx, dy);
            assertTrue(len > 1.0f, "Edge " + edge + " must be non-degenerate");
            // Unit inward normal for clockwise screen-space polygon (y downward)
            float nx = -dy / len;
            float ny = dx / len;

            float ix0 = inner[edge * 2];
            float iy0 = inner[edge * 2 + 1];
            float ix1 = inner[next * 2];
            float iy1 = inner[next * 2 + 1];

            float perp0 = (ix0 - ox0) * nx + (iy0 - oy0) * ny;
            float perp1 = (ix1 - ox0) * nx + (iy1 - oy0) * ny;
            assertEquals(stroke, perp0, 1.0e-4f, "Edge " + edge + " start vertex perpendicular thickness mismatch");
            assertEquals(stroke, perp1, 1.0e-4f, "Edge " + edge + " end vertex perpendicular thickness mismatch");
        }
    }

    @Test
    void chamferTopCrownTrapezoidSeatsFlushInside45DegreeBevelsWithZeroCornerEars() {
        float x = 10.0f;
        float y = 20.0f;
        float w = 44.0f;
        float h = 54.0f;
        float outerCut = 3.0f;
        float inset = 1.0f;
        float crownH = 2.0f;

        float ic = NocturnalMotion.innerChamfer(outerCut, inset);
        float[] innerOct = NocturnalMotion.miteredOctagonVertices(
                x + inset, y + inset, w - 2.0f * inset, h - 2.0f * inset, ic);
        float[] crown = NocturnalMotion.chamferTopCrownVertices(x, y, w, outerCut, inset, crownH);

        // Top corners of crown must match the inner octagon's top horizontal edge endpoints exactly
        assertEquals(innerOct[0], crown[0], 1.0e-5f, "Crown top-left X must align with inner octagon top-left");
        assertEquals(innerOct[1], crown[1], 1.0e-5f, "Crown top-left Y must align with inner octagon top");
        assertEquals(innerOct[2], crown[2], 1.0e-5f, "Crown top-right X must align with inner octagon top-right");
        assertEquals(innerOct[3], crown[3], 1.0e-5f, "Crown top-right Y must align with inner octagon top");

        // Bottom corners must expand outward at exact 45-degree slope (+/- crownH) without exceeding inner left/right edges
        assertEquals(crown[0] - crownH, crown[6], 1.0e-5f, "Left crown bevel must follow 45-degree slope");
        assertEquals(crown[2] + crownH, crown[4], 1.0e-5f, "Right crown bevel must follow 45-degree slope");
        assertEquals(crown[1] + crownH, crown[5], 1.0e-5f);
        assertEquals(crown[1] + crownH, crown[7], 1.0e-5f);
        assertTrue(crown[6] >= x + inset - 1.0e-5f, "Crown bottom-left must never protrude past inner left border");
        assertTrue(crown[4] <= x + w - inset + 1.0e-5f, "Crown bottom-right must never protrude past inner right border");
    }

    @Test
    void spring1dSubstepsAreFramerateInvariantAndSnapInstantlyUnderLowMotion() {
        float omega = 24.0f;
        float zeta = 0.88f;

        NocturnalMotion.Spring1D fps20 = new NocturnalMotion.Spring1D(0.0f);
        for (int i = 0; i < 3; i++) {
            fps20.step(1.0f, 0.050f, omega, zeta, false);
        }

        NocturnalMotion.Spring1D fps60 = new NocturnalMotion.Spring1D(0.0f);
        for (int i = 0; i < 9; i++) {
            fps60.step(1.0f, 0.150f / 9.0f, omega, zeta, false);
        }

        NocturnalMotion.Spring1D fps100 = new NocturnalMotion.Spring1D(0.0f);
        for (int i = 0; i < 15; i++) {
            fps100.step(1.0f, 0.010f, omega, zeta, false);
        }

        NocturnalMotion.Spring1D fps1000 = new NocturnalMotion.Spring1D(0.0f);
        for (int i = 0; i < 150; i++) {
            fps1000.step(1.0f, 0.001f, omega, zeta, false);
        }

        assertEquals(fps1000.pos(), fps20.pos(), 1.0e-4f, "20 FPS vs 1000 FPS must match within 1e-4");
        assertEquals(fps1000.pos(), fps60.pos(), 1.0e-4f, "60 FPS vs 1000 FPS must match within 1e-4");
        assertEquals(fps1000.pos(), fps100.pos(), 1.0e-4f, "100 FPS vs 1000 FPS must match within 1e-4");
        assertEquals(fps1000.vel(), fps20.vel(), 1.0e-3f, "Velocities must remain framerate-invariant");

        // Settle completely to target 1.0f
        for (int i = 0; i < 45; i++) {
            fps60.step(1.0f, 1.0f / 60.0f, omega, zeta, false);
        }
        assertTrue(fps60.isAtRest(1.0f));
        assertEquals(1.0f, fps60.pos(), 1.0e-6f);
        assertEquals(0.0f, fps60.vel(), 1.0e-6f);

        // F6 low-motion mode snaps in 0ms
        NocturnalMotion.Spring1D lowMotionSpring = new NocturnalMotion.Spring1D(0.0f);
        assertEquals(1.0f, lowMotionSpring.step(1.0f, 0.016f, omega, zeta, true), 1.0e-6f);
        assertEquals(0.0f, lowMotionSpring.vel(), 1.0e-6f);
    }

    @Test
    void spring1dMidFlightReversalPreservesContinuousPositionAndMomentum() {
        NocturnalMotion.Spring1D spring = new NocturnalMotion.Spring1D(0.0f);
        for (int i = 0; i < 4; i++) {
            spring.step(1.0f, 0.015f, 24.0f, 0.88f, false);
        }
        float midPos = spring.pos();
        float midVel = spring.vel();
        assertTrue(midPos > 0.25f && midPos < 0.85f, "Expected mid-flight position, got " + midPos);
        assertTrue(midVel > 3.0f, "Expected strong forward velocity mid-flight, got " + midVel);

        // Reverse target back to 0.0f mid-flight: inertia carries position slightly forward before smoothly turning back
        float posAfter1ms = spring.step(0.0f, 0.001f, 24.0f, 0.88f, false);
        assertEquals(midPos, posAfter1ms, 0.02f, "Reversal must not cause a discontinuous position jump");
        assertTrue(spring.vel() > 0.0f && spring.vel() < midVel,
                "Velocity must decelerate continuously from existing momentum without resetting to 0");

        // Eventually converges smoothly back to 0.0f
        for (int i = 0; i < 60; i++) {
            spring.step(0.0f, 0.016f, 24.0f, 0.88f, false);
        }
        assertEquals(0.0f, spring.pos(), 1.0e-4f);
        assertEquals(0.0f, spring.vel(), 1.0e-4f);

        spring.impulse(2.5f);
        assertEquals(2.5f, spring.vel(), 1.0e-6f);
        spring.snap(0.42f);
        assertEquals(0.42f, spring.pos(), 1.0e-6f);
        assertEquals(0.0f, spring.vel(), 1.0e-6f);
    }

    @Test
    void panelTransitionKeyframesMatchMidFadeEntryAndExitSpecsAndDeterministicSeek() {
        NocturnalMotion.PanelTransition pt = new NocturnalMotion.PanelTransition();
        pt.reset(false);
        assertEquals(0.0f, pt.progress(), 1.0e-6f);
        assertEquals(1.0f, pt.scale(), 1.0e-6f, "Modal scale must stay 1.0f to preserve crisp integer-pixel fonts");

        // R01-D2 t=20% entry: shellAlpha in [0.45, 0.55] and shellSlideY in [+7, +8] px
        pt.seekForSelfTest(0.20f, false);
        assertTrue(pt.isFrozenForSelfTest());
        float enter20Alpha = pt.alpha();
        int enter20SlideY = pt.offsetYPx();
        assertTrue(enter20Alpha >= 0.45f && enter20Alpha <= 0.55f,
                "Expected t=20% entry alpha in [0.45, 0.55], got " + enter20Alpha);
        assertTrue(enter20SlideY >= 7 && enter20SlideY <= 8,
                "Expected t=20% entry offsetYPx in [7, 8], got " + enter20SlideY);

        float s0 = pt.stagger(0, 28.0f, 175.0f);
        float s1 = pt.stagger(1, 28.0f, 175.0f);
        float s2 = pt.stagger(2, 28.0f, 175.0f);
        float s4 = pt.stagger(4, 28.0f, 175.0f);
        assertTrue(s0 > s1 && s1 > s2 && s2 > 0.0f, "28ms stagger must produce monotonic card cascade");
        assertEquals(0.0f, s4, 1.0e-6f, "Later cards (#4+) must still be queued at t=20% entry");
        assertEquals(enter20Alpha, pt.update(0.050f, false), 1.0e-6f,
                "Frozen selftest keyframe must not drift across render frames");

        // t=100% steady state: alpha = 1.0f, offsetYPx = 0px
        pt.seekForSelfTest(1.0f, false);
        assertEquals(1.0f, pt.alpha(), 1.0e-6f);
        assertEquals(0, pt.offsetYPx());
        assertEquals(1.0f, pt.stagger(5, 28.0f, 175.0f), 1.0e-6f);

        // R01-D2 t=60% exit: shellAlpha in [0.38, 0.45] and +5px downward exit settle
        pt.seekForSelfTest(0.60f, true);
        assertTrue(pt.isExiting());
        float exit60Alpha = pt.alpha();
        int exit60SlideY = pt.offsetYPx();
        assertTrue(exit60Alpha >= 0.38f && exit60Alpha <= 0.45f,
                "Expected t=60% exit alpha in [0.38, 0.45], got " + exit60Alpha);
        assertEquals(5, exit60SlideY, "Expected +5px downward exit settle at t=60% exit");

        // Live 135ms exit completion
        pt.seekForSelfTest(1.0f, false);
        pt.unfreezeForSelfTest();
        pt.beginExit(false);
        assertTrue(pt.isExiting());
        assertFalse(pt.isExitComplete());
        float halfwayExit = pt.update(0.0675f, false); // t = 50% of 135ms
        assertEquals(1.0f - NocturnalMotion.PanelTransition.exitEaseIn(0.5f), halfwayExit, 1.0e-3f);
        pt.update(0.0675f, false); // t = 100% of 135ms
        assertTrue(pt.isExitComplete());
        assertEquals(0.0f, pt.progress(), 1.0e-4f);
    }

    @Test
    void liftColorHslAndWetInkPreserveCrimsonSaturationInsteadOfWashingToPink() {
        int darkKillerBlood = 0xFF4A080E;
        float[] origHsl = NocturnalMotion.rgbToHsl(darkKillerBlood);
        assertTrue(origHsl[2] < 0.20f, "Input killer blood red starts very dark");
        assertTrue(origHsl[1] > 0.72f, "Input killer blood red has strong crimson saturation");

        int lifted = NocturnalMotion.liftColorHsl(darkKillerBlood, 0.50f, 0.70f, 0.90f);
        assertEquals(0xFF, (lifted >>> 24) & 0xFF);
        int r = (lifted >>> 16) & 0xFF;
        int g = (lifted >>> 8) & 0xFF;
        int b = lifted & 0xFF;
        assertTrue(r >= 190 && r > g * 3 && r > b * 2,
                String.format("Lifted crimson 0x%08X must stay strongly red-dominant, not chalky pink", lifted));

        float[] liftedHsl = NocturnalMotion.rgbToHsl(lifted);
        assertTrue(liftedHsl[2] >= 0.49f, "Lightness must lift to readable floor >= 0.50");
        assertTrue(liftedHsl[1] >= 0.69f, "Chroma saturation must stay >= 0.70 instead of collapsing");

        // StampArt wet-ink shade synthesizer
        StampArt.Ink wetInk = StampArt.wetInkFromColor(0xFF580912);
        float[] topHsl = NocturnalMotion.rgbToHsl(wetInk.top());
        float[] botHsl = NocturnalMotion.rgbToHsl(wetInk.bottom());
        assertTrue(topHsl[2] > botHsl[2] + 0.12f, "Wet ink top sheen must be lighter than pooled bottom ink");
        assertTrue(topHsl[2] <= 0.52f, "Crimson wet ink top must never bleach above L=0.52 into pink");
        assertTrue(topHsl[1] >= 0.68f && botHsl[1] >= 0.70f, "Wet ink stops must stay richly saturated");

        // Achromatic gray lifts lightness without inventing artificial hue
        int liftedGray = NocturnalMotion.liftColorHsl(0x80202020, 0.60f, 0.65f, 0.90f);
        assertEquals(0x80, (liftedGray >>> 24) & 0xFF, "Non-zero incoming alpha must be preserved");
        assertEquals(0.0f, NocturnalMotion.rgbToHsl(liftedGray)[1], 1.0e-4f);
    }

    @Test
    void isSafeTextAlphaStrictlyRejectsAlphaBelowEight() {
        for (int a = 0; a < 8; a++) {
            int argb = (a << 24) | 0x00F4EAD2;
            assertFalse(NocturnalMotion.isSafeTextAlpha(argb), "Alpha " + a + " must be rejected");
            assertFalse(DecoArt.textVisible(argb), "DecoArt.textVisible must reject alpha " + a);
        }
        for (int a : new int[]{8, 9, 64, 128, 255}) {
            int argb = (a << 24) | 0x00F4EAD2;
            assertTrue(NocturnalMotion.isSafeTextAlpha(argb), "Alpha " + a + " must be accepted");
            assertTrue(DecoArt.textVisible(argb), "DecoArt.textVisible must accept alpha " + a);
        }
        assertEquals(42, NocturnalMotion.drawMonospaceDigits(null, null, "12:34", 42, 10, 0x07FFFFFF, false),
                "Sub-8 alpha monospace digits must short-circuit cleanly at x");
    }

    @Test
    void unifiedF6ToggleSynchronizesInventoryAndRoleArchiveAcrossRestart() throws Exception {
        Path prefsFile = tempDir.resolve("habitrain_core-client.json");
        ClientVisualPreferences.resetForTest(prefsFile);

        assertFalse(ClientVisualPreferences.isLowMotionEnabled());
        assertFalse(ClientVisualPreferences.isLightweightInventory());
        assertFalse(ClientVisualPreferences.isLightweightRoleArchive());

        assertTrue(ClientVisualPreferences.toggleLowMotion());
        assertTrue(ClientVisualPreferences.isLowMotionEnabled());
        assertTrue(ClientVisualPreferences.isLightweightInventory(),
                "Unified F6 toggle must synchronize lightweightInventory");
        assertTrue(ClientVisualPreferences.isLightweightRoleArchive(),
                "Unified F6 toggle must synchronize lightweightRoleArchive");

        ClientVisualPreferences.flushAndReloadForTest();
        assertTrue(ClientVisualPreferences.isLowMotionEnabled());
        assertTrue(ClientVisualPreferences.isLightweightInventory());
        assertTrue(ClientVisualPreferences.isLightweightRoleArchive());

        assertFalse(ClientVisualPreferences.toggleLowMotion());
        assertFalse(ClientVisualPreferences.isLowMotionEnabled());
        assertFalse(ClientVisualPreferences.isLightweightInventory());
        assertFalse(ClientVisualPreferences.isLightweightRoleArchive());

        // Legacy split JSON file converges cleanly on unified toggle
        Path legacyFile = tempDir.resolve("legacy-split-client.json");
        Files.writeString(legacyFile, """
                {
                  "lightweightInventory": false,
                  "lightweightRoleArchive": true
                }
                """, StandardCharsets.UTF_8);
        ClientVisualPreferences.resetForTest(legacyFile);
        assertTrue(ClientVisualPreferences.isLowMotionEnabled(),
                "Any enabled legacy F6 flag must surface as unified low-motion enabled");
        assertFalse(ClientVisualPreferences.toggleLowMotion(),
                "Toggling from split true/false state must synchronize both flags off");
        assertFalse(ClientVisualPreferences.isLightweightInventory());
        assertFalse(ClientVisualPreferences.isLightweightRoleArchive());
    }
}
