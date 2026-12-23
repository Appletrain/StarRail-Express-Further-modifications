package com.habitrain.core.client.gui.menu;

import com.habitrain.core.network.PlayerSyncPackets.*;
import com.habitrain.core.sync.SyncSettings.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

public final class PlayerSyncScreen extends Screen {
    private static final String[] GROUPS = {"vanilla", "sre", "lottery", "matches", "extras"};
    private static final int[] INTERVALS = {5, 10, 15, 30, 60, 120, 300, 600, 1800, 3600};
    private final Screen parent;
    private final boolean[] flags = new boolean[5];
    private Mode mode = Mode.OFF;
    private int seconds = 30, tick, deadline;
    private UUID pending;
    private Result last;
    private String state = "waiting";
    private final List<Button> controls = new ArrayList<>();
    private Button run, refresh;
    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.habitrain_core.sync." + key, args);
    }
    public PlayerSyncScreen(Screen parent) {
        super(tr("title"));
        this.parent = parent;
    }
    @Override protected void init() {
        controls.clear();
        int w = Math.min(396, width - 32), x = (width - w) / 2, y = height / 2 - 67;
        int half = (w - 4) / 2;
        controls.add(button(x, y, half, tr("mode." + lower(mode)), b -> {
            mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
            b.setMessage(tr("mode." + lower(mode)));
        }));
        controls.add(button(x + half + 4, y, half, tr("seconds", seconds), b -> {
            seconds = Arrays.stream(INTERVALS).filter(v -> v > seconds).findFirst().orElse(5);
            b.setMessage(tr("seconds", seconds));
        }));
        for (int i = 0; i < flags.length; i++) {
            int index = i;
            controls.add(button(x + (i % 2) * (half + 4), y + 27 + (i / 2) * 23, half, label(i), b -> {
                flags[index] = !flags[index];
                b.setMessage(label(index));
            }));
        }
        run = button(x + half + 4, y + 73, half, tr("run"), b -> send(Action.RUN));
        int third = (w - 8) / 3;
        controls.add(button(x, y + 122, third, tr("save"), b -> send(Action.SAVE)));
        refresh = button(x + third + 4, y + 122, third, tr("refresh"), b -> send(Action.READ));
        button(x + 2 * (third + 4), y + 122, third, Component.translatable("gui.back"), b -> onClose());
        if (last == null && pending == null) send(Action.READ);
        update();
    }
    private Button button(int x, int y, int width, Component label, Button.OnPress press) {
        return addRenderableWidget(MenuTheme.brassButton(label, press, x, y, width, 20, MenuTheme.ACCENT_AMBER));
    }
    private static String lower(Enum<?> e) { return e.name().toLowerCase(Locale.ROOT); }
    private Component label(int i) { return tr(GROUPS[i], tr(flags[i] ? "on" : "off")); }
    private void update() {
        boolean edit = last != null && last.status() != Status.DENIED && pending == null;
        controls.forEach(b -> b.active = edit);
        run.active = edit && last.options().mode() != Mode.OFF && last.status() != Status.BUSY;
        refresh.active = pending == null;
    }
    private void send(Action action) {
        if (minecraft.getConnection() == null || minecraft.hasSingleplayerServer()
                || !ClientPlayNetworking.canSend(Request.TYPE)) { state = "offline"; return; }
        pending = UUID.randomUUID();
        deadline = tick + 160;
        state = "waiting";
        update();
        ClientPlayNetworking.send(new Request(pending, action, last == null ? 0 : last.revision(),
                new Options(mode, seconds, flags[0], flags[1], flags[2], flags[3], flags[4])));
    }
    public void accept(Result result) {
        if (!result.request().equals(pending)) return;
        pending = null;
        last = result;
        state = lower(last.status());
        Options o = last.options();
        mode = o.mode(); seconds = o.seconds();
        flags[0] = o.vanilla(); flags[1] = o.sre(); flags[2] = o.lottery();
        flags[3] = o.matches(); flags[4] = o.extras();
        rebuildWidgets();
    }
    @Override public void tick() {
        if (++tick >= deadline && pending != null) { pending = null; state = "timeout"; update(); }
    }
    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        int w = Math.min(396, width - 32), y = height / 2 - 67;
        g.fill(0, 0, width, height, 0xB0050911);
        MenuTheme.panel(g, (width - w) / 2 - 10, y - 44, w + 20, 198);
        g.drawCenteredString(font, title, width / 2, y - 35, MenuTheme.BRASS_HI);
        g.drawCenteredString(font, tr("status." + state), width / 2, y - 18, MenuTheme.TEXT_PRIMARY);
        Component info = last == null ? tr("access") : tr("counts", last.uploaded(), last.applied(), last.deferred(), last.errors());
        g.drawCenteredString(font, info, width / 2, y + 103, MenuTheme.TEXT_SECONDARY);
        super.render(g, mx, my, delta);
    }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {}
    @Override public void onClose() { minecraft.setScreen(parent); }
}
