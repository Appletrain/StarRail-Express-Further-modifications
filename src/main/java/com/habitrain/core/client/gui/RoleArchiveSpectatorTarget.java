package com.habitrain.core.client.gui;

import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.RoleNameRenderer;
import io.wifi.starrailexpress.event.client.OnRenderRoleName;
import io.wifi.starrailexpress.game.GameUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.agmas.noellesroles.game.roles.neutral.pelican.PelicanManager;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Function;

/**
 * 解析旁观者在局内按 {@code U} 时希望查看的对方玩家职业：
 * <ul>
 *   <li>优先读取当前附身观察的玩家（{@code mc.getCameraEntity()}）；</li>
 *   <li>未附身时沿当前准星方向做视线检测，查找正对着的有职业玩家。</li>
 * </ul>
 * 仅对局运行中且本地玩家处于允许查看他人身份的旁观/创造状态生效，严格排除存活玩家、
 * 存活双人格、死亡惩罚及鹈鹕吞咽状态，避免泄露对局情报。
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveSpectatorTarget {

    static final float MIN_INSPECT_RANGE = 16.0f;

    private RoleArchiveSpectatorTarget() {
    }

    static boolean isEligibleRequest(@Nullable RoleIntroScreenRegistry.Request request,
                                     @Nullable Player localPlayer) {
        return request != null
                && localPlayer != null
                && request.parent() == null
                && request.player() == localPlayer
                && request.initialModifier() == null;
    }

    static boolean canInspectOtherPlayers(boolean gameRunning,
                                          boolean isSpectatingOrCreative,
                                          boolean hasDeathPenalty,
                                          boolean isPelicanStashed) {
        return gameRunning
                && isSpectatingOrCreative
                && !hasDeathPenalty
                && !isPelicanStashed;
    }

    /**
     * 纯函数目标解析（供单元测试直接覆盖优先级边界）：
     * <ul>
     *   <li>若镜头附身在其他实体上（{@code cameraEntity != null && cameraEntity != self}），
     *       仅读取该附身实体的职业，不再回退到视线射线；</li>
     *   <li>否则优先取准星射线命中的有职业玩家，再兜底取 {@code crosshairTarget}。</li>
     * </ul>
     */
    static <E, R> @Nullable R resolveTargetRole(@Nullable E self,
                                                @Nullable E cameraEntity,
                                                @Nullable E raycastTarget,
                                                @Nullable E crosshairTarget,
                                                Function<E, @Nullable R> roleLookup) {
        if (self == null || roleLookup == null) {
            return null;
        }
        if (cameraEntity != null && cameraEntity != self) {
            return roleLookup.apply(cameraEntity);
        }
        if (raycastTarget != null && raycastTarget != self) {
            R role = roleLookup.apply(raycastTarget);
            if (role != null) {
                return role;
            }
        }
        if (crosshairTarget != null && crosshairTarget != self) {
            return roleLookup.apply(crosshairTarget);
        }
        return null;
    }

    static @Nullable SRERole resolve(@Nullable RoleIntroScreenRegistry.Request request) {
        if (request == null
                || request.parent() != null
                || request.player() == null
                || request.initialModifier() != null) {
            return null;
        }
        return resolve(Minecraft.getInstance(), request);
    }

    static @Nullable SRERole resolve(@Nullable Minecraft mc,
                                     @Nullable RoleIntroScreenRegistry.Request request) {
        if (mc == null || mc.player == null || mc.level == null) {
            return null;
        }
        Player self = mc.player;
        if (!isEligibleRequest(request, self)) {
            return null;
        }
        boolean gameRunning = SREClient.gameComponent != null && SREClient.gameComponent.isRunning();
        if (!canInspectOtherPlayers(
                gameRunning,
                GameUtils.isPlayerSpectatingOrCreative(self),
                DeathPenaltyComponent.hasPenalty(self),
                PelicanManager.isStashed(self))) {
            return null;
        }

        Entity cameraEntity = mc.getCameraEntity();
        Player raycastTarget = null;
        if (cameraEntity == null || cameraEntity == self) {
            raycastTarget = raycastLookedAtPlayer(self);
        }

        return resolveTargetRole(
                self,
                cameraEntity,
                raycastTarget,
                mc.crosshairPickEntity,
                RoleArchiveSpectatorTarget::lookupPlayerRole);
    }

    private static @Nullable SRERole lookupPlayerRole(@Nullable Entity entity) {
        if (!(entity instanceof Player target) || SREClient.gameComponent == null) {
            return null;
        }
        return SREClient.gameComponent.getRole(target);
    }

    private static @Nullable Player raycastLookedAtPlayer(Player self) {
        float range = Math.max(MIN_INSPECT_RANGE, resolveInspectRange(self));
        Vec3 eyePos = self.getEyePosition();
        Vec3 look = self.getViewVector(1.0F);
        Vec3 endPos = eyePos.add(look.scale(range));

        // VISUAL 通道阻挡实心墙体，同时允许旁观者透过车厢玻璃窗查看窗内玩家。
        BlockHitResult blockHit = self.level().clip(new ClipContext(
                eyePos, endPos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
        double maxDistSq = range * range;
        if (blockHit.getType() != HitResult.Type.MISS) {
            endPos = blockHit.getLocation();
            maxDistSq = eyePos.distanceToSqr(endPos);
        }

        AABB searchBox = self.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                self,
                eyePos,
                endPos,
                searchBox,
                entity -> entity instanceof Player candidate
                        && candidate != self
                        && lookupPlayerRole(candidate) != null,
                maxDistSq);
        return entityHit != null && entityHit.getEntity() instanceof Player lookedAt ? lookedAt : null;
    }

    private static float resolveInspectRange(Player self) {
        float range = RoleNameRenderer.getPlayerRange(self);
        Optional<Float> override = OnRenderRoleName.RENDER_RANGE.invoker().getPlayerRange(self, range);
        return override.orElse(range);
    }
}
