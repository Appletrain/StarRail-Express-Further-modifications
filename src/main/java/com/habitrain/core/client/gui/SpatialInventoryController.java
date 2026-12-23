package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.tailor.DollTailorClient;
import io.wifi.starrailexpress.api.role.RoleClient;
import net.exmo.sre.camera.client.AdvancedCameraDirector;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import static com.habitrain.core.client.gui.SpatialInventoryMath.*;

/** Owned by one inventory. Only the current camera transition is shared across screens. */
public final class SpatialInventoryController {
    private static SpatialInventoryController current;
    private final SpatialInventoryFbo fbo = new SpatialInventoryFbo();
    private SpatialInventoryBackdrop backdrop;
    private Screen owner;
    private TicketInventoryLayer ticket;
    private boolean failed;
    private boolean syncedOnce;
    private boolean lastDesiredSpatial;
    private boolean openingIntro;
    private boolean switching;
    private float morphStart, morphTarget, morph;
    private long switchStarted, switchDuration;
    private long opened, closed, lastUpdate;
    private double available = -1;
    private float blend, closeFrom, pull, gazeX, gazeY;
    private boolean cameraReady;
    private final Vector3d cameraFromEye = new Vector3d();
    private Facing facing;
    private float cameraFacing;
    private float follow;
    private long waveAt = -1;
    private boolean wantsCamera;
    private Panel pending, displayed;

    public record Pose(Vec3 position, float yaw, float pitch, boolean detached) {}

    public static void register() {
        // Resolve the target before player models are posed.
        WorldRenderEvents.BEFORE_ENTITIES.register(context -> {
            var active = current;
            if (active == null || !active.cameraReady) return;
            Minecraft mc = Minecraft.getInstance();
            if (context.camera() != mc.gameRenderer.getMainCamera() || mc.screen != active.owner) return;
            try {
                if (active.owner == null) return;
                if (active.switching) {
                    float flatK = TicketInventoryLayer.layoutScale(active.owner.width, active.owner.height, 1.6f);
                    float effects = motion();
                    active.pending = panelTransition(context.projectionMatrix(), context.positionMatrix(),
                            active.pull, active.morph, active.owner.width, active.owner.height, flatK, effects);
                } else {
                    long panelElapsed = active.openingIntro ? Util.getMillis() - active.opened : DURATION_MS;
                    active.pending = panel(context.projectionMatrix(), context.positionMatrix(), active.pull, panelElapsed);
                }
                active.facing = active.pending.facing(active.cameraFromEye, active.gazeX, active.gazeY)
                        .towardCamera(active.cameraFromEye, smooth(active.cameraFacing));
            } catch (RuntimeException error) {
                active.fail(error);
            }
        });
        // The completed world depth separates the passenger from the scenery, before HUD and ticket.
        WorldRenderEvents.LAST.register(context -> {
            var active = current;
            if (active == null || !active.cameraReady) return;
            Minecraft mc = Minecraft.getInstance();
            if (context.camera() != mc.gameRenderer.getMainCamera() || mc.screen != active.owner) return;
            try {
                active.backdrop.render(context.projectionMatrix(), context.positionMatrix(),
                        context.camera().getPosition(), Util.getMillis() - active.opened,
                        active.blend, mc.options.screenEffectScale().get().floatValue(), active.cameraFromEye);
            } catch (RuntimeException error) {
                active.fail(error);
            }
        });
    }

    public void sync(Screen screen, TicketInventoryLayer layer, boolean waiting) {
        if (!waiting || failed || !canRunSpatial() || Minecraft.getInstance().screen != screen) {
            syncedOnce = false;
            if (owner != null) stop(false);
            return;
        }
        boolean desired = ClientVisualPreferences.isSpatialInventoryEnabled();
        if (!syncedOnce) {
            syncedOnce = true;
            lastDesiredSpatial = desired;
            if (desired) {
                startOpeningSpatial(screen, layer);
            } else if (owner != null) {
                stop(false);
            }
            return;
        }
        if (desired != lastDesiredSpatial) {
            lastDesiredSpatial = desired;
            beginViewSwitch(screen, layer, desired);
        } else if (desired && owner == null) {
            // Recovered after a transient interruption (e.g. director camera ended while inventory remained open).
            startOpeningSpatial(screen, layer);
        }
    }

