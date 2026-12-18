package com.habitrain.core.client.gui;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InGameInventoryBackdropTest {

    @Test
    void steadyStateBackdropIsExactTwentyPercentNeutralBlack() {
        assertEquals(51, InGameInventoryBackdrop.TARGET_DIM_ALPHA);
        assertEquals(0.20, InGameInventoryBackdrop.TARGET_DIM_ALPHA / 255.0, 1e-6);
        assertEquals(0x33000000, InGameInventoryBackdrop.TARGET_DIM_ARGB);

        int steadyAnimated = InGameInventoryBackdrop.computeBackdropArgb(InGameInventoryBackdrop.FADE_IN_MS, true);
        int afterSteady = InGameInventoryBackdrop.computeBackdropArgb(InGameInventoryBackdrop.FADE_IN_MS + 500L, true);
        int lightweightInstant = InGameInventoryBackdrop.computeBackdropArgb(0L, false);

        assertEquals(0x33000000, steadyAnimated);
        assertEquals(0x33000000, afterSteady);
        assertEquals(0x33000000, lightweightInstant);
        assertEquals(0, steadyAnimated & 0x00FFFFFF, "Backdrop RGB must be pure neutral black with zero color cast");
    }

    @Test
    void animatedFadeInProgressesMonotonicallyWithoutExceedingTwentyPercent() {
        int prevAlpha = 0;
        for (long ms = 0L; ms <= InGameInventoryBackdrop.FADE_IN_MS + 40L; ms += 10L) {
            int alpha = InGameInventoryBackdrop.computeDimAlpha(ms, true);
            assertTrue(alpha >= 1 && alpha <= InGameInventoryBackdrop.TARGET_DIM_ALPHA,
                    "Alpha out of [1..51] bounds at " + ms + "ms: " + alpha);
            assertTrue(alpha >= prevAlpha,
                    "Fade-in must be monotonic non-decreasing at " + ms + "ms");
            prevAlpha = alpha;
        }
        assertEquals(51, prevAlpha);
    }

    @Test
    void ticketScreenDrawsBackdropBeforeContentAndSuppressesDefaultTextureBackground() throws Exception {
        Path screenSource = Path.of("src/main/java/com/habitrain/core/client/gui/TicketInventoryScreen.java");
        assertTrue(Files.isRegularFile(screenSource));
        String src = Files.readString(screenSource, StandardCharsets.UTF_8);
        int backdrop = src.indexOf("InGameInventoryBackdrop.render(");
        int frame = src.indexOf("renderTicketFrame(graphics, mouseX, mouseY, delta)");
        assertTrue(backdrop >= 0 && frame > backdrop && src.contains("super.render(graphics, mouseX, mouseY, delta)"),
                "In-game backdrop must wrap outermost LimitedInventoryScreen#render");
        assertTrue(src.contains("InGameInventoryBackdrop.render("),
                "TicketInventoryScreen must delegate to InGameInventoryBackdrop.render");
        assertTrue(src.contains("renderTransparentBackground("),
                "TicketInventoryScreen must guard Screen#renderTransparentBackground against double darkening");
    }
}
