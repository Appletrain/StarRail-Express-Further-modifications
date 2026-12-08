package com.habitrain.core.client.gui;

import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import net.minecraft.resources.ResourceLocation;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless unit tests for the Astral Prism Crew Observatory (3-column role archive) logic,
 * prism geometry/easing invariants, HUD faction emblem mapping, and upstream replacement contracts.
 */
class AppleRoleArchiveLogicTest {

    @Test
    void prismBevelAndHexPolygonsAreClosedAndWellFormed() {
        float[] bevel = DecoArt.bevelPolygon(10.0f, 20.0f, 100.0f, 60.0f, 6.0f, 6.0f);
        assertEquals(12, bevel.length, "Asymmetric 45-degree bevel panel must have 6 clockwise vertices");
        assertEquals(16.0f, bevel[0], 1e-4f);
        assertEquals(20.0f, bevel[1], 1e-4f);
        // Top-right and bottom-left remain crisp 90-degree anchors
        assertEquals(110.0f, bevel[2], 1e-4f);
        assertEquals(20.0f, bevel[3], 1e-4f);
        assertEquals(10.0f, bevel[8], 1e-4f);
        assertEquals(80.0f, bevel[9], 1e-4f);
        float expectedPerim = (94.0f + 54.0f) * 2.0f + 2.0f * (float) Math.hypot(6.0, 6.0);
        assertEquals(expectedPerim, DecoArt.perimeter(bevel), 1e-3f);

        float[] hex = DecoArt.hexPolygon(50.0f, 40.0f, 10.0f, 12.0f);
        assertEquals(12, hex.length, "Hexagonal avatar pod must have 6 vertices");
        assertEquals(50.0f, hex[0], 1e-4f);
        assertEquals(28.0f, hex[1], 1e-4f);
        assertEquals(50.0f, hex[6], 1e-4f);
        assertEquals(52.0f, hex[7], 1e-4f);
    }

