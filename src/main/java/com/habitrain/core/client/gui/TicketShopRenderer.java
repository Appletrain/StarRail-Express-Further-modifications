package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.RoleFactionDisplay;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.TicketShopMotion.DenyShakeState;
import com.habitrain.core.client.gui.TicketShopMotion.PostmarkLayout;
import com.habitrain.core.client.gui.TicketShopMotion.PunchTearState;
import com.habitrain.core.client.gui.TicketShopMotion.TooltipBox;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.CoinDisplayApi;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREPlayerMinigameTaskComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.client.gui.StoreRenderer;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemCooldowns;
import org.agmas.noellesroles.init.ModEffects;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
 *   <li><b>Level +1 (Ticket Stub Cards, {@code 48x52})</b>: Vertical railway coupons with true 2px semicircular
 *       punch notches, 12px low-saturation type header bands, recessed center item medallions, {@code -11°}
 *       angled wet-ink discount/surcharge/cipher postmark seals, {@code 240ms} conductor perforation punch &
 *       detached tear-stub spring rebound, {@code 320ms} damped horizontal denial shake, and strictly {@code 1.0f}
 *       native integer-pixel price digits & cotton-rag/midnight-brass supply requisition hover cards.</li>
 * </ul>
 */
public final class TicketShopRenderer {
    public interface ScreenAccess {
        boolean habitrain$renderShopItem(StoreItemWidget widget, GuiGraphics graphics, int mouseX, int mouseY);

        default void habitrain$onShopItemPressed(StoreItemWidget widget) {
        }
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

    private static final int PRICE_CORAL_UNAFFORDABLE = 0xFFE8786E;
    private static final int PRICE_DISCOUNT = 0xFF8BE2B6;
    private static final int PRICE_INCREASE = 0xFFFFA594;
    private static final int PRICE_CIPHER = 0xFFD2AFFF;

    // ---- Requisition Hover Slip Tokens ----
    private static final int REQ_LEATHER_TOP = 0xF8101A30;
    private static final int REQ_LEATHER_BOT = 0xFC070C18;
    private static final int REQ_COTTON_TOP = 0xFFF4EAD2;
    private static final int REQ_COTTON_BOT = 0xFFDECAA4;
    private static final int REQ_COTTON_INK = 0xFF241A0E;
    private static final int REQ_COTTON_RULE = 0xAA826538;

    private static final float SCROLL_DAMP_RATE = 18.0f;
    private static final float HOVER_DAMP_RATE = 18.0f;
    /** Matches vanilla {@code GuiGraphics#renderItemDecorations} Z-plane so overlay text sits above {@code renderItem} (Z=150) and below tray/docket overlays (Z>=210). */
    static final float ITEM_OVERLAY_TEXT_Z = 200.0f;

    // ---- Deterministic Audit Preview Overrides (Zero-Overhead Empty in Production) ----
    private record AuditPriceOverride(int basePrice, int effectivePrice, boolean cipher) {
    }

    private static final Map<Integer, Float> AUDIT_BUY_PUNCH = new ConcurrentHashMap<>();
    private static final Map<Integer, Float> AUDIT_DENY_SHAKE = new ConcurrentHashMap<>();
    private static final Map<Integer, AuditPriceOverride> AUDIT_PRICE_OVERRIDES = new ConcurrentHashMap<>();
    private static volatile float auditCoinDenyProgress = -1.0f;
    private static volatile @Nullable List<ShopEntry> auditShopEntriesOverride;
    private static volatile float auditScrollNormalized = -1.0f;

    public static void triggerAuditBuyPunch(int slotIndex, float normalizedProgress) {
        if (slotIndex < 0 || !Float.isFinite(normalizedProgress) || normalizedProgress < 0.0f) {
            AUDIT_BUY_PUNCH.remove(slotIndex);
            return;
        }
        AUDIT_DENY_SHAKE.remove(slotIndex);
        AUDIT_BUY_PUNCH.put(slotIndex, Mth.clamp(normalizedProgress, 0.0f, 0.999f));
    }

    public static void triggerAuditDenyShake(int slotIndex, float normalizedProgress) {
        if (slotIndex < 0 || !Float.isFinite(normalizedProgress) || normalizedProgress < 0.0f) {
            AUDIT_DENY_SHAKE.remove(slotIndex);
            if (AUDIT_DENY_SHAKE.isEmpty()) {
                auditCoinDenyProgress = -1.0f;
            }
            return;
        }
        float clamped = Mth.clamp(normalizedProgress, 0.0f, 0.999f);
        AUDIT_BUY_PUNCH.remove(slotIndex);
        AUDIT_DENY_SHAKE.put(slotIndex, clamped);
        auditCoinDenyProgress = clamped;
    }

    public static void setAuditPriceOverride(int slotIndex, int basePrice, int effectivePrice) {
        if (slotIndex < 0) {
            return;
        }
        AUDIT_PRICE_OVERRIDES.put(slotIndex, new AuditPriceOverride(basePrice, effectivePrice, false));
    }

    public static void setAuditCipherPriceOverride(int slotIndex, int basePrice, int effectivePrice) {
        if (slotIndex < 0) {
            return;
        }
        AUDIT_PRICE_OVERRIDES.put(slotIndex, new AuditPriceOverride(basePrice, effectivePrice, true));
    }

    public static void setAuditShopEntriesOverride(@Nullable List<ShopEntry> entries) {
        auditShopEntriesOverride = entries != null ? List.copyOf(entries) : null;
    }

    public static @Nullable List<ShopEntry> getAuditShopEntriesOverride() {
        return auditShopEntriesOverride;
    }

    public static void setAuditScrollNormalized(float normalized01) {
        if (!Float.isFinite(normalized01) || normalized01 < 0.0f) {
            auditScrollNormalized = -1.0f;
        } else {
            auditScrollNormalized = Mth.clamp(normalized01, 0.0f, 1.0f);
        }
    }

    /**
     * Computes the horizontal font scale for a price string inside a {@code stubW}-wide ticket stub:
     * preserves {@code 1.0f} native integer pixels for 1..5 digit prices that fit inside {@code stubW - 5px},
     * and smoothly steps down only if an extreme 6+ digit price would otherwise graze the stub bevels.
     */
    public static float solveStubPriceScale(int rawTextWidth, float stubW, double guiScale) {
        float maxInnerW = Math.max(16.0f, stubW - 5.0f);
        if (rawTextWidth <= 0 || rawTextWidth <= maxInnerW) {
            return 1.0f;
        }
        float rawRatio = maxInnerW / rawTextWidth;
        if (guiScale <= 0.0) {
            return rawRatio;
        }
        float quantized = (float) (Math.max(1L, (long) Math.floor(rawRatio * guiScale)) / guiScale);
        return Math.min(rawRatio, Math.max(0.5f, quantized));
    }

    private static void drawFittedStubPrice(
            GuiGraphics g, Font font, float stubW, float perfY, String priceText, int priceInk) {
        int rawW = font.width(priceText);
        Minecraft client = Minecraft.getInstance();
        double gs = (client != null && client.getWindow() != null) ? client.getWindow().getGuiScale() : 3.0;
        float sc = solveStubPriceScale(rawW, stubW, gs);
        if (sc >= 0.999f) {
            int px = Math.round((stubW - rawW) * 0.5f);
            int py = Math.round(perfY + 3.0f);
            g.drawString(font, priceText, px, py, priceInk, false);
        } else {
            float scaledW = rawW * sc;
            float px = TicketArt.snap((stubW - scaledW) * 0.5f);
            float py = TicketArt.snap(perfY + 3.0f + (8.0f - 8.0f * sc) * 0.5f);
            TicketArt.drawScaled(g, font, Component.literal(priceText), px, py, sc, priceInk);
        }
    }

    public static void clearAuditOverrides() {
        AUDIT_BUY_PUNCH.clear();
        AUDIT_DENY_SHAKE.clear();
        AUDIT_PRICE_OVERRIDES.clear();
        auditCoinDenyProgress = -1.0f;
        auditShopEntriesOverride = null;
        auditScrollNormalized = -1.0f;
    }

    private final Minecraft mc = Minecraft.getInstance();
    private @Nullable TicketShopLayout baseLayout;
    private @Nullable TicketShopLayout avoidedLayout;
    private @Nullable TicketShopLayout.InterpolatedFrame frame;
    private float avoidProgress;
    private List<StoreItemWidget> managedWidgets = List.of();
    private List<ShopEntry> liveEntries = List.of();
    private final Map<StoreItemWidget, Float> hoverProgress = new IdentityHashMap<>();
    private final Map<StoreItemWidget, float[]> animatedCardPos = new IdentityHashMap<>();
    private final Map<Integer, Long> buyPunchStartMs = new HashMap<>();
    private final Map<Integer, Long> denyShakeStartMs = new HashMap<>();
    private long lastCoinDenyStartMs = -1L;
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
    private @Nullable InGameInventoryChoreography choreography;

    public void bindChoreography(@Nullable InGameInventoryChoreography choreography) {
        this.choreography = choreography;
    }

    private int resolveLogicalSlotIndex(StoreItemWidget widget) {
        if (widget.index >= 0) {
            return widget.index;
        }
        int idx = managedWidgets.indexOf(widget);
        return Math.max(0, idx);
    }

    private int resolveVisibleWidgetOrder(StoreItemWidget widget) {
        TicketShopLayout active = frame != null ? frame.activeLayout() : baseLayout;
        if (active == null || managedWidgets.isEmpty()) {
            return 0;
        }
        int rawIdx = managedWidgets.indexOf(widget);
        if (rawIdx < 0) {
            rawIdx = Math.max(0, widget.index);
        }
        if (!active.scrollable()) {
            return rawIdx;
        }
        int rowPitch = Math.max(1, active.cardHeight() + active.gap());
        int firstVisibleRow = Math.max(0, Math.round(scrollY) / rowPitch);
        return Math.max(0, rawIdx - firstVisibleRow * active.columns());
    }

    /**
     * Triggered from {@code StoreItemWidget#onPress} (preserving 100% of upstream buy packet dispatch)
     * to spawn either the {@code 240ms} conductor perforation punch & tear-stub rebound or the
     * {@code 320ms} underdamped horizontal denial shake & synchronized top-right coin plaque pulse.
     */
    public void onWidgetPressed(StoreItemWidget widget) {
        if (widget == null) {
            return;
        }
        int slotIdx = resolveLogicalSlotIndex(widget);
        ShopEntry entry = slotIdx >= 0 && slotIdx < liveEntries.size()
                ? liveEntries.get(slotIdx)
                : widget.entry;
        if (entry == null) {
            return;
        }
        Price price = peekPriceOf(slotIdx, entry);
        long now = Util.getMillis();
        if (isPurchaseAllowed(entry, price.effective())) {
            denyShakeStartMs.remove(slotIdx);
            buyPunchStartMs.put(slotIdx, now);
        } else {
            buyPunchStartMs.remove(slotIdx);
            denyShakeStartMs.put(slotIdx, now);
            lastCoinDenyStartMs = now;
        }
    }

