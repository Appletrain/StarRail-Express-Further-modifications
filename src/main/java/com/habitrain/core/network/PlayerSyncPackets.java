package com.habitrain.core.network;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.sync.SyncSettings.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.UUID;

public final class PlayerSyncPackets {
    public enum Action { READ, SAVE, RUN }
    public enum Status { OFF, SETUP, BUSY, RELAY, PEER, ERROR, CONFLICT, DENIED, FAILED }
    public record Request(UUID request, Action action, long revision, Options options) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(HabiTrainCore.id("player_sync_request_v1"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, v) -> {
            buf.writeUUID(v.request).writeEnum(v.action).writeLong(v.revision);
            write(buf, v.options);
        }, buf -> new Request(buf.readUUID(), buf.readEnum(Action.class), buf.readLong(), read(buf)));
        public Type<Request> type() { return TYPE; }
    }
    public record Result(UUID request, long revision, Options options, Status status,
                         int uploaded, int applied, int deferred, int errors) implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(HabiTrainCore.id("player_sync_result_v1"));
        public static final StreamCodec<FriendlyByteBuf, Result> CODEC = StreamCodec.of((buf, v) -> {
            buf.writeUUID(v.request).writeLong(v.revision);
            write(buf, v.options);
            buf.writeEnum(v.status).writeInt(v.uploaded).writeInt(v.applied).writeInt(v.deferred).writeInt(v.errors);
        }, buf -> new Result(buf.readUUID(), buf.readLong(), read(buf), buf.readEnum(Status.class),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()));
        public Type<Result> type() { return TYPE; }
    }
    private static void write(FriendlyByteBuf buf, Options options) {
        buf.writeEnum(options.mode()).writeInt(options.seconds()).writeBoolean(options.vanilla())
                .writeBoolean(options.sre()).writeBoolean(options.lottery()).writeBoolean(options.matches()).writeBoolean(options.extras());
    }
    private static Options read(FriendlyByteBuf buf) {
        return new Options(buf.readEnum(Mode.class), buf.readInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean());
    }
    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Result.TYPE, Result.CODEC);
    }
}
