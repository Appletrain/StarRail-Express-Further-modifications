package com.habitrain.core.game.sre.role.drone;

import java.util.Set;

/** Resolve item facts in a fixed order, independent of item registry and world initialization. */
final class DronePayloadRules {
    private DronePayloadRules() {}

    private static final Set<String> LETHAL_GUN_PATHS = Set.of(
            "revolver", "standard_revolver", "derringer", "sniper_rifle",
            "once_revolver", "bandit_revolver", "short_shotgun", "zero_one_five_gun",
            "sheriff_revolver", "patroller_revolver", "executioner_gun"
    );

    private static final Set<String> LETHAL_BLADE_PATHS = Set.of(
            "knife", "throwing_knife", "ninja_knife", "ninja_shuriken",
            "stalker_knife", "stalker_knife_offhand", "sp_knife",
            "fire_axe", "dream_axe", "scarlet_perception_sword",
            "hunter_weapon", "hunter_hammer", "trident", "nunchuck", "bat"
    );

    private static final Set<String> LETHAL_EXPLOSIVE_PATHS = Set.of(
            "grenade", "sticky_grenade", "timed_grenade", "bomb",
            "incendiary_grenade", "wall_break_grenade"
    );

    private static final Set<String> LETHAL_POISON_PATHS = Set.of(
            "poison_vial", "scorpion", "toxin", "hedinghong",
            "chlorine_bomb", "poison_gas_tank", "toilet_poison"
    );

    static DronePayloadCategory classify(String path, boolean fakeKnife, boolean spray, boolean windCharge,
                                         boolean taggedGun, boolean knife) {
        // 1. Deception / fake weapons FIRST so they never match lethal weapon tags
        if (fakeKnife || "fake_knife".equals(path)) {
            return DronePayloadCategory.FAKE_BLADE;
        }
        if ("fake_revolver".equals(path)) {
            return DronePayloadCategory.FAKE_GUN;
        }
        if ("fake_grenade".equals(path)) {
            return DronePayloadCategory.FAKE_EXPLOSIVE;
        }

        // 2. Non-lethal control & acoustic decoys (check before TMMItemTags.GUNS for trapper_net_gun)
        if (spray
                || windCharge
                || "wind_charge".equals(path)
                || "flash_grenade".equals(path)
                || "slime_grenade".equals(path)
                || "trapper_net_gun".equals(path)
                || "silence_totem".equals(path)
                || "hallucination_bottle".equals(path)
                || "purify_bomb".equals(path)) {
            return DronePayloadCategory.CONTROL;
        }
        if ("firecracker".equals(path)
                || "smoke_grenade".equals(path)
                || "smoke_pellet".equals(path)
                || "youlu_smoke".equals(path)
                || "decoy_grenade".equals(path)
                || "flare".equals(path)) {
            return DronePayloadCategory.DECOY_SMOKE;
        }

        // 3. Lethal weapons (1-per-round fire-control fuse)
        if (LETHAL_GUN_PATHS.contains(path) || taggedGun) {
            return DronePayloadCategory.LETHAL_GUN;
        }
        if (knife || LETHAL_BLADE_PATHS.contains(path)) {
            return DronePayloadCategory.LETHAL_BLADE;
        }
        if (LETHAL_EXPLOSIVE_PATHS.contains(path)) {
            return DronePayloadCategory.LETHAL_EXPLOSIVE;
        }
        if (LETHAL_POISON_PATHS.contains(path)) {
            return DronePayloadCategory.LETHAL_POISON;
        }

        // 4. Infiltration tools & general small logistics items (keys, potions, etc.)
        return DronePayloadCategory.INFILTRATION_LOGISTICS;
    }

    static int cost(String path, DronePayloadCategory category) {
        return switch (category) {
            case FAKE_GUN, FAKE_BLADE, FAKE_EXPLOSIVE, DECOY_SMOKE -> 1600; // 10%
            case CONTROL -> ("trapper_net_gun".equals(path) || "silence_totem".equals(path)) ? 3200 : 2400; // 15%~20%
            case INFILTRATION_LOGISTICS -> {
                if ("blackout".equals(path) || "dream_blackout".equals(path)) yield 4000; // 25%
                if ("crowbar".equals(path) || "repair_crowbar".equals(path) || "repair_bolt_cutter".equals(path)
                        || "monitor_broken".equals(path) || "body_bag".equals(path)) {
                    yield 3200; // 20%
                }
                yield 2400; // 15% (lockpick & precision airdrop)
            }
            default -> category.defaultTriggerCost();
        };
    }
}
