package com.habitrain.core.scene.client.replay;

import com.habitrain.core.network.replay.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

public final class ReplayVisualClient {
    private static final class ScratchBuffer extends ByteArrayOutputStream {
        final DataOutputStream out = new DataOutputStream(this);

        ScratchBuffer(int initialCapacity) {
            super(initialCapacity);
        }

        boolean matches(byte[] previous) {
            return previous != null && Arrays.equals(buf, 0, count, previous, 0, previous.length);
        }

        void trim(int maxCapacity) {
            reset();
            if (buf.length > maxCapacity) {
                buf = new byte[maxCapacity];
            }
        }
    }

    private static volatile UUID round;
    private static volatile UUID stoppedRound;
    private static UUID pausedRound;
    private static boolean recordingNoticeShown;
    private static final byte[] EMPTY = new byte[0];
    private static final byte[] EMPTY_HUD = new VisualFrames.Hud(1, 1, List.of()).encode();
    private static final byte[] EMPTY_OUTLINES = new byte[]{0, 0};
    private static byte[] previousCamera = EMPTY, previousHud = EMPTY, pendingHud = EMPTY;
    private static final ArrayList<VisualFrames.Draw> DRAW_SCRATCH = new ArrayList<>(64);
    private static final Vector3f START_SCRATCH = new Vector3f();
    private static final Vector3f END_SCRATCH = new Vector3f();
    private static final ScratchBuffer CAMERA_SCRATCH = new ScratchBuffer(64);
    private static final ScratchBuffer HUD_SCRATCH = new ScratchBuffer(2048);
    private static List<VisualFrames.Draw> commands;
    private static int width, height;
    private static float opticalFov;
    private static final Map<UUID,Integer> seen = new TreeMap<>();
    private static byte[] previousOutlines = EMPTY;
    private static boolean suspended;
    public static void saw(net.minecraft.world.entity.Entity target, OptionalInt color) {
        if (target == null || color == null || color.isEmpty() || !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return;
        if (recording()) recordOutline(target.getUUID(), color.getAsInt());
    }
    static void recordOutline(UUID id, int color) {
        if (id == null) return;
        synchronized (seen) {
            if (seen.size() < 128 || seen.containsKey(id)) seen.put(id, color);
        }
    }
    static byte[] drainOutlines() {
        synchronized (seen) {
            int count = seen.size();
            if (count == 0) {
                return EMPTY_OUTLINES;
            }
            byte[] encoded = new byte[2 + count * 20];
            encoded[0] = (byte) (count >>> 8);
            encoded[1] = (byte) count;
            int pos = 2;
            for (var entry : seen.entrySet()) {
                UUID key = entry.getKey();
                putLongBE(encoded, pos, key.getMostSignificantBits());
                putLongBE(encoded, pos + 8, key.getLeastSignificantBits());
                putIntBE(encoded, pos + 16, entry.getValue());
                pos += 20;
            }
            seen.clear();
            return encoded;
        }
    }
    private static void putIntBE(byte[] out, int off, int value) {
        out[off] = (byte) (value >>> 24);
        out[off + 1] = (byte) (value >>> 16);
        out[off + 2] = (byte) (value >>> 8);
        out[off + 3] = (byte) value;
    }
    private static void putLongBE(byte[] out, int off, long value) {
        putIntBE(out, off, (int) (value >>> 32));
        putIntBE(out, off + 4, (int) value);
    }
    static void clearOutlines() {
        synchronized (seen) {
            seen.clear();
        }
    }
    public static double fov(double value, boolean worldLens) {
        if (worldLens && value > 0 && value < 180 && com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) {
            if (ReplayForegroundWorld.rendering() && ReplayForegroundWorld.renderedFov > 0) return ReplayForegroundWorld.renderedFov;
            if (recording()) opticalFov = (float)value;
        }
        return value;
    }
    private ReplayVisualClient() {}
    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(VisualPackets.Session.TYPE, (packet, context) -> {
            if (handleSession(packet) && consumeRecordingNotice()) {
                context.player().displayClientMessage(Component.literal("本局第一人称视角和对局界面将在赛后供所有玩家观看"), false);
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(VisualPackets.Pause.TYPE, (packet, context) -> handlePause(packet));
        ClientPlayNetworking.registerGlobalReceiver(VisualPackets.Page.TYPE, (packet, context) -> {
            var video = ReplayExportClient.current();
            if (video != null && video.running() && video.roundId().equals(packet.round())) video.visuals.accept(packet);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (client.isSameThread()) resetSession();
            else client.execute(ReplayVisualClient::resetSession);
        });
        ClientTickEvents.END_CLIENT_TICK.register(ReplayVisualClient::tick);
    }
    static void handlePause(VisualPackets.Pause packet) {
        if (round != null && round.equals(packet.round())) {
            pausedRound = round;
            resetActiveState();
        }
    }

    static boolean handleSession(VisualPackets.Session packet) {
        if (packet == null || packet.round() == null) return false;
        if (!packet.active()) {
            if (packet.round().equals(round) || packet.round().equals(pausedRound)
                    || (round == null && pausedRound == null && stoppedRound == null)) {
                stoppedRound = packet.round();
                pausedRound = null;
            }
            if (packet.round().equals(round)) {
                resetActiveState();
            }
            return false;
        }
        if (packet.round().equals(stoppedRound)) {
            return false;
        }
        reset();
        round = packet.round();
        return true;
    }
    static boolean consumeRecordingNotice() {
        if (recordingNoticeShown) {
            return false;
        }
        recordingNoticeShown = true;
        return true;
    }

    static UUID activeRoundForTest() { return round; }
    static UUID stoppedRoundForTest() { return stoppedRound; }
    static void resetForTest() { resetSession(); }

    /** Round-end client fallback: stop uploading if Session(false) was missed, without clearing stoppedRound. */
    public static void onClientGameFinished() {
        UUID active = round != null ? round : pausedRound;
        if (active != null) {
            stoppedRound = active;
            pausedRound = null;
        }
        resetActiveState();
    }

    /** Connection/world-switch session reset. */
    public static void resetSession() {
        recordingNoticeShown = false;
        reset();
    }

    private static void resetActiveState() {
        round = null;
        suspended = false;
        commands = null;
        DRAW_SCRATCH.clear();
        DRAW_SCRATCH.trimToSize();
        HUD_SCRATCH.trim(4096);
        CAMERA_SCRATCH.reset();
        previousCamera = previousHud = pendingHud = previousOutlines = EMPTY;
        opticalFov = 0;
        clearOutlines();
    }
    private static void reset() { resetActiveState(); stoppedRound = pausedRound = null; }
    public static boolean recording() { return round != null && !ReplayExportClient.foreground() && !ReplayForegroundWorld.rendering(); }
    public static void begin(GuiGraphics graphics) {
        commands = null;
        if (!recording() || !io.wifi.utils.client.betterrender.OptimizedTextRenderer.INSTANCE.isTickDirty()) return;
        var client = Minecraft.getInstance();
        if (client.screen != null || client.options.hideGui) return;
        width = graphics.guiWidth(); height = graphics.guiHeight();
        DRAW_SCRATCH.clear();
        commands = DRAW_SCRATCH;
    }
    public static void draw(GuiGraphics graphics, int kind, float x, float y, float xx, float yy, int color, String text, float[] uv) {
        if (commands == null || commands.size() >= 256 || text.length() > 512) return;
        var matrix = graphics.pose().last().pose();
        var start = matrix.transformPosition(x, y, 0f, START_SCRATCH);
        var end = matrix.transformPosition(xx, yy, 0f, END_SCRATCH);
        commands.add(new VisualFrames.Draw(kind, start.x, start.y, end.x, end.y, color, text, uv));
    }
    public static boolean collecting() { return commands != null; }
    public static void end() {
        if (commands == null) return;
        try {
            HUD_SCRATCH.reset();
            VisualFrames.writeHud(HUD_SCRATCH.out, width, height, commands);
            if (HUD_SCRATCH.size() <= VisualTape.MAX_EVENT && !HUD_SCRATCH.matches(pendingHud)) {
                pendingHud = HUD_SCRATCH.toByteArray();
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } finally {
            commands = null;
            DRAW_SCRATCH.clear();
        }
    }
    private static void tick(Minecraft client) {
        if (round == null || client.player == null || client.level == null || !ClientPlayNetworking.canSend(VisualPackets.Frame.TYPE)) return;
        if (!recording()) {
            if (!suspended) { suspended = true; ClientPlayNetworking.send(new VisualPackets.Frame(round,EMPTY,EMPTY,EMPTY)); previousCamera=previousHud=pendingHud=previousOutlines=EMPTY; clearOutlines(); }
            return;
        }
        suspended=false;
        var camera = client.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return;
        var pos = camera.getPosition();
        var mood=io.wifi.starrailexpress.client.SREClient.moodComponent;
        int filters=(mood!=null && mood.isLowerThanDepressed()?1:0) | (io.wifi.starrailexpress.api.role.RoleClient.getLooseEndPenalty()?2:0);
        var renderer = client.gameRenderer.itemInHandRenderer;
        float fov = opticalFov > 0 ? opticalFov : client.options.fov().get();
        fov = Float.isFinite(fov) ? Math.clamp(fov, 1f, 179f) : 70f;
        CAMERA_SCRATCH.reset();
        try {
            VisualFrames.writeCamera(
                    CAMERA_SCRATCH.out,
                    pos.x, pos.y, pos.z,
                    camera.getYRot(), camera.getXRot(), fov,
                    client.player.isSpectator(), client.options.hideGui,
                    filters,
                    true,
                    unit(renderer.oMainHandHeight), unit(renderer.mainHandHeight),
                    unit(renderer.oOffHandHeight), unit(renderer.offHandHeight),
                    unit(client.player.oAttackAnim), unit(client.player.attackAnim),
                    client.player.swingingArm == net.minecraft.world.InteractionHand.OFF_HAND
            );
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        byte[] viewChange;
        if (CAMERA_SCRATCH.matches(previousCamera)) {
            viewChange = EMPTY;
        } else {
            byte[] cameraBytes = CAMERA_SCRATCH.toByteArray();
            previousCamera = cameraBytes;
            viewChange = cameraBytes;
        }
        byte[] hud = client.screen == null && !client.options.hideGui ? pendingHud : EMPTY_HUD;
        byte[] hudChange = (hud == previousHud || Arrays.equals(hud, previousHud)) ? EMPTY : hud;
        if (hudChange.length > 0) previousHud = hud;
        byte[] outlines = drainOutlines();
        byte[] colors = (outlines == previousOutlines || Arrays.equals(outlines, previousOutlines)) ? EMPTY : outlines;
        previousOutlines = outlines;
        if (viewChange.length > 0 || hudChange.length > 0 || colors.length > 0) {
            ClientPlayNetworking.send(new VisualPackets.Frame(round, viewChange, hudChange, colors));
        }
    }
    static float unit(float value) { return Float.isFinite(value) ? Math.clamp(value, 0f, 1f) : 0f; }
    static void paint(Minecraft client, GuiGraphics graphics, VisualFrames.Hud hud) {
        if (hud == null || hud.draws().isEmpty()) return;
        graphics.pose().pushPose();
        try {
            graphics.pose().scale((float)graphics.guiWidth() / hud.width(), (float)graphics.guiHeight() / hud.height(), 1);
            for (var draw : hud.draws()) {
                int x = Math.round(draw.x()), y = Math.round(draw.y()), xx = Math.round(draw.xx()), yy = Math.round(draw.yy());
                switch (draw.kind()) {
                    case 0, 1 -> graphics.drawString(client.font, draw.text(), x, y, draw.color(), draw.kind() == 1);
                    case 2 -> graphics.fill(x, y, xx, yy, draw.color());
                    case 3 -> {
                        var uv = draw.uv(); int color = draw.color();
                        graphics.innerBlit(ResourceLocation.parse(draw.text()), x, xx, y, yy, 0, uv[0], uv[1], uv[2], uv[3], (color >> 16 & 255)/255f, (color >> 8 & 255)/255f, (color & 255)/255f, (color >>> 24)/255f);
                    }
                    case 4 -> graphics.blitSprite(ResourceLocation.parse(draw.text()), x, y, xx-x, yy-y);
                }
            }
            graphics.flush();
        } finally { graphics.pose().popPose(); }
    }
}
