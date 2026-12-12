package com.habitrain.core.client.gui;

import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
import io.wifi.utils.client.betterrender.FakeGuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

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
    private static final ResourceLocation SHADE = ResourceLocation.fromNamespaceAndPath(
            "habitrain_core", "textures/gui/boarding_shade.png");
    private static final Component WELCOME = Component.translatable(PREFIX + "welcome");
    private static final Component JUMP = Component.translatable(PREFIX + "jump");
    private static final Component NO_JUMP = Component.translatable(PREFIX + "no_jump");
    private static Layout cached;

    private RoundWelcomeHudRenderer() {}

    static int withAlpha(int rgb, float alpha) {
        int opacity = (int) (Math.clamp(alpha, 0f, 1f) * 255);
        return opacity < 4 ? 0 : opacity << 24 | rgb & 0xFFFFFF;
    }

    static int resolveAccentRgb(boolean looseEnds, int roleColour) {
        if (looseEnds) return 0xE86A64;
        int rgb = roleColour & 0xFFFFFF;
        if (rgb == 0) return TEXT_PRIMARY & 0xFFFFFF;
        int red = rgb >> 16;
        int green = rgb >> 8 & 255;
        int blue = rgb & 255;
        int brightness = (red * 3 + green * 6 + blue) / 10;
        int lift = Math.clamp(2 * (150 - brightness), 0, 108);
        return Math.min(255, red + lift) << 16 | Math.min(255, green + lift) << 8 | Math.min(255, blue + lift);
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

    static Animation computeState(int elapsed, boolean reduced) {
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
                          Language language, Component title, Component premise, List<Component> lines) {}

    public static void clear() {
        cached = null;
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
        cached = new Layout(role, looseEnds, killers, targets, width, language, title, premise,
                wrapGoal(font.getSplitter(), objective, width));
        return cached;
    }

    static int goalWidth(int screenWidth) {
        return Math.min(screenWidth - 32, Math.clamp(screenWidth / 2, 270, 390));
    }

    static List<Component> wrapGoal(StringSplitter splitter, String text, int width) {
        int measured = (int) Math.ceil(splitter.stringWidth(text));
        if (measured <= width) return List.of(Component.literal(text));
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

    public static void renderWelcomeHud(Font font, FakeGuiGraphics graphics, int welcomeTime, RoleAnnouncementText role,
                                        boolean looseEnds, int killers, int targets, boolean reduced) {
        int elapsed = elapsedTicks(welcomeTime);
        if (elapsed <= 0 || elapsed >= DURATION) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        Layout layout = layout(font, role, looseEnds, killers, targets, goalWidth(width));
        Animation anim = computeState(elapsed, reduced);
        int accent = resolveAccentRgb(looseEnds, role.colour);
        int extra = (layout.lines.size() - 1) * (font.lineHeight + 3);
        float scale = Math.clamp(height / 320f, .84f, 1.12f);
        float titleScale = Math.min(3.05f * scale, (width - 32f) / (1.14f * Math.max(1, font.width(layout.title))));
        float centerY = Math.max(85, height * .42f);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(width / 2f, centerY - extra / 2f, 0);
            shade(graphics, width, extra, anim.shade);
            float headerY = -36 * scale;
            float titleY = -12 * scale;
            float headerScale = .94f * scale;
            int headerHalf = Math.round(font.width(WELCOME) * headerScale / 2f);
            brass(graphics, width, headerY + (titleY - headerY) * anim.lift, headerHalf, accent, anim);
            text(graphics, font, WELCOME, headerY, headerScale, BRASS_HI, anim.header);
            text(graphics, font, layout.title, titleY, titleScale * anim.titleScale, accent, anim.title);
            float goalY = 13 * scale + (reduced ? 0 : 3 * (1 - anim.goal));
            for (Component line : layout.lines) {
                text(graphics, font, line, goalY, 1, TEXT_PRIMARY, anim.goal);
                goalY += font.lineHeight + 3;
            }
            float premiseY = 31 * scale + extra;
            float premiseScale = Math.min(.95f, (width - 48f) / Math.max(1, font.width(layout.premise)));
            int rivetX = Math.round(font.width(layout.premise) * premiseScale / 2) + 8;
            rivets(graphics, rivetX, Math.round(premiseY), anim);
            text(graphics, font, layout.premise, premiseY, premiseScale, 0xC8D4ED, anim.premise);
        } finally {
            graphics.pose().popPose();
        }
    }

    public static void renderMapRule(FakeGuiGraphics graphics) {
        int elapsed = elapsedTicks(RoundTextRenderer.welcomeTime);
        if (elapsed <= MAP_CUE || elapsed >= DURATION || SREClient.gameComponent == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client.screen != null || client.options.hideGui) return;
        float alpha = computeState(elapsed, false).jump;
        if (withAlpha(BRASS_HI, alpha) == 0) return;
        int top = TrainHudChrome.getTickTopCursorY() + 3;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(graphics.guiWidth() / 2f, top + client.font.lineHeight / 2f, 0);
            text(graphics, client.font, SREClient.gameComponent.isJumpAvailable() ? JUMP : NO_JUMP,
                    0, .9f, BRASS_HI, alpha);
        } finally {
            graphics.pose().popPose();
        }
        TrainHudChrome.advanceTickTopCursorY(top + client.font.lineHeight);
        TrainHudChrome.commitTopCenterTick();
    }

    private static void text(FakeGuiGraphics graphics, Font font, Component line, float centerY,
                             float scale, int rgb, float alpha) {
        int color = withAlpha(rgb, alpha);
        if (color == 0) return;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, centerY, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.pose().translate(-font.width(line) / 2f, -font.lineHeight / 2f, 0);
            graphics.drawString(font, line, 0, 0, color, true);
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void shade(FakeGuiGraphics graphics, int width, int extra, float opacity) {
        int radius = Math.min(width / 2, 365);
        graphics.innerBlit(SHADE, -radius, radius, -77, 77 + extra, 0, 0, 1, 0, 1, 1, 1, 1, opacity);
    }

    private static void brass(FakeGuiGraphics graphics, int width, float centerY, int headerHalf,
                              int accent, Animation anim) {
        if (anim.metal <= 0) return;
        int inset = Math.round(6 + (headerHalf + 4) * anim.spread);
        int length = Math.round(6 + (Math.min(96, width / 10) - 6) * anim.spread);
        int row = Math.round(centerY);
        for (int side = -1; side <= 1; side += 2) {
            for (int step = 0; step < 10; step++) {
                int start = inset + 4 + length * step / 10;
                int end = inset + 4 + length * (step + 1) / 10;
                if (end == start) continue;
                float fade = anim.metal * (1 - step / 10f);
                boolean lit = Math.abs(step / 10f - anim.shine) < .13f;
                int left = side > 0 ? start : -end;
                int right = side > 0 ? end : -start;
                graphics.fill(left, row - 1, right, row, withAlpha(lit ? 0xFFF1BA : BRASS, fade));
                graphics.fill(left, row + 1, right, row + 2, withAlpha(lit ? BRASS_HI : BRASS_DIM, fade));
            }
            for (int notch = 7; notch <= 13 && notch < length; notch += 3) {
                int pos = side * (inset + notch);
                graphics.fill(pos, row, pos + 1, row + 1, withAlpha(BRASS, anim.metal));
            }
            int center = inset * side;
            for (int offset = -4; offset <= 4; offset++) {
                int half = 4 - Math.abs(offset);
                int color = offset < -1 ? BRASS_HI : offset > 1 ? BRASS_DIM : BRASS;
                graphics.fill(center - half, row + offset, center + half + 1, row + offset + 1,
                        withAlpha(color, anim.metal));
                if (half >= 2) graphics.fill(center - half + 2, row + offset, center + half - 1,
                        row + offset + 1, withAlpha(accent, anim.metal));
            }
        }
    }

    private static void rivets(FakeGuiGraphics graphics, int distance, int row, Animation anim) {
        if (anim.premise <= 0) return;
        for (int side = -1; side <= 1; side += 2) {
            int pos = distance * side;
            graphics.fill(pos - 3, row - 3, pos + 3, row + 3, withAlpha(BRASS, anim.pulse * .32f));
            graphics.fill(pos - 1, row - 1, pos + 2, row + 2, withAlpha(BRASS_DIM, anim.premise));
            graphics.fill(pos - 1, row - 1, pos + 1, row + 1, withAlpha(BRASS_HI, anim.premise));
        }
    }
}
