package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.RoleFactionDisplay;
import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.game.sre.rest.ClientRestingPlayersState;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.FilterTab;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.TargetAccess;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Tier;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.mojang.authlib.GameProfile;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.GameMode;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREGameRoundEndComponent;
import io.wifi.starrailexpress.cca.SREGameTimeComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.client.gui.RoundTextRenderer;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.HMLModifiers;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.game.roles.neutral.pelican.PelicanManager;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import pro.fazeclan.river.stupid_express.constants.SEModifiers;
import pro.fazeclan.river.stupid_express.modifier.split_personality.cca.SplitPersonalityComponent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 午夜卧铺 · 列车乘员点名舱单（Passenger &amp; Crew Manifest）单一共享视图引擎。
 *
 * <p>同时承载第一阶段（按住 {@code Tab} 纯 HUD 速览）与第二阶段（点击左/右键原位无缝解锁光标交互）：
 * 共享同一 {@link RoleArchiveBackdrop}（左上角四段关节 3D 旋压黄铜台灯 + 丁达尔空气微尘）、同一滚动偏移、
 * 同一展开时钟与卡片阻尼悬停状态，实现从 HUD 速览到交互屏幕的 0 跳变、0 闪烁无缝切换。</p>
 */
@Environment(EnvType.CLIENT)
public final class ApplePassengerManifestView implements AutoCloseable {

    static final long OPEN_MS = 220L;
    static final long CLOSE_MS = 160L;
    static final long UNLOCK_PULSE_MS = 220L;
    static final long STAMP_SLAM_MS = 220L;
    static final long ROW_CASCADE_STEP_MS = 22L;
    static final long ROW_CASCADE_CAP_MS = 160L;
    public static final long POPOVER_OPEN_MS = 140L;
    public static final long POPOVER_CLOSE_MS = 100L;
    public static final float POPOVER_MIN_SCALE = 0.94f;
    public static final float TAB_SPRING_OMEGA = 30.0f;
    public static final float TAB_SPRING_ZETA = 0.88f;

    /**
     * Round 07 sliding Antique-Brass FilterTab indicator driven by <= 2ms sub-stepped {@link NocturnalMotion.Spring1D}.
     * Snaps directly on frame 0 / initial open so it NEVER slides in from (0, 0), and settles immediately under F6.
     */
    public static final class TabIndicatorState {
        private final NocturnalMotion.Spring1D xSpring = new NocturnalMotion.Spring1D(0.0f);
        private final NocturnalMotion.Spring1D wSpring = new NocturnalMotion.Spring1D(0.0f);
        private boolean initialized;

        public void reset() {
            initialized = false;
            xSpring.snap(0.0f);
            wSpring.snap(0.0f);
        }

        public void step(float targetX, float targetW, float dtSec, boolean lowMotion) {
            if (targetW <= 0.0f) {
                reset();
                return;
            }
            if (!initialized || lowMotion) {
                xSpring.snap(targetX);
                wSpring.snap(targetW);
                initialized = true;
                return;
            }
            xSpring.step(targetX, dtSec, TAB_SPRING_OMEGA, TAB_SPRING_ZETA, false);
            wSpring.step(targetW, dtSec, TAB_SPRING_OMEGA, TAB_SPRING_ZETA, false);
        }

        public float x() {
            return xSpring.value();
        }

        public float width() {
            return wSpring.value();
        }

        public boolean isInitialized() {
            return initialized;
        }
    }

    public static float evaluatePopoverAlpha(float presence01, boolean lowMotion) {
        float p = Mth.clamp(presence01, 0.0f, 1.0f);
        if (lowMotion) {
            return p >= 0.5f ? 1.0f : 0.0f;
        }
        return DecoArt.easeOutCubic(p);
    }

    public static float evaluatePopoverScale(float presence01, boolean lowMotion) {
        if (lowMotion) {
            return 1.0f;
        }
        float eased = DecoArt.easeOutCubic(Mth.clamp(presence01, 0.0f, 1.0f));
        return Mth.lerp(eased, POPOVER_MIN_SCALE, 1.0f);
    }

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final String MANIFEST_SUBTITLE = "STAR-NIGHT EXPRESS  \u00B7  PASSENGER & CREW MANIFEST";

    /** 响应式舱单整体与网格几何参数（纯数据记录，供单元测试直接断言 8/16/40 人及不同分辨率边界）。 */
    public record ManifestGeometry(
            boolean compact,
            int screenW,
            int screenH,
            int ledgerX,
            int ledgerY,
            int ledgerW,
            int ledgerH,
            int sheetX,
            int sheetY,
            int sheetW,
            int sheetH,
            int headerX,
            int headerY,
            int headerW,
            int headerH,
            int toolbarX,
            int toolbarY,
            int toolbarW,
            int toolbarH,
            int searchX,
            int searchY,
            int searchW,
            int searchH,
            int perfBtnX,
            int closeBtnX,
            int topBtnY,
            int perfBtnW,
            int closeBtnW,
            int topBtnH,
            int gridX,
            int gridY,
            int gridW,
            int gridH,
            int scrollbarX,
            int columns,
            int colGap,
            int rowGap,
            int cardW,
            int cardH,
            int footerY,
            int footerH
    ) {
        public int cardX(int index) {
            int col = index % Math.max(1, columns);
            return gridX + col * (cardW + colGap);
        }

        public int cardLocalY(int index) {
            int row = index / Math.max(1, columns);
            return row * (cardH + rowGap);
        }

        public int totalContentHeight(int itemCount) {
            if (itemCount <= 0) {
                return 0;
            }
            int rows = (itemCount + Math.max(1, columns) - 1) / Math.max(1, columns);
            return rows * cardH + Math.max(0, rows - 1) * rowGap;
        }

        public float maxScrollFor(int itemCount) {
            return Math.max(0.0f, totalContentHeight(itemCount) - gridH);
        }

        public boolean isInsideLedger(double mx, double my) {
            return mx >= ledgerX - 4 && mx <= ledgerX + ledgerW + 4
                    && my >= ledgerY - 12 && my <= ledgerY + ledgerH + 4;
        }
    }

    /** 单张乘员卧铺票卡内部子热区几何（纯函数求解，统一绘制与鼠标命中测试）。 */
    public record CardSubLayout(
            int cardX, int cardY, int cardW, int cardH,
            int faceX, int faceY, int faceSize,
            int nameX, int nameY, int nameMaxW,
            int pingX, int pingY, int pingW, int pingH,
            int possessX, int possessY, int possessW, int possessH,
            int rightX, int rightW,
            int roleChipX, int roleChipY, int roleChipW, int roleChipH,
            int modRowX, int modRowY, int modRowW, int modTagH
    ) {
    }

    /** 单个词条行李吊牌热区。 */
    public record TagBounds(int x, int y, int w, int h, @Nullable SREModifier modifier, int overflowExtraCount) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** 聚合后的单名乘员条目快照。 */
    public record PassengerEntry(
            UUID uuid,
            String name,
            PlayerSkin skin,
            int latencyMs,
            boolean self,
            boolean alive,
            boolean resting,
            boolean possessedTarget,
            boolean canPossess,
            TargetAccess access,
            @Nullable SRERole resolvedRole,
            int roleType,
            @Nullable RoleFactionDisplay factionDisplay,
            List<SREModifier> visibleModifiers,
            @Nullable Player clientEntity
    ) {
        public boolean roleVisible() {
            return access.primaryRoleVisible() && resolvedRole != null;
        }

        public boolean burgundyTicket() {
            return roleVisible() && RoleArchiveCatalog.isPullmanBurgundyTicket(resolvedRole);
        }
    }

    /** 实机自检/展示用覆盖场景数据。 */
    public record ShowcaseOverride(
            ViewerContext viewerContext,
            Tier globalTier,
            String countdownText,
            boolean timeFrozen,
            String modeAndMapLabel,
            List<PassengerEntry> entries
    ) {
    }

    public static final int POPOVER_MIN_X = 8;
    public static final int POPOVER_MIN_Y = 8;
    public static final int POPOVER_RIGHT_MARGIN = 8;
    public static final int POPOVER_BOTTOM_RESERVE = 32;

