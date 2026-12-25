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

    @Test void phaseAwareRoundRegistrationForwardsPhaseToFabricEvent() throws Exception {
        var owner = new org.objectweb.asm.tree.ClassNode();
        try (var stream = ServerDisconnect.class.getResourceAsStream("ServerDisconnect.class")) {
            assertNotNull(stream);
            new org.objectweb.asm.ClassReader(stream).accept(owner,
                    org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
        }
        var registerMethod = owner.methods.stream()
                .filter(m -> m.name.equals("register")
                        && m.desc.startsWith("(Lnet/minecraft/resources/ResourceLocation;"))
                .findFirst()
                .orElseThrow();
        boolean callsPhaseRegister = false;
        for (var insn : registerMethod.instructions) {
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call
                    && call.owner.equals("net/fabricmc/fabric/api/event/Event")
                    && call.name.equals("register")
                    && call.desc.equals("(Lnet/minecraft/resources/ResourceLocation;Ljava/lang/Object;)V")) {
                callsPhaseRegister = true;
            }
        }
        assertTrue(callsPhaseRegister, "ServerDisconnect.register must forward phase to Event.register(ResourceLocation, T)");
    }
}
