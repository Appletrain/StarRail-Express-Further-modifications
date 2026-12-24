package com.habitrain.core.game.sre.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.game.data.MapStatusBarType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerMapConfigModelTest {

    @Test
    void fullRoundTripPreservesAllSettingsListsSpatialAndRooms() {
        ServerMapConfigModel model = new ServerMapConfigModel();
        model.noReset = true;
        model.mustCopy = true;
        model.canJump = true;
        model.canInLava = false;
        model.canSwim = true;
        model.deadInDarknessTime = 120;
        model.bannedBlock.add(new ServerMapConfigModel.BlockedBlockEntry("minecraft:water", 40, -1));
        model.canSimpleSwim = false;
        model.canUnderWater = false;
        model.allowInDeepWater = false;
        model.enableOxygenDrowning = true;
        model.killerNoDrowing = false;
        model.mobEffects.add("minecraft:speed,1");
        model.minigameQuestEnabled = true;
        model.gravityModifier = -0.04;
        model.fallToDeathHeight = 14;
        model.mapStatusBar = MapStatusBarType.WARMTH;
        model.initialItems.add("minecraft:bread;3");

        model.snowEnabled = true;
        model.sandEnabled = true;
        model.fogEnabled = false;
        model.fogEnd = 64.5f;
        model.fogShape = AreasSettings.FogShape.CYLINDER;
        model.weather = AreasSettings.MinecraftWeather.thunder;
        model.time = 6000L;
        model.daylightCycle = true;
        model.weatherCycle = true;

        model.haveOutsideSound = true;
        model.sceneOutsideSound = AreasSettings.BackgroundAmbienceSound.flower_sea;

        model.meetingEnabled = true;
        model.meetingNoReporter = true;
        model.meetingVoteEnabled = true;
        model.meetingVoteProcessor = AreasSettings.VoteResultProcessor.FUNCTION;
        model.meetingVoteProcessorGlowingTime = 45;
        model.meetingVoteProcessorFunction = "sre:custom_meeting";
        model.meetingPosition = new ServerMapConfigModel.Vec3Data(10.5, 65, -20.25);
        model.meetingChairScanBox = new ServerMapConfigModel.AabbData(12, 4, 15, -12, -2, -15);
        model.meetingDiscussSeconds = 75;
        model.meetingCooldownSeconds = 110;
        model.meetingStartCooldown = 25;
        model.meetingSpeakCooldownSeconds = 8;
        model.bellMeetingEnabled = true;
        model.bellMeetingStartCooldown = 90;
        model.bellMeetingCooldown = 150;

        model.disabledTasks = List.of("SLEEP", "EAT");
        model.disabledRoles = List.of("noellesroles:conductor");
        model.disabledModifiers = List.of("harpymodloader:tiny");
        model.enableSceneTask = List.of("BREATHE", "PRAY");
        model.gameModes = List.of("murder");

        model.spawnPos = new ServerMapConfigModel.PosOrientData(1, 64, 2, 90f, 10f);
        model.spectatorSpawnPos = new ServerMapConfigModel.PosOrientData(-5, 80, 12, -45f, 30f);
        model.readyArea = new ServerMapConfigModel.AabbData(20, 70, 30, 0, 60, 10);
        model.playAreaOffset = new ServerMapConfigModel.Vec3Data(0, 10, 0);
        model.playArea = new ServerMapConfigModel.AabbData(-100, 50, -50, 100, 90, 50);
        model.resetTemplateArea = new ServerMapConfigModel.AabbData(0, 10, 0, 50, 30, 50);
        model.resetPasteArea = new ServerMapConfigModel.AabbData(0, 50, 0, 50, 70, 50);
        model.sceneId = "";
        model.sceneAreaConfigured = true;
        model.sceneArea = new ServerMapConfigModel.AabbData(1, 2, 3, 40, 50, 60);
        model.sceneScroll = AreasWorldComponent.ScrollAxis.Z;
        model.sceneDisplayOffset = new ServerMapConfigModel.Vec3Data(1.5, -2.0, 3.5);
        model.roomCount = 3;
        model.roomPositions.clear();
        model.roomPositions.put(1, new ServerMapConfigModel.Vec3Data(1, 64, 1));
        model.roomPositions.put(3, new ServerMapConfigModel.Vec3Data(9, 64, 9));

        assertNull(model.validate());
        String json = model.toPrettyMergedJson(null);
        ServerMapConfigModel reloaded = ServerMapConfigModel.fromJsonString(json);

        assertEquals(model.toCanonicalJsonString(), reloaded.toCanonicalJsonString());
        // Reversed AABBs are normalized on serialization
        assertEquals(0.0, reloaded.readyArea.minX);
        assertEquals(20.0, reloaded.readyArea.maxX);
        assertEquals(-12.0, reloaded.meetingChairScanBox.minX);
        assertEquals(12.0, reloaded.meetingChairScanBox.maxX);
        assertEquals(AreasWorldComponent.ScrollAxis.Z, reloaded.sceneScroll);
        assertEquals(2, reloaded.roomPositions.size());
    }

    @Test
    void legacyTopLevelKeysAreMigratedAndStrippedWhileUnknownKeysSurvive() {
        String legacyJson = """
                {
                  "customMeta": "keep-me",
                  "sceneArea": {"minX":0,"minY":20,"minZ":0,"maxX":10,"maxY":30,"maxZ":10},
                  "sceneScroll": "X",
                  "sceneAsset": {"schema": 1, "sha256": "abc123", "trusted": true},
                  "settings": { "canJump": false, "time": 18000 },
                  "canJump": true,
                  "canSwim": false,
                  "gravity": 0.05,
                  "effect": "minecraft:night_vision,0",
                  "time": 6000,
                  "weather": "rain",
                  "fogEnd": 42.0,
                  "spawnPos": {"x":1,"y":64,"z":2,"yaw":0,"pitch":0},
                  "spectatorSpawnPos": {"x":1,"y":70,"z":2,"yaw":0,"pitch":0}
                }
                """;
        JsonObject raw = JsonParser.parseString(legacyJson).getAsJsonObject();
        ServerMapConfigModel parsed = ServerMapConfigModel.fromJsonObject(raw);

        assertTrue(parsed.canJump);
        assertFalse(parsed.canSimpleSwim);
        assertEquals(-0.03, parsed.gravityModifier, 1e-6);
        assertEquals(List.of("minecraft:night_vision,0"), parsed.mobEffects);
        assertEquals(6000L, parsed.time);
        assertEquals(AreasSettings.MinecraftWeather.rain, parsed.weather);
        assertEquals(42.0f, parsed.fogEnd, 1e-4);

        // Edit and merge back into existing root
        parsed.canJump = false;
        parsed.time = 12000L;
        JsonObject merged = parsed.mergeIntoJson(raw);

        // Legacy root overrides must be removed so MapManager won't clobber settings on reload
        for (String legacyKey : ServerMapConfigModel.LEGACY_TOP_LEVEL_SETTINGS_KEYS) {
            assertFalse(merged.has(legacyKey), "Legacy root key should be stripped: " + legacyKey);
        }
        // Unknown keys and sceneAsset must be preserved
        assertEquals("keep-me", merged.get("customMeta").getAsString());
        assertTrue(merged.has("sceneAsset"));
        assertFalse(merged.getAsJsonObject("settings").get("canJump").getAsBoolean());
        assertEquals(12000L, merged.getAsJsonObject("settings").get("time").getAsLong());
    }

    @Test
    void validationRejectsInvalidItemsEffectsBlocksRoomsAndFunctions() {
        ServerMapConfigModel m = new ServerMapConfigModel();
        m.initialItems.add("not_valid_item");
        assertNotNull(m.validate());
        m.initialItems.clear();

        m.mobEffects.add("bad effect,abc");
        assertNotNull(m.validate());
        m.mobEffects.clear();

        m.bannedBlock.add(new ServerMapConfigModel.BlockedBlockEntry("not_a_block", 10, 10));
        assertNotNull(m.validate());
        m.bannedBlock.clear();

        m.roomCount = 2;
        m.roomPositions.put(3, new ServerMapConfigModel.Vec3Data(0, 0, 0));
        assertNotNull(m.validate());
        m.roomPositions.remove(3);

        m.meetingVoteProcessor = AreasSettings.VoteResultProcessor.FUNCTION;
        m.meetingVoteProcessorFunction = "";
        assertNotNull(m.validate());
        m.meetingVoteProcessorFunction = "sre:ok";
        assertNull(m.validate());
    }
}
