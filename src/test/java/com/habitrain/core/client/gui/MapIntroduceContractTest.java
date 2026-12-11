package com.habitrain.core.client.gui;

import com.habitrain.core.client.mixin.MapIntroduceScreenMixin;
import io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapIntroduceContractTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void mixinEliminatesLegacyRightPanelOverrideReflectionAndDuplicateLoading() throws Exception {
        try (InputStream in = MapIntroduceScreenMixin.class.getClassLoader()
                .getResourceAsStream("com/habitrain/core/client/mixin/MapIntroduceScreenMixin.class")) {
            assertNotNull(in, "MapIntroduceScreenMixin.class must be present");
            String bytecode = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);

            assertTrue(bytecode.contains("hasSyncedMapData"),
                    "MapIntroduceScreenMixin must check hasSyncedMapData() for initial cache hydration");
            assertTrue(bytecode.contains("hasMergeMarker"),
                    "MapIntroduceScreenMixin must preserve INTRO_MERGE_MARKER hot-reload sanitization");
            assertFalse(bytecode.contains("renderRightPanel"),
                    "MapIntroduceScreenMixin must no longer cancel/override renderRightPanel");
            assertFalse(bytecode.contains("map_intro.loading"),
                    "MapIntroduceScreenMixin must not draw a duplicate map_intro.loading prompt");
            assertFalse(bytecode.contains("getDeclaredField"),
                    "MapIntroduceScreenMixin must not reflect into private MapIntroduceScreen fields");
        }

        MapIntroduceScreen.AtlasLayout layout = MapIntroduceScreen.solveAtlasLayout(480, 270);
        assertNotNull(layout);
        assertTrue(layout.compact());
        assertTrue(layout.modal().y() >= 35,
                "480x270 modal must clear real 2-line LobbyPlayersRenderer HUD (y=10..33)");
        assertTrue(layout.modal().bottom() <= 270 - 28,
                "480x270 modal must clear bottom stamina gauge + hotbar (y=243..270)");
    }

    @Test
    void mergeMarkerHotReloadPreservesExistingCachedRoutesWhileSanitizingMarker() {
        com.habitrain.core.client.cache.ClientMapIntroCache.clear();
        try {
            com.habitrain.core.client.cache.ClientMapIntroCache.updateRaw(
                    java.util.List.of(
                            new io.wifi.starrailexpress.network.MapIntroSyncPayload.MapJson("map_alpha", "{\"roomCount\":8}"),
                            new io.wifi.starrailexpress.network.MapIntroSyncPayload.MapJson("map_beta", "{\"roomCount\":12}")
                    ),
                    java.util.List.of(), java.util.List.of(), java.util.List.of(),
                    java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of()
            );

            var deltaMaps = java.util.List.of(
                    new io.wifi.starrailexpress.network.MapIntroSyncPayload.MapJson(
                            com.habitrain.core.vote.MapFileMonitor.INTRO_MERGE_MARKER, "{}"),
                    new io.wifi.starrailexpress.network.MapIntroSyncPayload.MapJson("map_beta", "{\"roomCount\":16}")
            );
            assertTrue(com.habitrain.core.client.cache.ClientMapIntroCache.hasMergeMarker(deltaMaps));
            com.habitrain.core.client.cache.ClientMapIntroCache.updateRawMerge(
                    deltaMaps,
                    java.util.List.of(), java.util.List.of(), java.util.List.of(),
                    java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of()
            );

            org.junit.jupiter.api.Assertions.assertNull(
                    com.habitrain.core.client.cache.ClientMapIntroCache.getMapJson(
                            com.habitrain.core.vote.MapFileMonitor.INTRO_MERGE_MARKER));
            assertNotNull(com.habitrain.core.client.cache.ClientMapIntroCache.getMapJson("map_alpha"));
            org.junit.jupiter.api.Assertions.assertEquals(16,
                    com.habitrain.core.client.cache.ClientMapIntroCache.getMapJson("map_beta").get("roomCount").getAsInt());
        } finally {
            com.habitrain.core.client.cache.ClientMapIntroCache.clear();
        }
    }
}
