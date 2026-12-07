/*
 * Decompiled with CFR 0.152.
 *
 * Could not load the following classes:
 *  io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries
 *  io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries$MenuEntry
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.ComponentContents
 *  net.minecraft.network.chat.contents.TranslatableContents
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 */
package com.habitrain.core.client.mixin;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.api.client.menu.InventoryMenuClientApi;
import com.habitrain.core.client.gui.InventoryMenuEntryPatcher;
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
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value={GameMenuEntries.class}, remap=false)
public abstract class TaskSettingsMenuEntriesMixin {
    private static final String TASK_SETTINGS_KEY = "screen.habitrain_core.task_settings";
    private static final String UPSTREAM_TASK_INSTINCT_CHOICES_KEY = "screen.limited_inventory.menu.task_instinct_choices";
    private static final String UPSTREAM_ROLE_ROSTER_KEY = "screen.limited_inventory.menu.roster";
    private static final String UPSTREAM_BACKPACK_KEY = "screen.limited_inventory.menu.backpack";
    private static final String UPSTREAM_RECORDS_KEY = "screen.limited_inventory.menu.records";

    @Inject(method={"entries"}, at={@At(value="RETURN")}, cancellable=true, remap=false)
    private static void habitrain$replaceInGameSettings(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu, CallbackInfoReturnable<ArrayList<GameMenuEntries.MenuEntry>> cir) {
        ArrayList<GameMenuEntries.MenuEntry> entries = cir.getReturnValue();
        habitrain$removeTaskInstinctEntry(entries);
        habitrain$injectRegisteredEntries(minecraft, parent, toggleViewMenu, entries, InventoryMenuClientApi.inGameEntries(), false);
        habitrain$replaceSettingsEntry(minecraft, parent, toggleViewMenu, entries);
    }

    @Inject(method={"entries_hub"}, at={@At(value="RETURN")}, cancellable=true, remap=false)
    private static void habitrain$replaceHubSettings(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu, CallbackInfoReturnable<ArrayList<GameMenuEntries.MenuEntry>> cir) {
        ArrayList<GameMenuEntries.MenuEntry> entries = cir.getReturnValue();
        habitrain$removeTaskInstinctEntry(entries);
        habitrain$injectRegisteredEntries(minecraft, parent, toggleViewMenu, entries, InventoryMenuClientApi.hubEntries(), true);
        habitrain$replaceMapRotationEntry(minecraft, parent, toggleViewMenu, entries);
        habitrain$replaceRoleRosterEntry(minecraft, toggleViewMenu, entries);
        habitrain$replaceSettingsEntry(minecraft, parent, toggleViewMenu, entries);
    }

