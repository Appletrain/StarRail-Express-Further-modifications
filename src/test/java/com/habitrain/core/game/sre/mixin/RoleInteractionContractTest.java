package com.habitrain.core.game.sre.mixin;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RoleInteractionContractTest {
    private static final String NOISEMAKER =
            "org/agmas/noellesroles/game/roles/innocence/noise_maker/NoiseMakerPlayerComponent";

    @Test
    void upstreamUsesSingleGuardsForShockwaveAndTheft() throws Exception {
        ClassNode upstream = readClass(NOISEMAKER);
        assertEquals(1, countRule(upstream, "useAbility", "ALLOW_SHOCKWAVE_PUSH"));
        assertEquals(1, countCalls(upstream, "useAbility", "Lnet/minecraft/world/entity/player/Player;push(DDD)V"));
        assertEquals(1, countCalls(upstream, "useAbility", "L" + NOISEMAKER
                + ";markShockwavePushed(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;)V"));
        ClassNode thief = readClass("org/agmas/noellesroles/game/roles/neutral/thief/ThiefPlayerComponent");
        assertEquals(1, countRule(thief, "canStealItem", "ALLOW_THEFT"));
        assertEquals(1, countRule(thief, "stealItem", "PREPARE_STOLEN_STACK"));
    }

    private static int countRule(ClassNode node, String methodName, String rule) {
        int count = 0;
        for (var method : node.methods) {
            if (!method.name.equals(methodName)) continue;
            for (var instruction : method.instructions) {
                if (instruction instanceof FieldInsnNode field && field.name.equals(rule)
                        && field.owner.equals("io/wifi/starrailexpress/contract/match/PlayerRuleEvents")) count++;
            }
        }
        return count;
    }

    @Test
    void slothWakeAlertsWithoutTheNoisemakerShockwave() throws Exception {
        ClassNode sloth = readClass("com/habitrain/core/game/sre/role/sins/component/SlothComponent");
        assertEquals(0, countCalls(sloth, "wakeFromShieldBreak", "L" + NOISEMAKER + ";useAbility()V"));
        assertEquals(1, countCalls(sloth, "wakeFromShieldBreak",
                "Lnet/minecraft/server/level/ServerPlayer;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;)Z"));
        assertEquals(1, countCalls(sloth, "wakeFromShieldBreak",
                "Lnet/minecraft/server/level/ServerLevel;playSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V"));
    }

    private static ClassNode readClass(String name) throws Exception {
        try (InputStream stream = RoleInteractionContractTest.class.getClassLoader()
                .getResourceAsStream(name + ".class")) {
            assertNotNull(stream, name);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static int countCalls(ClassNode node, String methodName, String target) {
        int count = 0;
        for (var method : node.methods) {
            if (!method.name.equals(methodName)) continue;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call
                        && target.equals("L" + call.owner + ";" + call.name + call.desc)) count++;
            }
        }
        return count;
    }
}
