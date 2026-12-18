package com.habitrain.core.client.gui;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpatialInventoryBackdropTest {
    private static final Matrix4f PROJECTION = new Matrix4f().perspective(1.22f, 16f / 9, .05f, 1024);

    @Test
    void starsStayInTheWorldAcrossCellBoundariesEvenNearWorldBorder() {
        for (double x : new double[]{0, 29_999_980}) {
            Vec3 eye = new Vec3(x - .05, 70, -x);
            var before = centers(eye, new Matrix4f());
            var after = centers(eye.add(.1, 0, 0), new Matrix4f().rotateY(.05f));
            assertTrue(before.stream().anyMatch(v -> v.z > -2));
            assertTrue(before.stream().anyMatch(v -> v.z < -6));
            int shared = 0;
            for (Vector3f v : before) {
                Vector3f moved = new Vector3f(v).sub(.1f, 0, 0).rotateY(.05f);
                if (after.stream().anyMatch(p -> p.distance(moved) < 1e-5f)) shared++;
            }
            assertTrue(shared > .8 * before.size(), "Camera movement must not reseed the field");
        }
    }

    @Test
    void reducedMotionFreezesTwinkleAndEffectScaleControlsSpeed() {
        assertArrayEquals(sky(0, 1), sky(5432, .01f));
        assertFalse(Arrays.equals(sky(0, 1), sky(5432, 1)));
        assertArrayEquals(sky(1000, 1), sky(2000, .5f));
    }

    private static Set<Vector3f> centers(Vec3 eye, Matrix4f view) {
        var data = ByteBuffer.wrap(vertices(eye, view, 0, 0)).order(ByteOrder.nativeOrder());
        Set<Vector3f> centers = new HashSet<>();
        for (int offset = 0; offset < data.limit(); offset += 16) {
            if (data.get(offset + 15) == 0) continue;
            Vector3f pos = new Vector3f(data.getFloat(offset), data.getFloat(offset + 4), data.getFloat(offset + 8));
            assertTrue(pos.isFinite() && pos.z < 0);
            centers.add(pos);
        }
        return centers;
    }

    private static byte[] sky(long elapsed, float effects) {
        return vertices(Vec3.ZERO, new Matrix4f(), elapsed, effects);
    }

    private static byte[] vertices(Vec3 eye, Matrix4f view, long elapsed, float effects) {
        try (var bytes = new ByteBufferBuilder(4096);
             var mesh = SpatialInventoryBackdrop.sky(bytes, PROJECTION, view, eye, elapsed, effects)) {
            assertNotNull(mesh);
            ByteBuffer vertices = mesh.vertexBuffer();
            byte[] data = new byte[vertices.remaining()];
            vertices.get(data);
            return data;
        }
    }
}
