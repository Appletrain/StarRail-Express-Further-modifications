package com.habitrain.core.client.gui;

import com.habitrain.core.game.sre.role.shop.SnakeFruitPricePolicy;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-function motion envelopes, angled wet-ink postmark geometry, and hotbar-clear side-first
 * supply-requisition tooltip placement for {@link TicketShopRenderer}.
 *
 * <p>Free of {@code Minecraft.getInstance()} dependencies so all phase-separated punch/tear curves,
 * {@code F6} zero-displacement invariants, postmark non-overlap bounds, and {@code 640x360} / {@code 480x270}
 * hotbar-clear viewport clamping guarantees are deterministically verifiable in headless JUnit tests.</p>
 */
public final class TicketShopMotion {

    /** Total duration of the conductor perforation punch, tear-off drop, and fresh lower-stub spring rebound. */
    public static final long PUNCH_TEAR_MS = 240L;
    /** Intense core tungsten perforation-punch flash window ({@code 0..90ms}). */
    public static final long PUNCH_FLASH_MS = 90L;

    /** Normalized phase {@code t = 0.08} ({@code 19.2ms}) when the punched lower stub shears free and begins falling. */
    public static final float DETACH_DROP_START_T = 0.08f;
    /** Normalized phase {@code t = 0.52} ({@code 124.8ms}) when the falling detached stub finishes fading out at {@code +11px}. */
    public static final float DETACH_DROP_END_T = 0.52f;
    /** Normalized phase {@code t = 0.48} ({@code 115.2ms}) when the fresh replacement lower stub begins springing into place. */
    public static final float FRESH_STUB_REBOUND_START_T = 0.48f;

    /** Total duration of the 2nd-order underdamped horizontal denial shake. */
    public static final long DENY_SHAKE_MS = 320L;
    /** Static coral-red border highlight duration when {@code F6} low-motion mode is active ({@code 0px} shake). */
    public static final long DENY_F6_HIGHLIGHT_MS = 200L;

    public static final float DENY_SHAKE_AMPLITUDE_PX = 4.5f;
    public static final float DENY_SHAKE_DAMPING = 6.5f;
    public static final float DENY_SHAKE_CYCLES = 3.0f;

    /** Philatelic postmark counter-clockwise stamp angle in degrees. */
    public static final float POSTMARK_ANGLE_DEG = -11.0f;

    /** Minimum inset from all four viewport edges for the hovered Supply Requisition Slip. */
    public static final int TOOLTIP_VIEWPORT_MARGIN = 6;
    private static final int DEFAULT_HOTBAR_WIDTH = 176;

    // ---- Color Tokens ----
    /** Warm 2700K tungsten conductor punch core glint (#FFF4D8). */
    public static final int TUNGSTEN_CORE_ARGB = 0xFFFFF4D8;
    /** Warm 2700K tungsten conductor punch outer filament glow (#FFB55E). */
    public static final int TUNGSTEN_GLOW_ARGB = 0xFFFFB55E;
    /** Coral-red blade-edge denial alert rim (#E86A64). */
    public static final int CORAL_DENY_ARGB = 0xFFE86A64;

    /** Emerald Conductor Ink (#3DAE7B) for discounted offers (-N%). */
    public static final int POSTMARK_DISCOUNT_INK = 0xFF3DAE7B;
    /** Cinnabar Vermilion Ink (#C84B44) for surcharged/inflated offers (+N%). */
    public static final int POSTMARK_SURCHARGE_INK = 0xFFC84B44;
    /** Amethyst Cipher Ink (#9E6FD4) for encrypted/scrambling Red Apple offers. */
    public static final int POSTMARK_CIPHER_INK = 0xFF9E6FD4;

    public enum PostmarkKind {
        NONE(0),
        DISCOUNT(POSTMARK_DISCOUNT_INK),
        SURCHARGE(POSTMARK_SURCHARGE_INK),
        CIPHER(POSTMARK_CIPHER_INK);

