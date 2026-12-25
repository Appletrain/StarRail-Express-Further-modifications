package com.habitrain.core.client.gui;

import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import io.wifi.starrailexpress.api.NormalRole;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.SRERole.MoodType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless unit tests for the Midnight Sleeper Conductor Confidential Dossier (3-column role archive) logic,
 * geometry/easing invariants, compact & desktop lamp/clamp non-overlap, light-paper ink remapping,
 * 3D inverse-rotation lighting, GLSL core shaders, dead-texture elimination, and upstream replacement contracts.
 */
class AppleRoleArchiveLogicTest {
    @org.junit.jupiter.api.Test
    void archiveFiltersAreLiveAndCannotReopenAnotherProvidersHiddenRole() {
        var id = net.minecraft.resources.ResourceLocation.parse("archive_test:private");
        var hidden = new java.util.concurrent.atomic.AtomicBoolean(false);
        com.habitrain.core.api.role.v3.client.RoleArchiveVisibility.register(key -> id.equals(key) && hidden.get());
        com.habitrain.core.api.role.v3.client.RoleArchiveVisibility.register(key -> false);
        assertTrue(com.habitrain.core.api.role.v3.client.RoleArchiveVisibility.isVisible(id));
        hidden.set(true);
        assertFalse(com.habitrain.core.api.role.v3.client.RoleArchiveVisibility.isVisible(id));
        assertTrue(com.habitrain.core.api.role.v3.client.RoleArchiveVisibility.isVisible(
                net.minecraft.resources.ResourceLocation.parse("other:private")));
    }

