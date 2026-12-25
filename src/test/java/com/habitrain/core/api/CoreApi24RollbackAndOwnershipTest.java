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

    @Test
    void roleStateServiceRestoresPlayerSlotsAcrossRollbackWindow() {
        var service = new com.habitrain.core.role.state.RoleStateServiceImpl();
        var roleKey = com.habitrain.core.api.role.v3.RoleKey.of("test", "rollback_role");
        var spec = com.habitrain.core.api.role.v3.state.RoleStateSpec.of("test", "charges", Integer.class)
                .role(roleKey)
                .scope(com.habitrain.core.api.role.v3.state.StateScope.PLAYER)
                .persistence(com.habitrain.core.api.role.v3.state.Persistence.ROUND)
                .defaultValue(() -> 0)
                .build();
        var key = com.habitrain.core.role.extension.RoleTestBindings.register(service, spec);

        UUID restoredPlayer = UUID.randomUUID();
        UUID freshInWindowPlayer = UUID.randomUUID();
        UUID excludedPlayer = UUID.randomUUID();
        UUID windowId = UUID.randomUUID();

        service.set(key, restoredPlayer, 3);
        service.set(key, excludedPlayer, 5);
        service.captureRollbackWindow(windowId);

        // Mutate players during rollback window
        service.set(key, restoredPlayer, 0);
        service.set(key, freshInWindowPlayer, 7);
        service.set(key, excludedPlayer, 1);

        // Only restoredPlayer and freshInWindowPlayer are included -> revert to 3 and default 0, excludedPlayer stays 1
        service.restoreRollbackWindow(windowId, Set.of(restoredPlayer, freshInWindowPlayer));
        assertEquals(3, service.get(key, restoredPlayer));
        assertEquals(0, service.get(key, freshInWindowPlayer));
        assertEquals(1, service.get(key, excludedPlayer));
    }
}
