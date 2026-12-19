package com.habitrain.core.client.title;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/** Optional diagnostics. One instance per reload, with no global reference to listeners or futures. */
@Environment(EnvType.CLIENT)
public final class HabiReloadTimings {
    public static final boolean ENABLED = Boolean.getBoolean("habitrain.perf.reload");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicLong GENERATIONS = new AtomicLong();
    private static final ThreadLocal<Listener> APPLYING = new ThreadLocal<>();

    private final long generation = GENERATIONS.incrementAndGet();
    private final LongSupplier clock;
    private final long start;
    private final List<Listener> listeners = new ArrayList<>();
    private boolean finished;
    private int running;
    private long end;
    private String outcome;

    public HabiReloadTimings() {
        this(System::nanoTime);
    }

    HabiReloadTimings(LongSupplier clock) {
        this.clock = clock;
        start = clock.getAsLong();
    }

    /** Only the state factory sees the adapter. Vanilla keeps the original listener in the barrier and set. */
    public PreparableReloadListener trace(PreparableReloadListener original) {
        Listener listener = new Listener(original.getName(), listeners.size());
        listeners.add(listener);
        return new PreparableReloadListener() {
            @Override public String getName() { return original.getName(); }

            @Override
            public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager manager,
                    ProfilerFiller preparationProfiler, ProfilerFiller applyProfiler, Executor background, Executor game) {
                listener.started = clock.getAsLong();
                PreparationBarrier timed = new PreparationBarrier() {
                    @Override public <T> CompletableFuture<T> wait(T prepared) {
                        listener.prepared = clock.getAsLong();
                        return barrier.wait(prepared);
                    }
                };
                return original.reload(timed, manager, preparationProfiler, applyProfiler,
                        listener.measure(background, false), listener.measure(game, true));
            }
        };
    }

    public void observe(CompletableFuture<?> allDone) {
        allDone.whenComplete((result, failure) -> {
            synchronized (this) {
                finished = true;
                end = clock.getAsLong();
                outcome = allDone.isCancelled() ? "cancelled" : failure == null ? "done" : "failed";
                // A future may be completed inside the final apply task, before its finally block.
                if (running == 0) report();
            }
        });
    }

    /** TextureAtlas.upload wall time is part of its owning task, never added to reload wall time. */
    public static void recordUpload(long nanos) {
        Listener owner = APPLYING.get();
        if (owner != null) owner.upload.addAndGet(nanos);
    }

    record Sample(long generation, int index, String name, long prepareWall, long maxBackground,
                  long maxBackgroundQueue, long barrierToApplySubmit, long maxApplyQueue, long maxApply, long upload) {}

    List<Sample> samples() {
        return listeners.stream().map(Listener::sample).toList();
    }

    private void report() {
        // One logging event per generation, including when the last task runs on the render thread.
        StringBuilder log = new StringBuilder("[HabiReload] generation=").append(generation)
                .append(" outcome=").append(outcome).append(" wallUs=").append((end - start) / 1000)
                .append(" listeners=").append(listeners.size());
        for (Listener listener : listeners) {
            Sample s = listener.sample();
            log.append("\n[HabiReload] generation=").append(generation).append(" index=").append(s.index)
                    .append(" listener=").append(s.name).append(" prepareWallUs=").append(micros(s.prepareWall))
                    .append(" maxPrepareTaskUs=").append(micros(s.maxBackground))
                    .append(" maxPrepareQueueUs=").append(micros(s.maxBackgroundQueue))
                    .append(" barrierToApplySubmitUs=").append(micros(s.barrierToApplySubmit))
                    .append(" maxApplyQueueUs=").append(micros(s.maxApplyQueue))
                    .append(" maxApplyTaskUs=").append(micros(s.maxApply))
                    .append(" atlasUploadUs=").append(micros(s.upload));
        }
        listeners.clear();
        LOGGER.info("{}", log);
    }

    private static long micros(long nanos) { return nanos < 0 ? -1 : nanos / 1000; }

    private final class Listener {
        final String name;
        final int index;
        long started;
        volatile long prepared = Long.MIN_VALUE;
        long firstSubmit = Long.MIN_VALUE;
        long maxBackground = -1, maxBackgroundQueue = -1, maxApply = -1, maxApplyQueue = -1;
        final AtomicLong upload = new AtomicLong();

        Listener(String name, int index) {
            this.name = name;
            this.index = index;
        }

        Executor measure(Executor delegate, boolean apply) {
            return task -> {
                long submitted = clock.getAsLong();
                delegate.execute(() -> {
                    boolean record;
                    synchronized (HabiReloadTimings.this) {
                        record = !finished;
                        if (record) running++;
                    }
                    if (!record) {
                        task.run();
                        return;
                    }
                    long began = clock.getAsLong();
                    Listener previous = APPLYING.get();
                    if (apply) APPLYING.set(this);
                    else APPLYING.remove();
                    try {
                        task.run();
                    } finally {
                        long elapsed = clock.getAsLong() - began;
                        if (previous == null) APPLYING.remove();
                        else APPLYING.set(previous);
                        synchronized (HabiReloadTimings.this) {
                            if (apply) {
                                if (firstSubmit == Long.MIN_VALUE || submitted < firstSubmit) firstSubmit = submitted;
                                maxApplyQueue = Math.max(maxApplyQueue, began - submitted);
                                maxApply = Math.max(maxApply, elapsed);
                            } else {
                                maxBackgroundQueue = Math.max(maxBackgroundQueue, began - submitted);
                                maxBackground = Math.max(maxBackground, elapsed);
                            }
                            if (--running == 0 && finished) report();
                        }
                    }
                });
            };
        }

        Sample sample() {
            long preparation = prepared == Long.MIN_VALUE ? -1 : prepared - started;
            long wait = prepared == Long.MIN_VALUE || firstSubmit < prepared ? -1 : firstSubmit - prepared;
            return new Sample(generation, index, name, preparation, maxBackground, maxBackgroundQueue, wait,
                    maxApplyQueue, maxApply, upload.get());
        }
    }
}
