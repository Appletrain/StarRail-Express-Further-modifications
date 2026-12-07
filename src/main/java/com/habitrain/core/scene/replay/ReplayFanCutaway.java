package com.habitrain.core.scene.replay;

import com.habitrain.core.api.match.replay.LastMatchReplay;
import com.habitrain.core.api.scene.model.SceneBounds;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Per-frame, mesh-local fan openings shared by the renderer and geometry tests. */
public final class ReplayFanCutaway {
    public static final int MAX_FANS = LastMatchReplay.MAX_PLAYERS;
    public static final float HALF_ANGLE_TANGENT = (float) Math.tan(Math.toRadians(40));
    public static final float SIGHTLINE_HALF_ANGLE_TANGENT = (float) Math.tan(Math.toRadians(16));
    public static final float MAX_SIGHTLINE_EXTRA_WIDTH = 2.6f;
    public static final float MAX_SIGHTLINE_FORWARD = 24.0f;
    public static final float SIGHTLINE_Y_FEATHER = 0.22f;
    public static final float ALIVE_WAIST_CLEARANCE = 0.78f;
    public static final float LOW_TARGET_CLEARANCE = -0.22f;
    public static final float SIGHTLINE_TARGET_OFFSET = 0.82f;
    public static final float EDGE_WIDTH = 0.55f;
    // Four vec4 anchors per mat4: Minecraft's uniform loader supports matrix arrays directly.
    public static final int PACKED_FLOATS = MAX_FANS * 4;

    private final float[] anchors = new float[PACKED_FLOATS];
    private final float[] projected = new float[PACKED_FLOATS];
    private final float[] selected = new float[PACKED_FLOATS];
    private int count;
    private float directionX, directionZ = 1;
    private boolean cameraTargeted;
    private float cameraX, cameraY, cameraZ;
    private boolean projectionDirty = true;

    /** Shader upload view. Consume immediately, before selecting another batch. */
    public record ShaderFans(float[] anchors, int count, float directionX, float directionZ,
                             boolean cameraTargeted, float cameraX, float cameraY, float cameraZ) {
        public ShaderFans(float[] anchors, int count, float directionX, float directionZ) {
            this(anchors, count, directionX, directionZ, false, 0f, 0f, 0f);
        }

        public ShaderFans withAnchors(float[] nextAnchors, int nextCount) {
            return new ShaderFans(nextAnchors, nextCount, directionX, directionZ,
                    cameraTargeted, cameraX, cameraY, cameraZ);
        }
    }

    public void clear() {
        count = 0;
        cameraTargeted = false;
        projectionDirty = true;
    }
    public int count() { return count; }
    public float[] anchors() { return anchors; }
    public float directionX() { return directionX; }
    public float directionZ() { return directionZ; }
    public boolean cameraTargeted() { return cameraTargeted; }
    public float cameraX() { return cameraX; }
    public float cameraY() { return cameraY; }
    public float cameraZ() { return cameraZ; }

    /** Camera-relative source transform, including table facing, source rotation and display edits. */
    public void faceViewer(Matrix4f model, Vector3f look, SceneBounds source) {
        cameraTargeted = false;
        Matrix4f inverse = new Matrix4f(model).invert();
        Vector3f towards = inverse.transformDirection(new Vector3f(look).negate());
        if (Math.hypot(towards.x, towards.z) < towards.length() * 1.0e-4) {
            // Looking straight down has no horizontal facing; use the camera's map side.
            towards = inverse.transformPosition(new Vector3f());
            towards.x -= source.sizeX() * 0.5f;
            towards.z -= source.sizeZ() * 0.5f;
        }
        direction(towards.x, towards.z);
    }

    /**
     * Configures bounded 3D camera-to-avatar sightline cutaway in source-map coordinates.
     * Buildings whose roofs sit below the downward camera ray (such as foreground buildings in front
     * of a courtyard player) and adjacent empty building wings remain completely uncut.
     */
    public void faceCamera(Matrix4f modelView, Matrix4f model, Vector3f look, SceneBounds source) {
        faceViewer(model, look, source);
        float det = modelView.determinant();
        if (!Float.isFinite(det) || Math.abs(det) < 1.0e-12f) return;
        Vector3f eye = new Matrix4f(modelView).invert().transformPosition(0f, 0f, 0f, new Vector3f());
        if (Float.isFinite(eye.x) && Float.isFinite(eye.y) && Float.isFinite(eye.z)) {
            cameraTargeted = true;
            cameraX = eye.x;
            cameraY = eye.y;
            cameraZ = eye.z;
            projectionDirty = true;
        }
    }

    /** Direction from the replay avatars towards the viewer, expressed in source-map axes. */
    public void direction(double x, double z) {
        cameraTargeted = false;
        projectionDirty = true;
        double length = Math.hypot(x, z);
        if (!Double.isFinite(length) || length < 1.0e-5) {
            directionX = 0;
            directionZ = 1;
        } else {
            directionX = (float) (x / length);
            directionZ = (float) (z / length);
        }
    }

