package com.habitrain.core.game.sre.rest;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Pure reconnect-table policy for the rest area. Does not construct a MinecraftServer.
 */
class EliminatedRestAreaServiceTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000c4");

    @BeforeEach
    @AfterEach
    void reset() {
        EliminatedRestAreaService.resetTablesForTest();
    }

    @Test
    void disconnectDropsRestAndPromptButKeepsEliminated() {
        EliminatedRestAreaService.seedDisconnectFixture(PLAYER, Level.OVERWORLD);

        EliminatedRestAreaService.handleDisconnect(PLAYER);

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER),
                "ELIMINATED_PLAYERS must survive disconnect for same-round re-entry");
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertFalse(EliminatedRestAreaService.hasTransientDisconnectState(PLAYER));
    }

    @Test
    void joinFromLobbyKeepsEliminatedAndDoesNotTreatUnknownWorldAsEnded() {
        EliminatedRestAreaService.seedDisconnectFixture(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.handleDisconnect(PLAYER);

        EliminatedRestAreaService.applyJoinReconnect(PLAYER, false, false, false, true);

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
    }

    @Test
    void joinDropsStaleRestKeyWhenMatchWorldIsGone() {
        EliminatedRestAreaService.seedDisconnectFixture(PLAYER, Level.OVERWORLD);

        EliminatedRestAreaService.applyJoinReconnect(PLAYER, true, false, true, true);

        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertFalse(EliminatedRestAreaService.hasEliminated(PLAYER),
                "ended/missing match must not leave a stale elimination entry");
    }

    @Test
    void joinDoesNotRestoreRestOccupancyWhenMatchStillRuns() {
        EliminatedRestAreaService.seedDisconnectFixture(PLAYER, Level.OVERWORLD);

        EliminatedRestAreaService.applyJoinReconnect(PLAYER, true, true, false, true);

        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER),
                "JOIN must not auto-restore rest occupancy");
        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
    }

    @Test
    void joinDropsEliminatedWhenCurrentMatchWorldIsKnownStopped() {
        EliminatedRestAreaService.seedDisconnectFixture(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.handleDisconnect(PLAYER);

        EliminatedRestAreaService.applyJoinReconnect(PLAYER, false, false, true, true);

        assertFalse(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
    }

    @Test
    void finishUpstreamRevivalWithoutPrepareDoesNotDropEliminated() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);

        assertFalse(EliminatedRestAreaService.completeUpstreamRevival(PLAYER));

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertTrue(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertFalse(EliminatedRestAreaService.isMarkedReviving(PLAYER));
    }

    @Test
    void finishUpstreamRevivalOnEliminatedSpectatorDoesNotDropEliminated() {
        EliminatedRestAreaService.markEliminated(PLAYER);

        assertFalse(EliminatedRestAreaService.beginUpstreamRevival(PLAYER));
        assertFalse(EliminatedRestAreaService.completeUpstreamRevival(PLAYER));

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
    }

    @Test
    void prepareThenFinishDropsRestAndEliminated() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);

        assertTrue(EliminatedRestAreaService.beginUpstreamRevival(PLAYER));
        assertTrue(EliminatedRestAreaService.isMarkedReviving(PLAYER));
        assertTrue(EliminatedRestAreaService.completeUpstreamRevival(PLAYER));

        assertFalse(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertFalse(EliminatedRestAreaService.isMarkedReviving(PLAYER));
    }

    @Test
    void enteringRestDoesNotCountAsRevival() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.seedEnteringRest(PLAYER);

        assertFalse(EliminatedRestAreaService.beginUpstreamRevival(PLAYER));
        assertFalse(EliminatedRestAreaService.isMarkedReviving(PLAYER));
        assertFalse(EliminatedRestAreaService.completeUpstreamRevival(PLAYER));

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertTrue(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
    }

    @Test
    void gameEndClearsOnlyMatchingDimension() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.seedRestingEliminated(OTHER, Level.NETHER);

        EliminatedRestAreaService.clearRoundStateForDimension(Level.OVERWORLD);

        assertFalse(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertTrue(EliminatedRestAreaService.hasEliminated(OTHER),
                "nether rester must survive overworld round clear");
        assertTrue(EliminatedRestAreaService.hasRestOccupancy(OTHER));
    }

    @Test
    void uuidOnlyEliminatedWithoutDimSurvivesOtherDimensionClear() {
        EliminatedRestAreaService.markEliminated(PLAYER);
        EliminatedRestAreaService.seedRestingEliminated(OTHER, Level.NETHER);

        EliminatedRestAreaService.clearRoundStateForDimension(Level.NETHER);

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER),
                "UUID-only markEliminated has no match dim and must not be stripped by another level");
        assertFalse(EliminatedRestAreaService.hasEliminated(OTHER));
    }

    @Test
    void disconnectKeepsEliminatedTiedToMatchAfterOccupancyDrop() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.seedRestingEliminated(OTHER, Level.NETHER);
        EliminatedRestAreaService.handleDisconnect(PLAYER);

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));

        EliminatedRestAreaService.clearRoundStateForDimension(Level.NETHER);

        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER),
                "overworld elimination must survive nether end after disconnect dropped occupancy");

        EliminatedRestAreaService.clearRoundStateForDimension(Level.OVERWORLD);
        assertFalse(EliminatedRestAreaService.hasEliminated(PLAYER),
                "overworld end must still drop elim dim after occupancy was disconnected");
    }

    @Test
    void reconnectLookupUsesRetainedOriginalDimensionAfterOccupancyWasDropped() {
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.NETHER);
        EliminatedRestAreaService.handleDisconnect(PLAYER);
        java.util.List<net.minecraft.resources.ResourceKey<Level>> lookedUp = new java.util.ArrayList<>();
        Boolean stopped = EliminatedRestAreaService.lookupOriginalMatchStopped(PLAYER, key -> {
            lookedUp.add(key);
            return key.equals(Level.OVERWORLD); // lobby stopped; original match running
        });
        assertEquals(java.util.List.of(Level.NETHER), lookedUp);
        assertEquals(Boolean.FALSE, stopped);
        EliminatedRestAreaService.applyJoinReconnect(PLAYER, false, true, Boolean.TRUE.equals(stopped), true);
        assertTrue(EliminatedRestAreaService.hasEliminated(PLAYER));
        assertNull(EliminatedRestAreaService.lookupOriginalMatchStopped(PLAYER, key -> null));
        assertEquals(Boolean.TRUE, EliminatedRestAreaService.lookupOriginalMatchStopped(PLAYER, key -> true));
    }

    @Test
    void recordedEliminatedGuardSurvivesRestDisconnectUntilRevivalOrRoundEnd() {
        assertFalse(EliminatedRestAreaService.isRecordedEliminatedInMatch(PLAYER, true));
        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);
        EliminatedRestAreaService.handleDisconnect(PLAYER);

        assertFalse(EliminatedRestAreaService.hasRestOccupancy(PLAYER));
        assertTrue(EliminatedRestAreaService.isRecordedEliminatedInMatch(PLAYER, true),
                "eliminated player must stay guarded against duplicate DISCONNECT kill after rest occupancy drops");
        assertFalse(EliminatedRestAreaService.isRecordedEliminatedInMatch(PLAYER, false));

        EliminatedRestAreaService.clearRoundStateForDimension(Level.OVERWORLD);
        assertFalse(EliminatedRestAreaService.isRecordedEliminatedInMatch(PLAYER, true));

        EliminatedRestAreaService.seedRestingEliminated(PLAYER, Level.OVERWORLD);
        assertTrue(EliminatedRestAreaService.beginUpstreamRevival(PLAYER));
        assertTrue(EliminatedRestAreaService.completeUpstreamRevival(PLAYER));
        assertFalse(EliminatedRestAreaService.isRecordedEliminatedInMatch(PLAYER, true),
                "revived player must no longer be treated as eliminated");
    }

    @Test
    void disconnectCleanupPhaseRunsAfterDefaultPhaseRegardlessOfRegistrationOrder() {
        var event = net.fabricmc.fabric.api.event.EventFactory.createArrayBacked(
                Runnable.class, listeners -> () -> {
                    for (Runnable listener : listeners) listener.run();
                });
        java.util.List<String> order = new java.util.ArrayList<>();
        // Register rest cleanup BEFORE default-phase listener (simulating habitrain_core loading before SRE).
        event.addPhaseOrdering(
                net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE,
                EliminatedRestAreaService.DISCONNECT_CLEANUP_PHASE);
        event.register(EliminatedRestAreaService.DISCONNECT_CLEANUP_PHASE, () -> order.add("rest_cleanup"));
        event.register(() -> order.add("default_disconnect"));

        event.invoker().run();

        assertEquals(java.util.List.of("default_disconnect", "rest_cleanup"), order);
    }

    @Test
    void initOrdersRestDisconnectCleanupAfterDefaultPhaseAndRestoresSpectatorBeforeDrop() throws Exception {
        var owner = new org.objectweb.asm.tree.ClassNode();
        try (var stream = EliminatedRestAreaService.class.getResourceAsStream("EliminatedRestAreaService.class")) {
            assertTrue(stream != null);
            new org.objectweb.asm.ClassReader(stream).accept(owner,
                    org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
        }
        var initMethod = owner.methods.stream().filter(m -> m.name.equals("init")).findFirst().orElseThrow();
        java.util.List<String> initCalls = new java.util.ArrayList<>();
        for (var insn : initMethod.instructions) {
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call) {
                initCalls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name + call.desc);
            }
        }
        var wrapper = new org.objectweb.asm.tree.ClassNode();
        try (var stream = com.habitrain.core.internal.ServerDisconnect.class.getResourceAsStream("ServerDisconnect.class")) {
            assertTrue(stream != null);
            new org.objectweb.asm.ClassReader(stream).accept(wrapper,
                    org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
        }
        var ordering = wrapper.methods.stream().filter(m -> m.name.equals("orderAfterDefault")).findFirst().orElseThrow();
        java.util.List<String> operations = new java.util.ArrayList<>();
        for (var insn : ordering.instructions) {
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode field) operations.add(field.name);
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call) operations.add(call.name);
        }
        assertEquals(java.util.List.of("DISCONNECT", "DEFAULT_PHASE", "addPhaseOrdering"), operations);
        int phaseOrderIdx = initCalls.indexOf(
                "ServerDisconnect.orderAfterDefault(Lnet/minecraft/resources/ResourceLocation;)V");
        int roundRegIdx = initCalls.indexOf(
                "ServerDisconnect.round(Lnet/minecraft/resources/ResourceLocation;Lnet/fabricmc/fabric/api/networking/v1/ServerPlayConnectionEvents$Disconnect;)V");
        assertTrue(phaseOrderIdx >= 0, "init() must declare DISCONNECT phase ordering: " + initCalls);
        assertTrue(roundRegIdx > phaseOrderIdx,
                "init() must register rest disconnect callback using the phase-aware ServerDisconnect.round overload: " + initCalls);

        java.util.List<String> disconnectLambdaCalls = new java.util.ArrayList<>();
        for (var method : owner.methods) {
            if (!method.name.startsWith("lambda$init$")) continue;
            java.util.List<String> calls = new java.util.ArrayList<>();
            for (var insn : method.instructions) {
                if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call) {
                    calls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name);
                }
            }
            if (calls.contains("EliminatedRestAreaService.handleDisconnect")) {
                disconnectLambdaCalls.addAll(calls);
            }
        }
        int restoreIdx = disconnectLambdaCalls.indexOf("EliminatedRestAreaService.restoreSpectatorModeOnDisconnect");
        int dropIdx = disconnectLambdaCalls.indexOf("EliminatedRestAreaService.handleDisconnect");
        assertTrue(restoreIdx >= 0 && dropIdx > restoreIdx,
                "Disconnect cleanup must restore SPECTATOR mode before dropping rest occupancy: " + disconnectLambdaCalls);
    }

    @Test
    void restAutoReturnRequiresRestingSpectatorCapableRoleWithoutExternalBlock() {
        assertTrue(EliminatedRestAreaService.canTriggerRestAutoReturn(true, false, true, true, true, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(false, false, true, true, true, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(true, true, true, true, true, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(true, false, false, true, true, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(true, false, true, false, true, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(true, false, true, true, false, false));
        assertFalse(EliminatedRestAreaService.canTriggerRestAutoReturn(true, false, true, true, true, true));
    }

    @Test
    void externalSkillBanDistinguishesRestSealFromExternalSilence() {
        assertFalse(EliminatedRestAreaService.hasExternalSkillBan(java.util.Set.of(), false));
        assertFalse(EliminatedRestAreaService.hasExternalSkillBan(java.util.Set.of("habitrain_core:rest_area"), true));
        assertTrue(EliminatedRestAreaService.hasExternalSkillBan(java.util.Set.of(), true));
        assertTrue(EliminatedRestAreaService.hasExternalSkillBan(
                java.util.Set.of("habitrain_core:rest_area", "other:silence"), true));
        assertTrue(EliminatedRestAreaService.hasExternalSkillBan(java.util.Set.of("other:silence"), true));
    }

    @Test
    void tryReturnToSpectatorForSkillPrechecksFoolAssemblyBeforeReturningToSpectator() throws Exception {
        var owner = new org.objectweb.asm.tree.ClassNode();
        try (var stream = EliminatedRestAreaService.class.getResourceAsStream("EliminatedRestAreaService.class")) {
            assertTrue(stream != null);
            new org.objectweb.asm.ClassReader(stream).accept(owner,
                    org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
        }
        var method = owner.methods.stream()
                .filter(m -> m.name.equals("tryReturnToSpectatorForSkill"))
                .findFirst()
                .orElseThrow();
        java.util.List<String> calls = new java.util.ArrayList<>();
        for (var insn : method.instructions) {
            if (insn instanceof org.objectweb.asm.tree.MethodInsnNode call) {
                calls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name);
            }
        }
        int guardIdx = calls.indexOf("EliminatedRestAreaService.canTriggerRestAutoReturn");
        int precheckIdx = calls.indexOf("TarotAssemblyManager.canStartAssemblyInLevel");
        int returnIdx = calls.indexOf("EliminatedRestAreaService.returnToSpectator");
        assertTrue(guardIdx >= 0, "tryReturnToSpectatorForSkill must call canTriggerRestAutoReturn: " + calls);
        assertTrue(precheckIdx > guardIdx, "Fool assembly precheck must run after eligibility check: " + calls);
        assertTrue(returnIdx > precheckIdx, "returnToSpectator must run only after Fool precheck passes: " + calls);
    }
}
