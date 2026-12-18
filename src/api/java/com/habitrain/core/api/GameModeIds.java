package com.habitrain.core.api;

import java.util.Locale;

/**
 * Canonical short game-mode ids and mapping from registry / SRE identifiers.
 *
 * <p>Registry keys are {@code habitrain_core:<shortId>} (see
 * {@link GameModeRegistry#register}).
 */
public final class GameModeIds {
    public static final String MURDER = "sre:murder";
    public static final String ROLE_ROTATION = "sre:role_rotation";
    public static final String TNT_TAG = "sre:tnt_tag";
    public static final String EVIL_WAR = "sre:evil_war";
    public static final String SUPER_LOOSE_END = "sre:super_loose_end";
    public static final String GAMBLER = "sre:gambler";
    public static final String ROLE_PICK = "sre:role_pick";
    public static final String REPAIR = "sre:repair";
    public static final String LOOSE_ENDS = "wathe:loose_ends";

    public static final String REGISTRY_MURDER = "habitrain_core:sre:murder";
    public static final String REGISTRY_ROLE_ROTATION = "habitrain_core:sre:role_rotation";
    public static final String REGISTRY_TNT_TAG = "habitrain_core:sre:tnt_tag";
    public static final String REGISTRY_EVIL_WAR = "habitrain_core:sre:evil_war";
    public static final String REGISTRY_SUPER_LOOSE_END = "habitrain_core:sre:super_loose_end";
    public static final String REGISTRY_GAMBLER = "habitrain_core:sre:gambler";
    public static final String REGISTRY_ROLE_PICK = "habitrain_core:sre:role_pick";
    public static final String REGISTRY_REPAIR = "habitrain_core:sre:repair";

    public static final String SRE_REPAIR_ESCAPE = "canyuesama:repair_escape";

    private GameModeIds() {}

