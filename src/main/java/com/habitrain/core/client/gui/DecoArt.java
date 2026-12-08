package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * 「星轨快车 · 夜行装饰艺术」乘员名录的矢量美术工具箱。
 *
 * <p>黑漆底 + 金箔线 + 阵营宝石色：阶梯角框、放射纹、扇形徽、人字纹、分类符号、
 * 描线入场（沿周长逐段描金）、宝石菱形与文字辅助。全部为无状态静态方法，
 * 动画量由调用方以 0..1 进度传入，可在任意 pose 下复用。</p>
 */
@Environment(EnvType.CLIENT)
final class DecoArt {

    // ==================== 调色板：黑漆 · 金箔 · 象牙 ====================

    static final int LACQUER_0 = 0xFF050609;
    static final int LACQUER_1 = 0xFF0A0C12;
    static final int LACQUER_2 = 0xFF11141C;
    static final int LACQUER_3 = 0xFF1A1E29;
    static final int LACQUER_4 = 0xFF262B38;

    static final int GOLD_DEEP = 0xFF6E5220;
    static final int GOLD = 0xFFC8A350;
    static final int GOLD_LIGHT = 0xFFEFD38A;
    static final int GOLD_PALE = 0xFFFFF0C8;

    static final int IVORY = 0xFFF3EBDC;
    static final int IVORY_DIM = 0xFFBFB5A3;
    static final int MUTED = 0xFF8A8273;
    static final int FAINT = 0xFF4B473F;

    static final int RUBY = 0xFFE24A5C;
    static final int RUBY_DEEP = 0xFF4A121C;
    static final int JADE = 0xFF52D394;

    /** 字体在 alpha 低于 4 时会被强制改成不透明，低于此阈值直接跳过以免闪白。 */
    private static final int MIN_TEXT_ALPHA = 6;

    private DecoArt() {
    }

    // ==================== 颜色与缓动 ====================

    static int a(int color, float alpha) {
        return TransitionFx.withAlpha(color, Math.round(255.0f * Mth.clamp(alpha, 0.0f, 1.0f)));
    }

    static int mix(int from, int to, float t) {
        return TransitionFx.mixRgb(from, to, t);
    }

    static float clamp01(float v) {
        return Mth.clamp(v, 0.0f, 1.0f);
    }

    /** 以毫秒为单位的进度窗口：start 之前为 0，start+duration 之后为 1。 */
    static float window(long elapsedMs, long startMs, long durationMs) {
        if (durationMs <= 0L) return elapsedMs >= startMs ? 1.0f : 0.0f;
        return clamp01((elapsedMs - startMs) / (float) durationMs);
    }

    static float easeOutCubic(float t) {
        return TransitionFx.easeOutCubic(t);
    }

    static float easeInCubic(float t) {
        return TransitionFx.easeInCubic(t);
    }

    static float easeInOutCubic(float t) {
        return TransitionFx.easeInOutCubic(t);
    }

    /** 带轻微回弹的缓出（0 → 1，中途略微超过 1）。 */
    static float easeOutBack(float t) {
        float x = clamp01(t) - 1.0f;
        final float c1 = 1.70158f;
        final float c3 = c1 + 1.0f;
        return 1.0f + c3 * x * x * x + c1 * x * x;
    }

    static float easeOutExpo(float t) {
        float x = clamp01(t);
        return x >= 1.0f ? 1.0f : 1.0f - (float) Math.pow(2.0, -10.0 * x);
    }

    /** 0 → 1 → 0 的钟形脉冲（正弦半周期）。 */
    static float bump(float t) {
        float x = clamp01(t);
        return Mth.sin(x * Mth.PI);
    }

    /** 与帧率无关的指数趋近（rate 越大越快）。 */
    static float approach(float current, float target, float dt, float rate) {
        float k = 1.0f - (float) Math.exp(-rate * Math.max(0.0f, dt));
        float next = current + (target - current) * k;
        return Math.abs(target - next) < 0.01f ? target : next;
    }

    /** 确定性哈希 → [0, 1)。 */
    static float hash(int n) {
        int h = n;
        h = (h ^ 61) ^ (h >>> 16);
        h *= 9;
        h ^= h >>> 4;
        h *= 0x27d4eb2d;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / 16777216.0f;
    }

    // ==================== 金箔线条 ====================

