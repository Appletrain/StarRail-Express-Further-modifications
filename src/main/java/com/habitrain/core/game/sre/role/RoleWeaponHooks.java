package com.habitrain.core.game.sre.role;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import com.habitrain.core.HabiTrainCore;
import io.wifi.starrailexpress.contract.combat.PsychoEvents;

import com.habitrain.core.game.sre.role.component.SwiftWindComponent;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import io.wifi.starrailexpress.contract.combat.ProjectileImpactEvents;
import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents;
import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents.*;
import io.wifi.starrailexpress.contract.combat.WeaponUsePredicates;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.init.ModItems;

public final class RoleWeaponHooks {
    private static final ResourceLocation FAKE_REVOLVER = ResourceLocation.parse("noellesroles:fake_revolver");

    private RoleWeaponHooks() {}

    public static void register() {
        PsychoEvents.DURATION.register((player, ticks) -> HabiRoles.isHabiRole(player, HabiRoles.SWIFT_WIND) ? 600 : ticks);
        PsychoEvents.GRANT_ITEM.register(player -> HabiRoles.isHabiRole(player, HabiRoles.SWIFT_WIND)
                ? SwiftWindComponent.givePsychoKnives(player) : null);
        PsychoEvents.SHOULD_STOP.register(player -> HabiRoles.isHabiRole(player, HabiRoles.SWIFT_WIND)
                && !SwiftWindComponent.hasPsychoKnife(player));
        PsychoEvents.STARTED.register(RoleWeaponHooks::refreshSkills);
        PsychoEvents.STOPPED.register(SwiftWindComponent::clearPsychoKnives);
        WeaponUsePredicates.EXTRA_TARGET.register(entity ->
                entity instanceof AttackableRoleProp prop && prop.isAttackableRoleProp());
        WeaponUsePredicates.PLAY_KNIFE_PREPARE.register((player, stack) -> !HabiRoles.isHabiRole(player, HabiRoles.MIME_KILLER));
        WeaponUsePredicates.ALLOW_WEAPON_USE.register((player, stack) -> !HabiActionLock.isMovementAndInteractionLocked(player));
        WeaponUsePredicates.ALLOW_BROKEN_GUN_DROP.register((killer, stack) -> !HabiRoles.isHabiRole(killer, SevenSins.ENVY));
        WeaponCombatEvents.BEFORE_GUN_FIRE.register(WeaponCombatEvents.PHASE_SECURITY_GUARD, (ctx, current) ->
                guardFire(HabiActionLock.isMovementAndInteractionLocked(ctx.shooter()), ctx.weaponTypeId(), current));
        WeaponCombatEvents.AFTER_GUN_FIRED.register(WeaponCombatEvents.PHASE_ROLE_MECHANIC, RoleWeaponHooks::hitProp);
        WeaponCombatEvents.BEFORE_MELEE_COMBAT.register(WeaponCombatEvents.PHASE_SECURITY_GUARD, RoleWeaponHooks::melee);
        ProjectileImpactEvents.THROWING_KNIFE_HIT.register((knife, target) -> {
            if (target instanceof ServerPlayer && knife.getOwner() instanceof ServerPlayer owner
                    && !target.getUUID().equals(owner.getUUID()) && SwiftWindComponent.isPsychoActive(owner)) {
                SwiftWindComponent.refreshPsychoKnifeCooldown(owner);
            }
        });
    }

    // Guard alternate damage dispatches. Fake item animations and drone payloads run outside these events.
    static FireVerdict guardFire(boolean locked, ResourceLocation weapon, FireVerdict.Proceed current) {
        if (locked) return FireVerdict.Cancel.silentBlock();
        return FAKE_REVOLVER.equals(weapon) ? FireVerdict.Cancel.fakePropDisarm() : current;
    }

    static StabVerdict guardMelee(boolean locked, MeleeActionKind action, ResourceLocation weapon,
                                  StabVerdict.Proceed current) {
        if (locked) return new StabVerdict.Cancel(true, 0, null);
        if (action == MeleeActionKind.KNIFE_STAB && HabiRoleItems.FAKE_KNIFE_ID.equals(weapon)) {
            return new StabVerdict.Cancel(false, 0, null);
        }
        return current;
    }

    private static void refreshSkills(Player player) {
        if (HabiRoles.isHabiRole(player, HabiRoles.SWIFT_WIND)) {
            SREAbilityPlayerComponent.KEY.get(player).resetAllCooldowns();
            SwiftWindComponent.refreshPsychoKnifeCooldown(player);
            if (player instanceof ServerPlayer self) {
                for (ServerPlayer listener : self.serverLevel().players()) {
                    listener.playNotifySound(HabiTrainCore.SWIFT_WIND_PSYCHO_SOUND, SoundSource.MASTER, 3.0f, 1.0f);
                }
            }
        }
    }

    private static void hitProp(GunFireContext ctx, FireVerdict.Proceed result, boolean eliminated) {
        if (ctx.kind() == GunKind.SHORT_SHOTGUN) {
            RolePropCombatHelper.onShortShotgunFanHit(ctx.shooter(), ctx.fanRange());
            return;
        }
        var hit = result.resolvedTarget();
        if (!(hit instanceof AttackableRoleProp)) return;
        var shooter = ctx.shooter();
        switch (ctx.kind()) {
            case REVOLVER, BANDIT -> {
                if (ctx.weaponStack().is(ModItems.ONCE_REVOLVER)) RolePropCombatHelper.onRangedHit(shooter, hit.getId(), 15);
                else RolePropCombatHelper.onGunHit(shooter, hit.getId());
            }
            case SNIPER -> RolePropCombatHelper.onRangedHit(shooter, hit.getId(), 200);
            case ZERO_ONE_FIVE -> RolePropCombatHelper.onRangedHit(shooter, hit.getId(), 30);
            default -> { }
        }
    }

    private static StabVerdict melee(MeleeCombatContext ctx, StabVerdict.Proceed result) {
        var player = ctx.attacker();
        var guard = guardMelee(HabiActionLock.isMovementAndInteractionLocked(player), ctx.actionKind(),
                BuiltInRegistries.ITEM.getKey(ctx.weaponStack().getItem()), result);
        if (guard instanceof StabVerdict.Cancel) return guard;
        var target = result.resolvedTarget();
        if (target instanceof AttackableRoleProp) {
            boolean handled = switch (ctx.actionKind()) {
                case BLUNT_STRIKE -> RolePropCombatHelper.tryBatHit(player, target);
                case KNIFE_STAB -> RolePropCombatHelper.tryKnifeHit(player, target.getId());
                default -> false;
            };
            if (handled) return new StabVerdict.Cancel(false, 0, null);
        }
        if (ctx.actionKind() == MeleeActionKind.THROWING_KNIFE_LAUNCH && ctx.weaponStack().is(ModItems.THROWING_KNIFE)
                && HabiRoles.isHabiRole(player, HabiRoles.SWIFT_WIND)) {
            if (player.getCooldowns().isOnCooldown(ModItems.THROWING_KNIFE)) return new StabVerdict.Cancel(false, 0, null);
            int ticks = SwiftWindComponent.isPsychoActive(player) ? SwiftWindComponent.PSYCHO_THROWING_KNIFE_CD_TICKS
                    : SwiftWindComponent.THROWING_KNIFE_CD_SECONDS * 20;
            return new StabVerdict.Proceed(target, ticks, result.consumeWeaponStack(), result.bypassMeleeImmunity());
        }
        return result;
    }
}
