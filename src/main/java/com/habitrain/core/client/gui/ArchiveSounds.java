package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * 乘员名录的界面音效：漆门开合的机械滑动、选中条目时按五声音阶起伏的风铃音、
 * 页签翻页、模式切换的轻击与跳转链接的铃声。全部为 UI 声道，不受世界位置影响。
 */
@Environment(EnvType.CLIENT)
final class ArchiveSounds {

    /** 五声音阶（宫商角徵羽）对应的音高倍率，选中相邻条目时形成连贯旋律。 */
    private static final float[] PENTATONIC = {1.0f, 1.122f, 1.26f, 1.498f, 1.682f, 2.0f};

    private ArchiveSounds() {
    }

    static void doorsOpen() {
        play(SoundEvents.PISTON_CONTRACT, 1.65f, 0.16f);
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.15f, 0.9f);
    }

    static void doorsClose() {
        play(SoundEvents.PISTON_EXTEND, 1.55f, 0.14f);
    }

    static void select(int index) {
        float pitch = PENTATONIC[Math.floorMod(index, PENTATONIC.length)] * 0.75f;
        play(SoundEvents.NOTE_BLOCK_CHIME.value(), pitch, 0.28f);
    }

    static void category() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.45f, 0.18f);
    }

    static void tab() {
        play(SoundEvents.BOOK_PAGE_TURN, 1.3f, 0.75f);
    }

    static void toggle() {
        play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.5f, 0.3f);
    }

    static void link() {
        play(SoundEvents.NOTE_BLOCK_BELL.value(), 1.5f, 0.26f);
    }

    static void back() {
        play(SoundEvents.NOTE_BLOCK_BELL.value(), 1.12f, 0.26f);
    }

    static void apply() {
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 0.8f);
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
