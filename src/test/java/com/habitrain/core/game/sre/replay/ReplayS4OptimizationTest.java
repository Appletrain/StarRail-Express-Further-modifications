package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.match.MatchWinFaction;
import com.habitrain.core.api.match.MatchWinKind;
import com.habitrain.core.api.match.replay.LastMatchReplay;
import com.habitrain.core.api.match.replay.ReplayBlockDelta;
import com.habitrain.core.api.match.replay.ReplayEntityTrack;
import com.habitrain.core.api.match.replay.ReplayGameSoundData;
import com.habitrain.core.api.match.replay.ReplaySkillEvent;
import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.network.replay.ReplayTracks;
import com.habitrain.core.scene.replay.ReplayVoiceData;
import io.wifi.starrailexpress.api.OriginalRole;
import io.wifi.starrailexpress.api.SRERole;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.habitrain.core.api.match.replay.LastMatchReplay.*;
import static org.junit.jupiter.api.Assertions.*;

class ReplayS4OptimizationTest {

    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void roleResolutionCacheReusesUnchangedRolesAndInvalidatesOnSnapshotHotReload() {
        var cache = new MatchReplayRecorder.RoleResolutionCache();
        Object snapV1 = new Object();
        Object snapV2 = new Object();

        SRERole civ = new OriginalRole(ResourceLocation.fromNamespaceAndPath("test", "civilian"),
                0x36E51B, true, false, SRERole.MoodType.REAL, 200, false);
        SRERole killer = new OriginalRole(ResourceLocation.fromNamespaceAndPath("test", "killer"),
                0xC13838, false, true, SRERole.MoodType.FAKE, -1, true);

        var r1 = cache.resolve(civ, snapV1, () -> new MatchReplayRecorder.Role("sre:civilian", 0x112233));
        for (int i = 0; i < 100; i++) {
            assertSame(r1, cache.resolve(civ, snapV1, () -> fail("Unchanged role must hit cache")));
        }
        assertEquals(1, cache.missCountForTest());

        var r2 = cache.resolve(killer, snapV1, () -> new MatchReplayRecorder.Role("sre:killer", 0xAA0000));
        assertEquals("sre:killer", r2.id());
        assertEquals(2, cache.missCountForTest());

        // Hot-reload snapshot token forces re-resolution with updated color
        var r1Reloaded = cache.resolve(civ, snapV2, () -> new MatchReplayRecorder.Role("sre:civilian", 0x445566));
        assertEquals(0x445566, r1Reloaded.color());
        assertEquals(3, cache.missCountForTest());
        assertSame(r1Reloaded, cache.resolve(civ, snapV2, () -> fail("Post-reload unchanged role must hit cache")));
    }

