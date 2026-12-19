package com.habitrain.core.api.role.v3;

/** Status of a compiled behavior, a role pack definition or a managed hook. */
public enum DiagnosticStatus {

    /** The entry is live and effective. */
    ACTIVE,
    /** The entry is registered but disabled by config. */
    DISABLED,
    /** The entry failed validation and is not effective. */
    INVALID,
    /** The entry conflicts with another entry and is not effective. */
    CONFLICT,
    /**
     * @deprecated Pending activation is reported at snapshot level via
     * {@link DiagnosticSnapshot#pendingId()}; an entry is not marked pending
     * unless its current and prepared effective forms are compared.
     */
    @Deprecated
    PENDING_NEXT_ROUND,
    /** A managed hook was circuit-broken after repeated failures. */
    HOOK_CIRCUIT_BROKEN
}
