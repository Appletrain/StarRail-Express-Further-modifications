package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.replay.GlobalMatchSoundRecorder;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerPlayer.class)
abstract class ReplayPlayerSoundMixin {
    @WrapMethod(method = "playNotifySound")
    private void habitrain$wrapNotifySound(SoundEvent sound, SoundSource source, float volume, float pitch,
                                           Operation<Void> original) {
        GlobalMatchSoundRecorder.enterLevelOrNotifySound();
        try {
            GlobalMatchSoundRecorder.onPlayNotifySound((ServerPlayer) (Object) this, sound, source, volume, pitch);
            original.call(sound, source, volume, pitch);
        } finally {
            GlobalMatchSoundRecorder.exitLevelOrNotifySound();
        }
    }
}
