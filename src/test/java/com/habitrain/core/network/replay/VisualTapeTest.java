package com.habitrain.core.network.replay;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.util.*;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import static org.junit.jupiter.api.Assertions.*;

class VisualTapeTest {
    @Test void compactCameraTailsExpandToOriginalHvt1AcrossChunksAndRepeatedExports() throws IOException {
        var player = UUID.randomUUID();
        var tape = new VisualTape.Builder();
        var legacy = new ByteArrayOutputStream();
        var out = new DataOutputStream(legacy);
        out.writeInt(0x48565431);
        var random = new Random(40);
        byte[] tail = new byte[32];
        for (int tick = 0; tick < 2000; tick++) {
            if (tick % 11 == 0) random.nextBytes(tail);
            int length = switch (tick % 200) {
                case 0 -> 38;
                case 1 -> 39;
                case 2 -> VisualTape.MAX_EVENT;
                case 3 -> 0;
                default -> 64;
            };
            int kind = switch (length) {
                case VisualTape.MAX_EVENT -> VisualTape.PARTICLES;
                case 0 -> VisualTape.END_VIEW;
                default -> VisualTape.CAMERA;
            };
            byte[] data = new byte[length];
            random.nextBytes(data);
            if (length == 64) System.arraycopy(tail, 0, data, 32, tail.length);
            out.writeInt(tick);
            out.writeByte(kind);
            out.writeShort(length);
            out.write(data);
            tape.append(player, tick, kind, data);
            Arrays.fill(data, (byte) 0); // No retained alias to a caller's reused packet.
        }
        assertEquals(legacy.size() - Integer.BYTES, tape.size());
        byte[] packed = tape.compress().get(player);
        assertArrayEquals(packed, tape.compress(Set.of(player)).get(player));
        try (var in = new InflaterInputStream(new ByteArrayInputStream(packed))) {
            assertArrayEquals(legacy.toByteArray(), in.readAllBytes());
        }
        var previous = new ByteArrayOutputStream();
        try (var zip = new DeflaterOutputStream(previous)) {
            legacy.writeTo(zip);
        }
        assertEquals(2000, VisualTape.decode(previous.toByteArray()).size());
    }

    @Test void compactCamerasStillConsumeFullLogicalStreamQuota() {
        var player = UUID.randomUUID();
        var tape = new VisualTape.Builder();
        byte[] camera = new byte[64];
        int expected = (VisualTape.MAX_STREAM - 7) / (7 + camera.length);
        for (int tick = 0; tick <= expected; tick++) {
            camera[0] = (byte) tick;
            tape.append(player, tick, VisualTape.CAMERA, camera);
        }
        assertTrue(tape.isStreamFull(player));
        assertEquals(expected, tape.metrics().countForKind(VisualTape.CAMERA));
        assertEquals(1, tape.metrics().countForKind(VisualTape.END_VIEW));
        assertEquals(expected * 71 + 7, tape.size());
    }

    @Test void viewpointIncludesBothHandsWithinWireLimit() throws IOException {
        var camera=new VisualFrames.Camera(0,64,2,90,18,72,false,false,3,new VisualFrames.Hands(1,.8f,.1f,.2f,.3f,.6f,true));
        assertEquals(64,camera.encode().length); assertEquals(camera,VisualFrames.Camera.read(new DataInputStream(new ByteArrayInputStream(camera.encode()))));
    }
    @Test void publicVisualArchiveOnlyContainsSettledParticipantsAndWorld() throws IOException {
        var tape=new VisualTape.Builder(); var player=UUID.randomUUID(); var other=UUID.randomUUID();
        tape.append(VisualTape.WORLD,0,VisualTape.CLOCK,new byte[0]); tape.append(player,0,VisualTape.CAMERA,new byte[0]); tape.append(other,0,VisualTape.CAMERA,new byte[0]);
        assertEquals(Set.of(VisualTape.WORLD,player),tape.compress(Set.of(player)).keySet());
    }
    @Test void persistsObserverVisibleCorpseAndRemovalWithoutCopyingInventory() throws IOException {
        var id=UUID.randomUUID(); var owner=UUID.randomUUID(); var disguise=UUID.randomUUID();
        var body=new CorpseAppearance(id,owner,disguise,-37,8,64,-9,90,-35,91,88,1.25f,false,true);
        var tape=new VisualTape.Builder(); tape.append(VisualTape.WORLD,3,VisualTape.CORPSE,body.encode());
        tape.append(VisualTape.WORLD,21,VisualTape.CORPSE,CorpseAppearance.removal(id));
        var events=VisualTape.decode(tape.compress().get(VisualTape.WORLD));
        var created=events.getFirst().input(); assertEquals(body,CorpseAppearance.read(CorpseAppearance.uuid(created),created));
        var removed=events.getLast().input(); assertEquals(id,CorpseAppearance.uuid(removed)); assertNull(CorpseAppearance.read(id,removed));
        assertThrows(IOException.class,()->CorpseAppearance.read(id,new DataInputStream(new ByteArrayInputStream(new byte[]{1,2}))));
    }
    @Test void sparseChangesSurviveSeekAndASecondKeyframe() throws Exception {
        byte[] old = new byte[300], next=old.clone(); next[1]=8; next[299]=3;
        var tape=new VisualTape.Builder(); var id=UUID.randomUUID();
        tape.append(id,0,VisualTape.HUD,old); tape.append(id,2,VisualTape.HUD,next); tape.append(id,101,VisualTape.HUD,next);
        var events=VisualTape.decode(tape.compress().get(id));
        assertEquals(List.of(5,9,5),events.stream().map(VisualTape.Event::kind).toList());
        assertArrayEquals(next,VisualTape.applyDifference(old,events.get(1).input()));
        assertArrayEquals(next,events.get(2).data());
        assertThrows(IOException.class,()->VisualTape.decode(new byte[]{1,2,3}));
    }
    @Test void rejectsNonfiniteCameraMalformedHudAndOutOfBoundsDelta() {
        byte[] camera=new VisualFrames.Camera(Double.NaN,0,0,0,0,90,true,false).encode();
        assertFalse(VisualFrames.valid(camera,new byte[0]));
        assertFalse(VisualFrames.valid(new byte[0],new byte[]{1,2,3}));
        byte[] goodCamera=new VisualFrames.Camera(1,2,3,45,0,70,false,false).encode();
        assertTrue(VisualFrames.validCamera(goodCamera));
        assertFalse(VisualFrames.validHud(new byte[]{1,2,3}));
        byte[] invalid={0,2,0,1,0,3,0,0,0};
        assertThrows(IOException.class,()->VisualTape.applyDifference(new byte[0],new DataInputStream(new ByteArrayInputStream(invalid))));
    }
    @Test void streamCapAppendsEndViewSoPlaybackFallsBackInsteadOfFreezing() throws IOException {
        var tape = new VisualTape.Builder();
        var player = UUID.randomUUID();
        byte[] camera = new VisualFrames.Camera(1, 64, 2, 0, 0, 70, false, false).encode();
        tape.append(player, 10, VisualTape.CAMERA, camera);
        byte[] chunk = new byte[VisualTape.MAX_EVENT];
        int tick = 11;
        while (tape.writable(player)) {
            tape.append(player, tick++, VisualTape.PARTICLES, chunk);
        }
        assertTrue(tape.limited());
        var events = VisualTape.decode(tape.compress(Set.of(player)).get(player));
        assertFalse(events.isEmpty());
        assertEquals(VisualTape.END_VIEW, events.getLast().kind(),
                "Capped player visual stream must terminate with END_VIEW");
    }
}
