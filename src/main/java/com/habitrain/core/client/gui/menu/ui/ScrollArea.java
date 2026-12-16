package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * Scrollable viewport controller with {@code >= 8px} top and {@code >= 10px} bottom inner content
 * padding, smooth wheel inertia ({@code 0ms} instant under {@code F6}), conditional {@code 8px}
 * top/bottom recessed velvet edge feathering, and chamfered brass scrollbar.
 */
public class ScrollArea {
    public static final int CONTENT_PAD_TOP = 8;
    public static final int CONTENT_PAD_BOTTOM = 10;

    private static final float SCROLL_OMEGA = 26.0f;
    private static final float SCROLL_ZETA = 0.96f;

    private int x, y, w, h;
    private double scroll;
    private double targetScroll;
    private final NocturnalMotion.Spring1D scrollSpring = new NocturnalMotion.Spring1D(0.0f);
    private long lastFrameMs = -1L;
    private final ScrollbarDrag scrollbar = new ScrollbarDrag();
    private int rawContentSpan;
    private int contentHeight;

    public ScrollArea(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    /** Updates viewport dimensions without discarding current scroll offset. */
    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);
        int max = maxScroll();
        targetScroll = Mth.clamp(targetScroll, 0, max);
        scroll = Mth.clamp(scroll, 0, max);
        updateInertia();
    }

    /**
     * Sets the raw vertical span of rendered items starting from {@link #getContentY()},
     * automatically adding {@link #CONTENT_PAD_TOP} ({@code 8px}) and {@link #CONTENT_PAD_BOTTOM}
     * ({@code 10px}) so neither the topmost header nor bottommost hint is ever clipped by the rim.
     */
    public void setContentHeight(int rawItemSpan) {
        this.rawContentSpan = Math.max(0, rawItemSpan);
        this.contentHeight = this.rawContentSpan <= 0
                ? 0
                : (this.rawContentSpan + CONTENT_PAD_TOP + CONTENT_PAD_BOTTOM);
        int max = Math.max(0, this.contentHeight - h);
        targetScroll = Mth.clamp(targetScroll, 0, max);
        scroll = Mth.clamp(scroll, 0, max);
        if (max == 0) {
            scrollSpring.snap(0.0f);
        }
    }

    public int paddedContentHeight() {
        return contentHeight;
    }

    public double scrollOffset() {
        return scroll;
    }

    private void updateInertia() {
        long now = Util.getMillis();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (scrollbar.isDragging() || lowMotion || lastFrameMs < 0L || now - lastFrameMs > 300L) {
            scroll = targetScroll;
            scrollSpring.snap((float) targetScroll);
        } else {
            float dt = Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
            scroll = Mth.clamp(scrollSpring.step((float) targetScroll, dt, SCROLL_OMEGA, SCROLL_ZETA, false),
                    0.0f, maxScroll());
        }
        lastFrameMs = now;
    }

    public int getContentY() {
        return y + CONTENT_PAD_TOP - (int) Math.round(scroll);
    }

    public void reset() {
        scroll = 0;
        targetScroll = 0;
        scrollSpring.snap(0.0f);
    }

    public boolean isInside(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public int maxScroll() {
        return Math.max(0, contentHeight - h);
    }

    public void render(GuiGraphics g) {
        int max = maxScroll();
        MenuTheme.drawScrollFeather(g, x, y, Math.max(1, w - 10), h, scroll, max);
        MenuTheme.drawScrollbar(g, x + w - 7, y + 2, Math.max(1, h - 4), scroll, max, 3);
    }

    public boolean mouseClicked(double mx, double my, int btn) {
        boolean started = scrollbar.begin(mx, my, btn, x + w - 10, y, 8, h, contentHeight, scroll);
        if (started) {
            targetScroll = scroll;
            scrollSpring.snap((float) scroll);
        }
        return started;
    }

    public boolean mouseDragged(double my) {
        if (!scrollbar.isDragging()) return false;
        scroll = scrollbar.offset(my, h, contentHeight);
        targetScroll = scroll;
        scrollSpring.snap((float) scroll);
        return true;
    }

    public boolean mouseReleased() {
        return scrollbar.end();
    }

    public boolean mouseScrolled(double sy) {
        int max = maxScroll();
        targetScroll = Mth.clamp(targetScroll - sy * 22.0, 0, max);
        if (ClientVisualPreferences.isLowMotionEnabled()) {
            scroll = targetScroll;
            scrollSpring.snap((float) targetScroll);
        }
        return true;
    }
}
