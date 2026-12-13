package com.habitrain.core.client.gui;

import net.minecraft.util.Mth;

/**
 * 背包车票页与局内印章册邮票里的小线框图标。
 *
 * <p>各图标网格在首次使用时惰性构建一次，坐标单位缩放到半径约 1，配合 {@link Wire3D.View} 投影绘制。</p>
 */
final class WireModels {
    private WireModels() {
    }

    // ==================== 邮票图标 ====================

    /** 邮票图标：按菜单项的翻译键挑选，未知菜单项用水晶。模型都缩放到半径约 1。 */
    enum Icon {
        TOP_HAT, GLOBE, TURNTABLE, TROPHY, DRESS_FORM, SUITCASE, GEAR, STOPWATCH, CARDS, MAGNIFIER, GIFT,
        ENVELOPE, FEATHER, TICKET, CRYSTAL;

        private Wire3D.Mesh mesh;

        Wire3D.Mesh mesh() {
            if (mesh == null) {
                mesh = buildIcon(this);
            }
            return mesh;
        }
    }

    private static Wire3D.Mesh buildIcon(Icon icon) {
        Wire3D.Mesh m = new Wire3D.Mesh();
        switch (icon) {
            case TOP_HAT -> {
                m.lathe(0, -0.62f, 0, new float[] {1.0f, 0.0f, 0.6f, 0.1f, 0.55f, 1.0f, 0.6f, 1.12f, 0.0f, 1.12f}, 18, 8);
                m.circleY(0, -0.3f, 0, 0.575f, 18);
            }
            case GLOBE -> {
                float tilt = 0.4f;
                float ax = Mth.sin(tilt);
                float ay = Mth.cos(tilt);
                for (int k = -1; k <= 1; k++) {
                    float h = k * 0.5f;
                    float rr = Mth.sqrt(1.0f - h * h) * 0.85f;
                    m.circle(ax * h * 0.85f, ay * h * 0.85f, 0, rr, Mth.cos(tilt), -Mth.sin(tilt), 0, 0, 0, 1, 20);
                }
                for (int i = 0; i < 4; i++) {
                    float a = Mth.PI * i / 4.0f;
                    m.circle(0, 0, 0, 0.85f, Mth.cos(tilt) * Mth.cos(a), -Mth.sin(tilt) * Mth.cos(a), Mth.sin(a),
                            ax, ay, 0, 22);
                }
                m.line(-ax * 1.1f, -ay * 1.1f, 0, ax * 1.1f, ay * 1.1f, 0);
                m.arc(0, 0, 0, 1.02f, Mth.cos(tilt), -Mth.sin(tilt), 0, ax, ay, 0, -0.2f, Mth.PI + 0.2f, 16);
            }
            case TURNTABLE -> {
                m.circleY(0, 0, 0, 1.0f, 28);
                m.circleY(0, -0.18f, 0, 0.88f, 28);
                m.circleY(0, -0.18f, 0, 0.12f, 8);
                for (int side = -1; side <= 1; side += 2) {
                    m.line(-0.88f, -0.05f, side * 0.14f, 0.88f, -0.05f, side * 0.14f);
                }
                for (int i = -2; i <= 2; i++) {
                    m.line(i * 0.35f, -0.08f, -0.24f, i * 0.35f, -0.08f, 0.24f);
                }
                for (int i = 0; i < 3; i++) {
                    float a = Mth.PI * 0.35f + i * 0.55f;
                    float c = Mth.cos(a);
                    float s = Mth.sin(a);
                    for (int side = -1; side <= 1; side += 2) {
                        float ox = -s * side * 0.14f;
                        float oz = c * side * 0.14f;
                        m.line(c * 1.0f + ox, 0, s * 1.0f + oz, c * 1.35f + ox, 0, s * 1.35f + oz);
                    }
                }
            }
            case TROPHY -> {
                m.lathe(0, -1.0f, 0, new float[] {0.55f, 0.0f, 0.55f, 0.14f, 0.2f, 0.24f, 0.1f, 0.62f, 0.26f, 0.78f,
                        0.6f, 1.12f, 0.66f, 1.62f}, 16, 8);
                for (int side = -1; side <= 1; side += 2) {
                    m.arc(side * 0.66f, 0.38f, 0, 0.3f, side, 0, 0, 0, 1, 0, -Mth.HALF_PI * 1.1f, Mth.HALF_PI * 1.1f, 10);
                }
            }
            case DRESS_FORM -> m.lathe(0, -1.05f, 0, new float[] {0.5f, 0.0f, 0.06f, 0.1f, 0.06f, 0.62f, 0.44f, 0.72f,
                    0.36f, 1.05f, 0.5f, 1.4f, 0.42f, 1.72f, 0.13f, 1.82f, 0.1f, 2.0f, 0.0f, 2.04f}, 16, 8);
            case SUITCASE -> {
                m.box(-1.0f, -0.62f, -0.32f, 1.0f, 0.62f, 0.32f);
                m.path(false, -0.32f, 0.62f, 0, -0.28f, 0.92f, 0, 0.28f, 0.92f, 0, 0.32f, 0.62f, 0);
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * 0.55f;
                    m.path(true, x, -0.62f, -0.33f, x, 0.62f, -0.33f, x, 0.62f, 0.33f, x, -0.62f, 0.33f);
                }
                m.line(-1.0f, 0.0f, -0.33f, 1.0f, 0.0f, -0.33f);
            }
            case GEAR -> {
                int teeth = 9;
                float[] outline = new float[teeth * 8];
                for (int i = 0; i < teeth; i++) {
                    float a = Mth.TWO_PI * i / teeth;
                    float w = Mth.TWO_PI / teeth;
                    float[] angles = {a, a + w * 0.18f, a + w * 0.32f, a + w * 0.68f};
                    float[] radii = {0.72f, 1.0f, 1.0f, 0.72f};
                    for (int k = 0; k < 4; k++) {
                        outline[i * 8 + k * 2] = Mth.cos(angles[k] + w * 0.1f) * radii[k];
                        outline[i * 8 + k * 2 + 1] = Mth.sin(angles[k] + w * 0.1f) * radii[k];
                    }
                }
                m.prism(outline, -0.22f, 0.22f);
                m.circleZ(0, 0, -0.22f, 0.32f, 12);
                m.circleZ(0, 0, 0.22f, 0.32f, 12);
                for (int i = 0; i < 4; i++) {
                    float a = Mth.HALF_PI * i + 0.4f;
                    m.line(Mth.cos(a) * 0.32f, Mth.sin(a) * 0.32f, -0.22f, Mth.cos(a) * 0.32f, Mth.sin(a) * 0.32f, 0.22f);
                }
            }
            case STOPWATCH -> {
                m.cylinderZ(-0.2f, 0.2f, 0, -0.08f, 0.88f, 24, 8);
                m.circleZ(0, -0.08f, -0.22f, 0.72f, 24);
                for (int i = 0; i < 12; i++) {
                    float a = Mth.TWO_PI * i / 12.0f;
                    float in = i % 3 == 0 ? 0.56f : 0.64f;
                    m.line(Mth.cos(a) * in, -0.08f + Mth.sin(a) * in, -0.22f, Mth.cos(a) * 0.72f,
                            -0.08f + Mth.sin(a) * 0.72f, -0.22f);
                }
                m.line(0, -0.08f, -0.24f, 0.0f, 0.46f, -0.24f);
                m.line(0, -0.08f, -0.24f, 0.36f, 0.12f, -0.24f);
                m.box(-0.12f, 0.8f, -0.12f, 0.12f, 1.02f, 0.12f);
                m.box(-0.2f, 1.02f, -0.15f, 0.2f, 1.1f, 0.15f);
            }
            case CARDS -> {
                for (int i = -1; i <= 1; i++) {
                    float a = i * 0.32f;
                    float c = Mth.cos(a);
                    float s = Mth.sin(a);
                    float[] corners = {-0.55f, -0.8f, 0.55f, -0.8f, 0.55f, 0.8f, -0.55f, 0.8f};
                    float[] rot = new float[8];
                    for (int k = 0; k < 4; k++) {
                        float x = corners[k * 2];
                        float y = corners[k * 2 + 1] + 0.15f;
                        rot[k * 2] = x * c - y * s + i * 0.18f;
                        rot[k * 2 + 1] = x * s + y * c - 0.15f;
                    }
                    m.prism(rot, i * 0.14f - 0.02f, i * 0.14f + 0.02f);
                }
            }
            case MAGNIFIER -> {
                m.circleZ(-0.25f, 0.25f, -0.08f, 0.62f, 22);
                m.circleZ(-0.25f, 0.25f, 0.08f, 0.62f, 22);
                m.circleZ(-0.25f, 0.25f, 0.0f, 0.5f, 20);
                float hx = -0.25f + 0.62f * 0.707f;
                float hy = 0.25f - 0.62f * 0.707f;
                m.line(hx, hy, -0.06f, hx + 0.62f, hy - 0.62f, -0.06f);
                m.line(hx, hy, 0.06f, hx + 0.62f, hy - 0.62f, 0.06f);
                m.line(hx + 0.62f, hy - 0.62f, -0.06f, hx + 0.62f, hy - 0.62f, 0.06f);
            }
            case GIFT -> {
                m.box(-0.8f, -0.8f, -0.8f, 0.8f, 0.4f, 0.8f);
                m.box(-0.9f, 0.4f, -0.9f, 0.9f, 0.62f, 0.9f);
                m.line(0, -0.8f, -0.81f, 0, 0.62f, -0.81f);
                m.line(-0.81f, -0.8f, 0, -0.81f, 0.62f, 0);
                m.circle(-0.28f, 0.82f, 0, 0.26f, 1, 0, 0, 0, 1, 0.4f, 10);
                m.circle(0.28f, 0.82f, 0, 0.26f, 1, 0, 0, 0, 1, -0.4f, 10);
            }
            case ENVELOPE -> {
                m.box(-1.0f, -0.62f, -0.06f, 1.0f, 0.62f, 0.06f);
                m.path(false, -1.0f, 0.62f, -0.07f, 0.0f, -0.05f, -0.07f, 1.0f, 0.62f, -0.07f);
                m.line(-1.0f, -0.62f, -0.07f, -0.3f, 0.0f, -0.07f);
                m.line(1.0f, -0.62f, -0.07f, 0.3f, 0.0f, -0.07f);
            }
            case FEATHER -> {
                // 轻羽笔：斜向羽轴 + 流线双侧羽片，象征「简洁/轻量模式」
                m.path(false, -0.78f, -0.88f, 0.0f, -0.22f, -0.18f, 0.04f, 0.34f, 0.46f, 0.02f, 0.78f, 0.92f, 0.0f);
                m.path(true,
                        -0.42f, -0.44f, 0.0f,
                        -0.46f, 0.14f, 0.12f,
                        -0.06f, 0.66f, 0.10f,
                        0.78f, 0.92f, 0.0f,
                        0.52f, 0.16f, -0.10f,
                        0.08f, -0.34f, -0.12f);
                m.line(-0.26f, 0.24f, 0.10f, 0.12f, 0.22f, 0.02f);
                m.line(-0.04f, 0.52f, 0.08f, 0.36f, 0.48f, 0.01f);
                m.line(0.36f, -0.06f, -0.10f, -0.06f, -0.02f, 0.03f);
            }
            case TICKET -> {
                // 迷你车票：带左右撕票圆弧缺口与内框线，象征「商店卡片样式」
                float[] poly = {
                        -0.95f, -0.58f, 0.32f, -0.58f, 0.42f, -0.44f, 0.52f, -0.58f, 0.95f, -0.58f,
                        0.95f, 0.58f, 0.52f, 0.58f, 0.42f, 0.44f, 0.32f, 0.58f, -0.95f, 0.58f
                };
                m.prism(poly, -0.07f, 0.07f);
                m.line(0.42f, -0.36f, -0.08f, 0.42f, 0.36f, -0.08f);
                m.path(true, -0.78f, -0.40f, -0.08f, 0.22f, -0.40f, -0.08f,
                        0.22f, 0.40f, -0.08f, -0.78f, 0.40f, -0.08f);
            }
            default -> {
                // 水晶：拉长的八面体 + 腰线
                float h = 1.1f;
                float r = 0.62f;
                float[][] ring = {{r, 0}, {0, r}, {-r, 0}, {0, -r}};
                for (int i = 0; i < 4; i++) {
                    float[] a = ring[i];
                    float[] b = ring[(i + 1) % 4];
                    m.line(a[0], 0.15f, a[1], b[0], 0.15f, b[1]);
                    m.line(a[0], 0.15f, a[1], 0, h, 0);
                    m.line(a[0], 0.15f, a[1], 0, -h * 0.9f, 0);
                }
                m.circleY(0, 0.15f, 0, r * 0.72f, 12);
            }
        }
        return m;
    }
}
