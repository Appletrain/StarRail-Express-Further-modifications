package com.habitrain.core.game.sre.role.skill;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 防止 {@link MikeCodeEditSkill} 在 {@code RoleChangeApi.transform(...)} 已通过
 * {@code ModdedRoleAssigned -> RoleAssignmentService.assign(...)} 发放初始道具后，
 * 再次手动调用 {@code RoleInitialItems.addInitialItemsForRole(...)} 导致初始道具双倍发放。
 */
final class MikeCodeEditSkillContractTest {

    @Test
    void doesNotDoubleGrantInitialItemsAfterRoleChangeApiTransform() throws IOException {
        List<String> calls = collectMethodCalls("com/habitrain/core/game/sre/role/skill/MikeCodeEditSkill.class");
        assertTrue(
                calls.contains("com/habitrain/core/api/role/v3/RoleChangeApi#transform"),
                "MikeCodeEditSkill 必须通过 RoleChangeApi#transform 执行改职");
        assertFalse(
                calls.contains("org/agmas/noellesroles/init/RoleInitialItems#addInitialItemsForRole"),
                "RoleChangeApi#transform 已自动发放目标职业初始道具，MikeCodeEditSkill 不得再次调用 RoleInitialItems#addInitialItemsForRole");
    }

    private static List<String> collectMethodCalls(String classResource) throws IOException {
        List<String> calls = new ArrayList<>();
        try (InputStream in = MikeCodeEditSkillContractTest.class.getClassLoader().getResourceAsStream(classResource)) {
            assertNotNull(in, "Missing compiled class resource: " + classResource);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String methodName, String desc, boolean isInterface) {
                            calls.add(owner + "#" + methodName);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return calls;
    }
}