    private boolean isPurchaseAllowed(ShopEntry entry, int effectivePrice) {
        if (!canAfford(entry, effectivePrice)) {
            return false;
        }
        if (mc.player == null) {
            return true;
        }
        if (!entry.stack().isEmpty()) {
            SREPlayerShopComponent shopComp = SREPlayerShopComponent.KEY.getNullable(mc.player);
            if (shopComp != null && shopComp.isShopOnCooldown(entry)) {
                return false;
            }
        }
        try {
            if (mc.player.hasEffect(ModEffects.SAFE_TIME)
                    || mc.player.hasEffect(ModEffects.SHOP_BANNED)
                    || entry.isSafeTime(mc.player)
                    || !entry.canBuy(mc.player)) {
                return false;
            }
        } catch (RuntimeException ignored) {
        }
        return true;
    }

    private PunchTearState resolvePunchState(int slotIdx, long nowMs, boolean lightweight) {
        Float auditProgress = AUDIT_BUY_PUNCH.get(slotIdx);
        if (auditProgress != null) {
            return TicketShopMotion.evaluateBuyPunch(auditProgress, lightweight);
        }
        Long startedAt = buyPunchStartMs.get(slotIdx);
        if (startedAt == null) {
            return PunchTearState.INACTIVE;
        }
        long elapsed = nowMs - startedAt;
        if (elapsed >= TicketShopMotion.PUNCH_TEAR_MS) {
            buyPunchStartMs.remove(slotIdx);
            return PunchTearState.INACTIVE;
        }
        return TicketShopMotion.evaluateBuyPunchElapsed(Math.max(0L, elapsed), lightweight);
    }

    private DenyShakeState resolveDenyState(int slotIdx, long nowMs, boolean lightweight) {
        Float auditProgress = AUDIT_DENY_SHAKE.get(slotIdx);
        if (auditProgress != null) {
            return TicketShopMotion.evaluateDenyShake(auditProgress, lightweight);
        }
        Long startedAt = denyShakeStartMs.get(slotIdx);
        if (startedAt == null) {
            return DenyShakeState.INACTIVE;
        }
        long elapsed = nowMs - startedAt;
        long limit = lightweight ? TicketShopMotion.DENY_F6_HIGHLIGHT_MS : TicketShopMotion.DENY_SHAKE_MS;
        if (elapsed >= limit) {
            denyShakeStartMs.remove(slotIdx);
            return DenyShakeState.INACTIVE;
        }
        return TicketShopMotion.evaluateDenyShakeElapsed(Math.max(0L, elapsed), lightweight);
    }

    public DenyShakeState currentCoinDenyState(boolean lightweight) {
        float auditProg = auditCoinDenyProgress;
        if (auditProg >= 0.0f) {
            return TicketShopMotion.evaluateDenyShake(auditProg, lightweight);
        }
        if (lastCoinDenyStartMs < 0L) {
            return DenyShakeState.INACTIVE;
        }
        long elapsed = Util.getMillis() - lastCoinDenyStartMs;
        long limit = lightweight ? TicketShopMotion.DENY_F6_HIGHLIGHT_MS : TicketShopMotion.DENY_SHAKE_MS;
        if (elapsed >= limit) {
            lastCoinDenyStartMs = -1L;
            return DenyShakeState.INACTIVE;
        }
        return TicketShopMotion.evaluateDenyShakeElapsed(Math.max(0L, elapsed), lightweight);
    }

    /**
     * Overlays a synchronized coral-red ({@code #E86A64}) blade-edge rim flash onto the top-right
     * coin balance plaque whenever a shop purchase is refused due to insufficient funds or cooldown.
     */
    public static void renderCoinPlaqueDenyFlash(GuiGraphics g, Font font, @Nullable LocalPlayer player,
                                                 float coralFlash) {
        if (g == null || font == null || player == null || coralFlash <= 0.015f) {
            return;
        }
        if (RoleClient.game() == null) {
            return;
        }
        boolean gameRunning = RoleClient.game().isRunning();
        SRERole role = RoleClient.game().getRole(player);
        if (role == null && !gameRunning) {
            return;
        }
        boolean showCoin = role != null && role.canSeeCoin();
        SREPlayerMinigameTaskComponent minigameTask = SREPlayerMinigameTaskComponent.KEY.getNullable(player);
        int tokens = minigameTask != null ? minigameTask.getTokens() : 0;
        boolean showTokens = tokens > 0;
        String headerText = gameRunning ? TrainHudChrome.resolveActiveMatchHeader(RoleClient.game()) : null;
        boolean hasHeader = headerText != null && !headerText.isBlank();
        boolean hasBalance = showCoin || showTokens;
        if (!hasHeader && !hasBalance) {
            return;
        }

        int tokenW = showTokens ? font.width(Component.translatable("hud.sre.game_token", tokens)) : 0;
        int coinW = showCoin ? StoreRenderer.view.getWidth(font) : 0;
        int headerW = hasHeader ? font.width(headerText) : 0;
        int padX = 6;
        int divHeaderBalanceW = (hasHeader && hasBalance) ? 9 : 0;
        int divTokenCoinW = (showCoin && showTokens) ? 7 : 0;
        int plaqueH = 15;
        int plaqueW = padX * 2 + headerW + divHeaderBalanceW + tokenW + divTokenCoinW + coinW;

        int rightEdge = g.guiWidth() - 8;
        int topY = 6;
        int leftX = rightEdge - plaqueW;
        float flashA = Mth.clamp(coralFlash, 0.0f, 1.0f);

        g.flush();
        RenderSystem.disableDepthTest();
        GuiGeo geo = GuiGeo.begin(g);
        if (hasBalance) {
            int balSpanW = padX * 2 + tokenW + divTokenCoinW + coinW - 2;
            NocturnalMotion.drawMiteredChamferFill(geo,
                    rightEdge - balSpanW, topY + 1.0f, balSpanW - 1.0f, plaqueH - 2.0f, 1.0f,
                    RailArt.a(TicketShopMotion.CORAL_DENY_ARGB, 0.24f * flashA),
                    RailArt.a(0xFF8A2220, 0.28f * flashA));
        }
        int rimTop = RailArt.a(GuiGeo.lerpColor(TicketShopMotion.CORAL_DENY_ARGB, 0xFFFFC8C2, 0.28f), 0.94f * flashA);
        int rimBot = RailArt.a(TicketShopMotion.CORAL_DENY_ARGB, 0.88f * flashA);
        NocturnalMotion.drawMiteredChamferRing(geo, leftX, topY, plaqueW, plaqueH, 1.4f, 1.05f, rimTop, rimBot);
        geo.end();
        g.flush();
        RenderSystem.enableDepthTest();
    }

    public void layout(TicketShopLayout layout, List<StoreItemWidget> widgets,
                       @Nullable Button previous, @Nullable Button next) {
        this.baseLayout = layout;
        this.avoidedLayout = layout;
        this.avoidProgress = 0.0f;
        this.frame = TicketShopLayout.interpolate(layout, layout, 0.0f);
        this.managedWidgets = widgets != null ? widgets : List.of();
        this.hovered = null;
        int maxScroll = this.frame.maxScrollPx();
        if (auditScrollNormalized >= 0.0f) {
            float pinned = auditScrollNormalized * maxScroll;
            this.targetScrollY = pinned;
            this.scrollY = pinned;
        } else {
            this.targetScrollY = Mth.clamp(this.targetScrollY, 0.0f, maxScroll);
            this.scrollY = Mth.clamp(this.scrollY, 0.0f, maxScroll);
        }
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
        buyPunchStartMs.clear();
        denyShakeStartMs.clear();
        lastCoinDenyStartMs = -1L;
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
            if (auditScrollNormalized >= 0.0f) {
                targetScrollY = auditScrollNormalized * maxScroll;
                scrollY = targetScrollY;
            } else {
                targetScrollY = Mth.clamp(targetScrollY, 0.0f, maxScroll);
                if (ClientVisualPreferences.isLightweightInventory() || Math.abs(targetScrollY - scrollY) < 0.2f) {
                    scrollY = targetScrollY;
                } else {
                    float alpha = 1.0f - (float) Math.exp(-SCROLL_DAMP_RATE * lastDt);
                    scrollY = Mth.lerp(alpha, scrollY, targetScrollY);
                }
            }
            applyWidgetPositions();
        }
    }

