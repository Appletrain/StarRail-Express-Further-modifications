package com.habitrain.core.network;

import com.habitrain.core.HabiTrainCore;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class RoleTesterPackets {
    private RoleTesterPackets() {}

    public enum Action { START, STOP, ASSIGN, COINS, SHOP, ITEMS, SKILLS, ALL, HEAL }

    public record Request(Action action, UUID player, String role) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(HabiTrainCore.id("role_tester_action"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.ofMember(Request::write, Request::read);

        private static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readEnum(Action.class), buf.readUUID(), buf.readUtf(256));
        }

        private void write(FriendlyByteBuf buf) {
            buf.writeEnum(action);
            buf.writeUUID(player);
            buf.writeUtf(role, 256);
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Open(List<String> roles, List<UUID> players) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(HabiTrainCore.id("role_tester_open"));
        static final StreamCodec<FriendlyByteBuf, Open> CODEC = StreamCodec.ofMember(Open::write, Open::read);

        private static Open read(FriendlyByteBuf buf) {
            return new Open(buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 4096),
                    b -> b.readUtf(256)), buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 1024),
                    b -> b.readUUID()));
        }

        private void write(FriendlyByteBuf buf) {
            buf.writeCollection(roles, (b, role) -> b.writeUtf(role, 256));
            buf.writeCollection(players, (b, id) -> b.writeUUID(id));
        }

        @Override public Type<Open> type() { return TYPE; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Open.TYPE, Open.CODEC);
    }
}
