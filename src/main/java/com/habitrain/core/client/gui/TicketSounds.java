package com.habitrain.core.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * 开局车票与背包的音效点缀，全部走 UI 声道且音量克制。
 */
final class TicketSounds {
    private TicketSounds() {
    }

    /** 纸票飘落到位。 */
    static void flutter(float pitch) {
        play(SoundEvents.BOOK_PAGE_TURN, pitch, 0.4f);
    }

    /** 大票落定。 */
    static void land(float pitch) {
        play(SoundEvents.BOOK_PUT, pitch, 0.75f);
    }

    /** 盖章：低沉的一声「咚」。 */
    static void stamp() {
        play(SoundEvents.BOOK_PUT, 0.62f, 1.0f);
    }

    /** 沿撕票线撕开 / 被卷走。 */
    static void tear(float pitch) {
        play(SoundEvents.BOOK_PAGE_TURN, pitch, 0.9f);
    }

    /** 打字机的一下击键。 */
    static void type(float pitch) {
        play(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.07f);
    }

    /** 背包车票页：邮票从票后抽出、车票滑入。 */
    static void slide(float pitch) {
        play(SoundEvents.BOOK_PAGE_TURN, pitch, 0.22f);
    }

    /** 盖邮戳 / 检票戳。 */
    static void postmark() {
        play(SoundEvents.BOOK_PUT, 0.9f, 0.55f);
    }

    /** 票价框打孔。 */
    static void punch() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.7f, 0.3f);
    }

    /** 无权限的邮票：一声闷响。 */
    static void denied() {
        play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.4f);
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }
}
