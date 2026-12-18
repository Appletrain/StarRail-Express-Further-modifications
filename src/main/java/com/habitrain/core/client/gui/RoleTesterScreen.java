package com.habitrain.core.client.gui;

import com.habitrain.core.network.RoleTesterPackets;
import com.habitrain.core.network.RoleTesterPackets.Action;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class RoleTesterScreen extends Screen {
    private record Row(String id, String name, String mod, String search, int color) {
        static Row of(String id) {
            var key = ResourceLocation.parse(id);
            var role = TMMRoles.getRole(key);
            String name = role == null ? key.getPath() : role.getName().getString();
            String mod = key.getNamespace();
            String display = FabricLoader.getInstance().getModContainer(mod)
                    .map(container -> container.getMetadata().getName()).orElse(mod);
            return new Row(id, name, mod, (name + " " + id + " " + display).toLowerCase(Locale.ROOT),
                    role == null ? 0xFFFFFFFF : 0xFF000000 | role.color());
        }
    }

    private final List<Row> roles;
    private final List<String> mods;
    private final List<UUID> players;
    private final List<Button> rows = new ArrayList<>();
    private List<Row> filtered = List.of();
    private Button target, category, start, stop;
    private EditBox search;
    private int modIndex, playerIndex, offset;
    private int left, top, panelWidth, panelHeight, listX, listWidth;

    public RoleTesterScreen(RoleTesterPackets.Open data) {
        super(Component.translatable("item.habitrain_core.role_tester"));
        roles = data.roles().stream().map(Row::of).sorted(Comparator.comparing(Row::mod)
                .thenComparing(Row::name)).toList();
        mods = roles.stream().map(Row::mod).distinct().toList();
        players = data.players();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("role_tester." + key, args);
    }

    @Override protected void init() {
        panelWidth = Math.min(490, width - 12);
        panelHeight = Math.min(330, height - 12);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int sidebar = Math.min(144, panelWidth * 2 / 5);
        int x = left + 9;
        int w = sidebar - 14;
        listX = left + sidebar + 5;
        listWidth = panelWidth - sidebar - 15;
        boolean first = search == null;
        String previous = first ? "" : search.getValue();
        if (first) playerIndex = Math.max(0, players.indexOf(minecraft.player.getUUID()));
        rows.clear();
        button(left + panelWidth - 26, top + 4, 19, Component.literal("×"), this::onClose);
        start = action(x, top + 30, w, Action.START);
        start.setTooltip(Tooltip.create(text("start_hint")));
        stop = action(x, top + 52, w, Action.STOP);
        stop.setTooltip(Tooltip.create(text("stop_hint")));
        target = selector(x, top + 92, w, delta -> {
            if (!players.isEmpty()) playerIndex = Math.floorMod(playerIndex + delta, players.size());
            updateTarget();
        });
        updateTarget();
        action(x, top + 116, w, Action.COINS);
        action(x, top + 138, w, Action.SHOP);
        action(x, top + 160, w, Action.ITEMS);
        action(x, top + 182, w, Action.SKILLS);
        action(x, top + 204, w / 2 - 1, Action.ALL);
        action(x + w / 2 + 1, top + 204, w - w / 2 - 1, Action.HEAL);
        category = selector(listX, top + 30, listWidth, delta -> {
            modIndex = Math.floorMod(modIndex + delta, mods.size() + 1);
            filter(search.getValue());
        });
        search = addRenderableWidget(new EditBox(font, listX + 1, top + 54, listWidth - 24, 18, text("search")));
        search.setHint(text("search"));
        search.setValue(previous);
        search.setResponder(this::filter);
        button(listX + listWidth - 20, top + 53, 20, Component.literal("×"), () -> search.setValue(""));
        int count = (panelHeight - 103) / 21;
        for (int i = 0; i < count; i++) {
            int row = i;
            rows.add(button(listX, top + 78 + i * 21, listWidth, Component.empty(),
                    () -> send(Action.ASSIGN, filtered.get(offset + row).id())));
        }
        button(listX, top + panelHeight - 24, 30, Component.literal("<"), () -> scroll(-rows.size()));
        button(listX + listWidth - 30, top + panelHeight - 24, 30, Component.literal(">"), () -> scroll(rows.size()));
        filter(previous);
        tick();
    }

    private Button selector(int x, int y, int w, java.util.function.IntConsumer change) {
        button(x, y, 18, Component.literal("<"), () -> change.accept(-1));
        button(x + w - 18, y, 18, Component.literal(">"), () -> change.accept(1));
        return button(x + 19, y, w - 38, Component.empty(), () -> change.accept(1));
    }

    private Button action(int x, int y, int w, Action action) {
        return button(x, y, w, text(action.name().toLowerCase(Locale.ROOT)), () -> send(action, ""));
    }

    private Button button(int x, int y, int w, Component label, Runnable run) {
        return addRenderableWidget(Button.builder(label, b -> run.run()).bounds(x, y, w, 20).build());
    }

    private void updateTarget() {
        var info = players.isEmpty() ? null : minecraft.getConnection().getPlayerInfo(players.get(playerIndex));
        target.setMessage(info == null ? text("offline") : Component.literal(info.getProfile().getName()));
    }

    private void send(Action action, String id) {
        boolean round = action == Action.START || action == Action.STOP;
        if (!round && players.isEmpty()) return;
        UUID player = round ? minecraft.player.getUUID() : players.get(playerIndex);
        ClientPlayNetworking.send(new RoleTesterPackets.Request(action, player, id));
        if (round) onClose();
    }

    private void filter(String value) {
        String mod = modIndex == 0 ? "" : mods.get(modIndex - 1);
        category.setMessage(mod.isEmpty() ? text("mods") : Component.literal(mod));
        String query = value.strip().toLowerCase(Locale.ROOT);
        filtered = roles.stream().filter(row -> (mod.isEmpty() || mod.equals(row.mod()))
                && row.search().contains(query)).toList();
        offset = 0;
        scroll(0);
    }

    private void scroll(int delta) {
        offset = Mth.clamp(offset + delta, 0, Math.max(0, filtered.size() - rows.size()));
        for (int i = 0; i < rows.size(); i++) {
            Button button = rows.get(i);
            button.visible = offset + i < filtered.size();
            if (!button.visible) continue;
            Row row = filtered.get(offset + i);
            button.setMessage(Component.literal(row.name()).withColor(row.color()).append(
                    Component.literal(modIndex == 0 ? "   ·   " + row.mod() : "").withColor(0xAFC0CE)));
            button.setTooltip(Tooltip.create(Component.literal(row.id())));
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (x >= listX && x < listX + listWidth && y >= top + 75 && y < top + panelHeight) {
            scroll(-(int) Math.signum(dy) * 3);
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override public void tick() {
        if (minecraft.level == null) return;
        var status = SREGameWorldComponent.KEY.get(minecraft.level).getGameStatus();
        start.active = status == SREGameWorldComponent.GameStatus.INACTIVE;
        stop.active = status == SREGameWorldComponent.GameStatus.ACTIVE;
        for (Button row : rows) row.active = stop.active && !players.isEmpty();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x88060A10);
        g.fill(left, top, left + panelWidth, top + panelHeight, 0xF8182431);
        g.fill(left, top, left + panelWidth, top + 2, 0xFFFFC467);
        g.fill(listX - 5, top + 27, listX - 4, top + panelHeight - 7, 0xFF415266);
        g.drawString(font, title, left + 10, top + 10, 0xFFFFCF7C);
        g.drawString(font, text("target"), left + 10, top + 79, 0xFF8DDBCB);
        g.drawString(font, text("roles"), listX, top + 10, 0xFF8DDBCB);
        if (filtered.isEmpty()) g.drawCenteredString(font, text("empty"), listX + listWidth / 2, top + 92, 0xFFCAD6DE);
        g.drawCenteredString(font, (filtered.isEmpty() ? 0 : offset + 1) + "–"
                + Math.min(offset + rows.size(), filtered.size()) + " / " + filtered.size(),
                listX + listWidth / 2, top + panelHeight - 18, 0xFFCAD6DE);
    }
}
