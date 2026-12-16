package com.habitrain.core.client.mixin;

import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.gui.AppleInventoryCrewDocket;
import com.habitrain.core.client.gui.AppleInventoryPlayerStrip;
import com.habitrain.core.client.gui.InGameInventoryBackdrop;
import com.habitrain.core.client.gui.InGameInventoryChoreography;
import com.habitrain.core.client.gui.TicketInventoryLayer;
import com.habitrain.core.client.gui.TicketMenuTray;
import com.habitrain.core.client.gui.TicketPerformanceButton;
import com.habitrain.core.client.gui.TicketShopLayout;
import com.habitrain.core.client.gui.TicketShopRenderer;
import com.habitrain.core.client.gui.TicketShopStyleButton;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.client.SREClient;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.agmas.noellesroles.client.widget.ExecutionerPlayerWidget;
import org.agmas.noellesroles.client.widget.BodymakerDeathReasonWidget;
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
@Mixin(value = LimitedInventoryScreen.class, priority = 1500)
public abstract class LimitedInventoryTicketMixin extends LimitedHandledScreen<InventoryMenu>
        implements TicketShopRenderer.ScreenAccess, InventoryShopLayoutAccess {
    @Unique
    private static final int[] HABITRAIN$HIDDEN_SLOT = {-10000, -10000};

    @Shadow(remap = false)
    @Final
    private ArrayList<LimitedInventoryScreen.WaitingMenuCellButton> waitingMenuButtons;
    @Shadow(remap = false)
    private Button waitingPrevPageButton;
    @Shadow(remap = false)
    private Button waitingNextPageButton;
    @Shadow(remap = false)
    private Button participationButton;
    @Shadow(remap = false)
    public ArrayList<Button> menuSelections;
    @Shadow(remap = false)
    public Button menuButton;
    @Shadow(remap = false)
    public boolean isMenuOpen;
    @Shadow(remap = false)
    protected abstract void updateWaitingMenuVisibility();
    @Shadow(remap = false)
    @Final
    private ArrayList<LimitedInventoryScreen.StoreItemWidget> shopWidgets;
    @Shadow(remap = false)
    private Button shopPrevPageButton;
    @Shadow(remap = false)
    private Button shopNextPageButton;
    @Shadow(remap = false)
    private int shopCurrentPage;
    @Shadow(remap = false)
    private int shopTotalPages;
    @Shadow(remap = false)
    private int shopNavY;
    @Shadow(remap = false)
    protected abstract void refreshShopLayout();

    @Unique
    private TicketInventoryLayer habitrain$ticket;
    @Unique
    private TicketMenuTray habitrain$tray;
    @Unique
    private TicketPerformanceButton habitrain$modeButton;
    @Unique
    private TicketShopRenderer habitrain$shop;
    @Unique
    private AppleInventoryCrewDocket habitrain$crewDocket;
    @Unique
    private AppleInventoryPlayerStrip habitrain$playerStrip;
    @Unique
    private boolean habitrain$shopActive;
    @Unique
    private boolean habitrain$expandedShop;
    @Unique
    private boolean habitrain$roleSelection;
    @Unique
    private boolean habitrain$initializing;
    @Unique
    private final Map<Button, Integer> habitrain$directRoleWidgets = new IdentityHashMap<>();
    @Unique
    private boolean habitrain$directRoleOverflow;
    @Unique
    private boolean habitrain$openedWhileResting;
    @Unique
    private long habitrain$inGameBackdropOpenedAtMs = -1L;
    @Unique
    private InGameInventoryChoreography habitrain$choreography;
    @Unique
    private long habitrain$choreographyLastNs = -1L;
    @Unique
    private boolean habitrain$allowingFinalClose;
    @Unique
    private int habitrain$lastShopLeftReserve = -1;
    @Unique
    private boolean habitrain$lastLightweightMode;

    protected LimitedInventoryTicketMixin(InventoryMenu handler, Inventory inventory, Component title) {
        super(handler, inventory, title);
    }

    @Unique
    private static boolean habitrain$gameRunning() {
        return !EliminatedRestPromptState.isResting()
                && SREClient.gameComponent != null
                && SREClient.gameComponent.isRunning();
    }

    @Inject(method = "isGameActive", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$restingUsesLobbyInventory(CallbackInfoReturnable<Boolean> cir) {
        if (EliminatedRestPromptState.isResting()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getShopEntries", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$hideShopWhileResting(CallbackInfoReturnable<List<ShopEntry>> cir) {
        if (EliminatedRestPromptState.isResting()) {
            cir.setReturnValue(List.of());
            return;
        }
        List<ShopEntry> auditOverride = TicketShopRenderer.getAuditShopEntriesOverride();
        if (auditOverride != null) {
            cir.setReturnValue(auditOverride);
        }
    }

    @Unique
    private boolean habitrain$ticketView() {
        return habitrain$ticket != null && habitrain$ticket.usable() && !habitrain$gameRunning();
    }

    @Unique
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

    @Unique
    private float habitrain$trayScale() {
        return AppleInventoryPlayerStrip.resolveTrayScale(this.width, this.height);
    }

    @Unique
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

    @Unique
    private boolean habitrain$isClosingAnimated() {
        return habitrain$choreography != null && habitrain$choreography.isExiting();
    }

    @Unique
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

    @Unique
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

    @Unique
    private void habitrain$onShopStyleToggled() {
        habitrain$syncTicketState();
        if (habitrain$gameView()) {
            this.clearWidgets();
            this.init();
        }
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void habitrain$resetShopLayout(CallbackInfo ci) {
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

    @Inject(method = "init", at = @At("TAIL"))
    private void habitrain$installTicket(CallbackInfo ci) {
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
        LimitedInventoryScreen self = (LimitedInventoryScreen) (Object) this;
        habitrain$tray.rebuild(menuSelections, self::toggleViewMenu, () -> this.isMenuOpen);
        habitrain$tray.layout(this.width, this.height);
        this.addWidget(habitrain$tray);
        if (habitrain$choreography == null) habitrain$choreography = new InGameInventoryChoreography();
        habitrain$choreography.reset(ClientVisualPreferences.isLightweightInventory());
        habitrain$choreographyLastNs = System.nanoTime();
        habitrain$allowingFinalClose = false;
        if (habitrain$shop == null) habitrain$shop = new TicketShopRenderer();
        if (habitrain$crewDocket == null) habitrain$crewDocket = new AppleInventoryCrewDocket();
        if (habitrain$playerStrip == null) habitrain$playerStrip = new AppleInventoryPlayerStrip();
        habitrain$tray.bindChoreography(habitrain$choreography);
        habitrain$shop.bindChoreography(habitrain$choreography);
        habitrain$crewDocket.bindChoreography(habitrain$choreography);
        habitrain$crewDocket.onScreenInit();
        int leftReserve = habitrain$resolveShopLeftReserve();
        habitrain$lastShopLeftReserve = leftReserve;
        if (habitrain$isPlayerStripActive()) {
            habitrain$playerStrip.commitFrameHint();
            habitrain$playerStrip.syncAndPrepare(self, habitrain$coreExcludedButtons(),
                    this.y, habitrain$trayScale(), false, EliminatedRestPromptState.isResting());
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
            habitrain$playerStrip.syncAndPrepare(self, habitrain$coreExcludedButtons(),
                    this.y, habitrain$trayScale(), false, EliminatedRestPromptState.isResting());
        }
        habitrain$hideUpstreamWaitingWidgets();
        habitrain$hideUpstreamGameMenu();
        io.wifi.utils.client.betterrender.OptimizedTextRenderer.INSTANCE.markTickDirty();
    }

    @Inject(method = "updateWaitingMenuVisibility", at = @At("TAIL"), remap = false)
    private void habitrain$keepUpstreamWaitingHidden(CallbackInfo ci) {
        habitrain$hideUpstreamWaitingWidgets();
        habitrain$hideUpstreamGameMenu();
    }

    @Inject(method = "toggleViewMenu", at = @At("TAIL"), remap = false)
    private void habitrain$keepUpstreamGameMenuHidden(boolean open, CallbackInfo ci) {
        habitrain$hideUpstreamGameMenu();
    }

    @Unique
    private void habitrain$syncTicketState() {
        if (habitrain$ticket == null || habitrain$tray == null) return;
        habitrain$ticket.sync(waitingMenuButtons, participationButton);
        habitrain$tray.sync(menuSelections);
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        boolean lightweightChanged = (lightweight != habitrain$lastLightweightMode);
        habitrain$lastLightweightMode = lightweight;
        habitrain$ticket.setLightweight(lightweight);
        habitrain$tray.setLightweight(lightweight);
        habitrain$ticket.setShowing(habitrain$ticketView());
        habitrain$tray.setActive(habitrain$gameView());
        boolean decoratedShop = habitrain$gameView() && ClientVisualPreferences.isDecoratedShopEnabled();
        if (habitrain$shop != null && (decoratedShop != habitrain$shopActive || (lightweightChanged && decoratedShop))) {
            habitrain$shopActive = decoratedShop;
            refreshShopLayout();
        }
    }

    /**
     * Dims the underlying 3D carriage world and passive HUD by 20% while the in-game inventory is open,
     * strictly before any {@code @At("HEAD")} role-pagination labels or inventory foreground widgets draw.
     */
    @WrapMethod(method = "render")
    private void habitrain$renderInGameBackdropFirst(GuiGraphics graphics, int mouseX, int mouseY,
                                                     float delta, Operation<Void> original) {
        if (habitrain$gameRunning()) {
            long now = Util.getMillis();
            long nowNs = System.nanoTime();
            float dtSec = habitrain$choreographyLastNs < 0L
                    ? 0.0f
                    : Math.max(0.0f, (nowNs - habitrain$choreographyLastNs) * 1.0e-9f);
            habitrain$choreographyLastNs = nowNs;
            if (habitrain$inGameBackdropOpenedAtMs < 0L) {
                habitrain$inGameBackdropOpenedAtMs = now;
            }
            boolean lowMotion = ClientVisualPreferences.isLightweightInventory()
                    || this.minecraft == null
                    || this.minecraft.options == null
                    || this.minecraft.options.screenEffectScale().get() <= 0.01;
            if (habitrain$choreography != null) {
                habitrain$choreography.step(dtSec, lowMotion);
                if (habitrain$choreography.isExitComplete()) {
                    habitrain$finishDeferredClose();
                    return;
                }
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
            habitrain$choreographyLastNs = -1L;
        }
        original.call(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void renderTransparentBackground(GuiGraphics graphics) {
        if (!habitrain$gameRunning() && !habitrain$ticketView()) {
            super.renderTransparentBackground(graphics);
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void habitrain$prepareFrame(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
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
            LimitedInventoryScreen self = (LimitedInventoryScreen) (Object) this;
            boolean trayHover = habitrain$tray.isMouseOver(mouseX, mouseY);
            boolean docketBlocking = habitrain$crewDocket != null
                    && habitrain$crewDocket.isBlockingUnderlyingPointer(mouseX, mouseY);
            boolean pointerBlocked = trayHover || docketBlocking;

            int leftReserve = habitrain$resolveShopLeftReserve();
            boolean reserveChanged = (leftReserve != habitrain$lastShopLeftReserve);
            if (reserveChanged) {
                habitrain$lastShopLeftReserve = leftReserve;
                refreshShopLayout();
            }
            if (stripActive && habitrain$playerStrip != null) {
                Set<Object> excluded = habitrain$coreExcludedButtons();
                float trayScale = habitrain$trayScale();
                boolean resting = EliminatedRestPromptState.isResting();
                habitrain$playerStrip.commitFrameHint();
                boolean roleChanged = habitrain$playerStrip.syncAndPrepare(
                        self, excluded, this.y, trayScale, pointerBlocked, resting);
                boolean hasRoleNow = habitrain$playerStrip.hasRoleContent();
                if (roleChanged || (hasRoleNow != habitrain$roleSelection)) {
                    habitrain$roleSelection = hasRoleNow;
                    refreshShopLayout();
                    habitrain$playerStrip.syncAndPrepare(
                            self, excluded, this.y, trayScale, pointerBlocked, resting);
                }
            }

            if (habitrain$crewDocket != null) {
                int prevHotbarY = this.y;
                boolean prevPointerBlocked = pointerBlocked;
                habitrain$syncCrewDocketAndShopAvoidance(mouseX, mouseY, true, false, trayHover);
                pointerBlocked = trayHover || habitrain$crewDocket.isBlockingUnderlyingPointer(mouseX, mouseY);
                if (stripActive && habitrain$playerStrip != null
                        && (this.y != prevHotbarY || pointerBlocked != prevPointerBlocked)) {
                    habitrain$playerStrip.syncAndPrepare(
                            self, habitrain$coreExcludedButtons(), this.y, habitrain$trayScale(),
                            pointerBlocked, EliminatedRestPromptState.isResting());
                }
            }
            habitrain$shop.beginFrame(self.getShopEntries(), pointerBlocked);
        } else {
            if (habitrain$crewDocket != null) {
                habitrain$crewDocket.setInactive();
            }
            if (habitrain$playerStrip != null) {
                if (EliminatedRestPromptState.isResting()) {
                    habitrain$playerStrip.syncAndPrepare(this, habitrain$coreExcludedButtons(),
                            this.y, habitrain$trayScale(), true, true);
                } else {
                    habitrain$playerStrip.restoreHiddenWidgets(this);
                }
            }
        }
    }

    @Unique
    private void habitrain$syncCrewDocketAndShopAvoidance(
            int mouseX, int mouseY, boolean advanceAnim, boolean snap, boolean trayHover
    ) {
        if (habitrain$crewDocket == null) {
            return;
        }
        LimitedInventoryScreen self = (LimitedInventoryScreen) (Object) this;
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
    @Unique
    private boolean habitrain$hasDirectRoleWidget() {
        Set<Object> excluded = habitrain$coreExcludedButtons();
        for (var child : this.children()) {
            if (child instanceof ExecutionerPlayerWidget || child instanceof BodymakerDeathReasonWidget) {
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
    @Unique
    private boolean habitrain$roleSelectionVisible() {
        return habitrain$roleSelection
                || (habitrain$playerStrip != null && habitrain$playerStrip.hasRoleContent())
                || !habitrain$directRoleWidgets.isEmpty()
                || habitrain$hasDirectRoleWidget()
                || InventoryShopLayoutAccess.hasRoleSelection(this);
    }

    /** Executioner creates its heads directly instead of using PlayerPaginationHelper. */
    @Unique
    private void habitrain$syncDirectRoleWidgets() {
        if (EliminatedRestPromptState.isResting()) {
            for (var child : this.children()) {
                if (child instanceof ExecutionerPlayerWidget || child instanceof BodymakerDeathReasonWidget) {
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
            if (child instanceof ExecutionerPlayerWidget || child instanceof BodymakerDeathReasonWidget) {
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

    @Inject(method = "refreshShopLayout", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$layoutShop(CallbackInfo ci) {
        // Restore the upstream origin before every fit, including resize and artwork fallback.
        this.y = (this.height - this.backgroundHeight) / 2;
        habitrain$expandedShop = false;
        if (habitrain$shop != null) habitrain$shop.clearLayout();
        boolean stripActive = habitrain$isPlayerStripActive();
        if (!habitrain$gameView() || !ClientVisualPreferences.isDecoratedShopEnabled()
                || habitrain$shop == null || (!stripActive && habitrain$directRoleOverflow)) return;
        boolean roleSelection = habitrain$roleSelectionVisible();
        if (roleSelection) habitrain$roleSelection = true;
        if (shopWidgets.isEmpty()) {
            if (stripActive && roleSelection) {
                this.y = TicketShopLayout.solveHotbarYWithoutShop(this.height, true);
            }
            return;
        }
        int leftReserve = habitrain$resolveShopLeftReserve();
        habitrain$lastShopLeftReserve = leftReserve;
        var fitted = TicketShopLayout.fitWithLeftReserve(
                this.width, this.height, shopWidgets.size(), roleSelection, leftReserve);
        if (fitted.isEmpty()) return;
        TicketShopLayout layout = fitted.get();
        this.y = layout.hotbarY();
        habitrain$expandedShop = true;
        habitrain$shop.layout(layout, shopWidgets, shopPrevPageButton, shopNextPageButton);
        shopCurrentPage = layout.page();
        shopTotalPages = layout.pages();
        shopNavY = layout.navY();
        ci.cancel();
    }

    @Inject(method = "refreshShopLayout", at = @At("TAIL"), remap = false)
    private void habitrain$restoreShopBounds(CallbackInfo ci) {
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
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"))
    private int habitrain$shopPageLabel(GuiGraphics graphics, Font font, Component text, int x, int y, int color,
                                        boolean shadow, Operation<Integer> original) {
        return habitrain$expandedShop ? 0 : original.call(graphics, font, text, x, y, color, shadow);
    }

    /** 对局中：上游右下角的「菜单」按钮与展开的竖列由邮票册代替。 */
    @Unique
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

    @Unique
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

    @Unique
    private static void habitrain$hideButton(Button button) {
        if (button == null) return;
        button.visible = false;
        button.active = false;
    }

    @Inject(method = "drawBackground", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$drawTicket(GuiGraphics graphics, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        if (habitrain$ticket == null || habitrain$tray == null) {
            return;
        }
        boolean show = habitrain$ticketView();
        boolean game = habitrain$gameView();
        habitrain$ticket.setShowing(show);
        habitrain$tray.setActive(game);
        if (!show && !game) {
            return;
        }
        if (habitrain$renderSafely(graphics, () -> {
            if (show) {
                habitrain$ticket.render(graphics, mouseX, mouseY);
            } else {
                habitrain$hideUpstreamGameMenu();
                habitrain$shop.renderPanel(graphics);
                habitrain$tray.renderStrip(graphics, this.x, this.y, mouseX, mouseY);
                if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null) {
                    habitrain$playerStrip.renderStrip(graphics, mouseX, mouseY);
                }
                if (habitrain$crewDocket != null) {
                    habitrain$crewDocket.renderBackgroundLayer(graphics, mouseX, mouseY, delta);
                }
            }
        })) {
            ci.cancel();
        }
    }

    @Unique
    private boolean habitrain$renderSafely(GuiGraphics graphics, Runnable draw) {
        var pose = graphics.pose().last();
        try {
            draw.run();
            return true;
        } catch (RuntimeException e) {
            // Restore the original coordinate system before falling back in this very frame.
            while (graphics.pose().last() != pose) graphics.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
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

    @Inject(method = "render", at = @At("TAIL"))
    private void habitrain$drawTicketOverlay(GuiGraphics graphics, int mouseX, int mouseY, float delta,
                                             CallbackInfo ci) {
        if (habitrain$ticketView()) {
            habitrain$renderSafely(graphics, () -> {
                habitrain$prepareTooltipRenderState(graphics);
                habitrain$ticket.renderOverlay(graphics, mouseX, mouseY);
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

    @Unique
    private static void habitrain$prepareTooltipRenderState(GuiGraphics graphics) {
        graphics.flush();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void habitrain$tickTicket(CallbackInfo ci) {
        boolean rawGameRunning = SREClient.gameComponent != null && SREClient.gameComponent.isRunning();
        if (EliminatedRestPromptState.shouldCloseRestingInventory(
                habitrain$openedWhileResting, EliminatedRestPromptState.isResting(), rawGameRunning)) {
            this.onClose();
            return;
        }
        habitrain$syncTicketState();
        if (habitrain$ticketView()) {
            habitrain$ticket.tick();
        } else if (habitrain$gameView()) {
            if (habitrain$choreography != null && habitrain$choreography.isExitComplete()) {
                habitrain$finishDeferredClose();
                return;
            }
            habitrain$tray.tick();
            if (habitrain$crewDocket != null) {
                habitrain$crewDocket.tick((LimitedInventoryScreen) (Object) this);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        habitrain$syncTicketState();
        if (habitrain$ticketView()) {
            if (habitrain$ticket.mouseClicked(mouseX, mouseY, button)) {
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
                this.setFocused(habitrain$tray);
                return true;
            }
            habitrain$tray.setFocused(false);
            if (this.getFocused() == habitrain$tray) {
                this.setFocused(null);
            }
            if (habitrain$crewDocket != null
                    && habitrain$crewDocket.mouseClicked((LimitedInventoryScreen) (Object) this, mouseX, mouseY, button)) {
                return true;
            }
            if (habitrain$expandedShop && habitrain$shop.shouldConsumeNonViewportClick(mouseX, mouseY, button)) {
                return true;
            }
            if (habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                    && habitrain$playerStrip.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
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
    protected boolean isClickOutsideBounds(double mouseX, double mouseY, int left, int top, int button) {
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
                || ClientVisualPreferences.isLightweightInventory()) {
            super.onClose();
            return;
        }
        if (habitrain$gameView() && habitrain$choreography != null) {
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
            setFocused(habitrain$ticket);
            return true;
        }
        if (habitrain$gameView() && habitrain$tray.keyPressed(key, scanCode, modifiers)) {
            setFocused(habitrain$tray);
            return true;
        }
        if (habitrain$gameView() && habitrain$crewDocket != null
                && habitrain$crewDocket.keyPressed((LimitedInventoryScreen) (Object) this, key, scanCode)) {
            return true;
        }
        if (habitrain$gameView() && !this.isMenuOpen
                && habitrain$isPlayerStripActive() && habitrain$playerStrip != null
                && habitrain$playerStrip.keyPressed(key)) {
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void removed() {
        try {
            super.removed();
        } finally {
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

    @Unique
    private int[] habitrain$slotPosition(Slot slot) {
        if (slot == null || slot.index < 36 || slot.index > 44 || !habitrain$ticketView()) {
            return null;
        }
        int[] position = habitrain$ticket.slotPosition(slot.index - 36);
        return position != null ? position : HABITRAIN$HIDDEN_SLOT;
    }

    @Inject(method = "getSlotRenderX", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$ticketSlotX(Slot slot, CallbackInfoReturnable<Integer> cir) {
        int[] position = habitrain$slotPosition(slot);
        if (position != null) {
            cir.setReturnValue(position[0] - this.x);
        }
    }

    @Inject(method = "getSlotRenderY", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$ticketSlotY(Slot slot, CallbackInfoReturnable<Integer> cir) {
        int[] position = habitrain$slotPosition(slot);
        if (position != null) {
            cir.setReturnValue(position[1] - (this.y - getYOffset()));
        }
    }

    @Inject(method = "getSlotRenderY", at = @At("RETURN"), cancellable = true, remap = false)
    private void habitrain$inGameHotbarSlotOffset(Slot slot, CallbackInfoReturnable<Integer> cir) {
        if (slot != null && slot.index >= 36 && slot.index <= 44
                && habitrain$gameView() && habitrain$choreography != null) {
            if (habitrain$choreography.hotbarAlpha() < 0.08f) {
                cir.setReturnValue(-10000);
            } else {
                int dy = habitrain$choreography.hotbarOffsetYPx();
                if (dy != 0) {
                    cir.setReturnValue(cir.getReturnValue() + dy);
                }
            }
        }
    }

    @Inject(method = "getSlotRenderScale", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$ticketSlotScale(Slot slot, CallbackInfoReturnable<Float> cir) {
        if (habitrain$slotPosition(slot) != null) {
            cir.setReturnValue(habitrain$ticket.slotScale());
        }
    }

    @Override
    protected void renderSlotHighlightOverlay(GuiGraphics context, Slot slot, int slotX, int slotY, int slotSize) {
        if (!habitrain$ticketView() && !habitrain$gameView()) {
            super.renderSlotHighlightOverlay(context, slot, slotX, slotY, slotSize);
            return;
        }
        TicketMenuTray.renderBrushedBrassSlotHighlight(context, slotX, slotY, slotSize);
    }

    /** 死亡后在休息区打开大厅背包时，隐藏对局金币 HUD；对局中同步应用右上角黄铜金币铭牌出入场位移与渐隐。 */
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lio/wifi/starrailexpress/client/gui/StoreRenderer;renderHud(Lnet/minecraft/client/gui/Font;Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/gui/GuiGraphics;F)V"))
    private void habitrain$suppressStoreHudWhileResting(Font font, LocalPlayer player, GuiGraphics graphics,
                                                        float delta, Operation<Void> original) {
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
                ? habitrain$shop.currentCoinDenyState(ClientVisualPreferences.isLightweightInventory())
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
            original.call(font, player, graphics, delta);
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

    /** 车票/对局美化态下延后至 @At("TAIL") 清洗深度缓冲并按槽位上下锚定绘制提示框，杜绝文字被 3D 深度剔除及遮挡相邻槽位。 */
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lio/wifi/starrailexpress/client/gui/screen/ingame/LimitedInventoryScreen;drawMouseoverTooltip(Lnet/minecraft/client/gui/GuiGraphics;II)V"))
    private void habitrain$ticketTooltip(LimitedInventoryScreen self, GuiGraphics graphics, int mouseX, int mouseY,
                                         Operation<Void> original) {
        if (habitrain$ticketView() || habitrain$gameView()) {
            return;
        }
        original.call(self, graphics, mouseX, mouseY);
    }

    @Unique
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
