package com.habitrain.core.client;

import com.habitrain.core.api.role.v2.RoleFactionDisplay;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.NocturnalMotion;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.event.client.OnRenderRoleName;
import io.wifi.utils.client.betterrender.FakeGuiGraphics;
import io.wifi.utils.client.betterrender.OptimizedTextRenderer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Renders the target player's auto-detected faction below the spectator crosshair role name in
 * {@link io.wifi.starrailexpress.client.gui.RoleNameRenderer} inside a compact chamfered
 * Midnight-Morocco &amp; Faction-Wax micro-pill using strictly {@link FakeGuiGraphics}-safe primitives.
 */
@Environment(EnvType.CLIENT)
public final class SpectatorRoleFactionHud {
    public static final long TARGET_FADE_IN_MS = 140L;
    public static final int PILL_BG_RGB = 0x0B1120;
    public static final int BRASS_RIM_RGB = 0x8A6A35;

    private static boolean registered;
    @Nullable
    private static UUID lastTargetUuid;
    private static long targetSwitchedAtMs = -1L;

    private SpectatorRoleFactionHud() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        OnRenderRoleName.RENDER_PLAYER_EXTRA.register(SpectatorRoleFactionHud::renderExtra);
    }

    public static void reset() {
        lastTargetUuid = null;
        targetSwitchedAtMs = -1L;
    }

    public static float evaluateTargetSwitchAlpha(long elapsedMs, boolean lowMotion) {
        if (lowMotion || elapsedMs >= TARGET_FADE_IN_MS) {
            return 1.0f;
        }
        if (elapsedMs <= 0L) {
            return 0.08f;
        }
        float u = Math.clamp(elapsedMs / (float) TARGET_FADE_IN_MS, 0.0f, 1.0f);
        return Math.max(0.08f, NocturnalMotion.easeOutCubic(u));
    }

    private static void renderExtra(Player self, Player target, FakeGuiGraphics context,
                                    DeltaTracker tickCounter, Font font) {
        if (self == null || target == null || context == null || font == null) {
            return;
        }
        if (SREClient.gameComponent == null
                || !SREClient.gameComponent.isRunning()
                || !SREClient.isPlayerSpectatingOrCreative()) {
            return;
        }
        SRERole rawRole = SREClient.gameComponent.getRole(target);
        if (rawRole == null) {
            return;
        }
        SRERole resolved = SreRoleResolver.resolve(rawRole);
        RoleFactionDisplay faction = RoleFactionDisplay.classify(resolved != null ? resolved : rawRole);
        if (faction == null) {
            return;
        }

        long nowMs = Util.getMillis();
        UUID targetId = target.getUUID();
        if (!targetId.equals(lastTargetUuid)) {
            lastTargetUuid = targetId;
            targetSwitchedAtMs = nowMs;
        }
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        float fade = evaluateTargetSwitchAlpha(Math.max(0L, nowMs - targetSwitchedAtMs), lowMotion);
        if (fade < 0.995f) {
            OptimizedTextRenderer.INSTANCE.markTickDirty();
        }

        int liftedAccent = NocturnalMotion.liftColorHsl(faction.color(), 0.56f) & 0x00FFFFFF;
        int textArgb = NocturnalMotion.withScaledAlpha(0xFF000000 | liftedAccent, fade);
        if (!NocturnalMotion.isSafeTextAlpha(textArgb)) {
            return;
        }

        Component text = Component.translatable(faction.translationKey());
        int textW = font.width(text);
        int pillW = textW + 14;
        int pillH = 12;
        int x0 = -pillW / 2;
        int x1 = x0 + pillW;
        int y0 = -2;
        int y1 = y0 + pillH;

        int bgArgb = NocturnalMotion.withScaledAlpha(0xDC000000 | PILL_BG_RGB, fade);
        int rimArgb = NocturnalMotion.withScaledAlpha(
                0xB4000000 | (NocturnalMotion.liftColorHsl(BRASS_RIM_RGB, 0.36f) & 0x00FFFFFF), fade);
        int waxArgb = NocturnalMotion.withScaledAlpha(0xE6000000 | liftedAccent, fade);

        context.pose().translate(0, 13, 0);

        // 1px chamfered Midnight-Morocco pill using strictly FakeGuiGraphics-safe fill calls
        context.fill(x0 + 1, y0, x1 - 1, y1, bgArgb);
        context.fill(x0, y0 + 1, x0 + 1, y1 - 1, bgArgb);
        context.fill(x1 - 1, y0 + 1, x1, y1 - 1, bgArgb);

        // Top/bottom & side chamfered antique-brass + faction-wax border
        context.fill(x0 + 1, y0, x1 - 1, y0 + 1, rimArgb);
        context.fill(x0 + 1, y1 - 1, x1 - 1, y1, rimArgb);
        context.fill(x0, y0 + 1, x0 + 1, y1 - 1, rimArgb);
        context.fill(x1 - 1, y0 + 1, x1, y1 - 1, rimArgb);

        // Left faction-wax spine pip
        context.fill(x0 + 3, y0 + 3, x0 + 5, y1 - 3, waxArgb);

        context.drawString(font, text, x0 + 8, 0, textArgb, true);
    }
}
