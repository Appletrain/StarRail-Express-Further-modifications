package com.habitrain.core.client.gui;

import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Tier;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * Pure decision policy for {@link ApplePassengerManifestView} data caching and immediate permission invalidation.
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li>Same-tick render frames reuse cached roster entries with zero list rebuilds while animations still draw per frame;</li>
 *   <li>Filter tab or search query changes only re-run filtering over cached entries;</li>
 *   <li>Revival, round exit, possession target switch, or global tier downgrade ({@code FULL -> SCOPED})
 *       immediately clears/refreshes the view without waiting for the next client tick.</li>
 * </ul>
 */
public final class PassengerManifestCachePolicy {

    private PassengerManifestCachePolicy() {
    }

    public enum RefreshAction {
        /** Cached roster and filtered list remain valid. */
        NONE,
        /** Only search query or filter tab changed; re-filter cached entries without re-collecting/sorting. */
        REFILTER_ONLY,
        /** Rebuild roster and filtered list from live state or showcase override. */
        FULL_REBUILD,
        /** Immediately clear stale view before rebuilding (permission downgrade, viewer switch, or showcase switch). */
        CLEAR_AND_REBUILD,
        /** Takeover revoked (revived, round ended, creative, drone FPV, etc.); clear view and do not populate. */
        CLEAR_ONLY
    }

    public record Decision(
            RefreshAction action,
            boolean permissionRevokedOrDowngraded,
            boolean clearOldViewFirst
    ) {
        public static final Decision NONE = new Decision(RefreshAction.NONE, false, false);
        public static final Decision REFILTER_ONLY = new Decision(RefreshAction.REFILTER_ONLY, false, false);
        public static final Decision FULL_REBUILD = new Decision(RefreshAction.FULL_REBUILD, false, false);
        public static final Decision CLEAR_ONLY = new Decision(RefreshAction.CLEAR_ONLY, true, true);
        public static final Decision CLEAR_AND_REBUILD_DOWNGRADE =
                new Decision(RefreshAction.CLEAR_AND_REBUILD, true, true);
        public static final Decision CLEAR_AND_REBUILD_RESET =
                new Decision(RefreshAction.CLEAR_AND_REBUILD, false, true);
    }

    public static Decision decide(
            boolean hasCachedData,
            boolean showcaseMode,
            boolean showcaseChanged,
            @Nullable ViewerContext prevViewer,
            @Nullable ViewerContext nextViewer,
            @Nullable UUID prevPossessedUuid,
            @Nullable UUID nextPossessedUuid,
            long prevTickEpoch,
            long currentTickEpoch,
            boolean liveFingerprintChanged,
            boolean filterOrSearchDirty
    ) {
        if (!showcaseMode) {
            if (!PassengerRoleVisibilityPolicy.shouldTakeOverTab(nextViewer)) {
                return Decision.CLEAR_ONLY;
            }
            Tier prevTier = prevViewer == null ? null : PassengerRoleVisibilityPolicy.evaluateGlobalTier(prevViewer);
            Tier nextTier = PassengerRoleVisibilityPolicy.evaluateGlobalTier(nextViewer);
            boolean downgraded = prevTier == Tier.FULL_MANIFEST_VISIBLE && nextTier != Tier.FULL_MANIFEST_VISIBLE;
            boolean selfChanged = prevViewer != null
                    && !Objects.equals(prevViewer.selfUuid(), nextViewer.selfUuid());
            if (downgraded || selfChanged) {
                return Decision.CLEAR_AND_REBUILD_DOWNGRADE;
            }
        }
        if (showcaseChanged) {
            return Decision.CLEAR_AND_REBUILD_RESET;
        }
        if (!hasCachedData) {
            return Decision.FULL_REBUILD;
        }
        if (!Objects.equals(prevViewer, nextViewer) || !Objects.equals(prevPossessedUuid, nextPossessedUuid)) {
            return Decision.FULL_REBUILD;
        }
        if (!showcaseMode && currentTickEpoch != prevTickEpoch && liveFingerprintChanged) {
            return Decision.FULL_REBUILD;
        }
        if (filterOrSearchDirty) {
            return Decision.REFILTER_ONLY;
        }
        return Decision.NONE;
    }
}
