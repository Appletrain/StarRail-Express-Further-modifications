package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static io.wifi.starrailexpress.client.gui.TrainHudChrome.BRASS;
import static io.wifi.starrailexpress.client.gui.TrainHudChrome.BRASS_DIM;
import static io.wifi.starrailexpress.client.gui.TrainHudChrome.BRASS_HI;
import static io.wifi.starrailexpress.client.gui.TrainHudChrome.TEXT_PRIMARY;

public final class RoundWelcomeHudRenderer {
    private static final int RISER_WELCOME_TIME = 200;
    static final int DURATION = 7 * 20;
    private static final int MAP_CUE = 98;
    private static final String PREFIX = "hud.habitrain_core.boarding.";
    private static final Component WELCOME = Component.translatable(PREFIX + "welcome");
    private static final Component JUMP = Component.translatable(PREFIX + "jump");
    private static final Component NO_JUMP = Component.translatable(PREFIX + "no_jump");
    private static final int SHADE_CORE_MID = 0xD8070F20;
    private static final int SHADE_CORE_EDGE = 0xBE091328;
    private static final int SHADE_CLEAR = 0x00081022;
    private static final int JUMP_ALLOW_TEXT = 0xFF6EE3A2;
    private static final int JUMP_ALLOW_BG = 0xC80C241E;
    private static final int JUMP_ALLOW_TRIM = 0xFF47A877;
    private static final int JUMP_DENY_TEXT = 0xFFFF9A6A;
    private static final int JUMP_DENY_BG = 0xC82A1514;
    private static final int JUMP_DENY_TRIM = 0xFFC86D4B;

    private static @Nullable RoleAnnouncementText announcedRole;
    private static @Nullable Layout cached;

    private RoundWelcomeHudRenderer() {}

    public static void setAnnouncedRole(@Nullable RoleAnnouncementText role) {
        announcedRole = role;
    }

    static int withAlpha(int rgb, float alpha) {
        int opacity = (int) (Math.clamp(alpha, 0f, 1f) * 255);
        return opacity < 4 ? 0 : opacity << 24 | rgb & 0xFFFFFF;
    }

    /**
     * HSL 空间提亮阵营强调色：保持原有色相与高饱和度，避免对 R/G/B 等量加常数导致深红杀手色发粉发白。
     */
    static int resolveAccentRgb(boolean looseEnds, int roleColour) {
        if (looseEnds) return 0xE84A52;
        int rgb = roleColour & 0xFFFFFF;
        if (rgb == 0) return TEXT_PRIMARY & 0xFFFFFF;
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        int brightness = (red * 3 + green * 6 + blue) / 10;

        float rf = red / 255.0f;
        float gf = green / 255.0f;
        float bf = blue / 255.0f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float l = (max + min) * 0.5f;
        if (brightness >= 150 && l >= 0.48f) {
            return rgb;
        }
        float delta = max - min;
        if (delta < 1.0e-4f) {
            int gray = Math.clamp(Math.round(Math.max(l, 0.62f) * 255.0f), 0, 255);
            return gray << 16 | gray << 8 | gray;
        }
        float s = l > 0.5f ? delta / (2.0f - max - min) : delta / (max + min);
        float h;
        if (max == rf) {
            h = ((gf - bf) / delta + (gf < bf ? 6.0f : 0.0f)) / 6.0f;
        } else if (max == gf) {
            h = ((bf - rf) / delta + 2.0f) / 6.0f;
        } else {
            h = ((rf - gf) / delta + 4.0f) / 6.0f;
        }

        // 深蓝区间视觉明度偏低，适度提高目标亮度下限；红/紫/绿区间控制在 0.58 以保持浓郁饱和度
        float minLightness = (h >= 0.55f && h <= 0.78f) ? 0.63f : 0.58f;
        float targetL = Math.max(l, minLightness);
        float targetS = s >= 0.22f ? Mth.clamp(Math.max(s * 0.86f, 0.68f), 0.65f, 0.86f) : s;
        return hslToRgb(h, targetS, targetL);
    }

