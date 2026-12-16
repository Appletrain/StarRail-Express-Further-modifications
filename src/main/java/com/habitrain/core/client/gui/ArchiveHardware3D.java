package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

/**
 * Procedural 3D articulated Orient cast- &amp; stamped-brass hardware models for {@link AppleRoleArchiveScreen}.
 *
 * <p>All hardware pieces are true 3D multi-facet meshes ({@code DefaultVertexFormat.BLOCK}) shaded by
 * {@code archive_lamp.fsh} against the live 3D incandescent desk lamp, enabling real mechanical 3D animations
 * (hinged clipboard jaw clamping, unlatching stepped spine clasp, sliding/tilting pierced brass index tabs)
 * that static 2D textures cannot produce.</p>
 */
final class ArchiveHardware3D {

    private static VertexBuffer clampBackMesh;
    private static VertexBuffer clampJawMesh;
    private static VertexBuffer cornerMesh;
    private static VertexBuffer spineClipMesh;
    private static VertexBuffer steppedClaspMesh;
    private static final VertexBuffer[] bookmarkMeshes = new VertexBuffer[5];
    private static VertexBuffer plateBtnMesh;

    private static final Matrix4f ScratchMV = new Matrix4f();
    private static final Matrix4f ScratchPart = new Matrix4f();
    private static final Matrix4f ScratchInvPose = new Matrix4f();
    private static final Vector4f ScratchVec4 = new Vector4f();

    private static int cursorX = 480;
    private static int cursorY = 270;

    // Frame-scoped monotonic depth band allocator: eliminates 50~60 full-screen glClear(GL_DEPTH_BUFFER_BIT) per frame
    private static boolean frameDepthManaged = false;
    private static float nextDepthBase = 120.0f;
    private static int lastFrameDepthClearCount = 0;
    private static int currentFrameDepthClears = 0;

    private ArchiveHardware3D() {
    }

    static void updateCursor(int mx, int my) {
        cursorX = mx;
        cursorY = my;
    }

    static void beginFrame3D() {
        currentFrameDepthClears = 0;
        clearDepthBufferNow();
        frameDepthManaged = true;
        nextDepthBase = -2400.0f;
    }

    static void clearDepthBarrier() {
        clearDepthBufferNow();
        nextDepthBase = -2400.0f;
    }

    static void endFrame3D() {
        frameDepthManaged = false;
        RenderSystem.disableDepthTest();
        lastFrameDepthClearCount = currentFrameDepthClears;
    }

    static boolean isFrameDepthManaged() {
        return frameDepthManaged;
    }

    static float allocateDepthBand(float bandSpan) {
        if (!frameDepthManaged) {
            return 160.0f;
        }
        float safeSpan = Math.max(36.0f, bandSpan);
        if (nextDepthBase + safeSpan > 8500.0f) {
            clearDepthBarrier();
        }
        float center = nextDepthBase + safeSpan * 0.5f;
        nextDepthBase += safeSpan + 2.0f;
        return center;
    }

    static int lastFrameDepthClearCount() {
        return lastFrameDepthClearCount;
    }

    private static void clearDepthBufferNow() {
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        currentFrameDepthClears++;
    }

    /**
     * Pure deterministic jaw-open angle (in degrees) during dossier role switch or clamp click (0..1 progress):
     * Stage 1 [0.00, 0.36]: lifts &amp; opens jaw up to 15.0 deg;
     * Stage 2 (0.36, 0.48]: holds open while dossier text fades/switches;
     * Stage 3 (0.48, 1.00]: snaps firmly closed back onto the incoming text.
     */
    static float computeClipboardJawAngleDeg(float switchProgress01) {
        float t = Mth.clamp(switchProgress01, 0.0f, 1.0f);
        if (t >= 1.0f || t <= 0.0f) return 0.0f;
        if (t < 0.36f) {
            return 25.0f * DecoArt.easeOutCubic(t / 0.36f);
        }
        if (t < 0.48f) {
            float dwellT = (t - 0.36f) / 0.12f;
            return Mth.lerp(dwellT, 25.0f, 23.8f);
        }
        float closeT = (t - 0.48f) / 0.52f;
        float settle = 1.0f - DecoArt.easeInOutCubic(closeT);
        return Math.max(0.0f, 23.8f * settle);
    }

    /** Pure helper returning the screen/world Y of the highest radiating fan tip of the 3D brass clipboard clamp. */
    static float clipboardClampTopY(float sheetTopY, float clampW) {
        float drawW = clampW * 1.16f;
        float drawH = drawW * 0.50f;
        float hingeY = sheetTopY - drawH * 0.08f;
        return hingeY - drawH * 0.45f;
    }

    static void closeShared() {
        clampBackMesh = closeVbo(clampBackMesh);
        clampJawMesh = closeVbo(clampJawMesh);
        cornerMesh = closeVbo(cornerMesh);
        spineClipMesh = closeVbo(spineClipMesh);
        steppedClaspMesh = closeVbo(steppedClaspMesh);
        for (int i = 0; i < bookmarkMeshes.length; i++) {
            bookmarkMeshes[i] = closeVbo(bookmarkMeshes[i]);
        }
        plateBtnMesh = closeVbo(plateBtnMesh);
    }

    private static VertexBuffer closeVbo(VertexBuffer vbo) {
        if (vbo != null) {
            vbo.close();
        }
        return null;
    }

    // ==================== 1. Articulated 5-Stepped Art Deco Cast-Brass Clipboard Clamp ====================

    static void drawClipboardClamp(GuiGraphics g, float cx, float sheetTopY, float clampW,
                                   float switchProgress01, float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || clampW <= 18.0f) return;
        if (clampBackMesh == null) clampBackMesh = buildClampBackMesh();
        if (clampJawMesh == null) clampJawMesh = buildClampJawAndFanMesh();

        float drawW = clampW * 1.16f;
        float drawH = drawW * 0.50f;
        float hingeY = sheetTopY - drawH * 0.08f;
        float jawAngleDeg = computeClipboardJawAngleDeg(switchProgress01) + hover * 3.2f;
        float liftRatio = Mth.clamp(jawAngleDeg / 25.0f, 0.0f, 1.15f);

