package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.GameEndTransitionScreen;
import com.habitrain.core.client.gui.RoundWelcomeAudio;
import com.habitrain.core.client.gui.RoundWelcomeHudRenderer;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.wifi.starrailexpress.client.gui.MapDetailsRenderer;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import io.wifi.starrailexpress.game.GameConstants;
import io.wifi.starrailexpress.index.TMMSounds;
import io.wifi.utils.client.betterrender.FakeGuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接管并美化上游 {@link RoundTextRenderer#renderHud} 对局开始中心欢迎报幕（{@code welcomeTime > 0}），
 * 并在开局车票转场撕裂前锁存报幕时钟，防止开场展开帧被转场遮罩吞噬。
 */
@Mixin(value = RoundTextRenderer.class, remap = false)
public abstract class RoundWelcomeHudMixin {

    @Shadow
    @Final
    private static int WELCOME_DURATION;

    @Shadow
    private static RoleAnnouncementTexts.RoleAnnouncementText roleTexts;

    @Shadow
    public static int welcomeTime;

    @Shadow
    public static int killers;

    @Shadow
    public static int targets;

    @Shadow
    private static Component copyright;

    @Shadow
    private static int copyrightWidth;

    @Inject(method = {"startWelcome", "startEnd"}, at = @At("HEAD"))
    private static void habitrain$stopPreviousBoarding(CallbackInfo ci) {
        RoundWelcomeAudio.stop();
        RoundWelcomeHudRenderer.clear();
    }

    @Inject(method = "startWelcome", at = @At("TAIL"))
    private static void habitrain$captureWelcomeRole(CallbackInfo ci) {
        RoundWelcomeHudRenderer.onUpstreamStartWelcome(roleTexts);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private static void habitrain$reconcileRelayWelcomeClock(CallbackInfo ci) {
        RoundWelcomeHudRenderer.afterUpstreamTick();
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/Level;playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFJ)V"))
    private static boolean habitrain$replaceBoardingSounds(Level level, Player player, double posX, double posY,
            double posZ, SoundEvent sound, SoundSource source, float volume, float pitch, long seed) {
        if ((sound == TMMSounds.UI_PIANO_WIN || sound == TMMSounds.UI_PIANO_LOSE)
                && Minecraft.getInstance().screen instanceof GameEndTransitionScreen transition
                && transition.hasSettlementAudio()) {
            return false;
        }
        return RoundWelcomeAudio.allowOriginal(sound, level, roleTexts);
    }

    @Inject(
            method = "renderHud",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/wifi/starrailexpress/api/GameMode;isLooseEndMode()Z"
            ),
            remap = false
    )
    private static void habitrain$renderBeautifiedWelcomeHud(
            Font renderer,
            Minecraft client,
            LocalPlayer player,
            FakeGuiGraphics context,
            float partialTicks,
            CallbackInfo ci
    ) {
        if (welcomeTime <= 0 || roleTexts == null || player == null) {
            return;
        }

        RoundWelcomeHudRenderer.setAnnouncedRole(roleTexts);
        if (welcomeTime <= WELCOME_DURATION - GameConstants.FADE_TIME + 15) {
            MapDetailsRenderer.renderHud(renderer, player, context, partialTicks);
        }
    }

    @Redirect(
            method = "renderHud",
            at = @At(
                    value = "FIELD",
                    target = "Lio/wifi/starrailexpress/client/gui/RoundTextRenderer;welcomeTime:I",
                    opcode = Opcodes.GETSTATIC,
                    ordinal = 0
            ),
            remap = false
    )
    private static int habitrain$skipOriginalWelcomeBranch() {
        return 0;
    }
}
