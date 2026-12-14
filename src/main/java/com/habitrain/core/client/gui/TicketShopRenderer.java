package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v2.RoleFactionDisplay;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen.StoreItemWidget;
import io.wifi.starrailexpress.client.util.TMMItemTooltips;
import io.wifi.starrailexpress.shop.client.ShopPriceClientCache;
import io.wifi.starrailexpress.util.ShopEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemCooldowns;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * 「午夜餐车 · 黄铜补给票匣」（Midnight Dining Car · Brass Supply Ticket Case）.
 *
 * <p>Three-tier material & luminance hierarchy around upstream {@link StoreItemWidget} buttons,
 * preserving 100% of original purchase callbacks, indices, and {@link AppleShopPriceDisplay} offers:</p>
 * <ul>
 *   <li><b>Level 0 (Outer Case)</b>: Deep Morocco leather gradient ({@code 0xF2111A30 -> 0xF5090E1C}),
 *       4px chamfered double brushed-brass border, corner micro-rivets, and 22px dark nameplate header;</li>
 *   <li><b>Level -1 (Recessed Velvet Tray)</b>: 5px inset sunken dark well ({@code 0x8A04070E}) with top inner
 *       shadow, faint {@link TicketArt} sinusoidal guilloche security waves, last-row Art Deco guide-rail
 *       filigree, and a 2px vertical brass scroll bar when clamped to {@code 1..3} visible rows;</li>
 *   <li><b>Level +1 (Ticket Stub Cards, {@code 48×52})</b>: Vertical railway coupons with true 2px semicircular
 *       punch notches, 12px low-saturation type header bands, recessed center item medallions, smooth -1.5px
 *       hover lift, unaffordable/cooldown muted coral states, and strictly 1.0f native integer-pixel price digits.</li>
 * </ul>
 */
public final class TicketShopRenderer {
    public interface ScreenAccess {
        boolean habitrain$renderShopItem(StoreItemWidget widget, GuiGraphics graphics, int mouseX, int mouseY);
    }

    // ---- Level 0: Outer Morocco Leather Supply Case ----
    private static final int CASE_TOP = 0xF2111A30;
    private static final int CASE_BOTTOM = 0xF5090E1C;
    private static final int CASE_INNER_TRIM = 0x55D0A658;
    private static final int HEADER_BG_TOP = 0xFF070C18;
    private static final int HEADER_BG_BOT = 0xFF0B1325;
    private static final int HEADER_TITLE_INK = 0xFFF4EAD2;

    // ---- Level -1: Recessed Velvet Tray ----
    private static final int WELL_TOP = 0x9404070E;
    private static final int WELL_BOTTOM = 0xA8060B16;
    private static final int WELL_LIP = 0x3C8A6A35;

    // ---- Level +1: Contrasting Vertical Ticket Stubs (48x52) ----
    private static final int STUB_READY_TOP = 0xFF21345B;
    private static final int STUB_READY_BOT = 0xFF152340;
    private static final int STUB_HOVER_TOP = 0xFF2E4778;
    private static final int STUB_HOVER_BOT = 0xFF1D2F54;
    private static final int STUB_MUTED_TOP = 0xFF161D2E;
    private static final int STUB_MUTED_BOT = 0xFF0F1421;

    private static final int BAND_WEAPON_TOP = 0xFF4A1926;
    private static final int BAND_WEAPON_BOT = 0xFF331019;
    private static final int BAND_TOOL_TOP = 0xFF153830;
    private static final int BAND_TOOL_BOT = 0xFF0E2620;
    private static final int BAND_POISON_TOP = 0xFF1B2D58;
    private static final int BAND_POISON_BOT = 0xFF121E3D;

    private static final int PRICE_CORAL_UNAFFORDABLE = 0xFFE07A6A;
    private static final int PRICE_DISCOUNT = 0xFF9FE0BB;
    private static final int PRICE_INCREASE = 0xFFFFA594;

    private static final float SCROLL_DAMP_RATE = 18.0f;
    private static final float HOVER_DAMP_RATE = 18.0f;
    /** Matches vanilla {@code GuiGraphics#renderItemDecorations} Z-plane so overlay text sits above {@code renderItem} (Z=150) and below tray/docket overlays (Z>=210). */
    static final float ITEM_OVERLAY_TEXT_Z = 200.0f;

    private final Minecraft mc = Minecraft.getInstance();
    private @Nullable TicketShopLayout baseLayout;
    private @Nullable TicketShopLayout avoidedLayout;
    private @Nullable TicketShopLayout.InterpolatedFrame frame;
    private float avoidProgress;
    private List<StoreItemWidget> managedWidgets = List.of();
    private List<ShopEntry> liveEntries = List.of();
    private final Map<StoreItemWidget, Float> hoverProgress = new IdentityHashMap<>();
    private final Map<StoreItemWidget, float[]> animatedCardPos = new IdentityHashMap<>();
    private @Nullable StoreItemWidget hovered;
    private @Nullable ShopEntry hoveredEntry;
    private @Nullable Price hoveredPrice;
    private boolean pointerBlocked;

    // Vertical scroll state for overflow shops (> maxFitRows)
    private float scrollY;
    private float targetScrollY;
    private boolean draggingScrollbar;
    private long lastFrameMs = -1L;
    private float lastDt = 0.016f;

    public void layout(TicketShopLayout layout, List<StoreItemWidget> widgets,
                       @Nullable Button previous, @Nullable Button next) {
        this.baseLayout = layout;
        this.avoidedLayout = layout;
        this.avoidProgress = 0.0f;
        this.frame = TicketShopLayout.interpolate(layout, layout, 0.0f);
        this.managedWidgets = widgets != null ? widgets : List.of();
        this.hovered = null;
        int maxScroll = this.frame.maxScrollPx();
        this.targetScrollY = Mth.clamp(this.targetScrollY, 0.0f, maxScroll);
        this.scrollY = Mth.clamp(this.scrollY, 0.0f, maxScroll);
        applyWidgetPositions();

        // Hide legacy pagination buttons in decorated mode; internal smooth wheel scrolling handles overflow
        hidePageButton(previous);
        hidePageButton(next);
    }

    /**
     * Synchronizes the shop's smooth left-avoidance state with the crew docket's live spring progress.
     * When the docket is active, locks directly to its second-order spring progress so both panels move in
     * exact phase with zero lag and zero mid-flight overlap; if the docket deactivates mid-screen, eases
     * smoothly back to the centered expanded layout.
     */
    public void syncDocketAvoidance(
            @Nullable TicketShopLayout nextAvoidedLayout,
            float targetAvoidProgress,
            boolean docketActive,
            boolean snap
    ) {
        if (baseLayout == null) {
            return;
        }
        float clampedTarget = Mth.clamp(targetAvoidProgress, 0.0f, 1.0f);
        boolean anim = !snap && !ClientVisualPreferences.isLightweightInventory()
                && mc.options != null && mc.options.screenEffectScale().get() > 0.01;
        if (docketActive) {
            this.avoidedLayout = nextAvoidedLayout != null ? nextAvoidedLayout : baseLayout;
            this.avoidProgress = clampedTarget;
        } else if (!anim || this.avoidProgress <= 0.001f) {
            this.avoidProgress = 0.0f;
            this.avoidedLayout = baseLayout;
        } else {
            this.avoidProgress = DecoArt.approach(this.avoidProgress, 0.0f, lastDt, 10.0f);
            if (this.avoidProgress <= 0.001f) {
                this.avoidProgress = 0.0f;
                this.avoidedLayout = baseLayout;
            }
        }
        this.frame = TicketShopLayout.interpolate(baseLayout, avoidedLayout, avoidProgress);
        int maxScroll = this.frame.maxScrollPx();
        this.targetScrollY = Mth.clamp(this.targetScrollY, 0.0f, maxScroll);
        this.scrollY = Mth.clamp(this.scrollY, 0.0f, maxScroll);
        applyWidgetPositions();
    }

