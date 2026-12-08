package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * 「星穹棱镜 · 乘员观测台（Astral Prism Observatory）」视觉几何与阵营徽记渲染引擎。
 *
 * <p>彻底摒弃旧版黑漆金箔 Art Deco 阶梯框与首字头像，采用深空靛青磨砂玻璃、冰银冷铂细线、
 * 非对称 45° 精密斜切面、星盘轨道环以及与局内左上角 HUD 完全一致的阵营像素徽记（14:17 原生比例）。</p>
 */
@Environment(EnvType.CLIENT)
final class DecoArt {

    // ==================== 调色板：深空靛青 · 磨砂岩蓝 · 冷铂冰青 ====================

    static final int VOID_0 = 0xFF050811;
    static final int VOID_1 = 0xFF090F1E;
    static final int SLATE_0 = 0xFF0C1425;
    static final int SLATE_1 = 0xFF111C31;
    static final int SLATE_2 = 0xFF172540;
    static final int SLATE_3 = 0xFF1F3154;
    static final int SLATE_4 = 0xFF29406C;

    static final int EDGE_SUBTLE = 0xFF1D2C47;
    static final int EDGE_CRISP = 0xFF324B74;
    static final int EDGE_BRIGHT = 0xFF6E98D1;
    static final int SPECULAR = 0xFFE2F2FF;

    static final int CYAN = 0xFF4BE3F5;
    static final int CYAN_SOFT = 0xFF7CC8FF;
    static final int VIOLET = 0xFFA58BFF;
    static final int EMERALD = 0xFF3CE39D;
    static final int CORAL = 0xFFFF5E78;
    static final int CORAL_DEEP = 0xFF3B1222;
    static final int AMBER = 0xFFFFBE55;

    static final int INK_BRIGHT = 0xFFF2F7FF;
    static final int INK_SOFT = 0xFFB8C9E3;
    static final int INK_MUTED = 0xFF7388A8;
    static final int INK_FAINT = 0xFF435573;

    /** 原版字体在 alpha < 4 时会强制转为不透明，低于此阈值跳过绘制防闪白。 */
    private static final int MIN_TEXT_ALPHA = 6;

    /** 局内左上角阵营标识贴图原生尺寸（14x17）。 */
    static final float FACTION_NATIVE_W = 14.0f;
    static final float FACTION_NATIVE_H = 17.0f;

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

    // ==================== 非对称棱镜斜切面板与胶囊 ====================

    /**
     * 非对称对角斜切多边形（左上 cutTL + 右下 cutBR 为 45° 斜切，右上与左下保持 90° 精密直角）。
     * 6 个顶点严格凸多边形，顺时针排列，既可用 {@link GuiGeo#convexV} 填充，也可闭合描边。
     */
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

    /** 对称八角胶囊轮廓（用于筛选胶囊、状态标签与页签滑块）。 */
    static float[] pillPolygon(float x, float y, float w, float h, float cut) {
        return RailArt.chamfer(x, y, w, h, cut);
    }

    /** 绘制带顶部冷光镜面反射线的磨砂棱镜面板。 */
    static void glassPanel(GuiGeo geo, float x, float y, float w, float h, float cutTL, float cutBR,
                           int topBg, int bottomBg, int borderCol, float borderWidth, float specularAlpha) {
        if (w <= 1.0f || h <= 1.0f) return;
        float[] poly = bevelPolygon(x, y, w, h, cutTL, cutBR);
        geo.convexV(poly, y, y + h, topBg, bottomBg);
        if (((borderCol >>> 24) & 0xFF) > 0 && borderWidth > 0.05f) {
            geo.outline(poly, borderWidth, borderCol);
        }
        if (specularAlpha > 0.005f) {
            float sx0 = x + cutTL + 2.0f;
            float sx1 = x + w - 4.0f;
            if (sx1 > sx0) {
                laserFade(geo, sx0, sx1, y + 0.9f, 0.7f, SPECULAR, specularAlpha, true);
            }
        }
    }

