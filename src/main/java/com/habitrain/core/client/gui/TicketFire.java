package com.habitrain.core.client.gui;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.habitrain.core.client.config.ClientVisualPreferences;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * 车票燃烧的 CPU 侧：燃烧场（与 {@code ticket_paper.fsh} 同一公式）以及沿火线飞起的火星、
 * 烧穿处飘起的纸灰与火光。
 *
 * <p>粒子在屏幕 GUI 坐标里运动；出生点取燃烧场中恰好处在火线上的票面位置，经
 * {@link PaperSheet} 当前网格换算到屏幕，因此纸面仍在变形时火星也贴着火线。</p>
 */
final class TicketFire {
    static final float FRONT_START = -0.05f;
    static final float FRONT_END = 1.45f;
    private static final int MAX_SPARKS = 320;
    private static final int MAX_ASH = 200;
    private static final int MAX_SMOKE = 40;
    private static final int MAX_LIGHTS = 8;

    private final float seed;
    private final RandomSource random = RandomSource.create();
    private final List<Mote> sparks = new ArrayList<>();
    private final List<Mote> ash = new ArrayList<>();
    private final List<Mote> smoke = new ArrayList<>();
    private final float[] lightX = new float[MAX_LIGHTS];
    private final float[] lightY = new float[MAX_LIGHTS];
    private final float[] scratchXs = new float[6];
    private final float[] scratchYs = new float[6];
    private int lights;

    TicketFire(float seed) {
        this.seed = seed;
    }

    // ==================== 燃烧场 ====================

    /** Burn 进度 → 燃烧前沿在燃烧场里的位置。 */
    static float front(float burn) {
        return Mth.lerp(burn, FRONT_START, FRONT_END);
    }

    /** 票面 (u, v)（0..1，v 向下）处的燃烧场值；小于前沿即已烧穿。 */
    float field(float u, float v, float aspect) {
        float qx = u * aspect;
        float qy = v;
        float d1x = qx - aspect * 0.18f;
        float d1y = (qy - 1.06f) * 0.72f;
        float d2x = qx - aspect * 0.90f;
        float d2y = (qy - 1.04f) * 0.72f;
        float r = Math.min(Mth.sqrt(d1x * d1x + d1y * d1y), Mth.sqrt(d2x * d2x + d2y * d2y) + 0.30f);
        return r + (fbm(qx * 3.0f + this.seed, qy * 3.0f + this.seed * 0.7f) - 0.5f) * 0.48f
                + (noise(qx * 12.0f + this.seed * 1.3f, qy * 12.0f + 4.0f) - 0.5f) * 0.085f
                + (Math.abs(noise(qx * 28.0f + this.seed * 2.1f, qy * 28.0f + 8.5f) - 0.5f) - 0.25f) * 0.045f;
    }

    private static float fract(float value) {
        return value - (float) Math.floor(value);
    }

    private static float hash12(float x, float y) {
        float p3x = fract(x * 0.1031f);
        float p3y = fract(y * 0.1031f);
        float p3z = fract(x * 0.1031f);
        float dot = p3x * (p3y + 33.33f) + p3y * (p3z + 33.33f) + p3z * (p3x + 33.33f);
        p3x += dot;
        p3y += dot;
        p3z += dot;
        return fract((p3x + p3y) * p3z);
    }

    private static float noise(float x, float y) {
        float ix = (float) Math.floor(x);
        float iy = (float) Math.floor(y);
        float fx = x - ix;
        float fy = y - iy;
        float ux = fx * fx * (3.0f - 2.0f * fx);
        float uy = fy * fy * (3.0f - 2.0f * fy);
        float a = hash12(ix, iy);
        float b = hash12(ix + 1.0f, iy);
        float c = hash12(ix, iy + 1.0f);
        float d = hash12(ix + 1.0f, iy + 1.0f);
        return Mth.lerp(uy, Mth.lerp(ux, a, b), Mth.lerp(ux, c, d));
    }

    private static float fbm(float x, float y) {
        float sum = 0.0f;
        float amp = 0.5f;
        for (int i = 0; i < 4; i++) {
            sum += amp * noise(x, y);
            x = x * 2.03f + 17.1f;
            y = y * 2.03f + 9.7f;
            amp *= 0.5f;
        }
        return sum / 0.9375f;
    }

    // ==================== 粒子 ====================

    /**
     * 推进粒子；spawning 时沿当前火线撒下新的火星与纸灰。
     *
     * @param scale 速度与尺寸的基准（车票高度 / 400）
     */
    void clear() {
        this.sparks.clear();
        this.ash.clear();
        this.smoke.clear();
        this.lights = 0;
    }

