package com.habitrain.core.game.sre.role.component;

/**
 * Pure pricing policy for Mime Killer's task-discounted Frenzy purchase.
 * Kept free of CCA/Minecraft bootstrap dependencies so unit tests can exercise it directly.
 */
public final class MimeKillerPsychoPolicy {
    public static final int BASE_PSYCHO_PRICE = 500;
    public static final int PSYCHO_DISCOUNT_PER_TASK = 50;

    private MimeKillerPsychoPolicy() {}

    public static int clampDiscount(int discount) {
        return Math.max(0, Math.min(BASE_PSYCHO_PRICE, discount));
    }

    /** Each completed task permanently reduces Frenzy price by 50 coins for the round, down to 0. */
    public static int discountAfterTask(int currentDiscount) {
        return clampDiscount(Math.max(0, currentDiscount) + PSYCHO_DISCOUNT_PER_TASK);
    }

    /** Buying Frenzy does not reset accumulated task discounts within the same round. */
    public static int discountAfterPurchase(int currentDiscount) {
        return clampDiscount(currentDiscount);
    }

    public static int effectivePrice(int discount) {
        return Math.max(0, BASE_PSYCHO_PRICE - clampDiscount(discount));
    }
}
