package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import com.habitrain.core.game.sre.role.sins.component.LustComponent;
import com.habitrain.core.game.sre.role.sins.component.LustPolicy;
import com.habitrain.core.network.LustActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import io.wifi.starrailexpress.cca.SREGameWorldComponent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Server-authorized, expiring revival sacrifice confirmation recast as
 * <b>"暗红丝绒火漆紧急契约票匣" (Crimson Velvet &amp; Wax Emergency Pact Ticket Box)</b>.
 * Closing or letting the timer expire declines the sacrifice safely.
 */
public final class LustRevivalScreen extends Screen {
    public static final float CLOSE_CONVERGENCE_MS = 130.0f;
    public static final int AVATAR_SIZE = 24;
    private static final int HOTBAR_RESERVED_H = 22;
    private static final int MIN_HOTBAR_GAP = 6;
    private static final int MIN_TOP_MARGIN = 6;
    private static final float OUTER_CHAMFER = 6.0f;
    private static final float TICKET_CHAMFER = 4.0f;
    private static final float BTN_CHAMFER = 3.5f;

    // Level 0 Crimson-Morocco Leather & Dual Antique Brushed Brass / Carmine Wax tokens
    public static final int CRIMSON_LEATHER_TOP = 0xF61A0E18;
    public static final int CRIMSON_LEATHER_BOT = 0xFA0F070E;
    public static final int CRIMSON_VELVET_TOP = 0xEC0E060D;
    public static final int CRIMSON_VELVET_BOT = 0xF4080308;
    public static final int BRASS_HI = 0xFFF4D894;
    public static final int BRASS_MID = 0xFFD0A658;
    public static final int BRASS_DIM = 0xFF8A6A35;
    public static final int CARMINE_WAX = 0xFFC93B4E;
    public static final int CARMINE_WAX_HI = 0xFFE86A64;
    public static final int TUNGSTEN_GOLD = 0xFFE6A945;
    public static final int TEXT_CHAMPAGNE = 0xFFFFF4DA;
    public static final int TEXT_ROSE_COST = 0xFFF4B8BE;
    public static final int TEXT_MUTED = 0xFFB5A4B2;

    private static UUID seenToken;
    private static boolean auditPreviewActive;
    private static int auditTicksLeftOverride = -1;
    private static List<String> auditBondNames = List.of();

    private final UUID token;
    private final String targetName;
    private final NocturnalMotion.PanelTransition transition = new NocturnalMotion.PanelTransition(
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_OMEGA,
            NocturnalMotion.PanelTransition.DEFAULT_ENTER_ZETA,
            CLOSE_CONVERGENCE_MS
    );
    private boolean transitionInitialized;
    private long lastFrameMs = -1L;
    private long exitStartedAtMs = -1L;
    private boolean answered;
    private Boolean pendingDecision;
    private PactLayout layout;
    private PactButton acceptButton;
    private PactButton declineButton;

    public record PactLayout(
            int boxX,
            int boxY,
            int boxW,
            int boxH,
            int ticketX,
            int ticketY,
            int ticketW,
            int ticketH,
            int perfY,
            int barX,
            int barY,
            int barW,
            int barH,
            int btnY,
            int btnW,
            int btnH,
            int acceptX,
            int declineX,
            boolean compact
    ) {
        public static PactLayout compute(int screenW, int screenH) {
            boolean compact = screenH <= 290 || screenW <= 500;
            int maxAvailH = Math.max(140, screenH - HOTBAR_RESERVED_H - MIN_HOTBAR_GAP - MIN_TOP_MARGIN);
            int boxW = Math.max(244, Math.min(compact ? 304 : 320, screenW - 16));
            int desiredH = compact ? 164 : 176;
            int boxH = Math.min(desiredH, maxAvailH);
            int boxX = (screenW - boxW) / 2;
            int usableH = Math.max(boxH, screenH - HOTBAR_RESERVED_H);
            int boxY = Math.max(MIN_TOP_MARGIN,
                    Math.min((usableH - boxH) / 2, screenH - HOTBAR_RESERVED_H - MIN_HOTBAR_GAP - boxH));

            int pad = compact ? 10 : 12;
            int innerX = boxX + pad;
            int innerW = boxW - pad * 2;

            int headerBottom = boxY + (compact ? 24 : 28);
            int btnH = compact ? 19 : 20;
            int btnY = boxY + boxH - (compact ? 8 : 10) - btnH;
            int barH = compact ? 13 : 14;
            int barY = btnY - (compact ? 6 : 8) - barH;

            int ticketY = headerBottom + (compact ? 3 : 4);
            int ticketH = Math.max(60, barY - (compact ? 6 : 8) - ticketY);
            int perfY = ticketY + Math.max(38, (int) Math.round(ticketH * 0.61f));

            int btnGap = 8;
            int btnW = (innerW - btnGap) / 2;
            int acceptX = innerX;
            int declineX = innerX + innerW - btnW;

            return new PactLayout(
                    boxX, boxY, boxW, boxH,
                    innerX, ticketY, innerW, ticketH, perfY,
                    innerX, barY, innerW, barH,
                    btnY, btnW, btnH, acceptX, declineX,
                    compact
            );
        }
    }

