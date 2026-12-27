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

import java.util.Arrays;

/**
 * Secondary Nocturnal Brass navigation bar with {@code <= 2ms} sub-stepped {@link NocturnalMotion.Spring1D}
 * sliding indicator bezel and warm 2700K Tungsten underline ({@code 0ms} snap on initial open or {@code F6}).
 */
public class SubTabBar {
    public static final int H = 22;
    public static final float INDICATOR_OMEGA = 28.0f;
    public static final float INDICATOR_ZETA = 0.88f;

    private final String[] labels;
    private final int[] accents;
    private final NocturnalMotion.Spring1D indicatorX = new NocturnalMotion.Spring1D(0.0f);
    private final NocturnalMotion.Spring1D indicatorW = new NocturnalMotion.Spring1D(0.0f);
    private boolean springInitialized;
    private long lastFrameMs = -1L;

    public SubTabBar(String[] labels, int[] accents) {
        this.labels = labels;
        this.accents = accents;
    }

    public SubTabBar(String[] labels, int accent) {
        this.labels = labels;
        this.accents = new int[labels.length];
        Arrays.fill(this.accents, accent);
    }

    public int getHeight() { return H; }
    public int count() { return labels.length; }
    public float indicatorXForTest() { return indicatorX.pos(); }
    public float indicatorWForTest() { return indicatorW.pos(); }

    /** Pure spring advancement helper exposed for JUnit verification without GUI graphics. */
    public void stepIndicatorForTest(float targetX, float targetW, float dtSec, boolean lowMotion) {
        if (!springInitialized || lowMotion) {
            springInitialized = true;
            indicatorX.snap(targetX);
            indicatorW.snap(targetW);
            return;
        }
        indicatorX.step(targetX, dtSec, INDICATOR_OMEGA, INDICATOR_ZETA, false);
        indicatorW.step(targetW, dtSec, INDICATOR_OMEGA, INDICATOR_ZETA, false);
    }

    /** Returns hovered tab index ({@code -1} if none). */
    public int render(GuiGraphics g, Font font, int x, int y, int w, int selected, int mx, int my) {
        if (labels.length == 0 || w <= 0) return -1;
        int gap = w < labels.length * 72 ? 2 : 4;
        int available = Math.max(labels.length, w - (labels.length - 1) * gap);
        int tabW = Math.max(18, Math.min(128, available / labels.length));

        int clampedSel = Mth.clamp(selected, 0, labels.length - 1);
        float targetX = x + clampedSel * (tabW + gap);
        float targetW = tabW;

        long now = Util.getMillis();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (!springInitialized || now - lastFrameMs > 400L) {
            springInitialized = true;
            indicatorX.snap(targetX);
            indicatorW.snap(targetW);
        } else {
            float dt = Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
            if (LightMotion.enabled()) {
                LightMotion.approach(indicatorX, targetX, dt);
                LightMotion.approach(indicatorW, targetW, dt);
            } else {
                indicatorX.step(targetX, dt, INDICATOR_OMEGA, INDICATOR_ZETA, lowMotion);
                indicatorW.step(targetW, dt, INDICATOR_OMEGA, INDICATOR_ZETA, lowMotion);
            }
        }
        lastFrameMs = now;

        int hit = -1;
        GuiGeo geo = GuiGeo.begin(g);
        for (int i = 0; i < labels.length; i++) {
            int tx = x + i * (tabW + gap);
            boolean hover = MenuTheme.inBounds(mx, my, tx, y, tabW, H);
            if (hover) hit = i;
            boolean sel = i == clampedSel;
            int topBg = hover && !sel ? MenuTheme.BG_ROW_HOVER : MenuTheme.VELVET_WELL_TOP;
            int botBg = hover && !sel ? MenuTheme.BG_PANEL : MenuTheme.VELVET_WELL_BOT;
            NocturnalMotion.drawMiteredChamferFill(geo, tx, y, tabW, H, 2.8f, topBg, botBg);
            NocturnalMotion.drawMiteredChamferRing(geo, tx, y, tabW, H, 2.8f, 0.7f,
                    hover ? MenuTheme.BRASS_MID : MenuTheme.BRASS_DARK, 0xAA352A18);
        }

        // Sliding Spring1D Antique Brass & Warm 2700K Tungsten active bezel + underline
        float ix = indicatorX.pos();
        float iw = Math.max(8.0f, indicatorW.pos());
        int activeAccent = accents[clampedSel];
        NocturnalMotion.drawMiteredChamferFill(geo, ix, y, iw, H, 2.8f,
                0xE6222E4D, 0xEE131B31);
        NocturnalMotion.drawMiteredChamferRing(geo, ix, y, iw, H, 2.8f, 0.95f,
                MenuTheme.BRASS_HI, activeAccent);
        NocturnalMotion.drawMiteredChamferFill(geo, ix + 3.0f, y + H - 2.6f, Math.max(2.0f, iw - 6.0f), 1.8f, 0.8f,
                MenuTheme.BRASS_HI, activeAccent);
        geo.end();

        for (int i = 0; i < labels.length; i++) {
            int tx = x + i * (tabW + gap);
            boolean sel = i == clampedSel;
            boolean hover = i == hit;
            String visibleLabel = font.plainSubstrByWidth(labels[i], Math.max(4, tabW - 8));
            int textCol = sel ? MenuTheme.BRASS_HI : (hover ? MenuTheme.TEXT_PRIMARY : MenuTheme.TEXT_SECONDARY);
            g.drawString(font, visibleLabel, tx + (tabW - font.width(visibleLabel)) / 2,
                    y + (H - font.lineHeight) / 2, textCol, false);
        }
        return hit;
    }
}
