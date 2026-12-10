package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * Articulated 4-part procedural 3D Orient spun-brass reading lamp in a 1600x900 desk coordinate space.
 */
final class ArchiveLamp implements AutoCloseable {
    private static final int SIDES = 88;
    private static final float VIEW_SIN = 0.79f;
    private static final float VIEW_COS = (float) Math.sqrt(1.0 - VIEW_SIN * VIEW_SIN);

    static final float LAMP_SCALE = 0.85f;
    static final float COMPACT_LAMP_SCALE_MUL = 0.58f;
    private static final float COMPACT_DESK_SHIFT_X = -22.0f;
    private static final float COMPACT_DESK_SHIFT_Y = -24.0f;

    private static final float BASE_DESK_X = 8.0f;
    private static final float BASE_DESK_Y = 46.0f;
    private static final float SWITCH_RAD = 66.0f;
    private static final float SWITCH_ANG = (float) Math.toRadians(36.0);
    private static final float PIVOT_X = 32.0f;
    private static final float PIVOT_Y = 40.0f;
    private static final float PIVOT_H = 130.0f;
    private static final float BASE_OUTER_RADIUS = 121.0f;

    static final float REST_AZIMUTH_RAD = (float) Math.toRadians(31.0);
    static final float MAX_AZIMUTH_SWING_RAD = (float) Math.toRadians(8.0);
    static final float MIN_AZIMUTH_RAD = REST_AZIMUTH_RAD - MAX_AZIMUTH_SWING_RAD;
    static final float MAX_AZIMUTH_RAD = REST_AZIMUTH_RAD + MAX_AZIMUTH_SWING_RAD;
    static final float REST_ELEV_Z = -0.365f;
    static final float MAX_ELEV_SWING = 0.045f;
    static final float MIN_ELEV_Z = REST_ELEV_Z - MAX_ELEV_SWING;
    static final float MAX_ELEV_Z = REST_ELEV_Z + MAX_ELEV_SWING;

    private static final float TARGET_FILTER_RATE = 3.6f;
    private static final float HEAD_SPRING_OMEGA = 2.9f;
    private static final float HEAD_SPRING_ZETA = 1.10f;
    private static final float HEAD_SUBSTEP_MAX_DT = 1.0f / 60.0f;

    static final int MAT_SPUN_BRASS = 0;
    static final int MAT_CAST_BRASS = 1;
    static final int MAT_INNER_REFLECTOR = 2;
    static final int MAT_TUNGSTEN_BULB = 3;
    static final int MAT_SHADOW = 4;
    static final int MAT_WEATHERED_CLAMP = 5;
    static final int MAT_WEATHERED_CLAMP_BACK = 6;

    private static final float[] BASE_PROFILE = {
            0, 0, 114, 0, 119, 3.5f, 121, 9.0f, 119.5f, 15.5f, 116, 20.0f, 111.5f, 21.5f,
            107, 17.5f, 103, 10.0f, 98.5f, 8.5f, 94, 11.5f, 90.5f, 19.5f, 87, 25.5f,
            82.5f, 27.0f, 77.5f, 24.0f, 72, 20.5f, 65, 19.5f, 56, 21.0f, 48, 26.5f,
            41, 33.5f, 37, 40.5f, 34, 45.5f, 30, 47.0f, 27.5f, 49.5f,
            30.5f, 53.5f, 29, 57.5f, 24.5f, 60.5f, 20.5f, 62.0f, 0, 62.0f
    };

    private static final float[] ESCUTCHEON_PROFILE = {
            0, 0, 15.0f, 0, 15.8f, 3.0f, 14.0f, 6.8f, 11.2f, 7.8f, 8.8f, 5.2f, 0, 5.2f
    };

    private static final float[] PLUNGER_PROFILE = {
            0, 0, 8.4f, 0, 8.6f, 7.2f, 7.8f, 10.8f, 5.8f, 13.4f, 3.0f, 14.8f, 0, 15.2f
    };

    private static final float[] STEM_PROFILE = {
            0, 58, 20, 58, 22, 61, 21, 65, 17, 68, 15, 72, 17, 76, 14.5f, 80,
            11.5f, 85, 11.0f, 102, 13.5f, 108, 15.5f, 113, 13.5f, 118, 0, 120
    };

    private static final float[] SHADE_OUTER = {
            0, 0, 14, 1.4f, 26, 5.2f, 36, 11.5f, 42, 18.0f, 41, 21.5f, 44, 25.5f,
            54, 36.0f, 67, 52.0f, 81, 70.0f, 94, 87.0f, 103, 100.0f,
            108.5f, 107.5f, 111.5f, 111.5f, 112.0f, 114.5f, 109.5f, 116.8f, 105.5f, 116.0f
    };

    private static final float[] SHADE_INNER = {
            105.5f, 116.0f, 102.5f, 113.0f, 96.0f, 103.0f, 85.0f, 87.0f,
            71.0f, 68.0f, 57.0f, 50.0f, 42.0f, 33.0f, 28.0f, 22.0f, 0, 20.0f
    };

    private static final float[] BULB_PROFILE = {
            0, 20.0f, 11.0f, 21.0f, 14.0f, 29.0f, 21.0f, 41.0f,
            24.0f, 51.0f, 21.5f, 60.0f, 14.5f, 67.5f, 6.5f, 71.5f, 0, 72.5f
    };

    private VertexBuffer baseMesh;
    private VertexBuffer switchMesh;
    private VertexBuffer stemMesh;
    private VertexBuffer shadeMesh;

    private final Matrix4f deskViewMat = new Matrix4f();
    private final Matrix4f partMat = new Matrix4f();

    private boolean lampOn = true;
    private float lampPower = 1.0f;
    private float switchPress = 0.32f;
    private float switchImpulse = 0.0f;
    private float shadeSpringAngle = 0.0f;
    private float shadeSpringVel = 0.0f;
    private float parallaxX = 0.0f;
    private float parallaxY = 0.0f;
    private float fgShiftPxX = 0.0f;
    private float fgShiftPxY = 0.0f;
    private final CurvedHeadAxis azAxis = new CurvedHeadAxis(REST_AZIMUTH_RAD);
    private final CurvedHeadAxis elevAxis = new CurvedHeadAxis(REST_ELEV_Z);
    private float beamDirX = 0.798f;
    private float beamDirY = 0.480f;
    private float beamDirZ = REST_ELEV_Z;
    private boolean beamInitialized = false;
    private float filamentLevel = 1.06f;
    private float surgePulse = 0.0f;
    private float lastLampScreenX = 82.0f;
    private float lastLampScreenY = 44.0f;
    private float lastLampScreenZ = 105.0f;

    ArchiveLamp() {
        deskViewMat.identity();
        deskViewMat.m11(VIEW_SIN);
        deskViewMat.m12(VIEW_COS);
        deskViewMat.m21(-VIEW_COS);
        deskViewMat.m22(VIEW_SIN);
    }

    static boolean isCompactViewport(int screenW, int screenH) {
        return screenH <= 275 || screenW <= 470;
    }

