package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Nocturnal Sleeper chamfered brass track + Warm 2700K Tungsten fill + tactile brass vernier thumb.
 */
public class SliderRow {
    private static final int SLIDER_H = 13;
    private final float min, max, step;
    private boolean dragging;
    private int x, y, w;

    public SliderRow(float min, float max, float step) {
        this.min = min;
        this.max = max;
        this.step = step;
    }

    /** Renders chamfered brass track, warm tungsten fill, calibration ticks, vernier thumb &amp; readout. */
    public float render(GuiGraphics g, Font font, int x, int y, int w, float value) {
        this.x = x;
        this.y = y;
        this.w = Math.max(24, w);
        int trackTop = y + (SLIDER_H - 5) / 2;
        int trackH = 5;
        float pct = Mth.clamp((value - min) / Math.max(1.0e-4f, max - min), 0.0f, 1.0f);
        int tx = x + Math.round(pct * this.w);

        GuiGeo geo = GuiGeo.begin(g);
        // Chamfered recessed velvet track + sunken brass lip
        NocturnalMotion.drawMiteredChamferFill(geo, x, trackTop, this.w, trackH, 1.6f,
                MenuTheme.VELVET_WELL_TOP, MenuTheme.VELVET_WELL_BOT);
        if (pct > 0.002f) {
            float fillW = Math.max(2.0f, tx - x);
            NocturnalMotion.drawMiteredChamferFill(geo, x + 0.5f, trackTop + 0.5f,
                    Math.min(this.w - 1.0f, fillW), trackH - 1.0f, 1.2f,
                    MenuTheme.BRASS_HI, MenuTheme.TUNGSTEN_GOLD);
        }
        NocturnalMotion.drawMiteredChamferRing(geo, x, trackTop, this.w, trackH, 1.6f, 0.75f,
                dragging ? MenuTheme.BRASS_HI : MenuTheme.BRASS_DIM, MenuTheme.BRASS_DARK);

        // Vernier graduation ticks below track
        int trackBot = trackTop + trackH;
        for (int p = 10; p <= 80; p += 10) {
            float pf = (p / 100.0f - min) / Math.max(1.0e-4f, max - min);
            if (pf < 0.0f || pf > 1.0f) continue;
            int px = x + Math.round(pf * this.w);
            boolean major = (p == 50);
            geo.rect(px, trackBot + 1.5f, px + 0.9f, trackBot + 1.5f + (major ? 4.5f : 2.5f),
                    major ? MenuTheme.TUNGSTEN_GOLD : MenuTheme.BRASS_DARK);
        }

        // Tactile chamfered Antique Brass vernier thumb
        float thumbW = 7.0f;
        float thumbH = SLIDER_H - 1.0f;
        float thumbX = tx - thumbW * 0.5f;
        float thumbY = y + 0.5f;
        int thumbTop = dragging ? 0xFFFFF4DA : MenuTheme.BRASS_HI;
        int thumbBot = dragging ? MenuTheme.TUNGSTEN_GOLD : MenuTheme.BRASS_MID;
        NocturnalMotion.drawMiteredChamferFill(geo, thumbX, thumbY, thumbW, thumbH, 1.8f, thumbTop, thumbBot);
        NocturnalMotion.drawMiteredChamferRing(geo, thumbX, thumbY, thumbW, thumbH, 1.8f, 0.75f,
                0xFFFFF8E6, MenuTheme.BRASS_DIM);
        geo.rect(tx - 0.45f, thumbY + 2.4f, tx + 0.45f, thumbY + thumbH - 2.4f, MenuTheme.BG_DARK);
        geo.end();

        String pctStr = String.format(Locale.ROOT, "%d%%", Math.round(value * 100.0f));
        NocturnalMotion.drawMonospaceDigits(g, font, pctStr, x + this.w + 7, y + 2, MenuTheme.BRASS_HI, false);
        return value;
    }

    public boolean mouseClicked(double mx, double my) {
        if (mx < x - 4 || mx > x + w + 4 || my < y - 4 || my > y + SLIDER_H + 4) return false;
        dragging = true;
        return true;
    }

    public boolean mouseDragged() { return dragging; }

    public boolean mouseReleased() {
        if (!dragging) return false;
        dragging = false;
        return true;
    }

    public float valueFromMouse(double mx) {
        float rel = Mth.clamp((float) ((mx - x) / Math.max(1, w)), 0.0f, 1.0f);
        float raw = min + rel * (max - min);
        return Math.round(raw / step) * step;
    }
}
