package com.habitrain.core.client.role;

import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.client.drone.DroneEquipmentModels;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.GameEndTransitionScreen;
import com.habitrain.core.client.gui.VoteLaunchTransitionScreen;
import com.habitrain.core.client.role.sre.HabiRoleClientHooks;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.game.sre.role.component.FlowerGirlComponent;
import com.habitrain.core.game.sre.role.drone.DroneRules;
import com.habitrain.core.game.sre.role.drone.ReconDroneEntity;
import com.habitrain.core.game.sre.role.sins.component.PrideComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.tailor.TailorDollEntity;
import com.habitrain.core.network.DroneStatePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.registry.ClientRoleController;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.contract.client.ClientCameraCutRegistry;
import io.wifi.starrailexpress.game.GameUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Client-side role rendering and input. No Minecraft mixin knows about a particular role. */
abstract class CoreRoleView implements ClientRoleController {
    private boolean inPauseSubmenu;

    @Override public Integer outline(Entity entity) {
        if (entity instanceof TailorDollEntity doll) {
            var color = DollTailorClient.highlight(doll);
            if (color.isPresent()) return color.getAsInt();
        }
        var color = DroneOperatorClient.scanOutlineColor(entity);
        return color.isPresent() ? color.getAsInt() : null;
    }

    @Override public Boolean glow(Entity entity) {
        if (DollTailorClient.hidden(entity)) return false;
        if (entity instanceof TailorDollEntity doll) return DollTailorClient.highlight(doll).isPresent();
        if (DroneOperatorClient.scanOutlineColor(entity).isPresent()) return true;
        if (!(entity instanceof Player target) || !GameUtils.isPlayerAliveAndSurvival(target)) return null;
        Player viewer = Minecraft.getInstance().player;
        if (viewer == null) return null;
        var pride = PrideComponent.KEY.getNullable(target);
        if (pride != null && pride.isWeaponImmune()) return true;
        var flowers = FlowerGirlComponent.KEY.getNullable(viewer);
        if (flowers != null && GameUtils.isPlayerAliveAndSurvival(viewer) && flowers.highlights(target.getUUID())) return true;
        return null;
    }

    @Override public boolean turn(double yaw, double pitch) {
        if (DollTailorClient.casting()) return true;
        if (DroneOperatorClient.isPilotingFpv()) {
            DroneOperatorClient.onMouseTurn(yaw, pitch);
            return true;
        }
        return ClientInputLockApi.isLocked(Minecraft.getInstance().player, ClientInputLockApi.LOCK_CAMERA_ROTATION);
    }

