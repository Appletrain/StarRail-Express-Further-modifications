package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v2.RoleFactionDisplay;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.client.NoellesrolesClient;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.client.widget.BodymakerDeathReasonWidget;
import org.agmas.noellesroles.client.widget.ExecutionerPlayerWidget;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 对局背包左侧翼一体化「乘员随身身份与词条行李吊牌联单」（Crew Identity &amp; Baggage Tag Docket）。
 *
 * <p>仅在 {@code LimitedInventoryScreen} 处于对局运行态（非候车大厅、非淘汰休息区）时启用，
 * 用与 {@link ApplePassengerManifestView} 及 {@link AppleRoleArchiveScreen} 100% 同源的
 * 深蓝摩洛哥皮革窄票夹、{@link ArchiveMaterial} 棉浆/勃艮第红打孔车票与左穿线孔黄铜鸡眼扣词条吊牌，
 * 一体化取代上游割裂的左上/左下纯黑框 {@code InventoryIntroductionRenderer}；点击主职业或任意词条吊牌
 * 直接跳转至机密乘务卷宗对应详情页。</p>
 */
@Environment(EnvType.CLIENT)
public final class AppleInventoryCrewDocket {

    public static final int LEFT_MARGIN = 8;
    public static final int RIGHT_CLEARANCE = 6;
    public static final int MIN_EXPANDED_WIDTH = 104;
    public static final int MAX_EXPANDED_WIDTH = 166;

    private static final int PAD_X = 6;
    private static final int TOP_HEADER_H = 12;
    private static final int BOTTOM_PAD = 6;
    private static final int DESC_LINE_STEP = 8;
    private static final int MOD_HEADER_BLOCK_H = 14;
    private static final int WIDE_MOD_TAG_H = 26;
    private static final int WIDE_MOD_TAG_GAP = 4;
    private static final int COMPACT_MOD_TAG_H = 15;
    private static final int COMPACT_MOD_TAG_GAP = 3;

    /**
     * 纯函数求解出的背包左侧翼联单安全几何契约（不依赖 Minecraft 运行时，支持多分辨率与多 GUI Scale 无头单测）。
     */
    public record DocketGeometry(
            boolean visible,
            boolean pullOutDrawerMode,
            int docketX,
            int docketY,
            int docketW,
            int docketH,
            int drawerTabX,
            int drawerTabY,
            int drawerTabW,
            int drawerTabH,
            int innerX,
            int innerW,
            boolean hasRoleSection,
            int roleTicketY,
            int roleTicketH,
            int roleBriefingY,
            int roleBriefingH,
            int roleDescLinesCapacity,
            boolean hasModifiersSection,
            boolean wideDetailedModifierTags,
            int modifiersHeaderY,
            int modifiersViewportY,
            int modifiersViewportH,
            int modifiersContentH,
            int modifierTagH,
            int modifierTagGap
    ) {
        public static final DocketGeometry EMPTY = new DocketGeometry(
                false, false, 0, 0, 0, 0,
                0, 0, 0, 0,
                0, 0,
                false, 0, 0, 0, 0, 0,
                false, false, 0, 0, 0, 0, 0, 0
        );

        public int maxModifierScroll() {
            return Math.max(0, modifiersContentH - modifiersViewportH);
        }
    }

