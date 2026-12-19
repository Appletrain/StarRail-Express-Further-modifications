package com.habitrain.core.game.sre.mixin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Compile success alone cannot detect a renamed mixin target in the shipped dependency. */
class RoleFixMixinCompatibilityTest {

    private static final Set<String> INJECTOR_DESCS = Set.of(
            "Lorg/spongepowered/asm/mixin/injection/Inject;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;",
            "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
            "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;",
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;"
    );

    @ParameterizedTest
    @CsvSource({
            "io/wifi/starrailexpress/mixin/item/BundleItemMixin, net/minecraft/world/item/BundleItem",
            "CorePlayerAdapterMixin, net/minecraft/world/entity/player/Player",
            "io/wifi/starrailexpress/mixin/network/ServerPlayNetworkHandlerMixin, net/minecraft/server/network/ServerGamePacketListenerImpl"
    })
    void injectionSignaturesMatchActualMinecraftAndSre(String mixinName, String targetName) throws Exception {
        ClassNode mixin = read(mixinName.contains("/") ? mixinName : "com/habitrain/core/game/sre/mixin/" + mixinName);
        ClassNode target = read(targetName);
        int checked = 0;
        for (var handler : mixin.methods) {
            if (handler.visibleAnnotations == null) continue;
            for (AnnotationNode annotation : handler.visibleAnnotations) {
                boolean wrapMethod = annotation.desc.equals(
                        "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;");
                if (!wrapMethod && !annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) continue;
                @SuppressWarnings("unchecked")
                List<String> selectors = (List<String>) value(annotation, "method");
                assertNotNull(selectors);
                Type[] parameters = Type.getArgumentTypes(handler.desc);
                Type[] captured = Arrays.copyOf(parameters, parameters.length - 1);
                for (String selector : selectors) {
                    var matches = target.methods.stream().filter(method -> selector.equals(method.name)
                            || selector.equals(method.name + method.desc)).toList();
                    assertEquals(1, matches.size(), mixinName + ": " + selector);
                    var method = matches.getFirst();
                    if (captured.length > 0) {
                        assertArrayEquals(Type.getArgumentTypes(method.desc), captured,
                                mixinName + " callback arguments for " + selector);
                    }
                    boolean returnsValue = Type.getReturnType(method.desc).getSort() != Type.VOID;
                    assertEquals(wrapMethod ? "Operation" : returnsValue ? "CallbackInfoReturnable" : "CallbackInfo",
                            parameters[parameters.length - 1].getClassName().replaceAll(".*\\.", ""));
                    checked++;
                }
            }
        }
        assertTrue(checked > 0, "No injections checked for " + mixinName);
    }

    @Test
    void roleShopSuccessHookUsesTheSuccessfulPurchaseWrite() throws Exception {
        String owner = "io/wifi/starrailexpress/cca/SREPlayerShopComponent";
        ClassNode target = read(owner);
        var tryBuy = target.methods.stream()
                .filter(method -> "tryBuy".equals(method.name) && "(I)V".equals(method.desc))
                .findFirst()
                .orElseThrow();
        long totalCostWrites = Arrays.stream(tryBuy.instructions.toArray())
                .filter(instruction -> instruction instanceof FieldInsnNode field
                        && field.getOpcode() == Opcodes.PUTFIELD
                        && owner.equals(field.owner)
                        && "total_cost".equals(field.name)
                        && "I".equals(field.desc))
                .count();
        assertEquals(1, totalCostWrites, "tryBuy should have one success-path total_cost write");

        var order = new ArrayList<String>();
        for (var instruction : tryBuy.instructions) {
            if (instruction instanceof FieldInsnNode field) {
                if (field.getOpcode() == Opcodes.PUTFIELD && field.name.equals("total_cost")) order.add(field.name);
                if (field.owner.endsWith("/EconomyEvents")) order.add(field.name);
            }
        }
        assertEquals(List.of("BEFORE_SHOP_PURCHASE", "ALLOW_PURCHASE", "total_cost", "PURCHASE_COMMITTED"), order);
    }