    @Test
    void heldItemCacheReusesUnchangedItemsAndInvalidatesOnSwapOrComponentChange() {
        var cache = new MatchReplayRecorder.HeldItemCache();

        assertEquals("", cache.resolve(null));
        assertEquals("", cache.resolve(ItemStack.EMPTY));
        assertEquals(0, cache.resolveCountForTest());

        ItemStack apples = new ItemStack(Items.APPLE, 4);
        String first = cache.resolve(apples);
        assertEquals("minecraft:apple", first);
        assertEquals(1, cache.resolveCountForTest());

        // Same item + same components with changed count still hits cache
        apples.setCount(2);
        assertEquals("minecraft:apple", cache.resolve(apples));
        assertEquals(1, cache.resolveCountForTest());

        // Component mutation invalidates cache immediately
        CompoundTag custom = new CompoundTag();
        custom.putString("TagKey", "v1");
        apples.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));
        assertEquals("minecraft:apple", cache.resolve(apples));
        assertEquals(2, cache.resolveCountForTest());
        assertEquals("minecraft:apple", cache.resolve(apples));
        assertEquals(2, cache.resolveCountForTest());

        // Swapping item invalidates cache
        ItemStack compass = new ItemStack(Items.COMPASS, 1);
        assertEquals("minecraft:compass", cache.resolve(compass));
        assertEquals(3, cache.resolveCountForTest());

        // Dropping to empty resets cache cleanly
        assertEquals("", cache.resolve(ItemStack.EMPTY));
        assertEquals("minecraft:compass", cache.resolve(compass));
        assertEquals(4, cache.resolveCountForTest());
    }

    @Test
    void segmentedVoicePosTrackMatchesFlatLookupAcrossSegmentsWorldBordersAndDedup() {
        UUID roundId = UUID.randomUUID();
        MatchVoiceRecorder.beginTestRound(roundId, new SceneBounds(0, 0, 0, 200, 40, 200));
        try {
            UUID mover = UUID.randomUUID();
            UUID stationary = UUID.randomUUID();
            UUID drifter = UUID.randomUUID();
            UUID teleporter = UUID.randomUUID();

            // 1) Moving player crossing > 4 full 256-sample segments (1,100 ticks)
            for (int t = 10; t < 1110; t++) {
                MatchVoiceRecorder.recordPositionForTest(roundId, mover, t, t * 0.5, 64.0, -t * 0.25, t < 900);
            }
            assertNull(MatchVoiceRecorder.lookupPosForTest(roundId, mover, 9), "Before first tick must return null");
            double[] atFirst = MatchVoiceRecorder.lookupPosForTest(roundId, mover, 10);
            assertNotNull(atFirst);
            assertEquals(10.0, atFirst[0]);
            assertEquals(5.0, atFirst[1], 1e-3);
            assertEquals(1.0, atFirst[4]);

            // Check exact segment boundaries (index 255 -> tick 265, index 256 -> tick 266, index 512 -> tick 522)
            for (int probe : new int[]{265, 266, 521, 522, 899, 900, 1109, 2000}) {
                int expectedTick = Math.min(probe, 1109);
                double[] actual = MatchVoiceRecorder.lookupPosForTest(roundId, mover, probe);
                assertNotNull(actual, "Missing lookup for tick " + probe);
                assertEquals(expectedTick, actual[0]);
                assertEquals(expectedTick * 0.5, actual[1], 1e-3);
                assertEquals(64.0, actual[2], 1e-3);
                assertEquals(-expectedTick * 0.25, actual[3], 1e-3);
                assertEquals(expectedTick < 900 ? 1.0 : 0.0, actual[4]);
            }

            // 2) Stationary player across 24,000 ticks (20 minutes) deduplicates to 1 sample!
            for (int t = 0; t < 24_000; t++) {
                MatchVoiceRecorder.recordPositionForTest(roundId, stationary, t, 20.0, 4.0, 20.0, true);
            }
            double[] statLookup = MatchVoiceRecorder.lookupPosForTest(roundId, stationary, 23_500);
            assertNotNull(statLookup);
            assertEquals(0.0, statLookup[0]);
            assertEquals(20.0, statLookup[1], 1e-3);

            // 3) Slow cumulative drift (0.05m/tick -> stays within 0.2m threshold of actual 1.0m position)
            for (int t = 0; t <= 20; t++) {
                MatchVoiceRecorder.recordPositionForTest(roundId, drifter, t, t * 0.05, 4.0, 0.0, true);
            }
            double[] drifted = MatchVoiceRecorder.lookupPosForTest(roundId, drifter, 20);
            assertNotNull(drifted);
            assertTrue(Math.abs(1.0 - drifted[1]) < 0.201, "Cumulative slow drift must stay within 0.2m: " + drifted[1]);

            // 4) World-border coordinates + 50,000 block teleport maintains sub-millimeter precision
            MatchVoiceRecorder.recordPositionForTest(roundId, teleporter, 0, 29_500_000.375, 70.125, -29_123_456.625, true);
            MatchVoiceRecorder.recordPositionForTest(roundId, teleporter, 5, 29_500_005.875, 70.125, -29_123_450.125, true);
            MatchVoiceRecorder.recordPositionForTest(roundId, teleporter, 10, -10_000.25, 80.5, 50_000.75, true);
            double[] nearBorder = MatchVoiceRecorder.lookupPosForTest(roundId, teleporter, 5);
            double[] afterTp = MatchVoiceRecorder.lookupPosForTest(roundId, teleporter, 10);
            assertNotNull(nearBorder);
            assertNotNull(afterTp);
            assertEquals(29_500_005.875, nearBorder[1], 1e-3);
            assertEquals(-29_123_450.125, nearBorder[3], 1e-3);
            assertEquals(-10_000.25, afterTp[1], 1e-3);
            assertEquals(50_000.75, afterTp[3], 1e-3);

            MatchVoiceRecorder.RetentionMetrics metrics = MatchVoiceRecorder.retentionMetricsForTest(roundId);
            assertNotNull(metrics);
            assertEquals(4, metrics.playerTracks());
            // 1100 (mover) + 1 (stationary) + ~6 (drifter) + 3 (teleporter) = ~1110 total samples!
            assertTrue(metrics.totalPosSamples() < 1120, "Stationary player must not inflate sample count: " + metrics.totalPosSamples());
            assertTrue(metrics.totalPosSegments() >= 5);
            assertTrue(metrics.peakPosHistoryBytes() > 0 && metrics.peakPosHistoryBytes() < 64 * 1024,
                    "Compact segmented history expected <64 KiB, got " + metrics.peakPosHistoryBytes());
        } finally {
            MatchVoiceRecorder.reset();
        }
    }

    @Test
    void detachedSoundBuildAndDeferredSummaryMaterializeMatchSortingClampingAndBudget() {
        UUID roundId = UUID.randomUUID();
        SceneBounds bounds = new SceneBounds(0, 0, 0, 64, 32, 64);

        GlobalMatchSoundRecorder.beginTest(roundId, bounds);
        var detachedEmpty = GlobalMatchSoundRecorder.detach(roundId);
        assertNull(detachedEmpty);

        // Build unsorted events, spans, block deltas, out-of-range entity samples, and skill events
        UUID p1 = UUID.randomUUID();
        Position pos = Position.quantize(4, 4, 4);
        List<Node> events = new ArrayList<>(List.of(
                new Node(2, 50, Kind.KILL, p1, null, pos, pos, "late", HIT),
                new Node(1, 10, Kind.GUNSHOT, p1, null, pos, pos, "early", 0),
                new Node(3, 50, Kind.DISGUISE, p1, null, pos, pos, "tie-later-id", 0)
        ));
        List<Span> spans = new ArrayList<>(List.of(
                new Span(SpanKind.PSYCHO, p1, 80, 120),
                new Span(SpanKind.BLACKOUT, null, 20, 40)
        ));
        List<ReplayBlockDelta> deltas = new ArrayList<>(List.of(
                new ReplayBlockDelta(90, 1, 2, 3, "minecraft:air", ReplayBlockDelta.REASON_WALL_BREAK),
                new ReplayBlockDelta(15, 1, 2, 3, "minecraft:stone", ReplayBlockDelta.REASON_WALL_PLACE)
        ));
        List<MatchReplayRecorder.RawEntityTrack> rawEntities = List.of(
                new MatchReplayRecorder.RawEntityTrack(
                        UUID.randomUUID(), ReplayEntityTrack.EntityKind.CORPSE, "sre:corpse",
                        null, p1, 0.5f,
                        List.of(
                                new ReplayEntityTrack.EntitySample(20, pos, (byte) 0, (byte) 0, ReplayEntityTrack.FLAG_ACTIVE),
                                new ReplayEntityTrack.EntitySample(10, pos, (byte) 0, (byte) 0, ReplayEntityTrack.FLAG_ACTIVE),
                                new ReplayEntityTrack.EntitySample(150, pos, (byte) 0, (byte) 0, ReplayEntityTrack.FLAG_BREAK)
                        )
                )
        );
        List<ReplaySkillEvent> skills = new ArrayList<>(List.of(
                new ReplaySkillEvent(20, 60, "test:b", "B", ReplaySkillEvent.CAT_EFFECT, p1, null, "sre:civilian", 0xFFFFFF, pos, null, 20, "", false),
                new ReplaySkillEvent(10, 30, "test:a", "A", ReplaySkillEvent.CAT_EFFECT, p1, null, "sre:civilian", 0xFFFFFF, pos, null, 20, "", false)
        ));

        var deferred = new MatchReplayRecorder.DeferredSummary(
                roundId, 1000L, 100, "test_map", "murder", "PASSENGERS", MatchWinKind.INNOCENT,
                "", "", "", 0, bounds,
                List.of(new Participant(p1, "Alice", "sre:civilian", 0x00FF00, "sre:civilian", 0x00FF00,
                        MatchWinFaction.PASSENGER, true, 5, 0, 10, 0, List.of())),
                events, spans, p1, 1, false, List.of(),
                deltas, rawEntities, skills, null, 12_345L
        );

        MatchReplayRecorder.MaterializedSummary mat = deferred.materialize();
        assertTrue(mat.normalizeNanos() >= 0);
        assertTrue(mat.soundBuildNanos() >= 0);
        LastMatchReplay summary = mat.summary();

        assertEquals(List.of(10, 50, 50), summary.events().stream().map(Node::tick).toList());
        assertEquals(List.of(1, 2, 3), summary.events().stream().map(Node::eventId).toList());
        assertEquals(List.of(20, 80), summary.spans().stream().map(Span::startTick).toList());
        assertEquals(List.of(15, 90), summary.blockDeltas().stream().map(ReplayBlockDelta::tick).toList());
        assertEquals(List.of(30, 60), summary.skillEvents().stream().map(ReplaySkillEvent::tick).toList());
        assertEquals(1, summary.entityTracks().size());
        assertEquals(List.of(20, 20, 100), summary.entityTracks().getFirst().samples().stream()
                .map(ReplayEntityTrack.EntitySample::tick).toList());
        assertEquals(ReplayGameSoundData.EMPTY, summary.gameSounds());
    }

    @Test
    void qualityConstraintsPreserveFastTurnsAndImpulseActionsInV2Track() {
        List<Sample> track = new ArrayList<>();
        Position p0 = Position.quantize(10, 4, 10);
        // Fast yaw turn across consecutive ticks must NOT be collapsed
        for (int t = 0; t < 10; t++) {
            byte yaw = Sample.quantizeYaw(t * 36f);
            int act = (t == 5) ? ACT_SWING_MAIN : (t == 7 ? ACT_HURT_FLASH : 0);
            ReplayTracks.appendV2(track, new Sample(t * 2, p0, yaw, ALIVE, (byte) 0, yaw, act, 0, "minecraft:iron_sword", "", null));
        }
        assertEquals(10, track.size(), "Rapid turns and impulse actions must retain full precision");
        assertTrue((track.get(5).actionFlags() & ACT_SWING_MAIN) != 0);
        assertTrue((track.get(7).actionFlags() & ACT_HURT_FLASH) != 0);
    }

    @Test
    void initialChunkBlockEntitiesScanEachChunkOnceAcrossAllSections() throws Exception {
        var recorder = new MatchVisualRecorder(UUID.randomUUID(), new SceneBounds(0, 0, 0, 32, 64, 32));
        long chunkKey = net.minecraft.world.level.ChunkPos.asLong(0, 0);
        var inBoundsPos1 = new net.minecraft.core.BlockPos(2, 5, 3);
        var inBoundsPos2 = new net.minecraft.core.BlockPos(4, 35, 6);
        var outOfBoundsPos = new net.minecraft.core.BlockPos(40, 5, 3);

        var be1 = new net.minecraft.world.level.block.entity.ChestBlockEntity(inBoundsPos1, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var be2 = new net.minecraft.world.level.block.entity.ChestBlockEntity(inBoundsPos2, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var beOut = new net.minecraft.world.level.block.entity.ChestBlockEntity(outOfBoundsPos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());

        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.entity.BlockEntity> map = new java.util.LinkedHashMap<>();
        map.put(inBoundsPos1, be1);
        map.put(inBoundsPos2, be2);
        map.put(outOfBoundsPos, beOut);

        var tagCalls = new java.util.concurrent.atomic.AtomicInteger();
        // Simulate visiting 16 vertical sections of the same chunk
        for (int sec = 0; sec < 16; sec++) {
            recorder.initialChunk(chunkKey, map, entity -> {
                tagCalls.incrementAndGet();
                var tag = new CompoundTag();
                tag.putString("k", "v");
                return tag;
            }, sec);
        }

        assertEquals(1, recorder.initialChunkScanCountForTest(), "Chunk block entities must be scanned only once");
        assertEquals(2, tagCalls.get(), "Only in-bounds block entities should serialize update tags once");
        var metrics = recorder.tape.metrics();
        assertEquals(2, metrics.countForKind(com.habitrain.core.network.replay.VisualTape.TILE));
    }

    @Test
    void detachedSoundBuilderTrimsFootstepsWhenCompressedBudgetExceeded() {
        List<String> dict = List.of("minecraft:block.stone.step", "starrailexpress:item.revolver.shoot");
        List<ReplayGameSoundData.Cue> cues = new ArrayList<>();
        // Generate high-entropy footstep cues + important gunshots to exceed 200 KiB compressed budget
        var rng = new java.util.Random(42L);
        for (int i = 0; i < 25_000; i++) {
            int dictId = (i % 500 == 0) ? 1 : 0;
            cues.add(new ReplayGameSoundData.Cue(
                    i * 50 + rng.nextInt(49),
                    dictId,
                    ReplayGameSoundData.CAT_PLAYERS,
                    (short) rng.nextInt(4000),
                    (short) rng.nextInt(400),
                    (short) rng.nextInt(4000),
                    20 + rng.nextInt(80),
                    30 + rng.nextInt(100),
                    null,
                    ReplayGameSoundData.AudibilityScope.WORLD_3D
            ));
        }
        var detached = new GlobalMatchSoundRecorder.DetachedSounds(dict, cues);
        ReplayGameSoundData built = detached.build();
        assertTrue(built.toCompressedBytes().length <= 200 * 1024, "Built sounds must stay within 200 KiB budget");
        assertTrue(built.cues().stream().anyMatch(c -> c.soundDictId() == 1), "Gunshot cues must be preserved");
        assertTrue(built.cues().size() < cues.size(), "Oversized footsteps must be trimmed off-thread");
    }
}
