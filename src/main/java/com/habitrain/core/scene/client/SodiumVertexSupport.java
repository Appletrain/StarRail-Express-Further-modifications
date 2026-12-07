package com.habitrain.core.scene.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/**
 * Optional zero-reflection bridge to Sodium's {@link VertexBufferWriter} fast path.
 *
 * <p>All classes directly referencing {@code net.caffeinemc.mods.sodium.*} live inside
 * {@link Impl} and are never loaded when {@link #SODIUM_LOADED} is {@code false}
 * (headless JUnit tests or non-Sodium client launches).</p>
 */
public final class SodiumVertexSupport {
    public static final boolean SODIUM_LOADED = detectSodium();

    private SodiumVertexSupport() {}

    private static boolean detectSodium() {
        try {
            Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter",
                    false, SodiumVertexSupport.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static VertexConsumer createSkipConsumer() {
        return SODIUM_LOADED ? Impl.createSkip() : new PlainSkipConsumer();
    }

    public static VertexConsumer createTintedConsumer(VertexConsumer delegate, int tintArgb) {
        return SODIUM_LOADED
                ? Impl.createTinted(delegate, tintArgb)
                : new PlainTintedConsumer(delegate, tintArgb);
    }

    public static VertexConsumer createBlockConsumer(VertexConsumer delegate,
                                                     @Nullable LongConsumer countVertices,
                                                     @Nullable BooleanSupplier skipDownFace) {
        return SODIUM_LOADED
                ? Impl.createBlock(delegate, countVertices, skipDownFace)
                : new PlainBlockConsumer(delegate, countVertices, skipDownFace);
    }

    static SceneFluidVertexConsumer createFluidConsumer(VertexConsumer target, LongConsumer countVertices,
                                                        int x, int y, int z) {
        return SODIUM_LOADED
                ? Impl.createFluid(target, countVertices, x, y, z)
                : new SceneFluidVertexConsumer(target, countVertices, x, y, z);
    }

    static int shadeCodeFromNormal(int nx, int ny, int nz) {
        int ax = Math.abs(nx);
        int ay = Math.abs(ny);
        int az = Math.abs(nz);
        if (ay >= ax && ay >= az) {
            return ny < 0 ? 1 : 4;
        }
        return ax >= az ? 2 : 3;
    }

    public static void unpackToConsumer(VertexConsumer dst, long ptr, int count, VertexFormat format) {
        if (count <= 0) return;
        int stride = format.getVertexSize();
        int posOff = format.getOffset(VertexFormatElement.POSITION);
        if (posOff < 0) return;
        int colOff = format.getOffset(VertexFormatElement.COLOR);
        int uv0Off = format.getOffset(VertexFormatElement.UV0);
        int uv1Off = format.getOffset(VertexFormatElement.UV1);
        int uv2Off = format.getOffset(VertexFormatElement.UV2);
        int nrmOff = format.getOffset(VertexFormatElement.NORMAL);

        long p = ptr;
        for (int i = 0; i < count; i++, p += stride) {
            float x = MemoryUtil.memGetFloat(p + posOff);
            float y = MemoryUtil.memGetFloat(p + posOff + 4L);
            float z = MemoryUtil.memGetFloat(p + posOff + 8L);
            dst.addVertex(x, y, z);
            if (colOff >= 0) {
                int abgr = MemoryUtil.memGetInt(p + colOff);
                dst.setColor(abgr & 0xFF, (abgr >>> 8) & 0xFF, (abgr >>> 16) & 0xFF, (abgr >>> 24) & 0xFF);
            }
            if (uv0Off >= 0) {
                dst.setUv(MemoryUtil.memGetFloat(p + uv0Off), MemoryUtil.memGetFloat(p + uv0Off + 4L));
            }
            if (uv1Off >= 0) {
                int uv1 = MemoryUtil.memGetInt(p + uv1Off);
                dst.setUv1((short) (uv1 & 0xFFFF), (short) (uv1 >>> 16));
            }
            if (uv2Off >= 0) {
                int uv2 = MemoryUtil.memGetInt(p + uv2Off);
                dst.setUv2(uv2 & 0xFFFF, uv2 >>> 16);
            }
            if (nrmOff >= 0) {
                byte nx = MemoryUtil.memGetByte(p + nrmOff);
                byte ny = MemoryUtil.memGetByte(p + nrmOff + 1L);
                byte nz = MemoryUtil.memGetByte(p + nrmOff + 2L);
                dst.setNormal(nx / 127.0f, ny / 127.0f, nz / 127.0f);
            }
        }
    }

    private static final class PlainSkipConsumer implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    static class PlainTintedConsumer implements VertexConsumer {
        final VertexConsumer delegate;
        final int tr, tg, tb, ta;

        PlainTintedConsumer(VertexConsumer delegate, int argb) {
            this.delegate = delegate;
            this.ta = (argb >>> 24) & 0xFF;
            this.tr = (argb >>> 16) & 0xFF;
            this.tg = (argb >>> 8) & 0xFF;
            this.tb = argb & 0xFF;
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) { delegate.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor((r * tr) / 255, (g * tg) / 255, (b * tb) / 255, (a * ta) / 255);
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) { delegate.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { delegate.setNormal(x, y, z); return this; }
    }

    static class PlainBlockConsumer implements VertexConsumer {
        final VertexConsumer delegate;
        final @Nullable LongConsumer countVertices;
        final @Nullable BooleanSupplier skipDownFace;
        int diffuseCode = 4;
        boolean explicitDiffuse;

        PlainBlockConsumer(VertexConsumer delegate, @Nullable LongConsumer countVertices,
                           @Nullable BooleanSupplier skipDownFace) {
            this.delegate = delegate;
            this.countVertices = countVertices;
            this.skipDownFace = skipDownFace;
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness,
                                float red, float green, float blue, float alpha,
                                int[] light, int overlay, boolean useQuadColor) {
            if (skipDownFace != null && skipDownFace.getAsBoolean() && quad.getDirection() == Direction.DOWN) {
                return;
            }
            int previousCode = diffuseCode;
            boolean previousExplicit = explicitDiffuse;
            diffuseCode = quad.isShade() ? SceneMeshBuilder.shadeCode(quad.getDirection()) : 0;
            explicitDiffuse = true;
            try {
                VertexConsumer.super.putBulkData(pose, quad, brightness, red, green, blue, alpha,
                        light, overlay, useQuadColor);
            } finally {
                diffuseCode = previousCode;
                explicitDiffuse = previousExplicit;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (countVertices != null) countVertices.accept(1L);
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { delegate.setColor(r, g, b, a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { delegate.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2((u & ~15) | diffuseCode, v); return this; }
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            float[] n = SceneMeshBuilder.sanitizeNormal(x, y, z);
            delegate.setNormal(n[0], n[1], n[2]);
            return this;
        }
    }

    private static final class Impl {
        static VertexConsumer createSkip() {
            return new SodiumSkipConsumer();
        }

        static VertexConsumer createTinted(VertexConsumer delegate, int tintArgb) {
            return new SodiumTintedConsumer(delegate, tintArgb);
        }

        static VertexConsumer createBlock(VertexConsumer delegate, @Nullable LongConsumer countVertices,
                                          @Nullable BooleanSupplier skipDownFace) {
            return new SodiumBlockConsumer(delegate, countVertices, skipDownFace);
        }

        static SceneFluidVertexConsumer createFluid(VertexConsumer target, LongConsumer countVertices,
                                                    int x, int y, int z) {
            return new SodiumFluidConsumer(target, countVertices, x, y, z);
        }

        private static final class SodiumSkipConsumer implements VertexConsumer, VertexBufferWriter {
            @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
            @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
            @Override public VertexConsumer setUv(float u, float v) { return this; }
            @Override public VertexConsumer setUv1(int u, int v) { return this; }
            @Override public VertexConsumer setUv2(int u, int v) { return this; }
            @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
            @Override public void push(MemoryStack stack, long ptr, int count, VertexFormat format) {}
        }

        private static final class SodiumTintedConsumer extends PlainTintedConsumer implements VertexBufferWriter {
            private final boolean intrinsics;

            SodiumTintedConsumer(VertexConsumer delegate, int argb) {
                super(delegate, argb);
                this.intrinsics = VertexBufferWriter.tryOf(delegate) != null;
            }

            @Override public boolean canUseIntrinsics() { return intrinsics; }

            @Override
            public boolean canUseIntrinsics(VertexFormat format) {
                return intrinsics && VertexBufferWriter.tryOf(delegate, format) != null;
            }

            @Override
            public void push(MemoryStack stack, long ptr, int count, VertexFormat format) {
                if (count <= 0) return;
                int colOff = format.getOffset(VertexFormatElement.COLOR);
                if (colOff >= 0) {
                    int stride = format.getVertexSize();
                    long p = ptr + colOff;
                    for (int i = 0; i < count; i++, p += stride) {
                        int abgr = MemoryUtil.memGetInt(p);
                        int r = ((abgr & 0xFF) * tr) / 255;
                        int g = (((abgr >>> 8) & 0xFF) * tg) / 255;
                        int b = (((abgr >>> 16) & 0xFF) * tb) / 255;
                        int a = (((abgr >>> 24) & 0xFF) * ta) / 255;
                        MemoryUtil.memPutInt(p, (a << 24) | (b << 16) | (g << 8) | r);
                    }
                }
                VertexBufferWriter writer = VertexBufferWriter.tryOf(delegate, format);
                if (writer != null) {
                    writer.push(stack, ptr, count, format);
                } else {
                    unpackToConsumer(delegate, ptr, count, format);
                }
            }
        }

        private static final class SodiumBlockConsumer extends PlainBlockConsumer implements VertexBufferWriter {
            private final boolean intrinsics;

            SodiumBlockConsumer(VertexConsumer delegate, @Nullable LongConsumer countVertices,
                                @Nullable BooleanSupplier skipDownFace) {
                super(delegate, countVertices, skipDownFace);
                this.intrinsics = VertexBufferWriter.tryOf(delegate) != null;
            }

            @Override public boolean canUseIntrinsics() { return intrinsics; }

            @Override
            public boolean canUseIntrinsics(VertexFormat format) {
                return intrinsics && VertexBufferWriter.tryOf(delegate, format) != null;
            }

            @Override
            public void push(MemoryStack stack, long ptr, int count, VertexFormat format) {
                if (count <= 0) return;
                int stride = format.getVertexSize();
                int uv2Off = format.getOffset(VertexFormatElement.UV2);
                int nrmOff = format.getOffset(VertexFormatElement.NORMAL);

                if (skipDownFace != null && skipDownFace.getAsBoolean() && nrmOff >= 0 && count == 4) {
                    byte nx0 = MemoryUtil.memGetByte(ptr + nrmOff);
                    byte ny0 = MemoryUtil.memGetByte(ptr + nrmOff + 1L);
                    byte nz0 = MemoryUtil.memGetByte(ptr + nrmOff + 2L);
                    if (ny0 <= -120 && Math.abs(nx0) <= 8 && Math.abs(nz0) <= 8) {
                        return;
                    }
                }

                if (countVertices != null) {
                    countVertices.accept(count);
                }

                long p = ptr;
                for (int i = 0; i < count; i++, p += stride) {
                    int code = diffuseCode;
                    if (nrmOff >= 0) {
                        byte nx = MemoryUtil.memGetByte(p + nrmOff);
                        byte ny = MemoryUtil.memGetByte(p + nrmOff + 1L);
                        byte nz = MemoryUtil.memGetByte(p + nrmOff + 2L);
                        if ((nx | ny | nz) == 0) {
                            ny = 127;
                            MemoryUtil.memPutByte(p + nrmOff, (byte) 0);
                            MemoryUtil.memPutByte(p + nrmOff + 1L, ny);
                            MemoryUtil.memPutByte(p + nrmOff + 2L, (byte) 0);
                        }
                        if (!explicitDiffuse) {
                            code = shadeCodeFromNormal(nx, ny, nz);
                        }
                    }
                    if (uv2Off >= 0) {
                        short u2 = MemoryUtil.memGetShort(p + uv2Off);
                        MemoryUtil.memPutShort(p + uv2Off, (short) ((u2 & ~15) | code));
                    }
                }

                VertexBufferWriter writer = VertexBufferWriter.tryOf(delegate, format);
                if (writer != null) {
                    writer.push(stack, ptr, count, format);
                } else {
                    unpackToConsumer(delegate, ptr, count, format);
                }
            }
        }

        private static final class SodiumFluidConsumer extends SceneFluidVertexConsumer implements VertexBufferWriter {
            SodiumFluidConsumer(VertexConsumer target, LongConsumer countVertices, int x, int y, int z) {
                super(target, countVertices, x, y, z);
            }

            @Override
            public void push(MemoryStack stack, long ptr, int count, VertexFormat format) {
                unpackToConsumer(this, ptr, count, format);
            }
        }
    }
}
