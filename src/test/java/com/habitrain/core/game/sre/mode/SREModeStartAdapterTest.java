package com.habitrain.core.game.sre.mode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SREModeStartAdapterTest {
    @Test
    void countsUpstreamCountdownAsAcceptanceWithoutDependingOnItsGlobalStartingFlag() {
        var countdown = io.wifi.starrailexpress.cca.SREGameWorldComponent.GameStatus.STARTING;
        assertTrue(SREModeStartAdapter.startedFrom(false, SREModeStartAdapter.isCountingDown(countdown), false));
        assertFalse(SREModeStartAdapter.isCountingDown(io.wifi.starrailexpress.cca.SREGameWorldComponent.GameStatus.INACTIVE));
    }


    @Test
    void blockingFromTreatsLookupFailureAsBlocking() {
        assertTrue(SREModeStartAdapter.blockingFrom(false, false, true));
        assertTrue(SREModeStartAdapter.blockingFrom(true, false, false));
        assertTrue(SREModeStartAdapter.blockingFrom(false, true, false));
        assertFalse(SREModeStartAdapter.blockingFrom(false, false, false));
    }

    @Test
    void startedFromTreatsLookupFailureAsNotStarted() {
        assertFalse(SREModeStartAdapter.startedFrom(false, false, true));
        assertFalse(SREModeStartAdapter.startedFrom(true, false, true));
        assertTrue(SREModeStartAdapter.startedFrom(true, false, false));
        assertTrue(SREModeStartAdapter.startedFrom(false, true, false));
        assertFalse(SREModeStartAdapter.startedFrom(false, false, false));
    }

    @Test
    void resolvesAllSixBridgedSreModesAgainstUpstreamRegistry() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        for (String shortId : java.util.List.of(
                com.habitrain.core.api.GameModeIds.ROLE_ROTATION,
                com.habitrain.core.api.GameModeIds.TNT_TAG,
                com.habitrain.core.api.GameModeIds.EVIL_WAR,
                com.habitrain.core.api.GameModeIds.SUPER_LOOSE_END,
                com.habitrain.core.api.GameModeIds.GAMBLER,
                com.habitrain.core.api.GameModeIds.ROLE_PICK)) {
            SREBridgedGameMode bridged = new SREBridgedGameMode(
                    shortId,
                    shortId,
                    net.minecraft.resources.ResourceLocation.parse(shortId),
                    java.util.List.of(com.habitrain.core.api.TaskCategory.ALL));
            var nativeMode = SREModeStartAdapter.resolveNativeMode(bridged);
            org.junit.jupiter.api.Assertions.assertNotNull(nativeMode, "Expected upstream SREGameMode for " + shortId);
            org.junit.jupiter.api.Assertions.assertEquals(shortId, nativeMode.identifier.toString());
        }
    }
}