    private void applyWidgetPositions() {
        animatedCardPos.clear();
        if (baseLayout == null || frame == null) {
            return;
        }
        float vpTop = frame.viewportTop();
        float vpBot = frame.viewportBottom();
        boolean scissorCards = frame.shouldScissorCards();
        int cardW = baseLayout.cardWidth();
        int cardH = baseLayout.cardHeight();
        for (int i = 0; i < managedWidgets.size(); i++) {
            StoreItemWidget widget = managedWidgets.get(i);
            if (i >= baseLayout.count()) {
                widget.visible = false;
                widget.active = false;
                continue;
            }
            float fx = frame.cardX(i);
            float fy = frame.cardY(i, scrollY);
            animatedCardPos.put(widget, new float[]{fx, fy});
            boolean inView = !scissorCards
                    || (fy + cardH > vpTop + 1.0f && fy < vpBot - 1.0f);
            widget.setWidth(cardW);
            widget.setHeight(cardH);
            widget.setPosition(Math.round(fx), Math.round(fy));
            widget.visible = inView;
            widget.active = inView;
        }
    }

    private static void hidePageButton(@Nullable Button button) {
        if (button == null) {
            return;
        }
        button.visible = false;
        button.active = false;
    }

    public void clearLayout() {
        baseLayout = null;
        avoidedLayout = null;
        frame = null;
        avoidProgress = 0.0f;
        managedWidgets = List.of();
        animatedCardPos.clear();
        hovered = null;
        hoveredEntry = null;
        hoveredPrice = null;
        hoverProgress.clear();
        draggingScrollbar = false;
        lastFrameMs = -1L;
    }

    public void resetScroll() {
        scrollY = 0.0f;
        targetScrollY = 0.0f;
        draggingScrollbar = false;
    }

    /** Returns the un-avoided centered base layout (used by {@link AppleInventoryCrewDocket} to avoid feedback loops). */
    public @Nullable TicketShopLayout baseLayout() {
        return baseLayout;
    }

    public @Nullable TicketShopLayout currentLayout() {
        return frame != null ? frame.activeLayout() : baseLayout;
    }

    public @Nullable TicketShopLayout.InterpolatedFrame currentFrame() {
        return frame;
    }

    public int currentHotbarY() {
        if (frame != null) {
            return frame.hotbarY();
        }
        return baseLayout != null ? baseLayout.hotbarY() : 0;
    }

    public float avoidanceProgress() {
        return avoidProgress;
    }

    public boolean contains(double mouseX, double mouseY) {
        return frame != null && frame.contains(mouseX, mouseY);
    }

    public boolean isScrollable() {
        return frame != null && frame.scrollable() && frame.maxScrollPx() > 0;
    }

