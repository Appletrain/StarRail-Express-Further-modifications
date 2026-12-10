package com.habitrain.core.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Procedural 3D Relief &amp; Articulated Mechanism Renderer for Dossier Item Artifacts.
 */
final class ArchiveItemModel3D {

    static final int MAT_MATTE = 0;
    static final int MAT_BRASS = 1;
    static final int MAT_STEEL = 2;
    static final int MAT_GLASS = 3;
    static final int MAT_WOOD = 4;

    private static final int MAX_CACHE_ENTRIES = 192;
    private static final int MAX_RELIEF_GRID = 48;

    private enum Mechanism {
        NONE,
        POCKET_WATCH,
        COMPASS,
        APOTHECARY_VIAL
    }

    private record CacheKey(Item item, int tintSignature) {
    }

    private static final class CachedItemMesh implements AutoCloseable {
        final @Nullable VertexBuffer vbo;
        final boolean usesBlockAtlas;
        final Mechanism mechanism;

        CachedItemMesh(@Nullable VertexBuffer vbo, boolean usesBlockAtlas, Mechanism mechanism) {
            this.vbo = vbo;
            this.usesBlockAtlas = usesBlockAtlas;
            this.mechanism = mechanism;
        }

        @Override
        public void close() {
            if (vbo != null) {
                vbo.close();
            }
        }
    }

