package com.habitrain.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CommandTreeRegressionTest {

    @Test
    void roleApiManifestIsDirectChildOfRoleApiNotConfig() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(CommandRegistrar.roleApiRootCommand());

        CommandNode<CommandSourceStack> habitrain = dispatcher.getRoot().getChild("habitrain");
        assertNotNull(habitrain, "/habitrain must be registered");

        CommandNode<CommandSourceStack> roleapi = habitrain.getChild("roleapi");
        assertNotNull(roleapi, "/habitrain roleapi must be registered");
        assertNotNull(roleapi.getChild("manifest"),
                "/habitrain roleapi manifest must be directly under roleapi");

        CommandNode<CommandSourceStack> config = roleapi.getChild("config");
        assertNotNull(config, "/habitrain roleapi config must be registered");
        assertNull(config.getChild("manifest"),
                "manifest must not be nested under /habitrain roleapi config");
    }

    @Test
    void voiceGroupUsesStandaloneHabiGroupCommand() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(CommandRegistrar.habiGroupCommand());

        CommandNode<CommandSourceStack> habiGroup = dispatcher.getRoot().getChild("habi_group");
        assertNotNull(habiGroup, "/habi_group must be registered");
        assertNotNull(habiGroup.getChild("range"), "/habi_group [range] must accept a range argument");
        assertNull(dispatcher.getRoot().getChild("instantgroup"),
                "habitrain_core must not register /instantgroup");
    }

    @Test
    void mapGateCommandsRegisterBothStandaloneAndUnderMenuGate() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(CommandRegistrar.habiApiRootCommand());

        CommandNode<CommandSourceStack> habiApi = dispatcher.getRoot().getChild("habi_api");
        assertNotNull(habiApi, "/habi_api must be registered");

        CommandNode<CommandSourceStack> mapGate = habiApi.getChild("mapgate");
        assertNotNull(mapGate, "/habi_api mapgate must be registered");
        for (String sub : new String[]{"enable", "disable", "status", "list", "add", "remove"}) {
            assertNotNull(mapGate.getChild(sub), "/habi_api mapgate " + sub + " must be registered");
        }

        CommandNode<CommandSourceStack> menuGate = habiApi.getChild("menugate");
        assertNotNull(menuGate, "/habi_api menugate must be registered");
        CommandNode<CommandSourceStack> menuGateMap = menuGate.getChild("map");
        assertNotNull(menuGateMap, "/habi_api menugate map must be registered");
        for (String sub : new String[]{"enable", "disable", "status", "list", "add", "remove"}) {
            assertNotNull(menuGateMap.getChild(sub), "/habi_api menugate map " + sub + " must be registered");
        }
    }
}
