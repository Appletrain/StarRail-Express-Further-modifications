package com.habitrain.core;

import com.habitrain.core.role.extension.RoleTestBindings;

import com.habitrain.core.api.role.v3.HookPerfEntry;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.behavior.Decision;
import com.habitrain.core.api.role.v3.behavior.RoleCombatHooks;
import com.habitrain.core.api.role.v3.behavior.RoleHookContext;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleInteractionHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.definition.PatchPriority;
import com.habitrain.core.api.network.C2SRateLimiter;
import com.habitrain.core.network.replay.VisualTape;
import com.habitrain.core.role.behavior.RoleEventDispatcher;
import com.habitrain.core.role.behavior.RoleHookRegistry;
import com.habitrain.core.role.behavior.RoleScopeEvaluator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression & contract tests covering hot-path optimizations and critical edge-case fixes:
 * <ul>
 *   <li>{@link RoleEventDispatcher} inline epoch circuit breaker + {@code FailurePolicy.rethrowIfFatal}</li>
 *   <li>{@link VisualTape} reusable header scratch + early-abort HUD diff compression</li>
 *   <li>{@link C2SRateLimiter} lock-free partitioned CAS under multi-threaded contention</li>
 * </ul>
 */
class HotPathOptimizationRegressionTest {

    private static final RoleKey TEST_ROLE = RoleKey.of("habitrain_core", "hot_path_probe");

    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() throws Exception {
        Field lookup = RoleEventDispatcher.class.getDeclaredField("roleLookup");
        lookup.setAccessible(true);
        Method defaultLookup = RoleEventDispatcher.class.getDeclaredMethod("lookupCurrentRole", Player.class);
        defaultLookup.setAccessible(true);
        lookup.set(RoleEventDispatcher.INSTANCE, (Function<Player, Object>) p -> {
            try {
                return defaultLookup.invoke(null, p);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        RoleHookRegistry.INSTANCE.clear();
        RoleEventDispatcher.INSTANCE.resetCircuits();
        RoleEventDispatcher.INSTANCE.setHookGates(RoleScopeEvaluator.LENIENT);
        C2SRateLimiter.clearAll();
    }

    private static ServerPlayer allocatePlayer() throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (ServerPlayer) ((sun.misc.Unsafe) field.get(null)).allocateInstance(ServerPlayer.class);
    }

    @Test
    void inlineCircuitBreakerTripsAtThresholdResetsByEpochAndRethrowsFatalErrors() throws Exception {
        RoleEventDispatcher dispatcher = RoleEventDispatcher.INSTANCE;
        dispatcher.resetCircuits();
        dispatcher.setHookGates(RoleScopeEvaluator.LENIENT);
        ServerPlayer player = allocatePlayer();

        Class<?> lookupClass = Class.forName("com.habitrain.core.role.behavior.RoleEventDispatcher$CurrentRoleLookup");
        Method okMethod = lookupClass.getDeclaredMethod("ok", RoleKey.class);
        okMethod.setAccessible(true);
        Object fixedRoleLookup = okMethod.invoke(null, TEST_ROLE);

        Field lookup = RoleEventDispatcher.class.getDeclaredField("roleLookup");
        lookup.setAccessible(true);
        lookup.set(dispatcher, (Function<Player, Object>) p -> fixedRoleLookup);

        AtomicInteger calls = new AtomicInteger();
        RoleTestBindings.hook(TEST_ROLE, RoleScope.HOLDER, "habitrain_core", "flaky", PatchPriority.NORMAL,
                RoleHooks.builder().interaction(new RoleInteractionHooks() {
                    @Override
                    public InteractionResult attackEntity(ServerPlayer p, Entity e, InteractionHand hand, RoleHookContext ctx) {
                        int n = calls.incrementAndGet();
                        throw new IllegalStateException("boom-" + n);
                    }
                }).build());

        for (int i = 0; i < 8; i++) {
            assertEquals(InteractionResult.PASS, dispatcher.attackEntity(player, null, InteractionHand.MAIN_HAND));
        }
        // Threshold is 5 consecutive RuntimeExceptions; invocations 6..8 must short-circuit.
        assertEquals(5, calls.get());
        List<HookPerfEntry> perf = dispatcher.perf();
        assertEquals(1, perf.size());
        assertTrue(perf.getFirst().broken());
        assertEquals(5, perf.getFirst().failures());

        // Epoch reset clears circuit state in O(1) without unregistering hooks.
        dispatcher.resetCircuits();
        assertTrue(dispatcher.perf().isEmpty());
        assertEquals(InteractionResult.PASS, dispatcher.attackEntity(player, null, InteractionHand.MAIN_HAND));
        assertEquals(6, calls.get());

        // Fatal JVM Errors (e.g. OutOfMemoryError) MUST never be swallowed by invoke/invokeResult/invokeDecision.
        RoleHookRegistry.INSTANCE.clear();
        dispatcher.resetCircuits();
        RoleTestBindings.hook(TEST_ROLE, RoleScope.VICTIM, "habitrain_core", "fatal_oom", PatchPriority.NORMAL,
                RoleHooks.builder().combat(new RoleCombatHooks() {
                    @Override
                    public Decision allowDeathByKiller(ServerPlayer victim, ServerPlayer killer,
                                                       ResourceLocation reason, RoleHookContext context) {
                        throw new OutOfMemoryError("simulated fatal OOM");
                    }
                }).build());
        assertThrows(OutOfMemoryError.class,
                () -> dispatcher.allowDeathWithKiller(player, null, ResourceLocation.parse("sre:gun")));
    }

    @Test
    void visualTapeEarlyAbortDiffAndScratchHeaderRoundTripByteForByte() throws Exception {
        Method diffMethod = VisualTape.class.getDeclaredMethod("differenceIfSmaller", byte[].class, byte[].class);
        diffMethod.setAccessible(true);

        byte[] base = new byte[256];
        for (int i = 0; i < base.length; i++) {
            base[i] = (byte) (i * 31 + 7);
        }

        // 1) Identical frame -> 2-byte diff header
        byte[] sameDiff = (byte[]) diffMethod.invoke(null, base, base.clone());
        assertNotNull(sameDiff);
        assertEquals(2, sameDiff.length);
        assertArrayEquals(base, VisualTape.applyDifference(base, new DataInputStream(new ByteArrayInputStream(sameDiff))));

        // 2) Sparse 3-byte mutation -> compact diff reconstructed accurately
        byte[] sparse = base.clone();
        sparse[17] ^= 0x5A;
        sparse[18] ^= 0x3C;
        sparse[200] ^= 0x7F;
        byte[] sparseDiff = (byte[]) diffMethod.invoke(null, base, sparse);
        assertNotNull(sparseDiff);
        assertTrue(sparseDiff.length < sparse.length);
        assertArrayEquals(sparse, VisualTape.applyDifference(base, new DataInputStream(new ByteArrayInputStream(sparseDiff))));

        // 3) Alternating byte flip (every even index changed -> 128 runs * 5 bytes > 256 bytes) -> early abort returns null
        byte[] noisy = base.clone();
        for (int i = 0; i < noisy.length; i += 2) {
            noisy[i] ^= 0xFF;
        }
        assertNull(diffMethod.invoke(null, base, noisy));

        // 4) Full Builder stream encode/compress/decode round-trip
        UUID player = UUID.randomUUID();
        VisualTape.Builder builder = new VisualTape.Builder();
        builder.append(player, 10, VisualTape.HUD, base);
        builder.append(player, 12, VisualTape.HUD, sparse);
        builder.append(player, 14, VisualTape.HUD, noisy);
        Map<UUID, byte[]> compressed = builder.compress();
        List<VisualTape.Event> events = VisualTape.decode(compressed.get(player));
        assertEquals(3, events.size());
        assertEquals(VisualTape.HUD, events.get(0).kind());
        assertEquals(VisualTape.HUD_DIFF, events.get(1).kind());
        assertEquals(VisualTape.HUD, events.get(2).kind());
        byte[] state = events.get(0).data();
        state = VisualTape.applyDifference(state, events.get(1).input());
        assertArrayEquals(sparse, state);
        assertArrayEquals(noisy, events.get(2).data());
    }

    @Test
    void lockFreeRateLimiterAllowsExactlyOneWinnerPerWindowUnderConcurrency() throws Exception {
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        int threads = 16;
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await(5, TimeUnit.SECONDS);
                        if (C2SRateLimiter.tryAcquire(alice, "scene_op", 5_000L)) {
                            winners.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            start.countDown();
        } finally {
            pool.shutdown();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertEquals(1, winners.get(), "Exactly one concurrent C2S packet may win the cold-start CAS window");
        assertTrue(C2SRateLimiter.tryAcquire(bob, "scene_op", 5_000L), "Other players remain isolated");

        // Warm-slot concurrency wave after window expiry must also allow strictly 1 winner
        Method rewind = C2SRateLimiter.class.getDeclaredMethod("rewindForTest", UUID.class, String.class, long.class);
        rewind.setAccessible(true);
        rewind.invoke(null, alice, "scene_op", TimeUnit.SECONDS.toNanos(10));
        CountDownLatch warmStart = new CountDownLatch(1);
        AtomicInteger warmWinners = new AtomicInteger();
        var warmPool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                warmPool.submit(() -> {
                    try {
                        warmStart.await(5, TimeUnit.SECONDS);
                        if (C2SRateLimiter.tryAcquire(alice, "scene_op", 5_000L)) {
                            warmWinners.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            warmStart.countDown();
        } finally {
            warmPool.shutdown();
            assertTrue(warmPool.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertEquals(1, warmWinners.get(), "Exactly one concurrent C2S packet may win the warm CAS window");

        C2SRateLimiter.clear(alice);
        assertTrue(C2SRateLimiter.tryAcquire(alice, "scene_op", 5_000L), "O(1) clear(UUID) immediately resets window");
    }

    @Test
    void blockStateSerializationCacheAndMicrobenchmarkProof() throws Exception {
        var state = net.minecraft.world.level.block.Blocks.OAK_STAIRS.defaultBlockState();
        Method rawFormat = com.habitrain.core.scene.server.SceneCaptureService.class
                .getDeclaredMethod("formatBlockState", net.minecraft.world.level.block.state.BlockState.class);
        rawFormat.setAccessible(true);

        String expected = (String) rawFormat.invoke(null, state);
        String cached1 = com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(state);
        String cached2 = com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(state);
        assertEquals(expected, cached1);
        assertSame(cached1, cached2, "BlockState flyweight cache must return canonical String instance");
        assertEquals("minecraft:air", com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(null));
        assertEquals("minecraft:air", com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(
                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));

        // Warmup & comparative measurement (100,000 ops) for audit verification
        for (int i = 0; i < 10_000; i++) {
            rawFormat.invoke(null, state);
            com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(state);
        }
        int iterations = 100_000;
        long t0 = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            rawFormat.invoke(null, state);
        }
        long uncachedNs = System.nanoTime() - t0;

        long t1 = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            com.habitrain.core.scene.server.SceneCaptureService.serializeBlockState(state);
        }
        long cachedNs = Math.max(1L, System.nanoTime() - t1);

        UUID u = UUID.randomUUID();
        for (int i = 0; i < 10_000; i++) {
            C2SRateLimiter.tryAcquire(u, "bench", 60_000L);
        }
        long t2 = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            C2SRateLimiter.tryAcquire(u, "bench", 60_000L);
        }
        long rateLimitNs = Math.max(1L, System.nanoTime() - t2);

        ServerPlayer p = allocatePlayer();
        for (int i = 0; i < 10_000; i++) {
            RoleEventDispatcher.INSTANCE.attackEntity(p, null, InteractionHand.MAIN_HAND);
        }
        long t3 = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            RoleEventDispatcher.INSTANCE.attackEntity(p, null, InteractionHand.MAIN_HAND);
        }
        long emptyDispatchNs = Math.max(1L, System.nanoTime() - t3);

        System.out.printf(
                "[PERF-PROOF] serializeBlockState: uncached=%.1fns/op cached=%.1fns/op speedup=%.1fx | C2SRateLimiter=%.1fns/op | emptyHookDispatch=%.1fns/op%n",
                (double) uncachedNs / iterations,
                (double) cachedNs / iterations,
                (double) uncachedNs / cachedNs,
                (double) rateLimitNs / iterations,
                (double) emptyDispatchNs / iterations);
    }
}