    private static int hslToRgb(float h, float s, float l) {
        if (s <= 1.0e-4f) {
            int v = Math.clamp(Math.round(l * 255.0f), 0, 255);
            return v << 16 | v << 8 | v;
        }
        float q = l < 0.5f ? l * (1.0f + s) : l + s - l * s;
        float p = 2.0f * l - q;
        int r = Math.clamp(Math.round(hueToChannel(p, q, h + 1.0f / 3.0f) * 255.0f), 0, 255);
        int g = Math.clamp(Math.round(hueToChannel(p, q, h) * 255.0f), 0, 255);
        int b = Math.clamp(Math.round(hueToChannel(p, q, h - 1.0f / 3.0f) * 255.0f), 0, 255);
        return r << 16 | g << 8 | b;
    }

    private static float hueToChannel(float p, float q, float t) {
        float u = t - (float) Math.floor(t);
        if (u < 1.0f / 6.0f) return p + (q - p) * 6.0f * u;
        if (u < 0.5f) return q;
        if (u < 2.0f / 3.0f) return p + (q - p) * (2.0f / 3.0f - u) * 6.0f;
        return p;
    }

    private static float ease(float elapsed, float start, float duration) {
        float phase = Math.clamp((elapsed - start) / duration, 0f, 1f);
        return phase * phase * (3 - 2 * phase);
    }

    record Animation(float shade, float metal, float spread, float lift, float header, float title,
                     float titleScale, float goal, float premise, float jump, float shine, float pulse) {}

    static int elapsedTicks(int welcomeTime) {
        return RISER_WELCOME_TIME - welcomeTime;
    }

    static float continuousElapsedTicks(int welcomeTime, float partialTick) {
        if (welcomeTime <= 0 || welcomeTime >= RISER_WELCOME_TIME) {
            return 0.0f;
        }
        return (RISER_WELCOME_TIME - 1 - welcomeTime) + Mth.clamp(partialTick, 0.0f, 1.0f);
    }

    static Animation computeState(float elapsed, boolean reduced) {
        float arrive = ease(elapsed, 0, 5);
        float spread = ease(elapsed, 10, 8) * (1 - ease(elapsed, DURATION - 10, 6));
        float lift = 1 - ease(elapsed, 9, 5) + ease(elapsed, DURATION - 7, 4);
        float reveal = Math.clamp((elapsed - 14) / 6f, 0f, 1f);
        float zoom = (1 - reveal) * (1 - reveal) * (1 - reveal);
        int retract = DURATION - 13;
        float exit = 1 - ease(elapsed, retract, 6);
        float shine = (elapsed - (elapsed < MAP_CUE ? 17 : MAP_CUE)) / 9f;
        return new Animation(arrive * (1 - ease(elapsed, retract, 12)),
                arrive * (1 - ease(elapsed, DURATION - 6, 5)), reduced ? 1 : spread, reduced ? 0 : lift,
                ease(elapsed, 16, 4) * (1 - ease(elapsed, retract, 3)),
                (1 - zoom) * exit, reduced ? 1 : 1 + zoom * .14f,
                ease(elapsed, 21, 6) * exit, ease(elapsed, 56, 3) * exit,
                ease(elapsed, MAP_CUE, 4) * (1 - ease(elapsed, DURATION - 10, 8)),
                reduced ? -1 : shine, reduced ? 0 : Math.max(0, 1 - Math.abs(elapsed - 57) / 4f));
    }

    private record Layout(RoleAnnouncementText role, boolean looseEnds, int killers, int targets, int width,
                          Language language, Component title, Component premise, List<Component> lines,
                          int maxGoalLineWidth) {}

    public static void clear() {
        cached = null;
        announcedRole = null;
    }

    private static String plain(Component text, String fallback) {
        String value = TrainHudChrome.cleanPlainText(text);
        if (value.isBlank() || text.getContents() instanceof TranslatableContents translation
                && value.equals(translation.getKey())) {
            return Component.translatable(fallback).getString();
        }
        return value;
    }

