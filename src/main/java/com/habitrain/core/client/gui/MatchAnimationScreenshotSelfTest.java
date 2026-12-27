package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.network.GameEndTransitionPayload;
import com.habitrain.core.network.OptionVotePayload;
import com.mojang.blaze3d.platform.Window;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Automated real-client Full-HD ({@code 1920x1080}, GUI Scale 3 {@code 640x360} &amp; GUI Scale 4 {@code 480x270})
 * visual verification harness covering all 10 match start/end animation fixes and related pages.
 *
 * <p>Completely inert unless {@code -Dhabitrain.matchAnimScreenshotDir=<dir>} or
 * {@code HABITRAIN_MATCH_ANIM_SCREENSHOT_DIR=<dir>} is explicitly provided. Add
 * {@code -Dhabitrain.lightMotionAudit=true} in an isolated F6 client for a world-free ticket check.</p>
 */
@Environment(EnvType.CLIENT)
public final class MatchAnimationScreenshotSelfTest {
    private static final String PROP = "habitrain.matchAnimScreenshotDir";
    private static final String ENV = "HABITRAIN_MATCH_ANIM_SCREENSHOT_DIR";

    private static final boolean LIGHT_AUDIT = Boolean.getBoolean("habitrain.lightMotionAudit");

    private enum Stage {
        WAIT_WORLD,
        S01_BOARDING_KILLER_640,
        S02_BOARDING_COMPACT_480,
        S03_OPTION_VOTE_480,
        S04_RESET_HUD_640,
        S05_LAUNCH_ASSIGNING_640,
        S06_LAUNCH_COMPACT_480,
        S07_LAUNCH_PRE_TEAR_640,
        S08_LAUNCH_MID_TEAR_SKY_640,
        S09_END_SCRAPS_FLIGHT_640,
        S10_END_PASSENGERS_GILT_640,
        S11_END_KILLERS_PULSE_GLITCH_640,
        S12_END_MVP_COMPACT_480,
        S13_END_AGING_WRINKLE_640,
        S14_END_MID_BURN_SKY_640,
        DONE
    }

    private static boolean initialized;
    private static Path outDir;
    private static Stage stage = Stage.WAIT_WORLD;
    private static int readyTicks;
    private static int framesOnStage;
    private static boolean worldOpenRequested;
    private static final Set<Screen> handledScreens = Collections.newSetFromMap(new IdentityHashMap<>());
    private static Screen activeScreen;
    private static RoleAnnouncementText killerRole;

    private MatchAnimationScreenshotSelfTest() {
    }

