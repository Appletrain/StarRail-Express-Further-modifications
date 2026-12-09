package com.habitrain.core.client.gui;

import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless unit tests for the Midnight Sleeper Conductor Confidential Dossier (3-column role archive) logic,
 * geometry/easing invariants, light-paper ink remapping, HUD faction emblem mapping, and upstream replacement contracts.
 */
class AppleRoleArchiveLogicTest {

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
    void threeColumnLayoutOrdersFiltersRosterDetailStrictlyLeftToRight() {
        AppleRoleArchiveScreen.ColumnsLayout compact = AppleRoleArchiveScreen.solveColumns(427, 248);
        assertTrue(compact.compact(), "427x248 should engage compact density tuning");
        assertTrue(compact.filterW() >= 96, "Left filter column must preserve readable category labels");
        assertTrue(compact.rosterW() >= 100, "Middle role list column must fit mini frames + role names");
        assertTrue(compact.detailW() >= 118, "Right detail column must retain primary reading width");
        assertEquals(compact.filterX() + compact.filterW() + compact.colGap(), compact.rosterX());
        assertEquals(compact.rosterX() + compact.rosterW() + compact.colGap(), compact.detailX());
        assertEquals(compact.stageX() + compact.stageW(), compact.detailX() + compact.detailW());
        assertEquals(compact, AppleRoleArchiveScreen.solveColumns(427, 248, 1.0f, 1.0f),
                "Fixed wide-canvas desk layout must never squeeze or mutate column widths during camera pan");
        assertEquals(compact.peekLipW(), (compact.filterX() + compact.filterW()) - Math.round(compact.detailStagePanX()),
                "Detail camera pan must leave peekLipW exposed on the left edge for Edge-Hover Camera Peek");
        assertTrue((compact.detailX() + compact.detailW() + compact.bookmarkOutW()) - compact.detailStagePanX() <= 427.5f,
                "Detail Focus viewport must frame [Roster + Unified Dossier + Right-Edge Bookmarks] without clipping");

        for (int[] res : new int[][]{{640, 360}, {960, 540}}) {
            int sw = res[0];
            int sh = res[1];
            AppleRoleArchiveScreen.ColumnsLayout desktop = AppleRoleArchiveScreen.solveColumns(sw, sh);
            assertFalse(desktop.compact(), sw + "x" + sh + " should use spacious desktop layout");
            assertTrue(desktop.filterX() < desktop.rosterX() && desktop.rosterX() < desktop.detailX());
            assertTrue(desktop.detailW() > desktop.rosterW() && desktop.rosterW() > desktop.filterW(),
                    "Desktop visual hierarchy must expand progressively from filters -> roster -> detail");
            assertEquals(desktop.stageX() + desktop.stageW(), desktop.detailX() + desktop.detailW());

            // Initial Filter Focus (cameraPanX = 0): full filter column + full ticket roster visible on screen
            assertTrue(desktop.rosterX() + desktop.rosterW() <= sw - 24,
                    "Initial Filter Focus (cameraPanX=0) must present both filter column and ticket roster in full");

            // Detail Focus (cameraPanX = detailStagePanX): left peek clasp exposed + right bookmarks inside screen
            assertEquals(desktop.peekLipW(),
                    Math.round((desktop.filterX() + desktop.filterW()) - desktop.detailStagePanX()),
                    "Detail Focus must keep the 3-stepped brass filter clasp hotzone exposed at screen left");
            assertTrue((desktop.detailX() + desktop.detailW() + desktop.bookmarkOutW()) - desktop.detailStagePanX() <= sw,
                    "Protruding right-edge stereoscopic bookmarks must fit inside the Detail Focus frame");

            // Item 3: Zero top-left overlap between 3D brass lamp turned base and ledger L-corner / ticket column
            float horizGap = desktop.stageX() - ArchiveLamp.baseOuterRightScreenX(sw, sh);
            float vertGap = desktop.panelY() - ArchiveLamp.baseOuterBottomScreenY(sw, sh);
            assertTrue(horizGap >= 20.0f,
                    "Horizontal walnut-desk clearance between 3D lamp base and ledger must be >= 20px, got " + horizGap);
            assertTrue(vertGap >= 18.0f,
                    "Vertical walnut-desk clearance between 3D lamp base and ledger top must be >= 18px, got " + vertGap);
        }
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

        int[] textWidths = {18, 18, 18, 36, 18, 36};
        int[] allocated = AppleRoleArchiveScreen.solveTabWidths(textWidths, 192, 12);
        assertEquals(6, allocated.length);
        for (int i = 0; i < textWidths.length; i++) {
            assertTrue(allocated[i] >= textWidths[i] + 6,
                    "Tab " + i + " width (" + allocated[i] + ") must fit full text (" + textWidths[i] + ") without ellipsis");
        }
    }