    /** Adds both living heads and visible death markers; departed/unsampled players do not cut. */
    public void add(ReplayTrackSampler.Pose pose, SceneBounds origin, SceneBounds source, double coreRadius) {
        addAnchor(pose, pose.y(), origin, source, coreRadius, false);
    }

    /**
     * Adds a sightline-aware cutaway anchor using jump-stabilized {@code groundedFootY} and a waist-high
     * sill clearance for living avatars so 1-block ground hedges/railings stay whole and bunny-hopping
     * never strobes roofs or foliage.
     */
    public void addSightline(ReplayTrackSampler.Pose pose, double groundedFootY,
                             SceneBounds origin, SceneBounds source, double coreRadius) {
        double foot = Double.isFinite(groundedFootY) ? groundedFootY : pose.y();
        addAnchor(pose, foot, origin, source, coreRadius, true);
    }

    private void addAnchor(ReplayTrackSampler.Pose pose, double baseFootY,
                           SceneBounds origin, SceneBounds source, double coreRadius, boolean sightlineClearance) {
        if (!pose.visible() || count >= MAX_FANS || !Double.isFinite(coreRadius) || coreRadius <= 0) return;
        double clearance = !sightlineClearance ? 0.0
                : (pose.state() == ReplayTrackSampler.State.ALIVE ? ALIVE_WAIST_CLEARANCE : LOW_TARGET_CLEARANCE);
        double x = origin.minX() - source.minX() + pose.x();
        double y = origin.minY() - source.minY() + baseFootY + clearance;
        double z = origin.minZ() - source.minZ() + pose.z();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        int offset = count++ * 4;
        projectionDirty = true;
        anchors[offset] = (float) x;
        anchors[offset + 1] = (float) y;
        anchors[offset + 2] = (float) z;
        anchors[offset + 3] = (float) coreRadius;
    }

    public ShaderFans shaderFans() {
        projectAnchors();
        return new ShaderFans(projected, count, directionX, directionZ,
                cameraTargeted, cameraX, cameraY, cameraZ);
    }

    /** Conservatively reject openings which cannot reach any fragment in this batch. */
    public ShaderFans shaderFans(double minX, double minZ, double maxX, double maxY, double maxZ) {
        int kept = selectAnchorsInto(minX, minZ, maxX, maxY, maxZ, selected);
        return new ShaderFans(selected, kept, directionX, directionZ,
                cameraTargeted, cameraX, cameraY, cameraZ);
    }

    /**
     * Conservatively selects fan anchors affecting the given AABB into caller-provided {@code dest}
     * (length &ge; {@link #PACKED_FLOATS}) and returns the kept fan count.
     */
    public int selectAnchorsInto(double minX, double minZ, double maxX, double maxY, double maxZ, float[] dest) {
        if (count == 0) return 0;
        projectAnchors();
        // The fragment shader moves its XZ sample halfway towards the owning voxel centre.
        double cx = (minX + maxX) * 0.5, cz = (minZ + maxZ) * 0.5;
        double hx = (maxX - minX) * 0.5 + 0.26, hz = (maxZ - minZ) * 0.5 + 0.26;
        if (cameraTargeted) {
            int kept = 0;
            double maxCellY = maxY + 0.52;
            for (int i = 0; i < count * 4; i += 4) {
                float ax = projected[i], ay = projected[i + 1], az = projected[i + 2], r = projected[i + 3];
                if (maxCellY <= ay - SIGHTLINE_Y_FEATHER) break;
                double toCamX = cameraX - ax, toCamZ = cameraZ - az;
                double camDist = Math.hypot(toCamX, toCamZ);
                double dx = camDist > 1.0e-3 ? toCamX / camDist : directionX;
                double dz = camDist > 1.0e-3 ? toCamZ / camDist : directionZ;
                double maxFwd = camDist > 1.0e-3 ? Math.min(camDist, MAX_SIGHTLINE_FORWARD) : MAX_SIGHTLINE_FORWARD;
                double rcx = cx - ax, rcz = cz - az;
                double fCenter = rcx * dx + rcz * dz;
                double fExtent = hx * Math.abs(dx) + hz * Math.abs(dz);
                double fMin = fCenter - fExtent;
                double fMax = fCenter + fExtent;
                double radius = r + EDGE_WIDTH;
                if (fMax < -radius || fMin >= maxFwd + EDGE_WIDTH) continue;
                double sCenter = rcx * dz - rcz * dx;
                double sExtent = hx * Math.abs(dz) + hz * Math.abs(dx);
                double sMin = Math.max(0.0, Math.abs(sCenter) - sExtent);
                double maxHalfWidth = r + Math.min(Math.max(0.0, fMax) * SIGHTLINE_HALF_ANGLE_TANGENT, MAX_SIGHTLINE_EXTRA_WIDTH);
                if (sMin >= maxHalfWidth + EDGE_WIDTH) continue;
                double slope = camDist > 1.0e-3
                        ? Math.max(0.0, Math.min(6.0, (cameraY - (ay + SIGHTLINE_TARGET_OFFSET)) / camDist))
                        : 6.0;
                double minCutY = ay + Math.max(0.0, fMin - r) * slope;
                if (maxCellY <= minCutY + 0.01 - SIGHTLINE_Y_FEATHER) continue;
                System.arraycopy(projected, i, dest, kept++ * 4, 4);
            }
            return kept;
        }
        double forwardMax = cx * directionX + cz * directionZ + hx * Math.abs(directionX) + hz * Math.abs(directionZ);
        double side = cx * directionZ - cz * directionX;
        double sideExtent = hx * Math.abs(directionZ) + hz * Math.abs(directionX);
        int kept = 0;
        for (int i = 0; i < count * 4; i += 4) {
            if (maxY + 0.51 <= projected[i + 1] + 0.01) break;
            double radius = projected[i + 3] + EDGE_WIDTH;
            double forward = forwardMax - projected[i];
            double sideways = Math.abs(side - projected[i + 2]) - sideExtent;
            if (forward < -radius || sideways > radius + Math.max(0, forward) * HALF_ANGLE_TANGENT) continue;
            System.arraycopy(projected, i, dest, kept++ * 4, 4);
        }
        return kept;
    }

