package com.habitrain.core.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Coordinates the 4-segment staggered entrance and crisp {@code 130ms} reverse exit choreography
 * for the in-game {@code LimitedInventoryScreen}, with deterministic keyframe seeking for
 * real-client screenshot audits. F6 fades panels together and keeps interactive hit targets fixed.
 */
@Environment(EnvType.CLIENT)
public final class InGameInventoryChoreography {

    public static final float HOTBAR_DELAY_MS = 20.0f;
    public static final float HOTBAR_DUR_MS = 140.0f;
    public static final float HOTBAR_ENTER_OFFSET_Y = 7.0f;
    public static final float HOTBAR_EXIT_OFFSET_Y = 6.0f;

    public static final float SHOP_DELAY_MS = 36.0f;
    public static final float SHOP_DUR_MS = 160.0f;
    public static final float SHOP_TICKET_STAGGER_MS = 16.0f;
    public static final float SHOP_TICKET_DUR_MS = 125.0f;
    public static final float SHOP_ENTER_OFFSET_Y = -9.0f;
    public static final float SHOP_TICKET_EXTRA_OFFSET_Y = -4.5f;
    public static final float SHOP_EXIT_OFFSET_Y = -7.0f;

    public static final float STRIP_DELAY_MS = 64.0f;
    public static final float STRIP_DUR_MS = 150.0f;
    public static final float STRIP_ENTER_OFFSET_Y = 7.0f;
    public static final float STRIP_EXIT_OFFSET_Y = 6.0f;

    public static final float DOCKET_DELAY_MS = 85.0f;
    public static final float PINNED_OPEN_INITIAL_SLIDE = 0.35f;

    public static final float TRAY_BOOK_DELAY_MS = 85.0f;
    public static final float TRAY_BOOK_DUR_MS = 135.0f;
    public static final float TRAY_BOOK_ENTER_OFFSET_Y = 5.0f;
    public static final float TRAY_BOOK_EXIT_OFFSET_Y = 4.0f;

    public static final float COIN_DUR_MS = 125.0f;
    public static final float COIN_ENTER_OFFSET_Y = -4.0f;
    public static final float COIN_EXIT_OFFSET_Y = -3.0f;

    public static final float ENTER_TIMELINE_MS = 320.0f;
    public static final float EXIT_DURATION_MS = 130.0f;
    private static final float MAX_TICKET_STAGGER_DELAY_MS = 144.0f;

    private static volatile Float pendingGlobalAuditPhase;
    private static volatile boolean pendingGlobalAuditExiting;

    private float elapsedEnterMs;
    private float exitElapsedMs;
    private boolean exiting;
    private boolean frozenForAudit;
    private boolean lightweight;
    private static final float LIGHT_ENTER_MS = 155.0f;

    public InGameInventoryChoreography() {
        reset(false);
    }

    public static void seekGlobalForAudit(float normalizedPhase, boolean exitingMode) {
        pendingGlobalAuditPhase = Mth.clamp(normalizedPhase, 0.0f, 1.0f);
        pendingGlobalAuditExiting = exitingMode;
    }

    public static void clearGlobalAuditSeek() {
        pendingGlobalAuditPhase = null;
        pendingGlobalAuditExiting = false;
    }

    public static boolean hasGlobalAuditSeek() {
        return pendingGlobalAuditPhase != null;
    }

    public void reset(boolean lowMotion) {
        this.frozenForAudit = false;
        this.lightweight = false;
        this.exiting = false;
        this.exitElapsedMs = 0.0f;
        this.elapsedEnterMs = lowMotion ? ENTER_TIMELINE_MS * 4.0f : 0.0f;
        Float globalPhase = pendingGlobalAuditPhase;
        if (globalPhase != null && !lowMotion) {
            seekForAudit(globalPhase, pendingGlobalAuditExiting);
        }
    }

    public void step(float dtSec, boolean lowMotion) {
        step(dtSec, lowMotion, false);
    }

    public void step(float dtSec, boolean lowMotion, boolean lightweight) {
        if (this.lightweight && !lightweight && !exiting && !frozenForAudit) {
            // Turning F6 off must not hide visible items behind the rich-mode stagger.
            elapsedEnterMs = Math.max(elapsedEnterMs, ENTER_TIMELINE_MS * 4);
        }
        this.lightweight = lightweight && !lowMotion;
        Float globalPhase = pendingGlobalAuditPhase;
        if (globalPhase != null && !lowMotion) {
            seekForAudit(globalPhase, pendingGlobalAuditExiting);
            return;
        }
        if (this.frozenForAudit) {
            return;
        }
        if (lowMotion) {
            if (this.exiting) {
                this.exitElapsedMs = EXIT_DURATION_MS;
            } else {
                this.elapsedEnterMs = ENTER_TIMELINE_MS * 4.0f;
            }
            return;
        }
        float safeDtMs = Float.isFinite(dtSec)
                ? Mth.clamp(dtSec, 0.0f, NocturnalMotion.Spring1D.MAX_FRAME_DT_SEC) * 1000.0f
                : 0.0f;
        if (this.exiting) {
            this.exitElapsedMs = Math.min(EXIT_DURATION_MS, this.exitElapsedMs + safeDtMs);
        } else {
            this.elapsedEnterMs = Math.min(ENTER_TIMELINE_MS * 8.0f, this.elapsedEnterMs + safeDtMs);
        }
    }

