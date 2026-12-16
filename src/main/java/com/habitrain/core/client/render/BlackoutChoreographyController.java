package com.habitrain.core.client.render;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.NocturnalMotion.Spring1D;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREWorldBlackoutComponent;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.StatusBarHUD;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
import io.wifi.starrailexpress.content.block.SecurityMonitorBlock;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.Map;

/**
 * Round 06 client-side 3-Act physical electrical blackout choreography controller, IGN/Bayer
 * anti-banding dithered nocturnal carriage vignette, top-center chamfered Emergency Fault Telegraph
 * Strip, and L1 {@link TrainHudChrome} / {@code NocturnalBlackoutLighting} bridge.
 *
 * <p>Architectural &amp; Competitive Fairness Guarantees:
 * <ul>
 *   <li>Pure non-Mixin controller: zero server-side tampering, zero extra {@code TextureTarget}/FBO
 *       allocations, zero {@code blocks.png-atlas} growth, 100% compatible with Sodium, Iris, and
 *       {@code ReplayBlackoutLightmapMixin}.</li>
 *   <li>Strictly observes boolean blackout edge transitions ({@code isBlackoutActive()}) without
 *       ever reading, formatting, or leaking remaining blackout ticks ({@code bt}) to passengers.</li>
 *   <li>Under {@code F6} low-motion / photosensitive safe mode, eliminates all double-dip voltage
 *       flicker, ballast overshoot, sheen sweeps, and LED pulses in favor of calm monotonic/static states.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class BlackoutChoreographyController {

    /** Act 1 breaker trip & 2700K tungsten filament collapse duration. */
    public static final long ACT1_DURATION_MS = 450L;
    /** Act 3 railway ballast re-ignition & 2700K brass sheen sweep duration. */
    public static final long ACT3_DURATION_MS = 400L;

    // Palette tokens
    public static final int TUNGSTEN_COLLAPSE_GLOW_ARGB = 0x38E8A948;
    public static final int VIGNETTE_EDGE_DARK_RGB = 0x050811;
    public static final int VIGNETTE_FRINGE_DARK_RGB = 0x080E1C;
    public static final int OXIDIZED_BRONZE_HI = 0xFF826A40;
    public static final int OXIDIZED_BRONZE_MID = 0xFF5C4928;
    public static final int OXIDIZED_BRONZE_LO = 0xFF3A2D18;
    public static final int OXBLOOD_LEATHER_TOP = 0xF0120D16;
    public static final int OXBLOOD_LEATHER_BOT = 0xF6090810;
    public static final int EMERGENCY_CRIMSON = 0xFFB83A38;
    public static final int HUNTER_CYAN_SILVER = 0xFF8EB8C8;
    public static final int RECOVERY_EMERALD = 0xFF63C795;
    public static final int CANONICAL_BRASS_HI = 0xFFF4D894;
    public static final int CANONICAL_BRASS_MID = 0xFFD0A658;
    public static final int CANONICAL_BRASS_LO = 0xFF8A6A35;

    public static final String KEY_TELEGRAPH_OUTAGE = "habitrain_core.hud.blackout.telegraph.outage";
    public static final String KEY_TELEGRAPH_RESTORED = "habitrain_core.hud.blackout.telegraph.restored";
    public static final String KEY_TELEGRAPH_HUNTER = "habitrain_core.hud.blackout.telegraph.hunter_optics";

    /** Minimum top-center Y coordinate so the telegraph plaque always reserves TimeRenderer (y = 6..18) clearance. */
    public static final int MIN_TELEGRAPH_CLOCK_CLEARANCE_Y = 26;
    /** Default steady-state top-center Y anchor beneath TimeRenderer. */
    public static final int DEFAULT_TELEGRAPH_TARGET_Y = 28;
    private static final float VIGNETTE_BACKGROUND_Z = -90.0f;
    private static final float TELEGRAPH_SPRING_OMEGA = 26.0f;
    private static final float TELEGRAPH_SPRING_ZETA = 0.86f;

    private static final int[][] BAYER_4X4 = {
            {0, 8, 2, 10},
            {12, 4, 14, 6},
            {3, 11, 1, 9},
            {15, 7, 13, 5}
    };

    /** Shared live runtime session driven by {@code ClientLifecycleHandler} and {@code HudRegistrar}. */
    public static final Session RUNTIME = new Session();

    @Nullable
    private static Field statusBarMapField;
    private static boolean statusBarFieldProbed;

    private BlackoutChoreographyController() {
    }

    public enum BlackoutAct {
        IDLE,
        ACT1_BREAKER_TRIP,
        ACT2_SUSTAINED_OUTAGE,
        ACT3_BALLAST_REIGNITION
    }

    public enum TelegraphMode {
        HIDDEN,
        EMERGENCY_OUTAGE,
        POWER_RESTORED
    }

    public record AuditSimulation(
            BlackoutAct act,
            float normalizedProgress,
            boolean hunterNightVision,
            long fixedClockMs
    ) {
    }

    public record FrameOutput(
            BlackoutAct act,
            TelegraphMode telegraphMode,
            float blackoutBlend,
            float voltageLevel,
            float act1FilamentAmberPulse,
            float act3BallastSurge,
            float act3IgnitionBrightness,
            float reignitionSheenProgress,
            float telegraphVisibility,
            float lampPulse,
            boolean hunterNightVision
    ) {
        public static final FrameOutput IDLE = new FrameOutput(
                BlackoutAct.IDLE, TelegraphMode.HIDDEN,
                0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, false);
    }

    // ==================== 1. Pure-Java 3-Act Physical Electrical Curves ====================

    public static float smoothstep(float edge0, float edge1, float x) {
        if (Math.abs(edge1 - edge0) <= 1.0e-6f) {
            return x >= edge1 ? 1.0f : 0.0f;
        }
        float t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    public static float easeOutCubic(float t) {
        float u = Math.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - u;
        return 1.0f - inv * inv * inv;
    }

    /**
     * Act 1 ({@code 0..450ms}) line voltage curve:
     * <ul>
     *   <li>Normal mode: photosensitive-safe asymmetric dual sag {@code 1.00 -> 0.44 -> 0.66 -> 0.16 -> 0.00},
     *       strictly bounded inside {@code [0.0f, 1.0f]} with zero white flash.</li>
     *   <li>{@code F6} low-motion mode: strictly monotonic non-increasing smooth settle {@code 1.00 -> 0.00}.</li>
     * </ul>
     */
    public static float evaluateAct1Voltage(float normalizedProgress, boolean lowMotion) {
        float u = Math.clamp(normalizedProgress, 0.0f, 1.0f);
        if (lowMotion) {
            return Math.clamp(1.0f - smoothstep(0.0f, 1.0f, u), 0.0f, 1.0f);
        }
        float v;
        if (u <= 0.22f) {
            v = lerp(1.00f, 0.44f, smoothstep(0.00f, 0.22f, u));
        } else if (u <= 0.42f) {
            v = lerp(0.44f, 0.66f, smoothstep(0.22f, 0.42f, u));
        } else if (u <= 0.68f) {
            v = lerp(0.66f, 0.16f, smoothstep(0.42f, 0.68f, u));
        } else {
            v = lerp(0.16f, 0.00f, smoothstep(0.68f, 1.00f, u));
        }
        return Math.clamp(v, 0.0f, 1.0f);
    }

    /**
     * Act 1 {@code 2700K} warm tungsten ceiling-filament collapse amber pulse ({@code 0.0} under {@code F6}).
     */
    public static float evaluateAct1FilamentAmber(float normalizedProgress, boolean lowMotion) {
        if (lowMotion) {
            return 0.0f;
        }
        float u = Math.clamp(normalizedProgress, 0.0f, 1.0f);
        float env = (float) Math.sin(Math.PI * u);
        float cooling = 0.68f + 0.32f * (1.0f - u);
        return Math.clamp(env * cooling, 0.0f, 1.0f);
    }

    /**
     * Act 3 ({@code 0..400ms}) railway ballast re-ignition brightness envelope:
     * {@code 0.00 -> 1.06 -> 1.00} warm-gold micro-surge in normal mode; strictly monotonic {@code 0.00 -> 1.00}
     * with zero overshoot under {@code F6} low-motion.
     */
    public static float evaluateAct3IgnitionBrightness(float normalizedProgress, boolean lowMotion) {
        float u = Math.clamp(normalizedProgress, 0.0f, 1.0f);
        if (lowMotion) {
            return smoothstep(0.0f, 1.0f, u);
        }
        if (u <= 0.45f) {
            return lerp(0.00f, 1.06f, smoothstep(0.00f, 0.45f, u));
        }
        return lerp(1.06f, 1.00f, smoothstep(0.45f, 1.00f, u));
    }

    /**
     * Act 3 ballast warm-gold surge intensity {@code [0, 1]} passed to {@code NocturnalBlackoutLighting}.
     */
    public static float evaluateAct3BallastSurge(float normalizedProgress, boolean lowMotion) {
        if (lowMotion) {
            return 0.0f;
        }
        float u = Math.clamp(normalizedProgress, 0.0f, 1.0f);
        if (u <= 0.45f) {
            return smoothstep(0.0f, 0.45f, u);
        }
        return 1.0f - smoothstep(0.45f, 1.00f, u);
    }

    /**
     * Gentle {@code 0.85 Hz} emergency crimson lamp breathing in {@code [0.64, 1.00]} (strictly static {@code 1.00} under {@code F6}).
     */
    public static float evaluateEmergencyLampPulse(long clockMs, boolean lowMotion) {
        if (lowMotion) {
            return 1.0f;
        }
        double rad = 2.0 * Math.PI * 0.85 * (clockMs / 1000.0);
        float s = 0.5f + 0.5f * (float) Math.sin(rad);
        return 0.64f + 0.36f * s;
    }

    /**
     * Computes the top-center Y anchor for the Emergency Fault Telegraph Strip, always reserving
     * top-clock clearance ({@code y >= 26}) even on the very first tick so the strip never jumps
     * into {@code TimeRenderer}'s {@code MM:SS} clock slot ({@code y = 6..18}).
     */
    public static int computeTelegraphPlaqueY(
            int resolvedStatusBarStartY, int statusBarsOffsetPx, float visibility, boolean lowMotion) {
        int baseTargetY = Math.max(
                DEFAULT_TELEGRAPH_TARGET_Y,
                Math.max(0, resolvedStatusBarStartY) + Math.max(0, statusBarsOffsetPx));
        if (lowMotion) {
            return baseTargetY;
        }
        float vis = Math.clamp(visibility, 0.0f, 1.0f);
        int slideStartY = Math.max(MIN_TELEGRAPH_CLOCK_CLEARANCE_Y, baseTargetY - 2);
        return Math.max(MIN_TELEGRAPH_CLOCK_CLEARANCE_Y, Math.round(lerp(slideStartY, baseTargetY, vis)));
    }

    /**
     * Evaluates the normalized peripheral nocturnal vignette mask in {@code [0, 1]} at GUI coordinate
     * {@code (px, py)}, leaving the center crosshair 100% clear and carving smooth HUD-instrument
     * readability falloffs over the top-left ({@code 180x44}) survival prompts, top-center match clock,
     * top-right ({@code 140x52}) coin readout, and bottom-center hotbar / stamina corridor.
     */
    private static int lerpRgb(int c0, int c1, float t) {
        float k = Math.clamp(t, 0.0f, 1.0f);
        int r0 = (c0 >>> 16) & 0xFF, g0 = (c0 >>> 8) & 0xFF, b0 = c0 & 0xFF;
        int r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int r = Math.round(r0 + (r1 - r0) * k);
        int g = Math.round(g0 + (g1 - g0) * k);
        int b = Math.round(b0 + (b1 - b0) * k);
        return (r << 16) | (g << 8) | b;
    }

    public static float evaluateVignetteEdgeMask(float px, float py, int w, int h) {
        if (w <= 0 || h <= 0) {
            return 0.0f;
        }
        float nx = (px / (float) w) * 2.0f - 1.0f;
        float ny = (py / (float) h) * 2.0f - 1.0f;

        // Elliptical peripheral distance leaving center crosshair (|nx| < 0.38, |ny| < 0.36) completely clear
        float radial = (float) Math.sqrt(nx * nx * 0.78f + ny * ny * 0.86f);
        float edgeMask = smoothstep(0.42f, 1.18f, radial);
        if (edgeMask <= 0.001f) {
            return 0.0f;
        }

        float hudScaleX = Math.clamp(w / 560.0f, 0.82f, 1.0f);

        // 1. Top-Left survival prompts & mood gauge readability falloff (180x44 core -> 226x74 feather)
        float tlX = smoothstep(180.0f * hudScaleX, 226.0f * hudScaleX, px);
        float tlY = smoothstep(44.0f, 74.0f, py);
        float tlClear = 1.0f - (1.0f - tlX) * (1.0f - tlY);
        edgeMask *= (0.04f + 0.96f * tlClear);

        // 2. Top-Right coin readout & status strip readability falloff (140x52 core -> 186x80 feather)
        float distRight = w - px;
        float trX = smoothstep(140.0f * hudScaleX, 186.0f * hudScaleX, distRight);
        float trY = smoothstep(52.0f, 80.0f, py);
        float trClear = 1.0f - (1.0f - trX) * (1.0f - trY);
        edgeMask *= (0.04f + 0.96f * trClear);

        // 3. Top-Center match clock & emergency fault telegraph corridor
        float absCenterDx = Math.abs(px - w * 0.5f);
        float tcX = smoothstep(76.0f * hudScaleX, 120.0f * hudScaleX, absCenterDx);
        float tcY = smoothstep(28.0f, 54.0f, py);
        float tcClear = 1.0f - (1.0f - tcX) * (1.0f - tcY);
        edgeMask *= (0.03f + 0.97f * tcClear);

        // 4. Bottom-Center hotbar & brass stamina gauge corridor (y >= h - 48)
        if (py >= h - 54.0f) {
            float bcX = smoothstep(90.0f * hudScaleX, 134.0f * hudScaleX, absCenterDx);
            float bcY = 1.0f - smoothstep(h - 54.0f, h - 26.0f, py);
            float bcClear = 1.0f - (1.0f - bcX) * (1.0f - bcY);
            edgeMask *= (0.08f + 0.92f * bcClear);
        }

        return Math.clamp(edgeMask, 0.0f, 1.0f);
    }

    /**
     * Competitive fairness guard: strips any accidental numeric countdown digits / seconds suffixes from
     * passenger blackout telegraph copy so remaining blackout duration ({@code bt}) can never leak.
     */
    public static String sanitizePassengerTelegraphCopy(String rawCopy) {
        if (rawCopy == null || rawCopy.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(rawCopy.length());
        for (int i = 0; i < rawCopy.length(); i++) {
            char ch = rawCopy.charAt(i);
            if (ch >= '0' && ch <= '9') {
                continue;
            }
            sb.append(ch);
        }
        return sb.toString().trim();
    }

    public static boolean containsAnyAsciiDigit(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '0' && ch <= '9') {
                return true;
            }
        }
        return false;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * Math.clamp(t, 0.0f, 1.0f);
    }

    // ==================== 2. Stateful Headless Session Engine ====================

    public static final class Session {
        private BlackoutAct act = BlackoutAct.IDLE;
        private long actStartMs = -1L;
        private boolean lastObservedActive;
        private boolean initializedObservation;
        private int lastWorldIdentity;
        private final Spring1D telegraphSlideSpring = new Spring1D(0.0f);
        private long lastSpringStepMs = -1L;

        @Nullable
        private AuditSimulation auditSimulation;

        public synchronized void reset() {
            act = BlackoutAct.IDLE;
            actStartMs = -1L;
            lastObservedActive = false;
            initializedObservation = false;
            lastWorldIdentity = 0;
            telegraphSlideSpring.snap(0.0f);
            lastSpringStepMs = -1L;
            auditSimulation = null;
        }

        public synchronized void setAuditSimulation(@Nullable AuditSimulation simulation) {
            this.auditSimulation = simulation;
            if (simulation != null) {
                float targetVis = switch (simulation.act()) {
                    case IDLE -> 0.0f;
                    case ACT1_BREAKER_TRIP -> Math.clamp(simulation.normalizedProgress() * 1.45f, 0.0f, 1.0f);
                    case ACT2_SUSTAINED_OUTAGE -> 1.0f;
                    case ACT3_BALLAST_REIGNITION -> 1.0f - smoothstep(0.32f, 0.96f, simulation.normalizedProgress());
                };
                this.telegraphSlideSpring.snap(targetVis);
            }
        }

        public synchronized void clearAuditSimulation() {
            this.auditSimulation = null;
        }

        public synchronized boolean hasAuditSimulation() {
            return auditSimulation != null;
        }

        /**
         * Advances the 3-Act electrical state machine from boolean blackout active edge transitions.
         */
        public synchronized FrameOutput evaluate(
                int worldIdentity,
                boolean blackoutActive,
                boolean hunterNightVision,
                long nowMs,
                boolean lowMotion) {
            if (auditSimulation != null) {
                return evaluateFromAudit(auditSimulation, lowMotion);
            }

            if (lastWorldIdentity != 0 && lastWorldIdentity != worldIdentity) {
                act = BlackoutAct.IDLE;
                actStartMs = -1L;
                initializedObservation = false;
                telegraphSlideSpring.snap(0.0f);
                lastSpringStepMs = -1L;
            }
            lastWorldIdentity = worldIdentity;

            if (!initializedObservation) {
                initializedObservation = true;
                lastObservedActive = blackoutActive;
                if (blackoutActive) {
                    act = lowMotion ? BlackoutAct.ACT2_SUSTAINED_OUTAGE : BlackoutAct.ACT1_BREAKER_TRIP;
                    actStartMs = nowMs;
                    if (lowMotion) {
                        telegraphSlideSpring.snap(1.0f);
                    }
                } else {
                    act = BlackoutAct.IDLE;
                    telegraphSlideSpring.snap(0.0f);
                }
            } else if (blackoutActive != lastObservedActive) {
                lastObservedActive = blackoutActive;
                if (blackoutActive) {
                    act = lowMotion ? BlackoutAct.ACT2_SUSTAINED_OUTAGE : BlackoutAct.ACT1_BREAKER_TRIP;
                    actStartMs = nowMs;
                    if (lowMotion) {
                        telegraphSlideSpring.snap(1.0f);
                    }
                } else {
                    if (lowMotion) {
                        act = BlackoutAct.IDLE;
                        actStartMs = -1L;
                        telegraphSlideSpring.snap(0.0f);
                    } else {
                        act = BlackoutAct.ACT3_BALLAST_REIGNITION;
                        actStartMs = nowMs;
                    }
                }
            }

            if (act == BlackoutAct.ACT1_BREAKER_TRIP) {
                if (lowMotion || (nowMs - actStartMs) >= ACT1_DURATION_MS) {
                    act = BlackoutAct.ACT2_SUSTAINED_OUTAGE;
                }
            } else if (act == BlackoutAct.ACT3_BALLAST_REIGNITION) {
                if (lowMotion || (nowMs - actStartMs) >= ACT3_DURATION_MS) {
                    act = BlackoutAct.IDLE;
                    actStartMs = -1L;
                }
            }

            float dtSec = lastSpringStepMs < 0L
                    ? 0.016f
                    : Math.clamp((nowMs - lastSpringStepMs) / 1000.0f, 0.0f, Spring1D.MAX_FRAME_DT_SEC);
            lastSpringStepMs = nowMs;

            float springTarget = (act == BlackoutAct.ACT1_BREAKER_TRIP || act == BlackoutAct.ACT2_SUSTAINED_OUTAGE)
                    ? 1.0f
                    : (act == BlackoutAct.ACT3_BALLAST_REIGNITION
                            ? ((nowMs - actStartMs) < 150L ? 1.0f : 0.0f)
                            : 0.0f);
            float telegraphVis = Math.clamp(
                    telegraphSlideSpring.step(springTarget, dtSec, TELEGRAPH_SPRING_OMEGA, TELEGRAPH_SPRING_ZETA, lowMotion),
                    0.0f, 1.0f);

            return buildOutputForAct(act, actStartMs, nowMs, telegraphVis, hunterNightVision, lowMotion);
        }

        private FrameOutput evaluateFromAudit(AuditSimulation sim, boolean lowMotion) {
            BlackoutAct simAct = sim.act();
            float p = Math.clamp(sim.normalizedProgress(), 0.0f, 1.0f);
            long clockMs = sim.fixedClockMs();
            if (lowMotion && simAct == BlackoutAct.ACT1_BREAKER_TRIP) {
                simAct = BlackoutAct.ACT2_SUSTAINED_OUTAGE;
                p = 1.0f;
            } else if (lowMotion && simAct == BlackoutAct.ACT3_BALLAST_REIGNITION) {
                simAct = BlackoutAct.IDLE;
                p = 1.0f;
            }

            long syntheticStartMs = switch (simAct) {
                case ACT1_BREAKER_TRIP -> clockMs - Math.round(p * ACT1_DURATION_MS);
                case ACT3_BALLAST_REIGNITION -> clockMs - Math.round(p * ACT3_DURATION_MS);
                default -> clockMs;
            };
            float telegraphVis = switch (simAct) {
                case IDLE -> 0.0f;
                case ACT1_BREAKER_TRIP -> lowMotion ? 1.0f : smoothstep(0.0f, 0.72f, p);
                case ACT2_SUSTAINED_OUTAGE -> 1.0f;
                case ACT3_BALLAST_REIGNITION -> lowMotion ? 0.0f : (1.0f - smoothstep(0.30f, 0.96f, p));
            };
            this.telegraphSlideSpring.snap(telegraphVis);
            return buildOutputForAct(simAct, syntheticStartMs, clockMs, telegraphVis, sim.hunterNightVision(), lowMotion);
        }

        private static FrameOutput buildOutputForAct(
                BlackoutAct currentAct,
                long startMs,
                long nowMs,
                float telegraphVis,
                boolean hunterNightVision,
                boolean lowMotion) {
            return switch (currentAct) {
                case IDLE -> FrameOutput.IDLE;
                case ACT1_BREAKER_TRIP -> {
                    float u = startMs < 0L ? 1.0f : Math.clamp((nowMs - startMs) / (float) ACT1_DURATION_MS, 0.0f, 1.0f);
                    float voltage = evaluateAct1Voltage(u, lowMotion);
                    float blend = 1.0f - voltage;
                    float amber = evaluateAct1FilamentAmber(u, lowMotion);
                    float lamp = evaluateEmergencyLampPulse(nowMs, lowMotion);
                    yield new FrameOutput(
                            BlackoutAct.ACT1_BREAKER_TRIP,
                            TelegraphMode.EMERGENCY_OUTAGE,
                            blend,
                            voltage,
                            amber,
                            0.0f,
                            voltage,
                            0.0f,
                            telegraphVis,
                            lamp,
                            hunterNightVision);
                }
                case ACT2_SUSTAINED_OUTAGE -> new FrameOutput(
                        BlackoutAct.ACT2_SUSTAINED_OUTAGE,
                        TelegraphMode.EMERGENCY_OUTAGE,
                        1.0f,
                        0.0f,
                        0.0f,
                        0.0f,
                        0.0f,
                        0.0f,
                        Math.max(telegraphVis, lowMotion ? 1.0f : telegraphVis),
                        evaluateEmergencyLampPulse(nowMs, lowMotion),
                        hunterNightVision);
                case ACT3_BALLAST_REIGNITION -> {
                    float u = startMs < 0L ? 1.0f : Math.clamp((nowMs - startMs) / (float) ACT3_DURATION_MS, 0.0f, 1.0f);
                    float ignition = evaluateAct3IgnitionBrightness(u, lowMotion);
                    float blend = Math.clamp(1.0f - easeOutCubic(u), 0.0f, 1.0f);
                    float surge = evaluateAct3BallastSurge(u, lowMotion);
                    float sheen = lowMotion ? 0.0f : u;
                    yield new FrameOutput(
                            BlackoutAct.ACT3_BALLAST_REIGNITION,
                            TelegraphMode.POWER_RESTORED,
                            blend,
                            Math.min(1.0f, ignition),
                            0.0f,
                            surge,
                            ignition,
                            sheen,
                            telegraphVis,
                            1.0f,
                            hunterNightVision);
                }
            };
        }

        public synchronized BlackoutAct currentAct() {
            return act;
        }
    }

    // ==================== 3. Live Client Tick, Audit Hooks & L1 Cross-Repo Bridge ====================

    private static volatile FrameOutput latestFrame = FrameOutput.IDLE;
    private static boolean lastDispatchedNonIdle;

    public static void setAuditSimulation(
            BlackoutAct act, float normalizedProgress, boolean hunterNightVision, long fixedClockMs) {
        RUNTIME.setAuditSimulation(new AuditSimulation(act, normalizedProgress, hunterNightVision, fixedClockMs));
        syncAndBridgeCurrentState(Minecraft.getInstance());
    }

    public static void clearAuditSimulation() {
        RUNTIME.clearAuditSimulation();
        resetSessionState();
    }

    public static void resetSessionState() {
        RUNTIME.reset();
        latestFrame = FrameOutput.IDLE;
        lastDispatchedNonIdle = false;
        L1Bridge.resetAll();
    }

    public static void onClientTick(Minecraft mc) {
        syncAndBridgeCurrentState(mc);
    }

    private static FrameOutput syncAndBridgeCurrentState(@Nullable Minecraft mc) {
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (mc == null || mc.level == null || mc.player == null) {
            if (!RUNTIME.hasAuditSimulation()) {
                if (lastDispatchedNonIdle) {
                    resetSessionState();
                }
                return FrameOutput.IDLE;
            }
        }

        int worldId = (mc != null && mc.level != null) ? System.identityHashCode(mc.level) : 1;
        boolean liveBlackout = false;
        boolean hunterVision = false;
        if (mc != null && mc.level != null && mc.player != null) {
            liveBlackout = queryWorldBlackoutBooleanOnly(mc.level);
            hunterVision = queryLocalHunterNightVision(mc.player);
        }

        FrameOutput out = RUNTIME.evaluate(
                worldId, liveBlackout, hunterVision, System.currentTimeMillis(), lowMotion);
        latestFrame = out;

        if (out.act() == BlackoutAct.IDLE
                && out.blackoutBlend() <= 1.0e-4f
                && out.reignitionSheenProgress() <= 1.0e-4f
                && out.act3BallastSurge() <= 1.0e-4f) {
            if (lastDispatchedNonIdle) {
                lastDispatchedNonIdle = false;
                L1Bridge.resetAll();
            }
        } else {
            lastDispatchedNonIdle = true;
            L1Bridge.pushState(
                    out.blackoutBlend(),
                    out.reignitionSheenProgress(),
                    out.act1FilamentAmberPulse(),
                    out.act3BallastSurge(),
                    out.hunterNightVision());
        }
        return out;
    }

    /**
     * Reads strictly the boolean {@code isBlackoutActive()} flag without touching {@code blackOutRemainingTicks}.
     */
    private static boolean queryWorldBlackoutBooleanOnly(net.minecraft.world.level.Level level) {
        try {
            SREWorldBlackoutComponent comp = SREWorldBlackoutComponent.KEY.getNullable(level);
            return comp != null && comp.isBlackoutActive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean queryLocalHunterNightVision(LocalPlayer player) {
        try {
            if (SREClient.isInstinctEnabled() && SREClient.hasInstinctNightVision()) {
                return true;
            }
            SREGameWorldComponent gameComp = SREClient.gameComponent;
            if (gameComp != null && gameComp.isRunning()) {
                SRERole role = gameComp.getRole(player);
                if (role != null && (role.canUseKiller() || role.isNeutralForKiller() || role.canIgnoreBlackout(player))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ==================== 4. HUD Overlay Rendering (Vignette, Telegraph Strip & Act 3 Sheen) ====================

    public static void renderHud(GuiGraphics g) {
        if (g == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || mc.font == null) {
            return;
        }
        if (mc.options.hideGui || SecurityMonitorBlock.isInSecurityMode()) {
            return;
        }

        FrameOutput out = syncAndBridgeCurrentState(mc);
        if (out.act() == BlackoutAct.IDLE && out.telegraphVisibility() <= 0.005f) {
            return;
        }

        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();

        // 1. In-world atmospheric electrical overlays (negative-Z background vignette & HUD-clear readability falloffs)
        if (mc.screen == null) {
            renderAtmosphericElectricalLayers(g, screenW, screenH, out, lowMotion);
        }

        // 2. Top-Center Chamfered Emergency Fault / Power Restored Telegraph Strip (strictly y >= 26 below TimeRenderer)
        if (mc.screen == null && out.telegraphMode() != TelegraphMode.HIDDEN && out.telegraphVisibility() > 0.02f) {
            renderEmergencyTelegraphStrip(g, mc, mc.font, screenW, out, lowMotion);
        }
    }

    private static void renderAtmosphericElectricalLayers(
            GuiGraphics g, int w, int h, FrameOutput out, boolean lowMotion) {
        // Push atmospheric peripheral vignette & ceiling washes onto negative Z (-90f)
        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, VIGNETTE_BACKGROUND_Z);
        try {
            GuiGeo geo = GuiGeo.begin(g);
            try {
                // A. IGN + 4x4 Bayer anti-banding dithered nocturnal carriage vignette (preserving crisp HUD corners)
                if (out.blackoutBlend() > 0.006f) {
                    drawBlackoutDitheredVignette(geo, w, h, out.blackoutBlend(), out.hunterNightVision());
                }

                // B. Act 1 2700K warm tungsten filament collapse glow pulling inward from center carriage ceiling lamps
                if (!lowMotion && out.act1FilamentAmberPulse() > 0.01f) {
                    float pulse = out.act1FilamentAmberPulse();
                    float collapseSpanH = h * (0.22f + 0.16f * pulse);
                    int topAmber = NocturnalMotion.withScaledAlpha(TUNGSTEN_COLLAPSE_GLOW_ARGB, pulse);
                    int midAmber = NocturnalMotion.withScaledAlpha(0x1AE8A948, pulse * 0.65f);
                    float lampBandLeft = w * 0.22f;
                    float lampBandRight = w * 0.78f;
                    geo.quad(
                            lampBandLeft, 0.0f, topAmber,
                            w * 0.06f, collapseSpanH, 0x00000000,
                            w * 0.94f, collapseSpanH, 0x00000000,
                            lampBandRight, 0.0f, topAmber);
                    geo.rectV(lampBandLeft, 0.0f, lampBandRight, collapseSpanH * 0.52f, midAmber, 0x00000000);
                }

                // C1. Act 3 railway ballast warm-gold re-ignition ceiling surge
                if (!lowMotion && out.act() == BlackoutAct.ACT3_BALLAST_REIGNITION && out.act3BallastSurge() > 0.01f) {
                    int surgeTop = NocturnalMotion.withScaledAlpha(0x28FFDFA0, out.act3BallastSurge());
                    geo.rectV(w * 0.18f, 0.0f, w * 0.82f, h * 0.26f, surgeTop, 0x00000000);
                }
            } finally {
                geo.end();
            }
        } finally {
            g.pose().popPose();
        }

        // C2. Foreground Act 3 warm 2700K metallic sheen sweep across bottom brass hotbar & stamina gauge
        if (!lowMotion
                && out.act() == BlackoutAct.ACT3_BALLAST_REIGNITION
                && out.reignitionSheenProgress() > 0.01f
                && out.reignitionSheenProgress() < 0.99f) {
            GuiGeo sheenGeo = GuiGeo.begin(g);
            try {
                drawBottomHudMetallicSheenSweep(sheenGeo, w, h, out.reignitionSheenProgress());
            } finally {
                sheenGeo.end();
            }
        }
    }

    /**
     * Multi-band 28x16 procedural corner/edge nocturnal vignette with combined Interleaved Gradient Noise
     * and 4x4 Bayer micro-dithering, preserving a 100% clear center crosshair aperture and crisp readability
     * falloffs over the top-left ({@code 180x44}), top-center, top-right ({@code 140x52}), and bottom-center HUD zones.
     */
    private static void drawBlackoutDitheredVignette(
            GuiGeo geo, int w, int h, float blackoutBlend, boolean hunterNightVision) {
        int cols = 28;
        int rows = 16;
        int[][] vertexColors = new int[rows + 1][cols + 1];

        int innerRgb = hunterNightVision ? 0x132432 : VIGNETTE_FRINGE_DARK_RGB;
        int outerRgb = hunterNightVision ? 0x0B1622 : VIGNETTE_EDGE_DARK_RGB;
        float peakEdgeAlpha = hunterNightVision ? 0.34f : 0.78f;

        for (int r = 0; r <= rows; r++) {
            float fy = r / (float) rows;
            float py = fy * h;
            for (int c = 0; c <= cols; c++) {
                float fx = c / (float) cols;
                float px = fx * w;

                float edgeMask = evaluateVignetteEdgeMask(px, py, w, h);
                int rgb = lerpRgb(innerRgb, outerRgb, edgeMask);
                float rawAlpha = edgeMask * peakEdgeAlpha * Math.clamp(blackoutBlend, 0.0f, 1.0f);

                if (rawAlpha <= 0.004f) {
                    vertexColors[r][c] = rgb & 0x00FFFFFF; // alpha = 0 while keeping RGB smooth for quad interpolation
                    continue;
                }

                // Combined IGN + 4x4 Bayer micro-dithering (+/- 2 LSB) eliminates 8-bit Mach banding on dark monitors
                float ign = interleavedGradientNoise(c * 19 + 5, r * 29 + 11) - 0.5f;
                float bayer = (BAYER_4X4[r & 3][c & 3] / 16.0f) - 0.46875f;
                int dither = Math.round((ign * 0.65f + bayer * 0.35f) * 4.0f);

                int aByte = Math.clamp(Math.round(rawAlpha * 255.0f) + dither, 0, 236);
                int cr = Math.clamp(((rgb >>> 16) & 0xFF) + (dither / 2), 0, 255);
                int cg = Math.clamp(((rgb >>> 8) & 0xFF) + (dither / 2), 0, 255);
                int cb = Math.clamp((rgb & 0xFF) + (dither / 2), 0, 255);
                vertexColors[r][c] = (aByte << 24) | (cr << 16) | (cg << 8) | cb;
            }
        }

        float cellW = w / (float) cols;
        float cellH = h / (float) rows;
        for (int r = 0; r < rows; r++) {
            float y0 = r * cellH;
            float y1 = (r == rows - 1) ? h : (y0 + cellH);
            for (int c = 0; c < cols; c++) {
                float x0 = c * cellW;
                float x1 = (c == cols - 1) ? w : (x0 + cellW);
                geo.quad(
                        x0, y0, vertexColors[r][c],
                        x0, y1, vertexColors[r + 1][c],
                        x1, y1, vertexColors[r + 1][c + 1],
                        x1, y0, vertexColors[r][c + 1]);
            }
        }

        // Cold Hunter Slate-Silver tactical corner optical framing & subtle cool lens grade (0.74, 0.86, 0.93)
        if (hunterNightVision && blackoutBlend > 0.1f) {
            float k = Math.clamp(blackoutBlend, 0.0f, 1.0f);
            int coolLensWash = NocturnalMotion.withScaledAlpha(0x12BCDCF0, k);
            geo.rect(0.0f, 48.0f, w, h, coolLensWash);
            drawHunterCornerOpticTicks(geo, w, h, k);
        }
    }

    private static void drawHunterCornerOpticTicks(GuiGeo geo, int w, int h, float alpha) {
        int tickCol = NocturnalMotion.withScaledAlpha(0xA88EB8C8, alpha);
        float mX = 14.0f;
        float mTop = 50.0f;
        float mBot = 42.0f;
        float arm = 9.0f;
        float t = 1.0f;
        // Top-left & top-right reticle brackets positioned cleanly below top HUD rows
        geo.rect(mX, mTop, mX + arm, mTop + t, tickCol);
        geo.rect(mX, mTop, mX + t, mTop + arm, tickCol);
        geo.rect(w - mX - arm, mTop, w - mX, mTop + t, tickCol);
        geo.rect(w - mX - t, mTop, w - mX, mTop + arm, tickCol);
        // Bottom-left & bottom-right reticle brackets clearing hotbar
        geo.rect(mX, h - mBot - arm, mX + t, h - mBot, tickCol);
        geo.rect(mX, h - mBot - t, mX + arm, h - mBot, tickCol);
        geo.rect(w - mX - t, h - mBot - arm, w - mX, h - mBot, tickCol);
        geo.rect(w - mX - arm, h - mBot - t, w - mX, h - mBot, tickCol);
    }

    /**
     * Sweeps a warm {@code 2700K} metallic sheen band left-to-right across the bottom brass hotbar and
     * stamina gauge during Act 3 re-ignition ({@code progress in 0..1}).
     */
    private static void drawBottomHudMetallicSheenSweep(GuiGeo geo, int w, int h, float progress) {
        float u = Math.clamp(progress, 0.0f, 1.0f);
        float env = (float) Math.sin(Math.PI * u);
        if (env <= 0.02f) {
            return;
        }
        float hudLeft = w * 0.5f - 94.0f;
        float hudRight = w * 0.5f + 94.0f;
        float sweepX = lerp(hudLeft - 22.0f, hudRight + 22.0f, u);
        float halfBand = 16.0f;
        float skew = 8.0f;

        int peakGold = NocturnalMotion.withScaledAlpha(0x78FFF0C2, env);
        int softRim = NocturnalMotion.withScaledAlpha(0x32F4D894, env);

        // Hotbar band [h - 24 .. h - 2] and stamina band [h - 38 .. h - 31]
        float[][] bands = {
                {h - 38.0f, h - 31.0f, 64.0f},
                {h - 24.0f, h - 2.0f, 92.0f}
        };
        for (float[] band : bands) {
            float y0 = band[0];
            float y1 = band[1];
            float halfSpan = band[2];
            float minX = w * 0.5f - halfSpan;
            float maxX = w * 0.5f + halfSpan;
            float topL = Math.clamp(sweepX - halfBand + skew * 0.5f, minX, maxX);
            float topC = Math.clamp(sweepX + skew * 0.5f, minX, maxX);
            float topR = Math.clamp(sweepX + halfBand + skew * 0.5f, minX, maxX);
            float botL = Math.clamp(sweepX - halfBand - skew * 0.5f, minX, maxX);
            float botC = Math.clamp(sweepX - skew * 0.5f, minX, maxX);
            float botR = Math.clamp(sweepX + halfBand - skew * 0.5f, minX, maxX);
            if (topC > topL + 0.5f || botC > botL + 0.5f) {
                geo.quad(topL, y0, 0x00FFF0C2, botL, y1, 0x00FFF0C2, botC, y1, peakGold, topC, y0, softRim);
            }
            if (topR > topC + 0.5f || botR > botC + 0.5f) {
                geo.quad(topC, y0, softRim, botC, y1, peakGold, botR, y1, 0x00FFF0C2, topR, y0, 0x00FFF0C2);
            }
        }
    }

    private static void renderEmergencyTelegraphStrip(
            GuiGraphics g, Minecraft mc, Font font, int screenW, FrameOutput out, boolean lowMotion) {
        float vis = Math.clamp(out.telegraphVisibility(), 0.0f, 1.0f);
        int alphaByte = Math.round(vis * 255.0f);
        if (!NocturnalMotion.isSafeTextAlpha(alphaByte << 24)) {
            return;
        }

        boolean restored = out.telegraphMode() == TelegraphMode.POWER_RESTORED;
        boolean hunter = !restored && out.hunterNightVision();

        String rawMain = Component.translatable(
                restored ? KEY_TELEGRAPH_RESTORED : KEY_TELEGRAPH_OUTAGE).getString();
        // Enforce strict competitive fairness red line: zero countdown digits in passenger outage copy
        String safeMain = restored ? rawMain : sanitizePassengerTelegraphCopy(rawMain);
        Component hunterTag = hunter ? Component.translatable(KEY_TELEGRAPH_HUNTER) : null;

        int maxPlaqueW = Math.max(150, screenW - 124);
        int hunterPillW = hunterTag != null ? (font.width(hunterTag) + 8) : 0;
        int hunterGap = hunterTag != null ? 5 : 0;
        int chromeFixedW = 7 + 9 + 5 + hunterGap + hunterPillW + 8;
        String displayMain = font.plainSubstrByWidth(safeMain, Math.max(72, maxPlaqueW - chromeFixedW));
        int mainTextW = font.width(displayMain);

        int plaqueW = chromeFixedW + mainTextW;
        int plaqueH = 16;
        int plaqueX = (screenW - plaqueW) / 2;

        int plaqueY = computeTelegraphPlaqueY(
                TrainHudChrome.resolveStatusBarStartY(mc), activeStatusBarsPixelOffset(), vis, lowMotion);
        if (plaqueY + plaqueH <= 0) {
            return;
        }

        int leatherTop;
        int leatherBot;
        int outerTop;
        int outerBot;
        int innerTrim;
        int cornerTickArgb;
        int lampRgb;
        int textRgb;

        if (restored) {
            leatherTop = 0xF0121C32;
            leatherBot = 0xF6090F1D;
            outerTop = CANONICAL_BRASS_HI;
            outerBot = CANONICAL_BRASS_LO;
            innerTrim = 0x88D0A658;
            cornerTickArgb = 0xCC63C795;
            lampRgb = RECOVERY_EMERALD & 0x00FFFFFF;
            textRgb = 0xFFF4ECD4;
        } else if (hunter) {
            leatherTop = 0xF00E1824;
            leatherBot = 0xF6070D15;
            outerTop = 0xFFA8CEDC;
            outerBot = 0xFF456473;
            innerTrim = 0x848EB8C8;
            cornerTickArgb = HUNTER_CYAN_SILVER;
            lampRgb = HUNTER_CYAN_SILVER & 0x00FFFFFF;
            textRgb = 0xFFE6F3F8;
        } else {
            leatherTop = OXBLOOD_LEATHER_TOP;
            leatherBot = OXBLOOD_LEATHER_BOT;
            outerTop = OXIDIZED_BRONZE_HI;
            outerBot = OXIDIZED_BRONZE_LO;
            innerTrim = 0x845C4928;
            cornerTickArgb = EMERGENCY_CRIMSON;
            lampRgb = EMERGENCY_CRIMSON & 0x00FFFFFF;
            textRgb = 0xFFEDE0CC;
        }

        float cut = 4.0f;
        GuiGeo.pushAlpha(vis);
        try {
            GuiGeo geo = GuiGeo.begin(g);
            // Dual-layer oxidized bronze / antique brass & oxblood/midnight leather chamfered octagon plaque
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo, plaqueX, plaqueY, plaqueW, plaqueH, cut,
                    leatherTop, leatherBot, outerTop, outerBot, innerTrim, 1.0f, lowMotion);

            // Subtle inner top crown highlight
            int crownArgb = (0x28 << 24) | lampRgb;
            NocturnalMotion.drawChamferTopCrown(geo, plaqueX, plaqueY, plaqueW, cut, 1.0f, 3.0f, crownArgb, 0x00000000);

            // Four precision corner micro-ticks (#B83A38 emergency crimson / #8EB8C8 hunter cyan-silver / #63C795 emerald)
            drawChamferCornerMicroTicks(geo, plaqueX, plaqueY, plaqueW, plaqueH, cornerTickArgb);

            // Left recessed chamfered emergency signal lamp housing
            float lampCx = plaqueX + 7.0f + 4.5f;
            float lampCy = plaqueY + plaqueH * 0.5f;
            NocturnalMotion.drawMiteredChamferFill(
                    geo, lampCx - 4.2f, lampCy - 4.2f, 8.4f, 8.4f, 2.0f, 0xCC05070D, 0xE0090D16);
            float pulse = restored ? 1.0f : out.lampPulse();
            int lampGlow = (Math.clamp(Math.round(pulse * 96.0f), 0, 255) << 24) | lampRgb;
            int lampCore = (Math.clamp(Math.round((0.55f + 0.45f * pulse) * 255.0f), 0, 255) << 24) | lampRgb;
            geo.diamond(lampCx, lampCy, 4.0f, lampGlow);
            geo.diamond(lampCx, lampCy, 2.7f, lampCore);
            geo.diamond(lampCx, lampCy - 0.25f, 1.1f, 0xEEFFF5E8);

            // Optional Hunter Night-Vision right micro-pill ([猎手夜视] / [HUNTER OPTICS])
            if (hunterTag != null) {
                int pillX = plaqueX + plaqueW - 8 - hunterPillW;
                float pillY = plaqueY + 2.5f;
                float pillH = plaqueH - 5.0f;
                NocturnalMotion.drawMiteredChamferFill(
                        geo, pillX, pillY, hunterPillW, pillH, 2.0f, 0x54183140, 0x440D1D28);
                NocturnalMotion.drawMiteredChamferRing(
                        geo, pillX, pillY, hunterPillW, pillH, 2.0f, 0.75f, 0xCC8EB8C8, 0x99658FA0);
            }
            geo.end();
        } finally {
            GuiGeo.popAlpha();
        }

        int textX = plaqueX + 7 + 9 + 5;
        int textY = plaqueY + (plaqueH - font.lineHeight) / 2 + 1;
        int mainColor = NocturnalMotion.withScaledAlpha(textRgb, vis);
        if (NocturnalMotion.isSafeTextAlpha(mainColor)) {
            g.drawString(font, displayMain, textX, textY, mainColor, true);
        }
        if (hunterTag != null) {
            int pillX = plaqueX + plaqueW - 8 - hunterPillW;
            int pillTextCol = NocturnalMotion.withScaledAlpha(0xFFDDF3FC, vis);
            if (NocturnalMotion.isSafeTextAlpha(pillTextCol)) {
                g.drawString(font, hunterTag, pillX + 4, textY, pillTextCol, false);
            }
        }
    }

    private static void drawChamferCornerMicroTicks(GuiGeo geo, float x, float y, float w, float h, int argb) {
        float arm = 4.5f;
        float t = 1.0f;
        float inset = 0.5f;
        // Top-left & top-right horizontal shoulder ticks
        geo.rect(x + 3.5f, y + inset, x + 3.5f + arm, y + inset + t, argb);
        geo.rect(x + w - 3.5f - arm, y + inset, x + w - 3.5f, y + inset + t, argb);
        // Bottom-left & bottom-right horizontal shoulder ticks
        geo.rect(x + 3.5f, y + h - inset - t, x + 3.5f + arm, y + h - inset, argb);
        geo.rect(x + w - 3.5f - arm, y + h - inset - t, x + w - 3.5f, y + h - inset, argb);
    }

    private static int activeStatusBarsPixelOffset() {
        try {
            if (!statusBarFieldProbed) {
                statusBarFieldProbed = true;
                Field f = StatusBarHUD.class.getDeclaredField("statusBars");
                f.setAccessible(true);
                statusBarMapField = f;
            }
            if (statusBarMapField != null) {
                Object val = statusBarMapField.get(StatusBarHUD.getInstance());
                if (val instanceof Map<?, ?> map && !map.isEmpty()) {
                    return map.size() * 17;
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static float interleavedGradientNoise(int gx, int gy) {
        float dot = 0.06711056f * gx + 0.00583715f * gy;
        float f1 = dot - (float) Math.floor(dot);
        float p = 52.9829189f * f1;
        return p - (float) Math.floor(p);
    }

    // ==================== 5. Cached MethodHandle Bridge to L1 (TrainHudChrome & NocturnalBlackoutLighting) ====================

    private static final class L1Bridge {
        private static final String CLS_HUD_CHROME = "io.wifi.starrailexpress.client.gui.TrainHudChrome";
        private static final String CLS_LIGHTING = "io.wifi.starrailexpress.client.gui.NocturnalBlackoutLighting";

        private static volatile boolean chromeResolved;
        private static volatile boolean lightingResolved;
        @Nullable
        private static MethodHandle mhHudSetEmergency;
        @Nullable
        private static MethodHandle mhHudResetEmergency;
        @Nullable
        private static MethodHandle mhLightingSetPhase;
        @Nullable
        private static MethodHandle mhLightingReset;

        private static void ensureChromeHandles() {
            if (chromeResolved) {
                return;
            }
            try {
                Class<?> cls = Class.forName(CLS_HUD_CHROME);
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                mhHudSetEmergency = lookup.findStatic(
                        cls,
                        "setEmergencyBlackoutState",
                        MethodType.methodType(void.class, float.class, float.class, boolean.class));
                mhHudResetEmergency = lookup.findStatic(
                        cls,
                        "resetEmergencyBlackoutState",
                        MethodType.methodType(void.class));
                chromeResolved = true;
            } catch (Throwable ignored) {
                chromeResolved = true;
            }
        }

        private static void ensureLightingHandles() {
            if (lightingResolved) {
                return;
            }
            try {
                Class<?> cls = Class.forName(CLS_LIGHTING);
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                mhLightingSetPhase = lookup.findStatic(
                        cls,
                        "setLightingPhase",
                        MethodType.methodType(void.class, float.class, float.class, float.class, boolean.class));
                mhLightingReset = lookup.findStatic(
                        cls,
                        "reset",
                        MethodType.methodType(void.class));
                lightingResolved = true;
            } catch (Throwable ignored) {
                lightingResolved = true;
            }
        }

        static void pushState(
                float blackoutBlend,
                float reignitionSheenProgress,
                float act1FilamentAmberPulse,
                float act3BallastSurge,
                boolean hunterNightVision) {
            ensureChromeHandles();
            if (mhHudSetEmergency != null) {
                try {
                    mhHudSetEmergency.invokeExact(blackoutBlend, reignitionSheenProgress, hunterNightVision);
                } catch (Throwable ignored) {
                }
            }
            ensureLightingHandles();
            if (mhLightingSetPhase != null) {
                try {
                    mhLightingSetPhase.invokeExact(
                            blackoutBlend, act1FilamentAmberPulse, act3BallastSurge, hunterNightVision);
                } catch (Throwable ignored) {
                }
            }
        }

        static void resetAll() {
            ensureChromeHandles();
            if (mhHudResetEmergency != null) {
                try {
                    mhHudResetEmergency.invokeExact();
                } catch (Throwable ignored) {
                }
            }
            ensureLightingHandles();
            if (mhLightingReset != null) {
                try {
                    mhLightingReset.invokeExact();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
