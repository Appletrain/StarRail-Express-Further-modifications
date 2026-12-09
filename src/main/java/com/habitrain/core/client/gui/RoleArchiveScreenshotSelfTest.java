package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.mojang.blaze3d.platform.Window;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import org.agmas.harpymodloader.SREDisableManager;
import org.agmas.noellesroles.Noellesroles;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.init.RoleInitialItems;
import org.agmas.noellesroles.init.RoleShopHandler;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Automated live-client screenshot verification harness for {@link AppleRoleArchiveScreen}.
 * Completely inert unless {@code -Dhabitrain.archiveScreenshotDir=<dir>} or
 * {@code HABITRAIN_ARCHIVE_SCREENSHOT_DIR=<dir>} is explicitly provided.
 */
@Environment(EnvType.CLIENT)
public final class RoleArchiveScreenshotSelfTest {

    private static final String PROP = "habitrain.archiveScreenshotDir";
    private static final String ENV = "HABITRAIN_ARCHIVE_SCREENSHOT_DIR";

    private enum Stage {
        WAIT_BOOT,
        RENDER_MAIN_DOSSIER,
        RENDER_MIXED_BURGUNDY_DOSSIER,
        RENDER_THREE_COLUMN_DRAWER,
        RENDER_SHOP_TAB,
        RENDER_SUSPENDED_STAMP,
        DONE
    }

    private static boolean initialized;
    private static Path outDir;
    private static Stage stage = Stage.WAIT_BOOT;
    private static int bootReadyTicks;
    private static int framesOnStage;
    private static boolean screenHooked;
    private static SRERole chosenRole;
    private static SRERole mixedBoundaryRole;
    private static boolean restoredDisableState;
    private static boolean originalDisabled;

    private RoleArchiveScreenshotSelfTest() {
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
        HabiTrainCore.LOGGER.info("[RoleArchiveScreenshotSelfTest] Enabled; screenshots will be saved to {}", outDir);
        ClientTickEvents.END_CLIENT_TICK.register(RoleArchiveScreenshotSelfTest::onEndTick);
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
            if (win != null) {
                GLFW.glfwSetCursorPos(win.getWindow(), 1910.0, 1070.0);
            }
            if (mc.options.guiScale().get() != 3) {
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onEndTick(Minecraft mc) {
        if (stage == Stage.DONE) return;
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
                if (bootReadyTicks < 28) {
                    return;
                }
                ensureFullHdDesktopViewport(mc);
                if (!RoleShopHandler.haveRegistered) {
                    RoleShopHandler.shopRegister();
                }
                if (RoleInitialItems.INITIAL_ITEMS_MAP.isEmpty()) {
                    RoleInitialItems.initializeInitialItems();
                }
                chosenRole = pickRichShowcaseRole();
                mixedBoundaryRole = pickMixedBoundaryRole();
                AppleRoleArchiveScreen archive = new AppleRoleArchiveScreen(
                        new RoleIntroScreenRegistry.Request(mc.screen, null, chosenRole, null, false));
                mc.setScreen(archive);
                if (mc.getWindow() != null) {
                    GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 1910.0, 1070.0);
                }
                hookScreenCapture(archive);
                framesOnStage = 0;
                stage = Stage.RENDER_MAIN_DOSSIER;
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[RoleArchiveScreenshotSelfTest] Tick failure", t);
            stage = Stage.DONE;
            mc.stop();
        }
    }

