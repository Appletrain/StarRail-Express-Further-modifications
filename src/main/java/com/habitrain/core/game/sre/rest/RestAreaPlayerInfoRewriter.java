package com.habitrain.core.game.sre.rest;

import com.habitrain.core.mixin.rest.RestAreaPlayerInfoPacketAccessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Rewrites outbound {@link ClientboundPlayerInfoUpdatePacket} game modes for resting players so
 * in-match players perceive them identically to upstream eliminated {@link GameType#SPECTATOR}
 * players across all client UIs and addons, while preserving real {@link GameType#ADVENTURE}
 * visibility for the resting player themselves and other co-resting players in the lobby.
 */
public final class RestAreaPlayerInfoRewriter {

    private RestAreaPlayerInfoRewriter() {
    }

    public static boolean shouldSpoofAsSpectator(
            @Nullable UUID recipientId,
            @Nullable UUID targetId,
            Predicate<UUID> isTargetRestingOrEntering,
            Predicate<UUID> isRecipientRestingOrEntering) {
        if (targetId == null || !isTargetRestingOrEntering.test(targetId)) {
            return false;
        }
        if (targetId.equals(recipientId)) {
            return false;
        }
        return recipientId == null || !isRecipientRestingOrEntering.test(recipientId);
    }

    @Nullable
    public static List<ClientboundPlayerInfoUpdatePacket.Entry> rewriteEntries(
            @Nullable UUID recipientId,
            @Nullable List<ClientboundPlayerInfoUpdatePacket.Entry> entries,
            Predicate<UUID> isTargetRestingOrEntering,
            Predicate<UUID> isRecipientRestingOrEntering) {
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        List<ClientboundPlayerInfoUpdatePacket.Entry> rewritten = null;
        for (int i = 0, n = entries.size(); i < n; i++) {
            ClientboundPlayerInfoUpdatePacket.Entry entry = entries.get(i);
            if (entry != null && entry.gameMode() != GameType.SPECTATOR
                    && shouldSpoofAsSpectator(recipientId, entry.profileId(),
                            isTargetRestingOrEntering, isRecipientRestingOrEntering)) {
                if (rewritten == null) {
                    rewritten = new ArrayList<>(entries);
                }
                rewritten.set(i, new ClientboundPlayerInfoUpdatePacket.Entry(
                        entry.profileId(),
                        entry.profile(),
                        entry.listed(),
                        entry.latency(),
                        GameType.SPECTATOR,
                        entry.displayName(),
                        entry.chatSession()));
            }
        }
        return rewritten;
    }

    public static Packet<?> rewriteIfNeeded(@Nullable ServerPlayer recipient, Packet<?> packet) {
        if (recipient == null || !(packet instanceof ClientboundPlayerInfoUpdatePacket infoPacket)) {
            return packet;
        }
        if (!EliminatedRestAreaService.hasAnyRestingOrEntering()) {
            return packet;
        }
        if (!infoPacket.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE)) {
            return packet;
        }
        List<ClientboundPlayerInfoUpdatePacket.Entry> rewritten = rewriteEntries(
                recipient.getUUID(),
                infoPacket.entries(),
                EliminatedRestAreaService::isRestingOrEntering,
                EliminatedRestAreaService::isRestingOrEntering);
        if (rewritten == null) {
            return packet;
        }
        ClientboundPlayerInfoUpdatePacket copy = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.copyOf(infoPacket.actions()), List.of());
        ((RestAreaPlayerInfoPacketAccessor) copy).habitrain$setEntries(List.copyOf(rewritten));
        return copy;
    }
}