    private void startOpeningSpatial(Screen screen, TicketInventoryLayer layer) {
        if (owner == screen) return;
        reset();
        syncedOnce = true;
        lastDesiredSpatial = true;
        backdrop = new SpatialInventoryBackdrop();
        current = this;
        owner = screen;
        ticket = layer;
        openingIntro = true;
        switching = false;
        morphStart = morphTarget = morph = 1f;
        switchStarted = switchDuration = 0L;
        cameraFacing = ClientVisualPreferences.isSpatialInventoryFacingCamera() ? 1 : 0;
        opened = Util.getMillis();
        wantsCamera = cameraFacing > 0;
        // Greet the lens shortly after the camera has settled if the player already faces it.
        waveAt = wantsCamera ? opened + OPEN_MS : -1;
    }

    private void beginViewSwitch(Screen screen, TicketInventoryLayer layer, boolean toSpatial) {
        long now = Util.getMillis();
        boolean instant = motion() <= 0.01f;
        if (!toSpatial) {
            if (owner != screen) {
                layer.finishTransitionToFlat(now, false);
                return;
            }
            if (instant) {
                stop(false);
                syncedOnce = true;
                lastDesiredSpatial = false;
                layer.finishTransitionToFlat(now, false);
                return;
            }
            float from = switching ? morph : Math.clamp(blend, 0f, 1f);
            if (from <= 0.001f) {
                stop(false);
                syncedOnce = true;
                lastDesiredSpatial = false;
                layer.finishTransitionToFlat(now, true);
                return;
            }
            openingIntro = false;
            switching = true;
            morphStart = from;
            morphTarget = 0f;
            morph = from;
            switchStarted = now;
            switchDuration = switchDurationMs(from, 0f);
            waveAt = -1;
            layer.triggerPhotoSweep(now);
            return;
        }
        // Switching to 3D spatial view.
        if (instant) {
            if (owner != screen) {
                reset();
                syncedOnce = true;
                lastDesiredSpatial = true;
                backdrop = new SpatialInventoryBackdrop();
                current = this;
                owner = screen;
                ticket = layer;
                opened = now;
            }
            openingIntro = false;
            switching = false;
            morphStart = morphTarget = morph = 1f;
            blend = 1f;
            switchStarted = switchDuration = 0L;
            cameraFacing = ClientVisualPreferences.isSpatialInventoryFacingCamera() ? 1 : 0;
            wantsCamera = cameraFacing > 0;
            waveAt = -1;
            return;
        }
        if (owner != screen) {
            reset();
            syncedOnce = true;
            lastDesiredSpatial = true;
            backdrop = new SpatialInventoryBackdrop();
            current = this;
            owner = screen;
            ticket = layer;
            opened = now;
            lastUpdate = 0;
            available = -1;
            blend = pull = gazeX = gazeY = 0;
            cameraFacing = ClientVisualPreferences.isSpatialInventoryFacingCamera() ? 1 : 0;
            wantsCamera = cameraFacing > 0;
            morphStart = 0f;
            morph = 0f;
        } else {
            float from = switching ? morph : Math.clamp(blend, 0f, 1f);
            morphStart = from;
            morph = from;
            wantsCamera = ClientVisualPreferences.isSpatialInventoryFacingCamera();
        }
        openingIntro = false;
        switching = true;
        morphTarget = 1f;
        switchStarted = now;
        switchDuration = switchDurationMs(morphStart, 1f);
        waveAt = wantsCamera ? now + Math.round(switchDuration * 0.68f) : -1;
        layer.triggerPhotoSweep(now);
    }

    private static boolean canRunSpatial() {
        return !ClientVisualPreferences.isLightweightInventory()
                && (EliminatedRestPromptState.isResting() || RoleClient.game() == null
                || !RoleClient.game().isRunning());
    }

    public static void reset() {
        if (current != null) current.stop(false);
    }

