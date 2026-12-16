package com.habitrain.core.client.gui;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 「星夜快车」视觉语言：投票、开局、结算三处共用的配色与列车主题美术组件。
 *
 * <p>风格取 Art Deco 豪华列车：午夜蓝底、黄铜描金、香槟色文字、车窗暖灯。
 * 所有组件都是无状态的纯绘制函数（翻牌器除外），动画量由调用方传入的时间/进度驱动。
 * 车票本身见 {@link TicketArt}。</p>
 */
final class RailArt {
    // ---- 午夜蓝 ----
    static final int NIGHT_0 = 0xFF04060D;
    static final int NIGHT_1 = 0xFF0A1022;
    static final int NIGHT_2 = 0xFF111A33;
    static final int NIGHT_3 = 0xFF1A2748;
    static final int NIGHT_4 = 0xFF26375E;
    // ---- 黄铜 ----
    static final int BRASS_DIM = 0xFF8A6A35;
    static final int BRASS = 0xFFD0A658;
    static final int BRASS_LIGHT = 0xFFF4D894;
    static final int CHAMPAGNE = 0xFFFFF4DA;
    // ---- 点缀 ----
    static final int LAMP = 0xFFFFB55E;
    static final int RUBY = 0xFFFF5A64;
    // ---- 文字 ----
    static final int TEXT = 0xFFEEE8DA;
    static final int TEXT_MUTED = 0xFF9EA7BE;
    static final int TEXT_FAINT = 0xFF5E6884;

    private RailArt() {
    }

    static int a(int color, int alpha) {
        return TransitionFx.withAlpha(color, alpha);
    }

    static int a(int color, float alpha01) {
        return TransitionFx.withAlpha(color, Math.round(255.0f * Mth.clamp(alpha01, 0.0f, 1.0f)));
    }

    // ==================== 列车与蒸汽 ====================

    /**
     * 小型蒸汽列车剪影（车头朝右）：车头 + 两节亮灯客车 + 车头灯光束。
     *
     * @param noseX 车头最前端 x
     * @param railY 轨面 y
     * @param s     缩放（1 = 约 52×10 像素）
     * @param alpha 整体不透明度 0..1
     */
    static void drawTrain(GuiGraphics g, float noseX, float railY, float s, float time, float alpha, float wheelSpin) {
        drawTrain(g, noseX, railY, s, time, alpha, wheelSpin, Float.POSITIVE_INFINITY);
    }

    static void drawTrain(GuiGraphics g, float noseX, float railY, float s, float time, float alpha, float wheelSpin,
                          float maxBeamX) {
        drawTrain(g, noseX, railY, s, time, alpha, wheelSpin, maxBeamX, true);
    }

