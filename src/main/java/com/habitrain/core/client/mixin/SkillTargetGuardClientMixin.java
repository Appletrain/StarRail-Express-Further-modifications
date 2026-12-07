package com.habitrain.core.client.mixin;

import com.habitrain.core.api.role.v2.SkillTargetGuardApi;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import org.agmas.noellesroles.client.ClientAbilityHandler;
import org.agmas.noellesroles.client.PointerClientHandle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Environment(EnvType.CLIENT)
public final class SkillTargetGuardClientMixin {
    private SkillTargetGuardClientMixin() {}

    @Mixin(value = ClientAbilityHandler.class, remap = false)
    public abstract static class ClientAbility {
        @Inject(method = "findTarget", at = @At("RETURN"), cancellable = true, remap = false)
        private static void habitrain$filterTarget(Minecraft client, CallbackInfoReturnable<UUID> cir) {
            UUID target = cir.getReturnValue();
            if (target != null && SkillTargetGuardApi.isClientTargetUuidBlocked(target)) {
                cir.setReturnValue(null);
            }
        }
    }

    @Mixin(value = PointerClientHandle.class, remap = false)
    public abstract static class Pointer {
        @Inject(method = "tick", at = @At("TAIL"), remap = false)
        private static void habitrain$filterCrosshair(Minecraft client, CallbackInfo ci) {
            if (client != null && SkillTargetGuardApi.isClientTargetEntityBlocked(client.crosshairPickEntity)) {
                client.crosshairPickEntity = null;
            }
        }
    }
}
