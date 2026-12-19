package com.habitrain.core.role.behavior;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.definition.PatchPriority;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;

/**
 * One provider's registered hook slot for a single {@link HookType}. Unlike the
 * old per-role merged container, providers are never merged away: each provider's
 * callbacks stay as their own entry, so two providers hooking the same category
 * for the same role both execute in {@link #ORDER stable order}.
 *
 * <p>Carries its own epoch-stamped inline circuit breaker so per-event and
 * per-tick dispatch is O(1) and zero-allocation without map lookups.</p>
 */
public final class ManagedHookEntry {
    private static final int CIRCUIT_THRESHOLD = 5;
    private static final int SAMPLE_WINDOW = 256;

    private final String providerId;
    private final String entryId;
    private final RoleKey role;
    private final RoleScope scope;
    private final PatchPriority priority;
    private final HookType type;
    private final Object callback;

    private volatile long circuitEpoch = -1L;
    private volatile int consecutiveFailures;
    private volatile boolean broken;
    private volatile long invocations;
    private volatile long lastNanos;
    private long totalNanos;
    private long maxNanos;
    private long overBudgetCount;
    private long[] sampleNanos;
    private int sampleCursor;
    private int sampleCount;

    public ManagedHookEntry(
            String providerId,
            String entryId,
            RoleKey role,
            RoleScope scope,
            PatchPriority priority,
            HookType type,
            Object callback) {
        this.providerId = Objects.requireNonNull(providerId, "providerId");
        this.entryId = Objects.requireNonNull(entryId, "entryId");
        this.role = Objects.requireNonNull(role, "role");
        this.scope = Objects.requireNonNull(scope, "scope");
        this.priority = Objects.requireNonNull(priority, "priority");
        this.type = Objects.requireNonNull(type, "type");
        this.callback = Objects.requireNonNull(callback, "callback");
    }

    public String providerId() { return providerId; }
    public String entryId() { return entryId; }
    public RoleKey role() { return role; }
    public RoleScope scope() { return scope; }
    public PatchPriority priority() { return priority; }
    public HookType type() { return type; }
    public Object callback() { return callback; }

    boolean isCircuitBroken(long activeEpoch) {
        if (circuitEpoch == activeEpoch) {
            return broken;
        }
        synchronized (this) {
            alignEpoch(activeEpoch);
            return broken;
        }
    }

    synchronized void recordSuccess(long activeEpoch, long nanos) {
        recordSuccess(activeEpoch, nanos, RoleEventDispatcher.DEFAULT_BUDGET_NANOS);
    }

    synchronized void recordSuccess(long activeEpoch, long nanos, long budgetNanos) {
        alignEpoch(activeEpoch);
        consecutiveFailures = 0;
        recordTiming(nanos, budgetNanos);
    }

    synchronized void recordFailure(long activeEpoch, long nanos) {
        recordFailure(activeEpoch, nanos, RoleEventDispatcher.DEFAULT_BUDGET_NANOS);
    }

    synchronized void recordFailure(long activeEpoch, long nanos, long budgetNanos) {
        alignEpoch(activeEpoch);
        recordTiming(nanos, budgetNanos);
        if (++consecutiveFailures >= CIRCUIT_THRESHOLD) {
            broken = true;
        }
    }

    private void recordTiming(long nanos, long budgetNanos) {
        long clamped = nanos < 0L ? 0L : nanos;
        invocations++;
        lastNanos = clamped;
        totalNanos += clamped;
        if (clamped > maxNanos) {
            maxNanos = clamped;
        }
        if (clamped > budgetNanos) {
            overBudgetCount++;
        }
        if (sampleNanos == null) {
            sampleNanos = new long[SAMPLE_WINDOW];
        }
        sampleNanos[sampleCursor] = clamped;
        sampleCursor = (sampleCursor + 1) & (SAMPLE_WINDOW - 1);
        if (sampleCount < SAMPLE_WINDOW) {
            sampleCount++;
        }
    }

    synchronized com.habitrain.core.api.role.v3.HookPerfEntry snapshotPerf(long activeEpoch, long budgetNanos) {
        if (circuitEpoch != activeEpoch || invocations == 0L) {
            return null;
        }
        long p50 = lastNanos;
        long p95 = lastNanos;
        long p99 = lastNanos;
        if (sampleNanos != null && sampleCount > 0) {
            long[] sorted = Arrays.copyOf(sampleNanos, sampleCount);
            Arrays.sort(sorted);
            p50 = percentile(sorted, 0.50D);
            p95 = percentile(sorted, 0.95D);
            p99 = percentile(sorted, 0.99D);
        }
        return new com.habitrain.core.api.role.v3.HookPerfEntry(
                role, type.name().toLowerCase(java.util.Locale.ROOT),
                consecutiveFailures, broken, invocations, lastNanos, budgetNanos,
                providerId, entryId,
                totalNanos, maxNanos, p50, p95, p99, overBudgetCount);
    }

    private static long percentile(long[] sorted, double ratio) {
        if (sorted.length == 0) {
            return 0L;
        }
        int rank = (int) Math.ceil(sorted.length * ratio) - 1;
        int idx = Math.max(0, Math.min(sorted.length - 1, rank));
        return sorted[idx];
    }

    private void alignEpoch(long activeEpoch) {
        if (circuitEpoch != activeEpoch) {
            consecutiveFailures = 0;
            broken = false;
            invocations = 0L;
            lastNanos = 0L;
            totalNanos = 0L;
            maxNanos = 0L;
            overBudgetCount = 0L;
            sampleCursor = 0;
            sampleCount = 0;
            circuitEpoch = activeEpoch;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ManagedHookEntry that)) return false;
        return providerId.equals(that.providerId)
                && entryId.equals(that.entryId)
                && role.equals(that.role)
                && scope == that.scope
                && priority == that.priority
                && type == that.type
                && callback.equals(that.callback);
    }

    @Override
    public int hashCode() {
        return Objects.hash(providerId, entryId, role, scope, priority, type, callback);
    }

    @Override
    public String toString() {
        return "ManagedHookEntry[providerId=" + providerId + ", entryId=" + entryId
                + ", role=" + role + ", scope=" + scope + ", priority=" + priority
                + ", type=" + type + ", callback=" + callback + "]";
    }

    /**
     * Stable execution order for one {@code (role, hookType)} list: ascending
     * {@link PatchPriority#value()}, then provider mod id, then entry id.
     */
    public static final Comparator<ManagedHookEntry> ORDER =
            Comparator.comparingInt((ManagedHookEntry e) -> e.priority().value())
                    .thenComparing(ManagedHookEntry::providerId)
                    .thenComparing(ManagedHookEntry::entryId);
}
