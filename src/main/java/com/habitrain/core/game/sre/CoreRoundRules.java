package com.habitrain.core.game.sre;

import com.habitrain.core.api.match.MatchStateApi;
import com.habitrain.core.config.BlackoutGlobalCooldownRules;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.game.sre.mode.KnifeDurabilityToggleService;
import com.habitrain.core.game.sre.modifier.PrivateModifierSync;
import com.habitrain.core.game.sre.role.component.MimeKillerComponent;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import com.habitrain.core.network.C2SRateLimiter;
import com.habitrain.core.vote.MapVoteProfileStore;
import io.wifi.starrailexpress.api.RoundRules;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class CoreRoundRules implements RoundRules {
    private static final long INTRO_PROFILE_COOLDOWN_MS = 3_000L;

    @Override public ModifierRound modifierRound(ServerLevel level) {
        return MatchStateApi.round(level)
                .map(id -> new ModifierRound(id.serverId(), id.roundId(), id.dimension()))
                .orElse(null);
    }

    @Override public void filterModifiers(CompoundTag tag, ServerPlayer recipient) {
        PrivateModifierSync.filter(tag, recipient);
    }
    @Override public boolean allowNunchuck(Player target) { return !WrathComponent.isMeleeImmune(target); }
    @Override public boolean hideBody(UUID body) { return MimeKillerComponent.isBodyHidden(body); }
    @Override public boolean knifeDurability(boolean fallback) { return ConfigManager.getInstance().isKnifeDurabilityEnabled(); }
    @Override public void prepareKnife(ItemStack stack) {
        if (!knifeDurability(true)) KnifeDurabilityToggleService.removeDurability(stack);
    }
    @Override public int invisibilityRefreshTicks() { return 21; }
    @Override public int blackoutCooldown(int fallback) {
        return BlackoutGlobalCooldownRules.toTicks(ConfigManager.getInstance().getBlackoutGlobalCooldownSeconds());
    }
    @Override public int blackoutEffect(int remaining, int fallback) {
        if (!ConfigManager.getInstance().isBlackoutEffectEnhancementEnabled()) return fallback;
        return remaining > 200 ? 400 : 200;
    }
    @Override public boolean allowIntro(ServerPlayer player) {
        return player != null && !player.hasDisconnected()
                && C2SRateLimiter.tryAcquire(player.getUUID(), "map_intro_request", INTRO_PROFILE_COOLDOWN_MS);
    }
    @Override public void sentIntro(ServerPlayer player) {
        if (player == null || player.server == null) {
            return;
        }
        if (!C2SRateLimiter.tryAcquire(player.getUUID(), "map_intro_profiles", INTRO_PROFILE_COOLDOWN_MS)) {
            return;
        }
        ServerLevel overworld = player.server.overworld();
        if (overworld == null) {
            return;
        }
        try {
            var manager = ConfigManager.getInstance();
            var fragments = MapVoteProfileStore.loadProfileFragments(overworld,
                    manager.getModeMapVoteSettings().maps, manager.revision());
            for (var fragment : fragments) {
                ServerPlayNetworking.send(player, fragment);
            }
        } catch (Exception ignored) {
        }
    }
}
