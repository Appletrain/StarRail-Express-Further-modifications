package com.habitrain.core.client.mixin;

import com.habitrain.core.client.drone.DroneOperatorEquipmentLayer;
import com.habitrain.core.client.gui.SpatialInventoryController;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
public abstract class CorePlayerRendererAdapterMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    protected CorePlayerRendererAdapterMixin(EntityRendererProvider.Context context, PlayerModel<AbstractClientPlayer> model, float shadowRadius) {
        super(context, model, shadowRadius);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Z)V", at = @At("TAIL"))
    private void habitrain$addDroneOperatorLayer(EntityRendererProvider.Context context, boolean useSlimModel, CallbackInfo ci) {
        this.addLayer(new DroneOperatorEquipmentLayer(this));
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At("HEAD"))
    private void habitrain$faceTicket(AbstractClientPlayer player, PoseStack pose, float age, float bodyYaw,
                                      float partial, float scale, CallbackInfo ci) {
        float weight = SpatialInventoryController.gazeWeight(player);
        if (weight <= 0) return;
        float turn = Mth.wrapDegrees(SpatialInventoryController.bodyYaw() - bodyYaw);
        pose.mulPose(Axis.YP.rotationDegrees(-turn * weight));
    }
}
