package com.habitrain.core.client.role.sre;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.game.sre.role.sins.component.LustComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.game.sre.role.sins.component.WrathComponent;
import com.mojang.blaze3d.systems.RenderSystem;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.event.client.CommonInstinctEvents;
import io.wifi.starrailexpress.util.TrueFalseAndCustomResult;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * 客户端职业钩子：色欲本能高亮、暴怒熔炉状态压力表 HUD 与懒惰沉睡黑屏帷幕（含 ESC / 设置子界面前置遮蔽）。
 */
@Environment(EnvType.CLIENT)
public final class HabiRoleClientHooks {
    /** Deep nocturnal obsidian blackout curtain (#03050A) keeping the 3D world hidden behind PauseScreen. */
    public static final int SLOTH_SLEEP_CURTAIN_ARGB = 0xFF03050A;

    private HabiRoleClientHooks() {}

    private static boolean registered;

    /** Pink for the viewer's authorized charm relationships. */
    private static final int DESIRE_HIGHLIGHT = 0xCC3399;

    public static void init() {
        if (registered) return;
        registered = true;
        CommonInstinctEvents.ALIVE_COMMON_BEFORE_EVENT.register(HabiRoleClientHooks::sinInstinctHighlight);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
                com.habitrain.core.client.gui.LustRevivalScreen::clientTick);
        // The registered combat rule and client controller allow this door interaction in adventure mode.
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (world.isClientSide && WrathComponent.canPryDoorWithBat(player, pos)) {
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> {
            renderWrathHud(graphics);
        });
        // Draw opaque #03050A blackout curtain BEFORE any active Screen (such as PauseScreen / OptionsScreen)
        // when the local player is a sleeping Sloth, hiding the live 3D room behind translucent pause chrome
        // while allowing the menu UI itself to render crystal-clear on top.
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            ScreenEvents.beforeRender(screen).register((renderedScreen, graphics, mouseX, mouseY, tickDelta) -> {
                renderSlothPreScreenCurtain(client, renderedScreen, graphics);
            });
        });
        HabiTrainCore.LOGGER.info("[HabiRoleClientHooks] sin highlights, Wrath Boiler HUD and induced-sleep overlay registered");
    }

    private static void renderSlothPreScreenCurtain(Minecraft client, Screen screen, GuiGraphics graphics) {
        if (client == null || graphics == null || screen == null || client.screen != screen) {
            return;
        }
        if (!SlothComponent.isSleepingSloth(client.player)) {
            return;
        }
        RenderSystem.disableDepthTest();
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), SLOTH_SLEEP_CURTAIN_ARGB);
        graphics.flush();
    }

    private static TrueFalseAndCustomResult<Integer> sinInstinctHighlight(
            LocalPlayer viewer, Entity entity, boolean instinctEnabled) {
        if (viewer == null || entity == null) {
            return TrueFalseAndCustomResult.pass();
        }
        if (!(entity instanceof Player target)) {
            return TrueFalseAndCustomResult.pass();
        }
        if (target.getUUID().equals(viewer.getUUID())) {
            return TrueFalseAndCustomResult.pass();
        }

        try {
            SREGameWorldComponent game = SREGameWorldComponent.KEY.get(viewer.level());
            if (game == null) {
                return TrueFalseAndCustomResult.pass();
            }
            if (game.getGameStatus() == SREGameWorldComponent.GameStatus.ACTIVE
                    && !viewer.isSpectator() && LustComponent.KEY.get(viewer).highlights(target.getUUID())) {
                return TrueFalseAndCustomResult.custom(DESIRE_HIGHLIGHT);
            }
        } catch (Throwable t) {
            // Client highlight is best-effort.
        }
        return TrueFalseAndCustomResult.pass();
    }

    private static void renderWrathHud(GuiGraphics graphics) {
        try {
            WrathBoilerHudRenderer.render(graphics);
        } catch (Throwable ignored) {
            // Client HUD is best-effort during disconnect and role resync.
        }
    }
}
