package com.habitrain.core.role.snapshot;

import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.role.extension.RoleRuntimeOverlayApplier;
import com.habitrain.core.role.config.RoleManifestService;
import io.wifi.starrailexpress.api.registry.RolePacks;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Holds the compiled role snapshots and drives {@code NEXT_ROUND} activation.
 *
 * <p>Four slots: {@code lobby} prepares the next round, {@code round} is fixed at start,
 * {@code settlement} retains the ended round and {@code pending} holds a queued
 * configuration change. {@link #current()}
 * returns the round snapshot while a round is live, the just-ended settlement
 * snapshot until pending is promoted, otherwise the lobby snapshot.
 * {@link #lastEnded()} exposes the settlement slot for settlement readers.
 * {@link #activatePending()} promotes the pending snapshot to the lobby on the
 * next round boundary.
 */
public final class RoleSnapshotManager {

    public static final RoleSnapshotManager INSTANCE = new RoleSnapshotManager();
    private static final Logger LOGGER = LoggerFactory.getLogger("RoleSnapshotManager");

    private volatile @Nullable RoleSnapshot lobby;
    private volatile @Nullable RoleSnapshot round;
    private volatile @Nullable RoleSnapshot pending;
    /** Held after {@link #endRound()} so settlement still reads the ended catalog. */
    private volatile @Nullable RoleSnapshot settlement;
    private boolean activatePendingScheduled;
    private volatile long catalogRevision;

    private RoleSnapshotManager() {}

    /** Sets the prepared lobby snapshot (compiled at server start / config load). */
    public synchronized void setLobby(RoleSnapshot snapshot) {
        if (round != null || settlement != null) {
            queuePending(snapshot);
            return;
        }
        RoleRuntimeOverlayApplier.activate(snapshot);
        RoleSnapshotArchive.INSTANCE.put(snapshot);
        this.catalogRevision = RolePacks.revision();
        this.lobby = snapshot;
        this.pending = null;
        LOGGER.info("Lobby snapshot set: {}", snapshot.id());
    }

    public long catalogRevision() { return catalogRevision; }

    public void sendSnapshot(ServerPlayer player, CustomPacketPayload payload) {
        RolePacks.sendSnapshot(player, payload);
    }

    /** When retrying an uncommitted pack, compile against that candidate, never the old lobby. */
    public boolean retryCatalogIfPending() {
        if (round != null || settlement != null || !RolePacks.hasPending()) return false;
        RolePacks.promote();
        return true;
    }

    /** Fixes the round snapshot from the current lobby (called at round start). */
    public synchronized void beginRound() {
        if (round != null) return;
        activatePendingScheduled = false;
        boolean promoted = promoteBoundary();
        this.settlement = null;
        this.round = lobby;
        if (promoted) RoleManifestService.clearRoundManifest();
        RoleManifestService.freezeRoundManifestIfNeeded();
        LOGGER.info("Round snapshot fixed: {}", round == null ? "none" : round.id());
    }

    /** Queues a snapshot compiled from a mid-round config change (activates NEXT_ROUND). */
    public synchronized void queuePending(RoleSnapshot snapshot) {
        this.pending = snapshot;
        RoleSnapshotArchive.INSTANCE.put(snapshot);
        // Deliberately NOT applied now: mid-round gameplay changes take effect
        // NEXT_ROUND via activatePending().
        LOGGER.info("Pending snapshot queued: {}", snapshot.id());
    }

    /** Promotes the pending snapshot to the lobby (called at the next round boundary). */
    public synchronized void activatePending() {
        promoteBoundary();
    }

    private boolean promoteBoundary() {
        if (round != null) return false;
        var previous = settlement;
        this.settlement = null;
        try {
            if (RolePacks.hasPending()) {
                // The candidate rebuild includes the latest config. Never activate a
                // pending snapshot compiled against the previous native catalog first.
                if (!RolePacks.promoteForBoundary()) {
                    settlement = previous;
                    return false;
                }
            } else if (pending != null) {
                setLobby(pending);
            }
            RoleManifestService.clearRoundManifest();
            return true;
        } catch (RuntimeException failure) {
            settlement = previous;
            LOGGER.error("Keeping the previous lobby after role activation failure", failure);
            return false;
        }
    }

    /**
     * Marks {@link #activatePending()} to run once on the next server tick so later
     * {@code OnGameEnd} listeners still see the just-ended catalog.
     */
    public synchronized void scheduleActivatePendingNextTick() {
        this.activatePendingScheduled = true;
    }

    /**
     * Consumes a scheduled pending activation. Returns {@code true} when an
     * activation ran (callers should re-broadcast lobby snapshot/manifest).
     */
    public synchronized boolean tickActivatePendingIfDue() {
        if (!activatePendingScheduled) {
            return false;
        }
        activatePendingScheduled = false;
        return promoteBoundary();
    }

    /** Clears the round snapshot (called at round end). */
    public synchronized void endRound() {
        com.habitrain.core.role.config.RoleManifestService.freezeRoundManifestIfNeeded();
        this.settlement = this.round != null ? this.round : this.lobby;
        this.round = null;
    }

    /** The snapshot to read from now: the round snapshot if live, else settlement, else lobby. */
    public @Nullable RoleSnapshot current() {
        if (round != null) {
            return round;
        }
        if (settlement != null) {
            return settlement;
        }
        return lobby;
    }

    public @Nullable RoleSnapshot lobby() {
        return lobby;
    }

    public @Nullable RoleSnapshot round() {
        return round;
    }

    public @Nullable RoleSnapshot pending() {
        return pending;
    }

    /** The just-ended settlement snapshot, or {@code null} when none is held. */
    public @Nullable RoleSnapshot lastEnded() {
        return settlement;
    }

    /** Clears every slot. Used by unit tests so a leftover lobby cannot leak. */
    public synchronized void clear() {
        this.lobby = null;
        this.catalogRevision = 0;
        this.round = null;
        this.pending = null;
        this.settlement = null;
        this.activatePendingScheduled = false;
        com.habitrain.core.role.config.RoleManifestService.clearRoundManifest();
    }
}
