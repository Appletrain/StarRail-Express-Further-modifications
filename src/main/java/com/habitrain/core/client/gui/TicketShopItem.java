package com.habitrain.core.client.gui;

import com.habitrain.core.game.sre.role.shop.ApplePriceState;
import com.habitrain.core.game.sre.role.shop.AppleShopSignature;
import com.habitrain.core.network.AppleShopBuyPayload;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen.StoreItemWidget;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

final class TicketShopItem extends StoreItemWidget implements AppleShopPriceDisplay.OfferAccess {
    private ApplePriceState.Quote<AppleShopSignature> habitrain$applePrice;
    private ApplePriceState.Offer<AppleShopSignature> habitrain$renderedOffer;

    TicketShopItem(TicketInventoryScreen screen, io.wifi.starrailexpress.util.ShopEntry entry, int index) {
        super(screen, 0, 0, entry, index);
    }

    @Override public void habitrain$rememberAppleOffer(ApplePriceState.Offer<AppleShopSignature> offer) {
        habitrain$renderedOffer = offer;
    }

    @Override public void onPress() {
        if (isOrderSubmitPending()) {
            return;
        }
        StoreItemWidget widget = this;
        if (widget.screen instanceof TicketShopRenderer.ScreenAccess access) {
            access.habitrain$onShopItemPressed(widget);
        }
        if (habitrain$renderedOffer == null) {
            super.onPress();
            return;
        }
        var order = displayedOrder(ClientPlayNetworking.canSend(AppleShopBuyPayload.Bound.TYPE));
        if (order != null) ClientPlayNetworking.send(new AppleShopBuyPayload.Bound(order,
                habitrain$renderedOffer.revision(), habitrain$renderedOffer.frame()));
    }

    @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        habitrain$applePrice = null;
        habitrain$renderedOffer = null;
        if (screen instanceof TicketShopRenderer.ScreenAccess access
                && access.habitrain$renderShopItem(this, graphics, mouseX, mouseY)) return;
        super.renderWidget(graphics, mouseX, mouseY, delta);
    }

    @Override protected int effectivePrice(net.minecraft.client.player.LocalPlayer player,
                                            io.wifi.starrailexpress.util.ShopEntry entry, int base) {
        habitrain$applePrice = AppleShopPriceDisplay.quote(this, entry, base);
        return habitrain$applePrice != null ? habitrain$applePrice.price()
                : com.habitrain.core.game.sre.modifier.virtue.TemperanceVirtue.effectiveBuyPrice(player, entry, base);
    }

    @Override protected void renderPrice(GuiGraphics graphics, Font font, List<Component> lines, int x, int y) {
        AppleShopPriceDisplay.renderClassicPricePill(
                graphics, font, this, habitrain$applePrice, habitrain$renderedOffer, lines, x, y);
    }
}
