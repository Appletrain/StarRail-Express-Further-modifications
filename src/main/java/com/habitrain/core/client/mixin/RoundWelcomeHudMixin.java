package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.GameEndTransitionScreen;
import com.habitrain.core.client.gui.RoundWelcomeAudio;
import com.habitrain.core.client.gui.RoundWelcomeHudRenderer;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.wifi.starrailexpress.api.GameMode;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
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
 * 接管并美化上游 {@link RoundTextRenderer#renderHud} 对局开始中心欢迎报幕（{@code welcomeTime > 0}）。
 *
 * <p>严格保留上游 {@code OptimizedTextRenderer.INSTANCE.isTickDirty()} 节流、
 * {@link MapDetailsRenderer#renderHud} 调用时机、{@code isLooseEnds} 分支，
 * 以及对局结束（{@code endTime > 0}）的原有 HUD；仅在结算转场接管时跳过旧胜负钢琴。</p>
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

        if (welcomeTime <= WELCOME_DURATION - GameConstants.FADE_TIME + 15) {
            MapDetailsRenderer.renderHud(renderer, player, context, partialTicks);
        }

        GameMode gamemode = SREGameWorldComponent.KEY.get(player.level()).getGameMode();
        RoundWelcomeHudRenderer.renderWelcomeHud(renderer, context, welcomeTime, roleTexts,
                gamemode.isLooseEndMode(), killers, targets, client.options.screenEffectScale().get() <= 0.01);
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