    private void projectAnchors() {
        if (!projectionDirty) return;
        for (int i = 0; i < count * 4; i += 4) {
            float x = anchors[i], z = anchors[i + 2];
            float footY = anchors[i + 1];
            int slot = i;
            while (slot > 0 && projected[slot - 3] > footY) slot -= 4;
            if (slot < i) System.arraycopy(projected, slot, projected, slot + 4, i - slot);
            if (cameraTargeted) {
                projected[slot] = x;
                projected[slot + 1] = footY;
                projected[slot + 2] = z;
                projected[slot + 3] = anchors[i + 3];
            } else {
                projected[slot] = x * directionX + z * directionZ;
                projected[slot + 1] = footY;
                projected[slot + 2] = x * directionZ - z * directionX;
                projected[slot + 3] = anchors[i + 3];
            }
        }
        projectionDirty = false;
    }

    /** Voxel-centre cutoff used by the separate dynamic block model pass. */
    public boolean removes(double x, double y, double z) {
        if (cameraTargeted) {
            for (int i = 0; i < count; i++) {
                int offset = i * 4;
                double ax = anchors[offset], ay = anchors[offset + 1], az = anchors[offset + 2], radius = anchors[offset + 3];
                if (y <= ay + 0.01) continue;
                double toCamX = cameraX - ax, toCamZ = cameraZ - az;
                double camDist = Math.hypot(toCamX, toCamZ);
                double dxDir = camDist > 1.0e-3 ? toCamX / camDist : directionX;
                double dzDir = camDist > 1.0e-3 ? toCamZ / camDist : directionZ;
                double maxFwd = camDist > 1.0e-3 ? Math.min(camDist, MAX_SIGHTLINE_FORWARD) : MAX_SIGHTLINE_FORWARD;
                double rx = x - ax, rz = z - az;
                double forward = rx * dxDir + rz * dzDir;
                if (forward > maxFwd) continue;
                double slope = camDist > 1.0e-3
                        ? Math.max(0.0, Math.min(6.0, (cameraY - (ay + SIGHTLINE_TARGET_OFFSET)) / camDist))
                        : 6.0;
                double cutY = ay + Math.max(0.0, forward - radius) * slope;
                if (y <= cutY + 0.01) continue;
                if (rx * rx + rz * rz <= radius * radius) return true;
                double side = Math.abs(rx * dzDir - rz * dxDir);
                double halfWidth = radius + Math.min(Math.max(0.0, forward) * SIGHTLINE_HALF_ANGLE_TANGENT, MAX_SIGHTLINE_EXTRA_WIDTH);
                if (forward >= 0 && side <= halfWidth) return true;
            }
            return false;
        }
        for (int i = 0; i < count; i++) {
            int offset = i * 4;
            if (y <= anchors[offset + 1] + 0.01) continue;
            double dx = x - anchors[offset], dz = z - anchors[offset + 2];
            double radius = anchors[offset + 3];
            if (dx * dx + dz * dz <= radius * radius) return true;
            double forward = dx * directionX + dz * directionZ;
            double sideways = Math.abs(dx * directionZ - dz * directionX);
            if (forward >= 0 && sideways <= radius + forward * HALF_ANGLE_TANGENT) return true;
        }
        return false;
    }
}
