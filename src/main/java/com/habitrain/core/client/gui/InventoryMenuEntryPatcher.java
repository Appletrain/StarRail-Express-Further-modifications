package com.habitrain.core.client.gui;

import io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.List;

/**
 * Pure list-patching helpers for {@link GameMenuEntries} hub menu entries.
 *
 * <p>Kept outside the Mixin package so unit tests can directly exercise hub-menu
 * restoration logic (such as restoring {@code map_rotation} after upstream SRE 5.0.0
 * removed it from {@code GameMenuEntries.entries_hub}).</p>
 */
@Environment(EnvType.CLIENT)
public final class InventoryMenuEntryPatcher {
    public static final String MAP_ROTATION_KEY = "screen.limited_inventory.menu.map_rotation";
    public static final String MAP_INTRODUCTION_KEY = "screen.limited_inventory.menu.map_introduction";
    public static final String RECORDS_KEY = "screen.limited_inventory.menu.records";
    public static final String TASK_SETTINGS_KEY = "screen.habitrain_core.task_settings";
    public static final String UPSTREAM_MOD_SETTINGS_KEY = "screen.limited_inventory.menu.mod_settings";
    public static final String UPSTREAM_MOD_SETTINGS_CLIENT_KEY = "screen.limited_inventory.menu.mod_settings_client";
    public static final String GAME_MENU_KEY = "screen.limited_inventory.menu.game_menu";

    private InventoryMenuEntryPatcher() {}

    /**
     * Ensures the OP2 map-management ({@code map_rotation}) entry exists in the hub menu.
     *
     * <p>If upstream already supplies a {@code map_rotation} entry, it is replaced in place.
     * Otherwise, a new RED-styled entry is inserted at the original upstream slot (immediately
     * after {@code map_introduction}) so both {@link TicketInventoryLayer} stamp rows and the
     * fallback waiting panel retain the map-management shortcut.</p>
     */
    public static void ensureMapRotationEntry(List<GameMenuEntries.MenuEntry> entries, Button.OnPress onPress) {
        if (entries == null || onPress == null) return;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (entry == null || !isKey(entry.label(), MAP_ROTATION_KEY)) continue;
            entries.set(i, new GameMenuEntries.MenuEntry(
                    entry.label().copy().withStyle(ChatFormatting.RED),
                    onPress
            ));
            return;
        }
        int insertIndex = findMapRotationInsertIndex(entries);
        int clamped = Math.max(0, Math.min(insertIndex, entries.size()));
        entries.add(clamped, new GameMenuEntries.MenuEntry(
                Component.translatable(MAP_ROTATION_KEY).withStyle(ChatFormatting.RED),
                onPress
        ));
    }

    /** Removes any {@code map_rotation} hub menu entry (used when the player lacks map-settings access). */
    public static void removeMapRotationEntry(List<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return;
        entries.removeIf(entry -> entry != null && isKey(entry.label(), MAP_ROTATION_KEY));
    }

    public static int findMapRotationInsertIndex(List<GameMenuEntries.MenuEntry> entries) {
        if (entries == null) return 0;
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (entry != null && isKey(entry.label(), MAP_INTRODUCTION_KEY)) {
                return i + 1;
            }
        }
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (entry != null && isKey(entry.label(), RECORDS_KEY)) {
                return i;
            }
        }
        for (int i = 0; i < entries.size(); ++i) {
            GameMenuEntries.MenuEntry entry = entries.get(i);
            if (entry == null) continue;
            Component label = entry.label();
            if (isKey(label, UPSTREAM_MOD_SETTINGS_KEY)
                    || isKey(label, UPSTREAM_MOD_SETTINGS_CLIENT_KEY)
                    || isKey(label, TASK_SETTINGS_KEY)
                    || isKey(label, GAME_MENU_KEY)) {
                return i;
            }
        }
        return entries.size();
    }

    public static boolean isKey(Component label, String targetKey) {
        if (label == null || targetKey == null) return false;
        ComponentContents componentContents = label.getContents();
        if (!(componentContents instanceof TranslatableContents contents)) {
            return false;
        }
        return targetKey.equals(contents.getKey());
    }
}
