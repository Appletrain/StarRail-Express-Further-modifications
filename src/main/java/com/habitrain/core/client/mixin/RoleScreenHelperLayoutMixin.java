package com.habitrain.core.client.mixin;

import com.habitrain.core.client.gui.AppleInventoryPlayerStrip;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.agmas.noellesroles.client.PlayerPaginationHelper;
import org.agmas.noellesroles.client.RoleScreenHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.awt.Point;
import java.util.function.BiConsumer;

/**
 * Intercepts upstream {@link RoleScreenHelper#onRender} selection hint strings so they embed cleanly
 * inside {@link AppleInventoryPlayerStrip}'s top header bar instead of colliding with the shop or hotbar.
 */
@Mixin(value = RoleScreenHelper.class, remap = false)
public abstract class RoleScreenHelperLayoutMixin {
    @WrapOperation(
            method = "onRender",
            at = @At(value = "INVOKE", target = "Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V")
    )
    private void habitrain$routeRoleSelectionHint(
            BiConsumer<GuiGraphics, Point> extraDrawer,
            Object graphicsObj,
            Object pointObj,
            Operation<Void> original,
            GuiGraphics context,
            PlayerPaginationHelper.ScreenWithChildren screen
    ) {
        if (screen instanceof Screen targetScreen) {
            if (InventoryShopLayoutAccess.isStripManagedScreen(targetScreen)) {
                AppleInventoryPlayerStrip.captureExtraDrawerHint(
                        targetScreen,
                        context,
                        sink -> original.call(extraDrawer, sink, pointObj));
                return;
            }
            if (pointObj instanceof Point pt) {
                Point adjusted = new Point(pt.x, InventoryShopLayoutAccess.centerY(targetScreen));
                original.call(extraDrawer, graphicsObj, adjusted);
                return;
            }
        }
        original.call(extraDrawer, graphicsObj, pointObj);
    }
}
