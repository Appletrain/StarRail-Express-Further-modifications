package com.habitrain.core.client.util;

import com.habitrain.core.game.sre.task.SRETrainTaskWrapper;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Normalizes task labels so the UI can keep real translation keys while
 * stripping stray {@code "task."} prefixes from raw names, custom tasks, and
 * adjacent duplicate {@code "去去"} concatenation joints (e.g.
 * {@code "你觉得该去" + "去吃点零食。" -> "你觉得该去吃点零食。"}).
 */
public final class TaskTextNormalizer {

    private static final String[][] DUPLICATE_GO_PATTERNS = {
            {"该去去", "该去"},
            {"想去去", "想去"},
            {"假装去去", "假装去"},
            {"該去去", "該去"},
            {"假裝去去", "假裝去"}
    };

    private TaskTextNormalizer() {
    }

    /**
     * Pure string normalizer collapsing duplicate {@code "去去"} prompt joints such as
     * {@code "你觉得该去去吃点零食。"} -> {@code "你觉得该去吃点零食。"} without touching unrelated prose.
     */
    public static String collapseDuplicateGoPrompt(String raw) {
        if (raw == null || raw.isEmpty() || raw.indexOf('去') < 0) {
            return raw;
        }
        String result = raw;
        for (String[] pair : DUPLICATE_GO_PATTERNS) {
            String target = pair[0];
            String replacement = pair[1];
            while (result.contains(target)) {
                result = result.replace(target, replacement);
            }
        }
        return result;
    }

    /**
     * Composes the top-left survival HUD task prompt ({@code task.feel} / {@code task.fake} + normalized
     * task title) while deduplicating boundary {@code "去" + "去"} concatenation joints.
     */
    public static Component composeHudTaskLine(boolean killer, SREPlayerTaskComponent.TrainTask task) {
        if (task == null) {
            return Component.empty();
        }
        Component taskTitle = normalizeTaskTitle(task);
        MutableComponent prefix = Component.translatable("task." + (killer ? "fake" : "feel"));

        String prefixText = prefix.getString();
        String titleText = taskTitle.getString();
        if (prefixText.endsWith("去") && titleText.startsWith("去")) {
            String trimmedTitle = collapseDuplicateGoPrompt(titleText.substring(1));
            return prefix.append(Component.literal(trimmedTitle).setStyle(taskTitle.getStyle()));
        }

        String combined = prefixText + titleText;
        String collapsed = collapseDuplicateGoPrompt(combined);
        if (!collapsed.equals(combined)) {
            if (collapsed.startsWith(prefixText)) {
                String tail = collapsed.substring(prefixText.length());
                return prefix.append(Component.literal(tail).setStyle(taskTitle.getStyle()));
            }
            return Component.literal(collapsed).setStyle(taskTitle.getStyle());
        }
        return prefix.append(taskTitle);
    }

    public static Component normalizeTaskTitle(SREPlayerTaskComponent.TrainTask task) {
        if (task == null) {
            return Component.empty();
        }

        // DLC 任务包装器：直接用 displayName 字面量，不依赖 getType()==CUSTOM。
        // 包装器挂在 CUSTOM 槽位，若不在此拦截会走 SRE 原版 task.* 翻译产生错误文本。
        if (task instanceof SRETrainTaskWrapper) {
            String name = task.getName();
            if (name == null || name.isBlank()) {
                return Component.empty();
            }
            return Component.literal(collapseDuplicateGoPrompt(name));
        }

        String name = task.getName();
        if (name == null || name.isBlank()) {
            return Component.empty();
        }

        if (task.getType() == SREPlayerTaskComponent.Task.CUSTOM) {
            return Component.literal(collapseDuplicateGoPrompt(name));
        }

        return normalizeTaskKey(name.startsWith("task.") ? name : "task." + name);
    }

    private static Component normalizeTaskKey(String key) {
        if (key == null || key.isBlank()) {
            return Component.empty();
        }

        String normalized = key;
        if (normalized.startsWith("task.task.")) {
            normalized = normalized.substring("task.".length());
        }

        if (Language.getInstance().has(normalized)) {
            return Component.translatable(normalized);
        }

        if (normalized.startsWith("task.")) {
            String suffix = normalized.substring("task.".length());
            if (Language.getInstance().has(suffix)) {
                return Component.translatable(suffix);
            }
            return Component.literal(collapseDuplicateGoPrompt(suffix));
        }

        return Component.literal(collapseDuplicateGoPrompt(normalized));
    }
}
