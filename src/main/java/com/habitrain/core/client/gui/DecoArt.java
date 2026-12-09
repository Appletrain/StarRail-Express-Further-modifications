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

/** 在卷宗几何表面绘制纸张、皮革与受光铜件，并叠加实时角色和物品内容。 */
@Environment(EnvType.CLIENT)
final class DecoArt {

    // ==================== 1. 设计令牌：午夜摩洛哥皮革 · 古董拉丝黄铜 · 棉浆票纸 · 深棕钢笔油墨 ====================

    static final int VOID_0 = 0xFF070C18;
    static final int VOID_1 = 0xFF0B1326;
    static final int SLATE_0 = 0xFF0E1830;
    static final int SLATE_1 = 0xFF13213D;
    static final int SLATE_2 = 0xFF182A4B;
    static final int SLATE_3 = 0xFF20355C;
    static final int SLATE_4 = 0xFF2B4473;

    static final int LEDGER_LIT = 0xFF1E2F4C;
    static final int LEDGER_BASE = 0xFF131F35;
    static final int LEDGER_DEEP = 0xFF0A1120;
    static final int LEDGER_POCKET = 0xFF162540;
    static final int LEDGER_GROOVE = 0xFF060B15;
    static final int LEDGER_STITCH = 0xFFB89860;

    // 古董拉丝黄铜（Orient Antiqued Brass）
    static final int BRASS_HI = 0xFFF5DC9B;
    static final int BRASS_BRIGHT = 0xFFD8AF60;
    static final int BRASS_MID = 0xFFB58C43;
    static final int BRASS_DARK = 0xFF755726;
    static final int BRASS_SHADOW = 0xFF3E2C10;

    static final int EDGE_SUBTLE = 0xFF4A3B22;
    static final int EDGE_CRISP = 0xFF8C6E3B;
    static final int EDGE_BRIGHT = 0xFFD0A658;
    static final int SPECULAR = 0xFFF4D894;

    static final int CYAN = 0xFFD0A658;
    static final int CYAN_SOFT = 0xFFE6C98A;
    static final int VIOLET = 0xFF7D4378;
    static final int EMERALD = 0xFF2E7D5B;
    static final int CORAL = 0xFFB83228;
    static final int CORAL_DEEP = 0xFF4A151B;
    static final int AMBER = 0xFFC68B34;

    // 深色皮革上的香槟暖白字色
    static final int INK_BRIGHT = 0xFFF4EAD2;
    static final int INK_SOFT = 0xFFD4C5A3;
    static final int INK_MUTED = 0xFF9E8E72;
    static final int INK_FAINT = 0xFF665A47;

    // 象牙棉浆档案纸（0xFFF4EAD2）与深棕钢笔印刷油墨（0xFF2A2114）
    static final int PAPER_TOP = 0xFFF8F0DD;
    static final int PAPER_CREAM = 0xFFF4EAD2;
    static final int PAPER_BOT = 0xFFE5D7B9;
    static final int PAPER_BACK_1 = 0xFFDFCCA7;
    static final int PAPER_BACK_2 = 0xFFC8B38B;
    static final int PAPER_CARD_TOP = 0xFFF6ECDA;
    static final int PAPER_CARD_BOT = 0xFFE4D5B7;
    static final int PAPER_TINT = 0xFFE6D8BC;

    static final int PAPER_INK_TITLE = 0xFF20170D;
    static final int PAPER_INK_BODY = 0xFF2A2114;
    static final int PAPER_INK_SEPIA = 0xFF564328;
    static final int PAPER_INK_MUTED = 0xFF786240;
    static final int PAPER_INK_FAINT = 0xFF9E8762;
    static final int PAPER_RULE = 0xFF826538;
    static final int PAPER_RULE_SOFT = 0x66826538;

    // 普尔曼勃艮第红车票与头等金票字色
    static final int BURGUNDY_TOP = 0xFF783136;
    static final int BURGUNDY_BOT = 0xFF501D22;
    static final int BURGUNDY_TRIM = 0xFFDAB268;
    static final int BURGUNDY_INK = 0xFFF8ECDC;
    static final int BURGUNDY_SUB = 0xFFE2BDC0;

    static final int GOLD_TICKET_TOP = 0xFFF8ECD0;
    static final int GOLD_TICKET_BOT = 0xFFE0C692;
    static final int GOLD_TICKET_TRIM = 0xFF865E22;

    static final int POSTMARK_RED = 0xFFA83026;
    static final int STAMP_STEEL = 0xFF23476E;