    @Test
    void dossierDesignTokensEliminateNeonCyanAndPreserveHighContrastPaperInk() {
        assertNotEquals(0xFF4BE3F5, DecoArt.CYAN, "Neon cyan token must be replaced by Orient brass");
        assertNotEquals(0xFFE2F2FF, DecoArt.SPECULAR, "Plastic white-blue specular token must be eliminated");
        assertEquals(0xFFF4EAD2, DecoArt.PAPER_CREAM, "Dossier main sheet must use warm antique ivory paper");
        assertEquals(0xFF2A2114, DecoArt.PAPER_INK_BODY, "Dossier body text must use deep walnut-brown print ink");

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

        RoleIntroScreenRegistry.register(AppleRoleArchiveScreen::new);
        try {
            assertTrue(RoleIntroScreenRegistry.isRegistered());
        } finally {
            RoleIntroScreenRegistry.register(null);
        }
    }

    @Test
    void pbrDossierTextureAssetsAndSpatialLampLightingArePresentAndWellBehaved() throws Exception {
        ResourceLocation[] required = {
                RoleArchiveAssets.WALNUT_DESK,
                RoleArchiveAssets.BRASS_LAMP,
                RoleArchiveAssets.LEATHER_BOARD,
                RoleArchiveAssets.LEDGER_SPINE,
                RoleArchiveAssets.BRASS_CORNER_TL,
                RoleArchiveAssets.BRASS_CORNER_TR,
                RoleArchiveAssets.BRASS_CORNER_BL,
                RoleArchiveAssets.BRASS_CORNER_BR,
                RoleArchiveAssets.LEATHER_SPINE_STRAP,
                RoleArchiveAssets.BRASS_CLASP_DECO,
                RoleArchiveAssets.BRASS_SPINE_CLIP,
                RoleArchiveAssets.BRASS_TAB_0,
                RoleArchiveAssets.BRASS_TAB_1,
                RoleArchiveAssets.BRASS_TAB_2,
                RoleArchiveAssets.RIBBON_BOOKMARK_ACTIVE,
                RoleArchiveAssets.TICKET_IVORY_A,
                RoleArchiveAssets.TICKET_IVORY_B,
                RoleArchiveAssets.TICKET_BURGUNDY,
                RoleArchiveAssets.TICKET_GOLD_SELECTED,
                RoleArchiveAssets.LEATHER_POCKET_LIP,
                RoleArchiveAssets.BRASS_CLIPBOARD_CLAMP,
                RoleArchiveAssets.DOSSIER_SHEET,
                RoleArchiveAssets.POSTMARK_RED,
                RoleArchiveAssets.WAX_SEAL,
                RoleArchiveAssets.POSTAGE_STAMP_FRAME,
                RoleArchiveAssets.ITEM_CARD_DECO,
                RoleArchiveAssets.COUPON_STRIP_DECO,
                RoleArchiveAssets.BRASS_PLATE_BTN,
                RoleArchiveAssets.BRASS_PLATE_BTN_LIT,
                RoleArchiveAssets.BRASS_SQUARE_BTN,
                RoleArchiveAssets.RUBBER_STAMP_FRAME
        };
        ClassLoader cl = AppleRoleArchiveLogicTest.class.getClassLoader();
        for (ResourceLocation loc : required) {
            String cp = "assets/" + loc.getNamespace() + "/" + loc.getPath();
            try (var in = cl.getResourceAsStream(cp)) {
                assertNotNull(in, "Missing PBR GUI texture on classpath: " + cp);
                byte[] hdr = in.readNBytes(8);
                assertEquals(8, hdr.length);
                assertEquals((byte) 0x89, hdr[0], "Invalid PNG magic header for " + cp);
                assertEquals((byte) 'P', hdr[1]);
                assertEquals((byte) 'N', hdr[2]);
                assertEquals((byte) 'G', hdr[3]);
            }
            try (var metaIn = cl.getResourceAsStream(cp + ".mcmeta")) {
                assertNotNull(metaIn, "Missing linear/clamp mcmeta for " + cp);
                String metaText = new String(metaIn.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(metaText.contains("\"blur\": true"), "Expected blur=true in " + cp + ".mcmeta");
                assertTrue(metaText.contains("\"clamp\": true"), "Expected clamp=true in " + cp + ".mcmeta");
            }
        }

        RoleArchiveAssets.beginFrameLighting(640, 360);
        int nearLamp = RoleArchiveAssets.lampVertexColor(40.0f, 30.0f, 1.0f, 0.0f, 1.0f);
        int farCorner = RoleArchiveAssets.lampVertexColor(610.0f, 340.0f, 1.0f, 0.0f, 1.0f);
        assertTrue(((nearLamp >>> 16) & 0xFF) > ((farCorner >>> 16) & 0xFF) + 20,
                "Top-left desk lamp must illuminate upper-left vertices significantly warmer/brighter than bottom-right");
        assertTrue(((nearLamp >>> 16) & 0xFF) >= ((nearLamp) & 0xFF),
                "Incandescent desk lamp illumination must maintain warm amber color temperature (R >= B)");
    }

    @Test
    void procedural3dLampHardwareItemMaterialAndConductorTicketPileContractsAreSound() {
        // 1. 3D spun-brass desk lamp filament ignition & high-beam inspection dynamics
        float cold = ArchiveLamp.computeFilamentIgnition(0.0f, false, 0.0f);
        float warmMid = ArchiveLamp.computeFilamentIgnition(0.55f, false, 0.0f);
        float warmFull = ArchiveLamp.computeFilamentIgnition(1.0f, false, 0.0f);
        float highBeam = ArchiveLamp.computeFilamentIgnition(1.0f, true, 0.5f);
        assertTrue(cold >= 0.15f && cold < 0.30f, "Cold tungsten filament must start with dim ember glow");
        assertTrue(warmMid > cold && warmFull >= 0.98f, "Filament ignition must ramp smoothly to full reading brightness");
        assertTrue(highBeam > warmFull, "Depressing the 3D brass switch plunger into high-beam mode must boost output");

        // 2. 3D hinged cast-brass clipboard clamp jaw kinematics during dossier sheet switches
        assertEquals(0.0f, ArchiveHardware3D.computeClipboardJawAngleDeg(1.0f), 1e-4f);
        float peakJaw = ArchiveHardware3D.computeClipboardJawAngleDeg(0.32f);
        float midClose = ArchiveHardware3D.computeClipboardJawAngleDeg(0.65f);
        assertTrue(peakJaw > 13.5f && peakJaw <= 15.0f, "3D brass clipboard jaw must lift ~14.5 deg to release sheet");
        assertTrue(midClose > 0.0f && midClose < peakJaw, "3D brass clipboard jaw must snap smoothly onto incoming sheet");

        // 3. Procedural 3D item texel PBR material classifier (Orient Brass, Blued Gunmetal, Crystal Glass, Walnut Wood)
        assertEquals(ArchiveItemModel3D.MAT_BRASS,
                ArchiveItemModel3D.classifyTexelMaterial("key", 214, 172, 78, 255),
                "Warm golden skeleton-key texels must classify as anisotropic Orient brass");
        assertEquals(ArchiveItemModel3D.MAT_BRASS,
                ArchiveItemModel3D.classifyTexelMaterial("clock", 220, 178, 82, 255),
                "Pocket-watch bezel texels must classify as polished brass");
        assertEquals(ArchiveItemModel3D.MAT_STEEL,
                ArchiveItemModel3D.classifyTexelMaterial("revolver", 118, 126, 138, 255),
                "Neutral metallic revolver barrel/cylinder texels must classify as blued gunmetal steel");
        assertEquals(ArchiveItemModel3D.MAT_WOOD,
                ArchiveItemModel3D.classifyTexelMaterial("revolver", 122, 70, 38, 255),
                "Dark reddish-brown revolver grip texels must classify as oiled walnut wood");
        assertEquals(ArchiveItemModel3D.MAT_GLASS,
                ArchiveItemModel3D.classifyTexelMaterial("glass_bottle", 178, 212, 224, 210),
                "Translucent cool vial/bottle body texels must classify as refractive crystal glass");
        assertEquals(ArchiveItemModel3D.MAT_WOOD,
                ArchiveItemModel3D.classifyTexelMaterial("glass_bottle", 156, 108, 62, 255),
                "Warm tan bottle stopper texels must classify as natural cork/wood");

        // 4. Organic conductor-collected ticket pile stagger & fan angles
        boolean hasLeftShift = false;
        boolean hasRightShift = false;
        boolean hasCcwTilt = false;
        boolean hasCwTilt = false;
        for (int s = 0; s < 16; s++) {
            float dx = AppleRoleArchiveScreen.conductorTicketOffsetPx(s, 4.2f);
            float ang = AppleRoleArchiveScreen.conductorTicketAngleDeg(s);
            assertTrue(Math.abs(dx) <= 4.21f, "Ticket horizontal stagger must remain bounded inside leather page");
            assertTrue(Math.abs(ang) <= 5.21f, "Ticket fan angle must remain legible while looking hand-collected");
            if (dx < -1.0f) hasLeftShift = true;
            if (dx > 1.0f) hasRightShift = true;
            if (ang < -1.5f) hasCcwTilt = true;
            if (ang > 1.5f) hasCwTilt = true;
        }
        assertTrue(hasLeftShift && hasRightShift && hasCcwTilt && hasCwTilt,
                "Conductor ticket stack must alternate left/right stagger and clockwise/counter-clockwise fan angles");
    }

    @Test
    void twoStageHorizontalPaperPullAndUnfoldKinematicsAreContinuousAndBounded() {
        assertEquals(360L, AppleRoleArchiveScreen.DOSSIER_UNFOLD_MS, "Two-stage pull-and-unfold must span 360ms");
        assertEquals(0.38f, AppleRoleArchiveScreen.UNFOLD_STAGE1_END, 1e-4f);

        float pullX = 242.0f;
        float pullY = 128.0f;
        float pullAng = -3.4f;
        float foldedW = 136.0f;
        float foldedH = 44.0f;
        float rosterRightX = 395.0f;
        float sheetX = 413.0f;
        float sheetY = 67.0f;
        float sheetW = 358.0f;
        float sheetH = 250.0f;

        var p0 = AppleRoleArchiveScreen.solveUnfoldPose(
                0.0f, pullX, pullY, pullAng, foldedW, foldedH, rosterRightX, sheetX, sheetY, sheetW, sheetH);
        var pMid1 = AppleRoleArchiveScreen.solveUnfoldPose(
                0.20f, pullX, pullY, pullAng, foldedW, foldedH, rosterRightX, sheetX, sheetY, sheetW, sheetH);
        var pEnd1 = AppleRoleArchiveScreen.solveUnfoldPose(
                0.38f, pullX, pullY, pullAng, foldedW, foldedH, rosterRightX, sheetX, sheetY, sheetW, sheetH);

        assertTrue(p0.underSelectedTicket() && pMid1.underSelectedTicket() && pEnd1.underSelectedTicket(),
                "Stage 1 [0, 0.38] must pull the folded sheet from beneath the in-place selected ticket");
        assertTrue(p0.x() < pMid1.x() && pMid1.x() < pEnd1.x(),
                "Stage 1 must translate monotonically along +X");
        assertEquals(rosterRightX + 34.0f, pEnd1.x() + pEnd1.w(), 1e-3f,
                "Stage 1 right edge must extend ~34px past the ticket column right edge");
        assertEquals(foldedW, pEnd1.w(), 1e-3f);
        assertEquals(foldedH, pEnd1.h(), 1e-3f);
        assertEquals(0.0f, pEnd1.angleDeg(), 1e-3f, "Stage 1 must straighten ticket tilt to 0 deg");
        assertTrue(pEnd1.contactShadow() > p0.contactShadow(), "Stage 1 must deepen contact shadow during pull");

        var pMid2 = AppleRoleArchiveScreen.solveUnfoldPose(
                0.69f, pullX, pullY, pullAng, foldedW, foldedH, rosterRightX, sheetX, sheetY, sheetW, sheetH);
        var pEnd2 = AppleRoleArchiveScreen.solveUnfoldPose(
                1.0f, pullX, pullY, pullAng, foldedW, foldedH, rosterRightX, sheetX, sheetY, sheetW, sheetH);

        assertFalse(pMid2.underSelectedTicket());
        assertEquals(0.5f, DecoArt.easeInOutQuart(0.5f), 1e-4f);
        assertTrue(pMid2.w() > foldedW && pMid2.w() < sheetW && pMid2.h() > foldedH && pMid2.h() < sheetH,
                "Stage 2 must unfold both horizontally and vertically toward full dossier sheet dimensions");
        assertEquals(sheetX, pEnd2.x(), 1e-3f);
        assertEquals(sheetY, pEnd2.y(), 1e-3f);
        assertEquals(sheetW, pEnd2.w(), 1e-3f);
        assertEquals(sheetH, pEnd2.h(), 1e-3f);
        assertEquals(0.0f, pEnd2.foldCrease(), 1e-4f, "Fold crease shadow must decay to zero when fully flat");
        assertEquals(1.0f, pEnd2.contentAlpha(), 1e-4f);
    }

    @Test
    void unifiedContinuousScrollSpyAndEdgePeekConstantsBehaveAccurately() {
        assertEquals(70L, AppleRoleArchiveScreen.EDGE_PEEK_DEBOUNCE_MS,
                "Edge-Hover Camera Peek must enforce 70ms hover debounce hysteresis");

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
    void subtleCurvedLampTrackingScatteredBeamDustLightGateAndClosedSdfFramesAreSound() throws Exception {
        // 1. Tightly clamped subtle 3D ball-joint head rotation with soft S-curve low sensitivity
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
            assertTrue(az >= ArchiveLamp.MIN_AZIMUTH_RAD - 1e-3f && az <= ArchiveLamp.MAX_AZIMUTH_RAD + 1e-3f,
                    "Lamp azimuth must stay within subtle micro-turn bounds, got deg=" + Math.toDegrees(az));
            assertTrue(v.z >= ArchiveLamp.MIN_ELEV_Z - 1e-3f && v.z <= ArchiveLamp.MAX_ELEV_Z + 1e-3f,
                    "Lamp elevation Z must stay within subtle pitch bounds, got " + v.z);
        }
        assertTrue(aimTopRight.x > aimBottomLeft.x && aimTopRight.y < aimBottomLeft.y,
                "Lamp head must still lean subtly from upper-right toward lower-left");

        double azSpanDeg = Math.toDegrees(Math.atan2(aimExtremeBL.y, aimExtremeBL.x)
                - Math.atan2(aimExtremeTR.y, aimExtremeTR.x));
        assertTrue(azSpanDeg >= 10.0 && azSpanDeg <= 16.5,
                "Full-screen lamp azimuth swing must be tightly limited to subtle turning, got deg=" + azSpanDeg);

        double smallShiftDeg = Math.abs(Math.toDegrees(Math.atan2(aimSmallShift.y, aimSmallShift.x)
                - Math.atan2(aimCenter.y, aimCenter.x)));
        assertTrue(smallShiftDeg < 1.5,
                "Small cursor movement near center must barely nudge the lamp head, got deg=" + smallShiftDeg);

        double nearLampDriftDeg = Math.abs(Math.toDegrees(Math.atan2(aimNearLamp.y, aimNearLamp.x)
                - ArchiveLamp.REST_AZIMUTH_RAD));
        assertTrue(nearLampDriftDeg < 2.0,
                "Hovering near the top-left lamp base must not whip the shade angle, got drift deg=" + nearLampDriftDeg);

        // 2. Sluggish 3rd-order S-curve temporal tracking (ease-in, peak glide, zero-overshoot ease-out, flick rejection)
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
            assertTrue(p >= prev - 1e-5f, "Curved lamp turn must remain monotonic without bounce");
            prev = p;
            maxPos = Math.max(maxPos, p);
            if (frame == 6) velAt010 = axis.vel;
            if (frame == 9) posAt015 = p;
            if (frame == 30) posAt050 = p;
            if (frame == 36) velAt060 = axis.vel;
            if (frame == 90) velAt150 = axis.vel;
        }
        assertTrue(posAt015 < 0.05f, "Lamp turn must ease in smoothly without instant snap, got " + posAt015);
        assertTrue(posAt050 < 0.35f, "Lamp turn must stay sluggish and unhurried at 0.5s, got " + posAt050);
        assertTrue(velAt060 > velAt010 * 2.0f && velAt060 > velAt150,
                "Lamp turn velocity must follow a true S-curve bell (ease-in -> glide -> ease-out)");
        assertTrue(maxPos <= 1.0005f && prev > 0.94f,
                "Lamp turn must converge smoothly with zero overshoot, got final=" + prev + " max=" + maxPos);

        var flickAxis = new ArchiveLamp.CurvedHeadAxis(0.0f);
        float flickPeak = 0.0f;
        for (int frame = 1; frame <= 120; frame++) {
            float target = frame <= 9 ? 1.0f : 0.0f; // 150ms brief cursor flick
            flickPeak = Math.max(flickPeak, flickAxis.step(target, dt));
        }
        assertTrue(flickPeak < 0.18f,
                "Brief cursor flicks must be damped rather than tightly followed, got peak=" + flickPeak);

        // 3. Softly scattered reading beam field (no harsh clipped 1.0 spotlight core, broad warm coverage)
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
        assertTrue(maxBeam <= 0.87f,
                "Scattered reading beam must avoid a clipped 1.0 glaring spotlight hotspot, got " + maxBeam);
        assertTrue(coverage >= 0.62f && coverage <= 0.82f,
                "Scattered reading beam + diffuse pool must softly illuminate the desk, got " + coverage);

        float upperRightProbeWhenAimTR = ArchiveLamp.evalBeamField(
                540.0f, 55.0f, 46.0f, 28.0f, aimTopRight.x, aimTopRight.y, sw, sh);
        float upperRightProbeWhenAimBL = ArchiveLamp.evalBeamField(
                540.0f, 55.0f, 46.0f, 28.0f, aimBottomLeft.x, aimBottomLeft.y, sw, sh);
        assertTrue(upperRightProbeWhenAimTR > upperRightProbeWhenAimBL,
                "Subtle head turn must still gently bias the scattered reading light");
        assertTrue(upperRightProbeWhenAimTR - upperRightProbeWhenAimBL < 0.08f,
                "Scattered beam shift must remain gentle rather than a harsh sweeping spotlight");

        // 4. Light-gated atmospheric Tyndall dust motes: pow(b, 1.55) * smoothstep(0.08, 0.28, b)
        assertEquals(0.0f, ArchiveLamp.computeDustLightGate(0.0f), 1e-6f);
        assertEquals(0.0f, ArchiveLamp.computeDustLightGate(0.078f), 1e-6f,
                "Dust motes in unlit dark zones (beamField <= 0.08) must remain 100% invisible");
        float gLow = ArchiveLamp.computeDustLightGate(0.18f);
        float gMid = ArchiveLamp.computeDustLightGate(0.50f);
        float gHigh = ArchiveLamp.computeDustLightGate(0.86f);
        assertTrue(gLow > 0.0f && gMid > gLow && gHigh > gMid,
                "Dust Tyndall gate must brighten monotonically inside the illuminated beam path");

        // 5. Shader closed 2D SDF linework & scattered beam synchronization audit
        try (var shaderIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_material.fsh");
             var itemShaderIn = AppleRoleArchiveLogicTest.class.getClassLoader()
                .getResourceAsStream("assets/habitrain_core/shaders/core/archive_item.fsh")) {
            assertNotNull(shaderIn, "archive_material.fsh must exist on classpath");
            assertNotNull(itemShaderIn, "archive_item.fsh must exist on classpath");
            String fsh = new String(shaderIn.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            String itemFsh = new String(itemShaderIn.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(fsh.contains("uniform vec4 BeamDir;"), "archive_material.fsh must declare BeamDir uniform");
            assertTrue(fsh.contains("float softStroke("), "archive_material.fsh must use 1.25*fwidth softStroke AA");
            assertTrue(fsh.contains("taperedSegmentStroke"), "archive_material.fsh must taper decorative ray ends");
            assertFalse(fsh.contains("midMask"),
                    "archive_material.fsh must not use hard step() midMask cuts that break outer borders");
            assertTrue(fsh.contains("cone * spotFalloff * 0.48 + diffusePool * 0.40"),
                    "archive_material.fsh must stay synced with ArchiveLamp scattered beam field");
            assertTrue(itemFsh.contains("cone * spotFalloff * 0.48 + diffusePool * 0.40"),
                    "archive_item.fsh must stay synced with ArchiveLamp scattered beam field");
        }
    }

    @Test
    void inMatchOpensDirectlyInRightDetailStageWhileOutOfMatchStaysInLeftFilterStage() {
        assertTrue(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, true),
                "Running match with an assigned player role and resolved entry must open directly in right detail view");
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, true, true),
                "Lobby or title screen must stay in left filter view");
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, false, true),
                "Out-of-match screen with preselected entry must stay in left filter view");
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(true, false, true),
                "In-match spectator without an assigned role must stay in left filter view");
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, false),
                "Cannot enter detail stage without a valid selected entry");

        List<Object> entries = List.of("alpha", "beta");
        assertEquals("beta", AppleRoleArchiveScreen.findMatchingEntry(entries, "beta"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(entries, "gamma"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(null, "alpha"));
        assertNull(AppleRoleArchiveScreen.findMatchingEntry(entries, null));
    }

    @Test
    void spectatorTargetResolutionPrioritizesPossessedPlayerThenCrosshairAndGuardsEligibility() {
        assertTrue(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, false, false),
                "Dead/creative spectator during a running match without penalties may inspect other players");
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(false, true, false, false),
                "Out-of-match spectators must not trigger target inspection");
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, false, false, false),
                "Alive players and dormant alive split-personality players must not inspect other players");
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, true, false),
                "Spectators under death penalty must not inspect other players");
        assertFalse(RoleArchiveSpectatorTarget.canInspectOtherPlayers(true, true, false, true),
                "Pelican-stashed players must not inspect other players");

        assertFalse(RoleArchiveSpectatorTarget.isEligibleRequest(null, null));
        assertFalse(RoleArchiveSpectatorTarget.isEligibleRequest(
                new RoleIntroScreenRegistry.Request(null, null, null, null, false), null));
        assertNull(RoleArchiveSpectatorTarget.resolve(null),
                "Null request must safely resolve to null without touching Minecraft instance");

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
                RoleArchiveSpectatorTarget.resolveTargetRole(self, possessed, lookedAt, crosshair, roles::get),
                "Possessing another player must take priority over crosshair targets");
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, nonPlayer, lookedAt, crosshair, roles::get),
                "Possessing a non-player or roleless entity must not fall back to crosshair raycast");
        assertEquals("looked_at_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, lookedAt, crosshair, roles::get),
                "Free spectator looking at another player must resolve that player's role");
        assertEquals("crosshair_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, roleless, crosshair, roles::get),
                "Free spectator must fall back to crosshair target when raycast hit has no role");
        assertEquals("crosshair_role",
                RoleArchiveSpectatorTarget.resolveTargetRole(self, null, null, crosshair, roles::get),
                "Free spectator with null cameraEntity must fall back to crosshair target");
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, self, self, roles::get),
                "Target resolution must never treat self as another inspected player");
        assertNull(
                RoleArchiveSpectatorTarget.resolveTargetRole(self, self, null, null, roles::get),
                "Free spectator looking at nobody must return null for default archive behavior");
    }
}
