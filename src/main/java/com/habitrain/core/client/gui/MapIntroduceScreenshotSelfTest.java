package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.cache.ClientMapIntroCache;
import com.habitrain.core.network.MapVoteProfilePayload;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen;
import io.wifi.starrailexpress.network.MapIntroSyncPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Automated real-client visual &amp; functional verification harness for the refactored
 * {@link MapIntroduceScreen} &amp; {@code MapIntroduceScreenMixin}.
 *
 * <p>Completely inert unless {@code -Dhabitrain.mapIntroScreenshotDir=<dir>} or
 * {@code HABITRAIN_MAP_INTRO_SCREENSHOT_DIR=<dir>} is explicitly provided.</p>
 */
@Environment(EnvType.CLIENT)
public final class MapIntroduceScreenshotSelfTest {

    private static final String PROP = "habitrain.mapIntroScreenshotDir";
    private static final String ENV = "HABITRAIN_MAP_INTRO_SCREENSHOT_DIR";

    private enum Stage {
        WAIT_BOOT,
        STAGE1_UNSYNCED_LOADING,
        STAGE2_MAP_WITH_PREVIEW,
        STAGE3_MAP_NO_PREVIEW,
        STAGE4_BLOCK_SPECIMEN,
        STAGE5_MECHANICS_MANUAL,
        STAGE6_COMPACT_480X270,
        DONE
    }

    private static boolean initialized;
    private static Path outDir;
    private static Stage stage = Stage.WAIT_BOOT;
    private static int bootTicks;
    private static int framesOnStage;
    private static boolean hooksRegistered;

