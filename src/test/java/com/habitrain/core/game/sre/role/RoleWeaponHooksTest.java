package com.habitrain.core.game.sre.role;

import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents.FireVerdict;
import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents.MeleeActionKind;
import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents.StabVerdict;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class RoleWeaponHooksTest {
    @Test
    void exactFakeRevolverDisarmsButBodyLockRemainsSilent() {
        var current = FireVerdict.Proceed.defaults(null).withSuppressedAudioAndVisuals();
        var fake = ResourceLocation.parse("noellesroles:fake_revolver");
        assertEquals(FireVerdict.Cancel.fakePropDisarm(), RoleWeaponHooks.guardFire(false, fake, current));
        assertEquals(FireVerdict.Cancel.silentBlock(), RoleWeaponHooks.guardFire(true, fake, current));
        for (String id : new String[]{"other:fake_revolver", "noellesroles:once_revolver", "noellesroles:trapper_net_gun"}) {
            assertSame(current, RoleWeaponHooks.guardFire(false, ResourceLocation.parse(id), current));
        }
    }

    @Test
    void onlyTheFakeKnifeDamageActionIsBlocked() {
        var current = StabVerdict.Proceed.defaults(null, 40);
        var fake = ResourceLocation.parse("noellesroles:fake_knife");
        assertEquals(new StabVerdict.Cancel(false, 0, null),
                RoleWeaponHooks.guardMelee(false, MeleeActionKind.KNIFE_STAB, fake, current));
        assertEquals(new StabVerdict.Cancel(true, 0, null),
                RoleWeaponHooks.guardMelee(true, MeleeActionKind.KNIFE_STAB, fake, current));
        for (var action : MeleeActionKind.values()) {
            if (action != MeleeActionKind.KNIFE_STAB) {
                assertSame(current, RoleWeaponHooks.guardMelee(false, action, fake, current));
            }
        }
        for (String id : new String[]{"other:fake_knife", "trainmurdermystery:knife", "noellesroles:throwing_knife"}) {
            assertSame(current, RoleWeaponHooks.guardMelee(false, MeleeActionKind.KNIFE_STAB,
                    ResourceLocation.parse(id), current));
        }
        assertSame(current, RoleWeaponHooks.guardMelee(false, MeleeActionKind.BLUNT_STRIKE,
                ResourceLocation.parse("noellesroles:fake_bat"), current));
    }
}
