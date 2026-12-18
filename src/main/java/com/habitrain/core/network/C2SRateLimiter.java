package com.habitrain.core.network;

import java.util.UUID;

/** Binary compatibility for callers predating the public rate limiter. */
public final class C2SRateLimiter {
    private C2SRateLimiter() {}
    public static boolean tryAcquire(UUID player, String channel, long cooldownMs) {
        return com.habitrain.core.api.network.C2SRateLimiter.tryAcquire(player, channel, cooldownMs);
    }
    public static void clear(UUID player) {
        com.habitrain.core.api.network.C2SRateLimiter.clear(player);
    }
    public static void clearAll() {
        com.habitrain.core.api.network.C2SRateLimiter.clearAll();
    }
}
