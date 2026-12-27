package com.habitrain.core.game.sre.role;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.game.sre.role.component.MimeKillerPsychoPolicy;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests ensuring Mime Killer's task-accumulated Frenzy discount persists
 * across Frenzy purchases within a round and only clears on round cleanup / role loss.
 */
class MimeKillerPsychoDiscountTest {

    private static final String MIME_COMPONENT_CLASS =
            "com/habitrain/core/game/sre/role/component/MimeKillerComponent";

    @Test
    void mimeKillerPsychoEntryDoesNotResetDiscountOnBuy() throws Exception {
        ClassNode shopsNode = readClass("com/habitrain/core/game/sre/role/HabiRoleShops");
        MethodNode mimeShopMethod = findMethod(shopsNode, "mimeKillerShop");

        List<String> createdTypes = new ArrayList<>();
        List<String> referencedFields = new ArrayList<>();
        for (AbstractInsnNode insn : mimeShopMethod.instructions) {
            if (insn instanceof TypeInsnNode t) {
                createdTypes.add(t.desc);
            } else if (insn instanceof FieldInsnNode f) {
                referencedFields.add(f.owner + "." + f.name);
            }
        }
        assertTrue(createdTypes.contains("io/wifi/starrailexpress/game/KillerKnifeShopEntry"),
                "Mime Killer shop must use KillerKnifeShopEntry for knife durability");
        assertTrue(referencedFields.contains("io/wifi/starrailexpress/index/TMMItems.PSYCHO_MODE"),
                "Mime Killer shop must include PSYCHO_MODE");
        assertTrue(referencedFields.contains("io/wifi/starrailexpress/index/TMMItems.LOCKPICK"),
                "Mime Killer shop must include LOCKPICK");

        List<String> anonymousEntries = createdTypes.stream()
                .filter(d -> d.startsWith("com/habitrain/core/game/sre/role/HabiRoleShops$"))
                .distinct()
                .toList();
        assertEquals(1, anonymousEntries.size(),
                () -> "Expected exactly one anonymous ShopEntry (Frenzy) in mimeKillerShop, got " + anonymousEntries);

        String psychoEntryClass = anonymousEntries.getFirst();
        List<String> canBuyCalls = methodCalls(psychoEntryClass, "canBuy");
        assertTrue(canBuyCalls.stream().anyMatch(c -> c.endsWith(".isOnCooldown(Lnet/minecraft/world/item/Item;)Z")),
                "Mime Killer Frenzy canBuy must still guard PSYCHO_MODE cooldown");

        List<String> onBuyCalls = methodCalls(psychoEntryClass, "onBuy");
        assertTrue(onBuyCalls.contains(
                        "io/wifi/starrailexpress/cca/SREPlayerShopComponent.usePsychoMode(Lnet/minecraft/world/entity/player/Player;)Z"),
                "Mime Killer Frenzy onBuy must activate psycho mode via SREPlayerShopComponent.usePsychoMode");
        assertTrue(onBuyCalls.stream().noneMatch(c ->
                        c.contains("MimeKillerComponent")
                                || c.contains("resetPsychoDiscount")
                                || c.contains("clearPsychoDynamicPrice")
                                || c.contains("clearModifier")
                                || c.contains("clearAllModifiers")),
                () -> "Buying Frenzy must not reset Mime Killer's accumulated discount: " + onBuyCalls);
    }

    @Test
    void mimeKillerComponentWiresTaskDiscountAndRoundCleanupWithoutResetMethod() throws Exception {
        ClassNode componentNode = readClass(MIME_COMPONENT_CLASS);
        List<String> componentMethods = componentNode.methods.stream()
                .map(m -> m.name)
                .toList();
        assertFalse(componentMethods.contains("resetPsychoDiscount"),
                "Unused resetPsychoDiscount method should be removed");

        List<String> taskCalls = extractCalls(findMethod(componentNode, "onTaskComplete"));
        assertTrue(taskCalls.contains(
                        "com/habitrain/core/game/sre/role/component/MimeKillerPsychoPolicy.discountAfterTask(I)I"),
                "onTaskComplete must accumulate discount through MimeKillerPsychoPolicy.discountAfterTask");
        assertTrue(taskCalls.stream().anyMatch(c -> c.endsWith(".applyPsychoDynamicPrice()V")),
                "onTaskComplete must push updated flat reduction to DynamicShopComponent");

        List<String> combinedApplyCalls = new ArrayList<>(extractCalls(findMethod(componentNode, "applyPsychoDynamicPrice")));
        combinedApplyCalls.addAll(allMethodCallsIn(componentNode, "lambda$applyPsychoDynamicPrice"));
        assertTrue(combinedApplyCalls.stream().anyMatch(c ->
                        c.equals("io/wifi/starrailexpress/cca/DynamicShopComponent.setFlatReduction(Lnet/minecraft/resources/ResourceLocation;I)V")),
                () -> "applyPsychoDynamicPrice must update DynamicShopComponent.setFlatReduction: " + combinedApplyCalls);

        List<String> clearCalls = extractCalls(findMethod(componentNode, "clear"));
        assertTrue(clearCalls.stream().anyMatch(c -> c.endsWith(".clearPsychoDynamicPrice()V")),
                "Round cleanup / role loss via MimeKillerComponent.clear() must still clear DynamicShop modifier");

        List<String> clearDynamicCalls = new ArrayList<>(extractCalls(findMethod(componentNode, "clearPsychoDynamicPrice")));
        clearDynamicCalls.addAll(allMethodCallsIn(componentNode, "lambda$clearPsychoDynamicPrice"));
        assertTrue(clearDynamicCalls.stream().anyMatch(c ->
                        c.equals("io/wifi/starrailexpress/cca/DynamicShopComponent.clearModifier(Lnet/minecraft/resources/ResourceLocation;)V")),
                () -> "clearPsychoDynamicPrice must clear DynamicShopComponent modifier on round end / role loss: " + clearDynamicCalls);

        assertTrue(extractCalls(findMethod(componentNode, "writeToNbt")).isEmpty(),
                "Round discount state must not leak into durable playerdata NBT");
    }