    /**
     * 纯函数求解背包左侧翼安全净空几何：
     * <ul>
     *   <li>{@code availLeftW = min(hotbarLeft, shopLeft, roleSelectorMinX) - 14}；</li>
     *   <li>当 {@code availLeftW >= 104} 时走常规常驻展开态，严格位于中央全部控件左缘至少 {@code 6px} 以左；</li>
     *   <li>当 {@code availLeftW < 104}（如极窄窗口或 GUI Scale 4 宽排选人头像）时自动切换为左缘 {@code <= 22px}
     *       黄铜火漆书签抽拉式窄票签，静止态锚定在左上净空带（严格位于快捷栏上方且位于商店左缘以左），悬停左缘热区阻尼滑出完整联单。</li>
     * </ul>
     */
    public static DocketGeometry solveDocketBounds(
            int screenW,
            int screenH,
            int hotbarLeft,
            int hotbarTop,
            int shopLeft,
            int roleSelectorMinX,
            boolean hasPrimaryRole,
            int roleDescLineCount,
            int modifierCount
    ) {
        int cleanMods = Math.max(0, modifierCount);
        if ((!hasPrimaryRole && cleanMods == 0) || screenW <= 60 || screenH <= 60) {
            return DocketGeometry.EMPTY;
        }

        int effHotbarLeft = hotbarLeft > 0 ? hotbarLeft : Math.max(0, (screenW - 176) / 2);
        int effHotbarTop = hotbarTop > 0 ? hotbarTop : Math.max(0, (screenH - TicketShopLayout.HOTBAR_HEIGHT) / 2);
        int effShopLeft = shopLeft > 0 ? shopLeft : Integer.MAX_VALUE;
        int effRoleMinX = roleSelectorMinX > 0 ? roleSelectorMinX : Integer.MAX_VALUE;

        int centerOccupiedLeft = Math.min(effHotbarLeft, Math.min(effShopLeft, effRoleMinX));
        int availLeftW = centerOccupiedLeft - (LEFT_MARGIN + RIGHT_CLEARANCE);
        boolean pullOutDrawer = availLeftW < MIN_EXPANDED_WIDTH;

        int docketW = pullOutDrawer
                ? Mth.clamp(screenW - 24, 108, 156)
                : Mth.clamp(availLeftW, MIN_EXPANDED_WIDTH, MAX_EXPANDED_WIDTH);
        int maxDocketH = Math.max(68, screenH - (pullOutDrawer ? 16 : 20));
        int innerW = Math.max(76, docketW - PAD_X * 2);

        int roleTicketH = hasPrimaryRole ? (docketW >= 126 ? 28 : 26) : 0;
        int wantedDescLines = hasPrimaryRole ? Mth.clamp(roleDescLineCount, 1, 5) : 0;
        boolean hasModifiers = cleanMods > 0;

        boolean wideTags = false;
        int modTagH = 0;
        int modTagGap = 0;
        int modContentH = 0;
        int modViewportH = 0;
        int descLinesCap = wantedDescLines;

        int fixedChromeH = TOP_HEADER_H + BOTTOM_PAD
                + (hasPrimaryRole ? (roleTicketH + 1 + 16) : 0)
                + (hasModifiers ? MOD_HEADER_BLOCK_H : 0);

        if (hasModifiers) {
            int wideContentH = cleanMods * WIDE_MOD_TAG_H + (cleanMods - 1) * WIDE_MOD_TAG_GAP;
            int minDescForWide = hasPrimaryRole ? Math.min(wantedDescLines, 2) : 0;
            if (cleanMods <= 2 && fixedChromeH + minDescForWide * DESC_LINE_STEP + wideContentH <= maxDocketH) {
                wideTags = true;
                modTagH = WIDE_MOD_TAG_H;
                modTagGap = WIDE_MOD_TAG_GAP;
                modContentH = wideContentH;
                modViewportH = wideContentH;
                if (hasPrimaryRole) {
                    int remForDesc = maxDocketH - fixedChromeH - modViewportH;
                    descLinesCap = Mth.clamp(remForDesc / DESC_LINE_STEP, 1, wantedDescLines);
                }
            } else {
                wideTags = false;
                modTagH = COMPACT_MOD_TAG_H;
                modTagGap = COMPACT_MOD_TAG_GAP;
                modContentH = cleanMods * COMPACT_MOD_TAG_H + (cleanMods - 1) * COMPACT_MOD_TAG_GAP;
                int minModViewport = Math.min(modContentH,
                        maxDocketH >= 136 ? (2 * COMPACT_MOD_TAG_H + COMPACT_MOD_TAG_GAP) : COMPACT_MOD_TAG_H);
                if (hasPrimaryRole) {
                    int remForDesc = Math.max(DESC_LINE_STEP, maxDocketH - fixedChromeH - minModViewport);
                    descLinesCap = Mth.clamp(remForDesc / DESC_LINE_STEP, 1, Math.min(wantedDescLines, 4));
                }
                int remForMods = Math.max(COMPACT_MOD_TAG_H,
                        maxDocketH - fixedChromeH - descLinesCap * DESC_LINE_STEP);
                modViewportH = Math.min(modContentH, remForMods);
            }
        } else if (hasPrimaryRole) {
            int remForDesc = Math.max(DESC_LINE_STEP, maxDocketH - fixedChromeH);
            descLinesCap = Mth.clamp(remForDesc / DESC_LINE_STEP, 1, wantedDescLines);
        }

        int roleBriefingH = hasPrimaryRole ? (7 + descLinesCap * DESC_LINE_STEP + 9) : 0;
        int roleSectionH = hasPrimaryRole ? (roleTicketH + 1 + roleBriefingH) : 0;
        int rawDocketH = TOP_HEADER_H + roleSectionH
                + (hasModifiers ? (MOD_HEADER_BLOCK_H + modViewportH) : 0)
                + BOTTOM_PAD;
        int docketH = Math.min(maxDocketH, rawDocketH);
        if (hasModifiers && rawDocketH > maxDocketH) {
            modViewportH = Math.max(COMPACT_MOD_TAG_H, modViewportH - (rawDocketH - maxDocketH));
        }

        int docketX = pullOutDrawer ? 6 : LEFT_MARGIN;
        int docketY = pullOutDrawer
                ? Mth.clamp((screenH - docketH) / 2, 8, Math.max(8, screenH - docketH - 8))
                : Mth.clamp((screenH - docketH) / 2 - 4, 10, Math.max(10, screenH - docketH - 10));

        int drawerTabX = 0;
        int drawerTabY = 0;
        int drawerTabW = 0;
        int drawerTabH = 0;
        if (pullOutDrawer) {
            int availAboveHotbar = effHotbarTop - 10;
            if (availAboveHotbar >= 20) {
                int safeRight = effShopLeft < Integer.MAX_VALUE ? (effShopLeft - 2) : 22;
                drawerTabW = Mth.clamp(safeRight, 10, 22);
                drawerTabH = Mth.clamp(availAboveHotbar, 20, 38);
                drawerTabY = 8;
            } else {
                int safeRight = Math.min(effHotbarLeft, effShopLeft) - 2;
                drawerTabW = Mth.clamp(safeRight, 10, 22);
                drawerTabH = Mth.clamp(screenH / 4, 18, 34);
                drawerTabY = Math.max(4, effHotbarTop - drawerTabH - 2);
            }
        }

        int innerX = docketX + PAD_X;
        int cursorY = docketY + TOP_HEADER_H;
        int roleTicketY = hasPrimaryRole ? cursorY : 0;
        int roleBriefingY = hasPrimaryRole ? (roleTicketY + roleTicketH + 1) : 0;
        if (hasPrimaryRole) {
            cursorY += roleSectionH;
        }
        int modHeaderY = hasModifiers ? cursorY : 0;
        int modViewportY = hasModifiers ? (cursorY + MOD_HEADER_BLOCK_H) : 0;

        return new DocketGeometry(
                true,
                pullOutDrawer,
                docketX,
                docketY,
                docketW,
                docketH,
                drawerTabX,
                drawerTabY,
                drawerTabW,
                drawerTabH,
                innerX,
                innerW,
                hasPrimaryRole,
                roleTicketY,
                roleTicketH,
                roleBriefingY,
                roleBriefingH,
                descLinesCap,
                hasModifiers,
                wideTags,
                modHeaderY,
                modViewportY,
                modViewportH,
                modContentH,
                modTagH,
                modTagGap
        );
    }

    private record TagHitRect(int x, int y, int w, int h, SREModifier modifier) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private boolean active;
    private @Nullable SRERole currentRole;
    private @Nullable RoleFactionDisplay currentFaction;
    private final List<SREModifier> currentModifiers = new ArrayList<>();
    private List<FormattedCharSequence> wrappedRoleDesc = List.of();
    private boolean roleDescTruncated;

    private DocketGeometry geometry = DocketGeometry.EMPTY;
    private final List<TagHitRect> liveTagRects = new ArrayList<>();
    private final Map<String, Float> tagHoverMap = new HashMap<>();

    private float roleHover;
    private float drawerSlide;
    private boolean drawerPinned;
    private float modScroll;
    private float targetModScroll;
    private long lastFrameMs = -1L;
    private boolean trayBlockingPointer;

    private @Nullable List<Component> pendingTooltipLines;
    private int pendingTooltipAccent = DecoArt.BRASS_BRIGHT;

    public void setInactive() {
        this.active = false;
        this.geometry = DocketGeometry.EMPTY;
        this.liveTagRects.clear();
        this.pendingTooltipLines = null;
        this.drawerPinned = false;
        this.drawerSlide = 0.0f;
    }

    public void onRemoved() {
        setInactive();
        this.roleHover = 0.0f;
        this.tagHoverMap.clear();
        this.modScroll = 0.0f;
        this.targetModScroll = 0.0f;
        this.lastFrameMs = -1L;
    }

    public void prepareFrame(
            LimitedInventoryScreen screen,
            int hotbarLeft,
            int hotbarTop,
            @Nullable TicketShopLayout shopLayout,
            List<? extends Button> shopWidgets,
            Collection<? extends Button> directRoleWidgets,
            boolean trayBlockingPointer
    ) {
        this.trayBlockingPointer = trayBlockingPointer;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || SREClient.gameComponent == null || !SREClient.gameComponent.isRunning()) {
            setInactive();
            return;
        }

        SRERole rawRole = SREClient.gameComponent.getRole(player);
        this.currentRole = rawRole != null ? SreRoleResolver.resolveOrOriginal(rawRole) : null;
        this.currentFaction = this.currentRole != null ? RoleFactionDisplay.classify(this.currentRole) : null;

