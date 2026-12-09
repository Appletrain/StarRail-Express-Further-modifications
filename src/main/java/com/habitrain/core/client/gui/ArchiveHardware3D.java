package com.habitrain.core.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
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

    private static int cursorX = 480;
    private static int cursorY = 270;

    private ArchiveHardware3D() {
    }

    static void updateCursor(int mx, int my) {
        cursorX = mx;
        cursorY = my;
    }

    /** Pure deterministic jaw-open angle (in degrees) during dossier role/sheet switch (0..1 progress). */
    static float computeClipboardJawAngleDeg(float switchProgress01) {
        float t = Mth.clamp(switchProgress01, 0.0f, 1.0f);
        if (t >= 1.0f) return 0.0f;
        // Opens crisp in the first 32% of the transition, then snaps firmly onto the incoming sheet
        if (t < 0.32f) {
            return 14.5f * DecoArt.easeOutCubic(t / 0.32f);
        }
        float closeT = (t - 0.32f) / 0.68f;
        float settle = 1.0f - DecoArt.easeOutCubic(closeT);
        return Math.max(0.0f, 14.5f * settle);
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
        if (shader == null || alpha <= 0.01f || clampW <= 20.0f) return;
        if (clampBackMesh == null) clampBackMesh = buildClampBackMesh();
        if (clampJawMesh == null) clampJawMesh = buildClampJawAndFanMesh();

        float drawW = clampW * 1.16f;
        float drawH = drawW * 0.50f;
        float hingeY = sheetTopY - drawH * 0.08f;
        float jawAngleDeg = computeClipboardJawAngleDeg(switchProgress01) + hover * 2.5f;
        float liftRatio = jawAngleDeg / 16.0f;

        // Soft cast shadow on the cotton-rag dossier paper & top binder edge directly beneath the brass jaw
        GuiGeo sh = GuiGeo.begin(g);
        float jawHalfW = drawW * 0.47f;
        float jawBotY = hingeY + drawH * 0.25f + liftRatio * 2.2f;
        sh.rectV(cx - jawHalfW + 1.5f, hingeY + drawH * 0.12f, cx + jawHalfW + 2.5f, jawBotY + 4.8f + liftRatio * 2.5f,
                DecoArt.a(0xFF0A0603, (0.44f - 0.12f * liftRatio) * alpha),
                DecoArt.a(0xFF0A0603, 0.0f));
        sh.disc(cx + 1.5f, hingeY - drawH * 0.10f, drawW * 0.34f, drawH * 0.36f,
                DecoArt.a(0xFF070402, 0.30f * alpha), DecoArt.a(0xFF070402, 0.0f));
        sh.end();

        beginHardware3D(g, shader, hover, alpha, 178.0f);
        try {
            Matrix4f proj = RenderSystem.getProjectionMatrix();

            // Fixed back anchor plate, spring loops & twin turned hinge pins
            ScratchPart.identity()
                    .translate(cx, hingeY, 0.0f)
                    .scale(drawW, drawH, 1.0f);
            drawVbo(clampBackMesh, ScratchMV, proj, shader, ScratchPart);

            // Articulated rolled gripping jaw + 5 radiating stepped Art Deco fan flutes rotating around the hinge axis
            ScratchPart.identity()
                    .translate(cx, hingeY, 1.2f)
                    .rotateX((float) Math.toRadians(-jawAngleDeg))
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

        beginHardware3D(g, shader, 0.0f, alpha, 152.0f);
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

        beginHardware3D(g, shader, hover, alpha, 162.0f);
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

        beginHardware3D(g, shader, hover, alpha, 164.0f);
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

        beginHardware3D(g, shader, hover, alpha, 145.0f);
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

        beginHardware3D(g, shader, hover, alpha, 148.0f);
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

        GuiGeo bg = GuiGeo.begin(g);
        bg.rect(x + 1.0f, y + 1.4f, x + w + 1.4f, y + h + 1.8f, DecoArt.a(0xFF050301, 0.34f * alpha));
        bg.end();

        beginHardware3D(g, shader, hover + (primary ? 0.25f : 0.0f), alpha, 156.0f);
        try {
            ScratchPart.identity()
                    .translate(x, y - hover * 0.4f, hover * 0.8f)
                    .scale(w, h, primary ? 1.25f : 1.0f);
            drawVbo(plateBtnMesh, ScratchMV, RenderSystem.getProjectionMatrix(), shader, ScratchPart);
        } finally {
            endHardware3D();
        }

        if (!primary) {
            // Recessed midnight-navy enamel center plaque inside the 3D cast-brass bevelled frame
            GuiGeo enamel = GuiGeo.begin(g);
            int topC = DecoArt.mix(0xFF132038, 0xFF1F3254, hover);
            int botC = DecoArt.mix(0xFF0B1324, 0xFF15243E, hover);
            float pad = Math.min(2.2f, Math.min(w, h) * 0.16f);
            enamel.rectV(x + pad, y + pad - hover * 0.4f, x + w - pad, y + h - pad - hover * 0.4f,
                    DecoArt.a(topC, 0.92f * alpha), DecoArt.a(botC, 0.94f * alpha));
            enamel.end();
        }
    }

    // ==================== Shared GPU Render Setup ====================

    private static void beginHardware3D(GuiGraphics g, ShaderInstance shader,
                                        float hoverBoost, float alpha, float depthBase) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.disableCull();

        Matrix4f poseMat = g.pose().last().pose();
        float poseTx = poseMat.m30();
        float poseTy = poseMat.m31();
        ScratchMV.set(RenderSystem.getModelViewMatrix()).mul(poseMat);
        shader.safeGetUniform("LampLight").set(
                ArchiveMaterial.lampX() - poseTx, ArchiveMaterial.lampY() - poseTy,
                105.0f, ArchiveMaterial.lampIntensity());
        shader.safeGetUniform("ViewState").set(
                cursorX - poseTx, cursorY - poseTy, ArchiveMaterial.lampWarmth(), hoverBoost);
        shader.safeGetUniform("DepthBase").set(depthBase);
        shader.safeGetUniform("Opacity").set(alpha);
    }

    private static void endHardware3D() {
        VertexBuffer.unbind();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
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

    private static VertexBuffer buildClampBackMesh() {
        return ArchiveLamp.uploadMesh(180, buf -> {
            // Back mounting bar & twin hinge ear plates
            emitBevelBox(buf, -0.41f, -0.09f, 0.41f, 0.05f, 0.0f, 2.2f, 0.03f, 0.025f, 0.65f, 0.42f, 175);
            // Left & right spring wire loops peeking behind the stepped fan (1:1 reference detail)
            emitBevelBox(buf, -0.34f, -0.17f, -0.20f, -0.08f, 0.0f, 1.8f, 0.02f, 0.02f, 0.72f, 0.36f, 165);
            emitBevelBox(buf, 0.20f, -0.17f, 0.34f, -0.08f, 0.0f, 1.8f, 0.02f, 0.02f, 0.72f, 0.36f, 165);
            // Twin turned cylindrical hinge barrels & domed end pins
            emitHorizontalCylinder(buf, -0.435f, -0.295f, -0.02f, 0.052f, 2.4f, 14, 0.88f, 0.22f);
            emitHorizontalCylinder(buf, 0.295f, 0.435f, -0.02f, 0.052f, 2.4f, 14, 0.88f, 0.22f);
            emitDome(buf, -0.375f, -0.02f, 2.6f, 0.032f, 0.055f, 2.2f, 12, 0.95f, 0.12f);
            emitDome(buf, 0.375f, -0.02f, 2.6f, 0.032f, 0.055f, 2.2f, 12, 0.95f, 0.12f);
        });
    }

    private static VertexBuffer buildClampJawAndFanMesh() {
        return ArchiveLamp.uploadMesh(260, buf -> {
            // 1) Lower rolled cylindrical gripping jaw (smooth 3D barrel curvature + bevelled shoulders)
            emitHorizontalCylinder(buf, -0.465f, 0.465f, 0.165f, 0.105f, 4.6f, 16, 0.88f, 0.20f);
            // Bridge apron connecting rolled jaw up to the 5-stepped Art Deco fan
            emitTaperedPrism(buf,
                    -0.465f, 0.12f, 0.465f, 0.12f, -0.29f, -0.02f, 0.29f, -0.02f,
                    0.8f, 3.6f, 0.035f, 0.82f, 0.24f, 215);
            // Recessed horizontal groove above the rolled jaw
            emitBevelBox(buf, -0.44f, 0.065f, 0.44f, 0.095f, 2.6f, 3.1f, 0.01f, 0.008f, 0.50f, 0.65f, 115);

            // 2) 5 Radiating Stepped Art Deco Fan Ribs (1:1 sculptural reproduction of Reference Image 1)
            float pivotY = 0.11f;
            float[] heights = {0.42f, 0.48f, 0.56f, 0.48f, 0.42f};
            float[] angles = {-0.38f, -0.19f, 0.0f, 0.19f, 0.38f};
            float[] zTops = {3.6f, 4.3f, 5.1f, 4.3f, 3.6f};

            for (int idx = 0; idx < 5; idx++) {
                float ang = angles[idx];
                float len = heights[idx];
                float zTop = zTops[idx];
                float cos = Mth.cos(ang);
                float sin = Mth.sin(ang);
                // Local rib extends from r0=0.04 to r1=len along (sin, -cos)
                float wBase = 0.036f;
                float wTip = 0.052f;

                float bx0 = -wBase * cos + 0.04f * sin;
                float by0 = pivotY - wBase * sin - 0.04f * cos;
                float bx1 = wBase * cos + 0.04f * sin;
                float by1 = pivotY + wBase * sin - 0.04f * cos;

                float tx1 = wTip * cos + len * sin;
                float ty1 = pivotY + wTip * sin - len * cos;
                float tx0 = -wTip * cos + len * sin;
                float ty0 = pivotY - wTip * sin - len * cos;

                emitBevelQuadPrism(buf, bx0, by0, bx1, by1, tx1, ty1, tx0, ty0,
                        1.4f, zTop, 0.22f, 0.92f, 0.15f, idx == 2 ? 250 : 225);
            }
        });
    }

    private static VertexBuffer buildCornerBracketMesh() {
        return ArchiveLamp.uploadMesh(96, buf -> {
            float arm = 0.26f;
            // Top horizontal arm of mitred L-bracket (split along the 45-degree diagonal mitre line)
            emitBevelQuadPrism(buf, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, arm, arm, arm,
                    0.2f, 3.2f, 0.20f, 0.90f, 0.18f, 240);
            // Left vertical arm of mitred L-bracket
            emitBevelQuadPrism(buf, 0.0f, 0.0f, arm, arm, arm, 1.0f, 0.0f, 1.0f,
                    0.2f, 3.2f, 0.20f, 0.90f, 0.18f, 240);
            // Raised outer rim moulding along x=0 and y=0
            emitBevelBox(buf, 0.0f, 0.0f, 1.0f, 0.075f, 3.0f, 4.2f, 0.018f, 0.018f, 0.96f, 0.10f, 255);
            emitBevelBox(buf, 0.0f, 0.0f, 0.075f, 1.0f, 3.0f, 4.2f, 0.018f, 0.018f, 0.96f, 0.10f, 255);
            // Domed corner rivet pin
            emitDome(buf, 0.145f, 0.145f, 3.2f, 0.052f, 0.052f, 1.8f, 12, 0.96f, 0.10f);
        });
    }

    private static VertexBuffer buildSpineClipMesh() {
        return ArchiveLamp.uploadMesh(84, buf -> {
            // Curved vertical C-channel spring brass body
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
            // Top & bottom bevelled end caps
            emitBevelBox(buf, 0.04f, 0.0f, 0.96f, 0.06f, 1.0f, 3.6f, 0.05f, 0.02f, 0.85f, 0.25f, 210);
            emitBevelBox(buf, 0.04f, 0.94f, 0.96f, 1.0f, 1.0f, 3.6f, 0.05f, 0.02f, 0.85f, 0.25f, 210);
            // Twin spherical domed brass rivets (top & bottom)
            emitDome(buf, 0.52f, 0.23f, 3.7f, 0.20f, 0.095f, 1.9f, 12, 0.96f, 0.12f);
            emitDome(buf, 0.52f, 0.77f, 3.7f, 0.20f, 0.095f, 1.9f, 12, 0.96f, 0.12f);
        });
    }

    private static VertexBuffer buildSteppedClaspMesh() {
        // Local coords: x in [0..1], y in [-0.5..+0.5] (3 concentric stepped Art Deco chevron triangles)
        return ArchiveLamp.uploadMesh(72, buf -> {
            // Tier 1 (outermost widest triangle)
            emitBevelQuadPrism(buf, 0.0f, -0.50f, 1.00f, -0.03f, 1.00f, 0.03f, 0.0f, 0.50f,
                    0.0f, 1.9f, 0.16f, 0.84f, 0.26f, 205);
            // Dark recessed channel step
            emitBevelQuadPrism(buf, 0.02f, -0.36f, 0.74f, -0.025f, 0.74f, 0.025f, 0.02f, 0.36f,
                    1.8f, 2.3f, 0.10f, 0.46f, 0.70f, 120);
            // Tier 2 (middle stepped chevron)
            emitBevelQuadPrism(buf, 0.03f, -0.31f, 0.66f, -0.02f, 0.66f, 0.02f, 0.03f, 0.31f,
                    2.2f, 3.4f, 0.18f, 0.90f, 0.18f, 235);
            // Tier 3 (innermost high-polish chevron spearhead)
            emitBevelQuadPrism(buf, 0.05f, -0.17f, 0.38f, -0.015f, 0.38f, 0.015f, 0.05f, 0.17f,
                    3.3f, 4.4f, 0.22f, 0.96f, 0.10f, 252);
        });
    }

    private static VertexBuffer buildBookmarkTabMesh(int variant) {
        // Local coords: [0..1] x [0..1], protruding to the left (x=0 is outer tip, x=1 tucks under leather board)
        return ArchiveLamp.uploadMesh(140, buf -> {
            switch (variant) {
                case 0 -> {
                    // Swallowtail V-notch brass tab (upper & lower forked prongs + right body + embossed inner chevron)
                    emitBevelQuadPrism(buf, 0.0f, 0.04f, 0.30f, 0.04f, 0.30f, 0.50f, 0.19f, 0.50f,
                            0.0f, 2.3f, 0.18f, 0.86f, 0.22f, 230);
                    emitBevelQuadPrism(buf, 0.19f, 0.50f, 0.30f, 0.50f, 0.30f, 0.96f, 0.0f, 0.96f,
                            0.0f, 2.3f, 0.18f, 0.86f, 0.22f, 230);
                    emitBevelBox(buf, 0.28f, 0.04f, 1.0f, 0.96f, 0.0f, 2.3f, 0.04f, 0.09f, 0.86f, 0.22f, 235);
                    // Embossed Art Deco inner border & chevron rib
                    emitBevelBox(buf, 0.34f, 0.17f, 0.90f, 0.24f, 2.2f, 2.9f, 0.02f, 0.02f, 0.94f, 0.14f, 245);
                    emitBevelBox(buf, 0.34f, 0.76f, 0.90f, 0.83f, 2.2f, 2.9f, 0.02f, 0.02f, 0.94f, 0.14f, 245);
                    emitBevelQuadPrism(buf, 0.35f, 0.22f, 0.42f, 0.22f, 0.30f, 0.50f, 0.23f, 0.50f,
                            2.2f, 2.9f, 0.18f, 0.94f, 0.14f, 245);
                    emitBevelQuadPrism(buf, 0.23f, 0.50f, 0.30f, 0.50f, 0.42f, 0.78f, 0.35f, 0.78f,
                            2.2f, 2.9f, 0.18f, 0.94f, 0.14f, 245);
                }
                case 1 -> {
                    // Rectangular brass tab with 3D embossed Greek-key meander relief (1:1 middle tab in Image 1)
                    emitBevelBox(buf, 0.03f, 0.04f, 1.0f, 0.96f, 0.0f, 2.3f, 0.05f, 0.09f, 0.84f, 0.25f, 230);
                    // Sunken antiqued Greek-key well + raised brass labyrinth bars
                    emitBevelBox(buf, 0.10f, 0.18f, 0.48f, 0.82f, 2.2f, 2.45f, 0.01f, 0.01f, 0.45f, 0.72f, 115);
                    emitBevelBox(buf, 0.12f, 0.20f, 0.46f, 0.28f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.12f, 0.72f, 0.46f, 0.80f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.12f, 0.20f, 0.18f, 0.62f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.24f, 0.38f, 0.30f, 0.80f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                    emitBevelBox(buf, 0.18f, 0.46f, 0.40f, 0.54f, 2.4f, 3.1f, 0.01f, 0.01f, 0.95f, 0.12f, 250);
                }
                case 2 -> {
                    // Chamfered brass plate with recessed nameplate & twin 3D micro-rivets
                    emitBevelQuadPrism(buf, 0.12f, 0.04f, 1.0f, 0.04f, 1.0f, 0.96f, 0.12f, 0.96f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.22f, 235);
                    emitBevelQuadPrism(buf, 0.03f, 0.20f, 0.13f, 0.04f, 0.13f, 0.96f, 0.03f, 0.80f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.22f, 235);
                    emitBevelBox(buf, 0.18f, 0.20f, 0.88f, 0.80f, 2.2f, 2.55f, 0.02f, 0.03f, 0.55f, 0.56f, 145);
                    emitDome(buf, 0.13f, 0.30f, 2.3f, 0.035f, 0.075f, 1.1f, 10, 0.96f, 0.12f);
                    emitDome(buf, 0.13f, 0.70f, 2.3f, 0.035f, 0.075f, 1.1f, 10, 0.96f, 0.12f);
                }
                case 3 -> {
                    // Octagonal luggage-tag brass tab with TRUE 3D pierced diamond keyhole cutout!
                    // Built from 4 bevelled quads surrounding the open diamond hole at (cx=0.23, cy=0.50)
                    float hcx = 0.23f, hcy = 0.50f, hrx = 0.095f, hry = 0.22f;
                    // Left chamfered nose -> hole left
                    emitBevelQuadPrism(buf, 0.03f, 0.26f, 0.14f, 0.05f, hcx, hcy - hry, hcx - hrx, hcy,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, 0.03f, 0.26f, hcx - hrx, hcy, hcx, hcy + hry, 0.03f, 0.74f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, 0.03f, 0.74f, hcx, hcy + hry, 0.42f, 0.95f, 0.14f, 0.95f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    // Top & bottom bridges around diamond hole
                    emitBevelQuadPrism(buf, 0.14f, 0.05f, 0.44f, 0.05f, hcx + hrx, hcy, hcx, hcy - hry,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    emitBevelQuadPrism(buf, hcx, hcy + hry, hcx + hrx, hcy, 0.44f, 0.95f, 0.42f, 0.95f,
                            0.0f, 2.3f, 0.16f, 0.86f, 0.23f, 232);
                    // Right main plate
                    emitBevelQuadPrism(buf, hcx + hrx, hcy, 0.44f, 0.05f, 1.0f, 0.05f, 1.0f, 0.50f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.23f, 235);
                    emitBevelQuadPrism(buf, hcx + hrx, hcy, 1.0f, 0.50f, 1.0f, 0.95f, 0.44f, 0.95f,
                            0.0f, 2.3f, 0.14f, 0.86f, 0.23f, 235);
                }
                default -> {
                    // Pointed luggage-tag brass tab with TRUE 3D pierced eyelet hole + raised brass grommet ring!
                    float ecx = 0.22f, ecy = 0.50f;
                    int segs = 12;
                    float rInX = 0.065f, rInY = 0.165f;
                    float rGromX = 0.105f, rGromY = 0.265f;
                    // Outer pointed tag ring surrounding the pierced eyelet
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
                        // Raised brass grommet collar around the eyelet hole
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
        float ix0 = Math.min((x0 + x1) * 0.5f - 0.001f, x0 + bx);
        float ix1 = Math.max((x0 + x1) * 0.5f + 0.001f, x1 - bx);
        float iy0 = Math.min((y0 + y1) * 0.5f - 0.001f, y0 + by);
        float iy1 = Math.max((y0 + y1) * 0.5f + 0.001f, y1 - by);
        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 215;

        // Top table (+Z)
        emitQuad(buf, ix0, iy0, z1, ix1, iy0, z1, ix1, iy1, z1, ix0, iy1, z1, r, gCol, b, ao8, 0.0f, 0.0f, 1.0f);
        // 4 chamfered bevel slopes
        emitQuad(buf, x0, y0, z0, x1, y0, z0, ix1, iy0, z1, ix0, iy0, z1, r, gCol, b, ao8, 0.0f, -0.707f, 0.707f);
        emitQuad(buf, ix0, iy1, z1, ix1, iy1, z1, x1, y1, z0, x0, y1, z0, r, gCol, b, ao8, 0.0f, 0.707f, 0.707f);
        emitQuad(buf, x0, y1, z0, x0, y0, z0, ix0, iy0, z1, ix0, iy1, z1, r, gCol, b, ao8, -0.707f, 0.0f, 0.707f);
        emitQuad(buf, ix1, iy0, z1, x1, y0, z0, x1, y1, z0, ix1, iy1, z1, r, gCol, b, ao8, 0.707f, 0.0f, 0.707f);
    }

    private static void emitTaperedPrism(BufferBuilder buf,
                                         float x0, float y0, float x1, float y1,
                                         float x2, float y2, float x3, float y3,
                                         float z0, float z1, float inset,
                                         float polish, float patina, int ao8) {
        // Order: (x0,y0) bottom-left, (x1,y1) bottom-right, (x3,y3) top-right, (x2,y2) top-left
        emitBevelQuadPrism(buf, x2, y2, x3, y3, x1, y1, x0, y0, z0, z1, inset, polish, patina, ao8);
    }

    private static void emitBevelQuadPrism(BufferBuilder buf,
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
        emitQuad(buf, ix0, iy0, z1, ix1, iy1, z1, ix2, iy2, z1, ix3, iy3, z1, r, gCol, b, ao8, 0.0f, 0.0f, 1.0f);
        emitSideBevel(buf, x0, y0, x1, y1, ix1, iy1, ix0, iy0, z0, z1, cx, cy, r, gCol, b, ao8);
        emitSideBevel(buf, x1, y1, x2, y2, ix2, iy2, ix1, iy1, z0, z1, cx, cy, r, gCol, b, ao8);
        emitSideBevel(buf, x2, y2, x3, y3, ix3, iy3, ix2, iy2, z0, z1, cx, cy, r, gCol, b, ao8);
        emitSideBevel(buf, x3, y3, x0, y0, ix0, iy0, ix3, iy3, z0, z1, cx, cy, r, gCol, b, ao8);
    }

    private static void emitSideBevel(BufferBuilder buf,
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
        emitQuad(buf, ax, ay, z0, bx, by, z0, ibx, iby, z1, iax, iay, z1, r, gCol, b, Math.max(90, ao8 - 25), nx, ny, nz);
    }

    private static void emitHorizontalCylinder(BufferBuilder buf, float x0, float x1, float cy, float ry,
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

            ArchiveLamp.putV(buf, x0, y0, z0, r, gCol, b, 255, 0.0f, v0, ArchiveLamp.MAT_CAST_BRASS, 240, -0.08f, ny0, nz0);
            ArchiveLamp.putV(buf, x1, y0, z0, r, gCol, b, 255, 1.0f, v0, ArchiveLamp.MAT_CAST_BRASS, 240, 0.08f, ny0, nz0);
            ArchiveLamp.putV(buf, x1, y1, z1, r, gCol, b, 255, 1.0f, v1, ArchiveLamp.MAT_CAST_BRASS, 240, 0.08f, ny1, nz1);
            ArchiveLamp.putV(buf, x0, y1, z1, r, gCol, b, 255, 0.0f, v1, ArchiveLamp.MAT_CAST_BRASS, 240, -0.08f, ny1, nz1);
        }
    }

    private static void emitDome(BufferBuilder buf, float cx, float cy, float baseZ,
                                 float rx, float ry, float heightZ, int slices, float polish, float patina) {
        int r = Math.round(polish * 255), gCol = Math.round(patina * 255), b = 240;
        int rings = 5;
        for (int i = 0; i < rings; i++) {
            float p0 = (i / (float) rings) * Mth.HALF_PI;
            float p1 = ((i + 1) / (float) rings) * Mth.HALF_PI;
            float cp0 = Mth.cos(p0), sp0 = Mth.sin(p0);
            float cp1 = Mth.cos(p1), sp1 = Mth.sin(p1);
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices;
                float u1 = (j + 1) / (float) slices;
                float a0 = u0 * Mth.TWO_PI;
                float a1 = u1 * Mth.TWO_PI;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                ArchiveLamp.putV(buf, cx + rx * cp0 * c0, cy + ry * cp0 * s0, baseZ + heightZ * sp0,
                        r, gCol, b, 255, u0, sp0, ArchiveLamp.MAT_CAST_BRASS, 250, cp0 * c0, cp0 * s0, sp0);
                ArchiveLamp.putV(buf, cx + rx * cp0 * c1, cy + ry * cp0 * s1, baseZ + heightZ * sp0,
                        r, gCol, b, 255, u1, sp0, ArchiveLamp.MAT_CAST_BRASS, 250, cp0 * c1, cp0 * s1, sp0);
                ArchiveLamp.putV(buf, cx + rx * cp1 * c1, cy + ry * cp1 * s1, baseZ + heightZ * sp1,
                        r, gCol, b, 255, u1, sp1, ArchiveLamp.MAT_CAST_BRASS, 250, cp1 * c1, cp1 * s1, sp1);
                ArchiveLamp.putV(buf, cx + rx * cp1 * c0, cy + ry * cp1 * s0, baseZ + heightZ * sp1,
                        r, gCol, b, 255, u0, sp1, ArchiveLamp.MAT_CAST_BRASS, 250, cp1 * c0, cp1 * s0, sp1);
            }
        }
    }

    private static void emitQuad(BufferBuilder buf,
                                 float x0, float y0, float z0,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float x3, float y3, float z3,
                                 int r, int gCol, int b, int ao8,
                                 float nx, float ny, float nz) {
        ArchiveLamp.putV(buf, x0, y0, z0, r, gCol, b, 255, x0, y0, ArchiveLamp.MAT_CAST_BRASS, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x1, y1, z1, r, gCol, b, 255, x1, y1, ArchiveLamp.MAT_CAST_BRASS, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x2, y2, z2, r, gCol, b, 255, x2, y2, ArchiveLamp.MAT_CAST_BRASS, ao8, nx, ny, nz);
        ArchiveLamp.putV(buf, x3, y3, z3, r, gCol, b, 255, x3, y3, ArchiveLamp.MAT_CAST_BRASS, ao8, nx, ny, nz);
    }
}
