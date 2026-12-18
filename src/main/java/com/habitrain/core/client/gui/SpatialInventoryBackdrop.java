package com.habitrain.core.client.gui;

import com.habitrain.core.client.render.ClientRenderState;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Minecraft;
import org.joml.Vector3d;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** World pass only. The transparent ticket canvas and its hit projection never contain the sky. */
final class SpatialInventoryBackdrop implements AutoCloseable {
    // One stable light per world cell. Each layer doubles the spacing and reach.
    private static final int RANGE = 5;
    private final ByteBufferBuilder bytes = new ByteBufferBuilder(128 * 1024);
    private VertexBuffer stars;
    private TextureTarget portrait;

    void render(Matrix4fc projection, Matrix4fc view, Vec3 eye, long elapsed, float blend, float effects,
                Vector3d cameraFromEye) {
        if (blend <= 0) return;
        focus(projection, view, cameraFromEye, blend, effects, elapsed);
        try (MeshData mesh = sky(bytes, projection, view, eye, elapsed, effects)) {
            if (mesh != null) draw(mesh, projection, blend);
        } finally {
            bytes.clear();
        }
    }

    private void focus(Matrix4fc projection, Matrix4fc view, Vector3d cameraFromEye, float blend, float effects,
                       long elapsed) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        var shader = TicketShaders.portrait();
        // A shader pack may own a different depth attachment or projection.
        if (shader == null || main.getDepthTextureId() <= 0 || main.width <= 0 || main.height <= 0
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != main.frameBufferId) return;
        Matrix4f inverse = new Matrix4f(projection).mul(view).invert();
        if (!inverse.isFinite()) return;
        var previous = RenderSystem.getShader();
        int color = RenderSystem.getShaderTexture(0), depth = RenderSystem.getShaderTexture(1);
        try (var state = ClientRenderState.capture(); var targets = new FramebufferState()) {
            int w = main.width, h = main.height;
            if (portrait == null || portrait.width != w || portrait.height != h) {
                if (portrait != null) portrait.destroyBuffers();
                portrait = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            }
            portrait.bindWrite(true);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, main.getColorTextureId());
            RenderSystem.setShaderTexture(1, main.getDepthTextureId());
            shader.safeGetUniform("InverseViewProjection").set(inverse);
            shader.safeGetUniform("EyeOffset").set((float) cameraFromEye.x, (float) cameraFromEye.y, (float) cameraFromEye.z);
            shader.safeGetUniform("Strength").set(blend, effects);
            // Effect scale zero freezes the nebula, light leak and shafts, like the star twinkle.
            shader.safeGetUniform("Clock").set(effects <= .01f ? 0 : elapsed * .001f * effects, w / (float) h);
            BufferBuilder quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            quad.addVertex(-1, -1, 0).setUv(0, 0);
            quad.addVertex(1, -1, 0).setUv(1, 0);
            quad.addVertex(1, 1, 0).setUv(1, 1);
            quad.addVertex(-1, 1, 0).setUv(0, 1);
            BufferUploader.drawWithShader(quad.buildOrThrow());
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, portrait.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            RenderSystem.setShaderTexture(0, color);
            RenderSystem.setShaderTexture(1, depth);
            RenderSystem.setShader(() -> previous);
        }
    }

    private void draw(MeshData mesh, Matrix4fc projection, float blend) {
        int rgbEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try (var ignored = ClientRenderState.capture()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            RenderSystem.setShaderColor(1, 1, 1, blend);
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            if (stars == null) stars = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            stars.bind();
            stars.upload(mesh);
            stars.drawWithShader(new Matrix4f(), new Matrix4f(projection), GameRenderer.getPositionColorShader());
        } finally {
            GL20.glBlendEquationSeparate(rgbEquation, alphaEquation);
            VertexBuffer.unbind();
            GlStateManager._glBindVertexArray(vao);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
            GlStateManager._glUseProgram(program);
        }
    }

    @Override public void close() {
        if (portrait != null) {
            try (var targets = new FramebufferState()) {
                portrait.destroyBuffers();
            }
        }
        if (stars != null) stars.close();
        bytes.close();
    }

    static MeshData sky(ByteBufferBuilder bytes, Matrix4fc projection, Matrix4fc view, Vec3 eye,
                        long elapsed, float effects) {
        BufferBuilder batch = new BufferBuilder(bytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float time = effects <= .01f ? 0 : elapsed * .001f * effects;
        Vector3f pos = new Vector3f();
        for (int layer = 0; layer < 3; layer++) {
            double cell = .68 * (1 << layer);
            // Subtract in double precision before conversion, even at the world border.
            // The whole field rises slowly and sways sideways, like warm dust in lamplight.
            // Both terms are zero at time 0, so reduced motion keeps the original static field.
            double cx = eye.x / cell - .12f * (Mth.sin(time * .23f + layer) - Mth.sin(layer)),
                    cy = eye.y / cell - time * (.10f - .025f * layer), cz = eye.z / cell;
            int ix = Mth.floor(cx), iy = Mth.floor(cy), iz = Mth.floor(cz);
            for (int x = ix - RANGE; x <= ix + RANGE; x++) {
                for (int y = iy - RANGE; y <= iy + RANGE; y++) {
                    for (int z = iz - RANGE; z <= iz + RANGE; z++) {
                        int seed = x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ layer * 19937;
                        if (TicketArt.hash(seed + 7) < .38f) continue;
                        pos.set((float) (x - cx) + TicketArt.hash(seed + 1),
                                (float) (y - cy) + TicketArt.hash(seed + 2),
                                (float) (z - cz) + TicketArt.hash(seed + 3));
                        float distance = pos.length();
                        if (distance >= RANGE || distance <= 1) continue;
                        pos.mul((float) cell);
                        view.transformPosition(pos);
                        if (pos.z >= -.35f || Math.abs(pos.x * projection.m00()) > -pos.z * 1.08f
                                || Math.abs(pos.y * projection.m11()) > -pos.z * 1.08f) continue;
                        float fade = SpatialInventoryMath.smooth(distance - 1)
                                * SpatialInventoryMath.smooth(RANGE - distance);
                        float phase = TicketArt.hash(seed + 4) * Mth.TWO_PI;
                        float strength = TicketArt.hash(seed + 5);
                        float pulse = .78f + .22f * Mth.sin(phase + time * (.65f + strength));
                        float nx = pos.x * projection.m00() / -pos.z;
                        float ny = pos.y * projection.m11() / -pos.z;
                        float edge = Math.max(Math.abs(nx + .1f), Math.abs(ny));
                        // Leave the face and shoulders clear of foreground dust.
                        float portrait = SpatialInventoryMath.smooth((Math.abs(nx + .54f) - .14f) * 7);
                        float light = fade * pulse * (.32f + .64f * strength) * portrait
                                * (1 - .7f * SpatialInventoryMath.smooth((edge - .68f) * 3));
                        if (light < .015f) continue;
                        boolean gold = TicketArt.hash(seed + 6) < .55f;
                        int tint = gold ? 0xFFFFAB43 : 0xFF94D5FF;
                        float radius = (float) cell * (.004f + .007f * strength) / (1 + .24f * layer);
                        glow(batch, pos, radius * 5f, RailArt.a(tint, light * .19f));
                        glow(batch, pos, radius, RailArt.a(GuiGeo.lerpColor(tint, 0xFFFFFFFF, gold ? .15f : .42f), light));
                    }
                }
            }
        }
        return batch.build();
    }

    // Camera-facing discs keep their physical size and depth as the camera pulls back.
    private static void glow(BufferBuilder batch, Vector3f p, float radius, int color) {
        int clear = color & 0xFFFFFF;
        float x = radius, y = 0;
        for (int i = 1; i <= 8; i++) {
            float angle = i * (Mth.PI / 4);
            batch.addVertex(p.x, p.y, p.z).setColor(color);
            batch.addVertex(p.x + x, p.y + y, p.z).setColor(clear);
            x = radius * Mth.cos(angle);
            y = radius * Mth.sin(angle);
            batch.addVertex(p.x + x, p.y + y, p.z).setColor(clear);
        }
    }
}
