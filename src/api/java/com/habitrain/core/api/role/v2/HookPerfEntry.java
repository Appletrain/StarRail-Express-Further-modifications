package com.habitrain.core.api.role.v2;

/**
 * One hook's circuit / budget / latency snapshot for {@code /habitrain roleapi perf}.
 *
 * <p>The breaker is keyed by provider + entry + role + hook type, so the provider
 * and entry ids are carried so a broken slot can be attributed and inspected.</p>
 */
public record HookPerfEntry(
        RoleKey role,
        String hook,
        int failures,
        boolean broken,
        long invocations,
        long lastNanos,
        long budgetNanos,
        String providerId,
        String entryId,
        long totalNanos,
        long maxNanos,
        long p50Nanos,
        long p95Nanos,
        long p99Nanos,
        long overBudgetCount) {

    /** Backwards-compatible 9-arg constructor preserving pre-S3 callers. */
    public HookPerfEntry(
            RoleKey role,
            String hook,
            int failures,
            boolean broken,
            long invocations,
            long lastNanos,
            long budgetNanos,
            String providerId,
            String entryId) {
        this(role, hook, failures, broken, invocations, lastNanos, budgetNanos, providerId, entryId,
                lastNanos, lastNanos, lastNanos, lastNanos, lastNanos,
                lastNanos > budgetNanos ? 1L : 0L);
    }

    public long avgNanos() {
        return invocations <= 0L ? 0L : totalNanos / invocations;
    }
}
