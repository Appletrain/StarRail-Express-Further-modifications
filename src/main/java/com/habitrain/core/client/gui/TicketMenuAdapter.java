package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.api.client.menu.InventoryMenuClientApi;
import static com.habitrain.core.client.gui.InventoryMenuEntryPatcher.isKey;
import com.habitrain.core.client.gui.menu.ConfigMenuScreen;
import io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries;
import io.wifi.starrailexpress.client.gui.screen.roster.RoleRosterEditScreen;
import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec.ActionButtonDef;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec.ActionToolbarSpec;
import com.habitrain.core.client.gui.menu.MenuPermissions;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

final class TicketMenuAdapter {
    private static final String TASK_SETTINGS_KEY = InventoryMenuEntryPatcher.TASK_SETTINGS_KEY;
    private static final String UPSTREAM_TASK_INSTINCT_CHOICES_KEY = "screen.limited_inventory.menu.task_instinct_choices";
    private static final String UPSTREAM_ROLE_ROSTER_KEY = "screen.limited_inventory.menu.roster";
    private static final String UPSTREAM_BACKPACK_KEY = "screen.limited_inventory.menu.backpack";
    private static final String UPSTREAM_RECORDS_KEY = InventoryMenuEntryPatcher.RECORDS_KEY;
    private static final ResourceLocation SETTINGS_ID = ResourceLocation.fromNamespaceAndPath("habitrain_core", "task_settings");
    private static final ActionButtonDef TASK_SETTINGS = setting("task_settings", TASK_SETTINGS_KEY, () -> {
        var client = Minecraft.getInstance();
        client.setScreen(ConfigMenuScreen.openTaskSettings(client.screen));
    });
    private static final ActionButtonDef MAP_ROTATION = setting("map_rotation", InventoryMenuEntryPatcher.MAP_ROTATION_KEY,
            MenuPermissions::canAccessMapSettings, () -> {
                var client = Minecraft.getInstance();
                client.setScreen(ConfigMenuScreen.openMapSettings(client.screen));
            });
    private static final ActionButtonDef ROSTER = setting("roster", UPSTREAM_ROLE_ROSTER_KEY,
            () -> Minecraft.getInstance().setScreen(new RoleRosterEditScreen()));
    private static final ActionToolbarSpec SETTINGS = new ActionToolbarSpec(SETTINGS_ID, 0,
            self -> true, List.of(TASK_SETTINGS, MAP_ROTATION, ROSTER));

    private TicketMenuAdapter() {}

    private static ActionButtonDef setting(String id, String key, Runnable open) {
        return setting(id, key, MenuPermissions::canAccessTaskSettings, open);
    }

    private static ActionButtonDef setting(String id, String key, java.util.function.BooleanSupplier permitted, Runnable open) {
        return new ActionButtonDef(ResourceLocation.fromNamespaceAndPath("habitrain_core", id),
                Component.translatable(key), player -> permitted.getAsBoolean(), open);
    }

    static void register() {
        RoleInventoryPanelSpec.Registry.register(SETTINGS);
        GameMenuEntries.registerAdapter(TicketMenuAdapter::populate);
    }

    private static void populate(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu,
                                 ArrayList<GameMenuEntries.MenuEntry> entries, boolean hub) {
        removeTaskInstinctEntry(entries);
        injectRegisteredEntries(minecraft, parent, toggleViewMenu, entries,
                hub ? InventoryMenuClientApi.hubEntries() : InventoryMenuClientApi.inGameEntries(), hub);
        if (hub) {
            if (MenuPermissions.canAccessMapSettings()) {
                InventoryMenuEntryPatcher.ensureMapRotationEntry(entries, onPress(SETTINGS, MAP_ROTATION, toggleViewMenu));
            } else {
                InventoryMenuEntryPatcher.removeMapRotationEntry(entries);
            }
            replaceRoleRosterEntry(toggleViewMenu, entries);
        }
        replaceSettingsEntry(toggleViewMenu, entries);
        for (var spec : RoleInventoryPanelSpec.Registry.getVisiblePanels(minecraft.player)) {
            if (!(spec instanceof ActionToolbarSpec toolbar) || toolbar == SETTINGS) continue;
            for (var action : toolbar.buttons()) {
                entries.add(new GameMenuEntries.MenuEntry(action.label(), onPress(toolbar, action, toggleViewMenu)));
            }
        }
    }

    private static Button.OnPress onPress(ActionToolbarSpec toolbar, ActionButtonDef action, Consumer<Boolean> toggle) {
        return button -> {
            var player = Minecraft.getInstance().player;
            if (player == null || !toolbar.visibilityPredicate().test(player)
                    || !action.enabledPredicate().test(player)) return;
            action.clientClickHandler().run();
            if (toggle != null) toggle.accept(false);
        };
    }

