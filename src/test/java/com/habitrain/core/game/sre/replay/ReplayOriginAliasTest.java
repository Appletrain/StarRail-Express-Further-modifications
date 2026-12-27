package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.match.MatchWinFaction;
import com.habitrain.core.api.match.MatchWinKind;
import com.habitrain.core.api.match.replay.LastMatchReplay;
import com.habitrain.core.api.match.replay.ReplayMapManifest;
import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.network.replay.ReplayArchiveData;
import com.habitrain.core.network.replay.ReplayPackets;
import com.habitrain.core.network.replay.VisualPackets;
import com.habitrain.core.scene.replay.ReplayMapCapture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;

import static com.habitrain.core.network.replay.ReplayArchivePackets.*;
import static org.junit.jupiter.api.Assertions.*;

class ReplayOriginAliasTest {
    @TempDir Path tempDir;

    private static ReplayMapManifest manifest(String hash, int sectionCount) {
        List<ReplayMapManifest.Entry> entries = new ArrayList<>();
        for (int i = 0; i < sectionCount; i++) {
            entries.add(new ReplayMapManifest.Entry(new ReplayMapManifest.Section(i, 0, 0), 1000 + i));
        }
        return new ReplayMapManifest("Train", "minecraft:overworld", new SceneBounds(0, 0, 0, 32, 16, 16), hash, entries);
    }

    private static ReplayPackets.LastMatchSummaryS2C summaryPacket(UUID roundId, UUID participantId, ReplayMapManifest manifest, int durationTicks) {
        var participant = new LastMatchReplay.Participant(participantId, "PlayerA", "civilian", 0xFFFFFF, "civilian", 0xFFFFFF,
                MatchWinFaction.PASSENGER, true, 120, 1, 50, 2, List.of());
        var replay = new LastMatchReplay(roundId, 100L, durationTicks, "Train", "murder", "KILLERS",
                MatchWinKind.NONE, "", "", "", 0, new SceneBounds(0, 0, 0, 32, 16, 16), manifest,
                List.of(participant), List.of(), List.of(), participantId, 1, false);
        return new ReplayPackets.LastMatchSummaryS2C(replay, new byte[0]);
    }

    private static List<CustomPacketPayload> drain(ReplayArchiveService.ResolvedStream resolved) {
        List<CustomPacketPayload> out = new ArrayList<>();
        Iterator<CustomPacketPayload> it = resolved.stream().packets();
        while (it.hasNext()) out.add(it.next());
        return out;
    }

    @Test void legacyUntaggedRoundResolvesAcrossRestartForLookupCacheSectionsVoiceVisualAndShare() throws Exception {
        Path root = tempDir.resolve("legacy-alias-archive");
        UUID stored = UUID.fromString("b344579e-1d6d-4378-b681-c041a7efa2fb");
        UUID taggedGreen = UUID.fromString("ac02c0de-1d6d-4378-b681-c041a7efa2fb");
        UUID randomPrefix = UUID.fromString("12345678-1d6d-4378-b681-c041a7efa2fb");
        UUID participant = UUID.randomUUID();
        UUID admin = UUID.randomUUID();
        UUID newcomer = UUID.randomUUID();

        String mapHash = "a".repeat(64);
        var m = manifest(mapHash, 2);
        var packet = summaryPacket(stored, participant, m, 300);
        byte[] encodedSummary = ReplayArchiveData.encode(packet);
        byte[] patch0 = {1, 2, 3, 4};
        byte[] patch1 = {5, 6, 7, 8, 9};
        byte[] voice = {9, 8, 7, 6, 5};
        byte[] visualStream = {11, 22, 33, 44, 55, 66};

        var writer = new ReplayArchive(root);
        assertTrue(writer.save(stored, 1798295669481L, mapHash, encodedSummary,
                List.of(patch0, patch1), voice, Map.of(participant, visualStream)));

        // Reopen from disk to verify startup scan populates legacy alias index.
        var archive = new ReplayArchive(root);

        // 1. LOOKUP with ac02c0de-prefixed UUID returns Summary stamped with the requested UUID.
        var lookupRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(taggedGreen, ""), newcomer, false, archive, null, false, false, null);
        var lookupPackets = drain(lookupRes);
        assertEquals(1, lookupPackets.size());
        var summaryPayload = assertInstanceOf(Summary.class, lookupPackets.getFirst());
        assertEquals(taggedGreen, summaryPayload.data().replay().roundId());
        assertEquals(300, summaryPayload.data().replay().durationTicks());

