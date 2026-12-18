package com.habitrain.core.client.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Compatibility for older inventory extensions linked against the original package. */
public interface InventoryShopLayoutAccess extends com.habitrain.core.api.client.menu.InventoryShopLayoutAccess {
    enum SeatBadgeKind {
        NONE,
        ALLY,
        MARKED,
        SELECTED,
        DEAD,
        COOLDOWN,
        PRICE
    }

    record CustomSeatState(
            SeatBadgeKind kind,
            @Nullable Component badgeText,
            @Nullable Component extraTooltip,
            boolean dimmed
    ) {
    }

    static int centerY(Screen screen) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.centerY(screen);
    }

    static int offset(Screen screen) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.offset(screen);
    }

    static void reserveRoleSelection(Screen screen) {
        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.reserveRoleSelection(screen);
    }

    static boolean isStripManagedScreen(Screen screen) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.isStripManagedScreen(screen);
    }

    static void registerSelectionHint(Screen screen, @Nullable Component hint, int accentColor) {
        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.registerSelectionHint(screen, hint, accentColor);
    }

    static int playerStripTop(Screen screen) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.playerStripTop(screen);
    }

    static void setCustomSeatState(Button widget, @Nullable CustomSeatState state) {
        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.setCustomSeatState(widget, state == null ? null :
                new com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.CustomSeatState(
                        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.SeatBadgeKind.valueOf(state.kind().name()),
                        state.badgeText(), state.extraTooltip(), state.dimmed()));
    }

    static @Nullable CustomSeatState getCustomSeatState(Button widget) {
        var state = com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.getCustomSeatState(widget);
        return state == null ? null : new CustomSeatState(SeatBadgeKind.valueOf(state.kind().name()),
                state.badgeText(), state.extraTooltip(), state.dimmed());
    }
    /** Remember the player heads/page buttons a pagination helper just added to {@code screen}. */
    static void trackRoleWidgets(Screen screen, List<? extends Button> widgets) {
        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.trackRoleWidgets(screen, widgets);
    }

    /** Forget widgets the pagination helper removed, so a new page re-registers only its own row. */
    static void untrackRoleWidgets(Screen screen, List<? extends Button> widgets) {
        com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.untrackRoleWidgets(screen, widgets);
    }

    /** True while the screen still owns at least one player head or page button of a role selector. */
    static boolean hasRoleSelection(Screen screen) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.hasRoleSelection(screen);
    }

    /**
     * Leftmost X coordinate among live, visible tracked role-selector widgets on {@code screen},
     * or {@code fallback} when no tracked widgets are currently visible.
     */
    static int minTrackedWidgetLeft(Screen screen, int fallback) {
        return com.habitrain.core.api.client.menu.InventoryShopLayoutAccess.minTrackedWidgetLeft(screen, fallback);
    }
}
