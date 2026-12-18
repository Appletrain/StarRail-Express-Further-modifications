package com.habitrain.core.api.client.menu;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Public client-side menu extension API for {@code LimitedInventoryScreen},
 * {@code TicketInventoryLayer} (lobby ticket page), and {@code TicketMenuTray} (in-game stamp tray).
 *
 * <p><b>Client-only.</b> Downstream mods such as {@code habitrain_lottery} register their screens
 * (for example, the independent skin wardrobe) here without introducing reverse dependencies from
 * {@code habitrain_core} to downstream mods.</p>
 */
@Environment(EnvType.CLIENT)
public final class InventoryMenuClientApi {
    private static final BooleanSupplier ALWAYS_VISIBLE = () -> true;
    private static final CopyOnWriteArrayList<Entry> HUB_ENTRIES = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Entry> IN_GAME_ENTRIES = new CopyOnWriteArrayList<>();

    private InventoryMenuClientApi() {}

    @FunctionalInterface
    public interface MenuAction {
        void execute(Minecraft client, Screen parent);
    }

    public record Entry(String id, Component label, MenuAction action, BooleanSupplier visible) {
        public Entry {
            Objects.requireNonNull(id, "id");
            if (id.isBlank()) {
                throw new IllegalArgumentException("InventoryMenuClientApi entry id must not be blank");
            }
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(action, "action");
            visible = visible == null ? ALWAYS_VISIBLE : visible;
        }
    }

    /** Registers or updates a lobby/waiting-menu entry (rendered as a stamp on the ticket page). */
    public static void registerHubEntry(String id, Component label, MenuAction action) {
        registerHubEntry(id, label, action, ALWAYS_VISIBLE);
    }

    /** Registers or updates a lobby/waiting-menu entry with a dynamic visibility check. */
    public static void registerHubEntry(String id, Component label, MenuAction action, BooleanSupplier visible) {
        upsert(HUB_ENTRIES, new Entry(id, label, action, visible));
    }

    public static boolean unregisterHubEntry(String id) {
        if (id == null) return false;
        return HUB_ENTRIES.removeIf(entry -> id.equals(entry.id()));
    }

    public static List<Entry> hubEntries() {
        return List.copyOf(HUB_ENTRIES);
    }

    /** Registers or updates an in-game menu entry (rendered in the bottom-right stamp album). */
    public static void registerInGameEntry(String id, Component label, MenuAction action) {
        registerInGameEntry(id, label, action, ALWAYS_VISIBLE);
    }

    /** Registers or updates an in-game menu entry with a dynamic visibility check. */
    public static void registerInGameEntry(String id, Component label, MenuAction action, BooleanSupplier visible) {
        upsert(IN_GAME_ENTRIES, new Entry(id, label, action, visible));
    }

    public static boolean unregisterInGameEntry(String id) {
        if (id == null) return false;
        return IN_GAME_ENTRIES.removeIf(entry -> id.equals(entry.id()));
    }

    public static List<Entry> inGameEntries() {
        return List.copyOf(IN_GAME_ENTRIES);
    }

    public static void clearAllForTests() {
        HUB_ENTRIES.clear();
        IN_GAME_ENTRIES.clear();
    }

    private static void upsert(CopyOnWriteArrayList<Entry> target, Entry next) {
        synchronized (InventoryMenuClientApi.class) {
            for (int i = 0; i < target.size(); i++) {
                if (target.get(i).id().equals(next.id())) {
                    target.set(i, next);
                    return;
                }
            }
            target.add(next);
        }
    }
}
