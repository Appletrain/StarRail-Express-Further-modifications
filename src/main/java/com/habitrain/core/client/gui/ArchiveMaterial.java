package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Analytic PBR surfaces in archive_material.fsh illuminated by the live 3D desk lamp. */
enum ArchiveMaterial {
    WALNUT_DESK(0),
    LEATHER_BOARD(1),
    LEDGER_SPINE(2),
    BRASS_CORNER_TL(3),
    BRASS_CORNER_TR(4),
    BRASS_CORNER_BL(5),
    BRASS_CORNER_BR(6),
    LEATHER_SPINE_STRAP(7),
    BRASS_CLASP_DECO(8),
    BRASS_SPINE_CLIP(9),
    BRASS_TAB_0(10),
    BRASS_TAB_1(11),
    BRASS_TAB_2(12),
    RIBBON_BOOKMARK_ACTIVE(13),
    TICKET_IVORY_A(14),
    TICKET_IVORY_B(15),
    TICKET_BURGUNDY(16),
    TICKET_GOLD_SELECTED(17),
    LEATHER_POCKET_LIP(18),
    BRASS_CLIPBOARD_CLAMP(19),
    DOSSIER_SHEET(20),
    POSTMARK_RED(21),
    WAX_SEAL(22),
    POSTAGE_STAMP_FRAME(23),
    ITEM_CARD_DECO(24),
    COUPON_STRIP_DECO(25),
    BRASS_PLATE_BTN(26),
    BRASS_PLATE_BTN_LIT(27),
    BRASS_SQUARE_BTN(28),
    RUBBER_STAMP_FRAME(29),
    DOSSIER_FRAME_CLIP_MASK(30);

    static final int VARIANT_FAST_BIT = 0x10000;
    private static final int VARIANT_DOCKET_BIT = 0x20000;

    private final int shape;
    private static int screenW = 960;
    private static int screenH = 540;
    private static boolean lightweightMode = false;
    private static float lampX = 82.0f;
    private static float lampY = 44.0f;
    private static float lampIntensity = 1.0f;
    private static float lampWarmth = 1.0f;
    private static float beamDirX = 0.84f;
    private static float beamDirY = 0.54f;
    private static float baseDesignX = 12.0f;
    private static float baseDesignY = 61.0f;
    private static float lampDarkness = 0.0f;
    private static float fluorescenceStrength = 0.0f;
    private static float windowPhase = ArchiveLamp.STATIC_LIGHTWEIGHT_PHASE;
    private static float windowBogieSway = 0.0f;
    private static float windowLampPitch = 1.894f;
    private static int detailFluorescentRgb = 0xFF38E8D8;
    private static float screenOffsetX = 0.0f;
    private static float screenOffsetY = 0.0f;

    ArchiveMaterial(int shape) {
        this.shape = shape;
    }

    static void beginFrame(int w, int h) {
        beginFrame(w, h, false);
    }

    static void beginFrame(int w, int h, boolean lightweight) {
        screenW = Math.max(1, w);
        screenH = Math.max(1, h);
        lightweightMode = lightweight;
    }

    static boolean isLightweightMode() {
        return lightweightMode;
    }

    static void updateLampState(float lx, float ly, float intensity, float warmth) {
        updateLampState(lx, ly, intensity, warmth, beamDirX, beamDirY, baseDesignX, baseDesignY);
    }

    static void updateLampState(float lx, float ly, float intensity, float warmth,
                                float bdx, float bdy, float baseDx, float baseDy) {
        updateLampState(lx, ly, intensity, warmth, bdx, bdy, baseDx, baseDy, 0.0f, 0.0f);
    }

    static void updateLampState(float lx, float ly, float intensity, float warmth,
                                float bdx, float bdy, float baseDx, float baseDy,
                                float darkness01, float fluo01) {
        updateLampState(lx, ly, intensity, warmth, bdx, bdy, baseDx, baseDy,
                darkness01, fluo01,
                ArchiveLamp.STATIC_LIGHTWEIGHT_PHASE, 0.0f,
                ArchiveLamp.computeTrainLampPitch(screenW, screenH));
    }

    static void updateLampState(float lx, float ly, float intensity, float warmth,
                                float bdx, float bdy, float baseDx, float baseDy,
                                float darkness01, float fluo01,
                                float winPhase, float winBogieSway, float winPitch) {
        lampX = lx;
        lampY = ly;
        lampIntensity = intensity;
        lampWarmth = warmth;
        beamDirX = bdx;
        beamDirY = bdy;
        baseDesignX = baseDx;
        baseDesignY = baseDy;
        lampDarkness = darkness01;
        fluorescenceStrength = fluo01;
        windowPhase = winPhase;
        windowBogieSway = winBogieSway;
        windowLampPitch = winPitch;
    }

    static float windowPhase() {
        return windowPhase;
    }

