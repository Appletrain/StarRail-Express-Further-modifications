package com.habitrain.core.api.role.v3;

import io.wifi.starrailexpress.contract.match.PlayerRuleEvents;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;

public final class EntitySoundSuppressionApi {
    private EntitySoundSuppressionApi() {}

    public static void register(BiPredicate<Entity, SoundEvent> mute) {
        PlayerRuleEvents.MUTE_ENTITY.register(mute::test);
    }

    /** Client-only playback policy, separate from server emission and replay recording. */
    @FunctionalInterface
    public interface Client {
        boolean suppress(net.minecraft.client.resources.sounds.SoundInstance sound);
        Event<Client> PLAYBACK = EventFactory.createArrayBacked(Client.class, listeners -> sound -> {
            for (var listener : listeners) if (listener.suppress(sound)) return true;
            return false;
        });
    }
}
