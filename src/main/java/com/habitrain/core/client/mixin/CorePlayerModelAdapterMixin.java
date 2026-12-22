package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.SpatialInventoryController;
import com.habitrain.core.client.gui.SpatialInventoryMath;
import io.wifi.starrailexpress.contract.client.PlayerPoseRenderRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class CorePlayerModelAdapterMixin <T extends LivingEntity> extends HumanoidModel<T> {
    protected CorePlayerModelAdapterMixin(ModelPart root) {
        super(root);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void habitrain$beginPlayerPoses(
            T entity,
            float walk,
            float speed,
            float age,
            float yaw,
            float pitch,
            CallbackInfo ci
    ) {
        PlayerPoseRenderRegistry.BEFORE_SETUP.invoker().apply((PlayerModel<?>) (Object) this, entity, walk, speed, age, yaw, pitch);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void habitrain$applyPlayerPoses(T entity, float walk, float speed, float age, float yaw, float pitch,
                                             CallbackInfo ci) {
        PlayerPoseRenderRegistry.AFTER_SETUP.invoker().apply((PlayerModel<?>) (Object) this, entity, walk, speed, age, yaw, pitch);
    }


    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void habitrain$followTicket(T entity, float walk, float speed, float age, float yaw, float pitch,
                                        CallbackInfo ci) {
        float weight = SpatialInventoryController.gazeWeight(entity);
        if (weight <= 0) return;
        float motion = SpatialInventoryController.motion();
        float time = SpatialInventoryController.poseSeconds();
        // Head: follow the cursor, bow once as the camera lands, then lean a little as if listening.
        head.yRot = Mth.lerp(weight, head.yRot, SpatialInventoryController.headYaw() * Mth.DEG_TO_RAD);
        head.xRot = Mth.lerp(weight, head.xRot, SpatialInventoryController.headPitch() * Mth.DEG_TO_RAD)
                + weight * motion * .16f * SpatialInventoryController.nod();
        head.zRot = Mth.lerp(weight, head.zRot, motion * .04f * Mth.sin(time * .8f));
        hat.copyFrom(head);
        if (entity.isUsingItem() || entity.swinging || entity.isSwimming() || entity.isFallFlying()) return;
        boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
        if (!entity.getMainHandItem().isEmpty()) {
            if (!entity.getOffhandItem().isEmpty()) return;
            right = !right;
        }
        ModelPart arm = right ? rightArm : leftArm;
        ModelPart other = right ? leftArm : rightArm;
        // The free arm hangs a little forward and open instead of rigidly at the side.
        float relax = weight * .7f;
        other.xRot = Mth.lerp(relax, other.xRot, -.2f + .03f * motion * Mth.sin(time * 1.6f));
        other.zRot = Mth.lerp(relax, other.zRot, right ? -.1f : .1f);
        float reachWeight = weight * SpatialInventoryController.ticketReach();
        if (reachWeight > 0) {
            float reach = -1.38f + .78f * SpatialInventoryController.headPitch() * Mth.DEG_TO_RAD;
            float sweep = (right ? -.16f : .16f) + .65f * SpatialInventoryController.headYaw() * Mth.DEG_TO_RAD;
            arm.xRot = Mth.lerp(reachWeight, arm.xRot, reach);
            arm.yRot = Mth.lerp(reachWeight, arm.yRot, sweep);
        }
        // Facing the lens: raise the hand and wave outward so the raised arm clears the head.
        float wave = weight * SpatialInventoryController.waveWeight() * (motion > .01f ? 1 : 0);
        if (wave > 0) {
            arm.xRot = Mth.lerp(wave, arm.xRot, SpatialInventoryMath.WAVE_ARM_X_ROT);
            arm.yRot = Mth.lerp(wave, arm.yRot, 0);
            arm.zRot = Mth.lerp(wave, arm.zRot, SpatialInventoryMath.waveArmZRot(right, time));
        }
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        model.rightSleeve.copyFrom(rightArm);
        model.leftSleeve.copyFrom(leftArm);
    }
}
