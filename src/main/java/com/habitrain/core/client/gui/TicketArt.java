package com.habitrain.core.client.gui;

import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 「车票」视觉组件：投票面板的小票、开局转场的票堆与登车凭证、结算纪念票共用。
 *
 * <p>所有绘制都以当前 pose 原点为票面左上角、使用票面局部坐标；调用方只需平移/旋转/缩放
 * pose 就能让整张票飞行、飘动或撕开。票面右侧为票根，二者之间是上下带半圆缺口的虚线撕票线；
 * {@link Part} 允许把票身与票根分开绘制，用于撕票动画。</p>
 */
public final class TicketArt {
    private TicketArt() {
    }

    /** 票面配色；颜色均为 ARGB，guilloche 自带透明度。 */
    record Palette(int paperTop, int paperBottom, int band, int bandInk, int ink, int inkSoft,
                   int trim, int guilloche, int serial, int edge) {
        /** 两套配色按 t 线性混合（用于小票选中时由蓝票过渡为头等票）。 */
        static Palette mix(Palette a, Palette b, float t) {
            if (t <= 0.0f) {
                return a;
            }
            if (t >= 1.0f) {
                return b;
            }
            return new Palette(GuiGeo.lerpColor(a.paperTop, b.paperTop, t),
                    GuiGeo.lerpColor(a.paperBottom, b.paperBottom, t),
                    GuiGeo.lerpColor(a.band, b.band, t), GuiGeo.lerpColor(a.bandInk, b.bandInk, t),
                    GuiGeo.lerpColor(a.ink, b.ink, t), GuiGeo.lerpColor(a.inkSoft, b.inkSoft, t),
                    GuiGeo.lerpColor(a.trim, b.trim, t), GuiGeo.lerpColor(a.guilloche, b.guilloche, t),
                    GuiGeo.lerpColor(a.serial, b.serial, t), GuiGeo.lerpColor(a.edge, b.edge, t));
        }
    }

    /** 头等座：象牙纸 + 海军蓝票头 + 棕墨与金箔。登车凭证与已投票的小票使用。 */
    static final Palette IVORY = new Palette(0xFFF8EED3, 0xFFE9D7AD, 0xFF1D2A52, 0xFFF4D894,
            0xFF2A2114, 0xFF7C6849, 0xFFB38D47, 0x40A88848, 0xFFB3362C, 0x99594522);
    static final Palette SAPPHIRE = new Palette(0xFF243D78, 0xFF132352, 0xFF0A1330, 0xFFF4D894,
            0xFFF3EAD3, 0xFFA3B4DA, 0xFFD0A658, 0x308FB0FF, 0xFFFF8A80, 0x70B9C8F0);
    static final Palette BURGUNDY = new Palette(0xFF6E2438, 0xFF471527, 0xFF260912, 0xFFF4D894,
            0xFFF8EADA, 0xFFDDAEB6, 0xFFD8B064, 0x34FFB4C4, 0xFFF4D894, 0x70F0C0C8);
    static final Palette EMERALD = new Palette(0xFF1F5E4F, 0xFF113A30, 0xFF071E18, 0xFFF4D894,
            0xFFF0F2E2, 0xFFA3CDBC, 0xFFD0A658, 0x309CFFD8, 0xFFFF9C88, 0x70BFEFE0);
    static final Palette MIDNIGHT = new Palette(0xFF1B2650, 0xFF0B1127, 0xFF050916, 0xFFF4D894,
            0xFFFFF4DA, 0xFFA2ABC4, 0xFFD0A658, 0x26C4D8FF, 0xFFFF7070, 0x99D0A658);

    static final Palette[] PILE = {SAPPHIRE, BURGUNDY, EMERALD, SAPPHIRE, MIDNIGHT};

    /** 撕票时分别绘制票身与票根。 */
    enum Part {
        WHOLE, BODY, STUB
    }

    /**
     * 票面几何。
     *
     * @param stubX  撕票线 x
     * @param notch  撕票线两端半圆缺口半径
     * @param corner 外角切角
     * @param band   票头色带高度
     * @param inset  内框到票边的距离
     */
    record Shape(float w, float h, float stubX, float notch, float corner, float band, float inset) {
        static Shape of(float w, float h, float stubFraction) {
            float notch = Mth.clamp(h * 0.065f, 2.5f, 8.0f);
            float corner = Mth.clamp(h * 0.05f, 2.0f, 7.0f);
            float band = Mth.clamp(h * 0.15f, 8.0f, 30.0f);
            float inset = Mth.clamp(h * 0.035f, 2.0f, 5.0f);
            return new Shape(w, h, Math.round(w * stubFraction), notch, corner, band, inset);
        }

        /** 票身内容区右缘（撕票线左侧留白之后）。 */
        float bodyRight() {
            return stubX - notch - inset;
        }

        /** 票根内容区左缘。 */
        float stubLeft() {
            return stubX + notch + inset;
        }

        float headerCenterY() {
            return (inset + band) * 0.5f;
        }
    }

    // ==================== 票纸 ====================

    /** 票纸底色 + 票头色带。 */
    static void paper(GuiGraphics g, Shape s, Palette p, Part part, float alpha) {
        GuiGeo geo = GuiGeo.begin(g);
        paper(geo, s, p, part, alpha);
        geo.end();
    }

    static void paper(GuiGeo geo, Shape s, Palette p, Part part, float alpha) {
        stock(geo, s, part, fade(p.paperTop, alpha), fade(p.paperBottom, alpha));
        float w = s.w;
        float px = s.stubX;
        float r = s.notch;
        float c = s.corner;
        float b = s.band;
        int band = fade(p.band, alpha);
        int bandLow = GuiGeo.lerpColor(band, fade(0xFF000000, alpha), 0.18f);
        if (part != Part.STUB) {
            geo.convexV(new float[] {c, 0, px - r, 0, px - r, b, 0, b, 0, c}, 0, b, band, bandLow);
        }
        if (part != Part.BODY) {
            geo.convexV(new float[] {px + r, 0, w - c, 0, w, c, w, b, px + r, b}, 0, b, band, bandLow);
        }
    }