    static float effectiveLampScale(int screenW, int screenH) {
        return isCompactViewport(screenW, screenH) ? LAMP_SCALE * COMPACT_LAMP_SCALE_MUL : LAMP_SCALE;
    }

    private static float deskShiftX(int screenW, int screenH) {
        return isCompactViewport(screenW, screenH) ? COMPACT_DESK_SHIFT_X : 0.0f;
    }

    private static float deskShiftY(int screenW, int screenH) {
        return isCompactViewport(screenW, screenH) ? COMPACT_DESK_SHIFT_Y : 0.0f;
    }

    /** Pure deterministic incandescent thermal ignition curve (for animation & headless unit tests). */
    static float computeFilamentIgnition(float openProgress, boolean lampOn, float surge01) {
        return computeFilamentIgnition(openProgress, lampOn ? 1.0f : 0.0f, surge01);
    }

    static float computeFilamentIgnition(float openProgress, float power01, float surge01) {
        float pwr = Mth.clamp(power01, 0.0f, 1.0f);
        if (pwr <= 1e-4f) {
            return 0.0f;
        }
        float p = Mth.clamp(openProgress, 0.0f, 1.0f);
        float warm = p * p * (3.0f - 2.0f * p);
        float bloom = (float) Math.sin(p * Math.PI) * 0.07f;
        float base = (0.22f + 0.84f * warm + bloom) + Mth.clamp(surge01, 0.0f, 1.0f) * 0.12f;
        float thermal = pwr * (0.35f + 0.65f * pwr);
        return Mth.clamp(base * thermal, 0.0f, 1.32f);
    }

    /** Pure deterministic nocturnal compartment darkness [0 = lamp ON, 1 = lamp OFF]. */
    static float computeDarknessFactor(float power01) {
        return 1.0f - Mth.clamp(power01, 0.0f, 1.0f);
    }

    /**
     * Pure deterministic UV-phosphorescent glow gate for role roster item backdrops:
     * strictly {@code 0.0f} when the reading lamp is ON (including during initial screen opening),
     * awakening smoothly to {@code 1.0f} only when the lamp is switched OFF.
     */
    static float computeFluorescenceStrength(float power01) {
        float dark = computeDarknessFactor(power01);
        float gate = smoothstep(0.14f, 0.96f, dark);
        if (gate <= 0.0f) return 0.0f;
        return gate * (0.36f + 0.64f * gate);
    }

    void onScreenOpened(boolean animated) {
        // Always enter the screen in the Lamp-ON state by default
        lampOn = true;
        lampPower = 1.0f;
        surgePulse = 0.0f;
        if (animated) {
            switchImpulse = 1.0f;
            switchPress = 0.32f;
            shadeSpringAngle = -0.055f;
            shadeSpringVel = 0.22f;
        } else {
            switchImpulse = 0.0f;
            switchPress = 0.32f;
            shadeSpringAngle = 0.0f;
            shadeSpringVel = 0.0f;
        }
    }

    void triggerCarriageShimmer() {
        if (!lampOn) return;
        surgePulse = 1.0f;
        shadeSpringVel += 0.09f;
    }

    static final class CurvedHeadAxis {
        float filtered;
        float pos;
        float vel;

        CurvedHeadAxis(float initial) {
            reset(initial);
        }

        void reset(float value) {
            this.filtered = value;
            this.pos = value;
            this.vel = 0.0f;
        }

        float step(float target, float dt) {
            float rem = Math.max(0.0f, dt);
            while (rem > 1e-6f) {
                float h = Math.min(rem, HEAD_SUBSTEP_MAX_DT);
                float k = 1.0f - (float) Math.exp(-TARGET_FILTER_RATE * h);
                filtered += (target - filtered) * k;
                float accel = (HEAD_SPRING_OMEGA * HEAD_SPRING_OMEGA) * (filtered - pos)
                        - (2.0f * HEAD_SPRING_ZETA * HEAD_SPRING_OMEGA) * vel;
                vel += accel * h;
                pos += vel * h;
                rem -= h;
            }
            if (Math.abs(target - pos) < 1e-4f
                    && Math.abs(target - filtered) < 1e-4f
                    && Math.abs(vel) < 1e-4f) {
                reset(target);
            }
            return pos;
        }
    }

    static float applySoftResponseCurve(float signedUnit, float linearFloor) {
        float clamped = Mth.clamp(signedUnit, -1.0f, 1.0f);
        float mag = Math.abs(clamped);
        float smooth = mag * mag * (3.0f - 2.0f * mag);
        float shaped = linearFloor * mag + (1.0f - linearFloor) * smooth;
        return clamped < 0.0f ? -shaped : shaped;
    }

    static Vector3f solveTargetBeamDir(float pivotX, float pivotY, float mouseX, float mouseY, int screenW, int screenH) {
        float safeW = Math.max(160.0f, screenW);
        float safeH = Math.max(120.0f, screenH);
        float tx = mouseX < -999.0f ? safeW * 0.54f : Mth.clamp(mouseX, 0.0f, safeW);
        float ty = mouseY < -999.0f ? safeH * 0.50f : Mth.clamp(mouseY, 0.0f, safeH);

        float nx = Mth.clamp((tx / safeW - 0.54f) / 0.54f, -1.0f, 1.0f);
        float ny = Mth.clamp((ty / safeH - 0.50f) / 0.50f, -1.0f, 1.0f);

        float lateral = Mth.clamp((-0.56f * nx + 0.82f * ny) * 0.78f, -1.0f, 1.0f);
        float curvedLateral = applySoftResponseCurve(lateral, 0.22f);
        float clampedAz = Mth.clamp(
                REST_AZIMUTH_RAD + curvedLateral * MAX_AZIMUTH_SWING_RAD,
                MIN_AZIMUTH_RAD, MAX_AZIMUTH_RAD);

        float along = Mth.clamp((0.62f * nx + 0.52f * ny) * 0.85f, -1.0f, 1.0f);
        float curvedAlong = applySoftResponseCurve(along, 0.28f);
        float elevZ = Mth.clamp(
                REST_ELEV_Z + curvedAlong * MAX_ELEV_SWING,
                MIN_ELEV_Z, MAX_ELEV_Z);

        float horiz = Mth.sqrt(Math.max(0.01f, 1.0f - elevZ * elevZ));
        return new Vector3f(Mth.cos(clampedAz) * horiz, Mth.sin(clampedAz) * horiz, elevZ).normalize();
    }