    static float windowBogieSway() {
        return windowBogieSway;
    }

    static float windowLampPitch() {
        return windowLampPitch;
    }

    static float[] evalMoonlightFullScreen(float screenX, float screenY) {
        if (lampDarkness <= 0.001f) return new float[]{0.0f, 0.0f, 0.0f};
        return ArchiveLamp.evalTrainWindowMoonlightFull(
                screenX, screenY, screenW, screenH, windowPhase, windowBogieSway, windowLampPitch);
    }

    static float evalMoonlightScreen(float screenX, float screenY) {
        if (lampDarkness <= 0.001f) return 0.0f;
        float[] full = evalMoonlightFullScreen(screenX, screenY);
        return Math.min(1.15f, Math.max(0.0f, full[0] + 0.22f * full[1]));
    }

    static float evalMoonlightLocal(float localX, float localY) {
        return evalMoonlightScreen(localX + screenOffsetX, localY + screenOffsetY);
    }

    static void setRenderContext(int detailFluoRgb, float offX, float offY) {
        detailFluorescentRgb = detailFluoRgb;
        screenOffsetX = offX;
        screenOffsetY = offY;
    }

    static int detailFluorescentRgb() {
        return detailFluorescentRgb;
    }

    static float lampDarkness() {
        return lampDarkness;
    }

    static float fluorescenceStrength() {
        return fluorescenceStrength;
    }

    static int screenW() {
        return screenW;
    }

    static int screenH() {
        return screenH;
    }

    static float lampX() {
        return lampX;
    }

    static float lampY() {
        return lampY;
    }

    static float lampIntensity() {
        return lampIntensity;
    }

    static float lampWarmth() {
        return lampWarmth;
    }

    static float beamDirX() {
        return beamDirX;
    }

    static float beamDirY() {
        return beamDirY;
    }

    static void draw(GuiGraphics g, ArchiveMaterial shape, float x, float y, float w, float h, float alpha) {
        litVariant(g, shape, 0, x, y, w, h, 0.85f, 0.0f, alpha);
    }

    static void tinted(GuiGraphics g, ArchiveMaterial shape, float x, float y, float w, float h, int tint, float alpha) {
        paint(g, shape, 0, x, y, w, h, 0.72f, 0.0f, DecoArt.a(tint, alpha), null);
    }

    static void lit(GuiGraphics g, ArchiveMaterial shape, float x, float y, float w, float h,
                    float light, float hover, float alpha) {
        litVariant(g, shape, 0, x, y, w, h, light, hover, alpha);
    }

    static void litVariant(GuiGraphics g, ArchiveMaterial shape, int variant,
                           float x, float y, float w, float h,
                           float light, float hover, float alpha) {
        paint(g, shape, variant, x, y, w, h, light, hover, DecoArt.a(0xFFFFFFFF, alpha), null);
    }

    record DocketLight(int width, int height, float power) {
        void draw(GuiGraphics graphics, ArchiveMaterial material, float x, float y, float w, float h,
                  float fold, int tint) {
            paint(graphics, material, 0, x, y, w, h, power, fold, tint, this);
        }
    }

    private static void paint(GuiGraphics g, ArchiveMaterial material, int variant,
                              float x, float y, float w, float h,
                              float light, float hover, int tint, @Nullable DocketLight docket) {
        ShaderInstance shader = TicketShaders.archiveMaterial();
        if (shader == null || (tint >>> 24) == 0 || w <= 0 || h <= 0) return;
        int packedVariant = docket != null ? VARIANT_DOCKET_BIT
                : (variant & 0xFFFF) | (lightweightMode ? VARIANT_FAST_BIT : 0);
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShader(() -> shader);
            shader.safeGetUniform("Shape").set(material.shape);
            shader.safeGetUniform("Variant").set(packedVariant);
            shader.safeGetUniform("Bounds").set(x, y, w, h);
            shader.safeGetUniform("Scene").set((float) (docket != null ? docket.width() : screenW),
                    (float) (docket != null ? docket.height() : screenH), light, hover);
            shader.safeGetUniform("LampState").set(lampX, lampY, lampIntensity, lampWarmth);
            shader.safeGetUniform("BeamDir").set(beamDirX, beamDirY, baseDesignX, baseDesignY);
            shader.safeGetUniform("NightWindow").set(lampDarkness, windowPhase, windowBogieSway, windowLampPitch);
            Matrix4f pose = g.pose().last().pose();
            BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            buf.addVertex(pose, x, y, 0).setUv(0, 0).setColor(tint);
            buf.addVertex(pose, x, y + h, 0).setUv(0, 1).setColor(tint);
            buf.addVertex(pose, x + w, y + h, 0).setUv(1, 1).setColor(tint);
            buf.addVertex(pose, x + w, y, 0).setUv(1, 0).setColor(tint);
            BufferUploader.drawWithShader(buf.buildOrThrow());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }
}