    public void stop(boolean animate) {
        if (owner != null && ticket != null) ticket.setSpatialState(false, 0f, owner.width, owner.height);
        owner = null;
        ticket = null;
        pending = displayed = null;
        cameraReady = false;
        switching = false;
        openingIntro = false;
        if (current == this && animate && blend > 0) {
            closed = Util.getMillis();
            closeFrom = blend;
        } else {
            if (current == this) current = null;
            if (backdrop != null) {
                backdrop.close();
                backdrop = null;
            }
            facing = null;
            available = -1;
            blend = pull = gazeX = gazeY = 0;
            morphStart = morphTarget = morph = 0;
            switchStarted = switchDuration = 0;
            lastUpdate = 0;
            syncedOnce = false;
        }
        fbo.release();
    }

    public void fail(RuntimeException error) {
        failed = true;
        stop(false);
        HabiTrainCore.LOGGER.warn("空间车票渲染失败，本次背包已切回平面车票", error);
    }

    // SRE can cancel Camera.setup before TAIL for a director or security camera.
    // Invalidate the previous world pass before any such cancellation.
    public static void beginCamera(Camera camera) {
        if (current != null && camera == Minecraft.getInstance().gameRenderer.getMainCamera()) {
            current.pending = null;
            current.cameraReady = false;
        }
    }

    public static Pose camera(Camera camera, BlockGetter level, Entity entity, float partial) {
        var active = current;
        Minecraft mc = Minecraft.getInstance();
        if (active == null || camera != mc.gameRenderer.getMainCamera()) return null;
        try {
            if (entity == null || entity != mc.player || level != mc.level || mc.screen != active.owner
                    || mc.player.isSleeping() || !canRunSpatial() || DroneOperatorClient.isCameraControlledByDrone()
                    || DollTailorClient.sewing(mc.player) || DollTailorClient.cameraPitch(0) != 0
                    || VoteLaunchOverlayState.isBlockingNow() || GameEndOverlayState.isBlockingNow()
                    || AdvancedCameraDirector.shouldOverride()) {
                active.stop(false);
                return null;
            }
            return active.updateCamera(camera, level, entity, partial);
        } catch (RuntimeException error) {
            active.fail(error);
            return null;
        }
    }

