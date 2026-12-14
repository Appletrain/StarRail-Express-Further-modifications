package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.AppleInventoryCrewDocket.DocketGeometry;
import com.habitrain.core.client.gui.AppleInventoryCrewDocket.PaperPose;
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
    void singleTiltedPaperCornerPeeksAtLeftEdgeWithZeroOverlapAcrossAllResolutionsAndScales() {
        int[][] physicalResolutions = {
                {854, 480},
                {1280, 720},
                {1920, 1080},
                {2560, 1440}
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
                                    screenW, screenH, scale,
                                    hotbarLeft, hotbarTop,
                                    shopLeft, roleSelectorMinX,
                                    true, 4, modCount);

                            String ctx = String.format(
                                    "res=%dx%d scale=%d (%dx%d) shop=%d roleSel=%s mods=%d",
                                    res[0], res[1], scale, screenW, screenH, shopCount, hasRoleSelector, modCount);

                            assertTrue(geo.visible(), ctx);
                            assertTrue(geo.pullOutDrawerMode(),
                                    "Identity paper must default to left-edge tucked corner mode: " + ctx);
                            assertTrue(geo.restTiltDeg() >= 20.0f && geo.restTiltDeg() <= 30.0f,
                                    "Resting paper must sit at an organic diagonal tilt: " + ctx);
                            assertTrue(geo.docketY() >= 8, "Expanded paper top out of screen bounds: " + ctx);
                            assertTrue(geo.docketY() + geo.docketH() <= screenH - 8,
                                    "Expanded paper bottom out of screen bounds: " + ctx);
                            assertTrue(geo.docketX() + geo.docketW() <= screenW - 8,
                                    "Expanded paper right edge out of screen bounds: " + ctx);

                            // At rest (slide = 0), strictly ONE corner of the paper protrudes diagonally from x = 0
                            PaperPose restPose = AppleInventoryCrewDocket.solvePaperPose(geo, 0.0f, 0.0f, true);
                            assertEquals(1, AppleInventoryCrewDocket.countCornersInsideScreen(
                                            restPose, geo.docketW(), geo.docketH()),
                                    "Strictly one angled corner of the identity sheet may peek out at rest: " + ctx);

                            int[] visBounds = AppleInventoryCrewDocket.solveVisibleScreenBounds(
                                    restPose, geo.docketW(), geo.docketH());
                            assertEquals(0, visBounds[0], "Peeking paper corner must emerge from x=0 bezel: " + ctx);
                            assertTrue(visBounds[2] >= 6, "Peeking paper corner must remain visibly clickable: " + ctx);

                            // At full expansion (slide = 1), paper straightens to 0.0 deg for razor-sharp pixel CJK glyphs
                            PaperPose openPose = AppleInventoryCrewDocket.solvePaperPose(geo, 1.0f, 0.0f, true);
                            assertEquals(0.0f, openPose.angleDeg(), 1.0e-4f,
                                    "Settled open paper must straighten to 0 deg: " + ctx);
                            assertEquals(geo.docketX() + geo.docketW(), openPose.trX(), 1.0e-3f, ctx);
                            assertEquals(geo.docketY(), openPose.trY(), 1.0e-3f, ctx);

                            Rect restingCornerRect = new Rect(visBounds[0], visBounds[1], visBounds[2], visBounds[3]);
                            assertEquals(0, restingCornerRect.intersectionArea(hotbarRect),
                                    "Peeking corner overlaps hotbar: " + ctx + " corner=" + restingCornerRect + " hotbar=" + hotbarRect);
                            assertEquals(0, restingCornerRect.intersectionArea(shopRect),
                                    "Peeking corner overlaps shop: " + ctx + " corner=" + restingCornerRect + " shop=" + shopRect);
                            assertEquals(0, restingCornerRect.intersectionArea(roleSelectorRect),
                                    "Peeking corner overlaps role selector: " + ctx + " corner=" + restingCornerRect + " role=" + roleSelectorRect);
                            assertEquals(0, restingCornerRect.intersectionArea(rightTrayRect),
                                    "Peeking corner overlaps right TicketMenuTray: " + ctx);

                            if (screenH >= 190 && geo.centerOccupiedLeft() >= 22) {
                                Rect topLeftMoodHud = new Rect(0, 0, 110, 34);
                                Rect bottomLeftVoiceHud = new Rect(0, screenH - 34, 48, 34);
                                assertEquals(0, restingCornerRect.intersectionArea(topLeftMoodHud),
                                        "Peeking corner overlaps top-left mood HUD: " + ctx);
                                assertEquals(0, restingCornerRect.intersectionArea(bottomLeftVoiceHud),
                                        "Peeking corner overlaps bottom-left voice icon: " + ctx);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void readingLightWaitsForPaperToSettleAndSwitchesOffOnRetraction() {
        float dt = 1.0f / 60.0f;
        float slide = 0.0f;
        float velocity = 0.0f;
        float light = 0.0f;
        boolean sawFade = false;
        for (int frame = 0; frame < 90; frame++) {
            float[] spring = AppleInventoryCrewDocket.stepSlideSpring(slide, velocity, true, dt, true);
            slide = spring[0];
            velocity = spring[1];
            float next = AppleInventoryCrewDocket.stepReadingLight(light, slide, velocity, true, dt, true);
            if (slide < 0.997f || Math.abs(velocity) >= 0.02f) {
                assertEquals(0.0f, next);
            }
            assertTrue(next >= light && next <= 1.0f);
            sawFade |= next > 0.0f && next < 1.0f;
            light = next;
        }
        assertTrue(sawFade);
        assertEquals(1.0f, light);
        assertEquals(0.0f, AppleInventoryCrewDocket.stepReadingLight(light, slide, velocity, false, dt, true));
        assertEquals(0.0f, AppleInventoryCrewDocket.stepReadingLight(0.0f, 0.8f, 0.0f, true, dt, true));
        assertEquals(0.0f, AppleInventoryCrewDocket.stepReadingLight(0.0f, 1.0f, 0.1f, true, dt, true));
        assertEquals(1.0f, AppleInventoryCrewDocket.stepReadingLight(0.0f, 1.0f, 0.0f, true, dt, false));
        assertEquals(0.0f, AppleInventoryCrewDocket.stepReadingLight(1.0f, 0.0f, 0.0f, false, dt, false));
    }

    @Test
    void secondOrderSilkSpringEliminatesAbruptSnapAndPreservesContinuousMomentum() {
        float pos = 0.0f;
        float vel = 0.0f;
        float dt60 = 1.0f / 60.0f;

        // 1) First 50ms (~3 frames at 60 FPS): gently overcomes static inertia instead of snapping to 95%
        for (int i = 0; i < 3; i++) {
            float[] s = AppleInventoryCrewDocket.stepSlideSpring(pos, vel, true, dt60, true);
            pos = s[0];
            vel = s[1];
        }
        assertTrue(pos > 0.03f && pos < 0.18f,
                "50ms into pull-out must start gently without abrupt teleport (got pos=" + pos + ")");

        // 2) Continue to ~200ms total (12 frames): gliding smoothly through mid-stroke
        for (int i = 3; i < 12; i++) {
            float[] s = AppleInventoryCrewDocket.stepSlideSpring(pos, vel, true, dt60, true);
            pos = s[0];
            vel = s[1];
        }
        assertTrue(pos > 0.42f && pos < 0.72f,
                "200ms into pull-out should be gliding smoothly mid-travel (got pos=" + pos + ")");

        // 3) Settle cleanly around ~550ms with zero jarring overshoot bounce
        float peakPos = pos;
        for (int i = 12; i < 42; i++) {
            float[] s = AppleInventoryCrewDocket.stepSlideSpring(pos, vel, true, dt60, true);
            pos = s[0];
            vel = s[1];
            peakPos = Math.max(peakPos, pos);
        }
        assertTrue(pos >= 0.99f && pos <= 1.005f,
                "Spring should settle comfortably to open rest within ~700ms (got pos=" + pos + ")");
        assertTrue(peakPos <= 1.006f,
                "Nearly critically damped paper spring must not bounce wildly (peak=" + peakPos + ")");

        // 4) Frame-rate independence between 30 FPS and 240 FPS at t = 0.20s
        float p30 = 0.0f, v30 = 0.0f;
        for (int i = 0; i < 6; i++) {
            float[] s = AppleInventoryCrewDocket.stepSlideSpring(p30, v30, true, 1.0f / 30.0f, true);
            p30 = s[0];
            v30 = s[1];
        }
        float p240 = 0.0f, v240 = 0.0f;
        for (int i = 0; i < 48; i++) {
            float[] s = AppleInventoryCrewDocket.stepSlideSpring(p240, v240, true, 1.0f / 240.0f, true);
            p240 = s[0];
            v240 = s[1];
        }
        assertEquals(p240, p30, 0.008f, "Sub-stepped spring must be frame-rate independent across 30..240 FPS");

        // 5) Mid-flight hover exit reverses smoothly without velocity discontinuity
        float midP = p240;
        float midV = v240;
        assertTrue(midV > 0.5f);
        float[] rev1 = AppleInventoryCrewDocket.stepSlideSpring(midP, midV, false, 1.0f / 120.0f, true);
        assertTrue(rev1[1] < midV && rev1[1] > 0.0f,
                "Reversing mid-pull must decelerate forward momentum smoothly rather than instant-snapping backward");
    }

    @Test
    void fullHdScale2UsesExpandedWideDetailedTagsForTwoModifiersAndScrollableCompactTagsForFive() {
        DocketGeometry twoMods = AppleInventoryCrewDocket.solveDocketBounds(
                960, 540, 2.0, (960 - 176) / 2, 240, 290, 336,
                true, 4, 2);
        assertTrue(twoMods.visible());
        assertTrue(twoMods.pullOutDrawerMode(), "1080p Scale 2 must default to angled edge-corner mode");
        assertTrue(twoMods.uiScale() > 1.05f, "1080p Scale 2 should proportionally scale UI up");
        assertTrue(twoMods.docketW() >= 180 && twoMods.docketX() + twoMods.docketW() <= 290 - 4,
                "Expanded 1080p Scale 2 paper should scale comfortably without overlapping shop");
        assertTrue(twoMods.wideDetailedModifierTags(),
                "1-2 modifiers on 1080p Scale 2 should render inline summary wide endorsement slips");
        assertEquals(0, twoMods.maxModifierScroll());

        DocketGeometry fiveMods = AppleInventoryCrewDocket.solveDocketBounds(
                960, 540, 2.0, (960 - 176) / 2, 240, 290, 336,
                true, 4, 5);
        assertTrue(fiveMods.visible());
        assertTrue(fiveMods.pullOutDrawerMode());
        assertFalse(fiveMods.wideDetailedModifierTags(),
                "5 modifiers should switch to compact endorsement slips");
        assertTrue(fiveMods.modifierTagH() >= 15);
    }

    @Test
    void rotatedCornerHitTestRejectsEmptyBezelSpaceAndMaintainsFlickerFreePullCorridor() {
        float scale4Compact = AppleInventoryCrewDocket.solveUiScale(213, 120, 4.0);
        float scale3Standard = AppleInventoryCrewDocket.solveUiScale(640, 360, 3.0);
        float scale2Wide = AppleInventoryCrewDocket.solveUiScale(960, 540, 2.0);
        float scale1Full = AppleInventoryCrewDocket.solveUiScale(1920, 1080, 1.0);

        assertTrue(scale4Compact < scale3Standard);
        assertTrue(scale3Standard < scale2Wide);
        assertTrue(scale2Wide < scale1Full);

        int[][] viewports = {
                {213, 120, 4},
                {427, 240, 2},
                {640, 360, 3},
                {960, 540, 2},
                {1920, 1080, 1}
        };
        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            double gs = vp[2];
            int hotbarLeft = (sw - 176) / 2;
            int hotbarTop = (sh - 32) / 2;
            DocketGeometry geo = AppleInventoryCrewDocket.solveDocketBounds(
                    sw, sh, gs, hotbarLeft, hotbarTop, Integer.MAX_VALUE, Integer.MAX_VALUE,
                    true, 4, 2);

            // Outside the tilted paper corner (center screen, top-left corner, and empty air just outside the diagonal edge)
            assertFalse(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                    geo, 0.0f, 0.0f, false, false, sw * 0.5, sh * 0.5));
            assertFalse(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                    geo, 0.0f, 0.0f, false, false, 6.0, 1.0));
            // Empty space directly below the peeking corner tip (x = peekCornerX - 1, y = drawerTabY + drawerTabH - 1)
            if (geo.peekCornerX() >= 14.0f) {
                assertFalse(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                                geo, 0.0f, 0.0f, false, false,
                                geo.peekCornerX() - 0.5, geo.drawerTabY() + geo.drawerTabH() - 0.5),
                        "Rotated hit-test must reject empty space outside the diagonal paper edge");
            }

            // Pointing directly onto the angled paper corner (e.g. near the wax seal inside the corner) engages across 0 -> 1
            PaperPose restPose = AppleInventoryCrewDocket.solvePaperPose(geo, 0.0f, 0.0f, false);
            float[] cornerInterior = AppleInventoryCrewDocket.paperLocalToScreen(
                    restPose, geo.docketW(), geo.docketW() - 3.0f, 4.0f);
            double cornerMx = Math.max(1.0, cornerInterior[0]);
            double cornerMy = cornerInterior[1];

            for (int step = 0; step <= 20; step++) {
                float slide = step / 20.0f;
                assertTrue(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                                geo, slide, slide, false, false, cornerMx, cornerMy),
                        "Stationary pointer on peeking paper corner must stay engaged at slide=" + slide + " for " + sw + "x" + sh);
            }

            // Moving onto the pulled-out paper body keeps it open
            double bodyMx = geo.innerX() + geo.innerW() * 0.5;
            double bodyMy = geo.roleBriefingY() + geo.roleBriefingH() * 0.5;
            assertTrue(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                    geo, 1.0f, 1.0f, false, false, bodyMx, bodyMy));

            // Moving pointer away to center screen disengages so the paper smoothly tucks back to the edge
            assertFalse(AppleInventoryCrewDocket.isPointerEngagingDrawer(
                    geo, 1.0f, 1.0f, false, false, Math.min(sw - 4, geo.docketX() + geo.docketW() + 30), sh * 0.5));
        }
    }

    @Test
    void topLeftPaperclipClearanceAndProtrudingHitboxWorkAcrossResolutions() {
        int[][] viewports = {
                {213, 120, 4},
                {427, 240, 2},
                {640, 360, 3},
                {960, 540, 2},
                {1280, 720, 2}
        };
        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            double gs = vp[2];
            DocketGeometry geo = AppleInventoryCrewDocket.solveDocketBounds(
                    sw, sh, gs, (sw - 176) / 2, (sh - 32) / 2, Integer.MAX_VALUE, Integer.MAX_VALUE,
                    true, 4, 2);
            assertTrue(geo.visible());

            AppleInventoryCrewDocket.LocalRect clip = AppleInventoryCrewDocket.solvePaperclipHitRect(geo);
            float eyebrowX = AppleInventoryCrewDocket.solveHeaderEyebrowStartX(geo);
            float rightReserve = AppleInventoryCrewDocket.solveHeaderRightReserve(geo);

            assertTrue(clip.w() >= 10.0f && clip.h() >= 16.0f, "Paperclip hitbox must stay comfortably clickable");
            assertTrue(clip.y() < 0.0f, "Paperclip hitbox must cover protruding brass arch above top paper edge");
            assertTrue(eyebrowX >= clip.x() + clip.w(), "Header eyebrow text must start strictly right of top-left paperclip");
            assertTrue(geo.docketW() - rightReserve > eyebrowX + 20.0f,
                    "Header eyebrow must keep clean room between top-left paperclip and top-right wax seal");

            // Protruding top bend above y = 0 must register as on paper+clip when expanded so clicking/hovering never drops items
            PaperPose openPose = AppleInventoryCrewDocket.solvePaperPose(geo, 1.0f, 0.0f, false);
            float[] topLoopScreen = AppleInventoryCrewDocket.paperLocalToScreen(
                    openPose, geo.docketW(), AppleInventoryCrewDocket.solvePaperclipCenterX(geo), -3.2f * geo.uiScale());
            assertTrue(AppleInventoryCrewDocket.isPointOnPaperclip(geo, openPose, 1.0f, topLoopScreen[0], topLoopScreen[1]),
                    "Top brass paperclip loop above card border must be hit-testable when expanded");
            assertTrue(AppleInventoryCrewDocket.isPointOnPaperOrPinClip(geo, openPose, 1.0f, topLoopScreen[0], topLoopScreen[1], 1.5f));
            assertTrue(AppleInventoryCrewDocket.isPointerEngagingDrawer(geo, 1.0f, 1.0f, false, false, topLoopScreen[0], topLoopScreen[1]),
                    "Hovering protruding top-left paperclip loop must keep drawer engaged");

            // When tucked at rest (slide = 0), paperclip is off-screen and must not accept clicks
            PaperPose restPose = AppleInventoryCrewDocket.solvePaperPose(geo, 0.0f, 0.0f, false);
            assertFalse(AppleInventoryCrewDocket.isPointOnPaperclip(geo, restPose, 0.0f, topLoopScreen[0], topLoopScreen[1]));
        }
    }

    @Test
    void shopYieldsToExpandedDocketAndAnimatesWithoutMidFlightOverlapAcrossResolutions() {
        int[][] viewports = {
                {427, 240, 3},
                {480, 270, 4},
                {512, 384, 2},
                {640, 360, 3},
                {800, 450, 2},
                {960, 540, 2}
        };
        int[] shopCounts = {1, 5, 6, 7, 11, 25};

        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            double gs = vp[2];
            int hotbarLeft = (sw - 176) / 2;

            for (int count : shopCounts) {
                for (boolean roleSel : new boolean[]{false, true}) {
                    Optional<TicketShopLayout> fitted = TicketShopLayout.fit(sw, sh, count, roleSel);
                    if (fitted.isEmpty()) {
                        continue;
                    }
                    TicketShopLayout baseShop = fitted.get();
                    int roleMinX = roleSel ? Math.max(8, (sw - Math.min(288, sw - 16)) / 2 - 4) : Integer.MAX_VALUE;
                    DocketGeometry geo = AppleInventoryCrewDocket.solveDocketBounds(
                            sw, sh, gs, hotbarLeft, baseShop.hotbarY(),
                            baseShop.left(), roleMinX, true, 4, 1);
                    assertTrue(geo.visible());

                    int minLeft = AppleInventoryCrewDocket.solveShopAvoidMinLeft(geo, baseShop);
                    assertTrue(minLeft > geo.docketX() + geo.docketW(),
                            "Active docket beside shop must request positive horizontal clearance");

                    TicketShopLayout avoidedShop = TicketShopLayout.fitAvoidingLeft(baseShop, sw, sh, minLeft);
                    String ctx = sw + "x" + sh + " scale=" + gs + " count=" + count + " roleSel=" + roleSel;

                    // Endpoint 1 (docket expanded): zero overlap with expanded docket and inside screen right margin
                    assertTrue(avoidedShop.left() >= minLeft,
                            "Expanded docket overlaps avoided shop: " + ctx + " minLeft=" + minLeft + " shopLeft=" + avoidedShop.left());
                    assertTrue(avoidedShop.left() + avoidedShop.width() <= sw - TicketShopLayout.RIGHT_EDGE_MARGIN,
                            "Avoided shop overflows right margin: " + ctx);
                    assertEquals(TicketShopLayout.SHOP_HOTBAR_GAP, avoidedShop.hotbarTop() - avoidedShop.shopBottom(), ctx);
                    if (roleSel) {
                        assertTrue(avoidedShop.playerStripBottom() <= sh - TicketShopLayout.BOTTOM_MARGIN, ctx);
                    } else {
                        assertTrue(avoidedShop.hotbarBottom() <= sh - TicketShopLayout.BOTTOM_MARGIN, ctx);
                    }

                    // Full spring trajectory 0 -> 1 -> 0 at 60 FPS: strictly zero overlap on every single frame
                    float slide = 0.0f;
                    float vel = 0.0f;
                    float dt = 1.0f / 60.0f;
                    for (int frameIdx = 0; frameIdx < 135; frameIdx++) {
                        boolean wantOpen = frameIdx < 45;
                        float[] next = AppleInventoryCrewDocket.stepSlideSpring(slide, vel, wantOpen, dt, true);
                        slide = next[0];
                        vel = next[1];
                        float clampedSlide = Math.max(0.0f, Math.min(1.0f, slide));

                        PaperPose pose = AppleInventoryCrewDocket.solvePaperPose(geo, slide, vel, true);
                        int[] paperVis = AppleInventoryCrewDocket.solveVisibleScreenBounds(pose, geo.docketW(), geo.docketH());
                        int paperMaxX = paperVis[0] + paperVis[2];

                        TicketShopLayout.InterpolatedFrame shopFrame =
                                TicketShopLayout.interpolate(baseShop, avoidedShop, clampedSlide);
                        assertTrue(paperMaxX <= shopFrame.left() + 0.5f,
                                "Mid-flight overlap at frame=" + frameIdx + " slide=" + slide + " " + ctx
                                        + " paperMaxX=" + paperMaxX + " shopLeft=" + shopFrame.left());
                        assertTrue(shopFrame.left() + shopFrame.width() <= sw - TicketShopLayout.RIGHT_EDGE_MARGIN + 0.5f,
                                "Mid-flight right overflow at frame=" + frameIdx + " " + ctx);
                    }
                    // After retraction settles, shop returns to exact normal centered layout
                    TicketShopLayout.InterpolatedFrame settledClosed =
                            TicketShopLayout.interpolate(baseShop, avoidedShop, Math.max(0.0f, Math.min(1.0f, slide)));
                    assertEquals(baseShop.left(), settledClosed.left(), 1.0e-3f, ctx);
                    assertEquals(baseShop.width(), settledClosed.width(), 1.0e-3f, ctx);
                }
            }
        }
    }
}