    private MapIntroduceScreenshotSelfTest() {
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
        HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] Enabled; saving screenshots to {}", outDir);
        ClientTickEvents.END_CLIENT_TICK.register(MapIntroduceScreenshotSelfTest::onEndTick);
        registerRenderHooks();
    }

    private static void registerRenderHooks() {
        if (hooksRegistered) {
            return;
        }
        hooksRegistered = true;
        ScreenEvents.AFTER_INIT.register((client, scr, scaledW, scaledH) -> {
            HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] AFTER_INIT screen={}",
                    scr != null ? scr.getClass().getName() : "null");
            if (scr instanceof MapIntroduceScreen) {
                ScreenEvents.beforeRender(scr).register((renderedScr, g, mx, my, dt) -> {
                    if (stage != Stage.DONE) {
                        renderSimulatedLobbyAndHotbarWorld(g, renderedScr.width, renderedScr.height);
                    }
                });
                ScreenEvents.afterRender(scr).register((renderedScr, g, mx, my, dt) -> {
                    if (stage != Stage.DONE && renderedScr instanceof MapIntroduceScreen intro) {
                        onAfterIntroRender(intro);
                    }
                });
            }
        });
    }

    private static void renderSimulatedLobbyAndHotbarWorld(GuiGraphics g, int w, int h) {
        Font font = Minecraft.getInstance().font;
        g.fillGradient(0, 0, w, h, 0xFF283750, 0xFF151E2E);
        g.fill(0, Math.round(h * 0.56f), w, Math.round(h * 0.58f), 0x669C7B48);
        for (int wx = 36; wx < w - 36; wx += 96) {
            g.fillGradient(wx, Math.round(h * 0.16f), wx + 54, Math.round(h * 0.50f), 0x554E6E9E, 0x3320324E);
        }

        // Simulated station horizon & lobby chat lines behind modal to verify 0% blur & 35% pure-black dim
        g.drawString(font, "[候车大厅] 星夜快车即将发车，请查阅航线图鉴核对本局地图机制。", 8, h - 84, 0xCCFFFFFF, true);
        g.drawString(font, "[乘务广播] 按 M 参与地图投票 · 打开航线图鉴查看车厢设施说明。", 8, h - 72, 0xCCA8B8D0, true);

        // Top Lobby HUD (matches real LobbyPlayersRenderer fixed y=10..18 & y=25..33 across ALL resolutions including 480x270)
        g.drawCenteredString(font, "当前准备人数: 12 / 16", w / 2, 10, 0xFFFFFFFF);
        g.drawCenteredString(font, "您已报名参加下一班次列车对局", w / 2, 25, 0xFF47B384);

        // Bottom Stamina Gauge (124x4 at h-27) & 9-Slot Hotbar (182x22 at h-22)
        int hbW = 182;
        int hbH = 22;
        int hbX = (w - hbW) / 2;
        int hbY = h - hbH;
        int stW = 124;
        int stX = (w - stW) / 2;
        int stY = hbY - 5;
        g.fill(stX, stY, stX + stW, stY + 4, 0xCC0A1120);
        g.fill(stX + 1, stY + 1, stX + stW - 1, stY + 3, 0xFFD0A658);
        g.fillGradient(hbX, hbY, hbX + hbW, hbY + hbH, 0xEE131F35, 0xF40A1120);
        g.renderOutline(hbX, hbY, hbW, hbH, 0xFFD0A658);
        for (int s = 0; s < 9; s++) {
            int sx = hbX + 3 + s * 20;
            g.fill(sx, hbY + 3, sx + 16, hbY + 19, 0xAA060A14);
        }
    }

    private static void applyViewport(Minecraft mc, int guiScale) {
        try {
            Window win = mc.getWindow();
            if (win != null) {
                if (win.getWidth() != 1920 || win.getHeight() != 1080) {
                    GLFW.glfwSetWindowSize(win.getWindow(), 1920, 1080);
                }
            }
            if (mc.options.guiScale().get() != guiScale) {
                mc.options.guiScale().set(guiScale);
                mc.resizeDisplay();
            }
        } catch (Throwable ignored) {
        }
    }

    private static MapIntroduceScreen activeIntroScreen;
    private static int postBootWatchTicks;

    private static void onEndTick(Minecraft mc) {
        if (stage == Stage.DONE) {
            return;
        }
        if (stage != Stage.WAIT_BOOT) {
            mc.noRender = false;
            postBootWatchTicks++;
            if (activeIntroScreen != null && mc.screen != activeIntroScreen && mc.getOverlay() == null) {
                HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] Re-attaching MapIntroduceScreen over {}",
                        mc.screen != null ? mc.screen.getClass().getSimpleName() : "null");
                mc.setScreen(activeIntroScreen);
            }
            if (postBootWatchTicks % 40 == 0) {
                HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] Watch: stage={}, frames={}, screen={}, overlay={}, noRender={}, loadDone={}, fb={}x{}",
                        stage, framesOnStage,
                        mc.screen != null ? mc.screen.getClass().getSimpleName() : "null",
                        mc.getOverlay() != null ? mc.getOverlay().getClass().getSimpleName() : "null",
                        mc.noRender,
                        mc.isGameLoadFinished(),
                        mc.getMainRenderTarget().width,
                        mc.getMainRenderTarget().height);
            }
            return;
        }
        try {
            if (!mc.isGameLoadFinished() || mc.getOverlay() != null || mc.screen == null) {
                return;
            }
            if (bootTicks == 0) {
                applyViewport(mc, 3); // 1920x1080 @ GUI Scale 3 => 640x360
            }
            if (!mc.isGameLoadFinished() || mc.getOverlay() != null) {
                return;
            }
            bootTicks++;
            if (bootTicks < 25) {
                return;
            }
            applyViewport(mc, 3);

            // Stage 1: Unsynced loading state (empty cache, zero maps)
            ClientMapIntroCache.clear();
            MapVotePreviewCache.clearAll();
            MapIntroduceScreen intro = new MapIntroduceScreen(mc.screen);
            intro.setSuppressHoverForShowcase(true);
            activeIntroScreen = intro;
            stage = Stage.STAGE1_UNSYNCED_LOADING;
            framesOnStage = 0;
            mc.setScreen(intro);
            intro.resetToUnsyncedLoadingState();
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[MapIntroduceScreenshotSelfTest] Startup failure", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static void onAfterIntroRender(MapIntroduceScreen intro) {
        intro.setSuppressHoverForShowcase(true);
        framesOnStage++;
        if (framesOnStage < 16) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            Files.createDirectories(outDir);
            switch (stage) {
                case STAGE1_UNSYNCED_LOADING -> {
                    saveFramebuffer(mc, outDir.resolve("01_unsynced_loading_single_prompt.png"));

                    populateShowcaseMapData();
                    MapIntroSyncPayload payload = ClientMapIntroCache.getLatestPayload();
                    if (payload != null) {
                        intro.updateFromPacket(payload);
                    }
                    intro.selectTab(0);
                    intro.selectEntryById("starlight_express");
                    framesOnStage = 0;
                    stage = Stage.STAGE2_MAP_WITH_PREVIEW;
                }
                case STAGE2_MAP_WITH_PREVIEW -> {
                    saveFramebuffer(mc, outDir.resolve("02_map_route_with_hero_preview.png"));

                    intro.selectEntryById("abyss_research_station");
                    framesOnStage = 0;
                    stage = Stage.STAGE3_MAP_NO_PREVIEW;
                }
                case STAGE3_MAP_NO_PREVIEW -> {
                    saveFramebuffer(mc, outDir.resolve("03_map_route_without_preview_banner.png"));

                    intro.selectTab(1); // 场景方块
                    intro.selectEntryById("trimmed_lantern");
                    framesOnStage = 0;
                    stage = Stage.STAGE4_BLOCK_SPECIMEN;
                }
                case STAGE4_BLOCK_SPECIMEN -> {
                    saveFramebuffer(mc, outDir.resolve("04_block_specimen_pedestal.png"));

                    intro.selectTab(3); // 地图机制
                    intro.selectEntryById("status_bar");
                    framesOnStage = 0;
                    stage = Stage.STAGE5_MECHANICS_MANUAL;
                }
                case STAGE5_MECHANICS_MANUAL -> {
                    saveFramebuffer(mc, outDir.resolve("05_mechanics_field_manual.png"));

                    intro.selectTab(0);
                    intro.selectEntryById("starlight_express");
                    applyViewport(mc, 4); // 1920x1080 @ GUI Scale 4 => 480x270 Compact Mode
                    framesOnStage = 0;
                    stage = Stage.STAGE6_COMPACT_480X270;
                }
                case STAGE6_COMPACT_480X270 -> {
                    saveFramebuffer(mc, outDir.resolve("06_compact_480x270_zero_truncation.png"));
                    HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] All 6 verification states captured!");
                    ClientMapIntroCache.clear();
                    MapVotePreviewCache.clearAll();
                    stage = Stage.DONE;
                    mc.stop();
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[MapIntroduceScreenshotSelfTest] Capture error", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static void populateShowcaseMapData() throws Exception {
        String starlightJson = """
                {
                  "roomCount": 14,
                  "canSwim": false,
                  "canJump": true,
                  "minigameQuestEnabled": true,
                  "meetingEnabled": true,
                  "meetingVoteEnabled": true,
                  "bellMeetingEnabled": true,
                  "mapStatusBar": "WARMTH",
                  "snowEnabled": true,
                  "fogEnabled": true,
                  "fogEnd": 120,
                  "time": 18000,
                  "enableSceneTask": ["stove", "dust", "transport"],
                  "disabledTasks": ["swim_pool"],
                  "initialItems": ["minecraft:lantern;1", "minecraft:bread;2"],
                  "effect": ["minecraft:night_vision,1"]
                }
                """;
        String abyssJson = """
                {
                  "roomCount": 18,
                  "canSwim": true,
                  "enableOxygenDrowning": true,
                  "canJump": false,
                  "meetingEnabled": false,
                  "mapStatusBar": "POLLUTION",
                  "weather": "thunder",
                  "weatherCycle": true,
                  "fogEnabled": true,
                  "fogEnd": 64,
                  "time": 12000,
                  "enableSceneTask": ["statue"],
                  "initialItems": ["minecraft:potion;1"]
                }
                """;
        String manorJson = """
                {
                  "roomCount": 10,
                  "canSwim": false,
                  "canJump": false,
                  "fogEnabled": false,
                  "time": 6000
                }
                """;

        MapIntroSyncPayload payload = new MapIntroSyncPayload(
                List.of(
                        new MapIntroSyncPayload.MapJson("starlight_express", starlightJson),
                        new MapIntroSyncPayload.MapJson("abyss_research_station", abyssJson),
                        new MapIntroSyncPayload.MapJson("clockwork_manor", manorJson)
                ),
                List.of(
                        new MapIntroSyncPayload.VoteMap("starlight_express", "星夜卧铺特快", 6, 16, true, List.of("classic", "blackout")),
                        new MapIntroSyncPayload.VoteMap("abyss_research_station", "深渊潮涌观测站", 8, 20, true, List.of("classic")),
                        new MapIntroSyncPayload.VoteMap("clockwork_manor", "发条迷雾公馆", 4, 12, false, List.of())
                ),
                List.of("clockwork_manor"),
                List.of("starlight_express", "abyss_research_station"),
                List.of("abyss_research_station"),
                List.of(),
                List.of("clockwork_manor"),
                List.of()
        );
        ClientMapIntroCache.update(payload);

        byte[] landscapePng = synthesizeStarlightTrainPreviewPng(420, 180);
        ClientMapIntroCache.putProfile("starlight_express", new MapVoteProfilePayload.MapProfile(
                "穿越极光雪原的午夜豪华卧铺专列。车厢贯通餐车、观景穹顶与行李机房，暴风雪期间室外保暖值迅速流失，需善用壁炉与摇铃会议排查潜伏杀手。",
                List.of("极夜雪原", "摇铃会议", "保暖机制", "经典主线"),
                6, 16, landscapePng
        ));
        ClientMapIntroCache.putProfile("abyss_research_station", new MapVoteProfilePayload.MapProfile(
                "沉入海沟裂隙的高压深潜科考站。外围水体开放涉水但伴随缺氧溺水与污染积累，潮涌核心一旦遭破坏将陷入深海黑暗。",
                List.of("深海高压", "潮涌核心", "缺氧风险"),
                8, 20, new byte[0]
        ));
    }

    private static byte[] synthesizeStarlightTrainPreviewPng(int w, int h) throws Exception {
        try (NativeImage img = new NativeImage(w, h, false)) {
            for (int y = 0; y < h; y++) {
                float ny = y / (float) h;
                for (int x = 0; x < w; x++) {
                    float nx = x / (float) w;
                    float aurora = (float) Math.exp(-Math.abs(ny - (0.24f + 0.08f * Mth.sin(nx * 5.2f))) * 11.0f)
                            * (0.55f + 0.45f * Mth.sin(nx * 9.0f + 1.1f));
                    int r = Math.round(14 + 22 * ny + 28 * aurora);
                    int g = Math.round(24 + 38 * ny + 118 * aurora);
                    int b = Math.round(48 + 64 * ny + 110 * aurora);

                    float mountainH = 0.54f - 0.15f * Mth.sin(nx * 4.4f + 0.5f) - 0.06f * Mth.cos(nx * 13.0f);
                    if (ny > mountainH) {
                        float snowFactor = Mth.clamp(1.0f - (ny - mountainH) * 5.5f, 0.0f, 1.0f);
                        r = Math.round(22 + 95 * snowFactor);
                        g = Math.round(34 + 115 * snowFactor);
                        b = Math.round(58 + 145 * snowFactor);
                    }

                    if (ny >= 0.58f && ny <= 0.77f && nx >= 0.08f && nx <= 0.94f) {
                        r = 22;
                        g = 32;
                        b = 56;
                        if (Math.abs(ny - 0.595f) < 0.01f || Math.abs(ny - 0.745f) < 0.01f) {
                            r = 212;
                            g = 168;
                            b = 88;
                        }
                        float winPhase = (nx - 0.11f) * 18.0f;
                        int winIdx = (int) Math.floor(winPhase);
                        float wf = winPhase - winIdx;
                        if (ny >= 0.63f && ny <= 0.70f && wf >= 0.18f && wf <= 0.76f && winIdx >= 0 && winIdx < 14) {
                            r = 248;
                            g = 214;
                            b = 136;
                        }
                    }

                    if (ny > 0.77f) {
                        float ground = (ny - 0.77f) / 0.23f;
                        r = Math.round(18 + 26 * (1.0f - ground));
                        g = Math.round(28 + 38 * (1.0f - ground));
                        b = Math.round(48 + 64 * (1.0f - ground));
                    }

                    r = Mth.clamp(r, 0, 255);
                    g = Mth.clamp(g, 0, 255);
                    b = Mth.clamp(b, 0, 255);
                    int abgr = (0xFF << 24) | (b << 16) | (g << 8) | r;
                    img.setPixelRGBA(x, y, abgr);
                }
            }
            return img.asByteArray();
        }
    }

    private static void saveFramebuffer(Minecraft mc, Path target) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
        }
        HabiTrainCore.LOGGER.info("[MapIntroduceScreenshotSelfTest] Captured {} ({}x{} GUI)",
                target, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }
}
