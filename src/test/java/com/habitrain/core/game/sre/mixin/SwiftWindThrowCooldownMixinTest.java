package com.habitrain.core.game.sre.mixin;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;

import static org.junit.jupiter.api.Assertions.*;

class SwiftWindThrowCooldownMixinTest {
    @Test
    void selectorMatchesExactlyTheRegisteredThrowReceiverInTheActualDependency() throws Exception {
        String descriptor = "(Lorg/agmas/noellesroles/packet/TryThrowItemPacket;"
                + "Lnet/fabricmc/fabric/api/networking/v1/ServerPlayNetworking$Context;)V";
        var upstream = new ClassNode();
        try (var stream = getClass().getClassLoader().getResourceAsStream(
                "org/agmas/noellesroles/init/ModPacketsReciever.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(upstream, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var matches = upstream.methods.stream()
                .filter(method -> descriptor.equals(method.desc))
                .toList();
        assertEquals(1, matches.size(), "Injection must match exactly one upstream receiver");
        var receiver = matches.getFirst();
        assertTrue((receiver.access & Opcodes.ACC_STATIC) != 0);
        int dispatch = -1, consume = -1, cooldown = -1;
        for (var operation : receiver.instructions) {
            if (!(operation instanceof org.objectweb.asm.tree.MethodInsnNode call)) continue;
            if (call.name.equals("melee")) {
                assertEquals(-1, dispatch);
                dispatch = receiver.instructions.indexOf(call);
            }
            if (consume < 0 && call.name.equals("shrink")) consume = receiver.instructions.indexOf(call);
            if (call.name.equals("resolvedCooldownTicks")) cooldown = receiver.instructions.indexOf(call);
        }
        assertTrue(dispatch >= 0 && dispatch < consume && dispatch < cooldown);
        int references = 0;
        for (var method : upstream.methods) {
            if (!method.name.equals("registerPackets")) continue;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof InvokeDynamicInsnNode dynamic)) continue;
                for (var argument : dynamic.bsmArgs) {
                    if (argument instanceof Handle handle && handle.getOwner().equals(upstream.name)
                            && handle.getName().equals(receiver.name) && handle.getDesc().equals(receiver.desc)) {
                        references++;
                    }
                }
            }
        }
        assertEquals(1, references, "Matched receiver must be wired into packet registration");
    }
}