    static void stock(GuiGeo geo, Shape s, Part part, int top, int bottom) {
        float w = s.w;
        float h = s.h;
        float px = s.stubX;
        float r = s.notch;
        float c = s.corner;
        if (part == Part.WHOLE) {
            geo.convexV(new float[] {c, 0, px - r, 0, px - r, h, c, h, 0, h - c, 0, c}, 0, h, top, bottom);
            notchColumn(geo, px - r, px, px, r, h, top, bottom);
            notchColumn(geo, px, px + r, px, r, h, top, bottom);
            geo.convexV(new float[] {px + r, 0, w - c, 0, w, c, w, h - c, w - c, h, px + r, h}, 0, h, top, bottom);
            return;
        }
        float bandHalf = Math.min(1.8f, r * 0.55f);
        if (part == Part.BODY) {
            geo.convexV(new float[] {c, 0, px - r, 0, px - r, h, c, h, 0, h - c, 0, c}, 0, h, top, bottom);
            notchColumn(geo, px - r, px - bandHalf, px, r, h, top, bottom);
            tornSeamColumn(geo, px - bandHalf, px, r, h, top, bottom, true);
        } else {
            tornSeamColumn(geo, px + bandHalf, px, r, h, top, bottom, false);
            notchColumn(geo, px + bandHalf, px + r, px, r, h, top, bottom);
            geo.convexV(new float[] {px + r, 0, w - c, 0, w, c, w, h - c, w - c, h, px + r, h}, 0, h, top, bottom);
        }
    }

    /** 撕裂面互补锯齿填充带：票身与票根共用同一条 tearToothOffset(y) 曲线，严丝合缝咬合。 */
    private static void tornSeamColumn(GuiGeo geo, float anchorX, float px, float r, float h,
                                       int top, int bottom, boolean bodySide) {
        // 上下圆缺口与撕口衔接段
        int capSteps = 4;
        for (int i = 0; i < capSteps; i++) {
            float xa = bodySide ? Mth.lerp(i / (float) capSteps, anchorX, px)
                    : Mth.lerp(i / (float) capSteps, px, anchorX);
            float xb = bodySide ? Mth.lerp((i + 1) / (float) capSteps, anchorX, px)
                    : Mth.lerp((i + 1) / (float) capSteps, px, anchorX);
            float d0 = notchDepth(xa, px, r);
            float d1 = notchDepth(xb, px, r);
            geo.quad(xa, d0, GuiGeo.lerpColor(top, bottom, d0 / h),
                    xa, r, GuiGeo.lerpColor(top, bottom, r / h),
                    xb, r, GuiGeo.lerpColor(top, bottom, r / h),
                    xb, d1, GuiGeo.lerpColor(top, bottom, d1 / h));
            geo.quad(xa, h - r, GuiGeo.lerpColor(top, bottom, (h - r) / h),
                    xa, h - d0, GuiGeo.lerpColor(top, bottom, (h - d0) / h),
                    xb, h - d1, GuiGeo.lerpColor(top, bottom, (h - d1) / h),
                    xb, h - r, GuiGeo.lerpColor(top, bottom, (h - r) / h));
        }
        float step = 2.0f;
        for (float y0 = r; y0 < h - r - 0.01f; y0 += step) {
            float y1 = Math.min(h - r, y0 + step);
            float tx0 = px + tearToothOffset(y0, r, h);
            float tx1 = px + tearToothOffset(y1, r, h);
            int c0 = GuiGeo.lerpColor(top, bottom, y0 / h);
            int c1 = GuiGeo.lerpColor(top, bottom, y1 / h);
            if (bodySide) {
                geo.quad(anchorX, y0, c0, anchorX, y1, c1, tx1, y1, c1, tx0, y0, c0);
            } else {
                geo.quad(tx0, y0, c0, tx1, y1, c1, anchorX, y1, c1, anchorX, y0, c0);
            }
        }
    }

    /** 互补相位精确锯齿偏移（两端缺口处平滑归零）。 */
    static float tearToothOffset(float y, float r, float h) {
        if (y <= r + 0.2f || y >= h - r - 0.2f) {
            return 0.0f;
        }
        float env = Math.min(1.0f, Math.min(y - r, h - r - y) / 3.2f);
        float tri = 2.0f * Math.abs(2.0f * (y * 0.23f - (float) Math.floor(y * 0.23f + 0.5f))) - 1.0f;
        float fine = Mth.sin(y * 2.7f + 0.8f) * 0.42f;
        return env * (tri * 1.05f + fine);
    }

    /** 撕票线所在竖条：上下各被半圆缺口挖去。 */
    private static void notchColumn(GuiGeo geo, float xa, float xb, float cx, float r, float h, int top, int bottom) {
        int slices = 6;
        for (int i = 0; i < slices; i++) {
            float x0 = Mth.lerp(i / (float) slices, xa, xb);
            float x1 = Mth.lerp((i + 1) / (float) slices, xa, xb);
            float d0 = notchDepth(x0, cx, r);
            float d1 = notchDepth(x1, cx, r);
            geo.quad(x0, d0, GuiGeo.lerpColor(top, bottom, d0 / h),
                    x0, h - d0, GuiGeo.lerpColor(top, bottom, (h - d0) / h),
                    x1, h - d1, GuiGeo.lerpColor(top, bottom, (h - d1) / h),
                    x1, d1, GuiGeo.lerpColor(top, bottom, d1 / h));
        }
    }

    private static float notchDepth(float x, float cx, float r) {
        float dx = x - cx;
        return dx * dx >= r * r ? 0.0f : Mth.sqrt(r * r - dx * dx);
    }

    /**
     * 票面细节：防伪波纹、团花、双线内框、撕票虚线与纸边。
     *
     * @param rich 是否绘制团花与纸面斑点（大票使用；小票省略以保持清爽）
     */
    static void details(GuiGraphics g, Shape s, Palette p, Part part, float alpha, int seed, boolean rich) {
        details(g, s, p, part, alpha, seed, rich, false);
    }

    static void details(GuiGraphics g, Shape s, Palette p, Part part, float alpha, int seed,
                        boolean rich, boolean centerRosette) {
        GuiGeo geo = GuiGeo.begin(g);
        details(geo, s, p, part, alpha, seed, rich, centerRosette);
        geo.end();
    }

    static void details(GuiGeo geo, Shape s, Palette p, Part part, float alpha, int seed, boolean rich) {
        details(geo, s, p, part, alpha, seed, rich, false);
    }

