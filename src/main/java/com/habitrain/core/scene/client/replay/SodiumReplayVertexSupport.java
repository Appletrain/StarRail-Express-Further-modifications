package com.habitrain.core.scene.client.replay;

import com.habitrain.core.scene.client.SodiumVertexSupport;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.util.function.Supplier;

/**
 * Optional Sodium {@link VertexBufferWriter} subclass for {@link ReplayClippedConsumer}.
 *
 * <p>Loaded exclusively when {@link SodiumVertexSupport#SODIUM_LOADED} is {@code true}.
 * Batches strictly inside the tray walls forward native stack memory directly to the
 * underlying {@code BufferBuilder}; straddling batches unpack into the exact Sutherland-Hodgman
 * 4-wall polygon clipper without triggering Sodium fallback warnings.</p>
 */
final class SodiumReplayVertexSupport {
    private SodiumReplayVertexSupport() {}

    static ReplayClippedConsumer createClipped(Supplier<VertexConsumer> output, Matrix4f inverseBoard,
                                               float hw, float hd, int primitiveSize) {
        return new SodiumClippedConsumer(output, inverseBoard, hw, hd, primitiveSize);
    }

    private static final class SodiumClippedConsumer extends ReplayClippedConsumer implements VertexBufferWriter {
        SodiumClippedConsumer(Supplier<VertexConsumer> output, Matrix4f inverseBoard,
                              float hw, float hd, int primitiveSize) {
            super(output, inverseBoard, hw, hd, primitiveSize);
        }

        @Override
        public void push(MemoryStack stack, long ptr, int count, VertexFormat format) {
            if (count <= 0) return;
            int posOff = format.getOffset(VertexFormatElement.POSITION);
            if (posOff >= 0 && canBypassClipBatch(count)) {
                int stride = format.getVertexSize();
                boolean allInside = true;
                long p = ptr + posOff;
                for (int i = 0; i < count; i++, p += stride) {
                    float x = MemoryUtil.memGetFloat(p);
                    float y = MemoryUtil.memGetFloat(p + 4L);
                    float z = MemoryUtil.memGetFloat(p + 8L);
                    if (!isPointWithinWalls(x, y, z)) {
                        allInside = false;
                        break;
                    }
                }
                if (allInside) {
                    VertexConsumer target = acquireRawTarget();
                    VertexBufferWriter writer = VertexBufferWriter.tryOf(target, format);
                    if (writer != null) {
                        writer.push(stack, ptr, count, format);
                        return;
                    }
                }
            }
            SodiumVertexSupport.unpackToConsumer(this, ptr, count, format);
        }
    }
}