    /**
     * True when a click lands inside the outer shop box (e.g. header/footer rim) outside the card viewport,
     * preventing clicks on the clipped-out top/bottom edge of a partially scrolled {@link StoreItemWidget}.
     */
    public boolean shouldConsumeNonViewportClick(double mouseX, double mouseY, int button) {
        if (frame == null || !frame.contains(mouseX, mouseY)) {
            return false;
        }
        if (button == 0 && isScrollable() && isOverScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            updateScrollFromPointerY(mouseY);
            return true;
        }
        return frame.shouldScissorCards() && !frame.containsInViewport(mouseX, mouseY);
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (draggingScrollbar && button == 0 && isScrollable()) {
            updateScrollFromPointerY(mouseY);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(int button) {
        if (draggingScrollbar && button == 0) {
            draggingScrollbar = false;
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollYDelta) {
        if (!isScrollable() || frame == null || baseLayout == null || !frame.contains(mouseX, mouseY)) {
            return false;
        }
        if (Math.abs(scrollYDelta) < 1.0e-4) {
            return false;
        }
        float step = (baseLayout.cardHeight() + baseLayout.gap()) * 0.85f;
        targetScrollY = Mth.clamp(targetScrollY - (float) scrollYDelta * step, 0.0f, frame.maxScrollPx());
        if (ClientVisualPreferences.isLightweightInventory()) {
            scrollY = targetScrollY;
            applyWidgetPositions();
        }
        return true;
    }

    private boolean isOverScrollbar(double mouseX, double mouseY) {
        if (frame == null || !isScrollable()) {
            return false;
        }
        float sbRight = frame.trayLeft() + frame.trayWidth();
        float sbLeft = sbRight - 9.0f;
        return mouseX >= sbLeft && mouseX <= sbRight
                && mouseY >= frame.trayTop() && mouseY <= frame.trayTop() + frame.trayHeight();
    }

    private void updateScrollFromPointerY(double mouseY) {
        if (frame == null || !isScrollable()) {
            return;
        }
        float trackTop = frame.trayTop() + 4.0f;
        float trackH = Math.max(12.0f, frame.trayHeight() - 8.0f);
        float maxScroll = frame.maxScrollPx();
        float thumbH = computeThumbHeight(trackH, frame.activeLayout());
        float travel = Math.max(1.0f, trackH - thumbH);
        float ratio = Mth.clamp(((float) mouseY - trackTop - thumbH * 0.5f) / travel, 0.0f, 1.0f);
        targetScrollY = ratio * maxScroll;
        scrollY = targetScrollY;
        applyWidgetPositions();
    }

    private static float computeThumbHeight(float trackH, TicketShopLayout l) {
        float ratio = (float) l.viewportCardsHeight() / Math.max(1, l.contentHeight());
        return Mth.clamp(trackH * ratio, 12.0f, trackH);
    }

    public void beginFrame(List<ShopEntry> liveEntries, boolean pointerBlocked) {
        this.liveEntries = liveEntries != null ? liveEntries : List.of();
        this.pointerBlocked = pointerBlocked;
        this.hovered = null;
        this.hoveredEntry = null;
        this.hoveredPrice = null;

        long now = Util.getMillis();
        this.lastDt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        this.lastFrameMs = now;

        if (frame != null) {
            int maxScroll = frame.maxScrollPx();
            targetScrollY = Mth.clamp(targetScrollY, 0.0f, maxScroll);
            if (ClientVisualPreferences.isLightweightInventory() || Math.abs(targetScrollY - scrollY) < 0.2f) {
                scrollY = targetScrollY;
            } else {
                float alpha = 1.0f - (float) Math.exp(-SCROLL_DAMP_RATE * lastDt);
                scrollY = Mth.lerp(alpha, scrollY, targetScrollY);
            }
            applyWidgetPositions();
        }
    }

    public void renderPanel(GuiGraphics g) {
        if (baseLayout == null || frame == null || baseLayout.count() == 0) {
            return;
        }
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        boolean morphing = frame.isMorphing();
        float motionPulse = morphing && !lightweight ? Mth.sin(frame.progress() * Mth.PI) : 0.0f;
        float x = frame.left();
        float y = frame.top();
        float w = frame.width();
        float h = frame.height();
        float headerH = baseLayout.header();
        float tx = frame.trayLeft();
        float ty = frame.trayTop();
        float tw = frame.trayWidth();
        float th = frame.trayHeight();

        GuiGeo geo = GuiGeo.begin(g);

        // 1. Soft multi-band drop shadow beneath the leather supply box (subtly lifts while gliding)
        if (!lightweight) {
            float shadowBoost = 1.0f + 0.24f * motionPulse;
            for (int i = 3; i >= 1; i--) {
                float spread = i * 1.4f * shadowBoost;
                geo.convexV(
                        RailArt.chamfer(x - spread * 0.6f, y + 1.5f + spread * 0.5f,
                                w + spread * 1.2f, h + spread * 0.7f, 4.0f + spread * 0.6f),
                        y, y + h + spread,
                        RailArt.a(0xFF000000, 0.11f),
                        RailArt.a(0xFF000000, 0.15f));
            }
        } else {
            geo.convexV(RailArt.chamfer(x + 1.0f, y + 2.0f, w, h, 4.0f), y + 2.0f, y + h + 2.0f,
                    0x44000000, 0x44000000);
        }

        // 2. Level 0: Outer Deep Morocco Leather Case
        geo.convexV(RailArt.chamfer(x, y, w, h, 4.0f), y, y + h, CASE_TOP, CASE_BOTTOM);

        // 3. Dedicated 22px Obsidian Nameplate Header Band
        geo.convexV(new float[]{
                x + 4.0f, y,
                x + w - 4.0f, y,
                x + w, y + 4.0f,
                x + w, y + headerH - 1.0f,
                x, y + headerH - 1.0f,
                x, y + 4.0f
        }, y, y + headerH - 1.0f, HEADER_BG_TOP, HEADER_BG_BOT);
        // Subtle top leather catchlight
        geo.line(x + 4.5f, y + 0.8f, x + w - 4.5f, y + 0.8f, 0.6f, RailArt.a(RailArt.BRASS_LIGHT, 0.32f));

        // Header bottom double brass divider beam + center diamond
        float ruleY = y + headerH - 1.0f;
        geo.line(x + 5.0f, ruleY, x + w - 5.0f, ruleY, 0.85f, RailArt.a(RailArt.BRASS, 0.82f));
        geo.line(x + 8.0f, ruleY + 1.4f, x + w - 8.0f, ruleY + 1.4f, 0.5f, RailArt.a(RailArt.BRASS_DIM, 0.45f));
        geo.diamond(x + w * 0.5f, ruleY, 2.2f, 1.5f, RailArt.BRASS_LIGHT);

        // 3.5 / 4. Double Brushed-Brass Chamfer Border & 4 Corner Micro-Rivets (F6 简洁模式收敛为单线利落边框)
        int outerRimColor = motionPulse > 0.01f
                ? GuiGeo.lerpColor(RailArt.BRASS_DIM, RailArt.BRASS_LIGHT, 0.28f * motionPulse)
                : RailArt.BRASS_DIM;
        geo.outline(RailArt.chamfer(x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, 4.0f), 1.0f, outerRimColor);
        if (!lightweight) {
            geo.outline(RailArt.chamfer(x + 2.0f, y + 2.0f, w - 4.0f, h - 4.0f, 3.0f), 0.6f, CASE_INNER_TRIM);
            if (motionPulse > 0.01f) {
                geo.line(x + 1.2f, y + 5.0f, x + 1.2f, y + h - 5.0f, 0.8f,
                        RailArt.a(RailArt.CHAMPAGNE, 0.42f * motionPulse));
            }
            drawCornerRivets(geo, x, y, w, h);
        }

        // 5. Level -1: 5px-Inset Recessed Velvet Tray
        geo.convexV(RailArt.chamfer(tx, ty, tw, th, 2.5f), ty, ty + th, WELL_TOP, WELL_BOTTOM);
        // Top & left recessed inner shadow
        geo.rectV(tx + 2.0f, ty, tx + tw - 2.0f, ty + 2.2f, 0x6E000000, 0x00000000);
        geo.rectH(tx, ty + 2.0f, tx + 2.0f, ty + th - 2.0f, 0x52000000, 0x00000000);
        // Recessed brass lip outline
        geo.outline(RailArt.chamfer(tx + 0.3f, ty + 0.3f, tw - 0.6f, th - 0.6f, 2.5f), 0.55f, WELL_LIP);

        // Procedural sinusoidal TicketArt security guilloche across the velvet floor (alpha <= 0.10)
        if (!lightweight) {
            drawTrayGuilloche(geo, tx + 4.0f, ty + 3.0f, tw - 8.0f - frame.scrollbarGutter(), th - 6.0f);
        }

        // Art Deco brass guide-rail filigree in flanking pockets when the last row is 1 card shorter
        if (frame.flankingRailAlpha() > 0.02f) {
            drawLastRowFlankingRails(geo, frame);
        }

        // 2px Brushed-Brass Vertical Scrollbar inside the right tray gutter when scrollable
        if (frame.scrollbarAlpha() > 0.02f && frame.maxScrollPx() > 0) {
            drawVerticalScrollbar(geo, frame, frame.scrollbarAlpha());
        }

        Font font = mc.font;
        Component title = TicketArt.fit(font, Component.translatable("inventory.habitrain_core.ticket.shop"), w - 10.0f);
        int titleW = font.width(title);
        float sideSpace = (w - titleW) * 0.5f;
        if (sideSpace >= 18.0f) {
            float crestCx = x + 11.5f;
            float crestCy = y + 10.5f;
            geo.diamondOutline(crestCx, crestCy, 4.2f, 4.2f, 0.7f, RailArt.a(RailArt.BRASS, 0.88f));
            geo.diamond(crestCx, crestCy, 2.1f, 2.1f, resolveRoleFactionAccent());
        }
        float availWingHalf = sideSpace - 24.0f - 6.0f;
        if (!lightweight && availWingHalf >= 12.0f) {
            RailArt.drawTitleWings(geo, x + w * 0.5f, y + 10.5f,
                    titleW * 0.5f + 6.0f, Math.min(26.0f, availWingHalf), RailArt.BRASS, 0.65f);
        }

        geo.end();

        // Crisp 1.0f native integer-pixel header typography when settled, sub-pixel smooth while gliding
        float titleFx = x + sideSpace;
        float titleFy = y + (headerH - 1.0f - font.lineHeight) * 0.5f;
        if (morphing) {
            g.pose().pushPose();
            try {
                g.pose().translate(titleFx, titleFy, 0.0f);
                g.drawString(font, title, 0, 0, HEADER_TITLE_INK, false);
            } finally {
                g.pose().popPose();
            }
        } else {
            g.drawString(font, title, Math.round(titleFx), Math.round(titleFy), HEADER_TITLE_INK, false);
        }

        // Item-count / visible scroll range micro-tag in header (e.g. "1–8 / 12" when scrollable)
        if (w >= 176.0f) {
            TicketShopLayout activeLayout = frame.activeLayout();
            String countTag = buildHeaderCountTag(activeLayout);
            float tagScale = TicketArt.crispAscii(0.75f);
            float tagW = font.width(countTag) * tagScale;
            float rightSlotX = x + w - 8.0f - tagW;
            if (rightSlotX > titleFx + titleW + 6.0f) {
                int tagCol = activeLayout.scrollable()
                        ? RailArt.a(RailArt.BRASS_LIGHT, 0.90f)
                        : RailArt.a(RailArt.TEXT_MUTED, 0.82f);
                TicketArt.drawScaled(g, font, Component.literal(countTag),
                        morphing ? rightSlotX : TicketArt.snap(rightSlotX),
                        morphing ? (y + (headerH - 1.0f - 8.0f * tagScale) * 0.5f)
                                : TicketArt.snap(y + (headerH - 1.0f - 8.0f * tagScale) * 0.5f),
                        tagScale, tagCol);
            }
        }

        g.flush();
        RenderSystem.enableDepthTest();
    }

    private String buildHeaderCountTag(TicketShopLayout l) {
        if (!l.scrollable() || l.maxScrollPx() <= 0) {
            return String.valueOf(l.count());
        }
        int rowPitch = l.cardHeight() + l.gap();
        float clampedScroll = Mth.clamp(scrollY, 0.0f, l.maxScrollPx());
        int firstRow = Mth.clamp((int) Math.floor((clampedScroll + rowPitch * 0.35f) / Math.max(1, rowPitch)),
                0, Math.max(0, l.totalRows() - 1));
        int lastRow = Mth.clamp((int) Math.floor((clampedScroll + l.viewportCardsHeight() - rowPitch * 0.25f) / Math.max(1, rowPitch)),
                firstRow, l.totalRows() - 1);
        int firstItem = Math.min(l.count(), firstRow * l.columns() + 1);
        int lastItem = Math.min(l.count(), (lastRow + 1) * l.columns());
        return firstItem + "–" + lastItem + "/" + l.count();
    }

    /**
     * 在所有商品卡片绘制完毕后叠加视口顶/底渐隐暗幕与高反差滑块，确保滚动截断处自然消隐且余量一目了然。
     */
    public void renderViewportOverlay(GuiGraphics g) {
        if (frame == null || frame.scrollbarAlpha() <= 0.02f || frame.maxScrollPx() <= 0) {
            return;
        }
        float sbAlpha = frame.scrollbarAlpha();
        float vx0 = frame.trayLeft() + 1.0f;
        float vx1 = frame.trayLeft() + frame.trayWidth() - frame.scrollbarGutter() - 1.0f;
        float vy0 = frame.viewportTop();
        float vy1 = frame.viewportBottom();
        float maxScroll = Math.max(1.0f, frame.maxScrollPx());

        GuiGeo geo = GuiGeo.begin(g);
        if (scrollY > 1.0f) {
            float fadeA = Mth.clamp(scrollY / 14.0f, 0.0f, 1.0f) * sbAlpha;
            float fh = Math.min(10.0f, (vy1 - vy0) * 0.22f);
            geo.rectV(vx0, vy0, vx1, vy0 + fh,
                    RailArt.a(0xFF050914, 0.88f * fadeA), RailArt.a(0xFF050914, 0.0f));
        }
        if (scrollY < maxScroll - 1.0f) {
            float rem = maxScroll - scrollY;
            float fadeA = Mth.clamp(rem / 14.0f, 0.0f, 1.0f) * sbAlpha;
            float fh = Math.min(11.0f, (vy1 - vy0) * 0.24f);
            geo.rectV(vx0, vy1 - fh, vx1, vy1,
                    RailArt.a(0xFF050914, 0.0f), RailArt.a(0xFF050914, 0.92f * fadeA));
            float cx = (vx0 + vx1) * 0.5f;
            float cy = vy1 - 2.4f;
            int hintCol = RailArt.a(RailArt.BRASS_LIGHT, 0.72f * fadeA);
            geo.tri(cx - 2.4f, cy - 1.3f, hintCol, cx + 2.4f, cy - 1.3f, hintCol, cx, cy + 1.1f, hintCol);
        }
        drawVerticalScrollbar(geo, frame, sbAlpha);
        geo.end();
    }

    private static void drawCornerRivets(GuiGeo geo, float x, float y, float w, float h) {
        float[][] pts = {
                {x + 4.8f, y + 4.8f},
                {x + w - 4.8f, y + 4.8f},
                {x + 4.8f, y + h - 4.8f},
                {x + w - 4.8f, y + h - 4.8f}
        };
        for (float[] pt : pts) {
            geo.disc(pt[0], pt[1] + 0.4f, 1.35f, 0x8002040A);
            geo.disc(pt[0], pt[1], 1.15f, 0xCCD0A658);
            geo.rect(pt[0] - 0.4f, pt[1] - 0.4f, pt[0] + 0.2f, pt[1] + 0.2f, 0x99FFF4DA);
        }
    }

    private static void drawTrayGuilloche(GuiGeo geo, float gx, float gy, float gw, float gh) {
        if (gw < 24.0f || gh < 20.0f) {
            return;
        }
        int lines = gh > 120.0f ? 6 : 4;
        int waveInk = 0x168FB0FF;
        int brassInk = 0x14D0A658;
        float step = Math.max(5.0f, gw / 28.0f);
        for (int k = 0; k < lines; k++) {
            float base = Mth.lerp((k + 0.5f) / lines, gy + 4.0f, gy + gh - 4.0f);
            float amp = Math.min(3.2f, gh * 0.045f + 0.8f);
            float phase = TicketArt.hash(913 + k * 17) * Mth.TWO_PI;
            int ink = (k & 1) == 0 ? waveInk : brassInk;
            float prevX = gx;
            float prevY = base + Mth.sin(phase) * amp;
            for (float cx = gx + step; cx <= gx + gw + 0.01f; cx += step) {
                float clampedX = Math.min(gx + gw, cx);
                float relX = clampedX - gx;
                float cy = base + Mth.sin(relX * 0.09f + phase) * amp
                        + Mth.sin(relX * 0.037f + phase * 1.6f) * (amp * 0.45f);
                geo.line(prevX, prevY, clampedX, cy, 0.55f, ink);
                prevX = clampedX;
                prevY = cy;
            }
        }
    }

    private static void drawLastRowFlankingRails(GuiGeo geo, TicketShopLayout.InterpolatedFrame f) {
        TicketShopLayout l = f.activeLayout();
        int lastRowIdx = l.totalRows() - 1;
        if (lastRowIdx <= 0) {
            return;
        }
        int lastRowStart = lastRowIdx * l.columns();
        int lastRowCount = l.count() - lastRowStart;
        if (lastRowCount <= 0 || lastRowCount >= l.columns()) {
            return;
        }
        float alpha = f.flankingRailAlpha();
        float trayInnerLeft = f.left() + l.padding();
        float trayInnerRight = f.left() + f.width() - l.padding() - f.scrollbarGutter();
        float firstCardLeft = f.cardX(lastRowStart);
        float lastCardRight = f.cardX(l.count() - 1) + l.cardWidth();
        float midY = f.cardY(lastRowStart, 0.0f) + l.cardHeight() * 0.5f;

        drawGuideRailSegment(geo, trayInnerLeft + 2.0f, firstCardLeft - 5.0f, midY, true, alpha);
        drawGuideRailSegment(geo, lastCardRight + 5.0f, trayInnerRight - 2.0f, midY, false, alpha);
    }

    private static void drawGuideRailSegment(GuiGeo geo, float x0, float x1, float cy, boolean leftSide, float alpha) {
        float span = x1 - x0;
        if (span < 10.0f || alpha <= 0.02f) {
            return;
        }
        int railColor = RailArt.a(0xFF8A6A35, 0.18f * alpha);
        int tickColor = RailArt.a(0xFF8A6A35, 0.13f * alpha);
        int diamondColor = RailArt.a(0xFFD0A658, 0.30f * alpha);
        geo.line(x0, cy - 1.5f, x1, cy - 1.5f, 0.55f, railColor);
        geo.line(x0, cy + 1.5f, x1, cy + 1.5f, 0.55f, railColor);
        for (float sx = x0 + 2.5f; sx < x1 - 2.0f; sx += 4.5f) {
            geo.rect(sx, cy - 2.4f, sx + 0.9f, cy + 2.4f, tickColor);
        }
        float stopX = leftSide ? x1 - 1.5f : x0 + 1.5f;
        geo.diamond(stopX, cy, 1.8f, 1.8f, diamondColor);
    }

    private void drawVerticalScrollbar(GuiGeo geo, TicketShopLayout.InterpolatedFrame f, float alpha) {
        if (alpha <= 0.02f) {
            return;
        }
        TicketShopLayout l = f.activeLayout();
        float trackW = 3.0f;
        float trackX = f.trayLeft() + f.trayWidth() - trackW - 2.2f;
        float trackTop = f.trayTop() + 3.5f;
        float trackH = Math.max(12.0f, f.trayHeight() - 7.0f);
        geo.rect(trackX - 0.5f, trackTop - 0.5f, trackX + trackW + 0.5f, trackTop + trackH + 0.5f,
                RailArt.a(0xFF020409, 0.87f * alpha));
        geo.rectOutline(trackX - 0.5f, trackTop - 0.5f, trackX + trackW + 0.5f, trackTop + trackH + 0.5f,
                0.55f, RailArt.a(0xFF8A6A35, 0.45f * alpha));

        float maxScroll = Math.max(1.0f, f.maxScrollPx());
        float thumbH = computeThumbHeight(trackH, l);
        float travel = Math.max(0.0f, trackH - thumbH);
        float thumbY = trackTop + travel * Mth.clamp(scrollY / maxScroll, 0.0f, 1.0f);
        int thumbTopCol = RailArt.a(draggingScrollbar ? 0xFFFFFFFF : RailArt.CHAMPAGNE, alpha);
        int thumbBotCol = RailArt.a(draggingScrollbar ? RailArt.CHAMPAGNE : RailArt.BRASS, alpha);
        geo.rectV(trackX, thumbY, trackX + trackW, thumbY + thumbH, thumbTopCol, thumbBotCol);
        if (thumbH >= 10.0f) {
            float midY = thumbY + thumbH * 0.5f;
            int gripCol = RailArt.a(0xFF3A2810, 0.53f * alpha);
            geo.line(trackX + 0.5f, midY - 1.2f, trackX + trackW - 0.5f, midY - 1.2f, 0.45f, gripCol);
            geo.line(trackX + 0.5f, midY + 1.2f, trackX + trackW - 0.5f, midY + 1.2f, 0.45f, gripCol);
        }
    }

    public void renderItem(StoreItemWidget widget, GuiGraphics g, int mouseX, int mouseY) {
        if (baseLayout == null || frame == null || widget.getWidth() <= 0 || widget.getHeight() <= 0) {
            return;
        }
        ShopEntry entry = widget.index >= 0 && widget.index < liveEntries.size()
                ? liveEntries.get(widget.index) : widget.entry;
        Price price = priceOf(widget, entry);

        boolean scissored = frame.shouldScissorCards();
        boolean inViewport = !scissored || frame.containsInViewport(mouseX, mouseY);
        boolean selected = !pointerBlocked && inViewport && widget.isHoveredOrFocused();
        if (selected) {
            hovered = widget;
            hoveredEntry = entry;
            hoveredPrice = price;
        }

        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        float prevHover = hoverProgress.getOrDefault(widget, 0.0f);
        float targetHover = selected ? 1.0f : 0.0f;
        float hoverT;
        if (lightweight || Math.abs(targetHover - prevHover) < 0.01f) {
            hoverT = targetHover;
        } else {
            hoverT = Mth.lerp(1.0f - (float) Math.exp(-HOVER_DAMP_RATE * lastDt), prevHover, targetHover);
        }
        hoverProgress.put(widget, hoverT);

        boolean affordable = canAfford(entry, price.effective());
        float cooldownPct = 0.0f;
        int cooldownRemainingSec = 0;
        if (mc.player != null && !entry.stack().isEmpty()) {
            SREPlayerShopComponent shopComp = SREPlayerShopComponent.KEY.getNullable(mc.player);
            if (shopComp != null) {
                cooldownPct = shopComp.getShopCooldownPercent(entry, 0.0f);
                if (cooldownPct > 0.001f) {
                    cooldownRemainingSec = shopComp.getShopCooldownRemainingSeconds(entry);
                }
            }
        }
        boolean onCooldown = cooldownPct > 0.001f;
        boolean muted = !affordable || onCooldown;

        float w = widget.getWidth();
        float h = widget.getHeight();
        float liftY = lightweight ? 0.0f : (-1.2f * hoverT);
        float[] cardPos = animatedCardPos.get(widget);
        float drawX = cardPos != null ? cardPos[0] : widget.getX();
        float drawY = cardPos != null ? cardPos[1] : widget.getY();

        if (scissored) {
            g.enableScissor(
                    Math.round(frame.trayLeft() + 1.0f),
                    Math.round(frame.viewportTop()),
                    Math.round(frame.trayLeft() + frame.trayWidth() - 1.0f),
                    Math.round(frame.viewportBottom()));
        }
        g.pose().pushPose();
        try {
            g.pose().translate(drawX, drawY + liftY, 0.0f);

            int paperTop = muted
                    ? GuiGeo.lerpColor(STUB_MUTED_TOP, 0xFF1F2840, hoverT * 0.65f)
                    : GuiGeo.lerpColor(STUB_READY_TOP, STUB_HOVER_TOP, hoverT);
            int paperBot = muted
                    ? GuiGeo.lerpColor(STUB_MUTED_BOT, 0xFF141B2D, hoverT * 0.65f)
                    : GuiGeo.lerpColor(STUB_READY_BOT, STUB_HOVER_BOT, hoverT);

            int[] bandColors = resolveTypeBandColors(entry.type());
            int bandTop = muted ? desaturateBand(bandColors[0]) : bandColors[0];
            int bandBot = muted ? desaturateBand(bandColors[1]) : bandColors[1];

            float perfY = h - 14.0f; // y = 38 on 52px stub
            float notchR = 2.0f;
            float corner = 2.5f;

            GuiGeo geo = GuiGeo.begin(g);

            // Subtle elevation shadow beneath lifted ticket stub
            if (!lightweight && hoverT > 0.03f) {
                geo.convexV(RailArt.chamfer(0.5f, 1.5f + hoverT * 1.2f, w - 1.0f, h - 0.5f, corner),
                        1.5f, h + 2.0f,
                        RailArt.a(0xFF000000, 0.28f * hoverT),
                        RailArt.a(0xFF000000, 0.36f * hoverT));
            }

            // Vertical ticket coupon body with true left & right 2px semicircular punch notches at perfY
            drawVerticalNotchedStub(geo, w, h, corner, perfY, notchR, paperTop, paperBot);

            // Top 12px low-saturation type color band
            float bandH = 12.0f;
            geo.convexV(new float[]{
                    corner, 0.0f,
                    w - corner, 0.0f,
                    w, corner,
                    w, bandH,
                    0.0f, bandH,
                    0.0f, corner
            }, 0.0f, bandH, bandTop, bandBot);
            geo.line(1.5f, bandH, w - 1.5f, bandH, 0.55f,
                    RailArt.a(muted ? 0xFF6E778C : RailArt.BRASS, muted ? 0.35f : 0.55f));

            // Recessed center item medallion (cx = 24, cy = 25)
            float medCx = w * 0.5f;
            float medCy = 25.0f;
            geo.disc(medCx, medCy, 10.6f, 10.6f,
                    muted ? 0x52050811 : 0x6E060A15,
                    muted ? 0x2E050811 : 0x40091124);
            int ringCol = muted
                    ? RailArt.a(0xFF6D768E, 0.35f + 0.25f * hoverT)
                    : GuiGeo.lerpColor(RailArt.a(RailArt.BRASS_DIM, 0.65f), RailArt.BRASS_LIGHT, hoverT);
            geo.ring(medCx, medCy, 9.9f, 10.6f, ringCol);

            // Perforation dashes across perfY between the 2px punch notches
            int dashCol = muted
                    ? RailArt.a(0xFF727B91, 0.42f)
                    : RailArt.a(GuiGeo.lerpColor(RailArt.BRASS_DIM, RailArt.BRASS_LIGHT, hoverT), 0.72f);
            for (float dx = notchR + 2.5f; dx < w - notchR - 2.5f; dx += 3.6f) {
                geo.line(dx, perfY, Math.min(w - notchR - 2.5f, dx + 1.9f), perfY, 0.55f, dashCol);
            }

            // Outer ticket border along chamfered & notched perimeter
            int borderCol = muted
                    ? GuiGeo.lerpColor(0x665E6882, 0xAA8A95B2, hoverT)
                    : GuiGeo.lerpColor(0x998A6A35, RailArt.BRASS_LIGHT, hoverT);
            float borderThick = selected ? 1.05f : 0.65f;
            drawVerticalNotchedOutline(geo, w, h, corner, perfY, notchR, borderThick, borderCol);

            geo.end();

            // Soft warm brass glow behind hovered affordable ticket item
            if (!lightweight && !muted && hoverT > 0.04f) {
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow(medCx, medCy, 15.0f, 13.0f, RailArt.BRASS_LIGHT, Math.round(42 * hoverT));
                glow.end();
            }

            // Item name in top 12px band: strictly integer-screen-pixel aligned via TicketArt.crispFor
            Font font = mc.font;
            String rawName = entry.stack().getHoverName().getString();
            float nameScale = TicketArt.crispFor(rawName, 0.75f);
            int maxNameLogicalW = Math.max(12, (int) Math.floor((w - 2.4f) / nameScale));
            String shownName = rawName;
            if (font.width(shownName) > maxNameLogicalW) {
                int ellipsisW = font.width("…");
                shownName = font.plainSubstrByWidth(shownName, Math.max(4, maxNameLogicalW - ellipsisW)) + "…";
            }
            int nameInk = muted
                    ? (affordable ? 0xFFD0D8EA : 0xFFC5CEE0)
                    : (selected ? RailArt.CHAMPAGNE : 0xFFF4EFE2);
            float nameY = Math.max(1.2f, (12.0f - font.lineHeight * nameScale) * 0.5f + 0.4f);
            TicketArt.drawCentered(g, font, Component.literal(shownName),
                    TicketArt.snap(w * 0.5f), TicketArt.snap(nameY), nameScale, nameInk);

            // Crisp 16x16 item stack centered in medallion at (16, 17).
            // Do not call renderItemDecorations here: vanilla draws handheld ItemCooldowns wipe boxes on top of shop cards.
            int itemX = Math.round((w - 16.0f) * 0.5f);
            int itemY = 17;
            g.renderItem(entry.stack(), itemX, itemY);

            int stackCount = entry.stack().getCount();
            if (stackCount > 1 && !onCooldown) {
                g.flush();
                RenderSystem.disableDepthTest();
                String cntStr = "×" + stackCount;
                float cntScale = TicketArt.crispAscii(0.75f);
                float cntW = font.width(cntStr) * cntScale;
                float cntH = 8.0f * cntScale;
                float cntRight = medCx + 8.6f;
                float cntTop = medCy + 8.4f - cntH;
                GuiGeo badge = GuiGeo.begin(g);
                badge.rect(cntRight - cntW - 1.2f, cntTop - 0.6f, cntRight + 0.8f, cntTop + cntH + 0.2f, 0xCC060B16);
                badge.end();
                g.pose().pushPose();
                g.pose().translate(0.0f, 0.0f, ITEM_OVERLAY_TEXT_Z);
                TicketArt.drawScaled(g, font, Component.literal(cntStr),
                        TicketArt.snap(cntRight - cntW), TicketArt.snap(cntTop), cntScale, RailArt.CHAMPAGNE);
                g.pose().popPose();
            }

            if (onCooldown) {
                g.flush();
                RenderSystem.disableDepthTest();
                GuiGeo cdGeo = GuiGeo.begin(g);
                // 圆形径向暗幕 + 围绕徽章外圈的琥珀金冷却倒计时圆弧（彻底消除生硬灰方块压圆环的破形感）
                cdGeo.disc(medCx, medCy, 9.9f, 9.9f, 0xBD060A15, 0x9E060A15);
                float startA = -Mth.HALF_PI;
                float sweepA = Mth.TWO_PI * Mth.clamp(cooldownPct, 0.02f, 1.0f);
                cdGeo.arc(medCx, medCy, 9.35f, 10.65f, 1.0f, startA, startA + sweepA, 0xFFE8B866, 0xFFD09542);
                cdGeo.end();
                if (cooldownRemainingSec > 0) {
                    String secStr = cooldownRemainingSec + "s";
                    float secScale = TicketArt.crispAscii(0.75f);
                    float secW = font.width(secStr) * secScale;
                    float secY = medCy - (8.0f * secScale) * 0.5f + 0.3f;
                    g.pose().pushPose();
                    g.pose().translate(TicketArt.snap(medCx - secW * 0.5f), TicketArt.snap(secY), ITEM_OVERLAY_TEXT_Z);
                    g.pose().scale(secScale, secScale, 1.0f);
                    g.drawString(font, secStr, 0, 0, 0xFFF4EAD2, true);
                    g.pose().popPose();
                }
            }

            // Bottom stub price: STRICTLY 1.0f native integer-pixel font scale; decouple cooldown from unaffordable!
            String glyph = entry.currency() == ShopEntry.Currency.MINIGAME_TOKEN ? "◆" : "\uE781";
            String priceText = price.effective() + glyph;
            int priceInk;
            if (!affordable) {
                priceInk = PRICE_CORAL_UNAFFORDABLE;
            } else if (onCooldown) {
                priceInk = 0xFFC2CCDF;
            } else if (price.effective() < price.base()) {
                priceInk = PRICE_DISCOUNT;
            } else if (price.effective() > price.base()) {
                priceInk = PRICE_INCREASE;
            } else {
                priceInk = selected ? RailArt.CHAMPAGNE : RailArt.BRASS_LIGHT;
            }
            int priceW = font.width(priceText);
            int priceX = Math.round((w - priceW) * 0.5f);
            int priceY = Math.round(perfY + 3.0f);
            g.drawString(font, priceText, priceX, priceY, priceInk, false);

            // Dynamic discount / Snake Fruit scramble micro-indicator pip beside 1.0f price
            if (price.effective() != price.base()) {
                boolean down = price.effective() < price.base();
                int pipColor = down ? PRICE_DISCOUNT : PRICE_INCREASE;
                float pipCx = Math.min(w - 4.0f, priceX + priceW + 2.6f);
                float pipCy = priceY + 3.8f;
                GuiGeo pip = GuiGeo.begin(g);
                if (down) {
                    pip.tri(pipCx - 1.6f, pipCy - 1.2f, pipColor,
                            pipCx + 1.6f, pipCy - 1.2f, pipColor,
                            pipCx, pipCy + 1.5f, pipColor);
                } else {
                    pip.tri(pipCx, pipCy - 1.5f, pipColor,
                            pipCx - 1.6f, pipCy + 1.2f, pipColor,
                            pipCx + 1.6f, pipCy + 1.2f, pipColor);
                }
                pip.end();
            }

            g.flush();
        } finally {
            g.pose().popPose();
            if (scissored) {
                g.disableScissor();
            }
            RenderSystem.enableDepthTest();
        }
    }

    /**
     * Draws a vertical ticket polygon with chamfered outer corners and true semicircular punch notches
     * of radius {@code r} on both left ({@code x = 0}) and right ({@code x = w}) edges at {@code py}.
     */
    private static void drawVerticalNotchedStub(GuiGeo geo, float w, float h, float c,
                                                float py, float r, int topCol, int botCol) {
        // Upper body: y in [0, py - r]
        float yUpperEnd = py - r;
        int colUpperEnd = GuiGeo.lerpColor(topCol, botCol, yUpperEnd / h);
        geo.convexV(new float[]{
                c, 0.0f,
                w - c, 0.0f,
                w, c,
                w, yUpperEnd,
                0.0f, yUpperEnd,
                0.0f, c
        }, 0.0f, yUpperEnd, topCol, colUpperEnd);

        // Notch band: y in [py - r, py + r], carved inward by sqrt(r^2 - dy^2) on both sides
        int slices = 6;
        for (int i = 0; i < slices; i++) {
            float y0 = Mth.lerp(i / (float) slices, py - r, py + r);
            float y1 = Mth.lerp((i + 1) / (float) slices, py - r, py + r);
            float dy0 = y0 - py;
            float dy1 = y1 - py;
            float inset0 = dy0 * dy0 >= r * r ? 0.0f : Mth.sqrt(r * r - dy0 * dy0);
            float inset1 = dy1 * dy1 >= r * r ? 0.0f : Mth.sqrt(r * r - dy1 * dy1);
            int c0 = GuiGeo.lerpColor(topCol, botCol, y0 / h);
            int c1 = GuiGeo.lerpColor(topCol, botCol, y1 / h);
            geo.quad(inset0, y0, c0,
                    inset1, y1, c1,
                    w - inset1, y1, c1,
                    w - inset0, y0, c0);
        }

        // Lower stub: y in [py + r, h]
        float yLowerStart = py + r;
        int colLowerStart = GuiGeo.lerpColor(topCol, botCol, yLowerStart / h);
        geo.convexV(new float[]{
                0.0f, yLowerStart,
                w, yLowerStart,
                w, h - c,
                w - c, h,
                c, h,
                0.0f, h - c
        }, yLowerStart, h, colLowerStart, botCol);
    }

    private static void drawVerticalNotchedOutline(GuiGeo geo, float w, float h, float c,
                                                   float py, float r, float t, int color) {
        // Top & upper sides
        geo.line(c, 0.0f, w - c, 0.0f, t, color);
        geo.line(w - c, 0.0f, w, c, t, color);
        geo.line(w, c, w, py - r, t, color);
        geo.line(0.0f, c, c, 0.0f, t, color);
        geo.line(0.0f, c, 0.0f, py - r, t, color);

        // Left & right semicircular notch arcs
        geo.arc(0.0f, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                -Mth.HALF_PI, Mth.HALF_PI, color, color);
        geo.arc(w, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                Mth.HALF_PI, Mth.PI + Mth.HALF_PI, color, color);

        // Lower sides & bottom
        geo.line(0.0f, py + r, 0.0f, h - c, t, color);
        geo.line(0.0f, h - c, c, h, t, color);
        geo.line(c, h, w - c, h, t, color);
        geo.line(w - c, h, w, h - c, t, color);
        geo.line(w, h - c, w, py + r, t, color);
    }

    private static int[] resolveTypeBandColors(dev.doctor4t.wathe.util.ShopEntry.Type type) {
        if (type == ShopEntry.Type.WEAPON) {
            return new int[]{BAND_WEAPON_TOP, BAND_WEAPON_BOT};
        }
        if (type == ShopEntry.Type.TOOL) {
            return new int[]{BAND_TOOL_TOP, BAND_TOOL_BOT};
        }
        return new int[]{BAND_POISON_TOP, BAND_POISON_BOT};
    }

    private static int desaturateBand(int argb) {
        return GuiGeo.lerpColor(argb, 0xFF151B2A, 0.55f);
    }

    private boolean canAfford(ShopEntry entry, int effectivePrice) {
        if (mc.player == null) {
            return true;
        }
        try {
            return entry.currency().getBalance(mc.player) >= effectivePrice;
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    private int resolveRoleFactionAccent() {
        if (mc.player == null || SREClient.gameComponent == null) {
            return RailArt.BRASS;
        }
        try {
            SRERole rawRole = SREClient.gameComponent.getRole(mc.player);
            if (rawRole == null) {
                return RailArt.BRASS;
            }
            SRERole resolved = SreRoleResolver.resolveOrOriginal(rawRole);
            int roleCol = resolved != null ? (resolved.color() & 0x00FFFFFF) : 0;
            if (roleCol != 0) {
                return 0xFF000000 | roleCol;
            }
            RoleFactionDisplay faction = RoleFactionDisplay.classify(resolved);
            return switch (faction) {
                case KILLER, NEUTRAL_FOR_KILLER -> 0xFFD96470;
                case VIGILANTE -> 0xFF6BA8E5;
                case INNOCENT -> 0xFF68C79B;
                default -> RailArt.BRASS;
            };
        } catch (RuntimeException ignored) {
            return RailArt.BRASS;
        }
    }

    private Price priceOf(StoreItemWidget widget, ShopEntry entry) {
        int base = ShopPriceClientCache.overrideBasePrice(widget.index, entry.stack(), entry.price());
        int effective = mc.player == null ? base
                : com.habitrain.core.game.sre.modifier.virtue.TemperanceVirtue.effectiveBuyPrice(mc.player, entry, base);
        var apple = AppleShopPriceDisplay.quote(widget, entry, base);
        return apple == null ? new Price(base, effective, false)
                : new Price(apple.normalPrice(), apple.price(), true);
    }

    public void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (hovered == null || hoveredEntry == null || hoveredPrice == null || pointerBlocked) {
            return;
        }
        List<Component> lines = new ArrayList<>(
                TMMItemTooltips.withShopTooltipContext(() -> Screen.getTooltipFromItem(mc, hoveredEntry.stack())));
        boolean affordable = canAfford(hoveredEntry, hoveredPrice.effective());
        lines.add(Component.translatable("inventory.habitrain_core.ticket.shop.price", hoveredPrice.effective())
                .withStyle(affordable ? ChatFormatting.GOLD : ChatFormatting.RED));
        if (!affordable) {
            lines.add(Component.translatable("inventory.habitrain_core.ticket.shop.insufficient")
                    .withStyle(ChatFormatting.RED));
        }
        if (hoveredPrice.apple()) {
            lines.add(AppleShopPriceDisplay.change(hoveredPrice.base(), hoveredPrice.effective()));
        } else if (hoveredPrice.base() > 0 && hoveredPrice.effective() != hoveredPrice.base()) {
            boolean discounted = hoveredPrice.effective() < hoveredPrice.base();
            int percent = (int) ((double) hoveredPrice.effective() / hoveredPrice.base() * 100);
            lines.add(Component.translatable(discounted ? "gui.starrailexpress.shop.discount"
                            : "gui.starrailexpress.shop.increase", discounted ? 100 - percent : percent - 100)
                    .withStyle(discounted ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
        if (mc.player != null && !hoveredEntry.stack().isEmpty()) {
            SREPlayerShopComponent shopComp = SREPlayerShopComponent.KEY.getNullable(mc.player);
            if (shopComp != null) {
                float cd = shopComp.getShopCooldownPercent(hoveredEntry, 0.0f);
                if (cd > 0.001f && !hasExistingCooldownTooltipLine(lines)) {
                    int sec = shopComp.getShopCooldownRemainingSeconds(hoveredEntry);
                    if (sec > 0 && !SREPlayerShopComponent.usesItemCooldownAsShopCooldown(hoveredEntry)) {
                        lines.add(Component.translatable("message.tip.purchase_cooldown", sec)
                                .withStyle(ChatFormatting.GRAY));
                    } else if (sec > 0) {
                        lines.add(Component.translatable("tip.cooldown", sec + "s").withStyle(ChatFormatting.GRAY));
                    } else {
                        lines.add(Component.translatable("inventory.habitrain_core.ticket.cooldown",
                                Math.round(cd * 100.0f)).withStyle(ChatFormatting.GRAY));
                    }
                }
            }
        }
        int x = hovered.isHovered() ? mouseX : hovered.getX() + hovered.getWidth() / 2;
        int y = hovered.isHovered() ? mouseY : hovered.getY();
        g.renderTooltip(mc.font, lines, hoveredEntry.stack().getTooltipImage(), x, y);
    }

    /**
     * Exact Intermediary-safe remaining cooldown seconds derived strictly from public {@link ItemCooldowns#getCooldownPercent}:
     * probes {@code partialTicks = 0} vs {@code partialTicks = 20} (1 second = 20 ticks).
     */
    public static int resolveRemainingCooldownSeconds(ItemCooldowns cds, net.minecraft.world.item.Item item) {
        float p0 = cds.getCooldownPercent(item, 0.0f);
        if (p0 <= 0.001f) {
            return 0;
        }
        float p20 = cds.getCooldownPercent(item, 20.0f);
        if (p20 <= 0.0f) {
            return 1;
        }
        float deltaPerSec = p0 - p20;
        if (deltaPerSec <= 1.0e-5f) {
            return Math.max(1, Math.round(p0 * 30.0f));
        }
        return Math.max(1, Mth.ceil(p0 / deltaPerSec - 1.0e-4f));
    }

    private static boolean hasExistingCooldownTooltipLine(List<Component> lines) {
        for (Component line : lines) {
            if (line.getContents() instanceof TranslatableContents tc) {
                String key = tc.getKey();
                if ("tip.cooldown".equals(key) || (key != null && key.contains("cooldown"))) {
                    return true;
                }
            }
            String s = line.getString();
            if (s.contains("冷却中") || s.contains("Cooldown:")) {
                return true;
            }
        }
        return false;
    }

    private record Price(int base, int effective, boolean apple) {
    }

    public static final class PageButton extends Button {
        private final int direction;
        private final BooleanSupplier themed;

        public PageButton(Button source, int direction, BooleanSupplier themed) {
            super(0, 0, 20, 20, source.getMessage(), b -> source.onPress(), DEFAULT_NARRATION);
            this.direction = direction;
            this.themed = themed;
            setTooltip(Tooltip.create(Component.translatable("inventory.habitrain_core.ticket.shop."
                    + (direction < 0 ? "previous" : "next"))));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            if (!themed.getAsBoolean()) {
                super.renderWidget(g, mouseX, mouseY, delta);
                return;
            }
            float x = getX(), y = getY(), w = getWidth(), h = getHeight();
            int ink = active ? RailArt.BRASS_LIGHT : RailArt.a(RailArt.TEXT_FAINT, 0.5f);
            GuiGeo geo = GuiGeo.begin(g);
            geo.convexV(RailArt.chamfer(x, y, w, h, Math.min(2, h / 4)), y, y + h,
                    active && isHoveredOrFocused() ? STUB_HOVER_TOP : CASE_TOP, CASE_BOTTOM);
            geo.outline(RailArt.chamfer(x, y, w, h, Math.min(2, h / 4)), 0.6f, ink);
            float cx = x + w / 2, cy = y + h / 2;
            geo.tri(cx + direction * w * 0.18f, cy, ink,
                    cx - direction * w * 0.14f, cy - h * 0.22f, ink,
                    cx - direction * w * 0.14f, cy + h * 0.22f, ink);
            geo.end();
            RenderSystem.enableDepthTest();
        }
    }
}
