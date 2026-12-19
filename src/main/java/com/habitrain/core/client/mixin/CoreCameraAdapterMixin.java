package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.SpatialInventoryController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CoreCameraAdapterMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);


    @Inject(method = "setup", at = @At("HEAD"))
    private void habitrain$beginTicketCamera(CallbackInfo ci) {
        SpatialInventoryController.beginCamera((Camera) (Object) this);
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void habitrain$ticketCamera(BlockGetter level, Entity entity, boolean thirdPerson, boolean inverse,
                                        float partial, CallbackInfo ci) {
        var pose = SpatialInventoryController.camera((Camera) (Object) this, level, entity, partial);
        if (pose == null) return;
        detached = pose.detached();
        setRotation(pose.yaw(), pose.pitch());
        setPosition(pose.position().x, pose.position().y, pose.position().z);
    }
}
