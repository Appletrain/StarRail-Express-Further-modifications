package com.habitrain.core.client.gui;

import com.habitrain.core.network.GameEndTransitionPayload;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure JUnit 5 verification suite for Round 09 (Module 8):
 * <ul>
 *   <li>{@link GameEndTransitionScreen#computeBackdropCover} live-lobby visibility curve across {@code burn in [0, 1]}
 *       and exact Act IV burn-through keyframes ({@code burn = 52%} at {@code 2272ms}, {@code burn = 42%} at {@code 2027ms});</li>
 *   <li>{@link TicketFire} strict zero-particle gate under {@code F6} reduced motion, including immediate purge of
 *       all live ember/ash/smoke particles and point lights when {@code F6} is toggled mid-burn;</li>
 *   <li>{@code F6} reduced-motion suppression of the final glint on the portrait and station badge;</li>
 *   <li>Act II Passenger/Vigilante gilt-sheen vs. Killer viscous crimson ink-drip branch selection;</li>
 *   <li>Clean {@link GameEndTransitionScreen#createAuditEndScreen} / {@code lockForAudit} / {@code clearAuditLock} lifecycle.</li>
 * </ul>
 */
class Round09SettlementChoreographyTest {

    @Test
    void backdropCoverPartsMonotonicallyAcrossBurnAndHitsAct4KeyframesCleanly() {
        assertEquals(1.0f, GameEndTransitionScreen.computeBackdropCover(1.0f, false, 0.0f), 1.0e-4f);
        assertEquals(1.0f, GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.0f), 1.0e-4f);

        float prev = 1.0f;
        for (int step = 1; step <= 100; step++) {
            float burn = step / 100.0f;
            float cover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, burn);
            assertTrue(cover <= prev + 1.0e-6f,
                    "Backdrop cover must decrease monotonically across burn, got " + cover + " > " + prev + " at burn=" + burn);
            prev = cover;
        }

        // Preserve MatchTransitionPolishTest invariants while parting cleanly to 0.0f at burn = 1.0f
        float midBurnCover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.50f);
        assertTrue(midBurnCover * 0.94f >= 0.56f);
        float kneeCover = GameEndTransitionScreen.computeBackdropCover(1.0f, true, 0.62f);
        assertEquals(0.52f, kneeCover * 0.94f, 0.01f);
        assertEquals(0.0f, GameEndTransitionScreen.computeBackdropCover(1.0f, true, 1.0f), 1.0e-4f);

        // Verify r09_04 (2272ms -> ~52% burn) and r09_05 (2027ms -> ~42% burn) audit keyframes
        assertEquals(0.52f, GameEndTransitionScreen.burnProgress(2272L), 0.01f);
        assertEquals(0.42f, GameEndTransitionScreen.burnProgress(2027L), 0.01f);
    }

    @Test
    void ticketFireSpawnsZeroParticlesUnderF6AndImmediatelyPurgesLiveEmbersOnMidBurnF6Toggle() {
        PaperSheet flatSheet = new PaperSheet();
        flatSheet.layout(640.0f, 360.0f, 48.0f, 29.0f, 544.0f, 302.0f,
                PaperSheet.Pose.rest(320.0f, 180.0f), null, 393009);
        float aspect = 544.0f / 302.0f;
        float scale = 302.0f / 400.0f;

        // 1. Strict zero-particle invariant when F6 lowMotion is active from frame 0
        TicketFire f6Fire = new TicketFire(0.41f);
        for (int frame = 0; frame < 30; frame++) {
            f6Fire.update(0.033f, 0.42f, true, true, flatSheet, aspect, scale);
            assertEquals(0, f6Fire.liveParticleCount(),
                    "F6 reduced-motion must spawn strictly zero ember/ash/smoke particles");
            assertEquals(0, f6Fire.activeLightCount(),
                    "F6 reduced-motion must emit strictly zero additive fire point lights");
        }

        // 2. Normal motion spawns glowing embers & ash along burn = 0.52f, and mid-burn F6 toggle purges them immediately
        TicketFire liveFire = new TicketFire(0.41f);
        for (int frame = 0; frame < 24; frame++) {
            liveFire.update(0.033f, 0.52f, true, false, flatSheet, aspect, scale);
        }
        assertTrue(liveFire.liveParticleCount() > 0,
                "Normal Act IV burn must spawn active ember/ash particles along the fire front");

        // Mid-screen F6 toggle -> immediate zero-particle purge
        liveFire.update(0.016f, 0.52f, true, true, flatSheet, aspect, scale);
        assertEquals(0, liveFire.liveParticleCount(),
                "Toggling F6 on mid-burn must immediately clear all live sparks, ash, and smoke");
        assertEquals(0, liveFire.activeLightCount());
    }

    @Test
    void finalChordLightsPortraitAndBadgeOnlyOnceAndRespectsF6() {
        assertTrue(GameEndTransitionScreen.resolveReducedMotion(true, false, 1.0));
        assertTrue(GameEndTransitionScreen.resolveReducedMotion(false, true, 1.0));
        assertTrue(GameEndTransitionScreen.resolveReducedMotion(false, false, 0.0));
        assertFalse(GameEndTransitionScreen.resolveReducedMotion(false, false, 1.0));

        long absent = GameEndTransitionScreen.NO_MVP;
        // A late MVP moves the whole portrait cue, even if the original seal is long gone.
        for (long offset : new long[]{0, 1200, 3150}) {
            assertEquals(0, GameEndTransitionScreen.cadenceLight(9100 + offset, 4450, false));
            assertEquals(1, GameEndTransitionScreen.cadenceLight(9295 + offset, 4645, false));
            assertEquals(0, GameEndTransitionScreen.cadenceLight(10800 + offset, 6150, false));
            assertEquals(0, GameEndTransitionScreen.cadenceLight(9295 + offset, 4645, true));
        }
        assertEquals(0, GameEndTransitionScreen.cadenceLight(4649, absent, false));
        assertEquals(1, GameEndTransitionScreen.cadenceLight(4795, absent, false));
        assertEquals(0, GameEndTransitionScreen.cadenceLight(4795, absent, true));
        assertEquals(0, GameEndTransitionScreen.cadenceLight(6300, absent, false));
        assertEquals(0, GameEndTransitionScreen.cadenceLight(4795, 145, false));
    }

    @Test
    void wingsCloseBeforeStampAndLightChangesSmoothlyWhileReading() {
        assertEquals(1, GameEndTransitionScreen.arrivalSpread(2360));
        float prev = 1;
        for (long t = 2360; t <= 3750; t += 10) {
            float next = GameEndTransitionScreen.arrivalSpread(t);
            assertTrue(next <= prev && next >= 0);
            prev = next;
        }
        assertEquals(0, prev);
        float last = 1;
        for (long t = 0; t <= 12350; t += 10) {
            float level = GameEndTransitionScreen.exposure(t, t - 4650);
            assertTrue(level >= .899f && level <= 1.046f);
            assertTrue(Math.abs(level - last) < .01f);
            last = level;
        }
        assertEquals(1, last);
    }

    @Test
    void act2VerdictSelectsGiltSheenForPassengersAndBloodDripsForKillersAndAuditLockResetsCleanly() {
        assertFalse(GameEndTransitionScreen.usesBloodDrips("PASSENGERS", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("TIME", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("LOVERS", "", 0));
        assertFalse(GameEndTransitionScreen.usesBloodDrips("CUSTOM", "vigilante", 0xFF5CA8E6));

        assertTrue(GameEndTransitionScreen.usesBloodDrips("KILLERS", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("LOOSE_END", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("NIAN_SHOU", "", 0));
        assertTrue(GameEndTransitionScreen.usesBloodDrips("CUSTOM", "mime_killer", 0xFFE0383E));

        GameEndTransitionPayload samplePayload = new GameEndTransitionPayload(
                "KILLERS",
                "starrailexpress:murder",
                "",
                0,
                "",
                List.of(new GameEndTransitionPayload.MvpPlayer(
                        UUID.fromString("00000000-0000-0000-0000-000000000909"),
                        "NightDagger",
                        1480,
                        4,
                        248,
                        5,
                        GameEndTransitionPayload.ROLE_TYPE_KILLER)),
                true
        );
        GameEndTransitionScreen screen = GameEndTransitionScreen.createAuditEndScreen(
                samplePayload, 12200L, 7550L, 2272L);
        assertTrue(screen.isAuditLocked());
        assertEquals(0, screen.liveFireParticleCountForTest());

        // Tick while locked must keep audit lock intact and never auto-close
        screen.tick();
        assertTrue(screen.isAuditLocked());

        screen.clearAuditLock();
        assertFalse(screen.isAuditLocked());
    }

    @Test
    void lobbyPlayersTopHudYieldsDuringGameEndOverlayAndReappearsUponCloseGraceHandoff() {
        // Clean baseline: neither GameEndOverlayState nor audit end-roster preview is active
        GameEndOverlayState.setAuditEndRosterPreviewActive(false);
        GameEndOverlayState.scheduleGrace(0L);
        assertFalse(GameEndOverlayState.isActive());
        assertFalse(GameEndOverlayState.isAuditEndRosterPreviewActive());
        assertFalse(GameEndTransitionScreen.shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(), false, GameEndOverlayState.isAuditEndRosterPreviewActive()));

        // [R09-D2] While GameEndTransitionScreen is active (or occupying mc.screen), LobbyPlayersRenderer must yield
        GameEndOverlayState.setActive(true);
        assertTrue(GameEndOverlayState.isActive());
        assertTrue(GameEndOverlayState.isBlockingNow());
        assertTrue(GameEndTransitionScreen.shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(), false, GameEndOverlayState.isAuditEndRosterPreviewActive()));
        assertTrue(GameEndTransitionScreen.shouldYieldLobbyTopHud(false, true, false));

        // Closing GameEndTransitionScreen schedules 4000ms SRE-fade grace:
        // isBlockingNow() stays true to block SRE black fade, while isActive() becomes false immediately
        // so LobbyPlayersRenderer reappears cleanly in normal lobby play!
        GameEndOverlayState.scheduleGrace(4_000L);
        assertFalse(GameEndOverlayState.isActive());
        assertTrue(GameEndOverlayState.isBlockingNow());
        assertFalse(GameEndTransitionScreen.shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(), false, GameEndOverlayState.isAuditEndRosterPreviewActive()));

        // [R09-D4] During r09_13 RoundTextRenderer end-roster preview, GameEndOverlayState.isActive() stays false
        // while top-center LobbyPlayersRenderer yields cleanly so the two top-center plaques never collide
        GameEndOverlayState.scheduleGrace(0L);
        GameEndOverlayState.setAuditEndRosterPreviewActive(true);
        assertFalse(GameEndOverlayState.isActive());
        assertTrue(GameEndOverlayState.isAuditEndRosterPreviewActive());
        assertTrue(GameEndTransitionScreen.shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(), false, GameEndOverlayState.isAuditEndRosterPreviewActive()));

        // Cleanup restores baseline lobby visibility
        GameEndOverlayState.setAuditEndRosterPreviewActive(false);
        assertFalse(GameEndTransitionScreen.shouldYieldLobbyTopHud(
                GameEndOverlayState.isActive(), false, GameEndOverlayState.isAuditEndRosterPreviewActive()));
    }
}