    static void drawTrain(GuiGraphics g, float noseX, float railY, float s, float time, float alpha, float wheelSpin,
                          float maxBeamX, boolean headlightOn) {
        if (alpha <= 0.01f) {
            return;
        }
        int body = a(0xFF0E1430, alpha);
        int bodyTop = a(0xFF223260, alpha);
        int trim = a(BRASS, alpha);
        int window = a(LAMP, alpha);
        GuiGeo geo = GuiGeo.begin(g);
        float y = railY;
        // 客车 ×2
        for (int car = 0; car < 2; car++) {
            float right = noseX - 21.0f * s - car * 16.0f * s;
            float left = right - 14.5f * s;
            geo.rectV(left, y - 8.0f * s, right, y - 1.6f * s, bodyTop, body);
            geo.rect(left - 0.5f * s, y - 8.6f * s, right + 0.5f * s, y - 7.8f * s, trim);
            for (int win = 0; win < 3; win++) {
                float wx = left + 1.6f * s + win * 4.4f * s;
                geo.rect(wx, y - 6.6f * s, wx + 2.8f * s, y - 4.4f * s, window);
            }
            geo.rect(left, y - 3.0f * s, right, y - 2.5f * s, a(BRASS_DIM, alpha));
            geo.rect(right, y - 4.0f * s, right + 1.5f * s, y - 3.2f * s, body);
            for (int wh = 0; wh < 2; wh++) {
                geo.disc(left + 3.0f * s + wh * 8.5f * s, y - 1.1f * s, 1.3f * s, a(0xFF05070F, alpha));
            }
        }
        // 车头：驾驶室 + 锅炉 + 烟囱 + 排障器
        float cabL = noseX - 19.5f * s;
        geo.rectV(cabL, y - 9.0f * s, cabL + 6.5f * s, y - 1.6f * s, bodyTop, body);
        geo.rect(cabL - 0.8f * s, y - 10.0f * s, cabL + 7.3f * s, y - 9.0f * s, trim);
        geo.rect(cabL + 1.5f, y - 7.6f * s, cabL + 4.8f * s, y - 5.4f * s, window);
        geo.rectV(cabL + 6.5f * s, y - 6.8f * s, noseX - 3.0f * s, y - 1.6f * s, bodyTop, body);
        geo.rect(cabL + 6.5f * s, y - 4.6f * s, noseX - 3.0f * s, y - 4.0f * s, trim);
        geo.rect(noseX - 7.0f * s, y - 9.6f * s, noseX - 5.0f * s, y - 6.8f * s, body);
        geo.rect(noseX - 7.4f * s, y - 10.2f * s, noseX - 4.6f * s, y - 9.6f * s, trim);
        geo.rect(noseX - 11.0f * s, y - 8.0f * s, noseX - 9.4f * s, y - 6.8f * s, trim);
        geo.tri(noseX - 3.0f * s, y - 4.2f * s, body, noseX, y, body, noseX - 3.0f * s, y, body);
        float spokeA = wheelSpin;
        for (int wh = 0; wh < 3; wh++) {
            float wx = cabL + 2.2f * s + wh * 5.2f * s;
            float r = wh == 0 ? 1.9f * s : 1.6f * s;
            geo.disc(wx, y - r, r, a(0xFF05070F, alpha));
            geo.line(wx - Mth.cos(spokeA) * r * 0.8f, y - r - Mth.sin(spokeA) * r * 0.8f,
                    wx + Mth.cos(spokeA) * r * 0.8f, y - r + Mth.sin(spokeA) * r * 0.8f, 0.6f, a(BRASS_DIM, alpha));
        }
        geo.line(cabL + 2.2f * s, y - 1.8f * s, cabL + 12.6f * s, y - 1.8f * s, 0.7f * s, a(BRASS_DIM, alpha));
        geo.end();

        if (headlightOn) {
            GuiGeo beam = GuiGeo.glow(g);
            float hx = noseX - 2.6f * s;
            float hy = y - 5.4f * s;
            float fullReach = 30.0f * s;
            float reach = Float.isFinite(maxBeamX) ? Math.min(fullReach, Math.max(0.0f, maxBeamX - hx)) : fullReach;
            if (reach > 0.6f) {
                float ratio = reach / Math.max(0.001f, fullReach);
                float farHalfY = Mth.lerp(ratio, 0.8f * s, 5.0f * s);
                beam.quad(hx, hy - 0.8f * s, a(BRASS_LIGHT, 0.48f * alpha * Math.min(1.0f, ratio * 1.4f)),
                        hx + reach, hy - farHalfY, a(BRASS_LIGHT, 0),
                        hx + reach, hy + farHalfY, a(BRASS_LIGHT, 0),
                        hx, hy + 0.8f * s, a(BRASS_LIGHT, 0.48f * alpha * Math.min(1.0f, ratio * 1.4f)));
            }
            float headGlowRx = Float.isFinite(maxBeamX)
                    ? Math.min(4.5f * s, Math.max(0.8f, maxBeamX - hx))
                    : 4.5f * s;
            if (headGlowRx > 0.8f) {
                beam.softGlow(hx, hy, headGlowRx, 4.2f * s, BRASS_LIGHT, Math.round(140 * alpha));
            }
            beam.softGlow(noseX - 30.0f * s, y - 5.0f * s, 26.0f * s, 6.0f * s, LAMP, Math.round(40 * alpha));
            beam.end();
        }
    }

    // ==================== 顶棚发车牌 ====================

    /** 发车牌底色（上→下渐变）。 */
    static final int PANEL_TOP = 0xFF111A36;
    static final int PANEL_BOTTOM = 0xFF080D1F;
    static final int STEEL = 0xFF5B6C96;

    /** 屏幕上缘一道很淡的压暗，让面板像嵌在车站顶棚上，同时保证亮天空下的可读性。 */
    static void drawCeilingShade(GuiGraphics g, float screenWidth, float panelTop, float panelHeight) {
        float reach = panelHeight + 46.0f;
        float visible = TransitionFx.clamp01((panelTop + panelHeight) / panelHeight);
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(0, 0, screenWidth, reach, a(NIGHT_0, 0.42f * visible), a(NIGHT_0, 0));
        geo.end();
    }

