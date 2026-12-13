package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.ApplePassengerManifestView.PassengerEntry;
import com.habitrain.core.client.gui.ApplePassengerManifestView.ShowcaseOverride;
import com.habitrain.core.client.gui.PassengerManifestCachePolicy.Decision;
import com.habitrain.core.client.gui.PassengerManifestCachePolicy.RefreshAction;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.FilterTab;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.TargetAccess;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Tier;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S5-01 乘员舱单按变化/按 Tick 刷新与权限即时清除测试。
 */
class PassengerManifestCacheTest {

    private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_A = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_B = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static ViewerContext deadSpectator() {
        return new ViewerContext(
                SELF_ID, false, true, 0, true, true,
                true, true, false, false, false, true,
                false, false, false, false, false, false,
                false, false
        );
    }

    private static ViewerContext deadWithDeathPenalty() {
        return new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                true, true, false, false, false, true,
                true, false, false, false, false, false,
                false, false
        );
    }

    private static ViewerContext revivedAlive() {
        return new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                false, false, false, true, false, false,
                false, false, false, false, false, false,
                false, false
        );
    }

    @Test
    void policySkipsRebuildsOnSameTickAndUnchangedTicksButRefiltersOnFilterOrSearchChange() {
        ViewerContext viewer = deadSpectator();

        // Initial load -> FULL_REBUILD
        Decision first = PassengerManifestCachePolicy.decide(
                false, false, false, null, viewer, null, null, Long.MIN_VALUE, 10L, false, true);
        assertEquals(RefreshAction.FULL_REBUILD, first.action());

        // Same tick render frames -> NONE (0 rebuilds even at 300 FPS)
        Decision sameTick = PassengerManifestCachePolicy.decide(
                true, false, false, viewer, viewer, null, null, 10L, 10L, false, false);
        assertEquals(RefreshAction.NONE, sameTick.action());

        // Next tick with unchanged fingerprint -> NONE
        Decision nextTickStable = PassengerManifestCachePolicy.decide(
                true, false, false, viewer, viewer, null, null, 10L, 11L, false, false);
        assertEquals(RefreshAction.NONE, nextTickStable.action());

        // Filter tab or search query change -> REFILTER_ONLY (no roster collection or sorting)
        Decision filterOnly = PassengerManifestCachePolicy.decide(
                true, false, false, viewer, viewer, null, null, 11L, 11L, false, true);
        assertEquals(RefreshAction.REFILTER_ONLY, filterOnly.action());

        // Next tick with changed live roster fingerprint -> FULL_REBUILD
        Decision nextTickDirty = PassengerManifestCachePolicy.decide(
                true, false, false, viewer, viewer, null, null, 11L, 12L, true, false);
        assertEquals(RefreshAction.FULL_REBUILD, nextTickDirty.action());
    }

    @Test
    void policyImmediatelyClearsOnRevivalDowngradeAndRebuildsOnPossessionSwitchMidTick() {
        ViewerContext full = deadSpectator();
        ViewerContext scoped = deadWithDeathPenalty();
        ViewerContext revived = revivedAlive();

        // Revival -> CLEAR_ONLY immediately (even on same tick!)
        Decision onRevive = PassengerManifestCachePolicy.decide(
                true, false, false, full, revived, OTHER_A, null, 10L, 10L, false, false);
        assertEquals(RefreshAction.CLEAR_ONLY, onRevive.action());
        assertTrue(onRevive.permissionRevokedOrDowngraded());
        assertTrue(onRevive.clearOldViewFirst());

        // Global tier downgrade (FULL -> SCOPED via death penalty) -> CLEAR_AND_REBUILD immediately
        Decision onDowngrade = PassengerManifestCachePolicy.decide(
                true, false, false, full, scoped, null, null, 10L, 10L, false, false);
        assertEquals(RefreshAction.CLEAR_AND_REBUILD, onDowngrade.action());
        assertTrue(onDowngrade.permissionRevokedOrDowngraded());
        assertTrue(onDowngrade.clearOldViewFirst());

        // Possession target change (null -> OTHER_A, OTHER_A -> OTHER_B) -> immediate FULL_REBUILD even mid-tick
        Decision onPossessStart = PassengerManifestCachePolicy.decide(
                true, false, false, full, full, null, OTHER_A, 10L, 10L, false, false);
        assertEquals(RefreshAction.FULL_REBUILD, onPossessStart.action());

        Decision onPossessSwitch = PassengerManifestCachePolicy.decide(
                true, false, false, full, full, OTHER_A, OTHER_B, 10L, 10L, false, false);
        assertEquals(RefreshAction.FULL_REBUILD, onPossessSwitch.action());

        // Self UUID change (reconnect / account switch) -> CLEAR_AND_REBUILD
        ViewerContext otherSelf = new ViewerContext(
                OTHER_A, false, true, 0, true, true,
                true, true, false, false, false, true,
                false, false, false, false, false, false,
                false, false
        );
        Decision onSelfChange = PassengerManifestCachePolicy.decide(
                true, false, false, full, otherSelf, null, null, 10L, 10L, false, false);
        assertEquals(RefreshAction.CLEAR_AND_REBUILD, onSelfChange.action());
        assertTrue(onSelfChange.clearOldViewFirst());
    }

    @Test
    void fortyPlayerManifestViewReusesCacheAcrossFramesRefiltersWithoutFullRebuildAndWipesOnRevival() {
        ApplePassengerManifestView view = new ApplePassengerManifestView();
        ViewerContext viewer = deadSpectator();
        List<PassengerEntry> fortyPlayers = new ArrayList<>(40);
        for (int i = 0; i < 40; i++) {
            UUID id = i == 0 ? SELF_ID : new UUID(0L, 100L + i);
            boolean alive = i >= 15; // 25 alive, 15 eliminated
            fortyPlayers.add(new PassengerEntry(
                    id,
                    String.format("Passenger_%02d", i),
                    null,
                    25 + i,
                    i == 0,
                    alive,
                    false,
                    i == 16,
                    alive && i != 0,
                    TargetAccess.FULL,
                    null,
                    0,
                    null,
                    List.of(),
                    null
            ));
        }

        ShowcaseOverride showcase = new ShowcaseOverride(
                viewer, Tier.FULL_MANIFEST_VISIBLE, "04:30", false, "CLASSIC · EXPRESS", fortyPlayers);
        view.setShowcaseOverride(showcase);
        view.resetPerfStats();

        // Simulate 120 render frames across 20 ticks (6 frames per tick)
        for (int frame = 0; frame < 120; frame++) {
            long tickEpoch = frame / 6;
            view.refreshDataIfNeeded(null, viewer, tickEpoch);
        }

        ApplePassengerManifestView.PerfStats statsAfterSteady = view.perfStats();
        assertEquals(120L, statsAfterSteady.refreshRequests());
        assertEquals(1L, statsAfterSteady.fullRebuilds(), "Steady 40-player roster must rebuild only once across 120 frames");
        assertEquals(0L, statsAfterSteady.filterOnlyRebuilds());
        assertEquals(119L, statsAfterSteady.cacheHits());
        assertEquals(40, view.filteredEntries().size());

        // Switching filter tab only triggers REFILTER_ONLY (zero full rebuilds)
        view.setActiveFilter(FilterTab.ALIVE, false);
        view.refreshDataIfNeeded(null, viewer, 20L);
        assertEquals(1L, view.perfStats().fullRebuilds());
        assertEquals(1L, view.perfStats().filterOnlyRebuilds());
        assertEquals(25, view.filteredEntries().size());

        // Changing search query only triggers REFILTER_ONLY (zero full rebuilds)
        view.setSearchQuery("Passenger_2");
        view.refreshDataIfNeeded(null, viewer, 20L);
        assertEquals(1L, view.perfStats().fullRebuilds());
        assertEquals(2L, view.perfStats().filterOnlyRebuilds());
        assertEquals(10, view.filteredEntries().size()); // Passenger_20..29 (all alive)

        // Revocation (e.g. revival while Tab was open) immediately wipes cached roster and drops global tier
        view.setShowcaseOverride(null);
        view.refreshDataIfNeeded(null, revivedAlive(), 20L);
        assertFalse(view.hasCachedData(), "Revival must immediately wipe cached passenger entries");
        assertTrue(view.filteredEntries().isEmpty());
        assertEquals(Tier.SCOPED_VISIBLE, view.currentGlobalTier());
        assertTrue(view.perfStats().permissionClears() >= 1L);

        // Reset session state also wipes cached roster completely
        view.setShowcaseOverride(showcase);
        view.refreshDataIfNeeded(null, viewer, 21L);
        assertTrue(view.hasCachedData());
        view.resetSessionState();
        assertFalse(view.hasCachedData());
        assertTrue(view.filteredEntries().isEmpty());
    }
}
