package com.habitrain.core.game.sre.role.sins.component;
import net.minecraft.resources.ResourceLocation;
import io.wifi.starrailexpress.contract.economy.EconomyEvents.LedgerCategory;
import com.habitrain.core.HabiTrainCore;

import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.game.GameUtils;
import net.minecraft.server.level.ServerPlayer;

public final class GreedEconomy {
    private static final ResourceLocation TAX = HabiTrainCore.id("greed_tax");
    private static final ResourceLocation ESTATE = HabiTrainCore.id("greed_estate");
    static final ResourceLocation COMPENSATION = HabiTrainCore.id("greed_compensation");
    static final ResourceLocation PURCHASE = HabiTrainCore.id("greed_purchase");

    public static boolean isTransfer(ResourceLocation source) {
        return TAX.equals(source) || ESTATE.equals(source) || COMPENSATION.equals(source);
    }

    private GreedEconomy() {}

    public static boolean isActive(ServerPlayer player) {
        var game = SREGameWorldComponent.KEY.get(player.level());
        return game != null && game.isRunning() && game.getRole(player) != null
                && player.isAlive() && !player.hasDisconnected()
                && GameUtils.isPlayerAliveAndSurvival(player);
    }

    public static int interceptAddedIncome(ServerPlayer earner, int addedAmount) {
        if (addedAmount <= 0) return addedAmount;
        return interceptIncome(earner, 0, addedAmount);
    }

    public static int interceptIncome(ServerPlayer earner, int oldBalance, int requested) {
        if (earner == null || earner.level().isClientSide()) return requested;
        if (earner.getServer() != null && !earner.getServer().isSameThread()) return requested;
        if (requested <= oldBalance || !isActive(earner) || HabiRoles.isHabiRole(earner, SevenSins.GREED)) {
            return requested;
        }
        var role = SREGameWorldComponent.KEY.get(earner.level()).getRole(earner);
        if (role == null || role.hasNoCoinSystem()) return requested;
        var holders = earner.serverLevel().players().stream()
                .filter(p -> p != earner && isActive(p) && HabiRoles.isHabiRole(p, SevenSins.GREED))
                .toList();
        if (holders.isEmpty()) return requested;
        // One faction share is split between holders; injected duplicate roles cannot multiply the tax.
        boolean innocent = (role.isInnocent() || role.isVigilanteTeam())
                && !role.isNeutrals() && !role.isNeutralForKiller();
        int delta = (int) Math.min(Integer.MAX_VALUE, (long) requested - oldBalance);
        int amount = GreedComponent.KEY.get(earner).tax(delta, innocent);
        for (int i = 0; i < holders.size(); i++) {
            credit(holders.get(i), amount / holders.size() + (i < amount % holders.size() ? 1 : 0), earner, TAX);
        }
        return requested - amount;
    }

    // Transfers are not newly earned income and must bypass the income interceptor.
    public static void credit(ServerPlayer player, int amount) {
        credit(player, amount, null, COMPENSATION);
    }

    static void credit(ServerPlayer player, int amount, ServerPlayer sender, ResourceLocation source) {
        if (player == null || amount <= 0) return;
        SREPlayerShopComponent.KEY.get(player).mutateBalance(amount, LedgerCategory.MODIFIER_EFFECT, source, sender);
    }

    public static void distributeEstate(ServerPlayer greed) {
        if (!GreedComponent.KEY.get(greed).claimEstate()) return;
        var shop = SREPlayerShopComponent.KEY.get(greed);
        int balance = Math.max(0, shop.balance);
        if (balance > 0) shop.mutateBalance(-balance, LedgerCategory.MODIFIER_EFFECT, ESTATE, null);
        var survivors = greed.serverLevel().players().stream()
                .filter(p -> p != greed && isActive(p)).toList();
        for (int i = 0; i < survivors.size(); i++) {
            credit(survivors.get(i), GreedPolicy.estateShare(balance, survivors.size(), i), greed, ESTATE);
        }
    }
}
