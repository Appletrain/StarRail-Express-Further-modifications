package com.habitrain.core.client.role;

import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.tailor.DollTailorClient;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Tracks only the models whose pivots were modified in the previous render pass. */
final class CorePlayerPoses {
    private static final Set<PlayerModel<?>> PIVOTS = Collections.newSetFromMap(new WeakHashMap<>());
    private CorePlayerPoses() {}

    static void reset(PlayerModel<?> model, LivingEntity entity, float walk, float speed, float age, float yaw, float pitch) {
        if (!PIVOTS.remove(model)) return;
        model.head.y = 0.0F;
        model.body.y = 0.0F;
        model.rightArm.y = 2.0F;
        model.leftArm.y = 2.0F;
        model.rightLeg.y = 12.0F;
        model.leftLeg.y = 12.0F;
        model.head.z = 0.0F;
        model.body.z = 0.0F;
        model.rightArm.z = 0.0F;
        model.leftArm.z = 0.0F;
        model.rightLeg.z = 0.0F;
        model.leftLeg.z = 0.0F;
        model.body.yRot = 0.0F;
        model.body.zRot = 0.0F;
        model.leftLeg.yRot = 0.0F;
        model.leftLeg.zRot = 0.0F;
        model.rightLeg.yRot = 0.0F;
        model.rightLeg.zRot = 0.0F;
    }

    static void sew(PlayerModel<?> model, LivingEntity entity, float walk, float speed, float age, float yaw, float pitch) {
        if (!(entity instanceof Player player) || !DollTailorClient.sewing(player)) return;
        model.head.xRot = .78F;
        model.rightArm.xRot = -1.35F + (float) Math.sin(age * 2.5) * .18F;
        model.leftArm.xRot = -1.35F - (float) Math.sin(age * 2.5) * .18F;
        model.rightArm.yRot = -.35F; model.leftArm.yRot = .35F;
        model.rightArm.zRot = .12F; model.leftArm.zRot = -.12F;
        model.rightSleeve.copyFrom(model.rightArm); model.leftSleeve.copyFrom(model.leftArm); model.hat.copyFrom(model.head);
    }

    static void pilot(PlayerModel<?> model, LivingEntity entity, float walk, float speed, float age, float yaw, float pitch) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int pose = DroneOperatorClient.getThirdPersonOperatorPose(player);
        if (pose == DroneOperatorClient.POSE_NONE) {
            return;
        }

        switch (pose) {
            case DroneOperatorClient.POSE_DEPLOY -> {
                // Deploy toss: right arm sweeps upward at 45°, model.head tracks launch trajectory
                model.head.xRot = -0.35F;
                model.rightArm.xRot = -2.05F;
                model.rightArm.yRot = -0.15F;
                model.rightArm.zRot = 0.12F;
                model.leftArm.xRot = -0.65F;
                model.leftArm.yRot = 0.25F;
            }
            case DroneOperatorClient.POSE_PILOTING -> {
                // Tactical Half-Squat Operating Controller:
                // Lowered center of gravity, forward-pitched torso, split bent-knee stance planted on floor,
                // bowed model.head watching the FPV OLED screen, and both hands working the twin gimbal sticks.
                PIVOTS.add(model);

                model.head.y = 4.8F;
                model.head.z = -1.8F;
                model.head.xRot = 0.56F;
                model.head.yRot = Mth.sin(age * 0.14F) * 0.05F;
                model.head.zRot = 0.0F;

                model.body.y = 4.6F;
                model.body.z = -1.8F;
                model.body.xRot = 0.54F;
                model.body.yRot = 0.0F;
                model.body.zRot = 0.0F;

                float stickR = Mth.sin(age * 0.52F) * 0.045F;
                float stickL = Mth.cos(age * 0.44F) * 0.045F;
                model.rightArm.y = 6.2F;
                model.rightArm.z = -1.2F;
                model.rightArm.xRot = -0.96F + stickR;
                model.rightArm.yRot = -0.38F;
                model.rightArm.zRot = 0.06F;

                model.leftArm.y = 6.2F;
                model.leftArm.z = -1.2F;
                model.leftArm.xRot = -0.96F + stickL;
                model.leftArm.yRot = 0.38F;
                model.leftArm.zRot = -0.06F;

                // Asymmetric tactical half-squat legs (hip y=13.6 + 12*cos(0.52) = 24.01 -> exact ground contact)
                model.leftLeg.y = 13.6F;
                model.leftLeg.z = 3.2F;
                model.leftLeg.xRot = -0.52F;
                model.leftLeg.yRot = -0.15F;
                model.leftLeg.zRot = -0.03F;

                model.rightLeg.y = 13.6F;
                model.rightLeg.z = 4.2F;
                model.rightLeg.xRot = 0.52F;
                model.rightLeg.yRot = 0.15F;
                model.rightLeg.zRot = 0.03F;
            }
            case DroneOperatorClient.POSE_BATTERY_SWAP -> {
                // Magnetic hover battery swap: slight crouch + rhythmic pull-out & snap-in gesture
                PIVOTS.add(model);
                model.head.y = 1.6F;
                model.head.xRot = 0.18F;
                model.body.y = 1.6F;
                model.body.xRot = 0.20F;
                float swapWave = Mth.sin(age * 0.85F) * 0.24F;
                model.rightArm.y = 3.4F;
                model.leftArm.y = 3.4F;
                model.rightArm.xRot = -1.42F + swapWave;
                model.leftArm.xRot = -1.35F - swapWave * 0.5F;
                model.rightArm.yRot = -0.28F;
                model.leftArm.yRot = 0.28F;
                model.leftLeg.y = 12.4F;
                model.leftLeg.z = 1.8F;
                model.leftLeg.xRot = -0.18F;
                model.rightLeg.y = 12.4F;
                model.rightLeg.z = 2.2F;
                model.rightLeg.xRot = 0.18F;
            }
            case DroneOperatorClient.POSE_RECALL -> {
                // Recall catch: right arm extended forward to catch folding frame
                model.head.xRot = 0.08F;
                model.rightArm.xRot = -1.55F;
                model.rightArm.yRot = -0.18F;
                model.leftArm.xRot = -0.85F;
                model.leftArm.yRot = 0.22F;
            }
            case DroneOperatorClient.POSE_UNBOX -> {
                // Resupply take-out & unfold: operator pulls new folded unit up with both hands and snaps X-arms open
                float p = Mth.clamp(DroneOperatorClient.getThirdPersonUnboxProgress(player, 0.0F), 0.0F, 1.0F);
                float lift = p < 0.25F ? (p / 0.25F) : (p > 0.75F ? (1.0F - (p - 0.75F) / 0.25F) : 1.0F);
                float snapPulse = (p >= 0.28F && p <= 0.56F)
                        ? Mth.sin(((p - 0.28F) / 0.28F) * (float) Math.PI) * 0.14F
                        : 0.0F;
                model.head.xRot = Mth.lerp(lift, 0.10F, 0.30F);
                model.rightArm.xRot = Mth.lerp(lift, -0.55F, -1.24F) - snapPulse;
                model.leftArm.xRot = Mth.lerp(lift, -0.55F, -1.24F) - snapPulse;
                model.rightArm.yRot = Mth.lerp(lift, -0.12F, -0.32F) + snapPulse * 0.6F;
                model.leftArm.yRot = Mth.lerp(lift, 0.12F, 0.32F) - snapPulse * 0.6F;
                model.rightArm.zRot = 0.06F;
                model.leftArm.zRot = -0.06F;
            }
            default -> {}
        }

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }
}