    /** 绘制对称胶囊卡片。 */
    static void glassPill(GuiGeo geo, float x, float y, float w, float h, float cut,
                          int topBg, int bottomBg, int borderCol, float borderWidth) {
        if (w <= 1.0f || h <= 1.0f) return;
        float[] poly = pillPolygon(x, y, w, h, cut);
        geo.convexV(poly, y, y + h, topBg, bottomBg);
        if (((borderCol >>> 24) & 0xFF) > 0 && borderWidth > 0.05f) {
            geo.outline(poly, borderWidth, borderCol);
        }
    }

    /** 闭合折线周长。 */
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

    /** 四角精密战术微准星角标（⌜ ⌝ ⌞ ⌟）。 */
    static void techBrackets(GuiGeo geo, float x, float y, float w, float h, float len, int color, float alpha) {
        if (alpha <= 0.01f || len <= 0.5f) return;
        int c = a(color, alpha);
        int dot = a(SPECULAR, alpha * 0.75f);
        // 右上直角锚点
        geo.line(x + w - len, y + 2.0f, x + w - 2.0f, y + 2.0f, 0.9f, c);
        geo.line(x + w - 2.0f, y + 2.0f, x + w - 2.0f, y + len, 0.9f, c);
        geo.rect(x + w - 3.2f, y + 1.4f, x + w - 1.4f, y + 3.2f, dot);
        // 左下直角锚点
        geo.line(x + 2.0f, y + h - len, x + 2.0f, y + h - 2.0f, 0.9f, c);
        geo.line(x + 2.0f, y + h - 2.0f, x + len, y + h - 2.0f, 0.9f, c);
        geo.rect(x + 1.4f, y + h - 3.2f, x + 3.2f, y + h - 1.4f, dot);
    }

    // ==================== 棱镜光线与刻度线 ====================

    /** 中央高亮、两端渐隐的冷光分割线。 */
    static void laserRule(GuiGeo geo, float x0, float x1, float y, float thickness, int color, float alpha) {
        if (x1 - x0 < 1.0f || alpha <= 0.01f) return;
        float mid = (x0 + x1) * 0.5f;
        int edge = a(color, 0.0f);
        int core = a(color, alpha);
        float h = thickness * 0.5f;
        geo.quad(x0, y - h, edge, x0, y + h, edge, mid, y + h, core, mid, y - h, core);
        geo.quad(mid, y - h, core, mid, y + h, core, x1, y + h, edge, x1, y - h, edge);
    }

    /** 单向渐隐激光细线（towardRight=true 时左亮右隐）。 */
    static void laserFade(GuiGeo geo, float x0, float x1, float y, float thickness, int color, float alpha, boolean towardRight) {
        if (x1 - x0 < 1.0f || alpha <= 0.01f) return;
        int bright = a(color, alpha);
        int clear = a(color, 0.0f);
        float h = thickness * 0.5f;
        int l = towardRight ? bright : clear;
        int r = towardRight ? clear : bright;
        geo.quad(x0, y - h, l, x0, y + h, l, x1, y + h, r, x1, y - h, r);
    }

    /** 竖向棱镜光柱：上下轻微收束，核心高亮。 */
    static void prismBar(GuiGeo geo, float x, float y0, float y1, float width, int color, float alpha) {
        if (y1 - y0 < 1.0f || alpha <= 0.01f) return;
        geo.rect(x, y0, x + width, y1, a(color, alpha));
        if (y1 - y0 > 6.0f) {
            geo.rect(x + 0.3f, y0 + 1.5f, x + Math.max(0.8f, width * 0.55f), y1 - 1.5f,
                    a(mix(color, SPECULAR, 0.55f), alpha * 0.85f));
        }
    }

    /** 竖向双端渐隐光轨。 */
    static void verticalFade(GuiGeo geo, float x, float y0, float y1, float thickness, int color, float alpha) {
        if (y1 - y0 < 1.0f || alpha <= 0.01f) return;
        float mid = (y0 + y1) * 0.5f;
        float h = thickness * 0.5f;
        int c = a(color, alpha);
        int z = a(color, 0.0f);
        geo.quad(x - h, y0, z, x + h, y0, z, x + h, mid, c, x - h, mid, c);
        geo.quad(x - h, mid, c, x + h, mid, c, x + h, y1, z, x - h, y1, z);
    }

