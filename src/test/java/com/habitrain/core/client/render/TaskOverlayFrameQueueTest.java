package com.habitrain.core.client.render;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskOverlayFrameQueueTest {

    @Test
    void beginFrameDropsCommandsLeftByAnAbortedPreviousFrame() {
        TaskOverlayFrameQueue<String> queue = new TaskOverlayFrameQueue<>();
        queue.enqueue("stale");

        queue.beginFrame();

        assertTrue(queue.drain().isEmpty());
    }

    @Test
    void drainReturnsCommandsOnceAndPreservesTheirOrder() {
        TaskOverlayFrameQueue<String> queue = new TaskOverlayFrameQueue<>();
        queue.enqueue("first");
        queue.enqueue("second");

        assertEquals(List.of("first", "second"), queue.drain());
        assertTrue(queue.drain().isEmpty());
    }

    @Test
    void overlayDistanceMatchesTwelveChunks() {
        assertEquals(192.0, TaskOverlayDrawer.SURVIVAL_OVERLAY_DISTANCE, 1e-6);
        assertEquals(192.0, TaskOverlayDrawer.SPECTATOR_OVERLAY_DISTANCE, 1e-6);
        assertEquals(192.0 * 192.0, TaskOverlayDrawer.SURVIVAL_OVERLAY_DISTANCE_SQ, 1e-6);
        assertEquals(192.0 * 192.0, TaskOverlayDrawer.SPECTATOR_OVERLAY_DISTANCE_SQ, 1e-6);
    }

    @Test
    void drawerFlushesAtWorldRenderEventsEndWithExplicitMatrixRestoreForIrisCompatibility() throws java.io.IOException {
        java.nio.file.Path src = java.nio.file.Path.of(
                "src/main/java/com/habitrain/core/client/render/TaskOverlayDrawer.java");
        String code = java.nio.file.Files.readString(src);
        assertTrue(code.contains("WorldRenderEvents.END.register(TaskOverlayDrawer::flushOverlayFrame)"),
                "TaskOverlayDrawer must flush in WorldRenderEvents.END so Iris finalizeLevelRendering does not overwrite it");
        assertTrue(!code.contains("WorldRenderEvents.LAST.register("),
                "TaskOverlayDrawer must not register on WorldRenderEvents.LAST (runs before Iris FinalPassRenderer)");
        assertTrue(code.contains("context.positionMatrix()") && code.contains("context.projectionMatrix()"),
                "WorldRenderEvents.END must explicitly restore camera positionMatrix and projectionMatrix");
        assertTrue(code.contains("RenderSystem.backupProjectionMatrix()")
                        && code.contains("RenderSystem.restoreProjectionMatrix()"),
                "TaskOverlayDrawer must backup and restore projection matrix cleanly");
    }
}
