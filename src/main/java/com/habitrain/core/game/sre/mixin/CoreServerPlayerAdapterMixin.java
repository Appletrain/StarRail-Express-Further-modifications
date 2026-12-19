package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Unique;
import com.habitrain.core.game.sre.replay.GlobalMatchSoundRecorder;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class CoreServerPlayerAdapterMixin {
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

    @Unique private boolean habitrain$wasPhysicalSpectator;
    @Unique private boolean habitrain$wasResting;

    @Inject(method = "setGameMode", at = @At("HEAD"))
    private void habitrain$restoreMatchWorldBeforeUpstreamRevival(GameType gameType,
            CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        habitrain$wasPhysicalSpectator = player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
        habitrain$wasResting = EliminatedRestAreaService.isResting(player);
        if (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL) {
            EliminatedRestAreaService.prepareUpstreamRevival(player);
        }
    }

    // RETURN also covers the already-adventure early return. finishUpstreamRevival
    // is a no-op unless prepareUpstreamRevival marked REVIVING for this UUID.
    @Inject(method = "setGameMode", at = @At("RETURN"))
    private void habitrain$completeUpstreamRevival(GameType gameType, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL) {
            EliminatedRestAreaService.finishUpstreamRevival(player);
            if (habitrain$wasPhysicalSpectator && !EliminatedRestAreaService.isEnteringRest(player)) {
                EliminatedRestAreaService.clearEliminatedOnSpectatorToAdventureRevival(player);
            }
        }
        EliminatedRestAreaService.onPlayerGameModeChanged(player);
        if ((habitrain$wasPhysicalSpectator || habitrain$wasResting)
                && (gameType == GameType.ADVENTURE || gameType == GameType.SURVIVAL)
                && player.isAlive() && !EliminatedRestAreaService.isEnteringRest(player)) {
            io.wifi.starrailexpress.contract.role.RoleBehaviorEvents.AFTER_REVIVAL.invoker().run(player);
        }
    }

}
