package com.habitrain.core.client.mixin;

import net.minecraft.client.KeyMapping;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.GameEndOverlayState;
import com.habitrain.core.client.gui.GameEndTransitionScreen;
import com.habitrain.core.client.gui.VoteLaunchOverlayState;
import com.habitrain.core.client.gui.VoteLaunchTransitionScreen;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.client.title.HabiKineticUiController;
import com.habitrain.core.client.title.HabiLoadingFramePumper;
import com.habitrain.core.client.title.HabiMinecraftRunTickAccess;
import com.habitrain.core.client.title.HabiWorldEntrySession;
import com.habitrain.core.game.sre.role.component.FlowerGirlComponent;
import com.habitrain.core.game.sre.role.sins.component.PrideComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.tailor.TailorDollEntity;
import com.habitrain.core.scene.client.replay.ReplayBoardButtons;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.wifi.starrailexpress.game.GameUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.habitrain.core.api.client.input.ClientInputLockApi;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/**
 * Observes screen transitions on {@link Minecraft} so {@link HabiWorldEntrySession} stays
 * seamlessly alive across the world-entry screen chain, exposes {@code runTick(boolean)} for
 * loading frame pumping, and smooths {@code doWorldLoad}'s blind spin and double sleep.
 */
@Environment(EnvType.CLIENT)
@Mixin(Minecraft.class)
public abstract class CoreClientInputAndScreenAdapterMixin implements HabiMinecraftRunTickAccess {

    @Shadow private boolean clientLevelTeardownInProgress;

    @Invoker("runTick")
    @Override
    public abstract void habitrain$invokeRunTick(boolean renderLevel);

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private @Nullable Screen habitrain$redirectTitleScreen(@Nullable Screen screen) {
        Minecraft mc = (Minecraft) (Object) this;
        if (HabiKineticUiController.shouldRedirectToAppleTrainTitle(
                screen, mc.level != null, this.clientLevelTeardownInProgress)) {
            return new com.habitrain.core.client.title.HabiTitleScreen();
        }
        return screen;
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void habitrain$onSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        HabiWorldEntrySession.getInstance().onScreenChanged((Minecraft) (Object) this, screen);
    }

    @Inject(method = "forceSetScreen", at = @At("HEAD"))
    private void habitrain$onForceSetScreen(@Nullable Screen screen, CallbackInfo ci) {
        HabiWorldEntrySession.getInstance().onScreenChanged((Minecraft) (Object) this, screen);
    }

    @WrapOperation(
            method = "runTick",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I")
    )
    private int habitrain$capLoadingCatchupTicks(int a, int b, Operation<Integer> original) {
        return original.call(HabiLoadingFramePumper.catchupLimit((Minecraft) (Object) this, a), b);
    }

    @Inject(method = "doWorldLoad", at = @At("HEAD"))
    private void habitrain$ensureTunnelOnDoWorldLoad(
            LevelStorageSource.LevelStorageAccess levelStorage,
            PackRepository packRepository,
            WorldStem worldStem,
            boolean newWorld,
            CallbackInfo ci
    ) {
        String worldName = worldStem != null && worldStem.worldData() != null
                ? worldStem.worldData().getLevelName()
                : (levelStorage != null ? levelStorage.getLevelId() : null);
        String routeSub = newWorld ? "NEW WORLD // SPAWN RAIL" : "LOCAL WORLD // SPAWN RAIL";
        HabiWorldEntrySession.getInstance().ensureActiveForWorldScreen(
                (Minecraft) (Object) this, worldName, routeSub);
    }

    @WrapOperation(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V")
    )
    private void habitrain$pumpDuringDoWorldLoadSpin(Operation<Void> original) {
        if (!HabiLoadingFramePumper.pumpWorldLoadSpin((Minecraft) (Object) this)) original.call();
    }

