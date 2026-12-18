package com.habitrain.core.client.mixin;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static org.junit.jupiter.api.Assertions.*;

class TrainRenderDisconnectCompatibilityTest {
    @Test
    void nativeTrainReadsGuardClearedClientComponents() throws Exception {
        var client = read("io/wifi/starrailexpress/client/SREClient");
        var wheel = read("io/wifi/starrailexpress/client/render/block_entity/WheelBlockEntityRenderer");
        checkGuard(client, "getTrainSpeed", "getSpeed");
        checkGuard(client, "isTrainMoving", "isRunning");
        checkGuard(client, "isTrainMoving", "getSpeed");
        checkGuard(wheel, "render", "getTime");
    }

    private static void checkGuard(ClassNode target, String method, String name) {
        int calls = 0;
        for (var candidate : target.methods) {
            if (!candidate.name.equals(method)) continue;
            boolean guarded = false;
            for (var insn : candidate.instructions) {
                if (insn.getOpcode() == Opcodes.IFNULL || insn.getOpcode() == Opcodes.IFNONNULL) guarded = true;
                if (insn instanceof MethodInsnNode call && call.name.equals(name)) {
                    assertTrue(guarded, method + " must handle disconnect before " + name);
                    calls++;
                }
            }
        }
        assertEquals(1, calls, target.name + "." + method + "->" + name);
    }

    private static ClassNode read(String name) throws Exception {
        try (var stream = TrainRenderDisconnectCompatibilityTest.class.getClassLoader()
                .getResourceAsStream(name + ".class")) {
            assertNotNull(stream, name);
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
