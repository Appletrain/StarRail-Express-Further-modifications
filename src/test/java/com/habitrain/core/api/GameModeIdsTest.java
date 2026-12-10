package com.habitrain.core.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameModeIdsTest {

    @Test
    void canonicalMapsMurderRepairAndSixRestoredSreModes() {
        assertEquals(GameModeIds.MURDER, GameModeIds.canonical("habitrain_core:sre:murder"));
        assertEquals(GameModeIds.ROLE_ROTATION, GameModeIds.canonical("habitrain_core:sre:role_rotation"));
        assertEquals(GameModeIds.ROLE_ROTATION, GameModeIds.canonical("SRERoleRotationGameMode"));
        assertEquals(GameModeIds.TNT_TAG, GameModeIds.canonical("habitrain_core:sre:tnt_tag"));
        assertEquals(GameModeIds.TNT_TAG, GameModeIds.canonical("SRETntTagGameMode"));
        assertEquals(GameModeIds.EVIL_WAR, GameModeIds.canonical("habitrain_core:sre:evil_war"));
        assertEquals(GameModeIds.EVIL_WAR, GameModeIds.canonical("SREEvilWarGameMode"));
        assertEquals(GameModeIds.SUPER_LOOSE_END, GameModeIds.canonical("habitrain_core:sre:super_loose_end"));
        assertEquals(GameModeIds.SUPER_LOOSE_END, GameModeIds.canonical("SRESuperLooseEndGameMode"));
        assertEquals(GameModeIds.GAMBLER, GameModeIds.canonical("habitrain_core:sre:gambler"));
        assertEquals(GameModeIds.GAMBLER, GameModeIds.canonical("SREGamblerGameMode"));
        assertEquals(GameModeIds.ROLE_PICK, GameModeIds.canonical("habitrain_core:sre:role_pick"));
        assertEquals(GameModeIds.ROLE_PICK, GameModeIds.canonical("SRERolePickGameMode"));
        assertEquals(GameModeIds.REPAIR, GameModeIds.canonical("canyuesama:repair_escape"));
        assertEquals(GameModeIds.MURDER, GameModeIds.canonical(null));
        assertEquals(GameModeIds.MURDER, GameModeIds.canonical(""));
        // Retired blackout mode is no longer a built-in canonical target
        assertEquals("sre:blackout", GameModeIds.canonical("sre:blackout"));
    }

    @Test
    void familyPredicates() {
        assertTrue(GameModeIds.isRepair("sre:repair"));
        assertTrue(GameModeIds.isMurder("sre:murder"));
        assertFalse(GameModeIds.isMurder("sre:role_rotation"));
        assertTrue(GameModeIds.isNativeSreMode("sre:murder"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:role_rotation"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:tnt_tag"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:evil_war"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:super_loose_end"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:gambler"));
        assertTrue(GameModeIds.isNativeSreMode("habitrain_core:sre:role_pick"));
        assertFalse(GameModeIds.isNativeSreMode("sre:blackout"));
    }

    @Test
    void thirdPartyNamesContainingBuiltInWordsKeepTheirIdentity() {
        for (String id : java.util.List.of("addon:ship_repair", "addon:murder_party", "addon:gambler_plus",
                "ship_repair", "ShipRepairGameMode", "MurderMysteryGameMode", "RoleRotationPreview")) {
            assertEquals(id, GameModeIds.canonical(id));
            assertFalse(GameModeIds.isRepair(id));
            assertFalse(GameModeIds.isMurder(id));
            assertFalse(GameModeIds.isNativeSreMode(id));
        }
        assertEquals(GameModeIds.REPAIR, GameModeIds.canonical("net.exmo.sre.repair.RepairEscapeGameMode"));
    }

    @Test
    void builtInAliasesDoNotDependOnTurkishOrAzeriLocale() {
        var original = java.util.Locale.getDefault();
        try {
            for (String tag : java.util.List.of("tr-TR", "az-AZ")) {
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag));
                assertEquals(GameModeIds.REPAIR, GameModeIds.canonical("SRE:REPAIR"));
                assertEquals(GameModeIds.MURDER, GameModeIds.canonical("SREMURDERGAMEMODE"));
                assertEquals(GameModeIds.EVIL_WAR, GameModeIds.canonical("HABITRAIN_CORE:SRE:EVIL_WAR"));
                assertEquals(GameModeIds.ROLE_PICK, GameModeIds.canonical("SREROLEPICKGAMEMODE"));
            }
        } finally { java.util.Locale.setDefault(original); }
    }
}