    static void details(GuiGeo geo, Shape s, Palette p, Part part, float alpha, int seed,
                        boolean rich, boolean centerRosette) {
        float w = s.w;
        float h = s.h;
        float px = s.stubX;
        float r = s.notch;
        float in = s.inset;
        float b = s.band;
        if (part != Part.STUB) {
            // 防伪波纹：几道相位不同的正弦细线，像钞票底纹
            float left = in + 3.0f;
            float right = s.bodyRight() - 3.0f;
            int lines = h > 70 ? 7 : 4;
            int ink = fade(p.guilloche, alpha);
            float step = Math.max(3.0f, (right - left) / Math.max(12.0f, (right - left) / 5.0f));
            for (int k = 0; k < lines; k++) {
                float base = Mth.lerp((k + 0.5f) / lines, b + 4.0f, h - in - 3.0f);
                float amp = Math.min(3.5f, (h - b) * 0.035f + 1.0f);
                float phase = hash(seed * 7 + k) * Mth.TWO_PI;
                float prevX = left;
                float prevY = base + wave(left, amp, phase);
                for (float x = left + step; x <= right + 0.01f; x += step) {
                    float y = base + wave(x, amp, phase);
                    geo.line(prevX, prevY, x, y, 0.6f, ink);
                    prevX = x;
                    prevY = y;
                }
            }
            if (rich) {
                float rosetteX = centerRosette
                        ? (in + s.bodyRight()) * 0.5f
                        : s.bodyRight() - (h - b) * 0.42f;
                float rosetteY = centerRosette
                        ? b + (h - in - b) * 0.43f
                        : (b + h) * 0.5f + 1.0f;
                rosette(geo, rosetteX, rosetteY, (h - b) * 0.36f,
                        fade(p.guilloche, alpha * 1.4f));
            }
            // 内框：精确 CHAMFER_INSET_K 斜接外细线 + 内更细线
            int trim = fade(p.trim, alpha);
            NocturnalMotion.drawMiteredChamferRing(geo, in, in, px - r - in * 2.0f, h - in * 2.0f,
                    NocturnalMotion.innerChamfer(s.corner, in), 0.8f, trim);
            if (rich) {
                NocturnalMotion.drawMiteredChamferRing(geo, in + 2.0f, b + 2.0f,
                        px - r - in * 2.0f - 4.0f, h - b - in - 4.0f,
                        NocturnalMotion.innerChamfer(s.corner, in + 2.0f), 0.5f,
                        fade(p.trim, alpha * 0.55f));
            }
        }
        if (part != Part.BODY) {
            int trim = fade(p.trim, alpha);
            float sx = px + r + in;
            NocturnalMotion.drawMiteredChamferRing(geo, sx, in, w - sx - in, h - in * 2.0f,
                    NocturnalMotion.innerChamfer(s.corner, in), 0.8f, trim);
        }
        if (part == Part.WHOLE) {
            int dash = fade(p.inkSoft, alpha * 0.85f);
            for (float y = r + 2.0f; y < h - r - 2.0f; y += 4.0f) {
                geo.rect(px - 0.5f, y, px + 0.5f, Math.min(h - r - 2.0f, y + 2.0f), dash);
            }
        }
        if (rich && part != Part.STUB && (p.paperTop & 0x00FFFFFF) > 0x00C00000) {
            // 浅色纸的旧纸斑点
            for (int i = 0; i < 26; i++) {
                float x = in + hash(seed * 13 + i) * (s.bodyRight() - in);
                float y = b + hash(seed * 29 + i * 3) * (h - b - in);
                float size = 0.6f + hash(seed + i * 17) * 0.8f;
                geo.rect(x, y, x + size, y + size, fade(0x22604020, alpha));
            }
        }
        edge(geo, s, part, fade(p.edge, alpha));
    }

    private static float wave(float x, float amp, float phase) {
        return Mth.sin(x * 0.11f + phase) * amp + Mth.sin(x * 0.043f + phase * 1.7f) * amp * 0.6f;
    }

    /** 防伪团花（内摆线），票面右侧的淡色水印。 */
    private static void rosette(GuiGeo geo, float cx, float cy, float radius, int color) {
        if (radius < 6.0f) {
            return;
        }
        float bigR = radius * 0.62f;
        float smallR = radius * 0.16f;
        float d = radius * 0.38f;
        int segments = 360;
        float prevX = 0.0f;
        float prevY = 0.0f;
        for (int i = 0; i <= segments; i++) {
            float t = i / (float) segments * Mth.TWO_PI * 4.0f;
            float k = (bigR - smallR) / smallR;
            float x = cx + (bigR - smallR) * Mth.cos(t) + d * Mth.cos(k * t);
            float y = cy + (bigR - smallR) * Mth.sin(t) - d * Mth.sin(k * t);
            if (i > 0) {
                geo.line(prevX, prevY, x, y, 0.5f, color);
            }
            prevX = x;
            prevY = y;
        }
        geo.ring(cx, cy, radius - 0.6f, radius, color);
    }

    /** 纸边细线，沿外轮廓（含半圆缺口）描一圈；撕开时补上撕口的锯齿边。 */
    private static void edge(GuiGeo geo, Shape s, Part part, int color) {
        float w = s.w;
        float h = s.h;
        float px = s.stubX;
        float r = s.notch;
        float c = s.corner;
        float t = 0.7f;
        if (part != Part.STUB) {
            geo.line(c, 0, px - r, 0, t, color);
            geo.line(0, c, c, 0, t, color);
            geo.line(0, c, 0, h - c, t, color);
            geo.line(0, h - c, c, h, t, color);
            geo.line(c, h, px - r, h, t, color);
            geo.arc(px, 0, r - t * 0.5f, r + t * 0.5f, 1.0f, Mth.HALF_PI, Mth.PI, color, color);
            geo.arc(px, h, r - t * 0.5f, r + t * 0.5f, 1.0f, Mth.PI, Mth.PI + Mth.HALF_PI, color, color);
        }
        if (part != Part.BODY) {
            geo.line(px + r, 0, w - c, 0, t, color);
            geo.line(w - c, 0, w, c, t, color);
            geo.line(w, c, w, h - c, t, color);
            geo.line(w, h - c, w - c, h, t, color);
            geo.line(w - c, h, px + r, h, t, color);
            geo.arc(px, 0, r - t * 0.5f, r + t * 0.5f, 1.0f, 0.0f, Mth.HALF_PI, color, color);
            geo.arc(px, h, r - t * 0.5f, r + t * 0.5f, 1.0f, -Mth.HALF_PI, 0.0f, color, color);
        }
        if (part != Part.WHOLE) {
            // 撕口：沿同一条互补锯齿曲线描出浅色毛糙纸芯与边缘线
            int fiber = fade(0xFFF3E6CA, ((color >>> 24) & 0xFF) / 255.0f * 0.55f);
            float fiberShift = part == Part.BODY ? -0.35f : 0.35f;
            float prevX = px;
            float prevY = r;
            for (float y = r + 2.0f; y <= h - r + 0.01f; y += 2.0f) {
                float clampedY = Math.min(h - r, y);
                float x = px + tearToothOffset(clampedY, r, h);
                geo.line(prevX + fiberShift, prevY, x + fiberShift, clampedY, 0.85f, fiber);
                geo.line(prevX, prevY, x, clampedY, t, color);
                prevX = x;
                prevY = clampedY;
            }
        }
    }