    static final ResourceLocation FONT_OSWALD =
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "replay_ui");
    static final ResourceLocation FONT_BEBAS =
            ResourceLocation.fromNamespaceAndPath("habitrain_core", "replay_big");

    private static final int MIN_TEXT_ALPHA = 6;

    static final float FACTION_NATIVE_W = 14.0f;
    static final float FACTION_NATIVE_H = 17.0f;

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

    static float easeInOutQuart(float t) {
        float x = clamp01(t);
        return x < 0.5f ? 8.0f * x * x * x * x
                : 1.0f - (float) Math.pow(-2.0f * x + 2.0f, 4.0) * 0.5f;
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

    static Component priceWithGoldCoin(int price, int numberRgb) {
        MutableComponent out = Component.empty();
        out.append(Component.literal(String.valueOf(price))
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(numberRgb & 0x00FFFFFF)).withBold(true)));
        out.append(Component.literal(" \uE781")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xFFFFFF))));
        return out;
    }

    // ==================== 3. 第一层：PBR 摩洛哥细纹皮革双开台账 + 立体车缝书脊 + 四向受光铸造黄铜包角 ====================

    static void drawOpenLedger(GuiGraphics g, float x, float y, float w, float h,
                               float spineX, float alpha, boolean lightweight) {
        if (w <= 4.0f || h <= 4.0f || alpha <= 0.01f) return;

        // 1) 台账投在胡桃木桌面上的多层台灯定向偏移软阴影 + 加厚摩洛哥皮革书壳立体厚度边（强化远/中/前景三层景深）
        float dirX = Mth.clamp(ArchiveMaterial.beamDirX(), 0.20f, 0.96f);
        float dirY = Mth.clamp(ArchiveMaterial.beamDirY(), 0.20f, 0.96f);
        GuiGeo shGeo = GuiGeo.begin(g);
        for (int i = 7; i >= 1; i--) {
            float sp = i * 3.2f;
            float offX = dirX * (2.2f + i * 1.35f);
            float offY = dirY * (2.6f + i * 1.55f);
            float[] sh = RailArt.chamfer(x - sp * 0.16f + offX, y - sp * 0.12f + offY,
                    w + sp * 0.78f, h + sp * 0.76f, 5.5f + sp * 0.36f);
            float layerA = (0.145f - i * 0.012f) * alpha;
            shGeo.convexV(sh, y, y + h + sp, a(0xFF040201, layerA * 0.78f), a(0xFF020100, layerA * 1.25f));
        }
        // 加厚皮革精装书壳底缘与右缘立体厚度切面
        float[] thickEdge = RailArt.chamfer(x + 1.5f, y + 2.2f, w + 2.2f, h + 2.8f, 3.8f);
        shGeo.convexV(thickEdge, y, y + h + 3.0f, a(0xFF09101E, 0.94f * alpha), a(0xFF050811, 0.96f * alpha));
        shGeo.end();

        // 2) 高清摩洛哥小牛皮双开封套（带实时左上台灯凹凸颗粒受光与蜡线车缝针孔）
        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_BOARD, x, y, w, h, 0.82f, 0.0f, alpha);

        // 3) 中央对开立体圆柱皮革书脊、横箍、双排竖向车缝线与书沟环境遮蔽
        if (spineX > x + 40.0f && spineX < x + w - 40.0f) {
            float spineW = 26.0f;
            ArchiveMaterial.lit(g, ArchiveMaterial.LEDGER_SPINE,
                    spineX - spineW * 0.5f, y + 1.5f, spineW, h - 3.0f,
                    0.80f, 0.0f, alpha);
        }

        // 4) 四枚程序化 3D 斜接铸造东方黄铜 L 型包角（带圆顶铆钉与真实三维法线受光）
        float cSize = 23.5f;
        float ov = 1.4f;
        ArchiveHardware3D.drawCornerBracket(g, 0, x - ov, y - ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 1, x + w - cSize + ov, y - ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 2, x - ov, y + h - cSize + ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 3, x + w - cSize + ov, y + h - cSize + ov, cSize, alpha);
    }

    // ==================== 4. 左栏：烫金回纹皮革竖向护封带 + 程序化 3D 镂空黄铜书签 + 顶层双铆钉竖向铜夹扣 ====================

    /**
     * 绘制左栏展开态摩洛哥皮革竖向护封压带与右缘中央程序化 3D 三阶梯黄铜三角搭扣。
     */
    static void drawLeatherSpinePocket(GuiGraphics g, float x, float y, float w, float h,
                                       float unlatchProgress, float claspHover, float alpha) {
        if (w <= 4.0f || h <= 4.0f || alpha <= 0.01f) return;

        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_BOARD, x, y, w + 4, h, 0.78f, 0, alpha);

        float claspW = 15.5f;
        float claspH = 27.0f;
        float claspX = x + w - 1.5f;
        float claspY = y + h * 0.50f - claspH * 0.5f;
        ArchiveHardware3D.drawSteppedClasp(g, claspX, claspY, claspW, claspH, unlatchProgress, claspHover, alpha);
    }

    /**
     * 在左栏收起态（经典双开台账态）1:1 复刻图1：
     * 1) 探出皮套左缘至胡桃木桌面上的 5 种异形程序化 3D 冲压/镂空拉丝黄铜书签 + 选中阵营的深蓝罗纹燕尾丝带；
     * 2) 皮套内部左侧的罗纹装订带与 24K 烫金希腊回纹竖向摩洛哥皮革护封压带；
     * 3) 压在皮革装订带左缘顶层的程序化 3D 双铆钉竖向弧面黄铜压扣 + 右缘中央程序化 3D 三阶梯黄铜三角搭扣！
     */
    static void drawCollapsedSpineStrapWithBookmarks(GuiGraphics g, Font font,
                                                     int strapX, int strapY, int strapW, int strapH,
                                                     int coverLeftX,
                                                     int activeCategoryIdx, float[] tabHovers,
                                                     float strapHover, float unlatchProgress,
                                                     boolean hasFilters, float alpha) {
        if (alpha <= 0.01f || strapW <= 4) return;

        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        float topPad = 23.0f;
        float botPad = 23.0f;
        float availH = Math.max(60.0f, strapH - topPad - botPad);
        float gap = 3.2f;
        float tabH = Mth.clamp((availH - (n - 1) * gap) / n, 11.0f, 18.0f);
        float totalTabsH = n * tabH + (n - 1) * gap;
        float startY = strapY + (strapH - totalTabsH) * 0.5f;
        float protrudeW = 22.0f;

        float clipRowY = startY + Math.min(1, n - 1) * (tabH + gap);

        // 1) 从封套左缘（coverLeftX，避开上下两枚 3D 黄铜包角）探出至胡桃木桌面上的程序化 3D 异形黄铜书签群与深蓝罗纹丝带
        for (int i = 0; i < n; i++) {
            float ry = startY + i * (tabH + gap);
            boolean act = i == activeCategoryIdx;
            float hv = (tabHovers != null && i < tabHovers.length) ? tabHovers[i] : 0.0f;
            if (act) {
                float ribX = coverLeftX - protrudeW - 5.5f;
                ArchiveMaterial.lit(g, ArchiveMaterial.RIBBON_BOOKMARK_ACTIVE,
                        ribX, ry - 1.2f, protrudeW + 16.0f, tabH + 2.4f,
                        0.82f, 0.35f, alpha);
            } else {
                float tx = coverLeftX - protrudeW + 1.5f;
                ArchiveHardware3D.drawBookmarkTab(g, i, tx, ry, protrudeW + 7.5f, tabH, hv, alpha);
            }
            if (i == 1) {
                clipRowY = ry;
            }
        }

        // 2) 封套左封面内侧（保留外圈深蓝摩洛哥皮边与上下 3D 黄铜包角！）的罗纹装订带与 24K 烫金希腊回纹竖向皮革护封压带
        float flapX = coverLeftX + 7.5f;
        float flapY = strapY + 5.5f;
        float flapRight = Math.max(flapX + 18.0f, strapX + strapW + 3.0f);
        float flapW = flapRight - flapX;
        float flapH = strapH - 11.0f;
        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_SPINE_STRAP,
                flapX, flapY, flapW, flapH, 0.80f, strapHover * 0.25f, alpha);

        // 3) 右缘正中央程序化 3D 三阶梯铸造黄铜三角搭扣（1:1 复刻图1护封带右侧中央三角铜扣！）
        float claspW = 14.0f;
        float claspH = 25.0f;
        ArchiveHardware3D.drawSteppedClasp(g,
                flapX + flapW - 1.5f, strapY + strapH * 0.50f - claspH * 0.5f,
                claspW, claspH, unlatchProgress, strapHover, alpha);

        // 4) 顶层程序化 3D 双铆钉弧面弹簧黄铜压扣（压在护封装订带左缘第 2 枚书签处）
        float clipW = 11.0f;
        float clipH = tabH + 8.5f;
        ArchiveHardware3D.drawSpineClip(g,
                flapX - 2.5f, clipRowY - 4.2f, clipW, clipH,
                strapHover * 0.5f, alpha);

        if (hasFilters) {
            float sx = flapX + flapW * 0.62f;
            float sy = strapY + strapH - 16.0f;
            ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL, sx - 4.5f, sy - 4.5f, 9.0f, 9.0f, POSTMARK_RED, alpha);
        }
    }

    /**
     * 展开三栏筛选抽屉时，绘制每行分类的探出式程序化 3D 黄铜书签头 / 深蓝罗纹燕尾丝带与右侧皮革索引槽。
     */
    static void drawExpandedBookmarkRow(GuiGraphics g, float rowX, float rowY, float rowW, float rowH,
                                        float pocketLeftX, int index, boolean active, float hover,
                                        int waxColor, float alpha) {
        if (alpha <= 0.01f || rowW <= 8.0f || rowH <= 6.0f) return;

        float tabW = Math.max(18.0f, pocketLeftX - rowX + 6.0f);
        float ty0 = rowY + 0.4f;
        float th = rowH - 0.8f;

        if (active) {
            ArchiveMaterial.lit(g, ArchiveMaterial.RIBBON_BOOKMARK_ACTIVE,
                    rowX - 5.5f, ty0 - 1.0f, tabW + 8.5f, th + 2.0f,
                    0.82f, 0.35f, alpha);
        } else {
            ArchiveHardware3D.drawBookmarkTab(g, index, rowX, ty0, tabW + 2.5f, th, hover, alpha);
        }

        float bodyX0 = pocketLeftX + 5.0f;
        float bodyX1 = rowX + rowW - 3.0f;
        GuiGeo geo = GuiGeo.begin(g);
        if (active) {
            softChamferBox(geo, bodyX0, ty0 + 0.5f, bodyX1 - bodyX0, th - 1.0f, 2.4f,
                    a(mix(0xFF223659, waxColor, 0.25f), 0.92f * alpha),
                    a(mix(0xFF14223B, waxColor, 0.14f), 0.92f * alpha),
                    a(BRASS_BRIGHT, 0.88f * alpha), alpha);
        } else {
            if (hover > 0.01f) {
                float[] hovPoly = RailArt.chamfer(bodyX0, ty0 + 0.5f, bodyX1 - bodyX0, th - 1.0f, 2.2f);
                int hc = a(mix(0xFF1A2B48, waxColor, 0.16f * hover), (0.30f + 0.38f * hover) * alpha);
                geo.convexV(hovPoly, ty0, ty0 + th, hc, hc);
            }
            taperedHorizQuad(geo, bodyX0 + 2.0f, bodyX1 - 2.0f, ty0 + th, 0.32f,
                    BRASS_DARK, (0.32f + 0.35f * hover) * alpha);
        }
        geo.diamond(bodyX1 - 3.8f, ty0 + th * 0.5f, 1.5f, 1.5f,
                a(waxColor, (active ? 0.95f : 0.52f + 0.35f * hover) * alpha));
        geo.end();

        if (active) {
            ArchiveHardware3D.drawSpineClip(g, pocketLeftX - 3.0f, ty0 - 2.6f, 10.5f, th + 5.2f, 0.35f, alpha);
        }
    }

    // ==================== 5. 左侧角色卡片：PBR 锯齿撕边防伪穿孔火车票 + 45 度阶梯车缝皮革插兜 ====================

    static void drawRosterTicket(GuiGraphics g, Font font, Object entry, int index,
                                 float x, float y, float w, float h,
                                 boolean selected, float hover, float compressRatio,
                                 float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 16.0f || h <= 10.0f) return;

        boolean burgundy = !selected && RoleArchiveCatalog.isPullmanBurgundyTicket(entry);
        boolean disabled = RoleArchiveCatalog.isDisabled(entry);

        ArchiveMaterial ticketTex;
        int inkMain, inkSub;
        if (selected) {
            ticketTex = ArchiveMaterial.TICKET_GOLD_SELECTED;
            inkMain = PAPER_INK_TITLE;
            inkSub = 0xFF684B1C;
        } else if (burgundy) {
            ticketTex = ArchiveMaterial.TICKET_BURGUNDY;
            inkMain = BURGUNDY_INK;
            inkSub = BURGUNDY_SUB;
        } else {
            ticketTex = (index & 1) == 0 ? ArchiveMaterial.TICKET_IVORY_A : ArchiveMaterial.TICKET_IVORY_B;
            inkMain = PAPER_INK_TITLE;
            inkSub = PAPER_INK_SEPIA;
        }

        int variant = Math.abs(index * 7 + RoleArchiveCatalog.entrySeed(entry));
        ArchiveMaterial.litVariant(g, ticketTex, variant, x - 1.5f, y - 1.2f, w + 3.5f, h + 2.8f,
                0.80f, (selected ? 0.20f : hover * 0.35f), alpha);

        float padR = w * (14.0f / 512.0f);
        float stubX = x + w * 0.70f;

        float frameSize = Mth.clamp(h * 0.42f, 12.5f, 19.5f);
        float fx = x + w * 0.105f;
        // 叠压瀑布态下所有车票（含原位烫金选中票）固定保持统一上露区锚点（41.5%），严禁垂直跳变或被下层车票遮挡
        float centerY = y + h * 0.415f;
        float fy = centerY - frameSize * 0.5f;

        // 2) 左侧角色程序化 3D 浮雕标志性代表道具 + 右下角 3D 浮雕火漆阵营小章
        renderEntryMiniPortrait(g, entry, fx + frameSize * 0.5f, fy + frameSize * 0.5f,
                frameSize, selected ? 0.45f : hover, alpha, lightweight);

        // 3) 角色名称与阵营/序列号副标
        float subAlpha = clamp01(1.0f - compressRatio * 1.45f);
        int textLeft = Math.round(fx + frameSize + 4.5f);
        int textMaxW = Math.max(16, Math.round(stubX - 5.5f) - textLeft);

        Component roleName = RoleUtils.getRoleOrModifierOrItemName(entry);
        Component cleanName = Component.literal(roleName.getString())
                .withStyle(selected ? ChatFormatting.BOLD : ChatFormatting.RESET);
        boolean showSub = subAlpha > 0.04f && h >= 26.0f;
        float nameY = centerY - (showSub ? 8.2f : 4.0f);
        text(g, font, TicketArt.fit(font, cleanName, textMaxW), textLeft, nameY,
                a(disabled && !burgundy ? mix(inkMain, PAPER_INK_MUTED, 0.34f) : inkMain, alpha), false);

        if (showSub) {
            Component faction = RoleArchiveCatalog.factionLabel(entry);
            String subPlain = faction.getString().isEmpty()
                    ? RoleUtils.getRoleOrModifierOrItemTypeName(entry).getString()
                    : faction.getString();
            String serial = RoleArchiveCatalog.serialCode(RoleArchiveCatalog.safeIdentifierString(entry));
            String combined = textMaxW >= 72 ? (subPlain + " \u00B7 " + serial) : subPlain;
            float subScale = TicketArt.crisp(0.70f);
            Component fittedSub = TicketArt.fit(font, Component.literal(combined), textMaxW / subScale);
            scaled(g, font, fittedSub, textLeft, nameY + 9.4f, subScale, a(inkSub, alpha * subAlpha), false);
        }

        // 4) 右侧副券票根：编号（避开真实打孔位置） / 干墨橡皮「停运」斜章
        float stubCx = (stubX + (x + w - padR)) * 0.5f;
        if (disabled) {
            g.pose().pushPose();
            try {
                g.pose().translate(stubCx, y + h * 0.52f, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(-14.0f));
                int stampRgb = burgundy ? 0xFFF7C8BA : POSTMARK_RED;
                ArchiveMaterial.tinted(g, ArchiveMaterial.RUBBER_STAMP_FRAME,
                        -11.0f, -5.4f, 22.0f, 10.8f, stampRgb, 0.92f * alpha);
                float sc = TicketArt.crisp(0.62f);
                Component voidTag = Component.translatable("screen.habitrain_core.role_archive.stamp_void_short");
                scaled(g, font, voidTag, -font.width(voidTag) * sc * 0.5f, -3.6f * sc, sc,
                        a(stampRgb, 0.95f * alpha), false);
            } finally {
                g.pose().popPose();
            }
        } else if (h >= 24.0f) {
            String numStr = String.format(Locale.ROOT, "#%02d", index + 1);
            float ns = TicketArt.crispAscii(0.54f);
            Component numComp = oswald(numStr);
            float nw = font.width(numComp) * ns;
            float numY = ((variant & 3) <= 1) ? (y + h * 0.56f) : (y + h * 0.24f);
            scaled(g, font, numComp, stubCx - nw * 0.5f, numY, ns, a(inkSub, 0.90f * alpha), false);
        }
    }

    private static void drawPortrait(GuiGraphics g, ResourceLocation portrait, float cx, float cy,
                                     float halfWidth, float halfHeight, float alpha) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            blitTexturedQuad(g, portrait, cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight, alpha);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    private static void renderEntryMiniPortrait(GuiGraphics g, Object entry, float cx, float cy,
                                                float boxSize, float hover, float alpha, boolean lightweight) {
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float half = (boxSize - 2.2f) * 0.5f;
            drawPortrait(g, custom, cx, cy, half, half, alpha);
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                ArchiveItemModel3D.renderItemSpecimen(g, null, sig, cx, cy,
                        Mth.clamp(boxSize - 1.2f, 11.0f, 18.5f),
                        hover * 0.65f, 1.0f, alpha, false, lightweight);
            } else {
                entryAvatar(g, entry, cx, cy, boxSize * 0.72f, 1.0f, alpha);
            }
        }

        if (entry instanceof SRERole) {
            ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(entry);
            if (sp != null) {
                float bx = cx + boxSize * 0.5f - 1.4f;
                float by = cy + boxSize * 0.5f - 1.4f;
                int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
                ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                        bx - 4.5f, by - 4.5f, 9.0f, 9.0f, wax, alpha);
                factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(entry), bx, by, 5.4f, alpha);
            }
        }
    }

    /** 中栏底部的 45 度阶梯车缝线摩洛哥皮革插兜（自带投向票堆上沿的深邃柔和向上阴影，并承载底部前置主车票，1:1 复刻图1）。 */
    static void drawTicketPocketLip(GuiGraphics g, float x, float bottomY, float w, float pocketH, float alpha) {
        if (alpha <= 0.01f || w <= 10.0f || pocketH <= 8.0f) return;
        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_POCKET_LIP,
                x, bottomY - pocketH + 1.0f, w, pocketH, 0.80f, 0.0f, alpha);
    }

    // ==================== 6. 右栏：三层错落棉浆档案纸 + 程序化 3D 可动铸造黄铜大夹扣 + 邮戳与邮票 ====================

    static void drawDossierStackedSheet(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 12.0f) return;
        ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_SHEET, x - 4, y - 4, w + 8, h + 8,
                0.76f, 0.0f, alpha);
    }

    /**
     * 绘制两段式「抽纸 -> 展开铺平」动效中的棉浆档案纸与随展开归零的柔和折痕阴影。
     *
     * @param foldRatio 折痕强度 {@code [0..1]}（1.0 = 完全折叠车票态，0.0 = 完全展开铺平态）
     */
    static void drawUnfoldingDossierSheet(GuiGraphics g, float x, float y, float w, float h,
                                          float foldRatio, float contactShadowBoost, float alpha) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 10.0f) return;
        if (contactShadowBoost > 0.01f) {
            GuiGeo sh = GuiGeo.begin(g);
            float sp = 2.5f + contactShadowBoost * 4.5f;
            float[] poly = RailArt.chamfer(x + 1.8f, y + 2.4f, w + sp * 0.55f, h + sp * 0.60f, 3.0f);
            sh.convexV(poly, y, y + h + sp,
                    a(0xFF070402, 0.24f * contactShadowBoost * alpha),
                    a(0xFF040201, 0.36f * contactShadowBoost * alpha));
            sh.end();
        }

        ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_SHEET, x - 3.5f, y - 3.5f, w + 7.0f, h + 7.0f,
                0.78f, foldRatio * 0.12f, alpha);

        float creaseA = clamp01(foldRatio) * clamp01(foldRatio) * alpha;
        if (creaseA > 0.008f) {
            GuiGeo fg = GuiGeo.begin(g);
            // 两条横向三折痕柔和阴影与受光高光脊线，随展开平滑归零
            float[] ratios = {0.34f, 0.67f};
            for (float r : ratios) {
                float cy = y + h * r;
                float band = Math.max(2.2f, Math.min(8.5f, h * 0.055f));
                fg.rectV(x + 3.0f, cy - band, x + w - 3.0f, cy,
                        a(0xFF6B5332, 0.0f), a(0xFF564023, 0.26f * creaseA));
                fg.rectV(x + 3.0f, cy, x + w - 3.0f, cy + band * 0.65f,
                        a(0xFFFFF8E8, 0.22f * creaseA), a(0xFFFFF8E8, 0.0f));
            }
            // 中轴竖向折痕微影
            float midX = x + w * 0.50f;
            float vBand = Math.max(2.0f, Math.min(7.5f, w * 0.045f));
            fg.rectH(midX - vBand, y + 3.0f, midX, y + h - 3.0f,
                    a(0xFF5E4728, 0.0f), a(0xFF564023, 0.20f * creaseA));
            fg.rectH(midX, y + 3.0f, midX + vBand * 0.7f, y + h - 3.0f,
                    a(0xFFFFF8E8, 0.16f * creaseA), a(0xFFFFF8E8, 0.0f));
            fg.end();
        }
    }

    /**
     * 绘制卷宗长卷右侧边缘向外探出的纵向阶梯立体索引书签（3D 冲压东方黄铜签 + 激活态阵营火漆烫金罗纹丝带）。
     */
    static void drawRightSectionBookmark(GuiGraphics g, Font font, int index,
                                         float sheetRightX, float y, float baseW, float h,
                                         Component title, int waxColor,
                                         float activeRatio, float hover, float alpha, boolean compact) {
        if (alpha <= 0.01f || baseW <= 8.0f || h <= 8.0f) return;
        float act = clamp01(activeRatio);
        float hv = clamp01(hover);
        float extraOut = act * (compact ? 4.0f : 6.0f);
        float totalW = baseW + extraOut;
        float tuckX = sheetRightX - 2.0f;

        // 1) 底层 3D 冲压/镂空拉丝黄铜实体索引签（带真实台灯 BRDF 高光与投影）
        ArchiveHardware3D.drawRightBookmarkTab(g, index, tuckX, y, baseW, h,
                extraOut, Math.max(hv, act * 0.65f), alpha);

        // 2) 镶嵌在书签表面的烫金罗纹皮革铭牌 / 激活态阵营火漆主题色流光标签
        float insetL = tuckX + 1.5f;
        float insetR = tuckX + totalW + hv * 2.2f - (compact ? 4.2f : 6.2f);
        if (insetR > insetL + 6.0f) {
            GuiGeo geo = GuiGeo.begin(g);
            float padY = compact ? 1.8f : 2.3f;
            float iy0 = y + padY;
            float ih = Math.max(6.0f, h - padY * 2.0f);
            int darkBase = mix(0xFF15223A, waxColor, 0.20f + 0.58f * act);
            int litTop = mix(0xFF213456, mix(waxColor, BRASS_HI, 0.24f), 0.22f + 0.68f * act + 0.16f * hv);
            int rimCol = mix(BRASS_MID, BRASS_HI, 0.35f + 0.65f * Math.max(act, hv));
            softChamferBox(geo, insetL, iy0, insetR - insetL, ih, 2.0f,
                    a(litTop, (0.86f + 0.12f * act) * alpha),
                    a(darkBase, (0.90f + 0.08f * act) * alpha),
                    a(rimCol, (0.68f + 0.28f * Math.max(act, hv)) * alpha), alpha);

            // 激活态左侧火漆金线压边与右侧微菱形火漆高光点
            if (act > 0.04f) {
                geo.rectV(insetL + 0.6f, iy0 + 1.2f, insetL + 2.2f, iy0 + ih - 1.2f,
                        a(BRASS_HI, 0.92f * act * alpha), a(waxColor, 0.88f * act * alpha));
            }
            float pipX = insetR - (compact ? 3.2f : 4.2f);
            float pipY = y + h * 0.5f;
            geo.diamond(pipX, pipY, 1.5f + 0.4f * act, 1.5f + 0.4f * act,
                    a(act > 0.5f ? BRASS_HI : waxColor, (0.65f + 0.35f * Math.max(act, hv)) * alpha));
            geo.end();

            if (act > 0.15f) {
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow((insetL + insetR) * 0.5f, y + h * 0.45f,
                        (insetR - insetL) * 0.58f, ih * 0.72f,
                        mix(waxColor, BRASS_HI, 0.42f), Math.round(28 * act * alpha));
                glow.end();
            }

            float textScale = compact ? TicketArt.crisp(0.68f) : TicketArt.crisp(0.76f);
            float availTextW = Math.max(8.0f, (pipX - 3.0f) - (insetL + 3.6f));
            Component styled = act > 0.55f
                    ? Component.literal(title.getString()).withStyle(ChatFormatting.BOLD)
                    : Component.literal(title.getString());
            Component fitted = TicketArt.fit(font, styled, availTextW / textScale);
            int textCol = act > 0.5f ? 0xFFFFF5DF : mix(INK_SOFT, BRASS_HI, Math.max(hv, act));
            scaled(g, font, fitted, insetL + 3.6f, y + (h - 8.0f * textScale) * 0.5f + 0.3f,
                    textScale, a(textCol, alpha), act > 0.4f);
        }
    }

    static void drawDossierMainSheet(GuiGraphics g, float x, float y, float w, float h,
                                     int seed, float alpha, boolean lightweight) {
        drawDossierStackedSheet(g, x, y, w, h, alpha);
    }

    /**
     * 绘制右栏顶部正中央的「程序化 3D 可动五阶梯放射折扇铸造黄铜大夹扣」（翻阅切换角色时下颌铰链真实张合夹纸）。
     */
    static void drawBrassClipboardClamp(GuiGraphics g, float cx, float sheetTopY, float clampW,
                                        float switchProgress01, float hover, float alpha) {
        if (alpha <= 0.01f || clampW <= 24.0f) return;
        ArchiveHardware3D.drawClipboardClamp(g, cx, sheetTopY, clampW, switchProgress01, hover, alpha);
    }

    /**
     * 绘制右栏详情头部的「模切齿孔邮票角色肖像框 + 程序化 3D 标志性道具 + 右下角 3D 浮雕阵营火漆印章」。
     */
    static void drawRolePostageStamp(GuiGraphics g, Font font, Object entry,
                                     float x, float y, float w, float h,
                                     float hover, float reveal01, float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 12.0f) return;
        StampArt.Ink ink = RoleArchiveCatalog.stampInkFor(entry);
        if (RoleArchiveCatalog.isDisabled(entry)) {
            ink = StampArt.SLATE;
        }

        ArchiveMaterial.lit(g, ArchiveMaterial.POSTAGE_STAMP_FRAME,
                x - 1.8f, y - 1.6f, w + 4.2f, h + 4.2f, 0.70f, 0.0f, alpha);

        float in = Math.max(3.6f, Math.min(w, h) * 0.095f);
        float ix0 = x + in;
        float iy0 = y + in;
        float ix1 = x + w - in;
        float iy1 = y + h - in;
        GuiGeo geo = GuiGeo.begin(g);
        geo.rectV(ix0, iy0, ix1, iy1, a(ink.top(), alpha), a(ink.bottom(), alpha));
        if (!lightweight) {
            for (float ly = iy0 + 1.4f; ly < iy1; ly += 1.7f) {
                geo.rect(ix0, ly, ix1, ly + 0.35f, a(0xFFFFFFFF, 0.075f * alpha));
            }
        }
        int frameCol = a(BRASS_HI, 0.82f * alpha);
        softChamferBox(geo, ix0 + 1.2f, iy0 + 1.2f, (ix1 - ix0) - 2.4f, (iy1 - iy0) - 2.4f, 1.8f,
                0, 0, frameCol, alpha);
        for (int c = 0; c < 4; c++) {
            float dx = (c & 1) == 0 ? ix0 + 2.8f : ix1 - 2.8f;
            float dy = (c & 2) == 0 ? iy0 + 2.8f : iy1 - 2.8f;
            geo.diamond(dx, dy, 0.95f, 0.95f, frameCol);
        }
        geo.end();

        float tiny = TicketArt.crispAscii(0.5f);
        scaled(g, font, oswald("HT"), ix0 + 2.2f, iy0 + 1.8f, tiny, a(StampArt.INK_LIGHT, 0.84f * alpha), false);
        Component denom = oswald("50\u00A2");
        scaled(g, font, denom, ix1 - 2.2f - font.width(denom) * tiny, iy0 + 1.8f, tiny,
                a(StampArt.INK_LIGHT, 0.75f * alpha), false);

        float cx = x + w * 0.5f;
        float cy = y + h * 0.53f;
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float hw = (ix1 - ix0 - 5.0f) * 0.5f;
            float hh = (iy1 - iy0 - 7.0f) * 0.5f;
            drawPortrait(g, custom, cx, cy, hw, hh, alpha);
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                float boxSize = Mth.clamp(Math.min(w, h) * 0.58f, 16.0f, 30.0f);
                ArchiveItemModel3D.renderItemSpecimen(g, null, sig, cx, cy, boxSize,
                        hover, reveal01, alpha, false, lightweight);
            } else {
                entryAvatar(g, entry, cx, cy, (iy1 - iy0) * 0.62f, 1.0f, alpha);
            }
        }

        ResourceLocation factionSp = RoleArchiveCatalog.factionSpriteFor(entry);
        if (factionSp != null) {
            float sealR = Mth.clamp(Math.min(w, h) * 0.23f, 7.5f, 10.6f);
            float sx = x + w - 1.5f;
            float sy = y + h - 2.0f;
            int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
            ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                    sx - sealR * 1.15f, sy - sealR * 1.15f, sealR * 2.3f, sealR * 2.3f, wax, alpha);
            factionEmblem(g, factionSp, RoleArchiveCatalog.factionTextureFor(entry), sx, sy, sealR * 1.22f, alpha);
        }
    }

    /**
     * 绘制档案纸右上角做旧干墨朱红双圈菱星波浪铁路邮戳（1:1 复刻图1右上角红色邮戳）。
     */
    static void drawCircularPostmark(GuiGraphics g, float cx, float cy, float r,
                                     float slamProgress, float alpha, int seed) {
        if (alpha <= 0.02f || r < 6.0f) return;
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.34f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.6f));

        // 将邮戳的圆心对齐到锚点
        float scale = r / 68.0f;
        float drawW = 360.0f * scale;
        float drawH = 180.0f * scale;
        float anchorOffX = 266.0f * scale;
        float anchorOffY = 90.0f * scale;

        g.pose().pushPose();
        try {
            g.pose().translate(cx, cy, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(-2.5f));
            g.pose().scale(impact, impact, 1.0f);
            ArchiveMaterial.draw(g, ArchiveMaterial.POSTMARK_RED,
                    -anchorOffX, -anchorOffY, drawW, drawH, visA * 0.94f);
        } finally {
            g.pose().popPose();
        }
    }

    /** 斜盖斑驳干墨双框橡皮业务印章（{@code [本班次停运]} / {@code [特种乘务]}）。 */
    static void drawAngledStatusStamp(GuiGraphics g, Font font, float cx, float cy,
                                      Component mainLabel, String subCode,
                                      float rotDeg, float slamProgress,
                                      int inkColor, float alpha, int seed) {
        if (alpha <= 0.02f) return;
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.42f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.8f));

        float mainSc = TicketArt.crisp(0.80f);
        float subSc = TicketArt.crispAscii(0.46f);
        Component subComp = oswald(subCode);
        float boxW = Math.max(font.width(mainLabel) * mainSc, font.width(subComp) * subSc) + 16.0f;
        float boxH = 19.5f;

        g.pose().pushPose();
        try {
            g.pose().translate(cx, cy, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
            g.pose().scale(impact, impact, 1.0f);
            ArchiveMaterial.tinted(g, ArchiveMaterial.RUBBER_STAMP_FRAME,
                    -boxW * 0.5f, -boxH * 0.5f, boxW, boxH, inkColor, visA * 0.88f);
            scaled(g, font, mainLabel, -font.width(mainLabel) * mainSc * 0.5f, -boxH * 0.5f + 3.4f,
                    mainSc, a(inkColor, visA * 0.92f), false);
            scaled(g, font, subComp, -font.width(subComp) * subSc * 0.5f, boxH * 0.5f - 7.2f,
                    subSc, a(inkColor, visA * 0.80f), false);
        } finally {
            g.pose().popPose();
        }
    }

    // ==================== 7. 右页 2x2 Art Deco 浮雕道具装裱方卡与底部撕裂残票式补给存根 ====================

    static void drawArtDecoItemCard(GuiGraphics g, Font font, ItemStack stack,
                                    @Nullable Component subtitle, @Nullable Component badgeRight,
                                    boolean richStyledBadge,
                                    float x, float y, float w, float h,
                                    float hover, float reveal01, float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 20.0f || h <= 18.0f) return;
        float lift = hover * 1.2f;
        float cy = y - lift;

        // 1) 厚卡纸博物馆级倒角装裱卡与 Art Deco 双线希腊回纹四角框（受左上台灯空间光照）
        ArchiveMaterial.lit(g, ArchiveMaterial.ITEM_CARD_DECO, x - 1.6f, cy - 1.4f, w + 3.8f, h + 3.8f,
                0.72f, hover * 0.32f, alpha);

        // 2) 程序化 3D 浮雕与可动机构实物道具（带台灯定向投影、金属/玻璃/胡桃木 PBR 高光及悬停 3D 检视旋转）
        boolean specimen = h >= 50.0f;
        float iconScale = specimen ? Mth.clamp((h - 27.0f) / 16.0f, 1.55f, 2.65f)
                : (h >= 32.0f ? 1.24f : 1.02f);
        float iconBox = 16.0f * iconScale;
        float icx = specimen ? x + w * 0.5f : x + 9.0f + iconBox * 0.5f;
        float icy = specimen ? cy + (h - 15.5f) * 0.5f : cy + h * 0.5f;
        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            ArchiveItemModel3D.renderItemSpecimen(g, font, stack, icx, icy, iconBox,
                    hover, reveal01, alpha, true, lightweight);
        }

        // 3) 道具标题、槽位副标与金币价格徽章
        int tx = Math.round(specimen ? x + 9.0f : (icx + iconBox * 0.5f + 7.0f));
        float bScale = TicketArt.crisp(0.85f);
        int badgeW = badgeRight != null ? Math.round(font.width(badgeRight) * bScale) + 13 : 0;
        int maxW = Math.max(18, Math.round(x + w - 8.5f) - tx - badgeW);
        Component name = stack != null ? stack.getHoverName() : Component.empty();
        Component plainName = Component.literal(name.getString()).withStyle(ChatFormatting.BOLD);
        float nameY = specimen ? cy + h - 24.5f : (subtitle != null ? cy + (h - 18.0f) * 0.5f : cy + (h - 8.0f) * 0.5f);
        text(g, font, TicketArt.fit(font, plainName, maxW), tx, nameY, a(PAPER_INK_TITLE, alpha), false);

        if (subtitle != null) {
            float sc = TicketArt.crisp(0.75f);
            scaled(g, font, TicketArt.fit(font, subtitle, maxW / sc), tx, nameY + 10.0f, sc,
                    a(PAPER_INK_MUTED, alpha), false);
        }
        if (badgeRight != null) {
            float bx = x + w - 8.5f - font.width(badgeRight) * bScale;
            int baseVertexCol = richStyledBadge ? a(0xFFFFFFFF, alpha) : a(0xFF8E3024, alpha);
            scaled(g, font, badgeRight, bx, specimen ? nameY : cy + (h - 7.5f) * 0.5f, bScale, baseVertexCol, false);
        }
    }

    /**
     * 绘制图1右页底部的「四联打孔做旧撕裂残票式补给存根条」（带程序化 3D 微型道具与撕口纹理）。
     */
    static void drawPerforatedCouponStrip(GuiGraphics g, Font font, List<CouponStub> stubs,
                                          float x, float y, float w, float h,
                                          int hoveredIdx, float alpha, boolean lightweight) {
        if (stubs == null || stubs.isEmpty() || alpha <= 0.01f || w <= 24.0f || h <= 14.0f) return;

        ArchiveMaterial.lit(g, ArchiveMaterial.COUPON_STRIP_DECO,
                x - 1.5f, y - 1.2f, w + 3.5f, h + 3.0f, 0.72f, 0.0f, alpha);

        int slots = 4;
        float segW = w / slots;
        int actual = Math.min(slots, stubs.size());

        if (hoveredIdx >= 0 && hoveredIdx < actual) {
            GuiGeo hl = GuiGeo.begin(g);
            float hx0 = x + hoveredIdx * segW + 2.5f;
            hl.rect(hx0, y + 2.2f, hx0 + segW - 5.0f, y + h - 2.2f, a(0xFFFFFCF2, 0.42f * alpha));
            hl.end();
        }

        for (int i = 0; i < slots; i++) {
            float sx0 = x + i * segW;
            if (i < actual) {
                CouponStub stub = stubs.get(i);
                boolean hov = (i == hoveredIdx);
                if (stub.stack() != null && !stub.stack().isEmpty() && alpha > 0.35f) {
                    float box = 13.5f;
                    ArchiveItemModel3D.renderItemSpecimen(g, null, stub.stack(),
                            sx0 + 5.0f + box * 0.5f, y + h * 0.5f, box,
                            hov ? 1.0f : 0.0f, 1.0f, alpha, false, lightweight);
                }
                float tx = sx0 + 20.5f;
                int avail = Math.max(12, Math.round(segW - 25.0f));
                float codeSc = TicketArt.crispAscii(0.5f);
                scaled(g, font, oswald(stub.code()), tx, y + 4.0f, codeSc, a(PAPER_INK_MUTED, 0.92f * alpha), false);
                float lblSc = TicketArt.crisp(0.76f);
                int lblCol = stub.richStyledLabel()
                        ? a(0xFFFFFFFF, alpha)
                        : a(hov ? POSTMARK_RED : PAPER_INK_TITLE, alpha);
                Component lbl = stub.richStyledLabel() ? stub.label() : TicketArt.fit(font, stub.label(), avail / lblSc);
                scaled(g, font, lbl, tx, y + h - 10.8f, lblSc, lblCol, false);
            } else {
                float wmSc = TicketArt.crispAscii(0.50f);
                Component wm = oswald(String.format(Locale.ROOT, "STUB-%02d \u00B7 N/A", i + 1));
                float ww = font.width(wm) * wmSc;
                scaled(g, font, wm, sx0 + (segW - ww) * 0.5f, y + (h - 4.5f) * 0.5f, wmSc,
                        a(PAPER_INK_FAINT, 0.62f * alpha), false);
            }
        }
    }

    /** 商店页签专用的打孔补给车票卡片（搭载程序化 3D 浮雕商品模型）。 */
    static void drawSupplyTearTicket(GuiGraphics g, Font font, ItemStack stack, int slotIndex,
                                     Component priceComp, float x, float y, float w, float h,
                                     float hover, float reveal01, float alpha, boolean lightweight) {
        if (alpha <= 0.01f || w <= 30.0f || h <= 18.0f) return;
        float lift = hover * 1.0f;
        float cy = y - lift;

        ArchiveMaterial tex = hover > 0.35f ? ArchiveMaterial.TICKET_GOLD_SELECTED
                : ((slotIndex & 1) == 0 ? ArchiveMaterial.TICKET_IVORY_A : ArchiveMaterial.TICKET_IVORY_B);
        ArchiveMaterial.litVariant(g, tex, slotIndex + 1, x - 1.5f, cy - 1.2f, w + 3.2f, h + 2.6f,
                0.72f, hover * 0.35f, alpha);

        float padL = w * (10.0f / 512.0f);
        float padR = w * (14.0f / 512.0f);
        float stubX = x + w * 0.70f;

        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            ArchiveItemModel3D.renderItemSpecimen(g, font, stack,
                    x + padL + 16.0f, cy + h * 0.5f, 16.5f,
                    hover, reveal01, alpha, true, lightweight);
        }

        int tx = Math.round(x + padL + 29.0f);
        int maxW = Math.max(16, Math.round(stubX - 5.0f) - tx);
        Component name = stack != null
                ? Component.literal(stack.getHoverName().getString()).withStyle(ChatFormatting.BOLD)
                : Component.empty();
        text(g, font, TicketArt.fit(font, name, maxW), tx, cy + 5.0f, a(PAPER_INK_TITLE, alpha), false);

        Component slotHint = Component.translatable("screen.habitrain_core.role_archive.shop_slot", slotIndex + 1);
        float sc = TicketArt.crisp(0.72f);
        scaled(g, font, TicketArt.fit(font, slotHint, maxW / sc), tx, cy + 15.8f, sc,
                a(PAPER_INK_MUTED, alpha), false);

        float stubCx = (stubX + (x + w - padR)) * 0.5f;
        float tiny = TicketArt.crispAscii(0.50f);
        Component stubNo = oswald(String.format(Locale.ROOT, "NO.%02d", slotIndex + 1));
        scaled(g, font, stubNo, stubCx - font.width(stubNo) * tiny * 0.5f, cy + 4.5f, tiny,
                a(PAPER_INK_SEPIA, 0.90f * alpha), false);

        float stubW = (x + w - padR) - stubX - 4.0f;
        float pScale = Math.min(TicketArt.crisp(0.82f), stubW / Math.max(1, font.width(priceComp)));
        pScale = Math.max(0.55f, pScale);
        scaled(g, font, priceComp, stubCx - font.width(priceComp) * pScale * 0.5f, cy + h - 12.0f, pScale,
                a(0xFFFFFFFF, alpha), false);
    }

    // ==================== 8. 程序化 3D 铸造拉丝黄铜珐琅铭牌按钮、分割线与终止印记 ====================

    static void drawBrassPlateButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                     @Nullable Component label, float hover, int accent,
                                     float alpha, boolean primary) {
        if (alpha <= 0.01f || w <= 2 || h <= 2) return;
        ArchiveHardware3D.drawBrassButton3D(g, x, y, w, h, primary, hover, alpha);
        if (label != null) {
            int col = primary ? PAPER_INK_TITLE : mix(INK_BRIGHT, BRASS_HI, hover * 0.85f);
            centered(g, font, TicketArt.fit(font, label, w - 10),
                    x + w * 0.5f, y + (h - 8) / 2.0f - hover * 0.4f, a(col, alpha), !primary);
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

    /**
     * 首尾线宽与透明度双平滑收尖的书法感渐变横线（Tapered Quad + 微晕羽化边），彻底消灭生硬平头截断单线。
     */
    static void taperedHorizQuad(GuiGeo geo, float x0, float x1, float y,
                                 float maxHalfThickness, int rgb, float alpha) {
        float span = x1 - x0;
        if (span < 2.0f || alpha <= 0.008f) return;
        float taper = Math.min(span * 0.24f, Math.max(4.5f, span * 0.14f));
        float xm0 = x0 + taper;
        float xm1 = x1 - taper;
        int cZero = a(rgb, 0.0f);
        int cPeak = a(rgb, alpha);
        int cHalo = a(rgb, alpha * 0.18f);
        float ht = Math.max(0.24f, maxHalfThickness);
        float haloHt = ht + 0.55f;

        // Soft paper-ink capillary feather halo
        geo.quad(x0, y, cZero, xm0, y - haloHt, cHalo, xm0, y + haloHt, cHalo, x0, y, cZero);
        if (xm1 > xm0 + 0.1f) {
            geo.quad(xm0, y - haloHt, cHalo, xm1, y - haloHt, cHalo, xm1, y + haloHt, cHalo, xm0, y + haloHt, cHalo);
        }
        geo.quad(xm1, y - haloHt, cHalo, x1, y, cZero, x1, y, cZero, xm1, y + haloHt, cHalo);

        // Crisp tapered core stroke
        geo.quad(x0, y, cZero, xm0, y - ht, cPeak, xm0, y + ht, cPeak, x0, y, cZero);
        if (xm1 > xm0 + 0.1f) {
            geo.quad(xm0, y - ht, cPeak, xm1, y - ht, cPeak, xm1, y + ht, cPeak, xm0, y + ht, cPeak);
        }
        geo.quad(xm1, y - ht, cPeak, x1, y, cZero, x1, y, cZero, xm1, y + ht, cPeak);
    }

    /**
     * 统一有始有终的柔和古典装饰分割线：
     * <ul>
     *   <li>{@code symmetricCenter == false}：起笔设置精巧双环微菱形锚点，线身采用 Tapered Quad 平滑收尖，尾端配呼应收束止点（Finial）；</li>
     *   <li>{@code symmetricCenter == true}：中央设置双层镂空微菱形与对称星点，两侧翼线平滑收尖渐隐并配微锚点。</li>
     * </ul>
     */
    static void softOrnateRule(GuiGeo geo, float x0, float x1, float y,
                               int lineColor, int accentColor, float alpha, boolean symmetricCenter) {
        float span = x1 - x0;
        if (span < 4.0f || alpha <= 0.01f) return;
        if (symmetricCenter && span > 22.0f) {
            float mid = (x0 + x1) * 0.5f;
            taperedHorizQuad(geo, x0 + 1.5f, mid - 5.2f, y, 0.38f, lineColor, alpha * 0.88f);
            taperedHorizQuad(geo, mid + 5.2f, x1 - 1.5f, y, 0.38f, lineColor, alpha * 0.88f);
            geo.ring(mid, y, 1.85f, 2.55f, a(accentColor, 0.72f * alpha));
            geo.diamond(mid, y, 1.35f, 1.15f, a(accentColor, 0.94f * alpha));
            geo.disc(mid - 4.4f, y, 0.65f, a(lineColor, 0.70f * alpha));
            geo.disc(mid + 4.4f, y, 0.65f, a(lineColor, 0.70f * alpha));
            if (span > 44.0f) {
                geo.diamond(x0 + 2.0f, y, 1.05f, 0.85f, a(lineColor, 0.52f * alpha));
                geo.diamond(x1 - 2.0f, y, 1.05f, 0.85f, a(lineColor, 0.52f * alpha));
            }
            return;
        }

        // Left-to-right editorial rule: twin-ring diamond origin anchor -> tapered stroke -> delicate tail finial
        float ax = x0 + 2.2f;
        geo.ring(ax, y, 1.45f, 2.15f, a(lineColor, 0.62f * alpha));
        geo.diamond(ax, y, 1.20f, 1.20f, a(accentColor, 0.92f * alpha));

        float bodyStart = ax + 3.0f;
        float bodyEnd = x1 - (span > 20.0f ? 3.2f : 0.8f);
        if (bodyEnd > bodyStart + 2.0f) {
            taperedHorizQuad(geo, bodyStart, bodyEnd, y, 0.36f, lineColor, alpha * 0.86f);
        }
        if (span > 20.0f) {
            float fx = x1 - 1.8f;
            geo.diamond(fx, y, 1.25f, 0.95f, a(accentColor, 0.68f * alpha));
            geo.disc(fx - 2.3f, y, 0.55f, a(lineColor, 0.58f * alpha));
        }
    }

    /**
     * 柔和切角/古典内凹扇角框（替代生硬 90 度直角 {@code rectOutline}）。
     */
    static void softChamferBox(GuiGeo geo, float x, float y, float w, float h, float cut,
                               int fillTop, int fillBot, int strokeCol, float alpha) {
        if (w <= 2.0f || h <= 2.0f || alpha <= 0.01f) return;
        float c = Mth.clamp(cut, 0.8f, Math.min(w, h) * 0.38f);
        float[] poly = RailArt.chamfer(x, y, w, h, c);
        if (((fillTop | fillBot) >>> 24) > 0) {
            geo.convexV(poly, y, y + h, fillTop, fillBot);
        }
        if (((strokeCol >>> 24) & 0xFF) > 0) {
            geo.outline(poly, 0.62f, strokeCol);
        }
    }

    static void brassRule(GuiGeo geo, float x0, float x1, float y, int color, float alpha, boolean withDiamond) {
        softOrnateRule(geo, x0, x1, y, color, color, alpha, withDiamond);
    }

    static void endMark(GuiGeo geo, float cx, float cy, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        taperedHorizQuad(geo, cx - 44.0f, cx - 7.5f, cy, 0.36f, PAPER_RULE, 0.68f * alpha);
        taperedHorizQuad(geo, cx + 7.5f, cx + 44.0f, cy, 0.36f, PAPER_RULE, 0.68f * alpha);
        geo.ring(cx, cy, 2.3f, 3.1f, a(accent, 0.72f * alpha));
        geo.diamond(cx, cy, 1.45f, 1.45f, a(accent, 0.90f * alpha));
        geo.disc(cx - 5.8f, cy, 0.65f, a(PAPER_RULE, 0.65f * alpha));
        geo.disc(cx + 5.8f, cy, 0.65f, a(PAPER_RULE, 0.65f * alpha));
    }

    // ==================== 9. 阵营像素标识贴图与非角色徽记渲染 ====================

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

    // ==================== 10. 文字辅助 ====================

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
