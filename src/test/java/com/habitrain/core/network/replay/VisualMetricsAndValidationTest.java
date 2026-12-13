package com.habitrain.core.network.replay;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VisualMetricsAndValidationTest {

    private static boolean slowValidCamera(byte[] camera) {
        if (camera == null || camera.length == 0) return true;
        try (var in = new DataInputStream(new ByteArrayInputStream(camera))) {
            VisualFrames.Camera.read(in);
            return in.read() == -1;
        } catch (IOException invalid) {
            return false;
        }
    }

    private static boolean slowValidHud(byte[] hud) {
        if (hud == null || hud.length == 0) return true;
        try (var in = new DataInputStream(new ByteArrayInputStream(hud))) {
            VisualFrames.Hud.read(in);
            return in.read() == -1;
        } catch (IOException invalid) {
            return false;
        }
    }

    @Test
    void tapeMetricsTrackPerCategoryBytesCountsAndMultiChunkDecodeParity() throws Exception {
        var builder = new VisualTape.Builder();
        UUID player = UUID.randomUUID();

        byte[] cam = new VisualFrames.Camera(10, 64, -5, 90f, 15f, 70f, false, false, 1,
                new VisualFrames.Hands(0f, 0.5f, 0f, 0.25f, 0f, 0.75f, false)).encode();
        byte[] hud1 = new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(0, 10, 10, 100, 20, 0xFFFFFFFF, "Score: 100 " + "a".repeat(80), null),
                new VisualFrames.Draw(2, 0, 0, 50, 50, 0x80000000, "", null)
        )).encode();
        byte[] hud2 = new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(0, 10, 10, 100, 20, 0xFFFFFFFF, "Score: 101 " + "a".repeat(80), null),
                new VisualFrames.Draw(2, 0, 0, 50, 50, 0x80000000, "", null)
        )).encode();
        byte[] outlines = new byte[2 + 20];
        outlines[1] = 1;
        byte[] particle = new byte[]{1, 2, 3, 4, 5, 6, 7, 8};
        byte[] clock = new byte[23];
        byte[] body = new byte[20];
        byte[] items = new byte[16];

        builder.append(VisualTape.WORLD, 0, VisualTape.CLOCK, clock);
        builder.append(player, 1, VisualTape.CAMERA, cam);
        builder.append(player, 1, VisualTape.HUD, hud1);
        builder.append(player, 2, VisualTape.HUD, hud2); // triggers HUD_DIFF
        builder.append(player, 2, VisualTape.OUTLINES, outlines);
        builder.append(player, 3, VisualTape.PARTICLES, particle);
        builder.append(player, 3, VisualTape.BODY, body);
        builder.append(player, 3, VisualTape.ITEMS, items);

        // Write enough camera frames to cross multiple 16 KiB ChunkedByteSink slabs (> 80 KiB)
        for (int t = 4; t < 1300; t++) {
            byte[] c = new VisualFrames.Camera(t, 64, 0, (t % 360), 0f, 70f, false, false, 0,
                    new VisualFrames.Hands(0f, 1f, 0f, 0f, 0f, 0f, false)).encode();
            builder.append(player, t, VisualTape.CAMERA, c);
        }

        VisualTape.Metrics metrics = builder.metrics();
        assertEquals(builder.size(), metrics.totalBytes());
        assertEquals(metrics.worldStreamBytes() + metrics.playerStreamBytes(), metrics.totalBytes());
        long partitioned = metrics.cameraBytes() + metrics.hudBytes() + metrics.outlinesBytes()
                + metrics.particleBytes() + metrics.worldEventBytes() + metrics.playerStateBytes();
        assertEquals(metrics.totalBytes(), partitioned, "Category breakdown must partition all visual bytes exactly");

        assertEquals(1297, metrics.countForKind(VisualTape.CAMERA));
        assertEquals(1, metrics.countForKind(VisualTape.HUD));
        assertEquals(1, metrics.countForKind(VisualTape.HUD_DIFF));
        assertEquals(1, metrics.countForKind(VisualTape.OUTLINES));
        assertEquals(1, metrics.countForKind(VisualTape.PARTICLES));
        assertEquals(1, metrics.countForKind(VisualTape.CLOCK));
        assertEquals(1, metrics.countForKind(VisualTape.BODY));
        assertEquals(1, metrics.countForKind(VisualTape.ITEMS));
        assertTrue(metrics.hudDiffSavedBytes() > 0, "HUD diff should report positive saved bytes");
        assertEquals(7 + clock.length, metrics.worldEventBytes());
        assertEquals(7 + particle.length, metrics.particleBytes());
        assertEquals(7 + outlines.length, metrics.outlinesBytes());
        assertEquals((7 + body.length) + (7 + items.length), metrics.playerStateBytes());
        assertEquals(2, metrics.streamCount());
        assertEquals(0, metrics.closedStreamCount());
        assertFalse(metrics.limited());
        assertFalse(metrics.roundFull());

        // Multi-chunk sink must compress and decode identically across all 1300+ events
        var compressed = builder.compress();
        var playerEvents = VisualTape.decode(compressed.get(player));
        assertEquals(7 + 1296, playerEvents.size());
        assertEquals(VisualTape.CAMERA, playerEvents.getFirst().kind());
        assertArrayEquals(cam, playerEvents.getFirst().data());
        assertEquals(VisualTape.HUD_DIFF, playerEvents.get(2).kind());
        assertEquals(1299, playerEvents.getLast().tick());
    }

    @Test
    void zeroAllocCameraValidatorAndWriterMatchReferenceDecoder() throws Exception {
        // Check writeCamera produces byte-identical output to Camera.encode()
        var hands = new VisualFrames.Hands(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, true);
        var fullCam = new VisualFrames.Camera(123.5, 64.25, -987.125, -45.5f, 22.25f, 90f, true, false, 3, hands);
        var buf = new ByteArrayOutputStream();
        VisualFrames.writeCamera(new DataOutputStream(buf), 123.5, 64.25, -987.125, -45.5f, 22.25f, 90f,
                true, false, 3, true, 0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, true);
        assertArrayEquals(fullCam.encode(), buf.toByteArray());

        var noHandsCam = new VisualFrames.Camera(1.0, 2.0, 3.0, 0f, 0f, 70f, false, true);
        var bufNoHands = new ByteArrayOutputStream();
        VisualFrames.writeCamera(new DataOutputStream(bufNoHands), 1.0, 2.0, 3.0, 0f, 0f, 70f,
                false, true, 0, false, 0f, 0f, 0f, 0f, 0f, 0f, false);
        assertArrayEquals(noHandsCam.encode(), bufNoHands.toByteArray());

        // 38-byte legacy payload (no filters, no hands)
        byte[] legacy38 = new byte[38];
        System.arraycopy(noHandsCam.encode(), 0, legacy38, 0, 38);

        List<byte[]> cases = new ArrayList<>();
        cases.add(null);
        cases.add(new byte[0]);
        cases.add(legacy38);
        cases.add(noHandsCam.encode());
        cases.add(fullCam.encode());
        cases.add(new byte[1]);
        cases.add(new byte[37]);
        cases.add(new byte[40]);
        cases.add(new byte[63]);
        cases.add(new byte[65]);
        cases.add(new VisualFrames.Camera(30_000_001, 0, 0, 0f, 0f, 70f, false, false).encode());
        cases.add(new VisualFrames.Camera(Double.NaN, 0, 0, 0f, 0f, 70f, false, false).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, Float.POSITIVE_INFINITY, 0f, 70f, false, false).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, Float.NaN, 70f, false, false).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, 0f, 0f, false, false).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, 0f, 181f, false, false).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, 0f, 70f, false, false, 0,
                new VisualFrames.Hands(-0.1f, 0f, 0f, 0f, 0f, 0f, false)).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, 0f, 70f, false, false, 0,
                new VisualFrames.Hands(0f, 1.1f, 0f, 0f, 0f, 0f, false)).encode());
        cases.add(new VisualFrames.Camera(0, 0, 0, 0f, 0f, 70f, false, false, 0,
                new VisualFrames.Hands(0f, 0f, 0f, 0f, 0f, Float.NaN, false)).encode());

        for (int i = 0; i < cases.size(); i++) {
            byte[] sample = cases.get(i);
            assertEquals(slowValidCamera(sample), VisualFrames.validCamera(sample),
                    "Camera validation mismatch on case #" + i);
        }
    }

    @Test
    void zeroAllocHudValidatorMatchesReferenceDecoderAcrossValidAndMalformedPayloads() throws Exception {
        byte[] validRichHud = new VisualFrames.Hud(1920, 1080, List.of(
                new VisualFrames.Draw(0, 10, 20, 100, 30, 0xFFFFFFFF, "ASCII + 中文标题 + \uD83D\uDE82", null),
                new VisualFrames.Draw(1, 0, 0, 50, 10, 0xFF00FF00, "Shadowed", null),
                new VisualFrames.Draw(2, -100, -100, 100, 100, 0x80000000, "", null),
                new VisualFrames.Draw(3, 1, 2, 3, 4, 0xFFFFFFFF, "habitrain_core:textures/gui/hud_icon.png",
                        new float[]{0f, 0f, 1f, 1f}),
                new VisualFrames.Draw(4, 5, 6, 7, 8, 0xFFFFFFFF, "minecraft:hud/heart-full", null)
        )).encode();

        // Trailing garbage byte
        byte[] withTrailing = new byte[validRichHud.length + 1];
        System.arraycopy(validRichHud, 0, withTrailing, 0, validRichHud.length);
        // Truncated payload
        byte[] truncated = new byte[validRichHud.length - 2];
        System.arraycopy(validRichHud, 0, truncated, 0, truncated.length);

        // Malformed Modified UTF-8 byte sequence inside text draw
        byte[] badUtf8 = VisualTape.bytes(out -> {
            out.writeShort(640);
            out.writeShort(360);
            out.writeShort(1);
            out.writeByte(0);
            out.writeFloat(0); out.writeFloat(0); out.writeFloat(10); out.writeFloat(10);
            out.writeInt(0xFFFFFFFF);
            out.writeShort(2);
            out.writeByte(0xC2);
            out.writeByte(0x20); // invalid continuation byte
        });

        List<byte[]> cases = new ArrayList<>();
        cases.add(null);
        cases.add(new byte[0]);
        cases.add(new byte[5]);
        cases.add(new VisualFrames.Hud(1, 1, List.of()).encode());
        cases.add(validRichHud);
        cases.add(withTrailing);
        cases.add(truncated);
        cases.add(badUtf8);
        cases.add(new VisualFrames.Hud(0, 360, List.of()).encode());
        cases.add(new VisualFrames.Hud(16385, 360, List.of()).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(5, 0, 0, 10, 10, 0, "bad_kind", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(0, 70000f, 0, 10, 10, 0, "oob", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(0, Float.NaN, 0, 10, 10, 0, "nan", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(0, 0, 0, 10, 10, 0, "x".repeat(513), null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(4, 0, 0, 10, 10, 0, "missing_colon", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(4, 0, 0, 10, 10, 0, "a:bad..path", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(4, 0, 0, 10, 10, 0, "Upper:path", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(4, 0, 0, 10, 10, 0, "ns:中文", null))).encode());
        cases.add(new VisualFrames.Hud(640, 360, List.of(
                new VisualFrames.Draw(3, 0, 0, 10, 10, 0, "ns:tex", new float[]{0f, 0f, 99999f, 1f}))).encode());

        for (int i = 0; i < cases.size(); i++) {
            byte[] sample = cases.get(i);
            assertEquals(slowValidHud(sample), VisualFrames.validHud(sample),
                    "HUD validation mismatch on case #" + i);
        }
    }
}