    @Override public ClientCameraCutRegistry.Shot camera(Entity focusedEntity, float partialTick) {
        if (focusedEntity == null || !DroneOperatorClient.isCameraControlledByDrone()) {
            return null;
        }
        ReconDroneEntity drone = DroneOperatorClient.activeDroneEntity();
        if (drone == null) {
            return null;
        }

        Vec3 playerEye = focusedEntity.getEyePosition(partialTick);
        float playerYaw = focusedEntity.getViewYRot(partialTick);
        float playerPitch = focusedEntity.getViewXRot(partialTick);

        float targetYaw;
        float targetPitch;
        if (drone.chargeTicks() > 0) {
            targetYaw = drone.getViewYRot(partialTick);
            targetPitch = drone.getViewXRot(partialTick);
        } else if (DroneOperatorClient.isPilotingFpv()) {
            targetYaw = DroneOperatorClient.fpvYaw();
            targetPitch = DroneOperatorClient.fpvPitch();
        } else {
            targetYaw = drone.getViewYRot(partialTick);
            targetPitch = drone.getViewXRot(partialTick);
        }
        targetPitch = Mth.clamp(
                targetPitch - DroneOperatorClient.getDroneRecoilPitch(drone.getId(), partialTick) * 9.0F,
                -89.0F,
                89.0F
        );

        Vec3 droneCenter = drone.getPosition(partialTick).add(0.0D, 0.18D, 0.0D);
        Vec3 noseDir = Vec3.directionFromRotation(targetPitch, targetYaw);
        Vec3 droneCamPos = droneCenter.add(noseDir.scale(0.16D));

        byte tm = DroneOperatorClient.state().transitionMode();
        int tt = DroneOperatorClient.state().transitionTicks();

        if (tm == DroneStatePayload.TRANSITION_DEPLOYING) {
            float progress = Mth.clamp(1.0F - (tt - partialTick) / (float) DroneRules.DEPLOY_TICKS, 0.0F, 1.0F);
            float eased = progress * progress * (3.0F - 2.0F * progress);
            Vec3 pos = playerEye.lerp(droneCamPos, eased);
            return new ClientCameraCutRegistry.Shot(pos, Mth.rotLerp(eased, playerYaw, targetYaw),
                    Mth.lerp(eased, playerPitch, targetPitch), false);
        } else if (tm == DroneStatePayload.TRANSITION_RECALLING) {
            float progress = Mth.clamp((tt - partialTick) / (float) DroneRules.RECALL_TICKS, 0.0F, 1.0F);
            float eased = progress * progress * (3.0F - 2.0F * progress);
            Vec3 pos = playerEye.lerp(droneCamPos, eased);
            return new ClientCameraCutRegistry.Shot(pos, Mth.rotLerp(eased, playerYaw, targetYaw),
                    Mth.lerp(eased, playerPitch, targetPitch), false);
        } else {
            return new ClientCameraCutRegistry.Shot(droneCamPos, targetYaw, targetPitch, false);
        }
    }

    @Override public boolean suppressBobbing() { return DroneOperatorClient.isCameraControlledByDrone(); }

    @Override public boolean hurtCamera(PoseStack poses) {
        if (!suppressBobbing()) return false;
        float roll = DroneOperatorClient.cameraRollDegrees();
        if (Math.abs(roll) > 0.01F) poses.mulPose(Axis.ZP.rotationDegrees(roll));
        return true;
    }

    @Override public double fov(double current) {
        return DroneOperatorClient.isPilotingFpv() ? current * DroneOperatorClient.fovMultiplier() : current;
    }

