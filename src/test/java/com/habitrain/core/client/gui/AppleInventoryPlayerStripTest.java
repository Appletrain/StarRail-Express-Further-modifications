package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec;
import com.habitrain.core.client.gui.AppleInventoryPlayerStrip.SearchTabGeometry;
import com.habitrain.core.client.gui.AppleInventoryPlayerStrip.SeatPresentation;
import com.habitrain.core.client.gui.AppleInventoryPlayerStrip.StripGeometry;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess.SeatBadgeKind;
import com.habitrain.core.game.sre.rest.ClientRestingPlayersState;
import com.mojang.authlib.GameProfile;
import io.wifi.starrailexpress.contract.client.PlayerSeat;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import org.agmas.noellesroles.client.widget.LengxiaoPlayerWidget;
import org.agmas.noellesroles.client.widget.VoodooPlayerWidget;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AppleInventoryPlayerStripTest {
    @Test
    void overflowViewportExposesHalfPlaqueAndClearsHotbarDocketAndStampTray() {
        int[][] viewports = {
                {640, 336},
                {683, 356},
                {480, 270},
                {960, 540},
                {427, 240}
        };

        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            float trayScale = Math.min(1.4f, Math.min(sw / 460.0f, sh / 268.0f));
            trayScale = Math.max(0.75f, trayScale);

            for (int shopItems : new int[]{0, 4, 11, 24}) {
                int hotbarY;
                int shopLeft;
                if (shopItems == 0) {
                    hotbarY = TicketShopLayout.solveHotbarYWithoutShop(sh, true);
                    shopLeft = Integer.MAX_VALUE;
                } else {
                    TicketShopLayout shop = TicketShopLayout.fit(sw, sh, shopItems, true).orElseThrow();
                    hotbarY = shop.hotbarY();
                    shopLeft = shop.left();
                }
                int hotbarLeft = (sw - 176) / 2;

                for (int players : new int[]{1, 5, 7, 8, 15, 24}) {
                    String ctx = sw + "x" + sh + ", shop=" + shopItems + ", players=" + players;
                    StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, players, trayScale);
                    assertTrue(strip.visible(), ctx);

                    // 1. Strict vertical separation below hotbar
                    assertTrue(hotbarY + TicketShopLayout.HOTBAR_HEIGHT < strip.top(), ctx);
                    assertTrue(strip.bottom() <= sh - 4, ctx);

                    // 2. Zero collision with bottom-right TicketMenuTray closed stamp album (80x22 + 6 margin)
                    int stampAlbumLeft = sw - Math.round(86.0f * trayScale);
                    int stampAlbumTop = sh - Math.round(28.0f * trayScale);
                    boolean overlapsTray = strip.combinedRight() > stampAlbumLeft && strip.bottom() > stampAlbumTop;
                    assertFalse(overlapsTray, "PlayerStrip + right search bay must never collide with bottom-right stamp album: " + ctx);

                    // 2b. Bottom scroll track stays strictly inside recessed well above the outer bottom brass border
                    assertTrue(strip.trackTop() + strip.trackHeight() <= strip.bottom() - 2,
                            "Scroll track must not cut into outer bottom brass border: " + ctx);

                    // 3. Zero collision with resting left-edge AppleInventoryCrewDocket corner
                    var docketGeo = AppleInventoryCrewDocket.solveDocketBounds(
                            sw, sh, hotbarLeft, hotbarY, shopLeft, strip.left(), true, 4, 2);
                    if (docketGeo.visible()) {
                        var restPose = AppleInventoryCrewDocket.solvePaperPose(docketGeo, 0.0f, 0.0f, false);
                        int[] docketVis = AppleInventoryCrewDocket.solveVisibleScreenBounds(
                                restPose, docketGeo.docketW(), docketGeo.docketH());
                        boolean overlapsDocket = docketVis[2] > 0
                                && (docketVis[0] + docketVis[2] > strip.left())
                                && (docketVis[1] + docketVis[3] > strip.top())
                                && (docketVis[1] < strip.bottom());
                        assertFalse(overlapsDocket, "Resting CrewDocket must never overlap PlayerStrip: " + ctx);
                    }

                    // 4. N + 0.5 half-exposed plaque invariant & dedicated 12px outer chevron gutters when overflowing
                    if (players > strip.maxFullSlots()) {
                        assertTrue(strip.scrollable(), ctx);
                        assertTrue(strip.maxScrollPx() > 0, ctx);
                        assertTrue(strip.viewportLeft() - strip.left() >= AppleInventoryPlayerStrip.ARROW_GUTTER_WIDTH,
                                "Left chevron gutter must be separated from scissored card viewport: " + ctx);
                        assertTrue(strip.right() - strip.viewportRight() >= AppleInventoryPlayerStrip.ARROW_GUTTER_WIDTH,
                                "Right chevron gutter must be separated from scissored card viewport: " + ctx);
                        int peekIdx = strip.maxFullSlots();
                        int peekX = strip.cardScreenX(peekIdx, 0);
                        int exposedPx = strip.viewportRight() - peekX;
                        assertEquals(AppleInventoryPlayerStrip.CARD_WIDTH / 2, exposedPx,
                                "Overflow plaque must expose exact half width (17px) as scroll affordance: " + ctx);
                    } else {
                        assertFalse(strip.scrollable(), ctx);
                        assertEquals(0, strip.maxScrollPx(), ctx);
                    }
                }
            }
        }
    }

    @Test
    void expandedDocketShiftsStripBeforeReducingSeatsAndKeepsLastTargetReachable() {
        for (int sw : new int[]{320, 360, 427, 480, 640}) {
            int sh = 270;
            int hotbarY = 142;
            float trayScale = TicketUiGeometry.scale(sw, sh, 3.0, 1.4f);
            StripGeometry centered = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 19, trayScale);
            var docket = AppleInventoryCrewDocket.solveDocketBounds(sw, sh, 3.0, (sw - 176) / 2,
                    hotbarY, Integer.MAX_VALUE, centered.left(), true, 5, 3);
            var open = AppleInventoryCrewDocket.solvePaperPose(docket, 1, 0, false);
            assertEquals(0, AppleInventoryCrewDocket.solveStripAvoidMinLeft(docket, open,
                    docket.docketY() + docket.docketH(), sh));
            for (float slide : new float[]{0.25f, 0.5f, 0.75f, 1.0f}) {
                var pose = AppleInventoryCrewDocket.solvePaperPose(docket, slide, 0, true);
                int minLeft = AppleInventoryCrewDocket.solveStripAvoidMinLeft(docket, pose,
                        centered.top(), centered.bottom());
                StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 19, trayScale, minLeft);
                assertTrue(strip.left() >= minLeft);
                assertTrue(strip.combinedRight() <= sw - 10);
                if (minLeft <= centered.left()) assertEquals(centered, strip);
                if (slide == 1.0f && sw <= 480) {
                    assertTrue(strip.left() > centered.left());
                    assertTrue(strip.left() > docket.docketX() + docket.docketW());
                    assertTrue(strip.width() < centered.width());
                }
                if (slide == 1.0f && sw == 640) {
                    assertEquals(centered.width(), strip.width());
                    assertEquals(centered.searchBayWidth(), strip.searchBayWidth());
                }
                int lastX = strip.cardScreenX(18, strip.maxScrollPx());
                assertEquals(strip.viewportRight(), lastX + AppleInventoryPlayerStrip.CARD_WIDTH);
                assertTrue(strip.containsInViewport(lastX, strip.viewportTop()));
            }
        }
    }

    @Test
    void narrowRowReservesStampAlbumEvenWhenFewerThanThreeSeatsFit() {
        StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(320, 240, 142, 19, 0.75f, 160);
        assertTrue(strip.left() >= 160);
        assertTrue(strip.combinedRight() <= 320 - Math.round(86 * 0.75f));
        assertTrue(strip.viewportWidth() >= AppleInventoryPlayerStrip.CARD_WIDTH);
        assertTrue(strip.scrollable());
        // Ultra-starved 94px corridor hides the right search bay rather than crushing the last remaining seat
        assertEquals(0, strip.searchBayWidth());
        assertFalse(AppleInventoryPlayerStrip.solveSearchTabGeometry(strip, 320, 240, 0.75f).visible());
    }

    @Test
    void proximitySnapAndExponentialDampingBehaveDeterministically() {
        int maxScroll = 250;
        // Magnetic ends
        assertEquals(0.0f, AppleInventoryPlayerStrip.computeSnapTarget(7.0f, maxScroll), 0.001f);
        assertEquals(250.0f, AppleInventoryPlayerStrip.computeSnapTarget(244.0f, maxScroll), 0.001f);
        // Nearest half-plaque / full-plaque quantum (CARD_PITCH * 0.5f = 19px)
        assertEquals(76.0f, AppleInventoryPlayerStrip.computeSnapTarget(72.0f, maxScroll), 0.001f);
        assertEquals(57.0f, AppleInventoryPlayerStrip.computeSnapTarget(60.0f, maxScroll), 0.001f);

        // Lightweight mode snaps immediately without interpolation lag
        assertEquals(96.0f, AppleInventoryPlayerStrip.stepDampedScroll(0.0f, 96.0f, 0.016f, true), 0.001f);

        // Animated mode approaches smoothly and monotonically
        float cur = 0.0f;
        for (int frame = 0; frame < 30; frame++) {
            float next = AppleInventoryPlayerStrip.stepDampedScroll(cur, 96.0f, 0.016f, false);
            assertTrue(next >= cur && next <= 96.0f);
            cur = next;
        }
        assertEquals(96.0f, cur, 0.5f);
    }

    @Test
    void fusedRightSearchBaySharesStripRowAndClearsDocketStampAlbumAcrossResolutions() {
        int[][] viewports = {
                {640, 336},
                {683, 356},
                {480, 270},
                {960, 540},
                {427, 240}
        };

        for (int[] vp : viewports) {
            int sw = vp[0];
            int sh = vp[1];
            float trayScale = Math.max(0.75f, Math.min(1.4f, Math.min(sw / 460.0f, sh / 268.0f)));
            int stampAlbumLeft = sw - Math.round(86.0f * trayScale);
            int stampAlbumTop = sh - Math.round(28.0f * trayScale);

            for (int shopItems : new int[]{0, 4, 11, 24}) {
                int hotbarY = shopItems == 0
                        ? TicketShopLayout.solveHotbarYWithoutShop(sh, true)
                        : TicketShopLayout.fit(sw, sh, shopItems, true).orElseThrow().hotbarY();

                for (int players : new int[]{1, 5, 8, 18}) {
                    String ctx = sw + "x" + sh + ", shop=" + shopItems + ", players=" + players;
                    StripGeometry strip = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, players, trayScale);
                    SearchTabGeometry tab = AppleInventoryPlayerStrip.solveSearchTabGeometry(strip, sw, sh, trayScale);

                    assertTrue(tab.visible(), ctx);
                    assertEquals(strip.right(), tab.tabLeft(), "Search bay must fuse directly onto strip right edge: " + ctx);
                    assertEquals(strip.top(), tab.tabTop(), "Search bay must align vertically with strip top: " + ctx);
                    assertEquals(strip.bottom(), tab.tabBottom(), "Search bay must share exact 50px strip height: " + ctx);
                    assertEquals(strip.combinedRight(), tab.tabRight(), ctx);
                    assertTrue(tab.tabWidth() >= AppleInventoryPlayerStrip.SEARCH_BAY_MIN_WIDTH, ctx);
                    assertTrue(tab.tabRight() <= sw - 8, "Search bay must stay inside screen right margin: " + ctx);
                    assertTrue(tab.tabBottom() <= sh - 4, "Search bay must stay above screen bottom: " + ctx);

                    // Zero collision with bottom-right TicketMenuTray stamp album
                    boolean overlapsTray = tab.tabRight() > stampAlbumLeft
                            && tab.tabBottom() > stampAlbumTop;
                    assertFalse(overlapsTray, "Right-side search bay must never collide with stamp album: " + ctx);

                    // Clean hit-test separation at the vertical brass mullion seam
                    assertFalse(tab.containsTab(strip.right() - 1, strip.top() + 10), ctx);
                    assertTrue(tab.containsTab(strip.right(), strip.top() + 10), ctx);

                    // Internal layout invariants: recessed input well, clear button, header counter & lower hint row
                    assertTrue(tab.wellX() >= tab.tabLeft() + 4, ctx);
                    assertTrue(tab.wellX() + tab.wellW() <= tab.tabRight() - 4, ctx);
                    assertTrue(tab.wellY() >= tab.tabTop() + AppleInventoryPlayerStrip.HEADER_HEIGHT + 2, ctx);
                    assertTrue(tab.editX() + tab.editW() <= tab.clearX(), ctx);
                    assertTrue(tab.clearX() + tab.clearSize() <= tab.wellX() + tab.wellW(), ctx);
                    assertTrue(tab.hintY() >= tab.wellY() + tab.wellH(), ctx);
                    assertTrue(tab.hintY() < tab.tabBottom() - 4, ctx);
                    assertTrue(tab.badgeLeft() < tab.badgeRight() && tab.badgeRight() <= tab.tabRight(), ctx);
                }
            }
        }
    }

    @Test
    void filteringPreservesOuterStripWidthAndAnchorsSearchTabWithoutJumping() {
        int sw = 640;
        int sh = 360;
        int hotbarY = TicketShopLayout.fit(sw, sh, 11, true).orElseThrow().hotbarY();
        float trayScale = 1.0f;

        StripGeometry full = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 18, 18, trayScale, 0);
        SearchTabGeometry fullTab = AppleInventoryPlayerStrip.solveSearchTabGeometry(full, sw, sh, trayScale);
        assertTrue(full.scrollable());
        assertTrue(fullTab.visible());

        for (int visible : new int[]{12, 7, 3, 1, 0}) {
            StripGeometry filtered = AppleInventoryPlayerStrip.solveGeometry(sw, sh, hotbarY, 18, visible, trayScale, 0);
            SearchTabGeometry filteredTab = AppleInventoryPlayerStrip.solveSearchTabGeometry(filtered, sw, sh, trayScale);
            assertEquals(full.left(), filtered.left(), "Strip left must stay anchored while typing");
            assertEquals(full.width(), filtered.width(), "Strip outer width must stay anchored while typing");
            assertEquals(full.searchBayWidth(), filtered.searchBayWidth(), "Right search bay width must stay anchored");
            assertEquals(fullTab, filteredTab, "Right search bay geometry must stay rock-steady while typing");
            assertEquals(full.viewportLeft(), filtered.viewportLeft());
            assertEquals(full.viewportWidth(), filtered.viewportWidth());
            assertEquals(visible, filtered.candidateCount());
            assertEquals(visible > full.maxFullSlots(), filtered.scrollable());
        }
    }

    @Test
    void seatSearchMatchingAndAnimationsRespectLightweightMode() {
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("", "Alex"));
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("  ", "Alex"));
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("mike", "Mike_99"));
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("小明", "列车员小明"));
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("xm", "列车员小明",
                (q, target) -> "列车员小明".equals(target) && ("xm".equals(q) || "xiaoming".equals(q))));
        assertTrue(AppleInventoryPlayerStrip.matchesSeatSearch("xiaoming", "列车员小明",
                (q, target) -> "列车员小明".equals(target) && ("xm".equals(q) || "xiaoming".equals(q))));
        assertFalse(AppleInventoryPlayerStrip.matchesSeatSearch("ghost", "Mike_99"));
        assertFalse(AppleInventoryPlayerStrip.matchesSeatSearch("a", null));
        // Resilient when optional Pinyin engine is unavailable on isolated test classpath
        assertFalse(AppleInventoryPlayerStrip.matchesSeatSearch("xm", "列车员小明", (q, t) -> {
            throw new NoClassDefFoundError("simulated missing pinyin");
        }));

        // Lightweight (F6) disables shake/sweep and snaps damping
        assertEquals(0.0f, AppleInventoryPlayerStrip.computeNoMatchShakeOffsetX(40L, true), 1.0e-5f);
        assertEquals(-1.0f, AppleInventoryPlayerStrip.computeFocusSweepProgress(60L, true), 1.0e-5f);
        assertEquals(1.0f, AppleInventoryPlayerStrip.stepDamped(0.0f, 1.0f, 0.016f, 18.0f, true), 1.0e-5f);

        // Animated mode produces bounded shake & monotonic sweep
        assertTrue(Math.abs(AppleInventoryPlayerStrip.computeNoMatchShakeOffsetX(35L, false)) > 0.1f);
        assertEquals(0.0f, AppleInventoryPlayerStrip.computeNoMatchShakeOffsetX(
                AppleInventoryPlayerStrip.NO_MATCH_SHAKE_MS, false), 1.0e-5f);
        assertTrue(AppleInventoryPlayerStrip.computeFocusSweepProgress(120L, false) > 0.0f);
        assertEquals(-1.0f, AppleInventoryPlayerStrip.computeFocusSweepProgress(
                AppleInventoryPlayerStrip.FOCUS_SWEEP_MS, false), 1.0e-5f);
    }

    @Test
    void defaultPanelPlayerWidgetImplementsPlayerSeatAndIsAdoptedByStrip() {
        UUID targetId = UUID.fromString("00000000-0000-0000-0000-000000005272");
        PlayerInfo info = new PlayerInfo(new GameProfile(targetId, "TargetAlex"), false);
        AtomicReference<String> badgeCall = new AtomicReference<>();
        var spec = new RoleInventoryPanelSpec.PlayerAvatarGridSpec(
                ResourceLocation.fromNamespaceAndPath("habi_role_port", "instant_killer"),
                10,
                Component.literal("瞬杀师选人"),
                player -> true,
                (self, id, alive) -> true,
                (graphics, id, x, y, size) -> badgeCall.set(id + "@" + x + "," + y + ":" + size),
                (self, id) -> {}
        );
        var candidate = new TicketRolePanels.Candidate(spec, targetId, true, info);
        var widget = new TicketRolePanels.PanelPlayerWidget(0, 0, candidate, () -> {});

        assertInstanceOf(PlayerSeat.class, widget);
        assertSame(info, widget.seatInfo());
        assertEquals(targetId, widget.seatId());
        assertEquals("TargetAlex", widget.getMessage().getString());
        assertNotNull(widget.getTooltip(), "Default PanelPlayerWidget must set a hover tooltip with player name");
        assertTrue(AppleInventoryPlayerStrip.isAdoptableTargetButton(widget),
                "Default RoleInventoryPanelSpec avatar buttons must be adopted by AppleInventoryPlayerStrip");

        widget.renderBadge(null, 9, 3, 16);
        assertEquals(targetId + "@9,3:16", badgeCall.get());

        // Alive visible killer teammate shows killer_friend label; dead/resting takes priority over teammate
        PlayerInfo aliveInfo = new PlayerInfo(new GameProfile(targetId, "TargetAlex"), false) {
            @Override public net.minecraft.world.level.GameType getGameMode() {
                return net.minecraft.world.level.GameType.ADVENTURE;
            }
        };
        Component allyLabel = TicketRolePanels.PanelPlayerWidget.resolveSeatLabel(aliveInfo, false, true);
        assertNotNull(allyLabel);
        assertTrue(allyLabel.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "hud.general.killer_friend".equals(tc.getKey()),
                "Alive visible killer teammate must surface hud.general.killer_friend for ALLY strip badge");
        assertNull(TicketRolePanels.PanelPlayerWidget.resolveSeatLabel(aliveInfo, false, false));

        Component restingLabel = TicketRolePanels.PanelPlayerWidget.resolveSeatLabel(aliveInfo, true, true);
        assertNotNull(restingLabel);
        assertTrue(restingLabel.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "hud.general.dead".equals(tc.getKey()),
                "Resting teammate must be shown as dead");

        PlayerInfo spectatorInfo = new PlayerInfo(new GameProfile(targetId, "TargetAlex"), false) {
            @Override public net.minecraft.world.level.GameType getGameMode() {
                return net.minecraft.world.level.GameType.SPECTATOR;
            }
        };
        Component spectatorLabel = TicketRolePanels.PanelPlayerWidget.resolveSeatLabel(spectatorInfo, false, true);
        assertNotNull(spectatorLabel);
        assertTrue(spectatorLabel.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "hud.general.dead".equals(tc.getKey()),
                "Spectator teammate must be shown as dead");
    }

    @Test
    void voodooSeatHidesEliminatedStatusWhileOtherRolesKeepDeadBadge() {
        UUID targetId = UUID.fromString("00000000-0000-0000-0000-000000005273");
        PlayerSkin defaultSkin = DefaultPlayerSkin.get(targetId);
        PlayerInfo spectatorInfo = new PlayerInfo(new GameProfile(targetId, "EliminatedAlex"), false) {
            @Override public GameType getGameMode() { return GameType.SPECTATOR; }
            @Override public PlayerSkin getSkin() { return defaultSkin; }
        };
        PlayerInfo aliveInfo = new PlayerInfo(new GameProfile(targetId, "AliveAlex"), false) {
            @Override public GameType getGameMode() { return GameType.ADVENTURE; }
            @Override public PlayerSkin getSkin() { return defaultSkin; }
        };

        VoodooPlayerWidget voodooWidget = new VoodooPlayerWidget(null, 0, 0, targetId, spectatorInfo, null, 0);
        LengxiaoPlayerWidget lengxiaoWidget = new LengxiaoPlayerWidget(null, 0, 0, targetId, spectatorInfo, null, 0);
        assertFalse(AppleInventoryPlayerStrip.shouldRevealEliminatedStatus(voodooWidget),
                "Voodoo inventory seats must not expose eliminated players");
        assertTrue(AppleInventoryPlayerStrip.shouldRevealEliminatedStatus(lengxiaoWidget),
                "Other role seats (e.g. Lengxiao) must continue revealing eliminated players");
        assertTrue(AppleInventoryPlayerStrip.shouldRevealEliminatedStatus(null));

        ClientRestingPlayersState.clear();
        try {
            // 1. Voodoo seat: spectator target looks identical to an alive target
            SeatPresentation voodooDead = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    spectatorInfo, null, false, false, 0, 0, false, null, false);
            assertEquals(SeatBadgeKind.NONE, voodooDead.badgeKind());
            assertNull(voodooDead.shortBadgeText());
            assertNull(voodooDead.extraHoverLine());
            assertFalse(voodooDead.dimmed());

            // 2. Voodoo seat during cooldown still shows cooldown instead of DEAD
            SeatPresentation voodooCooldown = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    spectatorInfo, null, false, false, 15, 0, true, null, false);
            assertEquals(SeatBadgeKind.COOLDOWN, voodooCooldown.badgeKind());
            assertEquals("15s", voodooCooldown.shortBadgeText());
            assertTrue(voodooCooldown.dimmed());

            // 3. Voodoo seat when selected still shows SELECTED without DEAD dimming
            SeatPresentation voodooSelected = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    spectatorInfo, null, false, true, 0, 0, false, null, false);
            assertEquals(SeatBadgeKind.SELECTED, voodooSelected.badgeKind());
            assertFalse(voodooSelected.dimmed());

            // 4. Voodoo seat also hides eliminated players who entered the rest area (/rest)
            ClientRestingPlayersState.update(Set.of(targetId));
            SeatPresentation voodooResting = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    aliveInfo, null, false, false, 0, 0, false, null, false);
            assertEquals(SeatBadgeKind.NONE, voodooResting.badgeKind());
            assertNull(voodooResting.shortBadgeText());
            assertFalse(voodooResting.dimmed());

            // 5. Default roles (revealEliminated = true) still mark spectator and resting targets as DEAD
            SeatPresentation regularSpectator = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    spectatorInfo, null, false, false, 0, 0, false, null, true);
            assertEquals(SeatBadgeKind.DEAD, regularSpectator.badgeKind());
            assertTrue(regularSpectator.dimmed());

            SeatPresentation regularResting = AppleInventoryPlayerStrip.buildPlayerInfoSeat(
                    aliveInfo, null, false, false, 0, 0, false, null, true);
            assertEquals(SeatBadgeKind.DEAD, regularResting.badgeKind());
            assertTrue(regularResting.dimmed());
        } finally {
            ClientRestingPlayersState.clear();
        }
    }
}
