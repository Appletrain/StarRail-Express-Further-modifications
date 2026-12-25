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
        List<String> purchaseAllowedCalls = new ArrayList<>();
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
                    if (!"renderItem".equals(name) && !"renderTooltip".equals(name)
                            && !"isPurchaseAllowed".equals(name)) {
                        return null;
                    }
                    List<String> target = "renderItem".equals(name)
                            ? renderItemCalls
                            : ("renderTooltip".equals(name) ? renderTooltipCalls : purchaseAllowedCalls);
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

        assertTrue(renderTooltipCalls.contains("io/wifi/starrailexpress/api/CoinDisplayApi.isMasked"),
                "Check display permission before printing balance, projected funds or a shortfall");
        assertTrue(renderTooltipCalls.stream().anyMatch(call -> call.endsWith("/TicketShopRenderer.canAfford")),
                "Masked wallets still use the real price check");
        assertTrue(renderTooltipCalls.contains("io/wifi/starrailexpress/client/util/TMMItemTooltips.withShopTooltipContext"),
                "renderTooltip must wrap item tooltip lookup in TMMItemTooltips.withShopTooltipContext");
        assertTrue(renderTooltipCalls.contains("io/wifi/starrailexpress/cca/SREPlayerShopComponent.getShopCooldownPercent"),
                "renderTooltip must read shop cooldown percent from SREPlayerShopComponent");
        assertFalse(renderTooltipCalls.stream().anyMatch(c -> c.endsWith("/ItemCooldowns.getCooldownPercent")),
                "renderTooltip must not read vanilla ItemCooldowns directly: " + renderTooltipCalls);

        assertTrue(purchaseAllowedCalls.contains("io/wifi/starrailexpress/cca/SREPlayerShopComponent.isShopOnCooldown"),
                "isPurchaseAllowed must check shop cooldown via SREPlayerShopComponent.isShopOnCooldown");
        assertFalse(purchaseAllowedCalls.stream().anyMatch(c -> c.endsWith("/ItemCooldowns.getCooldownPercent")),
                "isPurchaseAllowed must not read vanilla ItemCooldowns directly: " + purchaseAllowedCalls);
    }

    @Test
    void cooldownCountdownTextRendersAboveItemDepthPlane() throws Exception {
        assertTrue(TicketShopRenderer.ITEM_OVERLAY_TEXT_Z >= 200.0f && TicketShopRenderer.ITEM_OVERLAY_TEXT_Z < 210.0f,
                "ITEM_OVERLAY_TEXT_Z must sit above renderItem (150) and below tray/docket overlays (210+)");

        List<Float> postItemTranslateZs = new ArrayList<>();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(
                "com/habitrain/core/client/gui/TicketShopRenderer.class")) {
            assertNotNull(in, "TicketShopRenderer.class must exist on test classpath");
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                 String signature, String[] exceptions) {
                    if (!"renderItem".equals(name)) {
                        return null;
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        boolean seenRenderItem;
                        Float lastFloatConst;

                        @Override
                        public void visitInsn(int opcode) {
                            if (opcode == Opcodes.FCONST_0) {
                                lastFloatConst = 0.0f;
                            } else if (opcode == Opcodes.FCONST_1) {
                                lastFloatConst = 1.0f;
                            } else if (opcode == Opcodes.FCONST_2) {
                                lastFloatConst = 2.0f;
                            }
                        }

                        @Override
                        public void visitLdcInsn(Object value) {
                            if (value instanceof Float f) {
                                lastFloatConst = f;
                            }
                        }

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isItf) {
                            if (owner.endsWith("/GuiGraphics") && "renderItem".equals(mName)) {
                                seenRenderItem = true;
                            } else if (seenRenderItem && owner.endsWith("/PoseStack")
                                    && "translate".equals(mName) && "(FFF)V".equals(mDesc)
                                    && lastFloatConst != null) {
                                postItemTranslateZs.add(lastFloatConst);
                            }
                            lastFloatConst = null;
                        }
                    };
                }
            }, 0);
        }

        long elevatedTranslates = postItemTranslateZs.stream().filter(z -> z >= 200.0f).count();
        assertTrue(elevatedTranslates >= 2,
                "Both stack-count badge and cooldown text after renderItem must translate Z >= 200.0f, found: "
                        + postItemTranslateZs);
    }
}
