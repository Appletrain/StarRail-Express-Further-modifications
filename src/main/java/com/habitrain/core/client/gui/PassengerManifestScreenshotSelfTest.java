package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.api.role.v2.RoleFactionDisplay;
import com.habitrain.core.client.gui.ApplePassengerManifestView.CardSubLayout;
import com.habitrain.core.client.gui.ApplePassengerManifestView.ManifestGeometry;
import com.habitrain.core.client.gui.ApplePassengerManifestView.PassengerEntry;
import com.habitrain.core.client.gui.ApplePassengerManifestView.ShowcaseOverride;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.TargetAccess;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Tier;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import com.mojang.blaze3d.platform.Window;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import org.agmas.harpymodloader.SREDisableManager;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.HMLModifiers;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.Noellesroles;
import org.agmas.noellesroles.init.RoleInitialItems;
import org.agmas.noellesroles.init.RoleShopHandler;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Automated real-client Full-HD ({@code 1920x1080}, {@code guiScale = 3}, {@code zh_cn}) visual &amp; functional
 * verification harness for {@link ApplePassengerManifestView}, {@link PassengerManifestController},
 * {@link ApplePassengerManifestScreen}, and cross-screen direct {@code Detail Focus} jumps into
 * {@link AppleRoleArchiveScreen}.
 *
 * <p>Completely inert unless {@code -Dhabitrain.manifestScreenshotDir=<dir>} or
 * {@code HABITRAIN_MANIFEST_SCREENSHOT_DIR=<dir>} is explicitly provided.</p>
 */
@Environment(EnvType.CLIENT)
public final class PassengerManifestScreenshotSelfTest {

    private static final String PROP = "habitrain.manifestScreenshotDir";
    private static final String ENV = "HABITRAIN_MANIFEST_SCREENSHOT_DIR";

    private enum Stage {
        WAIT_BOOT,
        STAGE1_HUD_PEEK,
        STAGE2_INTERACTIVE_POPOVER,
        STAGE3_SCOPED_CLASSIFIED_ANTI_LEAK,
        STAGE4_FORTY_PLAYERS_3COL_GRID,
        STAGE5_JUMP_ROLE_ARCHIVE_DETAIL,
        STAGE6_RETURN_PRESERVED_HIGHLIGHT,
        DONE
    }

    private static boolean initialized;
    private static Path outDir;
    private static Stage stage = Stage.WAIT_BOOT;
    private static int bootReadyTicks;
    private static int framesOnStage;
    private static UUID selfUuid;

