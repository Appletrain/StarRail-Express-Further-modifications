package com.habitrain.core.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Label fitting shared by the inventory stamps and the secondary menu tray. */
final class StampLabelLayout {
    private static final float PRIMARY_TIER = 0.78f;
    private static final float COMPACT_TIER = 0.58f;
    private static final String LEADING_FORBIDDEN = "：:，,。.、）)】]》！!？?·";

    record Layout(List<FormattedCharSequence> lines, float scale, boolean truncated) {}

    private StampLabelLayout() {}

    static Layout fit(Font font, Component label, float availableWidth, float pixelScale, float maximumHeight) {
        return fit(font, label, availableWidth, pixelScale, maximumHeight, false);
    }

    static Layout fit(Font font, Component label, float availableWidth, float pixelScale,
                      float maximumHeight, boolean restricted) {
        String plain = label == null ? "" : label.getString().trim();
        if (plain.isEmpty()) {
            float scale = StampArt.crispDu("", PRIMARY_TIER, pixelScale);
            return new Layout(List.of(), scale, false);
        }
        boolean verticalStamp = availableWidth < 50.0f;
        float primaryScale = StampArt.crispDu(plain, PRIMARY_TIER, pixelScale);
        boolean canTwoLinesPrimary = (8.0f * primaryScale + 1.0f) * 2 <= maximumHeight;

        // 1. 含冒号的状态型标签（如「简洁模式：关闭」「商店卡片：装饰」）：严禁冒号悬挂或落入次行行首
        int colonIdx = findColonSeparator(plain);
        if (colonIdx > 0 && colonIdx < plain.length() - 1) {
            String head = plain.substring(0, colonIdx).trim();
            String state = plain.substring(colonIdx + 1).trim();
            if (!head.isEmpty() && !state.isEmpty()) {
                if (!verticalStamp) {
                    String single = head + " · " + state;
                    float singleBudget = restricted ? availableWidth - 10.5f : availableWidth;
                    if (font.width(single) * primaryScale <= singleBudget + 0.2f) {
                        return new Layout(List.of(Component.literal(single).getVisualOrderText()), primaryScale, false);
                    }
                }
                if (canTwoLinesPrimary) {
                    float line1Budget = restricted ? availableWidth - (verticalStamp ? 5.5f : 10.5f) : availableWidth;
                    if (font.width(head) * primaryScale <= line1Budget + 0.5f
                            && font.width(state) * primaryScale <= availableWidth + 0.5f) {
                        return new Layout(List.of(
                                Component.literal(head).getVisualOrderText(),
                                Component.literal(state).getVisualOrderText()
                        ), primaryScale, false);
                    }
                }
                float compactScale = StampArt.crispDu(plain, COMPACT_TIER, pixelScale);
                return new Layout(List.of(
                        TicketArt.fit(font, Component.literal(head), availableWidth / compactScale).getVisualOrderText(),
                        TicketArt.fit(font, Component.literal(state), availableWidth / compactScale).getVisualOrderText()
                ), compactScale, false);
            }
        }

        // 2. 单行优先（同排统一字号阶梯 PRIMARY_TIER；OP 受限项预留右上角徽章净空）
        float singleLineBudget = restricted
                ? availableWidth - (verticalStamp ? 7.2f : 10.5f)
                : availableWidth;
        if (font.width(plain) * primaryScale <= singleLineBudget + 0.2f) {
            return new Layout(List.of(Component.literal(plain).getVisualOrderText()), primaryScale, false);
        }

        // 3. 均衡双行折行（避免「5+1」孤字与行首标点，并避开右上角 OP 徽章）
        if (canTwoLinesPrimary) {
            float firstLineBudget = restricted
                    ? availableWidth - (verticalStamp ? 6.0f : 10.5f)
                    : availableWidth;
            List<FormattedCharSequence> balanced = tryBalancedTwoLineSplit(
                    font, plain, firstLineBudget / primaryScale, availableWidth / primaryScale);
            if (balanced != null) {
                return new Layout(balanced, primaryScale, false);
            }
        }

        // 4. 次级紧凑档（仅在超长第三方条目放不下时启用，共 2 档字号阶梯）
        float compactScale = StampArt.crispDu(plain, COMPACT_TIER, pixelScale);
        float compactSingleBudget = restricted
                ? availableWidth - (verticalStamp ? 6.5f : 10.0f)
                : availableWidth;
        if (font.width(plain) * compactScale <= compactSingleBudget + 0.2f) {
            return new Layout(List.of(Component.literal(plain).getVisualOrderText()), compactScale, false);
        }
        if ((8.0f * compactScale + 1.0f) * 2 <= maximumHeight) {
            float firstLineBudget = restricted
                    ? availableWidth - (verticalStamp ? 5.5f : 10.0f)
                    : availableWidth;
            List<FormattedCharSequence> balancedCompact = tryBalancedTwoLineSplit(
                    font, plain, firstLineBudget / compactScale, availableWidth / compactScale);
            if (balancedCompact != null) {
                return new Layout(balancedCompact, compactScale, false);
            }
        }

        List<FormattedCharSequence> rawSplit = font.split(
                Component.literal(plain), Math.max(1, Math.round(availableWidth / compactScale)));
        int maxLines = (8.0f * compactScale + 1.0f) * 2 <= maximumHeight ? 2 : 1;
        boolean truncated = rawSplit.size() > maxLines;
        if (truncated && maxLines == 2) {
            int cut = findBalancedBreakIndex(plain);
            String l1 = plain.substring(0, cut).trim();
            String l2 = plain.substring(cut).trim();
            Component fitted1 = TicketArt.fit(font, Component.literal(l1), availableWidth / compactScale);
            Component fitted2 = TicketArt.fit(font, Component.literal(l2), availableWidth / compactScale);
            return new Layout(List.of(fitted1.getVisualOrderText(), fitted2.getVisualOrderText()), compactScale, true);
        }
        return new Layout(List.copyOf(rawSplit.subList(0, Math.min(maxLines, rawSplit.size()))), compactScale, truncated);
    }