    /** 金属质感横线：两端暗金，中心亮金。 */
    static void goldRule(GuiGeo geo, float x0, float x1, float y, float thickness, float alpha) {
        if (x1 - x0 < 1.0f || alpha <= 0.01f) return;
        float mid = (x0 + x1) * 0.5f;
        int edge = a(GOLD_DEEP, alpha);
        int core = a(GOLD_LIGHT, alpha);
        float h = thickness * 0.5f;
        geo.quad(x0, y - h, edge, x0, y + h, edge, mid, y + h, core, mid, y - h, core);
        geo.quad(mid, y - h, core, mid, y + h, core, x1, y + h, edge, x1, y - h, edge);
    }

    /** 由亮到透明的单向渐隐金线（towardRight 为 true 时向右渐隐）。 */
    static void goldFade(GuiGeo geo, float x0, float x1, float y, float thickness, float alpha, boolean towardRight) {
        if (x1 - x0 < 1.0f || alpha <= 0.01f) return;
        int bright = a(GOLD, alpha);
        int clear = a(GOLD, 0.0f);
        float h = thickness * 0.5f;
        int l = towardRight ? bright : clear;
        int r = towardRight ? clear : bright;
        geo.quad(x0, y - h, l, x0, y + h, l, x1, y + h, r, x1, y - h, r);
    }

    /** 竖向金线（上下渐隐）。 */
    static void goldVFade(GuiGeo geo, float x, float y0, float y1, float thickness, int color, float alpha) {
        if (y1 - y0 < 1.0f || alpha <= 0.01f) return;
        float mid = (y0 + y1) * 0.5f;
        float h = thickness * 0.5f;
        int c = a(color, alpha);
        int z = a(color, 0.0f);
        geo.quad(x - h, y0, z, x + h, y0, z, x + h, mid, c, x - h, mid, c);
        geo.quad(x - h, mid, c, x + h, mid, c, x + h, y1, z, x - h, y1, z);
    }

    // ==================== 阶梯角框（Ziggurat corners） ====================

    /** 阶梯切角外框的闭合折线（从顶边中点起顺时针），适合描线与 {@link #trace} 入场。 */
    static float[] steppedOutline(float x, float y, float w, float h, float s) {
        float x1 = x + w;
        float y1 = y + h;
        float cx = x + w * 0.5f;
        return new float[]{
                cx, y,
                x1 - 2 * s, y, x1 - 2 * s, y + s, x1 - s, y + s, x1 - s, y + 2 * s, x1, y + 2 * s,
                x1, y1 - 2 * s, x1 - s, y1 - 2 * s, x1 - s, y1 - s, x1 - 2 * s, y1 - s, x1 - 2 * s, y1,
                cx, y1,
                x + 2 * s, y1, x + 2 * s, y1 - s, x + s, y1 - s, x + s, y1 - 2 * s, x, y1 - 2 * s,
                x, y + 2 * s, x + s, y + 2 * s, x + s, y + s, x + 2 * s, y + s, x + 2 * s, y
        };
    }

    /** 阶梯切角实心填充（竖向渐变），由 5 个矩形拼成。 */
    static void steppedFill(GuiGeo geo, float x, float y, float w, float h, float s, int top, int bottom) {
        float x1 = x + w;
        float y1 = y + h;
        vband(geo, x + 2 * s, y, x1 - 2 * s, y1, y, y1, top, bottom);
        vband(geo, x + s, y + s, x + 2 * s, y1 - s, y, y1, top, bottom);
        vband(geo, x1 - 2 * s, y + s, x1 - s, y1 - s, y, y1, top, bottom);
        vband(geo, x, y + 2 * s, x + s, y1 - 2 * s, y, y1, top, bottom);
        vband(geo, x1 - s, y + 2 * s, x1, y1 - 2 * s, y, y1, top, bottom);
    }

    private static void vband(GuiGeo geo, float x0, float y0, float x1, float y1,
                              float gy0, float gy1, int top, int bottom) {
        if (x1 <= x0 || y1 <= y0) return;
        float span = Math.max(0.001f, gy1 - gy0);
        int c0 = GuiGeo.lerpColor(top, bottom, (y0 - gy0) / span);
        int c1 = GuiGeo.lerpColor(top, bottom, (y1 - gy0) / span);
        geo.rectV(x0, y0, x1, y1, c0, c1);
    }