    private PassengerManifestScreenshotSelfTest() {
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
        HabiTrainCore.LOGGER.info("[PassengerManifestScreenshotSelfTest] Enabled; output dir = {}", outDir);
        ScreenEvents.AFTER_INIT.register((client, scr, scaledWidth, scaledHeight) -> {
            if (stage != Stage.DONE) {
                ScreenEvents.afterRender(scr).register(PassengerManifestScreenshotSelfTest::onAfterScreenRender);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(PassengerManifestScreenshotSelfTest::onEndTick);
    }

    private static void ensureFullHdDesktopViewport(Minecraft mc) {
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
            if (win != null && (win.getWidth() < 1600 || win.getHeight() < 900)) {
                GLFW.glfwSetWindowSize(win.getWindow(), 1920, 1080);
            }
            if (mc.options.guiScale().get() != 3) {
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onEndTick(Minecraft mc) {
        if (stage == Stage.DONE) {
            return;
        }
        try {
            if (stage == Stage.WAIT_BOOT) {
                if (mc.getOverlay() != null || mc.screen == null) {
                    return;
                }
                if (bootReadyTicks == 0) {
                    ensureFullHdDesktopViewport(mc);
                }
                if (mc.getOverlay() != null) {
                    return;
                }
                bootReadyTicks++;
                if (bootReadyTicks < 30) {
                    return;
                }
                ensureFullHdDesktopViewport(mc);
                if (!RoleShopHandler.haveRegistered) {
                    RoleShopHandler.shopRegister();
                }
                if (RoleInitialItems.INITIAL_ITEMS_MAP.isEmpty()) {
                    RoleInitialItems.initializeInitialItems();
                }

                selfUuid = UUID.nameUUIDFromBytes("habitrain_self_mike".getBytes(StandardCharsets.UTF_8));
                ApplePassengerManifestView shared = PassengerManifestController.sharedView();
                ShowcaseOverride stage1Data = buildSixteenPlayerShowcase(true);
                shared.setShowcaseOverride(stage1Data);
                shared.ensureOpened(true);
                shared.refreshData(mc, stage1Data.viewerContext());

                framesOnStage = 0;
                stage = Stage.STAGE1_HUD_PEEK;
                mc.setScreen(new HudPeekPreviewHostScreen(shared));
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[PassengerManifestScreenshotSelfTest] Tick failure", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    /** 承载第一阶段纯 HUD 速览渲染（{@code interactiveMode = false}）的深色列车车厢背景预览宿主。 */
    private static final class HudPeekPreviewHostScreen extends Screen {
        private final ApplePassengerManifestView shared;

        private HudPeekPreviewHostScreen(ApplePassengerManifestView shared) {
            super(Component.literal("HUD Peek Preview Host"));
            this.shared = shared;
        }

        @Override
        public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            GuiGeo bg = GuiGeo.begin(g);
            bg.quad(0, 0, 0xFF1E2636, 0, this.height, 0xFF101520,
                    this.width, this.height, 0xFF171E2C, this.width, 0, 0xFF283246);
            bg.rect(0, this.height * 0.48f, this.width, this.height * 0.50f, 0x558B6D3B);
            bg.softGlow(this.width * 0.32f, this.height * 0.28f, 120.0f, 70.0f, 0xFFFFD699, 36);
            bg.softGlow(this.width * 0.74f, this.height * 0.30f, 110.0f, 65.0f, 0xFFFFD699, 30);
            bg.end();

            Minecraft mc = Minecraft.getInstance();
            ViewerContext viewer = PassengerManifestController.captureViewerContext(mc);
            shared.refreshData(mc, viewer);
            shared.render(g, mc, this.width, this.height, -10000, -10000, false, null);
        }
    }

    private static void onAfterScreenRender(Screen scr, GuiGraphics graphics, int mouseX, int mouseY, float tickDelta) {
        if (stage == Stage.WAIT_BOOT || stage == Stage.DONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != scr) {
            return;
        }
        framesOnStage++;
        if (framesOnStage < 32) {
            return;
        }
        try {
            Files.createDirectories(outDir);
            ApplePassengerManifestView shared = PassengerManifestController.sharedView();

            if (stage == Stage.STAGE1_HUD_PEEK && scr instanceof HudPeekPreviewHostScreen) {
                saveFramebuffer(mc, outDir.resolve("manifest_stage1_hud_peek.png"));

                // 模拟玩家正按住物理 Tab 键期间点击左/右键无缝原位升级至 ApplePassengerManifestScreen
                PassengerManifestController.setSimulatedTabHeldForTest(true);
                shared.triggerUnlockPulse();
                ApplePassengerManifestScreen manifestScreen = new ApplePassengerManifestScreen(shared, true);
                mc.setScreen(manifestScreen);

                // 验证按住进入时的 Tab 连发不会误关界面，松开物理 Tab 后复位锁存且依然不关闭界面
                if (!manifestScreen.isTabHeldOnEnter()) {
                    throw new IllegalStateException("Expected tabHeldOnEnter == true while Tab is physically held");
                }
                manifestScreen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
                if (mc.screen != manifestScreen || shared.isClosing()) {
                    throw new IllegalStateException("tabHeldOnEnter latch failed: screen closed on held Tab repeat!");
                }
                PassengerManifestController.setSimulatedTabHeldForTest(false);
                manifestScreen.keyReleased(GLFW.GLFW_KEY_TAB, 0, 0);
                if (manifestScreen.isTabHeldOnEnter() || mc.screen != manifestScreen || shared.isClosing()) {
                    throw new IllegalStateException("Releasing initial Tab must reset latch without closing screen!");
                }

                // 展开拥有 4 枚词条玩家的 +2 词条折叠浮层，并将鼠标悬停在右上侧主职业票签上展示摘要卡片
                for (PassengerEntry pe : shared.filteredEntries()) {
                    if (pe.visibleModifiers().size() >= 3) {
                        shared.togglePinnedOverflow(pe.uuid());
                        break;
                    }
                }
                positionCursorOverRoleChip(mc, shared, 1);

                framesOnStage = 0;
                stage = Stage.STAGE2_INTERACTIVE_POPOVER;
            } else if (stage == Stage.STAGE2_INTERACTIVE_POPOVER && scr instanceof ApplePassengerManifestScreen ms) {
                saveFramebuffer(mc, outDir.resolve("manifest_stage2_interactive_popover.png"));

                // Stage 3：切换为死亡惩罚期的 SCOPED_VISIBLE / CLASSIFIED 防泄密盲封态
                shared.clearPinnedOverflow();
                ShowcaseOverride scopedData = buildSixteenPlayerShowcase(false);
                shared.setShowcaseOverride(scopedData);
                shared.refreshData(mc, scopedData.viewerContext());
                setCursorGuiPos(mc, ms.width - 12, ms.height - 12);

                framesOnStage = 0;
                stage = Stage.STAGE3_SCOPED_CLASSIFIED_ANTI_LEAK;
            } else if (stage == Stage.STAGE3_SCOPED_CLASSIFIED_ANTI_LEAK && scr instanceof ApplePassengerManifestScreen ms) {
                saveFramebuffer(mc, outDir.resolve("manifest_scoped_classified_anti_leak.png"));

                // Stage 4：切换为 40 人满服对局，验证 3 列响应式紧凑网格与黄铜滚动条
                ShowcaseOverride fortyData = buildFortyPlayerShowcase();
                shared.setShowcaseOverride(fortyData);
                shared.refreshData(mc, fortyData.viewerContext());
                shared.scrollByWheel(-2.0);
                setCursorGuiPos(mc, ms.width - 12, ms.height - 12);

                framesOnStage = 0;
                stage = Stage.STAGE4_FORTY_PLAYERS_3COL_GRID;
            } else if (stage == Stage.STAGE4_FORTY_PLAYERS_3COL_GRID && scr instanceof ApplePassengerManifestScreen ms) {
                saveFramebuffer(mc, outDir.resolve("manifest_40_players_3col_grid.png"));

                // Stage 5：恢复 16 人明牌舱单并真实左键点击第 2 张乘员卡的主职业票签，验证一键直达 AppleRoleArchiveScreen 右栏详情！
                ShowcaseOverride fullData = buildSixteenPlayerShowcase(true);
                shared.setShowcaseOverride(fullData);
                shared.refreshData(mc, fullData.viewerContext());
                ManifestGeometry geo = ApplePassengerManifestView.solveGeometry(
                        ms.width, ms.height, shared.filteredEntries().size());
                PassengerEntry target = shared.filteredEntries().get(1);
                int cardX = geo.cardX(1);
                int cardY = geo.gridY() + geo.cardLocalY(1);
                CardSubLayout sub = ApplePassengerManifestView.solveCardSubLayout(
                        cardX, cardY, geo.cardW(), geo.cardH(),
                        !target.visibleModifiers().isEmpty(), target.canPossess());
                double clickX = sub.roleChipX() + sub.roleChipW() * 0.5;
                double clickY = sub.roleChipY() + sub.roleChipH() * 0.5;
                setCursorGuiPos(mc, ms.width - 14, ms.height - 14);
                ms.mouseClicked(clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_LEFT);

                if (!(mc.screen instanceof AppleRoleArchiveScreen archive)) {
                    throw new IllegalStateException("Clicking primary role chip did not open AppleRoleArchiveScreen!");
                }
                if (!archive.isInDetailStageForTest()) {
                    throw new IllegalStateException("AppleRoleArchiveScreen did not start directly in Detail Focus stage!");
                }
                framesOnStage = 0;
                stage = Stage.STAGE5_JUMP_ROLE_ARCHIVE_DETAIL;
            } else if (stage == Stage.STAGE5_JUMP_ROLE_ARCHIVE_DETAIL && scr instanceof AppleRoleArchiveScreen archive) {
                saveFramebuffer(mc, outDir.resolve("manifest_jump_role_archive_detail.png"));

                // Stage 6：在档案界面按 ESC 返回乘员舱单，验证滚动位置与刚才点击的乘员高亮框完整保留
                archive.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                framesOnStage = 0;
                stage = Stage.STAGE6_RETURN_PRESERVED_HIGHLIGHT;
            } else if (stage == Stage.STAGE6_RETURN_PRESERVED_HIGHLIGHT && scr instanceof ApplePassengerManifestScreen) {
                saveFramebuffer(mc, outDir.resolve("manifest_return_preserved_highlight.png"));
                stage = Stage.DONE;
                HabiTrainCore.LOGGER.info(
                        "[PassengerManifestScreenshotSelfTest] All 6 Full-HD screenshots captured & verified.");
                mc.stop();
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[PassengerManifestScreenshotSelfTest] Capture failure at " + stage, t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static void positionCursorOverRoleChip(Minecraft mc, ApplePassengerManifestView view, int index) {
        ManifestGeometry geo = view.geometry();
        if (geo == null || index >= view.filteredEntries().size()) {
            return;
        }
        PassengerEntry entry = view.filteredEntries().get(index);
        int cardX = geo.cardX(index);
        int cardY = Math.round(geo.gridY() + geo.cardLocalY(index) - view.scroll());
        CardSubLayout sub = ApplePassengerManifestView.solveCardSubLayout(
                cardX, cardY, geo.cardW(), geo.cardH(),
                !entry.visibleModifiers().isEmpty(), entry.canPossess());
        setCursorGuiPos(mc, sub.roleChipX() + sub.roleChipW() * 0.52, sub.roleChipY() + sub.roleChipH() * 0.55);
    }

    private static void setCursorGuiPos(Minecraft mc, double guiX, double guiY) {
        Window win = mc.getWindow();
        if (win == null) {
            return;
        }
        double scale = win.getGuiScale();
        GLFW.glfwSetCursorPos(win.getWindow(), guiX * scale, guiY * scale);
    }

    private static void saveFramebuffer(Minecraft mc, Path target) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
        }
        HabiTrainCore.LOGGER.info("[PassengerManifestScreenshotSelfTest] Wrote {}", target);
    }

    private static ShowcaseOverride buildSixteenPlayerShowcase(boolean fullVisible) {
        List<SRERole> roles = pickDiverseRoles(16);
        List<SREModifier> mods = pickDiverseModifiers(6);

        ViewerContext viewer = new ViewerContext(
                selfUuid,
                false,
                true,
                0,
                true,
                true,
                true,
                true,
                false,
                false,
                false,
                true,
                !fullVisible,
                false,
                false,
                false,
                false,
                false,
                false,
                false
        );
        Tier globalTier = PassengerRoleVisibilityPolicy.evaluateGlobalTier(viewer);

        String[] names = {
                "Mike", "AppleTrain", "StarSleeper", "LinXia",
                "NightWatch", "VelvetRaven", "Clockwork", "SuMu",
                "Pullman_09", "BrassLamp", "SilverStub", "MistyRail",
                "CrimsonWax", "TeaLounge", "FrostTrack", "EchoBell"
        };

        List<PassengerEntry> entries = new ArrayList<>(16);
        for (int i = 0; i < 16; i++) {
            UUID id = i == 0
                    ? selfUuid
                    : UUID.nameUUIDFromBytes(("habitrain_p16_" + i).getBytes(StandardCharsets.UTF_8));
            boolean isSelf = (i == 0);
            boolean resting = (i == 13);
            boolean alive = !isSelf && !resting && (i != 4 && i != 9 && i != 14);
            boolean possessed = fullVisible && (i == 2);
            int ping = 22 + (i * 19) % 135;

            SRERole realRole = roles.get(i % roles.size());
            boolean targetKiller = realRole.isKillerTeam();
            TargetAccess access = PassengerRoleVisibilityPolicy.evaluateTargetAccess(viewer, globalTier, id, targetKiller);

            List<SREModifier> assignedMods = new ArrayList<>();
            if (!mods.isEmpty()) {
                if (i == 0) {
                    assignedMods.add(mods.get(0));
                } else if (i == 1) {
                    assignedMods.add(mods.get(0));
                    assignedMods.add(mods.get(1 % mods.size()));
                } else if (i == 2) {
                    for (int m = 0; m < Math.min(4, mods.size()); m++) {
                        assignedMods.add(mods.get(m));
                    }
                } else if (i == 5 || i == 8) {
                    assignedMods.add(mods.get((i + 1) % mods.size()));
                } else if (i == 11) {
                    for (int m = 0; m < Math.min(3, mods.size()); m++) {
                        assignedMods.add(mods.get((m + 2) % mods.size()));
                    }
                }
            }

            SRERole exposedRole = access.primaryRoleVisible() ? realRole : null;
            int roleType = exposedRole != null ? PlayerRoleWeightManager.getRoleType(exposedRole) : 0;
            RoleFactionDisplay faction = exposedRole != null ? RoleFactionDisplay.classify(exposedRole) : null;
            List<SREModifier> exposedMods = (access.allModifiersVisible() || access.displayableModifiersVisible())
                    ? List.copyOf(assignedMods)
                    : List.of();
            boolean canPossess = PassengerRoleVisibilityPolicy.canPossessTarget(viewer, id, alive);

            entries.add(new PassengerEntry(
                    id,
                    names[i],
                    DefaultPlayerSkin.get(id),
                    ping,
                    isSelf,
                    alive,
                    resting,
                    possessed,
                    canPossess,
                    access,
                    exposedRole,
                    roleType,
                    faction,
                    exposedMods,
                    null
            ));
        }

        return new ShowcaseOverride(
                viewer,
                globalTier,
                "08:22",
                false,
                "谋杀模式 \u00B7 星夜卧铺特快",
                entries
        );
    }

    private static ShowcaseOverride buildFortyPlayerShowcase() {
        List<SRERole> roles = pickDiverseRoles(24);
        List<SREModifier> mods = pickDiverseModifiers(5);
        ViewerContext viewer = new ViewerContext(
                selfUuid, false, true, 0, true, true,
                true, true, false, false, false, true,
                false, false, false, false, false, false,
                false, false
        );
        List<PassengerEntry> entries = new ArrayList<>(40);
        for (int i = 0; i < 40; i++) {
            UUID id = i == 0
                    ? selfUuid
                    : UUID.nameUUIDFromBytes(("habitrain_p40_" + i).getBytes(StandardCharsets.UTF_8));
            boolean isSelf = (i == 0);
            boolean alive = !isSelf && (i % 4 != 3);
            boolean resting = !alive && (i == 15);
            SRERole role = roles.get(i % roles.size());
            int roleType = PlayerRoleWeightManager.getRoleType(role);
            RoleFactionDisplay faction = RoleFactionDisplay.classify(role);

            List<SREModifier> pMods = new ArrayList<>();
            if (!mods.isEmpty() && i % 3 == 0) {
                int count = 1 + (i % 3);
                for (int k = 0; k < count; k++) {
                    pMods.add(mods.get((i + k) % mods.size()));
                }
            }
            entries.add(new PassengerEntry(
                    id,
                    i == 0 ? "Mike" : String.format("Guest_%02d", i),
                    DefaultPlayerSkin.get(id),
                    18 + (i * 11) % 160,
                    isSelf,
                    alive,
                    resting,
                    i == 1,
                    PassengerRoleVisibilityPolicy.canPossessTarget(viewer, id, alive),
                    TargetAccess.FULL,
                    role,
                    roleType,
                    faction,
                    List.copyOf(pMods),
                    null
            ));
        }
        return new ShowcaseOverride(
                viewer,
                Tier.FULL_MANIFEST_VISIBLE,
                "05:47",
                false,
                "大型专列 \u00B7 东方午夜号",
                entries
        );
    }

    private static List<SRERole> pickDiverseRoles(int desired) {
        List<SRERole> all = Noellesroles.getAllRolesSorted(true);
        List<SRERole> out = new ArrayList<>();
        if (all == null || all.isEmpty()) {
            return out;
        }
        String[] preferredPaths = {
                "mike", "attendant", "sheriff", "flower_girl", "sin_pride", "mime_killer",
                "doll_tailor", "drone_operator", "sin_greed", "swift_wind", "crime_scapegoat",
                "sin_lust", "coroner", "bartender", "sin_wrath", "snake_fruit"
        };
        for (String pref : preferredPaths) {
            for (SRERole r : all) {
                if (r != null && r.identifier() != null && pref.equals(r.identifier().getPath())
                        && !SREDisableManager.isRoleDisabled(r) && !out.contains(r)) {
                    out.add(r);
                    break;
                }
            }
        }
        for (SRERole r : all) {
            if (out.size() >= desired) {
                break;
            }
            if (r != null && !SREDisableManager.isRoleDisabled(r) && !out.contains(r)) {
                out.add(r);
            }
        }
        return out;
    }

    private static List<SREModifier> pickDiverseModifiers(int desired) {
        List<SREModifier> out = new ArrayList<>();
        for (SREModifier mod : HMLModifiers.MODIFIERS) {
            if (mod != null && !SREDisableManager.isModifierDisabled(mod) && !out.contains(mod)) {
                out.add(mod);
                if (out.size() >= desired) {
                    break;
                }
            }
        }
        return out;
    }
}
