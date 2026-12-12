package com.habitrain.core.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

final class GameEndAudio {
    static final String INTRO_EVENT = "last_stop.intro";
    private static final String NAMESPACE = "habitrain_core";
    private static final float MUSIC_VOLUME = 0.68f;
    private static final long FIGURE_CROSSFADE_MILLIS = 650L;

    private final Theme theme;
    private final Consumer<SoundInstance> playSound;
    private final Consumer<SoundInstance> stopSound;
    private final List<SoundInstance> sounds = new ArrayList<>();
    private final List<AtmosphereCue> atmosphere = new ArrayList<>(3);
    private Phase phase;

    GameEndAudio(Theme theme, boolean startsRoundAudio) {
        this(theme, startsRoundAudio,
                sound -> Minecraft.getInstance().getSoundManager().play(sound),
                sound -> Minecraft.getInstance().getSoundManager().stop(sound));
    }

    GameEndAudio(Theme theme, boolean startsRoundAudio, Consumer<SoundInstance> playSound,
                 Consumer<SoundInstance> stopSound) {
        this.theme = theme;
        this.phase = startsRoundAudio ? Phase.READY : Phase.CLOSED;
        this.playSound = playSound;
        this.stopSound = stopSound;
    }

    static Theme themeFor(@Nullable String winStatusName, @Nullable String customWinnerId) {
        return switch (winStatusName) {
            case "PASSENGERS", "TIME" -> Theme.PASSENGERS;
            case "KILLERS" -> Theme.KILLERS;
            case "GAMBLER" -> Theme.GAMBLER;
            case "RECORDER" -> Theme.RECORDER;
            case "NIAN_SHOU" -> Theme.NIAN_SHOU;
            case "CUSTOM" -> switch (customWinnerId) {
                case "recorder", "noellesroles:recorder" -> Theme.RECORDER;
                case "sin_greed", "habitrain_core:sin_greed" -> Theme.GREED;
                case "sin_sloth", "habitrain_core:sin_sloth" -> Theme.SLOTH;
                case null, default -> Theme.DEFAULT;
            };
            case null, default -> Theme.DEFAULT;
        };
    }

    boolean isClaiming() {
        return this.phase == Phase.INTRO || this.phase == Phase.THEME || this.phase == Phase.FIGURE
                || this.phase == Phase.EXITING || this.phase == Phase.BURNING;
    }

    void start() {
        if (this.phase != Phase.READY) {
            return;
        }
        this.phase = Phase.INTRO;
        this.playAtmosphere(INTRO_EVENT, MUSIC_VOLUME);
        this.effect(Effect.BRAKE, 1.0f, 0.55f);
    }

    void reveal() {
        if (this.phase != Phase.INTRO) {
            return;
        }
        this.phase = Phase.THEME;
        this.playAtmosphere(this.theme.event(), MUSIC_VOLUME);
    }

    void beginFigure(long now) {
        if (this.phase != Phase.THEME) {
            return;
        }
        this.phase = Phase.FIGURE;
        this.fadeAtmosphere(now, FIGURE_CROSSFADE_MILLIS);
        this.playAtmosphere(Effect.BELL.event(), 0.76f);
    }

    void beginExit(long now, long ignitionDelay) {
        if (this.phase == Phase.EXITING || this.phase == Phase.BURNING || this.phase == Phase.CLOSED) {
            return;
        }
        if (this.phase == Phase.READY) {
            this.phase = Phase.CLOSED;
            return;
        }
        this.phase = Phase.EXITING;
        this.fadeAtmosphere(now, ignitionDelay);
    }

    void ignite() {
        if (this.phase != Phase.EXITING) {
            return;
        }
        this.phase = Phase.BURNING;
        this.stopOwnedSounds();
        this.effect(Effect.EMBER, 1.0f, 0.72f);
    }

    void close() {
        this.phase = Phase.CLOSED;
        this.stopOwnedSounds();
    }

    private void stopOwnedSounds() {
        this.atmosphere.forEach(AtmosphereCue::finish);
        this.atmosphere.clear();
        this.sounds.forEach(this.stopSound);
        this.sounds.clear();
    }

    void effect(Effect effect, float pitch, float volume) {
        this.effect(event(effect.event()), pitch, volume);
    }

    void effect(SoundEvent event, float pitch, float volume) {
        if (this.isClaiming()) {
            this.playOwned(SimpleSoundInstance.forUI(event, pitch, volume));
        }
    }

    private void playAtmosphere(String key, float gain) {
        AtmosphereCue track = new AtmosphereCue(key, gain);
        this.atmosphere.add(track);
        this.playOwned(track);
    }

    private void fadeAtmosphere(long now, long duration) {
        for (AtmosphereCue track : this.atmosphere) {
            track.fade(now, duration);
        }
    }

    private void playOwned(SoundInstance sound) {
        this.sounds.add(sound);
        this.playSound.accept(sound);
    }

    private static SoundEvent event(String key) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(NAMESPACE, key));
    }

    enum Theme {
        DEFAULT("default"), PASSENGERS("passengers"), KILLERS("killers"), GAMBLER("gambler"),
        RECORDER("recorder"), NIAN_SHOU("nian_shou"), GREED("greed"), SLOTH("sloth");

        private final String key;

        Theme(String key) {
            this.key = key;
        }

        String event() {
            return "last_stop.theme." + this.key;
        }
    }

    enum Effect {
        BRAKE("brake"), PAPER("paper"), LAND("land"), STAMP("stamp"), BELL("bell"),
        HEARTBEAT("heartbeat"), EMBER("ember");

        private final String key;

        Effect(String key) {
            this.key = key;
        }

        String event() {
            return "last_stop.sfx." + this.key;
        }
    }

    private enum Phase { READY, INTRO, THEME, FIGURE, EXITING, BURNING, CLOSED }

    private static final class AtmosphereCue extends AbstractTickableSoundInstance {
        private final float gain;
        private long fadeAt = Long.MAX_VALUE;
        private long fadeDuration;

        private AtmosphereCue(String key, float gain) {
            super(event(key), SoundSource.MASTER, SoundInstance.createUnseededRandom());
            this.gain = gain;
            this.volume = gain;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
        }

        private void fade(long startsAt, long duration) {
            if (this.fadeAt == Long.MAX_VALUE) {
                this.fadeAt = startsAt;
                this.fadeDuration = duration;
            }
        }

        private void finish() {
            this.stop();
        }

        @Override
        public void tick() {
            if (this.fadeAt == Long.MAX_VALUE) {
                return;
            }
            float remaining = 1.0f - Math.clamp((Util.getMillis() - this.fadeAt) / (float) this.fadeDuration,
                    0.0f, 1.0f);
            this.volume = this.gain * remaining * remaining;
            if (remaining == 0.0f) {
                this.stop();
            }
        }
    }
}
