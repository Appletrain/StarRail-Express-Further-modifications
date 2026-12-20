package io.wifi.starrailexpress.game;

import com.habitrain.core.api.GameModeIds;
import com.habitrain.core.api.ModeMapVoteConfig;
import com.habitrain.core.api.match.MatchEvents;
import com.habitrain.core.api.scene.asset.SceneAssetCodec;
import com.habitrain.core.api.scene.asset.SceneAssetDescriptor;
import com.habitrain.core.api.scene.model.SceneBounds;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.game.sre.map.MapVoteLoadCoordinator;
import com.habitrain.core.game.sre.match.MatchEventBridge;
import com.habitrain.core.game.sre.match.ServerMatchContext;
import com.habitrain.core.game.sre.match.SingleMatchGate;
import com.habitrain.core.game.sre.mode.ForcedReadyJoinGate;
import com.habitrain.core.network.MapVoteLaunchAbortPayload;
import com.habitrain.core.network.MapVoteLaunchTransitionPayload;
import com.habitrain.core.network.MapVoteProgressPayload;
import com.habitrain.core.network.MapVoteStartConfirmedPayload;
import com.habitrain.core.network.RoleStateSyncPayload;
import com.habitrain.core.scene.network.SceneAssetPrefetchS2C;
import com.habitrain.core.scene.server.SceneAssetStore;
import com.habitrain.core.scene.server.ScenePreloadCoordinator;
import com.habitrain.core.vote.ModeMapVoteOrchestrator;
import com.habitrain.core.vote.OptionVoteManager;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.wifi.starrailexpress.SRE;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.contract.match.GameLifecycleEvents;
import io.wifi.starrailexpress.event.OnTrainAreaHaveReseted;
import io.wifi.starrailexpress.game.modes.SREMurderGameMode;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.fabricmc.fabric.impl.networking.server.ServerNetworkingImpl;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CoreVoteProbe implements FabricGameTest, ModInitializer {
    private static int cancelledCleanups;
    private static int settlements;
    private static RuntimeException lateFailure;

    private static final class Participant extends ServerPlayer implements AutoCloseable {
        final EmbeddedChannel channel;

        Participant(ServerLevel world, String name) {
            this(world, CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false));
        }

        Participant(ServerLevel world, CommonListenerCookie cookie) {
            super(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            var conn = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(conn);
            world.getServer().getPlayerList().placeNewPlayer(conn, this, cookie);
        }

        long count(Class<?> type) {
            channel.runPendingTasks();
            channel.flushOutbound();
            return channel.outboundMessages().stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                    && type.isInstance(custom.payload())).count();
        }

        List<Integer> progressValues() {
            channel.runPendingTasks();
            channel.flushOutbound();
            List<Integer> values = new ArrayList<>();
            for (Object packet : channel.outboundMessages()) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof MapVoteProgressPayload progress) {
                    values.add(progress.progress());
                }
            }
            return values;
        }

        @Override public void close() {
            var players = serverLevel().getServer().getPlayerList();
            if (players.getPlayer(getUUID()) == this) players.remove(this);
            channel.finishAndReleaseAll();
        }
    }

    @Override public void onInitialize() {
        OnTrainAreaHaveReseted.EVENT.register(world -> {
            if (lateFailure != null) throw lateFailure;
        });
        MatchEvents.ROUND_ENDED.register((world, result) -> settlements++);
        MatchEventBridge.CLEANUP.register((world, published) -> {
            if (!published) cancelledCleanups++;
        });
        ServerPlayConnectionEvents.INIT.register((handler, server) -> {
            if (!(handler.player instanceof Participant)) return;
            var channels = List.of("world_sync", "entity_sync", "scoreboard_sync", "team_sync").stream()
                    .map(path -> ResourceLocation.fromNamespaceAndPath("cardinal-components", path)).toList();
            ServerNetworkingImpl.getAddon(handler).handle(new RegistrationPayload(RegistrationPayload.REGISTER, channels));
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, batch = "core_role_state_join")
    public void rejoinPublishesOneCompleteSnapshot(GameTestHelper helper) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "sync_rejoin"), false);
        // The first login leaves before the end-of-tick flush. The replacement has a new listener.
        try (var previous = new Participant(helper.getLevel(), cookie)) {
            helper.assertTrue(previous.count(RoleStateSyncPayload.class) == 0, "Premature role-state snapshot");
        }
        var current = new Participant(helper.getLevel(), cookie);
        helper.runAfterDelay(2, () -> {
            try (current) {
                current.channel.runPendingTasks();
                current.channel.flushOutbound();
                var frames = current.channel.outboundMessages().stream()
                        .filter(ClientboundCustomPayloadPacket.class::isInstance)
                        .map(ClientboundCustomPayloadPacket.class::cast)
                        .map(ClientboundCustomPayloadPacket::payload)
                        .filter(RoleStateSyncPayload.class::isInstance)
                        .map(RoleStateSyncPayload.class::cast)
                        .filter(packet -> packet.snapshotBegin() || packet.snapshotEnd()).toList();
                helper.assertTrue(frames.size() == 2 && frames.getFirst().snapshotBegin()
                        && !frames.getFirst().snapshotEnd() && frames.getLast().snapshotEnd()
                        && !frames.getLast().snapshotBegin()
                        && frames.getFirst().snapshotId() == frames.getLast().snapshotId()
                        && frames.getFirst().revision() < frames.getLast().revision(),
                        "Expected a single full role snapshot on the new connection, frames=" + frames.size());
            }
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteInsufficient(GameTestHelper helper) { verify(helper, "insufficient"); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteLeaveDuringFade(GameTestHelper helper) { verify(helper, "leave"); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteStopDuringFade(GameTestHelper helper) { verify(helper, "stop"); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteException(GameTestHelper helper) { verify(helper, "exception"); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteLateJoinAfterAbort(GameTestHelper helper) throws IOException {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var mode = new SREMurderGameMode(SRE.id("vote_probe"), 100, 1);
        var scenes = ConfigManager.getInstance().getSceneMotionSettings();
        var assets = SceneAssetStore.getInstance();
        var preload = ScenePreloadCoordinator.getInstance();
        String map = "vote_preload_" + UUID.randomUUID();
        try (var staying = new Participant(world, "vote_stay")) {
            scenes.getOrCreateProfile(map).setEnabled(true);
            var section = new SceneAssetCodec.SectionData(0, 0, 0, List.of("minecraft:air"),
                    new short[4096], new byte[2048], new byte[2048]);
            var data = new SceneAssetCodec.AssetData(1, "minecraft:overworld", new SceneBounds(0, 0, 0, 16, 16, 16),
                    map, List.of(section));
            byte[] bytes = SceneAssetCodec.encode(data);
            var descriptor = new SceneAssetDescriptor(SceneAssetCodec.calculateSha256(bytes),
                    SceneAssetCodec.estimateUncompressedSize(data), bytes.length, 1, 1, map, 1L);
            helper.assertTrue(assets.saveAsset(map, bytes, descriptor), "Could not prepare scene");
            var roster = List.of(staying.getUUID());
            beginVoteStart(world, map, "vote_probe");
            ForcedReadyJoinGate.snapshot(roster);
            GameUtils.setForcedReadyPlayers(roster);
            GameUtils.trueStartGame(world, mode, 100);
            helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.STARTING, "No fade");
            var reservation = ServerMatchContext.GATE.snapshot();
            GameUtils.finalizeGame(world.getServer().getLevel(net.minecraft.world.level.Level.NETHER));
            helper.assertTrue(ServerMatchContext.GATE.snapshot().equals(reservation)
                    && ForcedReadyJoinGate.contains(staying.getUUID()) && !preload.allReady(world),
                    "Unrelated dimension ended a pending launch or missing preload");
            try (var control = new Participant(world, "join_control")) {
                var progress = control.count(MapVoteProgressPayload.class);
                var confirms = control.count(MapVoteStartConfirmedPayload.class);
                helper.assertTrue(progress == 1 && confirms == 1 && control.count(SceneAssetPrefetchS2C.class) == 1,
                        "Active load not synchronized to new player");
            }
            GameUtils.stopGame(world);
            helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.INACTIVE
                    && preload.allReady(world), "Pending scene after rollback");
            MapVoteLoadCoordinator.tickSecond(world.getServer());
            try (var newcomer = new Participant(world, "join_after")) {
                var progress = newcomer.count(MapVoteProgressPayload.class);
                var confirms = newcomer.count(MapVoteStartConfirmedPayload.class);
                var observed = "joinAfterAbort SRE=" + game.getGameStatus() + " gate=" + ServerMatchContext.GATE.snapshot().phase()
                        + " selectedMap=" + MapVoteLoadCoordinator.selectedMapId(world) + " progress=" + progress + " confirms=" + confirms;
                helper.assertTrue(progress == 0 && confirms == 0 && MapVoteLoadCoordinator.selectedMapId(world) == null
                        && newcomer.count(SceneAssetPrefetchS2C.class) == 0, observed);
            }
        } finally {
            GameUtils.stopGame(world);
            MapVoteLoadCoordinator.reset(world);
            scenes.removeMapOverride(map);
            assets.deleteAsset(map);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteCancelTasks(GameTestHelper helper) {
        var world = helper.getLevel();
        var areas = AreasWorldComponent.KEY.get(world);
        var game = SREGameWorldComponent.KEY.get(world);
        var mode = new SREMurderGameMode(SRE.id("vote_probe"), 100, 1);
        var gate = ServerMatchContext.GATE;
        try (var staying = new Participant(world, "vote_stay")) {
            var roster = List.of(staying.getUUID());
            var retired = new ArrayList<ServerTaskInfoClasses.ServerTaskInfo>();
            for (int stage = 0; stage < 3; stage++) {
                beginVoteStart(world, "probe", "vote_probe");
                ForcedReadyJoinGate.snapshot(roster);
                GameUtils.setForcedReadyPlayers(roster);
                GameUtils.beginStart(world, mode, 100);
                reservePending(world);
                ServerTaskInfoClasses.ServerTaskInfo task = switch (stage) {
                    case 0 -> new ServerTaskInfoClasses.FullTrainResetTask(areas, world, mode, 100);
                    case 1 -> new ServerTaskInfoClasses.OnlySomeBlockResetTask(new ArrayList<>(), world, mode, 100, areas);
                    default -> GameUtils.startConfirmationTask();
                };
                GameUtils.queueResetTask(null, task);
                for (var previous : retired) previous.onFinished();
                helper.assertTrue(GameUtils.ownsStartTask(task) && MapVoteLoadCoordinator.isLoading(world)
                        && ForcedReadyJoinGate.contains(staying.getUUID()) && GameUtils.serverTaskQueue.equals(List.of(task)),
                        "Stale callback took ownership");
                task.cancelled = true;
                GameUtils.tickResetQueue(world.getServer());
                retired.add(task);
                var aborts = staying.count(MapVoteLaunchAbortPayload.class);
                helper.assertTrue(!GameUtils.isStartingGame && GameUtils.forcedReadyPlayers() == null
                        && GameUtils.serverTaskQueue.isEmpty() && game.getGameStatus() == SREGameWorldComponent.GameStatus.INACTIVE
                        && gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY && !MapVoteLoadCoordinator.isLoading(world)
                        && ForcedReadyJoinGate.view().isEmpty() && staying.count(MapVoteStartConfirmedPayload.class) == 0
                        && aborts == stage + 1, "Cancellation stage " + stage);
            }
        } finally {
            GameUtils.stopGame(world);
            MapVoteLoadCoordinator.reset(world);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteColdResetProgressMonotonicAndCancelRetry(GameTestHelper helper) {
        var world = helper.getLevel();
        var areas = AreasWorldComponent.KEY.get(world);
        var savedAreas = new AreasWorldComponent(world);
        savedAreas.copyMapFrom(areas);
        boolean savedNoReset = areas.areasSettings.noReset;
        var game = SREGameWorldComponent.KEY.get(world);
        var gate = ServerMatchContext.GATE;
        var mode = new SREMurderGameMode(SRE.id("vote_s2_probe"), 100, 1);

        var origin = helper.absolutePos(new net.minecraft.core.BlockPos(0, 0, 0));
        var srcMin = new net.minecraft.core.BlockPos((origin.getX() >> 4) << 4, 0, (origin.getZ() >> 4) << 4);
        var srcMax = srcMin.offset(31, 31, 15); // exact 2x1x2 = 4 sections
        var dstMin = srcMin.offset(0, 48, 0);
        try (var staying = new Participant(world, "vote_s2_stay")) {
            ChunkSectionPaletteResetEngine.invalidateAll();
            ChunkSectionPaletteResetEngine.resetStats();
            world.setBlockAndUpdate(srcMin.offset(1, 1, 1), net.minecraft.world.level.block.Blocks.EMERALD_BLOCK.defaultBlockState());
            world.setBlockAndUpdate(srcMin.offset(20, 20, 4), net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState());

            areas.mapName = "vote_s2_cold";
            areas.areasSettings.noReset = false;
            areas.setResetTemplateArea(new net.minecraft.world.phys.AABB(
                    srcMin.getX(), srcMin.getY(), srcMin.getZ(), srcMax.getX(), srcMax.getY(), srcMax.getZ()));
            areas.setResetPasteArea(new net.minecraft.world.phys.AABB(
                    dstMin.getX(), dstMin.getY(), dstMin.getZ(),
                    dstMin.getX() + 31, dstMin.getY() + 31, dstMin.getZ() + 15));

            var roster = List.of(staying.getUUID());
            var fakeClock = new java.util.concurrent.atomic.AtomicLong(1_000_000L);
            ResetTickBudget.configureForTesting(() -> fakeClock.addAndGet(10_000_000L), 5_000_000L, 2_500_000L, 4_000_000L, 2_000_000L);

            // 1) Cold reset progress climbs monotonically across bake ticks, then cancels mid-bake cleanly.
            beginVoteStart(world, "vote_s2_cold", "vote_s2_probe");
            ForcedReadyJoinGate.snapshot(roster);
            GameUtils.setForcedReadyPlayers(roster);
            GameUtils.beginStart(world, mode, 100);
            reservePending(world);
            var coldTask = new ServerTaskInfoClasses.FullTrainResetTask(areas, world, mode, 100);
            GameUtils.queueResetTask(null, coldTask);
            MapVoteLoadCoordinator.tickSecond(world.getServer());
            GameUtils.tickResetQueue(world.getServer());
            MapVoteLoadCoordinator.tickSecond(world.getServer());
            GameUtils.tickResetQueue(world.getServer());
            MapVoteLoadCoordinator.tickSecond(world.getServer());

            List<Integer> midBakeProgress = staying.progressValues();
            helper.assertTrue(midBakeProgress.size() >= 2, "Expected progress broadcasts during cold bake: " + midBakeProgress);
            for (int i = 1; i < midBakeProgress.size(); i++) {
                helper.assertTrue(midBakeProgress.get(i) >= midBakeProgress.get(i - 1),
                        "Vote progress regressed during cold bake: " + midBakeProgress);
            }
            helper.assertTrue(midBakeProgress.getLast() > 0 && midBakeProgress.getLast() < 70,
                    "Expected mid-bake progress within (0,70), got " + midBakeProgress);

            // Cancel mid-bake: abort once, no start confirmed, no partial cache entry, no leaked pin.
            coldTask.cancelled = true;
            GameUtils.tickResetQueue(world.getServer());
            coldTask.onFinished();
            helper.assertTrue(!GameUtils.isStartingGame && !MapVoteLoadCoordinator.isLoading(world)
                    && gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY
                    && staying.count(MapVoteLaunchAbortPayload.class) == 1
                    && staying.count(MapVoteStartConfirmedPayload.class) == 0
                    && ChunkSectionPaletteResetEngine.getCacheStats().currentEntries() == 0
                    && ChunkSectionPaletteResetEngine.getCacheStats().pinnedEntries() == 0,
                    "Mid-bake cancel left dirty state or sent late start");

            // 2) Retry cold reset to completion and verify monotonic progress all the way through STARTING.
            int priorProgressCount = staying.progressValues().size();
            beginVoteStart(world, "vote_s2_cold", "vote_s2_probe");
            ForcedReadyJoinGate.snapshot(roster);
            GameUtils.setForcedReadyPlayers(roster);
            GameUtils.beginStart(world, mode, 100);
            reservePending(world);
            var retryTask = new ServerTaskInfoClasses.FullTrainResetTask(areas, world, mode, 100);
            GameUtils.queueResetTask(null, retryTask);

            for (int tick = 0; tick < 40 && game.getGameStatus() != SREGameWorldComponent.GameStatus.STARTING; tick++) {
                MapVoteLoadCoordinator.tickSecond(world.getServer());
                GameUtils.tickResetQueue(world.getServer());
            }
            MapVoteLoadCoordinator.tickSecond(world.getServer());

            List<Integer> allProgress = staying.progressValues();
            List<Integer> retryProgress = allProgress.subList(priorProgressCount, allProgress.size());
            helper.assertTrue(retryProgress.size() >= 4, "Expected multi-step retry progress: " + retryProgress);
            for (int i = 1; i < retryProgress.size(); i++) {
                helper.assertTrue(retryProgress.get(i) >= retryProgress.get(i - 1),
                        "Vote progress regressed on retry: " + retryProgress);
            }
            helper.assertTrue(retryProgress.getLast() >= 70, "Retry progress did not pass full reset: " + retryProgress);
            helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.STARTING
                    && staying.count(MapVoteStartConfirmedPayload.class) == 1
                    && staying.count(MapVoteLaunchAbortPayload.class) == 1
                    && ChunkSectionPaletteResetEngine.getCacheStats().pinnedEntries() == 0
                    && world.getBlockState(dstMin.offset(1, 1, 1)).is(net.minecraft.world.level.block.Blocks.EMERALD_BLOCK),
                    "Retry did not complete cleanly into STARTING with restored blocks");
        } finally {
            ResetTickBudget.resetDefaultsForTesting();
            GameUtils.stopGame(world);
            MapVoteLoadCoordinator.reset(world);
            gate.release(ServerMatchContext.dimension(world));
            world.setBlock(srcMin.offset(1, 1, 1), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            world.setBlock(srcMin.offset(20, 20, 4), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            world.setBlock(dstMin.offset(1, 1, 1), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            world.setBlock(dstMin.offset(20, 20, 4), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
            areas.copyMapFrom(savedAreas);
            areas.areasSettings.noReset = savedNoReset;
            GameUtils.resetServerState();
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteResolvedMapAbortsOnce(GameTestHelper helper) throws IOException {
        var world = helper.getLevel();
        var directory = world.getServer().getWorldPath(LevelResource.ROOT).resolve("train_maps");
        Files.createDirectories(directory);
        var file = Files.createFile(directory.resolve("vote_preflight.json"));
        var config = new ModeMapVoteConfig();
        config.modeIds = List.of(GameModeIds.REGISTRY_MURDER);
        config.mapIds = List.of("vote_preflight");
        config.mapDurationSeconds = 1;
        try (var player = new Participant(world, "vote_preflight")) {
            helper.assertTrue(ModeMapVoteOrchestrator.start(world, config), "Vote did not start");
            ModeMapVoteOrchestrator.cancel(world);
            helper.assertTrue(player.count(MapVoteLaunchAbortPayload.class) == 0, "Unresolved vote sent launch abort");
            for (int attempt = 1; attempt <= 2; attempt++) {
                Files.writeString(file, "{}");
                helper.assertTrue(ModeMapVoteOrchestrator.start(world, config), "Retry blocked");
                helper.assertTrue(OptionVoteManager.cast(world, player.getUUID(), "map", "vote_preflight"), "Vote refused");
                Files.writeString(file, "{");
                OptionVoteManager.tickSecond(world);
                MapVoteLoadCoordinator.tickSecond(world.getServer());
                helper.assertTrue(!ModeMapVoteOrchestrator.isRunning(world) && !MapVoteLoadCoordinator.isLoading(world)
                        && ServerMatchContext.GATE.snapshot().phase() == SingleMatchGate.Phase.LOBBY
                        && player.count(MapVoteStartConfirmedPayload.class) == 0
                        && player.count(MapVoteLaunchAbortPayload.class) == attempt, "Wrong preflight abort count");
            }
            var previous = new AreasWorldComponent(world);
            var areas = AreasWorldComponent.KEY.get(world);
            previous.copyMapFrom(areas);
            try {
                Files.writeString(file, "{\"mustCopy\":true,\"noReset\":false}");
                helper.assertTrue(ModeMapVoteOrchestrator.start(world, config), "Retry refused after repair");
                helper.assertTrue(OptionVoteManager.cast(world, player.getUUID(), "map", "vote_preflight"), "Retry vote refused");
                OptionVoteManager.tickSecond(world);
                helper.assertTrue(MapVoteLoadCoordinator.isLoading(world) && GameUtils.isStartingGame
                        && player.count(MapVoteLaunchAbortPayload.class) == 2, "Handoff sent premature abort");
                GameUtils.stopGame(world);
                helper.assertTrue(player.count(MapVoteLaunchAbortPayload.class) == 3
                        && ServerMatchContext.GATE.snapshot().phase() == SingleMatchGate.Phase.LOBBY,
                        "Cancellation after handoff did not abort exactly once");
            } finally {
                GameUtils.stopGame(world);
                areas.copyMapFrom(previous);
            }
        } finally {
            ModeMapVoteOrchestrator.cancel(world);
            Files.deleteIfExists(file);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteMaps(GameTestHelper helper) throws IOException {
        var world = helper.getLevel();
        var areas = AreasWorldComponent.KEY.get(world);
        var previous = areas.mapName;
        var directory = world.getServer().getWorldPath(LevelResource.ROOT).resolve("train_maps");
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("vote_broken.json"), "{");
        var mode = new SREMurderGameMode(SRE.id("vote_probe"), 100, 1);
        try (var staying = new Participant(world, "vote_stay")) {
            int attempts = 0;
            for (var map : List.of("vote_missing", "vote_broken")) {
                var roster = List.of(staying.getUUID());
                beginVoteStart(world, map, "vote_probe");
                ForcedReadyJoinGate.snapshot(roster);
                GameUtils.setForcedReadyPlayers(roster);
                areas.mapName = map;
                GameUtils.startGame(world, mode, 100);
                attempts++;
                var status = SREGameWorldComponent.KEY.get(world).getGameStatus();
                var gate = ServerMatchContext.GATE.snapshot().phase();
                var aborts = staying.count(MapVoteLaunchAbortPayload.class);
                helper.assertTrue(!GameUtils.isStartingGame && status == SREGameWorldComponent.GameStatus.INACTIVE
                        && gate == SingleMatchGate.Phase.LOBBY && !MapVoteLoadCoordinator.isLoading(world)
                        && ForcedReadyJoinGate.view().isEmpty() && staying.count(MapVoteStartConfirmedPayload.class) == 0
                        && aborts == attempts, "Map cancellation " + map);
            }
        } finally {
            areas.mapName = previous;
            GameUtils.stopGame(world);
            MapVoteLoadCoordinator.reset(world);
        }
        helper.succeed();
    }

    private static void beginVoteStart(ServerLevel world, String map, String mode) {
        MapVoteLoadCoordinator.beginLoad(world, map, mode);
        if (!ServerMatchContext.GATE.start(ServerMatchContext.dimension(world))) {
            throw new IllegalStateException("Vote hand-off refused");
        }
    }

    private static void reservePending(ServerLevel world) {
        if (!GameLifecycleEvents.RESERVE_START.invoker().reserve(world, GameLifecycleManager.current().request, false)) {
            throw new IllegalStateException("No reservation");
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteAndCommandRace(GameTestHelper helper) {
        var world = helper.getLevel();
        var gate = ServerMatchContext.GATE;
        String dimension = ServerMatchContext.dimension(world);
        var mode = ordinaryMode();
        var game = SREGameWorldComponent.KEY.get(world);
        var previous = game.gameMode;
        var initial = settlements;
        try (var player = new Participant(world, "vote_race")) {
            var roster = List.of(player.getUUID());
            for (int i = 0; i < 10; i++) {
                helper.assertTrue(gate.vote(dimension), "Vote blocked at " + i);
                var reservation = gate.snapshot();
                GameUtils.setForcedReadyPlayers(roster);
                GameUtils.trueStartGame(world, mode, 100);
                helper.assertTrue(gate.snapshot().equals(reservation) && !GameUtils.isStartingGame
                        && GameLifecycleManager.current() == null, "Native start stole the vote");
                beginVoteStart(world, "race_" + i, "vote_probe");
                ForcedReadyJoinGate.snapshot(roster);
                GameUtils.setForcedReadyPlayers(roster);
                GameUtils.trueStartGame(world, mode, 100);
                GameUtils.initializeGame(world);
                ServerMatchContext.tick(world.getServer());
                helper.assertTrue(gate.isCurrent(reservation) && gate.snapshot().phase() == SingleMatchGate.Phase.RUNNING,
                        "Vote lost its reservation");
                advanceLoadClock(world);
                GameUtils.finalizeGame(world);
                helper.assertTrue(gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY && settlements == initial + i + 1,
                        "Stale reservation or duplicate settlement at " + i);
            }
        } finally {
            if (game.getGameStatus() != SREGameWorldComponent.GameStatus.INACTIVE) GameUtils.finalizeGame(world);
            game.gameMode = previous;
            MapVoteLoadCoordinator.reset(world);
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void staleFailureAfterReplacement(GameTestHelper helper) {
        var world = helper.getLevel();
        var gate = ServerMatchContext.GATE;
        var mode = ordinaryMode();
        var runs = new java.util.concurrent.atomic.AtomicInteger();
        var unrelated = new ServerTaskInfoClasses.SchedulerTask(1, runs::incrementAndGet);
        GameUtils.serverTaskQueue.add(unrelated);
        try {
            beginVoteStart(world, "aborted", "vote_probe");
            GameUtils.beginStart(world, mode, 100);
            reservePending(world);
            var old = GameLifecycleManager.current();
            RuntimeException injected = new IllegalStateException("start failure");
            try {
                GameUtils.cancelPendingStart(old, injected);
            } catch (RuntimeException actual) {
                if (actual != injected) throw actual;
            }
            helper.assertTrue(gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY, "Failure kept the gate");
            beginVoteStart(world, "replacement", "vote_probe");
            GameUtils.beginStart(world, mode, 100);
            reservePending(world);
            var replacement = gate.snapshot();
            GameLifecycleEvents.START_RESOLVED.invoker().resolve(world, old.request, false);
            GameLifecycleEvents.START_FAILED.invoker().failed(world, injected);
            GameUtils.cancelPendingStart(old, null);
            GameUtils.tickResetQueue(world.getServer());
            GameUtils.tickResetQueue(world.getServer());
            helper.assertTrue(gate.snapshot().equals(replacement) && GameUtils.isStartingGame && runs.get() == 1
                    && MapVoteLoadCoordinator.isLoading(world), "Stale result affected replacement or lobby task");
        } finally {
            GameUtils.cancelPendingStart(GameLifecycleManager.current(), null);
            GameUtils.serverTaskQueue.remove(unrelated);
            MapVoteLoadCoordinator.reset(world);
        }
        helper.succeed();
    }

    private static SREMurderGameMode ordinaryMode() {
        return new SREMurderGameMode(SRE.id("vote_probe"), 100, 1) {
            @Override public void beforeInitializeGame(ServerLevel level, SREGameWorldComponent state, List<ServerPlayer> players) {}
            @Override public void initializeGame(ServerLevel level, SREGameWorldComponent state, List<ServerPlayer> players) {
                for (var player : players) state.addRole(player, TMMRoles.CIVILIAN, false);
            }
        };
    }

    private static void advanceLoadClock(ServerLevel world) {
        var data = world.getServer().getWorldData().overworldData();
        var time = world.getGameTime();
        try {
            data.setGameTime(time + 105);
            MapVoteLoadCoordinator.tick(world.getServer());
        } finally {
            data.setGameTime(time);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteTwiceThenStart(GameTestHelper helper) {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var gate = ServerMatchContext.GATE;
        var previous = game.gameMode;
        var mode = ordinaryMode();
        var startingSettlements = settlements;
        var startingCleanups = cancelledCleanups;
        try (var staying = new Participant(world, "vote_stay")) {
            var roster = List.of(staying.getUUID());
            for (int attempt = 1; attempt <= 3; attempt++) {
                beginVoteStart(world, "probe_" + attempt, "vote_probe");
                ForcedReadyJoinGate.snapshot(roster);
                GameUtils.setForcedReadyPlayers(roster);
                GameUtils.trueStartGame(world, mode, 100);
                helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.STARTING,
                        "Retry blocked: " + attempt);
                if (attempt < 3) {
                    GameUtils.stopGame(world);
                    GameUtils.finalizeGame(world);
                    helper.assertTrue(cancelledCleanups - startingCleanups == attempt && settlements == startingSettlements
                            && staying.count(MapVoteLaunchAbortPayload.class) == attempt, "Incorrect cleanup: " + attempt);
                } else {
                    GameUtils.initializeGame(world);
                    ServerMatchContext.tick(world.getServer());
                    helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.ACTIVE, "Not active");
                    MapVoteLoadCoordinator.tick(world.getServer());
                    helper.assertTrue(staying.count(MapVoteLaunchTransitionPayload.class) == 0, "Premature transition");
                    advanceLoadClock(world);
                }
            }
            helper.assertTrue(!MapVoteLoadCoordinator.isLoading(world) && staying.count(MapVoteLaunchTransitionPayload.class) == 1
                    && staying.count(MapVoteStartConfirmedPayload.class) == 3, "Normal start");
            GameUtils.finalizeGame(world);
            helper.assertTrue(gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY
                    && settlements == startingSettlements + 1, "After successful match");
            helper.assertTrue(staying.count(MapVoteLaunchAbortPayload.class) == 2
                    && cancelledCleanups - startingCleanups == 2, "Each of two aborted votes needs separate abort and cleanup");
        } finally {
            if (game.getGameStatus() != SREGameWorldComponent.GameStatus.INACTIVE) GameUtils.finalizeGame(world);
            game.gameMode = previous;
            MapVoteLoadCoordinator.reset(world);
            gate.release(ServerMatchContext.dimension(world));
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteLateInitializationFailure(GameTestHelper helper) {
        verify(helper, "late");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteEndBeforeFirstTick(GameTestHelper helper) {
        endBeforeFirstTick(helper, false);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void voteFinalizeFailureBeforeEndEvent(GameTestHelper helper) {
        endBeforeFirstTick(helper, true);
    }

    private static void endBeforeFirstTick(GameTestHelper helper, boolean failBeforeEnd) {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var previous = game.gameMode;
        var startingSettlements = settlements;
        var startingCleanups = cancelledCleanups;
        try (var player = new Participant(world, "quick_end")) {
            var roster = List.of(player.getUUID());
            beginVoteStart(world, "quick_end", "vote_probe");
            ForcedReadyJoinGate.snapshot(roster);
            GameUtils.setForcedReadyPlayers(roster);
            GameUtils.trueStartGame(world, ordinaryMode(), 100);
            GameUtils.initializeGame(world);
            helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.ACTIVE, "Not active");
            if (failBeforeEnd) {
                var failure = new IllegalStateException("injected before OnGameEnd");
                try {
                    try (var scope = new GameLifecycleEvents.FinalizationScope()) {
                        helper.assertTrue(MatchEventBridge.beginNativeFinalization(world, scope), "Finalization refused");
                        throw failure; // Do not mark a failed attempt completed.
                    }
                } catch (RuntimeException actual) {
                    if (actual != failure) throw actual;
                }
                helper.assertTrue(settlements == startingSettlements && cancelledCleanups == startingCleanups + 1,
                        "Failed finalization should only clean up");
            } else {
                GameUtils.finalizeGame(world);
                GameUtils.finalizeGame(world);
                helper.assertTrue(settlements == startingSettlements + 1 && cancelledCleanups == startingCleanups,
                        "Normal end mistaken for rollback");
            }
            helper.assertTrue(!MapVoteLoadCoordinator.isLoading(world) && ForcedReadyJoinGate.view().isEmpty()
                    && ServerMatchContext.GATE.snapshot().phase() == SingleMatchGate.Phase.LOBBY,
                    "Finished game retained a launch, roster or reservation");
            advanceLoadClock(world);
            helper.assertTrue(player.count(MapVoteLaunchTransitionPayload.class) == 0
                    && player.count(MapVoteLaunchAbortPayload.class) == 0, "Stale vote notification after settlement");
        } finally {
            if (game.getGameStatus() != SREGameWorldComponent.GameStatus.INACTIVE) GameUtils.finalizeGame(world);
            game.gameMode = previous;
            MapVoteLoadCoordinator.reset(world);
        }
        helper.succeed();
    }

    private void verify(GameTestHelper helper, String cause) {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var gate = ServerMatchContext.GATE;
        var failure = new IllegalStateException("injected");
        var startingSettlements = settlements;
        var startingCleanups = cancelledCleanups;
        var mode = cause.equals("late") ? ordinaryMode() : new SREMurderGameMode(SRE.id("vote_probe"), 100, 2) {
            @Override public void beforeInitializeGame(ServerLevel level, SREGameWorldComponent state, List<ServerPlayer> players) {
                throw failure;
            }
        };
        try (var staying = new Participant(world, "vote_stay"); var leaving = new Participant(world, "vote_leave")) {
            var roster = List.of(staying.getUUID(), leaving.getUUID());
            beginVoteStart(world, "probe", "vote_probe");
            ForcedReadyJoinGate.snapshot(roster);
            GameUtils.setForcedReadyPlayers(roster);
            var players = world.getServer().getPlayerList();
            boolean early = cause.equals("insufficient");
            if (early) players.remove(leaving);
            GameUtils.trueStartGame(world, mode, 100);
            if (!early) {
                helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.STARTING, "No fade");
                if (cause.equals("stop")) GameUtils.stopGame(world);
                else {
                    if (cause.equals("leave")) players.remove(leaving);
                    if (cause.equals("late")) lateFailure = failure;
                    try {
                        GameUtils.initializeGame(world);
                        helper.assertTrue(cause.equals("leave"), "Missing exception");
                    } catch (RuntimeException actual) {
                        if (actual != failure || cause.equals("leave")) throw actual;
                    } finally {
                        lateFailure = null;
                    }
                }
            }
            advanceLoadClock(world);
            MapVoteLoadCoordinator.tickSecond(world.getServer());
            var confirmed = staying.count(MapVoteStartConfirmedPayload.class);
            var aborts = staying.count(MapVoteLaunchAbortPayload.class);
            var observed = cause + " SRE=" + game.getGameStatus() + " gate=" + gate.snapshot().phase()
                    + " loading=" + MapVoteLoadCoordinator.isLoading(world) + " roster=" + ForcedReadyJoinGate.view().size()
                    + " confirmed=" + confirmed + " aborts=" + aborts;
            helper.assertTrue(settlements == startingSettlements && staying.count(MapVoteLaunchTransitionPayload.class) == 0,
                    "Rollback published a result or released transition: " + observed);
            if (!early) helper.assertTrue(cancelledCleanups == startingCleanups + 1, "Missing abort cleanup: " + observed);
            if (players.getPlayer(leaving.getUUID()) == leaving) {
                helper.assertTrue(leaving.count(MapVoteStartConfirmedPayload.class) == 1
                        && leaving.count(MapVoteLaunchAbortPayload.class) == 1
                        && leaving.count(MapVoteLaunchTransitionPayload.class) == 0,
                        "Second waiting player did not receive exactly one confirmation and abort: " + observed);
            }
            helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.INACTIVE
                    && gate.snapshot().phase() == SingleMatchGate.Phase.LOBBY && !MapVoteLoadCoordinator.isLoading(world)
                    && ForcedReadyJoinGate.view().isEmpty() && confirmed == (early ? 0 : 1) && aborts == 1, observed);
        } finally {
            GameUtils.stopGame(world);
            MapVoteLoadCoordinator.reset(world);
            gate.release(ServerMatchContext.dimension(world));
        }
        helper.succeed();
    }
}
