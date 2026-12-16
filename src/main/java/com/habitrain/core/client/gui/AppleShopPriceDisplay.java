package com.habitrain.core.client.gui;

import com.habitrain.core.game.sre.role.shop.ApplePriceState;
import com.habitrain.core.game.sre.role.shop.AppleShopComponent;
import com.habitrain.core.game.sre.role.shop.AppleShopSignature;
import com.habitrain.core.game.sre.role.shop.SnakeFruitPricePolicy;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen.StoreItemWidget;
import io.wifi.starrailexpress.util.ShopEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Shared formatting and classic micro-pill rendering for the ticket and original inventory shop. */
public final class AppleShopPriceDisplay {
    public interface OfferAccess {
        void habitrain$rememberAppleOffer(ApplePriceState.Offer<AppleShopSignature> offer);
    }

    private static final int PILL_LEATHER_TOP = 0xF4121C34;
    private static final int PILL_LEATHER_BOT = 0xF8080D1B;

    private AppleShopPriceDisplay() {}

    public static @Nullable ApplePriceState.Offer<AppleShopSignature> offer(
            StoreItemWidget widget, ShopEntry entry, int basePrice) {
        var player = Minecraft.getInstance().player;
        var offer = player == null ? null : AppleShopComponent.KEY.get(player).offer(widget.index, entry, basePrice);
        ((OfferAccess) widget).habitrain$rememberAppleOffer(offer);
        return offer;
    }

    public static @Nullable ApplePriceState.Offer<AppleShopSignature> peekOffer(
            int index, ShopEntry entry, int basePrice) {
        var player = Minecraft.getInstance().player;
        return player == null ? null : AppleShopComponent.KEY.get(player).offer(index, entry, basePrice);
    }

    public static @Nullable ApplePriceState.Quote<AppleShopSignature> quote(
            StoreItemWidget widget, ShopEntry entry, int basePrice) {
        var resolved = offer(widget, entry, basePrice);
        return resolved == null ? null : resolved.quote();
    }

    public static @Nullable ApplePriceState.Quote<AppleShopSignature> quote(int index, ShopEntry entry, int basePrice) {
        var player = Minecraft.getInstance().player;
        return player == null ? null : AppleShopComponent.KEY.get(player).quote(index, entry, basePrice);
    }

    public static boolean isCipherScrambling(@Nullable ApplePriceState.Offer<AppleShopSignature> offer) {
        return offer != null && offer.frame() != ApplePriceState.FIXED_FRAME;
    }

