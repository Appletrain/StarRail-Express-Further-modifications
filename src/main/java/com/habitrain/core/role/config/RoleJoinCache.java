package com.habitrain.core.role.config;

import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.api.role.v3.action.RoleActionApi;
import com.habitrain.core.api.role.v3.capability.RoleCapabilityApi;
import com.habitrain.core.api.role.v3.state.RoleStateApi;
import com.habitrain.core.game.sre.match.ServerMatchContext;
import com.habitrain.core.network.RoleSnapshotPayload;
import com.habitrain.core.role.extension.ManagedRoleEntry;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import com.habitrain.core.role.state.RuntimeRoleServer;
import io.wifi.starrailexpress.api.registry.RolePackView;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Only the immutable public role projection is shared, never a connection's catalog pairing,
 * permissions, player state or handshake result. Server thread only, discarded at tick end.
 */
public final class RoleJoinCache {
    private RoleJoinCache() {}

    record Scope(UUID server, int tick, long packRevision, long configRevision,
                 RoleSnapshot lobby, RoleSnapshot round, RoleSnapshot settlement, RoleSnapshot pending,
                 List<ManagedRoleEntry<?>> entries) {
        boolean matches(Scope other) {
            return other != null && server.equals(other.server) && tick == other.tick
                    && packRevision == other.packRevision && configRevision == other.configRevision
                    && lobby == other.lobby && round == other.round && settlement == other.settlement
                    && pending == other.pending && entries == other.entries;
        }
    }

    private record Cached(Scope scope, RoleSnapshotPayload projection) {}
    private static Cached cached;

    private static @Nullable Scope scope(ServerPlayer player) {
        var server = RuntimeRoleServer.INSTANCE.server();
        var slots = RoleSnapshotManager.INSTANCE;
        if (server == null || !server.isSameThread() || player.getServer() != server || slots.lobby() == null
                || !RoleActionApi.instance().isFrozen() || !RoleStateApi.instance().isFrozen()
                || !RoleCapabilityApi.instance().isFrozen()) return null;
        return new Scope(ServerMatchContext.GATE.snapshot().serverId(), server.getTickCount(),
                RolePackView.current().revision(), RoleExtensionConfigService.INSTANCE.revision(),
                slots.lobby(), slots.round(), slots.lastEnded(), slots.pending(),
                RoleExtensionRegistry.INSTANCE.getCompiledEntries());
    }

    public static RoleSnapshotPayload snapshot(ServerPlayer player) {
        return snapshotFor(scope(player));
    }

    static RoleSnapshotPayload snapshotFor(@Nullable Scope key) {
        if (key == null) return RoleSnapshotService.build();
        if (cached == null || !key.matches(cached.scope())) {
            cached = new Cached(key, RoleSnapshotService.build());
        }
        return cached.projection();
    }

    public static RoleManifest manifest(ServerPlayer player) {
        return manifestFor(scope(player));
    }

    static RoleManifest manifestFor(@Nullable Scope key) {
        // A config change, hot reload or phase boundary may have occurred even within this tick.
        if (key == null || cached == null || !key.matches(cached.scope())) return RoleManifestService.build();
        return RoleManifestService.build(cached.projection());
    }

    public static void clear() {
        cached = null;
    }
}
