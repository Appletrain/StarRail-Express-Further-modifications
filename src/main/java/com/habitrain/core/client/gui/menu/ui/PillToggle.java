package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.LightMotion;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nocturnal Sleeper console toggle: recessed velvet/wax track + damped {@link NocturnalMotion.Spring1D}
 * Antique Brushed Brass thumb paddle (short interpolation under F6).
 */
public final class PillToggle {
    public static final float SPRING_OMEGA = 28.0f;
    public static final float SPRING_ZETA = 0.86f;

    private static final class ToggleSpringState {
        final NocturnalMotion.Spring1D spring;
        boolean lastTarget;
        long lastMs;

        ToggleSpringState(boolean initialOn, long nowMs) {
            this.spring = new NocturnalMotion.Spring1D(initialOn ? 1.0f : 0.0f);
            this.lastTarget = initialOn;
            this.lastMs = nowMs;
        }
    }

    private static final Map<Long, ToggleSpringState> SPRINGS = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, ToggleSpringState> eldest) {
            return size() > 96;
        }
    };

    private PillToggle() {}

    /**
     * Pure deterministic spring step exposed for JUnit verification of {@code <= 2ms} sub-stepped
     * thumb convergence and instant snap.
     */
    public static float stepThumbSpring(NocturnalMotion.Spring1D spring, boolean on, float dtSec, boolean lowMotion) {
        return Mth.clamp(spring.step(on ? 1.0f : 0.0f, dtSec, SPRING_OMEGA, SPRING_ZETA, lowMotion), 0.0f, 1.0f);
    }

    public static void render(GuiGraphics g, Font font, int x, int y, int w, int h,
                              boolean on, String onText, String offText) {
        long now = Util.getMillis();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        long key = (((long) x) << 32) ^ (y & 0xFFFFFFFFL);
        ToggleSpringState state = SPRINGS.get(key);
        if (state == null || now - state.lastMs > 450L) {
            state = new ToggleSpringState(on, now);
            SPRINGS.put(key, state);
        } else {
            float dt = Mth.clamp((now - state.lastMs) / 1000.0f, 0.0f, 0.1f);
            state.lastMs = now;
            state.lastTarget = on;
            if (LightMotion.enabled()) LightMotion.approach(state.spring, on ? 1 : 0, dt);
            else stepThumbSpring(state.spring, on, dt, lowMotion);
        }

        float t = Mth.clamp(state.spring.pos(), 0.0f, 1.0f);
        int trackW = Math.min(32, Math.max(24, w / 4));
        int trackH = Math.min(13, Math.max(10, h - 4));
        int trackY = y + (h - trackH) / 2;

        int trackTop = GuiGeo.lerpColor(MenuTheme.VELVET_WELL_TOP, MenuTheme.BG_ENABLED, t);
        int trackBot = GuiGeo.lerpColor(MenuTheme.VELVET_WELL_BOT, 0xFF0A1B16, t);
        int bdrTop = GuiGeo.lerpColor(MenuTheme.BRASS_DIM, MenuTheme.EMERALD_WAX, t);
        int bdrBot = GuiGeo.lerpColor(MenuTheme.BRASS_DARK, MenuTheme.BRASS_MID, t);

        float knobW = Math.max(9.0f, trackH - 2.0f);
        float knobH = trackH - 3.0f;
        float travel = Math.max(0.0f, trackW - knobW - 3.0f);
        float knobX = x + 1.5f + travel * t;
        float knobY = trackY + 1.5f;

        int knobTop = GuiGeo.lerpColor(0xFF2B354C, MenuTheme.EMERALD_WAX, t);
        int knobBot = GuiGeo.lerpColor(0xFF171E2E, 0xFF2D7C59, t);

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, trackY, trackW, trackH, 2.2f, trackTop, trackBot);
        NocturnalMotion.drawMiteredChamferRing(geo, x, trackY, trackW, trackH, 2.2f, 0.8f, bdrTop, bdrBot);

        NocturnalMotion.drawMiteredChamferFill(geo, knobX, knobY, knobW, knobH, 1.6f, knobTop, knobBot);
        NocturnalMotion.drawMiteredChamferRing(geo, knobX, knobY, knobW, knobH, 1.6f, 0.7f,
                MenuTheme.BRASS_HI, MenuTheme.BRASS_DIM);
        float gripX = knobX + knobW * 0.5f;
        geo.rect(gripX - 0.45f, knobY + 2.0f, gripX + 0.45f, knobY + knobH - 2.0f, 0xB0050911);
        geo.end();

        String rawText = on ? onText : offText;
        String text = font.plainSubstrByWidth(rawText == null ? "" : rawText, Math.max(1, w - trackW - 7));
        int textX = x + trackW + 7;
        g.drawString(font, text, textX, y + (h - font.lineHeight) / 2,
                on ? MenuTheme.TEXT_PRIMARY : MenuTheme.TEXT_SECONDARY, false);
    }

    public static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return MenuTheme.inBounds(mx, my, x, y, w, h);
    }
}
