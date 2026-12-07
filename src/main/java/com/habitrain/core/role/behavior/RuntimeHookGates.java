package com.habitrain.core.role.behavior;

import com.habitrain.core.api.role.v2.RoleCatalogApi;
import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.RoleSnapshot;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Snapshot-backed {@link HookGates} bound by core at runtime. {@link
 * #presentInRound} reads the frozen round snapshot (never pending); {@link
 * #activeHolder} answers from a per-server-tick cache of online players' current
 * roles, so broadcasting over N role entries does not rescan M players per role
 * (fix-doc §11.4 cached query). A failed lookup is fail-closed: executing a
 * provider callback outside its known scope is more dangerous than omitting one
 * callback for the current event.
 */
public final class RuntimeHookGates implements HookGates {

    public static final RuntimeHookGates INSTANCE = new RuntimeHookGates();

    static {
        com.habitrain.core.task.ClearableHandlerRegistry.register(INSTANCE::invalidate);
    }

    private record LevelRoleCache(
            int tick,
            Set<RoleKey> activeRoles,
            java.util.Map<RoleKey, java.util.UUID> activeHolders,
            java.util.Map<RoleKey, java.util.List<java.util.UUID>> activeHoldersAll) {}

    private final java.util.concurrent.ConcurrentHashMap<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, LevelRoleCache> cachesByDim =
            new java.util.concurrent.ConcurrentHashMap<>(4);
    private final java.util.concurrent.atomic.AtomicLong invalidationGen = new java.util.concurrent.atomic.AtomicLong();
    private volatile long observedGen = 0L;

    private RuntimeHookGates() {}

    /** Invalidates the per-tick active-holder cache on mid-tick role changes. */
    public void invalidate() {
        invalidationGen.incrementAndGet();
        cachesByDim.clear();
    }

    @Override
    public boolean activeHolder(RoleKey role, @Nullable ServerLevel level) {
        if (level == null || level.getServer() == null || role == null) {
            return false;
        }
        LevelRoleCache cache = refreshActiveRoles(level);
        RoleKey canonical = canonicalize(role);
        return cache.activeRoles().contains(role) || cache.activeRoles().contains(canonical);
    }

    /** Rebuilds the dimension-scoped active-role view once per (dimension, server tick). */
    private LevelRoleCache refreshActiveRoles(ServerLevel level) {
        long gen = invalidationGen.get();
        if (gen != observedGen) {
            observedGen = gen;
            cachesByDim.clear();
        }
        int tick = level.getServer().getTickCount();
        var dim = level.dimension();
        LevelRoleCache existing = dim == null ? null : cachesByDim.get(dim);
        if (existing != null && existing.tick() == tick) {
            return existing;
        }
        Set<RoleKey> roles = new HashSet<>();
        java.util.Map<RoleKey, java.util.UUID> holders = new java.util.LinkedHashMap<>();
        java.util.Map<RoleKey, java.util.List<java.util.UUID>> holdersAll = new java.util.LinkedHashMap<>();
        try {
            java.util.List<ServerPlayer> candidates = level.players();
            SREGameWorldComponent levelGame = SREGameWorldComponent.KEY.get(level);
            if (levelGame != null) {
                for (ServerPlayer p : candidates) {
                    try {
                        SRERole r = levelGame.getRole(p);
                        if (r != null && r.identifier() != null) {
                            java.util.UUID playerId = p.getUUID();
                            RoleKey key = RoleKey.of(r.identifier());
                            RoleKey canonical = canonicalize(key);
                            roles.add(key);
                            roles.add(canonical);
                            holders.putIfAbsent(key, playerId);
                            holders.putIfAbsent(canonical, playerId);
                            holdersAll.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(playerId);
                            if (!canonical.equals(key)) {
                                holdersAll.computeIfAbsent(canonical, k -> new java.util.ArrayList<>()).add(playerId);
                            }
                        }
                    } catch (Throwable ignored) {
                        // one player's lookup failure must not hide other holders.
                    }
                }
            }
        } catch (Throwable t) {
            // Fail closed: leave the role set empty for this tick.
        }
        LevelRoleCache built = new LevelRoleCache(tick, roles, holders, holdersAll);
        if (dim != null) {
            cachesByDim.put(dim, built);
        }
        return built;
    }

    @Override
    public boolean presentInRound(RoleKey role, @Nullable ServerLevel level) {
        try {
            Optional<RoleSnapshot> snap = RoleCatalogApi.instance().currentSnapshot();
            RoleKey canonical = canonicalize(role);
            return snap.map(s -> s.isActive(role.location()) || s.isActive(canonical.location())).orElse(false);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public @Nullable ServerPlayer holder(RoleKey role, @Nullable ServerLevel level) {
        if (level == null || level.getServer() == null || role == null) return null;
        LevelRoleCache cache = refreshActiveRoles(level);
        java.util.UUID directId = cache.activeHolders().get(role);
        ServerPlayer direct = resolveLiveHolder(level, directId);
        if (direct != null) return direct;
        return resolveLiveHolder(level, cache.activeHolders().get(canonicalize(role)));
    }

    public java.util.List<ServerPlayer> holders(RoleKey role, @Nullable ServerLevel level) {
        if (level == null || level.getServer() == null || role == null) return java.util.List.of();
        LevelRoleCache cache = refreshActiveRoles(level);
        var list = cache.activeHoldersAll().get(role);
        if (list == null || list.isEmpty()) {
            list = cache.activeHoldersAll().get(canonicalize(role));
        }
        if (list == null || list.isEmpty()) return java.util.List.of();
        java.util.List<ServerPlayer> resolved = new java.util.ArrayList<>(list.size());
        for (java.util.UUID id : list) {
            ServerPlayer p = resolveLiveHolder(level, id);
            if (p != null) {
                resolved.add(p);
            }
        }
        return resolved.isEmpty() ? java.util.List.of() : java.util.List.copyOf(resolved);
    }

    private static @Nullable ServerPlayer resolveLiveHolder(ServerLevel level, @Nullable java.util.UUID id) {
        if (id == null || level.getServer() == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
        return p != null && p.serverLevel() == level ? p : null;
    }

    private static RoleKey canonicalize(RoleKey role) {
        if (role == null) return null;
        try {
            return RoleCatalogApi.instance().canonicalize(role.location());
        } catch (Throwable ignored) {
            return role;
        }
    }
}