    /** 四角的双 L 形金色角花 + 小菱形。 */
    static void cornerOrnaments(GuiGeo geo, float x, float y, float w, float h, float size, int color, float alpha) {
        if (alpha <= 0.01f) return;
        int c = a(color, alpha);
        int soft = a(color, alpha * 0.45f);
        float[][] corners = {{x, y, 1, 1}, {x + w, y, -1, 1}, {x, y + h, 1, -1}, {x + w, y + h, -1, -1}};
        for (float[] k : corners) {
            float cx = k[0];
            float cy = k[1];
            float dx = k[2];
            float dy = k[3];
            geo.line(cx + dx * 3, cy + dy * 3, cx + dx * (3 + size), cy + dy * 3, 1.0f, c);
            geo.line(cx + dx * 3, cy + dy * 3, cx + dx * 3, cy + dy * (3 + size), 1.0f, c);
            geo.line(cx + dx * 6, cy + dy * 6, cx + dx * (6 + size * 0.55f), cy + dy * 6, 0.7f, soft);
            geo.line(cx + dx * 6, cy + dy * 6, cx + dx * 6, cy + dy * (6 + size * 0.55f), 0.7f, soft);
            geo.diamond(cx + dx * (5 + size), cy + dy * 3, 1.3f, 1.3f, c);
            geo.diamond(cx + dx * 3, cy + dy * (5 + size), 1.3f, 1.3f, c);
        }
    }

    // ==================== 描线入场 ====================