    private Pose updateCamera(Camera camera, BlockGetter level, Entity entity, float partial) {
        long now = Util.getMillis();
        double dt = lastUpdate == 0 ? 0 : Math.clamp((now - lastUpdate) / 1000.0, 0, .1);
        lastUpdate = now;
        if (owner == null) {
            blend = closeFrom * (1 - smooth((now - closed) / (float) DURATION_MS));
            if (blend <= 0) {
                stop(false);
                return null;
            }
        } else if (switching) {
            float u = switchDuration <= 0L ? 1f : Math.clamp((now - switchStarted) / (float) switchDuration, 0f, 1f);
            morph = Mth.lerp(easeInOut(u), morphStart, morphTarget);
            blend = morph;
            if (u >= 1f) {
                if (morphTarget <= 0f) {
                    var completedTicket = ticket;
                    stop(false);
                    // Preserve syncedOnce=true with lastDesiredSpatial=false so the screen stays in classic 2D.
                    syncedOnce = true;
                    lastDesiredSpatial = false;
                    if (completedTicket != null) completedTicket.finishTransitionToFlat(now, true);
                    return null;
                }
                switching = false;
                morph = morphStart = morphTarget = 1f;
                blend = 1f;
            }
        } else if (openingIntro) {
            blend = easeOut((now - opened) / (float) OPEN_MS);
        } else {
            blend = 1f;
            morph = 1f;
        }
        Vec3 eyePos = camera.isDetached() ? entity.getEyePosition(partial) : camera.getPosition();
        Vector3d eye = new Vector3d(eyePos.x, eyePos.y, eyePos.z);
        float yaw = entity.getViewYRot(partial);
        Vector3d offset = shoulder(yaw, eyePos.y - entity.getPosition(partial).y);
        // Preserve the shoulder bearing and sweep the entire longer path for collisions.
        offset.x *= 1.12;
        offset.z *= 1.12;
        Clip clip = (from, to) -> {
            Vec3 a = new Vec3(from.x, from.y, from.z);
            Vec3 b = new Vec3(to.x, to.y, to.z);
            double visual = clipFraction(level, entity, a, b, ClipContext.Block.VISUAL);
            // Some modded carriage parts have an empty visual shape but a solid collision shape.
            return Math.min(visual, clipFraction(level, entity, a, b, ClipContext.Block.COLLIDER));
        };
        available = pullDistance(clearance(eye, offset, clip), available, dt);
        double length = offset.length();
        pull = (float) (available / length) * blend;
        offset.mul(pull);
        if (camera.isDetached() && blend < 1) {
            // If F5 was already active, interpolate from vanilla's position, checking
            // the whole new eye-to-camera segment even on intermediate frames.
            Vec3 vanilla = camera.getPosition().subtract(eyePos).scale(1 - blend);
            offset.add(vanilla.x, vanilla.y, vanilla.z);
            double safe = clearance(eye, offset, clip);
            if (safe < offset.length()) offset.normalize(safe);
        }
        cameraFromEye.set(offset);
        if (owner != null) {
            float target = ClientVisualPreferences.isSpatialInventoryFacingCamera() ? 1 : 0;
            if ((target > 0) != wantsCamera) {
                wantsCamera = target > 0;
                waveAt = wantsCamera && (!switching || morphTarget > 0.5f) ? now : -1;
            }
            float step = Minecraft.getInstance().options.screenEffectScale().get() <= .01 ? 1 : (float) (dt / .22);
            cameraFacing += Math.clamp(target - cameraFacing, -step, step);
        }
        follow = (float) (1 - Math.exp(-14 * dt));
        cameraReady = true;
        // Keep the avatar near the left third at narrow FOVs too.
        var window = Minecraft.getInstance().getWindow();
        double aspect = window.getWidth() / (double) Math.max(1, window.getHeight());
        double halfFov = Math.toRadians(Minecraft.getInstance().options.fov().get() * .5);
        float correction = (float) Math.toDegrees(Math.atan(.54 * aspect * Math.tan(halfFov)) - Math.atan2(1.2, 1.7));
        float rotation = camera.isDetached() ? blend : smooth(pull * 1.8f);
        // The dolly starts with a small crane arc that decays to nothing, then a barely perceptible
        // handheld drift keeps the shot alive. Both vanish with the effect option set to zero.
        float effects = (float) Math.clamp(Minecraft.getInstance().options.screenEffectScale().get(), 0.0, 1.0);
        float swayYaw;
        float swayPitch;
        float seconds = (now - opened) / 1000f;
        float drift = owner != null ? blend * effects : 0;
        if (switching) {
            // Zero at both endpoints (m=0 and m=1) so perspective switching never snaps the camera angle.
            float switchArc = Mth.sin(morph * Mth.PI) * effects;
            swayYaw = -4.5f * switchArc + drift * .42f * Mth.sin(seconds * .55f);
            swayPitch = 1.6f * switchArc + drift * .26f * Mth.sin(seconds * .43f + 1.3f);
        } else {
            float arc = owner != null && openingIntro ? 1 - Math.clamp((now - opened) / (float) OPEN_MS, 0f, 1f) : 0;
            arc = arc * arc * arc * effects;
            swayYaw = -10f * arc + drift * .42f * Mth.sin(seconds * .55f);
            swayPitch = 3f * arc + drift * .26f * Mth.sin(seconds * .43f + 1.3f);
        }
        return new Pose(eyePos.add(offset.x, offset.y, offset.z),
                Mth.rotLerp(rotation, camera.getYRot(), yaw + correction) + swayYaw,
                Mth.lerp(rotation, camera.getXRot(), 13f) + swayPitch, offset.length() > .48);
    }