    @Override public void afterRender() {
        Minecraft client = Minecraft.getInstance();
        if (!SlothComponent.isSleepingSloth(client.player) || client.screen != null) return;
        GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), HabiRoleClientHooks.SLOTH_SLEEP_CURTAIN_ARGB);
        graphics.flush();
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
    }

    @Override public boolean renderHands(float partialTicks, PoseStack poseStack,
            MultiBufferSource.BufferSource bufferSource, int combinedLight, ArmRenderer renderer) {
        if (DroneOperatorClient.isCameraControlledByDrone()) {
            return false;
        }
        float progress = DroneOperatorClient.getFirstPersonUnboxProgress(partialTicks);
        if (progress < 0.0F) {
            return false;
        }

        float timeSec = (DroneOperatorClient.clientTicks() + partialTicks) / 20.0F;
        DroneEquipmentModels.renderFirstPersonDroneUnbox(
                poseStack,
                bufferSource,
                combinedLight,
                progress,
                timeSec,
                renderer::render
        );
        bufferSource.endBatch();
        return true;
    }

    @Override public boolean key(long window, int key, int scanCode, int action) {
        var client = Minecraft.getInstance();
        if (window != client.getWindow().getWindow()) return false;
        DroneOperatorClient.onRawKeyEvent(key, scanCode, action);
        return client.screen == null && DroneOperatorClient.isPilotingFpv() && !DroneOperatorClient.isSystemBypassKey(key);
    }

    @Override public boolean button(long window, int button, int action, int mods) {
        var client = Minecraft.getInstance();
        if (window != client.getWindow().getWindow() || client.screen != null) return false;
        if (DroneOperatorClient.isPilotingFpv()) {
            if (client.mouseHandler.isMouseGrabbed()) {
                DroneOperatorClient.onRawMouseButton(button, action);
            } else if (action == GLFW.GLFW_PRESS && client.isWindowActive()) {
                DroneOperatorClient.latchCurrentButtonsBeforeRefocus();
                client.mouseHandler.grabMouse();
            }
            return true;
        }
        return client.player != null && ClientInputLockApi.MOUSE_BUTTON.invoker().consume(client.player, button, action, mods);
    }

    @Override public boolean scroll(long window, double xOffset, double yOffset) {
        var client = Minecraft.getInstance();
        return window == client.getWindow().getWindow() && client.screen == null && client.player != null
                && (ClientInputLockApi.SCROLL.invoker().consume(client.player, xOffset, yOffset)
                || ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_HOTBAR_SWITCH));
    }

    @Override public double[] look(double x, double y) {
        var client = Minecraft.getInstance();
        return client.player != null && client.screen == null ? ClientInputLockApi.applyLook(x, y) : null;
    }

    @Override public Boolean startAttack() {
        var client = Minecraft.getInstance();
        if (DroneOperatorClient.handleFpvAttackClick() || blockAttack()) return false;
        if (client.player != null && client.screen == null
                && ClientInputLockApi.START_ATTACK.invoker().consume(client.player)) return true;
        return null;
    }

    @Override public boolean blockAttack() {
        return ClientInputLockApi.isLocked(Minecraft.getInstance().player, ClientInputLockApi.LOCK_ATTACK_AND_USE);
    }

    @Override public Integer useItemDelay() {
        return DroneOperatorClient.handleStartUseItem(Minecraft.getInstance()) ? 6 : null;
    }

    private boolean rejectFpvScreen(Screen nextScreen) {
        if (nextScreen == null || !DroneOperatorClient.isPilotingFpv()) {
            return false;
        }
        // Allow sub-menus opened from an already-allowed screen (e.g. Pause -> Options -> Controls)
        if (Minecraft.getInstance().screen != null) {
            return false;
        }
        if (nextScreen instanceof PauseScreen
                || nextScreen instanceof DeathScreen
                || nextScreen instanceof ReceivingLevelScreen
                || nextScreen instanceof DisconnectedScreen
                || nextScreen instanceof VoteLaunchTransitionScreen
                || nextScreen instanceof GameEndTransitionScreen) {
            return false;
        }
        // Native votes have a typed check. Keep the existing fallback for third-party vote screens.
        if (io.wifi.starrailexpress.api.role.RoleClient.isMeetingScreen(nextScreen)
                || nextScreen.getClass().getSimpleName().contains("Vote")) {
            return false;
        }
        return true;
    }

    @Override public boolean blockScreen(Screen screen) {
        if (rejectFpvScreen(screen)) return true;
        Minecraft client = Minecraft.getInstance();
        if (screen == null || client.player == null
                || screen instanceof VoteLaunchTransitionScreen || screen instanceof GameEndTransitionScreen) {
            inPauseSubmenu = false;
            return false;
        }
        int mask = ClientInputLockApi.computeActiveLockMask(client.player);
        if ((mask & ClientInputLockApi.LOCK_INVENTORY_SCREEN) != 0
                && (screen instanceof InventoryScreen || screen instanceof LimitedInventoryScreen)) return true;
        if ((mask & ClientInputLockApi.LOCK_CHAT_INPUT) != 0 && screen instanceof ChatScreen) return true;
        if (!SlothComponent.isSleepingSloth(client.player)) {
            inPauseSubmenu = false;
            return false;
        }
        if (screen instanceof PauseScreen) inPauseSubmenu = true;
        return !inPauseSubmenu && !(screen instanceof DeathScreen) && !(screen instanceof DisconnectedScreen)
                && !(screen instanceof GenericMessageScreen) && !(screen instanceof ReceivingLevelScreen);
    }
}