    /**
     * Initiates the {@code 130ms} reverse exit retraction when closing via {@code E} / {@code ESC}.
     *
     * @return {@code true} if the screen should stay mounted briefly to play the exit animation,
     *         or {@code false} if it should close immediately (effects disabled or second press).
     */
    public boolean beginExit(boolean lowMotion) {
        if (lowMotion || this.frozenForAudit) {
            this.exiting = true;
            this.exitElapsedMs = EXIT_DURATION_MS;
            return false;
        }
        if (this.exiting) {
            this.exitElapsedMs = EXIT_DURATION_MS;
            return false;
        }
        this.exiting = true;
        this.exitElapsedMs = 0.0f;
        return true;
    }

    public void cancelExit() {
        this.exiting = false;
        this.exitElapsedMs = 0.0f;
    }

    public void seekForAudit(float normalizedPhase, boolean exitingMode) {
        float p = Mth.clamp(normalizedPhase, 0.0f, 1.0f);
        this.frozenForAudit = true;
        this.exiting = exitingMode;
        if (exitingMode) {
            this.elapsedEnterMs = ENTER_TIMELINE_MS * 4.0f;
            this.exitElapsedMs = p * EXIT_DURATION_MS;
        } else if (p >= 0.999f) {
            this.elapsedEnterMs = ENTER_TIMELINE_MS * 4.0f;
            this.exitElapsedMs = 0.0f;
        } else {
            this.elapsedEnterMs = p * ENTER_TIMELINE_MS;
            this.exitElapsedMs = 0.0f;
        }
    }

    public void unfreezeForAudit() {
        this.frozenForAudit = false;
    }

    public boolean isFrozenForAudit() {
        return frozenForAudit;
    }

    public boolean isExiting() {
        return exiting;
    }

    public boolean isExitComplete() {
        return exiting && !frozenForAudit && exitElapsedMs >= EXIT_DURATION_MS - 0.5f;
    }

    public float elapsedEnterMs() {
        return elapsedEnterMs;
    }

    public float exitProgress() {
        if (!exiting) {
            return 0.0f;
        }
        return NocturnalMotion.PanelTransition.exitEaseIn(
                Mth.clamp(exitElapsedMs / EXIT_DURATION_MS, 0.0f, 1.0f));
    }

    public float exitRemainingFactor() {
        if (!exiting) return 1;
        float start = lightweight ? LightMotion.enter(elapsedEnterMs, LIGHT_ENTER_MS) : 1;
        return start * (1.0f - exitProgress());
    }

    public long effectiveBackdropElapsedMs() {
        return Math.max(0L, Math.round(elapsedEnterMs));
    }

    public float backdropExitMultiplier() {
        return exitRemainingFactor();
    }

    // ---- Segment 0: Top-Right Brass Coin Plaque (t = 0ms) ----

    public float coinPlaqueAlpha() {
        if (exiting) {
            return exitRemainingFactor();
        }
        return easeWindow(0.0f, COIN_DUR_MS);
    }

    public float coinPlaqueOffsetY() {
        if (lightweight) return 0.0f;
        if (exiting) {
            return COIN_EXIT_OFFSET_Y * exitProgress();
        }
        return (1.0f - easeWindow(0.0f, COIN_DUR_MS)) * COIN_ENTER_OFFSET_Y;
    }

    // ---- Segment 1: Center Hotbar Strip & Carry-On Slots (t = 20ms, 140ms window) ----

    public float hotbarAlpha() {
        if (exiting) {
            return exitRemainingFactor();
        }
        return easeWindow(HOTBAR_DELAY_MS, HOTBAR_DUR_MS);
    }

    public float hotbarOffsetY() {
        if (lightweight) return 0.0f;
        if (exiting) {
            return HOTBAR_EXIT_OFFSET_Y * exitProgress();
        }
        return (1.0f - easeWindow(HOTBAR_DELAY_MS, HOTBAR_DUR_MS)) * HOTBAR_ENTER_OFFSET_Y;
    }

    public int hotbarOffsetYPx() {
        return Math.round(hotbarOffsetY());
    }

    // ---- Segment 2: Top Brass Supply Shop Cabinet (t = 45ms, 165ms window + 16ms per-ticket stagger) ----

