package com.habitrain.core.client.gui;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static com.habitrain.core.client.gui.SpatialInventoryMath.*;
import static org.junit.jupiter.api.Assertions.*;

class SpatialInventoryMathTest {
    private static final Matrix4f VIEW = new Matrix4f().rotateX(.18f).rotateY(2.7f).rotateZ(-.03f);

    @Test
    void cameraModeLooksStraightAtTheLensIndependentOfCursorAndWorldYaw() {
        var projection = new Matrix4f().perspective(1.22f, 16f / 9, .05f, 1024);
        for (int yaw : new int[]{0, 90, 179, -179, -90, 270}) {
            var view = new Matrix4f().rotateX(.175f).rotateY((float) Math.toRadians(yaw + 180));
            var frame = panel(projection, view, 1, 500);
            var offset = shoulder(yaw, 1.62);
            for (float cursor : new float[]{-.9f, 0, .9f}) {
                var reading = frame.facing(offset, cursor, -cursor);
                assertEquals(reading, reading.towardCamera(offset, 0));
                var facing = reading.towardCamera(offset, 1);
                assertEquals(0, facing.headYaw(), .001);
                double body = Math.toRadians(facing.bodyYaw()), pitch = Math.toRadians(facing.pitch());
                var look = new Vector3d(-Math.sin(body) * Math.cos(pitch), -Math.sin(pitch), Math.cos(body) * Math.cos(pitch));
                assertEquals(1, look.dot(offset) / offset.length(), 1e-6);
            }
        }
        var start = new Facing(179, 20, 10);
        var halfway = start.towardCamera(new Vector3d(.017455, 0, -1), .5f);
        assertEquals(180, halfway.bodyYaw(), .001);
        assertEquals(10, halfway.headYaw());
        assertEquals(5, halfway.pitch());
    }

    @Test
    void gazeTracksTheSameTicketAfterTurningAroundAndCrossingTheYawSeam() {
        var projection = new Matrix4f().perspective(1.22f, 16f / 9, .05f, 1024);
        float baseline = 0;
        for (int yaw : new int[]{0, 90, 179, -179, -90, 270}) {
            var view = new Matrix4f().rotateX(.175f).rotateY((float) Math.toRadians(yaw + 180));
            var frame = panel(projection, view, 1, 500);
            var offset = shoulder(yaw, 1.62);
            var center = frame.facing(offset, 0, 0);
            if (yaw == 0) baseline = center.bodyYaw();
            assertTrue(baseline > 45 && baseline < 90);
            assertEquals(0, Math.IEEEremainder(center.bodyYaw() - yaw - baseline, 360), .001);
            assertEquals(0, center.headYaw(), .001);
            assertTrue(frame.facing(offset, 0, -.7f).pitch() < center.pitch());
            assertTrue(frame.facing(offset, 0, .7f).pitch() > center.pitch());
            assertTrue(frame.facing(offset, -.6f, 0).headYaw() < 0);
            assertTrue(frame.facing(offset, .6f, 0).headYaw() > 0);
        }
    }

    @Test
    void allCornersAndHotbarRoundTripDuringOpeningAtEveryScale() {
        for (int[] pixels : new int[][]{{1920, 1080}, {2560, 1440}, {3840, 2160}, {1024, 768},
                {3440, 1440}, {751, 1051}, {854, 480}}) {
            for (int guiScale = 1; guiScale <= pixels[1] / 240; guiScale++) {
                int w = Math.ceilDiv(pixels[0], guiScale);
                int h = Math.ceilDiv(pixels[1], guiScale);
                for (int fov : new int[]{30, 70, 90, 110}) {
                    var projection = new Matrix4f().perspective((float) Math.toRadians(fov),
                            (float) pixels[0] / pixels[1], .05f, 1024);
                    for (int time : new int[]{0, 75, 175, 300, 500}) {
                        Panel panel = panel(projection, VIEW, smooth(time / 300f), time);
                        for (float x : new float[]{.5f, WIDTH / 2f, WIDTH - .5f}) {
                            for (float y : new float[]{.5f, HEIGHT / 2f, HEIGHT - .5f}) {
                                assertHit(panel, x, y, w, h);
                            }
                        }
                        for (int slot = 0; slot < 9; slot++) {
                            int left = TicketInventoryLayer.slotFrameX((WIDTH - 324 * K) / 2, slot, K);
                            int top = TicketInventoryLayer.slotFrameY((HEIGHT - 152 * K) / 2, K);
                            assertHit(panel, left + .5f, top + .5f, w, h);
                            assertHit(panel, left + 16 * K - .5f, top + 16 * K - .5f, w, h);
                        }
                    }
                }
            }
        }
    }

    private static void assertHit(Panel panel, float x, float y, int w, int h) {
        Point projected = panel.project(x, y, w, h);
        assertTrue(projected.x() > 0 && projected.x() < w);
        assertTrue(projected.y() > 0 && projected.y() < h);
        Point hit = panel.intersect(projected.x(), projected.y(), w, h);
        assertTrue(hit.inside());
        assertEquals(x, hit.x(), .01);
        assertEquals(y, hit.y(), .01);
    }

