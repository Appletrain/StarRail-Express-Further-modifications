package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.AppleInventoryPlayerStrip.StripGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AppleInventoryPlayerStripTest {
    @Test
    void overflowViewportExposesHalfPlaqueAndClearsHotbarDocketAndStampTray() {
        int[][] viewports = {
                {640, 336},
                {683, 356},
                {480, 270},
                {960, 540},
                {427, 240}
        };

        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            float trayScale = Math.min(1.4f, Math.min(sw / 460.0f, sh / 268.0f));
            trayScale = Math.max(0.75f, trayScale);

            for (int shopItems : new int[]{0, 4, 11, 24}) {
                int hotbarY;
                int shopLeft;
                if (shopItems == 0) {
                    hotbarY = TicketShopLayout.solveHotbarYWithoutShop(sh, true);
                    shopLeft = Integer.MAX_VALUE;
                } else {
                    TicketShopLayout shop = TicketShopLayout.fit(sw, sh, shopItems, true).orElseThrow();
                    hotbarY = shop.hotbarY();
                    shopLeft = shop.left();
                }
                int hotbarLeft = (sw - 176) / 2;

                for (int players : new int[]{1, 5, 7, 8, 15, 24}) {
                    String ctx = sw + "x" + sh + ", shop=" + shopItems + ", players=" + players;
                    StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, players, trayScale);
                    assertTrue(strip.visible(), ctx);

                    // 1. Strict vertical separation below hotbar
                    assertTrue(hotbarY + TicketShopLayout.HOTBAR_HEIGHT < strip.top(), ctx);
                    assertTrue(strip.bottom() <= sh - 4, ctx);

                    // 2. Zero collision with bottom-right TicketMenuTray closed stamp album (80x22 + 6 margin)
                    int stampAlbumLeft = sw - Math.round(86.0f * trayScale);
                    int stampAlbumTop = sh - Math.round(28.0f * trayScale);
                    boolean overlapsTray = strip.right() > stampAlbumLeft && strip.bottom() > stampAlbumTop;
                    assertFalse(overlapsTray, "PlayerStrip must never collide with bottom-right stamp album: " + ctx);

                    // 2b. Bottom scroll track stays strictly inside recessed well above the outer bottom brass border
                    assertTrue(strip.trackTop() + strip.trackHeight() <= strip.bottom() - 2,
                            "Scroll track must not cut into outer bottom brass border: " + ctx);

                    // 3. Zero collision with resting left-edge AppleInventoryCrewDocket corner
                    var docketGeo = AppleInventoryCrewDocket.solveDocketBounds(
                            sw, sh, hotbarLeft, hotbarY, shopLeft, strip.left(), true, 4, 2);
                    if (docketGeo.visible()) {
                        var restPose = AppleInventoryCrewDocket.solvePaperPose(docketGeo, 0.0f, 0.0f, false);
                        int[] docketVis = AppleInventoryCrewDocket.solveVisibleScreenBounds(
                                restPose, docketGeo.docketW(), docketGeo.docketH());
                        boolean overlapsDocket = docketVis[2] > 0
                                && (docketVis[0] + docketVis[2] > strip.left())
                                && (docketVis[1] + docketVis[3] > strip.top())
                                && (docketVis[1] < strip.bottom());
                        assertFalse(overlapsDocket, "Resting CrewDocket must never overlap PlayerStrip: " + ctx);
                    }

                    // 4. N + 0.5 half-exposed plaque invariant & dedicated 12px outer chevron gutters when overflowing
                    if (players > strip.maxFullSlots()) {
                        assertTrue(strip.scrollable(), ctx);
                        assertTrue(strip.maxScrollPx() > 0, ctx);
                        assertTrue(strip.viewportLeft() - strip.left() >= AppleInventoryPlayerStrip.ARROW_GUTTER_WIDTH,
                                "Left chevron gutter must be separated from scissored card viewport: " + ctx);
                        assertTrue(strip.right() - strip.viewportRight() >= AppleInventoryPlayerStrip.ARROW_GUTTER_WIDTH,
                                "Right chevron gutter must be separated from scissored card viewport: " + ctx);
                        int peekIdx = strip.maxFullSlots();
                        int peekX = strip.cardScreenX(peekIdx, 0);
                        int exposedPx = strip.viewportRight() - peekX;
                        assertEquals(AppleInventoryPlayerStrip.CARD_WIDTH / 2, exposedPx,
                                "Overflow plaque must expose exact half width (17px) as scroll affordance: " + ctx);
                    } else {
                        assertFalse(strip.scrollable(), ctx);
                        assertEquals(0, strip.maxScrollPx(), ctx);
                    }
                }
            }
        }
    }

    @Test
    void expandedDocketShiftsStripBeforeReducingSeatsAndKeepsLastTargetReachable() {
        for (int sw : new int[]{320, 360, 427, 480, 640}) {
            int sh = 270;
            int hotbarY = 142;
            float trayScale = TicketUiGeometry.scale(sw, sh, 3.0, 1.4f);
            StripGeometry centered = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 19, trayScale);
            var docket = AppleInventoryCrewDocket.solveDocketBounds(sw, sh, 3.0, (sw - 176) / 2,
                    hotbarY, Integer.MAX_VALUE, centered.left(), true, 5, 3);
            var open = AppleInventoryCrewDocket.solvePaperPose(docket, 1, 0, false);
            assertEquals(0, AppleInventoryCrewDocket.solveStripAvoidMinLeft(docket, open,
                    docket.docketY() + docket.docketH(), sh));
            for (float slide : new float[]{0.25f, 0.5f, 0.75f, 1.0f}) {
                var pose = AppleInventoryCrewDocket.solvePaperPose(docket, slide, 0, true);
                int minLeft = AppleInventoryCrewDocket.solveStripAvoidMinLeft(docket, pose,
                        centered.top(), centered.bottom());
                StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 19, trayScale, minLeft);
                assertTrue(strip.left() >= minLeft);
                assertTrue(strip.right() <= sw - 10);
                if (minLeft <= centered.left()) assertEquals(centered, strip);
                if (slide == 1.0f && sw <= 480) {
                    assertTrue(strip.left() > centered.left());
                    assertTrue(strip.left() > docket.docketX() + docket.docketW());
                    if (sw == 480) assertEquals(centered.width(), strip.width());
                    if (sw <= 427) assertTrue(strip.width() < centered.width());
                }
                int lastX = strip.cardScreenX(18, strip.maxScrollPx());
                assertEquals(strip.viewportRight(), lastX + AppleInventoryPlayerStrip.CARD_WIDTH);
                assertTrue(strip.containsInViewport(lastX, strip.viewportTop()));
            }
        }
    }

    @Test
    void narrowRowReservesStampAlbumEvenWhenFewerThanThreeSeatsFit() {
        StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(320, 240, 142, 19, 0.75f, 160);
        assertTrue(strip.left() >= 160);
        assertTrue(strip.right() <= 320 - Math.round(86 * 0.75f));
        assertTrue(strip.viewportWidth() >= AppleInventoryPlayerStrip.CARD_WIDTH);
        assertTrue(strip.scrollable());
    }

    @Test
    void proximitySnapAndExponentialDampingBehaveDeterministically() {
        int maxScroll = 250;
        // Magnetic ends
        assertEquals(0.0f, AppleInventoryPlayerStrip.computeSnapTarget(7.0f, maxScroll), 0.001f);
        assertEquals(250.0f, AppleInventoryPlayerStrip.computeSnapTarget(244.0f, maxScroll), 0.001f);
        // Nearest half-plaque / full-plaque quantum (CARD_PITCH * 0.5f = 19px)
        assertEquals(76.0f, AppleInventoryPlayerStrip.computeSnapTarget(72.0f, maxScroll), 0.001f);
        assertEquals(57.0f, AppleInventoryPlayerStrip.computeSnapTarget(60.0f, maxScroll), 0.001f);

        // Lightweight mode snaps immediately without interpolation lag
        assertEquals(96.0f, AppleInventoryPlayerStrip.stepDampedScroll(0.0f, 96.0f, 0.016f, true), 0.001f);

        // Animated mode approaches smoothly and monotonically
        float cur = 0.0f;
        for (int frame = 0; frame < 30; frame++) {
            float next = AppleInventoryPlayerStrip.stepDampedScroll(cur, 96.0f, 0.016f, false);
            assertTrue(next >= cur && next <= 96.0f);
            cur = next;
        }
        assertEquals(96.0f, cur, 0.5f);
    }
}
