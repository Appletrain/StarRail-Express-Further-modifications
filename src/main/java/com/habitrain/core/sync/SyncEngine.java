package com.habitrain.core.sync;

import com.habitrain.core.api.PlayerSyncProvider;
import com.habitrain.core.api.PlayerSyncProvider.Snapshot;
import com.habitrain.core.sync.SyncReplica.*;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;

/** One worker per world. The listener can only read committed snapshots. */
final class SyncEngine {
    interface MainThread {
        <T> T call(java.util.concurrent.Callable<T> task) throws Exception;
    }
    record Result(String route, int uploaded, int applied, int deferred, int errors) {}
    private final Path world;
    private final SyncReplica local;
    private final Map<String, PlayerSyncProvider> providers = new LinkedHashMap<>();
    private final MainThread main;
    private final Predicate<UUID> online;
    private final Map<Key, Long> stamps = new HashMap<>();
    private final Set<Key> available = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private int uploaded, applied, deferred, errors;
    private final SyncSettings settings;
    private final SyncTransport tls;

    SyncEngine(Path world, SyncReplica local, SyncSettings settings, SyncTransport tls,
               Collection<PlayerSyncProvider> sources, MainThread main, Predicate<UUID> online) {
        this.world = world;
        this.local = local;
        this.settings = settings;
        this.tls = tls;
        this.main = main;
        this.online = online;
        for (var source : sources) {
            if (settings.options().enabled(source.id()) && providers.putIfAbsent(source.id(), source) != null)
                throw new IllegalArgumentException("Duplicate sync source " + source.id());
        }
    }
    boolean visible(Key key) { return available.contains(key); }
    Result run() throws Exception {
        uploaded = applied = deferred = errors = 0;
        var blocked = new HashSet<Key>();
        var failed = new HashSet<String>();
        for (var source : providers.values()) {
            Map<UUID, Long> found;
            try { found = source.discover(world); }
            catch (Exception e) {
                failed.add(source.id());
                available.removeIf(k -> k.group().equals(source.id()));
                error(source.id(), e);
                continue;
            }
            for (Key key : local.keys()) {
                if (!key.group().equals(source.id()) || found.containsKey(key.id())) continue;
                try {
                    Snapshot reset = source.reset(world, key.id());
                    if (reset == null) available.remove(key);
                    else publish(key, reset);
                } catch (Exception e) { blocked.add(key); available.remove(key); error(key, e); }
            }
            for (var item : found.entrySet()) {
                if (Thread.interrupted()) throw new InterruptedException();
                Key key = new Key(source.id(), item.getKey());
                if (available.contains(key) && Objects.equals(stamps.get(key), item.getValue())) continue;
                try {
                    Snapshot snap = main.call(() -> ready(source, key) ? source.read(world, key.id()) : null);
                    if (snap == null) { deferred++; blocked.add(key); available.remove(key); continue; }
                    publish(key, snap);
                } catch (InterruptedException e) { throw e; }
                catch (Exception e) { blocked.add(key); available.remove(key); error(key, e); }
            }
        }
        if (settings.relayEnabled()) {
            try { return exchange(true, blocked, failed); }
            catch (IOException e) {
                if (!settings.peerEnabled()) throw e;
                LoggerFactory.getLogger(SyncEngine.class).warn("Sync relay unavailable ({}), trying peer", e.toString());
            }
        }
        return exchange(false, blocked, failed);
    }
    private void publish(Key key, Snapshot snap) throws IOException {
        byte[] bytes = snap.json().getBytes(StandardCharsets.UTF_8);
        Version base = local.version(key);
        String hash = SyncReplica.digest(bytes);
        if (base == null || !base.hash().equals(hash)) {
            long time = Math.max(snap.modified(), base == null ? 1 : base.time() + 1);
            local.put(new Entry(key, new Version(time, settings.node(), hash), bytes));
        }
        stamps.put(key, snap.modified());
        available.add(key);
    }
    private Result exchange(boolean relay, Set<Key> blocked, Set<String> failed) throws Exception {
        String address = relay ? settings.relay() : settings.peer();
        try (var client = tls.new Client(SyncSettings.address(address), relay)) {
            var remote = client.list();
            for (var row : remote.entrySet()) {
                if (Thread.interrupted()) throw new InterruptedException();
                Key key = row.getKey();
                PlayerSyncProvider source = providers.get(key.group());
                Version before = local.version(key);
                if (source == null || blocked.contains(key) || failed.contains(key.group())) continue;
                int order = row.getValue().compareTo(before);
                if (order == 0 || (order < 0 && (!source.partial() || !relay || !available.contains(key)))) continue;
                if (before != null && before.hash().equals(row.getValue().hash())) {
                    if (order > 0) local.put(new Entry(key, row.getValue(), local.get(key).bytes()));
                    continue;
                }
                Entry incoming = client.get(key);
                if (incoming == null) continue;
                try {
                    String received = new String(incoming.bytes(), StandardCharsets.UTF_8);
                    String written = main.call(() -> {
                        if (!ready(source, key)) return null;
                        Snapshot current = source.read(world, key.id());
                        if (current == null && before != null) current = source.reset(world, key.id());
                        String data = received;
                        if (current != null) {
                            String hash = SyncReplica.digest(current.json().getBytes(StandardCharsets.UTF_8));
                            if (incoming.version().hash().equals(hash)) return received;
                            if (before == null || !before.hash().equals(hash)) return null;
                            data = incoming.version().compareTo(before) > 0 ? source.reconcile(received, current.json())
                                    : source.reconcile(current.json(), received);
                            if (data.equals(current.json())) return data;
                        } else if (before != null && !source.history()) return null;
                        if (data.getBytes(StandardCharsets.UTF_8).length > SyncReplica.MAX_BYTES) throw new IOException("Oversize merge");
                        source.write(world, key.id(), data);
                        return data;
                    });
                    stamps.remove(key);
                    if (written != null && before != null && before.hash().equals(SyncReplica.digest(written.getBytes(StandardCharsets.UTF_8)))) {
                        continue;
                    }
                    if (written != null) {
                        if (written.equals(received)) local.put(incoming);
                        else publish(key, new Snapshot(Math.max(incoming.version().time(), before.time()) + 1, written));
                        available.add(key);
                        applied++;
                    } else { deferred++; blocked.add(key); }
                } catch (InterruptedException e) { throw e; }
                catch (Exception e) { blocked.add(key); error(key, e); }
            }
            if (relay) {
                for (Key key : available) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    if (!blocked.contains(key) && local.version(key).compareTo(remote.get(key)) > 0 && client.put(local.get(key))) uploaded++;
                }
            }
        }
        return new Result(relay ? "relay" : "peer", uploaded, applied, deferred, errors);
    }
    private boolean ready(PlayerSyncProvider source, Key key) {
        return (source.history() || !online.test(key.id())) && source.ready(key.id());
    }
    private void error(Object key, Exception e) {
        if (++errors <= 5) LoggerFactory.getLogger(SyncEngine.class).warn("Deferred sync of {}", key, e);
    }
}
