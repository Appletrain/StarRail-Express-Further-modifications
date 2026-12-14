package com.habitrain.core.client.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TicketShopLayoutTest {
    @Test
    void fourSegmentVerticalFlowNeverCollidesAcrossTargetResolutionsAndItemCounts() {
        int[][] viewports = {
                {640, 336},
                {683, 356},
                {480, 270},
                {960, 540},
                {800, 450},
                {427, 240}
        };

        for (int[] vp : viewports) {
            int width = vp[0];
            int height = vp[1];
            for (int count = 1; count <= 30; count++) {
                for (boolean players : new boolean[]{false, true}) {
                    String ctx = width + "x" + height + ", entries=" + count + ", players=" + players;
                    var fitted = TicketShopLayout.fit(width, height, count, players);
                    assertTrue(fitted.isPresent(), "Must keep styled ticket shop without raw-icon fallback: " + ctx);

                    TicketShopLayout layout = fitted.get();
                    assertTrue(layout.left() >= 8, ctx);
                    assertTrue(layout.left() + layout.width() <= width - 8, ctx);
                    assertTrue(layout.top() >= TicketShopLayout.TOP_MARGIN, ctx);

                    // Strict unidirectional vertical flow: ShopBox -> 8px -> Hotbar(32) -> 8px -> PlayerStrip(50)
                    assertTrue(layout.shopBottom() < layout.hotbarTop(), ctx);
                    assertEquals(TicketShopLayout.SHOP_HOTBAR_GAP, layout.hotbarTop() - layout.shopBottom(), ctx);

                    if (players) {
                        assertTrue(layout.hotbarBottom() < layout.playerStripTop(), ctx);
                        assertEquals(TicketShopLayout.HOTBAR_PLAYER_GAP,
                                layout.playerStripTop() - layout.hotbarBottom(), ctx);
                        assertTrue(layout.playerStripBottom() <= height - TicketShopLayout.BOTTOM_MARGIN, ctx);
                    } else {
                        assertTrue(layout.hotbarBottom() <= height - TicketShopLayout.BOTTOM_MARGIN, ctx);
                    }

                    assertTrue(layout.rows() >= 1 && layout.rows() <= TicketShopLayout.MAX_ROWS, ctx);
                    assertTrue(layout.totalRows() >= layout.rows(), ctx);
                    assertEquals(layout.totalRows() > layout.rows(), layout.scrollable(), ctx);
                    if (layout.scrollable()) {
                        assertTrue(layout.maxScrollPx() > 0, ctx);
                        assertEquals(TicketShopLayout.SCROLLBAR_GUTTER, layout.scrollbarGutter(), ctx);
                    } else {
                        assertEquals(0, layout.maxScrollPx(), ctx);
                        assertEquals(0, layout.scrollbarGutter(), ctx);
                    }

                    for (int i = 0; i < count; i++) {
                        assertTrue(layout.cardX(i) >= layout.left() + layout.padding(), ctx);
                        assertTrue(layout.cardX(i) + layout.cardWidth()
                                <= layout.left() + layout.width() - layout.padding() - layout.scrollbarGutter(), ctx);
                        if (i + 1 < count && (i + 1) % layout.columns() != 0) {
                            assertTrue(layout.cardX(i) + layout.cardWidth() < layout.cardX(i + 1), ctx);
                        }
                        if (i + layout.columns() < count) {
                            assertTrue(layout.cardY(i) + layout.cardHeight()
                                    < layout.cardY(i + layout.columns()), ctx);
                        }
                    }
                }
            }
        }
    }

    @Test
    void balancedColumnConvergenceEliminatesAsymmetricLastRowDeadZones() {
        // 11 items (classic killer shop): converges from greedy 7+4 (356px+) to balanced 6+5
        TicketShopLayout eleven = TicketShopLayout.fit(640, 336, 11, true).orElseThrow();
        assertEquals(2, eleven.totalRows());
        assertEquals(6, eleven.columns());
        assertEquals(eleven.cardY(0), eleven.cardY(5));
        assertTrue(eleven.cardY(6) > eleven.cardY(5));
        assertEquals(eleven.cardY(6), eleven.cardY(10));
        // Second row (5 cards) is symmetrically centered inside the 6-column tray
        int leftMarginRow2 = eleven.cardX(6) - eleven.left();
        int rightMarginRow2 = (eleven.left() + eleven.width()) - (eleven.cardX(10) + eleven.cardWidth());
        assertTrue(Math.abs(leftMarginRow2 - rightMarginRow2) <= 1);

        // 9 items: converges from greedy 7+2 to balanced 5+4
        TicketShopLayout nine = TicketShopLayout.fit(640, 336, 9, true).orElseThrow();
        assertEquals(2, nine.totalRows());
        assertEquals(5, nine.columns());
    }

    @Test
    void largeShopsClampVisibleRowsAndEnableInternalScrollingInsteadOfFallingBack() {
        // 25 items on 640x336 (1080p GUI Scale 3) with role selection active
        TicketShopLayout large = TicketShopLayout.fit(640, 336, 25, true).orElseThrow();
        assertTrue(large.rows() >= 1 && large.rows() <= 3);
        assertTrue(large.totalRows() > large.rows());
        assertTrue(large.scrollable());
        assertTrue(large.maxScrollPx() > 0);
        assertTrue(large.shopBottom() < large.hotbarTop());
        assertTrue(large.hotbarBottom() < large.playerStripTop());
        assertTrue(large.playerStripBottom() <= 336 - TicketShopLayout.BOTTOM_MARGIN);

        // At maxScrollPx, the very last item row aligns cleanly inside the viewport bottom
        int maxScroll = large.maxScrollPx();
        int lastCardBottom = large.cardY(24, maxScroll) + large.cardHeight();
        assertTrue(lastCardBottom <= large.viewportBottom());
    }

    @Test
    void noShopHotbarSolverKeepsHotbarAndPlayerStripInsideShortScreens() {
        for (int h : new int[]{240, 270, 336, 356, 540}) {
            int hotbarY = TicketShopLayout.solveHotbarYWithoutShop(h, true);
            int hotbarBot = hotbarY + TicketShopLayout.HOTBAR_HEIGHT;
            int stripTop = hotbarBot + TicketShopLayout.HOTBAR_PLAYER_GAP;
            int stripBot = stripTop + TicketShopLayout.PLAYER_STRIP_HEIGHT;
            assertTrue(hotbarY >= TicketShopLayout.TOP_MARGIN);
            assertTrue(hotbarBot < stripTop);
            assertTrue(stripBot <= h - TicketShopLayout.BOTTOM_MARGIN);
        }
    }

    @Test
    void emptyInvalidOrExtremeMicroViewportsFallbackCleanly() {
        assertTrue(TicketShopLayout.fit(800, 450, 0, false).isEmpty());
        assertTrue(TicketShopLayout.fit(800, 450, -1, true).isEmpty());
        assertTrue(TicketShopLayout.fit(0, 0, 1, true).isEmpty());
        assertTrue(TicketShopLayout.fit(640, 110, 4, true).isEmpty());
        assertTrue(TicketShopLayout.fit(800, 450, Integer.MAX_VALUE, true).isEmpty());
    }

    @Test
    void shopYieldsHorizontallyWithoutReflowWhenRemainingWidthFitsAndReflowsWhenNarrowed() {
        // 640x360 (1080p GUI Scale 3) with 7 items (matches screenshot scenario):
        // Base shop sits centered at left=126 (width=388); expanded crew docket extends to ~174 -> minLeft=184.
        TicketShopLayout base640 = TicketShopLayout.fit(640, 360, 7, false).orElseThrow();
        assertEquals(7, base640.columns());
        assertEquals(1, base640.rows());
        assertTrue(base640.left() < 184);

        TicketShopLayout avoided640 = TicketShopLayout.fitAvoidingLeft(base640, 640, 360, 184);
        assertEquals(7, avoided640.columns(), "640x360 has plenty of right-hand room to keep 7 columns");
        assertEquals(1, avoided640.rows());
        assertTrue(avoided640.left() >= 184, "Avoided shop must clear expanded docket");
        assertTrue(avoided640.left() + avoided640.width() <= 640 - TicketShopLayout.RIGHT_EDGE_MARGIN);
        assertEquals(base640.hotbarY(), avoided640.hotbarY());

        // Narrow viewport where base 5-column shop (width=280) cannot fit right of docket (minLeft=162, safeWidth=257):
        // Shop must reflow to fewer columns while avoiding, and expand back when docket retracts.
        TicketShopLayout base427 = TicketShopLayout.fit(427, 240, 5, false).orElseThrow();
        assertEquals(5, base427.columns());
        TicketShopLayout avoided427 = TicketShopLayout.fitAvoidingLeft(base427, 427, 240, 162);
        assertTrue(avoided427.columns() < base427.columns(), "Narrowed shop should reflow columns to fit");
        assertTrue(avoided427.left() >= 162);
        assertTrue(avoided427.left() + avoided427.width() <= 427 - TicketShopLayout.RIGHT_EDGE_MARGIN);
        assertEquals(TicketShopLayout.SHOP_HOTBAR_GAP, avoided427.hotbarTop() - avoided427.shopBottom());
        assertTrue(avoided427.hotbarBottom() <= 240 - TicketShopLayout.BOTTOM_MARGIN);

        // Wide viewport where centered shop already clears docket: returns exact base layout unchanged
        TicketShopLayout base960 = TicketShopLayout.fit(960, 540, 7, false).orElseThrow();
        TicketShopLayout avoided960 = TicketShopLayout.fitAvoidingLeft(base960, 960, 540, 228);
        assertEquals(base960, avoided960);
    }

    @Test
    void interpolatedFrameKeepsAllCardsInsideTrayAndSnapsCleanlyAtEndpoints() {
        TicketShopLayout base = TicketShopLayout.fit(427, 240, 5, false).orElseThrow();
        TicketShopLayout avoided = TicketShopLayout.fitAvoidingLeft(base, 427, 240, 162);
        assertNotEquals(base, avoided);

        TicketShopLayout.InterpolatedFrame f0 = TicketShopLayout.interpolate(base, avoided, 0.0f);
        assertFalse(f0.isMorphing());
        assertEquals(base.left(), f0.left(), 1.0e-4f);
        assertEquals(base.width(), f0.width(), 1.0e-4f);
        assertEquals(base.hotbarY(), f0.hotbarY());

        TicketShopLayout.InterpolatedFrame f1 = TicketShopLayout.interpolate(base, avoided, 1.0f);
        assertFalse(f1.isMorphing());
        assertEquals(avoided.left(), f1.left(), 1.0e-4f);
        assertEquals(avoided.width(), f1.width(), 1.0e-4f);
        assertEquals(avoided.hotbarY(), f1.hotbarY());

        for (int step = 1; step < 20; step++) {
            float p = step / 20.0f;
            TicketShopLayout.InterpolatedFrame mid = TicketShopLayout.interpolate(base, avoided, p);
            assertTrue(mid.isMorphing());
            assertTrue(mid.left() >= base.left() && mid.left() <= avoided.left());
            assertTrue(mid.left() + mid.width() <= 427 - TicketShopLayout.RIGHT_EDGE_MARGIN + 0.01f);
            for (int i = 0; i < base.count(); i++) {
                float cx = mid.cardX(i);
                assertTrue(cx >= mid.trayLeft() - 0.01f, "Card left escaped tray at p=" + p);
                assertTrue(cx + base.cardWidth() <= mid.trayLeft() + mid.trayWidth() + 0.01f,
                        "Card right escaped tray at p=" + p);
            }
        }
    }
}

