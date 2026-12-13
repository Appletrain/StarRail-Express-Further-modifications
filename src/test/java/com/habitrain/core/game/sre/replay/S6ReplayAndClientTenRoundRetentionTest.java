package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.client.gui.ApplePassengerManifestView;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.FilterTab;
import com.habitrain.core.role.behavior.RuntimeHookGates;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class S6ReplayAndClientTenRoundRetentionTest {

    @AfterEach
    void cleanup() {
        MatchVoiceRecorder.reset();
        RuntimeHookGates.INSTANCE.invalidate();
    }

    @Test
    void tenConsecutiveVoiceRoundsDetachWithoutServerLevelReferenceOrActiveLeak() {
        SceneBounds bounds = new SceneBounds(0, 0, 0, 64, 16, 64);
        short[] frame = new short[960];
        for (int i = 0; i < frame.length; i++) {
            frame[i] = (short) (Math.sin(i * 0.08) * 12000);
        }

        for (int round = 0; round < 10; round++) {
            UUID roundId = UUID.randomUUID();
            UUID speaker = UUID.randomUUID();
            MatchVoiceRecorder.beginTestRound(roundId, bounds);
            assertTrue(MatchVoiceRecorder.isRecording());

            MatchVoiceRecorder.recordPositionForTest(roundId, speaker, 10, 12.0, 4.0, 12.0, true);
            MatchVoiceRecorder.recordPcm48kAtMs(roundId, speaker, 500L, 48.0f, frame);

            MatchVoiceRecorder.DetachedRound detached = MatchVoiceRecorder.detachRound(roundId);
            assertNotNull(detached, "detachRound must succeed on round " + round);
            assertFalse(detached.hasServerLevelRefForTest(),
                    "DetachedRound must release ServerLevel reference before queued background encoding");
            assertFalse(MatchVoiceRecorder.isRecording(),
                    "Active voice round must be cleared immediately on detach");
            byte[] encoded = detached.finishToBytes(List.of());
            assertNotNull(encoded);
        }
    }

    @Test
    void visualRecorderStopStillReleasesInternalStateWhenSessionSenderThrows() {
        UUID roundId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        SceneBounds bounds = new SceneBounds(0, 0, 0, 32, 16, 32);
        MatchVisualRecorder recorder = new MatchVisualRecorder(roundId, bounds, (id, player, session) -> {
            if (!session.active()) {
                throw new IllegalStateException("simulated disconnect send failure");
            }
        });
        recorder.joinContributorForTest(playerId);
        assertTrue(recorder.isContributorActive(playerId));
        // stop(null, 100) executes try/finally cleanup path cleanly
        recorder.stop(null, 100);
        assertFalse(recorder.isContributorActive(playerId));
        assertFalse(recorder.isContributorClosed(playerId));
        assertFalse(recorder.isRoundUploadClosed());
    }

    @Test
    void passengerManifestResetSessionStateClearsFilterSearchAndHoverAcrossTenRounds() {
        ApplePassengerManifestView view = new ApplePassengerManifestView();
        for (int round = 0; round < 10; round++) {
            view.setActiveFilter(FilterTab.ALIVE, false);
            view.setSearchQuery("suspect_" + round);
            assertEquals(FilterTab.ALIVE, view.activeFilter());
            assertEquals("suspect_" + round, view.searchQuery());

            view.resetSessionState();

            assertEquals(FilterTab.ALL, view.activeFilter(),
                    "resetSessionState must restore FilterTab.ALL on round " + round);
            assertEquals("", view.searchQuery(),
                    "resetSessionState must clear searchQuery on round " + round);
            assertFalse(view.hasCachedData());
            assertTrue(view.filteredEntries().isEmpty());
        }
    }

    @Test
    void runtimeHookGatesSurvivesTenConsecutiveInvalidationsCleanly() {
        for (int round = 0; round < 10; round++) {
            RuntimeHookGates.INSTANCE.invalidate();
            assertTrue(RuntimeHookGates.INSTANCE.holders(null, null).isEmpty());
            assertFalse(RuntimeHookGates.INSTANCE.activeHolder(null, null));
        }
    }
}
