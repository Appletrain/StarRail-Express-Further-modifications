package io.wifi.starrailexpress.game;

import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import io.wifi.starrailexpress.SRE;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.cca.SREGameTimeComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.game.modes.SREMurderGameMode;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;

public final class CoreRestAreaGameTest implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE, batch = "core_rest")
    public void restingCivilianCannotPreventKillerWin(GameTestHelper helper) {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var status = game.getGameStatus();
        var clock = SREGameTimeComponent.KEY.get(world);
        int reset = clock.getResetTime(), remaining = clock.getTime();
        var areas = AreasWorldComponent.KEY.get(world);
        var spawn = areas.getSpawnPos();
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        try (var civilian = new LifecycleGameTest.TestPlayer(world, "rest_civ");
             var killer = new LifecycleGameTest.TestPlayer(world, "rest_killer")) {
            clock.setResetTime(2000);
            clock.setTime(1500);
            areas.setSpawnPos(new AreasWorldComponent.PosWithOrientation(pos.getX(), pos.getY(), pos.getZ(), 0, 0));
            game.setGameStatus(SREGameWorldComponent.GameStatus.ACTIVE);
            civilian.setGameMode(GameType.ADVENTURE);
            killer.setGameMode(GameType.ADVENTURE);
            game.addRole(civilian, TMMRoles.CIVILIAN, false);
            game.addRole(killer, TMMRoles.KILLER, false);
            civilian.setGameMode(GameType.SPECTATOR);
            EliminatedRestAreaService.markEliminated(world, civilian.getUUID());
            world.getServer().getCommands().performPrefixedCommand(civilian.createCommandSourceStack(), "rest");
            helper.assertTrue(EliminatedRestAreaService.isResting(civilian) && civilian.serverLevel() == world
                    && civilian.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "Expected same-world rest");
            helper.assertTrue(GameUtils.isPlayerEliminated(civilian) && !GameUtils.isPlayerAliveAndSurvival(civilian),
                    "Core must exclude the resting player");
            var mode = new SREMurderGameMode(SRE.id("rest_win_test"), 100, 0) {
                GameUtils.WinStatus proposed;
                @Override
                public GameUtils.WinStatus allowGameEnd(ServerLevel level, GameUtils.WinStatus winner,
                                                       boolean looseEnd, SREGameWorldComponent state) {
                    proposed = winner;
                    return GameUtils.WinStatus.NONE; // Inspect the proposal without starting settlement.
                }
            };
            mode.tickServerGameLoop(world, game);
            helper.assertTrue(mode.proposed == GameUtils.WinStatus.KILLERS, "Unexpected winner " + mode.proposed);
        } finally {
            EliminatedRestAreaService.resetAll();
            game.setGameStatus(status);
            game.clearRoleMap();
            areas.setSpawnPos(spawn);
            clock.setResetTime(reset);
            clock.setTime(remaining);
            GameUtils.resetServerState();
        }
        helper.succeed();
    }
}
