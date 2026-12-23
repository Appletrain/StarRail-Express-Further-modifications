package com.habitrain.core.client.gui;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Camera-relative coordinates keep the ticket precise even near the world border. */
public final class SpatialInventoryMath {
    // 324 x 152 DU, 57 DU protruding on each side, room for the capsule, glow and pager.
    static final int K = 2;
    static final int WIDTH = 364 * K;
    static final int HEIGHT = 332 * K;
    /** Closing and the ticket pop-in. */
    static final int DURATION_MS = 300;
    /** The camera glides out over a longer, decelerating dolly so it settles softly behind the shoulder. */
    static final int OPEN_MS = 560;
    /** Full 3D <-> classic 2D perspective switch transition duration. */
    static final int SWITCH_MS = 580;
    /** Minimum transition duration when reversing mid-animation so rapid toggles stay graceful. */
    static final int MIN_SWITCH_MS = 180;
    /** Raised slightly forward so the greeting hand stays clear of the head and headgear. */
    public static final float WAVE_ARM_X_ROT = -2.58f;
    private static final double MIN_PULL = 0.80;

    private SpatialInventoryMath() {}

    /** Three-state cycle for the photo-window perspective & avatar facing control. */
    enum ViewMode {
        SPATIAL_CAMERA(true, true, "inventory.habitrain_core.ticket.facing.camera"),
        SPATIAL_TICKET(true, false, "inventory.habitrain_core.ticket.facing.ticket"),
        CLASSIC_FLAT(false, false, "inventory.habitrain_core.ticket.facing.classic");

        private static final ViewMode[] VALUES = values();
        final boolean spatial;
        final boolean facingCamera;
        final String langKey;

        ViewMode(boolean spatial, boolean facingCamera, String langKey) {
            this.spatial = spatial;
            this.facingCamera = facingCamera;
            this.langKey = langKey;
        }

        static ViewMode fromPreferences(boolean spatialEnabled, boolean facingCamera) {
            if (!spatialEnabled) return CLASSIC_FLAT;
            return facingCamera ? SPATIAL_CAMERA : SPATIAL_TICKET;
        }

        ViewMode step(int delta) {
            return VALUES[Math.floorMod(ordinal() + delta, VALUES.length)];
        }
    }

    /**
     * Outward z-rotation for a raised waving arm.
     * Because {@link #WAVE_ARM_X_ROT} flips the local arm axis upward, negative zRot angles the
     * right arm outward (-X) and positive zRot angles the left arm outward (+X).
     */
    public static float waveArmZRot(boolean right, float seconds) {
        float outward = right ? -1f : 1f;
        return outward * (0.50f + 0.20f * (float) Math.sin(seconds * 13.0));
    }

    static int pixelScale(int pixelWidth, int pixelHeight, int textureLimit) {
        int limit = Math.min(4, textureLimit / Math.max(WIDTH, HEIGHT));
        if (limit < 1) throw new IllegalArgumentException("Ticket exceeds maximum texture size");
        double fit = Math.min((double) pixelWidth / WIDTH, (double) pixelHeight / HEIGHT);
        return Math.min(limit, Math.max(2, (int) Math.ceil(fit * 1.12)));
    }

