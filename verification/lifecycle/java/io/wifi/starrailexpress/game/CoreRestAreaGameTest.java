package io.wifi.starrailexpress.game;

import com.habitrain.core.game.sre.mode.RepairModeManager;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.game.sre.role.sins.component.LustRestrictionService;
import io.wifi.starrailexpress.api.RoleVisibilityService;
import io.wifi.starrailexpress.api.SREGameModes;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.agmas.noellesroles.init.events.ConspiratorRestriction;
import org.agmas.noellesroles.role.ModRoles;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import io.wifi.starrailexpress.PlayerJoinUtils;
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
    private static final String REPAIR_TAG = "habitrain_core:repair_active";

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_identity")
    public void lustProtectsExistingAndJoiningSpectatorsUntilLastSourceLeaves(GameTestHelper helper) {
        var level = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(level);
        var previous = game.gameMode;
        var visibility = RoleVisibilityService.get(level);
        try (var lust = new LifecycleGameTest.TestPlayer(level, "lust_owner");
             var conspirator = new LifecycleGameTest.TestPlayer(level, "lust_consp");
             var observer = new LifecycleGameTest.TestPlayer(level, "lust_dead")) {
            game.gameMode = SREGameModes.MURDER;
            game.addRole(lust, SevenSins.LUST, false);
            game.addRole(conspirator, ModRoles.CONSPIRATOR, false);
            game.addRole(observer, TMMRoles.CIVILIAN, false);
            lust.setGameMode(GameType.SPECTATOR);
            conspirator.setGameMode(GameType.SPECTATOR);
            observer.setGameMode(GameType.SPECTATOR);
            game.setGameStatus(SREGameWorldComponent.GameStatus.ACTIVE);
            LustRestrictionService.onDeath(observer);
            helper.assertTrue(visibility.canInspectBodies(observer), "No live source should allow observation");
            GameUtils.revivePlayer(lust, lust.getX(), lust.getY(), lust.getZ());
            var penalty = DeathPenaltyComponent.KEY.get(observer);
            helper.assertTrue(penalty.getDisplayPenaltyRemainingTicks() == -1L
                    && penalty.identityRestrictions.hidden(false, level.getGameTime() + 1200L)
                    && !visibility.snapshot(observer).roles().containsKey(lust.getUUID()),
                    "Reviving Lust did not hide roles indefinitely for an existing observer");
            try (var late = new LifecycleGameTest.TestPlayer(level, "lust_late")) {
                helper.assertTrue(late.isSpectator(), "Late join was not placed in spectator mode");
                helper.assertTrue(!visibility.canInspectBodies(late)
                        && !visibility.snapshot(late).roles().containsKey(lust.getUUID()), "Lust leaked on join");
                helper.assertTrue(DeathPenaltyComponent.hasPenalty(late), "Joining spectator missed the Lust flag");
            }
            GameUtils.revivePlayer(conspirator, conspirator.getX(), conspirator.getY(), conspirator.getZ());
            lust.setGameMode(GameType.SPECTATOR);
            LustRestrictionService.onDeath(lust);
            helper.assertTrue(penalty.hasPenalty() && !visibility.canInspectBodies(observer),
                    "Lust death cleared the Conspirator restriction");
            conspirator.setGameMode(GameType.SPECTATOR);
            ConspiratorRestriction.refresh(level);
            helper.assertTrue(!penalty.hasPenalty() && visibility.canInspectBodies(observer),
                    "Last source did not release the observer");
        } finally {
            game.clearRoleMap(false);
            game.gameMode = previous;
            game.setGameStatus(SREGameWorldComponent.GameStatus.INACTIVE);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_orphan")
    public void onlyTaggedCreativeIsRevokedWithoutSnapshot(GameTestHelper helper) {
        var world = helper.getLevel();
        var players = world.getServer().getPlayerList();
        for (boolean tagged : new boolean[]{true, false}) {
            try (var old = new LifecycleGameTest.TestPlayer(world, tagged ? "repair_orphan" : "repair_admin")) {
                old.setGameMode(GameType.CREATIVE);
                old.addTag("test:saved");
                if (tagged) old.addTag(REPAIR_TAG);
                var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(old.getGameProfile(), false);
                players.remove(old);
                try (var next = new LifecycleGameTest.TestPlayer(world, cookie)) {
                    helper.assertTrue(next.getTags().contains("test:saved"), "Player data was not reloaded");
                    helper.assertTrue(!next.getTags().contains(REPAIR_TAG) && next.isCreative() != tagged,
                            tagged ? "Orphan repair grant survived login" : "Unmarked admin lost creative");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_tag_capacity")
    public void missingMarkerCapacityPreventsGrantAndInventoryLoss(GameTestHelper helper) {
        var world = helper.getLevel();
        var item = net.minecraft.world.item.Items.EMERALD;
        try (var player = new LifecycleGameTest.TestPlayer(world, "repair_capacity")) {
            player.setGameMode(GameType.ADVENTURE);
            player.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(item, 7));
            for (int i = 0; i < 1024; i++) player.addTag("test:tag" + i);
            helper.assertTrue(!RepairModeManager.enter(player, "repair_capacity") && !player.isCreative()
                    && !RepairModeManager.isRepairer(player) && player.getInventory().countItem(item) == 7,
                    "Missing tag should abort before modifying player state");
        } finally {
            RepairModeManager.resetAll(world.getServer());
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_rejoin")
    public void fastReconnectCannotInheritRepairPrivileges(GameTestHelper helper) {
        var world = helper.getLevel();
        var server = world.getServer();
        var item = net.minecraft.world.item.Items.EMERALD;
        var map = "repair_rejoin";
        try (var old = new LifecycleGameTest.TestPlayer(world, "repair_rejoin")) {
            old.setGameMode(GameType.ADVENTURE);
            old.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(item, 7));
            helper.assertTrue(RepairModeManager.enter(old, map) && old.isCreative() && old.getTags().contains(REPAIR_TAG)
                    && RepairModeManager.isMapLocked(map), "Repair did not start");
            var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(old.getGameProfile(), false);
            server.getPlayerList().remove(old);
            helper.assertTrue(RepairModeManager.isRepairer(old), "Expected queued cleanup to be outstanding");
            try (var next = new LifecycleGameTest.TestPlayer(world, cookie)) {
                helper.assertTrue(!RepairModeManager.isRepairer(next) && !RepairModeManager.isMapLocked(map)
                        && !next.getTags().contains(REPAIR_TAG)
                        && next.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
                        "Replacement inherited repair lock or privileges");
                helper.assertTrue(next.getInventory().countItem(item) == 7, "Pre-repair inventory not restored once");
                // Run the positioning step used by the delayed login tick without relying on wall time.
                PlayerJoinUtils.adjustPlayerPosition(next);
                helper.assertTrue(next.getInventory().getItem(3).is(item) && next.getInventory().countItem(item) == 7,
                        "Delayed login placement erased restored inventory");
            }
        } finally {
            RepairModeManager.resetAll(server);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_active_rejoin")
    public void reconnectDuringMatchDefersOriginalInventoryUntilLobby(GameTestHelper helper) {
        deferredUntilLobby(helper, Departure.STAY);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_second_disconnect")
    public void repeatedDisconnectCannotConsumeDeferredInventory(GameTestHelper helper) {
        deferredUntilLobby(helper, Departure.DISCONNECT);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_channel_closed")
    public void closedConnectionCannotConsumeWhileDisconnectQueued(GameTestHelper helper) {
        deferredUntilLobby(helper, Departure.CHANNEL_CLOSED);
    }

    private enum Departure { STAY, DISCONNECT, CHANNEL_CLOSED }

    private void deferredUntilLobby(GameTestHelper helper, Departure departure) {
        var world = helper.getLevel();
        var server = world.getServer();
        var game = SREGameWorldComponent.KEY.get(world);
        var status = game.getGameStatus();
        var original = net.minecraft.world.item.Items.EMERALD;
        var creative = net.minecraft.world.item.Items.DIAMOND;
        var map = switch (departure) {
            case STAY -> "repair_active";
            case DISCONNECT -> "repair_repeat";
            case CHANNEL_CLOSED -> "repair_closed";
        };
        try (var old = new LifecycleGameTest.TestPlayer(world, map)) {
            old.setGameMode(GameType.ADVENTURE);
            old.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(original, 7));
            helper.assertTrue(RepairModeManager.enter(old, map) && old.isCreative(), "Repair did not start");
            old.getInventory().setItem(4, new net.minecraft.world.item.ItemStack(creative, 8));
            var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(old.getGameProfile(), false);
            game.setGameStatus(SREGameWorldComponent.GameStatus.ACTIVE);
            server.getPlayerList().remove(old);
            try (var next = new LifecycleGameTest.TestPlayer(world, cookie)) {
                RepairModeManager.tickGameModeRefresh(server);
                helper.assertTrue(!RepairModeManager.isMapLocked(map) && !RepairModeManager.isRepairer(next)
                        && next.isSpectator(), "Repair cleanup overrode spectator placement");
                helper.assertTrue(next.getInventory().countItem(original) == 0
                        && next.getInventory().countItem(creative) == 0, "Inventory leaked into active match");
                next.setGameMode(GameType.ADVENTURE);
                game.setGameStatus(SREGameWorldComponent.GameStatus.INITIATING);
                RepairModeManager.tickGameModeRefresh(server);
                helper.assertTrue(next.getInventory().countItem(original) == 0, "Inventory leaked during initialization");
                if (departure == Departure.DISCONNECT) RepairModeManager.onPlayerDisconnect(next.getUUID(), server);
                var drained = new java.util.concurrent.atomic.AtomicBoolean();
                if (departure == Departure.CHANNEL_CLOSED) {
                    java.util.concurrent.CompletableFuture.runAsync(() -> {
                        next.channel.close().syncUninterruptibly();
                        server.execute(() -> drained.set(true));
                    }).join();
                    helper.assertTrue(!drained.get() && !next.connection.isAcceptingMessages(),
                            "Expected closed connection before queued callbacks");
                }
                game.setGameStatus(SREGameWorldComponent.GameStatus.INACTIVE);
                RepairModeManager.tickGameModeRefresh(server);
                if (departure != Departure.STAY) {
                    helper.assertTrue(next.getInventory().countItem(original) == 0,
                            "Repeated disconnect consumed snapshot before player table removal");
                    server.getPlayerList().remove(next);
                    try (var last = new LifecycleGameTest.TestPlayer(world, cookie)) {
                        if (departure == Departure.CHANNEL_CLOSED) server.managedBlock(drained::get);
                        assertRestoredOnce(helper, last);
                    }
                } else assertRestoredOnce(helper, next);
            }
        } finally {
            game.setGameStatus(status);
            RepairModeManager.resetAll(server);
            GameUtils.resetServerState();
        }
        helper.succeed();
    }

    private void assertRestoredOnce(GameTestHelper helper, LifecycleGameTest.TestPlayer player) {
        var original = net.minecraft.world.item.Items.EMERALD;
        helper.assertTrue(player.getInventory().countItem(original) == 7
                && player.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) == 0,
                "Lobby did not restore the original snapshot");
        player.getInventory().removeItem(3, 1);
        RepairModeManager.tickGameModeRefresh(player.getServer());
        helper.assertTrue(player.getInventory().countItem(original) == 6, "Lobby re-applied a consumed snapshot");
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_disconnect")
    public void disconnectBeforeRemovalWaitsForNewConnection(GameTestHelper helper) {
        departingPlayer(helper, false);
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_shutdown")
    public void stopBeforeRemovalWaitsForNewConnection(GameTestHelper helper) {
        departingPlayer(helper, true);
    }

    private void departingPlayer(GameTestHelper helper, boolean stopping) {
        var world = helper.getLevel();
        var server = world.getServer();
        var item = net.minecraft.world.item.Items.EMERALD;
        var map = stopping ? "repair_stop" : "repair_leave";
        try (var old = new LifecycleGameTest.TestPlayer(world, map)) {
            old.setGameMode(GameType.ADVENTURE);
            old.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(item, 7));
            helper.assertTrue(RepairModeManager.enter(old, map), "Repair did not start");
            var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(old.getGameProfile(), false);
            if (stopping) RepairModeManager.resetAll(server);
            else RepairModeManager.onPlayerDisconnect(old.getUUID(), server);
            RepairModeManager.tickGameModeRefresh(server);
            helper.assertTrue(!RepairModeManager.isMapLocked(map)
                    && old.getInventory().countItem(item) == 0, "Departing player consumed pending inventory");
            server.getPlayerList().remove(old);
            try (var next = new LifecycleGameTest.TestPlayer(world, cookie)) {
                helper.assertTrue(next.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                        && next.getInventory().countItem(item) == 7, "New connection missed pre-repair inventory");
            }
        } finally {
            RepairModeManager.resetAll(server);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_repair_flight")
    public void cancelBetweenRefreshTicksRevokesRepairFlight(GameTestHelper helper) {
        var world = helper.getLevel();
        var server = world.getServer();
        try (var player = new LifecycleGameTest.TestPlayer(world, "repair_flight")) {
            player.setGameMode(GameType.ADVENTURE);
            helper.assertTrue(RepairModeManager.enter(player, "repair_flight"), "Repair did not start");
            player.getAbilities().flying = true;
            RepairModeManager.scheduleGameModeRefresh();
            RepairModeManager.tickGameModeRefresh(server);
            helper.assertTrue(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
                    && player.getAbilities().flying, "Expected temporary flight during refresh");
            helper.assertTrue(RepairModeManager.exit(player), "Repair exit failed");
            RepairModeManager.tickGameModeRefresh(server);
            helper.assertTrue(!player.getAbilities().mayfly && !player.getAbilities().flying && !player.isCreative()
                            && !player.getTags().contains(REPAIR_TAG),
                    "Repair flight outlived exit");
        } finally {
            RepairModeManager.resetAll(server);
        }
        helper.succeed();
    }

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
