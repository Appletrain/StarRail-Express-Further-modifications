package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess.CustomSeatState;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess.SeatBadgeKind;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.client.tailor.DollTailorPlayerWidget;
import com.habitrain.core.game.sre.rest.ClientRestingPlayersState;
import com.habitrain.core.game.sre.role.sins.component.LustComponent;
import com.habitrain.core.game.sre.role.tailor.DollTailorRules;
import com.habitrain.core.network.DollTailorStatePayload;
import com.habitrain.core.network.SlothSleepRosterPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.api.CoinDisplayApi;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.client.SREClient;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.agmas.noellesroles.client.widget.AmonPlayerWidget;
import org.agmas.noellesroles.client.widget.BodymakerDeathReasonWidget;
import org.agmas.noellesroles.client.widget.BodymakerPlayerWidget;
import org.agmas.noellesroles.client.widget.ExamplerPlayerWidget;
import org.agmas.noellesroles.client.widget.ExecutionerPlayerWidget;
import org.agmas.noellesroles.client.widget.LengxiaoPlayerWidget;
import org.agmas.noellesroles.client.widget.ManipulatorPlayerWidget;
import org.agmas.noellesroles.client.widget.MorphlingPlayerWidget;
import org.agmas.noellesroles.client.widget.PartyKillerPlayerWidget;
import org.agmas.noellesroles.client.widget.ShikieikiPlayerWidget;
import org.agmas.noellesroles.client.widget.SilencerPlayerWidget;
import org.agmas.noellesroles.client.widget.SwapperPlayerWidget;
import org.agmas.noellesroles.client.widget.VoodooPlayerWidget;
import org.agmas.noellesroles.client.widget.WarlockDomainWidget;
import org.agmas.noellesroles.client.widget.WizardShieldWidget;
import org.agmas.noellesroles.component.ModComponents;
import org.agmas.noellesroles.config.NoellesRolesConfig;
import org.agmas.noellesroles.game.roles.innocence.voodoo.VoodooPlayerComponent;
import org.agmas.noellesroles.game.roles.killer.executioner.ExecutionerPlayerComponent;
import org.agmas.noellesroles.game.roles.killer.morphling.MorphlingPlayerComponent;
import org.agmas.noellesroles.game.roles.killer.silencer.SilencerPlayerComponent;
import org.agmas.noellesroles.game.roles.killer.warlock.WarlockPlayerComponent;
import org.agmas.noellesroles.game.roles.killer.wizard.WizardPlayerComponent;
import org.agmas.noellesroles.game.roles.neutral.amon.AmonPlayerComponent;
import org.agmas.noellesroles.game.roles.neutral.mortician.MorticianBodyMakerPlayerComponent;
import org.agmas.noellesroles.init.ModEffects;
import org.agmas.noellesroles.init.ModItems;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「星夜快车 · 乘员坐席滑轨」（Star-Night Express · Horizontal Crew Seat Rail）.
 *
 * <p>Replaces legacy 30×30 green potion-slot heads and space-hungry vanilla {@code 上一页 / 下一页}
 * buttons across {@code star-rail-express (noellesroles)}, {@code habitrain-core}, {@code habi-role-port},
 * {@code paths-role}, and addon role mods with a unified 50px-high Midnight Morocco leather & brushed-brass
 * horizontal wheel seat strip:</p>
 * <ul>
 *   <li><b>28×34 Chamfered Brass Seat Plaques</b>: 18×18 brass-bezeled portrait + lower engraved status slot;</li>
 *   <li><b>N + 0.5 Half-Exposed Scissor Viewport</b>: 7.5 seat widths on overflow so the next seat naturally
 *       peeks halfway out, paired with 14px midnight edge fade masks, clickable micro-brass chevrons {@code ‹ / ›},
 *       and a 2px bottom brushed-brass proportional scroll track;</li>
 *   <li><b>Wheel-to-Horizontal Damping & 120ms Proximity Snap</b>: Maps {@code -scrollY} and {@code scrollX} to
 *       {@code targetScrollX} with exponential damping ({@code rate = 18}) and gentle idle card alignment, plus
 *       mouse drag panning, LMB/RMB forwarding (preserving {@code KiraPlayerWidget} RMB detonation), and
 *       keyboard {@code ← / → / Enter} navigation.</li>
 * </ul>
 */
public final class AppleInventoryPlayerStrip {
    public static final int STRIP_HEIGHT = TicketShopLayout.PLAYER_STRIP_HEIGHT; // 50px
    public static final int HEADER_HEIGHT = 12;
    public static final int CARD_WIDTH = 34;
    public static final int CARD_HEIGHT = 34;
    public static final int CARD_GAP = 4;
    public static final int CARD_PITCH = CARD_WIDTH + CARD_GAP; // 38px
    public static final int MAX_FULL_SLOTS = 7;
    public static final int PAD_X = 7;
    public static final int ARROW_GUTTER_WIDTH = 12;
    public static final int SCROLL_PAD_X = ARROW_GUTTER_WIDTH + 1;
    public static final int EDGE_FADE_WIDTH = 16;
    public static final long SNAP_IDLE_MS = 120L;

    private static final float SCROLL_DAMP_RATE = 18.0f;
    private static final float HOVER_DAMP_RATE = 18.0f;

    // Palette homologous with TicketShopRenderer
    private static final int CASE_TOP = 0xF2111A30;
    private static final int CASE_BOTTOM = 0xF5090E1C;
    private static final int CASE_INNER_TRIM = 0x50D0A658;
    private static final int HEADER_TOP = 0xFF070C18;
    private static final int HEADER_BOT = 0xFF0B1325;
    private static final int WELL_TOP = 0x9004070E;
    private static final int WELL_BOT = 0xA6060B16;

    private static final int PLAQUE_READY_TOP = 0xFF1F3259;
    private static final int PLAQUE_READY_BOT = 0xFF13203B;
    private static final int PLAQUE_HOVER_TOP = 0xFF2D4678;
    private static final int PLAQUE_HOVER_BOT = 0xFF1B2D52;
    private static final int PLAQUE_ALLY_TOP = 0xFF2E263A;
    private static final int PLAQUE_ALLY_BOT = 0xFF1C1726;
    private static final int PLAQUE_MARKED_TOP = 0xFF19384A;
    private static final int PLAQUE_MARKED_BOT = 0xFF102433;
    private static final int PLAQUE_MUTED_TOP = 0xFF141A28;
    private static final int PLAQUE_MUTED_BOT = 0xFF0E121D;

    private static final Map<Class<?>, ClassMeta> CLASS_META_CACHE = new ConcurrentHashMap<>();

    /**
     * Pure-function layout record for headless unit verification and runtime rendering.
     */
    public record StripGeometry(
            boolean visible,
            int left,
            int top,
            int width,
            int height,
            int viewportLeft,
            int viewportTop,
            int viewportWidth,
            int viewportHeight,
            int cardWidth,
            int cardHeight,
            int cardGap,
            int cardPitch,
            int maxFullSlots,
            int candidateCount,
            boolean scrollable,
            int maxScrollPx,
            int trackLeft,
            int trackTop,
            int trackWidth,
            int trackHeight
    ) {
        public static final StripGeometry EMPTY = new StripGeometry(
                false, 0, 0, 0, 0,
                0, 0, 0, 0,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                0, 0, false, 0,
                0, 0, 0, 0
        );

        public int right() {
            return left + width;
        }

        public int bottom() {
            return top + height;
        }

        public int viewportRight() {
            return viewportLeft + viewportWidth;
        }

        public int viewportBottom() {
            return viewportTop + viewportHeight;
        }

        public boolean contains(double mx, double my) {
            return visible && mx >= left && mx < right() && my >= top && my < bottom();
        }

        public boolean containsInViewport(double mx, double my) {
            return visible
                    && mx >= viewportLeft && mx < viewportRight()
                    && my >= viewportTop - 2 && my < viewportBottom() + 1;
        }

        public int cardScreenX(int index, int scrollPx) {
            if (!scrollable) {
                int span = candidateCount * cardPitch - cardGap;
                int startX = viewportLeft + (viewportWidth - span) / 2;
                return startX + index * cardPitch;
            }
            return viewportLeft + index * cardPitch - scrollPx;
        }
    }

    public static float resolveTrayScale(int screenW, int screenH) {
        return TicketInventoryLayer.layoutScale(screenW, screenH, 1.4f);
    }

    /**
     * Pure-function geometry solver guaranteeing zero overlap with the hotbar above and the
     * bottom-right {@link TicketMenuTray} stamp album across all GUI scales and aspect ratios.
     */
    public static StripGeometry solveGeometry(
            int screenW,
            int screenH,
            int hotbarY,
            int candidateCount,
            float trayScale
    ) {
        return solveGeometry(screenW, screenH, hotbarY, candidateCount, trayScale, 0);
    }

    static StripGeometry solveGeometry(int screenW, int screenH, int hotbarY, int candidateCount,
                                       float trayScale, int minLeft) {
        if (candidateCount <= 0 || screenW < 140 || screenH < 100) {
            return StripGeometry.EMPTY;
        }
        float cleanTrayScale = Math.max(0.65f, trayScale);
        int rawTop = hotbarY + TicketShopLayout.HOTBAR_HEIGHT + TicketShopLayout.HOTBAR_PLAYER_GAP;
        int maxTop = Math.max(hotbarY + TicketShopLayout.HOTBAR_HEIGHT + 2,
                screenH - TicketShopLayout.BOTTOM_MARGIN - STRIP_HEIGHT);
        int top = Math.min(rawTop, maxTop);

        int trayTopThreshold = screenH - Math.round(34.0f * cleanTrayScale);
        boolean sharesRowWithTray = (top + STRIP_HEIGHT) >= trayTopThreshold;
        int rightReserve = sharesRowWithTray ? Math.round(88.0f * cleanTrayScale) : 10;

        // Keep the centered width until shifting right would cross the screen or stamp album.
        int safeRight = screenW - rightReserve;
        int centeredWidth = screenW - 2 * rightReserve;
        int minWidth = CARD_WIDTH + 2 * SCROLL_PAD_X;
        int maxOuterWidth = Math.min(screenW - 10, Math.max(minWidth, Math.min(centeredWidth, safeRight - minLeft)));
        int overflowSlots = (maxOuterWidth - 2 * SCROLL_PAD_X - CARD_WIDTH / 2) / CARD_PITCH;
        int fullSpan = candidateCount * CARD_PITCH - CARD_GAP;
        boolean scrollable = candidateCount > MAX_FULL_SLOTS || fullSpan + 2 * PAD_X > maxOuterWidth;
        int maxFullSlots = Mth.clamp(overflowSlots, 1, MAX_FULL_SLOTS);

        int outerWidth;
        int viewportWidth;
        if (scrollable) {
            // N + 0.5 seat widths inside viewport, flanked by dedicated 12px arrow gutters outside scissor bounds
            int desiredViewportW = maxFullSlots * CARD_PITCH + (CARD_WIDTH / 2);
            outerWidth = Math.min(maxOuterWidth, desiredViewportW + 2 * SCROLL_PAD_X);
            viewportWidth = outerWidth - 2 * SCROLL_PAD_X;
        } else {
            maxFullSlots = Math.max(maxFullSlots, candidateCount);
            int minComfortableOuter = Math.min(maxOuterWidth, 164);
            outerWidth = Math.min(maxOuterWidth, Math.max(minComfortableOuter, fullSpan + 2 * PAD_X));
            viewportWidth = Math.max(fullSpan, outerWidth - 2 * PAD_X);
        }

        int left = Math.min(safeRight - outerWidth, Math.max(minLeft, (screenW - outerWidth) / 2));
        int vpLeft = left + (outerWidth - viewportWidth) / 2;
        int vpTop = top + HEADER_HEIGHT;
        int maxScrollPx = scrollable ? Math.max(0, fullSpan - viewportWidth) : 0;
        if (maxScrollPx == 0) {
            scrollable = false;
        }

        int trackLeft = vpLeft + 3;
        int trackTop = top + STRIP_HEIGHT - 4;
        int trackWidth = Math.max(20, viewportWidth - 6);

        return new StripGeometry(
                true,
                left, top, outerWidth, STRIP_HEIGHT,
                vpLeft, vpTop, viewportWidth, CARD_HEIGHT,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                maxFullSlots, candidateCount, scrollable, maxScrollPx,
                trackLeft, trackTop, trackWidth, 2
        );
    }

