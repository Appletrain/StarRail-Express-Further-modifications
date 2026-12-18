package com.habitrain.core.client.title;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.gui.menu.ConfigMenuScreen;
import net.exmo.sre.loading.StarRailExpressTitleScreen;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

@Environment(EnvType.CLIENT)
public final class HabiTitleScreen extends StarRailExpressTitleScreen {
    private static final String HABITRAIN$QQ_GROUP_URL = "https://qm.qq.com/q/SeuOMVpSk8";
    private static final String HABITRAIN$TRAIN_WEBSITE_URL = "https://www.kgpaly.cloud/train/";
    private static final String HABITRAIN$FEEDBACK_URL = HabiTitleTelemetry.FEEDBACK_ISSUES_URL;
    private static final Component HABITRAIN$QQ_ENTRY = Component.translatable("menu.sre.join_qq");
    private static final Component HABITRAIN$TRAIN_WEBSITE_ENTRY =
            Component.translatable("menu.habitrain_core.train_website");
    private static final Component HABITRAIN$DISCORD_ENTRY = Component.translatable("menu.sre.join_discord");
    private static final Component HABITRAIN$FEEDBACK_ENTRY = Component.translatable("menu.sre.feedback");
    private static final Component HABITRAIN$MOD_CONFIG_ENTRY = Component.translatable("menu.sre.mod_config");
    private static final Component HABITRAIN$ORIGINAL_ENTRY = Component.translatable("menu.sre.original");
    private static final Component HABITRAIN$VANILLA_TITLE_ENTRY =
            Component.translatable("menu.habitrain_core.original_title");
    private static final Component HABITRAIN$QUIT_ENTRY = Component.translatable("menu.sre.quit");

    private List<HabiStationSceneRenderer.MenuItemData> items = List.of();

    @Override protected void init() {
        super.init();
        if (HabiKineticUiController.isKineticTitleEnabled()) {
            waitingForContinue.set(false);
            voiceFadeInDuration = 0;
            HabiKineticUiController.getInstance().onTitleScreenInit(Minecraft.getInstance(), this);
        }
    }

    @Override public void tick() {
        if (!HabiKineticUiController.isKineticTitleEnabled()) {
            super.tick();
            return;
        }
        voiceFadeInDuration = 0;
        Minecraft mc = Minecraft.getInstance();
        if (ambient_sound != null && mc.getSoundManager().isActive(ambient_sound)) mc.getSoundManager().stop(ambient_sound);
        HabiKineticUiController.getInstance().onTitleScreenTick(mc);
    }

