package com.habitrain.core.client.gui.menu;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Eternal Rift · Nocturnal Sleeper Express unified visual language for {@link ConfigMenuScreen},
 * config widgets, and all child editors.
 *
 * <ul>
 *   <li>Level -1 Recessed Velvet Wells: {@code #070C16 -> #050911}</li>
 *   <li>Recessed Velvet Input Wells: {@code #060A14 -> #09101F} with Chamfered Brass rims</li>
 *   <li>Level 0 Midnight Morocco Leather: {@code #121C32 -> #090F1D}</li>
 *   <li>Dual Antique Brushed Brass ({@link NocturnalMotion#CHAMFER_INSET_K} 45° chamfers):
 *       {@code #FFF4D894} / {@code #FFD0A658} / {@code #FF8A6A35} / {@code #FF4A3B22}</li>
 *   <li>Semantic highlights: Warm 2700K Tungsten Gold ({@code #FFE6A945}), HSL Emerald Wax ({@code #FF63C795}),
 *       HSL Coral Wax ({@code #FFE86A64}) — zero developer mint-teal or flat slate.</li>
 * </ul>
 */
public final class MenuTheme {
    private MenuTheme() {}

    // Level -1 Recessed Velvet Wells
    public static final int VELVET_WELL_TOP = 0xFF070C16;
    public static final int VELVET_WELL_BOT = 0xFF050911;

    // Recessed Velvet Input Box Wells
    public static final int INPUT_WELL_TOP = 0xFF060A14;
    public static final int INPUT_WELL_BOT = 0xFF09101F;

    // Scroll Feather tokens (8px velvet edge fade)
    public static final int SCROLL_FEATHER_H = 8;
    public static final int SCROLL_FEATHER_SOLID = 0xF2070C16;
    public static final int SCROLL_FEATHER_CLEAR = 0x00070C16;

    // Level 0 Midnight Morocco Leather
    public static final int LEATHER_TOP = 0xFF121C32;
    public static final int LEATHER_BOT = 0xFF090F1D;

    // Dual Antique Brushed Brass hierarchy
    public static final int BRASS_HI = 0xFFF4D894;
    public static final int BRASS_MID = 0xFFD0A658;
    public static final int BRASS_DIM = 0xFF8A6A35;
    public static final int BRASS_DARK = 0xFF4A3B22;

    // Semantic Nocturnal Sleeper signals
    public static final int TUNGSTEN_GOLD = 0xFFE6A945;
    public static final int EMERALD_WAX = 0xFF63C795;
    public static final int CORAL_WAX = 0xFFE86A64;

    // Canonical surface tokens
    public static final int BG_DARK = VELVET_WELL_BOT;       // 0xFF050911
    public static final int BG_SIDEBAR = 0xFF080E1B;
    public static final int BG_PANEL = 0xFF0D1527;
    public static final int BG_ROW = LEATHER_TOP;            // 0xFF121C32
    public static final int BG_ROW_HOVER = 0xFF192744;
    public static final int BG_ROW_SELECTED = 0xFF223357;
    public static final int BG_ELEVATED = 0xFF15203A;
    public static final int BG_EDIT = VELVET_WELL_TOP;       // 0xFF070C16

    // Typography tokens
    public static final int TEXT_PRIMARY = 0xFFF5EEDB;
    public static final int TEXT_SECONDARY = 0xFFAAB3C8;
    public static final int TEXT_DIM = 0xFF6E7891;

    // Accent aliases preserved for source compatibility across pages (recalibrated off developer mint-teal)
    public static final int ACCENT_AMBER = TUNGSTEN_GOLD;    // 0xFFE6A945
    public static final int ACCENT_BROWN = BRASS_MID;        // 0xFFD0A658
    public static final int ACCENT_MINT = EMERALD_WAX;       // 0xFF63C795 (HSL Emerald Wax)
    public static final int ACCENT_CYAN = BRASS_HI;          // 0xFFF4D894 (Active Gilt Brass)
    public static final int ACCENT_BLUE = 0xFF6CA4DC;        // Pullman Sapphire
    public static final int ACCENT_VIOLET = 0xFFB592E6;      // Sleeper Amethyst
    public static final int DANGER = CORAL_WAX;              // 0xFFE86A64 (HSL Coral Wax)

    public static final int BORDER = BRASS_DIM;
    public static final int BORDER_SOFT = BRASS_DARK;
    public static final int SEPARATOR = 0x994A3B22;
    public static final int BG_ENABLED = 0xFF122C23;
    public static final int BG_DISABLED = 0xFF2D161B;

    private static final int[] BASE_COLORS_RGB = {
        0xFF0000, 0xFF7F00, 0xFFFF00, 0x00FF00,
        0x0000FF, 0x8B00FF, 0xFF00FF, 0x00FFFF,
        0xFFC0CB, 0xFFA500, 0xC0C0C0, 0xFFFFFF,
        0xFF6B6B, 0xFFD700, 0x7CFC00, 0x00FA9A,
        0x6020F0, 0xFF1493, 0x00CED1, 0xFF8C00
    };
    public static final String[] COLOR_NAMES = {
        "红色", "橙色", "黄色", "绿色", "蓝色", "紫色", "品红色", "青色",
        "粉色", "琥珀色", "银色", "白色", "珊瑚色", "金色", "草绿色", "碧绿色",
        "紫罗兰", "深粉色", "深蓝色", "亮橙色"
    };

    public static String localizedColorName(int index) {
        if (index < 0 || index >= COLOR_NAMES.length) {
            return "";
        }
        return Component.translatable("gui.habitrain_core.menu.color." + index).getString();
    }

    public static int getColor(int index, int alpha) {
        return (alpha << 24) | (BASE_COLORS_RGB[index] & 0xFFFFFF);
    }

    public static int getColorCount() {
        return BASE_COLORS_RGB.length;
    }

    /** Draws the nocturnal sleeper carriage backdrop with top brushed-brass crown and double rail hairlines. */
    public static void drawBackdrop(GuiGraphics g, int width, int height, int accent) {
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(0, 0, width, height, 0xF80A1120, 0xFC050911);
        NocturnalMotion.drawDitheredVignette(geo, 0, 0, width, height, 0x18070C18, 0x8A02040A, 1.0f);
        int headerBand = Math.min(54, height);
        geo.rectV(0, 0, width, headerBand, 0xCC101A30, 0x00090F1D);
        geo.rectH(0, 0, width, 1.5f, BRASS_MID, GuiGeo.lerpColor(accent, BRASS_HI, 0.45f));
        geo.rect(0, 1.5f, width, 2.2f, withAlpha(BRASS_DARK, 0xAA));
        if (height > 120) {
            geo.rect(0, height - 16, width, height - 15.3f, 0x22D0A658);
            geo.rect(0, height - 7, width, height - 6.3f, 0x188A6A35);
        }
        geo.end();
    }

    public static void drawAccentStripe(GuiGraphics g, int x, int y, int h, int color) {
        NocturnalMotion.drawMiteredChamferFill(g, x, y, 2.4f, h, 1.0f,
                color, GuiGeo.lerpColor(color, BRASS_DARK, 0.4f));
    }

    /** Level 0 Midnight Morocco Leather panel with Dual Antique Brushed Brass 45° chamfer border. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        if (w <= 2 || h <= 2) {
            return;
        }
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        GuiGeo geo = GuiGeo.begin(g);
        float cut = Math.min(4.5f, Math.min(w, h) * 0.22f);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, LEATHER_TOP, LEATHER_BOT);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, 0.95f, BRASS_MID, BRASS_DIM);
        if (!lowMotion && w > 16 && h > 16) {
            float inset = 2.0f;
            NocturnalMotion.drawMiteredChamferRing(geo,
                    x + inset, y + inset, w - inset * 2.0f, h - inset * 2.0f,
                    NocturnalMotion.innerChamfer(cut, inset), 0.55f,
                    withAlpha(BRASS_HI, 0x38), withAlpha(BRASS_DARK, 0x55));
        }
        geo.end();
    }

    /** Level -1 Recessed Velvet Well with sunken brass lip. */
    public static void recessedWell(GuiGraphics g, int x, int y, int w, int h) {
        if (w <= 2 || h <= 2) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        float cut = Math.min(3.5f, Math.min(w, h) * 0.22f);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, VELVET_WELL_TOP, VELVET_WELL_BOT);
        if (w > cut * 2 + 2) {
            geo.rectV(x + cut, y + 0.6f, x + w - cut, y + Math.min(3.2f, h * 0.3f), 0x66000000, 0x00000000);
        }
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, 0.75f, BRASS_DARK, withAlpha(BRASS_MID, 0x88));
        geo.end();
    }

    /**
     * Recessed Velvet &amp; Chamfered Brass Input Well ({@code #060A14 -> #09101F} fill,
     * {@code #8A6A35} resting chamfered brass rim, {@code #F4D894} + warm 2700K tungsten inner glow when focused).
     */
    public static void drawEditBoxWell(GuiGraphics g, int x, int y, int w, int h, boolean focused, boolean editable) {
        if (w <= 2 || h <= 2) {
            return;
        }
        float cut = Math.min(2.6f, Math.min(w, h) * 0.22f);
        int fillTop = editable ? INPUT_WELL_TOP : 0xFF050810;
        int fillBot = editable ? INPUT_WELL_BOT : 0xFF070B15;
        boolean glow = focused && editable;
        int rimTop = !editable ? BRASS_DARK : (glow ? BRASS_HI : BRASS_DIM);
        int rimBot = !editable ? 0xFF2E2517 : (glow ? TUNGSTEN_GOLD : 0xFF5C4724);

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, fillTop, fillBot);
        if (w > cut * 2 + 2 && h >= 10) {
            geo.rectV(x + cut, y + 0.7f, x + w - cut, y + 2.8f, 0x58000000, 0x00000000);
        }
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, glow ? 0.95f : 0.80f, rimTop, rimBot);
        if (glow && w > 8 && h >= 10) {
            float inset = 1.35f;
            NocturnalMotion.drawMiteredChamferRing(geo,
                    x + inset, y + inset, w - inset * 2.0f, h - inset * 2.0f,
                    NocturnalMotion.innerChamfer(cut, inset), 0.65f,
                    0x66E6A945, 0x38F4D894);
        }
        geo.end();
    }

    public static boolean shouldDrawTopScrollFeather(double scroll, double maxScroll) {
        return maxScroll > 1.0 && scroll > 1.0;
    }

    public static boolean shouldDrawBottomScrollFeather(double scroll, double maxScroll) {
        return maxScroll > 1.0 && scroll < maxScroll - 1.0;
    }

    /**
     * Draws {@code 8px} top and bottom opaque-to-transparent velvet edge feathering
     * ({@code 0xF2070C16 -> 0x00070C16}) strictly AFTER content rendering when scrolled away from edges.
     */
    public static void drawScrollFeather(GuiGraphics g, int x, int y, int w, int h,
                                         double scroll, double maxScroll) {
        if (maxScroll <= 1.0 || w <= 2 || h <= SCROLL_FEATHER_H * 2) {
            return;
        }
        boolean top = shouldDrawTopScrollFeather(scroll, maxScroll);
        boolean bot = shouldDrawBottomScrollFeather(scroll, maxScroll);
        if (!top && !bot) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        if (top) {
            float alphaTop = (float) Mth.clamp((scroll - 1.0) / 12.0, 0.25, 1.0);
            geo.rectV(x, y, x + w, y + SCROLL_FEATHER_H,
                    NocturnalMotion.withScaledAlpha(SCROLL_FEATHER_SOLID, alphaTop),
                    SCROLL_FEATHER_CLEAR);
        }
        if (bot) {
            float alphaBot = (float) Mth.clamp((maxScroll - 1.0 - scroll) / 12.0, 0.25, 1.0);
            geo.rectV(x, y + h - SCROLL_FEATHER_H, x + w, y + h,
                    SCROLL_FEATHER_CLEAR,
                    NocturnalMotion.withScaledAlpha(SCROLL_FEATHER_SOLID, alphaBot));
        }
        geo.end();
    }

    public static void editorHeader(GuiGraphics g, Font font, int width,
                                    String title, String subtitle, int accent) {
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(0, 0, width, 42, 0xF810192E, 0xFA080E1B);
        geo.rectH(0, 0, width, 1.4f, BRASS_HI, BRASS_MID);
        geo.rect(0, 40.2f, width, 41.2f, BRASS_DIM);
        geo.rect(0, 41.2f, width, 42.0f, 0x88020408);
        NocturnalMotion.drawMiteredChamferFill(geo, 86, 8, 2.6f, 25, 1.0f, accent, BRASS_DIM);
        geo.diamond(87.3f, 20.5f, 2.2f, BRASS_HI);
        geo.end();

        int maxTextW = Math.max(40, width - 104);
        String fitTitle = font.plainSubstrByWidth(title == null ? "" : title, maxTextW);
        String fitSub = font.plainSubstrByWidth(subtitle == null ? "" : subtitle, maxTextW);
        g.drawString(font, fitTitle, 94, 8, BRASS_HI, false);
        g.drawString(font, fitSub, 94, 22, TEXT_SECONDARY, false);
    }

    public static void editorFooter(GuiGraphics g, int width, int height, int footerHeight) {
        int y = height - footerHeight;
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(0, y, width, height, 0xFA0A1120, 0xFC060A13);
        geo.rect(0, y, width, y + 1.0f, BRASS_DIM);
        geo.rect(0, y + 1.0f, width, y + 1.8f, 0x55F4D894);
        geo.end();
    }

    public static void row(GuiGraphics g, int x, int y, int w, int h, boolean hover, boolean selected) {
        if (w <= 2 || h <= 2) {
            return;
        }
        GuiGeo geo = GuiGeo.begin(g);
        float cut = Math.min(2.6f, Math.min(w, h) * 0.22f);
        int topBg = selected ? BG_ROW_SELECTED : (hover ? BG_ROW_HOVER : BG_ROW);
        int botBg = selected ? 0xFF16233E : (hover ? 0xFF111B31 : LEATHER_BOT);
        int bdrTop = selected ? BRASS_HI : (hover ? BRASS_MID : BRASS_DARK);
        int bdrBot = selected ? TUNGSTEN_GOLD : (hover ? BRASS_DIM : 0xAA352A18);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, topBg, botBg);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, selected ? 0.95f : 0.75f, bdrTop, bdrBot);
        if (selected) {
            NocturnalMotion.drawMiteredChamferFill(geo, x + 1.5f, y + 2.5f, 2.4f, Math.max(2.0f, h - 5.0f), 0.9f,
                    TUNGSTEN_GOLD, BRASS_MID);
        }
        geo.end();
    }

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        float cut = Math.min(2.2f, Math.min(w, h) * 0.2f);
        NocturnalMotion.drawMiteredChamferRing(g, x, y, w, h, cut, 0.85f, color, color);
    }

    public static void button(GuiGraphics g, Font font, String label, int x, int y, int w, int h,
                              int accent, boolean enabled, boolean hover) {
        if (w <= 2 || h <= 2) return;
        float cut = Math.min(3.0f, Math.min(w, h) * 0.24f);
        int topBg = !enabled ? 0xFF0C1220 : (hover ? 0xFF233252 : BG_ELEVATED);
        int botBg = !enabled ? 0xFF070B14 : (hover ? 0xFF141E36 : LEATHER_BOT);
        int bdrTop = !enabled ? BRASS_DARK : (hover ? BRASS_HI : GuiGeo.lerpColor(BRASS_DIM, accent, 0.45f));
        int bdrBot = !enabled ? 0xFF2A2318 : (hover ? accent : BRASS_DARK);

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, topBg, botBg);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, hover ? 0.95f : 0.8f, bdrTop, bdrBot);
        if (enabled && h >= 10) {
            NocturnalMotion.drawMiteredChamferFill(geo, x + 1.6f, y + 2.5f, 2.0f, h - 5.0f, 0.8f,
                    accent, GuiGeo.lerpColor(accent, BRASS_DARK, 0.45f));
        }
        geo.end();

        int color = !enabled ? TEXT_DIM : (hover ? BRASS_HI : TEXT_PRIMARY);
        String fit = font.plainSubstrByWidth(label == null ? "" : label, Math.max(8, w - 10));
        g.drawString(font, fit, x + (w - font.width(fit)) / 2,
                y + (h - font.lineHeight) / 2, color, false);
    }

    public static void chip(GuiGraphics g, Font font, String label, int x, int y, int w, int h,
                            int color, boolean active) {
        if (w <= 2 || h <= 2) return;
        float cut = Math.min(2.8f, Math.min(w, h) * 0.24f);
        int topBg = active ? GuiGeo.lerpColor(0xFF1A253E, withAlpha(color, 0xFF), 0.24f) : BG_ELEVATED;
        int botBg = active ? GuiGeo.lerpColor(0xFF0E1526, withAlpha(color, 0xFF), 0.14f) : LEATHER_BOT;
        int bdrTop = active ? BRASS_HI : BRASS_DARK;
        int bdrBot = active ? color : 0xFF332919;

        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, cut, topBg, botBg);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, cut, active ? 0.95f : 0.75f, bdrTop, bdrBot);
        geo.end();

        String fit = font.plainSubstrByWidth(label == null ? "" : label, Math.max(6, w - 8));
        g.drawString(font, fit, x + (w - font.width(fit)) / 2,
                y + (h - font.lineHeight) / 2, active ? BRASS_HI : TEXT_SECONDARY, false);
    }

    public static void drawScrollbar(GuiGraphics g, int x, int y, int h,
                                     double scroll, double maxScroll, int trackW) {
        if (h <= 4 || trackW <= 0) return;
        int w = Math.max(3, trackW);
        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, 1.2f, VELVET_WELL_TOP, VELVET_WELL_BOT);
        NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, 1.2f, 0.55f, BRASS_DARK, 0x884A3B22);
        if (maxScroll > 0) {
            double ratio = Mth.clamp(scroll / maxScroll, 0.0, 1.0);
            int thumbH = scrollbarThumbHeight(h, maxScroll);
            int thumbY = y + (int) Math.round((h - thumbH) * ratio);
            NocturnalMotion.drawMiteredChamferFill(geo, x, thumbY, w, thumbH, 1.2f, BRASS_HI, BRASS_MID);
            NocturnalMotion.drawMiteredChamferRing(geo, x, thumbY, w, thumbH, 1.2f, 0.55f, 0xFFFFF4DA, BRASS_DIM);
        }
        geo.end();
    }

    public static int scrollbarThumbHeight(int height, double maxScroll) {
        return Math.min(height, Math.max(18, (int) (height * (height / (height + maxScroll)))));
    }

    public static boolean inBounds(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static int accentFor(String key) {
        int[] palette = {
            TUNGSTEN_GOLD, BRASS_HI, ACCENT_BLUE, EMERALD_WAX,
            ACCENT_VIOLET, 0xFFE29A5C, 0xFF7CB8D8, BRASS_MID
        };
        int hash = key == null ? 0 : (key.hashCode() & Integer.MAX_VALUE);
        return palette[hash % palette.length];
    }

    public static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    /** Creates an unbordered {@link NocturnalEditBox} backed by a Recessed Velvet &amp; Chamfered Brass input well. */
    public static NocturnalEditBox editBox(Font font, int x, int y, int w, int h, Component message) {
        return new NocturnalEditBox(font, x, y, w, h, message);
    }

    /** Applies unbordered Nocturnal Sleeper text colors to any existing {@link EditBox}. */
    public static <T extends EditBox> T styleEditBox(T box) {
        if (box != null) {
            box.setBordered(false);
            box.setTextColor(TEXT_PRIMARY);
            box.setTextColorUneditable(TEXT_SECONDARY);
        }
        return box;
    }

    /**
     * Nocturnal Sleeper {@link EditBox} replacement: suppresses the vanilla {@code #000000} white-bordered
     * sprite, renders a chamfered recessed velvet input well with focus tungsten glow, and centers text at
     * {@code (x + padX, y + (h - 8) / 2)} with matching click-to-cursor hit coordinates.
     */
    public static class NocturnalEditBox extends EditBox {
        private boolean editableState = true;
        private boolean renderingInner;

        public NocturnalEditBox(Font font, int x, int y, int w, int h, Component message) {
            super(font, x, y, w, h, message == null ? Component.empty() : message);
            super.setBordered(false);
            super.setTextColor(TEXT_PRIMARY);
            super.setTextColorUneditable(TEXT_SECONDARY);
        }

        public static int horizontalPad(int outerWidth) {
            return outerWidth >= 36 ? 6 : Math.max(2, outerWidth / 6);
        }

        public static int verticalPad(int outerHeight) {
            return Math.max(0, (outerHeight - 8) / 2);
        }

        @Override
        public void setEditable(boolean editable) {
            this.editableState = editable;
            super.setEditable(editable);
        }

        public boolean isEditableState() {
            return editableState;
        }

        @Override
        public int getInnerWidth() {
            if (isBordered()) {
                return super.getInnerWidth();
            }
            if (renderingInner) {
                return Math.max(4, this.width);
            }
            int padX = horizontalPad(this.width);
            return Math.max(4, this.width - padX * 2);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (!isBordered()) {
                super.onClick(mouseX - horizontalPad(getWidth()), mouseY);
            } else {
                super.onClick(mouseX, mouseY);
            }
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            if (!isVisible()) {
                return;
            }
            int x0 = getX();
            int y0 = getY();
            int w0 = getWidth();
            int h0 = getHeight();
            drawEditBoxWell(g, x0, y0, w0, h0, isFocused(), this.active && this.editableState);
            if (isBordered()) {
                super.renderWidget(g, mouseX, mouseY, delta);
                return;
            }
            int padX = horizontalPad(w0);
            int padY = verticalPad(h0);
            renderingInner = true;
            super.setX(x0 + padX);
            super.setY(y0 + padY);
            this.width = Math.max(4, w0 - padX * 2);
            try {
                super.renderWidget(g, mouseX, mouseY, delta);
            } finally {
                renderingInner = false;
                this.width = w0;
                super.setX(x0);
                super.setY(y0);
            }
        }
    }

    /** Creates a standard {@link Button} rendered with Nocturnal Sleeper dual-brass chamfered chrome. */
    public static NocturnalButton brassButton(Component message, Button.OnPress onPress,
                                              int x, int y, int w, int h, int accent) {
        return new NocturnalButton(x, y, w, h, message, onPress, accent);
    }

    public static final class NocturnalButton extends Button {
        private int accent;
        private final NocturnalMotion.Spring1D hoverSpring = new NocturnalMotion.Spring1D(0.0f);
        private long lastMs = -1L;

        public NocturnalButton(int x, int y, int w, int h, Component message, OnPress onPress, int accent) {
            super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
            this.accent = accent;
        }

        public NocturnalButton setAccent(int nextAccent) {
            this.accent = nextAccent;
            return this;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            long now = Util.getMillis();
            float dt = lastMs < 0L ? 0.016f : Mth.clamp((now - lastMs) / 1000.0f, 0.0f, 0.1f);
            lastMs = now;
            boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
            float target = (active && isHoveredOrFocused()) ? 1.0f : 0.0f;
            float ht = hoverSpring.step(target, dt, 28.0f, 0.86f, lowMotion);

            int x0 = getX();
            int y0 = getY();
            int w = getWidth();
            int h = getHeight();
            if (w <= 2 || h <= 2) {
                return;
            }
            float cut = Math.min(3.0f, Math.min(w, h) * 0.24f);
            int topBg = !active ? 0xFF0C1220 : GuiGeo.lerpColor(BG_ELEVATED, 0xFF253558, ht);
            int botBg = !active ? 0xFF070B14 : GuiGeo.lerpColor(LEATHER_BOT, 0xFF15203A, ht);
            int bdrTop = !active ? BRASS_DARK : GuiGeo.lerpColor(GuiGeo.lerpColor(BRASS_DIM, accent, 0.40f), BRASS_HI, ht);
            int bdrBot = !active ? 0xFF2A2318 : GuiGeo.lerpColor(BRASS_DARK, accent, 0.35f + 0.65f * ht);

            GuiGeo geo = GuiGeo.begin(g);
            NocturnalMotion.drawMiteredChamferFill(geo, x0, y0, w, h, cut, topBg, botBg);
            NocturnalMotion.drawMiteredChamferRing(geo, x0, y0, w, h, cut, 0.85f + 0.15f * ht, bdrTop, bdrBot);
            if (active && w >= 40 && h >= 12) {
                NocturnalMotion.drawMiteredChamferFill(geo, x0 + 1.6f, y0 + 2.4f, 2.0f, h - 4.8f, 0.8f,
                        accent, GuiGeo.lerpColor(accent, BRASS_DARK, 0.45f));
            }
            geo.end();

            Font font = Minecraft.getInstance().font;
            String raw = net.minecraft.util.StringUtil.stripColor(getMessage().getString());
            int padText = w >= 44 ? 10 : 4;
            String fit = font.plainSubstrByWidth(raw, Math.max(6, w - padText));
            int textCol = !active ? TEXT_DIM : GuiGeo.lerpColor(TEXT_PRIMARY, BRASS_HI, ht);
            g.drawString(font, fit, x0 + (w - font.width(fit)) / 2, y0 + (h - font.lineHeight) / 2, textCol, false);
        }
    }
}
