package com.habitrain.core.client.gui;

import net.minecraft.util.Mth;

import java.util.Optional;

/**
 * Four-segment unidirectional vertical flow for the in-game inventory:
 * {@code TopMargin (23) -> ShopBox -> Gap (8) -> HotbarStrip (32) -> Gap (8) -> PlayerStrip (50) -> BottomMargin (8)}.
 *
 * <p>Uses balanced column convergence ({@code columns = (count + totalRows - 1) / totalRows}) so last rows
 * never leave huge asymmetric dead zones, clamps {@code visibleRows} to {@code 1..3} with internal
 * vertical scrolling whenever a role's shop exceeds available vertical height instead of falling back
 * to raw borderless icons, and shifts cleanly into the right corridor {@code [reservedLeftPx, screenWidth - 6]}
 * whenever the left-edge {@link AppleInventoryCrewDocket} is pinned or expanded on compact viewports.</p>
 */
public record TicketShopLayout(
        int left,
        int top,
        int width,
        int height,
        int cardWidth,
        int cardHeight,
        int gap,
        int padding,
        int header,
        int footer,
        int columns,
        int rows,
        int totalRows,
        int count,
        int hotbarY,
        boolean roleSelection,
        boolean scrollable,
        int scrollbarGutter
) {
    public static final int MAX_ROWS = 3;
    public static final int MAX_BALANCED_COLUMNS = 7;
    public static final int MAX_OVERFLOW_COLUMNS = 8;
    public static final int CARD_WIDTH = 48;
    public static final int CARD_HEIGHT = 52;
    public static final int CARD_GAP = 6;
    public static final int PADDING_X = 8;
    public static final int HEADER_HEIGHT = 22;
    public static final int TRAY_INSET = 4;
    public static final int TRAY_TOP_OFFSET = 23;
    public static final int CARD_TOP_OFFSET = 26;
    public static final int CARD_BOTTOM_PAD = 5;
    public static final int SCROLLBAR_GUTTER = 6;

    public static final int HOTBAR_HEIGHT = com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.HOTBAR_HEIGHT;
    public static final int SHOP_HOTBAR_GAP = 8;
    public static final int HOTBAR_PLAYER_GAP = com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.HOTBAR_PLAYER_GAP;
    /** Horizontal crew seat rail height (the fused right-hand search bay shares this 50px row). */
    public static final int PLAYER_STRIP_HEIGHT = 50;
    /** Lower stack height beneath the shop when a role player-selection strip is present (32 + 8 + 50 = 90). */
    public static final int ROLE_SELECTION_BOTTOM = HOTBAR_HEIGHT + HOTBAR_PLAYER_GAP + PLAYER_STRIP_HEIGHT;

    /** Preserves >= 2px vertical clearance below the top-right 99,999 coin balance plaque (y = 6..21). */
    public static final int TOP_MARGIN = 23;
    public static final int BOTTOM_MARGIN = 8;
    public static final int RIGHT_EDGE_MARGIN = 8;
    private static final int MAX_REASONABLE_SHOP_COUNT = 512;

    /**
     * Solves the balanced, zero-collision shop + hotbar + player-strip layout.
     * Returns {@link Optional#empty()} only for empty/invalid item counts or extreme micro-viewports
     * that cannot physically hold even 1 shop row alongside the hotbar.
     */
    public static Optional<TicketShopLayout> fit(int screenWidth, int screenHeight, int count,
                                                 boolean roleSelection) {
        return fitWithLeftReserve(screenWidth, screenHeight, count, roleSelection, 0);
    }

    /**
     * Solves the shop + hotbar + player-strip layout while respecting {@code reservedLeftPx} occupied by
     * an expanded/pinned left-edge {@link AppleInventoryCrewDocket}, shifting the shop cabinet cleanly into
     * {@code [reservedLeftPx, screenWidth - rightMargin]} with 100% synced {@link #cardX(int)} coordinates.
     */
    public static Optional<TicketShopLayout> fitWithLeftReserve(int screenWidth, int screenHeight, int count,
                                                                boolean roleSelection, int reservedLeftPx) {
        if (count <= 0 || count > MAX_REASONABLE_SHOP_COUNT) {
            return Optional.empty();
        }
        int minScreenW = roleSelection ? 260 : 192;
        if (screenWidth < minScreenW || screenHeight <= 0) {
            return Optional.empty();
        }

        int lowerHeight = roleSelection ? ROLE_SELECTION_BOTTOM : HOTBAR_HEIGHT;
        int availableHeight = screenHeight - TOP_MARGIN - BOTTOM_MARGIN;
        int maxShopHeight = availableHeight - SHOP_HOTBAR_GAP - lowerHeight;
        int minOneRowHeight = CARD_TOP_OFFSET + CARD_HEIGHT + CARD_BOTTOM_PAD;
        if (maxShopHeight < minOneRowHeight) {
            return Optional.empty();
        }

        // Compute how many visible rows (1..MAX_ROWS) fit inside the vertical budget without squeezing below
        int maxFitRows = Math.min(MAX_ROWS,
                1 + Math.max(0, (maxShopHeight - minOneRowHeight) / (CARD_HEIGHT + CARD_GAP)));
        if (maxFitRows < 1) {
            return Optional.empty();
        }

        int cleanLeftReserve = Math.max(0, reservedLeftPx);
        int rightMargin = cleanLeftReserve > 0 ? (screenWidth < 560 ? 6 : 8) : 8;
        int corridorLeft = cleanLeftReserve > 0 ? cleanLeftReserve : 8;
        int corridorRight = screenWidth - rightMargin;
        int corridorWidth = corridorRight - corridorLeft;
        if (corridorWidth < 2 * PADDING_X + CARD_WIDTH) {
            return Optional.empty();
        }

        int sideClearance = screenWidth >= 420 ? 52 : 24;
        int defaultAvailWidth = Math.min(screenWidth - sideClearance,
                Math.max(256, Math.round(screenWidth * 0.68f)));
        int availableWidth = cleanLeftReserve > 0
                ? Math.min(corridorWidth, defaultAvailWidth)
                : Math.min(defaultAvailWidth, screenWidth - 16);

        int rawMaxCols = (availableWidth - 2 * PADDING_X + CARD_GAP) / (CARD_WIDTH + CARD_GAP);
        int colCap = count > MAX_BALANCED_COLUMNS * MAX_ROWS ? MAX_OVERFLOW_COLUMNS : MAX_BALANCED_COLUMNS;
        int maxCols = Math.min(count, Math.min(colCap, rawMaxCols));
        if (maxCols < 1) {
            return Optional.empty();
        }

        int totalRows = 1 + (count - 1) / maxCols;
        boolean scrollable = totalRows > maxFitRows;
        if (scrollable) {
            // Reserve scrollbar gutter and re-verify horizontal fit
            int scrollMaxCols = (availableWidth - 2 * PADDING_X - SCROLLBAR_GUTTER + CARD_GAP) / (CARD_WIDTH + CARD_GAP);
            maxCols = Math.min(count, Math.min(colCap, scrollMaxCols));
            if (maxCols < 1) {
                return Optional.empty();
            }
            totalRows = 1 + (count - 1) / maxCols;
            scrollable = totalRows > maxFitRows;
        }

        // Balanced column convergence: 11 -> 6+5 (instead of 7+4), 9 -> 5+4 (instead of 7+2)
        int columns = (count + totalRows - 1) / totalRows;
        totalRows = 1 + (count - 1) / columns;
        scrollable = totalRows > maxFitRows;
        int visibleRows = Math.min(totalRows, maxFitRows);
        int gutter = scrollable ? SCROLLBAR_GUTTER : 0;

        int gridWidth = columns * (CARD_WIDTH + CARD_GAP) - CARD_GAP;
        int width = 2 * PADDING_X + gridWidth + gutter;
        if (width > corridorWidth) {
            return Optional.empty();
        }

        int cardsViewportH = visibleRows * (CARD_HEIGHT + CARD_GAP) - CARD_GAP;
        int height = CARD_TOP_OFFSET + cardsViewportH + CARD_BOTTOM_PAD;
        int groupHeight = height + SHOP_HOTBAR_GAP + lowerHeight;
        if (groupHeight > availableHeight) {
            return Optional.empty();
        }

        int top = TOP_MARGIN + (availableHeight - groupHeight) / 2;
        int idealCenterLeft = (screenWidth - width) / 2;
        int left;
        if (cleanLeftReserve <= 0) {
            left = idealCenterLeft;
        } else if (screenWidth < 560) {
            int corridorCenterLeft = corridorLeft + (corridorWidth - width) / 2;
            int blended = Math.round(Mth.lerp(0.32f, idealCenterLeft, corridorCenterLeft));
            left = Mth.clamp(Math.max(corridorLeft, blended), corridorLeft, corridorRight - width);
        } else {
            left = Mth.clamp(idealCenterLeft, corridorLeft, corridorRight - width);
        }
        int hotbarY = top + height + SHOP_HOTBAR_GAP;

        return Optional.of(new TicketShopLayout(
                left, top, width, height,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, PADDING_X,
                HEADER_HEIGHT, CARD_BOTTOM_PAD,
                columns, visibleRows, totalRows, count,
                hotbarY, roleSelection, scrollable, gutter
        ));
    }

    /**
     * Solves a shop layout that yields horizontally to a left-side panel occupying {@code [0, minLeft)}
     * (such as the expanded {@link AppleInventoryCrewDocket}) while keeping the shop strictly inside
     * {@code [minLeft, screenWidth - RIGHT_EDGE_MARGIN]}.
     *
     * <ul>
     *   <li>Returns {@code baseLayout} unchanged when {@code baseLayout.left() >= minLeft};</li>
     *   <li>When {@code baseLayout.width()} fits inside {@code [minLeft, screenWidth - RIGHT_EDGE_MARGIN]},
     *       preserves the exact column/row grid and shifts {@code left} continuously right to clear the panel;</li>
     *   <li>Otherwise reflows columns/rows cleanly inside the narrowed horizontal budget while preserving the
     *       strict four-segment vertical budget.</li>
     * </ul>
     */
    public static TicketShopLayout fitAvoidingLeft(
            TicketShopLayout baseLayout,
            int screenWidth,
            int screenHeight,
            int minLeft
    ) {
        if (baseLayout == null || minLeft <= baseLayout.left() || minLeft <= RIGHT_EDGE_MARGIN) {
            return baseLayout;
        }
        int safeRight = screenWidth - RIGHT_EDGE_MARGIN;
        int safeWidth = safeRight - minLeft;
        if (safeWidth <= 0) {
            return baseLayout;
        }

        if (baseLayout.width() <= safeWidth) {
            int shiftedLeft = solveAvoidedLeft(screenWidth, baseLayout.width(), minLeft, safeRight);
            if (shiftedLeft == baseLayout.left()) {
                return baseLayout;
            }
            return new TicketShopLayout(
                    shiftedLeft, baseLayout.top(), baseLayout.width(), baseLayout.height(),
                    baseLayout.cardWidth(), baseLayout.cardHeight(), baseLayout.gap(), baseLayout.padding(),
                    baseLayout.header(), baseLayout.footer(),
                    baseLayout.columns(), baseLayout.rows(), baseLayout.totalRows(), baseLayout.count(),
                    baseLayout.hotbarY(), baseLayout.roleSelection(), baseLayout.scrollable(), baseLayout.scrollbarGutter()
            );
        }

        int count = baseLayout.count();
        boolean roleSelection = baseLayout.roleSelection();
        int lowerHeight = roleSelection ? ROLE_SELECTION_BOTTOM : HOTBAR_HEIGHT;
        int availableHeight = screenHeight - TOP_MARGIN - BOTTOM_MARGIN;
        int maxShopHeight = availableHeight - SHOP_HOTBAR_GAP - lowerHeight;
        int minOneRowHeight = CARD_TOP_OFFSET + CARD_HEIGHT + CARD_BOTTOM_PAD;
        if (maxShopHeight < minOneRowHeight) {
            return baseLayout;
        }
        int maxFitRows = Math.min(MAX_ROWS,
                1 + Math.max(0, (maxShopHeight - minOneRowHeight) / (CARD_HEIGHT + CARD_GAP)));
        if (maxFitRows < 1) {
            return baseLayout;
        }

        int rawMaxCols = (safeWidth - 2 * PADDING_X + CARD_GAP) / (CARD_WIDTH + CARD_GAP);
        int colCap = count > MAX_BALANCED_COLUMNS * MAX_ROWS ? MAX_OVERFLOW_COLUMNS : MAX_BALANCED_COLUMNS;
        int maxCols = Math.min(count, Math.min(colCap, rawMaxCols));
        if (maxCols < 1) {
            int fallbackLeft = Math.max(RIGHT_EDGE_MARGIN, safeRight - baseLayout.width());
            if (fallbackLeft == baseLayout.left()) {
                return baseLayout;
            }
            return new TicketShopLayout(
                    fallbackLeft, baseLayout.top(), baseLayout.width(), baseLayout.height(),
                    baseLayout.cardWidth(), baseLayout.cardHeight(), baseLayout.gap(), baseLayout.padding(),
                    baseLayout.header(), baseLayout.footer(),
                    baseLayout.columns(), baseLayout.rows(), baseLayout.totalRows(), baseLayout.count(),
                    baseLayout.hotbarY(), baseLayout.roleSelection(), baseLayout.scrollable(), baseLayout.scrollbarGutter()
            );
        }

        int totalRows = 1 + (count - 1) / maxCols;
        boolean scrollable = totalRows > maxFitRows;
        if (scrollable) {
            int scrollMaxCols = (safeWidth - 2 * PADDING_X - SCROLLBAR_GUTTER + CARD_GAP) / (CARD_WIDTH + CARD_GAP);
            if (scrollMaxCols >= 1) {
                maxCols = Math.min(count, Math.min(colCap, scrollMaxCols));
                totalRows = 1 + (count - 1) / maxCols;
                scrollable = totalRows > maxFitRows;
            }
        }

        int columns = (count + totalRows - 1) / totalRows;
        totalRows = 1 + (count - 1) / columns;
        scrollable = totalRows > maxFitRows;
        int gutter = scrollable ? SCROLLBAR_GUTTER : 0;
        int gridWidth = columns * (CARD_WIDTH + CARD_GAP) - CARD_GAP;
        int width = 2 * PADDING_X + gridWidth + gutter;
        while (width > safeWidth && columns > 1) {
            columns--;
            totalRows = 1 + (count - 1) / columns;
            scrollable = totalRows > maxFitRows;
            gutter = scrollable ? SCROLLBAR_GUTTER : 0;
            gridWidth = columns * (CARD_WIDTH + CARD_GAP) - CARD_GAP;
            width = 2 * PADDING_X + gridWidth + gutter;
        }
        int visibleRows = Math.min(totalRows, maxFitRows);
        int cardsViewportH = visibleRows * (CARD_HEIGHT + CARD_GAP) - CARD_GAP;
        int height = CARD_TOP_OFFSET + cardsViewportH + CARD_BOTTOM_PAD;
        int groupHeight = height + SHOP_HOTBAR_GAP + lowerHeight;
        if (groupHeight > availableHeight) {
            return baseLayout;
        }

        int top = TOP_MARGIN + (availableHeight - groupHeight) / 2;
        int left = solveAvoidedLeft(screenWidth, width, minLeft, safeRight);
        int hotbarY = top + height + SHOP_HOTBAR_GAP;

        return new TicketShopLayout(
                left, top, width, height,
                CARD_WIDTH, CARD_HEIGHT, CARD_GAP, PADDING_X,
                HEADER_HEIGHT, CARD_BOTTOM_PAD,
                columns, visibleRows, totalRows, count,
                hotbarY, roleSelection, scrollable, gutter
        );
    }

    private static int solveAvoidedLeft(int screenWidth, int width, int minLeft, int safeRight) {
        int safeWidth = Math.max(0, safeRight - minLeft);
        int maxLeft = Math.max(RIGHT_EDGE_MARGIN, safeRight - width);
        int effectiveMinLeft = Math.min(minLeft, maxLeft);
        int centeredForWidth = (screenWidth - width) / 2;
        int remainingCenter = effectiveMinLeft + Math.max(0, (safeWidth - width) / 2);
        int overlap = Math.max(0, effectiveMinLeft - centeredForWidth);
        int extraCushion = Math.min(overlap / 2, Math.min(14, Math.max(0, (safeWidth - width) / 2)));
        int candidate = Math.max(centeredForWidth, effectiveMinLeft + extraCushion);
        if (centeredForWidth < remainingCenter) {
            candidate = Math.min(candidate, remainingCenter);
        }
        return Math.min(maxLeft, candidate);
    }

    /**
     * Continuous sub-pixel shop geometry interpolated between the normal centered {@code expanded} layout
     * ({@code progress == 0}) and the left-avoiding {@code avoided} layout ({@code progress == 1}).
     */
    public record InterpolatedFrame(
            TicketShopLayout expanded,
            TicketShopLayout avoided,
            float progress,
            float left,
            float top,
            float width,
            float height,
            float scrollbarGutter,
            float scrollbarAlpha,
            float flankingRailAlpha,
            int hotbarY
    ) {
        public boolean isMorphing() {
            return progress > 0.0005f && progress < 0.9995f && !expanded.equals(avoided);
        }

        public boolean isReflowing() {
            return expanded.columns() != avoided.columns()
                    || expanded.rows() != avoided.rows()
                    || expanded.totalRows() != avoided.totalRows();
        }

        public TicketShopLayout activeLayout() {
            return progress >= 0.5f ? avoided : expanded;
        }

        public float trayLeft() {
            return left + TRAY_INSET;
        }

        public float trayTop() {
            return top + TRAY_TOP_OFFSET;
        }

        public float trayWidth() {
            return width - 2.0f * TRAY_INSET;
        }

        public float trayHeight() {
            return height - TRAY_TOP_OFFSET - TRAY_INSET;
        }

        public float viewportTop() {
            return top + CARD_TOP_OFFSET - 2.0f;
        }

        public float viewportBottom() {
            return top + height - CARD_BOTTOM_PAD + 1.0f;
        }

        public float cardX(int index) {
            if (progress <= 0.0005f) {
                return expanded.cardX(index);
            }
            if (progress >= 0.9995f) {
                return avoided.cardX(index);
            }
            return expanded.cardX(index) + (avoided.cardX(index) - expanded.cardX(index)) * progress;
        }

        public float cardY(int index, float scrollOffsetPx) {
            float expScroll = Math.max(0.0f, Math.min(scrollOffsetPx, expanded.maxScrollPx()));
            float expY = expanded.top() + CARD_TOP_OFFSET
                    + (index / expanded.columns()) * (expanded.cardHeight() + expanded.gap()) - expScroll;
            if (progress <= 0.0005f) {
                return expY;
            }
            float avdScroll = Math.max(0.0f, Math.min(scrollOffsetPx, avoided.maxScrollPx()));
            float avdY = avoided.top() + CARD_TOP_OFFSET
                    + (index / avoided.columns()) * (avoided.cardHeight() + avoided.gap()) - avdScroll;
            if (progress >= 0.9995f) {
                return avdY;
            }
            return expY + (avdY - expY) * progress;
        }

        public int maxScrollPx() {
            if (progress <= 0.0005f) {
                return expanded.maxScrollPx();
            }
            if (progress >= 0.9995f) {
                return avoided.maxScrollPx();
            }
            return Math.round(expanded.maxScrollPx() + (avoided.maxScrollPx() - expanded.maxScrollPx()) * progress);
        }

        public boolean scrollable() {
            return (expanded.scrollable() || avoided.scrollable()) && maxScrollPx() > 0;
        }

        public boolean shouldScissorCards() {
            return expanded.scrollable() || avoided.scrollable() || (isMorphing() && isReflowing());
        }

        public boolean contains(double x, double y) {
            return x >= left && x < left + width && y >= top && y < top + height;
        }

        public boolean containsInViewport(double x, double y) {
            return x >= trayLeft() && x < trayLeft() + trayWidth()
                    && y >= viewportTop() && y < viewportBottom();
        }
    }

    public static InterpolatedFrame interpolate(
            TicketShopLayout expanded,
            TicketShopLayout avoided,
            float rawProgress
    ) {
        float p = Math.max(0.0f, Math.min(1.0f, rawProgress));
        TicketShopLayout target = avoided != null ? avoided : expanded;
        if (target.equals(expanded) || p <= 0.0005f) {
            return new InterpolatedFrame(
                    expanded, target, 0.0f,
                    expanded.left(), expanded.top(), expanded.width(), expanded.height(),
                    expanded.scrollbarGutter(),
                    expanded.scrollable() ? 1.0f : 0.0f,
                    expanded.scrollable() ? 0.0f : 1.0f,
                    expanded.hotbarY()
            );
        }
        if (p >= 0.9995f) {
            return new InterpolatedFrame(
                    expanded, target, 1.0f,
                    target.left(), target.top(), target.width(), target.height(),
                    target.scrollbarGutter(),
                    target.scrollable() ? 1.0f : 0.0f,
                    target.scrollable() ? 0.0f : 1.0f,
                    target.hotbarY()
            );
        }
        float left = expanded.left() + (target.left() - expanded.left()) * p;
        float top = expanded.top() + (target.top() - expanded.top()) * p;
        float width = expanded.width() + (target.width() - expanded.width()) * p;
        float height = expanded.height() + (target.height() - expanded.height()) * p;
        float gutter = expanded.scrollbarGutter() + (target.scrollbarGutter() - expanded.scrollbarGutter()) * p;
        float sb0 = expanded.scrollable() ? 1.0f : 0.0f;
        float sb1 = target.scrollable() ? 1.0f : 0.0f;
        float sbAlpha = sb0 + (sb1 - sb0) * p;

        boolean sameGrid = expanded.columns() == target.columns() && expanded.totalRows() == target.totalRows();
        float railAlpha;
        if (sameGrid) {
            railAlpha = expanded.scrollable() ? 0.0f : 1.0f;
        } else {
            float endpoint = p < 0.5f ? (1.0f - p * 2.0f) : ((p - 0.5f) * 2.0f);
            float endpointHasRail = (p < 0.5f ? !expanded.scrollable() : !target.scrollable()) ? 1.0f : 0.0f;
            railAlpha = endpointHasRail * endpoint * endpoint;
        }
        int hotbarY = Math.round(expanded.hotbarY() + (target.hotbarY() - expanded.hotbarY()) * p);
        return new InterpolatedFrame(
                expanded, target, p,
                left, top, width, height,
                gutter, sbAlpha, railAlpha, hotbarY
        );
    }

    /**
     * Solves the vertical Y of the 32px hotbar when the role has NO shop ({@code shopCount == 0}),
     * ensuring {@code HotbarStrip (32) -> Gap (8) -> PlayerStrip (50)} never overflows short screens.
     */
    public static int solveHotbarYWithoutShop(int screenHeight, boolean roleSelection) {
        int centered = (screenHeight - HOTBAR_HEIGHT) / 2;
        if (!roleSelection) {
            return centered;
        }
        int maxHotbarY = screenHeight - BOTTOM_MARGIN - ROLE_SELECTION_BOTTOM;
        int idealCenteredGroup = TOP_MARGIN
                + Math.max(0, (screenHeight - TOP_MARGIN - BOTTOM_MARGIN - ROLE_SELECTION_BOTTOM) / 2);
        return Math.max(TOP_MARGIN, Math.min(centered, Math.min(maxHotbarY, idealCenteredGroup + 12)));
    }

    public float scale() { return 1.0f; }
    public int page() { return 0; }
    public int pages() { return 1; }
    public int start() { return 0; }
    public int end() { return count; }

    public int right() {
        return left + width;
    }

    public int shopBottom() {
        return top + height;
    }

    public int hotbarTop() {
        return hotbarY;
    }

    public int hotbarBottom() {
        return hotbarY + HOTBAR_HEIGHT;
    }

    public int playerStripTop() {
        return roleSelection ? hotbarBottom() + HOTBAR_PLAYER_GAP : -1;
    }

    public int playerStripBottom() {
        return roleSelection ? playerStripTop() + PLAYER_STRIP_HEIGHT : -1;
    }

    public int trayLeft() {
        return left + TRAY_INSET;
    }

    public int trayTop() {
        return top + TRAY_TOP_OFFSET;
    }

    public int trayWidth() {
        return width - 2 * TRAY_INSET;
    }

    public int trayHeight() {
        return height - TRAY_TOP_OFFSET - TRAY_INSET;
    }

    public int viewportTop() {
        return top + CARD_TOP_OFFSET - 2;
    }

    public int viewportBottom() {
        return top + height - CARD_BOTTOM_PAD + 1;
    }

    public int contentHeight() {
        return totalRows * (cardHeight + gap) - gap;
    }

    public int viewportCardsHeight() {
        return rows * (cardHeight + gap) - gap;
    }

    public int maxScrollPx() {
        return scrollable ? Math.max(0, contentHeight() - viewportCardsHeight()) : 0;
    }

    public int cardX(int index) {
        int rowIdx = index / columns;
        int rowStart = rowIdx * columns;
        int rowCount = Math.min(columns, count - rowStart);
        int fullGridWidth = columns * (cardWidth + gap) - gap;
        int rowWidth = rowCount * (cardWidth + gap) - gap;
        int gridLeft = left + padding;
        return gridLeft + (fullGridWidth - rowWidth) / 2 + (index % columns) * (cardWidth + gap);
    }

    public int cardY(int index) {
        return cardY(index, 0);
    }

    public int cardY(int index, int scrollOffsetPx) {
        return top + CARD_TOP_OFFSET + (index / columns) * (cardHeight + gap) - scrollOffsetPx;
    }

    public int navY() { return top + height - footer; }
    public int navSize() { return Math.max(8, footer); }

    public boolean contains(double x, double y) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    public boolean containsInViewport(double x, double y) {
        return x >= trayLeft() && x < trayLeft() + trayWidth()
                && y >= viewportTop() && y < viewportBottom();
    }
}