    private static int findColonSeparator(String text) {
        int fw = text.indexOf('：');
        if (fw > 0) {
            return fw;
        }
        return text.indexOf(':');
    }

    private static boolean isLeadingForbidden(char c) {
        return LEADING_FORBIDDEN.indexOf(c) >= 0;
    }

    private static int findBalancedBreakIndex(String plain) {
        int cpCount = plain.codePointCount(0, plain.length());
        int targetCp = (cpCount + 1) / 2;
        int idx = plain.offsetByCodePoints(0, Math.min(cpCount - 1, Math.max(1, targetCp)));
        while (idx > 1 && idx < plain.length() && isLeadingForbidden(plain.charAt(idx))) {
            idx = plain.offsetByCodePoints(idx, -1);
        }
        return idx;
    }

    private static List<FormattedCharSequence> tryBalancedTwoLineSplit(
            Font font, String plain, float maxLine1LogicalW, float maxLine2LogicalW) {
        int cpCount = plain.codePointCount(0, plain.length());
        if (cpCount < 2) {
            return null;
        }
        int idealFirstCp = (cpCount + 1) / 2;
        int bestSplitIdx = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int c = 1; c < cpCount; c++) {
            int idx = plain.offsetByCodePoints(0, c);
            String left = plain.substring(0, idx).trim();
            String right = plain.substring(idx).trim();
            if (left.isEmpty() || right.isEmpty() || isLeadingForbidden(right.charAt(0))) {
                continue;
            }
            // 优先在空格处断词（英文）；中文允许任意非禁则字间均衡切分
            boolean hasAsciiBoundary = plain.charAt(idx - 1) == ' ' || plain.charAt(idx) == ' ';
            int w1 = font.width(left);
            int w2 = font.width(right);
            if (w1 <= maxLine1LogicalW + 0.5f && w2 <= maxLine2LogicalW + 0.5f) {
                int rightCps = right.codePointCount(0, right.length());
                int widowPenalty = (cpCount >= 4 && rightCps == 1) ? 40 : 0;
                int balanceDiff = Math.abs(c - idealFirstCp) * 6 + Math.abs(w1 - w2);
                int spaceBonus = hasAsciiBoundary ? -15 : 0;
                int score = balanceDiff + widowPenalty + spaceBonus;
                if (score < bestScore) {
                    bestScore = score;
                    bestSplitIdx = idx;
                }
            }
        }
        if (bestSplitIdx < 0) {
            return null;
        }
        String line1 = plain.substring(0, bestSplitIdx).trim();
        String line2 = plain.substring(bestSplitIdx).trim();
        return List.of(
                Component.literal(line1).getVisualOrderText(),
                Component.literal(line2).getVisualOrderText()
        );
    }
}
