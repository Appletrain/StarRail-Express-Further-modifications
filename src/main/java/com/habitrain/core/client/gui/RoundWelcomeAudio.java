package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v2.RoleFactionDisplay;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.habitrain.core.role.catalog.RawRoleLookup;
import com.habitrain.core.role.catalog.TmmRoleLookup;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import io.wifi.starrailexpress.index.TMMSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class RoundWelcomeAudio {
    private static @Nullable SimpleSoundInstance active;

    private RoundWelcomeAudio() {}

    static String trackFor(@Nullable ResourceLocation announcedId, boolean looseEnds, RawRoleLookup lookup) {
        if (looseEnds || announcedId == null) return "round_boarding";
        var role = SreRoleResolver.resolveStoredId(announcedId.toString(), lookup);
        return switch (RoleFactionDisplay.classify(role)) {
            case null -> "round_boarding";
            case INNOCENT -> "round_boarding_innocent";
            case VIGILANTE -> "round_boarding_vigilante";
            case KILLER -> "round_boarding_killer";
            case MAFIA -> "round_boarding_mafia";
            case NEUTRAL -> "round_boarding_neutral";
            case NEUTRAL_FOR_INNOCENT -> "round_boarding_neutral_innocent";
            case NEUTRAL_FOR_KILLER -> "round_boarding_neutral_killer";
        };
    }

    public static boolean allowOriginal(SoundEvent sound, Level level, @Nullable RoleAnnouncementText announcement) {
        if (sound == TMMSounds.UI_RISER) {
            boolean looseEnds = SREGameWorldComponent.KEY.get(level).getGameMode().isLooseEndMode();
            String track = trackFor(announcement == null ? null : announcement.getId(), looseEnds, TmmRoleLookup.INSTANCE);
            var event = SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("habitrain_core", track));
            active = SimpleSoundInstance.forUI(event, 1f, 0.85f);
            Minecraft.getInstance().getSoundManager().play(active);
            return false;
        }
        return sound != TMMSounds.UI_PIANO && sound != TMMSounds.UI_PIANO_STINGER;
    }

    public static void stop() {
        if (active != null) {
            Minecraft.getInstance().getSoundManager().stop(active);
            active = null;
        }
    }
}
