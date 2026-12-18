package com.habitrain.core.game.sre.task;

import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ExerciseTaskBlocksTest {

    @Test
    void deadCoralFamilyIsExerciseFloor() {
        assumeBlocks();
        assertTrue(ExerciseTaskBlocks.isExerciseFloor(Blocks.DEAD_TUBE_CORAL_BLOCK));
        assertTrue(ExerciseTaskBlocks.isExerciseFloor(Blocks.DEAD_BRAIN_CORAL_BLOCK));
        assertTrue(ExerciseTaskBlocks.isExerciseFloor(Blocks.DEAD_BUBBLE_CORAL_BLOCK));
        assertTrue(ExerciseTaskBlocks.isExerciseFloor(Blocks.DEAD_FIRE_CORAL_BLOCK));
        assertTrue(ExerciseTaskBlocks.isExerciseFloor(Blocks.DEAD_HORN_CORAL_BLOCK));
    }

    @Test
    void blackConcreteIsNotExerciseFloor() {
        assumeBlocks();
        assertFalse(ExerciseTaskBlocks.isExerciseFloor(Blocks.BLACK_CONCRETE));
        assertFalse(ExerciseTaskBlocks.isExerciseFloor(Blocks.STONE));
        assertFalse(ExerciseTaskBlocks.isExerciseFloor(Blocks.AIR));
    }

    @Test
    void scannerBlackConcreteCheckMatchesOnlyDeadCoral() {
        assumeBlocks();
        assertTrue(ExerciseTaskBlocks.matchesVanillaBlackConcreteCheck(
                Blocks.DEAD_HORN_CORAL_BLOCK.defaultBlockState(), Blocks.BLACK_CONCRETE));
        assertFalse(ExerciseTaskBlocks.matchesVanillaBlackConcreteCheck(
                Blocks.BLACK_CONCRETE.defaultBlockState(), Blocks.BLACK_CONCRETE));
        assertFalse(ExerciseTaskBlocks.matchesVanillaBlackConcreteCheck(
                Blocks.STONE.defaultBlockState(), Blocks.BLACK_CONCRETE));
        assertTrue(ExerciseTaskBlocks.matchesVanillaBlackConcreteCheck(
                Blocks.NOTE_BLOCK.defaultBlockState(), Blocks.NOTE_BLOCK));
    }

    @Test
    void tickRemapSpoofsCoralAsBlackConcreteAndRejectsRealBlackConcrete() {
        assumeBlocks();
        assertTrue(ExerciseTaskBlocks.remapForVanillaTick(Blocks.DEAD_TUBE_CORAL_BLOCK)
                == Blocks.BLACK_CONCRETE);
        assertTrue(ExerciseTaskBlocks.remapForVanillaTick(Blocks.BLACK_CONCRETE)
                == Blocks.AIR);
        assertTrue(ExerciseTaskBlocks.remapForVanillaTick(Blocks.STONE)
                == Blocks.STONE);
    }

    private static void assumeBlocks() {
        try {
            assumeTrue(Blocks.BLACK_CONCRETE != null);
            assumeTrue(Blocks.DEAD_HORN_CORAL_BLOCK != null);
        } catch (Throwable t) {
            assumeTrue(false, "Blocks not bootstrapped");
        }
    }

    @Test
    void scanAndTickUseTheSameExerciseFloorPolicy() throws Exception {
        var scanner = readClass("org/agmas/noellesroles/utils/MapScanner");
        var task = readClass("io/wifi/starrailexpress/cca/SREPlayerTaskComponent$ExerciseTask");
        for (var entry : java.util.Map.of(scanner, "classifyState", task, "tick").entrySet()) {
            var method = entry.getKey().methods.stream().filter(m -> m.name.equals(entry.getValue()))
                    .findFirst().orElseThrow();
            int checks = 0;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call
                        && call.owner.equals("io/wifi/starrailexpress/cca/SREPlayerTaskComponent")
                        && call.name.equals("isExerciseFloor")
                        && call.desc.equals("(Lnet/minecraft/world/level/block/Block;)Z")) checks++;
            }
            assertEquals(1, checks, method.name);
        }
    }

    private static ClassNode readClass(String internalName) throws Exception {
        try (InputStream in = ExerciseTaskBlocksTest.class.getClassLoader()
                .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, internalName);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static Object annotationValue(AnnotationNode node, String key) {
        if (node.values != null) {
            for (int i = 0; i < node.values.size(); i += 2) {
                if (key.equals(node.values.get(i))) {
                    return node.values.get(i + 1);
                }
            }
        }
        return null;
    }
}
