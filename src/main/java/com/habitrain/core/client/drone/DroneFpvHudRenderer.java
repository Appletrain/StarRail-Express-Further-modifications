package com.habitrain.core.client.drone;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.TicketArt;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.drone.DroneMessages;
import com.habitrain.core.game.sre.role.drone.DronePayloadCategory;
import com.habitrain.core.game.sre.role.drone.DronePayloadHandler;
import com.habitrain.core.game.sre.role.drone.DroneRules;
import com.habitrain.core.game.sre.role.drone.ReconDroneEntity;
import com.habitrain.core.network.DroneStatePayload;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * Renders the Nocturnal Sleeper Optical Brass &amp; {@code 2700K} Tungsten-Amber UAV Tactical Avionics HUD
 * and the on-foot right-side pocket-chronometer drone status dial for {@code habitrain_core:drone_operator}:
 * <ul>
 *   <li>Right-side dual-brass chronometer dial with quadcopter silhouette, rotor rings, 24-segment
 *       circular battery arc, and 3 phosphor-emerald spare battery pips;</li>
 *   <li>Chamfered ({@link NocturnalMotion#CHAMFER_INSET_K}) panoramic antique-brass compass tape with
 *       center heading bezel, degree scale, {@code ❖ HOME} bearing pip, and RF link/range gauge;</li>
 *   <li>Artificial horizon pitch/roll ladder &amp; adaptive tungsten-brass gimbal viewfinder;</li>
 *   <li>Left flight avionics &amp; sonar scanner housing + right segmented energy core housing;</li>
 *   <li>Bottom chamfered payload bay &amp; keycap console with full {@code 480x270} zero-overlap geometry
 *       and {@code F6} photosensitive flash/noise protection.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class DroneFpvHudRenderer {
    private DroneFpvHudRenderer() {}

    // Canonical Nocturnal Sleeper Optical Brass & 2700K Tungsten-Amber Avionics Palette
    public static final int BRASS_HI = 0xFFF4D894;
    public static final int BRASS_PRIMARY = 0xFFD0A658;
    public static final int TUNGSTEN_AMBER = 0xFFE6A945;
    public static final int BRASS_DIM = 0xFF8A6A35;
    public static final int TRACK_RECESS_DIM = 0x554A3B22;
    public static final int OPTICAL_GLASS_TOP = 0xDC0B1222;
    public static final int OPTICAL_GLASS_BOT = 0xEA060A14;
    public static final int OPTICAL_RECESS_BG = 0xCC070C18;
    public static final int PHOSPHOR_EMERALD = 0xFF63C795;
    public static final int PARCHMENT_PRIMARY = 0xFFF4EAD2;
    public static final int SILVER_PARCHMENT = 0xFFAAB9DA;
    public static final int PARCHMENT_MUTED = 0xFF8E8575;
    public static final int SIGNAL_VERMILION = 0xFFE86A64;
    public static final int CRIMSON_DANGER = 0xFFB83A38;

    private static final String[] CARDINALS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    private static final String[] COMPASS_HEADINGS = new String[24];
    private static final int CIRCLE_SEGS = 24;
    private static final float[] CIRCLE_COS = new float[CIRCLE_SEGS + 1];
    private static final float[] CIRCLE_SIN = new float[CIRCLE_SEGS + 1];
    private static final int ARC_STEPS = 48;
    private static final float[] ARC_COS = new float[ARC_STEPS + 1];
    private static final float[] ARC_SIN = new float[ARC_STEPS + 1];
    private static final int DIAL_SEGMENTS = 24;
    private static final int[] DIAL_DX = new int[DIAL_SEGMENTS];
    private static final int[] DIAL_DY = new int[DIAL_SEGMENTS];

    @Nullable
    private static volatile AuditDroneState auditState;

    static {
        for (int i = 0; i < COMPASS_HEADINGS.length; i++) {
            COMPASS_HEADINGS[i] = String.format(Locale.ROOT, "%03d", i * 15);
        }
        for (int i = 0; i <= CIRCLE_SEGS; i++) {
            double ang = i * Math.PI * 2.0D / CIRCLE_SEGS;
            CIRCLE_COS[i] = (float) Math.cos(ang);
            CIRCLE_SIN[i] = (float) Math.sin(ang);
        }
        for (int i = 0; i <= ARC_STEPS; i++) {
            double ang = i * Math.PI * 2.0D / ARC_STEPS - Math.PI / 2.0D;
            ARC_COS[i] = (float) Math.cos(ang);
            ARC_SIN[i] = (float) Math.sin(ang);
        }
        for (int i = 0; i < DIAL_SEGMENTS; i++) {
            double rad = (120.0D + (i + 0.5D) * (300.0D / DIAL_SEGMENTS)) * (Math.PI / 180.0D);
            DIAL_DX[i] = (int) Math.round(Math.cos(rad) * 25.0D);
            DIAL_DY[i] = (int) Math.round(Math.sin(rad) * 25.0D);
        }
    }

    /**
     * Responsive FPV avionics geometry record proving zero collision between top compass/link bar,
     * left avionics wing, center artificial horizon &amp; gimbal reticle, right energy wing, and
     * bottom payload/keycap console across {@code 640x360} and {@code 480x270}.
     */
    public record AvionicsLayout(
            boolean compact,
            int screenW,
            int screenH,
            int cx,
            int cy,
            int compassX,
            int compassY,
            int compassW,
            int compassH,
            int linkX,
            int linkY,
            int linkW,
            int linkH,
            int leftX,
            int leftY,
            int leftW,
            int leftH,
            int rightX,
            int rightY,
            int rightW,
            int rightH,
            int horizonInnerR,
            int horizonOuterR,
            int gimbalHalfW,
            int gimbalHalfH,
            int payloadX,
            int payloadY,
            int payloadW,
            int payloadH,
            int keycapY,
            int keycapH
    ) {
        public boolean hasZeroInstrumentOverlap() {
            int topStackBottom = linkY + linkH;
            int leftRight = leftX + leftW;
            int leftBottom = leftY + leftH;
            int rightBottom = rightY + rightH;
            int centerLeft = cx - horizonOuterR;
            int centerRight = cx + horizonOuterR;
            int centerTop = cy - Math.max(gimbalHalfH + 6, 36);
            int centerBottom = cy + Math.max(gimbalHalfH + 6, 36);
            int payloadBottom = payloadY + payloadH;

            return leftRight + 10 <= centerLeft
                    && centerRight + 10 <= rightX
                    && topStackBottom + 8 <= leftY
                    && topStackBottom + 8 <= rightY
                    && topStackBottom + 8 <= centerTop
                    && leftBottom + 8 <= payloadY
                    && rightBottom + 8 <= payloadY
                    && centerBottom + 8 <= payloadY
                    && payloadBottom + 2 <= keycapY
                    && keycapY + keycapH <= screenH;
        }
    }

    /** Deterministic audit override allowing headless/real-client UI tests to showcase FPV & on-foot dials. */
    public record AuditDroneState(
            boolean fpvActive,
            boolean airborneOnFoot,
            boolean hasDroneFrame,
            boolean crashed,
            int battery,
            float drainPerSec,
            int spareBatteries,
            int scanCooldownTicks,
            float yawDeg,
            float pitchDeg,
            float rollDeg,
            double speedBps,
            double relAltMeters,
            Vec3 dronePos,
            Vec3 homePos,
            DronePayloadCategory payloadCategory,
            ItemStack payloadStack,
            boolean bodyDangerNearby,
            boolean closeHome
    ) {
    }

    public static AvionicsLayout solveAvionicsLayout(int screenW, int screenH) {
        int w = Math.max(320, screenW);
        int h = Math.max(200, screenH);
        boolean compact = w <= 500 || h <= 285;
        int cx = w / 2;
        int cy = h / 2;

        int compassW = compact ? 228 : 252;
        int compassH = compact ? 20 : 22;
        int compassX = cx - compassW / 2;
        int compassY = 5;

        int linkW = compact ? 182 : 196;
        int linkH = 11;
        int linkX = cx - linkW / 2;
        int linkY = compassY + compassH + 2;

        int wingW = compact ? 74 : 80;
        int wingH = compact ? 80 : 88;
        int wingMargin = compact ? 8 : 10;
        int leftX = wingMargin;
        int leftY = cy - wingH / 2 - 2;
        int rightX = w - wingW - wingMargin;
        int rightY = leftY;

        int horizonInnerR = compact ? 50 : 58;
        int horizonOuterR = compact ? 74 : 86;
        int gimbalHalfW = compact ? 42 : 50;
        int gimbalHalfH = compact ? 26 : 32;

        int payloadW = compact ? 256 : 280;
        int payloadH = compact ? 27 : 29;
        int payloadX = cx - payloadW / 2;
        int payloadY = h - (compact ? 44 : 48);

        int keycapH = 12;
        int keycapY = h - 14;

        return new AvionicsLayout(
                compact, w, h, cx, cy,
                compassX, compassY, compassW, compassH,
                linkX, linkY, linkW, linkH,
                leftX, leftY, wingW, wingH,
                rightX, rightY, wingW, wingH,
                horizonInnerR, horizonOuterR, gimbalHalfW, gimbalHalfH,
                payloadX, payloadY, payloadW, payloadH,
                keycapY, keycapH
        );
    }

    /**
     * {@code F6} photosensitive guard: suppresses rapid RF static snow / horizontal band-tear noise to {@code 0.0f}
     * when low-motion mode is active.
     */
    public static float sanitizeLowMotionSignalNoise(float rawNoise, boolean lowMotion) {
        if (lowMotion) {
            return 0.0F;
        }
        return Mth.clamp(rawNoise, 0.0F, 1.0F);
    }

    /**
     * {@code F6} photosensitive guard: clamps high-frequency {@code 12 rad/s} danger pulses to a calm,
     * steady {@code 0.32f} warning vignette when low-motion mode is active.
     */
    public static float sanitizeLowMotionDangerPulse(float rawPulse, boolean lowMotion) {
        if (rawPulse <= 0.001F) {
            return 0.0F;
        }
        if (lowMotion) {
            return 0.32F;
        }
        return Mth.clamp(rawPulse, 0.0F, 1.0F);
    }

    public static void setAuditState(@Nullable AuditDroneState state) {
        auditState = state;
    }

    public static void clearAuditState() {
        auditState = null;
    }

    public static boolean isAuditFpvActive() {
        AuditDroneState sim = auditState;
        return sim != null && sim.fpvActive();
    }

    public static float resolveAuditRollDegrees(float liveRollDeg) {
        AuditDroneState sim = auditState;
        if (sim != null && sim.fpvActive()) {
            return ClientVisualPreferences.isLowMotionEnabled() ? 0.0F : sim.rollDeg();
        }
        return liveRollDeg;
    }

    public static void render(GuiGraphics g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || !mc.player.isAlive()) {
            return;
        }

        AuditDroneState audit = auditState;
        if (audit == null && !HabiRoles.isHabiRole(mc.player, HabiRoles.DRONE_OPERATOR_ID)) {
            return;
        }

        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        DroneStatePayload state = DroneOperatorClient.state();
        float rawTimeSec = (DroneOperatorClient.clientTicks() + partialTick) / 20.0F;
        float timeSec = lowMotion ? 0.0F : rawTimeSec;

        int w = g.guiWidth();
        int h = g.guiHeight();
        AvionicsLayout layout = solveAvionicsLayout(w, h);
        int cx = layout.cx();
        int cy = layout.cy();
        Font font = mc.font;

        if (audit != null) {
            renderFromAuditState(g, font, layout, audit, timeSec, lowMotion);
            return;
        }

        // 1. Destroyed TV Static / Overload Crash Banner (0.5s SIGNAL LOST)
        if (state.transitionMode() == DroneStatePayload.TRANSITION_DESTROYED_STATIC) {
            renderSignalLostScreen(g, font, cx, cy, timeSec, lowMotion);
            return;
        }

        // 2. Recall Mechanical Brass-Iris Collapse Transition
        if (state.transitionMode() == DroneStatePayload.TRANSITION_RECALLING) {
            float collapse = lowMotion
                    ? 1.0F
                    : Mth.clamp((state.transitionTicks() - partialTick) / DroneRules.RECALL_TICKS, 0.05F, 1.0F);
            DroneShaders.renderFpvOverlay(g, timeSec, 0.12F, 0.0F, collapse);
            drawDualBrassAvionicsHousing(g, cx - 110, cy - 13, 220, 26, 3.5F, BRASS_HI, BRASS_DIM, 0x84D0A658, lowMotion);
            drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.link_closed"), cx, cy - 4, BRASS_HI);
            return;
        }

        // 3. Magnetic 1.5s Battery Swap Progress Ring (1P front hover)
        if (state.transitionMode() == DroneStatePayload.TRANSITION_SWAPPING) {
            renderBatterySwapHud(g, font, cx, cy, state, partialTick, lowMotion);
            return;
        }

        // 3b. Resupply Take-Out & Unfold Calibration Banner
        if (state.transitionMode() == DroneStatePayload.TRANSITION_UNBOXING && state.transitionTicks() > 0) {
            renderUnboxingHud(g, font, cx, h, state, partialTick, lowMotion);
        }

        ReconDroneEntity drone = DroneOperatorClient.activeDroneEntity();

        // 4. Active Nocturnal Sleeper Optical Brass FPV Cockpit (including 0.5s boot sequence)
        if (state.fpvActive() || state.transitionMode() == DroneStatePayload.TRANSITION_DEPLOYING) {
            float bootProgress = 1.0F;
            if (!lowMotion && state.transitionMode() == DroneStatePayload.TRANSITION_DEPLOYING) {
                float rem = Math.max(0.0F, state.transitionTicks() - partialTick);
                bootProgress = Mth.clamp(1.0F - rem / DroneRules.DEPLOY_TICKS, 0.08F, 1.0F);
            }

            Vec3 homeVec = new Vec3(state.homeX(), state.homeY(), state.homeZ());
            Vec3 dronePos = drone != null ? drone.getPosition(partialTick) : homeVec;
            double distToHome = drone != null ? dronePos.distanceTo(homeVec) : 0.0D;
            int battery = drone != null ? drone.battery() : state.battery();
            boolean lowBat = DroneRules.isLowBattery(battery);
            boolean weakSig = DroneRules.isWeakSignal(distToHome);
            boolean closeHome = drone != null && distToHome <= DroneRules.RECALL_INTERACT_RANGE + 0.3D;

            float rawNoise = 0.0F;
            if (weakSig) {
                rawNoise += (float) Mth.clamp((distToHome - DroneRules.WEAK_SIGNAL_DISTANCE) / 24.0D, 0.15D, 0.65D);
            }
            if (lowBat) {
                rawNoise = Math.max(rawNoise, 0.24F);
            }
            float rawDangerPulse = state.bodyDangerNearby() ? (0.55F + 0.45F * Mth.sin(rawTimeSec * 12.0F)) : 0.0F;

            float safeNoise = sanitizeLowMotionSignalNoise(rawNoise, lowMotion);
            float safeDanger = sanitizeLowMotionDangerPulse(rawDangerPulse, lowMotion);
            DroneShaders.renderFpvOverlay(g, timeSec, safeNoise, safeDanger, bootProgress);

            if (!lowMotion && bootProgress < 0.94F) {
                renderBootSequenceOverlay(g, font, cx, cy, bootProgress);
            }

            double speedBps = drone != null ? drone.getDeltaMovement().length() * 20.0D : 0.0D;
            double relAlt = drone != null ? (drone.getY() - (state.homeY() - 1.1D)) : 0.0D;
            boolean sprinting = drone != null && drone.isDroneSprinting();
            boolean charging = drone != null && drone.chargeTicks() > 0;
            float lockProg = charging && drone != null
                    ? (1.0F - Mth.clamp((drone.chargeTicks() - partialTick) / DroneRules.LETHAL_WINDUP_TICKS, 0.0F, 1.0F))
                    : 0.0F;
            DronePayloadCategory cat = drone != null ? drone.payloadCategory() : DronePayloadCategory.NONE;
            ItemStack payload = drone != null ? drone.payloadStack() : ItemStack.EMPTY;

            renderBrassCompassAndLink(g, font, layout, DroneOperatorClient.fpvYaw(), dronePos, homeVec, distToHome, weakSig, timeSec, lowMotion);
            renderCenterGimbalAndHorizon(g, font, layout, DroneOperatorClient.fpvPitch(), DroneOperatorClient.cameraRollDegrees(), charging, sprinting, lockProg, lowMotion);
            renderLeftAvionicsPanel(g, font, layout, speedBps, relAlt, sprinting, battery, state.scanCooldownTicks(), timeSec, lowMotion);
            renderRightPowerPanel(g, font, layout, battery, state.drainPerSec(), state.spareBatteries(), weakSig, timeSec, lowMotion);
            renderBottomTacticalConsole(g, font, layout, cat, payload, battery, state.scanCooldownTicks(), state.spareBatteries(), closeHome, timeSec, lowMotion);

            if (state.bodyDangerNearby()) {
                renderBodyProximityAlert(g, font, w, h, cx, timeSec, lowMotion);
            }
            if (lowBat && drone != null) {
                renderLowBatteryReturnGuide(g, font, cx, cy, drone.getX(), drone.getZ(), state.homeX(), state.homeZ(), DroneOperatorClient.fpvYaw(), timeSec, lowMotion);
            }
            return;
        }

        // 5. On-Foot Right-Side Pocket-Chronometer Drone Status Dial
        boolean missingFrame = !state.hasDroneFrame();
        boolean neverHad = missingFrame && !state.everHadDrone();
        boolean crashed = !missingFrame && drone != null && drone.isCrashed();
        boolean airborne = !missingFrame && !crashed && state.droneEntityId() != -1;
        renderRightSideDroneDial(g, font, w, cy, layout.compact(), state.battery(), state.spareBatteries(),
                missingFrame, neverHad, crashed, airborne, timeSec, lowMotion);
    }

    private static void renderFromAuditState(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            AuditDroneState sim,
            float timeSec,
            boolean lowMotion
    ) {
        if (!sim.fpvActive()) {
            boolean missing = !sim.hasDroneFrame();
            renderRightSideDroneDial(
                    g, font, layout.screenW(), layout.cy(), layout.compact(),
                    sim.battery(), sim.spareBatteries(),
                    missing, false, sim.crashed(), sim.airborneOnFoot(), timeSec, lowMotion);
            return;
        }

        double distHome = sim.dronePos().distanceTo(sim.homePos());
        boolean lowBat = DroneRules.isLowBattery(sim.battery());
        boolean weakSig = DroneRules.isWeakSignal(distHome);
        float rawNoise = weakSig ? 0.25F : (lowBat ? 0.22F : 0.0F);
        float rawDanger = sim.bodyDangerNearby() ? 0.65F : 0.0F;
        DroneShaders.renderFpvOverlay(
                g,
                timeSec,
                sanitizeLowMotionSignalNoise(rawNoise, lowMotion),
                sanitizeLowMotionDangerPulse(rawDanger, lowMotion),
                1.0F);

        renderBrassCompassAndLink(g, font, layout, sim.yawDeg(), sim.dronePos(), sim.homePos(), distHome, weakSig, timeSec, lowMotion);
        renderCenterGimbalAndHorizon(g, font, layout, sim.pitchDeg(), lowMotion ? 0.0F : sim.rollDeg(), false, sim.speedBps() > 7.5D, 0.0F, lowMotion);
        renderLeftAvionicsPanel(g, font, layout, sim.speedBps(), sim.relAltMeters(), sim.speedBps() > 7.5D, sim.battery(), sim.scanCooldownTicks(), timeSec, lowMotion);
        renderRightPowerPanel(g, font, layout, sim.battery(), sim.drainPerSec(), sim.spareBatteries(), weakSig, timeSec, lowMotion);
        renderBottomTacticalConsole(g, font, layout, sim.payloadCategory(), sim.payloadStack(), sim.battery(), sim.scanCooldownTicks(), sim.spareBatteries(), sim.closeHome(), timeSec, lowMotion);

        if (sim.bodyDangerNearby()) {
            renderBodyProximityAlert(g, font, layout.screenW(), layout.screenH(), layout.cx(), timeSec, lowMotion);
        }
    }

    // =========================================================================
    // 1. RIGHT-SIDE POCKET-CHRONOMETER DRONE STATUS DIAL (ON-FOOT)
    // =========================================================================

    /**
     * Pure layout geometry for the on-foot right-side pocket-chronometer drone status dial,
     * placing the miniature quadcopter silhouette cleanly in the upper hemisphere and the
     * {@code 1.0f} percentage readout + dark obsidian micro-plate in the lower hemisphere with
     * {@code >= 4px} vertical clearance and zero pixel intersection.
     */
    public record OnFootDialLayout(
            int dialCx,
            int dialCy,
            int outerR,
            int innerDiscR,
            int plateSize,
            int droneCy,
            int armReach,
            int droneIconLeft,
            int droneIconTop,
            int droneIconRight,
            int droneIconBottom,
            int pctPlateLeft,
            int pctPlateTop,
            int pctPlateRight,
            int pctPlateBottom,
            int pctTextLeft,
            int pctTextTop,
            int pctTextRight,
            int pctTextBottom,
            int sparePipsLeft,
            int sparePipsTop,
            int sparePipsRight,
            int sparePipsBottom
    ) {
        public int plateLeft() {
            return dialCx - plateSize / 2;
        }

        public int plateRight() {
            return dialCx + plateSize / 2;
        }

        public int plateTop() {
            return dialCy - plateSize / 2;
        }

        public int plateBottom() {
            return dialCy + plateSize / 2;
        }

        public boolean droneIntersectsPercentageText() {
            return rectsOverlap(
                    droneIconLeft, droneIconTop, droneIconRight, droneIconBottom,
                    pctPlateLeft, pctPlateTop, pctPlateRight, pctPlateBottom)
                    || rectsOverlap(
                    droneIconLeft, droneIconTop, droneIconRight, droneIconBottom,
                    pctTextLeft, pctTextTop, pctTextRight, pctTextBottom);
        }

        public boolean hasZeroInternalOverlap() {
            return !droneIntersectsPercentageText()
                    && (pctPlateTop - droneIconBottom) >= 3
                    && (pctTextTop - droneIconBottom) >= 4
                    && !rectsOverlap(
                    pctPlateLeft, pctPlateTop, pctPlateRight, pctPlateBottom,
                    sparePipsLeft, sparePipsTop, sparePipsRight, sparePipsBottom)
                    && (sparePipsTop - pctPlateBottom) >= 3
                    && droneIconTop >= (dialCy - innerDiscR - 1)
                    && sparePipsBottom <= (dialCy + outerR - 2);
        }

        private static boolean rectsOverlap(
                int ax0, int ay0, int ax1, int ay1,
                int bx0, int by0, int bx1, int by1) {
            return ax0 < bx1 && ax1 > bx0 && ay0 < by1 && ay1 > by0;
        }
    }

    public static OnFootDialLayout solveOnFootDialLayout(
            int screenW, int screenCy, boolean compact, boolean airborne) {
        int dialCx = screenW - (compact ? 40 : 44);
        int dialCy = screenCy + (compact ? 6 : 12);
        int outerR = 29;
        int innerDiscR = 21;
        int plateSize = outerR * 2 + 6; // 64px

        int droneCy = dialCy - 8;
        int armReach = airborne ? 6 : 5;
        int rotorOffset = armReach + 1;
        int droneIconLeft = dialCx - rotorOffset - 3;
        int droneIconRight = dialCx + rotorOffset + 4;
        int droneIconTop = droneCy - rotorOffset - 3;
        int droneIconBottom = droneCy + rotorOffset + 4;

        int pctPlateW = 28;
        int pctPlateH = 11;
        int pctPlateLeft = dialCx - pctPlateW / 2;
        int pctPlateRight = pctPlateLeft + pctPlateW;
        int pctPlateTop = dialCy + 7;
        int pctPlateBottom = pctPlateTop + pctPlateH;

        int pctTextHalfW = 12;
        int pctTextLeft = dialCx - pctTextHalfW;
        int pctTextRight = dialCx + pctTextHalfW;
        int pctTextTop = pctPlateTop + 1;
        int pctTextBottom = pctTextTop + 9;

        int sparePipsLeft = dialCx - 8;
        int sparePipsRight = dialCx + 8;
        int sparePipsTop = dialCy + 21;
        int sparePipsBottom = dialCy + 25;

        return new OnFootDialLayout(
                dialCx, dialCy, outerR, innerDiscR, plateSize,
                droneCy, armReach,
                droneIconLeft, droneIconTop, droneIconRight, droneIconBottom,
                pctPlateLeft, pctPlateTop, pctPlateRight, pctPlateBottom,
                pctTextLeft, pctTextTop, pctTextRight, pctTextBottom,
                sparePipsLeft, sparePipsTop, sparePipsRight, sparePipsBottom
        );
    }

    private static void renderRightSideDroneDial(
            GuiGraphics g,
            Font font,
            int w,
            int cy,
            boolean compact,
            int batteryRaw,
            int spares,
            boolean missingFrame,
            boolean neverHad,
            boolean crashed,
            boolean airborne,
            float timeSec,
            boolean lowMotion
    ) {
        OnFootDialLayout dial = solveOnFootDialLayout(w, cy, compact, airborne);
        int dialCx = dial.dialCx();
        int dialCy = dial.dialCy();
        int outerR = dial.outerR();
        int plateSize = dial.plateSize();

        int pct = missingFrame ? 0 : DroneRules.batteryPercent(batteryRaw);
        boolean lowBat = !missingFrame && DroneRules.isLowBattery(batteryRaw);

        int themeCol;
        int rimTop;
        int rimBot;
        Component statusLabel;
        if (neverHad) {
            themeCol = TUNGSTEN_AMBER;
            rimTop = BRASS_HI;
            rimBot = BRASS_DIM;
            statusLabel = Component.translatable("hud.habitrain_core.drone.dial_no_unit");
        } else if (missingFrame) {
            themeCol = SIGNAL_VERMILION;
            rimTop = SIGNAL_VERMILION;
            rimBot = CRIMSON_DANGER;
            statusLabel = Component.translatable("hud.habitrain_core.drone.dial_destroyed");
        } else if (crashed) {
            themeCol = TUNGSTEN_AMBER;
            rimTop = TUNGSTEN_AMBER;
            rimBot = BRASS_DIM;
            statusLabel = Component.translatable("hud.habitrain_core.drone.dial_crashed");
        } else if (airborne) {
            themeCol = lowBat ? SIGNAL_VERMILION : PHOSPHOR_EMERALD;
            rimTop = lowBat ? SIGNAL_VERMILION : BRASS_HI;
            rimBot = lowBat ? CRIMSON_DANGER : BRASS_DIM;
            statusLabel = Component.translatable("hud.habitrain_core.drone.dial_hovering");
        } else {
            themeCol = lowBat ? TUNGSTEN_AMBER : BRASS_HI;
            rimTop = BRASS_HI;
            rimBot = BRASS_DIM;
            statusLabel = Component.translatable("hud.habitrain_core.drone.dial_stowed");
        }

        // Chamfered dual-brass chronometer backplate housing + recessed dark optical glass disc
        drawDualBrassAvionicsHousing(
                g, dial.plateLeft(), dial.plateTop(), plateSize, plateSize,
                10.0F, rimTop, rimBot, 0x78D0A658, lowMotion);
        fillCircle(g, dialCx, dialCy, outerR - 1, OPTICAL_GLASS_BOT);
        fillCircle(g, dialCx, dialCy, dial.innerDiscR(), 0xEE09101E);

        // Outer cardinal brass chronometer bezel ticks (N / E / W)
        g.fill(dialCx - 1, dialCy - outerR - 1, dialCx + 2, dialCy - outerR + 2, themeCol);
        g.fill(dialCx - outerR - 1, dialCy - 1, dialCx - outerR + 2, dialCy + 2, BRASS_DIM);
        g.fill(dialCx + outerR - 1, dialCy - 1, dialCx + outerR + 2, dialCy + 2, BRASS_DIM);

        // Rotating warm-amber radar sweep in upper hemisphere when drone is hovering (static bearing line under F6)
        if (airborne) {
            float sweepAng = lowMotion ? -0.75F : (timeSec * 2.4F);
            for (int r = 3; r <= 14; r += 2) {
                int sx = dialCx + Math.round(Mth.cos(sweepAng) * r);
                int sy = dial.droneCy() + Math.round(Mth.sin(sweepAng) * r);
                if (sy < dial.pctPlateTop() - 1) {
                    g.fill(sx, sy, sx + 1, sy + 1, 0x72E6A945);
                }
            }
        }

        // 24-segment circular battery gauge wrapping 300° (120° clockwise to 420°)
        int litSegments = missingFrame ? 0 : Math.round(pct * DIAL_SEGMENTS / 100.0F);
        int arcColor = missingFrame ? PARCHMENT_MUTED
                : (lowBat ? SIGNAL_VERMILION : (pct <= 50 ? TUNGSTEN_AMBER : PHOSPHOR_EMERALD));
        for (int i = 0; i < DIAL_SEGMENTS; i++) {
            int px = dialCx + DIAL_DX[i];
            int py = dialCy + DIAL_DY[i];
            boolean lit = i < litSegments;
            g.fill(px - 1, py - 1, px + 2, py + 2, lit ? arcColor : TRACK_RECESS_DIM);
        }

        // Custom Brass Quadcopter Silhouette cleanly seated in the upper optical chamber
        renderMiniDroneIconInDial(
                g, dialCx, dial.droneCy(), dial.armReach(), airborne, crashed, missingFrame,
                !neverHad && missingFrame, themeCol, timeSec, lowMotion);

        // Dark Obsidian Percentage Micro-Plate cleanly seated in the lower optical chamber (>= 4px below rotor arms)
        String batStr = neverHad ? "NONE" : (missingFrame ? "OFF" : (pct + "%"));
        int batTextCol = neverHad ? TUNGSTEN_AMBER : (missingFrame ? SIGNAL_VERMILION : PARCHMENT_PRIMARY);
        int plateW = Math.max(dial.pctPlateRight() - dial.pctPlateLeft(), font.width(batStr) + 6);
        int plateX0 = dialCx - plateW / 2;
        int plateX1 = plateX0 + plateW;
        int plateY0 = dial.pctPlateTop();
        int plateY1 = dial.pctPlateBottom();
        g.fill(plateX0 + 1, plateY0, plateX1 - 1, plateY1, 0xF0050912);
        g.fill(plateX0, plateY0 + 1, plateX0 + 1, plateY1 - 1, 0xF0050912);
        g.fill(plateX1 - 1, plateY0 + 1, plateX1, plateY1 - 1, 0xF0050912);
        g.fill(plateX0 + 1, plateY0, plateX1 - 1, plateY0 + 1, 0x728A6A35);
        g.fill(plateX0 + 1, plateY1 - 1, plateX1 - 1, plateY1, 0x558A6A35);
        drawSafeString(g, font, batStr, dialCx - font.width(batStr) / 2, dial.pctTextTop(), batTextCol);

        // 3 Spare Battery Cell Pips nestled in the bottom 60° opening below the percentage plate
        int pipBodyY = dial.sparePipsTop() + 1;
        for (int b = 0; b < DroneRules.MAX_SPARE_BATTERIES; b++) {
            int bx = dial.sparePipsLeft() + b * 6;
            boolean hasCell = b < spares;
            g.fill(bx, pipBodyY, bx + 4, pipBodyY + 3, hasCell ? PHOSPHOR_EMERALD : TRACK_RECESS_DIM);
            if (hasCell) {
                g.fill(bx + 1, pipBodyY - 1, bx + 3, pipBodyY, BRASS_HI);
            }
        }

        int tagW = Math.max(52, font.width(statusLabel) + 12);
        int tagX = Math.min(w - tagW - 4, dialCx - tagW / 2);
        int tagY = dial.plateBottom() + 3;
        drawDualBrassAvionicsHousing(g, tagX, tagY, tagW, 13, 2.5F, rimTop, rimBot, 0x72D0A658, lowMotion);
        drawSafeCenteredString(g, font, statusLabel, tagX + tagW / 2, tagY + 3, themeCol);
    }

    private static void renderMiniDroneIconInDial(
            GuiGraphics g,
            int cx,
            int cy,
            int armReach,
            boolean airborne,
            boolean crashed,
            boolean missingFrame,
            boolean showDestroyedSlash,
            int col,
            float timeSec,
            boolean lowMotion
    ) {
        int armCol = missingFrame ? 0x888E8575 : 0xCCD0A658;
        int rotorCol = missingFrame ? 0x558E8575 : (crashed ? TUNGSTEN_AMBER : col);

        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                for (int step = 2; step <= armReach; step++) {
                    int ax = cx + sx * step;
                    int ay = cy + sy * step;
                    g.fill(ax, ay, ax + 1, ay + 1, armCol);
                }
                int rx = cx + sx * (armReach + 1);
                int ry = cy + sy * (armReach + 1);
                drawTinyRotorRing(g, rx, ry, rotorCol, airborne && !lowMotion, timeSec + (sx * sy * 0.6F));
            }
        }

        int bodyCol = missingFrame ? PARCHMENT_MUTED : BRASS_HI;
        g.fill(cx - 2, cy - 3, cx + 3, cy + 4, 0xFF0A0F1C);
        g.fill(cx - 1, cy - 2, cx + 2, cy + 3, bodyCol);
        g.fill(cx, cy - 4, cx + 1, cy - 2,
                showDestroyedSlash ? SIGNAL_VERMILION : (missingFrame ? TUNGSTEN_AMBER : PHOSPHOR_EMERALD));

        if (showDestroyedSlash) {
            for (int d = -5; d <= 5; d++) {
                g.fill(cx + d, cy + d, cx + d + 2, cy + d + 1, SIGNAL_VERMILION);
                g.fill(cx + d, cy - d, cx + d + 2, cy - d + 1, SIGNAL_VERMILION);
            }
        }
    }

    private static void drawTinyRotorRing(GuiGraphics g, int rx, int ry, int col, boolean spinning, float phase) {
        int dim = (0x88 << 24) | (col & 0x00FFFFFF);
        g.fill(rx - 2, ry - 3, rx + 3, ry - 2, dim);
        g.fill(rx - 2, ry + 3, rx + 3, ry + 4, dim);
        g.fill(rx - 3, ry - 2, rx - 2, ry + 3, dim);
        g.fill(rx + 3, ry - 2, rx + 4, ry + 3, dim);
        g.fill(rx, ry, rx + 1, ry + 1, col);
        if (spinning) {
            boolean diag = ((int) (phase * 12.0F) & 1) == 0;
            if (diag) {
                g.fill(rx - 2, ry, rx + 3, ry + 1, 0xEEF4EAD2);
            } else {
                g.fill(rx, ry - 2, rx + 1, ry + 3, 0xEEF4EAD2);
            }
        }
    }

    // =========================================================================
    // 2. TOP PANORAMIC ANTIQUE-BRASS COMPASS + HOME BEARING + SIGNAL LINK BAR
    // =========================================================================

    private static void renderBrassCompassAndLink(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            float yaw,
            Vec3 dronePos,
            Vec3 homePos,
            double distHome,
            boolean weakSignal,
            float timeSec,
            boolean lowMotion
    ) {
        int cx = layout.cx();
        int x0 = layout.compassX();
        int y0 = layout.compassY();
        int tapeW = layout.compassW();
        int tapeH = layout.compassH();

        int rimTop = distHome >= 70.0D ? SIGNAL_VERMILION : (weakSignal ? TUNGSTEN_AMBER : BRASS_HI);
        int rimBot = distHome >= 70.0D ? CRIMSON_DANGER : BRASS_DIM;
        drawDualBrassAvionicsHousing(g, x0, y0, tapeW, tapeH, 3.5F, rimTop, rimBot, 0x7AD0A658, lowMotion);

        float normYaw = Mth.wrapDegrees(yaw);
        float pxPerDeg = (tapeW - 18) / 160.0F;

        for (int deg = -180; deg < 180; deg += 5) {
            float diff = Mth.wrapDegrees(deg - normYaw);
            if (Math.abs(diff) > 74.0F) continue;
            int px = cx + Math.round(diff * pxPerDeg);
            boolean cardinal = Math.floorMod(deg, 45) == 0;
            boolean medium = Math.floorMod(deg, 15) == 0;

            if (cardinal) {
                int idx = Math.floorMod(deg / 45, 8);
                boolean isNorth = idx == 4;
                g.fill(px, y0 + 2, px + 1, y0 + 8, isNorth ? TUNGSTEN_AMBER : BRASS_HI);
                poseScaledCenteredString(g, font, CARDINALS[idx], px, y0 + 10,
                        layout.compact() ? TicketArt.crisp(0.80F) : 1.0F,
                        isNorth ? TUNGSTEN_AMBER : PARCHMENT_PRIMARY);
            } else if (medium) {
                g.fill(px, y0 + 3, px + 1, y0 + 7, 0xB8D0A658);
                if (!layout.compact()) {
                    int headingIdx = Math.floorMod(deg + 180, 360) / 15;
                    poseScaledCenteredString(g, font, COMPASS_HEADINGS[headingIdx],
                            px, y0 + 12, TicketArt.crisp(0.62F), SILVER_PARCHMENT);
                }
            } else {
                g.fill(px, y0 + 4, px + 1, y0 + 6, 0x668A6A35);
            }
        }

        // Dynamic [❖ HOME] bearing pip on the brass compass tape
        double dx = homePos.x - dronePos.x;
        double dz = homePos.z - dronePos.z;
        if (dx * dx + dz * dz > 0.04D) {
            float homeYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
            float homeDiff = Mth.wrapDegrees(homeYaw - normYaw);
            if (Math.abs(homeDiff) <= 73.0F) {
                int hx = cx + Math.round(homeDiff * pxPerDeg);
                g.fill(hx - 2, y0 + tapeH - 5, hx + 3, y0 + tapeH - 2, PHOSPHOR_EMERALD);
                g.fill(hx - 1, y0 + tapeH - 6, hx + 2, y0 + tapeH - 1, BRASS_HI);
            } else {
                boolean left = homeDiff < 0.0F;
                int edgeX = left ? (x0 + 14) : (x0 + tapeW - 14);
                int homeCol = (!lowMotion && ((int) (timeSec * 4.0F) & 1) == 0) ? PHOSPHOR_EMERALD : BRASS_HI;
                poseScaledCenteredString(g, font, left ? "◀H" : "H▶", edgeX, y0 + 7, TicketArt.crisp(0.75F), homeCol);
            }
        }

        // Center chamfered heading readout bezel + vermilion lubber needle
        int headingDeg = Math.floorMod(Math.round(normYaw) + 180, 360);
        String dirName = CARDINALS[Math.floorMod(Math.round(normYaw / 45.0F), 8)];
        String hdgBox = String.format(Locale.ROOT, "%03d° %s", headingDeg, dirName);
        drawDualBrassAvionicsHousing(g, cx - 25, y0 - 1, 50, 10, 2.0F, BRASS_HI, BRASS_PRIMARY, 0x88F4D894, lowMotion);
        poseScaledCenteredString(g, font, hdgBox, cx, y0 + 1, TicketArt.crisp(0.72F), BRASS_HI);
        g.fill(cx - 2, y0 + 9, cx + 3, y0 + 10, SIGNAL_VERMILION);
        g.fill(cx - 1, y0 + 10, cx + 2, y0 + 12, SIGNAL_VERMILION);

        // Integrated Signal Link & Range Bar beneath compass
        int bx = layout.linkX();
        int by = layout.linkY();
        int barW = layout.linkW();
        int barH = layout.linkH();
        drawDualBrassAvionicsHousing(g, bx, by, barW, barH, 2.2F, BRASS_PRIMARY, BRASS_DIM, 0x58D0A658, lowMotion);

        int sigQuality = Mth.clamp(100 - (int) Math.round((distHome / DroneRules.MAX_SIGNAL_DISTANCE) * 75.0D), 5, 100);
        int activeBars = distHome >= 68.0D ? 1 : (weakSignal ? 2 : (distHome >= 30.0D ? 4 : 5));
        int sigCol = distHome >= 70.0D ? SIGNAL_VERMILION : (weakSignal ? TUNGSTEN_AMBER : PHOSPHOR_EMERALD);
        for (int b = 0; b < 5; b++) {
            int bh = 2 + b;
            g.fill(bx + 6 + b * 3, by + 8 - bh, bx + 8 + b * 3, by + 8, b < activeBars ? sigCol : TRACK_RECESS_DIM);
        }

        int trackX = bx + 24;
        int trackW = layout.compact() ? 48 : 58;
        g.fill(trackX, by + 4, trackX + trackW, by + 7, TRACK_RECESS_DIM);
        int fillW = Mth.clamp((int) Math.round((distHome / DroneRules.MAX_SIGNAL_DISTANCE) * trackW), 1, trackW);
        g.fill(trackX, by + 4, trackX + fillW, by + 7, sigCol);
        int weakMarkX = trackX + Math.round((float) (DroneRules.WEAK_SIGNAL_DISTANCE / DroneRules.MAX_SIGNAL_DISTANCE) * trackW);
        g.fill(weakMarkX, by + 3, weakMarkX + 1, by + 8, TUNGSTEN_AMBER);

        String telemetry = String.format(Locale.ROOT, "LINK %d%% · %.1fm/72m", sigQuality, distHome);
        poseScaledString(g, font, telemetry, trackX + trackW + 5, by + 3, TicketArt.crisp(0.68F), PARCHMENT_PRIMARY);

        if (weakSignal) {
            drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.weak_signal"),
                    cx, by + barH + 3, TUNGSTEN_AMBER);
        }
    }

    // =========================================================================
    // 3. CENTER GIMBAL VIEWFINDER & ARTIFICIAL HORIZON PITCH/ROLL LADDER
    // =========================================================================

    private static void renderCenterGimbalAndHorizon(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            float pitch,
            float rollDeg,
            boolean charging,
            boolean sprinting,
            float lockProg,
            boolean lowMotion
    ) {
        int cx = layout.cx();
        int cy = layout.cy();
        int mainCol = charging ? SIGNAL_VERMILION : (sprinting ? BRASS_HI : BRASS_PRIMARY);

        float rollRad = -rollDeg * Mth.DEG_TO_RAD;
        float cosR = Mth.cos(rollRad);
        float sinR = Mth.sin(rollRad);

        for (int rungDeg : new int[]{-30, -15, 0, 15, 30}) {
            float relDeg = rungDeg - pitch;
            if (Math.abs(relDeg) > 24.0F) continue;
            float offsetY = -relDeg * (layout.compact() ? 1.25F : 1.42F);
            int innerR = rungDeg == 0 ? layout.horizonInnerR() : (layout.horizonInnerR() + 6);
            int outerR = rungDeg == 0 ? layout.horizonOuterR() : (layout.horizonOuterR() - 8);
            int rungCol = rungDeg == 0 ? 0xB8F4D894 : 0x72D0A658;

            for (int side : new int[]{-1, 1}) {
                for (int r = innerR; r <= outerR; r += (rungDeg < 0 ? 4 : 2)) {
                    int px = cx + Math.round(side * r * cosR - offsetY * sinR);
                    int py = cy + Math.round(side * r * sinR + offsetY * cosR);
                    g.fill(px, py, px + 2, py + 1, rungCol);
                }
            }
        }
        poseScaledString(g, font, String.format(Locale.ROOT, "%+03d°", Math.round(-pitch)),
                cx + layout.horizonInnerR() + 2, cy - 9, TicketArt.crisp(0.66F), BRASS_HI);

        int bx = charging ? (layout.gimbalHalfW() - 6) : (sprinting ? (layout.gimbalHalfW() + 4) : layout.gimbalHalfW());
        int by = charging ? (layout.gimbalHalfH() - 5) : (sprinting ? (layout.gimbalHalfH() + 3) : layout.gimbalHalfH());
        int len = layout.compact() ? 9 : 11;

        g.fill(cx - bx, cy - by, cx - bx + len, cy - by + 1, mainCol);
        g.fill(cx - bx, cy - by, cx - bx + 1, cy - by + len, mainCol);
        g.fill(cx + bx - len, cy - by, cx + bx, cy - by + 1, mainCol);
        g.fill(cx + bx - 1, cy - by, cx + bx, cy - by + len, mainCol);
        g.fill(cx - bx, cy + by - 1, cx - bx + len, cy + by, mainCol);
        g.fill(cx - bx, cy + by - len, cx - bx + 1, cy + by, mainCol);
        g.fill(cx + bx - len, cy + by - 1, cx + bx, cy + by, mainCol);
        g.fill(cx + bx - 1, cy + by - len, cx + bx, cy + by, mainCol);

        // Precision brass optical mil-dot crosshairs (open center pixel for unobstructed aiming)
        g.fill(cx - 8, cy, cx - 3, cy + 1, mainCol);
        g.fill(cx + 4, cy, cx + 9, cy + 1, mainCol);
        g.fill(cx, cy - 8, cx + 1, cy - 3, mainCol);
        g.fill(cx, cy + 4, cx + 1, cy + 9, mainCol);
        g.fill(cx - 15, cy, cx - 14, cy + 1, 0x88D0A658);
        g.fill(cx + 15, cy, cx + 16, cy + 1, 0x88D0A658);

        if (charging) {
            drawSmoothArc(g, cx, cy, 15, 17, lockProg, SIGNAL_VERMILION, 0x445A1818);
            drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.locking"),
                    cx, cy - by - 13, SIGNAL_VERMILION);
        }
    }

    // =========================================================================
    // 4. LEFT WING — FLIGHT AVIONICS & SONAR PULSE SCANNER
    // =========================================================================

    private static void renderLeftAvionicsPanel(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            double speedBps,
            double relAlt,
            boolean sprinting,
            int battery,
            int scanCooldownTicks,
            float timeSec,
            boolean lowMotion
    ) {
        int x0 = layout.leftX();
        int y0 = layout.leftY();
        int pw = layout.leftW();
        int ph = layout.leftH();

        drawDualBrassAvionicsHousing(g, x0, y0, pw, ph, 4.0F, BRASS_HI, BRASS_DIM, 0x76D0A658, lowMotion);
        g.fill(x0 + 4, y0 + 14, x0 + pw - 4, y0 + 15, 0x558A6A35);
        poseScaledString(g, font, "AVIONICS", x0 + 8, y0 + 5, TicketArt.crisp(0.68F), BRASS_HI);

        String modeTag = speedBps < 0.35D ? "◈ HOVER" : (sprinting ? "✦ BOOST" : "▸ CRUISE");
        int modeCol = sprinting ? TUNGSTEN_AMBER : (speedBps < 0.35D ? SILVER_PARCHMENT : BRASS_HI);
        poseScaledString(g, font, modeTag, x0 + 8, y0 + 18, TicketArt.crisp(0.78F), modeCol);

        poseScaledString(g, font, String.format(Locale.ROOT, "SPD %.1f m/s", speedBps),
                x0 + 8, y0 + 29, TicketArt.crisp(0.68F), PARCHMENT_PRIMARY);
        poseScaledString(g, font, String.format(Locale.ROOT, "ALT %+.1f m", relAlt),
                x0 + 8, y0 + 39, TicketArt.crisp(0.68F), SILVER_PARCHMENT);

        int divY = y0 + (layout.compact() ? 48 : 51);
        g.fill(x0 + 4, divY, x0 + pw - 4, divY + 1, 0x448A6A35);
        int radarCx = x0 + 15;
        int radarCy = divY + (layout.compact() ? 15 : 17);
        boolean lowBat = DroneRules.isLowBattery(battery);
        boolean ready = !lowBat && battery >= DroneRules.PULSE_SCAN_COST && scanCooldownTicks <= 0;

        int sonarCol = ready ? PHOSPHOR_EMERALD : (lowBat ? SIGNAL_VERMILION : TUNGSTEN_AMBER);
        fillCircle(g, radarCx, radarCy, 8, OPTICAL_RECESS_BG);
        drawSmoothArc(g, radarCx, radarCy, 7, 8,
                scanCooldownTicks > 0 ? (1.0F - (float) scanCooldownTicks / DroneRules.PULSE_SCAN_COOLDOWN_TICKS) : 1.0F,
                sonarCol, TRACK_RECESS_DIM);
        if (ready) {
            float a = lowMotion ? -0.65F : (timeSec * 2.8F);
            for (int r = 1; r <= 6; r++) {
                int sx = radarCx + Math.round(Mth.cos(a) * r);
                int sy = radarCy + Math.round(Mth.sin(a) * r);
                g.fill(sx, sy, sx + 1, sy + 1, PHOSPHOR_EMERALD);
            }
        }

        String scanKey = "[" + DroneOperatorClient.scanKeyLabel() + "]";
        poseScaledString(g, font, "SONAR " + scanKey, x0 + 27, divY + 5, TicketArt.crisp(0.66F), PARCHMENT_PRIMARY);
        String sonarState = lowBat
                ? Component.translatable("hud.habitrain_core.drone.sonar_low").getString()
                : (scanCooldownTicks > 0 ? String.format(Locale.ROOT, "CD %.1fs", scanCooldownTicks / 20.0F)
                : Component.translatable("hud.habitrain_core.drone.sonar_ready").getString());
        poseScaledString(g, font, sonarState, x0 + 27, divY + 15, TicketArt.crisp(0.68F), sonarCol);
    }

    // =========================================================================
    // 5. RIGHT WING — SEGMENTED POWER CORE & SPARE BATTERY CELLS
    // =========================================================================

    private static void renderRightPowerPanel(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            int battery,
            float drainPerSec,
            int spares,
            boolean weakSig,
            float timeSec,
            boolean lowMotion
    ) {
        int x0 = layout.rightX();
        int y0 = layout.rightY();
        int pw = layout.rightW();
        int ph = layout.rightH();

        int pct = DroneRules.batteryPercent(battery);
        boolean low = DroneRules.isLowBattery(battery);
        boolean warnRim = low && (lowMotion || ((int) (timeSec * 3.0F) & 1) == 0);
        int rimTop = warnRim ? SIGNAL_VERMILION : BRASS_HI;
        int rimBot = warnRim ? CRIMSON_DANGER : BRASS_DIM;
        drawDualBrassAvionicsHousing(g, x0, y0, pw, ph, 4.0F, rimTop, rimBot, 0x76D0A658, lowMotion);
        g.fill(x0 + 4, y0 + 14, x0 + pw - 4, y0 + 15, 0x558A6A35);
        poseScaledString(g, font, "POWER", x0 + 8, y0 + 5, TicketArt.crisp(0.68F), BRASS_HI);

        int barColor = low ? SIGNAL_VERMILION : (pct <= 50 ? TUNGSTEN_AMBER : PHOSPHOR_EMERALD);

        int segCount = layout.compact() ? 10 : 12;
        int colX = x0 + pw - 16;
        int colY = y0 + 16;
        for (int seg = 0; seg < segCount; seg++) {
            int sy = colY + (segCount - 1 - seg) * 4;
            boolean lit = pct >= (seg * 100 / segCount + 4);
            g.fill(colX, sy, colX + 10, sy + 3, lit ? barColor : TRACK_RECESS_DIM);
        }

        drawSafeString(g, font, pct + "%", x0 + 6, y0 + 16, barColor);
        String est = drainPerSec > 0.1F
                ? String.format(Locale.ROOT, "EST %02ds", Math.max(0, Math.round(battery / drainPerSec)))
                : "EST --";
        poseScaledString(g, font, est, x0 + 6, y0 + 29, TicketArt.crisp(0.66F), PARCHMENT_PRIMARY);
        String drainTag = String.format(Locale.ROOT, "-%.0f/s%s", drainPerSec, weakSig ? " RF!" : "");
        poseScaledString(g, font, drainTag, x0 + 6, y0 + 39, TicketArt.crisp(0.64F), weakSig ? TUNGSTEN_AMBER : PARCHMENT_MUTED);

        int cellDivY = y0 + ph - 22;
        g.fill(x0 + 4, cellDivY, x0 + pw - 4, cellDivY + 1, 0x448A6A35);
        poseScaledString(g, font, "CELLS", x0 + 6, cellDivY + 7, TicketArt.crisp(0.64F), SILVER_PARCHMENT);
        for (int i = 0; i < DroneRules.MAX_SPARE_BATTERIES; i++) {
            int cxCell = x0 + pw - 36 + i * 11;
            int cyCell = cellDivY + 5;
            boolean filled = i < spares;
            g.fill(cxCell + 2, cyCell - 1, cxCell + 6, cyCell, filled ? BRASS_HI : TRACK_RECESS_DIM);
            g.fill(cxCell, cyCell, cxCell + 8, cyCell + 11, filled ? 0xCC123528 : OPTICAL_RECESS_BG);
            drawBorder(g, cxCell, cyCell, 8, 11, filled ? PHOSPHOR_EMERALD : BRASS_DIM);
            if (filled) {
                g.fill(cxCell + 2, cyCell + 2, cxCell + 6, cyCell + 9, PHOSPHOR_EMERALD);
            }
        }
    }

    // =========================================================================
    // 6. BOTTOM TACTICAL PAYLOAD & INTERACTIVE BRASS KEYCAP CONSOLE
    // =========================================================================

    private static void renderBottomTacticalConsole(
            GuiGraphics g,
            Font font,
            AvionicsLayout layout,
            DronePayloadCategory cat,
            ItemStack payload,
            int battery,
            int scanCooldownTicks,
            int spareBatteries,
            boolean closeHome,
            float timeSec,
            boolean lowMotion
    ) {
        int cx = layout.cx();
        int x0 = layout.payloadX();
        int y0 = layout.payloadY();
        int cardW = layout.payloadW();
        int cardH = layout.payloadH();

        boolean hasItem = cat != null && cat.hasPayload() && payload != null && !payload.isEmpty();
        boolean isLethal = hasItem && cat.isLethal();

        int rimTop = isLethal ? SIGNAL_VERMILION : (hasItem ? TUNGSTEN_AMBER : BRASS_HI);
        int rimBot = isLethal ? CRIMSON_DANGER : BRASS_DIM;
        if (!lowMotion && isLethal && ((int) (timeSec * 3.0F) & 1) == 0) {
            rimTop = 0xFFFF988A;
        }
        drawDualBrassAvionicsHousing(g, x0, y0, cardW, cardH, 3.8F, rimTop, rimBot, 0x7AD0A658, lowMotion);

        int slotSize = layout.compact() ? 21 : 23;
        int slotX = x0 + 5;
        int slotY = y0 + (cardH - slotSize) / 2;
        drawDualBrassAvionicsHousing(g, slotX, slotY, slotSize, slotSize, 2.2F, rimTop, rimBot, 0x66D0A658, lowMotion);

        int textLeft = slotX + slotSize + 6;
        int availTextW = Math.max(80, cardW - (textLeft - x0) - 7);

        if (hasItem) {
            g.renderItem(payload, slotX + (slotSize - 16) / 2, slotY + (slotSize - 16) / 2);
            String itemLabel = DroneMessages.stripCodes(payload.getHoverName().getString());
            if (isLethal) {
                String title = Component.translatable("hud.habitrain_core.drone.payload_lethal_title", itemLabel).getString();
                String warn = Component.translatable("hud.habitrain_core.drone.payload_lethal_sub").getString();
                poseScaledFittedString(g, font, title, textLeft, y0 + 4, availTextW, TicketArt.crisp(0.78F), SIGNAL_VERMILION);
                poseScaledFittedString(g, font, warn, textLeft, y0 + 15, availTextW, TicketArt.crisp(0.68F), PARCHMENT_PRIMARY);
            } else {
                int costPct = DroneRules.batteryPercent(DronePayloadHandler.nonLethalBatteryCost(payload, cat));
                String line1 = Component.translatable("hud.habitrain_core.drone.payload_slot", itemLabel, costPct).getString();
                String line2 = Component.translatable("hud.habitrain_core.drone.payload_reusable").getString();
                poseScaledFittedString(g, font, line1, textLeft, y0 + 4, availTextW, TicketArt.crisp(0.78F), PARCHMENT_PRIMARY);
                poseScaledFittedString(g, font, line2, textLeft, y0 + 15, availTextW, TicketArt.crisp(0.68F), BRASS_HI);
            }
        } else {
            poseScaledCenteredString(g, font, "❖", slotX + slotSize / 2, slotY + (slotSize - 7) / 2, TicketArt.crisp(0.85F), BRASS_PRIMARY);
            String emptyTitle = Component.translatable("hud.habitrain_core.drone.payload_empty").getString();
            String emptySub = Component.translatable("hud.habitrain_core.drone.payload_empty_sub").getString();
            poseScaledFittedString(g, font, emptyTitle, textLeft, y0 + 4, availTextW, TicketArt.crisp(0.78F), PARCHMENT_PRIMARY);
            poseScaledFittedString(g, font, emptySub, textLeft, y0 + 15, availTextW, TicketArt.crisp(0.66F), PARCHMENT_MUTED);
        }

        // Interactive Chamfered Brass Keycap Strip beneath payload console
        boolean scanReady = !DroneRules.isLowBattery(battery)
                && battery >= DroneRules.PULSE_SCAN_COST && scanCooldownTicks <= 0;
        boolean swapReady = closeHome && spareBatteries > 0 && battery < DroneRules.MAX_BATTERY;

        String[] keys = {
                DroneOperatorClient.attackKeyLabel(),
                DroneOperatorClient.useKeyLabel(),
                DroneOperatorClient.scanKeyLabel(),
                DroneOperatorClient.swapBatteryKeyLabel(),
                DroneOperatorClient.foldRecallKeyLabel()
        };
        String[] actions = {
                Component.translatable("hud.habitrain_core.drone.key_fire").getString(),
                Component.translatable("hud.habitrain_core.drone.key_body").getString(),
                Component.translatable("hud.habitrain_core.drone.key_scan").getString(),
                Component.translatable("hud.habitrain_core.drone.key_swap").getString(),
                Component.translatable("hud.habitrain_core.drone.key_recall").getString()
        };
        int[] statesCol = {
                hasItem ? (isLethal ? SIGNAL_VERMILION : TUNGSTEN_AMBER) : PARCHMENT_MUTED,
                BRASS_HI,
                scanReady ? PHOSPHOR_EMERALD : PARCHMENT_MUTED,
                swapReady ? PHOSPHOR_EMERALD : PARCHMENT_MUTED,
                closeHome ? BRASS_HI : PARCHMENT_MUTED
        };

        float keyScale = TicketArt.crisp(layout.compact() ? 0.68F : 0.72F);
        int pillGap = layout.compact() ? 4 : 5;
        int totalW = 0;
        int[] pillWidths = new int[5];
        for (int i = 0; i < 5; i++) {
            pillWidths[i] = Math.round((font.width(keys[i]) + font.width(actions[i])) * keyScale) + 13;
            totalW += pillWidths[i] + (i > 0 ? pillGap : 0);
        }

        int kx = cx - totalW / 2;
        int ky = layout.keycapY();
        for (int i = 0; i < 5; i++) {
            drawBrassKeycapBadge(g, font, kx, ky, pillWidths[i], layout.keycapH(), keys[i], actions[i], statesCol[i], keyScale);
            kx += pillWidths[i] + pillGap;
        }
    }

    private static void drawBrassKeycapBadge(
            GuiGraphics g, Font font, int x, int y, int w, int h, String key, String action, int accent, float scale
    ) {
        drawChamferedPanel(g, x, y, w, h, OPTICAL_GLASS_BOT, (0xAA << 24) | (BRASS_DIM & 0x00FFFFFF));
        int kw = Math.round(font.width(key) * scale) + 6;
        g.fill(x + 1, y + 1, x + kw, y + h - 1, (0x3A << 24) | (accent & 0x00FFFFFF));
        poseScaledString(g, font, key, x + 3, y + 3, scale, PARCHMENT_PRIMARY);
        poseScaledString(g, font, action, x + kw + 3, y + 3, scale, accent);
    }

    // =========================================================================
    // 7. TRANSITION & ALERT OVERLAYS
    // =========================================================================

    private static void renderBootSequenceOverlay(GuiGraphics g, Font font, int cx, int cy, float bootProgress) {
        drawSmoothArc(g, cx, cy, 26, 28, bootProgress, BRASS_HI, TRACK_RECESS_DIM);
        drawSmoothArc(g, cx, cy, 32, 33, 1.0F - bootProgress * 0.5F, 0x88D0A658, 0x00000000);
        poseScaledCenteredString(g, font,
                Component.translatable("hud.habitrain_core.drone.booting").getString(),
                cx, cy - 46, TicketArt.crisp(0.85F), BRASS_HI);
        poseScaledCenteredString(g, font,
                String.format(Locale.ROOT, "NOCTURNAL OPTICS // SYNC %d%%", Math.round(bootProgress * 100.0F)),
                cx, cy + 38, TicketArt.crisp(0.68F), BRASS_PRIMARY);
    }

    private static void renderUnboxingHud(
            GuiGraphics g, Font font, int cx, int h, DroneStatePayload state, float partialTick, boolean lowMotion
    ) {
        float remTicks = Math.max(0.0F, state.transitionTicks() - partialTick);
        float progress = Mth.clamp(1.0F - remTicks / (float) DroneRules.UNBOX_TICKS, 0.0F, 1.0F);

        int pw = 208;
        int ph = 23;
        int x0 = cx - pw / 2;
        int y0 = h - 68;
        drawDualBrassAvionicsHousing(g, x0, y0, pw, ph, 3.5F, BRASS_HI, BRASS_DIM, 0x7AD0A658, lowMotion);
        poseScaledCenteredString(g, font,
                Component.translatable("hud.habitrain_core.drone.unboxing", Math.round(progress * 100.0F)).getString(),
                cx, y0 + 4, TicketArt.crisp(0.78F), BRASS_HI);
        int barX = x0 + 12;
        int barW = pw - 24;
        g.fill(barX, y0 + 15, barX + barW, y0 + 18, TRACK_RECESS_DIM);
        g.fill(barX, y0 + 15, barX + Math.round(barW * progress), y0 + 18, PHOSPHOR_EMERALD);
    }

    private static void renderBatterySwapHud(
            GuiGraphics g, Font font, int cx, int cy, DroneStatePayload state, float partialTick, boolean lowMotion
    ) {
        float remTicks = Math.max(0.0F, state.transitionTicks() - partialTick);
        float progress = Mth.clamp(1.0F - remTicks / DroneRules.BATTERY_SWAP_TICKS, 0.0F, 1.0F);
        fillCircle(g, cx, cy, 24, OPTICAL_GLASS_BOT);
        drawSmoothArc(g, cx, cy, 21, 24, progress, PHOSPHOR_EMERALD, TRACK_RECESS_DIM);
        drawSafeCenteredString(g, font, Component.literal(Math.round(progress * 100.0F) + "%"), cx, cy - 4, BRASS_HI);

        drawDualBrassAvionicsHousing(g, cx - 82, cy + 30, 164, 16, 3.0F, PHOSPHOR_EMERALD, BRASS_DIM, 0x7263C795, lowMotion);
        drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.swapping",
                String.format(Locale.ROOT, "%.1f", remTicks / 20.0F)), cx, cy + 34, PARCHMENT_PRIMARY);
    }

    private static void renderSignalLostScreen(GuiGraphics g, Font font, int cx, int cy, float timeSec, boolean lowMotion) {
        DroneShaders.renderFpvOverlay(g, timeSec, 1.0F, 0.92F, 1.0F);
        int pw = 286;
        int ph = 52;
        drawDualBrassAvionicsHousing(g, cx - pw / 2, cy - ph / 2, pw, ph, 4.5F, SIGNAL_VERMILION, CRIMSON_DANGER, 0x99E86A64, lowMotion);
        drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.signal_lost"), cx, cy - 15, SIGNAL_VERMILION);
        drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.signal_lost_sub"), cx, cy + 4, PARCHMENT_PRIMARY);
    }

    private static void renderBodyProximityAlert(
            GuiGraphics g, Font font, int w, int h, int cx, float timeSec, boolean lowMotion
    ) {
        int alpha = lowMotion ? 160 : (115 + (int) (80 * Math.abs(Mth.sin(timeSec * 4.5F))));
        int vermilionRim = (alpha << 24) | (SIGNAL_VERMILION & 0x00FFFFFF);
        g.fill(0, 0, w, 2, vermilionRim);
        g.fill(0, h - 2, w, h, vermilionRim);
        g.fill(0, 2, 2, h - 2, vermilionRim);
        g.fill(w - 2, 2, w, h - 2, vermilionRim);
        drawDualBrassAvionicsHousing(g, cx - 106, 43, 212, 15, 3.0F, SIGNAL_VERMILION, CRIMSON_DANGER, 0x88E86A64, lowMotion);
        drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.body_danger"), cx, 47, PARCHMENT_PRIMARY);
    }

    private static void renderLowBatteryReturnGuide(
            GuiGraphics g, Font font, int cx, int cy,
            double droneX, double droneZ, double homeX, double homeZ,
            float currentYaw, float timeSec, boolean lowMotion
    ) {
        double dx = homeX - droneX;
        double dz = homeZ - droneZ;
        float targetYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float relAngleRad = Mth.wrapDegrees(targetYaw - currentYaw) * Mth.DEG_TO_RAD;

        int radiusX = Math.min(cx - 88, 108);
        int radiusY = Math.min(cy - 54, 68);
        int ax = cx + Math.round(Mth.sin(relAngleRad) * radiusX);
        int ay = cy - Math.round(Mth.cos(relAngleRad) * radiusY);
        int col = lowMotion
                ? SIGNAL_VERMILION
                : (((int) (timeSec * 3.5F) & 1) == 0 ? SIGNAL_VERMILION : TUNGSTEN_AMBER);
        drawSafeCenteredString(g, font, Component.translatable("hud.habitrain_core.drone.low_bat_return"), ax, ay, col);
    }

    // =========================================================================
    // DRAWING PRIMITIVES (CHAMFER_INSET_K DUAL-BRASS HOUSINGS & >= 8 TEXT GUARD)
    // =========================================================================

    private static void drawDualBrassAvionicsHousing(
            GuiGraphics g, float x, float y, float w, float h, float cut,
            int outerBrassTop, int outerBrassBot, int innerBrass, boolean lowMotion
    ) {
        GuiGeo geo = GuiGeo.begin(g);
        try {
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo, x, y, w, h, cut,
                    OPTICAL_GLASS_TOP, OPTICAL_GLASS_BOT,
                    outerBrassTop, outerBrassBot, innerBrass,
                    1.0F, lowMotion);
        } finally {
            geo.end();
        }
    }

    private static void fillCircle(GuiGraphics g, int cx, int cy, int r, int argb) {
        if ((argb >>> 24) == 0 || r <= 0) return;
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        float rf = r + 0.5F;
        for (int i = 0; i < CIRCLE_SEGS; i += 2) {
            vc.addVertex(mat, cx, cy, 0.0F).setColor(argb);
            vc.addVertex(mat, cx + CIRCLE_COS[i] * rf, cy + CIRCLE_SIN[i] * rf, 0.0F).setColor(argb);
            vc.addVertex(mat, cx + CIRCLE_COS[i + 1] * rf, cy + CIRCLE_SIN[i + 1] * rf, 0.0F).setColor(argb);
            vc.addVertex(mat, cx + CIRCLE_COS[i + 2] * rf, cy + CIRCLE_SIN[i + 2] * rf, 0.0F).setColor(argb);
        }
    }

    private static void drawSmoothArc(GuiGraphics g, int cx, int cy, int rInner, int rOuter, float progress, int activeCol, int dimCol) {
        int lit = Math.round(Mth.clamp(progress, 0.0F, 1.0F) * ARC_STEPS);
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        float r0 = Math.max(0.0F, rInner);
        float r1 = rOuter + 1.0F;
        for (int i = 0; i < ARC_STEPS; i++) {
            int col = i < lit ? activeCol : dimCol;
            if ((col >>> 24) == 0) continue;
            float c0 = ARC_COS[i], s0 = ARC_SIN[i];
            float c1 = ARC_COS[i + 1], s1 = ARC_SIN[i + 1];
            vc.addVertex(mat, cx + c0 * r0, cy + s0 * r0, 0.0F).setColor(col);
            vc.addVertex(mat, cx + c0 * r1, cy + s0 * r1, 0.0F).setColor(col);
            vc.addVertex(mat, cx + c1 * r1, cy + s1 * r1, 0.0F).setColor(col);
            vc.addVertex(mat, cx + c1 * r0, cy + s1 * r0, 0.0F).setColor(col);
        }
    }

    private static void drawChamferedPanel(GuiGraphics g, int x, int y, int w, int h, int bgCol, int borderCol) {
        g.fill(x + 2, y, x + w - 2, y + h, bgCol);
        g.fill(x, y + 2, x + 2, y + h - 2, bgCol);
        g.fill(x + w - 2, y + 2, x + w, y + h - 2, bgCol);

        g.fill(x + 2, y, x + w - 2, y + 1, borderCol);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, borderCol);
        g.fill(x, y + 2, x + 1, y + h - 2, borderCol);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, borderCol);
        g.fill(x + 1, y + 1, x + 2, y + 2, borderCol);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, borderCol);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, borderCol);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, borderCol);
    }

    private static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int col) {
        g.fill(x, y, x + w, y + 1, col);
        g.fill(x, y + h - 1, x + w, y + h, col);
        g.fill(x, y, x + 1, y + h, col);
        g.fill(x + w - 1, y, x + w, y + h, col);
    }

    private static void drawSafeString(GuiGraphics g, Font font, String text, int x, int y, int color) {
        if (NocturnalMotion.isSafeTextAlpha(color)) {
            g.drawString(font, text, x, y, color, true);
        }
    }

    private static void drawSafeCenteredString(GuiGraphics g, Font font, Component text, int cx, int y, int color) {
        if (NocturnalMotion.isSafeTextAlpha(color)) {
            g.drawCenteredString(font, text, cx, y, color);
        }
    }

    private static void poseScaledString(GuiGraphics g, Font font, String text, int x, int y, float scale, int color) {
        if (!NocturnalMotion.isSafeTextAlpha(color)) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(font, text, 0, 0, color, true);
        g.pose().popPose();
    }

    private static void poseScaledFittedString(
            GuiGraphics g, Font font, String text, int x, int y, int maxWidthPx, float scale, int color
    ) {
        if (!NocturnalMotion.isSafeTextAlpha(color)) {
            return;
        }
        int maxUnscaled = Math.max(24, Math.round(maxWidthPx / Math.max(0.25F, scale)));
        String fitted = font.plainSubstrByWidth(text, maxUnscaled);
        poseScaledString(g, font, fitted, x, y, scale, color);
    }

    private static void poseScaledCenteredString(GuiGraphics g, Font font, String text, int cx, int y, float scale, int color) {
        if (!NocturnalMotion.isSafeTextAlpha(color)) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(cx, y, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(font, text, Math.round(-font.width(text) / 2.0F), 0, color, true);
        g.pose().popPose();
    }
}
