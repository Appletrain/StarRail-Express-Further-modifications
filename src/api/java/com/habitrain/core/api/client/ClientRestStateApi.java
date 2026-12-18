package com.habitrain.core.api.client;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Read-only client mirror. The local prompt and the server roster can arrive in different ticks. */
public final class ClientRestStateApi {
    private static BooleanSupplier local = () -> false;
    private static Predicate<UUID> roster = id -> false;

    private ClientRestStateApi() {}

    public static void install(BooleanSupplier localState, Predicate<UUID> rosterState) {
        local = localState;
        roster = rosterState;
    }

    public static boolean isLocalResting() { return local.getAsBoolean(); }
    public static boolean isResting(UUID id) { return id != null && roster.test(id); }
}
