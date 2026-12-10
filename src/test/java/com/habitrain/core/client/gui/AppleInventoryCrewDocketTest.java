package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.AppleInventoryCrewDocket.DocketGeometry;
import com.habitrain.core.mixin.HabiUpstreamUiMixinCanceller;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class AppleInventoryCrewDocketTest {

    private record Rect(int x, int y, int w, int h) {
        int intersectionArea(Rect other) {
            if (w <= 0 || h <= 0 || other.w <= 0 || other.h <= 0) {
                return 0;
            }
            int ix0 = Math.max(x, other.x);
            int iy0 = Math.max(y, other.y);
            int ix1 = Math.min(x + w, other.x + other.w);
            int iy1 = Math.min(y + h, other.y + other.h);
            if (ix1 <= ix0 || iy1 <= iy0) {
                return 0;
            }
            return (ix1 - ix0) * (iy1 - iy0);
        }
    }

    @Test
    void upstreamInventoryIntroMixinCancellerBlocksOnlyLegacyBlackBoxIntro() throws Exception {
        HabiUpstreamUiMixinCanceller canceller = new HabiUpstreamUiMixinCanceller();
        assertTrue(canceller.shouldCancel(
                List.of("io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen"),
                "org.agmas.noellesroles.mixin.client.general.InventoryIntroductionRenderer"));
        assertFalse(canceller.shouldCancel(
                List.of("io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen"),
                "com.habitrain.core.client.mixin.LimitedInventoryTicketMixin"));
        assertFalse(canceller.shouldCancel(
                List.of("org.agmas.noellesroles.client.PlayerPaginationHelper"),
                "com.habitrain.core.client.mixin.PlayerSelectionShopLayoutMixin"));

        Path fabricModJson = Path.of("src/main/resources/fabric.mod.json");
        if (Files.isRegularFile(fabricModJson)) {
            String json = Files.readString(fabricModJson, StandardCharsets.UTF_8);
            assertTrue(json.contains("\"mixinsquared\""),
                    "fabric.mod.json must register mixinsquared entrypoint");
            assertTrue(json.contains(HabiUpstreamUiMixinCanceller.class.getName()),
                    "fabric.mod.json mixinsquared must reference HabiUpstreamUiMixinCanceller");
        }
    }

    @Test
    void emptyRoleAndZeroModifiersStaysHidden() {
        DocketGeometry empty = AppleInventoryCrewDocket.solveDocketBounds(
                960, 540, 392, 254, Integer.MAX_VALUE, Integer.MAX_VALUE,
                false, 0, 0);
        assertFalse(empty.visible());
        assertEquals(0, empty.docketW());
        assertEquals(0, empty.docketH());
    }

    @Test
    void zeroOverlapAcrossAllTargetResolutionsGuiScalesShopRowsAndRoleSelectors() {
        int[][] physicalResolutions = {
                {854, 480},
                {1280, 720},
                {1920, 1080}
        };
        int[] guiScales = {1, 2, 3, 4};
        int[] shopItemCounts = {0, 5, 15};
        boolean[] hasEightHeadSelectorCases = {false, true};
        int[] modifierCounts = {0, 1, 2, 5};

        for (int[] res : physicalResolutions) {
            for (int scale : guiScales) {
                int screenW = Math.max(200, res[0] / scale);
                int screenH = Math.max(120, res[1] / scale);

                for (int shopCount : shopItemCounts) {
                    for (boolean hasRoleSelector : hasEightHeadSelectorCases) {
                        Optional<TicketShopLayout> fittedShop = shopCount > 0
                                ? TicketShopLayout.fit(screenW, screenH, shopCount, hasRoleSelector)
                                : Optional.empty();

                        int hotbarLeft = (screenW - 176) / 2;
                        int hotbarTop = fittedShop.map(TicketShopLayout::hotbarY)
                                .orElse((screenH - TicketShopLayout.HOTBAR_HEIGHT) / 2);
                        Rect hotbarRect = new Rect(hotbarLeft, hotbarTop, 176, TicketShopLayout.HOTBAR_HEIGHT);

                        Rect shopRect;
                        int shopLeft;
                        if (fittedShop.isPresent()) {
                            TicketShopLayout sl = fittedShop.get();
                            shopRect = new Rect(sl.left(), sl.top(), sl.width(), sl.height());
                            shopLeft = sl.left();
                        } else if (shopCount > 0) {
                            // Upstream compact 16x16 shop row fallback above hotbar
                            int fallbackCols = Math.min(shopCount, 5);
                            int fallbackW = fallbackCols * 24;
                            int fallbackX = Math.max(26, (screenW - fallbackW) / 2);
                            int fallbackY = Math.max(12, hotbarTop - 26);
                            shopRect = new Rect(fallbackX, fallbackY, fallbackW, 20);
                            shopLeft = fallbackX - 4;
                        } else {
                            shopRect = new Rect(0, 0, 0, 0);
                            shopLeft = Integer.MAX_VALUE;
                        }

                        Rect roleSelectorRect;
                        int roleSelectorMinX;
                        if (hasRoleSelector) {
                            int selectorW = Math.min(288, screenW - 16);
                            int selectorX = (screenW - selectorW) / 2;
                            int selectorY = hotbarTop + TicketShopLayout.HOTBAR_HEIGHT + 6;
                            int selectorH = Math.max(24, Math.min(102, screenH - selectorY - 4));
                            roleSelectorRect = new Rect(selectorX, selectorY, selectorW, selectorH);
                            roleSelectorMinX = selectorX - 4;
                        } else {
                            roleSelectorRect = new Rect(0, 0, 0, 0);
                            roleSelectorMinX = Integer.MAX_VALUE;
                        }

                        // Right-bottom TicketMenuTray book / expanded two-column postage stamps
                        float trayScale = TicketUiGeometry.scale(screenW, screenH, scale, 1.0f);
                        int trayCols = TicketUiGeometry.trayColumns(screenW, trayScale);
                        int trayRows = TicketUiGeometry.trayRows(screenH, trayScale);
                        int trayW = Math.round((trayCols * 84.0f + (trayCols - 1) * 3.0f) * trayScale);
                        int trayH = Math.round((trayRows * 29.0f + 24.0f) * trayScale);
                        Rect rightTrayRect = new Rect(
                                Math.max(screenW / 2, screenW - Math.round(6.0f * trayScale) - trayW),
                                Math.max(24, screenH - Math.round(6.0f * trayScale) - trayH),
                                trayW,
                                trayH);

                        for (int modCount : modifierCounts) {
                            DocketGeometry geo = AppleInventoryCrewDocket.solveDocketBounds(
                                    screenW, screenH,
                                    hotbarLeft, hotbarTop,
                                    shopLeft, roleSelectorMinX,
                                    true, 4, modCount);

                            String ctx = String.format(
                                    "res=%dx%d scale=%d (%dx%d) shop=%d roleSel=%s mods=%d",
                                    res[0], res[1], scale, screenW, screenH, shopCount, hasRoleSelector, modCount);

                            assertTrue(geo.visible(), ctx);
                            assertTrue(geo.docketY() >= 8, "Docket top out of screen bounds: " + ctx);
                            assertTrue(geo.docketY() + geo.docketH() <= screenH - 8,
                                    "Docket bottom out of screen bounds: " + ctx);

                            Rect restingRect = geo.pullOutDrawerMode()
                                    ? new Rect(geo.drawerTabX(), geo.drawerTabY(), geo.drawerTabW(), geo.drawerTabH())
                                    : new Rect(geo.docketX(), geo.docketY(), geo.docketW(), geo.docketH());

                            assertEquals(0, restingRect.intersectionArea(hotbarRect),
                                    "Crew docket overlaps hotbar: " + ctx + " docket=" + restingRect + " hotbar=" + hotbarRect);
                            assertEquals(0, restingRect.intersectionArea(shopRect),
                                    "Crew docket overlaps shop: " + ctx + " docket=" + restingRect + " shop=" + shopRect);
                            assertEquals(0, restingRect.intersectionArea(roleSelectorRect),
                                    "Crew docket overlaps role selector: " + ctx + " docket=" + restingRect + " role=" + roleSelectorRect);
                            assertEquals(0, restingRect.intersectionArea(rightTrayRect),
                                    "Crew docket overlaps right TicketMenuTray: " + ctx);
                        }
                    }
                }
            }
        }
    }

    @Test
    void fullHdScale2UsesExpandedWideDetailedTagsForTwoModifiersAndScrollableCompactTagsForFive() {
        // 1920x1080 @ GUI Scale 2 => 960x540
        DocketGeometry twoMods = AppleInventoryCrewDocket.solveDocketBounds(
                960, 540, (960 - 176) / 2, 240, 290, 336,
                true, 4, 2);
        assertTrue(twoMods.visible());
        assertFalse(twoMods.pullOutDrawerMode());
        assertEquals(166, twoMods.docketW());
        assertTrue(twoMods.wideDetailedModifierTags(), "1-2 modifiers on 1080p Scale 2 should render inline summary wide tags");
        assertEquals(0, twoMods.maxModifierScroll());

        DocketGeometry fiveMods = AppleInventoryCrewDocket.solveDocketBounds(
                960, 540, (960 - 176) / 2, 240, 290, 336,
                true, 4, 5);
        assertTrue(fiveMods.visible());
        assertFalse(fiveMods.pullOutDrawerMode());
        assertFalse(fiveMods.wideDetailedModifierTags(), "5 modifiers should switch to 15px chained baggage tags");
        assertEquals(15, fiveMods.modifierTagH());
    }
}
