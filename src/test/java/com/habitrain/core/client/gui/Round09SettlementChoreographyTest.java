package com.habitrain.core.client.gui;

import com.habitrain.core.network.GameEndTransitionPayload;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void ticketGeometryConvergesAspectAndOccupancyWithCenteredSymmetryAcrossGuiScales() {
        // 1920x1080 @ guiScale=2 (960x540) — capped at max logical width, locked at ~2.02:1
        GameEndTransitionScreen.TicketGeometry g960 = GameEndTransitionScreen.computeTicketGeometry(960, 540);
        assertFalse(GameEndTransitionScreen.isCompactViewport(960, 540));
        assertEquals(2.02f, g960.tw() / g960.th(), 0.01f);
        assertTrue(g960.tw() <= 520.0f && g960.tw() >= 480.0f, "960x540 tw=" + g960.tw());
        assertTrue(g960.tw() / 960.0f <= 0.72f + 1e-4f);
        assertTrue(g960.th() / 540.0f <= 0.66f + 1e-4f);
        assertEquals(g960.x(), 960.0f - (g960.x() + g960.tw()), 1e-3f);
        assertEquals(g960.y(), 540.0f - (g960.y() + g960.th()), 1e-3f);
        assertEquals(Math.round(g960.tw() * 0.78f), g960.shape().stubX(), 1e-3f);

        // 1920x1080 @ guiScale=3 (640x360) — converges to ~71% x 62.5% with generous theatrical frame
        GameEndTransitionScreen.TicketGeometry g640 = GameEndTransitionScreen.computeTicketGeometry(640, 360);
        assertFalse(GameEndTransitionScreen.isCompactViewport(640, 360));
        assertEquals(2.02f, g640.tw() / g640.th(), 0.01f);
        float wRatio640 = g640.tw() / 640.0f;
        float hRatio640 = g640.th() / 360.0f;
        assertTrue(wRatio640 >= 0.66f && wRatio640 <= 0.72f + 1e-4f, "640x360 wRatio=" + wRatio640);
        assertTrue(hRatio640 >= 0.58f && hRatio640 <= 0.66f + 1e-4f, "640x360 hRatio=" + hRatio640);
        assertEquals(g640.x(), 640.0f - (g640.x() + g640.tw()), 1e-3f);
        assertEquals(g640.y(), 360.0f - (g640.y() + g640.th()), 1e-3f);
        assertEquals(Math.round(g640.tw() * 0.78f), g640.shape().stubX(), 1e-3f);

        // 1920x1080 @ guiScale=4 (480x270) — compact fallback retains higher occupancy (~83% x 75%)
        GameEndTransitionScreen.TicketGeometry g480 = GameEndTransitionScreen.computeTicketGeometry(480, 270);
        assertTrue(GameEndTransitionScreen.isCompactViewport(480, 270));
        float wRatio480 = g480.tw() / 480.0f;
        float hRatio480 = g480.th() / 270.0f;
        assertTrue(wRatio480 >= 0.80f && wRatio480 <= 0.84f + 1e-4f, "480x270 wRatio=" + wRatio480);
        assertTrue(hRatio480 >= 0.74f && hRatio480 <= 0.78f + 1e-4f, "480x270 hRatio=" + hRatio480);
        assertEquals(1.96f, g480.tw() / g480.th(), 0.01f);
        assertEquals(g480.x(), 480.0f - (g480.x() + g480.tw()), 1e-3f);
        assertEquals(g480.y(), 270.0f - (g480.y() + g480.th()), 1e-3f);
        assertEquals(Math.round(g480.tw() * 0.78f), g480.shape().stubX(), 1e-3f);

        // External bottom controls remain anchored below the ticket without drifting to screen bottom
        int[][] viewports = {{960, 540}, {640, 360}, {480, 270}};
        for (int[] vp : viewports) {
            GameEndTransitionScreen.TicketGeometry geo = GameEndTransitionScreen.computeTicketGeometry(vp[0], vp[1]);
            float controlsY = GameEndTransitionScreen.computeExternalControlsBandCenterY(vp[1], geo);
            assertTrue(controlsY > geo.y() + geo.th() + 4.0f, "Controls must sit clearly below ticket bottom");
            assertTrue(controlsY <= geo.y() + geo.th() + 16.01f, "Controls must stay attached near ticket bottom");
            assertTrue(controlsY <= vp[1] - 10.0f + 1e-4f, "Controls must never clip off screen bottom");
        }
    }

    @Test
    void noMvpStampBudgetAndLayoutRemainUntruncatedAndBalancedAcrossViewports() {
        // Representative Chinese bold verdict (~60-84px) + long tracked custom subtitle (~225px, e.g. "本局胜方 · DAWN SPECIAL OPERATIONS")
        int[][] cases = {
                {960, 540, 2},
                {640, 360, 3},
                {480, 270, 4}
        };
        for (int[] c : cases) {
            int w = c[0], h = c[1], scale = c[2];
            assertTrue(GameEndTransitionScreen.fitsFullNoMvpStampBudget(w, h, scale, 64, 225.0f),
                    "Standard verdict + long custom subtitle must fit at " + w + "x" + h + " scale=" + scale);
            assertTrue(GameEndTransitionScreen.fitsFullNoMvpStampBudget(w, h, scale, 84, 240.0f),
                    "Longer verdict + custom subtitle must fit at " + w + "x" + h + " scale=" + scale);

            GameEndTransitionScreen.TicketGeometry geo = GameEndTransitionScreen.computeTicketGeometry(w, h);
            TicketArt.Shape s = geo.shape();
            GameEndTransitionScreen.NoMvpVerdictLayout plain = GameEndTransitionScreen.solveNoMvpVerdictLayoutForBody(
                    s.band(), s.inset(), s.bodyRight(), s.h(), "乘客阵营获胜");
            assertFalse(plain.hasDetailClause());
            assertTrue(plain.stampCenterY() > s.band() + 30.0f);
            assertTrue(plain.thanksY() > plain.stampCenterY() + 35.0f);
            assertTrue(plain.thanksY() < s.h() - s.inset() - 10.0f);

            GameEndTransitionScreen.NoMvpVerdictLayout detailed = GameEndTransitionScreen.solveNoMvpVerdictLayoutForBody(
                    s.band(), s.inset(), s.bodyRight(), s.h(), "黎明特别行动组获胜\n全员安全抵达终点站并完成全部机密回收任务");
            assertTrue(detailed.hasDetailClause());
            assertTrue(detailed.stampCenterY() < detailed.detailPlaqueTopY() - 20.0f);
            assertTrue(detailed.detailPlaqueTopY() < detailed.thanksY() - 25.0f);
            assertTrue(detailed.thanksY() < s.h() - s.inset() - 10.0f);
        }
    }

    @Test
    void portraitNicheGhostFrameStubAndStatsSplitMaintainZeroOverlapInvariants() {
        int[][] cases = {
                {960, 540, 2},
                {640, 360, 3},
                {480, 270, 4}
        };
        for (int[] c : cases) {
            GameEndTransitionScreen.TicketGeometry geo = GameEndTransitionScreen.computeTicketGeometry(c[0], c[1]);
            TicketArt.Shape s = geo.shape();
            float left = s.inset() + 10.0f;
            float right = s.bodyRight() - 8.0f;
            float span = right - left;

            // Portrait niche & GhostFrame sit strictly inside left ~40% with clean gutter before right column (44%)
            GameEndTransitionScreen.PortraitNiche niche = GameEndTransitionScreen.PortraitNiche.of(s);
            GameEndTransitionScreen.GhostFrame ghost = GameEndTransitionScreen.GhostFrame.of(s);
            float rightColX = left + span * 0.44f;
            assertTrue(niche.x() >= s.inset() + 5.0f);
            assertTrue(niche.y() >= s.band() + 5.0f);
            assertTrue(niche.x() + niche.w() < rightColX - 6.0f, "Niche must keep clean gutter before right column");
            assertTrue(niche.y() + niche.h() <= s.h() - s.inset() - 5.0f);
            assertTrue(ghost.x0() > niche.x() && ghost.x1() < niche.x() + niche.w());
            assertTrue(ghost.y0() > niche.y() && ghost.y1() < niche.y() + niche.h());
            assertEquals(niche.centerX(), ghost.figureX(), niche.w() * 0.03f);
            assertTrue(ghost.modelScale() > 30.0f && ghost.modelScale() < niche.h() * 0.55f);

            // Stub vertical stack: punch < medal < badge < gold divider < serial < barcode <= inner bottom quiet zone
            for (boolean hasMvp : new boolean[]{true, false}) {
                GameEndTransitionScreen.StubLayout st = GameEndTransitionScreen.StubLayout.compute(
                        s, geo.unit(), hasMvp, c[2]);
                assertTrue(st.punchY() + st.punchR() < st.medalY() - st.medalR() * 1.06f,
                        "Punch hole must not collide with brass medal at " + c[0] + "x" + c[1]);
                assertTrue(st.medalY() + st.medalR() * 1.06f < st.capY(),
                        "Medal rim must clear role/terminus badge at " + c[0] + "x" + c[1]);
                assertTrue(st.badgeBottomY() < st.dividerY() && st.dividerY() < st.serialY(),
                        "Stub gold divider must sit cleanly between badge and serial at " + c[0] + "x" + c[1]);
                assertTrue(st.serialBottomY() < st.barcodeTopY(),
                        "Serial number must not collide with barcode at " + c[0] + "x" + c[1]);
                assertTrue(st.barcodeTopY() + st.barcodeH() <= s.h() - s.inset() - st.quiet() + 0.01f);
            }
        }

        // Tri-column MVP stats splitter handles both Chinese and English formats and safely falls back on non-3-part text
        assertArrayEquals(new String[]{"击杀 5", "存活 312秒", "道具 4"},
                GameEndTransitionScreen.splitMvpStatsSegments("击杀 5 · 存活 312秒 · 道具 4"));
        assertArrayEquals(new String[]{"KILLS 5", "ALIVE 312s", "ITEMS 4"},
                GameEndTransitionScreen.splitMvpStatsSegments("KILLS 5 · ALIVE 312s · ITEMS 4"));
        assertNull(GameEndTransitionScreen.splitMvpStatsSegments("single value without bullets"));
        assertNull(GameEndTransitionScreen.splitMvpStatsSegments("A · B"));
        assertNull(GameEndTransitionScreen.splitMvpStatsSegments(""));
        assertNull(GameEndTransitionScreen.splitMvpStatsSegments(null));
    }
}
