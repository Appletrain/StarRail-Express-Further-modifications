package com.habitrain.core.client;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies client rest-area lobby-inventory state transitions, upstream elimination flag sync,
 * and upstream mixin target contracts.
 */
class EliminatedRestLobbyInventoryTest {

    @BeforeEach
    @AfterEach
    void resetState() {
        EliminatedRestPromptState.clear();
    }

    @Test
    void restingAndEliminatedStateDistinguishesLobbyRestSpectatingRefugeeLockAndIdle() {
        assertFalse(EliminatedRestPromptState.isResting(), "initial state must not be resting");
        assertFalse(EliminatedRestPromptState.isEliminated(), "initial state must not be eliminated");

        // Eliminated spectator who can enter rest area: visible=true, canToggle=true, eliminated=true
        EliminatedRestPromptState.update(true, true, true);
        assertTrue(EliminatedRestPromptState.isVisible());
        assertTrue(EliminatedRestPromptState.canToggle());
        assertTrue(EliminatedRestPromptState.isEliminated());
        assertFalse(EliminatedRestPromptState.isResting(), "spectator prompt visible means not yet in lobby rest");

        // Entered lobby rest area: visible=false, canToggle=true, eliminated=true
        EliminatedRestPromptState.update(false, true, true);
        assertFalse(EliminatedRestPromptState.isVisible());
        assertTrue(EliminatedRestPromptState.canToggle());
        assertTrue(EliminatedRestPromptState.isEliminated());
        assertTrue(EliminatedRestPromptState.isResting(), "canToggle && !visible identifies lobby rest");

        // Eliminated spectator during Refugee last-stand (/rest temporarily locked, but player is still eliminated)
        EliminatedRestPromptState.update(false, false, true);
        assertFalse(EliminatedRestPromptState.isVisible());
        assertFalse(EliminatedRestPromptState.canToggle());
        assertFalse(EliminatedRestPromptState.isResting());
        assertTrue(EliminatedRestPromptState.isEliminated(),
                "eliminated flag must stay true even when /rest entry is suppressed during Refugee moment");

        // Cleared on game start / game end / revival / disconnect
        EliminatedRestPromptState.clear();
        assertFalse(EliminatedRestPromptState.isVisible());
        assertFalse(EliminatedRestPromptState.canToggle());
        assertFalse(EliminatedRestPromptState.isResting());
        assertFalse(EliminatedRestPromptState.isEliminated());
    }

    @Test
    void closePolicyClosesOnlyWhenLeavingRestDuringActiveMatch() {
        assertFalse(EliminatedRestPromptState.shouldCloseRestingInventory(true, true, true),
                "keep open while still resting in lobby");
        assertTrue(EliminatedRestPromptState.shouldCloseRestingInventory(true, false, true),
                "close when revived or returned to spectator while match still runs");
        assertFalse(EliminatedRestPromptState.shouldCloseRestingInventory(true, false, false),
                "keep open seamlessly when match ends into normal lobby");
        assertFalse(EliminatedRestPromptState.shouldCloseRestingInventory(false, false, true),
                "do not close normal in-game inventory");
        assertFalse(EliminatedRestPromptState.shouldCloseRestingInventory(false, true, true),
                "do not close screen not opened while resting");
    }

    @Test
    void restLobbyInventoryMixinTargetsExistInUpstreamBytecode() throws Exception {
        // Verify mixins are registered
        try (var in = getClass().getClassLoader().getResourceAsStream("habitrain_core.client.mixins.json")) {
            assertNotNull(in, "habitrain_core.client.mixins.json missing");
            var root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> registered = new HashSet<>();
            root.getAsJsonArray("client").forEach(e -> registered.add(e.getAsString()));
            assertFalse(registered.contains("LimitedInventoryTicketMixin"));
            ClassNode screen = readClass("com/habitrain/core/client/gui/TicketInventoryScreen");
            assertEquals("io/wifi/starrailexpress/client/gui/screen/ingame/LimitedInventoryScreen", screen.superName);
            assertTrue(hasMethod(screen, "isGameActive", "()Z"));
            assertTrue(hasMethod(screen, "getShopEntries", "()Ljava/util/List;"));
            assertFalse(registered.contains("LustBackpackMixin"));
            assertFalse(registered.contains("SlothBackpackSleepMixin"));
            assertFalse(registered.contains("DollTailorBackpackMixin"));
        }

        var panels = readClass("com/habitrain/core/client/gui/TicketRolePanels");
        assertTrue(panels.interfaces.contains("com/habitrain/core/client/gui/SlothSleepRosterView"));
        assertTrue(panels.interfaces.contains("com/habitrain/core/client/tailor/DollTailorRosterView"));
        assertTrue(hasMethod(panels, "afterInit", "()V"));
        assertTrue(hasMethod(panels, "beforeRender", "(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"));
        ClassNode inventoryScreen = readClass("io/wifi/starrailexpress/client/gui/screen/ingame/LimitedInventoryScreen");
        assertTrue(hasMethod(inventoryScreen, "isGameActive", "()Z"),
                "LimitedInventoryScreen#isGameActive()Z must exist");
        assertTrue(hasMethod(inventoryScreen, "getShopEntries", "()Ljava/util/List;"),
                "LimitedInventoryScreen#getShopEntries() must exist");

        MethodNode renderMethod = inventoryScreen.methods.stream()
                .filter(m -> "render".equals(m.name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("LimitedInventoryScreen#render missing"));
        assertTrue(java.util.stream.StreamSupport.stream(renderMethod.instructions.spliterator(), false)
                .anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(inventoryScreen.name)
                        && call.name.equals("renderStoreHud")));
        var storeHud = inventoryScreen.methods.stream().filter(method -> method.name.equals("renderStoreHud")).findFirst().orElseThrow();
        boolean invokesStoreHud = false;
        for (var insn : storeHud.instructions) {
            if (insn instanceof MethodInsnNode call
                    && "io/wifi/starrailexpress/client/gui/StoreRenderer".equals(call.owner)
                    && "renderHud".equals(call.name)) {
                invokesStoreHud = true;
                break;
            }
        }
        assertTrue(invokesStoreHud, "LimitedInventoryScreen#render must invoke StoreRenderer.renderHud");

        ClassNode roleScreenHelper = readClass("org/agmas/noellesroles/client/RoleScreenHelper");
        assertTrue(hasMethod(roleScreenHelper, "isRoleActive", "()Z"),
                "RoleScreenHelper#isRoleActive()Z must exist");

        ClassNode onOpenInventory = readClass("io/wifi/starrailexpress/event/OnOpenInventory");
        assertTrue(onOpenInventory.methods.stream().anyMatch(m -> "needOpenLimittedInventory".equals(m.name)),
                "OnOpenInventory#needOpenLimittedInventory must exist");
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        return node.methods.stream().anyMatch(m -> name.equals(m.name) && desc.equals(m.desc));
    }

    private static ClassNode readClass(String internalName) throws Exception {
        try (var in = EliminatedRestLobbyInventoryTest.class.getClassLoader()
                .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing class on classpath: " + internalName);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }
}