        this.currentModifiers.clear();
        if (player.level() != null) {
            WorldModifierComponent modComp = SREClient.modifierComponent != null
                    ? SREClient.modifierComponent
                    : WorldModifierComponent.KEY.getNullable(player.level());
            if (modComp != null) {
                List<SREModifier> displayable = modComp.getDisplayableModifiers(player);
                if (displayable != null) {
                    for (SREModifier mod : displayable) {
                        if (mod != null && !WorldModifierComponent.isHiddenModifier(mod)) {
                            this.currentModifiers.add(mod);
                        }
                    }
                }
            }
        }

        if (this.currentRole == null && this.currentModifiers.isEmpty()) {
            setInactive();
            return;
        }

        int shopLeft = resolveShopLeft(shopLayout, shopWidgets);
        int roleSelectorMinX = resolveRoleSelectorMinX(screen, shopWidgets, directRoleWidgets);

        DocketGeometry prelim = solveDocketBounds(
                screen.width, screen.height,
                hotbarLeft, hotbarTop, shopLeft, roleSelectorMinX,
                this.currentRole != null, 3, this.currentModifiers.size());
        if (!prelim.visible()) {
            setInactive();
            return;
        }

        Font font = mc.font;
        List<FormattedCharSequence> fullLines = List.of();
        if (this.currentRole != null) {
            Component simpleDesc = RoleUtils.getRoleSimpleDescription(this.currentRole);
            if (simpleDesc != null && !simpleDesc.getString().isBlank()) {
                float descSc = TicketArt.crisp(0.75f);
                int wrapW = Math.max(54, Math.round((prelim.innerW() - 10.0f) / descSc));
                fullLines = font.split(simpleDesc, wrapW);
            }
        }
        int wantedDescLines = Math.max(1, Math.min(5, fullLines.size()));

        this.geometry = solveDocketBounds(
                screen.width, screen.height,
                hotbarLeft, hotbarTop, shopLeft, roleSelectorMinX,
                this.currentRole != null, wantedDescLines, this.currentModifiers.size());
        this.active = this.geometry.visible();
        if (!this.active) {
            return;
        }

        if (fullLines.size() > this.geometry.roleDescLinesCapacity()) {
            this.wrappedRoleDesc = fullLines.subList(0, this.geometry.roleDescLinesCapacity());
            this.roleDescTruncated = true;
        } else {
            this.wrappedRoleDesc = fullLines;
            this.roleDescTruncated = false;
        }