    static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    /** C2-continuous quintic ease-in-out for symmetric 3D <-> 2D perspective switching. */
    static float easeInOut(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    /** Fast departure from the first-person view, long soft landing. */
    static float easeOut(float t) {
        t = 1 - Math.clamp(t, 0f, 1f);
        return 1 - t * t * t * (0.55f + 0.45f * t);
    }

    static long switchDurationMs(float from, float to) {
        float span = Math.abs(Math.clamp(to, 0f, 1f) - Math.clamp(from, 0f, 1f));
        if (span <= 1e-4f) return 0L;
        return Math.max(MIN_SWITCH_MS, Math.round(SWITCH_MS * span));
    }

    static float openScale(long elapsed) {
        float t = Math.clamp((float) elapsed / DURATION_MS, 0f, 1f) - 1;
        return 1 + 0.32f * t * t * (2.70158f * t + 1.70158f);
    }

    public record Point(double x, double y) {
        // Far from both the panel and the upstream sentinel for hidden slots.
        public static final Point MISS = new Point(-32768, -32768);
        public boolean inside() { return x >= 0 && y >= 0 && x < WIDTH && y < HEIGHT; }
        public int ix() { return (int) Math.floor(x); }
        public int iy() { return (int) Math.floor(y); }
    }

    /** The local XY plane is the virtual canvas. Its origin is the top left, Y grows down. */
    static final class Panel {
        final Matrix4f projection;
        final Matrix4f modelView;
        private final Matrix4f world;
        private final Matrix4f clip;
        private final Matrix4f inverse;

        Panel(Matrix4fc projection, Matrix4fc view, Matrix4fc panelToWorld) {
            this.projection = new Matrix4f(projection);
            world = new Matrix4f(panelToWorld);
            modelView = new Matrix4f(view).mul(panelToWorld);
            clip = new Matrix4f(projection).mul(modelView);
            inverse = new Matrix4f(clip).invert();
            if (!inverse.isFinite()) throw new IllegalArgumentException("Invalid ticket projection");
        }

        // Both vectors are camera-relative. Body faces the centre even when the cursor leaves the ticket.
        Facing facing(Vector3d cameraFromEye, float pointerX, float pointerY) {
            Vector3f aim = new Vector3f((float) cameraFromEye.x, (float) cameraFromEye.y, (float) cameraFromEye.z);
            Vector3f center = world.transformPosition(WIDTH * .5f, HEIGHT * .5f, 0, new Vector3f()).add(aim);
            Vector3f target = world.transformPosition(WIDTH * (.5f + .5f * pointerX),
                    HEIGHT * (.5f + .5f * pointerY), 0, new Vector3f()).add(aim);
            float yaw = (float) Math.toDegrees(Math.atan2(-center.x, center.z));
            float turn = (float) Math.toDegrees(Math.atan2(center.x * target.z - center.z * target.x,
                    center.x * target.x + center.z * target.z));
            float pitch = (float) Math.toDegrees(Math.atan2(-target.y, Math.hypot(target.x, target.z)));
            return new Facing(yaw, Math.clamp(turn, -38f, 38f), Math.clamp(pitch, -28f, 40f));
        }

        Point project(double x, double y, int width, int height) {
            Vector3f p = clip.transformProject((float) x, (float) y, 0, new Vector3f());
            return new Point((1.0 + p.x) * width / 2, (1.0 - p.y) * height / 2);
        }

        Point intersect(double x, double y, int width, int height) {
            if (width <= 0 || height <= 0) return Point.MISS;
            float nx = (float) (2 * x / width - 1);
            float ny = (float) (1 - 2 * y / height);
            // Inverting P * V * M unprojects directly into panel-local space. A second
            // point at clip Z=0 avoids precision loss with a very distant far plane.
            Vector3f a = inverse.transformProject(nx, ny, -1, new Vector3f());
            Vector3f b = inverse.transformProject(nx, ny, 0, new Vector3f());
            double dz = b.z - a.z;
            if (Math.abs(dz) < 1e-8) return Point.MISS;
            double t = -a.z / dz;
            if (!(t >= 0)) return Point.MISS;
            Point hit = new Point(a.x + t * (b.x - a.x), a.y + t * (b.y - a.y));
            return hit.inside() ? hit : Point.MISS;
        }
    }

    record Facing(float bodyYaw, float headYaw, float pitch) {
        // The avatar is off-centre, so aim at the actual lens, not the view axis.
        Facing towardCamera(Vector3d fromEye, float amount) {
            if (amount <= 0) return this;
            double horizontal = Math.hypot(fromEye.x, fromEye.z);
            if (horizontal < 1e-6) return this;
            double yaw = Math.toDegrees(Math.atan2(-fromEye.x, fromEye.z));
            float tilt = (float) Math.toDegrees(Math.atan2(-fromEye.y, horizontal));
            float turn = (float) Math.IEEEremainder(yaw - bodyYaw, 360);
            return new Facing(bodyYaw + turn * amount, headYaw * (1 - amount),
                    pitch + (tilt - pitch) * amount);
        }
    }

    static Panel panel(Matrix4fc projection, Matrix4fc view, float pull, long elapsed) {
        float px = projection.m00(), py = projection.m11();
        if (!(px > 0 && py > 0)) throw new IllegalArgumentException("Invalid camera FOV");
        float distance = 1.75f + 0.75f * pull;
        // At 70 degrees this leaves the left third for the avatar. Reduce tilt at wide
        // FOVs so the nearest edge stays readable. Include Back overshoot in both bounds.
        float offset = Math.min(0.28f, 0.36f * px / py) * pull;
        float tilt = Math.min(0.25f, 0.15f * py) * pull;
        float sin = (float) Math.sin(tilt), cos = (float) Math.cos(tilt);
        float ratio = (float) HEIGHT / WIDTH;
        float halfWidth = distance * Math.min((0.94f - offset) / (px * cos + 0.94f * sin),
                0.93f / (py * ratio + 0.93f * sin));
        float scale = 2 * halfWidth / WIDTH * openScale(elapsed);
        // Place the plane in the current camera basis, including view bob and roll.
        Matrix4f world = new Matrix4f(view).invert()
                .translate(distance * offset / px, 0, -distance)
                .rotateY(-tilt).scale(scale, -scale, 1).translate(-WIDTH / 2f, -HEIGHT / 2f, 0);
        return new Panel(projection, view, world);
    }

    /**
     * Smoothly morphs the floating 3D ticket between its exact screen-centered 2D classic footprint
     * ({@code morph = 0}, {@code pull = 0}) and its shoulder-view 3D spatial pose ({@code morph = 1}).
     */
    static Panel panelTransition(Matrix4fc projection, Matrix4fc view, float pull, float morph,
                                 int screenWidth, int screenHeight, float flatK, float effects) {
        if (screenWidth <= 0 || screenHeight <= 0 || !(flatK > 0f)) {
            return panel(projection, view, pull, DURATION_MS);
        }
        float px = projection.m00(), py = projection.m11();
        if (!(px > 0 && py > 0)) throw new IllegalArgumentException("Invalid camera FOV");
        float m = Math.clamp(morph, 0f, 1f);
        float p = Math.clamp(pull, 0f, 1f);
        float arc = (float) Math.sin(m * Math.PI) * Math.clamp(effects, 0f, 1f);
        float distance = 1.75f + 0.75f * p - 0.08f * arc;
        float offset = Math.min(0.28f, 0.36f * px / py) * p;
        float tilt = Math.min(0.25f, 0.15f * py) * p;
        float sin = (float) Math.sin(tilt), cos = (float) Math.cos(tilt);
        float ratio = (float) HEIGHT / WIDTH;
        float spatialHalfWidth = distance * Math.min((0.94f - offset) / (px * cos + 0.94f * sin),
                0.93f / (py * ratio + 0.93f * sin));
        float spatialScale = 2f * spatialHalfWidth / WIDTH;
        float flatScaleX = 2f * distance * flatK / (K * screenWidth * px);
        float flatScaleY = 2f * distance * flatK / (K * screenHeight * py);
        float scaleX = flatScaleX + (spatialScale - flatScaleX) * m;
        float scaleY = flatScaleY + (spatialScale - flatScaleY) * m;
        float pitchArc = 0.055f * arc;
        Matrix4f world = new Matrix4f(view).invert()
                .translate(distance * offset / px, 0, -distance)
                .rotateY(-tilt).rotateX(pitchArc)
                .scale(scaleX, -scaleY, 1).translate(-WIDTH / 2f, -HEIGHT / 2f, 0);
        return new Panel(projection, view, world);
    }

    @FunctionalInterface
    interface Clip {
        /** Fraction of the segment before the first obstruction, 1 for a miss. */
        double fraction(Vector3d from, Vector3d to);
    }

    static Vector3d shoulder(double yaw, double eyeHeight) {
        double r = Math.toRadians(yaw);
        return new Vector3d(1.7 * Math.sin(r) - 1.2 * Math.cos(r),
                Math.min(0, 1.5 - eyeHeight), -1.7 * Math.cos(r) - 1.2 * Math.sin(r));
    }

    static double clearance(Vector3d eye, Vector3d delta, Clip clip) {
        double length = delta.length();
        if (length < 1e-6) return 0;
        double fraction = clip.fraction(eye, new Vector3d(eye).add(delta));
        // Sweep the near plane as well as the center line, including diagonal walls.
        for (int i = 0; i < 8; i++) {
            Vector3d from = new Vector3d(eye).add((i & 1) == 0 ? -.14 : .14,
                    (i & 2) == 0 ? -.14 : .14, (i & 4) == 0 ? -.14 : .14);
            fraction = Math.min(fraction, clip.fraction(from, new Vector3d(from).add(delta)));
        }
        if (!Double.isFinite(fraction)) return 0;
        return fraction >= 1 ? length : Math.max(0, length * fraction - .16);
    }

    /** Ease outward only. A new obstruction must always win in this very frame. */
    static double pullDistance(double safe, double previous, double dt) {
        double target = safe * smooth((float) ((safe - MIN_PULL) / .45));
        if (previous < 0 || previous >= target) return target;
        return previous + (target - previous) * (1 - Math.exp(-10 * dt));
    }
}
