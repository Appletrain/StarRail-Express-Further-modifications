package com.habitrain.core.client.role;

import com.habitrain.core.client.drone.DroneOperatorEquipmentLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import io.wifi.starrailexpress.contract.client.PlayerPoseRenderRegistry;
import io.wifi.starrailexpress.contract.client.PlayerDimensionsAndRenderApi;
import io.wifi.starrailexpress.contract.client.ClientCameraCutRegistry;
import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.client.audio.SwiftWindPsychoAudioBoost;
import com.habitrain.core.client.drone.DroneEquipmentModels;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import com.mojang.blaze3d.audio.SoundBuffer;
import com.mojang.blaze3d.vertex.PoseStack;
import io.wifi.starrailexpress.api.registry.RoleClientBootstrap;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.FiniteAudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Core input locks and equipment use the same client entrypoint as add-on roles. */
public final class CoreRoleController extends CoreRoleView implements RoleClientBootstrap {
    @Override public void register(Context context) {
        context.registerController(ResourceLocation.parse("habitrain_core:player_controls"), this);
        PlayerPoseRenderRegistry.BEFORE_SETUP.register(CorePlayerPoses::reset);
        PlayerPoseRenderRegistry.AFTER_SETUP.register(CorePlayerPoses::sew);
        PlayerPoseRenderRegistry.AFTER_SETUP.register(CorePlayerPoses::pilot);
        PlayerDimensionsAndRenderApi.HIDE_HANDS.register(player -> DroneOperatorClient.isCameraControlledByDrone());
        ClientCameraCutRegistry.registerImpulse(ResourceLocation.parse("habitrain_core:tailor"), (entity, partialTick) -> {
            float offset = DollTailorClient.cameraPitch(0);
            return offset == 0 ? null : new ClientCameraCutRegistry.Rotation(0, offset);
        });
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, contextProvider) -> {
            if (renderer instanceof PlayerRenderer players) helper.register(new DroneOperatorEquipmentLayer(players));
        });
    }

    @Override public boolean exclusive(KeyMapping key) { return DroneOperatorClient.isDroneExclusiveKey(key); }
    @Override public boolean disjoint(KeyMapping a, KeyMapping b) { return DroneOperatorClient.areContextDisjointKeys(a, b); }

    private static boolean hotbarLocked(KeyMapping self) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.options == null || client.player == null) return false;
        if (self.same(client.options.keySwapOffhand)) {
            return ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_HOTBAR_SWITCH);
        }
        for (var slot : client.options.keyHotbarSlots) {
            if (self.same(slot)) return ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_HOTBAR_SWITCH);
        }
        return false;
    }

    @Override public boolean suppress(KeyMapping key, KeyAction action) {
        if (DroneOperatorClient.shouldSuppressVanillaKeyMapping()) return true;
        if (action == KeyAction.MOUSE) return false;
        if (action == KeyAction.DOWN) {
            var client = Minecraft.getInstance();
            if (client != null && client.options != null && client.player != null) {
                var keys = client.options;
                if ((key == keys.keyUp || key == keys.keyDown || key == keys.keyLeft || key == keys.keyRight || key == keys.keySprint)
                        && ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_MOVEMENT)) return true;
                if (key == keys.keyJump && ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_JUMP)) return true;
                if (key == keys.keyShift && ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_SNEAK)) return true;
            }
        }
        return hotbarLocked(key);
    }

    @Override public boolean suppressRaw(int key) {
        return DroneOperatorClient.shouldSuppressVanillaKeyMapping() && !DroneOperatorClient.isSystemBypassKey(key);
    }

    @Override public void movement(Input input) {
        ClientInputLockApi.applyMovement(input);
        int mask = ClientInputLockApi.computeActiveLockMask(Minecraft.getInstance().player);
        if ((mask & ClientInputLockApi.LOCK_MOVEMENT) != 0) {
            input.leftImpulse = input.forwardImpulse = 0;
            input.up = input.down = input.left = input.right = false;
        }
        if ((mask & ClientInputLockApi.FORCE_JUMP) != 0) input.jumping = true;
        if ((mask & ClientInputLockApi.LOCK_JUMP) != 0) input.jumping = false;
        if (DroneOperatorClient.isPilotingFpv() || DollTailorClient.casting()
                || (mask & ClientInputLockApi.LOCK_SNEAK) != 0) input.shiftKeyDown = false;
        if ((mask & ClientInputLockApi.LOCK_FORCE_SNEAK) != 0) input.shiftKeyDown = true;
    }

    @Override public boolean breakBlock(LocalPlayer player, BlockPos pos) { return WrathComponent.canPryDoorWithBat(player, pos); }
    @Override public boolean defer(Runnable action) { return ClientInputLockApi.defer(action); }
    @Override public boolean blocksItem(InteractionHand hand) { return ClientInputLockApi.blocksItem(hand); }

    @Override public boolean hideHandItem(Player player) {
        int pose = DroneOperatorClient.getThirdPersonOperatorPose(player);
        return pose == DroneOperatorClient.POSE_PILOTING || pose == DroneOperatorClient.POSE_BATTERY_SWAP
                || pose == DroneOperatorClient.POSE_UNBOX;
    }

    @Override public boolean renderItem(ItemStack stack, ItemDisplayContext context, boolean leftHand,
            PoseStack poses, MultiBufferSource buffers, int light) {
        return DroneEquipmentModels.renderCustomDroneItem(stack, context, leftHand, poses, buffers, light);
    }

    @Override public boolean sound(ResourceLocation id, SoundSource source, float volume, float pitch, long seed) {
        if (!SwiftWindPsychoAudioBoost.SOUND_ID.equals(id)) return false;
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(id, source, volume, pitch,
                RandomSource.create(seed), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        return true;
    }

    @Override public CompletableFuture<SoundBuffer> buffer(ResourceLocation path, ResourceProvider resources) {
        if (!SwiftWindPsychoAudioBoost.SOUND_FILE.equals(path)) return null;
        return CompletableFuture.supplyAsync(() -> {
            try (InputStream is = resources.open(path); FiniteAudioStream stream = new JOrbisAudioStream(is)) {
                var enhanced = SwiftWindPsychoAudioBoost.enhancePcm16(stream.readAll(), stream.getFormat());
                return new SoundBuffer(enhanced.data(), enhanced.format());
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.nonCriticalIoPool());
    }

    @Override public void viewDistance(int chunks) {
        com.habitrain.core.scene.client.SceneProjectionDiagnostics.setServerViewDistanceChunks(chunks);
    }
}