    // ==================== 光影 ====================

    /**
     * 柔和投影：三层逐渐外扩的半透明切角矩形，叠出由深到浅的边缘。
     * 调用方负责把 pose 平移到投影偏移位置。
     */
    static void shadow(GuiGraphics g, Shape s, float spread, float alpha) {
        shadow(g, s, Part.WHOLE, spread, alpha);
    }

    /** 只投出票身或票根那一部分的影子（撕开后两部分各自投影）。 */
    static void shadow(GuiGraphics g, Shape s, Part part, float spread, float alpha) {
        if (alpha <= 0.01f) {
            return;
        }
        float left = part == Part.STUB ? s.stubX : 0.0f;
        float right = part == Part.BODY ? s.stubX : s.w;
        GuiGeo geo = GuiGeo.begin(g);
        for (int i = 3; i >= 1; i--) {
            float e = spread * i / 3.0f;
            int color = RailArt.a(0xFF000000, alpha * 0.24f);
            NocturnalMotion.drawMiteredChamferFill(geo, left - e, -e, right - left + e * 2.0f, s.h + e * 2.0f,
                    NocturnalMotion.outerChamfer(s.corner, e), color, color);
        }
        geo.end();
    }

    /**
     * 斜向光泽扫过票面（叠加混合）。progress 0→1 时光带从左上扫到右下。
     */
    static void sheen(GuiGraphics g, Shape s, float progress, float alpha) {
        if (alpha <= 0.01f || progress <= 0.0f || progress >= 1.0f) {
            return;
        }
        float slope = 0.55f;
        float half = Math.max(10.0f, s.w * 0.07f);
        float travel = s.w + s.h * slope + half * 2.0f;
        float center = -half + travel * progress;
        int strips = 14;
        GuiGeo geo = GuiGeo.glow(g);
        int clear = RailArt.a(RailArt.CHAMPAGNE, 0);
        int bright = RailArt.a(RailArt.CHAMPAGNE, alpha * 0.32f);
        for (int i = 0; i < strips; i++) {
            float y0 = s.h * i / strips;
            float y1 = s.h * (i + 1) / strips;
            float c0 = center - y0 * slope;
            float c1 = center - y1 * slope;
            quadClipped(geo, c0 - half, c0, c1, c1 - half, y0, y1, s.w, clear, bright);
            quadClipped(geo, c0, c0 + half, c1 + half, c1, y0, y1, s.w, bright, clear);
        }
        geo.end();
    }

    /** 水平条带内的斜四边形，x 夹到 [0, maxX]；左右两边分别着色。 */
    private static void quadClipped(GuiGeo geo, float topLeft, float topRight, float bottomRight, float bottomLeft,
                                    float y0, float y1, float maxX, int leftColor, int rightColor) {
        float tl = Mth.clamp(topLeft, 0.0f, maxX);
        float tr = Mth.clamp(topRight, 0.0f, maxX);
        float br = Mth.clamp(bottomRight, 0.0f, maxX);
        float bl = Mth.clamp(bottomLeft, 0.0f, maxX);
        if (tr - tl < 0.05f && br - bl < 0.05f) {
            return;
        }
        geo.quad(tl, y0, leftColor, bl, y1, leftColor, br, y1, rightColor, tr, y0, rightColor);
    }

    // ==================== 印章 / 打孔 / 条码 ====================

    /**
     * 检票印章：双线切角框 + 粗体主文字 + 宽字距副文字，带些许缺墨颗粒。
     * 以 (cx, cy) 为中心绘制。
     *
     * @param scale 整体缩放（盖章冲击动画由调用方从 &gt;1 落到 1）
     * @param paper 纸色，用于点出缺墨颗粒
     */
    static void stamp(GuiGraphics g, Font font, float cx, float cy, Component main, String sub,
                      float textScale, float scale, float rotDeg, int color, float alpha, int paper, int seed) {
        if (alpha <= 0.02f || scale <= 0.01f) {
            return;
        }
        Component bold = main.copy().withStyle(ChatFormatting.BOLD);
        float mainW = font.width(bold) * textScale;
        boolean hasSub = sub != null && !sub.isBlank();
        float subScale = hasSub ? crispFor(sub, textScale * 0.42f) : 0.0f;
        float[] box = stampBox(font, main, sub, textScale);
        float boxW = box[0];
        float boxH = box[1];
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
        g.pose().scale(scale, scale, 1.0f);
        int ink = RailArt.a(color, alpha * 0.92f);
        GuiGeo geo = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferRing(geo, -boxW / 2.0f, -boxH / 2.0f, boxW, boxH, 4.0f, 1.6f, ink);
        NocturnalMotion.drawMiteredChamferRing(geo, -boxW / 2.0f + 2.6f, -boxH / 2.0f + 2.6f,
                boxW - 5.2f, boxH - 5.2f, NocturnalMotion.innerChamfer(4.0f, 2.6f), 0.7f, ink);
        float pad = 6.0f * Math.max(1.0f, textScale * 0.6f);
        geo.diamond(-boxW / 2.0f + pad, 0.0f, 1.6f, 1.6f, ink);
        geo.diamond(boxW / 2.0f - pad, 0.0f, 1.6f, 1.6f, ink);
        geo.end();
        float textTop = -boxH / 2.0f + 5.0f;
        drawScaled(g, font, bold, -mainW / 2.0f, textTop, textScale, ink);
        if (hasSub) {
            TransitionFx.drawTracked(g, font, sub, 0.0f, textTop + 8.0f * textScale + 3.0f, subScale, 1.4f,
                    ink, 1.0f, 0.0f);
        }
        // 纸纹缺墨颗粒：细微斑点 + 棉浆横斜纤维断墨细纹，提升复古橡胶印章实感
        GuiGeo grain = GuiGeo.begin(g);
        int dots = 34;
        for (int i = 0; i < dots; i++) {
            float rx = hash(seed * 41 + i) - 0.5f;
            float ry = hash(seed * 59 + i * 7) - 0.5f;
            float bias = 0.55f + 0.45f * (rx + 0.5f);
            float x = rx * boxW * 0.96f;
            float y = ry * boxH * 0.92f;
            float size = 0.42f + hash(seed * 3 + i * 11) * 0.72f;
            grain.diamond(x, y, size * 0.85f, size * 0.55f, RailArt.a(paper, alpha * 0.52f * bias));
        }
        for (int sIdx = 0; sIdx < 9; sIdx++) {
            float sx = (hash(seed * 73 + sIdx * 13) - 0.5f) * boxW * 0.82f;
            float sy = (hash(seed * 89 + sIdx * 17) - 0.5f) * boxH * 0.78f;
            float slen = 2.2f + hash(seed * 19 + sIdx * 23) * 4.4f;
            float sang = (hash(seed * 37 + sIdx * 7) - 0.5f) * 0.45f;
            float dx = Mth.cos(sang) * slen * 0.5f;
            float dy = Mth.sin(sang) * slen * 0.5f;
            grain.line(sx - dx, sy - dy, sx + dx, sy + dy, 0.45f,
                    RailArt.a(paper, alpha * 0.42f), RailArt.a(paper, 0.0f));
        }
        grain.end();
        g.pose().popPose();
    }

