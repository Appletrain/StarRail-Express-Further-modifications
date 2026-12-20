package com.habitrain.core.internal;

import com.habitrain.core.game.sre.match.SingleMatchGate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerDisconnectTest {
    @Test void cleanupSurvivesPhaseChangesOnlyWithinItsOwnMatch() {
        var gate = new SingleMatchGate();
        var lobby = gate.snapshot();
        assertTrue(ServerDisconnect.owns(gate, lobby, true));
        assertTrue(gate.vote("a"));
        assertFalse(ServerDisconnect.owns(gate, lobby, true));
        var first = gate.snapshot();
        assertTrue(gate.start("a"));
        gate.transition("a", SingleMatchGate.Phase.RUNNING);
        assertTrue(ServerDisconnect.owns(gate, first, true));
        gate.release("a");
        assertFalse(ServerDisconnect.owns(gate, first, true));
        assertFalse(ServerDisconnect.owns(gate, lobby, true));
        assertTrue(gate.start("a"));
        assertFalse(ServerDisconnect.owns(gate, first, true));
        assertTrue(ServerDisconnect.owns(gate, first, false));
    }

    @Test void serverResetInvalidatesBothKindsOfCleanup() {
        var gate = new SingleMatchGate();
        assertTrue(gate.start("a"));
        var first = gate.snapshot();
        gate.reset();
        assertTrue(gate.start("a"));
        assertFalse(ServerDisconnect.owns(gate, first, true));
        assertFalse(ServerDisconnect.owns(gate, first, false));
    }
}
