package com.habitrain.core.client.gui;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TicketShopCooldownContractTest {

    @Test
    void ticketShopRendererUsesIndependentShopCooldownInsteadOfItemUsageCooldown() throws Exception {
        List<String> renderItemCalls = new ArrayList<>();
        List<String> renderTooltipCalls = new ArrayList<>();
        boolean[] hasHotbarResolver = {false};

        try (InputStream in = getClass().getClassLoader().getResourceAsStream(
                "com/habitrain/core/client/gui/TicketShopRenderer.class")) {
            assertNotNull(in, "TicketShopRenderer.class must exist on test classpath");
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    if ("resolveRemainingCooldownSeconds".equals(name)) {
                        hasHotbarResolver[0] = true;
                        return null;
                    }
                    if (!"renderItem".equals(name) && !"renderTooltip".equals(name)) {
                        return null;
                    }
                    List<String> target = "renderItem".equals(name) ? renderItemCalls : renderTooltipCalls;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isItf) {
                            target.add(owner + "." + mName);
                        }
                    };
                }
            }, 0);
        }

        assertTrue(hasHotbarResolver[0], "resolveRemainingCooldownSeconds must remain public for hotbar tooltips");

        assertTrue(renderItemCalls.contains("io/wifi/starrailexpress/cca/SREPlayerShopComponent.getShopCooldownPercent"),
                "renderItem must read shop cooldown percent from SREPlayerShopComponent");
        assertTrue(renderItemCalls.contains("io/wifi/starrailexpress/cca/SREPlayerShopComponent.getShopCooldownRemainingSeconds"),
                "renderItem must read shop cooldown seconds from SREPlayerShopComponent");
        assertFalse(renderItemCalls.stream().anyMatch(c -> c.endsWith("/ItemCooldowns.getCooldownPercent")),
                "renderItem must not bind directly to vanilla ItemCooldowns: " + renderItemCalls);
        assertFalse(renderItemCalls.stream().anyMatch(c -> c.endsWith("/GuiGraphics.renderItemDecorations")),
                "renderItem must not call renderItemDecorations (which draws vanilla item usage cooldown wipe): " + renderItemCalls);

        assertTrue(renderTooltipCalls.contains("io/wifi/starrailexpress/client/util/TMMItemTooltips.withShopTooltipContext"),
                "renderTooltip must wrap item tooltip lookup in TMMItemTooltips.withShopTooltipContext");
        assertTrue(renderTooltipCalls.contains("io/wifi/starrailexpress/cca/SREPlayerShopComponent.getShopCooldownPercent"),
                "renderTooltip must read shop cooldown percent from SREPlayerShopComponent");
        assertFalse(renderTooltipCalls.stream().anyMatch(c -> c.endsWith("/ItemCooldowns.getCooldownPercent")),
                "renderTooltip must not read vanilla ItemCooldowns directly: " + renderTooltipCalls);
    }
}
