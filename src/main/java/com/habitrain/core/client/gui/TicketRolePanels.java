package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec.AvatarBadgeRenderer;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec.PlayerAvatarGridSpec;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec.Registry;
import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.network.PayloadSenders;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.client.tailor.DollTailorPlayerWidget;
import com.habitrain.core.client.tailor.DollTailorRosterView;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.game.sre.role.sins.component.LustComponent;
import com.habitrain.core.network.DollTailorActionPayload;
import com.habitrain.core.network.DollTailorStatePayload;
import com.habitrain.core.network.SlothSleepRosterPayload;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.contract.client.PlayerSeat;
import io.wifi.starrailexpress.game.GameUtils;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.agmas.noellesroles.client.PlayerPaginationHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Per-screen model. Built-in roles use their server-authorized rosters, including offline/dead entries. */
final class TicketRolePanels implements LimitedInventoryScreen.PanelAdapter, SlothSleepRosterView, DollTailorRosterView {
    private static final PlayerAvatarGridSpec TAILOR = new PlayerAvatarGridSpec(
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "tailor"), 10,
            Component.translatable("inventory.habitrain_core.player_strip.select_tailor_target"),
            self -> !EliminatedRestPromptState.isResting() && HabiRoles.isHabiRole(self, HabiRoles.DOLL_TAILOR_ID),
            (self, id, alive) -> true, AvatarBadgeRenderer.NONE, (self, id) -> DollTailorPlayerWidget.select(id));
    private static final PlayerAvatarGridSpec SLOTH = new PlayerAvatarGridSpec(
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "sloth"), 20,
            Component.translatable("inventory.habitrain_core.player_strip.select_sleep_target"),
            self -> !EliminatedRestPromptState.isResting() && HabiRoles.isHabiRole(self, SevenSins.SLOTH),
            (self, id, alive) -> true, AvatarBadgeRenderer.NONE, (self, id) -> SlothSleepPlayerWidget.select(id));
    private static final PlayerAvatarGridSpec LUST = new PlayerAvatarGridSpec(
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "lust"), 30,
            Component.translatable("screen.habitrain_core.sin_lust.choose_hint"),
            self -> !self.isSpectator() && !EliminatedRestPromptState.isResting() && HabiRoles.isHabiRole(self, SevenSins.LUST),
            (self, id, alive) -> true, AvatarBadgeRenderer.NONE, (self, id) -> LustCharmPlayerWidget.select(id));

    static void register() {
        Registry.register(TAILOR);
        Registry.register(SLOTH);
        Registry.register(LUST);
    }

    record Candidate(PlayerAvatarGridSpec panel, UUID id, boolean alive, Object entry) {}

    private final LimitedInventoryScreen screen;
    private final PlayerPaginationHelper<Candidate> pagination;
    private List<RoleInventoryPanelSpec> visible = List.of();
    private List<Candidate> candidates = List.of();
    private List<SlothSleepRosterPayload.Entry> slothEntries;
    private List<DollTailorStatePayload.Entry> tailorEntries = List.of();
    private List<LustComponent.CharmEntry> charms = List.of();
    private UUID selected;
    private boolean ready;
    private boolean dirty;

    TicketRolePanels(LimitedInventoryScreen screen) {
        this.screen = screen;
        pagination = new PlayerPaginationHelper<>(this::widget, new PlayerPaginationHelper.PaginationTextProvider() {
            @Override public String getPageTranslationKey() { return "hud.pagination.page"; }
            @Override public String getPrevTranslationKey() { return "hud.pagination.prev"; }
            @Override public String getNextTranslationKey() { return "hud.pagination.next"; }
        });
        pagination.setEntryNameResolver(TicketRolePanels::candidateName);
    }

    private static String candidateName(Candidate candidate) {
        if (candidate == null) {
            return null;
        }
        return switch (candidate.entry()) {
            case SlothSleepRosterPayload.Entry entry -> entry.playerName();
            case DollTailorStatePayload.Entry entry -> entry.name();
            case LustComponent.CharmEntry entry -> entry.name();
            case net.minecraft.client.multiplayer.PlayerInfo info ->
                    info.getProfile() != null ? info.getProfile().getName() : null;
            default -> null;
        };
    }

    @Override
    public void beforeInit() {
        // Menu permissions are evaluated while the screen is still building its widgets.
        visible = Registry.getVisiblePanels(screen.player);
        if (visible.stream().anyMatch(PlayerAvatarGridSpec.class::isInstance)) {
            // Reserve space before shop layout, even while a server roster is pending or empty.
            InventoryShopLayoutAccess.reserveRoleSelection(screen);
        }
    }

    @Override
    public void afterInit() {
        pagination.clearManagedWidgets(screen);
        requestRosters(List.of());
        refresh();
    }

    private void requestRosters(List<RoleInventoryPanelSpec> previous) {
        dirty = true;
        if (visible.contains(SLOTH) && !previous.contains(SLOTH)) {
            slothEntries = null;
            PayloadSenders.requestSlothSleepRoster();
        }
        if (visible.contains(TAILOR) && !previous.contains(TAILOR)) {
            tailorEntries = DollTailorClient.state().entries();
            if (ClientPlayNetworking.canSend(DollTailorActionPayload.TYPE)) {
                ClientPlayNetworking.send(new DollTailorActionPayload(null));
            }
        }
    }

    @Override
    public void habitrain$setSleepTargets(List<SlothSleepRosterPayload.Entry> entries) {
        if (!SLOTH.visibilityPredicate().test(screen.player)) return;
        slothEntries = List.copyOf(entries);
        dirty = true;
        refresh();
    }

    @Override
    public void habitrain$tailorRoster(List<DollTailorStatePayload.Entry> entries) {
        if (!TAILOR.visibilityPredicate().test(screen.player)) return;
        if (entries.stream().map(DollTailorStatePayload.Entry::id).toList().equals(
                tailorEntries.stream().map(DollTailorStatePayload.Entry::id).toList())) return;
        tailorEntries = List.copyOf(entries);
        dirty = true;
        refresh();
    }

    @Override
    public void beforeRender(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var panels = Registry.getVisiblePanels(screen.player);
        if (!panels.equals(visible)) {
            var previous = visible;
            visible = panels;
            requestRosters(previous);
        }
        refresh();
        for (var child : screen.children()) {
            if (child instanceof RoleInventoryPanelSpec.LiveAvatar avatar) avatar.syncCustomSeatState();
        }
        if (!candidates.isEmpty()) pagination.drawPagination(graphics, screen, InventoryShopLayoutAccess.centerY(screen));
        if (visible.contains(SLOTH) && slothEntries != null && slothEntries.isEmpty()) {
            hint(graphics, Component.translatable("screen.habitrain_core.sin_sloth.no_targets"), 0xFFB8AECF, 80);
        } else if (visible.contains(TAILOR) && tailorEntries.isEmpty()) {
            hint(graphics, Component.translatable("screen.habitrain_core.doll_tailor.empty"), 0xFFDABF89, 80);
        } else if (visible.contains(LUST)) {
            long ticks = LustComponent.KEY.get(screen.player).selectionTicksLeft();
            Component text = charms.isEmpty() ? Component.translatable("message.habitrain_core.sin_lust.no_targets")
                    : ready ? LUST.headerTitle()
                    : Component.translatable("message.habitrain_core.sin_lust.selection_cooldown", (ticks + 19) / 20);
            hint(graphics, text, 0xFFEF9BCC, 58);
        } else if (!candidates.isEmpty()) {
            hint(graphics, candidates.getFirst().panel().headerTitle(), 0xFFDABF89, 58);
        }
    }

    private void hint(GuiGraphics graphics, Component text, int color, int offset) {
        if (InventoryShopLayoutAccess.isStripManagedScreen(screen)) {
            InventoryShopLayoutAccess.registerSelectionHint(screen, text, color);
        } else {
            graphics.drawCenteredString(Minecraft.getInstance().font, text, screen.width / 2,
                    InventoryShopLayoutAccess.centerY(screen) + offset, color);
        }
    }

    private void refresh() {
        LocalPlayer player = screen.player;
        if (visible.contains(LUST)) {
            var state = LustComponent.KEY.get(player);
            dirty |= !state.roster().equals(charms) || !Objects.equals(selected, state.selected())
                    || ready != (state.selectionTicksLeft() == 0);
            charms = state.roster();
            selected = state.selected();
            ready = state.selectionTicksLeft() == 0;
        }
        if (!dirty && visible.stream().noneMatch(spec -> spec instanceof PlayerAvatarGridSpec
                && spec != LUST && spec != TAILOR && spec != SLOTH)) return;
        List<Candidate> next = new ArrayList<>();
        for (var panel : visible) {
            if (!(panel instanceof PlayerAvatarGridSpec grid)) continue;
            if (grid == TAILOR) {
                for (var e : tailorEntries) next.add(new Candidate(grid, e.id(), true, e));
            } else if (grid == SLOTH) {
                if (slothEntries != null)
                    for (var e : slothEntries) next.add(new Candidate(grid, e.playerId(), true, e));
            } else if (grid == LUST) {
                for (var e : charms) next.add(new Candidate(grid, e.id(), e.alive(), e));
            } else {
                for (var info : player.connection.getOnlinePlayers()) {
                    UUID id = info.getProfile().getId();
                    var entity = player.level().getPlayerByUUID(id);
                    boolean alive = entity != null && GameUtils.isPlayerAliveAndSurvival(entity);
                    if (grid.candidateFilter().test(player, id, alive)) next.add(new Candidate(grid, id, alive, info));
                }
            }
        }
        if (!dirty && candidates.equals(next)) return;
        dirty = false;
        candidates = List.copyOf(next);
        if (!candidates.isEmpty()) InventoryShopLayoutAccess.reserveRoleSelection(screen);
        pagination.setPlayerEntries(candidates);
        if (candidates.isEmpty()) pagination.clearManagedWidgets(screen);
        else pagination.refreshPage(screen);
    }

    private Button widget(int x, int y, Candidate candidate, int index) {
        var grid = candidate.panel();
        var player = screen.player;
        Runnable select = () -> {
            if (grid.visibilityPredicate().test(player) && grid.candidateFilter().test(player, candidate.id(), candidate.alive()))
                grid.onCandidateClicked().accept(player, candidate.id());
        };
        Button button = switch (candidate.entry()) {
            case SlothSleepRosterPayload.Entry entry -> new SlothSleepPlayerWidget(x, y, entry, select);
            case DollTailorStatePayload.Entry entry -> new DollTailorPlayerWidget(x, y, entry, select);
            case LustComponent.CharmEntry entry -> new LustCharmPlayerWidget(x, y, entry, select);
            default -> {
                var factory = Registry.widgetFactory(grid);
                yield factory == null ? new PanelPlayerWidget(x, y, candidate, select)
                        : factory.create(screen, x, y, (net.minecraft.client.multiplayer.PlayerInfo) candidate.entry());
            }
        };
        screen.addDrawableChild(button);
        return button;
    }

    static final class PanelPlayerWidget extends Button implements PlayerSeat {
        private final Candidate row;
        private String cachedTooltipName;

        PanelPlayerWidget(int x, int y, Candidate row, Runnable select) {
            super(x, y, 16, 16, Component.literal(playerName(row)), button -> select.run(), DEFAULT_NARRATION);
            this.row = row;
            syncTooltip(playerName(row));
        }

        private static String playerName(Candidate row) {
            if (row.entry() instanceof PlayerInfo info && info.getProfile() != null && info.getProfile().getName() != null) {
                return info.getProfile().getName();
            }
            return row.id().toString();
        }

        private void syncTooltip(@Nullable String name) {
            if (name == null || name.isEmpty() || Objects.equals(this.cachedTooltipName, name)) {
                return;
            }
            this.cachedTooltipName = name;
            setMessage(Component.literal(name));
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(name)));
        }

        @Override
        public @Nullable PlayerInfo seatInfo() {
            var mc = Minecraft.getInstance();
            var connection = mc == null ? null : mc.getConnection();
            var live = connection == null ? null : connection.getPlayerInfo(row.id());
            if (live != null) {
                return live;
            }
            return row.entry() instanceof PlayerInfo info ? info : null;
        }

        @Override
        public UUID seatId() {
            return row.id();
        }

        @Override
        public @Nullable Component seatLabel() {
            var info = seatInfo();
            var game = io.wifi.starrailexpress.api.role.RoleClient.game();
            boolean resting = com.habitrain.core.game.sre.rest.ClientRestingPlayersState.isResting(row.id());
            boolean visibleTeammate = game != null && game.isVisibleTeammate(row.id());
            return resolveSeatLabel(info, resting, visibleTeammate);
        }

        static @Nullable Component resolveSeatLabel(
                @Nullable PlayerInfo info,
                boolean resting,
                boolean visibleTeammate
        ) {
            if (info != null) {
                var mode = info.getGameMode();
                if (resting || (mode != net.minecraft.world.level.GameType.ADVENTURE
                        && mode != net.minecraft.world.level.GameType.SURVIVAL)) {
                    return Component.translatable("hud.general.dead").withStyle(net.minecraft.ChatFormatting.RED);
                }
            }
            if (visibleTeammate) {
                return Component.translatable("hud.general.killer_friend").withStyle(net.minecraft.ChatFormatting.GOLD);
            }
            return null;
        }

        void renderBadge(GuiGraphics graphics, int x, int y, int size) {
            row.panel().badgeRenderer().renderBadge(graphics, row.id(), x, y, size);
        }

        @Override protected void renderWidget(GuiGraphics graphics, int x, int y, float delta) {
            var info = seatInfo();
            if (info != null && info.getProfile() != null) {
                syncTooltip(info.getProfile().getName());
            }
            var skin = info == null ? DefaultPlayerSkin.get(row.id()) : info.getSkin();
            graphics.setColor(active ? 1F : 0.35F, active ? 1F : 0.35F, active ? 1F : 0.35F, 1F);
            graphics.blitSprite(io.wifi.starrailexpress.util.ShopEntry.Type.TOOL.getTexture(), getX() - 7, getY() - 7, 30, 30);
            PlayerFaceRenderer.draw(graphics, skin.texture(), getX(), getY(), 16);
            graphics.setColor(1F, 1F, 1F, 1F);
            renderBadge(graphics, getX(), getY(), 16);
            if (isHoveredOrFocused()) {
                graphics.fill(getX(), getY(), getX() + 16, getY() + 16, 0x80FFFFFF);
            }
            var label = seatLabel();
            if (label != null) {
                var mc = Minecraft.getInstance();
                if (mc != null && mc.font != null) {
                    graphics.drawCenteredString(mc.font, label, getX() + 8, getY() + 17, 0xFFFFFF);
                }
            }
        }

        @Override
        public void renderString(GuiGraphics graphics, net.minecraft.client.gui.Font font, int color) {}
    }

    @Override
    public void updateMenuButtons(List<? extends Button> buttons) {
        TicketMenuAdapter.applyPermissions(buttons, visible);
    }

    @Override
    public void renderWaitingButton(GuiGraphics graphics, Button button) {
        if (!button.visible || button.active || !TicketMenuAdapter.protectedButton(button)) return;
        graphics.fill(button.getX(), button.getY(), button.getX() + button.getWidth(), button.getY() + button.getHeight(), 0x70000000);
        graphics.renderOutline(button.getX(), button.getY(), button.getWidth(), button.getHeight(), -11908534);
    }
}