    /** 挂在屏幕上缘的发车牌本体：切角深蓝底 + CHAMFER_INSET_K 斜接下缘双层拉丝黄铜框 + 两枚顶部吊扣 + 投影。 */
    static void drawHangingPanel(GuiGraphics g, float x, float w, float top, float h) {
        float bottom = top + h;
        if (bottom <= 0.0f || w <= 4.0f) {
            return;
        }
        float c = Math.min(8.0f, Math.min(w, h) * 0.42f);
        float topY = top - 2.0f;
        float[] shape = {x, topY, x + w, topY, x + w, bottom - c, x + w - c, bottom, x + c, bottom, x, bottom - c};
        GuiGeo geo = GuiGeo.begin(g);
        // 投影：匹配左右 45° 切角外扩 CHAMFER_INSET_K 的多边形柔影
        int shStrong = a(0xFF000000, 0.30f);
        int shClear = a(0xFF000000, 0);
        float shDrop = 8.5f;
        float shSpread = 2.0f;
        float oc = NocturnalMotion.outerChamfer(c, shSpread);
        geo.quad(x, bottom - c, shStrong,
                x - shSpread, bottom - oc + shDrop * 0.65f, shClear,
                x - shSpread + oc, bottom + shDrop, shClear,
                x + c, bottom, shStrong);
        geo.rectV(x + c, bottom, x + w - c, bottom + shDrop, shStrong, shClear);
        geo.quad(x + w - c, bottom, shStrong,
                x + w + shSpread - oc, bottom + shDrop, shClear,
                x + w + shSpread, bottom - oc + shDrop * 0.65f, shClear,
                x + w, bottom - c, shStrong);

        geo.convexV(shape, top, bottom, a(PANEL_TOP, 0.95f), a(PANEL_BOTTOM, 0.97f));
        // 标题行底纹
        geo.rectV(x + 1.0f, top, x + w - 1.0f, Math.min(bottom - c, top + 22.0f),
                a(0xFF1C2A55, 0.55f), a(0xFF1C2A55, 0));

        // 精确 CHAMFER_INSET_K 斜接双层古董黄铜 U 型框（消除 45° 转角线宽膨胀与缝隙）
        drawMiteredHangingUFrame(geo, x, topY, w, bottom, c, 1.1f, a(BRASS_DIM, 0.90f), a(BRASS, 0.96f));
        float innerInset = 2.6f;
        if (w > (innerInset + c) * 2.0f && bottom - topY > innerInset + c + 4.0f) {
            float innerC = NocturnalMotion.innerChamfer(c, innerInset);
            drawMiteredHangingUFrame(geo, x + innerInset, topY, w - innerInset * 2.0f, bottom - innerInset,
                    innerC, 0.62f, a(BRASS_DIM, 0.38f), a(BRASS_LIGHT, 0.62f));
        }

        // 底边中央的装饰：菱形徽章
        float cx = x + w / 2.0f;
        geo.diamond(cx, bottom - 0.4f, 3.4f, 3.4f, a(BRASS_LIGHT, 1.0f));
        geo.diamondOutline(cx, bottom - 0.4f, 6.0f, 5.0f, 0.8f, a(BRASS, 0.9f));
        // 顶部吊扣
        for (int side = -1; side <= 1; side += 2) {
            float bx = side < 0 ? x + 14.0f : x + w - 14.0f;
            geo.rect(bx - 1.1f, top - 2.0f, bx + 1.1f, top + 2.2f, a(BRASS, 0.92f));
        }
        geo.end();
    }

