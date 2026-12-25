package com.habitrain.core.network;

import com.habitrain.core.HabiTrainCore;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * C2S/S2C protocol for the Mod Menu Permissions page (full Mod Menu gate + backpack map settings gate).
 *
 * <p>Only OP3+ players authorized through the server console full menu gate (or singleplayer owners)
 * may query snapshots or mutate entries; unauthorized clients receive {@link Status#DENIED} with empty lists.</p>
 */
public final class MenuGateAdminPackets {
    public static final UUID PUSH_REQUEST_ID = new UUID(0L, 0L);

    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_UUID_LENGTH = 64;
    public static final int MAX_TARGET_LENGTH = 128;
    public static final int MAX_MESSAGE_LENGTH = 512;
    public static final int MAX_LIST_ENTRIES = 1024;
    public static final int MAX_ONLINE_ENTRIES = 512;

    private MenuGateAdminPackets() {}

    public enum Status {
        OK,
        DENIED,
        FAILED
    }

    public enum Action {
        READ,
        SET_ENABLED,
        SET_MAP_GATE_ENABLED,
        ADD_ALLOWED,
        REMOVE_ALLOWED,
        ADD_MAP_ALLOWED,
        REMOVE_MAP_ALLOWED
    }

    public record PlayerEntry(String name, String uuid, boolean online) {}

    public record OnlinePlayerEntry(String name, String uuid, int opLevel) {}

    public record ActionRequest(
            UUID requestId,
            Action action,
            boolean boolValue,
            String target
    ) implements CustomPacketPayload {
        public static final Type<ActionRequest> TYPE =
                new Type<>(HabiTrainCore.id("menu_gate_admin_action_v1"));
        public static final StreamCodec<FriendlyByteBuf, ActionRequest> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId() == null ? PUSH_REQUEST_ID : value.requestId());
                    buf.writeEnum(value.action() == null ? Action.READ : value.action());
                    buf.writeBoolean(value.boolValue());
                    writeCheckedUtf(buf, value.target(), MAX_TARGET_LENGTH);
                },
                buf -> {
                    UUID requestId = buf.readUUID();
                    Action action = buf.readEnum(Action.class);
                    boolean boolValue = buf.readBoolean();
                    String target = readCheckedUtf(buf, MAX_TARGET_LENGTH);
                    return new ActionRequest(requestId, action, boolValue, target);
                }
        );

        @Override
        public Type<ActionRequest> type() {
            return TYPE;
        }
    }

    public record Snapshot(
            UUID requestId,
            Status status,
            boolean dedicatedServer,
            boolean enabled,
            boolean mapGateEnabled,
            List<PlayerEntry> allowed,
            List<PlayerEntry> mapAllowed,
            List<OnlinePlayerEntry> onlinePlayers,
            String message
    ) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE =
                new Type<>(HabiTrainCore.id("menu_gate_admin_snapshot_v1"));
        public static final StreamCodec<FriendlyByteBuf, Snapshot> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId() == null ? PUSH_REQUEST_ID : value.requestId());
                    buf.writeEnum(value.status() == null ? Status.FAILED : value.status());
                    buf.writeBoolean(value.dedicatedServer());
                    buf.writeBoolean(value.enabled());
                    buf.writeBoolean(value.mapGateEnabled());
                    writePlayerList(buf, value.allowed());
                    writePlayerList(buf, value.mapAllowed());
                    writeOnlineList(buf, value.onlinePlayers());
                    writeCheckedUtf(buf, value.message(), MAX_MESSAGE_LENGTH);
                },
                buf -> {
                    UUID requestId = buf.readUUID();
                    Status status = buf.readEnum(Status.class);
                    boolean dedicatedServer = buf.readBoolean();
                    boolean enabled = buf.readBoolean();
                    boolean mapGateEnabled = buf.readBoolean();
                    List<PlayerEntry> allowed = readPlayerList(buf);
                    List<PlayerEntry> mapAllowed = readPlayerList(buf);
                    List<OnlinePlayerEntry> onlinePlayers = readOnlineList(buf);
                    String message = readCheckedUtf(buf, MAX_MESSAGE_LENGTH);
                    return new Snapshot(
                            requestId, status, dedicatedServer,
                            enabled, mapGateEnabled,
                            allowed, mapAllowed, onlinePlayers, message);
                }
        );

        @Override
        public Type<Snapshot> type() {
            return TYPE;
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ActionRequest.TYPE, ActionRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(Snapshot.TYPE, Snapshot.CODEC);
    }

    private static void writePlayerList(FriendlyByteBuf buf, List<PlayerEntry> list) {
        List<PlayerEntry> safe = list == null ? List.of() : list;
        if (safe.size() > MAX_LIST_ENTRIES) {
            throw new EncoderException("MenuGate player list exceeds limit: " + safe.size());
        }
        buf.writeVarInt(safe.size());
        for (PlayerEntry entry : safe) {
            writeCheckedUtf(buf, entry == null ? "" : entry.name(), MAX_NAME_LENGTH);
            writeCheckedUtf(buf, entry == null ? "" : entry.uuid(), MAX_UUID_LENGTH);
            buf.writeBoolean(entry != null && entry.online());
        }
    }

    private static List<PlayerEntry> readPlayerList(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_LIST_ENTRIES || count > buf.readableBytes()) {
            throw new DecoderException("Invalid MenuGate player list count: " + count);
        }
        List<PlayerEntry> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String name = readCheckedUtf(buf, MAX_NAME_LENGTH);
            String uuid = readCheckedUtf(buf, MAX_UUID_LENGTH);
            boolean online = buf.readBoolean();
            out.add(new PlayerEntry(name, uuid, online));
        }
        return List.copyOf(out);
    }

    private static void writeOnlineList(FriendlyByteBuf buf, List<OnlinePlayerEntry> list) {
        List<OnlinePlayerEntry> safe = list == null ? List.of() : list;
        if (safe.size() > MAX_ONLINE_ENTRIES) {
            throw new EncoderException("MenuGate online list exceeds limit: " + safe.size());
        }
        buf.writeVarInt(safe.size());
        for (OnlinePlayerEntry entry : safe) {
            writeCheckedUtf(buf, entry == null ? "" : entry.name(), MAX_NAME_LENGTH);
            writeCheckedUtf(buf, entry == null ? "" : entry.uuid(), MAX_UUID_LENGTH);
            buf.writeVarInt(entry == null ? 0 : Math.max(0, Math.min(4, entry.opLevel())));
        }
    }

    private static List<OnlinePlayerEntry> readOnlineList(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ONLINE_ENTRIES || count > buf.readableBytes()) {
            throw new DecoderException("Invalid MenuGate online list count: " + count);
        }
        List<OnlinePlayerEntry> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String name = readCheckedUtf(buf, MAX_NAME_LENGTH);
            String uuid = readCheckedUtf(buf, MAX_UUID_LENGTH);
            int opLevel = Math.max(0, Math.min(4, buf.readVarInt()));
            out.add(new OnlinePlayerEntry(name, uuid, opLevel));
        }
        return List.copyOf(out);
    }

    private static void writeCheckedUtf(FriendlyByteBuf buf, String raw, int maxChars) {
        String value = raw == null ? "" : raw;
        if (value.length() > maxChars) {
            throw new EncoderException("UTF string exceeds maxChars=" + maxChars + " (len=" + value.length() + ")");
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        int maxBytes = maxChars * 3;
        if (bytes.length > maxBytes) {
            throw new EncoderException("UTF bytes exceed budget=" + maxBytes + " (bytes=" + bytes.length + ")");
        }
        buf.writeVarInt(bytes.length);
        buf.writeBytes(bytes);
    }

    private static String readCheckedUtf(FriendlyByteBuf buf, int maxChars) {
        int byteLen = buf.readVarInt();
        int maxBytes = maxChars * 3;
        if (byteLen < 0 || byteLen > maxBytes || byteLen > buf.readableBytes()) {
            throw new DecoderException("Invalid UTF byte length: " + byteLen + " (max=" + maxBytes + ")");
        }
        byte[] bytes = new byte[byteLen];
        buf.readBytes(bytes);
        String decoded = new String(bytes, StandardCharsets.UTF_8);
        if (decoded.length() > maxChars) {
            throw new DecoderException("Decoded UTF length exceeds maxChars=" + maxChars);
        }
        return decoded;
    }
}
