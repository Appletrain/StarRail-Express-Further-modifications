package com.habitrain.core.sync;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentSkipListMap;

/** The relay and the embedded peer expose only this replica, never the world directory. */
final class SyncReplica {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_KEYS = 250_000;
    record Key(String group, UUID id) implements Comparable<Key> {
        Key {
            if (!group.matches("[a-z][a-z0-9_]{0,39}")) throw new IllegalArgumentException("Bad data group");
            Objects.requireNonNull(id);
        }
        public int compareTo(Key other) {
            int c = group.compareTo(other.group);
            return c == 0 ? id.compareTo(other.id) : c;
        }
        void write(DataOutput out) throws IOException {
            out.writeUTF(group);
            out.writeLong(id.getMostSignificantBits());
            out.writeLong(id.getLeastSignificantBits());
        }
        static Key read(DataInput in) throws IOException {
            return new Key(in.readUTF(), new UUID(in.readLong(), in.readLong()));
        }
    }
    record Version(long time, String node, String hash) implements Comparable<Version> {
        Version {
            if (time <= 0 || time > System.currentTimeMillis() + 300_000 || !node.matches("[a-zA-Z0-9_-]{1,32}")
                    || !hash.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Bad version or clock skew");
        }
        public int compareTo(Version other) {
            if (other == null) return 1;
            int c = Long.compare(time, other.time);
            if (c == 0) c = node.compareTo(other.node);
            return c == 0 ? hash.compareTo(other.hash) : c;
        }
        void write(DataOutput out) throws IOException {
            out.writeLong(time);
            out.writeUTF(node);
            out.writeUTF(hash);
        }
        static Version read(DataInput in) throws IOException {
            return new Version(in.readLong(), in.readUTF(), in.readUTF());
        }
    }
    record Entry(Key key, Version version, byte[] bytes) {
        Entry {
            if (bytes.length == 0 || bytes.length > MAX_BYTES || !digest(bytes).equals(version.hash))
                throw new IllegalArgumentException("Invalid record");
        }
        void write(DataOutputStream out) throws IOException {
            key.write(out);
            version.write(out);
            out.writeInt(bytes.length);
            out.write(bytes);
        }
        static Entry read(DataInputStream in) throws IOException {
            Key key = Key.read(in);
            Version version = Version.read(in);
            int n = in.readInt();
            if (n <= 0 || n > MAX_BYTES) throw new IOException("Invalid size");
            byte[] data = in.readNBytes(n);
            if (data.length != n) throw new IOException("Invalid record length");
            return new Entry(key, version, data);
        }
    }
    static String digest(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private final Path dir;
    private final NavigableMap<Key, Version> index = new ConcurrentSkipListMap<>();

    SyncReplica(Path dir) throws IOException {
        this.dir = Files.createDirectories(dir);
        try (var paths = Files.newDirectoryStream(dir, "*.rec")) {
            for (Path p : paths) {
                try (var in = new DataInputStream(Files.newInputStream(p, LinkOption.NOFOLLOW_LINKS))) {
                    Key key = Key.read(in);
                    if (!path(key).equals(p) || index.size() >= MAX_KEYS) throw new IOException("Invalid replica index");
                    index.put(key, Version.read(in));
                }
            }
        }
    }
    private Path path(Key key) { return dir.resolve(key.group + "-" + key.id + ".rec"); }
    Version version(Key key) { return index.get(key); }
    Set<Key> keys() { return Collections.unmodifiableSet(index.navigableKeySet()); }
    Map<Key, Version> page(Key after, int count) {
        var result = new LinkedHashMap<Key, Version>();
        var tail = after == null ? index : index.tailMap(after, false);
        for (var e : tail.entrySet()) {
            result.put(e.getKey(), e.getValue());
            if (result.size() == count) break;
        }
        return result;
    }
    synchronized Entry get(Key key) throws IOException {
        try (var in = new DataInputStream(Files.newInputStream(path(key), LinkOption.NOFOLLOW_LINKS))) {
            Entry e = Entry.read(in);
            if (!key.equals(e.key)) throw new IOException("Wrong record");
            return e;
        }
    }
    synchronized boolean put(Entry e) throws IOException {
        if (e.version.compareTo(index.get(e.key)) <= 0) return false;
        if (!index.containsKey(e.key) && index.size() >= MAX_KEYS) throw new IOException("Replica full");
        Path tmp = Files.createTempFile(dir, "sync-", ".tmp");
        try {
            try (var file = new FileOutputStream(tmp.toFile()); var out = new DataOutputStream(file)) {
                e.write(out);
                file.getFD().sync();
            }
            Files.move(tmp, path(e.key), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            index.put(e.key, e.version);
            return true;
        } finally { Files.deleteIfExists(tmp); }
    }
}