    public static Component change(int normalPrice, int price) {
        String label = SnakeFruitPricePolicy.changeLabel(normalPrice, price);
        int ink = price < normalPrice
                ? TicketShopMotion.POSTMARK_DISCOUNT_INK
                : TicketShopMotion.POSTMARK_SURCHARGE_INK;
        return Component.literal(label)
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(ink & 0x00FFFFFF)));
    }

    public static Component amount(int normalPrice, int price) {
        boolean changed = normalPrice != price;
        MutableComponent base = Component.literal(changed ? price + "\uE781 " : price + "\uE781")
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(RailArt.CHAMPAGNE & 0x00FFFFFF)));
        if (changed) {
            base.append(change(normalPrice, price));
        }
        return base;
    }

    /**
     * Renders a Midnight Morocco Leather & Antique Brass chamfered price micro-pill at strictly
     * {@code 1.0f} native integer-pixel font scale for classic fallback shop widgets (eliminating
     * raw {@code 0xE0100010} tooltip boxes and sub-pixel scaling).
     */
    public static void renderClassicPricePill(
            GuiGraphics graphics,
            Font font,
            StoreItemWidget widget,
            @Nullable ApplePriceState.Quote<AppleShopSignature> appleQuote,
            @Nullable ApplePriceState.Offer<AppleShopSignature> appleOffer,
            List<Component> fallbackLines,
            int fallbackX,
            int fallbackY
    ) {
        List<Component> displayLines = new ArrayList<>(2);
        int rimTop = RailArt.BRASS_LIGHT;
        int rimBot = RailArt.BRASS_DIM;

        if (appleQuote != null) {
            boolean cipher = isCipherScrambling(appleOffer);
            if (cipher) {
                rimTop = GuiGeo.lerpColor(TicketShopMotion.POSTMARK_CIPHER_INK, 0xFFFFFFFF, 0.28f);
                rimBot = TicketShopMotion.POSTMARK_CIPHER_INK;
                MutableComponent line = Component.literal(appleQuote.price() + "\uE781 ")
                        .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(RailArt.CHAMPAGNE & 0x00FFFFFF)))
                        .append(Component.literal("??%")
                                .withStyle(Style.EMPTY.withColor(
                                        TextColor.fromRgb(TicketShopMotion.POSTMARK_CIPHER_INK & 0x00FFFFFF))));
                displayLines.add(line);
            } else {
                displayLines.add(amount(appleQuote.normalPrice(), appleQuote.price()));
                if (appleQuote.price() < appleQuote.normalPrice()) {
                    rimTop = GuiGeo.lerpColor(TicketShopMotion.POSTMARK_DISCOUNT_INK, RailArt.BRASS_LIGHT, 0.35f);
                    rimBot = TicketShopMotion.POSTMARK_DISCOUNT_INK;
                } else if (appleQuote.price() > appleQuote.normalPrice()) {
                    rimTop = GuiGeo.lerpColor(TicketShopMotion.POSTMARK_SURCHARGE_INK, RailArt.BRASS_LIGHT, 0.30f);
                    rimBot = TicketShopMotion.POSTMARK_SURCHARGE_INK;
                }
            }
        } else if (fallbackLines != null && !fallbackLines.isEmpty()) {
            for (Component c : fallbackLines) {
                if (c != null && !c.getString().isBlank()) {
                    displayLines.add(c);
                }
            }
        }

        if (displayLines.isEmpty()) {
            return;
        }

        int maxLineW = 0;
        for (Component c : displayLines) {
            maxLineW = Math.max(maxLineW, font.width(c));
        }
        int padX = 4;
        int padY = 3;
        int lineStep = font.lineHeight + 1;
        int pillW = maxLineW + padX * 2;
        int pillH = displayLines.size() * lineStep - 1 + padY * 2;

        int guiW = Math.max(64, graphics.guiWidth());
        int guiH = Math.max(48, graphics.guiHeight());
        int anchorCx = widget != null ? (widget.getX() + widget.getWidth() / 2) : (fallbackX + maxLineW / 2);
        int rawX = anchorCx - pillW / 2;
        int rawY = widget != null ? (widget.getY() - pillH - 3) : (fallbackY - 6);
        int pillX = Mth.clamp(rawX, 3, Math.max(3, guiW - pillW - 3));
        int pillY = Mth.clamp(rawY, 3, Math.max(3, guiH - pillH - 3));

        graphics.flush();
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0.0f, 0.0f, 400.0f);
            RenderSystem.disableDepthTest();
            GuiGeo geo = GuiGeo.begin(graphics);
            NocturnalMotion.drawMiteredChamferFill(geo, pillX + 1.0f, pillY + 1.4f, pillW, pillH, 2.2f,
                    0x48000000, 0x58000000);
            NocturnalMotion.drawMiteredChamferFill(geo, pillX, pillY, pillW, pillH, 2.2f,
                    PILL_LEATHER_TOP, PILL_LEATHER_BOT);
            NocturnalMotion.drawMiteredChamferRing(geo, pillX, pillY, pillW, pillH, 2.2f, 0.85f,
                    rimTop, rimBot);
            geo.end();

            int textY = pillY + padY;
            for (Component c : displayLines) {
                int lw = font.width(c);
                int textX = pillX + (pillW - lw) / 2;
                int defaultCol = c.getStyle().getColor() != null ? 0xFFFFFFFF : RailArt.CHAMPAGNE;
                if (NocturnalMotion.isSafeTextAlpha(defaultCol)) {
                    graphics.drawString(font, c, textX, textY, defaultCol, false);
                }
                textY += lineStep;
            }
            graphics.flush();
        } finally {
            graphics.pose().popPose();
            RenderSystem.enableDepthTest();
        }
    }
}
