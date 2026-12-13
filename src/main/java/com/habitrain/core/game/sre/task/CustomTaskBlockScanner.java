package com.habitrain.core.game.sre.task;

import com.habitrain.core.api.TaskRegistry;
import com.habitrain.core.network.CustomTaskBlockPayload;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.game.MapContentVersion;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.concurrent.*;

public final class CustomTaskBlockScanner {
    private static final Logger LOGGER = LoggerFactory.getLogger(CustomTaskBlockScanner.class);
    private static final int TICK_BUDGET_NS = 2_000_000;
    private static final int MAX_SECTIONS_PER_TICK = 8;
    private static final int CHUNK_TIMEOUT_TICKS = 200;
    private static final int MAX_MEMORY_CACHE_ENTRIES = 16;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("habitrain_task_scan",
            Comparator.comparingLong(ChunkPos::toLong));
    private static final ThreadPoolExecutor DISK = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), work -> {
                Thread thread = new Thread(work, "habitrain-task-scan-cache");
                thread.setDaemon(true);
                return thread;
            });
    private static Session active;

    enum ScanState {
        UNSCANNED,
        SCANNING,
        COMPLETE,
        FAILED
    }

    private CustomTaskBlockScanner() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> active = new Session(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Session session = session(server);
            if (session != null) {
                active = null;
                session.clear(false);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Session session = session(server);
            if (session != null) session.tick();
        });
        MapContentVersion.registerEditListener(CustomTaskBlockScanner::onMapEdited);
    }

    public static void beginMapLoad(ServerLevel level) {
        if (level == null) return;
        Session session = session(level.getServer());
        if (session != null) session.clearDimensionForSwitch(level.dimension());
    }

    /**
     * Called when {@code MapManager.loadMap} returns.
     *
     * <p>If the load succeeded and points to a different map, bounds, task definition fingerprint,
     * or {@link MapContentVersion}, the previous snapshot/scan is cleared while keeping validated
     * disk cache reuse enabled for the newly loaded map version. If the exact same version is
     * already completed or scanning in-flight, it is preserved. Failed loads preserve the active
     * snapshot as long as its world area and version still match, and never touch other dimensions.
     */
    public static void onMapLoadFinished(ServerLevel level, boolean succeeded) {
        if (level == null) return;
        Session session = session(level.getServer());
        if (session == null) return;
        if (succeeded) {
            session.handleSuccessfulMapLoad(level);
        } else {
            session.verifyDimensionAfterFailedLoad(level.dimension());
        }
    }

    public static void onMapEdited(ServerLevel level, String normalizedMapName) {
        if (level == null) return;
        Session session = session(level.getServer());
        if (session != null) {
            session.invalidateMapEdits(level, normalizedMapName);
        }
    }

    public static void cancelPending(ServerLevel level) {
        if (level == null) return;
        Session session = session(level.getServer());
        if (session != null) session.cancelPending(level.dimension());
    }

    public static void ensureCurrent(ServerLevel level, AreasWorldComponent areas) {
        request(level, areas, false);
    }

    public static void scan(ServerLevel level, AreasWorldComponent areas) {
        request(level, areas, true);
    }

    private static void request(ServerLevel level, AreasWorldComponent areas, boolean force) {
        if (level == null) return;
        Session session = session(level.getServer());
        if (session == null) return;
        DimensionSlot slot = session.slotFor(level.dimension());
        BoundingBox bounds = resolveScanBox(areas);
        if (bounds == null) {
            slot.clear(true);
            return;
        }
        CustomTaskBlockScanKey key = createKey(level, areas, bounds);
        if (!force) {
            if (slot.context != null && slot.context.level == level && slot.context.key.equals(key)) {
                if (slot.scan != null) return;
                if (slot.state == ScanState.COMPLETE && slot.snapshot != null) return;
            }
            Map<BlockPos, Set<Integer>> cached = session.completedCache.get(key);
            if (cached != null) {
                slot.clear(false);
                slot.context = new Context(level, key);
                slot.snapshot = cached;
                slot.state = ScanState.COMPLETE;
                CustomTaskBlockPayload.broadcastToLevel(level);
                return;
            }
        } else {
            session.completedCache.remove(key);
        }
        slot.clear(true);
        slot.context = new Context(level, key);
        slot.state = ScanState.SCANNING;
        boolean allowDiskForThisScan = !force && key.mapName() != null && !key.mapName().isBlank();
        slot.scan = new Scan(slot.context, allowDiskForThisScan);
    }

    public static Map<BlockPos, Set<Integer>> snapshotFor(ServerLevel level) {
        if (level == null) return Map.of();
        Session session = session(level.getServer());
        if (session == null) return Map.of();
        DimensionSlot slot = session.dimensions.get(level.dimension());
        if (slot == null || slot.context == null || slot.state != ScanState.COMPLETE || slot.snapshot == null
                || slot.context.level != level || !slot.context.matches()) return Map.of();
        return slot.snapshot;
    }

    private static Session session(MinecraftServer server) {
        Session session = active;
        return session != null && session.server == server ? session : null;
    }

    /** Pure per-dimension invalidation coordinator shared by runtime logic and regression tests. */
    static final class MapLoadSnapshotPolicy<K> {
        private final Map<K, Map<BlockPos, Set<Integer>>> snapshots = new LinkedHashMap<>();

        void putSnapshot(K dimension, Map<BlockPos, Set<Integer>> snapshot) {
            snapshots.put(dimension, snapshot);
        }

        Map<BlockPos, Set<Integer>> snapshot(K dimension) {
            return snapshots.getOrDefault(dimension, Map.of());
        }

        /** Returns true iff {@code dimension}'s existing snapshot was cleared and needs an empty broadcast. */
        boolean onLoadFinished(K dimension, boolean succeeded, boolean currentAreaStillMatches) {
            Map<BlockPos, Set<Integer>> existing = snapshots.get(dimension);
            if (existing == null || existing.isEmpty()) {
                if (succeeded || !currentAreaStillMatches) snapshots.remove(dimension);
                return false;
            }
            if (!succeeded && currentAreaStillMatches) {
                return false;
            }
            snapshots.remove(dimension);
            return true;
        }
    }

    /**
     * Pure state-machine coordinator mirroring {@link Session} + {@link DimensionSlot} request
     * coalescing, disk cache validation, map-switch preservation, rollback cancellation, and
     * edit invalidation for deterministic JUnit verification.
     */
    static final class PureScanCoordinator {
        enum Action {
            COALESCED_IN_FLIGHT,
            HIT_MEMORY,
            HIT_DISK,
            STARTED_WORLD_SCAN
        }

        private static final class Slot {
            CustomTaskBlockScanKey key;
            ScanState state = ScanState.UNSCANNED;
            Map<BlockPos, Set<Integer>> snapshot;
        }

        private final Map<String, Slot> slots = new LinkedHashMap<>();
        private final Map<CustomTaskBlockScanKey, Map<BlockPos, Set<Integer>>> memoryCache =
                new LinkedHashMap<>(MAX_MEMORY_CACHE_ENTRIES + 1, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<CustomTaskBlockScanKey, Map<BlockPos, Set<Integer>>> eldest) {
                        return size() > MAX_MEMORY_CACHE_ENTRIES;
                    }
                };

        Action request(CustomTaskBlockScanKey key, boolean force,
                java.util.function.Function<CustomTaskBlockScanKey, Optional<Map<BlockPos, Set<Integer>>>> diskLookup) {
            Slot slot = slots.computeIfAbsent(key.dimensionId(), ignored -> new Slot());
            if (!force) {
                if (key.equals(slot.key)) {
                    if (slot.state == ScanState.SCANNING) return Action.COALESCED_IN_FLIGHT;
                    if (slot.state == ScanState.COMPLETE && slot.snapshot != null) return Action.HIT_MEMORY;
                }
                Map<BlockPos, Set<Integer>> mem = memoryCache.get(key);
                if (mem != null) {
                    slot.key = key;
                    slot.snapshot = mem;
                    slot.state = ScanState.COMPLETE;
                    return Action.HIT_MEMORY;
                }
                if (diskLookup != null && key.mapName() != null && !key.mapName().isBlank()) {
                    Optional<Map<BlockPos, Set<Integer>>> disk = diskLookup.apply(toDiskScanKey(key));
                    if (disk.isPresent()) {
                        Map<BlockPos, Set<Integer>> hit = Map.copyOf(disk.get());
                        slot.key = key;
                        slot.snapshot = hit;
                        slot.state = ScanState.COMPLETE;
                        memoryCache.put(key, hit);
                        return Action.HIT_DISK;
                    }
                }
            } else {
                memoryCache.remove(key);
            }
            slot.key = key;
            slot.snapshot = null;
            slot.state = ScanState.SCANNING;
            return Action.STARTED_WORLD_SCAN;
        }

        void completeWorldScan(CustomTaskBlockScanKey key, Map<BlockPos, Set<Integer>> result) {
            Slot slot = slots.get(key.dimensionId());
            if (slot == null || !key.equals(slot.key) || slot.state != ScanState.SCANNING) return;
            Map<BlockPos, Set<Integer>> frozen = Map.copyOf(result);
            slot.snapshot = frozen;
            slot.state = ScanState.COMPLETE;
            memoryCache.put(key, frozen);
        }

        void failWorldScan(CustomTaskBlockScanKey key) {
            Slot slot = slots.get(key.dimensionId());
            if (slot == null || !key.equals(slot.key)) return;
            slot.snapshot = null;
            slot.state = ScanState.FAILED;
        }

        void onMapLoadFinished(String dimensionId, boolean succeeded, CustomTaskBlockScanKey activeKeyAfterLoad) {
            Slot slot = slots.get(dimensionId);
            if (slot == null) return;
            if (succeeded) {
                if (activeKeyAfterLoad != null && activeKeyAfterLoad.equals(slot.key)
                        && (slot.state == ScanState.SCANNING || (slot.state == ScanState.COMPLETE && slot.snapshot != null))) {
                    return;
                }
                slot.key = null;
                slot.snapshot = null;
                slot.state = ScanState.UNSCANNED;
            } else if (slot.key != null && !slot.key.equals(activeKeyAfterLoad)) {
                slot.key = null;
                slot.snapshot = null;
                slot.state = ScanState.UNSCANNED;
            }
        }

        void cancelPending(String dimensionId) {
            Slot slot = slots.get(dimensionId);
            if (slot != null && slot.state == ScanState.SCANNING) {
                slot.key = null;
                slot.snapshot = null;
                slot.state = ScanState.UNSCANNED;
            }
        }

        void onMapEdited(String worldId, String normalizedMapName) {
            memoryCache.keySet().removeIf(k -> k.worldId().equals(worldId)
                    && (normalizedMapName.isEmpty() || MapContentVersion.normalizeMapKey(k.mapName()).equals(normalizedMapName)));
            for (Slot slot : slots.values()) {
                if (slot.key != null && slot.key.worldId().equals(worldId)
                        && (normalizedMapName.isEmpty() || MapContentVersion.normalizeMapKey(slot.key.mapName()).equals(normalizedMapName))) {
                    slot.key = null;
                    slot.snapshot = null;
                    slot.state = ScanState.UNSCANNED;
                }
            }
        }

        ScanState stateOf(String dimensionId) {
            Slot slot = slots.get(dimensionId);
            return slot == null ? ScanState.UNSCANNED : slot.state;
        }

        Map<BlockPos, Set<Integer>> snapshotOf(String dimensionId) {
            Slot slot = slots.get(dimensionId);
            return slot != null && slot.state == ScanState.COMPLETE && slot.snapshot != null ? slot.snapshot : Map.of();
        }
    }

    private static final class DimensionSlot {
        Context context;
        Scan scan;
        Map<BlockPos, Set<Integer>> snapshot;
        ScanState state = ScanState.UNSCANNED;

        void clear(boolean broadcast) {
            clearWithState(broadcast, ScanState.UNSCANNED);
        }

        void markFailed(boolean broadcast) {
            clearWithState(broadcast, ScanState.FAILED);
        }

        void cancelPendingOnly() {
            if (scan == null) return;
            scan.cancel();
            scan = null;
            context = null;
            snapshot = null;
            state = ScanState.UNSCANNED;
        }

        private void clearWithState(boolean broadcast, ScanState nextState) {
            Context previous = context;
            boolean hadSnapshot = snapshot != null && !snapshot.isEmpty();
            context = null;
            snapshot = null;
            state = nextState;
            if (scan != null) scan.cancel();
            scan = null;
            if (broadcast && hadSnapshot && previous != null) CustomTaskBlockPayload.broadcastToLevel(previous.level);
        }
    }

    private static final class Session {
        final MinecraftServer server;
        final Map<ResourceKey<Level>, DimensionSlot> dimensions = new LinkedHashMap<>();
        final Map<CustomTaskBlockScanKey, Map<BlockPos, Set<Integer>>> completedCache =
                new LinkedHashMap<>(MAX_MEMORY_CACHE_ENTRIES + 1, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<CustomTaskBlockScanKey, Map<BlockPos, Set<Integer>>> eldest) {
                        return size() > MAX_MEMORY_CACHE_ENTRIES;
                    }
                };

        Session(MinecraftServer server) { this.server = server; }

        DimensionSlot slotFor(ResourceKey<Level> dim) {
            return dimensions.computeIfAbsent(dim, ignored -> new DimensionSlot());
        }

        void clearDimensionForSwitch(ResourceKey<Level> dim) {
            DimensionSlot slot = dimensions.get(dim);
            if (slot != null) slot.clear(true);
        }

        void handleSuccessfulMapLoad(ServerLevel level) {
            DimensionSlot slot = dimensions.get(level.dimension());
            if (slot == null) return;
            var areas = AreasWorldComponent.KEY.get(level);
            BoundingBox bounds = resolveScanBox(areas);
            if (bounds != null && slot.context != null && slot.context.level == level) {
                CustomTaskBlockScanKey nextKey = createKey(level, areas, bounds);
                if (slot.context.key.equals(nextKey)
                        && (slot.scan != null || (slot.state == ScanState.COMPLETE && slot.snapshot != null))) {
                    return;
                }
            }
            slot.clear(true);
        }

        void invalidateMapEdits(ServerLevel level, String normalizedMapName) {
            String worldId = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString();
            String target = MapContentVersion.normalizeMapKey(normalizedMapName);
            completedCache.keySet().removeIf(k -> k.worldId().equals(worldId)
                    && (target.isEmpty() || MapContentVersion.normalizeMapKey(k.mapName()).equals(target)));
            DimensionSlot slot = dimensions.get(level.dimension());
            if (slot != null && slot.context != null) {
                String currentMap = MapContentVersion.normalizeMapKey(slot.context.key.mapName());
                if (target.isEmpty() || currentMap.equals(target)) {
                    slot.clear(true);
                }
            }
        }

        void verifyDimensionAfterFailedLoad(ResourceKey<Level> dim) {
            DimensionSlot slot = dimensions.get(dim);
            if (slot == null || slot.context == null) return;
            if (!slot.context.matches()) {
                slot.clear(true);
            }
        }

        void cancelPending(ResourceKey<Level> dim) {
            DimensionSlot slot = dimensions.get(dim);
            if (slot != null) slot.cancelPendingOnly();
        }

        void clear(boolean broadcast) {
            for (DimensionSlot slot : dimensions.values()) {
                slot.clear(broadcast);
            }
            dimensions.clear();
            completedCache.clear();
        }

        void tick() {
            if (dimensions.isEmpty()) return;
            boolean validateTick = server.getTickCount() % 10 == 0;
            for (DimensionSlot slot : dimensions.values()) {
                if (slot.context == null) continue;
                if (slot.scan == null && !validateTick) continue;
                if (!slot.context.matches()) {
                    slot.clear(true);
                    continue;
                }
                if (slot.scan == null) continue;
                try {
                    long startedStep = System.nanoTime();
                    var result = slot.scan.step();
                    slot.scan.longestStep = Math.max(slot.scan.longestStep, System.nanoTime() - startedStep);
                    if (result == null) continue;
                    slot.snapshot = result;
                    slot.state = ScanState.COMPLETE;
                    completedCache.put(slot.context.key, result);
                    LOGGER.info("Custom task scan completed: map={}, revision={}, source={}, sections={}, entries={}, elapsedMs={}, longestStepUs={}",
                            slot.context.key.mapName(), slot.context.key.mapRevision(), slot.scan.finished == null ? "disk" : "world",
                            slot.scan.sections, slot.snapshot.size(), (System.nanoTime() - slot.scan.startedAt) / 1_000_000, slot.scan.longestStep / 1_000);
                    if (slot.scan.finished != null) slot.scan.persist(result);
                    slot.scan = null;
                    CustomTaskBlockPayload.broadcastToLevel(slot.context.level);
                } catch (Exception failure) {
                    LOGGER.warn("Custom task scan aborted for {}", slot.context.key.mapName(), failure);
                    slot.markFailed(true);
                }
            }
        }
    }

    private record Context(ServerLevel level, CustomTaskBlockScanKey key) {
        boolean matches() {
            if (level.getServer().getLevel(level.dimension()) != level) return false;
            var areas = AreasWorldComponent.KEY.get(level);
            if (!matchesArea(key, areas == null ? null : areas.mapName, resolveScanBox(areas))) {
                return false;
            }
            String currentVersion = MapContentVersion.resolveVersion(level, areas == null ? null : areas.mapName);
            return key.mapRevision().equals(currentVersion);
        }
    }

    static boolean matchesArea(CustomTaskBlockScanKey key, String mapName, BoundingBox box) {
        return box != null && key.mapName().equals(mapName == null ? "" : mapName)
                && key.minX() == box.minX() && key.minY() == box.minY() && key.minZ() == box.minZ()
                && key.maxX() == box.maxX() && key.maxY() == box.maxY() && key.maxZ() == box.maxZ();
    }

    private static final class Scan {
        final Context context;
        final CustomTaskBlockScanKey diskKey;
        final File file;
        final Map<Block, Set<Integer>> typesByBlock;
        final CustomTaskBlockCache index = new CustomTaskBlockCache();
        final long startedAt = System.nanoTime();
        long longestStep;
        final int minY, maxY;
        int chunkX, chunkZ, sectionY;
        int sections;
        ChunkPos ticket;
        long ticketDeadline;
        Future<Optional<Map<BlockPos, Set<Integer>>>> diskRead;
        Future<Map<BlockPos, Set<Integer>>> finished;

        Scan(Context context, boolean allowDisk) {
            this.context = context;
            var key = context.key;
            diskKey = toDiskScanKey(key);
            file = CustomTaskBlockDiskCache.getCacheFile(context.level, key.mapName());
            typesByBlock = scanTypes();
            chunkX = key.minX() >> 4;
            chunkZ = key.minZ() >> 4;
            minY = Math.max(key.minY(), context.level.getMinBuildHeight());
            maxY = Math.min(key.maxY(), context.level.getMaxBuildHeight() - 1);
            sectionY = minY >> 4;
            if (allowDisk && file != null) {
                try {
                    diskRead = DISK.submit(() -> CustomTaskBlockDiskCache.loadValidated(file, diskKey));
                } catch (RejectedExecutionException busy) {
                    LOGGER.debug("Task disk cache busy; scanning {}", key.mapName());
                }
            }
        }

        Map<BlockPos, Set<Integer>> step() throws Exception {
            if (finished != null) return finished.isDone() ? finished.get() : null;
            if (diskRead != null) {
                if (!diskRead.isDone()) return null;
                var hit = diskRead.get();
                diskRead = null;
                if (hit.isPresent()) return hit.get();
            }
            var key = context.key;
            var level = context.level;
            if (typesByBlock.isEmpty() || minY > maxY || chunkX > (key.maxX() >> 4)) {
                finish();
                return null;
            }
            long deadline = System.nanoTime() + TICK_BUDGET_NS;
            for (int work = 0; work < MAX_SECTIONS_PER_TICK && System.nanoTime() - deadline < 0; work++) {
                var chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    if (ticket == null) {
                        ticket = new ChunkPos(chunkX, chunkZ);
                        ticketDeadline = (long) level.getServer().getTickCount() + CHUNK_TIMEOUT_TICKS;
                        level.getChunkSource().addRegionTicket(TICKET, ticket, 0, ticket);
                    } else if (level.getServer().getTickCount() >= ticketDeadline) {
                        throw new IllegalStateException("Timed out loading chunk " + ticket);
                    }
                    return null;
                }
                var section = chunk.getSection(level.getSectionIndex(sectionY << 4));
                if (!section.hasOnlyAir() && section.maybeHas(state -> typesByBlock.containsKey(state.getBlock()))) {
                    collect(section, key);
                }
                sections++;
                if (++sectionY <= (maxY >> 4)) continue;
                release();
                sectionY = minY >> 4;
                if (++chunkZ <= (key.maxZ() >> 4)) continue;
                chunkZ = key.minZ() >> 4;
                if (++chunkX > (key.maxX() >> 4)) {
                    finish();
                    return null;
                }
            }
            return null;
        }

        private void collect(net.minecraft.world.level.chunk.LevelChunkSection section, CustomTaskBlockScanKey key) {
            int baseX = chunkX << 4, baseY = sectionY << 4, baseZ = chunkZ << 4;
            var cursor = new BlockPos.MutableBlockPos();
            for (int x = Math.max(key.minX(), baseX); x <= Math.min(key.maxX(), baseX + 15); x++) {
                for (int z = Math.max(key.minZ(), baseZ); z <= Math.min(key.maxZ(), baseZ + 15); z++) {
                    for (int y = Math.max(minY, baseY); y <= Math.min(maxY, baseY + 15); y++) {
                        var block = section.getBlockState(x & 15, y & 15, z & 15).getBlock();
                        var types = typesByBlock.get(block);
                        if (types != null) {
                            cursor.set(x, y, z);
                            for (int type : types) index.put(cursor, type, block);
                        }
                    }
                }
            }
        }

        private void finish() {
            var completedIndex = index;
            try {
                finished = DISK.submit(completedIndex::immutableSnapshot);
            } catch (RejectedExecutionException busy) {
                LOGGER.debug("Task disk cache busy; deferring snapshot for {}", diskKey.mapName());
            }
        }

        void persist(Map<BlockPos, Set<Integer>> result) {
            if (file == null) return;
            File target = file;
            var key = diskKey;
            try {
                DISK.execute(() -> CustomTaskBlockDiskCache.save(target, key, result));
            } catch (RejectedExecutionException busy) {
                LOGGER.warn("Task disk cache busy; not saving {}", key.mapName());
            }
        }

        void cancel() {
            release();
            if (diskRead != null) diskRead.cancel(false);
            if (finished != null) finished.cancel(false);
            DISK.purge();
        }

        private void release() {
            if (ticket == null) return;
            context.level.getChunkSource().removeRegionTicket(TICKET, ticket, 0, ticket);
            ticket = null;
        }
    }

    private static Map<Block, Set<Integer>> scanTypes() {
        var map = new HashMap<Block, Set<Integer>>();
        for (var definition : TaskRegistry.getAll()) {
            int type = definition.getBlockTypeId();
            if (type < CustomTaskBlockIndexLimits.CUSTOM_OVERLAY_MIN_TYPE_ID) continue;
            for (var block : definition.getScanBlocks()) {
                if (block != Blocks.AIR) map.computeIfAbsent(block, unused -> new TreeSet<>()).add(type);
            }
            for (String id : definition.getScanBlockIds()) {
                var location = ResourceLocation.tryParse(id);
                if (location == null) continue;
                var block = BuiltInRegistries.BLOCK.get(location);
                if (block != Blocks.AIR) map.computeIfAbsent(block, unused -> new TreeSet<>()).add(type);
            }
        }
        return map;
    }

    private static CustomTaskBlockScanKey createKey(ServerLevel level, AreasWorldComponent areas, BoundingBox box) {
        String mapVersion = MapContentVersion.resolveVersion(level, areas.mapName);
        return new CustomTaskBlockScanKey(level.dimension().location().toString(), areas.mapName,
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(),
                level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString(),
                definitionFingerprint(), mapVersion);
    }

    static CustomTaskBlockScanKey toDiskScanKey(CustomTaskBlockScanKey key) {
        String revision = (key.mapRevision() == null || key.mapRevision().isBlank()) ? "disk-v2" : key.mapRevision();
        return new CustomTaskBlockScanKey(key.dimensionId(), key.mapName(), key.minX(), key.minY(), key.minZ(),
                key.maxX(), key.maxY(), key.maxZ(), key.worldId(), key.definitionFingerprint(), revision);
    }

    static CustomTaskBlockScanKey currentContext(ServerLevel level) {
        if (level == null) return null;
        var areas = AreasWorldComponent.KEY.get(level);
        var box = resolveScanBox(areas);
        return box == null ? null : toDiskScanKey(createKey(level, areas, box));
    }

    private static String definitionFingerprint() {
        List<String> definitions = new ArrayList<>();
        for (var definition : TaskRegistry.getAll()) {
            if (definition.getBlockTypeId() < CustomTaskBlockIndexLimits.CUSTOM_OVERLAY_MIN_TYPE_ID) continue;
            List<String> blocks = new ArrayList<>(definition.getScanBlockIds());
            for (Block block : definition.getScanBlocks()) blocks.add(BuiltInRegistries.BLOCK.getKey(block).toString());
            Collections.sort(blocks);
            definitions.add(definition.getFullId() + ":" + definition.getBlockTypeId() + ":" + String.join(",", blocks));
        }
        Collections.sort(definitions);
        try {
            byte[] bytes = java.security.MessageDigest.getInstance("SHA-256").digest(
                    String.join("\n", definitions).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static BoundingBox resolveScanBox(AreasWorldComponent areas) {
        if (areas == null) return null;
        AABB paste = areas.getResetPasteArea();
        if (paste == null) return null;
        AABB template = areas.getResetTemplateArea();
        BlockPos start = BlockPos.containing(paste.getMinPosition());
        if (template == null) return BoundingBox.fromCorners(start, BlockPos.containing(paste.getMaxPosition()));
        var templateBox = BoundingBox.fromCorners(BlockPos.containing(template.getMinPosition()),
                BlockPos.containing(template.getMaxPosition()));
        return BoundingBox.fromCorners(start, start.offset(templateBox.getLength()));
    }
}