    /**
     * Two-row non-colliding upper-chamber typography layout beside the {@code 24x24} partner avatar:
     * <ul>
     *   <li><b>Row 1</b>: left-aligned {@code ✦ 偏爱契约对象} kicker + right-aligned dynamic carmine-brass
     *       {@code 同房羁绊 · <Name>} pill ({@code Math.min(maxBadgeW, font.width(bond) + 12)}).</li>
     *   <li><b>Row 2</b>: full inner width from {@code avatarRight + 8} to {@code cardInnerRight}
     *       dedicated exclusively to the revival prompt ({@code StarSleeper 已死亡，是否复活他？}).</li>
     * </ul>
     */
    public record UpperChamberLayout(
            int avatarX,
            int avatarY,
            int avatarSize,
            int textLeft,
            int cardInnerRight,
            int row1LabelY,
            String row1Label,
            int row1LabelRight,
            boolean hasBondPill,
            int badgeX,
            int badgeY,
            int badgeW,
            int badgeH,
            String badgeText,
            int row2PromptY,
            int row2MaxW,
            String row2Prompt
    ) {}

    public static UpperChamberLayout layoutUpperChamber(
            PactLayout layout,
            String kickerRaw,
            @Nullable String bondRaw,
            String promptRaw,
            ToIntFunction<String> widthFn
    ) {
        int tx = layout.ticketX();
        int ty = layout.ticketY();
        int tw = layout.ticketW();
        int upperH = Math.max(36, layout.perfY() - ty);

        int avatarSize = AVATAR_SIZE;
        int avatarX = tx + 8;
        int avatarY = ty + Math.max(4, (upperH - avatarSize) / 2);

        int textLeft = avatarX + avatarSize + 8;
        int cardInnerRight = tx + tw - 8;
        int fullInnerW = Math.max(48, cardInnerRight - textLeft);

        boolean hasBond = bondRaw != null && !bondRaw.isBlank();
        int badgeH = 14;
        int blockH = badgeH + 4 + 9;
        int blockTop = ty + Math.max(5, (upperH - blockH) / 2);
        int badgeY = blockTop;
        int row1LabelY = badgeY + 3;
        int row2PromptY = badgeY + badgeH + 4;

        String safeKicker = kickerRaw == null ? "" : kickerRaw;
        int maxKickerW = hasBond ? Math.max(56, fullInnerW - 88) : fullInnerW;
        String fitKicker = truncateWithEllipsis(safeKicker, maxKickerW, widthFn);
        int labelRight = textLeft + widthFn.applyAsInt(fitKicker);

        int badgeX = cardInnerRight;
        int badgeW = 0;
        String fitBond = "";
        if (hasBond) {
            int maxBadgeW = Math.max(48, cardInnerRight - labelRight - 8);
            int maxBadgeTextW = Math.max(24, maxBadgeW - 12);
            fitBond = truncateWithEllipsis(bondRaw, maxBadgeTextW, widthFn);
            badgeW = Math.min(maxBadgeW, widthFn.applyAsInt(fitBond) + 12);
            badgeX = cardInnerRight - badgeW;
        }

        int row2MaxW = fullInnerW;
        String safePrompt = promptRaw == null ? "" : promptRaw;
        String fitPrompt = truncateWithEllipsis(safePrompt, row2MaxW, widthFn);

        return new UpperChamberLayout(
                avatarX, avatarY, avatarSize,
                textLeft, cardInnerRight,
                row1LabelY, fitKicker, labelRight,
                hasBond, badgeX, badgeY, badgeW, badgeH, fitBond,
                row2PromptY, row2MaxW, fitPrompt
        );
    }

