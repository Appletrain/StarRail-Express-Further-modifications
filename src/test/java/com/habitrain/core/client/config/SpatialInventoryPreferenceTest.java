package com.habitrain.core.client.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SpatialInventoryPreferenceTest {
    @Test
    void legacyPreferencesEnableSpatialAndF6NeverOverwritesTheOptOut(@TempDir Path dir) throws Exception {
        Path prefs = dir.resolve("habitrain_core-client.json");
        Files.writeString(prefs, "{\"crewDocketPinned\":false}");
        ClientVisualPreferences.resetForTest(prefs);
        try {
            assertTrue(ClientVisualPreferences.isSpatialInventoryEnabled());
            assertTrue(ClientVisualPreferences.isSpatialInventoryFacingCamera());
            assertTrue(ClientVisualPreferences.setSpatialInventoryFacingCamera(false));
            assertTrue(ClientVisualPreferences.setSpatialInventoryEnabled(false));
            ClientVisualPreferences.setLightweightInventory(true);
            ClientVisualPreferences.setLightweightInventory(false);
            ClientVisualPreferences.flushAndReloadForTest();
            assertFalse(ClientVisualPreferences.isSpatialInventoryEnabled());
            assertFalse(ClientVisualPreferences.isSpatialInventoryFacingCamera());
            assertTrue(ClientVisualPreferences.setSpatialInventoryFacingCamera(true));
            ClientVisualPreferences.flushAndReloadForTest();
            assertTrue(ClientVisualPreferences.isSpatialInventoryFacingCamera());
            assertFalse(ClientVisualPreferences.isSpatialInventoryEnabled());
            assertFalse(ClientVisualPreferences.isCrewDocketPinned());
            assertTrue(ClientVisualPreferences.setSpatialInventoryState(true, false));
            ClientVisualPreferences.flushAndReloadForTest();
            assertTrue(ClientVisualPreferences.isSpatialInventoryEnabled());
            assertFalse(ClientVisualPreferences.isSpatialInventoryFacingCamera());
        } finally {
            ClientVisualPreferences.resetForTest(null);
        }
    }
}