    public void renderPanel(GuiGraphics g) {
        if (baseLayout == null || frame == null || baseLayout.count() == 0) {
            return;
        }
        float cabAlpha = choreography != null ? choreography.shopCabinetAlpha() : 1.0f;
        float cabOffsetY = choreography != null ? choreography.shopCabinetOffsetY() : 0.0f;
        if (cabAlpha <= 0.015f) {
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

        g.pose().pushPose();
        GuiGeo.pushAlpha(cabAlpha);
        try {
            if (Math.abs(cabOffsetY) > 0.01f) {
                g.pose().translate(0.0f, cabOffsetY, 0.0f);
            }
            GuiGeo geo = GuiGeo.begin(g);

            // 1. Soft multi-band mitered drop shadow beneath the leather supply box (subtly lifts while gliding)
            if (!lightweight) {
                float shadowBoost = 1.0f + 0.24f * motionPulse;
                for (int i = 3; i >= 1; i--) {
                    float spread = i * 1.4f * shadowBoost;
                    NocturnalMotion.drawMiteredChamferFill(geo,
                            x - spread * 0.6f, y + 1.5f + spread * 0.5f,
                            w + spread * 1.2f, h + spread * 0.7f,
                            NocturnalMotion.outerChamfer(4.0f, spread * 0.6f),
                            RailArt.a(0xFF000000, 0.11f),
                            RailArt.a(0xFF000000, 0.15f));
                }
            } else {
                NocturnalMotion.drawMiteredChamferFill(geo, x + 1.0f, y + 2.0f, w, h, 4.0f,
                        0x44000000, 0x44000000);
            }

            // 2. Level 0: Outer Deep Morocco Leather Case
            NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, 4.0f, CASE_TOP, CASE_BOTTOM);

            // 3. Dedicated 22px Obsidian Nameplate Header Band
            geo.convexV(new float[]{
                    x + 4.0f, y,
                    x + w - 4.0f, y,
                    x + w, y + 4.0f,
                    x + w, y + headerH - 1.0f,
                    x, y + headerH - 1.0f,
                    x, y + 4.0f
            }, y, y + headerH - 1.0f, HEADER_BG_TOP, HEADER_BG_BOT);
            geo.line(x + 4.5f, y + 0.8f, x + w - 4.5f, y + 0.8f, 0.6f, RailArt.a(RailArt.BRASS_LIGHT, 0.32f));

            // Header bottom double brass divider beam + center diamond
            float ruleY = y + headerH - 1.0f;
            geo.line(x + 5.0f, ruleY, x + w - 5.0f, ruleY, 0.85f, RailArt.a(RailArt.BRASS, 0.82f));
            geo.line(x + 8.0f, ruleY + 1.4f, x + w - 8.0f, ruleY + 1.4f, 0.5f, RailArt.a(RailArt.BRASS_DIM, 0.45f));
            geo.diamond(x + w * 0.5f, ruleY, 2.2f, 1.5f, RailArt.BRASS_LIGHT);

            // 3.5 / 4. True Mitered CHAMFER_INSET_K Double Brushed-Brass Border & 4 Corner Micro-Rivets
            int outerRimTop = motionPulse > 0.01f
                    ? GuiGeo.lerpColor(RailArt.BRASS, RailArt.BRASS_LIGHT, 0.35f * motionPulse)
                    : RailArt.BRASS;
            NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, 4.0f, 1.0f,
                    outerRimTop, RailArt.BRASS_DIM);
            if (!lightweight) {
                float innerInset = 2.0f;
                NocturnalMotion.drawMiteredChamferRing(geo,
                        x + innerInset, y + innerInset, w - innerInset * 2.0f, h - innerInset * 2.0f,
                        NocturnalMotion.innerChamfer(4.0f, innerInset), 0.65f,
                        CASE_INNER_TRIM, RailArt.a(RailArt.BRASS_DIM, 0.28f));
                if (motionPulse > 0.01f) {
                    geo.line(x + 1.2f, y + 5.0f, x + 1.2f, y + h - 5.0f, 0.8f,
                            RailArt.a(RailArt.CHAMPAGNE, 0.42f * motionPulse));
                }
                drawCornerRivets(geo, x, y, w, h);
            }

            // 5. Level -1: 5px-Inset Recessed Velvet Tray
            NocturnalMotion.drawMiteredChamferFill(geo, tx, ty, tw, th, 2.5f, WELL_TOP, WELL_BOTTOM);
            geo.rectV(tx + 2.0f, ty, tx + tw - 2.0f, ty + 2.2f, 0x6E000000, 0x00000000);
            geo.rectH(tx, ty + 2.0f, tx + 2.0f, ty + th - 2.0f, 0x52000000, 0x00000000);
            NocturnalMotion.drawMiteredChamferRing(geo, tx, ty, tw, th, 2.5f, 0.60f,
                    WELL_LIP, RailArt.a(RailArt.BRASS, 0.38f));

            if (!lightweight) {
                drawTrayGuilloche(geo, tx + 4.0f, ty + 3.0f, tw - 8.0f - frame.scrollbarGutter(), th - 6.0f);
            }

            if (frame.flankingRailAlpha() > 0.02f) {
                drawLastRowFlankingRails(geo, frame);
            }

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
            float rightWingReserve = w >= 176.0f
                    ? Math.max(24.0f, 12.0f + font.width(buildHeaderCountTag(frame.activeLayout())) * TicketArt.crispAscii(0.75f))
                    : 24.0f;
            float availWingHalf = sideSpace - rightWingReserve - 6.0f;
            if (availWingHalf >= 12.0f) {
                RailArt.drawTitleWings(geo, x + w * 0.5f, y + 10.5f,
                        titleW * 0.5f + 6.0f, Math.min(26.0f, availWingHalf), RailArt.BRASS, 0.65f);
            }

            geo.end();

            int titleX = Math.round(x + sideSpace);
            int titleY = Math.round(y + (headerH - 1.0f - font.lineHeight) * 0.5f);
            int titleArgb = NocturnalMotion.withScaledAlpha(HEADER_TITLE_INK, cabAlpha);
            if (NocturnalMotion.isSafeTextAlpha(titleArgb)) {
                g.drawString(font, title, titleX, titleY, titleArgb, false);
            }

            if (w >= 176.0f) {
                String countTag = buildHeaderCountTag(frame.activeLayout());
                float tagScale = TicketArt.crispAscii(0.75f);
                float tagW = font.width(countTag) * tagScale;
                float rightSlotX = x + w - 8.0f - tagW;
                if (rightSlotX > titleX + titleW + 6.0f) {
                    int rawTagCol = isScrollable()
                            ? RailArt.a(RailArt.BRASS_LIGHT, 0.90f)
                            : RailArt.a(RailArt.TEXT_MUTED, 0.82f);
                    int tagCol = NocturnalMotion.withScaledAlpha(rawTagCol, cabAlpha);
                    if (NocturnalMotion.isSafeTextAlpha(tagCol)) {
                        TicketArt.drawScaled(g, font, Component.literal(countTag),
                                TicketArt.snap(rightSlotX), TicketArt.snap(y + (headerH - 1.0f - 8.0f * tagScale) * 0.5f),
                                tagScale, tagCol);
                    }
                }
            }

            g.flush();
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.enableDepthTest();
        }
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

