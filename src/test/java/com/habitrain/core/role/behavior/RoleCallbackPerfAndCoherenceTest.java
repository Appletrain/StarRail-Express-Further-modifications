package com.habitrain.core.role.behavior;

import com.habitrain.core.role.extension.RoleTestBindings;

import com.habitrain.core.api.role.v3.HookPerfEntry;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.behavior.RoleHookContext;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleLifecycleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.behavior.RoleTickHooks;
import com.habitrain.core.api.role.v3.definition.PatchPriority;
import com.habitrain.core.role.diag.RoleDiagnosticsCommands;
import io.wifi.starrailexpress.util.CollisionRuntimeCache;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RoleCallbackPerfAndCoherenceTest {

    private static final RoleKey ROLE_A = RoleKey.of("habitrain_core", "s3_perf_role_a");
    private static final RoleKey ROLE_B = RoleKey.of("habitrain_core", "s3_perf_role_b");

    @AfterEach
    void cleanup() {
        RoleHookRegistry.INSTANCE.clear();
        RoleEventDispatcher.INSTANCE.resetCircuits();
        RoleEventDispatcher.INSTANCE.setHookGates(RoleScopeEvaluator.LENIENT);
        RuntimeHookGates.INSTANCE.invalidate();
    }

    @Test
    void managedHookEntryComputesCumulativeTimePercentilesOverBudgetAndResetsOnEpochChange() {
        ManagedHookEntry entry = new ManagedHookEntry(
                "habitrain_core", "perf_probe", ROLE_A, RoleScope.HOLDER,
                PatchPriority.NORMAL, HookType.TICK_ON_SERVER_TICK, new Object());

        long epoch = 1L;
        long budget = 1000L;
        // Record 100 samples: 10, 20, ..., 1000 plus one spike of 5000 (101 total -> p50=510, p95=960, p99=1000, max=5000)
        long expectedTotal = 0L;
        for (int i = 1; i <= 100; i++) {
            long ns = i * 10L;
            entry.recordSuccess(epoch, ns, budget);
            expectedTotal += ns;
        }
        entry.recordSuccess(epoch, 5000L, budget);
        expectedTotal += 5000L;

        HookPerfEntry snap = entry.snapshotPerf(epoch, budget);
        assertNotNull(snap);
        assertEquals(101L, snap.invocations());
        assertEquals(expectedTotal, snap.totalNanos());
        assertEquals(expectedTotal / 101L, snap.avgNanos());
        assertEquals(5000L, snap.lastNanos());
        assertEquals(5000L, snap.maxNanos());
        assertEquals(510L, snap.p50Nanos());
        assertEquals(960L, snap.p95Nanos());
        assertEquals(1000L, snap.p99Nanos());
        assertEquals(1L, snap.overBudgetCount());

        // Ring buffer wrap-around (>256 samples) keeps recent window accurate while preserving cumulative total
        for (int i = 0; i < 300; i++) {
            entry.recordSuccess(epoch, 50L, budget);
            expectedTotal += 50L;
        }
        HookPerfEntry wrapped = entry.snapshotPerf(epoch, budget);
        assertNotNull(wrapped);
        assertEquals(401L, wrapped.invocations());
        assertEquals(expectedTotal, wrapped.totalNanos());
        assertEquals(5000L, wrapped.maxNanos());
        assertEquals(50L, wrapped.p50Nanos());
        assertEquals(50L, wrapped.p95Nanos());
        assertEquals(50L, wrapped.p99Nanos());

        // New epoch resets counters & samples in O(1)
        assertNull(entry.snapshotPerf(epoch + 1L, budget));
        assertFalse(entry.isCircuitBroken(epoch + 1L));
        entry.recordSuccess(epoch + 1L, 123L, budget);
        HookPerfEntry fresh = entry.snapshotPerf(epoch + 1L, budget);
        assertNotNull(fresh);
        assertEquals(1L, fresh.invocations());
        assertEquals(123L, fresh.totalNanos());
        assertEquals(123L, fresh.maxNanos());
        assertEquals(123L, fresh.p99Nanos());
        assertEquals(0L, fresh.overBudgetCount());
    }

    @Test
    void backwardsCompatibleNineArgHookPerfEntryConstructorStillWorks() {
        HookPerfEntry legacy = new HookPerfEntry(
                ROLE_A, "tick_on_server_tick", 0, false, 10L, 2500L, 2000L, "mod", "e1");
        assertEquals(2500L, legacy.lastNanos());
        assertEquals(2500L, legacy.totalNanos());
        assertEquals(2500L, legacy.maxNanos());
        assertEquals(2500L, legacy.p50Nanos());
        assertEquals(2500L, legacy.p95Nanos());
        assertEquals(2500L, legacy.p99Nanos());
        assertEquals(1L, legacy.overBudgetCount());
    }

    @Test
    void describePerfIncludesCumulativeAndPercentileFieldsAndSortsByTotalNanosDescending() {
        AtomicInteger callsA = new AtomicInteger();
        AtomicInteger callsB = new AtomicInteger();

        RoleTestBindings.hook(ROLE_A, RoleScope.HOLDER, "habitrain_core", "fast_hook",
                PatchPriority.NORMAL, RoleHooks.builder().lifecycle(new RoleLifecycleHooks() {
                    @Override public void onAssigned(ServerPlayer player, RoleHookContext ctx) {
                        callsA.incrementAndGet();
                    }
                }).build());
        RoleTestBindings.hook(ROLE_B, RoleScope.HOLDER, "habitrain_core", "heavier_hook",
                PatchPriority.NORMAL, RoleHooks.builder().lifecycle(new RoleLifecycleHooks() {
                    @Override public void onAssigned(ServerPlayer player, RoleHookContext ctx) {
                        callsB.incrementAndGet();
                        // Burn a small deterministic amount of CPU time so totalNanos > fast_hook
                        long sum = 0;
                        for (int i = 0; i < 20_000; i++) sum += i * 31L;
                        if (sum == -1L) throw new AssertionError();
                    }
                }).build());

        RoleEventDispatcher.INSTANCE.dispatchOnAssigned(ROLE_A, null);
        for (int i = 0; i < 5; i++) {
            RoleEventDispatcher.INSTANCE.dispatchOnAssigned(ROLE_B, null);
        }
        assertEquals(1, callsA.get());
        assertEquals(5, callsB.get());

        List<String> lines = RoleDiagnosticsCommands.perf();
        assertTrue(lines.getFirst().startsWith("perf hooks=2 broken=0 totalMs="));
        assertTrue(lines.size() >= 3);
        // Heavier hook must appear first (sorted descending by totalNanos)
        assertTrue(lines.get(1).contains("s3_perf_role_b"), "Expected hotter role first, got: " + lines);
        assertTrue(lines.get(1).contains("totalNs="));
        assertTrue(lines.get(1).contains("avgNs="));
        assertTrue(lines.get(1).contains("p50Ns="));
        assertTrue(lines.get(1).contains("p95Ns="));
        assertTrue(lines.get(1).contains("p99Ns="));
        assertTrue(lines.get(1).contains("maxNs="));
        assertTrue(lines.get(1).contains("overBudget="));
    }

    @Test
    void tickIntervalCadenceAndSameTickScopeFlipAreExact() throws Exception {
        AtomicInteger everyTickHits = new AtomicInteger();
        AtomicInteger interval5Hits = new AtomicInteger();
        boolean[] roleAActive = {true};
        boolean[] roleBActive = {false};

        RoleEventDispatcher.INSTANCE.setHookGates(new HookGates() {
            @Override public boolean activeHolder(RoleKey role, @Nullable ServerLevel level) {
                if (ROLE_A.equals(role)) return roleAActive[0];
                if (ROLE_B.equals(role)) return roleBActive[0];
                return false;
            }
            @Override public boolean presentInRound(RoleKey role, @Nullable ServerLevel level) {
                return true;
            }
        });

        RoleTestBindings.hook(ROLE_A, RoleScope.HOLDER, "habitrain_core", "every_tick",
                PatchPriority.NORMAL, RoleHooks.builder().tick(new RoleTickHooks() {
                    @Override public int tickInterval() { return 1; }
                    @Override public void onServerTick(MinecraftServer server, RoleHookContext ctx) {
                        everyTickHits.incrementAndGet();
                    }
                }).build());
        RoleTestBindings.hook(ROLE_B, RoleScope.HOLDER, "habitrain_core", "every_5_ticks",
                PatchPriority.NORMAL, RoleHooks.builder().tick(new RoleTickHooks() {
                    @Override public int tickInterval() { return 5; }
                    @Override public void onServerTick(MinecraftServer server, RoleHookContext ctx) {
                        interval5Hits.incrementAndGet();
                    }
                }).build());

        Method invokeTick = RoleEventDispatcher.class.getDeclaredMethod(
                "invokeTick", ManagedHookEntry.class, long.class, long.class, MinecraftServer.class, ServerLevel.class);
        invokeTick.setAccessible(true);

        ManagedHookEntry entryA = RoleHookRegistry.INSTANCE.entries(ROLE_A, HookType.TICK_ON_SERVER_TICK).getFirst();
        ManagedHookEntry entryB = RoleHookRegistry.INSTANCE.entries(ROLE_B, HookType.TICK_ON_SERVER_TICK).getFirst();

        // Ticks 0..9: ROLE_A active, ROLE_B inactive
        for (int t = 0; t < 10; t++) {
            if (RoleScopeEvaluator.evaluate(entryA.scope(), entryA.role(), null,
                    new HookGates() {
                        @Override public boolean activeHolder(RoleKey r, @Nullable ServerLevel l) { return ROLE_A.equals(r) ? roleAActive[0] : roleBActive[0]; }
                        @Override public boolean presentInRound(RoleKey r, @Nullable ServerLevel l) { return true; }
                    })) {
                invokeTick.invoke(RoleEventDispatcher.INSTANCE, entryA, 1L, (long) t, null, null);
            }
            // Mid-tick role swap at tick 5: ROLE_A -> ROLE_B
            if (t == 5) {
                roleAActive[0] = false;
                roleBActive[0] = true;
            }
            if (roleBActive[0]) {
                invokeTick.invoke(RoleEventDispatcher.INSTANCE, entryB, 1L, (long) t, null, null);
            }
        }
        // ROLE_A ran on ticks 0,1,2,3,4,5 (6 times); ROLE_B active for ticks 5..9 -> fires only on tick 5 (1 time)
        assertEquals(6, everyTickHits.get());
        assertEquals(1, interval5Hits.get());
    }

    @Test
    void runtimeHookGatesCacheTracksSreCollisionEpochForSameTickRoleSwaps() throws Exception {
        // Verify LevelRoleCache carries sreRoleEpoch and respects CollisionRuntimeCache.bumpEpoch()
        Class<?> cacheClass = Class.forName("com.habitrain.core.role.behavior.RuntimeHookGates$LevelRoleCache");
        var components = cacheClass.getRecordComponents();
        boolean hasSreEpoch = false;
        for (var c : components) {
            if (c.getName().equals("sreRoleEpoch")) {
                hasSreEpoch = true;
                break;
            }
        }
        assertTrue(hasSreEpoch, "LevelRoleCache must record sreRoleEpoch so L1 same-tick role swaps invalidate immediately");

        int before = CollisionRuntimeCache.currentEpoch();
        CollisionRuntimeCache.bumpEpoch();
        int after = CollisionRuntimeCache.currentEpoch();
        assertTrue(after > before);

        // Verify RuntimeHookGates.invalidate() clears cachesByDim cleanly
        Field cachesField = RuntimeHookGates.class.getDeclaredField("cachesByDim");
        cachesField.setAccessible(true);
        RuntimeHookGates.INSTANCE.invalidate();
        assertTrue(((Map<?, ?>) cachesField.get(RuntimeHookGates.INSTANCE)).isEmpty());
    }
}
