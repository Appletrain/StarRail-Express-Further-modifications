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

                    // 2. Zero collision with bottom-right TicketMenuTray closed stamp album (76x22 + 6 margin)
                    int stampAlbumLeft = sw - Math.round(82.0f * trayScale);
                    int stampAlbumTop = sh - Math.round(28.0f * trayScale);
                    boolean overlapsTray = strip.right() > stampAlbumLeft && strip.bottom() > stampAlbumTop;
                    assertFalse(overlapsTray, "PlayerStrip must never collide with bottom-right stamp album: " + ctx);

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

                    // 4. N + 0.5 half-exposed plaque invariant when overflowing
                    if (players > strip.maxFullSlots()) {
                        assertTrue(strip.scrollable(), ctx);
                        assertTrue(strip.maxScrollPx() > 0, ctx);
                        int peekIdx = strip.maxFullSlots();
                        int peekX = strip.cardScreenX(peekIdx, 0);
                        int exposedPx = strip.viewportRight() - peekX;
                        assertEquals(AppleInventoryPlayerStrip.CARD_WIDTH / 2, exposedPx,
                                "Overflow plaque must expose exact half width (14px) as scroll affordance: " + ctx);
                    } else {
                        assertFalse(strip.scrollable(), ctx);
                        assertEquals(0, strip.maxScrollPx(), ctx);
                    }
                }
            }
        }
    }

    @Test
    void proximitySnapAndExponentialDampingBehaveDeterministically() {
        int maxScroll = 250;
        // Magnetic ends
        assertEquals(0.0f, AppleInventoryPlayerStrip.computeSnapTarget(7.0f, maxScroll), 0.001f);
        assertEquals(250.0f, AppleInventoryPlayerStrip.computeSnapTarget(244.0f, maxScroll), 0.001f);
        // Nearest half-plaque / full-plaque quantum (16px)
        assertEquals(64.0f, AppleInventoryPlayerStrip.computeSnapTarget(61.0f, maxScroll), 0.001f);
        assertEquals(48.0f, AppleInventoryPlayerStrip.computeSnapTarget(51.0f, maxScroll), 0.001f);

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
