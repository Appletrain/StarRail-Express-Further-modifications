package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * 午夜卧铺 · 列车长检票台背景：
 * 彻底移除太空正交坐标网格、闪烁星尘、旋转星盘与激光扫描线；
 * 改用沉稳的胡桃木检票桌面、左上角古董拉丝黄铜台灯底座与单盏暖黄白炽阅读灯柔和漫射衰减。
 *
 * <p>静止阅读态保持 0 路循环动画，让视觉注意力完全聚焦于午夜蓝皮革台账与象牙档案纸。</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveBackdrop {

    private static final int WOOD_TOP = 0xFF28190E;
    private static final int WOOD_DARK = 0xFF0E0804;
    private static final int WOOD_GRAIN_LIGHT = 0xFF362214;
    private static final int WOOD_GRAIN_DARK = 0xFF080402;

    private RoleArchiveBackdrop() {
    }

    static void render(GuiGraphics g, int w, int h, float timeSec, float alpha,
                       float parallaxX, float parallaxY, int accent,
                       float focusX, float focusY, float detailPresence,
                       float scanProgress, boolean lightweight) {
        if (alpha <= 0.01f) return;

        // 1) 胡桃木包厢书桌哑光基底（静态木纹肌理，无任何动态闪烁）
        GuiGeo desk = GuiGeo.begin(g);
        desk.rectV(0, 0, w, h,
                DecoArt.a(WOOD_TOP, 0.98f * alpha),
                DecoArt.a(WOOD_DARK, 0.99f * alpha));

        if (!lightweight) {
            int bands = Math.max(22, h / 8);
            for (int i = 0; i < bands; i++) {
                float y = (i + 0.5f) * (h / (float) bands);
                float n = DecoArt.hash(i * 37 + 11);
                float thick = 0.7f + n * 1.3f;
                int grainCol = (i & 1) == 0
                        ? DecoArt.a(WOOD_GRAIN_LIGHT, (0.16f + 0.12f * n) * alpha)
                        : DecoArt.a(WOOD_GRAIN_DARK, (0.22f + 0.14f * n) * alpha);
                desk.rect(0, y, w, y + thick, grainCol);
                float segX = DecoArt.hash(i * 73 + 5) * w * 0.65f;
                float segW = w * (0.18f + 0.26f * DecoArt.hash(i * 19 + 3));
                desk.line(segX, y + 1.1f, Math.min(w, segX + segW), y + 1.1f + (n - 0.5f) * 1.4f,
                        0.6f, DecoArt.a(WOOD_GRAIN_LIGHT, 0.12f * alpha));
            }
        }

        // 2) 左上角包厢古董车削黄铜台灯底座与弧形灯罩边缘（复刻概念图左上角黄铜阅读灯实物，不被顶栏文字遮挡）
        float lampScale = Mth.clamp(Math.min(w, h) / 500.0f, 0.62f, 1.18f);
        float baseCx = 14.0f * lampScale;
        float baseCy = 20.0f * lampScale;
        float baseR = 30.0f * lampScale;

        // 台灯底座投在胡桃木桌上的柔和阴影
        desk.disc(baseCx + 3.8f * lampScale, baseCy + 5.2f * lampScale, baseR * 1.16f, baseR * 1.16f,
                DecoArt.a(0xFF000000, 0.65f * alpha), DecoArt.a(0xFF000000, 0.0f));
        // 外圈深古铜阶梯底盘
        desk.disc(baseCx, baseCy, baseR, baseR,
                DecoArt.a(0xFF8E6B33, alpha), DecoArt.a(0xFF3A270F, alpha));
        desk.ring(baseCx, baseCy, baseR - 1.5f * lampScale, baseR,
                DecoArt.a(0xFF261909, 0.94f * alpha));
        // 中层车削拉丝亮黄铜折光环
        desk.disc(baseCx - 1.0f * lampScale, baseCy - 1.0f * lampScale, baseR * 0.78f, baseR * 0.78f,
                DecoArt.a(0xFFF5DA96, alpha), DecoArt.a(0xFF9A7436, alpha));
        desk.ring(baseCx, baseCy, baseR * 0.61f, baseR * 0.65f,
                DecoArt.a(0xFF563D19, 0.88f * alpha));
        // 内层灯柱法兰与黄铜固定圆头螺钉
        desk.disc(baseCx, baseCy, baseR * 0.43f, baseR * 0.43f,
                DecoArt.a(0xFFD9AF60, alpha), DecoArt.a(0xFF6B4E20, alpha));
        float screwOff = baseR * 0.54f;
        desk.disc(baseCx + screwOff * 0.56f, baseCy + screwOff * 0.62f, 2.3f * lampScale,
                DecoArt.a(0xFF453012, alpha));
        desk.disc(baseCx + screwOff * 0.52f, baseCy + screwOff * 0.58f, 1.45f * lampScale,
                DecoArt.a(0xFFF6DC9B, alpha));

        // 探入左上画面的弧形黄铜灯罩一角
        float shadeCx = 24.0f * lampScale;
        float shadeCy = -5.0f * lampScale;
        float shadeR = 33.0f * lampScale;
        desk.disc(shadeCx + 1.8f * lampScale, shadeCy + 3.5f * lampScale, shadeR * 1.05f, shadeR * 0.82f,
                DecoArt.a(0xFF000000, 0.46f * alpha), DecoArt.a(0xFF000000, 0.0f));
        desk.disc(shadeCx, shadeCy, shadeR, shadeR * 0.76f,
                DecoArt.a(0xFFE8C477, alpha), DecoArt.a(0xFF5B4119, alpha));
        desk.arc(shadeCx, shadeCy, shadeR - 1.5f * lampScale, shadeR, 0.76f,
                0.08f, Mth.PI * 0.88f,
                DecoArt.a(0xFFF8E2A6, 0.92f * alpha), DecoArt.a(0xFF8A6830, 0.88f * alpha));
        desk.end();

        // 3) 单盏左上方车厢黄铜阅读灯柔和漫射衰减（静止不闪烁，模拟真实白炽暖光）
        GuiGeo lamp = GuiGeo.glow(g);
        lamp.softGlow(w * 0.08f, h * 0.06f, w * 0.64f, h * 0.70f,
                RailArt.LAMP, Math.round(44 * alpha));
        lamp.softGlow(32.0f * lampScale, 18.0f * lampScale, 115.0f * lampScale, 90.0f * lampScale,
                RailArt.CHAMPAGNE, Math.round(36 * alpha));
        lamp.end();

        // 4) 桌面右下与四周自然暖黑暗角，烘托幽闭悬疑卧铺车厢氛围
        GuiGeo vig = GuiGeo.begin(g);
        int shadowEdge = DecoArt.a(0xFF050302, 0.56f * alpha);
        int clear = DecoArt.a(0xFF050302, 0.0f);
        float side = Math.min(80.0f, w * 0.09f);
        vig.rectH(w - side * 1.3f, 0, w, h, clear, shadowEdge);
        vig.rectH(0, h * 0.48f, side * 0.6f, h, DecoArt.a(0xFF050302, 0.28f * alpha), clear);
        vig.rectV(0, h * 0.85f, w, h, clear, DecoArt.a(0xFF050302, 0.60f * alpha));
        vig.end();
    }
}
