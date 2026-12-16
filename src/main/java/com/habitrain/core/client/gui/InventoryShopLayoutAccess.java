package com.habitrain.core.client.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Coordinates shared with the upstream role hints, player heads and their horizontal seat strip.
 *
 * <p>Whether the shop must keep the role-selector row clear is derived from the widgets that are
 * actually on the screen ({@link #hasRoleSelection(Screen)}), independent of mixin {@code init}
 * ordering across upstream and addon role mods.</p>
 */
public interface InventoryShopLayoutAccess {
    /**
     * Screen → player selector widgets that must stay reachable below the hotbar. The screen keys are
     * weak and the values only hold weak references, so closing an inventory never keeps it alive.
     */
    Map<Screen, Set<WeakReference<Button>>> ROLE_WIDGETS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Optional per-widget semantic state supplied by addon role widgets (weak-keyed by button instance).
     */
    Map<Button, CustomSeatState> CUSTOM_SEAT_STATES = Collections.synchronizedMap(new WeakHashMap<>());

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

    int habitrain$inventoryCenterY();

    void habitrain$reserveRoleSelection();

    default boolean habitrain$isPlayerStripActive() {
        return false;
    }

    default void habitrain$registerSelectionHint(@Nullable Component hint, int accentColor) {
    }

    default int habitrain$playerStripTop() {
        return -1;
    }

    default int habitrain$playerStripLeft() {
        return Integer.MAX_VALUE;
    }

    default double @Nullable [] habitrain$playerStripPlaqueCenter(int index) {
        return null;
    }

    default void habitrain$pinPlayerStripClickPulseForAudit(int index, float pulse01) {
    }

    static int centerY(Screen screen) {
        return screen instanceof InventoryShopLayoutAccess access
                ? access.habitrain$inventoryCenterY() : (screen.height - TicketShopLayout.HOTBAR_HEIGHT) / 2;
    }

    static int offset(Screen screen) {
        return centerY(screen) - (screen.height - TicketShopLayout.HOTBAR_HEIGHT) / 2;
    }

    static void reserveRoleSelection(Screen screen) {
        if (screen instanceof InventoryShopLayoutAccess access) access.habitrain$reserveRoleSelection();
    }

    static boolean isStripManagedScreen(Screen screen) {
        return screen instanceof InventoryShopLayoutAccess access && access.habitrain$isPlayerStripActive();
    }

    static void registerSelectionHint(Screen screen, @Nullable Component hint, int accentColor) {
        if (screen instanceof InventoryShopLayoutAccess access) {
            access.habitrain$registerSelectionHint(hint, accentColor);
        }
    }

    static int playerStripTop(Screen screen) {
        if (screen instanceof InventoryShopLayoutAccess access) {
            int top = access.habitrain$playerStripTop();
            if (top >= 0) {
                return top;
            }
        }
        return centerY(screen) + TicketShopLayout.HOTBAR_HEIGHT + TicketShopLayout.HOTBAR_PLAYER_GAP;
    }

    static void setCustomSeatState(Button widget, @Nullable CustomSeatState state) {
        if (widget == null) {
            return;
        }
        if (state == null) {
            CUSTOM_SEAT_STATES.remove(widget);
        } else {
            CUSTOM_SEAT_STATES.put(widget, state);
        }
    }

    static @Nullable CustomSeatState getCustomSeatState(Button widget) {
        return widget == null ? null : CUSTOM_SEAT_STATES.get(widget);
    }

    /** Remember the player heads/page buttons a pagination helper just added to {@code screen}. */
    static void trackRoleWidgets(Screen screen, List<? extends Button> widgets) {
        if (widgets.isEmpty()) return;
        synchronized (ROLE_WIDGETS) {
            Set<WeakReference<Button>> tracked = ROLE_WIDGETS.computeIfAbsent(screen, key -> new HashSet<>());
            for (Button widget : widgets) {
                boolean known = false;
                for (WeakReference<Button> reference : tracked) {
                    if (reference.get() == widget) { known = true; break; }
                }
                if (!known) tracked.add(new WeakReference<>(widget));
            }
        }
    }

    /** Forget widgets the pagination helper removed, so a new page re-registers only its own row. */
    static void untrackRoleWidgets(Screen screen, List<? extends Button> widgets) {
        if (widgets.isEmpty()) return;
        synchronized (ROLE_WIDGETS) {
            Set<WeakReference<Button>> tracked = ROLE_WIDGETS.get(screen);
            if (tracked == null) return;
            tracked.removeIf(reference -> {
                Button widget = reference.get();
                return widget == null || widgets.contains(widget);
            });
            if (tracked.isEmpty()) ROLE_WIDGETS.remove(screen);
        }
    }

    /** True while the screen still owns at least one player head or page button of a role selector. */
    static boolean hasRoleSelection(Screen screen) {
        synchronized (ROLE_WIDGETS) {
            Set<WeakReference<Button>> tracked = ROLE_WIDGETS.get(screen);
            if (tracked == null || tracked.isEmpty()) return false;
            Set<Object> childrenSet = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            childrenSet.addAll(screen.children());
            tracked.removeIf(reference -> {
                Button widget = reference.get();
                return widget == null || !childrenSet.contains(widget);
            });
            if (tracked.isEmpty()) {
                ROLE_WIDGETS.remove(screen);
                return false;
            }
            return true;
        }
    }

    /**
     * Leftmost X coordinate among live, visible tracked role-selector widgets on {@code screen},
     * or {@code fallback} when no tracked widgets are currently visible.
     */
    static int minTrackedWidgetLeft(Screen screen, int fallback) {
        if (screen instanceof InventoryShopLayoutAccess access && access.habitrain$isPlayerStripActive()) {
            return Math.min(fallback, access.habitrain$playerStripLeft());
        }
        synchronized (ROLE_WIDGETS) {
            Set<WeakReference<Button>> tracked = ROLE_WIDGETS.get(screen);
            if (tracked == null || tracked.isEmpty()) return fallback;
            Set<Object> childrenSet = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            childrenSet.addAll(screen.children());
            int minX = fallback;
            var it = tracked.iterator();
            while (it.hasNext()) {
                Button widget = it.next().get();
                if (widget == null || !childrenSet.contains(widget)) {
                    it.remove();
                    continue;
                }
                if (widget.visible && widget.getWidth() > 0 && widget.getHeight() > 0) {
                    minX = Math.min(minX, widget.getX());
                }
            }
            if (tracked.isEmpty()) {
                ROLE_WIDGETS.remove(screen);
            }
            return minX;
        }
    }
}