    private static double clipFraction(BlockGetter level, Entity entity, Vec3 a, Vec3 b, ClipContext.Block shape) {
        var hit = level.clip(new ClipContext(a, b, shape, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS) return 1;
        return Math.min(Math.nextDown(1.0), a.distanceTo(hit.getLocation()) / a.distanceTo(b));
    }

    // Screen.removed runs before the camera finishes returning to first person.
    public static boolean returningFromTicket(Camera camera) {
        return current != null && current.owner == null && current.cameraReady && camera.isDetached()
                && camera == Minecraft.getInstance().gameRenderer.getMainCamera();
    }

    public static float gazeWeight(Entity player) {
        return current != null && current.cameraReady && current.facing != null && player == Minecraft.getInstance().player
                ? smooth((current.pull - .22f) / .6f) : 0;
    }

    public static float bodyYaw() { return current.facing.bodyYaw(); }
    public static float headYaw() { return current.facing.headYaw(); }
    public static float headPitch() { return current.facing.pitch(); }
    public static float ticketReach() { return 1 - smooth(current.cameraFacing); }

    /** Seconds since the ticket opened, frozen when the effect option is zero. */
    public static float poseSeconds() {
        return motion() <= 0 ? 0 : (Util.getMillis() - current.opened) / 1000f;
    }

    /** Idle motion strength from the vanilla Distortion/Screen effects option. */
    public static float motion() {
        return (float) Math.clamp(Minecraft.getInstance().options.screenEffectScale().get(), 0.0, 1.0);
    }

    /** A short bow of the head as the camera lands. */
    public static float nod() {
        if (!current.openingIntro) return 0;
        float t = (Util.getMillis() - current.opened - 120) / 700f;
        return t <= 0 || t >= 1 ? 0 : Mth.sin(t * Mth.PI) * (1 - smooth(current.cameraFacing));
    }

    /** Raised hand while facing the lens: ramps in and out around a short greeting. */
    public static float waveWeight() {
        float t = current.waveAt < 0 ? 1 : (Util.getMillis() - current.waveAt) / 2100f;
        if (t <= 0 || t >= 1) return 0;
        return smooth(t * 6) * smooth((1 - t) * 6) * smooth(current.cameraFacing);
    }

    public boolean displayed() { return displayed != null; }

    public Point map(double x, double y) {
        return displayed == null ? Point.MISS : displayed.intersect(x, y, owner.width, owner.height);
    }

    public Point project(double x, double y) {
        return displayed == null ? new Point(x, y) : displayed.project(x, y, owner.width, owner.height);
    }

    @FunctionalInterface
    public interface Renderer {
        void render(GuiGraphics graphics, int mouseX, int mouseY);
    }

    /** Only wrap the inherited container pass. HUD messages and tooltips stay on screen. */
    public static void render(Screen screen, GuiGraphics graphics, int mouseX, int mouseY, Renderer original) {
        var active = current;
        if (active != null && screen == active.owner) {
            Panel frame = active.pending;
            active.pending = null;
            if (frame != null) {
                try {
                    active.draw(frame, graphics, original);
                    return;
                } catch (RuntimeException error) {
                    active.fail(error);
                }
            } else {
                active.displayed = null;
                active.ticket.setSpatialState(false, 0f, screen.width, screen.height);
            }
        }
        original.render(graphics, mouseX, mouseY);
    }

    private void draw(Panel frame, GuiGraphics graphics, Renderer original) {
        var mc = Minecraft.getInstance();
        var win = mc.getWindow();
        float spatialMorph = switching ? morph : 1f;
        if (switching) {
            float flatBackdropAlpha = smooth(1f - spatialMorph);
            if (flatBackdropAlpha > 0.005f) {
                ticket.renderFlatBackdrop(graphics, owner.width, owner.height, flatBackdropAlpha);
            }
        }
        // Screen.render receives truncated integers. Read the same subpixel coordinates
        // MouseHandler supplies to clicks, then quantize only once in virtual space.
        double x = mc.mouseHandler.xpos() * owner.width / win.getScreenWidth();
        double y = mc.mouseHandler.ypos() * owner.height / win.getScreenHeight();
        Point hit = frame.intersect(x, y, owner.width, owner.height);
        ticket.setSpatialState(true, spatialMorph, WIDTH, HEIGHT);
        ticket.screenPointer(x, y);
        gazeX = Mth.lerp(follow, gazeX, hit.inside() ? (float) (2 * hit.x() / WIDTH - 1) : 0);
        gazeY = Mth.lerp(follow, gazeY, hit.inside() ? (float) (2 * hit.y() / HEIGHT - 1) : 0);
        float alpha = openingIntro ? smooth((Util.getMillis() - opened) / 150f) : 1f;
        fbo.render(graphics, frame, alpha, spatialMorph, hit, Mth.floor(x), Mth.floor(y),
                canvas -> original.render(canvas, hit.ix(), hit.iy()));
        displayed = frame;
    }
}
