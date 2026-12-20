package com.habitrain.core.client;

import com.habitrain.core.api.GameModeIds;
import com.habitrain.core.api.ModeMapVoteConfig;
import com.habitrain.core.api.VoteOption;
import com.habitrain.core.api.VoteResult;
import com.habitrain.core.api.match.MatchEvents;
import com.habitrain.core.client.gui.OptionVoteScreen;
import com.habitrain.core.client.gui.OptionVoteState;
import com.habitrain.core.client.gui.VoteLaunchOverlayState;
import com.habitrain.core.client.gui.VoteLaunchSession;
import com.habitrain.core.client.gui.VoteLaunchTransitionScreen;
import com.habitrain.core.game.sre.map.MapVoteLoadCoordinator;
import com.habitrain.core.game.sre.replay.VisualDimensionProbe;
import com.habitrain.core.scene.client.replay.ReplayVisualClient;
import com.habitrain.core.game.sre.match.ServerMatchContext;
import com.habitrain.core.game.sre.match.SingleMatchGate;
import com.habitrain.core.game.sre.mode.ForcedReadyJoinGate;
import com.habitrain.core.vote.ModeMapVoteOrchestrator;
import com.habitrain.core.vote.OptionVoteManager;
import io.wifi.starrailexpress.SRE;
import io.wifi.starrailexpress.api.GameMode;
import io.wifi.starrailexpress.api.SREGameModes;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent.GameStatus;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.game.ServerTaskInfoClasses;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class CoreVoteClientProbe implements ClientModInitializer {
    private enum Attempt {
        MISSING, BROKEN, FULL, PARTIAL, CONFIRMATION, INSUFFICIENT, STOP, FAILURE, SUCCESS;

        boolean usesProbeMode() { return this == STOP || this == FAILURE || this == SUCCESS; }
    }
    private enum Step { OPEN, VISUAL_START, VISUAL_LEAVE, VISUAL_RETURN, VISUAL_STOP, JOIN, VOTE, RESULT, CONFIRMED, ABORTED, LAUNCHED, RETURNED, LEAVE, DONE }

    private static final class ProbeMode extends GameMode {
        private final RuntimeException failure = new IllegalStateException("Expected initialization failure");
        private boolean fail;

        ProbeMode() { super(SRE.id("vote_probe"), 1200, 1); }

        @Override public boolean canHaveMeeting() { return false; }
        @Override public boolean enablePlayAreaDetections() { return false; }
        @Override public boolean enableEnvironmentDetection() { return false; }

        @Override public void beforeInitializeGame(ServerLevel level, SREGameWorldComponent game, List<ServerPlayer> players) {
            if (fail) throw failure;
        }

        @Override public void initializeGame(ServerLevel level, SREGameWorldComponent game, List<ServerPlayer> players) {
            for (var player : players) game.addRole(player, TMMRoles.CIVILIAN, false);
        }
    }

    private final VisualDimensionProbe visual = new VisualDimensionProbe();
    private final ProbeMode mode = new ProbeMode();
    private Attempt attempt = Attempt.MISSING;
    private Step step;
    private long deadline;
    private CompletableFuture<Void> serverCheck;
    private CompletableFuture<VoteResult> result;
    private int settlements;
    private int completedWorlds;
    private Class<? extends ServerTaskInfoClasses.ServerTaskInfo> cancelAt;
    private boolean reachedReset;

    @Override public void onInitializeClient() {
        SREGameModes.registerGameMode(mode);
        MatchEvents.ROUND_ENDED.register((level, outcome) -> settlements++);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!MapVoteLoadCoordinator.isLoading(server.overworld()) || GameUtils.serverTaskQueue.isEmpty()) return;
            var task = GameUtils.serverTaskQueue.getFirst();
            reachedReset = true;
            if (cancelAt != null && cancelAt.isInstance(task)) {
                SRE.LOGGER.info("Core vote cancelling {}", task.getClass().getSimpleName());
                task.cancelled = true;
                cancelAt = null;
            }
        });
        advance(Step.OPEN);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                tick(client);
            } catch (Exception | AssertionError failure) {
                SRE.LOGGER.error("Core vote failed at {} {}", attempt, step, failure);
                finish(client, "FAILED " + attempt + " " + step + ": " + failure);
            }
        });
    }

    private void advance(Step next) {
        step = next;
        int timeout = switch (next) {
            case OPEN, VISUAL_START, VISUAL_LEAVE, VISUAL_RETURN, JOIN -> 90;
            case ABORTED -> 5;
            default -> 25;
        };
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeout);
        SRE.LOGGER.info("Core vote {} {}", attempt, step);
    }

    private void tick(Minecraft client) {
        if (step == Step.DONE) return;
        check(System.nanoTime() < deadline, "Timeout, screen=" + client.screen + ", map=" + VoteLaunchSession.getMapId());
        if (serverCheck != null) {
            if (!serverCheck.isDone()) return;
            serverCheck.join();
            serverCheck = null;
        }
        String map = "probe_" + attempt.name().toLowerCase(java.util.Locale.ROOT);
        switch (step) {
            case OPEN -> {
                if (!client.isGameLoadFinished() || client.getOverlay() != null) return;
                advance(Step.VISUAL_START);
                createWorld(client);
            }
            case VISUAL_START -> {
                if (client.level == null || client.player == null || client.screen != null) return;
                check(!ReplayVisualClient.recording(), "Stale replay session");
                check(SREGameWorldComponent.KEY.get(client.level).getRoles().isEmpty(), "Old role mirror on join");
                checkIdle();
                submit(client, visual::start);
                advance(Step.VISUAL_LEAVE);
            }
            case VISUAL_LEAVE -> {
                if (!ReplayVisualClient.recording()) return;
                submit(client, visual::leave);
                advance(Step.VISUAL_RETURN);
            }
            case VISUAL_RETURN -> {
                if (client.level == null || client.level.dimension() != Level.NETHER
                        || client.screen != null || ReplayVisualClient.recording()) return;
                submit(client, visual::rejoin);
                advance(Step.VISUAL_STOP);
            }
            case VISUAL_STOP -> {
                if (client.level == null || client.level.dimension() != Level.OVERWORLD
                        || client.screen != null || !ReplayVisualClient.recording()) return;
                submit(client, visual::finish);
                advance(Step.JOIN);
            }
            case JOIN -> {
                if (ReplayVisualClient.recording()) return;
                if (client.level == null || client.player == null || client.screen != null) return;
                checkIdle();
                result = new CompletableFuture<>();
                submit(client, level -> {
                    checkLobby(level, 0);
                    if (!attempt.usesProbeMode()) {
                        startMapVote(level, map);
                    } else {
                        check(OptionVoteManager.start(level, "map", map, "", List.of(new VoteOption(map, map)),
                                4, result::complete), "Could not open vote");
                    }
                });
                advance(Step.VOTE);
            }
            case VOTE -> {
                if (!(client.screen instanceof OptionVoteScreen screen)) return;
                check(OptionVoteState.isActive() && !VoteLaunchSession.isActive(), "Stale ballot");
                screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(OptionVoteState.isSelected(map), "Could not select " + map);
                advance(Step.RESULT);
            }
            case RESULT -> {
                if (!attempt.usesProbeMode()) {
                    if (OptionVoteState.isActive()) return;
                    var candidate = OptionVoteState.getCandidates().getFirst();
                    check(candidate.optionId().equals(map) && candidate.votes() == 1, "Map vote did not count");
                    advance(Step.ABORTED);
                    return;
                }
                if (!result.isDone() || !VoteLaunchSession.isActive()) return;
                var ballot = result.join();
                check(map.equals(ballot.winnerId()) && !ballot.randomPick() && ballot.tallies().get(map) == 1,
                        "Expected one player vote: " + ballot);
                check(map.equals(VoteLaunchSession.getWinningMapId()) && !VoteLaunchSession.isStartConfirmed()
                        && !VoteLaunchOverlayState.isActive(), "Wrong pre-confirmation state");
                submit(client, level -> start(level, map));
                advance(Step.CONFIRMED);
            }
            case CONFIRMED -> {
                if (!(client.screen instanceof VoteLaunchTransitionScreen)) return;
                check(VoteLaunchOverlayState.isActive() && VoteLaunchSession.isStartConfirmed()
                        && !VoteLaunchSession.isLaunchConfirmed() && map.equals(VoteLaunchSession.getWinningMapId()),
                        "Wrong launch cover");
                if (attempt == Attempt.SUCCESS) {
                    advance(Step.LAUNCHED);
                } else {
                    submit(client, this::abort);
                    advance(Step.ABORTED);
                }
            }
            case ABORTED -> {
                check(!VoteLaunchSession.isLaunchConfirmed() && !VoteLaunchSession.isGameActive()
                        && (attempt.usesProbeMode() || !VoteLaunchSession.isStartConfirmed()), "Unexpected launch");
                if (VoteLaunchSession.isActive()) return;
                checkIdle();
                if (client.screen instanceof OptionVoteScreen) return;
                check(client.screen == null, "Screen not returned after abort: " + client.screen);
                boolean expectReset = !attempt.usesProbeMode() && attempt != Attempt.MISSING && attempt != Attempt.BROKEN;
                submit(client, level -> {
                    checkLobby(level, 0);
                    check(cancelAt == null && reachedReset == expectReset, "Wrong reset stage");
                    reachedReset = false;
                });
                attempt = Attempt.values()[attempt.ordinal() + 1];
                advance(Step.JOIN);
            }
            case LAUNCHED -> {
                check(client.screen instanceof VoteLaunchTransitionScreen && VoteLaunchOverlayState.isActive(),
                        "Premature exit");
                if (!VoteLaunchSession.isLaunchConfirmed() || !VoteLaunchSession.isGameActive()) return;
                check(VoteLaunchSession.getProgress() == 100 && map.equals(VoteLaunchSession.getWinningMapId()),
                        "Wrong launch result");
                advance(Step.RETURNED);
            }
            case RETURNED -> {
                if (client.screen instanceof VoteLaunchTransitionScreen) return;
                check(client.screen == null && !VoteLaunchOverlayState.isActive() && !VoteLaunchSession.isActive()
                        && VoteLaunchOverlayState.isBlockingNow(), "Normal exit did not restore the game with camera grace");
                submit(client, level -> {
                    check(SREGameWorldComponent.KEY.get(level).getGameStatus() == GameStatus.ACTIVE
                            && ServerMatchContext.GATE.snapshot().phase() == SingleMatchGate.Phase.RUNNING
                            && !MapVoteLoadCoordinator.isLoading(level), "Retry did not reach RUNNING");
                    GameUtils.finalizeGame(level);
                    checkLobby(level, 1);
                });
                advance(Step.LEAVE);
            }
            case LEAVE -> {
                client.level.disconnect();
                client.disconnect(new TitleScreen());
                check(client.level == null && client.getConnection() == null && SRE.SERVER == null,
                        "Connection survived world exit");
                check(!ReplayVisualClient.recording() && !VoteLaunchSession.isActive()
                        && !VoteLaunchOverlayState.isActive(), "Replay or vote mirror survived world exit");
                check(settlements == 1, "Unexpected callback on disconnect");
                SRE.LOGGER.info("Completed vote world {} with one settlement", ++completedWorlds);
                if (completedWorlds < 2) {
                    settlements = 0;
                    attempt = Attempt.MISSING;
                    result = null;
                    advance(Step.OPEN);
                } else finish(client, "PASS");
            }
        }
    }

    private void submit(Minecraft client, Consumer<ServerLevel> action) {
        var server = client.getSingleplayerServer();
        serverCheck = server.submit(() -> action.accept(server.overworld()));
    }

    private void startMapVote(ServerLevel level, String map) {
        try {
            Path directory = level.getServer().getWorldPath(LevelResource.ROOT).resolve("train_maps");
            Files.createDirectories(directory);
            Path file = directory.resolve(map + ".json");
            Files.writeString(file, "{\"mustCopy\":true,\"noReset\":false}");
            var config = new ModeMapVoteConfig();
            config.modeIds = List.of(GameModeIds.REGISTRY_MURDER);
            config.mapIds = List.of(map);
            config.mapDurationSeconds = 4;
            check(ModeMapVoteOrchestrator.start(level, config), ModeMapVoteOrchestrator.lastFailure(level));
            if (attempt == Attempt.MISSING) Files.move(file, directory.resolve(map + ".bak"));
            if (attempt == Attempt.BROKEN) Files.writeString(file, "{");
            cancelAt = switch (attempt) {
                case FULL -> ServerTaskInfoClasses.FullTrainResetTask.class;
                case PARTIAL -> ServerTaskInfoClasses.OnlySomeBlockResetTask.class;
                case CONFIRMATION -> ServerTaskInfoClasses.SchedulerTask.class;
                default -> null;
            };
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void start(ServerLevel level, String map) {
        var roster = List.of(level.players().getFirst().getUUID());
        MapVoteLoadCoordinator.beginLoad(level, map, mode.identifier.toString());
        check(ServerMatchContext.GATE.start(ServerMatchContext.dimension(level)), "Vote hand-off failed");
        ForcedReadyJoinGate.snapshot(roster);
        GameUtils.setForcedReadyPlayers(roster);
        mode.fail = attempt == Attempt.FAILURE;
        GameUtils.trueStartGame(level, mode, mode.defaultStartTime);
        check(SREGameWorldComponent.KEY.get(level).getGameStatus() == GameStatus.STARTING
                && MapVoteLoadCoordinator.isLoading(level), "Start refused");
    }

    private void abort(ServerLevel level) {
        check(SREGameWorldComponent.KEY.get(level).getGameStatus() == GameStatus.STARTING, "Missed fade");
        if (attempt == Attempt.STOP) {
            GameUtils.stopGame(level);
        } else {
            try {
                GameUtils.initializeGame(level);
                throw new AssertionError("Initialization failure lost");
            } catch (RuntimeException failure) {
                if (failure != mode.failure) throw failure;
            }
        }
        checkLobby(level, 0);
    }

    private void checkLobby(ServerLevel level, int expectedSettlements) {
        check(!GameUtils.isStartingGame && SREGameWorldComponent.KEY.get(level).getGameStatus() == GameStatus.INACTIVE
                && ServerMatchContext.GATE.snapshot().phase() == SingleMatchGate.Phase.LOBBY
                && !MapVoteLoadCoordinator.isLoading(level) && MapVoteLoadCoordinator.selectedMapId(level) == null
                && ForcedReadyJoinGate.view().isEmpty() && settlements == expectedSettlements, "Lobby not released");
    }

    private static void checkIdle() {
        check(!VoteLaunchSession.isActive() && !VoteLaunchSession.isStartConfirmed()
                && VoteLaunchSession.getWinningMapId().isEmpty() && VoteLaunchSession.getProgress() == 0,
                "Launch state survived abort");
        check(!VoteLaunchOverlayState.isBlockingNow(), "Camera still blocked");
        check(!VoteLaunchOverlayState.isAmbientSoundBlockingNow(), "Ambient sound still blocked");
    }

    private static void createWorld(Minecraft client) {
        client.options.pauseOnLostFocus = false;
        client.options.renderDistance().set(3);
        client.options.simulationDistance().set(5);
        String name = "vote_" + UUID.randomUUID();
        check(!Files.exists(client.getLevelSource().getLevelPath(name)), "Refusing to overwrite a save");
        var settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        client.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(123, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .createWorldDimensions(), new TitleScreen());
    }

    private void finish(Minecraft client, String message) {
        advance(Step.DONE);
        try {
            Files.writeString(Path.of("vote-cycle.txt"), message);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } finally {
            client.stop();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
