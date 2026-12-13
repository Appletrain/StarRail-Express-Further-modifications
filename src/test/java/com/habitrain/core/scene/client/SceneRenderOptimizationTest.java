package com.habitrain.core.scene.client;

import com.habitrain.core.api.scene.model.SceneOrbitAxis;
import com.habitrain.core.api.scene.model.SceneRotation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S5-03 移动场景渲染遥测、上传预算防过冲、多副本透明排序缓存与无分配几何变换回归测试。
 */
class SceneRenderOptimizationTest {

    @Test
    void translucentSortCacheEliminatesTwoCopyLoopThrashingAndScalesThresholdWithDistance() {
        SceneTranslucentSortCache cache = new SceneTranslucentSortCache();

        // Near origin: threshold stays tight at 0.5 blocks (thresholdSq = 0.25)
        assertEquals(0.25f, SceneTranslucentSortCache.adaptiveThresholdSq(1.0f, 0.0f, 0.0f), 1e-5f);
        // Far away (150 blocks): threshold scales smoothly to 3.0 blocks (thresholdSq = 9.0)
        assertEquals(9.0f, SceneTranslucentSortCache.adaptiveThresholdSq(150.0f, 0.0f, 0.0f), 1e-4f);
        // Very far (500 blocks): capped at 4.0 blocks (thresholdSq = 16.0)
        assertEquals(16.0f, SceneTranslucentSortCache.adaptiveThresholdSq(500.0f, 0.0f, 0.0f), 1e-5f);

        // Two looping copies at local camera x = -50 and x = +50
        byte[] copy0Bytes = new byte[]{1, 2, 3, 4};
        byte[] copy1Bytes = new byte[]{4, 3, 2, 1};

        // Frame 1: both miss and populate the 4-slot LRU
        assertEquals(SceneTranslucentSortCache.LookupOutcome.MISS, cache.lookup(-50.0f, 2.0f, 0.0f).outcome());
        cache.recordSorted(-50.0f, 2.0f, 0.0f, copy0Bytes);
        assertEquals(SceneTranslucentSortCache.LookupOutcome.MISS, cache.lookup(50.0f, 2.0f, 0.0f).outcome());
        cache.recordSorted(50.0f, 2.0f, 0.0f, copy1Bytes);
        assertEquals(2, cache.cachedSlotCount());

        // Frame 2..60: alternating copies hit CPU cache with zero re-sorts, and consecutive same-copy hits GPU directly
        for (int frame = 0; frame < 60; frame++) {
            var hit0 = cache.lookup(-50.1f, 2.0f, 0.0f);
            assertEquals(SceneTranslucentSortCache.LookupOutcome.CPU_CACHE_HIT, hit0.outcome());
            assertArrayEquals(copy0Bytes, hit0.cachedIndexBytes());

            // Same copy queried again stays GPU_ALREADY_CURRENT
            assertEquals(SceneTranslucentSortCache.LookupOutcome.GPU_ALREADY_CURRENT,
                    cache.lookup(-50.15f, 2.0f, 0.0f).outcome());

            var hit1 = cache.lookup(50.1f, 2.0f, 0.0f);
            assertEquals(SceneTranslucentSortCache.LookupOutcome.CPU_CACHE_HIT, hit1.outcome());
            assertArrayEquals(copy1Bytes, hit1.cachedIndexBytes());
        }

        // Oversized index buffer (> 128 KiB) skips CPU byte[] retention while still avoiding same-camera re-sort
        byte[] huge = new byte[SceneTranslucentSortCache.MAX_CACHEABLE_BYTES + 4];
        cache.recordSorted(10.0f, 0.0f, 0.0f, huge);
        assertEquals(1, cache.cachedSlotCount());
        assertEquals(SceneTranslucentSortCache.LookupOutcome.GPU_ALREADY_CURRENT,
                cache.lookup(10.1f, 0.0f, 0.0f).outcome());
    }

