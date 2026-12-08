package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 星穹棱镜 · 乘员观测台舞台背景：深空靛青磨砂天幕、精密正交星图网格、
 * 随角色阵营动态变色的偏心星盘轨道环、漂浮四芒星尘，以及开场横向棱镜扫描光束。
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveBackdrop {

    private static final int STAR_COUNT = 36;

    private RoleArchiveBackdrop() {
    }

    static void render(GuiGraphics g, int w, int h, float timeSec, float alpha,
                       float parallaxX, float parallaxY, int accent,
                       float focusX, float focusY, float detailPresence,
                       float scanProgress, boolean lightweight) {
        if (alpha <= 0.01f) return;
        float focusWeight = DecoArt.clamp01(detailPresence);

        // 1) 深空靛青磨砂底幕（保留微透层次感，融合局内或主菜单背景）
        GuiGeo base = GuiGeo.begin(g);
        base.rectV(0, 0, w, h,
                DecoArt.a(DecoArt.VOID_1, 0.90f * alpha),
                DecoArt.a(DecoArt.VOID_0, 0.95f * alpha));

        // 2) 正交观测坐标网格与微十字准星（随鼠标柔和视差）
        float grid = 34.0f;
        float ox = (parallaxX * 5.0f) % grid;
        float oy = (parallaxY * 4.0f) % grid;
        int lineCol = DecoArt.a(DecoArt.CYAN_SOFT, 0.032f * alpha);
        int crossCol = DecoArt.a(DecoArt.CYAN, 0.085f * alpha);
        for (float gx = ox - grid; gx < w + grid; gx += grid) {
            base.line(gx, 0, gx, h, 0.55f, lineCol);
        }
        for (float gy = oy - grid; gy < h + grid; gy += grid) {
            base.line(0, gy, w, gy, 0.55f, lineCol);
        }
        if (!lightweight) {
            for (float gx = ox + grid; gx < w; gx += grid * 2.0f) {
                for (float gy = oy + grid; gy < h; gy += grid * 2.0f) {
                    base.line(gx - 2.0f, gy, gx + 2.0f, gy, 0.55f, crossCol);
                    base.line(gx, gy - 2.0f, gx, gy + 2.0f, 0.55f, crossCol);
                }
            }
        }

        // 3) 偏心巨型星盘轨道环（仅在选定角色展开详情时浮现，未选定时保持右侧纯净留空）
        float astroX = focusX + parallaxX * 8.0f;
        float astroY = focusY + parallaxY * 6.0f;
        if (focusWeight > 0.01f) {
            float rOuter = Math.min(w, h) * 0.62f;
            float rot = lightweight ? 0.25f : timeSec * 0.06f;
            base.ring(astroX, astroY, rOuter * 0.68f, rOuter * 0.68f + 0.7f,
                    DecoArt.a(DecoArt.EDGE_CRISP, 0.22f * focusWeight * alpha));
            base.ring(astroX, astroY, rOuter, rOuter + 0.7f,
                    DecoArt.a(DecoArt.EDGE_SUBTLE, 0.30f * focusWeight * alpha));
            for (int i = 0; i < 4; i++) {
                float a0 = rot + i * Mth.HALF_PI;
                base.arc(astroX, astroY, rOuter * 0.84f, rOuter * 0.84f + 0.9f, 1.0f,
                        a0, a0 + 0.55f,
                        DecoArt.a(accent, 0.16f * focusWeight * alpha),
                        DecoArt.a(DecoArt.CYAN_SOFT, 0.03f * focusWeight * alpha));
            }
        }
        base.end();

        // 4) 棱镜星云柔光与漂浮四芒星尘（Additive 叠加，避免污染四周阵营边缘动效色相）
        GuiGeo glow = GuiGeo.glow(g);
        if (focusWeight > 0.01f) {
            glow.softGlow(astroX, astroY, w * 0.42f, h * 0.56f, accent, Math.round(30 * focusWeight * alpha));
        }
        glow.softGlow(w * 0.18f - parallaxX * 6.0f, h * 0.24f, w * 0.26f, h * 0.36f,
                DecoArt.CYAN, Math.round(14 * (1.0f - 0.45f * focusWeight) * alpha));

        if (!lightweight) {
            for (int i = 0; i < STAR_COUNT; i++) {
                float hx = DecoArt.hash(i * 11 + 5);
                float hy = DecoArt.hash(i * 19 + 7);
                float hs = DecoArt.hash(i * 37 + 13);
                float driftX = (hx * (w + 40.0f) + timeSec * (3.0f + hs * 7.0f)) % (w + 40.0f) - 20.0f;
                float driftY = hy * h + Mth.sin(timeSec * (0.35f + hs * 0.5f) + i) * 8.0f
                        + parallaxY * (3.0f + hs * 7.0f);
                float pulse = 0.35f + 0.65f * (0.5f + 0.5f * Mth.sin(timeSec * (1.4f + hs * 2.0f) + i * 2.1f));
                float edgeFade = Mth.clamp(Math.min(driftY, h - driftY) / 36.0f, 0.0f, 1.0f);
                int col = (i % 4 == 0) ? accent : (i % 3 == 0 ? DecoArt.CYAN : DecoArt.SPECULAR);
                DecoArt.starMote(glow, driftX, driftY, 1.0f + hs * 1.6f,
                        DecoArt.a(col, 0.45f * pulse * edgeFade * alpha));
            }
        }

        // 5) 入场棱镜水平扫描光幕
        if (!lightweight && scanProgress > 0.005f && scanProgress < 0.995f) {
            float sy = Mth.lerp(DecoArt.easeOutCubic(scanProgress), -12.0f, h + 24.0f);
            float fade = DecoArt.bump(scanProgress);
            glow.rectV(0, sy - 22.0f, w, sy,
                    DecoArt.a(DecoArt.CYAN, 0.0f),
                    DecoArt.a(DecoArt.CYAN, 0.16f * fade * alpha));
            glow.rect(0, sy - 0.8f, w, sy + 0.8f,
                    DecoArt.a(DecoArt.SPECULAR, 0.42f * fade * alpha));
        }
        glow.end();

        // 6) 四周冷色光学暗角，聚拢三栏视觉重心
        GuiGeo vig = GuiGeo.begin(g);
        int dark = DecoArt.a(DecoArt.VOID_0, 0.52f * alpha);
        int clear = DecoArt.a(DecoArt.VOID_0, 0.0f);
        float side = Math.min(72.0f, w * 0.09f);
        vig.rectH(0, 0, side, h, dark, clear);
        vig.rectH(w - side, 0, w, h, clear, dark);
        vig.rectV(0, 0, w, h * 0.09f, DecoArt.a(DecoArt.VOID_0, 0.42f * alpha), clear);
        vig.rectV(0, h * 0.90f, w, h, clear, DecoArt.a(DecoArt.VOID_0, 0.55f * alpha));
        vig.end();
    }
}