    public float shopCabinetAlpha() {
        if (exiting) {
            return exitRemainingFactor();
        }
        return easeWindow(SHOP_DELAY_MS, SHOP_DUR_MS);
    }

    public float shopCabinetOffsetY() {
        if (lightweight) return 0.0f;
        if (exiting) {
            return SHOP_EXIT_OFFSET_Y * exitProgress();
        }
        return (1.0f - easeWindow(SHOP_DELAY_MS, SHOP_DUR_MS)) * SHOP_ENTER_OFFSET_Y;
    }

    public float shopTicketProgress(int visibleOrder) {
        if (exiting) {
            return exitRemainingFactor();
        }
        int idx = Math.max(0, visibleOrder);
        float delay = SHOP_DELAY_MS + Math.min(idx * SHOP_TICKET_STAGGER_MS, MAX_TICKET_STAGGER_DELAY_MS);
        return easeWindow(delay, SHOP_TICKET_DUR_MS);
    }

    public float shopTicketAlpha(int visibleOrder) {
        if (exiting) {
            return exitRemainingFactor();
        }
        if (lightweight) return shopCabinetAlpha();
        return Mth.clamp(shopCabinetAlpha() * shopTicketProgress(visibleOrder), 0.0f, 1.0f);
    }

    public float shopTicketExtraOffsetY(int visibleOrder) {
        if (lightweight) return 0.0f;
        if (exiting) {
            return 0.0f;
        }
        return (1.0f - shopTicketProgress(visibleOrder)) * SHOP_TICKET_EXTRA_OFFSET_Y;
    }

    // ---- Segment 3: Bottom Carriage Seat Rail (t = 70ms, 155ms window) ----

    public float playerStripAlpha() {
        if (exiting) {
            return exitRemainingFactor();
        }
        return easeWindow(STRIP_DELAY_MS, STRIP_DUR_MS);
    }

    public float playerStripOffsetY() {
        if (lightweight) return 0.0f;
        if (exiting) {
            return STRIP_EXIT_OFFSET_Y * exitProgress();
        }
        return (1.0f - easeWindow(STRIP_DELAY_MS, STRIP_DUR_MS)) * STRIP_ENTER_OFFSET_Y;
    }

    // ---- Segment 4: Left-Edge Crew Docket & Bottom-Right Stamp Book (t = 85ms) ----

    public boolean isDocketReleased(boolean lowMotion) {
        return lowMotion || exiting || elapsedEnterMs >= DOCKET_DELAY_MS;
    }

    public float docketAlphaMultiplier() {
        if (lightweight && !exiting) return hotbarAlpha();
        return exitRemainingFactor();
    }

    public float trayBookAlpha() {
        if (exiting) {
            return exitRemainingFactor();
        }
        return easeWindow(TRAY_BOOK_DELAY_MS, TRAY_BOOK_DUR_MS);
    }

    public float trayBookOffsetY() {
        if (lightweight) return 0.0f;
        if (exiting) {
            return TRAY_BOOK_EXIT_OFFSET_Y * exitProgress();
        }
        return (1.0f - easeWindow(TRAY_BOOK_DELAY_MS, TRAY_BOOK_DUR_MS)) * TRAY_BOOK_ENTER_OFFSET_Y;
    }

    private float easeWindow(float delayMs, float durMs) {
        if (lightweight) return LightMotion.enter(elapsedEnterMs, LIGHT_ENTER_MS);
        float raw = Mth.clamp((elapsedEnterMs - delayMs) / Math.max(1.0f, durMs), 0.0f, 1.0f);
        float inv = 1.0f - raw;
        return 1.0f - inv * inv * inv;
    }

    /**
     * Forwards movement keys ({@code W/A/S/D/Space/Shift/Sprint}) to live player controls while the
     * brief {@code 130..140ms} close animation finishes so player locomotion is never stalled.
     */
    public static boolean forwardMovementKeyWhileClosing(Minecraft mc, int keyCode, int scanCode, boolean pressed) {
        if (mc == null || mc.options == null) {
            return false;
        }
        KeyMapping[] movementMappings = {
                mc.options.keyUp,
                mc.options.keyDown,
                mc.options.keyLeft,
                mc.options.keyRight,
                mc.options.keyJump,
                mc.options.keyShift,
                mc.options.keySprint
        };
        InputConstants.Key inputKey = InputConstants.getKey(keyCode, scanCode);
        boolean matched = false;
        for (KeyMapping mapping : movementMappings) {
            if (mapping != null && mapping.matches(keyCode, scanCode)) {
                KeyMapping.set(inputKey, pressed);
                if (pressed) {
                    KeyMapping.click(inputKey);
                }
                matched = true;
            }
        }
        return matched;
    }
}
