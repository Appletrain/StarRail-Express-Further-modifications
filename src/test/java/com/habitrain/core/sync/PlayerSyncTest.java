package com.habitrain.core.sync;

import com.habitrain.core.sync.SyncReplica.*;
import com.habitrain.core.api.PlayerSyncApi;
import com.habitrain.core.sync.SyncSettings.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PlayerSyncTest {
    @TempDir Path dir;
    private final UUID player = UUID.randomUUID();
    private final Set<UUID> online = new HashSet<>();
    private final Options auto = new Options(Mode.AUTO, 10, true, true, true, true, true);
    private SyncTransport transport(String name) throws Exception {
        String pass = UUID.randomUUID().toString();
        Path certificate = dir.resolve(name + ".p12");
        var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "sync", "-keyalg", "EC", "-groupname", "secp256r1", "-storetype", "PKCS12",
                "-storepass:env", "TEST_PASSWORD", "-keystore", certificate.toString(), "-dname", "CN=" + name);
        command.environment().put("TEST_PASSWORD", pass);
        assertEquals(0, command.inheritIO().start().waitFor());
        return new SyncTransport(certificate, pass);
    }
    @Test void disabledUnconfiguredAndBadEndpoints() {
        assertFalse(SyncSettings.defaults().configured());
        assertFalse(new SyncSettings("a", "", "", "", auto).configured());
        assertFalse(new SyncSettings("a", "", "peer:8000", "", auto).configured());
        assertThrows(IllegalArgumentException.class, () -> SyncSettings.endpoint("user@server:123/path"));
        assertTrue(new SyncSettings("a", "", "peer:8000", "0.0.0.0:8000", auto).configured());
        assertTrue(new SyncSettings("a", "relay:8000", "", "", auto).configured());
    }
    @Test void rejectsReplayAndDamagedContentAcrossRestart() throws Exception {
        var key = new Key("stats", player);
        byte[] bytes = "{}".getBytes();
        Version a = new Version(25, "a", SyncReplica.digest(bytes));
        Version b = new Version(25, "b", a.hash());
        var store = new SyncReplica(dir);
        assertTrue(store.put(new Entry(key, b, bytes)));
        var recovered = new SyncReplica(dir);
        assertFalse(recovered.put(new Entry(key, a, bytes)));
        assertEquals(b, recovered.get(key).version());
        assertThrows(IllegalArgumentException.class, () -> new Entry(key, a, new byte[2]));
        assertThrows(IllegalArgumentException.class, () -> new Key("../other", player));
    }
    private Path stats(String node) throws IOException {
        return Files.createDirectories(dir.resolve(node).resolve("stats")).resolve(player + ".json");
    }
    private void change(String node, int value, long timestamp) throws IOException {
        Path file = stats(node);
        Files.writeString(file, "{\"stats\":{\"v\":" + value + "}}");
        Files.setLastModifiedTime(file, FileTime.fromMillis(timestamp));
    }
    private SyncEngine node(SyncTransport tls, String name, SyncReplica store, int relay, int peer) {
        Path world = dir.resolve(name);
        var settings = new SyncSettings(name, "127.0.0.1:" + relay, "127.0.0.1:" + peer, "127.0.0.1:9999", auto);
        return new SyncEngine(world, store, settings, tls, List.of(new JsonPlayerFiles("stats", world.resolve("stats"))),
                new SyncEngine.MainThread() {
                    public <T> T call(java.util.concurrent.Callable<T> task) throws Exception { return task.call(); }
                }, online::contains);
    }
    private static InetSocketAddress loopback(int port) { return new InetSocketAddress("127.0.0.1", port); }
    @Test void retainedResultsAreBoundToOneConfiguration() {
        var report = new SyncProgress(auto, PlayerSyncApi.Status.BUSY);
        assertTrue(report.snapshot().lastExchange().isEmpty());
        report.complete(new SyncEngine.Result("relay", 1, 2, 3, 4), 500);
        var previous = report.snapshot();
        report.transition(PlayerSyncApi.Status.BUSY);
        report.transition(PlayerSyncApi.Status.ERROR);
        assertEquals(PlayerSyncApi.Status.RELAY, previous.status());
        assertEquals(PlayerSyncApi.Status.ERROR, report.snapshot().status());
        assertEquals(new PlayerSyncApi.Exchange(PlayerSyncApi.Route.RELAY, 500, 1, 2, 3, 4),
                report.snapshot().lastExchange().orElseThrow());
        var disabled = new SyncProgress(SyncSettings.defaults().options(), PlayerSyncApi.Status.OFF);
        report.complete(new SyncEngine.Result("peer", 0, 5, 0, 0), 600);
        assertEquals(PlayerSyncApi.Mode.OFF, disabled.snapshot().mode());
        assertTrue(disabled.snapshot().lastExchange().isEmpty());
    }
    @Test void relayPeerFailoverReconnectAndLoginGuard() throws Exception {
        var tls = transport("cluster");
        var a = new SyncReplica(dir.resolve("a-cache"));
        var b = new SyncReplica(dir.resolve("b-cache"));
        var relay = new SyncReplica(dir.resolve("relay"));
        try (var pa = tls.new Listener(loopback(0), a, false, k -> true);
             var pb = tls.new Listener(loopback(0), b, false, k -> true)) {
            SyncEngine left, right;
            int port;
            try (var hub = tls.new Listener(loopback(0), relay, true, k -> true)) {
                port = hub.port();
                left = node(tls, "a", a, port, pb.port());
                right = node(tls, "b", b, port, pa.port());
                change("a", 12, 1000);
                assertEquals(1, left.run().uploaded());
                online.add(player);
                assertEquals(1, right.run().deferred());
                assertFalse(Files.exists(stats("b")));
                online.clear();
                assertEquals(1, right.run().applied());
                assertEquals(0, right.run().uploaded());
                assertEquals(Files.readString(stats("a")), Files.readString(stats("b")));
                var foreign = transport("other");
                assertThrows(IOException.class, () -> { try (var client = foreign.new Client(loopback(port), true)) { client.list(); } });
            }
            change("b", 3, 2000);
            var progress = new SyncProgress(auto, PlayerSyncApi.Status.BUSY);
            progress.complete(right.run(), 2000);
            assertEquals(PlayerSyncApi.Mode.AUTO, progress.snapshot().mode());
            assertEquals(PlayerSyncApi.Status.PEER, progress.snapshot().status());
            assertEquals(PlayerSyncApi.Route.PEER, progress.snapshot().lastExchange().orElseThrow().route());
            assertEquals(1, left.run().applied());
            assertEquals(Files.readString(stats("b")), Files.readString(stats("a")));
            try (var hub = tls.new Listener(loopback(port), new SyncReplica(dir.resolve("relay")), true, k -> true)) {
                assertEquals(1, left.run().uploaded());
                assertEquals(0, right.run().applied());
                assertEquals("relay", left.run().route());
                assertEquals(0, left.run().uploaded());
                Files.writeString(stats("a"), "bad input");
                assertEquals(1, left.run().errors());
                assertEquals("bad input", Files.readString(stats("a")));
            }
        }
    }
}
