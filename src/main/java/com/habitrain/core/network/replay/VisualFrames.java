package com.habitrain.core.network.replay;

import java.io.*;
import java.util.*;

public final class VisualFrames {
    private static final int CAMERA_BASE_BYTES = 38;
    private static final int CAMERA_FILTERS_BYTES = 39;
    private static final int CAMERA_FULL_BYTES = 64;

    private VisualFrames() {}
    public record Hands(float oldMain,float main,float oldOff,float off,float oldSwing,float swing,boolean offSwing) {
        static Hands read(DataInputStream in) throws IOException {
            var hands=new Hands(unit(in),unit(in),unit(in),unit(in),unit(in),unit(in),in.readBoolean()); return hands;
        }
        private static float unit(DataInputStream in) throws IOException { float number=in.readFloat(); if(!(number>=0 && number<=1)) throw new IOException("Invalid recorded hand"); return number; }
        void write(DataOutputStream out) throws IOException {out.writeFloat(oldMain);out.writeFloat(main);out.writeFloat(oldOff);out.writeFloat(off);out.writeFloat(oldSwing);out.writeFloat(swing);out.writeBoolean(offSwing);}
    }
    public record Camera(double x, double y, double z, float yaw, float pitch, float fov, boolean spectator, boolean hideGui, int filters, Hands hands) {
        public Camera(double x,double y,double z,float yaw,float pitch,float fov,boolean spectator,boolean hideGui) {
            this(x,y,z,yaw,pitch,fov,spectator,hideGui,0,null);
        }
        public static Camera read(DataInputStream in) throws IOException {
            var result = new Camera(in.readDouble(), in.readDouble(), in.readDouble(), in.readFloat(), in.readFloat(), in.readFloat(), in.readBoolean(), in.readBoolean(), in.available()==0?0:in.readUnsignedByte(),in.available()==0?null:Hands.read(in));
            if (!(Math.abs(result.x) <= 30000000 && Math.abs(result.z) <= 30000000 && Math.abs(result.y) <= 30000000 && Float.isFinite(result.yaw) && Float.isFinite(result.pitch) && result.fov > 0 && result.fov <= 180)) throw new IOException("Invalid recorded camera");
            return result;
        }
        public void writeTo(DataOutputStream out) throws IOException {
            out.writeDouble(x); out.writeDouble(y); out.writeDouble(z); out.writeFloat(yaw); out.writeFloat(pitch); out.writeFloat(fov); out.writeBoolean(spectator); out.writeBoolean(hideGui); out.writeByte(filters); if(hands!=null) hands.write(out);
        }
        public byte[] encode() { return VisualTape.bytes(this::writeTo); }
    }

    /** Zero-allocation camera encoder directly into a reusable {@link DataOutputStream}. */
    public static void writeCamera(
            DataOutputStream out,
            double x, double y, double z,
            float yaw, float pitch, float fov,
            boolean spectator, boolean hideGui,
            int filters,
            boolean includeHands,
            float oldMain, float main, float oldOff, float off,
            float oldSwing, float swing, boolean offSwing
    ) throws IOException {
        out.writeDouble(x);
        out.writeDouble(y);
        out.writeDouble(z);
        out.writeFloat(yaw);
        out.writeFloat(pitch);
        out.writeFloat(fov);
        out.writeBoolean(spectator);
        out.writeBoolean(hideGui);
        out.writeByte(filters);
        if (includeHands) {
            out.writeFloat(oldMain);
            out.writeFloat(main);
            out.writeFloat(oldOff);
            out.writeFloat(off);
            out.writeFloat(oldSwing);
            out.writeFloat(swing);
            out.writeBoolean(offSwing);
        }
    }