    /** 带轻微过冲与弹性回弹的印章下落缩放曲线（startScale -> 0.96 -> 1.0）。 */
    static float stampSpringScale(float slam, float startScale) {
        float t = TransitionFx.clamp01(slam);
        if (t <= 0.0f) return startScale;
        if (t >= 1.0f) return 1.0f;
        float impactAt = 0.58f;
        if (t <= impactAt) {
            float u = t / impactAt;
            return Mth.lerp(u * u, startScale, 0.96f);
        }
        float u = (t - impactAt) / (1.0f - impactAt);
        return 0.96f + 0.04f * (1.0f - (1.0f - u) * (1.0f - u));
    }

    static final float STAMP_SUBTITLE_PAD = 32.0f;

    static float stampMainPad(float textScale) {
        return 26.0f * Math.max(1.0f, textScale * 0.6f);
    }

    /** 印章外框的宽高（未缩放、未旋转），主标题保留两侧菱形锚点留白，底部副标题行按 {@code subW + 32} 独立定宽。 */
    static float[] stampBox(Font font, Component main, String sub, float textScale) {
        float mainW = font.width(main.copy().withStyle(ChatFormatting.BOLD)) * textScale;
        boolean hasSub = sub != null && !sub.isBlank();
        float subScale = hasSub ? crispFor(sub, textScale * 0.42f) : 0.0f;
        float subW = hasSub ? TransitionFx.trackedWidth(font, sub, 1.4f) * subScale : 0.0f;
        float mainBoxW = mainW + stampMainPad(textScale);
        float subBoxW = hasSub ? (subW + STAMP_SUBTITLE_PAD) : 0.0f;
        float boxW = Math.max(mainBoxW, subBoxW);
        float boxH = 8.0f * textScale + (hasSub ? 8.0f * subScale + 4.0f : 0.0f) + 10.0f;
        return new float[] {boxW, boxH};
    }

    /**
     * 暗黑/击杀系阵营印章渗墨：4~5 道沿纸纤维轻微左右曲折的有机渗墨细流，
     * 宽度随下流自然收细并在末端微聚，消除直线杆+大圆球的“棒棒糖”感。
     */
    static void stampDrips(GuiGraphics g, float cx, float cy, float boxW, float boxH, float rotDeg, float length,
                           int color, float progress, int seed) {
        if (progress <= 0.0f) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
        GuiGeo geo = GuiGeo.begin(g);
        int drips = 5;
        float bottom = boxH / 2.0f - 0.45f;
        float baseAlpha = ((color >>> 24) & 0xFF) / 255.0f * 0.88f;
        for (int i = 0; i < drips; i++) {
            float baseX = (-0.38f + 0.76f * (i + hash(seed * 13 + i) * 0.65f) / drips) * boxW;
            float start = hash(seed * 17 + i * 3) * 0.32f;
            float t = TransitionFx.clamp01((progress - start) / (1.0f - start));
            if (t <= 0.0f) {
                continue;
            }
            float rootW = 0.75f + hash(seed * 23 + i * 5) * 0.95f;
            float reach = length * (0.34f + 0.66f * hash(seed * 29 + i * 7)) * (0.6f + 0.4f * rootW / 1.7f);
            float flow = reach * (1.0f - (1.0f - t) * (1.0f - t) * (1.0f - t));
            if (flow < 0.4f) {
                continue;
            }
            int rootInk = RailArt.a(color, baseAlpha);
            // 章框下缘弯月形积墨根部
            float meniscusH = Math.min(flow, rootW * 1.8f);
            geo.quad(baseX - rootW * 1.45f, bottom, rootInk,
                    baseX - rootW * 0.55f, bottom + meniscusH, rootInk,
                    baseX + rootW * 0.55f, bottom + meniscusH, rootInk,
                    baseX + rootW * 1.45f, bottom, rootInk);

            int segs = 5;
            float meanderPhase = hash(seed * 43 + i * 11) * Mth.TWO_PI;
            float meanderFreq = 2.6f + hash(seed * 53 + i * 7) * 2.2f;
            float prevX = baseX;
            float prevY = bottom;
            float prevHalf = rootW * 0.58f;
            int prevCol = rootInk;
            for (int s = 1; s <= segs; s++) {
                float sf = s / (float) segs;
                float curY = bottom + flow * sf;
                float wiggle = Mth.sin(sf * meanderFreq + meanderPhase) * rootW * 0.52f * sf;
                float curX = baseX + wiggle;
                // 中下段自然收细，末端轻微凝聚成微小水滴尖
                float taper = sf < 0.82f ? Mth.lerp(sf / 0.82f, 0.58f, 0.24f) : Mth.lerp((sf - 0.82f) / 0.18f, 0.24f, 0.36f);
                float curHalf = rootW * taper;
                int curCol = RailArt.a(color, baseAlpha * (1.0f - 0.18f * sf));
                geo.quad(prevX - prevHalf, prevY, prevCol,
                        curX - curHalf, curY, curCol,
                        curX + curHalf, curY, curCol,
                        prevX + prevHalf, prevY, prevCol);
                prevX = curX;
                prevY = curY;
                prevHalf = curHalf;
                prevCol = curCol;
            }
            geo.disc(prevX, prevY, prevHalf * 0.95f, prevHalf * 1.35f, prevCol, RailArt.a(color, baseAlpha * 0.35f));
        }
        geo.end();
        g.pose().popPose();
    }

