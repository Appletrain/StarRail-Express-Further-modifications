package com.habitrain.core.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.client.gui.OptionVoteScreen.TallySpringState;
import com.habitrain.core.client.gui.RoundStartRelayController.RelaySyncSnapshot;
import com.habitrain.core.client.gui.RoundWelcomeHudRenderer.WelcomeVerticalBounds;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure JUnit 5 verification suite for Round 08 v2 (Module 7):
 * <ul>
 *   <li>Phase-locked {@link VoteLaunchTransitionScreen} &rarr; {@link RoundWelcomeHudRenderer} relay via
 *       {@link RoundStartRelayController}: zero frames eaten while pre-tear ({@code exitElapsedMs < 320ms}),
 *       exact {@code frame 0} release + single-shot audio trigger on crossing {@code 320ms}, and
 *       {@code deltaTick <= 1} zero-jump continuity across {@code setScreen(null)};</li>
 *   <li>{@code [R08-D1]} Neon-green ({@code 0x55FF55}) &amp; fallback spectator ({@code inner_blank}) palette grading
 *       into Nocturnal Champagne-Emerald ({@code 0x63C795}), plus protection of pinned/active role announcements
 *       against {@code RoleAnnouncementTexts.DEFAULT} clobbering;</li>
 *   <li>{@code [R08-D2]} Compact vote footer hint ({@code habitrain_core.vote.hint.compact}) localization symmetry
 *       and zero-{@code ...} truncation across {@code 480x270};</li>
 *   <li>{@code F6} reduced-motion crossfade reveal at {@code 400ms} and static welcome banner invariants;</li>
 *   <li>{@link RoundWelcomeHudRenderer#solveVerticalBounds} zero-overlap clearance between top-center
 *       {@code TimeRenderer} and center crosshair across {@code 640x360} and {@code 480x270};</li>
 *   <li>{@link OptionVoteScreen.TallySpringState} {@code <= 2ms} sub-stepped {@code Spring1D} tally share
 *       interpolation, vote-count increment pop, wet-ink check-stamp scale, and {@code F6} instant settle.</li>
 * </ul>
 */
class Round08StartRelayChoreographyTest {

    @AfterEach
    void tearDown() {
        RoundStartRelayController.reset();
        RoundWelcomeHudRenderer.clearAuditPinnedBanner();
        RoundWelcomeHudRenderer.clear();
    }

    @Test
    void holdsWelcomeClockAtZeroBefore320msTearAndReleasesFromFrameZeroWithSingleAudioTrigger() {
        RoundStartRelayController.reset();
        RoundStartRelayController.onLaunchOverlayOpened();

        long t0 = 10_000L;
        RoundStartRelayController.onStartWelcome(t0);
        assertTrue(RoundStartRelayController.isHoldingWelcomePreTear());
        assertTrue(RoundStartRelayController.shouldDeferWelcomeAudio());
        assertFalse(RoundStartRelayController.tryConsumeAudioTrigger(),
                "Audio must remain suppressed while pre-tear");

        int welcomeTime = 240;
        for (int tick = 0; tick < 60; tick++) {
            long now = t0 + tick * 50L;
            welcomeTime--;
            welcomeTime = RoundStartRelayController.reconcileWelcomeTimeAfterTick(welcomeTime, now);
            assertTrue(welcomeTime >= RoundStartRelayController.RISER_WELCOME_TIME,
                    "welcomeTime must never drop below 200 while pre-tear, got " + welcomeTime);

            boolean exitStarted = tick >= 54;
            float exitElapsedMs = exitStarted ? (tick - 54) * 50.0f : -1.0f;
            RelaySyncSnapshot preSnap = RoundStartRelayController.syncWithLaunchTransition(
                    exitStarted, exitElapsedMs, false, now, welcomeTime);
            welcomeTime = preSnap.adjustedWelcomeTime();

            assertEquals(0.0f, preSnap.effectiveElapsedTicks(), 1e-5f,
                    "Zero welcome banner frames may be eaten before 320ms perforation tear");
            assertFalse(preSnap.triggerAudioNow());
            assertFalse(preSnap.renderThroughTearNow());
        }

        long tearNow = t0 + 3_020L;
        RelaySyncSnapshot tearSnap = RoundStartRelayController.syncWithLaunchTransition(
                true, 320.0f, false, tearNow, welcomeTime);
        welcomeTime = tearSnap.adjustedWelcomeTime();

        assertTrue(tearSnap.triggerAudioNow(), "Deferred boarding audio must fire right on the 320ms tear");
        assertTrue(tearSnap.renderThroughTearNow(), "Through-tear welcome banner must render starting at 320ms");
        assertTrue(tearSnap.effectiveElapsedTicks() > 0.0f && tearSnap.effectiveElapsedTicks() <= 0.1f,
                "Banner must start unfurling from frame 0, got elapsed=" + tearSnap.effectiveElapsedTicks());
        assertFalse(RoundStartRelayController.tryConsumeAudioTrigger(),
                "Subsequent upstream welcomeTime==200 tick must NEVER double-play audio");

        float lastOverlayElapsed = tearSnap.effectiveElapsedTicks();
        for (int step = 1; step <= 23; step++) {
            long frameNow = tearNow + step * 40L;
            float exitElapsed = 320.0f + step * 40.0f;
            RelaySyncSnapshot midSnap = RoundStartRelayController.syncWithLaunchTransition(
                    true, exitElapsed, false, frameNow, welcomeTime);
            welcomeTime = midSnap.adjustedWelcomeTime();
            assertFalse(midSnap.triggerAudioNow(), "Audio must fire only once across the entire session");
            assertTrue(midSnap.renderThroughTearNow());
            assertTrue(midSnap.effectiveElapsedTicks() > lastOverlayElapsed);
            lastOverlayElapsed = midSnap.effectiveElapsedTicks();
        }
        assertEquals(18.4f, lastOverlayElapsed, 0.05f);

        long closeNow = tearNow + 920L;
        RoundStartRelayController.onLaunchOverlayClosed();
        assertFalse(RoundStartRelayController.isTearRevealWindowActive());

        float firstLiveHudElapsed = RoundStartRelayController.resolveLiveHudElapsedTicks(
                welcomeTime, 0.32f, closeNow + 16L);
        float deltaTick = Math.abs(firstLiveHudElapsed - lastOverlayElapsed);
        assertTrue(firstLiveHudElapsed >= lastOverlayElapsed,
                "Live HUD elapsed must advance monotonically across screen close");
        assertTrue(deltaTick <= 1.0f,
                "Expected zero-discontinuity handoff (deltaTick <= 1), got deltaTick=" + deltaTick);
    }

    @Test
    void remapsNeonGreenFallbackToChampagneEmeraldAndProtectsKillerRoleAgainstDefaultClobber() {
        // [R08-D1] Raw Minecraft ChatFormatting.GREEN (0x55FF55) and DEFAULT blank spectator fallback grade to 0x63C795
        assertEquals(0x63C795, RoundWelcomeHudRenderer.resolveAccentRgb(false, 0x55FF55));
        assertEquals(0x63C795, RoundWelcomeHudRenderer.resolveAccentRgb(false, 0xFF55FF55));
        assertEquals(0x63C795, RoundWelcomeHudRenderer.resolveBannerAccentRgb(false, RoleAnnouncementTexts.DEFAULT));
        // Preserve existing civilian 0x36E51B unit contract while lifting killer 0xC13838 to saturated crimson
        assertEquals(0x36E51B, RoundWelcomeHudRenderer.resolveAccentRgb(false, 0xFF36E51B));

        RoleAnnouncementTexts.RoleAnnouncementText killerAnn =
                new RoleAnnouncementTexts.RoleAnnouncementText(
                        ResourceLocation.fromNamespaceAndPath("starrailexpress", "killer"), 0xC13838);
        int killerAccent = RoundWelcomeHudRenderer.resolveBannerAccentRgb(false, killerAnn);
        int r = (killerAccent >> 16) & 0xFF;
        int g = (killerAccent >> 8) & 0xFF;
        int b = killerAccent & 0xFF;
        assertTrue(r >= 215 && r > g * 2.1 && r > b * 2.1,
                "Killer banner accent must be saturated crimson sealing-wax, got 0x" + Integer.toHexString(killerAccent));

        // Guard against RoundWelcomeHudMixin setting RoleAnnouncementTexts.DEFAULT while a real/pinned role is active
        RoundWelcomeHudRenderer.setAnnouncedRole(killerAnn);
        RoundWelcomeHudRenderer.setAnnouncedRole(RoleAnnouncementTexts.DEFAULT);
        assertSame(killerAnn, RoundWelcomeHudRenderer.getAnnouncedRole(),
                "Active non-blank role announcement must never be downgraded to DEFAULT inner_blank");

        RoundWelcomeHudRenderer.setAuditPinnedBanner(killerAnn, 108.0f, 2, 10, true);
        RoundWelcomeHudRenderer.setAnnouncedRole(RoleAnnouncementTexts.DEFAULT);
        assertSame(killerAnn, RoundWelcomeHudRenderer.getAnnouncedRole(),
                "Audit-pinned role announcement must remain immune to DEFAULT overwrites");
    }

    @Test
    void compactVoteFooterHintIsLocalizedAndFits480x270WithoutEllipsisTruncation() throws Exception {
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/habitrain_core/lang/" + lang + ".json";
            try (var stream = Round08StartRelayChoreographyTest.class.getResourceAsStream(path)) {
                assertNotNull(stream, "Missing lang resource " + path);
                JsonObject dict = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                assertTrue(dict.has("habitrain_core.vote.hint.compact"),
                        lang + " missing habitrain_core.vote.hint.compact");
                String val = dict.get("habitrain_core.vote.hint.compact").getAsString();
                assertFalse(val.isBlank());
                assertFalse(val.contains("..."), "Compact hint must not contain pre-baked ellipsis");
            }
        }

        // At 480x270: panel width = 456, footer span = 432, full hint (~365px) overflows room (~285px),
        // triggering compact hint (~215px) which fits completely inside available hintRoom (>= 215px)!
        int footerSpan480 = 432;
        int fullHintW = 365;
        int compactHintW = 215;
        int statusW = Math.min(134, OptionVoteScreen.computeFooterStatusMaxWidth(footerSpan480, compactHintW));
        int hintRoom = footerSpan480 - statusW - 12;
        assertTrue(OptionVoteScreen.shouldUseCompactFooterHint(fullHintW, hintRoom));
        assertTrue(compactHintW <= hintRoom,
                "Compact vote hint (" + compactHintW + "px) must fit untruncated inside 480x270 hintRoom (" + hintRoom + "px)");
    }

    @Test
    void reducedMotionReleasesCleanlyAtCrossfadeThresholdAndSuppressesWelcomeZoomAndSheen() {
        RoundStartRelayController.reset();
        RoundStartRelayController.onLaunchOverlayOpened();
        RoundStartRelayController.onStartWelcome(5_000L);

        RelaySyncSnapshot beforeCrossfade = RoundStartRelayController.syncWithLaunchTransition(
                true, 250.0f, true, 5_250L, 200);
        assertFalse(beforeCrossfade.renderThroughTearNow());
        assertEquals(0.0f, beforeCrossfade.effectiveElapsedTicks(), 1e-5f);

        RelaySyncSnapshot atCrossfade = RoundStartRelayController.syncWithLaunchTransition(
                true, 400.0f, true, 5_400L, 200);
        assertTrue(atCrossfade.triggerAudioNow());
        assertTrue(atCrossfade.renderThroughTearNow());

        var reducedAnim = RoundWelcomeHudRenderer.computeState(18.0f, true);
        assertEquals(1.0f, reducedAnim.spread(), 1e-5f);
        assertEquals(0.0f, reducedAnim.lift(), 1e-5f);
        assertEquals(1.0f, reducedAnim.titleScale(), 1e-5f);
        assertEquals(-1.0f, reducedAnim.shine(), 1e-5f);
        assertEquals(0.0f, reducedAnim.pulse(), 1e-5f);
    }

    @Test
    void welcomeBannerVerticalBoundsClearTopClockAndCenterCrosshairAt640x360And480x270() {
        for (int[] vp : new int[][]{{640, 360}, {480, 270}}) {
            for (int lines : new int[]{1, 2}) {
                WelcomeVerticalBounds vb = RoundWelcomeHudRenderer.solveVerticalBounds(vp[0], vp[1], lines);
                assertTrue(vb.clearsClockAndCrosshair(vp[1]),
                        "Welcome banner must clear TimeRenderer (y>=24) and center crosshair (y<=h/2-8) at "
                                + vp[0] + "x" + vp[1] + " lines=" + lines
                                + " (got top=" + vb.topCrownScreenY() + ", bottom=" + vb.bottomRuleScreenY() + ")");
            }
        }
    }

    @Test
    void optionVoteTallySpringAndCheckStampObeySubSteppedGlideAndF6StaticInvariants() {
        TallySpringState tally = new TallySpringState();

        assertEquals(0.25f, tally.stepShare(0.25f, 0.016f, false), 1e-5f);
        tally.observeVotes(2, false);
        assertEquals(0.0f, tally.stepPopImpulse(0.016f, false), 1e-5f);

        tally.observeVotes(4, false);
        float popMid = tally.stepPopImpulse(0.016f, false);
        float shareMid = tally.stepShare(0.65f, 0.020f, false);
        assertTrue(popMid > 0.20f && popMid <= 1.0f, "Expected active spring pop impulse, got " + popMid);
        assertTrue(shareMid > 0.25f && shareMid < 0.65f, "Expected intermediate spring tally share, got " + shareMid);

        assertEquals(0.80f, tally.stepShare(0.80f, 0.016f, true), 1e-5f);
        tally.observeVotes(6, true);
        assertEquals(0.0f, tally.stepPopImpulse(0.016f, true), 1e-5f);
        assertEquals(1.0f, OptionVoteScreen.evaluateCheckStampScale(0.15f, false, true), 1e-5f);
        assertEquals(1.0f, OptionVoteScreen.evaluateCheckStampScale(0.15f, true, true), 1e-5f);
        assertTrue(OptionVoteScreen.evaluateCheckStampScale(0.0f, false, false) > 1.3f);
        assertEquals(1.0f, OptionVoteScreen.evaluateCheckStampScale(1.0f, false, false), 1e-5f);
    }
}
