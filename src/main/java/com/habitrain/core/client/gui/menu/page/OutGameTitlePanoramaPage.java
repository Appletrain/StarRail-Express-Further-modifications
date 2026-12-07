package com.habitrain.core.client.gui.menu.page;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.menu.ConfigPage;
import com.habitrain.core.client.gui.menu.MenuSounds;
import com.habitrain.core.client.gui.menu.MenuTheme;
import com.habitrain.core.client.gui.menu.ui.PillToggle;
import com.habitrain.core.client.gui.menu.ui.SliderRow;
import com.habitrain.core.client.title.HabiBootAudioEngine;
import com.habitrain.core.client.title.HabiBootSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/** 游戏外 · 主菜单：苹果列车启动、主页与世界加载动画音频及进站偏好（仅本机生效）。 */
public final class OutGameTitlePanoramaPage implements ConfigPage {
    private static final int PAD = 12;

    private final Font font;
    private final SliderRow bgmVolumeSlider = new SliderRow(0.0f, 1.0f, 0.05f);
    private boolean kineticSoundEnabled;
    private float kineticBgmVolume;
    private boolean kineticAutoEnter;
    private boolean saveFailed;
    private Hit soundHit = Hit.EMPTY;
    private Hit autoEnterHit = Hit.EMPTY;

    private record Hit(int x, int y, int w, int h) {
        private static final Hit EMPTY = new Hit(0, 0, 0, 0);
    }

    public OutGameTitlePanoramaPage(Font font) {
        this.font = font;
        this.kineticSoundEnabled = ClientVisualPreferences.isKineticUiSoundEnabled();
        this.kineticBgmVolume = ClientVisualPreferences.getKineticUiBgmVolume();
        this.kineticAutoEnter = ClientVisualPreferences.isKineticUiAutoEnter();
    }