    @Inject(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;runTick(Z)V")
    )
    private void habitrain$markDoWorldLoadFrameStart(CallbackInfo ci) {
        HabiLoadingFramePumper.markDoWorldLoadFrameStart();
    }

    @WrapOperation(
            method = "doWorldLoad",
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;sleep(J)V")
    )
    private void habitrain$adaptiveDoWorldLoadSleep(long millis, Operation<Void> original) {
        long remaining = HabiLoadingFramePumper.worldLoadSleepMillis((Minecraft) (Object) this, millis);
        if (remaining > 0L) original.call(remaining);
    }

    @Shadow private int rightClickDelay;
    @Shadow @Nullable public Screen screen;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void habitrain$attack(CallbackInfoReturnable<Boolean> cir) {
        Minecraft client = (Minecraft) (Object) this;
        if (DroneOperatorClient.handleFpvAttackClick() || ClientInputLockApi.isLocked(
                client.player, ClientInputLockApi.LOCK_ATTACK_AND_USE)) {
            cir.setReturnValue(false);
        } else if (client.player != null && client.screen == null
                && ClientInputLockApi.START_ATTACK.invoker().consume(client.player)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void habitrain$blockHeldAttack(boolean attacking, CallbackInfo ci) {
        if (attacking && ClientInputLockApi.isLocked(
                ((Minecraft) (Object) this).player, ClientInputLockApi.LOCK_ATTACK_AND_USE)) ci.cancel();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void habitrain$useItem(CallbackInfo ci) {
        Minecraft client = (Minecraft) (Object) this;
        if (DroneOperatorClient.handleStartUseItem(client)) {
            this.rightClickDelay = 6;
            ci.cancel();
            return;
        }
        if (ClientInputLockApi.isLocked(client.player, ClientInputLockApi.LOCK_ATTACK_AND_USE)) {
            ci.cancel();
            return;
        }
        int delay = ReplayBoardButtons.handleUseWithDelay(client);
        if (delay >= 0) {
            this.rightClickDelay = delay;
            ci.cancel();
        }
    }

    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void habitrain$resolveGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (DollTailorClient.hidden(entity)) {
            cir.setReturnValue(false);
            return;
        }
        if (entity instanceof TailorDollEntity doll) {
            cir.setReturnValue(DollTailorClient.highlight(doll).isPresent());
            return;
        }
        if (DroneOperatorClient.scanOutlineColor(entity).isPresent()) {
            cir.setReturnValue(true);
            return;
        }
        if (cir.getReturnValueZ() || !(entity instanceof Player target)
                || !GameUtils.isPlayerAliveAndSurvival(target)) return;
        Player viewer = Minecraft.getInstance().player;
        if (viewer == null) return;
        if (PrideComponent.KEY.get(target).isWeaponImmune()
                || (GameUtils.isPlayerAliveAndSurvival(viewer)
                    && FlowerGirlComponent.KEY.get(viewer).highlights(target.getUUID()))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void habitrain$blockNonSystemScreensDuringFpv(Screen nextScreen, CallbackInfo ci) {
        if (nextScreen == null || !DroneOperatorClient.isPilotingFpv()) {
            return;
        }
        // Allow sub-menus opened from an already-allowed screen (e.g. Pause -> Options -> Controls)
        if (this.screen != null) {
            return;
        }
        if (nextScreen instanceof PauseScreen
                || nextScreen instanceof DeathScreen
                || nextScreen instanceof ReceivingLevelScreen
                || nextScreen instanceof DisconnectedScreen
                || nextScreen instanceof VoteLaunchTransitionScreen
                || nextScreen instanceof GameEndTransitionScreen) {
            return;
        }
        String className = nextScreen.getClass().getName();
        if (className.startsWith("net.exmo.sre.meeting.") || nextScreen.getClass().getSimpleName().contains("Vote")) {
            return;
        }
        ci.cancel();
    }

    @Unique
    private boolean habitrain$inPauseSubmenu;

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void habitrain$lockSleepingSlothScreens(Screen screen, CallbackInfo ci) {
        @SuppressWarnings("resource") // Mixin targets Minecraft's shared client instance.
        Minecraft client = (Minecraft) (Object) this;
        // 开局/结束转场激活期间，拦截外部 setScreen(null)（SRE CloseUiPayload 的客户端实现），
        // 避免转场被原版「关闭界面」包提前结束。转场自身的 completeTransition 会先
        // scheduleGrace（active=false）再 setScreen(null)，不会被误拦。
        if (screen == null
                && ((client.screen instanceof VoteLaunchTransitionScreen && VoteLaunchOverlayState.isActive())
                || (client.screen instanceof GameEndTransitionScreen && GameEndOverlayState.isActive()))) {
            // 关闭请求只是延后：开局转场结束时不能再把被要求关闭的界面（如商店页）交还回来。
            if (client.screen instanceof VoteLaunchTransitionScreen transition) {
                transition.markCloseRequested();
            }
            ci.cancel();
            return;
        }
        // 前景视频导出期间，拦截外部 CloseUiPayload（setScreen(null)）与上游自动弹出的地图投票屏，
        // 避免开局瞬间短暂关屏或投票弹屏强制中断导出。leaveForeground/onClose 会先清除前景标志再切屏。
        if (com.habitrain.core.scene.client.replay.ReplayExportClient.shouldBlockExternalScreen(client.screen, screen)) {
            ci.cancel();
            return;
        }
        if (screen == null) {
            this.habitrain$inPauseSubmenu = false;
            return;
        }
        if (client.player == null) {
            this.habitrain$inPauseSubmenu = false;
            return;
        }
        // 结算/开局转场必须能覆盖沉睡中的懒惰玩家；否则动画会被本 Mixin 拦截。
        if (screen instanceof VoteLaunchTransitionScreen || screen instanceof GameEndTransitionScreen) {
            this.habitrain$inPauseSubmenu = false;
            return;
        }
        int mask = ClientInputLockApi.computeActiveLockMask(client.player);
        boolean inventoryLocked = (mask & ClientInputLockApi.LOCK_INVENTORY_SCREEN) != 0;
        boolean chatLocked = (mask & ClientInputLockApi.LOCK_CHAT_INPUT) != 0;
        if ((inventoryLocked && (screen instanceof InventoryScreen || screen instanceof LimitedInventoryScreen))
                || (chatLocked && screen instanceof ChatScreen)) {
            ci.cancel();
            return;
        }
        if (!SlothComponent.isSleepingSloth(client.player)) {
            this.habitrain$inPauseSubmenu = false;
            return;
        }

        if (screen instanceof PauseScreen) {
            this.habitrain$inPauseSubmenu = true;
            return;
        }
        if (this.habitrain$inPauseSubmenu
                || screen instanceof DeathScreen
                || screen instanceof DisconnectedScreen
                || screen instanceof GenericMessageScreen
                || screen instanceof ReceivingLevelScreen) {
            return;
        }
        ci.cancel();
    }

    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
    private boolean habitrain$inventoryClick(KeyMapping key, Operation<Boolean> original) {
        var client = (Minecraft) (Object) this;
        if (client.options == null || key != client.options.keyInventory) return original.call(key);
        return ClientInputLockApi.inventoryClick(() -> original.call(key));
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;tick()V"))
    private void habitrain$menuMusic(net.minecraft.client.sounds.MusicManager music, Operation<Void> original) {
        if (com.habitrain.core.client.title.HabiBootAudioEngine.getInstance().isBlockingVanillaMusic()
                || HabiWorldEntrySession.getInstance().isActive()) {
            if (music.currentMusic != null) {
                Minecraft.getInstance().getSoundManager().stop(music.currentMusic);
                music.currentMusic = null;
            }
        } else {
            original.call(music);
        }
    }
}
