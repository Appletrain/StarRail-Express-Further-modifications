package com.habitrain.core.scene.client;

import org.jetbrains.annotations.Nullable;

/**
 * Small bounded LRU cache of CPU-sorted translucent index byte arrays per {@code SceneMeshSet.SortedBuffer}.
 *
 * <p>Eliminates per-frame translucent re-sort thrashing when multiple loop or orbit copies share one
 * {@link SceneMeshSet} (each seeing a different mesh-local camera position), and scales the re-sort
 * distance threshold smoothly with camera distance outside the scene.</p>
 */
final class SceneTranslucentSortCache {
    static final float MIN_THRESHOLD = 0.5f;
    static final float MAX_THRESHOLD = 4.0f;
    static final float DISTANCE_SCALE = 0.02f;
    static final int MAX_ENTRIES = 4;
    static final int MAX_CACHEABLE_BYTES = 131_072; // 128 KiB per slot -> <= 512 KiB max per buffer

    enum LookupOutcome {
        /** Current GPU index buffer already matches camera within threshold (0 CPU sort, 0 GPU upload). */
        GPU_ALREADY_CURRENT,
        /** Another cached copy slot matches camera within threshold (0 CPU sort, 1 GPU index upload). */
        CPU_CACHE_HIT,
        /** No cached entry within threshold (requires CPU sort + GPU index upload). */
        MISS
    }

    record LookupResult(LookupOutcome outcome, byte @Nullable [] cachedIndexBytes) {
        static final LookupResult CURRENT = new LookupResult(LookupOutcome.GPU_ALREADY_CURRENT, null);
        static final LookupResult MISS = new LookupResult(LookupOutcome.MISS, null);
    }

    private static final class Entry {
        float x;
        float y;
        float z;
        byte @Nullable [] indexBytes;
        long lastUsedSeq;
    }

    private final Entry[] entries = new Entry[MAX_ENTRIES];
    private int size;
    private int activeIndex = -1;
    private long useSeq;

    static float adaptiveThresholdSq(float camX, float camY, float camZ) {
        double dist = Math.sqrt((double) camX * camX + (double) camY * camY + (double) camZ * camZ);
        float threshold = (float) Math.min(MAX_THRESHOLD, Math.max(MIN_THRESHOLD, dist * DISTANCE_SCALE));
        return threshold * threshold;
    }

    private static float distSq(Entry e, float x, float y, float z) {
        float dx = x - e.x;
        float dy = y - e.y;
        float dz = z - e.z;
        return dx * dx + dy * dy + dz * dz;
    }

    LookupResult lookup(float camX, float camY, float camZ) {
        float thresholdSq = adaptiveThresholdSq(camX, camY, camZ);
        if (activeIndex >= 0 && activeIndex < size) {
            Entry active = entries[activeIndex];
            if (distSq(active, camX, camY, camZ) < thresholdSq) {
                active.lastUsedSeq = ++useSeq;
                return LookupResult.CURRENT;
            }
        }
        int bestIdx = -1;
        float bestDistSq = thresholdSq;
        for (int i = 0; i < size; i++) {
            if (i == activeIndex) {
                continue;
            }
            Entry e = entries[i];
            if (e.indexBytes == null) {
                continue;
            }
            float d2 = distSq(e, camX, camY, camZ);
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                bestIdx = i;
            }
        }
        if (bestIdx >= 0) {
            Entry hit = entries[bestIdx];
            hit.lastUsedSeq = ++useSeq;
            activeIndex = bestIdx;
            return new LookupResult(LookupOutcome.CPU_CACHE_HIT, hit.indexBytes);
        }
        return LookupResult.MISS;
    }

    void recordSorted(float camX, float camY, float camZ, byte @Nullable [] indexBytesCopy) {
        byte[] stored = (indexBytesCopy != null && indexBytesCopy.length <= MAX_CACHEABLE_BYTES)
                ? indexBytesCopy
                : null;
        int slot;
        if (stored == null) {
            // Buffer exceeds cacheable byte cap: track only the active GPU position in slot 0.
            clear();
            Entry e = new Entry();
            e.x = camX;
            e.y = camY;
            e.z = camZ;
            e.indexBytes = null;
            e.lastUsedSeq = ++useSeq;
            entries[0] = e;
            size = 1;
            activeIndex = 0;
            return;
        }
        if (size < MAX_ENTRIES) {
            slot = size++;
            entries[slot] = new Entry();
        } else {
            slot = 0;
            long oldest = entries[0].lastUsedSeq;
            for (int i = 1; i < size; i++) {
                if (entries[i].lastUsedSeq < oldest) {
                    oldest = entries[i].lastUsedSeq;
                    slot = i;
                }
            }
        }
        Entry target = entries[slot];
        target.x = camX;
        target.y = camY;
        target.z = camZ;
        target.indexBytes = stored;
        target.lastUsedSeq = ++useSeq;
        activeIndex = slot;
    }

    int cachedSlotCount() {
        return size;
    }

    void clear() {
        for (int i = 0; i < size; i++) {
            entries[i] = null;
        }
        size = 0;
        activeIndex = -1;
    }
}
