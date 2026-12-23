package com.habitrain.core.api;

import com.habitrain.core.api.match.MatchRollbackEvents;
import com.habitrain.core.game.sre.match.MatchEventBridge;
import com.habitrain.core.misc.EffectOwnershipBridgeImpl;
import com.habitrain.core.misc.EffectOwnershipTracker;
import io.wifi.starrailexpress.contract.match.MatchCheckpointEvents;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoreApi24RollbackAndOwnershipTest {

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Holder<MobEffect> syntheticEffectHolder(String name) {
        return (Holder<MobEffect>) (Holder) Holder.direct(name);
    }

    @Test
    void coreApiDeclaresRollbackAndOwnershipCapabilities() {
        assertEquals("2.7", CoreApi.apiVersion());
        assertTrue(CoreApi.supports("player.sync"));
        assertTrue(CoreApi.capabilityVersions().get("player.sync.status"));
        assertTrue(PlayerSyncApi.snapshot(null).isEmpty());
        assertTrue(CoreApi.capabilities().contains("match.rollback"));
        assertTrue(CoreApi.capabilities().contains("effect.ownership"));
        assertTrue(CoreApi.capabilities().contains("menu.inventory"));
        assertTrue(CoreApi.supports("match.rollback"));
        assertTrue(CoreApi.supports("menu.inventory"));
    }

    @Test
    void releaseIfClaimedNeverRemovesUnownedEffects() {
        UUID p1 = UUID.randomUUID();
        Holder<MobEffect> seal = syntheticEffectHolder("seal");
        EffectOwnershipTracker.clearAll();
        try {
            assertFalse(EffectOwnershipBridgeImpl.INSTANCE.releaseIfClaimed(p1, seal, "xiaoyu:yaqi"));
            EffectOwnershipTracker.claim(p1, seal, "habitrain_core:rest_area");
            assertFalse(EffectOwnershipBridgeImpl.INSTANCE.releaseIfClaimed(p1, seal, "xiaoyu:yaqi"));
            assertTrue(EffectOwnershipBridgeImpl.INSTANCE.isClaimedBy(p1, seal, "habitrain_core:rest_area"));
            assertEquals(Set.of("habitrain_core:rest_area"),
                    EffectOwnershipBridgeImpl.INSTANCE.getSources(p1, seal));
            assertTrue(EffectOwnershipBridgeImpl.INSTANCE.releaseIfClaimed(p1, seal, "habitrain_core:rest_area"));
            assertFalse(EffectOwnershipBridgeImpl.INSTANCE.isClaimedBy(p1, seal, "habitrain_core:rest_area"));
        } finally {
            EffectOwnershipTracker.clearAll();
        }
    }

    @Test
    void matchRollbackEventsDispatchInOrderAndIsolateListenerErrors() {
        List<String> events = new ArrayList<>();
        UUID windowId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();

        MatchRollbackEvents.SNAPSHOT.register((id, level) -> events.add("snap:" + id));
        MatchRollbackEvents.SNAPSHOT.register((id, level) -> {
            throw new IllegalStateException("boom");
        });
        MatchRollbackEvents.RESTORE.register((id, level, players) -> events.add("restore:" + id + ":" + players.size()));
        MatchRollbackEvents.DISCARD.register((id, level) -> events.add("discard:" + id));

        MatchRollbackEvents.SNAPSHOT.invoker().onRollbackSnapshot(windowId, null);
        MatchRollbackEvents.RESTORE.invoker().onRollbackRestore(windowId, null, Set.of(playerId));
        MatchRollbackEvents.DISCARD.invoker().onRollbackDiscard(windowId, null);

        assertEquals(List.of(
                "snap:" + windowId,
                "restore:" + windowId + ":1",
                "discard:" + windowId
        ), events);
    }

    @Test
    void l1MatchCheckpointEventsBridgeToCoreMatchRollbackEvents() {
        MatchEventBridge.registerCheckpointBridge();
        List<String> bridged = new ArrayList<>();
        UUID windowId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();

        MatchRollbackEvents.SNAPSHOT.register((id, level) -> {
            if (windowId.equals(id)) bridged.add("snap");
        });
        MatchRollbackEvents.RESTORE.register((id, level, players) -> {
            if (windowId.equals(id)) bridged.add("restore:" + players.size());
        });
        MatchRollbackEvents.DISCARD.register((id, level) -> {
            if (windowId.equals(id)) bridged.add("discard");
        });

        MatchCheckpointEvents.CAPTURED.invoker().onCheckpointCaptured(windowId, null);
        MatchCheckpointEvents.RESTORED.invoker().onCheckpointRestored(windowId, null, Set.of(playerId));
        MatchCheckpointEvents.DISCARDED.invoker().onCheckpointDiscarded(windowId, null);

        assertEquals(List.of("snap", "restore:1", "discard"), bridged);
    }
}
