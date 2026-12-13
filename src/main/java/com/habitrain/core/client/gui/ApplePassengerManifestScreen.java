package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.ApplePassengerManifestView.HitTarget;
import com.habitrain.core.client.gui.ApplePassengerManifestView.ManifestGeometry;
import com.habitrain.core.client.gui.ApplePassengerManifestView.PassengerEntry;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Stage;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.StageMachineState;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.util.ClientKeyEdgeGuard;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.world.entity.player.Player;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 午夜卧铺 · 列车乘员点名舱单第二阶段交互屏幕（与第一阶段 HUD 速览共享同一 {@link ApplePassengerManifestView} 实例）。
 *
 * <p>核心防坑保障：</p>
 * <ul>
 *   <li>{@link #isPauseScreen()} 恒返回 {@code false}，绝不暂停单人集成服务端或打断多人心跳；</li>
 *   <li>{@code tabHeldOnEnter} 防误关锁存：按住 {@code Tab} 点左/右键进入本界面时，松开进入那一下 {@code Tab}
 *       以及按住期间的 {@code GLFW_REPEAT} 连发均不会误关界面；待手指松开 {@code Tab} 后，再按一次 {@code Tab}、
 *       {@code ESC}、右上角 {@code ×} 或右键舱单皮革框外空白处即可播放 160ms 合卷动效并重锁视角；</li>
 *   <li>点击主职业或词条行李吊牌直跳 {@link AppleRoleArchiveScreen} 右栏详情，按 {@code ESC} 返回时完整保留
 *       滚动位置、筛选分类、搜索词与刚才查看的乘员高亮框。</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class ApplePassengerManifestScreen extends Screen {

    private final ApplePassengerManifestView view;
    private boolean tabHeldOnEnter;
    private boolean closeDispatched;
    private boolean openingChildArchive;
    private @Nullable EditBox searchBox;

    public ApplePassengerManifestScreen(ApplePassengerManifestView sharedView, boolean tabHeldOnEnter) {
        super(Component.translatable("screen.habitrain_core.passenger_manifest.title"));
        this.view = sharedView;
        this.tabHeldOnEnter = tabHeldOnEnter;
        PassengerManifestController.notifyInteractiveScreenActive(tabHeldOnEnter);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // 由 ApplePassengerManifestView 统一渲染半透午夜车厢渐晕与 3D 台灯光场，屏蔽原版模糊遮罩避免闪烁
    }

    public ApplePassengerManifestView view() {
        return view;
    }

    public boolean isTabHeldOnEnter() {
        return tabHeldOnEnter;
    }

    @Override
    protected void init() {
        super.init();
        this.openingChildArchive = false;
        this.closeDispatched = false;
        if (this.tabHeldOnEnter && !PassengerManifestController.isPhysicalPlayerListKeyDown(this.minecraft)) {
            this.tabHeldOnEnter = false;
        }
        PassengerManifestController.notifyInteractiveScreenActive(this.tabHeldOnEnter);
        view.ensureOpened(false);

        ViewerContext viewer = PassengerManifestController.captureViewerContext(this.minecraft);
        view.refreshDataIfNeeded(this.minecraft, viewer, PassengerManifestController.clientTickEpoch());

        ManifestGeometry geo = ApplePassengerManifestView.solveGeometry(
                this.width, this.height, Math.max(1, view.filteredEntries().size()));
        initSearchBox(geo);
    }

    private void initSearchBox(ManifestGeometry geo) {
        String existing = view.searchQuery();
        boolean wasFocused = searchBox != null && searchBox.isFocused();
        if (searchBox != null) {
            removeWidget(searchBox);
        }
        searchBox = new EditBox(
                this.font,
                geo.searchX() + 14,
                geo.searchY() + (geo.searchH() - 8) / 2,
                Math.max(28, geo.searchW() - 26),
                10,
                Component.translatable("screen.habitrain_core.passenger_manifest.search_hint"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(48);
        searchBox.setHint(Component.translatable("screen.habitrain_core.passenger_manifest.search_hint")
                .withStyle(ChatFormatting.GRAY));
        searchBox.setTextColor(DecoArt.INK_BRIGHT);
        searchBox.setValue(existing);
        searchBox.setResponder(this::onSearchChanged);
        addWidget(searchBox);
        if (wasFocused) {
            searchBox.setFocused(true);
            setFocused(searchBox);
        }
    }

    private void syncSearchBoxBounds(@Nullable ManifestGeometry geo) {
        if (searchBox == null || geo == null) {
            return;
        }
        searchBox.setX(geo.searchX() + 14);
        searchBox.setY(geo.searchY() + (geo.searchH() - 8) / 2);
        searchBox.setWidth(Math.max(28, geo.searchW() - 26));
    }

    private void onSearchChanged(String text) {
        view.setSearchQuery(text);
        if (this.minecraft != null) {
            ViewerContext viewer = PassengerManifestController.captureViewerContext(this.minecraft);
            view.refreshDataIfNeeded(this.minecraft, viewer, PassengerManifestController.clientTickEpoch());
        }
        if (searchBox != null) {
            boolean noMatch = view.filteredEntries().isEmpty() && !view.searchQuery().isEmpty();
            searchBox.setTextColor(noMatch ? 0xFFFF9A8E : DecoArt.INK_BRIGHT);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.minecraft == null) {
            return;
        }
        ViewerContext viewer = PassengerManifestController.captureViewerContext(this.minecraft);
        if (!PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer)) {
            // 局中突然被复活为存活参赛者时，零延迟立即释放界面与光标控制权
            forceImmediateExitToGame();
            return;
        }
        if (tabHeldOnEnter && !PassengerManifestController.isPhysicalPlayerListKeyDown(this.minecraft)) {
            tabHeldOnEnter = false;
            PassengerManifestController.notifyInteractiveScreenActive(false);
        }
        view.refreshDataIfNeeded(this.minecraft, viewer, PassengerManifestController.clientTickEpoch());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.minecraft == null) {
            return;
        }
        ViewerContext viewer = PassengerManifestController.captureViewerContext(this.minecraft);
        if (!PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer)) {
            forceImmediateExitToGame();
            return;
        }
        if (tabHeldOnEnter && !PassengerManifestController.isPhysicalPlayerListKeyDown(this.minecraft)) {
            tabHeldOnEnter = false;
            PassengerManifestController.notifyInteractiveScreenActive(false);
        }

        view.refreshDataIfNeeded(this.minecraft, viewer, PassengerManifestController.clientTickEpoch());

        view.render(g, this.minecraft, this.width, this.height, mouseX, mouseY, true, () -> {
            syncSearchBoxBounds(view.geometry());
            if (searchBox != null) {
                searchBox.render(g, mouseX, mouseY, partialTick);
            }
        });

        if (view.isClosing() && view.isCloseAnimationFinished(Util.getMillis())) {
            finishCloseToGame();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (view.isClosing()) {
            return true;
        }
        ManifestGeometry geo = view.geometry();
        // 右键点击舱单摩洛哥皮革框外侧空白处 -> 快捷收起舱单并重锁视角
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (geo != null && !geo.isInsideLedger(mx, my)) {
                beginCloseToGame();
                return true;
            }
            if (view.hasPinnedOverflow()) {
                view.clearPinnedOverflow();
                return true;
            }
            return true;
        }

        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mx, my, button);
        }

        if (view.tryBeginScrollbarDrag(mx, my)) {
            unfocusSearchBox();
            return true;
        }

        HitTarget hit = view.hitTest(this.font, mx, my, this.width, this.height);
        if (!(hit instanceof HitTarget.SearchBoxArea) && !(hit instanceof HitTarget.ClearSearchButton)) {
            unfocusSearchBox();
        }
        if (!(hit instanceof HitTarget.OverflowModifiersTag) && !(hit instanceof HitTarget.ModifierBaggageTag)) {
            view.clearPinnedOverflow();
        }

        if (hit == null) {
            return true;
        }

        switch (hit) {
            case HitTarget.CloseButton ignored -> beginCloseToGame();
            case HitTarget.ToggleLightweightButton ignored -> toggleLightweightMode();
            case HitTarget.LampSwitch ignored -> view.toggleLampSwitch(mx, my, this.width, this.height);
            case HitTarget.ClearSearchButton ignored -> clearSearchText();
            case HitTarget.SearchBoxArea ignored -> {
                if (searchBox != null) {
                    searchBox.setFocused(true);
                    setFocused(searchBox);
                    searchBox.mouseClicked(mx, my, button);
                }
            }
            case HitTarget.FilterTabChip chip -> view.setActiveFilter(chip.tab(), true);
            case HitTarget.PrimaryRoleChip roleHit -> jumpToRoleArchive(roleHit.entry(), roleHit.role(), null);
            case HitTarget.ModifierBaggageTag modHit -> jumpToRoleArchive(modHit.entry(), null, modHit.modifier());
            case HitTarget.OverflowModifiersTag overHit -> view.togglePinnedOverflow(overHit.entry().uuid());
            case HitTarget.PossessButton possessHit -> possessTargetAndClose(possessHit.entry());
            case HitTarget.CardBody cardBody -> {
                view.setKeyboardFocusIndex(cardBody.index());
                view.setHighlightedPlayerUuid(cardBody.entry().uuid());
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (view.isClosing()) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && view.onMouseDragged(my)) {
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        view.onMouseReleased();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (view.isClosing()) {
            return true;
        }
        if (Math.abs(scrollY) > 1.0e-5 && view.maxScroll() > 0.5f) {
            view.scrollByWheel(scrollY);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (PassengerManifestController.matchesPlayerListKey(this.minecraft, keyCode, scanCode)) {
            StageMachineState updated = PassengerRoleVisibilityPolicy.onTabKeyReleasedInScreen(
                    new StageMachineState(Stage.INTERACTIVE_SCREEN, tabHeldOnEnter));
            tabHeldOnEnter = updated.tabHeldOnEnter();
            PassengerManifestController.notifyInteractiveScreenActive(tabHeldOnEnter);
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (view.isClosing()) {
            return true;
        }
        boolean searchFocused = searchBox != null && searchBox.isFocused();

        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (view.hasPinnedOverflow()) {
                view.clearPinnedOverflow();
                return true;
            }
            if (searchFocused) {
                unfocusSearchBox();
                return true;
            }
            beginCloseToGame();
            return true;
        }

        // Tab 防误关锁存：进入时未松开的那次 Tab（含长按 GLFW_REPEAT 连发）绝不关闭界面
        if (PassengerManifestController.matchesPlayerListKey(this.minecraft, keyCode, scanCode)) {
            StageMachineState next = PassengerRoleVisibilityPolicy.onTabKeyPressedInScreen(
                    new StageMachineState(Stage.INTERACTIVE_SCREEN, tabHeldOnEnter),
                    searchFocused);
            if (next.stage() == Stage.SCREEN_CLOSING) {
                beginCloseToGame();
            }
            return true;
        }

        if ((keyCode == GLFW.GLFW_KEY_F && hasControlDown())
                || (keyCode == GLFW.GLFW_KEY_SLASH && !searchFocused)) {
            if (searchBox != null) {
                searchBox.setFocused(true);
                setFocused(searchBox);
            }
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_F6) {
            if (!ClientKeyEdgeGuard.isRepeatEvent()) {
                toggleLightweightMode();
            }
            return true;
        }

        if (searchFocused) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                unfocusSearchBox();
                return true;
            }
            if (searchBox.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        // 方向键网格卡片焦点切换 + Enter 一键跳转档案详情
        List<PassengerEntry> entries = view.filteredEntries();
        if (!entries.isEmpty()) {
            ManifestGeometry geo = view.geometry();
            int cols = geo != null ? Math.max(1, geo.columns()) : 2;
            int cur = view.keyboardFocusIndex();
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                moveKeyboardFocus(cur < 0 ? 0 : Math.min(entries.size() - 1, cur + 1));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                moveKeyboardFocus(cur < 0 ? 0 : Math.max(0, cur - 1));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                moveKeyboardFocus(cur < 0 ? 0 : Math.min(entries.size() - 1, cur + cols));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                moveKeyboardFocus(cur < 0 ? entries.size() - 1 : Math.max(0, cur - cols));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                PassengerEntry focused = view.focusedEntry();
                if (focused != null && focused.roleVisible() && focused.resolvedRole() != null) {
                    jumpToRoleArchive(focused, focused.resolvedRole(), null);
                    return true;
                }
            }
        }

        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (view.isClosing()) {
            return true;
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    private void moveKeyboardFocus(int targetIdx) {
        view.setKeyboardFocusIndex(targetIdx);
        PassengerEntry focused = view.focusedEntry();
        if (focused != null) {
            view.setHighlightedPlayerUuid(focused.uuid());
            ArchiveSounds.select(targetIdx);
        }
    }

    private void jumpToRoleArchive(PassengerEntry entry,
                                   @Nullable SRERole targetRole,
                                   @Nullable SREModifier targetModifier) {
        if (this.minecraft == null || !entry.roleVisible()) {
            return;
        }
        if (targetRole == null && targetModifier == null) {
            return;
        }
        view.setHighlightedPlayerUuid(entry.uuid());
        view.clearPinnedOverflow();
        this.tabHeldOnEnter = false;
        this.openingChildArchive = true;
        ArchiveSounds.link();

        Player targetPlayer = entry.clientEntity() != null ? entry.clientEntity() : this.minecraft.player;
        RoleIntroScreenRegistry.Request req = new RoleIntroScreenRegistry.Request(
                this,
                targetPlayer,
                targetRole,
                targetModifier,
                false
        );
        if (!RoleIntroScreenRegistry.open(this.minecraft, req)) {
            this.minecraft.setScreen(new AppleRoleArchiveScreen(req));
        }
    }

    private void possessTargetAndClose(PassengerEntry entry) {
        if (this.minecraft == null || !entry.canPossess()) {
            return;
        }
        ClientPacketListener conn = this.minecraft.getConnection();
        if (conn != null) {
            conn.send(new ServerboundTeleportToEntityPacket(entry.uuid()));
            ArchiveSounds.apply();
        }
        view.invalidateRosterCache();
        beginCloseToGame();
    }

    private void toggleLightweightMode() {
        boolean next = !ClientVisualPreferences.isLightweightInventory();
        ClientVisualPreferences.setLightweightInventory(next);
        ArchiveSounds.toggle();
    }

    private void clearSearchText() {
        if (searchBox != null) {
            searchBox.setValue("");
            searchBox.setFocused(true);
            setFocused(searchBox);
        } else {
            onSearchChanged("");
        }
        ArchiveSounds.toggle();
    }

    private void unfocusSearchBox() {
        if (searchBox != null && searchBox.isFocused()) {
            searchBox.setFocused(false);
            if (getFocused() == searchBox) {
                setFocused(null);
            }
        }
    }

    @Override
    public void onClose() {
        beginCloseToGame();
    }

    private void beginCloseToGame() {
        if (closeDispatched) {
            return;
        }
        unfocusSearchBox();
        PassengerManifestController.notifyScreenClosingStarted();
        view.beginClosing(true);
        if (view.isCloseAnimationFinished(Util.getMillis())) {
            finishCloseToGame();
        }
    }

    private void finishCloseToGame() {
        if (closeDispatched) {
            return;
        }
        closeDispatched = true;
        PassengerManifestController.notifyInteractiveScreenClosedToGame();
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.minecraft.setScreen(null);
        }
    }

    private void forceImmediateExitToGame() {
        if (closeDispatched) {
            return;
        }
        closeDispatched = true;
        PassengerManifestController.reset();
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.minecraft.setScreen(null);
        }
    }

    @Override
    public void removed() {
        if (!openingChildArchive && !closeDispatched) {
            PassengerManifestController.notifyInteractiveScreenClosedToGame();
        }
        super.removed();
    }
}
