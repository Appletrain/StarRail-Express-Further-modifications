package com.habitrain.core.role.extension;

import io.wifi.starrailexpress.api.NormalRole;
import io.wifi.starrailexpress.api.SRERole;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreRoleAutoResetRegressionTest {

    @Test
    void disableUpstreamAutoResetTurnsOffAutoResetOnDefaultRoles() {
        SRERole greedLike = new NormalRole(
                ResourceLocation.parse("habitrain_core:test_greed"),
                0xFFC8A014, false, false, SRERole.MoodType.REAL, 100, true);
        assertTrue(greedLike.isAutoReset(), "SRERole defaults autoReset to true");

        CoreRoleExtensionProvider.disableUpstreamAutoReset(greedLike, null);

        assertFalse(greedLike.isAutoReset(),
                "Roles initialized by v2 onAssigned hooks must disable upstream autoReset to avoid double init()");
    }

    @Test
    void roleCatalogDefaultsDoNotReplaceUnmodifiedRoleData() {
        var bridge = new RoleExtensionServiceImpl();
        var role = new NormalRole(ResourceLocation.parse("habitrain_core:catalog_probe"),
                0xFFC8A014, false, false, SRERole.MoodType.REAL, 100, true);
        var text = net.minecraft.network.chat.Component.literal("test");
        org.junit.jupiter.api.Assertions.assertSame(text, bridge.description(role, text, true));
        org.junit.jupiter.api.Assertions.assertNull(bridge.displayName(role));
        org.junit.jupiter.api.Assertions.assertNull(bridge.initialItems(role, null));
        assertFalse(bridge.hasSimpleDescription(role));
    }

    @Test
    void upstreamInstinctCacheIsConcurrentBeforeAnyClientCallbacks() throws Exception {
        var node = new org.objectweb.asm.tree.ClassNode();
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream("io/wifi/starrailexpress/client/SREClient.class")) {
            assertNotNull(in);
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG);
        }
        var init = node.methods.stream().filter(method -> method.name.equals("<clinit>")).findFirst().orElseThrow();
        for (var insn : init.instructions) {
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode field
                    && field.getOpcode() == Opcodes.PUTSTATIC && field.name.equals("cachedHighLightMap")) {
                var factory = org.junit.jupiter.api.Assertions.assertInstanceOf(
                        org.objectweb.asm.tree.MethodInsnNode.class, field.getPrevious());
                org.junit.jupiter.api.Assertions.assertEquals("java/util/concurrent/ConcurrentHashMap", factory.owner);
                return;
            }
        }
        org.junit.jupiter.api.Assertions.fail("cachedHighLightMap initializer missing");
    }
}
