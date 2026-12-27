package com.habitrain.core.client.role;

import com.habitrain.core.client.gui.LightMotion;
import com.habitrain.core.api.role.v3.client.RoleScreenKind;
import com.habitrain.core.api.role.v3.client.RoleScreenOption;
import com.habitrain.core.api.role.v3.client.RoleScreenResult;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.GuiGeo;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import io.wifi.starrailexpress.client.gui.NocturnalUiMotion;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome.ConfirmModalLayout;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome.ListModalLayout;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome.PlayerModalLayout;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome.ScrollController;
import io.wifi.starrailexpress.client.gui.SleeperModalChrome.SleeperButton;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 「星夜快车 · 乘务调度卷宗」风格化的 Role v3 通用单选/列表/确认弹窗（无翻页按钮，连续滚轮与键盘无障碍操作，
 * 搭载 {@link NocturnalMotion.PanelTransition} 28ms 错峰入场与 135ms 利落收合过渡）。
 */
@Environment(EnvType.CLIENT)
public final class RoleScreen extends Screen {
    /** Exact 130ms asymmetric close convergence envelope (0ms instant under F6 low-motion). */
    public static final float CLOSE_CONVERGENCE_MS = 130.0f;
    private static final float CARD_STAGGER_STEP_MS = 28.0f;
    private static final float CARD_STAGGER_DUR_MS = 175.0f;
    private static final float TRAY_CHAMFER = 3.0f;
    private static final float CARD_CHAMFER = 3.0f;

    /** Reserve bottom 22px brass hotbar + >= 6px clean breathing gap (modalY + modalH <= height - 28). */
    private static final int HOTBAR_RESERVED_H = 22;
    private static final int MIN_HOTBAR_CLEARANCE_PX = 6;
    private static final int MIN_TOP_MARGIN_PX = 6;

    private final @Nullable Screen parent;
    private final RoleScreenSession session;
    private final Consumer<RoleScreenResult> callback;
    private final BooleanSupplier stillAvailable;
    private final NocturnalMotion.PanelTransition transition = new NocturnalMotion.PanelTransition(
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_OMEGA,
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_ZETA,
            CLOSE_CONVERGENCE_MS
    );
    private long exitStartedAtMs = -1L;

    private final List<RoleScreenOption> filteredOptions = new ArrayList<>();
    private float[] hoverProgress = new float[0];
    private long lastHoverFrameMs = -1L;

    private @Nullable EditBox searchWidget;
    private @Nullable String searchContent;
    private @Nullable SleeperButton confirmButton;
    private @Nullable SleeperButton cancelButton;
    private boolean searchNoMatch;
    private int focusedIndex = -1;
    private long openedAtMs = -1L;
    private boolean transitionInitialized;
    private @Nullable String lastClickedId;
    private long lastClickedAtMs = -1L;

    private @Nullable RoleScreenResult pendingResult;
    private boolean resultDelivered;

    private final ScrollController scroll = new ScrollController();
    private @Nullable PlayerModalLayout playerLayout;
    private @Nullable ListModalLayout listLayout;
    private @Nullable ConfirmModalLayout confirmLayout;

    public RoleScreen(Component title, @Nullable Screen parent, RoleScreenSession session,
                      Consumer<RoleScreenResult> callback, BooleanSupplier stillAvailable) {
        super(title);
        this.parent = parent;
        this.session = session;
        this.callback = callback;
        this.stillAvailable = stillAvailable;
    }