    int liveParticleCount() {
        return this.sparks.size() + this.ash.size() + this.smoke.size();
    }

    int activeLightCount() {
        return this.lights;
    }

    void update(float dt, float burn, boolean spawning, PaperSheet sheet, float aspect, float scale) {
        this.update(dt, burn, spawning, ClientVisualPreferences.isLowMotionEnabled(), sheet, aspect, scale);
    }

    void update(float dt, float burn, boolean spawning, boolean lowMotion, PaperSheet sheet, float aspect, float scale) {
        if (lowMotion) {
            this.clear();
            return;
        }
        for (Iterator<Mote> it = this.sparks.iterator(); it.hasNext(); ) {
            Mote m = it.next();
            m.age += dt;
            if (m.age >= m.life) {
                it.remove();
                continue;
            }
            m.vx += Mth.sin(m.age * 9.0f + m.phase) * 70.0f * scale * dt;
            m.vy -= 60.0f * scale * dt;
            m.vx *= 1.0f - 0.9f * dt;
            m.vy *= 1.0f - 0.5f * dt;
            m.x += m.vx * dt;
            m.y += m.vy * dt;
        }
        for (Iterator<Mote> it = this.ash.iterator(); it.hasNext(); ) {
            Mote m = it.next();
            m.age += dt;
            if (m.age >= m.life) {
                it.remove();
                continue;
            }
            m.vx += Mth.sin(m.age * 2.6f + m.phase) * 22.0f * scale * dt;
            m.vy -= 8.0f * scale * dt;
            m.vx *= 1.0f - 0.6f * dt;
            m.vy *= 1.0f - 0.4f * dt;
            m.x += m.vx * dt;
            m.y += m.vy * dt;
            m.angle += m.spin * dt;
        }
        for (Iterator<Mote> it = this.smoke.iterator(); it.hasNext(); ) {
            Mote m = it.next();
            m.age += dt;
            if (m.age >= m.life) {
                it.remove();
                continue;
            }
            m.vx += Mth.sin(m.age * 1.7f + m.phase) * 10.0f * scale * dt;
            m.vy *= 1.0f - 0.3f * dt;
            m.x += m.vx * dt;
            m.y += m.vy * dt;
        }
        this.lights = 0;
        if (!spawning || burn <= 0.0f || burn >= 1.0f) {
            return;
        }
        float front = front(burn);
        int tries = Math.min(500, Math.round(dt * 2100.0f));
        for (int n = 0; n < tries; n++) {
            float u = this.random.nextFloat();
            float v = this.random.nextFloat();
            float d = this.field(u, v, aspect) - front;
            if (d >= 0.0f && d < 0.02f) {
                float x = sheet.projectX(u, v);
                float y = sheet.projectY(u, v);
                if (this.lights < MAX_LIGHTS && this.random.nextFloat() < 0.3f) {
                    this.lightX[this.lights] = x;
                    this.lightY[this.lights] = y;
                    this.lights++;
                }
                if (this.sparks.size() < MAX_SPARKS && this.random.nextFloat() < 0.7f) {
                    this.sparks.add(this.spark(x, y, scale));
                }
                if (this.smoke.size() < MAX_SMOKE && this.random.nextFloat() < 0.04f) {
                    this.smoke.add(this.puff(x, y, scale));
                }
            } else if (d < 0.0f && d > -0.04f && this.ash.size() < MAX_ASH && this.random.nextFloat() < 0.25f) {
                this.ash.add(this.flake(sheet.projectX(u, v), sheet.projectY(u, v), scale));
            }
        }
    }

    private Mote puff(float x, float y, float scale) {
        Mote m = new Mote();
        m.x = x;
        m.y = y;
        m.vx = (this.random.nextFloat() - 0.5f) * 10.0f * scale;
        m.vy = -(14.0f + this.random.nextFloat() * 18.0f) * scale;
        m.life = 1.6f + this.random.nextFloat() * 1.0f;
        m.size = (9.0f + this.random.nextFloat() * 9.0f) * scale;
        m.phase = this.random.nextFloat() * Mth.TWO_PI;
        return m;
    }

    private Mote spark(float x, float y, float scale) {
        Mote m = new Mote();
        m.x = x;
        m.y = y;
        m.vx = (this.random.nextFloat() - 0.5f) * 40.0f * scale;
        m.vy = -(25.0f + this.random.nextFloat() * 75.0f) * scale;
        m.life = 0.45f + this.random.nextFloat() * 0.8f;
        m.size = (0.6f + this.random.nextFloat() * 1.0f) * Math.max(1.0f, scale);
        m.phase = this.random.nextFloat() * Mth.TWO_PI;
        return m;
    }

