package com.habitrain.core.api.network;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Zero-allocation lock-free per-player C2S cooldown limiter.
 * Partitioned by player {@link UUID} so steady-state packets never format strings,
 * box primitives, or allocate lambdas, and {@link #clear(UUID)} is O(1).
 */
public final class C2SRateLimiter {
    private static final ConcurrentMap<UUID, ConcurrentHashMap<String, AtomicLong>> WINDOWS =
            new ConcurrentHashMap<>();

    private C2SRateLimiter() {}

    public static boolean tryAcquire(UUID playerId, String channel, long cooldownMs) {
        if (playerId == null || channel == null || cooldownMs <= 0) {
            return true;
        }
        long now = System.nanoTime();
        long cooldownNanos = TimeUnit.MILLISECONDS.toNanos(cooldownMs);
        ConcurrentHashMap<String, AtomicLong> playerSlots = WINDOWS.get(playerId);
        if (playerSlots == null) {
            ConcurrentHashMap<String, AtomicLong> created = new ConcurrentHashMap<>(8);
            ConcurrentHashMap<String, AtomicLong> raced = WINDOWS.putIfAbsent(playerId, created);
            playerSlots = raced != null ? raced : created;
        }
        AtomicLong stamp = playerSlots.get(channel);
        if (stamp == null) {
            AtomicLong fresh = new AtomicLong(now);
            AtomicLong existing = playerSlots.putIfAbsent(channel, fresh);
            if (existing == null) {
                return true;
            }
            stamp = existing;
        }
        while (true) {
            long prev = stamp.get();
            if (now - prev < cooldownNanos) {
                return false;
            }
            if (stamp.compareAndSet(prev, now)) {
                return true;
            }
        }
    }

    static void rewindForTest(UUID playerId, String channel, long deltaNanos) {
        var playerSlots = WINDOWS.get(playerId);
        if (playerSlots != null) {
            var stamp = playerSlots.get(channel);
            if (stamp != null) {
                stamp.addAndGet(-deltaNanos);
            }
        }
    }

    public static void clear(UUID playerId) {
        if (playerId != null) {
            WINDOWS.remove(playerId);
        }
    }

    public static void clearAll() {
        WINDOWS.clear();
    }
}
