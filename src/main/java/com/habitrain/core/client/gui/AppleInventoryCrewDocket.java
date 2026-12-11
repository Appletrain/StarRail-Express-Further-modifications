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
 * 对局背包左缘斜角微露式「乘员身份密笺」（Angled Edge-Corner Crew Identity Paper）。
 *
 * <p>仅在 {@code LimitedInventoryScreen} 处于对局运行态（非候车大厅、非淘汰休息区）时启用。
 * 全分辨率与全 GUI 缩放档位下<b>默认将整张棉浆身份信笺以约 22.5° 倾角斜插在屏幕左边缘</b>，
 * 仅自然露出一角纸边、回形黄铜曲别针与阵营火漆印鉴，零遮挡主视野、快捷栏、票券商店与左上/左下 HUD；
 * 当且仅当鼠标指针移上这枚斜露纸角时，二阶柔顺临界阻尼弹簧将整张身份纸沿自然弧线缓缓抽出并扶正铺平，
 * 左键点击直达 {@link AppleRoleArchiveScreen} 机密卷宗详情（右键可固定/取消固定信笺）。</p>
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
     *   <li>全分辨率与全 GUI Scale 下默认均处于左缘斜插露角态（{@code pullOutDrawerMode == true}）；</li>
     *   <li>静止态整张纸以 {@code restTiltDeg} 顺时针斜收于屏幕左边缘后方，严格只让右上角单角斜探入屏幕内，
     *       零遮挡快捷栏、商店、宽排职业选人头像、右下邮票册、左上角心情状态栏与左下角语音图标；</li>
     *   <li>展开后铺平为单张一体式棉浆身份信笺，按 {@link #solveUiScale} 自适应排布角色印鉴、职责行文与词条签条。</li>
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

        int docketX = Math.max(5, Math.round(LEFT_MARGIN * sc));
        int rightClear = Math.max(4, Math.round(RIGHT_CLEARANCE * sc));
        int centerOccupiedLeft = Math.min(effHotbarLeft, Math.min(effShopLeft, effRoleMinX));
        int availLeftW = centerOccupiedLeft - (docketX + rightClear);

        int minSideBySideW = Math.max(118, Math.round(138.0f * sc));
        int idealW = Math.round(166.0f * sc);
        int maxAllowedW = Math.max(MIN_EXPANDED_WIDTH, Math.min(MAX_EXPANDED_WIDTH, screenW - docketX - 12));
        int docketW;
        if (availLeftW >= minSideBySideW) {
            docketW = Mth.clamp(Math.min(idealW + Math.round(14.0f * sc), availLeftW), minSideBySideW, maxAllowedW);
        } else {
            docketW = Mth.clamp(idealW, MIN_EXPANDED_WIDTH, maxAllowedW);
        }

        int padX = Math.max(7, Math.round(9.0f * sc));
        int topPad = hasPrimaryRole
                ? Math.max(7, Math.round(8.0f * sc))
                : Math.max(13, Math.round(16.0f * sc));
        int bottomPad = Math.max(7, Math.round(8.5f * sc));
        int descLineStep = Math.max(7, Math.round(8.8f * sc));
        int modHeaderBlockH = Math.max(13, Math.round(15.5f * sc));
        int wideModTagH = Math.max(22, Math.round(26.0f * sc));
        int wideModTagGap = Math.max(3, Math.round(4.0f * sc));
        int compactModTagH = Math.max(14, Math.round(16.0f * sc));
        int compactModTagGap = Math.max(2, Math.round(3.0f * sc));

        int vertMargin = screenH >= 200 ? Math.max(8, Math.round(10.0f * sc)) : 8;
        int maxDocketH = Math.max(64, screenH - vertMargin * 2);
        int innerW = Math.max(76, docketW - padX * 2);

        int roleTicketH = hasPrimaryRole
                ? Math.max(24, Math.round((docketW >= Math.round(136.0f * sc) ? 30.5f : 27.5f) * sc))
                : 0;
        int dividerGap = hasPrimaryRole ? Math.max(3, Math.round(4.0f * sc)) : 0;
        int briefingTopPad = Math.max(4, Math.round(5.0f * sc));
        int briefingBotPad = Math.max(10, Math.round(12.5f * sc));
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
        if (p01 >= 0.997f && Math.abs(slideVel) < 0.02f) {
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

    /**
     * 纯函数判定指针是否激活/保持身份纸张抽出：
     * <ul>
     *   <li>静止态（{@code rawSlide <= 0.02f}）：仅当鼠标指针精确落在左边缘斜露的那一角纸面上时触发抽出，绝不误触空白处；</li>
     *   <li>抽出与展开态（{@code rawSlide > 0.02f}）：同时覆盖初始斜角热区、当前旋转纸面与左缘扫掠走廊，
     *       保证鼠标原地不动或顺势滑入纸面阅读时全程平滑零抖动。</li>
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
            if (isPointOnPaper(curPose, geo.docketW(), geo.docketH(), mouseX, mouseY, openPad)) {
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

    /** 局部纸面空间内的词条命中矩形。 */
    private record LocalTagHitRect(int localX, int localY, int w, int h, int index, SREModifier modifier) {
        boolean contains(float lx, float ly) {
            return lx >= localX && lx < localX + w && ly >= localY && ly < localY + h;
        }
    }

    private boolean active;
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
    private float cornerHover;
    private float drawerSlide;
    private float drawerSlideVel;
    private boolean drawerOpeningDirection = true;
    private boolean drawerPinned;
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
    private boolean trayBlockingPointer;

    private @Nullable List<Component> pendingTooltipLines;
    private int pendingTooltipAccent = DecoArt.BRASS_BRIGHT;
    private int pendingTooltipAnchorY = -1;
    private float tooltipAlpha;

    public void onScreenInit() {
        this.drawerSlide = 0.0f;
        this.drawerSlideVel = 0.0f;
        this.drawerOpeningDirection = true;
        this.drawerPinned = false;
        this.hoverExitSinceMs = -1L;
        this.roleHover = 0.0f;
        this.cornerHover = 0.0f;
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
        this.lastHoveredTargetId = Integer.MIN_VALUE;
        this.lastFrameMs = -1L;
    }

    public void setInactive() {
        this.active = false;
        this.hostScreen = null;
        this.geometry = DocketGeometry.EMPTY;
        this.liveTagRects.clear();
        this.pendingTooltipLines = null;
        this.tooltipAlpha = 0.0f;
        this.drawerPinned = false;
        this.drawerSlide = 0.0f;
        this.drawerSlideVel = 0.0f;
        this.hoverExitSinceMs = -1L;
        this.draggingScrollbar = false;
        this.pressingRole = false;
        this.pressingTagIndex = -1;
        this.pendingLaunchActive = false;
    }

    public void onRemoved() {
        setInactive();
        this.roleHover = 0.0f;
        this.cornerHover = 0.0f;
        this.pressAnim = 0.0f;
        this.tagHoverMap.clear();
        this.modScroll = 0.0f;
        this.targetModScroll = 0.0f;
        this.lastHoveredTargetId = Integer.MIN_VALUE;
        this.lastFrameMs = -1L;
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
        if (this.currentRole != null) {
            Component simpleDesc = RoleUtils.getRoleSimpleDescription(this.currentRole);
            if (simpleDesc != null && !simpleDesc.getString().isBlank()) {
                float descSc = TicketArt.crisp(0.75f * prelim.uiScale());
                int wrapW = Math.max(48, Math.round((prelim.innerW() - 6.0f * prelim.uiScale()) / descSc));
                fullLines = font.split(simpleDesc, wrapW);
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

    private boolean isAnimatedMode() {
        Minecraft mc = Minecraft.getInstance();
        return !ClientVisualPreferences.isLightweightInventory()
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
        return isPointOnPaper(pose, geometry.docketW(), geometry.docketH(), mouseX, mouseY, 1.5f);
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
        int sw = g.guiWidth();
        int sh = g.guiHeight();
        float sc = geometry.uiScale();
        boolean lightweight = ClientVisualPreferences.isLightweightInventory();
        boolean anim = !lightweight && mc.options.screenEffectScale().get() > 0.01;

        long now = Util.getMillis();
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.06f);
        lastFrameMs = now;

        List<Component> nextTooltip = null;
        int nextTooltipAccent = pendingTooltipAccent;
        int nextTooltipAnchorY = pendingTooltipAnchorY;
        liveTagRects.clear();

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

        float[] nextSpring = stepSlideSpring(drawerSlide, drawerSlideVel, wantOpen, dt, anim);
        drawerSlide = nextSpring[0];
        drawerSlideVel = nextSpring[1];

        PaperPose pose = solvePaperPose(geometry, drawerSlide, drawerSlideVel, anim);
        int dw = geometry.docketW();
        int dh = geometry.docketH();

        // 接近斜露纸角时的轻柔光泽响应（不会误触发拉出，但给纸边与火漆带来呼吸感）
        PaperPose restPose = solvePaperPose(geometry, 0.0f, 0.0f, false);
        boolean nearCorner = !trayBlockingPointer
                && isPointOnPaper(restPose, dw, dh, mouseX, mouseY, 10.0f * sc);
        float targetCornerGlow = (pointerEngaged || nearCorner) ? 1.0f : 0.0f;
        cornerHover = anim ? DecoArt.approach(cornerHover, targetCornerGlow, dt, 10.0f) : targetCornerGlow;

        boolean activePress = pressingRole || pressingTagIndex >= 0 || pendingLaunchActive;
        pressAnim = anim ? DecoArt.approach(pressAnim, activePress ? 1.0f : 0.0f, dt, 26.0f)
                : (activePress ? 1.0f : 0.0f);

        this.modScroll = anim
                ? DecoArt.approach(this.modScroll, this.targetModScroll, dt, 16.0f)
                : this.targetModScroll;

        boolean canUseArchiveShader = !lightweight && TicketShaders.archiveMaterial() != null;
        if (canUseArchiveShader) {
            ArchiveMaterial.beginFrame(sw, sh, false);
            float slide01 = Mth.clamp(drawerSlide, 0.0f, 1.0f);
            float lampSweepX = Mth.lerp(slide01, 22.0f * sc, geometry.docketX() + dw * 0.44f);
            float lampSweepY = Mth.lerp(slide01, pose.trY() + 14.0f * sc, geometry.docketY() + 18.0f * sc);
            ArchiveMaterial.updateLampState(
                    lampSweepX, lampSweepY,
                    1.0f, 1.0f,
                    0.82f, 0.57f,
                    12.0f, 61.0f,
                    0.0f, 0.0f);
        }

        int currentHoveredTarget = Integer.MIN_VALUE;
        boolean interactiveContent = !trayBlockingPointer && drawerSlide >= 0.42f;
        float[] localMouse = interactiveContent
                ? screenToPaperLocal(pose, dw, mouseX, mouseY)
                : new float[]{-10000.0f, -10000.0f};
        float localMx = localMouse[0];
        float localMy = localMouse[1];

        g.pose().pushPose();
        if (overlayPass) {
            g.pose().translate(0.0f, 0.0f, 240.0f);
        }
        try {
            // 进入旋转纸张局部坐标系：(0, 0) .. (dw, dh)，右上角锚定在屏幕 (pose.trX, pose.trY)
            g.pose().translate(pose.trX(), pose.trY(), 0.0f);
            if (Math.abs(pose.angleDeg()) > 0.01f) {
                g.pose().mulPose(Axis.ZP.rotationDegrees(pose.angleDeg()));
            }
            g.pose().translate(-dw, 0.0f, 0.0f);

            renderIdentityPaperSheet(
                    g, font, dw, dh, sc, pose,
                    Mth.clamp(drawerSlide, 0.0f, 1.0f),
                    cornerHover, drawerPinned, anim, canUseArchiveShader);

            float textReveal = anim
                    ? DecoArt.easeOutCubic(Mth.clamp((drawerSlide - 0.05f) / 0.36f, 0.0f, 1.0f))
                    : (drawerSlide > 0.05f ? 1.0f : 0.0f);

            if (textReveal > 0.02f) {
                int localPadX = geometry.padX();
                int localInnerW = geometry.innerW();

                if (geometry.hasRoleSection() && currentRole != null) {
                    boolean roleHovered = renderPrimaryRoleOnPaper(
                            g, font, currentRole, localPadX, localInnerW,
                            localMx, localMy, dt, sc, textReveal, anim);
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
                            localMx, localMy, dt, sc, textReveal, pose, anim);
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
            g.flush();
        } finally {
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
                mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvents.UI_BUTTON_CLICK.value(),
                        currentHoveredTarget == -1 ? 1.42f : 1.56f,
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
        g.pose().translate(0.0f, 0.0f, 244.0f);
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
            float cornerGlow,
            boolean pinned,
            boolean anim,
            boolean useArchiveShader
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

        // 微错位茶褐底衬副页（令斜露纸角与展开信笺均呈现真实薄纸叠放质感，告别呆板厚方框）
        g.pose().pushPose();
        underGeo.end();
        try {
            g.pose().translate(w * 0.5f, h * 0.5f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(-1.85f - 0.65f * (1.0f - slide01)));
            g.pose().translate(-w * 0.5f + 1.1f * sc, -h * 0.5f + 1.5f * sc, 0.0f);
            GuiGeo plyGeo = GuiGeo.begin(g);
            DecoArt.softChamferBox(plyGeo, 0.5f * sc, 0.5f * sc, w - 0.5f * sc, h - 0.5f * sc, 1.4f * sc,
                    0xF6E2CFA9, 0xF8CEB88E, DecoArt.a(0xFF7B5F36, 0.65f), 0.96f);
            plyGeo.end();
        } finally {
            g.pose().popPose();
        }

        // 若携带随身词条，在纸张右缘火漆下方微露一枚燕尾丝带签角（静止露角态即可一眼感知存在副职/词条）
        if (!currentModifiers.isEmpty()) {
            int modWax = RoleArchiveCatalog.waxColorOnPaper(currentModifiers.getFirst());
            float ribY = Math.min(h - 14.0f * sc, 27.5f * sc);
            float ribH = 6.2f * sc;
            float ribOut = (2.8f + 0.8f * cornerGlow) * sc;
            GuiGeo ribGeo = GuiGeo.begin(g);
            int ribTop = DecoArt.mix(modWax, 0xFFFFEAB8, 0.16f + 0.18f * cornerGlow);
            int ribBot = DecoArt.mix(modWax, 0xFF1A0F0A, 0.28f);
            float[] ribbon = {
                    w - 1.5f * sc, ribY,
                    w + ribOut, ribY,
                    w + ribOut - 1.7f * sc, ribY + ribH * 0.5f,
                    w + ribOut, ribY + ribH,
                    w - 1.5f * sc, ribY + ribH
            };
            ribGeo.convexV(ribbon, ribY, ribY + ribH, DecoArt.a(ribTop, 0.95f), DecoArt.a(ribBot, 0.96f));
            ribGeo.outline(ribbon, 0.55f, DecoArt.a(DecoArt.BRASS_HI, 0.55f + 0.30f * cornerGlow));
            ribGeo.end();
        }

        // 主棉浆身份信笺（Shape 20: DOSSIER_SHEET，foldT = 0.28f 时精确对齐 faceMargin = 2.8px 并呈现 Cove-Fillet 装饰细框）
        if (useArchiveShader) {
            ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_SHEET,
                    -2.8f, -2.8f, w + 5.6f, h + 5.6f,
                    0.82f + 0.05f * cornerGlow, 0.28f, 0.99f);
        } else {
            GuiGeo sheetGeo = GuiGeo.begin(g);
            int topPaper = DecoArt.mix(DecoArt.PAPER_TOP, 0xFFFFFAF0, cornerGlow * 0.35f);
            int botPaper = DecoArt.mix(DecoArt.PAPER_BOT, 0xFFEDE0C4, cornerGlow * 0.25f);
            DecoArt.softChamferBox(sheetGeo, 0.0f, 0.0f, w, h, 1.6f * sc,
                    DecoArt.a(topPaper, 0.98f),
                    DecoArt.a(botPaper, 0.99f),
                    DecoArt.a(DecoArt.PAPER_RULE, 0.82f), 1.0f);
            float in = 3.8f * sc;
            sheetGeo.outline(RailArt.chamfer(in, in, w - in * 2.0f, h - in * 2.0f, 1.8f * sc),
                    0.55f, DecoArt.a(DecoArt.PAPER_RULE, 0.44f));
            sheetGeo.end();
        }

        // 信笺底纹浅印阵营暗记水印与折信横痕
        if (currentRole != null && slide01 > 0.12f) {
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
        GuiGeo creaseGeo = GuiGeo.begin(g);
        creaseGeo.rectV(3.5f * sc, foldY - 2.0f * sc, w - 3.5f * sc, foldY,
                DecoArt.a(0xFF6B5332, 0.0f), DecoArt.a(0xFF564023, 0.085f));
        creaseGeo.rectV(3.5f * sc, foldY, w - 3.5f * sc, foldY + 1.5f * sc,
                DecoArt.a(0xFFFFFCF4, 0.22f), DecoArt.a(0xFFFFFCF4, 0.0f));
        if (cornerGlow > 0.02f && slide01 < 0.85f) {
            // 静止露角态的柔和香槟纸边迎光微亮
            float edgeGlowA = cornerGlow * (1.0f - slide01 * 0.85f) * 0.42f;
            creaseGeo.line(w - 28.0f * sc, 0.7f, w - 0.7f, 0.7f, 0.9f,
                    DecoArt.a(0xFFFFF6DC, 0.0f), DecoArt.a(0xFFFFF6DC, edgeGlowA));
            creaseGeo.line(w - 0.7f, 0.7f, w - 0.7f, Math.min(h - 2.0f, 44.0f * sc), 0.9f,
                    DecoArt.a(0xFFFFF6DC, edgeGlowA), DecoArt.a(0xFFFFF6DC, 0.0f));
        }
        creaseGeo.end();

        // 右上角拉丝黄铜回形曲别针 + 立体阵营火漆印鉴（在露角态与展开态全程物理连续锚定于纸张右上角！）
        float clipCx = w - 26.5f * sc;
        drawBrassWirePaperclip(g, clipCx, -1.1f * sc, sc, pinned, cornerGlow);

        float sealDia = Mth.clamp(16.2f * sc, 12.5f, 23.5f);
        float sealCx = w - 13.6f * sc;
        float sealCy = 13.8f * sc;
        int litWax = DecoArt.mix(primaryWax, DecoArt.BRASS_HI, cornerGlow * 0.16f);
        if (useArchiveShader) {
            ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                    sealCx - sealDia * 0.5f, sealCy - sealDia * 0.5f,
                    sealDia, sealDia, litWax, 0.98f);
        } else {
            GuiGeo sg = GuiGeo.begin(g);
            sg.disc(sealCx + 0.6f * sc, sealCy + 0.8f * sc, sealDia * 0.48f, DecoArt.a(0xFF1A0F08, 0.35f));
            sg.disc(sealCx, sealCy, sealDia * 0.46f, DecoArt.a(litWax, 0.96f));
            sg.ring(sealCx, sealCy, sealDia * 0.33f, sealDia * 0.40f, DecoArt.a(DecoArt.BRASS_HI, 0.45f));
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

        // 无主角色仅词条时的顶部眉题补齐
        if (!geometry.hasRoleSection() && slide01 > 0.08f) {
            float ebAlpha = DecoArt.easeOutCubic(Mth.clamp((slide01 - 0.08f) / 0.35f, 0.0f, 1.0f));
            int padX = geometry.padX();
            float ebSc = TicketArt.crisp(0.58f * sc);
            Component eyebrow = Component.translatable("inventory.habitrain_core.crew_docket.eyebrow");
            float avail = Math.max(24.0f, (clipCx - 5.0f * sc) - padX);
            DecoArt.scaled(g, font, TicketArt.fit(font, eyebrow, avail / ebSc),
                    padX, 6.2f * sc, ebSc,
                    DecoArt.a(DecoArt.PAPER_INK_MUTED, 0.90f * ebAlpha), false);
        }
    }

    /** 绘制夹在信笺右上边缘的做旧拉丝黄铜回形曲别针（固定态泛起暖金光泽）。 */
    private static void drawBrassWirePaperclip(
            GuiGraphics g, float cx, float topY, float sc, boolean pinned, float glow
    ) {
        float cw = 4.6f * sc;
        float ch = 12.6f * sc;
        float wire = Math.max(0.68f, 0.82f * sc);
        int brassMain = pinned
                ? DecoArt.mix(DecoArt.BRASS_BRIGHT, 0xFFFFF0C2, 0.55f)
                : DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, 0.28f + 0.45f * glow);
        int brassSpec = DecoArt.mix(DecoArt.BRASS_HI, 0xFFFFFFFF, pinned ? 0.45f : 0.22f * glow);

        g.pose().pushPose();
        try {
            g.pose().translate(cx, topY + ch * 0.35f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(4.5f));
            g.pose().translate(0.0f, -ch * 0.35f, 0.0f);

            GuiGeo geo = GuiGeo.begin(g);
            float rOut = cw * 0.5f;
            float rIn = cw * 0.27f;
            // 纸面微压暗影
            geo.line(-rOut + 0.5f * sc, 1.4f * sc, -rOut + 0.5f * sc, ch - rOut, wire * 1.25f,
                    DecoArt.a(0xFF2A1D0E, 0.22f));
            geo.line(rOut + 0.5f * sc, 1.4f * sc, rOut + 0.5f * sc, ch * 0.72f, wire * 1.25f,
                    DecoArt.a(0xFF2A1D0E, 0.22f));
            // 外环与内回折金属丝
            geo.arc(0.0f, rOut, rOut - wire * 0.5f, rOut + wire * 0.5f, 1.0f,
                    Mth.PI, Mth.TWO_PI, DecoArt.a(brassMain, 0.96f), DecoArt.a(brassSpec, 0.96f));
            geo.line(-rOut, rOut, -rOut, ch - rOut, wire, DecoArt.a(brassMain, 0.95f));
            geo.arc(0.0f, ch - rOut, rOut - wire * 0.5f, rOut + wire * 0.5f, 1.0f,
                    0.0f, Mth.PI, DecoArt.a(brassMain, 0.95f), DecoArt.a(brassSpec, 0.90f));
            geo.line(rOut, rOut, rOut, ch - rOut, wire, DecoArt.a(brassSpec, 0.94f));
            geo.line(-rIn, rOut + 2.2f * sc, -rIn, ch - rOut - 0.6f * sc, wire * 0.84f,
                    DecoArt.a(DecoArt.BRASS_DARK, 0.78f));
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

            // 预留右上角火漆印鉴与曲别针的安全净空
            float rightSealReserve = 20.5f * sc;
            float headerRightX = Math.max(localIx + 42.0f, (geometry.docketW() - rightSealReserve));

            // 1) 顶部编号与密笺眉题（固定态附带朱砂/黄铜「已固定」小戳）
            String serial = RoleArchiveCatalog.serialCode(RoleArchiveCatalog.safeIdentifierString(role));
            String ebStr = serial + " \u00B7 "
                    + Component.translatable("inventory.habitrain_core.crew_docket.eyebrow").getString();
            if (drawerPinned) {
                ebStr += " \u00B7 " + Component.translatable("inventory.habitrain_core.crew_docket.pinned").getString();
            }
            float ebSc = TicketArt.crisp(0.55f * sc);
            int ebCol = DecoArt.a(drawerPinned
                    ? DecoArt.mix(DecoArt.PAPER_INK_SEPIA, accentInk, 0.55f)
                    : DecoArt.PAPER_INK_MUTED, 0.88f * textAlpha);
            float ebAvail = Math.max(24.0f, headerRightX - localIx);
            DecoArt.scaled(g, font, TicketArt.fit(font, Component.literal(ebStr), ebAvail / ebSc),
                    localIx, ty + 0.5f * sc, ebSc, ebCol, false);

            // 2) 左侧圆形细线徽章托座 + 代表物品（无物品时回退阵营纹章）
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
            if (!sig.isEmpty() && textAlpha > 0.42f) {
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

            // 3) 角色大标题与阵营基线
            float titleX = medCx + medR + 4.2f * sc;
            float titleAvailW = Math.max(24.0f, headerRightX - titleX);
            Component roleName = Component.literal(RoleUtils.getRoleName(role).getString())
                    .withStyle(ChatFormatting.BOLD);
            float nameSc = TicketArt.crisp((localIw < Math.round(118 * sc) ? 0.78f : 0.86f) * sc);
            int titleInk = burgundy
                    ? DecoArt.mix(DecoArt.PAPER_INK_TITLE, 0xFF5A161E, 0.62f)
                    : DecoArt.PAPER_INK_TITLE;
            DecoArt.scaled(g, font, TicketArt.fit(font, roleName, titleAvailW / nameSc),
                    titleX, bodyTopY + 1.2f * sc, nameSc, DecoArt.a(titleInk, textAlpha), false);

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
            if (roleDescTruncated && !wrappedRoleDesc.isEmpty()) {
                float lastY = lineY + (wrappedRoleDesc.size() - 1) * stepY;
                DecoArt.scaled(g, font, Component.literal("\u2026"),
                        localIx + localIw - 7.5f * sc, lastY, descSc,
                        DecoArt.a(DecoArt.PAPER_INK_MUTED, textAlpha), false);
            }

            // 5) 右下角翻阅详卷引导印记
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
            float hintY = by + bh - 8.2f * sc;
            if (rHv > 0.06f) {
                GuiGeo ulGeo = GuiGeo.begin(g);
                DecoArt.taperedHorizQuad(ulGeo, hintX - 1.0f * sc, hintX + hintW + 1.0f * sc,
                        hintY + 8.1f * hintSc, 0.35f, accentInk, 0.65f * rHv * textAlpha);
                ulGeo.end();
            }
            int hintCol = DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_MUTED, accentInk, 0.25f + 0.75f * rHv), textAlpha);
            DecoArt.scaled(g, font, fittedHint, hintX, hintY, hintSc, hintCol, false);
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
                    drawWideEndorsementSlip(g, font, mod, localIx, tagY, tagW, tagH, tHv, localPress, tagAlpha, sc);
                } else {
                    drawCompactEndorsementSlip(g, font, mod, localIx, tagY, tagW, tagH, tHv, localPress, tagAlpha, sc);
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
            int x, int y, int w, int h, float hover, float press, float alpha, float sc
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
            int topBg = DecoArt.mix(0xFFEFE3C8, 0xFFFFFAF0, hover);
            int botBg = DecoArt.mix(0xFFE1D0AE, 0xFFF5E6C8, hover);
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
            Component boldName = Component.literal(rawName != null ? rawName.getString() : "?")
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
                Component cleanDesc = Component.literal(desc.getString().replace('\n', ' ').trim());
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
            int x, int y, int w, int h, float hover, float press, float alpha, float sc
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
            int topBg = DecoArt.mix(0xFFEFE3C8, 0xFFFFFAF0, hover);
            int botBg = DecoArt.mix(0xFFE1D0AE, 0xFFF5E6C8, hover);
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
        if (!isPointOnPaper(pose, geometry.docketW(), geometry.docketH(), mouseX, mouseY, 2.0f)) {
            return false;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            drawerPinned = !drawerPinned;
            hoverExitSinceMs = -1L;
            ArchiveSounds.toggle();
            return true;
        }

        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (drawerSlide >= 0.42f) {
                float[] local = screenToPaperLocal(pose, geometry.docketW(), mouseX, mouseY);
                float lx = local[0];
                float ly = local[1];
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
        int maxScroll = geometry.maxModifierScroll();
        if (maxScroll <= 0 || drawerSlide < 0.45f) {
            return false;
        }
        PaperPose pose = currentPaperPose();
        if (!isPointOnPaper(pose, geometry.docketW(), geometry.docketH(), mouseX, mouseY, 2.0f)) {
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

    private static boolean inLocalRect(float px, float py, float x, float y, float w, float h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
