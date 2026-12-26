package com.habitrain.core.game.sre.role.sins.component;

import io.wifi.starrailexpress.contract.combat.IdentityRestrictions;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LustRestrictionSyncTest {
    private static final String SOURCE = LustRestrictionService.SYNC_KEY;

    private static final class Fixture {
        int syncs;
        final IdentityRestrictions flags = new IdentityRestrictions(() -> syncs++);
        Fixture() { IdentityRestrictions.register(SOURCE); }
    }

    @Test void aReplacementEntityKeepsThisDeathsExemptionUntilRevival() {
        var round = new LustRestrictionState();
        var player = java.util.UUID.randomUUID();
        round.died(player);
        var first = new Fixture();
        first.flags.set(SOURCE, round.hidden(player, true), round.deathNumber(player));
        assertTrue(first.flags.includes(SOURCE));
        assertTrue(round.exempt(player));
        first.flags.set(SOURCE, round.hidden(player, true), round.deathNumber(player));
        assertTrue(first.flags.hidden(true), "the upstream penalty still applies");
        var replacement = new Fixture();
        round.died(player);
        replacement.flags.set(SOURCE, round.hidden(player, true), round.deathNumber(player));
        assertFalse(replacement.flags.hidden(false));
        assertEquals(0, replacement.syncs);
        round.revived(player);
        round.died(player);
        for (int owners : new int[]{2, 1, 0}) {
            replacement.flags.set(SOURCE, round.hidden(player, owners > 0), round.deathNumber(player));
            assertEquals(owners > 0, replacement.flags.hidden(false));
            assertTrue(replacement.flags.hidden(true));
        }
        assertEquals(2, replacement.syncs);
    }

    @Test void unchangedReconciliationSendsNoRepeatedPackets() {
        var server = new Fixture();
        server.flags.set(SOURCE, true);
        for (int i = 0; i < 300; i++) server.flags.set(SOURCE, true);
        assertEquals(1, server.syncs);
        server.flags.set(SOURCE, false);
        assertEquals(2, server.syncs);
    }

    @Test void clearingPacketReplacesClientHiddenStateAndLeavesUpstreamFieldsIntact() throws Exception {
        var server = new Fixture();
        var client = new Fixture();
        CompoundTag packet = new CompoundTag();
        packet.putLong("penaltyExpiry", 900);
        packet.putBoolean("chatEnabled", false);
        server.flags.write(packet);
        CompoundTag before = packet.copy();
        server.flags.set(SOURCE, true);
        server.flags.write(packet);
        client.flags.read(packet);
        assertTrue(client.flags.hidden(false));
        server.flags.set(SOURCE, false);
        server.flags.write(packet);
        client.flags.read(packet);
        assertFalse(client.flags.hidden(false));
        assertTrue(client.flags.hidden(true), "Conspirator/timer/camera penalties still control the same visibility gate");
        assertEquals(before, packet);
    }

    @Test void missingFlagAlsoClearsPreviousClientState() throws Exception {
        var client = new Fixture();
        client.flags.set(SOURCE, true);
        client.flags.read(new CompoundTag());
        assertFalse(client.flags.hidden(false));
    }

    @Test void untimedLustAndConspiratorSurviveClockSkewAndReleaseIndependently() {
        String conspirator = "noellesroles:conspirator_identity_hidden";
        IdentityRestrictions.register(conspirator);
        var server = new Fixture();
        var client = new Fixture();
        server.flags.set(SOURCE, true, 1);
        server.flags.set(conspirator, true);
        var packet = new CompoundTag();
        server.flags.write(packet, 2000L);
        client.flags.read(packet, 9000L);
        assertEquals(-1L, client.flags.remainingTicks(99000L));
        for (String first : new String[] {conspirator, SOURCE}) {
            server.flags.set(first, false);
            server.flags.write(packet, 80000L);
            client.flags.read(packet, 90000L);
            assertTrue(client.flags.hidden(false, 99000L));
            server.flags.set(first, true);
        }
        server.flags.set(conspirator, false);
        server.flags.set(SOURCE, false);
        server.flags.write(packet);
        client.flags.read(packet);
        assertFalse(client.flags.hidden(false));
    }
}
