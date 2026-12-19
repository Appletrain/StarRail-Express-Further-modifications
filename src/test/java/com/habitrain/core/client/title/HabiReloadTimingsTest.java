package com.habitrain.core.client.title;

import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class HabiReloadTimingsTest {
    private static final PreparableReloadListener.PreparationBarrier OPEN = new PreparableReloadListener.PreparationBarrier() {
        @Override public <T> CompletableFuture<T> wait(T value) { return CompletableFuture.completedFuture(value); }
    };

    @Test
    void keepsActualFutureAndSeparatesPreparationQueueBarrierApplyAndNestedUpload() {
        var time = new AtomicLong();
        var tasks = new ArrayDeque<Runnable>();
        var timing = new HabiReloadTimings(time::get);
        var result = new CompletableFuture<Void>();
        var listener = timing.trace((barrier, manager, prep, game, background, apply) -> {
            background.execute(() -> {
                time.addAndGet(7);
                assertEquals("ready", barrier.wait("ready").join());
            });
            background.execute(() -> time.addAndGet(4));
            apply.execute(() -> {
                HabiReloadTimings.recordUpload(6);
                time.addAndGet(10);
                result.complete(null);
            });
            return result;
        });
        assertSame(result, listener.reload(OPEN, null, null, null, tasks::add, tasks::add));
        time.set(3);
        tasks.remove().run();
        tasks.remove().run();
        time.set(30);
        tasks.remove().run();
        HabiReloadTimings.recordUpload(99);
        var sample = timing.samples().getFirst();
        assertEquals(10, sample.prepareWall());
        assertEquals(7, sample.maxBackground());
        assertEquals(10, sample.maxBackgroundQueue());
        assertEquals(-1, sample.barrierToApplySubmit()); // Submitted before preparation finished.
        assertEquals(30, sample.maxApplyQueue());
        assertEquals(10, sample.maxApply());
        assertEquals(6, sample.upload());
        assertTrue(result.isDone());
    }

    @Test
    void delayedBarrierDoesNotCountAsApplyQueueTime() {
        var time = new AtomicLong();
        var timing = new HabiReloadTimings(time::get);
        var ready = new CompletableFuture<Void>();
        var tasks = new ArrayDeque<Runnable>();
        var listener = timing.trace((barrier, manager, prep, game, background, apply) -> {
            time.set(5);
            return barrier.wait(ready).thenCompose(gate -> gate).thenRunAsync(() -> time.addAndGet(2), apply);
        });
        var done = listener.reload(OPEN, null, null, null, Runnable::run, tasks::add);
        time.set(20);
        ready.complete(null);
        assertFalse(done.isDone());
        time.set(23);
        tasks.remove().run();
        var sample = timing.samples().getFirst();
        assertEquals(5, sample.prepareWall());
        assertEquals(15, sample.barrierToApplySubmit());
        assertEquals(3, sample.maxApplyQueue());
        assertEquals(2, sample.maxApply());
        assertTrue(done.isDone());
    }

    @Test
    void cancellationKeepsVanillaQueuedWorkAndLateCompletionsOutOfNextGeneration() {
        var tasks = new ArrayDeque<Runnable>();
        var first = new HabiReloadTimings();
        var result = new CompletableFuture<Void>();
        var ran = new CompletableFuture<Void>();
        var listener = first.trace((barrier, manager, prep, game, background, apply) -> {
            apply.execute(() -> {
                HabiReloadTimings.recordUpload(23);
                ran.complete(null);
            });
            return result;
        });
        var future = listener.reload(OPEN, null, null, null, tasks::add, tasks::add);
        long generation = first.samples().getFirst().generation();
        first.observe(future);
        assertTrue(future.cancel(false));
        assertTrue(result.isCancelled());
        var next = new HabiReloadTimings();
        next.trace(listener);
        tasks.remove().run();
        assertTrue(ran.isDone());
        assertTrue(first.samples().isEmpty());
        assertNotEquals(generation, next.samples().getFirst().generation());
        assertEquals(0, next.samples().getFirst().upload());
    }
}
