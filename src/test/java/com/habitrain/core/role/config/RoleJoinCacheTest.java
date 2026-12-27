package com.habitrain.core.role.config;

import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.api.role.v3.RoleSnapshotId;
import com.habitrain.core.network.RoleSnapshotPayload;
import com.habitrain.core.role.config.RoleJoinCache.Scope;
import com.habitrain.core.role.extension.ManagedRoleEntry;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class RoleJoinCacheTest {
    private final UUID server = UUID.randomUUID();
    private final RoleSnapshot lobby = snapshot(1);
    private final List<ManagedRoleEntry<?>> rows = List.of();
    private final Scope login = new Scope(server, 10, 1, 1, lobby, null, null, null, rows);

    private static RoleSnapshot snapshot(int id) {
        return new RoleSnapshot(new RoleSnapshotId(id), Map.of(), Map.of(), Set.of());
    }

    @BeforeEach
    @AfterEach
    void reset() throws Exception {
        RoleJoinCache.clear();
        RoleSnapshotManager.INSTANCE.clear();
        RoleExtensionConfigService.INSTANCE.resetForTests();
        setRegistry("frozen", false);
        setRegistry("compiledEntries", List.of());
    }

    private static void setRegistry(String name, Object value) throws Exception {
        var field = RoleExtensionRegistry.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(RoleExtensionRegistry.INSTANCE, value);
    }

    @Test
    void sameTickJoinsShareOnlyThePublicProjectionAndReconnectBuildsFresh() throws Exception {
        setRegistry("frozen", true);
        RoleSnapshotManager.INSTANCE.setLobby(lobby);
        var baseline = RoleSnapshotService.build();
        var projection = RoleJoinCache.snapshotFor(login);
        assertEquals(baseline, projection);
        for (int i = 1; i < 40; i++) {
            assertSame(projection, RoleJoinCache.snapshotFor(login));
        }
        assertEquals(RoleManifestService.build(), RoleJoinCache.manifestFor(login));
        assertNotSame(projection, RoleJoinCache.snapshotFor(null));
        RoleJoinCache.clear();
        assertNotSame(projection, RoleJoinCache.snapshotFor(login));
    }

    @Test
    void serverTickRevisionPhaseOrRecompileInvalidateEvenWhenSnapshotIdsMatch() {
        for (Scope changed : List.of(
                new Scope(UUID.randomUUID(), 10, 1, 1, lobby, null, null, null, rows),
                new Scope(server, 11, 1, 1, lobby, null, null, null, rows),
                new Scope(server, 10, 2, 1, lobby, null, null, null, rows),
                new Scope(server, 10, 1, 2, lobby, null, null, null, rows),
                new Scope(server, 10, 1, 1, snapshot(1), null, null, null, rows),
                new Scope(server, 10, 1, 1, lobby, lobby, null, null, rows),
                new Scope(server, 10, 1, 1, lobby, null, lobby, null, rows),
                new Scope(server, 10, 1, 1, lobby, null, null, snapshot(2), rows),
                new Scope(server, 10, 1, 1, lobby, null, null, null, new ArrayList<>()))) {
            assertFalse(login.matches(changed));
        }
    }

    @Test
    void configChangeBetweenPacketsDiscardsProjectionAndRoundManifestWinsThroughSettlement() throws Exception {
        setRegistry("frozen", true);
        var slots = RoleSnapshotManager.INSTANCE;
        slots.setLobby(lobby);
        var projection = RoleJoinCache.snapshotFor(login);
        RoleExtensionConfigService.INSTANCE.setProviderEnabled("example", false);
        var changed = new Scope(server, 10, 1, 2, lobby, null, null, null, rows);
        assertEquals(RoleManifestService.build(), RoleJoinCache.manifestFor(changed));
        assertNotSame(projection, RoleJoinCache.snapshotFor(changed));
        slots.beginRound();
        var frozen = RoleManifestService.build();
        slots.queuePending(snapshot(2));
        var live = new RoleSnapshotPayload(List.of(), "live", null, "live-hash", "live-config");
        assertSame(frozen, RoleManifestService.build(live));
        slots.endRound();
        assertSame(frozen, RoleManifestService.build(live));
    }
}