    @Test
    void prismBevelAndHexPolygonsAreClosedAndWellFormed() {
        float[] bevel = DecoArt.bevelPolygon(10.0f, 20.0f, 100.0f, 60.0f, 6.0f, 6.0f);
        assertEquals(12, bevel.length, "Asymmetric 45-degree bevel panel must have 6 clockwise vertices");
        assertEquals(16.0f, bevel[0], 1e-4f);
        assertEquals(20.0f, bevel[1], 1e-4f);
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
    void threeColumnLayoutOrdersFiltersRosterDetailAndClears3dLampAndTopClampAcrossCompactAndDesktop() {
        for (int[] res : new int[][]{{427, 240}, {427, 248}, {480, 270}}) {
            int sw = res[0];
            int sh = res[1];
            AppleRoleArchiveScreen.ColumnsLayout compact = AppleRoleArchiveScreen.solveColumns(sw, sh);
            assertTrue(compact.compact(), sw + "x" + sh + " should engage compact density tuning");
            assertTrue(compact.filterW() >= 96, "Left filter column must preserve readable category labels");
            assertTrue(compact.rosterW() >= 100, "Middle role list column must fit mini frames + 4~5 char role names");
            assertTrue(compact.detailW() >= 118, "Right detail column must retain primary reading width");
            assertEquals(compact.filterX() + compact.filterW() + compact.colGap(), compact.rosterX());
            assertEquals(compact.rosterX() + compact.rosterW() + compact.colGap(), compact.detailX());
            assertEquals(compact.stageX() + compact.stageW(), compact.detailX() + compact.detailW());
            assertEquals(compact, AppleRoleArchiveScreen.solveColumns(sw, sh, 1.0f, 1.0f),
                    "Fixed wide-canvas desk layout must never squeeze or mutate column widths during camera pan");
            assertEquals(compact.peekLipW(),
                    (compact.filterX() + compact.filterW()) - Math.round(compact.detailStagePanX()),
                    "Detail camera pan must leave peekLipW exposed on the left edge");
            assertEquals(0, compact.bookmarkOutW(),
                    "Right-edge bookmark protrusions must be zeroed so inline tags get full sheet width");
            assertTrue((compact.detailX() + compact.detailW()) - compact.detailStagePanX() <= sw + 0.5f,
                    "Detail Focus viewport must frame [Roster + Expanded Unified Dossier] without clipping");

            int[] sBox = AppleRoleArchiveScreen.solveRosterBottomSearchBox(
                    compact.rosterX(), compact.rosterW(), compact.panelY(), compact.panelH(), true);
            assertTrue(sBox[0] > compact.rosterX() && sBox[0] + sBox[2] < compact.rosterX() + compact.rosterW(),
                    "Bottom search box must sit cleanly inside middle roster column");
            assertTrue(sBox[1] + sBox[3] < compact.panelY() + compact.panelH(),
                    "Bottom search box must rest inside the bottom leather pocket area");

            // A2: Compact mode 3D brass lamp base clearance
            float horizGap = compact.stageX() - ArchiveLamp.baseOuterRightScreenX(sw, sh);
            float vertGap = compact.panelY() - ArchiveLamp.baseOuterBottomScreenY(sw, sh);
            assertTrue(horizGap >= 8.0f,
                    "Compact horizontal clearance between 3D lamp base and ledger must be >= 8px at " + sw + "x" + sh + ", got " + horizGap);
            assertTrue(vertGap >= 8.0f,
                    "Compact vertical clearance between 3D lamp base and ledger must be >= 8px at " + sw + "x" + sh + ", got " + vertGap);

            // A1: Top 3D brass clipboard clamp fan ribs must never cross into the top HUD header bar
            int sheetY = compact.panelY() + 7;
            int sheetW = Math.max(96, compact.detailW() - 14);
            int headerBottom = compact.headerY() + compact.headerH();
            float clampW = AppleRoleArchiveScreen.solveClipboardClampWidth(sheetW, sheetY, headerBottom, true);
            float clampTopY = ArchiveHardware3D.clipboardClampTopY(sheetY, clampW);
            assertTrue(clampTopY >= headerBottom + 2.4f,
                    "Compact 3D clipboard clamp top (" + clampTopY + ") must stay >= 2.4px below header bottom (" + headerBottom + ")");

            // B4: Left peek hotzone must never invade middle-column tickets
            int peekMaxX = AppleRoleArchiveScreen.solvePeekHotzoneRightX(compact.peekLipW(), compact.colGap());
            float rosterLeftScreenX = compact.rosterX() - compact.detailStagePanX();
            assertTrue(peekMaxX < rosterLeftScreenX,
                    "Left peek hotzone (" + peekMaxX + ") must stay strictly left of middle ticket column (" + rosterLeftScreenX + ")");
        }

        for (int[] res : new int[][]{{640, 360}, {960, 540}}) {
            int sw = res[0];
            int sh = res[1];
            AppleRoleArchiveScreen.ColumnsLayout desktop = AppleRoleArchiveScreen.solveColumns(sw, sh);
            assertFalse(desktop.compact(), sw + "x" + sh + " should use spacious desktop layout");
            assertTrue(desktop.filterX() < desktop.rosterX() && desktop.rosterX() < desktop.detailX());
            assertTrue(desktop.detailW() > desktop.rosterW() && desktop.rosterW() > desktop.filterW(),
                    "Desktop visual hierarchy must expand progressively from filters -> roster -> detail");
            assertEquals(desktop.stageX() + desktop.stageW(), desktop.detailX() + desktop.detailW());

            assertTrue(desktop.rosterX() + desktop.rosterW() <= sw - 24,
                    "Initial Filter Focus (cameraPanX=0) must present both filter column and ticket roster in full");
            assertEquals(desktop.peekLipW(),
                    Math.round((desktop.filterX() + desktop.filterW()) - desktop.detailStagePanX()),
                    "Detail Focus must keep the 3-stepped brass filter clasp hotzone exposed at screen left");
            assertEquals(0, desktop.bookmarkOutW(),
                    "Desktop right-edge bookmark protrusions must be zeroed in favor of inline section jump tags");
            assertTrue((desktop.detailX() + desktop.detailW()) - desktop.detailStagePanX() <= sw,
                    "Expanded desktop detail sheet must fit cleanly inside the Detail Focus frame");

            int[] sBox = AppleRoleArchiveScreen.solveRosterBottomSearchBox(
                    desktop.rosterX(), desktop.rosterW(), desktop.panelY(), desktop.panelH(), false);
            assertTrue(sBox[0] > desktop.rosterX() && sBox[0] + sBox[2] < desktop.rosterX() + desktop.rosterW());
            assertTrue(sBox[1] + sBox[3] < desktop.panelY() + desktop.panelH());

            float horizGap = desktop.stageX() - ArchiveLamp.baseOuterRightScreenX(sw, sh);
            float vertGap = desktop.panelY() - ArchiveLamp.baseOuterBottomScreenY(sw, sh);
            assertTrue(horizGap >= 20.0f,
                    "Horizontal walnut-desk clearance between 3D lamp base and ledger must be >= 20px, got " + horizGap);
            assertTrue(vertGap >= 18.0f,
                    "Vertical walnut-desk clearance between 3D lamp base and ledger top must be >= 18px, got " + vertGap);

            int sheetY = desktop.panelY() + 10;
            int sheetW = Math.max(96, desktop.detailW() - 22);
            int headerBottom = desktop.headerY() + desktop.headerH();
            float clampW = AppleRoleArchiveScreen.solveClipboardClampWidth(sheetW, sheetY, headerBottom, false);
            assertTrue(ArchiveHardware3D.clipboardClampTopY(sheetY, clampW) >= headerBottom + 2.4f,
                    "Desktop 3D clipboard clamp top must never intrude into header bar");
        }
    }

    @Test
    void detailTabsFollowRequestedOrderAndInlineSectionJumpTagsFitWithinContentWidth() {
        assertEquals(
                List.of(
                        "screen.roleintroduce.detail.intro",
                        "screen.roleintroduce.detail.story",
                        "screen.roleintroduce.detail.settings",
                        "screen.roleintroduce.detail.description",
                        "screen.roleintroduce.detail.shop",
                        "screen.roleintroduce.detail.initial_item",
                        "screen.roleintroduce.detail.related"
                ),
                RoleArchiveTabs.STANDARD_TAB_KEYS,
                "Tabs must sort: 简介 -> 故事 -> 设定 -> 详细介绍 -> 商店 -> 初始物品 (-> 关联内容)"
        );

        int[] sevenTabRawWidths = {18, 18, 18, 18, 18, 18, 18};
        var compactTags = AppleRoleArchiveScreen.solveSectionTagStrip(200, 175, sevenTabRawWidths, true);
        assertEquals(7, compactTags.size());
        var lastCompact = compactTags.getLast();
        assertTrue(lastCompact.x() + lastCompact.w() <= 200 + 175,
                "Compact inline section jump tags must fit within contentW without overflowing");
        for (int i = 0; i < compactTags.size(); i++) {
            assertTrue(compactTags.get(i).w() >= 14);
            if (i > 0) {
                assertTrue(compactTags.get(i).x() > compactTags.get(i - 1).x() + compactTags.get(i - 1).w());
            }
        }

        int[] customLongWidths = {18, 18, 27, 18, 36, 18};
        var desktopTags = AppleRoleArchiveScreen.solveSectionTagStrip(320, 290, customLongWidths, false);
        assertEquals(6, desktopTags.size());
        var lastDesktop = desktopTags.getLast();
        assertTrue(lastDesktop.x() + lastDesktop.w() <= 320 + 290,
                "Desktop inline section jump tags must fit up to 4-char custom appendix titles cleanly");
    }

    @Test
    void dossierDesignTokensOswaldFloorPostmarkExtentAndInternalFlagFilterAreSound() {
        assertNotEquals(0xFF4BE3F5, DecoArt.CYAN, "Neon cyan token must be replaced by Orient brass");
        assertNotEquals(0xFFE2F2FF, DecoArt.SPECULAR, "Plastic white-blue specular token must be eliminated");
        assertEquals(0xFFF4EAD2, DecoArt.PAPER_CREAM, "Dossier main sheet must use warm antique ivory paper");
        assertEquals(0xFF2A2114, DecoArt.PAPER_INK_BODY, "Dossier body text must use deep walnut-brown print ink");

        // D2: Oswald vector TTF readability scale floor
        assertTrue(DecoArt.oswaldScale(0.46f) >= 0.65f, "Oswald font scale must never drop into blurry sub-0.65x pixel noise");
        assertTrue(DecoArt.oswaldScale(0.52f) >= 0.65f);

        // A5: Circular postmark wavy cancellation bars left extent (3.92 * r) & outer ring right extent (1.08 * r)
        assertEquals(100.0f - 15.0f * 3.92f, DecoArt.circularPostmarkLeftExtent(100.0f, 15.0f), 1e-3f);
        assertEquals(100.0f + 15.0f * 1.08f, DecoArt.circularPostmarkRightExtent(100.0f, 15.0f), 1e-3f);

        // D2: Raw untranslated internal flag detection
        assertTrue(RoleArchiveCatalog.isUntranslatedInternalFlag(
                "inner.role_self_select.disabled", "INNER.ROLE SELF SELECT.DISABLED"));
        assertTrue(RoleArchiveCatalog.isUntranslatedInternalFlag(
                "inner.role_self_select.disabled", "inner.role_self_select.disabled"));
        assertFalse(RoleArchiveCatalog.isUntranslatedInternalFlag(
                "inner.role_self_select.disabled", "禁止自选"));

        Component brightChat = Component.empty()
                .append(Component.literal("White").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("Yellow").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("Aqua").withStyle(ChatFormatting.AQUA));
        Component remapped = RoleArchiveTabs.editorialInk(brightChat, DecoArt.PAPER_INK_BODY);
        List<Integer> colors = new ArrayList<>();
        remapped.visit((style, seg) -> {
            TextColor tc = style.getColor();
            if (tc != null && !seg.isEmpty()) colors.add(tc.getValue() & 0x00FFFFFF);
            return Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        assertEquals(3, colors.size());
        for (int rgb : colors) {
            int r = (rgb >>> 16) & 0xFF;
            int g = (rgb >>> 8) & 0xFF;
            int b = rgb & 0xFF;
            float lum = 0.299f * r + 0.587f * g + 0.114f * b;
            assertTrue(lum < 120.0f, "Remapped ink RGB " + Integer.toHexString(rgb) + " must stay dark and legible on ivory paper");
        }

        Component coinPrice = DecoArt.priceWithGoldCoin(150, 0x94241C);
        List<Integer> coinColors = new ArrayList<>();
        coinPrice.visit((style, seg) -> {
            if (seg.contains("\uE781") && style.getColor() != null) {
                coinColors.add(style.getColor().getValue() & 0x00FFFFFF);
            }
            return Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        assertEquals(List.of(0xFFFFFF), coinColors, "Coin bitmap glyph must carry 0xFFFFFF style color");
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

        float peakLub = RoleArchiveEdgeFx.heartbeatWave(0.11f);
        float peakDub = RoleArchiveEdgeFx.heartbeatWave(0.27f);
        float rest = RoleArchiveEdgeFx.heartbeatWave(0.75f);
        assertTrue(peakLub > 0.95f && peakDub > 0.65f && rest < 0.05f,
                "Low-SAN killer heartbeat must exhibit realistic lub-dub peaks and diastolic rest");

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
        assertFalse(RoleArchiveCatalog.matchesSearch("boom", "警长", "starrailexpress:sheriff", (q, n) -> {
            throw new IllegalStateException("simulated pinyin error");
        }));
    }

    @Test
    void exactEnglishRoleIdsAndDuplicatePathsPrecedePartialMatches() {
        ResourceLocation first = ResourceLocation.parse("test_pack:sheriff");
        ResourceLocation second = ResourceLocation.parse("other:sheriff");
        ResourceLocation partial = ResourceLocation.parse("test_pack:sheriff_helper");
        assertEquals(0, RoleArchiveCatalog.identifierRank(" TEST_PACK:Sheriff ", first));
        assertEquals(1, RoleArchiveCatalog.identifierRank(" SHERIFF ", first));
        assertEquals(1, RoleArchiveCatalog.identifierRank(" SHERIFF ", second));
        assertEquals(2, RoleArchiveCatalog.identifierRank(" SHERIFF ", partial));
        assertEquals(2, RoleArchiveCatalog.identifierRank("other:sheriff", first));
        assertTrue(RoleArchiveCatalog.matchesSearch(" TEST_PACK:Sheriff ", "警长", first.toString(), null));
        assertFalse(RoleArchiveCatalog.matchesSearch(" TEST_PACK:Sheriff ", "警长", second.toString(), null));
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
    void archiveScreenImplementsRefreshAccessAndDeadAssetsAreEliminated() throws Exception {
        assertTrue(RoleIntroduceScreenRefreshAccess.class.isAssignableFrom(AppleRoleArchiveScreen.class));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("org.agmas.noellesroles.client.screen.RoleIntroduceScreen"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.habitrain.core.client.mixin.RoleIntroduceScreenMixin"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.habitrain.core.client.role.RoleBookTextTab"));
        // D3: Dead RoleArchiveAssets class and 3.6 MB unused GUI textures must be deleted
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("com.habitrain.core.client.gui.RoleArchiveAssets"));
        ClassLoader cl = AppleRoleArchiveLogicTest.class.getClassLoader();
        assertNull(cl.getResource("assets/habitrain_core/textures/gui/role_archive/walnut_desk_lit.png"),
                "Unused 3.6 MB role_archive PNG textures must be purged from resources");
        assertNull(cl.getResource("assets/habitrain_core/textures/gui/role_archive/dossier_sheet.png"),
                "Unused dossier_sheet.png must be purged from resources");

        // Verify all 3 active GLSL procedural shaders (json + vsh + fsh) exist and declare matching uniforms
        for (String shader : List.of("archive_material", "archive_lamp", "archive_item")) {
            for (String ext : List.of(".json", ".vsh", ".fsh")) {
                String path = "assets/habitrain_core/shaders/core/" + shader + ext;
                try (var in = cl.getResourceAsStream(path)) {
                    assertNotNull(in, "Active core shader resource must exist: " + path);
                    String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    assertFalse(content.isBlank(), "Shader resource must not be empty: " + path);
                }
            }
        }

        RoleIntroScreenRegistry.register(AppleRoleArchiveScreen::new);
        try {
            assertTrue(RoleIntroScreenRegistry.isRegistered());
        } finally {
            RoleIntroScreenRegistry.register(null);
        }
    }

    @Test
    void procedural3dLampHardwareInverseRotationAndConductorTicketPileContractsAreSound() {
        // 1. 3D spun-brass desk lamp defaults to Lamp-ON upon entry, extinguishes to 0.0 when OFF, and gates fluorescence strictly to Lamp-OFF
        ArchiveLamp lamp = new ArchiveLamp();
        assertTrue(lamp.isLampOn(), "Entering Role Archive must default to Lamp-ON state");
        assertEquals(1.0f, lamp.lampPower(), 1e-4f);
        assertEquals(0.0f, lamp.darknessFactor(), 1e-6f);
        assertEquals(0.0f, lamp.fluorescenceStrength(), 1e-6f, "Fluorescent item glow must be strictly invisible when lamp is ON");

        float coldOn = ArchiveLamp.computeFilamentIgnition(0.0f, true, 0.0f);
        float warmMid = ArchiveLamp.computeFilamentIgnition(0.55f, true, 0.0f);
        float warmFull = ArchiveLamp.computeFilamentIgnition(1.0f, true, 0.0f);
        float surgedOn = ArchiveLamp.computeFilamentIgnition(1.0f, true, 0.5f);
        float extinguishedOff = ArchiveLamp.computeFilamentIgnition(1.0f, false, 1.0f);
        assertTrue(coldOn >= 0.15f && coldOn < 0.30f, "Cold tungsten filament on Lamp-ON open must start with warm ember glow");
        assertTrue(warmMid > coldOn && warmFull >= 1.02f, "Filament ignition must ramp smoothly to full reading brightness");
        assertTrue(surgedOn > warmFull, "Carriage shimmer surge while Lamp-ON must gently boost filament output");
        assertEquals(0.0f, extinguishedOff, 1e-6f, "Turning the lamp OFF must completely extinguish the tungsten filament");

        // Clicking / toggling lamp OFF -> nocturnal darkness = 1.0 & fluorescent roster item backdrop = 1.0; re-opening resets to Lamp-ON
        lamp.setLampOn(false, true);
        assertFalse(lamp.isLampOn());
        assertEquals(0.0f, lamp.filamentIntensity(), 1e-6f);
        assertEquals(1.0f, lamp.darknessFactor(), 1e-5f);
        assertEquals(1.0f, lamp.fluorescenceStrength(), 1e-5f);

        lamp.onScreenOpened(true);
        assertTrue(lamp.isLampOn(), "Re-entering the screen must always reset to default Lamp-ON");
        assertEquals(0.0f, lamp.fluorescenceStrength(), 1e-6f);

        // Spectral UV-phosphorescent palette synthesizer guarantees vivid high-chroma neon + white-hot core
        for (int rawRoleRgb : new int[]{0x000000, 0x222222, 0x2E7D5B, 0xA62B38, 0x2F5E8E, 0xD4A024, 0x8A3AB9}) {
            DecoArt.FluorescentPalette pal = DecoArt.synthesizeFluorescentSpectrum(rawRoleRgb, 0xFF00FFA6);
            int nr = (pal.neonRgb() >>> 16) & 0xFF;
            int ng = (pal.neonRgb() >>> 8) & 0xFF;
            int nb = pal.neonRgb() & 0xFF;
            int maxC = Math.max(nr, Math.max(ng, nb));
            int minC = Math.min(nr, Math.min(ng, nb));
            assertEquals(255, maxC, "Primary fluorescent emission must reach full peak channel brightness");
            assertTrue((maxC - minC) / 255.0f >= 0.80f, "Primary fluorescent emission must maintain high neon saturation");

            int cr = (pal.coreRgb() >>> 16) & 0xFF;
            int cg = (pal.coreRgb() >>> 8) & 0xFF;
            int cb = pal.coreRgb() & 0xFF;
            assertTrue(cr + cg + cb > nr + ng + nb, "Overdriven phosphor core must be brighter than outer neon corona");
        }

        // 2. 3D hinged weathered-metal clipboard clamp jaw kinematics: Open [0, 0.36) -> Dwell [0.36, 0.48) -> Close [0.48, 1.0]
        assertEquals(0.0f, ArchiveHardware3D.computeClipboardJawAngleDeg(0.0f), 1e-4f);
        assertEquals(0.0f, ArchiveHardware3D.computeClipboardJawAngleDeg(1.0f), 1e-4f);
        float midOpen = ArchiveHardware3D.computeClipboardJawAngleDeg(0.18f);
        float peakJaw = ArchiveHardware3D.computeClipboardJawAngleDeg(0.36f);
        float swapDwell = ArchiveHardware3D.computeClipboardJawAngleDeg(AppleRoleArchiveScreen.ROLE_SWITCH_SWAP_POINT);
        float midClose = ArchiveHardware3D.computeClipboardJawAngleDeg(0.72f);
        assertTrue(midOpen > 4.0f && midOpen < peakJaw, "Stage 1 must physically open the jaw upward first");
        assertEquals(25.0f, peakJaw, 1e-3f, "Peak open jaw angle must reach 25.0 deg for clear orthographic lift");
        assertTrue(swapDwell >= 23.8f && swapDwell <= 25.0f, "Jaw must stay open while role text swaps at t=0.42");
        assertTrue(midClose > 0.0f && midClose < swapDwell, "Stage 3 must close the jaw back down onto the new role text");

        // 3. C2: Inverse-pose transformation of lamp position & beam direction on tilted tickets
        Matrix4f tiltedPose = new Matrix4f()
                .translate(210.0f, 120.0f, 0.0f)
                .rotateZ((float) Math.toRadians(30.0f))
                .translate(-210.0f, -120.0f, 0.0f);
        float[] localLight = ArchiveItemModel3D.transformLampToLocal(
                tiltedPose, 46.0f, 28.0f, 105.0f, 0.8660254f, 0.5f);
        // Rotating a +30 deg beam (cos30, sin30) into a +30 deg local frame must yield (+1, 0) along local +X!
        assertEquals(1.0f, localLight[3], 1e-3f);
        assertEquals(0.0f, localLight[4], 1e-3f);
        assertNotEquals(46.0f - tiltedPose.m30(), localLight[0],
                "Inverse rotation must be applied to LampLight rather than naive translation subtraction");

        // 4. Procedural 3D item texel PBR material classifier
        assertEquals(ArchiveItemModel3D.MAT_BRASS,
                ArchiveItemModel3D.classifyTexelMaterial("key", 214, 172, 78, 255));
        assertEquals(ArchiveItemModel3D.MAT_BRASS,
                ArchiveItemModel3D.classifyTexelMaterial("clock", 220, 178, 82, 255));
        assertEquals(ArchiveItemModel3D.MAT_STEEL,
                ArchiveItemModel3D.classifyTexelMaterial("revolver", 118, 126, 138, 255));
        assertEquals(ArchiveItemModel3D.MAT_WOOD,
                ArchiveItemModel3D.classifyTexelMaterial("revolver", 122, 70, 38, 255));
        assertEquals(ArchiveItemModel3D.MAT_GLASS,
                ArchiveItemModel3D.classifyTexelMaterial("glass_bottle", 178, 212, 224, 210));
        assertEquals(ArchiveItemModel3D.MAT_WOOD,
                ArchiveItemModel3D.classifyTexelMaterial("glass_bottle", 156, 108, 62, 255));

        // 5. Organic conductor-collected ticket pile stagger & fan angles
        boolean hasLeftShift = false;
        boolean hasRightShift = false;
        boolean hasCcwTilt = false;
        boolean hasCwTilt = false;
        for (int s = 0; s < 16; s++) {
            float dx = AppleRoleArchiveScreen.conductorTicketOffsetPx(s, 4.2f);
            float ang = AppleRoleArchiveScreen.conductorTicketAngleDeg(s);
            assertTrue(Math.abs(dx) <= 4.21f);
            assertTrue(Math.abs(ang) <= 5.21f);
            if (dx < -1.0f) hasLeftShift = true;
            if (dx > 1.0f) hasRightShift = true;
            if (ang < -1.5f) hasCcwTilt = true;
            if (ang > 1.5f) hasCwTilt = true;
        }
        assertTrue(hasLeftShift && hasRightShift && hasCcwTilt && hasCwTilt);
    }

    @Test
    void pureTextFadeRoleSwitchCurveHasZeroPaperUnfoldAndSwapsCleanlyDuringClampOpenDwell() {
        assertEquals(340L, AppleRoleArchiveScreen.ROLE_SWITCH_MS);
        assertEquals(0.42f, AppleRoleArchiveScreen.ROLE_SWITCH_SWAP_POINT, 1e-4f);

        // Outgoing role fades monotonically from 1.0 -> 0.0 over [0, 0.42)
        assertTrue(AppleRoleArchiveScreen.isShowingOutgoingRoleDuringFade(0.0f, true));
        assertTrue(AppleRoleArchiveScreen.isShowingOutgoingRoleDuringFade(0.41f, true));
        assertFalse(AppleRoleArchiveScreen.isShowingOutgoingRoleDuringFade(0.42f, true));
        assertFalse(AppleRoleArchiveScreen.isShowingOutgoingRoleDuringFade(0.10f, false));

        assertEquals(1.0f, AppleRoleArchiveScreen.computeRoleTextFadeAlpha(0.0f, true), 1e-4f);
        float aOutMid = AppleRoleArchiveScreen.computeRoleTextFadeAlpha(0.21f, true);
        assertTrue(aOutMid > 0.15f && aOutMid < 0.85f);
        assertEquals(0.0f, AppleRoleArchiveScreen.computeRoleTextFadeAlpha(0.42f, true), 1e-4f);

        // Incoming role fades monotonically from 0.0 -> 1.0 over [0.42, 1.0]
        float aInMid = AppleRoleArchiveScreen.computeRoleTextFadeAlpha(0.71f, true);
        assertTrue(aInMid > 0.50f && aInMid < 0.98f);
        assertEquals(1.0f, AppleRoleArchiveScreen.computeRoleTextFadeAlpha(1.0f, true), 1e-4f);

        // First-time selection without outgoing snapshot fades in directly 0.0 -> 1.0
        assertEquals(0.0f, AppleRoleArchiveScreen.computeRoleTextFadeAlpha(0.0f, false), 1e-4f);
        assertEquals(1.0f, AppleRoleArchiveScreen.computeRoleTextFadeAlpha(1.0f, false), 1e-4f);
    }

    @Test
    void unifiedContinuousScrollSpyBookmarkConvergenceAndRevealContinuityAreSound() {
        // B4: Anti-accidental-trigger left-edge peek debounce raised to 160ms
        assertEquals(160L, AppleRoleArchiveScreen.EDGE_PEEK_DEBOUNCE_MS);

        // B3: Long-distance damped scroll (0 -> 840 @ rate 16.5) is NOT converged at 380ms, preventing premature unlock
        float scroll = 0.0f;
        float target = 840.0f;
        float dt = 1.0f / 60.0f;
        for (int f = 0; f < 23; f++) { // ~383ms
            scroll = DecoArt.approach(scroll, target, dt, 16.5f);
        }
        assertFalse(AppleRoleArchiveScreen.hasAnchorJumpConverged(scroll, target),
                "Scroll-Spy lock must stay engaged while damped scroll is still converging (" + scroll + " vs " + target + ")");
        for (int f = 0; f < 40; f++) {
            scroll = DecoArt.approach(scroll, target, dt, 16.5f);
        }
        assertTrue(AppleRoleArchiveScreen.hasAnchorJumpConverged(scroll, target),
                "Scroll-Spy lock must release cleanly once scroll converges within threshold");

        // B2: Ctx.reveal continuity across negative vp.scroll and settle boundary (zero pop at 260ms)
        RoleArchiveTabs.Viewport lowerSectionVp = new RoleArchiveTabs.Viewport(260, 42, 200, 180, -480.0f);
        float prevR = 0.0f;
        for (int ms = 0; ms <= 320; ms += 10) {
            RoleArchiveTabs.Ctx ctx = new RoleArchiveTabs.Ctx(
                    null, null, null, lowerSectionVp, -1000, -1000, 1.0f, ms, false, false);
            float r = ctx.reveal(20);
            assertTrue(r >= prevR - 1e-5f, "Section reveal must increase monotonically");
            assertTrue(r - prevR < 0.22f, "Section reveal must never jump discontinuously at ms=" + ms + " (delta=" + (r - prevR) + ")");
            prevR = r;
        }
        assertEquals(1.0f, prevR, 1e-4f);

        int[] anchors = {0, 165, 310, 490, 680, 840};
        int viewportH = 220;
        float maxScroll = 670.0f;

        assertEquals(0, AppleRoleArchiveScreen.resolveScrollSpySection(0.0f, maxScroll, viewportH, anchors, 6));
        assertEquals(1, AppleRoleArchiveScreen.resolveScrollSpySection(120.0f, maxScroll, viewportH, anchors, 6));
        assertEquals(2, AppleRoleArchiveScreen.resolveScrollSpySection(260.0f, maxScroll, viewportH, anchors, 6));
        assertEquals(3, AppleRoleArchiveScreen.resolveScrollSpySection(440.0f, maxScroll, viewportH, anchors, 6));
        assertEquals(4, AppleRoleArchiveScreen.resolveScrollSpySection(625.0f, maxScroll, viewportH, anchors, 6));
        assertEquals(5, AppleRoleArchiveScreen.resolveScrollSpySection(maxScroll, maxScroll, viewportH, anchors, 6),
                "Scrolling to the bottom of the continuous dossier must highlight the final right-edge bookmark");
    }

    @Test
    void subtleCurvedLampTrackingScatteredBeamDustLightGateAndShaderContractsAreSound() throws Exception {
        int sw = 640;
        int sh = 360;
        var aimTopRight = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 590.0f, 55.0f, sw, sh);
        var aimExtremeTR = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 640.0f, 0.0f, sw, sh);
        var aimBottomLeft = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 95.0f, 330.0f, sw, sh);
        var aimExtremeBL = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 0.0f, 360.0f, sw, sh);
        var aimCenter = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 346.0f, 180.0f, sw, sh);
        var aimSmallShift = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 395.0f, 160.0f, sw, sh);
        var aimNearLamp = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 30.0f, 30.0f, sw, sh);
        var aimBehind = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, -80.0f, -80.0f, sw, sh);

        for (var v : List.of(aimTopRight, aimExtremeTR, aimBottomLeft, aimExtremeBL, aimCenter, aimSmallShift, aimNearLamp, aimBehind)) {
            assertEquals(1.0f, v.length(), 1e-4f);
            float az = (float) Math.atan2(v.y, v.x);
            assertTrue(az >= ArchiveLamp.MIN_AZIMUTH_RAD - 1e-3f && az <= ArchiveLamp.MAX_AZIMUTH_RAD + 1e-3f);
            assertTrue(v.z >= ArchiveLamp.MIN_ELEV_Z - 1e-3f && v.z <= ArchiveLamp.MAX_ELEV_Z + 1e-3f);
        }
        assertTrue(aimTopRight.x > aimBottomLeft.x && aimTopRight.y < aimBottomLeft.y);

        double azSpanDeg = Math.toDegrees(Math.atan2(aimExtremeBL.y, aimExtremeBL.x)
                - Math.atan2(aimExtremeTR.y, aimExtremeTR.x));
        assertTrue(azSpanDeg >= 10.0 && azSpanDeg <= 16.5);

        double smallShiftDeg = Math.abs(Math.toDegrees(Math.atan2(aimSmallShift.y, aimSmallShift.x)
                - Math.atan2(aimCenter.y, aimCenter.x)));
        assertTrue(smallShiftDeg < 1.5);

        double nearLampDriftDeg = Math.abs(Math.toDegrees(Math.atan2(aimNearLamp.y, aimNearLamp.x)
                - ArchiveLamp.REST_AZIMUTH_RAD));
        assertTrue(nearLampDriftDeg < 2.0);

        var axis = new ArchiveLamp.CurvedHeadAxis(0.0f);
        float dt = 1.0f / 60.0f;
        float prev = 0.0f;
        float posAt015 = 0.0f;
        float posAt050 = 0.0f;
        float velAt010 = 0.0f;
        float velAt060 = 0.0f;
        float velAt150 = 0.0f;
        float maxPos = 0.0f;
        for (int frame = 1; frame <= 150; frame++) {
            float p = axis.step(1.0f, dt);
            assertTrue(p >= prev - 1e-5f);
            prev = p;
            maxPos = Math.max(maxPos, p);
            if (frame == 6) velAt010 = axis.vel;
            if (frame == 9) posAt015 = p;
            if (frame == 30) posAt050 = p;
            if (frame == 36) velAt060 = axis.vel;
            if (frame == 90) velAt150 = axis.vel;
        }
        assertTrue(posAt015 < 0.05f);
        assertTrue(posAt050 < 0.35f);
        assertTrue(velAt060 > velAt010 * 2.0f && velAt060 > velAt150);
        assertTrue(maxPos <= 1.0005f && prev > 0.94f);

        var centerAim = ArchiveLamp.solveTargetBeamDir(26.0f, 18.0f, 380.0f, 195.0f, sw, sh);
        int gx = 24;
        int gy = 14;
        int litCells = 0;
        int totalCells = gx * gy;
        float maxBeam = 0.0f;
        for (int iy = 0; iy < gy; iy++) {
            float py = (iy + 0.5f) / gy * sh;
            for (int ix = 0; ix < gx; ix++) {
                float px = (ix + 0.5f) / gx * sw;
                float b = ArchiveLamp.evalBeamField(px, py, 46.0f, 28.0f, centerAim.x, centerAim.y, sw, sh);
                maxBeam = Math.max(maxBeam, b);
                if (b >= 0.185f) {
                    litCells++;
                }
            }
        }
        float coverage = litCells / (float) totalCells;
        assertTrue(maxBeam <= 0.87f);
        assertTrue(coverage >= 0.62f && coverage <= 0.82f);

        assertEquals(0.0f, ArchiveLamp.computeDustLightGate(0.0f), 1e-6f);
        assertEquals(0.0f, ArchiveLamp.computeDustLightGate(0.078f), 1e-6f);
        float gLow = ArchiveLamp.computeDustLightGate(0.18f);
        float gMid = ArchiveLamp.computeDustLightGate(0.50f);
        float gHigh = ArchiveLamp.computeDustLightGate(0.86f);
        assertTrue(gLow > 0.0f && gMid > gLow && gHigh > gMid);

        try (var shaderIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_material.fsh");
             var itemShaderIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_item.fsh");
             var lampVshIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_lamp.vsh");
             var lampFshIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_lamp.fsh")) {
            assertNotNull(shaderIn);
            assertNotNull(itemShaderIn);
            assertNotNull(lampVshIn);
            assertNotNull(lampFshIn);
            String fsh = new String(shaderIn.readAllBytes(), StandardCharsets.UTF_8);
            String itemFsh = new String(itemShaderIn.readAllBytes(), StandardCharsets.UTF_8);
            String lampVsh = new String(lampVshIn.readAllBytes(), StandardCharsets.UTF_8);
            String lampFsh = new String(lampFshIn.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(fsh.contains("uniform vec4 BeamDir;"));
            assertTrue(fsh.contains("uniform vec4 NightWindow;"),
                    "Material shader must declare NightWindow uniform for moving train-window moonlight");
            assertTrue(fsh.contains("evalTrainWindowMoonlight"),
                    "Material shader must project Pullman carriage window panes & mullions across the dossier when lamp is OFF");
            assertTrue(fsh.contains("float softStroke("));
            assertTrue(fsh.contains("taperedSegmentStroke"));
            assertTrue(fsh.contains("dossierTripleFrameBaseSdf"),
                    "Dossier border must share exact analytical SDF with non-rectangular shaped clip mask");
            assertTrue(fsh.contains("Shape == 30"),
                    "Shape 30 (DOSSIER_FRAME_CLIP_MASK) must clip scrolled content at decorative corners & alcoves");
            assertFalse(fsh.contains("midMask"));
            assertTrue(fsh.contains("size.x * 0.78"), "Ticket perforation stub must sit at 78% width to prevent 2-char role truncation");
            assertFalse(fsh.contains("vec2(size.x * 0.17, size.y * 0.24)"),
                    "holeMode==2 punch hole must never punch through the left 3D item frame");
            assertTrue(fsh.contains("cone * spotFalloff * 0.48 + diffusePool * 0.40"));
            assertTrue(fsh.contains("nocturnalOffAmb"),
                    "Material shader must plunge desk, dossier, and tickets into deep nocturnal carriage shadow when lamp is OFF");
            assertTrue(itemFsh.contains("cone * spotFalloff * 0.48 + diffusePool * 0.40"));
            assertTrue(itemFsh.contains("uniform vec4 FluoGlow;"),
                    "3D item relief shader must support Lamp-OFF fluorescent rim & backlight emission on roster artifacts");
            assertTrue(lampFsh.contains("coldGlass"),
                    "3D lamp fragment shader must extinguish tungsten bulb into cold smoked glass when lamp is OFF");
            assertTrue(lampVsh.contains("rotMat") && lampVsh.contains("vLocalPos") && lampVsh.contains("vLocalNormal"),
                    "3D hardware vertex shader must extract orthonormal rotMat and pass mesh-local vLocalPos/vLocalNormal so rust moves rigidly with clamp rotation");
            assertTrue(lampFsh.contains("weatheredClamp") && lampFsh.contains("rustPatch") && lampFsh.contains("vLocalPos"),
                    "3D hardware fragment shader must anchor weathered metal & partial-edge rust strictly to mesh-local vLocalPos");
            assertFalse(lampFsh.contains("vec2 mp = vWorldPos.xy"),
                    "Clamp rust must never be evaluated in screen-locked vWorldPos.xy");
        }

        // Clamp rust distribution contract: zero across interior/center, localized strictly to partial outer edges
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(0.0f, 0.06f, 0.0f, 0.0f), 1e-6f,
                "Center of clamp apron must have zero red rust");
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(-0.25f, 0.05f, 0.0f, 0.0f), 1e-6f,
                "Interior stamped channel & washer area must have zero red rust");
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(0.0f, -0.35f, 0.0f, 0.0f), 1e-6f,
                "Center fan rib face must remain clean brushed metal");
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(0.0f, 0.25f, 0.0f, 0.8f), 1e-6f,
                "Middle of bottom jaw lip must remain rust-free so only partial edge segments show rust traces");
        assertTrue(ArchiveHardware3D.evalClampEdgeRustZone(0.468f, 0.18f, 0.707f, 0.0f) > 0.65f,
                "Outer-right shoulder 45-deg bevel rim must carry localized edge rust affinity");
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(0.455f, 0.18f, 0.0f, 0.0f), 1e-6f,
                "Flat front face of right shoulder end-cap (slope=0) must remain rust-free so it never forms a red block");
        assertTrue(ArchiveHardware3D.evalClampEdgeRustZone(-0.275f, 0.252f, 0.0f, 0.8f) > 0.55f,
                "Asymmetric lower-left biting lip edge spot must carry subtle edge rust affinity");
        assertTrue(ArchiveHardware3D.evalClampEdgeRustZone(0.176f, -0.225f, 0.72f, 0.0f) > 0.50f,
                "Sloped outer bevel of upper-right fan rib tip must carry subtle edge rust affinity");
        assertEquals(0.0f, ArchiveHardware3D.evalClampEdgeRustZone(0.176f, -0.225f, 0.0f, 0.0f), 1e-6f,
                "Flat front face of upper-right fan rib (slope=0) must remain rust-free");
    }

    @Test
    void inMatchOpensDirectlyInRightDetailStageWhileOutOfMatchStaysInLeftFilterStage() {
        assertTrue(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, true, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, false, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(true, false, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, false));

        List<Object> entries = List.of("alpha", "beta");
        assertEquals("beta", AppleRoleArchiveScreen.findMatchingEntry(entries, "beta"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(entries, "gamma"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(null, "alpha"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(entries, null));
    }

    @Test
    void spectatorTargetResolutionPrioritizesPossessedPlayerThenCrosshairAndGuardsEligibility() {
        assertTrue(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, false, false));
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(false, true, false, false));
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, false, false, false));
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, true, false));
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, false, true));

        assertFalse(RoleArchiveSpectatorTarget.isEligibleRequest(null, null));
        assertFalse(RoleArchiveSpectatorTarget.isEligibleRequest(
                new RoleIntroScreenRegistry.Request(null, null, null, null, false), null));
        assertNull(RoleArchiveSpectatorTarget.resolve(null));

        String self = "self";
        String possessed = "possessed";
        String lookedAt = "lookedAt";
        String crosshair = "crosshair";
        String roleless = "roleless";
        String nonPlayer = "bat";
        java.util.Map<String, String> roles = java.util.Map.of(
                self, "self_role",
                possessed, "possessed_role",
                lookedAt, "looked_at_role",
                crosshair, "crosshair_role"
        );

        assertEquals("possessed_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, possessed, lookedAt, crosshair, roles::get));
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, nonPlayer, lookedAt, crosshair, roles::get));
        assertEquals("looked_at_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, lookedAt, crosshair, roles::get));
        assertEquals("crosshair_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, roleless, crosshair, roles::get));
        assertEquals("crosshair_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, null, null, crosshair, roles::get));
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, self, self, roles::get));
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, null, null, roles::get));
    }

    @Test
    void nocturnalTrainWindowMoonlightShiftsAngleCastsCrispMullionShadowsAndPreservesLampOnInvariance() {
        // 1. Strict Lamp-ON invariance: zero darkness, zero fluorescence, zero moonlight override, original paper ink tokens
        ArchiveMaterial.updateLampState(82.0f, 44.0f, 1.06f, 1.0f, 0.84f, 0.54f, 12.0f, 61.0f, 0.0f, 0.0f);
        assertEquals(0.0f, ArchiveMaterial.lampDarkness(), 1e-6f);
        assertEquals(0.0f, ArchiveMaterial.fluorescenceStrength(), 1e-6f);
        assertEquals(0.0f, ArchiveMaterial.evalMoonlightScreen(420.0f, 180.0f), 1e-6f);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f}, ArchiveMaterial.evalMoonlightFullScreen(420.0f, 180.0f), 1e-6f);
        assertEquals(DecoArt.PAPER_INK_TITLE, DecoArt.paperInkTitle());
        assertEquals(DecoArt.PAPER_INK_BODY, DecoArt.paperInkBody());
        assertEquals(DecoArt.PAPER_RULE, DecoArt.paperRuleCol());

        int sw = 640;
        int sh = 360;
        float pitch = ArchiveLamp.computeTrainLampPitch(sw, sh);
        float[] staticState = ArchiveLamp.computeTrainMoonlightState(9.5f, sw, sh, true);
        assertEquals(ArchiveLamp.STATIC_LIGHTWEIGHT_PHASE, staticState[0], 1e-5f);
        assertEquals(0.0f, staticState[1], 1e-6f);
        assertEquals(pitch, staticState[2], 1e-5f);

        // 2. Unidirectional right-to-left motion (NEVER oscillates left-and-right), full exit off left, fresh entry from right
        float prevCentroidX = Float.POSITIVE_INFINITY;
        float firstCentroidX = -1.0f;
        float lastCentroidX = -1.0f;
        int visibleSamples = 0;
        for (int step = 12; step <= 88; step++) {
            float phase = step / 100.0f;
            float weightedX = 0.0f;
            float weightSum = 0.0f;
            for (int x = 0; x < sw; x += 2) {
                float pane = ArchiveLamp.evalTrainWindowMoonlight(x + 0.5f, 200.0f, sw, sh, phase, 0.0f, pitch);
                if (pane > 0.05f) {
                    weightedX += (x + 0.5f) * pane;
                    weightSum += pane;
                }
            }
            if (weightSum > 0.25f) {
                float cx = weightedX / weightSum;
                if (firstCentroidX < 0.0f) firstCentroidX = cx;
                lastCentroidX = cx;
                assertTrue(cx < prevCentroidX - 0.5f,
                        "Projected train window must move strictly right-to-left without reversing at phase=" + phase
                                + " (prev=" + prevCentroidX + ", cur=" + cx + ")");
                prevCentroidX = cx;
                visibleSamples++;
            }
        }
        assertTrue(visibleSamples >= 60, "Window reflection must sweep smoothly across the viewport");
        assertTrue(firstCentroidX > sw * 0.80f, "Incoming window reflection must enter from the far right edge, got " + firstCentroidX);
        assertTrue(lastCentroidX < sw * 0.20f, "Outgoing window reflection must sweep all the way to the far left edge, got " + lastCentroidX);

        // At handoff midpoint (phase = 0.0), outgoing window has completely exited left before incoming window enters right
        float maxDirectAtHandoffMid = 0.0f;
        for (int y = 0; y < sh; y += 6) {
            for (int x = 0; x < sw; x += 4) {
                maxDirectAtHandoffMid = Math.max(maxDirectAtHandoffMid,
                        ArchiveLamp.evalTrainWindowMoonlight(x + 0.5f, y + 0.5f, sw, sh, 0.0f, 0.0f, pitch));
            }
        }
        assertEquals(0.0f, maxDirectAtHandoffMid, 1e-4f,
                "Outgoing window frame must completely clear the left screen border before the new window enters on the right");

        // 3. Strict <= 1 window reflection invariant across 4:3, 16:9 (compact & desktop), and 21:9 ultrawide viewports
        for (int[] vp : new int[][]{{480, 270}, {640, 360}, {800, 600}, {860, 360}}) {
            int vw = vp[0];
            int vh = vp[1];
            float vpPitch = ArchiveLamp.computeTrainLampPitch(vw, vh);
            float maxInternalMullionGapPx = vh * 0.14f; // Single window's internal central mullion is ~0.04*vh wide
            for (int step = 0; step < 200; step++) {
                float t = step * 0.047f;
                float[] st = ArchiveLamp.computeTrainMoonlightState(t, vw, vh, false);
                for (float nyProbe : new float[]{0.15f, 0.52f, 0.84f}) {
                    float py = nyProbe * vh;
                    int windowClusters = 0;
                    float lastLitX = -9999.0f;
                    for (int x = 0; x < vw; x += 2) {
                        float pane = ArchiveLamp.evalTrainWindowMoonlight(x + 0.5f, py, vw, vh, st[0], st[1], st[2]);
                        if (pane > 0.02f) {
                            if (x - lastLitX > maxInternalMullionGapPx) {
                                windowClusters++;
                            }
                            lastLitX = x;
                        }
                    }
                    assertTrue(windowClusters <= 1,
                            "At most 1 window reflection may appear in frame at " + vw + "x" + vh
                                    + " (t=" + t + ", phase=" + st[0] + ", pitch=" + vpPitch + "), got " + windowClusters);
                }
            }
        }

        // 4. 3D visual intuition: perspective keystone widening, radial slant rotation (right -> upright -> left), jamb foreshortening & mullion contrast
        float midY = 210.0f; // ny = 0.583, clear of upper transom bar
        float mullionCenterX = sw * 0.5f + ArchiveLamp.WALL_PIVOT_AX * sh;
        float onMullion = ArchiveLamp.evalTrainWindowMoonlight(mullionCenterX, midY, sw, sh, 0.50f, 0.0f, pitch);
        float leftPane = ArchiveLamp.evalTrainWindowMoonlight(mullionCenterX - 32.0f, midY, sw, sh, 0.50f, 0.0f, pitch);
        float rightPane = ArchiveLamp.evalTrainWindowMoonlight(mullionCenterX + 32.0f, midY, sw, sh, 0.50f, 0.0f, pitch);
        assertTrue(onMullion < 0.12f && leftPane > 0.85f && rightPane > 0.85f,
                "Single carriage window central mullion must cast a crisp dark bar between bright left & right panes");

        float topSpanCenter = measureWindowSpanPx(sw, sh, 84.0f, 0.50f, pitch);
        float botSpanCenter = measureWindowSpanPx(sw, sh, 274.0f, 0.50f, pitch);
        assertTrue(botSpanCenter > topSpanCenter * 1.22f,
                "3D perspective keystone projection must widen window toward bottom of desk (" + topSpanCenter + " -> " + botSpanCenter + ")");

        float topCxRight = measureWindowCentroidX(sw, sh, 84.0f, 0.32f, pitch);
        float botCxRight = measureWindowCentroidX(sw, sh, 274.0f, 0.32f, pitch);
        float topCxMid = measureWindowCentroidX(sw, sh, 84.0f, 0.50f, pitch);
        float botCxMid = measureWindowCentroidX(sw, sh, 274.0f, 0.50f, pitch);
        float topCxLeft = measureWindowCentroidX(sw, sh, 84.0f, 0.68f, pitch);
        float botCxLeft = measureWindowCentroidX(sw, sh, 274.0f, 0.68f, pitch);
        assertTrue(botCxRight - topCxRight > 36.0f,
                "When light enters on the right, 3D ray geometry must slant window bottom further right than top");
        assertTrue(Math.abs(botCxMid - topCxMid) < 2.5f,
                "At closest center pass, 3D projected window must stand upright");
        assertTrue(botCxLeft - topCxLeft < -36.0f,
                "When light sweeps to the left, 3D ray geometry must slant window bottom further left than top");

        float rightShear = ArchiveLamp.evalTrainWindowMoonlightFull(botCxRight, 210.0f, sw, sh, 0.32f, 0.0f, pitch)[2];
        float leftShear = ArchiveLamp.evalTrainWindowMoonlightFull(botCxLeft, 210.0f, sw, sh, 0.68f, 0.0f, pitch)[2];
        assertTrue(rightShear > 0.25f && leftShear < -0.25f,
                "Dominant 3D light direction shear must pivot smoothly from right (+X) to left (-X)");

        float spanGrazing = measureUnclippedWindowSpanPx(sw, sh, 210.0f, 0.16f, pitch);
        float spanPerp = measureUnclippedWindowSpanPx(sw, sh, 210.0f, 0.50f, pitch);
        assertTrue(spanGrazing > 20.0f && spanGrazing < spanPerp * 0.88f,
                "3D thick carriage-wall window reveal must foreshorten aperture width at oblique grazing angles ("
                        + spanGrazing + " vs " + spanPerp + ")");

        // 5. Complete C1-seamless light handoff across cycle wrap boundary (outgoing left afterglow <-> incoming right pre-glow)
        float[] stateBeforeWrap = ArchiveLamp.computeTrainMoonlightState(ArchiveLamp.TRAIN_LIGHT_PERIOD_SEC - 1e-4f, sw, sh, false);
        float[] stateAfterWrap = ArchiveLamp.computeTrainMoonlightState(ArchiveLamp.TRAIN_LIGHT_PERIOD_SEC + 1e-4f, sw, sh, false);
        for (int x = 16; x < sw; x += 32) {
            float[] before = ArchiveLamp.evalTrainWindowMoonlightFull(x, 180.0f, sw, sh, stateBeforeWrap[0], stateBeforeWrap[1], stateBeforeWrap[2]);
            float[] after = ArchiveLamp.evalTrainWindowMoonlightFull(x, 180.0f, sw, sh, stateAfterWrap[0], stateAfterWrap[1], stateAfterWrap[2]);
            assertEquals(before[0], after[0], 1e-3f, "Zero direct-pane seam jump allowed at period wrap");
            assertEquals(before[1], after[1], 1e-3f, "Zero handoff-scatter seam jump allowed at period wrap");
        }

        float leftGlowPre = ArchiveLamp.evalTrainWindowMoonlightFull(24.0f, 130.0f, sw, sh, 0.96f, 0.0f, pitch)[1];
        float rightGlowPre = ArchiveLamp.evalTrainWindowMoonlightFull(sw - 24.0f, 130.0f, sw, sh, 0.96f, 0.0f, pitch)[1];
        float leftGlowMid = ArchiveLamp.evalTrainWindowMoonlightFull(24.0f, 130.0f, sw, sh, 0.00f, 0.0f, pitch)[1];
        float centerGlowMid = ArchiveLamp.evalTrainWindowMoonlightFull(sw * 0.5f, 130.0f, sw, sh, 0.00f, 0.0f, pitch)[1];
        float rightGlowMid = ArchiveLamp.evalTrainWindowMoonlightFull(sw - 24.0f, 130.0f, sw, sh, 0.00f, 0.0f, pitch)[1];
        float leftGlowPost = ArchiveLamp.evalTrainWindowMoonlightFull(24.0f, 130.0f, sw, sh, 0.04f, 0.0f, pitch)[1];
        float rightGlowPost = ArchiveLamp.evalTrainWindowMoonlightFull(sw - 24.0f, 130.0f, sw, sh, 0.04f, 0.0f, pitch)[1];

        assertTrue(leftGlowPre > rightGlowPre && rightGlowPre > 0.10f,
                "As outgoing light leaves left edge, incoming pre-glow must already begin rising on right edge");
        assertTrue(leftGlowMid > 0.18f && rightGlowMid > 0.18f && centerGlowMid < Math.min(leftGlowMid, rightGlowMid),
                "At handoff crossover, outgoing left afterglow and incoming right pre-glow must relay simultaneously across the compartment");
        assertTrue(rightGlowPost > leftGlowPost && leftGlowPost > 0.08f,
                "After handoff crossover, incoming right light must take over smoothly while left afterglow subsides");

        // 6. Faction background watermark eye pixel coordinates cover all 5 factions symmetrically in 14x17 space
        for (int roleType : new int[]{0, 1, 2, 3, 4, 5}) {
            DecoArt.FactionEyeLayout eyes = DecoArt.resolveFactionEyes(roleType);
            assertTrue(eyes.leftCx() > 3.5f && eyes.leftCx() < 6.5f);
            assertTrue(eyes.rightCx() > 7.5f && eyes.rightCx() < 10.5f);
            assertEquals(14.0f, eyes.leftCx() + eyes.rightCx(), 1e-3f,
                    "Left and right faction icon eyes must sit symmetrically across the 14px emblem centerline");
            assertTrue(eyes.leftCy() >= 6.5f && eyes.leftCy() <= 8.5f);
            assertTrue(eyes.eyePixelsXyw().length >= 18 && eyes.eyePixelsXyw().length % 3 == 0);
        }
    }

    private static float measureWindowSpanPx(int sw, int sh, float y, float phase, float pitch) {
        return measureRangeWindowSpanPx(0, sw, sw, sh, y, phase, pitch);
    }

    private static float measureUnclippedWindowSpanPx(int sw, int sh, float y, float phase, float pitch) {
        return measureRangeWindowSpanPx(0, sw * 2, sw, sh, y, phase, pitch);
    }

    private static float measureRangeWindowSpanPx(int minScanX, int maxScanX, int sw, int sh, float y, float phase, float pitch) {
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        for (int x = minScanX; x < maxScanX; x++) {
            if (ArchiveLamp.evalTrainWindowMoonlight(x + 0.5f, y, sw, sh, phase, 0.0f, pitch) > 0.18f) {
                minX = Math.min(minX, x + 0.5f);
                maxX = Math.max(maxX, x + 0.5f);
            }
        }
        return maxX > minX ? (maxX - minX) : 0.0f;
    }

    private static float measureWindowCentroidX(int sw, int sh, float y, float phase, float pitch) {
        float sumX = 0.0f;
        float sumW = 0.0f;
        for (int x = 0; x < sw; x++) {
            float w = ArchiveLamp.evalTrainWindowMoonlight(x + 0.5f, y, sw, sh, phase, 0.0f, pitch);
            if (w > 0.05f) {
                sumX += (x + 0.5f) * w;
                sumW += w;
            }
        }
        assertTrue(sumW > 0.5f, "Expected visible window light on scanline y=" + y + " at phase=" + phase);
        return sumX / sumW;
    }

    @Test
    void initialModeRespectsPreferCurrentModeAndTargetInspection() {
        SRERole ownRole = new NormalRole(ResourceLocation.fromNamespaceAndPath("test", "singer"),
                0xFFFFFF, true, false, MoodType.REAL, 200, false);
        SRERole otherRole = new NormalRole(ResourceLocation.fromNamespaceAndPath("test", "killer"),
                0xFF0000, false, true, MoodType.FAKE, 200, true);

        // openForPlayer(mc, player) passes initialRole = ownRole AND preferCurrentMode = true
        assertFalse(AppleRoleArchiveScreen.isTargetingOtherExplicitEntry(ownRole, false, ownRole),
                "Opening player's own role via U-key must NOT be treated as an external target");
        assertTrue(AppleRoleArchiveScreen.isTargetingOtherExplicitEntry(otherRole, false, ownRole),
                "Opening another player's role must be treated as targeting an external entry");
        assertTrue(AppleRoleArchiveScreen.isTargetingOtherExplicitEntry(null, true, ownRole),
                "Opening an explicit modifier target must stay in ALL mode");

        assertEquals(RoleArchiveCatalog.FilterMode.CURRENT,
                AppleRoleArchiveScreen.resolveInitialFilterMode(true, true, false,
                        AppleRoleArchiveScreen.isTargetingOtherExplicitEntry(ownRole, false, ownRole)),
                "Opening own dossier via U-key in an active match must default to CURRENT mode");
        assertEquals(RoleArchiveCatalog.FilterMode.ALL,
                AppleRoleArchiveScreen.resolveInitialFilterMode(true, true, true, false),
                "Inspecting another player's role while spectating should stay in ALL mode");
        assertEquals(RoleArchiveCatalog.FilterMode.ALL,
                AppleRoleArchiveScreen.resolveInitialFilterMode(true, true, false,
                        AppleRoleArchiveScreen.isTargetingOtherExplicitEntry(otherRole, false, ownRole)),
                "Jumping to another player's role should stay in ALL mode");
        assertEquals(RoleArchiveCatalog.FilterMode.ALL,
                AppleRoleArchiveScreen.resolveInitialFilterMode(false, true, false, false),
                "Outside an active match should default to ALL mode");
        assertEquals(RoleArchiveCatalog.FilterMode.ALL,
                AppleRoleArchiveScreen.resolveInitialFilterMode(true, false, false, false),
                "Explicit preferCurrentMode=false should default to ALL mode");
    }

    @Test
    void personalLoadoutSnapshotFreezesOnDeathAndPreservesDroppedAndRestingItems() {
        // Alive participant captures snapshot; spectator, eliminated, resting, creative, or lobby must freeze/skip
        assertTrue(ClientPersonalLoadoutTracker.shouldSnapshotAlive(true, true, false, false, false, false));
        assertFalse(ClientPersonalLoadoutTracker.shouldSnapshotAlive(true, true, true, false, false, false));
        assertFalse(ClientPersonalLoadoutTracker.shouldSnapshotAlive(true, true, false, true, false, false));
        assertFalse(ClientPersonalLoadoutTracker.shouldSnapshotAlive(true, true, false, false, true, false));
        assertFalse(ClientPersonalLoadoutTracker.shouldSnapshotAlive(true, true, false, false, false, true));
        assertFalse(ClientPersonalLoadoutTracker.shouldSnapshotAlive(false, true, false, false, false, false));

        record FakeItem(String key, boolean fromDeath) {}
        // After death: key stays in inventory, revolver dropped, spyglass dropped
        List<FakeItem> afterDeath = ClientPersonalLoadoutTracker.mergeLoadoutEntries(
                List.of("starrailexpress:key|Room 3"),
                List.of("starrailexpress:key|Room 3", "starrailexpress:revolver|Revolver", "minecraft:spyglass|Spyglass"),
                s -> s,
                FakeItem::new);
        assertEquals(List.of(
                new FakeItem("starrailexpress:key|Room 3", false),
                new FakeItem("starrailexpress:revolver|Revolver", true),
                new FakeItem("minecraft:spyglass|Spyglass", true)
        ), afterDeath);

        // After entering /rest: live inventory cleared, full pre-death loadout survives from snapshot
        List<FakeItem> inRestArea = ClientPersonalLoadoutTracker.mergeLoadoutEntries(
                List.of(),
                List.of("starrailexpress:knife|Knife", "noellesroles:singer_music_disc|唱片 Pigstep"),
                s -> s,
                FakeItem::new);
        assertEquals(List.of(
                new FakeItem("starrailexpress:knife|Knife", true),
                new FakeItem("noellesroles:singer_music_disc|唱片 Pigstep", true)
        ), inRestArea);

        // Hidden modifier visibility respects death penalty
        assertFalse(RoleArchiveCatalog.canSeeHiddenSelfModifier(false, false));
        assertFalse(RoleArchiveCatalog.canSeeHiddenSelfModifier(true, true));
        assertTrue(RoleArchiveCatalog.canSeeHiddenSelfModifier(true, false));
    }
}
