package com.habitrain.core.network;

import com.habitrain.core.HabiTrainCore;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Broadcasts the full set of players currently resting in the eliminated-player rest area
 * so every client (including co-resting players in the lobby) treats them as upstream-eliminated
 * in client-side {@code GameUtils} checks, passenger manifest, and inventory player strips.
 */
public record RestingPlayersSyncPayload(Set<UUID> restingPlayers) implements CustomPacketPayload {

    private static final int MAX_ENTRIES = 4096;

    public static final Type<RestingPlayersSyncPayload> TYPE =
            new Type<>(HabiTrainCore.id("resting_players_sync"));
    public static final StreamCodec<FriendlyByteBuf, RestingPlayersSyncPayload> CODEC =
            StreamCodec.ofMember(RestingPlayersSyncPayload::write, RestingPlayersSyncPayload::new);

    public RestingPlayersSyncPayload {
        restingPlayers = (restingPlayers == null || restingPlayers.isEmpty())
                ? Set.of()
                : Set.copyOf(restingPlayers);
    }

    private RestingPlayersSyncPayload(FriendlyByteBuf buf) {
        this(readUuids(buf));
    }

    private static Set<UUID> readUuids(FriendlyByteBuf buf) {
        int count = Math.max(0, Math.min(buf.readVarInt(), MAX_ENTRIES));
        if (count == 0) {
            return Set.of();
        }
        Set<UUID> ids = new HashSet<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUUID());
        }
        return Set.copyOf(ids);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(restingPlayers.size());
        for (UUID id : restingPlayers) {
            buf.writeUUID(id);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    public static void sendTo(@Nullable ServerPlayer player, @Nullable Collection<UUID> resting) {
        if (player == null) {
            return;
        }
        Set<UUID> snapshot = (resting == null || resting.isEmpty()) ? Set.of() : Set.copyOf(resting);
        ServerPlayNetworking.send(player, new RestingPlayersSyncPayload(snapshot));
    }

    public static void broadcast(@Nullable MinecraftServer server, @Nullable Collection<UUID> resting) {
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        Set<UUID> snapshot = (resting == null || resting.isEmpty()) ? Set.of() : Set.copyOf(resting);
        RestingPlayersSyncPayload payload = new RestingPlayersSyncPayload(snapshot);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player != null) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }
}