        // Dynamic cast shadow on the cotton-rag dossier paper: detaches & softens downward when the jaw lifts open!
        GuiGeo sh = GuiGeo.begin(g);
        float jawHalfW = drawW * 0.465f;
        float shadowDrop = liftRatio * 2.4f;
        float jawBotY = hingeY + drawH * 0.23f;
        sh.rectV(cx - jawHalfW + 1.8f + liftRatio * 1.2f,
                hingeY + drawH * 0.12f + shadowDrop * 0.45f,
                cx + jawHalfW + 1.8f + liftRatio * 1.6f,
                jawBotY + 3.6f + shadowDrop * 0.70f,
                DecoArt.a(0xFF0A0603, (0.38f - 0.18f * liftRatio) * alpha),
                DecoArt.a(0xFF0A0603, 0.0f));
        sh.disc(cx + 1.5f, hingeY - drawH * 0.10f, drawW * 0.34f, drawH * 0.36f,
                DecoArt.a(0xFF070402, 0.30f * alpha), DecoArt.a(0xFF070402, 0.0f));
        sh.end();

        beginHardware3D(g, shader, cx, hingeY, hover, alpha, 16.0f);
        try {
            Matrix4f proj = RenderSystem.getProjectionMatrix();

            // Fixed back anchor plate, coiled torsion spring loops & twin turned hinge pins
            // (recessed at z = -1.6f so the stationary plate never pokes through the upper fan root when the jaw tilts open)
            ScratchPart.identity()
                    .translate(cx, hingeY, -1.6f)
                    .scale(drawW, drawH, 1.0f);
            drawVbo(clampBackMesh, ScratchMV, proj, shader, ScratchPart);

            // Articulated gripping jaw + 5 radiating Art Deco fan flutes:
            // Stage 1 lifts the jaw upward (-Y) & tilts it up (+rotateX) into the light so opening is unmistakable in orthographic GUI!
            ScratchPart.identity()
                    .translate(cx, hingeY - liftRatio * drawH * 0.075f, 1.2f + liftRatio * 1.6f)
                    .rotateX((float) Math.toRadians(jawAngleDeg))
                    .scale(drawW, drawH, 1.0f);
            drawVbo(clampJawMesh, ScratchMV, proj, shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    // ==================== 2. 4x Mitred Cast-Brass L-Corner Brackets ====================

    static void drawCornerBracket(GuiGraphics g, int cornerIdx, float x, float y, float size, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || size <= 4.0f) return;
        if (cornerMesh == null) cornerMesh = buildCornerBracketMesh();

        boolean right = (cornerIdx == 1 || cornerIdx == 3);
        boolean bottom = (cornerIdx == 2 || cornerIdx == 3);

        // Subtle directional drop shadow onto the walnut desk / leather edge
        GuiGeo sh = GuiGeo.begin(g);
        sh.rect(x + 1.4f, y + 1.8f, x + size + 1.8f, y + size * 0.28f + 1.8f,
                DecoArt.a(0xFF060301, (bottom ? 0.32f : 0.18f) * alpha));
        sh.rect(x + 1.4f, y + 1.8f, x + size * 0.28f + 1.8f, y + size + 1.8f,
                DecoArt.a(0xFF060301, (right ? 0.32f : 0.18f) * alpha));
        sh.end();

        beginHardware3D(g, shader, x + size * 0.5f, y + size * 0.5f, 0.0f, alpha, 8.0f);
        try {
            float ox = right ? (x + size) : x;
            float oy = bottom ? (y + size) : y;
            float sx = right ? -size : size;
            float sy = bottom ? -size : size;
            ScratchPart.identity().translate(ox, oy, 0.0f).scale(sx, sy, 1.0f);
            drawVbo(cornerMesh, ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    // ==================== 3. 2-Rivet Curved Spring-Brass Vertical Spine Clip ====================

    static void drawSpineClip(GuiGraphics g, float x, float y, float w, float h, float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || w <= 2.0f || h <= 4.0f) return;
        if (spineClipMesh == null) spineClipMesh = buildSpineClipMesh();

        GuiGeo sh = GuiGeo.begin(g);
        sh.rect(x + 1.2f, y + 1.6f, x + w + 2.0f, y + h + 2.2f, DecoArt.a(0xFF050302, 0.38f * alpha));
        sh.end();

        beginHardware3D(g, shader, x + w * 0.5f, y + h * 0.5f, hover, alpha, 8.0f);
        try {
            ScratchPart.identity()
                    .translate(x, y, hover * 0.8f)
                    .scale(w, h, 1.0f);
            drawVbo(spineClipMesh, ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    // ==================== 4. 3-Stepped Art Deco Hinged Triangular Leather-Flap Clasp ====================

    static void drawSteppedClasp(GuiGraphics g, float x, float y, float w, float h,
                                 float unlatchProgress01, float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || w <= 3.0f || h <= 4.0f) return;
        if (steppedClaspMesh == null) steppedClaspMesh = buildSteppedClaspMesh();

        float openDeg = Mth.sin(Mth.clamp(unlatchProgress01, 0.0f, 1.0f) * Mth.PI) * 26.0f + hover * 7.5f;

        GuiGeo sh = GuiGeo.begin(g);
        float shSpread = 1.6f + openDeg * 0.08f;
        sh.tri(x + 0.5f, y + 1.5f, DecoArt.a(0xFF050301, 0.42f * alpha),
                x + w + shSpread, y + h * 0.5f + shSpread, DecoArt.a(0xFF050301, 0.34f * alpha),
                x + 0.5f, y + h + shSpread, DecoArt.a(0xFF050301, 0.42f * alpha));
        sh.end();

        beginHardware3D(g, shader, x + w * 0.5f, y + h * 0.5f, hover, alpha, 10.0f);
        try {
            // Hinged along its left vertical mounting edge (x) so unlatching lifts the stepped point in 3D
            ScratchPart.identity()
                    .translate(x, y + h * 0.5f, 0.5f)
                    .rotateY((float) Math.toRadians(-openDeg))
                    .scale(w, h, 1.0f);
            drawVbo(steppedClaspMesh, ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    // ==================== 5. 5 Distinct Stamped & Pierced Vintage Brass Index Tabs ====================

    static void drawBookmarkTab(GuiGraphics g, int index, float x, float y, float w, float h,
                                float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || w <= 4.0f || h <= 4.0f) return;
        int variant = Math.floorMod(index, bookmarkMeshes.length);
        if (bookmarkMeshes[variant] == null) {
            bookmarkMeshes[variant] = buildBookmarkTabMesh(variant);
        }

        float slideX = -hover * 2.4f;
        float tiltRad = (float) Math.toRadians(hover * 6.0f);

        // Soft drop shadow cast onto the walnut desk to the bottom-right of the protruding brass tab
        GuiGeo sh = GuiGeo.begin(g);
        sh.rect(x + slideX + 2.0f, y + 1.8f + hover * 0.7f, x + w, y + h + 2.4f + hover * 0.9f,
                DecoArt.a(0xFF070402, (0.36f - hover * 0.06f) * alpha));
        sh.end();

        beginHardware3D(g, shader, x + w * 0.5f, y + h * 0.5f, hover, alpha, 8.0f);
        try {
            // Pivot at right attachment edge (x + w) where the tab tucks under the Morocco leather board
            ScratchPart.identity()
                    .translate(x + w + slideX, y + h * 0.5f, hover * 1.4f)
                    .rotateY(tiltRad)
                    .translate(-w, -h * 0.5f, 0.0f)
                    .scale(w, h, 1.0f);
            drawVbo(bookmarkMeshes[variant], ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    /**
     * Protruding right-edge 3D stamped &amp; pierced brass section bookmark tab attached to the right margin of the dossier scroll.
     */
    static void drawRightBookmarkTab(GuiGraphics g, int index, float x, float y, float w, float h,
                                     float extendRightPx, float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || w <= 4.0f || h <= 4.0f) return;
        int variant = Math.floorMod(index, bookmarkMeshes.length);
        if (bookmarkMeshes[variant] == null) {
            bookmarkMeshes[variant] = buildBookmarkTabMesh(variant);
        }

        float slideX = extendRightPx + hover * 2.2f;
        float tiltRad = (float) Math.toRadians(-hover * 5.5f);

        // Soft directional shadow cast onto the dark-blue leather rim & walnut desk beneath the protruding tab
        GuiGeo sh = GuiGeo.begin(g);
        sh.rect(x + 1.5f, y + 1.8f + hover * 0.6f, x + w + slideX + 2.2f, y + h + 2.5f + hover * 0.8f,
                DecoArt.a(0xFF060301, (0.36f - hover * 0.05f) * alpha));
        sh.end();

        beginHardware3D(g, shader, x + w * 0.5f, y + h * 0.5f, hover, alpha, 8.0f);
        try {
            // Pivot at left tuck-in edge (x) where the tab slips beneath the cotton-rag dossier sheet, mirrored along +X
            ScratchPart.identity()
                    .translate(x + slideX, y + h * 0.5f, hover * 1.3f)
                    .rotateY(tiltRad)
                    .translate(w, -h * 0.5f, 0.0f)
                    .scale(-w, h, 1.0f);
            drawVbo(bookmarkMeshes[variant], ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }
    }

    // ==================== 6. Cast-Brass Bevelled Plate Button ====================

    static void drawBrassButton3D(GuiGraphics g, float x, float y, float w, float h,
                                  boolean primary, float hover, float alpha) {
        ShaderInstance shader = TicketShaders.archiveLamp();
        if (shader == null || alpha <= 0.01f || w <= 3.0f || h <= 3.0f) return;
        if (plateBtnMesh == null) plateBtnMesh = buildPlateButtonMesh();

        float outerCut = Math.min(2.4f, Math.min(w, h) * 0.22f);
        GuiGeo bg = GuiGeo.begin(g);
        NocturnalMotion.drawMiteredChamferFill(bg, x + 1.0f, y + 1.4f, w + 0.4f, h + 0.4f, outerCut,
                DecoArt.a(0xFF050301, 0.34f * alpha), DecoArt.a(0xFF030201, 0.40f * alpha));
        bg.end();

        beginHardware3D(g, shader, x + w * 0.5f, y + h * 0.5f, hover + (primary ? 0.25f : 0.0f), alpha, 8.0f);
        try {
            ScratchPart.identity()
                    .translate(x, y - hover * 0.4f, hover * 0.8f)
                    .scale(w, h, primary ? 1.25f : 1.0f);
            drawVbo(plateBtnMesh, ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }

        if (!primary) {
            // Recessed mitered midnight-navy enamel center plaque inside the 3D cast-brass bevelled frame
            GuiGeo enamel = GuiGeo.begin(g);
            int topC = DecoArt.mix(0xFF132038, 0xFF1F3254, hover);
            int botC = DecoArt.mix(0xFF0B1324, 0xFF15243E, hover);
            float pad = Math.min(2.0f, Math.min(w, h) * 0.15f);
            NocturnalMotion.drawMiteredChamferFill(enamel,
                    x + pad, y + pad - hover * 0.4f, w - pad * 2.0f, h - pad * 2.0f,
                    NocturnalMotion.innerChamfer(outerCut, pad),
                    DecoArt.a(topC, 0.92f * alpha), DecoArt.a(botC, 0.94f * alpha));
            enamel.end();
        }
    }

    // ==================== Shared GPU Render Setup ====================

    private static void beginHardware3D(GuiGraphics g, ShaderInstance shader,
                                        float localCx, float localCy,
                                        float hoverBoost, float alpha, float depthSpan) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        if (!frameDepthManaged) {
            clearDepthBufferNow();
        }
        RenderSystem.disableCull();

        Matrix4f poseMat = g.pose().last().pose();
        ScratchInvPose.set(poseMat).invert();
        ScratchMV.set(RenderSystem.getModelViewMatrix()).mul(poseMat);

        ScratchVec4.set(ArchiveMaterial.lampX(), ArchiveMaterial.lampY(), 105.0f, 1.0f).mul(ScratchInvPose);
        float localLampX = ScratchVec4.x;
        float localLampY = ScratchVec4.y;

        ScratchVec4.set(cursorX, cursorY, 0.0f, 1.0f).mul(ScratchInvPose);
        float localCurX = ScratchVec4.x;
        float localCurY = ScratchVec4.y;

        float depthBase = allocateDepthBand(depthSpan);
        shader.safeGetUniform("LampLight").set(
                localLampX, localLampY, 105.0f, ArchiveMaterial.lampIntensity());
        shader.safeGetUniform("ViewState").set(
                localCurX, localCurY, ArchiveMaterial.lampWarmth(), hoverBoost);
        shader.safeGetUniform("DepthBase").set(depthBase);
        shader.safeGetUniform("Opacity").set(alpha);
        float dark = ArchiveMaterial.lampDarkness();
        if (dark > 0.001f) {
            ScratchVec4.set(localCx, localCy, 0.0f, 1.0f).mul(poseMat);
            float[] moon = ArchiveMaterial.evalMoonlightFullScreen(ScratchVec4.x, ScratchVec4.y);
            shader.safeGetUniform("NightMoon").set(moon[0], moon[1], moon[2], dark);
        } else {
            shader.safeGetUniform("NightMoon").set(0.0f, 0.0f, 0.0f, 0.0f);
        }
    }

    private static void endHardware3D() {
        VertexBuffer.unbind();
        if (!frameDepthManaged) {
            clearDepthBufferNow();
        }
        RenderSystem.disableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void drawVbo(VertexBuffer vbo, Matrix4f mv, Matrix4f proj, ShaderInstance shader, Matrix4f part) {
        if (vbo == null) return;
        shader.safeGetUniform("PartMat").set(part);
        vbo.bind();
        vbo.drawWithShader(mv, proj, shader);
    }

    // ==================== Procedural 3D Hardware Mesh Builders ====================

    /**
     * Pure deterministic mesh-local partial-edge rust affinity [0..1] mirroring {@code archive_lamp.fsh}
     * ({@code vMatType == 5}): strictly zero across the clamp interior/center and confined to a few
     * asymmetric outer-perimeter margins so rust moves rigidly with the jaw and never forms central red blobs.
     */
    static float evalClampEdgeRustZone(float localX, float localY, float localNx, float localNy) {
        float localSlope = Mth.sqrt(localNx * localNx + localNy * localNy);
        float rimSlope = smoothstep01(0.36f, 0.68f, localSlope);
        if (rimSlope <= 0.0f) return 0.0f;
        float rightCornerEdge = rimSlope * Math.max(
                smoothstep01(0.445f, 0.475f, localX) * smoothstep01(0.115f, 0.175f, localY),
                smoothstep01(0.320f, 0.445f, localX) * smoothstep01(0.220f, 0.258f, localY)
        );
        float leftLipTrace = rimSlope * smoothstep01(0.218f, 0.256f, localY)
                * Mth.clamp(1.0f - Math.abs(localX + 0.275f) / 0.082f, 0.0f, 1.0f);
        float dxFan = (localX - 0.176f) / 0.046f;
        float dyFan = (localY + 0.225f) / 0.076f;
        float fanBevelTrace = rimSlope * (float) Math.exp(-(dxFan * dxFan + dyFan * dyFan));
        return Mth.clamp(Math.max(rightCornerEdge, Math.max(leftLipTrace * 0.90f, fanBevelTrace * 0.88f)), 0.0f, 1.0f);
    }

    private static float smoothstep01(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(1e-5f, edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static VertexBuffer buildClampBackMesh() {
        return ArchiveLamp.uploadMesh(260, buf -> {
            int mat = ArchiveLamp.MAT_WEATHERED_CLAMP_BACK;
            // Oiled dark gunmetal-steel back mounting plate & twin hinge ear brackets (zero stationary red rust behind jaw)
            emitBevelBoxMat(buf, mat, -0.43f, -0.10f, 0.43f, 0.06f, 0.0f, 2.1f, 0.03f, 0.025f, 0.42f, 0.72f, 128);
            // Coiled torsion spring wire loops peeking behind the stepped fan
            emitBevelBoxMat(buf, mat, -0.35f, -0.175f, -0.205f, -0.08f, 0.0f, 1.85f, 0.02f, 0.02f, 0.48f, 0.68f, 120);
            emitBevelBoxMat(buf, mat, 0.205f, -0.175f, 0.35f, -0.08f, 0.0f, 1.85f, 0.02f, 0.02f, 0.48f, 0.68f, 120);
            // Spring coil ribs (3 dark corroded turns per side)
            for (int c = 0; c < 3; c++) {
                float lx = -0.325f + c * 0.042f;
                float rx = 0.220f + c * 0.042f;
                emitBevelBoxMat(buf, mat, lx, -0.115f, lx + 0.024f, -0.045f, 1.6f, 2.5f, 0.005f, 0.01f, 0.38f, 0.82f, 96);
                emitBevelBoxMat(buf, mat, rx, -0.115f, rx + 0.024f, -0.045f, 1.6f, 2.5f, 0.005f, 0.01f, 0.38f, 0.82f, 96);
            }
            // Twin turned cylindrical hinge barrels + rusted inner pin collars & rubbed domed end caps
            emitHorizontalCylinderMat(buf, mat, -0.445f, -0.290f, -0.02f, 0.055f, 2.55f, 16, 0.68f, 0.48f);
            emitHorizontalCylinderMat(buf, mat, 0.290f, 0.445f, -0.02f, 0.055f, 2.55f, 16, 0.68f, 0.48f);
            emitBevelBoxMat(buf, mat, -0.302f, -0.070f, -0.276f, 0.030f, 0.4f, 2.75f, 0.006f, 0.01f, 0.35f, 0.88f, 88);
            emitBevelBoxMat(buf, mat, 0.276f, -0.070f, 0.302f, 0.030f, 0.4f, 2.75f, 0.006f, 0.01f, 0.35f, 0.88f, 88);
            emitDomeMat(buf, mat, -0.375f, -0.02f, 2.65f, 0.034f, 0.056f, 2.2f, 12, 0.80f, 0.34f);
            emitDomeMat(buf, mat, 0.375f, -0.02f, 2.65f, 0.034f, 0.056f, 2.2f, 12, 0.80f, 0.34f);
        });
    }

    private static VertexBuffer buildClampJawAndFanMesh() {
        return ArchiveLamp.uploadMesh(420, buf -> {
            int mat = ArchiveLamp.MAT_WEATHERED_CLAMP;
            // 1) Serrated paper-biting tooth lip underneath the rolled jaw (gives crisp mechanical teeth & dark crevice AO)
            int teeth = 11;
            float toothSpan = 0.88f / teeth;
            for (int t = 0; t < teeth; t++) {
                float tx0 = -0.44f + t * toothSpan + 0.006f;
                float tx1 = tx0 + toothSpan - 0.012f;
                emitBevelBoxMat(buf, mat, tx0, 0.215f, tx1, 0.262f, 0.3f, 2.15f, 0.008f, 0.010f, 0.62f, 0.64f, 118);
            }

            // 2) Lower rolled cylindrical gripping jaw (18 strips with true orthonormal cylindrical normals + worn ridge)
            emitHorizontalCylinderMat(buf, mat, -0.468f, 0.468f, 0.165f, 0.102f, 4.7f, 18, 0.78f, 0.38f);
            // Machined end-cap shoulders on left & right of the rolled jaw
            emitBevelBoxMat(buf, mat, -0.476f, 0.085f, -0.438f, 0.245f, 0.6f, 4.3f, 0.010f, 0.020f, 0.74f, 0.54f, 165);
            emitBevelBoxMat(buf, mat, 0.438f, 0.085f, 0.476f, 0.245f, 0.6f, 4.3f, 0.010f, 0.020f, 0.74f, 0.54f, 165);

            // 3) Bridge apron connecting rolled jaw up to the 5-stepped Art Deco fan
            emitBevelQuadPrismMat(buf, mat,
                    -0.295f, -0.025f, 0.295f, -0.025f, 0.465f, 0.122f, -0.465f, 0.122f,
                    0.8f, 3.65f, 0.045f, 0.66f, 0.46f, 195);

            // Recessed stamped inspection channel across the apron (clean dark oil shadow, no central red rust) + central raised rib
            emitBevelBoxMat(buf, mat, -0.34f, 0.022f, 0.34f, 0.098f, 3.35f, 3.55f, 0.012f, 0.010f, 0.48f, 0.56f, 138);
            emitBevelBoxMat(buf, mat, -0.27f, 0.048f, 0.27f, 0.072f, 3.50f, 4.15f, 0.014f, 0.006f, 0.84f, 0.28f, 228);

            // Twin machined washer seats + rubbed domed shoulder rivets flanking the stamped channel
            emitBevelBoxMat(buf, mat, -0.408f, 0.032f, -0.352f, 0.092f, 3.45f, 3.75f, 0.008f, 0.008f, 0.46f, 0.58f, 132);
            emitBevelBoxMat(buf, mat, 0.352f, 0.032f, 0.408f, 0.092f, 3.45f, 3.75f, 0.008f, 0.008f, 0.46f, 0.58f, 132);
            emitDomeMat(buf, mat, -0.380f, 0.062f, 3.70f, 0.021f, 0.026f, 1.35f, 10, 0.86f, 0.30f);
            emitDomeMat(buf, mat, 0.380f, 0.062f, 3.70f, 0.021f, 0.026f, 1.35f, 10, 0.86f, 0.30f);

            // 4) 5 Radiating Stepped Art Deco Fan Ribs with corroded recessed flutes & bright worn outer spines
            float pivotY = 0.105f;
            float[] heights = {0.42f, 0.48f, 0.555f, 0.48f, 0.42f};
            float[] angles = {-0.38f, -0.19f, 0.0f, 0.19f, 0.38f};
            float[] zTops = {3.65f, 4.35f, 5.15f, 4.35f, 3.65f};

            for (int idx = 0; idx < 5; idx++) {
                float ang = angles[idx];
                float len = heights[idx];
                float zTop = zTops[idx];
                float cos = Mth.cos(ang);
                float sin = Mth.sin(ang);
                float wBase = 0.038f;
                float wTip = 0.054f;

                float bx0 = -wBase * cos + 0.04f * sin;
                float by0 = pivotY - wBase * sin - 0.04f * cos;
                float bx1 = wBase * cos + 0.04f * sin;
                float by1 = pivotY + wBase * sin - 0.04f * cos;

                float tx1 = wTip * cos + len * sin;
                float ty1 = pivotY + wTip * sin - len * cos;
                float tx0 = -wTip * cos + len * sin;
                float ty0 = pivotY - wTip * sin - len * cos;

                // Outer bevelled rib base (patinated & rusted near the root)
                emitBevelQuadPrismMat(buf, mat, bx0, by0, bx1, by1, tx1, ty1, tx0, ty0,
                        1.35f, zTop - 0.45f, 0.20f, 0.58f, 0.62f, idx == 2 ? 195 : 170);

                // Narrow raised central crest spine (catches crisp worn-metal glint)
                float sBase = 0.013f;
                float sTip = 0.018f;
                float sLen = len - 0.035f;
                float sbx0 = -sBase * cos + 0.07f * sin, sby0 = pivotY - sBase * sin - 0.07f * cos;
                float sbx1 = sBase * cos + 0.07f * sin, sby1 = pivotY + sBase * sin - 0.07f * cos;
                float stx1 = sTip * cos + sLen * sin, sty1 = pivotY + sTip * sin - sLen * cos;
                float stx0 = -sTip * cos + sLen * sin, sty0 = pivotY - sTip * sin - sLen * cos;
                emitBevelQuadPrismMat(buf, mat, sbx0, sby0, sbx1, sby1, stx1, sty1, stx0, sty0,
                        zTop - 0.50f, zTop + 0.25f, 0.26f, 0.88f, 0.24f, idx == 2 ? 248 : 228);
            }
        });
    }

    private static VertexBuffer buildCornerBracketMesh() {
        return ArchiveLamp.uploadMesh(96, buf -> {
            float arm = 0.26f;
            emitBevelQuadPrism(buf, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, arm, arm, arm,
                    0.2f, 3.2f, 0.20f, 0.90f, 0.18f, 240);
            emitBevelQuadPrism(buf, 0.0f, 0.0f, arm, arm, arm, 1.0f, 0.0f, 1.0f,
                    0.2f, 3.2f, 0.20f, 0.90f, 0.18f, 240);
            emitBevelBox(buf, 0.0f, 0.0f, 1.0f, 0.075f, 3.0f, 4.2f, 0.018f, 0.018f, 0.96f, 0.10f, 255);
            emitBevelBox(buf, 0.0f, 0.0f, 0.075f, 1.0f, 3.0f, 4.2f, 0.018f, 0.018f, 0.96f, 0.10f, 255);
            emitDome(buf, 0.145f, 0.145f, 3.2f, 0.052f, 0.052f, 1.8f, 12, 0.96f, 0.10f);
        });
    }

    private static VertexBuffer buildSpineClipMesh() {
        return ArchiveLamp.uploadMesh(84, buf -> {
            int strips = 10;
            for (int i = 0; i < strips; i++) {
                float u0 = i / (float) strips;
                float u1 = (i + 1) / (float) strips;
                float a0 = (u0 - 0.5f) * 1.35f;
                float a1 = (u1 - 0.5f) * 1.35f;
                float z0 = 1.2f + Mth.cos(a0) * 2.6f;
                float z1 = 1.2f + Mth.cos(a1) * 2.6f;
                float nx0 = Mth.sin(a0) * 0.72f, nz0 = Mth.cos(a0);
                float nx1 = Mth.sin(a1) * 0.72f, nz1 = Mth.cos(a1);
                int r = Math.round(0.88f * 255), gCol = Math.round(0.20f * 255), b = 220;
                ArchiveLamp.putV(buf, u0, 0.03f, z0, r, gCol, b, 255, u0, 0.0f, ArchiveLamp.MAT_CAST_BRASS, 235, nx0, -0.08f, nz0);
                ArchiveLamp.putV(buf, u1, 0.03f, z1, r, gCol, b, 255, u1, 0.0f, ArchiveLamp.MAT_CAST_BRASS, 235, nx1, -0.08f, nz1);
                ArchiveLamp.putV(buf, u1, 0.97f, z1, r, gCol, b, 255, u1, 1.0f, ArchiveLamp.MAT_CAST_BRASS, 235, nx1, 0.08f, nz1);
                ArchiveLamp.putV(buf, u0, 0.97f, z0, r, gCol, b, 255, u0, 1.0f, ArchiveLamp.MAT_CAST_BRASS, 235, nx0, 0.08f, nz0);
            }
            emitBevelBox(buf, 0.04f, 0.0f, 0.96f, 0.06f, 1.0f, 3.6f, 0.05f, 0.02f, 0.85f, 0.25f, 210);
            emitBevelBox(buf, 0.04f, 0.94f, 0.96f, 1.0f, 1.0f, 3.6f, 0.05f, 0.02f, 0.85f, 0.25f, 210);
            emitDome(buf, 0.52f, 0.23f, 3.7f, 0.20f, 0.095f, 1.9f, 12, 0.96f, 0.12f);
            emitDome(buf, 0.52f, 0.77f, 3.7f, 0.20f, 0.095f, 1.9f, 12, 0.96f, 0.12f);
        });
    }

    private static VertexBuffer buildSteppedClaspMesh() {
        return ArchiveLamp.uploadMesh(72, buf -> {
            emitBevelQuadPrism(buf, 0.0f, -0.50f, 1.00f, -0.03f, 1.00f, 0.03f, 0.0f, 0.50f,
                    0.0f, 1.9f, 0.16f, 0.84f, 0.26f, 205);
            emitBevelQuadPrism(buf, 0.02f, -0.36f, 0.74f, -0.025f, 0.74f, 0.025f, 0.02f, 0.36f,
                    1.8f, 2.3f, 0.10f, 0.46f, 0.70f, 120);
            emitBevelQuadPrism(buf, 0.03f, -0.31f, 0.66f, -0.02f, 0.66f, 0.02f, 0.03f, 0.31f,
                    2.2f, 3.4f, 0.18f, 0.90f, 0.18f, 235);
            emitBevelQuadPrism(buf, 0.05f, -0.17f, 0.38f, -0.015f, 0.38f, 0.015f, 0.05f, 0.17f,
                    3.3f, 4.4f, 0.22f, 0.96f, 0.10f, 252);
        });
    }

    private static VertexBuffer buildBookmarkTabMesh(int variant) {
        return ArchiveLamp.uploadMesh(140, buf -> {
            switch (variant) {
                case 0 -> {
                    emitBevelQuadPrism(buf, 0.0f, 0.04f, 0.30f, 0.04f, 0.30f, 0.50f, 0.19f, 0.50f,
                            0.0f, 2.3f, 0.18f, 0.86f, 0.22f, 230);
                    emitBevelQuadPrism(buf, 0.19f, 0.50f, 0.30f, 0.50f, 0.30f, 0.96f, 0.0f, 0.96f,
                            0.0f, 2.3f, 0.18f, 0.86f, 0.22f, 230);
                    emitBevelBox(buf, 0.28f, 0.04f, 1.0f, 0.96f, 0.0f, 2.3f, 0.04f, 0.09f, 0.86f, 0.22f, 235);
                    emitBevelBox(buf, 0.34f, 0.17f, 0.90f, 0.24f, 2.2f, 2.9f, 0.02f, 0.02f, 0.94f, 0.14f, 245);
                    emitBevelBox(buf, 0.34f, 0.76f, 0.90f, 0.83f, 2.2f, 2.9f, 0.02f, 0.02f, 0.94f, 0.14f, 245);
                    emitBevelQuadPrism(buf, 0.35f, 0.22f, 0.42f, 0.22f, 0.30f, 0.50f, 0.23f, 0.50f,
                            2.2f, 2.9f, 0.18f, 0.94f, 0.14f, 245);
                    emitBevelQuadPrism(buf, 0.23f, 0.50f, 0.30f, 0.50f, 0.42f, 0.78f, 0.35f, 0.78f,
                            2.2f, 2.9f, 0.18f, 0.94f, 0.14f, 245);
                }
                case 1 -> {
                    emitBevelBox(buf, 0.03f, 0.04f, 1.0f, 0.96f, 0.0f, 2.3f, 0.05f, 0.09f, 0.84f, 0.25f, 230);
                    emitBevelBox(buf, 0.10f, 0.18f, 0.48f, 0.82f, 2.2f, 2.45f, 0.01f, 0.01f, 0.45f, 0.72f, 115);
                    emitBevelBox(buf, 0.12f, 0.20f, 0.46f, 0.28f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.12f, 0.72f, 0.46f, 0.80f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.12f, 0.20f, 0.18f, 0.62f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.24f, 0.38f, 0.30f, 0.80f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.18f, 0.46f, 0.40f, 0.54f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                }
                case 2 -> {
                    emitBevelQuadPrism(buf, 0.12f, 0.04f, 1.0f, 0.04f, 1.0f, 0.96f, 0.12f, 0.96f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.22f, 235);
                    emitBevelQuadPrism(buf, 0.03f, 0.20f, 0.13f, 0.04f, 0.13f, 0.96f, 0.03f, 0.80f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.22f, 235);
                    emitBevelBox(buf, 0.18f, 0.20f, 0.88f, 0.80f, 2.2f, 2.55f, 0.02f, 0.03f, 0.55f, 0.56f, 145);
                    emitDome(buf, 0.13f, 0.30f, 2.3f, 0.035f, 0.075f, 1.1f, 10, 0.96f, 0.12f);
                    emitDome(buf, 0.13f, 0.70f, 2.3f, 0.035f, 0.075f, 1.1f, 10, 0.96f, 0.12f);
                }
                case 3 -> {
                    float hcx = 0.23f, hcy = 0.50f, hrx = 0.095f, hry = 0.22f;
                    emitBevelQuadPrism(buf, 0.03f, 0.26f, 0.14f, 0.05f, hcx, hcy - hry, hcx - hrx, hcy,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, 0.03f, 0.26f, hcx - hrx, hcy, hcx, hcy + hry, 0.03f, 0.74f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, 0.03f, 0.74f, hcx, hcy + hry, 0.42f, 0.95f, 0.14f, 0.95f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, 0.14f, 0.05f, 0.44f, 0.05f, hcx + hrx, hcy, hcx, hcy - hry,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, hcx, hcy + hry, hcx + hrx, hcy, 0.44f, 0.95f, 0.42f, 0.95f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, hcx + hrx, hcy, 0.44f, 0.05f, 1.0f, 0.05f, 1.0f, 0.50f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.23f, 235);
                    emitBevelQuadPrism(buf, hcx + hrx, hcy, 1.0f, 0.50f, 1.0f, 0.95f, 0.44f, 0.95f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.23f, 235);
                }
                default -> {
                    float ecx = 0.22f, ecy = 0.50f;
                    int segs = 12;
                    float rInX = 0.065f, rInY = 0.165f;
                    float rGromX = 0.105f, rGromY = 0.265f;
                    float[] outerX = {0.02f, 0.10f, 0.18f, 0.30f, 0.42f, 0.42f, 0.42f, 0.42f, 0.30f, 0.18f, 0.10f, 0.02f};
                    float[] outerY = {0.50f, 0.24f, 0.05f, 0.05f, 0.05f, 0.30f, 0.70f, 0.95f, 0.95f, 0.95f, 0.76f, 0.50f};
                    for (int i = 0; i < segs; i++) {
                        int j = (i + 1) % segs;
                        float a0 = Mth.PI + i * Mth.TWO_PI / segs;
                        float a1 = Mth.PI + (i + 1) * Mth.TWO_PI / segs;
                        float ix0 = ecx + Mth.cos(a0) * rInX, iy0 = ecy - Mth.sin(a0) * rInY;
                        float ix1 = ecx + Mth.cos(a1) * rInX, iy1 = ecy - Mth.sin(a1) * rInY;
                        float gx0 = ecx + Mth.cos(a0) * rGromX, gy0 = ecy - Mth.sin(a0) * rGromY;
                        float gx1 = ecx + Mth.cos(a1) * rGromX, gy1 = ecy - Mth.sin(a1) * rGromY;
                        emitBevelQuadPrism(buf, ix0, iy0, outerX[i], outerY[i], outerX[j], outerY[j], ix1, iy1,
                                0.0f, 2.3f, 0.15f, 0.85f, 0.24f, 230);
                        emitBevelQuadPrism(buf, ix0, iy0, gx0, gy0, gx1, gy1, ix1, iy1,
                                2.2f, 3.2f, 0.22f, 0.96f, 0.10f, 252);
                    }
                    emitBevelBox(buf, 0.41f, 0.05f, 1.0f, 0.95f, 0.0f, 2.3f, 0.04f, 0.09f, 0.85f, 0.24f, 235);
                }
            }
        });
    }

    private static VertexBuffer buildPlateButtonMesh() {
        return ArchiveLamp.uploadMesh(24, buf ->
                emitBevelBox(buf, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 2.6f, 0.06f, 0.12f, 0.90f, 0.18f, 240));
    }

    // ==================== 3D Primitive Emitters ====================

    private static void emitBevelBox(BufferBuilder buf, float x0, float y0, float x1, float y1,
                                     float z0, float z1, float bx, float by,
                                     float polish, float patina, int ao8) {
        emitBevelBoxMat(buf, ArchiveLamp.MAT_CAST_BRASS, x0, y0, x1, y1, z0, z1, bx, by, polish, patina, ao8);
    }

    private static void emitBevelBoxMat(BufferBuilder buf, int matType, float x0, float y0, float x1, float y1,
                                        float z0, float z1, float bx, float by,
                                        float polish, float patina, int ao8) {
        float ix0 = Math.min((x0 + x1) * 0.5f - 0.001f, x0 + bx);
        float ix1 = Math.max((x0 + x1) * 0.5f + 0.001f, x1 - bx);
        float iy0 = Math.min((y0 + y1) * 0.5f - 0.001f, y0 + by);
        float iy1 = Math.max((y0 + y1) * 0.5f + 0.001f, y1 - by);
        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 215;

        emitQuadMat(buf, matType, ix0, iy0, z1, ix1, iy0, z1, ix1, iy1, z1, ix0, iy1, z1, r, gCol, b, ao8, 0.0f, 0.0f, 1.0f);
        emitQuadMat(buf, matType, x0, y0, z0, x1, y0, z0, ix1, iy0, z1, ix0, iy0, z1, r, gCol, b, ao8, 0.0f, -0.707f, 0.707f);
        emitQuadMat(buf, matType, ix0, iy1, z1, ix1, iy1, z1, x1, y1, z0, x0, y1, z0, r, gCol, b, ao8, 0.0f, 0.707f, 0.707f);
        emitQuadMat(buf, matType, x0, y1, z0, x0, y0, z0, ix0, iy0, z1, ix0, iy1, z1, r, gCol, b, ao8, -0.707f, 0.0f, 0.707f);
        emitQuadMat(buf, matType, ix1, iy0, z1, x1, y0, z0, x1, y1, z0, ix1, iy1, z1, r, gCol, b, ao8, 0.707f, 0.0f, 0.707f);
    }

    private static void emitBevelQuadPrism(BufferBuilder buf,
                                           float x0, float y0, float x1, float y1,
                                           float x2, float y2, float x3, float y3,
                                           float z0, float z1, float insetRatio,
                                           float polish, float patina, int ao8) {
        emitBevelQuadPrismMat(buf, ArchiveLamp.MAT_CAST_BRASS, x0, y0, x1, y1, x2, y2, x3, y3, z0, z1, insetRatio, polish, patina, ao8);
    }

    private static void emitBevelQuadPrismMat(BufferBuilder buf, int matType,
                                              float x0, float y0, float x1, float y1,
                                              float x2, float y2, float x3, float y3,
                                              float z0, float z1, float insetRatio,
                                              float polish, float patina, int ao8) {
        float cx = (x0 + x1 + x2 + x3) * 0.25f;
        float cy = (y0 + y1 + y2 + y3) * 0.25f;
        float k = 1.0f - Mth.clamp(insetRatio, 0.04f, 0.48f);
        float ix0 = cx + (x0 - cx) * k, iy0 = cy + (y0 - cy) * k;
        float ix1 = cx + (x1 - cx) * k, iy1 = cy + (y1 - cy) * k;
        float ix2 = cx + (x2 - cx) * k, iy2 = cy + (y2 - cy) * k;
        float ix3 = cx + (x3 - cx) * k, iy3 = cy + (y3 - cy) * k;

        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 220;
        emitQuadMat(buf, matType, ix0, iy0, z1, ix1, iy1, z1, ix2, iy2, z1, ix3, iy3, z1, r, gCol, b, ao8, 0.0f, 0.0f, 1.0f);
        emitSideBevel(buf, matType, x0, y0, x1, y1, ix1, iy1, ix0, iy0, z0, z1, cx, cy, r, gCol, b, ao8);
        emitSideBevel(buf, matType, x1, y1, x2, y2, ix2, iy2, ix1, iy1, z0, z1, cx, cy, r, gCol, b, ao8);
        emitSideBevel(buf, x2, y2, x3, y3, ix3, iy3, ix2, iy2, z0, z1, cx, cy, r, gCol, b, ao8, matType);
        emitSideBevel(buf, x3, y3, x0, y0, ix0, iy0, ix3, iy3, z0, z1, cx, cy, r, gCol, b, ao8, matType);
    }

    private static void emitSideBevel(BufferBuilder buf,
                                      float ax, float ay, float bx, float by,
                                      float ibx, float iby, float iax, float iay,
                                      float z0, float z1, float cx, float cy,
                                      int r, int gCol, int b, int ao8, int matType) {
        emitSideBevel(buf, matType, ax, ay, bx, by, ibx, iby, iax, iay, z0, z1, cx, cy, r, gCol, b, ao8);
    }

    private static void emitSideBevel(BufferBuilder buf, int matType,
                                      float ax, float ay, float bx, float by,
                                      float ibx, float iby, float iax, float iay,
                                      float z0, float z1, float cx, float cy,
                                      int r, int gCol, int b, int ao8) {
        float ex = bx - ax;
        float ey = by - ay;
        float nx = ey;
        float ny = -ex;
        float mx = (ax + bx) * 0.5f - cx;
        float my = (ay + by) * 0.5f - cy;
        if (nx * mx + ny * my < 0.0f) {
            nx = -nx;
            ny = -ny;
        }
        float len = Math.max(0.0001f, Mth.sqrt(nx * nx + ny * ny));
        nx = (nx / len) * 0.72f;
        ny = (ny / len) * 0.72f;
        float nz = 0.694f;
        emitQuadMat(buf, matType, ax, ay, z0, bx, by, z0, ibx, iby, z1, iax, iay, z1, r, gCol, b, Math.max(76, ao8 - 32), nx, ny, nz);
    }

    private static void emitHorizontalCylinder(BufferBuilder buf, float x0, float x1, float cy, float ry,
                                               float zPeak, int strips, float polish, float patina) {
        emitHorizontalCylinderMat(buf, ArchiveLamp.MAT_CAST_BRASS, x0, x1, cy, ry, zPeak, strips, polish, patina);
    }

    private static void emitHorizontalCylinderMat(BufferBuilder buf, int matType, float x0, float x1, float cy, float ry,
                                                  float zPeak, int strips, float polish, float patina) {
        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 235;
        for (int i = 0; i < strips; i++) {
            float v0 = i / (float) strips;
            float v1 = (i + 1) / (float) strips;
            float a0 = (v0 - 0.5f) * Mth.PI;
            float a1 = (v1 - 0.5f) * Mth.PI;
            float y0 = cy + Mth.sin(a0) * ry;
            float y1 = cy + Mth.sin(a1) * ry;
            float z0 = Mth.cos(a0) * zPeak;
            float z1 = Mth.cos(a1) * zPeak;
            float ny0 = Mth.sin(a0), nz0 = Mth.cos(a0);
            float ny1 = Mth.sin(a1), nz1 = Mth.cos(a1);
            int ao0 = Math.round(Mth.lerp(nz0, 125.0f, 248.0f));
            int ao1 = Math.round(Mth.lerp(nz1, 125.0f, 248.0f));

            ArchiveLamp.putV(buf, x0, y0, z0, r, gCol, b, 255, 0.0f, v0, matType, ao0, -0.06f, ny0, nz0);
            ArchiveLamp.putV(buf, x1, y0, z0, r, gCol, b, 255, 1.0f, v0, matType, ao0, 0.06f, ny0, nz0);
            ArchiveLamp.putV(buf, x1, y1, z1, r, gCol, b, 255, 1.0f, v1, matType, ao1, 0.06f, ny1, nz1);
            ArchiveLamp.putV(buf, x0, y1, z1, r, gCol, b, 255, 0.0f, v1, matType, ao1, -0.06f, ny1, nz1);
        }
    }

    private static void emitDome(BufferBuilder buf, float cx, float cy, float baseZ,
                                 float rx, float ry, float heightZ, int slices, float polish, float patina) {
        emitDomeMat(buf, ArchiveLamp.MAT_CAST_BRASS, cx, cy, baseZ, rx, ry, heightZ, slices, polish, patina);
    }

    private static void emitDomeMat(BufferBuilder buf, int matType, float cx, float cy, float baseZ,
                                    float rx, float ry, float heightZ, int slices, float polish, float patina) {
        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 240;
        int rings = 5;
        for (int i = 0; i < rings; i++) {
            float p0 = (i / (float) rings) * Mth.HALF_PI;
            float p1 = ((i + 1) / (float) rings) * Mth.HALF_PI;
            float cp0 = Mth.cos(p0), sp0 = Mth.sin(p0);
            float cp1 = Mth.cos(p1), sp1 = Mth.sin(p1);
            int ao0 = Math.round(Mth.lerp(sp0, 150.0f, 252.0f));
            int ao1 = Math.round(Mth.lerp(sp1, 150.0f, 252.0f));
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices;
                float u1 = (j + 1) / (float) slices;
                float a0 = u0 * Mth.TWO_PI;
                float a1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                ArchiveLamp.putV(buf, cx + rx * cp0 * c0, cy + ry * cp0 * s0, baseZ + heightZ * sp0,
                        r, gCol, b, 255, u0, sp0, matType, ao0, cp0 * c0, cp0 * s0, sp0);
                ArchiveLamp.putV(buf, cx + rx * cp0 * c1, cy + ry * cp0 * s1, baseZ + heightZ * sp0,
                        r, gCol, b, 255, u1, sp0, matType, ao0, cp0 * c1, cp0 * s1, sp0);
                ArchiveLamp.putV(buf, cx + rx * cp1 * c1, cy + ry * cp1 * s1, baseZ + heightZ * sp1,
                        r, gCol, b, 255, u1, sp1, matType, ao1, cp1 * c1, cp1 * s1, sp1);
                ArchiveLamp.putV(buf, cx + rx * cp1 * c0, cy + ry * cp1 * s0, baseZ + heightZ * sp1,
                        r, gCol, b, 255, u0, sp1, matType, ao1, cp1 * c0, cp1 * s0, sp1);
            }
        }
    }

    private static void emitQuadMat(BufferBuilder buf, int matType,
                                    float x0, float y0, float z0,
                                    float x1, float y1, float z1,
                                    float x2, float y2, float z2,
                                    float x3, float y3, float z3,
                                    int r, int gCol, int b, int ao8,
                                    float nx, float ny, float nz) {
        ArchiveLamp.putV(buf, x0, y0, z0, r, gCol, b, 255, x0, y0, matType, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x1, y1, z1, r, gCol, b, 255, x1, y1, matType, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x2, y2, z2, r, gCol, b, 255, x2, y2, matType, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x3, y3, z3, r, gCol, b, 255, x3, y3, matType, ao8, nx, ny, nz);
    }
}
