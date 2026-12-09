package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * High-DPI PBR-baked texture registry, Nine-Slice batch renderer, and real-time
 * directional incandescent desk-lamp lighting evaluator for {@link AppleRoleArchiveScreen}.
 *
 * <p>All textures live under {@code textures/gui/role_archive/} (standalone GUI textures with
 * {@code blur=true, clamp=true} metadata), so they render at full physical framebuffer resolution
 * (1080p/2K/4K) regardless of Minecraft GUI scale while having zero impact on {@code blocks.png-atlas}
 * mipmap levels.</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveAssets {

    static final ResourceLocation WALNUT_DESK = tex("walnut_desk_lit");
    static final ResourceLocation BRASS_LAMP = tex("brass_desk_lamp");

    static final ResourceLocation LEATHER_BOARD = tex("leather_board");
    static final ResourceLocation LEDGER_SPINE = tex("ledger_spine");
    static final ResourceLocation BRASS_CORNER_TL = tex("brass_corner_tl");
    static final ResourceLocation BRASS_CORNER_TR = tex("brass_corner_tr");
    static final ResourceLocation BRASS_CORNER_BL = tex("brass_corner_bl");
    static final ResourceLocation BRASS_CORNER_BR = tex("brass_corner_br");

    static final ResourceLocation LEATHER_SPINE_STRAP = tex("leather_spine_strap");
    static final ResourceLocation BRASS_CLASP_DECO = tex("brass_clasp_deco");
    static final ResourceLocation BRASS_SPINE_CLIP = tex("brass_spine_clip");
    static final ResourceLocation BRASS_TAB_0 = tex("brass_tab_0");
    static final ResourceLocation BRASS_TAB_1 = tex("brass_tab_1");
    static final ResourceLocation BRASS_TAB_2 = tex("brass_tab_2");
    static final ResourceLocation RIBBON_BOOKMARK_ACTIVE = tex("ribbon_bookmark_active");

    static final ResourceLocation TICKET_IVORY_A = tex("ticket_ivory_a");
    static final ResourceLocation TICKET_IVORY_B = tex("ticket_ivory_b");
    static final ResourceLocation TICKET_BURGUNDY = tex("ticket_burgundy");
    static final ResourceLocation TICKET_GOLD_SELECTED = tex("ticket_gold_selected");
    static final ResourceLocation LEATHER_POCKET_LIP = tex("leather_pocket_lip");

    static final ResourceLocation BRASS_CLIPBOARD_CLAMP = tex("brass_clipboard_clamp");
    static final ResourceLocation DOSSIER_SHEET = tex("dossier_sheet");
    static final ResourceLocation POSTMARK_RED = tex("postmark_red");
    static final ResourceLocation WAX_SEAL = tex("wax_seal");
    static final ResourceLocation POSTAGE_STAMP_FRAME = tex("postage_stamp_frame");
    static final ResourceLocation ITEM_CARD_DECO = tex("item_card_deco");
    static final ResourceLocation COUPON_STRIP_DECO = tex("coupon_strip_deco");

    static final ResourceLocation BRASS_PLATE_BTN = tex("brass_plate_btn");
    static final ResourceLocation BRASS_PLATE_BTN_LIT = tex("brass_plate_btn_lit");
    static final ResourceLocation BRASS_SQUARE_BTN = tex("brass_square_btn");
    static final ResourceLocation RUBBER_STAMP_FRAME = tex("rubber_stamp_frame");

    /** Current frame screen dimensions for spatial top-left lamp falloff evaluation. */
    private static float frameW = 640.0f;
    private static float frameH = 360.0f;
    private static float lampOriginX = 36.0f;
    private static float lampOriginY = 24.0f;
    private static float lampBeamDirX = 0.84f;
    private static float lampBeamDirY = 0.54f;

    private RoleArchiveAssets() {
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(HabiTrainCore.MOD_ID,
                "textures/gui/role_archive/" + name + ".png");
    }

    static ResourceLocation brassTab(int index) {
        return switch (Math.floorMod(index, 3)) {
            case 0 -> BRASS_TAB_0;
            case 1 -> BRASS_TAB_1;
            default -> BRASS_TAB_2;
        };
    }

    static void beginFrameLighting(int screenW, int screenH) {
        frameW = Math.max(160.0f, screenW);
        frameH = Math.max(120.0f, screenH);
        float scale = RoleArchiveBackdrop.photoScale(screenW, screenH);
        lampOriginX = 92.0f * scale;
        lampOriginY = 44.0f * scale;
        lampBeamDirX = 0.84f;
        lampBeamDirY = 0.54f;
    }

    static void beginFrameLighting(int screenW, int screenH, float liveLampX, float liveLampY, float dirX, float dirY) {
        frameW = Math.max(160.0f, screenW);
        frameH = Math.max(120.0f, screenH);
        lampOriginX = liveLampX;
        lampOriginY = liveLampY;
        lampBeamDirX = dirX;
        lampBeamDirY = dirY;
    }

    /**
     * Evaluates physical warm incandescent desk-lamp vertex modulation at screen coordinates {@code (sx, sy)}.
     * Elements inside the 70%-screen-coverage directional spotlight receive warm golden-amber illumination,
     * falling off smoothly toward deep warm cabinet tones at the far corners.
     */
    static int lampVertexColor(float sx, float sy, float strength, float hoverBoost, float alpha) {
        int a = Math.round(255.0f * Mth.clamp(alpha, 0.0f, 1.0f));
        if (a <= 0) return 0;
        float lamp = ArchiveLamp.evalBeamField(
                sx, sy, lampOriginX, lampOriginY, lampBeamDirX, lampBeamDirY,
                Math.round(frameW), Math.round(frameH));

        float warmR = Mth.lerp(strength, 1.0f, 0.82f + 0.23f * lamp) + hoverBoost * 0.08f;
        float warmG = Mth.lerp(strength, 1.0f, 0.80f + 0.21f * lamp) + hoverBoost * 0.07f;
        float warmB = Mth.lerp(strength, 1.0f, 0.77f + 0.19f * lamp) + hoverBoost * 0.05f;

        int r = Mth.clamp(Math.round(255.0f * warmR), 0, 255);
        int g = Mth.clamp(Math.round(255.0f * warmG), 0, 255);
        int b = Mth.clamp(Math.round(255.0f * warmB), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    static int tintWithLamp(int baseRgb, float sx, float sy, float strength, float alpha) {
        int lampCol = lampVertexColor(sx, sy, strength, 0.0f, alpha);
        int a = (lampCol >>> 24) & 0xFF;
        int lr = (lampCol >>> 16) & 0xFF;
        int lg = (lampCol >>> 8) & 0xFF;
        int lb = lampCol & 0xFF;

        int br = (baseRgb >>> 16) & 0xFF;
        int bg = (baseRgb >>> 8) & 0xFF;
        int bb = baseRgb & 0xFF;

        int r = Mth.clamp((br * lr) / 255, 0, 255);
        int g = Mth.clamp((bg * lg) / 255, 0, 255);
        int b = Mth.clamp((bb * lb) / 255, 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    static void blit(GuiGraphics g, ResourceLocation tex,
                     float x, float y, float w, float h, float alpha) {
        int col = DecoArt.a(0xFFFFFFFF, alpha);
        blitColored(g, tex, x, y, x + w, y + h, 0.0f, 0.0f, 1.0f, 1.0f, col, col, col, col);
    }

    static void blitTinted(GuiGraphics g, ResourceLocation tex,
                           float x, float y, float w, float h, int rgb, float alpha) {
        int col = DecoArt.a(0xFF000000 | (rgb & 0x00FFFFFF), alpha);
        blitColored(g, tex, x, y, x + w, y + h, 0.0f, 0.0f, 1.0f, 1.0f, col, col, col, col);
    }

    /** Draws a textured quad modulated across all 4 corners by the top-left brass desk lamp's warm falloff. */
    static void blitLit(GuiGraphics g, ResourceLocation tex,
                        float x, float y, float w, float h,
                        float lightStrength, float hoverBoost, float alpha) {
        if (alpha <= 0.004f || w <= 0.5f || h <= 0.5f) return;
        float x1 = x + w;
        float y1 = y + h;
        int cTL = lampVertexColor(x, y, lightStrength, hoverBoost, alpha);
        int cTR = lampVertexColor(x1, y, lightStrength, hoverBoost, alpha);
        int cBL = lampVertexColor(x, y1, lightStrength, hoverBoost, alpha);
        int cBR = lampVertexColor(x1, y1, lightStrength, hoverBoost, alpha);
        blitColored(g, tex, x, y, x1, y1, 0.0f, 0.0f, 1.0f, 1.0f, cTL, cTR, cBL, cBR);
    }

    static void blitColored(GuiGraphics g, ResourceLocation tex,
                            float x0, float y0, float x1, float y1,
                            float u0, float v0, float u1, float v1,
                            int cTL, int cTR, int cBL, int cBR) {
        if (((cTL | cTR | cBL | cBR) >>> 24) == 0 || x1 <= x0 || y1 <= y0) return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShaderTexture(0, tex);
        ensureLinearClamp();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        try {
            Matrix4f pose = g.pose().last().pose();
            BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            buf.addVertex(pose, x0, y0, 0.0f).setUv(u0, v0).setColor(cTL);
            buf.addVertex(pose, x0, y1, 0.0f).setUv(u0, v1).setColor(cBL);
            buf.addVertex(pose, x1, y1, 0.0f).setUv(u1, v1).setColor(cBR);
            buf.addVertex(pose, x1, y0, 0.0f).setUv(u1, v0).setColor(cTR);
            MeshData mesh = buf.build();
            if (mesh != null) {
                BufferUploader.drawWithShader(mesh);
            }
        } finally {
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    /**
     * Batched Nine-Slice textured renderer with spatial 4-corner warm lamp lighting interpolation.
     * Preserves crisp 1:1 corner stitches, bevels, rivets, and Art Deco Greek-key labyrinths across any aspect ratio.
     */
    static void blitNineSliceLit(GuiGraphics g, ResourceLocation tex,
                                 int texW, int texH,
                                 int slL, int slT, int slR, int slB,
                                 float borderL, float borderT, float borderR, float borderB,
                                 float x, float y, float w, float h,
                                 float lightStrength, float hoverBoost, float alpha) {
        if (alpha <= 0.004f || w <= 1.0f || h <= 1.0f) return;
        float maxHoriz = borderL + borderR;
        if (maxHoriz > w) {
            float k = w / Math.max(1e-4f, maxHoriz);
            borderL *= k;
            borderR *= k;
        }
        float maxVert = borderT + borderB;
        if (maxVert > h) {
            float k = h / Math.max(1e-4f, maxVert);
            borderT *= k;
            borderB *= k;
        }

        float[] xs = {x, x + borderL, x + w - borderR, x + w};
        float[] ys = {y, y + borderT, y + h - borderB, y + h};
        float[] us = {0.0f, slL / (float) texW, (texW - slR) / (float) texW, 1.0f};
        float[] vs = {0.0f, slT / (float) texH, (texH - slB) / (float) texH, 1.0f};

        int[][] cols = new int[4][4];
        for (int iy = 0; iy < 4; iy++) {
            for (int ix = 0; ix < 4; ix++) {
                cols[iy][ix] = lampVertexColor(xs[ix], ys[iy], lightStrength, hoverBoost, alpha);
            }
        }

        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.setShaderTexture(0, tex);
        ensureLinearClamp();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        try {
            Matrix4f pose = g.pose().last().pose();
            BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            boolean any = false;
            for (int iy = 0; iy < 3; iy++) {
                float y0 = ys[iy];
                float y1 = ys[iy + 1];
                if (y1 - y0 <= 0.01f) continue;
                for (int ix = 0; ix < 3; ix++) {
                    float x0 = xs[ix];
                    float x1 = xs[ix + 1];
                    if (x1 - x0 <= 0.01f) continue;
                    any = true;
                    buf.addVertex(pose, x0, y0, 0.0f).setUv(us[ix], vs[iy]).setColor(cols[iy][ix]);
                    buf.addVertex(pose, x0, y1, 0.0f).setUv(us[ix], vs[iy + 1]).setColor(cols[iy + 1][ix]);
                    buf.addVertex(pose, x1, y1, 0.0f).setUv(us[ix + 1], vs[iy + 1]).setColor(cols[iy + 1][ix + 1]);
                    buf.addVertex(pose, x1, y0, 0.0f).setUv(us[ix + 1], vs[iy]).setColor(cols[iy][ix + 1]);
                }
            }
            if (any) {
                MeshData mesh = buf.build();
                if (mesh != null) {
                    BufferUploader.drawWithShader(mesh);
                }
            }
        } finally {
            RenderSystem.enableCull();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    /** Subtle brushed-brass specular glint band on hovered or active metallic hardware. */
    static void renderBrassSpecularGlint(GuiGraphics g, float x, float y, float w, float h,
                                         float intensity, float alpha) {
        if (intensity <= 0.01f || alpha <= 0.01f || w <= 4.0f || h <= 4.0f) return;
        GuiGeo glow = GuiGeo.glow(g);
        glow.softGlow(x + w * 0.34f, y + h * 0.32f, w * 0.52f, h * 0.55f,
                0xFFFFE6AE, Math.round(34 * intensity * alpha));
        glow.end();
    }

    private static void ensureLinearClamp() {
        int texId = RenderSystem.getShaderTexture(0);
        if (texId > 0) {
            GlStateManager._bindTexture(texId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        }
    }
}
