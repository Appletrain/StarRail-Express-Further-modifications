package com.habitrain.core.api;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/**
 * Fabric entrypoint for one versioned collection of persistent JSON objects.
 * Discovery runs on a worker and returns modification times in epoch milliseconds.
 * Reads, guards and writes run on the server thread, with the player offline.
 * Use null for a missing record. Throw on unavailable or damaged storage.
 * Implementations must reject invalid data, commit durably and invalidate their caches.
 */
public interface PlayerSyncProvider {
    String ENTRYPOINT = "habitrain_core:player_sync";
    String id();
    Map<UUID, Long> discover(Path world) throws IOException;
    default boolean ready(UUID id) { return true; }
    /** A retained history can prune records without reimporting them on every poll. */
    default boolean history() { return false; }
    record Snapshot(long modified, String json) {}
    Snapshot read(Path world, UUID id) throws IOException;
    /** A provider with independent sections can retain an older section missing from the winner. */
    default boolean partial() { return false; }
    /** Combine disjoint sections, preserving the winner's values for overlapping fields. */
    default String reconcile(String winner, String older) throws IOException { return winner; }
    /** Worker-safe. A removed preference can be represented by a durable reset. */
    default Snapshot reset(Path world, UUID id) throws IOException { return null; }
    void write(Path world, UUID id, String json) throws IOException;
}
