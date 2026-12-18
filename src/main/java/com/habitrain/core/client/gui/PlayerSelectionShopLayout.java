package com.habitrain.core.client.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import org.agmas.noellesroles.client.PlayerPaginationHelper;

import java.util.List;

public final class PlayerSelectionShopLayout implements PlayerPaginationHelper.Layout {
    @Override public void reserve(Screen screen) { InventoryShopLayoutAccess.reserveRoleSelection(screen); }
    @Override public int offset(Screen screen) { return InventoryShopLayoutAccess.offset(screen); }
    @Override public int centerY(Screen screen) { return InventoryShopLayoutAccess.centerY(screen); }
    @Override public boolean usesStrip(Screen screen) { return InventoryShopLayoutAccess.isStripManagedScreen(screen); }
    @Override public int stripY(Screen screen) {
        return InventoryShopLayoutAccess.playerStripTop(screen) + AppleInventoryPlayerStrip.HEADER_HEIGHT;
    }
    @Override public void track(Screen screen, List<Button> widgets) {
        InventoryShopLayoutAccess.trackRoleWidgets(screen, widgets);
    }
    @Override public void untrack(Screen screen, List<Button> widgets) {
        InventoryShopLayoutAccess.untrackRoleWidgets(screen, widgets);
    }
}
