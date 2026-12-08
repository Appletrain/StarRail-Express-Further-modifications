package com.habitrain.core.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * 星穹观测台 · 乘员名录的界面音效：棱镜面板展开的晶簇泛音、选中条目时的五声清铃、
 * 页签切换的轻柔翻页与条件重置的清脆反馈。全部走 UI 声道，不受世界位置影响。
 */
@Environment(EnvType.CLIENT)
final class ArchiveSounds {

    /** 五声音阶（宫商角徵羽）对应的音高倍率，浏览列表时形成通透谐音。 */
    private static final float[] PENTATONIC = {1.0f, 1.122f, 1.26f, 1.498f, 1.682f, 2.0f};

    private ArchiveSounds() {
    }

    static void open() {
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.28f, 0.78f);
        play(SoundEvents.AMETHYST_CLUSTER_STEP, 1.65f, 0.22f);
    }

    static void close() {
        play(SoundEvents.AMETHYST_CLUSTER_STEP, 1.15f, 0.20f);
    }

    static void select(int index) {
        float pitch = PENTATONIC[Math.floorMod(index, PENTATONIC.length)] * 0.82f;
        play(SoundEvents.NOTE_BLOCK_CHIME.value(), pitch, 0.26f);
    }

    static void category() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.55f, 0.16f);
        play(SoundEvents.AMETHYST_BLOCK_STEP, 1.4f, 0.14f);
    }

    static void tab() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.72f, 0.14f);
    }

    static void toggle() {
        play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.6f, 0.25f);
    }

    static void link() {
        play(SoundEvents.NOTE_BLOCK_BELL.value(), 1.55f, 0.25f);
    }

    static void back() {
        play(SoundEvents.NOTE_BLOCK_BELL.value(), 1.16f, 0.25f);
    }

    static void apply() {
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.55f, 0.75f);
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
