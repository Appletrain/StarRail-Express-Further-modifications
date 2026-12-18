package com.habitrain.core.client.mixin;

import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.SpatialInventoryController;
import com.habitrain.core.client.role.sre.HabiRoleClientHooks;
import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiLoadingFramePumper;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.scene.client.replay.ReplayExportClient;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class CoreGameRendererAdapterMixin implements com.habitrain.core.scene.client.replay.ReplayForegroundWorld.RendererFields {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void habitrain$applyDroneRoll(PoseStack poseStack, float partialTicks, CallbackInfo ci) {
        if (!DroneOperatorClient.isCameraControlledByDrone()) {
            return;
        }
        float roll = DroneOperatorClient.cameraRollDegrees();
        if (Math.abs(roll) > 0.01F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(roll));
        }
        ci.cancel();
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void habitrain$suppressDroneBobView(PoseStack poseStack, float partialTicks, CallbackInfo ci) {
        if (DroneOperatorClient.isCameraControlledByDrone()) {
            ci.cancel();
        }
    }

    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double habitrain$boostDroneSprintFov(double original, Camera camera, float partialTicks, boolean useFovSetting) {
        if (useFovSetting && DroneOperatorClient.isPilotingFpv()) {
            return original * DroneOperatorClient.fovMultiplier();
        }
        return original;
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void habitrain$hideFirstPersonHandInFpv(Camera camera, float partialTick, Matrix4f projectionMatrix, CallbackInfo ci) {
        if (DroneOperatorClient.isCameraControlledByDrone()
                || Minecraft.getInstance().screen instanceof LimitedInventoryScreen
                || SpatialInventoryController.returningFromTicket(camera)) {
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.Mutable @org.spongepowered.asm.mixin.gen.Accessor("mainCamera") public abstract void habitrain$camera(net.minecraft.client.Camera camera);
    @org.spongepowered.asm.mixin.Mutable @org.spongepowered.asm.mixin.gen.Accessor("itemInHandRenderer") public abstract void habitrain$hands(net.minecraft.client.renderer.ItemInHandRenderer hands);
    @org.spongepowered.asm.mixin.gen.Accessor("fov") public abstract float habitrain$fov();
    @org.spongepowered.asm.mixin.gen.Accessor("oldFov") public abstract float habitrain$oldFov();
    @org.spongepowered.asm.mixin.gen.Accessor("fov") public abstract void habitrain$fov(float fov);
    @org.spongepowered.asm.mixin.gen.Accessor("oldFov") public abstract void habitrain$oldFov(float fov);

    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getMainCamera", at = @At("RETURN"))
    private net.minecraft.client.Camera habitrain$audioListener(net.minecraft.client.Camera camera) {
        return com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread() ? camera
                : com.habitrain.core.scene.client.replay.ReplayForegroundWorld.voiceCamera(camera);
    }

    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double habitrain$replayLens(double value, net.minecraft.client.Camera camera, float partial, boolean worldLens) {
        return com.habitrain.core.scene.client.replay.ReplayVisualClient.fov(value, worldLens);
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void habitrain$world(GameRenderer renderer, net.minecraft.client.DeltaTracker clock,
                                com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        ReplayExportClient.drawWorld(Minecraft.getInstance(), clock, playbackClock -> original.call(renderer, playbackClock));
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"),
            slice = @org.spongepowered.asm.mixin.injection.Slice(to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V")))
    private void habitrain$beforeReplayHud(CallbackInfo ci) { ReplayExportClient.beforeGui(Minecraft.getInstance()); }

    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private boolean habitrain$liveHud(net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.GuiGraphics graphics, net.minecraft.client.DeltaTracker clock) {
        return !ReplayExportClient.renderingForeground(Minecraft.getInstance());
    }
    // Draw after the game's GUI buffers are flushed, while its GUI projection is still active.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4fStack;popMatrix()Lorg/joml/Matrix4fStack;"))
    private void habitrain$renderReplayExport(CallbackInfo ci) {
        ReplayExportClient.renderFrame(Minecraft.getInstance());
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void habitrain$renderSleepBlackout(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (!SlothComponent.isSleepingSloth(client.player) || client.screen != null) return;
        GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), HabiRoleClientHooks.SLOTH_SLEEP_CURTAIN_ARGB);
        graphics.flush();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
    }


    @Shadow @Final Minecraft minecraft;

    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double habitrain$applyWorldEntryLandingFov(double original, Camera camera, float partialTicks, boolean useFovSetting) {
        if (!useFovSetting) return original;
        double mul = HabiWorldEntrySession.getInstance().getLandingFovMultiplier();
        return Math.abs(mul - 1.0) > 1e-4 ? original * mul : original;
    }

    @Inject(
            method = "reloadShaders",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/List;add(Ljava/lang/Object;)Z",
                    shift = At.Shift.AFTER
            )
    )
    private void habitrain$pumpBootFrameDuringShaderReload(ResourceProvider resourceProvider, CallbackInfo ci) {
        HabiLoadingFramePumper.maybePumpBootShaderFrame();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void habitrain$enterGameRendererRender(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        HabiLoadingFramePumper.enterGameRendererRender();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void habitrain$renderWorldEntryOverlay(DeltaTracker deltaTracker, boolean renderLevel, CallbackInfo ci) {
        try {
            HabiKineticUiController controller = HabiKineticUiController.getInstance();
            controller.renderWorldEntryInWorldOverlay(this.minecraft);
            controller.endGameFrame();
        } finally {
            HabiLoadingFramePumper.exitGameRendererRender();
            HabiLoadingFramePumper.markNormalFrameRendered();
        }
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Overlay;render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"))
    private void habitrain$renderOverlay(net.minecraft.client.gui.screens.Overlay overlay, GuiGraphics graphics,
                                          int mouseX, int mouseY, float partial,
                                          com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (overlay instanceof net.minecraft.client.gui.screens.LoadingOverlay loading
                && com.habitrain.core.client.title.HabiLoadingOverlayRenderer.render(loading, graphics, mouseX, mouseY)) return;
        original.call(overlay, graphics, mouseX, mouseY, partial);
    }
}