    @Test
    void uploadBudgetPacingGuaranteesForwardProgressAndPreventsMultiBufferOverrun() {
        // First buffer in a fresh upload step always runs even if remaining budget is tiny (no starvation)
        assertFalse(SceneRenderTelemetry.shouldYieldBeforeNextUpload(0, 100_000L, 2_000_000L));
        assertFalse(SceneRenderTelemetry.shouldYieldBeforeNextUpload(0, 0L, 2_000_000L));

        // After >=1 upload: yields when remaining budget is below 75% of smoothed upload duration
        long ewma = 2_000_000L; // 2.0 ms
        assertFalse(SceneRenderTelemetry.shouldYieldBeforeNextUpload(1, 2_500_000L, ewma));
        assertTrue(SceneRenderTelemetry.shouldYieldBeforeNextUpload(1, 1_400_000L, ewma));
        assertTrue(SceneRenderTelemetry.shouldYieldBeforeNextUpload(1, 0L, ewma));

        // EWMA tracks upload cost smoothly
        long s1 = SceneRenderTelemetry.updateEwmaUploadNanos(0L, 2_000_000L);
        assertEquals(2_000_000L, s1);
        long s2 = SceneRenderTelemetry.updateEwmaUploadNanos(s1, 4_000_000L);
        assertEquals(2_500_000L, s2);
    }

    @Test
    void telemetryTracksBatchesPeaksUploadNanosAndVramAcrossFramesAndSchedulerPumps() {
        final long[] clock = {0L};
        SceneBuildScheduler scheduler = new SceneBuildScheduler(() -> clock[0], 4_000_000L * 60L, 4_000_000L);

        // Simulate 2 upload buffers taking 1.5ms + 1.2ms on frame 1
        scheduler.submit(deadline -> {
            clock[0] += 1_500_000L;
            scheduler.recordUpload(1_500_000L, 64_000L);
            clock[0] += 1_200_000L;
            scheduler.recordUpload(1_200_000L, 32_000L);
            return true;
        }, SceneBuildScheduler.Priority.PRIMARY);
        scheduler.pump();

        SceneRenderTelemetry render = new SceneRenderTelemetry();
        render.recordMeshBytes(40L * 1024L * 1024L);
        render.recordMeshBytes(25L * 1024L * 1024L);
        render.recordFrameRender(12, 5, 7, 1024L * 1024L, 3, 1, 1, 2, 3, 250_000L, 800_000L);

        SceneRenderTelemetry.Snapshot snap = render.combinedWithBuildTelemetry(scheduler.telemetry());
        assertEquals(12, snap.lastTotalBatches());
        assertEquals(5, snap.lastDrawnBatches());
        assertEquals(7, snap.lastCulledBatches());
        assertEquals(1024L * 1024L, snap.lastCulledBatchBytes());
        assertEquals(3, snap.lastSubmissions());
        assertEquals(1, snap.lastTranslucentSubmissions());
        assertEquals(1, snap.lastFrameTranslucentSorts());
        assertEquals(2, snap.lastFrameTranslucentSortCacheHits());
        assertEquals(3, snap.lastFrameTranslucentIndexUploads());
        assertEquals(2_700_000L, snap.lastFrameUploadNanos());
        assertEquals(2_700_000L, snap.peakFrameUploadNanos());
        assertEquals(2, snap.lastFrameUploadedBuffers());
        assertEquals(96_000L, snap.lastFrameUploadedBytes());
        assertEquals(25L * 1024L * 1024L, snap.currentMeshBytes());
        assertEquals(40L * 1024L * 1024L, snap.peakMeshBytes());
        assertEquals(0L, snap.budgetOverrunFrames());

        // Empty frame clears last-* metrics while retaining VRAM peak
        render.recordEmptyRenderFrame();
        SceneRenderTelemetry.Snapshot emptySnap = render.combinedWithBuildTelemetry(scheduler.telemetry());
        assertEquals(0, emptySnap.lastTotalBatches());
        assertEquals(0, emptySnap.lastDrawnBatches());
        assertEquals(40L * 1024L * 1024L, emptySnap.peakMeshBytes());
    }

