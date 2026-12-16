package com.habitrain.core.client.gui;

import com.habitrain.core.api.GameModeIds;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Client-side localization for option-vote UI (mode/map lobby votes).
 * Server may send placeholders / raw ids; real text is resolved here from lang keys.
 */
public final class OptionVoteTexts {
    private OptionVoteTexts() {}

    public static Component closeButton() {
        return Component.translatable("vote.habitrain_core.ui.close");
    }

    public static Component votesLabel(int votes) {
        return Component.translatable("vote.habitrain_core.ui.votes", votes);
    }

    public static Component compactVotes(int votes) {
        return Component.translatable("vote.habitrain_core.ui.votes_compact", votes);
    }

    public static Component voteShare(int votes, int percent) {
        return Component.translatable("vote.habitrain_core.ui.vote_share", votes, percent);
    }

    public static Component timeLeft(int seconds) {
        return Component.translatable("vote.habitrain_core.ui.time_left", seconds);
    }

    /** 翻牌倒计时右侧的单位说明（数字由翻牌器单独绘制）。 */
    public static Component countdownUnit() {
        return Component.translatable("vote.habitrain_core.ui.countdown_unit");
    }

    public static Component ended() {
        return Component.translatable("vote.habitrain_core.ui.ended");
    }

    public static Component phaseFor(String voteId) {
        if ("mode".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.ui.phase_mode");
        }
        if ("map".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.ui.phase_map");
        }
        return Component.translatable("vote.habitrain_core.ui.phase_generic");
    }

    public static Component candidateProgress(int current, int total) {
        return Component.translatable("vote.habitrain_core.ui.candidate_progress", current, total);
    }

    public static Component optionId(String id) {
        return Component.translatable("vote.habitrain_core.ui.option_id", id == null ? "" : id);
    }

    public static Component selectedStatus() {
        return Component.translatable("vote.habitrain_core.ui.selected");
    }

    public static Component availableStatus() {
        return Component.translatable("vote.habitrain_core.ui.available");
    }

    public static Component controlHint() {
        return Component.translatable("vote.habitrain_core.ui.hint");
    }

    public static Component mapControlHint() {
        return Component.translatable("vote.habitrain_core.ui.map_hint");
    }

    public static Component randomSelecting() {
        return Component.translatable("vote.habitrain_core.ui.random_selecting");
    }

    static Component randomMap() {
        return Component.translatable("vote.habitrain_core.ui.random_map");
    }

    /** 顶部投票面板的操作提示（含当前绑定的隐藏键）。 */
    public static Component panelHint() {
        return Component.translatable(
                "vote.habitrain_core.ui.panel_hint",
                com.habitrain.core.client.VoteKeyHandler.getBoundKeyDisplay());
    }

    /** 紧凑分辨率（如 480x270）顶部投票面板无截断精简操作提示。 */
    public static Component compactPanelHint() {
        return Component.translatable("habitrain_core.vote.hint.compact");
    }

    public static Component noCandidates() {
        return Component.translatable("vote.habitrain_core.ui.no_candidates");
    }

    public static Component recommendedPlayersLabel() {
        return Component.translatable("vote.habitrain_core.ui.recommended_players");
    }

    public static Component mapNumber(String id) {
        return Component.translatable("vote.habitrain_core.ui.map_number", id == null ? "" : id);
    }

    public static Component unlimited() {
        return Component.translatable("vote.habitrain_core.ui.unlimited");
    }

    public static Component votedTo(Component mapName) {
        return Component.translatable("vote.habitrain_core.ui.voted_to", mapName);
    }

    public static Component winnerStatus() {
        return Component.translatable("vote.habitrain_core.ui.winner");
    }

    public static Component transitionPreparing() {
        return Component.translatable("vote.habitrain_core.transition.preparing");
    }

    public static Component transitionTitle() {
        return Component.translatable("vote.habitrain_core.transition.title");
    }

    public static Component transitionDestination(Component destination) {
        return Component.translatable("vote.habitrain_core.transition.destination", destination);
    }

    /**
     * 双语副标题：读取 {@code key + ".sub"}。中文语言文件里写英文、英文语言文件里写中文，
     * 因此任何语言下都呈现「主标题 + 另一种语言副标题」。缺失时返回空串。
     */
    public static String subtitle(String key) {
        String subKey = key + ".sub";
        Language language = Language.getInstance();
        return language.has(subKey) ? language.getOrDefault(subKey) : "";
    }

    /** 投票标题对应的双语副标题；通用投票没有固定译文，返回空串。 */
    public static String titleSubtitleFor(String voteId) {
        if ("mode".equals(voteId)) {
            return subtitle("vote.habitrain_core.title.mode");
        }
        if ("map".equals(voteId)) {
            return subtitle("vote.habitrain_core.title.map");
        }
        return "";
    }

    public static Component transitionSummary(int players, int killers) {
        return Component.translatable("vote.habitrain_core.transition.summary", players, killers);
    }

    public static Component titleFor(String voteId) {
        if ("mode".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.title.mode");
        }
        if ("map".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.title.map");
        }
        // fallback: payload title string if present, else voteId
        String payloadTitle = OptionVoteState.getTitle();
        if (payloadTitle != null && !payloadTitle.isBlank()
                && !"mode".equals(payloadTitle) && !"map".equals(payloadTitle)) {
            return Component.literal(payloadTitle);
        }
        return Component.literal(voteId == null ? "" : voteId);
    }

