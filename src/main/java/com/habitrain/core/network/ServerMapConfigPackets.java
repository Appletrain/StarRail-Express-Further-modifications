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
 * C2S/S2C protocol for browsing and editing upstream StarRailExpress server map configs
 * ({@code <world>/train_maps/<mapId>.json}) directly from the Nocturnal Sleeper console.
 */
public final class ServerMapConfigPackets {
    public static final int MAX_MAP_ID_LENGTH = 128;
    public static final int MAX_DISPLAY_NAME_LENGTH = 128;
    public static final int MAX_HASH_LENGTH = 64;
    public static final int MAX_MESSAGE_LENGTH = 512;
    public static final int MAX_JSON_LENGTH = 131_072;
    public static final int MAX_JSON_BYTES = MAX_JSON_LENGTH * 3;
    public static final int MAX_MAP_LIST = 512;

    private ServerMapConfigPackets() {}

    public enum Status {
        OK,
        SAVED_RELOADED,
        SAVED_DEFERRED,
        DENIED,
        CONFLICT,
        INVALID,
        NOT_FOUND,
        FAILED
    }

    public record MapSummary(String mapId, String displayName, boolean currentLoaded) {}

    public record ListRequest(UUID requestId) implements CustomPacketPayload {
        public static final Type<ListRequest> TYPE = new Type<>(HabiTrainCore.id("server_map_config_list_req_v1"));
        public static final StreamCodec<FriendlyByteBuf, ListRequest> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeUUID(value.requestId()),
                buf -> new ListRequest(buf.readUUID())
        );