    public void renderViewportOverlay(GuiGraphics g) {
        if (frame == null || frame.scrollbarAlpha() <= 0.02f || frame.maxScrollPx() <= 0) {
            return;
        }
        float cabAlpha = choreography != null ? choreography.shopCabinetAlpha() : 1.0f;
        float cabOffsetY = choreography != null ? choreography.shopCabinetOffsetY() : 0.0f;
        if (cabAlpha <= 0.015f) {
            return;
        }
        float sbAlpha = frame.scrollbarAlpha();
        float vx0 = frame.trayLeft() + 1.0f;
        float vx1 = frame.trayLeft() + frame.trayWidth() - frame.scrollbarGutter() - 1.0f;
        float vy0 = frame.viewportTop();
        float vy1 = frame.viewportBottom();
        float maxScroll = Math.max(1.0f, frame.maxScrollPx());

        g.pose().pushPose();
        GuiGeo.pushAlpha(cabAlpha);
        try {
            if (Math.abs(cabOffsetY) > 0.01f) {
                g.pose().translate(0.0f, cabOffsetY, 0.0f);
            }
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
            g.flush();
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        }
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
        int slotIdx = resolveLogicalSlotIndex(widget);
        ShopEntry entry = slotIdx >= 0 && slotIdx < liveEntries.size()
                ? liveEntries.get(slotIdx) : widget.entry;
        Price price = priceOf(widget, slotIdx, entry);
        widget.rememberDisplayedOffer(entry, price.effective());

        boolean scissored = frame.shouldScissorCards();
        boolean inViewport = !scissored || frame.containsInViewport(mouseX, mouseY);
        boolean selected = !pointerBlocked && inViewport && widget.isHoveredOrFocused();
        if (selected) {
            hovered = widget;
            hoveredEntry = entry;
            hoveredPrice = price;
        }

        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        long nowMs = Util.getMillis();
        PunchTearState punch = resolvePunchState(slotIdx, nowMs, lightweight);
        DenyShakeState deny = resolveDenyState(slotIdx, nowMs, lightweight);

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
        String cooldownRemainingText = "";
        if (mc.player != null && !entry.stack().isEmpty()) {
            SREPlayerShopComponent shopComp = SREPlayerShopComponent.KEY.getNullable(mc.player);
            if (shopComp != null) {
                cooldownPct = shopComp.getShopCooldownPercent(entry, 0.0f);
                if (cooldownPct > 0.001f) {
                    cooldownRemainingSec = shopComp.getShopCooldownRemainingSeconds(entry);
                    cooldownRemainingText = shopComp.getShopCooldownRemainingText(entry);
                }
            }
        }
        boolean onCooldown = cooldownPct > 0.001f;
        boolean muted = !affordable || onCooldown;

        int visibleOrder = resolveVisibleWidgetOrder(widget);
        float itemAlpha = choreography != null ? choreography.shopTicketAlpha(visibleOrder) : 1.0f;
        float cabOffsetY = choreography != null ? choreography.shopCabinetOffsetY() : 0.0f;
        float itemExtraOffsetY = choreography != null ? choreography.shopTicketExtraOffsetY(visibleOrder) : 0.0f;
        if (itemAlpha < 0.06f) {
            return;
        }

        float w = widget.getWidth();
        float h = widget.getHeight();
        float liftY = lightweight ? 0.0f : (-1.2f * hoverT);
        float[] cardPos = animatedCardPos.get(widget);
        float drawX = cardPos != null ? cardPos[0] : widget.getX();
        float drawY = cardPos != null ? cardPos[1] : widget.getY();

        float perfY = h - 14.0f; // y = 38 on 52px stub
        float baseNotchR = 2.0f;
        float effectiveNotchR = baseNotchR + punch.notchIndentPx();
        float corner = 2.5f;

        String glyph = entry.currency() == ShopEntry.Currency.MINIGAME_TOKEN ? "◆" : "\uE781";
        String priceText = price.effective() + glyph;

        boolean splitTearActive = !lightweight && punch.active();
        if (scissored) {
            int scShiftY = Math.round(cabOffsetY);
            int extraTearRoom = (splitTearActive && punch.detachedStubAlpha() > 0.015f) ? 14 : 0;
            g.enableScissor(
                    Math.round(frame.trayLeft() + 1.0f),
                    Math.round(frame.viewportTop()) + scShiftY,
                    Math.round(frame.trayLeft() + frame.trayWidth() - 1.0f),
                    Math.round(frame.viewportBottom()) + scShiftY + extraTearRoom);
        }

        int rawPriceInk;
        if (deny.coralRimFlash() > 0.15f || !affordable) {
            rawPriceInk = PRICE_CORAL_UNAFFORDABLE;
        } else if (onCooldown) {
            rawPriceInk = 0xFFC2CCDF;
        } else if (price.cipher()) {
            rawPriceInk = PRICE_CIPHER;
        } else if (price.effective() < price.base()) {
            rawPriceInk = PRICE_DISCOUNT;
        } else if (price.effective() > price.base()) {
            rawPriceInk = PRICE_INCREASE;
        } else {
            rawPriceInk = selected ? RailArt.CHAMPAGNE : RailArt.BRASS_LIGHT;
        }
        Font font = mc.font;
        int priceW = font.width(priceText);
        int priceX = Math.round((w - priceW) * 0.5f);
        int priceY = Math.round(perfY + 3.0f);

        g.pose().pushPose();
        GuiGeo.pushAlpha(itemAlpha);
        try {
            g.pose().translate(drawX + deny.offsetX(), drawY + liftY + cabOffsetY + itemExtraOffsetY, 0.0f);

            int paperTop = muted
                    ? GuiGeo.lerpColor(STUB_MUTED_TOP, 0xFF1F2840, hoverT * 0.65f)
                    : GuiGeo.lerpColor(STUB_READY_TOP, STUB_HOVER_TOP, hoverT);
            int paperBot = muted
                    ? GuiGeo.lerpColor(STUB_MUTED_BOT, 0xFF141B2D, hoverT * 0.65f)
                    : GuiGeo.lerpColor(STUB_READY_BOT, STUB_HOVER_BOT, hoverT);

            if (punch.giltRimFlash() > 0.01f) {
                paperTop = GuiGeo.lerpColor(paperTop, 0xFF39558B, punch.giltRimFlash() * 0.42f);
                paperBot = GuiGeo.lerpColor(paperBot, 0xFF233963, punch.giltRimFlash() * 0.35f);
            }
            if (deny.coralRimFlash() > 0.01f) {
                paperTop = GuiGeo.lerpColor(paperTop, 0xFF3A1A24, deny.coralRimFlash() * 0.48f);
                paperBot = GuiGeo.lerpColor(paperBot, 0xFF261018, deny.coralRimFlash() * 0.44f);
            }

            int dashCol = muted
                    ? RailArt.a(0xFF727B91, 0.42f)
                    : RailArt.a(GuiGeo.lerpColor(RailArt.BRASS_DIM, RailArt.BRASS_LIGHT, hoverT), 0.72f);
            int borderCol = muted
                    ? GuiGeo.lerpColor(0x665E6882, 0xAA8A95B2, hoverT)
                    : GuiGeo.lerpColor(0x998A6A35, RailArt.BRASS_LIGHT, hoverT);
            float borderThick = selected ? 1.05f : 0.65f;
            if (deny.coralRimFlash() > 0.01f) {
                borderCol = GuiGeo.lerpColor(borderCol, TicketShopMotion.CORAL_DENY_ARGB,
                        Mth.clamp(deny.coralRimFlash() * 1.15f, 0.0f, 1.0f));
                borderThick = Math.max(borderThick, 0.75f + 0.55f * deny.coralRimFlash());
            } else if (punch.giltRimFlash() > 0.01f) {
                borderCol = GuiGeo.lerpColor(borderCol, TicketShopMotion.TUNGSTEN_CORE_ARGB,
                        Mth.clamp(punch.giltRimFlash(), 0.0f, 1.0f));
                borderThick = Math.max(borderThick, 0.75f + 0.45f * punch.giltRimFlash());
            }

            // ==================== A. Upper Ticket Body (or Whole Ticket When Not Mid-Tear) ====================
            g.pose().pushPose();
            try {
                if (Math.abs(punch.freshTicketOffsetY()) > 1.0e-3f) {
                    g.pose().translate(0.0f, punch.freshTicketOffsetY(), 0.0f);
                }
                if (Math.abs(punch.freshTicketScale() - 1.0f) > 1.0e-3f) {
                    float cx = w * 0.5f;
                    float cy = perfY * 0.5f;
                    g.pose().translate(cx, cy, 0.0f);
                    g.pose().scale(punch.freshTicketScale(), punch.freshTicketScale(), 1.0f);
                    g.pose().translate(-cx, -cy, 0.0f);
                }

                int[] bandColors = resolveTypeBandColors(entry.type());
                int bandTop = muted ? desaturateBand(bandColors[0]) : bandColors[0];
                int bandBot = muted ? desaturateBand(bandColors[1]) : bandColors[1];

                GuiGeo geo = GuiGeo.begin(g);

                if (!lightweight && hoverT > 0.03f) {
                    float shBottom = splitTearActive ? (perfY + 1.0f) : (h - 0.5f);
                    geo.convexV(RailArt.chamfer(0.5f, 1.5f + hoverT * 1.2f, w - 1.0f, shBottom, corner),
                            1.5f, shBottom + 2.0f,
                            RailArt.a(0xFF000000, 0.28f * hoverT),
                            RailArt.a(0xFF000000, 0.36f * hoverT));
                }

                if (splitTearActive) {
                    drawUpperPunchedStubBody(geo, w, h, corner, perfY, effectiveNotchR, paperTop, paperBot);
                } else {
                    drawVerticalNotchedStub(geo, w, h, corner, perfY, effectiveNotchR, paperTop, paperBot);
                }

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

                float medCx = w * 0.5f;
                float medCy = 25.0f;
                geo.disc(medCx, medCy, 10.6f, 10.6f,
                        muted ? 0x52050811 : 0x6E060A15,
                        muted ? 0x2E050811 : 0x40091124);
                int ringCol = muted
                        ? RailArt.a(0xFF6D768E, 0.35f + 0.25f * hoverT)
                        : GuiGeo.lerpColor(RailArt.a(RailArt.BRASS_DIM, 0.65f), RailArt.BRASS_LIGHT, hoverT);
                if (deny.coralRimFlash() > 0.02f) {
                    ringCol = GuiGeo.lerpColor(ringCol, TicketShopMotion.CORAL_DENY_ARGB, deny.coralRimFlash() * 0.75f);
                } else if (punch.giltRimFlash() > 0.02f) {
                    ringCol = GuiGeo.lerpColor(ringCol, TicketShopMotion.TUNGSTEN_CORE_ARGB, punch.giltRimFlash() * 0.70f);
                }
                geo.ring(medCx, medCy, 9.9f, 10.6f, ringCol);

                if (splitTearActive) {
                    drawUpperPunchedStubOutline(geo, w, corner, perfY, effectiveNotchR, borderThick, borderCol,
                            1.0f - punch.freshLowerStubAlpha());
                } else {
                    for (float dx = effectiveNotchR + 2.2f; dx < w - effectiveNotchR - 2.2f; dx += 3.6f) {
                        geo.line(dx, perfY, Math.min(w - effectiveNotchR - 2.2f, dx + 1.9f), perfY, 0.55f, dashCol);
                    }
                    drawVerticalNotchedOutline(geo, w, h, corner, perfY, effectiveNotchR, borderThick, borderCol);
                }

                if (deny.coralRimFlash() > 0.03f) {
                    int innerCoral = RailArt.a(TicketShopMotion.CORAL_DENY_ARGB, 0.34f * deny.coralRimFlash());
                    NocturnalMotion.drawMiteredChamferRing(geo, 1.2f, 1.2f, w - 2.4f, h - 2.4f,
                            NocturnalMotion.innerChamfer(corner, 1.2f), 0.55f, innerCoral);
                }

                geo.end();

                if (!lightweight && !muted && hoverT > 0.04f) {
                    GuiGeo glow = GuiGeo.glow(g);
                    glow.softGlow(medCx, medCy, 15.0f, 13.0f, RailArt.BRASS_LIGHT, Math.round(42 * hoverT));
                    glow.end();
                }

                String rawName = entry.stack().getHoverName().getString();
                float nameScale = TicketArt.crispFor(rawName, 0.75f);
                int maxNameLogicalW = Math.max(12, (int) Math.floor((w - 2.4f) / nameScale));
                String shownName = rawName;
                if (font.width(shownName) > maxNameLogicalW) {
                    int ellipsisW = font.width("…");
                    shownName = font.plainSubstrByWidth(shownName, Math.max(4, maxNameLogicalW - ellipsisW)) + "…";
                }
                int rawNameInk = muted
                        ? (affordable ? 0xFFD0D8EA : 0xFFC5CEE0)
                        : (selected ? RailArt.CHAMPAGNE : 0xFFF4EFE2);
                int nameInk = NocturnalMotion.withScaledAlpha(rawNameInk, itemAlpha);
                float nameY = Math.max(1.2f, (12.0f - font.lineHeight * nameScale) * 0.5f + 0.4f);
                if (NocturnalMotion.isSafeTextAlpha(nameInk)) {
                    TicketArt.drawCentered(g, font, Component.literal(shownName),
                            TicketArt.snap(w * 0.5f), TicketArt.snap(nameY), nameScale, nameInk);
                }

                // Do not call renderItemDecorations here: vanilla draws handheld ItemCooldowns wipe boxes on top of shop cards.
                int itemX = Math.round((w - 16.0f) * 0.5f);
                int itemY = 17;
                g.renderItem(entry.stack(), itemX, itemY);
                if (itemAlpha < 0.98f) {
                    g.flush();
                    RenderSystem.disableDepthTest();
                    GuiGeo.popAlpha();
                    try {
                        int veilCol = NocturnalMotion.withScaledAlpha(
                                muted ? 0xFF0A0F1C : 0xFF091122, (1.0f - itemAlpha) * 0.94f);
                        GuiGeo veil = GuiGeo.begin(g);
                        veil.disc(medCx, medCy, 9.8f, veilCol);
                        veil.end();
                    } finally {
                        GuiGeo.pushAlpha(itemAlpha);
                    }
                }

                int stackCount = entry.stack().getCount();
                int cntInk = NocturnalMotion.withScaledAlpha(RailArt.CHAMPAGNE, itemAlpha);
                if (stackCount > 1 && !onCooldown && NocturnalMotion.isSafeTextAlpha(cntInk)) {
                    g.flush();
                    RenderSystem.disableDepthTest();
                    String cntStr = "×" + stackCount;
                    float cntScale = TicketArt.crispAscii(0.75f);
                    float cntW = font.width(cntStr) * cntScale;
                    float cntH = 8.0f * cntScale;
                    float cntRight = medCx + 8.6f;
                    float cntTop = medCy + 8.4f - cntH;
                    g.pose().pushPose();
                    try {
                        g.pose().translate(0.0f, 0.0f, ITEM_OVERLAY_TEXT_Z);
                        GuiGeo badge = GuiGeo.begin(g);
                        badge.rect(cntRight - cntW - 1.2f, cntTop - 0.6f, cntRight + 0.8f, cntTop + cntH + 0.2f, 0xCC060B16);
                        badge.end();
                        TicketArt.drawScaled(g, font, Component.literal(cntStr),
                                TicketArt.snap(cntRight - cntW), TicketArt.snap(cntTop), cntScale, cntInk);
                    } finally {
                        g.pose().popPose();
                    }
                }

                if (onCooldown) {
                    g.flush();
                    RenderSystem.disableDepthTest();
                    g.pose().pushPose();
                    try {
                        g.pose().translate(0.0f, 0.0f, ITEM_OVERLAY_TEXT_Z);
                        GuiGeo cdGeo = GuiGeo.begin(g);
                        cdGeo.disc(medCx, medCy, 9.9f, 9.9f, 0xBD060A15, 0x9E060A15);
                        float startA = -Mth.HALF_PI;
                        float sweepA = Mth.TWO_PI * Mth.clamp(cooldownPct, 0.02f, 1.0f);
                        cdGeo.arc(medCx, medCy, 9.35f, 10.65f, 1.0f, startA, startA + sweepA, 0xFFE8B866, 0xFFD09542);
                        cdGeo.end();
                        if (cooldownRemainingSec > 0) {
                            int secInk = NocturnalMotion.withScaledAlpha(0xFFF4EAD2, itemAlpha);
                            if (NocturnalMotion.isSafeTextAlpha(secInk)) {
                                String secStr = (cooldownRemainingText.isEmpty()
                                        ? Integer.toString(cooldownRemainingSec)
                                        : cooldownRemainingText) + "s";
                                float secScale = TicketArt.crispAscii(0.75f);
                                float secW = font.width(secStr) * secScale;
                                float secY = medCy - (8.0f * secScale) * 0.5f + 0.3f;
                                g.pose().pushPose();
                                g.pose().translate(TicketArt.snap(medCx - secW * 0.5f), TicketArt.snap(secY), 0.0f);
                                g.pose().scale(secScale, secScale, 1.0f);
                                g.drawString(font, secStr, 0, 0, secInk, true);
                                g.pose().popPose();
                            }
                        }
                    } finally {
                        g.pose().popPose();
                    }
                }

                // Artistic polish: keep item silhouettes unobstructed (skip slanted postmark over weapon icon;
                // price modifiers remain clearly shown via semantic stub price ink + structured requisition tooltip).

                if (!splitTearActive) {
                    int priceInk = NocturnalMotion.withScaledAlpha(rawPriceInk, itemAlpha);
                    if (NocturnalMotion.isSafeTextAlpha(priceInk)) {
                        drawFittedStubPrice(g, font, w, perfY, priceText, priceInk);
                    }
                }

                if (!lightweight && punch.punchFlash() > 0.015f) {
                    drawPerforationPunchGlint(g, w, perfY, effectiveNotchR, punch.punchFlash());
                }
            } finally {
                g.pose().popPose();
            }

            // ==================== B. Fresh Replacement Lower Stub Rebound (t in [0.48, 1.00)) ====================
            if (splitTearActive && punch.freshLowerStubAlpha() > 0.015f) {
                drawFreshReplacementLowerStub(g, font, w, h, corner, perfY, effectiveNotchR,
                        paperTop, paperBot, dashCol, borderThick, borderCol,
                        priceText, rawPriceInk, priceX, priceY, itemAlpha, punch);
            }

            // ==================== C. Detached Torn Lower Price-Stub Drop (t in [0.00, 0.52]) ====================
            if (splitTearActive && punch.detachedStubAlpha() > 0.015f) {
                drawDetachedGhostPriceStub(g, font, w, h, corner, perfY, baseNotchR,
                        paperTop, paperBot, priceText, rawPriceInk, itemAlpha, punch);
            }

            g.flush();
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            if (scissored) {
                g.disableScissor();
            }
            RenderSystem.enableDepthTest();
        }
    }

