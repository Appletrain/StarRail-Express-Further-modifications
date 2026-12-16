package com.habitrain.core.client.gui;

import com.habitrain.core.client.SpectatorRoleFactionHud;
import com.habitrain.core.client.drone.DroneFpvHudRenderer;
import com.habitrain.core.client.drone.DroneFpvHudRenderer.AvionicsLayout;
import com.habitrain.core.client.drone.DroneFpvHudRenderer.OnFootDialLayout;
import com.habitrain.core.client.gui.ApplePassengerManifestView.TabIndicatorState;
import com.habitrain.core.client.role.sre.WrathBoilerHudRenderer;
import com.habitrain.core.client.role.sre.WrathBoilerHudRenderer.WrathLayout;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure JUnit 5 verification suite for Round 07 (Module 2):
 * <ul>
 *   <li>{@link ApplePassengerManifestView} {@code Spring1D} sliding {@code FilterTab} indicator (frame-0 snap
 *       preventing {@code (0, 0)} slide-in, smooth sub-stepped glide, {@code F6} instant settle) and {@code 140ms}
 *       {@code +N} overflow popover transition;</li>
 *   <li>{@link WrathBoilerHudRenderer} Dark-Oxblood &amp; Dual Antique-Brass Boiler Gauge layout clearance
 *       at {@code 640x360} and {@code 480x270}, plus {@code F6} static berserk clamping;</li>
 *   <li>{@link DroneFpvHudRenderer} Nocturnal Sleeper Optical Brass &amp; {@code 2700K} Tungsten-Amber Avionics
 *       palette verification (zero legacy Tailwind sci-fi cyan/emerald/slate hex codes), {@code 480x270}
 *       zero-overlap instrument bounds, on-foot pocket-chronometer dial quadcopter-vs-percentage zero-overlap
 *       separation, and {@code F6} photosensitive noise/flash guards;</li>
 *   <li>{@link MapResetProgressHud} {@code F6} instant static alignment &amp; {@link SpectatorRoleFactionHud}
 *       {@code 140ms} target-switch fade-in.</li>
 * </ul>
 */
class Round07HudPolishTest {

    @Test
    void manifestTabIndicatorSnapsOnFirstFrameAndGlidesSmoothlyBetweenTabs() {
        TabIndicatorState indicator = new TabIndicatorState();
        assertFalse(indicator.isInitialized());

        // Frame 0 MUST snap directly to the initial active tab (never sliding in from x=0, w=0)
        indicator.step(92.0f, 54.0f, 0.016f, false);
        assertTrue(indicator.isInitialized());
        assertEquals(92.0f, indicator.x(), 1e-4f);
        assertEquals(54.0f, indicator.width(), 1e-4f);

        // Switching to a wider rightward tab glides smoothly via <= 2ms Spring1D sub-stepping
        indicator.step(168.0f, 72.0f, 0.024f, false);
        assertTrue(indicator.x() > 92.0f && indicator.x() < 168.0f,
                "Expected intermediate spring x during glide, got " + indicator.x());
        assertTrue(indicator.width() > 54.0f && indicator.width() < 72.0f,
                "Expected intermediate spring width during glide, got " + indicator.width());

        for (int i = 0; i < 30; i++) {
            indicator.step(168.0f, 72.0f, 0.016f, false);
        }
        assertEquals(168.0f, indicator.x(), 0.25f);
        assertEquals(72.0f, indicator.width(), 0.25f);

        // F6 low-motion mode settles immediately on a single step
        indicator.step(240.0f, 48.0f, 0.016f, true);
        assertEquals(240.0f, indicator.x(), 1e-4f);
        assertEquals(48.0f, indicator.width(), 1e-4f);
    }

