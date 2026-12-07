package com.habitrain.core.game.sre.mixin;

import com.habitrain.core.api.role.v2.SkillTargetGuardApi;
import io.wifi.starrailexpress.api.RoleComponent;
import io.wifi.starrailexpress.api.RoleSkill;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.AbilityHandler;
import org.agmas.noellesroles.packet.CourierMailSendC2SPacket;
import org.agmas.noellesroles.packet.MercenaryContractSignC2SPacket;
import org.agmas.noellesroles.packet.RecorderC2SPacket;
import org.agmas.noellesroles.role.ModRoles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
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
            if (target == null || !SkillTargetGuardApi.isServerTargetBlocked(player, target)) return;
            if (habitrain$requiresTarget(player, slot, shifted)) {
                cir.setReturnValue(false);
                return;
            }
            // Non-targeted / self-cast skills should not be silently swallowed just because
            // the client's crosshair happened to pass over a protected/resting/fake player.
            // Re-dispatch with target = null so the protected UUID is never exposed to handlers.
            cir.setReturnValue(RoleSkill.beginUse(player, null, slot, phase, shifted, possessed));
        }

        @Unique
        private static boolean habitrain$requiresTarget(ServerPlayer player, int requestedSlot, boolean shifted) {
            if (player == null) return false;
            var gameWorld = SREGameWorldComponent.KEY.get(player.level());
            if (gameWorld == null || !gameWorld.isRunning()) return false;
            var role = gameWorld.getRole(player);
            if (role == null) return false;
            var definitions = RoleSkill.getDefinitions(role);
            if (!definitions.isEmpty()) {
                var applicable = definitions.stream().filter(d -> d.shifted() == shifted).toList();
                if (applicable.isEmpty() && shifted) {
                    applicable = definitions.stream().filter(d -> !d.shifted() && !d.modeSwitch()).toList();
                }
                if (applicable.isEmpty()) return false;
                var ability = SREAbilityPlayerComponent.KEY.get(player);
                int slot = requestedSlot < 0 ? ability.getSelectedSkill() : requestedSlot;
                slot = Math.floorMod(slot, applicable.size());
                return applicable.get(slot).withTarget();
            }
            var roleId = role.identifier();
            return roleId.equals(ModRoles.EXAMPLER_ID) || roleId.equals(ModRoles.IMITATOR_ID);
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