    static float evalBeamField(float px, float py, float lampX, float lampY,
                               float dirX, float dirY, int screenW, int screenH) {
        float sw = Math.max(160.0f, screenW);
        float sh = Math.max(120.0f, screenH);
        float diag = Math.max(200.0f, Mth.sqrt(sw * sw + sh * sh));
        float reachRadius = diag * 0.96f;

        float dLen = Mth.sqrt(dirX * dirX + dirY * dirY);
        float bx = dLen > 0.01f ? (dirX / dLen) : 0.84f;
        float by = dLen > 0.01f ? (dirY / dLen) : 0.54f;

        float dx = px - lampX;
        float dy = py - lampY;
        float dist = Mth.sqrt(dx * dx + dy * dy);
        float cosTheta = dist > 0.5f ? ((dx / dist) * bx + (dy / dist) * by) : 1.0f;

        float coneT = smoothstep(0.14f, 0.92f, cosTheta);
        float cone = (float) Math.pow(coneT, 1.05);
        float normD = dist / reachRadius;
        float spotFalloff = (1.0f / (1.0f + normD * normD * 2.35f)) * (1.0f - smoothstep(0.54f, 1.02f, normD));
        float diffusePool = (float) Math.pow(1.0f - smoothstep(0.0f, 1.00f, normD), 1.48)
                * (0.34f + 0.66f * smoothstep(0.02f, 0.82f, cosTheta));
        return Mth.clamp(cone * spotFalloff * 0.48f + diffusePool * 0.40f, 0.0f, 0.86f);
    }

    static float computeDustLightGate(float beamField) {
        float b = Mth.clamp(beamField, 0.0f, 1.0f);
        float gate = smoothstep(0.08f, 0.28f, b);
        if (gate <= 0.0f) return 0.0f;
        return (float) Math.pow(b, 1.55) * gate;
    }

    static final float TRAIN_LIGHT_PERIOD_SEC = 4.4f;
    static final float STATIC_LIGHTWEIGHT_PHASE = 0.38f;
    static final float WALL_PIVOT_AX = 0.04f;
    static final float WALL_BASE_DEPTH = 1.32f;
    static final float WALL_DEPTH_SLOPE = 0.96f;
    static final float PERSP_BASE = 0.80f;
    static final float PERSP_SLOPE = 0.44f;
    static final float WIN_HALF_W = 0.282f;
    static final float WIN_HALF_H = 0.442f;
    static final float JAMB_THICKNESS = 0.145f;

    /**
     * Aspect-aware longitudinal spacing between consecutive exterior trackside lamps in normalized track space,
     * mathematically guaranteeing that an outgoing window reflection completely exits the left viewport border
     * before the next incoming window reflection crosses the right viewport border ({@code <= 1} window on screen),
     * while keeping their wide atmospheric scatter halos overlapping smoothly across the handoff interval.
     */
    static float computeTrainLampPitch(int screenW, int screenH) {
        float sw = Math.max(160.0f, screenW);
        float sh = Math.max(120.0f, screenH);
        float halfAspect = Math.max(0.90f, 0.5f * (sw / sh));
        return (2.0f * halfAspect + 0.70f) / WALL_BASE_DEPTH;
    }

    /**
     * Pure deterministic unidirectional right-to-left train-window passing-light state
     * {@code [cyclePhase, bogieVerticalSway, lampPitch]}.
     */
    static float[] computeTrainMoonlightState(float timeSec, boolean lightweight) {
        return computeTrainMoonlightState(timeSec, 640, 360, lightweight);
    }

    static float[] computeTrainMoonlightState(float timeSec, int screenW, int screenH, boolean lightweight) {
        float pitch = computeTrainLampPitch(screenW, screenH);
        if (lightweight) {
            return new float[]{STATIC_LIGHTWEIGHT_PHASE, 0.0f, pitch};
        }
        float t = Math.max(0.0f, timeSec);
        float rawPhase = (t / TRAIN_LIGHT_PERIOD_SEC) % 1.0f;
        if (rawPhase < 0.0f) {
            rawPhase += 1.0f;
        }
        float bogieVerticalSway = 0.0042f * Mth.sin(t * 4.2f) * (0.5f + 0.5f * Mth.cos(t * 1.45f));
        return new float[]{rawPhase, bogieVerticalSway, pitch};
    }

    /**
     * Pure deterministic CPU mirror of {@code archive_material.fsh#evalTrainWindowMoonlight} returning direct window-pane
     * light intensity {@code [0.0 .. 1.15]} at {@code (screenX, screenY)}.
     */
    static float evalTrainWindowMoonlight(float screenX, float screenY, int screenW, int screenH,
                                          float cyclePhase, float bogieVerticalSway, float lampPitch) {
        return evalTrainWindowMoonlightFull(
                screenX, screenY, screenW, screenH, cyclePhase, bogieVerticalSway, lampPitch)[0];
    }

    /**
     * Full 3-channel CPU mirror of {@code archive_material.fsh#evalTrainWindowMoonlight} returning
     * {@code [directWindowPaneLight, ambientHandoffScatter, dominantRayShear]} at {@code (screenX, screenY)}.
     */
    static float[] evalTrainWindowMoonlightFull(float screenX, float screenY, int screenW, int screenH,
                                                float cyclePhase, float bogieVerticalSway, float lampPitch) {
        float sw = Math.max(160.0f, screenW);
        float sh = Math.max(120.0f, screenH);
        float ny = screenY / sh;
        float ax = (screenX - sw * 0.5f) / sh;

        float pitch = (lampPitch > 0.5f) ? lampPitch : computeTrainLampPitch(screenW, screenH);
        float phase = cyclePhase - (float) Math.floor(cyclePhase);

        float clampedNy = Mth.clamp(ny, -0.15f, 1.25f);
        float depthFromWall = WALL_BASE_DEPTH + WALL_DEPTH_SLOPE * clampedNy;
        float perspScale = PERSP_BASE + PERSP_SLOPE * clampedNy;
        float clampedNy01 = Mth.clamp(ny, 0.0f, 1.0f);
        float distAtten = 1.08f - 0.17f * clampedNy01;

        float directPane = 0.0f;
        float scatterGlow = 0.0f;
        float weightedShear = 0.0f;
        float shearWeightSum = 0.0f;

        for (int k = -1; k <= 1; k++) {
            float s = (phase - 0.5f + k) * pitch;
            float absS = Math.abs(s);
            float supportEnv = 1.0f - smoothstep(0.58f * pitch, 1.40f * pitch, absS);
            if (supportEnv <= 0.0005f) {
                continue;
            }

            float rayCenterAx = WALL_PIVOT_AX - s * depthFromWall;
            float wlx = (ax - rayCenterAx) / perspScale;

            float s2 = Math.min(s * s, 2.4f);
            float wyCenter = 0.472f + 0.040f * s2 + bogieVerticalSway;
            float wyScale = 0.765f + 0.052f * s2;
            float wly = (ny - wyCenter) / wyScale;

            float cornerR = (wly < 0.0f) ? 0.104f : 0.034f;
            float dOuter = sdfBox2D(wlx, wly, WIN_HALF_W, WIN_HALF_H, cornerR);

            float jambShift = Mth.clamp(s * JAMB_THICKNESS, -0.215f, 0.215f);
            float dInner = sdfBox2D(wlx - jambShift, wly - 0.012f * s2, WIN_HALF_W, WIN_HALF_H, cornerR);
            float dFrame = Math.max(dOuter, dInner);

            float invDist = 1.0f / (float) Math.pow(1.0 + 0.38 * s2, 0.82);
            float lampPower = invDist * supportEnv;

            float nearHalo = (1.0f - smoothstep(-0.04f, 0.68f, dFrame)) * lampPower;
            float dxNorm = (ax - rayCenterAx) / (1.08f * perspScale);
            float dyNorm = (ny - 0.48f) / 0.84f;
            float wideWash = (float) Math.exp(-(dxNorm * dxNorm + 0.36f * dyNorm * dyNorm)) * 0.54f * lampPower;
            float lampScatter = Mth.clamp(Math.max(nearHalo * 0.92f, wideWash + nearHalo * 0.28f), 0.0f, 1.0f);
            scatterGlow = Mth.clamp(scatterGlow + lampScatter - scatterGlow * lampScatter * 0.32f, 0.0f, 1.0f);

            float penOut = (0.016f + 0.013f * clampedNy01) * (1.0f + 0.25f * s2);
            float penIn = 0.014f + 0.008f * clampedNy01;
            float outerMask = 1.0f - smoothstep(-penIn, penOut, dFrame);

            float localWeight = lampScatter + outerMask * 1.6f + 0.001f * supportEnv;
            weightedShear += (-s) * localWeight;
            shearWeightSum += localWeight;

            if (outerMask > 0.001f) {
                float sashShift = jambShift * 0.52f;
                float mullionBlur = 0.011f + 0.006f * clampedNy01 + 0.003f * absS;
                float vMullion = smoothstep(0.010f, 0.010f + mullionBlur, Math.abs(wlx - sashShift));
                float hTransom = smoothstep(0.009f, 0.009f + mullionBlur * 0.92f, Math.abs(wly + 0.145f - 0.006f * s2));
                float rimD = (dFrame + 0.022f) / 0.016f;
                float bevelGlint = 1.0f + 0.08f * Math.min(absS, 1.2f) * (float) Math.exp(-rimD * rimD);

                float pane = outerMask * vMullion * hTransom * bevelGlint * distAtten * lampPower;
                directPane = Math.max(directPane, pane);
            }
        }

        float domShear = (shearWeightSum > 0.0001f) ? (weightedShear / shearWeightSum) : 0.0f;
        return new float[]{
                Mth.clamp(directPane, 0.0f, 1.15f),
                Mth.clamp(scatterGlow, 0.0f, 1.0f),
                Mth.clamp(domShear, -1.35f, 1.35f)
        };
    }

