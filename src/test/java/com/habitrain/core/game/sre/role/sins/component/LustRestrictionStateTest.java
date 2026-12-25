package com.habitrain.core.game.sre.role.sins.component;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LustRestrictionStateTest {
    private static final UUID VICTIM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @AfterEach
    void resetServiceTables() {
        LustRestrictionService.resetTablesForTest();
    }

    @Test void hidesOnlyEliminatedPlayersWhileAtLeastOneEffectiveLustExists() {
        var round = new LustRestrictionState();
        assertFalse(round.hidden(VICTIM, true));
        round.died(VICTIM);
        assertTrue(round.hidden(VICTIM, true));
        assertFalse(round.hidden(VICTIM, false));
        assertFalse(round.hidden(OTHER, true));
    }

    @Test void exemptionSurvivesRepeatedRejudgementAndReplacementEntityWithTheSameUuid() {
        var round = new LustRestrictionState();
        round.died(VICTIM);
        assertTrue(round.exempt(VICTIM));
        for (int tick = 0; tick < 300; tick++) {
            UUID reconnected = UUID.fromString(VICTIM.toString());
            round.died(reconnected);
            assertFalse(round.hidden(reconnected, true));
        }
        round.died(OTHER);
        assertTrue(round.hidden(OTHER, true));
    }

    @Test void sourceDisappearanceAndReturnDoNotResetThisDeathsExemption() {
        var round = new LustRestrictionState();
        round.died(VICTIM);
        round.exempt(VICTIM);
        assertFalse(round.hidden(VICTIM, false));
        assertFalse(round.hidden(VICTIM, true));
    }

    @Test void deathNumbersArePerVictimAndOnlyAdvanceAfterRevival() {
        var round = new LustRestrictionState();
        round.died(VICTIM);
        round.exempt(VICTIM);
        round.died(OTHER);
        round.died(VICTIM);
        assertEquals(1, round.deathNumber(VICTIM));
        assertEquals(1, round.deathNumber(OTHER));
        assertTrue(round.isExempt(VICTIM));
        round.revived(VICTIM);
        round.revived(VICTIM);
        assertEquals(0, round.deathNumber(VICTIM));
        assertFalse(round.exempt(VICTIM));
        round.died(VICTIM);
        assertEquals(2, round.deathNumber(VICTIM));
        assertFalse(round.isExempt(VICTIM));
        assertTrue(round.hidden(VICTIM, true));
    }

    @Test void rejudgingAtARestDestinationKeepsTheOriginalMatchesExemption() {
        LustRestrictionService.recordDeath(Level.NETHER, VICTIM);
        assertTrue(LustRestrictionService.markExemptId(VICTIM));
        LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM);
        assertTrue(LustRestrictionService.isExemptId(VICTIM));
        assertTrue(LustRestrictionService.clearDeathOnRevival(VICTIM));
        LustRestrictionService.recordDeath(Level.NETHER, VICTIM);
        assertFalse(LustRestrictionService.isExemptId(VICTIM));
    }

    @Test void recoveryLosingTheDeathClaimDoesNotRequireARoundAtTheDestination() {
        LustRestrictionService.recordDeath(Level.NETHER, VICTIM);
        assertTrue(LustRestrictionService.markExemptId(VICTIM));
        // The event has won the claim. The scanner must not dereference an absent lobby round.
        assertFalse(LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM, true));
        assertFalse(LustRestrictionService.recordDeath(Level.NETHER, VICTIM, true));
        assertTrue(LustRestrictionService.isConfirmedDeadId(VICTIM));
        assertTrue(LustRestrictionService.isExemptId(VICTIM));
        assertTrue(LustRestrictionService.clearDeathOnRevival(VICTIM));
        assertTrue(LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM, true));
        assertFalse(LustRestrictionService.isExemptId(VICTIM));
    }

    @Test void eventAndScanCannotBothClaimTheSameDeath() throws Exception {
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CyclicBarrier(2);
            var event = pool.submit(() -> {
                start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM, false);
            });
            var scan = pool.submit(() -> {
                start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM, true);
            });
            assertNotEquals(event.get(), scan.get());
            assertTrue(LustRestrictionService.isConfirmedDeadId(VICTIM));
            assertTrue(LustRestrictionService.clearDeathOnRevival(VICTIM));
            assertFalse(LustRestrictionService.clearDeathOnRevival(VICTIM));
        }
    }

    @Test void genuineRevivalInvalidatesExemptionBeforeNextDeath() {
        var round = new LustRestrictionState();
        round.died(VICTIM);
        round.exempt(VICTIM);
        round.revived(VICTIM);
        assertFalse(round.isDead(VICTIM));
        assertFalse(round.isExempt(VICTIM));
        round.died(VICTIM);
        assertTrue(round.hidden(VICTIM, true));
    }

    @Test void newRoundHasNoOfflinePlayersDeathOrExemption() {
        var oldRound = new LustRestrictionState();
        oldRound.died(VICTIM);
        oldRound.exempt(VICTIM);
        var newRound = new LustRestrictionState();
        assertFalse(newRound.isDead(VICTIM));
        assertFalse(newRound.isExempt(VICTIM));
        newRound.died(VICTIM);
        assertTrue(newRound.hidden(VICTIM, true));
    }

    @Test void clearingALivingPlayerCannotExemptAFutureDeath() {
        var round = new LustRestrictionState();
        assertFalse(round.exempt(VICTIM));
        round.died(VICTIM);
        assertTrue(round.hidden(VICTIM, true));
    }

    @Test void serviceQueriesAndRevivalWithoutRecordedDeathNeverPassNullMatchKeyToConcurrentHashMap() {
        assertFalse(LustRestrictionService.isConfirmedDeadId(null));
        assertFalse(LustRestrictionService.isConfirmedDeadId(VICTIM));
        assertFalse(LustRestrictionService.clearDeathOnRevival(null));
        assertFalse(LustRestrictionService.clearDeathOnRevival(VICTIM));
        assertFalse(LustRestrictionService.markExemptId(null));
        assertFalse(LustRestrictionService.markExemptId(VICTIM));
        assertFalse(LustRestrictionService.isExemptId(null));
        assertFalse(LustRestrictionService.isExemptId(VICTIM));

        LustRestrictionService.recordDeath(Level.OVERWORLD, VICTIM);
        assertTrue(LustRestrictionService.isConfirmedDeadId(VICTIM));
        assertTrue(LustRestrictionService.markExemptId(VICTIM));
        assertTrue(LustRestrictionService.isExemptId(VICTIM));
        assertTrue(LustRestrictionService.clearDeathOnRevival(VICTIM));
        assertFalse(LustRestrictionService.isConfirmedDeadId(VICTIM));
        assertFalse(LustRestrictionService.isExemptId(VICTIM));
    }

    @Test void timedDeathRestrictionLasts15SecondsAndNeverRefreshesOnRepeatedCalls() {
        var round = new LustRestrictionState();
        long deathTick = 1000L;
        long expiryTick = deathTick + LustPolicy.DEATH_HIDE_TICKS;
        assertEquals(300, LustPolicy.DEATH_HIDE_TICKS);

        round.died(VICTIM, expiryTick);
        assertTrue(round.hidden(VICTIM, true, deathTick));
        assertTrue(round.hidden(VICTIM, true, expiryTick - 1L));
        assertFalse(round.hidden(VICTIM, true, expiryTick));
        assertFalse(round.hidden(VICTIM, false, deathTick + 20L));

        // Repeated died() during the same death must never extend the 15s timer
        round.died(VICTIM, expiryTick + 500L);
        assertEquals(expiryTick, round.expiresAtTick(VICTIM));
        assertFalse(round.hidden(VICTIM, true, expiryTick));

        // Notification deduplication fires once per death cycle and resets only after genuine revival
        assertTrue(round.markNotifiedHidden(VICTIM));
        assertFalse(round.markNotifiedHidden(VICTIM));
        assertTrue(round.hasNotifiedHidden(VICTIM));

        round.revived(VICTIM);
        assertFalse(round.hasNotifiedHidden(VICTIM));
        round.died(VICTIM, 2000L + LustPolicy.DEATH_HIDE_TICKS);
        assertTrue(round.hidden(VICTIM, true, 2000L));
        assertTrue(round.markNotifiedHidden(VICTIM));
    }

    @Test void dyingWithoutEffectiveLustNeverAppliesRestrictionLater() {
        var round = new LustRestrictionState();
        round.died(VICTIM, LustRestrictionState.NO_RESTRICTION);
        assertTrue(round.isDead(VICTIM));
        assertFalse(round.hidden(VICTIM, true, 500L));
        assertFalse(round.hidden(VICTIM, true, 0L));
    }
}
