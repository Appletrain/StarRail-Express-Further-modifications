package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.network.replay.*;
import io.wifi.starrailexpress.cca.SREGameTimeComponent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.GameRules;
import net.minecraft.nbt.*;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.function.Supplier;
import static com.habitrain.core.network.replay.VisualTape.*;

final class MatchVisualRecorder {
    static final int MAX_FRAME_UPDATES_PER_TICK = 8;

    @FunctionalInterface
    interface SessionSender {
        void send(UUID playerId, ServerPlayer player, VisualPackets.Session session);

        default void pause(UUID playerId, ServerPlayer player, UUID round) {
            if (player != null && ServerPlayNetworking.canSend(player, VisualPackets.Pause.TYPE)) {
                ServerPlayNetworking.send(player, new VisualPackets.Pause(round));
            } else {
                // Older clients understand only the terminal stop. Never leave them uploading.
                send(playerId, player, new VisualPackets.Session(round, false));
            }
        }
    }

    private static final SessionSender DEFAULT_SESSION_SENDER = (id, player, session) -> {
        if (player != null && ServerPlayNetworking.canSend(player, VisualPackets.Session.TYPE)) {
            ServerPlayNetworking.send(player, session);
        }
    };

    private static final class PendingFrame {
        final int tick;
        byte[] camera;
        byte[] hud;
        byte[] outlines;
        int updates;

        PendingFrame(int tick) {
            this.tick = tick;
        }

        boolean hasData() {
            return camera != null || hud != null || outlines != null;
        }
    }

    final Builder tape = new Builder();
    final WorldEntityRecorder entities;
    private final SessionSender sessionSender;
    private final Set<UUID> contributors = new HashSet<>();
    private final Set<UUID> closedContributors = new HashSet<>();
    private final Set<UUID> activeViews = new HashSet<>();
    private final Map<UUID, PendingFrame> pendingFrames = new HashMap<>();
    private final Map<UUID,byte[]> bodies = new HashMap<>();
    private final BodyBuffer bodyBuffer = new BodyBuffer();
    private final ScratchBytes scratchBytes = new ScratchBytes(256);
    private final ArrayList<UUID> dueIdsScratch = new ArrayList<>();
    private final ArrayList<PendingFrame> dueFramesScratch = new ArrayList<>();
    private io.netty.buffer.ByteBuf nettyScratch;
    private net.minecraft.core.RegistryAccess nettyScratchRegistry;
    private RegistryFriendlyByteBuf friendlyScratch;
    private final Map<UUID,CorpseAppearance> corpses = new HashMap<>();
    private final Map<UUID,byte[]> fallbackCameras = new HashMap<>();
    private final Map<UUID,net.minecraft.world.item.ItemStack[]> equipment = new HashMap<>();
    private final Set<Packet<?>> shared = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Long> initialTiles = new HashSet<>();
    private final Set<Long> scannedInitialChunks = new HashSet<>();
    private int initialChunkScanCount;
    private final UUID round;
    private final SceneBounds bounds;
    private boolean roundUploadClosed;
    private long lastGame, lastDay;
    private int lastTime, lastFlags, lastTick = -1, lastWeather;
    private int packetTick = -1;
    private int lastRecipientTick = -1;
    private Packet<?> lastRecipientPacket;
    private byte[] lastRecipientBytes;

    MatchVisualRecorder(UUID round, SceneBounds bounds) {
        this(round, bounds, DEFAULT_SESSION_SENDER);
    }

    MatchVisualRecorder(UUID round, SceneBounds bounds, SessionSender sessionSender) {
        this.round = round;
        this.bounds = bounds;
        this.sessionSender = sessionSender == null ? DEFAULT_SESSION_SENDER : sessionSender;
        this.entities = new WorldEntityRecorder(tape, bounds);
    }

