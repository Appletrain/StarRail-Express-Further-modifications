package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.menu.MenuTheme;
import com.habitrain.core.network.ServerMapConfigPackets.MapSummary;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Overlay-aware Nocturnal Brass dropdown for switching server map config files
 * ({@code train_maps/<mapId>.json}) inside the map-configuration editor tab.
 */
@Environment(EnvType.CLIENT)
public final class ServerMapSelectorDropdown {
    public static final int SEARCH_THRESHOLD = 7;
    public static final int MAX_VISIBLE_ROWS = 7;
    private static final int ROW_HEIGHT = 26;
    private static final int SEARCH_HEIGHT = 16;
    private static final int GAP = 3;
    private static final float OVERLAY_Z = 400.0f;

    private final Font font;
    private final Consumer<String> selectionListener;
    private final EditBox searchBox;

    private List<MapSummary> entries = List.of();
    private List<MapSummary> filtered = List.of();
    private String selectedMapId = "";
    private String query = "";
    private boolean open = false;
    private int scrollOffset = 0;
    private int visibleRows = 1;
    private int rowsTop = 0;

    private Rect buttonBounds = Rect.EMPTY;
    private Rect panelBounds = Rect.EMPTY;
    private Rect searchBounds = Rect.EMPTY;

    public ServerMapSelectorDropdown(Font font, Consumer<String> selectionListener) {
        this.font = font;
        this.selectionListener = selectionListener;
        this.searchBox = MenuTheme.editBox(font, 0, 0, 100, SEARCH_HEIGHT,
                Component.translatable("config.habitrain_core.server_map.search"));
        this.searchBox.setMaxLength(64);
        this.searchBox.setHint(Component.translatable("config.habitrain_core.server_map.search_hint"));
        this.searchBox.setResponder(v -> {
            query = v == null ? "" : v;
            rebuildFilter();
        });
    }

    public void setEntries(List<MapSummary> nextEntries, String nextSelectedMapId) {
        List<MapSummary> safe = nextEntries == null ? List.of() : List.copyOf(nextEntries);
        String nextSel = nextSelectedMapId == null ? "" : nextSelectedMapId;
        if (entries.equals(safe) && Objects.equals(selectedMapId, nextSel)) return;
        this.entries = safe;
        this.selectedMapId = nextSel;
        rebuildFilter();
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
        searchBox.setFocused(false);
    }

    public void renderButton(GuiGraphics g, int mx, int my, int x, int y, int w, int h, boolean enabled) {
        buttonBounds = new Rect(x, y, Math.max(1, w), Math.max(1, h));
        boolean hover = enabled && buttonBounds.contains(mx, my);
        String summary = selectedSummary();
        String label = fit(summary, Math.max(8, w - 22));
        MenuTheme.button(g, font, label, x, y, w, h, MenuTheme.BRASS_HI, enabled, hover || open);
        g.drawString(font, open ? "▴" : "▾", x + w - 12,
                y + (h - font.lineHeight) / 2, enabled ? MenuTheme.BRASS_HI : MenuTheme.TEXT_DIM, false);
    }