    @Test
    void mimeKillerDiscountAccumulatesToZeroAndPersistsAcrossPurchases() {
        assertEquals(500, MimeKillerPsychoPolicy.BASE_PSYCHO_PRICE);
        assertEquals(50, MimeKillerPsychoPolicy.PSYCHO_DISCOUNT_PER_TASK);
        assertEquals(500, MimeKillerPsychoPolicy.effectivePrice(0));
        assertEquals(500, MimeKillerPsychoPolicy.effectivePrice(-100));

        int discount = 0;
        for (int completedTasks = 1; completedTasks <= 12; completedTasks++) {
            discount = MimeKillerPsychoPolicy.discountAfterTask(discount);
            int expectedDiscount = Math.min(500, completedTasks * 50);
            int expectedPrice = Math.max(0, 500 - expectedDiscount);
            assertEquals(expectedDiscount, discount);
            assertEquals(expectedPrice, MimeKillerPsychoPolicy.effectivePrice(discount));

            // Buying Frenzy keeps the accumulated discount unchanged for subsequent purchases.
            discount = MimeKillerPsychoPolicy.discountAfterPurchase(discount);
            assertEquals(expectedDiscount, discount);
            assertEquals(expectedPrice, MimeKillerPsychoPolicy.effectivePrice(discount));
        }

        assertEquals(0, MimeKillerPsychoPolicy.effectivePrice(9999));
    }

    @Test
    void mimeKillerLanguageEntriesDescribePersistentDiscount() throws Exception {
        JsonObject zh = readJson(Path.of("src", "main", "resources", "assets", "habitrain_core", "lang", "zh_cn.json"));
        JsonObject en = readJson(Path.of("src", "main", "resources", "assets", "habitrain_core", "lang", "en_us.json"));

        String zhInfo = zh.get("info.screen.roleid.mime_killer").getAsString();
        String zhIntro = zh.get("role.habitrain_core.mime_killer.intro").getAsString();
        String zhSimple = zh.get("info.screen.roleid.mime_killer.simple").getAsString();
        assertEquals(zhInfo, zhIntro, "zh_cn mime_killer info and intro should stay in sync");
        assertTrue(zhInfo.contains("购买狂暴后不重置折扣"), "zh_cn description should clarify discount is not reset");
        assertFalse(zhInfo.contains("购买狂暴后重置折扣"), "zh_cn description must not claim discount resets on purchase");
        assertFalse(zhInfo.contains("每轮递减"), "zh_cn description must not imply per-cycle reset");
        assertFalse(zhSimple.contains("下次狂暴"), "zh_cn simple description must not imply one-shot next-purchase discount");

        for (String key : List.of(
                "info.screen.roleid.mime_killer",
                "info.screen.roleid.mime_killer.simple",
                "star.settings.role.mime_killer",
                "role.habitrain_core.mime_killer.intro")) {
            String text = en.get(key).getAsString();
            assertTrue(text.contains("not reset after buying Frenzy"),
                    () -> "en_us " + key + " should clarify discount is not reset");
            assertFalse(text.contains("Buying Frenzy resets the discount"),
                    () -> "en_us " + key + " must not claim discount resets on purchase");
            assertFalse(text.contains("next Frenzy purchase"),
                    () -> "en_us " + key + " must not imply one-shot next-purchase discount");
        }
    }

    private static ClassNode readClass(String internalClassName) throws Exception {
        ClassNode node = new ClassNode();
        try (var stream = MimeKillerPsychoDiscountTest.class.getClassLoader()
                .getResourceAsStream(internalClassName + ".class")) {
            assertNotNull(stream, () -> "Class resource not found: " + internalClassName);
            new ClassReader(stream).accept(node, 0);
        }
        return node;
    }

    private static MethodNode findMethod(ClassNode node, String methodName) {
        return node.methods.stream()
                .filter(m -> m.name.equals(methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Method not found: " + node.name + "." + methodName));
    }

    private static List<String> methodCalls(String internalClassName, String methodName) throws Exception {
        return extractCalls(findMethod(readClass(internalClassName), methodName));
    }

    private static List<String> allMethodCallsIn(ClassNode node, String methodPrefix) {
        List<String> calls = new ArrayList<>();
        for (MethodNode m : node.methods) {
            if (m.name.startsWith(methodPrefix)) {
                calls.addAll(extractCalls(m));
            }
        }
        return calls;
    }

    private static List<String> extractCalls(MethodNode method) {
        List<String> calls = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode m) {
                calls.add(m.owner + "." + m.name + m.desc);
            }
        }
        return calls;
    }

    private static JsonObject readJson(Path path) throws Exception {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }
}