    /**
     * Stamps the {@code -11°} low-occlusion philatelic wet-ink mini-postmark seal in the upper-right
     * shoulder of the medallion, strictly above {@code perfY} and completely clear of the {@code 1.0f}
     * lower-stub price digits.
     */
    private static void drawPricePostmarkSeal(GuiGraphics g, Font font, PostmarkLayout pm,
                                              float itemAlpha, int seed) {
        g.flush();
        RenderSystem.disableDepthTest();
        g.pose().pushPose();
        try {
            g.pose().translate(pm.centerX(), pm.centerY(), 205.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(pm.angleDeg()));

            NocturnalMotion.WetInkShades shades = NocturnalMotion.synthesizeWetInkShades(pm.inkArgb());
            float hw = pm.boxW() * 0.5f;
            float hh = pm.boxH() * 0.5f;

            GuiGeo geo = GuiGeo.begin(g);
            // Low-occlusion midnight-vellum ink cushion so digits stay crisp over bright golden icons
            int bgTop = RailArt.a(GuiGeo.lerpColor(0xFF0A1020, shades.deepPoolArgb(), 0.30f), 0.70f);
            int bgBot = RailArt.a(GuiGeo.lerpColor(0xFF060A15, shades.deepPoolArgb(), 0.24f), 0.74f);
            NocturnalMotion.drawMiteredChamferFill(geo, -hw, -hh, pm.boxW(), pm.boxH(), 1.8f, bgTop, bgBot);

            // Double-ring philatelic wet-ink frame
            int outerRim = RailArt.a(GuiGeo.lerpColor(pm.inkArgb(), 0xFFFFFFFF, 0.18f), 0.94f);
            int innerRim = RailArt.a(shades.highlightArgb(), 0.54f);
            NocturnalMotion.drawMiteredChamferRing(geo, -hw, -hh, pm.boxW(), pm.boxH(), 1.8f, 0.80f, outerRim);
            NocturnalMotion.drawMiteredChamferRing(geo,
                    -hw + 1.25f, -hh + 1.25f, pm.boxW() - 2.5f, pm.boxH() - 2.5f,
                    NocturnalMotion.innerChamfer(1.8f, 1.25f), 0.42f, innerRim);

            // Side registration diamonds + subtle dry-fiber ink grain speckles
            geo.diamond(-hw + 1.8f, 0.0f, 0.85f, 0.85f, outerRim);
            geo.diamond(hw - 1.8f, 0.0f, 0.85f, 0.85f, outerRim);
            for (int k = 0; k < 5; k++) {
                float gx = (TicketArt.hash(seed * 37 + k * 11) - 0.5f) * (pm.boxW() * 0.82f);
                float gy = (TicketArt.hash(seed * 53 + k * 17) - 0.5f) * (pm.boxH() * 0.76f);
                geo.rect(gx, gy, gx + 0.55f, gy + 0.55f, RailArt.a(0xFF070C18, 0.34f));
            }
            geo.end();

            int rawInk = GuiGeo.lerpColor(pm.inkArgb(), 0xFFFFFFFF, 0.42f);
            int labelInk = NocturnalMotion.withScaledAlpha(rawInk, itemAlpha * 0.96f);
            if (NocturnalMotion.isSafeTextAlpha(labelInk)) {
                float tw = font.width(pm.label()) * pm.textScale();
                float th = 8.0f * pm.textScale();
                g.pose().pushPose();
                g.pose().translate(-tw * 0.5f, -th * 0.5f + 0.2f, 0.0f);
                g.pose().scale(pm.textScale(), pm.textScale(), 1.0f);
                g.drawString(font, pm.label(), 0, 0, labelInk, false);
                g.pose().popPose();
            }
        } finally {
            g.pose().popPose();
        }
    }

    /**
     * Renders the warm {@code 2700K} tungsten conductor perforation punch flash ({@code #FFF4D8 -> #FFB55E}),
     * glowing semicircular notch rims, and physical conductor validation hole along {@code perfY}.
     */
    private static void drawPerforationPunchGlint(GuiGraphics g, float w, float perfY,
                                                  float notchR, float flash) {
        float f = Mth.clamp(flash, 0.0f, 1.0f);
        g.flush();
        RenderSystem.disableDepthTest();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0f, 0.0f, 212.0f);
            float punchCx = w - 6.8f;
            float punchCy = perfY - 3.4f;
            float holeR = 1.85f * Mth.clamp(f * 1.35f, 0.45f, 1.0f);

            GuiGeo geo = GuiGeo.begin(g);
            TicketArt.punchHole(geo, punchCx, punchCy, holeR,
                    RailArt.a(0xFF04070F, 0.92f * f),
                    RailArt.a(TicketShopMotion.TUNGSTEN_CORE_ARGB, 0.95f * f));

            int coreCol = RailArt.a(TicketShopMotion.TUNGSTEN_CORE_ARGB, 0.92f * f);
            int warmCol = RailArt.a(TicketShopMotion.TUNGSTEN_GLOW_ARGB, 0.78f * f);
            geo.line(notchR + 0.8f, perfY, w - notchR - 0.8f, perfY, 0.95f, coreCol);
            geo.arc(0.0f, perfY, Math.max(0.3f, notchR - 0.45f), notchR + 0.75f, 1.0f,
                    -Mth.HALF_PI, Mth.HALF_PI, coreCol, warmCol);
            geo.arc(w, perfY, Math.max(0.3f, notchR - 0.45f), notchR + 0.75f, 1.0f,
                    Mth.HALF_PI, Mth.PI + Mth.HALF_PI, coreCol, warmCol);
            geo.end();