    public void renderOverlay(GuiGraphics g, int mx, int my, float delta, int bottomLimit) {
        if (!open) return;
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, OVERLAY_Z);
        try {
            boolean hasSearch = entries.size() > SEARCH_THRESHOLD;
            int px = buttonBounds.x();
            int py = buttonBounds.y() + buttonBounds.h() + GAP;
            int pw = Math.max(buttonBounds.w(), 180);
            int availRows = Math.max(1,
                    (bottomLimit - py - 6 - (hasSearch ? SEARCH_HEIGHT + GAP : 0)) / ROW_HEIGHT);
            visibleRows = Math.max(1, Math.min(MAX_VISIBLE_ROWS, availRows));
            int renderedRows = Math.max(1, Math.min(visibleRows, filtered.size()));
            int ph = 4 + (hasSearch ? SEARCH_HEIGHT + GAP : 0) + renderedRows * ROW_HEIGHT;
            panelBounds = new Rect(px, py, pw, ph);

            g.fill(px, py, px + pw, py + ph, MenuTheme.BG_SIDEBAR);
            MenuTheme.outline(g, px, py, pw, ph, MenuTheme.BRASS_MID);

            int cy = py + 2;
            if (hasSearch) {
                searchBounds = new Rect(px + 3, cy, pw - 6, SEARCH_HEIGHT);
                searchBox.setX(searchBounds.x());
                searchBox.setY(searchBounds.y());
                searchBox.setWidth(searchBounds.w());
                searchBox.render(g, mx, my, delta);
                cy += SEARCH_HEIGHT + GAP;
            } else {
                searchBounds = Rect.EMPTY;
            }

            rowsTop = cy;
            if (filtered.isEmpty()) {
                String empty = Component.translatable("config.habitrain_core.server_map.no_match").getString();
                g.drawString(font, fit(empty, pw - 12), px + 6,
                        cy + (ROW_HEIGHT - font.lineHeight) / 2, MenuTheme.TEXT_DIM, false);
                return;
            }

            int maxOffset = Math.max(0, filtered.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(scrollOffset, maxOffset));
            int end = Math.min(filtered.size(), scrollOffset + visibleRows);
            int rowW = filtered.size() > visibleRows ? pw - 8 : pw - 4;
            for (int i = scrollOffset; i < end; i++) {
                MapSummary entry = filtered.get(i);
                int ry = cy + (i - scrollOffset) * ROW_HEIGHT;
                Rect row = new Rect(px + 2, ry, rowW, ROW_HEIGHT - 1);
                boolean selected = entry.mapId().equals(selectedMapId);
                boolean hover = row.contains(mx, my);
                MenuTheme.row(g, row.x(), row.y(), row.w(), row.h(), hover, selected);

                String title = !entry.displayName().isBlank() ? entry.displayName() : entry.mapId();
                int badgeW = entry.currentLoaded() ? 48 : 0;
                int titleMaxW = Math.max(20, row.w() - 12 - badgeW);
                g.drawString(font, fit(title, titleMaxW), row.x() + 6, row.y() + 3,
                        selected ? MenuTheme.BRASS_HI : MenuTheme.TEXT_PRIMARY, false);
                if (entry.currentLoaded()) {
                    String badge = Component.translatable("config.habitrain_core.server_map.badge_current").getString();
                    int bw = font.width(badge);
                    g.drawString(font, badge, row.x() + row.w() - bw - 5, row.y() + 3,
                            MenuTheme.EMERALD_WAX, false);
                }
                g.drawString(font, fit(entry.mapId(), row.w() - 12), row.x() + 6, row.y() + 14,
                        MenuTheme.TEXT_DIM, false);
            }

            if (filtered.size() > visibleRows) {
                MenuTheme.drawScrollbar(g, px + pw - 4, rowsTop, visibleRows * ROW_HEIGHT,
                        scrollOffset * (double) ROW_HEIGHT, maxOffset * (double) ROW_HEIGHT, 3);
            }
        } finally {
            g.flush();
            g.pose().popPose();
        }
    }

    public boolean mouseClicked(double mx, double my, int btn, boolean enabled) {
        if (btn != 0) return open;
        if (!open) {
            if (enabled && buttonBounds.contains(mx, my)) {
                open = true;
                rebuildFilter();
                if (entries.size() > SEARCH_THRESHOLD) searchBox.setFocused(true);
                return true;
            }
            return false;
        }
        if (searchBounds.contains(mx, my)) {
            searchBox.mouseClicked(mx, my, btn);
            searchBox.setFocused(true);
            return true;
        }
        if (panelBounds.contains(mx, my) && my >= rowsTop && !filtered.isEmpty()) {
            int row = (int) ((my - rowsTop) / ROW_HEIGHT);
            int idx = scrollOffset + row;
            if (idx >= 0 && idx < filtered.size()) {
                MapSummary chosen = filtered.get(idx);
                selectedMapId = chosen.mapId();
                close();
                searchBox.setValue("");
                selectionListener.accept(chosen.mapId());
                return true;
            }
        }
        close();
        return true;
    }

    public boolean mouseScrolled(double amount) {
        if (!open) return false;
        if (filtered.size() > visibleRows && amount != 0.0) {
            int maxOffset = Math.max(0, filtered.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(maxOffset, scrollOffset + (amount < 0 ? 1 : -1)));
        }
        return true;
    }

    public boolean keyPressed(int key, int scan, int mod) {
        if (!open) return false;
        if (key == 256) {
            close();
            return true;
        }
        if (searchBox.isFocused() && searchBox.keyPressed(key, scan, mod)) return true;
        return true;
    }

    public boolean charTyped(char ch, int mod) {
        if (!open) return false;
        return searchBox.isFocused() && searchBox.charTyped(ch, mod);
    }

    private void rebuildFilter() {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<MapSummary> out = new ArrayList<>();
        for (MapSummary entry : entries) {
            if (q.isEmpty()
                    || entry.mapId().toLowerCase(Locale.ROOT).contains(q)
                    || entry.displayName().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(entry);
            }
        }
        filtered = out;
        scrollOffset = 0;
    }

    private String selectedSummary() {
        if (selectedMapId == null || selectedMapId.isBlank()) {
            return Component.translatable("config.habitrain_core.server_map.select_map").getString();
        }
        for (MapSummary entry : entries) {
            if (entry.mapId().equals(selectedMapId)) {
                String base = !entry.displayName().isBlank() && !entry.displayName().equals(entry.mapId())
                        ? entry.displayName() + " (" + entry.mapId() + ")"
                        : entry.mapId();
                return entry.currentLoaded() ? "★ " + base : base;
            }
        }
        return selectedMapId;
    }

    private String fit(String value, int width) {
        if (value == null || width <= 0) return "";
        if (font.width(value) <= width) return value;
        String ellipsis = "…";
        return font.plainSubstrByWidth(value, Math.max(0, width - font.width(ellipsis))) + ellipsis;
    }

    private record Rect(int x, int y, int w, int h) {
        private static final Rect EMPTY = new Rect(0, 0, 0, 0);

        boolean contains(double mx, double my) {
            return w > 0 && h > 0 && MenuTheme.inBounds(mx, my, x, y, w, h);
        }
    }
}
