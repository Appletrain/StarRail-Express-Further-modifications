package com.habitrain.core.api.role.v2.client;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;

/** Client-only player archive. Filters never affect registration, assignment or admin catalogs. */
public final class RoleArchiveVisibility {
    private static final CopyOnWriteArrayList<Predicate<ResourceLocation>> HIDDEN = new CopyOnWriteArrayList<>();

    private RoleArchiveVisibility() {}

    /** Register once during client initialization. Any predicate can hide an entry by id. */
    public static void register(Predicate<ResourceLocation> hidden) {
        HIDDEN.add(Objects.requireNonNull(hidden));
    }

    public static boolean isVisible(ResourceLocation id) {
        for (var hidden : HIDDEN) if (hidden.test(id)) return false;
        return true;
    }
}
