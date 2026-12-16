package com.habitrain.core.client;

import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.agmas.noellesroles.client.event.MutableComponentResult;
import org.agmas.noellesroles.client.event.OnMessageBelowMoneyRenderer;

/**
 * 出局玩家往返等待房间的命令提示，挂在上游右上角「金币下方信息行」里，
 * 配色统一对齐午夜卧铺古董黄铜与奶油羊皮纸色板（{@code #F4EAD2} / {@code #D0A658} / {@code #63C795}）。
 */
@Environment(EnvType.CLIENT)
public final class EliminatedRestCommandTip {
    public static final int PARCHMENT_CREAM_RGB = 0xF4EAD2;
    public static final int ANTIQUE_BRASS_RGB = 0xD0A658;
    public static final int CHAMPAGNE_EMERALD_RGB = 0x63C795;

    private static boolean registered;

    private EliminatedRestCommandTip() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        OnMessageBelowMoneyRenderer.EVENT.register((client, graphics, deltaTracker) -> {
            if (!EliminatedRestPromptState.canToggle() || client == null || client.player == null) {
                return null;
            }
            // visible=可进入（旁观中）；否则 canToggle 只剩「正在等待房间」一种情况。
            String key = EliminatedRestPromptState.isVisible()
                    ? "message.tip.habitrain_core.rest_area.enter"
                    : "message.tip.habitrain_core.rest_area.return";
            Component cmdBadge = Component.literal("[").withStyle(s -> s.withColor(TextColor.fromRgb(ANTIQUE_BRASS_RGB)))
                    .append(Component.literal("/" + EliminatedRestAreaService.REST_COMMAND)
                            .withStyle(s -> s.withColor(TextColor.fromRgb(CHAMPAGNE_EMERALD_RGB))))
                    .append(Component.literal("]").withStyle(s -> s.withColor(TextColor.fromRgb(ANTIQUE_BRASS_RGB))));
            return new MutableComponentResult(Component.translatable(key, cmdBadge)
                    .withStyle(s -> s.withColor(TextColor.fromRgb(PARCHMENT_CREAM_RGB))));
        });
    }
}
