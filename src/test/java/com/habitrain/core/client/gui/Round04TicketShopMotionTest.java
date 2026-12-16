package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.AppleInventoryCrewDocket.DocketGeometry;
import com.habitrain.core.client.gui.TicketShopMotion.DenyShakeState;
import com.habitrain.core.client.gui.TicketShopMotion.PostmarkKind;
import com.habitrain.core.client.gui.TicketShopMotion.PostmarkLayout;
import com.habitrain.core.client.gui.TicketShopMotion.PunchTearState;
import com.habitrain.core.client.gui.TicketShopMotion.TooltipBox;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class Round04TicketShopMotionTest {

    @Test
    void phaseSeparatedBuyPunchTearEliminatesDoublePriceOverlapAndSpringsFreshStubAfterTear() {
        assertEquals(240L, TicketShopMotion.PUNCH_TEAR_MS);
        assertEquals(90L, TicketShopMotion.PUNCH_FLASH_MS);

        // Phase A (t in [0.00, 0.46]): replacement lower stub MUST remain strictly hidden (alpha == 0.0f)
        for (float t = 0.00f; t <= 0.46f; t += 0.02f) {
            PunchTearState s = TicketShopMotion.evaluateBuyPunch(t, false);
            assertTrue(s.active());
            assertEquals(0.0f, s.freshLowerStubAlpha(), 1.0e-6f,
                    "Replacement lower stub must remain 0.0 alpha during tear-off phase at t=" + t);
        }

        // Exact detachment onset (t = 0.08): detached stub starts +2px -> +11px fall from +2.0px
        PunchTearState atShear = TicketShopMotion.evaluateBuyPunch(0.08f, false);
        assertEquals(2.0f, atShear.detachedStubDropPx(), 1.0e-3f);
        assertEquals(1.0f, atShear.detachedStubAlpha(), 1.0e-3f);
        assertEquals(0.0f, atShear.freshLowerStubAlpha(), 1.0e-6f);

        // Keyframe r04_01 (t = 0.38f): open dark torn gap with ZERO double-printed "130" overlap!
        PunchTearState midKeyframe = TicketShopMotion.evaluateBuyPunch(0.38f, false);
        assertTrue(midKeyframe.active());
        assertEquals(0.0f, midKeyframe.freshLowerStubAlpha(), 1.0e-6f,
                "freshLowerStubAlpha must be strictly 0.0f at t=0.38f so lower stub cavity stays dark");
        assertTrue(midKeyframe.detachedStubAlpha() > 0.45f,
                "detachedStubAlpha must exceed 0.45f at t=0.38f: " + midKeyframe.detachedStubAlpha());
        assertTrue(midKeyframe.detachedStubDropPx() >= 4.5f,
                "detachedStubDropPx must be >= 4.5px at t=0.38f: " + midKeyframe.detachedStubDropPx());
        assertTrue(midKeyframe.detachedStubTiltDeg() > 3.0f && midKeyframe.detachedStubTiltDeg() <= 4.5f,
                "detachedStubTiltDeg must tilt decisively toward +4.5 deg at t=0.38f: " + midKeyframe.detachedStubTiltDeg());
        assertTrue(midKeyframe.punchFlash() > 0.50f,
                "Warm 2700K tungsten punch glint must be vivid at t=0.38f: " + midKeyframe.punchFlash());

        // Monotonic detached drop (+2px -> +11px) & fade (1.0 -> 0.0) across t in [0.08, 0.52]
        float prevDrop = 2.0f;
        float prevDetachedAlpha = 1.0f;
        for (float t = 0.10f; t <= 0.52f; t += 0.02f) {
            PunchTearState s = TicketShopMotion.evaluateBuyPunch(t, false);
            assertTrue(s.detachedStubDropPx() >= prevDrop - 1.0e-4f, "Detached drop must be monotonic at t=" + t);
            assertTrue(s.detachedStubAlpha() <= prevDetachedAlpha + 1.0e-4f, "Detached fade must be monotonic at t=" + t);
            prevDrop = s.detachedStubDropPx();
            prevDetachedAlpha = s.detachedStubAlpha();
        }
        PunchTearState atDetachEnd = TicketShopMotion.evaluateBuyPunch(0.52f, false);
        assertEquals(11.0f, atDetachEnd.detachedStubDropPx(), 1.0e-3f);
        assertEquals(4.5f, atDetachEnd.detachedStubTiltDeg(), 1.0e-3f);
        assertEquals(0.0f, atDetachEnd.detachedStubAlpha(), 1.0e-4f);

        // Phase B (t in [0.48, 1.00)): fresh replacement lower stub springs +5px -> 0px with 0.0 -> 1.0 alpha & gilt flash
        float minFreshOffsetY = 5.0f;
        float maxGiltFlash = 0.0f;
        for (float t = 0.50f; t < 0.99f; t += 0.02f) {
            PunchTearState s = TicketShopMotion.evaluateBuyPunch(t, false);
            assertTrue(s.freshLowerStubAlpha() > 0.0f);
            minFreshOffsetY = Math.min(minFreshOffsetY, s.freshLowerStubOffsetY());
            maxGiltFlash = Math.max(maxGiltFlash, s.giltRimFlash());
        }
        assertTrue(minFreshOffsetY < -0.05f,
                "Fresh lower stub +5px -> 0px 2nd-order spring rebound must exhibit crisp micro-overshoot: " + minFreshOffsetY);
        assertTrue(maxGiltFlash > 0.65f, "Fresh stub rebound must trigger warm gilt rim flash");
        assertEquals(1.0f, TicketShopMotion.evaluateBuyPunch(0.96f, false).freshLowerStubAlpha(), 1.0e-3f);

        // Completed at >= 240ms
        PunchTearState finished = TicketShopMotion.evaluateBuyPunchElapsed(240L, false);
        assertFalse(finished.active());
        assertEquals(1.0f, finished.freshLowerStubAlpha(), 1.0e-5f);
        assertEquals(0.0f, finished.detachedStubAlpha(), 1.0e-5f);

        // F6 low-motion mode: zero displacement, zero detached stub, intact static lower stub
        for (float t = 0.05f; t < 0.95f; t += 0.15f) {
            PunchTearState f6 = TicketShopMotion.evaluateBuyPunch(t, true);
            assertEquals(1.0f, f6.freshTicketScale(), 1.0e-6f);
            assertEquals(0.0f, f6.freshTicketOffsetY(), 1.0e-6f);
            assertEquals(1.0f, f6.freshLowerStubAlpha(), 1.0e-6f);
            assertEquals(0.0f, f6.freshLowerStubOffsetY(), 1.0e-6f);
            assertEquals(0.0f, f6.notchIndentPx(), 1.0e-6f);
            assertEquals(0.0f, f6.detachedStubDropPx(), 1.0e-6f);
            assertEquals(0.0f, f6.detachedStubTiltDeg(), 1.0e-6f);
            assertEquals(0.0f, f6.detachedStubAlpha(), 1.0e-6f);
        }
    }

    @Test
    void denyShakeFollowsUnderdampedDecaySynchronizesCoinPlaqueAndZeroesDisplacementUnderF6() {
        assertEquals(320L, TicketShopMotion.DENY_SHAKE_MS);
        assertEquals(200L, TicketShopMotion.DENY_F6_HIGHLIGHT_MS);
        assertEquals(0xFFE86A64, TicketShopMotion.CORAL_DENY_ARGB);

        float[] quarterWavePeaks = new float[6];
        for (int k = 0; k < 6; k++) {
            float tPeak = (2 * k + 1) / 12.0f;
            DenyShakeState s = TicketShopMotion.evaluateDenyShake(tPeak, false);
            assertTrue(s.active());
            float expected = 4.5f * (float) Math.exp(-6.5 * tPeak) * ((k % 2 == 0) ? 1.0f : -1.0f);
            assertEquals(expected, s.offsetX(), 1.0e-4f);
            assertEquals(0.52f * expected, s.coinPlaqueDx(), 1.0e-4f);
            assertTrue(s.coralRimFlash() > 0.0f && s.coinCoralFlash() > 0.0f);
            quarterWavePeaks[k] = Math.abs(s.offsetX());
        }
        for (int k = 1; k < quarterWavePeaks.length; k++) {
            assertTrue(quarterWavePeaks[k] < quarterWavePeaks[k - 1],
                    "Underdamped horizontal shake peaks must decay strictly monotonically");
        }

        assertFalse(TicketShopMotion.evaluateDenyShakeElapsed(320L, false).active());

        for (long ms = 0L; ms < 320L; ms += 20L) {
            DenyShakeState f6 = TicketShopMotion.evaluateDenyShakeElapsed(ms, true);
            assertEquals(0.0f, f6.offsetX(), 1.0e-6f, "F6 low-motion must enforce 0px card shake at " + ms + "ms");
            assertEquals(0.0f, f6.coinPlaqueDx(), 1.0e-6f, "F6 low-motion must enforce 0px coin shake at " + ms + "ms");
            if (ms < 200L) {
                assertTrue(f6.active() && f6.coralRimFlash() > 0.60f,
                        "F6 static coral border highlight must stay visible during 0..200ms");
            } else {
                assertFalse(f6.active(), "F6 static coral border highlight must expire cleanly at 200ms");
                assertEquals(0.0f, f6.coralRimFlash(), 1.0e-6f);
            }
        }
    }

    @Test
    void angledWetInkPostmarkSealsNeverOverlapLowerPriceStubTitleBandOrCrewDocketAcrossScales() {
        float cardW = TicketShopLayout.CARD_WIDTH;   // 48
        float cardH = TicketShopLayout.CARD_HEIGHT;  // 52
        float perfY = cardH - 14.0f;                 // 38
        float priceDigitsTopY = perfY + 3.0f;        // 41

        int[][] offers = {
                {200, 140, 0},
                {200, 50, 0},
                {200, 250, 0},
                {100, 350, 0},
                {150, 488, 1}
        };

        for (double guiScale : new double[]{3.0, 4.0}) {
            for (int[] offer : offers) {
                int base = offer[0];
                int effective = offer[1];
                boolean cipher = offer[2] == 1;
                String label = TicketShopMotion.formatPostmarkLabel(base, effective, cipher);
                int approxRawPixelW = label.length() * 6;

                PostmarkLayout pm = TicketShopMotion.solvePostmarkLayout(
                        cardW, cardH, perfY, base, effective, cipher, approxRawPixelW, guiScale);
                assertNotNull(pm);
                assertEquals(-11.0f, pm.angleDeg(), 1.0e-5f);

                if (cipher) {
                    assertEquals(PostmarkKind.CIPHER, pm.kind());
                    assertEquals(0xFF9E6FD4, pm.inkArgb());
                    assertEquals("??%", pm.label());
                } else if (effective < base) {
                    assertEquals(PostmarkKind.DISCOUNT, pm.kind());
                    assertEquals(0xFF3DAE7B, pm.inkArgb());
                } else {
                    assertEquals(PostmarkKind.SURCHARGE, pm.kind());
                    assertEquals(0xFFC84B44, pm.inkArgb());
                }

                String ctx = "scale=" + guiScale + " label=" + label;
                assertTrue(pm.aabbTop() >= 12.0f,
                        "Postmark top " + pm.aabbTop() + " must clear 12px top item-title band (" + ctx + ")");
                assertTrue(pm.aabbBottom() <= perfY - 1.5f,
                        "Postmark bottom " + pm.aabbBottom() + " must stay strictly above perfY=" + perfY + " (" + ctx + ")");
                assertTrue(pm.aabbBottom() < priceDigitsTopY - 4.0f,
                        "Postmark must NEVER overlap 1.0f price digits at y=" + priceDigitsTopY + " (" + ctx + ")");
                assertTrue(pm.aabbLeft() >= 1.0f && pm.aabbRight() <= cardW - 1.0f,
                        "Postmark AABB [" + pm.aabbLeft() + ".." + pm.aabbRight() + "] must stay inside 48px card (" + ctx + ")");
            }
        }

        int leftReserve480 = AppleInventoryCrewDocket.solveShopLeftReserve(480, 270, 4.0, true);
        TicketShopLayout shop480 = TicketShopLayout.fitWithLeftReserve(480, 270, 11, true, leftReserve480).orElseThrow();
        DocketGeometry docket480 = AppleInventoryCrewDocket.solveDocketBounds(
                480, 270, 4.0, (480 - 176) / 2, shop480.hotbarY(), shop480.left(), Integer.MAX_VALUE, true, 4, 2);
        PostmarkLayout pm480 = TicketShopMotion.solvePostmarkLayout(cardW, cardH, perfY, 200, 140, false, 24, 4.0);
        assertNotNull(pm480);
        float screenStampLeft = shop480.cardX(0) + pm480.aabbLeft();
        int docketRight = docket480.docketX() + docket480.docketW();
        assertTrue(screenStampLeft >= docketRight + 20.0f,
                "480x270 column-0 postmark must stay well clear of pinned CrewDocket: "
                        + screenStampLeft + " vs " + docketRight);
    }

    @Test
    void r04D2HoveringRow0Col1RevolverIn11ItemShopAt640x360ClearsBothHoveredTicketAndCenterHotbar() {
        int screenW = 640;
        int screenH = 360;
        int hotbarX = (screenW - 176) / 2; // 232
        int hotbarW = 176;
        int hotbarH = TicketShopLayout.HOTBAR_HEIGHT; // 32
        int leftReserve = AppleInventoryCrewDocket.solveShopLeftReserve(screenW, screenH, 3.0, true);

        for (boolean roleSel : new boolean[]{false, true}) {
            TicketShopLayout shop = TicketShopLayout.fitWithLeftReserve(
                    screenW, screenH, 11, roleSel, leftReserve).orElseThrow();
            int slot1X = shop.cardX(1); // row 0, col 1 ("左轮手枪")
            int slot1Y = shop.cardY(1, 0);
            int cardW = shop.cardWidth();
            int cardH = shop.cardHeight();
            int hotbarY = shop.hotbarTop();

            for (int[] tipSz : new int[][]{{158, 78}, {178, 86}, {198, 96}}) {
                TooltipBox box = TicketShopMotion.solveTooltipPlacement(
                        screenW, screenH,
                        slot1X, slot1Y, cardW, cardH,
                        tipSz[0], tipSz[1],
                        shop, leftReserve);

                String ctx = "roleSel=" + roleSel + " tip=" + tipSz[0] + "x" + tipSz[1]
                        + " box=[" + box.x() + ".." + box.right() + ", " + box.y() + ".." + box.bottom() + "]"
                        + " hotbar=[" + hotbarX + ".." + (hotbarX + hotbarW) + ", " + hotbarY + ".." + (hotbarY + hotbarH) + "]";
                assertEquals(slot1X + cardW + 6, box.x(),
                        "Row 0 col 1 requisition card must anchor side-first to RIGHT of hovered ticket: " + ctx);
                assertFalse(box.overlapsRect(slot1X, slot1Y, cardW, cardH),
                        "Requisition card must have zero intersection with hovered ticket: " + ctx);
                assertFalse(box.overlapsRect(hotbarX, hotbarY, hotbarW, hotbarH),
                        "Requisition card must have ZERO intersection with center 176x32 brass hotbar: " + ctx);
                assertTrue(box.x() >= leftReserve,
                        "Requisition card must stay completely clear of pinned left CrewDocket: " + ctx);
                assertTrue(box.x() >= 6 && box.y() >= 6 && box.right() <= screenW - 6 && box.bottom() <= screenH - 6,
                        "Requisition card must clamp within [6, 634] x [6, 354]: " + ctx);
            }
        }
    }

    @Test
    void requisitionHoverCardClampsWithinViewportMarginsAndClearsHoveredCardAndHotbarAcross640x360And480x270() {
        int[][] viewports = {
                {640, 360, 3},
                {480, 270, 4}
        };
        int[][] tooltipSizes = {
                {154, 78},
                {186, 88},
                {204, 98}
        };

        for (int[] vp : viewports) {
            int screenW = vp[0];
            int screenH = vp[1];
            double guiScale = vp[2];
            int hotbarX = (screenW - 176) / 2;
            int leftReserve = AppleInventoryCrewDocket.solveShopLeftReserve(screenW, screenH, guiScale, true);

            for (int count : new int[]{4, 11, 18}) {
                for (boolean roleSel : new boolean[]{false, true}) {
                    TicketShopLayout shop = TicketShopLayout.fitWithLeftReserve(
                            screenW, screenH, count, roleSel, leftReserve).orElseThrow();
                    int visibleSlots = Math.min(count, shop.columns() * shop.rows());

                    for (int idx = 0; idx < visibleSlots; idx++) {
                        int cardX = shop.cardX(idx);
                        int cardY = shop.cardY(idx, 0);
                        int cardW = shop.cardWidth();
                        int cardH = shop.cardHeight();

                        for (int[] tipSz : tooltipSizes) {
                            TooltipBox box = TicketShopMotion.solveTooltipPlacement(
                                    screenW, screenH,
                                    cardX, cardY, cardW, cardH,
                                    tipSz[0], tipSz[1],
                                    shop, leftReserve);

                            String ctx = screenW + "x" + screenH + " count=" + count + " roleSel=" + roleSel
                                    + " slot=" + idx + " tip=" + tipSz[0] + "x" + tipSz[1];
                            assertTrue(box.x() >= 6, "Tooltip left < 6 (" + box.x() + "): " + ctx);
                            assertTrue(box.y() >= 6, "Tooltip top < 6 (" + box.y() + "): " + ctx);
                            assertTrue(box.right() <= screenW - 6,
                                    "Tooltip right > screenW-6 (" + box.right() + "): " + ctx);
                            assertTrue(box.bottom() <= screenH - 6,
                                    "Tooltip bottom > screenH-6 (" + box.bottom() + "): " + ctx);
                            assertFalse(box.overlapsRect(cardX, cardY, cardW, cardH),
                                    "Tooltip [" + box.x() + "," + box.y() + "," + box.width() + "," + box.height()
                                            + "] must not occlude hovered ticket [" + cardX + "," + cardY + "]: " + ctx);
                            if (screenW >= 640) {
                                assertFalse(box.overlapsRect(hotbarX, shop.hotbarTop(), 176, TicketShopLayout.HOTBAR_HEIGHT),
                                        "640x360 tooltip must NEVER overlap center 176x32 hotbar: " + ctx);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void ticketShopItemMixinEliminatesRaw0xE0100010FallbackBoxAndHooksClickCallback() throws Exception {
        Path mixinSource = Path.of("src/main/java/com/habitrain/core/client/mixin/TicketShopItemMixin.java");
        if (Files.isRegularFile(mixinSource)) {
            String src = Files.readString(mixinSource, StandardCharsets.UTF_8);
            assertFalse(src.contains("0xE0100010"),
                    "TicketShopItemMixin must not render raw 0xE0100010 fallback tooltip boxes");
            assertTrue(src.contains("AppleShopPriceDisplay.renderClassicPricePill("),
                    "TicketShopItemMixin must delegate classic price display to AppleShopPriceDisplay.renderClassicPricePill");
            assertTrue(src.contains("habitrain$onShopItemPressed("),
                    "TicketShopItemMixin must forward StoreItemWidget presses to TicketShopRenderer.ScreenAccess");
        }
    }
}
