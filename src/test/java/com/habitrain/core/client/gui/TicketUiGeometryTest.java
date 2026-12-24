package com.habitrain.core.client.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TicketUiGeometryTest {
    @Test
    void launchStampClearsDestinationAndFieldsEvenWithLongTranslations() {
        for (int area : new int[] {85, 110, 160, 194}) {
            float left = 14;
            float top = 21;
            float right = left + area * 1.65f;
            for (int width : new int[] {66, 115, 180}) {
                var stamp = TicketUiGeometry.launchStamp(left, right, top, area, width, 40, -9);
                assertTrue(stamp.scale() > 0 && stamp.scale() <= 1);
                assertTrue(stamp.nameWidth() >= (right - left) * 0.55f);
                double angle = Math.toRadians(-9);
                for (float offsetX : new float[] {-width / 2f, width / 2f}) {
                    for (float offsetY : new float[] {-20, 20}) {
                        double cornerX = stamp.centerX() + stamp.scale() *
                                (offsetX * Math.cos(angle) - offsetY * Math.sin(angle));
                        double cornerY = stamp.centerY() + stamp.scale() *
                                (offsetX * Math.sin(angle) + offsetY * Math.cos(angle));
                        assertTrue(cornerX >= left + stamp.nameWidth() + 5 && cornerX <= right + 0.001);
                        assertTrue(cornerY > top && cornerY < top + area * 0.4f);
                    }
                }
            }
        }
    }

    @Test
    void ticketsStayFlatUntilTheirOwnExitAndNeverTurnTextBackwards() {
        for (int index = 0; index < 20; index++) {
            float phase = index * 0.33f;
            assertEquals(TicketUiGeometry.Tilt.FLAT, TicketUiGeometry.Tilt.flight(1, 0, phase, 2));
            var first = TicketUiGeometry.Tilt.flight(1, 0.001f, phase, 2);
            assertTrue(Math.abs(first.pitch()) + Math.abs(first.yaw()) < 0.00001f);
            for (int step = 0; step <= 100; step++) {
                float progress = step / 100f;
                for (var tilt : List.of(TicketUiGeometry.Tilt.flight(progress, 0, phase, 2),
                        TicketUiGeometry.Tilt.flight(1, progress, phase, 2))) {
                    assertTrue(Math.cos(tilt.pitch()) * Math.cos(tilt.yaw()) > 0.4);
                }
            }
        }
    }

    @Test
    void opStampsMoveRightWithinTheirRowsWithoutMovingTheLocalModeToAnotherRow() {
        List<String> entries = new ArrayList<>(List.of(
                "roles", "maps", "op-map-rotation", "records", "skins",
                "backpack", "op-tasks", "op-game", "op-roster", "local-mode"));
        TicketUiGeometry.sortStampRows(entries, 12, entry -> entry.startsWith("op-"));
        assertEquals(List.of("roles", "maps", "records", "skins", "op-map-rotation",
                "backpack", "local-mode", "op-tasks", "op-game", "op-roster"), entries);
    }

    @Test
    void stampSortingPreservesPagesOddRowsAndEveryOriginalEntry() {
        List<Integer> entries = new ArrayList<>();
        for (int i = 0; i < 17; i++) entries.add(i);
        TicketUiGeometry.sortStampRows(entries, 6, entry -> entry % 2 == 0);
        assertEquals(List.of(1, 0, 2, 3, 5, 4, 7, 6, 8, 9, 11, 10, 13, 12, 15, 14, 16), entries);
        List<Integer> sorted = new ArrayList<>(entries);
        TicketUiGeometry.sortStampRows(entries, 6, entry -> entry % 2 == 0);
        assertEquals(sorted, entries, "repeated layout must keep keyboard order stable");
        List<String> single = new ArrayList<>(List.of("local-mode"));
        TicketUiGeometry.sortStampRows(single, 0, entry -> false);
        assertEquals(List.of("local-mode"), single);
    }

    @Test
    void liftedStampsAndFooterStayInsideEverySupportedWindow() {
        for (int width : new int[] {240, 320, 427, 640, 800, 960, 1920}) {
            for (int height : new int[] {180, 240, 270, 360, 450, 540, 1080}) {
                for (double guiScale : new double[] {1, 2, 3, 4, 6}) {
                    float scale = TicketUiGeometry.scale(width, height, guiScale, 1.6f);
                    assertTrue(scale > 0);
                    assertTrue(470 * scale <= width + 0.001, "horizontal clipping");
                    assertTrue(300 * scale <= height + 0.001, "lifted stamp/footer clipping");
                    float fitted = Math.min(1.6f, Math.min(width / 470.0f, height / 300.0f));
                    assertTrue(scale >= fitted * 0.8f, "pixel snapping must not halve a small UI");
                }
            }
        }
        assertTrue(TicketUiGeometry.scale(320, 180, 3, 1.6f) >= 0.55f);
    }

    @Test
    void hitTestFollowsRotatedAndEnlargedPaperIncludingItsNewEdges() {
        double angle = Math.toRadians(12);
        // Inside the enlarged right edge, outside the original 48 DU paper.
        double localX = 23.9 * 1.05;
        double localY = -27 * 1.05;
        double x = 100 + 24 + localX * Math.cos(angle) - localY * Math.sin(angle);
        double y = 50 + 30 + localX * Math.sin(angle) + localY * Math.cos(angle);
        assertTrue(TicketUiGeometry.contains(x, y, 100, 50, 48, 60, 1.05f, 12));
        assertFalse(TicketUiGeometry.contains(x, y, 100, 50, 48, 60, 1.0f, 12));
        assertFalse(TicketUiGeometry.contains(70, 30, 100, 50, 48, 60, 1.05f, 12));
    }

    @Test
    void arbitrarilyManyMenuEntriesRemainReachableInBoundedPages() {
        int rows = TicketUiGeometry.trayRows(240, 0.75f);
        int columns = TicketUiGeometry.trayColumns(320, 0.75f);
        int capacity = rows * columns;
        assertTrue(rows * 29 + 60 <= 240 / 0.75f);
        assertTrue(columns <= 2);
        for (int count : new int[] {0, 1, capacity, capacity + 1, 101, 10000}) {
            int pages = TicketUiGeometry.pages(count, capacity);
            assertTrue(pages >= 1);
            assertTrue((long) pages * capacity >= count);
            if (count > 0) assertTrue((long) (pages - 1) * capacity < count);
        }
        assertEquals(1, TicketUiGeometry.pages(0, 0));
    }

    @Test
    void backpackAndSkinManagementStampsDoNotRequireOpPermissions() {
        var backpackLabel = net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.backpack");
        var skinLabel = net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.skin_manage");
        assertFalse(TicketInventoryLayer.isRestricted(backpackLabel));
        assertFalse(TicketInventoryLayer.isRestricted(skinLabel));
        assertFalse(TicketInventoryLayer.isLocked(TicketInventoryLayer.keyOf(backpackLabel),
                TicketInventoryLayer.isRestricted(backpackLabel)));
        assertFalse(TicketInventoryLayer.isLocked(TicketInventoryLayer.keyOf(skinLabel),
                TicketInventoryLayer.isRestricted(skinLabel)));
        assertEquals(WireModels.Icon.DRESS_FORM, TicketInventoryLayer.iconFor("screen.limited_inventory.menu.skin_manage"));
        assertEquals(WireModels.Icon.DRESS_FORM, TicketInventoryLayer.iconFor("screen.habitrain_lottery.menu.wardrobe"));
        assertEquals(StampArt.PLUM, TicketInventoryLayer.inkFor("screen.limited_inventory.menu.skin_manage", 0));
    }

    @Test
    void inventoryMenuClientApiSupportsIdempotentUpsertAndVisibility() {
        com.habitrain.core.api.client.menu.InventoryMenuClientApi.clearAllForTests();
        try {
            var label1 = net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.skin_manage");
            var label2 = net.minecraft.network.chat.Component.translatable("screen.habitrain_lottery.wardrobe.title");
            com.habitrain.core.api.client.menu.InventoryMenuClientApi.registerHubEntry(
                    "habitrain_lottery:wardrobe", label1, (mc, parent) -> {});
            com.habitrain.core.api.client.menu.InventoryMenuClientApi.registerHubEntry(
                    "addon:custom", net.minecraft.network.chat.Component.literal("Custom"), (mc, parent) -> {}, () -> false);
            assertEquals(2, com.habitrain.core.api.client.menu.InventoryMenuClientApi.hubEntries().size());

            // Re-registering the same id updates in place without duplicating or reordering
            com.habitrain.core.api.client.menu.InventoryMenuClientApi.registerHubEntry(
                    "habitrain_lottery:wardrobe", label2, (mc, parent) -> {});
            var entries = com.habitrain.core.api.client.menu.InventoryMenuClientApi.hubEntries();
            assertEquals(2, entries.size());
            assertEquals("habitrain_lottery:wardrobe", entries.get(0).id());
            assertEquals(label2, entries.get(0).label());
            assertFalse(entries.get(1).visible().getAsBoolean());

            assertTrue(com.habitrain.core.api.client.menu.InventoryMenuClientApi.unregisterHubEntry("addon:custom"));
            assertEquals(1, com.habitrain.core.api.client.menu.InventoryMenuClientApi.hubEntries().size());
        } finally {
            com.habitrain.core.api.client.menu.InventoryMenuClientApi.clearAllForTests();
        }
    }

    @Test
    void hubMapRotationEntryIsRestoredAfterMapIntroductionWhenUpstreamOmitsIt() {
        List<io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry> entries = new ArrayList<>();
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.introduction"), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.map_introduction"), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.records"), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.skin_manage"), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.backpack"), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.habitrain_core.task_settings")
                        .withStyle(net.minecraft.ChatFormatting.RED), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.game_menu")
                        .withStyle(net.minecraft.ChatFormatting.RED), b -> {}));
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.roster")
                        .withStyle(net.minecraft.ChatFormatting.RED), b -> {}));

        var invoked = new java.util.concurrent.atomic.AtomicInteger();
        InventoryMenuEntryPatcher.ensureMapRotationEntry(entries, b -> invoked.incrementAndGet());

        assertEquals(9, entries.size());
        var restored = entries.get(2);
        assertEquals(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, TicketInventoryLayer.keyOf(restored.label()));
        assertEquals(
                net.minecraft.network.chat.TextColor.fromLegacyFormat(net.minecraft.ChatFormatting.RED),
                restored.label().getStyle().getColor());
        assertTrue(TicketInventoryLayer.isRestricted(restored.label()));
        assertEquals(WireModels.Icon.TURNTABLE, TicketInventoryLayer.iconFor(InventoryMenuEntryPatcher.MAP_ROTATION_KEY));
        assertEquals(StampArt.TEAL, TicketInventoryLayer.inkFor(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, 0));
        restored.action().onPress(null);
        assertEquals(1, invoked.get());

        // Calling again replaces in place without duplicating.
        InventoryMenuEntryPatcher.ensureMapRotationEntry(entries, b -> invoked.addAndGet(10));
        assertEquals(9, entries.size());
        assertEquals(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, TicketInventoryLayer.keyOf(entries.get(2).label()));
        entries.get(2).action().onPress(null);
        assertEquals(11, invoked.get());

        // Stamp sorting places the restored map_rotation at the right end of the top row.
        List<String> keys = new ArrayList<>();
        for (var entry : entries) keys.add(TicketInventoryLayer.keyOf(entry.label()));
        keys.add(TicketPerformanceButton.KEY);
        TicketUiGeometry.sortStampRows(keys, 12,
                key -> TicketInventoryLayer.isRestricted(net.minecraft.network.chat.Component.translatable(key))
                        || InventoryMenuEntryPatcher.GAME_MENU_KEY.equals(key));
        assertEquals(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, keys.get(4));
    }

    @Test
    void hubMapRotationInsertFallsBackBeforeRecordsOrSettingsWhenMapIntroMissing() {
        List<io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry> withRecords = new ArrayList<>();
        withRecords.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.introduction"), b -> {}));
        withRecords.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.records"), b -> {}));
        InventoryMenuEntryPatcher.ensureMapRotationEntry(withRecords, b -> {});
        assertEquals(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, TicketInventoryLayer.keyOf(withRecords.get(1).label()));

        List<io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry> withSettingsOnly = new ArrayList<>();
        withSettingsOnly.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.introduction"), b -> {}));
        withSettingsOnly.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.mod_settings"), b -> {}));
        InventoryMenuEntryPatcher.ensureMapRotationEntry(withSettingsOnly, b -> {});
        assertEquals(InventoryMenuEntryPatcher.MAP_ROTATION_KEY,
                TicketInventoryLayer.keyOf(withSettingsOnly.get(1).label()));
    }

    @Test
    void mapRotationRemovalAndLockRespectMenuGateIndependentlyOfOp2TaskSettings() {
        List<io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry> entries = new ArrayList<>();
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable("screen.limited_inventory.menu.map_introduction"), b -> {}));
        InventoryMenuEntryPatcher.ensureMapRotationEntry(entries, b -> {});
        entries.add(new io.wifi.starrailexpress.client.gui.screen.ingame.GameMenuEntries.MenuEntry(
                net.minecraft.network.chat.Component.translatable(InventoryMenuEntryPatcher.TASK_SETTINGS_KEY)
                        .withStyle(net.minecraft.ChatFormatting.RED), b -> {}));
        assertEquals(3, entries.size());

        InventoryMenuEntryPatcher.removeMapRotationEntry(entries);
        assertEquals(2, entries.size());
        assertTrue(entries.stream().noneMatch(
                e -> InventoryMenuEntryPatcher.MAP_ROTATION_KEY.equals(TicketInventoryLayer.keyOf(e.label()))));

        // OP2 without MenuGate grant: map_rotation is locked, while task_settings and roster remain unlocked.
        assertTrue(TicketInventoryLayer.isLocked(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, true, true, false));
        assertFalse(TicketInventoryLayer.isLocked(InventoryMenuEntryPatcher.TASK_SETTINGS_KEY, true, true, false));
        assertFalse(TicketInventoryLayer.isLocked("screen.limited_inventory.menu.roster", true, true, false));
        // OP2 with MenuGate grant: map_rotation unlocks.
        assertFalse(TicketInventoryLayer.isLocked(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, true, true, true));
        // Non-OP2: all restricted stamps are locked.
        assertTrue(TicketInventoryLayer.isLocked(InventoryMenuEntryPatcher.MAP_ROTATION_KEY, true, false, false));
        assertTrue(TicketInventoryLayer.isLocked(InventoryMenuEntryPatcher.TASK_SETTINGS_KEY, true, false, false));
    }

    @Test
    void scale4UsesSingleStampColumnAndPuaCoinGlyphIsNotMisclassifiedAsCjk() {
        assertEquals(1, TicketUiGeometry.trayColumns(480, 1.0f),
                "GUI Scale 4 (480x270) must use 1 stamp column to avoid colliding with central scrollable ShopBox");
        assertEquals(2, TicketUiGeometry.trayColumns(640, 1.34f),
                "GUI Scale 3 (640x360) should allow 2 stamp columns when horizontal budget permits");
        assertFalse(TicketArt.hasWideCjkGlyph("-100\uE781"),
                "PUA coin glyph \\uE781 must not be misclassified as wide CJK unifont");
        assertTrue(TicketArt.hasWideCjkGlyph("10 席"),
                "Real CJK ideographs must use CJK crisp scaling");
    }

    @Test
    void carryOnSlotFramesStayInsideRackAndRenderDuringTicketEntranceRotation() throws Exception {
        for (float scale : new float[] {0.75f, 1.0f, 1.25f, 4.0f / 3.0f, 1.5f, 1.6f}) {
            int ticketX = 80;
            int ticketY = 40;
            float rackLeft = ticketX + 26.0f * scale;
            float rackRight = ticketX + 210.0f * scale;
            float rackTop = ticketY + 123.0f * scale;
            float rackBottom = ticketY + 145.0f * scale;
            float pad = 1.0f * scale;
            float size = 16.0f * scale;
            int prevX = Integer.MIN_VALUE;
            for (int i = 0; i < 9; i++) {
                int x = TicketInventoryLayer.slotFrameX(ticketX, i, scale);
                int y = TicketInventoryLayer.slotFrameY(ticketY, scale);
                assertTrue(x > prevX, "Slot frames must advance left-to-right");
                assertTrue(x - pad >= rackLeft - 0.51f && x + size + pad <= rackRight + 0.51f,
                        "Slot " + i + " exceeded carry-on rack horizontally at scale " + scale);
                assertTrue(y - pad >= rackTop - 0.51f && y + size + pad <= rackBottom + 0.51f,
                        "Slot " + i + " exceeded carry-on rack vertically at scale " + scale);
                prevX = x;
            }
        }

        java.nio.file.Path layerSource = java.nio.file.Path.of(
                "src/main/java/com/habitrain/core/client/gui/TicketInventoryLayer.java");
        if (java.nio.file.Files.isRegularFile(layerSource)) {
            String src = java.nio.file.Files.readString(layerSource, java.nio.charset.StandardCharsets.UTF_8);
            int start = src.indexOf("private void drawSlotFrames(");
            assertTrue(start > 0, "drawSlotFrames must exist");
            int end = src.indexOf("private void updateParticipation(", start);
            assertTrue(end > start, "updateParticipation boundary must follow drawSlotFrames");
            String body = src.substring(start, end);
            assertFalse(body.contains("if (ticketRot != 0.0f) {\n            return;"),
                    "drawSlotFrames must not suppress carry-on slot frames during entrance rotation");
            assertTrue(body.contains("Axis.ZP.rotationDegrees(ticketRot)"),
                    "drawSlotFrames must rotate around the ticket center in lockstep with drawTicket");
            assertTrue(body.contains("boolean hover = settled &&"),
                    "drawSlotFrames must only highlight hover after entrance rotation settles");
        }
    }

    @Test
    void waitingStatusCapsuleUsesSettledCeilingAndSmoothFadeIn() throws Exception {
        // Compact viewports (1080p Scale 4, 1080p windowed Scale 3, 720p Scale 3, 900p Scale 3)
        // must immediately resolve to single-row from settled geometry without waiting for ticketY to finish rising.
        int[][] compactCases = {
                {480, 270, 4},
                {640, 336, 3},
                {427, 240, 3},
                {533, 300, 3}
        };
        for (int[] c : compactCases) {
            float scale = TicketUiGeometry.scale(c[0], c[1], c[2], 1.6f);
            float centerY = (float) (Math.round(c[1] / 2.0 * c[2]) / (double) c[2]);
            float ceiling = TicketInventoryLayer.waitingStatusCeiling(centerY, scale);
            assertTrue(TicketInventoryLayer.isWaitingStatusCompactSingleRow(ceiling, false),
                    "Expected compact single-row waiting capsule at " + c[0] + "x" + c[1] + " @" + c[2]
                            + " (ceiling=" + ceiling + ")");
            assertFalse(TicketInventoryLayer.isWaitingStatusCompactSingleRow(ceiling, true),
                    "Auto-start line must keep multi-row mode");
        }

        // Tall viewports retain the 2-row layout consistently from frame 0.
        float tallScale = TicketUiGeometry.scale(960, 540, 2, 1.6f);
        float tallCeiling = TicketInventoryLayer.waitingStatusCeiling(270.0f, tallScale);
        assertFalse(TicketInventoryLayer.isWaitingStatusCompactSingleRow(tallCeiling, false),
                "Tall viewport should keep 2-row layout (ceiling=" + tallCeiling + ")");

        // Smoothstep fade-in from 0 -> 1 on first open (no pop, monotonic, settles to 1.0).
        long open = 10_000L;
        assertEquals(0.0f, TicketInventoryLayer.waitingStatusAlpha(open, -1L, -1L, 1.0f), 1e-6f);
        assertEquals(0.0f, TicketInventoryLayer.waitingStatusAlpha(open, open, -1L, 1.0f), 1e-6f);
        assertEquals(0.0f, TicketInventoryLayer.waitingStatusAlpha(open + 60L, open, -1L, 1.0f), 1e-6f);
        float prev = 0.0f;
        for (long dt = 60L; dt <= 400L; dt += 16L) {
            float a = TicketInventoryLayer.waitingStatusAlpha(open + dt, open, -1L, 1.0f);
            assertTrue(a >= prev - 1e-6f && a <= 1.0f, "Fade-in must be monotonic in [0,1]");
            prev = a;
        }
        assertEquals(0.5f, TicketInventoryLayer.waitingStatusAlpha(open + 220L, open, -1L, 1.0f), 1e-4f);
        assertEquals(1.0f, TicketInventoryLayer.waitingStatusAlpha(open + 380L, open, -1L, 1.0f), 1e-6f);

        // Reentry also fades cleanly from 0 -> 1 instead of popping in at 0.35.
        long reentry = open + 2_000L;
        assertEquals(0.0f, TicketInventoryLayer.waitingStatusAlpha(reentry, open, reentry, 1.0f), 1e-6f);
        assertEquals(0.5f, TicketInventoryLayer.waitingStatusAlpha(reentry + 110L, open, reentry, 1.0f), 1e-4f);
        assertEquals(1.0f, TicketInventoryLayer.waitingStatusAlpha(reentry + 220L, open, reentry, 1.0f), 1e-6f);

        // Lightweight / reduced-motion static mode renders immediately at full opacity.
        assertEquals(1.0f, TicketInventoryLayer.waitingStatusAlpha(open, open, -1L, 0.0f), 1e-6f);

        java.nio.file.Path layerSource = java.nio.file.Path.of(
                "src/main/java/com/habitrain/core/client/gui/TicketInventoryLayer.java");
        if (java.nio.file.Files.isRegularFile(layerSource)) {
            String src = java.nio.file.Files.readString(layerSource, java.nio.charset.StandardCharsets.UTF_8);
            int start = src.indexOf("private void drawWaitingStatusCapsule(");
            assertTrue(start > 0, "drawWaitingStatusCapsule must exist");
            int end = src.indexOf("private static void drawShadowedScaledText(", start);
            assertTrue(end > start, "drawShadowedScaledText must follow drawWaitingStatusCapsule");
            String body = src.substring(start, end);
            assertTrue(body.contains("waitingStatusCeiling(centerY, k)"),
                    "drawWaitingStatusCapsule must solve ceiling from settled centerY, not animated ticketY");
            assertFalse(body.contains("ticketY"),
                    "drawWaitingStatusCapsule must not read animated ticketY");
            assertTrue(body.contains("waitingStatusAlpha(now, openedAt, reentryAt, motionScale)"),
                    "drawWaitingStatusCapsule must use dedicated fade-in alpha");
            assertTrue(src.contains("OptimizedTextRenderer.INSTANCE.markTickDirty()"),
                    "TicketInventoryLayer must invalidate OptimizedTextRenderer cache when occupyingScreen flips");
        }
    }
}