    @Test
    void directJomlModelMatrixAndAffineAabbTransformMatchReferencePoseStackAndEightCorners() {
        double[] pivot = {3.5, -1.25, 7.0};
        SceneRotation rot = new SceneRotation(37.5, -18.25, 11.75);
        for (SceneOrbitAxis axis : SceneOrbitAxis.values()) {
            Matrix4f actual = SceneRenderRuntime.buildSceneModelMatrix(
                    12.5, -4.0, 28.25, pivot, rot, axis, 42.0, true);

            // Reference PoseStack implementation
            PoseStack ps = new PoseStack();
            ps.translate(12.5, -4.0, 28.25);
            switch (axis) {
                case Y -> ps.mulPose(Axis.YP.rotationDegrees(-42.0f));
                case X -> ps.mulPose(Axis.XP.rotationDegrees(42.0f));
                case Z -> ps.mulPose(Axis.ZP.rotationDegrees(-42.0f));
            }
            ps.translate(pivot[0], pivot[1], pivot[2]);
            ps.mulPose(Axis.YP.rotationDegrees((float) rot.yawDegrees()));
            ps.mulPose(Axis.XP.rotationDegrees((float) rot.pitchDegrees()));
            ps.mulPose(Axis.ZP.rotationDegrees((float) rot.rollDegrees()));
            ps.translate(-pivot[0], -pivot[1], -pivot[2]);
            Matrix4f expected = new Matrix4f(ps.last().pose());

            assertTrue(actual.equals(expected, 1e-4f), "Model matrix diverged for orbit axis " + axis);

            // Verify Arvo affine AABB transform equals exact 8-corner transform
            double minX = -2.0, minY = 1.0, minZ = -5.0;
            double maxX = 14.0, maxY = 9.0, maxZ = 11.0;
            double camX = 100.5, camY = 64.25, camZ = -32.75;
            double[] arvo = new double[6];
            SceneRenderRuntime.transformAffineAabb(actual, minX, minY, minZ, maxX, maxY, maxZ, camX, camY, camZ, arvo);

            double refMinX = Double.POSITIVE_INFINITY, refMinY = Double.POSITIVE_INFINITY, refMinZ = Double.POSITIVE_INFINITY;
            double refMaxX = Double.NEGATIVE_INFINITY, refMaxY = Double.NEGATIVE_INFINITY, refMaxZ = Double.NEGATIVE_INFINITY;
            Vector3f p = new Vector3f();
            for (int corner = 0; corner < 8; corner++) {
                p.set(
                        (corner & 1) == 0 ? (float) minX : (float) maxX,
                        (corner & 2) == 0 ? (float) minY : (float) maxY,
                        (corner & 4) == 0 ? (float) minZ : (float) maxZ);
                actual.transformPosition(p);
                refMinX = Math.min(refMinX, p.x + camX);
                refMinY = Math.min(refMinY, p.y + camY);
                refMinZ = Math.min(refMinZ, p.z + camZ);
                refMaxX = Math.max(refMaxX, p.x + camX);
                refMaxY = Math.max(refMaxY, p.y + camY);
                refMaxZ = Math.max(refMaxZ, p.z + camZ);
            }
            assertEquals(refMinX, arvo[0], 1e-4);
            assertEquals(refMinY, arvo[1], 1e-4);
            assertEquals(refMinZ, arvo[2], 1e-4);
            assertEquals(refMaxX, arvo[3], 1e-4);
            assertEquals(refMaxY, arvo[4], 1e-4);
            assertEquals(refMaxZ, arvo[5], 1e-4);
        }
    }

    @Test
    void sceneMeshSetHasAnyTranslucentReflectsEmptyAndClosedState() {
        SceneMeshSet mesh = new SceneMeshSet();
        assertFalse(mesh.hasAnyTranslucent());
        mesh.close();
        assertFalse(mesh.hasAnyTranslucent());
    }
}
