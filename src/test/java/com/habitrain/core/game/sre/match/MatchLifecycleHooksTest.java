package com.habitrain.core.game.sre.match;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MatchLifecycleHooksTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000d5");
    private static final ResourceLocation DISCONNECT = ResourceLocation.fromNamespaceAndPath("starrailexpress", "disconnected");
    private static final ResourceLocation GENERIC = ResourceLocation.fromNamespaceAndPath("starrailexpress", "generic");
    private static final ResourceLocation KNIFE = ResourceLocation.fromNamespaceAndPath("starrailexpress", "knife_stab");

    @Test
    void disconnectKillGuardBlocksOnlyRecordedEliminatedPlayersInRunningMatch() {
        assertEquals(DISCONNECT, MatchLifecycleHooks.DISCONNECT_DEATH_REASON);
        assertTrue(MatchLifecycleHooks.shouldBlockDisconnectKill(PLAYER, DISCONNECT, true));
        assertFalse(MatchLifecycleHooks.shouldBlockDisconnectKill(PLAYER, DISCONNECT, false));
        assertFalse(MatchLifecycleHooks.shouldBlockDisconnectKill(PLAYER, GENERIC, true));
        assertFalse(MatchLifecycleHooks.shouldBlockDisconnectKill(PLAYER, KNIFE, true));
        assertFalse(MatchLifecycleHooks.shouldBlockDisconnectKill(PLAYER, null, true));
        assertFalse(MatchLifecycleHooks.shouldBlockDisconnectKill(null, DISCONNECT, true));
    }

    @Test
    void beforeKillGuardChecksDisconnectBeforeForcedEarlyReturn() throws Exception {
        ClassNode owner = new ClassNode();
        try (var stream = MatchLifecycleHooks.class.getResourceAsStream("MatchLifecycleHooks.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var guardMethod = owner.methods.stream()
                .filter(m -> m.name.equals("guardWeapons"))
                .findFirst()
                .orElseThrow();
        List<String> calls = new ArrayList<>();
        for (var insn : guardMethod.instructions) {
            if (insn instanceof MethodInsnNode call) {
                calls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name);
            }
        }
        int elimCheckIdx = calls.indexOf("EliminatedRestAreaService.isRecordedEliminatedInRunningMatch");
        int blockCheckIdx = calls.indexOf("MatchLifecycleHooks.shouldBlockDisconnectKill");
        int forcedIdx = calls.indexOf("PlayerEliminationEvents$Kill.forced");
        assertTrue(elimCheckIdx >= 0, "guardWeapons must query EliminatedRestAreaService.isRecordedEliminatedInRunningMatch: " + calls);
        assertTrue(blockCheckIdx > elimCheckIdx, "guardWeapons must evaluate shouldBlockDisconnectKill: " + calls);
        assertTrue(forcedIdx > blockCheckIdx,
                "Disconnect guard must execute BEFORE forced-kill bypass so forceKillPlayer(..., DISCONNECT) is covered: " + calls);
    }

    @Test
    void registerWiresReturnFromRestForSkillContractEvent() throws Exception {
        ClassNode owner = new ClassNode();
        try (var stream = MatchLifecycleHooks.class.getResourceAsStream("MatchLifecycleHooks.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var registerMethod = owner.methods.stream()
                .filter(m -> m.name.equals("register"))
                .findFirst()
                .orElseThrow();
        boolean foundEvent = false;
        for (var insn : registerMethod.instructions) {
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode field
                    && field.owner.endsWith("/PlayerEliminationEvents")
                    && field.name.equals("RETURN_FROM_REST_FOR_SKILL")) {
                foundEvent = true;
                break;
            }
        }
        assertTrue(foundEvent, "MatchLifecycleHooks.register must register RETURN_FROM_REST_FOR_SKILL");
    }
}
