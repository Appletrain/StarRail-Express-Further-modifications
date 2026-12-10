package com.habitrain.core.client.gui;

import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.jetbrains.annotations.Nullable;

/**
 * 午夜卧铺 · 乘务卷宗周边瞬态环境反馈（动效预算反转版）。
 *
 * <p>遵循「阅读期绝对静默，交互瞬间克制反馈」的叙事内界面准则：
 * 彻底移除现行 1,022 行全屏四边常驻循环脉动（呼吸血丝、游标尺雷达、旋转齿轮、故障色散条），
 * 静止阅读时保持 <b>0 路</b> 周边动态干扰；仅在切换角色或阵营的 {@code 280 ms} 瞬态窗口内，
 * 触发一次极克制的车厢暖灯微闪与阵营火漆余晖，随后完全归零静止。</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveEdgeFx {

    enum FactionTheme {
        NONE(RailArt.BRASS, RailArt.CHAMPAGNE),
        INNOCENT(0xFF2E7D5B, 0xFFE6C88C),
        VIGILANTE(0xFF2F5E8E, 0xFFD0A658),
        NEUTRAL(0xFFC68B34, 0xFFE8C882),
        NEUTRAL_KILLER(0xFF7D4378, 0xFFB85D6F),
        KILLER(0xFFA62B38, 0xFF5C151E),
        MODIFIER(0xFF6B5B95, 0xFFC8A464),
        ITEM(0xFFB56938, 0xFFE2BE7E);

        final int primaryColor;
        final int secondaryColor;

        FactionTheme(int primaryColor, int secondaryColor) {
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;
        }
    }

    private static final long SURGE_DURATION_MS = 740L;
    private static final long TRANSIENT_LAMP_MS = 280L;

    private FactionTheme currentTheme = FactionTheme.NONE;
    private int currentPrimary = RailArt.BRASS;
    private long surgeAtMs = -1L;

    static FactionTheme themeForRoleType(int roleType) {
        return switch (roleType) {
            case 0, 1 -> FactionTheme.INNOCENT;
            case 2 -> FactionTheme.NEUTRAL;
            case 3 -> FactionTheme.NEUTRAL_KILLER;
            case 4 -> FactionTheme.KILLER;
            case 5 -> FactionTheme.VIGILANTE;
            default -> FactionTheme.INNOCENT;
        };
    }

    static FactionTheme resolveTheme(@Nullable Object entry) {
        if (entry == null) return FactionTheme.NONE;
        if (entry instanceof SRERole role) {
            return themeForRoleType(PlayerRoleWeightManager.getRoleType(role));
        }
        if (entry instanceof SREModifier) return FactionTheme.MODIFIER;
        if (entry instanceof Item || entry instanceof AreasSettings) return FactionTheme.ITEM;
        return FactionTheme.NONE;
    }

    /** 生理双搏心跳波形（保持纯函数确定性契约供单元测试校验）。 */
    static float heartbeatWave(float phase01) {
        float p = phase01 - Mth.floor(phase01);
        float lub = (float) Math.exp(-Math.pow((p - 0.11f) / 0.048f, 2.0));
        float dub = 0.72f * (float) Math.exp(-Math.pow((p - 0.27f) / 0.062f, 2.0));
        return DecoArt.clamp01(Math.max(lub, dub));
    }

    /** 选定瞬间的脉冲包络（前 85ms 攀升至 1.0，随后平滑衰减至 0.0）。 */
    static float surgeEnvelope(long elapsedMs) {
        if (elapsedMs < 0L || elapsedMs >= SURGE_DURATION_MS) return 0.0f;
        if (elapsedMs <= 85L) {
            return DecoArt.easeOutCubic(elapsedMs / 85.0f);
        }
        float decayT = (elapsedMs - 85L) / (float) (SURGE_DURATION_MS - 85L);
        float inv = 1.0f - DecoArt.clamp01(decayT);
        return inv * inv * (0.65f + 0.35f * inv);
    }

    void reset() {
        currentTheme = FactionTheme.NONE;
        surgeAtMs = -1L;
    }

    void onEntryChanged(@Nullable Object entry, long nowMs) {
        FactionTheme next = resolveTheme(entry);
        int nextPrimary = next.primaryColor;
        if (entry instanceof SREModifier mod) {
            if (mod.killerOnly) {
                nextPrimary = FactionTheme.KILLER.primaryColor;
            } else if (mod.civilianOnly) {
                nextPrimary = FactionTheme.INNOCENT.primaryColor;
            }
        }
        currentTheme = next;
        currentPrimary = nextPrimary;
        if (next != FactionTheme.NONE) {
            surgeAtMs = nowMs;
        }
    }

    void renderUnderlay(GuiGraphics g, int w, int h, long nowMs, float timeSec,
                        float overlayAlpha, boolean lightweight) {
        if (lightweight || overlayAlpha <= 0.01f || surgeAtMs < 0L || currentTheme == FactionTheme.NONE) {
            return;
        }
        long elapsed = nowMs - surgeAtMs;
        if (elapsed < 0L || elapsed >= TRANSIENT_LAMP_MS) {
            // 阅读态绝对静默：0 路常驻周边动画
            return;
        }
        float t = elapsed / (float) TRANSIENT_LAMP_MS;
        float litKeep = 1.0f - ArchiveMaterial.lampDarkness();
        float bump = Mth.sin(t * Mth.PI) * (1.0f - t * 0.45f) * litKeep;
        if (bump <= 0.01f) return;

        // 仅在开灯翻阅切换的 280ms 瞬态内产生一次柔和的车厢台灯暖光折返（关灯态保持幽暗静默）
        GuiGeo glow = GuiGeo.glow(g);
        int tint = DecoArt.mix(RailArt.LAMP, currentPrimary, 0.32f);
        glow.softGlow(w * 0.14f, h * 0.12f, w * 0.45f, h * 0.45f,
                tint, Math.round(18 * bump * overlayAlpha));
        glow.end();
    }

    void renderPerimeterOverlay(GuiGraphics g, int w, int h, long nowMs, float timeSec,
                                float overlayAlpha, boolean lightweight) {
        // 彻底取消四边常驻闪烁遮罩，把全部视觉信噪比交还给台账与纸墨正文
    }
}
