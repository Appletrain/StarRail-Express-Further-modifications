package com.habitrain.core.api.network;

import java.util.Objects;

/**
 * Required server policy for an addon channel. A zero distance means a non-positional action.
 * ALLOW_IN_PLAY_ZONE additionally permits a live player in a registered training/play area.
 */
public record C2SPolicy(Access access, int maxRatePerSecond, double maxInteractDistanceSq) {
    public enum Access { REQUIRE_ALIVE_IN_MATCH, ALLOW_IN_PLAY_ZONE }

    public C2SPolicy {
        Objects.requireNonNull(access, "access");
        if (maxRatePerSecond <= 0 || maxRatePerSecond > 1000) {
            throw new IllegalArgumentException("Rate must be between 1 and 1000 packets per second");
        }
        if (!Double.isFinite(maxInteractDistanceSq) || maxInteractDistanceSq < 0) {
            throw new IllegalArgumentException("Expected a finite, non-negative squared distance");
        }
    }

    long minIntervalMs() {
        return Math.ceilDiv(1000, maxRatePerSecond);
    }

    boolean permitsDistance(double squared) {
        return maxInteractDistanceSq > 0 && squared >= 0 && squared <= maxInteractDistanceSq;
    }
}