    private Mote flake(float x, float y, float scale) {
        Mote m = new Mote();
        m.x = x;
        m.y = y;
        m.vx = (this.random.nextFloat() - 0.5f) * 22.0f * scale;
        m.vy = -(10.0f + this.random.nextFloat() * 28.0f) * scale;
        m.life = 1.25f + this.random.nextFloat() * 1.15f;
        m.size = (1.05f + this.random.nextFloat() * 2.10f) * Math.max(0.85f, scale);
        m.phase = this.random.nextFloat() * Mth.TWO_PI;
        m.angle = this.random.nextFloat() * Mth.TWO_PI;
        m.spin = (this.random.nextFloat() - 0.5f) * 5.2f;
        m.tumble = 1.6f + this.random.nextFloat() * 2.8f;
        m.ember = this.random.nextFloat() < 0.55f;
        for (int i = 0; i < 4; i++) {
            m.corner[i] = 0.72f + this.random.nextFloat() * 0.42f;
        }
        return m;
    }

    void render(GuiGraphics g, float intensity, float fade) {
        this.render(g, intensity, fade, 1.0f);
    }

    /**
     * 烟（3 椭圆轻薄交叠）→ 火光（深琥珀小半径收敛叠加）→ 微卷炭灰细片 → 余烬与带暖晕拖尾火星。
     *
     * @param intensity 火光强度
     * @param fade      整体不透明度（退场末尾让残余粒子淡出）
     * @param cover     当前背景暗幕覆盖度（随背景变亮自动收敛加法火光，杜绝白天浅蓝天空水蜜桃粉光团）
     */
    void render(GuiGraphics g, float intensity, float fade, float cover) {
        if (ClientVisualPreferences.isLowMotionEnabled()) {
            this.clear();
            return;
        }
        if (fade <= 0.01f || (this.liveParticleCount() == 0 && this.lights <= 0)) {
            return;
        }
        if (!this.smoke.isEmpty()) {
            GuiGeo haze = GuiGeo.begin(g);
            for (Mote m : this.smoke) {
                float t = m.age / m.life;
                float r = m.size * (0.95f + 2.15f * t);
                float alpha = Mth.sin(Math.min(1.0f, t * 3.5f) * Mth.HALF_PI)
                        * (1.0f - t) * (1.0f - 0.35f * t) * 0.115f * fade;
                int alphaByte = Math.round(255.0f * alpha);
                if (alphaByte <= 1) {
                    continue;
                }
                for (int lobe = 0; lobe < 3; lobe++) {
                    float ang = m.phase + m.age * (0.42f + 0.14f * lobe) + lobe * (Mth.TWO_PI / 3.0f);
                    float off = r * (0.24f + 0.11f * lobe);
                    float lx = m.x + Mth.cos(ang) * off;
                    float ly = m.y + Mth.sin(ang) * off * 0.72f;
                    float rx = r * (1.08f - 0.10f * lobe);
                    float ry = r * (0.68f + 0.09f * lobe);
                    haze.softGlow(lx, ly, rx, ry, lobe == 0 ? 0xFF282320 : 0xFF3C3630, alphaByte);
                }
            }
            haze.end();
        }
        if (this.lights > 0 && intensity > 0.01f) {
            float coverScale = 0.45f + 0.55f * Mth.clamp(cover, 0.0f, 1.0f);
            int lightAlpha = Math.round(17.0f * intensity * fade * coverScale);
            if (lightAlpha > 0) {
                GuiGeo light = GuiGeo.glow(g);
                for (int i = 0; i < this.lights; i++) {
                    float r = 18.0f + TicketArt.hash(i * 31 + this.sparks.size()) * 16.0f;
                    light.softGlow(this.lightX[i], this.lightY[i], r, r * 0.78f, 0xFFE9A147, lightAlpha);
                }
                light.end();
            }
        }
        if (!this.ash.isEmpty()) {
            GuiGeo dark = GuiGeo.begin(g);
            for (Mote m : this.ash) {
                float t = m.age / m.life;
                float alpha = (float) Math.pow(1.0f - t, 1.25f) * 0.72f * Math.min(1.0f, m.age * 10.0f) * fade;
                int color = t < 0.35f
                        ? GuiGeo.lerpColor(0xFF3E2214, 0xFF2F2A26, t / 0.35f)
                        : GuiGeo.lerpColor(0xFF2F2A26, 0xFF665E57, (t - 0.35f) / 0.65f);
                this.flakeStrip(dark, m, 1.0f, RailArt.a(color, alpha));
            }
            dark.end();
        }
        if (this.sparks.isEmpty() && this.ash.isEmpty()) {
            return;
        }
        GuiGeo glow = GuiGeo.glow(g);
        for (Mote m : this.ash) {
            float t = m.age / m.life;
            if (m.ember && t < 0.42f) {
                float heat = 1.0f - t / 0.42f;
                this.flakeStrip(glow, m, 0.58f, RailArt.a(0xFFE69439, 0.68f * heat * fade));
            }
        }
        for (Mote m : this.sparks) {
            float t = m.age / m.life;
            int color = t < 0.25f
                    ? GuiGeo.lerpColor(0xFFFFF0B8, 0xFFFFBE65, t / 0.25f)
                    : GuiGeo.lerpColor(0xFFFFBE65, 0xFFD16F28, (t - 0.25f) / 0.75f);
            float alpha = (float) Math.pow(1.0f - t, 1.25f) * fade;
            int head = RailArt.a(color, alpha);
            int mid = RailArt.a(0xFFE38C32, alpha * 0.52f);
            float tailX = m.x - m.vx * 0.075f;
            float tailY = m.y - m.vy * 0.075f;
            glow.softGlow(m.x - m.vx * 0.014f, m.y - m.vy * 0.014f,
                    m.size * 2.8f, m.size * 2.8f, 0xFFE38C32, Math.round(88.0f * alpha));
            glow.line(m.x, m.y, (m.x + tailX) * 0.5f, (m.y + tailY) * 0.5f, m.size * 1.02f, head, mid);
            glow.line((m.x + tailX) * 0.5f, (m.y + tailY) * 0.5f, tailX, tailY, m.size * 0.72f, mid, RailArt.a(color, 0));
            glow.diamond(m.x, m.y, m.size * 0.88f, m.size * 0.88f, head);
        }
        glow.end();
    }