        private final int inkArgb;

        PostmarkKind(int inkArgb) {
            this.inkArgb = inkArgb;
        }

        public int inkArgb() {
            return inkArgb;
        }
    }

    /**
     * Phase-separated conductor punch &amp; tear-stub rebound state:
     * <ul>
     *   <li>{@code t in [0.00, 0.46]} (Punch &amp; Tear-Off): {@code freshLowerStubAlpha == 0.0f} so the lower
     *       stub cavity remains an open dark velvet slot while the single detached old stub drops
     *       {@code +2px -> +11px} at {@code +4.5°} tilt ({@code 1.0 -> 0.0} fade across {@code [0.08, 0.52]}),
     *       eliminating any double-printed price overlap;</li>
     *   <li>{@code t in [0.48, 1.00)} (Fresh Stub Rebound): {@code freshLowerStubAlpha} fades {@code 0.0 -> 1.0}
     *       while {@code freshLowerStubOffsetY} springs {@code +5px -> 0px} with a warm gilt rim flash.</li>
     * </ul>
     */
    public record PunchTearState(
            boolean active,
            float progress,
            float punchFlash,
            float notchIndentPx,
            float detachedStubDropPx,
            float detachedStubTiltDeg,
            float detachedStubAlpha,
            float freshLowerStubAlpha,
            float freshLowerStubOffsetY,
            float freshTicketScale,
            float freshTicketOffsetY,
            float giltRimFlash
    ) {
        public static final PunchTearState INACTIVE = new PunchTearState(
                false, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f,
                1.0f, 0.0f,
                1.0f, 0.0f, 0.0f);
    }

