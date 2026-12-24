package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Chamfered Nocturnal Brass workspace footer bar that adapts cleanly down to {@code 480x270}
 * without colliding with scrollable content or clipping status hints.
 */
public class SaveBar {
    public static final int HEIGHT = 36;
    private static final int BTN_W = 94;
    private static final int BTN_H = 20;
    private final boolean enabled;

    public SaveBar(boolean enabled) {
        this.enabled = enabled;
    }

    public static int adaptiveHeight(int screenH) {
        return screenH <= 285 ? 32 : HEIGHT;
    }

    public void render(GuiGraphics g, Font font, int x, int width, int height,
                       int accent, boolean pageValid, int mx, int my) {
        int barH = adaptiveHeight(height);
        boolean saveEnabled = enabled && pageValid;
        int y = height - barH;
        int btnW = Math.min(BTN_W, Math.max(68, width / 3));
        int btnH = Math.min(BTN_H, barH - 8);
        int btnX = x + width - btnW - 4;
        int btnY = y + (barH - btnH) / 2;

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y + 2, width, barH - 4, 3.0f,
                0xF410192E, 0xF8080E1B);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y + 2, width, barH - 4, 3.0f, 0.85f,
                MenuTheme.BRASS_MID, MenuTheme.BRASS_DARK);
        geo.end();

        boolean hover = saveEnabled && MenuTheme.inBounds(mx, my, btnX, btnY, btnW, btnH);
        String buttonLabel = Component.translatable(!enabled
                ? "screen.habitrain_core.save_bar.read_only"
                : pageValid ? "screen.habitrain_core.save_bar.save"
                : "screen.habitrain_core.save_bar.fix_errors").getString();
        int btnAccent = !enabled ? MenuTheme.BRASS_DIM : (pageValid ? MenuTheme.EMERALD_WAX : MenuTheme.CORAL_WAX);
        MenuTheme.button(g, font, buttonLabel, btnX, btnY, btnW, btnH, btnAccent, saveEnabled, hover);

        String hint = Component.translatable(!enabled
                ? "screen.habitrain_core.save_bar.read_only_hint"
                : pageValid ? "screen.habitrain_core.save_bar.save_hint"
                : "screen.habitrain_core.save_bar.fix_errors_hint").getString();
        int availHintW = Math.max(24, btnX - (x + 8) - 8);
        String fitHint = font.plainSubstrByWidth(hint, availHintW);
        g.drawString(font, fitHint, x + 8, y + (barH - font.lineHeight) / 2,
                saveEnabled ? MenuTheme.TEXT_SECONDARY : MenuTheme.CORAL_WAX, false);
    }

    public boolean mouseClicked(double mx, double my, int x, int width, int height,
                                boolean pageValid) {
        if (!enabled || !pageValid) return false;
        int barH = adaptiveHeight(height);
        int btnW = Math.min(BTN_W, Math.max(68, width / 3));
        int btnH = Math.min(BTN_H, barH - 8);
        int btnX = x + width - btnW - 4;
        int btnY = height - barH + (barH - btnH) / 2;
        return MenuTheme.inBounds(mx, my, btnX, btnY, btnW, btnH);
    }

    public void renderOverride(GuiGraphics g, Font font, int x, int width, int height,
                               com.habitrain.core.client.gui.menu.ConfigPage.SaveBarOverride ov,
                               int mx, int my) {
        int barH = adaptiveHeight(height);
        boolean saveEnabled = ov.enabled() && ov.valid();
        int y = height - barH;
        int btnW = Math.min(108, Math.max(76, width / 3));
        int btnH = Math.min(BTN_H, barH - 8);
        int btnX = x + width - btnW - 4;
        int btnY = y + (barH - btnH) / 2;

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y + 2, width, barH - 4, 3.0f,
                0xF410192E, 0xF8080E1B);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y + 2, width, barH - 4, 3.0f, 0.85f,
                MenuTheme.BRASS_MID, MenuTheme.BRASS_DARK);
        geo.end();

        boolean hover = saveEnabled && MenuTheme.inBounds(mx, my, btnX, btnY, btnW, btnH);
        int btnAccent = !ov.enabled() ? MenuTheme.BRASS_DIM
                : (ov.valid() ? MenuTheme.EMERALD_WAX : MenuTheme.CORAL_WAX);
        MenuTheme.button(g, font, ov.buttonLabel(), btnX, btnY, btnW, btnH, btnAccent, saveEnabled, hover);

        int availHintW = Math.max(24, btnX - (x + 8) - 8);
        String fitHint = font.plainSubstrByWidth(ov.hint() == null ? "" : ov.hint(), availHintW);
        g.drawString(font, fitHint, x + 8, y + (barH - font.lineHeight) / 2,
                ov.errorHint() ? MenuTheme.CORAL_WAX : MenuTheme.TEXT_SECONDARY, false);
    }

    public boolean mouseClickedOverride(double mx, double my, int x, int width, int height,
                                        com.habitrain.core.client.gui.menu.ConfigPage.SaveBarOverride ov) {
        if (ov == null || !ov.enabled() || !ov.valid()) return false;
        int barH = adaptiveHeight(height);
        int btnW = Math.min(108, Math.max(76, width / 3));
        int btnH = Math.min(BTN_H, barH - 8);
        int btnX = x + width - btnW - 4;
        int btnY = height - barH + (barH - btnH) / 2;
        return MenuTheme.inBounds(mx, my, btnX, btnY, btnW, btnH);
    }
}
