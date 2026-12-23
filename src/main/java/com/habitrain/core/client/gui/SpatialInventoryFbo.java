package com.habitrain.core.client.gui;

import com.habitrain.core.client.render.ClientRenderState;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.wifi.utils.client.betterrender.OptimizedTextRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

import static com.habitrain.core.client.gui.SpatialInventoryMath.*;

/** Render-thread only. The main window and its GUI scale never change during capture. */
public final class SpatialInventoryFbo {
    private TextureTarget target;
    private static int captureScale;

    static int captureScale() { return captureScale; }

    /** Separate pose and scissor stacks isolate even a failed extension draw. */
    public static final class Canvas extends GuiGraphics {
        private final Deque<ScreenRectangle> clips = new ArrayDeque<>();
        private final Point hit;
        private Renderer cursor;

        @FunctionalInterface
        public interface Renderer {
            void render(GuiGraphics graphics, int mx, int my);
        }

        private Canvas(GuiGraphics parent, Point hit) {
            super(Minecraft.getInstance(), parent.bufferSource());
            this.hit = hit;
        }

        public int mouseX() { return hit.ix(); }
        public int mouseY() { return hit.iy(); }
        public void deferCursor(Renderer draw) { cursor = draw; }

        @Override public int guiWidth() { return WIDTH; }
        @Override public int guiHeight() { return HEIGHT; }

        @Override public void enableScissor(int x1, int y1, int x2, int y2) {
            ScreenRectangle box = new ScreenRectangle(x1, y1, x2 - x1, y2 - y1);
            if (!clips.isEmpty()) box = clips.peek().intersection(box);
            clips.push(box == null ? ScreenRectangle.empty() : box);
            applyClip();
        }

        @Override public void disableScissor() {
            clips.pop();
            applyClip();
        }

        @Override public boolean containsPointInScissor(int x, int y) {
            return clips.isEmpty() || clips.peek().containsPoint(x, y);
        }

        private void applyClip() {
            flush();
            ScreenRectangle clip = clips.peek();
            if (clip == null) RenderSystem.disableScissor();
            else RenderSystem.enableScissor(clip.left() * captureScale, (HEIGHT - clip.bottom()) * captureScale,
                    clip.width() * captureScale, clip.height() * captureScale);
        }
    }

    void render(GuiGraphics parent, Panel panel, float alpha, float shadowWeight, Point hit, int mx, int my,
                Consumer<Canvas> draw) {
        Minecraft mc = Minecraft.getInstance();
        var win = mc.getWindow();
        int scale = pixelScale(win.getWidth(), win.getHeight(), RenderSystem.maxSupportedTextureSize());
        Canvas canvas = new Canvas(parent, hit);
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting = RenderSystem.getVertexSorting();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int[] box = new int[4];
        if (scissor) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
        int rgbEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        var stack = RenderSystem.getModelViewStack();
        float[] clear = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clear);
        try (ClientRenderState state = ClientRenderState.capture()) {
            stack.pushMatrix();
            try {
                // SRE normally ends its HUD batch before Screen.render. endFrame is idempotent
                // and drains any outstanding work while the original target is still bound.
                OptimizedTextRenderer.INSTANCE.endFrame();
                parent.flush();
                // Restore the actual caller (normally Minecraft's main target, possibly
                // a shader-managed framebuffer) and its exact viewport before compositing.
                try (FramebufferState framebuffer = new FramebufferState()) {
                    RenderSystem.disableScissor();
                    RenderSystem.depthMask(true);
                    RenderSystem.enableDepthTest();
                    if (target == null || target.width != WIDTH * scale || target.height != HEIGHT * scale) {
                        release();
                        target = new TextureTarget(WIDTH * scale, HEIGHT * scale, true, Minecraft.ON_OSX);
                        target.setClearColor(0, 0, 0, 0);
                        target.setFilterMode(GL11.GL_LINEAR);
                    }
                    target.clear(Minecraft.ON_OSX);
                    target.bindWrite(true);
                    RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, WIDTH, HEIGHT, 0, 1000, 21000),
                            VertexSorting.ORTHOGRAPHIC_Z);
                    stack.identity().translate(0, 0, -11000);
                    RenderSystem.applyModelViewMatrix();
                    // Vanilla defaultBlendFunc replaces destination alpha. Keep opaque paper
                    // opaque under thin ink, foil, light and translucent decoration passes.
                    GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_MAX);
                    captureScale = scale;
                    try {
                        draw.accept(canvas);
                    } finally {
                        canvas.flush();
                    }
                }
                captureScale = 0;
                GL20.glBlendEquationSeparate(rgbEquation, alphaEquation);
                RenderSystem.disableScissor();
                // Composite after the world shader pass, independent of world depth.
                stack.set(panel.modelView);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(panel.projection, VertexSorting.DISTANCE_TO_ORIGIN);
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, target.getColorTextureId());
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.disableCull();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                float sw = Math.clamp(shadowWeight, 0f, 1f);
                if (sw > 0.01f) {
                    quad(Math.round(6 * sw), Math.round(9 * sw), Math.round(alpha * sw * 42) << 24);
                    quad(Math.round(3 * sw), Math.round(5 * sw), Math.round(alpha * sw * 62) << 24);
                }
                quad(0, 0, Math.round(alpha * 255) * 0x01010101);
            } finally {
                captureScale = 0;
                GL20.glBlendEquationSeparate(rgbEquation, alphaEquation);
                RenderSystem.clearColor(clear[0], clear[1], clear[2], clear[3]);
                if (scissor) RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
                else RenderSystem.disableScissor();
                stack.popMatrix();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(projection, sorting);
                RenderSystem.setShaderTexture(0, texture);
                RenderSystem.setShader(() -> shader);
            }
        }
        if (canvas.cursor != null) canvas.cursor.render(parent, mx, my);
    }

    private static void quad(int x, int y, int color) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        b.addVertex(x, y, 0).setUv(0, 1).setColor(color);
        b.addVertex(x, y + HEIGHT, 0).setUv(0, 0).setColor(color);
        b.addVertex(x + WIDTH, y + HEIGHT, 0).setUv(1, 0).setColor(color);
        b.addVertex(x + WIDTH, y, 0).setUv(1, 1).setColor(color);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    void release() {
        if (target == null) return;
        TextureTarget old = target;
        target = null;
        try (FramebufferState ignored = new FramebufferState()) {
            old.destroyBuffers();
        }
    }
}
