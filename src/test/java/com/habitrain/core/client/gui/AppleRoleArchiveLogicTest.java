package com.habitrain.core.client.gui;

import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless unit tests for the Crew Registry (Art Deco role archive) logic,
 * Deco geometry/easing invariants, and upstream replacement contracts.
 */
class AppleRoleArchiveLogicTest {

    @Test
    void decoSteppedFrameIsClosedAndStartsAtTopCenter() {
        float[] outline = DecoArt.steppedOutline(10.0f, 20.0f, 100.0f, 60.0f, 3.0f);
        assertEquals(44, outline.length, "Stepped frame must have 22 vertices (top/bottom midpoints + 4 corners x 5 stair points)");
        assertEquals(60.0f, outline[0], 1e-4f, "Trace origin must be the top edge midpoint");
        assertEquals(20.0f, outline[1], 1e-4f);
        // Each stepped corner removes two 3px stair notches but keeps axis-aligned perimeter length
        assertEquals(2 * (100.0f + 60.0f), DecoArt.perimeter(outline), 1e-3f);
    }

    @Test
    void decoEasingAndTimelineAreWellBehaved() {
        assertEquals(0.0f, DecoArt.easeOutBack(0.0f), 1e-4f);
        assertEquals(1.0f, DecoArt.easeOutBack(1.0f), 1e-4f);
        assertTrue(DecoArt.easeOutBack(0.65f) > 1.0f, "easeOutBack should overshoot before settling");
        assertEquals(0.0f, DecoArt.window(50L, 100L, 200L), 1e-6f);
        assertEquals(0.5f, DecoArt.window(200L, 100L, 200L), 1e-6f);
        assertEquals(1.0f, DecoArt.window(900L, 100L, 200L), 1e-6f);
        assertEquals(0.0f, DecoArt.bump(0.0f), 1e-4f);
        assertEquals(1.0f, DecoArt.bump(0.5f), 1e-4f);
        float a = DecoArt.approach(0.0f, 10.0f, 0.016f, 12.0f);
        assertTrue(a > 0.0f && a < 10.0f, "approach must move toward the target without overshoot");
        for (int i = 0; i < 64; i++) {
            float h = DecoArt.hash(i);
            assertTrue(h >= 0.0f && h < 1.0f, "hash must stay in [0, 1)");
        }
    }

    @Test
    void monogramPicksFirstVisibleLetter() {
        assertEquals("警", DecoArt.monogram("警长"));
        assertEquals("S", DecoArt.monogram("[sheriff]"));
        assertEquals("?", DecoArt.monogram(""));
        assertEquals("?", DecoArt.monogram(null));
    }

    @Test
    void searchMatchesDisplayNameIdAndPinyinSafely() {
        assertTrue(RoleArchiveCatalog.matchesSearch("", "警长", "starrailexpress:sheriff", null));
        assertTrue(RoleArchiveCatalog.matchesSearch(null, "警长", "starrailexpress:sheriff", null));
        assertTrue(RoleArchiveCatalog.matchesSearch("SHERIFF", "警长", "starrailexpress:sheriff", null));
        assertTrue(RoleArchiveCatalog.matchesSearch("警", "警长", "starrailexpress:sheriff", null));
        assertTrue(RoleArchiveCatalog.matchesSearch("jz", "警长", "starrailexpress:sheriff",
                (q, name) -> "jz".equals(q) && "警长".equals(name)));
        assertFalse(RoleArchiveCatalog.matchesSearch("killer", "警长", "starrailexpress:sheriff", (q, n) -> false));
        // Faulty pinyin matcher must never crash search
        assertFalse(RoleArchiveCatalog.matchesSearch("boom", "警长", "starrailexpress:sheriff", (q, n) -> {
            throw new IllegalStateException("simulated pinyin error");
        }));
    }

    @Test
    void serialCodeIsDeterministicAndFormatted() {
        String a = RoleArchiveCatalog.serialCode("habitrain_core:sin_wrath");
        String b = RoleArchiveCatalog.serialCode("habitrain_core:sin_wrath");
        assertEquals(a, b);
        assertTrue(a.matches("HT-\\d{4}"), "Expected HT-XXXX format, got " + a);
    }

    @Test
    void itemClassificationMatchesUpstreamRules() {
        assertTrue(RoleArchiveCatalog.isRepairItem("repair_toolbox"));
        assertTrue(RoleArchiveCatalog.isRepairItem("escape_grapple"));
        assertFalse(RoleArchiveCatalog.isRepairItem("knife"));

        assertTrue(RoleArchiveCatalog.isOtherModeItem("magnifying_glass"));
        assertTrue(RoleArchiveCatalog.isOtherModeItem("hot_potato"));
        assertFalse(RoleArchiveCatalog.isOtherModeItem("revolver"));

        assertTrue(RoleArchiveCatalog.isInnocentType(0));
        assertTrue(RoleArchiveCatalog.isInnocentType(1));
        assertFalse(RoleArchiveCatalog.isInnocentType(4));
    }

    @Test
    void archiveScreenImplementsRefreshAccessAndLegacyArtifactsAreRemoved() {
        assertTrue(RoleIntroduceScreenRefreshAccess.class.isAssignableFrom(AppleRoleArchiveScreen.class));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("org.agmas.noellesroles.client.screen.RoleIntroduceScreen"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.habitrain.core.client.mixin.RoleIntroduceScreenMixin"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.habitrain.core.client.role.RoleBookTextTab"));

        // Registry contract accepts AppleRoleArchiveScreen constructor reference cleanly
        RoleIntroScreenRegistry.register(AppleRoleArchiveScreen::new);
        try {
            assertTrue(RoleIntroScreenRegistry.isRegistered());
        } finally {
            RoleIntroScreenRegistry.register(null);
        }
    }
}
