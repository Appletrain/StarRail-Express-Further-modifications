package com.habitrain.core.game.sre.testing;

import com.habitrain.core.game.sre.match.ServerMatchContext;
import com.habitrain.core.game.sre.match.SingleMatchGate;
import io.wifi.starrailexpress.api.role.RoleRuntime;
import io.wifi.starrailexpress.api.GameMode;
import io.wifi.starrailexpress.api.PlayerParticipationFilter;
import io.wifi.starrailexpress.api.SREGameModes;
import io.wifi.starrailexpress.cca.ParticipationComponent;
import io.wifi.starrailexpress.cca.SREGameTimeComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent.GameStatus;
import io.wifi.starrailexpress.event.OnGameTrueStarted;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.game.modes.SREMurderGameMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** Per-request runtime, never registered in the public mode or voting lists. */
public final class TestRound extends SREMurderGameMode {
    private static final int DURATION = 90 * 60 * 20;
    private final GameMode previousMode;
    private final int previousTime;
    private boolean opening = true;
    private boolean solo;
    private static SingleMatchGate.Snapshot quickStop;

    private TestRound(ServerLevel level) {
        super(SREGameModes.MURDER_ID, 90, 1);
        previousMode = SREGameWorldComponent.KEY.get(level).getGameMode();
        previousTime = SREGameTimeComponent.KEY.get(level).getResetTime();
    }

    public static boolean start(ServerLevel level) {
        var game = SREGameWorldComponent.KEY.get(level);
        if (RoleRuntime.inLobby() || GameUtils.isStartingGame || game.getGameStatus() != GameStatus.INACTIVE
                || ServerMatchContext.GATE.snapshot().phase() != SingleMatchGate.Phase.LOBBY) return false;
        var participation = ParticipationComponent.KEY.get(level);
        var roster = level.players().stream().filter(p -> !PlayerParticipationFilter.isExcluded(p))
                .filter(participation::isParticipating).map(ServerPlayer::getUUID).toList();
        if (roster.isEmpty()) return false;
        var round = new TestRound(level);
        GameUtils.setForcedReadyPlayers(roster);
        List<Backpack> saved = new ArrayList<>();
        try {
            GameUtils.trueStartGame(level, round, DURATION);
            if (game.getGameMode() != round || game.getGameStatus() != GameStatus.STARTING) return false;
            game.setFade(0);
            for (var player : level.players()) {
                if (!PlayerParticipationFilter.isExcluded(player)) saved.add(new Backpack(player, false));
            }
            GameUtils.initializeGame(level);
            if (game.getGameMode() != round || game.getGameStatus() != GameStatus.ACTIVE) return false;
            SREGameTimeComponent.KEY.get(level).setTime(DURATION);
            // Normal rounds fire this when the opening timer expires. This round has no timer.
            OnGameTrueStarted.EVENT.invoker().onGameTrueStarted(level);
            return true;
        } finally {
            round.opening = false;
            saved.forEach(Backpack::close);
        }
    }

    public static boolean stop(ServerLevel level) {
        var game = SREGameWorldComponent.KEY.get(level);
        var gate = ServerMatchContext.GATE;
        if (game.getGameStatus() != GameStatus.ACTIVE || !gate.isNativeMatch()
                || !gate.owns(ServerMatchContext.dimension(level)) || quickStop != null) return false;
        quickStop = gate.snapshot();
        try {
            game.setFade(0);
            GameUtils.finalizeGame(level);
            return game.getGameStatus() == GameStatus.INACTIVE;
        } finally {
            quickStop = null;
        }
    }

    public static boolean opening(ServerPlayer player) {
        return SREGameWorldComponent.KEY.get(player.level()).getGameMode() instanceof TestRound test && test.opening;
    }

    public static boolean ending(ServerLevel level) {
        return SREGameWorldComponent.KEY.get(level).getGameMode() instanceof TestRound
                || (quickStop != null && ServerMatchContext.GATE.isCurrent(quickStop)
                && quickStop.dimension().equals(ServerMatchContext.dimension(level)));
    }

    public static void restoreSettings(ServerLevel level) {
        var game = SREGameWorldComponent.KEY.get(level);
        if (game.getGameMode() instanceof TestRound test) {
            game.setGameMode(test.previousMode);
            var clock = SREGameTimeComponent.KEY.get(level);
            clock.setResetTime(test.previousTime);
            clock.reset();
        }
    }

    @Override public boolean hasSafeTime() { return false; }
    @Override public boolean enablePlayAreaDetections() { return false; }
    @Override public boolean shouldRecordPlayerStats() { return false; }

    @Override
    public GameUtils.WinStatus allowGameEnd(ServerLevel level, GameUtils.WinStatus status, boolean looseEnd,
                                             SREGameWorldComponent game) {
        // One faction is necessarily absent in solo tests. Keep other win hooks and the timer.
        if (solo && (status == GameUtils.WinStatus.PASSENGERS || status == GameUtils.WinStatus.KILLERS
                || status == GameUtils.WinStatus.LOOSE_END)) status = GameUtils.WinStatus.NONE;
        var result = super.allowGameEnd(level, status, looseEnd, game);
        return solo && result == GameUtils.WinStatus.NOT_MODIFY ? status : result;
    }

    @Override
    public void beforeInitializeGame(ServerLevel level, SREGameWorldComponent game, List<ServerPlayer> players) {
        solo = players.size() == 1;
        super.beforeInitializeGame(level, game, players);
    }

    public static void resetInPlace(ServerPlayer player) {
        try (var tool = new Backpack(player, true)) {
            GameUtils.resetPlayer(player);
            player.setCamera(player);
        }
    }
}
