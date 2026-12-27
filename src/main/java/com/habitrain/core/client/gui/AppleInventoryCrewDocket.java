package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.RoleFactionDisplay;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.api.role.RoleSeats;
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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.client.NoellesrolesClient;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 对局背包左缘斜角微露 / 回形针固定式「乘员身份密笺」（Angled Edge-Corner Crew Identity Paper）。
 *
 * <p>仅在 {@code LimitedInventoryScreen} 处于对局运行态（非候车大厅、非淘汰休息区）时启用。
 * 默认通过左上角拉丝黄铜回形针<b>固定展开</b>展示当前职业与随身词条，
 * 并将玩家的固定/收纳偏好持久化至 {@link ClientVisualPreferences}（全角色通用）；
 * 点击左上角回形针（或右键信笺）取消固定后，移开鼠标即由二阶柔顺临界阻尼弹簧将整张棉浆信笺斜收于屏幕左边缘后方，
 * 仅自然露出一角纸边与阵营火漆印鉴，悬停纸角再次抽出扶正，左键点击职业或词条直达 {@link AppleRoleArchiveScreen} 机密卷宗详情。</p>
 */
@Environment(EnvType.CLIENT)
public final class AppleInventoryCrewDocket {

    public static final int LEFT_MARGIN = 8;
    public static final int RIGHT_CLEARANCE = 6;
    public static final int MIN_EXPANDED_WIDTH = 108;
    public static final int MAX_EXPANDED_WIDTH = 266;
    public static final float DEFAULT_REST_TILT_DEG = 22.5f;
    public static final long HOVER_EXIT_GRACE_MS = 185L;
    private static final long CLICK_PRESS_LAUNCH_MS = 78L;

    // 二阶柔顺阻尼弹簧参数：摒弃一阶指数+三次缓动叠加造成的“首帧瞬移突兀感”，模拟真实棉浆厚纸自衣袋缓缓抽出的手感
    public static final float SPRING_OPEN_OMEGA = 9.4f;
    public static final float SPRING_OPEN_ZETA = 0.96f;
    public static final float SPRING_CLOSE_OMEGA = 8.1f;
    public static final float SPRING_CLOSE_ZETA = 1.04f;

    /** 纸张局部坐标系内的轴对齐命中矩形。 */
    public record LocalRect(float x, float y, float w, float h) {
        public boolean contains(float px, float py) {
            return w > 0.0f && h > 0.0f && px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    /**
     * 纯函数求解出的背包左缘斜插身份信笺安全几何契约（不依赖 Minecraft 运行时，支持多分辨率与多 GUI Scale 无头单测）。
     *
     * <p>{@code drawerTabX/Y/W/H} 表示静止收纳态（{@code slide = 0}）下，斜露在屏幕内（{@code x >= 0}）
     * 的那一角纸张的精确屏幕轴对齐包围盒；真实命中与渲染均基于 {@link PaperPose} 旋转多边形求解。</p>
     */
    public record DocketGeometry(
            boolean visible,
            boolean pullOutDrawerMode,
            float uiScale,
            int centerOccupiedLeft,
            int peekSpineW,
            int docketX,
            int docketY,
            int docketW,
            int docketH,
            int drawerTabX,
            int drawerTabY,
            int drawerTabW,
            int drawerTabH,
            float peekCornerX,
            float peekCornerY,
            float restTiltDeg,
            int padX,
            int innerX,
            int innerW,
            boolean hasRoleSection,
            int roleTicketY,
            int roleTicketH,
            int roleBriefingY,
            int roleBriefingH,
            int descLineStep,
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
                false, false, 1.0f, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 0,
                0.0f, 0.0f, DEFAULT_REST_TILT_DEG,
                8, 0, 0,
                false, 0, 0, 0, 0, 8, 0,
                false, false, 0, 0, 0, 0, 0, 0
        );

        public int maxModifierScroll() {
            return Math.max(0, modifiersContentH - modifiersViewportH);
        }
    }

    /** 求解左上角交互回形针在纸张局部坐标系下的中心 X。 */
    public static float solvePaperclipCenterX(DocketGeometry geo) {
        if (!geo.visible()) {
            return 0.0f;
        }
        return Math.max(10.5f, 12.2f * geo.uiScale());
    }

    /**
     * 求解左上角交互回形针的统一局部命中矩形（覆盖纸顶外探弯环与纸面夹持环），
     * 渲染、悬停检测、点击切换与防误丢物品边界检测均共享此单一真相源。
     */
    public static LocalRect solvePaperclipHitRect(DocketGeometry geo) {
        if (!geo.visible()) {
            return new LocalRect(0.0f, 0.0f, 0.0f, 0.0f);
        }
        float sc = geo.uiScale();
        float clipCx = solvePaperclipCenterX(geo);
        float halfW = Math.max(6.8f, 8.0f * sc);
        float x0 = Math.max(0.5f, clipCx - halfW);
        float y0 = -6.2f * sc;
        float y1 = Math.max(13.8f, 14.8f * sc);
        return new LocalRect(x0, y0, (clipCx + halfW) - x0, y1 - y0);
    }

    /** 求解眉题文字起笔局部 X（自动避让左上角交互回形针）。 */
    public static float solveHeaderEyebrowStartX(DocketGeometry geo) {
        if (!geo.visible()) {
            return 0.0f;
        }
        float sc = geo.uiScale();
        LocalRect clip = solvePaperclipHitRect(geo);
        return Math.max(geo.padX() + 12.5f * sc, clip.x() + clip.w() + 1.5f * sc);
    }

    /** 求解右上角火漆印鉴右侧净空宽度（旧右上角装饰回形针已迁至左上角）。 */
    public static float solveHeaderRightReserve(DocketGeometry geo) {
        if (!geo.visible()) {
            return 0.0f;
        }
        return 23.5f * geo.uiScale();
    }

    /**
     * Returns the left-corridor X reserve (in GUI pixels) for {@link TicketShopLayout} and
     * {@link AppleInventoryPlayerStrip} when the crew docket is pinned/expanded so compact viewports
     * (e.g. {@code 480x270} GUI Scale 4) and multi-column shops ({@code 640x360}) maintain zero overlap.
     */
    public static int solveShopLeftReserve(int screenW, int screenH, double guiScale, boolean docketOccupyingLeft) {
        if (!docketOccupyingLeft || screenW < 360 || screenH < 180) {
            return 0;
        }
        float sc = solveUiScale(screenW, screenH, guiScale);
        if (screenW < 560) {
            int compactX = 4;
            int compactW = screenW >= 460 ? 124 : 118;
            return compactX + compactW + 6;
        }
        int docketX = Math.max(5, Math.round(LEFT_MARGIN * sc));
        int minSideBySideW = Math.max(118, Math.round(138.0f * sc));
        int rightClear = Math.max(6, Math.round(RIGHT_CLEARANCE * sc));
        return docketX + minSideBySideW + rightClear;
    }

    /**
     * Pure-function tiered eyebrow selector that chooses the richest docket header string fitting
     * strictly within {@code maxLogicalWidth} so headers never truncate with {@code "..."} or {@code "…"}.
     */
    public static String selectFittingHeaderEyebrow(
            java.util.function.ToIntFunction<String> widthMeasurer,
            @Nullable String serialCode,
            String eyebrowText,
            @Nullable String pinnedText,
            boolean pinned,
            int maxLogicalWidth
    ) {
        String cleanSerial = serialCode == null ? "" : serialCode.trim();
        String cleanEyebrow = eyebrowText == null ? "" : eyebrowText.trim();
        String cleanPinned = (pinned && pinnedText != null) ? pinnedText.trim() : "";
        int budget = Math.max(16, maxLogicalWidth);

        List<String> candidates = new ArrayList<>(6);
        if (!cleanSerial.isEmpty() && !cleanEyebrow.isEmpty() && !cleanPinned.isEmpty()) {
            candidates.add(cleanSerial + " · " + cleanEyebrow + " · " + cleanPinned);
        }
        if (!cleanSerial.isEmpty() && !cleanEyebrow.isEmpty()) {
            candidates.add(cleanSerial + " · " + cleanEyebrow);
        }
        if (!cleanEyebrow.isEmpty() && !cleanPinned.isEmpty()) {
            candidates.add(cleanEyebrow + " · " + cleanPinned);
        }
        if (!cleanSerial.isEmpty() && !cleanPinned.isEmpty()) {
            candidates.add(cleanSerial + " · " + cleanPinned);
        }
        if (!cleanEyebrow.isEmpty()) {
            candidates.add(cleanEyebrow);
        }
        if (!cleanSerial.isEmpty()) {
            candidates.add(cleanSerial);
        }
        for (String cand : candidates) {
            if (widthMeasurer.applyAsInt(cand) <= budget) {
                return cand;
            }
        }
        return candidates.isEmpty() ? "" : candidates.getLast();
    }

    /**
     * 身份纸张在任意动画时刻的二维刚体位姿（以纸张右上角 {@code (u = docketW, v = 0)} 为屏幕锚点 {@code (trX, trY)}，
     * {@code angleDeg} 为顺时针旋转角度；完全展开落定时 {@code angleDeg == 0.0f} 以确保像素/点阵中文字形 100% 锐利）。
     */
    public record PaperPose(
            float trX,
            float trY,
            float angleDeg,
            float shadowLift
    ) {
    }

    /**
     * 按当前逻辑屏幕宽高与物理 GUI 缩放求解连续自适应比例因子（{@code [0.75, 1.55]}），
     * 并对齐物理半像素/像素步进，确保从 GUI Scale 4 紧凑窗口到 1080p/2K Scale 1-2 均比例协调、字形锐利。
     */
    public static float solveUiScale(int screenW, int screenH, double guiScale) {
        if (screenW <= 0 || screenH <= 0) {
            return 1.0f;
        }
        float ratio = Math.min(screenW / 600.0f, screenH / 340.0f);
        float raw = Mth.clamp(0.62f + 0.38f * ratio, 0.75f, 1.55f);
        if (guiScale > 0.0) {
            double step = 1.0 / Math.max(4.0, guiScale * 2.0);
            return (float) Mth.clamp(Math.round(raw / step) * step, 0.75, 1.55);
        }
        return Math.round(raw * 20.0f) / 20.0f;
    }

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
        return solveDocketBounds(
                screenW, screenH, 0.0,
                hotbarLeft, hotbarTop, shopLeft, roleSelectorMinX,
                hasPrimaryRole, roleDescLineCount, modifierCount);
    }