    private static void drawMiteredHangingUFrame(GuiGeo geo, float x, float topY, float w, float bottomY,
                                                 float outerC, float thickness, int sideCol, int bottomCol) {
        float t = Math.min(thickness, w * 0.25f);
        if (t <= 1.0e-4f || bottomY <= topY) {
            return;
        }
        float c = Math.max(0.0f, Math.min(outerC, Math.min(w * 0.45f, bottomY - topY)));
        float ic = NocturnalMotion.innerChamfer(c, t);
        float x1 = x + w;
        float ix0 = x + t;
        float ix1 = x1 - t;
        float iyBot = bottomY - t;

        // Left vertical rail
        geo.quad(x, topY, sideCol, x, bottomY - c, bottomCol, ix0, iyBot - ic, bottomCol, ix0, topY, sideCol);
        // Bottom-left 45-degree mitered bevel
        geo.quad(x, bottomY - c, bottomCol, x + c, bottomY, bottomCol, ix0 + ic, iyBot, bottomCol, ix0, iyBot - ic, bottomCol);
        // Bottom horizontal rail
        geo.quad(x + c, bottomY, bottomCol, x1 - c, bottomY, bottomCol, ix1 - ic, iyBot, bottomCol, ix0 + ic, iyBot, bottomCol);
        // Bottom-right 45-degree mitered bevel
        geo.quad(x1 - c, bottomY, bottomCol, x1, bottomY - c, bottomCol, ix1, iyBot - ic, bottomCol, ix1 - ic, iyBot, bottomCol);
        // Right vertical rail
        geo.quad(x1, bottomY - c, bottomCol, x1, topY, sideCol, ix1, topY, sideCol, ix1, iyBot - ic, bottomCol);
    }

    /**
     * 发车牌上的线路轨道：枕木 + 钢轨，驶过的路段被黄铜点亮，小火车驶向终点站信号灯。
     *
     * @param travelled 已驶过的比例 0..1
     * @param signal    终点站信号灯颜色
     * @param halo      信号灯光晕颜色
     */
    static void drawRouteRail(GuiGraphics g, float left, float right, float railY, float travelled,
                              int signal, int halo, float time) {
        drawRouteRail(g, left, right, railY, travelled, signal, halo, time, true);
    }

    static void drawRouteRail(GuiGraphics g, float left, float right, float railY, float travelled,
                              int signal, int halo, float time, boolean trainActive) {
        float s = 0.5f;
        float trainLen = 52.0f * s;
        float stationX = right - 3.0f;
        float effectiveTravel = trainActive ? Mth.clamp(travelled, 0.0f, 1.0f) : 0.0f;
        float noseX = left + trainLen + Math.max(0.0f, stationX - 10.0f - left - trainLen) * effectiveTravel;

        GuiGeo geo = GuiGeo.begin(g);
        for (float sx = left; sx < right; sx += 5.0f) {
            geo.rect(sx, railY - 1.0f, sx + 1.5f, railY + 2.0f, a(NIGHT_4, 0.55f));
        }
        geo.rect(left, railY, right, railY + 1.0f, a(STEEL, 0.9f));
        if (trainActive) {
            geo.rectH(left, railY, noseX, railY + 1.0f, a(BRASS_DIM, 0.35f), a(BRASS, 1.0f));
        } else {
            geo.rectH(left, railY, noseX, railY + 1.0f, a(STEEL, 0.45f), a(BRASS_DIM, 0.55f));
        }
        // 左侧始发站黄铜小端柱（与右侧终点信号站形成首尾呼应）
        geo.rect(left - 0.6f, railY - 1.8f, left + 3.2f, railY, a(NIGHT_4, 1.0f));
        geo.rect(left - 0.6f, railY - 2.3f, left + 3.2f, railY - 1.8f, a(BRASS_DIM, 1.0f));
        geo.rect(left + 0.3f, railY - 6.4f, left + 1.3f, railY - 2.2f, a(BRASS, 0.95f));
        geo.diamond(left + 0.8f, railY - 7.1f, 1.5f, 1.5f, a(BRASS_LIGHT, 0.95f));
        // 右侧终点站台与信号灯柱
        geo.rect(stationX - 8.0f, railY - 2.0f, stationX + 2.0f, railY, a(NIGHT_4, 1.0f));
        geo.rect(stationX - 8.0f, railY - 2.5f, stationX + 2.0f, railY - 2.0f, a(BRASS_DIM, 1.0f));
        geo.rect(stationX - 0.8f, railY - 10.0f, stationX + 0.4f, railY - 2.0f, a(BRASS_DIM, 1.0f));
        geo.diamond(stationX - 0.2f, railY - 11.2f, 2.0f, 2.0f, signal);
        geo.end();
        GuiGeo glow = GuiGeo.glow(g);
        glow.softGlow(stationX - 0.2f, railY - 11.2f, 8.0f, 8.0f, halo, trainActive ? 110 : 72);
        glow.end();
        drawTrain(g, noseX, railY, s, time, trainActive ? 1.0f : 0.88f, trainActive ? time * 6.0f : 0.0f,
                right - 1.0f, trainActive);
    }

