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
 * alive pure-killer (+5 only for alive pure killers, excluding dead and killer neutrals)
 * and Mime Killer full-block rules.
 */
class KillerTeamTaskRewardContractTest {

    @Test
    void onlyKillersTriggerAndReceiveSharedRewardsAndMimeGateIsRegistered() throws Exception {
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
        boolean killerGuardsIncome = false;
        for (AbstractInsnNode insn : apply.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals("io/wifi/starrailexpress/api/SRERole")) {
                roleChecks.add(call.name);
                if (call.name.equals("isKiller") && insn.getNext() instanceof JumpInsnNode guard
                        && guard.getOpcode() == Opcodes.IFEQ) {
                    for (AbstractInsnNode step = guard.getNext(); step != null && step != guard.label; step = step.getNext()) {
                        if (step instanceof FieldInsnNode f && f.name.equals("killerTaskIncome")) {
                            killerGuardsIncome = true;
                            break;
                        }
                    }
                }
            }
        }
        assertEquals(List.of("isKiller", "isInnocent", "isNeutrals"), roleChecks,
                "Killer neutrals must reach the personal reward branch on their own tasks");
        assertTrue(killerGuardsIncome,
                "killerTaskIncome must be guarded by role.isKiller()");

        boolean recipientChecksAliveAndKiller = false;
        boolean recipientCallsKillerTeam = false;
        for (MethodNode m : node.methods) {
            if (!m.name.startsWith("lambda$applyCustomGoldReward")) continue;
            boolean checksAlive = false;
            boolean checksKiller = false;
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof MethodInsnNode call) {
                    if (call.name.equals("isPlayerAliveAndSurvival")) checksAlive = true;
                    if (call.owner.equals("io/wifi/starrailexpress/api/SRERole")) {
                        if (call.name.equals("isKiller")) checksKiller = true;
                        if (call.name.equals("isKillerTeam")) recipientCallsKillerTeam = true;
                    }
                }
            }
            if (checksAlive && checksKiller) {
                recipientChecksAliveAndKiller = true;
            }
        }
        assertTrue(recipientChecksAliveAndKiller,
                "QuestRewardHooks recipient loop must require isPlayerAliveAndSurvival && isKiller");
        assertFalse(recipientCallsKillerTeam,
                "QuestRewardHooks recipient loop must not pay killer neutrals via isKillerTeam");
    }

    @Test
    void minigameRewardHooksKeepPersonalGoldForKillerNeutrals() throws Exception {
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
        assertTrue(callsIsKiller, "Killers must skip personal gold when triggering the team reward");
        assertFalse(callsIsKillerTeam, "Killer neutrals must remain eligible for personal minigame gold");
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
