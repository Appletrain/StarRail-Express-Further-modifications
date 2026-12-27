package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.mojang.blaze3d.platform.Window;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.item.Items;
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
    private static final boolean LIGHT_AUDIT = Boolean.getBoolean("habitrain.lightMotionAudit");

    private enum Stage {
        WAIT_BOOT,
        BEFORE_F6,
        AFTER_F6,
        COMPACT_LEFT_FILTER,
        COMPACT_DETAIL_HEADER_AND_CARDS,
        COMPACT_DETAIL_CARDS_AND_COUPONS,
        COMPACT_COMPASS_BACK_BTN,
        COMPACT_SUSPENDED_LONG_FACTION,
        COMPACT_INITIAL_AND_RELATED,
        COMPACT_STAGE1_UNFOLD_PULL,
        COMPACT_F6_LIGHTWEIGHT,
        COMPACT_LAMP_OFF_FLUORESCENT,
        DESKTOP_FULL_OVERVIEW,
        DESKTOP_LAMP_OFF_FLUORESCENT,
        DESKTOP_LAMP_OFF_KILLER_SHIFTED_MOON,
        DESKTOP_LAMP_OFF_FILTER_STAGE,
        DESKTOP_NUTRITIONIST_COMPARISON,
        DESKTOP_CLAMP_OPEN_PEAK,
        DONE
    }

    private static boolean initialized;
    private static Path outDir;
    private static Stage stage = Stage.WAIT_BOOT;
    private static int bootReadyTicks;
    private static int framesOnStage;
    private static boolean afterInitRegistered;

    private static SRERole richRole;
    private static SRERole longFactionShopRole;
    private static SRERole relatedWithInitialRole;
    private static SRERole nutritionistRole;
    private static SRERole killerRole;
    private static boolean restoredDisableState;
    private static boolean originalDisabled;
    private static boolean originalLightweightArchive;
    private static boolean originalLightweightInventory;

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
        registerGlobalScreenRenderHook();
    }

    private static void registerGlobalScreenRenderHook() {
        if (afterInitRegistered) return;
        afterInitRegistered = true;
        // Re-binds cleanly across mc.resizeDisplay() GUI scale switches (e.g. Scale 4 -> Scale 3)
        ScreenEvents.AFTER_INIT.register((client, scr, scaledWidth, scaledHeight) -> {
            if (scr instanceof AppleRoleArchiveScreen) {
                ScreenEvents.afterRender(scr).register((renderedScr, graphics, mouseX, mouseY, tickDelta) -> {
                    if (stage != Stage.DONE && renderedScr instanceof AppleRoleArchiveScreen archive) {
                        onAfterArchiveRender(archive);
                    }
                });
            }
        });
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

    private static void onEndTick(Minecraft mc) {
        if (stage == Stage.DONE) return;
        try {
            if (stage == Stage.WAIT_BOOT) {
                if (mc.getOverlay() != null || mc.screen == null) {
                    return;
                }
                if (bootReadyTicks == 0) {
                    applyViewport(mc, 4); // 1920x1080 @ GUI Scale 4 => 480x270 Compact Mode
                }
                if (mc.getOverlay() != null) {
                    return;
                }
                bootReadyTicks++;
                if (bootReadyTicks < 30) {
                    return;
                }
                applyViewport(mc, 4);
                originalLightweightArchive = ClientVisualPreferences.isLightweightRoleArchive();
                originalLightweightInventory = ClientVisualPreferences.isLightweightInventory();
                ClientVisualPreferences.setLowMotionEnabled(false);

                if (!RoleShopHandler.haveRegistered) {
                    RoleShopHandler.shopRegister();
                }
                if (RoleInitialItems.INITIAL_ITEMS_MAP.isEmpty()) {
                    RoleInitialItems.initializeInitialItems();
                }
                richRole = pickRichShowcaseRole();
                longFactionShopRole = pickLongFactionShopRole(richRole);
                relatedWithInitialRole = pickRelatedAndInitialRole(richRole);
                nutritionistRole = pickRoleByPath("nutritionist", longFactionShopRole);
                killerRole = pickRoleByPath("killer", pickRoleByPath("swift_wind", richRole));

                AppleRoleArchiveScreen archive = new AppleRoleArchiveScreen(
                        new RoleIntroScreenRegistry.Request(mc.screen, null, richRole, null, false));
                archive.setSuppressHoverForShowcase(true);
                mc.setScreen(archive);
                archive.setFilterDrawerExpandedForShowcase(!LIGHT_AUDIT);
                framesOnStage = 0;
                stage = LIGHT_AUDIT ? Stage.BEFORE_F6 : Stage.COMPACT_LEFT_FILTER;
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[RoleArchiveScreenshotSelfTest] Tick failure", t);
            restoreAndStop(mc);
        }
    }

    private static void onAfterArchiveRender(AppleRoleArchiveScreen archive) {
        archive.setSuppressHoverForShowcase(true);
        framesOnStage++;
        if (framesOnStage < 32) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            Files.createDirectories(outDir);
            switch (stage) {
                case BEFORE_F6, AFTER_F6 -> {
                    boolean light = stage == Stage.AFTER_F6;
                    if (ClientVisualPreferences.isLightweightInventory() != light
                            || ClientVisualPreferences.isLightweightRoleArchive() != light
                            || LightMotion.enabled() != light) {
                        throw new IllegalStateException("Unexpected F6 state at " + stage);
                    }
                    saveFramebuffer(mc, outDir.resolve(light ? "archive-light.png" : "archive-full.png"));
                    archive.keyPressed(GLFW.GLFW_KEY_F6, 0, 0);
                    if (light) {
                        if (ClientVisualPreferences.isLowMotionEnabled()) {
                            throw new IllegalStateException("F6 did not restore full mode");
                        }
                        restoreAndStop(mc);
                    } else {
                        framesOnStage = 0;
                        stage = Stage.AFTER_F6;
                    }
                }
                case COMPACT_LEFT_FILTER -> {
                    saveFramebuffer(mc, outDir.resolve("01_compact_480x270_left_filter_lamp_clamp.png"));
                    if (richRole != null) {
                        archive.selectAndScrollForShowcase(richRole, 1.35f);
                    }
                    framesOnStage = 0;
                    stage = Stage.COMPACT_DETAIL_HEADER_AND_CARDS;
                }
                case COMPACT_DETAIL_HEADER_AND_CARDS -> {
                    saveFramebuffer(mc, outDir.resolve("02_compact_480x270_detail_header_and_bookmarks.png"));
                    // Switch to 4-item role (e.g. Pride / shop>=4) and scroll so 2x2 specimen cards + coupon strip + traits tags are all visible!
                    if (longFactionShopRole != null) {
                        archive.selectAndScrollForShowcase(longFactionShopRole, 0.5f);
                    }
                    archive.setDetailScrollImmediateForShowcase(136.0f);
                    framesOnStage = 0;
                    stage = Stage.COMPACT_DETAIL_CARDS_AND_COUPONS;
                }
                case COMPACT_DETAIL_CARDS_AND_COUPONS -> {
                    saveFramebuffer(mc, outDir.resolve("03_compact_480x270_specimen_cards_and_coupons.png"));
                    // Navigate into Compass item specimen -> top-right "◀ 返回 (1)" + single 3D compass needle
                    archive.navigateCrossLinkForShowcase(Items.COMPASS);
                    framesOnStage = 0;
                    stage = Stage.COMPACT_COMPASS_BACK_BTN;
                }
                case COMPACT_COMPASS_BACK_BTN -> {
                    saveFramebuffer(mc, outDir.resolve("04_compact_480x270_compass_item_back_button.png"));
                    // Disabled role with long faction name + shop items
                    SRERole target = longFactionShopRole != null ? longFactionShopRole : richRole;
                    if (target != null && SREDisableManager.config != null && SREDisableManager.config.disabled != null) {
                        String idStr = target.identifier().toString();
                        originalDisabled = SREDisableManager.config.disabled.contains(idStr);
                        SREDisableManager.config.disabled.add(idStr);
                        restoredDisableState = true;
                    }
                    archive.setCategoryForShowcase(4);
                    if (target != null) {
                        archive.selectAndScrollForShowcase(target, 0.8f);
                    }
                    framesOnStage = 0;
                    stage = Stage.COMPACT_SUSPENDED_LONG_FACTION;
                }
                case COMPACT_SUSPENDED_LONG_FACTION -> {
                    saveFramebuffer(mc, outDir.resolve("05_compact_480x270_suspended_long_faction_shop_chip.png"));
                    restoreDisabledFlag();
                    // Initial Items ("开局随身配发") & Related flat mini-tickets
                    archive.setCategoryForShowcase(0);
                    SRERole relTarget = relatedWithInitialRole != null ? relatedWithInitialRole : richRole;
                    if (relTarget != null) {
                        archive.selectAndScrollForShowcase(relTarget, 0.0f);
                        int secIdx = findTabIndex(relTarget, "配装", "关联");
                        archive.jumpToSectionImmediateForShowcase(secIdx);
                    }
                    framesOnStage = 0;
                    stage = Stage.COMPACT_INITIAL_AND_RELATED;
                }
                case COMPACT_INITIAL_AND_RELATED -> {
                    saveFramebuffer(mc, outDir.resolve("06_compact_480x270_initial_and_related_tickets.png"));
                    // Deterministic Stage-1 freeze-frame (t = 0.28): single folded sheet pulling under selected ticket
                    // while previous role's printed dossier remains calmly visible on the right board!
                    SRERole baseRole = longFactionShopRole != null ? longFactionShopRole : relatedWithInitialRole;
                    if (baseRole != null && !baseRole.equals(richRole)) {
                        archive.selectAndScrollForShowcase(baseRole, 0.0f);
                    }
                    if (richRole != null) {
                        archive.triggerMidUnfoldForShowcase(richRole, 0.28f);
                    }
                    framesOnStage = 0;
                    stage = Stage.COMPACT_STAGE1_UNFOLD_PULL;
                }
                case COMPACT_STAGE1_UNFOLD_PULL -> {
                    saveFramebuffer(mc, outDir.resolve("07_compact_480x270_stage1_pull_no_blank_flash.png"));
                    archive.clearFrozenUnfoldForShowcase();
                    if (richRole != null) {
                        archive.selectAndScrollForShowcase(richRole, 0.0f);
                    }
                    archive.keyPressed(GLFW.GLFW_KEY_F6, 0, 0);
                    framesOnStage = 0;
                    stage = Stage.COMPACT_F6_LIGHTWEIGHT;
                }
                case COMPACT_F6_LIGHTWEIGHT -> {
                    saveFramebuffer(mc, outDir.resolve("08_compact_480x270_f6_lightweight_static.png"));
                    if (ClientVisualPreferences.isLightweightRoleArchive()) {
                        archive.keyPressed(GLFW.GLFW_KEY_F6, 0, 0);
                    }
                    archive.setLampOnForShowcase(false);
                    framesOnStage = 0;
                    stage = Stage.COMPACT_LAMP_OFF_FLUORESCENT;
                }
                case COMPACT_LAMP_OFF_FLUORESCENT -> {
                    saveFramebuffer(mc, outDir.resolve("08b_compact_480x270_lamp_off_fluorescent_roster.png"));
                    archive.setLampOnForShowcase(true);
                    framesOnStage = 0;
                    stage = Stage.DESKTOP_FULL_OVERVIEW;
                    applyViewport(mc, 3); // 1920x1080 @ GUI Scale 3 => 640x360 Spacious Desktop Mode
                    archive.setSuppressHoverForShowcase(true);
                    if (richRole != null) {
                        archive.selectAndScrollForShowcase(richRole, 0.5f);
                    }
                }
                case DESKTOP_FULL_OVERVIEW -> {
                    saveFramebuffer(mc, outDir.resolve("09_desktop_640x360_full_dossier_overview.png"));
                    archive.setLampOnForShowcase(false);
                    framesOnStage = 0;
                    stage = Stage.DESKTOP_LAMP_OFF_FLUORESCENT;
                }
                case DESKTOP_LAMP_OFF_FLUORESCENT -> {
                    saveFramebuffer(mc, outDir.resolve("09b_desktop_640x360_lamp_off_fluorescent_detail.png"));
                    if (killerRole != null) {
                        archive.selectAndScrollForShowcase(killerRole, 0.0f);
                    }
                    archive.setLampOnForShowcase(false);
                    framesOnStage = -64; // Advance ~96 frames (~1.6s+) so train-window moonlight angle visibly shifts!
                    stage = Stage.DESKTOP_LAMP_OFF_KILLER_SHIFTED_MOON;
                }
                case DESKTOP_LAMP_OFF_KILLER_SHIFTED_MOON -> {
                    saveFramebuffer(mc, outDir.resolve("09d_desktop_640x360_lamp_off_killer_shifted_moon.png"));
                    if (richRole != null) {
                        archive.selectAndScrollForShowcase(richRole, 0.5f);
                    }
                    archive.setFilterDrawerExpandedForShowcase(true);
                    archive.setLampOnForShowcase(false);
                    framesOnStage = 0;
                    stage = Stage.DESKTOP_LAMP_OFF_FILTER_STAGE;
                }
                case DESKTOP_LAMP_OFF_FILTER_STAGE -> {
                    saveFramebuffer(mc, outDir.resolve("09c_desktop_640x360_lamp_off_fluorescent_filter_stage.png"));
                    archive.setLampOnForShowcase(true);
                    archive.setFilterDrawerExpandedForShowcase(false);
                    SRERole target = nutritionistRole != null ? nutritionistRole : longFactionShopRole;
                    if (target != null) {
                        archive.selectAndScrollForShowcase(target, 0.0f);
                        archive.setDetailScrollImmediateForShowcase(0.0f);
                    }
                    framesOnStage = 0;
                    stage = Stage.DESKTOP_NUTRITIONIST_COMPARISON;
                }
                case DESKTOP_NUTRITIONIST_COMPARISON -> {
                    saveFramebuffer(mc, outDir.resolve("10_desktop_640x360_nutritionist_comparison.png"));
                    SRERole nextRole = richRole != null ? richRole : longFactionShopRole;
                    if (nextRole != null) {
                        archive.triggerMidUnfoldForShowcase(nextRole, 0.36f);
                    }
                    framesOnStage = 0;
                    stage = Stage.DESKTOP_CLAMP_OPEN_PEAK;
                }
                case DESKTOP_CLAMP_OPEN_PEAK -> {
                    saveFramebuffer(mc, outDir.resolve("11_desktop_640x360_clamp_open_peak.png"));
                    archive.clearFrozenUnfoldForShowcase();
                    HabiTrainCore.LOGGER.info("[RoleArchiveScreenshotSelfTest] Captured all 11 compact & desktop verification screenshots cleanly.");
                    restoreAndStop(mc);
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            HabiTrainCore.LOGGER.error("[RoleArchiveScreenshotSelfTest] Render capture failure", t);
            restoreAndStop(mc);
        }
    }

    private static void restoreDisabledFlag() {
        SRERole target = longFactionShopRole != null ? longFactionShopRole : richRole;
        if (restoredDisableState && target != null && !originalDisabled
                && SREDisableManager.config != null && SREDisableManager.config.disabled != null) {
            SREDisableManager.config.disabled.remove(target.identifier().toString());
        }
        restoredDisableState = false;
    }

    private static void restoreAndStop(Minecraft mc) {
        restoreDisabledFlag();
        ClientVisualPreferences.setLightweightRoleArchive(originalLightweightArchive);
        ClientVisualPreferences.setLightweightInventory(originalLightweightInventory);
        stage = Stage.DONE;
        mc.stop();
    }

    private static void saveFramebuffer(Minecraft mc, Path target) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(target);
        }
        HabiTrainCore.LOGGER.info("[RoleArchiveScreenshotSelfTest] Wrote {} (gui={}x{})",
                target, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private static SRERole pickRoleByPath(String path, SRERole fallback) {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return fallback;
        for (SRERole r : roles) {
            if (r != null && r.identifier() != null && path.equals(r.identifier().getPath())) {
                return r;
            }
        }
        return fallback;
    }

    private static SRERole pickRichShowcaseRole() {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return null;
        for (SRERole r : roles) {
            if (r != null && r.identifier() != null && "flower_girl".equals(r.identifier().getPath())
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

    private static SRERole pickLongFactionShopRole(SRERole fallback) {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return fallback;
        SRERole best = null;
        int bestLen = -1;
        for (SRERole r : roles) {
            if (r == null) continue;
            List<?> shop = LimitedInventoryScreen.getRoleShopEntries(r);
            if (shop == null || shop.isEmpty()) continue;
            String fac = RoleArchiveCatalog.factionLabel(r).getString();
            if (fac.length() > bestLen) {
                bestLen = fac.length();
                best = r;
            }
        }
        return best != null ? best : fallback;
    }

    private static SRERole pickRelatedAndInitialRole(SRERole fallback) {
        List<SRERole> roles = Noellesroles.getAllRolesSorted(true);
        if (roles == null || roles.isEmpty()) return fallback;
        for (SRERole r : roles) {
            if (r == null || SREDisableManager.isRoleDisabled(r)) continue;
            List<?> init = RoleInitialItems.getInitialItemsForRole(r);
            boolean hasRel = (r.getoccupationRoles() != null && !r.getoccupationRoles().isEmpty())
                    || (r.getOpposingRoles() != null && !r.getOpposingRoles().isEmpty())
                    || (r.getRelatedRoles() != null && !r.getRelatedRoles().isEmpty());
            if (init != null && !init.isEmpty() && hasRel) {
                return r;
            }
        }
        for (SRERole r : roles) {
            if (r == null || SREDisableManager.isRoleDisabled(r)) continue;
            List<?> init = RoleInitialItems.getInitialItemsForRole(r);
            if (init != null && !init.isEmpty()) {
                return r;
            }
        }
        return fallback;
    }

    private static int findTabIndex(SRERole role, String primaryShort, String secondaryShort) {
        if (role == null) return 0;
        List<RoleArchiveTabs.Tab> tabs = RoleArchiveTabs.buildFor(role, o -> {});
        for (int i = 0; i < tabs.size(); i++) {
            String s = tabs.get(i).shortBookmarkTitle().getString();
            if (s.contains(primaryShort)) {
                return i;
            }
        }
        for (int i = 0; i < tabs.size(); i++) {
            String s = tabs.get(i).shortBookmarkTitle().getString();
            if (s.contains(secondaryShort)) {
                return i;
            }
        }
        return Math.max(0, tabs.size() - 1);
    }
}