    void clock(ServerLevel level, int tick) {
        flushPendingFramesBefore(level, tick);
        var clock = SREGameTimeComponent.KEY.get(level);
        long day = level.getDayTime(), game = level.getGameTime();
        int flags = (clock.isTimeFrozen() ? 1 : 0) | (level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) ? 2 : 0);
        int weather = Math.round(level.getRainLevel(1) * 255) << 8 | Math.round(level.getThunderLevel(1) * 255);
        int elapsed = tick - lastTick;
        if (lastTick < 0 || flags != lastFlags || weather != lastWeather || game != lastGame + elapsed || day != lastDay + ((flags & 2) == 0 ? 0 : elapsed) || clock.time != Math.max(0, lastTime - ((flags & 1) == 0 ? elapsed : 0))) {
            tape.append(WORLD, tick, CLOCK, scratchBytes.encode(out -> { out.writeLong(game); out.writeLong(day); out.writeInt(clock.time); out.writeByte(flags); out.writeShort(weather); }));
        }
        if (tape.isRoundFull() && !roundUploadClosed) {
            closeAllOnRoundLimit(tick, null, level);
        }
        lastTick = tick; lastFlags = flags; lastDay = day; lastGame = game; lastTime = clock.time; lastWeather = weather;
    }

    void join(ServerPlayer player) {
        UUID id = player.getUUID();
        if (roundUploadClosed || closedContributors.contains(id) || !tape.writable(id)
                || contributors.contains(id) || !ServerPlayNetworking.canSend(player, VisualPackets.Session.TYPE)) {
            return;
        }
        contributors.add(id);
        sessionSender.send(id, player, new VisualPackets.Session(round, true));
    }

    /** Package-private contributor registration for deterministic unit tests without ServerPlayer. */
    void joinContributorForTest(UUID id) {
        if (id == null || roundUploadClosed || closedContributors.contains(id)
                || !tape.writable(id) || contributors.contains(id)) {
            return;
        }
        contributors.add(id);
        sessionSender.send(id, null, new VisualPackets.Session(round, true));
    }

    boolean isContributorActive(UUID id) { return contributors.contains(id); }
    boolean isContributorClosed(UUID id) { return closedContributors.contains(id); }
    boolean isRoundUploadClosed() { return roundUploadClosed; }
    int initialChunkScanCountForTest() { return initialChunkScanCount; }

    void corpse(io.wifi.starrailexpress.content.entity.PlayerBodyEntity body, int tick) {
        var id=body.getUUID();
        if (body.isRemoved() || !bounds.contains(body.blockPosition())) { removeCorpse(id,tick); return; }
        var prev = corpses.get(id);
        int born = prev != null ? prev.born() : (tick - body.tickCount);
        var appearance=new CorpseAppearance(id,body.getPlayerUuid(),body.getComponent().getSkinUuid(),born,
                body.getX(),body.getY(),body.getZ(),body.getYRot(),body.getXRot(),body.yBodyRot,body.yHeadRot,
                body.getScale(),body.isInvisible(),body.isCorrupted());
        if (!appearance.equals(corpses.put(id,appearance))) tape.append(WORLD,tick,CORPSE,appearance.encode());
    }

    void removeCorpse(UUID id,int tick) {
        if (corpses.remove(id)!=null) tape.append(WORLD,tick,CORPSE,CorpseAppearance.removal(id));
    }

    void body(ServerPlayer player, int tick) {
        UUID id = player.getUUID();
        if (roundUploadClosed || closedContributors.contains(id)) return;
        if (!tape.writable(id)) {
            closeOnLimit(id, tick, player, player.serverLevel());
            return;
        }
        boolean evenTick = (tick & 1) == 0;
        if (evenTick && (player.isSpectator() || !contributors.contains(id) || !activeViews.contains(id))) {
            var camera = player.getCamera(); var eye = camera.getEyePosition();
            scratchBytes.writeFallbackCamera(eye.x, eye.y, eye.z, camera.getYRot(), camera.getXRot(), 70f, player.isSpectator(), false);
            if (!scratchBytes.matches(fallbackCameras.get(id))) {
                byte[] sample = scratchBytes.toByteArray();
                fallbackCameras.put(id, sample);
                tape.append(id, tick, SERVER_CAMERA, sample);
                if (!tape.writable(id) || tape.isRoundFull()) {
                    closeOnLimit(id, tick, player, player.serverLevel());
                    return;
                }
            }
        }
        if (evenTick || player.hurtTime > 0 || player.deathTime > 0 || !bodies.containsKey(id)) {
            bodyBuffer.writeState(player, tick);
            if (!bodyBuffer.matches(bodies.get(id))) {
                byte[] state = bodyBuffer.toByteArray();
                bodies.put(id, state);
                tape.append(id, tick, BODY, state);
                if (!tape.writable(id) || tape.isRoundFull()) {
                    closeOnLimit(id, tick, player, player.serverLevel());
                    return;
                }
            }
        }
        if (!evenTick && equipment.containsKey(id)) return;
        var main = player.getMainHandItem(); var off = player.getOffhandItem(); var old = equipment.get(id);
        if (old != null && net.minecraft.world.item.ItemStack.matches(main,old[0]) && net.minecraft.world.item.ItemStack.matches(off,old[1])) return;
        equipment.put(id,new net.minecraft.world.item.ItemStack[]{main.copy(),off.copy()});
        var buf = acquireFriendlyBuf(player.registryAccess());
        try {
            encodeVisibleHandStack(buf, main);
            encodeVisibleHandStack(buf, off);
            if (buf.readableBytes() <= MAX_EVENT) {
                byte[] data = new byte[buf.readableBytes()];
                buf.readBytes(data);
                tape.append(id,tick,ITEMS,data);
                if (!tape.writable(id) || tape.isRoundFull()) {
                    closeOnLimit(id, tick, player, player.serverLevel());
                }
            }
        } finally { resetFriendlyBuf(); }
    }

    private static void encodeVisibleHandStack(RegistryFriendlyByteBuf buf, net.minecraft.world.item.ItemStack hand) {
        if (hand.isEmpty()) {
            net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, net.minecraft.world.item.ItemStack.EMPTY);
            return;
        }
        if (!hasHiddenVisualComponents(hand)) {
            net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, hand);
            return;
        }
        var stack = hand.copy();
        stack.remove(net.minecraft.core.component.DataComponents.CONTAINER);
        stack.remove(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
        stack.remove(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        stack.remove(net.minecraft.core.component.DataComponents.WRITABLE_BOOK_CONTENT);
        stack.remove(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
        stack.remove(net.minecraft.core.component.DataComponents.ENTITY_DATA);
        net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
    }

    private static boolean hasHiddenVisualComponents(net.minecraft.world.item.ItemStack hand) {
        return hand.has(net.minecraft.core.component.DataComponents.CONTAINER)
                || hand.has(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS)
                || hand.has(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT)
                || hand.has(net.minecraft.core.component.DataComponents.WRITABLE_BOOK_CONTENT)
                || hand.has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA)
                || hand.has(net.minecraft.core.component.DataComponents.ENTITY_DATA);
    }

    private RegistryFriendlyByteBuf acquireFriendlyBuf(net.minecraft.core.RegistryAccess access) {
        if (nettyScratch == null || nettyScratch.capacity() > 64 * 1024) {
            if (nettyScratch != null) nettyScratch.release();
            nettyScratch = io.netty.buffer.Unpooled.buffer(256);
            friendlyScratch = new RegistryFriendlyByteBuf(nettyScratch, access);
            nettyScratchRegistry = access;
        } else if (friendlyScratch == null || nettyScratchRegistry != access) {
            nettyScratch.clear();
            friendlyScratch = new RegistryFriendlyByteBuf(nettyScratch, access);
            nettyScratchRegistry = access;
        } else {
            nettyScratch.clear();
        }
        return friendlyScratch;
    }

    private void resetFriendlyBuf() {
        if (nettyScratch != null) {
            if (nettyScratch.capacity() > 64 * 1024) {
                nettyScratch.release();
                nettyScratch = null;
                friendlyScratch = null;
                nettyScratchRegistry = null;
            } else {
                nettyScratch.clear();
            }
        }
    }

    private static final class ScratchBytes extends ByteArrayOutputStream {
        private final DataOutputStream out = new DataOutputStream(this);

        ScratchBytes(int initialCapacity) {
            super(initialCapacity);
        }

        byte[] encode(VisualTape.Writer writer) {
            reset();
            try {
                writer.write(out);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            return toByteArray();
        }

        void writeFallbackCamera(double x, double y, double z, float yaw, float pitch, float fov,
                                 boolean spectator, boolean hideGui) {
            reset();
            try {
                VisualFrames.writeCamera(out, x, y, z, yaw, pitch, fov, spectator, hideGui, 0,
                        false, 0f, 0f, 0f, 0f, 0f, 0f, false);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        boolean matches(byte[] previous) {
            return previous != null && Arrays.equals(buf, 0, count, previous, 0, previous.length);
        }
    }

    private static final class BodyBuffer extends ByteArrayOutputStream {
        private final DataOutputStream out = new DataOutputStream(this);
        private final Map<net.minecraft.world.effect.MobEffect, String> effectIdCache = new IdentityHashMap<>();

        void clearCaches() {
            effectIdCache.clear();
        }

        void writeState(ServerPlayer player, int tick) {
            reset();
            try {
                out.writeFloat(player.getHealth());
                out.writeByte(player.hurtTime);
                out.writeByte(player.hurtDuration);
                out.writeShort(player.deathTime);
                out.writeBoolean(player.isSpectator());
                out.writeBoolean(player.isOnFire());
                out.writeShort(Math.clamp(player.getTicksFrozen(), 0, 32767));
                var effects = player.getActiveEffects();
                out.writeByte(Math.min(128, effects.size()));
                int count = 0;
                for (var effect : effects) {
                    if (++count > 128) break;
                    var holder = effect.getEffect();
                    var mobEffect = holder.value();
                    String id = effectIdCache.get(mobEffect);
                    if (id == null) {
                        id = holder.unwrapKey().orElseThrow().location().toString();
                        effectIdCache.put(mobEffect, id);
                    }
                    out.writeUTF(id);
                    out.writeByte(effect.getAmplifier());
                    out.writeInt(effect.isInfiniteDuration() ? -1 : tick + effect.getDuration());
                }
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }

        boolean matches(byte[] previous) {
            return previous != null && Arrays.equals(buf, 0, count, previous, 0, previous.length);
        }
    }

    void leave(ServerPlayer player, int tick) {
        leave(player.getUUID(), player, tick);
    }

    void leave(UUID id, ServerPlayer player, int tick) {
        bodies.remove(id);
        fallbackCameras.remove(id);
        equipment.remove(id);
        if (!contributors.contains(id)) {
            pendingFrames.remove(id);
            activeViews.remove(id);
            return;
        }
        // Keep membership until the last frame has been flushed. If that frame hits a
        // cap, closeOnLimit must send the single terminal stop, never a resumable pause.
        ServerLevel level = player == null ? null : player.serverLevel();
        flushPendingFrame(id, player, level);
        if (!contributors.contains(id)) return;
        activeViews.remove(id);
        if (tape.writable(id)) tape.append(id, tick, END_VIEW, new byte[0]);
        if (!tape.writable(id)) {
            closeOnLimit(id, tick, player, level);
            return;
        }
        contributors.remove(id);
        sessionSender.pause(id, player, round);
    }

    void stop(ServerLevel level, int tick) {
        try {
            flushAllPendingFrames(level);
            if (level != null) {
                for (var player : level.players()) {
                    UUID id = player.getUUID();
                    if (contributors.contains(id)) {
                        sessionSender.send(id, player, new VisualPackets.Session(round, false));
                    }
                }
            }
        } finally {
            contributors.clear();
            closedContributors.clear();
            roundUploadClosed = false;
            activeViews.clear();
            pendingFrames.clear();
            bodies.clear();
            bodyBuffer.clearCaches();
            corpses.clear();
            fallbackCameras.clear();
            equipment.clear();
            shared.clear();
            initialTiles.clear();
            scannedInitialChunks.clear();
            dueIdsScratch.clear();
            dueFramesScratch.clear();
            entities.clear();
            if (nettyScratch != null) {
                nettyScratch.release();
                nettyScratch = null;
            }
            friendlyScratch = null;
            nettyScratchRegistry = null;
            lastRecipientPacket = null;
            lastRecipientBytes = null;
        }
    }

    void frame(ServerPlayer player, int tick, VisualPackets.Frame frame) {
        var id = player.getUUID();
        if (roundUploadClosed || closedContributors.contains(id) || !contributors.contains(id)) return;
        recordFrame(id, tick, frame, player, player.serverLevel());
    }

    /**
     * Merges multiple client visual delta packets arriving within the same server tick field-by-field
     * (latest valid camera / HUD / outlines wins within the per-player per-tick cap) and honors
     * {@code END_VIEW} ordering cleanly. Package-private for direct unit testing.
     */
    void recordFrame(UUID id, int tick, VisualPackets.Frame frame) {
        recordFrame(id, tick, frame, null, null);
    }

    private void recordFrame(UUID id, int tick, VisualPackets.Frame frame, ServerPlayer player, ServerLevel level) {
        if (id == null || frame == null || !round.equals(frame.round())) return;
        if (roundUploadClosed || closedContributors.contains(id)) return;
        if (!tape.writable(id)) {
            closeOnLimit(id, tick, player, level);
            return;
        }
        PendingFrame pending = pendingFrames.get(id);
        if (pending != null && pending.tick != tick) {
            flushPendingFrame(id, player, level);
            pending = null;
            if (roundUploadClosed || closedContributors.contains(id) || !tape.writable(id)) {
                closeOnLimit(id, tick, player, level);
                return;
            }
        }
        boolean empty = frame.camera().length == 0 && frame.hud().length == 0 && frame.outlines().length == 0;
        if (empty) {
            // Preserve intra-tick ordering: commit any staged delta before END_VIEW.
            if (pending != null) {
                flushPendingFrame(id, player, level);
            }
            if (activeViews.remove(id)) {
                tape.append(id, tick, END_VIEW, new byte[0]);
            }
            return;
        }
        if (pending == null) {
            pending = new PendingFrame(tick);
            pendingFrames.put(id, pending);
        }
        if (pending.updates >= MAX_FRAME_UPDATES_PER_TICK) {
            return;
        }
        boolean acceptedAny = false;
        if (frame.camera().length > 0 && VisualFrames.validCamera(frame.camera())) {
            pending.camera = frame.camera();
            acceptedAny = true;
        }
        if (frame.hud().length > 0 && VisualFrames.validHud(frame.hud())) {
            pending.hud = frame.hud();
            acceptedAny = true;
        }
        if (validOutlines(frame.outlines())) {
            pending.outlines = frame.outlines();
            acceptedAny = true;
        }
        if (acceptedAny) {
            pending.updates++;
            activeViews.add(id);
        } else if (!pending.hasData()) {
            pendingFrames.remove(id, pending);
        }
    }

    private static boolean validOutlines(byte[] outlines) {
        return outlines.length >= 2
                && outlines.length == 2 + 20 * ((outlines[0] & 255) * 256 + (outlines[1] & 255));
    }

    void flushPendingFramesBefore(int currentTick) {
        flushPendingFramesBefore(null, currentTick);
    }

    private void flushPendingFramesBefore(ServerLevel level, int currentTick) {
        if (pendingFrames.isEmpty()) return;
        dueIdsScratch.clear();
        dueFramesScratch.clear();
        var it = pendingFrames.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (entry.getValue().tick < currentTick) {
                dueIdsScratch.add(entry.getKey());
                dueFramesScratch.add(entry.getValue());
                it.remove();
            }
        }
        try {
            for (int i = 0, n = dueIdsScratch.size(); i < n; i++) {
                emitPending(dueIdsScratch.get(i), dueFramesScratch.get(i), null, level);
            }
        } finally {
            dueIdsScratch.clear();
            dueFramesScratch.clear();
        }
    }

    void flushAllPendingFrames() {
        flushAllPendingFrames(null);
    }

    private void flushAllPendingFrames(ServerLevel level) {
        if (pendingFrames.isEmpty()) return;
        var entries = new ArrayList<>(pendingFrames.entrySet());
        pendingFrames.clear();
        for (var entry : entries) {
            emitPending(entry.getKey(), entry.getValue(), null, level);
        }
    }

    private void flushPendingFrame(UUID id, ServerPlayer player, ServerLevel level) {
        PendingFrame pending = pendingFrames.remove(id);
        if (pending != null) {
            emitPending(id, pending, player, level);
        }
    }

    private void emitPending(UUID id, PendingFrame pending, ServerPlayer player, ServerLevel level) {
        if (!pending.hasData()) return;
        if (!tape.writable(id)) {
            closeOnLimit(id, pending.tick, player, level);
            return;
        }
        if (pending.camera != null) {
            tape.append(id, pending.tick, CAMERA, pending.camera);
            if (!tape.writable(id) || tape.isRoundFull()) {
                closeOnLimit(id, pending.tick, player, level);
                return;
            }
        }
        if (pending.hud != null) {
            tape.append(id, pending.tick, HUD, pending.hud);
            if (!tape.writable(id) || tape.isRoundFull()) {
                closeOnLimit(id, pending.tick, player, level);
                return;
            }
        }
        if (pending.outlines != null) {
            tape.append(id, pending.tick, OUTLINES, pending.outlines);
            if (!tape.writable(id) || tape.isRoundFull()) {
                closeOnLimit(id, pending.tick, player, level);
            }
        }
    }

    private void closeOnLimit(UUID id, int tick, ServerPlayer player, ServerLevel level) {
        if (tape.isRoundFull()) {
            closeAllOnRoundLimit(tick, player, level);
            return;
        }
        if (id == null || tape.writable(id)) return;
        pendingFrames.remove(id);
        activeViews.remove(id);
        tape.closeLimited(id, tick);
        boolean wasActive = contributors.remove(id);
        closedContributors.add(id);
        if (wasActive) {
            ServerPlayer target = resolvePlayer(id, player, level);
            sessionSender.send(id, target, new VisualPackets.Session(round, false));
        }
    }

    private void closeAllOnRoundLimit(int tick, ServerPlayer triggeringPlayer, ServerLevel level) {
        roundUploadClosed = true;
        List<UUID> remaining = new ArrayList<>(contributors);
        contributors.clear();
        pendingFrames.clear();
        activeViews.clear();
        for (UUID member : remaining) {
            closedContributors.add(member);
            tape.closeLimited(member, tick);
            ServerPlayer target = resolvePlayer(member, triggeringPlayer, level);
            sessionSender.send(member, target, new VisualPackets.Session(round, false));
        }
        if (triggeringPlayer != null) {
            UUID triggeringId = triggeringPlayer.getUUID();
            closedContributors.add(triggeringId);
            tape.closeLimited(triggeringId, tick);
        }
    }

    private static ServerPlayer resolvePlayer(UUID id, ServerPlayer hint, ServerLevel level) {
        if (hint != null && id.equals(hint.getUUID())) {
            return hint;
        }
        if (level != null && level.getPlayerByUUID(id) instanceof ServerPlayer found) {
            return found;
        }
        return null;
    }

    void initial(LevelChunk chunk, int section, int tick) {
        if (chunk == null || tape.isRoundFull()) return;
        var registryAccess = chunk.getLevel().registryAccess();
        initialChunk(chunk.getPos().toLong(), chunk.getBlockEntities(),
                entity -> entity.getUpdateTag(registryAccess), tick);
    }

    void initialChunk(long chunkKey, Map<BlockPos, BlockEntity> blockEntities,
                      java.util.function.Function<BlockEntity, CompoundTag> tagProvider, int tick) {
        if (tape.isRoundFull() || !scannedInitialChunks.add(chunkKey)) return;
        if (blockEntities == null || blockEntities.isEmpty()) return;
        initialChunkScanCount++;
        for (var entry : blockEntities.entrySet()) {
            if (tape.isRoundFull()) break;
            var pos = entry.getKey();
            if (bounds.contains(pos) && initialTiles.add(pos.asLong())) {
                var entity = entry.getValue();
                tile(tick, pos, entity, tagProvider.apply(entity));
            }
        }
    }

    private void tile(int tick, BlockPos pos, BlockEntity entity, CompoundTag tag) {
        if (tag == null || tag.isEmpty() || tag.sizeInBytes() > MAX_EVENT) return;
        tape.append(WORLD, tick, TILE, scratchBytes.encode(out -> { out.writeLong(pos.asLong()); out.writeUTF(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString()); NbtIo.write(tag, out); }));
    }

    void packet(ServerPlayer player, Packet<?> packet, int tick) {
        if (packet instanceof ClientboundSetEntityDataPacket update) { entities.dirty(update.id()); return; }
        if (packet instanceof ClientboundSetEquipmentPacket update) { entities.dirty(update.getEntity()); return; }
        if (packetTick != tick) { packetTick = tick; shared.clear(); }
        if (packet instanceof ClientboundBlockEventPacket event && bounds.contains(event.getPos()) && shared.add(packet)) {
            tape.append(WORLD, tick, BLOCK, scratchBytes.encode(out -> { out.writeLong(event.getPos().asLong()); out.writeUTF(BuiltInRegistries.BLOCK.getKey(event.getBlock()).toString()); out.writeInt(event.getB0()); out.writeInt(event.getB1()); }));
            if (tape.isRoundFull() && !roundUploadClosed) closeAllOnRoundLimit(tick, null, player.serverLevel());
        } else if (packet instanceof ClientboundBlockEntityDataPacket update && bounds.contains(update.getPos()) && shared.add(packet)) {
            var entity = player.level().getBlockEntity(update.getPos());
            if (entity != null && entity.getType() == update.getType()) { initialTiles.add(update.getPos().asLong()); tile(tick, update.getPos(), entity, update.getTag()); }
            if (tape.isRoundFull() && !roundUploadClosed) closeAllOnRoundLimit(tick, null, player.serverLevel());
        } else if (packet instanceof ClientboundLevelEventPacket event && contributors.contains(player.getUUID()) && bounds.contains(event.getPos())) {
            appendRecipient(player.getUUID(), tick, LEVEL_EVENT, event, () -> scratchBytes.encode(out -> {
                out.writeLong(event.getPos().asLong()); out.writeInt(event.getType()); out.writeInt(event.getData());
            }), player, player.serverLevel());
        } else if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof org.agmas.noellesroles.packet.HurricaneS2CPacket storm
                && contributors.contains(player.getUUID())) {
            // Preserve the recipient mask and the same in-scene filter as ordinary dust packets.
            appendRecipient(player.getUUID(), tick, HURRICANE, packet, () -> {
                var visible = storm.burst().clipped((x, y, z) -> bounds.contains(BlockPos.containing(x, y, z)));
                return visible == null ? null : scratchBytes.encode(visible::write);
            }, player, player.serverLevel());
        } else if (packet instanceof ClientboundLevelParticlesPacket particles && contributors.contains(player.getUUID()) && bounds.contains(BlockPos.containing(particles.getX(), particles.getY(), particles.getZ()))) {
            appendRecipient(player.getUUID(), tick, PARTICLES, particles, () -> {
                var buf = acquireFriendlyBuf(player.registryAccess());
                try {
                    ClientboundLevelParticlesPacket.STREAM_CODEC.encode(buf, particles);
                    if (buf.readableBytes() > MAX_EVENT) return null;
                    byte[] data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    return data;
                } finally { resetFriendlyBuf(); }
            }, player, player.serverLevel());
        }
    }

    void appendRecipient(UUID recipient, int tick, int kind, Packet<?> packet, Supplier<byte[]> encode) {
        appendRecipient(recipient, tick, kind, packet, encode, null, null);
    }

    private void appendRecipient(UUID recipient, int tick, int kind, Packet<?> packet, Supplier<byte[]> encode,
            ServerPlayer player, ServerLevel level) {
        if (roundUploadClosed || closedContributors.contains(recipient)) return;
        if (!tape.writable(recipient)) {
            closeOnLimit(recipient, tick, player, level);
            return;
        }
        if (lastRecipientPacket != packet || lastRecipientTick != tick) {
            lastRecipientBytes = encode.get();
            lastRecipientPacket = packet;
            lastRecipientTick = tick;
        }
        if (lastRecipientBytes != null) {
            tape.append(recipient, tick, kind, lastRecipientBytes);
            if (!tape.writable(recipient) || tape.isRoundFull()) {
                closeOnLimit(recipient, tick, player, level);
            }
        }
    }
}