    @Override public void render(GuiGraphics graphics, int mx, int my, float delta) {
        showChangelog = false;
        if (!HabiKineticUiController.isKineticTitleEnabled()) {
            super.render(graphics, mx, my, delta);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() == null) HabiKineticUiController.getInstance().renderTitleScreen(mc, items, mx, my);
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (HabiKineticUiController.isKineticTitleEnabled()
                && HabiKineticUiController.getInstance().onTitleKeyPressed(Minecraft.getInstance(), key, items)) return true;
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) {
        if (HabiKineticUiController.isKineticTitleEnabled() && HabiKineticUiController.getInstance().onTitleCharTyped(codePoint)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        return HabiKineticUiController.isKineticTitleEnabled()
                ? HabiKineticUiController.getInstance().onTitleMouseClicked(Minecraft.getInstance(), x, y, button, items)
                : super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return HabiKineticUiController.isKineticTitleEnabled()
                ? HabiKineticUiController.getInstance().onTitleMouseScrolled(Minecraft.getInstance(), x, y, dy)
                : super.mouseScrolled(x, y, dx, dy);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return HabiKineticUiController.isKineticTitleEnabled()
                ? HabiKineticUiController.getInstance().onTitleMouseDragged(Minecraft.getInstance(), button, dy)
                : super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (!HabiKineticUiController.isKineticTitleEnabled()) return super.mouseReleased(x, y, button);
        HabiKineticUiController.getInstance().onTitleMouseReleased(button);
        return true;
    }

    @Override public void removed() {
        if (HabiKineticUiController.isKineticTitleEnabled()) {
            if (ambient_sound != null) Minecraft.getInstance().getSoundManager().stop(ambient_sound);
            HabiKineticUiController.getInstance().onTitleScreenRemoved();
            if (!HabiWorldEntrySession.getInstance().isActive()) HabiBootSession.getInstance().onEnterSubScreen();
        }
        super.removed();
    }

    @Override protected void customizeMenu(List<MenuEntry> menuEntries) {
        boolean replacedQq = false;
        boolean removedDiscord = false;
        boolean replacedFeedback = false;
        boolean websitePresent = false;
        boolean originalPresent = false;
        int qqEntryIndex = -1;
        int quitEntryIndex = -1;
        Runnable openVanillaTitle = () -> HabiKineticUiController.openVanillaTitleScreen(Minecraft.getInstance());

        for (int i = 0; i < menuEntries.size(); i++) {
            MenuEntry entry = menuEntries.get(i);
            Component text = entry.text;
            Runnable origPress = entry.onPress;

            if (HABITRAIN$DISCORD_ENTRY.equals(text)) {
                menuEntries.remove(i--);
                removedDiscord = true;
                continue;
            }
            if (HABITRAIN$ORIGINAL_ENTRY.equals(text) || HABITRAIN$VANILLA_TITLE_ENTRY.equals(text)) {
                if (originalPresent) {
                    menuEntries.remove(i--);
                } else {
                    menuEntries.set(i, new MenuEntry(HABITRAIN$VANILLA_TITLE_ENTRY, openVanillaTitle));
                    originalPresent = true;
                }
                continue;
            }
            if (HABITRAIN$TRAIN_WEBSITE_ENTRY.equals(text)) {
                websitePresent = true;
                continue;
            }
            if (HABITRAIN$QQ_ENTRY.equals(text)) {
                menuEntries.set(i, new MenuEntry(
                        text,
                        () -> Util.getPlatform().openUri(HABITRAIN$QQ_GROUP_URL)));
                replacedQq = true;
                qqEntryIndex = i;
                continue;
            }
            if (HABITRAIN$FEEDBACK_ENTRY.equals(text)) {
                menuEntries.set(i, new MenuEntry(
                        text,
                        () -> Util.getPlatform().openUri(HABITRAIN$FEEDBACK_URL)));
                replacedFeedback = true;
                continue;
            }
            if (HABITRAIN$MOD_CONFIG_ENTRY.equals(text) && !FabricLoader.getInstance().isModLoaded("modmenu")) {
                menuEntries.set(i, new MenuEntry(
                        text,
                        () -> Minecraft.getInstance().setScreen(new ConfigMenuScreen(this))));
                continue;
            }
            if (HABITRAIN$QUIT_ENTRY.equals(text)) {
                Runnable wrapped = () -> {
                    HabiBootSession.getInstance().onLeaveTitleFlow();
                    if (origPress != null) origPress.run();
                };
                menuEntries.set(i, new MenuEntry(text, wrapped));
                quitEntryIndex = i;
            }
        }

        if (qqEntryIndex >= 0 && !websitePresent) {
            int insertAt = qqEntryIndex + 1;
            menuEntries.add(insertAt, new MenuEntry(
                    HABITRAIN$TRAIN_WEBSITE_ENTRY,
                    () -> Util.getPlatform().openUri(HABITRAIN$TRAIN_WEBSITE_URL)));
            if (quitEntryIndex >= insertAt) {
                quitEntryIndex++;
            }
        }

        if (!originalPresent) {
            MenuEntry originalEntry = new MenuEntry(HABITRAIN$VANILLA_TITLE_ENTRY, openVanillaTitle);
            if (quitEntryIndex >= 0) {
                menuEntries.add(quitEntryIndex, originalEntry);
            } else {
                menuEntries.add(originalEntry);
            }
        }

        if (!replacedQq) {
            HabiTrainCore.LOGGER.warn("[主页菜单] 未找到 QQ 群菜单项，链接未替换且网站入口未添加");
        }
        if (!removedDiscord) {
            HabiTrainCore.LOGGER.warn("[主页菜单] 未找到 Discord 菜单项");
        }
        if (!replacedFeedback) {
            HabiTrainCore.LOGGER.warn("[主页菜单] 未找到反馈 BUG 菜单项，反馈链接未替换");
        }
        items = menuEntries.stream().map(entry -> new HabiStationSceneRenderer.MenuItemData(entry.text, entry.onPress)).toList();
    }
}