    @Test
    void manifestOverflowPopoverRespects140msScaleAndAlphaAndF6InstantSnap() {
        assertEquals(140L, ApplePassengerManifestView.POPOVER_OPEN_MS);
        assertEquals(100L, ApplePassengerManifestView.POPOVER_CLOSE_MS);
        assertEquals(0.94f, ApplePassengerManifestView.POPOVER_MIN_SCALE, 1e-5f);

        assertEquals(0.0f, ApplePassengerManifestView.evaluatePopoverAlpha(0.0f, false), 1e-5f);
        assertEquals(0.94f, ApplePassengerManifestView.evaluatePopoverScale(0.0f, false), 1e-5f);

        float midAlpha = ApplePassengerManifestView.evaluatePopoverAlpha(0.5f, false);
        float midScale = ApplePassengerManifestView.evaluatePopoverScale(0.5f, false);
        assertTrue(midAlpha > 0.80f && midAlpha < 1.0f);
        assertTrue(midScale > 0.98f && midScale < 1.0f);

        assertEquals(1.0f, ApplePassengerManifestView.evaluatePopoverAlpha(1.0f, false), 1e-5f);
        assertEquals(1.0f, ApplePassengerManifestView.evaluatePopoverScale(1.0f, false), 1e-5f);

        // F6 low-motion mode skips scaling and snaps alpha cleanly
        assertEquals(1.0f, ApplePassengerManifestView.evaluatePopoverScale(0.25f, true), 1e-5f);
        assertEquals(0.0f, ApplePassengerManifestView.evaluatePopoverAlpha(0.25f, true), 1e-5f);
        assertEquals(1.0f, ApplePassengerManifestView.evaluatePopoverAlpha(0.75f, true), 1e-5f);
    }

    @Test
    void wrathBoilerHudMaintainsHotbarAndMarginClearanceAcross640x360And480x270() {
        WrathLayout std = WrathBoilerHudRenderer.solveLayout(640, 360);
        assertFalse(std.compact());
        assertTrue(std.right() <= 640 - 8, "640x360 right margin exceeded: " + std.right());
        assertTrue(std.bottom() <= 360 - 26, "640x360 bottom hotbar clearance violated: " + std.bottom());

        WrathLayout compact = WrathBoilerHudRenderer.solveLayout(480, 270);
        assertTrue(compact.compact());
        assertTrue(compact.right() <= 480 - 8, "480x270 right margin exceeded: " + compact.right());
        assertTrue(compact.bottom() <= 270 - 26, "480x270 bottom hotbar clearance violated: " + compact.bottom());
        // Centered 182px hotbar occupies x = [149..331] on 480x270; Wrath plaque sits strictly to the right of x=331!
        assertTrue(compact.x() >= 480 / 2 + 91 + 8,
                "480x270 Wrath plaque must stay clear of centered 182px hotbar, got x=" + compact.x());

        // F6 clamps berserk ignition pulse to a strictly static 1.0f across timestamps
        assertEquals(0.0f, WrathBoilerHudRenderer.evaluateIgnitionPulse(500L, false, false), 1e-5f);
        assertEquals(1.0f, WrathBoilerHudRenderer.evaluateIgnitionPulse(123L, true, true), 1e-5f);
        assertEquals(1.0f, WrathBoilerHudRenderer.evaluateIgnitionPulse(987L, true, true), 1e-5f);
    }

    @Test
    void droneAvionicsEnforcesZeroInstrumentOverlapAndF6PhotosensitiveSafety() {
        AvionicsLayout std = DroneFpvHudRenderer.solveAvionicsLayout(640, 360);
        assertFalse(std.compact());
        assertTrue(std.hasZeroInstrumentOverlap(), "640x360 FPV avionics instruments must never overlap");

        AvionicsLayout compact = DroneFpvHudRenderer.solveAvionicsLayout(480, 270);
        assertTrue(compact.compact());
        assertTrue(compact.hasZeroInstrumentOverlap(), "480x270 FPV avionics instruments must never overlap");

        // Canonical Nocturnal Optical Brass & 2700K Tungsten-Amber palette tokens
        assertEquals(0xFFF4D894, DroneFpvHudRenderer.BRASS_HI);
        assertEquals(0xFFD0A658, DroneFpvHudRenderer.BRASS_PRIMARY);
        assertEquals(0xFFE6A945, DroneFpvHudRenderer.TUNGSTEN_AMBER);
        assertEquals(0xFF8A6A35, DroneFpvHudRenderer.BRASS_DIM);
        assertEquals(0xFF63C795, DroneFpvHudRenderer.PHOSPHOR_EMERALD);

        // F6 photosensitive guards suppress RF static snow and high-frequency danger strobing
        assertEquals(0.0f, DroneFpvHudRenderer.sanitizeLowMotionSignalNoise(0.85f, true), 1e-5f);
        assertEquals(0.85f, DroneFpvHudRenderer.sanitizeLowMotionSignalNoise(0.85f, false), 1e-5f);
        assertEquals(0.32f, DroneFpvHudRenderer.sanitizeLowMotionDangerPulse(0.95f, true), 1e-5f);
        assertEquals(0.0f, DroneFpvHudRenderer.sanitizeLowMotionDangerPulse(0.0f, true), 1e-5f);
    }

