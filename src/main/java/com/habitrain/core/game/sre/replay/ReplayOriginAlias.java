package com.habitrain.core.game.sre.replay;

import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves legacy 3D replay UUIDs whose corresponding text {@code MatchRecord.matchId} had its high
 * 32 bits overwritten with a server-origin tag ({@code ac01c0de} / {@code ac02c0de}) during
 * {@code MatchRecordStorageSpi.BEFORE_STORE}. Exact UUID matches always take precedence; fallback
 * only triggers when the requested UUID carries a known origin prefix, the stored UUID is untagged,
 * and the 96-bit suffix uniquely identifies one stored entry.
 */
final class ReplayOriginAlias {
    private static final long PREFIX_MASK = 0xFFFFFFFF00000000L;
    private static final long RED_PREFIX_BITS = 0xAC01C0DEL << 32;
    private static final long GREEN_PREFIX_BITS = 0xAC02C0DEL << 32;

    record SuffixKey(int lowMsb, long lsb) {}

    private ReplayOriginAlias() {}

    static boolean isOriginTagged(@Nullable UUID id) {
        if (id == null) return false;
        long prefix = id.getMostSignificantBits() & PREFIX_MASK;
        return prefix == RED_PREFIX_BITS || prefix == GREEN_PREFIX_BITS;
    }

    static SuffixKey suffixOf(UUID id) {
        return new SuffixKey((int) id.getMostSignificantBits(), id.getLeastSignificantBits());
    }

    static boolean matchesLegacyAlias(@Nullable UUID requested, @Nullable UUID stored) {
        if (requested == null || stored == null) return false;
        if (requested.equals(stored)) return true;
        return isOriginTagged(requested) && !isOriginTagged(stored)
                && suffixOf(requested).equals(suffixOf(stored));
    }

    static void indexLegacy(Map<SuffixKey, Set<UUID>> index, @Nullable UUID stored) {
        if (stored == null || isOriginTagged(stored)) return;
        index.computeIfAbsent(suffixOf(stored), ignored -> new LinkedHashSet<>()).add(stored);
    }

    static void unindexLegacy(Map<SuffixKey, Set<UUID>> index, @Nullable UUID stored) {
        if (stored == null || isOriginTagged(stored)) return;
        SuffixKey key = suffixOf(stored);
        Set<UUID> candidates = index.get(key);
        if (candidates == null) return;
        candidates.remove(stored);
        if (candidates.isEmpty()) {
            index.remove(key);
        }
    }

    static @Nullable UUID resolveLegacy(Map<SuffixKey, Set<UUID>> index, @Nullable UUID requested) {
        if (requested == null || !isOriginTagged(requested)) return null;
        Set<UUID> candidates = index.get(suffixOf(requested));
        if (candidates == null || candidates.size() != 1) return null;
        return candidates.iterator().next();
    }
}