    /** 闭合折线总周长。 */
    static float perimeter(float[] xy) {
        int n = xy.length / 2;
        float total = 0.0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            total += Mth.sqrt(sq(xy[j * 2] - xy[i * 2]) + sq(xy[j * 2 + 1] - xy[i * 2 + 1]));
        }
        return total;
    }

    /**
     * 自起点沿两个方向同时描线：progress=1 时为完整闭合描边。
     * 搭配 {@link #steppedOutline}（起点为顶边中点），呈现“金线自顶部向两侧环抱”的入场效果。
     */
    static void trace(GuiGeo geo, float[] xy, float progress, float thickness, int color) {
        float p = clamp01(progress);
        if (p <= 0.001f || ((color >>> 24) & 0xFF) == 0) return;
        if (p >= 0.999f) {
            geo.outline(xy, thickness, color);
            return;
        }
        float total = perimeter(xy);
        float half = total * p * 0.5f;
        traceRange(geo, xy, 0.0f, half, thickness, color);
        traceRange(geo, xy, total - half, total, thickness, color);
    }

    private static void traceRange(GuiGeo geo, float[] xy, float from, float to, float thickness, int color) {
        int n = xy.length / 2;
        float acc = 0.0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float x0 = xy[i * 2];
            float y0 = xy[i * 2 + 1];
            float x1 = xy[j * 2];
            float y1 = xy[j * 2 + 1];
            float len = Mth.sqrt(sq(x1 - x0) + sq(y1 - y0));
            float s0 = acc;
            float s1 = acc + len;
            acc = s1;
            if (len < 0.001f || s1 <= from || s0 >= to) continue;
            float t0 = Math.max(0.0f, (from - s0) / len);
            float t1 = Math.min(1.0f, (to - s0) / len);
            geo.line(Mth.lerp(t0, x0, x1), Mth.lerp(t0, y0, y1), Mth.lerp(t1, x0, x1), Mth.lerp(t1, y0, y1),
                    thickness, color);
        }
    }

    private static float sq(float v) {
        return v * v;
    }

    // ==================== 放射纹 · 扇形徽 · 人字纹 ====================

    /** 交替明暗的放射光束（建议在 {@link GuiGeo#glow} 叠加批次中绘制）。 */
    static void sunburst(GuiGeo geo, float cx, float cy, float rInner, float rOuter, int rays,
                         float rotation, int color, float alphaStrong, float alphaWeak) {
        if (rays <= 0 || rOuter <= rInner) return;
        float step = Mth.TWO_PI / rays;
        for (int i = 0; i < rays; i++) {
            float ang = rotation + i * step;
            boolean strong = (i & 1) == 0;
            float half = step * (strong ? 0.22f : 0.12f);
            float al = strong ? alphaStrong : alphaWeak;
            geo.ray(cx, cy, ang, half, rInner, rOuter, 1.0f, a(color, al), a(color, 0.0f));
        }
    }

    /** 半圆/扇形放射徽（a0..a1 弧度），含外缘弧线，典型 Art Deco 日出纹。 */
    static void fan(GuiGeo geo, float cx, float cy, float r, float a0, float a1, int rays,
                    int color, float alpha) {
        if (alpha <= 0.01f || r < 1.0f) return;
        float sweep = a1 - a0;
        for (int i = 0; i <= rays; i++) {
            float ang = a0 + sweep * (i / (float) rays);
            float ex = cx + Mth.cos(ang) * r;
            float ey = cy + Mth.sin(ang) * r;
            geo.line(cx + Mth.cos(ang) * r * 0.32f, cy + Mth.sin(ang) * r * 0.32f, ex, ey, 0.8f,
                    a(color, alpha * 0.85f), a(color, alpha * 0.25f));
        }
        geo.arc(cx, cy, r, r + 1.0f, 1.0f, a0, a1, a(color, alpha), a(color, alpha));
        geo.arc(cx, cy, r * 0.22f, r * 0.30f, 1.0f, a0, a1, a(color, alpha), a(color, alpha));
    }

    /** 横向人字纹带（chevron）。 */
    static void chevrons(GuiGeo geo, float x0, float x1, float y, float h, float step, int color, float alpha) {
        if (alpha <= 0.01f) return;
        int c = a(color, alpha);
        for (float x = x0; x + step <= x1 + 0.01f; x += step) {
            geo.line(x, y + h, x + step * 0.5f, y, 0.8f, c);
            geo.line(x + step * 0.5f, y, x + step, y + h, 0.8f, c);
        }
    }

    /** 由三颗菱形与两段渐隐金线组成的段落结束符。 */
    static void endMark(GuiGeo geo, float cx, float cy, float alpha) {
        if (alpha <= 0.01f) return;
        goldFade(geo, cx - 42, cx - 8, cy, 0.8f, alpha * 0.8f, false);
        goldFade(geo, cx + 8, cx + 42, cy, 0.8f, alpha * 0.8f, true);
        geo.diamond(cx, cy, 2.6f, 2.6f, a(GOLD_LIGHT, alpha));
        geo.diamond(cx - 6, cy, 1.4f, 1.4f, a(GOLD, alpha * 0.8f));
        geo.diamond(cx + 6, cy, 1.4f, 1.4f, a(GOLD, alpha * 0.8f));
    }

    /** 宝石菱形：深色填充 + 宝石色描边 + 内圈金线。 */
    static void jewel(GuiGeo geo, float cx, float cy, float r, int accent, float glowAmount, float alpha) {
        if (alpha <= 0.01f) return;
        geo.diamond(cx, cy, r, r, a(mix(LACQUER_1, accent, 0.22f + 0.18f * glowAmount), alpha));
        geo.diamondOutline(cx, cy, r, r, 1.0f, a(accent, (0.75f + 0.25f * glowAmount) * alpha));
        geo.diamondOutline(cx, cy, r - 2.6f, r - 2.6f, 0.6f, a(GOLD, (0.25f + 0.35f * glowAmount) * alpha));
    }

    // ==================== 分类符号（与九大分类一一对应） ====================

    /** 绘制分类符号；size 为外接半径。 */
    static void categoryGlyph(GuiGeo geo, String id, float cx, float cy, float size, int color) {
        float s = size;
        switch (id) {
            case "all" -> {
                for (int i = 0; i < 4; i++) {
                    float ang = i * Mth.PI / 4.0f;
                    float dx = Mth.cos(ang) * s;
                    float dy = Mth.sin(ang) * s;
                    geo.line(cx - dx, cy - dy, cx + dx, cy + dy, i % 2 == 0 ? 1.1f : 0.7f, color);
                }
                geo.diamond(cx, cy, s * 0.32f, s * 0.32f, color);
            }
            case "innocent" -> {
                float[] shield = {cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy - s * 0.8f,
                        cx + s * 0.8f, cy + s * 0.05f, cx, cy + s, cx - s * 0.8f, cy + s * 0.05f};
                geo.outline(shield, 1.0f, color);
                geo.line(cx, cy - s * 0.45f, cx, cy + s * 0.5f, 0.8f, color);
            }
            case "vigilante" -> {
                geo.ring(cx, cy, s * 0.55f, s * 0.72f, color);
                geo.line(cx - s, cy, cx - s * 0.3f, cy, 0.9f, color);
                geo.line(cx + s * 0.3f, cy, cx + s, cy, 0.9f, color);
                geo.line(cx, cy - s, cx, cy - s * 0.3f, 0.9f, color);
                geo.line(cx, cy + s * 0.3f, cx, cy + s, 0.9f, color);
            }
            case "neutral" -> {
                geo.line(cx - s * 0.9f, cy - s * 0.35f, cx + s * 0.9f, cy - s * 0.35f, 0.9f, color);
                geo.line(cx, cy - s * 0.9f, cx, cy + s * 0.75f, 0.9f, color);
                geo.line(cx - s * 0.45f, cy + s * 0.8f, cx + s * 0.45f, cy + s * 0.8f, 0.9f, color);
                geo.tri(cx - s * 0.9f, cy + s * 0.2f, color, cx - s * 0.55f, cy - s * 0.35f, color,
                        cx - s * 0.2f, cy + s * 0.2f, color);
                geo.tri(cx + s * 0.2f, cy + s * 0.2f, color, cx + s * 0.55f, cy - s * 0.35f, color,
                        cx + s * 0.9f, cy + s * 0.2f, color);
            }
            case "neutral_killer" -> {
                geo.arc(cx + s * 0.1f, cy, s * 0.55f, s * 0.9f, 1.0f, Mth.PI * 0.55f, Mth.PI * 1.45f, color, color);
                geo.diamond(cx + s * 0.45f, cy - s * 0.25f, s * 0.22f, s * 0.22f, color);
            }
            case "killer" -> {
                geo.tri(cx, cy - s, color, cx - s * 0.28f, cy + s * 0.25f, color, cx + s * 0.28f, cy + s * 0.25f, color);
                geo.line(cx - s * 0.62f, cy + s * 0.3f, cx + s * 0.62f, cy + s * 0.3f, 1.0f, color);
                geo.line(cx, cy + s * 0.3f, cx, cy + s * 0.95f, 1.2f, color);
            }
            case "modifier" -> {
                geo.diamond(cx, cy, s * 0.28f, s, color);
                geo.diamond(cx, cy, s, s * 0.28f, color);
                geo.diamond(cx + s * 0.7f, cy - s * 0.7f, s * 0.16f, s * 0.16f, color);
            }
            case "item" -> {
                geo.rectOutline(cx - s * 0.85f, cy - s * 0.4f, cx + s * 0.85f, cy + s * 0.8f, 0.9f, color);
                geo.rectOutline(cx - s * 0.35f, cy - s * 0.8f, cx + s * 0.35f, cy - s * 0.4f, 0.8f, color);
                geo.line(cx - s * 0.85f, cy + s * 0.15f, cx + s * 0.85f, cy + s * 0.15f, 0.7f, color);
            }
            default -> {
                // other：心形（赞助玩偶 / 地图规则等收藏类）
                geo.disc(cx - s * 0.38f, cy - s * 0.22f, s * 0.42f, color);
                geo.disc(cx + s * 0.38f, cy - s * 0.22f, s * 0.42f, color);
                geo.tri(cx - s * 0.78f, cy - s * 0.08f, color, cx + s * 0.78f, cy - s * 0.08f, color, cx, cy + s * 0.85f, color);
            }
        }
    }

    // ==================== 文字辅助 ====================

    static boolean textVisible(int color) {
        return ((color >>> 24) & 0xFF) >= MIN_TEXT_ALPHA;
    }

    static void text(GuiGraphics g, Font font, Component text, float x, float y, int color, boolean shadow) {
        if (!textVisible(color) || text == null) return;
        g.drawString(font, text, Math.round(x), Math.round(y), color, shadow);
    }

    static void text(GuiGraphics g, Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow) {
        if (!textVisible(color) || text == null) return;
        g.drawString(font, text, Math.round(x), Math.round(y), color, shadow);
    }

    static void text(GuiGraphics g, Font font, String text, float x, float y, int color, boolean shadow) {
        if (!textVisible(color) || text == null || text.isEmpty()) return;
        g.drawString(font, text, Math.round(x), Math.round(y), color, shadow);
    }

    static void centered(GuiGraphics g, Font font, Component text, float cx, float y, int color, boolean shadow) {
        if (!textVisible(color) || text == null) return;
        g.drawString(font, text, Math.round(cx - font.width(text) / 2.0f), Math.round(y), color, shadow);
    }

    /** 缩放绘制（scale 建议预先经过 {@link TicketArt#crisp} 取整）。 */
    static void scaled(GuiGraphics g, Font font, Component text, float x, float y, float scale, int color, boolean shadow) {
        if (!textVisible(color) || text == null) return;
        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0.0f);
            g.pose().scale(scale, scale, 1.0f);
            g.drawString(font, text, 0, 0, color, shadow);
        } finally {
            g.pose().popPose();
        }
    }

    /** 宽字距英文小标签（左对齐）。 */
    static void tracked(GuiGraphics g, Font font, String text, float x, float y, float scale, int color) {
        if (!textVisible(color) || text == null || text.isEmpty()) return;
        TicketArt.drawTrackedLeft(g, font, text, x, y, scale, color);
    }

    static float trackedWidth(Font font, String text, float scale) {
        return TicketArt.trackedWidth(font, text, scale);
    }

    /** 取名称中第一个可见字符作为徽章字（中文直接取首字，拉丁字母转大写）。 */
    static String monogram(String name) {
        if (name == null) return "?";
        for (int i = 0; i < name.length(); ) {
            int cp = name.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) {
                return new String(Character.toChars(Character.toUpperCase(cp)));
            }
            i += Character.charCount(cp);
        }
        return "?";
    }
}