    static float smoothstepPublic(float edge0, float edge1, float x) {
        return smoothstep(edge0, edge1, x);
    }

    private static float sdfBox2D(float px, float py, float hx, float hy, float r) {
        float qx = Math.abs(px) - hx + r;
        float qy = Math.abs(py) - hy + r;
        float outX = Math.max(qx, 0.0f);
        float outY = Math.max(qy, 0.0f);
        float outside = Mth.sqrt(outX * outX + outY * outY);
        float inside = Math.min(Math.max(qx, qy), 0.0f);
        return outside + inside - r;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(1e-5f, edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    /** Screen-space X of the lamp's turned-brass base rightmost rim (for non-overlap clearance verification). */
    static float baseOuterRightScreenX(int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        float effLamp = effectiveLampScale(screenW, screenH);
        return (BASE_DESK_X + deskShiftX(screenW, screenH) + BASE_OUTER_RADIUS) * effLamp * scale;
    }

    /** Screen-space Y of the lamp's turned-brass base bottommost rim. */
    static float baseOuterBottomScreenY(int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        float effLamp = effectiveLampScale(screenW, screenH);
        float deskY = BASE_DESK_Y + deskShiftY(screenW, screenH);
        float cyDesign = (deskY * VIEW_SIN - 6.0f * VIEW_COS) * effLamp;
        float ryDesign = BASE_OUTER_RADIUS * VIEW_SIN * effLamp;
        return (cyDesign + ryDesign) * scale;
    }

    /** Hit-tests the top-left brass lamp base & switch in GUI coordinates. */
    boolean hitTest(double mx, double my, int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        if (scale <= 0.01f) return false;
        float effScale = scale * effectiveLampScale(screenW, screenH);
        double cx = (BASE_DESK_X + deskShiftX(screenW, screenH)) * effScale + fgShiftPxX;
        double cy = ((BASE_DESK_Y + deskShiftY(screenW, screenH)) * VIEW_SIN - 8.0f * VIEW_COS) * effScale + fgShiftPxY;
        double rx = 124.0 * effScale;
        double ry = 104.0 * effScale;
        double dx = mx - cx;
        double dy = my - cy;
        return (dx * dx) / Math.max(1.0, rx * rx) + (dy * dy) / Math.max(1.0, ry * ry) <= 1.0;
    }

    boolean onMouseClicked(double mx, double my, int screenW, int screenH) {
        if (!hitTest(mx, my, screenW, screenH)) return false;
        lampOn = !lampOn;
        if (!lampOn) {
            surgePulse = 0.0f;
        }
        switchImpulse = 1.0f;
        shadeSpringVel += lampOn ? 0.34f : -0.28f;
        ArchiveSounds.toggle();
        return true;
    }

    void setLampOn(boolean on, boolean immediate) {
        this.lampOn = on;
        if (!on) {
            this.surgePulse = 0.0f;
        }
        if (immediate) {
            this.lampPower = on ? 1.0f : 0.0f;
            this.switchImpulse = 0.0f;
            this.switchPress = on ? 0.32f : 0.0f;
            this.filamentLevel = on ? 1.06f : 0.0f;
        } else {
            this.switchImpulse = 1.0f;
        }
    }

    boolean isLampOn() {
        return lampOn;
    }

    float lampPower() {
        return lampPower;
    }

    float darknessFactor() {
        return computeDarknessFactor(lampPower);
    }

    float fluorescenceStrength() {
        return computeFluorescenceStrength(lampPower);
    }

    float lampScreenX() {
        return lastLampScreenX;
    }

    float lampScreenY() {
        return lastLampScreenY;
    }

    float lampScreenZ() {
        return lastLampScreenZ;
    }

    float filamentIntensity() {
        return filamentLevel;
    }

    float lampWarmth() {
        return Mth.lerp(lampPower, 0.84f, 1.02f);
    }

    float beamDirX() {
        return beamDirX;
    }

    float beamDirY() {
        return beamDirY;
    }

    float beamDirZ() {
        return beamDirZ;
    }

    void step(int screenW, int screenH, int mouseX, int mouseY, float dt,
              float openProgress, boolean animated) {
        step(screenW, screenH, mouseX, mouseY, dt, 0.0f, openProgress, animated);
    }

    void step(int screenW, int screenH, int mouseX, int mouseY, float dt, float timeSec,
              float openProgress, boolean animated) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        Vector3f pivotGui = computePivotGui(screenW, screenH, scale);
        Vector3f targetDir = solveTargetBeamDir(pivotGui.x, pivotGui.y, mouseX, mouseY, screenW, screenH);

        float targetAz = Mth.clamp((float) Mth.atan2(targetDir.y, targetDir.x), MIN_AZIMUTH_RAD, MAX_AZIMUTH_RAD);
        float targetElev = Mth.clamp(targetDir.z, MIN_ELEV_Z, MAX_ELEV_Z);

        if (!animated) {
            lampPower = lampOn ? 1.0f : 0.0f;
            switchImpulse = 0.0f;
            switchPress = lampOn ? 0.32f : 0.0f;
            shadeSpringAngle = 0.0f;
            shadeSpringVel = 0.0f;
            surgePulse = 0.0f;
            parallaxX = 0.0f;
            parallaxY = 0.0f;
            fgShiftPxX = 0.0f;
            fgShiftPxY = 0.0f;
            azAxis.reset(targetAz);
            elevAxis.reset(targetElev);
            beamInitialized = true;
            filamentLevel = lampOn ? 1.06f : 0.0f;
        } else {
            float clampedDt = Mth.clamp(dt, 0.001f, 0.05f);
            float targetPower = lampOn ? 1.0f : 0.0f;
            lampPower = DecoArt.approach(lampPower, targetPower, clampedDt, lampOn ? 15.5f : 12.5f);
            if (Math.abs(targetPower - lampPower) < 0.004f) {
                lampPower = targetPower;
            }

            switchImpulse = Math.max(0.0f, switchImpulse - clampedDt * 5.2f);
            float targetPress = (lampOn ? 0.32f : 0.0f) + (float) Math.sin(switchImpulse * Math.PI) * 0.68f;
            switchPress = DecoArt.approach(switchPress, targetPress, clampedDt, 26.0f);

            float stiffness = 78.0f;
            float damping = 12.5f;
            float accel = -stiffness * shadeSpringAngle - damping * shadeSpringVel;
            shadeSpringVel += accel * clampedDt;
            shadeSpringAngle = Mth.clamp(shadeSpringAngle + shadeSpringVel * clampedDt, -0.14f, 0.14f);

            surgePulse = lampOn ? Math.max(0.0f, surgePulse - clampedDt * 3.6f) : 0.0f;
            float surgeWave = (float) Math.sin(surgePulse * Math.PI);
            filamentLevel = computeFilamentIgnition(openProgress, lampPower, surgeWave);

            float safeMx = mouseX < -999 ? screenW * 0.5f : mouseX;
            float safeMy = mouseY < -999 ? screenH * 0.5f : mouseY;
            float nx = screenW > 0 ? Mth.clamp((safeMx / (float) screenW) * 2.0f - 1.0f, -1.0f, 1.0f) : 0.0f;
            float ny = screenH > 0 ? Mth.clamp((safeMy / (float) screenH) * 2.0f - 1.0f, -1.0f, 1.0f) : 0.0f;
            parallaxX = DecoArt.approach(parallaxX, nx, clampedDt, 2.6f);
            parallaxY = DecoArt.approach(parallaxY, ny, clampedDt, 2.6f);
            float parMul = isCompactViewport(screenW, screenH) ? 0.45f : 1.0f;
            fgShiftPxX = -parallaxX * 2.2f * parMul;
            fgShiftPxY = -parallaxY * 1.8f * parMul;

            if (!beamInitialized) {
                azAxis.reset(targetAz);
                elevAxis.reset(targetElev);
                beamInitialized = true;
            } else {
                azAxis.step(targetAz, clampedDt);
                elevAxis.step(targetElev, clampedDt);
            }
        }

        float curAz = Mth.clamp(azAxis.pos, MIN_AZIMUTH_RAD, MAX_AZIMUTH_RAD);
        float curElev = Mth.clamp(elevAxis.pos, MIN_ELEV_Z, MAX_ELEV_Z);
        float curHoriz = Mth.sqrt(Math.max(0.01f, 1.0f - curElev * curElev));
        beamDirX = Mth.cos(curAz) * curHoriz;
        beamDirY = Mth.sin(curAz) * curHoriz;
        beamDirZ = curElev;

        Vector3f mouth = computeShadeMouthGui(screenW, screenH, scale);
        lastLampScreenX = mouth.x;
        lastLampScreenY = mouth.y;
        lastLampScreenZ = mouth.z;

        float b2dLen = Mth.sqrt(beamDirX * beamDirX + beamDirY * beamDirY);
        float normBx = b2dLen > 1e-4f ? (beamDirX / b2dLen) : 0.84f;
        float normBy = b2dLen > 1e-4f ? (beamDirY / b2dLen) : 0.54f;
        float safeScale = Math.max(0.05f, scale);
        float effLamp = effectiveLampScale(screenW, screenH);
        float baseCenterDesignX = (BASE_DESK_X + deskShiftX(screenW, screenH)) * effLamp + fgShiftPxX / safeScale;
        float baseCenterDesignY = ((BASE_DESK_Y + deskShiftY(screenW, screenH)) * VIEW_SIN - 6.0f * VIEW_COS) * effLamp
                + fgShiftPxY / safeScale;
        float[] moonWin = computeTrainMoonlightState(
                timeSec, screenW, screenH, !animated || ArchiveMaterial.isLightweightMode());
        ArchiveMaterial.updateLampState(
                lastLampScreenX, lastLampScreenY, filamentLevel, lampWarmth(),
                normBx, normBy, baseCenterDesignX, baseCenterDesignY,
                darknessFactor(), fluorescenceStrength(),
                moonWin[0], moonWin[1], moonWin[2]);
    }

    private Vector3f computePivotGui(int screenW, int screenH, float scale) {
        Matrix4f m = buildDeskRootMatrix(screenW, screenH, scale, new Matrix4f());
        Vector3f v = new Vector3f(PIVOT_X, PIVOT_Y, PIVOT_H);
        m.transformPosition(v);
        return v;
    }

    private Vector3f computeShadeMouthGui(int screenW, int screenH, float scale) {
        Matrix4f m = buildShadeMatrix(screenW, screenH, scale, new Matrix4f());
        Vector3f v = new Vector3f(0.0f, 0.0f, -96.0f);
        m.transformPosition(v);
        return v;
    }

    private Matrix4f buildDeskRootMatrix(int screenW, int screenH, float scale, Matrix4f dest) {
        float eff = scale * effectiveLampScale(screenW, screenH);
        return dest.identity()
                .translate(fgShiftPxX, fgShiftPxY, 0.0f)
                .scale(eff, eff, eff)
                .mul(deskViewMat)
                .translate(deskShiftX(screenW, screenH), deskShiftY(screenW, screenH), 0.0f);
    }

    private Matrix4f buildShadeMatrix(int screenW, int screenH, float scale, Matrix4f dest) {
        Vector3f pivotGui = computePivotGui(screenW, screenH, scale);
        float eff = scale * effectiveLampScale(screenW, screenH);

        float fx = beamDirX;
        float fy = beamDirY + shadeSpringAngle * 0.35f;
        float fz = beamDirZ - shadeSpringAngle * 0.45f;
        float fLen = Math.max(1e-4f, Mth.sqrt(fx * fx + fy * fy + fz * fz));
        float bx = -fx / fLen;
        float by = -fy / fLen;
        float bz = -fz / fLen;

        float uxRef = 0.0f, uyRef = -0.32f, uzRef = 0.947f;
        float rx = uyRef * bz - uzRef * by;
        float ry = uzRef * bx - uxRef * bz;
        float rz = uxRef * by - uyRef * bx;
        float rLen = Math.max(1e-4f, Mth.sqrt(rx * rx + ry * ry + rz * rz));
        rx /= rLen;
        ry /= rLen;
        rz /= rLen;

        float ux = by * rz - bz * ry;
        float uy = bz * rx - bx * rz;
        float uz = bx * ry - by * rx;

        return dest.set(
                rx * eff, ry * eff, rz * eff, 0.0f,
                ux * eff, uy * eff, uz * eff, 0.0f,
                bx * eff, by * eff, bz * eff, 0.0f,
                pivotGui.x, pivotGui.y, pivotGui.z, 1.0f
        );
    }

    void draw(GuiGraphics g, int screenW, int screenH, int mouseX, int mouseY, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        if (shader == null || scale <= 0.001f || alpha <= 0.004f) return;
        ensureMeshesBuilt();

        boolean hovered = hitTest(mouseX, mouseY, screenW, screenH);
        float hoverBoost = hovered ? 0.35f : 0.0f;

        if (alpha > 0.02f) {
            float eff = scale * effectiveLampScale(screenW, screenH);
            float bcx = (BASE_DESK_X + deskShiftX(screenW, screenH)) * eff + fgShiftPxX;
            float bcy = ((BASE_DESK_Y + deskShiftY(screenW, screenH)) * VIEW_SIN - 4.0f * VIEW_COS) * eff + fgShiftPxY;
            GuiGeo baseSh = GuiGeo.begin(g);
            baseSh.disc(bcx + 3.0f * eff, bcy + 4.5f * eff, 126.0f * eff, 99.0f * eff,
                    DecoArt.a(0xFF030100, 0.52f * alpha), DecoArt.a(0xFF030100, 0.0f));
            baseSh.disc(bcx + 22.0f * eff, bcy + 18.0f * eff, 162.0f * eff, 128.0f * eff,
                    DecoArt.a(0xFF050201, 0.30f * alpha), DecoArt.a(0xFF050201, 0.0f));
            baseSh.end();

            float b2Len = Math.max(0.01f, Mth.sqrt(beamDirX * beamDirX + beamDirY * beamDirY));
            float bx = beamDirX / b2Len;
            float by = beamDirY / b2Len;
            GuiGeo glow = GuiGeo.glow(g);
            float clampedFil = Mth.clamp(filamentLevel, 0.0f, 1.35f);
            int coreAlpha = Math.round(16.0f * clampedFil * alpha);
            int coneAlpha = Math.round(7.0f * clampedFil * alpha);
            glow.softGlow(lastLampScreenX + bx * 16.0f * scale, lastLampScreenY + by * 16.0f * scale,
                    185.0f * scale, 155.0f * scale, 0xFFFFCA7E, coreAlpha);
            glow.softGlow(lastLampScreenX + bx * 155.0f * scale, lastLampScreenY + by * 155.0f * scale,
                    560.0f * scale, 440.0f * scale, 0xFFFFB966, coneAlpha);
            glow.end();
        }

        boolean managed = ArchiveHardware3D.isFrameDepthManaged();
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        if (!managed) {
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
        RenderSystem.disableCull();
        try {
            Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose());
            Matrix4f proj = RenderSystem.getProjectionMatrix();

            float depthBase = managed ? ArchiveHardware3D.allocateDepthBand(180.0f) : 170.0f;
            shader.safeGetUniform("LampLight").set(lastLampScreenX, lastLampScreenY, lastLampScreenZ, filamentLevel);
            shader.safeGetUniform("ViewState").set((float) mouseX, (float) mouseY, lampWarmth(), hoverBoost);
            shader.safeGetUniform("DepthBase").set(depthBase);
            shader.safeGetUniform("Opacity").set(alpha);
            float dark = darknessFactor();
            if (dark > 0.001f) {
                float[] moon = ArchiveMaterial.evalMoonlightFullScreen(lastLampScreenX, lastLampScreenY);
                shader.safeGetUniform("NightMoon").set(moon[0], moon[1], moon[2], dark);
            } else {
                shader.safeGetUniform("NightMoon").set(0.0f, 0.0f, 0.0f, 0.0f);
            }

            buildDeskRootMatrix(screenW, screenH, scale, partMat);
            drawPart(baseMesh, mv, proj, shader, partMat);

            float swX = BASE_DESK_X + SWITCH_RAD * Mth.cos(SWITCH_ANG);
            float swY = BASE_DESK_Y + SWITCH_RAD * Mth.sin(SWITCH_ANG);
            float swH = 22.0f - switchPress * 5.4f;
            buildDeskRootMatrix(screenW, screenH, scale, partMat).translate(swX, swY, swH);
            drawPart(switchMesh, mv, proj, shader, partMat);

            buildDeskRootMatrix(screenW, screenH, scale, partMat);
            drawPart(stemMesh, mv, proj, shader, partMat);

            buildShadeMatrix(screenW, screenH, scale, partMat);
            drawPart(shadeMesh, mv, proj, shader, partMat);
        } finally {
            VertexBuffer.unbind();
            if (!managed) {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            }
            RenderSystem.disableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void drawPart(VertexBuffer vbo, Matrix4f mv, Matrix4f proj, ShaderInstance shader, Matrix4f part) {
        if (vbo == null) return;
        var u = shader.safeGetUniform("PartMat");
        u.set(part);
        vbo.bind();
        vbo.drawWithShader(mv, proj, shader);
    }

    private void ensureMeshesBuilt() {
        if (baseMesh == null) {
            baseMesh = buildBaseAndEscutcheon();
        }
        if (switchMesh == null) {
            switchMesh = buildSingleLathe(PLUNGER_PROFILE, 0.0f, 0.0f, 0.0f, true,
                    MAT_SPUN_BRASS, 0.94f, 0.10f, 0.55f);
        }
        if (stemMesh == null) {
            stemMesh = buildStemAndJoint();
        }
        if (shadeMesh == null) {
            shadeMesh = buildBellShadeAndBulb();
        }
    }

    private static VertexBuffer buildBaseAndEscutcheon() {
        int estQuads = ((BASE_PROFILE.length / 2) + (ESCUTCHEON_PROFILE.length / 2) + 4) * SIDES;
        return uploadMesh(estQuads, buf -> {
            emitLatheZ(buf, BASE_PROFILE, BASE_DESK_X, BASE_DESK_Y, 0.0f, 1.0f,
                    MAT_SPUN_BRASS, 0.86f, 0.24f, 0.85f);
            float swX = BASE_DESK_X + SWITCH_RAD * Mth.cos(SWITCH_ANG);
            float swY = BASE_DESK_Y + SWITCH_RAD * Mth.sin(SWITCH_ANG);
            emitLatheZ(buf, ESCUTCHEON_PROFILE, swX, swY, 19.8f, 1.0f,
                    MAT_SPUN_BRASS, 0.80f, 0.48f, 0.75f);
        });
    }

    private static VertexBuffer buildStemAndJoint() {
        int curvedSteps = 22;
        int estQuads = ((STEM_PROFILE.length / 2) + curvedSteps + 16) * SIDES;
        return uploadMesh(estQuads, buf -> {
            emitLatheZ(buf, STEM_PROFILE, BASE_DESK_X, BASE_DESK_Y, 0.0f, 1.0f,
                    MAT_SPUN_BRASS, 0.82f, 0.22f, 0.80f);
            Vector3f p0 = new Vector3f(BASE_DESK_X, BASE_DESK_Y, 116.0f);
            Vector3f p1 = new Vector3f((BASE_DESK_X + PIVOT_X) * 0.5f - 2.0f, (BASE_DESK_Y + PIVOT_Y) * 0.5f + 2.0f, PIVOT_H + 5.0f);
            Vector3f p2 = new Vector3f(PIVOT_X, PIVOT_Y, PIVOT_H);
            emitCurvedTube(buf, p0, p1, p2, 8.5f, curvedSteps, 36, 0.86f, 0.24f);
            emitSphere(buf, PIVOT_X, PIVOT_Y, PIVOT_H, 13.5f, 18, 36, MAT_SPUN_BRASS, 0.92f, 0.16f, 0.65f);
        });
    }

    private static VertexBuffer buildBellShadeAndBulb() {
        int estQuads = ((SHADE_OUTER.length / 2) + (SHADE_INNER.length / 2) + (BULB_PROFILE.length / 2) + 8) * SIDES;
        return uploadMesh(estQuads, buf -> {
            emitLatheAlongNegZ(buf, SHADE_OUTER, 1.0f, MAT_SPUN_BRASS, 0.90f, 0.18f, 0.92f);
            emitLatheAlongNegZ(buf, SHADE_INNER, -1.0f, MAT_INNER_REFLECTOR, 0.70f, 0.10f, 0.40f);
            emitLatheAlongNegZ(buf, BULB_PROFILE, 1.0f, MAT_TUNGSTEN_BULB, 1.0f, 0.0f, 0.0f);
        });
    }

    private static VertexBuffer buildSingleLathe(float[] profile, float cx, float cy, float cz, boolean outward,
                                                 int matType, float polish, float patina, float brush) {
        int estQuads = (profile.length / 2 + 2) * SIDES;
        return uploadMesh(estQuads, buf ->
                emitLatheZ(buf, profile, cx, cy, cz, outward ? 1.0f : -1.0f, matType, polish, patina, brush));
    }

    @FunctionalInterface
    interface MeshWriter {
        void write(BufferBuilder buf);
    }

    static VertexBuffer uploadMesh(int estimatedQuads, MeshWriter writer) {
        VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
        int byteCap = Math.max(1024, estimatedQuads * 4 * DefaultVertexFormat.BLOCK.getVertexSize());
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(byteCap)) {
            BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            writer.write(buf);
            try (MeshData data = buf.buildOrThrow()) {
                gpu.bind();
                gpu.upload(data);
            }
            return gpu;
        } catch (RuntimeException | Error e) {
            gpu.close();
            throw e;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static void emitLatheZ(BufferBuilder buf, float[] profile, float cx, float cy, float cz,
                                   float normalSign, int matType, float polish, float patina, float brush) {
        int rings = profile.length / 2;
        float[] nrs = new float[rings];
        float[] nhs = new float[rings];
        int[] aos = new int[rings];

        for (int i = 0; i < rings; i++) {
            int p0 = Math.max(0, i - 1);
            int p1 = Math.min(rings - 1, i + 1);
            float dr0 = profile[i * 2] - profile[p0 * 2];
            float dh0 = profile[i * 2 + 1] - profile[p0 * 2 + 1];
            float dr1 = profile[p1 * 2] - profile[i * 2];
            float dh1 = profile[p1 * 2 + 1] - profile[i * 2 + 1];
            float l0 = Math.max(0.0001f, Mth.sqrt(dr0 * dr0 + dh0 * dh0));
            float l1 = Math.max(0.0001f, Mth.sqrt(dr1 * dr1 + dh1 * dh1));
            float nr = (dh0 / l0 + dh1 / l1) * normalSign;
            float nh = (-dr0 / l0 - dr1 / l1) * normalSign;
            float nl = Math.max(0.0001f, Mth.sqrt(nr * nr + nh * nh));
            nrs[i] = nr / nl;
            nhs[i] = nh / nl;

            float prevR = profile[p0 * 2];
            float curR = profile[i * 2];
            float nextR = profile[p1 * 2];
            float concavity = Math.max(0.0f, (prevR + nextR) * 0.5f - curR);
            float ao = Mth.clamp(1.0f - concavity * 0.085f, 0.36f, 1.0f);
            aos[i] = Math.round(ao * 255.0f);
        }

        int rCol = Math.round(Mth.clamp(polish, 0.0f, 1.0f) * 255.0f);
        int gCol = Math.round(Mth.clamp(patina, 0.0f, 1.0f) * 255.0f);
        int bCol = Math.round(Mth.clamp(brush, 0.0f, 1.0f) * 255.0f);

        for (int i = 1; i < rings; i++) {
            float r0 = profile[(i - 1) * 2], h0 = profile[(i - 1) * 2 + 1];
            float r1 = profile[i * 2], h1 = profile[i * 2 + 1];
            if (r0 < 0.001f && r1 < 0.001f) continue;
            float nr0 = nrs[i - 1], nh0 = nhs[i - 1];
            float nr1 = nrs[i], nh1 = nhs[i];
            int ao0 = aos[i - 1], ao1 = aos[i];

            for (int j = 0; j < SIDES; j++) {
                float u0 = j / (float) SIDES;
                float u1 = (j + 1) / (float) SIDES;
                float a0 = u0 * Mth.TWO_PI;
                float a1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                putV(buf, cx + r0 * c0, cy + r0 * s0, cz + h0, rCol, gCol, bCol, 255, u0, h0, matType, ao0, nr0 * c0, nr0 * s0, nh0);
                putV(buf, cx + r0 * c1, cy + r0 * s1, cz + h0, rCol, gCol, bCol, 255, u1, h0, matType, ao0, nr0 * c1, nr0 * s1, nh0);
                putV(buf, cx + r1 * c1, cy + r1 * s1, cz + h1, rCol, gCol, bCol, 255, u1, h1, matType, ao1, nr1 * c1, nr1 * s1, nh1);
                putV(buf, cx + r1 * c0, cy + r1 * s0, cz + h1, rCol, gCol, bCol, 255, u0, h1, matType, ao1, nr1 * c0, nr1 * s0, nh1);
            }
        }
    }

    private static void emitLatheAlongNegZ(BufferBuilder buf, float[] profile, float normalSign,
                                           int matType, float polish, float patina, float brush) {
        float[] flipped = new float[profile.length];
        for (int i = 0; i < profile.length; i += 2) {
            flipped[i] = profile[i];
            flipped[i + 1] = -profile[i + 1];
        }
        emitLatheZ(buf, flipped, 0.0f, 0.0f, 0.0f, -normalSign, matType, polish, patina, brush);
    }

    private static void emitCurvedTube(BufferBuilder buf, Vector3f p0, Vector3f p1, Vector3f p2,
                                       float radius, int steps, int radialSides, float polish, float patina) {
        int rCol = Math.round(polish * 255.0f);
        int gCol = Math.round(patina * 255.0f);
        int bCol = 200;
        Vector3f prevCenter = new Vector3f();
        Vector3f curCenter = new Vector3f();
        Vector3f tangent = new Vector3f();
        Vector3f n1 = new Vector3f();
        Vector3f n2 = new Vector3f();
        Vector3f prevN1 = new Vector3f();
        Vector3f prevN2 = new Vector3f();

        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            evalBezier(p0, p1, p2, t, curCenter);
            evalBezierTangent(p0, p1, p2, t, tangent);
            Vector3f ref = Math.abs(tangent.x) < 0.8f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
            tangent.cross(ref, n1).normalize();
            tangent.cross(n1, n2).normalize();

            if (i > 0) {
                float v0 = (i - 1) * 4.0f;
                float v1 = i * 4.0f;
                for (int j = 0; j < radialSides; j++) {
                    float u0 = j / (float) radialSides;
                    float u1 = (j + 1) / (float) radialSides;
                    float a0 = u0 * Mth.TWO_PI;
                    float a1 = u1 * Mth.TWO_PI;
                    float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                    float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                    float pnx0 = prevN1.x * c0 + prevN2.x * s0;
                    float pny0 = prevN1.y * c0 + prevN2.y * s0;
                    float pnz0 = prevN1.z * c0 + prevN2.z * s0;
                    float pnx1 = prevN1.x * c1 + prevN2.x * s1;
                    float pny1 = prevN1.y * c1 + prevN2.y * s1;
                    float pnz1 = prevN1.z * c1 + prevN2.z * s1;

                    float cnx0 = n1.x * c0 + n2.x * s0;
                    float cny0 = n1.y * c0 + n2.y * s0;
                    float cnz0 = n1.z * c0 + n2.z * s0;
                    float cnx1 = n1.x * c1 + n2.x * s1;
                    float cny1 = n1.y * c1 + n2.y * s1;
                    float cnz1 = n1.z * c1 + n2.z * s1;

                    putV(buf, prevCenter.x + pnx0 * radius, prevCenter.y + pny0 * radius, prevCenter.z + pnz0 * radius,
                            rCol, gCol, bCol, 255, u0, v0, MAT_SPUN_BRASS, 235, pnx0, pny0, pnz0);
                    putV(buf, prevCenter.x + pnx1 * radius, prevCenter.y + pny1 * radius, prevCenter.z + pnz1 * radius,
                            rCol, gCol, bCol, 255, u1, v0, MAT_SPUN_BRASS, 235, pnx1, pny1, pnz1);
                    putV(buf, curCenter.x + cnx1 * radius, curCenter.y + cny1 * radius, curCenter.z + cnz1 * radius,
                            rCol, gCol, bCol, 255, u1, v1, MAT_SPUN_BRASS, 235, cnx1, cny1, cnz1);
                    putV(buf, curCenter.x + cnx0 * radius, curCenter.y + cny0 * radius, curCenter.z + cnz0 * radius,
                            rCol, gCol, bCol, 255, u0, v1, MAT_SPUN_BRASS, 235, cnx0, cny0, cnz0);
                }
            }
            prevCenter.set(curCenter);
            prevN1.set(n1);
            prevN2.set(n2);
        }
    }

    private static void emitSphere(BufferBuilder buf, float cx, float cy, float cz, float r,
                                   int stacks, int slices, int matType, float polish, float patina, float brush) {
        int rCol = Math.round(polish * 255.0f);
        int gCol = Math.round(patina * 255.0f);
        int bCol = Math.round(brush * 255.0f);
        for (int i = 0; i < stacks; i++) {
            float p0 = (i / (float) stacks - 0.5f) * Mth.PI;
            float p1 = ((i + 1) / (float) stacks - 0.5f) * Mth.PI;
            float cp0 = Mth.cos(p0), sp0 = Mth.sin(p0);
            float cp1 = Mth.cos(p1), sp1 = Mth.sin(p1);
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices;
                float u1 = (j + 1) / (float) slices;
                float t0 = u0 * Mth.TWO_PI;
                float t1 = u1 * Mth.TWO_PI;
                float ct0 = Mth.cos(t0), st0 = Mth.sin(t0);
                float ct1 = Mth.cos(t1), st1 = Mth.sin(t1);

                putV(buf, cx + r * cp0 * ct0, cy + r * cp0 * st0, cz + r * sp0,
                        rCol, gCol, bCol, 255, u0, sp0 * r, matType, 245, cp0 * ct0, cp0 * st0, sp0);
                putV(buf, cx + r * cp0 * ct1, cy + r * cp0 * st1, cz + r * sp0,
                        rCol, gCol, bCol, 255, u1, sp0 * r, matType, 245, cp0 * ct1, cp0 * st1, sp0);
                putV(buf, cx + r * cp1 * ct1, cy + r * cp1 * st1, cz + r * sp1,
                        rCol, gCol, bCol, 255, u1, sp1 * r, matType, 245, cp1 * ct1, cp1 * st1, sp1);
                putV(buf, cx + r * cp1 * ct0, cy + r * cp1 * st0, cz + r * sp1,
                        rCol, gCol, bCol, 255, u0, sp1 * r, matType, 245, cp1 * ct0, cp1 * st0, sp1);
            }
        }
    }

    private static void evalBezier(Vector3f p0, Vector3f p1, Vector3f p2, float t, Vector3f out) {
        float u = 1.0f - t;
        out.set(
                u * u * p0.x + 2.0f * u * t * p1.x + t * t * p2.x,
                u * u * p0.y + 2.0f * u * t * p1.y + t * t * p2.y,
                u * u * p0.z + 2.0f * u * t * p1.z + t * t * p2.z
        );
    }

    private static void evalBezierTangent(Vector3f p0, Vector3f p1, Vector3f p2, float t, Vector3f out) {
        float u = 1.0f - t;
        out.set(
                2.0f * u * (p1.x - p0.x) + 2.0f * t * (p2.x - p1.x),
                2.0f * u * (p1.y - p0.y) + 2.0f * t * (p2.y - p1.y),
                2.0f * u * (p1.z - p0.z) + 2.0f * t * (p2.z - p1.z)
        ).normalize();
    }

    static void putV(BufferBuilder buf, float x, float y, float z,
                     int r, int g, int b, int a,
                     float u, float v, int matType, int ao8,
                     float nx, float ny, float nz) {
        buf.addVertex(x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setUv2(matType, ao8)
                .setNormal(nx, ny, nz);
    }

    @Override
    public void close() {
        if (baseMesh != null) {
            baseMesh.close();
            baseMesh = null;
        }
        if (switchMesh != null) {
            switchMesh.close();
            switchMesh = null;
        }
        if (stemMesh != null) {
            stemMesh.close();
            stemMesh = null;
        }
        if (shadeMesh != null) {
            shadeMesh.close();
            shadeMesh = null;
        }
    }
}
