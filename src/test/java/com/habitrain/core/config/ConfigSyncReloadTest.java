package com.habitrain.core.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigSyncReloadTest {

    @Test
    void unrelatedEditsPreserveCustomAndEmptyNamespaceSets(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        var store = new ConfigStore(dir.resolve("test.json").toFile());
        var sync = new ConfigSync(store);
        for (var names : java.util.List.of(java.util.Set.of("addon", "example"), java.util.Set.<String>of())) {
            var before = new ConfigRepository();
            before.setBlockedRoleNamespaces(names);
            var json = com.google.gson.JsonParser.parseString(store.toJsonString(before)).getAsJsonObject();
            json.getAsJsonObject("global").addProperty("knifeDurabilityEnabled", true);
            var candidate = new ConfigRepository();
            assertTrue(sync.loadFromJsonObject(candidate, json));
            var after = new ConfigRepository();
            assertTrue(sync.loadFromJsonString(after, store.toJsonString(candidate)));
            assertEquals(names, after.blockedRoleNamespaces());
            assertTrue(after.isKnifeDurabilityEnabled());
        }
    }

    @Test
    void applyingServerSyncThenReloadingLocalJsonRestoresDiskValues() {
        ConfigRepository repo = new ConfigRepository();
        ConfigSync sync = new ConfigSync(null);

        sync.loadFromJsonString(repo, """
                {
                  "global": {"tempPowerPrice": 100, "knifeDurabilityEnabled": false, "blackoutGlobalCooldownSeconds": 45},
                  "tasks": {
                    "habitrain_core:pet_cat": {
                      "enabled": true,
                      "instinctColor": -926365441,
                      "hasInstinctColor": false
                    }
                  }
                }
                """);
        String diskSnapshot = """
                {
                  "global": {"tempPowerPrice": 100, "knifeDurabilityEnabled": false, "blackoutGlobalCooldownSeconds": 45},
                  "tasks": {
                    "habitrain_core:pet_cat": {
                      "enabled": true,
                      "instinctColor": -926365441,
                      "hasInstinctColor": false
                    }
                  }
                }
                """;

        sync.applySyncFromJson(repo, """
                {
                  "global": {"tempPowerPrice": 250, "knifeDurabilityEnabled": true, "blackoutGlobalCooldownSeconds": 75},
                  "tasks": {
                    "habitrain_core:pet_cat": {
                      "enabled": false,
                      "instinctColor": -939524096,
                      "hasInstinctColor": true
                    }
                  }
                }
                """);
        assertTrue(repo.isKnifeDurabilityEnabled());
        assertEquals(75, repo.getBlackoutGlobalCooldownSeconds());
        assertFalse(repo.getTaskConfig("habitrain_core:pet_cat").enabled);

        sync.loadFromJsonString(repo, diskSnapshot);
        assertFalse(repo.isKnifeDurabilityEnabled());
        assertEquals(45, repo.getBlackoutGlobalCooldownSeconds());
        assertTrue(repo.getTaskConfig("habitrain_core:pet_cat").enabled);
        assertFalse(repo.getTaskConfig("habitrain_core:pet_cat").hasInstinctColor);
    }
}