    @Test
    void onFootDroneDialSeparatesQuadcopterIconAndPercentageTextWithZeroOverlap() {
        int[][] viewports = {{640, 360}, {480, 270}};
        for (int[] vp : viewports) {
            int w = vp[0];
            int h = vp[1];
            boolean compact = w <= 500 || h <= 285;
            for (boolean airborne : new boolean[]{true, false}) {
                OnFootDialLayout dial = DroneFpvHudRenderer.solveOnFootDialLayout(w, h / 2, compact, airborne);
                assertTrue(dial.hasZeroInternalOverlap(),
                        "On-foot drone dial internal elements must have zero overlap at " + w + "x" + h
                                + " (airborne=" + airborne + ")");
                assertFalse(dial.droneIntersectsPercentageText(),
                        "Quadcopter silhouette must never intersect percentage readout at " + w + "x" + h);
                assertTrue(dial.pctPlateTop() - dial.droneIconBottom() >= 3,
                        "Expected >= 3px vertical gap between lower rotor arms and percentage micro-plate, got "
                                + (dial.pctPlateTop() - dial.droneIconBottom()));
                assertTrue(dial.pctTextTop() - dial.droneIconBottom() >= 4,
                        "Expected >= 4px vertical gap between lower rotor arms and percentage digits, got "
                                + (dial.pctTextTop() - dial.droneIconBottom()));
                assertTrue(dial.sparePipsTop() - dial.pctPlateBottom() >= 3,
                        "Expected >= 3px vertical gap between percentage micro-plate and spare battery pips, got "
                                + (dial.sparePipsTop() - dial.pctPlateBottom()));
                assertTrue(dial.plateRight() <= w - 4,
                        "On-foot dial backplate must stay inside right viewport margin at " + w + "x" + h);
            }
        }
    }

    @Test
    void droneSourcesContainZeroLegacyTailwindSciFiCyanOrEmeraldHexLiterals() throws Exception {
        Path repoRoot = Path.of("").toAbsolutePath();
        Path[] files = {
                repoRoot.resolve("src/main/java/com/habitrain/core/client/drone/DroneFpvHudRenderer.java"),
                repoRoot.resolve("src/main/java/com/habitrain/core/client/drone/DroneShaders.java"),
                repoRoot.resolve("src/main/resources/assets/habitrain_core/shaders/core/drone_fpv.fsh")
        };
        String[] bannedLegacyTokens = {"38BDF8", "34D399", "64748B", "0EA5E9", "10B981"};
        for (Path file : files) {
            if (!Files.exists(file)) {
                continue;
            }
            String source = Files.readString(file, StandardCharsets.UTF_8).toUpperCase();
            for (String banned : bannedLegacyTokens) {
                assertFalse(source.contains(banned),
                        "Legacy sci-fi Tailwind hex token " + banned + " still present in " + file.getFileName());
            }
        }
    }

    @Test
    void mapResetAndSpectatorFactionHudsRespectF6LowMotionMode() {
        float hiddenTop = -(MapResetProgressHud.PANEL_HEIGHT + 14.0f);
        assertEquals(0.0f, MapResetProgressHud.computePanelTop(true, 50L, 0L, 200L, -1000L, true), 1e-4f);
        assertEquals(hiddenTop, MapResetProgressHud.computePanelTop(false, 50L, 0L, 0L, 20L, true), 1e-4f);

        assertEquals(1.0f, SpectatorRoleFactionHud.evaluateTargetSwitchAlpha(10L, true), 1e-4f);
        float midFade = SpectatorRoleFactionHud.evaluateTargetSwitchAlpha(50L, false);
        assertTrue(midFade > 0.08f && midFade < 1.0f);
        assertEquals(1.0f, SpectatorRoleFactionHud.evaluateTargetSwitchAlpha(140L, false), 1e-4f);
    }
}
