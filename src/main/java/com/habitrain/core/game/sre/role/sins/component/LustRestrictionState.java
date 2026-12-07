package com.habitrain.core.game.sre.role.sins.component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Server-owned death cycles for one round. Entity replacement and rest visits do not reset them. */
final class LustRestrictionState {
    private record Death(long generation, boolean exempt) {}
    private final Map<UUID, Death> deaths = new ConcurrentHashMap<>();
    private final AtomicLong generation = new AtomicLong();

    void died(UUID player) {
        if (player == null) return;
        deaths.computeIfAbsent(player, ignored -> new Death(generation.incrementAndGet(), false));
    }

    boolean isDead(UUID player) { return player != null && deaths.containsKey(player); }

    boolean exempt(UUID player) {
        if (player == null) return false;
        return deaths.computeIfPresent(player, (ignored, death) -> new Death(death.generation(), true)) != null;
    }

    boolean isExempt(UUID player) {
        if (player == null) return false;
        Death death = deaths.get(player);
        return death != null && death.exempt();
    }

    boolean hidden(UUID player, boolean effectiveLustExists) {
        return effectiveLustExists && isDead(player) && !isExempt(player);
    }

    void revived(UUID player) {
        if (player != null) deaths.remove(player);
    }
}
