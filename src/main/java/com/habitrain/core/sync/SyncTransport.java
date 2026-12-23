package com.habitrain.core.sync;

import com.habitrain.core.sync.SyncReplica.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;

/** Both ends must present the cluster certificate. The trust store contains no public roots. */
final class SyncTransport {
    private static final int MAGIC = 0x48535931; // HSY1
    private static final int LIST = 1, GET = 2, PUT = 3, PAGE = 512;
    private final SSLContext tls;

    SyncTransport(Path identity, String password) throws IOException, GeneralSecurityException {
        if (password == null || password.isBlank()) throw new GeneralSecurityException("Missing sync password");
        char[] pass = password.toCharArray();
        KeyStore keys = KeyStore.getInstance(identity.toFile(), pass);
        if (!keys.isKeyEntry("sync") || keys.size() != 1) throw new GeneralSecurityException("Expected one sync identity");
        ((java.security.cert.X509Certificate) keys.getCertificate("sync")).checkValidity();
        var km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        km.init(keys, pass);
        var tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(keys);
        tls = SSLContext.getInstance("TLSv1.3");
        tls.init(km.getKeyManagers(), tm.getTrustManagers(), null);
    }

    final class Listener implements AutoCloseable {
        private final SSLServerSocket socket;
        private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
        private final ExecutorService pool = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("sync-in-", 0).factory());
        private final SyncReplica store;
        private final boolean writable;
        private final Predicate<Key> allowed;

        Listener(InetSocketAddress address, SyncReplica store, boolean writable, Predicate<Key> allowed) throws IOException {
            this.store = store;
            this.writable = writable;
            this.allowed = allowed;
            socket = (SSLServerSocket) tls.getServerSocketFactory().createServerSocket();
            socket.setNeedClientAuth(true);
            socket.setEnabledProtocols(new String[]{"TLSv1.3"});
            try { socket.bind(address, 8); }
            catch (IOException failure) { socket.close(); throw failure; }
            for (int i = 0; i < 4; i++) pool.execute(this::accept);
        }
        int port() { return socket.getLocalPort(); }
        private void accept() {
            while (!socket.isClosed()) {
                try (var client = socket.accept()) {
                    connections.add(client);
                    try {
                        if (socket.isClosed()) return;
                        client.setSoTimeout(10_000);
                        client.setTcpNoDelay(true);
                        serve(new DataInputStream(new BufferedInputStream(client.getInputStream())),
                                new DataOutputStream(new BufferedOutputStream(client.getOutputStream())));
                    } finally { connections.remove(client); }
                } catch (IOException | IllegalArgumentException ignored) { /* close the failed session */ }
            }
        }
        private void serve(DataInputStream in, DataOutputStream out) throws IOException {
            if (in.readInt() != MAGIC) return;
            out.writeInt(MAGIC);
            out.writeBoolean(writable);
            out.flush();
            while (true) {
                switch (in.read()) {
                    case LIST -> {
                        var page = store.page(in.readBoolean() ? Key.read(in) : null, PAGE);
                        out.writeInt(page.size());
                        for (var row : page.entrySet()) {
                            row.getKey().write(out);
                            boolean visible = allowed.test(row.getKey());
                            out.writeBoolean(visible);
                            if (visible) row.getValue().write(out);
                        }
                    }
                    case GET -> {
                        Key key = Key.read(in);
                        boolean send = allowed.test(key) && store.version(key) != null;
                        out.writeBoolean(send);
                        if (send) store.get(key).write(out);
                    }
                    case PUT -> {
                        if (!writable) return;
                        Entry e = Entry.read(in);
                        if (!allowed.test(e.key())) return;
                        out.writeBoolean(store.put(e));
                    }
                    default -> { return; }
                }
                out.flush();
            }
        }
        public void close() throws IOException {
            socket.close();
            pool.shutdownNow();
            for (Socket s : connections) s.close();
        }
    }

    final class Client implements AutoCloseable {
        private final SSLSocket socket;
        private final DataInputStream in;
        private final DataOutputStream out;
        Client(InetSocketAddress target, boolean relay) throws IOException {
            socket = (SSLSocket) tls.getSocketFactory().createSocket();
            try {
                socket.setEnabledProtocols(new String[]{"TLSv1.3"});
                socket.connect(target, 3000);
                socket.setSoTimeout(6000);
                socket.setTcpNoDelay(true);
                out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
                in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
                out.writeInt(MAGIC);
                out.flush();
                if (in.readInt() != MAGIC || in.readBoolean() != relay) throw new IOException("Wrong sync endpoint");
            } catch (IOException e) { socket.close(); throw e; }
        }
        Map<Key, Version> list() throws IOException {
            var versions = new TreeMap<Key, Version>();
            Key after = null;
            for (int total = 0; total <= SyncReplica.MAX_KEYS; total += PAGE) {
                out.writeByte(LIST);
                out.writeBoolean(after != null);
                if (after != null) after.write(out);
                out.flush();
                int n = in.readInt();
                if (n < 0 || n > PAGE) throw new IOException("Bad page");
                for (int i = 0; i < n; i++) {
                    Key key = Key.read(in);
                    if (after != null && key.compareTo(after) <= 0) throw new IOException("Unordered page");
                    after = key;
                    if (in.readBoolean()) versions.put(key, Version.read(in));
                }
                if (n < PAGE) return versions;
            }
            throw new IOException("Too many records");
        }
        Entry get(Key key) throws IOException {
            out.writeByte(GET);
            key.write(out);
            out.flush();
            if (!in.readBoolean()) return null;
            Entry entry = Entry.read(in);
            if (!key.equals(entry.key())) throw new IOException("Wrong record");
            return entry;
        }
        boolean put(Entry e) throws IOException {
            out.writeByte(PUT);
            e.write(out);
            out.flush();
            return in.readBoolean();
        }
        public void close() throws IOException { socket.close(); }
    }
}
