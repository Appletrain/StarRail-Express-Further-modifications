package com.habitrain.core.client.gui;

import java.util.Optional;

/**
 * Four-segment unidirectional vertical flow for the in-game inventory:
 * {@code TopMargin (20) -> ShopBox -> Gap (8) -> HotbarStrip (32) -> Gap (8) -> PlayerStrip (50) -> BottomMargin (8)}.
 *
 * <p>Uses balanced column convergence ({@code columns = (count + totalRows - 1) / totalRows}) so last rows
 * never leave huge asymmetric dead zones, and clamps {@code visibleRows} to {@code 1..3} with internal
 * vertical scrolling whenever a role's shop exceeds available vertical height instead of falling back
 * to raw borderless icons.</p>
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
    public static final int TRAY_INSET = 5;
    public static final int TRAY_TOP_OFFSET = 24;
    public static final int CARD_TOP_OFFSET = 27;
    public static final int CARD_BOTTOM_PAD = 6;
    public static final int SCROLLBAR_GUTTER = 6;

    public static final int HOTBAR_HEIGHT = 32;
    public static final int SHOP_HOTBAR_GAP = 8;
    public static final int HOTBAR_PLAYER_GAP = 8;
    public static final int PLAYER_STRIP_HEIGHT = 50;
    /** Lower stack height beneath the shop when a role player-selection strip is present (32 + 8 + 50 = 90). */
    public static final int ROLE_SELECTION_BOTTOM = HOTBAR_HEIGHT + HOTBAR_PLAYER_GAP + PLAYER_STRIP_HEIGHT;

    public static final int TOP_MARGIN = 20;
    public static final int BOTTOM_MARGIN = 8;
    private static final int MAX_REASONABLE_SHOP_COUNT = 512;

    /**
     * Solves the balanced, zero-collision shop + hotbar + player-strip layout.
     * Returns {@link Optional#empty()} only for empty/invalid item counts or extreme micro-viewports
     * that cannot physically hold even 1 shop row alongside the hotbar.
     */
    public static Optional<TicketShopLayout> fit(int screenWidth, int screenHeight, int count,
                                                 boolean roleSelection) {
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

        int sideClearance = screenWidth >= 420 ? 52 : 24;
        int availableWidth = Math.min(screenWidth - sideClearance,
                Math.max(256, Math.round(screenWidth * 0.68f)));
        availableWidth = Math.min(availableWidth, screenWidth - 16);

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
        if (width > screenWidth - 16) {
            return Optional.empty();
        }

        int cardsViewportH = visibleRows * (CARD_HEIGHT + CARD_GAP) - CARD_GAP;
        int height = CARD_TOP_OFFSET + cardsViewportH + CARD_BOTTOM_PAD;
        int groupHeight = height + SHOP_HOTBAR_GAP + lowerHeight;
        if (groupHeight > availableHeight) {
            return Optional.empty();
        }

        int top = TOP_MARGIN + (availableHeight - groupHeight) / 2;
        int left = (screenWidth - width) / 2;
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