    @Test
    void independentWorldRotationAndOffPanelMisses() {
        var p = new Matrix4f().perspective(1.2f, 1.7f, .05f, 512);
        var world = new Matrix4f(VIEW).invert().translate(.25f, .12f, -3)
                .rotateX(.16f).rotateY(.34f).scale(.003f, -.003f, 1).translate(-320, -280, 0);
        Panel panel = new Panel(p, VIEW, world);
        assertHit(panel, 39.32f, 602.17f, 1280, 720);
        for (Point point : new Point[]{new Point(-1, 100), new Point(WIDTH + 1, 100),
                new Point(300, -1), new Point(300, HEIGHT + 1)}) {
            Point outside = panel.project(point.x(), point.y(), 1280, 720);
            assertFalse(panel.intersect(outside.x(), outside.y(), 1280, 720).inside());
        }
        assertFalse(panel.intersect(Double.NaN, 0, 1280, 720).inside());
        assertThrows(IllegalArgumentException.class, () -> new Panel(p, VIEW, new Matrix4f().zero()));
    }

    @Test
    void raysBehindCameraAndInvalidViewportsCannotPickAnItem() {
        var p = new Matrix4f().perspective(1.2f, 1.7f, .05f, 512);
        Panel behind = new Panel(p, new Matrix4f(), new Matrix4f().translation(-1, -1, 3));
        assertSame(Point.MISS, behind.intersect(640, 360, 1280, 720));
        Panel near = panel(p, VIEW, 0, 300);
        assertSame(Point.MISS, near.intersect(0, 0, 0, 0));
        assertHit(near, WIDTH / 2f, HEIGHT / 2f, 1280, 720);
        assertThrows(IllegalArgumentException.class, () -> pixelScale(1920, 1080, 512));
    }

    @Test
    void compactCanvasReservesBothStampRowsStatusAndFooter() {
        assertTrue(TicketInventoryLayer.waitingStatusCeiling(HEIGHT / 2f, K) >= 60);
        assertTrue(HEIGHT / 2 + (76 + 57 + 18) * K < HEIGHT);
        assertTrue(WIDTH > (324 + 2 * 12) * K);
        assertTrue(324f * K / WIDTH > .85f);
        assertEquals(2, pixelScale(1920, 1080, 8192));
        assertEquals(3, pixelScale(2560, 1440, 8192));
        assertEquals(4, pixelScale(3840, 2160, 8192));
        assertTrue(pixelScale(3840, 2160, 2048) * WIDTH <= 2048);
        assertTrue(openScale(0) > 0 && openScale(175) > 1);
        assertEquals(1, openScale(300));
    }

    @Test
    void cameraDollyIsMonotonicAndLandsExactly() {
        assertEquals(0, easeOut(0));
        assertEquals(1, easeOut(1));
        assertEquals(1, easeOut(7));
        float previous = -1;
        for (int i = 0; i <= 100; i++) {
            float value = easeOut(i / 100f);
            assertTrue(value >= previous && value <= 1);
            previous = value;
        }
        assertTrue(easeOut(.2f) > smooth(.2f));
    }

    @Test
    void wallAndCornerStopCameraImmediatelyAndOnlyEaseOutward() {
        Vector3d eye = new Vector3d(1234567, 72.62, -56789);
        Vector3d delta = shoulder(0, 1.62);
        assertEquals(-1.2, delta.x, 1e-6);
        assertEquals(-1.7, delta.z, 1e-6);
        double free = clearance(eye, delta, (a, b) -> 1);
        assertEquals(delta.length(), free);
        double wall = clearance(eye, delta, (a, b) -> (a.z - (eye.z - 1.35)) / (a.z - b.z));
        assertTrue(wall > .8 && wall < free);
        assertTrue(pullDistance(wall, free, .016) <= wall);
        double corner = clearance(eye, delta, (a, b) -> a.x < eye.x && a.y > eye.y ? .25 : 1);
        assertEquals(0, pullDistance(corner, free, .016));
        assertEquals(0, pullDistance(clearance(eye, delta, (a, b) -> .02), free, .5));
        double recovering = pullDistance(free, 0, .016);
        assertTrue(recovering > 0 && recovering < free);
        assertEquals(0, clearance(eye, delta, (a, b) -> Double.NaN));
    }

    @Test
    void wavingArmStaysClearOfPlayerHeadForBothArmsAndModels() {
        for (boolean right : new boolean[]{true, false}) {
            float pivotX = right ? -5f : 5f;
            float innerLocalX = right ? 1f : -1f;
            float tipLocalX = right ? -1f : 1f;
            for (boolean slim : new boolean[]{false, true}) {
                float pivotY = slim ? 2.5f : 2f;
                for (int step = 1; step <= 20; step++) {
                    float wave = step / 20f;
                    float xRot = wave * WAVE_ARM_X_ROT;
                    for (int phase = 0; phase < 32; phase++) {
                        float seconds = (float) (phase * Math.PI * 2.0 / (32.0 * 13.0));
                        float zRot = wave * waveArmZRot(right, seconds);
                        Quaternionf rot = new Quaternionf().rotationZYX(zRot, 0f, xRot);
                        for (float vy = -2f; vy <= 10f; vy += 0.5f) {
                            for (float vz : new float[]{-2f, 0f, 2f}) {
                                Vector3f p = new Vector3f(innerLocalX, vy, vz).rotate(rot).add(pivotX, pivotY, 0f);
                                boolean insideHead = Math.abs(p.x) < 4f && p.y > -8f && p.y < 0f && Math.abs(p.z) < 4f;
                                assertFalse(insideHead, () -> "Arm clipped head at " + p + " (right=" + right
                                        + ", slim=" + slim + ", wave=" + wave + ", zRot=" + zRot + ")");
                            }
                        }
                        if (step == 20) {
                            Vector3f tip = new Vector3f(tipLocalX, 10f, 0f).rotate(rot).add(pivotX, pivotY, 0f);
                            assertTrue(right ? tip.x < -7f : tip.x > 7f,
                                    () -> "Raised hand should wave outward on its own side: " + tip);
                        }
                    }
                }
            }
        }
    }
}