    private static Layout layout(Font font, RoleAnnouncementText role, boolean looseEnds, int killers,
                                 int targets, int width) {
        Language language = Language.getInstance();
        if (cached != null && cached.role == role && cached.looseEnds == looseEnds && cached.killers == killers
                && cached.targets == targets && cached.width == width && cached.language == language) {
            return cached;
        }
        Component name = looseEnds ? Component.translatable("announcement.star.role.loose_end") : role.roleText;
        Component title = Component.literal(plain(name, "announcement.star.role.unknown")).withStyle(Style.EMPTY.withBold(true));
        Component premise = looseEnds ? Component.translatable("announcement.star.loose_ends.premise")
                : role.premiseText.apply(killers);
        if (!looseEnds && premise.getContents() instanceof TranslatableContents translation
                && ("announcement.star.premise".equals(translation.getKey())
                || "announcement.star.premises".equals(translation.getKey()))) {
            Component count = Component.literal(Integer.toString(killers)).withColor(BRASS_HI & 0xFFFFFF);
            premise = Component.translatable(PREFIX + (killers == 1 ? "killer" : "killers"), count);
        }
        Component goal = looseEnds ? Component.translatable("announcement.star.loose_ends.goal")
                : role.goalText.apply(targets);
        if (goal != null && goal.getContents() instanceof TranslatableContents translation
                && translation.getKey().startsWith("announcement.star.goals.") && translation.getArgs().length == 0) {
            String shortKey = PREFIX + "goal." + translation.getKey().substring("announcement.star.goals.".length());
            if (language.has(shortKey)) goal = Component.translatable(shortKey);
        }
        String objective = plain(goal, PREFIX + "goal.fallback").replaceAll("\\s+", " ");
        List<Component> lines = wrapGoal(font.getSplitter(), objective, width);
        int maxGoalW = 0;
        for (Component line : lines) {
            maxGoalW = Math.max(maxGoalW, font.width(line));
        }
        cached = new Layout(role, looseEnds, killers, targets, width, language, title, premise, lines, maxGoalW);
        return cached;
    }

    static int goalWidth(int screenWidth) {
        return Math.min(screenWidth - 32, Math.clamp(screenWidth / 2, 270, 390));
    }

    static List<Component> wrapGoal(StringSplitter splitter, String text, int width) {
        int measured = (int) Math.ceil(splitter.stringWidth(text));
        if (measured <= width) return List.of(Component.literal(text));

        // 优先在中文标点或语义分隔符处寻找最接近视觉中点的断点，避免将「黑票」等双字词生硬劈开
        int semanticBreak = findSemanticBreak(splitter, text, width, measured);
        if (semanticBreak > 0) {
            String firstPart = text.substring(0, semanticBreak).strip();
            String secondPart = text.substring(semanticBreak).strip();
            if (!firstPart.isEmpty() && !secondPart.isEmpty()) {
                int secondMeasured = (int) Math.ceil(splitter.stringWidth(secondPart));
                if (secondMeasured > width) {
                    int limit = width - (int) Math.ceil(splitter.stringWidth("…"));
                    secondPart = splitter.plainHeadByWidth(secondPart, limit, Style.EMPTY).stripTrailing() + "…";
                }
                return List.of(Component.literal(firstPart), Component.literal(secondPart));
            }
        }

        int balanced = Math.min(width, measured / 2 + 15);
        var rows = splitter.splitLines(text, balanced, Style.EMPTY);
        if (rows.size() > 2 && balanced < width) rows = splitter.splitLines(text, width, Style.EMPTY);
        Component first = Component.literal(rows.getFirst().getString().strip());
        if (rows.size() == 1) return List.of(first);
        String second = rows.get(1).getString().strip();
        if (rows.size() > 2) {
            int limit = width - (int) Math.ceil(splitter.stringWidth("…"));
            second = splitter.plainHeadByWidth(second, limit, Style.EMPTY).stripTrailing() + "…";
        }
        return List.of(first, Component.literal(second));
    }

    private static int findSemanticBreak(StringSplitter splitter, String text, int width, int measured) {
        float targetFirst = Math.min(width, measured * 0.5f + 6.0f);
        int bestFitBothIdx = -1;
        float bestFitBothScore = Float.MAX_VALUE;
        int bestLongFirstIdx = -1;
        float bestLongFirstScore = Float.MAX_VALUE;

        int len = text.length();
        for (int i = 1; i < len - 1; i++) {
            char ch = text.charAt(i - 1);
            char next = text.charAt(i);
            if (!isSemanticBreakAfter(ch, next)) {
                continue;
            }
            String left = text.substring(0, i).strip();
            String right = text.substring(i).strip();
            if (left.isEmpty() || right.isEmpty()) {
                continue;
            }
            int w1 = (int) Math.ceil(splitter.stringWidth(left));
            if (w1 > width || w1 < Math.min(width * 0.32f, measured * 0.24f)) {
                continue;
            }
            int w2 = (int) Math.ceil(splitter.stringWidth(right));
            if (w2 <= width && w2 >= measured * 0.16f) {
                float score = Math.abs(w1 - targetFirst);
                if (score < bestFitBothScore) {
                    bestFitBothScore = score;
                    bestFitBothIdx = i;
                }
            } else if (measured > width * 1.9f && w1 >= width * 0.48f) {
                float score = Math.abs(w1 - width * 0.82f);
                if (score < bestLongFirstScore) {
                    bestLongFirstScore = score;
                    bestLongFirstIdx = i;
                }
            }
        }
        return bestFitBothIdx > 0 ? bestFitBothIdx : bestLongFirstIdx;
    }

