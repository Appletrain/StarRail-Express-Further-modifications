package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Art Deco diamond + brushed brass section header; returns next row Y. */
public final class SectionHeader {
    private SectionHeader() {}

    public static int render(GuiGraphics g, Font font, int x, int y, int w, String title, int accent) {
        GuiGeo geo = GuiGeo.begin(g);
        geo.diamond(x + 3.5f, y + 4.5f, 2.6f, accent);
        geo.rect(x + 8.0f, y + 4.0f, x + 16.0f, y + 5.0f, MenuTheme.BRASS_MID);
        int lineX = x + 24 + font.width(title);
        if (lineX < x + w) {
            geo.rectH(lineX, y + 4.2f, x + w, y + 5.0f, MenuTheme.BRASS_DIM, MenuTheme.BRASS_DARK);
        }
        geo.end();
        g.drawString(font, Component.literal(title), x + 20, y, MenuTheme.BRASS_HI, false);
        return y + 17;
    }
}
