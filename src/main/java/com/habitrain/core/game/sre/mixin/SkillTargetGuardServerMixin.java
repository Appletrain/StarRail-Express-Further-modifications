package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.api.role.v2.SkillTargetGuardApi;
import io.wifi.starrailexpress.api.RoleComponent;
import io.wifi.starrailexpress.api.RoleSkill;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.AbilityHandler;
import org.agmas.noellesroles.packet.CourierMailSendC2SPacket;
import org.agmas.noellesroles.packet.MercenaryContractSignC2SPacket;
import org.agmas.noellesroles.packet.RecorderC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Consolidated server-side skill target guard Mixin bundle backing {@link SkillTargetGuardApi}.
 */
public final class SkillTargetGuardServerMixin {
    private SkillTargetGuardServerMixin() {}

    @Mixin(value = AbilityHandler.class, remap = false)
    public abstract static class Ability {
        @Inject(method = "handlerWithTarget(Lnet/minecraft/server/level/ServerPlayer;Ljava/util/UUID;Z)V",
                at = @At("HEAD"), cancellable = true, remap = false)
        private static void habitrain$guardTarget(ServerPlayer player, UUID targetUuid, boolean possessed, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(player, targetUuid)) ci.cancel();
        }
    }

    @Mixin(value = RoleSkill.class, remap = false)
    public abstract static class RoleSkillGate {
        @Inject(method = "beginUse(Lnet/minecraft/server/level/ServerPlayer;Ljava/util/UUID;ILio/wifi/starrailexpress/api/RoleSkill$Phase;ZZ)Z",
                at = @At("HEAD"), cancellable = true, remap = false)
        private static void habitrain$guardBeginUse(ServerPlayer player, UUID target, int slot, RoleSkill.Phase phase,
                                                    boolean shifted, boolean possessed, CallbackInfoReturnable<Boolean> cir) {
            if (SkillTargetGuardApi.isServerTargetBlocked(player, target)) cir.setReturnValue(false);
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.killer.executioner.ExecutionerPlayerComponent", remap = false)
    public abstract static class Executioner {
        @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID target, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(((RoleComponent) this).getPlayer(), target)) ci.cancel();
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.killer.manipulator.ManipulatorPlayerComponent", remap = false)
    public abstract static class Manipulator {
        @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID target, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(((RoleComponent) this).getPlayer(), target)) ci.cancel();
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.killer.silencer.SilencerPlayerComponent", remap = false)
    public abstract static class Silencer {
        @Inject(method = "startSkill", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID target, CallbackInfoReturnable<Boolean> cir) {
            if (SkillTargetGuardApi.isServerTargetBlocked(((RoleComponent) this).getPlayer(), target)) cir.setReturnValue(false);
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.killer.swapper.SwapperPlayerComponent", remap = false)
    public abstract static class Swapper {
        @Inject(method = "startSwap", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID t1, UUID t2, CallbackInfo ci) {
            var self = ((RoleComponent) this).getPlayer();
            if (SkillTargetGuardApi.isServerTargetBlocked(self, t1) || SkillTargetGuardApi.isServerTargetBlocked(self, t2)) {
                ci.cancel();
            }
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.neutral.voice_changer.VoiceChangerPlayerComponent", remap = false)
    public abstract static class VoiceChanger {
        @Inject(method = "markTarget(Ljava/util/UUID;)Z", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID target, CallbackInfoReturnable<Boolean> cir) {
            if (SkillTargetGuardApi.isServerTargetBlocked(((RoleComponent) this).getPlayer(), target)) cir.setReturnValue(false);
        }
    }

    @Mixin(targets = "org.agmas.noellesroles.game.roles.killer.warlock.WarlockPlayerComponent", remap = false)
    public abstract static class Warlock {
        @Inject(method = "tryOpenDomainOn", at = @At("HEAD"), cancellable = true, remap = false)
        private void habitrain$guard(UUID target, CallbackInfoReturnable<Boolean> cir) {
            if (SkillTargetGuardApi.isServerTargetBlocked(((RoleComponent) this).getPlayer(), target)) cir.setReturnValue(false);
        }
    }

    @Mixin(value = CourierMailSendC2SPacket.class, remap = false)
    public abstract static class Courier {
        @Inject(method = "handle", at = @At("HEAD"), cancellable = true, remap = false)
        private static void habitrain$guard(CourierMailSendC2SPacket payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(ctx.player(), payload.targetUuid())) ci.cancel();
        }
    }

    @Mixin(value = MercenaryContractSignC2SPacket.class, remap = false)
    public abstract static class Mercenary {
        @Inject(method = "handle", at = @At("HEAD"), cancellable = true, remap = false)
        private static void habitrain$guard(MercenaryContractSignC2SPacket payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(ctx.player(), payload.targetUuid())) ci.cancel();
        }
    }

    @Mixin(value = RecorderC2SPacket.class, remap = false)
    public abstract static class Recorder {
        @Inject(method = "handle", at = @At("HEAD"), cancellable = true, remap = false)
        private static void habitrain$guard(RecorderC2SPacket payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
            if (SkillTargetGuardApi.isServerTargetBlocked(ctx.player(), payload.targetUuid())) ci.cancel();
        }
    }
}
