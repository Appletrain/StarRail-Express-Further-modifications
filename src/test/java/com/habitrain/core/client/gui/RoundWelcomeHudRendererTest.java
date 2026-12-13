package com.habitrain.core.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.role.catalog.MapRoleLookup;
import io.wifi.starrailexpress.api.NormalRole;
import io.wifi.starrailexpress.api.SRERole;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.zip.CRC32;

import static com.habitrain.core.client.gui.RoundWelcomeHudRenderer.*;
import static org.junit.jupiter.api.Assertions.*;

class RoundWelcomeHudRendererTest {
    @Test
    void guardsLowAlphaAndPreservesRoleIdentity() {
        assertEquals(0, withAlpha(0x123456, -1));
        assertEquals(0, withAlpha(0x123456, 3.9f / 255));
        assertEquals(0x04123456, withAlpha(0xAA123456, 4f / 255));
        assertEquals(0xFF36E51B, withAlpha(0x36E51B, 1.5f));
        assertEquals(0x36E51B, resolveAccentRgb(false, 0xFF36E51B));
        assertEquals(0xF4EAD2, resolveAccentRgb(false, 0));
        assertEquals(resolveAccentRgb(true, 0x36E51B), resolveAccentRgb(true, 0xFFFFFF));
        assertTrue((resolveAccentRgb(false, 0x000088) & 255) > 136);

        // 深红杀手色经 HSL 提亮后须保持浓郁绯红高饱和度，绝不发粉发白
        for (int killerDarkRed : new int[]{0x8B0000, 0x990F14, 0x7A0A10}) {
            int lifted = resolveAccentRgb(false, killerDarkRed);
            int r = (lifted >> 16) & 0xFF;
            int g = (lifted >> 8) & 0xFF;
            int b = lifted & 0xFF;
            assertTrue(r >= 210, "Expected bright crimson red channel, got " + Integer.toHexString(lifted));
            assertTrue(r > g * 2.1 && r > b * 2.1,
                    "Expected saturated crimson rather than pastel pink, got " + Integer.toHexString(lifted));
        }
    }

    @Test
    void interpolatesContinuousSubTickProgressSmoothly() {
        assertEquals(0.0f, continuousElapsedTicks(200, 0.5f));
        assertEquals(0.0f, continuousElapsedTicks(0, 0.5f));
        assertEquals(0.25f, continuousElapsedTicks(199, 0.25f), 1.0e-5f);
        assertEquals(0.75f, continuousElapsedTicks(199, 0.75f), 1.0e-5f);
        assertEquals(59.5f, continuousElapsedTicks(140, 0.5f), 1.0e-5f);
        float prev = 0.0f;
        for (int wt = 199; wt >= 61; wt--) {
            for (float pt : new float[]{0.0f, 0.25f, 0.5f, 0.75f}) {
                float cur = continuousElapsedTicks(wt, pt);
                assertTrue(cur >= prev, "Continuous elapsed ticks must be monotonic");
                prev = cur;
            }
        }
    }

    @Test
    void revealsEachLineOnItsAudioCue() {
        assertEquals(140, DURATION);
        assertEquals(0, elapsedTicks(200));
        assertEquals(DURATION, elapsedTicks(60));
        assertEquals(0, computeState(elapsedTicks(240), false).metal());
        assertEquals(0, computeState(0, false).metal());
        assertTrue(computeState(elapsedTicks(199), false).metal() > 0);
        assertEquals(0, computeState(14, false).title());
        assertTrue(computeState(15, false).title() > 0);
        assertTrue(computeState(15, false).titleScale() > 1);
        var settled = computeState(21, false);
        assertEquals(1, settled.titleScale());
        assertEquals(1, settled.spread());
        assertEquals(1, settled.header());
        assertEquals(0, settled.goal());
        assertTrue(computeState(22, false).goal() > 0);
        assertEquals(1, computeState(27, false).goal());
        assertEquals(0, computeState(56, false).premise());
        assertTrue(computeState(57, false).premise() > 0);
        assertEquals(1, computeState(57, false).pulse());
        assertEquals(0, computeState(98, false).jump());
        assertTrue(computeState(99, false).jump() > 0);
        assertEquals(1, computeState(127, false).jump());
    }

    @Test
    void retractsOnlyAfterTheTitleHasClearedAndRespectsReducedMotion() {
        assertEquals(1, computeState(127, false).title());
        assertTrue(computeState(128, false).title() < 1);
        assertEquals(0, computeState(133, false).title());
        assertTrue(computeState(133, false).metal() > 0);
        for (int welcomeTime = 200; welcomeTime >= 0; welcomeTime--) {
            int elapsed = elapsedTicks(welcomeTime);
            var state = computeState(elapsed, false);
            if (state.title() > 0) assertEquals(0, state.lift());
            var reduced = computeState(elapsed, true);
            assertEquals(0, reduced.lift());
            assertEquals(1, reduced.titleScale());
            assertEquals(0, reduced.pulse());
            assertEquals(-1, reduced.shine());
            assertEquals(state.title(), reduced.title());
            assertEquals(state.goal(), reduced.goal());
            assertEquals(state.premise(), reduced.premise());
            assertEquals(state.jump(), reduced.jump());
            if (elapsed >= DURATION) {
                assertEquals(0, state.metal());
                assertEquals(0, state.shade());
                assertEquals(0, state.header());
                assertEquals(0, state.title());
                assertEquals(0, state.goal());
                assertEquals(0, state.premise());
                assertEquals(0, state.jump());
            }
        }
        assertEquals(0, computeState(DURATION - 1, false).metal());
    }

