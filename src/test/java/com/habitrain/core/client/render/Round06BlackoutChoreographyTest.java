package com.habitrain.core.client.render;

import com.habitrain.core.client.render.BlackoutChoreographyController.BlackoutAct;
import com.habitrain.core.client.render.BlackoutChoreographyController.FrameOutput;
import com.habitrain.core.client.render.BlackoutChoreographyController.Session;
import com.habitrain.core.client.render.BlackoutChoreographyController.TelegraphMode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class Round06BlackoutChoreographyTest {

    @Test
    void act1VoltageSagIsBoundedToUnitIntervalExhibitsDualDipInNormalModeAndIsStrictlyMonotonicInF6() {
        assertEquals(450L, BlackoutChoreographyController.ACT1_DURATION_MS);

        // Normal mode: strictly bounded [0.0, 1.0], asymmetric dual voltage sag 1.00 -> 0.44 -> 0.66 -> 0.16 -> 0.00
        for (int i = 0; i <= 1000; i++) {
            float u = i / 1000.0f;
            float v = BlackoutChoreographyController.evaluateAct1Voltage(u, false);
            assertTrue(v >= 0.0f && v <= 1.0f,
                    "Act 1 voltage must stay strictly inside [0.0, 1.0] (zero white flash) at u=" + u + ": " + v);
            float amber = BlackoutChoreographyController.evaluateAct1FilamentAmber(u, false);
            assertTrue(amber >= 0.0f && amber <= 1.0f);
        }

        assertEquals(1.00f, BlackoutChoreographyController.evaluateAct1Voltage(0.00f, false), 1.0e-5f);
        assertEquals(0.44f, BlackoutChoreographyController.evaluateAct1Voltage(0.22f, false), 1.0e-4f);
        assertEquals(0.66f, BlackoutChoreographyController.evaluateAct1Voltage(0.42f, false), 1.0e-4f);
        assertEquals(0.16f, BlackoutChoreographyController.evaluateAct1Voltage(0.68f, false), 1.0e-4f);
        assertEquals(0.00f, BlackoutChoreographyController.evaluateAct1Voltage(1.00f, false), 1.0e-5f);

        // Non-monotonic rebound proof between first sag (0.22) and inductive rebound (0.42), including keyframe t=35%
        float dip1 = BlackoutChoreographyController.evaluateAct1Voltage(0.22f, false);
        float atT35 = BlackoutChoreographyController.evaluateAct1Voltage(0.35f, false);
        float rebound = BlackoutChoreographyController.evaluateAct1Voltage(0.42f, false);
        float dip2 = BlackoutChoreographyController.evaluateAct1Voltage(0.68f, false);
        assertTrue(rebound > dip1 + 0.20f && atT35 > dip1 && dip2 < dip1,
                "Normal-mode Act 1 voltage curve must exhibit dual-dip rebound before collapse");
        assertTrue(BlackoutChoreographyController.evaluateAct1FilamentAmber(0.35f, false) > 0.70f,
                "Act 1 2700K tungsten filament collapse glow must be vivid at t=35%");

        // F6 low-motion / photosensitive safe mode: strictly monotonic non-increasing 1.0 -> 0.0 & zero amber pulse
        float prevF6 = 1.0f;
        for (int i = 0; i <= 1000; i++) {
            float u = i / 1000.0f;
            float vF6 = BlackoutChoreographyController.evaluateAct1Voltage(u, true);
            assertTrue(vF6 >= 0.0f && vF6 <= 1.0f);
            assertTrue(vF6 <= prevF6 + 1.0e-6f,
                    "F6 Act 1 voltage must be strictly monotonic non-increasing at u=" + u);
            assertEquals(0.0f, BlackoutChoreographyController.evaluateAct1FilamentAmber(u, true), 1.0e-6f);
            prevF6 = vF6;
        }
        assertEquals(1.0f, BlackoutChoreographyController.evaluateAct1Voltage(0.0f, true), 1.0e-5f);
        assertEquals(0.0f, BlackoutChoreographyController.evaluateAct1Voltage(1.0f, true), 1.0e-5f);
    }

    @Test
    void act2PassengerTelegraphCopyAndControllerSourceNeverLeakRemainingCountdownDigits() throws Exception {
        String sanitized = BlackoutChoreographyController.sanitizePassengerTelegraphCopy(
                "⚡ 车厢配电中断 · 应急照明运行中 18");
        assertFalse(BlackoutChoreographyController.containsAnyAsciiDigit(sanitized),
                "Sanitized passenger telegraph text must never contain countdown digits: " + sanitized);
        assertTrue(sanitized.contains("车厢配电中断"));

        for (String langFile : new String[]{
                "src/main/resources/assets/habitrain_core/lang/zh_cn.json",
                "src/main/resources/assets/habitrain_core/lang/en_us.json"
        }) {
            Path p = Path.of(langFile);
            if (Files.isRegularFile(p)) {
                String json = Files.readString(p, StandardCharsets.UTF_8);
                assertTrue(json.contains(BlackoutChoreographyController.KEY_TELEGRAPH_OUTAGE));
                assertTrue(json.contains(BlackoutChoreographyController.KEY_TELEGRAPH_RESTORED));
                assertTrue(json.contains(BlackoutChoreographyController.KEY_TELEGRAPH_HUNTER));
                for (String line : json.split("\n")) {
                    if (line.contains(BlackoutChoreographyController.KEY_TELEGRAPH_OUTAGE)) {
                        int colon = line.indexOf(':');
                        String valuePart = colon >= 0 ? line.substring(colon + 1) : line;
                        assertFalse(BlackoutChoreographyController.containsAnyAsciiDigit(valuePart),
                                "Localized outage telegraph copy in " + langFile + " must contain ZERO digits: " + valuePart);
                    }
                }
            }
        }

        Path controllerSrcPath = Path.of(
                "src/main/java/com/habitrain/core/client/render/BlackoutChoreographyController.java");
        if (Files.isRegularFile(controllerSrcPath)) {
            String src = Files.readString(controllerSrcPath, StandardCharsets.UTF_8);
            assertFalse(src.contains(".blackOutRemainingTicks"),
                    "BlackoutChoreographyController must never read blackOutRemainingTicks (competitive fairness red line)");
            assertTrue(src.contains("comp.isBlackoutActive()"),
                    "BlackoutChoreographyController must observe boolean isBlackoutActive() edge transitions only");
        }
    }

    @Test
    void act3BallastReignitionExhibitsWarmMicroSurgeAndFullSheenSweepAndZeroOvershootUnderF6() {
        assertEquals(400L, BlackoutChoreographyController.ACT3_DURATION_MS);

        assertEquals(0.00f, BlackoutChoreographyController.evaluateAct3IgnitionBrightness(0.00f, false), 1.0e-5f);
        assertEquals(1.06f, BlackoutChoreographyController.evaluateAct3IgnitionBrightness(0.45f, false), 1.0e-4f);
        assertEquals(1.00f, BlackoutChoreographyController.evaluateAct3IgnitionBrightness(1.00f, false), 1.0e-5f);
        assertEquals(1.00f, BlackoutChoreographyController.evaluateAct3BallastSurge(0.45f, false), 1.0e-4f);
        assertEquals(0.00f, BlackoutChoreographyController.evaluateAct3BallastSurge(1.00f, false), 1.0e-5f);

        // F6 low-motion: strictly monotonic [0.0, 1.0] with zero > 1.0 overshoot and zero ballast surge
        float prev = 0.0f;
        for (int i = 0; i <= 400; i++) {
            float u = i / 400.0f;
            float bF6 = BlackoutChoreographyController.evaluateAct3IgnitionBrightness(u, true);
            assertTrue(bF6 >= 0.0f && bF6 <= 1.0f, "F6 Act 3 brightness must never overshoot 1.0 at u=" + u);
            assertTrue(bF6 >= prev - 1.0e-6f);
            assertEquals(0.0f, BlackoutChoreographyController.evaluateAct3BallastSurge(u, true), 1.0e-6f);
            prev = bF6;
        }
    }

    @Test
    void threeActSessionPropagatesHunterNightVisionTransitionsCleanlyAndResetsOnWorldChangeOrDisconnect() {
        Session session = new Session();

        // Initial idle state
        FrameOutput idle = session.evaluate(1, false, false, 1000L, false);
        assertEquals(BlackoutAct.IDLE, idle.act());
        assertEquals(TelegraphMode.HIDDEN, idle.telegraphMode());
        assertEquals(0.0f, idle.blackoutBlend(), 1.0e-6f);

        // Blackout rising edge (false -> true) at 2000ms -> Act 1 Breaker Trip
        FrameOutput act1Start = session.evaluate(1, true, false, 2000L, false);
        assertEquals(BlackoutAct.ACT1_BREAKER_TRIP, act1Start.act());
        assertEquals(TelegraphMode.EMERGENCY_OUTAGE, act1Start.telegraphMode());

        FrameOutput act1Mid = session.evaluate(1, true, false, 2158L, false); // ~35% of 450ms
        assertEquals(BlackoutAct.ACT1_BREAKER_TRIP, act1Mid.act());
        assertTrue(act1Mid.blackoutBlend() > 0.30f && act1Mid.blackoutBlend() < 0.70f);
        assertTrue(act1Mid.act1FilamentAmberPulse() > 0.65f);

        // Settles into Act 2 Sustained Outage at >= +450ms (2460ms)
        FrameOutput act2Passenger = session.evaluate(1, true, false, 2460L, false);
        assertEquals(BlackoutAct.ACT2_SUSTAINED_OUTAGE, act2Passenger.act());
        assertEquals(1.0f, act2Passenger.blackoutBlend(), 1.0e-5f);
        assertFalse(act2Passenger.hunterNightVision());

        // Hunter night-vision propagation during Act 2
        FrameOutput act2Hunter = session.evaluate(1, true, true, 2600L, false);
        assertEquals(BlackoutAct.ACT2_SUSTAINED_OUTAGE, act2Hunter.act());
        assertTrue(act2Hunter.hunterNightVision());

        // Power restored falling edge (true -> false) at 3000ms -> Act 3 Ballast Re-Ignition
        FrameOutput act3Start = session.evaluate(1, false, false, 3000L, false);
        assertEquals(BlackoutAct.ACT3_BALLAST_REIGNITION, act3Start.act());
        FrameOutput act3Mid = session.evaluate(1, false, false, 3180L, false); // t = 45% of 400ms
        assertEquals(BlackoutAct.ACT3_BALLAST_REIGNITION, act3Mid.act());
        assertEquals(TelegraphMode.POWER_RESTORED, act3Mid.telegraphMode());
        assertEquals(0.45f, act3Mid.reignitionSheenProgress(), 1.0e-4f);
        assertTrue(act3Mid.act3IgnitionBrightness() > 1.04f);
        assertTrue(act3Mid.act3BallastSurge() > 0.95f);

        // Completes Act 3 -> IDLE at >= +400ms (3410ms)
        FrameOutput recovered = session.evaluate(1, false, false, 3410L, false);
        assertEquals(BlackoutAct.IDLE, recovered.act());
        assertEquals(0.0f, recovered.blackoutBlend(), 1.0e-6f);
        assertEquals(0.0f, recovered.reignitionSheenProgress(), 1.0e-6f);

        // F6 low-motion skips Act 1 flicker directly to static Act 2, and skips Act 3 overshoot directly to IDLE
        FrameOutput f6On = session.evaluate(1, true, false, 4000L, true);
        assertEquals(BlackoutAct.ACT2_SUSTAINED_OUTAGE, f6On.act());
        assertEquals(1.0f, f6On.blackoutBlend(), 1.0e-6f);
        assertEquals(1.0f, f6On.telegraphVisibility(), 1.0e-6f);
        assertEquals(1.0f, f6On.lampPulse(), 1.0e-6f);

        FrameOutput f6Off = session.evaluate(1, false, false, 4100L, true);
        assertEquals(BlackoutAct.IDLE, f6Off.act());
        assertEquals(0.0f, f6Off.blackoutBlend(), 1.0e-6f);
        assertEquals(0.0f, f6Off.reignitionSheenProgress(), 1.0e-6f);

        // World change & explicit disconnect reset clear active blackout state immediately
        session.evaluate(1, true, true, 5000L, false);
        FrameOutput newWorld = session.evaluate(2, false, false, 5050L, false);
        assertEquals(BlackoutAct.IDLE, newWorld.act());
        assertEquals(0.0f, newWorld.blackoutBlend(), 1.0e-6f);

        session.evaluate(2, true, false, 6000L, false);
        session.reset();
        assertEquals(BlackoutAct.IDLE, session.currentAct());
    }

    @Test
    void telegraphAnchorAlwaysClearsTopClockAndVignetteMaskPreservesHudCornerReadability() {
        // [R06-D1] Telegraph plaque Y must ALWAYS reserve top-clock clearance (y >= 26) even on tick 0 / mid-slide
        for (int startY : new int[]{8, 12, 24}) {
            for (int i = 0; i <= 100; i++) {
                float vis = i / 100.0f;
                int yNormal = BlackoutChoreographyController.computeTelegraphPlaqueY(startY, 0, vis, false);
                int yLowMotion = BlackoutChoreographyController.computeTelegraphPlaqueY(startY, 0, vis, true);
                assertTrue(yNormal >= BlackoutChoreographyController.MIN_TELEGRAPH_CLOCK_CLEARANCE_Y,
                        "Normal-mode telegraph plaque Y must stay >= 26 at vis=" + vis + ", got " + yNormal);
                assertTrue(yLowMotion >= BlackoutChoreographyController.DEFAULT_TELEGRAPH_TARGET_Y,
                        "F6 telegraph plaque Y must stay >= 28 at vis=" + vis + ", got " + yLowMotion);
            }
        }
        // Stacks cleanly below active event status bars (e.g. 24 + 17 = 41)
        assertEquals(41, BlackoutChoreographyController.computeTelegraphPlaqueY(24, 17, 1.0f, false));

        // [R06-D3a] Peripheral vignette preserves 0% center crosshair, crisp top-left/top-right/top-center HUD zones,
        // and rich peripheral framing along 3D carriage side walls and lower corners across 640x360 & 480x270
        for (int[] res : new int[][]{{640, 360}, {480, 270}}) {
            int w = res[0];
            int h = res[1];
            assertEquals(0.0f, BlackoutChoreographyController.evaluateVignetteEdgeMask(w * 0.5f, h * 0.5f, w, h), 1.0e-5f,
                    "Center crosshair must remain 100% clear at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(42.0f, 18.0f, w, h) <= 0.05f,
                    "Top-left survival prompt zone must not be muddied by vignette at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(w - 36.0f, 16.0f, w, h) <= 0.05f,
                    "Top-right coin balance zone must not be muddied by vignette at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(w * 0.5f, 12.0f, w, h) <= 0.04f,
                    "Top-center match clock must not be muddied by vignette at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(4.0f, h * 0.56f, w, h) >= 0.55f,
                    "Left carriage wall must retain rich peripheral nocturnal framing at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(w - 4.0f, h * 0.56f, w, h) >= 0.55f,
                    "Right carriage wall must retain rich peripheral nocturnal framing at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(4.0f, h - 6.0f, w, h) >= 0.85f,
                    "Bottom-left carriage corner must retain full nocturnal vignette depth at " + w + "x" + h);
            assertTrue(BlackoutChoreographyController.evaluateVignetteEdgeMask(w - 4.0f, h - 6.0f, w, h) >= 0.85f,
                    "Bottom-right carriage corner must retain full nocturnal vignette depth at " + w + "x" + h);
        }
    }
}
