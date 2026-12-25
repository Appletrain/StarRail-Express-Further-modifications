package com.habitrain.core.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

import java.awt.Color;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Non-mixin drawer for custom task block ESP outlines.
 *
 * <p>Must live outside any {@code @Mixin} class: Mixin rejects non-private static methods
 * on mixin classes ({@code InvalidMixinException}), which previously killed all DLC ESP.
 *
 * <p>Wall-through notes (1.21 + Iris compatibility):
 * <ul>
 *   <li>SRE discovers task points during {@code AFTER_TRANSLUCENT}, where Fabric requires direct
 *       framebuffer rendering and does not provide a deferred consumer contract.</li>
 *   <li>All task outlines are therefore queued and submitted in {@link WorldRenderEvents#END},
 *       which runs at {@code LevelRenderer.renderLevel} {@code RETURN} — strictly after Iris's
 *       {@code finalizeLevelRendering()} ({@code @At(value = "RETURN", shift = BEFORE)}).
 *       Running in {@code LAST} was intercepted by Iris's {@code gbuffers_line} override and
 *       subsequently overwritten by {@code FinalPassRenderer.renderFinalPass()}.</li>
 *   <li>Because {@code LevelRenderer.renderLevel} has already popped the camera rotation from
 *       {@code RenderSystem.getModelViewStack()} by {@code END}, this pass explicitly restores
 *       {@code context.positionMatrix()} and {@code context.projectionMatrix()} around submission
 *       and uses an isolated {@link MultiBufferSource.BufferSource}.</li>
 *   <li>Minecraft's {@link RenderStateShard#NO_DEPTH_TEST} is a no-op for the GL_ALWAYS branch.
 *       This renderer explicitly applies GL_ALWAYS and restores GL_LEQUAL around GPU submission.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class TaskOverlayDrawer {

    private static final Map<Float, RenderType> RENDER_TYPE_CACHE = new HashMap<>();
    private static final TaskOverlayFrameQueue<QueuedOverlay> OVERLAY_QUEUE = new TaskOverlayFrameQueue<>();
    private static final AABB UNIT_CUBE_AABB = new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
    private static boolean finalPassRegistered;
    private static ByteBufferBuilder overlayBufferBuilder;
    private static MultiBufferSource.BufferSource overlayBufferSource;

    private static final RenderStateShard.DepthTestStateShard EXPLICIT_ALWAYS_DEPTH =
            new RenderStateShard.DepthTestStateShard("habitrain_explicit_always", ThroughWallDepthFunction.ALWAYS) {
                @Override
                public void setupRenderState() {
                    ThroughWallDepthFunction.apply(RenderSystem::depthFunc);
                }

                @Override
                public void clearRenderState() {
                    ThroughWallDepthFunction.restore(RenderSystem::depthFunc);
                }
            };

    /** Default SRE-style line width (matches {@code ALWAYS_VISIBLE_THICK_LINES}). */
    public static final float DEFAULT_LINE_WIDTH = 4.0f;
    /** 12 chunks = 12 * 16 = 192 blocks. */
    public static final double SURVIVAL_OVERLAY_DISTANCE = 192.0;
    public static final double SPECTATOR_OVERLAY_DISTANCE = 192.0;
    public static final double SURVIVAL_OVERLAY_DISTANCE_SQ = SURVIVAL_OVERLAY_DISTANCE * SURVIVAL_OVERLAY_DISTANCE;
    public static final double SPECTATOR_OVERLAY_DISTANCE_SQ = SPECTATOR_OVERLAY_DISTANCE * SPECTATOR_OVERLAY_DISTANCE;
    /**
     * Spectator sparse custom points (cats, phones, backpacks): frustum only,
     * matching vanilla SRE task ESP which has no distance gate.
     */
    public static final double SPECTATOR_SPARSE_OVERLAY_DISTANCE_SQ = Double.POSITIVE_INFINITY;

    private TaskOverlayDrawer() {}

    /** Registers the frame queue lifecycle and post-final direct render pass once. */
    public static void registerFinalPass() {
        if (finalPassRegistered) {
            return;
        }
        finalPassRegistered = true;
        WorldRenderEvents.START.register(context -> OVERLAY_QUEUE.beginFrame());
        WorldRenderEvents.END.register(TaskOverlayDrawer::flushOverlayFrame);
    }

    private static final int MAX_RENDER_TYPE_CACHE = 32;

    /** Clears cached line-width RenderTypes and off-heap scratch buffer on disconnect/reload. */
    public static void clearCache() {
        RENDER_TYPE_CACHE.clear();
        if (overlayBufferBuilder != null) {
            overlayBufferBuilder.close();
            overlayBufferBuilder = null;
        }
        overlayBufferSource = null;
    }

    private static MultiBufferSource.BufferSource acquireBufferSource() {
        if (overlayBufferSource == null) {
            overlayBufferBuilder = new ByteBufferBuilder(16 * 1024);
            overlayBufferSource = MultiBufferSource.immediate(overlayBufferBuilder);
        }
        return overlayBufferSource;
    }

    /**
     * Memoized see-through line RenderType (quantized to 0.5px steps and bounded to avoid leaks).
     */
    public static RenderType throughWallLines(float lineWidth) {
        float raw = lineWidth > 0f ? lineWidth : DEFAULT_LINE_WIDTH;
        float w = Math.round(Math.clamp(raw, 0.5f, 16.0f) * 2.0f) * 0.5f;
        RenderType existing = RENDER_TYPE_CACHE.get(w);
        if (existing != null) return existing;
        if (RENDER_TYPE_CACHE.size() >= MAX_RENDER_TYPE_CACHE) {
            RENDER_TYPE_CACHE.clear();
        }
        RenderType created = createThroughWallType(w);
        RENDER_TYPE_CACHE.put(w, created);
        return created;
    }

    private static RenderType createThroughWallType(float w) {
        return RenderType.create(
                "habitrain_task_overlay_xray_" + w,
                DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES, 256, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                        .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.of(w)))
                        // MAIN_TARGET: drawn into the main color buffer so NO_DEPTH_TEST actually
                        // covers terrain. ITEM_ENTITY_TARGET can be re-composited with depth on
                        // some pipelines / shader packs, which looks like "outline but no xray".
                        .setOutputState(RenderStateShard.MAIN_TARGET)
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(EXPLICIT_ALWAYS_DEPTH)
                        .createCompositeState(false)
        );
    }

    /**
     * Draw a see-through line box for a block at {@code blockPos}.
     * Color alpha is taken from the {@link Color} itself.
     */
    public static void renderOverlay(
            WorldRenderContext context, BlockPos blockPos, Color color, float lineWidth) {
        if (context == null || blockPos == null || color == null) return;
        OVERLAY_QUEUE.enqueue(new QueuedOverlay(blockPos, color.getRGB(), normalizeLineWidth(lineWidth)));
    }

    /** Captures an upstream SRE overlay while preserving its independently supplied alpha. */
    public static boolean queueUpstreamOverlay(
            WorldRenderContext context, BlockPos blockPos, Color color, float alpha, float lineWidth) {
        if (context == null || blockPos == null || color == null) {
            return false;
        }
        Level world = context.world();
        double maxDistSq = (io.wifi.starrailexpress.api.role.RoleClient.isPlayerSpectatingOrCreative()
                || isGlobalUpstreamOverlay(world, blockPos))
                ? SPECTATOR_SPARSE_OVERLAY_DISTANCE_SQ
                : SURVIVAL_OVERLAY_DISTANCE_SQ;
        if (!isInOverlayRange(context, blockPos, maxDistSq)) {
            return true;
        }
        float effectiveLineWidth = lineWidth;
        int rgb24 = color.getRGB() & 0x00FFFFFF;
        float effectiveAlpha = alpha;
        if (world != null && world.getBlockEntity(blockPos)
                instanceof io.wifi.starrailexpress.content.block_entity.MinigameQuestBlockEntity questBe) {
            String minigameId = questBe.getMinigameId();
            if (minigameId != null && !minigameId.isEmpty()) {
                com.habitrain.core.config.MinigameConfigEntry mgCfg =
                        com.habitrain.core.config.ConfigManager.getInstance().getMinigameConfig(minigameId);
                if (mgCfg != null) {
                    if (mgCfg.getOutlineWidth() > 0.0f) {
                        effectiveLineWidth = mgCfg.getOutlineWidth();
                    }
                    if (!questBe.isSabotageTrigger() && mgCfg.hasInstinctColor) {
                        int argb = mgCfg.getColor();
                        rgb24 = argb & 0x00FFFFFF;
                        effectiveAlpha = ((argb >>> 24) & 0xFF) / 255.0f;
                    }
                }
            }
        } else {
            Integer taskType = org.agmas.noellesroles.client.NoellesrolesClient.taskBlocks.get(blockPos);
            if (taskType != null) {
                effectiveLineWidth = com.habitrain.core.client.InstinctColorHelper.getOverrideOutlineWidth(
                        taskType, effectiveLineWidth);
                Color override = com.habitrain.core.client.InstinctColorHelper.getOverrideColors().get(taskType);
                if (override != null && color.getRGB() == override.getRGB()) {
                    effectiveAlpha = override.getAlpha() / 255.0f;
                }
            }
        }
        int alphaByte = Math.round(Math.max(0.0f, Math.min(1.0f, effectiveAlpha)) * 255.0f);
        int packedArgb = (alphaByte << 24) | rgb24;
        OVERLAY_QUEUE.enqueue(new QueuedOverlay(blockPos, packedArgb, normalizeLineWidth(effectiveLineWidth)));
        return true;
    }

    private static boolean isGlobalUpstreamOverlay(Level world, BlockPos blockPos) {
        Integer type = org.agmas.noellesroles.client.NoellesrolesClient.taskBlocks.get(blockPos);
        if (type != null && (type == 13 || type == 24)) {
            return true;
        }
        if (world == null || !world.isLoaded(blockPos)) {
            return false;
        }
        BlockState state = world.getBlockState(blockPos);
        var block = state.getBlock();
        if (block instanceof org.agmas.noellesroles.content.block.scene.ReactorBlock
                || block instanceof org.agmas.noellesroles.content.block.scene.WaterValveBlock
                || block instanceof org.agmas.noellesroles.content.block.scene.DebrisPileBlock) {
            return true;
        }
        if (world.getBlockEntity(blockPos)
                instanceof io.wifi.starrailexpress.content.block_entity.MinigameQuestBlockEntity questBe) {
            return questBe.isSabotageTrigger();
        }
        return false;
    }

    private static float normalizeLineWidth(float lineWidth) {
        return lineWidth > 0.0f ? lineWidth : DEFAULT_LINE_WIDTH;
    }

    private static void flushOverlayFrame(WorldRenderContext context) {
        List<QueuedOverlay> overlays = OVERLAY_QUEUE.drain();
        if (overlays.isEmpty() || context == null || context.camera() == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Level world = context.world();
        Matrix4f positionMatrix = context.positionMatrix();
        Matrix4f projectionMatrix = context.projectionMatrix();
        if (client == null || world == null || positionMatrix == null || projectionMatrix == null) {
            return;
        }
        PoseStack matrices = new PoseStack();
        try (var stateGuard = com.habitrain.core.client.render.ClientRenderState.capture()) {
            client.getMainRenderTarget().bindWrite(true);
            RenderSystem.backupProjectionMatrix();
            Matrix4fStack modelViewStack = RenderSystem.getModelViewStack();
            modelViewStack.pushMatrix();
            try {
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                RenderSystem.setProjectionMatrix(new Matrix4f(projectionMatrix), VertexSorting.DISTANCE_TO_ORIGIN);
                modelViewStack.set(positionMatrix);
                RenderSystem.applyModelViewMatrix();

                MultiBufferSource.BufferSource source = acquireBufferSource();
                Vec3 cameraPos = context.camera().getPosition();
                float firstWidth = overlays.get(0).lineWidth();
                boolean singleWidth = true;
                for (int i = 1, n = overlays.size(); i < n; i++) {
                    if (Float.compare(overlays.get(i).lineWidth(), firstWidth) != 0) {
                        singleWidth = false;
                        break;
                    }
                }
                if (singleWidth) {
                    RenderType type = throughWallLines(firstWidth);
                    VertexConsumer consumer = source.getBuffer(type);
                    for (int i = 0, n = overlays.size(); i < n; i++) {
                        drawQueuedOverlay(world, matrices, cameraPos, consumer, overlays.get(i));
                    }
                    source.endBatch(type);
                } else {
                    Map<Float, List<QueuedOverlay>> batches = new LinkedHashMap<>();
                    for (int i = 0, n = overlays.size(); i < n; i++) {
                        QueuedOverlay overlay = overlays.get(i);
                        batches.computeIfAbsent(overlay.lineWidth(), ignored -> new java.util.ArrayList<>()).add(overlay);
                    }
                    for (Map.Entry<Float, List<QueuedOverlay>> batch : batches.entrySet()) {
                        RenderType type = throughWallLines(batch.getKey());
                        VertexConsumer consumer = source.getBuffer(type);
                        List<QueuedOverlay> list = batch.getValue();
                        for (int i = 0, n = list.size(); i < n; i++) {
                            drawQueuedOverlay(world, matrices, cameraPos, consumer, list.get(i));
                        }
                        source.endBatch(type);
                    }
                }
            } finally {
                modelViewStack.popMatrix();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.restoreProjectionMatrix();
                // RenderType normally restores this itself. Keep the final guard because END callbacks
                // must not leak GL state into held-item or GUI rendering if a draw throws midway.
                ThroughWallDepthFunction.restore(RenderSystem::depthFunc);
                RenderSystem.lineWidth(1.0f);
            }
        }
    }

    private static void drawQueuedOverlay(
            Level world,
            PoseStack matrices,
            Vec3 cameraPos,
            VertexConsumer consumer,
            QueuedOverlay overlay) {
        BlockPos blockPos = overlay.blockPos();
        BlockState state = world.getBlockState(blockPos);
        AABB localAABB = getCombinedAABB(world, blockPos, state);
        int argb = overlay.argb();

        matrices.pushPose();
        try {
            matrices.translate(
                    blockPos.getX() - cameraPos.x,
                    blockPos.getY() - cameraPos.y,
                    blockPos.getZ() - cameraPos.z);
            LevelRenderer.renderLineBox(
                    matrices,
                    consumer,
                    localAABB,
                    ((argb >>> 16) & 0xFF) / 255.0f,
                    ((argb >>> 8) & 0xFF) / 255.0f,
                    (argb & 0xFF) / 255.0f,
                    ((argb >>> 24) & 0xFF) / 255.0f);
        } finally {
            matrices.popPose();
        }
    }

    public static boolean isInOverlayRange(WorldRenderContext context, BlockPos pos) {
        return isInOverlayRange(context, pos, SURVIVAL_OVERLAY_DISTANCE_SQ);
    }

    public static boolean isInOverlayRange(WorldRenderContext context, BlockPos pos, double maxDistanceSq) {
        if (context == null || pos == null || context.camera() == null) return false;
        Vec3 cameraPos = context.camera().getPosition();
        double minX = pos.getX();
        double minY = pos.getY();
        double minZ = pos.getZ();
        double maxX = minX + 1.0;
        double maxY = minY + 1.0;
        double maxZ = minZ + 1.0;
        double dx = (minX + 0.5) - cameraPos.x;
        double dy = (minY + 0.5) - cameraPos.y;
        double dz = (minZ + 0.5) - cameraPos.z;
        if (dx * dx + dy * dy + dz * dz > maxDistanceSq) {
            return false;
        }
        Frustum frustum = context.frustum();
        // 1.21 AABB fields are final (no AABB.set); invoke cubeInFrustum with primitives.
        if (frustum != null
                && !frustum.cubeInFrustum(minX, minY, minZ, maxX, maxY, maxZ)) {
            return false;
        }
        return true;
    }

    /**
     * Local-space AABB relative to {@code blockPos}, matching SRE multi-block handling
     * for doors / beds where possible.
     */
    public static AABB getCombinedAABB(Level world, BlockPos blockPos, BlockState state) {
        VoxelShape shape = state.getCollisionShape(world, blockPos);
        if (shape.isEmpty()) {
            shape = state.getShape(world, blockPos);
        }
        if (shape.isEmpty()) {
            return UNIT_CUBE_AABB;
        }

        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            BlockPos otherPos = half == DoubleBlockHalf.LOWER ? blockPos.above() : blockPos.below();
            VoxelShape otherShape = world.getBlockState(otherPos).getCollisionShape(world, otherPos);
            AABB a = shape.bounds();
            if (otherShape.isEmpty()) {
                return half == DoubleBlockHalf.LOWER
                        ? a.expandTowards(0, 1, 0)
                        : a.expandTowards(0, -1, 0);
            }
            AABB b = otherShape.bounds().move(0, half == DoubleBlockHalf.LOWER ? 1 : -1, 0);
            return new AABB(
                    Math.min(a.minX, b.minX), Math.min(a.minY, b.minY), Math.min(a.minZ, b.minZ),
                    Math.max(a.maxX, b.maxX), Math.max(a.maxY, b.maxY), Math.max(a.maxZ, b.maxZ));
        }

        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            BedPart part = state.getValue(BlockStateProperties.BED_PART);
            Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            Direction extend = part == BedPart.FOOT ? facing : facing.getOpposite();
            BlockPos otherPos = blockPos.relative(extend);
            VoxelShape otherShape = world.getBlockState(otherPos).getCollisionShape(world, otherPos);
            AABB a = shape.bounds();
            if (otherShape.isEmpty()) {
                return a.expandTowards(extend.getStepX(), 0, extend.getStepZ());
            }
            AABB b = otherShape.bounds().move(extend.getStepX(), 0, extend.getStepZ());
            return new AABB(
                    Math.min(a.minX, b.minX), Math.min(a.minY, b.minY), Math.min(a.minZ, b.minZ),
                    Math.max(a.maxX, b.maxX), Math.max(a.maxY, b.maxY), Math.max(a.maxZ, b.maxZ));
        }

        return shape.bounds();
    }

    private record QueuedOverlay(BlockPos blockPos, int argb, float lineWidth) {
    }
}
