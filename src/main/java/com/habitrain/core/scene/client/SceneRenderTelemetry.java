package com.habitrain.core.scene.client;

/**
 * Thread-safe diagnostic telemetry for moving-scene rendering, batch culling, translucent sorting,
 * GPU mesh uploads, and estimated VRAM usage (S5-03).
 *
 * <p>Zero Minecraft dependency so unit tests and benchmark harnesses can assert exact counts and peaks.</p>
 */
public final class SceneRenderTelemetry {

    public record Snapshot(
            int lastTotalBatches,
            int lastDrawnBatches,
            int lastCulledBatches,
            long lastCulledBatchBytes,
            int lastSubmissions,
            int lastTranslucentSubmissions,
            long lastFrameRenderNanos,
            long peakFrameRenderNanos,
            int lastFrameTranslucentSorts,
            int lastFrameTranslucentSortCacheHits,
            int lastFrameTranslucentIndexUploads,
            long lastFrameTranslucentSortNanos,
            long totalTranslucentSorts,
            long totalTranslucentSortCacheHits,
            long totalTranslucentIndexUploads,
            long lastFrameUploadNanos,
            long peakFrameUploadNanos,
            int lastFrameUploadedBuffers,
            long lastFrameUploadedBytes,
            long totalUploadNanos,
            long totalUploadedBuffers,
            long totalUploadedBytes,
            long lastPumpNanos,
            long peakPumpNanos,
            long budgetOverrunFrames,
            long currentMeshBytes,
            long peakMeshBytes
    ) {
        public double lastFrameUploadMs() { return lastFrameUploadNanos / 1_000_000.0; }
        public double peakFrameUploadMs() { return peakFrameUploadNanos / 1_000_000.0; }
        public double lastFrameRenderMs() { return lastFrameRenderNanos / 1_000_000.0; }
        public double peakFrameRenderMs() { return peakFrameRenderNanos / 1_000_000.0; }
        public double currentMeshMiB() { return currentMeshBytes / (1024.0 * 1024.0); }
        public double peakMeshMiB() { return peakMeshBytes / (1024.0 * 1024.0); }
    }

    private int lastTotalBatches;
    private int lastDrawnBatches;
    private int lastCulledBatches;
    private long lastCulledBatchBytes;
    private int lastSubmissions;
    private int lastTranslucentSubmissions;
    private long lastFrameRenderNanos;
    private long peakFrameRenderNanos;

    private int lastFrameTranslucentSorts;
    private int lastFrameTranslucentSortCacheHits;
    private int lastFrameTranslucentIndexUploads;
    private long lastFrameTranslucentSortNanos;
    private long totalTranslucentSorts;
    private long totalTranslucentSortCacheHits;
    private long totalTranslucentIndexUploads;

    // Upload & scheduler pump counters
    private long currentFrameUploadNanos;
    private int currentFrameUploadedBuffers;
    private long currentFrameUploadedBytes;
    private long lastFrameUploadNanos;
    private long peakFrameUploadNanos;
    private int lastFrameUploadedBuffers;
    private long lastFrameUploadedBytes;
    private long totalUploadNanos;
    private long totalUploadedBuffers;
    private long totalUploadedBytes;
    private long lastPumpNanos;
    private long peakPumpNanos;
    private long budgetOverrunFrames;

    // Estimated VRAM counters
    private long currentMeshBytes;
    private long peakMeshBytes;