    static boolean protectedButton(Button button) {
        for (var action : SETTINGS.buttons()) {
            if (action.label().getContents().equals(button.getMessage().getContents())) return true;
        }
        return false;
    }

    static void applyPermissions(List<? extends Button> buttons, List<RoleInventoryPanelSpec> visible) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        for (var panel : visible) {
            if (!(panel instanceof ActionToolbarSpec toolbar)) continue;
            for (var action : toolbar.buttons()) {
                for (var button : buttons) {
                    if (button != null && action.label().getContents().equals(button.getMessage().getContents())) {
                        button.active = button.visible && action.enabledPredicate().test(player);
                    }
                }
            }
        }
    }

    private static void injectRegisteredEntries(
            Minecraft minecraft,
            Screen parent,
            Consumer<Boolean> toggleViewMenu,
            ArrayList<GameMenuEntries.MenuEntry> entries,
            java.util.List<InventoryMenuClientApi.Entry> registeredEntries,
            boolean hub) {
        if (entries == null || registeredEntries.isEmpty()) return;
        int insertIndex = hub ? findHubInsertIndex(entries) : findInGameInsertIndex(entries);
        for (InventoryMenuClientApi.Entry registered : registeredEntries) {
            boolean visible;
            try {
                visible = registered.visible().getAsBoolean();
            } catch (Throwable t) {
                HabiTrainCore.LOGGER.error("[菜单扩展] 检查菜单项可见性失败: {}", registered.id(), t);
                continue;
            }
            if (!visible) continue;
            GameMenuEntries.MenuEntry menuEntry = new GameMenuEntries.MenuEntry(
                    registered.label(),
                    button -> {
                        try {
                            registered.action().execute(minecraft, parent);
                        } finally {
                            if (toggleViewMenu != null) {
                                toggleViewMenu.accept(false);
                            }
                        }
                    }
            );
            int existing = findSameLabelIndex(entries, registered.label());
            if (existing >= 0) {
                entries.set(existing, menuEntry);
            } else {
                int clamped = Math.max(0, Math.min(insertIndex, entries.size()));
                entries.add(clamped, menuEntry);
                insertIndex = clamped + 1;
            }
        }
    }

    private static int findHubInsertIndex(ArrayList<GameMenuEntries.MenuEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (isKey(entries.get(i).label(), UPSTREAM_BACKPACK_KEY)) {
                return i;
            }
        }
        for (int i = 0; i < entries.size(); i++) {
            if (isKey(entries.get(i).label(), UPSTREAM_RECORDS_KEY)) {
                return i + 1;
            }
        }
        return findInGameInsertIndex(entries);
    }

    private static int findInGameInsertIndex(ArrayList<GameMenuEntries.MenuEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            Component label = entries.get(i).label();
            if (isUpstreamSettingsEntry(label)
                    || isKey(label, "screen.limited_inventory.menu.game_menu")) {
                return i;
            }
        }
        return entries.size();
    }

    private static int findSameLabelIndex(ArrayList<GameMenuEntries.MenuEntry> entries, Component target) {
        if (target == null) return -1;
        ComponentContents targetContents = target.getContents();
        for (int i = 0; i < entries.size(); i++) {
            Component candidate = entries.get(i).label();
            if (candidate == null) continue;
            if (targetContents instanceof TranslatableContents targetTrans
                    && candidate.getContents() instanceof TranslatableContents candidateTrans) {
                if (targetTrans.getKey().equals(candidateTrans.getKey())) {
                    return i;
                }
            } else if (target.equals(candidate)) {
                return i;
            }
        }
        return -1;
    }

    private static void removeTaskInstinctEntry(ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        entries.removeIf(entry -> isKey(entry.label(), UPSTREAM_TASK_INSTINCT_CHOICES_KEY));
    }

    private static void replaceRoleRosterEntry(Consumer<Boolean> toggleViewMenu, ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (!isKey(entry.label(), UPSTREAM_ROLE_ROSTER_KEY)) continue;
            entries.set(i, new GameMenuEntries.MenuEntry(
                    entry.label().copy().withStyle(ChatFormatting.RED),
                    onPress(SETTINGS, ROSTER, toggleViewMenu)
            ));
            return;
        }
    }

    private static void replaceSettingsEntry(Consumer<Boolean> toggleViewMenu, ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (!isUpstreamSettingsEntry(entry.label())) continue;
            entries.set(i, new GameMenuEntries.MenuEntry(
                    Component.translatable(TASK_SETTINGS_KEY).withStyle(ChatFormatting.RED),
                    onPress(SETTINGS, TASK_SETTINGS, toggleViewMenu)
            ));
            return;
        }
    }

    private static boolean isUpstreamSettingsEntry(Component label) {
        return isKey(label, InventoryMenuEntryPatcher.UPSTREAM_MOD_SETTINGS_KEY)
                || isKey(label, InventoryMenuEntryPatcher.UPSTREAM_MOD_SETTINGS_CLIENT_KEY);
    }
}
