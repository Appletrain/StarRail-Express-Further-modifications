package com.habitrain.core.client.role;

import com.habitrain.core.api.role.v2.client.RoleScreenKind;
import com.habitrain.core.api.role.v2.client.RoleScreenOption;
import com.habitrain.core.api.role.v2.client.RoleScreenResult;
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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 「星夜快车 · 乘务调度卷宗」风格化的 Role v2 通用单选/列表/确认弹窗（无翻页按钮，连续滚轮与键盘无障碍操作）。
 */
@Environment(EnvType.CLIENT)
public final class RoleScreen extends Screen {
    private final @Nullable Screen parent;
    private final RoleScreenSession session;
    private final Consumer<RoleScreenResult> callback;
    private final BooleanSupplier stillAvailable;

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
    private @Nullable String lastClickedId;
    private long lastClickedAtMs = -1L;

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

    @Override
    protected void init() {
        super.init();
        if (openedAtMs < 0L) {
            openedAtMs = Util.getMillis();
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

    private void initConfirmLayout() {
        confirmLayout = SleeperModalChrome.solveConfirmModalLayout(width, height);
        confirmButton = new SleeperButton(
                confirmLayout.confirmBtn().x(), confirmLayout.confirmBtn().y(),
                confirmLayout.confirmBtn().w(), confirmLayout.confirmBtn().h(),
                Component.translatable("habitrain_core.role_screen.confirm"), true,
                button -> finish(session.confirm()));
        confirmButton.active = session.canConfirm();
        addWidget(confirmButton);

        cancelButton = new SleeperButton(
                confirmLayout.cancelBtn().x(), confirmLayout.cancelBtn().y(),
                confirmLayout.cancelBtn().w(), confirmLayout.cancelBtn().h(),
                CommonComponents.GUI_CANCEL, false, button -> onClose());
        addWidget(cancelButton);
    }

    private void onSearchChanged(String text) {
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

        if (session.kind() == RoleScreenKind.PLAYER_PICK) {
            int anchorCount = Math.max(1, Math.max(session.options().size(), filteredOptions.size()));
            playerLayout = SleeperModalChrome.solvePlayerModalLayout(width, height, anchorCount, false, false, true);
            if (!filteredOptions.isEmpty() && filteredOptions.size() <= 8) {
                PlayerModalLayout sub = SleeperModalChrome.solvePlayerModalLayout(
                        width, height, filteredOptions.size(), false, false, true);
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
            ensureSearchBox(playerLayout.searchEditBox());
            int btnW = (playerLayout.footer().w() - 8) / 2;
            int btnY = playerLayout.footer().y() + 2;
            ensureActionButtons(
                    new SleeperModalChrome.Rect(playerLayout.footer().x(), btnY, btnW, 18),
                    new SleeperModalChrome.Rect(playerLayout.footer().right() - btnW, btnY, btnW, 18)
            );
            scroll.clampToMax(playerLayout.maxScrollX());
        } else {
            listLayout = SleeperModalChrome.solveListModalLayout(
                    width, height, session.options().size(), filteredOptions.size());
            if (listLayout.searchEditBox() != null) {
                ensureSearchBox(listLayout.searchEditBox());
            }
            ensureActionButtons(listLayout.confirmBtn(), listLayout.cancelBtn());
            scroll.clampToMax(listLayout.maxScrollY());
        }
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
                    button -> finish(session.confirm()));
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
        if (index < 0 || index >= filteredOptions.size()) {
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
            finish(session.confirm());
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

    private void finish(@Nullable RoleScreenResult result) {
        if (result == null) {
            return;
        }
        // Completion precedes setScreen: removed() must not double-fire.
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
        deliver(result);
    }

    @Nullable Screen parentScreen() {
        return parent;
    }

    private void deliver(@Nullable RoleScreenResult result) {
        if (result == null) {
            return;
        }
        try {
            callback.accept(result);
        } catch (Throwable failure) {
            LoggerFactory.getLogger("RoleScreen").error("Role screen callback failed", failure);
        }
    }

    @Override
    public void onClose() {
        finish(session.cancel());
    }

    @Override
    public void removed() {
        deliver(session.cancel());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (!stillAvailable.getAsBoolean()) {
            onClose();
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        SleeperModalChrome.drawBackdrop(g, width, height, openedAtMs);
        float dt = lastHoverFrameMs < 0L ? 0.0f : Mth.clamp((now - lastHoverFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastHoverFrameMs = now;

        if (session.kind() == RoleScreenKind.CONFIRM && confirmLayout != null) {
            SleeperModalChrome.drawModalFrame(g, font, confirmLayout.modal(), confirmLayout.closeBtn(),
                    title, false, mouseX, mouseY);
            SleeperModalChrome.drawRecessedTray(g, confirmLayout.bodyArea());
            String promptText = SleeperModalChrome.truncatePlain(
                    font,
                    TrainHudChrome.cleanPlainText(Component.translatable("habitrain_core.role_screen.confirm_prompt", title)),
                    confirmLayout.bodyArea().w() - 12);
            g.drawString(font, promptText,
                    confirmLayout.bodyArea().x() + (confirmLayout.bodyArea().w() - font.width(promptText)) / 2,
                    confirmLayout.bodyArea().y() + (confirmLayout.bodyArea().h() - 8) / 2,
                    SleeperModalChrome.TEXT_CHAMPAGNE, false);
        } else if (session.kind() == RoleScreenKind.PLAYER_PICK && playerLayout != null) {
            scroll.update(now, playerLayout.maxScrollX(), SleeperModalChrome.isLowMotion(),
                    SleeperModalChrome.PLAYER_CARD_W + SleeperModalChrome.PLAYER_GAP_X);
            SleeperModalChrome.drawModalFrame(g, font, playerLayout.modal(), playerLayout.closeBtn(),
                    title, false, mouseX, mouseY);
            SleeperModalChrome.drawSearchWell(g, font, playerLayout.searchWell(), playerLayout.searchClearHit(),
                    searchWidget, searchNoMatch, mouseX, mouseY);
            if (searchWidget != null) {
                searchWidget.render(g, mouseX, mouseY, partialTick);
            }
            SleeperModalChrome.drawRecessedTray(g, playerLayout.tray());

            SleeperModalChrome.Rect vp = playerLayout.viewport();
            RoleScreenOption hoveredOption = null;
            String selectedBadge = Component.translatable("habitrain_core.role_screen.badge_selected").getString();
            String candidateBadge = Component.translatable("habitrain_core.role_screen.badge_pick").getString();

            g.enableScissor(vp.x(), vp.y() - 3, vp.right(), vp.bottom() + 2);
            if (filteredOptions.isEmpty()) {
                Component emptyKey = session.options().isEmpty()
                        ? Component.translatable("habitrain_core.role_screen.empty")
                        : Component.translatable("habitrain_core.role_screen.search_empty");
                String empty = emptyKey.getString();
                g.drawString(font, empty, vp.x() + (vp.w() - font.width(empty)) / 2,
                        vp.y() + (vp.h() - 8) / 2, SleeperModalChrome.TEXT_MUTED, false);
            } else {
                for (int i = 0; i < filteredOptions.size(); i++) {
                    RoleScreenOption opt = filteredOptions.get(i);
                    int x = playerLayout.cardX(i, scroll.offset());
                    int y = playerLayout.cardY(i);
                    if (x + SleeperModalChrome.PLAYER_CARD_W < vp.x() || x > vp.right()) {
                        continue;
                    }
                    boolean isSel = opt.id().equals(session.selectedId());
                    boolean mouseHov = vp.contains(mouseX, mouseY)
                            && mouseX >= x && mouseX < x + SleeperModalChrome.PLAYER_CARD_W
                            && mouseY >= y && mouseY < y + SleeperModalChrome.PLAYER_CARD_H;
                    boolean activeHov = mouseHov || i == focusedIndex || isSel;
                    if (i < hoverProgress.length) {
                        hoverProgress[i] = SleeperModalChrome.isLowMotion()
                                ? (activeHov ? 1.0f : 0.0f)
                                : Mth.lerp(1.0f - (float) Math.exp(-20.0f * dt), hoverProgress[i], activeHov ? 1.0f : 0.0f);
                    }
                    float lift = (i < hoverProgress.length && !SleeperModalChrome.isLowMotion())
                            ? hoverProgress[i] * 2.0f : 0.0f;
                    String badge = isSel ? selectedBadge : candidateBadge;
                    int accent = isSel ? SleeperModalChrome.FACTION_PASSENGER_COLOR
                            : (mouseHov ? SleeperModalChrome.BRASS_HI : 0xFF75809A);
                    SleeperModalChrome.drawPlayerCard(
                            g, font, x, y, SleeperModalChrome.PLAYER_CARD_W, SleeperModalChrome.PLAYER_CARD_H,
                            resolveSkin(opt.playerId()), opt.label().getString(),
                            badge, accent, activeHov, isSel, false, lift
                    );
                    if (mouseHov) {
                        hoveredOption = opt;
                    }
                }
            }
            g.disableScissor();

            if (playerLayout.horizontalScroll()) {
                SleeperModalChrome.drawHorizontalScrollChrome(g, font, vp, playerLayout.progressRail(),
                        scroll.offset(), playerLayout.maxScrollX(), playerLayout.contentWidth(), mouseX, mouseY);
            }
            if (hoveredOption != null) {
                g.renderTooltip(font, hoveredOption.label(), mouseX, mouseY);
            }
        } else if (session.kind() == RoleScreenKind.LIST && listLayout != null) {
            scroll.update(now, listLayout.maxScrollY(), SleeperModalChrome.isLowMotion(), 0.0f);
            SleeperModalChrome.drawModalFrame(g, font, listLayout.modal(), listLayout.closeBtn(),
                    title, false, mouseX, mouseY);
            if (listLayout.searchWell() != null && listLayout.searchClearHit() != null) {
                SleeperModalChrome.drawSearchWell(g, font, listLayout.searchWell(), listLayout.searchClearHit(),
                        searchWidget, searchNoMatch, mouseX, mouseY);
            }
            if (searchWidget != null) {
                searchWidget.render(g, mouseX, mouseY, partialTick);
            }
            SleeperModalChrome.drawRecessedTray(g, listLayout.tray());

            SleeperModalChrome.Rect vp = listLayout.viewport();
            String selectedTag = Component.translatable("habitrain_core.role_screen.badge_selected").getString();

            g.enableScissor(vp.x(), vp.y() - 1, vp.right(), vp.bottom() + 1);
            if (filteredOptions.isEmpty()) {
                Component emptyKey = session.options().isEmpty()
                        ? Component.translatable("habitrain_core.role_screen.empty")
                        : Component.translatable("habitrain_core.role_screen.search_empty");
                String empty = emptyKey.getString();
                g.drawString(font, empty, vp.x() + (vp.w() - font.width(empty)) / 2,
                        vp.y() + (vp.h() - 8) / 2, SleeperModalChrome.TEXT_MUTED, false);
            } else {
                for (int i = 0; i < filteredOptions.size(); i++) {
                    RoleScreenOption opt = filteredOptions.get(i);
                    int x = vp.x();
                    int y = listLayout.rowY(i, scroll.offset());
                    int w = vp.w();
                    int h = SleeperModalChrome.LIST_ROW_H;
                    if (y + h < vp.y() - 1 || y > vp.bottom() + 1) {
                        continue;
                    }
                    boolean isSel = opt.id().equals(session.selectedId());
                    boolean mouseHov = vp.contains(mouseX, mouseY)
                            && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
                    boolean activeHov = mouseHov || i == focusedIndex;
                    if (i < hoverProgress.length) {
                        hoverProgress[i] = SleeperModalChrome.isLowMotion()
                                ? (activeHov ? 1.0f : 0.0f)
                                : Mth.lerp(1.0f - (float) Math.exp(-20.0f * dt), hoverProgress[i], activeHov ? 1.0f : 0.0f);
                    }
                    float ht = i < hoverProgress.length ? hoverProgress[i] : 0.0f;
                    SleeperModalChrome.drawListOptionStub(
                            g, font, x, y, w, h, opt.label(),
                            isSel ? ("\u2713 " + selectedTag) : null, isSel, activeHov, ht
                    );
                }
            }
            g.disableScissor();

            SleeperModalChrome.drawVerticalScrollChrome(g, vp, listLayout.scrollbarRail(),
                    scroll.offset(), listLayout.maxScrollY(), listLayout.contentHeight(), mouseX, mouseY);
        }

        if (confirmButton != null) {
            confirmButton.active = session.canConfirm();
            confirmButton.render(g, mouseX, mouseY, partialTick);
        }
        if (cancelButton != null) {
            cancelButton.render(g, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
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

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (SleeperModalChrome.handleGlobalHotkeys(keyCode)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (session.kind() != RoleScreenKind.CONFIRM && ! session.canConfirm()) {
                if (focusedIndex >= 0 && focusedIndex < filteredOptions.size()) {
                    selectOption(focusedIndex, false);
                } else if (filteredOptions.size() == 1) {
                    selectOption(0, false);
                }
            }
            if (session.canConfirm()) {
                finish(session.confirm());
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