    public static String truncateWithEllipsis(String text, int maxWidth, ToIntFunction<String> widthFn) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (widthFn.applyAsInt(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisW = widthFn.applyAsInt(ellipsis);
        if (maxWidth <= ellipsisW) {
            return ellipsis;
        }
        int end = text.length();
        while (end > 0 && widthFn.applyAsInt(text.substring(0, end)) + ellipsisW > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    public LustRevivalScreen(UUID token, String name) {
        super(Component.translatable("screen.habitrain_core.sin_lust.revive_title"));
        this.token = token;
        this.targetName = (name == null || name.isBlank()) ? "?" : name;
    }

    public static boolean isOccupyingTopHud() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen instanceof LustRevivalScreen;
    }

    public static void setAuditPactPreview(boolean active, int ticksLeft, List<String> bondNames) {
        auditPreviewActive = active;
        auditTicksLeftOverride = ticksLeft;
        auditBondNames = bondNames == null ? List.of() : List.copyOf(bondNames);
    }

    public static void clearAuditPactPreview() {
        auditPreviewActive = false;
        auditTicksLeftOverride = -1;
        auditBondNames = List.of();
    }

    public void seekTransitionForAudit(float progress, boolean exiting) {
        this.transitionInitialized = true;
        this.transition.seekForSelfTest(progress, exiting);
    }

    /**
     * Restrained 72-BPM double-beat heartbeat pulse in {@code [0, 1]} for the Carmine Wax seal.
     * Strictly {@code 0.0f} when {@code F6} low-motion is enabled.
     */
    public static float evaluateHeartbeatPulse(long millis, boolean lowMotion) {
        if (lowMotion) {
            return 0.0f;
        }
        float phase = (Math.floorMod(millis, 833L)) / 833.0f;
        float beat1 = phase < 0.16f ? Mth.sin((phase / 0.16f) * (float) Math.PI) : 0.0f;
        float beat2 = (phase >= 0.22f && phase < 0.36f)
                ? 0.62f * Mth.sin(((phase - 0.22f) / 0.14f) * (float) Math.PI)
                : 0.0f;
        return Mth.clamp(Math.max(beat1, beat2), 0.0f, 1.0f);
    }

    public static void clientTick(Minecraft client) {
        if (client.player == null || client.level == null) {
            seenToken = null;
            return;
        }
        var state = LustComponent.KEY.get(client.player);
        if (state.revivalToken() == null) {
            seenToken = null;
            return;
        }
        if (client.player.isSpectator() || !HabiRoles.isHabiRole(client.player, SevenSins.LUST)
                || SREGameWorldComponent.KEY.get(client.level).getGameStatus() != SREGameWorldComponent.GameStatus.ACTIVE) {
            return;
        }
        if (!state.revivalToken().equals(seenToken)) {
            UUID nextToken = state.revivalToken();
            String name = state.roster().stream().filter(e -> e.id().equals(state.selected()))
                    .map(LustComponent.CharmEntry::name).findFirst().orElse("?");
            LustRevivalScreen prompt = new LustRevivalScreen(nextToken, name);
            client.setScreen(prompt);
            if (client.screen == prompt) {
                seenToken = nextToken;
            }
        }
    }

    @Override
    protected void init() {
        super.init();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (!transitionInitialized) {
            transitionInitialized = true;
            transition.reset(lowMotion);
        }
        if (auditPreviewActive) {
            transition.seekForSelfTest(1.0f, false);
        }
        layout = PactLayout.compute(width, height);
        acceptButton = addRenderableWidget(new PactButton(
                layout.acceptX(), layout.btnY(), layout.btnW(), layout.btnH(),
                Component.translatable("screen.habitrain_core.sin_lust.revive_accept"),
                true, button -> beginAnswer(true)));
        declineButton = addRenderableWidget(new PactButton(
                layout.declineX(), layout.btnY(), layout.btnW(), layout.btnH(),
                Component.translatable("screen.habitrain_core.sin_lust.revive_decline"),
                false, button -> beginAnswer(false)));
    }

    private void beginAnswer(boolean accept) {
        if (pendingDecision == null) {
            pendingDecision = accept;
            sendAnswerIfNeeded(accept);
        }
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        if (lowMotion || minecraft == null) {
            completeCloseNow();
            return;
        }
        if (!transition.isExiting()) {
            exitStartedAtMs = Util.getMillis();
            transition.beginExit(false);
        }
    }

    private void sendAnswerIfNeeded(boolean accept) {
        if (!answered) {
            answered = true;
            if (!auditPreviewActive && minecraft != null && minecraft.getConnection() != null) {
                ClientPlayNetworking.send(new LustActionPayload(
                        accept ? LustActionPayload.REVIVE : LustActionPayload.DECLINE, token));
            }
        }
    }

    private void completeCloseNow() {
        sendAnswerIfNeeded(pendingDecision != null && pendingDecision);
        if (minecraft != null && minecraft.screen == this) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public void onClose() {
        beginAnswer(false);
    }

    @Override
    public void removed() {
        try {
            sendAnswerIfNeeded(pendingDecision != null && pendingDecision);
        } finally {
            super.removed();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (transition.isExiting()) {
            if (ClientVisualPreferences.isLowMotionEnabled()
                    || (exitStartedAtMs > 0L && Util.getMillis() - exitStartedAtMs >= (long) CLOSE_CONVERGENCE_MS)) {
                completeCloseNow();
                return;
            }
        }
        if (auditPreviewActive) {
            return;
        }
        if (minecraft == null || minecraft.player == null || minecraft.player.isSpectator()) {
            if (minecraft != null) {
                minecraft.setScreen(null);
            }
            return;
        }
        var state = LustComponent.KEY.get(minecraft.player);
        if (!token.equals(state.revivalToken()) || state.revivalTicksLeft() == 0
                || SREGameWorldComponent.KEY.get(minecraft.player.level()).getGameStatus() != SREGameWorldComponent.GameStatus.ACTIVE) {
            minecraft.setScreen(null);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (transition.isExiting()) {
                completeCloseNow();
            } else {
                onClose();
            }
            return true;
        }
        if (forwardMovementKey(keyCode, scanCode, true)) {
            return true;
        }
        if (transition.isExiting()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (forwardMovementKey(keyCode, scanCode, false)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private boolean forwardMovementKey(int keyCode, int scanCode, boolean pressed) {
        if (minecraft == null || minecraft.options == null) {
            return false;
        }
        InputConstants.Key inputKey = InputConstants.getKey(keyCode, scanCode);
        KeyMapping[] moveKeys = {
                minecraft.options.keyUp,
                minecraft.options.keyDown,
                minecraft.options.keyLeft,
                minecraft.options.keyRight,
                minecraft.options.keyJump,
                minecraft.options.keySprint,
                minecraft.options.keyShift
        };
        for (KeyMapping mapping : moveKeys) {
            if (mapping != null && mapping.matches(keyCode, scanCode)) {
                KeyMapping.set(inputKey, pressed);
                if (pressed) {
                    KeyMapping.click(inputKey);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        // Intentionally empty: zero vanilla double-blur; IGN-dithered veil is drawn inside render().
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        boolean lowMotion = ClientVisualPreferences.isLowMotionEnabled();
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastFrameMs = now;

        transition.update(dt, lowMotion);
        if (transition.isExitComplete()) {
            completeCloseNow();
            return;
        }

        if (layout == null) {
            layout = PactLayout.compute(width, height);
        }

        float alpha = transition.alpha();
        int slideY = lowMotion ? 0 : transition.offsetYPx();
        float pulse = evaluateHeartbeatPulse(now, lowMotion);

        // 1. Dark IGN-dithered crimson-nocturnal veil (zero double-blur)
        GuiGeo veilGeo = GuiGeo.begin(g);
        NocturnalMotion.drawDitheredVignette(veilGeo, 0.0f, 0.0f, width, height, 0x9E120714, 0xEC030208, alpha);
        veilGeo.end();
        if (alpha <= 0.01f) {
            return;
        }

        long remainingTicks = resolveRemainingTicks();
        float timeRatio = Mth.clamp(remainingTicks / (float) LustPolicy.REVIVAL_WINDOW_TICKS, 0.0f, 1.0f);
        long remainingSec = Math.max(0L, (remainingTicks + 19L) / 20L);
        boolean urgent = remainingSec <= 4L;

        List<String> bonds = resolveBondNames();
        String kickerRaw = "✦ " + Component.translatable("screen.habitrain_core.sin_lust.pact_partner_badge").getString();
        String bondRaw = bonds.isEmpty()
                ? null
                : (Component.translatable("screen.habitrain_core.sin_lust.pact_bond_tag").getString()
                        + " · " + bonds.getFirst());
        String promptRaw = Component.translatable("screen.habitrain_core.sin_lust.revive_target", targetName).getString();
        UpperChamberLayout upper = layoutUpperChamber(layout, kickerRaw, bondRaw, promptRaw, font::width);

        g.pose().pushPose();
        if (slideY != 0) {
            g.pose().translate(0.0f, (float) slideY, 0.0f);
        }
        GuiGeo.pushAlpha(alpha);
        try {
            GuiGeo geo = GuiGeo.begin(g);

            // 2. Level 0 Deep Crimson-Morocco Frame + Dual Antique Brushed Brass / Carmine Wax chamfer border
            int innerTrim = GuiGeo.lerpColor(0x98C93B4E, 0xE6FF7888, pulse * 0.65f);
            NocturnalMotion.drawDualBrassLeatherBox(
                    geo,
                    layout.boxX(), layout.boxY(), layout.boxW(), layout.boxH(),
                    OUTER_CHAMFER,
                    CRIMSON_LEATHER_TOP, CRIMSON_LEATHER_BOT,
                    BRASS_HI, BRASS_DIM,
                    innerTrim,
                    alpha, lowMotion
            );
            int crownTop = NocturnalMotion.withScaledAlpha(GuiGeo.lerpColor(CARMINE_WAX, CARMINE_WAX_HI, pulse), alpha);
            int crownBot = NocturnalMotion.withScaledAlpha(0x885C1220, alpha);
            NocturnalMotion.drawChamferTopCrown(geo,
                    layout.boxX(), layout.boxY(), layout.boxW(),
                    OUTER_CHAMFER, 1.0f, 2.5f, crownTop, crownBot);

            // Winged brass header rules + Carmine Wax seal diamond
            int cx = layout.boxX() + layout.boxW() / 2;
            int titleW = font.width(title);
            int ruleY = layout.boxY() + (layout.compact() ? 11 : 13);
            int wingL0 = layout.ticketX();
            int wingL1 = cx - titleW / 2 - 12;
            int wingR0 = cx + titleW / 2 + 12;
            int wingR1 = layout.ticketX() + layout.ticketW();
            int wingCol = NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.78f * alpha);
            int sealCol = NocturnalMotion.withScaledAlpha(GuiGeo.lerpColor(CARMINE_WAX, CARMINE_WAX_HI, pulse), alpha);
            if (wingL1 > wingL0 + 6) {
                geo.rect(wingL0, ruleY, wingL1, ruleY + 0.8f, wingCol);
                geo.diamond(wingL1 + 4.5f, ruleY + 0.4f, 2.3f, sealCol);
            }
            if (wingR1 > wingR0 + 6) {
                geo.rect(wingR0, ruleY, wingR1, ruleY + 0.8f, wingCol);
                geo.diamond(wingR0 - 4.5f, ruleY + 0.4f, 2.3f, sealCol);
            }

            // 3. Perforated Crimson Velvet Contract Ticket Slip
            int tx = layout.ticketX();
            int ty = layout.ticketY();
            int tw = layout.ticketW();
            int th = layout.ticketH();
            NocturnalMotion.drawMiteredChamferFill(geo, tx, ty, tw, th, TICKET_CHAMFER,
                    NocturnalMotion.withScaledAlpha(CRIMSON_VELVET_TOP, alpha),
                    NocturnalMotion.withScaledAlpha(CRIMSON_VELVET_BOT, alpha));
            NocturnalMotion.drawMiteredChamferRing(geo, tx, ty, tw, th, TICKET_CHAMFER, 0.85f,
                    NocturnalMotion.withScaledAlpha(BRASS_MID, 0.72f * alpha),
                    NocturnalMotion.withScaledAlpha(CARMINE_WAX, 0.68f * alpha));

            // Perforation dashed brass line + left/right punch notches
            int py = layout.perfY();
            int dashCol = NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.72f * alpha);
            for (int dx = tx + 7; dx < tx + tw - 8; dx += 6) {
                geo.rect(dx, py, Math.min(dx + 3.2f, tx + tw - 7), py + 0.85f, dashCol);
            }
            int notchFill = NocturnalMotion.withScaledAlpha(CRIMSON_LEATHER_BOT, alpha);
            int notchRing = NocturnalMotion.withScaledAlpha(BRASS_MID, 0.85f * alpha);
            geo.diamond(tx + 0.5f, py + 0.4f, 3.0f, notchFill);
            geo.diamond(tx + tw - 0.5f, py + 0.4f, 3.0f, notchFill);
            geo.diamond(tx + 0.5f, py + 0.4f, 1.4f, notchRing);
            geo.diamond(tx + tw - 0.5f, py + 0.4f, 1.4f, notchRing);

            // 24x24 Partner portrait chamfered brass frame inside upper stub
            int faceX = upper.avatarX();
            int faceY = upper.avatarY();
            int faceSize = upper.avatarSize();
            NocturnalMotion.drawMiteredChamferFill(geo,
                    faceX - 1.5f, faceY - 1.5f, faceSize + 3.0f, faceSize + 3.0f, 1.8f,
                    NocturnalMotion.withScaledAlpha(0xEE070308, alpha),
                    NocturnalMotion.withScaledAlpha(0xF4040206, alpha));
            NocturnalMotion.drawMiteredChamferRing(geo,
                    faceX - 1.5f, faceY - 1.5f, faceSize + 3.0f, faceSize + 3.0f, 1.8f, 0.85f,
                    NocturnalMotion.withScaledAlpha(BRASS_HI, alpha),
                    NocturnalMotion.withScaledAlpha(CARMINE_WAX_HI, 0.85f * alpha));

            // Row 1 right-aligned dynamic carmine-brass bond pill background
            if (upper.hasBondPill()) {
                NocturnalMotion.drawMiteredChamferFill(geo,
                        upper.badgeX(), upper.badgeY(), upper.badgeW(), upper.badgeH(), 2.2f,
                        NocturnalMotion.withScaledAlpha(0xBA2A1226, alpha),
                        NocturnalMotion.withScaledAlpha(0xDC180916, alpha));
                NocturnalMotion.drawMiteredChamferRing(geo,
                        upper.badgeX(), upper.badgeY(), upper.badgeW(), upper.badgeH(), 2.2f, 0.75f,
                        NocturnalMotion.withScaledAlpha(BRASS_MID, 0.90f * alpha),
                        NocturnalMotion.withScaledAlpha(CARMINE_WAX_HI, 0.78f * alpha));
            }

            // 4. Countdown Urgency Bar
            int bx = layout.barX();
            int by = layout.barY();
            int bw = layout.barW();
            int bh = layout.barH();
            NocturnalMotion.drawMiteredChamferFill(geo, bx, by, bw, bh, 2.5f,
                    NocturnalMotion.withScaledAlpha(0xE0090409, alpha),
                    NocturnalMotion.withScaledAlpha(0xEC050205, alpha));
            float fillW = Math.max(0.0f, (bw - 2.0f) * timeRatio);
            if (fillW > 1.5f) {
                int barStart = urgent ? CARMINE_WAX_HI : TUNGSTEN_GOLD;
                int barEnd = urgent ? 0xFF9E1F32 : BRASS_MID;
                NocturnalMotion.drawMiteredChamferFill(geo, bx + 1.0f, by + 1.0f, fillW, bh - 2.0f, 1.8f,
                        NocturnalMotion.withScaledAlpha(barStart, 0.48f * alpha),
                        NocturnalMotion.withScaledAlpha(barEnd, 0.36f * alpha));
            }
            NocturnalMotion.drawMiteredChamferRing(geo, bx, by, bw, bh, 2.5f, 0.8f,
                    NocturnalMotion.withScaledAlpha(urgent ? CARMINE_WAX_HI : BRASS_MID, 0.85f * alpha),
                    NocturnalMotion.withScaledAlpha(BRASS_DIM, 0.72f * alpha));
            geo.end();

            // 5. Partner portrait skin face (24x24)
            ResourceLocation partnerSkin = resolvePartnerSkin();
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, alpha);
            PlayerFaceRenderer.draw(g, partnerSkin, faceX, faceY, faceSize);
            g.flush();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();

            // 6. Crisp 1.0f integer localized typography (guarded by MIN_SAFE_TEXT_ALPHA)
            int titleCol = NocturnalMotion.withScaledAlpha(BRASS_HI, alpha);
            if (NocturnalMotion.isSafeTextAlpha(titleCol)) {
                g.drawString(font, title, cx - titleW / 2, layout.boxY() + (layout.compact() ? 7 : 8), titleCol, false);
            }
            if (!layout.compact()) {
                String sub = truncateWithEllipsis(
                        Component.translatable("screen.habitrain_core.sin_lust.pact_subtitle").getString(),
                        layout.ticketW() - 8, font::width);
                int subCol = NocturnalMotion.withScaledAlpha(TEXT_MUTED, alpha);
                if (NocturnalMotion.isSafeTextAlpha(subCol)) {
                    g.drawString(font, sub, cx - font.width(sub) / 2, layout.boxY() + 19, subCol, false);
                }
            }

            // Upper chamber Row 1 (left kicker + right dynamic bond pill) & Row 2 (full-width prompt)
            int badgeCol = NocturnalMotion.withScaledAlpha(BRASS_MID, alpha);
            if (NocturnalMotion.isSafeTextAlpha(badgeCol)) {
                g.drawString(font, upper.row1Label(), upper.textLeft(), upper.row1LabelY(), badgeCol, false);
            }
            if (upper.hasBondPill()) {
                int chipTextCol = NocturnalMotion.withScaledAlpha(BRASS_HI, alpha);
                if (NocturnalMotion.isSafeTextAlpha(chipTextCol)) {
                    int chipTextW = font.width(upper.badgeText());
                    g.drawString(font, upper.badgeText(),
                            upper.badgeX() + (upper.badgeW() - chipTextW) / 2,
                            upper.badgeY() + (upper.badgeH() - 8) / 2,
                            chipTextCol, false);
                }
            }
            int targetCol = NocturnalMotion.withScaledAlpha(TEXT_CHAMPAGNE, alpha);
            if (NocturnalMotion.isSafeTextAlpha(targetCol)) {
                g.drawString(font, upper.row2Prompt(), upper.textLeft(), upper.row2PromptY(), targetCol, false);
            }

            // Lower sacrifice clause below perforation line
            int lowerH = (ty + th) - py;
            String costLine = truncateWithEllipsis(
                    Component.translatable("screen.habitrain_core.sin_lust.revive_cost").getString(),
                    tw - 16, font::width);
            int costY = py + Math.max(3, (lowerH - 8) / 2);
            int costCol = NocturnalMotion.withScaledAlpha(TEXT_ROSE_COST, alpha);
            if (NocturnalMotion.isSafeTextAlpha(costCol)) {
                g.drawString(font, costLine, cx - font.width(costLine) / 2, costY, costCol, false);
            }

            // Countdown text inside urgency bar (tabular digits via NocturnalMotion.drawMonospaceDigits)
            String serialStr = Component.translatable("screen.habitrain_core.sin_lust.pact_serial").getString();
            String timeStr = Component.translatable("screen.habitrain_core.sin_lust.revive_time", remainingSec).getString();
            int barTextY = by + (bh - 8) / 2;
            int serialCol = NocturnalMotion.withScaledAlpha(TEXT_MUTED, 0.88f * alpha);
            int timeCol = NocturnalMotion.withScaledAlpha(urgent ? CARMINE_WAX_HI : BRASS_HI, alpha);
            int timeW = NocturnalMotion.measureMonospaceDigits(font, timeStr);
            if (NocturnalMotion.isSafeTextAlpha(serialCol) && bw - timeW > 92) {
                String fitSerial = truncateWithEllipsis(serialStr, bw - timeW - 20, font::width);
                g.drawString(font, fitSerial, bx + 6, barTextY, serialCol, false);
            }
            NocturnalMotion.drawMonospaceDigits(g, font, timeStr, bx + bw - timeW - 6, barTextY, timeCol, false);

            // 7. Chamfered Brass-Crimson Confirm / Decline controls
            int effMx = transition.isExiting() ? -9999 : mouseX;
            int effMy = transition.isExiting() ? -9999 : mouseY;
            if (acceptButton != null) {
                acceptButton.updateSpring(dt, lowMotion, alpha);
                acceptButton.render(g, effMx, effMy, delta);
            }
            if (declineButton != null) {
                declineButton.updateSpring(dt, lowMotion, alpha);
                declineButton.render(g, effMx, effMy, delta);
            }
        } finally {
            g.flush();
            GuiGeo.popAlpha();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            g.pose().popPose();
        }
    }

    private long resolveRemainingTicks() {
        if (auditPreviewActive && auditTicksLeftOverride >= 0) {
            return auditTicksLeftOverride;
        }
        if (minecraft == null || minecraft.player == null) {
            return 140L;
        }
        long ticks = LustComponent.KEY.get(minecraft.player).revivalTicksLeft();
        return ticks > 0L ? ticks : (auditPreviewActive ? 140L : 0L);
    }

    private List<String> resolveBondNames() {
        if (auditPreviewActive && !auditBondNames.isEmpty()) {
            return auditBondNames;
        }
        if (minecraft == null || minecraft.player == null) {
            return List.of();
        }
        var state = LustComponent.KEY.get(minecraft.player);
        List<String> out = new ArrayList<>();
        for (LustComponent.CharmEntry entry : state.roster()) {
            if (entry != null && entry.name() != null && !entry.name().isBlank()
                    && !entry.name().equalsIgnoreCase(targetName)) {
                out.add(entry.name());
                if (out.size() >= 2) {
                    break;
                }
            }
        }
        return out;
    }

    private ResourceLocation resolvePartnerSkin() {
        UUID partnerId = null;
        if (minecraft != null && minecraft.player != null) {
            var state = LustComponent.KEY.get(minecraft.player);
            partnerId = state.selected();
            if (partnerId == null) {
                for (LustComponent.CharmEntry entry : state.roster()) {
                    if (entry != null && targetName.equalsIgnoreCase(entry.name())) {
                        partnerId = entry.id();
                        break;
                    }
                }
            }
            if (partnerId != null && minecraft.getConnection() != null) {
                PlayerInfo info = minecraft.getConnection().getPlayerInfo(partnerId);
                if (info != null && info.getSkin() != null) {
                    return info.getSkin().texture();
                }
            }
        }
        if (partnerId == null) {
            partnerId = UUID.nameUUIDFromBytes(("lust_partner_" + targetName).getBytes(StandardCharsets.UTF_8));
        }
        return DefaultPlayerSkin.get(partnerId).texture();
    }

    private static final class PactButton extends Button {
        private final boolean primarySacrifice;
        private final NocturnalMotion.Spring1D hoverSpring = new NocturnalMotion.Spring1D(0.0f);
        private float hostAlpha = 1.0f;

        PactButton(int x, int y, int w, int h, Component message, boolean primarySacrifice, OnPress onPress) {
            super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
            this.primarySacrifice = primarySacrifice;
        }

        void updateSpring(float dtSec, boolean lowMotion, float alpha) {
            this.hostAlpha = alpha;
            float target = (this.active && this.isHoveredOrFocused()) ? 1.0f : 0.0f;
            this.hoverSpring.step(target, dtSec, 28.0f, 0.86f, lowMotion);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            float ht = hoverSpring.pos();
            float a = Mth.clamp(hostAlpha, 0.0f, 1.0f);
            if (a <= 0.01f) {
                return;
            }
            int x0 = getX();
            int y0 = getY();
            int w = getWidth();
            int h = getHeight();

            int topBg;
            int botBg;
            int bdrTop;
            int bdrBot;
            int textBase;
            if (primarySacrifice) {
                topBg = GuiGeo.lerpColor(0xF23C121D, 0xF8571929, ht);
                botBg = GuiGeo.lerpColor(0xF6220810, 0xFA340C17, ht);
                bdrTop = GuiGeo.lerpColor(BRASS_MID, BRASS_HI, ht);
                bdrBot = GuiGeo.lerpColor(CARMINE_WAX, CARMINE_WAX_HI, ht);
                textBase = GuiGeo.lerpColor(TEXT_CHAMPAGNE, 0xFFFFFFFF, ht * 0.5f);
            } else {
                topBg = GuiGeo.lerpColor(0xEE141D33, 0xF41E2B4B, ht);
                botBg = GuiGeo.lerpColor(0xF40A0F1C, 0xF810182C, ht);
                bdrTop = GuiGeo.lerpColor(BRASS_DIM, BRASS_HI, ht);
                bdrBot = GuiGeo.lerpColor(0xFF4A3B22, BRASS_MID, ht);
                textBase = GuiGeo.lerpColor(0xFFD5D0DC, TEXT_CHAMPAGNE, ht);
            }

            GuiGeo geo = GuiGeo.begin(g);
            NocturnalMotion.drawMiteredChamferFill(geo, x0, y0, w, h, BTN_CHAMFER,
                    NocturnalMotion.withScaledAlpha(topBg, a),
                    NocturnalMotion.withScaledAlpha(botBg, a));
            NocturnalMotion.drawMiteredChamferRing(geo, x0, y0, w, h, BTN_CHAMFER, 0.95f,
                    NocturnalMotion.withScaledAlpha(bdrTop, a),
                    NocturnalMotion.withScaledAlpha(bdrBot, a));
            if (primarySacrifice || ht > 0.05f) {
                float inset = 1.9f;
                int innerCol = NocturnalMotion.withScaledAlpha(
                        primarySacrifice ? CARMINE_WAX_HI : BRASS_MID,
                        (primarySacrifice ? (0.34f + 0.30f * ht) : (0.36f * ht)) * a);
                NocturnalMotion.drawMiteredChamferRing(geo,
                        x0 + inset, y0 + inset, w - inset * 2.0f, h - inset * 2.0f,
                        NocturnalMotion.innerChamfer(BTN_CHAMFER, inset), 0.55f, innerCol);
            }
            geo.end();

            var font = Minecraft.getInstance().font;
            String label = truncateWithEllipsis(getMessage().getString(), Math.max(12, w - 10), font::width);
            int textCol = NocturnalMotion.withScaledAlpha(textBase, a);
            if (NocturnalMotion.isSafeTextAlpha(textCol)) {
                g.drawString(font, label, x0 + (w - font.width(label)) / 2, y0 + (h - 8) / 2, textCol, false);
            }
        }
    }
}