    public record Draw(int kind, float x, float y, float xx, float yy, int color, String text, float[] uv) {
        public void write(DataOutputStream out) throws IOException {
            out.writeByte(kind); out.writeFloat(x); out.writeFloat(y); out.writeFloat(xx); out.writeFloat(yy);
            out.writeInt(color); out.writeUTF(text); if (kind == 3) for (float value : uv) out.writeFloat(value);
        }
    }
    public record Hud(int width, int height, List<Draw> draws) {
        public void writeTo(DataOutputStream out) throws IOException {
            writeHud(out, width, height, draws);
        }
        public byte[] encode() { return VisualTape.bytes(this::writeTo); }
        public static Hud read(DataInputStream in) throws IOException {
            int width = in.readUnsignedShort(), height = in.readUnsignedShort(), count = in.readUnsignedShort();
            if (width < 1 || height < 1 || width > 16384 || height > 16384 || count > 256) throw new IOException("Invalid HUD dimensions");
            var draws = new ArrayList<Draw>(count);
            for (int index = 0; index < count; index++) {
                int kind = in.readUnsignedByte(); float x = coordinate(in), y = coordinate(in), xx = coordinate(in), yy = coordinate(in);
                int color = in.readInt(); String text = in.readUTF();
                if (kind > 4 || text.length() > 512 || ((kind == 3 || kind == 4) && !isValidResourceId(text))) throw new IOException("Invalid HUD command");
                float[] uv = kind == 3 ? new float[]{coordinate(in), coordinate(in), coordinate(in), coordinate(in)} : null;
                draws.add(new Draw(kind, x, y, xx, yy, color, text, uv));
            }
            return new Hud(width, height, draws);
        }
        private static boolean isValidResourceId(String text) {
            int len = text.length();
            if (len < 3) return false;
            int colon = -1;
            char prev = 0;
            for (int i = 0; i < len; i++) {
                char c = text.charAt(i);
                if (c == '.' && prev == '.') return false;
                prev = c;
                if (c == ':') {
                    if (colon >= 0 || i == 0 || i == len - 1) return false;
                    colon = i;
                    continue;
                }
                boolean valid = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                        || c == '_' || c == '.' || c == '-' || (colon >= 0 && c == '/');
                if (!valid) return false;
            }
            return colon > 0;
        }
        private static float coordinate(DataInputStream in) throws IOException {
            float value = in.readFloat(); if (!(Math.abs(value) <= 65536)) throw new IOException("Invalid HUD coordinate"); return value;
        }
    }

    public static void writeHud(DataOutputStream out, int width, int height, List<Draw> draws) throws IOException {
        out.writeShort(width);
        out.writeShort(height);
        out.writeShort(draws.size());
        for (int i = 0, n = draws.size(); i < n; i++) {
            draws.get(i).write(out);
        }
    }

    /** Zero-allocation validation matching {@link Camera#read(DataInputStream)} + exact EOF byte-for-byte. */
    public static boolean validCamera(byte[] camera) {
        if (camera == null || camera.length == 0) return true;
        int len = camera.length;
        if (len != CAMERA_BASE_BYTES && len != CAMERA_FILTERS_BYTES && len != CAMERA_FULL_BYTES) return false;
        double x = readDoubleBE(camera, 0);
        double y = readDoubleBE(camera, 8);
        double z = readDoubleBE(camera, 16);
        float yaw = readFloatBE(camera, 24);
        float pitch = readFloatBE(camera, 28);
        float fov = readFloatBE(camera, 32);
        if (!(Math.abs(x) <= 30000000 && Math.abs(z) <= 30000000 && Math.abs(y) <= 30000000
                && Float.isFinite(yaw) && Float.isFinite(pitch) && fov > 0 && fov <= 180)) {
            return false;
        }
        if (len == CAMERA_FULL_BYTES) {
            for (int off = 39; off < 63; off += 4) {
                float hand = readFloatBE(camera, off);
                if (!(hand >= 0f && hand <= 1f)) return false;
            }
        }
        return true;
    }