            GuiGeo glow = GuiGeo.glow(g);
            glow.softGlow(w * 0.5f, perfY, w * 0.56f, 4.2f,
                    TicketShopMotion.TUNGSTEN_GLOW_ARGB, Math.round(92.0f * f));
            glow.softGlow(punchCx, punchCy, 5.6f, 5.6f,
                    TicketShopMotion.TUNGSTEN_CORE_ARGB, Math.round(115.0f * f));
            glow.softGlow(0.8f, perfY, 4.4f, 4.4f,
                    TicketShopMotion.TUNGSTEN_GLOW_ARGB, Math.round(96.0f * f));
            glow.softGlow(w - 0.8f, perfY, 4.4f, 4.4f,
                    TicketShopMotion.TUNGSTEN_GLOW_ARGB, Math.round(96.0f * f));
            glow.end();
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawUpperPunchedStubBody(GuiGeo geo, float w, float h, float c,
                                                 float py, float r, int topCol, int botCol) {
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

        // Upper half of semicircular notch band: y in [py - r .. py]
        int slices = 4;
        for (int i = 0; i < slices; i++) {
            float y0 = Mth.lerp(i / (float) slices, py - r, py);
            float y1 = Mth.lerp((i + 1) / (float) slices, py - r, py);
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
    }

    private static void drawUpperPunchedStubOutline(GuiGeo geo, float w, float c,
                                                    float py, float r, float t, int color,
                                                    float exposedTearRatio) {
        geo.line(c, 0.0f, w - c, 0.0f, t, color);
        geo.line(w - c, 0.0f, w, c, t, color);
        geo.line(w, c, w, py - r, t, color);
        geo.line(0.0f, c, c, 0.0f, t, color);
        geo.line(0.0f, c, 0.0f, py - r, t, color);

        // Upper half of left & right semicircular punch notch arcs
        geo.arc(0.0f, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                -Mth.HALF_PI, 0.0f, color, color);
        geo.arc(w, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                Mth.PI, Mth.PI + Mth.HALF_PI, color, color);

        // Fibrous jagged torn paper edge along perfY while lower stub cavity is exposed
        if (exposedTearRatio > 0.04f) {
            int fiber = RailArt.a(GuiGeo.lerpColor(0xFFF3E6CA, TicketShopMotion.TUNGSTEN_CORE_ARGB, 0.30f),
                    0.78f * Mth.clamp(exposedTearRatio, 0.0f, 1.0f));
            float prevX = r;
            float prevY = py;
            for (float sx = r + 2.2f; sx <= w - r + 0.01f; sx += 2.2f) {
                float cx = Math.min(w - r, sx);
                float cy = py + TicketArt.tearToothOffset(cx, r, w) * 0.62f;
                geo.line(prevX, prevY, cx, cy, 0.75f, fiber);
                prevX = cx;
                prevY = cy;
            }
        }
    }

    /**
     * Springs the fresh replacement lower price stub ({@code 0.0 -> 1.0} alpha, {@code +5px -> 0px}
     * 2nd-order spring rebound + gilt rim flash) into {@code y in [perfY .. h]} during {@code t in [0.48, 1.00)},
     * strictly AFTER the detached torn stub has dropped clear.
     */
    private static void drawFreshReplacementLowerStub(
            GuiGraphics g, Font font, float w, float h, float c, float perfY, float notchR,
            int paperTop, int paperBot, int dashCol, float borderThick, int borderCol,
            String priceText, int rawPriceInk, int priceX, int priceY, float itemAlpha, PunchTearState punch
    ) {
        float freshAlpha = Mth.clamp(punch.freshLowerStubAlpha(), 0.0f, 1.0f);
        if (freshAlpha <= 0.015f) {
            return;
        }
        g.flush();
        RenderSystem.disableDepthTest();
        g.pose().pushPose();
        GuiGeo.pushAlpha(freshAlpha);
        try {
            if (Math.abs(punch.freshLowerStubOffsetY()) > 1.0e-3f) {
                g.pose().translate(0.0f, punch.freshLowerStubOffsetY(), 0.0f);
            }
            GuiGeo geo = GuiGeo.begin(g);
            // Lower half of semicircular notch band: y in [perfY .. perfY + notchR]
            int slices = 4;
            for (int i = 0; i < slices; i++) {
                float y0 = Mth.lerp(i / (float) slices, perfY, perfY + notchR);
                float y1 = Mth.lerp((i + 1) / (float) slices, perfY, perfY + notchR);
                float dy0 = y0 - perfY;
                float dy1 = y1 - perfY;
                float inset0 = dy0 * dy0 >= notchR * notchR ? 0.0f : Mth.sqrt(notchR * notchR - dy0 * dy0);
                float inset1 = dy1 * dy1 >= notchR * notchR ? 0.0f : Mth.sqrt(notchR * notchR - dy1 * dy1);
                int c0 = GuiGeo.lerpColor(paperTop, paperBot, y0 / h);
                int c1 = GuiGeo.lerpColor(paperTop, paperBot, y1 / h);
                geo.quad(inset0, y0, c0,
                        inset1, y1, c1,
                        w - inset1, y1, c1,
                        w - inset0, y0, c0);
            }

            float yLowerStart = perfY + notchR;
            int colLowerStart = GuiGeo.lerpColor(paperTop, paperBot, yLowerStart / h);
            geo.convexV(new float[]{
                    0.0f, yLowerStart,
                    w, yLowerStart,
                    w, h - c,
                    w - c, h,
                    c, h,
                    0.0f, h - c
            }, yLowerStart, h, colLowerStart, paperBot);

            for (float dx = notchR + 2.2f; dx < w - notchR - 2.2f; dx += 3.6f) {
                geo.line(dx, perfY, Math.min(w - notchR - 2.2f, dx + 1.9f), perfY, 0.55f, dashCol);
            }

            geo.arc(0.0f, perfY, Math.max(0.2f, notchR - borderThick * 0.5f), notchR + borderThick * 0.5f, 1.0f,
                    0.0f, Mth.HALF_PI, borderCol, borderCol);
            geo.arc(w, perfY, Math.max(0.2f, notchR - borderThick * 0.5f), notchR + borderThick * 0.5f, 1.0f,
                    Mth.HALF_PI, Mth.PI, borderCol, borderCol);
            geo.line(0.0f, perfY + notchR, 0.0f, h - c, borderThick, borderCol);
            geo.line(0.0f, h - c, c, h, borderThick, borderCol);
            geo.line(c, h, w - c, h, borderThick, borderCol);
            geo.line(w - c, h, w, h - c, borderThick, borderCol);
            geo.line(w, h - c, w, perfY + notchR, borderThick, borderCol);
            geo.end();

            int priceInk = NocturnalMotion.withScaledAlpha(rawPriceInk, itemAlpha * freshAlpha);
            if (NocturnalMotion.isSafeTextAlpha(priceInk)) {
                drawFittedStubPrice(g, font, w, perfY, priceText, priceInk);
            }
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
        }
    }

    /**
     * Renders the detached torn lower price stub dropping {@code +2px -> +11px} downward with a
     * {@code +4.5°} tilt and {@code 1.0 -> 0.0} fade across {@code t in [0.08, 0.52]}, exposing a clear
     * dark recessed velvet slot gap below {@code perfY} with zero double-printed price overlap.
     */
    private static void drawDetachedGhostPriceStub(
            GuiGraphics g, Font font, float w, float h, float c, float perfY, float notchR,
            int paperTop, int paperBot, String priceText, int rawPriceInk, float itemAlpha, PunchTearState punch
    ) {
        float stubAlpha = Mth.clamp(punch.detachedStubAlpha(), 0.0f, 1.0f);
        if (stubAlpha <= 0.015f) {
            return;
        }
        float stubTop = perfY;
        float stubMidX = w * 0.5f;
        float stubMidY = (stubTop + h) * 0.5f;
        float dropPx = punch.detachedStubDropPx();

        g.flush();
        RenderSystem.disableDepthTest();
        g.pose().pushPose();
        GuiGeo.pushAlpha(stubAlpha);
        try {
            g.pose().translate(0.0f, dropPx, 215.0f);
            if (Math.abs(punch.detachedStubTiltDeg()) > 1.0e-3f) {
                g.pose().translate(stubMidX, stubMidY, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(punch.detachedStubTiltDeg()));
                g.pose().translate(-stubMidX, -stubMidY, 0.0f);
            }

            int topCol = GuiGeo.lerpColor(paperTop, paperBot, perfY / h);
            GuiGeo geo = GuiGeo.begin(g);
            // Cast shadow underneath falling torn stub once sheared open
            if (dropPx > 0.6f) {
                geo.convexV(new float[]{
                        0.8f, stubTop + 1.4f,
                        w - 0.8f, stubTop + 1.4f,
                        w - 0.8f, h - c + 1.6f,
                        w - c, h + 1.6f,
                        c, h + 1.6f,
                        0.8f, h - c + 1.6f
                }, stubTop + 1.4f, h + 1.6f, 0x5A000000, 0x76000000);
            }

            // Lower stub cardstock body
            geo.convexV(new float[]{
                    0.0f, stubTop,
                    w, stubTop,
                    w, h - c,
                    w - c, h,
                    c, h,
                    0.0f, h - c
            }, stubTop, h, topCol, paperBot);

            // Fibrous jagged torn top edge + warm 2700K shear highlight
            int fiberCol = GuiGeo.lerpColor(0xFFF3E6CA, TicketShopMotion.TUNGSTEN_CORE_ARGB, 0.38f);
            float prevX = notchR;
            float prevY = stubTop;
            for (float sx = notchR + 2.2f; sx <= w - notchR + 0.01f; sx += 2.2f) {
                float cx = Math.min(w - notchR, sx);
                float tooth = TicketArt.tearToothOffset(cx, notchR, w) * 0.72f;
                float cy = stubTop + tooth;
                geo.line(prevX, prevY, cx, cy, 0.85f, fiberCol);
                prevX = cx;
                prevY = cy;
            }

            // Gilded brass lower rim
            int rimCol = GuiGeo.lerpColor(RailArt.BRASS_LIGHT, TicketShopMotion.TUNGSTEN_GLOW_ARGB, 0.35f);
            geo.line(0.0f, stubTop, 0.0f, h - c, 0.75f, rimCol);
            geo.line(0.0f, h - c, c, h, 0.75f, rimCol);
            geo.line(c, h, w - c, h, 0.75f, rimCol);
            geo.line(w - c, h, w, h - c, 0.75f, rimCol);
            geo.line(w, h - c, w, stubTop, 0.75f, rimCol);
            geo.end();

            int priceCol = GuiGeo.lerpColor(rawPriceInk, RailArt.CHAMPAGNE, 0.30f);
            int ghostInk = NocturnalMotion.withScaledAlpha(priceCol, itemAlpha * stubAlpha);
            if (NocturnalMotion.isSafeTextAlpha(ghostInk)) {
                drawFittedStubPrice(g, font, w, perfY, priceText, ghostInk);
            }
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
        }
    }

    /**
     * Draws a vertical ticket polygon with chamfered outer corners and true semicircular punch notches
     * of radius {@code r} on both left ({@code x = 0}) and right ({@code x = w}) edges at {@code py}.
     */
    private static void drawVerticalNotchedStub(GuiGeo geo, float w, float h, float c,
                                                float py, float r, int topCol, int botCol) {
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
        geo.line(c, 0.0f, w - c, 0.0f, t, color);
        geo.line(w - c, 0.0f, w, c, t, color);
        geo.line(w, c, w, py - r, t, color);
        geo.line(0.0f, c, c, 0.0f, t, color);
        geo.line(0.0f, c, 0.0f, py - r, t, color);

        geo.arc(0.0f, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                -Mth.HALF_PI, Mth.HALF_PI, color, color);
        geo.arc(w, py, Math.max(0.2f, r - t * 0.5f), r + t * 0.5f, 1.0f,
                Mth.HALF_PI, Mth.PI + Mth.HALF_PI, color, color);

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

    private static Component resolveTypeCategoryLabel(dev.doctor4t.wathe.util.ShopEntry.Type type) {
        if (type == ShopEntry.Type.WEAPON) {
            return Component.translatable("inventory.habitrain_core.ticket.shop.type.weapon");
        }
        if (type == ShopEntry.Type.TOOL) {
            return Component.translatable("inventory.habitrain_core.ticket.shop.type.tool");
        }
        return Component.translatable("inventory.habitrain_core.ticket.shop.type.poison");
    }

    private static int desaturateBand(int argb) {
        return GuiGeo.lerpColor(argb, 0xFF151B2A, 0.55f);
    }

    private int resolveBalance(ShopEntry entry) {
        if (mc.player == null) {
            return 0;
        }
        try {
            return entry.currency().getBalance(mc.player);
        } catch (RuntimeException ignored) {
            return 0;
        }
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
        if (mc.player == null || RoleClient.game() == null) {
            return RailArt.BRASS;
        }
        try {
            SRERole rawRole = RoleClient.game().getRole(mc.player);
            if (rawRole == null) {
                return RailArt.BRASS;
            }
            SRERole resolved = SreRoleResolver.resolveOrOriginal(rawRole);
            int roleCol = resolved != null ? (resolved.color() & 0x00FFFFFF) : 0;
            if (roleCol != 0) {
                return NocturnalMotion.liftColorHsl(0xFF000000 | roleCol, 0.52f, 0.64f, 0.88f);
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

    private Price priceOf(StoreItemWidget widget, int slotIdx, ShopEntry entry) {
        AuditPriceOverride audit = AUDIT_PRICE_OVERRIDES.get(slotIdx);
        int base = ShopPriceClientCache.overrideBasePrice(slotIdx, entry.stack(), entry.price());
        int effective = mc.player == null ? base
                : com.habitrain.core.game.sre.modifier.virtue.TemperanceVirtue.effectiveBuyPrice(mc.player, entry, base);
        var appleOffer = AppleShopPriceDisplay.offer(widget, entry, base);
        if (audit != null) {
            return new Price(audit.basePrice(), audit.effectivePrice(), false, audit.cipher());
        }
        if (appleOffer != null && appleOffer.quote() != null) {
            var q = appleOffer.quote();
            return new Price(q.normalPrice(), q.price(), true, AppleShopPriceDisplay.isCipherScrambling(appleOffer));
        }
        return new Price(base, effective, false, false);
    }

    private Price peekPriceOf(int slotIdx, ShopEntry entry) {
        AuditPriceOverride audit = AUDIT_PRICE_OVERRIDES.get(slotIdx);
        if (audit != null) {
            return new Price(audit.basePrice(), audit.effectivePrice(), false, audit.cipher());
        }
        int base = ShopPriceClientCache.overrideBasePrice(slotIdx, entry.stack(), entry.price());
        int effective = mc.player == null ? base
                : com.habitrain.core.game.sre.modifier.virtue.TemperanceVirtue.effectiveBuyPrice(mc.player, entry, base);
        var appleOffer = AppleShopPriceDisplay.peekOffer(slotIdx, entry, base);
        if (appleOffer != null && appleOffer.quote() != null) {
            var q = appleOffer.quote();
            return new Price(q.normalPrice(), q.price(), true, AppleShopPriceDisplay.isCipherScrambling(appleOffer));
        }
        return new Price(base, effective, false, false);
    }

    /**
     * Renders the editorial <b>Nocturnal Sleeper Express Supply Requisition Slip</b> for the hovered
     * shop ticket: dual-layer chamfered antique-brass frame over deep midnight-morocco body, warm
     * archival cotton-rag header crown &amp; category slip, faction wax seal dot, crisp {@code 1.0f}
     * item title, subtle brass hairline divider, clean wrapped {@code 1.0f} lore/cooldown lines, and
     * a structured bottom price &amp; balance comparison bar clamped strictly inside
     * {@code [6, screenW - 6] x [6, screenH - 6]}.
     */
    public void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (hovered == null || hoveredEntry == null || hoveredPrice == null || pointerBlocked) {
            return;
        }
        float cabAlpha = choreography != null ? choreography.shopCabinetAlpha() : 1.0f;
        if (cabAlpha < 0.35f) {
            return;
        }

        Font font = mc.font;
        int screenW = Math.max(120, g.guiWidth());
        int screenH = Math.max(90, g.guiHeight());
        boolean compact = screenW < 540 || screenH < 310;
        boolean lowMotion = ClientVisualPreferences.isLightweightInventory();

        boolean masked = hoveredEntry.currency() == ShopEntry.Currency.MONEY
                && mc.player != null && CoinDisplayApi.isMasked(mc.player);
        int basePrice = hoveredPrice.base();
        int effectivePrice = hoveredPrice.effective();
        boolean affordable = canAfford(hoveredEntry, effectivePrice);
        boolean cipher = hoveredPrice.cipher();
        String glyph = hoveredEntry.currency() == ShopEntry.Currency.MINIGAME_TOKEN ? "◆" : "\uE781";

        List<Component> rawItemLines = TMMItemTooltips.withShopTooltipContext(() -> Screen.getTooltipFromItem(mc, hoveredEntry.stack()));
        String rawTitle = !rawItemLines.isEmpty()
                ? TrainHudChrome.cleanPlainText(rawItemLines.getFirst())
                : hoveredEntry.stack().getHoverName().getString();
        if (rawTitle.isBlank()) {
            rawTitle = hoveredEntry.stack().getHoverName().getString();
        }
        Component typeCategory = resolveTypeCategoryLabel(hoveredEntry.type());

        int padX = 9;
        int maxWrapW = Math.min(compact ? 156 : 190, Math.max(96, screenW - 36));
        int maxBodyLines = compact ? 4 : 6;
        List<FormattedCharSequence> bodyLines = new ArrayList<>();
        List<Integer> bodyDefaultColors = new ArrayList<>();

        for (int i = 1; i < rawItemLines.size() && bodyLines.size() < maxBodyLines; i++) {
            Component rawLine = rawItemLines.get(i);
            String plain = rawLine.getString();
            if (plain == null || plain.isBlank()) {
                continue;
            }
            List<FormattedCharSequence> split = font.split(rawLine, maxWrapW);
            for (FormattedCharSequence seq : split) {
                if (bodyLines.size() >= maxBodyLines) {
                    break;
                }
                bodyLines.add(seq);
                bodyDefaultColors.add(0xFFDAD1C0);
            }
        }

        if (cipher && bodyLines.size() < maxBodyLines) {
            Component cipherNote = Component.translatable("inventory.habitrain_core.ticket.shop.cipher_active");
            for (FormattedCharSequence seq : font.split(cipherNote, maxWrapW)) {
                if (bodyLines.size() >= maxBodyLines) {
                    break;
                }
                bodyLines.add(seq);
                bodyDefaultColors.add(PRICE_CIPHER);
            }
        }

        if (mc.player != null && !hoveredEntry.stack().isEmpty() && bodyLines.size() < maxBodyLines) {
            SREPlayerShopComponent shopComp = SREPlayerShopComponent.KEY.getNullable(mc.player);
            float cd = shopComp != null ? shopComp.getShopCooldownPercent(hoveredEntry, 0.0f) : 0.0f;
            if (cd > 0.001f && !hasExistingCooldownTooltipLine(rawItemLines)) {
                int sec = shopComp.getShopCooldownRemainingSeconds(hoveredEntry);
                String secText = shopComp.getShopCooldownRemainingText(hoveredEntry);
                if (secText.isEmpty() && sec > 0) {
                    secText = Integer.toString(sec);
                }
                Component cdLine = (!secText.isEmpty() && !SREPlayerShopComponent.usesItemCooldownAsShopCooldown(hoveredEntry))
                        ? Component.translatable("message.tip.purchase_cooldown", secText)
                        : (!secText.isEmpty()
                        ? Component.translatable("tip.cooldown", secText + "s")
                        : Component.translatable("inventory.habitrain_core.ticket.cooldown", Math.round(cd * 100.0f)));
                for (FormattedCharSequence seq : font.split(cdLine.copy().withStyle(Style.EMPTY), maxWrapW)) {
                    if (bodyLines.size() >= maxBodyLines) {
                        break;
                    }
                    bodyLines.add(seq);
                    bodyDefaultColors.add(0xFFE5BE78);
                }
            }
        }

        if (bodyLines.isEmpty()) {
            Component fallbackHint = Component.translatable("inventory.habitrain_core.ticket.shop.buy");
            for (FormattedCharSequence seq : font.split(fallbackHint, maxWrapW)) {
                bodyLines.add(seq);
                bodyDefaultColors.add(0xFFA8B3CA);
            }
        }

        // Footer Row 1: Quote & Base/Delta Comparison
        String quoteLabel = Component.translatable("inventory.habitrain_core.ticket.shop.quote_label").getString();
        String quotePriceStr = effectivePrice + glyph;
        boolean hasPriceMod = cipher || (basePrice > 0 && effectivePrice != basePrice);
        String compareBadgeText = "";
        int compareBadgeInk = RailArt.BRASS_LIGHT;
        if (hasPriceMod) {
            String baseStr = Component.translatable("inventory.habitrain_core.ticket.shop.base_compare",
                    String.valueOf(basePrice), glyph).getString();
            String deltaStr = TicketShopMotion.formatPostmarkLabel(basePrice, effectivePrice, cipher);
            compareBadgeText = deltaStr.isEmpty() ? baseStr : (baseStr + " " + deltaStr);
            compareBadgeInk = cipher
                    ? TicketShopMotion.POSTMARK_CIPHER_INK
                    : (effectivePrice < basePrice
                    ? TicketShopMotion.POSTMARK_DISCOUNT_INK
                    : TicketShopMotion.POSTMARK_SURCHARGE_INK);
        }

        // Footer Row 2: Balance Comparison / Shortfall Alert
        String shortfallLeft;
        String shortfallRight = "";
        if (masked) {
            shortfallLeft = Component.translatable("inventory.habitrain_core.ticket.shop.balance_hidden").getString();
        } else {
            int balance = resolveBalance(hoveredEntry);
            if (affordable) {
                shortfallLeft = Component.translatable("inventory.habitrain_core.ticket.shop.balance_after",
                        String.valueOf(balance), glyph, String.valueOf(Math.max(0, balance - effectivePrice)), glyph).getString();
            } else {
                shortfallLeft = Component.translatable("inventory.habitrain_core.ticket.shop.shortfall",
                        String.valueOf(Math.max(0, effectivePrice - balance)), glyph).getString();
                shortfallRight = Component.translatable("inventory.habitrain_core.ticket.shop.balance_now",
                        String.valueOf(balance), glyph).getString();
            }
        }

        int catTagW = font.width(typeCategory) + 8;
        int maxTitleBudget = Math.max(48, maxWrapW - 14 - catTagW - 6);
        Component fittedTitle = TicketArt.fit(font, Component.literal(rawTitle).withStyle(ChatFormatting.BOLD), maxTitleBudget);
        int headerContentW = 13 + font.width(fittedTitle) + 8 + catTagW;

        int maxBodyW = 0;
        for (FormattedCharSequence seq : bodyLines) {
            maxBodyW = Math.max(maxBodyW, font.width(seq));
        }

        int quoteLeftW = font.width(quoteLabel) + 5 + font.width(quotePriceStr);
        int comparePillW = hasPriceMod ? (font.width(compareBadgeText) + 8) : 0;
        int footerRow1W = quoteLeftW + (comparePillW > 0 ? (8 + comparePillW) : 0);
        int footerRow2W = shortfallRight.isEmpty()
                ? font.width(shortfallLeft)
                : (font.width(shortfallLeft) + 8 + font.width(shortfallRight));

        int minContentW = compact ? 132 : 148;
        int innerW = Math.max(minContentW,
                Math.max(headerContentW, Math.max(maxBodyW, Math.max(footerRow1W, footerRow2W))));
        innerW = Math.min(innerW, Math.max(72, screenW - 2 * TicketShopMotion.TOOLTIP_VIEWPORT_MARGIN - padX * 2));

        int headerH = 22;
        int bodyLineStep = font.lineHeight + 1;
        int bodyBlockH = 5 + bodyLines.size() * bodyLineStep + 4;
        int footerH = 26;
        int rawTipW = innerW + padX * 2;
        int rawTipH = headerH + bodyBlockH + footerH + 3;

        double guiScale = (mc.getWindow() != null) ? mc.getWindow().getGuiScale() : (compact ? 4.0 : 3.0);
        int leftReserve = ClientVisualPreferences.isCrewDocketPinned()
                ? AppleInventoryCrewDocket.solveShopLeftReserve(screenW, screenH, guiScale, true)
                : 0;
        TooltipBox box = TicketShopMotion.solveTooltipPlacement(
                screenW, screenH,
                hovered.getX(), hovered.getY(), hovered.getWidth(), hovered.getHeight(),
                rawTipW, rawTipH,
                frame.activeLayout(), leftReserve);

        float bx = box.x();
        float by = box.y();
        float bw = box.width();
        float bh = box.height();
        int factionWax = resolveRoleFactionAccent();

        g.flush();
        g.pose().pushPose();
        try {
            g.pose().translate(0.0f, 0.0f, 420.0f);
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();

            int outerTop = affordable ? NocturnalMotion.BRASS_OUTER_TOP
                    : GuiGeo.lerpColor(NocturnalMotion.BRASS_OUTER_TOP, TicketShopMotion.CORAL_DENY_ARGB, 0.32f);
            int outerBot = affordable ? NocturnalMotion.BRASS_OUTER_BOTTOM
                    : GuiGeo.lerpColor(NocturnalMotion.BRASS_OUTER_BOTTOM, TicketShopMotion.CORAL_DENY_ARGB, 0.48f);

            GuiGeo geo = GuiGeo.begin(g);
            // 1. Dual-layer chamfered antique-brass frame over deep midnight-morocco body
            NocturnalMotion.drawDualBrassLeatherBox(geo, bx, by, bw, bh, 4.0f,
                    REQ_LEATHER_TOP, REQ_LEATHER_BOT,
                    outerTop, outerBot,
                    NocturnalMotion.BRASS_INNER_TRIM, cabAlpha, lowMotion);

            // 2. Archival cotton-rag header crown accent + subtle warm vellum header wash
            NocturnalMotion.drawChamferTopCrown(geo, bx, by, bw, 4.0f, 1.15f, 3.0f,
                    REQ_COTTON_TOP, REQ_COTTON_BOT);
            geo.rectV(bx + 2.6f, by + 3.0f, bx + bw - 2.6f, by + headerH,
                    0x1EF4EAD2, 0x05F4EAD2);

            // Archival cotton-rag category micro-slip on right of header
            float tagH = 12.0f;
            float tagX = bx + bw - padX - catTagW;
            float tagY = by + (headerH + 2.0f - tagH) * 0.5f;
            NocturnalMotion.drawMiteredChamferFill(geo, tagX, tagY, catTagW, tagH, 1.8f,
                    REQ_COTTON_TOP, REQ_COTTON_BOT);
            NocturnalMotion.drawMiteredChamferRing(geo, tagX, tagY, catTagW, tagH, 1.8f, 0.65f,
                    REQ_COTTON_RULE);

            // 3D-shaded Faction Wax Seal Dot on left of header
            float sealCx = bx + padX + 4.2f;
            float sealCy = by + (headerH + 2.0f) * 0.5f;
            int deepWax = GuiGeo.lerpColor(factionWax, 0xFF1A0910, 0.42f);
            geo.disc(sealCx, sealCy + 0.5f, 4.5f, 0x8002040A);
            geo.disc(sealCx, sealCy, 4.2f, 4.2f, factionWax, deepWax);
            geo.ring(sealCx, sealCy, 2.5f, 3.1f, RailArt.a(RailArt.BRASS_LIGHT, 0.62f));
            geo.disc(sealCx - 1.1f, sealCy - 1.1f, 0.9f, 0x99FFF8E8);

            // Subtle antique-brass hairline divider + center diamond below header
            float divY = by + headerH;
            geo.line(bx + 5.5f, divY, bx + bw - 5.5f, divY, 0.75f, RailArt.a(RailArt.BRASS, 0.76f));
            geo.diamond(bx + bw * 0.5f, divY, 1.8f, 1.2f, RailArt.BRASS_LIGHT);

            // Structured bottom price & balance comparison bar well
            float footerTop = by + bh - footerH - 2.5f;
            float wellX = bx + 3.2f;
            float wellW = bw - 6.4f;
            int wellTop = affordable ? 0xA6050914 : 0xB8210B10;
            int wellBot = affordable ? 0xBE040710 : 0xCC16070B;
            int wellRim = affordable ? 0x58D0A658 : RailArt.a(TicketShopMotion.CORAL_DENY_ARGB, 0.62f);
            NocturnalMotion.drawMiteredChamferFill(geo, wellX, footerTop, wellW, footerH, 2.2f, wellTop, wellBot);
            NocturnalMotion.drawMiteredChamferRing(geo, wellX, footerTop, wellW, footerH, 2.2f, 0.65f, wellRim);

            float comparePillX = bx + bw - padX - comparePillW;
            float comparePillY = footerTop + 2.4f;
            if (hasPriceMod && comparePillW > 0) {
                NocturnalMotion.WetInkShades pmShades = NocturnalMotion.synthesizeWetInkShades(compareBadgeInk);
                NocturnalMotion.drawMiteredChamferFill(geo, comparePillX, comparePillY, comparePillW, 10.6f, 1.6f,
                        RailArt.a(pmShades.deepPoolArgb(), 0.72f),
                        RailArt.a(0xFF070C18, 0.80f));
                NocturnalMotion.drawMiteredChamferRing(geo, comparePillX, comparePillY, comparePillW, 10.6f, 1.6f, 0.65f,
                        RailArt.a(GuiGeo.lerpColor(compareBadgeInk, 0xFFFFFFFF, 0.20f), 0.90f));
            }
            geo.end();

            // Crisp 1.0f header typography
            int titleX = Math.round(bx + padX + 12.0f);
            int titleY = Math.round(by + (headerH + 2.0f - font.lineHeight) * 0.5f);
            g.drawString(font, fittedTitle, titleX, titleY, 0xFFF7EFE0, false);

            int catTextX = Math.round(tagX + (catTagW - font.width(typeCategory)) * 0.5f);
            int catTextY = Math.round(tagY + (tagH - font.lineHeight) * 0.5f + 0.5f);
            g.drawString(font, typeCategory, catTextX, catTextY, REQ_COTTON_INK, false);

            // Clean wrapped 1.0f lore & cooldown lines
            int bodyX = Math.round(bx + padX);
            int bodyY = Math.round(divY + 5.0f);
            for (int i = 0; i < bodyLines.size(); i++) {
                g.drawString(font, bodyLines.get(i), bodyX, bodyY + i * bodyLineStep, bodyDefaultColors.get(i), false);
            }

            // Structured Bottom Row 1: Quote & Base/Delta Comparison (1.0f integer-pixel font)
            int row1Y = Math.round(footerTop + 3.2f);
            g.drawString(font, quoteLabel, bodyX, row1Y, 0xFFA3B4DA, false);
            int quotePriceCol = !affordable
                    ? PRICE_CORAL_UNAFFORDABLE
                    : (cipher ? PRICE_CIPHER
                    : (effectivePrice < basePrice ? PRICE_DISCOUNT
                    : (effectivePrice > basePrice ? PRICE_INCREASE : RailArt.CHAMPAGNE)));
            g.drawString(font, quotePriceStr, bodyX + font.width(quoteLabel) + 5, row1Y, quotePriceCol, false);

            if (hasPriceMod && comparePillW > 0) {
                int pillInk = GuiGeo.lerpColor(compareBadgeInk, 0xFFFFFFFF, 0.40f);
                int pillTextX = Math.round(comparePillX + (comparePillW - font.width(compareBadgeText)) * 0.5f);
                g.drawString(font, compareBadgeText, pillTextX, row1Y, pillInk, false);
            }

            // Structured Bottom Row 2: Balance Comparison / Shortfall Note (1.0f integer-pixel font)
            int row2Y = Math.round(footerTop + 14.6f);
            if (!affordable) {
                g.drawString(font, shortfallLeft, bodyX, row2Y, 0xFFFF9682, false);
                if (!shortfallRight.isEmpty()) {
                    int rightX = Math.round(bx + bw - padX - font.width(shortfallRight));
                    if (rightX > bodyX + font.width(shortfallLeft) + 4) {
                        g.drawString(font, shortfallRight, rightX, row2Y, 0xFFD8B0A6, false);
                    }
                }
            } else {
                g.drawString(font, shortfallLeft, bodyX, row2Y, 0xFFC8BC9E, false);
            }

            g.flush();
        } finally {
            g.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.enableDepthTest();
        }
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

    private record Price(int base, int effective, boolean apple, boolean cipher) {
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
            float btnCut = Math.min(2.0f, h / 4.0f);
            GuiGeo geo = GuiGeo.begin(g);
            NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, btnCut,
                    active && isHoveredOrFocused() ? STUB_HOVER_TOP : CASE_TOP, CASE_BOTTOM);
            NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, btnCut, 0.65f, ink);
            float cx = x + w / 2, cy = y + h / 2;
            geo.tri(cx + direction * w * 0.18f, cy, ink,
                    cx - direction * w * 0.14f, cy - h * 0.22f, ink,
                    cx - direction * w * 0.14f, cy + h * 0.22f, ink);
            geo.end();
            RenderSystem.enableDepthTest();
        }
    }
}