    /** These client-local options save immediately and do not use the server save bar. */
    @Override public boolean canSave() { return false; }
    @Override public void save() {}
    @Override public void flushPending() {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta, int x, int y, int w, int h) {
        int cardX = x + PAD;
        int cardW = Math.max(1, w - PAD * 2);
        int kCardY = y + PAD;
        int kCardH = Math.min(156, Math.max(120, h - PAD * 2));

        MenuTheme.panel(g, cardX, kCardY, cardW, kCardH);
        g.fill(cardX, kCardY, cardX + 2, kCardY + kCardH, MenuTheme.ACCENT_MINT);

        Component kTitle = Component.translatable("screen.habitrain_core.kinetic_ui.title");
        Component kDesc = Component.translatable("screen.habitrain_core.kinetic_ui.description");
        g.drawString(font, kTitle, cardX + 12, kCardY + 11, MenuTheme.TEXT_PRIMARY, false);

        int textW = Math.max(20, cardW - 24);
        List<net.minecraft.util.FormattedCharSequence> kLines = font.split(kDesc, textW);
        int kMaxLines = kCardH < 136 ? 2 : 3;
        for (int i = 0; i < Math.min(kMaxLines, kLines.size()); i++) {
            g.drawString(font, kLines.get(i), cardX + 12, kCardY + 26 + i * 12, MenuTheme.TEXT_SECONDARY, false);
        }

        int btnH = 20;
        int volRowY = kCardY + kCardH - 24;
        int rowY = volRowY - btnH - 10;
        int halfW = Math.max(80, (cardW - 30) / 2);

        PillToggle.render(g, font, cardX + 12, rowY, halfW, btnH, kineticSoundEnabled,
                Component.translatable("screen.habitrain_core.kinetic_ui.sound_on").getString(),
                Component.translatable("screen.habitrain_core.kinetic_ui.sound_off").getString());
        soundHit = new Hit(cardX + 12, rowY, halfW, btnH);

        int rightX = cardX + 18 + halfW;
        int rightW = Math.max(80, cardW - 24 - halfW - 6);
        PillToggle.render(g, font, rightX, rowY, rightW, btnH, kineticAutoEnter,
                Component.translatable("screen.habitrain_core.kinetic_ui.auto_enter_on").getString(),
                Component.translatable("screen.habitrain_core.kinetic_ui.auto_enter_off").getString());
        autoEnterHit = new Hit(rightX, rowY, rightW, btnH);

        Component volLabel = Component.translatable("screen.habitrain_core.kinetic_ui.bgm_volume");
        int volLabelW = font.width(volLabel) + 10;
        g.drawString(font, volLabel, cardX + 12, volRowY + 1, MenuTheme.TEXT_SECONDARY, false);
        int sliderX = cardX + 12 + volLabelW;
        int sliderW = Math.max(60, cardW - 24 - volLabelW - 38);
        bgmVolumeSlider.render(g, font, sliderX, volRowY, sliderW, kineticBgmVolume);

        if (saveFailed) {
            String error = Component.translatable("screen.habitrain_core.title_panorama.save_failed").getString();
            g.drawString(font, error, cardX + 12, kCardY + kCardH + 6, MenuTheme.DANGER, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn, int x, int y, int w, int h) {
        if (btn != 0) return false;
        if (MenuTheme.inBounds(mx, my, soundHit.x(), soundHit.y(), soundHit.w(), soundHit.h())) {
            boolean next = !kineticSoundEnabled;
            saveFailed = !ClientVisualPreferences.setKineticUiSoundEnabled(next);
            if (!saveFailed) {
                kineticSoundEnabled = next;
                HabiBootAudioEngine audio = HabiBootAudioEngine.getInstance();
                if (!next) {
                    audio.stopImmediately();
                } else {
                    audio.syncMinecraftVolumes(Minecraft.getInstance());
                    HabiBootSession session = HabiBootSession.getInstance();
                    if (session.getPhase() == HabiBootSession.Phase.STATION_01) {
                        audio.startMenuDirect(session.getStationElapsed());
                    }
                }
            }
            MenuSounds.playClick();
            return true;
        }
        if (bgmVolumeSlider.mouseClicked(mx, my)) {
            float next = bgmVolumeSlider.valueFromMouse(mx);
            kineticBgmVolume = next;
            ClientVisualPreferences.previewKineticUiBgmVolume(next);
            HabiBootAudioEngine.getInstance().syncMinecraftVolumes(Minecraft.getInstance());
            return true;
        }
        if (MenuTheme.inBounds(mx, my, autoEnterHit.x(), autoEnterHit.y(), autoEnterHit.w(), autoEnterHit.h())) {
            boolean next = !kineticAutoEnter;
            saveFailed = !ClientVisualPreferences.setKineticUiAutoEnter(next);
            if (!saveFailed) kineticAutoEnter = next;
            MenuSounds.playClick();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy,
                                int x, int y, int w, int h) {
        if (btn == 0 && bgmVolumeSlider.mouseDragged()) {
            float next = bgmVolumeSlider.valueFromMouse(mx);
            if (Math.abs(next - kineticBgmVolume) >= 0.001f) {
                kineticBgmVolume = next;
                ClientVisualPreferences.previewKineticUiBgmVolume(next);
                HabiBootAudioEngine.getInstance().syncMinecraftVolumes(Minecraft.getInstance());
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (btn == 0 && bgmVolumeSlider.mouseReleased()) {
            saveFailed = !ClientVisualPreferences.setKineticUiBgmVolume(kineticBgmVolume);
            if (saveFailed) {
                kineticBgmVolume = ClientVisualPreferences.getKineticUiBgmVolume();
            }
            HabiBootAudioEngine.getInstance().syncMinecraftVolumes(Minecraft.getInstance());
            MenuSounds.playClick();
            return true;
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy,
                                            int x, int y, int w, int h) { return false; }

    @Override
    public boolean keyPressed(int key, int scan, int mod) {
        return false;
    }

    @Override public boolean charTyped(char ch, int mod) { return false; }
}
