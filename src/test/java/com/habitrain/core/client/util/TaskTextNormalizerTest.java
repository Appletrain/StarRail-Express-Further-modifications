package com.habitrain.core.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TaskTextNormalizerTest {

    @Test
    void collapsesAdjacentDuplicateGoJoinInSurvivalAndKillerPrompts() {
        assertEquals("你觉得该去吃点零食。",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你觉得该去去吃点零食。"));
        assertEquals("你觉得该去喝点东西。",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你觉得该去去喝点东西。"));
        assertEquals("你感觉想去洗个澡 - 在花洒下或者在水中",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你感觉想去去洗个澡 - 在花洒下或者在水中"));
        assertEquals("你可以假装去做些锻炼 - 在锻炼室奔跑",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你可以假装去去做些锻炼 - 在锻炼室奔跑"));
        assertEquals("你覺得該去吃點零食。",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你覺得該去去吃點零食。"));
    }

    @Test
    void preservesCleanTaskPromptsEnglishTextAndNullOrEmptyInputs() {
        assertNull(TaskTextNormalizer.collapseDuplicateGoPrompt(null));
        assertEquals("", TaskTextNormalizer.collapseDuplicateGoPrompt(""));
        assertEquals("你觉得该去读书。",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你觉得该去读书。"));
        assertEquals("你可以假装去睡一觉",
                TaskTextNormalizer.collapseDuplicateGoPrompt("你可以假装去睡一觉"));
        assertEquals("去去就来",
                TaskTextNormalizer.collapseDuplicateGoPrompt("去去就来"));
        assertEquals("You feel like going to get a snack.",
                TaskTextNormalizer.collapseDuplicateGoPrompt("You feel like going to get a snack."));
    }
}