    public record DenyShakeState(
            boolean active,
            float progress,
            float offsetX,
            float coralRimFlash,
            float coinPlaqueDx,
            float coinCoralFlash
    ) {
        public static final DenyShakeState INACTIVE = new DenyShakeState(
                false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    public record PostmarkLayout(
            PostmarkKind kind,
            String label,
            int inkArgb,
            float centerX,
            float centerY,
            float boxW,
            float boxH,
            float angleDeg,
            float textScale,
            float aabbLeft,
            float aabbTop,
            float aabbRight,
            float aabbBottom
    ) {
    }

    public record TooltipBox(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public boolean overlapsRect(int rx, int ry, int rw, int rh) {
            return rw > 0 && rh > 0 && x < rx + rw && right() > rx && y < ry + rh && bottom() > ry;
        }

        public int intersectionArea(int rx, int ry, int rw, int rh) {
            if (!overlapsRect(rx, ry, rw, rh)) {
                return 0;
            }
            int ix = Math.min(right(), rx + rw) - Math.max(x, rx);
            int iy = Math.min(bottom(), ry + rh) - Math.max(y, ry);
            return Math.max(0, ix) * Math.max(0, iy);
        }
    }

    private TicketShopMotion() {
    }

    // ==================== 1. Phase-Separated Purchase Punch & Tear Rebound (240ms) ====================

    public static PunchTearState evaluateBuyPunchElapsed(long elapsedMs, boolean lowMotion) {
        if (elapsedMs < 0L || elapsedMs >= PUNCH_TEAR_MS) {
            return PunchTearState.INACTIVE;
        }
        return evaluateBuyPunch(elapsedMs / (float) PUNCH_TEAR_MS, lowMotion);
    }

    public static PunchTearState evaluateBuyPunch(float normalizedProgress, boolean lowMotion) {
        if (!Float.isFinite(normalizedProgress) || normalizedProgress < 0.0f || normalizedProgress >= 1.0f) {
            return PunchTearState.INACTIVE;
        }
        float t = Mth.clamp(normalizedProgress, 0.0f, 0.9999f);
        float ms = t * PUNCH_TEAR_MS;

        if (lowMotion) {
            // F6 low-motion: zero displacement, zero tear detachment, intact static stub + static gilt highlight
            float staticHighlight = ms < 180.0f ? (1.0f - ms / 180.0f) * 0.72f : 0.0f;
            if (staticHighlight <= 0.001f) {
                return PunchTearState.INACTIVE;
            }
            return new PunchTearState(
                    true, t,
                    0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f,
                    1.0f, 0.0f,
                    1.0f, 0.0f,
                    staticHighlight);
        }

        // 1) Warm 2700K Tungsten Perforation Punch Glint (0..90ms core + 90..136ms warm cooling afterglow)
        float punchFlash;
        if (ms <= 28.0f) {
            punchFlash = Mth.sin((ms / 28.0f) * Mth.HALF_PI);
        } else if (ms <= PUNCH_FLASH_MS) {
            float u = (ms - 28.0f) / (PUNCH_FLASH_MS - 28.0f);
            punchFlash = Mth.lerp(u, 1.0f, 0.68f);
        } else if (ms <= 138.0f) {
            float u = (ms - PUNCH_FLASH_MS) / 48.0f;
            float inv = 1.0f - u;
            punchFlash = 0.68f * inv * inv;
        } else {
            punchFlash = 0.0f;
        }
        float notchIndentPx = 1.45f * punchFlash;

        // 2) Phase A: Detached Torn Lower Stub Drop (+2px -> +11px, +4.5 deg tilt, 1.0 -> 0.0 fade across t in [0.08, 0.52])
        float detachedDropPx;
        float detachedTiltDeg;
        float detachedAlpha;
        if (t < DETACH_DROP_START_T) {
            float p = t / DETACH_DROP_START_T;
            float easeP = p * p;
            detachedDropPx = 2.0f * easeP;
            detachedTiltDeg = 0.6f * easeP;
            detachedAlpha = 1.0f;
        } else if (t <= DETACH_DROP_END_T) {
            float u = Mth.clamp((t - DETACH_DROP_START_T) / (DETACH_DROP_END_T - DETACH_DROP_START_T), 0.0f, 1.0f);
            float easeQuad = 1.0f - (1.0f - u) * (1.0f - u);
            float dropCurve = 0.45f * u + 0.55f * easeQuad;
            detachedDropPx = 2.0f + 9.0f * dropCurve;
            detachedTiltDeg = 0.6f + 3.9f * easeQuad;
            detachedAlpha = (1.0f - u * u * u) * (1.0f - 0.32f * u);
        } else {
            detachedDropPx = 11.0f;
            detachedTiltDeg = 4.5f;
            detachedAlpha = 0.0f;
        }

        // 3) Phase B: Fresh Replacement Lower Stub Rebound (strictly 0.0 alpha during t in [0.00, 0.48),
        //    then 0.0 -> 1.0 alpha & +5px -> 0px 2nd-order spring rebound across t in [0.48, 1.00))
        float freshStubAlpha;
        float freshStubOffsetY;
        float upperScale;
        float upperOffsetY;
        float giltRimFlash;

        if (t < FRESH_STUB_REBOUND_START_T) {
            freshStubAlpha = 0.0f;
            freshStubOffsetY = 5.0f;
            float punchRecoil = Mth.sin(Mth.clamp(t / 0.44f, 0.0f, 1.0f) * Mth.PI);
            upperScale = 1.0f - 0.032f * punchRecoil;
            upperOffsetY = 0.85f * punchRecoil;
            giltRimFlash = 0.34f * punchFlash;
        } else {
            float v = Mth.clamp((t - FRESH_STUB_REBOUND_START_T) / (1.0f - FRESH_STUB_REBOUND_START_T), 0.0f, 1.0f);
            float alphaU = Math.min(1.0f, v / 0.56f);
            freshStubAlpha = alphaU * (2.0f - alphaU);

            float spring = secondOrderSpringStep(v, 0.14f, 34.0f, 0.55f);
            freshStubOffsetY = 5.0f * (1.0f - spring);
            upperScale = 0.985f + 0.015f * spring;
            upperOffsetY = 0.55f * (1.0f - spring);
            giltRimFlash = Mth.sin(Math.min(1.0f, 0.10f + v * 0.90f) * Mth.PI) * (1.0f - 0.25f * v);
        }

        return new PunchTearState(
                true, t,
                punchFlash, notchIndentPx,
                detachedDropPx, detachedTiltDeg, detachedAlpha,
                freshStubAlpha, freshStubOffsetY,
                upperScale, upperOffsetY,
                giltRimFlash);
    }

    private static float secondOrderSpringStep(float normalizedU, float durationSec, float omega, float zeta) {
        float u = Mth.clamp(normalizedU, 0.0f, 1.0f);
        if (u <= 0.0f) {
            return 0.0f;
        }
        if (u >= 1.0f) {
            return 1.0f;
        }
        float z = Mth.clamp(zeta, 0.05f, 0.98f);
        float root = (float) Math.sqrt(1.0 - z * z);
        float omegaD = omega * root;

        float tau = u * durationSec;
        float raw = 1.0f - (float) Math.exp(-z * omega * tau)
                * ((float) Math.cos(omegaD * tau) + (z / root) * (float) Math.sin(omegaD * tau));

        float endTau = durationSec;
        float rawEnd = 1.0f - (float) Math.exp(-z * omega * endTau)
                * ((float) Math.cos(omegaD * endTau) + (z / root) * (float) Math.sin(omegaD * endTau));
        return Math.abs(rawEnd) > 1.0e-4f ? (raw / rawEnd) : u;
    }

    // ==================== 2. Insufficient-Funds / Cooldown Denial Shake (320ms) ====================

    /**
     * Exact analytical 2nd-order underdamped horizontal denial displacement:
     * {@code dx = 4.5 * exp(-6.5 * t) * sin(2 * pi * 3.0 * t)}.
     */
    public static float computeDenyShakeDx(float normalizedProgress, boolean lowMotion) {
        if (lowMotion || !Float.isFinite(normalizedProgress)
                || normalizedProgress <= 0.0f || normalizedProgress >= 1.0f) {
            return 0.0f;
        }
        return DENY_SHAKE_AMPLITUDE_PX
                * (float) Math.exp(-DENY_SHAKE_DAMPING * normalizedProgress)
                * (float) Math.sin(2.0 * Math.PI * DENY_SHAKE_CYCLES * normalizedProgress);
    }

    public static DenyShakeState evaluateDenyShakeElapsed(long elapsedMs, boolean lowMotion) {
        if (elapsedMs < 0L) {
            return DenyShakeState.INACTIVE;
        }
        if (lowMotion) {
            if (elapsedMs >= DENY_F6_HIGHLIGHT_MS) {
                return DenyShakeState.INACTIVE;
            }
            float u = elapsedMs / (float) DENY_F6_HIGHLIGHT_MS;
            float coralFlash = 1.0f - 0.35f * u;
            return new DenyShakeState(true, elapsedMs / (float) DENY_SHAKE_MS, 0.0f, coralFlash, 0.0f, coralFlash);
        }
        if (elapsedMs >= DENY_SHAKE_MS) {
            return DenyShakeState.INACTIVE;
        }
        return evaluateDenyShake(elapsedMs / (float) DENY_SHAKE_MS, false);
    }

    public static DenyShakeState evaluateDenyShake(float normalizedProgress, boolean lowMotion) {
        if (!Float.isFinite(normalizedProgress) || normalizedProgress < 0.0f || normalizedProgress >= 1.0f) {
            return DenyShakeState.INACTIVE;
        }
        if (lowMotion) {
            float elapsedMs = normalizedProgress * DENY_SHAKE_MS;
            if (elapsedMs >= DENY_F6_HIGHLIGHT_MS) {
                return DenyShakeState.INACTIVE;
            }
            float u = elapsedMs / DENY_F6_HIGHLIGHT_MS;
            float coralFlash = 1.0f - 0.35f * u;
            return new DenyShakeState(true, normalizedProgress, 0.0f, coralFlash, 0.0f, coralFlash);
        }
        float t = Mth.clamp(normalizedProgress, 0.0f, 0.9999f);
        float dx = computeDenyShakeDx(t, false);
        float attack = t < 0.05f ? (0.72f + 0.28f * (t / 0.05f)) : 1.0f;
        float coralFlash = attack * (1.0f - t) * (1.0f - 0.25f * t);
        float coinDx = 0.52f * dx;
        return new DenyShakeState(true, t, dx, coralFlash, coinDx, coralFlash);
    }

    // ==================== 3. Angled (-11 deg) Wet-Ink Postmark Stamp Solver ====================

    public static PostmarkKind classifyPostmark(int basePrice, int effectivePrice, boolean cipher) {
        if (cipher) {
            return PostmarkKind.CIPHER;
        }
        if (effectivePrice < basePrice) {
            return PostmarkKind.DISCOUNT;
        }
        if (effectivePrice > basePrice) {
            return PostmarkKind.SURCHARGE;
        }
        return PostmarkKind.NONE;
    }

    public static String formatPostmarkLabel(int basePrice, int effectivePrice, boolean cipher) {
        if (cipher) {
            return "??%";
        }
        if (effectivePrice == basePrice) {
            return "";
        }
        if (basePrice <= 0) {
            return "+MAX";
        }
        long pct = Math.max(1L, Math.round(Math.abs((double) effectivePrice - basePrice) * 100.0 / basePrice));
        if (pct > 999L) {
            return (effectivePrice < basePrice ? "-" : "+") + "999%";
        }
        return SnakeFruitPricePolicy.changeLabel(basePrice, effectivePrice);
    }

    /**
     * Solves the {@code -11°} angled mini-postmark seal inside the upper-right shoulder of a vertical
     * shop ticket ({@code 48x52}, {@code perfY = 38}), guaranteeing zero overlap with the top {@code 12px}
     * title band, the horizontal perforation seam {@code perfY}, the {@code 1.0f} lower-stub price digits,
     * and the outer left/right edges of the ticket card across all GUI scales.
     */
    public static @Nullable PostmarkLayout solvePostmarkLayout(
            float cardW,
            float cardH,
            float perfY,
            int basePrice,
            int effectivePrice,
            boolean cipher,
            int rawLabelWidthPx,
            double guiScale
    ) {
        PostmarkKind kind = classifyPostmark(basePrice, effectivePrice, cipher);
        if (kind == PostmarkKind.NONE || cardW < 24.0f || cardH < 32.0f) {
            return null;
        }
        String label = formatPostmarkLabel(basePrice, effectivePrice, cipher);
        if (label.isEmpty()) {
            return null;
        }

        int cleanRawW = Math.max(12, rawLabelWidthPx);
        float textScale;
        if (guiScale > 0.0) {
            long devPx = Math.max(1L, Math.round(0.6667 * guiScale));
            textScale = (float) (devPx / guiScale);
            if (cleanRawW * textScale > cardW * 0.39f && devPx > 2L) {
                textScale = (float) ((devPx - 1L) / guiScale);
            }
        } else {
            textScale = 2.0f / 3.0f;
        }

        float boxW = Mth.clamp(cleanRawW * textScale + 4.8f, 14.5f, cardW * 0.49f);
        float boxH = 8.0f * textScale + 3.4f;

        float rad = (float) Math.toRadians(Math.abs(POSTMARK_ANGLE_DEG));
        float cos = Mth.cos(rad);
        float sin = Mth.sin(rad);
        float halfAabbW = 0.5f * (boxW * cos + boxH * sin);
        float halfAabbH = 0.5f * (boxW * sin + boxH * cos);

        float minLeft = 1.0f;
        float maxRight = cardW - 1.0f;
        float centerX = Mth.clamp(maxRight - 0.3f - halfAabbW, minLeft + halfAabbW, maxRight - halfAabbW);

        // Keep strictly below the 12px header band and strictly above perfY - 1.8f (never touching lower price stub!)
        float minTop = 12.2f;
        float maxBottom = perfY - 1.8f;
        float idealCy = 19.3f;
        float loCy = minTop + halfAabbH;
        float hiCy = Math.max(loCy, maxBottom - halfAabbH);
        float centerY = Mth.clamp(idealCy, loCy, hiCy);

        return new PostmarkLayout(
                kind,
                label,
                kind.inkArgb(),
                centerX,
                centerY,
                boxW,
                boxH,
                POSTMARK_ANGLE_DEG,
                textScale,
                centerX - halfAabbW,
                centerY - halfAabbH,
                centerX + halfAabbW,
                centerY + halfAabbH
        );
    }

    // ==================== 4. Side-First Hotbar-Clear Supply Requisition Slip Placement ====================

    public static TooltipBox solveTooltipPlacement(
            int screenW,
            int screenH,
            int cardX,
            int cardY,
            int cardW,
            int cardH,
            int rawTipW,
            int rawTipH
    ) {
        int defaultHotbarX = (screenW - DEFAULT_HOTBAR_WIDTH) / 2;
        int defaultHotbarY = screenH - TicketShopLayout.BOTTOM_MARGIN - TicketShopLayout.HOTBAR_HEIGHT;
        return solveTooltipPlacement(
                screenW, screenH,
                cardX, cardY, cardW, cardH,
                rawTipW, rawTipH,
                0, TicketShopLayout.TOP_MARGIN,
                defaultHotbarX, defaultHotbarY, DEFAULT_HOTBAR_WIDTH, TicketShopLayout.HOTBAR_HEIGHT,
                -1, -1);
    }

    public static TooltipBox solveTooltipPlacement(
            int screenW,
            int screenH,
            int cardX,
            int cardY,
            int cardW,
            int cardH,
            int rawTipW,
            int rawTipH,
            @Nullable TicketShopLayout shopLayout,
            int leftReservePx
    ) {
        int hotbarX = (screenW - DEFAULT_HOTBAR_WIDTH) / 2;
        if (shopLayout == null) {
            int defaultHotbarY = screenH - TicketShopLayout.BOTTOM_MARGIN - TicketShopLayout.HOTBAR_HEIGHT;
            return solveTooltipPlacement(
                    screenW, screenH,
                    cardX, cardY, cardW, cardH,
                    rawTipW, rawTipH,
                    leftReservePx, TicketShopLayout.TOP_MARGIN,
                    hotbarX, defaultHotbarY, DEFAULT_HOTBAR_WIDTH, TicketShopLayout.HOTBAR_HEIGHT,
                    -1, -1);
        }
        return solveTooltipPlacement(
                screenW, screenH,
                cardX, cardY, cardW, cardH,
                rawTipW, rawTipH,
                leftReservePx, shopLayout.top(),
                hotbarX, shopLayout.hotbarTop(), DEFAULT_HOTBAR_WIDTH, TicketShopLayout.HOTBAR_HEIGHT,
                shopLayout.playerStripTop(), shopLayout.playerStripBottom());
    }

    /**
     * Ranks side-first ({@code RIGHT -> LEFT -> ABOVE -> BELOW}) candidate placements so any candidate
     * that stays completely clear of both the hovered ticket and the center {@code 176x32} hotbar
     * (plus {@code PlayerStrip} and left {@code CrewDocket}) wins strictly over any placement that
     * overlaps the hotbar, while clamping strictly within {@code [6, screenW - 6] x [6, screenH - 6]}.
     */
    public static TooltipBox solveTooltipPlacement(
            int screenW,
            int screenH,
            int cardX,
            int cardY,
            int cardW,
            int cardH,
            int rawTipW,
            int rawTipH,
            int leftReservePx,
            int shopTop,
            int hotbarX,
            int hotbarY,
            int hotbarW,
            int hotbarH,
            int playerStripTop,
            int playerStripBottom
    ) {
        int margin = TOOLTIP_VIEWPORT_MARGIN;
        int maxAllowedW = Math.max(40, screenW - 2 * margin);
        int maxAllowedH = Math.max(32, screenH - 2 * margin);
        int tipW = Mth.clamp(rawTipW, 40, maxAllowedW);
        int tipH = Mth.clamp(rawTipH, 32, maxAllowedH);

        int minX = margin;
        int maxX = Math.max(minX, screenW - margin - tipW);
        int minY = margin;
        int maxY = Math.max(minY, screenH - margin - tipH);

        int corridorMinX = leftReservePx > 0
                ? Math.min(maxX, Math.max(minX, leftReservePx - 2))
                : minX;
        int shopFloorMinY = Math.min(maxY, Math.max(minY, shopTop + 4));
        int hotbarClearMaxY = (hotbarH > 0 && hotbarY > 0)
                ? (hotbarY - 6 - tipH)
                : maxY;

        List<ScoredCandidate> candidates = new ArrayList<>(12);

        // 1. RIGHT of hovered ticket (cardRight + 6)
        int rightX = cardX + cardW + 6;
        if (rightX <= maxX) {
            if (hotbarClearMaxY >= minY) {
                int loY = Math.min(shopFloorMinY, hotbarClearMaxY);
                int tuckedY = Mth.clamp(cardY, Math.max(minY, loY), Math.min(maxY, hotbarClearMaxY));
                candidates.add(new ScoredCandidate(new TooltipBox(rightX, tuckedY, tipW, tipH), 0));
            }
            int alignedY = Mth.clamp(cardY, shopFloorMinY, maxY);
            candidates.add(new ScoredCandidate(new TooltipBox(rightX, alignedY, tipW, tipH), 5));
            int topAlignedY = Mth.clamp(cardY, minY, maxY);
            candidates.add(new ScoredCandidate(new TooltipBox(rightX, topAlignedY, tipW, tipH), 10));
        }

        // 2. LEFT of hovered ticket (cardLeft - tipW - 6), respecting leftReserve when possible
        int leftX = cardX - 6 - tipW;
        if (leftX >= minX) {
            if (hotbarClearMaxY >= minY) {
                int loY = Math.min(shopFloorMinY, hotbarClearMaxY);
                int tuckedY = Mth.clamp(cardY, Math.max(minY, loY), Math.min(maxY, hotbarClearMaxY));
                candidates.add(new ScoredCandidate(new TooltipBox(leftX, tuckedY, tipW, tipH), 35));
            }
            int alignedY = Mth.clamp(cardY, shopFloorMinY, maxY);
            candidates.add(new ScoredCandidate(new TooltipBox(leftX, alignedY, tipW, tipH), 40));
            int topAlignedY = Mth.clamp(cardY, minY, maxY);
            candidates.add(new ScoredCandidate(new TooltipBox(leftX, topAlignedY, tipW, tipH), 45));
        }

        int centeredCorridorX = Mth.clamp(cardX + cardW / 2 - tipW / 2, corridorMinX, maxX);
        int centeredAnyX = Mth.clamp(cardX + cardW / 2 - tipW / 2, minX, maxX);

        // 3. ABOVE hovered ticket (cardTop - tipH - 6)
        int aboveY = cardY - 6 - tipH;
        if (aboveY >= minY) {
            candidates.add(new ScoredCandidate(new TooltipBox(centeredCorridorX, aboveY, tipW, tipH), 110));
            if (centeredAnyX != centeredCorridorX) {
                candidates.add(new ScoredCandidate(new TooltipBox(centeredAnyX, aboveY, tipW, tipH), 120));
            }
        }

        // 4. BELOW hovered ticket (cardBottom + 6)
        int belowY = cardY + cardH + 6;
        if (belowY <= maxY) {
            candidates.add(new ScoredCandidate(new TooltipBox(centeredCorridorX, belowY, tipW, tipH), 170));
            if (hotbarW > 0) {
                int rightOfHotbarX = hotbarX + hotbarW + 6;
                if (rightOfHotbarX <= maxX) {
                    candidates.add(new ScoredCandidate(new TooltipBox(rightOfHotbarX, belowY, tipW, tipH), 160));
                }
                int leftOfHotbarX = hotbarX - 6 - tipW;
                if (leftOfHotbarX >= corridorMinX) {
                    candidates.add(new ScoredCandidate(new TooltipBox(leftOfHotbarX, belowY, tipW, tipH), 165));
                }
            }
            if (centeredAnyX != centeredCorridorX) {
                candidates.add(new ScoredCandidate(new TooltipBox(centeredAnyX, belowY, tipW, tipH), 180));
            }
        }

        // 5. Clamped fallbacks for extreme micro-viewports
        candidates.add(new ScoredCandidate(
                new TooltipBox(Mth.clamp(rightX, minX, maxX), Mth.clamp(cardY, minY, maxY), tipW, tipH), 250));
        candidates.add(new ScoredCandidate(
                new TooltipBox(centeredAnyX, Mth.clamp(belowY, minY, maxY), tipW, tipH), 260));

        TooltipBox best = candidates.getFirst().box();
        long bestPenalty = Long.MAX_VALUE;
        for (ScoredCandidate sc : candidates) {
            long penalty = evaluatePlacementPenalty(
                    sc.box(), sc.directionBias(),
                    screenW,
                    cardX, cardY, cardW, cardH,
                    leftReservePx,
                    hotbarX, hotbarY, hotbarW, hotbarH,
                    playerStripTop, playerStripBottom);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                best = sc.box();
            }
        }
        return best;
    }

    private record ScoredCandidate(TooltipBox box, int directionBias) {
    }

    private static long evaluatePlacementPenalty(
            TooltipBox cand,
            int directionBias,
            int screenW,
            int cardX, int cardY, int cardW, int cardH,
            int leftReservePx,
            int hotbarX, int hotbarY, int hotbarW, int hotbarH,
            int playerStripTop, int playerStripBottom
    ) {
        long penalty = directionBias + Math.abs(cand.y() - cardY) * 2L;

        // Tier 1 (strictly dominant): NEVER occlude the hovered ticket card itself
        if (cand.overlapsRect(cardX - 2, cardY - 2, cardW + 4, cardH + 4)) {
            int area = cand.intersectionArea(cardX - 2, cardY - 2, cardW + 4, cardH + 4);
            penalty += 10_000_000L + area * 500L;
        }

        // Tier 2: Keep center 176x32 brass hotbar completely unobstructed whenever any clear slot exists
        if (hotbarW > 0 && hotbarH > 0
                && cand.overlapsRect(hotbarX - 2, hotbarY - 3, hotbarW + 4, hotbarH + 6)) {
            int area = cand.intersectionArea(hotbarX - 2, hotbarY - 3, hotbarW + 4, hotbarH + 6);
            penalty += 1_000_000L + area * 120L;
        }

        // Tier 3: Keep pinned/expanded left CrewDocket and active bottom PlayerStrip unobstructed
        if (leftReservePx > 0 && cand.x() < leftReservePx - 2) {
            penalty += 250_000L + (long) (leftReservePx - cand.x()) * 200L;
        }
        if (playerStripTop > 0 && playerStripBottom > playerStripTop
                && cand.bottom() > playerStripTop - 2 && cand.y() < playerStripBottom + 2) {
            penalty += 200_000L + (long) (Math.min(cand.bottom(), playerStripBottom) - Math.max(cand.y(), playerStripTop)) * 80L;
        }

        // Tier 4: Soft preference to stay clear of the top-right coin balance HUD strip [screenW - 148..screenW - 6, 4..22]
        int coinLeft = Math.max(6, screenW - 148);
        if (cand.overlapsRect(coinLeft, 4, screenW - coinLeft - 6, 18)) {
            penalty += 4_000L;
        }

        return penalty;
    }
}
