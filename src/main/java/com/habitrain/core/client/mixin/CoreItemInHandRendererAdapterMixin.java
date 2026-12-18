package com.habitrain.core.client.mixin;

import com.habitrain.core.client.drone.DroneEquipmentModels;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.scene.client.replay.ReplayFirstPersonHands;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class CoreItemInHandRendererAdapterMixin implements ReplayFirstPersonHands.VanillaRenderer {
    @Override
    @Accessor("mainHandItem")
    public abstract void habitrain$setRecordedMainHand(ItemStack item);

    @Override
    @Accessor("offHandItem")
    public abstract void habitrain$setRecordedOffHand(ItemStack item);

    @Override
    @Invoker("renderArmWithItem")
    public abstract void habitrain$renderArmWithItem(AbstractClientPlayer player, float partialTick, float pitch,
                                                     InteractionHand hand, float swing, ItemStack item, float equip,
                                                     PoseStack poses, MultiBufferSource buffers, int light);

    @WrapOperation(method = {"renderPlayerArm", "renderMapHand", "renderTwoHandedMap", "renderOneHandedMap"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;player:Lnet/minecraft/client/player/LocalPlayer;"))
    private LocalPlayer habitrain$useRecordedArmPlayer(Minecraft client, Operation<LocalPlayer> original) {
        LocalPlayer replayPlayer = ReplayFirstPersonHands.activePlayer((ItemInHandRenderer) (Object) this);
        return replayPlayer != null ? replayPlayer : original.call(client);
    }


    @Shadow
    protected abstract void renderPlayerArm(
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight,
            float equippedProgress,
            float swingProgress,
            HumanoidArm side
    );

    @Inject(
            method = "renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void habitrain$renderDroneResupplyUnboxAnimation(
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource.BufferSource bufferSource,
            LocalPlayer player,
            int combinedLight,
            CallbackInfo ci
    ) {
        if (DroneOperatorClient.isCameraControlledByDrone()) {
            return;
        }
        float progress = DroneOperatorClient.getFirstPersonUnboxProgress(partialTicks);
        if (progress < 0.0F) {
            return;
        }

        float timeSec = (DroneOperatorClient.clientTicks() + partialTicks) / 20.0F;
        DroneEquipmentModels.renderFirstPersonDroneUnbox(
                poseStack,
                bufferSource,
                combinedLight,
                progress,
                timeSec,
                (armPose, side, equipProg) -> this.renderPlayerArm(armPose, bufferSource, combinedLight, equipProg, 0.0F, side)
        );
        bufferSource.endBatch();
        ci.cancel();
    }
}
