package com.habitrain.core.game.sre.role.sins.component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-owned death cycles for one round. Entity replacement and rest visits do not reset them. */
final class LustRestrictionState {
    static final long NO_RESTRICTION = -1L;
    static final long UNTIMED = 0L;

    private record Death(long number, boolean dead, boolean exempt, long expiresAtTick, boolean notifiedHidden) {}
    private final Map<UUID, Death> deaths = new ConcurrentHashMap<>();
    private long recoveredDeaths;
    private long repairedFlags;

    void recoveredDeath() { recoveredDeaths++; }
    void repairedFlag() { repairedFlags++; }
    long recoveredDeaths() { return recoveredDeaths; }
    long repairedFlags() { return repairedFlags; }

    void died(UUID player) {
        died(player, UNTIMED);
    }

    void died(UUID player, long expiresAtTick) {
        if (player == null) return;
        long normalizedExpiry = expiresAtTick < 0L ? NO_RESTRICTION : expiresAtTick;
        deaths.compute(player, (ignored, death) -> death != null && death.dead() ? death
                : new Death(death == null ? 1 : death.number() + 1, true, false, normalizedExpiry, false));
    }

    long deathNumber(UUID player) {
        Death death = player == null ? null : deaths.get(player);
        return death != null && death.dead() ? death.number() : 0;
    }

    long expiresAtTick(UUID player) {
        Death death = player == null ? null : deaths.get(player);
        return death != null && death.dead() ? death.expiresAtTick() : NO_RESTRICTION;
    }

    boolean isDead(UUID player) { return deathNumber(player) != 0; }

    boolean exempt(UUID player) {
        if (player == null) return false;
        Death current = deaths.computeIfPresent(player, (ignored, death) -> death.dead()
                ? new Death(death.number(), true, true, death.expiresAtTick(), death.notifiedHidden()) : death);
        return current != null && current.exempt();
    }

    boolean isExempt(UUID player) {
        if (player == null) return false;
        Death death = deaths.get(player);
        return death != null && death.exempt();
    }

    boolean markNotifiedHidden(UUID player) {
        if (player == null) return false;
        boolean[] first = {false};
        deaths.computeIfPresent(player, (ignored, death) -> {
            if (!death.dead() || death.notifiedHidden()) return death;
            first[0] = true;
            return new Death(death.number(), true, death.exempt(), death.expiresAtTick(), true);
        });
        return first[0];
    }

    boolean hasNotifiedHidden(UUID player) {
        if (player == null) return false;
        Death death = deaths.get(player);
        return death != null && death.dead() && death.notifiedHidden();
    }

    boolean hidden(UUID player, boolean effectiveLustExists) {
        return hidden(player, effectiveLustExists, 0L);
    }

    boolean hidden(UUID player, boolean effectiveLustExists, long nowTick) {
        if (!effectiveLustExists || player == null) return false;
        Death death = deaths.get(player);
        if (death == null || !death.dead() || death.exempt()) return false;
        long expiry = death.expiresAtTick();
        if (expiry < 0L) return false;
        return expiry == UNTIMED || nowTick < expiry;
    }

    void revived(UUID player) {
        if (player != null) {
            deaths.computeIfPresent(player, (ignored, death) -> new Death(death.number(), false, false, NO_RESTRICTION, false));
        }
    }
}
