package com.habitrain.core.game.sre.rest;

import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.network.RestingPlayersSyncPayload;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies per-recipient {@code PlayerInfo} spoofing, resting-player sync payload codec,
 * and client-side resting state lifecycle so resting players appear identically to
 * upstream-eliminated {@link GameType#SPECTATOR} players for in-match viewers.
 */
class RestAreaUpstreamDeathVisibilityTest {

    private static final UUID RESTER_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID RESTER_C = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID IN_MATCH_B = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID ALIVE_D = UUID.fromString("00000000-0000-0000-0000-0000000000d1");

    @BeforeEach
    @AfterEach
    void reset() {
        EliminatedRestAreaService.resetTablesForTest();
        EliminatedRestPromptState.clear();
        ClientRestingPlayersState.clear();
    }

    @Test
    void spoofsRestingPlayerAsSpectatorOnlyForNonRestingOtherViewers() {
        Set<UUID> resting = Set.of(RESTER_A, RESTER_C);

        assertTrue(RestAreaPlayerInfoRewriter.shouldSpoofAsSpectator(
                IN_MATCH_B, RESTER_A, resting::contains, resting::contains),
                "in-match viewer must see resting player as SPECTATOR");
        assertFalse(RestAreaPlayerInfoRewriter.shouldSpoofAsSpectator(
                RESTER_A, RESTER_A, resting::contains, resting::contains),
                "resting player must keep real ADVENTURE for self");
        assertFalse(RestAreaPlayerInfoRewriter.shouldSpoofAsSpectator(
                RESTER_C, RESTER_A, resting::contains, resting::contains),
                "co-resting viewer in lobby must keep real ADVENTURE so lobby players stay visible");
        assertFalse(RestAreaPlayerInfoRewriter.shouldSpoofAsSpectator(
                IN_MATCH_B, ALIVE_D, resting::contains, resting::contains),
                "non-resting alive player must stay ADVENTURE");
    }

    @Test
    void rewriteEntriesReplacesOnlyRestingEntriesAndIsIdempotent() {
        Set<UUID> resting = Set.of(RESTER_A);
        ClientboundPlayerInfoUpdatePacket.Entry restingEntry = new ClientboundPlayerInfoUpdatePacket.Entry(
                RESTER_A, new GameProfile(RESTER_A, "ResterA"), true, 25,
                GameType.ADVENTURE, Component.literal("ResterA"), null);
        ClientboundPlayerInfoUpdatePacket.Entry aliveEntry = new ClientboundPlayerInfoUpdatePacket.Entry(
                ALIVE_D, new GameProfile(ALIVE_D, "AliveD"), true, 18,
                GameType.ADVENTURE, Component.literal("AliveD"), null);
        List<ClientboundPlayerInfoUpdatePacket.Entry> original = List.of(restingEntry, aliveEntry);

        List<ClientboundPlayerInfoUpdatePacket.Entry> forInMatch = RestAreaPlayerInfoRewriter.rewriteEntries(
                IN_MATCH_B, original, resting::contains, resting::contains);
        assertNotNull(forInMatch);
        assertEquals(2, forInMatch.size());
        assertEquals(GameType.SPECTATOR, forInMatch.get(0).gameMode());
        assertEquals(RESTER_A, forInMatch.get(0).profileId());
        assertEquals(25, forInMatch.get(0).latency());
        assertEquals(GameType.ADVENTURE, forInMatch.get(1).gameMode());
        assertEquals(ALIVE_D, forInMatch.get(1).profileId());

        // Second pass over already-rewritten entries must be a zero-copy no-op (monotonicity).
        assertNull(RestAreaPlayerInfoRewriter.rewriteEntries(
                IN_MATCH_B, forInMatch, resting::contains, resting::contains));

        // Self and co-resting recipients receive the original packet untouched (zero-copy).
        assertNull(RestAreaPlayerInfoRewriter.rewriteEntries(
                RESTER_A, original, resting::contains, resting::contains));
        Set<UUID> bothResting = Set.of(RESTER_A, RESTER_C);
        assertNull(RestAreaPlayerInfoRewriter.rewriteEntries(
                RESTER_C, original, bothResting::contains, bothResting::contains));
    }

    @Test
    void enteringRestAndServiceTableQueriesTrackTransitionsAccurately() {
        assertFalse(EliminatedRestAreaService.hasAnyRestingOrEntering());
        assertFalse(EliminatedRestAreaService.isRestingOrEntering(RESTER_A));

        EliminatedRestAreaService.seedEnteringRest(RESTER_A);
        assertTrue(EliminatedRestAreaService.hasAnyRestingOrEntering());
        assertTrue(EliminatedRestAreaService.isRestingOrEntering(RESTER_A));

        EliminatedRestAreaService.seedRestingEliminated(RESTER_A, Level.OVERWORLD);
        EliminatedRestAreaService.clearRoundStateForDimension(Level.OVERWORLD);
        assertFalse(EliminatedRestAreaService.hasAnyRestingOrEntering());
        assertFalse(EliminatedRestAreaService.isRestingOrEntering(RESTER_A));
    }

    @Test
    void restingPlayersSyncPayloadRoundTripsAndPromptClearResetsClientState() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        RestingPlayersSyncPayload original = new RestingPlayersSyncPayload(Set.of(RESTER_A, RESTER_C));
        RestingPlayersSyncPayload.CODEC.encode(buf, original);
        RestingPlayersSyncPayload decoded = RestingPlayersSyncPayload.CODEC.decode(buf);
        assertEquals(Set.of(RESTER_A, RESTER_C), decoded.restingPlayers());

        FriendlyByteBuf emptyBuf = new FriendlyByteBuf(Unpooled.buffer());
        RestingPlayersSyncPayload.CODEC.encode(emptyBuf, new RestingPlayersSyncPayload(Set.of()));
        assertTrue(RestingPlayersSyncPayload.CODEC.decode(emptyBuf).restingPlayers().isEmpty());

        ClientRestingPlayersState.update(decoded.restingPlayers());
        assertTrue(ClientRestingPlayersState.isResting(RESTER_A));
        assertTrue(ClientRestingPlayersState.isResting(RESTER_C));
        assertFalse(ClientRestingPlayersState.isResting(ALIVE_D));

        EliminatedRestPromptState.clear();
        assertFalse(ClientRestingPlayersState.isResting(RESTER_A));
        assertTrue(ClientRestingPlayersState.snapshot().isEmpty());
    }
}