        int maxScroll = this.geometry.maxModifierScroll();
        this.targetModScroll = Mth.clamp(this.targetModScroll, 0.0f, maxScroll);
        this.modScroll = Mth.clamp(this.modScroll, 0.0f, maxScroll);
    }

    private static int resolveShopLeft(@Nullable TicketShopLayout shopLayout, List<? extends Button> shopWidgets) {
        if (shopLayout != null && shopLayout.count() > 0) {
            return shopLayout.left();
        }
        int minX = Integer.MAX_VALUE;
        if (shopWidgets != null) {
            for (Button w : shopWidgets) {
                if (w != null && w.visible && w.getWidth() > 0 && w.getHeight() > 0) {
                    minX = Math.min(minX, w.getX() - 8);
                }
            }
        }
        return minX;
    }

    private static int resolveRoleSelectorMinX(
            LimitedInventoryScreen screen,
            List<? extends Button> shopWidgets,
            Collection<? extends Button> directRoleWidgets
    ) {
        int minX = InventoryShopLayoutAccess.minTrackedWidgetLeft(screen, Integer.MAX_VALUE);
        if (minX < Integer.MAX_VALUE) {
            minX -= 4;
        }
        if (directRoleWidgets != null) {
            for (Button w : directRoleWidgets) {
                if (w != null && w.visible && w.getWidth() > 0) {
                    minX = Math.min(minX, w.getX() - 8);
                }
            }
        }
        for (var child : screen.children()) {
            if (!(child instanceof AbstractWidget w) || !w.visible || w.getWidth() <= 0 || w.getHeight() <= 0) {
                continue;
            }
            if (shopWidgets != null && shopWidgets.contains(w)) {
                continue;
            }
            if (w instanceof ExecutionerPlayerWidget || w instanceof BodymakerDeathReasonWidget) {
                minX = Math.min(minX, w.getX() - 8);
                continue;
            }
            int centerX = w.getX() + w.getWidth() / 2;
            if (centerX >= screen.width / 4 && w.getX() < (screen.width - 176) / 2) {
                minX = Math.min(minX, w.getX() - 4);
            }
        }
        return minX;
    }

    public boolean isPullOutDrawerMode() {
        return active && geometry.pullOutDrawerMode();
    }

    public boolean isBlockingUnderlyingPointer(double mouseX, double mouseY) {
        if (!active || !geometry.pullOutDrawerMode()) {
            return false;
        }
        if (inRect(mouseX, mouseY, geometry.drawerTabX(), geometry.drawerTabY(), geometry.drawerTabW(), geometry.drawerTabH())) {
            return true;
        }
        if (drawerSlide > 0.15f) {
            int curX = currentAnimatedDocketX();
            return inRect(mouseX, mouseY, curX, geometry.docketY(), geometry.docketW(), geometry.docketH());
        }
        return false;
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        if (!active) {
            return false;
        }
        if (geometry.pullOutDrawerMode()) {
            if (inRect(mouseX, mouseY, geometry.drawerTabX(), geometry.drawerTabY(),
                    geometry.drawerTabW(), geometry.drawerTabH())) {
                return true;
            }
            if (drawerSlide > 0.08f) {
                int curX = currentAnimatedDocketX();
                return inRect(mouseX, mouseY, curX, geometry.docketY(), geometry.docketW(), geometry.docketH());
            }
            return false;
        }
        return inRect(mouseX, mouseY, geometry.docketX(), geometry.docketY(), geometry.docketW(), geometry.docketH());
    }

    public void renderBackgroundLayer(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!active || geometry.pullOutDrawerMode()) {
            return;
        }
        stepAndRenderDocket(g, mouseX, mouseY, false);
    }

    public void renderOverlayLayer(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int sw = g.guiWidth();
        int sh = g.guiHeight();
        if (geometry.pullOutDrawerMode()) {
            stepAndRenderDocket(g, mouseX, mouseY, true);
        }
        if (!trayBlockingPointer && pendingTooltipLines != null && !pendingTooltipLines.isEmpty()) {
            renderCottonTooltip(g, mc.font, sw, sh, mouseX, mouseY, pendingTooltipLines, pendingTooltipAccent);
        }
    }

    private int currentAnimatedDocketX() {
        if (!geometry.pullOutDrawerMode()) {
            return geometry.docketX();
        }
        int hiddenX = -geometry.docketW() - 4;
        return Math.round(Mth.lerp(drawerSlide, hiddenX, geometry.docketX()));
    }

    private void stepAndRenderDocket(GuiGraphics g, int mouseX, int mouseY, boolean overlayPass) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int sw = g.guiWidth();
        int sh = g.guiHeight();
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        boolean anim = !lightweight && mc.options.screenEffectScale().get() > 0.01;

        long now = Util.getMillis();
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        lastFrameMs = now;

        pendingTooltipLines = null;
        liveTagRects.clear();

        if (geometry.pullOutDrawerMode()) {
            boolean overTab = !trayBlockingPointer && inRect(mouseX, mouseY,
                    geometry.drawerTabX(), geometry.drawerTabY(),
                    geometry.drawerTabW() + 4, geometry.drawerTabH());
            int curX = currentAnimatedDocketX();
            boolean overOpenPanel = !trayBlockingPointer && drawerSlide > 0.12f
                    && inRect(mouseX, mouseY, 0, geometry.docketY() - 6,
                    curX + geometry.docketW() + 10, geometry.docketH() + 12);
            if (!overTab && !overOpenPanel && drawerPinned && mouseX > geometry.docketX() + geometry.docketW() + 24) {
                drawerPinned = false;
            }
            float targetSlide = (drawerPinned || overTab || overOpenPanel) ? 1.0f : 0.0f;
            drawerSlide = anim ? DecoArt.approach(drawerSlide, targetSlide, dt, 18.0f) : targetSlide;

            renderDrawerBookmarkEar(g, font, 1.0f - drawerSlide * 0.85f, overTab);
            if (drawerSlide <= 0.01f) {
                RenderSystem.enableDepthTest();
                return;
            }
        } else {
            drawerSlide = 1.0f;
            drawerPinned = false;
        }

        this.modScroll = anim
                ? DecoArt.approach(this.modScroll, this.targetModScroll, dt, 18.0f)
                : this.targetModScroll;

        int dx = currentAnimatedDocketX();
        int dy = geometry.docketY();
        int dw = geometry.docketW();
        int dh = geometry.docketH();
        int ix = dx + PAD_X;
        int iw = geometry.innerW();

        boolean canUseArchiveShader = !lightweight && TicketShaders.archiveMaterial() != null;
        if (canUseArchiveShader) {
            ArchiveMaterial.beginFrame(sw, sh, false);
            ArchiveMaterial.updateLampState(
                    dx + dw * 0.35f, dy + 16.0f,
                    1.0f, 1.0f,
                    0.82f, 0.57f,
                    12.0f, 61.0f,
                    0.0f, 0.0f);
        }

        g.pose().pushPose();
        if (overlayPass) {
            g.pose().translate(0.0f, 0.0f, 240.0f);
        }
        try {
            renderLeatherFolderFrame(g, font, dx, dy, dw, dh, canUseArchiveShader);

            int effMx = trayBlockingPointer ? -10000 : mouseX;
            int effMy = trayBlockingPointer ? -10000 : mouseY;

            if (geometry.hasRoleSection() && currentRole != null) {
                renderPrimaryRoleSection(g, font, currentRole, ix, iw, effMx, effMy, dt, anim, canUseArchiveShader);
            }

            if (geometry.hasModifiersSection() && !currentModifiers.isEmpty()) {
                renderModifiersSection(g, font, ix, iw, dx, dw, effMx, effMy, dt, anim);
            }
        } finally {
            g.pose().popPose();
            RenderSystem.enableDepthTest();
        }
    }

    private void renderDrawerBookmarkEar(GuiGraphics g, Font font, float alpha, boolean hovered) {
        if (alpha <= 0.02f || geometry.drawerTabW() <= 0) {
            return;
        }
        int tx = geometry.drawerTabX();
        int ty = geometry.drawerTabY();
        int tw = geometry.drawerTabW();
        int th = geometry.drawerTabH();
        int wax = currentRole != null
                ? RoleArchiveCatalog.waxColorOnPaper(currentRole)
                : (!currentModifiers.isEmpty() ? RoleArchiveCatalog.waxColorOnPaper(currentModifiers.getFirst()) : DecoArt.BRASS_MID);

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 236.0f);
        try {
            GuiGeo geo = GuiGeo.begin(g);
            geo.rect(tx, ty + 2.0f, tx + tw + 1.5f, ty + th + 2.0f, DecoArt.a(0xFF040302, 0.48f * alpha));
            DecoArt.softChamferBox(geo, tx - 2.0f, ty, tw + 2.0f, th, 2.5f,
                    DecoArt.a(hovered ? 0xFF1E2F4C : DecoArt.LEDGER_BASE, 0.96f * alpha),
                    DecoArt.a(DecoArt.LEDGER_DEEP, 0.98f * alpha),
                    DecoArt.a(hovered ? DecoArt.BRASS_HI : DecoArt.BRASS_MID, 0.92f * alpha), alpha);
            geo.rect(tx + tw - 2.4f, ty + 3.0f, tx + tw - 1.0f, ty + th - 3.0f,
                    DecoArt.a(wax, 0.92f * alpha));
            geo.end();

            float cx = tx + (tw - 2.0f) * 0.5f;
            if (currentRole != null) {
                ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(currentRole);
                if (sp != null) {
                    DecoArt.factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(currentRole),
                            cx, ty + Math.min(12.0f, th * 0.38f), Math.min(10.5f, th - 8.0f), alpha);
                }
            }
            if (th >= 28) {
                float arrowSc = TicketArt.crisp(0.68f);
                DecoArt.scaled(g, font, Component.literal("\u00BB"),
                        cx - 2.0f, ty + th - 10.0f, arrowSc,
                        DecoArt.a(hovered ? DecoArt.BRASS_HI : DecoArt.INK_SOFT, alpha), false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static void renderLeatherFolderFrame(GuiGraphics g, Font font,
                                                 int x, int y, int w, int h,
                                                 boolean useArchiveShader) {
        GuiGeo shadowGeo = GuiGeo.begin(g);
        float[] shPoly = RailArt.chamfer(x + 2.0f, y + 2.5f, w + 1.5f, h + 2.0f, 3.8f);
        shadowGeo.convexV(shPoly, y + 2.5f, y + h + 4.5f, 0x52040302, 0x6E020100);
        if (!useArchiveShader) {
            DecoArt.softChamferBox(shadowGeo, x, y, w, h, 3.2f,
                    0xF4131F35, 0xF80A1120, DecoArt.BRASS_MID, 1.0f);
        }
        shadowGeo.end();

        if (useArchiveShader) {
            ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_BOARD, x, y, w, h, 0.82f, 0.0f, 0.97f);
        }

        GuiGeo trimGeo = GuiGeo.begin(g);
        if (useArchiveShader) {
            trimGeo.outline(RailArt.chamfer(x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, 3.0f),
                    0.65f, DecoArt.a(DecoArt.BRASS_MID, 0.78f));
        }
        int stitchCol = DecoArt.a(DecoArt.LEDGER_STITCH, 0.36f);
        float sx0 = x + 2.6f;
        float sy0 = y + 2.6f;
        float sx1 = x + w - 2.6f;
        float sy1 = y + h - 2.6f;
        for (float px = sx0 + 3.0f; px < sx1 - 3.0f; px += 4.2f) {
            trimGeo.rect(px, sy0, Math.min(sx1 - 3.0f, px + 2.2f), sy0 + 0.6f, stitchCol);
            trimGeo.rect(px, sy1 - 0.6f, Math.min(sx1 - 3.0f, px + 2.2f), sy1, stitchCol);
        }
        for (float py = sy0 + 3.0f; py < sy1 - 3.0f; py += 4.2f) {
            trimGeo.rect(sx0, py, sx0 + 0.6f, Math.min(sy1 - 3.0f, py + 2.2f), stitchCol);
            trimGeo.rect(sx1 - 0.6f, py, sx1, Math.min(sy1 - 3.0f, py + 2.2f), stitchCol);
        }

        float clipW = Mth.clamp(w * 0.34f, 36.0f, 52.0f);
        float clipH = 5.0f;
        float clipX = x + (w - clipW) * 0.5f;
        float clipY = y - 1.5f;
        DecoArt.softChamferBox(trimGeo, clipX, clipY, clipW, clipH, 1.4f,
                DecoArt.BRASS_HI, DecoArt.BRASS_DARK, DecoArt.BRASS_SHADOW, 1.0f);
        trimGeo.diamond(x + w * 0.5f, clipY + clipH * 0.5f, 1.3f, 1.3f, DecoArt.INK_BRIGHT);
        trimGeo.end();

        Component eyebrow = Component.translatable("inventory.habitrain_core.crew_docket.eyebrow");
        float ebSc = TicketArt.crisp(0.58f);
        DecoArt.scaled(g, font, TicketArt.fit(font, eyebrow, (w - 14.0f) / ebSc),
                x + PAD_X + 1.0f, y + 4.4f, ebSc,
                DecoArt.a(DecoArt.INK_MUTED, 0.88f), false);
    }

    private void renderPrimaryRoleSection(
            GuiGraphics g,
            Font font,
            SRERole role,
            int ix,
            int iw,
            int mx,
            int my,
            float dt,
            boolean anim,
            boolean useArchiveShader
    ) {
        int ty = geometry.roleTicketY();
        int th = geometry.roleTicketH();
        int by = geometry.roleBriefingY();
        int bh = geometry.roleBriefingH();
        int totalRoleH = (by + bh) - ty;

        boolean overRole = inRect(mx, my, ix, ty, iw, totalRoleH);
        this.roleHover = anim
                ? DecoArt.approach(this.roleHover, overRole ? 1.0f : 0.0f, dt, 20.0f)
                : (overRole ? 1.0f : 0.0f);
        float rHv = this.roleHover;

        boolean burgundy = RoleArchiveCatalog.isPullmanBurgundyTicket(role);
        int wax = RoleArchiveCatalog.waxColorOnPaper(role);

        if (useArchiveShader) {
            ArchiveMaterial mat = burgundy
                    ? ArchiveMaterial.TICKET_BURGUNDY
                    : (rHv > 0.55f ? ArchiveMaterial.TICKET_GOLD_SELECTED : ArchiveMaterial.TICKET_IVORY_A);
            int variant = (Math.abs(RoleArchiveCatalog.entrySeed(role)) & 0x7FFC) | 2;
            ArchiveMaterial.litVariant(g, mat, variant,
                    ix - 1.0f, ty - 0.8f, iw + 2.0f, th + 1.6f,
                    0.82f, 0.14f + rHv * 0.32f, 1.0f);
        } else {
            int topCol = burgundy
                    ? DecoArt.mix(DecoArt.BURGUNDY_TOP, 0xFF8C3940, rHv)
                    : DecoArt.mix(DecoArt.PAPER_CARD_TOP, DecoArt.GOLD_TICKET_TOP, rHv);
            int botCol = burgundy
                    ? DecoArt.mix(DecoArt.BURGUNDY_BOT, 0xFF63242A, rHv)
                    : DecoArt.mix(DecoArt.PAPER_CARD_BOT, DecoArt.GOLD_TICKET_BOT, rHv);
            int rimCol = burgundy
                    ? DecoArt.mix(DecoArt.BURGUNDY_TRIM, DecoArt.BRASS_HI, rHv)
                    : DecoArt.mix(wax, DecoArt.BRASS_HI, rHv * 0.65f);
            GuiGeo tg = GuiGeo.begin(g);
            DecoArt.softChamferBox(tg, ix, ty, iw, th, 2.2f, topCol, botCol, rimCol, 1.0f);
            tg.end();
        }

        GuiGeo barGeo = GuiGeo.begin(g);
        barGeo.rect(ix + 1.4f, ty + 3.0f, ix + 2.9f, ty + th - 3.0f,
                DecoArt.a(burgundy ? DecoArt.BRASS_HI : wax, 0.94f));
        barGeo.end();

        float stubSplitX = useArchiveShader ? (ix + iw * DecoArt.TICKET_STUB_FRACTION) : (ix + iw - 14.0f);
        float iconX = ix + 5.2f;
        float midY = ty + th * 0.5f;

        ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(role);
        if (sp != null) {
            DecoArt.factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(role),
                    iconX + 3.8f, midY, 10.5f, 1.0f);
            iconX += 9.4f;
        }
        ItemStack sig = RoleArchiveCatalog.signatureItemFor(role);
        if (!sig.isEmpty() && iw >= 112) {
            float itemSc = 0.68f;
            g.pose().pushPose();
            try {
                g.pose().translate(iconX, midY - 8.0f * itemSc, 0.0f);
                g.pose().scale(itemSc, itemSc, 1.0f);
                g.renderItem(sig, 0, 0);
            } finally {
                g.pose().popPose();
            }
            iconX += 16.0f * itemSc + 2.4f;
        } else {
            iconX += 1.5f;
        }

        boolean onGoldSelected = useArchiveShader && !burgundy && rHv > 0.55f;
        int titleInk = (burgundy && !onGoldSelected) ? DecoArt.BURGUNDY_INK : DecoArt.PAPER_INK_TITLE;
        int subInk = (burgundy && !onGoldSelected) ? DecoArt.BURGUNDY_SUB : DecoArt.PAPER_INK_SEPIA;

        float textAvailW = Math.max(24.0f, (stubSplitX - 2.5f) - iconX);
        Component roleName = Component.literal(RoleUtils.getRoleName(role).getString()).withStyle(ChatFormatting.BOLD);
        float nameSc = TicketArt.crisp(iw < 116 ? 0.74f : 0.82f);
        DecoArt.scaled(g, font, TicketArt.fit(font, roleName, textAvailW / nameSc),
                iconX, ty + 4.2f, nameSc, titleInk, false);

        Component factionComp = currentFaction != null
                ? Component.translatable(currentFaction.translationKey())
                : Component.literal(RoleArchiveCatalog.factionLabel(role).getString());
        float subSc = TicketArt.crisp(0.64f);
        DecoArt.scaled(g, font, TicketArt.fit(font, factionComp, textAvailW / subSc),
                iconX, ty + th - 10.2f, subSc, DecoArt.a(subInk, 0.92f), false);

        float stubCx = (stubSplitX + (ix + iw - 2.0f)) * 0.5f;
        if (useArchiveShader && iw >= 116) {
            String serial = RoleArchiveCatalog.serialCode(RoleArchiveCatalog.safeIdentifierString(role));
            float serSc = 0.52f;
            Component serComp = DecoArt.oswald(serial);
            float serW = font.width(serComp) * serSc;
            DecoArt.scaled(g, font, serComp,
                    stubCx - serW * 0.5f, ty + 4.0f, serSc,
                    DecoArt.a(subInk, 0.82f * (1.0f - rHv * 0.5f)), false);
        }
        float arrowSc = TicketArt.crisp(0.74f);
        float arrowX = useArchiveShader
                ? (stubCx - 2.5f + rHv * 0.8f)
                : (ix + iw - 9.5f + rHv * 1.0f);
        float arrowY = useArchiveShader ? (ty + th - 10.5f) : (midY - 3.2f);
        DecoArt.scaled(g, font, Component.literal("\u2197"),
                arrowX, arrowY, arrowSc,
                DecoArt.a(burgundy ? DecoArt.BRASS_HI : DecoArt.mix(wax, DecoArt.BRASS_DARK, 0.35f),
                        0.55f + 0.45f * rHv), false);

        GuiGeo slipGeo = GuiGeo.begin(g);
        int slipTop = DecoArt.mix(DecoArt.PAPER_TOP, 0xFFFFF7E6, rHv * 0.65f);
        int slipBot = DecoArt.mix(DecoArt.PAPER_BOT, 0xFFEFE0BE, rHv * 0.65f);
        int slipRim = DecoArt.mix(DecoArt.PAPER_RULE, burgundy ? DecoArt.BRASS_BRIGHT : wax, 0.25f + 0.55f * rHv);
        DecoArt.softChamferBox(slipGeo, ix + 1.0f, by, iw - 2.0f, bh, 2.2f,
                DecoArt.a(slipTop, 0.96f),
                DecoArt.a(slipBot, 0.97f),
                DecoArt.a(slipRim, 0.82f), 1.0f);
        slipGeo.rect(ix + 2.0f, by + 2.2f, ix + 3.3f, by + bh - 2.2f, DecoArt.a(wax, 0.85f));
        int perfCol = DecoArt.a(DecoArt.PAPER_RULE, 0.45f);
        for (float px = ix + 5.0f; px < ix + iw - 5.0f; px += 3.6f) {
            slipGeo.rect(px, by + 1.2f, Math.min(ix + iw - 5.0f, px + 1.8f), by + 1.8f, perfCol);
        }
        slipGeo.end();

        float descSc = TicketArt.crisp(0.75f);
        float lineY = by + 4.0f;
        for (int i = 0; i < wrappedRoleDesc.size(); i++) {
            g.pose().pushPose();
            try {
                g.pose().translate(ix + 5.5f, lineY, 0.0f);
                g.pose().scale(descSc, descSc, 1.0f);
                g.drawString(font, wrappedRoleDesc.get(i), 0, 0, DecoArt.PAPER_INK_BODY, false);
            } finally {
                g.pose().popPose();
            }
            lineY += DESC_LINE_STEP;
        }
        if (roleDescTruncated && !wrappedRoleDesc.isEmpty()) {
            DecoArt.scaled(g, font, Component.literal("\u2026"),
                    ix + iw - 10.0f, lineY - DESC_LINE_STEP, descSc, DecoArt.PAPER_INK_MUTED, false);
        }

        Component keyComp = Component.keybind("key." + org.agmas.noellesroles.Noellesroles.MOD_ID + ".role_intro");
        Component jumpHint = Component.translatable("inventory.habitrain_core.crew_docket.archive_hint", keyComp);
        float hintSc = TicketArt.crisp(0.62f);
        Component fittedHint = TicketArt.fit(font, jumpHint, (iw - 12.0f) / hintSc);
        float hintW = font.width(fittedHint) * hintSc;
        int hintCol = overRole ? wax : DecoArt.PAPER_INK_MUTED;
        DecoArt.scaled(g, font, fittedHint,
                ix + iw - 4.5f - hintW, by + bh - 7.8f, hintSc, hintCol, false);

        if (overRole) {
            pendingTooltipLines = buildRoleTooltip(role, currentFaction);
            pendingTooltipAccent = wax;
        }
    }

    private void renderModifiersSection(
            GuiGraphics g,
            Font font,
            int ix,
            int iw,
            int docketX,
            int docketW,
            int mx,
            int my,
            float dt,
            boolean anim
    ) {
        int hy = geometry.modifiersHeaderY();
        int vy = geometry.modifiersViewportY();
        int vh = geometry.modifiersViewportH();
        int tagH = geometry.modifierTagH();
        int gap = geometry.modifierTagGap();

        GuiGeo rg = GuiGeo.begin(g);
        DecoArt.softOrnateRule(rg, ix + 1.0f, ix + iw - 1.0f, hy + 2.8f,
                DecoArt.BRASS_MID, DecoArt.BRASS_HI, 0.72f, true);
        rg.end();

        Component modHdr = Component.translatable("inventory.habitrain_core.crew_docket.modifiers_header",
                currentModifiers.size());
        float mhSc = TicketArt.crisp(0.60f);
        DecoArt.scaled(g, font, TicketArt.fit(font, modHdr, (iw - 8.0f) / mhSc),
                ix + 1.5f, hy + 5.8f, mhSc, DecoArt.a(DecoArt.INK_SOFT, 0.90f), false);

        boolean needsScroll = geometry.maxModifierScroll() > 0;
        int tagW = needsScroll ? (iw - 4) : iw;

        g.enableScissor(docketX + 2, vy - 2, docketX + docketW - 2, vy + vh + 2);
        try {
            for (int i = 0; i < currentModifiers.size(); i++) {
                SREModifier mod = currentModifiers.get(i);
                int tagY = Math.round(vy + i * (tagH + gap) - modScroll);
                if (tagY + tagH < vy - 2 || tagY > vy + vh + 2) {
                    continue;
                }
                int clipTop = Math.max(vy, tagY);
                int clipBot = Math.min(vy + vh, tagY + tagH);
                if (clipBot > clipTop) {
                    liveTagRects.add(new TagHitRect(ix, clipTop, tagW, clipBot - clipTop, mod));
                }

                String hvKey = RoleArchiveCatalog.safeIdentifierString(mod) + "#" + i;
                boolean over = my >= vy && my < vy + vh && inRect(mx, my, ix, tagY, tagW, tagH);
                float tHv = tagHoverMap.getOrDefault(hvKey, 0.0f);
                tHv = anim ? DecoArt.approach(tHv, over ? 1.0f : 0.0f, dt, 22.0f) : (over ? 1.0f : 0.0f);
                tagHoverMap.put(hvKey, tHv);

                if (geometry.wideDetailedModifierTags()) {
                    drawWideDetailedBaggageTag(g, font, mod, ix, tagY, tagW, tagH, tHv);
                } else {
                    drawCompactBaggageTag(g, font, mod, ix, tagY, tagW, tagH, tHv, anim);
                }

                if (over) {
                    pendingTooltipLines = buildModifierTooltip(mod);
                    pendingTooltipAccent = RoleArchiveCatalog.waxColorOnPaper(mod);
                }
            }
        } finally {
            g.disableScissor();
        }

        if (needsScroll && vh > 12) {
            float maxSc = geometry.maxModifierScroll();
            float ratio = Mth.clamp(vh / (float) Math.max(1, geometry.modifiersContentH()), 0.15f, 1.0f);
            float thumbH = Math.max(8.0f, vh * ratio);
            float thumbY = vy + (modScroll / maxSc) * (vh - thumbH);
            int sbX = ix + iw - 2;
            GuiGeo sb = GuiGeo.begin(g);
            sb.rect(sbX + 0.4f, vy, sbX + 1.6f, vy + vh, DecoArt.a(DecoArt.BRASS_DARK, 0.42f));
            sb.rect(sbX, thumbY, sbX + 2.0f, thumbY + thumbH, DecoArt.a(DecoArt.BRASS_HI, 0.88f));
            sb.end();
        }
    }

    private static void drawWideDetailedBaggageTag(
            GuiGraphics g, Font font, SREModifier mod,
            int x, int y, int w, int h, float hover
    ) {
        float liftY = -0.8f * hover;
        int wax = RoleArchiveCatalog.waxColorOnPaper(mod);

        g.pose().pushPose();
        try {
            g.pose().translate(x, y + liftY, 0.0f);
            GuiGeo tg = GuiGeo.begin(g);
            int topBg = DecoArt.mix(0xFFEDE0C4, 0xFFFAF1DD, hover);
            int botBg = DecoArt.mix(0xFFDCC8A0, 0xFFEEDBB4, hover);
            int rim = DecoArt.mix(wax, DecoArt.BRASS_HI, hover * 0.65f);
            float[] tagPoly = {
                    3.8f, 0.0f,
                    w - 1.8f, 0.0f,
                    w, 1.8f,
                    w, h - 1.8f,
                    w - 1.8f, h,
                    3.8f, h,
                    0.0f, h * 0.5f
            };
            tg.convexV(tagPoly, 0.0f, h, DecoArt.a(topBg, 0.95f), DecoArt.a(botBg, 0.97f));
            tg.outline(tagPoly, 0.65f, DecoArt.a(rim, 0.78f + 0.22f * hover));
            tg.ring(4.2f, h * 0.5f, 1.2f, 2.2f, DecoArt.a(DecoArt.BRASS_MID, 0.95f));
            tg.disc(4.2f, h * 0.5f, 1.1f, 0xE01A140D);
            DecoArt.modifierSigil(tg, 10.6f, 7.6f, 3.1f, mod, wax, 1.0f);
            tg.end();

            Component rawName = RoleUtils.getModifierName(mod);
            Component boldName = Component.literal(rawName != null ? rawName.getString() : "?")
                    .withStyle(ChatFormatting.BOLD);
            float nameSc = TicketArt.crisp(0.72f);
            float textX = 15.2f;
            float nameAvail = Math.max(16.0f, (w - 10.0f) - textX);
            DecoArt.scaled(g, font, TicketArt.fit(font, boldName, nameAvail / nameSc),
                    textX, 3.6f, nameSc,
                    DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.28f), false);

            if (hover > 0.05f) {
                DecoArt.scaled(g, font, Component.literal("\u2197"),
                        w - 8.2f, 3.6f, TicketArt.crisp(0.66f),
                        DecoArt.a(wax, hover), false);
            }

            Component desc = RoleUtils.getModifierSimpleDescription(mod);
            if (desc != null && !desc.getString().isBlank()) {
                float descSc = TicketArt.crisp(0.64f);
                float descAvail = Math.max(20.0f, (w - 4.0f) - 9.2f);
                Component cleanDesc = Component.literal(desc.getString().replace('\n', ' ').trim());
                DecoArt.scaled(g, font, TicketArt.fit(font, cleanDesc, descAvail / descSc),
                        9.2f, 14.5f, descSc, DecoArt.PAPER_INK_BODY, false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawCompactBaggageTag(
            GuiGraphics g, Font font, SREModifier mod,
            int x, int y, int w, int h, float hover, boolean anim
    ) {
        float tiltDeg = anim ? (-1.8f * (1.0f - hover)) : 0.0f;
        float liftY = -0.8f * hover;
        float pivotX = x + 4.0f;
        float pivotY = y + h * 0.5f + liftY;
        int wax = RoleArchiveCatalog.waxColorOnPaper(mod);

        g.pose().pushPose();
        try {
            g.pose().translate(pivotX, pivotY, 0.0f);
            if (Math.abs(tiltDeg) > 0.02f) {
                g.pose().mulPose(Axis.ZP.rotationDegrees(tiltDeg));
            }
            g.pose().translate(-4.0f, -h * 0.5f, 0.0f);

            GuiGeo tg = GuiGeo.begin(g);
            int topBg = DecoArt.mix(0xFFEDE0C4, 0xFFFAF1DD, hover);
            int botBg = DecoArt.mix(0xFFDCC8A0, 0xFFEEDBB4, hover);
            int rim = DecoArt.mix(wax, DecoArt.BRASS_HI, hover * 0.65f);
            float[] tagPoly = {
                    3.2f, 0.0f,
                    w - 1.5f, 0.0f,
                    w, 1.5f,
                    w, h - 1.5f,
                    w - 1.5f, h,
                    3.2f, h,
                    0.0f, h * 0.5f
            };
            tg.convexV(tagPoly, 0.0f, h, DecoArt.a(topBg, 0.95f), DecoArt.a(botBg, 0.97f));
            tg.outline(tagPoly, 0.65f, DecoArt.a(rim, 0.76f + 0.24f * hover));
            tg.ring(3.6f, h * 0.5f, 1.1f, 2.0f, DecoArt.a(DecoArt.BRASS_MID, 0.95f));
            tg.disc(3.6f, h * 0.5f, 1.0f, 0xE01A140D);
            DecoArt.modifierSigil(tg, 9.4f, h * 0.5f, 3.0f, mod, wax, 1.0f);
            tg.end();

            float textX = 13.8f;
            float sc = TicketArt.crisp(0.70f);
            Component name = RoleUtils.getModifierName(mod);
            Component clean = Component.literal(name != null ? name.getString() : "?");
            float avail = Math.max(12.0f, (w - (hover > 0.05f ? 9.5f : 3.0f)) - textX);
            DecoArt.scaled(g, font, TicketArt.fit(font, clean, avail / sc),
                    textX, (h - 8.0f * sc) * 0.5f + 0.3f, sc,
                    DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.30f), false);

            if (hover > 0.05f) {
                DecoArt.scaled(g, font, Component.literal("\u2197"),
                        w - 7.8f, (h - 8.0f * sc) * 0.5f + 0.3f, TicketArt.crisp(0.64f),
                        DecoArt.a(wax, hover), false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static List<Component> buildRoleTooltip(SRERole role, @Nullable RoleFactionDisplay factionDisplay) {
        List<Component> lines = new ArrayList<>(4);
        lines.add(Component.literal(RoleUtils.getRoleName(role).getString()).withStyle(ChatFormatting.BOLD));
        if (factionDisplay != null) {
            lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_faction",
                    Component.translatable(factionDisplay.translationKey())));
        }
        Component desc = RoleUtils.getRoleSimpleDescription(role);
        if (desc != null && !desc.getString().isBlank()) {
            lines.add(RoleArchiveTabs.editorialInk(desc, DecoArt.PAPER_INK_BODY));
        }
        lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_click_archive"));
        return lines;
    }

    private static List<Component> buildModifierTooltip(SREModifier mod) {
        List<Component> lines = new ArrayList<>(3);
        Component name = RoleUtils.getModifierName(mod);
        lines.add(Component.literal(name != null ? name.getString() : "").withStyle(ChatFormatting.BOLD));
        Component desc = RoleUtils.getModifierSimpleDescription(mod);
        if (desc != null && !desc.getString().isBlank()) {
            lines.add(RoleArchiveTabs.editorialInk(desc, DecoArt.PAPER_INK_BODY));
        }
        lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_click_modifier"));
        return lines;
    }

    private static void renderCottonTooltip(
            GuiGraphics g, Font font, int screenW, int screenH,
            int mx, int my, List<Component> lines, int accent
    ) {
        int maxWrapW = Math.min(216, screenW - 28);
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        List<Boolean> isHintLine = new ArrayList<>();
        int maxLineW = 60;
        for (int i = 0; i < lines.size(); i++) {
            boolean lastHint = (i == lines.size() - 1 && lines.size() >= 3);
            for (FormattedCharSequence seq : font.split(lines.get(i), maxWrapW)) {
                wrapped.add(seq);
                isHintLine.add(lastHint);
                maxLineW = Math.max(maxLineW, font.width(seq));
            }
        }
        int padX = 8;
        int padY = 6;
        int lineStep = 10;
        int boxW = maxLineW + padX * 2;
        int boxH = padY * 2 + wrapped.size() * lineStep;
        int tx = mx + 12;
        int ty = my - 8;
        if (tx + boxW > screenW - 6) {
            tx = Math.max(6, mx - boxW - 10);
        }
        if (ty + boxH > screenH - 6) {
            ty = Math.max(6, screenH - boxH - 6);
        }
        if (ty < 6) {
            ty = 6;
        }

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 320.0f);
        try {
            GuiGeo bg = GuiGeo.begin(g);
            bg.rect(tx + 2.5f, ty + 3.0f, tx + boxW + 3.0f, ty + boxH + 3.5f, 0x8F040302);
            DecoArt.softChamferBox(bg, tx, ty, boxW, boxH, 2.6f,
                    0xFAF8F0DD, 0xFAE5D7B9, DecoArt.a(accent, 0.92f), 1.0f);
            bg.rect(tx + 1.2f, ty + 2.5f, tx + 2.8f, ty + boxH - 2.5f, DecoArt.a(accent, 0.92f));
            bg.end();

            for (int i = 0; i < wrapped.size(); i++) {
                int col = isHintLine.get(i)
                        ? accent
                        : (i == 0 ? DecoArt.PAPER_INK_TITLE : DecoArt.PAPER_INK_BODY);
                DecoArt.text(g, font, wrapped.get(i), tx + padX, ty + padY + i * lineStep, col, false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    public boolean mouseClicked(Screen parentScreen, double mouseX, double mouseY, int button) {
        if (!active || trayBlockingPointer) {
            return false;
        }
        if (geometry.pullOutDrawerMode() && drawerSlide < 0.85f) {
            if (inRect(mouseX, mouseY, geometry.drawerTabX(), geometry.drawerTabY(),
                    geometry.drawerTabW() + 4, geometry.drawerTabH())) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    drawerPinned = !drawerPinned;
                    ArchiveSounds.toggle();
                }
                return true;
            }
            if (drawerSlide < 0.15f) {
                return false;
            }
        }

        int dx = currentAnimatedDocketX();
        if (!inRect(mouseX, mouseY, dx, geometry.docketY(), geometry.docketW(), geometry.docketH())) {
            return false;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            int ix = dx + PAD_X;
            int iw = geometry.innerW();
            if (geometry.hasRoleSection() && currentRole != null) {
                int totalRoleH = (geometry.roleBriefingY() + geometry.roleBriefingH()) - geometry.roleTicketY();
                if (inRect(mouseX, mouseY, ix, geometry.roleTicketY(), iw, totalRoleH)) {
                    openRoleArchive(parentScreen, currentRole, null);
                    return true;
                }
            }
            for (TagHitRect rect : liveTagRects) {
                if (rect.contains(mouseX, mouseY)) {
                    openRoleArchive(parentScreen, null, rect.modifier());
                    return true;
                }
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!active || trayBlockingPointer || Math.abs(scrollY) < 1.0e-5) {
            return false;
        }
        int maxScroll = geometry.maxModifierScroll();
        if (maxScroll <= 0) {
            return false;
        }
        int dx = currentAnimatedDocketX();
        if (geometry.pullOutDrawerMode() && drawerSlide < 0.5f) {
            return false;
        }
        if (!inRect(mouseX, mouseY, dx, geometry.docketY(), geometry.docketW(), geometry.docketH())) {
            return false;
        }
        int step = geometry.modifierTagH() + geometry.modifierTagGap();
        this.targetModScroll = Mth.clamp(this.targetModScroll - (float) scrollY * step, 0.0f, maxScroll);
        return true;
    }

    public boolean keyPressed(Screen parentScreen, int keyCode, int scanCode) {
        if (!active) {
            return false;
        }
        if (NoellesrolesClient.roleIntroClientBind != null
                && NoellesrolesClient.roleIntroClientBind.matches(keyCode, scanCode)) {
            if (currentRole != null) {
                openRoleArchive(parentScreen, currentRole, null);
                return true;
            }
            if (!currentModifiers.isEmpty()) {
                openRoleArchive(parentScreen, null, currentModifiers.getFirst());
                return true;
            }
        }
        return false;
    }

    private static void openRoleArchive(Screen parentScreen, @Nullable SRERole role, @Nullable SREModifier modifier) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        ArchiveSounds.link();
        RoleIntroScreenRegistry.Request req = new RoleIntroScreenRegistry.Request(
                parentScreen, mc.player, role, modifier, false);
        if (!RoleIntroScreenRegistry.open(mc, req)) {
            mc.setScreen(new AppleRoleArchiveScreen(req));
        }
    }

    private static boolean inRect(double px, double py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
