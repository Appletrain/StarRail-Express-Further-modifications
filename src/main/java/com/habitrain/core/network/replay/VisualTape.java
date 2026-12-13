package com.habitrain.core.network.replay;

import java.io.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

public final class VisualTape {
    public static final UUID WORLD = new UUID(0, 0);
    public static final int PAGE = 64 * 1024, MAX_EVENT = 24 * 1024, MAX_STREAM = 16 << 20, MAX_ROUND = 64 << 20;
    public static final int CLOCK = 1, BLOCK = 2, TILE = 3, CAMERA = 4, HUD = 5, PARTICLES = 6, STATE = 7, END_VIEW = 8, HUD_DIFF = 9, LEVEL_EVENT = 10, BODY = 11, ITEMS = 12;
    private static final int MAGIC = 0x48565431;
    public static final int OUTLINES = 13;
    public static final int SERVER_CAMERA = 14;
    public static final int CORPSE = 15;
    public static final int ENTITY_POSE = 16, ENTITY_APPEARANCE = 17;
    public static final int MAX_KIND = ENTITY_APPEARANCE;
    private VisualTape() {}

    public interface Writer { void write(DataOutputStream out) throws IOException; }
    public static byte[] bytes(Writer writer) {
        var bytes = new ByteArrayOutputStream();
        try { writer.write(new DataOutputStream(bytes)); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
        return bytes.toByteArray();
    }

    /** Per-category and per-kind byte & event breakdown for a visual tape. */
    public record Metrics(
            long totalBytes,
            int totalEvents,
            long worldStreamBytes,
            long playerStreamBytes,
            long cameraBytes,
            long hudBytes,
            long outlinesBytes,
            long particleBytes,
            long worldEventBytes,
            long playerStateBytes,
            long hudDiffSavedBytes,
            int streamCount,
            int closedStreamCount,
            boolean limited,
            boolean roundFull,
            long[] bytesByKindSnapshot,
            int[] countByKindSnapshot
    ) {
        public long bytesForKind(int kind) {
            return kind >= 0 && kind < bytesByKindSnapshot.length ? bytesByKindSnapshot[kind] : 0L;
        }

        public int countForKind(int kind) {
            return kind >= 0 && kind < countByKindSnapshot.length ? countByKindSnapshot[kind] : 0;
        }
    }

    /** Segmented byte sink eliminating doubling reallocations and wasted tail capacity on multi-MiB streams. */
    private static final class ChunkedByteSink {
        private static final int INITIAL_CHUNK_BYTES = 1024;
        private static final int CHUNK_BYTES = 16 * 1024;
        private final List<byte[]> chunks = new ArrayList<>();
        private byte[] tail;
        private int tailUsed;
        private int totalSize;

        int size() { return totalSize; }

        void write(byte[] src, int off, int len) {
            int remaining = len;
            int srcPos = off;
            while (remaining > 0) {
                if (tail == null || tailUsed == tail.length) {
                    int cap = chunks.isEmpty() ? INITIAL_CHUNK_BYTES : CHUNK_BYTES;
                    tail = new byte[cap];
                    chunks.add(tail);
                    tailUsed = 0;
                }
                int take = Math.min(remaining, tail.length - tailUsed);
                System.arraycopy(src, srcPos, tail, tailUsed, take);
                tailUsed += take;
                srcPos += take;
                remaining -= take;
            }
            totalSize += len;
        }

        void writeTo(OutputStream out) throws IOException {
            int count = chunks.size();
            for (int i = 0; i < count; i++) {
                byte[] chunk = chunks.get(i);
                int n = (i == count - 1) ? tailUsed : chunk.length;
                if (n > 0) out.write(chunk, 0, n);
            }
        }
    }

    public static final class Builder {
        private static final int LIMIT_EVENTS = 400_000;
        private static final int END_VIEW_BYTES = 7;
        private static final int END_VIEW_RESERVE_ROUND = 128 * END_VIEW_BYTES;
        private static final byte[] EMPTY_PAYLOAD = new byte[0];
        private final Map<UUID, ChunkedByteSink> streams = new HashMap<>();
        private int size;
        private int totalEvents;
        private final Map<UUID, Integer> counts = new HashMap<>();
        private final Map<UUID, Integer> lastTicks = new HashMap<>();
        private final Map<UUID, byte[]> lastHud = new HashMap<>();
        private final Map<UUID, Integer> hudKey = new HashMap<>();
        private final Set<UUID> full = new HashSet<>();
        private final byte[] headerScratch = new byte[END_VIEW_BYTES];
        private final long[] bytesByKind = new long[MAX_KIND + 1];
        private final int[] countByKind = new int[MAX_KIND + 1];
        private long worldStreamBytes;
        private long playerStreamBytes;
        private long hudDiffSavedBytes;
        private boolean limited;
        private boolean roundFull;
        public int size() { return size; }
        public boolean limited() { return limited; }
        public void markLimited() { limited=true; }
        public boolean isRoundFull() { return roundFull || size >= MAX_ROUND - END_VIEW_RESERVE_ROUND; }
        public boolean isStreamFull(UUID subject) { return subject != null && full.contains(subject); }
        public boolean writable(UUID subject) { return subject != null && !roundFull && !full.contains(subject) && size < MAX_ROUND - END_VIEW_RESERVE_ROUND; }
        public Metrics metrics() {
            long camera = bytesByKind[CAMERA] + bytesByKind[SERVER_CAMERA];
            long hud = bytesByKind[HUD] + bytesByKind[HUD_DIFF];
            long outlines = bytesByKind[OUTLINES];
            long particles = bytesByKind[PARTICLES];
            long worldEvents = bytesByKind[CLOCK] + bytesByKind[BLOCK] + bytesByKind[TILE]
                    + bytesByKind[STATE] + bytesByKind[LEVEL_EVENT] + bytesByKind[CORPSE]
                    + bytesByKind[ENTITY_POSE] + bytesByKind[ENTITY_APPEARANCE];
            long playerState = bytesByKind[BODY] + bytesByKind[ITEMS] + bytesByKind[END_VIEW];
            return new Metrics(
                    size,
                    totalEvents,
                    worldStreamBytes,
                    playerStreamBytes,
                    camera,
                    hud,
                    outlines,
                    particles,
                    worldEvents,
                    playerState,
                    hudDiffSavedBytes,
                    streams.size(),
                    full.size(),
                    limited,
                    isRoundFull(),
                    bytesByKind.clone(),
                    countByKind.clone()
            );
        }
        public void closeLimited(UUID subject, int tick) {
            limited = true;
            if (subject == null || full.contains(subject)) return;
            full.add(subject);
            if (WORLD.equals(subject)) return;
            var stream = streams.get(subject);
            if (stream == null || stream.size() == 0) return;
            if (counts.getOrDefault(subject, 0) >= LIMIT_EVENTS
                    || stream.size() + END_VIEW_BYTES > MAX_STREAM
                    || size + END_VIEW_BYTES > MAX_ROUND) return;
            int safeTick = Math.max(Math.max(0, tick), lastTicks.getOrDefault(subject, 0));
            lastHud.remove(subject);
            writeRecord(subject, stream, safeTick, END_VIEW, EMPTY_PAYLOAD);
        }
        public void append(UUID subject, int tick, int kind, byte[] payload) {
            if (full.contains(subject)) return;
            if (kind == HUD && lastHud.containsKey(subject) && tick-hudKey.getOrDefault(subject,0) < 100) {
                byte[] diff = differenceIfSmaller(lastHud.get(subject), payload);
                if (diff != null) {
                    int sizeBefore = size;
                    append(subject, tick, HUD_DIFF, diff);
                    if (size > sizeBefore) {
                        hudDiffSavedBytes += Math.max(0, payload.length - diff.length);
                    }
                    lastHud.put(subject, payload);
                    return;
                }
            }
            if (kind == END_VIEW) lastHud.remove(subject);
            int length = END_VIEW_BYTES + payload.length;
            if (tick < 0 || payload.length > MAX_EVENT || (!streams.containsKey(subject) && streams.size() >= 129)) { limited = true; return; }
            boolean reserveEndView = !WORLD.equals(subject) && kind != END_VIEW;
            int roundLimit = kind == END_VIEW ? MAX_ROUND : MAX_ROUND - END_VIEW_RESERVE_ROUND;
            int eventLimit = reserveEndView ? LIMIT_EVENTS - 1 : LIMIT_EVENTS;
            if (size + length > roundLimit) {
                if (kind != END_VIEW) {
                    roundFull = true;
                }
                closeLimited(subject, tick);
                return;
            }
            if (counts.getOrDefault(subject, 0) >= eventLimit) {
                closeLimited(subject, tick);
                return;
            }
            var stream = streams.computeIfAbsent(subject, ignored -> new ChunkedByteSink());
            int streamLimit = reserveEndView ? MAX_STREAM - END_VIEW_BYTES : MAX_STREAM;
            if (stream.size() + length > streamLimit) {
                closeLimited(subject, tick);
                return;
            }
            int safeTick = Math.max(tick, lastTicks.getOrDefault(subject, 0));
            writeRecord(subject, stream, safeTick, kind, payload);
            if (kind == HUD) { lastHud.put(subject, payload); hudKey.put(subject, safeTick); }
        }
        private void writeRecord(UUID subject, ChunkedByteSink stream, int tick, int kind, byte[] payload) {
            int len = payload.length;
            headerScratch[0] = (byte) (tick >>> 24);
            headerScratch[1] = (byte) (tick >>> 16);
            headerScratch[2] = (byte) (tick >>> 8);
            headerScratch[3] = (byte) tick;
            headerScratch[4] = (byte) kind;
            headerScratch[5] = (byte) (len >>> 8);
            headerScratch[6] = (byte) len;
            stream.write(headerScratch, 0, END_VIEW_BYTES);
            if (len > 0) {
                stream.write(payload, 0, len);
            }
            int recordBytes = END_VIEW_BYTES + len;
            size += recordBytes;
            totalEvents++;
            if (kind >= 0 && kind <= MAX_KIND) {
                bytesByKind[kind] += recordBytes;
                countByKind[kind]++;
            }
            if (WORLD.equals(subject)) worldStreamBytes += recordBytes;
            else playerStreamBytes += recordBytes;
            counts.merge(subject, 1, Integer::sum);
            lastTicks.put(subject, tick);
        }
        public Map<UUID, byte[]> compress() throws IOException {
            return compress(streams.keySet());
        }
        public Map<UUID, byte[]> compress(Set<UUID> participants) throws IOException {
            Map<UUID, byte[]> result = new LinkedHashMap<>();
            for (var entry : streams.entrySet()) {
                if (!WORLD.equals(entry.getKey()) && !participants.contains(entry.getKey())) continue;
                var packed = new ByteArrayOutputStream(Math.max(256, entry.getValue().size() / 4));
                try (var out = new DataOutputStream(new DeflaterOutputStream(packed))) {
                    out.writeInt(MAGIC); entry.getValue().writeTo(out);
                }
                result.put(entry.getKey(), packed.toByteArray());
            }
            return result;
        }
    }

    /** Encodes a sparse HUD diff only when strictly smaller than {@code next.length}; aborts early otherwise. */
    static byte[] differenceIfSmaller(byte[] old, byte[] next) {
        if (next.length <= 2) return null;
        if (Arrays.equals(old, next)) {
            return new byte[]{(byte) (next.length >>> 8), (byte) next.length};
        }
        int estimated = 2;
        for (int index = 0; index < next.length;) {
            if (index < old.length && next[index] == old[index]) { index++; continue; }
            int start = index++;
            while (index < next.length && (index >= old.length || old[index] != next[index])) index++;
            estimated += 4 + (index - start);
            if (estimated >= next.length) return null;
        }
        byte[] out = new byte[estimated];
        out[0] = (byte) (next.length >>> 8);
        out[1] = (byte) next.length;
        int pos = 2;
        for (int index = 0; index < next.length;) {
            if (index < old.length && next[index] == old[index]) { index++; continue; }
            int start = index++;
            while (index < next.length && (index >= old.length || old[index] != next[index])) index++;
            int runLen = index - start;
            out[pos++] = (byte) (start >>> 8);
            out[pos++] = (byte) start;
            out[pos++] = (byte) (runLen >>> 8);
            out[pos++] = (byte) runLen;
            System.arraycopy(next, start, out, pos, runLen);
            pos += runLen;
        }
        return out;
    }

    static byte[] difference(byte[] old, byte[] next) {
        byte[] smaller = differenceIfSmaller(old, next);
        if (smaller != null) return smaller;
        return bytes(out -> {
            out.writeShort(next.length);
            for (int index = 0; index < next.length;) {
                if (index < old.length && next[index] == old[index]) { index++; continue; }
                int start = index++;
                while (index < next.length && (index >= old.length || old[index] != next[index])) index++;
                out.writeShort(start); out.writeShort(index-start); out.write(next,start,index-start);
            }
        });
    }
    public static byte[] applyDifference(byte[] old, DataInputStream in) throws IOException {
        int size = in.readUnsignedShort(); if (size > MAX_EVENT) throw new IOException("Oversized HUD change");
        var result = Arrays.copyOf(old,size); int previous = 0;
        while (in.available() > 0) {
            int start = in.readUnsignedShort(), length = in.readUnsignedShort();
            if (start < previous || length == 0 || start + length > size) throw new IOException("Invalid HUD change");
            in.readFully(result,start,length); previous = start+length;
        }
        return result;
    }

    public record Event(int tick, int kind, byte[] data) {
        public DataInputStream input() { return new DataInputStream(new ByteArrayInputStream(data)); }
    }
    public static List<Event> decode(byte[] packed) throws IOException {
        if (packed.length == 0) return List.of();
        if (packed.length > MAX_STREAM + PAGE) throw new IOException("Oversized visual stream");
        try (var in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(packed))))) {
            if (in.readInt() != MAGIC) throw new IOException("Unsupported visual stream");
            var result = new ArrayList<Event>();
            int used = 0, last = 0, high;
            while ((high = in.read()) != -1) {
                int tick = high << 24 | in.readUnsignedByte() << 16 | in.readUnsignedShort();
                int kind = in.readUnsignedByte(), length = in.readUnsignedShort();
                used += 7 + length;
                if (tick < last || tick > 1728000 || length > MAX_EVENT || used > MAX_STREAM || result.size() >= 400000) throw new IOException("Invalid visual event");
                byte[] data = new byte[length]; in.readFully(data);
                result.add(new Event(tick, kind, data)); last = tick;
            }
            return List.copyOf(result);
        }
    }
}
