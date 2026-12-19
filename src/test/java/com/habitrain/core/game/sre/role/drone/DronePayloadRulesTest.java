package com.habitrain.core.game.sre.role.drone;

import org.junit.jupiter.api.Test;
import static com.habitrain.core.game.sre.role.drone.DronePayloadCategory.*;
import static org.junit.jupiter.api.Assertions.*;

class DronePayloadRulesTest {
    @Test void deceptionAndControlBeatBothWeaponTags() {
        assertEquals(FAKE_GUN, DronePayloadRules.classify("fake_revolver", false, false, false, true, true));
        assertEquals(FAKE_BLADE, DronePayloadRules.classify("knife", true, false, false, true, true));
        assertEquals(CONTROL, DronePayloadRules.classify("trapper_net_gun", false, false, false, true, false));
        assertEquals(CONTROL, DronePayloadRules.classify("honey_bottle", false, true, false, true, false));
        assertEquals(DECOY_SMOKE, DronePayloadRules.classify("flare", false, false, false, true, false));
        assertEquals(LETHAL_GUN, DronePayloadRules.classify("unknown", false, false, false, true, true));
        assertEquals(LETHAL_BLADE, DronePayloadRules.classify("knife", false, false, false, false, false));
        assertEquals(LETHAL_EXPLOSIVE, DronePayloadRules.classify("timed_grenade", false, false, false, false, false));
        assertEquals(LETHAL_POISON, DronePayloadRules.classify("chlorine_bomb", false, false, false, false, false));
    }

    @Test void nonLethalBatteryCostsRemainItemSpecific() {
        assertEquals(1600, DronePayloadRules.cost("fake_grenade", FAKE_EXPLOSIVE));
        assertEquals(1600, DronePayloadRules.cost("firecracker", DECOY_SMOKE));
        assertEquals(2400, DronePayloadRules.cost("purify_bomb", CONTROL));
        assertEquals(3200, DronePayloadRules.cost("silence_totem", CONTROL));
        assertEquals(3200, DronePayloadRules.cost("body_bag", INFILTRATION_LOGISTICS));
        assertEquals(4000, DronePayloadRules.cost("dream_blackout", INFILTRATION_LOGISTICS));
        assertEquals(2400, DronePayloadRules.cost("lockpick", INFILTRATION_LOGISTICS));
    }
}
