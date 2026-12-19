package com.habitrain.core.game.sre.task;

import io.wifi.starrailexpress.game.MapContentVersion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CustomTaskBlockScannerTest {

    @AfterEach
    void tearDown() {
        MapContentVersion.clearServerCaches();
    }

    @Test
    void loadedAreaMustStillMatchThePublishedMapAndBounds() {
        var source = new CustomTaskBlockScanKey("minecraft:overworld", "station", 10, 20, 30, 110, 70, 130);
        var original = new BoundingBox(10, 20, 30, 110, 70, 130);
        assertTrue(CustomTaskBlockScanner.matchesArea(source, "station", original));
        assertFalse(CustomTaskBlockScanner.matchesArea(source, "station2", original));
        assertFalse(CustomTaskBlockScanner.matchesArea(source, "station", new BoundingBox(11, 20, 30, 111, 70, 130)));
        assertFalse(CustomTaskBlockScanner.matchesArea(source, "station", null));
    }

    @Test
    void diskKeyPreservesContentVersionInsteadOfHardcodedDiskV2() {
        var key = new CustomTaskBlockScanKey("minecraft:overworld", "station", 0, 60, 0, 32, 80, 32,
                "/world", "defs-abc", "v2:sha256deadbeef:3");
        var diskKey = CustomTaskBlockScanner.toDiskScanKey(key);
        assertEquals("v2:sha256deadbeef:3", diskKey.mapRevision());
    }

    @Test
    void mapLoadAllowsValidatedDiskReuseForEmptyAndNonEmptyMapsWhileRejectingSameNameEdits(@TempDir Path worldRoot) throws Exception {
        Path mapFile = worldRoot.resolve("train_maps/station.json");
        Files.createDirectories(mapFile.getParent());
        Files.writeString(mapFile, "{\"name\":\"station\",\"v\":1}", StandardCharsets.UTF_8);

        File cacheFile = worldRoot.resolve("map_custom_task_block_caches/station.cache.json").toFile();
        String worldId = worldRoot.toAbsolutePath().normalize().toString();
        String v1 = MapContentVersion.resolveVersion(worldRoot, "station");
        var originalTime = Files.getLastModifiedTime(mapFile);
        var keyV1 = new CustomTaskBlockScanKey("minecraft:overworld", "station", 0, 60, 0, 32, 80, 32,
                worldId, "defs-v1", v1);
        var coordinator = new CustomTaskBlockScanner.PureScanCoordinator();
        var diskReads = new AtomicInteger();
        java.util.function.Function<CustomTaskBlockScanKey, java.util.Optional<Map<BlockPos, Set<Integer>>>> diskLookup =
                k -> {
                    diskReads.incrementAndGet();
                    return CustomTaskBlockDiskCache.loadValidated(cacheFile, k);
                };

        // 1) Cold start on empty map: misses disk -> starts 1 world scan
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                coordinator.request(keyV1, false, diskLookup));
        assertEquals(CustomTaskBlockScanner.ScanState.SCANNING, coordinator.stateOf("minecraft:overworld"));

        // 2) Duplicate request while in-flight coalesces
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.COALESCED_IN_FLIGHT,
                coordinator.request(keyV1, false, diskLookup));

        // 3) Complete empty scan and persist to disk under v1
        coordinator.completeWorldScan(keyV1, Map.of());
        assertTrue(CustomTaskBlockDiskCache.save(cacheFile, CustomTaskBlockScanner.toDiskScanKey(keyV1), Map.of()));
        assertEquals(CustomTaskBlockScanner.ScanState.COMPLETE, coordinator.stateOf("minecraft:overworld"));

        // 4) Reloading same map (unmodified) preserves completed snapshot -> memory hit (0 scans)
        coordinator.onMapLoadFinished("minecraft:overworld", true, keyV1);
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.HIT_MEMORY,
                coordinator.request(keyV1, false, diskLookup));

        // 5) Simulated restart after map switch/load: disk cache is STILL enabled and hits empty v1 cache (0 world scans)
        var restarted = new CustomTaskBlockScanner.PureScanCoordinator();
        restarted.onMapLoadFinished("minecraft:overworld", true, keyV1);
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.HIT_DISK,
                restarted.request(keyV1, false, diskLookup));
        assertTrue(restarted.snapshotOf("minecraft:overworld").isEmpty());

        // 6) Even a same-length edit on a coarse clock must miss the old disk cache and rescan once.
        Files.writeString(mapFile, "{\"name\":\"station\",\"v\":2}", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(mapFile, originalTime);
        String v2 = MapContentVersion.resolveVersion(worldRoot, "station");
        assertNotEquals(v1, v2);
        var keyV2 = new CustomTaskBlockScanKey("minecraft:overworld", "station", 0, 60, 0, 32, 80, 32,
                worldId, "defs-v1", v2);
        restarted.onMapLoadFinished("minecraft:overworld", true, keyV2);
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                restarted.request(keyV2, false, diskLookup));
        BlockPos catPos = new BlockPos(10, 64, 12);
        Map<BlockPos, Set<Integer>> nonEmpty = Map.of(catPos, Set.of(CustomTaskBlockIndexLimits.CUSTOM_OVERLAY_MIN_TYPE_ID));
        restarted.completeWorldScan(keyV2, nonEmpty);
        assertTrue(CustomTaskBlockDiskCache.save(cacheFile, CustomTaskBlockScanner.toDiskScanKey(keyV2), nonEmpty));

        // 7) Warm restart hits v2 non-empty disk cache with exact entries
        var restartedV2 = new CustomTaskBlockScanner.PureScanCoordinator();
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.HIT_DISK,
                restartedV2.request(keyV2, false, diskLookup));
        assertEquals(nonEmpty, restartedV2.snapshotOf("minecraft:overworld"));

        // 8) In-world edit signal (same JSON, markMapEdited) invalidates cache cleanly
        MapContentVersion.markMapEdited(worldRoot, "station");
        String v3 = MapContentVersion.resolveVersion(worldRoot, "station");
        assertNotEquals(v2, v3);
        restartedV2.onMapEdited(worldId, "station");
        var keyV3 = new CustomTaskBlockScanKey("minecraft:overworld", "station", 0, 60, 0, 32, 80, 32,
                worldId, "defs-v1", v3);
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                restartedV2.request(keyV3, false, diskLookup));
    }

    @Test
    void rollbackCancelAndFailedScanAllowCleanRetryWithoutPoisoningDiskCache(@TempDir Path worldRoot) {
        File cacheFile = worldRoot.resolve("map_custom_task_block_caches/train.cache.json").toFile();
        String worldId = worldRoot.toAbsolutePath().normalize().toString();
        var key = new CustomTaskBlockScanKey("minecraft:overworld", "train", 0, 60, 0, 32, 80, 32,
                worldId, "defs-v1", "v2:hash:0");
        var coordinator = new CustomTaskBlockScanner.PureScanCoordinator();
        java.util.function.Function<CustomTaskBlockScanKey, java.util.Optional<Map<BlockPos, Set<Integer>>>> diskLookup =
                k -> CustomTaskBlockDiskCache.loadValidated(cacheFile, k);

        // Start scan, then abort via start rollback (cancelPending)
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                coordinator.request(key, false, diskLookup));
        coordinator.cancelPending("minecraft:overworld");
        assertEquals(CustomTaskBlockScanner.ScanState.UNSCANNED, coordinator.stateOf("minecraft:overworld"));

        // Retry scan, fail it, verify FAILED state is not treated as complete and allows next retry
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                coordinator.request(key, false, diskLookup));
        coordinator.failWorldScan(key);
        assertEquals(CustomTaskBlockScanner.ScanState.FAILED, coordinator.stateOf("minecraft:overworld"));
        assertEquals(CustomTaskBlockScanner.PureScanCoordinator.Action.STARTED_WORLD_SCAN,
                coordinator.request(key, false, diskLookup));

        // Complete scan and verify subsequent cancelPending does not wipe an already-completed snapshot
        BlockPos pos = new BlockPos(5, 64, 5);
        Map<BlockPos, Set<Integer>> data = Map.of(pos, Set.of(CustomTaskBlockIndexLimits.CUSTOM_OVERLAY_MIN_TYPE_ID));
        coordinator.completeWorldScan(key, data);
        coordinator.cancelPending("minecraft:overworld");
        assertEquals(CustomTaskBlockScanner.ScanState.COMPLETE, coordinator.stateOf("minecraft:overworld"));
        assertEquals(data, coordinator.snapshotOf("minecraft:overworld"));

        // Failed map load preserves existing snapshot
        coordinator.onMapLoadFinished("minecraft:overworld", false, key);
        assertEquals(data, coordinator.snapshotOf("minecraft:overworld"));
    }
}
