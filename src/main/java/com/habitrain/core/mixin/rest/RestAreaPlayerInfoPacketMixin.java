package com.habitrain.core.mixin.rest;

import com.habitrain.core.game.sre.replay.GlobalMatchSoundRecorder;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import com.habitrain.core.game.sre.rest.RestAreaPlayerInfoRewriter;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Rewrites outbound {@code ClientboundPlayerInfoUpdatePacket} game modes per recipient so
 * in-match players see resting eliminated players as {@code GameType.SPECTATOR} without
 * disturbing resting players' own {@code ADVENTURE} physics or mutual lobby visibility.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class RestAreaPlayerInfoPacketMixin {

    @Unique
    private boolean habitrain$sendingRewrittenPlayerInfo;

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void habitrain$spoofRestingPlayerGameMode(
            Packet<?> packet,
            @Nullable PacketSendListener listener,
            CallbackInfo ci) {
        if (habitrain$sendingRewrittenPlayerInfo) {
            return;
        }
        if (!((Object) this instanceof ServerGamePacketListenerImpl game) || game.player == null) {
            return;
        }
        Packet<?> rewritten = RestAreaPlayerInfoRewriter.rewriteIfNeeded(game.player, packet);
        if (rewritten != packet) {
            ci.cancel();
            habitrain$sendingRewrittenPlayerInfo = true;
            try {
                ((ServerCommonPacketListenerImpl) (Object) this).send(rewritten, listener);
            } finally {
                habitrain$sendingRewrittenPlayerInfo = false;
            }
        }
    }

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"))
    private void habitrain$captureDirectSoundPacket(Packet<?> packet, @Nullable PacketSendListener listener, CallbackInfo ci) {
        if (com.habitrain.core.game.sre.replay.MatchReplayRecorder.isRecordingVisuals()
                && (packet instanceof net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundBlockEventPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundLevelEventPacket || packet instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
                    || packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof org.agmas.noellesroles.packet.HurricaneS2CPacket)
                && (Object) this instanceof ServerGamePacketListenerImpl game) {
            com.habitrain.core.game.sre.replay.MatchReplayRecorder.visualPacket(game.player, packet);
        }
        if (GlobalMatchSoundRecorder.isRecording()
                && (packet instanceof ClientboundSoundPacket || packet instanceof ClientboundSoundEntityPacket)
                && !GlobalMatchSoundRecorder.isSuppressingDirectPackets()
                && (Object) this instanceof ServerGamePacketListenerImpl game) {
            GlobalMatchSoundRecorder.onDirectSoundPacket(game.player, packet);
        }
    }
}