        @Override
        public Type<ListRequest> type() {
            return TYPE;
        }
    }

    public record ListSnapshot(
            UUID requestId,
            Status status,
            List<MapSummary> maps,
            String currentMapId,
            boolean matchRunning,
            boolean canEdit,
            String message
    ) implements CustomPacketPayload {
        public static final Type<ListSnapshot> TYPE = new Type<>(HabiTrainCore.id("server_map_config_list_res_v1"));
        public static final StreamCodec<FriendlyByteBuf, ListSnapshot> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId());
                    buf.writeEnum(value.status());
                    List<MapSummary> list = value.maps() == null ? List.of() : value.maps();
                    if (list.size() > MAX_MAP_LIST) {
                        throw new EncoderException("Server map list exceeds limit: " + list.size());
                    }
                    buf.writeVarInt(list.size());
                    for (MapSummary entry : list) {
                        writeCheckedUtf(buf, entry.mapId(), MAX_MAP_ID_LENGTH);
                        writeCheckedUtf(buf, entry.displayName(), MAX_DISPLAY_NAME_LENGTH);
                        buf.writeBoolean(entry.currentLoaded());
                    }
                    writeCheckedUtf(buf, value.currentMapId(), MAX_MAP_ID_LENGTH);
                    buf.writeBoolean(value.matchRunning());
                    buf.writeBoolean(value.canEdit());
                    writeCheckedUtf(buf, value.message(), MAX_MESSAGE_LENGTH);
                },
                buf -> {
                    UUID requestId = buf.readUUID();
                    Status status = buf.readEnum(Status.class);
                    int count = buf.readVarInt();
                    if (count < 0 || count > MAX_MAP_LIST) {
                        throw new DecoderException("Invalid server map list count: " + count);
                    }
                    List<MapSummary> list = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        String mapId = readCheckedUtf(buf, MAX_MAP_ID_LENGTH);
                        String displayName = readCheckedUtf(buf, MAX_DISPLAY_NAME_LENGTH);
                        boolean current = buf.readBoolean();
                        list.add(new MapSummary(mapId, displayName, current));
                    }
                    String currentMapId = readCheckedUtf(buf, MAX_MAP_ID_LENGTH);
                    boolean matchRunning = buf.readBoolean();
                    boolean canEdit = buf.readBoolean();
                    String message = readCheckedUtf(buf, MAX_MESSAGE_LENGTH);
                    return new ListSnapshot(requestId, status, List.copyOf(list),
                            currentMapId, matchRunning, canEdit, message);
                }
        );

        @Override
        public Type<ListSnapshot> type() {
            return TYPE;
        }
    }

    public record ReadRequest(UUID requestId, String mapId) implements CustomPacketPayload {
        public static final Type<ReadRequest> TYPE = new Type<>(HabiTrainCore.id("server_map_config_read_req_v1"));
        public static final StreamCodec<FriendlyByteBuf, ReadRequest> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId());
                    writeCheckedUtf(buf, value.mapId(), MAX_MAP_ID_LENGTH);
                },
                buf -> new ReadRequest(buf.readUUID(), readCheckedUtf(buf, MAX_MAP_ID_LENGTH))
        );

        @Override
        public Type<ReadRequest> type() {
            return TYPE;
        }
    }

    public record ReadSnapshot(
            UUID requestId,
            Status status,
            String mapId,
            String baseHash,
            String configJson,
            boolean currentLoaded,
            boolean matchRunning,
            boolean canEdit,
            String message
    ) implements CustomPacketPayload {
        public static final Type<ReadSnapshot> TYPE = new Type<>(HabiTrainCore.id("server_map_config_read_res_v1"));
        public static final StreamCodec<FriendlyByteBuf, ReadSnapshot> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId());
                    buf.writeEnum(value.status());
                    writeCheckedUtf(buf, value.mapId(), MAX_MAP_ID_LENGTH);
                    writeCheckedUtf(buf, value.baseHash(), MAX_HASH_LENGTH);
                    writeCheckedUtf(buf, value.configJson(), MAX_JSON_LENGTH, MAX_JSON_BYTES);
                    buf.writeBoolean(value.currentLoaded());
                    buf.writeBoolean(value.matchRunning());
                    buf.writeBoolean(value.canEdit());
                    writeCheckedUtf(buf, value.message(), MAX_MESSAGE_LENGTH);
                },
                buf -> new ReadSnapshot(
                        buf.readUUID(),
                        buf.readEnum(Status.class),
                        readCheckedUtf(buf, MAX_MAP_ID_LENGTH),
                        readCheckedUtf(buf, MAX_HASH_LENGTH),
                        readCheckedUtf(buf, MAX_JSON_LENGTH, MAX_JSON_BYTES),
                        buf.readBoolean(),
                        buf.readBoolean(),
                        buf.readBoolean(),
                        readCheckedUtf(buf, MAX_MESSAGE_LENGTH)
                )
        );

        @Override
        public Type<ReadSnapshot> type() {
            return TYPE;
        }
    }

    public record SaveRequest(
            UUID requestId,
            String mapId,
            String baseHash,
            String configJson
    ) implements CustomPacketPayload {
        public static final Type<SaveRequest> TYPE = new Type<>(HabiTrainCore.id("server_map_config_save_req_v1"));
        public static final StreamCodec<FriendlyByteBuf, SaveRequest> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId());
                    writeCheckedUtf(buf, value.mapId(), MAX_MAP_ID_LENGTH);
                    writeCheckedUtf(buf, value.baseHash(), MAX_HASH_LENGTH);
                    writeCheckedUtf(buf, value.configJson(), MAX_JSON_LENGTH, MAX_JSON_BYTES);
                },
                buf -> new SaveRequest(
                        buf.readUUID(),
                        readCheckedUtf(buf, MAX_MAP_ID_LENGTH),
                        readCheckedUtf(buf, MAX_HASH_LENGTH),
                        readCheckedUtf(buf, MAX_JSON_LENGTH, MAX_JSON_BYTES)
                )
        );

        @Override
        public Type<SaveRequest> type() {
            return TYPE;
        }
    }

    public record SaveResult(
            UUID requestId,
            Status status,
            String mapId,
            String newHash,
            boolean reloaded,
            boolean matchRunning,
            String message
    ) implements CustomPacketPayload {
        public static final Type<SaveResult> TYPE = new Type<>(HabiTrainCore.id("server_map_config_save_res_v1"));
        public static final StreamCodec<FriendlyByteBuf, SaveResult> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.requestId());
                    buf.writeEnum(value.status());
                    writeCheckedUtf(buf, value.mapId(), MAX_MAP_ID_LENGTH);
                    writeCheckedUtf(buf, value.newHash(), MAX_HASH_LENGTH);
                    buf.writeBoolean(value.reloaded());
                    buf.writeBoolean(value.matchRunning());
                    writeCheckedUtf(buf, value.message(), MAX_MESSAGE_LENGTH);
                },
                buf -> new SaveResult(
                        buf.readUUID(),
                        buf.readEnum(Status.class),
                        readCheckedUtf(buf, MAX_MAP_ID_LENGTH),
                        readCheckedUtf(buf, MAX_HASH_LENGTH),
                        buf.readBoolean(),
                        buf.readBoolean(),
                        readCheckedUtf(buf, MAX_MESSAGE_LENGTH)
                )
        );

        @Override
        public Type<SaveResult> type() {
            return TYPE;
        }
    }

    static void writeCheckedUtf(FriendlyByteBuf buf, String value, int maxChars) {
        writeCheckedUtf(buf, value, maxChars, maxChars * 3);
    }

    static void writeCheckedUtf(FriendlyByteBuf buf, String value, int maxChars, int maxBytes) {
        String safe = value == null ? "" : value;
        if (safe.length() > maxChars) {
            throw new EncoderException("String exceeds max char length " + maxChars);
        }
        int utf8Bytes = safe.getBytes(StandardCharsets.UTF_8).length;
        if (utf8Bytes > maxBytes) {
            throw new EncoderException("String exceeds UTF-8 byte budget " + maxBytes);
        }
        buf.writeUtf(safe, maxChars);
    }

    static String readCheckedUtf(FriendlyByteBuf buf, int maxChars) {
        return readCheckedUtf(buf, maxChars, maxChars * 3);
    }

    static String readCheckedUtf(FriendlyByteBuf buf, int maxChars, int maxBytes) {
        int start = buf.readerIndex();
        int byteLen = buf.readVarInt();
        if (byteLen < 0 || byteLen > maxBytes || byteLen > buf.readableBytes()) {
            throw new DecoderException("String is oversized or truncated (bytes=" + byteLen + ", max=" + maxBytes + ")");
        }
        buf.readerIndex(start);
        return buf.readUtf(maxChars);
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ListRequest.TYPE, ListRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(ListSnapshot.TYPE, ListSnapshot.CODEC);
        PayloadTypeRegistry.playC2S().register(ReadRequest.TYPE, ReadRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(ReadSnapshot.TYPE, ReadSnapshot.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveRequest.TYPE, SaveRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(SaveResult.TYPE, SaveResult.CODEC);
    }
}