    /**
     * Maps any registry / SRE / class-name guess to a canonical short id.
     *
     * <h2>审核 A-15：{@code null} / 空白 的语义</h2>
     * <p>旧实现把 {@code null} 与空白静默映射为 {@link #MURDER}，且<b>没有任何文档说明</b>——
     * 调用方无法区分「上游告诉我这是谋杀模式」与「我读不到模式 id」，
     * 而后者恰恰是最需要走保守分支的情形。
     *
     * <p>返回值语义保持不变（{@code MURDER}）以维持二进制兼容，但现在
     * <b>显式文档化</b>：{@code null} / 空白是「未知模式」，本方法按历史约定回落到
     * {@link #MURDER}。<b>需要区分「未知」的调用方请用
     * {@link #canonicalOrNull(String)}</b>——它只做映射，不做回落。
     *
     * @param raw 上游模式 id（{@code sre:murder} / {@code sre:role_rotation} /
     *            {@code canyuesama:repair_escape} / 类名片段 / 注册表 fullId）
     * @return 规范短 id；{@code null} 或空白按 {@link #MURDER} 处理（见上）
     */
    public static String canonical(String raw) {
        if (raw == null || raw.isBlank()) {
            return MURDER;
        }
        String trimmed = raw.trim();
        // 审核 B9：Locale.ROOT，避免 tr/az 默认 Locale 让 "REPAIR"/"MURDER" 漏判。
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (isRepair(lower)) {
            return REPAIR;
        }
        if (isMurder(lower)) {
            return MURDER;
        }
        String bridged = canonicalBridgedSre(trimmed, lower);
        if (bridged != null) {
            return bridged;
        }
        int dot = trimmed.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < trimmed.length() && trimmed.indexOf(':') < 0) {
            return canonical(trimmed.substring(dot + 1));
        }
        return trimmed;
    }

    /**
     * 与 {@link #canonical(String)} 相同的映射，但<b>不做</b> {@code MURDER} 回落
     * （审核 A-15）：{@code null} / 空白返回 {@link java.util.Optional#empty()}，
     * 让调用方能区分「未知模式」与「谋杀模式」。
     */
    public static java.util.Optional<String> canonicalOrEmpty(String raw) {
        if (raw == null || raw.isBlank()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(canonical(raw));
    }

    /**
     * 与 {@link #canonical(String)} 相同，但 {null} / 空白返回 {@code null}
     * （便于放进已有 {@code @Nullable} 语义的字段）。
     */
    public static @org.jetbrains.annotations.Nullable String canonicalOrNull(String raw) {
        return raw == null || raw.isBlank() ? null : canonical(raw);
    }

    /**
     * True iff {@code raw} is an authoritative {@code habitrain_core:sre:*} or {@code sre:*}
     * built-in SRE game mode id that boots through upstream {@code GameUtils.startGame -> trueStartGame}.
     */
    public static boolean isNativeSreMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return MURDER.equals(lower)
                || REGISTRY_MURDER.equals(lower)
                || ROLE_ROTATION.equals(lower)
                || REGISTRY_ROLE_ROTATION.equals(lower)
                || TNT_TAG.equals(lower)
                || REGISTRY_TNT_TAG.equals(lower)
                || EVIL_WAR.equals(lower)
                || REGISTRY_EVIL_WAR.equals(lower)
                || SUPER_LOOSE_END.equals(lower)
                || REGISTRY_SUPER_LOOSE_END.equals(lower)
                || GAMBLER.equals(lower)
                || REGISTRY_GAMBLER.equals(lower)
                || ROLE_PICK.equals(lower)
                || REGISTRY_ROLE_PICK.equals(lower);
    }

    public static boolean isRepair(String raw) {
        if (raw == null) {
            return false;
        }
        String lower = stripKnownPrefix(raw.trim().toLowerCase(Locale.ROOT));
        return REPAIR.equals(lower)
                || REGISTRY_REPAIR.equals(lower)
                || SRE_REPAIR_ESCAPE.equals(lower)
                || "repair".equals(lower)
                || "repair_escape".equals(lower)
                || "sre:repair_escape".equals(lower)
                || "habitrain:repair".equals(lower)
                || (raw.indexOf(':') < 0 && SetAliases.REPAIR_CLASSES.contains(lower));
    }

    public static boolean isMurder(String raw) {
        if (raw == null) {
            return false;
        }
        String lower = stripKnownPrefix(raw.trim().toLowerCase(Locale.ROOT));
        return MURDER.equals(lower)
                || REGISTRY_MURDER.equals(lower)
                || "murder".equals(lower)
                || "habitrain:murder".equals(lower)
                || (raw.indexOf(':') < 0 && SetAliases.MURDER_CLASSES.contains(lower));
    }

    private static @org.jetbrains.annotations.Nullable String canonicalBridgedSre(String rawTrimmed, String lower) {
        boolean hasColon = rawTrimmed.indexOf(':') >= 0;
        String stripped = stripKnownPrefix(lower);
        if (ROLE_ROTATION.equals(stripped) || (!hasColon && SetAliases.ROLE_ROTATION_CLASSES.contains(stripped))) {
            return ROLE_ROTATION;
        }
        if (TNT_TAG.equals(stripped) || (!hasColon && SetAliases.TNT_TAG_CLASSES.contains(stripped))) {
            return TNT_TAG;
        }
        if (EVIL_WAR.equals(stripped) || (!hasColon && SetAliases.EVIL_WAR_CLASSES.contains(stripped))) {
            return EVIL_WAR;
        }
        if (SUPER_LOOSE_END.equals(stripped) || (!hasColon && SetAliases.SUPER_LOOSE_END_CLASSES.contains(stripped))) {
            return SUPER_LOOSE_END;
        }
        if (GAMBLER.equals(stripped) || (!hasColon && SetAliases.GAMBLER_CLASSES.contains(stripped))) {
            return GAMBLER;
        }
        if (ROLE_PICK.equals(stripped) || (!hasColon && SetAliases.ROLE_PICK_CLASSES.contains(stripped))) {
            return ROLE_PICK;
        }
        return null;
    }

    private static final class SetAliases {
        private static final java.util.Set<String> REPAIR_CLASSES = java.util.Set.of(
                "srerepairgamemode", "repairgamemode", "repairescapegamemode",
                "srerepairescapegamemode");
        private static final java.util.Set<String> MURDER_CLASSES = java.util.Set.of(
                "sremurdergamemode", "murdergamemode");
        private static final java.util.Set<String> ROLE_ROTATION_CLASSES = java.util.Set.of(
                "srerolerotationgamemode", "rolerotationgamemode");
        private static final java.util.Set<String> TNT_TAG_CLASSES = java.util.Set.of(
                "sretnttaggamemode", "tnttaggamemode");
        private static final java.util.Set<String> EVIL_WAR_CLASSES = java.util.Set.of(
                "sreevilwargamemode", "evilwargamemode");
        private static final java.util.Set<String> SUPER_LOOSE_END_CLASSES = java.util.Set.of(
                "sresuperlooseendgamemode", "superlooseendgamemode");
        private static final java.util.Set<String> GAMBLER_CLASSES = java.util.Set.of(
                "sregamblergamemode", "gamblergamemode");
        private static final java.util.Set<String> ROLE_PICK_CLASSES = java.util.Set.of(
                "srerolepickgamemode", "rolepickgamemode");
    }

    private static String stripKnownPrefix(String lower) {
        if (lower.startsWith("habitrain_core:")) {
            return lower.substring("habitrain_core:".length());
        }
        int dot = lower.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < lower.length() && lower.indexOf(':') < 0) {
            return lower.substring(dot + 1);
        }
        return lower;
    }
}
