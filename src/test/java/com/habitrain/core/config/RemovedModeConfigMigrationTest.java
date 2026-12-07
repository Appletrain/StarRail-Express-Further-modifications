package com.habitrain.core.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RemovedModeConfigMigrationTest {
    private static JsonObject legacy() {
        return JsonParser.parseString("""
                {
                  "global":{"tempPowerPrice":150,"blackoutGlobalCooldownSeconds":73,
                            "blackoutEffectEnhancementEnabled":true,"knifeDurabilityEnabled":false},
                  "tasks":{
                    "habitrain_core:add_coal":{"shopPrice":45},
                    "habitrain_core:blackout_pet_cat":{},
                    "habitrain_core:betel_quest":{"enabled":true},
                    "example:betel_quest":{"enabled":true},
                    "habitrain_core:blackout_eat":{"enabled":false,"goldReward":7},
                    "habitrain_core:pet_cat":{"enabled":false,"shopPrice":22},
                    "example:add_coal":{"enabled":true}
                  },
                  "gameModes":{
                    "habitrain_core:habitrain:blackout":{},
                    "habitrain_core:sre:repair":{},
                    "habitrain_core:sre_proxy_wifi_tnt_tag":{},
                    "habitrain_core:sre_proxy:haiman_role_rotation":{},
                    "habitrain_core:sre:murder":{}
                  },
                  "modeMapVote":{"modes":{
                    "habitrain_core:habitrain:blackout":{},
                    "habitrain_core:sre:repair":{"enabled":false},
                    "habitrain_core:sre_proxy_wifi_tnt_tag":{"enabled":true},
                    "habitrain_core:sre_proxy:haiman_role_rotation":{"enabled":false},
                    "example:blackout":{}
                  },
                                 "maps":{"station":{"enabled":false}}}
                }
                """).getAsJsonObject();
    }

    @Test
    void removesOnlyRetiredCoreSettingsAndIsIdempotent() {
        JsonObject root = legacy();
        assertTrue(RemovedModeConfigMigration.prune(root));
        assertFalse(RemovedModeConfigMigration.prune(root));
        assertFalse(root.getAsJsonObject("global").has("tempPowerPrice"));
        assertEquals(73, root.getAsJsonObject("global").get("blackoutGlobalCooldownSeconds").getAsInt());
        assertTrue(root.getAsJsonObject("global").get("blackoutEffectEnhancementEnabled").getAsBoolean());
        JsonObject tasks = root.getAsJsonObject("tasks");
        assertFalse(tasks.has("habitrain_core:add_coal"));
        assertFalse(tasks.has("habitrain_core:betel_quest"));
        assertTrue(tasks.has("example:betel_quest"));
        assertFalse(tasks.has("habitrain_core:blackout_pet_cat"));
        assertTrue(tasks.has("example:add_coal"));
        assertTrue(tasks.has("habitrain_core:blackout_eat"));
        assertFalse(tasks.getAsJsonObject("habitrain_core:pet_cat").get("enabled").getAsBoolean());
        assertFalse(tasks.getAsJsonObject("habitrain_core:pet_cat").has("shopPrice"));
        assertTrue(root.getAsJsonObject("gameModes").has("habitrain_core:sre:murder"));
        assertEquals(1, root.getAsJsonObject("gameModes").size());
        JsonObject voteModes = root.getAsJsonObject("modeMapVote").getAsJsonObject("modes");
        assertTrue(voteModes.has("example:blackout"));
        assertFalse(voteModes.has("habitrain_core:sre:repair"));
        assertFalse(voteModes.has("habitrain_core:sre_proxy_wifi_tnt_tag"));
        assertFalse(voteModes.has("habitrain_core:sre_proxy:haiman_role_rotation"));
        assertEquals(1, voteModes.size());
        assertTrue(root.getAsJsonObject("modeMapVote").getAsJsonObject("maps").has("station"));
    }

    @Test
    void votePageModeFilterDropsUnregisteredLocalModesAndRetiredProxiesWhilePreservingOrder() {
        var configured = java.util.List.of(
                "removed_dlc:extra_mode",
                "habitrain_core:sre_proxy_wifi_gambler",
                "habitrain_core:sre_proxy:wifi_lover",
                "habitrain_core:sre:repair",
                "addon:custom_mode",
                "habitrain_core:sre:murder");
        var registered = java.util.List.of(
                "habitrain_core:sre:murder",
                "addon:custom_mode",
                "addon:new_mode");

        // Local / title-screen / singleplayer: only registered non-retired modes appear, keeping configured order first
        assertEquals(
                java.util.List.of("addon:custom_mode", "habitrain_core:sre:murder", "addon:new_mode"),
                com.habitrain.core.client.gui.menu.page.OutGameVotePage.collectDisplayModeIds(
                        configured, registered, false));

        // Remote multiplayer: server-synced custom modes survive, retired Core proxy/repair modes still stripped
        assertEquals(
                java.util.List.of("removed_dlc:extra_mode", "addon:custom_mode", "habitrain_core:sre:murder"),
                com.habitrain.core.client.gui.menu.page.OutGameVotePage.collectDisplayModeIds(
                        configured, java.util.List.of("habitrain_core:sre:murder"), true));
    }

    @Test
    void fullSyncAndPatchCannotRestoreRetiredSettings() {
        ConfigRepository repo = new ConfigRepository();
        ConfigSync sync = new ConfigSync(null);
        sync.loadFromJsonString(repo, legacy().toString());
        assertFalse(repo.getAllConfigs().containsKey("habitrain_core:add_coal"));
        assertFalse(repo.getAllConfigs().containsKey("habitrain_core:betel_quest"));
        assertFalse(repo.getMutableGameModeConfigs().containsKey("habitrain_core:habitrain:blackout"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:habitrain:blackout"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre:repair"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre_proxy_wifi_tnt_tag"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre_proxy:haiman_role_rotation"));
        assertEquals(73, repo.getBlackoutGlobalCooldownSeconds());
        assertTrue(sync.mergeFromJsonString(repo, legacy().toString()));
        assertFalse(repo.getAllConfigs().containsKey("habitrain_core:blackout_pet_cat"));
        assertFalse(repo.getAllConfigs().containsKey("habitrain_core:betel_quest"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:habitrain:blackout"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre:repair"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre_proxy_wifi_tnt_tag"));
        assertFalse(repo.getModeMapVote().modes.containsKey("habitrain_core:sre_proxy:haiman_role_rotation"));
    }
}
