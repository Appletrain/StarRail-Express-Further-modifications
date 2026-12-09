package com.habitrain.core.client.gui;

import com.mojang.blaze3d.platform.GlStateManager;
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
 *
 * <p>Parts are built as true 3D meshes ({@link DefaultVertexFormat#BLOCK}) and animated on the GPU via
 * per-part 3D transformation matrices ({@code PartMat}):</p>
 * <ol>
 *   <li>{@code baseMesh}: concentric turned brass foot, recessed patina moat, torus bead, switch escutcheon &amp; pedestal;</li>
 *   <li>{@code switchMesh}: depressible domed brass push-button plunger on the lower-right base apron;</li>
 *   <li>{@code stemMesh}: turned vertical column, machined V-grooves, gooseneck arm &amp; spherical swivel joint;</li>
 *   <li>{@code shadeMesh}: tilted double-walled spun-brass bell dome, 3D rolled toroidal rim, warm gilded inner reflector
 *       and glowing incandescent tungsten bulb.</li>
 * </ol>
 */
final class ArchiveLamp implements AutoCloseable {
    private static final int SIDES = 88;
    private static final float VIEW_SIN = 0.79f;
    private static final float VIEW_COS = (float) Math.sqrt(1.0 - VIEW_SIN * VIEW_SIN);

    static final float LAMP_SCALE = 0.85f;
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

    // Stepped concentric turned brass base with deep patinated lathe moats & crisp torus beads (radius, height)
    private static final float[] BASE_PROFILE = {
            0, 0, 114, 0, 119, 3.5f, 121, 9.0f, 119.5f, 15.5f, 116, 20.0f, 111.5f, 21.5f,
            107, 17.5f, 103, 10.0f, 98.5f, 8.5f, 94, 11.5f, 90.5f, 19.5f, 87, 25.5f,
            82.5f, 27.0f, 77.5f, 24.0f, 72, 20.5f, 65, 19.5f, 56, 21.0f, 48, 26.5f,
            41, 33.5f, 37, 40.5f, 34, 45.5f, 30, 47.0f, 27.5f, 49.5f,
            30.5f, 53.5f, 29, 57.5f, 24.5f, 60.5f, 20.5f, 62.0f, 0, 62.0f
    };

    // Fixed bevelled switch collar mounted on the base deck
    private static final float[] ESCUTCHEON_PROFILE = {
            0, 0, 15.0f, 0, 15.8f, 3.0f, 14.0f, 6.8f, 11.2f, 7.8f, 8.8f, 5.2f, 0, 5.2f
    };

    // Articulated depressible brass switch plunger
    private static final float[] PLUNGER_PROFILE = {
            0, 0, 8.4f, 0, 8.6f, 7.2f, 7.8f, 10.8f, 5.8f, 13.4f, 3.0f, 14.8f, 0, 15.2f
    };

    // Turned vertical pedestal stem up to the gooseneck & swivel ball
    private static final float[] STEM_PROFILE = {
            0, 58, 20, 58, 22, 61, 21, 65, 17, 68, 15, 72, 17, 76, 14.5f, 80,
            11.5f, 85, 11.0f, 102, 13.5f, 108, 15.5f, 113, 13.5f, 118, 0, 120
    };

    // Outer spun-brass bell lampshade (s = axial distance from crown along shade axis, r = radius)
    private static final float[] SHADE_OUTER = {
            0, 0, 14, 1.4f, 26, 5.2f, 36, 11.5f, 42, 18.0f, 41, 21.5f, 44, 25.5f,
            54, 36.0f, 67, 52.0f, 81, 70.0f, 94, 87.0f, 103, 100.0f,
            108.5f, 107.5f, 111.5f, 111.5f, 112.0f, 114.5f, 109.5f, 116.8f, 105.5f, 116.0f
    };

    // Inner warm gilded reflector cavity curling inside from the rolled lip back toward the socket
    private static final float[] SHADE_INNER = {
            105.5f, 116.0f, 102.5f, 113.0f, 96.0f, 103.0f, 85.0f, 87.0f,
            71.0f, 68.0f, 57.0f, 50.0f, 42.0f, 33.0f, 28.0f, 22.0f, 0, 20.0f
    };

    // Incandescent glass bulb inside the bell cavity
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

    // Live procedural animation state
    private boolean highBeamMode = false;
    private float switchPress = 0.0f;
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
    private float filamentLevel = 1.0f;
    private float surgePulse = 0.0f;
    private float lastLampScreenX = 82.0f;
    private float lastLampScreenY = 44.0f;
    private float lastLampScreenZ = 105.0f;

    ArchiveLamp() {
        // Orthogonal right-handed rotation mapping desk 3D (lx, ly, lh) -> screen-aligned 3D (X, Y, Z_out)
        deskViewMat.identity();
        deskViewMat.m11(VIEW_SIN);
        deskViewMat.m12(VIEW_COS);
        deskViewMat.m21(-VIEW_COS);
        deskViewMat.m22(VIEW_SIN);
    }

    /** Pure deterministic incandescent thermal ignition curve (for animation & headless unit tests). */
    static float computeFilamentIgnition(float openProgress, boolean highBeam, float surge01) {
        float p = Mth.clamp(openProgress, 0.0f, 1.0f);
        // Tungsten wire heats rapidly with a gentle thermal bloom before settling
        float warm = p * p * (3.0f - 2.0f * p);
        float bloom = (float) Math.sin(p * Math.PI) * 0.07f;
        float base = 0.22f + 0.78f * warm + bloom;
        if (highBeam) base *= 1.22f;
        return Mth.clamp(base + surge01 * 0.12f, 0.15f, 1.38f);
    }

    /** Triggered when opening the dossier screen so the switch & shade perform a subtle physical settle. */
    void onScreenOpened(boolean animated) {
        if (animated) {
            switchImpulse = 1.0f;
            shadeSpringAngle = -0.055f;
            shadeSpringVel = 0.22f;
        } else {
            switchImpulse = 0.0f;
            switchPress = 0.0f;
            shadeSpringAngle = 0.0f;
            shadeSpringVel = 0.0f;
        }
    }

    /** Triggered when switching roles/categories for a subtle 280ms sleeper-carriage dynamo shimmer. */
    void triggerCarriageShimmer() {
        surgePulse = 1.0f;
        shadeSpringVel += 0.09f;
    }

    /**
     * Sluggish 3rd-order S-curve tracker (1st-order target pre-filter feeding an overdamped
     * 2nd-order angular spring). Produces smooth ease-in acceleration from rest, languid mid-turn
     * glide, and zero-overshoot ease-out settle, while naturally rejecting brief cursor flicks.
     */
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

    /** Soft S-curve mapping in [-1, 1]: low sensitivity near resting center, smooth rolloff into angular stops. */
    static float applySoftResponseCurve(float signedUnit, float linearFloor) {
        float clamped = Mth.clamp(signedUnit, -1.0f, 1.0f);
        float mag = Math.abs(clamped);
        float smooth = mag * mag * (3.0f - 2.0f * mag);
        float shaped = linearFloor * mag + (1.0f - linearFloor) * smooth;
        return clamped < 0.0f ? -shaped : shaped;
    }

    /**
     * Pure deterministic, tightly clamped 3D unit target direction for the lamp ball-joint head.
     * Uses screen-normalized offsets around the reading center passed through a soft S-curve so the
     * lamp only subtly turns its head ([23 deg, 39 deg] azimuth, [-0.41, -0.32] elevation Z) without
     * locking onto the pointer or whipping near the top-left base.
     */
    static Vector3f solveTargetBeamDir(float pivotX, float pivotY, float mouseX, float mouseY, int screenW, int screenH) {
        float safeW = Math.max(160.0f, screenW);
        float safeH = Math.max(120.0f, screenH);
        float tx = mouseX < -999.0f ? safeW * 0.54f : Mth.clamp(mouseX, 0.0f, safeW);
        float ty = mouseY < -999.0f ? safeH * 0.50f : Mth.clamp(mouseY, 0.0f, safeH);

        float nx = Mth.clamp((tx / safeW - 0.54f) / 0.54f, -1.0f, 1.0f);
        float ny = Mth.clamp((ty / safeH - 0.50f) / 0.50f, -1.0f, 1.0f);

        // Gentle lateral bias perpendicular to the resting ~31 deg reading beam
        float lateral = Mth.clamp((-0.56f * nx + 0.82f * ny) * 0.78f, -1.0f, 1.0f);
        float curvedLateral = applySoftResponseCurve(lateral, 0.22f);
        float clampedAz = Mth.clamp(
                REST_AZIMUTH_RAD + curvedLateral * MAX_AZIMUTH_SWING_RAD,
                MIN_AZIMUTH_RAD, MAX_AZIMUTH_RAD);

        // Subtle elevation nod along the reading diagonal
        float along = Mth.clamp((0.62f * nx + 0.52f * ny) * 0.85f, -1.0f, 1.0f);
        float curvedAlong = applySoftResponseCurve(along, 0.28f);
        float elevZ = Mth.clamp(
                REST_ELEV_Z + curvedAlong * MAX_ELEV_SWING,
                MIN_ELEV_Z, MAX_ELEV_Z);

        float horiz = Mth.sqrt(Math.max(0.01f, 1.0f - elevZ * elevZ));
        return new Vector3f(Mth.cos(clampedAz) * horiz, Mth.sin(clampedAz) * horiz, elevZ).normalize();
    }

    /**
     * Pure deterministic evaluation of the softly scattered, wide-feathered incandescent reading light
     * + broad ambient diffuse pool (synchronized with {@code archive_material.fsh} and {@code archive_item.fsh}).
     */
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

    /**
     * Pure deterministic light-gating curve for atmospheric Tyndall dust motes:
     * {@code pow(beamField, 1.55) * smoothstep(0.08, 0.28, beamField)}.
     */
    static float computeDustLightGate(float beamField) {
        float b = Mth.clamp(beamField, 0.0f, 1.0f);
        float gate = smoothstep(0.08f, 0.28f, b);
        if (gate <= 0.0f) return 0.0f;
        return (float) Math.pow(b, 1.55) * gate;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(1e-5f, edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    /** Screen-space X of the lamp's turned-brass base rightmost rim (for non-overlap clearance verification). */
    static float baseOuterRightScreenX(int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        return (BASE_DESK_X + BASE_OUTER_RADIUS) * LAMP_SCALE * scale;
    }

    /** Screen-space Y of the lamp's turned-brass base bottommost rim. */
    static float baseOuterBottomScreenY(int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        float cyDesign = (BASE_DESK_Y * VIEW_SIN - 6.0f * VIEW_COS) * LAMP_SCALE;
        float ryDesign = BASE_OUTER_RADIUS * VIEW_SIN * LAMP_SCALE;
        return (cyDesign + ryDesign) * scale;
    }

    /** Hit-tests the top-left brass lamp base & switch in GUI coordinates. */
    boolean hitTest(double mx, double my, int screenW, int screenH) {
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        if (scale <= 0.01f) return false;
        float effScale = scale * LAMP_SCALE;
        double cx = BASE_DESK_X * effScale + fgShiftPxX;
        double cy = (BASE_DESK_Y * VIEW_SIN - 8.0f * VIEW_COS) * effScale + fgShiftPxY;
        double rx = 124.0 * effScale;
        double ry = 104.0 * effScale;
        double dx = mx - cx;
        double dy = my - cy;
        return (dx * dx) / Math.max(1.0, rx * rx) + (dy * dy) / Math.max(1.0, ry * ry) <= 1.0;
    }

    /** Handles an interactive click on the brass desk lamp (depresses switch plunger & toggles reading beam). */
    boolean onMouseClicked(double mx, double my, int screenW, int screenH) {
        if (!hitTest(mx, my, screenW, screenH)) return false;
        highBeamMode = !highBeamMode;
        switchImpulse = 1.0f;
        shadeSpringVel += highBeamMode ? 0.34f : -0.28f;
        ArchiveSounds.toggle();
        return true;
    }

    boolean isHighBeamMode() {
        return highBeamMode;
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
        return highBeamMode ? 1.05f : 0.98f;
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
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        Vector3f pivotGui = computePivotGui(scale);
        Vector3f targetDir = solveTargetBeamDir(pivotGui.x, pivotGui.y, mouseX, mouseY, screenW, screenH);

        float targetAz = Mth.clamp((float) Mth.atan2(targetDir.y, targetDir.x), MIN_AZIMUTH_RAD, MAX_AZIMUTH_RAD);
        float targetElev = Mth.clamp(targetDir.z, MIN_ELEV_Z, MAX_ELEV_Z);

        if (!animated) {
            switchImpulse = 0.0f;
            switchPress = highBeamMode ? 0.32f : 0.0f;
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
            filamentLevel = highBeamMode ? 1.22f : 1.0f;
        } else {
            float clampedDt = Mth.clamp(dt, 0.001f, 0.05f);
            switchImpulse = Math.max(0.0f, switchImpulse - clampedDt * 5.2f);
            float targetPress = (highBeamMode ? 0.32f : 0.0f) + (float) Math.sin(switchImpulse * Math.PI) * 0.68f;
            switchPress = DecoArt.approach(switchPress, targetPress, clampedDt, 26.0f);

            // Critically damped spring for the articulated brass bell shade
            float stiffness = 78.0f;
            float damping = 12.5f;
            float accel = -stiffness * shadeSpringAngle - damping * shadeSpringVel;
            shadeSpringVel += accel * clampedDt;
            shadeSpringAngle = Mth.clamp(shadeSpringAngle + shadeSpringVel * clampedDt, -0.14f, 0.14f);

            surgePulse = Math.max(0.0f, surgePulse - clampedDt * 3.6f);
            float surgeWave = (float) Math.sin(surgePulse * Math.PI);
            filamentLevel = computeFilamentIgnition(openProgress, highBeamMode, surgeWave);

            float safeMx = mouseX < -999 ? screenW * 0.5f : mouseX;
            float safeMy = mouseY < -999 ? screenH * 0.5f : mouseY;
            float nx = screenW > 0 ? Mth.clamp((safeMx / (float) screenW) * 2.0f - 1.0f, -1.0f, 1.0f) : 0.0f;
            float ny = screenH > 0 ? Mth.clamp((safeMy / (float) screenH) * 2.0f - 1.0f, -1.0f, 1.0f) : 0.0f;
            parallaxX = DecoArt.approach(parallaxX, nx, clampedDt, 2.6f);
            parallaxY = DecoArt.approach(parallaxY, ny, clampedDt, 2.6f);
            // Subtle, unhurried foreground reverse parallax
            fgShiftPxX = -parallaxX * 2.2f;
            fgShiftPxY = -parallaxY * 1.8f;

            if (!beamInitialized) {
                azAxis.reset(targetAz);
                elevAxis.reset(targetElev);
                beamInitialized = true;
            } else {
                // Sluggish 3rd-order S-curve tracking for heavy brass ball-joint inertia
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

        // Compute exact live 3D bulb mouth position & 2D desk beam axis in screen GUI coordinates
        Vector3f mouth = computeShadeMouthGui(scale);
        lastLampScreenX = mouth.x;
        lastLampScreenY = mouth.y;
        lastLampScreenZ = mouth.z;

        float b2dLen = Mth.sqrt(beamDirX * beamDirX + beamDirY * beamDirY);
        float normBx = b2dLen > 1e-4f ? (beamDirX / b2dLen) : 0.84f;
        float normBy = b2dLen > 1e-4f ? (beamDirY / b2dLen) : 0.54f;
        float safeScale = Math.max(0.05f, scale);
        float baseCenterDesignX = BASE_DESK_X * LAMP_SCALE + fgShiftPxX / safeScale;
        float baseCenterDesignY = (BASE_DESK_Y * VIEW_SIN - 6.0f * VIEW_COS) * LAMP_SCALE + fgShiftPxY / safeScale;
        ArchiveMaterial.updateLampState(
                lastLampScreenX, lastLampScreenY, filamentLevel, lampWarmth(),
                normBx, normBy, baseCenterDesignX, baseCenterDesignY);
    }

    private Vector3f computePivotGui(float scale) {
        Matrix4f m = buildDeskRootMatrix(scale, new Matrix4f());
        Vector3f v = new Vector3f(PIVOT_X, PIVOT_Y, PIVOT_H);
        m.transformPosition(v);
        return v;
    }

    private Vector3f computeShadeMouthGui(float scale) {
        Matrix4f m = buildShadeMatrix(scale, new Matrix4f());
        Vector3f v = new Vector3f(0.0f, 0.0f, -96.0f);
        m.transformPosition(v);
        return v;
    }

    private Matrix4f buildDeskRootMatrix(float scale, Matrix4f dest) {
        float eff = scale * LAMP_SCALE;
        return dest.identity()
                .translate(fgShiftPxX, fgShiftPxY, 0.0f)
                .scale(eff, eff, eff)
                .mul(deskViewMat);
    }

    private Matrix4f buildShadeMatrix(float scale, Matrix4f dest) {
        Vector3f pivotGui = computePivotGui(scale);
        float eff = scale * LAMP_SCALE;

        // Forward direction (+X/+Y toward mouse, -Z into desk) with subtle damped shade spring oscillation
        float fx = beamDirX;
        float fy = beamDirY + shadeSpringAngle * 0.35f;
        float fz = beamDirZ - shadeSpringAngle * 0.45f;
        float fLen = Math.max(1e-4f, Mth.sqrt(fx * fx + fy * fy + fz * fz));
        // Shade mesh flares along local -Z, so local +Z aligns with B = -F
        float bx = -fx / fLen;
        float by = -fy / fLen;
        float bz = -fz / fLen;

        // World up-out reference vector keeps the bell dome upright without roll twist or gimbal flip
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

        // 1) Dual-layer foreground contact umbra & directional penumbra under base + mouse-aligned incandescent bloom
        if (alpha > 0.02f) {
            float eff = scale * LAMP_SCALE;
            float bcx = BASE_DESK_X * eff + fgShiftPxX;
            float bcy = (BASE_DESK_Y * VIEW_SIN - 4.0f * VIEW_COS) * eff + fgShiftPxY;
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

        // 2) Hardware depth-tested 3D articulated brass lamp rendering
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.disableCull();
        try {
            Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose());
            Matrix4f proj = RenderSystem.getProjectionMatrix();

            shader.safeGetUniform("LampLight").set(lastLampScreenX, lastLampScreenY, lastLampScreenZ, filamentLevel);
            shader.safeGetUniform("ViewState").set((float) mouseX, (float) mouseY, lampWarmth(), hoverBoost);
            shader.safeGetUniform("DepthBase").set(170.0f);
            shader.safeGetUniform("Opacity").set(alpha);

            // Part 1: Stepped concentric brass base + escutcheon
            buildDeskRootMatrix(scale, partMat);
            drawPart(baseMesh, mv, proj, shader, partMat);

            // Part 2: Articulated push-button switch plunger on the lower-right base deck
            float swX = BASE_DESK_X + SWITCH_RAD * Mth.cos(SWITCH_ANG);
            float swY = BASE_DESK_Y + SWITCH_RAD * Mth.sin(SWITCH_ANG);
            float swH = 22.0f - switchPress * 5.4f;
            buildDeskRootMatrix(scale, partMat).translate(swX, swY, swH);
            drawPart(switchMesh, mv, proj, shader, partMat);

            // Part 3: Turned vertical brass column & gooseneck arm
            buildDeskRootMatrix(scale, partMat);
            drawPart(stemMesh, mv, proj, shader, partMat);

            // Part 4: Articulated tilted spun-brass bell shade, rolled bead lip, inner reflector & tungsten bulb
            buildShadeMatrix(scale, partMat);
            drawPart(shadeMesh, mv, proj, shader, partMat);
        } finally {
            VertexBuffer.unbind();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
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
            // Curved brass gooseneck tube sweeping from top of column to shade swivel ball-joint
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
            // Shade local coordinates: crown at (0,0,0), flaring along -Z (so positive tilt aims down-right toward desk)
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

    /** Emits a surface of revolution around +Z (desk elevation axis). */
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

            // Recessed moat grooves & concave steps receive natural cavity AO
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

    /** Emits a surface of revolution where profile pairs are (radius, axialDistAlongNegZ). */
    private static void emitLatheAlongNegZ(BufferBuilder buf, float[] profile, float normalSign,
                                           int matType, float polish, float patina, float brush) {
        float[] flipped = new float[profile.length];
        for (int i = 0; i < profile.length; i += 2) {
            flipped[i] = profile[i];
            flipped[i + 1] = -profile[i + 1];
        }
        // Because axial height decreases (0 -> -126), flip normalSign so outward stays outward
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

