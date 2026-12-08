package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Locale;

/**
 * 「午夜卧铺 · 列车长机密乘务卷宗」叙事内实物（Diegetic Artifact）绘制原语库。
 *
 * <p>贯通 {@link RailArt}（午夜蓝皮革与拉丝黄铜）、{@link TicketArt}（防伪雕纹打孔车票）与
 * {@link StampArt}（齿孔邮票与朱红油墨邮戳）三大母体资产，彻底根除冷青霓虹描边、无噪点亚克力渐变与六层套娃胶囊。</p>
 */
@Environment(EnvType.CLIENT)
final class DecoArt {

    // ==================== 1. 母体设计令牌：午夜皮革 · 东方黄铜 · 象牙票纸 · 深棕油墨 ====================

    // 午夜蓝摩洛哥皮革台账
    static final int VOID_0 = 0xFF070C18;
    static final int VOID_1 = 0xFF0B1326;
    static final int SLATE_0 = 0xFF0E1830;
    static final int SLATE_1 = 0xFF13213D;
    static final int SLATE_2 = 0xFF182A4B;
    static final int SLATE_3 = 0xFF20355C;
    static final int SLATE_4 = 0xFF2B4473;

    static final int LEDGER_LIT = 0xFF1B2F52;
    static final int LEDGER_BASE = 0xFF111E38;
    static final int LEDGER_DEEP = 0xFF0A1223;
    static final int LEDGER_POCKET = 0xFF152646;
    static final int LEDGER_GROOVE = 0xFF060B16;
    static final int LEDGER_STITCH = 0xFF8C7344;

    // 古董拉丝黄铜（Orient Brass）
    static final int BRASS_HI = 0xFFF5DC9B;
    static final int BRASS_BRIGHT = 0xFFD8AF60;
    static final int BRASS_MID = 0xFFB58C43;
    static final int BRASS_DARK = 0xFF755726;
    static final int BRASS_SHADOW = 0xFF3E2C10;

    // 兼容旧常量引用的暖铜/火漆语义映射（彻底剔除 0xFF4BE3F5 霓虹青与 0xFFE2F2FF 白顶光）
    static final int EDGE_SUBTLE = 0xFF4A3B22;
    static final int EDGE_CRISP = 0xFF8C6E3B;
    static final int EDGE_BRIGHT = 0xFFD0A658;
    static final int SPECULAR = 0xFFF4D894;

    static final int CYAN = 0xFFD0A658;       // 主强调色迁回拉丝黄铜
    static final int CYAN_SOFT = 0xFFE6C98A;  // 暖香槟铜
    static final int VIOLET = 0xFF7D4378;     // 拜占庭紫火漆
    static final int EMERALD = 0xFF2E7D5B;    // 松石墨绿火漆
    static final int CORAL = 0xFFB83228;      // 朱红印泥
    static final int CORAL_DEEP = 0xFF4A151B; // 勃艮第暗红
    static final int AMBER = 0xFFC68B34;      // 赭石金

    // 皮革深底上的香槟金白文字
    static final int INK_BRIGHT = 0xFFF4EAD2;
    static final int INK_SOFT = 0xFFD4C5A3;
    static final int INK_MUTED = 0xFF96876B;
    static final int INK_FAINT = 0xFF635845;

    // 象牙微黄档案纸（0xFFF4EAD2）与深棕印刷油墨（0xFF2A2114）—— 零散光高耐看度阅读体系
    static final int PAPER_TOP = 0xFFF8F0DD;
    static final int PAPER_CREAM = 0xFFF4EAD2;
    static final int PAPER_BOT = 0xFFEBDEC0;
    static final int PAPER_BACK_1 = 0xFFDFCCA7;
    static final int PAPER_BACK_2 = 0xFFC8B38B;
    static final int PAPER_CARD_TOP = 0xFFFAF3E4;
    static final int PAPER_CARD_BOT = 0xFFEDE0C2;
    static final int PAPER_TINT = 0xFFEADBC0;

    static final int PAPER_INK_TITLE = 0xFF20170D;
    static final int PAPER_INK_BODY = 0xFF2A2114;
    static final int PAPER_INK_SEPIA = 0xFF5C482C;
    static final int PAPER_INK_MUTED = 0xFF7E6745;
    static final int PAPER_INK_FAINT = 0xFFA38B64;
    static final int PAPER_RULE = 0xFF8A6B3A;
    static final int PAPER_RULE_SOFT = 0x668A6B3A;

    // 普尔曼勃艮第红车票与头等金票
    static final int BURGUNDY_TOP = 0xFF7C2738;
    static final int BURGUNDY_BOT = 0xFF561825;
    static final int BURGUNDY_TRIM = 0xFFDAB268;
    static final int BURGUNDY_INK = 0xFFF8ECDC;
    static final int BURGUNDY_SUB = 0xFFDDB6BC;

    static final int GOLD_TICKET_TOP = 0xFFFFF8E5;
    static final int GOLD_TICKET_BOT = 0xFFF1D795;
    static final int GOLD_TICKET_TRIM = 0xFFC29038;

    // 邮戳与特种钢印油墨
    static final int POSTMARK_RED = 0xFFB83228;
    static final int STAMP_STEEL = 0xFF254970;

