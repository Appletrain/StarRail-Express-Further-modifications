package com.habitrain.core.client.gui;

/**
 * Pure-JVM phase-lock relay controller bridging {@link VoteLaunchTransitionScreen} Point C perforation
 * tear ({@link #TEAR_AT_MILLIS} = {@code 320ms}) and {@link RoundWelcomeHudRenderer} ({@code 140}-tick
 * Winged Antique-Brass Boarding Banner) + {@link RoundWelcomeAudio}.
 *
 * <p>Eliminates the frame-eating discontinuity where upstream {@code RoundTextRenderer.startWelcome}
 * ticked invisibly behind {@link VoteLaunchTransitionScreen}:</p>
 * <ol>
 *   <li>While {@link VoteLaunchTransitionScreen} is active and has not yet reached the tear-reveal threshold
 *       ({@code exitElapsedMs < 320ms}, or {@code < 400ms} crossfade reveal under {@code F6} low-motion),
 *       {@code welcomeTime} is pinned at {@code >= 200} ({@code elapsed = 0.0f}) and {@link RoundWelcomeAudio}
 *       is deferred so <b>zero</b> intro frames are eaten behind the opaque ticket pile.</li>
 *   <li>The exact millisecond Point C crosses {@code 320ms} (or {@code 400ms} under {@code F6}), the latch
 *       releases from {@code elapsed = 0.0f}, triggers {@link RoundWelcomeAudio} <b>exactly once</b> in
 *       phase-lock with the perforation rip, and enables through-tear rendering behind the parting ticket halves.</li>
 *   <li>When {@link VoteLaunchTransitionScreen} finishes {@code EXIT_MILLIS} and calls {@code setScreen(null)},
 *       the post-tear millisecond anchor remains active through the end of the {@code 140}-tick banner,
 *       guaranteeing seamless {@code C^0} continuity ({@code deltaTick <= 1}) onto the live HUD with zero
 *       double-render.</li>
 * </ol>
 */
public final class RoundStartRelayController {

    public static final float TEAR_AT_MILLIS = 320.0f;
    public static final float REDUCED_MOTION_REVEAL_AT_MILLIS = 400.0f;
    public static final int RISER_WELCOME_TIME = 200;
    public static final int DURATION_TICKS = 140;
    public static final float MILLIS_PER_TICK = 50.0f;

    public record RelaySyncSnapshot(
            int adjustedWelcomeTime,
            float effectiveElapsedTicks,
            boolean triggerAudioNow,
            boolean renderThroughTearNow
    ) {
    }

    private static boolean launchOverlayActive;
    private static boolean tearRevealed;
    private static boolean welcomePendingPreTear;
    private static boolean deferredAudioPending;
    private static boolean audioConsumedForSession;
    private static boolean relayClockAnchored;
    private static long tearReleasedAtMillis = -1L;

    private RoundStartRelayController() {
    }

    public static void reset() {
        launchOverlayActive = false;
        tearRevealed = false;
        welcomePendingPreTear = false;
        deferredAudioPending = false;
        audioConsumedForSession = false;
        relayClockAnchored = false;
        tearReleasedAtMillis = -1L;
    }

    public static void onLaunchOverlayOpened() {
        launchOverlayActive = true;
        tearRevealed = false;
        relayClockAnchored = false;
        tearReleasedAtMillis = -1L;
    }

    public static void onLaunchOverlayClosed() {
        launchOverlayActive = false;
        tearRevealed = false;
        welcomePendingPreTear = false;
        deferredAudioPending = false;
        // Intentionally preserve relayClockAnchored & tearReleasedAtMillis so live HUD continues seamlessly!
    }

    public static void onWelcomeCleared() {
        welcomePendingPreTear = false;
        deferredAudioPending = false;
        audioConsumedForSession = false;
        relayClockAnchored = false;
        tearReleasedAtMillis = -1L;
    }

    public static void onStartWelcome(long nowMs) {
        audioConsumedForSession = false;
        if (launchOverlayActive && !tearRevealed) {
            welcomePendingPreTear = true;
            deferredAudioPending = true;
            relayClockAnchored = false;
            tearReleasedAtMillis = -1L;
        } else if (launchOverlayActive && tearRevealed) {
            welcomePendingPreTear = false;
            deferredAudioPending = true;
            relayClockAnchored = true;
            if (tearReleasedAtMillis < 0L) {
                tearReleasedAtMillis = nowMs;
            }
        } else {
            welcomePendingPreTear = false;
            deferredAudioPending = false;
            relayClockAnchored = false;
            tearReleasedAtMillis = -1L;
        }
    }

    public static float revealThresholdMillis(boolean reducedMotion) {
        return reducedMotion ? REDUCED_MOTION_REVEAL_AT_MILLIS : TEAR_AT_MILLIS;
    }

    public static boolean isTearRevealReached(boolean exitStarted, float exitElapsedMs, boolean reducedMotion) {
        if (!exitStarted || exitElapsedMs < 0.0f) {
            return false;
        }
        return exitElapsedMs >= revealThresholdMillis(reducedMotion);
    }

    public static boolean isHoldingWelcomePreTear() {
        return launchOverlayActive && !tearRevealed;
    }

    public static boolean isTearRevealWindowActive() {
        return launchOverlayActive && tearRevealed;
    }

