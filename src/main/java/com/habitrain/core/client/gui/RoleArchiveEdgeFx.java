package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * 哈比列车 · 乘员名录阵营屏幕边缘选定动效引擎。
 *
 * <p>所有阵营动效严格锚定在统一的「屏幕四周边缘暗角带 + 四角斜向辐射区」空间包络内，
 * 既不遮挡中央面板阅读内容，又在选定瞬间迸发鲜明的阵营张力并转入持续呼吸态：</p>
 * <ul>
 *   <li><b>杀手阵营（{@link FactionTheme#KILLER}）</b>：致敬局内低 SAN 值血丝效果，融合上游
 *       {@code blood_tendrils.png} 边缘遮罩贴图、程序化多级分叉动脉毛细血丝、双搏心跳脉动与选定暗夜刀芒；</li>
 *   <li><b>平民阵营（{@link FactionTheme#INNOCENT}）</b>：高 SAN 安宁翠绿与卧铺走廊暖灯交织，
 *       车窗掠影光束沿上下屏缘平稳滑行，配双轨护栏角标与漂浮暖萤微尘；</li>
 *   <li><b>警长阵营（{@link FactionTheme#VIGILANTE}）</b>：冰青战术目镜锁定，四角左轮弹巢刻度环在选定时
 *       精准步进 60° 咬合，四边游标测距尺配合双路周界雷达扫描脉冲；</li>
 *   <li><b>独立胜利/特殊中立（{@link FactionTheme#NEUTRAL}）</b>：鎏金日蚀冕光与四角反向啮合的怀表星盘齿轮，
 *       配装饰艺术阶梯金线与切向流金星尘；</li>
 *   <li><b>杀手方中立（{@link FactionTheme#NEUTRAL_KILLER}）</b>：诡术小丑幻觉色散，四角紧绷震颤的提线木偶丝弦、
 *       菱形扑克印记与青品双色错位故障扫描切片；</li>
 *   <li><b>修饰符 / 物品与地图规则</b>：棱镜星轨符文连结阵 / 列车物资蓝图卡尺框。</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveEdgeFx {

    enum FactionTheme {
        NONE(DecoArt.CYAN, DecoArt.CYAN_SOFT),
        INNOCENT(0xFF3CE39D, 0xFFFFD896),
        VIGILANTE(0xFF38D6F5, 0xFF3474FF),
        NEUTRAL(0xFFFFCA57, 0xFFE08B32),
        NEUTRAL_KILLER(0xFFE056FD, 0xFF3CF5FF),
        KILLER(0xFFEA1B3D, 0xFF6B0414),
        MODIFIER(0xFF9188FF, 0xFF5CE1E6),
        ITEM(0xFFFF9E5E, 0xFFFFD27D);

        final int primaryColor;
        final int secondaryColor;

        FactionTheme(int primaryColor, int secondaryColor) {
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
        }
    }

    private static final ResourceLocation BLOOD_TENDRILS_TEX =
            ResourceLocation.fromNamespaceAndPath("starrailexpress", "textures/overlay/blood_tendrils.png");
    private static final long THEME_CROSSFADE_MS = 360L;
    private static final long SURGE_DURATION_MS = 740L;

    private FactionTheme currentTheme = FactionTheme.NONE;
    private FactionTheme previousTheme = FactionTheme.NONE;
    private int currentPrimary = DecoArt.CYAN;
    private int currentSecondary = DecoArt.CYAN_SOFT;
    private int previousPrimary = DecoArt.CYAN;
    private int previousSecondary = DecoArt.CYAN_SOFT;
    private long switchAtMs = -1L;
    private long surgeAtMs = -1L;
    private int revolverStepCount = 0;

    private @Nullable ResourceManager cachedResourceManager;
    private boolean bloodTendrilsAvailable;

    static FactionTheme themeForRoleType(int roleType) {
        return switch (roleType) {
            case 0, 1 -> FactionTheme.INNOCENT;
            case 2 -> FactionTheme.NEUTRAL;
            case 3 -> FactionTheme.NEUTRAL_KILLER;
            case 4 -> FactionTheme.KILLER;
            case 5 -> FactionTheme.VIGILANTE;
            default -> FactionTheme.INNOCENT;
        };
    }

    static FactionTheme resolveTheme(@Nullable Object entry) {
        if (entry == null) return FactionTheme.NONE;
        if (entry instanceof SRERole role) {
            return themeForRoleType(PlayerRoleWeightManager.getRoleType(role));
        }
        if (entry instanceof SREModifier) return FactionTheme.MODIFIER;
        if (entry instanceof Item || entry instanceof AreasSettings) return FactionTheme.ITEM;
        return FactionTheme.NONE;
    }

    /**
     * 生理双搏心跳波形（lub-dub）：0..1 相位内产生主搏峰值与次搏回弹，其余区间平缓舒张。
     */
    static float heartbeatWave(float phase01) {
        float p = phase01 - Mth.floor(phase01);
        float lub = (float) Math.exp(-Math.pow((p - 0.11f) / 0.048f, 2.0));
        float dub = 0.72f * (float) Math.exp(-Math.pow((p - 0.27f) / 0.062f, 2.0));
        return DecoArt.clamp01(Math.max(lub, dub));
    }

    /**
     * 选定瞬间的边缘爆发包络：前 85ms 迅猛攀升至峰值 1.0，随后平滑回落至 0.0。
     */
    static float surgeEnvelope(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= SURGE_DURATION_MS) return 0.0f;
        if (elapsedMs <= 85L) {
            return DecoArt.easeOutCubic(elapsedMs / 85.0f);
        }
        float decayT = (elapsedMs - 85L) / (float) (SURGE_DURATION_MS - 85L);
        float inv = 1.0f - DecoArt.clamp01(decayT);
        return inv * inv * (0.65f + 0.35f * inv);
    }

    void reset() {
        currentTheme = FactionTheme.NONE;
        previousTheme = FactionTheme.NONE;
        switchAtMs = -1L;
        surgeAtMs = -1L;
    }

    void onEntryChanged(@Nullable Object entry, long nowMs) {
        FactionTheme next = resolveTheme(entry);
        int nextPrimary = next.primaryColor;
        int nextSecondary = next.secondaryColor;
        if (entry instanceof SREModifier mod) {
            if (mod.killerOnly) {
                nextPrimary = 0xFFFF4F72;
                nextSecondary = 0xFF9A3BFF;
            } else if (mod.civilianOnly) {
                nextPrimary = 0xFF3CE39D;
                nextSecondary = 0xFF8C84FF;
            }
        } else if (entry instanceof AreasSettings) {
            nextPrimary = DecoArt.EMERALD;
            nextSecondary = DecoArt.CYAN;
        }

        if (next != currentTheme || nextPrimary != currentPrimary) {
            previousTheme = currentTheme;
            previousPrimary = currentPrimary;
            previousSecondary = currentSecondary;
            currentTheme = next;
            currentPrimary = nextPrimary;
            currentSecondary = nextSecondary;
            switchAtMs = nowMs;
        }
        if (next != FactionTheme.NONE) {
            surgeAtMs = nowMs;
            if (next == FactionTheme.VIGILANTE) {
                revolverStepCount++;
            }
        }
    }

    void renderUnderlay(GuiGraphics g, int w, int h, long nowMs, float timeSec,
                        float overlayAlpha, boolean lightweight) {
        if (overlayAlpha <= 0.01f || w <= 16 || h <= 16) return;
        float blend = switchAtMs < 0L ? 1.0f
                : DecoArt.easeOutCubic(DecoArt.window(nowMs - switchAtMs, 0L, THEME_CROSSFADE_MS));
        float surge = surgeAtMs < 0L ? 0.0f : surgeEnvelope(nowMs - surgeAtMs);

        if (previousTheme != FactionTheme.NONE && blend < 0.99f) {
            renderThemeUnderlay(g, w, h, timeSec, overlayAlpha * (1.0f - blend),
                    0.0f, previousTheme, previousPrimary, previousSecondary, lightweight);
        }
        if (currentTheme != FactionTheme.NONE && blend > 0.01f) {
            renderThemeUnderlay(g, w, h, timeSec, overlayAlpha * blend,
                    surge, currentTheme, currentPrimary, currentSecondary, lightweight);
        }
    }

    void renderPerimeterOverlay(GuiGraphics g, int w, int h, long nowMs, float timeSec,
                                float overlayAlpha, boolean lightweight) {
        if (overlayAlpha <= 0.01f || w <= 16 || h <= 16) return;
        float blend = switchAtMs < 0L ? 1.0f
                : DecoArt.easeOutCubic(DecoArt.window(nowMs - switchAtMs, 0L, THEME_CROSSFADE_MS));
        float surge = surgeAtMs < 0L ? 0.0f : surgeEnvelope(nowMs - surgeAtMs);

        if (previousTheme != FactionTheme.NONE && blend < 0.99f) {
            renderThemePerimeter(g, w, h, timeSec, overlayAlpha * (1.0f - blend),
                    0.0f, previousTheme, previousPrimary, previousSecondary, lightweight);
        }
        if (currentTheme != FactionTheme.NONE && blend > 0.01f) {
            renderThemePerimeter(g, w, h, timeSec, overlayAlpha * blend,
                    surge, currentTheme, currentPrimary, currentSecondary, lightweight);
        }
    }

    // ==================== 第一层：底层屏幕边缘氛围光晕与贴图暗角 ====================

    private void renderThemeUnderlay(GuiGraphics g, int w, int h, float timeSec, float alpha, float surge,
                                     FactionTheme theme, int primary, int secondary, boolean lightweight) {
        if (alpha <= 0.01f) return;
        float bandH = Mth.clamp(w * 0.085f, 22.0f, 56.0f);
        float bandV = Mth.clamp(h * 0.105f, 18.0f, 44.0f);

        if (lightweight) {
            GuiGeo base = GuiGeo.begin(g);
            drawPerimeterWash(base, w, h, bandH * 0.65f, bandV * 0.65f, primary, 0.16f * alpha);
            base.end();
            return;
        }

        switch (theme) {
            case KILLER -> {
                float beatFreq = 1.12f + 0.35f * surge;
                float beat = heartbeatWave(timeSec * beatFreq);
                float pulse = 0.50f + 0.50f * beat;
                float reach = 1.0f + 0.22f * surge + 0.08f * beat;

                GuiGeo dark = GuiGeo.begin(g);
                drawPerimeterWash(dark, w, h, bandH * (1.15f * reach), bandV * (1.15f * reach),
                        0xFF280208, (0.42f + 0.22f * beat + 0.18f * surge) * alpha);
                drawPerimeterWash(dark, w, h, bandH * (0.72f * reach), bandV * (0.72f * reach),
                        primary, (0.18f + 0.16f * beat + 0.20f * surge) * alpha);
                dark.end();

                // 叠加哈比列车同源低 SAN 血丝贴图（仅限屏幕边缘环形渐隐带，中央完全透明）
                if (isBloodTendrilsTextureAvailable()) {
                    float texAlpha = DecoArt.clamp01((0.36f + 0.30f * beat + 0.32f * surge) * alpha);
                    float uvInset = 0.012f * beat + 0.018f * surge;
                    renderEdgeMaskedBloodTexture(g, w, h,
                            bandH * (1.55f * reach), bandV * (1.60f * reach), uvInset, texAlpha);
                }

                GuiGeo glow = GuiGeo.glow(g);
                int cAlpha = Math.round((46 + 44 * pulse + 52 * surge) * alpha);
                float crx = bandH * 2.1f;
                float cry = bandV * 2.1f;
                glow.softGlow(0, 0, crx, cry, primary, cAlpha);
                glow.softGlow(w, 0, crx, cry, primary, cAlpha);
                glow.softGlow(0, h, crx, cry, primary, cAlpha);
                glow.softGlow(w, h, crx, cry, primary, cAlpha);
                glow.end();
            }
            case INNOCENT -> {
                float breathe = 0.5f + 0.5f * Mth.sin(timeSec * 1.45f);
                GuiGeo wash = GuiGeo.begin(g);
                drawPerimeterWash(wash, w, h, bandH, bandV, primary,
                        (0.14f + 0.05f * breathe + 0.14f * surge) * alpha);
                wash.end();

                // 夜行卧铺列车车窗掠影光束（沿上下屏缘平稳向后掠过的暖金/冰翠窗格柔光）
                GuiGeo glow = GuiGeo.glow(g);
                int cornerA = Math.round((34 + 18 * breathe + 38 * surge) * alpha);
                glow.softGlow(0, 0, bandH * 2.0f, bandV * 1.9f, secondary, cornerA);
                glow.softGlow(w, 0, bandH * 2.0f, bandV * 1.9f, primary, cornerA);
                glow.softGlow(0, h, bandH * 2.0f, bandV * 1.9f, primary, cornerA);
                glow.softGlow(w, h, bandH * 2.0f, bandV * 1.9f, secondary, cornerA);

                float cycleW = w + 160.0f;
                float slant = 22.0f;
                float paneW = Math.max(26.0f, w * 0.075f);
                float paneDepth = bandV * 0.82f;
                for (int i = 0; i < 4; i++) {
                    float px = ((timeSec * 36.0f + i * (cycleW / 4.0f)) % cycleW) - 80.0f;
                    float edgeFade = Mth.clamp(Math.min(px + 60.0f, w + 60.0f - px) / 70.0f, 0.0f, 1.0f);
                    int col = (i & 1) == 0 ? secondary : primary;
                    int cTop = DecoArt.a(col, (0.11f + 0.09f * surge) * edgeFade * alpha);
                    int cZero = DecoArt.a(col, 0.0f);
                    glow.quad(px, 0, cTop, px - slant, paneDepth, cZero,
                            px + paneW - slant, paneDepth, cZero, px + paneW, 0, cTop);
                    float bx = w - px - paneW;
                    glow.quad(bx + slant, h - paneDepth, cZero, bx, h, cTop,
                            bx + paneW, h, cTop, bx + paneW + slant, h - paneDepth, cZero);
                }
                glow.end();
            }
            case VIGILANTE -> {
                GuiGeo wash = GuiGeo.begin(g);
                drawPerimeterWash(wash, w, h, bandH * 0.95f, bandV * 0.95f, primary,
                        (0.14f + 0.16f * surge) * alpha);
                wash.end();

                // 警长巡逻双色微频闪（左上/右上角克制的冰青与警蓝交替呼吸）
                float beacon = Mth.sin(timeSec * 4.2f);
                float leftPulse = Math.max(0.0f, beacon);
                float rightPulse = Math.max(0.0f, -beacon);
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow(w * 0.06f, 0, bandH * 2.4f, bandV * 1.8f, primary,
                        Math.round((28 + 38 * leftPulse + 42 * surge) * alpha));
                glow.softGlow(w * 0.94f, 0, bandH * 2.4f, bandV * 1.8f, secondary,
                        Math.round((28 + 38 * rightPulse + 42 * surge) * alpha));
                glow.softGlow(0, h, bandH * 1.8f, bandV * 1.8f, secondary, Math.round((26 + 34 * surge) * alpha));
                glow.softGlow(w, h, bandH * 1.8f, bandV * 1.8f, primary, Math.round((26 + 34 * surge) * alpha));
                glow.end();
            }
            case NEUTRAL -> {
                float shimmer = 0.5f + 0.5f * Mth.sin(timeSec * 1.8f);
                GuiGeo wash = GuiGeo.begin(g);
                drawPerimeterWash(wash, w, h, bandH, bandV, secondary,
                        (0.15f + 0.05f * shimmer + 0.16f * surge) * alpha);
                wash.end();

                GuiGeo glow = GuiGeo.glow(g);
                int ca = Math.round((38 + 22 * shimmer + 48 * surge) * alpha);
                glow.softGlow(0, 0, bandH * 2.2f, bandV * 2.2f, primary, ca);
                glow.softGlow(w, 0, bandH * 2.2f, bandV * 2.2f, primary, ca);
                glow.softGlow(0, h, bandH * 2.2f, bandV * 2.2f, primary, ca);
                glow.softGlow(w, h, bandH * 2.2f, bandV * 2.2f, primary, ca);
                glow.end();
            }
            case NEUTRAL_KILLER -> {
                float waveA = 0.5f + 0.5f * Mth.sin(timeSec * 2.6f);
                float waveB = 0.5f + 0.5f * Mth.cos(timeSec * 2.1f + 0.8f);
                GuiGeo wash = GuiGeo.begin(g);
                drawPerimeterWash(wash, w, h, bandH, bandV, 0xFF390B52,
                        (0.28f + 0.18f * surge) * alpha);
                wash.end();

                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow(0, 0, bandH * 2.3f, bandV * 2.0f, primary,
                        Math.round((36 + 26 * waveA + 45 * surge) * alpha));
                glow.softGlow(w, h, bandH * 2.3f, bandV * 2.0f, primary,
                        Math.round((36 + 26 * waveA + 45 * surge) * alpha));
                glow.softGlow(w, 0, bandH * 2.1f, bandV * 2.0f, secondary,
                        Math.round((24 + 24 * waveB + 40 * surge) * alpha));
                glow.softGlow(0, h, bandH * 2.1f, bandV * 2.0f, secondary,
                        Math.round((24 + 24 * waveB + 40 * surge) * alpha));
                glow.end();
            }
            case MODIFIER, ITEM -> {
                float breathe = 0.5f + 0.5f * Mth.sin(timeSec * 1.7f);
                GuiGeo wash = GuiGeo.begin(g);
                drawPerimeterWash(wash, w, h, bandH * 0.85f, bandV * 0.85f, primary,
                        (0.12f + 0.04f * breathe + 0.14f * surge) * alpha);
                wash.end();

                GuiGeo glow = GuiGeo.glow(g);
                int ca = Math.round((28 + 16 * breathe + 36 * surge) * alpha);
                glow.softGlow(0, 0, bandH * 1.8f, bandV * 1.8f, primary, ca);
                glow.softGlow(w, 0, bandH * 1.8f, bandV * 1.8f, secondary, ca);
                glow.softGlow(0, h, bandH * 1.8f, bandV * 1.8f, secondary, ca);
                glow.softGlow(w, h, bandH * 1.8f, bandV * 1.8f, primary, ca);
                glow.end();
            }
            case NONE -> {
            }
        }
    }

    // ==================== 第二层：前景屏幕外框精密矢量特征动效 ====================

    private void renderThemePerimeter(GuiGraphics g, int w, int h, float timeSec, float alpha, float surge,
                                      FactionTheme theme, int primary, int secondary, boolean lightweight) {
        if (alpha <= 0.01f) return;

        if (lightweight) {
            GuiGeo simple = GuiGeo.begin(g);
            float arm = Mth.clamp(Math.min(w, h) * 0.06f, 12.0f, 24.0f);
            drawCornerL(simple, 2.0f, 2.0f, arm, 1, 1, 1.0f, DecoArt.a(primary, 0.65f * alpha));
            drawCornerL(simple, w - 2.0f, 2.0f, arm, -1, 1, 1.0f, DecoArt.a(primary, 0.65f * alpha));
            drawCornerL(simple, 2.0f, h - 2.0f, arm, 1, -1, 1.0f, DecoArt.a(primary, 0.65f * alpha));
            drawCornerL(simple, w - 2.0f, h - 2.0f, arm, -1, -1, 1.0f, DecoArt.a(primary, 0.65f * alpha));
            simple.end();
            return;
        }

        switch (theme) {
            case KILLER -> renderKillerBloodVeins(g, w, h, timeSec, alpha, surge, primary);
            case INNOCENT -> renderInnocentLanternRails(g, w, h, timeSec, alpha, surge, primary, secondary);
            case VIGILANTE -> renderVigilanteTacticalHud(g, w, h, timeSec, alpha, surge, primary, secondary);
            case NEUTRAL -> renderNeutralClockworkEclipse(g, w, h, timeSec, alpha, surge, primary, secondary);
            case NEUTRAL_KILLER -> renderJesterMarionetteGlitch(g, w, h, timeSec, alpha, surge, primary, secondary);
            case MODIFIER -> renderModifierConstellation(g, w, h, timeSec, alpha, surge, primary, secondary);
            case ITEM -> renderItemBlueprintCaliper(g, w, h, timeSec, alpha, surge, primary, secondary);
            case NONE -> {
            }
        }
    }

    /**
     * 杀手阵营：分叉动脉毛细血丝从屏幕四边与四角向内蜿蜒生长，随双搏心跳涨缩，并在选定瞬间迸发暗夜刀芒。
     */
    private void renderKillerBloodVeins(GuiGraphics g, int w, int h, float timeSec,
                                        float alpha, float surge, int primary) {
        float beat = heartbeatWave(timeSec * (1.12f + 0.35f * surge));
        float edgeReach = Mth.clamp(Math.min(w, h) * 0.055f, 11.0f, 22.0f);
        float cornerReach = Mth.clamp(Math.min(w, h) * 0.115f, 22.0f, 44.0f);
        float grow = (0.72f + 0.16f * beat + 0.28f * surge);

        GuiGeo veins = GuiGeo.begin(g);
        int darkRoot = 0xFF54030E;
        int brightTip = DecoArt.mix(primary, 0xFFFF758F, 0.35f + 0.45f * beat);

        // 1) 四角深层主干血丝簇（每角 4 根主血管 + 二级分叉毛细血丝）
        for (int corner = 0; corner < 4; corner++) {
            float ox = (corner & 1) == 0 ? 0.0f : w;
            float oy = (corner < 2) ? 0.0f : h;
            float sx = (corner & 1) == 0 ? 1.0f : -1.0f;
            float sy = (corner < 2) ? 1.0f : -1.0f;
            for (int v = 0; v < 4; v++) {
                int seed = corner * 37 + v * 13 + 7;
                float spread = 0.18f + (v / 3.0f) * 1.22f + (DecoArt.hash(seed) - 0.5f) * 0.16f;
                float baseAngle = (float) Mth.atan2(sy * Mth.sin(spread), sx * Mth.cos(spread));
                float len = cornerReach * (0.68f + 0.42f * DecoArt.hash(seed + 3)) * grow;
                float rootShift = (v - 1.5f) * 5.0f;
                float rx = Mth.clamp(ox + (v < 2 ? sx * Math.abs(rootShift) * 1.4f : 0.0f), 0.0f, w);
                float ry = Mth.clamp(oy + (v >= 2 ? sy * Math.abs(rootShift) * 1.4f : 0.0f), 0.0f, h);
                drawOrganicBloodVein(veins, rx, ry, baseAngle, len, 1.85f + 0.45f * beat,
                        seed, timeSec, darkRoot, brightTip, (0.62f + 0.24f * beat + 0.14f * surge) * alpha, true);
            }
        }

        // 2) 上下左右四边细密毛细血丝（严格收束在外框边缘带内）
        int topBottomCount = Mth.clamp(w / 58, 6, 16);
        for (int i = 0; i < topBottomCount; i++) {
            int seedT = 200 + i * 17;
            float tx = w * ((i + 0.35f + 0.3f * DecoArt.hash(seedT)) / topBottomCount);
            float tLen = edgeReach * (0.55f + 0.55f * DecoArt.hash(seedT + 2)) * grow;
            float tAng = Mth.HALF_PI + (DecoArt.hash(seedT + 5) - 0.5f) * 0.65f;
            drawOrganicBloodVein(veins, tx, 0.0f, tAng, tLen, 1.35f + 0.3f * beat,
                    seedT, timeSec, darkRoot, brightTip, (0.50f + 0.22f * beat + 0.18f * surge) * alpha, i % 2 == 0);

            int seedB = 400 + i * 19;
            float bx = w * ((i + 0.65f - 0.3f * DecoArt.hash(seedB)) / topBottomCount);
            float bLen = edgeReach * (0.55f + 0.55f * DecoArt.hash(seedB + 2)) * grow;
            float bAng = -Mth.HALF_PI + (DecoArt.hash(seedB + 5) - 0.5f) * 0.65f;
            drawOrganicBloodVein(veins, bx, h, bAng, bLen, 1.35f + 0.3f * beat,
                    seedB, timeSec, darkRoot, brightTip, (0.50f + 0.22f * beat + 0.18f * surge) * alpha, i % 2 == 1);
        }

        int sideCount = Mth.clamp(h / 52, 4, 10);
        for (int i = 0; i < sideCount; i++) {
            int seedL = 600 + i * 23;
            float ly = h * ((i + 0.4f + 0.25f * DecoArt.hash(seedL)) / sideCount);
            float lLen = edgeReach * (0.55f + 0.50f * DecoArt.hash(seedL + 2)) * grow;
            float lAng = (DecoArt.hash(seedL + 5) - 0.5f) * 0.65f;
            drawOrganicBloodVein(veins, 0.0f, ly, lAng, lLen, 1.30f + 0.3f * beat,
                    seedL, timeSec, darkRoot, brightTip, (0.48f + 0.22f * beat + 0.18f * surge) * alpha, true);

            int seedR = 800 + i * 29;
            float ry = h * ((i + 0.6f - 0.25f * DecoArt.hash(seedR)) / sideCount);
            float rLen = edgeReach * (0.55f + 0.50f * DecoArt.hash(seedR + 2)) * grow;
            float rAng = Mth.PI + (DecoArt.hash(seedR + 5) - 0.5f) * 0.65f;
            drawOrganicBloodVein(veins, w, ry, rAng, rLen, 1.30f + 0.3f * beat,
                    seedR, timeSec, darkRoot, brightTip, (0.48f + 0.22f * beat + 0.18f * surge) * alpha, true);
        }
        veins.end();

        // 3) 心跳神经脉冲高光与选定瞬间的四角猩红刀芒
        GuiGeo glow = GuiGeo.glow(g);
        float borderPulse = (0.16f + 0.22f * beat + 0.35f * surge) * alpha;
        DecoArt.laserRule(glow, 0, w, 0.9f, 1.3f, primary, borderPulse);
        DecoArt.laserRule(glow, 0, w, h - 0.9f, 1.3f, primary, borderPulse);
        DecoArt.verticalFade(glow, 0.9f, 0, h, 1.3f, primary, borderPulse);
        DecoArt.verticalFade(glow, w - 0.9f, 0, h, 1.3f, primary, borderPulse);

        if (surge > 0.04f) {
            float slashLen = cornerReach * (0.85f + 0.55f * (1.0f - surge));
            int slashCore = DecoArt.a(0xFFFFB3C1, 0.72f * surge * alpha);
            int slashTip = DecoArt.a(primary, 0.0f);
            glow.line(2.0f, 14.0f + slashLen * 0.45f, 14.0f + slashLen * 0.65f, 2.0f, 1.4f, slashTip, slashCore);
            glow.line(w - 2.0f, 14.0f + slashLen * 0.45f, w - 14.0f - slashLen * 0.65f, 2.0f, 1.4f, slashTip, slashCore);
            glow.line(2.0f, h - 14.0f - slashLen * 0.45f, 14.0f + slashLen * 0.65f, h - 2.0f, 1.4f, slashTip, slashCore);
            glow.line(w - 2.0f, h - 14.0f - slashLen * 0.45f, w - 14.0f - slashLen * 0.65f, h - 2.0f, 1.4f, slashTip, slashCore);
        }
        glow.end();
    }

    private static void drawOrganicBloodVein(GuiGeo geo, float startX, float startY, float angle,
                                             float totalLen, float rootThickness, int seed, float timeSec,
                                             int rootRgb, int tipRgb, float alpha, boolean branch) {
        if (alpha <= 0.01f || totalLen < 2.0f) return;
        int segs = 4;
        float stepLen = totalLen / segs;
        float x = startX;
        float y = startY;
        float curAngle = angle;
        for (int s = 0; s < segs; s++) {
            float t0 = s / (float) segs;
            float t1 = (s + 1) / (float) segs;
            float wiggle = (DecoArt.hash(seed + s * 11) - 0.5f) * 0.58f
                    + Mth.sin(timeSec * 2.4f + seed * 0.3f + s) * 0.06f;
            curAngle += wiggle;
            float nx = x + Mth.cos(curAngle) * stepLen;
            float ny = y + Mth.sin(curAngle) * stepLen;
            float thick = Math.max(0.42f, rootThickness * (1.0f - t0 * 0.74f));
            int c0 = DecoArt.a(DecoArt.mix(rootRgb, tipRgb, t0), alpha * (1.0f - t0 * 0.45f));
            int c1 = DecoArt.a(DecoArt.mix(rootRgb, tipRgb, t1), alpha * (1.0f - t1 * 0.85f));
            geo.line(x, y, nx, ny, thick, c0, c1);

            if (branch && (s == 1 || s == 2)) {
                float dir = ((seed + s) & 1) == 0 ? 0.68f : -0.68f;
                float bAng = curAngle + dir;
                float bLen = totalLen * (0.36f - 0.08f * s);
                float bx = x + Mth.cos(bAng) * bLen * 0.55f;
                float by = y + Mth.sin(bAng) * bLen * 0.55f;
                float bAng2 = bAng + dir * 0.35f;
                float bx2 = bx + Mth.cos(bAng2) * bLen * 0.45f;
                float by2 = by + Mth.sin(bAng2) * bLen * 0.45f;
                int bcMid = DecoArt.a(tipRgb, alpha * 0.48f);
                int bcEnd = DecoArt.a(tipRgb, 0.0f);
                geo.line(x, y, bx, by, Math.max(0.38f, thick * 0.58f), c0, bcMid);
                geo.line(bx, by, bx2, by2, 0.36f, bcMid, bcEnd);
            }
            x = nx;
            y = ny;
        }
    }

    /**
     * 平民阵营：卧铺双轨护栏、四角暖色廊灯星芒与沿左右屏缘轻盈上浮的守夜流萤。
     */
    private void renderInnocentLanternRails(GuiGraphics g, int w, int h, float timeSec,
                                            float alpha, float surge, int primary, int secondary) {
        float breathe = 0.5f + 0.5f * Mth.sin(timeSec * 1.5f);
        float inset = 2.5f;
        float arm = Mth.clamp(Math.min(w, h) * 0.095f, 18.0f, 38.0f) * (1.0f + 0.18f * surge);

        GuiGeo rails = GuiGeo.begin(g);
        int outerCol = DecoArt.a(primary, (0.48f + 0.14f * breathe + 0.25f * surge) * alpha);
        int innerCol = DecoArt.a(secondary, (0.34f + 0.14f * breathe + 0.22f * surge) * alpha);

        // 四角双轨卧铺护栏线 + 轨枕刻度
        for (int corner = 0; corner < 4; corner++) {
            float cx = (corner & 1) == 0 ? inset : w - inset;
            float cy = (corner < 2) ? inset : h - inset;
            int dx = (corner & 1) == 0 ? 1 : -1;
            int dy = (corner < 2) ? 1 : -1;
            drawCornerL(rails, cx, cy, arm, dx, dy, 0.95f, outerCol);
            drawCornerL(rails, cx + dx * 2.4f, cy + dy * 2.4f, arm * 0.72f, dx, dy, 0.6f, innerCol);
            for (int tie = 1; tie <= 3; tie++) {
                float off = tie * (arm * 0.21f);
                rails.line(cx + dx * off, cy, cx + dx * off, cy + dy * 2.4f, 0.55f, innerCol);
                rails.line(cx, cy + dy * off, cx + dx * 2.4f, cy + dy * off, 0.55f, innerCol);
            }
        }

        // 四边中央柔光导轨
        DecoArt.laserRule(rails, arm + 8.0f, w - arm - 8.0f, inset, 0.7f, primary, (0.28f + 0.22f * surge) * alpha);
        DecoArt.laserRule(rails, arm + 8.0f, w - arm - 8.0f, h - inset, 0.7f, primary, (0.28f + 0.22f * surge) * alpha);
        DecoArt.verticalFade(rails, inset, arm + 8.0f, h - arm - 8.0f, 0.7f, primary, (0.26f + 0.20f * surge) * alpha);
        DecoArt.verticalFade(rails, w - inset, arm + 8.0f, h - arm - 8.0f, 0.7f, primary, (0.26f + 0.20f * surge) * alpha);
        rails.end();

        GuiGeo glow = GuiGeo.glow(g);
        float starR = 3.2f + 0.9f * breathe + 1.8f * surge;
        float[][] anchors = {{inset + 3.5f, inset + 3.5f}, {w - inset - 3.5f, inset + 3.5f},
                {inset + 3.5f, h - inset - 3.5f}, {w - inset - 3.5f, h - inset - 3.5f}};
        for (float[] a : anchors) {
            DecoArt.starMote(glow, a[0], a[1], starR, DecoArt.a(secondary, (0.75f + 0.25f * surge) * alpha));
            if (surge > 0.03f) {
                float rr = 4.0f + (1.0f - surge) * 18.0f;
                glow.ring(a[0], a[1], rr, rr + 0.9f, DecoArt.a(primary, 0.45f * surge * alpha));
            }
        }

        // 左右屏缘守夜暖萤微尘
        for (int i = 0; i < 16; i++) {
            float hs = DecoArt.hash(i * 31 + 9);
            boolean leftSide = (i & 1) == 0;
            float mx = leftSide
                    ? 2.0f + DecoArt.hash(i * 17 + 3) * 11.0f
                    : w - 2.0f - DecoArt.hash(i * 17 + 3) * 11.0f;
            float my = h - ((timeSec * (8.0f + hs * 10.0f) + DecoArt.hash(i * 43 + 5) * h) % h);
            mx += Mth.sin(timeSec * (1.2f + hs) + i) * 1.6f;
            float fade = Mth.clamp(Math.min(my, h - my) / 28.0f, 0.0f, 1.0f);
            float twinkle = 0.4f + 0.6f * (0.5f + 0.5f * Mth.sin(timeSec * 2.3f + i * 1.7f));
            int col = (i % 3 == 0) ? primary : secondary;
            DecoArt.starMote(glow, mx, my, 1.3f + hs * 1.1f,
                    DecoArt.a(col, 0.52f * fade * twinkle * alpha));
        }
        glow.end();
    }

    /**
     * 警长阵营：四角左轮弹巢步进锁定准星、四边毫米测距游标尺与双路周界雷达激光巡检。
     */
    private void renderVigilanteTacticalHud(GuiGraphics g, int w, int h, float timeSec,
                                            float alpha, float surge, int primary, int secondary) {
        float lockOffset = surge * 7.5f;
        float arm = Mth.clamp(Math.min(w, h) * 0.085f, 16.0f, 32.0f);
        float perim = 2.0f * (w + h);
        float scanA = (timeSec * (perim * 0.28f)) % perim;
        float scanB = (scanA + perim * 0.5f) % perim;

        GuiGeo hud = GuiGeo.begin(g);
        // 1) 四边毫米测距游标刻度（雷达扫过时动态提亮为铂白冰青）
        float tickStep = 14.0f;
        for (float x = 22.0f; x < w - 22.0f; x += tickStep) {
            int idx = Math.round(x / tickStep);
            boolean major = (idx % 5) == 0;
            float lenT = major ? 4.4f : 2.2f;
            float boostT = radarProximity(x, scanA, scanB, perim, 42.0f);
            int colT = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, boostT),
                    (0.24f + (major ? 0.16f : 0.0f) + 0.55f * boostT + 0.18f * surge) * alpha);
            hud.line(x, 0.5f, x, 0.5f + lenT + boostT * 1.5f, major ? 0.85f : 0.6f, colT);

            float distBottom = w + h + (w - x);
            float boostB = radarProximity(distBottom, scanA, scanB, perim, 42.0f);
            int colB = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, boostB),
                    (0.24f + (major ? 0.16f : 0.0f) + 0.55f * boostB + 0.18f * surge) * alpha);
            hud.line(x, h - 0.5f, x, h - 0.5f - lenT - boostB * 1.5f, major ? 0.85f : 0.6f, colB);
        }
        for (float y = 22.0f; y < h - 22.0f; y += tickStep) {
            int idx = Math.round(y / tickStep);
            boolean major = (idx % 5) == 0;
            float lenS = major ? 4.4f : 2.2f;
            float distRight = w + y;
            float boostR = radarProximity(distRight, scanA, scanB, perim, 42.0f);
            int colR = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, boostR),
                    (0.24f + (major ? 0.16f : 0.0f) + 0.55f * boostR + 0.18f * surge) * alpha);
            hud.line(w - 0.5f, y, w - 0.5f - lenS - boostR * 1.5f, y, major ? 0.85f : 0.6f, colR);

            float distLeft = 2.0f * w + h + (h - y);
            float boostL = radarProximity(distLeft, scanA, scanB, perim, 42.0f);
            int colL = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, boostL),
                    (0.24f + (major ? 0.16f : 0.0f) + 0.55f * boostL + 0.18f * surge) * alpha);
            hud.line(0.5f, y, 0.5f + lenS + boostL * 1.5f, y, major ? 0.85f : 0.6f, colL);
        }

        // 2) 四角左轮六巢步进锁定环 + 战术准星角标
        float cylinderAngle = (revolverStepCount - surge) * (Mth.PI / 3.0f);
        float cylR = Mth.clamp(Math.min(w, h) * 0.095f, 19.0f, 34.0f);
        int bracketCol = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, 0.35f * surge),
                (0.78f + 0.22f * surge) * alpha);
        int subCol = DecoArt.a(secondary, (0.52f + 0.28f * surge) * alpha);

        float[][] corners = {
                {0.0f, 0.0f, 1.0f, 1.0f, 0.0f, Mth.HALF_PI},
                {w, 0.0f, -1.0f, 1.0f, Mth.HALF_PI, Mth.PI},
                {w, h, -1.0f, -1.0f, Mth.PI, Mth.PI * 1.5f},
                {0.0f, h, 1.0f, -1.0f, Mth.PI * 1.5f, Mth.TWO_PI}
        };
        for (float[] c : corners) {
            float ox = c[0];
            float oy = c[1];
            int dx = c[2] > 0 ? 1 : -1;
            int dy = c[3] > 0 ? 1 : -1;
            float bx = ox + dx * (2.5f + lockOffset);
            float by = oy + dy * (2.5f + lockOffset);
            drawCornerL(hud, bx, by, arm, dx, dy, 1.15f, bracketCol);
            hud.line(bx + dx * 4.5f, by + dy * 1.5f, bx + dx * 4.5f, by + dy * 5.5f, 0.75f, bracketCol);
            hud.line(bx + dx * 1.5f, by + dy * 4.5f, bx + dx * 5.5f, by + dy * 4.5f, 0.75f, bracketCol);

            hud.arc(ox, oy, cylR, cylR + 0.85f, 1.0f, c[4] + 0.08f, c[5] - 0.08f, subCol, bracketCol);
            for (int ch = 0; ch < 6; ch++) {
                float ang = cylinderAngle + ch * (Mth.TWO_PI / 6.0f);
                float tx = ox + Mth.cos(ang) * (cylR * 0.78f);
                float ty = oy + Mth.sin(ang) * (cylR * 0.78f);
                if (tx >= 1.5f && tx <= w - 1.5f && ty >= 1.5f && ty <= h - 1.5f) {
                    hud.ring(tx, ty, 1.3f, 2.1f, bracketCol);
                }
            }
        }
        hud.end();

        // 3) 双路周界雷达扫描彗星光头
        GuiGeo glow = GuiGeo.glow(g);
        drawPerimeterComet(glow, w, h, scanA, perim, 34.0f, primary, alpha);
        drawPerimeterComet(glow, w, h, scanB, perim, 34.0f, secondary, 0.85f * alpha);
        glow.end();
    }

    private static float radarProximity(float pos, float scanA, float scanB, float perim, float radius) {
        float da = Math.abs(pos - scanA);
        da = Math.min(da, perim - da);
        float db = Math.abs(pos - scanB);
        db = Math.min(db, perim - db);
        float d = Math.min(da, db);
        return d >= radius ? 0.0f : 1.0f - (d / radius);
    }

    private static void drawPerimeterComet(GuiGeo glow, int w, int h, float headPos, float perim,
                                           float tailLen, int color, float alpha) {
        int steps = 8;
        float ds = tailLen / steps;
        for (int i = 0; i < steps; i++) {
            float p0 = Math.floorMod(Math.round(headPos - i * ds), Math.max(1, Math.round(perim)));
            float p1 = Math.floorMod(Math.round(headPos - (i + 1) * ds), Math.max(1, Math.round(perim)));
            float[] xy0 = perimeterPoint(w, h, p0);
            float[] xy1 = perimeterPoint(w, h, p1);
            if (Math.hypot(xy1[0] - xy0[0], xy1[1] - xy0[1]) > ds * 2.2f) continue;
            float f0 = 1.0f - (i / (float) steps);
            float f1 = 1.0f - ((i + 1) / (float) steps);
            glow.line(xy0[0], xy0[1], xy1[0], xy1[1], 1.6f,
                    DecoArt.a(DecoArt.mix(color, DecoArt.SPECULAR, f0 * 0.6f), 0.75f * f0 * alpha),
                    DecoArt.a(color, 0.75f * f1 * alpha));
        }
        float[] head = perimeterPoint(w, h, headPos);
        DecoArt.starMote(glow, head[0], head[1], 3.2f, DecoArt.a(DecoArt.SPECULAR, 0.85f * alpha));
    }

    private static float[] perimeterPoint(int w, int h, float s) {
        float perim = Math.max(1.0f, 2.0f * (w + h));
        float p = ((s % perim) + perim) % perim;
        float pad = 1.2f;
        if (p < w) return new float[]{p, pad};
        p -= w;
        if (p < h) return new float[]{w - pad, p};
        p -= h;
        if (p < w) return new float[]{w - p, h - pad};
        p -= w;
        return new float[]{pad, h - p};
    }

    /**
     * 独立胜利/特殊中立：四角反向啮合的鎏金怀表星盘齿轮、装饰艺术阶梯金线与切向流金星尘。
     */
    private void renderNeutralClockworkEclipse(GuiGraphics g, int w, int h, float timeSec,
                                               float alpha, float surge, int primary, int secondary) {
        float rot = timeSec * 0.38f + (1.0f - surge) * 0.45f;
        float rInner = Mth.clamp(Math.min(w, h) * 0.08f, 17.0f, 28.0f);
        float rOuter = rInner + Mth.clamp(Math.min(w, h) * 0.035f, 7.0f, 13.0f);

        GuiGeo gold = GuiGeo.begin(g);
        int brightGold = DecoArt.a(DecoArt.mix(primary, DecoArt.SPECULAR, 0.25f), (0.76f + 0.24f * surge) * alpha);
        int antiqueGold = DecoArt.a(secondary, (0.56f + 0.24f * surge) * alpha);

        float[][] corners = {
                {0.0f, 0.0f, 0.0f, Mth.HALF_PI, 1.0f, 1.0f},
                {w, 0.0f, Mth.HALF_PI, Mth.PI, -1.0f, 1.0f},
                {w, h, Mth.PI, Mth.PI * 1.5f, -1.0f, -1.0f},
                {0.0f, h, Mth.PI * 1.5f, Mth.TWO_PI, 1.0f, -1.0f}
        };
        for (int ci = 0; ci < 4; ci++) {
            float[] c = corners[ci];
            float ox = c[0];
            float oy = c[1];
            gold.arc(ox, oy, rInner, rInner + 0.85f, 1.0f, c[2] + 0.05f, c[3] - 0.05f, brightGold, brightGold);
            gold.arc(ox, oy, rOuter, rOuter + 0.75f, 1.0f, c[2] + 0.05f, c[3] - 0.05f, antiqueGold, brightGold);

            // 正向齿轮齿刻度与反向怀表指针菱标
            int teeth = 16;
            for (int t = 0; t < teeth; t++) {
                float ang = rot * ((ci & 1) == 0 ? 1.0f : -1.0f) + t * (Mth.TWO_PI / teeth);
                float cos = Mth.cos(ang);
                float sin = Mth.sin(ang);
                float px0 = ox + cos * (rInner + 1.0f);
                float py0 = oy + sin * (rInner + 1.0f);
                float px1 = ox + cos * (rInner + ((t & 1) == 0 ? 4.2f : 2.4f));
                float py1 = oy + sin * (rInner + ((t & 1) == 0 ? 4.2f : 2.4f));
                if (px1 >= 0.5f && px1 <= w - 0.5f && py1 >= 0.5f && py1 <= h - 0.5f) {
                    gold.line(px0, py0, px1, py1, (t & 1) == 0 ? 0.95f : 0.6f, brightGold);
                }
            }
            float handAng = c[2] + Mth.PI * 0.25f + Mth.sin(timeSec * 1.6f + ci) * 0.28f;
            float hx = ox + Mth.cos(handAng) * (rOuter + 3.5f);
            float hy = oy + Mth.sin(handAng) * (rOuter + 3.5f);
            gold.line(ox, oy, hx, hy, 0.8f, antiqueGold, brightGold);
            gold.diamond(hx, hy, 2.0f, 2.0f, brightGold);
        }

        // 四边装饰艺术阶梯金丝与中点天平菱章
        float spanPad = rOuter + 10.0f;
        DecoArt.laserRule(gold, spanPad, w - spanPad, 2.0f, 0.75f, primary, (0.45f + 0.28f * surge) * alpha);
        DecoArt.laserRule(gold, spanPad, w - spanPad, h - 2.0f, 0.75f, primary, (0.45f + 0.28f * surge) * alpha);
        DecoArt.verticalFade(gold, 2.0f, spanPad, h - spanPad, 0.75f, primary, (0.42f + 0.25f * surge) * alpha);
        DecoArt.verticalFade(gold, w - 2.0f, spanPad, h - spanPad, 0.75f, primary, (0.42f + 0.25f * surge) * alpha);

        gold.diamondOutline(w * 0.5f, 2.5f, 4.5f, 2.2f, 0.75f, brightGold);
        gold.diamondOutline(w * 0.5f, h - 2.5f, 4.5f, 2.2f, 0.75f, brightGold);
        gold.end();

        GuiGeo glow = GuiGeo.glow(g);
        for (int i = 0; i < 14; i++) {
            float hs = DecoArt.hash(i * 29 + 11);
            boolean topEdge = (i & 1) == 0;
            float sx = ((timeSec * (14.0f + hs * 16.0f) + DecoArt.hash(i * 13 + 7) * w) % w);
            float sy = topEdge ? 2.0f + hs * 5.0f : h - 2.0f - hs * 5.0f;
            float fade = Mth.clamp(Math.min(sx, w - sx) / 40.0f, 0.0f, 1.0f);
            DecoArt.starMote(glow, sx, sy, 1.3f + hs * 1.2f,
                    DecoArt.a(primary, (0.48f + 0.30f * surge) * fade * alpha));
        }
        glow.end();
    }

    /**
     * 杀手方中立（小丑/诡术）：四角紧绷震颤的提线木偶丝弦、菱形诡术印记与边缘色散故障切片。
     */
    private void renderJesterMarionetteGlitch(GuiGraphics g, int w, int h, float timeSec,
                                              float alpha, float surge, int primary, int secondary) {
        float reachX = Mth.clamp(w * 0.095f, 26.0f, 54.0f);
        float reachY = Mth.clamp(h * 0.12f, 22.0f, 46.0f);
        float pluckAmp = (0.8f + 3.6f * surge) * Mth.sin(timeSec * 19.0f);

        GuiGeo loom = GuiGeo.begin(g);
        // 1) 四角交织提线木偶丝弦（选定时产生横向拨弦震颤波）
        float[][] corners = {{0, 0, 1, 1}, {w, 0, -1, 1}, {w, h, -1, -1}, {0, h, 1, -1}};
        for (int ci = 0; ci < 4; ci++) {
            float ox = corners[ci][0];
            float oy = corners[ci][1];
            float sx = corners[ci][2];
            float sy = corners[ci][3];
            for (int s = 1; s <= 4; s++) {
                float t = s / 4.0f;
                float ax = ox + sx * (reachX * t);
                float ay = oy;
                float bx = ox;
                float by = oy + sy * (reachY * (1.25f - t * 0.85f));
                float mx = (ax + bx) * 0.5f + sx * pluckAmp * (s % 2 == 0 ? 0.65f : -0.65f);
                float my = (ay + by) * 0.5f + sy * pluckAmp * (s % 2 == 0 ? -0.65f : 0.65f);
                int col = DecoArt.a((s & 1) == 0 ? secondary : primary,
                        (0.38f + 0.14f * (s % 2) + 0.28f * surge) * alpha);
                loom.line(ax, ay, mx, my, 0.65f, col);
                loom.line(mx, my, bx, by, 0.65f, col);
            }

            // 小丑扑克双菱印记（♦）
            float dx = ox + sx * (reachX * 0.30f);
            float dy = oy + sy * (reachY * 0.30f);
            float pulse = 1.0f + 0.18f * Mth.sin(timeSec * 4.5f + ci) + 0.28f * surge;
            loom.diamondOutline(dx + 0.9f, dy, 3.2f * pulse, 4.6f * pulse, 0.7f,
                    DecoArt.a(secondary, 0.58f * alpha));
            loom.diamondOutline(dx - 0.6f, dy, 3.2f * pulse, 4.6f * pulse, 0.75f,
                    DecoArt.a(primary, 0.82f * alpha));
            loom.diamond(dx, dy, 1.4f * pulse, 2.1f * pulse, DecoArt.a(DecoArt.SPECULAR, 0.75f * alpha));
        }
        loom.end();

        // 2) 青品双色幻觉色散故障切片（仅在屏幕四边 14px 边缘带内闪烁跳变）
        int tickSlot = (int) (timeSec * 14.0f);
        float glitchActivity = surge > 0.05f ? (0.45f + 0.55f * surge)
                : (DecoArt.hash(tickSlot * 7 + 3) > 0.52f ? 0.55f : 0.15f);
        GuiGeo glow = GuiGeo.glow(g);
        int sliceCount = surge > 0.1f ? 12 : 6;
        for (int i = 0; i < sliceCount; i++) {
            int seed = tickSlot * 31 + i * 17;
            if (DecoArt.hash(seed) > glitchActivity + 0.25f) continue;
            boolean horizontalEdge = (i & 1) == 0;
            if (horizontalEdge) {
                boolean top = (i & 2) == 0;
                float x0 = DecoArt.hash(seed + 1) * (w - 46.0f);
                float sw = 14.0f + DecoArt.hash(seed + 2) * 34.0f;
                float y = top ? 1.0f + DecoArt.hash(seed + 3) * 6.0f : h - 2.5f - DecoArt.hash(seed + 3) * 6.0f;
                glow.rect(x0 - 1.8f, y, x0 + sw - 1.8f, y + 1.1f,
                        DecoArt.a(secondary, 0.42f * glitchActivity * alpha));
                glow.rect(x0 + 1.8f, y + 0.5f, x0 + sw + 1.8f, y + 1.6f,
                        DecoArt.a(primary, 0.48f * glitchActivity * alpha));
            } else {
                boolean left = (i & 2) == 0;
                float y0 = DecoArt.hash(seed + 4) * (h - 28.0f);
                float sh = 8.0f + DecoArt.hash(seed + 5) * 20.0f;
                float x = left ? 1.0f + DecoArt.hash(seed + 6) * 7.0f : w - 8.0f + DecoArt.hash(seed + 6) * 5.0f;
                glow.rect(x, y0 - 1.5f, x + 1.4f, y0 + sh - 1.5f,
                        DecoArt.a(secondary, 0.42f * glitchActivity * alpha));
                glow.rect(x + 1.1f, y0 + 1.5f, x + 2.5f, y0 + sh + 1.5f,
                        DecoArt.a(primary, 0.48f * glitchActivity * alpha));
            }
        }
        glow.end();
    }

    /**
     * 修饰符类别：沿四周屏缘呼吸连结的棱镜星轨符文节点阵。
     */
    private void renderModifierConstellation(GuiGraphics g, int w, int h, float timeSec,
                                             float alpha, float surge, int primary, int secondary) {
        GuiGeo geo = GuiGeo.begin(g);
        int nodes = 5;
        float prevTx = -1.0f;
        float prevBx = -1.0f;
        for (int i = 0; i < nodes; i++) {
            float t = (i + 0.5f) / nodes;
            float nx = Mth.lerp(t, 24.0f, w - 24.0f) + Mth.sin(timeSec * 1.1f + i * 1.9f) * 6.0f;
            float topY = 3.2f + DecoArt.hash(i * 19 + 3) * 4.5f;
            float botY = h - 3.2f - DecoArt.hash(i * 23 + 5) * 4.5f;
            if (prevTx >= 0.0f) {
                geo.line(prevTx, 4.5f, nx, topY, 0.6f, DecoArt.a(primary, (0.28f + 0.25f * surge) * alpha));
                geo.line(prevBx, h - 4.5f, nx, botY, 0.6f, DecoArt.a(secondary, (0.28f + 0.25f * surge) * alpha));
            }
            prevTx = nx;
            prevBx = nx;
            DecoArt.starMote(geo, nx, topY, 2.4f + surge * 1.2f, DecoArt.a(primary, 0.78f * alpha));
            DecoArt.starMote(geo, nx, botY, 2.4f + surge * 1.2f, DecoArt.a(secondary, 0.78f * alpha));
        }
        float arm = 22.0f;
        int cCol = DecoArt.a(primary, (0.65f + 0.3f * surge) * alpha);
        drawCornerL(geo, 2.5f, 2.5f, arm, 1, 1, 0.9f, cCol);
        drawCornerL(geo, w - 2.5f, 2.5f, arm, -1, 1, 0.9f, cCol);
        drawCornerL(geo, 2.5f, h - 2.5f, arm, 1, -1, 0.9f, cCol);
        drawCornerL(geo, w - 2.5f, h - 2.5f, arm, -1, -1, 0.9f, cCol);
        geo.end();
    }

    /**
     * 随身物品 / 地图规则：列车工程蓝图游标卡尺与分段虚线外框。
     */
    private void renderItemBlueprintCaliper(GuiGraphics g, int w, int h, float timeSec,
                                            float alpha, float surge, int primary, int secondary) {
        GuiGeo geo = GuiGeo.begin(g);
        float arm = 20.0f + surge * 5.0f;
        int mainCol = DecoArt.a(primary, (0.68f + 0.28f * surge) * alpha);
        int dashCol = DecoArt.a(secondary, (0.32f + 0.20f * surge) * alpha);

        drawCornerL(geo, 2.5f, 2.5f, arm, 1, 1, 1.0f, mainCol);
        drawCornerL(geo, w - 2.5f, 2.5f, arm, -1, 1, 1.0f, mainCol);
        drawCornerL(geo, 2.5f, h - 2.5f, arm, 1, -1, 1.0f, mainCol);
        drawCornerL(geo, w - 2.5f, h - 2.5f, arm, -1, -1, 1.0f, mainCol);

        float scroll = (timeSec * 12.0f) % 16.0f;
        for (float x = 32.0f + scroll; x < w - 36.0f; x += 16.0f) {
            geo.line(x, 2.2f, Math.min(w - 32.0f, x + 7.0f), 2.2f, 0.65f, dashCol);
            geo.line(x, h - 2.2f, Math.min(w - 32.0f, x + 7.0f), h - 2.2f, 0.65f, dashCol);
        }
        geo.end();
    }

    // ==================== 边缘几何与贴图工具 ====================

    private static void drawPerimeterWash(GuiGeo geo, int w, int h, float bandH, float bandV,
                                          int rgb, float edgeAlpha) {
        if (edgeAlpha <= 0.004f) return;
        int edge = DecoArt.a(rgb, edgeAlpha);
        int clear = DecoArt.a(rgb, 0.0f);
        geo.rectH(0, 0, bandH, h, edge, clear);
        geo.rectH(w - bandH, 0, w, h, clear, edge);
        geo.rectV(0, 0, w, bandV, edge, clear);
        geo.rectV(0, h - bandV, w, h, clear, edge);
    }

    private static void drawCornerL(GuiGeo geo, float x, float y, float arm,
                                    int dx, int dy, float thickness, int color) {
        geo.line(x, y, x + dx * arm, y, thickness, color);
        geo.line(x, y, x, y + dy * arm, thickness, color);
    }

    private boolean isBloodTendrilsTextureAvailable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        ResourceManager rm = mc.getResourceManager();
        if (rm == null) return false;
        if (rm != cachedResourceManager) {
            cachedResourceManager = rm;
            try {
                bloodTendrilsAvailable = rm.getResource(BLOOD_TENDRILS_TEX).isPresent();
            } catch (Throwable ignored) {
                bloodTendrilsAvailable = false;
            }
        }
        return bloodTendrilsAvailable;
    }

    /**
     * 以 8-Quad 环形渐隐网格渲染 {@code blood_tendrils.png}：外框顶点保持满强度猩红低 SAN 血丝，
     * 内圈边界顶点平滑衰减至 alpha=0，确保血丝严格停留在屏幕边缘带内，绝不污染中央阅读区域。
     */
    private static void renderEdgeMaskedBloodTexture(GuiGraphics g, int w, int h,
                                                     float marginX, float marginY,
                                                     float uvZoom, float alpha) {
        if (alpha <= 0.005f) return;
        float x0 = 0.0f;
        float x1 = Mth.clamp(marginX, 8.0f, w * 0.42f);
        float x2 = w - x1;
        float x3 = w;
        float y0 = 0.0f;
        float y1 = Mth.clamp(marginY, 8.0f, h * 0.42f);
        float y2 = h - y1;
        float y3 = h;

        float u0 = uvZoom;
        float u3 = 1.0f - uvZoom;
        float u1 = Mth.lerp(x1 / w, u0, u3);
        float u2 = Mth.lerp(x2 / w, u0, u3);
        float v0 = uvZoom;
        float v3 = 1.0f - uvZoom;
        float v1 = Mth.lerp(y1 / h, v0, v3);
        float v2 = Mth.lerp(y2 / h, v0, v3);

        int outer = DecoArt.a(0xFFFF3B56, alpha);
        int inner = DecoArt.a(0xFFFF3B56, 0.0f);

        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.setShaderTexture(0, BLOOD_TENDRILS_TEX);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        try {
            Matrix4f pose = g.pose().last().pose();
            BufferBuilder buf = Tesselator.getInstance().begin(
                    VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            // 顶边三段（左上角 / 顶中 / 右上角）
            texQuad(buf, pose, x0, y0, u0, v0, outer, x0, y1, u0, v1, outer, x1, y1, u1, v1, inner, x1, y0, u1, v0, outer);
            texQuad(buf, pose, x1, y0, u1, v0, outer, x1, y1, u1, v1, inner, x2, y1, u2, v1, inner, x2, y0, u2, v0, outer);
            texQuad(buf, pose, x2, y0, u2, v0, outer, x2, y1, u2, v1, inner, x3, y1, u3, v1, outer, x3, y0, u3, v0, outer);
            // 左右中段
            texQuad(buf, pose, x0, y1, u0, v1, outer, x0, y2, u0, v2, outer, x1, y2, u1, v2, inner, x1, y1, u1, v1, inner);
            texQuad(buf, pose, x2, y1, u2, v1, inner, x2, y2, u2, v2, inner, x3, y2, u3, v2, outer, x3, y1, u3, v1, outer);
            // 底边三段（左下角 / 底中 / 右下角）
            texQuad(buf, pose, x0, y2, u0, v2, outer, x0, y3, u0, v3, outer, x1, y3, u1, v3, outer, x1, y2, u1, v2, inner);
            texQuad(buf, pose, x1, y2, u1, v2, inner, x1, y3, u1, v3, outer, x2, y3, u2, v3, outer, x2, y2, u2, v2, inner);
            texQuad(buf, pose, x2, y2, u2, v2, inner, x2, y3, u2, v3, outer, x3, y3, u3, v3, outer, x3, y2, u3, v2, outer);
            MeshData mesh = buf.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void texQuad(BufferBuilder buf, Matrix4f pose,
                                float x0, float y0, float u0, float v0, int c0,
                                float x1, float y1, float u1, float v1, int c1,
                                float x2, float y2, float u2, float v2, int c2,
                                float x3, float y3, float u3, float v3, int c3) {
        buf.addVertex(pose, x0, y0, 0.0f).setUv(u0, v0).setColor(c0);
        buf.addVertex(pose, x1, y1, 0.0f).setUv(u1, v1).setColor(c1);
        buf.addVertex(pose, x2, y2, 0.0f).setUv(u2, v2).setColor(c2);
        buf.addVertex(pose, x3, y3, 0.0f).setUv(u3, v3).setColor(c3);
    }
}
