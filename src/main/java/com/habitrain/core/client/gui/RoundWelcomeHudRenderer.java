package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import io.wifi.starrailexpress.client.gui.TrainHudChrome;
import net.minecraft.Util;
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
    // 撕票后播放四秒配乐，报幕单独保留两秒供阅读。
    static final int DURATION = 6 * 20;
    // 以配乐实际播放帧为零点，保留落键的亚 tick 偏移。
    private static final float CLASP_AT = 0.052f * 20;
    private static final float TITLE_AT = 0.700f * 20;
    private static final float GOAL_AT = 1.050f * 20;
    private static final float CHORD_AT = 1.818f * 20;
    private static final float RELEASE_AT = 2.720f * 20;
    static final float MUSIC_END = 4f * 20;
    private static final float TITLE_ZOOM = .055f;
    private static final String PREFIX = "hud.habitrain_core.boarding.";
    private static final Component WELCOME = Component.translatable(PREFIX + "welcome");
    private static final Component JUMP = Component.translatable(PREFIX + "jump");
    private static final Component NO_JUMP = Component.translatable(PREFIX + "no_jump");
    private static final Component SPRINT = Component.translatable(PREFIX + "sprint");
    private static final Component NO_SPRINT = Component.translatable(PREFIX + "no_sprint");
    private static final int SHADE_CORE_MID = 0xEB070F20;
    private static final int SHADE_CORE_EDGE = 0xBE091328;
    private static final int JUMP_ALLOW_TEXT = 0xFF6EE3A2;
    private static final int JUMP_ALLOW_BG = 0xC80C241E;
    private static final int JUMP_ALLOW_TRIM = 0xFF47A877;
    private static final int JUMP_DENY_TEXT = 0xFFFF9A6A;
    private static final int JUMP_DENY_BG = 0xC82A1514;
    private static final int JUMP_DENY_TRIM = 0xFFC86D4B;

    static final int NOCTURNAL_CHAMPAGNE_EMERALD_RGB = 0x63C795;

    private static @Nullable RoleAnnouncementText announcedRole;
    private static @Nullable RoleAnnouncementText auditPinnedRole;
    private static @Nullable Layout cached;
    private static float lastThroughTearElapsed = -1.0f;
    private static @Nullable Float auditPinnedElapsedTicks;
    private static @Nullable Boolean auditSprintOverride;

    private RoundWelcomeHudRenderer() {}

    public record WelcomeVerticalBounds(
            float scale,
            float originY,
            float headerLocalY,
            float titleLocalY,
            float goalStartLocalY,
            float premiseLocalY,
            float bottomRuleLocalY,
            float topCrownScreenY,
            float bottomRuleScreenY
    ) {
        public boolean clearsClockAndCrosshair(int screenH) {
            return topCrownScreenY >= 24.0f && bottomRuleScreenY <= (screenH * 0.5f - 8.0f);
        }
    }

    public static WelcomeVerticalBounds solveVerticalBounds(int screenW, int screenH, int goalLineCount) {
        int safeH = Math.max(180, screenH);
        int lines = Math.max(1, Math.min(2, goalLineCount));
        int extra = (lines - 1) * 12;
        float scale = Math.clamp(safeH / 320.0f, 0.82f, 1.10f);

        float headerLocal = -33.0f * scale;
        float titleLocal = -11.5f * scale;
        float goalStartLocal = 11.0f * scale;
        float premiseLocal = 26.5f * scale + extra;
        float bottomRuleLocal = premiseLocal + 9.0f * scale;

        float baseCenterY = Math.max(72.0f, safeH * 0.372f);
        float rawOriginY = baseCenterY - extra * 0.5f;
        float maxOriginForCrosshair = (safeH * 0.5f - 8.5f) - bottomRuleLocal;
        float minOriginForClock = 26.0f - headerLocal;
        float clampedOrigin = Math.max(minOriginForClock, Math.min(rawOriginY, maxOriginForCrosshair));
        float originY = (float) Math.floor(clampedOrigin);

        return new WelcomeVerticalBounds(
                scale,
                originY,
                headerLocal,
                titleLocal,
                goalStartLocal,
                premiseLocal,
                bottomRuleLocal,
                originY + headerLocal,
                originY + bottomRuleLocal
        );
    }

    static boolean isFallbackBlankAnnouncement(@Nullable RoleAnnouncementText role) {
        if (role == null || role == RoleAnnouncementTexts.DEFAULT) {
            return true;
        }
        String path = role.getId().getPath();
        return path.isEmpty() || "inner_blank".equals(path) || "blank".equals(path);
    }

    static @Nullable RoleAnnouncementText resolveEffectiveRole(
            @Nullable Minecraft client, @Nullable RoleAnnouncementText candidate) {
        if (auditPinnedRole != null) {
            return auditPinnedRole;
        }
        if (candidate != null && !isFallbackBlankAnnouncement(candidate)) {
            return candidate;
        }
        if (client != null && client.player != null && RoleClient.game() != null) {
            SRERole assigned = RoleClient.game().getRole(client.player);
            if (assigned != null && assigned.identifier() != null) {
                String path = assigned.identifier().getPath();
                if (!path.isEmpty() && !"inner_blank".equals(path) && !"blank".equals(path)) {
                    RoleAnnouncementText upgraded = RoleAnnouncementTexts.getOrCreate(assigned.identifier());
                    if (upgraded != null && !isFallbackBlankAnnouncement(upgraded)) {
                        announcedRole = upgraded;
                        return upgraded;
                    }
                }
            }
        }
        return candidate;
    }

    public static void setAnnouncedRole(@Nullable RoleAnnouncementText role) {
        if (auditPinnedRole != null) {
            announcedRole = auditPinnedRole;
            return;
        }
        if (announcedRole != null && !isFallbackBlankAnnouncement(announcedRole) && isFallbackBlankAnnouncement(role)) {
            return;
        }
        announcedRole = role;
    }

    public static @Nullable RoleAnnouncementText getAnnouncedRole() {
        return auditPinnedRole != null ? auditPinnedRole : announcedRole;
    }

    public static void onUpstreamStartWelcome(@Nullable RoleAnnouncementText role) {
        if (auditPinnedRole != null) {
            announcedRole = auditPinnedRole;
        } else {
            announcedRole = role;
        }
        lastThroughTearElapsed = -1.0f;
        RoundStartRelayController.onStartWelcome(Util.getMillis());
    }

    public static void afterUpstreamTick() {
        if (auditPinnedElapsedTicks != null) {
            return;
        }
        RoundTextRenderer.welcomeTime = RoundStartRelayController.reconcileWelcomeTimeAfterTick(
                RoundTextRenderer.welcomeTime, Util.getMillis());
    }

    public static RoundStartRelayController.RelaySyncSnapshot syncWithLaunchTransition(
            boolean exitStarted,
            float exitElapsedMs,
            boolean reducedMotion,
            long nowMs
    ) {
        RoundStartRelayController.RelaySyncSnapshot snap = RoundStartRelayController.syncWithLaunchTransition(
                exitStarted, exitElapsedMs, reducedMotion, nowMs, RoundTextRenderer.welcomeTime);
        if (auditPinnedElapsedTicks == null) {
            RoundTextRenderer.welcomeTime = snap.adjustedWelcomeTime();
        }
        if (snap.triggerAudioNow()) {
            RoundWelcomeAudio.playDeferredAtTear(announcedRole);
        }
        lastThroughTearElapsed = snap.renderThroughTearNow() ? snap.effectiveElapsedTicks() : -1.0f;
        return snap;
    }

    public static void setAuditPinnedBanner(
            @Nullable RoleAnnouncementText role,
            @Nullable Float pinnedElapsedTicks,
            int killers,
            int targets,
            @Nullable Boolean sprintAvailable
    ) {
        auditPinnedRole = role;
        announcedRole = role;
        auditPinnedElapsedTicks = pinnedElapsedTicks;
        auditSprintOverride = sprintAvailable;
        RoundTextRenderer.killers = killers;
        RoundTextRenderer.targets = targets;
        if (pinnedElapsedTicks != null) {
            RoundTextRenderer.welcomeTime = Math.max(1, (RISER_WELCOME_TIME - 1) - Math.round(pinnedElapsedTicks));
        }
    }

    public static void clearAuditPinnedBanner() {
        auditPinnedRole = null;
        auditPinnedElapsedTicks = null;
        auditSprintOverride = null;
        lastThroughTearElapsed = -1.0f;
    }

    static int withAlpha(int rgb, float alpha) {
        int opacity = (int) (Math.clamp(alpha, 0f, 1f) * 255);
        return opacity < 4 ? 0 : opacity << 24 | rgb & 0xFFFFFF;
    }

    /**
     * HSL 空间提亮阵营强调色：保持原有色相与高饱和度，避免对 R/G/B 等量加常数导致深红杀手色发粉发白。
     */
    static int resolveBannerAccentRgb(boolean looseEnds, @Nullable RoleAnnouncementText role) {
        if (!looseEnds && (role == null || isFallbackBlankAnnouncement(role))) {
            return NOCTURNAL_CHAMPAGNE_EMERALD_RGB;
        }
        return resolveAccentRgb(looseEnds, role != null ? role.colour : 0);
    }

    static int resolveAccentRgb(boolean looseEnds, int roleColour) {
        if (looseEnds) return 0xE84A52;
        int rgb = roleColour & 0xFFFFFF;
        if (rgb == 0) return TEXT_PRIMARY & 0xFFFFFF;
        if (rgb == 0x55FF55 || rgb == 0x00FF00) return NOCTURNAL_CHAMPAGNE_EMERALD_RGB;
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

        // 深蓝、蓝紫色在暖色灯光下较暗。抬高这一段的明度下限，保留职业色相。
        float minLightness = (h >= 0.55f && h <= 0.78f) ? 0.72f : 0.58f;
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
                     float titleScale, float goal, float footer, float shine, float pulse,
                     float wings, float afterglow, float ruleSpread) {}

    static int elapsedTicks(int welcomeTime) {
        return RISER_WELCOME_TIME - welcomeTime;
    }

    static float continuousElapsedTicks(int welcomeTime, float partialTick) {
        if (welcomeTime <= 0 || welcomeTime >= RISER_WELCOME_TIME) {
            return 0.0f;
        }
        return (RISER_WELCOME_TIME - 1 - welcomeTime) + Mth.clamp(partialTick, 0.0f, 1.0f);
    }

    // 撕票时中央的扣饰还在票面下，沿票缝先映出同一束光。
    static float seamLight(float tearAgeMillis) {
        float tick = tearAgeMillis / RoundStartRelayController.MILLIS_PER_TICK;
        return ease(tick, 0, CLASP_AT) * (1 - ease(tick, CLASP_AT, 7));
    }

    static Animation computeState(float elapsed, boolean reduced) {
        float arrive = ease(elapsed, 0, 3);
        float spread = ease(elapsed, 3, 10) * (1 - ease(elapsed, DURATION - 9, 7));
        float lift = 1 - ease(elapsed, 5, 8) + ease(elapsed, DURATION - 6, 4);
        float reveal = ease(elapsed, TITLE_AT, 6);
        float zoom = (1 - reveal) * (1 - reveal) * (1 - reveal);
        int retract = DURATION - 12;
        float exit = 1 - ease(elapsed, retract, 6);
        float shine = elapsed < GOAL_AT ? (elapsed - CLASP_AT) / 7f : (elapsed - GOAL_AT) / 10f;

        // 底栏随和弦点亮，端钉的光晕先消退，文字留到收扣前。
        float chord = ease(elapsed, CHORD_AT, 3);
        float pulse = chord * (1 - ease(elapsed, CHORD_AT + 3, RELEASE_AT - CHORD_AT - 3));
        // 职业两侧的金线随旋律外展，最后一记和弦接到底边，余光随弦乐消散。
        float wings = ease(elapsed, TITLE_AT, GOAL_AT + 7 - TITLE_AT);
        float afterglow = reveal * (1 - ease(elapsed, RELEASE_AT, MUSIC_END - RELEASE_AT));
        float ruleSpread = ease(elapsed, CHORD_AT, 14);
        return new Animation(arrive * (1 - ease(elapsed, retract, 12)),
                arrive * (1 - ease(elapsed, DURATION - 6, 6)), reduced ? 1 : spread, reduced ? 0 : lift,
                ease(elapsed, 13, 4) * (1 - ease(elapsed, retract, 3)),
                reveal * exit, reduced ? 1 : 1 + zoom * TITLE_ZOOM,
                ease(elapsed, GOAL_AT, 5) * exit, chord * exit,
                reduced ? -1 : shine, reduced ? 0 : pulse,
                reduced ? 0 : wings, reduced ? 0 : afterglow, reduced ? 1 : ruleSpread);
    }

    private record Layout(RoleAnnouncementText role, boolean looseEnds, int killers, int targets, int width,
                          Language language, Component title, Component premise, List<Component> lines,
                          int maxGoalLineWidth) {}

    public static void clear() {
        cached = null;
        announcedRole = null;
        lastThroughTearElapsed = -1.0f;
        RoundStartRelayController.onWelcomeCleared();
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
     * Optical Through-Tear Render Entry: called directly inside {@link VoteLaunchTransitionScreen#render}
     * right after the background veil and BEFORE the parting boarding-pass halves &amp; confetti, so the
     * player watches the Winged Antique-Brass Boarding Banner unfurl from frame 0 through the tear rift
     * with zero double-render.
     */
    public static void renderThroughTearOverlay(GuiGraphics graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null || client.options.hideGui) {
            return;
        }
        RoleAnnouncementText role = resolveEffectiveRole(client, announcedRole);
        if (role == null) {
            return;
        }
        float elapsed = auditPinnedElapsedTicks != null ? auditPinnedElapsedTicks : lastThroughTearElapsed;
        if (elapsed <= 0.0f || elapsed >= DURATION) {
            return;
        }
        renderActiveClientBanner(client, graphics, role, elapsed);
    }

    /**
     * 独立高帧率 HUD 渲染入口（由 {@code HudRegistrar} 挂在原生 {@code HudRenderCallback}）。
     * 当 {@code VoteLaunchTransitionScreen} 在场时由 {@link #renderThroughTearOverlay} 负责分层绘制，此处自动让位避免双绘。
     */
    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null
                || client.screen != null || client.options.hideGui) {
            return;
        }
        RoleAnnouncementText role = resolveEffectiveRole(client, announcedRole);
        if (role == null) {
            return;
        }
        float elapsed;
        if (auditPinnedElapsedTicks != null) {
            elapsed = auditPinnedElapsedTicks;
        } else {
            int welcomeTime = RoundTextRenderer.welcomeTime;
            if (welcomeTime <= 0) {
                return;
            }
            float partialTick = deltaTracker == null ? 0.0f : deltaTracker.getGameTimeDeltaPartialTick(true);
            elapsed = RoundStartRelayController.resolveLiveHudElapsedTicks(welcomeTime, partialTick, Util.getMillis());
        }
        if (elapsed <= 0.0f || elapsed >= DURATION) {
            return;
        }
        renderActiveClientBanner(client, graphics, role, elapsed);
    }

    private static void renderActiveClientBanner(
            Minecraft client, GuiGraphics graphics, RoleAnnouncementText role, float elapsed) {
        boolean looseEnds = SREGameWorldComponent.KEY.get(client.player.level()).getGameMode().isLooseEndMode();
        boolean reduced = ClientVisualPreferences.isLowMotionEnabled()
                || ClientVisualPreferences.isLightweightInventory()
                || client.options.screenEffectScale().get() <= 0.01;
        boolean jumpAvailable = RoleClient.game() != null && RoleClient.game().isJumpAvailable();
        boolean sprintAvailable;
        if (auditSprintOverride != null) {
            sprintAvailable = auditSprintOverride;
        } else {
            SRERole assigned = RoleClient.game() != null ? RoleClient.game().getRole(client.player) : null;
            sprintAvailable = assigned == null || assigned.getMaxSprintTime(client.player) != 0;
        }
        renderWelcomeHud(client.font, graphics, elapsed, role, looseEnds,
                RoundTextRenderer.killers, RoundTextRenderer.targets, jumpAvailable, sprintAvailable, reduced);
    }

    public static void renderWelcomeHud(Font font, GuiGraphics graphics, float elapsed, RoleAnnouncementText role,
                                        boolean looseEnds, int killers, int targets, boolean jumpAvailable,
                                        boolean reduced) {
        renderWelcomeHud(font, graphics, elapsed, role, looseEnds, killers, targets, jumpAvailable, true, reduced);
    }

    public static void renderWelcomeHud(Font font, GuiGraphics graphics, float elapsed, RoleAnnouncementText role,
                                        boolean looseEnds, int killers, int targets, boolean jumpAvailable,
                                        boolean sprintAvailable, boolean reduced) {
        if (elapsed <= 0.0f || elapsed >= DURATION || role == null) return;
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        Layout layout = layout(font, role, looseEnds, killers, targets, goalWidth(width));
        Animation anim = computeState(elapsed, reduced);
        int accent = resolveBannerAccentRgb(looseEnds, role);
        WelcomeVerticalBounds vb = solveVerticalBounds(width, height, layout.lines.size());
        float scale = vb.scale();

        float rawTitleScale = Math.min(2.85f * scale,
                (width - 36f) / ((1 + TITLE_ZOOM) * Math.max(1, font.width(layout.title))));
        float titleScale = TicketArt.crisp(Math.max(1.0f, rawTitleScale));
        float headerScale = TicketArt.crisp(Math.max(0.75f, 0.96f * scale));

        float retractGlideY = reduced ? 0.0f : -10.0f * scale * ease(elapsed, DURATION - 13, 12);
        float originY = vb.originY() + retractGlideY;
        float headerY = vb.headerLocalY();
        float titleY = vb.titleLocalY();
        float goalStartY = vb.goalStartLocalY();
        float premiseY = vb.premiseLocalY();
        float bottomRuleY = vb.bottomRuleLocalY();

        float headerHalf = font.width(WELCOME) * headerScale * 0.5f;
        float titleVisualHalf = font.width(layout.title) * titleScale * 0.5f;
        float contentHalfW = Math.max(Math.max(layout.maxGoalLineWidth * 0.5f, titleVisualHalf + 14.0f), 112.0f * scale);
        contentHalfW = Math.min(contentHalfW, width * 0.44f);

        graphics.pose().pushPose();
        try {
            graphics.pose().translate(Math.round(width / 2f), originY, 0);
            drawCinemaShade(graphics, width, contentHalfW, headerY - 10.0f * scale, bottomRuleY + 5.0f * scale,
                    scale, accent, anim);
            drawTopBrass(graphics, headerY + (titleY - headerY) * anim.lift, headerHalf, contentHalfW, accent, anim);
            drawCenteredText(graphics, font, WELCOME, 0.0f, headerY, headerScale, BRASS_HI, anim.header);
            drawTitleWings(graphics, titleY, titleVisualHalf * anim.titleScale, contentHalfW, scale, anim);
            drawCenteredText(graphics, font, layout.title, 0.0f, titleY, titleScale * anim.titleScale, accent, anim.title);

            float goalY = goalStartY + (reduced ? 0.0f : 2.8f * (1.0f - anim.goal));
            for (Component line : layout.lines) {
                drawCenteredText(graphics, font, line, 0.0f, goalY, 1.0f, TEXT_PRIMARY, anim.goal);
                goalY += font.lineHeight + 3;
            }

            drawBottomPremiseAndRules(graphics, font, width, layout.premise, jumpAvailable, sprintAvailable,
                    premiseY, bottomRuleY, contentHalfW, scale, anim);
        } finally {
            graphics.pose().popPose();
        }
    }

    /**
     * Art Deco 水平电影暗带：使用 {@link GuiGeo} 绘制，纵向由上下全透明平滑过渡至中部深午夜蓝，横向两侧丝滑渐隐。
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
        float featherH = 19.0f * scale * verticalBreath;
        float totalHalfH = Math.max(1.0f, halfCoreH + featherH);

        float plateauHalf = Math.min(screenWidth * 0.36f, Math.max(96.0f * scale, (contentHalfW + 18.0f) * breath));
        float outerHalf = Math.min(screenWidth * 0.495f, plateauHalf + Math.max(84.0f, 126.0f * scale) * breath);
        float coreSpanX = plateauHalf * 0.68f;
        float featherSpanX = Math.max(1.0f, outerHalf - coreSpanX);
        float coreSpanY = halfCoreH * 0.67f;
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
     * 顶部 Art Deco 黄铜冠饰：平滑抗锯齿切角菱形（内嵌阵营宝石芯）、连续顶点色渐隐双轨、阶梯翼肋与连续渐变扫光。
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

            geo.line(sx0, centerY - 0.85f, sxMid, centerY - 0.85f, 1.05f, brassHi, brassMid);
            geo.line(sxMid, centerY - 0.85f, sx1, centerY - 0.85f, 0.95f, brassMid, brassClearHi);
            geo.line(sx0, centerY + 1.15f, sxMid, centerY + 1.15f, 0.70f, brassMid, brassDim);
            geo.line(sxMid, centerY + 1.15f, sx1 * 0.92f, centerY + 1.15f, 0.60f, brassDim, brassClearDim);

            for (int k = 0; k < 3; k++) {
                float offset = 3.2f + k * 3.8f;
                if (offset >= railLen * 0.65f) break;
                float fx = side * (railStart + offset);
                float halfH = (2.8f - k * 0.65f) * (0.4f + 0.6f * anim.spread);
                geo.line(fx, centerY - halfH, fx, centerY + halfH + 0.3f, 0.8f,
                        RailArt.a(k == 0 ? BRASS_HI : BRASS, anim.metal * (0.92f - k * 0.22f)));
            }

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

    private static void drawTitleWings(GuiGraphics graphics, float y, float titleHalf, float contentHalf,
                                       float scale, Animation anim) {
        float inner = titleHalf + 9 * scale;
        float space = contentHalf - inner;
        if (anim.afterglow < .01f || space < 18 * scale) return;
        float x = inner + space * (.08f + .66f * anim.wings);
        float radius = scale * (1.65f + .65f * (1 - anim.wings));
        int gold = RailArt.a(BRASS_HI, .64f * anim.afterglow);
        int clear = RailArt.a(BRASS, 0);
        GuiGeo wings = GuiGeo.glow(graphics);
        for (int side = -1; side <= 1; side += 2) {
            float tip = side * x;
            wings.line(side * inner, y, tip, y, .68f * scale, clear, gold);
            wings.line(tip, y, side * (x + space * .24f), y, .68f * scale, gold, clear);
            wings.diamond(tip, y, radius, radius * 1.7f, gold);
            wings.softGlow(tip, y, 8 * scale, 5 * scale, BRASS_HI, Math.round(65 * anim.afterglow));
        }
        wings.end();
    }

    /**
     * 底部态势 + 地图跳跃与职业疾跑双权限微胶囊 + 细黄铜收口线。
     */
    private static void drawBottomPremiseAndRules(GuiGraphics graphics, Font font, int screenWidth,
                                                  Component premise, boolean jumpAvailable, boolean sprintAvailable,
                                                  float premiseY, float bottomRuleY, float contentHalfW,
                                                  float scale, Animation anim) {
        Component jumpText = jumpAvailable ? JUMP : NO_JUMP;
        Component sprintText = sprintAvailable ? SPRINT : NO_SPRINT;

        float rawTextScale = Math.min(1.0f * scale,
                (screenWidth - 52.0f) / Math.max(1.0f,
                        font.width(premise) + font.width(jumpText) + font.width(sprintText) + 56.0f));
        float textScale = TicketArt.crisp(Math.max(0.66f, Math.min(1.0f, rawTextScale)));

        float premiseW = font.width(premise) * textScale;
        float pillPadX = 5.0f * scale;
        float jumpPillW = font.width(jumpText) * textScale + pillPadX * 2.0f;
        float sprintPillW = font.width(sprintText) * textScale + pillPadX * 2.0f;
        float pillH = Math.max(10.5f, (font.lineHeight + 3.0f) * textScale);
        float sepSpan = 11.0f * scale;
        float pillGap = 4.5f * scale;

        float rulesBlend = anim.footer;
        float extraRight = sepSpan + jumpPillW + pillGap + sprintPillW;
        float totalW = premiseW + extraRight;
        float premiseCenterX = -extraRight * 0.5f;
        float sepX = premiseCenterX + premiseW * 0.5f + sepSpan * 0.5f;
        float jumpCenterX = premiseCenterX + premiseW * 0.5f + sepSpan + jumpPillW * 0.5f;
        float sprintCenterX = jumpCenterX + jumpPillW * 0.5f + pillGap + sprintPillW * 0.5f;

        // 1) 杀手人数 / 亡命徒前提文本
        drawCenteredText(graphics, font, premise, premiseCenterX, premiseY, textScale, 0xFFD4DFF4, anim.footer);

        // 2) 地图跳跃与职业疾跑双权限微胶囊 + 分隔黄铜菱形（与人数同拍显现，预留全宽零横移）
        if (rulesBlend > 0.02f) {
            GuiGeo badge = GuiGeo.begin(graphics);
            badge.diamond(sepX, premiseY, 1.8f * scale, 1.8f * scale, RailArt.a(BRASS_HI, rulesBlend * 0.92f));
            drawPermissionMicroPillGeo(badge, jumpCenterX, premiseY, jumpPillW, pillH, jumpAvailable, rulesBlend);
            drawPermissionMicroPillGeo(badge, sprintCenterX, premiseY, sprintPillW, pillH, sprintAvailable, rulesBlend);
            badge.end();

            drawCenteredText(graphics, font, jumpText, jumpCenterX, premiseY, textScale,
                    jumpAvailable ? JUMP_ALLOW_TEXT : JUMP_DENY_TEXT, rulesBlend);
            drawCenteredText(graphics, font, sprintText, sprintCenterX, premiseY, textScale,
                    sprintAvailable ? JUMP_ALLOW_TEXT : JUMP_DENY_TEXT, rulesBlend);
        }

        // 3) 两侧对称黄铜端钉（随最后一记和弦柔和发光）
        if (anim.footer > 0.01f) {
            float studX = totalW * 0.5f + 8.5f * scale;
            GuiGeo studs = GuiGeo.begin(graphics);
            for (int side = -1; side <= 1; side += 2) {
                float sx = side * studX;
                studs.diamond(sx, premiseY, 2.3f * scale, 2.3f * scale, RailArt.a(BRASS_DIM, anim.footer * 0.9f));
                studs.diamond(sx, premiseY, 1.35f * scale, 1.35f * scale, RailArt.a(BRASS_HI, anim.footer));
            }
            studs.end();
            if (anim.pulse > 0.01f) {
                GuiGeo pulse = GuiGeo.glow(graphics);
                for (int side = -1; side <= 1; side += 2) {
                    pulse.softGlow(side * studX, premiseY, 7.5f * scale, 6.0f * scale, BRASS_HI,
                            Math.round(105.0f * anim.pulse * anim.footer));
                }
                pulse.end();
            }
        }

        // 4) 暗带底部细黄铜收口线与对称小菱形端饰
        float ruleAlpha = anim.metal * anim.footer * (0.82f + 0.18f * anim.pulse);
        if (ruleAlpha > 0.01f) {
            float ruleHalf = Math.max(totalW * 0.5f + 14.0f * scale, contentHalfW * 0.86f) * (0.12f + 0.88f * anim.ruleSpread);
            float finialX = ruleHalf * 0.80f;
            int centerCol = RailArt.a(GuiGeo.lerpColor(BRASS, BRASS_HI, anim.pulse), ruleAlpha);
            int midCol = RailArt.a(GuiGeo.lerpColor(BRASS_DIM, BRASS_HI, anim.afterglow * .72f), ruleAlpha * 0.78f);
            int edgeCol = RailArt.a(BRASS_DIM, 0.0f);

            GuiGeo rule = GuiGeo.begin(graphics);
            rule.diamond(0.0f, bottomRuleY, 2.1f * scale, 1.8f * scale, RailArt.a(BRASS_HI, ruleAlpha));
            for (int side = -1; side <= 1; side += 2) {
                float inner = side * 4.5f * scale;
                float mid = side * finialX;
                float outer = side * ruleHalf;
                rule.line(inner, bottomRuleY, mid, bottomRuleY, 0.7f, centerCol, midCol);
                rule.line(mid, bottomRuleY, outer, bottomRuleY, 0.6f, midCol, edgeCol);
                rule.diamond(mid, bottomRuleY, 1.35f * scale, 1.35f * scale, centerCol);
            }
            rule.end();
        }
    }

    private static void drawPermissionMicroPillGeo(
            GuiGeo geo, float centerX, float centerY, float pillW, float pillH, boolean allowed, float blend) {
        int pillBg = allowed ? JUMP_ALLOW_BG : JUMP_DENY_BG;
        int pillTrim = allowed ? JUMP_ALLOW_TRIM : JUMP_DENY_TRIM;
        float px = centerX - pillW * 0.5f;
        float py = centerY - pillH * 0.5f;
        float[] pillPoly = RailArt.chamfer(px, py, pillW, pillH, 2.4f);
        geo.convexV(pillPoly, py, py + pillH,
                scaleArgbAlpha(pillBg, blend),
                scaleArgbAlpha(GuiGeo.lerpColor(pillBg, 0xFF050A14, 0.35f), blend));
        geo.outline(pillPoly, 0.75f, RailArt.a(pillTrim, blend * 0.92f));
    }

    private static void drawCenteredText(GuiGraphics graphics, Font font, Component line, float centerX, float centerY,
                                         float scale, int rgb, float alpha) {
        int color = withAlpha(rgb, alpha);
        if ((color >>> 24) < NocturnalMotion.MIN_SAFE_TEXT_ALPHA) return;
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