    @Test
    void threeColumnLayoutOrdersFiltersRosterDetailStrictlyLeftToRight() {
        // 1) Unselected browsing state (filterCollapse=0, selectionExpand=0)
        AppleRoleArchiveScreen.ColumnsLayout compact = AppleRoleArchiveScreen.solveColumns(427, 248, 0.0f, 0.0f);
        assertTrue(compact.compact(), "427x248 should engage compact density tuning");
        assertTrue(compact.filterW() >= 96, "Left filter column must preserve readable category labels");
        assertTrue(compact.rosterW() >= 104, "Middle role list column must fit HUD faction pods + role names");
        assertTrue(compact.detailW() >= 115, "Right detail column must retain primary reading width");
        assertEquals(compact.filterX() + compact.filterW() + compact.colGap(), compact.rosterX());
        assertEquals(compact.rosterX() + compact.rosterW() + compact.colGap(), compact.detailX());
        assertEquals(compact.stageX() + compact.stageW(), compact.detailX() + compact.detailW());

        // 2) Role selected & collapsed state (filterCollapse=1, selectionExpand=1):
        //    filter hides off-screen left, expand button docks at stageX, roster compresses & follows left, detail maximizes
        AppleRoleArchiveScreen.ColumnsLayout compactFocused = AppleRoleArchiveScreen.solveColumns(427, 248, 1.0f, 1.0f);
        assertTrue(compactFocused.filterX() + compactFocused.filterW() <= 0,
                "Collapsed filter panel must slide completely off the left screen edge");
        assertEquals(compactFocused.stageX(), compactFocused.expandX(),
                "Re-expand filter button must dock cleanly at the left stage edge");
        assertEquals(compactFocused.expandX() + compactFocused.expandW() + compactFocused.colGap(),
                compactFocused.rosterX(),
                "Compressed roster list must follow left right beside the re-expand button");
        assertTrue(compactFocused.rosterW() < compact.rosterW(),
                "Selected state must compress the middle role list width");
        assertTrue(compactFocused.detailW() >= Math.round(compactFocused.stageW() * 0.68f),
                "Detail panel must receive the largest screen share once a role is selected");
        assertEquals(compactFocused.stageX() + compactFocused.stageW(),
                compactFocused.detailX() + compactFocused.detailW());

        // 3) Re-expanded filter drawer while a role remains selected (filterCollapse=0, selectionExpand=1)
        AppleRoleArchiveScreen.ColumnsLayout compactReexpanded = AppleRoleArchiveScreen.solveColumns(427, 248, 0.0f, 1.0f);
        assertEquals(compactReexpanded.stageX(), compactReexpanded.filterX());
        assertEquals(compactFocused.rosterW(), compactReexpanded.rosterW(),
                "Roster stays compact while viewing a role even when filters are temporarily re-expanded");
        assertEquals(compactReexpanded.filterX() + compactReexpanded.filterW() + compactReexpanded.colGap(),
                compactReexpanded.rosterX());

        // Standard 1080p resolution (1920x1080 @ GUI Scale 2 -> 960x540)
        AppleRoleArchiveScreen.ColumnsLayout desktop = AppleRoleArchiveScreen.solveColumns(960, 540, 0.0f, 0.0f);
        assertFalse(desktop.compact(), "960x540 should use spacious desktop layout");
        assertTrue(desktop.filterX() < desktop.rosterX() && desktop.rosterX() < desktop.detailX());
        assertTrue(desktop.detailW() > desktop.rosterW() && desktop.rosterW() > desktop.filterW(),
                "Desktop visual hierarchy must expand progressively from filters -> roster -> detail");
        assertEquals(desktop.stageX() + desktop.stageW(), desktop.detailX() + desktop.detailW());

        AppleRoleArchiveScreen.ColumnsLayout desktopFocused = AppleRoleArchiveScreen.solveColumns(960, 540, 1.0f, 1.0f);
        assertTrue(desktopFocused.detailW() > desktop.detailW() + 180,
                "Desktop focused detail width must expand substantially after filter collapse & roster compression");
    }

    @Test
    void detailTabsFollowRequestedLeftToRightOrderAndPreserveFourCharTitles() {
        assertEquals(
                java.util.List.of(
                        "screen.roleintroduce.detail.intro",
                        "screen.roleintroduce.detail.story",
                        "screen.roleintroduce.detail.settings",
                        "screen.roleintroduce.detail.description",
                        "screen.roleintroduce.detail.shop",
                        "screen.roleintroduce.detail.initial_item",
                        "screen.roleintroduce.detail.related"
                ),
                RoleArchiveTabs.STANDARD_TAB_KEYS,
                "Tabs must sort left-to-right: 简介 -> 故事 -> 设定 -> 详细介绍 -> 商店 -> 初始物品 (-> 关联内容)"
        );

        // Simulate 6 CJK tab text widths: 简介(18), 故事(18), 设定(18), 详细介绍(36), 商店(18), 初始物品(36)
        int[] textWidths = {18, 18, 18, 36, 18, 36};
        int[] allocated = AppleRoleArchiveScreen.solveTabWidths(textWidths, 192, 12);
        assertEquals(6, allocated.length);
        for (int i = 0; i < textWidths.length; i++) {
            assertTrue(allocated[i] >= textWidths[i] + 6,
                    "Tab " + i + " width (" + allocated[i] + ") must fit full text (" + textWidths[i] + ") without ellipsis");
        }
    }