    /** 内置高精度矢量字体（Oswald / Bebas），用于序列号、车厢编号与邮戳抬头。 */
    static final ResourceLocation FONT_OSWALD =
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "replay_ui");
    static final ResourceLocation FONT_BEBAS =
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "replay_big");

    private static final int MIN_TEXT_ALPHA = 6;

    /** 局内左上角阵营标识贴图原生尺寸（14x17）。 */
    static final float FACTION_NATIVE_W = 14.0f;
    static final float FACTION_NATIVE_H = 17.0f;

    /** 底部联排撕票式补给存根数据。 */
    record CouponStub(ItemStack stack, String code, Component label, boolean richStyledLabel, @Nullable Object jumpTarget) {
    }

    private DecoArt() {
    }

    // ==================== 2. 颜色、缓动与纯函数几何契约 ====================

    static int a(int color, float alpha) {
        return TransitionFx.withAlpha(color, Math.round(255.0f * Mth.clamp(alpha, 0.0f, 1.0f)));
    }

    static int mix(int from, int to, float t) {
        return TransitionFx.mixRgb(from, to, t);
    }

    static float clamp01(float v) {
        return Mth.clamp(v, 0.0f, 1.0f);
    }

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

    static float bump(float t) {
        return Mth.sin(clamp01(t) * Mth.PI);
    }

    static float approach(float current, float target, float dt, float rate) {
        float k = 1.0f - (float) Math.exp(-rate * Math.max(0.0f, dt));
        float next = current + (target - current) * k;
        return Math.abs(target - next) < 0.01f ? target : next;
    }

    static float hash(int n) {
        int h = n;
        h = (h ^ 61) ^ (h >>> 16);
        h *= 9;
        h ^= h >>> 4;
        h *= 0x27d4eb2d;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / 16777216.0f;
    }

    /** 保持纯函数多边形几何契约供单元测试校验。 */
    static float[] bevelPolygon(float x, float y, float w, float h, float cutTL, float cutBR) {
        float maxCut = Math.max(0.0f, Math.min(w, h) * 0.45f);
        float tl = Mth.clamp(cutTL, 0.0f, maxCut);
        float br = Mth.clamp(cutBR, 0.0f, maxCut);
        float x1 = x + w;
        float y1 = y + h;
        return new float[]{
                x + tl, y,
                x1, y,
                x1, y1 - br,
                x1 - br, y1,
                x, y1,
                x, y + tl
        };
    }

    static float[] pillPolygon(float x, float y, float w, float h, float cut) {
        return RailArt.chamfer(x, y, w, h, cut);
    }

    static float[] hexPolygon(float cx, float cy, float rx, float ry) {
        float shoulderY = ry * 0.54f;
        return new float[]{
                cx, cy - ry,
                cx + rx, cy - shoulderY,
                cx + rx, cy + shoulderY,
                cx, cy + ry,
                cx - rx, cy + shoulderY,
                cx - rx, cy - shoulderY
        };
    }

    static float perimeter(float[] xy) {
        int n = xy.length / 2;
        float total = 0.0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float dx = xy[j * 2] - xy[i * 2];
            float dy = xy[j * 2 + 1] - xy[i * 2 + 1];
            total += Mth.sqrt(dx * dx + dy * dy);
        }
        return total;
    }

    static Component oswald(String text) {
        return Component.literal(text == null ? "" : text).withStyle(Style.EMPTY.withFont(FONT_OSWALD));
    }

    static Component bebas(String text) {
        return Component.literal(text == null ? "" : text).withStyle(Style.EMPTY.withFont(FONT_BEBAS));
    }

    /**
     * 在象牙浅色票纸上排印「深墨数字 + 原色璀璨像素金币（\uE781）」：
     * 通过为金币位图字形单独绑定 {@code 0xFFFFFF} 样式并以纯白顶点通道绘制，避免深棕文字颜色将金币染黑。
     */
    static Component priceWithGoldCoin(int price, int numberRgb) {
        MutableComponent out = Component.empty();
        out.append(Component.literal(String.valueOf(price))
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(numberRgb & 0x00FFFFFF)).withBold(true)));
        out.append(Component.literal(" \uE781")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xFFFFFF))));
        return out;
    }

    // ==================== 3. 第一层：午夜蓝摩洛哥皮革双开台账 + 书脊缝线 + 黄铜包角 ====================

    /**
     * 绘制摊开在胡桃木桌上的午夜蓝皮革卷宗夹（Midnight Leather Ledger）：
     * 含桌面立体投影、哑光皮革荔枝纹颗粒、四周压槽鞍形缝线、中缝立体书脊折痕与四枚古董拉丝黄铜包角。
     */
    static void drawOpenLedger(GuiGraphics g, float x, float y, float w, float h,
                               float spineX, float alpha, boolean lightweight) {
        if (w <= 4.0f || h <= 4.0f || alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);

        // 1) 皮革封套投在胡桃木桌面上的多层柔和厚度阴影
        for (int i = 4; i >= 1; i--) {
            float sp = i * 2.4f;
            float[] sh = RailArt.chamfer(x - sp * 0.35f + 2.5f, y - sp * 0.25f + 4.0f,
                    w + sp * 0.85f, h + sp * 0.80f, 4.0f + sp * 0.4f);
            geo.convexV(sh, y, y + h + sp, a(0xFF000000, 0.17f * alpha), a(0xFF000000, 0.26f * alpha));
        }

        // 2) 皮革封底硬板厚度边与主皮面（左上方受台灯暖光微微提亮，无任何塑料顶白高光线）
        float[] outer = RailArt.chamfer(x, y, w, h, 4.0f);
        geo.convexV(outer, y, y + h, a(LEDGER_LIT, alpha), a(LEDGER_DEEP, alpha));
        float[] face = RailArt.chamfer(x + 1.4f, y + 1.4f, w - 2.8f, h - 3.0f, 3.2f);
        geo.convexV(face, y, y + h, a(LEDGER_BASE, alpha), a(LEDGER_DEEP, alpha));
        geo.outline(outer, 1.0f, a(0xFF050912, 0.95f * alpha));

        if (!lightweight) {
            geo.quad(x + 2.0f, y + 2.0f, a(0xFF283F66, 0.44f * alpha),
                    x + 2.0f, y + h * 0.52f, a(0xFF162542, 0.0f),
                    x + w * 0.42f, y + h * 0.52f, a(0xFF162542, 0.0f),
                    x + w * 0.42f, y + 2.0f, a(0xFF1E3154, 0.14f * alpha));

            // 细微哑光荔枝纹微颗粒（仅 1px 软颗粒，杜绝横向条纹噪点）
            int pebbles = 110;
            for (int i = 0; i < pebbles; i++) {
                float px = x + 6.0f + hash(i * 17 + 3) * (w - 12.0f);
                float py = y + 6.0f + hash(i * 31 + 9) * (h - 12.0f);
                int pCol = (i & 1) == 0 ? a(0xFF243A63, 0.14f * alpha) : a(0xFF060B17, 0.20f * alpha);
                geo.rect(px, py, px + 0.9f, py + 0.9f, pCol);
            }
        }

        // 3) 四周压痕皮槽与鞍形缝线（Saddle Stitching）
        float stIn = 4.5f;
        geo.rectOutline(x + stIn, y + stIn, x + w - stIn, y + h - stIn, 1.1f, a(LEDGER_GROOVE, 0.85f * alpha));
        drawStitchLine(geo, x + stIn + 7.0f, y + stIn, x + w - stIn - 7.0f, y + stIn, alpha);
        drawStitchLine(geo, x + stIn + 7.0f, y + h - stIn, x + w - stIn - 7.0f, y + h - stIn, alpha);
        drawStitchLine(geo, x + stIn, y + stIn + 7.0f, x + stIn, y + h - stIn - 7.0f, alpha);
        drawStitchLine(geo, x + w - stIn, y + stIn + 7.0f, x + w - stIn, y + h - stIn - 7.0f, alpha);

        // 4) 中央对开立体书脊中缝（连接左侧车票名录页与右侧档案夹板页）
        if (spineX > x + 40.0f && spineX < x + w - 40.0f) {
            float gw = 10.5f;
            float gx0 = spineX - gw * 0.5f;
            float gx1 = spineX + gw * 0.5f;
            geo.rectH(gx0 - 5.0f, y + 1.5f, gx0, y + h - 1.5f, a(0xFF000000, 0.0f), a(0xFF040812, 0.60f * alpha));
            geo.rectH(gx0, y + 1.5f, spineX, y + h - 1.5f, a(0xFF060B17, 0.90f * alpha), a(0xFF21365E, 0.78f * alpha));
            geo.rectH(spineX, y + 1.5f, gx1, y + h - 1.5f, a(0xFF21365E, 0.78f * alpha), a(0xFF060B17, 0.90f * alpha));
            geo.rectH(gx1, y + 1.5f, gx1 + 5.0f, y + h - 1.5f, a(0xFF040812, 0.60f * alpha), a(0xFF000000, 0.0f));
            geo.line(spineX, y + 2.0f, spineX, y + h - 2.0f, 0.9f, a(0xFF04070F, 0.95f * alpha));
            drawStitchLine(geo, gx0 + 1.4f, y + 6.0f, gx0 + 1.4f, y + h - 6.0f, alpha * 0.85f);
            drawStitchLine(geo, gx1 - 1.4f, y + 6.0f, gx1 - 1.4f, y + h - 6.0f, alpha * 0.85f);
        }

        // 5) 四角古董拉丝黄铜 L 型金属包角 + 铆钉（复刻概念图四角黄铜包角）
        float cornerArm = 18.0f;
        float cornerThick = 4.6f;
        drawBrassCornerMount(geo, x, y, 1.0f, 1.0f, cornerArm, cornerThick, alpha);
        drawBrassCornerMount(geo, x + w, y, -1.0f, 1.0f, cornerArm, cornerThick, alpha);
        drawBrassCornerMount(geo, x, y + h, 1.0f, -1.0f, cornerArm, cornerThick, alpha);
        drawBrassCornerMount(geo, x + w, y + h, -1.0f, -1.0f, cornerArm, cornerThick, alpha);

        geo.end();
    }

    private static void drawStitchLine(GuiGeo geo, float x0, float y0, float x1, float y1, float alpha) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 4.0f) return;
        float ux = dx / len;
        float uy = dy / len;
        int stitchCol = a(LEDGER_STITCH, 0.70f * alpha);
        for (float d = 0.0f; d + 2.3f <= len; d += 4.2f) {
            geo.line(x0 + ux * d, y0 + uy * d, x0 + ux * (d + 2.3f), y0 + uy * (d + 2.3f), 0.75f, stitchCol);
        }
    }

    private static void drawBrassCornerMount(GuiGeo geo, float cx, float cy, float sx, float sy,
                                             float arm, float thick, float alpha) {
        int hi = a(BRASS_HI, alpha);
        int mid = a(BRASS_BRIGHT, alpha);
        int dark = a(BRASS_DARK, alpha);
        int rim = a(BRASS_SHADOW, 0.94f * alpha);

        float xA = Math.min(cx, cx + sx * arm);
        float xB = Math.max(cx, cx + sx * arm);
        float yH0 = Math.min(cy, cy + sy * thick);
        float yH1 = Math.max(cy, cy + sy * thick);

        float xV0 = Math.min(cx, cx + sx * thick);
        float xV1 = Math.max(cx, cx + sx * thick);
        float yA = Math.min(cy, cy + sy * arm);
        float yB = Math.max(cy, cy + sy * arm);

        geo.rect(xA + 0.8f, yH0 + 1.0f, xB + 0.8f, yH1 + 1.0f, a(0xFF000000, 0.38f * alpha));
        geo.rect(xV0 + 0.8f, yA + 1.0f, xV1 + 0.8f, yB + 1.0f, a(0xFF000000, 0.38f * alpha));

        geo.rectV(xA, yH0, xB, yH1, sx + sy > 0 ? hi : mid, dark);
        geo.rectH(xV0, yA, xV1, yB, sx > 0 ? hi : mid, dark);
        geo.rectOutline(xA, yH0, xB, yH1, 0.7f, rim);
        geo.rectOutline(xV0, yA, xV1, yB, 0.7f, rim);

        float r1x = cx + sx * (arm - 3.6f);
        float r1y = cy + sy * (thick * 0.5f);
        float r2x = cx + sx * (thick * 0.5f);
        float r2y = cy + sy * (arm - 3.6f);
        geo.disc(r1x, r1y, 1.2f, rim);
        geo.disc(r1x - 0.2f, r1y - 0.2f, 0.8f, hi);
        geo.disc(r2x, r2y, 1.2f, rim);
        geo.disc(r2x - 0.2f, r2y - 0.2f, 0.8f, hi);
    }

    // ==================== 4. Art Deco 几何回纹角花（皮革插袋与象牙档案纸共用） ====================

    /**
     * 绘制概念图标志性的 Art Deco 阶梯几何回纹迷宫角饰（{@code sx, sy} 为 {@code ±1} 控制四角朝向）。
     */
    static void drawArtDecoCornerFret(GuiGeo geo, float cx, float cy, float sx, float sy,
                                      float size, float thickness, int color) {
        float s1 = size;
        float s2 = size * 0.64f;
        float s3 = size * 0.35f;
        // 外直角长臂
        geo.line(cx, cy, cx + sx * s1, cy, thickness, color);
        geo.line(cx, cy, cx, cy + sy * s1, thickness, color);
        // 内阶梯回纹迷宫框
        geo.line(cx + sx * s3, cy + sy * s3, cx + sx * s2, cy + sy * s3, thickness * 0.9f, color);
        geo.line(cx + sx * s3, cy + sy * s3, cx + sx * s3, cy + sy * s2, thickness * 0.9f, color);
        geo.line(cx + sx * s2, cy, cx + sx * s2, cy + sy * s2, thickness * 0.85f, color);
        geo.line(cx, cy + sy * s2, cx + sx * s2, cy + sy * s2, thickness * 0.85f, color);
        // 外阶梯短翼
        geo.line(cx + sx * s1, cy, cx + sx * s1, cy + sy * s3, thickness * 0.85f, color);
        geo.line(cx, cy + sy * s1, cx + sx * s3, cy + sy * s1, thickness * 0.85f, color);
    }

    // ==================== 5. 左栏：皮革竖向插袋 + 烫金回纹 + 探出式古董黄铜书签夹 ====================

    /**
     * 左栏皮革压边护封插袋（配上下 Art Deco 烫金回纹角花与右缘中央三阶梯黄铜菱形搭扣，精准复刻概念图左栏皮革护封）。
     */
    static void drawLeatherSpinePocket(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        if (w <= 4.0f || h <= 4.0f || alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);

        // 右侧投向中栏车票舱的皮革层叠阴影
        geo.rectH(x + w, y + 1.0f, x + w + 6.5f, y + h - 1.0f,
                a(0xFF02040A, 0.62f * alpha), a(0xFF02040A, 0.0f));

        // 皮革插袋本体
        geo.rectH(x, y, x + w, y + h, a(0xFF1A2D50, alpha), a(0xFF101D36, alpha));
        geo.rectOutline(x, y, x + w, y + h, 0.95f, a(0xFF070D1B, 0.96f * alpha));
        drawStitchLine(geo, x + 3.0f, y + 4.0f, x + 3.0f, y + h - 4.0f, alpha * 0.88f);
        drawStitchLine(geo, x + w - 3.0f, y + 4.0f, x + w - 3.0f, y + h - 4.0f, alpha * 0.88f);

        // 烫金内框细线与上下四角 Art Deco 希腊回纹角花
        float in = 5.5f;
        int gold = a(BRASS_HI, 0.90f * alpha);
        int goldMid = a(BRASS_BRIGHT, 0.72f * alpha);
        geo.line(x + in, y + in, x + w - in, y + in, 0.85f, gold);
        geo.line(x + in, y + h - in, x + w - in, y + h - in, 0.85f, gold);
        geo.line(x + in, y + in, x + in, y + h - in, 0.65f, goldMid);
        geo.line(x + w - in, y + in, x + w - in, y + h - in, 0.65f, goldMid);

        float fret = Math.min(15.0f, w * 0.15f);
        drawArtDecoCornerFret(geo, x + in, y + in, 1.0f, 1.0f, fret, 0.9f, gold);
        drawArtDecoCornerFret(geo, x + w - in, y + in, -1.0f, 1.0f, fret, 0.9f, gold);
        drawArtDecoCornerFret(geo, x + in, y + h - in, 1.0f, -1.0f, fret, 0.9f, gold);
        drawArtDecoCornerFret(geo, x + w - in, y + h - in, -1.0f, -1.0f, fret, 0.9f, gold);

        // 右缘中央三阶梯 Art Deco 镂空黄铜三角菱形扣（1:1 复刻概念图左栏皮革带右侧阶梯黄铜搭扣）
        float claspY = y + h * 0.52f;
        float claspX = x + w - 0.8f;
        float cw = 10.5f;
        float ch = 20.0f;
        geo.tri(claspX + 0.8f, claspY - ch + 1.2f, a(0xFF000000, 0.42f * alpha),
                claspX + 0.8f, claspY + ch + 1.2f, a(0xFF000000, 0.42f * alpha),
                claspX + cw + 1.0f, claspY + 1.2f, a(0xFF000000, 0.42f * alpha));
        geo.tri(claspX, claspY - ch, a(BRASS_MID, alpha),
                claspX, claspY + ch, a(BRASS_DARK, alpha),
                claspX + cw, claspY, a(BRASS_HI, alpha));
        geo.line(claspX, claspY - ch, claspX + cw, claspY, 1.0f, a(BRASS_HI, alpha));
        geo.line(claspX + cw, claspY, claspX, claspY + ch, 1.0f, a(BRASS_SHADOW, alpha));
        // 内部两层 Art Deco 阶梯几何镂空纹
        geo.line(claspX, claspY - ch * 0.68f, claspX + cw * 0.68f, claspY, 0.85f, a(LEDGER_BASE, 0.92f * alpha));
        geo.line(claspX + cw * 0.68f, claspY, claspX, claspY + ch * 0.68f, 0.85f, a(LEDGER_BASE, 0.92f * alpha));
        geo.line(claspX, claspY - ch * 0.38f, claspX + cw * 0.38f, claspY, 0.8f, a(BRASS_HI, 0.92f * alpha));
        geo.line(claspX + cw * 0.38f, claspY, claspX, claspY + ch * 0.38f, 0.8f, a(BRASS_HI, 0.92f * alpha));
        geo.diamond(claspX + 2.2f, claspY, 1.8f, 2.8f, a(LEDGER_BASE, alpha));

        geo.end();
    }

    /**
     * 左栏阵营黄铜书签夹（复刻概念图左侧一排探出皮套边缘的燕尾/回纹/八角雕花黄铜索引书签，
     * 并在选中行额外探出午夜蓝罗纹燕尾丝带与竖向双铆钉拉丝黄铜压扣！）。
     */
    static void drawBrassBookmarkRow(GuiGeo geo, float rowX, float rowY, float rowW, float rowH,
                                     int index, boolean active, float hover, int waxColor, float alpha) {
        if (alpha <= 0.01f || rowW <= 8.0f || rowH <= 6.0f) return;

        float tabW = Math.min(25.0f, rowW * 0.24f);
        float tx0 = rowX;
        float tx1 = rowX + tabW;
        float ty0 = rowY + 0.8f;
        float ty1 = rowY + rowH - 0.8f;
        float midY = (ty0 + ty1) * 0.5f;

        // 选中行额外向左探出「午夜蓝罗纹燕尾丝带」（1:1 复刻概念图左栏第 3 枚探出的蓝色罗纹丝带书签！）
        if (active) {
            float ribX0 = tx0 - 6.5f;
            float ribNotch = Math.min(4.2f, (ty1 - ty0) * 0.30f);
            geo.rect(ribX0 + 1.0f, ty0 + 1.4f, tx1, ty1 + 1.4f, a(0xFF000000, 0.42f * alpha));
            int ribTop = mix(0xFF1F3B6E, waxColor, 0.22f);
            int ribBot = mix(0xFF122345, waxColor, 0.15f);
            geo.quad(ribX0, ty0 + 0.6f, a(ribTop, alpha),
                    ribX0 + ribNotch, midY, a(mix(ribTop, ribBot, 0.5f), alpha),
                    tx1, midY, a(mix(ribTop, ribBot, 0.5f), alpha),
                    tx1, ty0 + 0.6f, a(ribTop, alpha));
            geo.quad(ribX0 + ribNotch, midY, a(mix(ribTop, ribBot, 0.5f), alpha),
                    ribX0, ty1 - 0.6f, a(ribBot, alpha),
                    tx1, ty1 - 0.6f, a(ribBot, alpha),
                    tx1, midY, a(mix(ribTop, ribBot, 0.5f), alpha));
            // 丝带横向罗纹织理与烫金锁边线
            for (float rx = ribX0 + ribNotch + 1.5f; rx < tx1 - 2.0f; rx += 1.8f) {
                geo.line(rx, ty0 + 1.4f, rx, ty1 - 1.4f, 0.55f, a(0xFF2D508C, 0.55f * alpha));
            }
            geo.line(ribX0 + 0.6f, ty0 + 1.4f, tx1, ty0 + 1.4f, 0.6f, a(BRASS_BRIGHT, 0.78f * alpha));
            geo.line(ribX0 + 0.6f, ty1 - 1.4f, tx1, ty1 - 1.4f, 0.6f, a(BRASS_MID, 0.72f * alpha));
        } else {
            // 未选中态：古董拉丝黄铜书签夹头（燕尾 V 缺口、希腊回纹刻板、八角吊牌三种历史造型交替）
            int brassTop = mix(BRASS_BRIGHT, BRASS_HI, hover * 0.55f);
            int brassBot = mix(BRASS_DARK, BRASS_SHADOW, 0.30f - 0.22f * hover);
            int engrave = a(0xFF3E2B10, 0.72f * alpha);

            geo.rect(tx0 + 0.8f, ty0 + 1.3f, tx1 + 0.8f, ty1 + 1.3f, a(0xFF000000, 0.40f * alpha));
            int style = index % 3;
            if (style == 0) {
                float notch = Math.min(4.5f, (ty1 - ty0) * 0.30f);
                geo.quad(tx0, ty0, a(brassTop, alpha),
                        tx0 + notch, midY, a(mix(brassTop, brassBot, 0.5f), alpha),
                        tx1, midY, a(mix(brassTop, brassBot, 0.5f), alpha),
                        tx1, ty0, a(brassTop, alpha));
                geo.quad(tx0 + notch, midY, a(mix(brassTop, brassBot, 0.5f), alpha),
                        tx0, ty1, a(brassBot, alpha),
                        tx1, ty1, a(brassBot, alpha),
                        tx1, midY, a(mix(brassTop, brassBot, 0.5f), alpha));
                geo.line(tx0, ty0, tx0 + notch, midY, 0.75f, engrave);
                geo.line(tx0 + notch, midY, tx0, ty1, 0.75f, engrave);
                geo.line(tx0 + notch + 2.0f, ty0 + 2.0f, tx0 + notch + 4.2f, midY, 0.65f, engrave);
                geo.line(tx0 + notch + 4.2f, midY, tx0 + notch + 2.0f, ty1 - 2.0f, 0.65f, engrave);
            } else if (style == 1) {
                float[] plate = RailArt.chamfer(tx0 + 1.0f, ty0, tabW - 1.0f, ty1 - ty0, 1.8f);
                geo.convexV(plate, ty0, ty1, a(brassTop, alpha), a(brassBot, alpha));
                drawArtDecoCornerFret(geo, tx0 + 2.8f, ty0 + 2.0f, 1.0f, 1.0f, 5.2f, 0.65f, engrave);
                drawArtDecoCornerFret(geo, tx0 + 2.8f, ty1 - 2.0f, 1.0f, -1.0f, 5.2f, 0.65f, engrave);
            } else {
                float[] oct = RailArt.chamfer(tx0 + 0.8f, ty0, tabW - 0.8f, ty1 - ty0, 3.0f);
                geo.convexV(oct, ty0, ty1, a(brassTop, alpha), a(brassBot, alpha));
                geo.diamondOutline(tx0 + 5.2f, midY, 2.2f, 2.2f, 0.7f, engrave);
            }
            geo.line(tx0 + 2.4f, ty0, tx1, ty0, 0.7f, a(BRASS_HI, (0.50f + 0.35f * hover) * alpha));
            geo.line(tx0 + 2.4f, ty1, tx1, ty1, 0.7f, engrave);
            geo.rectOutline(tx0 + 5.5f, ty0 + 2.0f, tx1 - 1.5f, ty1 - 2.0f, 0.55f, engrave);
        }

        // 2) 右侧皮革索引槽行底与竖向双铆钉拉丝黄铜夹扣
        float bodyX0 = tx1 + 1.5f;
        float bodyX1 = rowX + rowW;
        if (active) {
            geo.rectH(bodyX0, ty0, bodyX1, ty1,
                    a(mix(0xFF233963, waxColor, 0.26f), 0.96f * alpha),
                    a(mix(0xFF152442, waxColor, 0.14f), 0.95f * alpha));
            geo.rectOutline(bodyX0, ty0, bodyX1, ty1, 0.85f, a(BRASS_BRIGHT, 0.92f * alpha));

            // 概念图标志性的竖向双铆钉宽幅拉丝黄铜压扣，垂直锁在皮套左缘！
            float clipX0 = tx1 - 3.6f;
            float clipX1 = tx1 + 3.4f;
            float clipY0 = ty0 - 1.6f;
            float clipY1 = ty1 + 1.6f;
            geo.rect(clipX0 + 0.9f, clipY0 + 1.2f, clipX1 + 0.9f, clipY1 + 1.2f, a(0xFF000000, 0.46f * alpha));
            float[] clipPoly = RailArt.chamfer(clipX0, clipY0, clipX1 - clipX0, clipY1 - clipY0, 1.4f);
            geo.convexV(clipPoly, clipY0, clipY1, a(BRASS_HI, alpha), a(BRASS_DARK, alpha));
            geo.outline(clipPoly, 0.75f, a(BRASS_SHADOW, alpha));
            float cx = (clipX0 + clipX1) * 0.5f;
            geo.disc(cx, clipY0 + 3.0f, 1.15f, a(BRASS_SHADOW, alpha));
            geo.disc(cx - 0.18f, clipY0 + 2.82f, 0.70f, a(BRASS_HI, alpha));
            geo.disc(cx, clipY1 - 3.0f, 1.15f, a(BRASS_SHADOW, alpha));
            geo.disc(cx - 0.18f, clipY1 - 3.18f, 0.70f, a(BRASS_HI, alpha));
        } else {
            int rowBg = hover > 0.01f
                    ? a(mix(0xFF182A4A, waxColor, 0.16f * hover), (0.45f + 0.35f * hover) * alpha)
                    : a(0xFF0D172B, 0.40f * alpha);
            geo.rect(bodyX0, ty0, bodyX1, ty1, rowBg);
            geo.line(bodyX0, ty1, bodyX1, ty1, 0.55f, a(BRASS_DARK, (0.34f + 0.35f * hover) * alpha));
        }

        geo.diamond(bodyX1 - 3.5f, midY, 1.5f, 1.5f, a(waxColor, (active ? 0.95f : 0.48f + 0.35f * hover) * alpha));
    }

    /** 左栏收起时停靠在台账左缘的古董黄铜书签拉环。 */
    static void drawCollapsedBookmarkPull(GuiGraphics g, Font font, int x, int y, int w, int h,
                                          float hover, boolean hasFilters, float alpha) {
        if (alpha <= 0.01f || w <= 2) return;
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectH(x, y + 6, x + w, y + h - 6,
                a(mix(LEDGER_POCKET, 0xFF1F365E, hover), 0.96f * alpha),
                a(LEDGER_BASE, 0.98f * alpha));
        geo.rectOutline(x, y + 6, x + w, y + h - 6, 0.9f, a(mix(BRASS_MID, BRASS_HI, hover), 0.88f * alpha));

        float tabY = y + h * 0.5f - 28.0f;
        float tabH = 56.0f;
        geo.rectV(x + 1.5f, tabY, x + w - 1.5f, tabY + tabH,
                a(mix(BRASS_BRIGHT, BRASS_HI, hover), alpha),
                a(BRASS_DARK, alpha));
        geo.rectOutline(x + 2.5f, tabY + 2.0f, x + w - 2.5f, tabY + tabH - 2.0f, 0.6f, a(BRASS_SHADOW, 0.85f * alpha));
        geo.disc(x + w * 0.5f, tabY + 4.5f, 1.1f, a(BRASS_SHADOW, alpha));
        geo.disc(x + w * 0.5f, tabY + tabH - 4.5f, 1.1f, a(BRASS_SHADOW, alpha));

        float cx = x + w * 0.5f + hover * 0.8f;
        float cy = tabY + 13.5f;
        int ink = a(PAPER_INK_TITLE, alpha);
        geo.line(cx - 2.4f, cy - 2.4f, cx, cy, 1.0f, ink);
        geo.line(cx - 2.4f, cy + 2.4f, cx, cy, 1.0f, ink);
        geo.line(cx + 0.6f, cy - 2.4f, cx + 3.0f, cy, 1.0f, ink);
        geo.line(cx + 0.6f, cy + 2.4f, cx + 3.0f, cy, 1.0f, ink);

        if (hasFilters) {
            geo.disc(x + w * 0.5f, y + h - 14.0f, 2.6f, a(POSTMARK_RED, alpha));
        }
        geo.end();

        String raw = Component.translatable("screen.habitrain_core.role_archive.expand_filters").getString();
        float midX = x + w * 0.5f;
        float yCur = tabY + 21.0f;
        for (int i = 0; i < raw.length() && yCur < tabY + tabH - 10.0f; ) {
            int cp = raw.codePointAt(i);
            centered(g, font, Component.literal(Character.toString(cp)), midX, yCur, a(PAPER_INK_TITLE, alpha), false);
            yCur += 10.0f;
            i += Character.charCount(cp);
        }
    }

    // ==================== 6. 中栏：打孔防伪雕纹窄条车票 + 检票打孔 + 底部皮革插兜 ====================

    /**
     * 绘制中栏高密度名录的「打孔防伪窄条车票」（1:1 复刻概念图中栏叠放的象牙白、勃艮第红与头等金防伪车票）：
     * <ul>
     *   <li>左右两侧连续齿孔花边 + 中央半圆检票缺口；</li>
     *   <li>内层 Art Deco 双线阶梯回纹四角边框 + 顶底中央几何菱形角饰（票心干净整洁，绝无横穿文字的杂乱波纹）；</li>
     *   <li>右侧 79% 处竖向撕票齿孔线与上下半圆撕口；</li>
     *   <li>左侧方形装裱框承载「角色标志性代表道具」+ 右下角 14×17 阵营火漆小徽记；</li>
     *   <li>选中态切换为头等烫金亮票并在票根处「咔哒」打出深色检票圆孔；禁用角色在票根加盖朱红「停运」小印。</li>
     * </ul>
     */
    static void drawRosterTicket(GuiGraphics g, Font font, Object entry, int index,
                                 float x, float y, float w, float h,
                                 boolean selected, float hover, float compressRatio,
                                 float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 16.0f || h <= 10.0f) return;

        boolean burgundy = !selected && RoleArchiveCatalog.isPullmanBurgundyTicket(entry);
        boolean disabled = RoleArchiveCatalog.isDisabled(entry);

        int pTop, pBot, trimCol, inkMain, inkSub;
        if (selected) {
            pTop = GOLD_TICKET_TOP;
            pBot = GOLD_TICKET_BOT;
            trimCol = GOLD_TICKET_TRIM;
            inkMain = PAPER_INK_TITLE;
            inkSub = 0xFF6B4E1E;
        } else if (burgundy) {
            pTop = mix(BURGUNDY_TOP, 0xFF923044, hover * 0.48f);
            pBot = BURGUNDY_BOT;
            trimCol = BURGUNDY_TRIM;
            inkMain = BURGUNDY_INK;
            inkSub = BURGUNDY_SUB;
        } else {
            pTop = mix(0xFFF4E8CC, PAPER_TOP, hover * 0.55f);
            pBot = mix(0xFFE2CEA4, 0xFFEAD9B4, hover * 0.45f);
            trimCol = PAPER_RULE;
            inkMain = PAPER_INK_TITLE;
            inkSub = PAPER_INK_SEPIA;
        }

        float stubRatio = compressRatio > 0.55f ? 0.83f : 0.79f;
        float stubX = x + Math.round(w * stubRatio);
        float notchR = Mth.clamp(h * 0.11f, 2.0f, 3.2f);

        GuiGeo geo = GuiGeo.begin(g);
        // 1) 票纸层叠立体投影
        float shOff = selected ? 2.4f : 1.4f;
        geo.convexV(RailArt.chamfer(x + shOff, y + shOff, w, h, 1.8f), y, y + h,
                a(0xFF02050D, (selected ? 0.56f : 0.36f) * alpha),
                a(0xFF02050D, (selected ? 0.66f : 0.44f) * alpha));

        // 2) 车票纸面主体（干净温润的微旧象牙纸 / 普尔曼勃艮第红纸，无横穿文字的干扰线）
        float[] ticketPoly = RailArt.chamfer(x, y, w, h, 1.6f);
        geo.convexV(ticketPoly, y, y + h, a(pTop, alpha), a(pBot, alpha));

        // 3) Art Deco 双线阶梯回纹几何内框 + 四角回纹角花 + 顶中菱形角饰（精准复刻概念图车票纹样！）
        float in = 2.4f;
        int trimA = a(trimCol, (selected ? 0.96f : 0.82f) * alpha);
        int trimSoft = a(trimCol, (selected ? 0.66f : 0.48f) * alpha);
        float bodyRight = stubX - 2.4f;
        geo.rectOutline(x + in, y + in, bodyRight, y + h - in, 0.75f, trimA);
        if (h >= 24.0f) {
            geo.rectOutline(x + in + 1.5f, y + in + 1.5f, bodyRight - 1.5f, y + h - in - 1.5f, 0.55f, trimSoft);
            float cornerFret = Math.min(5.2f, h * 0.18f);
            drawArtDecoCornerFret(geo, x + in, y + in, 1.0f, 1.0f, cornerFret, 0.65f, trimA);
            drawArtDecoCornerFret(geo, bodyRight, y + in, -1.0f, 1.0f, cornerFret, 0.65f, trimA);
            drawArtDecoCornerFret(geo, x + in, y + h - in, 1.0f, -1.0f, cornerFret, 0.65f, trimA);
            drawArtDecoCornerFret(geo, bodyRight, y + h - in, -1.0f, -1.0f, cornerFret, 0.65f, trimA);

            float midBodyX = (x + in + bodyRight) * 0.5f;
            geo.diamond(midBodyX, y + in + 0.75f, 2.4f, 1.45f, trimA);
            geo.diamond(midBodyX, y + h - in - 0.75f, 2.0f, 1.2f, trimSoft);
        }
        geo.rectOutline(stubX + 2.2f, y + in, x + w - in, y + h - in, 0.65f, trimSoft);

        // 4) 竖向撕票圆点齿孔线（⋮）+ 上下半圆撕口 + 左右票缘连续齿孔与半圆检票缺口
        int dashCol = a(selected ? 0xFF7A5A22 : (burgundy ? BURGUNDY_TRIM : PAPER_INK_MUTED), 0.86f * alpha);
        for (float dy = y + notchR + 2.0f; dy < y + h - notchR - 1.6f; dy += 2.9f) {
            geo.disc(stubX, dy, 0.65f, dashCol);
        }
        int holeBg = a(LEDGER_DEEP, alpha);
        // 撕票线上下半圆缺口
        geo.disc(stubX, y, notchR, holeBg);
        geo.arc(stubX, y, notchR - 0.35f, notchR + 0.35f, 1.0f, 0.0f, Mth.PI, trimA, trimA);
        geo.disc(stubX, y + h, notchR, holeBg);
        geo.arc(stubX, y + h, notchR - 0.35f, notchR + 0.35f, 1.0f, Mth.PI, Mth.TWO_PI, trimA, trimA);

        // 票面左右两侧中央半圆检票缺口 + 上下细齿孔（复刻概念图车票左右锯齿咬边）
        float sideNotch = notchR * 0.94f;
        geo.disc(x, y + h * 0.5f, sideNotch, holeBg);
        geo.arc(x, y + h * 0.5f, sideNotch - 0.35f, sideNotch + 0.35f, 1.0f, -Mth.HALF_PI, Mth.HALF_PI, trimA, trimA);
        geo.disc(x + w, y + h * 0.5f, sideNotch, holeBg);
        geo.arc(x + w, y + h * 0.5f, sideNotch - 0.35f, sideNotch + 0.35f, 1.0f, Mth.HALF_PI, Mth.PI + Mth.HALF_PI, trimA, trimA);
        if (!lightweight && h >= 24.0f) {
            for (float off : new float[]{-0.27f, 0.27f}) {
                float ny = y + h * (0.5f + off);
                geo.disc(x, ny, 1.05f, holeBg);
                geo.disc(x + w, ny, 1.05f, holeBg);
            }
        }

        // 5) 左侧微型道具装裱框底座
        float frameSize = Mth.clamp(h - 7.5f, 13.0f, 20.0f);
        float fx = x + sideNotch + 3.4f;
        float fy = y + (h - frameSize) * 0.5f;
        int slotBg = burgundy ? a(0xFF43111C, 0.88f * alpha) : a(PAPER_CARD_TOP, 0.94f * alpha);
        geo.rect(fx, fy, fx + frameSize, fy + frameSize, slotBg);
        geo.rectOutline(fx, fy, fx + frameSize, fy + frameSize, 0.7f, trimA);

        // 6) 票根区域：选中态「咔哒」打出真实圆形检票孔；未选中态印上细微检票定位圈
        float stubCx = (stubX + x + w - sideNotch) * 0.5f + 0.5f;
        float punchY = y + (h >= 25.0f ? h * 0.63f : h * 0.5f);
        if (selected) {
            TicketArt.punchHole(geo, stubCx, punchY, 2.8f, a(LEDGER_GROOVE, alpha), a(0xFF8C682E, 0.95f * alpha));
        } else if (!disabled) {
            geo.ring(stubCx, punchY, 1.7f, 2.25f, a(trimCol, 0.42f * alpha));
        }

        // 外缘深棕/烫金纸边描线
        geo.outline(ticketPoly, 0.65f, a(selected ? GOLD_TICKET_TRIM : (burgundy ? 0xFF3A0D16 : 0xFF5C4623), 0.80f * alpha));
        geo.end();

        // 7) 左侧代表性像素道具图标 + 右下角微型阵营火漆贴标
        renderEntryMiniPortrait(g, entry, fx + frameSize * 0.5f, fy + frameSize * 0.5f, frameSize, alpha);

        // 8) 角色名称、阵营副标与票根编号 / 停运朱红小戳
        float subAlpha = clamp01(1.0f - compressRatio * 1.45f);
        int textLeft = Math.round(fx + frameSize + 4.5f);
        int textMaxW = Math.max(16, Math.round(stubX - 4.5f) - textLeft);

        Component roleName = RoleUtils.getRoleOrModifierOrItemName(entry);
        Component cleanName = Component.literal(roleName.getString())
                .withStyle(selected ? ChatFormatting.BOLD : ChatFormatting.RESET);
        float nameY = Mth.lerp(compressRatio, y + (h - 18.0f) * 0.5f, y + (h - 8.0f) * 0.5f);
        text(g, font, TicketArt.fit(font, cleanName, textMaxW), textLeft, nameY,
                a(disabled && !burgundy ? mix(inkMain, PAPER_INK_MUTED, 0.38f) : inkMain, alpha), false);

        if (subAlpha > 0.04f && h >= 24.0f) {
            Component faction = RoleArchiveCatalog.factionLabel(entry);
            String subPlain = faction.getString().isEmpty()
                    ? RoleUtils.getRoleOrModifierOrItemTypeName(entry).getString()
                    : faction.getString();
            String serial = RoleArchiveCatalog.serialCode(RoleArchiveCatalog.safeIdentifierString(entry));
            String combined = textMaxW >= 74 ? (subPlain + " \u00B7 " + serial) : subPlain;
            float subScale = TicketArt.crisp(0.75f);
            Component fittedSub = TicketArt.fit(font, Component.literal(combined), textMaxW / subScale);
            scaled(g, font, fittedSub, textLeft, nameY + 10.0f, subScale, a(inkSub, alpha * subAlpha), false);
        }

        if (disabled) {
            g.pose().pushPose();
            g.pose().translate(stubCx, y + h * 0.5f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(-14.0f));
            int stampCol = a(burgundy ? 0xFFFFB4AC : POSTMARK_RED, 0.94f * alpha);
            GuiGeo sg = GuiGeo.begin(g);
            sg.rectOutline(-9.5f, -4.5f, 9.5f, 4.5f, 0.75f, stampCol);
            sg.end();
            float sc = TicketArt.crisp(0.65f);
            Component voidTag = Component.translatable("screen.habitrain_core.role_archive.stamp_void_short");
            scaled(g, font, voidTag, -font.width(voidTag) * sc * 0.5f, -3.5f * sc, sc, stampCol, false);
            g.pose().popPose();
        } else if (h >= 24.0f) {
            String numStr = String.format(Locale.ROOT, "#%02d", index + 1);
            float ns = TicketArt.crispAscii(0.55f);
            Component numComp = oswald(numStr);
            float nw = font.width(numComp) * ns;
            scaled(g, font, numComp, stubCx - nw * 0.5f, y + 3.8f, ns, a(inkSub, 0.90f * alpha), false);
        }
    }

    private static void renderEntryMiniPortrait(GuiGraphics g, Object entry, float cx, float cy,
                                                float boxSize, float alpha) {
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float half = (boxSize - 2.4f) * 0.5f;
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            try {
                blitTexturedQuad(g, custom, cx - half, cy - half, cx + half, cy + half, alpha);
            } finally {
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                RenderSystem.disableBlend();
            }
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                float itemScale = Mth.clamp((boxSize - 2.0f) / 16.0f, 0.65f, 1.15f);
                g.pose().pushPose();
                try {
                    g.pose().translate(cx - 8.0f * itemScale, cy - 8.0f * itemScale, 0.0f);
                    g.pose().scale(itemScale, itemScale, 1.0f);
                    g.renderItem(sig, 0, 0);
                } finally {
                    g.pose().popPose();
                }
            } else {
                entryAvatar(g, entry, cx, cy, boxSize * 0.72f, 1.0f, alpha);
            }
        }

        if (entry instanceof SRERole) {
            ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(entry);
            if (sp != null) {
                float bx = cx + boxSize * 0.5f - 2.2f;
                float by = cy + boxSize * 0.5f - 2.2f;
                GuiGeo badge = GuiGeo.begin(g);
                int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
                badge.disc(bx, by, 3.8f, a(0xFFF6EDD8, alpha));
                badge.disc(bx, by, 3.1f, a(wax, 0.92f * alpha));
                badge.end();
                factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(entry), bx, by, 5.8f, alpha);
            }
        }
    }

    /** 中栏底部的阶梯斜口缝线皮革插兜唇边（复刻概念图中栏车票真实插入底部午夜蓝皮革口袋的立体层次）。 */
    static void drawTicketPocketLip(GuiGraphics g, float x, float bottomY, float w, float lipH, float alpha) {
        if (alpha <= 0.01f || w <= 10.0f || lipH <= 3.0f) return;
        float topLeftY = bottomY - lipH;
        float stepX1 = x + w * 0.44f;
        float stepX2 = stepX1 + lipH * 0.62f;
        float lowTopY = bottomY - lipH * 0.52f;

        GuiGeo geo = GuiGeo.begin(g);
        // 插兜上沿压在票堆上的深邃立体阴影（让车票看起来真实插进皮革袋内！）
        geo.rectV(x, topLeftY - 4.5f, stepX1, topLeftY, a(0xFF000000, 0.0f), a(0xFF02040A, 0.56f * alpha));
        geo.rectV(stepX2, lowTopY - 4.0f, x + w, lowTopY, a(0xFF000000, 0.0f), a(0xFF02040A, 0.50f * alpha));

        // 阶梯斜口午夜蓝皮革袋面
        geo.rectV(x, topLeftY, stepX1, bottomY, a(0xFF1D3259, alpha), a(LEDGER_BASE, alpha));
        geo.quad(stepX1, topLeftY, a(0xFF1D3259, alpha),
                stepX1, bottomY, a(LEDGER_BASE, alpha),
                stepX2, bottomY, a(LEDGER_BASE, alpha),
                stepX2, lowTopY, a(0xFF192C4F, alpha));
        geo.rectV(stepX2, lowTopY, x + w, bottomY, a(0xFF192C4F, alpha), a(LEDGER_BASE, alpha));

        // 皮口折边亮脊线、深色压槽线与烫金鞍形缝线
        int edgeDark = a(0xFF060B17, 0.96f * alpha);
        int edgeRim = a(0xFF2E497A, 0.72f * alpha);
        geo.line(x, topLeftY, stepX1, topLeftY, 1.0f, edgeDark);
        geo.line(stepX1, topLeftY, stepX2, lowTopY, 1.0f, edgeDark);
        geo.line(stepX2, lowTopY, x + w, lowTopY, 1.0f, edgeDark);

        geo.line(x + 0.5f, topLeftY + 0.9f, stepX1 - 0.3f, topLeftY + 0.9f, 0.7f, edgeRim);
        geo.line(stepX1, topLeftY + 0.9f, stepX2, lowTopY + 0.9f, 0.7f, edgeRim);
        geo.line(stepX2 + 0.3f, lowTopY + 0.9f, x + w - 0.5f, lowTopY + 0.9f, 0.7f, edgeRim);

        drawStitchLine(geo, x + 3.5f, topLeftY + 3.0f, stepX1 - 1.5f, topLeftY + 3.0f, alpha * 0.95f);
        drawStitchLine(geo, stepX1 - 0.4f, topLeftY + 3.2f, stepX2 - 0.4f, lowTopY + 3.0f, alpha * 0.95f);
        drawStitchLine(geo, stepX2 + 1.0f, lowTopY + 3.0f, x + w - 3.5f, lowTopY + 3.0f, alpha * 0.95f);
        geo.end();
    }

    // ==================== 7. 右栏：叠层象牙奶油档案纸 + Art Deco 回纹外框 + 黄铜日光扇档案夹 ====================

    /** 绘制垫在主档案纸下方的两张错位微黄底纸与立体投影（1:1 复刻概念图右侧多张错落叠放档案纸的物理厚度）。 */
    static void drawDossierBackingStack(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.01f || w <= 10.0f || h <= 10.0f) return;
        GuiGeo geo = GuiGeo.begin(g);
        // 整叠纸投在右侧皮革底板上的阴影
        geo.rect(x + 5.0f, y + 6.0f, x + w + 8.5f, y + h + 7.5f, a(0xFF03060E, 0.52f * alpha));
        geo.rect(x + 2.8f, y + 3.2f, x + w + 5.8f, y + h + 4.8f, a(0xFF03060E, 0.36f * alpha));

        // 底层第 3 张错位旧档案纸（向右下微斜错出 6px）
        geo.quad(x + 4.0f, y + 4.5f, a(PAPER_BACK_2, alpha),
                x + 2.5f, y + h + 4.8f, a(0xFFB59E76, alpha),
                x + w + 6.0f, y + h + 3.6f, a(0xFFB59E76, alpha),
                x + w + 5.2f, y + 2.2f, a(PAPER_BACK_2, alpha));
        geo.line(x + w + 5.2f, y + 2.2f, x + w + 6.0f, y + h + 3.6f, 0.7f, a(0xFF695330, 0.78f * alpha));
        geo.line(x + 2.5f, y + h + 4.8f, x + w + 6.0f, y + h + 3.6f, 0.7f, a(0xFF695330, 0.78f * alpha));

        // 中层第 2 张错位旧档案纸（向右错出 3px，顶部略探出 1.5px）
        geo.quad(x + 2.0f, y - 1.2f, a(PAPER_BACK_1, alpha),
                x + 1.5f, y + h + 2.4f, a(0xFFCEBA92, alpha),
                x + w + 3.2f, y + h + 2.0f, a(0xFFCEBA92, alpha),
                x + w + 2.8f, y + 0.6f, a(PAPER_BACK_1, alpha));
        geo.line(x + w + 2.8f, y + 0.6f, x + w + 3.2f, y + h + 2.0f, 0.7f, a(0xFF755D37, 0.80f * alpha));
        geo.line(x + 1.5f, y + h + 2.4f, x + w + 3.2f, y + h + 2.0f, 0.7f, a(0xFF755D37, 0.80f * alpha));
        geo.end();
    }

    /**
     * 绘制右栏主象牙奶油色档案纸（{@code 0xFFF4EAD2} 温润无杂斑基底，交由 {@code ticket_paper.fsh} 逐像素生成细腻棉浆纹理，
     * 四周精印概念图同款 Art Deco 双线希腊回纹迷宫画框与腰线双层几何尖角）。
     */
    static void drawDossierMainSheet(GuiGraphics g, float x, float y, float w, float h,
                                     int seed, float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 10.0f || h <= 10.0f) return;
        GuiGeo geo = GuiGeo.begin(g);

        // 1) 主档案纸暖象牙色面（彻底移除任何白色横向矩形条斑，保证纸面如棉浆特种纸般温润纯净！）
        geo.rectV(x, y, x + w, y + h, a(PAPER_TOP, alpha), a(PAPER_BOT, alpha));
        geo.rectOutline(x, y, x + w, y + h, 0.85f, a(0xFF7A5E34, 0.90f * alpha));

        // 2) 档案纸四周 Art Deco 双线阶梯几何印刷边框 + 四角回纹迷宫 + 腰线双尖角饰（1:1 复刻概念图右页边框）
        float m1 = 5.0f;
        float m2 = 7.6f;
        int ruleDark = a(0xFF7E6032, 0.92f * alpha);
        int ruleMid = a(PAPER_RULE, 0.68f * alpha);
        geo.rectOutline(x + m1, y + m1, x + w - m1, y + h - m1, 0.85f, ruleDark);
        geo.rectOutline(x + m2, y + m2, x + w - m2, y + h - m2, 0.65f, ruleMid);

        float fretSize = Math.min(17.5f, Math.min(w, h) * 0.075f);
        drawArtDecoCornerFret(geo, x + m1, y + m1, 1.0f, 1.0f, fretSize, 0.9f, ruleDark);
        drawArtDecoCornerFret(geo, x + w - m1, y + m1, -1.0f, 1.0f, fretSize, 0.9f, ruleDark);
        drawArtDecoCornerFret(geo, x + m1, y + h - m1, 1.0f, -1.0f, fretSize, 0.9f, ruleDark);
        drawArtDecoCornerFret(geo, x + w - m1, y + h - m1, -1.0f, -1.0f, fretSize, 0.9f, ruleDark);

        // 左右两侧与底边中央的 Art Deco 双层几何尖角饰（复刻概念图右页左右边中点与底边中点的双折角）
        float midY = y + h * 0.52f;
        for (int k = 0; k < 2; k++) {
            float span = 7.5f - k * 2.4f;
            float depth = 5.2f - k * 1.8f;
            int col = k == 0 ? ruleDark : ruleMid;
            geo.line(x + m1, midY - span, x + m1 + depth, midY, 0.8f, col);
            geo.line(x + m1 + depth, midY, x + m1, midY + span, 0.8f, col);
            geo.line(x + w - m1, midY - span, x + w - m1 - depth, midY, 0.8f, col);
            geo.line(x + w - m1 - depth, midY, x + w - m1, midY + span, 0.8f, col);
        }

        float midX = x + w * 0.5f;
        for (int k = 0; k < 2; k++) {
            float span = 9.0f - k * 2.8f;
            float depth = 5.0f - k * 1.7f;
            int col = k == 0 ? ruleDark : ruleMid;
            geo.line(midX - span, y + h - m1, midX, y + h - m1 - depth, 0.8f, col);
            geo.line(midX, y + h - m1 - depth, midX + span, y + h - m1, 0.8f, col);
        }

        geo.end();
    }

    /**
     * 绘制右栏顶部正中央的「五阶梯放射折扇古董黄铜档案夹」（1:1 像素级雕塑复刻概念图顶部夹住档案纸的黄铜大夹扣）。
     */
    static void drawBrassClipboardClamp(GuiGraphics g, float cx, float sheetTopY, float clampW, float alpha) {
        if (alpha <= 0.01f || clampW <= 24.0f) return;
        float jawH = 10.0f;
        float jawY0 = sheetTopY - 2.0f;
        float jawY1 = jawY0 + jawH;
        float halfW = clampW * 0.5f;

        GuiGeo geo = GuiGeo.begin(g);

        // 1) 夹子落在象牙档案纸上的柔和立体投影
        geo.convexV(RailArt.chamfer(cx - halfW + 1.2f, jawY0 + 2.6f, clampW, jawH + 2.4f, 3.2f),
                jawY0, jawY1 + 3.5f, a(0xFF2A1D0A, 0.44f * alpha), a(0xFF2A1D0A, 0.08f * alpha));

        // 2) 后方两侧古铜弹簧铰链横槽与侧耳轴座（复刻概念图黄铜夹两侧的弹簧压杆机构）
        float rodW = clampW * 0.78f;
        float rodY0 = jawY0 - 6.0f;
        geo.convexV(RailArt.chamfer(cx - rodW * 0.5f, rodY0, rodW, 7.2f, 2.0f),
                rodY0, jawY0 + 1.2f, a(BRASS_MID, alpha), a(BRASS_SHADOW, alpha));
        geo.rectOutline(cx - rodW * 0.5f, rodY0, cx + rodW * 0.5f, jawY0 + 1.0f,
                0.75f, a(0xFF241807, alpha));
        // 横槽镂空暗腔
        geo.rect(cx - rodW * 0.42f, rodY0 + 2.0f, cx + rodW * 0.42f, jawY0 - 1.2f, a(0xFF1A1105, 0.85f * alpha));
        for (int side = -1; side <= 1; side += 2) {
            float hx = cx + side * (rodW * 0.36f);
            geo.rectV(hx - 3.2f, rodY0 - 1.4f, hx + 3.2f, jawY0 + 1.2f, a(BRASS_HI, alpha), a(BRASS_DARK, alpha));
            geo.rectOutline(hx - 3.2f, rodY0 - 1.4f, hx + 3.2f, jawY0 + 1.2f, 0.65f, a(BRASS_SHADOW, alpha));
        }

        // 3) 前方宽幅弧肩压纸黄铜主夹板（拉丝亮铜 -> 古铜立体受光）
        float[] jawPoly = RailArt.chamfer(cx - halfW, jawY0, clampW, jawH, 3.6f);
        geo.convexV(jawPoly, jawY0, jawY1, a(BRASS_HI, alpha), a(BRASS_DARK, alpha));
        geo.line(cx - halfW + 4.0f, jawY0 + 1.1f, cx + halfW - 4.0f, jawY0 + 1.1f, 0.8f, a(0xFFFFECC0, 0.72f * alpha));
        geo.rect(cx - halfW + 3.2f, jawY1 - 2.3f, cx + halfW - 3.2f, jawY1 - 1.0f, a(BRASS_SHADOW, 0.58f * alpha));
        geo.outline(jawPoly, 0.9f, a(BRASS_SHADOW, 0.96f * alpha));

        // 4) 中央五阶梯 Art Deco 皇冠手柄 + 7 道日光折扇放射刻槽（Sunburst Crest，高出皮革台账上沿！）
        float crestBaseY = jawY0 + 3.6f;
        float[] stepWidths = {clampW * 0.34f, clampW * 0.25f, clampW * 0.16f};
        float[] stepHeights = {7.2f, 11.2f, 15.0f};
        for (int s = 0; s < 3; s++) {
            float sw = stepWidths[s];
            float topY = jawY0 - stepHeights[s];
            int topC = s == 2 ? BRASS_HI : (s == 1 ? mix(BRASS_HI, BRASS_BRIGHT, 0.3f) : BRASS_BRIGHT);
            geo.rectV(cx - sw * 0.5f, topY, cx + sw * 0.5f, crestBaseY, a(topC, alpha), a(BRASS_MID, alpha));
            geo.rectOutline(cx - sw * 0.5f, topY, cx + sw * 0.5f, crestBaseY, 0.75f, a(BRASS_SHADOW, alpha));
        }

        // 扇形放射刻线汇聚至夹板中央的 Art Deco 菱形浮雕顶点
        float fanOriginY = crestBaseY + 2.2f;
        int groove = a(BRASS_SHADOW, 0.88f * alpha);
        geo.line(cx, fanOriginY, cx, jawY0 - 13.8f, 0.9f, groove);
        geo.line(cx, fanOriginY, cx - stepWidths[2] * 0.42f, jawY0 - 13.5f, 0.8f, groove);
        geo.line(cx, fanOriginY, cx + stepWidths[2] * 0.42f, jawY0 - 13.5f, 0.8f, groove);
        geo.line(cx, fanOriginY, cx - stepWidths[1] * 0.42f, jawY0 - 10.2f, 0.8f, groove);
        geo.line(cx, fanOriginY, cx + stepWidths[1] * 0.42f, jawY0 - 10.2f, 0.8f, groove);
        geo.line(cx, fanOriginY, cx - stepWidths[0] * 0.42f, jawY0 - 6.2f, 0.8f, groove);
        geo.line(cx, fanOriginY, cx + stepWidths[0] * 0.42f, jawY0 - 6.2f, 0.8f, groove);
        geo.diamondOutline(cx, fanOriginY + 0.6f, 3.6f, 2.2f, 0.75f, groove);

        geo.end();
    }

    // ==================== 8. 第三层：齿孔邮票角色肖像、朱红波浪邮戳与斜盖状态印章 ====================

    /**
     * 绘制右栏详情头部的「齿孔邮票角色证件框」（替代原先旋转科幻星盘 + 2x 放大笑脸）：
     * 四边真实圆齿孔邮票白边、复古凹版色块与横纹、角色标志性代表道具高清图标，以及右下角压盖的阵营火漆漆印。
     */
    static void drawRolePostageStamp(GuiGraphics g, Font font, Object entry,
                                     float x, float y, float w, float h,
                                     float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 12.0f) return;
        StampArt.Ink ink = RoleArchiveCatalog.stampInkFor(entry);
        boolean disabled = RoleArchiveCatalog.isDisabled(entry);
        if (disabled) {
            ink = StampArt.SLATE;
        }

        GuiGeo geo = GuiGeo.begin(g);
        geo.rect(x + 1.4f, y + 1.8f, x + w + 1.4f, y + h + 1.8f, a(0xFF3A2912, 0.28f * alpha));

        float tooth = 1.45f;
        geo.rectV(x + tooth, y + tooth, x + w - tooth, y + h - tooth,
                a(StampArt.PAPER_TOP, alpha), a(StampArt.PAPER_BOTTOM, alpha));
        float pitch = tooth * 2.55f;
        int nx = Math.max(3, Math.round((w - tooth * 2.0f) / pitch));
        int ny = Math.max(3, Math.round((h - tooth * 2.0f) / pitch));
        for (int i = 0; i <= nx; i++) {
            float px = Mth.lerp(i / (float) nx, x + tooth, x + w - tooth);
            geo.disc(px, y + tooth, tooth, a(StampArt.PAPER_TOP, alpha));
            geo.disc(px, y + h - tooth, tooth, a(StampArt.PAPER_BOTTOM, alpha));
        }
        for (int i = 1; i < ny; i++) {
            float t = i / (float) ny;
            float py = Mth.lerp(t, y + tooth, y + h - tooth);
            int pc = GuiGeo.lerpColor(a(StampArt.PAPER_TOP, alpha), a(StampArt.PAPER_BOTTOM, alpha), t);
            geo.disc(x + tooth, py, tooth, pc);
            geo.disc(x + w - tooth, py, tooth, pc);
        }

        float in = 3.6f;
        float ix0 = x + in;
        float iy0 = y + in;
        float ix1 = x + w - in;
        float iy1 = y + h - in;
        geo.rectV(ix0, iy0, ix1, iy1, a(ink.top(), alpha), a(ink.bottom(), alpha));
        if (!lightweight) {
            for (float ly = iy0 + 1.4f; ly < iy1; ly += 1.8f) {
                geo.rect(ix0, ly, ix1, ly + 0.35f, a(0xFFFFFFFF, 0.065f * alpha));
            }
        }
        int frameCol = a(BRASS_HI, 0.85f * alpha);
        geo.rectOutline(ix0 + 1.3f, iy0 + 1.3f, ix1 - 1.3f, iy1 - 1.3f, 0.55f, frameCol);
        for (int c = 0; c < 4; c++) {
            float dx = (c & 1) == 0 ? ix0 + 3.0f : ix1 - 3.0f;
            float dy = (c & 2) == 0 ? iy0 + 3.0f : iy1 - 3.0f;
            geo.diamond(dx, dy, 1.1f, 1.1f, frameCol);
        }
        geo.end();

        float tiny = TicketArt.crispAscii(0.5f);
        scaled(g, font, oswald("HT"), ix0 + 2.4f, iy0 + 2.0f, tiny, a(StampArt.INK_LIGHT, 0.82f * alpha), false);
        Component denom = oswald("50\u00A2");
        scaled(g, font, denom, ix1 - 2.4f - font.width(denom) * tiny, iy0 + 2.0f, tiny,
                a(StampArt.INK_LIGHT, 0.72f * alpha), false);

        float cx = x + w * 0.5f;
        float cy = y + h * 0.52f;
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float hw = (ix1 - ix0 - 6.0f) * 0.5f;
            float hh = (iy1 - iy0 - 8.0f) * 0.5f;
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            try {
                blitTexturedQuad(g, custom, cx - hw, cy - hh, cx + hw, cy + hh, alpha);
            } finally {
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                RenderSystem.disableBlend();
            }
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                float itemScale = Mth.clamp(Math.min(w, h) / 28.0f, 1.05f, 1.85f);
                g.pose().pushPose();
                try {
                    g.pose().translate(cx - 8.0f * itemScale, cy - 8.0f * itemScale, 0.0f);
                    g.pose().scale(itemScale, itemScale, 1.0f);
                    g.renderItem(sig, 0, 0);
                } finally {
                    g.pose().popPose();
                }
            } else {
                entryAvatar(g, entry, cx, cy, (iy1 - iy0) * 0.62f, 1.0f, alpha);
            }
        }

        ResourceLocation factionSp = RoleArchiveCatalog.factionSpriteFor(entry);
        if (factionSp != null) {
            float sealR = Mth.clamp(Math.min(w, h) * 0.21f, 6.8f, 9.8f);
            float sx = x + w - 2.0f;
            float sy = y + h - 2.5f;
            int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
            GuiGeo seal = GuiGeo.begin(g);
            seal.disc(sx + 0.8f, sy + 1.0f, sealR + 0.8f, a(0xFF1F1408, 0.36f * alpha));
            seal.disc(sx, sy, sealR + 0.9f, a(mix(wax, 0xFF2A0D10, 0.35f), alpha));
            seal.disc(sx, sy, sealR, a(wax, alpha));
            seal.ring(sx, sy, sealR - 1.6f, sealR - 1.0f, a(BRASS_HI, 0.72f * alpha));
            seal.end();
            factionEmblem(g, factionSp, RoleArchiveCatalog.factionTextureFor(entry), sx, sy, sealR * 1.28f, alpha);
        }
    }

    /**
     * 绘制档案纸右上角半透明朱红圆形铁路邮戳 + 向左延伸的四道波浪注销纹（1:1 复刻概念图右页右上角红色波浪邮戳，无粗糙白块）。
     */
    static void drawCircularPostmark(GuiGraphics g, float cx, float cy, float r,
                                     float slamProgress, float alpha, int seed) {
        if (alpha <= 0.02f || r < 6.0f) return;
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.38f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.6f));
        int ink = a(POSTMARK_RED, 0.74f * visA);
        int inkSoft = a(POSTMARK_RED, 0.58f * visA);

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-5.0f));
        g.pose().scale(impact, impact, 1.0f);

        GuiGeo geo = GuiGeo.begin(g);
        // 双圈圆戳外环与内环
        geo.ring(0, 0, r - 1.25f, r, ink);
        geo.ring(0, 0, r * 0.72f - 0.75f, r * 0.72f, ink);
        // 中央 Art Deco 菱形路徽（与概念图邮戳中心双层菱形星徽完全一致）
        geo.diamondOutline(0, 0, r * 0.48f, r * 0.48f, 0.95f, ink);
        geo.diamondOutline(0, 0, r * 0.26f, r * 0.26f, 0.75f, ink);
        geo.line(-r * 0.46f, 0, r * 0.46f, 0, 0.65f, inkSoft);
        geo.line(0, -r * 0.46f, 0, r * 0.46f, 0.65f, inkSoft);

        // 向左侧延伸的四道流畅正弦波浪注销线
        float waveStart = -r - 1.0f;
        float waveLen = r * 1.95f;
        for (int i = 0; i < 4; i++) {
            float baseY = (i - 1.5f) * (r * 0.27f);
            float prevX = waveStart;
            float prevY = baseY;
            for (float wx = waveStart - 1.8f; wx >= waveStart - waveLen; wx -= 1.8f) {
                float wy = baseY + Mth.sin((wx - waveStart) * 0.36f) * 1.55f;
                geo.line(prevX, prevY, wx, wy, 0.85f, inkSoft);
                prevX = wx;
                prevY = wy;
            }
        }
        geo.end();
        g.pose().popPose();
    }

    /**
     * 斜盖斑驳双框业务印章（用于取代 SaaS 发光胶囊，表达「[本班次停运 / SUSPENDED]」或「[特种乘务 / SPECIAL DUTY]」）。
     */
    static void drawAngledStatusStamp(GuiGraphics g, Font font, float cx, float cy,
                                      Component mainLabel, String subCode,
                                      float rotDeg, float slamProgress,
                                      int inkColor, float alpha, int seed) {
        if (alpha <= 0.02f) return;
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.45f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.8f));
        TicketArt.stamp(g, font, cx, cy, mainLabel, subCode,
                TicketArt.crisp(0.82f), impact, rotDeg, inkColor, visA * 0.88f, PAPER_CREAM, seed);
    }

    // ==================== 9. 象牙纸面装裱道具卡与底部撕票式补给存根 ====================

    /**
     * 绘制概念图右页标志性的「Art Deco 双线回纹象牙道具装裱卡」（承载左轮、钥匙、药水瓶、怀表等初始/核心补给道具）。
     */
    static void drawArtDecoItemCard(GuiGraphics g, Font font, ItemStack stack,
                                    @Nullable Component subtitle, @Nullable Component badgeRight,
                                    boolean richStyledBadge,
                                    float x, float y, float w, float h,
                                    float hover, float alpha) {
        if (alpha <= 0.01f || w <= 20.0f || h <= 18.0f) return;
        float lift = hover * 1.0f;
        float cy = y - lift;

        GuiGeo geo = GuiGeo.begin(g);
        geo.rect(x + 1.2f, cy + 1.6f + lift * 0.5f, x + w + 1.2f, cy + h + 1.6f + lift * 0.5f,
                a(0xFF4A3618, (0.18f + 0.10f * hover) * alpha));
        geo.rectV(x, cy, x + w, cy + h,
                a(mix(PAPER_CARD_TOP, 0xFFFFFCF4, hover * 0.6f), alpha),
                a(PAPER_CARD_BOT, alpha));
        int rule = a(mix(PAPER_RULE, BRASS_DARK, hover * 0.5f), (0.86f + 0.14f * hover) * alpha);
        int ruleIn = a(PAPER_RULE, (0.54f + 0.25f * hover) * alpha);
        geo.rectOutline(x + 1.5f, cy + 1.5f, x + w - 1.5f, cy + h - 1.5f, 0.78f, rule);
        geo.rectOutline(x + 3.2f, cy + 3.2f, x + w - 3.2f, cy + h - 3.2f, 0.55f, ruleIn);

        float fret = Math.min(8.0f, Math.min(w, h) * 0.23f);
        drawArtDecoCornerFret(geo, x + 1.5f, cy + 1.5f, 1.0f, 1.0f, fret, 0.75f, rule);
        drawArtDecoCornerFret(geo, x + w - 1.5f, cy + 1.5f, -1.0f, 1.0f, fret, 0.75f, rule);
        drawArtDecoCornerFret(geo, x + 1.5f, cy + h - 1.5f, 1.0f, -1.0f, fret, 0.75f, rule);
        drawArtDecoCornerFret(geo, x + w - 1.5f, cy + h - 1.5f, -1.0f, -1.0f, fret, 0.75f, rule);
        geo.end();

        float iconScale = h >= 34.0f ? 1.25f : 1.0f;
        float iconBox = 16.0f * iconScale;
        float ix = x + 7.5f;
        float iy = cy + (h - iconBox) * 0.5f;
        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            g.pose().pushPose();
            try {
                g.pose().translate(ix, iy, 0.0f);
                g.pose().scale(iconScale, iconScale, 1.0f);
                g.renderItem(stack, 0, 0);
                g.renderItemDecorations(font, stack, 0, 0);
            } finally {
                g.pose().popPose();
            }
        }

        int tx = Math.round(ix + iconBox + 6.5f);
        int badgeW = badgeRight != null ? font.width(badgeRight) + 6 : 0;
        int maxW = Math.max(18, Math.round(x + w - 6.0f) - tx - badgeW);
        Component name = stack != null ? stack.getHoverName() : Component.empty();
        Component plainName = Component.literal(name.getString());
        float nameY = subtitle != null ? cy + (h - 18.0f) * 0.5f : cy + (h - 8.0f) * 0.5f;
        text(g, font, TicketArt.fit(font, plainName, maxW), tx, nameY, a(PAPER_INK_TITLE, alpha), false);

        if (subtitle != null) {
            float sc = TicketArt.crisp(0.75f);
            scaled(g, font, TicketArt.fit(font, subtitle, maxW / sc), tx, nameY + 10.0f, sc,
                    a(PAPER_INK_MUTED, alpha), false);
        }
        if (badgeRight != null) {
            float bScale = TicketArt.crisp(0.85f);
            float bx = x + w - 6.5f - font.width(badgeRight) * bScale;
            int baseVertexCol = richStyledBadge ? a(0xFFFFFFFF, alpha) : a(0xFF8E3024, alpha);
            scaled(g, font, badgeRight, bx, cy + (h - 7.0f) * 0.5f, bScale, baseVertexCol, false);
        }
    }

    /**
     * 绘制概念图右页底部的「联排齿孔撕票式补给存根条」（多格车票副券以竖向打孔虚线与半圆缺口相连）。
     */
    static void drawPerforatedCouponStrip(GuiGraphics g, Font font, List<CouponStub> stubs,
                                          float x, float y, float w, float h,
                                          int hoveredIdx, float alpha) {
        if (stubs == null || stubs.isEmpty() || alpha <= 0.01f || w <= 24.0f || h <= 14.0f) return;
        int n = stubs.size();
        float segW = w / n;
        float notchR = 2.2f;

        GuiGeo geo = GuiGeo.begin(g);
        geo.rect(x + 1.0f, y + 1.4f, x + w + 1.0f, y + h + 1.4f, a(0xFF4A3618, 0.18f * alpha));
        geo.rectV(x, y, x + w, y + h, a(PAPER_CARD_TOP, alpha), a(0xFFE5D4B0, alpha));
        geo.rectOutline(x, y, x + w, y + h, 0.78f, a(PAPER_RULE, 0.88f * alpha));

        geo.disc(x, y + h * 0.5f, notchR, a(PAPER_CREAM, alpha));
        geo.arc(x, y + h * 0.5f, notchR - 0.35f, notchR + 0.35f, 1.0f, -Mth.HALF_PI, Mth.HALF_PI,
                a(PAPER_RULE, 0.88f * alpha), a(PAPER_RULE, 0.88f * alpha));
        geo.disc(x + w, y + h * 0.5f, notchR, a(PAPER_CREAM, alpha));
        geo.arc(x + w, y + h * 0.5f, notchR - 0.35f, notchR + 0.35f, 1.0f, Mth.HALF_PI, Mth.PI + Mth.HALF_PI,
                a(PAPER_RULE, 0.88f * alpha), a(PAPER_RULE, 0.88f * alpha));

        for (int i = 0; i < n; i++) {
            float sx0 = x + i * segW;
            float sx1 = sx0 + segW;
            boolean hov = i == hoveredIdx;
            if (hov) {
                geo.rect(sx0 + 1.0f, y + 1.0f, sx1 - 1.0f, y + h - 1.0f, a(0xFFFFFBF0, 0.65f * alpha));
            }
            int frameCol = a(hov ? BRASS_DARK : PAPER_RULE, (hov ? 0.92f : 0.68f) * alpha);
            geo.rectOutline(sx0 + 2.6f, y + 2.4f, sx1 - 2.6f, y + h - 2.4f, 0.6f, frameCol);

            if (i > 0) {
                for (float dy = y + notchR + 1.6f; dy < y + h - notchR - 1.6f; dy += 2.6f) {
                    geo.disc(sx0, dy, 0.58f, a(PAPER_INK_MUTED, 0.85f * alpha));
                }
                geo.disc(sx0, y, notchR, a(PAPER_CREAM, alpha));
                geo.arc(sx0, y, notchR - 0.35f, notchR + 0.35f, 1.0f, 0.0f, Mth.PI, frameCol, frameCol);
                geo.disc(sx0, y + h, notchR, a(PAPER_CREAM, alpha));
                geo.arc(sx0, y + h, notchR - 0.35f, notchR + 0.35f, 1.0f, Mth.PI, Mth.TWO_PI, frameCol, frameCol);
            }
        }
        geo.end();

        for (int i = 0; i < n; i++) {
            CouponStub stub = stubs.get(i);
            float sx0 = x + i * segW;
            if (stub.stack() != null && !stub.stack().isEmpty() && alpha > 0.35f) {
                float is = 0.82f;
                g.pose().pushPose();
                try {
                    g.pose().translate(sx0 + 5.0f, y + (h - 16.0f * is) * 0.5f, 0.0f);
                    g.pose().scale(is, is, 1.0f);
                    g.renderItem(stub.stack(), 0, 0);
                } finally {
                    g.pose().popPose();
                }
            }
            float tx = sx0 + 20.0f;
            int avail = Math.max(12, Math.round(segW - 24.0f));
            float codeSc = TicketArt.crispAscii(0.5f);
            scaled(g, font, oswald(stub.code()), tx, y + 3.8f, codeSc, a(PAPER_INK_MUTED, 0.9f * alpha), false);
            float lblSc = TicketArt.crisp(0.78f);
            int lblCol = stub.richStyledLabel()
                    ? a(0xFFFFFFFF, alpha)
                    : a(i == hoveredIdx ? POSTMARK_RED : PAPER_INK_TITLE, alpha);
            Component lbl = stub.richStyledLabel() ? stub.label() : TicketArt.fit(font, stub.label(), avail / lblSc);
            scaled(g, font, lbl, tx, y + h - 10.5f, lblSc, lblCol, false);
        }
    }

    /**
     * 商店页签专用的「列车餐车 / 军火补给撕票卡片」（与局内 {@link TicketShopRenderer} 同源打通）。
     */
    static void drawSupplyTearTicket(GuiGraphics g, Font font, ItemStack stack, int slotIndex,
                                     Component priceComp, float x, float y, float w, float h,
                                     float hover, float alpha) {
        if (alpha <= 0.01f || w <= 30.0f || h <= 18.0f) return;
        float stubX = x + Math.round(w * 0.72f);
        float notchR = 2.4f;
        float lift = hover * 0.8f;
        float cy = y - lift;

        GuiGeo geo = GuiGeo.begin(g);
        geo.rect(x + 1.2f, cy + 1.6f, x + w + 1.2f, cy + h + 1.6f, a(0xFF3E2C12, (0.18f + 0.10f * hover) * alpha));
        float[] poly = RailArt.chamfer(x, cy, w, h, 2.2f);
        geo.convexV(poly, cy, cy + h,
                a(mix(PAPER_CARD_TOP, 0xFFFFFDF6, hover * 0.6f), alpha),
                a(0xFFE6D5B0, alpha));
        geo.quad(stubX, cy + 0.8f, a(hover > 0.2f ? 0xFF2D4B8E : 0xFF243D78, alpha),
                stubX, cy + h - 0.8f, a(0xFF132352, alpha),
                x + w - 0.8f, cy + h - 0.8f, a(0xFF132352, alpha),
                x + w - 0.8f, cy + 0.8f, a(hover > 0.2f ? 0xFF2D4B8E : 0xFF243D78, alpha));

        int trim = a(mix(PAPER_RULE, BRASS_BRIGHT, hover * 0.5f), 0.88f * alpha);
        geo.rectOutline(x + 2.0f, cy + 2.0f, stubX - 2.2f, cy + h - 2.0f, 0.65f, trim);
        geo.rectOutline(stubX + 2.2f, cy + 2.0f, x + w - 2.0f, cy + h - 2.0f, 0.65f, a(BRASS_BRIGHT, 0.78f * alpha));

        for (float dy = cy + notchR + 1.5f; dy < cy + h - notchR - 1.5f; dy += 3.0f) {
            geo.rect(stubX - 0.5f, dy, stubX + 0.5f, dy + 1.5f, a(BRASS_HI, 0.85f * alpha));
        }
        geo.disc(stubX, cy, notchR, a(PAPER_CREAM, alpha));
        geo.disc(stubX, cy + h, notchR, a(PAPER_CREAM, alpha));
        geo.outline(poly, 0.7f, a(0xFF6B532C, 0.80f * alpha));
        geo.end();

        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            g.renderItem(stack, Math.round(x + 6.0f), Math.round(cy + (h - 16.0f) * 0.5f));
            g.renderItemDecorations(font, stack, Math.round(x + 6.0f), Math.round(cy + (h - 16.0f) * 0.5f));
        }

        int tx = Math.round(x + 26.0f);
        int maxW = Math.max(16, Math.round(stubX - 4.0f) - tx);
        Component name = stack != null ? Component.literal(stack.getHoverName().getString()) : Component.empty();
        text(g, font, TicketArt.fit(font, name, maxW), tx, cy + 4.5f, a(PAPER_INK_TITLE, alpha), false);

        Component slotHint = Component.translatable("screen.habitrain_core.role_archive.shop_slot", slotIndex + 1);
        float sc = TicketArt.crisp(0.72f);
        scaled(g, font, TicketArt.fit(font, slotHint, maxW / sc), tx, cy + 15.5f, sc,
                a(PAPER_INK_MUTED, alpha), false);

        float stubCx = (stubX + x + w) * 0.5f;
        float tiny = TicketArt.crispAscii(0.5f);
        Component stubNo = oswald(String.format(Locale.ROOT, "NO.%02d", slotIndex + 1));
        scaled(g, font, stubNo, stubCx - font.width(stubNo) * tiny * 0.5f, cy + 4.2f, tiny,
                a(0xFFA3B4DA, 0.9f * alpha), false);

        float stubW = x + w - stubX - 6.0f;
        float pScale = Math.min(TicketArt.crisp(0.85f), stubW / Math.max(1, font.width(priceComp)));
        pScale = Math.max(0.55f, pScale);
        scaled(g, font, priceComp, stubCx - font.width(priceComp) * pScale * 0.5f, cy + h - 11.5f, pScale,
                a(0xFFFFFFFF, alpha), false);
    }

    // ==================== 10. 通用黄铜铭牌按钮、分割线与终止印记 ====================

    static void drawBrassPlateButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                     @Nullable Component label, float hover, int accent,
                                     float alpha, boolean primary) {
        if (alpha <= 0.01f || w <= 2 || h <= 2) return;
        GuiGeo geo = GuiGeo.begin(g);
        float[] poly = RailArt.chamfer(x, y, w, h, 2.2f);
        int top = primary
                ? mix(BRASS_BRIGHT, BRASS_HI, 0.35f + 0.45f * hover)
                : mix(0xFF1A2A4A, 0xFF283E69, hover);
        int bot = primary
                ? mix(BRASS_DARK, BRASS_MID, hover * 0.5f)
                : mix(0xFF0E172B, 0xFF182847, hover);
        int rim = primary ? BRASS_HI : mix(BRASS_MID, BRASS_HI, hover);
        geo.convexV(poly, y, y + h, a(top, 0.96f * alpha), a(bot, 0.98f * alpha));
        geo.outline(poly, 0.8f, a(rim, (0.78f + 0.22f * hover) * alpha));
        if (w >= 28) {
            geo.disc(x + 3.2f, y + h * 0.5f, 0.8f, a(rim, 0.7f * alpha));
            geo.disc(x + w - 3.2f, y + h * 0.5f, 0.8f, a(rim, 0.7f * alpha));
        }
        geo.end();
        if (label != null) {
            int col = primary ? PAPER_INK_TITLE : mix(INK_SOFT, BRASS_HI, hover * 0.7f);
            centered(g, font, TicketArt.fit(font, label, w - 8),
                    x + w * 0.5f, y + (h - 8) / 2.0f, a(col, alpha), false);
        }
    }

    static void glassPanel(GuiGeo geo, float x, float y, float w, float h, float cutTL, float cutBR,
                           int topBg, int bottomBg, int borderCol, float borderWidth, float specularAlpha) {
        if (w <= 1.0f || h <= 1.0f) return;
        float[] poly = bevelPolygon(x, y, w, h, cutTL, cutBR);
        geo.convexV(poly, y, y + h, topBg, bottomBg);
        if (((borderCol >>> 24) & 0xFF) > 0 && borderWidth > 0.05f) {
            geo.outline(poly, borderWidth, borderCol);
        }
    }

    static void glassPill(GuiGeo geo, float x, float y, float w, float h, float cut,
                          int topBg, int bottomBg, int borderCol, float borderWidth) {
        if (w <= 1.0f || h <= 1.0f) return;
        float[] poly = pillPolygon(x, y, w, h, cut);
        geo.convexV(poly, y, y + h, topBg, bottomBg);
        if (((borderCol >>> 24) & 0xFF) > 0 && borderWidth > 0.05f) {
            geo.outline(poly, borderWidth, borderCol);
        }
    }

    static void brassRule(GuiGeo geo, float x0, float x1, float y, int color, float alpha, boolean withDiamond) {
        if (x1 - x0 < 2.0f || alpha <= 0.01f) return;
        int c = a(color, alpha);
        if (withDiamond && x1 - x0 > 24.0f) {
            float mid = (x0 + x1) * 0.5f;
            geo.line(x0, y, mid - 4.0f, y, 0.75f, c);
            geo.line(mid + 4.0f, y, x1, y, 0.75f, c);
            geo.diamond(mid, y, 2.0f, 1.5f, c);
        } else {
            geo.line(x0, y, x1, y, 0.75f, c);
        }
    }

    static void endMark(GuiGeo geo, float cx, float cy, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        int c = a(PAPER_RULE, 0.65f * alpha);
        geo.line(cx - 38.0f, cy, cx - 7.0f, cy, 0.65f, c);
        geo.line(cx + 7.0f, cy, cx + 38.0f, cy, 0.65f, c);
        geo.diamondOutline(cx, cy, 3.0f, 2.2f, 0.7f, a(accent, 0.85f * alpha));
        geo.disc(cx, cy, 1.0f, a(accent, 0.85f * alpha));
    }

    // ==================== 11. 阵营像素标识贴图与非角色徽记渲染 ====================

    static void factionEmblem(GuiGraphics g, @Nullable ResourceLocation spriteId,
                              @Nullable ResourceLocation fallbackPng,
                              float cx, float cy, float targetHeight, float alpha) {
        if (alpha <= 0.01f || targetHeight <= 1.0f || (spriteId == null && fallbackPng == null)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        float clampedAlpha = clamp01(alpha);
        float scale = targetHeight / FACTION_NATIVE_H;
        float drawW = FACTION_NATIVE_W * scale;
        float drawH = FACTION_NATIVE_H * scale;
        float x0 = cx - drawW * 0.5f;
        float y0 = cy - drawH * 0.5f;

        TextureAtlasSprite sprite = spriteId != null ? mc.getGuiSprites().getSprite(spriteId) : null;
        boolean validSprite = sprite != null
                && !MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name());

        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            if (validSprite) {
                g.pose().pushPose();
                try {
                    g.pose().translate(x0, y0, 0.0f);
                    g.pose().scale(scale, scale, 1.0f);
                    g.blit(0, 0, 0, 14, 17, sprite, 1.0f, 1.0f, 1.0f, clampedAlpha);
                    g.flush();
                } finally {
                    g.pose().popPose();
                }
            } else if (fallbackPng != null) {
                blitTexturedQuad(g, fallbackPng, x0, y0, x0 + drawW, y0 + drawH, clampedAlpha);
            }
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
        }
    }

    static void blitTexturedQuad(GuiGraphics g, ResourceLocation tex,
                                 float x0, float y0, float x1, float y1, float alpha) {
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        Matrix4f pose = g.pose().last().pose();
        int col = a(0xFFFFFFFF, alpha);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        buf.addVertex(pose, x0, y0, 0.0f).setUv(0.0f, 0.0f).setColor(col);
        buf.addVertex(pose, x0, y1, 0.0f).setUv(0.0f, 1.0f).setColor(col);
        buf.addVertex(pose, x1, y1, 0.0f).setUv(1.0f, 1.0f).setColor(col);
        buf.addVertex(pose, x1, y0, 0.0f).setUv(1.0f, 0.0f).setColor(col);
        MeshData mesh = buf.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
    }

    static void modifierSigil(GuiGeo geo, float cx, float cy, float r, SREModifier mod, int accent, float alpha) {
        if (alpha <= 0.01f || r < 2.0f) return;
        geo.ring(cx, cy, r * 0.68f, r * 0.80f, a(accent, 0.85f * alpha));
        geo.diamondOutline(cx, cy, r * 0.92f, r * 0.92f, 0.8f, a(BRASS_BRIGHT, 0.9f * alpha));
        int coreCol = mod.killerOnly ? POSTMARK_RED : (mod.civilianOnly ? EMERALD : BRASS_HI);
        geo.diamond(cx, cy, r * 0.30f, r * 0.30f, a(coreCol, alpha));
    }

    static void entryAvatar(GuiGraphics g, @Nullable Object entry, float cx, float cy,
                            float targetSpriteH, float scaleMul, float alpha) {
        if (entry == null || alpha <= 0.01f) return;
        ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
        if (!sig.isEmpty() && alpha > 0.40f) {
            float itemScale = Math.max(0.75f, (targetSpriteH / 17.0f) * 0.92f) * scaleMul;
            g.pose().pushPose();
            try {
                g.pose().translate(cx - 8.0f * itemScale, cy - 8.0f * itemScale, 0.0f);
                g.pose().scale(itemScale, itemScale, 1.0f);
                g.renderItem(sig, 0, 0);
            } finally {
                g.pose().popPose();
            }
            return;
        }
        if (entry instanceof SRERole) {
            factionEmblem(g,
                    RoleArchiveCatalog.factionSpriteFor(entry),
                    RoleArchiveCatalog.factionTextureFor(entry),
                    cx, cy, targetSpriteH * scaleMul, alpha);
            return;
        }
        if (entry instanceof Item || entry instanceof AreasSettings) {
            if (alpha > 0.45f) {
                ItemStack stack = entry instanceof Item item
                        ? item.getDefaultInstance()
                        : Items.FILLED_MAP.getDefaultInstance();
                float itemScale = Math.max(0.85f, (targetSpriteH / 17.0f) * 0.95f) * scaleMul;
                g.pose().pushPose();
                try {
                    g.pose().translate(cx - 8.0f * itemScale, cy - 8.0f * itemScale, 0.0f);
                    g.pose().scale(itemScale, itemScale, 1.0f);
                    g.renderItem(stack, 0, 0);
                } finally {
                    g.pose().popPose();
                }
            }
            return;
        }
        if (entry instanceof SREModifier mod) {
            GuiGeo geo = GuiGeo.begin(g);
            modifierSigil(geo, cx, cy, targetSpriteH * 0.48f * scaleMul, mod,
                    RoleArchiveCatalog.waxColorOnPaper(mod), alpha);
            geo.end();
        }
    }

    static void categoryGlyph(GuiGeo geo, String id, float cx, float cy, float size, int color) {
        float s = size;
        switch (id) {
            case "all" -> {
                geo.diamondOutline(cx, cy, s * 0.95f, s * 0.95f, 0.85f, color);
                geo.diamond(cx, cy, s * 0.42f, s * 0.42f, color);
            }
            case "modifier" -> {
                geo.ring(cx, cy, s * 0.56f, s * 0.78f, color);
                geo.diamond(cx, cy, s * 0.36f, s * 0.95f, color);
                geo.diamond(cx, cy, s * 0.95f, s * 0.36f, color);
            }
            case "item" -> {
                geo.rectOutline(cx - s * 0.78f, cy - s * 0.55f, cx + s * 0.78f, cy + s * 0.75f, 0.85f, color);
                geo.line(cx - s * 0.38f, cy - s * 0.55f, cx - s * 0.38f, cy - s * 0.85f, 0.8f, color);
                geo.line(cx + s * 0.38f, cy - s * 0.55f, cx + s * 0.38f, cy - s * 0.85f, 0.8f, color);
                geo.line(cx - s * 0.38f, cy - s * 0.85f, cx + s * 0.38f, cy - s * 0.85f, 0.8f, color);
            }
            default -> {
                geo.diamondOutline(cx, cy, s * 0.9f, s * 0.9f, 0.9f, color);
                geo.disc(cx, cy, s * 0.28f, color);
            }
        }
    }

    // ==================== 12. 文字辅助 ====================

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

    static void tracked(GuiGraphics g, Font font, String text, float x, float y, float scale, int color) {
        if (!textVisible(color) || text == null || text.isEmpty()) return;
        TicketArt.drawTrackedLeft(g, font, text, x, y, scale, color);
    }

    static float trackedWidth(Font font, String text, float scale) {
        return TicketArt.trackedWidth(font, text, scale);
    }
}