    /**
     * Pure-function proximity snap after 120ms wheel idle: aligns to card or half-card boundaries,
     * with magnetic pull to {@code 0} and {@code maxScrollPx} near the ends.
     */
    public static float computeSnapTarget(float targetScrollX, int maxScrollPx) {
        if (maxScrollPx <= 0) {
            return 0.0f;
        }
        float clamped = Mth.clamp(targetScrollX, 0.0f, maxScrollPx);
        if (clamped <= 10.0f) {
            return 0.0f;
        }
        if (clamped >= maxScrollPx - 10.0f) {
            return (float) maxScrollPx;
        }
        float quantum = CARD_PITCH * 0.5f; // 16px (half-plaque / full-plaque alignment)
        float snapped = Math.round(clamped / quantum) * quantum;
        return Mth.clamp(snapped, 0.0f, maxScrollPx);
    }

    public static float stepDampedScroll(float current, float target, float dtSeconds, boolean lightweight) {
        if (lightweight || Math.abs(target - current) < 0.15f) {
            return target;
        }
        float alpha = 1.0f - (float) Math.exp(-SCROLL_DAMP_RATE * Mth.clamp(dtSeconds, 0.001f, 0.08f));
        return Mth.lerp(alpha, current, target);
    }

    /**
     * Identifies legacy {@code 上一页 / 下一页} pagination buttons created by any mod's {@code PlayerPaginationHelper}.
     */
    public static boolean isLegacyPaginationButton(@Nullable Button btn) {
        if (btn == null) {
            return false;
        }
        Component msg = btn.getMessage();
        if (msg != null) {
            if (msg.getContents() instanceof TranslatableContents tc) {
                String key = tc.getKey();
                if (key.contains("pagination.prev")
                        || key.contains("pagination.next")
                        || key.endsWith(".prev")
                        || key.endsWith(".next")
                        || key.equals("gui.prev")
                        || key.equals("gui.next")) {
                    return true;
                }
            }
            String raw = msg.getString().trim();
            if (raw.equals("上一页") || raw.equals("下一页")
                    || raw.equalsIgnoreCase("Previous") || raw.equalsIgnoreCase("Next")
                    || raw.equalsIgnoreCase("Prev")
                    || raw.equals("<") || raw.equals(">")
                    || raw.equals("«") || raw.equals("»")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Universal zero-coupling check for external role target buttons (covers {@code noellesroles},
     * {@code habitrain-core}, {@code habi-role-port}, {@code paths-role}, {@code xiaoyu}, and future addons).
     */
    public static boolean isAdoptableTargetButton(@Nullable Button btn) {
        if (btn == null || isLegacyPaginationButton(btn)) {
            return false;
        }
        if (isDirectKnownRoleWidget(btn) || InventoryShopLayoutAccess.getCustomSeatState(btn) != null) {
            return true;
        }
        ClassMeta meta = inspectClass(btn.getClass());
        return meta.isRoleTargetCandidate();
    }

    private static boolean isDirectKnownRoleWidget(Button btn) {
        return btn instanceof MorphlingPlayerWidget
                || btn instanceof SilencerPlayerWidget
                || btn instanceof SwapperPlayerWidget
                || btn instanceof VoodooPlayerWidget
                || btn instanceof LengxiaoPlayerWidget
                || btn instanceof BodymakerPlayerWidget
                || btn instanceof BodymakerDeathReasonWidget
                || btn instanceof ExecutionerPlayerWidget
                || btn instanceof AmonPlayerWidget
                || btn instanceof ExamplerPlayerWidget
                || btn instanceof ManipulatorPlayerWidget
                || btn instanceof PartyKillerPlayerWidget
                || btn instanceof ShikieikiPlayerWidget
                || btn instanceof WarlockDomainWidget
                || btn instanceof WizardShieldWidget
                || btn instanceof LustCharmPlayerWidget
                || btn instanceof SlothSleepPlayerWidget
                || btn instanceof DollTailorPlayerWidget;
    }

    // ---- Instance State ----
    private final List<Button> adoptedWidgets = new ArrayList<>();
    private final Map<Button, Float> hoverProgress = new IdentityHashMap<>();
    private final Set<Button> hiddenPaginationWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Button> hiddenAdoptedWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private StripGeometry geometry = StripGeometry.EMPTY;

    private @Nullable Component pendingFrameHint;
    private int pendingFrameHintColor = RailArt.CHAMPAGNE;
    private @Nullable Component activeHint;
    private int activeHintColor = RailArt.CHAMPAGNE;

    private float scrollX;
    private float targetScrollX;
    private long lastScrollInputMs = -1L;
    private long lastFrameMs = -1L;
    private float lastDt = 0.016f;

    private boolean draggingTrack;
    private boolean draggingPan;
    private boolean panMoved;
    private int pendingClickIndex = -1;
    private double panDownX;
    private float panStartScrollX;

    private int focusedIndex = -1;
    private int hoveredIndex = -1;
    private @Nullable SeatPresentation hoveredSeat;
    private boolean pointerBlocked;
    private int lastPointerX = Integer.MIN_VALUE;
    private int lastPointerY = Integer.MIN_VALUE;

    public void onScreenInit() {
        adoptedWidgets.clear();
        hiddenPaginationWidgets.clear();
        hiddenAdoptedWidgets.clear();
        hoverProgress.clear();
        geometry = StripGeometry.EMPTY;
        activeHint = null;
        draggingTrack = false;
        draggingPan = false;
        panMoved = false;
        pendingClickIndex = -1;
        hoveredIndex = -1;
        hoveredSeat = null;
        focusedIndex = -1;
        lastPointerX = Integer.MIN_VALUE;
        lastPointerY = Integer.MIN_VALUE;
        lastFrameMs = -1L;
    }

    public void onRemoved() {
        pendingFrameHint = null;
        onScreenInit();
        scrollX = 0.0f;
        targetScrollX = 0.0f;
    }

    public void registerHint(@Nullable Component hint, int accentColor) {
        if (hint == null || hint.getString().isBlank()) {
            return;
        }
        int color = (accentColor & 0x00FFFFFF) == 0 ? RailArt.CHAMPAGNE : (0xFF000000 | accentColor);
        this.pendingFrameHint = hint;
        this.pendingFrameHintColor = color;
        this.activeHint = hint;
        this.activeHintColor = color;
    }

    /** Promotes any hint registered during the current init/render pass and clears the capture slot. */
    public void commitFrameHint() {
        this.activeHint = this.pendingFrameHint;
        this.activeHintColor = this.pendingFrameHintColor;
        this.pendingFrameHint = null;
    }

    /** Restores visibility/active flags for widgets previously hidden by the player strip on fallback. */
    public void restoreHiddenWidgets(Screen screen) {
        if (hiddenAdoptedWidgets.isEmpty() && hiddenPaginationWidgets.isEmpty() && adoptedWidgets.isEmpty()) {
            return;
        }
        Set<Object> present = Collections.newSetFromMap(new IdentityHashMap<>());
        present.addAll(screen.children());
        for (Button btn : hiddenAdoptedWidgets) {
            if (present.contains(btn)) {
                btn.visible = true;
            }
        }
        for (Button btn : hiddenPaginationWidgets) {
            if (present.contains(btn)) {
                btn.visible = true;
                btn.active = true;
            }
        }
        hiddenAdoptedWidgets.clear();
        hiddenPaginationWidgets.clear();
        adoptedWidgets.clear();
        geometry = StripGeometry.EMPTY;
        activeHint = null;
        pendingFrameHint = null;
    }

    /**
     * Captures any {@code drawString} / {@code drawCenteredString} emitted by an upstream {@code extraDrawer}
     * callback and routes it into the strip's top bar instead of painting over the shop/hotbar.
     */
    public static void captureExtraDrawerHint(
            Screen screen,
            GuiGraphics realGraphics,
            java.util.function.Consumer<GuiGraphics> drawerCall
    ) {
        Minecraft mc = Minecraft.getInstance();
        HintCaptureGuiGraphics capture = new HintCaptureGuiGraphics(mc, realGraphics.bufferSource());
        drawerCall.accept(capture);
        if (capture.capturedText != null) {
            InventoryShopLayoutAccess.registerSelectionHint(screen, capture.capturedText, capture.capturedColor);
        }
    }

    /**
     * Scans {@code screen.children()}, hides legacy {@code 上一页 / 下一页} buttons, adopts all role target
     * widgets, and exposes the centered bounds for sizing the docket without feedback.
     *
     * @return true if the presence of role target widgets changed (requiring {@code refreshShopLayout()}).
     */
    public boolean syncWidgets(
            Screen screen,
            Set<Object> coreExcludedWidgets,
            int hotbarY,
            float trayScale,
            boolean resting
    ) {
        this.hoveredIndex = -1;
        this.hoveredSeat = null;

        boolean hadRolePresence = hasRoleContent();
        adoptedWidgets.clear();

        if (resting) {
            for (var child : screen.children()) {
                if (child instanceof Button btn && !coreExcludedWidgets.contains(btn)) {
                    if (isLegacyPaginationButton(btn)) {
                        btn.visible = false;
                        btn.active = false;
                        hiddenPaginationWidgets.add(btn);
                    } else if (isAdoptableTargetButton(btn)) {
                        btn.visible = false;
                        btn.active = false;
                        hiddenAdoptedWidgets.add(btn);
                    }
                }
            }
            geometry = StripGeometry.EMPTY;
            pendingFrameHint = null;
            activeHint = null;
            return hadRolePresence;
        }

        for (var child : screen.children()) {
            if (!(child instanceof Button btn) || coreExcludedWidgets.contains(btn)) {
                continue;
            }
            if (isLegacyPaginationButton(btn)) {
                btn.visible = false;
                btn.active = false;
                hiddenPaginationWidgets.add(btn);
                continue;
            }
            if (isAdoptableTargetButton(btn)) {
                adoptedWidgets.add(btn);
                // Keep hidden during vanilla Screen#render so legacy 30x30 green sprites & raw tooltips never draw
                btn.visible = false;
                hiddenAdoptedWidgets.add(btn);
            }
        }

        geometry = layout(screen, hotbarY, trayScale, 0);
        return hadRolePresence != hasRoleContent();
    }

    private StripGeometry layout(Screen screen, int hotbarY, float trayScale, int minLeft) {
        int effectiveCount = adoptedWidgets.size();
        if (effectiveCount > 0) {
            return solveGeometry(screen.width, screen.height, hotbarY, effectiveCount, trayScale, minLeft);
        } else if (activeHint != null) {
            // Empty-roster hint state (e.g. Lust/Sloth/Doll Tailor with 0 current targets)
            return solveEmptyHintGeometry(screen.width, screen.height, hotbarY, trayScale, minLeft);
        }
        return StripGeometry.EMPTY;
    }

    /** Apply the current paper pose and hotbar position before clamping scroll or hit-testing. */
    public void prepareLayout(Screen screen, int hotbarY, float trayScale, boolean pointerBlocked,
                              @Nullable AppleInventoryCrewDocket docket) {
        this.pointerBlocked = pointerBlocked;
        long now = Util.getMillis();
        this.lastDt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        this.lastFrameMs = now;

        geometry = layout(screen, hotbarY, trayScale, 0);
        if (geometry.visible() && docket != null) {
            int minLeft = docket.stripAvoidMinLeft(geometry.top(), geometry.bottom());
            if (minLeft > geometry.left()) {
                geometry = layout(screen, hotbarY, trayScale, minLeft);
            }
        }

        if (geometry.visible()) {
            int maxScroll = geometry.maxScrollPx();
            targetScrollX = Mth.clamp(targetScrollX, 0.0f, maxScroll);
            if (!draggingTrack && !draggingPan && lastScrollInputMs > 0L && now - lastScrollInputMs >= SNAP_IDLE_MS) {
                targetScrollX = computeSnapTarget(targetScrollX, maxScroll);
                lastScrollInputMs = -1L;
            }
            scrollX = stepDampedScroll(scrollX, targetScrollX, lastDt,
                    ClientVisualPreferences.isLightweightInventory());
            scrollX = Mth.clamp(scrollX, 0.0f, maxScroll);
        } else {
            scrollX = 0.0f;
            targetScrollX = 0.0f;
        }

        if (focusedIndex >= adoptedWidgets.size()) {
            focusedIndex = adoptedWidgets.isEmpty() ? -1 : adoptedWidgets.size() - 1;
        }
    }

    private static StripGeometry solveEmptyHintGeometry(int screenW, int screenH, int hotbarY, float trayScale,
                                                        int minLeft) {
        StripGeometry base = solveGeometry(screenW, screenH, hotbarY, 4, trayScale, minLeft);
        if (!base.visible()) {
            return StripGeometry.EMPTY;
        }
        return new StripGeometry(
                true,
                base.left(), base.top(), base.width(), STRIP_HEIGHT,
                base.viewportLeft(), base.viewportTop(), base.viewportWidth(), base.viewportHeight(),
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                base.maxFullSlots(), 0, false, 0,
                base.trackLeft(), base.trackTop(), base.trackWidth(), 0
        );
    }

    public boolean hasRoleContent() {
        return !adoptedWidgets.isEmpty() || activeHint != null;
    }

    public boolean isVisible() {
        return geometry.visible();
    }

    public StripGeometry geometry() {
        return geometry;
    }

    public int leftBoundOrMax() {
        return geometry.visible() ? geometry.left() : Integer.MAX_VALUE;
    }

    public int topOrNegative() {
        return geometry.visible() ? geometry.top() : -1;
    }

    public boolean contains(double mouseX, double mouseY) {
        return geometry.contains(mouseX, mouseY);
    }

    public Collection<Button> adoptedWidgets() {
        return adoptedWidgets;
    }

    // ==================== Rendering ====================

    public void renderStrip(GuiGraphics g, int mouseX, int mouseY) {
        if (!geometry.visible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();

        float x = geometry.left();
        float y = geometry.top();
        float w = geometry.width();
        float h = geometry.height();
        float vx = geometry.viewportLeft();
        float vy = geometry.viewportTop();
        float vw = geometry.viewportWidth();
        float vh = geometry.viewportHeight();

        if (lastPointerX != Integer.MIN_VALUE && (mouseX != lastPointerX || mouseY != lastPointerY)) {
            focusedIndex = -1;
        }
        lastPointerX = mouseX;
        lastPointerY = mouseY;

        GuiGeo geo = GuiGeo.begin(g);

        // 1. Three-layer soft drop shadow (flat 1px offset in lightweight mode)
        if (!lightweight) {
            for (int i = 3; i >= 1; i--) {
                float sp = i * 1.15f;
                geo.convexV(RailArt.chamfer(x - sp * 0.45f, y + sp * 0.65f + 0.8f,
                                w + sp * 0.9f, h + sp * 0.8f, 3.8f + i * 0.4f),
                        y + 1.0f, y + h + sp + 1.5f,
                        RailArt.a(0xFF000000, 0.14f - i * 0.03f),
                        RailArt.a(0xFF000000, 0.24f - i * 0.04f));
            }
        } else {
            geo.convexV(RailArt.chamfer(x + 1.0f, y + 1.5f, w, h, 3.5f),
                    y + 1.5f, y + h + 1.5f, 0x3E000000, 0x3E000000);
        }

        // 2. Outer Midnight Morocco Leather Case + Top Leather Catchlight
        geo.convexV(RailArt.chamfer(x, y, w, h, 3.5f), y, y + h, CASE_TOP, CASE_BOTTOM);

        // 3. Top 11.5px Nameplate Header Bar
        float headH = HEADER_HEIGHT - 0.5f;
        geo.convexV(new float[]{
                x + 3.5f, y,
                x + w - 3.5f, y,
                x + w, y + 3.5f,
                x + w, y + headH,
                x, y + headH,
                x, y + 3.5f
        }, y, y + headH, HEADER_TOP, HEADER_BOT);
        if (!lightweight) {
            geo.line(x + 4.2f, y + 0.9f, x + w - 4.2f, y + 0.9f, 0.55f, 0x26FFFFFF);
        }
        geo.line(x + 4.0f, y + headH, x + w - 4.0f, y + headH, 0.65f, RailArt.a(RailArt.BRASS, 0.72f));

        // 4. Double Brushed-Brass Border & Four Corner Micro-Rivets
        geo.outline(RailArt.chamfer(x + 0.4f, y + 0.4f, w - 0.8f, h - 0.8f, 3.5f), 0.9f, RailArt.BRASS_DIM);
        if (!lightweight) {
            geo.outline(RailArt.chamfer(x + 1.7f, y + 1.7f, w - 3.4f, h - 3.4f, 2.6f), 0.55f, CASE_INNER_TRIM);
            float rInset = 3.8f;
            for (float rx : new float[]{x + rInset, x + w - rInset}) {
                for (float ry : new float[]{y + rInset, y + h - rInset}) {
                    geo.disc(rx, ry, 0.95f, 0x88050811);
                    geo.disc(rx, ry, 0.62f, RailArt.a(RailArt.BRASS_LIGHT, 0.78f));
                }
            }
        }

        // 5. Recessed Seat Rail Well (extends cleanly around the inner bottom scroll track without breaking outer trim)
        float wellX = x + 3.2f;
        float wellY = vy - 0.4f;
        float wellW = w - 6.4f;
        float wellH = h - HEADER_HEIGHT - 1.6f;
        geo.convexV(RailArt.chamfer(wellX, wellY, wellW, wellH, 2.0f), wellY, wellY + wellH, WELL_TOP, WELL_BOT);
        geo.rectV(wellX + 1.5f, wellY, wellX + wellW - 1.5f, wellY + 1.6f, 0x5E000000, 0x00000000);
        geo.outline(RailArt.chamfer(wellX + 0.25f, wellY + 0.25f, wellW - 0.5f, wellH - 0.5f, 2.0f),
                0.5f, 0x368A6A35);

        // Subtle Art Deco brass guide-rail filigree inside empty flanking pockets when candidateCount is small
        if (!geometry.scrollable() && !adoptedWidgets.isEmpty() && !lightweight) {
            float firstCardX = geometry.cardScreenX(0, 0);
            float lastCardRight = geometry.cardScreenX(adoptedWidgets.size() - 1, 0) + CARD_WIDTH;
            float railCy = vy + vh * 0.5f;
            if (firstCardX - wellX >= 14.0f) {
                float rl0 = wellX + 4.5f;
                float rl1 = firstCardX - 4.5f;
                geo.line(rl0, railCy - 2.2f, rl1, railCy - 2.2f, 0.45f, 0x2E8A6A35);
                geo.line(rl0, railCy + 2.2f, rl1, railCy + 2.2f, 0.45f, 0x2E8A6A35);
                geo.diamond((rl0 + rl1) * 0.5f, railCy, 1.8f, 1.1f, 0x42D0A658);
            }
            if ((wellX + wellW) - lastCardRight >= 14.0f) {
                float rr0 = lastCardRight + 4.5f;
                float rr1 = wellX + wellW - 4.5f;
                geo.line(rr0, railCy - 2.2f, rr1, railCy - 2.2f, 0.45f, 0x2E8A6A35);
                geo.line(rr0, railCy + 2.2f, rr1, railCy + 2.2f, 0.45f, 0x2E8A6A35);
                geo.diamond((rr0 + rr1) * 0.5f, railCy, 1.8f, 1.1f, 0x42D0A658);
            }
        }

        // 6. Recessed 1.6px Brushed-Brass Proportional Scroll Track inside well bottom (preserves outer brass frame)
        if (geometry.scrollable() && geometry.maxScrollPx() > 0) {
            float tx = geometry.trackLeft();
            float ty = geometry.trackTop() + 0.2f;
            float tw = geometry.trackWidth();
            geo.rect(tx, ty, tx + tw, ty + 1.5f, 0xC403050B);
            float totalSpan = Math.max(1.0f, geometry.candidateCount() * geometry.cardPitch() - geometry.cardGap());
            float thumbW = Mth.clamp(tw * (vw / totalSpan), 16.0f, tw);
            float travel = Math.max(0.0f, tw - thumbW);
            float ratio = Mth.clamp(scrollX / Math.max(1.0f, geometry.maxScrollPx()), 0.0f, 1.0f);
            float thumbX = tx + travel * ratio;
            int cL = draggingTrack ? 0xFFFFF4D2 : RailArt.BRASS;
            int cR = draggingTrack ? RailArt.CHAMPAGNE : RailArt.BRASS_LIGHT;
            geo.rectH(thumbX, ty, thumbX + thumbW, ty + 1.5f, cL, cR);
        } else {
            float midX = x + w * 0.5f;
            float baseLineY = y + h - 3.1f;
            geo.line(wellX + 10.0f, baseLineY, wellX + wellW - 10.0f, baseLineY, 0.45f, 0x2E8A6A35);
            geo.diamond(midX, baseLineY, 1.8f, 1.0f, 0x55D0A658);
        }

        geo.end();

        // 7. Top Bar Prompt & Right Seat Range Counter (crisp integer-pixel aligned)
        renderHeaderTexts(g, font, x, y, w);

        // 8. Empty-state prompt inside well when candidateCount == 0
        if (adoptedWidgets.isEmpty()) {
            if (activeHint != null) {
                float emptyScale = TicketArt.crispFor(activeHint.getString(), 0.78f);
                TicketArt.drawCentered(g, font, activeHint,
                        TicketArt.snap(x + w * 0.5f),
                        TicketArt.snap(vy + (vh - font.lineHeight * emptyScale) * 0.5f),
                        emptyScale, brightenHintInk(activeHintColor));
            }
            RenderSystem.enableDepthTest();
            return;
        }

        // 9. Scissored 34x34 Brass Crew Seat Plaques (disjoint from left/right 12px chevron gutters)
        int roundedScroll = Math.round(scrollX);
        int scLeft = geometry.viewportLeft();
        int scTop = geometry.viewportTop() - 1; // +1px ceiling for hover lift without piercing header divider
        int scRight = geometry.viewportRight();
        int scBot = geometry.viewportBottom();

        boolean overArrowGutter = geometry.scrollable() && geometry.maxScrollPx() > 0
                && ((scrollX > 1.0f && isOverLeftArrow(mouseX, mouseY))
                || (scrollX < geometry.maxScrollPx() - 1.0f && isOverRightArrow(mouseX, mouseY)));
        boolean pointerInViewport = !pointerBlocked && !overArrowGutter && geometry.containsInViewport(mouseX, mouseY);
        long nowMs = Util.getMillis();
        float pulse = lightweight ? 0.5f : (0.5f + 0.5f * Mth.sin(nowMs * 0.0055f));

        g.enableScissor(scLeft, scTop, scRight, scBot);
        try {
            for (int i = 0; i < adoptedWidgets.size(); i++) {
                int cardX = geometry.cardScreenX(i, roundedScroll);
                if (cardX + CARD_WIDTH <= scLeft || cardX >= scRight) {
                    continue;
                }
                Button widget = adoptedWidgets.get(i);
                SeatPresentation seat = inspectSeat(widget);

                boolean cardHovered = pointerInViewport
                        && mouseX >= Math.max(scLeft, cardX)
                        && mouseX < Math.min(scRight, cardX + CARD_WIDTH)
                        && mouseY >= vy - 1 && mouseY < vy + CARD_HEIGHT;
                boolean cardFocused = (i == focusedIndex);
                boolean highlighted = cardHovered || cardFocused;

                if (cardHovered) {
                    this.hoveredIndex = i;
                    this.hoveredSeat = seat;
                } else if (cardFocused && this.hoveredSeat == null) {
                    this.hoveredIndex = i;
                    this.hoveredSeat = seat;
                }

                float prevH = hoverProgress.getOrDefault(widget, 0.0f);
                float targetH = highlighted ? 1.0f : 0.0f;
                float hoverT = (lightweight || Math.abs(targetH - prevH) < 0.01f)
                        ? targetH
                        : Mth.lerp(1.0f - (float) Math.exp(-HOVER_DAMP_RATE * lastDt), prevH, targetH);
                hoverProgress.put(widget, hoverT);

                renderSinglePlaque(g, font, cardX, vy, hoverT, pulse, lightweight, highlighted, seat);
            }
            g.flush();
        } finally {
            g.disableScissor();
        }

        // 10. 14px Midnight Edge Gradient Masks & Clickable Micro-Brass Chevrons ‹ / ›
        if (geometry.scrollable() && geometry.maxScrollPx() > 0) {
            renderScrollEdgeMasksAndChevrons(g, mouseX, mouseY, pulse, lightweight);
        }

        RenderSystem.enableDepthTest();
    }

    private void renderHeaderTexts(GuiGraphics g, Font font, float x, float y, float w) {
        String counterStr = buildSeatCounterString();
        float counterScale = TicketArt.crispFor(counterStr, 0.78f);
        float counterW = counterStr.isEmpty() ? 0.0f : font.width(counterStr) * counterScale;
        if (!counterStr.isEmpty()) {
            TicketArt.drawScaled(g, font, Component.literal(counterStr),
                    TicketArt.snap(x + w - 6.0f - counterW),
                    TicketArt.snap(y + (HEADER_HEIGHT - 0.5f - font.lineHeight * counterScale) * 0.5f + 0.5f),
                    counterScale, RailArt.a(RailArt.BRASS_LIGHT, 0.90f));
        }

        Component prompt = resolveHeaderPrompt();
        if (prompt != null && !adoptedWidgets.isEmpty()) {
            String raw = cleanFormattingPrefix(prompt.getString());
            float promptScale = TicketArt.crispFor(raw, 0.78f);
            float availPromptW = w - 16.0f - (counterW > 0 ? counterW + 8.0f : 0.0f);
            int maxLogical = (int) Math.floor(availPromptW / promptScale);
            if (maxLogical < font.width("…")) return;
            String shown = raw;
            if (font.width(shown) > maxLogical) {
                shown = font.plainSubstrByWidth(shown, maxLogical - font.width("…")) + "…";
            }
            int promptInk = activeHint != null ? brightenHintInk(activeHintColor) : RailArt.CHAMPAGNE;
            int pipColor = activeHint != null ? GuiGeo.lerpColor(promptInk, RailArt.BRASS, 0.35f) : RailArt.BRASS;
            // Small brass diamond pip + crisp prompt
            GuiGeo pip = GuiGeo.begin(g);
            pip.diamond(x + 7.5f, y + 5.8f, 1.9f, 1.9f, pipColor);
            pip.end();

            TicketArt.drawScaled(g, font, Component.literal(shown),
                    TicketArt.snap(x + 12.0f),
                    TicketArt.snap(y + (HEADER_HEIGHT - 0.5f - font.lineHeight * promptScale) * 0.5f + 0.5f),
                    promptScale, promptInk);
        }
    }

    private String buildSeatCounterString() {
        int total = adoptedWidgets.size();
        if (total <= 0) {
            return "";
        }
        if (!geometry.scrollable() || geometry.maxScrollPx() <= 0) {
            return Component.translatable("inventory.habitrain_core.player_strip.seat_count", total).getString();
        }
        int first = Mth.clamp((Math.round(scrollX) + CARD_WIDTH / 3) / CARD_PITCH + 1, 1, total);
        int last = Mth.clamp((Math.round(scrollX) + geometry.viewportWidth() - CARD_WIDTH / 3) / CARD_PITCH + 1,
                first, total);
        return first + "-" + last + "/" + total;
    }

    private @Nullable Component resolveHeaderPrompt() {
        if (activeHint != null) {
            return activeHint;
        }
        if (adoptedWidgets.isEmpty()) {
            return null;
        }
        Button sample = adoptedWidgets.getFirst();
        if (sample instanceof BodymakerDeathReasonWidget) {
            return Component.translatable("inventory.habitrain_core.player_strip.select_death_reason");
        }
        if (sample instanceof ExecutionerPlayerWidget) {
            return Component.translatable("inventory.habitrain_core.player_strip.select_execution_target");
        }
        if (sample instanceof SlothSleepPlayerWidget) {
            return Component.translatable("inventory.habitrain_core.player_strip.select_sleep_target");
        }
        if (sample instanceof DollTailorPlayerWidget) {
            return Component.translatable("inventory.habitrain_core.player_strip.select_tailor_target");
        }
        return Component.translatable("inventory.habitrain_core.player_strip.default_hint");
    }

    private static String cleanFormattingPrefix(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§' && i + 1 < raw.length()) {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    private static int brightenHintInk(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int opaque = 0xFF000000 | (argb & 0x00FFFFFF);
        // Converge harsh neon cyan (§b #55FFFF) or dim gray toward warm champagne-brass railway tone
        if (r < 120 && g > 185 && b > 185) {
            return GuiGeo.lerpColor(opaque, RailArt.CHAMPAGNE, 0.58f);
        }
        if (r < 155 && g < 155 && b < 155) {
            return GuiGeo.lerpColor(opaque, RailArt.CHAMPAGNE, 0.55f);
        }
        return GuiGeo.lerpColor(opaque, RailArt.CHAMPAGNE, 0.28f);
    }

    private void renderSinglePlaque(
            GuiGraphics g,
            Font font,
            int cardX,
            float cardY,
            float hoverT,
            float pulse,
            boolean lightweight,
            boolean highlighted,
            SeatPresentation seat
    ) {
        float liftY = lightweight ? 0.0f : (-1.0f * hoverT);
        float w = CARD_WIDTH;
        float h = CARD_HEIGHT;

        g.pose().pushPose();
        try {
            g.pose().translate(cardX, cardY + liftY, 0.0f);

            int topCol;
            int botCol;
            if (seat.dimmed() || seat.badgeKind() == SeatBadgeKind.DEAD) {
                topCol = GuiGeo.lerpColor(PLAQUE_MUTED_TOP, 0xFF1E263B, hoverT * 0.6f);
                botCol = GuiGeo.lerpColor(PLAQUE_MUTED_BOT, 0xFF131928, hoverT * 0.6f);
            } else if (seat.badgeKind() == SeatBadgeKind.MARKED) {
                topCol = GuiGeo.lerpColor(PLAQUE_MARKED_TOP, 0xFF234F66, hoverT);
                botCol = GuiGeo.lerpColor(PLAQUE_MARKED_BOT, 0xFF153447, hoverT);
            } else if (seat.badgeKind() == SeatBadgeKind.ALLY) {
                topCol = GuiGeo.lerpColor(PLAQUE_ALLY_TOP, 0xFF3E334F, hoverT);
                botCol = GuiGeo.lerpColor(PLAQUE_ALLY_BOT, 0xFF251E33, hoverT);
            } else {
                topCol = GuiGeo.lerpColor(PLAQUE_READY_TOP, PLAQUE_HOVER_TOP, hoverT);
                botCol = GuiGeo.lerpColor(PLAQUE_READY_BOT, PLAQUE_HOVER_BOT, hoverT);
            }

            int borderCol = switch (seat.badgeKind()) {
                case MARKED -> GuiGeo.lerpColor(0xFF56C9C4, 0xFF9CF7F0, 0.35f + 0.65f * Math.max(hoverT, pulse));
                case SELECTED -> GuiGeo.lerpColor(RailArt.BRASS, RailArt.CHAMPAGNE, 0.4f + 0.6f * Math.max(hoverT, pulse));
                case ALLY -> GuiGeo.lerpColor(0xFFC49A45, RailArt.BRASS_LIGHT, hoverT);
                case DEAD -> GuiGeo.lerpColor(0x775A3A40, 0xAA9E5860, hoverT);
                default -> seat.dimmed()
                        ? GuiGeo.lerpColor(0x555A647D, 0x998894B0, hoverT)
                        : GuiGeo.lerpColor(0x9A8A6A35, RailArt.BRASS_LIGHT, hoverT);
            };

            GuiGeo geo = GuiGeo.begin(g);

            if (!lightweight && hoverT > 0.04f) {
                geo.convexV(RailArt.chamfer(0.5f, 1.4f + hoverT, w - 1.0f, h - 0.5f, 2.2f),
                        1.4f, h + 1.8f,
                        RailArt.a(0xFF000000, 0.30f * hoverT),
                        RailArt.a(0xFF000000, 0.38f * hoverT));
            }

            // Plaque body (34x34, 2.2px chamfer)
            geo.convexV(RailArt.chamfer(0.0f, 0.0f, w, h, 2.2f), 0.0f, h, topCol, botCol);

            // Upper 18x18 Brushed-Brass Portrait Bezel centered at y=2.0..20.0 (16x16 face centered at y=3..19)
            float bezelX = (w - 18.0f) * 0.5f;
            geo.rect(bezelX, 2.0f, bezelX + 18.0f, 20.0f, 0xFF060A14);
            int bezelCol = seat.dimmed() ? 0x6668738D
                    : (seat.badgeKind() == SeatBadgeKind.MARKED ? 0xCC74E6DF
                    : GuiGeo.lerpColor(0xAA8A6A35, RailArt.BRASS_LIGHT, hoverT));
            geo.rectOutline(bezelX - 0.4f, 1.6f, bezelX + 18.4f, 20.4f, 0.7f, bezelCol);

            // Fallback brass passenger bust silhouette when neither item icon nor skin texture is present
            boolean hasIcon = seat.iconStack() != null && !seat.iconStack().isEmpty();
            if (!hasIcon && seat.skinTexture() == null) {
                int silCol = RailArt.a(RailArt.BRASS_DIM, seat.dimmed() ? 0.36f : 0.58f);
                geo.disc(w * 0.5f, 8.2f, 3.0f, silCol);
                geo.convexV(RailArt.chamfer(w * 0.5f - 5.2f, 12.2f, 10.4f, 6.4f, 2.6f),
                        12.2f, 18.6f, silCol, RailArt.a(silCol, 0.25f));
            }

            // Lower nameplate slot divider at y = 21.2f
            geo.line(2.2f, 21.2f, w - 2.2f, 21.2f, 0.5f,
                    RailArt.a(seat.dimmed() ? 0xFF5D667D : RailArt.BRASS_DIM, 0.58f));

            // Doll Tailor golden stitch progress bar along bottom edge with guaranteed vertical clearance from text
            if (seat.progress01() >= 0.0f) {
                float barLeft = 3.0f;
                float barW = w - 6.0f;
                geo.rect(barLeft, h - 2.3f, barLeft + barW, h - 1.1f, 0x88050811);
                float fillW = barW * Mth.clamp(seat.progress01(), 0.0f, 1.0f);
                if (fillW > 0.4f) {
                    int stitchCol = seat.progress01() >= 0.999f ? RailArt.BRASS_LIGHT : 0xFFC7A4D8;
                    geo.rect(barLeft, h - 2.3f, barLeft + fillW, h - 1.1f, stitchCol);
                }
            }

            // Outer chamfered plaque outline (+ breathing inner line when marked/selected)
            float thick = (highlighted || seat.badgeKind() == SeatBadgeKind.MARKED
                    || seat.badgeKind() == SeatBadgeKind.SELECTED) ? 1.05f : 0.65f;
            geo.outline(RailArt.chamfer(0.35f, 0.35f, w - 0.7f, h - 0.7f, 2.2f), thick, borderCol);
            if (seat.badgeKind() == SeatBadgeKind.MARKED || seat.badgeKind() == SeatBadgeKind.SELECTED) {
                geo.outline(RailArt.chamfer(1.4f, 1.4f, w - 2.8f, h - 2.8f, 1.5f),
                        0.45f, RailArt.a(borderCol, 0.48f));
            }

            geo.end();

            // Crisp 16x16 face portrait or death-reason item centered inside the 18x18 bezel
            int iconX = Math.round((w - 16.0f) * 0.5f);
            int iconY = 3;
            if (hasIcon) {
                g.renderItem(seat.iconStack(), iconX, iconY);
            } else if (seat.skinTexture() != null) {
                float bright = (seat.badgeKind() == SeatBadgeKind.DEAD) ? 0.38f : (seat.dimmed() ? 0.48f : 1.0f);
                if (bright < 0.99f) {
                    g.setColor(bright, bright, bright, 1.0f);
                }
                PlayerFaceRenderer.draw(g, seat.skinTexture(), iconX, iconY, 16);
                if (bright < 0.99f) {
                    g.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                }
            }

            // Dead / eliminated dark-red diagonal slash centered across portrait bezel
            if (seat.badgeKind() == SeatBadgeKind.DEAD) {
                GuiGeo slash = GuiGeo.begin(g);
                slash.line(bezelX + 1.0f, 18.8f, bezelX + 17.0f, 3.2f, 1.35f, 0xCC9E2E38);
                slash.line(bezelX + 1.0f, 18.8f, bezelX + 17.0f, 3.2f, 0.55f, 0xFFE07A7A);
                slash.end();
            }

            // Lower compact status tag OR middle-ellipsis passenger handle (e.g. crew…01)
            String lowerText = seat.shortBadgeText();
            boolean isPlayerName = (lowerText == null || lowerText.isEmpty());
            int lowerInk = resolveBadgeInk(seat.badgeKind(), highlighted, seat.dimmed());
            if (isPlayerName) {
                lowerText = seat.playerName();
                lowerInk = seat.dimmed() ? 0xFF7D869C : (highlighted ? RailArt.CHAMPAGNE : 0xFFD9D1C0);
            }
            if (lowerText != null && !lowerText.isEmpty()) {
                float tagScale = TicketArt.crispFor(lowerText, 0.78f);
                if (!isPlayerName && !TicketArt.hasWideCjkGlyph(lowerText)
                        && font.width(lowerText) * tagScale > w - 2.4f) {
                    tagScale = TicketArt.crispAscii(0.62f);
                }
                int maxW = Math.max(12, (int) Math.floor((w - 2.6f) / tagScale));
                Component renderedLabel = isPlayerName
                        ? Component.literal(TicketArt.fitMiddlePlain(font, lowerText, maxW))
                        : TicketArt.fit(font, Component.literal(lowerText), maxW);
                float ty = seat.progress01() >= 0.0f
                        ? 21.8f
                        : (21.4f + Math.max(0.0f, (11.8f - 8.0f * tagScale) * 0.5f));
                TicketArt.drawCentered(g, font, renderedLabel,
                        TicketArt.snap(w * 0.5f), TicketArt.snap(ty), tagScale, lowerInk);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static int resolveBadgeInk(SeatBadgeKind kind, boolean highlighted, boolean dimmed) {
        return switch (kind) {
            case ALLY -> 0xFFF2C96B;
            case MARKED -> 0xFF7CE8DF;
            case SELECTED -> 0xFFF7E4A8;
            case DEAD -> 0xFFD86C6C;
            case COOLDOWN -> 0xFFE07A6A;
            case PRICE -> 0xFFF0CF7B;
            case NONE -> dimmed ? 0xFF7D869C : (highlighted ? RailArt.CHAMPAGNE : 0xFFD9D1C0);
        };
    }

    private void renderScrollEdgeMasksAndChevrons(
            GuiGraphics g,
            int mouseX,
            int mouseY,
            float pulse,
            boolean lightweight
    ) {
        boolean canLeft = scrollX > 1.0f;
        boolean canRight = scrollX < geometry.maxScrollPx() - 1.0f;
        float x = geometry.left();
        float r = geometry.right();
        float vx = geometry.viewportLeft();
        float vy = geometry.viewportTop() - 1.0f;
        float vr = geometry.viewportRight();
        float vb = geometry.viewportBottom() + 0.5f;
        float cy = vy + (vb - vy) * 0.5f;

        GuiGeo geo = GuiGeo.begin(g);
        if (canLeft) {
            geo.rectH(vx, vy, vx + EDGE_FADE_WIDTH, vb, 0xF2050914, 0x00050914);
            geo.line(vx, vy + 1.0f, vx, vb - 1.0f, 0.5f, 0x448A6A35);
            boolean hoverLeft = !pointerBlocked && isOverLeftArrow(mouseX, mouseY);
            if (hoverLeft) {
                geo.rect(x + 2.4f, vy + 1.0f, vx - 0.5f, vb - 1.0f, 0x441B2D52);
            }
            float a = hoverLeft ? 1.0f : (lightweight ? 0.78f : (0.62f + 0.28f * pulse));
            int col = RailArt.a(hoverLeft ? RailArt.CHAMPAGNE : RailArt.BRASS_LIGHT, a);
            drawChevron(geo, (x + 2.2f + vx) * 0.5f, cy, -1.0f, col);
        }
        if (canRight) {
            geo.rectH(vr - EDGE_FADE_WIDTH, vy, vr, vb, 0x00050914, 0xF2050914);
            geo.line(vr, vy + 1.0f, vr, vb - 1.0f, 0.5f, 0x448A6A35);
            boolean hoverRight = !pointerBlocked && isOverRightArrow(mouseX, mouseY);
            if (hoverRight) {
                geo.rect(vr + 0.5f, vy + 1.0f, r - 2.4f, vb - 1.0f, 0x441B2D52);
            }
            float a = hoverRight ? 1.0f : (lightweight ? 0.78f : (0.62f + 0.28f * pulse));
            int col = RailArt.a(hoverRight ? RailArt.CHAMPAGNE : RailArt.BRASS_LIGHT, a);
            drawChevron(geo, (vr + r - 2.2f) * 0.5f, cy, 1.0f, col);
        }
        geo.end();
    }

    private static void drawChevron(GuiGeo geo, float cx, float cy, float dir, int color) {
        float tipX = cx + dir * 2.0f;
        float backX = cx - dir * 1.6f;
        geo.line(backX, cy - 3.2f, tipX, cy, 1.0f, color);
        geo.line(tipX, cy, backX, cy + 3.2f, 1.0f, color);
    }

    /**
     * Unclipped overlay pass: renders the floating Midnight Express ticket name & status tag anchored
     * below the seat strip (or as a compact single-line pill in the gap above the strip header on tight
     * viewports so it never covers hotbar slots), with max-width clamping and Z below CrewDocket.
     */
    public void renderOverlay(GuiGraphics g) {
        if (!geometry.visible() || pointerBlocked || hoveredIndex < 0
                || hoveredIndex >= adoptedWidgets.size() || hoveredSeat == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        int roundedScroll = Math.round(scrollX);
        int cardX = geometry.cardScreenX(hoveredIndex, roundedScroll);
        float anchorCx = Mth.clamp(cardX + CARD_WIDTH * 0.5f,
                geometry.viewportLeft() + 10.0f, geometry.viewportRight() - 10.0f);

        String primaryName = hoveredSeat.playerName();
        if (primaryName == null || primaryName.isEmpty()) {
            return;
        }
        String subLine = hoveredSeat.extraHoverLine() != null
                ? cleanFormattingPrefix(hoveredSeat.extraHoverLine().getString())
                : "";
        if (subLine.equals(primaryName)) {
            subLine = "";
        }

        float maxTagW = Math.max(84.0f, Math.min(188.0f, g.guiWidth() - 16.0f));
        float maxInnerW = maxTagW - 12.0f;
        int roomBelow = g.guiHeight() - geometry.bottom();
        float twoLineH = subLine.isEmpty() ? 14.0f : 23.0f;
        boolean anchorBelow = roomBelow >= Math.round(twoLineH) + 3;
        boolean compactSingleLine = !anchorBelow && !subLine.isEmpty();

        float tagW;
        float tagH;
        float tagY;
        Component fittedPrimary;
        Component fittedSub = Component.empty();
        float subScale = TicketArt.crispFor(subLine, 0.78f);

        if (compactSingleLine) {
            String combined = primaryName + " · " + subLine;
            float singleScale = TicketArt.crispFor(combined, 0.78f);
            fittedPrimary = TicketArt.fit(font, Component.literal(combined), maxInnerW / singleScale);
            float combinedW = font.width(fittedPrimary) * singleScale;
            tagW = Math.min(maxTagW, combinedW + 11.0f);
            tagH = 13.0f;
            subScale = singleScale;
            if (roomBelow >= 15) {
                anchorBelow = true;
                tagY = geometry.bottom() + 2.0f;
            } else {
                // Tucked strictly inside the 8px gap + top header rim so hotbar slots 1-9 stay 100% uncovered
                tagY = Math.max(2.0f, geometry.top() - tagH + 4.0f);
            }
        } else {
            fittedPrimary = TicketArt.fit(font, Component.literal(primaryName), maxInnerW);
            int nameW = font.width(fittedPrimary);
            int subW = 0;
            if (!subLine.isEmpty()) {
                fittedSub = TicketArt.fit(font, Component.literal(subLine), maxInnerW / subScale);
                subW = Math.round(font.width(fittedSub) * subScale);
            }
            tagW = Math.min(maxTagW, Math.max(nameW, subW) + 12.0f);
            tagH = twoLineH;
            tagY = anchorBelow
                    ? (geometry.bottom() + 2.4f)
                    : Math.max(2.0f, geometry.top() - tagH + 4.0f);
        }

        float tagX = Mth.clamp(anchorCx - tagW * 0.5f, 6.0f, g.guiWidth() - tagW - 6.0f);

        g.pose().pushPose();
        try {
            g.pose().translate(0.0f, 0.0f, 210.0f);
            GuiGeo geo = GuiGeo.begin(g);
            if (!lightweight) {
                geo.convexV(RailArt.chamfer(tagX - 1.4f, tagY + 1.6f, tagW + 2.8f, tagH + 1.4f, 2.8f),
                        tagY, tagY + tagH + 3.0f, 0x38000000, 0x66000000);
            }
            geo.convexV(RailArt.chamfer(tagX, tagY, tagW, tagH, 2.4f),
                    tagY, tagY + tagH, CASE_TOP, CASE_BOTTOM);
            geo.outline(RailArt.chamfer(tagX + 0.35f, tagY + 0.35f, tagW - 0.7f, tagH - 0.7f, 2.4f),
                    0.8f, RailArt.BRASS_LIGHT);
            if (!lightweight) {
                geo.outline(RailArt.chamfer(tagX + 1.35f, tagY + 1.35f, tagW - 2.7f, tagH - 2.7f, 1.7f),
                        0.45f, CASE_INNER_TRIM);
            }
            float caretX = Mth.clamp(anchorCx, tagX + 6.0f, tagX + tagW - 6.0f);
            if (anchorBelow) {
                geo.tri(caretX - 2.5f, tagY, RailArt.BRASS_LIGHT,
                        caretX + 2.5f, tagY, RailArt.BRASS_LIGHT,
                        caretX, tagY - 2.4f, RailArt.BRASS_LIGHT);
            } else {
                geo.tri(caretX - 2.5f, tagY + tagH, RailArt.BRASS_LIGHT,
                        caretX + 2.5f, tagY + tagH, RailArt.BRASS_LIGHT,
                        caretX, tagY + tagH + 2.4f, RailArt.BRASS_LIGHT);
            }
            geo.end();

            if (compactSingleLine) {
                TicketArt.drawCentered(g, font, fittedPrimary,
                        TicketArt.snap(tagX + tagW * 0.5f),
                        TicketArt.snap(tagY + (tagH - 8.0f * subScale) * 0.5f),
                        subScale, RailArt.CHAMPAGNE);
            } else {
                int nameW = font.width(fittedPrimary);
                int nx = Math.round(tagX + (tagW - nameW) * 0.5f);
                int ny = Math.round(tagY + 3.0f);
                g.drawString(font, fittedPrimary, nx, ny, RailArt.CHAMPAGNE, false);

                if (!subLine.isEmpty()) {
                    int subColor = resolveBadgeInk(hoveredSeat.badgeKind(), true, hoveredSeat.dimmed());
                    TicketArt.drawCentered(g, font, fittedSub,
                            TicketArt.snap(tagX + tagW * 0.5f), TicketArt.snap(tagY + 13.0f),
                            subScale, subColor);
                }
            }
            g.flush();
        } finally {
            g.pose().popPose();
            RenderSystem.enableDepthTest();
        }
    }

    // ==================== Input Handling ====================

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!geometry.visible() || pointerBlocked || !geometry.contains(mouseX, mouseY)) {
            return false;
        }
        // 1. Left / Right micro-brass edge chevrons
        if (button == 0 && geometry.scrollable() && geometry.maxScrollPx() > 0) {
            if (scrollX > 1.0f && isOverLeftArrow(mouseX, mouseY)) {
                nudgeScroll(-2 * CARD_PITCH);
                return true;
            }
            if (scrollX < geometry.maxScrollPx() - 1.0f && isOverRightArrow(mouseX, mouseY)) {
                nudgeScroll(2 * CARD_PITCH);
                return true;
            }
            if (isOverScrollTrack(mouseX, mouseY)) {
                draggingTrack = true;
                updateScrollFromTrackX(mouseX);
                return true;
            }
        }

        // 2. Seat plaque click (supports BOTH button == 0 LMB and button == 1 RMB; defers LMB on scrollable strip until mouseReleased if !panMoved)
        if ((button == 0 || button == 1) && geometry.containsInViewport(mouseX, mouseY)) {
            int hitIdx = findPlaqueAt(mouseX, mouseY);
            if (hitIdx >= 0) {
                focusedIndex = hitIdx;
                if (button == 0 && geometry.scrollable()) {
                    draggingPan = true;
                    panMoved = false;
                    pendingClickIndex = hitIdx;
                    panDownX = mouseX;
                    panStartScrollX = targetScrollX;
                    return true;
                }
                pendingClickIndex = -1;
                dispatchClickToUnderlyingWidget(hitIdx, button);
                return true;
            }
            if (button == 0 && geometry.scrollable()) {
                draggingPan = true;
                panMoved = false;
                pendingClickIndex = -1;
                panDownX = mouseX;
                panStartScrollX = targetScrollX;
                return true;
            }
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (button != 0 || !geometry.visible()) {
            return false;
        }
        if (draggingTrack && geometry.scrollable()) {
            updateScrollFromTrackX(mouseX);
            return true;
        }
        if (draggingPan && geometry.scrollable()) {
            double dx = mouseX - panDownX;
            if (Math.abs(dx) > 3.0) {
                panMoved = true;
                pendingClickIndex = -1;
            }
            if (panMoved) {
                targetScrollX = Mth.clamp(panStartScrollX - (float) dx, 0.0f, geometry.maxScrollPx());
                scrollX = targetScrollX;
                lastScrollInputMs = Util.getMillis();
            }
            return true;
        }
        return false;
    }

    public boolean mouseReleased(int button) {
        if (button != 0) {
            return false;
        }
        int deferredClick = (draggingPan && !panMoved) ? pendingClickIndex : -1;
        boolean handled = draggingTrack || (draggingPan && panMoved) || deferredClick >= 0;
        if (draggingPan && panMoved && geometry.scrollable()) {
            lastScrollInputMs = Util.getMillis();
        }
        draggingTrack = false;
        draggingPan = false;
        panMoved = false;
        pendingClickIndex = -1;
        if (deferredClick >= 0) {
            dispatchClickToUnderlyingWidget(deferredClick, 0);
        }
        return handled;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollXDelta, double scrollYDelta,
                                 boolean allowGlobalFallback) {
        if (!geometry.visible() || !geometry.scrollable() || geometry.maxScrollPx() <= 0 || pointerBlocked) {
            return false;
        }
        if (!geometry.contains(mouseX, mouseY) && !allowGlobalFallback) {
            return false;
        }
        double combined = (-scrollYDelta) + scrollXDelta;
        if (Math.abs(combined) < 1.0e-4) {
            return false;
        }
        nudgeScroll((float) combined * (CARD_PITCH * 2.0f));
        return true;
    }

    public boolean keyPressed(int keyCode) {
        if (!geometry.visible() || adoptedWidgets.isEmpty() || pointerBlocked) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            int dir = keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1;
            if (focusedIndex < 0) {
                focusedIndex = dir > 0 ? 0 : adoptedWidgets.size() - 1;
            } else {
                focusedIndex = Mth.clamp(focusedIndex + dir, 0, adoptedWidgets.size() - 1);
            }
            ensureIndexVisible(focusedIndex);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE)
                && focusedIndex >= 0 && focusedIndex < adoptedWidgets.size()) {
            dispatchClickToUnderlyingWidget(focusedIndex, 0);
            return true;
        }
        return false;
    }

    private void nudgeScroll(float deltaPx) {
        targetScrollX = Mth.clamp(targetScrollX + deltaPx, 0.0f, geometry.maxScrollPx());
        lastScrollInputMs = Util.getMillis();
        if (ClientVisualPreferences.isLightweightInventory()) {
            scrollX = computeSnapTarget(targetScrollX, geometry.maxScrollPx());
            targetScrollX = scrollX;
            lastScrollInputMs = -1L;
        }
    }

    private void ensureIndexVisible(int index) {
        if (!geometry.scrollable() || index < 0 || index >= adoptedWidgets.size()) {
            return;
        }
        int cardRelLeft = index * CARD_PITCH;
        int cardRelRight = cardRelLeft + CARD_WIDTH;
        float margin = EDGE_FADE_WIDTH + 2.0f;
        if (cardRelLeft < targetScrollX + margin) {
            targetScrollX = Mth.clamp(cardRelLeft - margin, 0.0f, geometry.maxScrollPx());
            lastScrollInputMs = Util.getMillis();
        } else if (cardRelRight > targetScrollX + geometry.viewportWidth() - margin) {
            targetScrollX = Mth.clamp(cardRelRight - geometry.viewportWidth() + margin,
                    0.0f, geometry.maxScrollPx());
            lastScrollInputMs = Util.getMillis();
        }
        if (ClientVisualPreferences.isLightweightInventory()) {
            scrollX = targetScrollX;
        }
    }

    private int findPlaqueAt(double mouseX, double mouseY) {
        if (!geometry.containsInViewport(mouseX, mouseY)) {
            return -1;
        }
        if (geometry.scrollable()) {
            if (scrollX > 1.0f && isOverLeftArrow(mouseX, mouseY)) return -1;
            if (scrollX < geometry.maxScrollPx() - 1.0f && isOverRightArrow(mouseX, mouseY)) return -1;
        }
        int roundedScroll = Math.round(scrollX);
        for (int i = 0; i < adoptedWidgets.size(); i++) {
            int cx = geometry.cardScreenX(i, roundedScroll);
            int visLeft = Math.max(geometry.viewportLeft(), cx);
            int visRight = Math.min(geometry.viewportRight(), cx + CARD_WIDTH);
            if (visRight - visLeft >= 6
                    && mouseX >= visLeft && mouseX < visRight
                    && mouseY >= geometry.viewportTop() - 2 && mouseY < geometry.viewportBottom()) {
                return i;
            }
        }
        return -1;
    }

    private void dispatchClickToUnderlyingWidget(int index, int button) {
        if (index < 0 || index >= adoptedWidgets.size()) {
            return;
        }
        Button target = adoptedWidgets.get(index);
        int cardX = geometry.cardScreenX(index, Math.round(scrollX));
        int cardY = geometry.viewportTop();
        int oldX = target.getX();
        int oldY = target.getY();
        int oldW = target.getWidth();
        int oldH = target.getHeight();
        try {
            target.setPosition(cardX, cardY);
            target.setWidth(CARD_WIDTH);
            target.setHeight(CARD_HEIGHT);
            target.visible = true;
            double centerHitX = cardX + CARD_WIDTH * 0.5;
            double centerHitY = cardY + CARD_HEIGHT * 0.5;
            target.mouseClicked(centerHitX, centerHitY, button);
        } finally {
            target.visible = false;
            target.setPosition(oldX, oldY);
            target.setWidth(oldW);
            target.setHeight(oldH);
        }
    }

    private boolean isOverLeftArrow(double mx, double my) {
        return mx >= geometry.left() + 1 && mx < geometry.viewportLeft()
                && my >= geometry.viewportTop() - 1 && my < geometry.viewportBottom() + 1;
    }

    private boolean isOverRightArrow(double mx, double my) {
        return mx >= geometry.viewportRight() && mx < geometry.right() - 1
                && my >= geometry.viewportTop() - 1 && my < geometry.viewportBottom() + 1;
    }

    private boolean isOverScrollTrack(double mx, double my) {
        return mx >= geometry.trackLeft() - 2 && mx <= geometry.trackLeft() + geometry.trackWidth() + 2
                && my >= geometry.trackTop() - 3 && my <= geometry.bottom();
    }

    private void updateScrollFromTrackX(double mouseX) {
        float tx = geometry.trackLeft();
        float tw = Math.max(12.0f, geometry.trackWidth());
        float totalSpan = Math.max(1.0f, geometry.candidateCount() * geometry.cardPitch() - geometry.cardGap());
        float thumbW = Mth.clamp(tw * (geometry.viewportWidth() / totalSpan), 16.0f, tw);
        float travel = Math.max(1.0f, tw - thumbW);
        float ratio = Mth.clamp(((float) mouseX - tx - thumbW * 0.5f) / travel, 0.0f, 1.0f);
        targetScrollX = ratio * geometry.maxScrollPx();
        scrollX = targetScrollX;
        lastScrollInputMs = -1L;
    }

    // ==================== Seat Semantic Inspection ====================

    private record SeatPresentation(
            @Nullable ResourceLocation skinTexture,
            @Nullable ItemStack iconStack,
            String playerName,
            SeatBadgeKind badgeKind,
            @Nullable String shortBadgeText,
            @Nullable Component extraHoverLine,
            boolean dimmed,
            float progress01
    ) {
    }

    private SeatPresentation inspectSeat(Button widget) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer self = mc.player;

        // 1. Bodymaker Stage-2 Death Reason Item Plaque
        if (widget instanceof BodymakerDeathReasonWidget dr) {
            String key = "death_reason." + dr.deathReasonId.replace(':', '.');
            Component label = Component.translatable(key);
            return new SeatPresentation(null, dr.deathReasonStack, label.getString(),
                    SeatBadgeKind.NONE, null, label, !dr.active, -1.0f);
        }

        // 2. Native habitrain-core role widgets
        if (widget instanceof LustCharmPlayerWidget) {
            LustComponent.CharmEntry entry = readTypedField(widget, LustComponent.CharmEntry.class);
            if (entry != null) {
                ResourceLocation skin = skinFromUuid(mc, entry.id());
                var state = self != null ? LustComponent.KEY.get(self) : null;
                boolean selected = state != null && entry.id().equals(state.selected());
                boolean dead = !entry.alive() || !entry.online();
                SeatBadgeKind kind = dead ? SeatBadgeKind.DEAD : (selected ? SeatBadgeKind.SELECTED : SeatBadgeKind.NONE);
                String tag = !entry.online() ? Component.translatable("screen.habitrain_core.sin_lust.offline").getString()
                        : (!entry.alive() ? Component.translatable("inventory.habitrain_core.player_strip.badge.dead").getString()
                        : (selected ? Component.translatable("inventory.habitrain_core.player_strip.badge.selected").getString() : null));
                boolean onCd = state != null && state.selectionTicksLeft() > 0 && !selected;
                Component hover = Component.translatable(!entry.online() ? "screen.habitrain_core.sin_lust.offline"
                        : !entry.alive() ? "screen.habitrain_core.sin_lust.dead"
                        : selected ? "screen.habitrain_core.sin_lust.chosen" : "screen.habitrain_core.sin_lust.choose");
                return new SeatPresentation(skin, null, entry.name(), kind, tag, hover, dead || onCd, -1.0f);
            }
        }
        if (widget instanceof SlothSleepPlayerWidget) {
            SlothSleepRosterPayload.Entry entry = readTypedField(widget, SlothSleepRosterPayload.Entry.class);
            if (entry != null) {
                ResourceLocation skin = skinFromUuid(mc, entry.playerId());
                Component hover = Component.translatable("screen.habitrain_core.sin_sloth.click_target", entry.playerName());
                return new SeatPresentation(skin, null, entry.playerName(),
                        SeatBadgeKind.NONE, null, hover, !widget.active, -1.0f);
            }
        }
        if (widget instanceof DollTailorPlayerWidget) {
            DollTailorStatePayload.Entry entry = readTypedField(widget, DollTailorStatePayload.Entry.class);
            if (entry != null) {
                ResourceLocation skin = skinFromUuid(mc, entry.id());
                int progress = DollTailorClient.observed(entry.id());
                int pct = Mth.clamp(progress * 100 / Math.max(1, DollTailorRules.OBSERVATION_TICKS), 0, 100);
                boolean selected = entry.id().equals(DollTailorClient.state().selected());
                boolean ready = progress >= DollTailorRules.OBSERVATION_TICKS;
                SeatBadgeKind kind = selected ? SeatBadgeKind.SELECTED : (ready ? SeatBadgeKind.MARKED : SeatBadgeKind.NONE);
                String tag = selected
                        ? Component.translatable("inventory.habitrain_core.player_strip.badge.selected").getString()
                        : (pct + "%");
                Component hover = Component.translatable("screen.habitrain_core.doll_tailor.target", entry.name(), pct);
                return new SeatPresentation(skin, null, entry.name(), kind, tag, hover,
                        DollTailorClient.casting(), progress / (float) Math.max(1, DollTailorRules.OBSERVATION_TICKS));
            }
        }

        // 3. Direct noellesroles role widgets
        if (widget instanceof ExecutionerPlayerWidget ex) {
            ExecutionerPlayerComponent exComp = self != null ? ExecutionerPlayerComponent.KEY.getNullable(self) : null;
            boolean alreadySelected = exComp != null && exComp.targetSelected;
            return new SeatPresentation(ex.targetCandidate.getSkin().texture(), null,
                    ex.targetCandidate.getName().getString(),
                    SeatBadgeKind.NONE, null, null, alreadySelected, -1.0f);
        }
        if (widget instanceof MorphlingPlayerWidget mw && self != null) {
            MorphlingPlayerComponent mComp = MorphlingPlayerComponent.KEY.getNullable(self);
            int ticks = mComp != null ? mComp.getMorphTicks() : 0;
            boolean safe = self.hasEffect(ModEffects.SAFE_TIME);
            int cdSec = ticks < 0 ? (-ticks / 20) : 0;
            return buildPlayerInfoSeat(mw.disguiseTarget, readDisplayText(mw),
                    false, false, cdSec, 0, ticks != 0 || safe, null);
        }
        if (widget instanceof SilencerPlayerWidget sw && self != null) {
            SilencerPlayerComponent comp = SilencerPlayerComponent.KEY.getNullable(self);
            int cdSec = comp != null && comp.skillCooldownTicks < 0 ? (-comp.skillCooldownTicks / 20) : 0;
            boolean dimmed = comp == null || comp.skillCooldownTicks != 0 || comp.phase != 0;
            return buildPlayerInfoSeat(sw.skillTarget, readDisplayText(sw),
                    false, false, cdSec, 0, dimmed, null);
        }
        if (widget instanceof SwapperPlayerWidget swp && self != null) {
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.getNullable(self);
            int cdSec = ab != null && ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean pickedFirst = SwapperPlayerWidget.playerChoiceOne != null
                    && SwapperPlayerWidget.playerChoiceOne.equals(swp.disguiseTarget.getProfile().getId());
            boolean dimmed = (ab != null && ab.cooldown > 0) || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(swp.disguiseTarget, readDisplayText(swp),
                    false, pickedFirst, cdSec, 0, dimmed, null);
        }
        if (widget instanceof VoodooPlayerWidget vw && self != null) {
            VoodooPlayerComponent vc = VoodooPlayerComponent.KEY.getNullable(self);
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.getNullable(self);
            int cdSec = ab != null && ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean selected = vc != null && vc.target != null && vc.target.equals(vw.targetUUID);
            boolean dimmed = (ab != null && ab.cooldown > 0) || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(vw.targetPlayerEntry, null,
                    false, selected, cdSec, 0, dimmed, null);
        }
        if (widget instanceof LengxiaoPlayerWidget lw && self != null) {
            VoodooPlayerComponent vc = VoodooPlayerComponent.KEY.getNullable(self);
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.getNullable(self);
            int cdSec = ab != null && ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean selected = vc != null && vc.target != null && vc.target.equals(lw.targetUUID);
            boolean dimmed = (ab != null && ab.cooldown > 0) || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(lw.targetPlayer, readDisplayText(lw),
                    false, selected, cdSec, 0, dimmed, null);
        }
        if (widget instanceof BodymakerPlayerWidget bw && self != null) {
            MorticianBodyMakerPlayerComponent comp = ModComponents.MORTICIAN_BODYMAKER.getNullable(self);
            int cdSec = comp != null && comp.bodyCreationCooldown > 0 ? comp.bodyCreationCooldown / 20 : 0;
            return buildPlayerInfoSeat(bw.targetPlayerInfo, null,
                    false, false, cdSec, 0, cdSec > 0, null);
        }
        if (widget instanceof AmonPlayerWidget aw && self != null) {
            AmonPlayerComponent comp = AmonPlayerComponent.KEY.getNullable(self);
            boolean possessed = comp != null && comp.clientPossessTarget != null
                    && comp.clientPossessTarget.equals(aw.targetPlayer.getProfile().getId());
            return buildPlayerInfoSeat(aw.targetPlayer, null,
                    possessed, false, 0, 0, self.hasEffect(ModEffects.SAFE_TIME), null);
        }
        if (widget instanceof ExamplerPlayerWidget ew && self != null) {
            PlayerInfo target = readTypedField(ew, PlayerInfo.class);
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.get(self);
            SREPlayerShopComponent shop = SREPlayerShopComponent.KEY.get(self);
            int cdSec = ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            int deficit = shop.balance < 100 ? (100 - shop.balance) : 0;
            boolean dimmed = cdSec > 0 || deficit > 0 || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(target, readDisplayText(ew),
                    false, false, cdSec, CoinDisplayApi.isMasked(self) ? 0 : deficit, dimmed, null);
        }
        if (widget instanceof ManipulatorPlayerWidget mpw && self != null) {
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.get(self);
            int cdSec = ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean dimmed = cdSec > 0 || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(mpw.targetPlayer, readDisplayText(mpw),
                    false, false, cdSec, 0, dimmed, null);
        }
        if (widget instanceof PartyKillerPlayerWidget pkw && self != null) {
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.get(self);
            int cdSec = ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean dimmed = !ab.canUseAbility() || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(pkw.targetInfo, readDisplayText(pkw),
                    false, false, cdSec, 0, dimmed, null);
        }
        if (widget instanceof ShikieikiPlayerWidget skw && self != null) {
            SREAbilityPlayerComponent ab = SREAbilityPlayerComponent.KEY.getNullable(self);
            boolean selected = ab != null && ab.duration > 0 && skw.targetUUID.equals(ab.targetUUID);
            int cdSec = ab != null && ab.cooldown > 0 ? ab.cooldown / 20 : 0;
            boolean alive = skw.targetPlayer != null && skw.targetPlayer.getGameMode() == GameType.ADVENTURE
                    && !ClientRestingPlayersState.isResting(skw.targetUUID);
            boolean dimmed = !alive || cdSec > 0 || self.hasEffect(ModEffects.SAFE_TIME);
            return buildPlayerInfoSeat(skw.targetPlayer, readDisplayText(skw),
                    false, selected, cdSec, 0, dimmed, null);
        }
        if (widget instanceof WarlockDomainWidget wdw && self != null) {
            WarlockPlayerComponent wc = WarlockPlayerComponent.KEY.getNullable(self);
            long gt = self.level().getGameTime();
            int cdSec = wc != null && gt < wc.domainCooldownEndTick
                    ? (int) ((wc.domainCooldownEndTick - gt + 19) / 20) : 0;
            return buildPlayerInfoSeat(wdw.targetPlayer, null,
                    false, false, cdSec, 0, cdSec > 0, null);
        }
        if (widget instanceof WizardShieldWidget wsw && self != null) {
            WizardPlayerComponent wc = WizardPlayerComponent.KEY.getNullable(self);
            NoellesRolesConfig cfg = NoellesRolesConfig.HANDLER.instance();
            boolean usable = wc != null && !wc.armorUsed && wc.mana >= cfg.wizardArmorMinMana
                    && !self.getCooldowns().isOnCooldown(ModItems.WIZARD_STAFF);
            Component reason = null;
            if (wc != null) {
                if (wc.armorUsed) {
                    reason = Component.translatable("hud.wizard.armor_used");
                } else if (wc.mana < cfg.wizardArmorMinMana) {
                    reason = Component.translatable("hud.wizard.armor_no_mana");
                }
            }
            return buildPlayerInfoSeat(wsw.targetPlayer, null,
                    false, false, 0, 0, !usable, reason);
        }

        // 4. Universal Addon Widget Inspection (habi-role-port, paths-role, xiaoyu, and future mods)
        CustomSeatState custom = InventoryShopLayoutAccess.getCustomSeatState(widget);
        ClassMeta meta = inspectClass(widget.getClass());
        PlayerInfo info = meta.readPlayerInfo(widget);
        if (info == null) {
            UUID uuid = meta.readUuid(widget);
            if (uuid != null && mc.getConnection() != null) {
                info = mc.getConnection().getPlayerInfo(uuid);
            }
        }
        Player entity = meta.readPlayer(widget);
        ItemStack stack = meta.readItemStack(widget);
        Component displayText = meta.readDisplayText(widget);

        ResourceLocation skin = info != null ? info.getSkin().texture()
                : (entity instanceof AbstractClientPlayer acp ? acp.getSkin().texture() : null);
        String name = info != null ? info.getProfile().getName()
                : (entity != null ? entity.getName().getString() : cleanFormattingPrefix(widget.getMessage().getString()));

        if (custom != null) {
            String badgeStr = custom.badgeText() != null ? cleanFormattingPrefix(custom.badgeText().getString()) : null;
            SeatPresentation base = buildPlayerInfoSeat(info, displayText, false, false, 0, 0, custom.dimmed(),
                    custom.extraTooltip());
            SeatBadgeKind kind = base.badgeKind() == SeatBadgeKind.DEAD
                    ? SeatBadgeKind.DEAD
                    : (custom.kind() != SeatBadgeKind.NONE ? custom.kind() : base.badgeKind());
            String finalBadge;
            if (kind == SeatBadgeKind.DEAD) {
                finalBadge = base.shortBadgeText();
            } else if (badgeStr != null && !badgeStr.isEmpty()) {
                finalBadge = badgeStr;
            } else if (kind == SeatBadgeKind.MARKED) {
                finalBadge = Component.translatable("inventory.habitrain_core.player_strip.badge.marked").getString();
            } else if (kind == SeatBadgeKind.SELECTED) {
                finalBadge = Component.translatable("inventory.habitrain_core.player_strip.badge.selected").getString();
            } else {
                finalBadge = base.shortBadgeText();
            }
            Component hover = custom.extraTooltip() != null ? custom.extraTooltip() : base.extraHoverLine();
            return new SeatPresentation(skin != null ? skin : base.skinTexture(), stack, name,
                    kind, finalBadge, hover, base.dimmed() || custom.dimmed() || !widget.active, -1.0f);
        }

        SeatPresentation base = buildPlayerInfoSeat(info, displayText, false, false, 0, 0, !widget.active, null);
        return new SeatPresentation(
                skin != null ? skin : base.skinTexture(),
                stack,
                name.isEmpty() ? base.playerName() : name,
                base.badgeKind(),
                base.shortBadgeText(),
                base.extraHoverLine(),
                base.dimmed(),
                -1.0f
        );
    }

    private SeatPresentation buildPlayerInfoSeat(
            @Nullable PlayerInfo info,
            @Nullable Component displayText,
            boolean marked,
            boolean selected,
            int cooldownSec,
            int coinDeficit,
            boolean dimmed,
            @Nullable Component extraReason
    ) {
        ResourceLocation skin = info != null ? info.getSkin().texture() : null;
        String name = info != null ? info.getProfile().getName() : "";

        SeatBadgeKind kind = SeatBadgeKind.NONE;
        String shortTag = null;
        Component hoverExtra = extraReason;

        // Classify role widget's displayText (dead / killer teammate / alive)
        boolean infoResting = info != null && info.getProfile() != null
                && ClientRestingPlayersState.isResting(info.getProfile().getId());
        GameType infoGameMode = info != null ? info.getGameMode() : null;
        if (info != null && (infoResting || (infoGameMode != GameType.ADVENTURE && infoGameMode != GameType.SURVIVAL))) {
            kind = SeatBadgeKind.DEAD;
            shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.dead").getString();
            if (hoverExtra == null && displayText != null && !displayText.getString().isEmpty()) {
                hoverExtra = displayText;
            }
        } else if (displayText != null && !displayText.getString().isEmpty()) {
            String rawKey = displayText.getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
            String plain = cleanFormattingPrefix(displayText.getString());
            if (rawKey.contains("dead") || plain.contains("死亡") || plain.equalsIgnoreCase("Dead")) {
                kind = SeatBadgeKind.DEAD;
                shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.dead").getString();
                if (hoverExtra == null) hoverExtra = displayText;
            } else if (rawKey.contains("killer_friend") || plain.contains("同伙") || plain.contains("队友")) {
                kind = SeatBadgeKind.ALLY;
                shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.ally").getString();
                if (hoverExtra == null) hoverExtra = displayText;
            } else if (!plain.isEmpty()) {
                shortTag = plain;
                if (hoverExtra == null) hoverExtra = displayText;
            }
        }

        if (marked) {
            kind = SeatBadgeKind.MARKED;
            shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.marked").getString();
        } else if (selected) {
            kind = SeatBadgeKind.SELECTED;
            shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.selected").getString();
        } else if (cooldownSec > 0 && kind != SeatBadgeKind.DEAD) {
            if (kind == SeatBadgeKind.NONE) {
                kind = SeatBadgeKind.COOLDOWN;
            }
            shortTag = cooldownSec + "s";
            if (hoverExtra == null) {
                hoverExtra = Component.translatable("hud.general.cooldown", cooldownSec)
                        .withStyle(ChatFormatting.RED);
            }
        } else if (coinDeficit > 0 && kind != SeatBadgeKind.DEAD) {
            kind = SeatBadgeKind.PRICE;
            shortTag = "-" + coinDeficit + "\uE781";
        }

        return new SeatPresentation(
                skin,
                null,
                name,
                kind,
                shortTag,
                hoverExtra,
                dimmed || kind == SeatBadgeKind.DEAD,
                -1.0f
        );
    }

    private static ResourceLocation skinFromUuid(Minecraft mc, UUID uuid) {
        PlayerInfo info = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(uuid) : null;
        return (info != null ? info.getSkin() : DefaultPlayerSkin.get(uuid)).texture();
    }

    private static @Nullable Component readDisplayText(Object widget) {
        return inspectClass(widget.getClass()).readDisplayText(widget);
    }

    @SuppressWarnings("unchecked")
    private static <T> @Nullable T readTypedField(Object instance, Class<T> fieldType) {
        for (Class<?> c = instance.getClass(); c != null && c != Button.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (fieldType.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        return (T) f.get(instance);
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        return null;
                    }
                }
            }
        }
        return null;
    }

    private static ClassMeta inspectClass(Class<?> clazz) {
        return CLASS_META_CACHE.computeIfAbsent(clazz, AppleInventoryPlayerStrip::buildClassMeta);
    }

    private static ClassMeta buildClassMeta(Class<?> clazz) {
        Field playerInfoField = null;
        Field playerField = null;
        Field uuidField = null;
        Field itemStackField = null;
        Field displayTextField = null;

        for (Class<?> c = clazz; c != null && c != Button.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> t = f.getType();
                if (playerInfoField == null && PlayerInfo.class.isAssignableFrom(t)) {
                    f.setAccessible(true);
                    playerInfoField = f;
                } else if (playerField == null && Player.class.isAssignableFrom(t)) {
                    f.setAccessible(true);
                    playerField = f;
                } else if (uuidField == null && UUID.class.isAssignableFrom(t)) {
                    f.setAccessible(true);
                    uuidField = f;
                } else if (itemStackField == null && ItemStack.class.isAssignableFrom(t)) {
                    f.setAccessible(true);
                    itemStackField = f;
                } else if (displayTextField == null && Component.class.isAssignableFrom(t)
                        && f.getName().toLowerCase(java.util.Locale.ROOT).contains("display")) {
                    f.setAccessible(true);
                    displayTextField = f;
                }
            }
        }
        String name = clazz.getName();
        boolean nameMatches = name.contains("Player") || name.contains("Head") || name.contains(".widget.");
        return new ClassMeta(playerInfoField, playerField, uuidField, itemStackField, displayTextField, nameMatches);
    }

    private record ClassMeta(
            @Nullable Field playerInfoField,
            @Nullable Field playerField,
            @Nullable Field uuidField,
            @Nullable Field itemStackField,
            @Nullable Field displayTextField,
            boolean nameMatches
    ) {
        boolean isRoleTargetCandidate() {
            return playerInfoField != null
                    || playerField != null
                    || (uuidField != null && nameMatches)
                    || (itemStackField != null && nameMatches);
        }

        @Nullable PlayerInfo readPlayerInfo(Object target) {
            return readField(playerInfoField, target, PlayerInfo.class);
        }

        @Nullable Player readPlayer(Object target) {
            return readField(playerField, target, Player.class);
        }

        @Nullable UUID readUuid(Object target) {
            return readField(uuidField, target, UUID.class);
        }

        @Nullable ItemStack readItemStack(Object target) {
            return readField(itemStackField, target, ItemStack.class);
        }

        @Nullable Component readDisplayText(Object target) {
            return readField(displayTextField, target, Component.class);
        }

        private static <T> @Nullable T readField(@Nullable Field f, Object instance, Class<T> type) {
            if (f == null) {
                return null;
            }
            try {
                Object val = f.get(instance);
                return type.isInstance(val) ? type.cast(val) : null;
            } catch (IllegalAccessException | RuntimeException ignored) {
                return null;
            }
        }
    }

    /**
     * Lightweight sink {@link GuiGraphics} that intercepts upstream {@code extraDrawer} selection hint strings
     * without emitting any vertices to the screen. Lives in {@code client.gui} (never in {@code client.mixin}).
     */
    private static final class HintCaptureGuiGraphics extends GuiGraphics {
        @Nullable Component capturedText;
        int capturedColor = RailArt.CHAMPAGNE;

        HintCaptureGuiGraphics(Minecraft mc, MultiBufferSource.BufferSource bufferSource) {
            super(mc, bufferSource);
        }

        @Override
        public int drawString(Font font, Component text, int x, int y, int color, boolean dropShadow) {
            if (text != null && !text.getString().isBlank()) {
                this.capturedText = text;
                this.capturedColor = color;
            }
            return 0;
        }

        @Override
        public int drawString(Font font, @Nullable String text, int x, int y, int color, boolean dropShadow) {
            if (text != null && !text.isBlank()) {
                this.capturedText = Component.literal(text);
                this.capturedColor = color;
            }
            return 0;
        }

        @Override
        public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean dropShadow) {
            if (text != null && this.capturedText == null) {
                StringBuilder sb = new StringBuilder();
                text.accept((idx, style, codePoint) -> {
                    sb.appendCodePoint(codePoint);
                    return true;
                });
                if (!sb.isEmpty()) {
                    this.capturedText = Component.literal(sb.toString());
                    this.capturedColor = color;
                }
            }
            return 0;
        }

        @Override
        public void drawCenteredString(Font font, Component text, int x, int y, int color) {
            drawString(font, text, x, y, color, true);
        }

        @Override
        public void drawCenteredString(Font font, String text, int x, int y, int color) {
            drawString(font, text, x, y, color, true);
        }

        @Override
        public void drawCenteredString(Font font, FormattedCharSequence text, int x, int y, int color) {
            drawString(font, text, x, y, color, true);
        }
    }
}
