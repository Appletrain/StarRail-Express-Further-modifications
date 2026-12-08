package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * 午夜卧铺 · 列车长机密乘务卷宗的实体触感音效：
 * 皮革台账翻开、检票钳清脆打孔、档案纸抽拉摩擦、书签夹拨动与油墨邮戳落印。
 * 全部走 UI 声道，克制沉稳，无科幻水晶泛音干扰。
 */
@Environment(EnvType.CLIENT)
final class ArchiveSounds {

    private static final float[] PAPER_PITCHES = {0.94f, 0.99f, 1.04f, 1.09f, 1.14f};

    private ArchiveSounds() {
    }

    static void open() {
        play(SoundEvents.BOOK_PUT, 0.84f, 0.52f);
        play(SoundEvents.BOOK_PAGE_TURN, 0.96f, 0.46f);
    }

    static void close() {
        play(SoundEvents.BOOK_PAGE_TURN, 0.82f, 0.34f);
        play(SoundEvents.BOOK_PUT, 0.72f, 0.45f);
    }

    static void select(int index) {
        float paperPitch = PAPER_PITCHES[Math.floorMod(index, PAPER_PITCHES.length)];
        // 检票钳咔哒打孔 + 新档案纸阻尼抽出
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.68f, 0.24f);
        play(SoundEvents.BOOK_PAGE_TURN, paperPitch, 0.42f);
    }

    static void stamp() {
        play(SoundEvents.BOOK_PUT, 0.82f, 0.50f);
    }

    static void category() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.32f, 0.18f);
        play(SoundEvents.BOOK_PAGE_TURN, 1.16f, 0.24f);
    }

    static void tab() {
        play(SoundEvents.BOOK_PAGE_TURN, 1.26f, 0.32f);
    }

    static void toggle() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.48f, 0.20f);
    }

    static void link() {
        play(SoundEvents.BOOK_PAGE_TURN, 1.08f, 0.38f);
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.56f, 0.18f);
    }

    static void back() {
        play(SoundEvents.BOOK_PAGE_TURN, 0.88f, 0.38f);
    }

    static void apply() {
        play(SoundEvents.BOOK_PUT, 0.92f, 0.48f);
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.52f, 0.18f);
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
