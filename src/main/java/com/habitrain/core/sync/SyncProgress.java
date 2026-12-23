package com.habitrain.core.sync;

import com.habitrain.core.api.PlayerSyncApi.*;
import java.util.Optional;

/** Each configuration owns its publication slot. A cancelled worker can only update its old slot. */
final class SyncProgress {
    private volatile Snapshot current;

    SyncProgress(SyncSettings.Options options, Status initial) {
        var groups = new Groups(options.vanilla(), options.sre(), options.lottery(), options.matches(), options.extras());
        current = new Snapshot(Mode.valueOf(options.mode().name()), initial, options.seconds(), groups, Optional.empty());
    }

    Snapshot snapshot() { return current; }

    void transition(Status status) {
        var previous = current;
        current = new Snapshot(previous.mode(), status, previous.intervalSeconds(), previous.groups(), previous.lastExchange());
    }

    void complete(SyncEngine.Result result, long completedAt) {
        var previous = current;
        Route route = switch (result.route()) {
            case "relay" -> Route.RELAY;
            case "peer" -> Route.PEER;
            default -> throw new IllegalArgumentException("Unknown sync route");
        };
        var exchange = new Exchange(route, completedAt, result.uploaded(), result.applied(), result.deferred(), result.errors());
        current = new Snapshot(previous.mode(), Status.valueOf(route.name()), previous.intervalSeconds(),
                previous.groups(), Optional.of(exchange));
    }
}
