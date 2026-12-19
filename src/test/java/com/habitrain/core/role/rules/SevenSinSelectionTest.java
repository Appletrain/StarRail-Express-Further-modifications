package com.habitrain.core.role.rules;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SevenSinSelectionTest {
    @Test void forcedSlotsWinBeforeUuidBreaksTies() {
        record Slot(UUID player, boolean forced) {}
        var first = new Slot(new UUID(0, 1), false);
        var second = new Slot(new UUID(0, 2), true);
        var third = new Slot(new UUID(0, 3), true);
        var sorted = List.of(third, first, second).stream()
                .sorted(SevenSinSelection.priority(Slot::forced, Slot::player)).toList();
        assertEquals(List.of(second, third, first), sorted);
    }

    @Test void twoKillerCapableRolesOpenTheNaturalEnvySlot() {
        assertFalse(SevenSinSelection.allowNaturalEnvy(1));
        assertTrue(SevenSinSelection.allowNaturalEnvy(2));
    }
}
