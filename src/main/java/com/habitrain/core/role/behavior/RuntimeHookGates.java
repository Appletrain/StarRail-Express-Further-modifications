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
            int sreRoleEpoch,
            Set<RoleKey> activeRoles,
            java.util.Map<RoleKey, java.util.UUID> activeHolders,
            java.util.Map<RoleKey, java.util.List<java.util.UUID>> activeHoldersAll) {}

    private final java.util.concurrent.ConcurrentHashMap<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, LevelRoleCache> cachesByDim =
            new java.util.concurrent.ConcurrentHashMap<>(4);
    private final java.util.concurrent.ConcurrentHashMap<net.minecraft.resources.ResourceLocation, RoleKey> roleKeyById =
            new java.util.concurrent.ConcurrentHashMap<>(64);
    private final java.util.concurrent.ConcurrentHashMap<RoleKey, RoleKey> canonicalByKey =
            new java.util.concurrent.ConcurrentHashMap<>(64);
    private final java.util.concurrent.atomic.AtomicLong invalidationGen = new java.util.concurrent.atomic.AtomicLong();
    private volatile long observedGen = 0L;

    private RuntimeHookGates() {}

    /** Invalidates the per-tick active-holder cache on mid-tick role changes. */
    public void invalidate() {
        invalidationGen.incrementAndGet();
        cachesByDim.clear();
        roleKeyById.clear();
        canonicalByKey.clear();
    }

    @Override
    public boolean activeHolder(RoleKey role, @Nullable ServerLevel level) {
        if (level == null || level.getServer() == null || role == null) {
            return false;
        }
        LevelRoleCache cache = refreshActiveRoles(level);
        if (cache.activeRoles().contains(role)) {
            return true;
        }
        RoleKey canonical = canonicalize(role);
        return !canonical.equals(role) && cache.activeRoles().contains(canonical);
    }

    /** Rebuilds the dimension-scoped active-role view once per (dimension, server tick, SRE role epoch). */
    private LevelRoleCache refreshActiveRoles(ServerLevel level) {
        long gen = invalidationGen.get();
        if (gen != observedGen) {
            observedGen = gen;
            cachesByDim.clear();
        }
        int tick = level.getServer().getTickCount();
        int sreEpoch = currentSreEpoch();
        var dim = level.dimension();
        LevelRoleCache existing = dim == null ? null : cachesByDim.get(dim);
        if (existing != null && existing.tick() == tick && existing.sreRoleEpoch() == sreEpoch) {
            return existing;
        }
        Set<RoleKey> roles = null;
        java.util.Map<RoleKey, java.util.UUID> holders = null;
        java.util.Map<RoleKey, java.util.List<java.util.UUID>> holdersAll = null;
        try {
            java.util.List<ServerPlayer> candidates = level.players();
            if (!candidates.isEmpty()) {
                SREGameWorldComponent levelGame = SREGameWorldComponent.KEY.get(level);
                if (levelGame != null) {
                    for (int i = 0, n = candidates.size(); i < n; i++) {
                        ServerPlayer p = candidates.get(i);
                        try {
                            SRERole r = levelGame.getRole(p);
                            if (r != null && r.identifier() != null) {
                                if (roles == null) {
                                    roles = new HashSet<>();
                                    holders = new java.util.LinkedHashMap<>();
                                    holdersAll = new java.util.LinkedHashMap<>();
                                }
                                java.util.UUID playerId = p.getUUID();
                                RoleKey key = internRoleKey(r.identifier());
                                RoleKey canonical = canonicalize(key);
                                roles.add(key);
                                roles.add(canonical);
                                holders.putIfAbsent(key, playerId);
                                holders.putIfAbsent(canonical, playerId);
                                holdersAll.computeIfAbsent(key, k -> new java.util.ArrayList<>(2)).add(playerId);
                                if (!canonical.equals(key)) {
                                    holdersAll.computeIfAbsent(canonical, k -> new java.util.ArrayList<>(2)).add(playerId);
                                }
                            }
                        } catch (Throwable ignored) {
                            // one player's lookup failure must not hide other holders.
                        }
                    }
                }
            }
        } catch (Throwable t) {
            // Fail closed: leave the role set empty for this tick.
        }
        LevelRoleCache built = new LevelRoleCache(
                tick,
                sreEpoch,
                roles == null ? Set.of() : roles,
                holders == null ? java.util.Map.of() : holders,
                holdersAll == null ? java.util.Map.of() : holdersAll);
        if (dim != null) {
            cachesByDim.put(dim, built);
        }
        return built;
    }

    private static int currentSreEpoch() {
        try {
            return io.wifi.starrailexpress.util.CollisionRuntimeCache.currentEpoch();
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @Override
    public boolean presentInRound(RoleKey role, @Nullable ServerLevel level) {
        if (role == null) {
            return false;
        }
        try {
            Optional<RoleSnapshot> snap = RoleCatalogApi.instance().currentSnapshot();
            if (snap.isEmpty()) {
                return false;
            }
            RoleSnapshot s = snap.get();
            if (s.isActive(role.location())) {
                return true;
            }
            RoleKey canonical = canonicalize(role);
            return !canonical.equals(role) && s.isActive(canonical.location());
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
        RoleKey canonical = canonicalize(role);
        return canonical.equals(role) ? null : resolveLiveHolder(level, cache.activeHolders().get(canonical));
    }

    public java.util.List<ServerPlayer> holders(RoleKey role, @Nullable ServerLevel level) {
        if (level == null || level.getServer() == null || role == null) return java.util.List.of();
        LevelRoleCache cache = refreshActiveRoles(level);
        var list = cache.activeHoldersAll().get(role);
        if (list == null || list.isEmpty()) {
            RoleKey canonical = canonicalize(role);
            if (!canonical.equals(role)) {
                list = cache.activeHoldersAll().get(canonical);
            }
        }
        if (list == null || list.isEmpty()) return java.util.List.of();
        if (list.size() == 1) {
            ServerPlayer single = resolveLiveHolder(level, list.get(0));
            return single == null ? java.util.List.of() : java.util.List.of(single);
        }
        java.util.List<ServerPlayer> resolved = new java.util.ArrayList<>(list.size());
        for (int i = 0, n = list.size(); i < n; i++) {
            ServerPlayer p = resolveLiveHolder(level, list.get(i));
            if (p != null) {
                resolved.add(p);
            }
        }
        return resolved.isEmpty() ? java.util.List.of() : java.util.Collections.unmodifiableList(resolved);
    }

    private static @Nullable ServerPlayer resolveLiveHolder(ServerLevel level, @Nullable java.util.UUID id) {
        if (id == null || level.getServer() == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
        return p != null && p.serverLevel() == level ? p : null;
    }

    private RoleKey internRoleKey(net.minecraft.resources.ResourceLocation id) {
        RoleKey cached = roleKeyById.get(id);
        if (cached != null) return cached;
        RoleKey created = RoleKey.of(id);
        if (roleKeyById.size() < 256) {
            roleKeyById.putIfAbsent(id, created);
        }
        return created;
    }

    private RoleKey canonicalize(RoleKey role) {
        if (role == null) return null;
        RoleKey cached = canonicalByKey.get(role);
        if (cached != null) return cached;
        try {
            RoleKey resolved = RoleCatalogApi.instance().canonicalize(role.location());
            if (resolved != null && canonicalByKey.size() < 256) {
                canonicalByKey.putIfAbsent(role, resolved);
            }
            return resolved != null ? resolved : role;
        } catch (Throwable ignored) {
            return role;
        }
    }
}
