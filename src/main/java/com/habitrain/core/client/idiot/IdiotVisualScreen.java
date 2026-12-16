package com.habitrain.core.client.idiot;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-local Idiot role visual &amp; jackpot feedback preferences console, upgraded to
 * <b>Nocturnal Morocco Leather &amp; Dual Antique Brushed Brass</b> ({@link NocturnalMotion#CHAMFER_INSET_K})
 * with Level -1 recessed velvet option rows and damped {@link NocturnalMotion.Spring1D} brass toggle paddles.
 */
public final class IdiotVisualScreen extends Screen {
    public static final float CLOSE_CONVERGENCE_MS = 130.0f;
    private static final float OUTER_CHAMFER = 6.0f;
    private static final float ROW_CHAMFER = 3.5f;
    private static final float PADDLE_CHAMFER = 2.5f;

    private static final int LEATHER_TOP = 0xF6121C32;
    private static final int LEATHER_BOT = 0xFA090F1D;
    private static final int VELVET_TOP = 0xEE070C16;
    private static final int VELVET_BOT = 0xF4050911;
    private static final int BRASS_HI = 0xFFF4D894;
    private static final int BRASS_MID = 0xFFD0A658;
    private static final int BRASS_DIM = 0xFF8A6A35;
    private static final int BRASS_DARK = 0xFF4A3B22;
    private static final int TUNGSTEN_GOLD = 0xFFE6A945;
    private static final int EMERALD_WAX = 0xFF63C795;
    private static final int CORAL_WAX = 0xFFE86A64;
    private static final int TEXT_PRIMARY = 0xFFF5EEDB;
    private static final int TEXT_SECONDARY = 0xFFAAB3C8;

    private final Screen parent;
    private final NocturnalMotion.PanelTransition transition = new NocturnalMotion.PanelTransition(
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_OMEGA,
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_ZETA,
            CLOSE_CONVERGENCE_MS
    );
    private boolean transitionInitialized;
    private long lastFrameMs = -1L;
    private long exitStartedAtMs = -1L;
    private boolean failed;
    private ConsoleLayout layout;
    private final List<OptionRowButton> optionButtons = new ArrayList<>(3);
    private BrassDoneButton doneButton;

    public record ConsoleLayout(
            int boxX,
            int boxY,
            int boxW,
            int boxH,
            int rowX,
            int rowW,
            int rowH,
            int rowGap,
            int firstRowY,
            int noteY,
            int doneX,
            int doneY,
            int doneW,
            int doneH,
            boolean compact
    ) {
        public static ConsoleLayout compute(int screenW, int screenH) {
            boolean compact = screenH <= 290 || screenW <= 500;
            int boxW = Math.max(252, Math.min(compact ? 324 : 356, screenW - 16));
            int desiredH = compact ? 186 : 204;
            int boxH = Math.min(desiredH, Math.max(164, screenH - 16));
            int boxX = (screenW - boxW) / 2;
            int boxY = Math.max(6, (screenH - boxH) / 2);

            int pad = compact ? 10 : 14;
            int rowX = boxX + pad;
            int rowW = boxW - pad * 2;
            int firstRowY = boxY + (compact ? 33 : 38);
            int rowH = compact ? 26 : 28;
            int rowGap = compact ? 5 : 6;

            int doneH = compact ? 19 : 20;
            int doneW = Math.min(136, rowW);
            int doneX = boxX + (boxW - doneW) / 2;
            int doneY = boxY + boxH - (compact ? 9 : 11) - doneH;
            int noteY = firstRowY + 3 * rowH + 2 * rowGap + (compact ? 5 : 7);

            return new ConsoleLayout(
                    boxX, boxY, boxW, boxH,
                    rowX, rowW, rowH, rowGap, firstRowY,
                    noteY, doneX, doneY, doneW, doneH, compact
            );
        }
    }

    public IdiotVisualScreen(Screen parent) {
        super(Component.translatable("screen.habitrain_core.idiot.visuals"));
        this.parent = parent;
    }

    public static boolean isOccupyingTopHud() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof IdiotVisualScreen;
    }

    public void seekTransitionForAudit(float progress, boolean exiting) {
        this.transitionInitialized = true;
        this.transition.seekForSelfTest(progress, exiting);
    }

    @Override
    protected void init() {
        super.init();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (!transitionInitialized) {
            transitionInitialized = true;
            transition.reset(lowMotion);
        }
        optionButtons.clear();
        layout = ConsoleLayout.compute(width, height);

        OptionRowButton first = null;
        for (int i = 0; i < 3; i++) {
            final int option = i;
            int ry = layout.firstRowY() + i * (layout.rowH() + layout.rowGap());
            OptionRowButton rowBtn = new OptionRowButton(
                    layout.rowX(), ry, layout.rowW(), layout.rowH(), option,
                    b -> toggleOption(option, (OptionRowButton) b));
            rowBtn.setTooltip(Tooltip.create(Component.translatable("screen.habitrain_core.idiot.local")));
            rowBtn.snapSpringsToCurrent();
            optionButtons.add(addRenderableWidget(rowBtn));
            if (first == null) {
                first = rowBtn;
            }
        }
        doneButton = addRenderableWidget(new BrassDoneButton(
                layout.doneX(), layout.doneY(), layout.doneW(), layout.doneH(),
                CommonComponents.GUI_DONE, b -> onClose()));
        if (first != null) {
            setInitialFocus(first);
        }
    }

    private void toggleOption(int option, OptionRowButton button) {
        failed = !switch (option) {
            case 0 -> ClientVisualPreferences.setIdiotFaceOverlay(!ClientVisualPreferences.isIdiotFaceOverlay());
            case 1 -> ClientVisualPreferences.setIdiotParticles((ClientVisualPreferences.getIdiotParticles() + 1) % 3);
            default -> ClientVisualPreferences.setIdiotLargeJackpot(!ClientVisualPreferences.isIdiotLargeJackpot());
        };
        button.refreshLabel();
        button.setTooltip(Tooltip.create(Component.translatable("screen.habitrain_core.idiot.local")));
    }

    private static Component fullLabel(int option) {
        return Component.translatable("screen.habitrain_core.idiot.option." + option, valueComponent(option));
    }

    private static Component optionTitle(int option) {
        return Component.translatable("screen.habitrain_core.idiot.option_title." + option);
    }

    private static Component valueComponent(int option) {
        String key = option == 1
                ? "screen.habitrain_core.idiot.particles." + ClientVisualPreferences.getIdiotParticles()
                : (option == 0 ? ClientVisualPreferences.isIdiotFaceOverlay() : ClientVisualPreferences.isIdiotLargeJackpot())
                        ? "options.on" : "options.off";
        return Component.translatable(key);
    }

    private static float targetStopNormalized(int option) {
        if (option == 1) {
            return Mth.clamp(ClientVisualPreferences.getIdiotParticles() / 2.0f, 0.0f, 1.0f);
        }
        boolean on = option == 0
                ? ClientVisualPreferences.isIdiotFaceOverlay()
                : ClientVisualPreferences.isIdiotLargeJackpot();
        return on ? 1.0f : 0.0f;
    }

    private void completeCloseNow() {
        if (minecraft != null && minecraft.screen == this) {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (lowMotion || minecraft == null) {
            completeCloseNow();
            return;
        }
        if (!transition.isExiting()) {
            exitStartedAtMs = Util.getMillis();
            transition.beginExit(false);
        }
    }

    @Override
    public void tick() {
        if (transition.isExiting()) {
            if (ClientVisualPreferences.isLowMotionEnabled()
                    || (exitStartedAtMs > 0L && Util.getMillis() - exitStartedAtMs >= (long) CLOSE_CONVERGENCE_MS)) {
                completeCloseNow();
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (transition.isExiting()) {
                completeCloseNow();
            } else {
                onClose();
            }
            return true;
        }
        if (transition.isExiting()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        // Zero vanilla double-blur; IGN-dithered nocturnal veil is rendered inside render().
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        long now = Util.getMillis();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastFrameMs = now;

        transition.update(dt, lowMotion);
        if (transition.isExitComplete()) {
            completeCloseNow();
            return;
        }
        if (layout == null) {
            layout = ConsoleLayout.compute(width, height);
        }

        float alpha = transition.alpha();
        int slideY = lowMotion ? 0 : transition.offsetYPx();
        NocturnalMotion.drawDitheredVignette(g, width, height, alpha);
        if (alpha <= 0.01f) {
            return;
        }

        g.pose().pushPose();
        if (slideY != 0) {
            g.pose().translate(0.0f, (float) slideY, 0.0f);
        }
        GuiGeo.pushAlpha(alpha);
        try {
            GuiGeo geo = GuiGeo.begin(g);
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo,
                    layout.boxX(), layout.boxY(), layout.boxW(), layout.boxH(),
                    OUTER_CHAMFER,
                    LEATHER_TOP, LEATHER_BOT,
                    BRASS_HI, BRASS_DIM,
                    0x7AD0A658,
                    alpha, lowMotion
            );
            NocturnalMotion.drawChamferTopCrown(geo,
                    layout.boxX(), layout.boxY(), layout.boxW(),
                    OUTER_CHAMFER, 1.0f, 2.2f,
                    NocturnalMotion.withScaledAlpha(TUNGSTEN_GOLD, 0.85f * alpha),
                    NocturnalMotion.withScaledAlpha(BRASS_DARK, 0.35f * alpha));

            int cx = layout.boxX() + layout.boxW() / 2;
            int titleW = font.width(title);
            int ruleY = layout.boxY() + (layout.compact() ? 12 : 14);
            int lx0 = layout.rowX();
            int lx1 = cx - titleW / 2 - 12;
            int rx0 = cx + titleW / 2 + 12;
            int rx1 = layout.rowX() + layout.rowW();
            int ruleCol = NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.78f * alpha);
            int diaCol = NocturnalMotion.withScaledAlpha(BRASS_HI, alpha);
            if (lx1 > lx0 + 6) {
                geo.rect(lx0, ruleY, lx1, ruleY + 0.8f, ruleCol);
                geo.diamond(lx1 + 4.5f, ruleY + 0.4f, 2.1f, diaCol);
            }
            if (rx1 > rx0 + 6) {
                geo.rect(rx0, ruleY, rx1, ruleY + 0.8f, ruleCol);
                geo.diamond(rx0 - 4.5f, ruleY + 0.4f, 2.1f, diaCol);
            }
            geo.end();

            int titleCol = NocturnalMotion.withScaledAlpha(BRASS_HI, alpha);
            if (NocturnalMotion.isSafeTextAlpha(titleCol)) {
                g.drawString(font, title, cx - titleW / 2, layout.boxY() + (layout.compact() ? 8 : 9), titleCol, false);
            }
            String sub = font.plainSubstrByWidth(
                    Component.translatable("screen.habitrain_core.idiot.console_subtitle").getString(),
                    layout.rowW() - 8);
            int subCol = NocturnalMotion.withScaledAlpha(TEXT_SECONDARY, alpha);
            if (NocturnalMotion.isSafeTextAlpha(subCol)) {
                g.drawString(font, sub, cx - font.width(sub) / 2,
                        layout.boxY() + (layout.compact() ? 20 : 22), subCol, false);
            }

            int effMx = transition.isExiting() ? -9999 : mx;
            int effMy = transition.isExiting() ? -9999 : my;
            for (OptionRowButton rowBtn : optionButtons) {
                rowBtn.stepSprings(dt, lowMotion, alpha);
                rowBtn.render(g, effMx, effMy, delta);
            }
            if (doneButton != null) {
                doneButton.stepSpring(dt, lowMotion, alpha);
                doneButton.render(g, effMx, effMy, delta);
            }

            Component note = Component.translatable(
                    failed ? "screen.habitrain_core.idiot.save_failed" : "screen.habitrain_core.idiot.local");
            List<FormattedCharSequence> lines = font.split(note, Math.max(40, layout.rowW() - 8));
            int noteCol = NocturnalMotion.withScaledAlpha(failed ? CORAL_WAX : TEXT_SECONDARY, alpha);
            int maxNoteLines = Math.min(2, Math.max(1, (layout.doneY() - 3 - layout.noteY()) / 10));
            if (NocturnalMotion.isSafeTextAlpha(noteCol)) {
                for (int i = 0; i < Math.min(maxNoteLines, lines.size()); i++) {
                    FormattedCharSequence seq = lines.get(i);
                    g.drawString(font, seq, cx - font.width(seq) / 2, layout.noteY() + i * 10, noteCol, false);
                }
            }
        } finally {
            g.flush();
            GuiGeo.popAlpha();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            g.pose().popPose();
        }
    }

    private static final class OptionRowButton extends Button {
        private final int optionIndex;
        private final NocturnalMotion.Spring1D paddleSpring = new NocturnalMotion.Spring1D(0.0f);
        private final NocturnalMotion.Spring1D hoverSpring = new NocturnalMotion.Spring1D(0.0f);
        private float hostAlpha = 1.0f;

        OptionRowButton(int x, int y, int w, int h, int optionIndex, OnPress onPress) {
            super(x, y, w, h, fullLabel(optionIndex), onPress, DEFAULT_NARRATION);
            this.optionIndex = optionIndex;
        }

        void refreshLabel() {
            setMessage(fullLabel(optionIndex));
        }

        void snapSpringsToCurrent() {
            paddleSpring.snap(targetStopNormalized(optionIndex));
            hoverSpring.snap(0.0f);
        }

        void stepSprings(float dtSec, boolean lowMotion, float alpha) {
            this.hostAlpha = alpha;
            paddleSpring.step(targetStopNormalized(optionIndex), dtSec, 28.0f, 0.86f, lowMotion);
            hoverSpring.step(active && isHoveredOrFocused() ? 1.0f : 0.0f, dtSec, 26.0f, 0.88f, lowMotion);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            float a = Mth.clamp(hostAlpha, 0.0f, 1.0f);
            if (a <= 0.01f) {
                return;
            }
            float ht = hoverSpring.pos();
            float pt = Mth.clamp(paddleSpring.pos(), 0.0f, 1.0f);
            int x0 = getX();
            int y0 = getY();
            int w = getWidth();
            int h = getHeight();

            boolean multiStop = optionIndex == 1;
            int activeState = multiStop ? ClientVisualPreferences.getIdiotParticles() : (targetStopNormalized(optionIndex) > 0.5f ? 2 : 0);
            int accent = activeState == 0 ? BRASS_DIM : (activeState == 1 ? TUNGSTEN_GOLD : EMERALD_WAX);

            GuiGeo geo = GuiGeo.begin(g);
            // Level -1 Recessed Velvet Row Well
            int rowTop = GuiGeo.lerpColor(VELVET_TOP, 0xF20D1628, ht);
            int rowBot = GuiGeo.lerpColor(VELVET_BOT, 0xF6080E1C, ht);
            NocturnalMotion.drawMiteredChamferFill(geo, x0, y0, w, h, ROW_CHAMFER,
                    NocturnalMotion.withScaledAlpha(rowTop, a),
                    NocturnalMotion.withScaledAlpha(rowBot, a));
            int ringTop = GuiGeo.lerpColor(BRASS_DARK, BRASS_HI, ht);
            int ringBot = GuiGeo.lerpColor(0xAA4A3B22, accent, 0.35f + 0.55f * ht);
            NocturnalMotion.drawMiteredChamferRing(geo, x0, y0, w, h, ROW_CHAMFER, 0.85f,
                    NocturnalMotion.withScaledAlpha(ringTop, a),
                    NocturnalMotion.withScaledAlpha(ringBot, a));
            // Left vertical brass-wax indicator bar
            NocturnalMotion.drawMiteredChamferFill(geo, x0 + 2.5f, y0 + 4.0f, 2.4f, h - 8.0f, 1.0f,
                    NocturnalMotion.withScaledAlpha(accent, a),
                    NocturnalMotion.withScaledAlpha(GuiGeo.lerpColor(accent, BRASS_DARK, 0.45f), a));

            // Right-side damped Spring1D Brass Toggle Paddle track
            int trackW = multiStop ? 66 : 44;
            int trackH = 15;
            int trackX = x0 + w - trackW - 8;
            int trackY = y0 + (h - trackH) / 2;
            int trackFillTop = GuiGeo.lerpColor(0xEE050811, activeState == 2 ? 0xEE122B23 : 0xEE261C10, pt);
            int trackFillBot = GuiGeo.lerpColor(0xF404060D, activeState == 2 ? 0xF40B1B16 : 0xF4161009, pt);
            NocturnalMotion.drawMiteredChamferFill(geo, trackX, trackY, trackW, trackH, PADDLE_CHAMFER,
                    NocturnalMotion.withScaledAlpha(trackFillTop, a),
                    NocturnalMotion.withScaledAlpha(trackFillBot, a));
            NocturnalMotion.drawMiteredChamferRing(geo, trackX, trackY, trackW, trackH, PADDLE_CHAMFER, 0.75f,
                    NocturnalMotion.withScaledAlpha(GuiGeo.lerpColor(BRASS_DARK, accent, 0.65f), a),
                    NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.75f * a));

            if (multiStop) {
                for (int stop = 0; stop < 3; stop++) {
                    float sx = trackX + 11.0f + stop * ((trackW - 22.0f) / 2.0f);
                    geo.diamond(sx, trackY + trackH * 0.5f, 1.35f,
                            NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.65f * a));
                }
            }

            float thumbW = multiStop ? 20.0f : 19.0f;
            float thumbH = trackH - 3.0f;
            float travel = trackW - thumbW - 3.0f;
            float thumbX = trackX + 1.5f + travel * pt;
            float thumbY = trackY + 1.5f;
            int thumbTop = activeState == 0 ? 0xFF2B354D : (activeState == 1 ? TUNGSTEN_GOLD : EMERALD_WAX);
            int thumbBot = activeState == 0 ? 0xFF171E2E : (activeState == 1 ? BRASS_MID : 0xFF2E7D5B);
            NocturnalMotion.drawMiteredChamferFill(geo, thumbX, thumbY, thumbW, thumbH, 1.8f,
                    NocturnalMotion.withScaledAlpha(thumbTop, a),
                    NocturnalMotion.withScaledAlpha(thumbBot, a));
            NocturnalMotion.drawMiteredChamferRing(geo, thumbX, thumbY, thumbW, thumbH, 1.8f, 0.75f,
                    NocturnalMotion.withScaledAlpha(BRASS_HI, a),
                    NocturnalMotion.withScaledAlpha(BRASS_DIM, a));
            // Tactile vernier grip line on brass paddle
            float gripX = thumbX + thumbW * 0.5f;
            geo.rect(gripX - 0.45f, thumbY + 2.6f, gripX + 0.45f, thumbY + thumbH - 2.6f,
                    NocturnalMotion.withScaledAlpha(0xCC060A12, a));
            geo.end();

            var font = Minecraft.getInstance().font;
            String valStr = valueComponent(optionIndex).getString();
            int valW = font.width(valStr);
            int valX = trackX - valW - 7;
            int textY = y0 + (h - 8) / 2;

            int availTitleW = Math.max(40, valX - (x0 + 10) - 6);
            String titleStr = font.plainSubstrByWidth(optionTitle(optionIndex).getString(), availTitleW);
            int titleCol = NocturnalMotion.withScaledAlpha(TEXT_PRIMARY, a);
            int valCol = NocturnalMotion.withScaledAlpha(activeState == 0 ? TEXT_SECONDARY : accent, a);
            if (NocturnalMotion.isSafeTextAlpha(titleCol)) {
                g.drawString(font, titleStr, x0 + 10, textY, titleCol, false);
            }
            if (NocturnalMotion.isSafeTextAlpha(valCol)) {
                g.drawString(font, valStr, valX, textY, valCol, false);
            }
        }
    }

    private static final class BrassDoneButton extends Button {
        private final NocturnalMotion.Spring1D hoverSpring = new NocturnalMotion.Spring1D(0.0f);
        private float hostAlpha = 1.0f;

        BrassDoneButton(int x, int y, int w, int h, Component message, OnPress onPress) {
            super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
        }

        void stepSpring(float dtSec, boolean lowMotion, float alpha) {
            this.hostAlpha = alpha;
            hoverSpring.step(active && isHoveredOrFocused() ? 1.0f : 0.0f, dtSec, 28.0f, 0.86f, lowMotion);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            float a = Mth.clamp(hostAlpha, 0.0f, 1.0f);
            if (a <= 0.01f) {
                return;
            }
            float ht = hoverSpring.pos();
            int x0 = getX();
            int y0 = getY();
            int w = getWidth();
            int h = getHeight();

            GuiGeo geo = GuiGeo.begin(g);
            int topBg = GuiGeo.lerpColor(0xF0231B10, 0xF63B2D18, ht);
            int botBg = GuiGeo.lerpColor(0xF4130F08, 0xF822190D, ht);
            int bdrTop = GuiGeo.lerpColor(BRASS_MID, BRASS_HI, ht);
            int bdrBot = GuiGeo.lerpColor(BRASS_DIM, BRASS_MID, ht);
            NocturnalMotion.drawMiteredChamferFill(geo, x0, y0, w, h, 3.2f,
                    NocturnalMotion.withScaledAlpha(topBg, a),
                    NocturnalMotion.withScaledAlpha(botBg, a));
            NocturnalMotion.drawMiteredChamferRing(geo, x0, y0, w, h, 3.2f, 0.95f,
                    NocturnalMotion.withScaledAlpha(bdrTop, a),
                    NocturnalMotion.withScaledAlpha(bdrBot, a));
            geo.end();

            var font = Minecraft.getInstance().font;
            String fit = font.plainSubstrByWidth(getMessage().getString(), Math.max(16, w - 10));
            int textCol = NocturnalMotion.withScaledAlpha(GuiGeo.lerpColor(TEXT_PRIMARY, BRASS_HI, ht), a);
            if (NocturnalMotion.isSafeTextAlpha(textCol)) {
                g.drawString(font, fit, x0 + (w - font.width(fit)) / 2, y0 + (h - 8) / 2, textCol, false);
            }
        }
    }
}
