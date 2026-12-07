package com.habitrain.core.scene.client.replay;

import com.habitrain.core.scene.client.SceneMeshSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReplayMeshPublicationTest {
    @Test void failedCompletionDoesNotPromotePartialMeshAndRecoveryReplacesIt() {
        var slot = new ReplayDioramaMesh.Slot();
        var partialKey = new ReplayDioramaMesh.Key("map", 1);
        var fullKey = new ReplayDioramaMesh.Key("map", 2);
        var partial = mesh();
        slot.installBuilt(partialKey, partial, null);
        var failed = new SceneMeshSet();
        slot.installBuilt(fullKey, failed, null);
        assertTrue(failed.isClosed());
        assertEquals(partialKey, slot.installedKey());
        assertSame(partial, slot.current());
        var full = mesh();
        slot.installBuilt(fullKey, full, null);
        assertEquals(fullKey, slot.installedKey());
        assertSame(full, slot.current());
        assertTrue(partial.isClosed());
        slot.reset();
    }

    @Test void solidAndCutawaySlotKeysStayIsolatedAndMultiBoardFramePinsPreventThrashing() {
        ReplayDioramaMesh.reset();
        try {
            assertNotEquals(
                    ReplayDioramaMesh.slotKey("manor_v1", true),
                    ReplayDioramaMesh.slotKey("manor_v1", false),
                    "1:1 POV solid meshes and world table cutaway meshes must never collide on one slot");
            ReplayDioramaMesh.beginFramePass();
            var bounds = new com.habitrain.core.api.scene.model.SceneBounds(0, 0, 0, 16, 16, 16);
            var section = new com.habitrain.core.api.scene.asset.SceneAssetCodec.SectionData(
                    0, 0, 0, java.util.List.of("minecraft:air"), new short[4096], null, null);
            for (int i = 0; i < 6; i++) {
                var asset = new com.habitrain.core.api.scene.asset.SceneAssetCodec.AssetData(
                        1, "minecraft:overworld", bounds, ("board_" + i + "_").repeat(8), java.util.List.of(section));
                try {
                    ReplayDioramaMesh.updateWorld(asset, 1, 1);
                } catch (Throwable ignored) {
                    // Submission without a full MC client may fail inside Slot.submit; slot registration & pinning still run.
                }
            }
            assertEquals(6, ReplayDioramaMesh.cachedSlotCount(),
                    "Co-visible boards in the same frame pass must never evict one another");
        } finally {
            ReplayDioramaMesh.reset();
        }
    }

    private SceneMeshSet mesh() {
        var result = new SceneMeshSet();
        result.addBatch(new SceneMeshSet.Batch(new SceneMeshSet(), 0, 0, 0, 1, 1, 1));
        return result;
    }
}