    /** 四芒星微光节点。 */
    static void starMote(GuiGeo geo, float cx, float cy, float r, int color) {
        if (((color >>> 24) & 0xFF) == 0 || r <= 0.2f) return;
        geo.diamond(cx, cy, r * 0.32f, r, color);
        geo.diamond(cx, cy, r, r * 0.32f, color);
    }

    /** 章节末尾的星轨终止标。 */
    static void endMark(GuiGeo geo, float cx, float cy, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        laserFade(geo, cx - 44, cx - 9, cy, 0.7f, EDGE_BRIGHT, alpha * 0.55f, false);
        laserFade(geo, cx + 9, cx + 44, cy, 0.7f, EDGE_BRIGHT, alpha * 0.55f, true);
        starMote(geo, cx, cy, 3.0f, a(accent, alpha * 0.9f));
        geo.diamond(cx - 5.5f, cy, 1.1f, 1.1f, a(CYAN_SOFT, alpha * 0.6f));
        geo.diamond(cx + 5.5f, cy, 1.1f, 1.1f, a(CYAN_SOFT, alpha * 0.6f));
    }

    // ==================== 六边棱镜头像舱与星盘轨道环 ====================

    /** 竖边正六角棱镜头像底座（承载 14:17 阵营徽记或物品图标）。 */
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

    static void hexPod(GuiGeo geo, float cx, float cy, float rx, float ry, int accent, float activeAmount, float alpha) {
        if (alpha <= 0.01f) return;
        float[] outer = hexPolygon(cx, cy, rx, ry);
        int top = a(mix(SLATE_0, accent, 0.16f + 0.22f * activeAmount), (0.88f + 0.1f * activeAmount) * alpha);
        int bottom = a(mix(VOID_0, accent, 0.06f + 0.10f * activeAmount), 0.94f * alpha);
        geo.convexV(outer, cy - ry, cy + ry, top, bottom);
        int rim = mix(EDGE_CRISP, accent, 0.45f + 0.55f * activeAmount);
        geo.outline(outer, 0.85f + 0.25f * activeAmount, a(rim, (0.65f + 0.35f * activeAmount) * alpha));
        if (rx > 7.5f) {
            float[] inner = hexPolygon(cx, cy, rx - 2.0f, ry - 2.0f);
            geo.outline(inner, 0.55f, a(mix(EDGE_SUBTLE, SPECULAR, 0.25f * activeAmount), (0.35f + 0.3f * activeAmount) * alpha));
        }
    }

    /** 角色详情头部的双层反向旋转星盘轨道框。 */
    static void astrolabeFrame(GuiGeo geo, float cx, float cy, float r, float rot, int accent, boolean disabled, float alpha) {
        if (alpha <= 0.01f || r < 6.0f) return;
        int ringMain = disabled ? CORAL : accent;
        int ringSub = disabled ? CORAL : CYAN_SOFT;
        // 深空底盘与内发光核心
        geo.disc(cx, cy, r * 0.88f, r * 0.88f,
                a(mix(SLATE_1, ringMain, 0.28f), 0.96f * alpha),
                a(VOID_0, 0.98f * alpha));
        // 内层实线环
        geo.ring(cx, cy, r * 0.86f, r * 0.91f, a(mix(ringMain, SPECULAR, 0.25f), 0.88f * alpha));
        // 外层三段式星轨电弧（正向旋转）
        for (int i = 0; i < 3; i++) {
            float a0 = rot + i * (Mth.TWO_PI / 3.0f);
            float a1 = a0 + (Mth.TWO_PI / 3.0f) * 0.64f;
            geo.arc(cx, cy, r * 1.02f, r * 1.06f, 1.0f, a0, a1,
                    a(ringSub, 0.62f * alpha), a(ringMain, 0.25f * alpha));
        }
        // 外层反向对角刻度与星芒锚点
        float counterRot = -rot * 0.7f + Mth.PI * 0.25f;
        for (int i = 0; i < 4; i++) {
            float ang = counterRot + i * Mth.HALF_PI;
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            geo.line(cx + cos * (r * 0.93f), cy + sin * (r * 0.93f),
                    cx + cos * (r * 1.13f), cy + sin * (r * 1.13f),
                    0.85f, a(SPECULAR, 0.6f * alpha));
            if ((i & 1) == 0) {
                geo.diamond(cx + cos * (r * 1.18f), cy + sin * (r * 1.18f), 1.4f, 1.4f, a(ringMain, 0.9f * alpha));
            }
        }
    }

