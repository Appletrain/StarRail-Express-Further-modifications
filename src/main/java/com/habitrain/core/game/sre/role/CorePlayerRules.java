package com.habitrain.core.game.sre.role;

import com.habitrain.core.game.sre.modifier.virtue.ChastityVirtue;
import com.habitrain.core.game.sre.role.HabiActionLock;
import com.habitrain.core.game.sre.role.sins.component.GluttonyComponent;
import com.habitrain.core.game.sre.role.sins.component.LustRestrictionService;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import io.wifi.starrailexpress.contract.client.PlayerDimensionsAndRenderApi;
import io.wifi.starrailexpress.contract.role.RoleBehaviorEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;

/** Callbacks are attached only after the role provider has committed. */
public final class CorePlayerRules {
    private CorePlayerRules() {}

    public static void register() {
        RoleBehaviorEvents.LOCK_BODY.register(HabiActionLock::isMovementAndInteractionLocked);
        RoleBehaviorEvents.LOCK_CONTAINER_AND_VEHICLE.register(HabiActionLock::isContainerAndVehicleLocked);
        RoleBehaviorEvents.IMMUNE_TO_MELEE.register(WrathComponent::isMeleeImmune);
        RoleBehaviorEvents.PREVENT_WAKE.register(SlothComponent::isSleepingSloth);
        RoleBehaviorEvents.AFTER_DAMAGE.register(HabiActionLock::onPlayerDamaged);
        RoleBehaviorEvents.AFTER_NUTRITION.register(GluttonyComponent::onSuccessfulEat);
        RoleBehaviorEvents.AFTER_REVIVAL.register(LustRestrictionService::onRevival);
        RoleBehaviorEvents.BLOCK_EFFECT.register((target, effect) -> {
            if (!(target instanceof ServerPlayer player) || effect == null) return false;
            return GluttonyComponent.isOrdinaryDebuff(effect) && GluttonyComponent.isGluttony(player)
                    || ChastityVirtue.isRegisteredPoison(effect.getEffect()) && ChastityVirtue.hasChastity(player);
        });
        PlayerDimensionsAndRenderApi.DIMENSIONS.register((player, pose, dimensions) ->
                pose == Pose.SLEEPING && SlothComponent.isSleepingSloth(player)
                        ? EntityDimensions.scalable(0.6F, 0.6F).withEyeHeight(0.4F) : dimensions);
    }
}