    private static void hookScreenCapture(Screen screen) {
        if (screenHooked) return;
        screenHooked = true;
        ScreenEvents.afterRender(screen).register((scr, graphics, mouseX, mouseY, tickDelta) -> {
            if (stage == Stage.DONE || !(scr instanceof AppleRoleArchiveScreen archive)) return;
            framesOnStage++;
            if (framesOnStage < 42) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            try {
                Files.createDirectories(outDir);
                if (stage == Stage.RENDER_MAIN_DOSSIER) {
                    saveFramebuffer(mc, outDir.resolve("archive_main_dossier.png"));
                    if (mixedBoundaryRole != null) {
                        archive.selectAndScrollForShowcase(mixedBoundaryRole, 0.0f);
                    }
                    framesOnStage = 0;
                    stage = Stage.RENDER_MIXED_BURGUNDY_DOSSIER;
                } else if (stage == Stage.RENDER_MIXED_BURGUNDY_DOSSIER) {
                    saveFramebuffer(mc, outDir.resolve("archive_mixed_tickets_dossier.png"));
                    if (chosenRole != null) {
                        archive.selectAndScrollForShowcase(chosenRole, 0.0f);
                    }
                    archive.setFilterDrawerExpandedForShowcase(true);
                    framesOnStage = 0;
                    stage = Stage.RENDER_THREE_COLUMN_DRAWER;
                } else if (stage == Stage.RENDER_THREE_COLUMN_DRAWER) {
                    saveFramebuffer(mc, outDir.resolve("archive_three_column_drawer.png"));
                    archive.setFilterDrawerExpandedForShowcase(false);
                    int shopClicks = findShopSteps(chosenRole);
                    for (int i = 0; i < shopClicks; i++) {
                        archive.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0);
                    }
                    framesOnStage = 0;
                    stage = Stage.RENDER_SHOP_TAB;
                } else if (stage == Stage.RENDER_SHOP_TAB) {
                    saveFramebuffer(mc, outDir.resolve("archive_shop_tickets.png"));
                    if (chosenRole != null && SREDisableManager.config != null && SREDisableManager.config.disabled != null) {
                        String idStr = chosenRole.identifier().toString();
                        originalDisabled = SREDisableManager.config.disabled.contains(idStr);
                        SREDisableManager.config.disabled.add(idStr);
                        restoredDisableState = true;
                    }
                    archive.keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0);
                    archive.keyPressed(GLFW.GLFW_KEY_UP, 0, 0);
                    framesOnStage = 0;
                    stage = Stage.RENDER_SUSPENDED_STAMP;
                } else if (stage == Stage.RENDER_SUSPENDED_STAMP) {
                    saveFramebuffer(mc, outDir.resolve("archive_suspended_stamp.png"));
                    if (restoredDisableState && chosenRole != null && !originalDisabled
                            && SREDisableManager.config != null && SREDisableManager.config.disabled != null) {
                        SREDisableManager.config.disabled.remove(chosenRole.identifier().toString());
                    }
                    stage = Stage.DONE;
                    HabiTrainCore.LOGGER.info("[RoleArchiveScreenshotSelfTest] Captured all 5 Full-HD in-game screenshots cleanly.");
                    mc.stop();
                }
            } catch (Throwable t) {
                HabiTrainCore.LOGGER.error("[RoleArchiveScreenshotSelfTest] Render capture failure", t);
                stage = Stage.DONE;
                mc.stop();
            }
        });
    }

    private static void saveFramebuffer(Minecraft mc, Path target) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
        }
        HabiTrainCore.LOGGER.info("[RoleArchiveScreenshotSelfTest] Wrote {}", target);
    }

    private static SRERole pickRichShowcaseRole() {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return null;
        for (SRERole r : roles) {
            if (r != null && r.identifier() != null && "attendant".equals(r.identifier().getPath())
                    && !SREDisableManager.isRoleDisabled(r)) {
                return r;
            }
        }
        for (SRERole r : roles) {
            if (r == null || SREDisableManager.isRoleDisabled(r)) continue;
            List<?> init = RoleInitialItems.getInitialItemsForRole(r);
            List<?> shop = LimitedInventoryScreen.getRoleShopEntries(r);
            if (init != null && !init.isEmpty() && shop != null && shop.size() >= 2) {
                return r;
            }
        }
        for (SRERole r : roles) {
            if (r == null || SREDisableManager.isRoleDisabled(r)) continue;
            List<?> shop = LimitedInventoryScreen.getRoleShopEntries(r);
            if (shop != null && shop.size() >= 3) {
                return r;
            }
        }
        return roles.getFirst();
    }

    private static SRERole pickMixedBoundaryRole() {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return null;
        for (int i = 0; i < roles.size(); i++) {
            SRERole r = roles.get(i);
            if (r == null || !RoleArchiveCatalog.isPullmanBurgundyTicket(r)) continue;
            for (int j = Math.max(0, i - 2); j < Math.min(roles.size(), i + 6); j++) {
                SRERole cand = roles.get(j);
                if (cand == null || SREDisableManager.isRoleDisabled(cand)) continue;
                List<?> shop = LimitedInventoryScreen.getRoleShopEntries(cand);
                List<?> init = RoleInitialItems.getInitialItemsForRole(cand);
                int total = (shop == null ? 0 : shop.size()) + (init == null ? 0 : init.size());
                if (total >= 3) {
                    return cand;
                }
            }
            return r;
        }
        return roles.getFirst();
    }

    private static int findShopSteps(SRERole role) {
        if (role == null) return 1;
        List<RoleArchiveTabs.Tab> tabs = RoleArchiveTabs.buildFor(role, o -> {});
        for (int i = 0; i < tabs.size(); i++) {
            String key = tabs.get(i).title().getString();
            if (key.contains("商店") || key.toLowerCase().contains("shop")) {
                return i;
            }
        }
        return Math.min(1, Math.max(0, tabs.size() - 1));
    }
}