    public static void initIfRequested() {
        String raw = System.getProperty(PROP);
        if (raw == null || raw.isBlank()) {
            raw = System.getenv(ENV);
        }
        if (raw == null || raw.isBlank() || initialized) {
            return;
        }
        initialized = true;
        outDir = Path.of(raw).toAbsolutePath().normalize();
        HabiTrainCore.LOGGER.info("[MatchAnimationScreenshotSelfTest] Enabled; saving screenshots to {}", outDir);
        ScreenEvents.AFTER_INIT.register((client, scr, scaledW, scaledH) -> {
            if (stage != Stage.DONE && scr == activeScreen) {
                ScreenEvents.beforeRender(scr).register((renderedScr, g, mx, my, dt) -> {
                    if (stage != Stage.DONE && renderedScr == activeScreen) {
                        if (LIGHT_AUDIT) {
                            g.fillGradient(0, 0, renderedScr.width, renderedScr.height, 0xFF889AB2, 0xFF303A50);
                        }
                        syncStageClockBeforeRender();
                    }
                });
                ScreenEvents.afterRender(scr).register((renderedScr, g, mx, my, dt) -> {
                    if (stage != Stage.DONE && renderedScr == activeScreen) {
                        onAfterRender();
                    }
                });
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(MatchAnimationScreenshotSelfTest::onEndTick);
    }

    private static void applyViewport(Minecraft mc, int guiScale) {
        try {
            if (!"zh_cn".equals(mc.options.languageCode)) {
                mc.options.languageCode = "zh_cn";
                mc.getLanguageManager().setSelected("zh_cn");
                mc.reloadResourcePacks();
            }
        } catch (Throwable ignored) {
        }
        try {
            Window win = mc.getWindow();
            if (win != null && (win.getWidth() != 1920 || win.getHeight() != 1080)) {
                GLFW.glfwSetWindowSize(win.getWindow(), 1920, 1080);
            }
            if (mc.options.guiScale().get() != guiScale) {
                mc.options.guiScale().set(guiScale);
                mc.resizeDisplay();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void orientPlayerToBrightSky(Minecraft mc) {
        if (mc.player != null) {
            mc.player.setXRot(-38.0f);
            mc.player.xRotO = -38.0f;
        }
        if (mc.level != null && mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            for (var serverLevel : mc.getSingleplayerServer().getAllLevels()) {
                serverLevel.setDayTime(6000L);
                serverLevel.setWeatherParameters(6000, 0, false, false);
            }
        }
    }

    private static void onEndTick(Minecraft mc) {
        if (stage == Stage.DONE) {
            return;
        }
        mc.noRender = false;
        mc.options.pauseOnLostFocus = false;
        try {
            if (stage == Stage.WAIT_WORLD && LIGHT_AUDIT) {
                if (mc.getOverlay() != null || mc.screen == null || ++readyTicks < 20) return;
                if (!LightMotion.enabled()) throw new IllegalStateException("Enable F6 and nonzero Screen Effects for this audit");
                enterStage(mc, Stage.S05_LAUNCH_ASSIGNING_640);
                return;
            }
            if (stage == Stage.WAIT_WORLD) {
                if (mc.level == null) {
                    if (mc.getOverlay() != null) {
                        return;
                    }
                    if (!worldOpenRequested && mc.screen != null) {
                        worldOpenRequested = true;
                        applyViewport(mc, 3);
                        HabiTrainCore.LOGGER.info("[MatchAnimationScreenshotSelfTest] Opening AuditWorld from screen={}...",
                                mc.screen.getClass().getName());
                        mc.createWorldOpenFlows().openWorld("AuditWorld", mc::stop);
                        return;
                    }
                    if (mc.screen != null && handledScreens.add(mc.screen)) {
                        if (mc.screen instanceof ConfirmScreen confirm) {
                            for (var child : confirm.children()) {
                                if (child instanceof Button btn) {
                                    btn.onPress();
                                    break;
                                }
                            }
                        } else if (mc.screen instanceof BackupConfirmScreen backup) {
                            List<Button> buttons = new ArrayList<>();
                            for (var child : backup.children()) {
                                if (child instanceof Button btn) buttons.add(btn);
                            }
                            if (buttons.size() >= 2) buttons.get(1).onPress();
                            else if (!buttons.isEmpty()) buttons.getFirst().onPress();
                        }
                    }
                    return;
                }
                if (mc.player == null) {
                    return;
                }
                if (mc.screen instanceof PauseScreen) {
                    mc.setScreen(null);
                }
                if (readyTicks == 0) {
                    applyViewport(mc, 3);
                }
                orientPlayerToBrightSky(mc);
                readyTicks++;
                if (readyTicks < 8) {
                    return;
                }
                killerRole = buildKillerShowcaseRole();
                enterStage(mc, Stage.S01_BOARDING_KILLER_640);
                return;
            }
            orientPlayerToBrightSky(mc);
            if (activeScreen != null && mc.screen != activeScreen && mc.getOverlay() == null) {
                mc.setScreen(activeScreen);
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[MatchAnimationScreenshotSelfTest] Tick error", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static RoleAnnouncementText buildKillerShowcaseRole() {
        return new RoleAnnouncementText(ResourceLocation.fromNamespaceAndPath("habitrain_core", "mime_killer"), 0x8B0000);
    }

    private static void enterStage(Minecraft mc, Stage next) {
        stage = next;
        framesOnStage = 0;
        switch (next) {
            case S01_BOARDING_KILLER_640 -> {
                applyViewport(mc, 3);
                activeScreen = new HudShowcaseScreen(true, false);
                mc.setScreen(activeScreen);
            }
            case S02_BOARDING_COMPACT_480 -> {
                applyViewport(mc, 4);
                activeScreen = new HudShowcaseScreen(true, true);
                mc.setScreen(activeScreen);
            }
            case S03_OPTION_VOTE_480 -> {
                applyViewport(mc, 4);
                OptionVoteState.update(new OptionVotePayload("map", true, 11, 15, 1, "", "", "", List.of(
                        new OptionVotePayload.Entry("starlight_express", "星夜卧铺特快", 7),
                        new OptionVotePayload.Entry("abyss_station", "深渊潮涌观测站", 4),
                        new OptionVotePayload.Entry("clockwork_manor", "发条迷雾公馆", 2)
                )));
                OptionVoteState.select("starlight_express");
                activeScreen = new OptionVoteScreen(null);
                mc.setScreen(activeScreen);
            }
            case S04_RESET_HUD_640 -> {
                applyViewport(mc, 3);
                VoteLaunchSession.clear();
                VoteLaunchSession.begin("starlight_express");
                VoteLaunchSession.updateProgress(78, 12, 2, "starlight_express", "classic");
                MapResetProgressHud.reset();
                activeScreen = new HudShowcaseScreen(false, false);
                mc.setScreen(activeScreen);
            }
            case S05_LAUNCH_ASSIGNING_640 -> {
                applyViewport(mc, 3);
                VoteLaunchSession.clear();
                VoteLaunchTransitionScreen launch = new VoteLaunchTransitionScreen(null, "星夜卧铺特快");
                launch.updateProgress(100, 14, 2, "星夜卧铺特快", "classic");
                activeScreen = launch;
                mc.setScreen(launch);
            }
            case S06_LAUNCH_COMPACT_480 -> {
                applyViewport(mc, 4);
                VoteLaunchSession.clear();
                VoteLaunchTransitionScreen launch = new VoteLaunchTransitionScreen(null, "星夜卧铺特快");
                launch.updateProgress(100, 14, 2, "星夜卧铺特快", "classic");
                activeScreen = launch;
                mc.setScreen(launch);
            }
            case S07_LAUNCH_PRE_TEAR_640 -> {
                applyViewport(mc, 3);
                VoteLaunchSession.clear();
                VoteLaunchTransitionScreen launch = new VoteLaunchTransitionScreen(null, "星夜卧铺特快");
                launch.updateProgress(100, 14, 2, "星夜卧铺特快", "classic");
                activeScreen = launch;
                mc.setScreen(launch);
            }
            case S08_LAUNCH_MID_TEAR_SKY_640 -> {
                applyViewport(mc, 3);
                VoteLaunchSession.clear();
                VoteLaunchTransitionScreen launch = new VoteLaunchTransitionScreen(null, "星夜卧铺特快");
                launch.updateProgress(100, 14, 2, "星夜卧铺特快", "classic");
                activeScreen = launch;
                mc.setScreen(launch);
            }
            case S09_END_SCRAPS_FLIGHT_640 -> {
                applyViewport(mc, 3);
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "PASSENGERS", "classic", "", 0, "", List.of(), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            case S10_END_PASSENGERS_GILT_640 -> {
                applyViewport(mc, 3);
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "PASSENGERS", "classic", "", 0, "", List.of(), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            case S11_END_KILLERS_PULSE_GLITCH_640 -> {
                applyViewport(mc, 3);
                UUID pid = mc.player != null ? mc.player.getUUID() : UUID.randomUUID();
                String pname = mc.player != null ? mc.player.getGameProfile().getName() : "AuditPlayer";
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "KILLERS", "classic", "", 0, "", List.of(
                        new GameEndTransitionPayload.MvpPlayer(pid, pname, 485, 5, 312, 4,
                                GameEndTransitionPayload.ROLE_TYPE_KILLER)
                ), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            case S12_END_MVP_COMPACT_480 -> {
                applyViewport(mc, 4);
                UUID pid = mc.player != null ? mc.player.getUUID() : UUID.randomUUID();
                String pname = mc.player != null ? mc.player.getGameProfile().getName() : "AuditPlayer";
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "KILLERS", "sre:murder", "", 0, "", List.of(
                        new GameEndTransitionPayload.MvpPlayer(pid, pname, 485, 5, 312, 4,
                                GameEndTransitionPayload.ROLE_TYPE_KILLER)
                ), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            case S13_END_AGING_WRINKLE_640 -> {
                applyViewport(mc, 3);
                UUID pid = mc.player != null ? mc.player.getUUID() : UUID.randomUUID();
                String pname = mc.player != null ? mc.player.getGameProfile().getName() : "AuditPlayer";
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "PASSENGERS", "classic", "", 0, "", List.of(
                        new GameEndTransitionPayload.MvpPlayer(pid, pname, 390, 2, 295, 6,
                                GameEndTransitionPayload.ROLE_TYPE_SHERIFF)
                ), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            case S14_END_MID_BURN_SKY_640 -> {
                applyViewport(mc, 3);
                UUID pid = mc.player != null ? mc.player.getUUID() : UUID.randomUUID();
                String pname = mc.player != null ? mc.player.getGameProfile().getName() : "AuditPlayer";
                GameEndTransitionScreen end = new GameEndTransitionScreen(new GameEndTransitionPayload(
                        "KILLERS", "classic", "", 0, "", List.of(
                        new GameEndTransitionPayload.MvpPlayer(pid, pname, 485, 5, 312, 4,
                                GameEndTransitionPayload.ROLE_TYPE_KILLER)
                ), true));
                activeScreen = end;
                mc.setScreen(end);
            }
            default -> {
            }
        }
    }

    private static void syncStageClockBeforeRender() {
        if (LIGHT_AUDIT) {
            if (activeScreen instanceof VoteLaunchTransitionScreen launch) {
                switch (stage) {
                    case S05_LAUNCH_ASSIGNING_640 -> launch.lockForAudit(220L, false, 0, false, -1, 78);
                    case S06_LAUNCH_COMPACT_480 -> launch.lockForAudit(3200L, true, 1200, false, -1, 100);
                    case S07_LAUNCH_PRE_TEAR_640 -> launch.lockForAudit(6000L, true, 4200, true, 120, 100);
                    default -> { }
                }
            } else if (activeScreen instanceof GameEndTransitionScreen end) {
                switch (stage) {
                    case S09_END_SCRAPS_FLIGHT_640 -> end.lockForAudit(180L, -1, -1);
                    case S10_END_PASSENGERS_GILT_640 -> end.lockForAudit(2200L, -1, -1);
                    case S11_END_KILLERS_PULSE_GLITCH_640 -> end.lockForAudit(2000L, 700L, -1);
                    case S12_END_MVP_COMPACT_480 -> end.lockForAudit(4000L, 2700L, -1);
                    case S13_END_AGING_WRINKLE_640 -> end.lockForAudit(4900L, 3600L, 150);
                    default -> { }
                }
            }
            return;
        }
        if (activeScreen instanceof VoteLaunchTransitionScreen launch) {
            switch (stage) {
                case S05_LAUNCH_ASSIGNING_640 -> launch.seekForSelfTest(5_200L, true, 3_400L, false, -1L, 100.0f);
                case S06_LAUNCH_COMPACT_480 -> launch.seekForSelfTest(4_600L, true, 2_800L, true, -1L, 100.0f);
                case S07_LAUNCH_PRE_TEAR_640 -> launch.seekForSelfTest(6_000L, true, 4_200L, true, 235L, 100.0f);
                case S08_LAUNCH_MID_TEAR_SKY_640 -> launch.seekForSelfTest(6_500L, true, 4_700L, true, 540L, 100.0f);
                default -> {
                }
            }
        } else if (activeScreen instanceof GameEndTransitionScreen end) {
            switch (stage) {
                case S09_END_SCRAPS_FLIGHT_640 -> end.seekForSelfTest(1_180L, -1L, -1L);
                case S10_END_PASSENGERS_GILT_640 -> end.seekForSelfTest(5_350L, -1L, -1L);
                case S11_END_KILLERS_PULSE_GLITCH_640 -> end.seekForSelfTest(9_230L, 4_560L, -1L);
                case S12_END_MVP_COMPACT_480 -> end.seekForSelfTest(10_600L, 5_900L, -1L);
                case S13_END_AGING_WRINKLE_640 -> end.seekForSelfTest(11_400L, 6_600L, 730L);
                case S14_END_MID_BURN_SKY_640 -> {
                    // 连续推进燃烧进度，让 TicketFire 沿实时火线自然生成足够火星、烟团、微卷炭灰与深琥珀火光
                    long burnExitMs = 820L + Math.min(1_260L, framesOnStage * 78L);
                    end.seekForSelfTest(12_200L, 7_400L, burnExitMs);
                }
                default -> {
                }
            }
        }
    }

    private static void onAfterRender() {
        framesOnStage++;
        int neededFrames = switch (stage) {
            case S03_OPTION_VOTE_480 -> 20;
            case S04_RESET_HUD_640 -> 14;
            case S14_END_MID_BURN_SKY_640 -> 16;
            default -> 4;
        };
        if (framesOnStage < neededFrames) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            Files.createDirectories(outDir);
            if (LIGHT_AUDIT) {
                if (activeScreen instanceof GameEndTransitionScreen end && end.liveFireParticleCountForTest() != 0) {
                    throw new IllegalStateException("F6 spawned fire particles");
                }
                saveFramebuffer(mc, "light-" + stage.name().substring(1, 3) + ".png");
                if (stage == Stage.S13_END_AGING_WRINKLE_640) {
                    stage = Stage.DONE;
                    mc.stop();
                } else {
                    enterStage(mc, stage == Stage.S07_LAUNCH_PRE_TEAR_640
                            ? Stage.S09_END_SCRAPS_FLIGHT_640 : Stage.values()[stage.ordinal() + 1]);
                }
                return;
            }
            switch (stage) {
                case S01_BOARDING_KILLER_640 -> {
                    saveFramebuffer(mc, "01_boarding_killer_640x360.png");
                    enterStage(mc, Stage.S02_BOARDING_COMPACT_480);
                }
                case S02_BOARDING_COMPACT_480 -> {
                    saveFramebuffer(mc, "02_boarding_compact_480x270.png");
                    enterStage(mc, Stage.S03_OPTION_VOTE_480);
                }
                case S03_OPTION_VOTE_480 -> {
                    saveFramebuffer(mc, "03_vote_screen_480x270.png");
                    OptionVoteState.update(new OptionVotePayload("", false, 0, 15, 1, "", "", "", List.of()));
                    enterStage(mc, Stage.S04_RESET_HUD_640);
                }
                case S04_RESET_HUD_640 -> {
                    saveFramebuffer(mc, "04_reset_hud_640x360.png");
                    VoteLaunchSession.clear();
                    MapResetProgressHud.reset();
                    enterStage(mc, Stage.S05_LAUNCH_ASSIGNING_640);
                }
                case S05_LAUNCH_ASSIGNING_640 -> {
                    saveFramebuffer(mc, "05_launch_assigning_640x360.png");
                    enterStage(mc, Stage.S06_LAUNCH_COMPACT_480);
                }
                case S06_LAUNCH_COMPACT_480 -> {
                    saveFramebuffer(mc, "06_launch_compact_480x270.png");
                    enterStage(mc, Stage.S07_LAUNCH_PRE_TEAR_640);
                }
                case S07_LAUNCH_PRE_TEAR_640 -> {
                    saveFramebuffer(mc, "07_launch_pre_tear_tension_640x360.png");
                    enterStage(mc, Stage.S08_LAUNCH_MID_TEAR_SKY_640);
                }
                case S08_LAUNCH_MID_TEAR_SKY_640 -> {
                    saveFramebuffer(mc, "08_launch_mid_tear_sky_640x360.png");
                    enterStage(mc, Stage.S09_END_SCRAPS_FLIGHT_640);
                }
                case S09_END_SCRAPS_FLIGHT_640 -> {
                    saveFramebuffer(mc, "09_end_scraps_flight_640x360.png");
                    enterStage(mc, Stage.S10_END_PASSENGERS_GILT_640);
                }
                case S10_END_PASSENGERS_GILT_640 -> {
                    saveFramebuffer(mc, "10_end_passengers_gilt_no_mvp_640x360.png");
                    enterStage(mc, Stage.S11_END_KILLERS_PULSE_GLITCH_640);
                }
                case S11_END_KILLERS_PULSE_GLITCH_640 -> {
                    saveFramebuffer(mc, "11_end_killers_pulse_glitch_640x360.png");
                    enterStage(mc, Stage.S12_END_MVP_COMPACT_480);
                }
                case S12_END_MVP_COMPACT_480 -> {
                    saveFramebuffer(mc, "12_end_mvp_settled_compact_480x270.png");
                    enterStage(mc, Stage.S13_END_AGING_WRINKLE_640);
                }
                case S13_END_AGING_WRINKLE_640 -> {
                    saveFramebuffer(mc, "13_end_aging_wrinkle_640x360.png");
                    enterStage(mc, Stage.S14_END_MID_BURN_SKY_640);
                }
                case S14_END_MID_BURN_SKY_640 -> {
                    saveFramebuffer(mc, "14_end_mid_burn_sky_640x360.png");
                    HabiTrainCore.LOGGER.info("[MatchAnimationScreenshotSelfTest] All 14 verification screenshots captured!");
                    stage = Stage.DONE;
                    activeScreen = null;
                    mc.stop();
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[MatchAnimationScreenshotSelfTest] Capture failure", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static void saveFramebuffer(Minecraft mc, String fileName) throws Exception {
        Path target = outDir.resolve(fileName);
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
        }
        HabiTrainCore.LOGGER.info("[MatchAnimationScreenshotSelfTest] Saved {} ({}x{} GUI)",
                target, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private static final class HudShowcaseScreen extends Screen {
        private final boolean boardingMode;
        private final boolean jumpAllowed;

        private HudShowcaseScreen(boolean boardingMode, boolean jumpAllowed) {
            super(Component.empty());
            this.boardingMode = boardingMode;
            this.jumpAllowed = jumpAllowed;
        }

        @Override
        public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Minecraft mc = Minecraft.getInstance();
            if (boardingMode) {
                int cx = this.width / 2;
                int cy = this.height / 2;
                g.fill(cx - 4, cy, cx + 5, cy + 1, 0x88FFFFFF);
                g.fill(cx, cy - 4, cx + 1, cy + 5, 0x88FFFFFF);
                RoundWelcomeHudRenderer.renderWelcomeHud(
                        mc.font, g, 56.5f, killerRole, false, 2, 10, jumpAllowed, false);
            } else {
                MapResetProgressHud.render(g);
            }
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
