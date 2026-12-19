package com.habitrain.core.role.rules;

import java.util.Comparator;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** The one-slot constraint still applies when several players have forced assignments. */
public final class SevenSinSelection {
    private SevenSinSelection() {}

    public static <T> Comparator<T> priority(Predicate<T> forced, Function<T, UUID> player) {
        return Comparator.comparing((T entry) -> !forced.test(entry)).thenComparing(player);
    }

    public static boolean allowNaturalEnvy(int killerCapable) {
        return killerCapable >= 2;
    }
}