    private static boolean isSemanticBreakAfter(char prev, char next) {
        if (prev == '—') {
            return next != '—';
        }
        if (prev == '。' || prev == '！' || prev == '？' || prev == '；'
                || prev == '，' || prev == '、' || prev == '：') {
            return next != '”' && next != '’' && next != '）' && next != '》' && next != '】';
        }
        return (prev == '.' || prev == ';' || prev == ',' || prev == ':' || prev == '!' || prev == '?')
                && Character.isWhitespace(next);
    }

    /**
     * 独立高帧率 HUD 渲染入口（由 {@code HudRegistrar} 挂在原生 {@code HudRenderCallback}）。
     */
    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null
                || client.screen != null || client.options.hideGui) {
            return;
        }
        int welcomeTime = RoundTextRenderer.welcomeTime;
        RoleAnnouncementText role = announcedRole;
        if (welcomeTime <= 0 || role == null) {
            return;
        }
        float partialTick = deltaTracker == null ? 0.0f : deltaTracker.getGameTimeDeltaPartialTick(true);
        float elapsed = continuousElapsedTicks(welcomeTime, partialTick);
        if (elapsed <= 0.0f || elapsed >= DURATION) {
            return;
        }
        boolean looseEnds = SREGameWorldComponent.KEY.get(client.player.level()).getGameMode().isLooseEndMode();
        boolean reduced = ClientVisualPreferences.isLightweightInventory()
                || client.options.screenEffectScale().get() <= 0.01;
        boolean jumpAvailable = SREClient.gameComponent != null && SREClient.gameComponent.isJumpAvailable();
        renderWelcomeHud(client.font, graphics, elapsed, role, looseEnds,
                RoundTextRenderer.killers, RoundTextRenderer.targets, jumpAvailable, reduced);
    }

    public static void renderWelcomeHud(Font font, GuiGraphics graphics, float elapsed, RoleAnnouncementText role,
                                        boolean looseEnds, int killers, int targets, boolean jumpAvailable,
                                        boolean reduced) {
        if (elapsed <= 0.0f || elapsed >= DURATION || role == null) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        Layout layout = layout(font, role, looseEnds, killers, targets, goalWidth(width));
        Animation anim = computeState(elapsed, reduced);
        int accent = resolveAccentRgb(looseEnds, role.colour);
        int extra = (layout.lines.size() - 1) * (font.lineHeight + 3);
        float scale = Math.clamp(height / 320f, 0.84f, 1.10f);
        float titleScale = Math.min(2.95f * scale, (width - 36f) / (1.14f * Math.max(1, font.width(layout.title))));

        // 整体纵向锚点微上移至约 height * 0.375f（480×270 紧凑档同样确保双行职责 + 底栏不碰 50% 屏幕准星）
        float baseCenterY = Math.max(76.0f, height * 0.375f);
        float originY = baseCenterY - extra * 0.5f;
        float headerY = -34.0f * scale;
        float titleY = -11.5f * scale;
        float goalStartY = 11.5f * scale;
        float premiseY = 27.5f * scale + extra;
        float bottomRuleY = premiseY + 10.0f * scale;

        float headerScale = 0.92f * scale;
        float headerHalf = font.width(WELCOME) * headerScale * 0.5f;
        float titleVisualHalf = font.width(layout.title) * titleScale * 0.5f;
        float contentHalfW = Math.max(Math.max(layout.maxGoalLineWidth * 0.5f, titleVisualHalf + 14.0f), 112.0f * scale);
        contentHalfW = Math.min(contentHalfW, width * 0.43f);

        graphics.pose().pushPose();
        try {
            graphics.pose().translate(width / 2f, originY, 0);
            drawCinemaShade(graphics, width, contentHalfW, headerY - 10.0f * scale, bottomRuleY + 5.0f * scale,
                    scale, accent, anim);
            drawTopBrass(graphics, headerY + (titleY - headerY) * anim.lift, headerHalf, contentHalfW, accent, anim);
            drawCenteredText(graphics, font, WELCOME, 0.0f, headerY, headerScale, BRASS_HI, anim.header);
            drawCenteredText(graphics, font, layout.title, 0.0f, titleY, titleScale * anim.titleScale, accent, anim.title);

            float goalY = goalStartY + (reduced ? 0.0f : 2.8f * (1.0f - anim.goal));
            for (Component line : layout.lines) {
                drawCenteredText(graphics, font, line, 0.0f, goalY, 1.0f, TEXT_PRIMARY, anim.goal);
                goalY += font.lineHeight + 3;
            }

            drawBottomPremiseAndJump(graphics, font, width, layout.premise, jumpAvailable, premiseY, bottomRuleY,
                    contentHalfW, scale, anim);
        } finally {
            graphics.pose().popPose();
        }
    }

    /**
     * Art Deco 水平电影暗带：使用 {@link GuiGeo}（{@code position_color.fsh} 无 0.1 alpha 丢弃阈值）绘制，
     * 纵向由上下全透明平滑过渡至中部深午夜蓝，横向两侧丝滑渐隐，高度随单/双行职责自适应且退场同步收拢。
     */
    private static void drawCinemaShade(GuiGraphics graphics, int screenWidth, float contentHalfW,
                                        float coreTop, float coreBottom, float scale, int accent, Animation anim) {
        if (anim.shade <= 0.004f) {
            return;
        }
        float breath = 0.62f + 0.38f * anim.spread;
        float verticalBreath = 0.78f + 0.22f * anim.shade;
        float midY = (coreTop + coreBottom) * 0.5f;
        float halfCoreH = (coreBottom - coreTop) * 0.5f * verticalBreath;
        float featherH = 20.0f * scale * verticalBreath;
        float totalHalfH = Math.max(1.0f, halfCoreH + featherH);

        float plateauHalf = Math.min(screenWidth * 0.36f, Math.max(96.0f * scale, (contentHalfW + 18.0f) * breath));
        float outerHalf = Math.min(screenWidth * 0.495f, plateauHalf + Math.max(84.0f, 126.0f * scale) * breath);
        float coreSpanX = plateauHalf * 0.68f;
        float featherSpanX = Math.max(1.0f, outerHalf - coreSpanX);
        float coreSpanY = halfCoreH * 0.52f;
        float featherSpanY = Math.max(1.0f, totalHalfH - coreSpanY);

        final int cols = 24;
        final int rows = 14;
        int[][] gridColors = new int[rows + 1][cols + 1];
        for (int r = 0; r <= rows; r++) {
            float vr = (r / (float) rows) * 2.0f - 1.0f;
            float y = midY + vr * totalHalfH;
            float absDy = Math.abs(y - midY);
            float py = Math.max(0.0f, (absDy - coreSpanY) / featherSpanY);
            int baseTone = TransitionFx.mixRgb(SHADE_CORE_MID, SHADE_CORE_EDGE, Math.min(1.0f, absDy / totalHalfH));
            int baseArgb = (SHADE_CORE_MID & 0xFF000000) | (baseTone & 0x00FFFFFF);
            for (int c = 0; c <= cols; c++) {
                float vc = (c / (float) cols) * 2.0f - 1.0f;
                float x = vc * outerHalf;
                float px = Math.max(0.0f, (Math.abs(x) - coreSpanX) / featherSpanX);
                float radial = Math.min(1.0f, (float) Math.hypot(px, py));
                float cosineWeight = 0.5f * (1.0f + Mth.cos(radial * Mth.PI));
                gridColors[r][c] = scaleArgbAlpha(baseArgb, anim.shade * cosineWeight);
            }
        }

        GuiGeo geo = GuiGeo.begin(graphics);
        for (int r = 0; r < rows; r++) {
            float yA = midY + ((r / (float) rows) * 2.0f - 1.0f) * totalHalfH;
            float yB = midY + (((r + 1) / (float) rows) * 2.0f - 1.0f) * totalHalfH;
            for (int c = 0; c < cols; c++) {
                float xA = ((c / (float) cols) * 2.0f - 1.0f) * outerHalf;
                float xB = (((c + 1) / (float) cols) * 2.0f - 1.0f) * outerHalf;
                geo.quad(xA, yA, gridColors[r][c],
                        xA, yB, gridColors[r + 1][c],
                        xB, yB, gridColors[r + 1][c + 1],
                        xB, yA, gridColors[r][c + 1]);
            }
        }
        geo.end();

        if (anim.title > 0.02f) {
            int ambientTint = TransitionFx.mixRgb(accent, BRASS, 0.38f);
            GuiGeo glow = GuiGeo.glow(graphics);
            glow.softGlow(0.0f, midY - 6.0f * scale, plateauHalf * 0.92f, halfCoreH * 1.1f,
                    ambientTint, Math.round(24.0f * anim.shade * anim.title));
            glow.end();
        }
    }

    /**
     * 顶部 Art Deco 黄铜冠饰：平滑抗锯齿切角菱形（内嵌阵营宝石芯）、与正文宽度匹配的连续顶点色渐隐双轨、
     * 阶梯翼肋与连续渐变扫光（无任何像素阶梯块）。
     */
    private static void drawTopBrass(GuiGraphics graphics, float centerY, float headerHalf, float contentHalfW,
                                     int accent, Animation anim) {
        if (anim.metal <= 0.004f) {
            return;
        }
        float claspX = 7.0f + (headerHalf + 5.5f) * anim.spread;
        float railStart = claspX + 5.6f;
        float targetSpan = Math.max(46.0f, contentHalfW + 14.0f - railStart);
        float railLen = 8.0f + (targetSpan - 8.0f) * anim.spread;
        float railEnd = railStart + railLen;

        int brassHi = RailArt.a(BRASS_HI, anim.metal);
        int brassMid = RailArt.a(BRASS, anim.metal * 0.95f);
        int brassDim = RailArt.a(BRASS_DIM, anim.metal * 0.88f);
        int brassClearHi = RailArt.a(BRASS_HI, 0.0f);
        int brassClearDim = RailArt.a(BRASS_DIM, 0.0f);
        int bezel = RailArt.a(0xFF0A1226, anim.metal * 0.94f);
        int gemCore = RailArt.a(accent, anim.metal);
        int gemSpec = RailArt.a(GuiGeo.lerpColor(accent, 0xFFFFFFFF, 0.45f), anim.metal);

        GuiGeo geo = GuiGeo.begin(graphics);
        for (int side = -1; side <= 1; side += 2) {
            float sx0 = side * railStart;
            float sxMid = side * (railStart + railLen * 0.58f);
            float sx1 = side * railEnd;

            // 连续顶点色渐隐双轨（主亮铜轨 + 下缘暗铜细伴线）
            geo.line(sx0, centerY - 0.85f, sxMid, centerY - 0.85f, 1.05f, brassHi, brassMid);
            geo.line(sxMid, centerY - 0.85f, sx1, centerY - 0.85f, 0.95f, brassMid, brassClearHi);
            geo.line(sx0, centerY + 1.15f, sxMid, centerY + 1.15f, 0.70f, brassMid, brassDim);
            geo.line(sxMid, centerY + 1.15f, sx1 * 0.92f, centerY + 1.15f, 0.60f, brassDim, brassClearDim);

            // Art Deco 阶梯短翼肋
            for (int k = 0; k < 3; k++) {
                float offset = 3.2f + k * 3.8f;
                if (offset >= railLen * 0.65f) break;
                float fx = side * (railStart + offset);
                float halfH = (2.8f - k * 0.65f) * (0.4f + 0.6f * anim.spread);
                geo.line(fx, centerY - halfH, fx, centerY + halfH + 0.3f, 0.8f,
                        RailArt.a(k == 0 ? BRASS_HI : BRASS, anim.metal * (0.92f - k * 0.22f)));
            }

            // 抗锯齿切角立面菱形扣 + 阵营宝石高光芯
            float cx = side * claspX;
            float rx = 4.4f;
            float ry = 4.2f;
            geo.tri(cx, centerY - ry, brassHi, cx - rx, centerY, brassMid, cx, centerY, brassHi);
            geo.tri(cx, centerY - ry, brassHi, cx, centerY, brassMid, cx + rx, centerY, brassMid);
            geo.tri(cx - rx, centerY, brassMid, cx, centerY + ry, brassDim, cx, centerY, brassDim);
            geo.tri(cx, centerY, brassMid, cx, centerY + ry, brassDim, cx + rx, centerY, brassDim);
            geo.diamondOutline(cx, centerY, rx, ry, 0.7f, brassHi);
            geo.diamond(cx, centerY, 2.5f, 2.35f, bezel);
            geo.diamond(cx, centerY, 1.75f, 1.65f, gemCore);
            geo.diamond(cx - 0.35f, centerY - 0.35f, 0.65f, 0.65f, gemSpec);
        }
        geo.end();

        // 连续平滑高斯渐变光带扫光（替代旧版二值白色方块）
        if (anim.shine > -0.18f && anim.shine < 1.22f) {
            float sweepCenter = Mth.clamp(anim.shine, -0.18f, 1.22f);
            float bandHalf = 0.22f;
            float t0 = Mth.clamp(sweepCenter - bandHalf, 0.0f, 1.0f);
            float tMid = Mth.clamp(sweepCenter, 0.0f, 1.0f);
            float t1 = Mth.clamp(sweepCenter + bandHalf, 0.0f, 1.0f);
            float envelope = 1.0f - Mth.clamp(Math.abs(anim.shine - 0.5f) / 0.72f, 0.0f, 1.0f);
            int peak = RailArt.a(0xFFFFF4C8, 0.72f * anim.metal * envelope);
            int zero = RailArt.a(0xFFFFF4C8, 0.0f);

            GuiGeo sheen = GuiGeo.glow(graphics);
            for (int side = -1; side <= 1; side += 2) {
                if (t1 - t0 > 0.01f) {
                    float x0 = side * (railStart + railLen * t0);
                    float xMid = side * (railStart + railLen * tMid);
                    float x1 = side * (railStart + railLen * t1);
                    if (Math.abs(xMid - x0) > 0.3f) {
                        sheen.line(x0, centerY - 0.1f, xMid, centerY - 0.1f, 2.1f, zero, peak);
                    }
                    if (Math.abs(x1 - xMid) > 0.3f) {
                        sheen.line(xMid, centerY - 0.1f, x1, centerY - 0.1f, 2.1f, peak, zero);
                    }
                }
                float claspGlow = Math.max(0.0f, 1.0f - Math.abs(anim.shine) / 0.24f);
                if (claspGlow > 0.02f) {
                    sheen.softGlow(side * claspX, centerY, 7.5f, 6.5f, 0xFFFFF0B8,
                            Math.round(95.0f * claspGlow * anim.metal));
                }
            }
            sheen.end();
        }
    }

    /**
     * 底部态势与地图跳跃规则整合行 + 细黄铜收口线：
     * 将原本在顶栏撞车的「本图可以跳跃 / 本图无法跳跃」收编至此，以黄铜菱形分隔并以鲜明状态微胶囊呈现。
     */
    private static void drawBottomPremiseAndJump(GuiGraphics graphics, Font font, int screenWidth,
                                                 Component premise, boolean jumpAvailable, float premiseY,
                                                 float bottomRuleY, float contentHalfW, float scale, Animation anim) {
        Component jumpText = jumpAvailable ? JUMP : NO_JUMP;
        float textScale = Math.min(0.92f * scale,
                (screenWidth - 64.0f) / Math.max(1.0f, font.width(premise) + font.width(jumpText) + 34.0f));
        textScale = Math.max(0.68f, textScale);

        float premiseW = font.width(premise) * textScale;
        float jumpTextW = font.width(jumpText) * textScale;
        float pillPadX = 5.5f * scale;
        float pillW = jumpTextW + pillPadX * 2.0f;
        float pillH = Math.max(10.5f, (font.lineHeight + 3.0f) * textScale);
        float sepSpan = 13.0f * scale;

        float jumpBlend = anim.jump;
        float extraRight = (sepSpan + pillW) * jumpBlend;
        float totalW = premiseW + extraRight;
        float premiseCenterX = -extraRight * 0.5f;
        float sepX = premiseCenterX + premiseW * 0.5f + sepSpan * 0.5f;
        float pillCenterX = premiseCenterX + premiseW * 0.5f + sepSpan + pillW * 0.5f;

        // 1) 杀手人数 / 亡命徒前提文本
        drawCenteredText(graphics, font, premise, premiseCenterX, premiseY, textScale, 0xFFD4DFF4, anim.premise);

        // 2) 地图跳跃规则微胶囊与中间分隔黄铜菱形（第 98 tick 平滑展开，同步退场）
        if (jumpBlend > 0.02f) {
            int pillBg = jumpAvailable ? JUMP_ALLOW_BG : JUMP_DENY_BG;
            int pillTrim = jumpAvailable ? JUMP_ALLOW_TRIM : JUMP_DENY_TRIM;
            int pillInk = jumpAvailable ? JUMP_ALLOW_TEXT : JUMP_DENY_TEXT;

            float px = pillCenterX - pillW * 0.5f;
            float py = premiseY - pillH * 0.5f;
            float[] pillPoly = RailArt.chamfer(px, py, pillW, pillH, 2.4f);

            GuiGeo badge = GuiGeo.begin(graphics);
            badge.diamond(sepX, premiseY, 1.9f * scale, 1.9f * scale, RailArt.a(BRASS_HI, jumpBlend * 0.92f));
            badge.convexV(pillPoly, py, py + pillH,
                     scaleArgbAlpha(pillBg, jumpBlend),
                     scaleArgbAlpha(GuiGeo.lerpColor(pillBg, 0xFF050A14, 0.35f), jumpBlend));
            badge.outline(pillPoly, 0.7f, RailArt.a(pillTrim, jumpBlend * 0.9f));
            badge.end();

            drawCenteredText(graphics, font, jumpText, pillCenterX, premiseY, textScale, pillInk, jumpBlend);
        }

        // 3) 两侧对称黄铜端钉（随跳跃胶囊展开平滑外移，并在第 57 tick 柔和脉冲）
        if (anim.premise > 0.01f) {
            float studX = totalW * 0.5f + 8.5f * scale;
            GuiGeo studs = GuiGeo.begin(graphics);
            for (int side = -1; side <= 1; side += 2) {
                float sx = side * studX;
                studs.diamond(sx, premiseY, 2.3f * scale, 2.3f * scale, RailArt.a(BRASS_DIM, anim.premise * 0.9f));
                studs.diamond(sx, premiseY, 1.35f * scale, 1.35f * scale, RailArt.a(BRASS_HI, anim.premise));
            }
            studs.end();
            if (anim.pulse > 0.01f) {
                GuiGeo pulse = GuiGeo.glow(graphics);
                for (int side = -1; side <= 1; side += 2) {
                    pulse.softGlow(side * studX, premiseY, 7.5f * scale, 6.0f * scale, BRASS_HI,
                            Math.round(105.0f * anim.pulse * anim.premise));
                }
                pulse.end();
            }
        }

        // 4) 暗带底部细黄铜收口线与对称小菱形端饰
        float ruleAlpha = anim.metal * 0.82f;
        if (ruleAlpha > 0.01f) {
            float ruleHalf = Math.max(totalW * 0.5f + 14.0f * scale, contentHalfW * 0.86f) * (0.45f + 0.55f * anim.spread);
            float finialX = ruleHalf * 0.80f;
            int centerCol = RailArt.a(BRASS, ruleAlpha);
            int midCol = RailArt.a(BRASS_DIM, ruleAlpha * 0.78f);
            int edgeCol = RailArt.a(BRASS_DIM, 0.0f);

            GuiGeo rule = GuiGeo.begin(graphics);
            rule.diamond(0.0f, bottomRuleY, 2.1f * scale, 1.8f * scale, RailArt.a(BRASS_HI, ruleAlpha));
            for (int side = -1; side <= 1; side += 2) {
                float inner = side * 4.5f * scale;
                float mid = side * finialX;
                float outer = side * ruleHalf;
                rule.line(inner, bottomRuleY, mid, bottomRuleY, 0.7f, centerCol, midCol);
                rule.line(mid, bottomRuleY, outer, bottomRuleY, 0.6f, midCol, edgeCol);
                rule.diamond(mid, bottomRuleY, 1.35f * scale, 1.35f * scale, RailArt.a(BRASS, ruleAlpha * 0.9f));
            }
            rule.end();
        }
    }

    private static void drawCenteredText(GuiGraphics graphics, Font font, Component line, float centerX, float centerY,
                                         float scale, int rgb, float alpha) {
        int color = withAlpha(rgb, alpha);
        if (color == 0) return;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(centerX, centerY, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.pose().translate(-font.width(line) / 2f, -font.lineHeight / 2f, 0);
            graphics.drawString(font, line, 0, 0, color, true);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static int scaleArgbAlpha(int argb, float factor) {
        int baseA = (argb >>> 24) & 0xFF;
        int outA = Math.clamp(Math.round(baseA * Mth.clamp(factor, 0.0f, 1.0f)), 0, 255);
        return (outA << 24) | (argb & 0x00FFFFFF);
    }
}