    public static boolean shouldDeferWelcomeAudio() {
        return isHoldingWelcomePreTear();
    }

    /**
     * Guards {@link RoundWelcomeAudio} against duplicate playback if both the tear-release edge
     * and upstream {@code welcomeTime == 200} tick fire during the same welcome session.
     */
    public static boolean tryConsumeAudioTrigger() {
        if (isHoldingWelcomePreTear() || audioConsumedForSession) {
            return false;
        }
        audioConsumedForSession = true;
        deferredAudioPending = false;
        return true;
    }

    /**
     * Called at the tail of upstream {@code RoundTextRenderer.tick()} to keep {@code welcomeTime}
     * pinned at {@code >= 200} while pre-tear, or synchronized with the post-tear millisecond clock.
     */
    public static int reconcileWelcomeTimeAfterTick(int currentWelcomeTime, long nowMs) {
        if (currentWelcomeTime <= 0) {
            if (!isHoldingWelcomePreTear()) {
                onWelcomeCleared();
            }
            return currentWelcomeTime;
        }
        if (isHoldingWelcomePreTear()) {
            welcomePendingPreTear = true;
            if (!audioConsumedForSession) {
                deferredAudioPending = true;
            }
            return Math.max(currentWelcomeTime, RISER_WELCOME_TIME);
        }
        if (relayClockAnchored && tearReleasedAtMillis >= 0L) {
            float elapsedTicks = Math.max(0.0f, (nowMs - tearReleasedAtMillis) / MILLIS_PER_TICK);
            if (elapsedTicks >= DURATION_TICKS) {
                onWelcomeCleared();
                return 0;
            }
            return Math.max(1, (RISER_WELCOME_TIME - 1) - (int) Math.floor(elapsedTicks));
        }
        return currentWelcomeTime;
    }

    /**
     * Synchronizes {@link VoteLaunchTransitionScreen}'s Point C exit clock with the welcome relay.
     */
    public static RelaySyncSnapshot syncWithLaunchTransition(
            boolean exitStarted,
            float exitElapsedMs,
            boolean reducedMotion,
            long nowMs,
            int currentWelcomeTime
    ) {
        if (!launchOverlayActive) {
            launchOverlayActive = true;
        }
        boolean reached = isTearRevealReached(exitStarted, exitElapsedMs, reducedMotion);
        if (!reached) {
            tearRevealed = false;
            relayClockAnchored = false;
            tearReleasedAtMillis = -1L;
            int pinnedTime = currentWelcomeTime > 0
                    ? Math.max(currentWelcomeTime, RISER_WELCOME_TIME)
                    : currentWelcomeTime;
            if (currentWelcomeTime > 0 && !audioConsumedForSession) {
                welcomePendingPreTear = true;
                deferredAudioPending = true;
            }
            return new RelaySyncSnapshot(pinnedTime, 0.0f, false, false);
        }

        float threshold = revealThresholdMillis(reducedMotion);
        long overshootMs = Math.max(0L, Math.round(exitElapsedMs - threshold));
        tearRevealed = true;
        welcomePendingPreTear = false;
        tearReleasedAtMillis = nowMs - overshootMs;

        if (currentWelcomeTime <= 0 && !welcomePendingPreTear) {
            return new RelaySyncSnapshot(0, 0.0f, false, false);
        }

        relayClockAnchored = true;
        float elapsedTicks = Math.max(0.0f, (nowMs - tearReleasedAtMillis) / MILLIS_PER_TICK);
        // Ensure first tear-open frame already has tiny positive elapsed (> 0) so frame 0 renders immediately
        if (elapsedTicks <= 0.0f) {
            elapsedTicks = 0.02f;
        }

        boolean fireAudio = false;
        if ((deferredAudioPending || currentWelcomeTime >= RISER_WELCOME_TIME) && !audioConsumedForSession) {
            audioConsumedForSession = true;
            deferredAudioPending = false;
            fireAudio = true;
        }

        int syncedWelcomeTime;
        if (elapsedTicks >= DURATION_TICKS) {
            syncedWelcomeTime = 0;
        } else {
            syncedWelcomeTime = Math.max(1, (RISER_WELCOME_TIME - 1) - (int) Math.floor(elapsedTicks));
        }
        boolean shouldRender = elapsedTicks > 0.0f && elapsedTicks < DURATION_TICKS;
        return new RelaySyncSnapshot(syncedWelcomeTime, elapsedTicks, fireAudio, shouldRender);
    }

    /**
     * Resolves the continuous elapsed ticks ({@code 0..140}) for live HUD rendering after or without
     * {@link VoteLaunchTransitionScreen}.
     */
    public static float resolveLiveHudElapsedTicks(int welcomeTime, float partialTick, long nowMs) {
        if (isHoldingWelcomePreTear()) {
            return 0.0f;
        }
        if (relayClockAnchored && tearReleasedAtMillis >= 0L) {
            if (welcomeTime <= 0) {
                onWelcomeCleared();
                return 0.0f;
            }
            float elapsed = Math.max(0.02f, (nowMs - tearReleasedAtMillis) / MILLIS_PER_TICK);
            if (elapsed >= DURATION_TICKS) {
                onWelcomeCleared();
                return DURATION_TICKS;
            }
            return elapsed;
        }
        return RoundWelcomeHudRenderer.continuousElapsedTicks(welcomeTime, partialTick);
    }
}