    @Test
    void factionEdgeThemesAndWaveformsMatchHabiTrainLore() {
        assertEquals(RoleArchiveEdgeFx.FactionTheme.NONE, RoleArchiveEdgeFx.resolveTheme(null));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.INNOCENT, RoleArchiveEdgeFx.themeForRoleType(0));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.INNOCENT, RoleArchiveEdgeFx.themeForRoleType(1));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.NEUTRAL, RoleArchiveEdgeFx.themeForRoleType(2));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.NEUTRAL_KILLER, RoleArchiveEdgeFx.themeForRoleType(3));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.KILLER, RoleArchiveEdgeFx.themeForRoleType(4));
        assertEquals(RoleArchiveEdgeFx.FactionTheme.VIGILANTE, RoleArchiveEdgeFx.themeForRoleType(5));

        // Physiological lub-dub heartbeat wave stays bounded in [0, 1] with distinct peaks
        float peakLub = RoleArchiveEdgeFx.heartbeatWave(0.11f);
        float peakDub = RoleArchiveEdgeFx.heartbeatWave(0.27f);
        float rest = RoleArchiveEdgeFx.heartbeatWave(0.75f);
        assertTrue(peakLub > 0.95f && peakDub > 0.65f && rest < 0.05f,
                "Low-SAN killer heartbeat must exhibit realistic lub-dub peaks and diastolic rest");

        // Selection surge envelope rises cleanly and decays back to zero
        assertEquals(0.0f, RoleArchiveEdgeFx.surgeEnvelope(-5L), 1e-4f);
        assertEquals(1.0f, RoleArchiveEdgeFx.surgeEnvelope(85L), 1e-4f);
        assertTrue(RoleArchiveEdgeFx.surgeEnvelope(260L) > 0.1f && RoleArchiveEdgeFx.surgeEnvelope(260L) < 0.9f);
        assertEquals(0.0f, RoleArchiveEdgeFx.surgeEnvelope(900L), 1e-4f);
    }

    @Test
    void factionEmblemSpritesMatchInGameTopLeftHudMoodBadges() {
        assertEquals(14.0f, DecoArt.FACTION_NATIVE_W, 1e-4f);
        assertEquals(17.0f, DecoArt.FACTION_NATIVE_H, 1e-4f);

        assertEquals(ResourceLocation.fromNamespaceAndPath("wathe", "hud/mood_happy"),
                RoleArchiveCatalog.factionSpriteForRoleType(0));
        assertEquals(ResourceLocation.fromNamespaceAndPath("wathe", "hud/mood_happy"),
                RoleArchiveCatalog.factionSpriteForRoleType(1));
        assertEquals(ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_neu"),
                RoleArchiveCatalog.factionSpriteForRoleType(2));
        assertEquals(ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_jester"),
                RoleArchiveCatalog.factionSpriteForRoleType(3));
        assertEquals(ResourceLocation.fromNamespaceAndPath("wathe", "hud/mood_killer"),
                RoleArchiveCatalog.factionSpriteForRoleType(4));
        assertEquals(ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_vig"),
                RoleArchiveCatalog.factionSpriteForRoleType(5));

        assertEquals(RoleArchiveCatalog.SPRITE_INNOCENT, RoleArchiveCatalog.categorySprite("innocent"));
        assertEquals(RoleArchiveCatalog.SPRITE_VIGILANTE, RoleArchiveCatalog.categorySprite("vigilante"));
        assertEquals(RoleArchiveCatalog.SPRITE_NEUTRAL, RoleArchiveCatalog.categorySprite("neutral"));
        assertEquals(RoleArchiveCatalog.SPRITE_NEUTRAL_KILLER, RoleArchiveCatalog.categorySprite("neutral_killer"));
        assertEquals(RoleArchiveCatalog.SPRITE_KILLER, RoleArchiveCatalog.categorySprite("killer"));
        assertNull(RoleArchiveCatalog.categorySprite("all"));
        assertNull(RoleArchiveCatalog.categorySprite("modifier"));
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
        assertFalse(DecoArt.textVisible(DecoArt.a(DecoArt.INK_BRIGHT, 0.01f)),
                "Sub-threshold alpha must skip Font draw to avoid vanilla <4 opaque flash bug");
        assertTrue(DecoArt.textVisible(DecoArt.a(DecoArt.INK_BRIGHT, 0.5f)));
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
