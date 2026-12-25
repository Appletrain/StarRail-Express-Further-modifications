package com.habitrain.core.game.sre.map;

import com.habitrain.core.network.ServerMapConfigPackets.MapSummary;
import com.habitrain.core.network.ServerMapConfigPackets.ReadSnapshot;
import com.habitrain.core.network.ServerMapConfigPackets.SaveResult;
import com.habitrain.core.network.ServerMapConfigPackets.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ServerMapConfigServiceTest {

    @Test
    void permissionPolicyMatchesOp2ReadAndOp3Write() {
        assertFalse(ServerMapConfigService.canRead(false, false));
        assertTrue(ServerMapConfigService.canRead(true, false));
        assertTrue(ServerMapConfigService.canRead(false, true));

        assertFalse(ServerMapConfigService.canWrite(false, false));
        assertTrue(ServerMapConfigService.canWrite(true, false));
        assertTrue(ServerMapConfigService.canWrite(false, true));
    }

    @Test
    void unifiedMapConfigAccessFollowsOp2AndMapGateOrFullMenuGate() {
        // Singleplayer owner always allowed
        assertTrue(ServerMapConfigService.canAccessMapConfig(false, true, false, true, false, true, false));
        // Non-OP denied even if in allowlists
        assertFalse(ServerMapConfigService.canAccessMapConfig(false, false, true, true, true, true, true));
        // Dedicated: OP2 without either grant denied when both gates enabled
        assertFalse(ServerMapConfigService.canAccessMapConfig(true, false, true, true, false, true, false));
        // Dedicated: OP2 with map gate allowlist granted (map group member)
        assertTrue(ServerMapConfigService.canAccessMapConfig(true, false, true, true, false, true, true));
        // Dedicated: OP2 with map gate disabled granted
        assertTrue(ServerMapConfigService.canAccessMapConfig(true, false, true, true, false, false, false));
        // Dedicated: OP2 with full menu allowlist inherits access
        assertTrue(ServerMapConfigService.canAccessMapConfig(true, false, true, true, true, true, false));
        // Dedicated: OP2 when full menu gate disabled granted
        assertTrue(ServerMapConfigService.canAccessMapConfig(true, false, true, false, false, true, false));
        // Non-dedicated LAN: OP2 allowed regardless of gate state
        assertTrue(ServerMapConfigService.canAccessMapConfig(true, false, false, true, false, true, false));
    }

    @Test
    void pathTraversalAndReservedMapIdsAreRejected() {
        assertNull(ServerMapConfigService.normalizeAndValidateMapId(""));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("../escape"));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("/etc/passwd"));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("ns:bad"));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("map_vote"));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("map_vote/profiles"));
        assertNull(ServerMapConfigService.normalizeAndValidateMapId("random"));
        assertEquals("areas1", ServerMapConfigService.normalizeAndValidateMapId("areas1.json"));
        assertEquals("pack/feiting", ServerMapConfigService.normalizeAndValidateMapId("pack\\feiting"));
    }

    @Test
    void listsMapsExcludingReservedAndPinsCurrentLoadedFirst(@TempDir Path worldRoot) throws Exception {
        Path mapsDir = worldRoot.resolve("train_maps");
        Files.createDirectories(mapsDir.resolve("map_vote"));
        Files.writeString(mapsDir.resolve("map_vote/maps.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(mapsDir.resolve("feiting.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(mapsDir.resolve("baluoke.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(mapsDir.resolve("babieta.json"), "{}", StandardCharsets.UTF_8);

        List<MapSummary> list = ServerMapConfigService.listMapsOnDisk(
                worldRoot, "feiting", id -> "name_" + id);
        assertEquals(3, list.size());
        assertEquals("feiting", list.get(0).mapId());
        assertTrue(list.get(0).currentLoaded());
        assertEquals("babieta", list.get(1).mapId());
        assertEquals("baluoke", list.get(2).mapId());
    }

    @Test
    void saveHonorsOp3ConflictDetectionAndMatchRunningDeferral(@TempDir Path worldRoot) throws Exception {
        Path mapsDir = worldRoot.resolve("train_maps");
        Files.createDirectories(mapsDir);
        ServerMapConfigModel initial = new ServerMapConfigModel();
        initial.canJump = false;
        Files.writeString(mapsDir.resolve("feiting.json"), initial.toPrettyMergedJson(null), StandardCharsets.UTF_8);

        ReadSnapshot read = ServerMapConfigService.readMapFromDisk(
                worldRoot, "feiting", "feiting", false, true, UUID.randomUUID());
        assertEquals(Status.OK, read.status());
        assertTrue(read.currentLoaded());
        assertFalse(read.baseHash().isBlank());

        ServerMapConfigModel edited = ServerMapConfigModel.fromJsonString(read.configJson());
        edited.canJump = true;

        // 1. Denied without write permission (OP2 only)
        SaveResult denied = ServerMapConfigService.saveMapToDisk(
                worldRoot, "feiting", read.baseHash(), edited.toCanonicalJsonString(),
                false, true, false, UUID.randomUUID(), null, () -> true);
        assertEquals(Status.DENIED, denied.status());

        // 2. Active match: write to disk & mark edited, NEVER hot-reload
        AtomicInteger marked = new AtomicInteger();
        AtomicBoolean hotReloaded = new AtomicBoolean();
        SaveResult deferred = ServerMapConfigService.saveMapToDisk(
                worldRoot, "feiting", read.baseHash(), edited.toCanonicalJsonString(),
                true, true, true, UUID.randomUUID(), marked::incrementAndGet, () -> {
                    hotReloaded.set(true);
                    return true;
                });
        assertEquals(Status.SAVED_DEFERRED, deferred.status());
        assertFalse(deferred.reloaded());
        assertTrue(deferred.matchRunning());
        assertEquals(1, marked.get());
        assertFalse(hotReloaded.get());

        // 3. Stale baseHash triggers CONFLICT without overwriting
        SaveResult conflict = ServerMapConfigService.saveMapToDisk(
                worldRoot, "feiting", read.baseHash(), initial.toCanonicalJsonString(),
                true, true, false, UUID.randomUUID(), marked::incrementAndGet, () -> true);
        assertEquals(Status.CONFLICT, conflict.status());
        assertTrue(ServerMapConfigModel.fromJsonString(
                Files.readString(mapsDir.resolve("feiting.json"), StandardCharsets.UTF_8)).canJump);

        // 4. Lobby / non-running current map hot-reloads immediately with latest hash
        edited.snowEnabled = true;
        SaveResult reloaded = ServerMapConfigService.saveMapToDisk(
                worldRoot, "feiting", deferred.newHash(), edited.toCanonicalJsonString(),
                true, true, false, UUID.randomUUID(), marked::incrementAndGet, () -> {
                    hotReloaded.set(true);
                    return true;
                });
        assertEquals(Status.SAVED_RELOADED, reloaded.status());
        assertTrue(reloaded.reloaded());
        assertTrue(hotReloaded.get());
        assertEquals(2, marked.get());
    }
}
