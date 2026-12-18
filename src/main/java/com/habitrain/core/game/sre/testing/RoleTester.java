package com.habitrain.core.game.sre.testing;

import io.wifi.starrailexpress.contract.economy.EconomyEvents.LedgerCategory;

import com.habitrain.core.api.menu.MenuGateApi;
import com.habitrain.core.api.role.v2.RoleCatalogApi;
import com.habitrain.core.api.role.v2.RoleChangeApi;
import com.habitrain.core.api.role.v2.RoleChangeOptions;
import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.action.RoleActionApi;
import com.habitrain.core.game.sre.role.shop.SnakeFruitService;
import com.habitrain.core.network.RoleTesterPackets;
import com.habitrain.core.role.action.RoleActionServiceImpl;
import com.habitrain.core.scene.item.HabiAdminItems;
import io.wifi.starrailexpress.api.PlayerParticipationFilter;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.game.GameUtils;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;

import java.util.Locale;

public final class RoleTester {
    private RoleTester() {}

    private static boolean authorized(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.getPlayerList().getPlayer(player.getUUID()) == player && player.isAlive()
                && player.hasPermissions(2) && player.isHolding(HabiAdminItems.ROLE_TESTER)
                && !MenuGateApi.isBlocked(player, server);
    }

    public static void open(ServerPlayer admin) {
        if (!authorized(admin)) {
            feedback(admin, "denied");
            return;
        }
        var roles = RoleCatalogApi.instance().effectiveRoles().stream()
                .filter(role -> role.role() != null).map(role -> role.key().toString()).toList();
        var players = admin.serverLevel().players().stream().filter(p -> !PlayerParticipationFilter.isExcluded(p))
                .map(ServerPlayer::getUUID).toList();
        ServerPlayNetworking.send(admin, new RoleTesterPackets.Open(roles, players));
    }

    public static void handle(ServerPlayer admin, RoleTesterPackets.Request request) {
        if (!authorized(admin)) {
            feedback(admin, "denied");
            return;
        }
        var level = admin.serverLevel();
        try {
            switch (request.action()) {
                case START -> feedback(admin, TestRound.start(level) ? "started" : "busy");
                case STOP -> feedback(admin, TestRound.stop(level) ? "stopped" : "inactive");
                default -> {
                    var target = level.getServer().getPlayerList().getPlayer(request.player());
                    if (target == null || target.serverLevel() != level || PlayerParticipationFilter.isExcluded(target)
                            || !target.isAlive() || target.isSpectator()) {
                        feedback(admin, "unavailable");
                        return;
                    }
                    apply(admin, target, request);
                }
            }
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(RoleTester.class).error("Role tester action {} failed", request.action(), failure);
            feedback(admin, "failed");
        }
    }

    private static void apply(ServerPlayer admin, ServerPlayer target, RoleTesterPackets.Request request) {
        switch (request.action()) {
            case ASSIGN -> {
                var game = SREGameWorldComponent.KEY.get(target.level());
                if (game.getGameStatus() != SREGameWorldComponent.GameStatus.ACTIVE
                        || !GameUtils.isPlayerAliveAndSurvival(target) || game.getRole(target) == null) {
                    feedback(admin, "inactive");
                    return;
                }
                var key = RoleKey.tryParse(request.role());
                var role = key == null ? null : RoleCatalogApi.instance().find(key).orElse(null);
                if (role == null || role.role() == null || !role.key().equals(key)) {
                    feedback(admin, "unavailable");
                    return;
                }
                com.habitrain.core.api.role.v2.RoleChangeResult result;
                try (var tool = new Backpack(target, true)) {
                    result = RoleChangeApi.instance().assign(target, key, RoleChangeOptions.silent().withReinitialize());
                }
                if (result.success()) feedback(admin, "assigned", target.getName(), role.role().getName());
                else feedback(admin, "failed");
                return;
            }
            case COINS -> SREPlayerShopComponent.KEY.get(target).award(1000, LedgerCategory.MODIFIER_EFFECT);
            case HEAL -> target.setHealth(target.getMaxHealth());
            case SHOP -> clearShop(target);
            case ITEMS -> clearItems(target);
            case SKILLS -> clearSkills(target);
            case ALL -> {
                clearShop(target);
                clearItems(target);
                clearSkills(target);
            }
            default -> throw new IllegalArgumentException("Expected a player action");
        }
        feedback(admin, "done", target.getName(), Component.translatable("role_tester."
                + request.action().name().toLowerCase(Locale.ROOT)));
    }

    private static void clearShop(ServerPlayer player) {
        SREPlayerShopComponent.KEY.get(player).clearPurchaseCooldowns();
        SnakeFruitService.clearPurchaseCooldown(player);
    }

    private static void clearItems(ServerPlayer player) {
        var cooldowns = player.getCooldowns();
        for (var item : BuiltInRegistries.ITEM) {
            if (cooldowns.isOnCooldown(item)) cooldowns.removeCooldown(item);
        }
    }

    private static void clearSkills(ServerPlayer player) {
        SREAbilityPlayerComponent.KEY.get(player).resetAllCooldowns();
        if (RoleActionApi.instance() instanceof RoleActionServiceImpl actions) {
            actions.resetPlayerCooldowns(player.getUUID());
        }
    }

    private static void feedback(ServerPlayer admin, String key, Object... args) {
        admin.displayClientMessage(Component.translatable("role_tester." + key, args), true);
    }
}