    @ParameterizedTest
    @CsvSource({
            "util/BrokenGunDropUtils, ALLOW_BROKEN_GUN_DROP, 1",
            "cca/SREPlayerMinigameTaskComponent, ALLOW_MINIGAME, 2",
            "cca/SREPlayerPsychoComponent, GRANT_ITEM, 1",
            "cca/SREPlayerPsychoComponent, STARTED, 1",
            "cca/SREPlayerPsychoComponent, STOPPED, 1",
            "cca/SREPlayerPsychoComponent, SHOULD_STOP, 1",
            "api/RoleSkill, ALLOW_SKILL_USE, 1",
            "cca/SREPlayerShopComponent, BALANCE_COMMITTED, 1",
            "cca/SREPlayerShopComponent, MODIFY_BALANCE_MUTATION, 1"
    })
    void authoritativeEventsHaveExactlyOneDispatchPerEntry(String target, String event, int count) throws Exception {
        var node = read("io/wifi/starrailexpress/" + target);
        int matched = 0;
        for (var method : node.methods) for (var instruction : method.instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                    && field.owner.startsWith("io/wifi/starrailexpress/contract/") && field.name.equals(event)) matched++;
        }
        assertEquals(count, matched, event);
    }

    @Test
    void allConfiguredMixinsAreRequiredAndResolveTargetsInBytecode() throws Exception {
        Set<String> configured = new HashSet<>();
        for (JsonElement config : readJson("/fabric.mod.json").getAsJsonArray("mixins")) {
            String configPath = "/" + (config.isJsonObject()
                    ? config.getAsJsonObject().get("config").getAsString() : config.getAsString());
            JsonObject json = readJson(configPath);
            assertTrue(json.has("required") && json.get("required").getAsBoolean(),
                    configPath + " must set top-level \"required\": true");
            String pkg = json.get("package").getAsString().replace('.', '/');
            for (String section : new String[]{"mixins", "client", "server"}) {
                if (!json.has(section)) continue;
                for (JsonElement el : json.getAsJsonArray(section)) {
                    String relName = el.getAsString().replace('.', '/');
                    ClassNode mixin = read(pkg + "/" + relName);
                    List<String> targetNames = extractMixinTargetInternalNames(mixin);
                    assertFalse(targetNames.isEmpty(), configPath + " -> " + relName + " has no @Mixin target");
                    List<ClassNode> targets = new ArrayList<>();
                    for (String targetName : targetNames) targets.add(read(targetName));
                    verifyInjectorSelectorsExist(configPath + ":" + relName, mixin, targets);
                    assertTrue(configured.add(mixin.name), configPath + " duplicate @Mixin " + mixin.name);
                }
            }
        }
        assertFalse(configured.isEmpty(), "fabric.mod.json must declare Core mixins");
        // Scan the entire main output, including unregistered @Mixin classes outside known packages.
        Path main = Path.of(com.habitrain.core.HabiTrainCore.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI());
        Set<String> compiled = new HashSet<>();
        try (var files = Files.walk(main)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                ClassNode node = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(node,
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (isMixin(node.visibleAnnotations) || isMixin(node.invisibleAnnotations)) compiled.add(node.name);
            }
        }
        assertEquals(compiled, configured, "Every compiled @Mixin must be configured and verified exactly once");
    }

    private static boolean isMixin(List<AnnotationNode> annotations) {
        return annotations != null && annotations.stream()
                .anyMatch(ann -> "Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc));
    }

    @SuppressWarnings("unchecked")
    private static List<String> extractMixinTargetInternalNames(ClassNode mixin) {
        List<String> out = new ArrayList<>();
        List<AnnotationNode> annotations = new ArrayList<>();
        if (mixin.visibleAnnotations != null) annotations.addAll(mixin.visibleAnnotations);
        if (mixin.invisibleAnnotations != null) annotations.addAll(mixin.invisibleAnnotations);
        for (AnnotationNode ann : annotations) {
            if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc)) continue;
            List<Type> types = (List<Type>) value(ann, "value");
            if (types != null) {
                for (Type t : types) out.add(t.getInternalName());
            }
            List<String> targets = (List<String>) value(ann, "targets");
            if (targets != null) {
                for (String s : targets) out.add(s.replace('.', '/'));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void verifyInjectorSelectorsExist(String label, ClassNode mixin, List<ClassNode> targets) throws Exception {
        for (MethodNode handler : mixin.methods) {
            if (handler.visibleAnnotations == null) continue;
            for (AnnotationNode ann : handler.visibleAnnotations) {
                if (!INJECTOR_DESCS.contains(ann.desc)) continue;
                List<String> selectors = new ArrayList<>();
                List<String> literalSelectors = (List<String>) value(ann, "method");
                if (literalSelectors != null) selectors.addAll(literalSelectors);
                List<AnnotationNode> descriptors = (List<AnnotationNode>) value(ann, "target");
                if (descriptors != null) for (AnnotationNode desc : descriptors) {
                    String name = (String) value(desc, "value");
                    Type result = (Type) value(desc, "ret");
                    List<Type> args = (List<Type>) value(desc, "args");
                    selectors.add(name + Type.getMethodDescriptor(result == null ? Type.VOID_TYPE : result,
                            args == null ? new Type[0] : args.toArray(Type[]::new)));
                }
                assertFalse(selectors.isEmpty(), label + "#" + handler.name + " missing method selector");
                for (String rawSelector : selectors) {
                    if (Integer.valueOf(0).equals(value(ann, "require")) && targets.size() > 1) {
                        boolean matched = false;
                        for (ClassNode target : targets) matched |= matchesMethodInHierarchy(target, rawSelector);
                        assertTrue(matched, label + "#" + handler.name + " optional selector '" + rawSelector
                                + "' not found in any declared target");
                    } else {
                        for (ClassNode target : targets) {
                            assertTrue(matchesMethodInHierarchy(target, rawSelector),
                                    label + "#" + handler.name + " selector '" + rawSelector
                                            + "' not found in " + target.name + " hierarchy");
                        }
                    }
                }
            }
        }
    }

    private static boolean matchesMethodInHierarchy(ClassNode target, String rawSelector) throws Exception {
        if ("*".equals(rawSelector)) {
            return target.methods.stream().anyMatch(method -> !method.name.startsWith("<"));
        }
        String selector = rawSelector;
        int semi = selector.indexOf(';');
        if (selector.startsWith("L") && semi > 0 && selector.indexOf('(') > semi) {
            selector = selector.substring(semi + 1);
        }
        ClassNode cursor = target;
        while (cursor != null) {
            for (MethodNode m : cursor.methods) {
                if (selector.startsWith("(")) {
                    if (m.desc.equals(selector)) return true;
                } else {
                    int paren = selector.indexOf('(');
                    if (paren > 0) {
                        String name = selector.substring(0, paren);
                        String desc = selector.substring(paren);
                        if (m.name.equals(name) && m.desc.equals(desc)) return true;
                    } else if (m.name.equals(selector)) {
                        return true;
                    }
                }
            }
            if (cursor.superName == null || "java/lang/Object".equals(cursor.superName)) {
                break;
            }
            try (var stream = RoleFixMixinCompatibilityTest.class.getClassLoader()
                    .getResourceAsStream(cursor.superName + ".class")) {
                if (stream == null) break;
                ClassNode next = new ClassNode();
                new ClassReader(stream).accept(next, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                cursor = next;
            }
        }
        return false;
    }

    private static JsonObject readJson(String resourcePath) throws Exception {
        try (var stream = RoleFixMixinCompatibilityTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(stream, resourcePath);
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Object value(AnnotationNode annotation, String name) {
        if (annotation.values == null) return null;
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (name.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        return null;
    }

    private static ClassNode read(String name) throws Exception {
        try (var stream = RoleFixMixinCompatibilityTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(stream, name);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
