package com.habitrain.core.client.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.Test;

import static com.habitrain.core.client.gui.GameEndAudio.Theme;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameEndAudioTest {
    private static final String ASSETS = "/assets/habitrain_core/";

    @Test
    void mapsPublicWinStatusAndKnownCustomIdsWithoutGuessingUnknownRoles() {
        assertEquals(Theme.PASSENGERS, GameEndAudio.themeFor("PASSENGERS", ""));
        assertEquals(Theme.PASSENGERS, GameEndAudio.themeFor("TIME", ""));
        assertEquals(Theme.KILLERS, GameEndAudio.themeFor("KILLERS", "recorder"));
        assertEquals(Theme.GAMBLER, GameEndAudio.themeFor("GAMBLER", ""));
        assertEquals(Theme.RECORDER, GameEndAudio.themeFor("RECORDER", ""));
        assertEquals(Theme.NIAN_SHOU, GameEndAudio.themeFor("NIAN_SHOU", ""));
        assertEquals(Theme.RECORDER, GameEndAudio.themeFor("CUSTOM", "recorder"));
        assertEquals(Theme.RECORDER, GameEndAudio.themeFor("CUSTOM", "noellesroles:recorder"));
        assertEquals(Theme.GREED, GameEndAudio.themeFor("CUSTOM", "sin_greed"));
        assertEquals(Theme.GREED, GameEndAudio.themeFor("CUSTOM", "habitrain_core:sin_greed"));
        assertEquals(Theme.SLOTH, GameEndAudio.themeFor("CUSTOM", "sin_sloth"));
        assertEquals(Theme.SLOTH, GameEndAudio.themeFor("CUSTOM", "habitrain_core:sin_sloth"));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("CUSTOM", "other:sin_greed"));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("CUSTOM", "habitrain_core:recorder"));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("CUSTOM", "unlisted"));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("CUSTOM", null));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("CUSTOM_COMPONENT", "recorder"));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("NO_PLAYER", ""));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor("UNKNOWN", ""));
        assertEquals(Theme.DEFAULT, GameEndAudio.themeFor(null, null));
    }

    @Test
    void playsIntroAndThemeOnceAndStopsEveryOwnedSoundOnClose() {
        List<SoundInstance> played = new ArrayList<>();
        List<SoundInstance> stopped = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.GAMBLER, true, played::add, stopped::add);
        assertFalse(audio.isClaiming());

        audio.reveal(true);
        assertTrue(played.isEmpty());
        audio.start();
        audio.start();
        assertTrue(audio.isClaiming());
        assertEquals(List.of(GameEndAudio.INTRO_EVENT, "last_stop.sfx.brake"), eventPaths(played));
        audio.reveal(true);
        audio.reveal(true);
        assertEquals(List.of(GameEndAudio.INTRO_EVENT, "last_stop.sfx.brake", Theme.GAMBLER.event()),
                eventPaths(played));
        for (SoundInstance sound : played) {
            assertEquals(SoundSource.MASTER, sound.getSource());
            assertEquals(SoundInstance.Attenuation.NONE, sound.getAttenuation());
            assertTrue(sound.isRelative());
            assertFalse(sound.isLooping());
        }

        audio.close();
        audio.close();
        audio.start();
        audio.reveal(true);
        audio.effect(GameEndAudio.Effect.EMBER, 1.0f, 0.5f);
        assertFalse(audio.isClaiming());
        assertEquals(3, played.size());
        assertEquals(played, stopped);
    }

    @Test
    void mvpStartsOnceWithoutCuttingOffEarlierPianoTails() {
        List<SoundInstance> played = new ArrayList<>();
        List<SoundInstance> stopped = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.DEFAULT, true, played::add, stopped::add);
        audio.start();
        long now = Util.getMillis();
        audio.beginMvp(now);
        assertEquals(2, played.size());
        audio.reveal(true);
        audio.beginMvp(now - 10_000L);
        audio.beginMvp(now);
        audio.reveal(false);
        assertEquals(List.of(GameEndAudio.INTRO_EVENT, GameEndAudio.Effect.BRAKE.event(), Theme.DEFAULT.event(),
                GameEndAudio.MVP_EVENT), eventPaths(played));
        assertTrue(audio.isClaiming());
        for (SoundInstance sound : List.of(played.getFirst(), played.get(2), played.getLast())) {
            TickableSoundInstance track = (TickableSoundInstance) sound;
            track.tick();
            assertFalse(track.isStopped());
        }
        audio.beginExit(now - 10_000L, GameEndTransitionScreen.BURN_AT);
        TickableSoundInstance ending = (TickableSoundInstance) played.getLast();
        ending.tick();
        assertTrue(ending.isStopped());
        audio.close();
        assertEquals(played, stopped);
    }

    @Test
    void lateMvpFadesOnlyTheShortEndingAndNeverRestartsTheStamp() {
        List<SoundInstance> played = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.KILLERS, true, played::add, sound -> {});
        audio.start();
        audio.reveal(false);
        audio.reveal(false);
        audio.beginMvp(Util.getMillis() - 1_000L);
        audio.beginMvp(Util.getMillis());
        assertEquals(List.of(GameEndAudio.INTRO_EVENT, GameEndAudio.Effect.BRAKE.event(), Theme.KILLERS.event(),
                GameEndAudio.NO_MVP_EVENT, GameEndAudio.MVP_EVENT), eventPaths(played));
        for (SoundInstance sound : played) {
            if (sound instanceof TickableSoundInstance track) {
                track.tick();
                String path = sound.getLocation().getPath();
                assertEquals(GameEndAudio.NO_MVP_EVENT.equals(path), track.isStopped(), path);
            }
        }
    }

    @Test
    void noMvpExitFadesThemeAndPlaysOneIgnitionSound() {
        List<SoundInstance> played = new ArrayList<>();
        List<SoundInstance> stopped = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.DEFAULT, true, played::add, stopped::add);
        audio.start();
        audio.reveal(false);
        long now = Util.getMillis();
        audio.ignite();
        assertEquals(4, played.size());
        audio.beginExit(now - 10_000L, GameEndTransitionScreen.BURN_AT);
        audio.beginExit(now, GameEndTransitionScreen.BURN_AT);
        audio.beginMvp(now);
        audio.reveal(false);
        for (SoundInstance sound : List.of(played.getFirst(), played.getLast())) {
            TickableSoundInstance track = (TickableSoundInstance) sound;
            track.tick();
            assertTrue(track.isStopped());
        }
        assertTrue(stopped.isEmpty());
        audio.ignite();
        audio.ignite();
        assertEquals(List.of(GameEndAudio.INTRO_EVENT, GameEndAudio.Effect.BRAKE.event(), Theme.DEFAULT.event(),
                GameEndAudio.NO_MVP_EVENT, GameEndAudio.Effect.EMBER.event()), eventPaths(played));
        assertEquals(played.subList(0, 4), stopped);
        assertFalse(played.getLast().isLooping());
        assertTrue(audio.isClaiming());
        audio.close();
        assertEquals(played, stopped);
    }

    @Test
    void ignitionStopsAllEarlierCuesBeforeStartingEvenWithoutASoundTick() {
        List<SoundInstance> played = new ArrayList<>();
        List<SoundInstance> stopped = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.DEFAULT, true, sound -> {
            if (sound.getLocation().getPath().equals(GameEndAudio.Effect.EMBER.event())) {
                assertEquals(played, stopped);
            }
            played.add(sound);
        }, stopped::add);
        audio.start();
        audio.reveal(true);
        long now = Util.getMillis();
        audio.beginMvp(now);
        audio.effect(GameEndAudio.Effect.HEARTBEAT, 1.0f, 0.70f);
        audio.beginExit(now, GameEndTransitionScreen.BURN_AT);
        audio.ignite();
        assertEquals(GameEndAudio.Effect.EMBER.event(), played.getLast().getLocation().getPath());
        for (SoundInstance sound : stopped) {
            if (sound instanceof TickableSoundInstance track) {
                assertTrue(track.isStopped());
            }
        }
    }

    @Test
    void decodedIgnitionIsAShortOneShotWithNoSustainedTail() throws IOException {
        try (var input = GameEndAudioTest.class.getResourceAsStream(ASSETS + "sounds/last_stop/sfx_ember.ogg")) {
            assertNotNull(input);
            try (var vorbis = new JOrbisAudioStream(input)) {
                var format = vorbis.getFormat();
                assertEquals(48_000, format.getSampleRate());
                assertEquals(2, format.getChannels());
                var samples = vorbis.readAll();
                double millis = 1000.0 * samples.remaining() / format.getFrameSize() / format.getSampleRate();
                assertTrue(millis >= 450.0 && millis <= 600.0, "Ignition duration: " + millis + " ms");
            }
        }
    }

    @Test
    void followupOnlyScreenDoesNotClaimOrRestartSettlementAudio() {
        List<SoundInstance> played = new ArrayList<>();
        GameEndAudio audio = new GameEndAudio(Theme.SLOTH, false, played::add, played::remove);
        audio.start();
        audio.reveal(true);
        long now = Util.getMillis();
        audio.beginMvp(now);
        audio.beginExit(now, GameEndTransitionScreen.BURN_AT);
        audio.ignite();
        assertFalse(audio.isClaiming());
        assertTrue(played.isEmpty());
    }

    @Test
    void registeredEventsResolveToStereoVorbisAssets() throws IOException {
        JsonObject sounds;
        try (var input = GameEndAudioTest.class.getResourceAsStream(ASSETS + "sounds.json")) {
            assertNotNull(input);
            sounds = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }

        assertAsset(sounds, GameEndAudio.INTRO_EVENT, "intro");
        assertAsset(sounds, GameEndAudio.MVP_EVENT, "mvp");
        assertAsset(sounds, GameEndAudio.NO_MVP_EVENT, "no_mvp");
        assertFalse(sounds.has("last_stop.sfx.bell"));
        assertEquals(8, Theme.values().length);
        for (Theme theme : Theme.values()) {
            assertAsset(sounds, theme.event(), "stamp");
        }
        for (GameEndAudio.Effect effect : GameEndAudio.Effect.values()) {
            String event = effect.event();
            assertAsset(sounds, event, "sfx_" + event.substring("last_stop.sfx.".length()));
        }
    }

    @Test
    void musicTailsOverlapTheStampAndEndAtIgnition() throws IOException {
        assertDuration("intro", 6.45);
        assertDuration("stamp", 3.30);
        assertDuration("mvp", 12.35 - 4.65);
        assertDuration("no_mvp", 7.15 - 3.75);
    }

    @Test
    void arrivalAndBothEndingsHaveAudibleChordsAndQuietReleases() throws IOException {
        assertCue("intro", 55, 2400);
        assertCue("stamp", 55, 940);
        assertCue("mvp", 0, 4500);
        assertCue("no_mvp", 940, 1180);
    }

    private static void assertCue(String name, int attack, int answer) throws IOException {
        try (var input = GameEndAudioTest.class.getResourceAsStream(ASSETS + "sounds/last_stop/" + name + ".ogg");
             var vorbis = new JOrbisAudioStream(input)) {
            var samples = vorbis.readAll().order(ByteOrder.nativeOrder()).asShortBuffer();
            if ("no_mvp".equals(name)) {
                assertTrue(rms(samples, 450) < .001, "Leave room for the shared stamp chord");
            }
            assertTrue(rms(samples, attack) > .025, name);
            assertTrue(rms(samples, answer) > .012, name);
            assertTrue(rms(samples, samples.remaining() / 96 - 100) < .001, name);
        }
    }

    private static double rms(ShortBuffer samples, int ms) {
        int size = 80 * 96;
        double energy = 0;
        for (int i = 0; i < size; i++) {
            double v = samples.get(ms * 96 + i) / 32768.0;
            energy += v * v;
        }
        return Math.sqrt(energy / size);
    }

    private static void assertDuration(String name, double seconds) throws IOException {
        try (var input = GameEndAudioTest.class.getResourceAsStream(ASSETS + "sounds/last_stop/" + name + ".ogg");
             var vorbis = new JOrbisAudioStream(input)) {
            var format = vorbis.getFormat();
            assertEquals(48_000, format.getSampleRate());
            assertEquals(2, format.getChannels());
            assertEquals(seconds, vorbis.readAll().remaining() / (double) format.getFrameSize() / format.getSampleRate(),
                    0.03, name);
        }
    }

    private static List<String> eventPaths(List<SoundInstance> sounds) {
        return sounds.stream().map(sound -> sound.getLocation().getPath()).toList();
    }

    private static void assertAsset(JsonObject sounds, String event, String filename)
            throws IOException {
        assertTrue(sounds.has(event), event);
        var entries = sounds.getAsJsonObject(event).getAsJsonArray("sounds");
        assertEquals(1, entries.size(), event);
        JsonObject entry = entries.get(0).getAsJsonObject();
        assertEquals("habitrain_core:last_stop/" + filename, entry.get("name").getAsString());
        assertTrue(entry.get("preload").getAsBoolean(), event);
        try (var input = GameEndAudioTest.class.getResourceAsStream(ASSETS + "sounds/last_stop/" + filename + ".ogg")) {
            assertNotNull(input, filename);
            byte[] header = input.readNBytes(27 + 255 + 12);
            assertTrue(header.length >= 27, filename);
            assertArrayEquals("OggS".getBytes(StandardCharsets.US_ASCII), Arrays.copyOf(header, 4), filename);
            int packet = 27 + Byte.toUnsignedInt(header[26]);
            assertTrue(header.length >= packet + 12, filename);
            assertArrayEquals("\u0001vorbis".getBytes(StandardCharsets.US_ASCII),
                    Arrays.copyOfRange(header, packet, packet + 7), filename);
            assertEquals(2, header[packet + 11], filename);
        }
    }
}
