package com.habitrain.core.api;

import com.habitrain.core.api.spi.CoreSpi;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;

/**
 * 跨模组药水效果所有权公开接口。
 *
 * <p>各模组/机制在给玩家施加共享 {@link MobEffect}（如发光、黑暗、技能封印、缓慢）时调用
 * {@link #claim} 声明来源键；清理时调用 {@link #releaseAndRemoveIfOwned}，仅当本来源确实声明过
 * 且没有其他来源继续持有该效果时才真正移除，防止对局结束或异常回溯误删其他模组/休息区的效果。</p>
 */
public final class EffectOwnershipApi {

    private EffectOwnershipApi() {}

    public static void claim(@Nullable UUID playerUuid, @Nullable Holder<MobEffect> effect, @Nullable String source) {
        if (playerUuid == null || effect == null || source == null || source.isBlank()) {
            return;
        }
        CoreSpi.claimEffectOwnership(playerUuid, effect, source);
    }

    public static void claim(@Nullable ServerPlayer player, @Nullable Holder<MobEffect> effect, @Nullable String source) {
        if (player != null) {
            claim(player.getUUID(), effect, source);
        }
    }

    public static boolean release(@Nullable UUID playerUuid, @Nullable Holder<MobEffect> effect, @Nullable String source) {
        if (playerUuid == null || effect == null || source == null || source.isBlank()) {
            return false;
        }
        return CoreSpi.releaseEffectOwnership(playerUuid, effect, source);
    }

    /**
     * 仅当 {@code source} 之前确实声明过该效果时才释放所有权。
     *
     * @return {@code true} 表示本来源原本持有该效果且释放后无其他持有者，调用方可安全 removeEffect
     */
    public static boolean releaseIfClaimed(@Nullable UUID playerUuid, @Nullable Holder<MobEffect> effect,
                                           @Nullable String source) {
        if (playerUuid == null || effect == null || source == null || source.isBlank()) {
            return false;
        }
        return CoreSpi.releaseClaimedEffectOwnership(playerUuid, effect, source);
    }

    /**
     * 若本来源持有该效果，则释放所有权并在无其他持有者时从在线玩家身上移除该效果。
     */
    public static boolean releaseAndRemoveIfOwned(@Nullable ServerPlayer player, @Nullable Holder<MobEffect> effect,
                                                  @Nullable String source) {
        if (player == null || !releaseIfClaimed(player.getUUID(), effect, source)) {
            return false;
        }
        return player.removeEffect(effect);
    }

    public static boolean isClaimedBy(@Nullable UUID playerUuid, @Nullable Holder<MobEffect> effect,
                                      @Nullable String source) {
        if (playerUuid == null || effect == null || source == null || source.isBlank()) {
            return false;
        }
        return CoreSpi.isEffectClaimedBy(playerUuid, effect, source);
    }

    public static Set<String> getSources(@Nullable UUID playerUuid, @Nullable Holder<MobEffect> effect) {
        if (playerUuid == null || effect == null) {
            return Set.of();
        }
        return CoreSpi.getEffectOwnershipSources(playerUuid, effect);
    }

    public static void forceClean(@Nullable UUID playerUuid, @Nullable String source) {
        if (playerUuid == null || source == null || source.isBlank()) {
            return;
        }
        CoreSpi.forceCleanEffectOwnership(playerUuid, source);
    }

    public static boolean isAvailable() {
        return CoreSpi.isEffectOwnershipInstalled();
    }
}
