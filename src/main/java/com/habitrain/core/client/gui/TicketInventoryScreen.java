package com.habitrain.core.client.gui;

import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.api.role.RoleSeats;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedHandledScreen;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.client.util.ClientKeyEdgeGuard;
import io.wifi.starrailexpress.util.ShopEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * 背包车票化：等待开局时把上游背包面板换成「乘车凭证」车票页（{@link TicketInventoryLayer}）；
 * 对局中将商店、快捷栏和角色选人区统一排布；放不下时恢复上游商店布局。
 *
 * <p>上游的菜单按钮、翻页箭头与参与按钮仍然创建（其它 mixin 依赖它们），只是隐藏起来，
 * 由邮票与票价框代为触发；等待时快捷栏槽位改排到车票的「随身行李」格里。</p>
 */
public final class TicketInventoryScreen extends LimitedInventoryScreen
        implements TicketShopRenderer.ScreenAccess, InventoryShopLayoutAccess {
    private static final int[] HABITRAIN$HIDDEN_SLOT = {-10000, -10000};

    private TicketInventoryLayer habitrain$ticket;
    private TicketMenuTray habitrain$tray;
    private TicketPerformanceButton habitrain$modeButton;
    private TicketShopRenderer habitrain$shop;
    private AppleInventoryCrewDocket habitrain$crewDocket;
    private AppleInventoryPlayerStrip habitrain$playerStrip;
    private boolean habitrain$shopActive;
    private boolean habitrain$expandedShop;
    private boolean habitrain$roleSelection;
    private boolean habitrain$initializing;
    private final Map<Button, Integer> habitrain$directRoleWidgets = new IdentityHashMap<>();
    private boolean habitrain$directRoleOverflow;
    private boolean habitrain$openedWhileResting;
    private long habitrain$inGameBackdropOpenedAtMs = -1L;
    private InGameInventoryChoreography habitrain$choreography;
    private long habitrain$choreographyLastNs = -1L;
    private boolean habitrain$allowingFinalClose;
    private int habitrain$lastShopLeftReserve = -1;
    private boolean habitrain$lastLightweightMode;
    private final SpatialInventoryController habitrain$spatial = new SpatialInventoryController();
    private int habitrain$ticketDrag = -1;
    private boolean habitrain$pressedInSpace;

    public TicketInventoryScreen(LocalPlayer player) {
        super(player);
    }

    @Override protected StoreItemWidget createShopWidget(ShopEntry entry, int index) {
        return new TicketShopItem(this, entry, index);
    }

    @Override protected void renderContainer(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        SpatialInventoryController.render(this, graphics, mouseX, mouseY,
                (canvas, u, v) -> super.renderContainer(canvas, u, v, delta));
    }

    @Override protected void drawCarriedStack(GuiGraphics graphics, ItemStack stack, int left, int top, String count) {
        if (graphics instanceof SpatialInventoryFbo.Canvas canvas) {
            int offsetX = left + x - canvas.mouseX();
            int offsetY = top + y - LimitedHandledScreen.getYOffset() - canvas.mouseY();
            canvas.deferCursor((parent, mx, my) -> super.drawCarriedStack(parent, stack,
                    mx + offsetX, my + offsetY, count));
        } else {
            super.drawCarriedStack(graphics, stack, left, top, count);
        }
    }

    @Override protected boolean isGameActive() { return habitrain$gameRunning(); }
    @Override public boolean isRoundInventoryActive() { return habitrain$gameRunning(); }
    @Override public int getLowerContentBottomY() {
        if (!habitrain$gameView()) {
            return super.getLowerContentBottomY();
        }
        if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null && habitrain$playerStrip.isVisible()) {
            int stripTop = habitrain$playerStrip.topOrNegative();
            if (stripTop >= 0) {
                return stripTop + TicketShopLayout.PLAYER_STRIP_HEIGHT;
            }
        }
        return this.y + TicketShopLayout.HOTBAR_HEIGHT;
    }

    @Override public List<ShopEntry> getShopEntries() {
        if (EliminatedRestPromptState.isResting()) return List.of();
        List<ShopEntry> auditOverride = TicketShopRenderer.getAuditShopEntriesOverride();
        return auditOverride != null ? auditOverride : super.getShopEntries();
    }

    private static boolean habitrain$gameRunning() {
        return !EliminatedRestPromptState.isResting()
                && RoleClient.game() != null
                && RoleClient.game().isRunning();
    }

    private boolean habitrain$ticketView() {
        return habitrain$ticket != null && habitrain$ticket.usable() && !habitrain$gameRunning();
    }

    private boolean habitrain$gameView() {
        return habitrain$tray != null && habitrain$ticket != null && habitrain$ticket.usable() && habitrain$gameRunning();
    }

    @Override
    public int habitrain$inventoryCenterY() {
        return habitrain$gameView() && (habitrain$expandedShop || habitrain$isPlayerStripActive())
                ? this.y : (this.height - TicketShopLayout.HOTBAR_HEIGHT) / 2;
    }

    @Override
    public void habitrain$reserveRoleSelection() {
        if (habitrain$roleSelection) return;
        habitrain$roleSelection = true;
        if (!habitrain$initializing && habitrain$shop != null) refreshShopLayout();
    }

    @Override
    public boolean habitrain$isPlayerStripActive() {
        return habitrain$gameRunning()
                && ClientVisualPreferences.isDecoratedShopEnabled()
                && (habitrain$ticket == null || habitrain$ticket.usable());
    }

    @Override
    public void habitrain$registerSelectionHint(@Nullable Component hint, int accentColor) {
        if (habitrain$playerStrip == null) {
            habitrain$playerStrip = new AppleInventoryPlayerStrip();
        }
        habitrain$playerStrip.registerHint(hint, accentColor);
        if (hint != null && !hint.getString().isBlank()) {
            habitrain$reserveRoleSelection();
        }
    }

    @Override
    public int habitrain$playerStripTop() {
        if (habitrain$playerStrip != null && habitrain$playerStrip.isVisible()) {
            return habitrain$playerStrip.topOrNegative();
        }
        return this.y + TicketShopLayout.HOTBAR_HEIGHT + TicketShopLayout.HOTBAR_PLAYER_GAP;
    }

    @Override
    public int habitrain$playerStripLeft() {
        if (habitrain$playerStrip != null && habitrain$playerStrip.isVisible()) {
            return habitrain$playerStrip.leftBoundOrMax();
        }
        return Integer.MAX_VALUE;
    }

    @Override
    public double @Nullable [] habitrain$playerStripPlaqueCenter(int index) {
        return null;
    }

    @Override
    public void habitrain$pinPlayerStripClickPulseForAudit(int index, float pulse01) {
    }

    private float habitrain$trayScale() {
        return AppleInventoryPlayerStrip.resolveTrayScale(this.width, this.height);
    }

    private int habitrain$resolveShopLeftReserve() {
        if (!habitrain$gameRunning()) {
            return 0;
        }
        boolean occupyingLeft = ClientVisualPreferences.isCrewDocketPinned()
                || (habitrain$crewDocket != null && habitrain$crewDocket.isPinnedOrExpanded());
        if (!occupyingLeft) {
            return 0;
        }
        double gs = (this.minecraft != null && this.minecraft.getWindow() != null)
                ? this.minecraft.getWindow().getGuiScale()
                : 0.0;
        return AppleInventoryCrewDocket.solveShopLeftReserve(this.width, this.height, gs, true);
    }

    private boolean habitrain$isClosingAnimated() {
        return habitrain$choreography != null && habitrain$choreography.isExiting();
    }

    private void habitrain$finishDeferredClose() {
        if (habitrain$choreography != null) {
            habitrain$choreography.cancelExit();
        }
        if (this.minecraft != null && this.minecraft.screen == (Object) this) {
            habitrain$allowingFinalClose = true;
            try {
                super.onClose();
            } finally {
                habitrain$allowingFinalClose = false;
            }
        }
    }

    private Set<Object> habitrain$coreExcludedButtons() {
        Set<Object> set = Collections.newSetFromMap(new IdentityHashMap<>());
        if (shopWidgets != null) set.addAll(shopWidgets);
        if (shopPrevPageButton != null) set.add(shopPrevPageButton);
        if (shopNextPageButton != null) set.add(shopNextPageButton);
        if (waitingMenuButtons != null) set.addAll(waitingMenuButtons);
        if (waitingPrevPageButton != null) set.add(waitingPrevPageButton);
        if (waitingNextPageButton != null) set.add(waitingNextPageButton);
        if (participationButton != null) set.add(participationButton);
        if (menuButton != null) set.add(menuButton);
        if (menuSelections != null) set.addAll(menuSelections);
        return set;
    }

    private void habitrain$onShopStyleToggled() {
        habitrain$syncTicketState();
        if (habitrain$gameView()) {
            this.clearWidgets();
            this.init();
        }
    }

    @Override protected void init() {
        habitrain$resetShopLayout();
        super.init();
        habitrain$installTicket();
    }

    private void habitrain$resetShopLayout() {
        habitrain$spatial.stop(false);
        habitrain$initializing = true;
        habitrain$openedWhileResting = EliminatedRestPromptState.isResting();
        // Cleared per open; {@link #habitrain$roleSelectionVisible()} re-derives it from the widgets
        // that role screens actually added during this init, independent of injection order.
        habitrain$roleSelection = false;
        habitrain$expandedShop = false;
        habitrain$directRoleWidgets.clear();
        habitrain$directRoleOverflow = false;
        if (habitrain$playerStrip == null) {
            habitrain$playerStrip = new AppleInventoryPlayerStrip();
        }
        habitrain$playerStrip.onScreenInit();
        if (habitrain$shop != null) {
            habitrain$shop.resetScroll();
        }
    }

    private void habitrain$installTicket() {
        if (habitrain$modeButton == null) {
            habitrain$modeButton = new TicketPerformanceButton();
        }
        if (habitrain$ticket == null) {
            habitrain$ticket = new TicketInventoryLayer(habitrain$modeButton);
        }
        habitrain$ticket.rebuild(waitingMenuButtons, participationButton);
        habitrain$ticket.layout(this.width, this.height);
        this.addWidget(habitrain$ticket);
        if (habitrain$tray == null) {
            habitrain$tray = new TicketMenuTray(habitrain$modeButton,
                    new TicketShopStyleButton(this::habitrain$onShopStyleToggled));
        }
        LimitedInventoryScreen self = this;
        habitrain$tray.rebuild(menuSelections, self::toggleViewMenu, () -> this.isMenuOpen);
        habitrain$tray.layout(this.width, this.height);
        this.addWidget(habitrain$tray);
        if (habitrain$choreography == null) habitrain$choreography = new InGameInventoryChoreography();
        habitrain$choreography.reset(LightMotion.disabled());
        habitrain$choreographyLastNs = System.nanoTime();
        habitrain$allowingFinalClose = false;
        if (habitrain$shop == null) habitrain$shop = new TicketShopRenderer();
        if (habitrain$crewDocket == null) habitrain$crewDocket = new AppleInventoryCrewDocket();
        if (habitrain$playerStrip == null) habitrain$playerStrip = new AppleInventoryPlayerStrip();
        habitrain$tray.bindChoreography(habitrain$choreography);
        habitrain$shop.bindChoreography(habitrain$choreography);
        habitrain$crewDocket.bindChoreography(habitrain$choreography);
        habitrain$playerStrip.bindChoreography(habitrain$choreography);
        habitrain$crewDocket.onScreenInit();
        int leftReserve = habitrain$resolveShopLeftReserve();
        habitrain$lastShopLeftReserve = leftReserve;
        if (habitrain$isPlayerStripActive()) {
            habitrain$playerStrip.commitFrameHint();
            habitrain$playerStrip.syncWidgets(self, habitrain$coreExcludedButtons(),
                    this.y, habitrain$trayScale(), EliminatedRestPromptState.isResting());
            if (habitrain$playerStrip.hasRoleContent()) {
                habitrain$roleSelection = true;
            }
        }
        habitrain$initializing = false;
        habitrain$syncTicketState();
        refreshShopLayout();
        if (habitrain$gameView() && habitrain$crewDocket != null) {
            habitrain$syncCrewDocketAndShopAvoidance(-10000, -10000, false, true, false);
        }
        if (habitrain$isPlayerStripActive()) {
            habitrain$playerStrip.prepareLayout(self, this.y, habitrain$trayScale(), false, habitrain$crewDocket);
        }
        habitrain$hideUpstreamWaitingWidgets();
        habitrain$hideUpstreamGameMenu();
        io.wifi.utils.client.betterrender.OptimizedTextRenderer.INSTANCE.markTickDirty();
    }

    @Override protected void updateWaitingMenuVisibility() {
        super.updateWaitingMenuVisibility();
        habitrain$hideUpstreamWaitingWidgets();
        habitrain$hideUpstreamGameMenu();
    }

    @Override public void toggleViewMenu(boolean open) {
        super.toggleViewMenu(open);
        habitrain$hideUpstreamGameMenu();
    }

    private void habitrain$syncTicketState() {
        if (habitrain$ticket == null || habitrain$tray == null) return;
        habitrain$ticket.sync(waitingMenuButtons, participationButton);
        habitrain$tray.sync(menuSelections);
        boolean lightweight = ClientVisualPreferences.isLowMotionEnabled();
        boolean lightweightChanged = (lightweight != habitrain$lastLightweightMode);
        habitrain$lastLightweightMode = lightweight;
        habitrain$ticket.setLightweight(lightweight);
        habitrain$tray.setLightweight(lightweight);
        habitrain$ticket.setShowing(habitrain$ticketView());
        habitrain$spatial.sync(this, habitrain$ticket, habitrain$ticketView());
        habitrain$tray.setActive(habitrain$gameView());
        boolean decoratedShop = habitrain$gameView() && ClientVisualPreferences.isDecoratedShopEnabled();
        if (habitrain$shop != null && (decoratedShop != habitrain$shopActive || (lightweightChanged && decoratedShop))) {
            habitrain$shopActive = decoratedShop;
            refreshShopLayout();
        }
    }

    /**
     * Dims the underlying 3D carriage world and passive HUD by 20% while the in-game inventory is open,
     * before role-pagination labels or inventory foreground widgets draw.
     */
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        boolean running = habitrain$gameRunning();
        long nowNs = System.nanoTime();
        boolean lowMotion = LightMotion.disabled();
        if ((running || habitrain$isClosingAnimated()) && habitrain$choreography != null) {
            float dtSec = habitrain$choreographyLastNs < 0L
                    ? 0.0f
                    : Math.max(0.0f, (nowNs - habitrain$choreographyLastNs) * 1.0e-9f);
            habitrain$choreography.step(dtSec, lowMotion, ClientVisualPreferences.isLowMotionEnabled());
            if (habitrain$choreography.isExitComplete()) {
                habitrain$finishDeferredClose();
                return;
            }
        }
        habitrain$choreographyLastNs = nowNs;
        if (running) {
            long now = Util.getMillis();
            if (habitrain$inGameBackdropOpenedAtMs < 0L) {
                habitrain$inGameBackdropOpenedAtMs = now;
            }
            boolean animated = !lowMotion;
            long backdropElapsed = habitrain$choreography != null
                    ? habitrain$choreography.effectiveBackdropElapsedMs()
                    : (now - habitrain$inGameBackdropOpenedAtMs);
            float backdropExitMul = habitrain$choreography != null
                    ? habitrain$choreography.backdropExitMultiplier()
                    : 1.0f;
            try {
                InGameInventoryBackdrop.render(graphics, this.width, this.height,
                        backdropElapsed, animated, backdropExitMul);
            } catch (RuntimeException ignored) {
                RenderSystem.enableDepthTest();
            }
        } else {
            habitrain$inGameBackdropOpenedAtMs = -1L;
        }
        try {
            renderTicketFrame(graphics, mouseX, mouseY, delta);
        } catch (RuntimeException error) {
            if (!habitrain$spatial.displayed()) throw error;
            // The on-screen tooltip pass is outside the container's FBO guard.
            habitrain$spatial.fail(error);
            renderTicketFrame(graphics, mouseX, mouseY, delta);
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (graphics instanceof SpatialInventoryFbo.Canvas) {
            // Skip LimitedHandledScreen's independent full-screen dither pass.
            drawBackground(graphics, delta, mouseX, mouseY);
        } else {
            super.renderBackground(graphics, mouseX, mouseY, delta);
        }
    }

    @Override
    public void renderTransparentBackground(GuiGraphics graphics) {
        if (!habitrain$gameRunning() && !habitrain$ticketView()) {
            super.renderTransparentBackground(graphics);
        }
    }

    private void renderTicketFrame(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        habitrain$prepareFrame(graphics, mouseX, mouseY, delta);
        super.render(graphics, mouseX, mouseY, delta);
        habitrain$drawTicketOverlay(graphics, mouseX, mouseY, delta);
    }

    private void habitrain$prepareFrame(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        habitrain$syncTicketState();
        boolean stripActive = habitrain$isPlayerStripActive();
        if (!stripActive) {
            if (habitrain$playerStrip != null) {
                habitrain$playerStrip.restoreHiddenWidgets(this);
            }
            habitrain$syncDirectRoleWidgets();
        }
        habitrain$hideUpstreamWaitingWidgets();
        habitrain$hideUpstreamGameMenu();
        if (habitrain$gameView()) {
            LimitedInventoryScreen self = this;
            boolean trayHover = habitrain$tray.isMouseOver(mouseX, mouseY);

            int leftReserve = habitrain$resolveShopLeftReserve();
            boolean reserveChanged = (leftReserve != habitrain$lastShopLeftReserve);
            if (reserveChanged) {
                habitrain$lastShopLeftReserve = leftReserve;
                refreshShopLayout();
            }
            if (stripActive && habitrain$playerStrip != null) {
                habitrain$playerStrip.commitFrameHint();
                boolean roleChanged = habitrain$playerStrip.syncWidgets(self, habitrain$coreExcludedButtons(),
                        this.y, habitrain$trayScale(), EliminatedRestPromptState.isResting());
                boolean hasRoleNow = habitrain$playerStrip.hasRoleContent();
                if (roleChanged || (hasRoleNow != habitrain$roleSelection)) {
                    habitrain$roleSelection = hasRoleNow;
                    refreshShopLayout();
                }
            }

            habitrain$syncCrewDocketAndShopAvoidance(mouseX, mouseY, true, false, trayHover);
            boolean pointerBlocked = trayHover || (habitrain$crewDocket != null
                    && habitrain$crewDocket.isBlockingUnderlyingPointer(mouseX, mouseY));
            if (stripActive && habitrain$playerStrip != null) {
                habitrain$playerStrip.prepareLayout(self, this.y, habitrain$trayScale(), pointerBlocked, habitrain$crewDocket);
            }
            habitrain$shop.beginFrame(self.getShopEntries(), pointerBlocked);
        } else {
            if (habitrain$crewDocket != null) {
                habitrain$crewDocket.setInactive();
            }
            if (habitrain$playerStrip != null) {
                if (EliminatedRestPromptState.isResting()) {
                    habitrain$playerStrip.syncWidgets(this, habitrain$coreExcludedButtons(),
                            this.y, habitrain$trayScale(), true);
                } else {
                    habitrain$playerStrip.restoreHiddenWidgets(this);
                }
            }
        }
    }

    private void habitrain$syncCrewDocketAndShopAvoidance(
            int mouseX, int mouseY, boolean advanceAnim, boolean snap, boolean trayHover
    ) {
        if (habitrain$crewDocket == null) {
            return;
        }
        LimitedInventoryScreen self = this;
        boolean stripActive = habitrain$isPlayerStripActive();
        TicketShopLayout baseShop = habitrain$expandedShop && habitrain$shop != null
                ? habitrain$shop.baseLayout()
                : null;
        int baseHotbarY = baseShop != null ? baseShop.hotbarY() : this.y;
        habitrain$crewDocket.prepareFrame(self, this.x, baseHotbarY,
                baseShop,
                shopWidgets,
                stripActive ? List.of() : habitrain$directRoleWidgets.keySet(),
                trayHover);
        if (advanceAnim) {
            habitrain$crewDocket.advanceAnimation(mouseX, mouseY);
        }
        if (habitrain$expandedShop && habitrain$shop != null && baseShop != null) {
            boolean docketActive = habitrain$crewDocket.isActive();
            int minLeft = docketActive ? habitrain$crewDocket.shopAvoidMinLeft(baseShop) : 0;
            TicketShopLayout avoided = minLeft > 0
                    ? TicketShopLayout.fitAvoidingLeft(baseShop, this.width, this.height, minLeft)
                    : baseShop;
            habitrain$shop.syncDocketAvoidance(avoided, habitrain$crewDocket.currentSlide(), docketActive, snap);
            this.y = habitrain$shop.currentHotbarY();
        }
    }

    /** True while any adoptable role target widget is present on the screen. */
    private boolean habitrain$hasDirectRoleWidget() {
        Set<Object> excluded = habitrain$coreExcludedButtons();
        for (var child : this.children()) {
            if (RoleSeats.kind(child).hasDedicatedPrompt()) {
                return true;
            }
            if (child instanceof Button btn && !excluded.contains(btn)
                    && AppleInventoryPlayerStrip.isAdoptableTargetButton(btn)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The role-selector row exists on the screen itself, no matter which role mixin added it or in
     * which {@code init} order. The shop must leave that row below the hotbar, otherwise its extra
     * product rows push the hotbar down into the player heads.
     */
    private boolean habitrain$roleSelectionVisible() {
        return habitrain$roleSelection
                || (habitrain$playerStrip != null && habitrain$playerStrip.hasRoleContent())
                || !habitrain$directRoleWidgets.isEmpty()
                || habitrain$hasDirectRoleWidget()
                || InventoryShopLayoutAccess.hasRoleSelection(this);
    }

    /** Executioner creates its heads directly instead of using PlayerPaginationHelper. */
    private void habitrain$syncDirectRoleWidgets() {
        if (EliminatedRestPromptState.isResting()) {
            for (var child : this.children()) {
                if (RoleSeats.kind(child).hasDedicatedPrompt()) {
                    Button widget = (Button) child;
                    widget.visible = false;
                    widget.active = false;
                }
            }
            habitrain$directRoleWidgets.clear();
            habitrain$directRoleOverflow = false;
            return;
        }
        habitrain$directRoleWidgets.keySet().removeIf(widget -> !this.children().contains(widget));
        boolean overflow = false;
        for (var child : this.children()) {
            if (RoleSeats.kind(child).hasDedicatedPrompt()) {
                Button widget = (Button) child;
                habitrain$directRoleWidgets.putIfAbsent(widget, widget.getY());
                overflow |= widget.getX() - 7 < 8 || widget.getX() + 23 > this.width - 8;
            }
        }
        boolean changed = overflow != habitrain$directRoleOverflow;
        habitrain$directRoleOverflow = overflow;
        // Heads may appear after the shop was laid out (roster updates, late payloads).
        if (habitrain$roleSelectionVisible()) habitrain$reserveRoleSelection();
        if (changed && habitrain$shop != null) refreshShopLayout();
        int offset = InventoryShopLayoutAccess.offset(this);
        habitrain$directRoleWidgets.forEach((widget, originalY) -> widget.setY(originalY + offset));
    }

    @Override protected void refreshShopLayout() {
        if (habitrain$layoutShop()) return;
        super.refreshShopLayout();
        habitrain$restoreShopBounds();
    }

    private boolean habitrain$layoutShop() {
        // Restore the upstream origin before every fit, including resize and artwork fallback.
        this.y = (this.height - this.backgroundHeight) / 2;
        habitrain$expandedShop = false;
        if (habitrain$shop != null) habitrain$shop.clearLayout();
        boolean stripActive = habitrain$isPlayerStripActive();
        if (!habitrain$gameView() || !ClientVisualPreferences.isDecoratedShopEnabled()
                || habitrain$shop == null || (!stripActive && habitrain$directRoleOverflow)) return false;
        boolean roleSelection = habitrain$roleSelectionVisible();
        if (roleSelection) habitrain$roleSelection = true;
        if (shopWidgets.isEmpty()) {
            if (stripActive && roleSelection) {
                this.y = TicketShopLayout.solveHotbarYWithoutShop(this.height, true);
            }
            return false;
        }
        int leftReserve = habitrain$resolveShopLeftReserve();
        habitrain$lastShopLeftReserve = leftReserve;
        var fitted = TicketShopLayout.fitWithLeftReserve(
                this.width, this.height, shopWidgets.size(), roleSelection, leftReserve);
        if (fitted.isEmpty()) return false;
        TicketShopLayout layout = fitted.get();
        this.y = layout.hotbarY();
        habitrain$expandedShop = true;
        habitrain$shop.layout(layout, shopWidgets, shopPrevPageButton, shopNextPageButton);
        shopCurrentPage = layout.page();
        shopTotalPages = layout.pages();
        shopNavY = layout.navY();
        return true;
    }

    private void habitrain$restoreShopBounds() {
        if (habitrain$expandedShop) return;
        for (Button widget : shopWidgets) {
            widget.setWidth(16);
            widget.setHeight(16);
        }
        for (Button button : new Button[] {shopPrevPageButton, shopNextPageButton}) {
            if (button != null) {
                button.setWidth(20);
                button.setHeight(20);
            }
        }
    }

    @Override
    public boolean habitrain$renderShopItem(LimitedInventoryScreen.StoreItemWidget widget, GuiGraphics graphics,
                                           int mouseX, int mouseY) {
        return habitrain$gameView() && habitrain$expandedShop && habitrain$renderSafely(graphics,
                () -> habitrain$shop.renderItem(widget, graphics, mouseX, mouseY));
    }

    @Override
    public void habitrain$onShopItemPressed(LimitedInventoryScreen.StoreItemWidget widget) {
        if (habitrain$gameView() && habitrain$shop != null) {
            habitrain$shop.onWidgetPressed(widget);
        }
    }

    /** The ticket footer already contains the page label. */
    @Override protected boolean showShopPageLabel() { return !habitrain$expandedShop; }

    /** 对局中：上游右下角的「菜单」按钮与展开的竖列由邮票册代替。 */
    private void habitrain$hideUpstreamGameMenu() {
        if (!habitrain$gameView()) {
            return;
        }
        if (menuButton != null) {
            menuButton.visible = false;
            menuButton.active = false;
        }
        if (menuSelections != null) {
            for (Button button : menuSelections) {
                if (button != null) {
                    button.visible = false;
                }
            }
        }
    }

    private void habitrain$hideUpstreamWaitingWidgets() {
        if (!habitrain$ticketView()) {
            return;
        }
        for (Button button : waitingMenuButtons) {
            if (button != null) {
                button.visible = false;
            }
        }
        habitrain$hideButton(waitingPrevPageButton);
        habitrain$hideButton(waitingNextPageButton);
        if (participationButton != null) {
            participationButton.visible = false;
        }
    }

    private static void habitrain$hideButton(Button button) {
        if (button == null) return;
        button.visible = false;
        button.active = false;
    }

    @Override protected void drawBackground(GuiGraphics graphics, float delta, int mouseX, int mouseY) {
        if (!habitrain$drawTicket(graphics, delta, mouseX, mouseY)) super.drawBackground(graphics, delta, mouseX, mouseY);
    }

    private boolean habitrain$drawTicket(GuiGraphics graphics, float delta, int mouseX, int mouseY) {
        if (habitrain$ticket == null || habitrain$tray == null) {
            return false;
        }
        boolean show = habitrain$ticketView();
        boolean game = habitrain$gameView();
        habitrain$ticket.setShowing(show);
        habitrain$tray.setActive(game);
        if (!show && !game) {
            return false;
        }
        return habitrain$renderSafely(graphics, () -> {
            if (show) {
                habitrain$ticket.render(graphics, mouseX, mouseY,
                        habitrain$isClosingAnimated() ? habitrain$choreography.exitProgress() : -1);
            } else {
                habitrain$hideUpstreamGameMenu();
                habitrain$shop.renderPanel(graphics);
                habitrain$tray.renderStrip(graphics, this.x, this.y, mouseX, mouseY);
                if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null) {
                    habitrain$playerStrip.renderStrip(graphics, mouseX, mouseY);
                } else {
                    renderPaginationBackdrops(graphics, mouseX, mouseY, delta);
                }
                if (habitrain$crewDocket != null) {
                    habitrain$crewDocket.renderBackgroundLayer(graphics, mouseX, mouseY, delta);
                }
            }
        });
    }

    private boolean habitrain$renderSafely(GuiGraphics graphics, Runnable draw) {
        var pose = graphics.pose().last();
        try {
            draw.run();
            return true;
        } catch (RuntimeException e) {
            // The isolated canvas has its own pose stack. Retry the same ticket in 2D
            // before considering the final upstream fallback.
            if (graphics instanceof SpatialInventoryFbo.Canvas) throw e;
            // Restore the original coordinate system before falling back in this very frame.
            while (graphics.pose().last() != pose) graphics.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            if (habitrain$spatial.displayed()) throw e;
            habitrain$spatial.stop(false);
            habitrain$ticket.fail(e);
            habitrain$ticket.setShowing(false);
            habitrain$tray.setActive(false);
            if (habitrain$playerStrip != null) {
                habitrain$playerStrip.restoreHiddenWidgets(this);
            }
            updateWaitingMenuVisibility();
            refreshShopLayout();
            return false;
        }
    }

    private void habitrain$drawTicketOverlay(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (habitrain$ticketView()) {
            if (habitrain$isClosingAnimated()) return;
            habitrain$renderSafely(graphics, () -> {
                habitrain$prepareTooltipRenderState(graphics);
                habitrain$ticket.renderOverlay(graphics, mouseX, mouseY, habitrain$spatial);
                habitrain$renderStyledHotbarTooltip(graphics, mouseX, mouseY);
                graphics.flush();
            });
        } else if (habitrain$gameView()) {
            // The album is in front of role/shop widgets. Its input has the same priority below.
            habitrain$renderSafely(graphics, () -> {
                habitrain$prepareTooltipRenderState(graphics);
                habitrain$tray.renderHotbarItemTransitionVeil(graphics, this.x, this.y);
                habitrain$shop.renderViewportOverlay(graphics);
                if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null) {
                    habitrain$playerStrip.renderOverlay(graphics);
                }
                if (habitrain$crewDocket != null) {
                    habitrain$crewDocket.renderOverlayLayer(graphics, mouseX, mouseY, delta);
                }
                habitrain$tray.renderTray(graphics, mouseX, mouseY);
                habitrain$prepareTooltipRenderState(graphics);
                habitrain$tray.renderOverlay(graphics, mouseX, mouseY);
                habitrain$shop.renderTooltip(graphics, mouseX, mouseY);
                habitrain$renderStyledHotbarTooltip(graphics, mouseX, mouseY);
                graphics.flush();
            });
        }
    }

    private static void habitrain$prepareTooltipRenderState(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
    }

    @Override public void tick() {
        super.tick();
        boolean rawGameRunning = RoleClient.game() != null && RoleClient.game().isRunning();
        if (EliminatedRestPromptState.shouldCloseRestingInventory(
                habitrain$openedWhileResting, EliminatedRestPromptState.isResting(), rawGameRunning)) {
            this.onClose();
            return;
        }
        habitrain$syncTicketState();
        if (habitrain$ticketView()) {
            if (!habitrain$isClosingAnimated()) habitrain$ticket.tick();
        } else if (habitrain$gameView()) {
            if (habitrain$choreography != null && habitrain$choreography.isExitComplete()) {
                habitrain$finishDeferredClose();
                return;
            }
            habitrain$tray.tick();
            if (habitrain$crewDocket != null) {
                habitrain$crewDocket.tick(this);
            }
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (habitrain$spatial.displayed()) {
            var hit = habitrain$spatial.map(mouseX, mouseY);
            super.mouseMoved(hit.ix(), hit.iy());
        } else {
            super.mouseMoved(mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (habitrain$isClosingAnimated()) return true;
        habitrain$syncTicketState();
        if (habitrain$ticketDrag >= 0 && (habitrain$pressedInSpace || habitrain$spatial.displayed())) return true;
        if (habitrain$spatial.displayed()) {
            var hit = habitrain$spatial.map(mouseX, mouseY);
            if (!hit.inside()) return true;
            mouseX = hit.ix();
            mouseY = hit.iy();
        }
        if (habitrain$ticketView()) {
            if (habitrain$ticket.mouseClicked(mouseX, mouseY, button)) {
                habitrain$syncTicketState();
                this.setFocused(habitrain$ticket);
                return true;
            }
            habitrain$ticket.setFocused(false);
            if (this.getFocused() == habitrain$ticket) {
                this.setFocused(null);
            }
        }
        if (habitrain$gameView()) {
            if (habitrain$tray.mouseClicked(mouseX, mouseY, button)) {
                if (habitrain$playerStrip != null) habitrain$playerStrip.blurSearch();
                this.setFocused(habitrain$tray);
                return true;
            }
            habitrain$tray.setFocused(false);
            if (this.getFocused() == habitrain$tray) {
                this.setFocused(null);
            }
            if (habitrain$crewDocket != null
                    && habitrain$crewDocket.mouseClicked(this, mouseX, mouseY, button)) {
                if (habitrain$playerStrip != null) habitrain$playerStrip.blurSearch();
                return true;
            }
            if (habitrain$expandedShop && habitrain$shop.shouldConsumeNonViewportClick(mouseX, mouseY, button)) {
                if (habitrain$playerStrip != null) habitrain$playerStrip.blurSearch();
                return true;
            }
            if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null) {
                if (habitrain$playerStrip.mouseClicked(mouseX, mouseY, button)) {
                    return true;
                }
                habitrain$playerStrip.blurSearch();
            }
        }
        if (habitrain$ticketView()) {
            // A press on blank paper must never become a pickup if the ticket moves
            // under the cursor before release. Stamps and the punch were handled above.
            if (habitrain$spatial.displayed() && !habitrain$ticket.overHotbar(mouseX, mouseY)) return true;
            habitrain$ticketDrag = button;
            habitrain$pressedInSpace = habitrain$spatial.displayed();
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (habitrain$isClosingAnimated()) return true;
        if (habitrain$ticketDrag >= 0 && habitrain$pressedInSpace != habitrain$spatial.displayed()) return true;
        if (habitrain$spatial.displayed()) {
            var hit = habitrain$spatial.map(mouseX, mouseY);
            if (button != habitrain$ticketDrag || !hit.inside()) return true;
            var previous = habitrain$spatial.map(mouseX - deltaX, mouseY - deltaY);
            return super.mouseDragged(hit.ix(), hit.iy(), button,
                    previous.inside() ? hit.x() - previous.x() : 0,
                    previous.inside() ? hit.y() - previous.y() : 0);
        }
        if (habitrain$gameView()) {
            if (habitrain$crewDocket != null
                    && habitrain$crewDocket.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)) {
                return true;
            }
            if (habitrain$expandedShop && habitrain$shop.mouseDragged(mouseX, mouseY, button)) {
                return true;
            }
            if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                    && habitrain$playerStrip.mouseDragged(mouseX, mouseY, button)) {
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (habitrain$isClosingAnimated()) return true;
        if (habitrain$spatial.displayed() || habitrain$ticketDrag == button) {
            if (button != habitrain$ticketDrag) return true;
            try {
                if (!habitrain$pressedInSpace && !habitrain$spatial.displayed()) {
                    return super.mouseReleased(mouseX, mouseY, button);
                }
                // Finish SRE quick-craft and touch state even on a miss. Never transfer
                // a drag to the slot under a different layout when F6 toggles mid-press.
                var hit = habitrain$spatial.map(mouseX, mouseY);
                if (!habitrain$pressedInSpace) hit = SpatialInventoryMath.Point.MISS;
                return super.mouseReleased(hit.ix(), hit.iy(), button);
            } finally {
                habitrain$ticketDrag = -1;
                habitrain$pressedInSpace = false;
            }
        }
        if (habitrain$gameView()) {
            if (habitrain$crewDocket != null
                    && habitrain$crewDocket.mouseReleased(mouseX, mouseY, button)) {
                return true;
            }
            if (habitrain$expandedShop && habitrain$shop.mouseReleased(button)) {
                return true;
            }
            if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                    && habitrain$playerStrip.mouseReleased(button)) {
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    protected void onMouseClick(Slot slot, int slotId, int button, ClickType action) {
        // SRE may send PICKUP(-1) on release even with outside-bounds disabled.
        // Preserve QUICK_CRAFT start/end packets (which legitimately use -999).
        if ((habitrain$spatial.displayed() || habitrain$pressedInSpace)
                && slot == null && slotId < 0 && action != ClickType.QUICK_CRAFT) return;
        super.onMouseClick(slot, slotId, button, action);
    }

    @Override
    protected boolean isClickOutsideBounds(double mouseX, double mouseY, int left, int top, int button) {
        if (habitrain$spatial.displayed() || habitrain$pressedInSpace) return false;
        // Touchscreen mode must use the relocated ticket's bounds, including its real hotbar slots.
        if (habitrain$ticketView()) return !habitrain$ticket.isMouseOver(mouseX, mouseY);
        if (habitrain$expandedShop && habitrain$shop.contains(mouseX, mouseY)) return false;
        if (habitrain$gameView() && habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                && habitrain$playerStrip.contains(mouseX, mouseY)) return false;
        if (habitrain$gameView() && habitrain$tray.isMouseOver(mouseX, mouseY)) return false;
        if (habitrain$gameView() && habitrain$crewDocket != null && habitrain$crewDocket.isMouseOver(mouseX, mouseY)) return false;
        return super.isClickOutsideBounds(mouseX, mouseY, left, top, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (habitrain$isClosingAnimated()) return true;
        if (habitrain$spatial.displayed()) {
            var hit = habitrain$spatial.map(mouseX, mouseY);
            if (!hit.inside()) return true;
            mouseX = hit.ix();
            mouseY = hit.iy();
        }
        if (habitrain$ticketView() && habitrain$ticket.isMouseOver(mouseX, mouseY)
                && habitrain$ticket.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        if (habitrain$gameView() && habitrain$tray.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        if (habitrain$gameView() && habitrain$crewDocket != null
                && habitrain$crewDocket.mouseScrolled(mouseX, mouseY, scrollY)) return true;
        if (habitrain$gameView()) {
            // Strict hotzone isolation: wheel inside a scrollable ShopBox only scrolls the shop
            boolean shopScrollable = habitrain$expandedShop && habitrain$shop.isScrollable();
            if (shopScrollable && habitrain$shop.contains(mouseX, mouseY)) {
                return habitrain$shop.mouseScrolled(mouseX, mouseY, scrollY);
            }
            if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null) {
                boolean allowGlobalWheel = !shopScrollable;
                if (habitrain$playerStrip.mouseScrolled(mouseX, mouseY, scrollX, scrollY, allowGlobalWheel)) {
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        if (habitrain$allowingFinalClose
                || this.minecraft == null
                || this.minecraft.screen != (Object) this
                || LightMotion.disabled()) {
            super.onClose();
            return;
        }
        boolean waitingExit = habitrain$ticketView() && LightMotion.enabled() && !habitrain$spatial.displayed();
        if ((habitrain$gameView() || waitingExit) && habitrain$choreography != null) {
            if (habitrain$choreography.beginExit(false)) {
                return;
            }
        }
        super.onClose();
    }

    @Override
    public boolean keyReleased(int key, int scanCode, int modifiers) {
        if (habitrain$isClosingAnimated()
                && InGameInventoryChoreography.forwardMovementKeyWhileClosing(this.minecraft, key, scanCode, false)) {
            return true;
        }
        return super.keyReleased(key, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (habitrain$isClosingAnimated()) {
            if (key == GLFW.GLFW_KEY_ESCAPE
                    || (this.minecraft != null && this.minecraft.options.keyInventory.matches(key, scanCode))) {
                habitrain$finishDeferredClose();
                return true;
            }
            if (InGameInventoryChoreography.forwardMovementKeyWhileClosing(this.minecraft, key, scanCode, true)) {
                return true;
            }
            return false;
        }
        if (key == GLFW.GLFW_KEY_F6 && (habitrain$ticketView() || habitrain$gameView())) {
            if (!ClientKeyEdgeGuard.isRepeatEvent()) {
                habitrain$modeButton.toggleMode();
                habitrain$syncTicketState();
            }
            return true;
        }
        if (habitrain$ticketView() && habitrain$ticket.keyPressed(key, scanCode, modifiers)) {
            habitrain$syncTicketState();
            setFocused(habitrain$ticket);
            return true;
        }
        if (habitrain$gameView() && habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                && habitrain$playerStrip.isSearchFocused()) {
            if (habitrain$playerStrip.keyPressed(key, scanCode, modifiers)) {
                return true;
            }
        }
        if (habitrain$gameView() && habitrain$tray.keyPressed(key, scanCode, modifiers)) {
            setFocused(habitrain$tray);
            return true;
        }
        if (habitrain$gameView() && habitrain$crewDocket != null
                && habitrain$crewDocket.keyPressed(this, key, scanCode)) {
            return true;
        }
        if (habitrain$gameView() && !this.isMenuOpen
                && habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                && habitrain$playerStrip.keyPressed(key, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (habitrain$isClosingAnimated()) {
            return false;
        }
        if (habitrain$gameView() && habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                && habitrain$playerStrip.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void removed() {
        try {
            super.removed();
        } finally {
            habitrain$spatial.stop(true);
            habitrain$ticketDrag = -1;
            habitrain$pressedInSpace = false;
            if (habitrain$ticket != null) {
                habitrain$ticket.setShowing(false);
                habitrain$ticket.releaseResources();
            }
            if (habitrain$tray != null) {
                habitrain$tray.setActive(false);
                habitrain$tray.releaseResources();
            }
            if (habitrain$shop != null) {
                habitrain$shop.beginFrame(List.of(), true);
                habitrain$shop.clearLayout();
            }
            if (habitrain$crewDocket != null) habitrain$crewDocket.onRemoved();
            if (habitrain$playerStrip != null) habitrain$playerStrip.onRemoved();
            if (habitrain$choreography != null) habitrain$choreography.cancelExit();
            habitrain$inGameBackdropOpenedAtMs = -1L;
            habitrain$choreographyLastNs = -1L;
            habitrain$allowingFinalClose = false;
            io.wifi.utils.client.betterrender.OptimizedTextRenderer.INSTANCE.markTickDirty();
        }
    }

    // ==================== 快捷栏槽位 ====================

    private int[] habitrain$slotPosition(Slot slot) {
        if (slot == null || slot.index < 36 || slot.index > 44 || !habitrain$ticketView()) {
            return null;
        }
        int[] position = habitrain$ticket.slotPosition(slot.index - 36);
        return position != null ? position : HABITRAIN$HIDDEN_SLOT;
    }

    @Override protected int getSlotRenderX(Slot slot) {
        int[] position = habitrain$slotPosition(slot);
        return position != null ? position[0] - x : super.getSlotRenderX(slot);
    }

    @Override protected int getSlotRenderY(Slot slot) {
        int[] position = habitrain$slotPosition(slot);
        if (position != null) return position[1] - (y - getYOffset());
        int base = super.getSlotRenderY(slot);
        if (slot != null && slot.index >= 36 && slot.index <= 44
                && habitrain$gameView() && habitrain$choreography != null) {
            return habitrain$choreography.hotbarAlpha() < 0.08f ? -10000 : base + habitrain$choreography.hotbarOffsetYPx();
        }
        return base;
    }

    @Override protected float getSlotRenderScale(Slot slot) {
        return habitrain$slotPosition(slot) != null ? habitrain$ticket.slotScale() : super.getSlotRenderScale(slot);
    }

    @Override
    protected void renderSlotHighlightOverlay(GuiGraphics context, Slot slot, int slotX, int slotY, int slotSize) {
        if (habitrain$isClosingAnimated()) return;
        if (!habitrain$ticketView() && !habitrain$gameView()) {
            super.renderSlotHighlightOverlay(context, slot, slotX, slotY, slotSize);
            return;
        }
        TicketMenuTray.renderBrushedBrassSlotHighlight(context, slotX, slotY, slotSize);
    }

    /** 死亡后在休息区打开大厅背包时，隐藏对局金币 HUD；对局中同步应用右上角黄铜金币铭牌出入场位移与渐隐。 */
    @Override protected void renderStoreHud(Font font, LocalPlayer player, GuiGraphics graphics, float delta) {
        if (EliminatedRestPromptState.isResting()) {
            return;
        }
        float coinAlpha = (habitrain$gameView() && habitrain$choreography != null)
                ? habitrain$choreography.coinPlaqueAlpha()
                : 1.0f;
        if (coinAlpha < 0.06f) {
            return;
        }
        float coinOffsetY = (habitrain$gameView() && habitrain$choreography != null)
                ? habitrain$choreography.coinPlaqueOffsetY()
                : 0.0f;
        var coinDeny = (habitrain$gameView() && habitrain$shop != null)
                ? habitrain$shop.currentCoinDenyState(ClientVisualPreferences.isLowMotionEnabled())
                : com.habitrain.core.client.gui.TicketShopMotion.DenyShakeState.INACTIVE;
        float coinOffsetX = coinDeny.coinPlaqueDx();
        graphics.pose().pushPose();
        try {
            if (Math.abs(coinOffsetX) > 0.01f || Math.abs(coinOffsetY) > 0.01f) {
                graphics.pose().translate(coinOffsetX, coinOffsetY, 0.0f);
            }
            if (coinAlpha < 0.999f) {
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, coinAlpha);
            }
            super.renderStoreHud(font, player, graphics, delta);
            graphics.flush();
            if (coinDeny.coinCoralFlash() > 0.015f) {
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                TicketShopRenderer.renderCoinPlaqueDenyFlash(
                        graphics, font, player, coinDeny.coinCoralFlash() * coinAlpha);
            }
        } finally {
            graphics.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        }
    }

    /** 车票/对局美化态下延后至界面绘制末尾 清洗深度缓冲并按槽位上下锚定绘制提示框，杜绝文字被 3D 深度剔除及遮挡相邻槽位。 */
    @Override protected void drawMouseoverTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!habitrain$ticketView() && !habitrain$gameView()) super.drawMouseoverTooltip(graphics, mouseX, mouseY);
    }

    private void habitrain$renderStyledHotbarTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (habitrain$gameView()) {
            if (habitrain$tray != null && habitrain$tray.isMouseOver(mouseX, mouseY)) return;
            if (habitrain$crewDocket != null && habitrain$crewDocket.isBlockingUnderlyingPointer(mouseX, mouseY)) return;
        }
        if (!this.handler.getCarried().isEmpty() || this.focusedSlot == null || !this.focusedSlot.hasItem()) {
            return;
        }
        ItemStack stack = this.focusedSlot.getItem();
        List<Component> lines = new ArrayList<>(this.getTooltipFromItem(stack));
        if (this.minecraft != null && this.minecraft.player != null) {
            var cds = this.minecraft.player.getCooldowns();
            float cooldown = cds.getCooldownPercent(stack.getItem(), 0.0f);
            if (cooldown > 0.001f) {
                int sec = TicketShopRenderer.resolveRemainingCooldownSeconds(cds, stack.getItem());
                if (sec > 0) {
                    lines.add(Component.translatable("tip.cooldown", sec + "s").withStyle(ChatFormatting.GRAY));
                } else {
                    lines.add(Component.translatable("inventory.habitrain_core.ticket.cooldown",
                            Math.round(cooldown * 100.0f)).withStyle(ChatFormatting.GRAY));
                }
            }
        }
        if (lines.isEmpty()) {
            return;
        }
        if (habitrain$spatial.displayed()) {
            graphics.renderTooltip(this.font, lines, stack.getTooltipImage(), mouseX, mouseY);
            return;
        }
        int maxTextW = 0;
        for (Component line : lines) {
            maxTextW = Math.max(maxTextW, this.font.width(line));
        }
        int estTipW = maxTextW;
        int estTipH = (lines.size() == 1 ? -2 : 0) + 2 + lines.size() * 10;

        int slotScreenX = this.x + this.getSlotRenderX(this.focusedSlot);
        int slotScreenY = (this.y - this.getYOffset()) + this.getSlotRenderY(this.focusedSlot);
        float slotScale = this.getSlotRenderScale(this.focusedSlot);
        int slotSize = Math.max(12, Math.round(16.0f * slotScale));
        int slotCenterX = slotScreenX + slotSize / 2;

        int barTop = habitrain$gameView() ? this.y : (slotScreenY - Math.round(12.0f * slotScale));
        int barBottom = habitrain$gameView()
                ? (this.y + TicketShopLayout.HOTBAR_HEIGHT)
                : (slotScreenY + slotSize + Math.round(7.0f * slotScale));

        int desiredBoxX = Mth.clamp(slotCenterX - estTipW / 2, 6, Math.max(6, this.width - estTipW - 8));
        int desiredBoxY;
        boolean preferBelow = habitrain$ticketView()
                || !(habitrain$isPlayerStripActive() && habitrain$playerStrip != null && habitrain$playerStrip.isVisible());
        if (preferBelow && barBottom + 6 + estTipH + 6 <= this.height) {
            desiredBoxY = barBottom + 6;
        } else if (barTop - 6 - estTipH >= 6) {
            desiredBoxY = barTop - 6 - estTipH;
        } else if (barBottom + 5 + estTipH + 4 <= this.height) {
            desiredBoxY = barBottom + 5;
        } else {
            desiredBoxY = Math.max(6, barTop - 5 - estTipH);
        }

        int passX = desiredBoxX - 12;
        int passY = desiredBoxY + 12;
        graphics.renderTooltip(this.font, lines, stack.getTooltipImage(), passX, passY);
    }
}