    /**
     * 纯函数求解背包左缘斜角微露身份信笺与展开几何：
     * <ul>
     *   <li>全分辨率与全 GUI Scale 下同时求解平展阅读位姿与左缘斜插露角位姿（{@code pullOutDrawerMode == true}）；</li>
     *   <li>未固定收纳态整张纸以 {@code restTiltDeg} 顺时针斜收于屏幕左边缘后方，严格只让右上角单角斜探入屏幕内，
     *       零遮挡快捷栏、商店、宽排职业选人头像、右下邮票册、左上角心情状态栏与左下角语音图标；</li>
     *   <li>展开后铺平为单张一体式棉浆身份信笺，按 {@link #solveUiScale} 自适应排布左上回形针、角色印鉴、职责行文与词条签条。</li>
     * </ul>
     */
    public static DocketGeometry solveDocketBounds(
            int screenW,
            int screenH,
            double guiScale,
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

        float sc = solveUiScale(screenW, screenH, guiScale);

        int effHotbarLeft = hotbarLeft > 0 ? hotbarLeft : Math.max(0, (screenW - 176) / 2);
        int effHotbarTop = hotbarTop > 0 ? hotbarTop : Math.max(0, (screenH - TicketShopLayout.HOTBAR_HEIGHT) / 2);
        int effShopLeft = shopLeft > 0 ? shopLeft : Integer.MAX_VALUE;
        int effRoleMinX = roleSelectorMinX > 0 ? roleSelectorMinX : Integer.MAX_VALUE;

        boolean compactViewport = screenW >= 360 && screenW < 560;
        int docketX = compactViewport ? 4 : Math.max(5, Math.round(LEFT_MARGIN * sc));
        int rightClear = screenW >= 360
                ? Math.max(6, Math.round(RIGHT_CLEARANCE * sc))
                : Math.max(4, Math.round(RIGHT_CLEARANCE * sc));
        int centerOccupiedLeft = Math.min(effHotbarLeft, Math.min(effShopLeft, effRoleMinX));
        int availLeftW = centerOccupiedLeft - (docketX + rightClear);

        int minSideBySideW = compactViewport
                ? (screenW >= 460 ? 118 : 112)
                : Math.max(118, Math.round(138.0f * sc));
        int idealW = compactViewport
                ? (screenW >= 460 ? 124 : 118)
                : Math.round(166.0f * sc);
        int maxAllowedW = Math.max(MIN_EXPANDED_WIDTH, Math.min(MAX_EXPANDED_WIDTH, screenW - docketX - 12));
        int docketW;
        if (compactViewport) {
            if (availLeftW >= MIN_EXPANDED_WIDTH) {
                docketW = Mth.clamp(Math.min(idealW, availLeftW), MIN_EXPANDED_WIDTH, maxAllowedW);
            } else {
                docketW = Mth.clamp(idealW, MIN_EXPANDED_WIDTH, maxAllowedW);
            }
        } else if (availLeftW >= minSideBySideW) {
            docketW = Mth.clamp(Math.min(idealW + Math.round(14.0f * sc), availLeftW), minSideBySideW, maxAllowedW);
        } else if (availLeftW >= MIN_EXPANDED_WIDTH) {
            // Never jump up to idealW (166px) when availLeftW is 108..137px; strictly honor centerOccupiedLeft - rightClear!
            docketW = Mth.clamp(availLeftW, MIN_EXPANDED_WIDTH, maxAllowedW);
        } else {
            docketW = Mth.clamp(idealW, MIN_EXPANDED_WIDTH, maxAllowedW);
        }

        double minCrisp = guiScale > 0.0 ? Math.min(1.0, 2.0 / guiScale) : (0.75 * sc);
        double effDescSc = guiScale > 0.0
                ? Math.max(minCrisp, Math.max(1L, Math.round(0.75 * sc * guiScale)) / guiScale)
                : (0.75 * sc);

        int padX = Math.max(7, Math.round(9.0f * sc));
        int topPad = hasPrimaryRole
                ? Math.max(7, Math.round(8.0f * sc))
                : Math.max(13, Math.round(16.0f * sc));
        int bottomPad = Math.max(7, Math.round(8.5f * sc));
        int minDescStep = (int) Math.ceil(9.0 * effDescSc) + 2;
        int descLineStep = Math.max(7, Math.max(minDescStep, Math.round(9.4f * sc)));
        int modHeaderBlockH = Math.max((int) Math.ceil(13.0 * minCrisp), Math.round(15.5f * sc));
        int wideModTagH = Math.max((int) Math.ceil(24.0 * minCrisp), Math.round(26.0f * sc));
        int wideModTagGap = Math.max(3, Math.round(4.0f * sc));
        int compactModTagH = Math.max((int) Math.ceil(15.0 * minCrisp), Math.round(16.0f * sc));
        int compactModTagGap = Math.max(2, Math.round(3.0f * sc));

        int vertMargin = screenH >= 200 ? Math.max(8, Math.round(10.0f * sc)) : 8;
        int maxDocketH = Math.max(64, screenH - vertMargin * 2);
        int innerW = Math.max(76, docketW - padX * 2);

        double effNameSc = guiScale > 0.0
                ? Math.max(minCrisp, Math.max(1L, Math.round(1.02 * sc * guiScale)) / guiScale)
                : (1.02 * sc);
        int minRoleTicketByFont = (int) Math.ceil(9.0 * (minCrisp + effNameSc + minCrisp) + 5.0 * sc);
        int roleTicketH = hasPrimaryRole
                ? Math.max(Math.max(24, minRoleTicketByFont),
                Math.round((docketW >= Math.round(136.0f * sc) ? 32.0f : 28.5f) * sc))
                : 0;
        int dividerGap = hasPrimaryRole ? Math.max(3, Math.round(4.0f * sc)) : 0;
        int briefingTopPad = Math.max(4, Math.round(5.0f * sc));
        int briefingBotPad = Math.max((int) Math.ceil(11.0 * minCrisp), Math.round(13.0f * sc));
        int briefingChromeH = briefingTopPad + briefingBotPad;
        int maxDescLines = screenH >= 320 ? 6 : 5;
        int wantedDescLines = hasPrimaryRole ? Mth.clamp(roleDescLineCount, 1, maxDescLines) : 0;
        boolean hasModifiers = cleanMods > 0;

        boolean wideTags = false;
        int modTagH = 0;
        int modTagGap = 0;
        int modContentH = 0;
        int modViewportH = 0;
        int descLinesCap = wantedDescLines;

        int fixedChromeH = topPad + bottomPad
                + (hasPrimaryRole ? (roleTicketH + dividerGap + briefingChromeH) : 0)
                + (hasModifiers ? modHeaderBlockH : 0);

        if (hasModifiers) {
            int wideContentH = cleanMods * wideModTagH + (cleanMods - 1) * wideModTagGap;
            int minDescForWide = hasPrimaryRole ? Math.min(wantedDescLines, 2) : 0;
            if (cleanMods <= 2 && fixedChromeH + minDescForWide * descLineStep + wideContentH <= maxDocketH) {
                wideTags = true;
                modTagH = wideModTagH;
                modTagGap = wideModTagGap;
                modContentH = wideContentH;
                modViewportH = wideContentH;
                if (hasPrimaryRole) {
                    int remForDesc = maxDocketH - fixedChromeH - modViewportH;
                    descLinesCap = Mth.clamp(remForDesc / descLineStep, 1, wantedDescLines);
                }
            } else {
                wideTags = false;
                modTagH = compactModTagH;
                modTagGap = compactModTagGap;
                modContentH = cleanMods * compactModTagH + (cleanMods - 1) * compactModTagGap;
                int minModViewport = Math.min(modContentH,
                        maxDocketH >= Math.round(138 * sc)
                                ? (2 * compactModTagH + compactModTagGap)
                                : compactModTagH);
                if (hasPrimaryRole) {
                    int remForDesc = Math.max(descLineStep, maxDocketH - fixedChromeH - minModViewport);
                    descLinesCap = Mth.clamp(remForDesc / descLineStep, 1, Math.min(wantedDescLines, 4));
                }
                int remForMods = Math.max(compactModTagH,
                        maxDocketH - fixedChromeH - descLinesCap * descLineStep);
                modViewportH = Math.min(modContentH, remForMods);
            }
        } else if (hasPrimaryRole) {
            int remForDesc = Math.max(descLineStep, maxDocketH - fixedChromeH);
            descLinesCap = Mth.clamp(remForDesc / descLineStep, 1, wantedDescLines);
        }

        int roleBriefingH = hasPrimaryRole ? (briefingChromeH + descLinesCap * descLineStep) : 0;
        int roleSectionH = hasPrimaryRole ? (roleTicketH + dividerGap + roleBriefingH) : 0;
        int rawDocketH = topPad + roleSectionH
                + (hasModifiers ? (modHeaderBlockH + modViewportH) : 0)
                + bottomPad;

        int minStationeryH = Math.min(maxDocketH, Math.max(60, Math.round(80.0f * sc)));
        int docketH = Math.min(maxDocketH, Math.max(minStationeryH, rawDocketH));
        if (hasModifiers && rawDocketH > maxDocketH) {
            modViewportH = Math.max(compactModTagH, modViewportH - (rawDocketH - maxDocketH));
        } else if (!hasModifiers && hasPrimaryRole && docketH > rawDocketH) {
            roleBriefingH += (docketH - rawDocketH);
        }

        int hudTopClear = (screenH >= 220 && screenH - docketH >= 76) ? Math.min(36, screenH / 6) : vertMargin;
        int docketY = Mth.clamp((screenH - docketH) / 2, hudTopClear, Math.max(vertMargin, screenH - docketH - vertMargin));
        if (docketY + docketH > screenH - vertMargin) {
            docketY = Math.max(vertMargin, (screenH - docketH) / 2);
        }

        // 求解静止态左边缘斜露单角的精确几何位姿 (peekCornerX, peekCornerY, restTiltDeg)
        float desiredPeekX = Mth.clamp(31.0f * sc, 20.0f, 44.0f);
        float restTiltDeg = DEFAULT_REST_TILT_DEG;
        // 确保右下角 sx_br = peekCornerX - docketH * sin(tilt) < 0，使屏幕内严格只露出一枚斜角三角形
        float minSinNeeded = (desiredPeekX + 3.0f) / Math.max(48.0f, (float) docketH);
        if (minSinNeeded > Mth.sin(restTiltDeg * Mth.DEG_TO_RAD)) {
            float solvedDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(minSinNeeded, 0.30f, 0.50f)));
            restTiltDeg = Mth.clamp(solvedDeg, DEFAULT_REST_TILT_DEG, 29.0f);
        }

        float peekCornerX;
        float peekCornerY;

        int idealClearThreshold = Math.round(desiredPeekX) + 4;
        if (centerOccupiedLeft >= Math.min(idealClearThreshold, 22)) {
            int hudSafeY = screenH >= 190 ? Math.min(38, screenH / 5) : 6;
            int availVert = Math.max(24, screenH - hudSafeY * 2);
            float rad = restTiltDeg * Mth.DEG_TO_RAD;
            float tan = (float) Math.tan(rad);
            float spanPerPx = tan + 1.0f / tan;

            float maxBySingleCorner = Math.min(
                    docketH * Mth.sin(rad) - 2.0f,
                    docketW * Mth.cos(rad) - 4.0f);
            float maxByCenter = centerOccupiedLeft - 3.0f;
            float maxByVert = (availVert - 3.0f) / spanPerPx;

            peekCornerX = Math.max(8.0f, Math.min(desiredPeekX,
                    Math.min(maxBySingleCorner, Math.min(maxByCenter, maxByVert))));

            float topRise = peekCornerX * tan;
            float botDrop = peekCornerX / tan;
            float naturalY = docketY + Math.min(Math.round(22.0f * sc), Math.max(10.0f, docketH * 0.18f));
            float minCornerY = hudSafeY + topRise + 1.0f;
            float maxCornerY = Math.max(minCornerY, (screenH - hudSafeY) - botDrop - 1.0f);
            peekCornerY = Mth.clamp(naturalY, minCornerY, maxCornerY);
        } else {
            // 极端紧凑视口（如 854x480 @ GUI Scale 4 含宽排选人头像）：使用更利落的 28° 斜角嵌入左上安全净空区
            restTiltDeg = 28.0f;
            float rad = restTiltDeg * Mth.DEG_TO_RAD;
            float tan = (float) Math.tan(rad);
            float spanPerPx = tan + 1.0f / tan;
            float maxSingleCorner = Math.max(8.0f, Math.min(
                    docketH * Mth.sin(rad) - 2.0f,
                    docketW * Mth.cos(rad) - 4.0f));

            int upperLeftClearW = Math.min(effHotbarLeft, effShopLeft) - 2;
            int bandTop = 5;
            int bandBot;
            int bandMaxW;

            int besideHotbarBottom = effRoleMinX <= Math.max(12, upperLeftClearW) + 2
                    ? (effHotbarTop + TicketShopLayout.HOTBAR_HEIGHT + 2)
                    : (screenH - 5);
            if (upperLeftClearW >= 10 && besideHotbarBottom - bandTop >= 26) {
                bandMaxW = upperLeftClearW;
                bandBot = besideHotbarBottom;
            } else if (effHotbarTop - 6 >= 22) {
                bandMaxW = (effShopLeft < Integer.MAX_VALUE ? effShopLeft - 2 : Math.round(desiredPeekX));
                bandBot = effHotbarTop - 2;
            } else {
                bandMaxW = Math.max(8, upperLeftClearW);
                bandBot = Math.max(bandTop + 20, effHotbarTop - 2);
            }

            int bandH = Math.max(18, bandBot - bandTop);
            peekCornerX = Mth.clamp(
                    Math.min(Math.min(desiredPeekX, bandMaxW), (bandH - 2.0f) / spanPerPx),
                    6.0f, Math.max(6.0f, Math.min(bandMaxW, maxSingleCorner)));
            float topRise = peekCornerX * tan;
            float botDrop = peekCornerX / tan;
            float minCornerY = bandTop + topRise + 0.5f;
            float maxCornerY = Math.max(minCornerY, bandBot - botDrop - 0.5f);
            float targetY = (bandTop + bandBot) * 0.42f;
            peekCornerY = Mth.clamp(targetY, minCornerY, maxCornerY);
        }

        PaperPose restPose = new PaperPose(peekCornerX, peekCornerY, restTiltDeg, 0.0f);
        int[] restVisBounds = solveVisibleScreenBounds(restPose, docketW, docketH);

        int innerX = docketX + padX;
        int cursorY = docketY + topPad;
        int roleTicketY = hasPrimaryRole ? cursorY : 0;
        int roleBriefingY = hasPrimaryRole ? (roleTicketY + roleTicketH + dividerGap) : 0;
        if (hasPrimaryRole) {
            cursorY += roleSectionH;
        }
        int modHeaderY = hasModifiers ? cursorY : 0;
        int modViewportY = hasModifiers ? (cursorY + modHeaderBlockH) : 0;

        return new DocketGeometry(
                true,
                true,
                sc,
                centerOccupiedLeft,
                0,
                docketX,
                docketY,
                docketW,
                docketH,
                restVisBounds[0],
                restVisBounds[1],
                restVisBounds[2],
                restVisBounds[3],
                peekCornerX,
                peekCornerY,
                restTiltDeg,
                padX,
                innerX,
                innerW,
                hasPrimaryRole,
                roleTicketY,
                roleTicketH,
                roleBriefingY,
                roleBriefingH,
                descLineStep,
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

    /**
     * 二阶柔顺阻尼弹簧积分器（固定 {@code <= 2ms} 子步进，跨 30/60/144/240 FPS 帧率无关且无条件稳定）：
     * <ul>
     *   <li>从静止启动时初速度 {@code vel = 0}，前 60ms 柔和克服静摩擦起势，约 450ms 平顺舒展落定，彻底消除旧版突兀瞬移；</li>
     *   <li>半途移开鼠标时保留真实连续动量平滑减速回撤，绝无速度折返跳变。</li>
     * </ul>
     *
     * @return {@code [nextPos, nextVel]}
     */
    public static float[] stepSlideSpring(
            float pos,
            float vel,
            boolean wantOpen,
            float dt,
            boolean animated
    ) {
        float target = wantOpen ? 1.0f : 0.0f;
        if (!animated) {
            return new float[]{target, 0.0f};
        }
        float clampedDt = Mth.clamp(dt, 0.0f, 0.06f);
        if (clampedDt <= 1.0e-5f) {
            return new float[]{pos, vel};
        }
        float omega = wantOpen ? SPRING_OPEN_OMEGA : SPRING_CLOSE_OMEGA;
        float zeta = wantOpen ? SPRING_OPEN_ZETA : SPRING_CLOSE_ZETA;

        int steps = Math.max(1, (int) Math.ceil(clampedDt / 0.002f));
        float h = clampedDt / steps;
        float p = pos;
        float v = vel;
        float omegaSq = omega * omega;
        float twoZetaOmega = 2.0f * zeta * omega;

        for (int i = 0; i < steps; i++) {
            float acc = omegaSq * (target - p) - twoZetaOmega * v;
            v += acc * h;
            p += v * h;
        }
        if (!wantOpen && p < 0.0f) {
            p = 0.0f;
            if (v < 0.0f) {
                v = 0.0f;
            }
        }
        if (Math.abs(target - p) < 0.0006f && Math.abs(v) < 0.003f) {
            p = target;
            v = 0.0f;
        }
        return new float[]{p, v};
    }

    /** 柔和阻尼曲线兼容映射（当由二阶弹簧直接驱动时 {@code computeVisualSlide} 保持线性透传，避免双重缓动加速）。 */
    public static float easeOutSoftBack(float t) {
        float x = Mth.clamp(t, 0.0f, 1.0f) - 1.0f;
        final float c1 = 0.42f;
        final float c3 = c1 + 1.0f;
        return 1.0f + c3 * x * x * x + c1 * x * x;
    }

    public static float computeVisualSlide(float rawSlide, boolean opening, boolean animated) {
        return Mth.clamp(rawSlide, 0.0f, 1.02f);
    }

    private static boolean isPaperSettled(float slide, float velocity) {
        return slide >= 0.997f && Math.abs(velocity) < 0.02f;
    }

    static float stepReadingLight(float power, float slide, float velocity, boolean wantOpen, float dt, boolean animated) {
        if (!wantOpen || !isPaperSettled(slide, velocity)) {
            return 0.0f;
        }
        return animated ? Math.min(1.0f, power + dt / 0.18f) : 1.0f;
    }

    /**
     * 求解身份信笺在任意抽出进度 {@code slidePos} 与速度 {@code slideVel} 下的实时屏幕位姿：
     * 静止时斜靠左缘 {@code (peekCornerX, peekCornerY, +restTiltDeg)}；
     * 抽出过程中沿微抬手腕弧线向右上方滑出并自然扶正，落定时精确对齐 {@code (docketX + docketW, docketY, 0°)}。
     */
    public static PaperPose solvePaperPose(
            DocketGeometry geo,
            float slidePos,
            float slideVel,
            boolean animated
    ) {
        if (!geo.visible()) {
            return new PaperPose(0.0f, 0.0f, 0.0f, 0.0f);
        }
        float p = Mth.clamp(slidePos, 0.0f, 1.02f);
        float p01 = Mth.clamp(p, 0.0f, 1.0f);
        float targetTrX = geo.docketX() + geo.docketW();
        float targetTrY = geo.docketY();

        float trX = Mth.lerp(p, geo.peekCornerX(), targetTrX);
        float wristArc = animated ? (-Mth.sin(p01 * Mth.PI) * 3.4f * geo.uiScale()) : 0.0f;
        float trY = Mth.lerp(p01, geo.peekCornerY(), targetTrY) + wristArc;

        float angleDeg;
        if (isPaperSettled(p01, slideVel)) {
            angleDeg = 0.0f;
        } else {
            float straighten = (float) Math.pow(1.0 - p01, 1.16);
            float airDrag = animated
                    ? (-Mth.clamp(slideVel * 0.48f, -1.6f, 1.6f) * Mth.sin(p01 * Mth.PI))
                    : 0.0f;
            angleDeg = geo.restTiltDeg() * straighten + airDrag;
        }

        float lift = 0.26f + 0.74f * p01 + (animated ? (0.20f * Mth.sin(p01 * Mth.PI)) : 0.0f);
        return new PaperPose(trX, trY, angleDeg, lift);
    }

    /** 将纸张局部坐标 {@code (localX, localY) ∈ [0, paperW] × [0, paperH]} 变换至屏幕坐标 {@code [screenX, screenY]}。 */
    public static float[] paperLocalToScreen(PaperPose pose, int paperW, float localX, float localY) {
        float dx = localX - paperW;
        float dy = localY;
        float rad = pose.angleDeg() * Mth.DEG_TO_RAD;
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        return new float[]{
                pose.trX() + dx * cos - dy * sin,
                pose.trY() + dx * sin + dy * cos
        };
    }

    /** 将屏幕坐标 {@code (screenX, screenY)} 逆变换回纸张局部坐标 {@code [localX, localY]}。 */
    public static float[] screenToPaperLocal(PaperPose pose, int paperW, double screenX, double screenY) {
        float rx = (float) screenX - pose.trX();
        float ry = (float) screenY - pose.trY();
        float rad = pose.angleDeg() * Mth.DEG_TO_RAD;
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        float dx = rx * cos + ry * sin;
        float dy = -rx * sin + ry * cos;
        return new float[]{dx + paperW, dy};
    }

    /** 精确判定屏幕点 {@code (screenX, screenY)} 是否落在屏幕可见（{@code screenX >= 0}）的旋转身份纸张范围内。 */
    public static boolean isPointOnPaper(
            PaperPose pose,
            int paperW,
            int paperH,
            double screenX,
            double screenY,
            float pad
    ) {
        if (screenX < 0.0 || paperW <= 0 || paperH <= 0) {
            return false;
        }
        float[] local = screenToPaperLocal(pose, paperW, screenX, screenY);
        return local[0] >= -pad && local[0] <= paperW + pad
                && local[1] >= -pad && local[1] <= paperH + pad;
    }

    /**
     * 通过半平面裁剪（{@code x >= 0}）精确求解当前旋转纸张在屏幕可见区域内的轴对齐包围盒 {@code [x, y, w, h]}，
     * 并可用于无头测试断言静止态斜角与屏幕上任何控件零重叠。
     */
    public static int[] solveVisibleScreenBounds(PaperPose pose, int paperW, int paperH) {
        if (paperW <= 0 || paperH <= 0) {
            return new int[]{0, 0, 0, 0};
        }
        float[][] corners = {
                paperLocalToScreen(pose, paperW, 0.0f, 0.0f),
                paperLocalToScreen(pose, paperW, paperW, 0.0f),
                paperLocalToScreen(pose, paperW, paperW, paperH),
                paperLocalToScreen(pose, paperW, 0.0f, paperH)
        };
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        int visibleVertices = 0;

        for (int i = 0; i < 4; i++) {
            float[] curr = corners[i];
            float[] next = corners[(i + 1) & 3];
            boolean currIn = curr[0] >= 0.0f;
            boolean nextIn = next[0] >= 0.0f;
            if (currIn) {
                minX = Math.min(minX, curr[0]);
                maxX = Math.max(maxX, curr[0]);
                minY = Math.min(minY, curr[1]);
                maxY = Math.max(maxY, curr[1]);
                visibleVertices++;
            }
            if (currIn != nextIn) {
                float denom = next[0] - curr[0];
                if (Math.abs(denom) > 1.0e-5f) {
                    float t = Mth.clamp(-curr[0] / denom, 0.0f, 1.0f);
                    float iy = curr[1] + t * (next[1] - curr[1]);
                    minX = Math.min(minX, 0.0f);
                    maxX = Math.max(maxX, 0.0f);
                    minY = Math.min(minY, iy);
                    maxY = Math.max(maxY, iy);
                    visibleVertices++;
                }
            }
        }
        if (visibleVertices == 0 || maxX <= 0.05f || maxY <= minY) {
            return new int[]{0, 0, 0, 0};
        }
        int ix0 = Math.max(0, (int) Math.floor(minX));
        int iy0 = (int) Math.floor(minY);
        int ix1 = (int) Math.ceil(maxX);
        int iy1 = (int) Math.ceil(maxY);
        return new int[]{ix0, iy0, Math.max(0, ix1 - ix0), Math.max(0, iy1 - iy0)};
    }

    /** 统计纸张四角中位于屏幕内（{@code x > 0.5f}）的顶点数：静止收纳态严格为 {@code 1}（单斜角露边）。 */
    public static int countCornersInsideScreen(PaperPose pose, int paperW, int paperH) {
        float[][] corners = {
                paperLocalToScreen(pose, paperW, 0.0f, 0.0f),
                paperLocalToScreen(pose, paperW, paperW, 0.0f),
                paperLocalToScreen(pose, paperW, paperW, paperH),
                paperLocalToScreen(pose, paperW, 0.0f, paperH)
        };
        int count = 0;
        for (float[] c : corners) {
            if (c[0] > 0.5f) {
                count++;
            }
        }
        return count;
    }

    public static int solveAnimatedDocketX(DocketGeometry geo, float visualSlide) {
        if (!geo.visible()) {
            return 0;
        }
        PaperPose pose = solvePaperPose(geo, visualSlide, 0.0f, true);
        float[] tl = paperLocalToScreen(pose, geo.docketW(), 0.0f, 0.0f);
        return Math.round(tl[0]);
    }

    public static int[] solveAnimatedTabBounds(DocketGeometry geo, float rawSlide, float visualSlide) {
        if (!geo.visible()) {
            return new int[]{0, 0, 0, 0};
        }
        PaperPose pose = solvePaperPose(geo, visualSlide, 0.0f, true);
        return solveVisibleScreenBounds(pose, geo.docketW(), geo.docketH());
    }

    /** 精确判定屏幕点是否落在展开态的左上角交互回形针命中区内（包含纸顶外探金属弯环）。 */
    public static boolean isPointOnPaperclip(
            DocketGeometry geo,
            PaperPose pose,
            float rawSlide,
            double screenX,
            double screenY
    ) {
        if (!geo.visible() || rawSlide < 0.42f || screenX < 0.0) {
            return false;
        }
        float[] local = screenToPaperLocal(pose, geo.docketW(), screenX, screenY);
        return solvePaperclipHitRect(geo).contains(local[0], local[1]);
    }

    /** 判定屏幕点是否落在纸面或左上角外探回形针上（防误触发丢弃物品或提前抽离）。 */
    public static boolean isPointOnPaperOrPinClip(
            DocketGeometry geo,
            PaperPose pose,
            float rawSlide,
            double screenX,
            double screenY,
            float pad
    ) {
        if (!geo.visible()) {
            return false;
        }
        return isPointOnPaper(pose, geo.docketW(), geo.docketH(), screenX, screenY, pad)
                || isPointOnPaperclip(geo, pose, rawSlide, screenX, screenY);
    }

    /**
     * 纯函数判定指针是否激活/保持身份纸张抽出：
     * <ul>
     *   <li>静止态（{@code rawSlide <= 0.02f}）：仅当鼠标指针精确落在左边缘斜露的那一角纸面上时触发抽出，绝不误触空白处；</li>
     *   <li>抽出与展开态（{@code rawSlide > 0.02f}）：同时覆盖初始斜角热区、当前旋转纸面、左上角外探回形针与左缘扫掠走廊，
     *       保证鼠标原地不动或顺势滑入纸面与回形针操作时全程平滑零抖动。</li>
     * </ul>
     */
    public static boolean isPointerEngagingDrawer(
            DocketGeometry geo,
            float rawSlide,
            float visualSlide,
            boolean drawerPinned,
            boolean draggingScroll,
            double mouseX,
            double mouseY
    ) {
        if (!geo.visible()) {
            return false;
        }
        if (drawerPinned || draggingScroll) {
            return true;
        }
        PaperPose restPose = solvePaperPose(geo, 0.0f, 0.0f, false);
        float restPad = Math.max(1.5f, 2.0f * geo.uiScale());
        if (isPointOnPaper(restPose, geo.docketW(), geo.docketH(), mouseX, mouseY, restPad)) {
            return true;
        }
        if (rawSlide > 0.02f) {
            PaperPose curPose = solvePaperPose(geo, visualSlide, 0.0f, true);
            float openPad = Math.max(5.0f, 6.0f * geo.uiScale());
            if (isPointOnPaperOrPinClip(geo, curPose, rawSlide, mouseX, mouseY, openPad)) {
                return true;
            }
            int[] curVis = solveVisibleScreenBounds(curPose, geo.docketW(), geo.docketH());
            int corridorRight = Math.max(geo.drawerTabW() + 2, curVis[0] + curVis[2] + Math.round(openPad));
            int corridorTop = Math.min(geo.drawerTabY(), curVis[1]) - Math.round(openPad);
            int corridorBot = Math.max(geo.drawerTabY() + geo.drawerTabH(), curVis[1] + curVis[3]) + Math.round(openPad);
            if (mouseX >= 0.0 && mouseX < corridorRight && mouseY >= corridorTop && mouseY < corridorBot) {
                // 在左边缘与当前纸张左缘之间的过渡走廊内保持锁定，避免纸张向右滑离静止光标时抖动回缩
                float[] curLocal = screenToPaperLocal(curPose, geo.docketW(), mouseX, mouseY);
                if (curLocal[0] <= geo.docketW() + openPad) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 求解展开态身份密笺要求右侧商店保持避让的最小左边界 {@code minLeft}；
     * 若密笺未显示或与商店纵向区间无交集则返回 {@code 0}。
     */
    public static int solveShopAvoidMinLeft(
            @Nullable DocketGeometry geo,
            @Nullable TicketShopLayout baseShop
    ) {
        if (geo == null || !geo.visible() || baseShop == null) {
            return 0;
        }
        int docketTop = geo.docketY();
        int docketBottom = geo.docketY() + geo.docketH();
        if (docketBottom <= TicketShopLayout.TOP_MARGIN - 4 || docketTop >= baseShop.hotbarTop() + 4) {
            return 0;
        }
        return geo.docketX() + geo.docketW() + avoidanceGap(geo);
    }

    private static int avoidanceGap(DocketGeometry geo) {
        return Math.max(8, Math.round(10.0f * geo.uiScale()));
    }

    static int solveStripAvoidMinLeft(DocketGeometry geo, PaperPose pose, int top, int bottom) {
        if (!geo.visible()) return 0;
        int[] visible = solveVisibleScreenBounds(pose, geo.docketW(), geo.docketH());
        if (visible[2] == 0 || visible[1] >= bottom || visible[1] + visible[3] <= top) return 0;
        return visible[0] + visible[2] + avoidanceGap(geo);
    }

    int stripAvoidMinLeft(int top, int bottom) {
        return isActive() && drawerSlide > 0.0f
                ? solveStripAvoidMinLeft(geometry, currentPaperPose(), top, bottom) : 0;
    }

    /** 局部纸面空间内的词条命中矩形。 */
    private record LocalTagHitRect(int localX, int localY, int w, int h, int index, SREModifier modifier) {
        boolean contains(float lx, float ly) {
            return lx >= localX && lx < localX + w && ly >= localY && ly < localY + h;
        }
    }

    private boolean active;
    private boolean initializedForActiveSession;
    private @Nullable Screen hostScreen;
    private @Nullable SRERole currentRole;
    private @Nullable RoleFactionDisplay currentFaction;
    private final List<SREModifier> currentModifiers = new ArrayList<>();
    private List<FormattedCharSequence> wrappedRoleDesc = List.of();
    private boolean roleDescTruncated;

    private DocketGeometry geometry = DocketGeometry.EMPTY;
    private final List<LocalTagHitRect> liveTagRects = new ArrayList<>();
    private final Map<String, Float> tagHoverMap = new HashMap<>();

    private float roleHover;
    private float pinHover;
    private float pinAnim = 1.0f;
    private float pinPress;
    private float readingLight;
    private float drawerSlide;
    private float drawerSlideVel;
    private boolean drawerOpeningDirection = true;
    private boolean drawerPinned = true;
    private long hoverExitSinceMs = -1L;
    private long lastDrawerSoundMs = -1L;
    private long lastItemHoverSoundMs = -1L;
    private int lastHoveredTargetId = Integer.MIN_VALUE;

    private boolean pressingRole;
    private int pressingTagIndex = -1;
    private float pressAnim;

    private boolean pendingLaunchActive;
    private @Nullable SRERole pendingLaunchRole;
    private @Nullable SREModifier pendingLaunchModifier;
    private int pendingLaunchTagIndex = -1;
    private long pendingLaunchAtMs = -1L;

    private boolean draggingScrollbar;
    private float modScroll;
    private float targetModScroll;
    private long lastFrameMs = -1L;
    private float lastStepDt = 0.016f;
    private boolean animationSteppedThisFrame;
    private boolean trayBlockingPointer;

    private @Nullable List<Component> pendingTooltipLines;
    private int pendingTooltipAccent = DecoArt.BRASS_BRIGHT;
    private int pendingTooltipAnchorY = -1;
    private float tooltipAlpha;
    private @Nullable InGameInventoryChoreography choreography;

    public void bindChoreography(@Nullable InGameInventoryChoreography choreography) {
        this.choreography = choreography;
    }

    public boolean isPinnedOrExpanded() {
        return drawerPinned || drawerSlide > 0.35f;
    }

    public void onScreenInit() {
        boolean savedPinned = ClientVisualPreferences.isCrewDocketPinned();
        syncInitialPinState(savedPinned);
        this.initializedForActiveSession = true;
        this.hoverExitSinceMs = -1L;
        this.roleHover = 0.0f;
        this.pinHover = 0.0f;
        this.pinPress = 0.0f;
        this.pressingRole = false;
        this.pressingTagIndex = -1;
        this.pressAnim = 0.0f;
        this.draggingScrollbar = false;
        this.pendingLaunchActive = false;
        this.pendingLaunchRole = null;
        this.pendingLaunchModifier = null;
        this.pendingLaunchTagIndex = -1;
        this.pendingLaunchAtMs = -1L;
        this.pendingTooltipLines = null;
        this.tooltipAlpha = 0.0f;
        this.tagHoverMap.clear();
        this.lastHoveredTargetId = Integer.MIN_VALUE;
        this.lastFrameMs = -1L;
        this.lastStepDt = 0.016f;
        this.animationSteppedThisFrame = false;
    }

    /**
     * 依据持久化偏好初始化展开/收纳与回形针夹持状态：
     * {@code F6} 低动效模式下固定态立即到位（{@code 1.0f}），常规动效模式下从 {@code 0.35f} 顺滑滑出并在落定瞬间点亮暖光。
     */
    void syncInitialPinState(boolean pinned) {
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        this.drawerPinned = pinned;
        this.pinAnim = pinned ? 1.0f : 0.0f;
        this.drawerSlide = pinned
                ? (lowMotion ? 1.0f : InGameInventoryChoreography.PINNED_OPEN_INITIAL_SLIDE)
                : 0.0f;
        this.drawerSlideVel = 0.0f;
        this.readingLight = (pinned && lowMotion) ? 1.0f : 0.0f;
        this.drawerOpeningDirection = pinned;
    }

    private void togglePinnedAndPersist(boolean anim) {
        this.drawerPinned = !this.drawerPinned;
        this.hoverExitSinceMs = -1L;
        this.pinPress = anim ? 1.0f : 0.0f;
        if (!anim) {
            this.pinAnim = this.drawerPinned ? 1.0f : 0.0f;
        }
        ClientVisualPreferences.setCrewDocketPinned(this.drawerPinned);
        playPaperclipToggleSound(this.drawerPinned);
    }

    private static void playPaperclipToggleSound(boolean pinned) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvents.UI_BUTTON_CLICK.value(),
                pinned ? 1.66f : 1.24f,
                pinned ? 0.18f : 0.15f));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvents.BOOK_PAGE_TURN,
                pinned ? 1.12f : 0.88f,
                0.10f));
    }

    public void setInactive() {
        this.active = false;
        this.initializedForActiveSession = false;
        this.hostScreen = null;
        this.geometry = DocketGeometry.EMPTY;
        this.liveTagRects.clear();
        this.pendingTooltipLines = null;
        this.tooltipAlpha = 0.0f;
        this.drawerSlide = 0.0f;
        this.drawerSlideVel = 0.0f;
        this.readingLight = 0.0f;
        this.hoverExitSinceMs = -1L;
        this.draggingScrollbar = false;
        this.pressingRole = false;
        this.pressingTagIndex = -1;
        this.pinHover = 0.0f;
        this.pinPress = 0.0f;
        this.pendingLaunchActive = false;
        this.animationSteppedThisFrame = false;
    }

    public void onRemoved() {
        setInactive();
        this.roleHover = 0.0f;
        this.pressAnim = 0.0f;
        this.tagHoverMap.clear();
        this.modScroll = 0.0f;
        this.targetModScroll = 0.0f;
        this.lastHoveredTargetId = Integer.MIN_VALUE;
        this.lastFrameMs = -1L;
        this.lastStepDt = 0.016f;
        this.animationSteppedThisFrame = false;
    }

    public void tick(Screen parentScreen) {
        if (active && pendingLaunchActive && Util.getMillis() >= pendingLaunchAtMs) {
            flushPendingArchiveOpen(parentScreen);
        }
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
        this.hostScreen = screen;
        this.trayBlockingPointer = trayBlockingPointer;
        this.animationSteppedThisFrame = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || RoleClient.game() == null || !RoleClient.game().isRunning()) {
            setInactive();
            return;
        }

        SRERole rawRole = RoleClient.game().getRole(player);
        this.currentRole = rawRole != null ? SreRoleResolver.resolveOrOriginal(rawRole) : null;
        this.currentFaction = this.currentRole != null ? RoleFactionDisplay.classify(this.currentRole) : null;

        this.currentModifiers.clear();
        if (player.level() != null) {
            WorldModifierComponent modComp = RoleClient.modifiers() != null
                    ? RoleClient.modifiers()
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

        if (!this.initializedForActiveSession) {
            syncInitialPinState(ClientVisualPreferences.isCrewDocketPinned());
            this.initializedForActiveSession = true;
        }

        double guiScale = mc.getWindow() != null ? mc.getWindow().getGuiScale() : 0.0;
        int shopLeft = resolveShopLeft(shopLayout, shopWidgets);
        int roleSelectorMinX = resolveRoleSelectorMinX(screen, shopWidgets, directRoleWidgets);

        DocketGeometry prelim = solveDocketBounds(
                screen.width, screen.height, guiScale,
                hotbarLeft, hotbarTop, shopLeft, roleSelectorMinX,
                this.currentRole != null, 3, this.currentModifiers.size());
        if (!prelim.visible()) {
            setInactive();
            return;
        }

        Font font = mc.font;
        List<FormattedCharSequence> fullLines = List.of();
        Component cleanSimpleDesc = null;
        if (this.currentRole != null) {
            Component simpleDesc = RoleUtils.getRoleSimpleDescription(this.currentRole);
            if (simpleDesc != null && !simpleDesc.getString().isBlank()) {
                cleanSimpleDesc = RoleArchiveTabs.editorialInk(simpleDesc, DecoArt.PAPER_INK_BODY);
                float descSc = TicketArt.crisp(0.75f * prelim.uiScale());
                int wrapW = Math.max(48, Math.round((prelim.innerW() - 6.0f * prelim.uiScale()) / descSc));
                fullLines = font.split(cleanSimpleDesc, wrapW);
            }
        }
        int maxLines = screen.height >= 320 ? 6 : 5;
        int wantedDescLines = Math.max(1, Math.min(maxLines, fullLines.size()));

        this.geometry = solveDocketBounds(
                screen.width, screen.height, guiScale,
                hotbarLeft, hotbarTop, shopLeft, roleSelectorMinX,
                this.currentRole != null, wantedDescLines, this.currentModifiers.size());
        this.active = this.geometry.visible();
        if (!this.active) {
            return;
        }

        float finalDescSc = TicketArt.crisp(0.75f * this.geometry.uiScale());
        int finalWrapW = Math.max(48, Math.round((this.geometry.innerW() - 6.0f * this.geometry.uiScale()) / finalDescSc));
        if (cleanSimpleDesc != null) {
            fullLines = font.split(cleanSimpleDesc, finalWrapW);
        }

        int cap = this.geometry.roleDescLinesCapacity();
        if (fullLines.size() > cap && cap > 0) {
            List<FormattedCharSequence> fitted = new ArrayList<>(cap);
            for (int i = 0; i < cap - 1; i++) {
                fitted.add(fullLines.get(i));
            }
            fitted.add(truncateSequenceWithEllipsis(font, fullLines.get(cap - 1), finalWrapW));
            this.wrappedRoleDesc = fitted;
            this.roleDescTruncated = true;
        } else {
            this.wrappedRoleDesc = fullLines;
            this.roleDescTruncated = false;
        }

        int maxScroll = this.geometry.maxModifierScroll();
        this.targetModScroll = Mth.clamp(this.targetModScroll, 0.0f, maxScroll);
        this.modScroll = Mth.clamp(this.modScroll, 0.0f, maxScroll);
    }

    private static FormattedCharSequence truncateSequenceWithEllipsis(
            Font font, FormattedCharSequence line, int maxWidth
    ) {
        int ellW = font.width("…");
        int budget = Math.max(8, maxWidth - ellW - 1);
        net.minecraft.network.chat.MutableComponent acc = Component.empty();
        int[] usedW = {0};
        line.accept((idx, style, cp) -> {
            String ch = new String(Character.toChars(cp));
            int cw = font.width(Component.literal(ch).withStyle(style));
            if (usedW[0] + cw > budget) {
                return false;
            }
            usedW[0] += cw;
            acc.append(Component.literal(ch).withStyle(style));
            return true;
        });
        acc.append(Component.literal("…").withStyle(
                net.minecraft.network.chat.Style.EMPTY.withColor(DecoArt.PAPER_INK_MUTED & 0x00FFFFFF)));
        return acc.getVisualOrderText();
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

    static int adjustTrackedRoleMinX(boolean stripManaged, int rawMinX) {
        if (rawMinX >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        // Strip-managed screens report AppleInventoryPlayerStrip's exact outer border; legacy 30x30 head buttons protrude 4px
        return stripManaged ? rawMinX : (rawMinX - 4);
    }

    private static int resolveRoleSelectorMinX(
            LimitedInventoryScreen screen,
            List<? extends Button> shopWidgets,
            Collection<? extends Button> directRoleWidgets
    ) {
        boolean stripManaged = InventoryShopLayoutAccess.isStripManagedScreen(screen);
        int minX = adjustTrackedRoleMinX(
                stripManaged,
                InventoryShopLayoutAccess.minTrackedWidgetLeft(screen, Integer.MAX_VALUE));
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
            if (RoleSeats.kind(w).hasDedicatedPrompt()) {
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

    public boolean isActive() {
        return active && geometry.visible();
    }

    public DocketGeometry currentGeometry() {
        return geometry;
    }

    /** 当前密笺展开进度 {@code [0, 1]}，供商店避让动画与密笺弹簧保持同相联动。 */
    public float currentSlide() {
        return active && geometry.visible() ? Mth.clamp(drawerSlide, 0.0f, 1.0f) : 0.0f;
    }

    public int shopAvoidMinLeft(@Nullable TicketShopLayout baseShop) {
        return active ? solveShopAvoidMinLeft(geometry, baseShop) : 0;
    }

    /**
     * 在本帧背景与商店渲染前推进二阶弹簧与纸张状态，确保身份密笺与商店避让动画零帧差同步。
     */
    public void advanceAnimation(int mouseX, int mouseY) {
        if (!active || !geometry.visible() || animationSteppedThisFrame) {
            return;
        }
        boolean anim = isAnimatedMode();
        long now = Util.getMillis();
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.06f);
        lastFrameMs = now;
        lastStepDt = dt;
        animationSteppedThisFrame = true;

        boolean pointerEngaged = !trayBlockingPointer && isPointerEngagingDrawer(
                geometry, drawerSlide, drawerSlide,
                drawerPinned || pendingLaunchActive, draggingScrollbar, mouseX, mouseY);

        boolean wantOpen;
        if (pointerEngaged) {
            hoverExitSinceMs = -1L;
            wantOpen = true;
        } else if (drawerSlide > 0.03f) {
            if (hoverExitSinceMs < 0L) {
                hoverExitSinceMs = now;
            }
            wantOpen = anim && (now - hoverExitSinceMs < HOVER_EXIT_GRACE_MS);
        } else {
            hoverExitSinceMs = -1L;
            wantOpen = false;
        }

        if (wantOpen && !drawerOpeningDirection && drawerSlide < 0.82f) {
            drawerOpeningDirection = true;
            if (anim && now - lastDrawerSoundMs > 300L) {
                lastDrawerSoundMs = now;
                playPaperSlideSound(true);
            }
        } else if (!wantOpen && drawerOpeningDirection && drawerSlide > 0.28f) {
            drawerOpeningDirection = false;
            if (anim && now - lastDrawerSoundMs > 300L) {
                lastDrawerSoundMs = now;
                playPaperSlideSound(false);
            }
        } else if (wantOpen && drawerSlide <= 0.015f && now - lastDrawerSoundMs > 320L) {
            drawerOpeningDirection = true;
            if (anim) {
                lastDrawerSoundMs = now;
                playPaperSlideSound(true);
            }
        }

        if (LightMotion.enabled()) {
            drawerSlide = Mth.clamp(drawerSlide + dt * (wantOpen ? 6.25f : -8.0f), 0, 1);
            drawerSlideVel = 0;
        } else {
            float[] nextSpring = stepSlideSpring(drawerSlide, drawerSlideVel, wantOpen, dt, anim);
            drawerSlide = nextSpring[0];
            drawerSlideVel = nextSpring[1];
        }
        readingLight = stepReadingLight(readingLight, drawerSlide, drawerSlideVel, wantOpen, dt, anim);

        boolean activePress = pressingRole || pressingTagIndex >= 0 || pendingLaunchActive;
        pressAnim = anim ? DecoArt.approach(pressAnim, activePress ? 1.0f : 0.0f, dt, 26.0f)
                : (activePress ? 1.0f : 0.0f);

        pinAnim = anim
                ? DecoArt.approach(pinAnim, drawerPinned ? 1.0f : 0.0f, dt, 18.0f)
                : (drawerPinned ? 1.0f : 0.0f);
        pinPress = anim
                ? DecoArt.approach(pinPress, 0.0f, dt, 18.0f)
                : 0.0f;

        this.modScroll = anim
                ? DecoArt.approach(this.modScroll, this.targetModScroll, dt, 16.0f)
                : this.targetModScroll;
    }

    private boolean isAnimatedMode() {
        Minecraft mc = Minecraft.getInstance();
        return !ClientVisualPreferences.isLowMotionEnabled()
                && mc != null && mc.options != null
                && mc.options.screenEffectScale().get() > 0.01;
    }

    private PaperPose currentPaperPose() {
        return solvePaperPose(geometry, drawerSlide, drawerSlideVel, isAnimatedMode());
    }

    public boolean isBlockingUnderlyingPointer(double mouseX, double mouseY) {
        if (!active) {
            return false;
        }
        if (draggingScrollbar) {
            return true;
        }
        return isMouseOver(mouseX, mouseY);
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        if (!active) {
            return false;
        }
        PaperPose pose = currentPaperPose();
        return isPointOnPaperOrPinClip(geometry, pose, drawerSlide, mouseX, mouseY, 1.5f);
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
        if (!trayBlockingPointer && tooltipAlpha > 0.03f
                && pendingTooltipLines != null && !pendingTooltipLines.isEmpty()) {
            PaperPose pose = currentPaperPose();
            int[] vis = solveVisibleScreenBounds(pose, geometry.docketW(), geometry.docketH());
            int curRight = vis[0] + vis[2];
            renderCottonTooltip(g, mc.font, sw, sh, curRight, mouseX, mouseY,
                    pendingTooltipAnchorY, pendingTooltipLines, pendingTooltipAccent,
                    tooltipAlpha, geometry.uiScale());
        }
        if (pendingLaunchActive && hostScreen != null && Util.getMillis() >= pendingLaunchAtMs) {
            flushPendingArchiveOpen(hostScreen);
        }
    }

    private static void playPaperSlideSound(boolean pullingOut) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        float pitch = pullingOut ? 1.02f : 0.86f;
        float volume = pullingOut ? 0.14f : 0.10f;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, pitch, volume));
    }

    private void stepAndRenderDocket(GuiGraphics g, int mouseX, int mouseY, boolean overlayPass) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        float sc = geometry.uiScale();
        boolean lightweight = ClientVisualPreferences.isLowMotionEnabled();
        boolean anim = !lightweight && mc.options.screenEffectScale().get() > 0.01;

        if (!animationSteppedThisFrame) {
            advanceAnimation(mouseX, mouseY);
        }
        long now = Util.getMillis();
        float dt = lastStepDt;

        List<Component> nextTooltip = null;
        int nextTooltipAccent = pendingTooltipAccent;
        int nextTooltipAnchorY = pendingTooltipAnchorY;
        liveTagRects.clear();

        float exitAlpha = choreography != null ? choreography.docketAlphaMultiplier() : 1.0f;
        if (exitAlpha <= 0.02f) {
            return;
        }
        PaperPose pose = solvePaperPose(geometry, drawerSlide, drawerSlideVel, anim);
        int dw = geometry.docketW();
        int dh = geometry.docketH();

        boolean canUseArchiveShader = !lightweight && TicketShaders.archiveMaterial() != null;

        int currentHoveredTarget = Integer.MIN_VALUE;
        boolean interactiveContent = !trayBlockingPointer && drawerSlide >= 0.42f;
        float[] localMouse = interactiveContent
                ? screenToPaperLocal(pose, dw, mouseX, mouseY)
                : new float[]{-10000.0f, -10000.0f};
        float localMx = localMouse[0];
        float localMy = localMouse[1];

        boolean overPinClip = interactiveContent && solvePaperclipHitRect(geometry).contains(localMx, localMy);
        pinHover = anim
                ? DecoArt.approach(pinHover, overPinClip ? 1.0f : 0.0f, dt, 18.0f)
                : (overPinClip ? 1.0f : 0.0f);
        float contentMx = overPinClip ? -10000.0f : localMx;
        float contentMy = overPinClip ? -10000.0f : localMy;

        float smoothLight = DecoArt.easeInOutCubic(readingLight);

        g.pose().pushPose();
        if (overlayPass) {
            g.pose().translate(0.0f, 0.0f, 260.0f);
        }
        GuiGeo.pushAlpha(exitAlpha);
        try {
            if (exitAlpha < 0.999f) {
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, exitAlpha);
            }
            // 进入旋转纸张局部坐标系：(0, 0) .. (dw, dh)，右上角锚定在屏幕 (pose.trX, pose.trY)
            g.pose().translate(pose.trX(), pose.trY(), 0.0f);
            if (Math.abs(pose.angleDeg()) > 0.01f) {
                g.pose().mulPose(Axis.ZP.rotationDegrees(pose.angleDeg()));
            }
            g.pose().translate(-dw, 0.0f, 0.0f);

            renderIdentityPaperSheet(
                    g, font, dw, dh, sc, pose,
                    Mth.clamp(drawerSlide, 0.0f, 1.0f),
                    smoothLight, drawerPinned, canUseArchiveShader, lightweight);

            float textReveal = (anim
                    ? DecoArt.easeOutCubic(Mth.clamp((drawerSlide - 0.05f) / 0.36f, 0.0f, 1.0f))
                    : (drawerSlide > 0.05f ? 1.0f : 0.0f)) * exitAlpha;

            if (textReveal > 0.02f) {
                int localPadX = geometry.padX();
                int localInnerW = geometry.innerW();

                if (geometry.hasRoleSection() && currentRole != null) {
                    boolean roleHovered = renderPrimaryRoleOnPaper(
                            g, font, currentRole, localPadX, localInnerW,
                            contentMx, contentMy, dt, sc, textReveal, anim);
                    if (roleHovered) {
                        currentHoveredTarget = -1;
                        if (roleDescTruncated && drawerSlide > 0.80f) {
                            nextTooltip = buildRoleTooltip(currentRole, currentFaction);
                            nextTooltipAccent = RoleArchiveCatalog.waxColorOnPaper(currentRole);
                            float localTopY = geometry.roleTicketY() - geometry.docketY();
                            nextTooltipAnchorY = Math.round(paperLocalToScreen(pose, dw, dw, localTopY)[1]);
                        }
                    }
                }

                if (geometry.hasModifiersSection() && !currentModifiers.isEmpty()) {
                    int hoveredModIdx = renderModifiersOnPaper(
                            g, font, localPadX, localInnerW, dw,
                            contentMx, contentMy, dt, sc, textReveal, smoothLight, pose, anim);
                    if (hoveredModIdx >= 0 && hoveredModIdx < currentModifiers.size()) {
                        currentHoveredTarget = hoveredModIdx;
                        if (drawerSlide > 0.80f) {
                            SREModifier hovMod = currentModifiers.get(hoveredModIdx);
                            nextTooltip = buildModifierTooltip(hovMod);
                            nextTooltipAccent = RoleArchiveCatalog.waxColorOnPaper(hovMod);
                            int tagStep = geometry.modifierTagH() + geometry.modifierTagGap();
                            float localTagY = (geometry.modifiersViewportY() - geometry.docketY())
                                    + hoveredModIdx * tagStep - modScroll;
                            nextTooltipAnchorY = Math.round(paperLocalToScreen(pose, dw, dw, localTagY)[1]);
                        }
                    }
                }
            }

            // 左上角交互式拉丝黄铜回形针（始终绘于信笺表层之上，随固定/取消固定物理夹持与抬起）
            if (drawerSlide > 0.08f) {
                float clipAlpha = Mth.clamp((drawerSlide - 0.08f) / 0.28f, 0.0f, 1.0f);
                drawInteractiveTopLeftPaperclip(
                        g, solvePaperclipCenterX(geometry), sc,
                        pinAnim, pinHover, pinPress,
                        Math.max(0.32f, smoothLight), clipAlpha);
            }

            if (overPinClip) {
                currentHoveredTarget = -2;
                if (drawerSlide > 0.72f) {
                    nextTooltip = buildPinTooltip(drawerPinned);
                    nextTooltipAccent = drawerPinned ? DecoArt.BRASS_MID : DecoArt.PAPER_INK_SEPIA;
                    nextTooltipAnchorY = Math.round(paperLocalToScreen(pose, dw, dw, 2.0f * sc)[1]);
                }
            }
            g.flush();
        } finally {
            GuiGeo.popAlpha();
            g.pose().popPose();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.enableDepthTest();
        }

        // 屏幕左边框压边暗影：当纸张斜插在左边缘后方时，在 x = 0..3.5px 处投下柔和夹缝阴影，增强“从屏幕边缘后方抽出”的真实纵深感
        if (drawerSlide < 0.88f) {
            renderBezelPocketLipShadow(g, pose, dw, dh, sc, 1.0f - Mth.clamp(drawerSlide / 0.88f, 0.0f, 1.0f));
        }

        if (currentHoveredTarget != Integer.MIN_VALUE && currentHoveredTarget != lastHoveredTargetId) {
            if (anim && drawerSlide > 0.82f && now - lastItemHoverSoundMs > 110L) {
                lastItemHoverSoundMs = now;
                float hoverPitch = currentHoveredTarget == -2 ? 1.68f
                        : (currentHoveredTarget == -1 ? 1.42f : 1.56f);
                mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.UI_BUTTON_CLICK.value(),
                        hoverPitch,
                        0.045f));
            }
        }
        lastHoveredTargetId = currentHoveredTarget;

        if (nextTooltip != null) {
            pendingTooltipLines = nextTooltip;
            pendingTooltipAccent = nextTooltipAccent;
            pendingTooltipAnchorY = nextTooltipAnchorY;
            tooltipAlpha = anim ? DecoArt.approach(tooltipAlpha, 1.0f, dt, 14.0f) : 1.0f;
        } else {
            tooltipAlpha = anim ? DecoArt.approach(tooltipAlpha, 0.0f, dt, 16.0f) : 0.0f;
            if (tooltipAlpha <= 0.02f) {
                pendingTooltipLines = null;
            }
        }
    }

    /** 在屏幕左边缘 x=0 纸张穿出处叠绘柔和夹缝压影，强化纸张斜藏于屏幕边框下的物理层次。 */
    private static void renderBezelPocketLipShadow(
            GuiGraphics g, PaperPose pose, int dw, int dh, float sc, float strength
    ) {
        if (strength <= 0.02f) {
            return;
        }
        int[] vis = solveVisibleScreenBounds(pose, dw, dh);
        if (vis[2] <= 0 || vis[3] <= 2 || vis[0] > 1) {
            return;
        }
        float bandW = Math.max(2.5f, 3.8f * sc);
        float y0 = vis[1] + 0.5f;
        float y1 = vis[1] + vis[3] - 0.5f;
        if (y1 <= y0 + 2.0f) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 264.0f);
        try {
            GuiGeo geo = GuiGeo.begin(g);
            geo.rectH(0.0f, y0, bandW, y1,
                    DecoArt.a(0xFF040201, 0.36f * strength),
                    DecoArt.a(0xFF040201, 0.0f));
            geo.end();
        } finally {
            g.pose().popPose();
        }
    }

    /**
     * 绘制一体式棉浆身份信笺本体（在局部纸面坐标 {@code (0, 0) .. (w, h)} 内渲染）：
     * 含屏幕光向多级柔化投影、微错位底衬副页、毛边棉浆主信笺、淡淡阵营底纹水印、右上角阵营火漆印鉴与黄铜回形曲别针。
     */
    private void renderIdentityPaperSheet(
            GuiGraphics g,
            Font font,
            int w,
            int h,
            float sc,
            PaperPose pose,
            float slide01,
            float lightPower,
            boolean pinned,
            boolean useArchiveShader,
            boolean lightweight
    ) {
        int primaryWax = currentRole != null
                ? RoleArchiveCatalog.waxColorOnPaper(currentRole)
                : (!currentModifiers.isEmpty()
                ? RoleArchiveCatalog.waxColorOnPaper(currentModifiers.getFirst())
                : DecoArt.BRASS_MID);

        // 将屏幕空间右下方平行光源投影偏移逆旋转至局部纸面坐标系，确保纸张转动时阴影方向始终稳定自然
        float rad = pose.angleDeg() * Mth.DEG_TO_RAD;
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        float lift = pose.shadowLift();
        float screenShX = (1.6f + 2.4f * lift) * sc;
        float screenShY = (2.2f + 3.2f * lift) * sc;
        float localShX = screenShX * cos + screenShY * sin;
        float localShY = -screenShX * sin + screenShY * cos;

        GuiGeo underGeo = GuiGeo.begin(g);
        if (lightweight) {
            float[] shPoly = RailArt.chamfer(1.2f * sc, 1.5f * sc, w, h, 1.8f * sc);
            underGeo.convexV(shPoly, 1.5f * sc, h + 1.5f * sc, 0x3E000000, 0x3E000000);
            underGeo.end();
        } else {
            for (int i = 4; i >= 1; i--) {
                float sp = i * 1.45f * sc * (0.75f + 0.35f * lift);
                float ox = localShX * (0.45f + 0.22f * i);
                float oy = localShY * (0.45f + 0.22f * i);
                float[] shPoly = RailArt.chamfer(-sp * 0.35f + ox, -sp * 0.30f + oy,
                        w + sp * 0.85f, h + sp * 0.85f, (2.2f + i * 0.7f) * sc);
                float a = (0.145f - i * 0.024f) * (0.80f + 0.20f * lift);
                underGeo.convexV(shPoly, oy, h + sp + oy,
                        DecoArt.a(0xFF070402, a * 0.82f),
                        DecoArt.a(0xFF030201, a * 1.15f));
            }
            underGeo.end();

            // 微错位茶褐底衬副页（同步乘以受光系数，避免关灯态比主纸更亮）
            g.pose().pushPose();
            try {
                g.pose().translate(w * 0.5f, h * 0.5f, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(-1.85f - 0.65f * (1.0f - slide01)));
                g.pose().translate(-w * 0.5f + 1.1f * sc, -h * 0.5f + 1.5f * sc, 0.0f);
                int plyTop = DecoArt.mix(0xFFC2B59F, 0xFFE2CFA9, 0.25f + 0.75f * lightPower);
                int plyBot = DecoArt.mix(0xFFB3A48D, 0xFFCEB88E, 0.25f + 0.75f * lightPower);
                GuiGeo plyGeo = GuiGeo.begin(g);
                DecoArt.softChamferBox(plyGeo, 0.5f * sc, 0.5f * sc, w - 0.5f * sc, h - 0.5f * sc, 1.4f * sc,
                        (0xF6 << 24) | (plyTop & 0x00FFFFFF),
                        (0xF8 << 24) | (plyBot & 0x00FFFFFF),
                        DecoArt.a(0xFF7B5F36, 0.60f), 0.96f);
                plyGeo.end();
            } finally {
                g.pose().popPose();
            }
        }

        // 主棉浆身份信笺（docket 模式下使用窄双线细框 <= 3.3px，彻底告别雕花穿字与书脊压暗）
        ArchiveMaterial.DocketLight light = useArchiveShader ? new ArchiveMaterial.DocketLight(w, h, lightPower) : null;
        if (light != null) {
            light.draw(g, ArchiveMaterial.DOSSIER_SHEET,
                    -2.8f, -2.8f, w + 5.6f, h + 5.6f,
                    0.28f, DecoArt.a(0xFFFFFFFF, 0.99f));
        } else {
            GuiGeo sheetGeo = GuiGeo.begin(g);
            int topPaper = lightweight ? DecoArt.PAPER_TOP : DecoArt.mix(0xFFDAD0BE, DecoArt.PAPER_TOP, lightPower);
            int botPaper = lightweight ? DecoArt.PAPER_BOT : DecoArt.mix(0xFFCFC3AE, DecoArt.PAPER_BOT, lightPower);
            DecoArt.softChamferBox(sheetGeo, 0.0f, 0.0f, w, h, 1.6f * sc,
                    DecoArt.a(topPaper, 0.98f),
                    DecoArt.a(botPaper, 0.99f),
                    DecoArt.a(DecoArt.PAPER_RULE, 0.84f), 1.0f);
            float in = 2.6f * sc;
            sheetGeo.outline(RailArt.chamfer(in, in, w - in * 2.0f, h - in * 2.0f, 1.2f * sc),
                    0.50f, DecoArt.a(DecoArt.PAPER_RULE, 0.46f));
            sheetGeo.end();
        }

        // 若携带随身词条，在纸张内侧右缘嵌入一枚平齐金边词条暗标（绝不伸出纸外撞击商店框）
        if (!currentModifiers.isEmpty()) {
            int modWax = RoleArchiveCatalog.waxColorOnPaper(currentModifiers.getFirst());
            float ribY = Math.min(h - 14.0f * sc, 26.5f * sc);
            float ribH = 5.6f * sc;
            int ribCol = DecoArt.mix(modWax, 0xFFFFEAB8, 0.12f + 0.24f * lightPower);
            GuiGeo ribGeo = GuiGeo.begin(g);
            ribGeo.rect(w - 2.6f * sc, ribY, w - 0.6f * sc, ribY + ribH, DecoArt.a(ribCol, 0.88f));
            ribGeo.end();
        }

        // 信笺底纹浅印阵营暗记水印与折信横痕
        if (!lightweight && currentRole != null && slide01 > 0.12f) {
            ResourceLocation wmSp = RoleArchiveCatalog.factionSpriteFor(currentRole);
            if (wmSp != null) {
                float wmAlpha = 0.052f * Mth.clamp((slide01 - 0.12f) / 0.55f, 0.0f, 1.0f);
                float wmH = Mth.clamp(Math.min(w, h) * 0.44f, 34.0f, 68.0f);
                DecoArt.factionEmblemTinted(g, wmSp, RoleArchiveCatalog.factionTextureFor(currentRole),
                        w * 0.54f, h * 0.60f, wmH,
                        0.46f, 0.35f, 0.21f, wmAlpha);
            }
        }

        float foldY = geometry.hasRoleSection()
                ? (geometry.roleBriefingY() - geometry.docketY() - 1.5f * sc)
                : (h * 0.36f);
        if (!lightweight) {
            GuiGeo creaseGeo = GuiGeo.begin(g);
            creaseGeo.rectV(3.5f * sc, foldY - 2.0f * sc, w - 3.5f * sc, foldY,
                    DecoArt.a(0xFF6B5332, 0.0f), DecoArt.a(0xFF564023, 0.085f));
            creaseGeo.rectV(3.5f * sc, foldY, w - 3.5f * sc, foldY + 1.5f * sc,
                    DecoArt.a(0xFFFFFCF4, 0.22f), DecoArt.a(0xFFFFFCF4, 0.0f));
            creaseGeo.end();
        }

        // 右上角立体阵营火漆印鉴（未固定斜藏左缘时作为露角视觉锚点；交互式黄铜回形针位于左上角）
        float sealDia = Mth.clamp(15.6f * sc, 12.0f, 22.8f);
        float sealCx = w - 12.8f * sc;
        float sealCy = 13.2f * sc;
        int litWax = DecoArt.mix(primaryWax, DecoArt.BRASS_HI, 0.08f + lightPower * 0.18f);
        if (light != null) {
            light.draw(g, ArchiveMaterial.WAX_SEAL,
                    sealCx - sealDia * 0.5f, sealCy - sealDia * 0.5f,
                    sealDia, sealDia, 0.0f, DecoArt.a(litWax, 0.98f));
        } else {
            GuiGeo sg = GuiGeo.begin(g);
            sg.disc(sealCx + 0.6f * sc, sealCy + 0.8f * sc, sealDia * 0.48f, DecoArt.a(0xFF1A0F08, 0.35f));
            sg.disc(sealCx, sealCy, sealDia * 0.46f, DecoArt.a(litWax, 0.96f));
            sg.ring(sealCx, sealCy, sealDia * 0.33f, sealDia * 0.40f, DecoArt.a(DecoArt.BRASS_HI, 0.52f));
            sg.end();
        }
        if (currentRole != null) {
            ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(currentRole);
            if (sp != null) {
                DecoArt.factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(currentRole),
                        sealCx, sealCy, sealDia * 0.56f, 0.96f);
            }
        } else if (!currentModifiers.isEmpty()) {
            GuiGeo mg = GuiGeo.begin(g);
            DecoArt.modifierSigil(mg, sealCx, sealCy, sealDia * 0.28f,
                    currentModifiers.getFirst(), DecoArt.INK_BRIGHT, 0.95f);
            mg.end();
        }

        // 静止露角态：在可见纸角内印制克制的「身份」微标，展开时平滑淡出，彻底解决露角不可发现问题
        if (slide01 < 0.40f) {
            float hintAlpha = 1.0f - Mth.clamp(slide01 / 0.32f, 0.0f, 1.0f);
            Component drawerHint = Component.translatable("inventory.habitrain_core.crew_docket.drawer_hint");
            float dhSc = TicketArt.crisp(0.56f * sc);
            float dhW = font.width(drawerHint) * dhSc;
            float belowSealY = sealCy + sealDia * 0.52f + 1.6f * sc;
            float belowSealX = w - 3.2f * sc - dhW;
            float[] screenCheck = paperLocalToScreen(pose, w, belowSealX, belowSealY + 6.0f * dhSc);
            int hintInk = DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_TITLE, primaryWax, 0.35f), 0.92f * hintAlpha);
            if (screenCheck[0] >= 1.5f) {
                DecoArt.scaled(g, font, drawerHint, belowSealX, belowSealY, dhSc, hintInk, false);
            } else {
                float topTipX = w - 3.0f * sc - dhW;
                float[] topCheck = paperLocalToScreen(pose, w, topTipX, 2.5f * sc);
                if (topCheck[0] >= 1.0f) {
                    DecoArt.scaled(g, font, drawerHint, topTipX, 2.2f * sc, dhSc, hintInk, false);
                }
            }
        }

        // 无主角色仅词条时的顶部眉题补齐（避让左上角回形针与右上角火漆，自适应分级零截断省略号）
        if (!geometry.hasRoleSection() && slide01 > 0.08f) {
            float ebAlpha = DecoArt.easeOutCubic(Mth.clamp((slide01 - 0.08f) / 0.35f, 0.0f, 1.0f));
            float ebStartX = solveHeaderEyebrowStartX(geometry);
            float ebSc = TicketArt.crisp(0.58f * sc);
            float avail = Math.max(24.0f, (w - solveHeaderRightReserve(geometry)) - ebStartX);
            String ebStr = selectFittingHeaderEyebrow(
                    font::width,
                    null,
                    Component.translatable("inventory.habitrain_core.crew_docket.eyebrow").getString(),
                    Component.translatable("inventory.habitrain_core.crew_docket.pinned").getString(),
                    pinned,
                    (int) Math.floor(avail / ebSc));
            int ebArgb = DecoArt.a(DecoArt.PAPER_INK_SEPIA, 0.92f * ebAlpha);
            if (NocturnalMotion.isSafeTextAlpha(ebArgb) && !ebStr.isEmpty()) {
                DecoArt.scaled(g, font, Component.literal(ebStr),
                        ebStartX, 6.2f * sc, ebSc, ebArgb, false);
            }
        }
    }

    /**
     * 绘制左上角交互式拉丝黄铜回形针：
     * <ul>
     *   <li>固定态（{@code pinAnim = 1}）：稳妥夹持于信笺左上顶边（{@code -7.5°}），泛起温润拉丝暖金与亮白高光脊，
     *       纸边处投下紧贴咬纸暗影，明确表达“已固定常显”；</li>
     *   <li>未固定态（{@code pinAnim = 0}）：向上松开微抬并外倾（{@code -22°}），金属色转为低饱和做旧古铜并拉远投影，
     *       悬停时浮现柔和象牙黄铜触控晕环并轻微下倾示意可点击夹紧。</li>
     * </ul>
     */
    private static void drawInteractiveTopLeftPaperclip(
            GuiGraphics g,
            float cx,
            float sc,
            float pinAnim,
            float hover,
            float press,
            float glow,
            float alpha
    ) {
        if (alpha <= 0.02f) {
            return;
        }
        float p = DecoArt.easeOutCubic(Mth.clamp(pinAnim, 0.0f, 1.0f));
        float hoverPreview = (1.0f - p) * hover;

        float cw = 5.4f * sc;
        float ch = 14.4f * sc;
        float wire = Math.max(0.75f, 0.90f * sc);
        float angleDeg = Mth.lerp(p, -22.0f + 5.5f * hoverPreview, -7.5f) + 2.2f * press;
        float topY = Mth.lerp(p, -4.8f + 0.9f * hoverPreview, -2.3f) * sc + 1.0f * press * sc;

        int mutedBrass = DecoArt.mix(0xFF8C7A60, DecoArt.BRASS_MID, 0.24f + 0.50f * hover);
        int pinnedBrass = DecoArt.mix(DecoArt.BRASS_BRIGHT, 0xFFFFEAB0, 0.28f + 0.24f * glow + 0.22f * hover);
        int brassMain = DecoArt.mix(mutedBrass, pinnedBrass, p);

        int mutedSpec = DecoArt.mix(0xFFBBA888, DecoArt.BRASS_HI, 0.30f + 0.50f * hover);
        int pinnedSpec = DecoArt.mix(DecoArt.BRASS_HI, 0xFFFFFBE6, 0.42f + 0.25f * glow + 0.20f * hover);
        int brassSpec = DecoArt.mix(mutedSpec, pinnedSpec, p);

        int brassInner = DecoArt.mix(0xFF6B5B46, DecoArt.BRASS_DARK, p);
        float clipAlpha = alpha * Mth.lerp(p, 0.80f + 0.20f * hover, 0.98f);

        // 1) 悬停交互触控光晕（画在纸面左上角，明确提示可点击固定/取消固定）
        if (hover > 0.02f) {
            float haloCy = Math.max(5.2f * sc, topY + ch * 0.56f);
            float haloR = 6.6f * sc;
            int ringCol = DecoArt.mix(DecoArt.PAPER_RULE, DecoArt.BRASS_BRIGHT, p * 0.7f + 0.3f * hover);
            GuiGeo hvGeo = GuiGeo.begin(g);
            hvGeo.disc(cx, haloCy, haloR, haloR,
                    DecoArt.a(0xFFFFFAF0, 0.46f * hover * alpha),
                    DecoArt.a(0xFFF3E4C2, 0.14f * hover * alpha));
            hvGeo.ring(cx, haloCy, haloR - 0.55f, haloR + 0.15f,
                    DecoArt.a(ringCol, 0.58f * hover * alpha));
            hvGeo.end();
        }

        // 2) 固定态在纸顶边处补一枚细微的金属压纸阴影，强化真实夹持纵深
        if (p > 0.20f) {
            GuiGeo biteGeo = GuiGeo.begin(g);
            biteGeo.rectV(cx - cw * 0.62f, -0.2f * sc, cx + cw * 0.62f, 1.8f * sc,
                    DecoArt.a(0xFF281A0B, 0.24f * p * alpha),
                    DecoArt.a(0xFF281A0B, 0.0f));
            biteGeo.end();
        }

        // 3) 拉丝黄铜双环回形针本体（经典 Gem 双折曲别针造型）
        g.pose().pushPose();
        try {
            g.pose().translate(cx, topY + ch * 0.36f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(angleDeg));
            g.pose().translate(0.0f, -ch * 0.36f, 0.0f);

            GuiGeo geo = GuiGeo.begin(g);
            float rOut = cw * 0.5f;
            float shX = (0.55f + 1.10f * (1.0f - p)) * sc;
            float shY = (0.70f + 1.35f * (1.0f - p)) * sc;
            float shA = (0.26f * p + 0.13f * (1.0f - p)) * alpha;
            float shStartY = Math.max(rOut, -topY + 0.6f * sc);

            // 纸面投影（固定时紧贴，松开时拉远柔化，且严格仅落在纸面以内）
            if (ch - rOut > shStartY) {
                geo.line(-rOut + shX, shStartY + shY, -rOut + shX, ch - rOut + shY, wire * 1.28f,
                        DecoArt.a(0xFF24170A, shA));
            }
            if (ch * 0.78f > shStartY) {
                geo.line(rOut + shX, shStartY + shY, rOut + shX, ch * 0.78f + shY, wire * 1.28f,
                        DecoArt.a(0xFF24170A, shA));
            }
            geo.arc(shX, ch - rOut + shY, rOut - wire * 0.5f, rOut + wire * 0.5f, 1.0f,
                    0.0f, Mth.PI, DecoArt.a(0xFF24170A, shA), DecoArt.a(0xFF24170A, shA * 0.85f));

            // 顶部跨边外弯环（绕过信笺顶缘）
            geo.arc(0.0f, rOut, rOut - wire * 0.5f, rOut + wire * 0.5f, 1.0f,
                    Mth.PI, Mth.TWO_PI, DecoArt.a(brassMain, clipAlpha), DecoArt.a(brassSpec, clipAlpha));
            // 左侧主长边
            geo.line(-rOut, rOut, -rOut, ch - rOut, wire, DecoArt.a(brassMain, clipAlpha));
            // 底部回折圆弧
            geo.arc(0.0f, ch - rOut, rOut - wire * 0.5f, rOut + wire * 0.5f, 1.0f,
                    0.0f, Mth.PI, DecoArt.a(brassMain, clipAlpha), DecoArt.a(brassSpec, clipAlpha * 0.94f));
            // 右侧受光长边（带金属拉丝高光）
            geo.line(rOut, rOut, rOut, ch - rOut, wire, DecoArt.a(brassSpec, clipAlpha));

            // 内部二次弯折细环（精确同心衔接左右内丝，还原真实 Gem 回形针金属弯折）
            float innerTopY = rOut + 2.2f * sc;
            float innerBotY = ch - rOut - 1.4f * sc;
            float innerR = cw * 0.28f;
            float innerWire = wire * 0.82f;
            geo.arc(0.0f, innerTopY, Math.max(0.35f, innerR - innerWire * 0.5f), innerR + innerWire * 0.5f, 1.0f,
                    Mth.PI, Mth.TWO_PI, DecoArt.a(brassInner, clipAlpha * 0.86f), DecoArt.a(brassMain, clipAlpha * 0.88f));
            geo.line(-innerR, innerTopY, -innerR, innerBotY, innerWire,
                    DecoArt.a(brassInner, clipAlpha * 0.86f));
            geo.line(innerR, innerTopY, innerR, innerTopY + (innerBotY - innerTopY) * 0.68f, innerWire * 0.92f,
                    DecoArt.a(brassMain, clipAlpha * 0.84f));

            // 固定态或悬停态下的精细金属高光脊线
            float specStrength = Math.max(p * (0.52f + 0.30f * glow), hover * 0.45f);
            if (specStrength > 0.04f) {
                geo.line(rOut - 0.12f * sc, rOut + 0.8f * sc, rOut - 0.12f * sc, ch - rOut - 0.8f * sc,
                        wire * 0.36f, DecoArt.a(0xFFFFFDF0, specStrength * alpha));
                geo.arc(0.0f, rOut, rOut - wire * 0.18f, rOut + wire * 0.22f, 1.0f,
                        Mth.PI * 1.15f, Mth.PI * 1.85f,
                        DecoArt.a(0xFFFFFDF0, specStrength * 0.85f * alpha),
                        DecoArt.a(0xFFFFFDF0, specStrength * 0.55f * alpha));
            }
            geo.end();
        } finally {
            g.pose().popPose();
        }
    }

    /**
     * 在信笺局部坐标系内直接排印主职业抬头、道具徽章与横线职责正文（无套娃底框，呈现纯粹信笺阅读感）。
     */
    private boolean renderPrimaryRoleOnPaper(
            GuiGraphics g,
            Font font,
            SRERole role,
            int localIx,
            int localIw,
            float localMx,
            float localMy,
            float dt,
            float sc,
            float textAlpha,
            boolean anim
    ) {
        int ty = geometry.roleTicketY() - geometry.docketY();
        int th = geometry.roleTicketH();
        int by = geometry.roleBriefingY() - geometry.docketY();
        int bh = geometry.roleBriefingH();
        int totalRoleH = (by + bh) - ty;

        boolean overRole = inLocalRect(localMx, localMy, localIx - 2, ty - 1, localIw + 4, totalRoleH + 2);
        this.roleHover = anim
                ? DecoArt.approach(this.roleHover, overRole ? 1.0f : 0.0f, dt, 16.0f)
                : (overRole ? 1.0f : 0.0f);
        float rHv = this.roleHover;

        boolean rolePressed = pressingRole || (pendingLaunchActive && pendingLaunchRole != null);
        float localPress = rolePressed ? pressAnim : 0.0f;
        float pressOffsetY = localPress * 0.9f * sc;

        boolean burgundy = RoleArchiveCatalog.isPullmanBurgundyTicket(role);
        int wax = RoleArchiveCatalog.waxColorOnPaper(role);
        int accentInk = burgundy ? 0xFF6B1E26 : wax;

        g.pose().pushPose();
        try {
            if (Math.abs(pressOffsetY) > 0.01f) {
                g.pose().translate(0.0f, pressOffsetY, 0.0f);
            }

            // 悬停时整段职责区浮现柔和暖象牙纸光与左侧火漆竖栏线
            if (rHv > 0.02f) {
                GuiGeo hlGeo = GuiGeo.begin(g);
                DecoArt.softChamferBox(hlGeo,
                        localIx - 2.2f * sc, ty - 1.0f * sc,
                        localIw + 4.4f * sc, totalRoleH + 1.5f * sc,
                        2.0f * sc,
                        DecoArt.a(0xFFFFFCF2, 0.34f * rHv * textAlpha),
                        DecoArt.a(0xFFF6E9CD, 0.26f * rHv * textAlpha),
                        DecoArt.a(accentInk, 0.24f * rHv * textAlpha),
                        textAlpha);
                hlGeo.rectV(localIx - 2.0f * sc, ty + 2.0f * sc,
                        localIx - 0.6f * sc, by + bh - 2.5f * sc,
                        DecoArt.a(accentInk, 0.78f * rHv * textAlpha),
                        DecoArt.a(DecoArt.BRASS_MID, 0.52f * rHv * textAlpha));
                hlGeo.end();
            }

            // 预留左上角交互回形针与右上角火漆印鉴的安全净空
            float rightSealReserve = solveHeaderRightReserve(geometry);
            float headerRightX = Math.max(localIx + 36.0f, (geometry.docketW() - rightSealReserve));
            float eyebrowStartX = solveHeaderEyebrowStartX(geometry);

            // 1) 顶部编号与密笺眉题（避让左上角回形针，按可用净宽自动降级文案，彻底消除「已...」截断省略号）
            String serial = RoleArchiveCatalog.serialCode(RoleArchiveCatalog.safeIdentifierString(role));
            float ebSc = TicketArt.crisp(0.55f * sc);
            float ebAvail = Math.max(24.0f, headerRightX - eyebrowStartX);
            String ebStr = selectFittingHeaderEyebrow(
                    font::width,
                    serial,
                    Component.translatable("inventory.habitrain_core.crew_docket.eyebrow").getString(),
                    Component.translatable("inventory.habitrain_core.crew_docket.pinned").getString(),
                    drawerPinned,
                    (int) Math.floor(ebAvail / ebSc));
            int ebCol = DecoArt.a(drawerPinned
                    ? DecoArt.mix(DecoArt.PAPER_INK_TITLE, accentInk, 0.55f)
                    : DecoArt.PAPER_INK_SEPIA, 0.92f * textAlpha);
            if (NocturnalMotion.isSafeTextAlpha(ebCol) && !ebStr.isEmpty()) {
                DecoArt.scaled(g, font, Component.literal(ebStr),
                        eyebrowStartX, ty + 0.5f * sc, ebSc, ebCol, false);
            }

            // 2) 左侧圆形细线徽章托座 + 代表物品（全程一致渲染，杜绝半途由纹章硬闪切为 3D 物品）
            float bodyTopY = ty + 7.6f * sc;
            float bodyBandH = Math.max(15.0f * sc, (ty + th) - bodyTopY);
            float medR = Math.min(7.8f * sc, bodyBandH * 0.46f);
            float medCx = localIx + medR + 0.5f * sc;
            float medCy = bodyTopY + bodyBandH * 0.5f;

            GuiGeo medGeo = GuiGeo.begin(g);
            medGeo.disc(medCx, medCy, medR,
                    DecoArt.a(DecoArt.mix(0xFFEBDDC0, 0xFFFFF8E8, rHv), 0.72f * textAlpha));
            medGeo.ring(medCx, medCy, medR - 0.55f, medR + 0.15f,
                    DecoArt.a(DecoArt.mix(DecoArt.PAPER_RULE, accentInk, 0.35f + 0.45f * rHv), 0.68f * textAlpha));
            medGeo.diamond(medCx, medCy - medR, 0.9f * sc, 0.9f * sc,
                    DecoArt.a(accentInk, (0.55f + 0.35f * rHv) * textAlpha));
            medGeo.end();

            ItemStack sig = RoleArchiveCatalog.signatureItemFor(role);
            if (!sig.isEmpty()) {
                float itemSc = (medR / 9.4f) * (1.0f + 0.07f * rHv);
                float liftY = -0.6f * rHv * sc;
                g.pose().pushPose();
                try {
                    g.pose().translate(medCx - 8.0f * itemSc, medCy - 8.0f * itemSc + liftY, 0.0f);
                    g.pose().scale(itemSc, itemSc, 1.0f);
                    g.renderItem(sig, 0, 0);
                } finally {
                    g.pose().popPose();
                }
            } else {
                ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(role);
                if (sp != null) {
                    DecoArt.factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(role),
                            medCx, medCy, medR * 1.25f, textAlpha);
                }
            }

            // 3) 角色大标题与阵营基线（Scale 2 下自动升至 1.5x 字阶，拉开主标题与正文层级）
            float titleX = medCx + medR + 4.2f * sc;
            float titleAvailW = Math.max(24.0f, headerRightX - titleX);
            Component roleName = Component.literal(RoleUtils.getRoleName(role).getString())
                    .withStyle(ChatFormatting.BOLD);
            float nameSc = TicketArt.crisp((localIw < Math.round(118 * sc) ? 0.84f : 1.02f) * sc);
            int titleInk = burgundy
                    ? DecoArt.mix(DecoArt.PAPER_INK_TITLE, 0xFF5A161E, 0.62f)
                    : DecoArt.PAPER_INK_TITLE;
            DecoArt.scaled(g, font, TicketArt.fit(font, roleName, titleAvailW / nameSc),
                    titleX, bodyTopY + 0.8f * sc, nameSc, DecoArt.a(titleInk, textAlpha), false);

            Component factionComp = currentFaction != null
                    ? Component.translatable(currentFaction.translationKey())
                    : Component.literal(RoleArchiveCatalog.factionLabel(role).getString());
            float subSc = TicketArt.crisp(0.63f * sc);
            float subY = bodyTopY + bodyBandH - 7.8f * subSc - 1.0f * sc;
            GuiGeo pipGeo = GuiGeo.begin(g);
            pipGeo.diamond(titleX + 1.8f * sc, subY + 3.8f * subSc, 1.45f * sc, 1.45f * sc,
                    DecoArt.a(accentInk, 0.90f * textAlpha));
            // 抬头与职责正文之间的古典钢笔分隔细线
            float ruleY = by - 1.6f * sc;
            DecoArt.softOrnateRule(pipGeo, localIx, localIx + localIw, ruleY,
                    DecoArt.PAPER_RULE, accentInk, (0.58f + 0.24f * rHv) * textAlpha, false);
            pipGeo.end();

            int factionInk = DecoArt.mix(DecoArt.PAPER_INK_SEPIA, accentInk, 0.52f);
            float facTextX = titleX + 5.0f * sc;
            DecoArt.scaled(g, font, TicketArt.fit(font, factionComp, Math.max(18.0f, headerRightX - facTextX) / subSc),
                    facTextX, subY, subSc, DecoArt.a(factionInk, 0.94f * textAlpha), false);

            // 4) 信笺横格线与职责正文行文
            float descSc = TicketArt.crisp(0.75f * sc);
            float lineY = by + Math.max(3.5f, 4.2f * sc);
            int stepY = geometry.descLineStep();
            int lineCount = Math.max(wrappedRoleDesc.size(), Math.min(2, geometry.roleDescLinesCapacity()));

            GuiGeo ruleLines = GuiGeo.begin(g);
            int ruledInk = DecoArt.a(DecoArt.PAPER_RULE, 0.14f * textAlpha);
            for (int i = 0; i < lineCount; i++) {
                float ry = lineY + i * stepY + 7.6f * descSc;
                if (ry < by + bh - 8.5f * sc) {
                    ruleLines.rect(localIx + 1.0f * sc, ry, localIx + localIw - 1.0f * sc, ry + 0.55f, ruledInk);
                }
            }
            ruleLines.end();

            int bodyCol = DecoArt.a(DecoArt.PAPER_INK_BODY, textAlpha);
            for (int i = 0; i < wrappedRoleDesc.size(); i++) {
                g.pose().pushPose();
                try {
                    g.pose().translate(localIx + 2.0f * sc, lineY + i * stepY, 0.0f);
                    g.pose().scale(descSc, descSc, 1.0f);
                    g.drawString(font, wrappedRoleDesc.get(i), 0, 0, bodyCol, false);
                } finally {
                    g.pose().popPose();
                }
            }

            // 5) 底部左缘未固定态回形针引导 + 右下角高对比翻阅详卷印记
            Component keyComp = Component.keybind("key." + org.agmas.noellesroles.Noellesroles.MOD_ID + ".role_intro");
            Component jumpHint = Component.translatable(
                    rHv > 0.4f
                            ? "inventory.habitrain_core.crew_docket.archive_hint_hover"
                            : "inventory.habitrain_core.crew_docket.archive_hint",
                    keyComp);
            float hintSc = TicketArt.crisp(0.58f * sc);
            Component fittedHint = TicketArt.fit(font, jumpHint, (localIw - 8.0f * sc) / hintSc);
            float hintW = font.width(fittedHint) * hintSc;
            float hintX = localIx + localIw - 1.5f * sc - hintW;
            float hintY = by + bh - 8.5f * sc;
            GuiGeo ulGeo = GuiGeo.begin(g);
            DecoArt.taperedHorizQuad(ulGeo, hintX - 0.8f * sc, hintX + hintW + 0.8f * sc,
                    hintY + 8.2f * hintSc, 0.30f + 0.14f * rHv, accentInk, (0.28f + 0.54f * rHv) * textAlpha);
            ulGeo.end();
            int hintCol = DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_SEPIA, accentInk, 0.46f + 0.54f * rHv), textAlpha);
            DecoArt.scaled(g, font, fittedHint, hintX, hintY, hintSc, hintCol, false);

            if (!drawerPinned) {
                Component pinHint = Component.translatable("inventory.habitrain_core.crew_docket.pin_hint");
                float pinW = font.width(pinHint) * hintSc;
                if (hintX - localIx >= pinW + 6.0f * sc) {
                    DecoArt.scaled(g, font, pinHint, localIx + 1.0f * sc, hintY, hintSc,
                            DecoArt.a(DecoArt.PAPER_INK_SEPIA, (0.72f + 0.20f * rHv) * textAlpha), false);
                }
            }
        } finally {
            g.pose().popPose();
        }
        return overRole;
    }

    /**
     * 在信笺下半部绘制穿孔撕票线与附挂词条签条（旋转角度接近 0° 时启用硬件像素剪裁，旋转途中走局部软边界过渡，彻底杜绝斜角硬切）。
     */
    private int renderModifiersOnPaper(
            GuiGraphics g,
            Font font,
            int localIx,
            int localIw,
            int docketW,
            float localMx,
            float localMy,
            float dt,
            float sc,
            float textAlpha,
            float lightPower,
            PaperPose pose,
            boolean anim
    ) {
        int hy = geometry.modifiersHeaderY() - geometry.docketY();
        int vy = geometry.modifiersViewportY() - geometry.docketY();
        int vh = geometry.modifiersViewportH();
        int tagH = geometry.modifierTagH();
        int gap = geometry.modifierTagGap();

        GuiGeo rg = GuiGeo.begin(g);
        int perfCol = DecoArt.a(DecoArt.PAPER_RULE, 0.48f * textAlpha);
        for (float px = localIx; px < localIx + localIw - 1.0f * sc; px += 3.8f * sc) {
            rg.rect(px, hy + 1.8f * sc, Math.min(localIx + localIw, px + 2.0f * sc), hy + 2.4f * sc, perfCol);
        }
        rg.diamond(localIx + 2.2f * sc, hy + 8.6f * sc, 1.3f * sc, 1.3f * sc,
                DecoArt.a(DecoArt.PAPER_INK_SEPIA, 0.78f * textAlpha));
        rg.end();

        Component modHdr = Component.translatable("inventory.habitrain_core.crew_docket.modifiers_header",
                currentModifiers.size());
        float mhSc = TicketArt.crisp(0.58f * sc);
        DecoArt.scaled(g, font, TicketArt.fit(font, modHdr, (localIw - 10.0f * sc) / mhSc),
                localIx + 5.6f * sc, hy + 5.4f * sc, mhSc,
                DecoArt.a(DecoArt.PAPER_INK_SEPIA, 0.90f * textAlpha), false);

        boolean needsScroll = geometry.maxModifierScroll() > 0;
        int sbReserve = Math.max(4, Math.round(5.2f * sc));
        int tagW = needsScroll ? (localIw - sbReserve) : localIw;
        int hoveredIndex = -1;

        boolean useHardwareScissor = needsScroll && Math.abs(pose.angleDeg()) <= 1.2f;
        if (useHardwareScissor) {
            float[] scTopLeft = paperLocalToScreen(pose, docketW, 2.0f, vy - 1.0f);
            float[] scBotRight = paperLocalToScreen(pose, docketW, docketW - 2.0f, vy + vh + 1.0f);
            int scX0 = Math.max(0, Math.round(Math.min(scTopLeft[0], scBotRight[0])));
            int scX1 = Math.max(scX0 + 1, Math.round(Math.max(scTopLeft[0], scBotRight[0])));
            int scY0 = Math.round(Math.min(scTopLeft[1], scBotRight[1]));
            int scY1 = Math.max(scY0 + 1, Math.round(Math.max(scTopLeft[1], scBotRight[1])));
            g.enableScissor(scX0, scY0, scX1, scY1);
        }
        try {
            for (int i = 0; i < currentModifiers.size(); i++) {
                SREModifier mod = currentModifiers.get(i);
                int tagY = Math.round(vy + i * (tagH + gap) - modScroll);
                if (tagY + tagH < vy - 1 || tagY > vy + vh + 1) {
                    continue;
                }
                int clipTop = Math.max(vy, tagY);
                int clipBot = Math.min(vy + vh, tagY + tagH);
                if (clipBot > clipTop) {
                    liveTagRects.add(new LocalTagHitRect(localIx, clipTop, tagW, clipBot - clipTop, i, mod));
                }

                float tagAlpha = textAlpha;
                if (needsScroll && !useHardwareScissor) {
                    if (tagY < vy - 1 || tagY + tagH > vy + vh + 1) {
                        continue;
                    }
                    float visFrac = (clipBot - clipTop) / (float) Math.max(1, tagH);
                    tagAlpha *= Mth.clamp(visFrac, 0.0f, 1.0f);
                    if (tagAlpha <= 0.04f) {
                        continue;
                    }
                }

                String hvKey = RoleArchiveCatalog.safeIdentifierString(mod) + "#" + i;
                boolean over = !draggingScrollbar
                        && localMy >= vy && localMy < vy + vh
                        && inLocalRect(localMx, localMy, localIx, tagY, tagW, tagH);
                if (over) {
                    hoveredIndex = i;
                }
                float tHv = tagHoverMap.getOrDefault(hvKey, 0.0f);
                tHv = anim ? DecoArt.approach(tHv, over ? 1.0f : 0.0f, dt, 18.0f) : (over ? 1.0f : 0.0f);
                tagHoverMap.put(hvKey, tHv);

                boolean tagPressed = (pressingTagIndex == i) || (pendingLaunchActive && pendingLaunchTagIndex == i);
                float localPress = tagPressed ? pressAnim : 0.0f;

                if (geometry.wideDetailedModifierTags()) {
                    drawWideEndorsementSlip(g, font, mod, localIx, tagY, tagW, tagH, tHv, localPress, tagAlpha, lightPower, sc);
                } else {
                    drawCompactEndorsementSlip(g, font, mod, localIx, tagY, tagW, tagH, tHv, localPress, tagAlpha, lightPower, sc);
                }
            }
        } finally {
            if (useHardwareScissor) {
                g.disableScissor();
            }
        }

        if (needsScroll && vh > 12) {
            float maxSc = geometry.maxModifierScroll();
            float ratio = Mth.clamp(vh / (float) Math.max(1, geometry.modifiersContentH()), 0.16f, 1.0f);
            float thumbH = Math.max(8.0f * sc, vh * ratio);
            float thumbY = vy + (modScroll / maxSc) * (vh - thumbH);
            int sbW = Math.max(2, Math.round(2.2f * sc));
            int sbX = localIx + localIw - sbW;
            boolean sbHovered = draggingScrollbar || inLocalRect(localMx, localMy, sbX - 3, vy - 2, sbW + 6, vh + 4);
            GuiGeo sb = GuiGeo.begin(g);
            sb.rect(sbX + 0.4f, vy, sbX + sbW - 0.4f, vy + vh,
                    DecoArt.a(DecoArt.PAPER_RULE, (sbHovered ? 0.48f : 0.28f) * textAlpha));
            sb.rect(sbX, thumbY, sbX + sbW, thumbY + thumbH,
                    DecoArt.a(sbHovered ? DecoArt.BRASS_BRIGHT : DecoArt.PAPER_INK_SEPIA,
                            (sbHovered ? 0.96f : 0.78f) * textAlpha));
            sb.end();
        }
        return hoveredIndex;
    }

    private static void drawWideEndorsementSlip(
            GuiGraphics g, Font font, SREModifier mod,
            int x, int y, int w, int h, float hover, float press, float alpha, float lightPower, float sc
    ) {
        float liftY = (-0.6f * hover + 0.8f * press) * sc;
        float shiftX = 1.4f * hover * sc;
        int wax = RoleArchiveCatalog.waxColorOnPaper(mod);

        g.pose().pushPose();
        try {
            g.pose().translate(x + shiftX, y + liftY, 0.0f);
            if (press > 0.01f) {
                float sq = 1.0f - 0.015f * press;
                g.pose().translate(w * 0.5f, h * 0.5f, 0.0f);
                g.pose().scale(sq, sq, 1.0f);
                g.pose().translate(-w * 0.5f, -h * 0.5f, 0.0f);
            }

            GuiGeo tg = GuiGeo.begin(g);
            int baseTop = DecoArt.mix(0xFFD6CBB7, 0xFFEFE3C8, 0.25f + 0.75f * lightPower);
            int baseBot = DecoArt.mix(0xFFC8BCA4, 0xFFE1D0AE, 0.25f + 0.75f * lightPower);
            int topBg = DecoArt.mix(baseTop, 0xFFFFFAF0, hover);
            int botBg = DecoArt.mix(baseBot, 0xFFF5E6C8, hover);
            int rim = DecoArt.mix(DecoArt.PAPER_RULE, wax, 0.42f + 0.58f * hover);
            float tip = 3.4f * sc;
            float cr = 1.6f * sc;
            float[] tagPoly = {
                    tip, 0.0f,
                    w - cr, 0.0f,
                    w, cr,
                    w, h - cr,
                    w - cr, h,
                    tip, h,
                    0.0f, h * 0.5f
            };
            tg.convexV(tagPoly, 0.0f, h, DecoArt.a(topBg, 0.92f * alpha), DecoArt.a(botBg, 0.95f * alpha));
            tg.outline(tagPoly, 0.60f, DecoArt.a(rim, (0.62f + 0.34f * hover) * alpha));
            tg.ring(4.0f * sc, h * 0.5f, 1.1f * sc, 2.0f * sc,
                    DecoArt.a(DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, hover), 0.92f * alpha));
            tg.disc(4.0f * sc, h * 0.5f, 1.0f * sc, DecoArt.a(0xFF2B2013, 0.78f * alpha));
            DecoArt.modifierSigil(tg, 10.2f * sc, 7.6f * sc, 2.9f * sc, mod, wax, alpha);
            tg.end();

            Component rawName = RoleUtils.getModifierName(mod);
            Component boldName = Component.literal(rawName != null ? ChatFormatting.stripFormatting(rawName.getString()) : "?")
                    .withStyle(ChatFormatting.BOLD);
            float nameSc = TicketArt.crisp(0.71f * sc);
            float textX = 14.8f * sc;
            float nameAvail = Math.max(16.0f, (w - 10.0f * sc) - textX);
            DecoArt.scaled(g, font, TicketArt.fit(font, boldName, nameAvail / nameSc),
                    textX, 3.3f * sc, nameSc,
                    DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.26f), alpha), false);

            if (hover > 0.04f) {
                DecoArt.scaled(g, font, Component.literal("\u2197"),
                        w - (8.2f - 0.7f * hover) * sc, (3.3f - 0.4f * hover) * sc,
                        TicketArt.crisp(0.64f * sc),
                        DecoArt.a(wax, hover * alpha), false);
            }

            Component desc = RoleUtils.getModifierSimpleDescription(mod);
            if (desc != null && !desc.getString().isBlank()) {
                float descSc = TicketArt.crisp(0.63f * sc);
                float descAvail = Math.max(20.0f, (w - 4.0f * sc) - 9.0f * sc);
                String stripped = ChatFormatting.stripFormatting(desc.getString());
                Component cleanDesc = Component.literal((stripped != null ? stripped : desc.getString()).replace('\n', ' ').trim());
                DecoArt.scaled(g, font, TicketArt.fit(font, cleanDesc, descAvail / descSc),
                        9.0f * sc, 14.2f * sc, descSc,
                        DecoArt.a(DecoArt.PAPER_INK_BODY, 0.94f * alpha), false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawCompactEndorsementSlip(
            GuiGraphics g, Font font, SREModifier mod,
            int x, int y, int w, int h, float hover, float press, float alpha, float lightPower, float sc
    ) {
        float liftY = (-0.5f * hover + 0.7f * press) * sc;
        float shiftX = 1.5f * hover * sc;
        int wax = RoleArchiveCatalog.waxColorOnPaper(mod);

        g.pose().pushPose();
        try {
            g.pose().translate(x + shiftX, y + liftY, 0.0f);
            if (press > 0.01f) {
                float sq = 1.0f - 0.018f * press;
                g.pose().translate(w * 0.5f, h * 0.5f, 0.0f);
                g.pose().scale(sq, sq, 1.0f);
                g.pose().translate(-w * 0.5f, -h * 0.5f, 0.0f);
            }

            GuiGeo tg = GuiGeo.begin(g);
            int baseTop = DecoArt.mix(0xFFD6CBB7, 0xFFEFE3C8, 0.25f + 0.75f * lightPower);
            int baseBot = DecoArt.mix(0xFFC8BCA4, 0xFFE1D0AE, 0.25f + 0.75f * lightPower);
            int topBg = DecoArt.mix(baseTop, 0xFFFFFAF0, hover);
            int botBg = DecoArt.mix(baseBot, 0xFFF5E6C8, hover);
            int rim = DecoArt.mix(DecoArt.PAPER_RULE, wax, 0.40f + 0.60f * hover);
            float tip = 3.0f * sc;
            float cr = 1.4f * sc;
            float[] tagPoly = {
                    tip, 0.0f,
                    w - cr, 0.0f,
                    w, cr,
                    w, h - cr,
                    w - cr, h,
                    tip, h,
                    0.0f, h * 0.5f
            };
            tg.convexV(tagPoly, 0.0f, h, DecoArt.a(topBg, 0.92f * alpha), DecoArt.a(botBg, 0.95f * alpha));
            tg.outline(tagPoly, 0.58f, DecoArt.a(rim, (0.60f + 0.36f * hover) * alpha));
            tg.ring(3.5f * sc, h * 0.5f, 1.0f * sc, 1.85f * sc,
                    DecoArt.a(DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, hover), 0.92f * alpha));
            tg.disc(3.5f * sc, h * 0.5f, 0.9f * sc, DecoArt.a(0xFF2B2013, 0.78f * alpha));
            DecoArt.modifierSigil(tg, 9.2f * sc, h * 0.5f, 2.8f * sc, mod, wax, alpha);
            tg.end();

            float textX = 13.5f * sc;
            float txtSc = TicketArt.crisp(0.69f * sc);
            Component name = RoleUtils.getModifierName(mod);
            Component clean = Component.literal(name != null ? name.getString() : "?");
            float avail = Math.max(12.0f, (w - (hover > 0.05f ? 9.4f * sc : 3.0f * sc)) - textX);
            DecoArt.scaled(g, font, TicketArt.fit(font, clean, avail / txtSc),
                    textX, (h - 8.0f * txtSc) * 0.5f + 0.3f, txtSc,
                    DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.28f), alpha), false);

            if (hover > 0.04f) {
                DecoArt.scaled(g, font, Component.literal("\u2197"),
                        w - (7.8f - 0.7f * hover) * sc, (h - 8.0f * txtSc) * 0.5f + 0.2f,
                        TicketArt.crisp(0.62f * sc),
                        DecoArt.a(wax, hover * alpha), false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static List<Component> buildPinTooltip(boolean pinned) {
        List<Component> lines = new ArrayList<>(3);
        if (pinned) {
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.pinned_title")
                    .withStyle(ChatFormatting.BOLD));
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.pinned_body"));
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.pinned_action"));
        } else {
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.unpinned_title")
                    .withStyle(ChatFormatting.BOLD));
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.unpinned_body"));
            lines.add(Component.translatable("inventory.habitrain_core.crew_docket.pin_tooltip.unpinned_action"));
        }
        return lines;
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
            int docketRightX, int mx, int my, int anchorY,
            List<Component> lines, int accent, float alpha, float sc
    ) {
        float txtSc = TicketArt.crisp(Math.min(1.15f, Math.max(0.82f, 0.88f * sc)));
        int sideGap = Math.max(6, Math.round(8.0f * sc));
        int availSideW = screenW - (docketRightX + sideGap) - 8;
        int targetPixelWrapW = availSideW >= 96
                ? Math.min(Math.round(212.0f * sc), availSideW - 16)
                : Math.min(Math.round(196.0f * sc), Math.max(76, screenW - 28));
        int wrapFontUnits = Math.max(64, Math.round(targetPixelWrapW / txtSc));

        List<FormattedCharSequence> wrapped = new ArrayList<>();
        List<Boolean> isHintLine = new ArrayList<>();
        int maxLineW = 48;
        for (int i = 0; i < lines.size(); i++) {
            boolean lastHint = (i == lines.size() - 1 && lines.size() >= 3);
            for (FormattedCharSequence seq : font.split(lines.get(i), wrapFontUnits)) {
                wrapped.add(seq);
                isHintLine.add(lastHint);
                maxLineW = Math.max(maxLineW, font.width(seq));
            }
        }
        int padX = Math.max(6, Math.round(7.5f * sc));
        int padY = Math.max(5, Math.round(5.5f * sc));
        int lineStep = Math.max(8, Math.round(9.8f * txtSc));
        int boxW = Math.round(maxLineW * txtSc) + padX * 2;
        int boxH = padY * 2 + wrapped.size() * lineStep;

        int slideNudge = Math.round((1.0f - DecoArt.easeOutCubic(alpha)) * -3.0f * sc);
        int tx;
        int ty;
        if (docketRightX + sideGap + boxW <= screenW - 6) {
            tx = docketRightX + sideGap + slideNudge;
            ty = anchorY >= 0 ? anchorY : (my - 8);
        } else {
            tx = mx + 10;
            ty = my - 8;
            if (tx + boxW > screenW - 6) {
                tx = Math.max(6, screenW - boxW - 6);
            }
        }
        ty = Mth.clamp(ty, 6, Math.max(6, screenH - boxH - 6));

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 450.0f);
        try {
            GuiGeo bg = GuiGeo.begin(g);
            bg.rect(tx + 2.5f, ty + 3.0f, tx + boxW + 3.0f, ty + boxH + 3.5f, DecoArt.a(0xFF040302, 0.46f * alpha));
            DecoArt.softChamferBox(bg, tx, ty, boxW, boxH, 2.2f * sc,
                    DecoArt.a(0xFFF8F0DD, 0.98f * alpha),
                    DecoArt.a(0xFFE5D7B9, 0.99f * alpha),
                    DecoArt.a(accent, 0.88f * alpha), alpha);
            bg.rect(tx + 1.2f * sc, ty + 2.5f * sc, tx + 2.6f * sc, ty + boxH - 2.5f * sc,
                    DecoArt.a(accent, 0.90f * alpha));
            bg.end();

            for (int i = 0; i < wrapped.size(); i++) {
                int rawCol = isHintLine.get(i)
                        ? accent
                        : (i == 0 ? DecoArt.PAPER_INK_TITLE : DecoArt.PAPER_INK_BODY);
                int col = DecoArt.a(rawCol, alpha);
                g.pose().pushPose();
                try {
                    g.pose().translate(tx + padX, ty + padY + i * lineStep, 0.0f);
                    g.pose().scale(txtSc, txtSc, 1.0f);
                    g.drawString(font, wrapped.get(i), 0, 0, col, false);
                } finally {
                    g.pose().popPose();
                }
            }
            g.flush();
        } finally {
            g.pose().popPose();
        }
    }

    public boolean mouseClicked(Screen parentScreen, double mouseX, double mouseY, int button) {
        if (!active || trayBlockingPointer) {
            return false;
        }
        this.hostScreen = parentScreen;
        boolean anim = isAnimatedMode();

        if (pendingLaunchActive) {
            flushPendingArchiveOpen(parentScreen);
            return true;
        }

        PaperPose pose = solvePaperPose(geometry, drawerSlide, drawerSlideVel, anim);
        if (!isPointOnPaperOrPinClip(geometry, pose, drawerSlide, mouseX, mouseY, 2.0f)) {
            return false;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            togglePinnedAndPersist(anim);
            return true;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (drawerSlide >= 0.42f) {
                float[] local = screenToPaperLocal(pose, geometry.docketW(), mouseX, mouseY);
                float lx = local[0];
                float ly = local[1];
                // 优先响应左上角交互式回形针固定开关（绝不误跳转角色档案）
                if (solvePaperclipHitRect(geometry).contains(lx, ly)) {
                    togglePinnedAndPersist(anim);
                    return true;
                }
                int maxSc = geometry.maxModifierScroll();
                if (maxSc > 0) {
                    int sbW = Math.max(6, Math.round(7.0f * geometry.uiScale()));
                    int sbHitX = geometry.padX() + geometry.innerW() - sbW - 2;
                    int localVy = geometry.modifiersViewportY() - geometry.docketY();
                    if (inLocalRect(lx, ly, sbHitX, localVy - 2, sbW + 6, geometry.modifiersViewportH() + 4)) {
                        draggingScrollbar = true;
                        updateScrollFromLocalY(ly);
                        TicketSounds.type(1.32f);
                        return true;
                    }
                }
                for (LocalTagHitRect rect : liveTagRects) {
                    if (rect.contains(lx, ly)) {
                        pressingTagIndex = rect.index();
                        scheduleOrOpenArchive(parentScreen, null, rect.modifier(), rect.index(), anim);
                        return true;
                    }
                }
            }
            pressingRole = true;
            launchPrimaryOrFirstModifier(parentScreen, anim);
            return true;
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (!active || !draggingScrollbar || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }
        PaperPose pose = currentPaperPose();
        float[] local = screenToPaperLocal(pose, geometry.docketW(), mouseX, mouseY);
        updateScrollFromLocalY(local[1]);
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean wasDragging = draggingScrollbar;
        draggingScrollbar = false;
        pressingRole = false;
        pressingTagIndex = -1;
        return wasDragging;
    }

    private void updateScrollFromLocalY(float localY) {
        int maxScroll = geometry.maxModifierScroll();
        int vh = geometry.modifiersViewportH();
        if (maxScroll <= 0 || vh <= 8) {
            return;
        }
        int localVy = geometry.modifiersViewportY() - geometry.docketY();
        float ratio = Mth.clamp(vh / (float) Math.max(1, geometry.modifiersContentH()), 0.16f, 1.0f);
        float thumbH = Math.max(8.0f * geometry.uiScale(), vh * ratio);
        float trackSpan = Math.max(1.0f, vh - thumbH);
        float norm = Mth.clamp((localY - localVy - thumbH * 0.5f) / trackSpan, 0.0f, 1.0f);
        this.targetModScroll = norm * maxScroll;
        this.modScroll = this.targetModScroll;
    }

    private void launchPrimaryOrFirstModifier(Screen parentScreen, boolean anim) {
        if (currentRole != null) {
            scheduleOrOpenArchive(parentScreen, currentRole, null, -1, anim);
        } else if (!currentModifiers.isEmpty()) {
            scheduleOrOpenArchive(parentScreen, null, currentModifiers.getFirst(), 0, anim);
        }
    }

    private void scheduleOrOpenArchive(
            Screen parentScreen,
            @Nullable SRERole role,
            @Nullable SREModifier modifier,
            int tagIdx,
            boolean anim
    ) {
        if (!anim) {
            openRoleArchive(parentScreen, role, modifier);
            return;
        }
        TicketSounds.type(1.34f);
        this.pendingLaunchActive = true;
        this.pendingLaunchRole = role;
        this.pendingLaunchModifier = modifier;
        this.pendingLaunchTagIndex = tagIdx;
        this.pendingLaunchAtMs = Util.getMillis() + CLICK_PRESS_LAUNCH_MS;
        this.pressAnim = 1.0f;
    }

    private void flushPendingArchiveOpen(Screen parentScreen) {
        if (!pendingLaunchActive) {
            return;
        }
        SRERole role = this.pendingLaunchRole;
        SREModifier mod = this.pendingLaunchModifier;
        this.pendingLaunchActive = false;
        this.pendingLaunchRole = null;
        this.pendingLaunchModifier = null;
        this.pendingLaunchTagIndex = -1;
        this.pressingRole = false;
        this.pressingTagIndex = -1;
        openRoleArchive(parentScreen, role, mod);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!active || trayBlockingPointer || Math.abs(scrollY) < 1.0e-5) {
            return false;
        }
        if (drawerSlide < 0.45f) {
            return false;
        }
        PaperPose pose = currentPaperPose();
        if (!isPointOnPaperOrPinClip(geometry, pose, drawerSlide, mouseX, mouseY, 2.0f)) {
            return false;
        }
        int maxScroll = geometry.maxModifierScroll();
        if (maxScroll > 0) {
            int step = geometry.modifierTagH() + geometry.modifierTagGap();
            this.targetModScroll = Mth.clamp(this.targetModScroll - (float) scrollY * step, 0.0f, maxScroll);
        }
        // Always consume wheel over open identity paper so underlying shop/playerStrip never scrolls underneath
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

    private static boolean inLocalRect(float px, float py, float x, float y, float w, float h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
