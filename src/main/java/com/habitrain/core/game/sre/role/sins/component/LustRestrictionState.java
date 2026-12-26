package com.habitrain.core.game.sre.role.sins.component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-owned death cycles for one round. Entity replacement and rest visits do not reset them. */
final class LustRestrictionState {
    private record Death(long number, boolean dead, boolean exempt, boolean notifiedHidden) {}
    private final Map<UUID, Death> deaths = new ConcurrentHashMap<>();
    private long recoveredDeaths;
    private long repairedFlags;

    void recoveredDeath() { recoveredDeaths++; }
    void repairedFlag() { repairedFlags++; }
    long recoveredDeaths() { return recoveredDeaths; }
    long repairedFlags() { return repairedFlags; }

    void died(UUID player) {
        if (player == null) return;
        deaths.compute(player, (ignored, death) -> death != null && death.dead() ? death
                : new Death(death == null ? 1 : death.number() + 1, true, false, false));
    }

    long deathNumber(UUID player) {
        Death death = player == null ? null : deaths.get(player);
        return death != null && death.dead() ? death.number() : 0;
    }

    boolean isDead(UUID player) { return deathNumber(player) != 0; }

    boolean exempt(UUID player) {
        if (player == null) return false;
        Death current = deaths.computeIfPresent(player, (ignored, death) -> death.dead()
                ? new Death(death.number(), true, true, death.notifiedHidden()) : death);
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
            return new Death(death.number(), true, death.exempt(), true);
        });
        return first[0];
    }

    boolean hasNotifiedHidden(UUID player) {
        if (player == null) return false;
        Death death = deaths.get(player);
        return death != null && death.dead() && death.notifiedHidden();
    }

    boolean hidden(UUID player, boolean effectiveLustExists) {
        return effectiveLustExists && isDead(player) && !isExempt(player);
    }

    void revived(UUID player) {
        if (player != null) {
            deaths.computeIfPresent(player, (ignored, death) -> new Death(death.number(), false, false, false));
        }
    }
}
