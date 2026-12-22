package com.habitrain.core.scene.client.replay;

import com.habitrain.core.network.replay.VisualPackets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReplayVisualClientCapTest {

    @AfterEach
    void tearDown() {
        ReplayVisualClient.resetForTest();
    }

    @Test
    void dimensionReturnResumesOnlyAnUncappedUnfinishedRound() {
        UUID id = UUID.randomUUID();
        var start = new VisualPackets.Session(id, true);
        var pause = new VisualPackets.Pause(id);
        assertTrue(ReplayVisualClient.handleSession(start));
        ReplayVisualClient.handlePause(new VisualPackets.Pause(UUID.randomUUID()));
        assertEquals(id, ReplayVisualClient.activeRoundForTest(), "late pause from another round");
        ReplayVisualClient.handlePause(pause);
        assertNull(ReplayVisualClient.activeRoundForTest());
        assertNull(ReplayVisualClient.stoppedRoundForTest());
        assertTrue(ReplayVisualClient.handleSession(start));
        assertEquals(id, ReplayVisualClient.activeRoundForTest());

        ReplayVisualClient.handlePause(pause);
        ReplayVisualClient.handleSession(new VisualPackets.Session(id, false));
        ReplayVisualClient.handlePause(pause);
        assertFalse(ReplayVisualClient.handleSession(start), "pause cannot undo a terminal stop");
        ReplayVisualClient.resetSession();
        assertTrue(ReplayVisualClient.handleSession(start));
        ReplayVisualClient.handlePause(pause);
        ReplayVisualClient.onClientGameFinished();
        assertFalse(ReplayVisualClient.handleSession(start), "round ended while away");
    }

    @Test
    void stopSessionHaltsCaptureBlocksSameRoundRestartAndAllowsNextRound() {
        UUID round1 = UUID.randomUUID();
        UUID round2 = UUID.randomUUID();

        // Start Round 1
        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(round1, true)));
        assertEquals(round1, ReplayVisualClient.activeRoundForTest());

        // Stop Round 1 (e.g. stream or round capped)
        assertFalse(ReplayVisualClient.handleSession(new VisualPackets.Session(round1, false)));
        assertNull(ReplayVisualClient.activeRoundForTest());
        assertEquals(round1, ReplayVisualClient.stoppedRoundForTest());
        assertFalse(ReplayVisualClient.recording());

        // Stale/raced re-activation for the SAME capped Round 1 is rejected
        assertFalse(ReplayVisualClient.handleSession(new VisualPackets.Session(round1, true)));
        assertNull(ReplayVisualClient.activeRoundForTest());
        assertFalse(ReplayVisualClient.recording());

        // New Round 2 starts cleanly
        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(round2, true)));
        assertEquals(round2, ReplayVisualClient.activeRoundForTest());
        assertNull(ReplayVisualClient.stoppedRoundForTest());

        // Late stop packet for Round 1 does NOT disturb active Round 2
        assertFalse(ReplayVisualClient.handleSession(new VisualPackets.Session(round1, false)));
        assertEquals(round2, ReplayVisualClient.activeRoundForTest());

        // Disconnect reset clears stoppedRound so reconnect to an uncapped round can resume
        assertFalse(ReplayVisualClient.handleSession(new VisualPackets.Session(round2, false)));
        assertNull(ReplayVisualClient.activeRoundForTest());
        ReplayVisualClient.resetForTest();
        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(round2, true)));
        assertEquals(round2, ReplayVisualClient.activeRoundForTest());
    }

    @Test
    void clientGameFinishedFallbackStopsCaptureBlocksSameRoundRestartAcrossTenRounds() {
        for (int i = 0; i < 10; i++) {
            UUID roundId = UUID.randomUUID();
            assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(roundId, true)));
            assertEquals(roundId, ReplayVisualClient.activeRoundForTest());

            // Client-side round end fallback stops recording even if Session(false) was missed
            ReplayVisualClient.onClientGameFinished();
            assertNull(ReplayVisualClient.activeRoundForTest());
            assertEquals(roundId, ReplayVisualClient.stoppedRoundForTest());

            // Stale re-enable for finished round is rejected
            assertFalse(ReplayVisualClient.handleSession(new VisualPackets.Session(roundId, true)));
            assertNull(ReplayVisualClient.activeRoundForTest());
        }
        // Disconnect reset clears stoppedRound completely
        ReplayVisualClient.resetSession();
        assertNull(ReplayVisualClient.stoppedRoundForTest());
    }

    @Test
    void recordingNoticeShownOncePerConnectionAndResetsOnDisconnect() {
        UUID round1 = UUID.randomUUID();
        UUID round2 = UUID.randomUUID();

        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(round1, true)));
        assertTrue(ReplayVisualClient.consumeRecordingNotice(), "first round in connection shows notice");

        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(round2, true)));
        assertFalse(ReplayVisualClient.consumeRecordingNotice(), "subsequent rounds in same connection stay quiet");

        ReplayVisualClient.resetSession();
        assertTrue(ReplayVisualClient.handleSession(new VisualPackets.Session(UUID.randomUUID(), true)));
        assertTrue(ReplayVisualClient.consumeRecordingNotice(), "reconnecting resets notice state");
    }
}
