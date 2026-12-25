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
import io.wifi.starrailexpress.contract.client.PlayerSeat;
import io.wifi.starrailexpress.api.role.RoleSeats;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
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
import org.agmas.noellesroles.client.widget.VoodooPlayerWidget;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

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
    public static final int STRIP_HEIGHT = TicketShopLayout.PLAYER_STRIP_HEIGHT; // 50px unified seat rail + right search bay
    public static final int SEARCH_WELL_HEIGHT = 16;
    public static final int SEARCH_BAY_IDEAL_WIDTH = 104;
    public static final int SEARCH_BAY_MEDIUM_WIDTH = 92;
    public static final int SEARCH_BAY_COMPACT_WIDTH = 84;
    public static final int SEARCH_BAY_MIN_WIDTH = 68;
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
    private static final int MIN_OVERFLOW_STRIP_WIDTH = CARD_PITCH + (CARD_WIDTH / 2) + 2 * SCROLL_PAD_X; // 81px (1.5 seats)
    private static final int SIX_OVERFLOW_STRIP_WIDTH = 6 * CARD_PITCH + (CARD_WIDTH / 2) + 2 * SCROLL_PAD_X; // 271px (6.5 seats)
    private static final int MAX_OVERFLOW_STRIP_WIDTH = MAX_FULL_SLOTS * CARD_PITCH + (CARD_WIDTH / 2) + 2 * SCROLL_PAD_X; // 309px (7.5 seats)
    public static final long SNAP_IDLE_MS = 120L;
    public static final long NO_MATCH_SHAKE_MS = 220L;
    public static final long FOCUS_SWEEP_MS = 320L;
    public static final long FILTER_PULSE_MS = 220L;

    private static final float SCROLL_DAMP_RATE = 18.0f;
    private static final float HOVER_DAMP_RATE = 18.0f;
    private static final float CARD_GLIDE_RATE = 20.0f;

    // Palette homologous with TicketShopRenderer
    private static final int CASE_TOP = 0xF2111A30;
    private static final int CASE_BOTTOM = 0xF5090E1C;
    private static final int CASE_INNER_TRIM = 0x50D0A658;
    private static final int HEADER_TOP = 0xFF070C18;
    private static final int HEADER_BOT = 0xFF0B1325;
    private static final int WELL_TOP = 0x9004070E;
    private static final int WELL_BOT = 0xA6060B16;
    private static final int SEARCH_WELL_TOP = 0xCC050914;
    private static final int SEARCH_WELL_BOT = 0xD8080E1D;
    private static final int SEARCH_EMPTY_TOP = 0xCC1A0B10;
    private static final int SEARCH_EMPTY_BOT = 0xD612080C;
    private static final int SEARCH_BORDER_IDLE = 0x848A6A35;
    private static final int SEARCH_BORDER_EMPTY = 0xFFD96B6B;
    private static final int SEARCH_DANGER_TEXT = 0xFFE69D9D;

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
            int trackHeight,
            int searchBayWidth
    ) {
        public static final StripGeometry EMPTY = new StripGeometry(
                false, 0, 0, 0, 0,
                0, 0, 0, 0,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                0, 0, false, 0,
                0, 0, 0, 0,
                0
        );

        public int right() {
            return left + width;
        }

        public int combinedWidth() {
            return width + searchBayWidth;
        }

        public int combinedRight() {
            return left + width + searchBayWidth;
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

    /**
     * Pure-function geometry record for the fused right-hand brass search bay sharing the 50px seat rail row.
     */
    public record SearchTabGeometry(
            boolean visible,
            int tabLeft,
            int tabTop,
            int tabWidth,
            int tabHeight,
            int wellX,
            int wellY,
            int wellW,
            int wellH,
            int editX,
            int editY,
            int editW,
            int editH,
            int clearX,
            int clearY,
            int clearSize,
            int badgeLeft,
            int badgeRight,
            int hintY
    ) {
        public static final SearchTabGeometry EMPTY = new SearchTabGeometry(
                false, 0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0, 0,
                0, 0, 0
        );

        public int tabRight() { return tabLeft + tabWidth; }
        public int tabBottom() { return tabTop + tabHeight; }

        public boolean containsTab(double mx, double my) {
            return visible && mx >= tabLeft && mx < tabRight() && my >= tabTop && my < tabBottom();
        }

        public boolean containsWell(double mx, double my) {
            return visible && mx >= wellX && mx < wellX + wellW && my >= wellY && my < wellY + wellH;
        }

        public boolean containsClear(double mx, double my) {
            return visible && mx >= clearX && mx < clearX + clearSize && my >= clearY && my < clearY + clearSize;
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
        return solveGeometry(screenW, screenH, hotbarY, candidateCount, candidateCount, trayScale, 0);
    }

    static StripGeometry solveGeometry(int screenW, int screenH, int hotbarY, int candidateCount,
                                       float trayScale, int minLeft) {
        return solveGeometry(screenW, screenH, hotbarY, candidateCount, candidateCount, trayScale, minLeft);
    }

    /**
     * Anchors the outer leather case width (and fused right-hand search bay width) on {@code totalCandidateCount}
     * so live search filtering never shrinks or shifts the strip horizontally under the player's cursor, while
     * computing scroll range and centering from {@code visibleCandidateCount}.
     */
    static StripGeometry solveGeometry(int screenW, int screenH, int hotbarY,
                                       int totalCandidateCount, int visibleCandidateCount,
                                       float trayScale, int minLeft) {
        return solveGeometry(screenW, screenH, hotbarY, totalCandidateCount, visibleCandidateCount,
                trayScale, minLeft, true);
    }

    private record StripWidthPlan(int outerWidth, int viewportWidth, int maxFullSlots, int searchBayWidth) {}

    private static int resolveSearchBayWidth(int availableSpan, boolean includeSearchBay) {
        if (!includeSearchBay || availableSpan < MIN_OVERFLOW_STRIP_WIDTH + SEARCH_BAY_MIN_WIDTH) {
            return 0;
        }
        if (availableSpan >= MAX_OVERFLOW_STRIP_WIDTH + SEARCH_BAY_IDEAL_WIDTH) {
            return SEARCH_BAY_IDEAL_WIDTH;
        }
        if (availableSpan >= SIX_OVERFLOW_STRIP_WIDTH + SEARCH_BAY_MEDIUM_WIDTH) {
            return SEARCH_BAY_MEDIUM_WIDTH;
        }
        if (availableSpan >= MIN_OVERFLOW_STRIP_WIDTH + SEARCH_BAY_COMPACT_WIDTH) {
            return SEARCH_BAY_COMPACT_WIDTH;
        }
        return availableSpan - MIN_OVERFLOW_STRIP_WIDTH;
    }

    private static StripWidthPlan solveWidthsInSpan(int availableSpan, int anchorCount, boolean includeSearchBay) {
        int minStripWidth = CARD_WIDTH + 2 * SCROLL_PAD_X;
        int searchBayWidth = resolveSearchBayWidth(availableSpan, includeSearchBay);
        int maxStripOuterWidth = Math.max(minStripWidth, availableSpan - searchBayWidth);
        int overflowSlots = (maxStripOuterWidth - 2 * SCROLL_PAD_X - CARD_WIDTH / 2) / CARD_PITCH;
        int anchorSpan = anchorCount * CARD_PITCH - CARD_GAP;
        boolean anchorScrollable = anchorCount > MAX_FULL_SLOTS || anchorSpan + 2 * PAD_X > maxStripOuterWidth;
        int maxFullSlots = Mth.clamp(overflowSlots, 1, MAX_FULL_SLOTS);

        int outerWidth;
        int viewportWidth;
        if (anchorScrollable) {
            // N + 0.5 seat widths inside viewport, flanked by dedicated 12px arrow gutters outside scissor bounds
            int desiredViewportW = maxFullSlots * CARD_PITCH + (CARD_WIDTH / 2);
            outerWidth = Math.min(maxStripOuterWidth, desiredViewportW + 2 * SCROLL_PAD_X);
            viewportWidth = outerWidth - 2 * SCROLL_PAD_X;
        } else {
            maxFullSlots = Math.max(maxFullSlots, anchorCount);
            int minComfortableOuter = Math.min(maxStripOuterWidth, 164);
            outerWidth = Math.min(maxStripOuterWidth, Math.max(minComfortableOuter, anchorSpan + 2 * PAD_X));
            viewportWidth = Math.max(anchorSpan, outerWidth - 2 * PAD_X);
        }
        return new StripWidthPlan(outerWidth, viewportWidth, maxFullSlots, searchBayWidth);
    }

    private static StripGeometry solveGeometry(int screenW, int screenH, int hotbarY,
                                               int totalCandidateCount, int visibleCandidateCount,
                                               float trayScale, int minLeft, boolean includeSearchBay) {
        if (totalCandidateCount <= 0 || screenW < 140 || screenH < 100) {
            return StripGeometry.EMPTY;
        }
        int anchorCount = Math.max(1, totalCandidateCount);
        int visibleCount = Mth.clamp(visibleCandidateCount, 0, anchorCount);
        float cleanTrayScale = Math.max(0.65f, trayScale);
        int rawTop = hotbarY + TicketShopLayout.HOTBAR_HEIGHT + TicketShopLayout.HOTBAR_PLAYER_GAP;
        int maxTop = Math.max(hotbarY + TicketShopLayout.HOTBAR_HEIGHT + 2,
                screenH - TicketShopLayout.BOTTOM_MARGIN - STRIP_HEIGHT);
        int top = Math.min(rawTop, maxTop);

        int trayTopThreshold = screenH - Math.round(34.0f * cleanTrayScale);
        boolean sharesRowWithTray = (top + STRIP_HEIGHT) >= trayTopThreshold;
        int rightReserve = sharesRowWithTray ? Math.round(88.0f * cleanTrayScale) : 10;
        int safeRight = screenW - rightReserve;

        int defaultLeftReserve = screenW >= 360 ? 22 : 10;
        int leftFloor = Math.max(minLeft, defaultLeftReserve);
        int baseSpan = Math.max(0, safeRight - defaultLeftReserve);

        // Shift right as a unified [SeatRail | SearchBay] before narrowing seats or the search bay
        StripWidthPlan plan = solveWidthsInSpan(baseSpan, anchorCount, includeSearchBay);
        if (minLeft > defaultLeftReserve) {
            int narrowedSpan = Math.max(0, safeRight - minLeft);
            if (plan.outerWidth() + plan.searchBayWidth() > narrowedSpan) {
                plan = solveWidthsInSpan(narrowedSpan, anchorCount, includeSearchBay);
            }
        }

        int outerWidth = plan.outerWidth();
        int viewportWidth = plan.viewportWidth();
        int maxFullSlots = plan.maxFullSlots();
        int searchBayWidth = plan.searchBayWidth();
        int combinedWidth = outerWidth + searchBayWidth;

        int left = Math.min(safeRight - combinedWidth, Math.max(leftFloor, (screenW - combinedWidth) / 2));
        if (left < minLeft) {
            left = minLeft;
        }
        int vpLeft = left + (outerWidth - viewportWidth) / 2;
        int vpTop = top + HEADER_HEIGHT;
        int visibleSpan = visibleCount > 0 ? visibleCount * CARD_PITCH - CARD_GAP : 0;
        int maxScrollPx = Math.max(0, visibleSpan - viewportWidth);
        boolean scrollable = maxScrollPx > 0;

        int trackLeft = vpLeft + 3;
        int trackTop = top + STRIP_HEIGHT - 4;
        int trackWidth = Math.max(20, viewportWidth - 6);

        return new StripGeometry(
                true,
                left, top, outerWidth, STRIP_HEIGHT,
                vpLeft, vpTop, viewportWidth, CARD_HEIGHT,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                maxFullSlots, visibleCount, scrollable, maxScrollPx,
                trackLeft, trackTop, trackWidth, 2,
                searchBayWidth
        );
    }

    /**
     * Pure-function geometry solver for the fused right-hand brass search bay sharing the 50px seat rail row.
     * Width is reserved atomically by {@link #solveGeometry} so the combined console clears both the left
     * {@link AppleInventoryCrewDocket} and bottom-right {@link TicketMenuTray} stamp album without jumping on focus.
     */
    public static SearchTabGeometry solveSearchTabGeometry(
            StripGeometry geo,
            int screenW,
            int screenH,
            float trayScale
    ) {
        if (geo == null || !geo.visible() || geo.searchBayWidth() < SEARCH_BAY_MIN_WIDTH
                || screenW < 140 || screenH < 100) {
            return SearchTabGeometry.EMPTY;
        }
        int tabLeft = geo.right();
        int tabTop = geo.top();
        int tabWidth = geo.searchBayWidth();
        int tabHeight = geo.height();

        int padX = tabWidth < 80 ? 5 : 6;
        int wellH = Math.min(SEARCH_WELL_HEIGHT, Math.max(12, tabHeight - HEADER_HEIGHT - 18));
        int wellY = tabTop + HEADER_HEIGHT + 4;
        int wellX = tabLeft + padX;
        int wellW = Math.max(36, tabWidth - padX * 2);

        int clearSize = tabWidth < 76 ? 10 : 11;
        int clearX = wellX + wellW - clearSize - 1;
        int clearY = wellY + (wellH - clearSize) / 2;
        int editX = wellX + 14;
        int editY = wellY + Math.max(2, (wellH - 8) / 2);
        int editW = Math.max(16, clearX - editX - 1);
        int editH = 9;

        int badgeLeft = tabLeft + 5;
        int badgeRight = tabLeft + tabWidth - 5;
        int hintY = wellY + wellH + 1;

        return new SearchTabGeometry(
                true,
                tabLeft, tabTop, tabWidth, tabHeight,
                wellX, wellY, wellW, wellH,
                editX, editY, editW, editH,
                clearX, clearY, clearSize,
                badgeLeft, badgeRight, hintY
        );
    }

    public static boolean matchesSeatSearch(@Nullable String query, @Nullable String playerName) {
        return matchesSeatSearch(query, playerName, PinYinUtils::contains);
    }

    public static boolean matchesSeatSearch(
            @Nullable String query,
            @Nullable String playerName,
            @Nullable BiPredicate<String, String> pinyinMatcher
    ) {
        if (query == null || query.isBlank()) {
            return true;
        }
        if (playerName == null || playerName.isEmpty()) {
            return false;
        }
        String trimmed = query.trim();
        if (playerName.toLowerCase(Locale.ROOT).contains(trimmed.toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (pinyinMatcher != null) {
            try {
                return pinyinMatcher.test(trimmed, playerName);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static float stepDamped(float current, float target, float dtSeconds, float rate, boolean lightweight) {
        if (lightweight || Math.abs(target - current) < 0.004f) {
            return target;
        }
        float alpha = 1.0f - (float) Math.exp(-rate * Mth.clamp(dtSeconds, 0.001f, 0.08f));
        return Mth.lerp(alpha, current, target);
    }

    public static float computeNoMatchShakeOffsetX(long elapsedMs, boolean lightweight) {
        if (lightweight || elapsedMs < 0L || elapsedMs >= NO_MATCH_SHAKE_MS) {
            return 0.0f;
        }
        float u = elapsedMs / (float) NO_MATCH_SHAKE_MS;
        float envelope = (float) Math.pow(1.0f - u, 1.55f);
        return Mth.sin(u * Mth.PI * 3.5f) * 2.4f * envelope;
    }

    public static float computeFocusSweepProgress(long elapsedMs, boolean lightweight) {
        if (lightweight || elapsedMs < 0L || elapsedMs >= FOCUS_SWEEP_MS) {
            return -1.0f;
        }
        float u = elapsedMs / (float) FOCUS_SWEEP_MS;
        float inv = 1.0f - u;
        return 1.0f - inv * inv * inv;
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

    /** The widget opts into the strip. A field name alone cannot identify a target. */
    public static boolean isAdoptableTargetButton(@Nullable Button btn) {
        if (btn == null || isLegacyPaginationButton(btn)) {
            return false;
        }
        return btn instanceof PlayerSeat || isDirectKnownRoleWidget(btn)
                || InventoryShopLayoutAccess.getCustomSeatState(btn) != null;
    }

    private static boolean isDirectKnownRoleWidget(Button btn) {
        return RoleSeats.kind(btn) != PlayerSeat.Kind.UNKNOWN
                || btn instanceof LustCharmPlayerWidget
                || btn instanceof SlothSleepPlayerWidget
                || btn instanceof DollTailorPlayerWidget;
    }

    // ---- Instance State ----
    private final List<Button> adoptedWidgets = new ArrayList<>();
    private final List<Button> filteredWidgets = new ArrayList<>();
    private final List<SeatPresentation> filteredSeats = new ArrayList<>();
    private final Map<Button, Float> hoverProgress = new IdentityHashMap<>();
    private final Map<Button, Float> cardVisualX = new IdentityHashMap<>();
    private final Map<Button, Float> cardVisualAlpha = new IdentityHashMap<>();
    private final Set<Button> hiddenPaginationWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Button> hiddenAdoptedWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private StripGeometry geometry = StripGeometry.EMPTY;
    private SearchTabGeometry searchTab = SearchTabGeometry.EMPTY;
    private @Nullable InGameInventoryChoreography choreography;

    private @Nullable EditBox searchEditBox;
    private String searchQuery = "";
    private boolean suppressingSearchResponder;
    private boolean draggingSearchText;
    private boolean wasSearchFocused;
    private float searchFocusAnim;
    private float searchHoverAnim;
    private float clearAnim;
    private float clearHoverAnim;
    private float noMatchAnim;
    private float filterBadgeAnim;
    private long focusSweepStartMs = -1L;
    private long noMatchShakeStartMs = -1L;
    private long filterPulseStartMs = -1L;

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

    public void bindChoreography(@Nullable InGameInventoryChoreography choreography) {
        this.choreography = choreography;
    }

    public void onScreenInit() {
        adoptedWidgets.clear();
        filteredWidgets.clear();
        filteredSeats.clear();
        hiddenPaginationWidgets.clear();
        hiddenAdoptedWidgets.clear();
        hoverProgress.clear();
        cardVisualX.clear();
        cardVisualAlpha.clear();
        geometry = StripGeometry.EMPTY;
        searchTab = SearchTabGeometry.EMPTY;
        if (searchEditBox != null) {
            searchEditBox.setFocused(false);
            suppressingSearchResponder = true;
            try {
                searchEditBox.setValue("");
            } finally {
                suppressingSearchResponder = false;
            }
        }
        searchQuery = "";
        draggingSearchText = false;
        wasSearchFocused = false;
        searchFocusAnim = 0.0f;
        searchHoverAnim = 0.0f;
        clearAnim = 0.0f;
        clearHoverAnim = 0.0f;
        noMatchAnim = 0.0f;
        filterBadgeAnim = 0.0f;
        focusSweepStartMs = -1L;
        noMatchShakeStartMs = -1L;
        filterPulseStartMs = -1L;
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
        searchEditBox = null;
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
        filteredWidgets.clear();
        filteredSeats.clear();
        cardVisualX.clear();
        cardVisualAlpha.clear();
        blurSearch();
        geometry = StripGeometry.EMPTY;
        searchTab = SearchTabGeometry.EMPTY;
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
            filteredWidgets.clear();
            filteredSeats.clear();
            blurSearch();
            geometry = StripGeometry.EMPTY;
            searchTab = SearchTabGeometry.EMPTY;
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

        rebuildFilteredSeats(false);
        geometry = layout(screen, hotbarY, trayScale, 0);
        return hadRolePresence != hasRoleContent();
    }

    private void rebuildFilteredSeats(boolean userEdited) {
        filteredWidgets.clear();
        filteredSeats.clear();
        String trimmed = searchQuery == null ? "" : searchQuery.trim();
        boolean filtering = !trimmed.isEmpty();
        for (Button widget : adoptedWidgets) {
            SeatPresentation seat = inspectSeat(widget);
            if (!filtering || matchesSeatSearch(trimmed, seat.playerName())) {
                filteredWidgets.add(widget);
                filteredSeats.add(seat);
            }
        }
        if (adoptedWidgets.isEmpty()) {
            blurSearch();
        }
        if (userEdited) {
            long now = Util.getMillis();
            targetScrollX = 0.0f;
            if (ClientVisualPreferences.isLightweightInventory()) {
                scrollX = 0.0f;
            }
            lastScrollInputMs = -1L;
            focusedIndex = -1;
            filterPulseStartMs = now;
            if (filtering && filteredWidgets.isEmpty() && !adoptedWidgets.isEmpty()) {
                noMatchShakeStartMs = now;
            }
        }
    }

    private StripGeometry layout(Screen screen, int hotbarY, float trayScale, int minLeft) {
        int totalCount = adoptedWidgets.size();
        if (totalCount > 0) {
            return solveGeometry(screen.width, screen.height, hotbarY, totalCount, filteredWidgets.size(), trayScale, minLeft);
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
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();

        geometry = layout(screen, hotbarY, trayScale, 0);
        if (geometry.visible() && docket != null) {
            int minLeft = docket.stripAvoidMinLeft(geometry.top(), geometry.bottom());
            if (minLeft > geometry.left()) {
                geometry = layout(screen, hotbarY, trayScale, minLeft);
            }
        }

        searchTab = (geometry.visible() && hasSearchBar())
                ? solveSearchTabGeometry(geometry, screen.width, screen.height, trayScale)
                : SearchTabGeometry.EMPTY;
        if (searchTab.visible()) {
            ensureSearchEditBox();
        } else {
            blurSearch();
        }

        if (geometry.visible()) {
            int maxScroll = geometry.maxScrollPx();
            targetScrollX = Mth.clamp(targetScrollX, 0.0f, maxScroll);
            if (!draggingTrack && !draggingPan && lastScrollInputMs > 0L && now - lastScrollInputMs >= SNAP_IDLE_MS) {
                targetScrollX = computeSnapTarget(targetScrollX, maxScroll);
                lastScrollInputMs = -1L;
            }
            scrollX = stepDampedScroll(scrollX, targetScrollX, lastDt, lightweight);
            scrollX = Mth.clamp(scrollX, 0.0f, maxScroll);
        } else {
            scrollX = 0.0f;
            targetScrollX = 0.0f;
        }

        if (focusedIndex >= filteredWidgets.size()) {
            focusedIndex = filteredWidgets.isEmpty() ? -1 : filteredWidgets.size() - 1;
        }
    }

    private static StripGeometry solveEmptyHintGeometry(int screenW, int screenH, int hotbarY, float trayScale,
                                                        int minLeft) {
        StripGeometry base = solveGeometry(screenW, screenH, hotbarY, 4, 4, trayScale, minLeft, false);
        if (!base.visible()) {
            return StripGeometry.EMPTY;
        }
        return new StripGeometry(
                true,
                base.left(), base.top(), base.width(), STRIP_HEIGHT,
                base.viewportLeft(), base.viewportTop(), base.viewportWidth(), base.viewportHeight(),
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, CARD_PITCH,
                base.maxFullSlots(), 0, false, 0,
                base.trackLeft(), base.trackTop(), base.trackWidth(), 0,
                0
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

    public boolean hasSearchBar() {
        return !adoptedWidgets.isEmpty();
    }

    public boolean isSearchFocused() {
        return searchEditBox != null && searchEditBox.isFocused();
    }

    public void blurSearch() {
        if (searchEditBox != null) {
            searchEditBox.setFocused(false);
        }
        draggingSearchText = false;
    }

    public boolean focusSearch() {
        if (!geometry.visible() || !searchTab.visible() || !hasSearchBar()) {
            return false;
        }
        ensureSearchEditBox();
        if (searchEditBox == null) {
            return false;
        }
        searchEditBox.setFocused(true);
        focusSweepStartMs = Util.getMillis();
        return true;
    }

    public SearchTabGeometry searchTabGeometry() {
        return searchTab;
    }

    public boolean contains(double mouseX, double mouseY) {
        return geometry.contains(mouseX, mouseY)
                || (hasSearchBar() && searchTab.containsTab(mouseX, mouseY));
    }

    public Collection<Button> adoptedWidgets() {
        return adoptedWidgets;
    }

    private void ensureSearchEditBox() {
        if (!searchTab.visible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) {
            return;
        }
        if (searchEditBox == null) {
            searchEditBox = new EditBox(mc.font, searchTab.editX(), searchTab.editY(),
                    searchTab.editW(), searchTab.editH(), Component.empty());
            searchEditBox.setBordered(false);
            searchEditBox.setMaxLength(48);
            searchEditBox.setTextColor(RailArt.CHAMPAGNE);
            searchEditBox.setTextColorUneditable(RailArt.TEXT_MUTED);
            searchEditBox.setResponder(this::onSearchQueryChanged);
            if (!searchQuery.isEmpty()) {
                suppressingSearchResponder = true;
                try {
                    searchEditBox.setValue(searchQuery);
                } finally {
                    suppressingSearchResponder = false;
                }
            }
        } else {
            searchEditBox.setX(searchTab.editX());
            searchEditBox.setY(searchTab.editY());
            searchEditBox.setWidth(searchTab.editW());
            searchEditBox.setHeight(searchTab.editH());
        }
    }

    private void onSearchQueryChanged(String nextText) {
        if (suppressingSearchResponder) {
            return;
        }
        String sanitized = nextText == null ? "" : nextText;
        if (sanitized.equals(this.searchQuery)) {
            return;
        }
        this.searchQuery = sanitized;
        rebuildFilteredSeats(true);
    }

    private void clearSearchQuery(boolean keepFocus) {
        if (searchEditBox != null) {
            searchEditBox.setValue("");
            searchEditBox.setFocused(keepFocus);
        } else {
            onSearchQueryChanged("");
        }
        noMatchShakeStartMs = -1L;
    }

    // ==================== Rendering ====================

    public void renderStrip(GuiGraphics g, int mouseX, int mouseY) {
        if (!geometry.visible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();

        float stripAlpha = choreography != null ? choreography.playerStripAlpha() : 1.0f;
        if (stripAlpha <= 0.04f) {
            return;
        }
        float stripOffsetY = (lightweight || choreography == null) ? 0.0f : choreography.playerStripOffsetY();

        float x = geometry.left();
        float y = geometry.top();
        float w = geometry.width();
        float h = geometry.height();
        float vx = geometry.viewportLeft();
        float vy = geometry.viewportTop();
        float vw = geometry.viewportWidth();
        float vh = geometry.viewportHeight();
        boolean showSearchTab = hasSearchBar() && searchTab.visible();

        if (lastPointerX != Integer.MIN_VALUE && (mouseX != lastPointerX || mouseY != lastPointerY)) {
            focusedIndex = -1;
        }
        lastPointerX = mouseX;
        lastPointerY = mouseY;

        g.pose().pushPose();
        GuiGeo.pushAlpha(stripAlpha);
        try {
            if (Math.abs(stripOffsetY) > 0.01f) {
                g.pose().translate(0.0f, stripOffsetY, 0.0f);
            }

            GuiGeo geo = GuiGeo.begin(g);
            float totalW = showSearchTab ? (w + searchTab.tabWidth()) : w;
            float seamX = x + w;

            // 1. Unified three-layer soft drop shadow (seat rail + seamlessly fused right-hand search bay)
            if (!lightweight) {
                for (int i = 3; i >= 1; i--) {
                    float sp = i * 1.15f;
                    int sTop = RailArt.a(0xFF000000, 0.14f - i * 0.03f);
                    int sBot = RailArt.a(0xFF000000, 0.24f - i * 0.04f);
                    geo.convexV(RailArt.chamfer(x - sp * 0.45f, y + sp * 0.65f + 0.8f,
                                    totalW + sp * 0.9f, h + sp * 0.8f, 3.8f + i * 0.4f),
                            y + 1.0f, y + h + sp + 1.5f, sTop, sBot);
                }
            } else {
                geo.convexV(RailArt.chamfer(x + 1.0f, y + 1.5f, totalW, h, 3.5f),
                        y + 1.5f, y + h + 1.5f, 0x3E000000, 0x3E000000);
            }

            // 2. Unified Outer Midnight Morocco Leather Case
            geo.convexV(RailArt.chamfer(x, y, totalW, h, 3.5f), y, y + h, CASE_TOP, CASE_BOTTOM);

            // 3. Continuous Top 11.5px Nameplate Header Bar spanning Seat Rail + Right Search Bay
            float headH = HEADER_HEIGHT - 0.5f;
            geo.convexV(new float[]{
                    x + 3.5f, y,
                    x + totalW - 3.5f, y,
                    x + totalW, y + 3.5f,
                    x + totalW, y + headH,
                    x, y + headH,
                    x, y + 3.5f
            }, y, y + headH, HEADER_TOP, HEADER_BOT);
            if (!lightweight) {
                geo.line(x + 4.2f, y + 0.9f, x + totalW - 4.2f, y + 0.9f, 0.55f, 0x26FFFFFF);
            }
            geo.line(x + 4.0f, y + headH, x + totalW - 4.0f, y + headH, 0.65f, RailArt.a(RailArt.BRASS, 0.72f));

            // 4. Unified Double Brushed-Brass Border & Four Outer Corner Micro-Rivets
            geo.outline(RailArt.chamfer(x + 0.4f, y + 0.4f, totalW - 0.8f, h - 0.8f, 3.5f), 0.9f, RailArt.BRASS_DIM);
            if (!lightweight) {
                geo.outline(RailArt.chamfer(x + 1.7f, y + 1.7f, totalW - 3.4f, h - 3.4f, 2.6f), 0.55f, CASE_INNER_TRIM);
                float rInset = 3.8f;
                for (float rx : new float[]{x + rInset, x + totalW - rInset}) {
                    for (float ry : new float[]{y + rInset, y + h - rInset}) {
                        geo.disc(rx, ry, 0.95f, 0x88050811);
                        geo.disc(rx, ry, 0.62f, RailArt.a(RailArt.BRASS_LIGHT, 0.78f));
                    }
                }
            }

            // Vertical antique-brass mullion separating Seat Rail & Right Search Bay
            if (showSearchTab) {
                geo.line(seamX, y + 2.2f, seamX, y + headH - 0.6f, 0.55f, 0x488A6A35);
                geo.line(seamX, y + headH + 1.4f, seamX, y + h - 2.6f, 0.65f, 0x568A6A35);
                if (!lightweight) {
                    geo.diamond(seamX, y + headH, 1.45f, 1.45f, RailArt.a(RailArt.BRASS, 0.82f));
                }
            }

            // 5. Recessed Seat Rail Well (extends cleanly around the inner bottom scroll track without breaking outer trim)
            float wellX = x + 3.2f;
            float wellY = vy - 0.4f;
            float wellW = showSearchTab ? (w - 5.6f) : (w - 6.4f);
            float wellH = h - HEADER_HEIGHT - 1.6f;
            geo.convexV(RailArt.chamfer(wellX, wellY, wellW, wellH, 2.0f), wellY, wellY + wellH, WELL_TOP, WELL_BOT);
            geo.rectV(wellX + 1.5f, wellY, wellX + wellW - 1.5f, wellY + 1.6f, 0x5E000000, 0x00000000);
            geo.outline(RailArt.chamfer(wellX + 0.25f, wellY + 0.25f, wellW - 0.5f, wellH - 0.5f, 2.0f),
                    0.5f, 0x368A6A35);

            // 5b. Twin Recessed Right-Hand Search Bay Well
            if (showSearchTab) {
                float bayX = seamX + 2.4f;
                float bayW = searchTab.tabWidth() - 5.6f;
                geo.convexV(RailArt.chamfer(bayX, wellY, bayW, wellH, 2.0f), wellY, wellY + wellH, WELL_TOP, WELL_BOT);
                geo.rectV(bayX + 1.5f, wellY, bayX + bayW - 1.5f, wellY + 1.6f, 0x5E000000, 0x00000000);
                geo.outline(RailArt.chamfer(bayX + 0.25f, wellY + 0.25f, bayW - 0.5f, wellH - 0.5f, 2.0f),
                        0.5f, 0x368A6A35);
                float baseLineY = y + h - 3.1f;
                geo.line(bayX + 6.0f, baseLineY, bayX + bayW - 6.0f, baseLineY, 0.45f, 0x2E8A6A35);
                geo.diamond(bayX + bayW * 0.5f, baseLineY, 1.5f, 0.9f, 0x50D0A658);
            }

            // Subtle filter-change brass shimmer pulse along top rim of seat well
            long nowMs = Util.getMillis();
            if (!lightweight && filterPulseStartMs > 0L) {
                long fElapsed = nowMs - filterPulseStartMs;
                if (fElapsed >= 0L && fElapsed < FILTER_PULSE_MS) {
                    float u = fElapsed / (float) FILTER_PULSE_MS;
                    float glow = Mth.sin(u * Mth.PI);
                    int shimmer = RailArt.a(RailArt.BRASS_LIGHT, 0.34f * glow);
                    float midWell = wellX + wellW * 0.5f;
                    geo.rectH(wellX + 3.0f, wellY + 0.5f, midWell, wellY + 1.5f, 0x00F4D894, shimmer);
                    geo.rectH(midWell, wellY + 0.5f, wellX + wellW - 3.0f, wellY + 1.5f, shimmer, 0x00F4D894);
                }
            }

            // Subtle Art Deco brass guide-rail filigree inside empty flanking pockets when candidateCount is small
            if (!geometry.scrollable() && !filteredWidgets.isEmpty() && !lightweight) {
                float firstCardX = geometry.cardScreenX(0, 0);
                float lastCardRight = geometry.cardScreenX(filteredWidgets.size() - 1, 0) + CARD_WIDTH;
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

            // 7. Top Bar Prompt & Right Seat Range / Match Counter (crisp integer-pixel aligned)
            if (stripAlpha >= 0.12f) {
                renderHeaderTexts(g, font, x, y, w, stripAlpha);
            }

            // 7b. Fused Right-Hand Brass Search Bay Header, Input Well & Status Row
            if (showSearchTab) {
                renderSearchTabContent(g, font, mouseX, mouseY, nowMs, stripAlpha, stripOffsetY, lightweight);
            }

            // 8. Empty-state prompt inside well when adoptedWidgets == 0 OR search has 0 matches
            if (adoptedWidgets.isEmpty()) {
                if (activeHint != null && stripAlpha >= 0.12f) {
                    float emptyScale = TicketArt.crispFor(activeHint.getString(), 0.78f);
                    Component fittedHint = TicketArt.fit(font, activeHint, Math.max(24.0f, (vw - 8.0f) / emptyScale));
                    TicketArt.drawCentered(g, font, fittedHint,
                            TicketArt.snap(x + w * 0.5f),
                            TicketArt.snap(vy + (vh - font.lineHeight * emptyScale) * 0.5f),
                            emptyScale, RailArt.a(brightenHintInk(activeHintColor), stripAlpha));
                }
                RenderSystem.enableDepthTest();
                return;
            }
            if (filteredWidgets.isEmpty()) {
                if (stripAlpha >= 0.12f) {
                    Component emptyTitle = Component.translatable("inventory.habitrain_core.player_strip.search_empty");
                    Component emptySub = Component.translatable("inventory.habitrain_core.player_strip.search_empty_hint");
                    float titleScale = TicketArt.crispFor(emptyTitle.getString(), 0.78f);
                    float subScale = TicketArt.crispFor(emptySub.getString(), 0.68f);
                    float centerX = x + w * 0.5f;
                    boolean twoLine = w >= 128;
                    int titleCol = RailArt.a(SEARCH_DANGER_TEXT, stripAlpha);
                    int subCol = RailArt.a(RailArt.TEXT_MUTED, stripAlpha);
                    if (twoLine) {
                        TicketArt.drawCentered(g, font, TicketArt.fit(font, emptyTitle, (vw - 12.0f) / titleScale),
                                TicketArt.snap(centerX), TicketArt.snap(vy + 7.5f), titleScale, titleCol);
                        TicketArt.drawCentered(g, font, TicketArt.fit(font, emptySub, (vw - 12.0f) / subScale),
                                TicketArt.snap(centerX), TicketArt.snap(vy + 19.5f), subScale, subCol);
                    } else {
                        TicketArt.drawCentered(g, font, TicketArt.fit(font, emptyTitle, (vw - 8.0f) / titleScale),
                                TicketArt.snap(centerX),
                                TicketArt.snap(vy + (vh - font.lineHeight * titleScale) * 0.5f),
                                titleScale, titleCol);
                    }
                }
                RenderSystem.enableDepthTest();
                return;
            }

            // 9. Scissored 34x34 Brass Crew Seat Plaques (disjoint from left/right 12px chevron gutters)
            int roundedScroll = Math.round(scrollX);
            int scOffsetY = Math.round(stripOffsetY);
            int scLeft = geometry.viewportLeft();
            int scTop = geometry.viewportTop() - 1 + scOffsetY;
            int scRight = geometry.viewportRight();
            int scBot = geometry.viewportBottom() + scOffsetY;

            boolean overArrowGutter = geometry.scrollable() && geometry.maxScrollPx() > 0
                    && ((scrollX > 1.0f && isOverLeftArrow(mouseX, mouseY))
                    || (scrollX < geometry.maxScrollPx() - 1.0f && isOverRightArrow(mouseX, mouseY)));
            boolean pointerInViewport = !pointerBlocked && !overArrowGutter && geometry.containsInViewport(mouseX, mouseY);
            float pulse = lightweight ? 0.5f : (0.5f + 0.5f * Mth.sin(nowMs * 0.0055f));
            boolean soleSearchMatch = !searchQuery.trim().isEmpty() && filteredWidgets.size() == 1;

            g.enableScissor(scLeft, scTop, scRight, scBot);
            try {
                for (int i = 0; i < filteredWidgets.size(); i++) {
                    // Interpolate in unscrolled content-space so normal wheel/drag scrolling has zero double damping
                    float targetContentX = geometry.cardScreenX(i, 0) - geometry.viewportLeft();
                    Button widget = filteredWidgets.get(i);
                    float prevContentX = cardVisualX.getOrDefault(widget, targetContentX);
                    float visContentX = (lightweight || Math.abs(targetContentX - prevContentX) < 0.25f)
                            ? targetContentX
                            : stepDamped(prevContentX, targetContentX, lastDt, CARD_GLIDE_RATE, false);
                    cardVisualX.put(widget, visContentX);

                    float prevAlpha = cardVisualAlpha.getOrDefault(widget, lightweight ? 1.0f : 0.28f);
                    float visAlpha = stepDamped(prevAlpha, 1.0f, lastDt, 18.0f, lightweight);
                    cardVisualAlpha.put(widget, visAlpha);

                    int drawX = Math.round(geometry.viewportLeft() + visContentX - roundedScroll);
                    if (drawX + CARD_WIDTH <= scLeft || drawX >= scRight) {
                        continue;
                    }
                    SeatPresentation seat = i < filteredSeats.size() ? filteredSeats.get(i) : inspectSeat(widget);

                    boolean cardHovered = pointerInViewport
                            && mouseX >= Math.max(scLeft, drawX)
                            && mouseX < Math.min(scRight, drawX + CARD_WIDTH)
                            && mouseY >= vy - 1 && mouseY < vy + CARD_HEIGHT;
                    boolean cardFocused = (i == focusedIndex);
                    boolean highlighted = cardHovered || cardFocused || soleSearchMatch;

                    if (cardHovered) {
                        this.hoveredIndex = i;
                        this.hoveredSeat = seat;
                    } else if (cardFocused && this.hoveredSeat == null) {
                        this.hoveredIndex = i;
                        this.hoveredSeat = seat;
                    }

                    float prevH = hoverProgress.getOrDefault(widget, 0.0f);
                    float targetH = (cardHovered || cardFocused) ? 1.0f : (soleSearchMatch ? 0.55f : 0.0f);
                    float hoverT = (lightweight || Math.abs(targetH - prevH) < 0.01f)
                            ? targetH
                            : Mth.lerp(1.0f - (float) Math.exp(-HOVER_DAMP_RATE * lastDt), prevH, targetH);
                    hoverProgress.put(widget, hoverT);

                    float enterSlideY = lightweight ? 0.0f : (1.0f - visAlpha) * 2.5f;
                    float combinedAlpha = stripAlpha * visAlpha;
                    GuiGeo.pushAlpha(visAlpha);
                    try {
                        renderSinglePlaque(g, font, drawX, vy + enterSlideY, hoverT, pulse,
                                lightweight, highlighted, soleSearchMatch, combinedAlpha, widget, seat);
                    } finally {
                        GuiGeo.popAlpha();
                    }
                }
                g.flush();
            } finally {
                g.disableScissor();
            }

            // 10. 14px Midnight Edge Gradient Masks & Clickable Micro-Brass Chevrons ‹ / ›
            if (geometry.scrollable() && geometry.maxScrollPx() > 0) {
                renderScrollEdgeMasksAndChevrons(g, mouseX, mouseY, pulse, lightweight);
            }
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
            RenderSystem.enableDepthTest();
        }
    }

    private void renderSearchTabContent(
            GuiGraphics g,
            Font font,
            int mouseX,
            int mouseY,
            long nowMs,
            float stripAlpha,
            float stripOffsetY,
            boolean lightweight
    ) {
        boolean focused = isSearchFocused();
        if (focused && !wasSearchFocused) {
            focusSweepStartMs = nowMs;
        }
        wasSearchFocused = focused;

        boolean hasQuery = !searchQuery.isEmpty();
        boolean hasTrimmed = !searchQuery.trim().isEmpty();
        boolean noMatch = hasTrimmed && filteredWidgets.isEmpty() && !adoptedWidgets.isEmpty();
        boolean soleSearchMatch = hasTrimmed && filteredWidgets.size() == 1;
        boolean hoveredBay = !pointerBlocked && searchTab.containsTab(mouseX, mouseY);
        boolean hoveredWell = !pointerBlocked && searchTab.containsWell(mouseX, mouseY);
        boolean hoveredClear = !pointerBlocked && hasQuery && searchTab.containsClear(mouseX, mouseY);

        searchFocusAnim = stepDamped(searchFocusAnim, focused ? 1.0f : 0.0f, lastDt, 18.0f, lightweight);
        searchHoverAnim = stepDamped(searchHoverAnim, ((hoveredWell || hoveredBay) && !focused) ? 1.0f : 0.0f,
                lastDt, 18.0f, lightweight);
        clearAnim = stepDamped(clearAnim, hasQuery ? 1.0f : 0.0f, lastDt, 20.0f, lightweight);
        clearHoverAnim = stepDamped(clearHoverAnim, hoveredClear ? 1.0f : 0.0f, lastDt, 20.0f, lightweight);
        noMatchAnim = stepDamped(noMatchAnim, noMatch ? 1.0f : 0.0f, lastDt, 18.0f, lightweight);
        filterBadgeAnim = stepDamped(filterBadgeAnim, hasTrimmed ? 1.0f : 0.0f, lastDt, 18.0f, lightweight);

        float shakeX = noMatchShakeStartMs > 0L
                ? computeNoMatchShakeOffsetX(nowMs - noMatchShakeStartMs, lightweight)
                : 0.0f;

        float wx = searchTab.wellX() + shakeX;
        float wy = searchTab.wellY();
        float ww = searchTab.wellW();
        float wh = searchTab.wellH();

        float highlightT = Math.max(searchFocusAnim, searchHoverAnim * 0.42f);
        int bgTop = GuiGeo.lerpColor(SEARCH_WELL_TOP, SEARCH_EMPTY_TOP, noMatchAnim);
        int bgBot = GuiGeo.lerpColor(SEARCH_WELL_BOT, SEARCH_EMPTY_BOT, noMatchAnim);
        int baseRim = GuiGeo.lerpColor(SEARCH_BORDER_IDLE, RailArt.BRASS_LIGHT, highlightT);
        int rimCol = GuiGeo.lerpColor(baseRim, SEARCH_BORDER_EMPTY, noMatchAnim);

        GuiGeo geo = GuiGeo.begin(g);
        // Subtle outer warm halo on focus
        if (!lightweight && searchFocusAnim > 0.03f) {
            int halo = RailArt.a(noMatch ? SEARCH_BORDER_EMPTY : RailArt.BRASS_LIGHT, 0.22f * searchFocusAnim);
            geo.outline(RailArt.chamfer(wx - 0.9f, wy - 0.9f, ww + 1.8f, wh + 1.8f, 2.5f), 0.95f, halo);
        }
        // Recessed velvet input slot
        geo.convexV(RailArt.chamfer(wx, wy, ww, wh, 2.1f), wy, wy + wh, bgTop, bgBot);
        geo.rectV(wx + 1.8f, wy + 0.6f, wx + ww - 1.8f, wy + 2.2f, 0x58000000, 0x00000000);

        // Diagonal gilt focus sweep animation across well
        float sweepU = focusSweepStartMs > 0L ? computeFocusSweepProgress(nowMs - focusSweepStartMs, lightweight) : -1.0f;
        if (sweepU >= 0.0f && sweepU < 1.0f) {
            float bandW = 18.0f;
            float cx = wx - bandW + (ww + bandW * 2.0f) * sweepU;
            float x0T = Mth.clamp(cx - bandW * 0.5f + 4.5f, wx + 1.2f, wx + ww - 1.2f);
            float x1T = Mth.clamp(cx + bandW * 0.5f + 4.5f, wx + 1.2f, wx + ww - 1.2f);
            float x0B = Mth.clamp(cx - bandW * 0.5f - 4.5f, wx + 1.2f, wx + ww - 1.2f);
            float x1B = Mth.clamp(cx + bandW * 0.5f - 4.5f, wx + 1.2f, wx + ww - 1.2f);
            if (x1T > x0T && x1B > x0B) {
                int sheen = RailArt.a(RailArt.BRASS_LIGHT, 0.16f * Mth.sin(sweepU * Mth.PI));
                geo.quad(x0T, wy + 0.9f, sheen, x1T, wy + 0.9f, sheen,
                        x1B, wy + wh - 0.9f, sheen, x0B, wy + wh - 0.9f, sheen);
            }
        }

        geo.outline(RailArt.chamfer(wx + 0.25f, wy + 0.25f, ww - 0.5f, wh - 0.5f, 2.1f),
                focused ? 0.95f : 0.72f, rimCol);

        // Geometric vector magnifying glass on the left inside well
        float gx = wx + 6.5f;
        float gy = wy + wh * 0.5f - 0.6f;
        int iconCol = GuiGeo.lerpColor(
                GuiGeo.lerpColor(RailArt.BRASS_DIM, RailArt.BRASS_LIGHT, highlightT),
                SEARCH_BORDER_EMPTY,
                noMatchAnim);
        geo.ring(gx, gy, 1.75f, 2.55f, iconCol);
        geo.line(gx + 1.65f, gy + 1.65f, gx + 3.45f, gy + 3.45f, 0.95f, iconCol);

        // Animated clear 'x' button inside right edge of well
        if (clearAnim > 0.03f) {
            float ccx = searchTab.clearX() + shakeX + searchTab.clearSize() * 0.5f;
            float ccy = searchTab.clearY() + searchTab.clearSize() * 0.5f;
            if (clearHoverAnim > 0.03f) {
                int pillBg = RailArt.a(0xFF4A2028, 0.58f * clearAnim * clearHoverAnim);
                geo.convexV(RailArt.chamfer(searchTab.clearX() + shakeX + 0.8f, searchTab.clearY() + 0.8f,
                                searchTab.clearSize() - 1.6f, searchTab.clearSize() - 1.6f, 1.5f),
                        searchTab.clearY(), searchTab.clearY() + searchTab.clearSize(), pillBg, pillBg);
            }
            float r = 1.4f + 0.65f * clearAnim;
            int xCol = RailArt.a(GuiGeo.lerpColor(RailArt.TEXT_MUTED, SEARCH_DANGER_TEXT, clearHoverAnim),
                    0.92f * clearAnim);
            geo.line(ccx - r, ccy - r, ccx + r, ccy + r, 0.95f, xCol);
            geo.line(ccx + r, ccy - r, ccx - r, ccy + r, 0.95f, xCol);
        }
        geo.end();

        // Top nameplate bar inside the right-hand search bay: title (left) + live match counter (right)
        if (stripAlpha >= 0.12f) {
            float headMidY = searchTab.tabTop() + (HEADER_HEIGHT - 0.5f) * 0.5f;
            String badgeText = filteredWidgets.size() + "/" + adoptedWidgets.size();
            float badgeScale = TicketArt.crispAscii(0.75f);
            float badgeW = font.width(badgeText) * badgeScale;
            float availHeaderW = searchTab.badgeRight() - searchTab.badgeLeft();
            if (badgeW > availHeaderW) {
                badgeScale = TicketArt.crispAscii(0.65f);
                badgeW = font.width(badgeText) * badgeScale;
            }
            float badgeX = searchTab.badgeRight() - badgeW;
            int counterTint = GuiGeo.lerpColor(RailArt.TEXT_MUTED, RailArt.BRASS_LIGHT,
                    Math.max(filterBadgeAnim, highlightT * 0.55f));
            int badgeCol = RailArt.a(noMatch ? SEARCH_DANGER_TEXT : counterTint,
                    stripAlpha * (hasTrimmed ? 0.96f : 0.82f));
            if (((badgeCol >>> 24) & 0xFF) >= 8) {
                TicketArt.drawScaled(g, font, Component.literal(badgeText),
                        TicketArt.snap(badgeX),
                        TicketArt.snap(searchTab.tabTop() + (HEADER_HEIGHT - 0.5f - font.lineHeight * badgeScale) * 0.5f + 0.5f),
                        badgeScale, badgeCol);
            }

            Component titleComp = Component.translatable("inventory.habitrain_core.player_strip.search_title");
            String titleStr = titleComp.getString();
            float titleScale = TicketArt.crispFor(titleStr, 0.75f);
            float titleW = font.width(titleStr) * titleScale;
            float titleStartX = searchTab.badgeLeft() + 5.0f;
            if (titleStartX + titleW + 4.0f <= badgeX) {
                int pipCol = GuiGeo.lerpColor(RailArt.BRASS_DIM, RailArt.BRASS_LIGHT, Math.max(filterBadgeAnim, highlightT));
                GuiGeo pip = GuiGeo.begin(g);
                pip.diamond(searchTab.badgeLeft() + 1.5f, headMidY, 1.5f, 1.5f, noMatch ? SEARCH_BORDER_EMPTY : pipCol);
                pip.end();
                int titleCol = RailArt.a(GuiGeo.lerpColor(RailArt.CHAMPAGNE, RailArt.BRASS_LIGHT, highlightT * 0.5f),
                        stripAlpha * 0.92f);
                if (((titleCol >>> 24) & 0xFF) >= 8) {
                    TicketArt.drawScaled(g, font, titleComp,
                            TicketArt.snap(titleStartX),
                            TicketArt.snap(searchTab.tabTop() + (HEADER_HEIGHT - 0.5f - font.lineHeight * titleScale) * 0.5f + 0.5f),
                            titleScale, titleCol);
                }
            }
        }

        // Placeholder text & EditBox rendering (guarded by stripAlpha so enter/exit fades never flash opaque text)
        if (searchEditBox != null && stripAlpha >= 0.45f) {
            int editDrawX = Math.round(searchTab.editX() + shakeX);
            int editDrawY = searchTab.editY();
            searchEditBox.setX(editDrawX);
            searchEditBox.setY(editDrawY);
            searchEditBox.setWidth(searchTab.editW());
            searchEditBox.setHeight(searchTab.editH());
            searchEditBox.setTextColor(noMatch ? SEARCH_DANGER_TEXT : RailArt.CHAMPAGNE);

            if (searchQuery.isEmpty()) {
                boolean showSlashCue = !focused && searchTab.editW() >= 36;
                float slashReserve = showSlashCue ? 11.0f : 0.0f;
                Component phComp = Component.translatable("inventory.habitrain_core.player_strip.search_placeholder");
                String phRaw = phComp.getString();
                float phScale = TicketArt.crispFor(phRaw, 0.78f);
                int hintOffset = focused ? 3 : 0;
                float availW = Math.max(10.0f, (wx + ww - 3.0f - slashReserve) - (editDrawX + hintOffset));
                Component fittedPh = TicketArt.fit(font, phComp, availW / phScale);
                int phColor = focused ? 0x6A7E8AA4 : 0xB8919BB3;
                TicketArt.drawScaled(g, font, fittedPh,
                        TicketArt.snap(editDrawX + hintOffset),
                        TicketArt.snap(wy + (wh - font.lineHeight * phScale) * 0.5f + 0.5f),
                        phScale, phColor);

                // Subtle [/] keycap cue on the right inside the idle well when unfocused & roomy
                if (showSlashCue) {
                    String slashCue = "/";
                    float cueScale = TicketArt.crispAscii(0.75f);
                    int cueW = Math.round(font.width(slashCue) * cueScale);
                    float capW = cueW + 5.0f;
                    float capH = 9.0f;
                    float capX = wx + ww - capW - 2.5f;
                    float capY = wy + (wh - capH) * 0.5f;
                    GuiGeo cueGeo = GuiGeo.begin(g);
                    cueGeo.convexV(RailArt.chamfer(capX, capY, capW, capH, 1.2f), capY, capY + capH,
                            0x66162038, 0x770E1628);
                    cueGeo.outline(RailArt.chamfer(capX, capY, capW, capH, 1.2f), 0.55f,
                            RailArt.a(RailArt.BRASS_DIM, 0.55f + 0.30f * searchHoverAnim));
                    cueGeo.end();
                    TicketArt.drawCentered(g, font, Component.literal(slashCue),
                            TicketArt.snap(capX + capW * 0.5f),
                            TicketArt.snap(capY + (capH - 7.0f * cueScale) * 0.5f),
                            cueScale, GuiGeo.lerpColor(RailArt.TEXT_MUTED, RailArt.BRASS_LIGHT, searchHoverAnim));
                }
            }

            // Render EditBox at shifted pose (subtracting stripOffsetY from EditBox coordinates is handled by pose translate!)
            searchEditBox.render(g, mouseX, Math.round(mouseY - stripOffsetY), 0.0f);
        }

        // Lower contextual micro-status hint inside the recessed right-hand bay
        if (stripAlpha >= 0.35f) {
            Component statusComp;
            int statusBaseCol;
            if (noMatch) {
                statusComp = Component.translatable("inventory.habitrain_core.player_strip.search_status_empty");
                statusBaseCol = SEARCH_DANGER_TEXT;
            } else if (soleSearchMatch) {
                statusComp = Component.translatable("inventory.habitrain_core.player_strip.search_status_enter");
                statusBaseCol = RailArt.BRASS_LIGHT;
            } else if (focused || hasTrimmed) {
                statusComp = Component.translatable("inventory.habitrain_core.player_strip.search_status_active");
                statusBaseCol = RailArt.TEXT_MUTED;
            } else {
                statusComp = Component.translatable("inventory.habitrain_core.player_strip.search_status_idle");
                statusBaseCol = GuiGeo.lerpColor(0xFF838EA6, RailArt.BRASS_LIGHT, searchHoverAnim * 0.55f);
            }
            float statusScale = TicketArt.crispFor(statusComp.getString(), 0.68f);
            float maxStatusW = Math.max(24.0f, searchTab.tabWidth() - 12.0f);
            Component fittedStatus = TicketArt.fit(font, statusComp, maxStatusW / statusScale);
            int statusCol = RailArt.a(statusBaseCol, stripAlpha * (noMatch || soleSearchMatch ? 0.94f : 0.78f));
            if (((statusCol >>> 24) & 0xFF) >= 8) {
                float hintTop = searchTab.hintY();
                float hintBot = searchTab.tabBottom() - 4.0f;
                float statusY = hintTop + Math.max(0.0f, (hintBot - hintTop - font.lineHeight * statusScale) * 0.5f);
                TicketArt.drawCentered(g, font, fittedStatus,
                        TicketArt.snap(searchTab.tabLeft() + searchTab.tabWidth() * 0.5f),
                        TicketArt.snap(statusY),
                        statusScale, statusCol);
            }
        }
    }

    private void renderHeaderTexts(GuiGraphics g, Font font, float x, float y, float w, float stripAlpha) {
        String counterStr = buildSeatCounterString();
        float counterScale = TicketArt.crispFor(counterStr, 0.78f);
        float counterW = counterStr.isEmpty() ? 0.0f : font.width(counterStr) * counterScale;
        if (!counterStr.isEmpty()) {
            boolean noMatch = !searchQuery.trim().isEmpty() && filteredWidgets.isEmpty() && !adoptedWidgets.isEmpty();
            int counterColor = RailArt.a(noMatch ? SEARCH_DANGER_TEXT : RailArt.BRASS_LIGHT, 0.90f * stripAlpha);
            if (((counterColor >>> 24) & 0xFF) >= 8) {
                TicketArt.drawScaled(g, font, Component.literal(counterStr),
                        TicketArt.snap(x + w - 6.0f - counterW),
                        TicketArt.snap(y + (HEADER_HEIGHT - 0.5f - font.lineHeight * counterScale) * 0.5f + 0.5f),
                        counterScale, counterColor);
            }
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
            int promptInk = RailArt.a(activeHint != null ? brightenHintInk(activeHintColor) : RailArt.CHAMPAGNE, stripAlpha);
            int pipColor = activeHint != null ? GuiGeo.lerpColor(brightenHintInk(activeHintColor), RailArt.BRASS, 0.35f) : RailArt.BRASS;
            // Small brass diamond pip + crisp prompt
            GuiGeo pip = GuiGeo.begin(g);
            pip.diamond(x + 7.5f, y + 5.8f, 1.9f, 1.9f, pipColor);
            pip.end();

            if (((promptInk >>> 24) & 0xFF) >= 8) {
                TicketArt.drawScaled(g, font, Component.literal(shown),
                        TicketArt.snap(x + 12.0f),
                        TicketArt.snap(y + (HEADER_HEIGHT - 0.5f - font.lineHeight * promptScale) * 0.5f + 0.5f),
                        promptScale, promptInk);
            }
        }
    }

    private String buildSeatCounterString() {
        int total = adoptedWidgets.size();
        if (total <= 0) {
            return "";
        }
        int visible = filteredWidgets.size();
        if (!searchQuery.trim().isEmpty()) {
            return Component.translatable("inventory.habitrain_core.player_strip.search_match_count",
                    visible, total).getString();
        }
        if (!geometry.scrollable() || geometry.maxScrollPx() <= 0) {
            return Component.translatable("inventory.habitrain_core.player_strip.seat_count", visible).getString();
        }
        int first = Mth.clamp((Math.round(scrollX) + CARD_WIDTH / 3) / CARD_PITCH + 1, 1, visible);
        int last = Mth.clamp((Math.round(scrollX) + geometry.viewportWidth() - CARD_WIDTH / 3) / CARD_PITCH + 1,
                first, visible);
        return first + "-" + last + "/" + visible;
    }

    private @Nullable Component resolveHeaderPrompt() {
        if (activeHint != null) {
            return activeHint;
        }
        if (adoptedWidgets.isEmpty()) {
            return null;
        }
        Button sample = adoptedWidgets.getFirst();
        var prompt = RoleSeats.kind(sample);
        if (prompt == PlayerSeat.Kind.DEATH_REASON) {
            return Component.translatable("inventory.habitrain_core.player_strip.select_death_reason");
        }
        if (prompt == PlayerSeat.Kind.EXECUTION_TARGET) {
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
            boolean soleSearchMatch,
            float plaqueAlpha,
            Button widget,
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

            // Outer chamfered plaque outline (+ breathing inner line when marked/selected/sole search match)
            float thick = (highlighted || seat.badgeKind() == SeatBadgeKind.MARKED
                    || seat.badgeKind() == SeatBadgeKind.SELECTED) ? 1.05f : 0.65f;
            int finalBorderCol = soleSearchMatch
                    ? GuiGeo.lerpColor(borderCol, RailArt.CHAMPAGNE, 0.45f + 0.45f * pulse)
                    : borderCol;
            geo.outline(RailArt.chamfer(0.35f, 0.35f, w - 0.7f, h - 0.7f, 2.2f), thick, finalBorderCol);
            if (seat.badgeKind() == SeatBadgeKind.MARKED || seat.badgeKind() == SeatBadgeKind.SELECTED || soleSearchMatch) {
                geo.outline(RailArt.chamfer(1.4f, 1.4f, w - 2.8f, h - 2.8f, 1.5f),
                        0.45f, RailArt.a(finalBorderCol, soleSearchMatch ? (0.40f + 0.30f * pulse) : 0.48f));
            }

            geo.end();

            // Crisp 16x16 face portrait or death-reason item centered inside the 18x18 bezel
            int iconX = Math.round((w - 16.0f) * 0.5f);
            int iconY = 3;
            if (hasIcon) {
                if (plaqueAlpha >= 0.25f) {
                    g.renderItem(seat.iconStack(), iconX, iconY);
                }
            } else if (seat.skinTexture() != null) {
                float bright = (seat.badgeKind() == SeatBadgeKind.DEAD) ? 0.38f : (seat.dimmed() ? 0.48f : 1.0f);
                boolean tinted = bright < 0.99f || plaqueAlpha < 0.99f;
                if (tinted) {
                    RenderSystem.enableBlend();
                    g.setColor(bright, bright, bright, plaqueAlpha);
                }
                PlayerFaceRenderer.draw(g, seat.skinTexture(), iconX, iconY, 16);
                if (tinted) {
                    g.setColor(1.0f, 1.0f, 1.0f, 1.0f);
                }
            }
            if (widget instanceof TicketRolePanels.PanelPlayerWidget panelWidget && plaqueAlpha >= 0.25f) {
                panelWidget.renderBadge(g, iconX, iconY, 16);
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
                int finalLowerInk = RailArt.a(lowerInk, plaqueAlpha);
                if (((finalLowerInk >>> 24) & 0xFF) >= 8) {
                    TicketArt.drawCentered(g, font, renderedLabel,
                            TicketArt.snap(w * 0.5f), TicketArt.snap(ty), tagScale, finalLowerInk);
                }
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
                || hoveredIndex >= filteredWidgets.size() || hoveredSeat == null) {
            return;
        }
        float stripAlpha = choreography != null ? choreography.playerStripAlpha() : 1.0f;
        if (stripAlpha < 0.85f) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        int roundedScroll = Math.round(scrollX);
        Button hoveredWidget = filteredWidgets.get(hoveredIndex);
        int cardX = Math.round(geometry.viewportLeft()
                + cardVisualX.getOrDefault(hoveredWidget,
                (float) (geometry.cardScreenX(hoveredIndex, 0) - geometry.viewportLeft()))
                - roundedScroll);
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

        // Keep below-strip hover nametags clear of the bottom-right stamp album
        float trayScale = resolveTrayScale(g.guiWidth(), g.guiHeight());
        float stampAlbumLeft = g.guiWidth() - Math.round(86.0f * trayScale);
        float stampAlbumTop = g.guiHeight() - Math.round(28.0f * trayScale);
        if (anchorBelow && tagY + tagH > stampAlbumTop - 2.0f && tagX + tagW > stampAlbumLeft - 2.0f) {
            tagX = Math.max(6.0f, stampAlbumLeft - tagW - 3.0f);
        }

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
        if (!geometry.visible() || pointerBlocked) {
            return false;
        }
        // 0. Fused right-hand brass search bay (clear 'x' or recessed search well)
        if (hasSearchBar() && searchTab.visible() && searchTab.containsTab(mouseX, mouseY)) {
            if (button == 0 && !searchQuery.isEmpty() && searchTab.containsClear(mouseX, mouseY)) {
                clearSearchQuery(true);
                ArchiveSounds.toggle();
                return true;
            }
            ensureSearchEditBox();
            if (searchEditBox != null) {
                boolean newlyFocused = !searchEditBox.isFocused();
                searchEditBox.setFocused(true);
                if (newlyFocused) {
                    focusSweepStartMs = Util.getMillis();
                }
                searchEditBox.mouseClicked(mouseX, mouseY, button);
                draggingSearchText = (button == 0 && searchTab.containsWell(mouseX, mouseY));
            }
            return true;
        }
        if (!geometry.contains(mouseX, mouseY)) {
            return false;
        }
        blurSearch();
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
        if (draggingSearchText && searchEditBox != null && searchEditBox.isFocused()) {
            searchEditBox.mouseDragged(mouseX, mouseY, button, 0.0, 0.0);
            return true;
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
        if (draggingSearchText) {
            draggingSearchText = false;
            return true;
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
        if (!contains(mouseX, mouseY) && !allowGlobalFallback) {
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
        return keyPressed(keyCode, 0, 0);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!geometry.visible() || adoptedWidgets.isEmpty() || pointerBlocked) {
            return false;
        }
        if (isSearchFocused() && searchEditBox != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (!searchQuery.isEmpty()) {
                    clearSearchQuery(false);
                    ArchiveSounds.toggle();
                    return true;
                }
                blurSearch();
                return false;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                if (filteredWidgets.size() == 1) {
                    blurSearch();
                    dispatchClickToUnderlyingWidget(0, 0);
                    return true;
                }
                if (focusedIndex >= 0 && focusedIndex < filteredWidgets.size()) {
                    blurSearch();
                    dispatchClickToUnderlyingWidget(focusedIndex, 0);
                    return true;
                }
                blurSearch();
                if (!filteredWidgets.isEmpty()) {
                    focusedIndex = 0;
                    ensureIndexVisible(0);
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
                blurSearch();
                if (!filteredWidgets.isEmpty()) {
                    focusedIndex = 0;
                    ensureIndexVisible(0);
                }
                return true;
            }
            searchEditBox.keyPressed(keyCode, scanCode, modifiers);
            // Consume inventory/hotbar/archive hotkeys (E, U, 1-9, Space, etc.) while typing in search box
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_SLASH && hasSearchBar() && searchTab.visible()) {
            return focusSearch();
        }
        if (filteredWidgets.isEmpty()) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            int dir = keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1;
            if (focusedIndex < 0) {
                focusedIndex = dir > 0 ? 0 : filteredWidgets.size() - 1;
            } else {
                focusedIndex = Mth.clamp(focusedIndex + dir, 0, filteredWidgets.size() - 1);
            }
            ensureIndexVisible(focusedIndex);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE)
                && focusedIndex >= 0 && focusedIndex < filteredWidgets.size()) {
            dispatchClickToUnderlyingWidget(focusedIndex, 0);
            return true;
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!geometry.visible() || !hasSearchBar() || pointerBlocked || !isSearchFocused() || searchEditBox == null) {
            return false;
        }
        return searchEditBox.charTyped(codePoint, modifiers);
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
        if (!geometry.scrollable() || index < 0 || index >= filteredWidgets.size()) {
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
        for (int i = 0; i < filteredWidgets.size(); i++) {
            Button widget = filteredWidgets.get(i);
            int cx = Math.round(geometry.viewportLeft()
                    + cardVisualX.getOrDefault(widget,
                    (float) (geometry.cardScreenX(i, 0) - geometry.viewportLeft()))
                    - roundedScroll);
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
        if (index < 0 || index >= filteredWidgets.size()) {
            return;
        }
        Button target = filteredWidgets.get(index);
        int cardX = Math.round(geometry.viewportLeft()
                + cardVisualX.getOrDefault(target,
                (float) (geometry.cardScreenX(index, 0) - geometry.viewportLeft()))
                - Math.round(scrollX));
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

    record SeatPresentation(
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

    static boolean shouldRevealEliminatedStatus(@Nullable Button widget) {
        // 巫毒师原生背包选人列表故意保留全员且不展示生死状态，避免通过头像栏泄露场上淘汰情况
        return !(widget instanceof VoodooPlayerWidget);
    }

    private SeatPresentation inspectSeat(Button widget) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer self = mc.player;

        var nativeView = RoleSeats.inspect(widget, self, ClientRestingPlayersState::isResting);
        if (nativeView instanceof PlayerSeat.Plaque plaque) {
            return new SeatPresentation(plaque.skin(), plaque.icon(), plaque.name(), SeatBadgeKind.NONE,
                    null, plaque.reason(), plaque.dimmed(), -1.0f);
        }
        if (nativeView instanceof PlayerSeat.Target target) {
            return buildPlayerInfoSeat(target.info(), target.label(), target.marked(), target.selected(),
                    target.cooldownSeconds(), target.coinDeficit(), target.dimmed(), target.reason(),
                    shouldRevealEliminatedStatus(widget));
        }

        // Core-owned role widgets
        if (widget instanceof LustCharmPlayerWidget seat) {
            LustComponent.CharmEntry entry = seat.entry();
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
        if (widget instanceof SlothSleepPlayerWidget seat) {
            SlothSleepRosterPayload.Entry entry = seat.entry();
            if (entry != null) {
                ResourceLocation skin = skinFromUuid(mc, entry.playerId());
                Component hover = Component.translatable("screen.habitrain_core.sin_sloth.click_target", entry.playerName());
                return new SeatPresentation(skin, null, entry.playerName(),
                        SeatBadgeKind.NONE, null, hover, !widget.active, -1.0f);
            }
        }
        if (widget instanceof DollTailorPlayerWidget seat) {
            DollTailorStatePayload.Entry entry = seat.entry();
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

        // Addon widgets (habi-role-port, paths-role, xiaoyu, and future mods)
        CustomSeatState custom = InventoryShopLayoutAccess.getCustomSeatState(widget);
        PlayerSeat seat = widget instanceof PlayerSeat model ? model : null;
        PlayerInfo info = seat == null ? null : seat.seatInfo();
        if (info == null) {
            UUID uuid = seat == null ? null : seat.seatId();
            if (uuid != null && mc.getConnection() != null) {
                info = mc.getConnection().getPlayerInfo(uuid);
            }
        }
        Player entity = seat == null ? null : seat.seatEntity();
        ItemStack stack = seat == null ? null : seat.seatIcon();
        Component displayText = seat == null ? null : seat.seatLabel();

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

    private static SeatPresentation buildPlayerInfoSeat(
            @Nullable PlayerInfo info,
            @Nullable Component displayText,
            boolean marked,
            boolean selected,
            int cooldownSec,
            int coinDeficit,
            boolean dimmed,
            @Nullable Component extraReason
    ) {
        return buildPlayerInfoSeat(info, displayText, marked, selected, cooldownSec, coinDeficit, dimmed, extraReason,
                true);
    }

    static SeatPresentation buildPlayerInfoSeat(
            @Nullable PlayerInfo info,
            @Nullable Component displayText,
            boolean marked,
            boolean selected,
            int cooldownSec,
            int coinDeficit,
            boolean dimmed,
            @Nullable Component extraReason,
            boolean revealEliminated
    ) {
        ResourceLocation skin = info != null ? info.getSkin().texture() : null;
        String name = info != null ? info.getProfile().getName() : "";

        SeatBadgeKind kind = SeatBadgeKind.NONE;
        String shortTag = null;
        Component hoverExtra = extraReason;

        // Classify role widget's displayText (dead / killer teammate / alive)
        boolean infoResting = revealEliminated && info != null && info.getProfile() != null
                && ClientRestingPlayersState.isResting(info.getProfile().getId());
        GameType infoGameMode = info != null ? info.getGameMode() : null;
        if (revealEliminated && info != null
                && (infoResting || (infoGameMode != GameType.ADVENTURE && infoGameMode != GameType.SURVIVAL))) {
            kind = SeatBadgeKind.DEAD;
            shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.dead").getString();
            if (hoverExtra == null && displayText != null && !displayText.getString().isEmpty()) {
                hoverExtra = displayText;
            }
        } else if (displayText != null && !displayText.getString().isEmpty()) {
            String rawKey = displayText.getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
            String plain = cleanFormattingPrefix(displayText.getString());
            boolean isDeadText = rawKey.contains("dead") || plain.contains("死亡") || plain.equalsIgnoreCase("Dead");
            if (isDeadText) {
                if (revealEliminated) {
                    kind = SeatBadgeKind.DEAD;
                    shortTag = Component.translatable("inventory.habitrain_core.player_strip.badge.dead").getString();
                    if (hoverExtra == null) hoverExtra = displayText;
                }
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
