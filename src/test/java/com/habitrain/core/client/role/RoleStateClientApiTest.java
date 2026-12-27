package com.habitrain.core.client.role;
import com.habitrain.core.role.extension.RoleTestBindings;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.state.*;
import com.habitrain.core.network.RoleStateSyncPayload;
import com.habitrain.core.role.config.RoleExtensionConfigService;
import com.habitrain.core.role.state.RoleStateServiceImpl;
import com.habitrain.core.role.state.RoleStateSyncService;
import com.mojang.serialization.Codec;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.habitrain.core.api.role.v3.state.RoleStateClientValue.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class RoleStateClientApiTest {
    private static final RoleKey ROLE = RoleKey.of("audit", "role");
    private static final UUID OWNER = UUID.randomUUID();
    private static final ResourceLocation WORLD = ResourceLocation.parse("minecraft:overworld");
    private static final ResourceLocation OTHER_WORLD = ResourceLocation.parse("minecraft:the_nether");
    private RoleStateServiceImpl server;
    private RoleStateClientApi client;
    private RoleStateKey<Integer> key;

    @BeforeEach void setup() {
        server = (RoleStateServiceImpl) RoleStateApi.instance();
        server.clear(true);
        server.setStore(null);
        RoleExtensionConfigService.INSTANCE.resetForTests();
        com.habitrain.core.role.snapshot.RoleSnapshotManager.INSTANCE.clear();
        RoleStateClientCache.clear();
        client = RoleStateClientApi.instance();
        key = RoleTestBindings.register(server, RoleStateSpec.of("audit", "charge", Integer.class).role(ROLE)
                .sync(SyncPolicy.OWNER).resetOn(ResetCause.MANUAL).codec(Codec.INT).defaultValue(() -> 0).build());
        server.syncService().setRecipients(new RoleStateSyncService.RecipientProvider() {
            public Collection<UUID> allOnline() { return List.of(OWNER); }
            public Collection<UUID> inWorld(String world) { return List.of(OWNER); }
        });
        server.syncService().setSender((recipient, payload) -> {
            if (!OWNER.equals(recipient)) return;
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                RoleStateSyncPayload.CODEC.encode(buffer, payload);
                RoleStateClientCache.accept(RoleStateSyncPayload.CODEC.decode(buffer));
            } finally { buffer.release(); }
        });
    }
    @AfterEach void cleanup() {
        server.syncService().setSender(null);
        server.syncService().setRecipients(null);
        server.clear(true);
        RoleStateClientCache.clear();
        RoleExtensionConfigService.INSTANCE.resetForTests();
        com.habitrain.core.role.snapshot.RoleSnapshotManager.INSTANCE.clear();
    }
    private RoleStateClientValue<Integer> read() { return client.read(key, StateScope.PLAYER, WORLD, OWNER); }

    @Test void serverWriteWireCodecAndPublicClientReadWorkWithoutServerPlayer() {
        assertEquals(MISSING, read().status());
        RoleStateApi.instance().set(key, OWNER, WORLD, 7);
        assertEquals(7, read().value());
        assertTrue(read().revision() > 0);
        assertEquals(7, client.read(key, StateScope.PLAYER, OTHER_WORLD, OWNER).value());
        assertEquals(MISSING, client.read(key, StateScope.PLAYER, WORLD, UUID.randomUUID()).status());
        // Server memory is not a fallback source, including in an integrated JVM.
        RoleStateClientCache.clear();
        assertEquals(MISSING, read().status());
        assertEquals(7, RoleStateApi.instance().get(key, OWNER, WORLD));
    }
    @Test void nullRemovalDisconnectAndFullSnapshotHaveExplicitSemantics() {
        server.set(key, OWNER, WORLD, null);
        assertTrue(read().present());
        assertNull(read().orElse(123));
        server.reset(OWNER, ROLE, ResetCause.MANUAL);
        assertEquals(MISSING, read().status());
        server.set(key, OWNER, WORLD, 3);
        RoleStateClientCache.accept(RoleStateSyncPayload.snapshotBegin(123, 100));
        assertEquals(3, read().value());
        RoleStateClientCache.accept(RoleStateSyncPayload.snapshotEnd(123, 101));
        assertEquals(MISSING, read().status());
        server.set(key, OWNER, WORLD, 4);
        RoleStateClientCache.clear();
        assertEquals(MISSING, read().status());
        server.sendCurrentStateTo(OWNER);
        assertEquals(4, read().value());
    }
    @Test void worldsAreIsolatedAndScopeMismatchIsUnavailable() {
        var worldKey = RoleTestBindings.register(server, RoleStateSpec.of("audit", "world", Integer.class).role(ROLE)
                .scope(StateScope.WORLD).sync(SyncPolicy.ALL).codec(Codec.INT).build());
        server.set(worldKey, null, WORLD, 3);
        server.set(worldKey, null, OTHER_WORLD, 8);
        assertEquals(3, client.read(worldKey, StateScope.WORLD, WORLD, OWNER).value());
        assertEquals(8, client.read(worldKey, StateScope.WORLD, OTHER_WORLD, null).value());
        assertEquals(SCHEMA_MISMATCH, client.read(worldKey, StateScope.ROUND, WORLD, null).status());
    }
    @Test void unknownSchemaTypeVersionAndInvalidBytesAreUnavailable() {
        assertThrows(IllegalArgumentException.class, () -> client.read(key, StateScope.PLAYER, WORLD, null));
        var unknown = new RoleStateKey<>(ResourceLocation.parse("audit:unknown"), ROLE, Integer.class);
        assertEquals(UNKNOWN_SCHEMA, client.read(unknown, StateScope.PLAYER, WORLD, OWNER).status());
        var wrongType = new RoleStateKey<>(key.id(), ROLE, String.class);
        assertEquals(SCHEMA_MISMATCH, client.read(wrongType, StateScope.PLAYER, WORLD, OWNER).status());
        RoleStateClientCache.accept(RoleStateSyncPayload.value(key.id(), ROLE, StateScope.PLAYER, null,
                2, "7".getBytes(StandardCharsets.UTF_8), OWNER, 1));
        assertEquals(SCHEMA_MISMATCH, read().status());
        RoleStateClientCache.accept(RoleStateSyncPayload.value(key.id(), ROLE, StateScope.PLAYER, null,
                1, "invalid".getBytes(StandardCharsets.UTF_8), OWNER, 2));
        assertEquals(DECODE_FAILED, read().status());
        assertEquals(0, read().orElse(0));
    }
    @Test void decodedMutableValuesCannotMutateClientMirror() {
        var text = RoleTestBindings.register(server, RoleStateSpec.of("audit", "text", StringBuilder.class).role(ROLE)
                .sync(SyncPolicy.OWNER).codec(Codec.STRING.xmap(StringBuilder::new, StringBuilder::toString)).build());
        server.set(text, OWNER, WORLD, new StringBuilder("value"));
        client.read(text, StateScope.PLAYER, WORLD, OWNER).value().append(" changed");
        assertEquals("value", client.read(text, StateScope.PLAYER, WORLD, OWNER).value().toString());
    }

    private RoleStateKey<CompoundTag> registerRoundTag() {
        return RoleTestBindings.register(server, RoleStateSpec.of("audit", "moon_duel_view", CompoundTag.class)
                .role(ROLE).scope(StateScope.ROUND).sync(SyncPolicy.ALL).codec(CompoundTag.CODEC)
                .maxSerializedBytes(1024).build());
    }

    @Test void cachedRoundSlotCannotAliasAnotherRoleIdOrDimension() {
        var tag = registerRoundTag();
        var payload = RoleStateSyncPayload.value(tag.id(), ROLE, StateScope.ROUND,
                WORLD.toString(), 1, "{}".getBytes(StandardCharsets.UTF_8), null, 1);
        RoleStateClientCache.accept(payload);
        assertTrue(client.read(tag, StateScope.ROUND, WORLD, null).present());
        assertSame(payload, RoleStateClientCache.forRoundSlot(tag.id(), ROLE, ResourceLocation.parse(WORLD.toString())));
        assertNull(RoleStateClientCache.forRoundSlot(tag.id(), RoleKey.of("audit", "other"), WORLD));
        assertNull(RoleStateClientCache.forRoundSlot(ResourceLocation.parse("audit:other"), ROLE, WORLD));
        assertNull(RoleStateClientCache.forRoundSlot(tag.id(), ROLE, null));
        assertNull(RoleStateClientCache.forRoundSlot(tag.id(), ROLE, OTHER_WORLD));
        RoleStateClientCache.accept(RoleStateSyncPayload.removed(tag.id(), ROLE, StateScope.ROUND,
                WORLD.toString(), 1, null, 2));
        assertNull(RoleStateClientCache.forRoundSlot(tag.id(), ROLE, WORLD));
    }

    @Test void roundTagIsCopiedOnFirstAndRepeatedReadsAndScopedByWorld() {
        var tag = registerRoundTag();
        var source = new CompoundTag();
        source.putBoolean("moonDuelActive", true);
        source.putInt("duelTimeRemaining", 200);
        var nested = new CompoundTag();
        nested.putInt("n", 3);
        source.put("nested", nested);
        server.set(tag, null, WORLD, source);
        var first = client.read(tag, StateScope.ROUND, WORLD, null);
        assertTrue(first.present());
        assertTrue(first.value().getBoolean("moonDuelActive"));
        assertEquals(200, first.value().getInt("duelTimeRemaining"));
        assertEquals(3, first.value().getCompound("nested").getInt("n"));
        // JSON round-trips may narrow numeric NBT widths. Compare the decoded snapshot.
        var expected = first.value().copy();
        first.value().remove("moonDuelActive");
        first.value().getCompound("nested").putInt("n", 999);
        var again = client.read(tag, StateScope.ROUND, WORLD, null);
        assertEquals(expected, again.value());
        assertNotSame(first.value(), again.value());
        again.value().getCompound("nested").remove("n");
        assertEquals(expected, client.read(tag, StateScope.ROUND, WORLD, null).value());
        assertEquals(MISSING, client.read(tag, StateScope.ROUND, OTHER_WORLD, null).status());
        assertEquals(SCHEMA_MISMATCH, client.read(tag, StateScope.WORLD, WORLD, null).status());
        server.set(tag, null, OTHER_WORLD, new CompoundTag());
        assertFalse(client.read(tag, StateScope.ROUND, OTHER_WORLD, null).value().getBoolean("moonDuelActive"));
        assertTrue(client.read(tag, StateScope.ROUND, WORLD, null).value().getBoolean("moonDuelActive"));
        server.set(tag, null, WORLD, null);
        var reset = client.read(tag, StateScope.ROUND, WORLD, null);
        assertTrue(reset.present());
        assertNull(reset.value());
    }

    @Test void roundTagFollowsCommittedPayloadNotRevisionNumberAlone() {
        var tag = registerRoundTag();
        var world = WORLD.toString();
        var old = "{\"duelTimeRemaining\":200}".getBytes(StandardCharsets.UTF_8);
        var next = "{\"duelTimeRemaining\":100}".getBytes(StandardCharsets.UTF_8);
        var initial = RoleStateSyncPayload.value(tag.id(), ROLE, StateScope.ROUND, world, 1, old, null, 1);
        RoleStateClientCache.accept(initial);
        assertEquals(200, client.read(tag, StateScope.ROUND, WORLD, null).value().getInt("duelTimeRemaining"));
        assertNotNull(RoleStateClientCache.copyRoundTag(initial, server.spec(tag)));
        RoleStateClientCache.accept(RoleStateSyncPayload.snapshotBegin(1, 2));
        RoleStateClientCache.accept(RoleStateSyncPayload.snapshotValue(tag.id(), ROLE, StateScope.ROUND,
                world, 1, next, null, 3, 1));
        assertEquals(200, client.read(tag, StateScope.ROUND, WORLD, null).value().getInt("duelTimeRemaining"));
        RoleStateClientCache.accept(RoleStateSyncPayload.snapshotEnd(1, 4));
        assertNull(RoleStateClientCache.copyRoundTag(initial, server.spec(tag)));
        RoleStateClientCache.accept(initial);
        assertEquals(100, client.read(tag, StateScope.ROUND, WORLD, null).value().getInt("duelTimeRemaining"));
        RoleStateClientCache.accept(RoleStateSyncPayload.value(tag.id(), ROLE, StateScope.ROUND, world, 1,
                new byte[]{'['}, null, 5));
        assertEquals(DECODE_FAILED, client.read(tag, StateScope.ROUND, WORLD, null).status());
        RoleStateClientCache.accept(RoleStateSyncPayload.value(tag.id(), ROLE, StateScope.ROUND, world, 1, old, null, 6));
        assertEquals(200, client.read(tag, StateScope.ROUND, WORLD, null).value().getInt("duelTimeRemaining"));
        RoleStateClientCache.accept(RoleStateSyncPayload.removed(tag.id(), ROLE, StateScope.ROUND, world, 1, null, 7));
        assertEquals(MISSING, client.read(tag, StateScope.ROUND, WORLD, null).status());
        RoleStateClientCache.clear();
        RoleStateClientCache.accept(RoleStateSyncPayload.value(tag.id(), ROLE, StateScope.ROUND, world, 1, next, null, 1));
        assertEquals(100, client.read(tag, StateScope.ROUND, WORLD, null).value().getInt("duelTimeRemaining"));
        RoleStateClientCache.clear();
        assertEquals(MISSING, client.read(tag, StateScope.ROUND, WORLD, null).status());
    }
}