    @Test
    void wrapsChineseAndEnglishWithinTwoLinesAtDifferentGuiScales() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> codePoint < 128 ? 6 : 9);
        for (int screen : new int[]{320, 640, 1280}) {
            int width = goalWidth(screen);
            assertTrue(width <= screen - 32);
            assertEquals(1, wrapGoal(splitter, "用灭火栓扑灭火焰、驱散黑影，用消防斧破门。", width).size());
            String medium = "保护车上旅客".repeat(8);
            var balanced = wrapGoal(splitter, medium, width);
            assertEquals(2, balanced.size());
            assertEquals(medium, balanced.getFirst().getString() + balanced.getLast().getString());
            for (String text : new String[]{"乘".repeat(278), "Protect the passengers. ".repeat(20)}) {
                var lines = wrapGoal(splitter, text, width);
                assertEquals(2, lines.size());
                assertTrue(lines.getLast().getString().endsWith("…"));
                for (var line : lines) assertTrue(splitter.stringWidth(line.getString()) <= width);
            }
        }

        // 中文标点语义断句：优先在破折号/逗号/顿号处折行，保持「黑票」等双字词完整不劈裂
        String killerGoal = "消灭所有无辜乘客——用你的黑票与暗影匕首夺取整趟列车的控制权。";
        var semanticLines = wrapGoal(splitter, killerGoal, 240);
        assertEquals(2, semanticLines.size());
        assertTrue(semanticLines.getFirst().getString().endsWith("——"),
                "Expected semantic break at em-dash, got: " + semanticLines.getFirst().getString());
        assertTrue(semanticLines.getLast().getString().contains("黑票"),
                "Expected compound word '黑票' intact on second line, got: " + semanticLines.getLast().getString());
    }

    @Test
    void boardingUsesOnlyTheAnnouncedFactionAndKeepsLooseEndsAnonymous() throws Exception {
        var roles = Map.of(
                "innocent", role("magician", true, false).setNeutralForKiller(true),
                "vigilante", role("sheriff", true, false).setVigilanteTeam(true),
                "killer", role("assassin", false, true),
                "mafia", role("godfather", false, false).setMafiaTeam(true).setNeutrals(true),
                "neutral", role("arsonist", false, false).setNeutrals(true),
                "neutral_innocent", role("amnesiac", false, false).setNeutralForInnocent(true),
                "neutral_killer", role("drone_operator", false, false).setNeutralForKiller(true));
        var sounds = json("sounds.json");
        var recordings = new HashSet<Long>();
        recordings.add(checkRecording(sounds, "round_boarding"));
        for (var entry : roles.entrySet()) {
            var id = entry.getValue().identifier();
            var lookup = new MapRoleLookup(Map.of(id, entry.getValue()));
            String track = RoundWelcomeAudio.trackFor(id, false, lookup);
            assertEquals("round_boarding_" + entry.getKey(), track);
            assertEquals("round_boarding", RoundWelcomeAudio.trackFor(id, true, lookup));
            assertTrue(recordings.add(checkRecording(sounds, track)), track);
        }
        var empty = new MapRoleLookup(Map.of());
        assertEquals("round_boarding", RoundWelcomeAudio.trackFor(null, false, empty));
        assertEquals("round_boarding", RoundWelcomeAudio.trackFor(ResourceLocation.parse("test:unknown"), false, empty));
    }

    private static NormalRole role(String path, boolean innocent, boolean killer) {
        return new NormalRole(ResourceLocation.fromNamespaceAndPath("test", path), 0xFFFFFF,
                innocent, killer, SRERole.MoodType.REAL, 200, false);
    }

    @Test
    void boardingSubtitlesAndHudAreLocalized() throws Exception {
        for (String language : new String[]{"zh_cn", "en_us"}) {
            var dictionary = json("lang/" + language + ".json");
            assertTrue(dictionary.has("subtitles.habitrain_core.round_boarding"));
            for (String key : new String[]{"welcome", "killer", "killers", "jump", "no_jump", "goal.firefighter", "goal.fallback"}) {
                assertFalse(dictionary.get("hud.habitrain_core.boarding." + key).getAsString().isBlank());
            }
        }
    }

    private long checkRecording(JsonObject sounds, String track) throws Exception {
        var sound = sounds.getAsJsonObject(track);
        assertEquals("subtitles.habitrain_core.round_boarding", sound.get("subtitle").getAsString());
        var choices = sound.getAsJsonArray("sounds");
        assertEquals(1, choices.size());
        var entry = choices.get(0).getAsJsonObject();
        assertTrue(entry.get("preload").getAsBoolean());
        assertEquals("habitrain_core:" + track, entry.get("name").getAsString());
        try (var raw = getClass().getResourceAsStream("/assets/habitrain_core/sounds/" + track + ".ogg");
             var vorbis = new JOrbisAudioStream(raw)) {
            var format = vorbis.getFormat();
            assertEquals(2, format.getChannels());
            assertEquals(48000, format.getSampleRate());
            var samples = vorbis.readAll();
            double duration = samples.remaining() / format.getFrameSize() / (double) format.getSampleRate();
            assertEquals(DURATION / 20.0, duration, 0.05);
            var checksum = new CRC32();
            checksum.update(samples);
            return checksum.getValue();
        }
    }

    private JsonObject json(String path) throws Exception {
        try (var stream = getClass().getResourceAsStream("/assets/habitrain_core/" + path)) {
            assertNotNull(stream);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