    /**
     * 非血腥阵营（乘客/时间/恋人/赌徒/记录员等）印章次级特效：
     * 斜向烫金箔微光扫过印章 + 细碎金色微尘缓慢飘散，彻底替代违和的黄色滴墨。
     */
    static void stampGiltSheen(GuiGraphics g, float cx, float cy, float boxW, float boxH, float rotDeg,
                               float progress, int seed) {
        if (progress <= 0.0f || progress >= 1.0f) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));

        // 1) 斜向烫金箔微光带扫过印章表面（前 58% 时段完成一次温润金属光泽掠过）
        float sweepP = progress / 0.58f;
        if (sweepP > 0.0f && sweepP < 1.0f) {
            float halfW = boxW * 0.5f;
            float halfH = boxH * 0.5f;
            float slope = 0.48f;
            float band = Math.max(7.0f, boxW * 0.14f);
            float travel = boxW + boxH * slope + band * 2.0f;
            float center = -halfW - band + travel * TransitionFx.easeInOutCubic(sweepP);
            float env = Mth.sin(sweepP * Mth.PI);
            int clear = RailArt.a(RailArt.CHAMPAGNE, 0);
            int peak = RailArt.a(0xFFFFF3C4, 0.36f * env);
            GuiGeo foil = GuiGeo.glow(g);
            int strips = 8;
            for (int i = 0; i < strips; i++) {
                float y0 = Mth.lerp(i / (float) strips, -halfH, halfH);
                float y1 = Mth.lerp((i + 1) / (float) strips, -halfH, halfH);
                float c0 = center - (y0 + halfH) * slope;
                float c1 = center - (y1 + halfH) * slope;
                quadClippedRange(foil, c0 - band, c0, c1, c1 - band, y0, y1, -halfW, halfW, clear, peak);
                quadClippedRange(foil, c0, c0 + band, c1 + band, c1, y0, y1, -halfW, halfW, peak, clear);
            }
            foil.end();
        }

        // 2) 细碎烫金微尘围绕章框缓慢上浮闪烁飘散
        GuiGeo dust = GuiGeo.glow(g);
        int motes = 16;
        for (int i = 0; i < motes; i++) {
            float delay = hash(seed * 19 + i * 7) * 0.36f;
            float mt = (progress - delay) / (1.0f - delay);
            if (mt <= 0.0f || mt >= 1.0f) {
                continue;
            }
            float ease = TransitionFx.easeOutCubic(mt);
            float twinkle = Mth.sin(mt * Mth.PI) * (0.65f + 0.35f * Mth.sin(mt * 11.0f + i * 1.9f));
            float startX = (hash(seed * 31 + i * 11) - 0.5f) * boxW * 1.06f;
            float startY = (hash(seed * 47 + i * 13) - 0.5f) * boxH * 0.96f;
            float driftX = (hash(seed * 61 + i * 5) - 0.5f) * 14.0f * ease;
            float driftY = -(5.0f + hash(seed * 71 + i * 3) * 13.0f) * ease;
            float mx = startX + driftX;
            float my = startY + driftY;
            float r = (0.55f + hash(seed * 83 + i * 17) * 0.85f) * (1.0f - 0.35f * mt);
            int core = RailArt.a(0xFFFFF4D2, 0.72f * twinkle);
            dust.softGlow(mx, my, r * 3.0f, r * 3.0f, RailArt.BRASS_LIGHT, Math.round(68.0f * twinkle));
            dust.diamond(mx, my, r, r, core);
        }
        dust.end();
        g.pose().popPose();
    }

    private static void quadClippedRange(GuiGeo geo, float topLeft, float topRight, float bottomRight, float bottomLeft,
                                         float y0, float y1, float minX, float maxX, int leftColor, int rightColor) {
        float tl = Mth.clamp(topLeft, minX, maxX);
        float tr = Mth.clamp(topRight, minX, maxX);
        float br = Mth.clamp(bottomRight, minX, maxX);
        float bl = Mth.clamp(bottomLeft, minX, maxX);
        if (tr - tl < 0.05f && br - bl < 0.05f) {
            return;
        }
        geo.quad(tl, y0, leftColor, bl, y1, leftColor, br, y1, rightColor, tr, y0, rightColor);
    }

    /** 盖章落下瞬间紧贴章框外缘放射飞溅的细微水滴状墨点（大小 0.6~1.4px 随距离衰减）。 */
    static void inkSplash(GuiGraphics g, float cx, float cy, float radius, int color, float progress, int seed) {
        inkSplash(g, cx, cy, radius * 1.35f, radius * 0.68f, -6.0f, color, progress, seed);
    }

    static void inkSplash(GuiGraphics g, float cx, float cy, float boxW, float boxH, float rotDeg,
                          int color, float progress, int seed) {
        if (progress <= 0.0f || progress >= 1.0f) {
            return;
        }
        float ease = TransitionFx.easeOutCubic(progress);
        float fadeOut = (1.0f - progress) * (1.0f - progress);
        float halfW = boxW * 0.5f;
        float halfH = boxH * 0.5f;

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
        GuiGeo geo = GuiGeo.begin(g);
        int droplets = 18;
        for (int i = 0; i < droplets; i++) {
            float perim = hash(seed + i * 17) * 2.0f * (boxW + boxH);
            float bx;
            float by;
            float nx;
            float ny;
            if (perim < boxW) {
                bx = -halfW + perim;
                by = -halfH;
                nx = (bx / Math.max(1.0f, halfW)) * 0.35f;
                ny = -1.0f;
            } else if (perim < boxW + boxH) {
                bx = halfW;
                by = -halfH + (perim - boxW);
                nx = 1.0f;
                ny = (by / Math.max(1.0f, halfH)) * 0.35f;
            } else if (perim < boxW * 2.0f + boxH) {
                bx = halfW - (perim - boxW - boxH);
                by = halfH;
                nx = (bx / Math.max(1.0f, halfW)) * 0.35f;
                ny = 1.0f;
            } else {
                bx = -halfW;
                by = halfH - (perim - boxW * 2.0f - boxH);
                nx = -1.0f;
                ny = (by / Math.max(1.0f, halfH)) * 0.35f;
            }
            float jitterAng = (hash(seed * 11 + i * 5) - 0.5f) * 0.55f;
            float baseAng = (float) Math.atan2(ny, nx) + jitterAng;
            float dx = Mth.cos(baseAng);
            float dy = Mth.sin(baseAng);

            float distFactor = hash(seed * 3 + i * 7);
            float travel = (1.6f + distFactor * 7.5f) * (0.35f + 0.65f * ease);
            // 越靠近外框越大，越远越细小（0.6 ~ 1.4px）
            float radiusDrop = Mth.lerp(1.0f - distFactor * 0.75f, 0.32f, 0.70f);
            float tailLen = radiusDrop * (2.1f + 1.4f * (1.0f - progress));
            float px = bx + dx * travel;
            float py = by + dy * travel;
            float perpX = -dy * radiusDrop;
            float perpY = dx * radiusDrop;

            int headInk = RailArt.a(color, 0.78f * fadeOut);
            int tailInk = RailArt.a(color, 0.18f * fadeOut);
            // 沿放射方向拉长的水滴体（尾部尖细指向印章外缘，头部微圆）
            geo.tri(px - dx * tailLen, py - dy * tailLen, tailInk,
                    px + perpX, py + perpY, headInk,
                    px - perpX, py - perpY, headInk);
            geo.disc(px, py, radiusDrop, headInk);
        }
        geo.end();
        g.pose().popPose();
    }

    /** 打孔前的预印淡金细虚线圈提示位。 */
    static void punchGuide(GuiGeo geo, float cx, float cy, float r, int color) {
        if (r <= 0.8f || ((color >>> 24) & 0xFF) == 0) {
            return;
        }
        int dashes = 10;
        float step = Mth.TWO_PI / dashes;
        for (int i = 0; i < dashes; i++) {
            float a0 = i * step + 0.08f;
            float a1 = a0 + step * 0.54f;
            geo.arc(cx, cy, Math.max(0.2f, r - 0.35f), r + 0.25f, 1.0f, a0, a1, color, color);
        }
        geo.disc(cx, cy, 0.45f, fade(color, 0.65f));
    }

    /** 打孔微缩回弹曲线（0 -> 1.13 -> 0.97 -> 1.0）。 */
    static float punchRebound(float progress) {
        float t = TransitionFx.clamp01(progress);
        if (t <= 0.0f) return 0.0f;
        if (t >= 1.0f) return 1.0f;
        if (t < 0.55f) {
            return 1.13f * TransitionFx.easeOutCubic(t / 0.55f);
        }
        if (t < 0.82f) {
            return Mth.lerp((t - 0.55f) / 0.27f, 1.13f, 0.97f);
        }
        return Mth.lerp((t - 0.82f) / 0.18f, 0.97f, 1.0f);
    }

    /** 检票打孔：底层背景采样透色 + 真实感纸厚内侧双环弧影（左上受光纸芯断面 + 右下背光压痕）。 */
    static void punchHole(GuiGeo geo, float cx, float cy, float r, int hole, int rim) {
        punchHole(geo, cx, cy, r, hole, rim, RailArt.a(0xFFD9C7A3, ((rim >>> 24) & 0xFF) / 255.0f * 0.85f));
    }

    static void punchHole(GuiGeo geo, float cx, float cy, float r, int hole, int rim, int paperWall) {
        if (r <= 0.2f) {
            return;
        }
        // 外缘压痕薄圈
        geo.ring(cx, cy, r, r + 0.85f, fade(rim, 0.65f));
        // 孔洞底色（模拟透出下层暗蓝阴影梯度，而非死黑圆片）
        int deepHole = GuiGeo.lerpColor(hole, RailArt.a(0xFF02040A, ((hole >>> 24) & 0xFF) / 255.0f), 0.38f);
        geo.disc(cx, cy, r, r, hole, deepHole);
        // 纸张厚度断面：右下半圈受左上主光照射露出浅色纸芯，左上半圈投下内缘弧形暗影
        float wallThick = Math.min(0.95f, r * 0.30f);
        geo.arc(cx, cy, Math.max(0.05f, r - wallThick), r, 1.0f,
                -0.18f * Mth.PI, 0.78f * Mth.PI, paperWall, fade(paperWall, 0.45f));
        int innerShadow = RailArt.a(0xFF000000, ((hole >>> 24) & 0xFF) / 255.0f * 0.58f);
        geo.arc(cx, cy, Math.max(0.05f, r - wallThick * 1.35f), r, 1.0f,
                0.78f * Mth.PI, 1.82f * Mth.PI, RailArt.a(0xFF000000, 0), innerShadow);
    }

    /** 条码：按种子生成粗细不一的竖条。 */
    static void barcode(GuiGeo geo, float x, float y, float w, float h, int seed, int color) {
        float cursor = x;
        int i = 0;
        while (cursor < x + w - 0.5f) {
            float bar = 0.6f + hash(seed * 31 + i) * 1.5f;
            if ((i & 1) == 0) {
                geo.rect(cursor, y, Math.min(x + w, cursor + bar), y + h, color);
            }
            cursor += bar + 0.5f;
            i++;
        }
    }

    // ==================== 文字 ====================

    /** 左对齐缩放文字。 */
    static void drawScaled(GuiGraphics g, Font font, Component text, float x, float y, float scale, int color) {
        if (!NocturnalMotion.isSafeTextAlpha(color)) {
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0f);
        g.pose().scale(scale, scale, 1.0f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    /** 居中缩放文字。 */
    static void drawCentered(GuiGraphics g, Font font, Component text, float cx, float y, float scale, int color) {
        drawScaled(g, font, text, cx - font.width(text) * scale / 2.0f, y, scale, color);
    }

    /** 右对齐缩放文字。 */
    static void drawRight(GuiGraphics g, Font font, Component text, float right, float y, float scale, int color) {
        drawScaled(g, font, text, right - font.width(text) * scale, y, scale, color);
    }

    /** 左对齐的宽字距小字（英文副标签）。 */
    static void drawTrackedLeft(GuiGraphics g, Font font, String text, float x, float y, float scale, int color) {
        if (text == null || text.isBlank()) {
            return;
        }
        float w = TransitionFx.trackedWidth(font, text, 1.2f) * scale;
        TransitionFx.drawTracked(g, font, text, x + w / 2.0f, y, scale, 1.2f, color, 1.0f, 0.0f);
    }

    /** 宽字距小字的宽度。 */
    static float trackedWidth(Font font, String text, float scale) {
        return TransitionFx.trackedWidth(font, text, 1.2f) * scale;
    }

    /** 副标签（另一种语言）按内容取整后的宽度；desired 为期望缩放。 */
    static float subWidth(Font font, String text, float desired) {
        if (text == null || text.isBlank()) {
            return 0.0f;
        }
        return trackedWidth(font, text, crispFor(text, desired));
    }

    /** 副标签与主文字底边对齐，画在 x 处；纯英文时更小，含中文时保证可读。 */
    static void drawSub(GuiGraphics g, Font font, String text, float x, float mainY, float mainScale,
                        float desired, int color) {
        if (text == null || text.isBlank()) {
            return;
        }
        float scale = crispFor(text, desired);
        drawTrackedLeft(g, font, text, x, mainY + 8.0f * mainScale - 8.0f * scale, scale, color);
    }

    /** 按宽度截断并补省略号。 */
    static Component fit(Font font, Component text, float maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsis = font.width(Component.literal("…").withStyle(text.getStyle()));
        if (maxWidth < ellipsis) return Component.empty();
        String plain = font.getSplitter().plainHeadByWidth(text.getString(), (int) maxWidth - ellipsis, text.getStyle());
        return Component.literal(plain + "…").withStyle(text.getStyle());
    }

    /** 按宽度截断并补 ASCII 三点省略号 ("...")，避免超长中英文乘员名挤压右侧延迟柱或状态签。 */
    public static Component fitAsciiDots(Font font, Component text, float maxWidth) {
        if (text == null || maxWidth <= 0.0f) {
            return Component.empty();
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        Component dotsComp = Component.literal("...").withStyle(text.getStyle());
        int ellipsisW = font.width(dotsComp);
        if (maxWidth < ellipsisW) {
            return maxWidth >= font.width(".") ? Component.literal(".").withStyle(text.getStyle()) : Component.empty();
        }
        int headBudget = Math.max(0, (int) Math.floor(maxWidth) - ellipsisW);
        String plain = font.getSplitter().plainHeadByWidth(text.getString(), headBudget, text.getStyle());
        return Component.literal(plain + "...").withStyle(text.getStyle());
    }

    // ==================== 工具 ====================

    /**
     * 把文字缩放取整到「每个字形像素占整数个屏幕像素」，避免非整数缩放下像素字发虚。
     */
    static double safeGuiScale() {
        if (SpatialInventoryFbo.captureScale() > 0) return SpatialInventoryFbo.captureScale();
        Minecraft mc = Minecraft.getInstance();
        return (mc == null || mc.getWindow() == null) ? 0.0 : mc.getWindow().getGuiScale();
    }

    public static float crisp(float scale) {
        double guiScale = safeGuiScale();
        if (guiScale <= 0.0) {
            return scale;
        }
        // 中文走 unifont 的 16px 字形（显示为 8 GUI 像素），每个字形像素至少要占一个屏幕像素才看得清
        double minimum = Math.min(1.0, 2.0 / guiScale);
        return (float) Math.max(minimum, Math.max(1L, Math.round(scale * guiScale)) / guiScale);
    }

    /** Shrink by at least one screen pixel; rounding 2.5 back to 3 at GUI scale 1
     * must never keep a text-fitting loop at the same value forever. */
    static float smallerCrisp(float scale) {
        double guiScale = safeGuiScale();
        float step = (float) Math.max(0.5, 1.0 / Math.max(1.0, guiScale));
        return crisp(scale - step);
    }

    /** 纯 ASCII（英文副标签、数字）可以缩得更小：只需每个字形像素占整数个屏幕像素。 */
    static float crispAscii(float scale) {
        double guiScale = safeGuiScale();
        if (guiScale <= 0.0) {
            return scale;
        }
        return (float) (Math.max(1L, Math.round(scale * guiScale)) / guiScale);
    }

    /**
     * 智能首尾中略截断（纯文本）：当宽度超限时始终保留省略号 "…" 与末尾区分字符（如编号 01/02），
     * 避免同前缀玩家名被硬切成一模一样的前缀。
     */
    static String fitMiddlePlain(Font font, String text, int maxLogicalWidth) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (font.width(text) <= maxLogicalWidth) {
            return text;
        }
        String ellipsis = "…";
        int ellW = font.width(ellipsis);
        if (maxLogicalWidth <= ellW) {
            return ellipsis;
        }
        int cpCount = text.codePointCount(0, text.length());
        if (cpCount <= 2) {
            String head = font.plainSubstrByWidth(text, Math.max(1, maxLogicalWidth - ellW));
            return head + ellipsis;
        }
        for (int tailCount : new int[] {2, 1}) {
            if (cpCount <= tailCount + 1) {
                continue;
            }
            int tailStart = text.offsetByCodePoints(text.length(), -tailCount);
            String tail = text.substring(tailStart);
            int budgetForHead = maxLogicalWidth - ellW - font.width(tail);
            int firstCpEnd = text.offsetByCodePoints(0, 1);
            int minHeadW = font.width(text.substring(0, firstCpEnd));
            if (budgetForHead >= minHeadW) {
                String head = font.plainSubstrByWidth(text.substring(0, tailStart), budgetForHead);
                if (!head.isEmpty()) {
                    return head + ellipsis + tail;
                }
            }
        }
        String head = font.plainSubstrByWidth(text, Math.max(1, maxLogicalWidth - ellW));
        return head + ellipsis;
    }

    static boolean hasWideCjkGlyph(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x2E80 && (ch < 0xE000 || ch > 0xF8FF)) {
                return true;
            }
        }
        return false;
    }

    /** 按文字内容选缩放：含中日韩宽字符时保证可读（排除 PUA 私用区图标如金币 \uE781），纯 ASCII 时允许更小。 */
    static float crispFor(String text, float scale) {
        return hasWideCjkGlyph(text) ? crisp(scale) : crispAscii(scale);
    }

    /** 把坐标对齐到屏幕像素网格（静止的大票用，保证文字清晰）。 */
    static float snap(float value) {
        double guiScale = safeGuiScale();
        if (guiScale <= 0.0) {
            return value;
        }
        return (float) (Math.round(value * guiScale) / guiScale);
    }

    /** 在颜色原有 alpha 上再乘 factor。 */
    static int fade(int color, float factor) {
        return TransitionFx.fade(color, factor);
    }

    static float hash(int n) {
        int x = n * 0x27D4EB2D;
        x ^= x >>> 15;
        x *= 0x85EBCA6B;
        x ^= x >>> 13;
        return (x & 0xFFFFFF) / (float) 0xFFFFFF;
    }
}
