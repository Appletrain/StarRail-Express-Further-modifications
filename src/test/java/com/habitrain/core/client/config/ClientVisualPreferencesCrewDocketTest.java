package com.habitrain.core.client.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies universal client persistence of the in-game crew identity docket paperclip pin setting.
 */
class ClientVisualPreferencesCrewDocketTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        ClientVisualPreferences.resetForTest(null);
    }

    @Test
    void crewDocketPinnedDefaultsToTrueAndPersistsAcrossRestart() throws Exception {
        Path prefsFile = tempDir.resolve("habitrain_core-client.json");
        ClientVisualPreferences.resetForTest(prefsFile);

        assertTrue(ClientVisualPreferences.isCrewDocketPinned(),
                "Crew docket must default to expanded/pinned open for all roles");

        assertTrue(ClientVisualPreferences.setCrewDocketPinned(false));
        assertFalse(ClientVisualPreferences.isCrewDocketPinned());
        ClientVisualPreferences.flushAndReloadForTest();

        assertFalse(ClientVisualPreferences.isCrewDocketPinned(),
                "Unpinned choice must persist across client restart");
        String json = Files.readString(prefsFile, StandardCharsets.UTF_8);
        assertTrue(json.contains("\"crewDocketPinned\": false"));

        assertTrue(ClientVisualPreferences.setCrewDocketPinned(true));
        ClientVisualPreferences.flushAndReloadForTest();
        assertTrue(ClientVisualPreferences.isCrewDocketPinned(),
                "Re-pinned choice must persist across client restart");
    }

    @Test
    void legacyPreferencesJsonWithoutCrewDocketKeyDefaultsToPinnedTrue() throws Exception {
        Path prefsFile = tempDir.resolve("habitrain_core-client.json");
        Files.writeString(prefsFile, """
                {
                  "lightweightInventory": false,
                  "decoratedShopEnabled": true
                }
                """, StandardCharsets.UTF_8);

        ClientVisualPreferences.resetForTest(prefsFile);
        assertTrue(ClientVisualPreferences.isCrewDocketPinned(),
                "Upgrading from existing client prefs without crewDocketPinned must default to expanded/pinned true");
    }
}