    private static @Nullable ResourceManager lastResourceManager;
    private static final Map<CacheKey, CachedItemMesh> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, CachedItemMesh> eldest) {
            if (size() > MAX_CACHE_ENTRIES) {
                eldest.getValue().close();
                return true;
            }
            return false;
        }
    };

    private static @Nullable VertexBuffer watchHandMesh;
    private static @Nullable VertexBuffer compassNeedleMesh;
    private static final Matrix4f ScratchMV = new Matrix4f();
    private static final Matrix4f ScratchPart = new Matrix4f();
    private static final Matrix4f ScratchInvPose = new Matrix4f();
    private static final Vector4f ScratchVec4 = new Vector4f();
    private static final Vector3f ScratchDir = new Vector3f();

    private ArchiveItemModel3D() {
    }

    static void closeShared() {
        for (CachedItemMesh m : CACHE.values()) {
            m.close();
        }
        CACHE.clear();
        if (watchHandMesh != null) {
            watchHandMesh.close();
            watchHandMesh = null;
        }
        if (compassNeedleMesh != null) {
            compassNeedleMesh.close();
            compassNeedleMesh = null;
        }
    }

    /**
     * Pure deterministic inverse-pose transformation mapping screen-space lamp position and 2D beam axis
     * into the current GUI pose local space (including tilted tickets under {@code rotateZ(angle)}).
     *
     * @return {@code [localLampX, localLampY, localLampZ, localBeamX, localBeamY]}
     */
    static float[] transformLampToLocal(Matrix4f poseMat, float lampX, float lampY, float lampZ,
                                        float beamX, float beamY) {
        Matrix4f inv = new Matrix4f(poseMat).invert();
        Vector4f lp = inv.transform(new Vector4f(lampX, lampY, lampZ, 1.0f));
        Vector3f bd = inv.transformDirection(new Vector3f(beamX, beamY, 0.0f));
        float len2 = bd.x * bd.x + bd.y * bd.y;
        float bx = len2 > 1e-6f ? bd.x / Mth.sqrt(len2) : 0.84f;
        float by = len2 > 1e-6f ? bd.y / Mth.sqrt(len2) : 0.54f;
        return new float[]{lp.x, lp.y, lp.z, bx, by};
    }

    static int classifyTexelMaterial(String itemPath, int r, int g, int b, int a) {
        String p = itemPath == null ? "" : itemPath.toLowerCase(Locale.ROOT);
        float rf = r / 255.0f, gf = g / 255.0f, bf = b / 255.0f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;
        float sat = max <= 0.001f ? 0.0f : delta / max;

        float hue = 0.0f;
        if (delta > 0.001f) {
            if (max == rf) hue = ((gf - bf) / delta) % 6.0f;
            else if (max == gf) hue = ((bf - rf) / delta) + 2.0f;
            else hue = ((rf - gf) / delta) + 4.0f;
            hue *= 60.0f;
            if (hue < 0.0f) hue += 360.0f;
        }

        boolean isVialItem = p.contains("potion") || p.contains("bottle") || p.contains("vial")
                || p.contains("elixir") || p.contains("poison") || p.contains("antidote") || p.contains("glass");
        boolean isBrassItem = p.contains("key") || p.contains("clock") || p.contains("watch")
                || p.contains("coin") || p.contains("gold") || p.contains("brass") || p.contains("bell")
                || p.contains("spyglass") || p.contains("horn");
        boolean isWeaponOrTool = p.contains("revolver") || p.contains("pistol") || p.contains("derringer")
                || p.contains("gun") || p.contains("rifle") || p.contains("sniper") || p.contains("knife")
                || p.contains("dagger") || p.contains("sword") || p.contains("blade") || p.contains("crowbar")
                || p.contains("lockpick") || p.contains("iron") || p.contains("chain") || p.contains("shears")
                || p.contains("grenade") || p.contains("scope") || p.contains("compass")
                || p.contains("defibrillator") || p.contains("pacemaker");

        if (a < 242) {
            return MAT_GLASS;
        }
        if (isVialItem) {
            if (hue >= 16.0f && hue <= 44.0f && sat >= 0.34f && max < 0.76f) {
                return MAT_WOOD;
            }
            return MAT_GLASS;
        }
        if (isBrassItem) {
            if (sat < 0.14f && max > 0.78f) {
                return MAT_MATTE;
            }
            if (hue >= 22.0f && hue <= 64.0f && sat >= 0.18f) {
                return MAT_BRASS;
            }
        }
        if (isWeaponOrTool) {
            if (hue >= 12.0f && hue <= 42.0f && sat >= 0.32f && max < 0.75f) {
                return MAT_WOOD;
            }
            if (hue >= 34.0f && hue <= 60.0f && sat >= 0.42f && max > 0.45f) {
                return MAT_BRASS;
            }
            if (sat <= 0.32f || (hue >= 190.0f && hue <= 245.0f && sat <= 0.48f)) {
                return MAT_STEEL;
            }
        }

        if (hue >= 35.0f && hue <= 58.0f && sat >= 0.42f && max >= 0.42f) {
            return MAT_BRASS;
        }
        if (sat <= 0.12f && max >= 0.24f && max <= 0.86f && (p.contains("metal") || p.contains("steel") || p.contains("wrench"))) {
            return MAT_STEEL;
        }
        if (hue >= 15.0f && hue <= 38.0f && sat >= 0.35f && max >= 0.22f && max <= 0.68f
                && (p.contains("bat") || p.contains("wood") || p.contains("staff") || p.contains("club"))) {
            return MAT_WOOD;
        }
        return MAT_MATTE;
    }

    private static Mechanism detectMechanism(String itemPath) {
        if (itemPath == null) return Mechanism.NONE;
        String p = itemPath.toLowerCase(Locale.ROOT);
        if (p.equals("clock") || p.endsWith("_clock") || p.contains("watch")) {
            return Mechanism.POCKET_WATCH;
        }
        if (p.equals("compass") || p.endsWith("_compass")) {
            return Mechanism.COMPASS;
        }
        if (p.contains("potion") || p.contains("bottle") || p.contains("vial") || p.contains("elixir")) {
            return Mechanism.APOTHECARY_VIAL;
        }
        return Mechanism.NONE;
    }

    static void renderItemSpecimen(GuiGraphics g, @Nullable Font font, @Nullable ItemStack stack,
                                   float cx, float cy, float boxSize,
                                   float hover, float reveal01, float alpha,
                                   boolean showDecorations, boolean lightweight) {
        renderItemSpecimen(g, font, stack, cx, cy, boxSize, hover, reveal01, alpha, showDecorations, lightweight, 0, 0.0f);
    }

    static void renderItemSpecimen(GuiGraphics g, @Nullable Font font, @Nullable ItemStack stack,
                                   float cx, float cy, float boxSize,
                                   float hover, float reveal01, float alpha,
                                   boolean showDecorations, boolean lightweight,
                                   int fluoRgb, float fluoStrength) {
        if (stack == null || stack.isEmpty() || alpha <= 0.05f || boxSize <= 4.0f) return;
        ShaderInstance shader = TicketShaders.archiveItem();
        Minecraft mc = Minecraft.getInstance();
        if (shader == null || mc == null || mc.getResourceManager() == null) {
            renderVanillaFallback(g, font, stack, cx, cy, boxSize, showDecorations);
            return;
        }

        if (mc.getResourceManager() != lastResourceManager) {
            closeShared();
            lastResourceManager = mc.getResourceManager();
        }

        CachedItemMesh mesh = resolveOrBuildMesh(mc, stack);
        if (mesh == null || mesh.vbo == null) {
            renderVanillaFallback(g, font, stack, cx, cy, boxSize, showDecorations);
            return;
        }

        float timeSec = (Util.getMillis() % 3600_000L) / 1000.0f;
        float rev = Mth.clamp(reveal01, 0.0f, 1.0f);
        float hv = lightweight ? 0.0f : Mth.clamp(hover, 0.0f, 1.0f);

        float settleLift = (1.0f - rev) * 5.5f;
        float hoverLift = hv * 3.8f;
        float totalLiftZ = settleLift + hoverLift;

        float yawRad = (1.0f - rev) * 0.22f + hv * (0.24f + 0.09f * Mth.sin(timeSec * 2.8f));
        float pitchRad = -(1.0f - rev) * 0.16f - hv * (0.17f - 0.05f * Mth.cos(timeSec * 2.3f));
        float rollRad = 0.0f;
        if (mesh.mechanism == Mechanism.APOTHECARY_VIAL && !lightweight) {
            rollRad = hv * 0.08f * Mth.sin(timeSec * 3.6f);
        }
        float scale = boxSize * (1.0f + 0.065f * hv);

        boolean managed = ArchiveHardware3D.isFrameDepthManaged();
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        RenderSystem.disableCull();

        try {
            Matrix4f poseMat = g.pose().last().pose();
            ScratchInvPose.set(poseMat).invert();
            ScratchMV.set(RenderSystem.getModelViewMatrix()).mul(poseMat);
            Matrix4f proj = RenderSystem.getProjectionMatrix();

            ScratchVec4.set(ArchiveMaterial.lampX(), ArchiveMaterial.lampY(), 110.0f, 1.0f).mul(ScratchInvPose);
            ScratchDir.set(ArchiveMaterial.beamDirX(), ArchiveMaterial.beamDirY(), 0.0f).mulDirection(ScratchInvPose);
            float dirLen2 = ScratchDir.x * ScratchDir.x + ScratchDir.y * ScratchDir.y;
            float localBeamX = dirLen2 > 1e-6f ? ScratchDir.x / Mth.sqrt(dirLen2) : ArchiveMaterial.beamDirX();
            float localBeamY = dirLen2 > 1e-6f ? ScratchDir.y / Mth.sqrt(dirLen2) : ArchiveMaterial.beamDirY();

            ScratchPart.identity()
                    .translate(cx, cy - hv * 0.8f, totalLiftZ)
                    .rotateZ(rollRad)
                    .rotateY(yawRad)
                    .rotateX(pitchRad)
                    .scale(scale, scale, scale * 0.28f);

            float depthBase = managed ? ArchiveHardware3D.allocateDepthBand(48.0f) : 158.0f;
            shader.safeGetUniform("LampLight").set(
                    ScratchVec4.x, ScratchVec4.y, ScratchVec4.z, ArchiveMaterial.lampIntensity());
            shader.safeGetUniform("ItemAnim").set(timeSec, hv, alpha, ArchiveMaterial.lampWarmth());
            shader.safeGetUniform("BeamDir").set(
                    localBeamX, localBeamY,
                    (float) ArchiveMaterial.screenW(), (float) ArchiveMaterial.screenH());
            float clampedFluo = Mth.clamp(fluoStrength, 0.0f, 1.25f);
            float fr = clampedFluo > 0.001f ? ((fluoRgb >>> 16) & 0xFF) / 255.0f : 0.0f;
            float fg = clampedFluo > 0.001f ? ((fluoRgb >>> 8) & 0xFF) / 255.0f : 0.0f;
            float fb = clampedFluo > 0.001f ? (fluoRgb & 0xFF) / 255.0f : 0.0f;
            shader.safeGetUniform("FluoGlow").set(fr, fg, fb, clampedFluo);
            float dark = ArchiveMaterial.lampDarkness();
            if (dark > 0.001f) {
                ScratchVec4.set(cx, cy, 0.0f, 1.0f).mul(poseMat);
                float[] moon = ArchiveMaterial.evalMoonlightFullScreen(ScratchVec4.x, ScratchVec4.y);
                ScratchDir.set(moon[2] * 0.65f, -0.56f, 0.0f).mulDirection(ScratchInvPose);
                shader.safeGetUniform("NightMoon").set(moon[0], moon[1], ScratchDir.x, dark);
            } else {
                shader.safeGetUniform("NightMoon").set(0.0f, 0.0f, 0.0f, 0.0f);
            }
            shader.safeGetUniform("UseTex").set(mesh.usesBlockAtlas ? 1 : 0);
            shader.safeGetUniform("DepthBase").set(depthBase);
            shader.safeGetUniform("PartMat").set(ScratchPart);

            // Pass 0: Directional 3D silhouette shadow cast onto the paper plaque / ticket
            RenderSystem.disableDepthTest();
            shader.safeGetUniform("PassMode").set(0);
            mesh.vbo.bind();
            mesh.vbo.drawWithShader(ScratchMV, proj, shader);

            // Pass 1: Hardware depth-tested 3D sculptural relief mesh
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            if (!managed) {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            }
            shader.safeGetUniform("PassMode").set(1);
            mesh.vbo.bind();
            mesh.vbo.drawWithShader(ScratchMV, proj, shader);

            // Pass 2: Articulated 3D moving sub-parts (Pocket Watch hands / Compass magnetic needle)
            if (mesh.mechanism == Mechanism.POCKET_WATCH || mesh.mechanism == Mechanism.COMPASS) {
                drawArticulatedMechanismHands(proj, shader, mesh.mechanism, cx, cy - hv * 0.8f,
                        totalLiftZ, rollRad, yawRad, pitchRad, scale, timeSec, lightweight);
            }
        } finally {
            VertexBuffer.unbind();
            if (!managed) {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            }
            RenderSystem.disableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }

        if (showDecorations && font != null && (stack.getCount() > 1 || stack.isBarVisible())) {
            float decScale = boxSize / 16.0f;
            g.pose().pushPose();
            try {
                g.pose().translate(cx - 8.0f * decScale, cy - 8.0f * decScale, 0.0f);
                g.pose().scale(decScale, decScale, 1.0f);
                g.renderItemDecorations(font, stack, 0, 0);
            } finally {
                g.pose().popPose();
            }
        }
    }

    private static void drawArticulatedMechanismHands(Matrix4f proj, ShaderInstance shader, Mechanism mech,
                                                      float cx, float cy, float liftZ,
                                                      float rollRad, float yawRad, float pitchRad,
                                                      float scale, float timeSec, boolean lightweight) {
        shader.safeGetUniform("UseTex").set(0);

        if (mech == Mechanism.POCKET_WATCH) {
            if (watchHandMesh == null) {
                watchHandMesh = buildWatchHandMesh();
            }
            float tickSec = lightweight ? 10.0f : (float) Math.floor(timeSec * 4.0f) / 4.0f;
            float secAng = (tickSec % 60.0f) / 60.0f * Mth.TWO_PI;
            float minAng = ((timeSec / 12.0f) % 60.0f) / 60.0f * Mth.TWO_PI + 1.05f;
            float hourAng = ((timeSec / 144.0f) % 12.0f) / 12.0f * Mth.TWO_PI - 0.88f;

            emitHandTransform(watchHandMesh, proj, shader, cx, cy, liftZ, rollRad, yawRad, pitchRad, scale,
                    0.0f, 0.05f, hourAng, 0.15f, 0.030f);
            emitHandTransform(watchHandMesh, proj, shader, cx, cy, liftZ, rollRad, yawRad, pitchRad, scale,
                    0.0f, 0.05f, minAng, 0.21f, 0.024f);
            emitHandTransform(watchHandMesh, proj, shader, cx, cy, liftZ, rollRad, yawRad, pitchRad, scale,
                    0.0f, 0.05f, secAng, 0.22f, 0.015f);
        } else {
            if (compassNeedleMesh == null) {
                compassNeedleMesh = buildCompassNeedleMesh();
            }
            float needleAng = lightweight ? -0.42f
                    : -0.42f + 0.17f * Mth.sin(timeSec * 2.4f) + 0.06f * Mth.cos(timeSec * 4.1f);
            emitHandTransform(compassNeedleMesh, proj, shader, cx, cy, liftZ, rollRad, yawRad, pitchRad, scale,
                    0.0f, 0.015f, needleAng, 0.23f, 0.038f);
        }
    }

    private static void emitHandTransform(VertexBuffer handVbo, Matrix4f proj, ShaderInstance shader,
                                          float cx, float cy, float liftZ,
                                          float rollRad, float yawRad, float pitchRad, float scale,
                                          float offX, float offY, float handAngle, float len, float wid) {
        ScratchPart.identity()
                .translate(cx, cy, liftZ)
                .rotateZ(rollRad)
                .rotateY(yawRad)
                .rotateX(pitchRad)
                .scale(scale, scale, scale * 0.28f)
                .translate(offX, offY, 0.42f)
                .rotateZ(handAngle)
                .scale(wid, len, 1.0f);
        shader.safeGetUniform("PartMat").set(ScratchPart);
        handVbo.bind();
        handVbo.drawWithShader(ScratchMV, proj, shader);
    }

    private static VertexBuffer buildWatchHandMesh() {
        int packedMat = (240 << 4) | MAT_BRASS;
        int rough = 42;
        int byteCap = 6 * 4 * DefaultVertexFormat.BLOCK.getVertexSize();
        VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(byteCap)) {
            BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            putItemV(buf, -0.5f, 0.14f, 0.14f, 64, 46, 24, 255, 0.5f, 0.5f, packedMat, rough, -0.5f, 0.0f, 0.86f);
            putItemV(buf, 0.5f, 0.14f, 0.14f, 64, 46, 24, 255, 0.5f, 0.5f, packedMat, rough, 0.5f, 0.0f, 0.86f);
            putItemV(buf, 0.22f, -1.0f, 0.20f, 232, 186, 98, 255, 0.5f, 0.5f, packedMat, rough, 0.3f, -0.2f, 0.92f);
            putItemV(buf, -0.22f, -1.0f, 0.20f, 232, 186, 98, 255, 0.5f, 0.5f, packedMat, rough, -0.3f, -0.2f, 0.92f);
            try (MeshData data = buf.buildOrThrow()) {
                gpu.bind();
                gpu.upload(data);
            }
            return gpu;
        } catch (RuntimeException | Error e) {
            gpu.close();
            throw e;
        } finally {
            VertexBuffer.unbind();
        }
    }

    /** Two-tone 3D magnetic diamond compass needle: vermilion-enamel north tip (-Y) + counterweighted brass south tail (+Y). */
    private static VertexBuffer buildCompassNeedleMesh() {
        int packedRed = (60 << 4) | MAT_MATTE;
        int packedBrass = (242 << 4) | MAT_BRASS;
        int byteCap = 12 * 4 * DefaultVertexFormat.BLOCK.getVertexSize();
        VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(byteCap)) {
            BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            // North pointer (-Y): crisp vermilion red diamond spear
            putItemV(buf, -0.55f, 0.0f, 0.16f, 212, 46, 36, 255, 0.5f, 0.5f, packedRed, 65, -0.45f, 0.0f, 0.89f);
            putItemV(buf, 0.55f, 0.0f, 0.16f, 212, 46, 36, 255, 0.5f, 0.5f, packedRed, 65, 0.45f, 0.0f, 0.89f);
            putItemV(buf, 0.16f, -1.0f, 0.22f, 242, 74, 58, 255, 0.5f, 0.5f, packedRed, 65, 0.25f, -0.2f, 0.95f);
            putItemV(buf, -0.16f, -1.0f, 0.22f, 242, 74, 58, 255, 0.5f, 0.5f, packedRed, 65, -0.25f, -0.2f, 0.95f);

            // South tail (+Y): polished Orient brass counterweight
            putItemV(buf, -0.50f, 0.0f, 0.15f, 218, 174, 86, 255, 0.5f, 0.5f, packedBrass, 46, -0.45f, 0.0f, 0.89f);
            putItemV(buf, -0.18f, 0.72f, 0.18f, 184, 142, 66, 255, 0.5f, 0.5f, packedBrass, 46, -0.25f, 0.2f, 0.95f);
            putItemV(buf, 0.18f, 0.72f, 0.18f, 184, 142, 66, 255, 0.5f, 0.5f, packedBrass, 46, 0.25f, 0.2f, 0.95f);
            putItemV(buf, 0.50f, 0.0f, 0.15f, 218, 174, 86, 255, 0.5f, 0.5f, packedBrass, 46, 0.45f, 0.0f, 0.89f);

            // Central brass pivot jewel cap
            putItemV(buf, -0.42f, -0.14f, 0.24f, 246, 214, 134, 255, 0.5f, 0.5f, packedBrass, 32, 0.0f, 0.0f, 1.0f);
            putItemV(buf, 0.42f, -0.14f, 0.24f, 246, 214, 134, 255, 0.5f, 0.5f, packedBrass, 32, 0.0f, 0.0f, 1.0f);
            putItemV(buf, 0.42f, 0.14f, 0.24f, 246, 214, 134, 255, 0.5f, 0.5f, packedBrass, 32, 0.0f, 0.0f, 1.0f);
            putItemV(buf, -0.42f, 0.14f, 0.24f, 246, 214, 134, 255, 0.5f, 0.5f, packedBrass, 32, 0.0f, 0.0f, 1.0f);

            try (MeshData data = buf.buildOrThrow()) {
                gpu.bind();
                gpu.upload(data);
            }
            return gpu;
        } catch (RuntimeException | Error e) {
            gpu.close();
            throw e;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static void renderVanillaFallback(GuiGraphics g, @Nullable Font font, ItemStack stack,
                                              float cx, float cy, float boxSize, boolean showDecorations) {
        float itemScale = boxSize / 16.0f;
        g.pose().pushPose();
        try {
            g.pose().translate(cx - 8.0f * itemScale, cy - 8.0f * itemScale, 0.0f);
            g.pose().scale(itemScale, itemScale, 1.0f);
            g.renderItem(stack, 0, 0);
            if (showDecorations && font != null) {
                g.renderItemDecorations(font, stack, 0, 0);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static int resolveItemTint(ItemStack stack, int tintIndex) {
        if (tintIndex < 0) return 0xFFFFFFFF;
        try {
            ItemColor provider = ColorProviderRegistry.ITEM.get(stack.getItem());
            if (provider != null) {
                return provider.getColor(stack, tintIndex);
            }
        } catch (Throwable ignored) {
        }
        return 0xFFFFFFFF;
    }

    private static @Nullable CachedItemMesh resolveOrBuildMesh(Minecraft mc, ItemStack stack) {
        int tint0 = resolveItemTint(stack, 0);
        int tint1 = resolveItemTint(stack, 1);
        int sig = tint0 * 31 + tint1;
        CacheKey key = new CacheKey(stack.getItem(), sig);
        CachedItemMesh existing = CACHE.get(key);
        if (existing != null) {
            return existing;
        }

        CachedItemMesh built = buildMeshForStack(mc, stack);
        CACHE.put(key, built);
        return built;
    }

    private static CachedItemMesh buildMeshForStack(Minecraft mc, ItemStack stack) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemPath = itemId != null ? itemId.getPath() : "";
        Mechanism mech = detectMechanism(itemPath);

        try {
            BakedModel model = mc.getItemRenderer().getItemModelShaper().getItemModel(stack);
            if (model != null && model.getOverrides() != null) {
                BakedModel resolved = model.getOverrides().resolve(model, stack, mc.level, mc.player, 0);
                if (resolved != null) model = resolved;
            }
            if (model == null || model == mc.getModelManager().getMissingModel()) {
                return new CachedItemMesh(null, false, Mechanism.NONE);
            }

            if (!model.isGui3d()) {
                int[][] argbGrid = extractCompositedSpriteGrid(mc, stack, model, mech);
                if (argbGrid != null) {
                    VertexBuffer reliefVbo = buildSculpturalReliefVbo(argbGrid, itemPath);
                    if (reliefVbo != null) {
                        return new CachedItemMesh(reliefVbo, false, mech);
                    }
                }
            }

            VertexBuffer baked3DVbo = buildFrom3DBakedModel(mc, stack, model, itemPath);
            if (baked3DVbo != null) {
                return new CachedItemMesh(baked3DVbo, true, mech);
            }
        } catch (Throwable ignored) {
        }
        return new CachedItemMesh(null, false, Mechanism.NONE);
    }

    private static int @Nullable [][] extractCompositedSpriteGrid(Minecraft mc, ItemStack stack,
                                                                  BakedModel model, Mechanism mech) {
        RandomSource rng = RandomSource.create(42L);
        List<BakedQuad> southQuads = new ArrayList<>();
        List<BakedQuad> dirSouth = model.getQuads(null, Direction.SOUTH, rng);
        if (dirSouth != null) southQuads.addAll(dirSouth);
        List<BakedQuad> unculled = model.getQuads(null, null, rng);
        if (unculled != null) {
            for (BakedQuad q : unculled) {
                if (q != null && q.getDirection() == Direction.SOUTH) {
                    southQuads.add(q);
                }
            }
        }

        record LayerEntry(TextureAtlasSprite sprite, int tintRgb) {
        }
        List<LayerEntry> layers = new ArrayList<>();
        for (BakedQuad q : southQuads) {
            TextureAtlasSprite sp = q.getSprite();
            if (sp == null || MissingTextureAtlasSprite.getLocation().equals(sp.contents().name())) continue;
            int tint = q.isTinted() ? resolveItemTint(stack, q.getTintIndex()) : 0xFFFFFFFF;
            boolean dup = false;
            for (LayerEntry e : layers) {
                if (e.sprite.contents().name().equals(sp.contents().name()) && e.tintRgb == tint) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                layers.add(new LayerEntry(sp, tint));
            }
        }

        if (layers.isEmpty()) {
            TextureAtlasSprite p = model.getParticleIcon();
            if (p != null && !MissingTextureAtlasSprite.getLocation().equals(p.contents().name())) {
                layers.add(new LayerEntry(p, resolveItemTint(stack, 0)));
            }
        }
        if (layers.isEmpty()) return null;

        int gridW = 0;
        int gridH = 0;
        int[][] canvas = null;

        for (LayerEntry layer : layers) {
            ResourceLocation spName = layer.sprite.contents().name();
            ResourceLocation pngLoc = ResourceLocation.fromNamespaceAndPath(
                    spName.getNamespace(), "textures/" + spName.getPath() + ".png");
            Optional<Resource> res = mc.getResourceManager().getResource(pngLoc);
            if (res.isEmpty()) continue;

            try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
                int srcW = img.getWidth();
                int srcH = img.getHeight();
                if (srcW <= 0 || srcH <= 0) continue;
                if (srcH > srcW && srcH % srcW == 0) {
                    srcH = srcW;
                }
                if (canvas == null) {
                    int step = Math.max(1, (Math.max(srcW, srcH) + MAX_RELIEF_GRID - 1) / MAX_RELIEF_GRID);
                    gridW = Math.max(1, srcW / step);
                    gridH = Math.max(1, srcH / step);
                    canvas = new int[gridH][gridW];
                }
                int tr = (layer.tintRgb >>> 16) & 0xFF;
                int tg = (layer.tintRgb >>> 8) & 0xFF;
                int tb = layer.tintRgb & 0xFF;

                for (int gy = 0; gy < gridH; gy++) {
                    int sy = Math.min(srcH - 1, (gy * srcH) / gridH);
                    for (int gx = 0; gx < gridW; gx++) {
                        int sx = Math.min(srcW - 1, (gx * srcW) / gridW);
                        int abgr = img.getPixelRGBA(sx, sy);
                        int sa = (abgr >>> 24) & 0xFF;
                        if (sa <= 8) continue;
                        int sb = ((abgr >>> 16) & 0xFF) * tb / 255;
                        int sg = ((abgr >>> 8) & 0xFF) * tg / 255;
                        int sr = (abgr & 0xFF) * tr / 255;

                        int dst = canvas[gy][gx];
                        int da = (dst >>> 24) & 0xFF;
                        if (da == 0 || sa >= 250) {
                            canvas[gy][gx] = (sa << 24) | (sr << 16) | (sg << 8) | sb;
                        } else {
                            float af = sa / 255.0f;
                            float outA = sa + da * (1.0f - af);
                            int or = Math.round((sr * sa + ((dst >>> 16) & 0xFF) * da * (1.0f - af)) / Math.max(1.0f, outA));
                            int og = Math.round((sg * sa + ((dst >>> 8) & 0xFF) * da * (1.0f - af)) / Math.max(1.0f, outA));
                            int ob = Math.round((sb * sa + (dst & 0xFF) * da * (1.0f - af)) / Math.max(1.0f, outA));
                            canvas[gy][gx] = (Math.min(255, Math.round(outA)) << 24) | (or << 16) | (og << 8) | ob;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (canvas != null) {
            if (mech == Mechanism.COMPASS || mech == Mechanism.POCKET_WATCH) {
                scrubDialStaticHands(canvas, mech);
            }
            if (Math.max(gridW, gridH) <= 24) {
                return upscale2xChamfer(canvas);
            }
        }
        return canvas;
    }

    /**
     * Scrubs painted static sprite dial hands/needles inside the central dial disc of {@code COMPASS} and
     * {@code POCKET_WATCH} textures using radial median dial-background sampling, preventing double-needle clash
     * when the live 3D articulated mechanism hands are rendered on top.
     */
    static void scrubDialStaticHands(int[][] grid, Mechanism mech) {
        if (grid == null || grid.length < 8 || grid[0].length < 8) return;
        int h = grid.length;
        int w = grid[0].length;
        float cx = 0.50f;
        float cy = (mech == Mechanism.POCKET_WATCH) ? 0.54f : 0.515f;
        float maxR = (mech == Mechanism.POCKET_WATCH) ? 0.235f : 0.285f;

        int[] rs = new int[h * w];
        int[] gs = new int[h * w];
        int[] bs = new int[h * w];
        int count = 0;

        for (int y = 0; y < h; y++) {
            float ny = (y + 0.5f) / h - cy;
            for (int x = 0; x < w; x++) {
                float nx = (x + 0.5f) / w - cx;
                float rDist = Mth.sqrt(nx * nx + ny * ny);
                if (rDist > maxR || rDist < 0.04f) continue;
                int argb = grid[y][x];
                int a = (argb >>> 24) & 0xFF;
                if (a <= 40) continue;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                // Exclude bright red compass needle pixels and ultra-dark 1px hand strokes from background median
                boolean redNeedle = (r > g + 24 && r > b + 24);
                int lum = (r * 77 + g * 150 + b * 29) >> 8;
                if (redNeedle || lum < 36) continue;
                rs[count] = r;
                gs[count] = g;
                bs[count] = b;
                count++;
            }
        }
        if (count < 3) return;
        Arrays.sort(rs, 0, count);
        Arrays.sort(gs, 0, count);
        Arrays.sort(bs, 0, count);
        int medR = rs[count / 2];
        int medG = gs[count / 2];
        int medB = bs[count / 2];
        int medLum = (medR * 77 + medG * 150 + medB * 29) >> 8;

        for (int y = 0; y < h; y++) {
            float ny = (y + 0.5f) / h - cy;
            for (int x = 0; x < w; x++) {
                float nx = (x + 0.5f) / w - cx;
                float rDist = Mth.sqrt(nx * nx + ny * ny);
                if (rDist > maxR) continue;
                int argb = grid[y][x];
                int a = (argb >>> 24) & 0xFF;
                if (a <= 40) continue;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                int lum = (r * 77 + g * 150 + b * 29) >> 8;
                boolean redNeedle = (r > g + 22 && r > b + 22);
                boolean darkHand = (medLum - lum) > 34;
                boolean centerPivot = rDist <= 0.10f && Math.abs(lum - medLum) > 20;
                if (redNeedle || darkHand || centerPivot) {
                    float shade = 1.0f - 0.08f * (rDist / maxR);
                    int nr = Mth.clamp(Math.round(medR * shade), 0, 255);
                    int ng = Mth.clamp(Math.round(medG * shade), 0, 255);
                    int nb = Mth.clamp(Math.round(medB * shade), 0, 255);
                    grid[y][x] = (a << 24) | (nr << 16) | (ng << 8) | nb;
                }
            }
        }
    }

    private static int[][] upscale2xChamfer(int[][] src) {
        int h = src.length;
        int w = src[0].length;
        int[][] dst = new int[h * 2][w * 2];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = src[y][x];
                int a = y > 0 ? src[y - 1][x] : 0;
                int b = x + 1 < w ? src[y][x + 1] : 0;
                int c = y + 1 < h ? src[y + 1][x] : 0;
                int d = x > 0 ? src[y][x - 1] : 0;

                boolean opP = ((p >>> 24) & 0xFF) > 20;
                boolean opA = ((a >>> 24) & 0xFF) > 20;
                boolean opB = ((b >>> 24) & 0xFF) > 20;
                boolean opC = ((c >>> 24) & 0xFF) > 20;
                boolean opD = ((d >>> 24) & 0xFF) > 20;

                int p0 = p, p1 = p, p2 = p, p3 = p;
                if (opP) {
                    if (texelSimilar(d, a) && !texelSimilar(d, b) && !texelSimilar(a, c)) p0 = avgArgb(p, avgArgb(d, a));
                    if (texelSimilar(a, b) && !texelSimilar(a, d) && !texelSimilar(b, c)) p1 = avgArgb(p, avgArgb(a, b));
                    if (texelSimilar(d, c) && !texelSimilar(d, a) && !texelSimilar(c, b)) p2 = avgArgb(p, avgArgb(d, c));
                    if (texelSimilar(c, b) && !texelSimilar(d, c) && !texelSimilar(a, b)) p3 = avgArgb(p, avgArgb(c, b));
                } else {
                    if (opD && opA && !opB && !opC) p0 = avgArgb(d, a);
                    if (opA && opB && !opD && !opC) p1 = avgArgb(a, b);
                    if (opD && opC && !opA && !opB) p2 = avgArgb(d, c);
                    if (opC && opB && !opD && !opA) p3 = avgArgb(c, b);
                }

                dst[y * 2][x * 2] = p0;
                dst[y * 2][x * 2 + 1] = p1;
                dst[y * 2 + 1][x * 2] = p2;
                dst[y * 2 + 1][x * 2 + 1] = p3;
            }
        }
        return dst;
    }

    private static boolean texelSimilar(int c1, int c2) {
        int a1 = (c1 >>> 24) & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF;
        if ((a1 > 20) != (a2 > 20)) return false;
        if (a1 <= 20) return true;
        int dr = Math.abs(((c1 >>> 16) & 0xFF) - ((c2 >>> 16) & 0xFF));
        int dg = Math.abs(((c1 >>> 8) & 0xFF) - ((c2 >>> 8) & 0xFF));
        int db = Math.abs((c1 & 0xFF) - (c2 & 0xFF));
        return (dr + dg + db) <= 105;
    }

    private static int avgArgb(int c1, int c2) {
        int a = (((c1 >>> 24) & 0xFF) + ((c2 >>> 24) & 0xFF)) / 2;
        int r = (((c1 >>> 16) & 0xFF) + ((c2 >>> 16) & 0xFF)) / 2;
        int g = (((c1 >>> 8) & 0xFF) + ((c2 >>> 8) & 0xFF)) / 2;
        int b = ((c1 & 0xFF) + (c2 & 0xFF)) / 2;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int brightestInteriorNeighbor(int[][] grid, boolean[][] solid, int x, int y, int w, int h) {
        int best = grid[y][x];
        int bestLum = (((best >>> 16) & 0xFF) * 77 + ((best >>> 8) & 0xFF) * 150 + (best & 0xFF) * 29) >> 8;
        for (int dy = -2; dy <= 2; dy++) {
            int ny = y + dy;
            if (ny < 0 || ny >= h) continue;
            for (int dx = -2; dx <= 2; dx++) {
                int nx = x + dx;
                if (nx < 0 || nx >= w || !solid[ny][nx]) continue;
                int cand = grid[ny][nx];
                int lum = (((cand >>> 16) & 0xFF) * 77 + ((cand >>> 8) & 0xFF) * 150 + (cand & 0xFF) * 29) >> 8;
                if (lum > bestLum) {
                    bestLum = lum;
                    best = cand;
                }
            }
        }
        return best;
    }

    private static @Nullable VertexBuffer buildSculpturalReliefVbo(int[][] grid, String itemPath) {
        int h = grid.length;
        int w = grid[0].length;
        boolean[][] solid = new boolean[h][w];
        float[][] dist = new float[h][w];
        int opaqueCount = 0;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = (grid[y][x] >>> 24) & 0xFF;
                if (a > 20) {
                    solid[y][x] = true;
                    dist[y][x] = 999.0f;
                    opaqueCount++;
                }
            }
        }
        if (opaqueCount == 0) return null;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!solid[y][x]) continue;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    dist[y][x] = 1.0f;
                } else {
                    float d = dist[y][x];
                    d = Math.min(d, dist[y - 1][x] + 1.0f);
                    d = Math.min(d, dist[y][x - 1] + 1.0f);
                    d = Math.min(d, dist[y - 1][x - 1] + 1.414f);
                    d = Math.min(d, dist[y - 1][x + 1] + 1.414f);
                    dist[y][x] = d;
                }
            }
        }
        float maxDist = 1.0f;
        for (int y = h - 1; y >= 0; y--) {
            for (int x = w - 1; x >= 0; x--) {
                if (!solid[y][x]) continue;
                float d = dist[y][x];
                if (y + 1 < h) d = Math.min(d, dist[y + 1][x] + 1.0f);
                if (x + 1 < w) d = Math.min(d, dist[y][x + 1] + 1.0f);
                if (y + 1 < h && x + 1 < w) d = Math.min(d, dist[y + 1][x + 1] + 1.414f);
                if (y + 1 < h && x > 0) d = Math.min(d, dist[y + 1][x - 1] + 1.414f);
                dist[y][x] = d;
                if (d > maxDist) maxDist = d;
            }
        }

        // Refined thin medallion relief Z(x, y) + backZ = -0.04f (eliminates thick black rubber side walls)
        float domeSpan = Math.max(2.2f, Math.min(maxDist, w * 0.28f));
        float[][] rawZ = new float[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!solid[y][x]) continue;
                int argb = grid[y][x];
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                float lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255.0f;
                float u = Mth.clamp(dist[y][x] / domeSpan, 0.0f, 1.0f);
                float dome = Mth.sqrt(Math.max(0.0f, 1.0f - (1.0f - u) * (1.0f - u)));
                rawZ[y][x] = 0.06f + 0.22f * dome + 0.07f * lum;
            }
        }

        float[][] cornerZ = new float[h + 1][w + 1];
        for (int cy = 0; cy <= h; cy++) {
            for (int cx = 0; cx <= w; cx++) {
                float sum = 0.0f;
                int cnt = 0;
                for (int dy = -1; dy <= 0; dy++) {
                    for (int dx = -1; dx <= 0; dx++) {
                        int px = cx + dx, py = cy + dy;
                        if (px >= 0 && px < w && py >= 0 && py < h && solid[py][px]) {
                            sum += rawZ[py][px];
                            cnt++;
                        }
                    }
                }
                cornerZ[cy][cx] = cnt == 4 ? (sum * 0.25f) : (cnt > 0 ? (sum / cnt) * 0.62f : 0.03f);
            }
        }

        float invW = 1.0f / w;
        float invH = 1.0f / h;
        float backZ = -0.04f;

        int estQuads = opaqueCount * 3 + 32;
        VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
        int byteCap = Math.max(1024, estQuads * 4 * DefaultVertexFormat.BLOCK.getVertexSize());
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(byteCap)) {
            BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);

            for (int y = 0; y < h; y++) {
                float y0 = y * invH - 0.5f;
                float y1 = (y + 1) * invH - 0.5f;
                for (int x = 0; x < w; x++) {
                    if (!solid[y][x]) continue;
                    float x0 = x * invW - 0.5f;
                    float x1 = (x + 1) * invW - 0.5f;

                    int argb = grid[y][x];
                    int a = (argb >>> 24) & 0xFF;
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;

                    int lum8 = (r * 77 + g * 150 + b * 29) >> 8;
                    int sr = Math.max(44, Math.round(r * 0.88f));
                    int sg = Math.max(44, Math.round(g * 0.87f));
                    int sb = Math.max(48, Math.round(b * 0.86f));
                    if (dist[y][x] <= 1.8f && lum8 < 68) {
                        // Blend dark 1px pixel-art outlines with adjacent interior material so chamfers gleam cleanly
                        int inner = brightestInteriorNeighbor(grid, solid, x, y, w, h);
                        int ir = (inner >>> 16) & 0xFF;
                        int ig = (inner >>> 8) & 0xFF;
                        int ib = inner & 0xFF;
                        r = Mth.clamp(Math.round(r * 0.62f + ir * 0.38f) + 12, 0, 255);
                        g = Mth.clamp(Math.round(g * 0.62f + ig * 0.38f) + 12, 0, 255);
                        b = Mth.clamp(Math.round(b * 0.62f + ib * 0.38f) + 14, 0, 255);
                        sr = Mth.clamp(Math.round(r * 0.45f + ir * 0.50f) + 22, 48, 255);
                        sg = Mth.clamp(Math.round(g * 0.45f + ig * 0.50f) + 22, 48, 255);
                        sb = Mth.clamp(Math.round(b * 0.45f + ib * 0.50f) + 24, 52, 255);
                    }

                    int matKind = classifyTexelMaterial(itemPath, r, g, b, a);
                    int metal8 = switch (matKind) {
                        case MAT_BRASS -> 242;
                        case MAT_STEEL -> 230;
                        case MAT_GLASS -> 40;
                        case MAT_WOOD -> 24;
                        default -> 30;
                    };
                    int rough8 = switch (matKind) {
                        case MAT_BRASS -> 58;
                        case MAT_STEEL -> 48;
                        case MAT_GLASS -> 20;
                        case MAT_WOOD -> 138;
                        default -> 165;
                    };
                    int packedUv2X = (metal8 << 4) | matKind;

                    float z00 = cornerZ[y][x];
                    float z10 = cornerZ[y][x + 1];
                    float z11 = cornerZ[y + 1][x + 1];
                    float z01 = cornerZ[y + 1][x];

                    float dzdx = ((z10 + z11) - (z00 + z01)) * 0.5f / invW;
                    float dzdy = ((z01 + z11) - (z00 + z10)) * 0.5f / invH;
                    float nx = -dzdx * 0.36f;
                    float ny = -dzdy * 0.36f;
                    float nz = 1.0f;
                    float nl = Mth.sqrt(nx * nx + ny * ny + nz * nz);
                    nx /= nl;
                    ny /= nl;
                    nz /= nl;

                    putItemV(buf, x0, y0, z00, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, nx, ny, nz);
                    putItemV(buf, x0, y1, z01, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, nx, ny, nz);
                    putItemV(buf, x1, y1, z11, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, nx, ny, nz);
                    putItemV(buf, x1, y0, z10, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, nx, ny, nz);

                    if (x == 0 || !solid[y][x - 1]) {
                        putItemV(buf, x0, y0, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, -0.78f, 0.0f, 0.62f);
                        putItemV(buf, x0, y1, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, -0.78f, 0.0f, 0.62f);
                        putItemV(buf, x0, y1, z01, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, -0.78f, 0.0f, 0.62f);
                        putItemV(buf, x0, y0, z00, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, -0.78f, 0.0f, 0.62f);
                    }
                    if (x == w - 1 || !solid[y][x + 1]) {
                        putItemV(buf, x1, y0, z10, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.78f, 0.0f, 0.62f);
                        putItemV(buf, x1, y1, z11, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.78f, 0.0f, 0.62f);
                        putItemV(buf, x1, y1, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.78f, 0.0f, 0.62f);
                        putItemV(buf, x1, y0, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.78f, 0.0f, 0.62f);
                    }
                    if (y == 0 || !solid[y - 1][x]) {
                        putItemV(buf, x0, y0, z00, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, -0.78f, 0.62f);
                        putItemV(buf, x1, y0, z10, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, -0.78f, 0.62f);
                        putItemV(buf, x1, y0, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, -0.78f, 0.62f);
                        putItemV(buf, x0, y0, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, -0.78f, 0.62f);
                    }
                    if (y == h - 1 || !solid[y + 1][x]) {
                        putItemV(buf, x0, y1, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, 0.78f, 0.62f);
                        putItemV(buf, x1, y1, backZ, sr, sg, sb, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, 0.78f, 0.62f);
                        putItemV(buf, x1, y1, z11, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, 0.78f, 0.62f);
                        putItemV(buf, x0, y1, z01, r, g, b, a, 0.5f, 0.5f, packedUv2X, rough8, 0.0f, 0.78f, 0.62f);
                    }
                }
            }

            try (MeshData data = buf.build()) {
                if (data == null) {
                    gpu.close();
                    return null;
                }
                gpu.bind();
                gpu.upload(data);
            }
            return gpu;
        } catch (Throwable t) {
            gpu.close();
            return null;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static @Nullable VertexBuffer buildFrom3DBakedModel(Minecraft mc, ItemStack stack,
                                                                BakedModel model, String itemPath) {
        RandomSource rng = RandomSource.create(42L);
        List<BakedQuad> allQuads = new ArrayList<>();
        for (Direction d : Direction.values()) {
            List<BakedQuad> q = model.getQuads(null, d, rng);
            if (q != null) allQuads.addAll(q);
        }
        List<BakedQuad> unc = model.getQuads(null, null, rng);
        if (unc != null) allQuads.addAll(unc);
        if (allQuads.isEmpty()) return null;

        Matrix4f iso = new Matrix4f()
                .scale(1.0f, -1.0f, 1.0f)
                .rotateX((float) Math.toRadians(30.0))
                .rotateY((float) Math.toRadians(225.0))
                .scale(0.625f, 0.625f, 0.625f)
                .translate(-0.5f, -0.5f, -0.5f);

        int matKind = classifyTexelMaterial(itemPath, 180, 180, 180, 255);
        int metal8 = (matKind == MAT_BRASS || matKind == MAT_STEEL) ? 225 : 35;
        int rough8 = (matKind == MAT_BRASS || matKind == MAT_STEEL) ? 60 : 145;
        int packedUv2X = (metal8 << 4) | matKind;

        VertexBuffer gpu = new VertexBuffer(VertexBuffer.Usage.STATIC);
        int byteCap = Math.max(1024, allQuads.size() * 4 * DefaultVertexFormat.BLOCK.getVertexSize());
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(byteCap)) {
            BufferBuilder buf = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            Vector3f pos = new Vector3f();
            Vector3f nrm = new Vector3f();

            for (BakedQuad quad : allQuads) {
                if (quad == null) continue;
                int[] v = quad.getVertices();
                if (v.length < 32) continue;
                int tint = quad.isTinted() ? resolveItemTint(stack, quad.getTintIndex()) : 0xFFFFFFFF;
                int tr = (tint >>> 16) & 0xFF;
                int tg = (tint >>> 8) & 0xFF;
                int tb = tint & 0xFF;
                Direction dir = quad.getDirection();

                for (int i = 0; i < 4; i++) {
                    int base = i * 8;
                    float vx = Float.intBitsToFloat(v[base]);
                    float vy = Float.intBitsToFloat(v[base + 1]);
                    float vz = Float.intBitsToFloat(v[base + 2]);
                    int vc = v[base + 3];
                    float vu = Float.intBitsToFloat(v[base + 4]);
                    float vv = Float.intBitsToFloat(v[base + 5]);

                    int vr = ((vc & 0xFF) * tr) / 255;
                    int vg = (((vc >>> 8) & 0xFF) * tg) / 255;
                    int vb = (((vc >>> 16) & 0xFF) * tb) / 255;
                    int va = (vc >>> 24) & 0xFF;
                    if (va == 0) va = 255;

                    pos.set(vx, vy, vz);
                    iso.transformPosition(pos);
                    nrm.set(dir.getStepX(), dir.getStepY(), dir.getStepZ());
                    iso.transformDirection(nrm);
                    if (nrm.lengthSquared() > 1e-6f) nrm.normalize();

                    putItemV(buf, pos.x, pos.y, pos.z, vr, vg, vb, va, vu, vv, packedUv2X, rough8, nrm.x, nrm.y, nrm.z);
                }
            }

            try (MeshData data = buf.build()) {
                if (data == null) {
                    gpu.close();
                    return null;
                }
                gpu.bind();
                gpu.upload(data);
            }
            return gpu;
        } catch (Throwable t) {
            gpu.close();
            return null;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static void putItemV(BufferBuilder buf, float x, float y, float z,
                                 int r, int g, int b, int a,
                                 float u, float v, int packedUv2X, int rough8,
                                 float nx, float ny, float nz) {
        buf.addVertex(x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setUv2(packedUv2X, rough8)
                .setNormal(nx, ny, nz);
    }
}
