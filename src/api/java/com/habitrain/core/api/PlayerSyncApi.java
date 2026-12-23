package com.habitrain.core.api;

import com.habitrain.core.api.spi.CoreSpi;
import net.minecraft.server.MinecraftServer;
import java.util.Optional;

/** Read-only local sync telemetry. Available since API 2.7 (player.sync.status). */
public final class PlayerSyncApi {
    private PlayerSyncApi() {}

    public enum Mode { OFF, AUTO, RELAY, PEER }
    public enum Status { OFF, SETUP, BUSY, RELAY, PEER, ERROR }
    public enum Route { RELAY, PEER }

    /** Configured switches, including when the service is off. */
    public record Groups(boolean vanilla, boolean sre, boolean lottery, boolean matches, boolean extras) {}

    /** Counts refer to records. Completed exchanges can include deferred or failed records.
     * Only relay uploads are counted. */
    public record Exchange(Route route, long completedAtEpochMs, int uploaded, int applied, int deferred, int errors) {}

    /** Last exchange is retained while busy or retrying, cleared on configuration changes. */
    public record Snapshot(Mode mode, Status status, int intervalSeconds, Groups groups, Optional<Exchange> lastExchange) {}

    /** No I/O or synchronization request. Empty outside the given dedicated server's lifetime,
     * or if the bridge is unavailable. A disabled dedicated server returns status OFF. */
    public static Optional<Snapshot> snapshot(MinecraftServer server) {
        if (server == null || !CoreApi.supports("player.sync.status")) return Optional.empty();
        return CoreSpi.playerSync().snapshot(server);
    }
}
