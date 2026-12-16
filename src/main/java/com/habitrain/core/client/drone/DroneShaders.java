package com.habitrain.core.client.drone;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/**
 * Core shader for the Nocturnal Sleeper Optical Brass Drone FPV lens (vignette, fine tungsten
 * scanlines, RF signal grain, mechanical boot iris, and danger rim), with {@code F6} low-motion
 * photosensitive clamping and automatic {@link GuiGraphics} fallback.
 */
@Environment(EnvType.CLIENT)
public final class DroneShaders {
    private static ShaderInstance fpvShader;
    private static boolean registered;

    private DroneShaders() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        CoreShaderRegistrationCallback.EVENT.register(context ->
                context.register(HabiTrainCore.id("drone_fpv"),
                        DefaultVertexFormat.POSITION_TEX_COLOR,
                        program -> fpvShader = program));
    }

    public static void renderFpvOverlay(
            GuiGraphics g,
            float timeSeconds,
            float signalNoise,
            float dangerPulse,
            float bootProgress
    ) {
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        float safeTime = lowMotion ? 0.0F : timeSeconds;
        float safeNoise = DroneFpvHudRenderer.sanitizeLowMotionSignalNoise(signalNoise, lowMotion);
        float safeDanger = DroneFpvHudRenderer.sanitizeLowMotionDangerPulse(dangerPulse, lowMotion);
        float safeBoot = lowMotion ? 1.0F : bootProgress;

        int w = g.guiWidth();
        int h = g.guiHeight();
        ShaderInstance shader = fpvShader;
        if (shader != null) {
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            try {
                shader.safeGetUniform("Time").set(safeTime);
                shader.safeGetUniform("SignalNoise").set(safeNoise);
                shader.safeGetUniform("DangerPulse").set(safeDanger);
                shader.safeGetUniform("BootProgress").set(safeBoot);
                RenderSystem.setShader(() -> shader);

                Matrix4f mat = g.pose().last().pose();
                BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                buf.addVertex(mat, 0.0F, (float) h, 0.0F).setUv(0.0F, 1.0F).setColor(255, 255, 255, 255);
                buf.addVertex(mat, (float) w, (float) h, 0.0F).setUv(1.0F, 1.0F).setColor(255, 255, 255, 255);
                buf.addVertex(mat, (float) w, 0.0F, 0.0F).setUv(1.0F, 0.0F).setColor(255, 255, 255, 255);
                buf.addVertex(mat, 0.0F, 0.0F, 0.0F).setUv(0.0F, 0.0F).setColor(255, 255, 255, 255);
                BufferUploader.drawWithShader(buf.buildOrThrow());
                return;
            } catch (Throwable ignored) {
                // Fall through to pure GuiGraphics fallback
            } finally {
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                RenderSystem.disableDepthTest();
                RenderSystem.disableBlend();
            }
        }

        // Safe GuiGraphics fallback in nocturnal obsidian & antique brass palette
        int edge = Math.max(24, h / 6);
        int topCol = ((int) (92 + safeDanger * 64) << 24) | (safeDanger > 0.2F ? 0x481014 : 0x060A14);
        g.fillGradient(0, 0, w, edge, topCol, 0x00060A14);
        g.fillGradient(0, h - edge, w, h, 0x00060A14, topCol);
        if (!lowMotion) {
            for (int y = 0; y < h; y += 4) {
                g.fill(0, y, w, y + 1, 0x10D0A658);
            }
        }
        if (safeNoise > 0.05F) {
            int staticOverlay = ((int) Math.min(185, safeNoise * 165) << 24) | 0xE6C88C;
            int bandY = (int) ((safeTime * 160.0F) % Math.max(1, h));
            g.fill(0, bandY, w, Math.min(h, bandY + 10), staticOverlay);
        }
    }
}
