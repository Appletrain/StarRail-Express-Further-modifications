package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.network.replay.VisualFrames;
import com.habitrain.core.network.replay.VisualPackets;
import com.habitrain.core.network.replay.VisualTape;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VisualUploadCapTest {

    private record SentSession(UUID playerId, UUID round, boolean active) {}

    private static byte[] uniqueHudPayload(int seed, int drawCount) {
        var draws = new ArrayList<VisualFrames.Draw>(drawCount);
        for (int i = 0; i < drawCount; i++) {
            String fill = String.valueOf((char) ('a' + ((seed + i) % 26))).repeat(48);
            draws.add(new VisualFrames.Draw(0, i, seed, i + 10, seed + 10, 0xFF000000 | ((seed * 31 + i) & 0xFFFFFF),
                    "h" + seed + "_" + i + "_" + fill, null));
        }
        return new VisualFrames.Hud(640, 360, draws).encode();
    }

    private static byte[] cameraPayload(float yaw) {
        return new VisualFrames.Camera(1.0, 64.0, 2.0, yaw, 0f, 70f, false, false).encode();
    }

    @Test
    void ordinaryDeparturePausesOnceAndCanRejoinTheSameRound() {
        UUID round = UUID.randomUUID(), playerId = UUID.randomUUID();
        var messages = new ArrayList<String>();
        var sender = new MatchVisualRecorder.SessionSender() {
            public void send(UUID id, ServerPlayer player, VisualPackets.Session session) {
                messages.add(session.active() ? "start" : "stop");
            }
            public void pause(UUID id, ServerPlayer player, UUID pausedRound) {
                assertEquals(round, pausedRound);
                assertEquals(playerId, id);
                messages.add("pause");
            }
        };
        var recorder = new MatchVisualRecorder(round, new SceneBounds(0, 0, 0, 32, 32, 32), sender);
        try {
            recorder.joinContributorForTest(playerId);
            recorder.leave(playerId, null, 1);
            recorder.leave(playerId, null, 2);
            assertFalse(recorder.isContributorActive(playerId));
            assertFalse(recorder.isContributorClosed(playerId));
            recorder.joinContributorForTest(playerId);
            assertTrue(recorder.isContributorActive(playerId));
            assertEquals(List.of("start", "pause", "start"), messages);
        } finally {
            recorder.stop(null, 3);
        }
    }

    @Test
    void limitReachedWithAPendingFrameTakesPrecedenceOverPause() {
        UUID round = UUID.randomUUID(), playerId = UUID.randomUUID();
        var sent = new ArrayList<SentSession>();
        var sender = new MatchVisualRecorder.SessionSender() {
            @Override public void send(UUID id, ServerPlayer player, VisualPackets.Session session) {
                sent.add(new SentSession(id, session.round(), session.active()));
            }
            @Override public void pause(UUID id, ServerPlayer player, UUID pausedRound) {
                fail("A closed stream must not be paused");
            }
        };
        var recorder = new MatchVisualRecorder(round, new SceneBounds(0, 0, 0, 32, 32, 32), sender);
        try {
            recorder.joinContributorForTest(playerId);
            recorder.recordFrame(playerId, 1, new VisualPackets.Frame(round, cameraPayload(45), new byte[0], new byte[0]));
            // Another writer closes the stream before leave() flushes this tick's camera.
            recorder.tape.closeLimited(playerId, 1);
            recorder.leave(playerId, null, 1);
            recorder.leave(playerId, null, 2);
            recorder.joinContributorForTest(playerId);
            assertTrue(recorder.isContributorClosed(playerId));
            assertFalse(recorder.isContributorActive(playerId));
            assertEquals(List.of(new SentSession(playerId, round, true), new SentSession(playerId, round, false)), sent);
        } finally {
            recorder.stop(null, 3);
        }
    }

    @Test
    void singleStreamCapStopsOnlyCappedPlayerPreservesLastFrameAndEndViewAndBlocksRejoin() throws Exception {
        UUID round1 = UUID.randomUUID();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        var sent = new ArrayList<SentSession>();
        var recorder = new MatchVisualRecorder(round1, new SceneBounds(0, 0, 0, 32, 32, 32),
                (id, player, session) -> sent.add(new SentSession(id, session.round(), session.active())));

        recorder.joinContributorForTest(playerA);
        recorder.joinContributorForTest(playerB);
        assertEquals(2, sent.size());
        assertTrue(recorder.isContributorActive(playerA));
        assertTrue(recorder.isContributorActive(playerB));

        // Player B sends a valid frame that must remain intact
        byte[] bCam = cameraPayload(45f);
        recorder.recordFrame(playerB, 1, new VisualPackets.Frame(round1, bCam, new byte[0], new byte[0]));
        recorder.flushPendingFramesBefore(2);

        // Drive Player A to the 16 MiB per-stream cap using valid camera + HUD frames
        int tick = 2;
        byte[] lastCommittedCamera = null;
        while (recorder.isContributorActive(playerA) && tick < 5_000) {
            byte[] cam = cameraPayload(tick * 0.5f);
            byte[] hud = uniqueHudPayload(tick, 180);
            assertTrue(hud.length <= VisualTape.MAX_EVENT, "HUD test payload must stay within MAX_EVENT");
            int sizeBefore = recorder.tape.size();
            recorder.recordFrame(playerA, tick, new VisualPackets.Frame(round1, cam, hud, new byte[0]));
            recorder.flushPendingFramesBefore(tick + 1);
            if (recorder.tape.size() > sizeBefore && recorder.isContributorActive(playerA)) {
                lastCommittedCamera = cam;
            }
            tick++;
        }

        // Player A was stopped once; Player B is completely unaffected
        assertFalse(recorder.isContributorActive(playerA));
        assertTrue(recorder.isContributorClosed(playerA));
        assertTrue(recorder.isContributorActive(playerB));
        assertFalse(recorder.isContributorClosed(playerB));
        assertFalse(recorder.isRoundUploadClosed());

        long stopsForA = sent.stream().filter(s -> s.playerId().equals(playerA) && !s.active()).count();
        long stopsForB = sent.stream().filter(s -> s.playerId().equals(playerB) && !s.active()).count();
        assertEquals(1, stopsForA, "Capped player must receive exactly one stop Session(round, false)");
        assertEquals(0, stopsForB, "Uncapped player must NOT be stopped");

        // Next-tick join attempt must NOT re-add Player A or send Session(round, true)
        int sentCountBeforeRejoin = sent.size();
        recorder.joinContributorForTest(playerA);
        assertFalse(recorder.isContributorActive(playerA));
        assertEquals(sentCountBeforeRejoin, sent.size(), "Capped player must not be re-joined on subsequent ticks");

        // Late frames from Player A must be ignored without mutating tape
        int tapeSizeAfterCap = recorder.tape.size();
        recorder.recordFrame(playerA, tick + 5, new VisualPackets.Frame(round1, cameraPayload(999f), new byte[0], new byte[0]));
        recorder.flushPendingFramesBefore(tick + 6);
        assertEquals(tapeSizeAfterCap, recorder.tape.size(), "Late frames after cap must not grow tape");

        // Player B can still record normally after Player A capped
        byte[] bCam2 = cameraPayload(90f);
        recorder.recordFrame(playerB, tick + 6, new VisualPackets.Frame(round1, bCam2, new byte[0], new byte[0]));
        recorder.flushPendingFramesBefore(tick + 7);
        assertTrue(recorder.tape.size() > tapeSizeAfterCap);

        // Verify Player A's stream decodes cleanly, retains committed frames, and ends with END_VIEW
        var compressed = recorder.tape.compress();
        var eventsA = VisualTape.decode(compressed.get(playerA));
        assertFalse(eventsA.isEmpty());
        assertEquals(VisualTape.END_VIEW, eventsA.getLast().kind(),
                "Capped stream must terminate cleanly with END_VIEW marker");
        assertNotNull(lastCommittedCamera);
        byte[] expectedLastCamera = lastCommittedCamera;
        boolean foundLastCam = eventsA.stream()
                .anyMatch(e -> e.kind() == VisualTape.CAMERA && java.util.Arrays.equals(e.data(), expectedLastCamera));
        assertTrue(foundLastCam, "Last committed camera frame before cap must remain readable");

        // Verify Player B's stream retained both frames
        var eventsB = VisualTape.decode(compressed.get(playerB));
        assertEquals(2, eventsB.size());
        assertArrayEquals(bCam, eventsB.get(0).data());
        assertArrayEquals(bCam2, eventsB.get(1).data());
    }

    @Test
    void wholeRoundCapStopsAllActivePlayersAndNextRoundCanRecordNormally() throws Exception {
        UUID round1 = UUID.randomUUID();
        var players = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var sent = new ArrayList<SentSession>();
        var recorder = new MatchVisualRecorder(round1, new SceneBounds(0, 0, 0, 32, 32, 32),
                (id, player, session) -> sent.add(new SentSession(id, session.round(), session.active())));

        for (UUID p : players) {
            recorder.joinContributorForTest(p);
        }

        // Fill round across 5 players so no single stream hits 16 MiB before the 64 MiB round limit (~12.8 MiB each)
        int tick = 1;
        while (!recorder.isRoundUploadClosed() && tick < 5_000) {
            for (int i = 0; i < players.size() && !recorder.isRoundUploadClosed(); i++) {
                UUID p = players.get(i);
                byte[] cam = cameraPayload(tick + i * 0.1f);
                byte[] hud = uniqueHudPayload(tick * 10 + i, 180);
                recorder.recordFrame(p, tick, new VisualPackets.Frame(round1, cam, hud, new byte[0]));
            }
            recorder.flushPendingFramesBefore(tick + 1);
            tick++;
        }

        assertTrue(recorder.tape.isRoundFull(), "Round tape must have reached 64 MiB round limit");
        assertTrue(recorder.isRoundUploadClosed(), "Recorder must mark round uploads permanently closed");

        for (UUID p : players) {
            assertFalse(recorder.isContributorActive(p));
            assertTrue(recorder.isContributorClosed(p));
            long stops = sent.stream().filter(s -> s.playerId().equals(p) && !s.active()).count();
            assertEquals(1, stops, "Every active contributor must receive exactly one stop signal on round cap");
        }

        // New player joining after round cap must NOT receive Session(round, true)
        UUID latePlayer = UUID.randomUUID();
        int sentBeforeLate = sent.size();
        recorder.joinContributorForTest(latePlayer);
        assertEquals(sentBeforeLate, sent.size());

        // Every contributor's stream must decode cleanly and end with END_VIEW
        var compressed = recorder.tape.compress();
        for (UUID p : players) {
            var events = VisualTape.decode(compressed.get(p));
            assertTrue(events.size() >= 2, "Expected recorded frames + END_VIEW for " + p);
            assertEquals(VisualTape.END_VIEW, events.getLast().kind(),
                    "Every player stream must have END_VIEW reserved and written on round cap");
        }

        // Next round starts fresh and allows all players to record normally again
        UUID round2 = UUID.randomUUID();
        var sentRound2 = new ArrayList<SentSession>();
        var nextRecorder = new MatchVisualRecorder(round2, new SceneBounds(0, 0, 0, 32, 32, 32),
                (id, player, session) -> sentRound2.add(new SentSession(id, session.round(), session.active())));
        UUID first = players.getFirst();
        nextRecorder.joinContributorForTest(first);
        assertTrue(nextRecorder.isContributorActive(first));
        assertEquals(1, sentRound2.size());
        assertTrue(sentRound2.getFirst().active());
        byte[] nextCam = cameraPayload(12f);
        nextRecorder.recordFrame(first, 1, new VisualPackets.Frame(round2, nextCam, new byte[0], new byte[0]));
        nextRecorder.flushPendingFramesBefore(2);
        var nextEvents = VisualTape.decode(nextRecorder.tape.compress().get(first));
        assertEquals(1, nextEvents.size());
        assertArrayEquals(nextCam, nextEvents.getFirst().data());
    }
}
