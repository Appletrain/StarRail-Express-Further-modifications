package com.habitrain.core.scene.client;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.LightMotion;
import com.habitrain.core.client.gui.NocturnalMotion;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Independent center-screen warning plaque styled in Midnight-Morocco Leather &amp; Dual Antique-Brass
 * ({@code #F4EAD2} / {@code #D0A658} / {@code #E6A945}) without consuming Minecraft's title queue.
 */
@Environment(EnvType.CLIENT)
public final class SceneViewDistanceWarningHud {
    public static final int PARCHMENT_TEXT_RGB = 0xF4EAD2;
    public static final int ANTIQUE_BRASS_RGB = 0xD0A658;
    public static final int TUNGSTEN_WARN_RGB = 0xE6A945;

    private static final int SHOW_TICKS = 5 * 20;
    private static final int FADE_TICKS = 10;
    private static Component message;
    private static int remainingTicks;

    private SceneViewDistanceWarningHud() {}

    public static void show(Component text) {
        if (text == null) return;
        message = text;
        remainingTicks = SHOW_TICKS;
    }

    public static void tick() {
        if (remainingTicks > 0 && --remainingTicks == 0) message = null;
    }

    public static void reset() {
        message = null;
        remainingTicks = 0;
    }

    public static boolean isVisible() {
        return message != null && remainingTicks > 0;
    }

    public static void render(GuiGraphics graphics) {
        if (!isVisible()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.options.hideGui) return;

        Font font = minecraft.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int panelWidth = Math.max(140, Math.min(360, screenWidth - 24));
        int textWidth = panelWidth - 48;
        List<FormattedCharSequence> lines = font.split(message, Math.max(80, textWidth));
        int contentHeight = Math.max(16, lines.size() * (font.lineHeight + 2) - 2);
        int panelHeight = contentHeight + 20;
        int x = (screenWidth - panelWidth) / 2;
        int y = (screenHeight - panelHeight) / 2;

        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        float fade;
        if (LightMotion.disabled()) {
            fade = 1.0f;
        } else {
            int elapsed = SHOW_TICKS - remainingTicks;
            float duration = lowMotion ? 4.0f : FADE_TICKS;
            float fadeIn = Math.min(1.0f, elapsed / duration);
            float fadeOut = Math.min(1.0f, remainingTicks / duration);
            fade = Math.clamp(Math.min(fadeIn, fadeOut), 0.0f, 1.0f);
        }
        int alpha = Math.round(255.0f * fade);
        if (alpha <= 0) return;

        int iconCx = x + 18;
        int iconCy = y + panelHeight / 2;

        GuiGeo.pushAlpha(fade);
        try {
            GuiGeo geo = GuiGeo.begin(graphics);
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo, x, y, panelWidth, panelHeight, 4.5f,
                    0xF0121C32, 0xF6090F1D,
                    0xFFF4D894, 0xFF8A6A35, 0x84D0A658,
                    1.0f, lowMotion);
            NocturnalMotion.drawChamferTopCrown(
                    geo, x, y, panelWidth, 4.5f, 1.0f, 4.0f, 0x26E6A945, 0x00000000);

            // Chamfered brass-amber warning badge setting
            NocturnalMotion.drawMiteredChamferFill(
                    geo, iconCx - 7.5f, iconCy - 7.5f, 15.0f, 15.0f, 3.0f, 0xEE2B1E0D, 0xF4181006);
            NocturnalMotion.drawMiteredChamferRing(
                    geo, iconCx - 7.5f, iconCy - 7.5f, 15.0f, 15.0f, 3.0f, 0.9f, 0xFFF4D894, 0xFFD0A658);
            geo.end();
        } finally {
            GuiGeo.popAlpha();
        }

        int bangColor = withAlpha(0xFFF4D894, alpha);
        if (NocturnalMotion.isSafeTextAlpha(bangColor)) {
            graphics.drawCenteredString(font, "!", iconCx, iconCy - 4, bangColor);
        }

        int textColor = withAlpha(PARCHMENT_TEXT_RGB, alpha);
        if (NocturnalMotion.isSafeTextAlpha(textColor)) {
            int textX = x + 34;
            int textY = y + (panelHeight - contentHeight) / 2;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, textX, textY, textColor, true);
                textY += font.lineHeight + 2;
            }
        }
    }

    private static int withAlpha(int rgb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0x00FFFFFF);
    }
}
