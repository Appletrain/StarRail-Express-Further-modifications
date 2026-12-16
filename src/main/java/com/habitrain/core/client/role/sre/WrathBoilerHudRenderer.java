package com.habitrain.core.client.role.sre;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.NocturnalMotion.Spring1D;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Round 07 sculpted Dark-Oxblood &amp; Dual Antique-Brass Wrath Boiler Gauge HUD for {@code sin_wrath}.
 *
 * <p>Replaces the legacy raw two-line {@code drawString} readout with a chamfered
 * ({@link NocturnalMotion#CHAMFER_INSET_K}) pressure-boiler instrument plaque featuring:
 * <ul>
 *   <li>Faceted crimson-amber emblem + {@code 1.0f} integer-pixel localized Wrath header &amp; stack pill;</li>
 *   <li>{@link Spring1D}-smoothed molten-amber &rarr; volcanic-crimson graduated boiler pressure tube;</li>
 *   <li>Restrained warm-crimson ignition border pulse when berserk is active/ready, clamping to a strictly
 *       static high-contrast crimson-brass frame when {@code F6} low-motion mode is enabled.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class WrathBoilerHudRenderer {

    public static final int OXBLOOD_TOP = 0xF21C0A10;
    public static final int OXBLOOD_BOT = 0xF60B0508;
    public static final int BRASS_HI = 0xFFF4D894;
    public static final int BRASS_LO = 0xFF8A6A35;
    public static final int MOLTEN_AMBER = 0xFFE6A945;
    public static final int VOLCANIC_CRIMSON = 0xFFE84C42;
    public static final int STATIC_BERSERK_HI = 0xFFFF9678;
    public static final int STATIC_BERSERK_LO = 0xFFB83A38;

    public static final String KEY_WRATH_TITLE = "hud.habitrain_core.sin_wrath.title";
    public static final String KEY_WRATH_STACK_BADGE = "hud.habitrain_core.sin_wrath.stack_badge";
    public static final String KEY_WRATH_BERSERK = "hud.habitrain_core.sin_wrath.berserk";
    public static final String KEY_WRATH_PROGRESS = "hud.habitrain_core.sin_wrath.progress";

    private static final float PRESSURE_SPRING_OMEGA = 24.0f;
    private static final float PRESSURE_SPRING_ZETA = 0.88f;

    private static final Spring1D PRESSURE_SPRING = new Spring1D(0.0f);
    private static boolean springInitialized;
    private static long lastFrameMs = -1L;
    @Nullable
    private static AuditWrathState auditState;

    private WrathBoilerHudRenderer() {
    }

    public record WrathLayout(
            boolean compact,
            int x,
            int y,
            int w,
            int h,
            int barX,
            int barY,
            int barW,
            int barH
    ) {
        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }
    }

    public record AuditWrathState(
            int rage,
            int effectStacks,
            int berserkProgress,
            int berserkThreshold,
            int berserkTriggers,
            boolean berserkActive
    ) {
    }

    /**
     * Pure layout solver keeping clean clearance above the bottom hotbar ({@code y < guiH - 26})
     * and inside the right viewport margin across both {@code 640x360} and {@code 480x270}.
     */
    public static WrathLayout solveLayout(int guiW, int guiH) {
        int safeW = Math.max(320, guiW);
        int safeH = Math.max(200, guiH);
        boolean compact = safeW <= 500 || safeH <= 285;
        int rightMargin = compact ? 8 : 10;
        int w = compact ? 128 : 144;
        int h = 38;
        int x = safeW - rightMargin - w;
        int bottomY = safeH - (compact ? 28 : 42);
        int y = Math.max(56, bottomY - h);
        int barX = x + 7;
        int barY = y + 16;
        int barW = w - 14;
        int barH = 5;
        return new WrathLayout(compact, x, y, w, h, barX, barY, barW, barH);
    }

    public static float evaluateIgnitionPulse(long nowMs, boolean berserkReadyOrActive, boolean lowMotion) {
        if (!berserkReadyOrActive) {
            return 0.0f;
        }
        if (lowMotion) {
            return 1.0f;
        }
        double rad = 2.0 * Math.PI * 0.78 * (nowMs / 1000.0);
        return 0.5f + 0.5f * (float) Math.sin(rad);
    }

    public static float computeTargetPressureRatio(
            int berserkProgress, int berserkThreshold, int effectStacks, boolean berserkActive) {
        if (berserkActive) {
            return 1.0f;
        }
        int safeThreshold = Math.max(1, berserkThreshold);
        float thresholdRatio = Math.clamp(berserkProgress / (float) safeThreshold, 0.0f, 1.0f);
        float stackBaseline = Math.clamp(effectStacks / 3.0f, 0.0f, 1.0f) * 0.28f;
        return Math.clamp(Math.max(thresholdRatio, stackBaseline), 0.0f, 1.0f);
    }

    public static void setAuditState(@Nullable AuditWrathState state) {
        auditState = state;
        springInitialized = false;
    }

    public static void clearAuditState() {
        auditState = null;
        reset();
    }

    public static boolean hasAuditState() {
        return auditState != null;
    }

    public static void reset() {
        springInitialized = false;
        lastFrameMs = -1L;
        PRESSURE_SPRING.snap(0.0f);
    }

    public static void render(GuiGraphics g) {
        if (g == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null || mc.options.hideGui) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.screen instanceof LimitedInventoryScreen) {
            return;
        }

        AuditWrathState override = auditState;
        int rage;
        int stacks;
        int progress;
        int threshold;
        int triggers;
        boolean berserkActive;

        if (override != null) {
            rage = Math.max(0, override.rage());
            stacks = Math.max(0, override.effectStacks());
            progress = Math.max(0, override.berserkProgress());
            threshold = Math.max(1, override.berserkThreshold());
            triggers = Math.max(0, override.berserkTriggers());
            berserkActive = override.berserkActive();
        } else {
            if (player.isSpectator() || !HabiRoles.isHabiRole(player, SevenSins.WRATH)) {
                return;
            }
            WrathComponent wrath = WrathComponent.KEY.get(player);
            if (wrath == null) {
                return;
            }
            rage = wrath.getRage();
            stacks = wrath.getEffectStacks();
            progress = wrath.getBerserkProgress();
            threshold = Math.max(1, wrath.getBerserkThreshold());
            triggers = wrath.getBerserkTriggers();
            berserkActive = wrath.isBerserkActive();
        }

        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        long nowMs = Util.getMillis();
        float dtSec = lastFrameMs < 0L
                ? 0.016f
                : Math.clamp((nowMs - lastFrameMs) / 1000.0f, 0.001f, Spring1D.MAX_FRAME_DT_SEC);
        lastFrameMs = nowMs;

        float targetRatio = computeTargetPressureRatio(progress, threshold, stacks, berserkActive);
        float fillRatio;
        if (!springInitialized || lowMotion) {
            PRESSURE_SPRING.snap(targetRatio);
            springInitialized = true;
            fillRatio = targetRatio;
        } else {
            fillRatio = Math.clamp(
                    PRESSURE_SPRING.step(targetRatio, dtSec, PRESSURE_SPRING_OMEGA, PRESSURE_SPRING_ZETA, false),
                    0.0f, 1.0f);
        }

        WrathLayout layout = solveLayout(g.guiWidth(), g.guiHeight());
        Font font = mc.font;
        boolean hotState = berserkActive || progress >= threshold;
        float pulse = evaluateIgnitionPulse(nowMs, hotState, lowMotion);

        int outerTop;
        int outerBot;
        int innerTrim;
        if (hotState) {
            if (lowMotion) {
                outerTop = STATIC_BERSERK_HI;
                outerBot = STATIC_BERSERK_LO;
                innerTrim = 0xB8E86A64;
            } else {
                outerTop = GuiGeo.lerpColor(BRASS_HI, 0xFFFF7A66, 0.45f + 0.55f * pulse);
                outerBot = GuiGeo.lerpColor(BRASS_LO, STATIC_BERSERK_LO, 0.50f + 0.50f * pulse);
                innerTrim = GuiGeo.lerpColor(0x88C88448, 0xCCE85A4F, pulse);
            }
        } else {
            outerTop = BRASS_HI;
            outerBot = BRASS_LO;
            innerTrim = 0x84C88448;
        }

        Component stackComp = Component.translatable(KEY_WRATH_STACK_BADGE, Integer.toString(rage));
        int badgeW = font.width(stackComp) + 8;
        int badgeH = 11;
        int badgeX = layout.right() - 6 - badgeW;
        int badgeY = layout.y() + 3;

        GuiGeo geo = GuiGeo.begin(g);
        try {
            // 1. Chamfered Dark-Oxblood & Dual Antique-Brass Boiler Plaque (CHAMFER_INSET_K = 0.58578644f)
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo, layout.x(), layout.y(), layout.w(), layout.h(), 4.0f,
                    OXBLOOD_TOP, OXBLOOD_BOT, outerTop, outerBot, innerTrim, 1.0f, lowMotion);

            int crownCol = hotState ? 0x34FF6B5B : 0x24E6A945;
            NocturnalMotion.drawChamferTopCrown(
                    geo, layout.x(), layout.y(), layout.w(), 4.0f, 1.0f, 3.5f, crownCol, 0x00000000);

            // 2. Faceted crimson-amber boiler emblem setting on top-left
            float emCx = layout.x() + 10.0f;
            float emCy = layout.y() + 8.5f;
            NocturnalMotion.drawMiteredChamferFill(
                    geo, emCx - 4.0f, emCy - 4.0f, 8.0f, 8.0f, 1.8f, 0xD8080306, 0xE812070B);
            geo.diamond(emCx, emCy, 3.6f, hotState ? 0x99FF5247 : 0x80E6A945);
            geo.diamond(emCx, emCy, 2.4f, hotState ? VOLCANIC_CRIMSON : MOLTEN_AMBER);
            geo.diamond(emCx, emCy - 0.25f, 1.0f, 0xEEFFF2D6);

            // 3. Right rage-stack wax badge
            int pillTop = hotState ? 0xB84A1218 : 0xA82B141A;
            int pillBot = hotState ? 0xCC2D090D : 0xC0190A0E;
            int pillRim = hotState ? 0xCCF28B66 : 0xAA8A6A35;
            NocturnalMotion.drawMiteredChamferFill(geo, badgeX, badgeY, badgeW, badgeH, 2.0f, pillTop, pillBot);
            NocturnalMotion.drawMiteredChamferRing(geo, badgeX, badgeY, badgeW, badgeH, 2.0f, 0.75f, pillRim, pillRim);

            // 4. Graduated Molten-Amber -> Volcanic-Crimson Boiler Pressure Tube
            int bx = layout.barX();
            int by = layout.barY();
            int bw = layout.barW();
            int bh = layout.barH();
            geo.rect(bx - 0.75f, by - 0.75f, bx + bw + 0.75f, by + bh + 0.75f, 0xAA5A3828);
            geo.rect(bx, by, bx + bw, by + bh, 0xE6070306);

            float filledW = bw * fillRatio;
            if (filledW >= 0.8f) {
                int rightFillCol = GuiGeo.lerpColor(MOLTEN_AMBER, VOLCANIC_CRIMSON,
                        hotState ? 1.0f : Math.clamp(fillRatio * 1.15f, 0.25f, 1.0f));
                geo.rectH(bx, by, bx + filledW, by + bh, MOLTEN_AMBER, rightFillCol);
                geo.rect(bx, by, bx + filledW, by + 1.2f, 0x54FFF2D0);
            }

            // Boiler tube graduation ticks (up to 6 segments)
            int segments = Math.clamp(threshold, 2, 6);
            for (int s = 1; s < segments; s++) {
                float tickX = bx + (bw * s) / (float) segments;
                geo.rect(tickX - 0.4f, by, tickX + 0.4f, by + bh, 0x8814080C);
            }
        } finally {
            geo.end();
        }

        // 5. Crisp 1.0f integer-pixel typography (strictly >= 8 alpha)
        int titleX = layout.x() + 17;
        int availTitleW = Math.max(24, badgeX - 4 - titleX);
        String rawTitle = Component.translatable(KEY_WRATH_TITLE).getString();
        String fittedTitle = font.plainSubstrByWidth(rawTitle, availTitleW);
        int titleCol = 0xFFF4EAD2;
        if (NocturnalMotion.isSafeTextAlpha(titleCol)) {
            g.drawString(font, fittedTitle, titleX, layout.y() + 5, titleCol, true);
        }

        int badgeTextCol = hotState ? 0xFFFFDFC8 : BRASS_HI;
        if (NocturnalMotion.isSafeTextAlpha(badgeTextCol)) {
            g.drawString(font, stackComp, badgeX + 4, badgeY + 2, badgeTextCol, false);
        }

        String rawStatus = (berserkActive
                ? Component.translatable(KEY_WRATH_BERSERK, Integer.toString(Math.max(1, triggers)))
                : Component.translatable(KEY_WRATH_PROGRESS, Integer.toString(progress), Integer.toString(threshold)))
                .getString();
        String fittedStatus = font.plainSubstrByWidth(rawStatus, Math.max(24, layout.barW() - 2));
        int statusCol = berserkActive ? 0xFFFF9684 : 0xFFDCCAB2;
        if (NocturnalMotion.isSafeTextAlpha(statusCol)) {
            g.drawString(font, fittedStatus, layout.barX() + 2, layout.y() + 25, statusCol, true);
        }
    }
}