    public synchronized void recordFrameRender(
            int totalBatches,
            int drawnBatches,
            int culledBatches,
            long culledBatchBytes,
            int submissions,
            int translucentSubmissions,
            int translucentSorts,
            int translucentSortCacheHits,
            int translucentIndexUploads,
            long translucentSortNanos,
            long renderNanos
    ) {
        this.lastTotalBatches = Math.max(0, totalBatches);
        this.lastDrawnBatches = Math.max(0, drawnBatches);
        this.lastCulledBatches = Math.max(0, culledBatches);
        this.lastCulledBatchBytes = Math.max(0L, culledBatchBytes);
        this.lastSubmissions = Math.max(0, submissions);
        this.lastTranslucentSubmissions = Math.max(0, translucentSubmissions);
        this.lastFrameRenderNanos = Math.max(0L, renderNanos);
        if (this.lastFrameRenderNanos > this.peakFrameRenderNanos) {
            this.peakFrameRenderNanos = this.lastFrameRenderNanos;
        }
        this.lastFrameTranslucentSorts = Math.max(0, translucentSorts);
        this.lastFrameTranslucentSortCacheHits = Math.max(0, translucentSortCacheHits);
        this.lastFrameTranslucentIndexUploads = Math.max(0, translucentIndexUploads);
        this.lastFrameTranslucentSortNanos = Math.max(0L, translucentSortNanos);
        this.totalTranslucentSorts += this.lastFrameTranslucentSorts;
        this.totalTranslucentSortCacheHits += this.lastFrameTranslucentSortCacheHits;
        this.totalTranslucentIndexUploads += this.lastFrameTranslucentIndexUploads;
    }

    public synchronized void recordEmptyRenderFrame() {
        this.lastTotalBatches = 0;
        this.lastDrawnBatches = 0;
        this.lastCulledBatches = 0;
        this.lastCulledBatchBytes = 0L;
        this.lastSubmissions = 0;
        this.lastTranslucentSubmissions = 0;
        this.lastFrameRenderNanos = 0L;
        this.lastFrameTranslucentSorts = 0;
        this.lastFrameTranslucentSortCacheHits = 0;
        this.lastFrameTranslucentIndexUploads = 0;
        this.lastFrameTranslucentSortNanos = 0L;
    }

    public synchronized void beginPumpFrame() {
        this.currentFrameUploadNanos = 0L;
        this.currentFrameUploadedBuffers = 0;
        this.currentFrameUploadedBytes = 0L;
    }

    public synchronized void recordBufferUpload(long uploadNanos, long uploadedBytes) {
        long clampedNanos = Math.max(0L, uploadNanos);
        long clampedBytes = Math.max(0L, uploadedBytes);
        this.currentFrameUploadNanos += clampedNanos;
        this.currentFrameUploadedBuffers++;
        this.currentFrameUploadedBytes += clampedBytes;
        this.totalUploadNanos += clampedNanos;
        this.totalUploadedBuffers++;
        this.totalUploadedBytes += clampedBytes;
    }

    public synchronized void endPumpFrame(long pumpNanos, long budgetNanos) {
        long clampedPump = Math.max(0L, pumpNanos);
        this.lastPumpNanos = clampedPump;
        if (clampedPump > this.peakPumpNanos) {
            this.peakPumpNanos = clampedPump;
        }
        this.lastFrameUploadNanos = this.currentFrameUploadNanos;
        this.lastFrameUploadedBuffers = this.currentFrameUploadedBuffers;
        this.lastFrameUploadedBytes = this.currentFrameUploadedBytes;
        if (this.lastFrameUploadNanos > this.peakFrameUploadNanos) {
            this.peakFrameUploadNanos = this.lastFrameUploadNanos;
        }
        if (budgetNanos > 0L && clampedPump > budgetNanos) {
            this.budgetOverrunFrames++;
        }
    }

    public synchronized void recordMeshBytes(long bytes) {
        this.currentMeshBytes = Math.max(0L, bytes);
        if (this.currentMeshBytes > this.peakMeshBytes) {
            this.peakMeshBytes = this.currentMeshBytes;
        }
    }

    public synchronized long peakFrameUploadNanos() {
        return this.peakFrameUploadNanos;
    }

    public synchronized long peakPumpNanos() {
        return this.peakPumpNanos;
    }

    public synchronized long peakMeshBytes() {
        return this.peakMeshBytes;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(
                lastTotalBatches,
                lastDrawnBatches,
                lastCulledBatches,
                lastCulledBatchBytes,
                lastSubmissions,
                lastTranslucentSubmissions,
                lastFrameRenderNanos,
                peakFrameRenderNanos,
                lastFrameTranslucentSorts,
                lastFrameTranslucentSortCacheHits,
                lastFrameTranslucentIndexUploads,
                lastFrameTranslucentSortNanos,
                totalTranslucentSorts,
                totalTranslucentSortCacheHits,
                totalTranslucentIndexUploads,
                lastFrameUploadNanos,
                peakFrameUploadNanos,
                lastFrameUploadedBuffers,
                lastFrameUploadedBytes,
                totalUploadNanos,
                totalUploadedBuffers,
                totalUploadedBytes,
                lastPumpNanos,
                peakPumpNanos,
                budgetOverrunFrames,
                currentMeshBytes,
                peakMeshBytes
        );
    }