    /**
     * Deterministically seeks and locks the modal transition keyframe for {@code UiMasterAuditSelfTest}.
     */
    public static boolean isOccupyingTopHud() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof RoleScreen;
    }

    public static float evaluateCloseEnvelope(float elapsedMs, boolean lowMotion) {
        if (lowMotion || elapsedMs >= CLOSE_CONVERGENCE_MS) {
            return 0.0f;
        }
        if (elapsedMs <= 0.0f) {
            return 1.0f;
        }
        return 1.0f - NocturnalMotion.PanelTransition.exitEaseIn(elapsedMs / CLOSE_CONVERGENCE_MS);
    }

    private static boolean isLowMotionNow() {
        return ClientVisualPreferences.isLowMotionEnabled() || SleeperModalChrome.isLowMotion();
    }

    public void seekTransitionForSelfTest(float progress, boolean exiting) {
        this.transitionInitialized = true;
        this.transition.seekForSelfTest(progress, exiting);
    }

    /**
     * Returns the current GUI-space {@code [centerX, centerY]} of filtered option {@code index}, or {@code null}.
     */
    public double @Nullable [] optionCenterGuiPos(int index) {
        if (index < 0 || index >= filteredOptions.size()) {
            return null;
        }
        if (session.kind() == RoleScreenKind.PLAYER_PICK && playerLayout != null) {
            int x = playerLayout.cardX(index, scroll.offset());
            int y = playerLayout.cardY(index);
            return new double[]{
                    x + SleeperModalChrome.PLAYER_CARD_W * 0.5,
                    y + SleeperModalChrome.PLAYER_CARD_H * 0.5
            };
        }
        if (session.kind() == RoleScreenKind.LIST && listLayout != null) {
            SleeperModalChrome.Rect vp = listLayout.viewport();
            int y = listLayout.rowY(index, scroll.offset());
            return new double[]{
                    vp.x() + vp.w() * 0.5,
                    y + SleeperModalChrome.LIST_ROW_H * 0.5
            };
        }
        return null;
    }

    @Override
    protected void init() {
        super.init();
        if (openedAtMs < 0L) {
            openedAtMs = Util.getMillis();
        }
        if (!transitionInitialized) {
            transitionInitialized = true;
            transition.reset(LightMotion.disabled());
        }
        clearWidgets();
        searchWidget = null;
        confirmButton = null;
        cancelButton = null;
        playerLayout = null;
        listLayout = null;
        confirmLayout = null;
        scroll.reset();
        focusedIndex = -1;

        if (session.kind() == RoleScreenKind.CONFIRM) {
            initConfirmLayout();
        } else {
            refreshFilteredOptions(searchContent);
        }
    }

    private int usableViewportHeight() {
        return Math.max(160, height - HOTBAR_RESERVED_H);
    }

    private void initConfirmLayout() {
        confirmLayout = clampConfirmLayoutAboveHotbar(
                SleeperModalChrome.solveConfirmModalLayout(width, usableViewportHeight()), height);
        confirmButton = new SleeperButton(
                confirmLayout.confirmBtn().x(), confirmLayout.confirmBtn().y(),
                confirmLayout.confirmBtn().w(), confirmLayout.confirmBtn().h(),
                Component.translatable("habitrain_core.role_screen.confirm"), true,
                button -> beginCloseWithResult(session.confirm()));
        confirmButton.active = session.canConfirm();
        addWidget(confirmButton);

        cancelButton = new SleeperButton(
                confirmLayout.cancelBtn().x(), confirmLayout.cancelBtn().y(),
                confirmLayout.cancelBtn().w(), confirmLayout.cancelBtn().h(),
                CommonComponents.GUI_CANCEL, false, button -> onClose());
        addWidget(cancelButton);
    }

    private void onSearchChanged(String text) {
        if (transition.isExiting()) {
            return;
        }
        searchContent = (text == null || text.isEmpty()) ? null : text;
        scroll.reset();
        focusedIndex = -1;
        refreshFilteredOptions(searchContent);
    }

    private void refreshFilteredOptions(@Nullable String query) {
        filteredOptions.clear();
        for (RoleScreenOption opt : session.options()) {
            String labelStr = opt.label().getString();
            if (PinYinUtils.matches(query, labelStr, opt.id())) {
                filteredOptions.add(opt);
            }
        }
        hoverProgress = new float[filteredOptions.size()];
        searchNoMatch = filteredOptions.isEmpty() && !session.options().isEmpty()
                && query != null && !query.trim().isEmpty();

        // 同步焦点索引到当前已选项
        String selId = session.selectedId();
        if (selId != null) {
            for (int i = 0; i < filteredOptions.size(); i++) {
                if (selId.equals(filteredOptions.get(i).id())) {
                    focusedIndex = i;
                    break;
                }
            }
        }

        int layoutScreenH = usableViewportHeight();
        if (session.kind() == RoleScreenKind.PLAYER_PICK) {
            int anchorCount = Math.max(1, Math.max(session.options().size(), filteredOptions.size()));
            playerLayout = SleeperModalChrome.solvePlayerModalLayout(width, layoutScreenH, anchorCount, false, false, true);
            if (!filteredOptions.isEmpty() && filteredOptions.size() <= 8) {
                PlayerModalLayout sub = SleeperModalChrome.solvePlayerModalLayout(
                        width, layoutScreenH, filteredOptions.size(), false, false, true);
                if (sub.modal().w() <= playerLayout.modal().w()) {
                    int centeredStart = playerLayout.viewport().x()
                            + Math.max(0, (playerLayout.viewport().w() - sub.contentWidth()) / 2);
                    playerLayout = new PlayerModalLayout(
                            playerLayout.modal(), playerLayout.header(), playerLayout.closeBtn(),
                            null, null, null,
                            playerLayout.searchWell(), playerLayout.searchEditBox(), playerLayout.searchClearHit(),
                            playerLayout.tray(), playerLayout.viewport(), playerLayout.progressRail(), playerLayout.footer(),
                            sub.rows(), sub.visibleWholeCols(), false, sub.contentWidth(), centeredStart, playerLayout.viewport().y()
                    );
                }
            }
            playerLayout = clampPlayerLayoutAboveHotbar(playerLayout, height);
            ensureSearchBox(playerLayout.searchEditBox());
            int btnW = (playerLayout.footer().w() - 8) / 2;
            int btnY = playerLayout.footer().y() + 2;
            ensureActionButtons(
                    new SleeperModalChrome.Rect(playerLayout.footer().x(), btnY, btnW, 18),
                    new SleeperModalChrome.Rect(playerLayout.footer().right() - btnW, btnY, btnW, 18)
            );
            scroll.clampToMax(playerLayout.maxScrollX());
        } else {
            listLayout = clampListLayoutAboveHotbar(
                    SleeperModalChrome.solveListModalLayout(
                            width, layoutScreenH, session.options().size(), filteredOptions.size()),
                    height);
            if (listLayout.searchEditBox() != null) {
                ensureSearchBox(listLayout.searchEditBox());
            }
            ensureActionButtons(listLayout.confirmBtn(), listLayout.cancelBtn());
            scroll.clampToMax(listLayout.maxScrollY());
        }
    }

    private static SleeperModalChrome.Rect shiftRectY(SleeperModalChrome.Rect r, int dy) {
        return new SleeperModalChrome.Rect(r.x(), r.y() + dy, r.w(), r.h());
    }

    private static @Nullable SleeperModalChrome.Rect shiftNullableRectY(@Nullable SleeperModalChrome.Rect r, int dy) {
        return r == null ? null : shiftRectY(r, dy);
    }

    private static int computeHotbarClampDeltaY(SleeperModalChrome.Rect modal, int screenH) {
        int maxBottom = screenH - (HOTBAR_RESERVED_H + MIN_HOTBAR_CLEARANCE_PX);
        if (modal.bottom() <= maxBottom) {
            return 0;
        }
        int targetY = Math.max(MIN_TOP_MARGIN_PX, maxBottom - modal.h());
        return targetY - modal.y();
    }

    private static PlayerModalLayout clampPlayerLayoutAboveHotbar(PlayerModalLayout layout, int screenH) {
        int dy = computeHotbarClampDeltaY(layout.modal(), screenH);
        if (dy == 0) {
            return layout;
        }
        return new PlayerModalLayout(
                shiftRectY(layout.modal(), dy),
                shiftRectY(layout.header(), dy),
                shiftRectY(layout.closeBtn(), dy),
                shiftNullableRectY(layout.breadcrumb(), dy),
                shiftNullableRectY(layout.stepOneHit(), dy),
                shiftNullableRectY(layout.subtitle(), dy),
                shiftRectY(layout.searchWell(), dy),
                shiftRectY(layout.searchEditBox(), dy),
                shiftRectY(layout.searchClearHit(), dy),
                shiftRectY(layout.tray(), dy),
                shiftRectY(layout.viewport(), dy),
                shiftRectY(layout.progressRail(), dy),
                shiftRectY(layout.footer(), dy),
                layout.rows(),
                layout.visibleWholeCols(),
                layout.horizontalScroll(),
                layout.contentWidth(),
                layout.contentStartX(),
                layout.contentStartY() + dy
        );
    }

    private static ListModalLayout clampListLayoutAboveHotbar(ListModalLayout layout, int screenH) {
        int dy = computeHotbarClampDeltaY(layout.modal(), screenH);
        if (dy == 0) {
            return layout;
        }
        return new ListModalLayout(
                shiftRectY(layout.modal(), dy),
                shiftRectY(layout.header(), dy),
                shiftRectY(layout.closeBtn(), dy),
                shiftNullableRectY(layout.searchWell(), dy),
                shiftNullableRectY(layout.searchEditBox(), dy),
                shiftNullableRectY(layout.searchClearHit(), dy),
                shiftRectY(layout.tray(), dy),
                shiftRectY(layout.viewport(), dy),
                shiftRectY(layout.scrollbarRail(), dy),
                shiftRectY(layout.confirmBtn(), dy),
                shiftRectY(layout.cancelBtn(), dy),
                layout.contentHeight()
        );
    }

    private static ConfirmModalLayout clampConfirmLayoutAboveHotbar(ConfirmModalLayout layout, int screenH) {
        int dy = computeHotbarClampDeltaY(layout.modal(), screenH);
        if (dy == 0) {
            return layout;
        }
        return new ConfirmModalLayout(
                shiftRectY(layout.modal(), dy),
                shiftRectY(layout.header(), dy),
                shiftRectY(layout.closeBtn(), dy),
                shiftRectY(layout.bodyArea(), dy),
                shiftRectY(layout.confirmBtn(), dy),
                shiftRectY(layout.cancelBtn(), dy)
        );
    }

    private void ensureSearchBox(SleeperModalChrome.Rect bounds) {
        if (searchWidget == null) {
            searchWidget = SleeperModalChrome.createSearchEditBox(
                    font, bounds, Component.translatable("habitrain_core.role_screen.search_placeholder"));
            if (searchContent != null && !searchContent.isEmpty()) {
                searchWidget.setValue(searchContent);
            }
            searchWidget.setResponder(this::onSearchChanged);
            addWidget(searchWidget);
        } else {
            searchWidget.setX(bounds.x());
            searchWidget.setY(bounds.y());
            searchWidget.setWidth(bounds.w());
            searchWidget.setHeight(bounds.h());
        }
    }

    private void ensureActionButtons(SleeperModalChrome.Rect confirmRect, SleeperModalChrome.Rect cancelRect) {
        if (confirmButton == null) {
            confirmButton = new SleeperButton(
                    confirmRect.x(), confirmRect.y(), confirmRect.w(), confirmRect.h(),
                    Component.translatable("habitrain_core.role_screen.confirm"), true,
                    button -> beginCloseWithResult(session.confirm()));
            addWidget(confirmButton);
        } else {
            confirmButton.setX(confirmRect.x());
            confirmButton.setY(confirmRect.y());
            confirmButton.setWidth(confirmRect.w());
            confirmButton.setHeight(confirmRect.h());
        }
        confirmButton.active = session.canConfirm();

        if (cancelButton == null) {
            cancelButton = new SleeperButton(
                    cancelRect.x(), cancelRect.y(), cancelRect.w(), cancelRect.h(),
                    CommonComponents.GUI_CANCEL, false, button -> onClose());
            addWidget(cancelButton);
        } else {
            cancelButton.setX(cancelRect.x());
            cancelButton.setY(cancelRect.y());
            cancelButton.setWidth(cancelRect.w());
            cancelButton.setHeight(cancelRect.h());
        }
    }

    private void selectOption(int index, boolean allowDoubleClickConfirm) {
        if (transition.isExiting() || index < 0 || index >= filteredOptions.size()) {
            return;
        }
        RoleScreenOption option = filteredOptions.get(index);
        long now = Util.getMillis();
        boolean doubleClick = allowDoubleClickConfirm
                && option.id().equals(lastClickedId)
                && (now - lastClickedAtMs) <= 380L;
        lastClickedId = option.id();
        lastClickedAtMs = now;
        focusedIndex = index;
        session.select(option.id());
        if (confirmButton != null) {
            confirmButton.active = session.canConfirm();
        }
        if (doubleClick && session.canConfirm()) {
            beginCloseWithResult(session.confirm());
        }
    }

    private ResourceLocation resolveSkin(@Nullable UUID uuid) {
        if (uuid == null) {
            return DefaultPlayerSkin.getDefaultTexture();
        }
        if (minecraft != null && minecraft.getConnection() != null) {
            PlayerInfo info = minecraft.getConnection().getPlayerInfo(uuid);
            if (info != null && info.getSkin() != null) {
                return info.getSkin().texture();
            }
        }
        return DefaultPlayerSkin.get(uuid).texture();
    }

    private void beginCloseWithResult(@Nullable RoleScreenResult result) {
        if (result != null && pendingResult == null) {
            pendingResult = result;
        }
        if (pendingResult == null && resultDelivered) {
            return;
        }
        boolean lowMotion = LightMotion.disabled();
        if (transition.isExiting()) {
            if (lowMotion || minecraft == null) {
                completeCloseNow();
            }
            return;
        }
        exitStartedAtMs = Util.getMillis();
        transition.beginExit(lowMotion);
        if (lowMotion || transition.isExitComplete() || minecraft == null) {
            completeCloseNow();
        }
    }

    private void completeCloseNow() {
        if (pendingResult == null) {
            pendingResult = session.cancel();
        }
        RoleScreenResult toDeliver = pendingResult;
        if (minecraft != null && minecraft.screen == this) {
            minecraft.setScreen(parent);
        }
        deliverOnce(toDeliver);
    }

    @Nullable Screen parentScreen() {
        return parent;
    }

    private void deliverOnce(@Nullable RoleScreenResult result) {
        if (resultDelivered || result == null) {
            return;
        }
        resultDelivered = true;
        try {
            callback.accept(result);
        } catch (Throwable failure) {
            LoggerFactory.getLogger("RoleScreen").error("Role screen callback failed", failure);
        }
    }

    @Override
    public void onClose() {
        beginCloseWithResult(session.cancel());
    }

    @Override
    public void removed() {
        if (pendingResult == null) {
            pendingResult = session.cancel();
        }
        deliverOnce(pendingResult);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (transition.isExiting() && !transition.isFrozenForSelfTest()) {
            if (LightMotion.disabled()
                    || (exitStartedAtMs > 0L && Util.getMillis() - exitStartedAtMs >= (long) CLOSE_CONVERGENCE_MS)) {
                completeCloseNow();
                return;
            }
        }
        if (!stillAvailable.getAsBoolean()) {
            if (pendingResult == null) {
                pendingResult = session.cancel();
            }
            completeCloseNow();
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        boolean lowMotion = isLowMotionNow();
        float dt = lastHoverFrameMs < 0L ? 0.016f : Mth.clamp((now - lastHoverFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastHoverFrameMs = now;

        transition.update(dt, LightMotion.disabled(), lowMotion);
        if (transition.isExitComplete()) {
            completeCloseNow();
            return;
        }

        float shellAlpha = transition.alpha();
        int shellSlideY = lowMotion ? 0 : transition.offsetYPx();

        // Anti-banding micro-dithered nocturnal vignette backdrop modulated by shellAlpha
        NocturnalMotion.drawDitheredVignette(g, width, height, shellAlpha);
        if (shellAlpha <= 0.01f) {
            return;
        }

        int effMouseX = transition.isExiting() ? -1000 : mouseX;
        int effMouseY = transition.isExiting() ? -1000 : mouseY;
        RoleScreenOption hoveredOption = null;

        g.pose().pushPose();
        if (shellSlideY != 0) {
            g.pose().translate(0.0f, (float) shellSlideY, 0.0f);
        }
        NocturnalUiMotion.pushUiAlpha(shellAlpha);
        try {
            if (session.kind() == RoleScreenKind.CONFIRM && confirmLayout != null) {
                SleeperModalChrome.drawModalFrame(g, font, confirmLayout.modal(), confirmLayout.closeBtn(),
                        title, false, effMouseX, effMouseY);
                NocturnalMotion.drawGuillocheVelvetWell(g,
                        confirmLayout.bodyArea().x(), confirmLayout.bodyArea().y(),
                        confirmLayout.bodyArea().w(), confirmLayout.bodyArea().h(),
                        TRAY_CHAMFER, shellAlpha, lowMotion);
                String promptText = SleeperModalChrome.truncatePlain(
                        font,
                        TrainHudChrome.cleanPlainText(Component.translatable("habitrain_core.role_screen.confirm_prompt", title)),
                        confirmLayout.bodyArea().w() - 12);
                int promptCol = NocturnalMotion.withScaledAlpha(SleeperModalChrome.TEXT_CHAMPAGNE, shellAlpha);
                if (NocturnalMotion.isSafeTextAlpha(promptCol)) {
                    g.drawString(font, promptText,
                            confirmLayout.bodyArea().x() + (confirmLayout.bodyArea().w() - font.width(promptText)) / 2,
                            confirmLayout.bodyArea().y() + (confirmLayout.bodyArea().h() - 8) / 2,
                            promptCol, false);
                }
            } else if (session.kind() == RoleScreenKind.PLAYER_PICK && playerLayout != null) {
                scroll.update(now, playerLayout.maxScrollX(), lowMotion,
                        SleeperModalChrome.PLAYER_CARD_W + SleeperModalChrome.PLAYER_GAP_X);
                SleeperModalChrome.drawModalFrame(g, font, playerLayout.modal(), playerLayout.closeBtn(),
                        title, false, effMouseX, effMouseY);
                SleeperModalChrome.drawSearchWell(g, font, playerLayout.searchWell(), playerLayout.searchClearHit(),
                        searchWidget, searchNoMatch, effMouseX, effMouseY);
                renderSearchWidgetWithAlpha(g, searchWidget, shellAlpha, effMouseX, effMouseY, partialTick);
                NocturnalMotion.drawGuillocheVelvetWell(g,
                        playerLayout.tray().x(), playerLayout.tray().y(),
                        playerLayout.tray().w(), playerLayout.tray().h(),
                        TRAY_CHAMFER, shellAlpha, lowMotion);

                SleeperModalChrome.Rect vp = playerLayout.viewport();
                String selectedBadge = Component.translatable("habitrain_core.role_screen.badge_selected").getString();
                String candidateBadge = Component.translatable("habitrain_core.role_screen.badge_pick").getString();

                enableModalScissor(g, vp.x(), vp.y() - 3, vp.right(), vp.bottom() + 2, shellSlideY);
                if (filteredOptions.isEmpty()) {
                    Component emptyKey = session.options().isEmpty()
                            ? Component.translatable("habitrain_core.role_screen.empty")
                            : Component.translatable("habitrain_core.role_screen.search_empty");
                    String empty = emptyKey.getString();
                    int emptyCol = NocturnalMotion.withScaledAlpha(SleeperModalChrome.TEXT_MUTED, shellAlpha);
                    if (NocturnalMotion.isSafeTextAlpha(emptyCol)) {
                        g.drawString(font, empty, vp.x() + (vp.w() - font.width(empty)) / 2,
                                vp.y() + (vp.h() - 8) / 2, emptyCol, false);
                    }
                } else {
                    int visOrdinal = 0;
                    for (int i = 0; i < filteredOptions.size(); i++) {
                        RoleScreenOption opt = filteredOptions.get(i);
                        int x = playerLayout.cardX(i, scroll.offset());
                        int y = playerLayout.cardY(i);
                        if (x + SleeperModalChrome.PLAYER_CARD_W < vp.x() || x > vp.right()) {
                            continue;
                        }
                        float staggerT = (lowMotion || transition.isExiting())
                                ? 1.0f
                                : transition.stagger(visOrdinal, CARD_STAGGER_STEP_MS, CARD_STAGGER_DUR_MS);
                        visOrdinal++;
                        float cardEffectiveAlpha = shellAlpha * staggerT;
                        if (cardEffectiveAlpha <= 0.02f) {
                            continue;
                        }

                        boolean isSel = opt.id().equals(session.selectedId());
                        boolean mouseHov = !transition.isExiting() && vp.contains(effMouseX, effMouseY)
                                && effMouseX >= x && effMouseX < x + SleeperModalChrome.PLAYER_CARD_W
                                && effMouseY >= y && effMouseY < y + SleeperModalChrome.PLAYER_CARD_H;
                        boolean activeHov = mouseHov || i == focusedIndex || isSel;
                        if (i < hoverProgress.length) {
                            hoverProgress[i] = lowMotion
                                    ? (activeHov ? 1.0f : 0.0f)
                                    : Mth.lerp(1.0f - (float) Math.exp(-20.0f * dt), hoverProgress[i], activeHov ? 1.0f : 0.0f);
                        }
                        float ht = i < hoverProgress.length ? hoverProgress[i] : 0.0f;
                        float lift = !lowMotion ? ht * 2.0f : 0.0f;
                        String badge = isSel ? selectedBadge : candidateBadge;

                        int rawFactionRgb = extractOptionRawRgb(opt.label());
                        int accent = resolveCardAccent(rawFactionRgb, isSel, mouseHov);
                        int cardStaggerY = (lowMotion || transition.isExiting())
                                ? 0
                                : Math.round((1.0f - staggerT) * 7.0f);

                        g.pose().pushPose();
                        if (cardStaggerY != 0) {
                            g.pose().translate(0.0f, (float) cardStaggerY, 0.0f);
                        }
                        drawRolePlayerCard(
                                g, x, y, SleeperModalChrome.PLAYER_CARD_W, SleeperModalChrome.PLAYER_CARD_H,
                                resolveSkin(opt.playerId()), opt.label().getString(), badge,
                                rawFactionRgb, accent, activeHov, isSel, ht, lift,
                                cardEffectiveAlpha, lowMotion
                        );
                        g.pose().popPose();

                        if (mouseHov && staggerT >= 0.85f && shellAlpha >= 0.85f) {
                            hoveredOption = opt;
                        }
                    }
                }
                g.disableScissor();

                if (playerLayout.horizontalScroll()) {
                    SleeperModalChrome.drawHorizontalScrollChrome(g, font, vp, playerLayout.progressRail(),
                            scroll.offset(), playerLayout.maxScrollX(), playerLayout.contentWidth(), effMouseX, effMouseY);
                }
            } else if (session.kind() == RoleScreenKind.LIST && listLayout != null) {
                scroll.update(now, listLayout.maxScrollY(), lowMotion, 0.0f);
                SleeperModalChrome.drawModalFrame(g, font, listLayout.modal(), listLayout.closeBtn(),
                        title, false, effMouseX, effMouseY);
                if (listLayout.searchWell() != null && listLayout.searchClearHit() != null) {
                    SleeperModalChrome.drawSearchWell(g, font, listLayout.searchWell(), listLayout.searchClearHit(),
                            searchWidget, searchNoMatch, effMouseX, effMouseY);
                }
                renderSearchWidgetWithAlpha(g, searchWidget, shellAlpha, effMouseX, effMouseY, partialTick);
                NocturnalMotion.drawGuillocheVelvetWell(g,
                        listLayout.tray().x(), listLayout.tray().y(),
                        listLayout.tray().w(), listLayout.tray().h(),
                        TRAY_CHAMFER, shellAlpha, lowMotion);

                SleeperModalChrome.Rect vp = listLayout.viewport();
                String selectedTag = Component.translatable("habitrain_core.role_screen.badge_selected").getString();

                enableModalScissor(g, vp.x(), vp.y() - 1, vp.right(), vp.bottom() + 1, shellSlideY);
                if (filteredOptions.isEmpty()) {
                    Component emptyKey = session.options().isEmpty()
                            ? Component.translatable("habitrain_core.role_screen.empty")
                            : Component.translatable("habitrain_core.role_screen.search_empty");
                    String empty = emptyKey.getString();
                    int emptyCol = NocturnalMotion.withScaledAlpha(SleeperModalChrome.TEXT_MUTED, shellAlpha);
                    if (NocturnalMotion.isSafeTextAlpha(emptyCol)) {
                        g.drawString(font, empty, vp.x() + (vp.w() - font.width(empty)) / 2,
                                vp.y() + (vp.h() - 8) / 2, emptyCol, false);
                    }
                } else {
                    int visOrdinal = 0;
                    for (int i = 0; i < filteredOptions.size(); i++) {
                        RoleScreenOption opt = filteredOptions.get(i);
                        int x = vp.x();
                        int y = listLayout.rowY(i, scroll.offset());
                        int w = vp.w();
                        int h = SleeperModalChrome.LIST_ROW_H;
                        if (y + h < vp.y() - 1 || y > vp.bottom() + 1) {
                            continue;
                        }
                        float staggerT = (lowMotion || transition.isExiting())
                                ? 1.0f
                                : transition.stagger(visOrdinal, CARD_STAGGER_STEP_MS, CARD_STAGGER_DUR_MS);
                        visOrdinal++;
                        float rowEffectiveAlpha = shellAlpha * staggerT;
                        if (rowEffectiveAlpha <= 0.02f) {
                            continue;
                        }

                        boolean isSel = opt.id().equals(session.selectedId());
                        boolean mouseHov = !transition.isExiting() && vp.contains(effMouseX, effMouseY)
                                && effMouseX >= x && effMouseX < x + w && effMouseY >= y && effMouseY < y + h;
                        boolean activeHov = mouseHov || i == focusedIndex;
                        if (i < hoverProgress.length) {
                            hoverProgress[i] = lowMotion
                                    ? (activeHov ? 1.0f : 0.0f)
                                    : Mth.lerp(1.0f - (float) Math.exp(-20.0f * dt), hoverProgress[i], activeHov ? 1.0f : 0.0f);
                        }
                        float ht = i < hoverProgress.length ? hoverProgress[i] : 0.0f;
                        int rawFactionRgb = extractOptionRawRgb(opt.label());
                        Component displayLabel = liftOptionLabelHsl(opt.label(), rawFactionRgb);
                        int rowRise = (lowMotion || transition.isExiting())
                                ? 0
                                : Math.round((1.0f - staggerT) * 6.0f);

                        g.pose().pushPose();
                        if (rowRise != 0) {
                            g.pose().translate(0.0f, (float) rowRise, 0.0f);
                        }
                        NocturnalUiMotion.pushUiAlpha(staggerT);
                        try {
                            SleeperModalChrome.drawListOptionStub(
                                    g, font, x, y, w, h, displayLabel,
                                    isSel ? ("\u2713 " + selectedTag) : null, isSel, activeHov, ht
                            );
                        } finally {
                            g.flush();
                            NocturnalUiMotion.popUiAlpha();
                        }
                        drawListRowFactionStubBar(g, x, y, w, h, rawFactionRgb, ht, isSel, rowEffectiveAlpha, lowMotion);
                        g.pose().popPose();

                        if (mouseHov && staggerT >= 0.85f && shellAlpha >= 0.85f) {
                            hoveredOption = opt;
                        }
                    }
                }
                g.disableScissor();

                SleeperModalChrome.drawVerticalScrollChrome(g, vp, listLayout.scrollbarRail(),
                        scroll.offset(), listLayout.maxScrollY(), listLayout.contentHeight(), effMouseX, effMouseY);
            }

            // Keep visual active state during 135ms exit so brass primary button fades smoothly via pushUiAlpha
            if (confirmButton != null) {
                confirmButton.active = session.canConfirm();
                confirmButton.render(g, effMouseX, effMouseY, partialTick);
            }
            if (cancelButton != null) {
                cancelButton.active = true;
                cancelButton.render(g, effMouseX, effMouseY, partialTick);
            }
        } finally {
            g.flush();
            NocturnalUiMotion.popUiAlpha();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            g.pose().popPose();
        }

        if (hoveredOption != null && !transition.isExiting()) {
            int rawRgb = extractOptionRawRgb(hoveredOption.label());
            Component tip = liftOptionLabelHsl(hoveredOption.label(), rawRgb);
            g.renderTooltip(font, tip, mouseX, mouseY);
        }
    }

    private void renderSearchWidgetWithAlpha(GuiGraphics g, @Nullable EditBox box, float shellAlpha,
                                             int mouseX, int mouseY, float partialTick) {
        if (box == null || !box.visible) {
            return;
        }
        if (shellAlpha >= 0.995f) {
            box.render(g, mouseX, mouseY, partialTick);
            return;
        }
        // Vanilla EditBox hardcodes 0xFF808080 when rendering its hint Component; fade hint/text explicitly
        String value = box.getValue();
        if (value == null || value.isEmpty()) {
            int hintArgb = NocturnalMotion.withScaledAlpha(0xFF6C7488, shellAlpha);
            if (NocturnalMotion.isSafeTextAlpha(hintArgb)) {
                String placeholder = SleeperModalChrome.truncatePlain(
                        font,
                        TrainHudChrome.cleanPlainText(Component.translatable("habitrain_core.role_screen.search_placeholder")),
                        box.getWidth() - 4);
                g.drawString(font, placeholder, box.getX(), box.getY(), hintArgb, false);
            }
        } else {
            int baseColor = searchNoMatch ? SleeperModalChrome.TEXT_DANGER_SOFT : SleeperModalChrome.TEXT_CHAMPAGNE;
            int textArgb = NocturnalMotion.withScaledAlpha(baseColor, shellAlpha);
            if (NocturnalMotion.isSafeTextAlpha(textArgb)) {
                box.setTextColor(textArgb);
                box.render(g, mouseX, mouseY, partialTick);
            }
        }
    }

    private static void enableModalScissor(GuiGraphics g, int x0, int y0, int x1, int y1, int slideY) {
        g.enableScissor(Math.min(x0, x1), Math.min(y0, y1) + slideY, Math.max(x0, x1), Math.max(y0, y1) + slideY);
    }

    /**
     * Renders a {@code 44x54} mitered player portrait card with:
     * <ul>
     *   <li>Exact {@link NocturnalMotion#CHAMFER_INSET_K} mitered octagon body &amp; dual-layer brass/faction border;</li>
     *   <li>True 45-degree chamfer-clipped trapezoid top faction wet-ink crown seated flush inside the inner border;</li>
     *   <li>{@link PlayerFaceRenderer#draw} modulated via {@code RenderSystem.setShaderColor(1f, 1f, 1f, cardEffectiveAlpha)};</li>
     *   <li>{@code 1.0f} integer-pixel player name and badge guarded by {@link NocturnalMotion#isSafeTextAlpha(int)}.</li>
     * </ul>
     */
    private void drawRolePlayerCard(
            GuiGraphics g,
            int x,
            int y,
            int w,
            int h,
            @Nullable ResourceLocation skinTexture,
            @Nullable String playerName,
            @Nullable String badgeText,
            int rawFactionRgb,
            int liftedAccent,
            boolean hovered,
            boolean selected,
            float hoverT,
            float liftPx,
            float cardEffectiveAlpha,
            boolean lowMotion
    ) {
        float a = Mth.clamp(cardEffectiveAlpha, 0.0f, 1.0f);
        if (a <= 0.02f) {
            return;
        }
        float fy = y - liftPx;
        float c = CARD_CHAMFER;
        float bdrT = (hovered || selected) ? 1.05f : 0.85f;

        int topBg = NocturnalMotion.withScaledAlpha(
                selected ? 0xF4253B6B : (hovered ? 0xF21E3159 : 0xEA14203B), a);
        int botBg = NocturnalMotion.withScaledAlpha(
                selected ? 0xF8162547 : (hovered ? 0xF6121E38 : 0xF00B1223), a);

        int resolvedBadgeAccent = liftedAccent != 0
                ? NocturnalMotion.liftColorHsl(liftedAccent, 0.54f, 0.24f, 0.88f)
                : 0;

        GuiGeo geo = GuiGeo.begin(g);
        if (hovered || selected) {
            NocturnalMotion.drawMiteredChamferFill(geo,
                    x - 1.0f, fy + 1.5f, w + 2.0f, h + 1.5f,
                    NocturnalMotion.outerChamfer(c, 1.0f),
                    NocturnalMotion.withScaledAlpha(0x38000000, a),
                    NocturnalMotion.withScaledAlpha(0x18000000, a));
        }

        // 1. Card Midnight Morocco leather gradient body
        NocturnalMotion.drawMiteredChamferFill(geo, x, fy, w, h, c, topBg, botBg);

        // 2. True 45-degree chamfer-clipped trapezoid top faction accent crown (zero corner ears/overhang)
        int crownTop;
        int crownBot;
        if (rawFactionRgb != 0) {
            NocturnalMotion.WetInkShades ink = NocturnalMotion.synthesizeWetInkShades(rawFactionRgb);
            float crownStrength = 0.78f + 0.22f * hoverT;
            crownTop = NocturnalMotion.withScaledAlpha(ink.highlightArgb(), crownStrength * a);
            crownBot = NocturnalMotion.withScaledAlpha(ink.deepPoolArgb(), (crownStrength - 0.06f) * a);
        } else {
            int fallbackCrown = selected ? SleeperModalChrome.BRASS_HI
                    : (resolvedBadgeAccent != 0 ? resolvedBadgeAccent : 0x66D0A658);
            crownTop = NocturnalMotion.withScaledAlpha(fallbackCrown, a);
            crownBot = NocturnalMotion.withScaledAlpha(fallbackCrown, 0.82f * a);
        }
        NocturnalMotion.drawChamferTopCrown(geo, x, fy, w, c, bdrT, 2.0f, crownTop, crownBot);

        // 3. Mitered outer brass / faction-highlighted border ring + optional inner hairline ring
        int bdrTop = NocturnalMotion.withScaledAlpha(
                selected ? NocturnalMotion.BRASS_OUTER_TOP
                        : (hovered ? SleeperModalChrome.BRASS_HI : 0xAA8A6A35), a);
        int bdrBot = NocturnalMotion.withScaledAlpha(
                (selected || hoverT > 0.08f) && rawFactionRgb != 0
                        ? liftedAccent
                        : (selected ? SleeperModalChrome.BRASS
                        : (hovered ? SleeperModalChrome.BRASS_DIM : 0x7747371F)), a);
        NocturnalMotion.drawMiteredChamferRing(geo, x, fy, w, h, c, bdrT, bdrTop, bdrBot);

        if (!lowMotion && (selected || hoverT > 0.45f)) {
            float inset = 1.85f;
            int innerCol = NocturnalMotion.withScaledAlpha(
                    NocturnalMotion.BRASS_INNER_TRIM, (selected ? 0.72f : hoverT * 0.52f) * a);
            NocturnalMotion.drawMiteredChamferRing(geo,
                    x + inset, fy + inset, w - inset * 2.0f, h - inset * 2.0f,
                    NocturnalMotion.innerChamfer(c, inset), 0.55f, innerCol, innerCol);
        }

        // 4. Recessed 24x24 portrait brass frame
        int faceSize = SleeperModalChrome.PLAYER_FACE_SIZE;
        int faceX = x + (w - faceSize) / 2;
        int faceY = Math.round(fy) + 5;
        NocturnalMotion.drawMiteredChamferFill(geo,
                faceX - 1.5f, faceY - 1.5f, faceSize + 3.0f, faceSize + 3.0f, 1.2f,
                NocturnalMotion.withScaledAlpha(0xCC060A14, a),
                NocturnalMotion.withScaledAlpha(0xD804070E, a));
        int frameTop = NocturnalMotion.withScaledAlpha((hovered || selected) ? SleeperModalChrome.BRASS_HI : 0x888A6A35, a);
        int frameBot = NocturnalMotion.withScaledAlpha((hovered || selected) ? SleeperModalChrome.BRASS_DIM : 0x6647371F, a);
        NocturnalMotion.drawMiteredChamferRing(geo,
                faceX - 1.5f, faceY - 1.5f, faceSize + 3.0f, faceSize + 3.0f, 1.2f, 0.78f,
                frameTop, frameBot);

        // 5. Bottom badge strip inside mitered lower corners
        if (badgeText != null && !badgeText.isEmpty()) {
            int basePill = resolvedBadgeAccent != 0
                    ? TrainHudChrome.withFixedAlpha(resolvedBadgeAccent, 0x2C)
                    : 0x44080D19;
            int pillArgb = NocturnalMotion.withScaledAlpha(basePill, a);
            float pillInset = 1.5f;
            float pillIc = NocturnalMotion.innerChamfer(c, pillInset);
            NocturnalMotion.drawMiteredChamferFill(geo,
                    x + pillInset, fy + h - 11.5f, w - pillInset * 2.0f, 10.0f, pillIc,
                    pillArgb, pillArgb);
            geo.rect(x + 4.0f, fy + h - 12.0f, x + w - 4.0f, fy + h - 11.3f,
                    NocturnalMotion.withScaledAlpha(0x388A6A35, a));
        }
        geo.end();

        // 6. Player portrait face modulated by cardEffectiveAlpha via RenderSystem shader color + alpha blend
        if (skinTexture != null) {
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, a);
            PlayerFaceRenderer.draw(g, skinTexture, faceX, faceY, faceSize);
            g.flush();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
        } else {
            g.fill(faceX, faceY, faceX + faceSize, faceY + faceSize,
                    NocturnalMotion.withScaledAlpha(0xFF2B3347, a));
        }

        // 7. 1.0f integer-pixel player name & bottom badge with < 8 alpha guard
        String cleanName = playerName == null ? "" : StringUtil.stripColor(playerName);
        String shortName = SleeperModalChrome.truncatePlain(font, cleanName, w - 4);
        int nameY = Math.round(fy) + 32;
        int nameCol = NocturnalMotion.withScaledAlpha(
                (hovered || selected) ? SleeperModalChrome.BRASS_HI : SleeperModalChrome.TEXT_CHAMPAGNE, a);
        if (NocturnalMotion.isSafeTextAlpha(nameCol)) {
            g.drawString(font, shortName, x + (w - font.width(shortName)) / 2, nameY, nameCol, false);
        }

        if (badgeText != null && !badgeText.isEmpty()) {
            String shortBadge = SleeperModalChrome.truncatePlain(font, badgeText, w - 6);
            int badgeY = Math.round(fy) + h - 10;
            int badgeCol = NocturnalMotion.withScaledAlpha(
                    resolvedBadgeAccent != 0 ? resolvedBadgeAccent : SleeperModalChrome.TEXT_MUTED, a);
            if (NocturnalMotion.isSafeTextAlpha(badgeCol)) {
                g.drawString(font, shortBadge, x + (w - font.width(shortBadge)) / 2, badgeY, badgeCol, false);
            }
        }
    }

    private static void drawListRowFactionStubBar(GuiGraphics g, float x, float y, float w, float h,
                                                  int rawFactionRgb, float hoverT, boolean selected,
                                                  float alpha, boolean lowMotion) {
        if (alpha <= 0.02f) {
            return;
        }
        if (rawFactionRgb != 0) {
            NocturnalMotion.WetInkShades ink = NocturnalMotion.synthesizeWetInkShades(rawFactionRgb);
            NocturnalMotion.drawMiteredChamferFill(g, x + 1.5f, y + 2.2f, 2.6f, h - 4.4f, 1.0f,
                    NocturnalMotion.withScaledAlpha(ink.highlightArgb(), (0.78f + 0.22f * hoverT) * alpha),
                    NocturnalMotion.withScaledAlpha(ink.deepPoolArgb(), (0.72f + 0.22f * hoverT) * alpha));
        }
        if (!lowMotion && (selected || hoverT > 0.05f)) {
            int lifted = rawFactionRgb != 0
                    ? NocturnalMotion.liftColorHsl(rawFactionRgb, 0.52f, 0.68f, 0.90f)
                    : NocturnalMotion.BRASS_OUTER_TOP;
            float strength = selected ? 0.88f : hoverT * 0.65f;
            NocturnalMotion.drawMiteredChamferRing(g, x, y, w, h, 2.2f, 0.75f,
                    NocturnalMotion.withScaledAlpha(NocturnalMotion.BRASS_OUTER_TOP, strength * alpha),
                    NocturnalMotion.withScaledAlpha(lifted, strength * 0.76f * alpha));
        }
    }

    private static int extractOptionRawRgb(Component label) {
        if (label == null) {
            return 0;
        }
        TextColor direct = label.getStyle().getColor();
        if (direct != null && (direct.getValue() & 0x00FFFFFF) != 0) {
            return direct.getValue() & 0x00FFFFFF;
        }
        for (Component part : label.toFlatList()) {
            TextColor tc = part.getStyle().getColor();
            if (tc != null && (tc.getValue() & 0x00FFFFFF) != 0) {
                return tc.getValue() & 0x00FFFFFF;
            }
        }
        return 0;
    }

    private static int resolveCardAccent(int rawFactionRgb, boolean selected, boolean hovered) {
        if (rawFactionRgb != 0) {
            return NocturnalMotion.liftColorHsl(0xFF000000 | rawFactionRgb,
                    selected || hovered ? 0.56f : 0.50f, 0.68f, 0.90f);
        }
        if (selected) {
            return SleeperModalChrome.FACTION_PASSENGER_COLOR;
        }
        return hovered ? SleeperModalChrome.BRASS_HI : 0xFF75809A;
    }

    private static Component liftOptionLabelHsl(Component original, int rawRgb) {
        if (rawRgb == 0) {
            return original;
        }
        int lifted = NocturnalMotion.liftColorHsl(0xFF000000 | rawRgb, 0.56f, 0.66f, 0.90f) & 0x00FFFFFF;
        Style liftedStyle = original.getStyle().withColor(TextColor.fromRgb(lifted));
        return Component.literal(original.getString()).withStyle(liftedStyle);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (transition.isExiting()) {
            return true;
        }
        long now = Util.getMillis();
        if (session.kind() == RoleScreenKind.PLAYER_PICK && playerLayout != null && playerLayout.horizontalScroll()) {
            double delta = Math.abs(scrollX) > Math.abs(scrollY) ? scrollX : scrollY;
            float step = (SleeperModalChrome.PLAYER_CARD_W + SleeperModalChrome.PLAYER_GAP_X) * 1.8f;
            if (scroll.scrollBy(delta, step, playerLayout.maxScrollX(), now)) {
                return true;
            }
        } else if (session.kind() == RoleScreenKind.LIST && listLayout != null) {
            double delta = scrollY != 0.0 ? scrollY : scrollX;
            float step = (SleeperModalChrome.LIST_ROW_H + SleeperModalChrome.LIST_ROW_GAP) * 1.5f;
            if (scroll.scrollBy(delta, step, listLayout.maxScrollY(), now)) {
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (transition.isExiting()) {
            return true;
        }
        if (btn == 0) {
            if (confirmLayout != null && confirmLayout.closeBtn().contains(mx, my)) {
                onClose();
                return true;
            }
            if (playerLayout != null) {
                if (playerLayout.closeBtn().contains(mx, my)) {
                    onClose();
                    return true;
                }
                if (searchWidget != null && !searchWidget.getValue().isEmpty()
                        && playerLayout.searchClearHit().contains(mx, my)) {
                    searchWidget.setValue("");
                    setFocused(searchWidget);
                    return true;
                }
                if (playerLayout.searchWell().contains(mx, my) && searchWidget != null) {
                    setFocused(searchWidget);
                    searchWidget.setFocused(true);
                }
                SleeperModalChrome.Rect vp = playerLayout.viewport();
                if (playerLayout.horizontalScroll()) {
                    float step = (SleeperModalChrome.PLAYER_CARD_W + SleeperModalChrome.PLAYER_GAP_X) * 2.0f;
                    if (scroll.offset() > 1.0f && mx >= vp.x() && mx <= vp.x() + 12
                            && my >= vp.y() && my <= vp.bottom()) {
                        scroll.scrollBy(1.0, step, playerLayout.maxScrollX(), Util.getMillis());
                        return true;
                    }
                    if (scroll.offset() < playerLayout.maxScrollX() - 1.0f
                            && mx >= vp.right() - 12 && mx <= vp.right()
                            && my >= vp.y() && my <= vp.bottom()) {
                        scroll.scrollBy(-1.0, step, playerLayout.maxScrollX(), Util.getMillis());
                        return true;
                    }
                    if (scroll.mouseClickedTrack(mx, my, playerLayout.progressRail(), true,
                            vp.w(), playerLayout.contentWidth())) {
                        return true;
                    }
                }
                if (vp.contains(mx, my)) {
                    for (int i = 0; i < filteredOptions.size(); i++) {
                        int x = playerLayout.cardX(i, scroll.offset());
                        int y = playerLayout.cardY(i);
                        if (mx >= x && mx < x + SleeperModalChrome.PLAYER_CARD_W
                                && my >= y && my < y + SleeperModalChrome.PLAYER_CARD_H) {
                            selectOption(i, true);
                            return true;
                        }
                    }
                }
            } else if (listLayout != null) {
                if (listLayout.closeBtn().contains(mx, my)) {
                    onClose();
                    return true;
                }
                if (searchWidget != null && !searchWidget.getValue().isEmpty()
                        && listLayout.searchClearHit() != null && listLayout.searchClearHit().contains(mx, my)) {
                    searchWidget.setValue("");
                    setFocused(searchWidget);
                    return true;
                }
                if (listLayout.searchWell() != null && listLayout.searchWell().contains(mx, my) && searchWidget != null) {
                    setFocused(searchWidget);
                    searchWidget.setFocused(true);
                }
                if (scroll.mouseClickedTrack(mx, my, listLayout.scrollbarRail(), false,
                        listLayout.viewport().h(), listLayout.contentHeight())) {
                    return true;
                }
                SleeperModalChrome.Rect vp = listLayout.viewport();
                if (vp.contains(mx, my)) {
                    for (int i = 0; i < filteredOptions.size(); i++) {
                        int y = listLayout.rowY(i, scroll.offset());
                        if (my >= y && my < y + SleeperModalChrome.LIST_ROW_H) {
                            selectOption(i, true);
                            return true;
                        }
                    }
                }
            }
        }
        return super.mouseClicked(mx, my, btn);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (transition.isExiting()) {
            return true;
        }
        if (playerLayout != null && playerLayout.horizontalScroll()
                && scroll.mouseDraggedTrack(mx, my, playerLayout.progressRail(), true,
                playerLayout.viewport().w(), playerLayout.contentWidth())) {
            return true;
        }
        if (listLayout != null && scroll.mouseDraggedTrack(mx, my, listLayout.scrollbarRail(), false,
                listLayout.viewport().h(), listLayout.contentHeight())) {
            return true;
        }
        return super.mouseDragged(mx, my, btn, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        scroll.mouseReleased();
        return super.mouseReleased(mx, my, btn);
    }

    private boolean forwardMovementKeyIfUnfocused(int keyCode, int scanCode, boolean pressed) {
        if (minecraft == null || minecraft.options == null) {
            return false;
        }
        if (pressed && searchWidget != null && searchWidget.isFocused() && !transition.isExiting()) {
            return false;
        }
        InputConstants.Key inputKey = InputConstants.getKey(keyCode, scanCode);
        KeyMapping[] moveKeys = {
                minecraft.options.keyUp,
                minecraft.options.keyDown,
                minecraft.options.keyLeft,
                minecraft.options.keyRight,
                minecraft.options.keyJump,
                minecraft.options.keySprint,
                minecraft.options.keyShift
        };
        for (KeyMapping mapping : moveKeys) {
            if (mapping != null && mapping.matches(keyCode, scanCode)) {
                KeyMapping.set(inputKey, pressed);
                if (pressed) {
                    KeyMapping.click(inputKey);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (forwardMovementKeyIfUnfocused(keyCode, scanCode, false)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (SleeperModalChrome.handleGlobalHotkeys(keyCode)) {
            if (LightMotion.disabled() && transition.isExiting()) {
                completeCloseNow();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (transition.isExiting()) {
                completeCloseNow();
            } else {
                onClose();
            }
            return true;
        }
        if (forwardMovementKeyIfUnfocused(keyCode, scanCode, true)) {
            return true;
        }
        if (transition.isExiting()) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (session.kind() != RoleScreenKind.CONFIRM && !session.canConfirm()) {
                if (focusedIndex >= 0 && focusedIndex < filteredOptions.size()) {
                    selectOption(focusedIndex, false);
                } else if (filteredOptions.size() == 1) {
                    selectOption(0, false);
                }
            }
            if (session.canConfirm()) {
                beginCloseWithResult(session.confirm());
                return true;
            }
        }
        boolean searchBlocksHoriz = searchWidget != null && searchWidget.isFocused() && !searchWidget.getValue().isEmpty()
                && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT
                || keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END);
        if (!searchBlocksHoriz && !filteredOptions.isEmpty()) {
            if (session.kind() == RoleScreenKind.PLAYER_PICK && playerLayout != null) {
                int span = playerLayout.horizontalScroll() ? playerLayout.rows() : Math.max(1, playerLayout.visibleWholeCols());
                int next = SleeperModalChrome.moveGridFocus(focusedIndex, filteredOptions.size(), span,
                        keyCode, playerLayout.horizontalScroll());
                if (next >= 0) {
                    selectOption(next, false);
                    if (playerLayout.horizontalScroll()) {
                        int col = focusedIndex / playerLayout.rows();
                        float x0 = col * (SleeperModalChrome.PLAYER_CARD_W + SleeperModalChrome.PLAYER_GAP_X);
                        scroll.ensureVisible(x0, x0 + SleeperModalChrome.PLAYER_CARD_W,
                                playerLayout.viewport().w(), playerLayout.maxScrollX());
                    }
                    return true;
                }
            } else if (session.kind() == RoleScreenKind.LIST && listLayout != null) {
                int next = SleeperModalChrome.moveGridFocus(focusedIndex, filteredOptions.size(), 1, keyCode, false);
                if (next >= 0) {
                    selectOption(next, false);
                    float y0 = focusedIndex * (SleeperModalChrome.LIST_ROW_H + SleeperModalChrome.LIST_ROW_GAP);
                    scroll.ensureVisible(y0, y0 + SleeperModalChrome.LIST_ROW_H,
                            listLayout.viewport().h(), listLayout.maxScrollY());
                    return true;
                }
            }
        }
        if (keyCode == GLFW.GLFW_KEY_SLASH && searchWidget != null && !searchWidget.isFocused()) {
            setFocused(searchWidget);
            searchWidget.setFocused(true);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