    private static void habitrain$injectRegisteredEntries(
            Minecraft minecraft,
            Screen parent,
            Consumer<Boolean> toggleViewMenu,
            ArrayList<GameMenuEntries.MenuEntry> entries,
            java.util.List<InventoryMenuClientApi.Entry> registeredEntries,
            boolean hub) {
        if (entries == null || registeredEntries.isEmpty()) return;
        int insertIndex = hub ? habitrain$findHubInsertIndex(entries) : habitrain$findInGameInsertIndex(entries);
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
            int existing = habitrain$findSameLabelIndex(entries, registered.label());
            if (existing >= 0) {
                entries.set(existing, menuEntry);
            } else {
                int clamped = Math.max(0, Math.min(insertIndex, entries.size()));
                entries.add(clamped, menuEntry);
                insertIndex = clamped + 1;
            }
        }
    }

    private static int habitrain$findHubInsertIndex(ArrayList<GameMenuEntries.MenuEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (habitrain$isKey(entries.get(i).label(), UPSTREAM_BACKPACK_KEY)) {
                return i;
            }
        }
        for (int i = 0; i < entries.size(); i++) {
            if (habitrain$isKey(entries.get(i).label(), UPSTREAM_RECORDS_KEY)) {
                return i + 1;
            }
        }
        return habitrain$findInGameInsertIndex(entries);
    }

    private static int habitrain$findInGameInsertIndex(ArrayList<GameMenuEntries.MenuEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            Component label = entries.get(i).label();
            if (habitrain$isUpstreamSettingsEntry(label)
                    || habitrain$isKey(label, "screen.limited_inventory.menu.game_menu")) {
                return i;
            }
        }
        return entries.size();
    }

    private static int habitrain$findSameLabelIndex(ArrayList<GameMenuEntries.MenuEntry> entries, Component target) {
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

    private static void habitrain$removeTaskInstinctEntry(ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        entries.removeIf(entry -> habitrain$isKey(entry.label(), UPSTREAM_TASK_INSTINCT_CHOICES_KEY));
    }

    private static void habitrain$replaceMapRotationEntry(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu, ArrayList<GameMenuEntries.MenuEntry> entries) {
        InventoryMenuEntryPatcher.ensureMapRotationEntry(
                entries,
                button -> habitrain$openMapSettings(minecraft, parent, toggleViewMenu)
        );
    }

    private static void habitrain$replaceRoleRosterEntry(Minecraft minecraft, Consumer<Boolean> toggleViewMenu, ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (!habitrain$isKey(entry.label(), UPSTREAM_ROLE_ROSTER_KEY)) continue;
            entries.set(i, new GameMenuEntries.MenuEntry(
                    entry.label().copy().withStyle(ChatFormatting.RED),
                    button -> habitrain$openRoleRoster(minecraft, toggleViewMenu)
            ));
            return;
        }
    }

    private static void habitrain$replaceSettingsEntry(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu, ArrayList<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (!habitrain$isUpstreamSettingsEntry(entry.label())) continue;
            entries.set(i, new GameMenuEntries.MenuEntry(
                    Component.translatable(TASK_SETTINGS_KEY).withStyle(ChatFormatting.RED),
                    button -> habitrain$openTaskSettings(minecraft, parent, toggleViewMenu)
            ));
            return;
        }
    }

    private static boolean habitrain$isKey(Component label, String targetKey) {
        if (label == null) return false;
        ComponentContents componentContents = label.getContents();
        if (!(componentContents instanceof TranslatableContents contents)) {
            return false;
        }
        return targetKey.equals(contents.getKey());
    }

    private static boolean habitrain$isUpstreamSettingsEntry(Component label) {
        if (label == null) return false;
        ComponentContents componentContents = label.getContents();
        if (!(componentContents instanceof TranslatableContents contents)) {
            return false;
        }
        String key = contents.getKey();
        return "screen.limited_inventory.menu.mod_settings".equals(key) || "screen.limited_inventory.menu.mod_settings_client".equals(key);
    }

    private static void habitrain$openTaskSettings(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu) {
        if (minecraft == null || minecraft.player == null || !minecraft.player.hasPermissions(2)) {
            return;
        }
        minecraft.setScreen(ConfigMenuScreen.openTaskSettings(parent));
        if (toggleViewMenu != null) {
            toggleViewMenu.accept(false);
        }
    }

    private static void habitrain$openMapSettings(Minecraft minecraft, Screen parent, Consumer<Boolean> toggleViewMenu) {
        if (minecraft == null || minecraft.player == null || !minecraft.player.hasPermissions(2)) {
            return;
        }
        minecraft.setScreen(ConfigMenuScreen.openMapSettings(parent));
        if (toggleViewMenu != null) {
            toggleViewMenu.accept(false);
        }
    }

    private static void habitrain$openRoleRoster(Minecraft minecraft, Consumer<Boolean> toggleViewMenu) {
        if (minecraft == null || minecraft.player == null || !minecraft.player.hasPermissions(2)) {
            return;
        }
        minecraft.setScreen(new RoleRosterEditScreen());
        if (toggleViewMenu != null) {
            toggleViewMenu.accept(false);
        }
    }
}
