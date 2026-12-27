package com.habitrain.core.client.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LightMotionTest {
    @Test
    void boardingUsesOneContinuousEnvelopeUpToTheExistingWelcomeRelay() {
        assertEquals(0, LightMotion.boardingAlpha(0, -1, false));
        assertEquals(1, LightMotion.boardingAlpha(0, -1, true));
        assertEquals(0.75f, LightMotion.boardingAlpha(280, -1, false));
        assertEquals(1, LightMotion.boardingAlpha(420, -1, false));
        assertEquals(0.25f, LightMotion.boardingAlpha(5200, 200, false));
        assertEquals(0, LightMotion.boardingAlpha(5200, RoundStartRelayController.REDUCED_MOTION_REVEAL_AT_MILLIS, false));
    }

    @Test
    void settlementIsLegibleAtStampAndFadesImmediatelyOnExit() {
        assertEquals(0, LightMotion.settlementAlpha(0, -800));
        assertEquals(0.75f, LightMotion.settlementAlpha(230, -800));
        for (long age : new long[]{400, 1300, 3000, 4750}) {
            assertEquals(1, LightMotion.settlementAlpha(age, 0));
            assertEquals(0.25f, LightMotion.settlementAlpha(age, 290));
            assertEquals(0, LightMotion.settlementAlpha(age, 580));
        }
    }

    @Test
    void stampStartsAtTheEndOfTheFadeAndLateMvpDataGetsItsOwnReveal() {
        var light = GameEndTransitionScreen.LIGHT_TIMING;
        var full = GameEndTransitionScreen.FULL_TIMING;
        long start = 15000L;
        assertEquals(400, light.stampAt());
        assertEquals(1, LightMotion.settlementAlpha(light.stampAt(), 0));
        assertEquals(full.stampAt(), light.ticketTime(light.stampAt()));
        assertEquals(start + 1300, light.mvpStart(start, start));
        assertEquals(start + 3000, light.earliestExit(start, false, 0));
        assertEquals(start + 4750, light.earliestExit(start, true, start));
        assertEquals(650, light.exitMillis());
        long late = start + 7800;
        assertEquals(late, light.mvpStart(start, late));
        assertEquals(late + 3450, light.earliestExit(start, true, late));
    }

    @Test
    void fullSettlementKeepsTheOriginalDeadlinesAndClock() {
        var full = GameEndTransitionScreen.FULL_TIMING;
        assertEquals(3750, full.stampAt());
        assertEquals(3210, full.ticketTime(3210));
        assertEquals(4650, full.mvpStart(0, 0));
        assertEquals(6350, full.earliestExit(0, false, 0));
        assertEquals(11550, full.earliestExit(0, true, 0));
        assertEquals(4000, full.exitMillis());
    }

    @Test
    void waitingTicketFadesFromItsActualOpeningPoseAtBothFrameRates() {
        for (int fps : new int[]{20, 60}) {
            for (int age : new int[]{0, 35, 190}) {
                var exit = new InGameInventoryChoreography();
                float in = LightMotion.enter(age, 190);
                float alpha = LightMotion.waitingAlpha(in, 0);
                assertTrue(exit.beginExit(false));
                assertEquals(alpha, LightMotion.waitingAlpha(in, exit.exitProgress()));
                int frames = 0;
                while (!exit.isExitComplete() && frames++ < fps) {
                    exit.step(1f / fps, false, true);
                    float next = LightMotion.waitingAlpha(in, exit.exitProgress());
                    assertTrue(next < alpha && next >= 0);
                    alpha = next;
                }
                assertEquals(0, alpha, 0.001f);
                assertEquals(fps == 20 ? 3 : 8, frames);
            }
        }
    }

    @Test
    void secondCloseOrDisabledEffectsBypassTheDeferredExit() {
        var exit = new InGameInventoryChoreography();
        assertTrue(exit.beginExit(false));
        assertFalse(exit.beginExit(false));
        assertTrue(exit.isExitComplete());
        exit.cancelExit();
        assertFalse(exit.beginExit(true));
        assertTrue(exit.isExitComplete());
    }

    @Test
    void shortPanelsAndDrawersStayMonotoneAtLowFrameRates() {
        float last = -150;
        for (long ms = 0; ms <= 250; ms += 50) {
            float y = LightMotion.hangingPanelY(-150, ms, -1);
            assertTrue(y >= last && y <= 0);
            last = y;
        }
        assertEquals(0, last);
        assertEquals(-150, LightMotion.hangingPanelY(-150, 500, 160));
        var slow = new NocturnalMotion.Spring1D(0);
        var fast = new NocturnalMotion.Spring1D(0);
        float first = LightMotion.approach(slow, 1, 0.05f);
        assertTrue(first > 0 && first < 1);
        for (int i = 0; i < 3; i++) LightMotion.approach(fast, 1, 1 / 60f);
        assertEquals(first, fast.pos(), 0.0001f);
        assertEquals(0, slow.vel());
        assertTrue(LightMotion.approach(slow, 0, 0.05f) < first);
    }

    @Test
    void rapidCloseAndSwitchNeverRestartTheInventory() {
        var inventory = new InGameInventoryChoreography();
        inventory.step(0.035f, false, true);
        float partial = inventory.hotbarAlpha();
        assertTrue(inventory.beginExit(false));
        assertEquals(partial, inventory.hotbarAlpha());
        inventory.step(0.02f, false, true);
        assertTrue(inventory.hotbarAlpha() < partial);
        inventory.cancelExit();
        inventory.step(0.02f, false, false);
        assertEquals(1, inventory.shopTicketAlpha(40));
    }

    @Test
    void inventoryFadesTogetherWithoutMovingSlotsOrDelayingLastItem() {
        var inventory = new InGameInventoryChoreography();
        inventory.reset(false);
        inventory.step(0.05f, false, true);
        float partial = inventory.hotbarAlpha();
        assertTrue(partial > 0 && partial < 1);
        assertEquals(partial, inventory.shopTicketAlpha(40));
        assertEquals(partial, inventory.trayBookAlpha());
        assertEquals(partial, inventory.docketAlphaMultiplier());
        assertEquals(0, inventory.hotbarOffsetYPx());
        assertEquals(0, inventory.shopTicketExtraOffsetY(40));
        inventory.step(0.06f, false, true);
        inventory.step(0.06f, false, true);
        assertEquals(1, inventory.hotbarAlpha());
        assertTrue(inventory.beginExit(false));
        inventory.step(0.05f, false, true);
        assertTrue(inventory.hotbarAlpha() < 1 && inventory.hotbarAlpha() > 0);
        inventory.step(0, true, true);
        assertTrue(inventory.isExitComplete());
    }
}
