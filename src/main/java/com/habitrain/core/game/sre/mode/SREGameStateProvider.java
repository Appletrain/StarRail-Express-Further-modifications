package com.habitrain.core.game.sre.mode;

import com.habitrain.core.api.GameStateProvider;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.game.GameUtils;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * SRE 绑定实现的 GameStateProvider。
 * 由 SRE 统一裁决任务胜利，拒绝时不改结算数据。
 */
public final class SREGameStateProvider implements GameStateProvider {

    public static final SREGameStateProvider INSTANCE = new SREGameStateProvider();

    private SREGameStateProvider() {}

    @Override
    public void triggerCustomWin(ServerLevel level, String customWinnerId, UUID winnerPlayerId) {
        if (level == null) return;
        SREGameWorldComponent game;
        try {
            game = SREGameWorldComponent.KEY.get(level);
        } catch (Throwable t) {
            return;
        }
        if (game == null || !allowsCustomWinWrite(game.getGameStatus())) {
            return;
        }
        GameUtils.requestCustomEnd(level, customWinnerId, 0, winnerPlayerId == null ? List.of() : List.of(winnerPlayerId), null);
    }

    /** No-op when the match is already stopping/inactive or status is missing. */
    static boolean allowsCustomWinWrite(@Nullable SREGameWorldComponent.GameStatus status) {
        return status != null
                && status != SREGameWorldComponent.GameStatus.STOPPING
                && status != SREGameWorldComponent.GameStatus.INACTIVE;
    }
}

