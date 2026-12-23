package com.habitrain.core.sync;

import com.google.gson.*;
import com.habitrain.core.api.PlayerSyncApi;
import com.habitrain.core.api.PlayerSyncApi.Status;
import com.habitrain.core.api.PlayerSyncProvider;
import com.habitrain.core.network.PlayerSyncPackets.*;
import com.habitrain.core.network.PlayerSyncPackets;
import com.habitrain.core.persist.AtomicJsonFiles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class PlayerSyncService {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(PlayerSyncService.class);
    private static volatile PlayerSyncService active;
    private final MinecraftServer server;
    private final Path config, world;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("habitrain-player-sync").factory());
    private final BlockingQueue<FutureTask<?>> commits = new LinkedBlockingQueue<>();
    private volatile long revision = ThreadLocalRandom.current().nextLong();
    private SyncSettings settings = SyncSettings.defaults();
    private volatile SyncProgress progress = new SyncProgress(settings.options(), Status.OFF);
    private ScheduledFuture<?> job;
    private SyncTransport.Listener listener;
    private SyncEngine engine;
    private boolean invalid;

    private PlayerSyncService(MinecraftServer server) {
        this.server = server;
        world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        config = FabricLoader.getInstance().getConfigDir().resolve("habitrain_player_sync.json");
    }
    public static void start(MinecraftServer server) {
        if (!server.isDedicatedServer()) return;
        active = new PlayerSyncService(server);
        try {
            if (Files.exists(active.config)) {
                var saved = GSON.fromJson(Files.readString(active.config), SyncSettings.class);
                Objects.requireNonNull(saved.options());
                active.settings = saved;
                active.restart();
            }
        } catch (Exception failure) {
            active.invalid = true;
            active.progress.transition(Status.SETUP);
            LOG.error("Invalid habitrain_player_sync.json, sync disabled", failure);
        }
    }
    public static Optional<PlayerSyncApi.Snapshot> snapshot(MinecraftServer server) {
        var service = active;
        if (service == null || service.server != server) return Optional.empty();
        return Optional.of(service.progress.snapshot());
    }
    public static void tick(MinecraftServer server) {
        if (active == null || active.server != server || active.commits.isEmpty()) return;
        long start = System.nanoTime();
        for (int i = 0; i < 8 && System.nanoTime() - start < 2_000_000; i++) {
            FutureTask<?> task = active.commits.poll();
            if (task == null) break;
            task.run();
        }
    }
    public static void stop(MinecraftServer server) {
        var service = active;
        if (service == null || server != service.server) return;
        active = null;
        service.cancel();
        service.worker.shutdownNow();
        try { if (!service.worker.awaitTermination(3, TimeUnit.SECONDS)) LOG.warn("Player sync still closing"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    public static Result handle(MinecraftServer server, Request request, boolean allowed) {
        var s = active;
        if (!allowed || s == null || server != s.server) return new Result(request.request(), 0,
                SyncSettings.defaults().options(), PlayerSyncPackets.Status.DENIED, 0, 0, 0, 0);
        PlayerSyncPackets.Status response = null;
        if (request.action() != Action.READ) {
            if (s.invalid) response = PlayerSyncPackets.Status.SETUP;
            else if (s.revision != request.revision()) response = PlayerSyncPackets.Status.CONFLICT;
            else if (request.action() == Action.RUN) {
                var status = s.progress.snapshot().status();
                if (status != Status.BUSY && status != Status.OFF) s.schedule();
            } else {
                var updated = s.settings.with(request.options());
                try {
                    if (updated.options().mode() != SyncSettings.Mode.OFF && !updated.configured()) response = PlayerSyncPackets.Status.SETUP;
                    else if (Files.exists(s.config) && !s.settings.equals(GSON.fromJson(Files.readString(s.config), SyncSettings.class)))
                        response = PlayerSyncPackets.Status.SETUP;
                    else if (!AtomicJsonFiles.writeJson(s.config, updated, GSON, true, true)) response = PlayerSyncPackets.Status.FAILED;
                    else { s.settings = updated; s.restart(); }
                } catch (IOException | RuntimeException failure) { response = PlayerSyncPackets.Status.SETUP; }
            }
        }
        var view = s.progress.snapshot();
        var last = view.lastExchange().orElse(null);
        if (response == null) response = PlayerSyncPackets.Status.valueOf(view.status().name());
        return new Result(request.request(), s.revision, s.settings.options(), response,
                last == null ? 0 : last.uploaded(), last == null ? 0 : last.applied(),
                last == null ? 0 : last.deferred(), last == null ? 0 : last.errors());
    }
    private void cancel() {
        revision++;
        if (job != null) job.cancel(true);
        synchronized (this) {
            if (listener != null) try { listener.close(); } catch (IOException e) { LOG.warn("Closing sync port", e); }
            listener = null;
            engine = null;
        }
        commits.clear();
    }
    private void restart() {
        cancel();
        progress = new SyncProgress(settings.options(), settings.options().mode() == SyncSettings.Mode.OFF ? Status.OFF : Status.SETUP);
        schedule();
    }
    private void schedule() {
        if (job != null) job.cancel(false);
        if (!settings.configured()) return;
        long generation = revision;
        SyncSettings current = settings;
        SyncProgress report = progress;
        report.transition(Status.BUSY);
        job = worker.scheduleWithFixedDelay(() -> {
            if (generation != revision) return;
            report.transition(Status.BUSY);
            try {
                SyncEngine e = engine;
                if (e == null) e = open(current, generation);
                var result = e.run();
                if (generation != revision) return;
                report.complete(result, System.currentTimeMillis());
            } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            catch (Exception failure) {
                if (generation != revision) return;
                report.transition(engine == null ? Status.SETUP : Status.ERROR);
                LOG.warn("Player sync failed, retrying in {}s", current.options().seconds(), failure);
            }
        }, 0, current.options().seconds(), TimeUnit.SECONDS);
    }
    private SyncEngine open(SyncSettings current, long generation) throws Exception {
        Path dir = config.getParent();
        var tls = new SyncTransport(dir.resolve("habitrain_sync.p12"), System.getenv("HABI_SYNC_PASSWORD"));
        var store = new SyncReplica(world.resolve("habitrain_sync"));
        List<PlayerSyncProvider> sources = new ArrayList<>();
        sources.add(new JsonPlayerFiles("stats", world.resolve("stats")));
        sources.add(new JsonPlayerFiles("advancements", world.resolve("advancements")));
        sources.add(new JsonPlayerFiles("sre", dir.resolve("play_stats")));
        sources.addAll(FabricLoader.getInstance().getEntrypoints(PlayerSyncProvider.ENTRYPOINT, PlayerSyncProvider.class));
        var next = new SyncEngine(world, store, current, tls, sources, new SyncEngine.MainThread() {
            public <T> T call(Callable<T> task) throws Exception {
                if (revision != generation) throw new InterruptedException();
                var f = new FutureTask<T>(() -> {
                    if (revision != generation) throw new InterruptedException();
                    return task.call();
                });
                commits.add(f);
                return f.get();
            }
        }, uuid -> server.getPlayerList().getPlayer(uuid) != null);
        SyncTransport.Listener incoming = null;
        if (current.peerEnabled()) {
            try { incoming = tls.new Listener(SyncSettings.address(current.listen()), store, false, next::visible); }
            catch (IOException e) {
                if (!current.relayEnabled()) throw e;
                LOG.warn("Sync peer listener unavailable", e);
            }
        }
        synchronized (this) {
            if (generation != revision) {
                if (incoming != null) incoming.close();
                throw new InterruptedException();
            }
            listener = incoming;
            engine = next;
        }
        return next;
    }
}