    public static Component descriptionFor(String voteId) {
        if ("mode".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.desc.mode");
        }
        if ("map".equals(voteId)) {
            return Component.translatable("vote.habitrain_core.desc.map");
        }
        String payloadDesc = OptionVoteState.getDescription();
        if (payloadDesc != null && !payloadDesc.isBlank()) {
            return Component.literal(payloadDesc);
        }
        return Component.empty();
    }

    /**
     * Candidate label: operator override (displayName != optionId) stays literal;
     * otherwise try lang key (including canonical mode aliases), else humanized id.
     */
    public static Component candidateLabel(String optionId, String displayName) {
        String id = optionId == null ? "" : optionId.trim();
        String dn = displayName == null ? "" : displayName.trim();
        if (!dn.isBlank() && !dn.equals(id)) {
            return Component.literal(dn);
        }
        Language lang = Language.getInstance();
        String key = optionLangKey(id);
        if (lang.has(key)) {
            return Component.translatable(key);
        }
        Component modeResolved = resolveKnownModeKey(id, lang);
        if (modeResolved != null) {
            return modeResolved;
        }
        return Component.literal(humanizeId(id));
    }

    /**
     * Resolves a game mode ID (e.g. {@code classic}, {@code sre:murder}, {@code canyuesama:repair_escape})
     * to a localized display component, falling back to a clean Title-Case label rather than a raw lowercase ID.
     */
    public static Component modeLabel(String modeId) {
        if (modeId == null || modeId.isBlank()) {
            return Component.empty();
        }
        String trimmed = modeId.trim();
        Language lang = Language.getInstance();
        Component resolved = resolveKnownModeKey(trimmed, lang);
        if (resolved != null) {
            return resolved;
        }
        return Component.literal(humanizeId(trimmed));
    }

    private static Component resolveKnownModeKey(String rawId, Language lang) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        String directKey = optionLangKey(rawId);
        if (lang.has(directKey)) {
            return Component.translatable(directKey);
        }
        String lower = rawId.toLowerCase(Locale.ROOT);
        String lowerKey = optionLangKey(lower);
        if (lang.has(lowerKey)) {
            return Component.translatable(lowerKey);
        }
        String canonical = "classic".equals(lower) || lower.endsWith(":classic")
                ? GameModeIds.MURDER
                : GameModeIds.canonicalOrNull(rawId);
        if (canonical != null && !canonical.isBlank()) {
            for (String candidate : new String[] {
                    optionLangKey(canonical),
                    optionLangKey("habitrain_core:" + canonical),
                    optionLangKey(shortPath(canonical)),
                    "gamemode.starrailexpress." + shortPath(canonical)
            }) {
                if (lang.has(candidate)) {
                    return Component.translatable(candidate);
                }
            }
        }
        String shortId = shortPath(lower);
        if (!shortId.isBlank()) {
            String shortOptKey = optionLangKey(shortId);
            if (lang.has(shortOptKey)) {
                return Component.translatable(shortOptKey);
            }
            String sreKey = "gamemode.starrailexpress." + shortId;
            if (lang.has(sreKey)) {
                return Component.translatable(sreKey);
            }
        }
        return null;
    }

    private static String shortPath(String id) {
        int colon = id.lastIndexOf(':');
        String tail = colon >= 0 && colon + 1 < id.length() ? id.substring(colon + 1) : id;
        int slash = tail.lastIndexOf('/');
        return slash >= 0 && slash + 1 < tail.length() ? tail.substring(slash + 1) : tail;
    }

    /** Formats an unknown raw ID cleanly (e.g. {@code classic} -> {@code Classic}, {@code night_train} -> {@code Night Train}). */
    public static String humanizeId(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return "";
        }
        String base = shortPath(rawId.trim());
        if (base.indexOf('.') >= 0) {
            base = base.substring(base.lastIndexOf('.') + 1);
        }
        String spaced = base.replace('_', ' ').replace('-', ' ').trim();
        if (spaced.isEmpty()) {
            return rawId.trim();
        }
        StringBuilder out = new StringBuilder(spaced.length());
        boolean capitalizeNext = true;
        for (int i = 0; i < spaced.length(); i++) {
            char ch = spaced.charAt(i);
            if (Character.isWhitespace(ch)) {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ') {
                    out.append(' ');
                }
                capitalizeNext = true;
            } else if (capitalizeNext && ch >= 'a' && ch <= 'z') {
                out.append((char) (ch - 'a' + 'A'));
                capitalizeNext = false;
            } else {
                out.append(ch);
                capitalizeNext = false;
            }
        }
        return out.toString();
    }

    /** Sanitize option id into a lang key segment: {@code sre:murder} → {@code sre.murder}. */
    public static String optionLangKey(String optionId) {
        if (optionId == null || optionId.isBlank()) {
            return "vote.habitrain_core.option.unknown";
        }
        String sanitized = optionId.replace(':', '.').replace('/', '.').replace(' ', '_');
        return "vote.habitrain_core.option." + sanitized;
    }

    /** HUD / keybind friendly action label for current option vote. */
    public static String openActionLabel() {
        String voteId = OptionVoteState.getVoteId();
        if ("mode".equals(voteId)) {
            return I18n.get("vote.habitrain_core.hud.open_mode");
        }
        if ("map".equals(voteId)) {
            return I18n.get("vote.habitrain_core.hud.open_map");
        }
        return I18n.get("vote.habitrain_core.hud.open_vote");
    }
}