        // 2. Subsequent LOOKUP with client-cached digest of the aliased Summary returns CACHED.
        String aliasedDigest = ReplayArchiveData.digest(ReplayArchiveData.encode(summaryPayload.data()));
        var cachedRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(taggedGreen, aliasedDigest), newcomer, false, archive, null, false, false, null);
        assertEquals(CACHED, assertInstanceOf(Reply.class, drain(cachedRes).getFirst()).status());

        // 3. SECTIONS returns patches stamped with taggedGreen.
        BitSet need = new BitSet();
        need.set(0);
        need.set(1);
        var sectionsRes = ReplayArchiveService.resolveArchiveRequest(
                Request.sections(taggedGreen, need), newcomer, false, archive, null, false, false, null);
        var sectionPackets = drain(sectionsRes);
        assertEquals(2, sectionPackets.size());
        var s0 = assertInstanceOf(Section.class, sectionPackets.get(0));
        var s1 = assertInstanceOf(Section.class, sectionPackets.get(1));
        assertEquals(taggedGreen, s0.data().roundId());
        assertEquals(taggedGreen, s1.data().roundId());
        assertArrayEquals(patch0, s0.data().bytes());
        assertArrayEquals(patch1, s1.data().bytes());

        // 4. VOICE respects participant/admin ACL and stamps chunks with taggedGreen.
        var deniedVoice = ReplayArchiveService.resolveArchiveRequest(
                Request.voice(taggedGreen), newcomer, false, archive, null, false, false, null);
        assertEquals(ERROR, assertInstanceOf(Reply.class, drain(deniedVoice).getFirst()).status());

        var adminVoice = ReplayArchiveService.resolveArchiveRequest(
                Request.voice(taggedGreen), admin, true, archive, null, false, false, null);
        var voicePacket = assertInstanceOf(Voice.class, drain(adminVoice).getFirst());
        assertEquals(taggedGreen, voicePacket.data().roundId());
        assertArrayEquals(voice, voicePacket.data().bytes());

        // 5. VISUAL page resolves stored visual stream and echoes requested taggedGreen.
        var page = archive.visualPage(new VisualPackets.Request(taggedGreen, participant, 0));
        assertEquals(taggedGreen, page.round());
        assertEquals(visualStream.length, page.total());
        assertArrayEquals(visualStream, page.data());

        // 6. SHARE returns Summary stamped with taggedGreen so nearby tables work with unmodified clients.
        var shareRes = ReplayArchiveService.resolveArchiveRequest(
                Request.share(taggedGreen, BlockPos.ZERO), admin, true, archive, null, false, false, null);
        var shareSummary = assertInstanceOf(Summary.class, drain(shareRes).getFirst());
        assertEquals(taggedGreen, shareSummary.data().replay().roundId());

        // 7. Arbitrary non-origin prefix must NOT alias the stored round.
        var unrelatedRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(randomPrefix, ""), newcomer, false, archive, null, false, false, null);
        assertEquals(MISSING, assertInstanceOf(Reply.class, drain(unrelatedRes).getFirst()).status());
    }

    @Test void taggedStoredRoundDoesNotCrossAliasAcrossServerPrefixesAndAmbiguousSuffixesRefuseFallback() throws Exception {
        Path root = tempDir.resolve("guard-archive");
        var archive = new ReplayArchive(root);
        UUID participant = UUID.randomUUID();
        String mapHash = "b".repeat(64);
        var m = manifest(mapHash, 1);
        List<byte[]> patches = List.of(new byte[]{1, 2, 3});

        // Origin-tagged round saved on Server3 (ac01c0de) must NOT resolve under Server4's tag (ac02c0de).
        UUID redStored = UUID.fromString("ac01c0de-482c-4f4f-b42b-1725aa79279a");
        UUID greenQuery = UUID.fromString("ac02c0de-482c-4f4f-b42b-1725aa79279a");
        assertTrue(archive.save(redStored, 100L, mapHash,
                ReplayArchiveData.encode(summaryPacket(redStored, participant, m, 120)), patches, new byte[0]));
        assertNotNull(archive.boardSummary(redStored));
        assertNull(archive.boardSummary(greenQuery));

        // Ambiguous legacy suffix (two distinct untagged UUIDs with the same low 96 bits) refuses alias fallback.
        UUID legacyA = UUID.fromString("11111111-2222-4333-8444-555555555555");
        UUID legacyB = UUID.fromString("99999999-2222-4333-8444-555555555555");
        UUID taggedQuery = UUID.fromString("ac02c0de-2222-4333-8444-555555555555");
        assertTrue(archive.save(legacyA, 200L, mapHash,
                ReplayArchiveData.encode(summaryPacket(legacyA, participant, m, 120)), patches, new byte[0]));
        assertNotNull(archive.boardSummary(taggedQuery));
        assertTrue(archive.save(legacyB, 300L, mapHash,
                ReplayArchiveData.encode(summaryPacket(legacyB, participant, m, 120)), patches, new byte[0]));
        assertNull(archive.boardSummary(taggedQuery));
    }

    @Test void unsupportedModeAliasAndLatestFallbackAliasResolveCleanly() throws Exception {
        Path root = tempDir.resolve("unsup-and-latest");
        UUID storedUnsup = UUID.fromString("d92ee615-c96f-4adf-a7ff-50088a58c2ce");
        UUID taggedUnsup = UUID.fromString("ac01c0de-c96f-4adf-a7ff-50088a58c2ce");
        UUID unrelatedUnsup = UUID.fromString("deadbeef-c96f-4adf-a7ff-50088a58c2ce");

        var writer = new ReplayArchive(root);
        assertTrue(writer.markUnsupportedMode(storedUnsup));

        var reopened = new ReplayArchive(root);
        var unsupRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(taggedUnsup, ""), UUID.randomUUID(), false, reopened, null, false, false, null);
        assertEquals(UNSUPPORTED_MODE, assertInstanceOf(Reply.class, drain(unsupRes).getFirst()).status());

        var unrelatedRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(unrelatedUnsup, ""), UUID.randomUUID(), false, reopened, null, false, false, null);
        assertEquals(MISSING, assertInstanceOf(Reply.class, drain(unrelatedRes).getFirst()).status());

        // In-memory LatestFallback also resolves origin-tagged queries to legacy untagged rounds.
        UUID latestStored = UUID.fromString("aa722d43-482c-4f4f-b42b-1725aa79279a");
        UUID latestTagged = UUID.fromString("ac01c0de-482c-4f4f-b42b-1725aa79279a");
        UUID participant = UUID.randomUUID();
        String mapHash = "c".repeat(64);
        var m = manifest(mapHash, 1);
        byte[] patch0 = {7, 8, 9};
        var packet = summaryPacket(latestStored, participant, m, 180);
        var latest = new ReplayBoardService.LatestFallback(
                packet, ReplayArchiveData.digest(ReplayArchiveData.encode(packet)),
                new ReplayMapCapture.Result(m, List.of(patch0), patch0.length), new byte[]{4, 5});

        var latestRes = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(latestTagged, ""), UUID.randomUUID(), false, reopened, latest, false, false, null);
        var latestSummary = assertInstanceOf(Summary.class, drain(latestRes).getFirst());
        assertEquals(latestTagged, latestSummary.data().replay().roundId());

        String latestAliasedDigest = ReplayArchiveData.digest(ReplayArchiveData.encode(latestSummary.data()));
        var latestCached = ReplayArchiveService.resolveArchiveRequest(
                Request.lookup(latestTagged, latestAliasedDigest), UUID.randomUUID(), false, reopened, latest, false, false, null);
        assertEquals(CACHED, assertInstanceOf(Reply.class, drain(latestCached).getFirst()).status());
    }
}
