package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 乘员名录的舞台层：黑漆幕布、远景巨型放射纹、菱格暗纹、上浮金尘与暗角，
 * 以及进入/关闭时的「双开漆面车厢门」转场。
 *
 * <p>所有动画量由调用方传入；{@code lightweight} 时关闭旋转、金尘等持续动效，只保留静态层次。</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveBackdrop {

    private static final int DUST_COUNT = 44;

    private RoleArchiveBackdrop() {
    }

    // ==================== 舞台背景 ====================

    static void render(GuiGraphics g, int w, int h, float timeSec, float alpha,
                       float parallaxX, float parallaxY, int accent,
                       float focusX, float focusY, boolean lightweight) {
        if (alpha <= 0.01f) return;

        // 1) 黑漆底幕（保留少许透明度，让局内模糊世界若隐若现）
        GuiGeo base = GuiGeo.begin(g);
        base.rectV(0, 0, w, h, DecoArt.a(DecoArt.LACQUER_1, 0.90f * alpha), DecoArt.a(DecoArt.LACQUER_0, 0.95f * alpha));

        // 2) 菱格暗纹（随鼠标轻微视差）
        float spacing = 26.0f;
        float ox = (parallaxX * 6.0f) % spacing;
        float oy = (parallaxY * 4.0f) % spacing;
        int lattice = DecoArt.a(DecoArt.GOLD, 0.028f * alpha);
        for (float d = -h; d < w + h; d += spacing) {
            base.line(d + ox, oy - spacing, d + ox + h + spacing * 2, oy + h + spacing, 0.6f, lattice);
            base.line(d + ox, oy + h + spacing, d + ox + h + spacing * 2, oy - spacing, 0.6f, lattice);
        }
        base.end();

        // 3) 远景巨型放射纹 + 阵营色柔光（叠加混合）
        GuiGeo glow = GuiGeo.glow(g);
        float rot = lightweight ? 0.0f : timeSec * 0.018f;
        float sunX = w * 0.5f + parallaxX * 10.0f;
        float sunY = -h * 0.22f + parallaxY * 6.0f;
        DecoArt.sunburst(glow, sunX, sunY, h * 0.18f, Math.max(w, h) * 1.25f, 40, rot,
                DecoArt.GOLD, 0.075f * alpha, 0.035f * alpha);
        glow.softGlow(focusX, focusY, w * 0.42f, h * 0.55f, accent, Math.round(30 * alpha));
        glow.softGlow(sunX, 0, w * 0.5f, h * 0.35f, DecoArt.GOLD, Math.round(16 * alpha));

        // 4) 上浮金尘（菱形微粒，闪烁）
        if (!lightweight) {
            for (int i = 0; i < DUST_COUNT; i++) {
                float hx = DecoArt.hash(i * 7 + 3);
                float hy = DecoArt.hash(i * 13 + 11);
                float hs = DecoArt.hash(i * 31 + 5);
                float speed = 6.0f + hs * 14.0f;
                float travel = h + 24.0f;
                float py = h + 12.0f - ((timeSec * speed + hy * travel) % travel);
                float px = hx * w + Mth.sin(timeSec * (0.25f + hs * 0.4f) + i) * 9.0f + parallaxX * (4.0f + hs * 10.0f);
                float tw = 0.45f + 0.55f * (0.5f + 0.5f * Mth.sin(timeSec * (1.2f + hs * 2.2f) + i * 1.7f));
                float size = 0.6f + hs * 1.2f;
                float edgeFade = Mth.clamp(Math.min(py, h - py) / 40.0f, 0.0f, 1.0f);
                int c = DecoArt.a(i % 5 == 0 ? accent : DecoArt.GOLD_LIGHT, 0.55f * tw * edgeFade * alpha);
                glow.diamond(px, py, size, size * 1.6f, c);
            }
        }
        glow.end();

        // 5) 暗角
        GuiGeo vig = GuiGeo.begin(g);
        int dark = DecoArt.a(DecoArt.LACQUER_0, 0.55f * alpha);
        int clear = DecoArt.a(DecoArt.LACQUER_0, 0.0f);
        float side = Math.min(90.0f, w * 0.12f);
        vig.rectH(0, 0, side, h, dark, clear);
        vig.rectH(w - side, 0, w, h, clear, dark);
        vig.rectV(0, 0, w, h * 0.12f, DecoArt.a(DecoArt.LACQUER_0, 0.45f * alpha), clear);
        vig.rectV(0, h * 0.86f, w, h, clear, DecoArt.a(DecoArt.LACQUER_0, 0.6f * alpha));
        vig.end();
    }

    // ==================== 双开漆面车厢门 ====================

    /**
     * 绘制左右两扇漆面门。
     *
     * @param open      0 = 完全闭合，1 = 完全打开（已滑出屏幕）
     * @param seamGlow  门缝金光强度 0..1
     * @param alpha     整体不透明度（关闭末段用于淡出）
     */
    static void doors(GuiGraphics g, int w, int h, float open, float seamGlow, int accent,
                      float timeSec, float alpha) {
        if (alpha <= 0.01f || open >= 0.999f) return;
        float half = w * 0.5f;
        float slide = DecoArt.clamp01(open) * (half + 18.0f);

        g.pose().pushPose();
        try {
            g.pose().translate(0.0f, 0.0f, 400.0f);
            drawDoor(g, -slide, half, h, true, accent, timeSec, alpha);
            drawDoor(g, half + slide, half, h, false, accent, timeSec, alpha);

            GuiGeo fx = GuiGeo.glow(g);
            // 门缝金光（闭合时最亮）
            if (seamGlow > 0.01f) {
                float closed = 1.0f - DecoArt.clamp01(open);
                float cx = half;
                fx.rectH(cx - 22, 0, cx, h, DecoArt.a(DecoArt.GOLD, 0.0f), DecoArt.a(DecoArt.GOLD_LIGHT, 0.45f * seamGlow * alpha));
                fx.rectH(cx, 0, cx + 22, h, DecoArt.a(DecoArt.GOLD_LIGHT, 0.45f * seamGlow * alpha), DecoArt.a(DecoArt.GOLD, 0.0f));
                fx.rect(cx - 0.75f, 0, cx + 0.75f, h, DecoArt.a(DecoArt.GOLD_PALE, seamGlow * closed * alpha));
                fx.softGlow(cx, h * 0.5f, 70.0f + 60.0f * seamGlow, h * 0.6f, DecoArt.GOLD_LIGHT,
                        Math.round(70 * seamGlow * alpha));
            }
            fx.end();
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawDoor(GuiGraphics g, float x, float dw, int h, boolean left, int accent,
                                 float timeSec, float alpha) {
        float x1 = x + dw;
        float seamX = left ? x1 : x;
        float dir = left ? -1.0f : 1.0f;
        float cy = h * 0.5f;

        GuiGeo geo = GuiGeo.begin(g);
        // 漆面底板
        geo.rectV(x, 0, x1, h, DecoArt.a(DecoArt.LACQUER_3, alpha), DecoArt.a(DecoArt.LACQUER_0, alpha));
        // 靠门缝一侧的竖向细金条纹
        int stripe = DecoArt.a(DecoArt.GOLD, 0.16f * alpha);
        for (int i = 1; i <= 6; i++) {
            float sx = seamX + dir * (8.0f + i * 5.0f);
            geo.line(sx, 0, sx, h, 0.6f, stripe);
        }
        // 内嵌阶梯金框
        float inset = Math.min(22.0f, dw * 0.08f);
        float fx0 = x + inset;
        float fx1 = x1 - inset;
        if (left) fx1 -= 28.0f; else fx0 += 28.0f;
        if (fx1 - fx0 > 30.0f) {
            geo.outline(DecoArt.steppedOutline(fx0, inset, fx1 - fx0, h - inset * 2, 4.0f), 1.0f,
                    DecoArt.a(DecoArt.GOLD, 0.55f * alpha));
            geo.outline(DecoArt.steppedOutline(fx0 + 5, inset + 5, fx1 - fx0 - 10, h - inset * 2 - 10, 3.0f), 0.6f,
                    DecoArt.a(DecoArt.GOLD_DEEP, 0.7f * alpha));
            // 上下人字纹饰带
            DecoArt.chevrons(geo, fx0 + 10, fx1 - 10, inset + 14, 5.0f, 10.0f, DecoArt.GOLD, 0.35f * alpha);
            DecoArt.chevrons(geo, fx0 + 10, fx1 - 10, h - inset - 19, 5.0f, 10.0f, DecoArt.GOLD, 0.35f * alpha);
        }
        // 门缝处半个日出徽章（两扇门合拢即成完整徽章）
        float r = Math.min(h * 0.24f, dw * 0.55f);
        float a0 = left ? Mth.HALF_PI : -Mth.HALF_PI;
        float a1 = a0 + Mth.PI;
        geo.arc(seamX, cy, r * 0.98f, r * 1.04f, 1.0f, a0, a1,
                DecoArt.a(DecoArt.GOLD_LIGHT, 0.9f * alpha), DecoArt.a(DecoArt.GOLD_LIGHT, 0.9f * alpha));
        geo.arc(seamX, cy, r * 1.12f, r * 1.15f, 1.0f, a0, a1,
                DecoArt.a(DecoArt.GOLD, 0.5f * alpha), DecoArt.a(DecoArt.GOLD, 0.5f * alpha));
        geo.arc(seamX, cy, 0.0f, r * 0.42f, 1.0f, a0, a1,
                DecoArt.a(DecoArt.mix(DecoArt.LACQUER_2, accent, 0.45f), alpha),
                DecoArt.a(DecoArt.mix(DecoArt.LACQUER_1, accent, 0.25f), alpha));
        geo.arc(seamX, cy, r * 0.42f, r * 0.46f, 1.0f, a0, a1,
                DecoArt.a(DecoArt.GOLD_LIGHT, 0.85f * alpha), DecoArt.a(DecoArt.GOLD_LIGHT, 0.85f * alpha));
        int rays = 9;
        for (int i = 0; i <= rays; i++) {
            float ang = a0 + Mth.PI * (i / (float) rays);
            float rin = r * 0.52f;
            float rout = r * (i % 2 == 0 ? 0.94f : 0.78f);
            geo.line(seamX + Mth.cos(ang) * rin, cy + Mth.sin(ang) * rin,
                    seamX + Mth.cos(ang) * rout, cy + Mth.sin(ang) * rout,
                    i % 2 == 0 ? 1.2f : 0.7f, DecoArt.a(DecoArt.GOLD, 0.8f * alpha));
        }
        // 门缝边缘亮线
        geo.rect(seamX - (left ? 1.5f : 0.0f), 0, seamX + (left ? 0.0f : 1.5f), h, DecoArt.a(DecoArt.GOLD_LIGHT, 0.85f * alpha));
        geo.end();

        // 门边投向内容的柔和阴影
        GuiGeo shade = GuiGeo.begin(g);
        float sw = 16.0f;
        if (left) {
            shade.rectH(x1, 0, x1 + sw, h, DecoArt.a(DecoArt.LACQUER_0, 0.55f * alpha), DecoArt.a(DecoArt.LACQUER_0, 0.0f));
        } else {
            shade.rectH(x - sw, 0, x, h, DecoArt.a(DecoArt.LACQUER_0, 0.0f), DecoArt.a(DecoArt.LACQUER_0, 0.55f * alpha));
        }
        shade.end();
    }
}