    // ==================== 阵营标识贴图与非角色徽记渲染 ====================

    /**
     * 渲染与开局后左上角 HUD 完全同源的阵营像素标识（14:17 原生比例，支持平滑透明度与缩放）。
     * 优先取 {@code GuiSprites} 图集精灵，若遇到缺失精灵则自动回退直绘 PNG 纹理。
     */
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

    private static void blitTexturedQuad(GuiGraphics g, ResourceLocation tex,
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

    /** 修饰符专属棱镜星芒印记（区分杀手限定/平民限定/通用修饰符，绝不使用文字首字）。 */
    static void modifierSigil(GuiGeo geo, float cx, float cy, float r, SREModifier mod, int accent, float alpha) {
        if (alpha <= 0.01f || r < 2.0f) return;
        geo.ring(cx, cy, r * 0.66f, r * 0.78f, a(mix(accent, CYAN_SOFT, 0.3f), 0.75f * alpha));
        starMote(geo, cx, cy, r * 0.92f, a(mix(accent, SPECULAR, 0.35f), 0.95f * alpha));
        geo.diamond(cx, cy, r * 0.32f, r * 0.32f, a(VOID_0, 0.9f * alpha));
        int coreCol = mod.killerOnly ? CORAL : (mod.civilianOnly ? EMERALD : SPECULAR);
        geo.diamond(cx, cy, r * 0.18f, r * 0.18f, a(coreCol, alpha));
    }

    /**
     * 统一的条目头像绘制器（列表卡、详情主头像、关联角色卡共用）：
     * <ul>
     *   <li>{@link SRERole}：直接渲染开局后左上角的阵营像素标识（平民/警长/独赢中立/杀手方中立/杀手）；</li>
     *   <li>{@link Item} / {@link AreasSettings}：渲染对应物品或地图图标；</li>
     *   <li>{@link SREModifier}：渲染修饰符棱镜星芒徽记。</li>
     * </ul>
     */
    static void entryAvatar(GuiGraphics g, @Nullable Object entry, float cx, float cy,
                            float targetSpriteH, float scaleMul, float alpha) {
        if (entry == null || alpha <= 0.01f) return;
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
                    RoleArchiveCatalog.accentColor(mod), alpha);
            geo.end();
        }
    }

    // ==================== 分类几何图标（非阵营分类使用） ====================

    static void categoryGlyph(GuiGeo geo, String id, float cx, float cy, float size, int color) {
        float s = size;
        switch (id) {
            case "all" -> {
                float g = s * 0.22f;
                float b = s * 0.78f;
                geo.rectOutline(cx - b, cy - b, cx - g, cy - g, 0.85f, color);
                geo.rectOutline(cx + g, cy - b, cx + b, cy - g, 0.85f, color);
                geo.rectOutline(cx - b, cy + g, cx - g, cy + b, 0.85f, color);
                geo.diamond(cx + (g + b) * 0.5f, cy + (g + b) * 0.5f, (b - g) * 0.62f, (b - g) * 0.62f, color);
            }
            case "modifier" -> {
                starMote(geo, cx, cy, s * 0.98f, color);
                geo.ring(cx, cy, s * 0.56f, s * 0.72f, color);
            }
            case "item" -> {
                float[] hex = hexPolygon(cx, cy, s * 0.84f, s * 0.92f);
                geo.outline(hex, 0.9f, color);
                geo.line(cx - s * 0.82f, cy - s * 0.45f, cx, cy + s * 0.05f, 0.75f, color);
                geo.line(cx + s * 0.82f, cy - s * 0.45f, cx, cy + s * 0.05f, 0.75f, color);
                geo.line(cx, cy + s * 0.05f, cx, cy + s * 0.9f, 0.75f, color);
            }
            default -> {
                // other：星盘罗盘菱标
                geo.diamondOutline(cx, cy, s * 0.9f, s * 0.9f, 0.9f, color);
                geo.disc(cx, cy, s * 0.28f, color);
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
