package com.habitrain.core.api.network;

import org.junit.jupiter.api.Test;

import static com.habitrain.core.api.network.C2SPolicy.Access.REQUIRE_ALIVE_IN_MATCH;
import static org.junit.jupiter.api.Assertions.*;

class C2SPolicyTest {
    @Test void roundsIntervalUpAndRejectsNonFiniteDistance() {
        var policy = new C2SPolicy(REQUIRE_ALIVE_IN_MATCH, 3, 16);
        assertEquals(334, policy.minIntervalMs());
        assertTrue(policy.permitsDistance(16));
        assertFalse(policy.permitsDistance(16.0001));
        assertFalse(policy.permitsDistance(Double.NaN));
        assertFalse(new C2SPolicy(REQUIRE_ALIVE_IN_MATCH, 1, 0).permitsDistance(0));
    }

    @Test void failsClosedWhenPolicyIsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> new C2SPolicy(REQUIRE_ALIVE_IN_MATCH, 0, 1));
        for (double invalid : new double[]{Double.NaN, -1, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new C2SPolicy(REQUIRE_ALIVE_IN_MATCH, 1, invalid));
        }
    }
}