    public synchronized Snapshot combinedWithBuildTelemetry(SceneRenderTelemetry buildTelemetry) {
        if (buildTelemetry == null || buildTelemetry == this) {
            return snapshot();
        }
        Snapshot build = buildTelemetry.snapshot();
        return new Snapshot(
                lastTotalBatches,
                lastDrawnBatches,
                lastCulledBatches,
                lastCulledBatchBytes,
                lastSubmissions,
                lastTranslucentSubmissions,
                lastFrameRenderNanos,
                peakFrameRenderNanos,
                lastFrameTranslucentSorts,
                lastFrameTranslucentSortCacheHits,
                lastFrameTranslucentIndexUploads,
                lastFrameTranslucentSortNanos,
                totalTranslucentSorts,
                totalTranslucentSortCacheHits,
                totalTranslucentIndexUploads,
                build.lastFrameUploadNanos(),
                build.peakFrameUploadNanos(),
                build.lastFrameUploadedBuffers(),
                build.lastFrameUploadedBytes(),
                build.totalUploadNanos(),
                build.totalUploadedBuffers(),
                build.totalUploadedBytes(),
                build.lastPumpNanos(),
                build.peakPumpNanos(),
                build.budgetOverrunFrames(),
                currentMeshBytes,
                peakMeshBytes
        );
    }

    public synchronized void resetPeaks() {
        this.peakFrameRenderNanos = this.lastFrameRenderNanos;
        this.peakFrameUploadNanos = this.lastFrameUploadNanos;
        this.peakPumpNanos = this.lastPumpNanos;
        this.peakMeshBytes = this.currentMeshBytes;
        this.budgetOverrunFrames = 0L;
        this.totalTranslucentSorts = 0L;
        this.totalTranslucentSortCacheHits = 0L;
        this.totalTranslucentIndexUploads = 0L;
        this.totalUploadNanos = 0L;
        this.totalUploadedBuffers = 0L;
        this.totalUploadedBytes = 0L;
    }

    public synchronized void resetAll() {
        recordEmptyRenderFrame();
        this.peakFrameRenderNanos = 0L;
        this.totalTranslucentSorts = 0L;
        this.totalTranslucentSortCacheHits = 0L;
        this.totalTranslucentIndexUploads = 0L;
        this.currentFrameUploadNanos = 0L;
        this.currentFrameUploadedBuffers = 0;
        this.currentFrameUploadedBytes = 0L;
        this.lastFrameUploadNanos = 0L;
        this.peakFrameUploadNanos = 0L;
        this.lastFrameUploadedBuffers = 0;
        this.lastFrameUploadedBytes = 0L;
        this.totalUploadNanos = 0L;
        this.totalUploadedBuffers = 0L;
        this.totalUploadedBytes = 0L;
        this.lastPumpNanos = 0L;
        this.peakPumpNanos = 0L;
        this.budgetOverrunFrames = 0L;
        this.currentMeshBytes = 0L;
        this.peakMeshBytes = 0L;
    }

    /**
     * Pacing predicate for multi-buffer GPU uploads within a shared frame budget.
     * Always guarantees forward progress when {@code uploadedThisStep == 0}, and yields early
     * before starting another upload that is predicted to overrun {@code remainingNanos}.
     */
    static boolean shouldYieldBeforeNextUpload(int uploadedThisStep, long remainingNanos, long ewmaUploadNanos) {
        if (uploadedThisStep <= 0) {
            return false;
        }
        if (remainingNanos <= 0L) {
            return true;
        }
        return ewmaUploadNanos > 0L && remainingNanos < (ewmaUploadNanos * 3L) / 4L;
    }

    static long updateEwmaUploadNanos(long previousEwma, long sampleNanos) {
        long clamped = Math.max(0L, sampleNanos);
        if (previousEwma <= 0L) {
            return clamped;
        }
        return (previousEwma * 3L + clamped) / 4L;
    }
}