    /** 纯函数求解的 {@code +N} 词条展开浮层边界，严格钳制于 {@code [8, screenW - 8] x [8, screenH - 32]}。 */
    public record PopoverLayout(
            int x,
            int y,
            int width,
            int height,
            int pad,
            int headerBlockH,
            int rowH,
            int rowGap,
            int visibleRows,
            boolean placedBelow
    ) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }
    }

    public static PopoverLayout solvePopoverRect(
            int screenW,
            int screenH,
            int cardX,
            int cardY,
            int cardW,
            int cardH,
            int modCount
    ) {
        int safeCount = Math.max(1, modCount);
        int maxRight = Math.max(POPOVER_MIN_X + 64, screenW - POPOVER_RIGHT_MARGIN);
        int maxBottom = Math.max(POPOVER_MIN_Y + 48, screenH - POPOVER_BOTTOM_RESERVE);
        int maxAllowedW = Math.max(64, maxRight - POPOVER_MIN_X);
        int maxAllowedH = Math.max(48, maxBottom - POPOVER_MIN_Y);

        int width = Math.min(maxAllowedW, Math.min(168, Math.max(118, cardW - 12)));
        int pad = 7;
        int headerBlockH = 12;
        int rowH = 15;
        int rowGap = 3;
        int visibleRows = safeCount;
        int height = pad * 2 + headerBlockH + visibleRows * rowH + Math.max(0, visibleRows - 1) * rowGap;

        if (height > maxAllowedH) {
            pad = 5;
            headerBlockH = 11;
            rowH = 13;
            rowGap = 2;
            height = pad * 2 + headerBlockH + visibleRows * rowH + Math.max(0, visibleRows - 1) * rowGap;
        }
        if (height > maxAllowedH) {
            rowH = 11;
            rowGap = 2;
            int availForRows = Math.max(rowH, maxAllowedH - pad * 2 - headerBlockH);
            visibleRows = Math.max(1, Math.min(safeCount, (availForRows + rowGap) / (rowH + rowGap)));
            height = Math.min(maxAllowedH,
                    pad * 2 + headerBlockH + visibleRows * rowH + Math.max(0, visibleRows - 1) * rowGap);
        }

        int x = Mth.clamp(cardX + cardW - width, POPOVER_MIN_X, Math.max(POPOVER_MIN_X, maxRight - width));
        int preferBelow = cardY + cardH + 3;
        boolean placedBelow = (preferBelow >= POPOVER_MIN_Y) && (preferBelow + height <= maxBottom);
        int rawY = placedBelow ? preferBelow : (cardY - height - 3);
        int y = Mth.clamp(rawY, POPOVER_MIN_Y, Math.max(POPOVER_MIN_Y, maxBottom - height));
        return new PopoverLayout(x, y, width, height, pad, headerBlockH, rowH, rowGap, visibleRows, placedBelow);
    }

    /** 交互命中结果（供 {@link ApplePassengerManifestScreen} 精确分发左键动作）。 */
    public sealed interface HitTarget {
        record CloseButton() implements HitTarget {}
        record ToggleLightweightButton() implements HitTarget {}
        record LampSwitch() implements HitTarget {}
        record ClearSearchButton() implements HitTarget {}
        record SearchBoxArea() implements HitTarget {}
        record FilterTabChip(FilterTab tab) implements HitTarget {}
        record PrimaryRoleChip(PassengerEntry entry, SRERole role) implements HitTarget {}
        record ModifierBaggageTag(PassengerEntry entry, SREModifier modifier) implements HitTarget {}
        record OverflowModifiersTag(PassengerEntry entry) implements HitTarget {}
        record PossessButton(PassengerEntry entry) implements HitTarget {}
        record CardBody(PassengerEntry entry, int index) implements HitTarget {}
    }

    // ==================== 纯函数响应式几何求解 ====================

    public static ManifestGeometry solveGeometry(int screenW, int screenH, int candidateCount) {
        int safeW = Math.max(320, screenW);
        int safeH = Math.max(200, screenH);
        boolean compact = safeW <= 480 || safeH <= 280;
        float photoScale = RoleArchiveBackdrop.photoScale(safeW, safeH);

        int footerH = compact ? 14 : 17;
        int ledgerX;
        int ledgerY;
        int ledgerW;
        int ledgerH;

        if (compact) {
            ledgerX = 10;
            ledgerW = safeW - 20;
            ledgerY = 10;
            ledgerH = Math.max(146, safeH - ledgerY - footerH - 6);
        } else {
            int lampRight = Math.round(ArchiveLamp.baseOuterRightScreenX(safeW, safeH));
            int leftMargin = Math.max(lampRight + 20, Math.round(photoScale * 150.0f));
            int rightMargin = Math.max(18, Math.round(photoScale * 58.0f));
            int maxW = Math.min(860, safeW - leftMargin - rightMargin);
            ledgerW = Math.max(380, maxW);
            ledgerX = leftMargin + Math.max(0, (safeW - leftMargin - rightMargin - ledgerW) / 2);

            int topClearance = Math.max(15, Math.round(safeH * 0.044f));
            int availH = Math.max(170, safeH - topClearance - footerH - 8);
            ledgerH = Math.min(availH, Math.max(180, Math.round(availH * 0.94f)));
            ledgerY = topClearance + (availH - ledgerH) / 2;
        }

        int footerY = ledgerY + ledgerH + (compact ? 2 : 3);

        int sheetPadX = compact ? 5 : 9;
        int sheetPadTop = compact ? 6 : 9;
        int sheetPadBot = compact ? 6 : 9;
        int sheetX = ledgerX + sheetPadX;
        int sheetY = ledgerY + sheetPadTop;
        int sheetW = Math.max(240, ledgerW - sheetPadX * 2);
        int sheetH = Math.max(120, ledgerH - sheetPadTop - sheetPadBot);

        int innerPadX = compact ? 7 : 13;
        int headerX = sheetX + innerPadX;
        int headerY = sheetY + (compact ? 7 : 11);
        int headerW = Math.max(180, sheetW - innerPadX * 2);
        int headerH = compact ? 22 : 27;

        int topBtnH = compact ? 13 : 15;
        int topBtnY = headerY + 1;
        int closeBtnW = compact ? 18 : 20;
        int closeBtnX = headerX + headerW - closeBtnW;
        int perfBtnW = compact ? 62 : 76;
        int perfBtnX = closeBtnX - 4 - perfBtnW;

        int toolbarX = headerX;
        int toolbarY = headerY + headerH + (compact ? 3 : 5);
        int toolbarW = headerW;
        int toolbarH = compact ? 15 : 17;

        int searchW = Mth.clamp(Math.round(toolbarW * (compact ? 0.30f : 0.27f)), compact ? 84 : 112, 186);
        int searchH = toolbarH - 1;
        int searchX = toolbarX + toolbarW - searchW;
        int searchY = toolbarY;

        int gridX = headerX;
        int gridY = toolbarY + toolbarH + (compact ? 4 : 6);
        int gridW = Math.max(160, headerW - SCROLL_W - 5);
        int gridH = Math.max(56, sheetY + sheetH - (compact ? 6 : 10) - gridY);
        int scrollbarX = headerX + headerW - SCROLL_W;

        int columns;
        if (gridW < 300) {
            columns = 1;
        } else if (gridW >= 570 && candidateCount >= 9) {
            columns = 3;
        } else if (!compact && gridW >= 486 && candidateCount >= 19) {
            columns = 3;
        } else {
            columns = 2;
        }

        int colGap = compact ? 5 : (columns >= 3 ? 6 : 8);
        int rowGap = compact ? 4 : 5;
        int cardW = Math.max(120, (gridW - colGap * (columns - 1)) / columns);
        int cardH = compact ? 38 : (columns >= 3 && cardW < 185 ? 40 : 44);

        return new ManifestGeometry(
                compact, safeW, safeH,
                ledgerX, ledgerY, ledgerW, ledgerH,
                sheetX, sheetY, sheetW, sheetH,
                headerX, headerY, headerW, headerH,
                toolbarX, toolbarY, toolbarW, toolbarH,
                searchX, searchY, searchW, searchH,
                perfBtnX, closeBtnX, topBtnY, perfBtnW, closeBtnW, topBtnH,
                gridX, gridY, gridW, gridH, scrollbarX,
                columns, colGap, rowGap, cardW, cardH,
                footerY, footerH
        );
    }

    public static CardSubLayout solveCardSubLayout(int x, int y, int w, int h, boolean hasModifiersRow, boolean showPossessBtn) {
        boolean dense = w < 184 || h <= 39;
        int padX = dense ? 5 : 7;
        int faceSize = dense ? 18 : 22;
        int faceX = x + padX;
        int faceY = y + (h - faceSize) / 2;

        // 左联与右联以撕票虚线（约 45.5% 处）分界
        int splitX = x + Math.max(faceSize + padX + 46, Math.round(w * (dense ? 0.435f : 0.455f)));
        int pingW = 9;
        int pingH = 7;
        int pingX = splitX - pingW - (dense ? 4 : 5);
        int pingY = y + (dense ? 5 : 6);

        int nameX = faceX + faceSize + (dense ? 4 : 6);
        int nameY = y + (showPossessBtn ? (dense ? 5 : 6) : (h - 8) / 2 - 2);
        int nameMaxW = Math.max(24, pingX - 3 - nameX);

        int possessH = dense ? 11 : 12;
        int possessW = showPossessBtn ? Math.min(Math.max(30, splitX - 4 - nameX), dense ? 38 : 44) : 0;
        int possessX = nameX;
        int possessY = y + h - possessH - (dense ? 4 : 5);

        int rightX = splitX + (dense ? 4 : 6);
        int rightW = Math.max(36, (x + w - padX) - rightX);

        int roleChipH = hasModifiersRow ? (dense ? 14 : 16) : (dense ? 17 : 19);
        int roleChipY = hasModifiersRow ? (y + (dense ? 4 : 5)) : (y + (h - roleChipH) / 2);
        int modTagH = dense ? 12 : 13;
        int modRowY = y + h - modTagH - (dense ? 4 : 5);

        return new CardSubLayout(
                x, y, w, h,
                faceX, faceY, faceSize,
                nameX, nameY, nameMaxW,
                pingX, pingY, pingW, pingH,
                possessX, possessY, possessW, possessH,
                rightX, rightW,
                rightX, roleChipY, rightW, roleChipH,
                rightX, modRowY, rightW, modTagH
        );
    }

    /** 求解某张乘员卡上的词条行李吊牌水平排版（{@code <=2} 并排，{@code >=3} 前两枚 + {@code +N} 折叠吊牌，绝不越界）。 */
    public static List<TagBounds> solveModifierTagBounds(Font font, CardSubLayout sub, List<SREModifier> modifiers) {
        if (modifiers == null || modifiers.isEmpty() || sub.rightW() <= 16) {
            return List.of();
        }
        List<TagBounds> out = new ArrayList<>(3);
        int total = modifiers.size();
        boolean overflow = total >= 3;
        int directCount = overflow ? 2 : total;
        int extraCount = overflow ? (total - 2) : 0;

        int gap = 3;
        float rawScale = sub.cardW() < 184 ? 0.65f : 0.72f;
        float scale = (font != null && Minecraft.getInstance() != null && Minecraft.getInstance().getWindow() != null)
                ? TicketArt.crisp(rawScale)
                : rawScale;
        int plusW = 0;
        if (overflow) {
            int rawPlusW = 26;
            if (font != null) {
                Component plusLabel = Component.translatable("screen.habitrain_core.passenger_manifest.more_modifiers", extraCount);
                rawPlusW = Math.round(font.width(plusLabel) * scale) + 9;
            }
            plusW = Mth.clamp(rawPlusW, 20, Math.max(22, sub.modRowW() / 3));
        }

        int availForDirect = Math.max(20, sub.modRowW() - (overflow ? (plusW + gap) : 0) - gap * Math.max(0, directCount - 1));
        int maxEach = Math.max(18, availForDirect / Math.max(1, directCount));

        int cursorX = sub.modRowX();
        for (int i = 0; i < directCount; i++) {
            SREModifier mod = modifiers.get(i);
            int desiredW = maxEach;
            if (font != null) {
                Component modName = RoleUtils.getModifierName(mod);
                int textW = modName != null ? Math.round(font.width(modName) * scale) : 24;
                desiredW = Mth.clamp(textW + 15, Math.min(28, maxEach), maxEach);
            }
            if (i == directCount - 1 && !overflow && directCount == 1) {
                desiredW = Math.min(sub.modRowW(), Math.max(desiredW, Math.round(sub.modRowW() * 0.56f)));
            }
            out.add(new TagBounds(cursorX, sub.modRowY(), desiredW, sub.modTagH(), mod, 0));
            cursorX += desiredW + gap;
        }
        if (overflow) {
            int remW = Math.max(18, (sub.modRowX() + sub.modRowW()) - cursorX);
            int finalPlusW = Math.min(remW, Math.max(plusW, 20));
            out.add(new TagBounds(cursorX, sub.modRowY(), finalPlusW, sub.modTagH(), null, extraCount));
        }
        return out;
    }

    // ==================== 共享实例状态 ====================

    private final RoleArchiveBackdrop backdrop = new RoleArchiveBackdrop();

    private FilterTab activeFilter = FilterTab.ALL;
    private String searchQuery = "";
    private @Nullable UUID highlightedPlayerUuid;
    private int keyboardFocusIndex = -1;

    private final List<PassengerEntry> allEntries = new ArrayList<>();
    private final List<PassengerEntry> filteredEntries = new ArrayList<>();
    private final Map<FilterTab, Integer> filterCounts = new LinkedHashMap<>();
    private final int[] factionAliveCounts = new int[5]; // innocent, vigilante, neutral, neutral_killer, killer
    private int totalAliveCount;
    private int totalSpectatingCount;

    private Tier currentGlobalTier = Tier.SCOPED_VISIBLE;
    private @Nullable ViewerContext lastViewerContext;
    private String countdownText = "--:--";
    private boolean countdownFrozen;
    private String situationModeAndMap = "";

    private @Nullable ManifestGeometry geometry;
    private float scroll;
    private float targetScroll;
    private float maxScroll;
    private boolean draggingScrollbar;
    private double dragStartMouseY;
    private float dragStartScroll;

    // 动画时钟与阻尼状态
    private long openedAtMs = -1L;
    private long closingAtMs = -1L;
    private long unlockPulseAtMs = -1L;
    private long filterChangedAtMs = -1L;
    private long lastFrameMs = -1L;
    private float lastOverlayAlpha;
    private float interactiveBlend;
    private float clampHover;
    private float perfBtnHover;
    private float closeBtnHover;
    private final float[] filterTabHover = new float[FilterTab.values().length];
    private final Map<UUID, Float> cardHoverMap = new HashMap<>();
    private final Map<UUID, Float> roleChipHoverMap = new HashMap<>();
    private final Map<UUID, Float> possessHoverMap = new HashMap<>();
    private final Map<String, Float> modifierTagHoverMap = new HashMap<>();
    private final Map<UUID, Boolean> knownEliminatedState = new HashMap<>();
    private final Map<UUID, Long> eliminationStampAtMs = new HashMap<>();

    // +N 词条展开浮层状态（140ms ease-out 0.94->1.0 + 100ms 退场，F6 瞬时）
    private @Nullable UUID pinnedOverflowPlayerUuid;
    private @Nullable UUID hoveredOverflowPlayerUuid;
    private @Nullable UUID displayedPopoverUuid;
    private float popoverPresence;
    private int popoverX, popoverY, popoverW, popoverH;
    private final List<TagBounds> popoverTagBounds = new ArrayList<>();

    // 顶栏筛选耳片 Spring1D 滑动黄铜游标状态
    private final TabIndicatorState tabIndicator = new TabIndicatorState();

    // 顶栏筛选耳片缓存坐标
    private final int[] tabRectX = new int[FilterTab.values().length];
    private final int[] tabRectY = new int[FilterTab.values().length];
    private final int[] tabRectW = new int[FilterTab.values().length];
    private final int[] tabRectH = new int[FilterTab.values().length];

    // 悬停摘要 Tooltip 状态
    private @Nullable List<Component> pendingTooltipLines;
    private int pendingTooltipAccent = DecoArt.BRASS_BRIGHT;

    private boolean lightweight;
    private float motionScale = 1.0f;
    private @Nullable ShowcaseOverride showcaseOverride;

    // 按变更/按 Tick 刷新缓存与性能计数（S5-01）
    public record PerfStats(
            long refreshRequests,
            long fullRebuilds,
            long filterOnlyRebuilds,
            long cacheHits,
            long permissionClears,
            long renderFrames
    ) {}

    private boolean hasCachedData;
    private boolean filterOrSearchDirty = true;
    private @Nullable ShowcaseOverride cachedShowcaseOverride;
    private @Nullable UUID cachedPossessedUuid;
    private long lastEvaluatedTickEpoch = Long.MIN_VALUE;
    private long lastTelemetryTickEpoch = Long.MIN_VALUE;
    private long lastRosterFingerprint;
    private int lastCountdownSec = Integer.MIN_VALUE;
    private boolean lastCountdownPostRound;
    private @Nullable GameMode lastTelemetryGameMode;
    private @Nullable String lastTelemetryMapName;

    private long perfRefreshRequests;
    private long perfFullRebuilds;
    private long perfFilterOnlyRebuilds;
    private long perfCacheHits;
    private long perfPermissionClears;
    private long perfRenderFrames;

    public ApplePassengerManifestView() {
    }

    public PerfStats perfStats() {
        return new PerfStats(
                perfRefreshRequests,
                perfFullRebuilds,
                perfFilterOnlyRebuilds,
                perfCacheHits,
                perfPermissionClears,
                perfRenderFrames
        );
    }

    public void resetPerfStats() {
        perfRefreshRequests = 0L;
        perfFullRebuilds = 0L;
        perfFilterOnlyRebuilds = 0L;
        perfCacheHits = 0L;
        perfPermissionClears = 0L;
        perfRenderFrames = 0L;
    }

    public boolean hasCachedData() {
        return hasCachedData || !allEntries.isEmpty() || !filteredEntries.isEmpty();
    }

    public void invalidateRosterCache() {
        hasCachedData = false;
        filterOrSearchDirty = true;
        lastEvaluatedTickEpoch = Long.MIN_VALUE;
        lastTelemetryTickEpoch = Long.MIN_VALUE;
        lastRosterFingerprint = 0L;
    }

    public void clearCachedRoster() {
        allEntries.clear();
        filteredEntries.clear();
        filterCounts.clear();
        for (int i = 0; i < factionAliveCounts.length; i++) {
            factionAliveCounts[i] = 0;
        }
        totalAliveCount = 0;
        totalSpectatingCount = 0;
        currentGlobalTier = Tier.SCOPED_VISIBLE;
        lastViewerContext = null;
        cachedPossessedUuid = null;
        cachedShowcaseOverride = null;
        hasCachedData = false;
        filterOrSearchDirty = true;
        lastEvaluatedTickEpoch = Long.MIN_VALUE;
        lastTelemetryTickEpoch = Long.MIN_VALUE;
        lastRosterFingerprint = 0L;
        lastCountdownSec = Integer.MIN_VALUE;
        lastCountdownPostRound = false;
        lastTelemetryGameMode = null;
        lastTelemetryMapName = null;
        countdownText = "--:--";
        countdownFrozen = false;
        situationModeAndMap = "";
        pendingTooltipLines = null;
        pinnedOverflowPlayerUuid = null;
        hoveredOverflowPlayerUuid = null;
        displayedPopoverUuid = null;
        popoverPresence = 0.0f;
        keyboardFocusIndex = -1;
        knownEliminatedState.clear();
        eliminationStampAtMs.clear();
    }

    public void setShowcaseOverride(@Nullable ShowcaseOverride showcaseOverride) {
        if (this.showcaseOverride != showcaseOverride) {
            this.showcaseOverride = showcaseOverride;
            clearCachedRoster();
        } else {
            this.knownEliminatedState.clear();
            this.eliminationStampAtMs.clear();
            invalidateRosterCache();
        }
    }

    public @Nullable ShowcaseOverride showcaseOverride() {
        return showcaseOverride;
    }

    public FilterTab activeFilter() {
        return activeFilter;
    }

    public void setActiveFilter(FilterTab next, boolean playSound) {
        FilterTab sanitized = PassengerRoleVisibilityPolicy.sanitizeFilterTab(currentGlobalTier, next);
        if (sanitized != this.activeFilter) {
            this.activeFilter = sanitized;
            this.filterOrSearchDirty = true;
            this.targetScroll = 0.0f;
            this.filterChangedAtMs = Util.getMillis();
            this.pinnedOverflowPlayerUuid = null;
            this.keyboardFocusIndex = -1;
            backdrop.triggerCarriageShimmer();
            if (playSound) {
                ArchiveSounds.category();
            }
        }
    }

    public String searchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(@Nullable String query) {
        String normalized = query == null ? "" : query;
        if (!normalized.equals(this.searchQuery)) {
            this.searchQuery = normalized;
            this.filterOrSearchDirty = true;
            this.targetScroll = 0.0f;
            this.filterChangedAtMs = Util.getMillis();
            this.pinnedOverflowPlayerUuid = null;
            this.keyboardFocusIndex = -1;
        }
    }

    public void setHighlightedPlayerUuid(@Nullable UUID uuid) {
        this.highlightedPlayerUuid = uuid;
    }

    public @Nullable UUID highlightedPlayerUuid() {
        return highlightedPlayerUuid;
    }

    public int keyboardFocusIndex() {
        return keyboardFocusIndex;
    }

    public void setKeyboardFocusIndex(int index) {
        if (filteredEntries.isEmpty()) {
            this.keyboardFocusIndex = -1;
            return;
        }
        this.keyboardFocusIndex = Mth.clamp(index, 0, filteredEntries.size() - 1);
        ensureCardVisible(this.keyboardFocusIndex);
    }

    public @Nullable PassengerEntry focusedEntry() {
        if (keyboardFocusIndex >= 0 && keyboardFocusIndex < filteredEntries.size()) {
            return filteredEntries.get(keyboardFocusIndex);
        }
        return null;
    }

    public List<PassengerEntry> filteredEntries() {
        return filteredEntries;
    }

    public Tier currentGlobalTier() {
        return currentGlobalTier;
    }

    public float scroll() {
        return scroll;
    }

    public float targetScroll() {
        return targetScroll;
    }

    public float maxScroll() {
        return maxScroll;
    }

    public @Nullable ManifestGeometry geometry() {
        return geometry;
    }

    public boolean isClosing() {
        return closingAtMs >= 0L;
    }

    public boolean isOpened() {
        return openedAtMs >= 0L;
    }

    public float lastOverlayAlpha() {
        return lastOverlayAlpha;
    }

    /** 首次开启 HUD 速览或直接进入界面时启动开卷时钟（若已在展示或半途反悔松手重按则平滑衔接，绝不闪烁重置）。 */
    public void ensureOpened(boolean playSound) {
        long now = Util.getMillis();
        lightweight = ClientVisualPreferences.isLowMotionEnabled();
        boolean anim = !lightweight;
        if (openedAtMs < 0L) {
            openedAtMs = now;
            filterChangedAtMs = now;
            closingAtMs = -1L;
            tabIndicator.reset();
            popoverPresence = 0.0f;
            displayedPopoverUuid = null;
            backdrop.onScreenOpened(anim);
            if (playSound && anim) {
                ArchiveSounds.open();
            }
        } else if (closingAtMs >= 0L) {
            // 合卷途中重新按下 Tab：按当前剩余不透明度反推等效开卷时刻，实现零跳变反向展开
            float cur = Mth.clamp(lastOverlayAlpha, 0.05f, 1.0f);
            long equivElapsed = Math.round(cur * OPEN_MS);
            openedAtMs = now - equivElapsed;
            closingAtMs = -1L;
        }
    }

    /** 启动 160ms 合卷退场动效。 */
    public void beginClosing(boolean playSound) {
        if (openedAtMs < 0L) {
            return;
        }
        if (closingAtMs < 0L) {
            closingAtMs = Util.getMillis();
            pinnedOverflowPlayerUuid = null;
            hoveredOverflowPlayerUuid = null;
            draggingScrollbar = false;
            if (playSound && !lightweight) {
                ArchiveSounds.close();
            }
        }
    }

    /**
     * HUD 速览态点左/右键无缝升级至交互态：不重播 {@link #OPEN_MS}，原位保留当前展开度、滚动位置与 3D 台灯朝向，
     * 仅触发一次 {@link #UNLOCK_PULSE_MS} 顶部五阶黄铜大夹扣咬合与边框暖金流光确认脉冲。
     */
    public void triggerUnlockPulse() {
        long now = Util.getMillis();
        if (openedAtMs < 0L) {
            openedAtMs = now - OPEN_MS;
            filterChangedAtMs = now - ROW_CASCADE_CAP_MS;
            backdrop.onScreenOpened(false);
        }
        closingAtMs = -1L;
        unlockPulseAtMs = now;
        backdrop.triggerCarriageShimmer();
    }

    public boolean isCloseAnimationFinished(long nowMs) {
        if (openedAtMs < 0L) {
            return true;
        }
        if (closingAtMs < 0L) {
            return false;
        }
        if (!isAnimated() && !LightMotion.enabled()) {
            return true;
        }
        return (nowMs - closingAtMs) >= CLOSE_MS;
    }

    public void resetSessionState() {
        openedAtMs = -1L;
        closingAtMs = -1L;
        unlockPulseAtMs = -1L;
        filterChangedAtMs = -1L;
        lastFrameMs = -1L;
        lastOverlayAlpha = 0.0f;
        interactiveBlend = 0.0f;
        scroll = 0.0f;
        targetScroll = 0.0f;
        maxScroll = 0.0f;
        draggingScrollbar = false;
        activeFilter = FilterTab.ALL;
        searchQuery = "";
        highlightedPlayerUuid = null;
        pinnedOverflowPlayerUuid = null;
        hoveredOverflowPlayerUuid = null;
        displayedPopoverUuid = null;
        popoverPresence = 0.0f;
        tabIndicator.reset();
        keyboardFocusIndex = -1;
        geometry = null;
        pendingTooltipLines = null;
        popoverTagBounds.clear();
        clearCachedRoster();
        cardHoverMap.clear();
        roleChipHoverMap.clear();
        possessHoverMap.clear();
        modifierTagHoverMap.clear();
        knownEliminatedState.clear();
        eliminationStampAtMs.clear();
    }

    public void scrollByWheel(double wheelDeltaY) {
        if (maxScroll <= 0.5f) {
            return;
        }
        int step = geometry != null ? Math.max(26, (geometry.cardH() + geometry.rowGap())) : 42;
        targetScroll = Mth.clamp(targetScroll - (float) wheelDeltaY * step * 0.95f, 0.0f, maxScroll);
        if (!isAnimated()) {
            scroll = targetScroll;
        }
    }

    private void ensureCardVisible(int index) {
        if (geometry == null || index < 0 || index >= filteredEntries.size()) {
            return;
        }
        int top = geometry.cardLocalY(index);
        int bottom = top + geometry.cardH();
        if (top < targetScroll) {
            targetScroll = top;
        } else if (bottom > targetScroll + geometry.gridH()) {
            targetScroll = bottom - geometry.gridH();
        }
        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        if (!isAnimated()) {
            scroll = targetScroll;
        }
    }

    private boolean isAnimated() {
        return !lightweight && motionScale > 0.01f;
    }

    // ==================== 实时数据聚合与权限过滤 ====================

    public void refreshData(Minecraft mc, ViewerContext viewer) {
        refreshDataIfNeeded(mc, viewer, PassengerManifestController.clientTickEpoch());
    }

    public void refreshDataIfNeeded(@Nullable Minecraft mc, @Nullable ViewerContext viewer, long tickEpoch) {
        perfRefreshRequests++;
        boolean showcaseMode = showcaseOverride != null;
        boolean showcaseChanged = showcaseOverride != cachedShowcaseOverride;
        UUID possessedUuid = resolvePossessedUuid(mc);
        boolean sameTick = (tickEpoch == lastEvaluatedTickEpoch);

        boolean liveFingerprintChanged = false;
        long liveFingerprint = lastRosterFingerprint;
        if (!showcaseMode && hasCachedData && !sameTick && !showcaseChanged
                && Objects.equals(lastViewerContext, viewer)
                && Objects.equals(cachedPossessedUuid, possessedUuid)
                && PassengerRoleVisibilityPolicy.shouldTakeOverTab(viewer)) {
            Tier tier = PassengerRoleVisibilityPolicy.evaluateGlobalTier(viewer);
            liveFingerprint = computeLiveRosterFingerprint(mc, viewer, tier, possessedUuid);
            liveFingerprintChanged = (liveFingerprint != lastRosterFingerprint);
        }

        PassengerManifestCachePolicy.Decision decision = PassengerManifestCachePolicy.decide(
                hasCachedData,
                showcaseMode,
                showcaseChanged,
                lastViewerContext,
                viewer,
                cachedPossessedUuid,
                possessedUuid,
                lastEvaluatedTickEpoch,
                tickEpoch,
                liveFingerprintChanged,
                filterOrSearchDirty
        );

        switch (decision.action()) {
            case CLEAR_ONLY -> {
                perfPermissionClears++;
                clearCachedRoster();
            }
            case CLEAR_AND_REBUILD -> {
                if (decision.permissionRevokedOrDowngraded()) {
                    perfPermissionClears++;
                }
                clearCachedRoster();
                rebuildFullRoster(mc, viewer, possessedUuid, tickEpoch, false, 0L);
            }
            case FULL_REBUILD -> rebuildFullRoster(mc, viewer, possessedUuid, tickEpoch,
                    liveFingerprintChanged, liveFingerprint);
            case REFILTER_ONLY -> {
                perfFilterOnlyRebuilds++;
                if (!showcaseMode && tickEpoch != lastTelemetryTickEpoch) {
                    refreshSituationTelemetry(mc);
                    lastTelemetryTickEpoch = tickEpoch;
                }
                reapplyFilterAndSearch();
                lastEvaluatedTickEpoch = tickEpoch;
                filterOrSearchDirty = false;
            }
            case NONE -> {
                perfCacheHits++;
                if (!showcaseMode && tickEpoch != lastTelemetryTickEpoch) {
                    refreshSituationTelemetry(mc);
                    lastTelemetryTickEpoch = tickEpoch;
                }
                lastEvaluatedTickEpoch = tickEpoch;
            }
        }
    }

    private static @Nullable UUID resolvePossessedUuid(@Nullable Minecraft mc) {
        if (mc == null || mc.player == null) {
            return null;
        }
        Entity cam = mc.getCameraEntity();
        return (cam != null && cam != mc.player) ? cam.getUUID() : null;
    }

    private void rebuildFullRoster(@Nullable Minecraft mc,
                                   @Nullable ViewerContext viewer,
                                   @Nullable UUID possessedUuid,
                                   long tickEpoch,
                                   boolean hasPrecomputedFingerprint,
                                   long precomputedFingerprint) {
        perfFullRebuilds++;
        this.lastViewerContext = viewer;
        this.cachedPossessedUuid = possessedUuid;
        this.cachedShowcaseOverride = showcaseOverride;
        allEntries.clear();
        filteredEntries.clear();
        for (int i = 0; i < factionAliveCounts.length; i++) {
            factionAliveCounts[i] = 0;
        }
        totalAliveCount = 0;
        totalSpectatingCount = 0;

        long now = Util.getMillis();

        if (showcaseOverride != null) {
            this.lastViewerContext = showcaseOverride.viewerContext();
            this.currentGlobalTier = showcaseOverride.globalTier();
            this.countdownText = showcaseOverride.countdownText();
            this.countdownFrozen = showcaseOverride.timeFrozen();
            this.situationModeAndMap = showcaseOverride.modeAndMapLabel();
            allEntries.addAll(showcaseOverride.entries());
            this.lastRosterFingerprint = 0L;
        } else {
            this.currentGlobalTier = PassengerRoleVisibilityPolicy.evaluateGlobalTier(viewer);
            refreshSituationTelemetry(mc);
            lastTelemetryTickEpoch = tickEpoch;
            collectLivePassengers(mc, viewer, this.currentGlobalTier);
            this.lastRosterFingerprint = hasPrecomputedFingerprint
                    ? precomputedFingerprint
                    : computeLiveRosterFingerprint(mc, viewer, this.currentGlobalTier, possessedUuid);
        }

        // 防侧信道锁死：一旦不再具备全局明牌权限，立即回退任何阵营/词条敏感筛选耳片
        this.activeFilter = PassengerRoleVisibilityPolicy.sanitizeFilterTab(currentGlobalTier, this.activeFilter);

        // 实时淘汰落章监测 + 统计汇总
        boolean trackLiveDeaths = openedAtMs >= 0L && (now - openedAtMs) > 80L;
        for (PassengerEntry e : allEntries) {
            if (e.alive()) {
                totalAliveCount++;
                if (currentGlobalTier == Tier.FULL_MANIFEST_VISIBLE && e.resolvedRole() != null) {
                    int bucket = factionBucketIndex(e.roleType());
                    if (bucket >= 0 && bucket < factionAliveCounts.length) {
                        factionAliveCounts[bucket]++;
                    }
                }
            } else {
                totalSpectatingCount++;
            }

            Boolean wasEliminated = knownEliminatedState.put(e.uuid(), !e.alive());
            if (trackLiveDeaths && Boolean.FALSE.equals(wasEliminated) && !e.alive()) {
                eliminationStampAtMs.put(e.uuid(), now);
                ArchiveSounds.stamp();
            }
        }

        reapplyFilterAndSearch();
        this.hasCachedData = true;
        this.filterOrSearchDirty = false;
        this.lastEvaluatedTickEpoch = tickEpoch;
    }

    private void reapplyFilterAndSearch() {
        filteredEntries.clear();
        this.activeFilter = PassengerRoleVisibilityPolicy.sanitizeFilterTab(currentGlobalTier, this.activeFilter);
        for (FilterTab tab : FilterTab.values()) {
            filterCounts.put(tab, 0);
        }
        List<FilterTab> visibleTabs = PassengerRoleVisibilityPolicy.visibleFilterTabs(currentGlobalTier);
        for (PassengerEntry entry : allEntries) {
            if (!matchesSearchSanitized(entry)) {
                continue;
            }
            for (FilterTab tab : visibleTabs) {
                if (matchesFilterTab(entry, tab)) {
                    filterCounts.merge(tab, 1, Integer::sum);
                }
            }
            if (matchesFilterTab(entry, activeFilter)) {
                filteredEntries.add(entry);
            }
        }
        if (keyboardFocusIndex >= filteredEntries.size()) {
            keyboardFocusIndex = filteredEntries.isEmpty() ? -1 : filteredEntries.size() - 1;
        }
    }

    private long computeLiveRosterFingerprint(@Nullable Minecraft mc,
                                              @Nullable ViewerContext viewer,
                                              Tier globalTier,
                                              @Nullable UUID possessedUuid) {
        if (mc == null || mc.player == null || viewer == null) {
            return 0L;
        }
        long hash = 0x9E3779B97F4A7C15L;
        hash = mixHash(hash, globalTier.ordinal());
        hash = mixHash(hash, possessedUuid != null ? possessedUuid.hashCode() : 0L);

        SREGameWorldComponent gameComp = RoleClient.game();
        WorldModifierComponent modComp = RoleClient.modifiers();
        Map<UUID, HashSet<SREModifier>> allMods = modComp != null ? modComp.getModifiers() : null;
        UUID selfUuid = mc.player.getUUID();
        boolean selfResting = EliminatedRestPromptState.isResting();

        ClientPacketListener conn = mc.getConnection();
        Collection<PlayerInfo> source = null;
        if (conn != null) {
            Collection<PlayerInfo> listed = conn.getListedOnlinePlayers();
            source = (listed != null && !listed.isEmpty()) ? listed : conn.getOnlinePlayers();
        }

        boolean selfSeen = false;
        int count = 0;
        if (source != null) {
            for (PlayerInfo info : source) {
                if (info == null || info.getProfile() == null || info.getProfile().getId() == null) {
                    continue;
                }
                UUID uuid = info.getProfile().getId();
                if (uuid.equals(selfUuid)) {
                    selfSeen = true;
                }
                count++;
                hash = mixPlayerFingerprint(hash, mc, viewer, globalTier, gameComp, modComp, allMods,
                        uuid, info, selfUuid, selfResting);
            }
        }
        if (!selfSeen) {
            count++;
            hash = mixPlayerFingerprint(hash, mc, viewer, globalTier, gameComp, modComp, allMods,
                    selfUuid, null, selfUuid, selfResting);
        }
        hash = mixHash(hash, count);
        if (!viewer.gameRunning() && RoundTextRenderer.endTime > 0) {
            hash = mixHash(hash, RoundTextRenderer.lastRole.size());
        }
        return hash;
    }

    private static long mixPlayerFingerprint(long hash,
                                             Minecraft mc,
                                             ViewerContext viewer,
                                             Tier globalTier,
                                             @Nullable SREGameWorldComponent gameComp,
                                             @Nullable WorldModifierComponent modComp,
                                             @Nullable Map<UUID, HashSet<SREModifier>> allMods,
                                             UUID uuid,
                                             @Nullable PlayerInfo info,
                                             UUID selfUuid,
                                             boolean selfResting) {
        boolean isSelf = uuid.equals(selfUuid);
        Player entity = mc.level != null ? mc.level.getPlayerByUUID(uuid) : (isSelf ? mc.player : null);
        boolean resting = ClientRestingPlayersState.isResting(uuid) || (isSelf && selfResting);
        boolean alive = resolvePassengerAliveState(
                uuid, isSelf, resting, info, entity, modComp, viewer.gameRunning(), Map.of());

        SRERole rawRole = gameComp != null ? gameComp.getRole(uuid) : null;
        if (rawRole == null && !viewer.gameRunning() && RoundTextRenderer.endTime > 0) {
            rawRole = RoundTextRenderer.lastRole.get(uuid);
        }
        String name = info != null && info.getProfile() != null ? info.getProfile().getName()
                : (entity != null ? entity.getGameProfile().getName() : null);
        PlayerSkin skin = info != null ? info.getSkin() : null;
        int latency = info != null ? Math.max(0, info.getLatency()) : 0;

        long playerHash = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits();
        playerHash = mixHash(playerHash, name != null ? name.hashCode() : 0L);
        playerHash = mixHash(playerHash, skin != null ? System.identityHashCode(skin.texture()) : 0L);
        playerHash = mixHash(playerHash, latency);
        playerHash = mixHash(playerHash, (alive ? 1L : 0L) | (resting ? 2L : 0L));
        playerHash = mixHash(playerHash, System.identityHashCode(rawRole));
        playerHash = mixHash(playerHash, System.identityHashCode(entity));

        if (allMods != null) {
            HashSet<SREModifier> playerMods = allMods.get(uuid);
            if (playerMods != null && !playerMods.isEmpty()) {
                long modXor = playerMods.size();
                for (SREModifier mod : playerMods) {
                    if (mod != null) {
                        modXor ^= (System.identityHashCode(mod) * 0x9E3779B97F4A7C15L);
                    }
                }
                playerHash = mixHash(playerHash, modXor);
            }
        }
        // Order-independent combine so non-deterministic PlayerInfo collection iteration never causes false rebuilds
        return hash + Long.rotateLeft(playerHash * 0xBF58476D1CE4E5B9L, 17);
    }

    private static long mixHash(long h, long value) {
        h ^= value + 0x9E3779B97F4A7C15L + (h << 6) + (h >>> 2);
        return h;
    }

    private void refreshSituationTelemetry(@Nullable Minecraft mc) {
        if (mc == null || mc.level == null) {
            countdownText = "--:--";
            countdownFrozen = false;
            situationModeAndMap = "";
            lastCountdownSec = Integer.MIN_VALUE;
            lastCountdownPostRound = false;
            lastTelemetryGameMode = null;
            lastTelemetryMapName = null;
            return;
        }
        SREGameWorldComponent game = RoleClient.game();
        if (game != null && game.isRunning()) {
            try {
                SREGameTimeComponent timeComp = SREGameTimeComponent.KEY.get(mc.level);
                if (timeComp != null) {
                    int totalSec = Math.max(0, timeComp.getTime() / 20);
                    boolean frozen = timeComp.isTimeFrozen();
                    if (totalSec != lastCountdownSec || lastCountdownPostRound) {
                        lastCountdownSec = totalSec;
                        lastCountdownPostRound = false;
                        countdownText = String.format(Locale.ROOT, "%02d:%02d", totalSec / 60, totalSec % 60);
                    }
                    countdownFrozen = frozen;
                }
            } catch (Throwable ignored) {
            }
        } else if (RoundTextRenderer.endTime > 0) {
            if (!lastCountdownPostRound) {
                lastCountdownPostRound = true;
                lastCountdownSec = Integer.MIN_VALUE;
                countdownText = Component.translatable("screen.habitrain_core.passenger_manifest.post_round").getString();
            }
            countdownFrozen = false;
        } else if (lastCountdownSec != Integer.MIN_VALUE || lastCountdownPostRound) {
            lastCountdownSec = Integer.MIN_VALUE;
            lastCountdownPostRound = false;
            countdownText = "--:--";
            countdownFrozen = false;
        }

        GameMode gm = game != null ? game.getGameMode() : null;
        String mapName = RoleClient.mapNameOr("");
        if (gm != lastTelemetryGameMode || !Objects.equals(mapName, lastTelemetryMapName)) {
            lastTelemetryGameMode = gm;
            lastTelemetryMapName = mapName;
            String modeLabel = "";
            if (gm != null && gm.identifier != null) {
                String path = gm.identifier.getPath();
                String key = "gamemode.starrailexpress." + path;
                Component tr = Component.translatable(key);
                modeLabel = tr.getString().equals(key)
                        ? OptionVoteTexts.modeLabel(gm.identifier.toString()).getString()
                        : tr.getString();
            }
            String displayMap = mapName.isEmpty()
                    ? ""
                    : OptionVoteTexts.candidateLabel(mapName, mapName).getString();
            if (!modeLabel.isEmpty() && !displayMap.isEmpty()) {
                situationModeAndMap = modeLabel + " \u00B7 " + displayMap;
            } else {
                situationModeAndMap = !displayMap.isEmpty() ? displayMap : modeLabel;
            }
        }
    }

    private void collectLivePassengers(Minecraft mc, @Nullable ViewerContext viewer, Tier globalTier) {
        if (mc == null || mc.player == null || viewer == null) {
            return;
        }
        ClientPacketListener conn = mc.getConnection();
        Map<UUID, PlayerInfo> infoMap = new LinkedHashMap<>();
        if (conn != null) {
            Collection<PlayerInfo> listed = conn.getListedOnlinePlayers();
            Collection<PlayerInfo> source = (listed != null && !listed.isEmpty()) ? listed : conn.getOnlinePlayers();
            if (source != null) {
                for (PlayerInfo info : source) {
                    if (info != null && info.getProfile() != null && info.getProfile().getId() != null) {
                        infoMap.put(info.getProfile().getId(), info);
                    }
                }
            }
        }

        // 赛后结算快照死亡状态查询表（对局运行中按住 Tab 会令 RoundTextRenderer.endTime == 2，严禁在局内读取旧局快照）
        Map<UUID, Boolean> roundEndDeadMap = new HashMap<>();
        if (mc.level != null && !viewer.gameRunning() && RoundTextRenderer.endTime > 0) {
            try {
                SREGameRoundEndComponent endComp = SREGameRoundEndComponent.KEY.get(mc.level);
                if (endComp != null && endComp.players != null) {
                    for (SREGameRoundEndComponent.RoundEndData data : endComp.players) {
                        if (data != null && data.player() != null && data.player().getId() != null) {
                            roundEndDeadMap.put(data.player().getId(), data.wasDead());
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        UUID selfUuid = mc.player.getUUID();
        Entity cam = mc.getCameraEntity();
        UUID possessedUuid = (cam != null && cam != mc.player) ? cam.getUUID() : null;

        SREGameWorldComponent gameComp = RoleClient.game();
        WorldModifierComponent modComp = RoleClient.modifiers();

        List<UUID> candidateIds = new ArrayList<>(infoMap.keySet());
        if (!infoMap.containsKey(selfUuid)) {
            candidateIds.addFirst(selfUuid);
        }

        List<PassengerEntry> unsorted = new ArrayList<>(candidateIds.size());
        for (UUID uuid : candidateIds) {
            PlayerInfo info = infoMap.get(uuid);
            Player entity = mc.level != null ? mc.level.getPlayerByUUID(uuid) : (uuid.equals(selfUuid) ? mc.player : null);
            boolean isSelf = uuid.equals(selfUuid);

            String playerName;
            if (info != null && info.getProfile() != null && info.getProfile().getName() != null) {
                playerName = info.getProfile().getName();
            } else if (entity != null) {
                playerName = entity.getGameProfile().getName();
            } else {
                playerName = uuid.toString().substring(0, 8);
            }

            PlayerSkin skin;
            if (info != null) {
                skin = info.getSkin();
            } else if (entity != null) {
                GameProfile prof = entity.getGameProfile();
                skin = prof != null ? DefaultPlayerSkin.get(prof) : DefaultPlayerSkin.get(uuid);
            } else {
                skin = DefaultPlayerSkin.get(uuid);
            }

            int latency = info != null ? Math.max(0, info.getLatency()) : 0;
            boolean resting = ClientRestingPlayersState.isResting(uuid)
                    || (isSelf && EliminatedRestPromptState.isResting());

            boolean alive = resolvePassengerAliveState(
                    uuid, isSelf, resting, info, entity, modComp, viewer.gameRunning(), roundEndDeadMap);

            SRERole rawRole = null;
            if (gameComp != null) {
                rawRole = gameComp.getRole(uuid);
            }
            if (rawRole == null && !viewer.gameRunning() && RoundTextRenderer.endTime > 0) {
                rawRole = RoundTextRenderer.lastRole.get(uuid);
            }
            SRERole resolvedRole = rawRole != null ? SreRoleResolver.resolveOrOriginal(rawRole) : null;
            boolean targetIsKillerTeam = resolvedRole != null && gameComp != null && gameComp.isKillerTeamRole(resolvedRole);

            TargetAccess access = PassengerRoleVisibilityPolicy.evaluateTargetAccess(
                    viewer, globalTier, uuid, targetIsKillerTeam);

            SRERole exposedRole = access.primaryRoleVisible() ? resolvedRole : null;
            int roleType = exposedRole != null ? PlayerRoleWeightManager.getRoleType(exposedRole) : 0;
            RoleFactionDisplay faction = exposedRole != null ? RoleFactionDisplay.classify(exposedRole) : null;

            List<SREModifier> visibleMods = List.of();
            if (modComp != null && (access.allModifiersVisible() || access.displayableModifiersVisible())) {
                HashSet<SREModifier> playerMods = modComp.getModifiers().get(uuid);
                if (playerMods != null && !playerMods.isEmpty()) {
                    List<SREModifier> collected = new ArrayList<>(playerMods.size());
                    for (SREModifier mod : HMLModifiers.MODIFIERS) {
                        if (mod != null && playerMods.contains(mod)) {
                            boolean hidden = WorldModifierComponent.isHiddenModifier(mod);
                            if (access.canSeeModifier(hidden)) {
                                collected.add(mod);
                            }
                        }
                    }
                    if (!collected.isEmpty()) {
                        visibleMods = List.copyOf(collected);
                    }
                }
            }

            boolean canPossess = PassengerRoleVisibilityPolicy.canPossessTarget(viewer, uuid, alive);
            boolean isPossessed = possessedUuid != null && possessedUuid.equals(uuid);

            unsorted.add(new PassengerEntry(
                    uuid, playerName, skin, latency,
                    isSelf, alive, resting, isPossessed, canPossess,
                    access, exposedRole, roleType, faction,
                    visibleMods, entity
            ));
        }

        unsorted.sort(Comparator
                .comparing((PassengerEntry e) -> !e.self())
                .thenComparing(e -> !e.possessedTarget())
                .thenComparing(e -> !e.alive())
                .thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));
        allEntries.addAll(unsorted);
    }

    private static boolean resolvePassengerAliveState(UUID uuid,
                                                      boolean isSelf,
                                                      boolean resting,
                                                      @Nullable PlayerInfo info,
                                                      @Nullable Player entity,
                                                      @Nullable WorldModifierComponent modComp,
                                                      boolean gameRunning,
                                                      Map<UUID, Boolean> roundEndDeadMap) {
        if (resting) {
            return false;
        }
        Boolean roundEndWasDead = roundEndDeadMap.get(uuid);
        if (!gameRunning && roundEndWasDead != null) {
            return !roundEndWasDead;
        }
        // 被鹈鹕吞入腹中的待释放玩家虽处于客户端旁观，但在对局规则上仍属存活态
        if (entity != null && PelicanManager.isStashed(entity)) {
            return true;
        }
        // 双重人格：使用 getNullable 只读判定共享躯体是否仍存活
        if (modComp != null && modComp.isModifier(uuid, SEModifiers.SPLIT_PERSONALITY) && entity != null) {
            SplitPersonalityComponent sp = SplitPersonalityComponent.KEY.getNullable(entity);
            if (sp != null) {
                return !sp.isDeath();
            }
        }
        if (entity != null) {
            return !entity.isSpectator() && !entity.isCreative();
        }
        if (info != null) {
            GameType gm = info.getGameMode();
            return gm != GameType.SPECTATOR && gm != GameType.CREATIVE;
        }
        return !isSelf;
    }

    private boolean matchesSearchSanitized(PassengerEntry entry) {
        if (searchQuery.isBlank()) {
            return true;
        }
        String roleName = null;
        String roleId = null;
        String factionName = null;
        if (entry.roleVisible() && entry.resolvedRole() != null) {
            roleName = RoleUtils.getRoleName(entry.resolvedRole()).getString();
            ResourceLocation id = entry.resolvedRole().identifier();
            roleId = id != null ? id.toString() : null;
            if (entry.factionDisplay() != null) {
                factionName = Component.translatable(entry.factionDisplay().translationKey()).getString();
            }
        }
        List<String> modTexts = null;
        if (!entry.visibleModifiers().isEmpty()) {
            modTexts = new ArrayList<>(entry.visibleModifiers().size() * 2);
            for (SREModifier m : entry.visibleModifiers()) {
                Component mn = RoleUtils.getModifierName(m);
                if (mn != null) {
                    modTexts.add(mn.getString());
                }
                if (m.identifier() != null) {
                    modTexts.add(m.identifier().toString());
                }
            }
        }
        return PassengerRoleVisibilityPolicy.matchesManifestSearch(
                searchQuery,
                entry.name(),
                entry.uuid().toString(),
                entry.access(),
                roleName,
                roleId,
                factionName,
                modTexts,
                PinYinUtils::contains
        );
    }

    private static boolean matchesFilterTab(PassengerEntry entry, FilterTab tab) {
        return switch (tab) {
            case ALL -> true;
            case ALIVE -> entry.alive();
            case ELIMINATED -> !entry.alive();
            case INNOCENT -> entry.roleVisible() && RoleArchiveCatalog.isInnocentType(entry.roleType());
            case VIGILANTE -> entry.roleVisible() && entry.roleType() == 5;
            case NEUTRAL -> entry.roleVisible() && (entry.roleType() == 2 || entry.roleType() == 3);
            case KILLER -> entry.roleVisible() && entry.roleType() == 4;
            case MODIFIED -> !entry.visibleModifiers().isEmpty();
        };
    }

    private static int factionBucketIndex(int roleType) {
        return switch (roleType) {
            case 0, 1 -> 0; // innocent
            case 5 -> 1;    // vigilante
            case 2 -> 2;    // neutral
            case 3 -> 3;    // neutral_killer
            case 4 -> 4;    // killer
            default -> 0;
        };
    }

    // ==================== 核心渲染管线（Stage 1 HUD 与 Stage 2 Screen 完全共用） ====================

    public void render(GuiGraphics g,
                       Minecraft mc,
                       int screenW,
                       int screenH,
                       int mouseX,
                       int mouseY,
                       boolean interactiveMode,
                       @Nullable Runnable searchBoxWidgetRenderer) {
        if (mc == null || openedAtMs < 0L) {
            return;
        }
        perfRenderFrames++;
        Font font = mc.font;
        long now = Util.getMillis();
        lightweight = ClientVisualPreferences.isLowMotionEnabled();
        motionScale = lightweight ? 0.0f : mc.options.screenEffectScale().get().floatValue();
        boolean anim = isAnimated();

        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        lastFrameMs = now;
        long elapsedOpen = Math.max(0L, now - openedAtMs);
        float timeSec = elapsedOpen / 1000.0f;

        boolean light = lightweight && !LightMotion.disabled();
        float openProgress = light ? LightMotion.enter(elapsedOpen, 185) : anim ? DecoArt.easeOutCubic(DecoArt.window(elapsedOpen, 0L, OPEN_MS)) : 1.0f;
        float closeProgress = 0.0f;
        if (closingAtMs >= 0L) {
            closeProgress = light ? LightMotion.enter(now - closingAtMs, CLOSE_MS)
                    : anim ? DecoArt.easeInCubic(DecoArt.window(now - closingAtMs, 0L, CLOSE_MS)) : 1.0f;
        }
        float overlay = Mth.clamp(openProgress * (1.0f - closeProgress), 0.0f, 1.0f);
        lastOverlayAlpha = overlay;
        if (overlay <= 0.005f) {
            return;
        }

        float targetInteractive = interactiveMode ? 1.0f : 0.0f;
        interactiveBlend = anim
                ? DecoArt.approach(interactiveBlend, targetInteractive, dt, 14.0f)
                : targetInteractive;

        float unlockPulse = 0.0f;
        if (unlockPulseAtMs >= 0L) {
            float u = DecoArt.window(now, unlockPulseAtMs, UNLOCK_PULSE_MS);
            if (u < 1.0f && anim) {
                unlockPulse = DecoArt.bump(u);
            } else {
                unlockPulseAtMs = -1L;
            }
        }

        // 求解响应式几何并更新平滑惯性滚动
        geometry = solveGeometry(screenW, screenH, Math.max(allEntries.size(), filteredEntries.size()));
        maxScroll = geometry.maxScrollFor(filteredEntries.size());
        targetScroll = Mth.clamp(targetScroll, 0.0f, maxScroll);
        scroll = anim ? DecoArt.approach(scroll, targetScroll, dt, 16.0f) : targetScroll;

        boolean liveHover = interactiveMode && closingAtMs < 0L;
        int hmx = liveHover ? mouseX : -10000;
        int hmy = liveHover ? mouseY : -10000;

        // 计算 3D 黄铜台灯瞄准点：HUD 速览态朝向舱单阅读中心并随玩家视角轻微惯性微摆；交互态平滑追随鼠标指针
        int lampAimX;
        int lampAimY;
        if (interactiveMode) {
            lampAimX = mouseX;
            lampAimY = mouseY;
        } else {
            float swayX = 0.0f;
            float swayY = 0.0f;
            if (mc.player != null) {
                swayX = Mth.sin((float) Math.toRadians(mc.player.getYRot())) * 34.0f;
                swayY = Mth.clamp(mc.player.getXRot(), -60.0f, 60.0f) * 0.42f;
            }
            lampAimX = Math.round(geometry.ledgerX() + geometry.ledgerW() * 0.48f + swayX);
            lampAimY = Math.round(geometry.ledgerY() + geometry.ledgerH() * 0.46f + swayY);
        }
        ArchiveHardware3D.updateCursor(lampAimX, lampAimY);

        pendingTooltipLines = null;
        pendingTooltipAccent = DecoArt.BRASS_BRIGHT;
        hoveredOverflowPlayerUuid = null;

        boolean manageDepth = !ArchiveHardware3D.isFrameDepthManaged();
        if (manageDepth) ArchiveHardware3D.beginFrame3D();
        try {
            // 1. 半透午夜车厢渐晕底幕 + 实时 3D 台灯光照场计算（速览态中心 ~0.58 alpha 兼顾观察车厢，交互态沉至 ~0.68 alpha）
            ArchiveMaterial.beginFrame(screenW, screenH, lightweight);
            backdrop.lamp().step(screenW, screenH, lampAimX, lampAimY, dt, openProgress, anim);
            renderCarriageVignette(g, screenW, screenH, overlay, interactiveBlend);

            float liftY = anim ? (1.0f - overlay) * -6.0f : 0.0f;

            g.pose().pushPose();
            if (Math.abs(liftY) > 0.01f) {
                g.pose().translate(0.0f, liftY, 0.0f);
            }
            try {
                // 2. 摩洛哥深蓝皮革夹板 + 象牙棉浆点名舱单主纸 + 左/右键解锁流光脉冲
                DecoArt.drawOpenLedger(g,
                        geometry.ledgerX(), geometry.ledgerY(), geometry.ledgerW(), geometry.ledgerH(),
                        -100.0f, overlay, lightweight);

                if (unlockPulse > 0.01f) {
                    renderUnlockBrassSheen(g, geometry, unlockPulse, overlay);
                }

                DecoArt.drawDossierStackedSheet(g,
                        geometry.sheetX(), geometry.sheetY(), geometry.sheetW(), geometry.sheetH(),
                        overlay);

                // 顶部正中程序化 3D 五阶铸造黄铜大夹扣（开卷或左/右键解锁脉冲时真实张合咬合）
                float clampW = Mth.clamp(geometry.sheetW() * 0.24f, 82.0f, 142.0f);
                float clampCx = geometry.ledgerX() + geometry.ledgerW() * 0.5f;
                float clampJawProgress = unlockPulseAtMs >= 0L
                        ? DecoArt.window(now, unlockPulseAtMs, UNLOCK_PULSE_MS)
                        : (elapsedOpen < OPEN_MS ? DecoArt.window(elapsedOpen, 0L, OPEN_MS) : 1.0f);
                boolean overClamp = liveHover
                        && hmx >= clampCx - clampW * 0.5f && hmx <= clampCx + clampW * 0.5f
                        && hmy >= geometry.sheetY() - 16 && hmy <= geometry.sheetY() + 14;
                clampHover = anim ? DecoArt.approach(clampHover, overClamp ? 1.0f : 0.0f, dt, 16.0f) : (overClamp ? 1.0f : 0.0f);
                DecoArt.drawBrassClipboardClamp(g, clampCx, geometry.sheetY(), clampW, clampJawProgress, clampHover, overlay);

                // 3. 舱单顶栏（抬头 + 黄铜局内计时与阵营态势条 + F6/关闭铭牌按钮）
                renderHeader(g, font, geometry, hmx, hmy, dt, overlay, interactiveBlend, anim);

                // 4. 筛选与拼音检索工具条
                renderToolbar(g, font, geometry, hmx, hmy, dt, overlay, interactiveBlend, anim, searchBoxWidgetRenderer);

                // 5. 乘员卧铺登记票卡网格（响应式 2~3 列 + 瀑布错峰滑入 + 三级独立阻尼悬停）
                renderPassengerGrid(g, font, geometry, now, hmx, hmy, dt, overlay, interactiveMode, anim);

                // 6. 底栏黄铜状态引导铭牌
                renderFooterPlaque(g, font, geometry, overlay, interactiveMode, unlockPulse);
            } finally {
                g.pose().popPose();
            }

            // 7. 受光门控的丁达尔焦外空气微尘（严格位于台账之上、前景 3D 台灯之下，F6 简洁模式自动关闭）
            backdrop.renderAtmosphericDust(g, screenW, screenH, dt, timeSec, overlay, lightweight);

            // 8. 左上角前景 3D 旋压黄铜阅读台灯
            backdrop.renderLampForeground(g, screenW, screenH, lampAimX, lampAimY, overlay);
        } finally {
            if (manageDepth) ArchiveHardware3D.endFrame3D();
        }

        // 9. 交互态顶层折叠词条浮层与棉浆纸摘要 Tooltip
        if (liveHover) {
            renderOverflowModifierPopover(g, font, screenW, screenH, hmx, hmy, dt, overlay, anim);
            if (pendingTooltipLines != null && !pendingTooltipLines.isEmpty()) {
                renderCottonTooltip(g, font, screenW, screenH, hmx, hmy, pendingTooltipLines, pendingTooltipAccent, overlay);
            }
        }
    }

    private void renderCarriageVignette(GuiGraphics g, int w, int h, float overlay, float interactiveT) {
        float centerAlpha = Mth.lerp(interactiveT, 0.58f, 0.68f) * overlay;
        float cornerAlpha = 0.85f * overlay;

        float cx = w * 0.52f;
        float cy = h * 0.50f;
        // 叠加左上台灯微暖琥珀底调与四周午夜车厢深黑暗角
        int cCenter = DecoArt.a(0xFF0E0C0A, centerAlpha);
        int cTopLeft = DecoArt.a(0xFF17110B, Mth.lerp(0.35f, centerAlpha, cornerAlpha));
        int cEdge = DecoArt.a(0xFF05060B, cornerAlpha);

        GuiGeo bg = GuiGeo.begin(g);
        bg.quad(0, 0, cTopLeft, 0, cy, cEdge, cx, cy, cCenter, cx, 0, cEdge);
        bg.quad(cx, 0, cEdge, cx, cy, cCenter, w, cy, cEdge, w, 0, cEdge);
        bg.quad(0, cy, cEdge, 0, h, cEdge, cx, h, cEdge, cx, cy, cCenter);
        bg.quad(cx, cy, cCenter, cx, h, cEdge, w, h, cEdge, w, cy, cEdge);
        bg.end();
    }

    private static void renderUnlockBrassSheen(GuiGraphics g, ManifestGeometry geo, float pulse, float overlay) {
        GuiGeo glow = GuiGeo.glow(g);
        int rim = DecoArt.a(DecoArt.BRASS_HI, 0.52f * pulse * overlay);
        float[] poly = RailArt.chamfer(geo.ledgerX() - 1.5f, geo.ledgerY() - 1.5f,
                geo.ledgerW() + 3.0f, geo.ledgerH() + 3.0f, 5.0f);
        glow.outline(poly, 1.8f + pulse * 1.2f, rim);
        glow.softGlow(geo.ledgerX() + geo.ledgerW() * 0.5f, geo.sheetY() + 6.0f,
                geo.ledgerW() * 0.42f, 36.0f, 0xFFFFE29E, Math.round(52.0f * pulse * overlay));
        glow.end();
    }

    private void renderHeader(GuiGraphics g, Font font, ManifestGeometry geo,
                              int mx, int my, float dt, float overlay, float interactiveT, boolean anim) {
        // 左侧标题与英文副标
        Component title = Component.translatable("screen.habitrain_core.passenger_manifest.title")
                .withStyle(ChatFormatting.BOLD);
        float titleScale = geo.compact() ? TicketArt.crisp(0.90f) : 1.0f;
        DecoArt.scaled(g, font, title, geo.headerX(), geo.headerY() + 1.0f, titleScale,
                DecoArt.a(DecoArt.PAPER_INK_TITLE, overlay), false);

        float subSc = TicketArt.crispAscii(0.46f);
        Component subComp = DecoArt.oswald(geo.headerW() < 500 ? "PASSENGER & CREW MANIFEST" : MANIFEST_SUBTITLE);

        // 右上角 F6 简洁/完整 与 × 关闭黄铜铭牌按钮（交互态平滑亮起，速览态以低干扰温润态收边）
        float btnAlpha = overlay * (0.35f + 0.65f * interactiveT);
        boolean overPerf = interactiveT > 0.5f && inRect(mx, my, geo.perfBtnX(), geo.topBtnY(), geo.perfBtnW(), geo.topBtnH());
        boolean overClose = interactiveT > 0.5f && inRect(mx, my, geo.closeBtnX(), geo.topBtnY(), geo.closeBtnW(), geo.topBtnH());
        perfBtnHover = anim ? DecoArt.approach(perfBtnHover, overPerf ? 1.0f : 0.0f, dt, 18.0f) : (overPerf ? 1.0f : 0.0f);
        closeBtnHover = anim ? DecoArt.approach(closeBtnHover, overClose ? 1.0f : 0.0f, dt, 18.0f) : (overClose ? 1.0f : 0.0f);

        Component perfLabel = Component.translatable(lightweight
                ? "screen.habitrain_core.role_archive.mode_light"
                : "screen.habitrain_core.role_archive.mode_full");
        DecoArt.drawBrassPlateButton(g, font, geo.perfBtnX(), geo.topBtnY(), geo.perfBtnW(), geo.topBtnH(),
                perfLabel, perfBtnHover, DecoArt.BRASS_BRIGHT, btnAlpha, false);
        DecoArt.drawBrassPlateButton(g, font, geo.closeBtnX(), geo.topBtnY(), geo.closeBtnW(), geo.topBtnH(),
                Component.literal("\u00D7"), closeBtnHover, DecoArt.POSTMARK_RED, btnAlpha, false);

        // 中右侧：黄铜局内态势铭牌（严格与左侧主副标题保持安全净空，绝不遮挡英文副标）
        int subWidthPx = geo.compact() ? 0 : Math.round(font.width(subComp) * subSc);
        int titleWidthPx = Math.round(font.width(title) * titleScale);
        int titleBlockEnd = geo.headerX() + Math.max(titleWidthPx, Math.min(subWidthPx, 152)) + (geo.compact() ? 8 : 12);
        int plaqueRight = geo.perfBtnX() - (geo.compact() ? 5 : 7);
        int plaqueW = plaqueRight - titleBlockEnd;
        int subtitleMaxRight = plaqueRight;
        if (plaqueW >= 96) {
            int plaqueH = geo.compact() ? 16 : 19;
            int plaqueY = geo.headerY() + (geo.headerH() - plaqueH) / 2 - 1;
            int plaqueX = Math.max(titleBlockEnd, plaqueRight - Math.min(plaqueW, geo.compact() ? 210 : 284));
            subtitleMaxRight = plaqueX - 6;
            int actualPlaqueW = plaqueRight - plaqueX;

            GuiGeo pg = GuiGeo.begin(g);
            DecoArt.softChamferBox(pg, plaqueX, plaqueY, actualPlaqueW, plaqueH, 2.6f,
                    DecoArt.a(0xFF1A2842, 0.92f * overlay),
                    DecoArt.a(0xFF10192B, 0.95f * overlay),
                    DecoArt.a(DecoArt.BRASS_BRIGHT, 0.85f * overlay), overlay);
            pg.end();

            float cx = plaqueX + 7.0f;
            float textY = plaqueY + (plaqueH - 8.0f) * 0.5f + 0.5f;

            // 1) 实时倒计时 MM:SS（解决原版 Tab 遮挡顶部 08:22 倒计时问题）
            String timePrefix = countdownFrozen ? ("\u2744 " + countdownText) : ("\u23F1 " + countdownText);
            int timeCol = countdownFrozen ? 0xFF9EE6FF : DecoArt.BRASS_HI;
            Component timeComp = Component.literal(timePrefix).withStyle(ChatFormatting.BOLD);
            DecoArt.text(g, font, timeComp, cx, textY, DecoArt.a(timeCol, overlay), true);
            cx += font.width(timeComp) + 7.0f;

            // 2) 模式与地图简标
            if (!geo.compact() && !situationModeAndMap.isEmpty() && cx + 68 < plaqueRight) {
                float mapSc = TicketArt.crisp(0.75f);
                Component mapComp = TicketArt.fit(font, Component.literal(situationModeAndMap), 74.0f / mapSc);
                DecoArt.scaled(g, font, mapComp, cx, plaqueY + (plaqueH - 8.0f * mapSc) * 0.5f + 0.5f,
                        mapSc, DecoArt.a(DecoArt.INK_SOFT, 0.92f * overlay), false);
                cx += font.width(mapComp) * mapSc + 7.0f;
            }

            // 3) 存活 / 旁观计数
            Component aliveStat = Component.translatable("screen.habitrain_core.passenger_manifest.stat_alive_spec",
                    totalAliveCount, totalSpectatingCount);
            float statSc = TicketArt.crisp(0.78f);
            if (cx + font.width(aliveStat) * statSc + 4 <= plaqueRight) {
                DecoArt.scaled(g, font, aliveStat, cx, plaqueY + (plaqueH - 8.0f * statSc) * 0.5f + 0.5f,
                        statSc, DecoArt.a(DecoArt.INK_BRIGHT, overlay), false);
                cx += font.width(aliveStat) * statSc + 8.0f;
            }

            // 4) 仅 FULL_MANIFEST_VISIBLE 下绘制五大阵营存活火漆微章（非明牌态严格隐藏，防侧信道反推）
            if (PassengerRoleVisibilityPolicy.areFactionStatsAndFiltersVisible(currentGlobalTier)) {
                int[] roleTypes = {1, 5, 2, 3, 4};
                int[] waxCols = {0xFF2E7D5B, 0xFF2F5E8E, 0xFFC68B34, 0xFF7D4378, 0xFFA62B38};
                float numSc = TicketArt.crispAscii(0.72f);
                for (int i = 0; i < roleTypes.length; i++) {
                    int cnt = factionAliveCounts[i];
                    if (cnt <= 0 && actualPlaqueW < 250) {
                        continue;
                    }
                    String cntStr = Integer.toString(cnt);
                    float itemW = 11.0f + font.width(cntStr) * numSc + 5.0f;
                    if (cx + itemW > plaqueRight - 4.0f) {
                        break;
                    }
                    float sealCx = cx + 4.8f;
                    float sealCy = plaqueY + plaqueH * 0.5f;
                    ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                            sealCx - 4.8f, sealCy - 4.8f, 9.6f, 9.6f, waxCols[i], overlay);
                    DecoArt.factionEmblem(g,
                            RoleArchiveCatalog.factionSpriteForRoleType(roleTypes[i]),
                            RoleArchiveCatalog.factionTextureForRoleType(roleTypes[i]),
                            sealCx, sealCy, 6.2f, overlay);
                    DecoArt.scaled(g, font, DecoArt.oswald(cntStr), cx + 10.8f,
                            plaqueY + (plaqueH - 8.0f * numSc) * 0.5f + 0.5f,
                            numSc, DecoArt.a(cnt > 0 ? DecoArt.INK_BRIGHT : DecoArt.INK_FAINT, overlay), false);
                    cx += itemW;
                }
            }
        }

        if (!geo.compact() && subtitleMaxRight - geo.headerX() >= 60) {
            Component fittedSub = TicketArt.fit(font, subComp, (subtitleMaxRight - geo.headerX()) / subSc);
            DecoArt.scaled(g, font, fittedSub,
                    geo.headerX() + 0.5f, geo.headerY() + 13.0f, subSc,
                    DecoArt.a(DecoArt.PAPER_INK_MUTED, 0.90f * overlay), false);
        }

        // 抬头下方古典双环收尖装饰横线
        GuiGeo ruleGeo = GuiGeo.begin(g);
        DecoArt.softOrnateRule(ruleGeo, geo.headerX(), geo.headerX() + geo.headerW(),
                geo.headerY() + geo.headerH() - 0.5f,
                DecoArt.PAPER_RULE, DecoArt.POSTMARK_RED, 0.78f * overlay, true);
        ruleGeo.end();
    }

    private void renderToolbar(GuiGraphics g, Font font, ManifestGeometry geo,
                               int mx, int my, float dt, float overlay, float interactiveT, boolean anim,
                               @Nullable Runnable searchBoxWidgetRenderer) {
        for (int i = 0; i < FilterTab.values().length; i++) {
            tabRectW[i] = 0;
            tabRectH[i] = 0;
        }

        List<FilterTab> tabs = PassengerRoleVisibilityPolicy.visibleFilterTabs(currentGlobalTier);
        int tabsMaxRight = geo.searchX() - (geo.compact() ? 5 : 8);
        int availTabsW = Math.max(80, tabsMaxRight - geo.toolbarX());
        float tabSc = TicketArt.crisp(geo.compact() ? 0.68f : 0.76f);
        int gap = geo.compact() ? 2 : 3;

        int cursorX = geo.toolbarX();
        int tabH = geo.toolbarH() - 1;
        GuiGeo tg = GuiGeo.begin(g);
        List<Component> renderedLabels = new ArrayList<>(tabs.size());
        List<Integer> renderedXs = new ArrayList<>(tabs.size());
        List<Integer> renderedWs = new ArrayList<>(tabs.size());
        List<FilterTab> renderedTabs = new ArrayList<>(tabs.size());

        int activeTargetX = -1;
        int activeTargetW = 0;
        FilterTab activeTargetTab = activeFilter;

        for (FilterTab tab : tabs) {
            int ord = tab.ordinal();
            int cnt = filterCounts.getOrDefault(tab, 0);
            Component base = Component.translatable(tab.translationKey());
            String txt = (availTabsW >= 290 || tab == activeFilter)
                    ? (base.getString() + " " + cnt)
                    : base.getString();
            Component comp = Component.literal(txt);
            int w = Math.max(geo.compact() ? 26 : 32, Math.round(font.width(comp) * tabSc) + (geo.compact() ? 8 : 11));
            if (cursorX + w > tabsMaxRight) {
                break;
            }

            tabRectX[ord] = cursorX;
            tabRectY[ord] = geo.toolbarY();
            tabRectW[ord] = w;
            tabRectH[ord] = tabH;

            boolean over = interactiveT > 0.45f && inRect(mx, my, cursorX, geo.toolbarY(), w, tabH);
            filterTabHover[ord] = anim
                    ? DecoArt.approach(filterTabHover[ord], over ? 1.0f : 0.0f, dt, 18.0f)
                    : (over ? 1.0f : 0.0f);
            float hv = filterTabHover[ord];
            boolean act = (tab == activeFilter);
            if (act) {
                activeTargetX = cursorX;
                activeTargetW = w;
                activeTargetTab = tab;
            }

            // Recessed paper tab slot (sliding Spring1D Antique-Brass capsule renders smoothly over active slot below)
            int topFill = DecoArt.mix(DecoArt.PAPER_CARD_TOP, 0xFFEAD9B5, hv * 0.65f);
            int botFill = DecoArt.mix(DecoArt.PAPER_CARD_BOT, 0xFFDCC598, hv * 0.65f);
            int stroke = DecoArt.mix(DecoArt.PAPER_RULE, DecoArt.BRASS_MID, hv);
            float boxAlpha = overlay * (0.62f + 0.34f * interactiveT);

            DecoArt.softChamferBox(tg, cursorX, geo.toolbarY(), w, tabH, 2.2f,
                    DecoArt.a(topFill, boxAlpha),
                    DecoArt.a(botFill, boxAlpha),
                    DecoArt.a(stroke, boxAlpha), overlay);

            renderedLabels.add(comp);
            renderedXs.add(cursorX);
            renderedWs.add(w);
            renderedTabs.add(tab);
            cursorX += w + gap;
        }

        // Smooth <= 2ms sub-stepped Spring1D sliding Antique-Brass capsule & underline (frame-0 snapped, F6 instant)
        if (activeTargetW > 0) {
            tabIndicator.step(activeTargetX, activeTargetW, dt, !anim);
            float indX = tabIndicator.x();
            float indW = Math.max(16.0f, tabIndicator.width());
            int accent = filterAccentColor(activeTargetTab);
            int actTop = DecoArt.mix(0xFF1F3254, accent, 0.34f);
            int actBot = DecoArt.mix(0xFF121E36, accent, 0.22f);
            float actAlpha = overlay * 0.96f;
            DecoArt.softChamferBox(tg, indX, geo.toolbarY(), indW, tabH, 2.2f,
                    DecoArt.a(actTop, actAlpha),
                    DecoArt.a(actBot, actAlpha),
                    DecoArt.a(DecoArt.BRASS_HI, actAlpha), overlay);
            tg.rect(indX + 3.0f, geo.toolbarY() + tabH - 1.6f, indX + indW - 3.0f, geo.toolbarY() + tabH - 0.5f,
                    DecoArt.a(DecoArt.BRASS_HI, 0.95f * overlay));
        } else {
            tabIndicator.reset();
        }

        // 右侧拼音检索框底衬
        float searchAlpha = overlay * (0.45f + 0.55f * interactiveT);
        DecoArt.softChamferBox(tg, geo.searchX(), geo.searchY(), geo.searchW(), geo.searchH(), 2.4f,
                DecoArt.a(0xFF17243C, 0.90f * searchAlpha),
                DecoArt.a(0xFF0F182A, 0.94f * searchAlpha),
                DecoArt.a(DecoArt.BRASS_MID, 0.85f * searchAlpha), searchAlpha);
        float magX = geo.searchX() + 6.5f;
        float magY = geo.searchY() + geo.searchH() * 0.5f - 0.5f;
        tg.ring(magX, magY, 1.9f, 2.7f, DecoArt.a(DecoArt.BRASS_HI, 0.85f * searchAlpha));
        tg.line(magX + 1.8f, magY + 1.8f, magX + 3.9f, magY + 3.9f, 0.9f, DecoArt.a(DecoArt.BRASS_HI, 0.85f * searchAlpha));
        tg.end();

        // 绘制耳片文字
        for (int i = 0; i < renderedTabs.size(); i++) {
            FilterTab tab = renderedTabs.get(i);
            boolean act = (tab == activeFilter);
            Component comp = renderedLabels.get(i);
            int x = renderedXs.get(i);
            int w = renderedWs.get(i);
            int col = act ? DecoArt.INK_BRIGHT : DecoArt.PAPER_INK_TITLE;
            float tx = x + (w - font.width(comp) * tabSc) * 0.5f;
            float ty = geo.toolbarY() + (tabH - 8.0f * tabSc) * 0.5f + 0.4f;
            DecoArt.scaled(g, font, comp, tx, ty, tabSc, DecoArt.a(col, overlay), act);
        }

        // 搜索框内容：交互态渲染真实 EditBox，速览态渲染静态占位或当前过滤词
        if (searchBoxWidgetRenderer != null && interactiveT > 0.35f) {
            searchBoxWidgetRenderer.run();
            if (!searchQuery.isEmpty()) {
                int cx = geo.searchX() + geo.searchW() - 10;
                int cy = geo.searchY() + (geo.searchH() - 8) / 2;
                DecoArt.text(g, font, "\u00D7", cx, cy, DecoArt.a(DecoArt.BRASS_HI, overlay), false);
            }
        } else {
            Component hint = searchQuery.isEmpty()
                    ? Component.translatable("screen.habitrain_core.passenger_manifest.search_hint")
                    : Component.literal(searchQuery);
            float hs = TicketArt.crisp(0.72f);
            DecoArt.scaled(g, font, TicketArt.fit(font, hint, (geo.searchW() - 18) / hs),
                    geo.searchX() + 14.0f, geo.searchY() + (geo.searchH() - 8.0f * hs) * 0.5f + 0.5f,
                    hs, DecoArt.a(searchQuery.isEmpty() ? DecoArt.INK_MUTED : DecoArt.INK_BRIGHT, 0.78f * overlay), false);
        }
    }

    private void renderPassengerGrid(GuiGraphics g, Font font, ManifestGeometry geo,
                                     long now, int mx, int my, float dt,
                                     float overlay, boolean interactiveMode, boolean anim) {
        if (filteredEntries.isEmpty()) {
            Component empty = Component.translatable("screen.habitrain_core.passenger_manifest.empty");
            DecoArt.centered(g, font, empty,
                    geo.gridX() + geo.gridW() * 0.5f,
                    geo.gridY() + geo.gridH() * 0.46f,
                    DecoArt.a(DecoArt.PAPER_INK_MUTED, overlay), false);
            return;
        }

        // 若折叠词条浮层正打开且鼠标位于浮层内，屏蔽底层卡片的悬停争夺
        boolean mouseInPopover = isPopoverOpen()
                && inRect(mx, my, popoverX - 2, popoverY - 2, popoverW + 4, popoverH + 4);

        g.enableScissor(geo.gridX() - 3, geo.gridY() - 2,
                geo.gridX() + geo.gridW() + 4, geo.gridY() + geo.gridH() + 2);
        try {
            long cascadeElapsed = Math.max(0L, now - Math.max(openedAtMs, filterChangedAtMs));
            for (int i = 0; i < filteredEntries.size(); i++) {
                int localY = geo.cardLocalY(i);
                int drawY = Math.round(geo.gridY() + localY - scroll);
                if (drawY + geo.cardH() < geo.gridY() - 4 || drawY > geo.gridY() + geo.gridH() + 4) {
                    continue;
                }

                int row = i / Math.max(1, geo.columns());
                float rowAlpha = overlay;
                float cascadeOffsetY = 0.0f;
                if (anim) {
                    long rowDelay = Math.min(ROW_CASCADE_CAP_MS, row * ROW_CASCADE_STEP_MS);
                    float rowP = DecoArt.easeOutCubic(DecoArt.window(cascadeElapsed, rowDelay, 165L));
                    rowAlpha *= rowP;
                    cascadeOffsetY = (1.0f - rowP) * 6.0f;
                }
                if (rowAlpha <= 0.01f) {
                    continue;
                }

                PassengerEntry entry = filteredEntries.get(i);
                int cardX = geo.cardX(i);
                int effMx = (!mouseInPopover && my >= geo.gridY() && my <= geo.gridY() + geo.gridH()) ? mx : -10000;
                int effMy = (!mouseInPopover && my >= geo.gridY() && my <= geo.gridY() + geo.gridH()) ? my : -10000;

                renderSinglePassengerCard(
                        g, font, entry, i,
                        cardX, Math.round(drawY + cascadeOffsetY), geo.cardW(), geo.cardH(),
                        now, effMx, effMy, dt, rowAlpha, interactiveMode, anim);
            }
        } finally {
            g.disableScissor();
        }

        if (maxScroll > 0.5f) {
            renderBrassScrollbar(g, geo.scrollbarX(), geo.gridY(), geo.gridH(),
                    scroll, maxScroll, geo.totalContentHeight(filteredEntries.size()),
                    mx, my, draggingScrollbar, overlay);
        }
    }

    private void renderSinglePassengerCard(GuiGraphics g, Font font, PassengerEntry entry, int index,
                                           int baseX, int y, int w, int h,
                                           long now, int mx, int my, float dt,
                                           float alpha, boolean interactiveMode, boolean anim) {
        boolean overCard = interactiveMode && inRect(mx, my, baseX, y, w, h);
        float cardHv = cardHoverMap.getOrDefault(entry.uuid(), 0.0f);
        cardHv = anim ? DecoArt.approach(cardHv, overCard ? 1.0f : 0.0f, dt, 16.0f) : (overCard ? 1.0f : 0.0f);
        cardHoverMap.put(entry.uuid(), cardHv);

        // 卡片悬停右探 +2.5px + 台灯光照 hoverBoost 提亮
        float nudgeX = cardHv * 2.5f;
        int x = Math.round(baseX + nudgeX);

        boolean isFocusedOrSelf = entry.self() || index == keyboardFocusIndex;
        boolean isReturnedHighlight = Objects.equals(entry.uuid(), highlightedPlayerUuid);
        boolean burgundy = !isFocusedOrSelf && entry.burgundyTicket();

        ArchiveMaterial ticketMat;
        int inkMain;
        int inkSub;
        if (isFocusedOrSelf) {
            ticketMat = ArchiveMaterial.TICKET_GOLD_SELECTED;
            inkMain = DecoArt.PAPER_INK_TITLE;
            inkSub = 0xFF684B1C;
        } else if (burgundy) {
            ticketMat = ArchiveMaterial.TICKET_BURGUNDY;
            inkMain = DecoArt.BURGUNDY_INK;
            inkSub = DecoArt.BURGUNDY_SUB;
        } else {
            ticketMat = (index & 1) == 0 ? ArchiveMaterial.TICKET_IVORY_A : ArchiveMaterial.TICKET_IVORY_B;
            inkMain = DecoArt.PAPER_INK_TITLE;
            inkSub = DecoArt.PAPER_INK_SEPIA;
        }

        int variant = Math.abs(entry.uuid().hashCode() & 0x7FFF);
        float hoverLightBoost = (isFocusedOrSelf ? 0.18f : 0.0f) + cardHv * 0.34f + (isReturnedHighlight ? 0.22f : 0.0f);
        ArchiveMaterial.litVariant(g, ticketMat, variant,
                x - 1.2f, y - 1.0f, w + 2.4f, h + 2.2f,
                0.80f, hoverLightBoost, alpha);

        if (isReturnedHighlight) {
            GuiGeo hl = GuiGeo.begin(g);
            hl.outline(RailArt.chamfer(x + 0.5f, y + 0.5f, w - 1.0f, h - 1.0f, 3.0f),
                    1.1f, DecoArt.a(DecoArt.BRASS_HI, 0.88f * alpha));
            hl.end();
        }

        boolean showPossessBtn = interactiveMode && entry.canPossess();
        boolean hasModifiers = entry.roleVisible() && !entry.visibleModifiers().isEmpty();
        CardSubLayout sub = solveCardSubLayout(x, y, w, h, hasModifiers, showPossessBtn);

        // 撕票分界细虚线
        GuiGeo divGeo = GuiGeo.begin(g);
        int dashCol = DecoArt.a(burgundy ? DecoArt.BURGUNDY_TRIM : DecoArt.PAPER_RULE, 0.42f * alpha);
        int splitLineX = sub.rightX() - (w < 184 ? 2 : 3);
        for (int dy = y + 4; dy < y + h - 4; dy += 4) {
            divGeo.rect(splitLineX - 0.4f, dy, splitLineX + 0.4f, Math.min(y + h - 4, dy + 2.0f), dashCol);
        }
        // 黄铜细框装裱玩家头像底衬
        DecoArt.softChamferBox(divGeo, sub.faceX() - 1.4f, sub.faceY() - 1.4f,
                sub.faceSize() + 2.8f, sub.faceSize() + 2.8f, 1.8f,
                DecoArt.a(0xFF141E32, 0.90f * alpha),
                DecoArt.a(0xFF0A101D, 0.95f * alpha),
                DecoArt.a(entry.possessedTarget() ? DecoArt.BRASS_HI : DecoArt.BRASS_MID, 0.90f * alpha), alpha);
        divGeo.end();

        // 1) 左半联：2D 玩家头像（含外层帽子）+ 淘汰暖灰遮罩与干墨斜戳 + 观察中角标
        if (alpha > 0.12f && entry.skin() != null) {
            PlayerFaceRenderer.draw(g, entry.skin(), sub.faceX(), sub.faceY(), sub.faceSize());
        }
        if (!entry.alive()) {
            GuiGeo veil = GuiGeo.begin(g);
            veil.rect(sub.faceX(), sub.faceY(), sub.faceX() + sub.faceSize(), sub.faceY() + sub.faceSize(),
                    DecoArt.a(0xFF28211A, 0.56f * alpha));
            veil.end();

            Long slamAt = eliminationStampAtMs.get(entry.uuid());
            float slamP = (slamAt != null && anim)
                    ? DecoArt.window(now - slamAt, 0L, STAMP_SLAM_MS)
                    : 1.0f;
            Component stampText = Component.translatable(entry.resting()
                    ? "screen.habitrain_core.passenger_manifest.stamp_rest"
                    : "screen.habitrain_core.passenger_manifest.stamp_out");
            int stampRgb = entry.resting() ? DecoArt.STAMP_STEEL : DecoArt.POSTMARK_RED;
            drawCompactEliminationStamp(g, font,
                    sub.faceX() + sub.faceSize() * 0.62f,
                    sub.faceY() + sub.faceSize() * 0.60f,
                    stampText, -13.5f, slamP, stampRgb, alpha);
        } else if (entry.possessedTarget()) {
            Component obs = Component.translatable("screen.habitrain_core.passenger_manifest.observing");
            float os = TicketArt.crisp(0.56f);
            float ow = font.width(obs) * os + 4.0f;
            GuiGeo ob = GuiGeo.begin(g);
            ob.rect(sub.faceX() - 1.0f, sub.faceY() + sub.faceSize() - 6.0f,
                    sub.faceX() - 1.0f + ow, sub.faceY() + sub.faceSize() + 1.2f,
                    DecoArt.a(0xFF1A3A2E, 0.94f * alpha));
            ob.end();
            DecoArt.scaled(g, font, obs, sub.faceX() + 1.0f, sub.faceY() + sub.faceSize() - 5.2f,
                    os, DecoArt.a(0xFFA6F4C5, alpha), false);
        }

        // 乘员姓名（长名字先微缩字号再进入 "..." 省略号裁切，严格留出右侧信号柱与撕票线净空）
        MutableComponent rawName = Component.literal(entry.name());
        if (entry.self() || entry.possessedTarget()) {
            rawName = rawName.withStyle(ChatFormatting.BOLD);
        }
        float preferredNameSc = TicketArt.crisp(w < 184 ? 0.76f : 0.86f);
        float fallbackCompactSc = TicketArt.crisp(w < 184 ? 0.68f : 0.74f);
        float safeNameBudget = Math.max(18.0f, sub.nameMaxW() - 1.5f);
        float nameSc = (font.width(rawName) * preferredNameSc > safeNameBudget)
                ? fallbackCompactSc
                : preferredNameSc;
        int effectiveInkMain = !entry.alive() && !burgundy
                ? DecoArt.mix(inkMain, DecoArt.PAPER_INK_MUTED, 0.35f)
                : inkMain;
        DecoArt.scaled(g, font, TicketArt.fitAsciiDots(font, rawName, safeNameBudget / nameSc),
                sub.nameX(), sub.nameY(), nameSc, DecoArt.a(effectiveInkMain, alpha), false);

        // 4 阶复古黄铜电报延迟信号柱（交互态悬停显示精确 ms）
        renderBrassLatencyBars(g, sub.pingX(), sub.pingY(), sub.pingW(), sub.pingH(), entry.latencyMs(), burgundy, alpha);
        if (interactiveMode && inRect(mx, my, sub.pingX() - 2, sub.pingY() - 2, sub.pingW() + 4, sub.pingH() + 4)) {
            pendingTooltipLines = List.of(
                    Component.translatable("screen.habitrain_core.passenger_manifest.ping_tooltip", entry.latencyMs())
            );
            pendingTooltipAccent = DecoArt.BRASS_BRIGHT;
        }

        // 交互态自由旁观者「👁 附身」微钮
        if (showPossessBtn && sub.possessW() > 0) {
            boolean overPossess = inRect(mx, my, sub.possessX(), sub.possessY(), sub.possessW(), sub.possessH());
            float pHv = possessHoverMap.getOrDefault(entry.uuid(), 0.0f);
            pHv = anim ? DecoArt.approach(pHv, overPossess ? 1.0f : 0.0f, dt, 20.0f) : (overPossess ? 1.0f : 0.0f);
            possessHoverMap.put(entry.uuid(), pHv);

            GuiGeo pg = GuiGeo.begin(g);
            DecoArt.softChamferBox(pg, sub.possessX(), sub.possessY(), sub.possessW(), sub.possessH(), 1.8f,
                    DecoArt.a(DecoArt.mix(0xFF192844, DecoArt.BRASS_MID, pHv * 0.45f), 0.92f * alpha),
                    DecoArt.a(DecoArt.mix(0xFF0E1729, DecoArt.BRASS_DARK, pHv * 0.35f), 0.95f * alpha),
                    DecoArt.a(DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, pHv), 0.92f * alpha), alpha);
            pg.end();

            Component pLbl = Component.translatable("screen.habitrain_core.passenger_manifest.possess");
            float ps = TicketArt.crisp(0.64f);
            DecoArt.scaled(g, font, TicketArt.fit(font, pLbl, (sub.possessW() - 4) / ps),
                    sub.possessX() + (sub.possessW() - font.width(pLbl) * ps) * 0.5f,
                    sub.possessY() + (sub.possessH() - 8.0f * ps) * 0.5f + 0.4f,
                    ps, DecoArt.a(DecoArt.mix(DecoArt.INK_BRIGHT, DecoArt.BRASS_HI, pHv), alpha), false);

            if (overPossess) {
                pendingTooltipLines = List.of(
                        Component.translatable("screen.habitrain_core.passenger_manifest.possess_tooltip", entry.name())
                );
                pendingTooltipAccent = DecoArt.BRASS_HI;
            }
        } else if (!entry.alive()) {
            // 速览态或无附身按钮时，在姓名下方印出沉稳状态小字
            float stSc = TicketArt.crisp(0.64f);
            Component st = Component.translatable(entry.resting()
                    ? "screen.habitrain_core.passenger_manifest.status_resting"
                    : "screen.habitrain_core.passenger_manifest.status_eliminated");
            DecoArt.scaled(g, font, TicketArt.fit(font, st, sub.nameMaxW() / stSc),
                    sub.nameX(), sub.nameY() + 10.0f, stSc, DecoArt.a(inkSub, 0.86f * alpha), false);
        }

        // 2) 右半联：机密盲封态 vs 可点击主职业邮票签 + 全部词条行李吊牌组
        if (!entry.roleVisible() || entry.resolvedRole() == null) {
            renderClassifiedBlindSeal(g, font, sub, alpha);
            return;
        }

        renderPrimaryRoleChip(g, font, entry, sub, burgundy, mx, my, dt, alpha, interactiveMode, anim);

        if (!entry.visibleModifiers().isEmpty()) {
            renderModifierBaggageTags(g, font, entry, sub, burgundy, mx, my, dt, alpha, interactiveMode, anim);
        }
    }

    /** 对所有 {@code CLASSIFIED} 未知玩家渲染 100% 一致的复古火漆盲封条（不暴露阵营色、词条数，不响应点击）。 */
    private static void renderClassifiedBlindSeal(GuiGraphics g, Font font, CardSubLayout sub, float alpha) {
        int bandH = Math.min(sub.cardH() - 10, 18);
        int bandY = sub.cardY() + (sub.cardH() - bandH) / 2;
        GuiGeo sg = GuiGeo.begin(g);
        DecoArt.softChamferBox(sg, sub.rightX(), bandY, sub.rightW(), bandH, 2.2f,
                DecoArt.a(0xFFE7D8BC, 0.85f * alpha),
                DecoArt.a(0xFFD7C4A2, 0.90f * alpha),
                DecoArt.a(0xFF8C6B3F, 0.78f * alpha), alpha);
        sg.end();

        float sealSize = Math.min(bandH - 2.0f, 12.5f);
        float sealX = sub.rightX() + 3.5f;
        float sealY = bandY + (bandH - sealSize) * 0.5f;
        ArchiveMaterial.tinted(g, ArchiveMaterial.WAX_SEAL,
                sealX, sealY, sealSize, sealSize, 0xFF7B2822, 0.92f * alpha);

        Component blindText = Component.translatable("screen.habitrain_core.passenger_manifest.classified");
        float sc = TicketArt.crisp(sub.cardW() < 184 ? 0.64f : 0.72f);
        float tx = sealX + sealSize + 3.5f;
        float maxW = Math.max(16.0f, (sub.rightX() + sub.rightW() - 3.0f) - tx);
        DecoArt.scaled(g, font, TicketArt.fit(font, blindText, maxW / sc),
                tx, bandY + (bandH - 8.0f * sc) * 0.5f + 0.4f,
                sc, DecoArt.a(DecoArt.PAPER_INK_SEPIA, 0.92f * alpha), false);
    }

    private void renderPrimaryRoleChip(GuiGraphics g, Font font, PassengerEntry entry, CardSubLayout sub,
                                       boolean burgundy, int mx, int my, float dt,
                                       float alpha, boolean interactiveMode, boolean anim) {
        SRERole role = Objects.requireNonNull(entry.resolvedRole());
        boolean overRole = interactiveMode && inRect(mx, my, sub.roleChipX(), sub.roleChipY(), sub.roleChipW(), sub.roleChipH());
        float rHv = roleChipHoverMap.getOrDefault(entry.uuid(), 0.0f);
        // 主职业芯片独立阻尼悬停（rate = 20.0f）：底纹油墨加深 + ↗ 黄铜箭头滑出
        rHv = anim ? DecoArt.approach(rHv, overRole ? 1.0f : 0.0f, dt, 20.0f) : (overRole ? 1.0f : 0.0f);
        roleChipHoverMap.put(entry.uuid(), rHv);

        int wax = RoleArchiveCatalog.waxColorOnPaper(role);
        StampArt.Ink stampInk = RoleArchiveCatalog.stampInkFor(role);

        int bgTop = burgundy
                ? DecoArt.mix(0xFF47181E, 0xFF63212A, 0.35f + 0.65f * rHv)
                : DecoArt.mix(DecoArt.mix(DecoArt.PAPER_CARD_TOP, stampInk.top(), 0.14f),
                        DecoArt.mix(DecoArt.PAPER_CARD_TOP, stampInk.top(), 0.30f), rHv);
        int bgBot = burgundy
                ? DecoArt.mix(0xFF320F14, 0xFF4A161D, 0.35f + 0.65f * rHv)
                : DecoArt.mix(DecoArt.mix(DecoArt.PAPER_CARD_BOT, stampInk.bottom(), 0.18f),
                        DecoArt.mix(DecoArt.PAPER_CARD_BOT, stampInk.bottom(), 0.36f), rHv);
        int rimCol = burgundy
                ? DecoArt.mix(DecoArt.BURGUNDY_TRIM, DecoArt.BRASS_HI, rHv)
                : DecoArt.mix(wax, DecoArt.BRASS_HI, rHv * 0.65f);

        GuiGeo cg = GuiGeo.begin(g);
        DecoArt.softChamferBox(cg, sub.roleChipX(), sub.roleChipY(), sub.roleChipW(), sub.roleChipH(), 2.0f,
                DecoArt.a(bgTop, (0.82f + 0.16f * rHv) * alpha),
                DecoArt.a(bgBot, (0.86f + 0.12f * rHv) * alpha),
                DecoArt.a(rimCol, (0.68f + 0.30f * rHv) * alpha), alpha);
        cg.rect(sub.roleChipX() + 0.8f, sub.roleChipY() + 1.6f,
                sub.roleChipX() + 2.4f, sub.roleChipY() + sub.roleChipH() - 1.6f,
                DecoArt.a(burgundy ? DecoArt.BRASS_HI : wax, 0.94f * alpha));
        cg.end();

        // 左侧 14:17 原生比例阵营徽记 + 微缩标志性代表道具
        float iconX = sub.roleChipX() + 4.5f;
        float midY = sub.roleChipY() + sub.roleChipH() * 0.5f;
        ResourceLocation sp = RoleArchiveCatalog.factionSpriteFor(role);
        if (sp != null) {
            DecoArt.factionEmblem(g, sp, RoleArchiveCatalog.factionTextureFor(role),
                    iconX + 3.8f, midY, Math.min(10.5f, sub.roleChipH() - 3.0f), alpha);
            iconX += 9.5f;
        }
        ItemStack sig = RoleArchiveCatalog.signatureItemFor(role);
        if (!sig.isEmpty() && alpha > 0.45f && sub.roleChipW() >= 84) {
            float itemSc = (sub.roleChipH() - 3.0f) / 16.0f;
            g.pose().pushPose();
            try {
                g.pose().translate(iconX, midY - 8.0f * itemSc, 0.0f);
                g.pose().scale(itemSc, itemSc, 1.0f);
                g.renderItem(sig, 0, 0);
            } finally {
                g.pose().popPose();
            }
            iconX += 16.0f * itemSc + 2.5f;
        } else {
            iconX += 1.5f;
        }

        // 右侧悬停滑出的 ↗ 黄铜跳转箭头
        float arrowReserve = interactiveMode ? (6.0f + rHv * 4.5f) : 2.0f;
        if (interactiveMode && rHv > 0.04f) {
            float arrowSc = TicketArt.crisp(0.70f);
            float arrowX = sub.roleChipX() + sub.roleChipW() - 8.5f + (1.0f - rHv) * 2.4f;
            DecoArt.scaled(g, font, Component.literal("\u2197"),
                    arrowX, midY - 4.0f * arrowSc, arrowSc,
                    DecoArt.a(burgundy ? DecoArt.BRASS_HI : wax, rHv * alpha), false);
        }

        // 高对比职业名称
        Component roleName = Component.literal(RoleUtils.getRoleName(role).getString()).withStyle(ChatFormatting.BOLD);
        float roleSc = TicketArt.crisp(sub.cardW() < 184 ? 0.74f : 0.82f);
        float availRoleW = Math.max(18.0f, (sub.roleChipX() + sub.roleChipW() - arrowReserve) - iconX);
        int roleInk = burgundy ? DecoArt.BURGUNDY_INK : DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.28f);
        DecoArt.scaled(g, font, TicketArt.fitAsciiDots(font, roleName, availRoleW / roleSc),
                iconX, midY - 4.0f * roleSc + 0.3f, roleSc,
                DecoArt.a(roleInk, alpha), false);

        if (overRole) {
            pendingTooltipLines = buildRoleTooltip(role, entry.factionDisplay());
            pendingTooltipAccent = wax;
        }
    }

    private void renderModifierBaggageTags(GuiGraphics g, Font font, PassengerEntry entry, CardSubLayout sub,
                                           boolean burgundy, int mx, int my, float dt,
                                           float alpha, boolean interactiveMode, boolean anim) {
        List<TagBounds> tagBounds = solveModifierTagBounds(font, sub, entry.visibleModifiers());
        for (int i = 0; i < tagBounds.size(); i++) {
            TagBounds tb = tagBounds.get(i);
            String hvKey = entry.uuid() + "#" + i;
            boolean over = interactiveMode && tb.contains(mx, my);
            float tHv = modifierTagHoverMap.getOrDefault(hvKey, 0.0f);
            // 词条行李吊牌独立阻尼悬停（rate = 22.0f）：绕左穿线孔摆正（-2.2° -> 0°）与上浮 -1.0px
            tHv = anim ? DecoArt.approach(tHv, over ? 1.0f : 0.0f, dt, 22.0f) : (over ? 1.0f : 0.0f);
            modifierTagHoverMap.put(hvKey, tHv);

            if (tb.modifier() != null) {
                drawSingleBaggageTag(g, font, tb.modifier(), tb.x(), tb.y(), tb.w(), tb.h(),
                        tHv, burgundy, alpha, anim);
                if (over) {
                    pendingTooltipLines = buildModifierTooltip(tb.modifier());
                    pendingTooltipAccent = RoleArchiveCatalog.waxColorOnPaper(tb.modifier());
                }
            } else {
                // +N 词条折叠行李吊牌
                boolean pinned = Objects.equals(pinnedOverflowPlayerUuid, entry.uuid());
                drawOverflowBaggageTag(g, font, tb.overflowExtraCount(), tb.x(), tb.y(), tb.w(), tb.h(),
                        Math.max(tHv, pinned ? 1.0f : 0.0f), alpha);
                if (over) {
                    hoveredOverflowPlayerUuid = entry.uuid();
                }
            }
        }
    }

    private static void drawSingleBaggageTag(GuiGraphics g, Font font, SREModifier mod,
                                             int x, int y, int w, int h,
                                             float hover, boolean onBurgundy, float alpha, boolean anim) {
        // Keep baggage tags strictly horizontal (0 deg) so 1px borders never suffer sawtooth pixel aliasing
        float tiltDeg = 0.0f;
        float liftY = -1.0f * hover;
        float pivotX = x + 4.0f;
        float pivotY = y + h * 0.5f + liftY;
        int wax = RoleArchiveCatalog.waxColorOnPaper(mod);

        g.pose().pushPose();
        try {
            g.pose().translate(pivotX, pivotY, 0.0f);
            if (Math.abs(tiltDeg) > 0.02f) {
                g.pose().mulPose(Axis.ZP.rotationDegrees(tiltDeg));
            }
            g.pose().translate(-4.0f, -h * 0.5f, 0.0f);

            GuiGeo tg = GuiGeo.begin(g);
            int topBg = onBurgundy
                    ? DecoArt.mix(0xFFF3E4C6, 0xFFFFF4DC, hover)
                    : DecoArt.mix(0xFFEDE0C4, 0xFFFAF1DD, hover);
            int botBg = DecoArt.mix(0xFFDCC8A0, 0xFFEEDBB4, hover);
            int rim = DecoArt.mix(wax, DecoArt.BRASS_HI, hover * 0.65f);
            // 左侧斜切行李吊牌轮廓
            float[] tagPoly = {
                    3.2f, 0.0f,
                    w - 1.5f, 0.0f,
                    w, 1.5f,
                    w, h - 1.5f,
                    w - 1.5f, h,
                    3.2f, h,
                    0.0f, h * 0.5f
            };
            tg.convexV(tagPoly, 0.0f, h, DecoArt.a(topBg, 0.94f * alpha), DecoArt.a(botBg, 0.96f * alpha));
            tg.outline(tagPoly, 0.65f, DecoArt.a(rim, (0.76f + 0.24f * hover) * alpha));

            // 左穿线孔黄铜鸡眼扣（Pierced Brass Eyelet）+ DecoArt.modifierSigil
            tg.ring(3.6f, h * 0.5f, 1.1f, 2.0f, DecoArt.a(DecoArt.BRASS_MID, 0.95f * alpha));
            tg.disc(3.6f, h * 0.5f, 1.0f, DecoArt.a(0xFF1A140D, 0.88f * alpha));
            if (w >= 34) {
                DecoArt.modifierSigil(tg, 9.2f, h * 0.5f, 3.0f, mod, wax, alpha);
            }
            tg.end();

            float textX = w >= 34 ? 13.4f : 6.8f;
            float sc = TicketArt.crisp(w < 46 ? 0.62f : 0.68f);
            Component name = RoleUtils.getModifierName(mod);
            Component clean = Component.literal(name != null ? name.getString() : "?");
            float avail = Math.max(8.0f, (w - 2.5f) - textX);
            int tagTextCol = DecoArt.a(DecoArt.mix(DecoArt.PAPER_INK_TITLE, wax, 0.30f), alpha);
            if (NocturnalMotion.isSafeTextAlpha(tagTextCol)) {
                DecoArt.scaled(g, font, TicketArt.fitAsciiDots(font, clean, avail / sc),
                        textX, (h - 8.0f * sc) * 0.5f + 0.3f, sc,
                        tagTextCol, false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawOverflowBaggageTag(GuiGraphics g, Font font, int extraCount,
                                               int x, int y, int w, int h, float hover, float alpha) {
        GuiGeo tg = GuiGeo.begin(g);
        DecoArt.softChamferBox(tg, x, y - hover * 0.8f, w, h, 2.0f,
                DecoArt.a(DecoArt.mix(0xFF233454, 0xFF314973, hover), 0.94f * alpha),
                DecoArt.a(DecoArt.mix(0xFF152036, 0xFF1E2F4D, hover), 0.96f * alpha),
                DecoArt.a(DecoArt.mix(DecoArt.BRASS_MID, DecoArt.BRASS_HI, hover), 0.92f * alpha), alpha);
        tg.end();

        Component lbl = Component.translatable("screen.habitrain_core.passenger_manifest.more_modifiers", extraCount);
        float sc = TicketArt.crisp(0.66f);
        DecoArt.scaled(g, font, TicketArt.fit(font, lbl, (w - 4) / sc),
                x + (w - font.width(lbl) * sc) * 0.5f,
                y - hover * 0.8f + (h - 8.0f * sc) * 0.5f + 0.3f,
                sc, DecoArt.a(DecoArt.BRASS_HI, alpha), false);
    }

    private boolean isPopoverOpen() {
        return activePopoverTargetUuid() != null && !popoverTagBounds.isEmpty();
    }

    private @Nullable UUID activePopoverTargetUuid() {
        return pinnedOverflowPlayerUuid != null ? pinnedOverflowPlayerUuid : hoveredOverflowPlayerUuid;
    }

    private void renderOverflowModifierPopover(GuiGraphics g, Font font, int screenW, int screenH,
                                               int mx, int my, float dt, float overlay, boolean anim) {
        popoverTagBounds.clear();
        if (geometry == null) {
            displayedPopoverUuid = null;
            popoverPresence = 0.0f;
            return;
        }

        UUID wantedId = activePopoverTargetUuid();
        // Keep hover-opened popover alive while cursor moves inside the open popover buffer box
        if (wantedId == null && displayedPopoverUuid != null && popoverPresence > 0.05f
                && inRect(mx, my, popoverX - 8, popoverY - 8, popoverW + 16, popoverH + 16)) {
            wantedId = displayedPopoverUuid;
            hoveredOverflowPlayerUuid = displayedPopoverUuid;
        }

        boolean dismissing;
        UUID renderTargetId;
        if (wantedId != null) {
            dismissing = false;
            if (!Objects.equals(displayedPopoverUuid, wantedId)) {
                displayedPopoverUuid = wantedId;
                popoverPresence = anim ? 0.08f : 1.0f;
            } else {
                popoverPresence = anim
                        ? Math.min(1.0f, popoverPresence + dt / (POPOVER_OPEN_MS / 1000.0f))
                        : 1.0f;
            }
            renderTargetId = displayedPopoverUuid;
        } else {
            if (displayedPopoverUuid == null || !anim) {
                displayedPopoverUuid = null;
                popoverPresence = 0.0f;
                return;
            }
            dismissing = true;
            popoverPresence = Math.max(0.0f, popoverPresence - dt / (POPOVER_CLOSE_MS / 1000.0f));
            if (popoverPresence <= 0.004f) {
                displayedPopoverUuid = null;
                popoverPresence = 0.0f;
                return;
            }
            renderTargetId = displayedPopoverUuid;
        }

        int cardIdx = -1;
        PassengerEntry targetEntry = null;
        for (int i = 0; i < filteredEntries.size(); i++) {
            if (filteredEntries.get(i).uuid().equals(renderTargetId)) {
                cardIdx = i;
                targetEntry = filteredEntries.get(i);
                break;
            }
        }
        if (targetEntry == null || targetEntry.visibleModifiers().size() < 3) {
            pinnedOverflowPlayerUuid = null;
            displayedPopoverUuid = null;
            popoverPresence = 0.0f;
            return;
        }

        int cardX = geometry.cardX(cardIdx);
        int cardY = Math.round(geometry.gridY() + geometry.cardLocalY(cardIdx) - scroll);
        List<SREModifier> mods = targetEntry.visibleModifiers();
        PopoverLayout pop = solvePopoverRect(
                screenW, screenH, cardX, cardY, geometry.cardW(), geometry.cardH(), mods.size());
        int pad = pop.pad();
        int rowH = pop.rowH();
        int rowGap = pop.rowGap();
        int visibleRows = Math.min(mods.size(), pop.visibleRows());
        boolean placedBelow = pop.placedBelow();
        popoverX = pop.x();
        popoverY = pop.y();
        popoverW = pop.width();
        popoverH = pop.height();

        float popAlpha = evaluatePopoverAlpha(popoverPresence, !anim);
        float effOverlay = Mth.clamp(overlay * popAlpha, 0.0f, 1.0f);
        if (effOverlay <= 0.006f) {
            return;
        }
        float popScale = evaluatePopoverScale(popoverPresence, !anim);
        float anchorX = popoverX + popoverW - 14.0f;
        float anchorY = placedBelow ? popoverY : (popoverY + popoverH);

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 260.0f);
        if (Math.abs(popScale - 1.0f) > 0.001f) {
            g.pose().translate(anchorX, anchorY, 0.0f);
            g.pose().scale(popScale, popScale, 1.0f);
            g.pose().translate(-anchorX, -anchorY, 0.0f);
        }
        try {
            float shadowRight = Math.min(screenW - POPOVER_RIGHT_MARGIN, popoverX + popoverW + 2.5f);
            float shadowBottom = Math.min(screenH - POPOVER_BOTTOM_RESERVE, popoverY + popoverH + 3.0f);
            GuiGeo bg = GuiGeo.begin(g);
            if (shadowRight > popoverX + 2.5f && shadowBottom > popoverY + 3.0f) {
                bg.rect(popoverX + 2.5f, popoverY + 3.0f, shadowRight, shadowBottom,
                        DecoArt.a(0xFF050302, 0.52f * effOverlay));
            }
            DecoArt.softChamferBox(bg, popoverX, popoverY, popoverW, popoverH, 3.0f,
                    DecoArt.a(DecoArt.PAPER_TOP, 0.98f * effOverlay),
                    DecoArt.a(DecoArt.PAPER_BOT, 0.98f * effOverlay),
                    DecoArt.a(DecoArt.BRASS_BRIGHT, 0.95f * effOverlay), effOverlay);
            bg.end();

            Component hdr = Component.translatable("screen.habitrain_core.passenger_manifest.popover_title",
                    targetEntry.name(), mods.size());
            float hs = TicketArt.crisp(0.70f);
            int hdrColor = DecoArt.a(DecoArt.PAPER_INK_SEPIA, effOverlay);
            if (NocturnalMotion.isSafeTextAlpha(hdrColor)) {
                DecoArt.scaled(g, font, TicketArt.fitAsciiDots(font, hdr, (popoverW - pad * 2) / hs),
                        popoverX + pad, popoverY + Math.max(3.5f, pad - 2.0f), hs,
                        hdrColor, false);
            }

            int ry = popoverY + pad + pop.headerBlockH() - 1;
            for (int i = 0; i < visibleRows; i++) {
                SREModifier mod = mods.get(i);
                int rx = popoverX + pad;
                int rw = popoverW - pad * 2;
                TagBounds tb = new TagBounds(rx, ry, rw, rowH, mod, 0);
                if (!dismissing) {
                    popoverTagBounds.add(tb);
                }

                String hvKey = "pop#" + targetEntry.uuid() + "#" + i;
                boolean over = !dismissing && tb.contains(mx, my);
                float hv = modifierTagHoverMap.getOrDefault(hvKey, 0.0f);
                hv = anim ? DecoArt.approach(hv, over ? 1.0f : 0.0f, dt, 22.0f) : (over ? 1.0f : 0.0f);
                modifierTagHoverMap.put(hvKey, hv);

                drawSingleBaggageTag(g, font, mod, rx, ry, rw, rowH, hv, false, effOverlay, anim);
                if (over) {
                    pendingTooltipLines = buildModifierTooltip(mod);
                    pendingTooltipAccent = RoleArchiveCatalog.waxColorOnPaper(mod);
                }
                ry += rowH + rowGap;
            }
        } finally {
            g.pose().popPose();
        }
    }

    private static void drawCompactEliminationStamp(GuiGraphics g, Font font, float cx, float cy,
                                                    Component text, float rotDeg, float slamProgress,
                                                    int color, float alpha) {
        float impact = slamProgress >= 1.0f ? 1.0f : 1.0f + (1.0f - DecoArt.easeOutCubic(slamProgress)) * 0.38f;
        float visA = alpha * (slamProgress >= 1.0f ? 1.0f : DecoArt.clamp01(slamProgress * 2.6f));
        float sc = TicketArt.crisp(0.56f);
        float w = font.width(text) * sc + 5.5f;
        float h = 8.4f;

        g.pose().pushPose();
        try {
            g.pose().translate(cx, cy, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(rotDeg));
            g.pose().scale(impact, impact, 1.0f);
            GuiGeo sb = GuiGeo.begin(g);
            sb.rect(-w * 0.5f + 0.5f, -h * 0.5f + 0.5f, w * 0.5f - 0.5f, h * 0.5f - 0.5f,
                    DecoArt.a(0xFFF6EAD0, 0.88f * visA));
            sb.end();
            ArchiveMaterial.tinted(g, ArchiveMaterial.RUBBER_STAMP_FRAME,
                    -w * 0.5f, -h * 0.5f, w, h, color, visA * 0.96f);
            DecoArt.scaled(g, font, text, -font.width(text) * sc * 0.5f, -3.8f * sc,
                    sc, DecoArt.a(color, visA), false);
        } finally {
            g.pose().popPose();
        }
    }

    private static void renderBrassLatencyBars(GuiGraphics g, int x, int y, int w, int h,
                                               int latencyMs, boolean burgundy, float alpha) {
        int bars = latencyMs <= 0 ? 4
                : (latencyMs < 90 ? 4 : (latencyMs < 180 ? 3 : (latencyMs < 320 ? 2 : 1)));
        int litCol = bars >= 3
                ? (burgundy ? DecoArt.BRASS_HI : 0xFF2E7D5B)
                : (bars == 2 ? 0xFFC68B34 : DecoArt.POSTMARK_RED);
        int dimCol = burgundy ? 0x55E2BDC0 : 0x44786240;

        GuiGeo bg = GuiGeo.begin(g);
        float barW = 1.6f;
        float step = (w - barW) / 3.0f;
        for (int i = 0; i < 4; i++) {
            float bh = h * (0.34f + 0.22f * i);
            float bx = x + i * step;
            float by = y + h - bh;
            int col = i < bars ? DecoArt.a(litCol, 0.92f * alpha) : DecoArt.a(dimCol, 0.55f * alpha);
            bg.rect(bx, by, bx + barW, y + h, col);
        }
        bg.end();
    }

    private static void renderFooterPlaque(GuiGraphics g, Font font, ManifestGeometry geo,
                                           float overlay, boolean interactiveMode, float unlockPulse) {
        Component guide = Component.translatable(interactiveMode
                ? "screen.habitrain_core.passenger_manifest.footer_interactive"
                : "screen.habitrain_core.passenger_manifest.footer_peek");
        float sc = TicketArt.crisp(geo.compact() ? 0.68f : 0.78f);
        int plaqueW = Math.min(geo.ledgerW() - 12, Math.round(font.width(guide) * sc) + 26);
        int plaqueX = geo.ledgerX() + (geo.ledgerW() - plaqueW) / 2;
        int plaqueH = geo.footerH();
        int plaqueY = geo.footerY();

        GuiGeo fg = GuiGeo.begin(g);
        int rim = DecoArt.mix(interactiveMode ? DecoArt.BRASS_HI : DecoArt.BRASS_BRIGHT, 0xFFFFF0C2, unlockPulse);
        DecoArt.softChamferBox(fg, plaqueX, plaqueY, plaqueW, plaqueH, 2.8f,
                DecoArt.a(0xFF182640, 0.92f * overlay),
                DecoArt.a(0xFF0D1526, 0.96f * overlay),
                DecoArt.a(rim, 0.90f * overlay), overlay);
        fg.diamond(plaqueX + 6.0f, plaqueY + plaqueH * 0.5f, 1.4f, 1.4f, DecoArt.a(rim, 0.90f * overlay));
        fg.diamond(plaqueX + plaqueW - 6.0f, plaqueY + plaqueH * 0.5f, 1.4f, 1.4f, DecoArt.a(rim, 0.90f * overlay));
        fg.end();

        Component fitted = TicketArt.fit(font, guide, (plaqueW - 20) / sc);
        DecoArt.scaled(g, font, fitted,
                plaqueX + (plaqueW - font.width(fitted) * sc) * 0.5f,
                plaqueY + (plaqueH - 8.0f * sc) * 0.5f + 0.4f,
                sc, DecoArt.a(interactiveMode ? DecoArt.BRASS_HI : DecoArt.INK_BRIGHT, overlay), true);
    }

    private static void renderBrassScrollbar(GuiGraphics g, int x, int y, int h,
                                             float scroll, float maxScroll, int contentH,
                                             int mx, int my, boolean dragging, float alpha) {
        if (maxScroll <= 0.5f || h <= 16) {
            return;
        }
        float ratio = Mth.clamp(h / (float) Math.max(1, contentH), 0.08f, 1.0f);
        float thumbH = Math.max(SCROLL_MIN_THUMB, h * ratio);
        float track = Math.max(1.0f, h - thumbH);
        float thumbY = y + (scroll / maxScroll) * track;
        boolean over = dragging || inRect(mx, my, x - 2, y, SCROLL_W + 4, h);

        GuiGeo sg = GuiGeo.begin(g);
        sg.rect(x + 1.0f, y, x + SCROLL_W - 1.0f, y + h, DecoArt.a(DecoArt.PAPER_RULE, 0.28f * alpha));
        DecoArt.softChamferBox(sg, x, thumbY, SCROLL_W, thumbH, 1.4f,
                DecoArt.a(over ? DecoArt.BRASS_HI : DecoArt.BRASS_BRIGHT, 0.92f * alpha),
                DecoArt.a(over ? DecoArt.BRASS_BRIGHT : DecoArt.BRASS_MID, 0.95f * alpha),
                DecoArt.a(DecoArt.BRASS_DARK, 0.85f * alpha), alpha);
        sg.end();
    }

    private static List<Component> buildRoleTooltip(SRERole role, @Nullable RoleFactionDisplay factionDisplay) {
        List<Component> lines = new ArrayList<>(4);
        lines.add(Component.literal(RoleUtils.getRoleName(role).getString()).withStyle(ChatFormatting.BOLD));
        if (factionDisplay != null) {
            lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_faction",
                    Component.translatable(factionDisplay.translationKey())));
        }
        Component desc = RoleUtils.getRoleSimpleDescription(role);
        if (desc != null && !desc.getString().isBlank()) {
            lines.add(RoleArchiveTabs.editorialInk(desc, DecoArt.PAPER_INK_BODY));
        }
        lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_click_archive"));
        return lines;
    }

    private static List<Component> buildModifierTooltip(SREModifier mod) {
        List<Component> lines = new ArrayList<>(3);
        Component name = RoleUtils.getModifierName(mod);
        lines.add(Component.literal(name != null ? name.getString() : "").withStyle(ChatFormatting.BOLD));
        Component desc = RoleUtils.getModifierSimpleDescription(mod);
        if (desc != null && !desc.getString().isBlank()) {
            lines.add(RoleArchiveTabs.editorialInk(desc, DecoArt.PAPER_INK_BODY));
        }
        lines.add(Component.translatable("screen.habitrain_core.passenger_manifest.tooltip_click_modifier"));
        return lines;
    }

    private static void renderCottonTooltip(GuiGraphics g, Font font, int screenW, int screenH,
                                            int mx, int my, List<Component> lines, int accent, float overlay) {
        int maxWrapW = Math.min(220, screenW - 28);
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        List<Boolean> isHintLine = new ArrayList<>();
        int maxLineW = 60;
        for (int i = 0; i < lines.size(); i++) {
            boolean lastHint = (i == lines.size() - 1 && lines.size() >= 3);
            for (FormattedCharSequence seq : font.split(lines.get(i), maxWrapW)) {
                wrapped.add(seq);
                isHintLine.add(lastHint);
                maxLineW = Math.max(maxLineW, font.width(seq));
            }
        }
        int padX = 8;
        int padY = 6;
        int lineStep = 10;
        int boxW = maxLineW + padX * 2;
        int boxH = padY * 2 + wrapped.size() * lineStep;
        int tx = mx + 12;
        int ty = my - 8;
        if (tx + boxW > screenW - 6) {
            tx = Math.max(6, mx - boxW - 10);
        }
        if (ty + boxH > screenH - 6) {
            ty = Math.max(6, screenH - boxH - 6);
        }
        if (ty < 6) {
            ty = 6;
        }

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 320.0f);
        try {
            GuiGeo bg = GuiGeo.begin(g);
            bg.rect(tx + 2.5f, ty + 3.0f, tx + boxW + 3.0f, ty + boxH + 3.5f,
                    DecoArt.a(0xFF040302, 0.56f * overlay));
            DecoArt.softChamferBox(bg, tx, ty, boxW, boxH, 2.6f,
                    DecoArt.a(DecoArt.PAPER_TOP, 0.98f * overlay),
                    DecoArt.a(DecoArt.PAPER_BOT, 0.98f * overlay),
                    DecoArt.a(accent, 0.92f * overlay), overlay);
            bg.rect(tx + 1.2f, ty + 2.5f, tx + 2.8f, ty + boxH - 2.5f, DecoArt.a(accent, 0.92f * overlay));
            bg.end();

            for (int i = 0; i < wrapped.size(); i++) {
                int col = isHintLine.get(i)
                        ? accent
                        : (i == 0 ? DecoArt.PAPER_INK_TITLE : DecoArt.PAPER_INK_BODY);
                DecoArt.text(g, font, wrapped.get(i), tx + padX, ty + padY + i * lineStep,
                        DecoArt.a(col, overlay), false);
            }
        } finally {
            g.pose().popPose();
        }
    }

    // ==================== 精确鼠标命中与滚动条拖拽 ====================

    public @Nullable HitTarget hitTest(Font font, double mx, double my, int screenW, int screenH) {
        if (geometry == null || closingAtMs >= 0L) {
            return null;
        }
        int x = (int) Math.round(mx);
        int y = (int) Math.round(my);

        // 1. 优先命中已展开的 +N 词条折叠浮层
        UUID popTargetId = activePopoverTargetUuid();
        if (popTargetId != null && !popoverTagBounds.isEmpty()
                && inRect(x, y, popoverX, popoverY, popoverW, popoverH)) {
            PassengerEntry owner = findFilteredByUuid(popTargetId);
            if (owner != null) {
                for (TagBounds tb : popoverTagBounds) {
                    if (tb.modifier() != null && tb.contains(mx, my)) {
                        return new HitTarget.ModifierBaggageTag(owner, tb.modifier());
                    }
                }
            }
            return new HitTarget.OverflowModifiersTag(owner != null ? owner : filteredEntries.getFirst());
        }

        // 2. 顶栏按钮与左上角 3D 黄铜阅读台灯开关
        if (inRect(x, y, geometry.closeBtnX(), geometry.topBtnY(), geometry.closeBtnW(), geometry.topBtnH())) {
            return new HitTarget.CloseButton();
        }
        if (inRect(x, y, geometry.perfBtnX(), geometry.topBtnY(), geometry.perfBtnW(), geometry.topBtnH())) {
            return new HitTarget.ToggleLightweightButton();
        }
        if (backdrop.lamp().hitTest(mx, my, screenW, screenH)) {
            return new HitTarget.LampSwitch();
        }

        // 3. 搜索框与清空按钮
        if (!searchQuery.isEmpty()
                && inRect(x, y, geometry.searchX() + geometry.searchW() - 13, geometry.searchY(), 13, geometry.searchH())) {
            return new HitTarget.ClearSearchButton();
        }
        if (inRect(x, y, geometry.searchX(), geometry.searchY(), geometry.searchW(), geometry.searchH())) {
            return new HitTarget.SearchBoxArea();
        }

        // 4. 筛选耳片
        for (FilterTab tab : PassengerRoleVisibilityPolicy.visibleFilterTabs(currentGlobalTier)) {
            int ord = tab.ordinal();
            if (tabRectW[ord] > 0 && inRect(x, y, tabRectX[ord], tabRectY[ord], tabRectW[ord], tabRectH[ord])) {
                return new HitTarget.FilterTabChip(tab);
            }
        }

        // 5. 乘员卡片子热区（仅限网格裁剪视口内）
        if (!inRect(x, y, geometry.gridX() - 2, geometry.gridY(), geometry.gridW() + 6, geometry.gridH())) {
            return null;
        }
        for (int i = 0; i < filteredEntries.size(); i++) {
            PassengerEntry entry = filteredEntries.get(i);
            float cardHv = cardHoverMap.getOrDefault(entry.uuid(), 0.0f);
            int cardX = Math.round(geometry.cardX(i) + cardHv * 2.5f);
            int cardY = Math.round(geometry.gridY() + geometry.cardLocalY(i) - scroll);
            if (!inRect(x, y, cardX, cardY, geometry.cardW(), geometry.cardH())) {
                continue;
            }
            boolean hasMods = entry.roleVisible() && !entry.visibleModifiers().isEmpty();
            CardSubLayout sub = solveCardSubLayout(cardX, cardY, geometry.cardW(), geometry.cardH(),
                    hasMods, entry.canPossess());

            if (entry.canPossess() && sub.possessW() > 0
                    && inRect(x, y, sub.possessX(), sub.possessY(), sub.possessW(), sub.possessH())) {
                return new HitTarget.PossessButton(entry);
            }
            // CLASSIFIED 目标严禁响应任何职业/词条点击跳转
            if (entry.roleVisible() && entry.resolvedRole() != null) {
                if (inRect(x, y, sub.roleChipX(), sub.roleChipY(), sub.roleChipW(), sub.roleChipH())) {
                    return new HitTarget.PrimaryRoleChip(entry, entry.resolvedRole());
                }
                if (hasMods) {
                    for (TagBounds tb : solveModifierTagBounds(font, sub, entry.visibleModifiers())) {
                        if (tb.contains(mx, my)) {
                            if (tb.modifier() != null) {
                                return new HitTarget.ModifierBaggageTag(entry, tb.modifier());
                            }
                            return new HitTarget.OverflowModifiersTag(entry);
                        }
                    }
                }
            }
            return new HitTarget.CardBody(entry, i);
        }
        return null;
    }

    public boolean tryBeginScrollbarDrag(double mx, double my) {
        if (geometry == null || maxScroll <= 0.5f) {
            return false;
        }
        if (inRect((int) Math.round(mx), (int) Math.round(my),
                geometry.scrollbarX() - 3, geometry.gridY(), SCROLL_W + 6, geometry.gridH())) {
            draggingScrollbar = true;
            dragStartMouseY = my;
            dragStartScroll = targetScroll;
            return true;
        }
        return false;
    }

    public boolean onMouseDragged(double my) {
        if (!draggingScrollbar || geometry == null || maxScroll <= 0.5f) {
            return false;
        }
        int contentH = Math.max(1, geometry.totalContentHeight(filteredEntries.size()));
        float thumbH = Math.max(SCROLL_MIN_THUMB, geometry.gridH() * Math.min(1.0f, geometry.gridH() / (float) contentH));
        float track = Math.max(1.0f, geometry.gridH() - thumbH);
        targetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartMouseY) / track * maxScroll), 0.0f, maxScroll);
        scroll = targetScroll;
        return true;
    }

    public void onMouseReleased() {
        draggingScrollbar = false;
    }

    public void toggleLampSwitch(double mx, double my, int screenW, int screenH) {
        backdrop.mouseClicked(mx, my, screenW, screenH);
    }

    public void togglePinnedOverflow(UUID playerUuid) {
        if (Objects.equals(pinnedOverflowPlayerUuid, playerUuid)) {
            pinnedOverflowPlayerUuid = null;
        } else {
            pinnedOverflowPlayerUuid = playerUuid;
        }
        ArchiveSounds.toggle();
    }

    public void clearPinnedOverflow() {
        pinnedOverflowPlayerUuid = null;
    }

    public boolean hasPinnedOverflow() {
        return pinnedOverflowPlayerUuid != null;
    }

    /** 审计与边界压测专用：将 40 人舱单直接滚动至指定归一化位置并立即固定打开指定乘员的 {@code +N} 词条浮层。 */
    public void setAuditScrollAndPopover(int screenW, int screenH, float normalizedScroll01, @Nullable UUID popoverUuid) {
        ManifestGeometry geo = solveGeometry(screenW, screenH, filteredEntries.size());
        this.geometry = geo;
        this.maxScroll = geo.maxScrollFor(filteredEntries.size());
        float clampedScroll = Mth.clamp(normalizedScroll01, 0.0f, 1.0f) * this.maxScroll;
        this.targetScroll = clampedScroll;
        this.scroll = clampedScroll;
        this.pinnedOverflowPlayerUuid = popoverUuid;
        this.displayedPopoverUuid = popoverUuid;
        this.popoverPresence = popoverUuid != null ? 1.0f : 0.0f;
    }

    private @Nullable PassengerEntry findFilteredByUuid(UUID id) {
        for (PassengerEntry e : filteredEntries) {
            if (e.uuid().equals(id)) {
                return e;
            }
        }
        return null;
    }

    private static int filterAccentColor(FilterTab tab) {
        return switch (tab) {
            case ALL -> 0xFFD0A658;
            case ALIVE -> 0xFF2E7D5B;
            case ELIMINATED -> 0xFF8C6E3B;
            case INNOCENT -> 0xFF2E7D5B;
            case VIGILANTE -> 0xFF2F5E8E;
            case NEUTRAL -> 0xFFC68B34;
            case KILLER -> 0xFFA62B38;
            case MODIFIED -> 0xFF6B5B95;
        };
    }

    private static boolean inRect(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    @Override
    public void close() {
        resetSessionState();
        backdrop.close();
    }
}