    // ==================== Art Deco 纹样 ====================

    /** 带翼车轮——铁路路徽。spin 驱动车轮辐条旋转，spread 控制翅膀展开（0..1）。 */
    static void drawWingedWheel(GuiGraphics g, float cx, float cy, float r, float spin, float spread, float alpha) {
        drawWingedWheel(g, cx, cy, r, spin, spread, alpha, false);
    }

    static void drawEmbossedWheel(GuiGraphics graphics, float cx, float cy, float radius, float spin, float alpha) {
        drawWingedWheel(graphics, cx, cy, radius, spin, 1.0f, alpha, true, true);
    }

    static void drawStaticWheelBadge(GuiGraphics graphics, float cx, float cy, float radius, float alpha) {
        drawWingedWheel(graphics, cx, cy, radius, 0.0f, 1.0f, alpha, false, false);
    }

    private static void drawWingedWheel(GuiGraphics g, float cx, float cy, float r, float spin, float spread,
                                        float alpha, boolean embossed) {
        drawWingedWheel(g, cx, cy, r, spin, spread, alpha, embossed, true);
    }

    private static void drawWingedWheel(GuiGraphics g, float cx, float cy, float r, float spin, float spread,
                                        float alpha, boolean embossed, boolean withGlow) {
        if (alpha <= 0.01f) {
            return;
        }
        if (withGlow) {
            GuiGeo halo = GuiGeo.glow(g);
            halo.softGlow(cx, cy, r * 3.6f, r * 2.2f, BRASS, Math.round(60 * alpha));
            halo.end();
        }

        GuiGeo geo = GuiGeo.begin(g);
        float open = TransitionFx.easeOutCubic(spread);
        float depth = Mth.clamp(r * 0.12f, 0.45f, 0.9f);
        int shadow = a(NIGHT_0, alpha * 0.85f);
        int bronze = a(0xFF805025, alpha);
        int glint = a(CHAMPAGNE, alpha);
        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k < 5; k++) {
                float rootX = cx + side * r * 0.82f;
                float rowY = cy - r * 0.62f + k * r * 0.3f;
                float len = r * (2.25f - k * 0.36f) * open;
                if (len <= 0.5f) {
                    continue;
                }
                float tipX = rootX + side * len;
                float tipLift = -r * (0.38f - k * 0.07f) * open;
                if (embossed) {
                    float top = rowY - r * 0.12f;
                    float bottom = rowY + r * 0.10f;
                    float tipY = rowY + tipLift;
                    float bevelX = tipX - side * r * 0.22f;
                    geo.line(rootX, bottom + depth, bevelX, tipY + r * 0.1f + depth, depth, shadow);
                    geo.quad(rootX, top, a(BRASS_LIGHT, alpha), tipX, tipY - r * 0.1f, glint,
                            bevelX, tipY + r * 0.1f, a(BRASS, alpha), rootX, bottom, bronze);
                    geo.line(rootX, top, tipX, tipY - r * 0.1f, depth * 0.55f,
                            a(BRASS_LIGHT, alpha), side < 0 || k == 0 ? glint : a(BRASS, alpha));
                    continue;
                }
                float rootH = r * 0.13f;
                int root = a(k == 0 ? BRASS_LIGHT : BRASS, alpha);
                int tip = a(k == 0 ? CHAMPAGNE : BRASS_LIGHT, alpha * 0.85f);
                geo.quad(rootX, rowY - rootH, root, tipX, rowY + tipLift - 0.6f, tip,
                        tipX - side * 1.4f, rowY + tipLift + 0.9f, tip, rootX, rowY + rootH, root);
            }
        }
        if (embossed) {
            geo.disc(cx + depth, cy + depth * 1.5f, r, shadow);
            geo.disc(cx + depth * 0.5f, cy + depth, r, bronze);
        }
        geo.disc(cx, cy, r, r, a(BRASS_LIGHT, alpha), a(BRASS, alpha));
        geo.disc(cx, cy, r * 0.86f, r * 0.86f, a(NIGHT_2, alpha), a(NIGHT_1, alpha));
        geo.ring(cx, cy, r * 0.62f, r * 0.72f, a(BRASS, alpha));
        if (embossed) {
            geo.arc(cx, cy, r * 0.84f, r, 1, Mth.PI * 0.8f, Mth.PI * 1.7f, a(BRASS, alpha), glint);
            geo.arc(cx, cy, r * 0.84f, r, 1, -Mth.PI * 0.2f, Mth.PI * 0.7f, bronze, a(BRASS, alpha));
        }
        float spokeWidth = embossed ? Math.max(0.55f, r * 0.12f) : Math.max(1.0f, r * 0.08f);
        for (int i = 0; i < 8; i++) {
            float ang = spin + i * Mth.TWO_PI / 8.0f;
            geo.line(cx + Mth.cos(ang) * r * 0.2f, cy + Mth.sin(ang) * r * 0.2f,
                    cx + Mth.cos(ang) * r * 0.66f, cy + Mth.sin(ang) * r * 0.66f,
                    spokeWidth, a(BRASS_LIGHT, alpha));
        }
        geo.disc(cx, cy, r * 0.24f, r * 0.24f, glint, embossed ? bronze : a(BRASS, alpha));
        if (embossed) {
            geo.disc(cx - r * 0.07f, cy - r * 0.07f, r * 0.12f, glint);
        } else {
            geo.disc(cx, cy, r * 0.09f, a(NIGHT_1, alpha));
        }
        geo.end();
    }

    /** 切角矩形的 8 个顶点（顺时针）。 */
    static float[] chamfer(float x, float y, float w, float h, float c) {
        return NocturnalMotion.miteredOctagonVertices(x, y, w, h, c);
    }

    /** 按 CHAMFER_INSET_K 向内等距收缩 inset 后的斜接八边形顶点（45° 斜边垂直厚度 100% 一致）。 */
    static float[] chamferInset(float x, float y, float w, float h, float outerC, float inset) {
        float safeInset = Math.max(0.0f, Math.min(inset, Math.min(w, h) * 0.5f));
        return NocturnalMotion.miteredOctagonVertices(
                x + safeInset,
                y + safeInset,
                Math.max(0.0f, w - safeInset * 2.0f),
                Math.max(0.0f, h - safeInset * 2.0f),
                NocturnalMotion.innerChamfer(outerC, safeInset)
        );
    }

    /** 标题两侧的 Art Deco 饰翼：渐隐长线 + 三道阶梯短线 + 菱形端点。 */
    static void drawTitleWings(GuiGeo geo, float cx, float y, float gap, float length, int color, float alpha) {
        if (length < 2.0f || alpha <= 0.01f) {
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            float start = cx + side * gap;
            float end = start + side * length;
            geo.quad(start, y - 0.5f, a(color, alpha), end, y - 0.5f, a(color, 0),
                    end, y + 0.5f, a(color, 0), start, y + 0.5f, a(color, alpha));
            for (int k = 0; k < 3; k++) {
                float sx = start + side * (3.0f + k * 4.0f);
                float half = 3.5f - k;
                geo.line(sx, y - half, sx, y + half, 1.0f, a(color, alpha * (1.0f - k * 0.25f)));
            }
            geo.diamond(start, y, 2.2f, 2.2f, a(color, alpha));
        }
    }

    // ==================== 翻牌器 ====================

    /**
     * 车站翻牌显示器（Solari board）。每个字位在内容改变时独立翻动，
     * 相邻字位错峰 60ms，形成一串"哗啦"翻过的效果。
     */
    static final class FlapBoard {
        private static final long FLIP_MILLIS = 300L;
        private static final long STAGGER_MILLIS = 60L;

        private String shown = "";
        private String previous = "";
        private String[] glyphs = new String[0];
        private long changedAt;

        void set(String text) {
            String next = text == null ? "" : text;
            if (next.equals(shown)) {
                return;
            }
            long now = Util.getMillis();
            // 翻动中途再次变化：以当前显示为旧值重新开始
            previous = shown;
            shown = next;
            glyphs = new String[next.length()];
            for (int i = 0; i < next.length(); i++) glyphs[i] = String.valueOf(next.charAt(i));
            changedAt = now;
        }

        String text() {
            return shown;
        }

        float tileWidth(int tileW, int gap) {
            return shown.length() * tileW + Math.max(0, shown.length() - 1) * gap;
        }

        /**
         * 绘制。必须在未做 pose 平移/缩放的坐标系中调用（内部用 scissor 裁切上下半页）。
         */
        void render(GuiGraphics g, Font font, int x, int y, int tileW, int tileH, int gap,
                    int textColor, int tileTop, int tileBottom, float alpha) {
            render(g, font, x, y, tileW, tileH, gap, textColor, tileTop, tileBottom, alpha, true);
        }

        void render(GuiGraphics g, Font font, int x, int y, int tileW, int tileH, int gap,
                    int textColor, int tileTop, int tileBottom, float alpha, boolean animate) {
            if (alpha <= 0.02f || shown.isEmpty()) {
                return;
            }
            long now = Util.getMillis();
            if (!animate || previous.equals(shown)
                    || now - changedAt >= FLIP_MILLIS + (shown.length() - 1L) * STAGGER_MILLIS) {
                previous = shown;
                renderStill(g, font, x, y, tileW, tileH, gap, textColor, tileTop, tileBottom, alpha);
                return;
            }
            int seam = tileH / 2;
            for (int i = 0; i < shown.length(); i++) {
                int tx = x + i * (tileW + gap);
                char cur = shown.charAt(i);
                char old = i < previous.length() ? previous.charAt(i) : ' ';
                float p = cur == old ? 1.0f
                        : TransitionFx.clamp01((now - changedAt - i * STAGGER_MILLIS) / (float) FLIP_MILLIS);

                GuiGeo tile = GuiGeo.begin(g);
                tile.rect(tx - 0.5f, y + 1.0f, tx + tileW + 0.5f, y + tileH + 1.5f, a(0xFF000000, alpha * 0.6f));
                tile.rectV(tx, y, tx + tileW, y + seam, a(tileTop, alpha), a(tileBottom, alpha));
                tile.rectV(tx, y + seam, tx + tileW, y + tileH, a(tileBottom, alpha), a(tileTop, alpha * 0.9f));
                tile.end();

                if (p >= 1.0f) {
                    drawGlyph(g, font, cur, tx, y, tileW, tileH, textColor, alpha, 0, tileH, 1.0f);
                } else {
                    // 背景：上半已是新字，下半仍是旧字
                    drawGlyph(g, font, cur, tx, y, tileW, tileH, textColor, alpha, 0, seam, 1.0f);
                    drawGlyph(g, font, old, tx, y, tileW, tileH, textColor, alpha, seam, tileH, 1.0f);
                    float k;
                    if (p < 0.5f) {
                        // 旧字上半页向下翻落
                        k = Mth.cos(p * Mth.PI);
                        int flapTop = y + seam - Math.max(0, Math.round(seam * k));
                        flapFace(g, tx, flapTop, tx + tileW, y + seam, tileTop, tileBottom, alpha, 1.0f - k);
                        drawGlyph(g, font, old, tx, y, tileW, tileH, textColor, alpha, flapTop - y, seam, k);
                    } else {
                        // 新字下半页落定
                        k = -Mth.cos(p * Mth.PI);
                        int flapBottom = y + seam + Math.max(0, Math.round((tileH - seam) * k));
                        flapFace(g, tx, y + seam, tx + tileW, flapBottom, tileBottom, tileTop, alpha, 1.0f - k);
                        drawGlyph(g, font, cur, tx, y, tileW, tileH, textColor, alpha, seam, flapBottom - y, k);
                    }
                }

                GuiGeo seamGeo = GuiGeo.begin(g);
                drawFlapSeamAndHinges(seamGeo, tx, y, tileW, tileH, seam, alpha);
                seamGeo.end();
            }
        }

        /** All tile backgrounds, then all glyphs, then all seams: two geometry batches, no per-glyph scissor. */
        private void renderStill(GuiGraphics g, Font font, int x, int y, int tileW, int tileH, int gap,
                                 int textColor, int tileTop, int tileBottom, float alpha) {
            int seam = tileH / 2;
            GuiGeo tiles = GuiGeo.begin(g);
            for (int i = 0; i < shown.length(); i++) {
                int tx = x + i * (tileW + gap);
                tiles.rect(tx - 0.5f, y + 1, tx + tileW + 0.5f, y + tileH + 1.5f, a(0xFF000000, alpha * 0.55f));
                tiles.rectV(tx, y, tx + tileW, y + seam, a(tileTop, alpha), a(tileBottom, alpha));
                tiles.rectV(tx, y + seam, tx + tileW, y + tileH, a(tileBottom, alpha), a(tileTop, alpha * 0.9f));
            }
            tiles.end();
            int glyphColor = a(textColor, alpha);
            if (NocturnalMotion.isSafeTextAlpha(glyphColor)) {
                for (int i = 0; i < shown.length(); i++) {
                    String glyph = glyphs[i];
                    float scale = glyphScale(font, glyph, tileW, tileH);
                    g.pose().pushPose();
                    g.pose().translate(x + i * (tileW + gap) + tileW / 2.0f, y + tileH / 2.0f, 0);
                    g.pose().scale(scale, scale, 1);
                    g.pose().translate(-font.width(glyph) / 2.0f + 0.45f, -3.65f, 0);
                    g.drawString(font, glyph, 0, 0, glyphColor, false);
                    g.pose().popPose();
                }
            }
            GuiGeo seams = GuiGeo.begin(g);
            for (int i = 0; i < shown.length(); i++) {
                int tx = x + i * (tileW + gap);
                drawFlapSeamAndHinges(seams, tx, y, tileW, tileH, seam, alpha);
            }
            seams.end();
        }

        private static float glyphScale(Font font, String glyph, int tileW, int tileH) {
            float maxH = Math.max(3.5f, tileH - 2.0f) / 8.2f;
            float maxW = Math.max(2.5f, tileW - 1.4f) / Math.max(1, font.width(glyph));
            return Math.min(maxH, maxW);
        }

        private static void drawFlapSeamAndHinges(GuiGeo geo, int tx, int y, int tileW, int tileH, int seam, float alpha) {
            float halfCrease = tileH <= 8 ? 0.26f : 0.34f;
            float creaseAlpha = tileH <= 8 ? 0.34f : 0.44f;
            geo.rect(tx, y + seam - halfCrease, tx + tileW, y + seam + halfCrease, a(0xFF03050C, alpha * creaseAlpha));
            geo.rect(tx + 0.4f, y + seam + halfCrease, tx + tileW - 0.4f, y + seam + halfCrease + 0.3f,
                    a(0xFFFFFFFF, alpha * 0.06f));
            // 内敛暗铜微铰链短线（贴齐字牌边缘，不向外突刺亮黄点）
            int hinge = a(0xFF634B26, alpha * 0.72f);
            geo.rect(tx, y + seam - 0.85f, tx + 0.65f, y + seam + 0.85f, hinge);
            geo.rect(tx + tileW - 0.65f, y + seam - 0.85f, tx + tileW, y + seam + 0.85f, hinge);
            geo.rectV(tx, y, tx + tileW, y + 0.85f, a(0xFFFFFFFF, alpha * 0.10f), a(0xFFFFFFFF, 0));
        }

        private static void flapFace(GuiGraphics g, int x0, int y0, int x1, int y1, int c0, int c1,
                                     float alpha, float shade) {
            if (y1 <= y0) {
                return;
            }
            GuiGeo geo = GuiGeo.begin(g);
            geo.rectV(x0, y0, x1, y1, a(c0, alpha), a(c1, alpha));
            geo.rect(x0, y0, x1, y1, a(0xFF000000, alpha * shade * 0.5f));
            geo.end();
        }

        /** 在字位内绘制单个字符，只显示 [clipTop, clipBottom) 行；squash 为纵向压缩（以中缝为轴）。 */
        private static void drawGlyph(GuiGraphics g, Font font, char ch, int tx, int ty, int tileW, int tileH,
                                      int color, float alpha, int clipTop, int clipBottom, float squash) {
            if (clipBottom <= clipTop || ch == ' ' || squash <= 0.02f) {
                return;
            }
            int textAlpha = Math.round(255 * alpha);
            int glyphColor = a(color, textAlpha);
            if (!NocturnalMotion.isSafeTextAlpha(glyphColor)) {
                return;
            }
            String s = String.valueOf(ch);
            float scale = glyphScale(font, s, tileW, tileH);
            float seamY = ty + tileH / 2.0f;
            g.flush();
            g.enableScissor(tx, ty + clipTop, tx + tileW, ty + clipBottom);
            g.pose().pushPose();
            g.pose().translate(tx + tileW / 2.0f, seamY, 0.0f);
            g.pose().scale(scale, scale * squash, 1.0f);
            g.pose().translate(-font.width(s) / 2.0f + 0.45f, -3.65f, 0.0f);
            g.drawString(font, s, 0, 0, glyphColor, false);
            g.pose().popPose();
            g.flush();
            g.disableScissor();
        }
    }
}
