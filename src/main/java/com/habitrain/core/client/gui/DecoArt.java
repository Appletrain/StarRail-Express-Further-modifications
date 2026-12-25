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
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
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

    static final float TICKET_STUB_FRACTION = 0.78f;
    static final float MIN_OSWALD_READABLE_SCALE = 0.65f;

    private static final int MIN_TEXT_ALPHA = NocturnalMotion.MIN_SAFE_TEXT_ALPHA;

    static final float FACTION_NATIVE_W = 14.0f;
    static final float FACTION_NATIVE_H = 17.0f;

    record CouponStub(ItemStack stack, String code, Component label, boolean richStyledLabel, @Nullable Object jumpTarget) {
    }

    record FluorescentPalette(int outerRgb, int neonRgb, int coreRgb) {
    }

    /**
     * Exact native 14x17 texel eye centers and per-texel eye emission tuples {@code [px, py, weight, ...]}
     * extracted directly from {@code mood_happy}, {@code mood_vig}, {@code mood_neu}, {@code mood_jester}, and {@code mood_killer}.
     */
    record FactionEyeLayout(float leftCx, float leftCy, float rightCx, float rightCy, float[] eyePixelsXyw) {
    }

    private static final FactionEyeLayout EYES_HAPPY_AND_VIG = new FactionEyeLayout(
            5.18f, 7.15f, 8.82f, 7.15f,
            new float[]{
                    5, 6, 0.92f, 4, 7, 0.95f, 5, 7, 1.00f,
                    8, 6, 0.92f, 8, 7, 1.00f, 9, 7, 0.95f
            }
    );
    private static final FactionEyeLayout EYES_NEUTRAL_AND_JESTER = new FactionEyeLayout(
            4.75f, 7.75f, 9.25f, 7.75f,
            new float[]{
                    4, 7, 1.00f, 5, 7, 1.00f, 3, 8, 0.88f, 5, 8, 1.00f,
                    8, 7, 1.00f, 9, 7, 1.00f, 8, 8, 1.00f, 10, 8, 0.88f
            }
    );
    private static final FactionEyeLayout EYES_KILLER = new FactionEyeLayout(
            5.15f, 7.72f, 8.85f, 7.72f,
            new float[]{
                    4, 6, 0.55f, 4, 7, 0.78f, 5, 7, 1.00f, 5, 8, 1.00f,
                    9, 6, 0.55f, 9, 7, 0.78f, 8, 7, 1.00f, 8, 8, 1.00f
            }
    );

    static int resolveWatermarkRoleType(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return PlayerRoleWeightManager.getRoleType(role);
        }
        if (entry instanceof SREModifier mod) {
            return mod.killerOnly ? 4 : (mod.civilianOnly ? 1 : 2);
        }
        return 1;
    }

    static FactionEyeLayout resolveFactionEyes(int roleType) {
        return switch (roleType) {
            case 4 -> EYES_KILLER;
            case 2, 3 -> EYES_NEUTRAL_AND_JESTER;
            default -> EYES_HAPPY_AND_VIG;
        };
    }

    static int paperInkTitle() {
        return mix(PAPER_INK_TITLE, 0xFF0C101C, ArchiveMaterial.lampDarkness());
    }

    static int paperInkBody() {
        return mix(PAPER_INK_BODY, 0xFF121828, ArchiveMaterial.lampDarkness());
    }

    static int paperInkSepia() {
        return mix(PAPER_INK_SEPIA, 0xFF1E2940, ArchiveMaterial.lampDarkness());
    }

    static int paperInkMuted() {
        return mix(PAPER_INK_MUTED, 0xFF2B3A56, ArchiveMaterial.lampDarkness());
    }

    static int paperRuleCol() {
        return mix(PAPER_RULE, 0xFF3E5378, ArchiveMaterial.lampDarkness());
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

    static int liftFactionAccentHsl(int rawRgb) {
        return NocturnalMotion.liftColorHsl(rawRgb, 0.50f, 0.65f, 0.90f);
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

    static int factionFluorescentBase(@Nullable Object entry) {
        RoleArchiveEdgeFx.FactionTheme theme = RoleArchiveEdgeFx.resolveTheme(entry);
        if (entry instanceof SREModifier mod) {
            if (mod.killerOnly) return 0xFFFF1E5E;
            if (mod.civilianOnly) return 0xFF00FFA6;
            return 0xFFA24BFF;
        }
        return switch (theme) {
            case INNOCENT -> 0xFF00FFA6;
            case VIGILANTE -> 0xFF00DCFF;
            case NEUTRAL -> 0xFFB8FF2E;
            case NEUTRAL_KILLER -> 0xFFD938FF;
            case KILLER -> 0xFFFF1E5A;
            case MODIFIER -> 0xFFA24BFF;
            case ITEM -> 0xFF28F0FF;
            case NONE -> 0xFF00E8C6;
        };
    }

    /**
     * Pure deterministic spectral fluorescence synthesizer: converts any role/faction color into a vivid
     * 3-stop UV-excited phosphor emission palette {@code (outerRgb, neonRgb, coreRgb)} with guaranteed high chroma.
     */
    static FluorescentPalette synthesizeFluorescentSpectrum(int rawRgb, int factionFallbackRgb) {
        int cleanRaw = rawRgb & 0x00FFFFFF;
        int cleanFac = (factionFallbackRgb & 0x00FFFFFF) != 0 ? (factionFallbackRgb & 0x00FFFFFF) : 0x00FFA6;

        float rr = ((cleanRaw >>> 16) & 0xFF) / 255.0f;
        float rg = ((cleanRaw >>> 8) & 0xFF) / 255.0f;
        float rb = (cleanRaw & 0xFF) / 255.0f;
        float rMax = Math.max(rr, Math.max(rg, rb));
        float rMin = Math.min(rr, Math.min(rg, rb));
        float rSat = rMax <= 0.001f ? 0.0f : (rMax - rMin) / rMax;

        int seedRgb;
        if (cleanRaw == 0 || rMax < 0.14f || rSat < 0.18f) {
            seedRgb = 0xFF000000 | cleanFac;
        } else if (rSat < 0.42f) {
            seedRgb = mix(0xFF000000 | cleanFac, 0xFF000000 | cleanRaw, 0.58f);
        } else {
            seedRgb = mix(0xFF000000 | cleanRaw, 0xFF000000 | cleanFac, 0.22f);
        }

        float rf = ((seedRgb >>> 16) & 0xFF) / 255.0f;
        float gf = ((seedRgb >>> 8) & 0xFF) / 255.0f;
        float bf = (seedRgb & 0xFF) / 255.0f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;
        float sat = max <= 0.001f ? 0.0f : delta / max;

        float hue = 162.0f;
        if (delta > 0.001f) {
            if (max == rf) {
                hue = ((gf - bf) / delta) % 6.0f;
            } else if (max == gf) {
                hue = ((bf - rf) / delta) + 2.0f;
            } else {
                hue = ((rf - gf) / delta) + 4.0f;
            }
            hue *= 60.0f;
            if (hue < 0.0f) hue += 360.0f;
        }

        float neonSat = Mth.clamp(0.84f + 0.12f * sat, 0.84f, 0.96f);
        int neonRgb = hsvToArgb(hue, neonSat, 1.0f);
        float shift = (hue >= 170.0f && hue <= 315.0f) ? -22.0f : 22.0f;
        float outerHue = (hue + shift + 360.0f) % 360.0f;
        int outerRgb = hsvToArgb(outerHue, 0.96f, 0.92f);
        int coreRgb = mix(neonRgb, 0xFFFFFFFF, 0.68f);
        return new FluorescentPalette(outerRgb, neonRgb, coreRgb);
    }

    static FluorescentPalette computeFluorescentPalette(@Nullable Object entry) {
        int raw = 0;
        if (entry != null && !(entry instanceof Item) && !(entry instanceof RoleArchiveCatalog.CarriedItemEntry) && !(entry instanceof AreasSettings)) {
            try {
                raw = RoleUtils.getRoleOrModifierColor(entry) & 0x00FFFFFF;
            } catch (Throwable ignored) {
            }
        }
        return synthesizeFluorescentSpectrum(raw, factionFluorescentBase(entry));
    }

    private static int hsvToArgb(float hueDeg, float sat, float val) {
        float h = ((hueDeg % 360.0f) + 360.0f) % 360.0f;
        float s = clamp01(sat);
        float v = clamp01(val);
        float c = v * s;
        float x = c * (1.0f - Math.abs(((h / 60.0f) % 2.0f) - 1.0f));
        float m = v - c;
        float r1, g1, b1;
        if (h < 60.0f) {
            r1 = c; g1 = x; b1 = 0.0f;
        } else if (h < 120.0f) {
            r1 = x; g1 = c; b1 = 0.0f;
        } else if (h < 180.0f) {
            r1 = 0.0f; g1 = c; b1 = x;
        } else if (h < 240.0f) {
            r1 = 0.0f; g1 = x; b1 = c;
        } else if (h < 300.0f) {
            r1 = x; g1 = 0.0f; b1 = c;
        } else {
            r1 = c; g1 = 0.0f; b1 = x;
        }
        int r = Math.round((r1 + m) * 255.0f);
        int g = Math.round((g1 + m) * 255.0f);
        int b = Math.round((b1 + m) * 255.0f);
        return 0xFF000000 | (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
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

    /**
     * Minimum readable scale floor for {@link #FONT_OSWALD} TrueType glyphs so narrow uppercase vector labels
     * never drop into sub-9px smeared noise under GUI Scale 2/3/4.
     */
    static float oswaldScale(float desired) {
        return Math.max(MIN_OSWALD_READABLE_SCALE, desired);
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
        float[] thickEdge = RailArt.chamfer(x + 1.5f, y + 2.2f, w + 2.2f, h + 2.8f, 3.8f);
        shGeo.convexV(thickEdge, y, y + h + 3.0f, a(0xFF09101E, 0.94f * alpha), a(0xFF050811, 0.96f * alpha));
        shGeo.end();

        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_BOARD, x, y, w, h, 0.82f, 0.0f, alpha);

        if (spineX > x + 40.0f && spineX < x + w - 40.0f) {
            float spineW = 26.0f;
            ArchiveMaterial.lit(g, ArchiveMaterial.LEDGER_SPINE,
                    spineX - spineW * 0.5f, y + 1.5f, spineW, h - 3.0f,
                    0.80f, 0.0f, alpha);
        }

        float cSize = 23.5f;
        float ov = 1.4f;
        ArchiveHardware3D.drawCornerBracket(g, 0, x - ov, y - ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 1, x + w - cSize + ov, y - ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 2, x - ov, y + h - cSize + ov, cSize, alpha);
        ArchiveHardware3D.drawCornerBracket(g, 3, x + w - cSize + ov, y + h - cSize + ov, cSize, alpha);
    }

    // ==================== 4. 左栏：摩洛哥皮革竖向护封带 + 程序化 3D 镂空黄铜书签 ====================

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

    static void drawExpandedBookmarkRow(GuiGraphics g, float rowX, float rowY, float rowW, float rowH,
                                        float pocketLeftX, int index, boolean active, float hover,
                                        int waxColor, float alpha) {
        if (alpha <= 0.01f || rowW <= 8.0f || rowH <= 6.0f) return;

        // Clean recessed leather-mounted faction row with zero left bookmark/ribbon/clip protrusions
        float ty0 = rowY + 0.5f;
        float th = rowH - 1.0f;
        float bodyX0 = pocketLeftX + 5.0f;
        float bodyX1 = rowX + rowW - 4.0f;
        if (bodyX1 <= bodyX0 + 8.0f) return;

        GuiGeo geo = GuiGeo.begin(g);
        if (active) {
            softChamferBox(geo, bodyX0, ty0, bodyX1 - bodyX0, th, 2.4f,
                    a(mix(0xFF23385C, waxColor, 0.26f), 0.94f * alpha),
                    a(mix(0xFF14223B, waxColor, 0.15f), 0.94f * alpha),
                    a(BRASS_BRIGHT, 0.90f * alpha), alpha);
            // Crisp vertical brass-wax bar inside the left edge of the active faction plate
            geo.rectV(bodyX0 + 1.2f, ty0 + 2.2f, bodyX0 + 2.8f, ty0 + th - 2.2f,
                    a(BRASS_HI, 0.95f * alpha), a(waxColor, 0.90f * alpha));
        } else {
            if (hover > 0.01f) {
                float[] hovPoly = RailArt.chamfer(bodyX0, ty0, bodyX1 - bodyX0, th, 2.2f);
                int hc = a(mix(0xFF1A2B48, waxColor, 0.18f * hover), (0.28f + 0.42f * hover) * alpha);
                geo.convexV(hovPoly, ty0, ty0 + th, hc, hc);
            }
            taperedHorizQuad(geo, bodyX0 + 2.5f, bodyX1 - 2.5f, ty0 + th, 0.30f,
                    BRASS_DARK, (0.30f + 0.36f * hover) * alpha);
        }
        geo.diamond(bodyX1 - 4.2f, ty0 + th * 0.5f, 1.5f, 1.5f,
                a(waxColor, (active ? 0.96f : 0.50f + 0.38f * hover) * alpha));
        geo.end();
    }

    // ==================== 5. 车票卡片：锯齿撕边防伪穿孔火车票（区分叠压瀑布态与独立平铺网格态） ====================

    static void drawRosterTicket(GuiGraphics g, Font font, Object entry, int index,
                                 float x, float y, float w, float h,
                                 boolean selected, float hover, float compressRatio,
                                 float alpha, boolean lightweight) {
        drawRosterTicket(g, font, entry, index, x, y, w, h, selected, hover, compressRatio, alpha, lightweight, true);
    }

    static void drawRosterTicket(GuiGraphics g, Font font, Object entry, int index,
                                 float x, float y, float w, float h,
                                 boolean selected, float hover, float compressRatio,
                                 float alpha, boolean lightweight, boolean stackedCascade) {
        drawRosterTicket(g, font, entry, index, x, y, w, h,
                selected ? 1.0f : 0.0f, hover, compressRatio, alpha, lightweight, stackedCascade, false);
    }

    static void drawRosterTicket(GuiGraphics g, Font font, Object entry, int index,
                                 float x, float y, float w, float h,
                                 float selectRatio, float hover, float compressRatio,
                                 float alpha, boolean lightweight, boolean stackedCascade, boolean showRoleId) {
        if (alpha <= 0.01f || w <= 16.0f || h <= 10.0f) return;

        float sel = clamp01(selectRatio);
        boolean burgundyBase = RoleArchiveCatalog.isPullmanBurgundyTicket(entry);
        boolean disabled = RoleArchiveCatalog.isDisabled(entry);

        ArchiveMaterial baseTex = burgundyBase
                ? ArchiveMaterial.TICKET_BURGUNDY
                : ((index & 1) == 0 ? ArchiveMaterial.TICKET_IVORY_A : ArchiveMaterial.TICKET_IVORY_B);
        int baseInkMain = burgundyBase ? BURGUNDY_INK : PAPER_INK_TITLE;
        int baseInkSub = burgundyBase ? BURGUNDY_SUB : PAPER_INK_SEPIA;
        int inkMain = mix(baseInkMain, PAPER_INK_TITLE, sel);
        int inkSub = mix(baseInkSub, 0xFF684B1C, sel);
        boolean burgundy = burgundyBase && sel < 0.5f;

        int variant = Math.abs(index * 7 + RoleArchiveCatalog.entrySeed(entry));
        if (sel <= 0.008f) {
            ArchiveMaterial.litVariant(g, baseTex, variant, x - 1.5f, y - 1.2f, w + 3.5f, h + 2.8f,
                    0.80f, hover * 0.32f, alpha);
        } else if (sel >= 0.992f) {
            ArchiveMaterial.litVariant(g, ArchiveMaterial.TICKET_GOLD_SELECTED, variant,
                    x - 1.5f, y - 1.2f, w + 3.5f, h + 2.8f, 0.80f, 0.20f, alpha);
        } else {
            // Pure smooth color cross-fade between base ticket cardstock and gilded selected cardstock
            ArchiveMaterial.litVariant(g, baseTex, variant, x - 1.5f, y - 1.2f, w + 3.5f, h + 2.8f,
                    0.80f, hover * 0.25f, alpha);
            ArchiveMaterial.litVariant(g, ArchiveMaterial.TICKET_GOLD_SELECTED, variant,
                    x - 1.5f, y - 1.2f, w + 3.5f, h + 2.8f, 0.80f, 0.20f * sel, alpha * sel);
        }

        // Faint UV-phosphorescent item halo & crisp moonlit-ticket typography (strictly 0.0 when lamp is ON!)
        float fluo = stackedCascade ? ArchiveMaterial.fluorescenceStrength() : 0.0f;
        FluorescentPalette fluoPal = fluo > 0.004f ? computeFluorescentPalette(entry) : null;
        if (fluoPal != null) {
            float emph = Math.max(sel, hover * 0.65f);
            int phosphorTitle = mix(0xFFEEF5FD, fluoPal.coreRgb(), 0.14f + 0.22f * emph);
            int phosphorSub = mix(0xFFA2B6D0, fluoPal.neonRgb(), 0.16f + 0.16f * sel);
            inkMain = mix(inkMain, phosphorTitle, fluo);
            inkSub = mix(inkSub, phosphorSub, fluo);
        }

        float padR = w * (14.0f / 512.0f);
        float stubX = x + w * TICKET_STUB_FRACTION;

        float frameSize = stackedCascade
                ? Mth.clamp(h * (w < 122.0f ? 0.38f : 0.42f), 11.5f, 18.5f)
                : Mth.clamp(h * 0.46f, 11.5f, 15.0f);
        float fx = x + Math.max(4.8f, Math.min(w * 0.068f, h * 0.14f));
        // 叠压瀑布态保持 41.5% 上露区锚点，平铺网格态（RelatedTab）采用 50% 几何中心，绝不撞顶框
        float centerY = y + h * (stackedCascade ? 0.415f : 0.50f);
        float fy = centerY - frameSize * 0.5f;
        float icx = fx + frameSize * 0.5f;
        float icy = fy + frameSize * 0.5f;

        if (fluoPal != null) {
            drawFluorescentItemBackdrop(g, entry, index, icx, icy, frameSize,
                    x, y, w, h, fluoPal, fluo, sel, hover, alpha, lightweight);
        }

        renderEntryMiniPortrait(g, entry, icx, icy,
                frameSize, Math.max(hover, sel * 0.45f), alpha, lightweight, !stackedCascade,
                fluoPal != null ? fluoPal.neonRgb() : 0, fluo * 0.45f);

        float subAlpha = clamp01(1.0f - compressRatio * 1.45f);
        int textLeft = Math.round(fx + frameSize + 3.6f);
        int textMaxW = Math.max(18, Math.round(stubX - 3.6f) - textLeft);

        Component roleName = RoleArchiveCatalog.displayNameOf(entry);
        Component cleanName = Component.literal(roleName.getString())
                .withStyle(sel >= 0.50f ? ChatFormatting.BOLD : ChatFormatting.RESET);
        boolean showSub = subAlpha > 0.04f && h >= 26.0f;

        int rawNameW = Math.max(1, font.width(cleanName));
        float nameScale = 1.0f;
        if (rawNameW > textMaxW && textMaxW < 64) {
            float targetSc = Mth.clamp(textMaxW / (float) rawNameW, 0.75f, 1.0f);
            float crisped = TicketArt.crisp(targetSc);
            nameScale = (rawNameW * crisped <= textMaxW + 1.0f) ? crisped : targetSc;
        }
        float nameH = 8.0f * nameScale;
        float nameY = stackedCascade
                ? (centerY - (showSub ? (nameH * 0.5f + 3.8f) : nameH * 0.5f))
                : (centerY - (showSub ? (nameH * 0.5f + 3.4f) : nameH * 0.5f));
        int baseNameRgb = disabled && !burgundy
                ? mix(inkMain, fluoPal != null ? mix(PAPER_INK_MUTED, 0xFF7B8DA6, fluo) : PAPER_INK_MUTED, 0.34f)
                : inkMain;
        int resolvedNameCol = a(baseNameRgb, alpha);
        Component fittedName = TicketArt.fit(font, cleanName, textMaxW / nameScale);
        if (Math.abs(nameScale - 1.0f) < 0.02f) {
            text(g, font, fittedName, textLeft, nameY, resolvedNameCol, fluo > 0.38f);
        } else {
            scaled(g, font, fittedName, textLeft, nameY, nameScale, resolvedNameCol, fluo > 0.38f);
        }

        if (showSub) {
            Component faction = RoleArchiveCatalog.factionLabel(entry);
            String subPlain = faction.getString().isEmpty()
                    ? RoleUtils.getRoleOrModifierOrItemTypeName(entry).getString()
                    : faction.getString();
            String id = RoleArchiveCatalog.safeIdentifierString(entry);
            String combined = showRoleId ? id
                    : textMaxW >= 78 ? (subPlain + " \u00B7 " + RoleArchiveCatalog.serialCode(id)) : subPlain;
            float subScale = TicketArt.crisp(0.70f);
            float subY = nameY + nameH + (stackedCascade ? 1.4f : 1.2f);
            Component fittedSub = TicketArt.fit(font, Component.literal(combined), textMaxW / subScale);
            scaled(g, font, fittedSub, textLeft, subY, subScale, a(inkSub, alpha * subAlpha), false);
        }

        // 右侧副券票根：编号（严格避开副券上下打孔位置） / 干墨橡皮「停运」斜章
        float stubCx = (stubX + (x + w - padR)) * 0.5f;
        if (disabled) {
            g.pose().pushPose();
            try {
                g.pose().translate(stubCx, y + h * 0.50f, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(-14.0f));
                int stampRgb = burgundy ? 0xFFF7C8BA : POSTMARK_RED;
                if (fluo > 0.01f) {
                    stampRgb = mix(stampRgb, 0xFFFF5E7E, fluo * 0.85f);
                }
                float sw = Math.min(20.0f, (x + w - padR - stubX) - 2.0f);
                float sh = Math.max(8.6f, sw * 0.49f);
                ArchiveMaterial.tinted(g, ArchiveMaterial.RUBBER_STAMP_FRAME,
                        -sw * 0.5f, -sh * 0.5f, sw, sh, stampRgb, 0.92f * alpha);
                float sc = TicketArt.crisp(0.60f);
                Component voidTag = Component.translatable("screen.habitrain_core.role_archive.stamp_void_short");
                scaled(g, font, voidTag, -font.width(voidTag) * sc * 0.5f, -3.6f * sc, sc,
                        a(stampRgb, 0.95f * alpha), false);
            } finally {
                g.pose().popPose();
            }
        } else if (h >= 24.0f) {
            String numStr = String.format(Locale.ROOT, "#%02d", index + 1);
            float ns = oswaldScale(0.65f);
            Component numComp = oswald(numStr);
            float stubAvail = Math.max(10.0f, (x + w - padR) - stubX - 3.0f);
            float nw = font.width(numComp) * ns;
            if (nw > stubAvail) {
                ns = Math.max(0.54f, stubAvail / Math.max(1.0f, font.width(numComp)));
                nw = font.width(numComp) * ns;
            }
            float numY = stackedCascade
                ? (((variant & 3) <= 1) ? (y + h * 0.41f) : (y + h * 0.16f))
                : (((variant & 3) <= 1) ? (y + h * 0.48f) : (y + h * 0.20f));
            scaled(g, font, numComp, stubCx - nw * 0.5f, numY, ns, a(inkSub, 0.90f * alpha), false);
        }
    }

    /**
     * Delicate, restrained UV-phosphorescent mist hugging strictly around each role roster item when the desk lamp is OFF.
     * Completely bypassed (zero vertices emitted) whenever the reading lamp is ON.
     */
    private static void drawFluorescentItemBackdrop(GuiGraphics g, Object entry, int index,
                                                    float icx, float icy, float frameSize,
                                                    float ticketX, float ticketY, float ticketW, float ticketH,
                                                    FluorescentPalette pal, float fluo,
                                                    float sel, float hover, float alpha, boolean lightweight) {
        if (fluo <= 0.004f || alpha <= 0.01f) return;

        float timeSec = lightweight ? 0.0f : ((net.minecraft.Util.getMillis() % 3600_000L) / 1000.0f);
        float phase = (index * 1.37f) + (RoleArchiveCatalog.entrySeed(entry) & 255) * 0.045f;
        float breathe = lightweight ? 1.0f : (0.92f + 0.08f * Mth.sin(timeSec * 2.05f + phase));
        float energy = clamp01(fluo) * clamp01(alpha);
        float emph = clamp01(Math.max(sel, hover * 0.72f));
        float boost = (1.0f + 0.28f * emph) * breathe;

        GuiGeo glow = GuiGeo.glow(g);
        // 1) Faint outer phosphor mist softly hugging the item perimeter (zero rings, spikes, or loud radar arcs)
        glow.softGlow(icx, icy, frameSize * 0.82f, frameSize * 0.80f,
                mix(pal.outerRgb(), pal.neonRgb(), 0.45f),
                Math.min(255, Math.round(22.0f * energy * boost)));
        // 2) Gentle inner phosphor cushion right behind the 3D item silhouette
        glow.softGlow(icx, icy, frameSize * 0.52f, frameSize * 0.52f,
                mix(pal.neonRgb(), pal.coreRgb(), 0.26f),
                Math.min(255, Math.round(35.0f * energy * boost)));
        glow.end();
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
                                                float boxSize, float hover, float alpha,
                                                boolean lightweight, boolean compactSeal,
                                                int fluoRgb, float fluoStrength) {
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float half = (boxSize - 2.0f) * 0.5f;
            drawPortrait(g, custom, cx, cy, half, half, alpha);
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                ArchiveItemModel3D.renderItemSpecimen(g, null, sig, cx, cy,
                        Mth.clamp(boxSize - 1.0f, 10.5f, 18.0f),
                        hover * 0.65f, 1.0f, alpha, false, lightweight, fluoRgb, fluoStrength);
            } else {
                entryAvatar(g, entry, cx, cy, boxSize * 0.72f, 1.0f, alpha);
            }
        }

        if (entry instanceof SRERole) {
            ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(entry);
            if (sp != null) {
                float sealSize = compactSeal
                        ? Mth.clamp(boxSize * 0.45f, 5.8f, 6.8f)
                        : Mth.clamp(boxSize * 0.50f, 6.6f, 8.8f);
                float bx = cx + boxSize * 0.5f - (compactSeal ? 0.5f : 1.1f);
                float by = cy + boxSize * 0.5f - (compactSeal ? 0.5f : 1.1f);
                int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
                if (fluoStrength > 0.01f && fluoRgb != 0) {
                    wax = mix(wax, fluoRgb, fluoStrength * 0.45f);
                }
                ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                        bx - sealSize * 0.5f, by - sealSize * 0.5f, sealSize, sealSize, wax, alpha);
                factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(entry),
                        bx, by, sealSize * 0.60f, alpha);
            }
        }
    }

    static void drawTicketPocketLip(GuiGraphics g, float x, float bottomY, float w, float pocketH, float alpha) {
        if (alpha <= 0.01f || w <= 10.0f || pocketH <= 8.0f) return;
        ArchiveMaterial.lit(g, ArchiveMaterial.LEATHER_POCKET_LIP,
                x, bottomY - pocketH + 1.0f, w, pocketH, 0.80f, 0.0f, alpha);
    }

    // ==================== 6. 右栏：棉浆档案纸（单页折叠态 <-> 三层叠纸平滑过渡） + 黄铜大夹扣 + 邮戳与邮票 ====================

    static void drawDossierStackedSheet(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 12.0f) return;
        ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_SHEET, x - 4, y - 4, w + 8, h + 8,
                0.76f, 0.0f, alpha);
    }

    /**
     * Renders the non-rectangular shaped decorative-border clipping mask ({@code Shape == 30}) right above
     * scrolled dossier text &amp; 3D item specimens so content smoothly clips inside the Cove-Fillet corners
     * and 45-degree diamond alcoves of {@code dossierTripleFrame} with zero overlap/bleed.
     */
    static void drawDossierFrameClipMask(GuiGraphics g, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 12.0f) return;
        ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_FRAME_CLIP_MASK, x - 4, y - 4, w + 8, h + 8,
                0.76f, 0.0f, alpha);
    }

    /**
     * Renders a sunken bottom-layer faction emblem watermark onto the dossier base sheet strictly when the desk lamp is OFF,
     * with the faction icon's exact pixel-art eyes emitting soft phosphorescent light from beneath the dossier text.
     */
    static void drawNocturnalFactionWatermark(GuiGraphics g, @Nullable Object entry,
                                              float sheetX, float sheetY, float sheetW, float sheetH,
                                              float contentX, float contentW,
                                              float fluo, float alpha, boolean lightweight) {
        if (entry == null || fluo <= 0.004f || alpha <= 0.01f || sheetW <= 40.0f || sheetH <= 40.0f) return;

        int roleType = resolveWatermarkRoleType(entry);
        ResourceLocation spriteId = RoleArchiveCatalog.factionSpriteForRoleType(roleType);
        ResourceLocation fallbackPng = RoleArchiveCatalog.factionTextureForRoleType(roleType);

        float targetH = Mth.clamp(Math.min(sheetW * 0.56f, sheetH * 0.56f), 72.0f, 158.0f);
        float targetW = targetH * (FACTION_NATIVE_W / FACTION_NATIVE_H);
        float cx = contentX + contentW * 0.52f;
        float cy = sheetY + sheetH * 0.57f;

        float energy = clamp01(fluo) * clamp01(alpha);
        int factionBase = factionFluorescentBase(entry);
        FluorescentPalette rolePal = computeFluorescentPalette(entry);
        FluorescentPalette eyePal = synthesizeFluorescentSpectrum(factionBase, factionBase);
        int eyeOuter = mix(eyePal.outerRgb(), rolePal.outerRgb(), 0.25f);
        int eyeNeon = mix(eyePal.neonRgb(), rolePal.neonRgb(), 0.25f);
        int eyeCore = mix(eyePal.coreRgb(), rolePal.coreRgb(), 0.25f);

        // 1) Sunken nocturnal paper watermark crest (subtle low-contrast silhouette so foreground dark text stays razor-sharp)
        factionEmblemTinted(g, spriteId, fallbackPng, cx, cy, targetH,
                0.50f, 0.59f, 0.76f, 0.165f * energy);

        // 2) Exact pixel-aligned fluorescent glowing eyes + soft atmospheric gaze bloom
        float timeSec = lightweight ? 0.0f : ((net.minecraft.Util.getMillis() % 3600_000L) / 1000.0f);
        float breathe = lightweight ? 1.0f : (0.89f + 0.11f * Mth.sin(timeSec * 2.15f + (RoleArchiveCatalog.entrySeed(entry) & 63) * 0.1f));
        float pw = targetW / FACTION_NATIVE_W;
        float ph = targetH / FACTION_NATIVE_H;
        float x0 = cx - targetW * 0.5f;
        float y0 = cy - targetH * 0.5f;

        FactionEyeLayout eyes = resolveFactionEyes(roleType);
        float lx = x0 + eyes.leftCx() * pw;
        float ly = y0 + eyes.leftCy() * ph;
        float rx = x0 + eyes.rightCx() * pw;
        float ry = y0 + eyes.rightCy() * ph;

        GuiGeo glow = GuiGeo.glow(g);
        // Subtle ambient UV reaction behind the sunken crest
        glow.softGlow(cx, cy - targetH * 0.04f, targetW * 0.56f, targetH * 0.46f,
                eyeOuter, Math.min(255, Math.round(14.0f * energy)));

        // Left & right eye atmospheric phosphor bloom + horizontal eerie gaze wisp
        for (int e = 0; e < 2; e++) {
            float ex = (e == 0) ? lx : rx;
            float ey = (e == 0) ? ly : ry;
            glow.softGlow(ex, ey, pw * 3.15f, ph * 2.65f,
                    eyeOuter, Math.min(255, Math.round(44.0f * energy * breathe)));
            glow.softGlow(ex, ey, pw * 1.75f, ph * 1.60f,
                    eyeNeon, Math.min(255, Math.round(82.0f * energy * breathe)));
            glow.softGlow(ex, ey, pw * 2.45f, ph * 0.56f,
                    eyeCore, Math.min(255, Math.round(36.0f * energy * breathe)));
        }

        // Crisp per-texel phosphorescent eye emission matching each faction's exact 14x17 pixel-art eye shape
        float[] pxTuples = eyes.eyePixelsXyw();
        for (int i = 0; i + 2 < pxTuples.length; i += 3) {
            float px = pxTuples[i];
            float py = pxTuples[i + 1];
            float wgt = pxTuples[i + 2];
            float ex0 = x0 + px * pw;
            float ey0 = y0 + py * ph;
            glow.softGlow(ex0 + pw * 0.5f, ey0 + ph * 0.5f, pw * 0.94f, ph * 0.94f,
                    eyeNeon, Math.min(255, Math.round(64.0f * wgt * energy * breathe)));
            glow.rect(ex0 + pw * 0.08f, ey0 + ph * 0.08f, ex0 + pw * 0.92f, ey0 + ph * 0.92f,
                    a(mix(eyeNeon, eyeCore, 0.58f), Math.min(1.0f, 0.56f * wgt * energy * breathe)));
        }
        glow.end();
    }

    /**
     * Draws an inline editorial section-jump classification tag beneath the role name &amp; faction metadata line.
     */
    static void drawSectionJumpTag(GuiGraphics g, Font font,
                                   float x, float y, float w, float h,
                                   Component title, int waxColor,
                                   float activeRatio, float hover, float alpha, boolean compact) {
        if (alpha <= 0.01f || w <= 10.0f || h <= 8.0f) return;
        float act = clamp01(activeRatio);
        float hv = clamp01(hover);
        float emph = Math.max(act, hv * 0.65f);

        int topFill = mix(mix(0xFFE7DBC0, 0xFFF4EAD4, hv), 0xFFFFF8E8, act);
        int botFill = mix(mix(0xFFDCCBA8, 0xFFEADBC0, hv), 0xFFEAD6AE, act);
        int strokeCol = mix(PAPER_RULE, waxColor, 0.18f + 0.72f * act + 0.22f * hv);
        float dark = ArchiveMaterial.lampDarkness();
        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        if (dark > 0.004f) {
            float moon = Mth.clamp(ArchiveMaterial.evalMoonlightLocal(x + w * 0.5f, y + h * 0.5f), 0.0f, 1.0f);
            int moonTop = mix(0xFF8396B5, 0xFFE8F1FC, moon);
            int moonBot = mix(0xFF7285A4, 0xFFD8E5F6, moon);
            topFill = mix(topFill, mix(moonTop, 0xFFF2F7FF, act * 0.35f), dark * 0.86f);
            botFill = mix(botFill, mix(moonBot, 0xFFE2ECF9, act * 0.35f), dark * 0.86f);
            strokeCol = mix(strokeCol, mix(0xFF42577A, fluoRgb, 0.22f + 0.52f * act), dark * 0.78f);
        }
        float fillAlpha = (0.58f + 0.38f * emph) * alpha;
        float strokeAlpha = (0.52f + 0.44f * emph) * alpha;

        GuiGeo geo = GuiGeo.begin(g);
        softChamferBox(geo, x, y, w, h, 2.2f,
                a(topFill, fillAlpha),
                a(botFill, fillAlpha),
                a(strokeCol, strokeAlpha), alpha);

        if (act > 0.04f) {
            // Crisp wax-ink bottom underline bar & left micro-diamond pip on the active section tag
            int barCol = fluo > 0.004f ? mix(waxColor, fluoRgb, fluo * 0.65f) : waxColor;
            geo.rect(x + 2.2f, y + h - 1.5f, x + w - 2.2f, y + h - 0.35f,
                    a(barCol, 0.90f * act * alpha));
        }
        float pipReserve = 0.0f;
        float pipDrawX = -1.0f;
        float pipDrawY = y + h * 0.5f;
        float textScale = compact ? TicketArt.crisp(0.76f) : TicketArt.crisp(0.84f);
        Component clean = Component.literal(title.getString())
                .withStyle(act >= 0.50f ? ChatFormatting.BOLD : ChatFormatting.RESET);
        float rawTextW = font.width(clean) * textScale;
        if (w - rawTextW >= (compact ? 10.0f : 13.0f)) {
            pipReserve = compact ? 4.8f : 5.8f;
            pipDrawX = x + (compact ? 4.4f : 5.4f);
            pipDrawY = y + h * 0.5f - (act > 0.2f ? 0.3f : 0.0f);
            int pipBase = mix(paperInkMuted(), waxColor, 0.38f + 0.62f * emph);
            if (fluo > 0.004f && emph > 0.05f) {
                pipBase = mix(pipBase, fluoRgb, fluo * (0.35f + 0.45f * act));
            }
            geo.diamond(pipDrawX, pipDrawY, 1.25f + 0.30f * act, 1.25f + 0.30f * act,
                    a(pipBase, (0.68f + 0.32f * emph) * alpha));
        }
        geo.end();

        if (fluo > 0.004f && emph > 0.06f) {
            GuiGeo tagGlow = GuiGeo.glow(g);
            if (pipDrawX > 0.0f) {
                tagGlow.softGlow(pipDrawX, pipDrawY, 4.2f, 4.2f, fluoRgb,
                        Math.min(255, Math.round(34.0f * emph * fluo * alpha)));
            }
            if (act > 0.05f) {
                tagGlow.softGlow(x + w * 0.5f, y + h - 0.9f, w * 0.48f, 3.2f, fluoRgb,
                        Math.min(255, Math.round(24.0f * act * fluo * alpha)));
            }
            tagGlow.end();
        }

        float availW = Math.max(8.0f, w - (compact ? 5.0f : 7.0f) - pipReserve);
        if (rawTextW > availW + 0.4f) {
            textScale = Math.max(0.64f, availW / Math.max(1, font.width(clean)));
        }
        Component fitted = TicketArt.fit(font, clean, availW / textScale);
        float fw = font.width(fitted) * textScale;
        float tx = pipReserve > 0.0f
                ? (x + pipReserve + (w - pipReserve - fw) * 0.5f - 0.4f)
                : (x + (w - fw) * 0.5f);
        float ty = y + (h - 8.0f * textScale) * 0.5f + (act > 0.4f ? -0.2f : 0.1f);
        int inkTitle = paperInkTitle();
        int inkCol = act >= 0.50f ? inkTitle : mix(paperInkSepia(), inkTitle, hv);
        scaled(g, font, fitted, tx, ty, textScale, a(inkCol, alpha), false);
    }

    /**
     * 绘制两段式「抽纸 -> 展开铺平」动效中的棉浆档案纸与随展开归零的柔和折痕阴影。
     * 通过 {@code Scene.w = foldRatio} 通知 {@code archive_material.fsh} 在折叠态收敛为纯净单页纸。
     */
    static void drawUnfoldingDossierSheet(GuiGraphics g, float x, float y, float w, float h,
                                          float foldRatio, float contactShadowBoost, float alpha) {
        if (alpha <= 0.01f || w <= 12.0f || h <= 10.0f) return;
        float clampedFold = clamp01(foldRatio);
        if (contactShadowBoost > 0.01f) {
            GuiGeo sh = GuiGeo.begin(g);
            float sp = 2.5f + contactShadowBoost * 4.5f;
            float[] poly = RailArt.chamfer(x + 1.8f, y + 2.4f, w + sp * 0.55f, h + sp * 0.60f, 3.0f);
            sh.convexV(poly, y, y + h + sp,
                    a(0xFF070402, 0.24f * contactShadowBoost * alpha),
                    a(0xFF040201, 0.36f * contactShadowBoost * alpha));
            sh.end();
        }

        float pad = Mth.lerp(clampedFold, 3.5f, 1.5f);
        ArchiveMaterial.lit(g, ArchiveMaterial.DOSSIER_SHEET,
                x - pad, y - pad, w + pad * 2.0f, h + pad * 2.0f,
                0.78f, clampedFold, alpha);

        float creaseA = clampedFold * clampedFold * alpha;
        if (creaseA > 0.008f) {
            GuiGeo fg = GuiGeo.begin(g);
            float[] ratios = {0.34f, 0.67f};
            for (float r : ratios) {
                float cy = y + h * r;
                float band = Math.max(2.0f, Math.min(7.5f, h * 0.055f));
                fg.rectV(x + 2.5f, cy - band, x + w - 2.5f, cy,
                        a(0xFF6B5332, 0.0f), a(0xFF564023, 0.24f * creaseA));
                fg.rectV(x + 2.5f, cy, x + w - 2.5f, cy + band * 0.65f,
                        a(0xFFFFF8E8, 0.20f * creaseA), a(0xFFFFF8E8, 0.0f));
            }
            float midX = x + w * 0.50f;
            float vBand = Math.max(1.8f, Math.min(6.5f, w * 0.042f));
            fg.rectH(midX - vBand, y + 2.5f, midX, y + h - 2.5f,
                    a(0xFF5E4728, 0.0f), a(0xFF564023, 0.18f * creaseA));
            fg.rectH(midX, y + 2.5f, midX + vBand * 0.7f, y + h - 2.5f,
                    a(0xFFFFF8E8, 0.15f * creaseA), a(0xFFFFF8E8, 0.0f));
            fg.end();
        }
    }

    /**
     * Pure helper returning the unscaled text pixel budget inside a right-edge bookmark nameplate
     * (verified directly by {@code AppleRoleArchiveLogicTest} to guarantee zero ellipsis on index titles).
     */
    static float bookmarkAvailableTextWidth(float baseW, float activeRatio, boolean compact, boolean includePip) {
        float act = clamp01(activeRatio);
        float extraOut = act * (compact ? 4.0f : 6.0f);
        float totalW = baseW + extraOut;
        float stackOverhang = compact ? 5.8f : 6.4f;
        float insetSpan = totalW - (compact ? 3.2f : 4.8f) - stackOverhang;
        float leftPad = compact ? 2.8f : 3.4f;
        float rightReserve = includePip ? (compact ? 5.2f : 6.4f) : (compact ? 2.0f : 2.6f);
        return Math.max(8.0f, insetSpan - leftPad - rightReserve);
    }

    static void drawRightSectionBookmark(GuiGraphics g, Font font, int index,
                                         float sheetRightX, float y, float baseW, float h,
                                         Component title, int waxColor,
                                         float activeRatio, float hover, float alpha, boolean compact) {
        if (alpha <= 0.01f || baseW <= 8.0f || h <= 8.0f) return;
        float act = clamp01(activeRatio);
        float hv = clamp01(hover);
        float extraOut = act * (compact ? 4.0f : 6.0f);
        float totalW = baseW + extraOut;
        float tuckX = sheetRightX - 1.0f;

        ArchiveHardware3D.drawRightBookmarkTab(g, index, tuckX, y, baseW, h,
                extraOut, Math.max(hv, act * 0.65f), alpha);

        // Start enamel plaque strictly past the 3-layer paper stack right overhang (sheetRightX + 4.8..5.4px)
        float insetL = tuckX + (compact ? 5.8f : 6.4f);
        float insetR = tuckX + totalW + hv * 2.2f - (compact ? 3.2f : 4.8f);
        if (insetR > insetL + 6.0f) {
            float textScale = compact ? TicketArt.crisp(0.72f) : TicketArt.crisp(0.78f);
            Component styled = act > 0.55f
                    ? Component.literal(title.getString()).withStyle(ChatFormatting.BOLD)
                    : Component.literal(title.getString());
            float neededTextW = font.width(styled) * textScale;
            float availWithPip = bookmarkAvailableTextWidth(baseW + hv * 2.2f, act, compact, true);
            boolean showPip = neededTextW <= availWithPip + 0.5f;
            float availTextW = showPip ? availWithPip : bookmarkAvailableTextWidth(baseW + hv * 2.2f, act, compact, false);
            if (neededTextW > availTextW + 0.3f) {
                textScale = Math.max(0.65f, availTextW / Math.max(1, font.width(styled)));
            }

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

            if (act > 0.04f) {
                geo.rectV(insetL + 0.6f, iy0 + 1.2f, insetL + 2.1f, iy0 + ih - 1.2f,
                        a(BRASS_HI, 0.92f * act * alpha), a(waxColor, 0.88f * act * alpha));
            }
            if (showPip) {
                float pipX = insetR - (compact ? 3.0f : 4.0f);
                float pipY = y + h * 0.5f;
                geo.diamond(pipX, pipY, 1.4f + 0.35f * act, 1.4f + 0.35f * act,
                        a(act > 0.5f ? BRASS_HI : waxColor, (0.65f + 0.35f * Math.max(act, hv)) * alpha));
            }
            geo.end();

            if (act > 0.15f) {
                GuiGeo glow = GuiGeo.glow(g);
                glow.softGlow((insetL + insetR) * 0.5f, y + h * 0.45f,
                        (insetR - insetL) * 0.58f, ih * 0.72f,
                        mix(waxColor, BRASS_HI, 0.42f), Math.round(28 * act * alpha));
                glow.end();
            }

            float leftPad = compact ? 2.8f : 3.4f;
            Component fitted = TicketArt.fit(font, styled, availTextW / textScale);
            int textCol = act > 0.5f ? 0xFFFFF5DF : mix(INK_SOFT, BRASS_HI, Math.max(hv, act));
            float drawX = showPip ? (insetL + leftPad)
                    : Math.max(insetL + 2.0f, (insetL + insetR - font.width(fitted) * textScale) * 0.5f + (act > 0.2f ? 0.6f : 0.0f));
            scaled(g, font, fitted, drawX, y + (h - 8.0f * textScale) * 0.5f + 0.3f,
                    textScale, a(textCol, alpha), act > 0.4f);
        }
    }

    static void drawBrassClipboardClamp(GuiGraphics g, float cx, float sheetTopY, float clampW,
                                        float switchProgress01, float hover, float alpha) {
        if (alpha <= 0.01f || clampW <= 18.0f) return;
        ArchiveHardware3D.drawClipboardClamp(g, cx, sheetTopY, clampW, switchProgress01, hover, alpha);
    }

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

        if (w >= 40.0f) {
            float tiny = oswaldScale(0.64f);
            scaled(g, font, oswald("HT"), ix0 + 2.4f, iy0 + 1.8f, tiny, a(StampArt.INK_LIGHT, 0.82f * alpha), false);
            Component denom = oswald("50\u00A2");
            scaled(g, font, denom, ix1 - 2.4f - font.width(denom) * tiny, iy0 + 1.8f, tiny,
                    a(StampArt.INK_LIGHT, 0.74f * alpha), false);
        }

        float cx = x + w * 0.5f;
        float cy = y + h * (w >= 40.0f ? 0.53f : 0.50f);
        float fluo = ArchiveMaterial.fluorescenceStrength();
        FluorescentPalette fluoPal = fluo > 0.004f ? computeFluorescentPalette(entry) : null;
        if (fluoPal != null) {
            float haloR = Math.min(w, h) * 0.36f;
            GuiGeo stampGlow = GuiGeo.glow(g);
            stampGlow.softGlow(cx, cy, haloR * 1.25f, haloR * 1.20f, fluoPal.outerRgb(),
                    Math.min(255, Math.round(20.0f * fluo * alpha)));
            stampGlow.softGlow(cx, cy, haloR * 0.78f, haloR * 0.78f, fluoPal.neonRgb(),
                    Math.min(255, Math.round(28.0f * fluo * alpha)));
            stampGlow.end();
        }
        ResourceLocation custom = RoleArchiveCatalog.customPortraitFor(entry);
        if (custom != null) {
            float hw = (ix1 - ix0 - 5.0f) * 0.5f;
            float hh = (iy1 - iy0 - 7.0f) * 0.5f;
            drawPortrait(g, custom, cx, cy, hw, hh, alpha);
        } else {
            ItemStack sig = RoleArchiveCatalog.signatureItemFor(entry);
            if (!sig.isEmpty() && alpha > 0.35f) {
                float boxSize = Mth.clamp(Math.min(w, h) * 0.58f, 15.0f, 30.0f);
                ArchiveItemModel3D.renderItemSpecimen(g, null, sig, cx, cy, boxSize,
                        hover, reveal01, alpha, false, lightweight,
                        fluoPal != null ? fluoPal.neonRgb() : 0, fluo * 0.38f);
            } else {
                entryAvatar(g, entry, cx, cy, (iy1 - iy0) * 0.62f, 1.0f, alpha);
            }
        }

        ResourceLocation factionSp = RoleArchiveCatalog.factionSpriteFor(entry);
        if (factionSp != null) {
            float sealR = Mth.clamp(Math.min(w, h) * 0.22f, 6.8f, 10.4f);
            float sx = x + w - 1.5f;
            float sy = y + h - 2.0f;
            int wax = RoleArchiveCatalog.waxColorOnPaper(entry);
            ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                    sx - sealR * 1.15f, sy - sealR * 1.15f, sealR * 2.3f, sealR * 2.3f, wax, alpha);
            float embH = sealR * 1.22f;
            factionEmblem(g, factionSp, RoleArchiveCatalog.factionTextureFor(entry), sx, sy, embH, alpha);
            if (fluoPal != null) {
                FactionEyeLayout sealEyes = resolveFactionEyes(resolveWatermarkRoleType(entry));
                float embW = embH * (FACTION_NATIVE_W / FACTION_NATIVE_H);
                float ex0 = sx - embW * 0.5f;
                float ey0 = sy - embH * 0.5f;
                float pw = embW / FACTION_NATIVE_W;
                float ph = embH / FACTION_NATIVE_H;
                GuiGeo sealGlow = GuiGeo.glow(g);
                sealGlow.softGlow(ex0 + sealEyes.leftCx() * pw, ey0 + sealEyes.leftCy() * ph,
                        1.8f, 1.6f, fluoPal.neonRgb(), Math.min(255, Math.round(52.0f * fluo * alpha)));
                sealGlow.softGlow(ex0 + sealEyes.rightCx() * pw, ey0 + sealEyes.rightCy() * ph,
                        1.8f, 1.6f, fluoPal.neonRgb(), Math.min(255, Math.round(52.0f * fluo * alpha)));
                sealGlow.end();
            }
        }
    }

    /**
     * Exact leftmost screen/local X reached by {@link #drawCircularPostmark}'s wavy cancellation bars
     * ({@code anchorOffX = 266 / 68 * r = 3.912 * r}).
     */
    static float circularPostmarkLeftExtent(float postCx, float postR) {
        return postCx - postR * 3.92f;
    }

    /** Exact rightmost outer ink ring extent of {@link #drawCircularPostmark} ({@code ~1.08 * r}). */
    static float circularPostmarkRightExtent(float postCx, float postR) {
        return postCx + postR * 1.08f;
    }

    static void drawCircularPostmark(GuiGraphics g, float cx, float cy, float r,
                                     float slamProgress, float alpha, int seed) {
        if (alpha <= 0.02f || r < 6.0f) return;
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.34f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.6f));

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

    /** Returns {@code [rotatedWidth, rotatedHeight]} of {@link #drawAngledStatusStamp} at rest impact=1. */
    static float[] angledStatusStampEnvelope(Font font, Component mainLabel, @Nullable String subCode,
                                             float rotDeg, float scaleMul) {
        float k = Mth.clamp(scaleMul, 0.62f, 1.25f);
        float mainSc = TicketArt.crisp(0.80f * k);
        boolean showSub = subCode != null && !subCode.isBlank() && k >= 0.88f;
        float subSc = showSub ? oswaldScale(0.64f * k) : 0.0f;
        Component subComp = showSub ? oswald(subCode) : Component.empty();
        float boxW = Math.max(font.width(mainLabel) * mainSc, showSub ? font.width(subComp) * subSc : 0.0f) + 12.0f * k + 3.0f;
        float boxH = showSub ? (19.0f * k) : Math.max(12.2f, 15.2f * k);
        float rad = (float) Math.toRadians(Math.abs(rotDeg));
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        return new float[]{boxW * cos + boxH * sin, boxW * sin + boxH * cos};
    }

    static void drawAngledStatusStamp(GuiGraphics g, Font font, float cx, float cy,
                                      Component mainLabel, String subCode,
                                      float rotDeg, float slamProgress,
                                      int inkColor, float alpha, int seed) {
        drawAngledStatusStamp(g, font, cx, cy, mainLabel, subCode, rotDeg, slamProgress, inkColor, alpha, seed, 1.0f);
    }

    static void drawAngledStatusStamp(GuiGraphics g, Font font, float cx, float cy,
                                      Component mainLabel, @Nullable String subCode,
                                      float rotDeg, float slamProgress,
                                      int inkColor, float alpha, int seed, float scaleMul) {
        if (alpha <= 0.02f) return;
        float k = Mth.clamp(scaleMul, 0.62f, 1.25f);
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - easeOutCubic(slamProgress)) * 0.36f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : clamp01(slamProgress * 2.8f));

        float mainSc = TicketArt.crisp(0.80f * k);
        boolean showSub = subCode != null && !subCode.isBlank() && k >= 0.88f;
        float subSc = showSub ? oswaldScale(0.64f * k) : 0.0f;
        Component subComp = showSub ? oswald(subCode) : Component.empty();
        float boxW = Math.max(font.width(mainLabel) * mainSc, showSub ? font.width(subComp) * subSc : 0.0f) + 12.0f * k + 3.0f;
        float boxH = showSub ? (19.0f * k) : Math.max(12.2f, 15.2f * k);

        int resolvedInk = ArchiveMaterial.lampDarkness() > 0.15f
                ? NocturnalMotion.liftColorHsl(inkColor, 0.44f, 0.64f, 0.90f)
                : inkColor;
        g.pose().pushPose();
        try {
            g.pose().translate(cx, cy, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
            g.pose().scale(impact, impact, 1.0f);
            ArchiveMaterial.tinted(g, ArchiveMaterial.RUBBER_STAMP_FRAME,
                    -boxW * 0.5f, -boxH * 0.5f, boxW, boxH, resolvedInk, visA * 0.88f);
            if (showSub) {
                scaled(g, font, mainLabel, -font.width(mainLabel) * mainSc * 0.5f, -boxH * 0.5f + 2.8f * k,
                        mainSc, a(resolvedInk, visA * 0.92f), false);
                scaled(g, font, subComp, -font.width(subComp) * subSc * 0.5f, boxH * 0.5f - 7.0f * k,
                        subSc, a(resolvedInk, visA * 0.80f), false);
            } else {
                scaled(g, font, mainLabel, -font.width(mainLabel) * mainSc * 0.5f, -4.0f * mainSc,
                        mainSc, a(resolvedInk, visA * 0.94f), false);
            }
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

        ArchiveMaterial.lit(g, ArchiveMaterial.ITEM_CARD_DECO, x - 1.6f, cy - 1.4f, w + 3.8f, h + 3.8f,
                0.72f, hover * 0.32f, alpha);
        if (!lightweight) {
            GuiGeo cardTrim = GuiGeo.begin(g);
            float cardInset = 1.4f;
            NocturnalMotion.drawMiteredChamferRing(cardTrim,
                    x + cardInset, cy + cardInset, w - cardInset * 2.0f, h - cardInset * 2.0f,
                    NocturnalMotion.innerChamfer(2.8f, cardInset), 0.62f,
                    a(mix(BRASS_MID, BRASS_HI, hover * 0.75f), (0.28f + 0.38f * hover) * alpha),
                    a(mix(BRASS_DARK, BRASS_BRIGHT, hover * 0.65f), (0.22f + 0.30f * hover) * alpha));
            cardTrim.end();
        }

        boolean specimen = h >= 50.0f;
        float nameY = specimen
                ? (cy + h - (subtitle != null ? 22.5f : 15.0f))
                : (subtitle != null ? cy + (h - 18.0f) * 0.5f : cy + (h - 8.0f) * 0.5f);

        float iconBox;
        float icx;
        float icy;
        if (specimen) {
            float topInset = 4.6f;
            float availIconH = Math.max(14.0f, (nameY - 2.6f) - (cy + topInset));
            // Reserve 1.07x envelope for 1.065x hover turntable zoom so 3D specimen bottom never touches bold item name
            iconBox = Mth.clamp(Math.min(availIconH / 1.075f, Math.min(w * 0.44f, 16.0f * 2.35f)), 14.0f, 36.0f);
            icx = x + w * 0.5f;
            icy = cy + topInset + availIconH * 0.5f;
        } else {
            float iconScale = h >= 32.0f ? 1.22f : 1.00f;
            iconBox = 16.0f * iconScale;
            icx = x + 9.0f + iconBox * 0.5f;
            icy = cy + h * 0.5f;
        }

        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            if (fluo > 0.004f) {
                GuiGeo itemGlow = GuiGeo.glow(g);
                itemGlow.softGlow(icx, icy, iconBox * 0.72f, iconBox * 0.70f, fluoRgb,
                        Math.min(255, Math.round((18.0f + 12.0f * hover) * fluo * alpha)));
                itemGlow.end();
            }
            ArchiveItemModel3D.renderItemSpecimen(g, font, stack, icx, icy, iconBox,
                    hover, reveal01, alpha, true, lightweight, fluoRgb, fluo * 0.32f);
        }

        int tx = Math.round(specimen ? x + 8.5f : (icx + iconBox * 0.5f + 6.5f));
        float bScale = TicketArt.crisp(0.82f);
        int badgeW = 0;
        if (badgeRight != null) {
            int rawBw = Math.max(1, font.width(badgeRight));
            float maxBadgeAlloc = Math.max(22.0f, w * 0.38f);
            if (rawBw * bScale > maxBadgeAlloc) {
                bScale = Math.max(0.56f, maxBadgeAlloc / rawBw);
            }
            badgeW = Math.round(rawBw * bScale) + 6;
        }
        int maxW = Math.max(18, Math.round(x + w - 8.0f) - tx - badgeW);
        Component name = stack != null ? stack.getHoverName() : Component.empty();
        Component plainName = Component.literal(name.getString()).withStyle(ChatFormatting.BOLD);
        text(g, font, TicketArt.fit(font, plainName, maxW), tx, nameY, a(paperInkTitle(), alpha), false);

        if (subtitle != null) {
            float sc = TicketArt.crisp(0.74f);
            int subMaxW = Math.max(18, Math.round(x + w - 8.0f) - tx);
            scaled(g, font, TicketArt.fit(font, subtitle, subMaxW / sc), tx, nameY + 9.8f, sc,
                    a(paperInkMuted(), alpha), false);
        }
        if (badgeRight != null) {
            float bx = x + w - 8.0f - font.width(badgeRight) * bScale;
            int baseVertexCol = richStyledBadge ? a(0xFFFFFFFF, alpha) : a(0xFF8E3024, alpha);
            scaled(g, font, badgeRight, bx, specimen ? nameY + 0.5f : cy + (h - 7.5f) * 0.5f, bScale, baseVertexCol, false);
        }
    }

    static void drawPerforatedCouponStrip(GuiGraphics g, Font font, List<CouponStub> stubs,
                                          float x, float y, float w, float h,
                                          int hoveredIdx, float alpha, boolean lightweight) {
        drawPerforatedCouponStrip(g, font, stubs, 0, w < 212.0f ? 2 : 4, x, y, w, h, hoveredIdx, alpha, lightweight);
    }

    static void drawPerforatedCouponStrip(GuiGraphics g, Font font, List<CouponStub> stubs,
                                          int startIndex, int cols,
                                          float x, float y, float w, float h,
                                          int hoveredIdx, float alpha, boolean lightweight) {
        if (stubs == null || stubs.isEmpty() || alpha <= 0.01f || w <= 24.0f || h <= 14.0f) return;
        int slots = (cols == 2) ? 2 : 4;

        ArchiveMaterial.litVariant(g, ArchiveMaterial.COUPON_STRIP_DECO, slots,
                x - 1.5f, y - 1.2f, w + 3.5f, h + 3.0f, 0.72f, 0.0f, alpha);

        float segW = w / slots;
        int localHover = hoveredIdx - startIndex;
        if (localHover >= 0 && localHover < slots && startIndex + localHover < stubs.size()) {
            GuiGeo hl = GuiGeo.begin(g);
            float hx0 = x + localHover * segW + 2.5f;
            hl.rect(hx0, y + 2.2f, hx0 + segW - 5.0f, y + h - 2.2f, a(0xFFFFFCF2, 0.42f * alpha));
            hl.end();
        }

        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        for (int i = 0; i < slots; i++) {
            float sx0 = x + i * segW;
            int globalIdx = startIndex + i;
            if (globalIdx < stubs.size()) {
                CouponStub stub = stubs.get(globalIdx);
                boolean hov = (globalIdx == hoveredIdx);
                float iconBox = segW < 62.0f ? 11.8f : 13.5f;
                float iconLeft = segW < 62.0f ? 4.2f : 5.0f;
                if (stub.stack() != null && !stub.stack().isEmpty() && alpha > 0.35f) {
                    float icx = sx0 + iconLeft + iconBox * 0.5f;
                    float icy = y + h * 0.5f;
                    if (fluo > 0.004f) {
                        GuiGeo cGlow = GuiGeo.glow(g);
                        cGlow.softGlow(icx, icy, iconBox * 0.70f, iconBox * 0.70f, fluoRgb,
                                Math.min(255, Math.round((15.0f + (hov ? 12.0f : 0.0f)) * fluo * alpha)));
                        cGlow.end();
                    }
                    ArchiveItemModel3D.renderItemSpecimen(g, null, stub.stack(),
                            icx, icy, iconBox,
                            hov ? 1.0f : 0.0f, 1.0f, alpha, false, lightweight, fluoRgb, fluo * 0.30f);
                }
                float tx = sx0 + iconLeft + iconBox + 2.6f;
                float avail = Math.max(14.0f, (sx0 + segW - 3.8f) - tx);
                float codeSc = oswaldScale(0.64f);
                Component codeComp = TicketArt.fit(font, oswald(stub.code()), avail / codeSc);
                scaled(g, font, codeComp, tx, y + 3.6f, codeSc, a(paperInkMuted(), 0.90f * alpha), false);

                float lblSc = TicketArt.crisp(0.76f);
                int lblCol = stub.richStyledLabel()
                        ? a(0xFFFFFFFF, alpha)
                        : a(hov ? POSTMARK_RED : paperInkTitle(), alpha);
                Component lbl = stub.label();
                if (stub.richStyledLabel()) {
                    // Proportionally shrink rich gold-coin price labels so 3~4 digit prices never cross tear seams
                    int rawW = Math.max(1, font.width(lbl));
                    if (rawW * lblSc > avail) {
                        lblSc = Math.max(0.50f, avail / (float) rawW);
                    }
                } else {
                    lbl = TicketArt.fit(font, lbl, avail / lblSc);
                }
                scaled(g, font, lbl, tx, y + h - 10.6f, lblSc, lblCol, false);
            } else {
                float wmSc = oswaldScale(0.64f);
                Component wm = oswald(String.format(Locale.ROOT, "STUB-%02d", globalIdx + 1));
                float ww = font.width(wm) * wmSc;
                scaled(g, font, wm, sx0 + (segW - ww) * 0.5f, y + (h - 5.5f) * 0.5f, wmSc,
                        a(PAPER_INK_FAINT, 0.58f * alpha), false);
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
        float stubX = x + w * TICKET_STUB_FRACTION;

        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        if (stack != null && !stack.isEmpty() && alpha > 0.35f) {
            float icx = x + padL + 15.0f;
            float icy = cy + h * 0.5f;
            if (fluo > 0.004f) {
                GuiGeo sGlow = GuiGeo.glow(g);
                sGlow.softGlow(icx, icy, 11.5f, 11.5f, fluoRgb,
                        Math.min(255, Math.round((16.0f + 12.0f * hover) * fluo * alpha)));
                sGlow.end();
            }
            ArchiveItemModel3D.renderItemSpecimen(g, font, stack,
                    icx, icy, 16.0f,
                    hover, reveal01, alpha, true, lightweight, fluoRgb, fluo * 0.32f);
        }

        int tx = Math.round(x + padL + 27.5f);
        int maxW = Math.max(16, Math.round(stubX - 4.5f) - tx);
        Component name = stack != null
                ? Component.literal(stack.getHoverName().getString()).withStyle(ChatFormatting.BOLD)
                : Component.empty();
        text(g, font, TicketArt.fit(font, name, maxW), tx, cy + 5.0f, a(paperInkTitle(), alpha), false);

        Component slotHint = Component.translatable("screen.habitrain_core.role_archive.shop_slot", slotIndex + 1);
        float sc = TicketArt.crisp(0.72f);
        scaled(g, font, TicketArt.fit(font, slotHint, maxW / sc), tx, cy + 15.8f, sc,
                a(paperInkMuted(), alpha), false);

        float stubCx = (stubX + (x + w - padR)) * 0.5f;
        float stubW = Math.max(14.0f, (x + w - padR) - stubX - 3.0f);
        float tiny = oswaldScale(0.64f);
        Component stubNo = oswald(String.format(Locale.ROOT, "NO.%02d", slotIndex + 1));
        if (font.width(stubNo) * tiny > stubW) {
            tiny = Math.max(0.52f, stubW / Math.max(1.0f, font.width(stubNo)));
        }
        scaled(g, font, stubNo, stubCx - font.width(stubNo) * tiny * 0.5f, cy + 4.2f, tiny,
                a(PAPER_INK_SEPIA, 0.90f * alpha), false);

        float pScale = Math.min(TicketArt.crisp(0.82f), stubW / Math.max(1, font.width(priceComp)));
        pScale = Math.max(0.50f, pScale);
        scaled(g, font, priceComp, stubCx - font.width(priceComp) * pScale * 0.5f, cy + h - 11.8f, pScale,
                a(0xFFFFFFFF, alpha), false);
    }

    // ==================== 8. 程序化 3D 铸造拉丝黄铜珐琅铭牌按钮、分割线与终止印记 ====================

    static void drawBrassPlateButton(GuiGraphics g, Font font, int x, int y, int w, int h,
                                     @Nullable Component label, float hover, int accent,
                                     float alpha, boolean primary) {
        if (alpha <= 0.01f || w <= 2 || h <= 2) return;
        ArchiveHardware3D.drawBrassButton3D(g, x, y, w, h, primary, hover, alpha);
        if (w > 8 && h > 8) {
            GuiGeo trim = GuiGeo.begin(g);
            float outerCut = Math.min(2.4f, Math.min(w, h) * 0.22f);
            float inset = primary ? 1.5f : 1.9f;
            int hiCol = primary ? a(BRASS_DARK, (0.34f + 0.22f * hover) * alpha)
                    : a(mix(BRASS_MID, liftFactionAccentHsl(accent), 0.28f * hover), (0.48f + 0.38f * hover) * alpha);
            int loCol = primary ? a(BRASS_SHADOW, 0.28f * alpha)
                    : a(BRASS_DARK, (0.36f + 0.28f * hover) * alpha);
            NocturnalMotion.drawMiteredChamferRing(trim,
                    x + inset, y + inset - hover * 0.4f, w - inset * 2.0f, h - inset * 2.0f,
                    NocturnalMotion.innerChamfer(outerCut, inset), 0.58f, hiCol, loCol);
            trim.end();
        }
        if (label != null) {
            int col = primary ? PAPER_INK_TITLE : mix(INK_BRIGHT, BRASS_HI, hover * 0.85f);
            centered(g, font, TicketArt.fit(font, label, w - 10),
                    x + w * 0.5f, y + (h - 8) / 2.0f - hover * 0.4f, a(col, alpha), !primary);
        }
    }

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

        geo.quad(x0, y, cZero, xm0, y - haloHt, cHalo, xm0, y + haloHt, cHalo, x0, y, cZero);
        if (xm1 > xm0 + 0.1f) {
            geo.quad(xm0, y - haloHt, cHalo, xm1, y - haloHt, cHalo, xm1, y + haloHt, cHalo, xm0, y + haloHt, cHalo);
        }
        geo.quad(xm1, y - haloHt, cHalo, x1, y, cZero, x1, y, cZero, xm1, y + haloHt, cHalo);

        geo.quad(x0, y, cZero, xm0, y - ht, cPeak, xm0, y + ht, cPeak, x0, y, cZero);
        if (xm1 > xm0 + 0.1f) {
            geo.quad(xm0, y - ht, cPeak, xm1, y - ht, cPeak, xm1, y + ht, cPeak, xm0, y + ht, cPeak);
        }
        geo.quad(xm1, y - ht, cPeak, x1, y, cZero, x1, y, cZero, xm1, y + ht, cPeak);
    }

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

    static void softChamferBox(GuiGeo geo, float x, float y, float w, float h, float cut,
                               int fillTop, int fillBot, int strokeCol, float alpha) {
        if (w <= 2.0f || h <= 2.0f || alpha <= 0.01f) return;
        float c = Mth.clamp(cut, 0.8f, Math.min(w, h) * 0.38f);
        if (((fillTop | fillBot) >>> 24) > 0) {
            NocturnalMotion.drawMiteredChamferFill(geo, x, y, w, h, c, fillTop, fillBot);
        }
        if (((strokeCol >>> 24) & 0xFF) > 0) {
            NocturnalMotion.drawMiteredChamferRing(geo, x, y, w, h, c, 0.72f, strokeCol, strokeCol);
        }
    }

    static void brassRule(GuiGeo geo, float x0, float x1, float y, int color, float alpha, boolean withDiamond) {
        softOrnateRule(geo, x0, x1, y, color, color, alpha, withDiamond);
    }

    static void endMark(GuiGeo geo, float cx, float cy, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        int ruleCol = paperRuleCol();
        float fluo = ArchiveMaterial.fluorescenceStrength();
        int gemCol = fluo > 0.004f ? mix(accent, ArchiveMaterial.detailFluorescentRgb(), fluo * 0.55f) : accent;
        taperedHorizQuad(geo, cx - 44.0f, cx - 7.5f, cy, 0.36f, ruleCol, 0.68f * alpha);
        taperedHorizQuad(geo, cx + 7.5f, cx + 44.0f, cy, 0.36f, ruleCol, 0.68f * alpha);
        geo.ring(cx, cy, 2.3f, 3.1f, a(gemCol, 0.72f * alpha));
        geo.diamond(cx, cy, 1.45f, 1.45f, a(gemCol, 0.90f * alpha));
        geo.disc(cx - 5.8f, cy, 0.65f, a(ruleCol, 0.65f * alpha));
        geo.disc(cx + 5.8f, cy, 0.65f, a(ruleCol, 0.65f * alpha));
    }

    // ==================== 9. 阵营像素标识贴图与非角色徽记渲染 ====================

    static void factionEmblem(GuiGraphics g, @Nullable ResourceLocation spriteId,
                              @Nullable ResourceLocation fallbackPng,
                              float cx, float cy, float targetHeight, float alpha) {
        factionEmblemTinted(g, spriteId, fallbackPng, cx, cy, targetHeight, 1.0f, 1.0f, 1.0f, alpha);
    }

    static void factionEmblemTinted(GuiGraphics g, @Nullable ResourceLocation spriteId,
                                    @Nullable ResourceLocation fallbackPng,
                                    float cx, float cy, float targetHeight,
                                    float red, float green, float blue, float alpha) {
        if (alpha <= 0.004f || targetHeight <= 1.0f || (spriteId == null && fallbackPng == null)) return;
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
                    g.blit(0, 0, 0, 14, 17, sprite, red, green, blue, clampedAlpha);
                    g.flush();
                } finally {
                    g.pose().popPose();
                }
            } else if (fallbackPng != null) {
                int tintRgb = (Mth.clamp(Math.round(red * 255.0f), 0, 255) << 16)
                        | (Mth.clamp(Math.round(green * 255.0f), 0, 255) << 8)
                        | Mth.clamp(Math.round(blue * 255.0f), 0, 255);
                blitTexturedQuadColor(g, fallbackPng, x0, y0, x0 + drawW, y0 + drawH, a(0xFF000000 | tintRgb, clampedAlpha));
            }
        } finally {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
        }
    }

    static void blitTexturedQuad(GuiGraphics g, ResourceLocation tex,
                                 float x0, float y0, float x1, float y1, float alpha) {
        blitTexturedQuadColor(g, tex, x0, y0, x1, y1, a(0xFFFFFFFF, alpha));
    }

    private static void blitTexturedQuadColor(GuiGraphics g, ResourceLocation tex,
                                              float x0, float y0, float x1, float y1, int col) {
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        Matrix4f pose = g.pose().last().pose();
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
        if (entry instanceof Item || entry instanceof RoleArchiveCatalog.CarriedItemEntry || entry instanceof AreasSettings) {
            if (alpha > 0.45f) {
                ItemStack stack = entry instanceof RoleArchiveCatalog.CarriedItemEntry carried
                        ? carried.stack()
                        : (entry instanceof Item item
                        ? item.getDefaultInstance()
                        : Items.FILLED_MAP.getDefaultInstance());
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
        return NocturnalMotion.isSafeTextAlpha(color);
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