    /** 细长微卷的不规则两段炭灰细片，彻底消除生硬的黑色几何大三角。 */
    private void flakeStrip(GuiGeo geo, Mote m, float size, int color) {
        if (((color >>> 24) & 0xFF) <= 1) {
            return;
        }
        float tumbleCos = Mth.cos(m.age * m.tumble + m.phase);
        float flip = 0.28f + 0.72f * Math.abs(tumbleCos);
        float curl = m.size * size * 0.26f * tumbleCos;
        float halfLen = m.size * size * 1.38f;
        float w0 = m.size * size * 0.22f * m.corner[0] * flip;
        float wMid = m.size * size * 0.36f * m.corner[1] * flip;
        float w1 = m.size * size * 0.18f * m.corner[2] * flip;
        float skew = (m.corner[3] - 0.9f) * halfLen * 0.35f;

        float cos = Mth.cos(m.angle);
        float sin = Mth.sin(m.angle);
        float[] xs = this.scratchXs;
        float[] ys = this.scratchYs;
        // 6 顶点分两段弯曲细片：左端(-halfLen, curl*0.6) -> 中腰(skew, -curl) -> 右端(+halfLen, curl*0.8)
        putRot(xs, ys, 0, m.x, m.y, -halfLen, curl * 0.6f - w0, cos, sin);
        putRot(xs, ys, 1, m.x, m.y, -halfLen, curl * 0.6f + w0, cos, sin);
        putRot(xs, ys, 2, m.x, m.y, skew, -curl - wMid, cos, sin);
        putRot(xs, ys, 3, m.x, m.y, skew, -curl + wMid, cos, sin);
        putRot(xs, ys, 4, m.x, m.y, halfLen, curl * 0.8f - w1, cos, sin);
        putRot(xs, ys, 5, m.x, m.y, halfLen, curl * 0.8f + w1, cos, sin);

        int tipColor = TicketArt.fade(color, 0.78f);
        geo.quad(xs[0], ys[0], tipColor, xs[1], ys[1], tipColor, xs[3], ys[3], color, xs[2], ys[2], color);
        geo.quad(xs[2], ys[2], color, xs[3], ys[3], color, xs[5], ys[5], tipColor, xs[4], ys[4], tipColor);
    }

    private static void putRot(float[] xs, float[] ys, int idx, float ox, float oy,
                               float lx, float ly, float cos, float sin) {
        xs[idx] = ox + lx * cos - ly * sin;
        ys[idx] = oy + lx * sin + ly * cos;
    }

    private static final class Mote {
        float x;
        float y;
        float vx;
        float vy;
        float age;
        float life;
        float size;
        float phase;
        float angle;
        float spin;
        float tumble;
        boolean ember;
        final float[] corner = new float[4];
    }
}