    /** Zero-allocation validation matching {@link Hud#read(DataInputStream)} + exact EOF byte-for-byte. */
    public static boolean validHud(byte[] hud) {
        if (hud == null || hud.length == 0) return true;
        int len = hud.length;
        if (len < 6) return false;
        int width = readUnsignedShortBE(hud, 0);
        int height = readUnsignedShortBE(hud, 2);
        int count = readUnsignedShortBE(hud, 4);
        if (width < 1 || height < 1 || width > 16384 || height > 16384 || count > 256) return false;
        int pos = 6;
        for (int index = 0; index < count; index++) {
            if (pos + 23 > len) return false;
            int kind = hud[pos] & 0xFF;
            if (!isValidCoordinate(readFloatBE(hud, pos + 1))
                    || !isValidCoordinate(readFloatBE(hud, pos + 5))
                    || !isValidCoordinate(readFloatBE(hud, pos + 9))
                    || !isValidCoordinate(readFloatBE(hud, pos + 13))) {
                return false;
            }
            int utfLen = readUnsignedShortBE(hud, pos + 21);
            pos += 23;
            if (pos + utfLen > len || kind > 4) return false;
            if (!isValidModifiedUtf8(hud, pos, utfLen, kind == 3 || kind == 4)) return false;
            pos += utfLen;
            if (kind == 3) {
                if (pos + 16 > len) return false;
                if (!isValidCoordinate(readFloatBE(hud, pos))
                        || !isValidCoordinate(readFloatBE(hud, pos + 4))
                        || !isValidCoordinate(readFloatBE(hud, pos + 8))
                        || !isValidCoordinate(readFloatBE(hud, pos + 12))) {
                    return false;
                }
                pos += 16;
            }
        }
        return pos == len;
    }

    private static boolean isValidCoordinate(float value) {
        return Math.abs(value) <= 65536f;
    }

    /** Validates Modified UTF-8 wire bytes (identical to {@link DataInputStream#readUTF}) and optional ResourceLocation rules. */
    private static boolean isValidModifiedUtf8(byte[] buf, int start, int utfLen, boolean requireResourceId) {
        int end = start + utfLen;
        if (requireResourceId) {
            if (utfLen < 3 || utfLen > 512) return false;
            int colon = -1;
            int prev = 0;
            for (int i = start; i < end; i++) {
                int c = buf[i] & 0xFF;
                if (c >= 0x80) return false;
                if (c == '.' && prev == '.') return false;
                prev = c;
                if (c == ':') {
                    if (colon >= 0 || i == start || i == end - 1) return false;
                    colon = i;
                    continue;
                }
                boolean valid = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                        || c == '_' || c == '.' || c == '-' || (colon >= 0 && c == '/');
                if (!valid) return false;
            }
            return colon > start;
        }
        int charCount = 0;
        int i = start;
        while (i < end) {
            int c = buf[i] & 0xFF;
            switch (c >> 4) {
                case 0, 1, 2, 3, 4, 5, 6, 7 -> {
                    i++;
                    charCount++;
                }
                case 12, 13 -> {
                    if (i + 2 > end) return false;
                    if ((buf[i + 1] & 0xC0) != 0x80) return false;
                    i += 2;
                    charCount++;
                }
                case 14 -> {
                    if (i + 3 > end) return false;
                    if ((buf[i + 1] & 0xC0) != 0x80 || (buf[i + 2] & 0xC0) != 0x80) return false;
                    i += 3;
                    charCount++;
                }
                default -> {
                    return false;
                }
            }
            if (charCount > 512) return false;
        }
        return true;
    }

    private static int readUnsignedShortBE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static int readIntBE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
                | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFF);
    }

    private static long readLongBE(byte[] b, int off) {
        return (((long) readIntBE(b, off)) << 32) | (readIntBE(b, off + 4) & 0xFFFFFFFFL);
    }

    private static float readFloatBE(byte[] b, int off) {
        return Float.intBitsToFloat(readIntBE(b, off));
    }

    private static double readDoubleBE(byte[] b, int off) {
        return Double.longBitsToDouble(readLongBE(b, off));
    }

    public static boolean valid(byte[] camera, byte[] hud) {
        return validCamera(camera) && validHud(hud);
    }
    public static Map<UUID,Integer> outlines(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort(); if (count > 128 || in.available() != count*20) throw new IOException("Invalid outlines");
        var result = new HashMap<UUID,Integer>();
        for (int index=0;index<count;index++) result.put(new UUID(in.readLong(),in.readLong()),in.readInt());
        return result;
    }
}
