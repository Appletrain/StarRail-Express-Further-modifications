package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import net.minecraft.client.Minecraft;

/** F6 retains brief, event-driven transitions. Never use this to enable ambient effects. */
public final class LightMotion {
    private LightMotion() {}

    public static boolean disabled() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.options != null && mc.options.screenEffectScale().get() <= 0.01;
    }

    public static boolean enabled() {
        return ClientVisualPreferences.isLowMotionEnabled() && !disabled();
    }

    /** Bounded, monotone ease-out with no spring overshoot or frame-count dependency. */
    public static float enter(float elapsedMs, float durationMs) {
        float remaining = 1.0f - Math.clamp(elapsedMs / durationMs, 0.0f, 1.0f);
        return 1.0f - remaining * remaining;
    }

    /** Interpolate an existing UI value without running spring substeps or accumulating velocity. */
    public static float approach(NocturnalMotion.Spring1D state, float target, float dtSec) {
        float delta = target - state.pos();
        if (Math.abs(delta) < 0.005f) {
            state.snap(target);
        } else if (Float.isFinite(dtSec) && dtSec > 0) {
            state.snap(target - delta * (float) Math.exp(-26.0f * dtSec));
        }
        return state.pos();
    }

    static float boardingAlpha(long elapsedMs, float exitMs, boolean safetyCover) {
        float in = safetyCover ? 1.0f : enter(elapsedMs - 140L, 280);
        return in * (1.0f - enter(exitMs, RoundStartRelayController.REDUCED_MOTION_REVEAL_AT_MILLIS));
    }

    static float settlementAlpha(long elapsedMs, long exitMs) {
        return enter(elapsedMs - 60L, 340) * (1.0f - enter(exitMs, 580));
    }

    static float waitingAlpha(float entrance, float exitProgress) {
        return (0.42f + 0.58f * entrance) * (1 - exitProgress);
    }

    static float hangingPanelY(float hidden, long sinceOpen, long sinceClose) {
        float open = enter(sinceOpen, 200);
        float close = sinceClose < 0 ? 0 : Math.clamp(sinceClose / 160.0f, 0.0f, 1.0f);
        return Math.round(hidden * (1.0f - open * (1.0f - close * close)));
    }
}
