package com.habitrain.core.game.sre.role;

import io.wifi.starrailexpress.contract.match.PlayerRuleEvents;
import com.habitrain.core.game.sre.role.sins.item.GreedPouchItem;
import io.wifi.starrailexpress.cca.SREPlayerPsychoComponent;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.api.role.v3.behavior.Decision;
import com.habitrain.core.game.sre.modifier.virtue.HumilityVirtue;
import com.habitrain.core.game.sre.modifier.virtue.TemperanceVirtue;
import com.habitrain.core.game.sre.role.shop.AppleShopComponent;
import com.habitrain.core.game.sre.role.sins.component.GreedEconomy;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.task.QuestRewardHooks;
import com.habitrain.core.role.behavior.RoleEventDispatcher;
import io.wifi.starrailexpress.contract.economy.EconomyEvents;
import io.wifi.starrailexpress.contract.economy.EconomyEvents.LedgerCategory;
import io.wifi.starrailexpress.contract.economy.EconomyEvents.ShopPurchaseVerdict;
import io.wifi.starrailexpress.contract.economy.QuestEvents;
import io.wifi.starrailexpress.util.ShopEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class RoleCommerceHooks {
    private RoleCommerceHooks() {}

    public static void register() {
        PlayerRuleEvents.ALLOW_THEFT.register(stack -> !HabiBoundItems.isBoundNoSteal(stack));
        PlayerRuleEvents.PREPARE_STOLEN_STACK.register(GreedPouchItem::markStolenByThief);
        PlayerRuleEvents.ALLOW_SHOCKWAVE_PUSH.register(target -> !(target instanceof ServerPlayer)
                || target.isSpectator() || !HabiRoles.isHabiRole(target, SevenSins.WRATH)
                || SREPlayerPsychoComponent.KEY.get(target).getPsychoTicks() <= 0);
        EconomyEvents.MODIFY_BALANCE_MUTATION.register((ctx, plan) -> {
            if (plan.adjustedDelta() <= 0 || ctx.category() == LedgerCategory.INITIAL_GRANT
                    || ctx.category() == LedgerCategory.BANK_PASSBOOK_TRANSFER
                    || ctx.sourceId().equals(EconomyEvents.REPLACEMENT) || GreedEconomy.isTransfer(ctx.sourceId())
                    || ctx.sourceId().equals(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("noellesroles", "thief"))) return plan;
            return plan.withDelta(GreedEconomy.interceptAddedIncome(ctx.player(), plan.adjustedDelta()));
        });
        EconomyEvents.BEFORE_SHOP_PURCHASE.register(EconomyEvents.PHASE_RESTRICTION, (ctx, current) ->
                AppleShopComponent.KEY.get(ctx.buyer()).canPurchase(ctx.slotIndex())
                        ? current : new ShopPurchaseVerdict.Deny(null, false));
        EconomyEvents.BEFORE_SHOP_PURCHASE.register(EconomyEvents.PHASE_MODIFIER, (ctx, current) -> {
            if (!(ctx.offer() instanceof ShopEntry entry)) return current;
            var player = ctx.buyer();
            int price = AppleShopComponent.effectivePrice(player, ctx.slotIndex(), entry,
                    TemperanceVirtue.effectiveBuyPrice(player, entry));
            return new ShopPurchaseVerdict.AllowStandardItem(price, current.grantedStack(), current.postPurchaseCooldownTicks());
        });
        EconomyEvents.ALLOW_PURCHASE.register((ctx, price) -> {
            if (!(ctx.offer() instanceof ShopEntry entry)) return true;
            var buyer = ctx.buyer();
            String entryKey = TemperanceVirtue.entryKeyOf(buyer, entry);
            int tempered = TemperanceVirtue.temperanceQuote(buyer, entryKey, entry.price());
            if (RoleEventDispatcher.INSTANCE.gateBuy(buyer, entry, ctx.slotIndex(), price) == Decision.DENY) {
                entry.setFailedMessage(Component.translatable("message.tip.purchase_failed"));
                return false;
            }
            // Capture the quote before onBuy and keep it scoped to this transaction, including free purchases.
            ctx.afterSuccess().accept(() -> {
                TemperanceVirtue.onSuccessfulBuyWithTemperedBase(buyer, entry, tempered, entryKey);
                RoleEventDispatcher.INSTANCE.notifyBuy(buyer, entry, ctx.slotIndex(), price);
            });
            return true;
        });
        QuestEvents.ALLOW_MINIGAME.register(player -> !SlothComponent.KEY.get(player).hasForcedSleepTask());
        QuestEvents.ALLOW_SKILL_USE.register(player -> !SlothComponent.isSleepingSloth(player)
                && (!(player instanceof ServerPlayer sp) || !HabiActionLock.isSkillLocked(sp)));
        QuestEvents.NEARBY_TASK_COMPLETE.register(HumilityVirtue::onTaskComplete);
        QuestRewardHooks.register();
    }
}
