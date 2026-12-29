package com.habitrain.core.game.sre.task;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract tests ensuring HabiTrain Core quest & minigame reward hooks align with
 * alive killer-team (+5 incl. killer neutrals, excluding dead) and Mime Killer full-block rules.
 */
class KillerTeamTaskRewardContractTest {

    @Test
    void questRewardHooksRegisterMimeKillerMinigameGateAndUseKillerTeam() throws Exception {
        ClassNode node = readClass("com/habitrain/core/game/sre/task/QuestRewardHooks");

        MethodNode register = findMethod(node, "register");
        boolean referencesMinigameGate = false;
        for (AbstractInsnNode insn : register.instructions) {
            if (insn instanceof FieldInsnNode f
                    && f.owner.equals("io/wifi/starrailexpress/contract/economy/QuestEvents")
                    && f.name.equals("ALLOW_KILLER_MINIGAME_REWARD")) {
                referencesMinigameGate = true;
            }
        }
        assertTrue(referencesMinigameGate,
                "QuestRewardHooks.register must register Mime Killer gate on ALLOW_KILLER_MINIGAME_REWARD");

        MethodNode apply = findMethod(node, "applyCustomGoldReward");
        List<String> roleChecks = new ArrayList<>();
        boolean killerTeamGuardsIncome = false;
        for (AbstractInsnNode insn : apply.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("io/wifi/starrailexpress/api/SRERole")) {
                roleChecks.add(call.name);
                if (call.name.equals("isKillerTeam") && insn.getNext() instanceof JumpInsnNode guard
                        && guard.getOpcode() == Opcodes.IFEQ) {
                    for (AbstractInsnNode step = guard.getNext(); step != null && step != guard.label; step = step.getNext()) {
                        if (step instanceof FieldInsnNode f && f.name.equals("killerTaskIncome")) {
                            killerTeamGuardsIncome = true;
                            break;
                        }
                    }
                }
            }
        }
        assertFalse(roleChecks.isEmpty(), "applyCustomGoldReward must inspect SRERole faction");
        assertEquals("isKillerTeam", roleChecks.getFirst(),
                "applyCustomGoldReward must check isKillerTeam() BEFORE isInnocent()/isNeutrals() so killer neutrals share +5");
        assertTrue(killerTeamGuardsIncome,
                "killerTaskIncome must be guarded by role.isKillerTeam()");

        boolean recipientChecksAliveAndKillerTeam = false;
        for (MethodNode m : node.methods) {
            if (!m.name.startsWith("lambda$applyCustomGoldReward")) continue;
            boolean checksAlive = false;
            boolean checksKillerTeam = false;
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof MethodInsnNode call) {
                    if (call.name.equals("isPlayerAliveAndSurvival")) checksAlive = true;
                    if (call.owner.equals("io/wifi/starrailexpress/api/SRERole") && call.name.equals("isKillerTeam")) {
                        checksKillerTeam = true;
                    }
                }
            }
            if (checksAlive && checksKillerTeam) {
                recipientChecksAliveAndKillerTeam = true;
            }
        }
        assertTrue(recipientChecksAliveAndKillerTeam,
                "QuestRewardHooks recipient loop must require isPlayerAliveAndSurvival && isKillerTeam");
    }

    @Test
    void minigameRewardHooksSkipAllKillerTeamMembers() throws Exception {
        ClassNode node = readClass("com/habitrain/core/game/sre/task/MinigameRewardHooks");
        MethodNode apply = findMethod(node, "apply");
        boolean callsIsKillerTeam = false;
        boolean callsIsKiller = false;
        for (AbstractInsnNode insn : apply.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("io/wifi/starrailexpress/api/SRERole")) {
                if (call.name.equals("isKillerTeam")) callsIsKillerTeam = true;
                if (call.name.equals("isKiller")) callsIsKiller = true;
            }
        }
        assertTrue(callsIsKillerTeam,
                "MinigameRewardHooks.apply must skip personal gold reward for all killer-team members (including killer neutrals)");
        assertFalse(callsIsKiller,
                "MinigameRewardHooks.apply must not restrict skip check to isKiller()");
    }

    private static ClassNode readClass(String internalName) throws Exception {
        Path path = Path.of("build/classes/java/main", internalName + ".class");
        assertTrue(Files.exists(path), "Compiled class missing: " + path);
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(path)).accept(node, 0);
        return node;
    }

    private static MethodNode findMethod(ClassNode node, String name) {
        return node.methods.stream()
                .filter(m -> m.name.equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Method not found: " + node.name + "#" + name));
    }
}
