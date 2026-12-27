package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.replay.GlobalMatchSoundRecorder;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ReplayServerSoundMixin {
    @WrapMethod(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V")
    private void habitrain$wrapPositionalSound(@Nullable Player except, double x, double y, double z,
                                               Holder<SoundEvent> sound, SoundSource source,
                                               float volume, float pitch, long seed,
                                               Operation<Void> original) {
        GlobalMatchSoundRecorder.enterLevelOrNotifySound();
        try {
            GlobalMatchSoundRecorder.onPlaySeededSound((ServerLevel) (Object) this, except, x, y, z, sound, source, volume, pitch, seed);
            original.call(except, x, y, z, sound, source, volume, pitch, seed);
        } finally {
            GlobalMatchSoundRecorder.exitLevelOrNotifySound();
        }
    }

    @WrapMethod(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V")
    private void habitrain$wrapEntitySound(@Nullable Player except, Entity entity,
                                           Holder<SoundEvent> sound, SoundSource source,
                                           float volume, float pitch, long seed,
                                           Operation<Void> original) {
        GlobalMatchSoundRecorder.enterLevelOrNotifySound();
        try {
            GlobalMatchSoundRecorder.onPlaySeededEntitySound((ServerLevel) (Object) this, except, entity, sound, source, volume, pitch);
            original.call(except, entity, sound, source, volume, pitch, seed);
        } finally {
            GlobalMatchSoundRecorder.exitLevelOrNotifySound();
        }
    }

    @Inject(method = "levelEvent", at = @At("HEAD"))
    private void habitrain$captureLevelEvent(@Nullable Player except, int type, BlockPos pos, int data, CallbackInfo ci) {
        GlobalMatchSoundRecorder.onLevelEvent((ServerLevel) (Object) this, except, type, pos, data);
    }
}
