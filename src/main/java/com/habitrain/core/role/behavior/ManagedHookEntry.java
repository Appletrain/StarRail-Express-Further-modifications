package com.habitrain.core.role.behavior;

import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.behavior.RoleScope;
import com.habitrain.core.api.role.v2.definition.PatchPriority;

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

    synchronized boolean isCircuitBroken(long activeEpoch) {
        alignEpoch(activeEpoch);
        return broken;
    }

    synchronized void recordSuccess(long activeEpoch, long nanos) {
        alignEpoch(activeEpoch);
        consecutiveFailures = 0;
        invocations++;
        lastNanos = nanos;
    }

    synchronized void recordFailure(long activeEpoch, long nanos) {
        alignEpoch(activeEpoch);
        invocations++;
        lastNanos = nanos;
        if (++consecutiveFailures >= CIRCUIT_THRESHOLD) {
            broken = true;
        }
    }

    synchronized com.habitrain.core.api.role.v2.HookPerfEntry snapshotPerf(long activeEpoch, long budgetNanos) {
        if (circuitEpoch != activeEpoch || invocations == 0L) {
            return null;
        }
        return new com.habitrain.core.api.role.v2.HookPerfEntry(
                role, type.name().toLowerCase(java.util.Locale.ROOT),
                consecutiveFailures, broken, invocations, lastNanos, budgetNanos,
                providerId, entryId);
    }

    private void alignEpoch(long activeEpoch) {
        if (circuitEpoch != activeEpoch) {
            circuitEpoch = activeEpoch;
            consecutiveFailures = 0;
            broken = false;
            invocations = 0L;
            lastNanos = 0L;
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
