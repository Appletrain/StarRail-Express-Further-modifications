package com.habitrain.core.client.gui;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.EliminatedRestPromptState;
import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.gui.menu.MenuPermissions;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import io.wifi.starrailexpress.api.registry.RoleAssets;
import io.wifi.starrailexpress.cca.AutoStartComponent;
import io.wifi.starrailexpress.cca.ParticipationComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.client.util.ClientKeyEdgeGuard;
import io.wifi.utils.client.betterrender.OptimizedTextRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;

/**
 * 背包「乘车凭证」页：替换上游等待开局时的背包面板。
 *
 * <p>正中是一张深蓝车票（照片窗里是跟随鼠标的玩家模型、旅客信息、候车路线、本局参与打孔、随身行李
 * 快捷栏；副券上是翻牌时钟、检票戳与条码）。上游的便捷菜单项被做成齿孔邮票，一半插在票的上沿后、
 * 一半插在下沿后：悬停抽出、点击盖邮戳后执行原动作。
 * 车票、衬纸与邮票位置不随鼠标移动；只有选中或操作邮票时才给予交互反馈。</p>
 *
 * <p>整页按设计单位（DU）排版，再乘布局缩放 {@code k}；k 取到「k × GUI 缩放」为整数，
 * 保证像素字与物品贴图清晰。菜单项来自上游按钮列表，新增项会自动多出一枚邮票，
 * 一页放不下时分页（滚轮切换）。</p>
 */
public final class TicketInventoryLayer implements GuiEventListener, NarratableEntry {
    public static void registerPanels() {
        TicketMenuAdapter.register();
        TicketRolePanels.register();
        io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen.registerPanelAdapter(TicketRolePanels::new);
    }

    // ---- 票面（DU）----
    private static final float TICKET_W = 324.0f;
    private static final float TICKET_H = 152.0f;
    private static final float STUB_X = 238.0f;
    private static final float PHOTO_X = 14.0f;
    private static final float PHOTO_Y = 28.0f;
    private static final float PHOTO_W = 50.0f;
    private static final float PHOTO_H = 76.0f;
    private static final float FACING_X = PHOTO_X + 4, FACING_Y = PHOTO_Y + 48;
    private static final float FACING_W = PHOTO_W - 8, FACING_H = 15;
    // 旧版 2D 平面车票底缘低调黄铜切换条：紧贴相框底内侧并避让右下角钢印 (61, 100, r=8.2)
    private static final float CLASSIC_BTN_X = PHOTO_X + 2.5f;
    private static final float CLASSIC_BTN_Y = PHOTO_Y + PHOTO_H - 13.0f;
    private static final float CLASSIC_BTN_W = 34.5f;
    private static final float CLASSIC_BTN_H = 11.0f;
    private static final float INFO_X = 74.0f;
    private static final float BODY_RIGHT = 226.0f;
    private static final float SLOT_X0 = 29.0f;
    private static final float SLOT_Y = 123.0f;
    private static final float SLOT_PITCH = 20.0f;
    private static final float CHECK_Y = 84.0f;
    // ---- 邮票（DU）----
    private static final float STAMP_W = 48.0f;
    private static final float STAMP_H = 60.0f;
    private static final float PEEK = 49.0f;
    private static final float PEEK_HOVER = 57.0f;
    private static final float ROW_MARGIN = 14.0f;
    private static final float REST_GAP = 7.0f;
    /** 不压叠：同排最多放到邮票不重叠为止，其余分页。 */
    private static final float MIN_PITCH = 49.0f;
    // ---- 时间轴（毫秒）----
    private static final long ENTER_MS = 540L;
    private static final long STAMP_START_MS = 300L;
    private static final long STAMP_STAGGER_MS = 42L;
    private static final long STAMP_IN_MS = 360L;
    private static final long ITEM_START_MS = 470L;
    private static final long ITEM_STAGGER_MS = 30L;
    private static final long ITEM_DROP_MS = 180L;
    private static final long NAME_START_MS = 360L;
    private static final long CLOCK_AT_MS = 540L;
    private static final long CHECK_AT_MS = 700L;
    private static final long ACTION_DELAY_MS = 200L;
    private static final long REENTRY_MS = 260L;
    private static final long PUNCH_MS = 420L;
    private static final long PHOTO_SWEEP_MS = 380L;
    private static final long PHOTO_REVEAL_MS = 260L;
    private static final long WAITING_STATUS_FADE_DELAY_MS = 60L;
    private static final long WAITING_STATUS_FADE_MS = 320L;
    private static final long WAITING_STATUS_REENTRY_FADE_MS = 220L;
    private static final float WAITING_STATUS_COMPACT_CEILING = 38.0f;
    private static final float WAITING_STATUS_SMALL_TEXT_CEILING = 26.0f;

    private static final TicketArt.Palette PALETTE = TicketArt.SAPPHIRE;
    private static final String TASK_SETTINGS_KEY = "screen.habitrain_core.task_settings";
    private static final String MAP_ROTATION_KEY = "screen.limited_inventory.menu.map_rotation";
    private static final String ROLE_ROSTER_KEY = "screen.limited_inventory.menu.roster";
    private static final String PARTICIPATE_HINT_KEY = "screen.limited_inventory.button.participate.hover_text";

    private final Minecraft mc = Minecraft.getInstance();
    private final TicketPerformanceButton modeButton;
    private final List<Stamp> stamps = new ArrayList<>();
    /** Source order is independent of the visual order used for rendering and keyboard navigation. */
    private final List<Stamp> sourceOrder = new ArrayList<>();
    private final Set<String> visited = new HashSet<>();
    private final RailArt.FlapBoard clock = new RailArt.FlapBoard();
    private final TicketClockText clockText = new TicketClockText();
    private final TicketTextCache texts = new TicketTextCache();
    private final GuiGeo.CachedMesh paperMesh = new GuiGeo.CachedMesh();
    private final int[][] slotPositions = new int[9][2];
    private final boolean[] slotVisible = new boolean[9];
    private boolean lightweight;
    private UUID passengerId;
    private String passengerName;
    private String serialDigits = "";
    private Component serialLabel, serialNumber, carLabel, seatLabel, gateLabel, nameLabel, revealedName;
    private int revealedCharacters = -1;
    private String dateString;
    private Component dateLabel;
    private TicketArt.Shape shape = TicketArt.Shape.of(TICKET_W, TICKET_H, STUB_X / TICKET_W);
    private Button participation;

    private long openedAt = -1L;
    private long reentryAt = -1L;
    private long lastFrameAt = -1L;
    private long stampIntroAt = -1L;
    private boolean failed;
    private boolean showing;
    private boolean focused;

    // 布局（GUI 坐标）
    private boolean spatial;
    private float spatialBlend;
    private boolean facingHovered;
    private float viewModeHover;
    private float photoAreaHover;
    private long photoSweepAt = -1L;
    private long photoRevealAt = -1L;
    private int width;
    private int height;
    private float k = 1.0f;
    private float viewX;
    private float viewY;
    private float centerX;
    private float centerY;
    private int ticketX;
    private int ticketY;
    private float ticketRot;
    private float ticketAlpha = 1.0f;
    private float closeProgress;
    private long lightweightSince = -1L;
    private float motionScale = 1.0f;

    // 邮票分页与交互
    private int page;
    private int pages = 1;
    private int perPage = 1;
    private int hovered = -1;
    private int keyboardIndex = -1;
    private int previousMouseX = Integer.MIN_VALUE;
    private int previousMouseY = Integer.MIN_VALUE;
    private long lastSlideSoundAt;
    private Stamp pending;
    private long pendingAt;
    private final float[] pager = new float[6];

    private static volatile boolean occupyingScreen;

    public static boolean isOccupyingScreen() {
        return occupyingScreen;
    }

    // 本局参与
    private Boolean participating;
    private long participationChangedAt = -1L;
    private long participationRequestedAt = -1L;
    private int participationHover = -1;
    private final float[][] participationBoxes = new float[2][4];

    // ==================== 生命周期 ====================

    public TicketInventoryLayer(TicketPerformanceButton modeButton) {
        this.modeButton = modeButton;
    }

    /** 屏幕 init 时调用：按上游按钮重建邮票。保留已盖过邮戳的记录，返回时仍是「用过的」邮票。 */
    public void rebuild(List<? extends Button> menu, Button participation) {
        releaseResources();
        modeButton.refreshLabel();
        this.participation = participation;
        List<Stamp> previous = new ArrayList<>(stamps);
        stamps.clear();
        List<Button> buttons = new ArrayList<>(menu);
        buttons.add(modeButton);
        int number = 0;
        for (Button button : buttons) {
            if (button == null) {
                continue;
            }
            Component label = button.getMessage();
            String key = button == modeButton ? TicketPerformanceButton.KEY : keyOf(button);
            Stamp stamp = new Stamp(button, label, key, iconFor(key), inkFor(key, number), ++number);
            for (Stamp old : previous) {
                if (old.key.equals(key)) {
                    stamp.yaw = old.yaw;
                    stamp.clickedAt = old.clickedAt;
                    break;
                }
            }
            stamps.add(stamp);
        }
        sourceOrder.clear();
        sourceOrder.addAll(stamps);
        pending = null;
        hovered = -1;
        keyboardIndex = -1;
        if (openedAt >= 0L) {
            reentryAt = Util.getMillis();
            stampIntroAt = reentryAt + 40L;
        }
    }

    /** Pick up entries added/relabelled by other mods after this screen's init callback. */
    public void sync(List<? extends Button> menu, Button participation) {
        modeButton.refreshLabel();
        menu = menu.stream().filter(java.util.Objects::nonNull).toList();
        boolean changed = this.participation != participation || menu.size() + 1 != sourceOrder.size();
        for (int i = 0; !changed && i < menu.size(); i++) {
            Button source = menu.get(i);
            changed = source != sourceOrder.get(i).source || !source.getMessage().equals(sourceOrder.get(i).label);
        }
        if (changed) {
            rebuild(menu, participation);
            layout(width, height);
        }
        // Updating the local mode must not replay every stamp's entrance or discard keyboard focus.
        Stamp mode = sourceOrder.getLast();
        if (!mode.label.equals(modeButton.getMessage())) {
            mode.label = modeButton.getMessage();
            mode.face = null;
            mode.art.close();
        }
    }

    void setSpatialState(boolean enabled, float blend, int width, int height) {
        spatialBlend = enabled ? Mth.clamp(blend, 0.0f, 1.0f) : 0.0f;
        if (spatial == enabled) return;
        spatial = enabled;
        facingHovered = false;
        if (!hasViewModeButton() && keyboardIndex == facingIndex()) keyboardIndex = -1;
        hovered = participationHover = -1;
        pager[0] = -1;
        java.util.Arrays.fill(slotVisible, false);
        layout(width, height);
    }

    void triggerPhotoSweep(long now) {
        if (motionScale > 0.01f) {
            photoSweepAt = now;
        }
    }

    void finishTransitionToFlat(long now, boolean animateReveal) {
        if (openedAt < 0L || now - openedAt < 2000L) {
            openedAt = now - 2000L;
        }
        reentryAt = -1L;
        photoSweepAt = -1L;
        photoRevealAt = animateReveal && motionScale > 0.01f ? now : -1L;
    }

    // Camera motion under a stationary cursor must not cancel Tab/arrow focus.
    void screenPointer(double x, double y) {
        int mx = Mth.floor(x), my = Mth.floor(y);
        if (mx != previousMouseX || my != previousMouseY) keyboardIndex = -1;
        previousMouseX = mx;
        previousMouseY = my;
    }

    /** init / resize 时按屏幕尺寸重新排版。 */
    public void layout(int width, int height) {
        releaseResources();
        this.width = width;
        this.height = height;
        double gs = TicketArt.safeGuiScale();
        k = spatial ? SpatialInventoryMath.K : layoutScale(width, height, 1.6f);
        centerX = (float) (Math.round(width / 2.0 * gs) / gs);
        centerY = (float) (Math.round(height / 2.0 * gs) / gs);
        shape = TicketArt.Shape.of(TICKET_W, TICKET_H, STUB_X / TICKET_W);
        float rowWidth = TICKET_W - ROW_MARGIN * 2.0f;
        int perRow = Math.max(1, (int) ((rowWidth - STAMP_W) / MIN_PITCH) + 1);
        perPage = perRow * 2;
        stamps.clear();
        stamps.addAll(sourceOrder);
        TicketUiGeometry.sortStampRows(stamps, perPage, stamp -> stamp.restricted);
        pages = TicketUiGeometry.pages(stamps.size(), perPage);
        page = Mth.clamp(page, 0, pages - 1);
        for (Stamp stamp : stamps) {
            stamp.face = null;
        }
    }

    /**
     * 布局缩放：为完全抽出的邮票与底部导航预留 470×300 的画幅，并优先对齐物理像素，
     * 这样像素字与物品贴图的每个像素都落在整数个屏幕像素上。
     */
    static float layoutScale(int width, int height, float cap) {
        return TicketUiGeometry.scale(width, height, Minecraft.getInstance().getWindow().getGuiScale(), cap);
    }

    /** 本帧是否由车票页接管（等待开局状态）；对局中鼠标事件全部放行给上游。 */
    public void setShowing(boolean showing) {
        this.showing = showing;
        boolean nextOccupying = showing && !failed;
        if (occupyingScreen != nextOccupying) {
            occupyingScreen = nextOccupying;
            OptimizedTextRenderer.INSTANCE.markTickDirty();
        }
        if (!showing) {
            pending = null;
            hovered = -1;
            keyboardIndex = -1;
            focused = false;
        }
    }

    public boolean usable() {
        return !failed;
    }

    public void setLightweight(boolean lightweight) {
        if (this.lightweight == lightweight) return;
        this.lightweight = lightweight;
        lightweightSince = lightweight && openedAt >= 0L ? Util.getMillis() : -1L;
        if (lightweight) {
            facingHovered = false;
            viewModeHover = 0.0f;
            photoAreaHover = 0.0f;
            if (keyboardIndex == facingIndex()) keyboardIndex = -1;
        }
        pending = null;
        releaseResources();
    }

    /** May be called repeatedly, including before returning from a child screen. */
    public void releaseResources() {
        paperMesh.close();
        for (Stamp stamp : stamps) stamp.art.close();
    }

    /** 渲染出错时退回上游面板，避免整个背包无法使用。 */
    public void fail(Throwable error) {
        if (!failed) {
            failed = true;
            if (occupyingScreen) {
                occupyingScreen = false;
                OptimizedTextRenderer.INSTANCE.markTickDirty();
            }
            releaseResources();
            HabiTrainCore.LOGGER.error("车票背包页渲染失败，已退回上游背包面板", error);
        }
    }

    /** 屏幕 tick：执行盖完邮戳后延迟的菜单动作。 */
    public void tick() {
        if (showing && !failed && pending != null && Util.getMillis() >= pendingAt) {
            Stamp stamp = pending;
            pending = null;
            // Permission may change during the brief postmark animation.
            if (!isLocked(stamp)) stamp.source.onPress();
        }
    }

    // ==================== 快捷栏槽位 ====================

    /** 第 i 个快捷栏槽位物品左上角的 GUI 坐标；入场时物品逐个落入，未落入前返回 null。 */
    public int[] slotPosition(int i) {
        return i >= 0 && i < 9 && slotVisible[i] ? slotPositions[i] : null;
    }

    // Same one-unit tolerance as LimitedHandledScreen.isPointWithinBounds, including
    // the live item drop offset. A hidden or still rotating slot cannot start a drag.
    private boolean overSlot(int i, double mouseX, double mouseY) {
        int[] pos = slotPosition(i);
        if (pos == null) return false;
        int size = Math.round(16 * k);
        return mouseX >= pos[0] - 1 && mouseX < pos[0] + size + 1
                && mouseY >= pos[1] - 1 && mouseY < pos[1] + size + 1;
    }

    public boolean overHotbar(double mouseX, double mouseY) {
        for (int i = 0; i < 9; i++) {
            if (overSlot(i, mouseX, mouseY)) return true;
        }
        return false;
    }

    private void updateSlotPositions() {
        for (int i = 0; i < 9; i++) updateSlotPosition(i);
    }

    static int slotFrameX(int ticketX, int slotIndex, float scale) {
        return ticketX + Math.round((SLOT_X0 + 1.0f + slotIndex * SLOT_PITCH) * scale);
    }

    static int slotFrameY(int ticketY, float scale) {
        return ticketY + Math.round((SLOT_Y + 1.0f) * scale);
    }

    private void updateSlotPosition(int i) {
        slotVisible[i] = false;
        long now = lastFrameAt;
        if (openedAt < 0L || ticketRot != 0.0f) return;
        // Vanilla items ignore the paper's opacity. Retract them about each slot's centre.
        int inset = Math.round(8 * (k - slotScale()));
        int x = slotFrameX(ticketX, i, k) + inset;
        int y = slotFrameY(ticketY, k) + inset;
        if (reentryAt < 0L && openedAt >= 0L && motionScale > 0.01f) {
            long t = now - openedAt - ITEM_START_MS - i * ITEM_STAGGER_MS;
            if (t < 0L) {
                return;
            }
            if (t < ITEM_DROP_MS) {
                float p = t / (float) ITEM_DROP_MS;
                y -= Math.round(bounceDrop(p) * 9.0f * k);
            }
        }
        slotPositions[i][0] = x;
        slotPositions[i][1] = y;
        slotVisible[i] = true;
    }

    public float slotScale() {
        return k * (1 - closeProgress * closeProgress);
    }

    // ==================== 渲染 ====================

    /** 背景层：背景、衬纸、邮票、车票与槽位框。物品由上游随后画在 {@link #slotPosition} 处。 */
    public void render(GuiGraphics g, int mouseX, int mouseY) {
        render(g, mouseX, mouseY, -1);
    }

    void render(GuiGraphics g, int mouseX, int mouseY, float exitProgress) {
        // Freeze the entrance at its last rendered pose, including an interrupted open.
        closeProgress = Math.max(0, exitProgress);
        long now = exitProgress >= 0 && lastFrameAt >= 0 ? lastFrameAt : Util.getMillis();
        if (openedAt < 0L) {
            openedAt = now;
            stampIntroAt = now + STAMP_START_MS;
            TicketSounds.slide(1.05f);
        }
        float dt = lastFrameAt < 0L ? 0.0f : Math.min(0.1f, (now - lastFrameAt) / 1000.0f);
        lastFrameAt = now;
        Font font = mc.font;
        motionScale = lightweight ? 0 : mc.options.screenEffectScale().get().floatValue();
        // Only the light moves. The ticket, stamps and hit targets share a fixed plane.
        boolean lit = spatial && motionScale > .01f && mouseX >= 0 && mouseY >= 0;
        float follow = spatial ? 1 - (float) Math.exp(-12 * dt) : 1;
        viewX = Mth.lerp(follow, viewX, lit ? Mth.clamp((mouseX - centerX) / (TICKET_W * k * .5f), -1, 1) : 0);
        viewY = Mth.lerp(follow, viewY, lit ? Mth.clamp((mouseY - centerY) / (TICKET_H * k * .5f), -1, 1) : 0);
        clockText.update(System.currentTimeMillis());
        if (texts.refreshLanguage()) {
            for (Stamp stamp : stamps) {
                stamp.face = null;
                stamp.art.close();
            }
        }
        updatePassengerText();

        if (!spatial) screenPointer(mouseX, mouseY);

        placeTicket(now);
        updateSlotPositions();
        updateParticipation(now);
        layoutStamps(now, dt, mouseX, mouseY);
        updateViewModeHover(dt, mouseX, mouseY);

        if (!spatial) drawBackdrop(g, now);
        drawWaitingStatusCapsule(g, font, now);
        if (!lightweight) {
            drawBackingSheets(g, now);
        }
        drawStamps(g, font, now);
        drawTicket(g, font, now, mouseX, mouseY);
        drawSlotFrames(g, now, mouseX, mouseY);
        drawNavigationHint(g, font);
        drawPager(g, font);
    }

    /** 最上层：被截断的邮票全名、无权限提示与参与按钮说明。 */
    public void renderOverlay(GuiGraphics g, int mouseX, int mouseY) {
        renderOverlay(g, mouseX, mouseY, null);
    }

    public void renderOverlay(GuiGraphics g, int mouseX, int mouseY, SpatialInventoryController controller) {
        Font font = mc.font;
        int selected = keyboardIndex >= 0 ? keyboardIndex : hovered;
        if (hasViewModeButton() && (selected == facingIndex() || selected < 0 && facingHovered)) {
            float m = spatialBlend;
            float bx = Mth.lerp(m, CLASSIC_BTN_X, FACING_X);
            float by = Mth.lerp(m, CLASSIC_BTN_Y, FACING_Y);
            float bw = Mth.lerp(m, CLASSIC_BTN_W, FACING_W);
            double ax = ticketX + (bx + bw * 0.5f) * k;
            double ay = ticketY + by * k;
            int tipX = keyboardIndex >= 0 ? Mth.floor(ax) : mouseX;
            int tipY = keyboardIndex >= 0 ? Mth.floor(ay) : mouseY;
            if (spatial && controller != null && controller.displayed() && keyboardIndex >= 0) {
                var anchor = controller.project(ax, ay);
                tipX = anchor.ix();
                tipY = anchor.iy();
            }
            g.renderTooltip(font, font.split(texts.label(facingKey() + ".hint"), 190), tipX, tipY);
            return;
        }
        if (selected >= 0 && selected < stamps.size()) {
            Stamp stamp = stamps.get(selected);
            int tipX = keyboardIndex >= 0 ? Math.round(stamp.gx + STAMP_W * k / 2.0f) : mouseX;
            int tipY = keyboardIndex >= 0 ? Math.round(stamp.top ? stamp.gy : stamp.gy + STAMP_H * k) : mouseY;
            if (spatial && controller != null && controller.displayed() && keyboardIndex >= 0) {
                var anchor = controller.project(tipX, tipY);
                tipX = anchor.ix();
                tipY = anchor.iy();
            }
            if (stamp.source == modeButton) {
                g.renderTooltip(font, font.split(modeButton.description(), 200), tipX, tipY);
                return;
            }
            List<Component> lines = new ArrayList<>();
            if (stamp.truncated) {
                lines.add(stamp.label);
            }
            if (stamp.locked) {
                lines.add(MAP_ROTATION_KEY.equals(stamp.key) && MenuPermissions.canAccessTaskSettings()
                        ? texts.lockedMenuGateHint() : texts.lockedHint());
            }
            if (!lines.isEmpty()) {
                g.renderComponentTooltip(font, lines, tipX, tipY);
            }
        } else if (participationHover >= 0) {
            g.renderTooltip(font, font.split(texts.label(PARTICIPATE_HINT_KEY), 200), mouseX, mouseY);
        }
    }

    // ---------- 票面位置 ----------

    private void placeTicket(long now) {
        float animY;
        float rot;
        float alpha;
        if (reentryAt >= 0L) {
            float e = TransitionFx.clamp01((now - reentryAt) / (float) REENTRY_MS);
            animY = (1.0f - TransitionFx.easeOutCubic(e)) * 12.0f;
            rot = 0.0f;
            alpha = 0.35f + 0.65f * TransitionFx.easeOutCubic(e);
        } else {
            float e = TransitionFx.clamp01((now - openedAt) / (float) ENTER_MS);
            animY = (1.0f - easeOutBack(e)) * 48.0f;
            rot = (1.0f - TransitionFx.easeOutCubic(e)) * -4.5f;
            alpha = TransitionFx.clamp01((now - openedAt) / 170.0f);
        }
        // The panel itself already animates. Keep the inner paper in its safe area.
        if (spatial) { animY = rot = 0; alpha = 1; }
        animY *= motionScale;
        rot *= motionScale;
        if (motionScale <= 0.01f) alpha = 1.0f;
        if (lightweight && !spatial && !LightMotion.disabled()) {
            long since = now - Math.max(openedAt, Math.max(reentryAt, lightweightSince));
            float in = LightMotion.enter(since, 190);
            // Inventory items use vanilla draw calls. Keep their slots legible even on the first frame.
            alpha = LightMotion.waitingAlpha(in, closeProgress);
            animY = 7 * (1 - in) + 7 * closeProgress * closeProgress;
        }
        ticketX = Math.round(centerX - TICKET_W * k / 2.0f);
        ticketY = Math.round(centerY - TICKET_H * k / 2.0f + animY * k);
        ticketRot = Math.abs(rot) < 0.02f ? 0.0f : rot;
        ticketAlpha = alpha;
    }

    // ---------- 背景 ----------

    private void drawBackingSheets(GuiGraphics g, long now) {
        float enter = motionScale <= 0.01f ? 1.0f
                : TransitionFx.easeOutCubic(TransitionFx.clamp01((now - openedAt) / 500.0f));
        float m = spatialBlend;
        float insetX = Mth.lerp(m, 6.0f, 1.5f);
        float insetY = Mth.lerp(m, 4.5f, 1.0f);
        float spread = Mth.lerp(m, 3.0f, 5.5f);
        float dropY = Mth.lerp(m, 0.0f, 3.0f);
        float sheetW = TICKET_W - insetX * 2.0f;
        float sheetH = TICKET_H - insetY * 2.0f;
        for (int layer = 0; layer < 2; layer++) {
            float direction = layer == 0 ? -1.0f : 1.0f;
            float x = ticketX + (insetX + direction * spread) * k;
            float y = ticketY + (insetY + dropY + direction * (1.8f + 1.2f * enter)) * k;
            g.pose().pushPose();
            try {
            g.pose().translate(x, y, 0);
            g.pose().scale(k, k, 1);
            g.pose().translate(sheetW / 2.0f, sheetH / 2.0f, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(direction * (0.85f + 1.8f * (1 - enter)) * motionScale));
            g.pose().translate(-sheetW / 2.0f, -sheetH / 2.0f, 0);
            GuiGeo geo = GuiGeo.begin(g);
            float[] paper = RailArt.chamfer(0, 0, sheetW, sheetH, 5.0f);
            geo.convexV(paper, 0, sheetH, RailArt.a(layer == 0 ? 0xFF1A2D42 : 0xFF2B2336, ticketAlpha * 0.92f),
                    RailArt.a(RailArt.NIGHT_0, ticketAlpha * 0.94f));
            geo.outline(paper, 0.55f, RailArt.a(RailArt.BRASS_DIM, ticketAlpha * 0.62f));
            float edgeY = layer == 0 ? 2.6f : sheetH - 2.6f;
            geo.line(10, edgeY, sheetW - 10, edgeY, 0.4f,
                    RailArt.a(RailArt.BRASS_LIGHT, ticketAlpha * 0.24f));
            geo.end();
            } finally {
                g.pose().popPose();
            }
        }
    }

    /** Renders the 2D midnight starfield backdrop on the live screen during 3D <-> 2D transitions. */
    void renderFlatBackdrop(GuiGraphics g, int screenWidth, int screenHeight, float fade) {
        if (lightweight || fade <= 0.005f || screenWidth <= 0 || screenHeight <= 0) return;
        long now = Util.getMillis();
        if (openedAt < 0L) openedAt = now;
        float flatK = layoutScale(screenWidth, screenHeight, 1.6f);
        double gs = TicketArt.safeGuiScale();
        float cx = (float) (Math.round(screenWidth / 2.0 * gs) / gs);
        float cy = (float) (Math.round(screenHeight / 2.0 * gs) / gs);
        float effectScale = mc.options.screenEffectScale().get().floatValue();
        drawBackdropInternal(g, now, screenWidth, screenHeight, cx, cy, flatK, effectScale, Mth.clamp(fade, 0.0f, 1.0f));
    }

    private void drawBackdrop(GuiGraphics g, long now) {
        if (lightweight) {
            float fade = LightMotion.disabled() ? 1 : LightMotion.enter(now - openedAt, 170) * (1 - closeProgress);
            g.fillGradient(0, 0, width, height, RailArt.a(0xFF192A42, 0.65f * fade),
                    RailArt.a(0xFF050B17, 0.84f * fade));
            return;
        }
        float fade = TransitionFx.clamp01((now - openedAt) / 260.0f);
        drawBackdropInternal(g, now, width, height, centerX, centerY, k, motionScale, fade);
    }

    private void drawBackdropInternal(GuiGraphics g, long now, float w, float h, float cx, float cy,
                                      float scale, float motion, float fade) {
        GuiGeo geo = GuiGeo.begin(g);
        geo.rect(0, 0, w, h, RailArt.a(0xFF060C1A, 0.66f * fade));
        geo.rectV(0, 0, w, h * 0.45f, RailArt.a(RailArt.NIGHT_0, 0.68f * fade), RailArt.a(RailArt.NIGHT_0, 0));
        geo.rectV(0, h * 0.52f, w, h, RailArt.a(RailArt.NIGHT_0, 0), RailArt.a(RailArt.NIGHT_0, 0.76f * fade));
        geo.rectH(0, 0, w * 0.32f, h, RailArt.a(RailArt.NIGHT_0, 0.62f * fade), RailArt.a(RailArt.NIGHT_0, 0));
        geo.rectH(w * 0.68f, 0, w, h, RailArt.a(RailArt.NIGHT_0, 0), RailArt.a(RailArt.NIGHT_0, 0.62f * fade));
        geo.end();

        float time = (now - openedAt) / 1000.0f * motion;
        float hw = w / 2.0f / scale;
        float hh = h / 2.0f / scale;
        g.pose().pushPose();
        try {
        g.pose().translate(cx, cy, 0.0f);
        g.pose().scale(scale, scale, 1.0f);
        GuiGeo glow = GuiGeo.glow(g);
        drawStarfield(glow, time, hw, hh, fade, -hw * 0.66f, -hh * 0.62f);
        glow.end();
        } finally {
            g.pose().popPose();
        }
    }

    /** Flat fallback only. The camera view draws its lights in the world pass. */
    private static void drawStarfield(GuiGeo glow, float time, float hw, float hh, float fade, float dipperX, float dipperY) {
        glow.softGlow(0, 6, TICKET_W * 0.80f, TICKET_H * 1.02f, RailArt.LAMP, Math.round(24 * fade));
        // 星空：用大小与亮度区分远近，位置保持固定（零鼠标视差）
        for (int i = 0; i < 88; i++) {
            float depth = 0.3f + TicketArt.hash(i * 71 + 5) * 0.7f;
            float sx = (TicketArt.hash(i * 13 + 1) * 2.0f - 1.0f) * hw;
            float sy = (TicketArt.hash(i * 29 + 7) * 2.0f - 1.0f) * hh;
            float twinkle = 0.55f + 0.45f * Mth.sin(time * (0.8f + TicketArt.hash(i * 3) * 2.2f) + i);
            float size = 0.35f + depth * 0.62f;
            float a = fade * twinkle * (0.22f + 0.48f * depth);
            glow.diamond(sx, sy, size, size, RailArt.a(i % 7 == 0 ? RailArt.BRASS_LIGHT : 0xFFDCE6FF, a));
            if (i % 11 == 0) {
                glow.softGlow(sx, sy, 3.6f * depth, 3.6f * depth, 0xFFDCE6FF, Math.round(34 * a));
            }
        }
        drawDipper(glow, dipperX, dipperY, Math.min(hw, hh) * 0.36f, time, fade);
        drawShootingStar(glow, time, hw, hh);
    }

    /** 基于车票落定后的静态顶缘计算上方留空，避免入场位移期间导致单排/两排与字号跳变。 */
    static float waitingStatusCeiling(float centerY, float scale) {
        int settledTicketY = Math.round(centerY - TICKET_H * scale / 2.0f);
        return settledTicketY - PEEK_HOVER * scale;
    }

    static boolean isWaitingStatusCompactSingleRow(float topStampCeiling, boolean hasAutoStartText) {
        return topStampCeiling < WAITING_STATUS_COMPACT_CEILING && !hasAutoStartText;
    }

    /** 顶部候车状态胶囊的纯透明度平滑淡入曲线（简洁/低动效模式直接 1.0）。 */
    static float waitingStatusAlpha(long now, long openedAt, long reentryAt, float motionScale) {
        if (motionScale <= 0.01f) {
            return 1.0f;
        }
        if (openedAt < 0L) {
            return 0.0f;
        }
        float progress;
        if (reentryAt >= 0L) {
            progress = TransitionFx.clamp01((now - reentryAt) / (float) WAITING_STATUS_REENTRY_FADE_MS);
        } else {
            progress = TransitionFx.clamp01((now - openedAt - WAITING_STATUS_FADE_DELAY_MS)
                    / (float) WAITING_STATUS_FADE_MS);
        }
        return progress * progress * (3.0f - 2.0f * progress);
    }

    /**
     * 顶部候车状态胶囊：替代被背景暗角压暗的无底托原始 HUD 文字，
     * 使用深午夜切角微胶囊 + 1px 文字阴影 + 高对比度语义色（参与=薄荷绿，旁观=暖珊瑚橙）。
     *
     * <p>单排/多排判定与排版坐标基于车票落定后的静态顶缘，不随入场位移动画跳变；
     * 入场仅作纯透明度平滑淡入。</p>
     */
    private void drawWaitingStatusCapsule(GuiGraphics g, Font font, long now) {
        LocalPlayer player = mc.player;
        if (player == null || player.level() == null || EliminatedRestPromptState.isResting()) {
            return;
        }
        float capsuleAlpha = lightweight ? ticketAlpha : waitingStatusAlpha(now, openedAt, reentryAt, motionScale);
        if (spatial && spatialBlend < 0.999f) {
            capsuleAlpha *= SpatialInventoryMath.smooth((spatialBlend - 0.55f) / 0.45f);
        } else if (!spatial && photoRevealAt >= 0L && motionScale > 0.01f) {
            float p = TransitionFx.clamp01((now - photoRevealAt) / (float) PHOTO_REVEAL_MS);
            capsuleAlpha *= SpatialInventoryMath.smooth(p);
        }
        if (Math.round(255.0f * capsuleAlpha) < 8) {
            return;
        }
        try {
            if (io.wifi.starrailexpress.api.role.RoleClient.inLobbyOrDisconnected()) {
                return;
            }
            var world = player.level();
            SREGameWorldComponent game = SREGameWorldComponent.KEY.get(world);
            if (game.isRunning()) {
                return;
            }
            int count = GameUtils.getParticipatingPlayerCount(world);
            int readyCount = GameUtils.getReadyPlayerCount(world);
            int optedOutCount = GameUtils.getOptedOutPlayerCount(world);
            boolean joined = participating != null ? participating : ParticipationComponent.KEY.get(world).isParticipating(player);

            Component countText = optedOutCount > 0
                    ? Component.translatable("lobby.sre.players.count_with_opted_out", readyCount, count, optedOutCount)
                    : Component.translatable("lobby.sre.players.count", readyCount, count);
            Component statusText = Component.translatable(
                    joined ? "lobby.sre.participation.joined" : "lobby.sre.participation.left");
            int statusColor = joined ? 0xFF7AE8A8 : 0xFFFF8E7A;

            Component autoText = null;
            int autoColor = 0xFFC5CEE0;
            AutoStartComponent autoStart = AutoStartComponent.KEY.get(world);
            if (autoStart.isAutoStartActive()) {
                if (readyCount >= game.getGameMode().minPlayerCount) {
                    int seconds = autoStart.getTime() / 20;
                    autoText = Component.translatable(seconds <= 0 ? "lobby.autostart.starting" : "lobby.autostart.time", seconds);
                    autoColor = 0xFF7AE8A8;
                } else {
                    autoText = Component.translatable("lobby.autostart.active");
                }
            }

            float topStampCeiling = waitingStatusCeiling(centerY, k);
            boolean compactSingleRow = isWaitingStatusCompactSingleRow(topStampCeiling, autoText != null);
            float textScale = spatial ? 1.5f : topStampCeiling < WAITING_STATUS_SMALL_TEXT_CEILING ? TicketArt.crisp(0.75f) : 1.0f;
            float lineStep = Math.round(9.5f * textScale) + 2;

            if (compactSingleRow) {
                String sep = "  ·  ";
                int w1 = Math.round(font.width(countText) * textScale);
                int wSep = Math.round(font.width(sep) * textScale);
                int w2 = Math.round(font.width(statusText) * textScale);
                int totalW = w1 + wSep + w2;
                int padX = 8;
                int padY = 3;
                int boxW = totalW + padX * 2;
                int boxH = Math.round(8.0f * textScale) + padY * 2 + 1;
                int boxX = Math.round((width - boxW) / 2.0f);
                int boxY = Math.max(2, Math.min(5, Math.round((topStampCeiling - boxH) * 0.5f)));
                GuiGeo geo = GuiGeo.begin(g);
                float[] shapePts = RailArt.chamfer(boxX, boxY, boxW, boxH, 3.0f);
                geo.convexV(shapePts, boxY, boxY + boxH,
                        RailArt.a(0xFF0A1328, 0.84f * capsuleAlpha), RailArt.a(0xFF060B18, 0.90f * capsuleAlpha));
                geo.outline(shapePts, 0.7f, RailArt.a(RailArt.BRASS_DIM, 0.72f * capsuleAlpha));
                geo.end();
                int tx = boxX + padX;
                int ty = boxY + padY + 1;
                drawShadowedScaledText(g, font, countText, tx, ty, textScale, RailArt.a(0xFFF4EAD2, capsuleAlpha));
                drawShadowedScaledText(g, font, Component.literal(sep), tx + w1, ty, textScale, RailArt.a(RailArt.BRASS_DIM, capsuleAlpha));
                drawShadowedScaledText(g, font, statusText, tx + w1 + wSep, ty, textScale, RailArt.a(statusColor, capsuleAlpha));
            } else {
                int rows = autoText != null ? 3 : 2;
                int maxW = Math.max(font.width(countText), font.width(statusText));
                if (autoText != null) {
                    maxW = Math.max(maxW, font.width(autoText));
                }
                int scaledMaxW = Math.round(maxW * textScale);
                int padX = 10;
                int padY = 4;
                int boxW = scaledMaxW + padX * 2;
                int boxH = Math.round(rows * lineStep - 2 + padY * 2);
                int boxX = Math.round((width - boxW) / 2.0f);
                int boxY = 5;
                GuiGeo geo = GuiGeo.begin(g);
                float[] shapePts = RailArt.chamfer(boxX, boxY, boxW, boxH, 3.5f);
                geo.convexV(shapePts, boxY, boxY + boxH,
                        RailArt.a(0xFF0A1328, 0.82f * capsuleAlpha), RailArt.a(0xFF060B18, 0.88f * capsuleAlpha));
                geo.outline(shapePts, 0.75f, RailArt.a(RailArt.BRASS_DIM, 0.72f * capsuleAlpha));
                geo.end();
                float cy = boxY + padY + 0.5f;
                int w1 = Math.round(font.width(countText) * textScale);
                drawShadowedScaledText(g, font, countText, boxX + (boxW - w1) / 2.0f, cy, textScale,
                        RailArt.a(0xFFF4EAD2, capsuleAlpha));
                cy += lineStep;
                int w2 = Math.round(font.width(statusText) * textScale);
                drawShadowedScaledText(g, font, statusText, boxX + (boxW - w2) / 2.0f, cy, textScale,
                        RailArt.a(statusColor, capsuleAlpha));
                if (autoText != null) {
                    cy += lineStep;
                    int w3 = Math.round(font.width(autoText) * textScale);
                    drawShadowedScaledText(g, font, autoText, boxX + (boxW - w3) / 2.0f, cy, textScale,
                            RailArt.a(autoColor, capsuleAlpha));
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static void drawShadowedScaledText(GuiGraphics g, Font font, Component text,
                                               float x, float y, float scale, int color) {
        if (((color >>> 24) & 0xFF) < 8) {
            return;
        }
        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0.0f);
            g.pose().scale(scale, scale, 1.0f);
            g.drawString(font, text, 0, 0, color, true);
        } finally {
            g.pose().popPose();
        }
    }

    /** 北斗七星：开场后连线逐段描出。 */
    private static void drawDipper(GuiGeo geo, float x, float y, float s, float time, float fade) {
        float[] pts = {0.0f, 0.0f, 0.06f, 0.36f, 0.44f, 0.46f, 0.5f, 0.14f, 0.84f, 0.06f, 1.14f, -0.02f, 1.5f, 0.2f};
        int[] links = {0, 1, 1, 2, 2, 3, 3, 0, 3, 4, 4, 5, 5, 6};
        float draw = TransitionFx.clamp01((time - 0.7f) / 1.4f) * (links.length / 2);
        for (int i = 0; i < links.length / 2; i++) {
            float p = TransitionFx.clamp01(draw - i);
            if (p <= 0.0f) {
                break;
            }
            int a = links[i * 2];
            int b = links[i * 2 + 1];
            float x0 = x + pts[a * 2] * s;
            float y0 = y + pts[a * 2 + 1] * s;
            float x1 = x + pts[b * 2] * s;
            float y1 = y + pts[b * 2 + 1] * s;
            geo.line(x0, y0, Mth.lerp(p, x0, x1), Mth.lerp(p, y0, y1), 0.5f, RailArt.a(0xFFBFD2FF, 0.22f * fade));
        }
        for (int i = 0; i < 7; i++) {
            float px = x + pts[i * 2] * s;
            float py = y + pts[i * 2 + 1] * s;
            float tw = 0.7f + 0.3f * Mth.sin(time * 1.7f + i * 1.3f);
            geo.diamond(px, py, 1.1f, 1.1f, RailArt.a(0xFFEFF4FF, 0.85f * fade * tw));
            geo.softGlow(px, py, 5.0f, 5.0f, 0xFFBFD2FF, Math.round(70 * fade * tw));
        }
    }

    /** 每 9 秒左右划过一颗流星。 */
    private static void drawShootingStar(GuiGeo geo, float time, float hw, float hh) {
        float period = 9.0f;
        int cycle = (int) Math.floor((time + 4.0f) / period);
        float local = (time + 4.0f) - cycle * period;
        float life = 0.75f;
        if (local > life) {
            return;
        }
        float p = local / life;
        float sx = (TicketArt.hash(cycle * 97 + 3) * 1.2f - 0.6f) * hw;
        float sy = -hh * (0.92f - TicketArt.hash(cycle * 31 + 9) * 0.25f);
        float dx = 150.0f;
        float dy = 62.0f;
        float hx = sx + dx * p;
        float hy = sy + dy * p;
        float tail = 0.28f;
        float fade = Mth.sin(p * Mth.PI);
        geo.line(hx - dx * tail, hy - dy * tail, hx, hy, 0.8f, RailArt.a(0xFFDCE6FF, 0), RailArt.a(0xFFFFFFFF, 0.8f * fade));
        geo.softGlow(hx, hy, 4.0f, 4.0f, 0xFFFFFFFF, Math.round(110 * fade));
    }

    // ---------- 邮票 ----------

    /** 按当前页计算每枚邮票本帧的位置、悬停与动画量。 */
    private void layoutStamps(long now, float dt, int mouseX, int mouseY) {
        int start = page * perPage;
        int end = Math.min(stamps.size(), start + perPage);
        int count = Math.max(0, end - start);
        // Prefer the lower row for an odd final entry, including a page containing only the mode stamp.
        int topCount = count / 2;
        for (int i = 0; i < stamps.size(); i++) {
            stamps.get(i).shown = i >= start && i < end;
        }
        int selected = keyboardIndex >= 0 ? keyboardIndex : hovered;
        float hoveredAmount = selected >= 0 && selected < stamps.size() ? stamps.get(selected).hover : 0.0f;
        int hoveredOrder = selected >= start && selected < end ? selected - start : -1;
        for (int i = start; i < end; i++) {
            Stamp s = stamps.get(i);
            int order = i - start;
            boolean top = order < topCount;
            int rowIndex = top ? order : order - topCount;
            int rowCount = top ? topCount : count - topCount;
            float pitch = rowPitch(rowCount);
            // Fan away from the row centre. Leave room for the perforated edges on full rows.
            float side = rowCount <= 1 ? 0 : 2f * rowIndex / (rowCount - 1) - 1;
            s.fan = side * (top ? 1 : -1) * (rowCount >= 6 ? 2.4f : 3.8f);
            float rowW = STAMP_W + pitch * (rowCount - 1);
            float x = (TICKET_W - rowW) / 2.0f + rowIndex * pitch;
            // 悬停的邮票把同排邻居轻轻推开
            if (motionScale > 0.01f && hoveredOrder >= 0 && hoveredOrder != order) {
                boolean sameRow = (hoveredOrder < topCount) == top;
                if (sameRow) {
                    int hoveredRow = top ? hoveredOrder : hoveredOrder - topCount;
                    int d = rowIndex - hoveredRow;
                    float push = Math.max(0.0f, (STAMP_W + 4.0f - pitch)) * 0.55f + 3.0f;
                    x += Math.signum(d) * push * hoveredAmount * motionScale / Math.max(1, Math.abs(d));
                }
            }
            float intro = motionScale <= 0.01f ? 1.0f : TransitionFx.clamp01((now - stampIntroAt - order * (reentryAt >= 0L ? 22L : STAMP_STAGGER_MS))
                    / (float) STAMP_IN_MS);
            float target = i == selected ? 1.0f : 0.0f;
            s.hover += (target - s.hover) * (dt <= 0.0f ? 1.0f : 1.0f - (float) Math.exp(-dt * 15.0f));
            s.yaw += dt * 3.0f * s.hover * motionScale;
            float resting = Mth.lerp(spatialBlend, PEEK, 52.0f);
            float out = resting * easeOutBack(intro) + (PEEK_HOVER - resting) * s.hover * motionScale;
            if (lightweight && !LightMotion.disabled()) out += s.hover * 3.0f;
            if (s.clickedAt >= 0L) {
                float c = (now - s.clickedAt) / 260.0f;
                if (c >= 0.0f && c < 1.0f) {
                    out += Mth.sin(c * Mth.PI) * 5.0f * motionScale;
                }
            }
            float shake = 0.0f;
            if (s.deniedAt >= 0L) {
                float d = (now - s.deniedAt) / 360.0f;
                if (d < 1.0f) {
                    shake = Mth.sin(d * 34.0f) * 2.4f * (1.0f - d);
                }
            }
            float yDu = top ? -out : TICKET_H + out - STAMP_H;
            s.top = top;
            s.gx = ticketX + (x + shake * motionScale) * k;
            s.gy = ticketY + yDu * k;
            s.intro = intro;
        }

        // 命中检测：可点区域只算露在票外的部分
        int previous = hovered;
        hovered = showing ? stampIndexAt(mouseX, mouseY) : -1;
        if (hovered >= 0 && hovered != previous && now - lastSlideSoundAt > 70L) {
            lastSlideSoundAt = now;
            TicketSounds.slide(1.5f + TicketArt.hash(hovered * 7) * 0.3f);
        }
        participationHover = showing && hovered < 0 ? participationPartAt(mouseX, mouseY) : -1;
        if (keyboardIndex >= stamps.size()) {
            participationHover = keyboardIndex == facingIndex() ? -1 : keyboardIndex - stamps.size();
        }
    }

    private static float rowPitch(int rowCount) {
        if (rowCount <= 1) {
            return 0.0f;
        }
        float rowWidth = TICKET_W - ROW_MARGIN * 2.0f;
        return Math.min(STAMP_W + REST_GAP, (rowWidth - STAMP_W) / (rowCount - 1));
    }

    private int stampIndexAt(double mx, double my) {
        if (hovered >= 0 && hovered < stamps.size() && stampContains(stamps.get(hovered), mx, my)) {
            return hovered;
        }
        for (int i = stamps.size() - 1; i >= 0; i--) {
            Stamp s = stamps.get(i);
            if (s.shown && stampContains(s, mx, my)) {
                return i;
            }
        }
        return -1;
    }

    private boolean stampContains(Stamp s, double mx, double my) {
        if (!s.shown || s.intro < 0.6f || ticketRot != 0.0f) {
            return false;
        }
        if (s.top ? my >= ticketY : my < Mth.ceil(ticketY + TICKET_H * k)) return false;
        return TicketUiGeometry.contains(mx, my, s.gx, s.gy, STAMP_W * k, STAMP_H * k,
                stampScale(s), stampTilt(s));
    }

    private float stampScale(Stamp stamp) {
        return 1 + Mth.lerp(spatialBlend, .05f, .10f) * stamp.hover * motionScale;
    }

    private float stampTilt(Stamp stamp) {
        float flatTilt = stamp.tilt * (1 - stamp.hover) * motionScale;
        float spatialTilt = (stamp.fan + stamp.tilt * .22f) * (1 - .7f * stamp.hover) * motionScale;
        return Mth.lerp(spatialBlend, flatTilt, spatialTilt);
    }

    private void drawStamps(GuiGraphics g, Font font, long now) {
        Stamp lifted = null;
        for (int i = page * perPage; i < Math.min(stamps.size(), (page + 1) * perPage); i++) {
            Stamp s = stamps.get(i);
            if (!s.shown) {
                continue;
            }
            if (i == (keyboardIndex >= 0 ? keyboardIndex : hovered)) {
                lifted = s;
                continue;
            }
            drawStamp(g, font, s, now);
        }
        if (lifted != null) {
            drawStamp(g, font, lifted, now);
        }
    }

    private void drawStamp(GuiGraphics g, Font font, Stamp s, long now) {

        if (s.intro <= 0.0f) {

            return;

        }

        if (s.face == null) {

            s.face = buildFace(font, s);

        }

        s.locked = isLocked(s);

        if (s.locked != s.face.locked()) s.face = s.face.withLocked(s.locked);

        StampArt.Face face = s.face;

        float scale = stampScale(s);

        float tilt = stampTilt(s);

        // The buried part of a stamp is not interactive and must not render either. In particular,

        // its shadow, postmark and buffered text must never leak into the ticket's foreground.

        g.flush();

        int edge = Mth.clamp(s.top ? ticketY : Mth.ceil(ticketY + TICKET_H * k), 0, height);

        g.enableScissor(0, s.top ? 0 : edge, width, s.top ? edge : height);

        g.pose().pushPose();

        try {

            g.pose().translate(s.gx + STAMP_W * k / 2.0f, s.gy + STAMP_H * k / 2.0f, 0.0f);

            if (Math.abs(tilt) > 0.01f) {

                g.pose().mulPose(Axis.ZP.rotationDegrees(tilt));

            }

            g.pose().scale(k * scale, k * scale, 1.0f);

            g.pose().translate(-STAMP_W / 2.0f, -STAMP_H / 2.0f, 0.0f);

            StampArt.draw(g, font, face, STAMP_W, STAMP_H, !s.top, s.yaw, s.hover, ticketAlpha, s.number * 37, k * scale,

                    s.art, lightweight, spatial);

            if (s.clickedAt >= 0L || visited.contains(s.key)) {

                float slam = motionScale <= 0.01f || s.clickedAt < 0L ? 1.0f : TransitionFx.clamp01((now - s.clickedAt) / 150.0f);

                float markY = s.top ? STAMP_H * 0.34f : STAMP_H * 0.6f;

                StampArt.postmark(g, font, STAMP_W * 0.36f, markY, 11.5f, clockText.stamp(), -14.0f + s.tilt * 2.0f,

                        ticketAlpha * (s.clickedAt >= 0L && now - s.clickedAt < 1200L ? 1.0f : 0.7f), slam, s.number,

                        k * scale);

                if (s.clickedAt >= 0L && slam < 1.0f) {

                    TicketArt.inkSplash(g, STAMP_W * 0.36f, markY, 16.0f, StampArt.POSTMARK, slam, s.number * 3);

                }

            }

        } finally {

            try {

                // GuiGraphics may defer text until a later batch; submit it before removing the clip.

                g.flush();

            } finally {

                g.pose().popPose();

                g.disableScissor();

            }

        }

    }

    private StampArt.Face buildFace(Font font, Stamp s) {
        var layout = StampLabelLayout.fit(font, s.label, STAMP_W - 4.2f * 2.0f - 2.6f,
                k, 20.0f, s.restricted);
        s.truncated = layout.truncated();
        float scale = layout.scale();
        if (spatial) {
            int longest = layout.lines().stream().mapToInt(font::width).max().orElse(1);
            scale = Math.min(1f, (s.restricted ? 30f : 37f) / Math.max(1, longest));
        }
        return new StampArt.Face(layout.lines(), scale, s.icon, s.ink,
                s.number, false, s.restricted);
    }

    private boolean isLocked(Stamp s) {
        return isLocked(s.key, s.restricted);
    }

    /**
     * 职业轮换、任务点设置及上游标红的管理员项对 OP2 开放；地图轮换（地图设置）在专用服开启门控时
     * 还需服务器后台单独授权；延迟执行动作时也会重新检查。
     * 不得读取上游源按钮的 {@code active}：上游等待面板按每页 4 格分页，会把第 5 格起的「皮肤管理」「背包」等
     * 普通玩家入口设为 {@code active = false}，对局菜单收起动画期间也会把所有源按钮设为 {@code active = false}。
     */
    static boolean isLocked(String key, boolean restricted) {
        return isLocked(key, restricted, MenuPermissions.canAccessTaskSettings(), MenuPermissions.canAccessMapSettings());
    }

    static boolean isLocked(String key, boolean restricted, boolean canAccessTaskSettings, boolean canAccessMapSettings) {
        if (MAP_ROTATION_KEY.equals(key)) {
            return !canAccessMapSettings;
        }
        return (restricted || TASK_SETTINGS_KEY.equals(key) || ROLE_ROSTER_KEY.equals(key)) && !canAccessTaskSettings;
    }

    static boolean isLockedKey(String key) {
        if (MAP_ROTATION_KEY.equals(key)) {
            return !MenuPermissions.canAccessMapSettings();
        }
        return (TASK_SETTINGS_KEY.equals(key) || ROLE_ROSTER_KEY.equals(key))
                && !MenuPermissions.canAccessTaskSettings();
    }

    private void drawPager(GuiGraphics g, Font font) {
        if (pages <= 1) {
            pager[0] = -1;
            return;
        }
        float x = ticketX + (TICKET_W - 8.0f) * k;
        float y = ticketY + (TICKET_H + PEEK_HOVER + 8.0f) * k;
        Component text = Component.literal((page + 1) + " / " + pages);
        float scale = StampArt.crispDu("0", 1.0f, k) * k;
        float tw = font.width(text) * scale;
        float arrow = 8.0f * k;
        float right = x;
        float left = right - arrow * 2.0f - tw - 6.0f * k;
        pager[0] = left;
        pager[1] = y - 2.0f * k;
        pager[2] = left + arrow + 2.0f * k;
        pager[3] = right - arrow - 2.0f * k;
        pager[4] = right;
        pager[5] = y + 10.0f * k;
        GuiGeo geo = GuiGeo.begin(g);
        float cy = y + 4.0f * k;
        int on = RailArt.a(RailArt.BRASS_LIGHT, 0.95f);
        int off = RailArt.a(RailArt.TEXT_FAINT, 0.8f);
        geo.tri(left + arrow * 0.25f, cy, page > 0 ? on : off, left + arrow * 0.85f, cy - 3.5f * k, page > 0 ? on : off,
                left + arrow * 0.85f, cy + 3.5f * k, page > 0 ? on : off);
        geo.tri(right - arrow * 0.25f, cy, page < pages - 1 ? on : off, right - arrow * 0.85f, cy + 3.5f * k,
                page < pages - 1 ? on : off, right - arrow * 0.85f, cy - 3.5f * k, page < pages - 1 ? on : off);
        geo.end();
        TicketArt.drawScaled(g, font, text, left + arrow + 3.0f * k, y, scale, RailArt.a(RailArt.CHAMPAGNE, 0.9f));
    }

    private void changePage(int delta) {
        int next = Mth.clamp(page + delta, 0, pages - 1);
        if (next != page) {
            releaseResources();
            page = next;
            stampIntroAt = Util.getMillis();
            hovered = -1;
            keyboardIndex = -1;
            pending = null;
            for (Stamp stamp : stamps) {
                stamp.shown = false;
                stamp.hover = 0.0f;
            }
            TicketSounds.slide(0.9f);
        }
    }

    private void drawNavigationHint(GuiGraphics g, Font font) {
        Component hint = texts.label(pages > 1
                ? "inventory.habitrain_core.ticket.controls_pages" : "inventory.habitrain_core.ticket.controls");
        float scale = cs(hint.getString(), 0.55f) * k;
        float textW = font.width(hint) * scale;
        float textH = 8.0f * scale;
        float cx = pages > 1 ? ticketX + (TICKET_W * 0.36f) * k : centerX;
        float y = Math.min(height - textH - 4.0f, ticketY + (TICKET_H + PEEK_HOVER + 4.5f) * k);
        float padX = 6.0f * k;
        float padY = 2.0f * k;
        float boxX = cx - textW / 2.0f - padX;
        float boxY = y - padY;
        float boxW = textW + padX * 2.0f;
        float boxH = textH + padY * 2.0f;
        GuiGeo geo = GuiGeo.begin(g);
        float[] pill = RailArt.chamfer(boxX, boxY, boxW, boxH, 2.2f * k);
        geo.convexV(pill, boxY, boxY + boxH,
                RailArt.a(0xFF060C1A, 0.72f * ticketAlpha), RailArt.a(0xFF040812, 0.80f * ticketAlpha));
        geo.outline(pill, 0.5f * k, RailArt.a(RailArt.BRASS_DIM, 0.48f * ticketAlpha));
        geo.end();
        TicketArt.drawScaled(g, font, hint, cx - textW / 2.0f, y, scale,
                RailArt.a(0xFFD2CBB8, ticketAlpha * 0.90f));
    }

    // ---------- 车票 ----------

    // Exposed fore-edge and lower chamfers. Keep the perforated stub notch open.
    private void drawTicketEdge(GuiGeo paper, float depth, float alpha) {
        if (depth <= 0.01f || alpha <= 0.01f) return;
        float w = shape.w(), h = shape.h(), c = shape.corner();
        float dx = 2.4f * depth, dy = 3.6f * depth;
        float a = alpha * depth;
        int rim = RailArt.a(0xFFE9BD75, a);
        int bronze = RailArt.a(0xFF956333, a);
        int base = RailArt.a(0xFF251C23, a);
        int lineA = RailArt.a(0xFFAC8049, a);
        int lineB = RailArt.a(0xFF755035, a);
        paper.quad(w - c, 0, rim, w, c, bronze, w + dx, c + dy, base, w - c + dx, dy, bronze);
        paper.quad(w, c, rim, w, h - c, bronze, w + dx, h - c + dy, base, w + dx, c + dy, bronze);
        paper.quad(w, h - c, bronze, w - c, h, rim, w - c + dx, h + dy, base, w + dx, h - c + dy, base);
        paper.quad(0, h - c, rim, c, h, bronze, c + dx, h + dy, base, dx, h - c + dy, bronze);
        for (int side = 0; side < 2; side++) {
            float left = side == 0 ? c : shape.stubX() + shape.notch();
            float right = side == 0 ? shape.stubX() - shape.notch() : w - c;
            paper.quad(left, h, bronze, right, h, bronze, right + dx, h + dy, base, left + dx, h + dy, base);
            paper.line(left + 1.6f * depth, h + 2.4f * depth, right + 1.6f * depth, h + 2.4f * depth, .45f, lineA, lineB);
        }
    }

    private void drawTicket(GuiGraphics g, Font font, long now, int mouseX, int mouseY) {
        float alpha = ticketAlpha;
        float time = (now - openedAt) / 1000.0f * motionScale;
        g.pose().pushPose();
        try {
        g.pose().translate(ticketX, ticketY, 0.0f);
        if (ticketRot != 0.0f) {
            g.pose().translate(TICKET_W * k / 2.0f, TICKET_H * k / 2.0f, 0.0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(ticketRot));
            g.pose().translate(-TICKET_W * k / 2.0f, -TICKET_H * k / 2.0f, 0.0f);
        }
        g.pose().scale(k, k, 1.0f);

        g.pose().pushPose();
        try {
        g.pose().translate(2.5f - viewX * motionScale, 3.5f - viewY * motionScale, 0.0f);
        if (!lightweight) TicketArt.shadow(g, shape, 4.0f, alpha);
        } finally {
            g.pose().popPose();
        }
        if (!lightweight && spatialBlend > 0.01f) {
            GuiGeo edge = GuiGeo.begin(g);
            drawTicketEdge(edge, spatialBlend, alpha);
            edge.end();
        }
        if (!paperMesh.ready()) {
            GuiGeo paper = GuiGeo.record();
            if (lightweight) {
                // Bake the contact shadow, brass bevel and fore-edge into the existing ticket mesh.
                paper.rectV(3, TICKET_H, TICKET_W - 1, TICKET_H + 6, 0x8802050C, 0x0002050C);
                paper.rectH(TICKET_W, 4, TICKET_W + 5, TICKET_H, 0x7702050C, 0x0002050C);
                drawTicketEdge(paper, 0.82f, 1);
            }
            TicketArt.paper(paper, shape, PALETTE, TicketArt.Part.WHOLE, 1);
            if (!lightweight) {
                TicketArt.details(paper, shape, PALETTE, TicketArt.Part.WHOLE, 0.30f, 7, true);
                TicketRelief.surface(paper, shape, TicketArt.Part.WHOLE, false);
            } else {
                TicketRelief.brassCorners(paper, shape, TicketArt.Part.WHOLE, 0, 0.82f);
                float in = shape.inset();
                float px = shape.stubX();
                float r = shape.notch();
                float b = shape.band();
                int trim = PALETTE.trim();
                paper.outline(RailArt.chamfer(in, in, px - r - in * 2.0f, TICKET_H - in * 2.0f, shape.corner() * 0.7f), 0.8f, trim);
                paper.outline(RailArt.chamfer(in + 2.0f, b + 2.0f, px - r - in * 2.0f - 4.0f, TICKET_H - b - in - 4.0f, 1.5f),
                        0.45f, TicketArt.fade(trim, 0.45f));
                float sx = px + r + in;
                paper.outline(RailArt.chamfer(sx, in, TICKET_W - sx - in, TICKET_H - in * 2.0f, shape.corner() * 0.7f), 0.8f, trim);
                int dash = TicketArt.fade(PALETTE.inkSoft(), 0.82f);
                for (float dy = r + 2.0f; dy < TICKET_H - r - 2.0f; dy += 4.0f) {
                    paper.rect(px - 0.55f, dy, px + 0.55f, Math.min(TICKET_H - r - 2.0f, dy + 2.0f), dash);
                }
            }
            paperMesh.upload(paper);
        }
        paperMesh.draw(g, alpha, false);
        if (!lightweight) {
            GuiGeo foil = GuiGeo.begin(g);
            TicketRelief.brassCorners(foil, shape, TicketArt.Part.WHOLE, viewX * motionScale, alpha);
            float glint = 112 + 58 * viewX * motionScale;
            int bright = RailArt.a(RailArt.CHAMPAGNE, 0.88f * alpha);
            foil.rectH(glint - 44, 4.5f, glint, 5.5f, 0x00FFDB92, bright);
            foil.rectH(glint, 4.5f, glint + 44, 5.5f, bright, 0x00FFDB92);
            foil.end();
        }

        drawHeader(g, font, time, alpha);
        drawPhoto(g, now, mouseX, mouseY, time, alpha);
        drawPassengerInfo(g, font, now, alpha);
        if (alpha >= 0.98f) {
            // 路线小火车不接受透明度，票面淡入完成后才画
            drawRoute(g, font, time, alpha);
        }
        drawParticipation(g, font, now, alpha);
        drawCarryOnLabel(g, font, alpha);
        drawStub(g, font, now, alpha);

        } finally {
            g.pose().popPose();
        }
        drawClock(g, font, now);
    }

    private void drawHeader(GuiGraphics g, Font font, float time, float alpha) {
        float centerY = shape.headerCenterY();
        float titleX = 39.0f;
        if (lightweight) {
            RailArt.drawStaticWheelBadge(g, 24.0f, centerY, 3.2f, alpha);
        } else {
            RailArt.drawEmbossedWheel(g, 24.0f, centerY, 3.4f, time * 1.6f, alpha);
        }
        Component title = texts.label("inventory.habitrain_core.ticket.title");
        float s = cs(title.getString(), 1.0f);
        float ty = snap(centerY - 4.0f * s);
        Component serial = serialLabel;
        float ss = cs("No.", 0.75f);
        float titleRight = shape.bodyRight() - font.width(serial) * ss - 6.0f;
        title = TicketArt.fit(font, title, (titleRight - titleX) / s);
        TicketArt.drawScaled(g, font, title, titleX, ty, s, RailArt.a(PALETTE.bandInk(), alpha));
        String subtitle = texts.subtitle("inventory.habitrain_core.ticket.title");
        float subX = titleX + font.width(title) * s + 5.0f;
        if (subX + TicketArt.trackedWidth(font, subtitle, cs(subtitle, 0.5f)) < titleRight) {
            drawSub(g, font, subtitle, subX, ty, s, 0.5f, RailArt.a(PALETTE.inkSoft(), alpha * 0.9f));
        }
        TicketArt.drawRight(g, font, serial, shape.bodyRight() - 2.0f, snap(centerY - 4.0f * ss), ss,
                RailArt.a(PALETTE.serial(), alpha));
        // 副券票头
        Component stub = texts.label("inventory.habitrain_core.ticket.stub");
        float stubCx = (shape.stubLeft() + TICKET_W - shape.inset()) / 2.0f;
        String stubSub = secondaryLabels() ? texts.subtitle("inventory.habitrain_core.ticket.stub") : "";
        float subW = stubSub.isBlank() ? 0 : TicketArt.trackedWidth(font, stubSub, cs(stubSub, 0.5f)) + 4.0f;
        float mainW = font.width(stub) * s;
        float left = snap(stubCx - (mainW + subW) / 2.0f);
        TicketArt.drawScaled(g, font, stub, left, ty, s, RailArt.a(PALETTE.bandInk(), alpha));
        drawSub(g, font, stubSub, left + mainW + 4.0f, ty, s,
                0.5f, RailArt.a(PALETTE.inkSoft(), alpha * 0.9f));
    }

    private RoleAssets ticketStyle() {
        if (mc.player == null || mc.level == null) return null;
        var game = SREGameWorldComponent.KEY.getNullable(mc.level);
        var role = game == null || !game.isRunning() ? null : game.getRole(mc.player);
        return role == null ? null : RoleAssets.get(role.identifier());
    }

    private static int borderInk(RoleAssets style, int fallback) {
        if (style == null) return fallback;
        return switch (style.brassBorderVariant()) {
            case STANDARD_BRASS -> fallback;
            case CRIMSON_KILLER -> 0xFFDC6A5D;
            case VELVET_NEUTRAL -> 0xFFC5A1E9;
            case VIGILANTE_GOLD -> 0xFFFFD376;
        };
    }

    private void drawPhoto(GuiGraphics g, long now, int mouseX, int mouseY, float time, float alpha) {
        var style = ticketStyle();
        float x0 = PHOTO_X;
        float y0 = PHOTO_Y;
        float x1 = PHOTO_X + PHOTO_W;
        float y1 = PHOTO_Y + PHOTO_H;
        float flatWeight = lightweight ? 0.0f : (spatial ? SpatialInventoryMath.smooth(1.0f - spatialBlend) : 1.0f);
        float avatarWeight = lightweight ? 1.0f : (spatial ? SpatialInventoryMath.smooth((spatialBlend - 0.16f) / 0.64f) : 0.0f);
        GuiGeo geo = GuiGeo.begin(g);
        geo.convexV(RailArt.chamfer(x0, y0, PHOTO_W, PHOTO_H, 3.0f), y0, y1, RailArt.a(0xFF34528F, alpha),
                RailArt.a(0xFF15244A, alpha));
        if (flatWeight > 0.01f) {
            float fa = alpha * flatWeight;
            float middle = (x0 + x1) / 2;
            float horizon = y1 - 10;
            for (int ray = -5; ray <= 5; ray++) {
                float end = middle + ray * 4;
                geo.tri(middle, horizon, 0, end - 1.1f, y0 + 3, RailArt.a(0xFFA8D6FF, 0.16f * fa),
                        end + 1.1f, y0 + 3, RailArt.a(0xFFA8D6FF, 0.05f * fa));
            }
            geo.rectV(x0 + 3, y0, x1 - 3, y0 + 7, RailArt.a(RailArt.NIGHT_0, 0.82f * fa), 0x0004060D);
            geo.rectH(x0, y0 + 3, x0 + 5, y1 - 3, RailArt.a(RailArt.NIGHT_0, 0.66f * fa), 0x0004060D);
            geo.disc(middle, horizon, 19, 4, RailArt.a(RailArt.NIGHT_0, fa), 0x0004060D);
            geo.line(x0 + 3, y1 + 1, x1 - 3, y1 + 1, 0.8f, RailArt.a(RailArt.CHAMPAGNE, fa));
        }
        if (avatarWeight > 0.01f) {
            float aa = alpha * avatarWeight;
            float bx = x0 + 7.0f;
            float by = y0 + 8.0f;
            float bs = 36.0f;
            geo.rectV(bx, by, bx + bs, by + bs, RailArt.a(0xFF0A1328, aa), RailArt.a(0xFF060B18, aa));
            geo.outline(RailArt.chamfer(bx, by, bs, bs, 2.0f), 0.75f, RailArt.a(RailArt.BRASS, aa * 0.85f));
            float midX = (x0 + x1) * 0.5f;
            float ruleY = spatial ? y1 - 7 : by + bs + 8.5f;
            geo.line(x0 + 8.0f, ruleY, midX - 4.0f, ruleY, 0.6f, RailArt.a(RailArt.BRASS_DIM, aa * 0.85f));
            geo.line(midX + 4.0f, ruleY, x1 - (spatial ? 13 : 8), ruleY, 0.6f, RailArt.a(RailArt.BRASS_DIM, aa * 0.85f));
            geo.diamond(midX, ruleY, 1.8f, 1.8f, RailArt.a(RailArt.BRASS_LIGHT, aa * 0.85f));
            if (!spatial) {
                geo.line(x0 + 13.0f, ruleY + 5.5f, x1 - 13.0f, ruleY + 5.5f, 0.5f, RailArt.a(RailArt.BRASS_DIM, aa * 0.60f));
                geo.line(x0 + 17.0f, ruleY + 9.0f, x1 - 17.0f, ruleY + 9.0f, 0.45f, RailArt.a(RailArt.BRASS_DIM, aa * 0.42f));
            }
        }
        geo.end();
        if (flatWeight > 0.01f) {
            GuiGeo glow = GuiGeo.glow(g);
            glow.softGlow((x0 + x1) / 2.0f, y0 + PHOTO_H * 0.42f, PHOTO_W * 0.62f, PHOTO_H * 0.5f, RailArt.BRASS_LIGHT,
                    Math.round(46 * alpha * flatWeight));
            glow.end();
        }

        LocalPlayer player = mc.player;
        if (player != null && alpha > 0.6f) {
            if (lightweight || spatial) {
                if (avatarWeight > 0.02f) {
                    boolean fadeAvatar = avatarWeight < 0.995f;
                    if (fadeAvatar) {
                        g.flush();
                        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, avatarWeight * alpha);
                    }
                    try {
                        var portrait = style == null ? null : style.portrait();
                        if (portrait != null && mc.getResourceManager().getResource(portrait).isPresent()) {
                            g.blit(portrait, (int) PHOTO_X + 9, (int) PHOTO_Y + 10, 0, 0, 32, 32, 32, 32);
                        } else {
                            PlayerFaceRenderer.draw(g, player.getSkin().texture(), (int) PHOTO_X + 9, (int) PHOTO_Y + 10, 32);
                        }
                        if (fadeAvatar) g.flush();
                    } finally {
                        if (fadeAvatar) RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
                    }
                }
            } else {
                drawPassengerModel(g, player, mouseX, mouseY);
            }
        }

        drawPhotoSweep(g, now, x0, y0, x1, y1, alpha);

        GuiGeo frame = GuiGeo.begin(g);
        if (flatWeight > 0.01f) {
            float reflection = x0 + 10;
            int glass = RailArt.a(0xFFE6F6FF, 0.12f * alpha * flatWeight);
            frame.quad(reflection + 16, y0 + 1, glass, reflection, y1 - 1, 0x00E6F6FF,
                    reflection + 11, y1 - 1, 0x00E6F6FF, reflection + 27, y0 + 1, 0x00E6F6FF);
        }
        int trim = RailArt.a(borderInk(style, PALETTE.trim()), alpha);
        frame.outline(RailArt.chamfer(x0, y0, PHOTO_W, PHOTO_H, 3.0f), 0.9f, trim);
        // 温润古铜斜切照片角扣（替代容易像杂散像素字符 ┌ 的高亮直角线）
        float c = 4.2f;
        int corner = RailArt.a(RailArt.BRASS, alpha * 0.62f);
        frame.tri(x0 + 1.8f, y0 + 1.8f, corner, x0 + 1.8f + c, y0 + 1.8f, corner, x0 + 1.8f, y0 + 1.8f + c, corner);
        frame.tri(x1 - 1.8f, y0 + 1.8f, corner, x1 - 1.8f, y0 + 1.8f + c, corner, x1 - 1.8f - c, y0 + 1.8f, corner);
        frame.tri(x0 + 1.8f, y1 - 1.8f, corner, x0 + 1.8f, y1 - 1.8f - c, corner, x0 + 1.8f + c, y1 - 1.8f, corner);
        // 照片右下角钢印：自带深午夜蓝隔离底圆，与内框黄铜线清晰分离
        float sx = x1 - 3.0f;
        float sy = y1 - 4.0f;
        frame.disc(sx, sy, 8.2f, RailArt.a(0xFF0E1836, alpha * 0.90f));
        int seal = RailArt.a(borderInk(style, RailArt.BRASS_LIGHT), alpha * 0.68f);
        frame.ring(sx, sy, 7.2f, 7.8f, seal);
        frame.ring(sx, sy, 5.0f, 5.4f, seal);
        for (int i = 0; i < 16; i++) {
            float a = Mth.TWO_PI * i / 16.0f + time * 0.25f;
            frame.line(sx + Mth.cos(a) * 5.6f, sy + Mth.sin(a) * 5.6f, sx + Mth.cos(a) * 6.9f, sy + Mth.sin(a) * 6.9f,
                    0.4f, seal);
        }
        var badge = style == null ? null : style.badge();
        boolean showBadge = badge != null && alpha > 0.6f && mc.getResourceManager().getResource(badge).isPresent();
        if (!showBadge) frame.diamond(sx, sy, 1.6f, 1.6f, seal);
        frame.end();
        if (showBadge) g.blit(badge, Math.round(sx) - 4, Math.round(sy) - 4, 0, 0, 8, 8, 8, 8);
        if (hasViewModeButton()) drawViewModeButton(g, mouseX, mouseY, alpha);
    }

    /** 视角切换与落定时的照片窗暖金显影扫光。 */
    private void drawPhotoSweep(GuiGraphics g, long now, float x0, float y0, float x1, float y1, float alpha) {
        if (lightweight || motionScale <= 0.01f) return;
        float sweepP = -1.0f;
        float veil = 0.0f;
        if (photoRevealAt >= 0L && !spatial) {
            float p = (now - photoRevealAt) / (float) PHOTO_REVEAL_MS;
            if (p >= 1.0f) {
                photoRevealAt = -1L;
            } else if (p >= 0.0f) {
                sweepP = 0.35f + 0.65f * SpatialInventoryMath.smooth(p);
                veil = (1.0f - SpatialInventoryMath.smooth(p)) * 0.28f;
            }
        } else if (photoSweepAt >= 0L) {
            float p = (now - photoSweepAt) / (float) PHOTO_SWEEP_MS;
            if (p >= 1.0f) {
                photoSweepAt = -1L;
            } else if (p >= 0.0f) {
                sweepP = SpatialInventoryMath.smooth(p);
            }
        }
        if (sweepP < 0.0f && veil <= 0.005f) return;
        GuiGeo glow = GuiGeo.glow(g);
        float innerLeft = x0 + 1.5f;
        float innerRight = x1 - 1.5f;
        float innerTop = y0 + 1.5f;
        float innerBottom = y1 - 1.5f;
        if (veil > 0.005f) {
            glow.rectV(innerLeft, innerTop, innerRight, innerBottom,
                    RailArt.a(RailArt.CHAMPAGNE, veil * alpha),
                    RailArt.a(0xFF9AC5FF, veil * 0.45f * alpha));
        }
        if (sweepP >= 0.0f) {
            float env = Mth.sin(sweepP * Mth.PI) * alpha;
            if (env > 0.01f) {
                float bandCenter = Mth.lerp(sweepP, innerLeft - 14.0f, innerRight + 14.0f);
                float topL = Mth.clamp(bandCenter - 7.0f, innerLeft, innerRight);
                float topR = Mth.clamp(bandCenter + 11.0f, innerLeft, innerRight);
                float botL = Mth.clamp(bandCenter - 17.0f, innerLeft, innerRight);
                float botR = Mth.clamp(bandCenter + 1.0f, innerLeft, innerRight);
                if (topR > topL || botR > botL) {
                    int edgeCol = RailArt.a(RailArt.CHAMPAGNE, 0.0f);
                    int coreCol = RailArt.a(0xFFFFF2CF, 0.42f * env);
                    float topMid = (topL + topR) * 0.5f;
                    float botMid = (botL + botR) * 0.5f;
                    glow.quad(topL, innerTop, edgeCol, botL, innerBottom, edgeCol,
                            botMid, innerBottom, coreCol, topMid, innerTop, coreCol);
                    glow.quad(topMid, innerTop, coreCol, botMid, innerBottom, coreCol,
                            botR, innerBottom, edgeCol, topR, innerTop, edgeCol);
                }
            }
        }
        glow.end();
    }

    private boolean hasViewModeButton() {
        return !lightweight;
    }

    private int facingIndex() {
        return stamps.size() + (participation == null ? 0 : 2);
    }

    private static SpatialInventoryMath.ViewMode currentViewMode() {
        return SpatialInventoryMath.ViewMode.fromPreferences(
                ClientVisualPreferences.isSpatialInventoryEnabled(),
                ClientVisualPreferences.isSpatialInventoryFacingCamera());
    }

    private static String facingKey() {
        return currentViewMode().langKey;
    }

    private boolean overPhotoWindow(double mx, double my) {
        if (!hasViewModeButton() || ticketRot != 0.0f) return false;
        double x = (mx - ticketX) / k, y = (my - ticketY) / k;
        return x >= PHOTO_X && x < PHOTO_X + PHOTO_W && y >= PHOTO_Y && y < PHOTO_Y + PHOTO_H;
    }

    private boolean overFacingButton(double mx, double my) {
        if (!hasViewModeButton() || ticketRot != 0.0f) return false;
        float m = spatialBlend;
        float bx = Mth.lerp(m, CLASSIC_BTN_X, FACING_X);
        float by = Mth.lerp(m, CLASSIC_BTN_Y, FACING_Y);
        float bw = Mth.lerp(m, CLASSIC_BTN_W, FACING_W);
        float bh = Mth.lerp(m, CLASSIC_BTN_H, FACING_H);
        double x = (mx - ticketX) / k, y = (my - ticketY) / k;
        return x >= bx && x < bx + bw && y >= by && y < by + bh;
    }

    private void updateViewModeHover(float dt, int mouseX, int mouseY) {
        if (!hasViewModeButton() || !showing) {
            facingHovered = false;
            viewModeHover = 0.0f;
            photoAreaHover = 0.0f;
            return;
        }
        facingHovered = overFacingButton(mouseX, mouseY);
        boolean hot = keyboardIndex >= 0 ? keyboardIndex == facingIndex() : facingHovered;
        boolean inPhoto = hot || overPhotoWindow(mouseX, mouseY);
        float rate = (dt <= 0.0f || motionScale <= 0.01f) ? 1.0f : 1.0f - (float) Math.exp(-dt * 16.0f);
        viewModeHover += ((hot ? 1.0f : 0.0f) - viewModeHover) * rate;
        photoAreaHover += ((inPhoto ? 1.0f : 0.0f) - photoAreaHover) * rate;
    }

    private void drawViewModeButton(GuiGraphics g, int mouseX, int mouseY, float alpha) {
        float m = spatialBlend;
        float bx = Mth.lerp(m, CLASSIC_BTN_X, FACING_X);
        float by = Mth.lerp(m, CLASSIC_BTN_Y, FACING_Y);
        float bw = Mth.lerp(m, CLASSIC_BTN_W, FACING_W);
        float bh = Mth.lerp(m, CLASSIC_BTN_H, FACING_H);
        float chamfer = Mth.lerp(m, 1.8f, 2.5f);
        float hot = Mth.clamp(viewModeHover, 0.0f, 1.0f);
        float presence = Math.max(hot, photoAreaHover * 0.38f);
        // 2D 旧版底缘默认低调半透明，鼠标靠近照片窗微亮、悬停按钮时完全亮起香槟金黄铜质感；
        // 3D 态保持原有高清晰度深蓝黄铜按钮，并在切换动画中连续滑移变形。
        int restTop2d = RailArt.a(0xFF0E1D3B, (0.44f + 0.22f * presence) * alpha);
        int restBot2d = RailArt.a(0xFF060D20, (0.58f + 0.18f * presence) * alpha);
        int restTop3d = RailArt.a(0xFF203762, alpha);
        int restBot3d = RailArt.a(0xFF091433, alpha);
        int restTop = GuiGeo.lerpColor(restTop2d, restTop3d, m);
        int restBot = GuiGeo.lerpColor(restBot2d, restBot3d, m);
        int topCol = GuiGeo.lerpColor(restTop, RailArt.a(0xFFFFF0C6, alpha), hot);
        int botCol = GuiGeo.lerpColor(restBot, RailArt.a(0xFFD9AE60, alpha), hot);
        int restEdge2d = RailArt.a(RailArt.BRASS_DIM, (0.56f + 0.28f * presence) * alpha);
        int restEdge3d = RailArt.a(RailArt.BRASS, alpha);
        int edgeCol = GuiGeo.lerpColor(GuiGeo.lerpColor(restEdge2d, restEdge3d, m),
                RailArt.a(RailArt.CHAMPAGNE, alpha), hot);
        float edgeThickness = Mth.lerp(Math.max(m, hot), 0.58f, 0.80f);
        var btnShape = RailArt.chamfer(bx, by, bw, bh, chamfer);
        GuiGeo geo = GuiGeo.begin(g);
        geo.convexV(btnShape, by, by + bh, topCol, botCol);
        geo.outline(btnShape, edgeThickness, edgeCol);
        geo.end();
        Component label = texts.label(facingKey());
        int textW = mc.font.width(label);
        float pad = Mth.lerp(m, 4.5f, 6.0f);
        float scale = Math.min(1.0f, (bw - pad) / Math.max(1, textW));
        int restText2d = RailArt.a(RailArt.CHAMPAGNE, (0.76f + 0.20f * presence) * alpha);
        int restText3d = RailArt.a(RailArt.CHAMPAGNE, alpha);
        int textCol = GuiGeo.lerpColor(GuiGeo.lerpColor(restText2d, restText3d, m),
                RailArt.a(0xFF091433, alpha), hot);
        TicketArt.drawScaled(g, mc.font, label, snap(bx + (bw - textW * scale) / 2.0f),
                snap(by + (bh - 8.0f * scale) / 2.0f), scale, textCol);
    }

    private void cycleViewMode(int delta) {
        var prev = currentViewMode();
        var next = prev.step(delta);
        if (next == SpatialInventoryMath.ViewMode.CLASSIC_FLAT) {
            ClientVisualPreferences.setSpatialInventoryEnabled(false);
        } else {
            ClientVisualPreferences.setSpatialInventoryState(true, next.facingCamera);
        }
        if (next.spatial != prev.spatial) {
            TicketSounds.flutter(next.spatial ? 1.15f : 0.92f);
        }
        TicketSounds.punch();
    }

    /** 照片窗里的旅客：完整身形，随鼠标转头。模型写深度，画完清掉深度，后续的票面元素按画家顺序叠上。 */
    private void drawPassengerModel(GuiGraphics g, LocalPlayer player, int mouseX, int mouseY) {
        float cx = PHOTO_X + PHOTO_W / 2.0f;
        float cy = PHOTO_Y + PHOTO_H / 2.0f + 4.0f;
        float guiCx = ticketX + cx * k;
        float guiEyeY = ticketY + (PHOTO_Y + PHOTO_H * 0.3f) * k;
        float yawF = (float) Math.atan((guiCx - mouseX) / 40.0f);
        float pitchF = (float) Math.atan((guiEyeY - mouseY) / 40.0f);
        Quaternionf pose = new Quaternionf().rotateZ(Mth.PI);
        Quaternionf camera = new Quaternionf().rotateX(pitchF * 20.0f * Mth.DEG_TO_RAD);
        pose.mul(camera);
        float bodyRot = player.yBodyRot;
        float yRot = player.getYRot();
        float xRot = player.getXRot();
        float headRotO = player.yHeadRotO;
        float headRot = player.yHeadRot;
        player.yBodyRot = 180.0f + yawF * 20.0f;
        player.setYRot(180.0f + yawF * 40.0f);
        player.setXRot(-pitchF * 20.0f);
        player.yHeadRot = player.getYRot();
        player.yHeadRotO = player.getYRot();
        try {
            float entityScale = player.getScale();
            Vector3f translate = new Vector3f(0.0f, player.getBbHeight() / 2.0f, 0.0f);
            InventoryScreen.renderEntityInInventory(g, cx, cy, 29.0f / entityScale, translate, pose, camera, player);
        } finally {
            player.yBodyRot = bodyRot;
            player.setYRot(yRot);
            player.setXRot(xRot);
            player.yHeadRotO = headRotO;
            player.yHeadRot = headRot;
        }
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private int labelInk(float alpha, float opacity) {
        return GuiGeo.lerpColor(RailArt.a(PALETTE.inkSoft(), alpha * opacity),
                RailArt.a(0xFFDFEDFF, alpha), spatialBlend);
    }

    private void drawPassengerInfo(GuiGraphics g, Font font, long now, float alpha) {
        String name = passengerName;
        int ink = RailArt.a(PALETTE.ink(), alpha);
        int soft = labelInk(alpha, .9f);
        labelPair(g, font, "inventory.habitrain_core.ticket.passenger", INFO_X, 28.0f, soft, alpha);
        // 姓名：打字机逐字印出
        long since = motionScale <= 0.01f || reentryAt >= 0L ? Long.MAX_VALUE : now - openedAt - NAME_START_MS;
        int chars = since == Long.MAX_VALUE ? name.length() : (int) Mth.clamp(since / 32L, 0L, name.length());
        float maxW = BODY_RIGHT - INFO_X;
        Component fullName = nameLabel;
        float desired = Math.min(1.45f, maxW / Math.max(1.0f, font.width(fullName)));
        float ns = Math.min(cs(name, desired), desired);
        if (chars != revealedCharacters) {
            revealedCharacters = chars;
            revealedName = chars == name.length() ? nameLabel : Component.literal(name.substring(0, chars)).withStyle(ChatFormatting.BOLD);
        }
        TicketArt.drawScaled(g, font, revealedName, INFO_X, 39.0f, ns, ink);
        if (chars < name.length() && chars > 0) {
            float cursorX = INFO_X + font.width(revealedName) * ns + 1.0f;
            GuiGeo geo = GuiGeo.begin(g);
            geo.rect(cursorX, 39.0f, cursorX + ns, 39.0f + 8.0f * ns, RailArt.a(RailArt.BRASS_LIGHT, alpha));
            geo.end();
        }
        // 车厢 · 座位 · 席别
        Component car = texts.label("inventory.habitrain_core.ticket.car");
        Component seat = texts.label("inventory.habitrain_core.ticket.seat");
        Component cabin = texts.label("inventory.habitrain_core.ticket.class");
        Component first = texts.label("inventory.habitrain_core.ticket.class.first");
        int textWidth = font.width(car) + font.width(carLabel) + font.width(seat)
                + font.width(seatLabel) + font.width(cabin) + font.width(first);
        float rowScale = Math.min(cs(car.getString(), 1), (maxW - 39) / Math.max(1, textWidth));
        float next = field(g, font, car, carLabel, INFO_X, rowScale, alpha) + 9;
        next = field(g, font, seat, seatLabel, next, rowScale, alpha) + 9;
        field(g, font, cabin, first, next, rowScale, alpha);
    }

    /** 「标签 值」一组，返回结束 x。 */
    private float field(GuiGraphics graphics, Font font, Component label, Component value, float left, float scale, float alpha) {
        TicketArt.drawScaled(graphics, font, label, left, 60, scale, labelInk(alpha, 1));
        float valueLeft = left + font.width(label) * scale + 3;
        TicketArt.drawScaled(graphics, font, value, valueLeft, 60, scale, RailArt.a(RailArt.BRASS_LIGHT, alpha));
        return valueLeft + font.width(value) * scale;
    }

    private void drawRoute(GuiGraphics g, Font font, float time, float alpha) {
        float left = INFO_X;
        float right = BODY_RIGHT - 2.0f;
        float railY = 77.5f;
        float shuttle = 0.5f - 0.5f * Mth.cos(time * Mth.TWO_PI / 16.0f);
        boolean ready = participating == null || participating;
        int signal = ready ? 0xFF7CFFB0 : 0xFFFF7A6E;
        int halo = ready ? 0xFF3CE08A : 0xFFFF3848;
        if (lightweight) {
            GuiGeo rail = GuiGeo.begin(g);
            rail.line(left, railY, right, railY, 1, PALETTE.trim());
            rail.diamond(left + 1.5f, railY, 1.8f, 1.8f, ready ? RailArt.BRASS_LIGHT : 0xFFD8E0F0);
            rail.diamond(right - 1.5f, railY, 2.0f, 2.0f, signal);
            rail.end();
        } else {
            RailArt.drawRouteRail(g, left, right, railY, 0.06f + 0.88f * TransitionFx.easeInOutCubic(shuttle),
                    RailArt.a(signal, alpha), halo, time, ready);
        }
        int soft = labelInk(alpha, .88f);
        Component from = texts.label("inventory.habitrain_core.ticket.platform");
        Component to = texts.label("inventory.habitrain_core.ticket.next");
        float s = cs(from.getString() + to.getString(), 0.9f);
        TicketArt.drawScaled(g, font, from, left, railY + 3.7f, s, soft);
        TicketArt.drawRight(g, font, to, right - 4.0f, railY + 3.7f, s, soft);
    }

    private void drawParticipation(GuiGraphics g, Font font, long now, float alpha) {
        float y = 92.5f;
        Component join = texts.label("inventory.habitrain_core.ticket.join");
        Component out = texts.label("inventory.habitrain_core.ticket.sit_out");
        float s = cs(join.getString() + out.getString(), 1.0f);
        String key = "inventory.habitrain_core.ticket.this_run";
        Component label = texts.label(key);
        float labelScale = Math.min(cs(label.getString(), 1), 49.0f / Math.max(1, font.width(label)));
        float labelEnd = INFO_X + font.width(label) * labelScale;
        float available = BODY_RIGHT - labelEnd - 49;
        int longest = Math.max(font.width(join), font.width(out));
        s = Math.min(s, Math.min(available / Math.max(1, font.width(join) + font.width(out)),
                (available - 20) / Math.max(1, longest)));
        float boxH = 13.0f;
        float joinW = Math.max(40.0f, font.width(join) * s + 20.0f);
        float outW = Math.max(40.0f, font.width(out) * s + 20.0f);
        float x1 = BODY_RIGHT - outW;
        float x0 = x1 - 5.0f - joinW;
        float labelY = snap(y + (boxH - 8.0f * labelScale) / 2.0f);
        TicketArt.drawScaled(g, font, label, INFO_X, labelY, labelScale, labelInk(alpha, .95f));
        String subtitle = texts.subtitle(key);
        if (labelEnd + 6 + TicketArt.trackedWidth(font, subtitle, cs(subtitle, 0.5f)) <= x0) {
            drawSub(g, font, subtitle, labelEnd + 3, labelY, labelScale, 0.5f,
                    RailArt.a(PALETTE.inkSoft(), alpha * 0.68f));
        }
        boolean on = participating == null || participating;
        drawFareBox(g, font, join, x0, y, joinW, boxH, s, on, participationHover == 0, now, alpha, 0);
        drawFareBox(g, font, out, x1, y, outW, boxH, s, !on, participationHover == 1, now, alpha, 1);
        participationBoxes[0][0] = x0; participationBoxes[1][0] = x1;
        participationBoxes[0][1] = participationBoxes[1][1] = y;
        participationBoxes[0][2] = joinW; participationBoxes[1][2] = outW;
        participationBoxes[0][3] = participationBoxes[1][3] = boxH;
    }

    /** 一格「票价框」：选中的那格为纯净香槟金实心渐变配深午夜蓝墨色并打孔；非选中格保持高辨识度细框。 */
    private void drawFareBox(GuiGraphics g, Font font, Component text, float x, float y, float w, float h, float s,
                             boolean active, boolean hover, long now, float alpha, int index) {
        boolean waiting = participationRequestedAt >= 0L && !active;
        float pulse = waiting ? 0.5f + 0.5f * Mth.sin((now - participationRequestedAt) / 90.0f) : 0.0f;
        GuiGeo geo = GuiGeo.begin(g);
        if (active && !lightweight) {
            geo.convexV(RailArt.chamfer(x, y + 1.2f, w, h, 2.5f), y, y + h,
                    RailArt.a(0xFF3E2914, alpha * 0.72f), RailArt.a(0xFF140D08, alpha * 0.80f));
            geo.convexV(RailArt.chamfer(x, y, w, h, 2.5f), y, y + h,
                    RailArt.a(hover ? 0xFFFFF8DC : 0xFFFFF0C6, alpha), RailArt.a(0xFFD9AE60, alpha));
            geo.line(x + 2.5f, y + 0.8f, x + w - 2.5f, y + 0.8f, 0.75f, RailArt.a(0xFFFFFFFF, alpha * 0.65f));
        } else if (active) {
            geo.convexV(RailArt.chamfer(x, y, w, h, 2.5f), y, y + h,
                    RailArt.a(0xFFF2DDA6, alpha), RailArt.a(0xFFCFA256, alpha));
        } else {
            geo.convexV(RailArt.chamfer(x, y, w, h, 2.5f), y, y + h,
                    RailArt.a(0xFF0A1432, (hover || waiting ? 0.58f + 0.12f * pulse : 0.42f) * alpha),
                    RailArt.a(0xFF060C20, 0.52f * alpha));
        }
        int edge = active ? RailArt.a(RailArt.CHAMPAGNE, alpha)
                : RailArt.a(hover ? RailArt.BRASS_LIGHT : 0xFFB4C2E0, alpha * (hover ? 0.95f : 0.72f));
        geo.outline(RailArt.chamfer(x, y, w, h, 2.5f), active ? 0.95f : 0.65f, edge);
        // 打孔：选中格左侧一个圆孔，切换时孔从无到有，纸屑飞出
        float hx = x + 6.5f;
        float hy = y + h / 2.0f;
        if (active) {
            float p = motionScale <= 0.01f || participationChangedAt < 0L ? 1.0f
                    : TransitionFx.clamp01((now - participationChangedAt) / (float) PUNCH_MS);
            float r = 2.5f * (p >= 1.0f ? 1.0f : easeOutBack(Math.min(1.0f, p * 2.2f)));
            TicketArt.punchHole(geo, hx, hy, r, RailArt.a(0xFF091228, alpha), RailArt.a(0xFF8A632A, alpha));
            if (p < 1.0f) {
                float chipX = hx + p * 14.0f;
                float chipY = hy + p * p * 22.0f;
                geo.disc(chipX, chipY, 2.4f * (1.0f - p * 0.4f), 2.4f * (0.5f + 0.5f * Mth.cos(p * 14.0f)),
                        RailArt.a(PALETTE.paperTop(), (1.0f - p) * alpha), RailArt.a(PALETTE.paperBottom(), (1.0f - p) * alpha));
            }
        } else {
            geo.ring(hx, hy, 2.1f, 2.65f, RailArt.a(0xFF9FB0D4, alpha * 0.68f));
        }
        geo.end();
        int color = active ? RailArt.a(0xFF0A1022, alpha)
                : RailArt.a(hover ? RailArt.CHAMPAGNE : 0xFFDCE4F5, alpha);
        TicketArt.drawScaled(g, font, text, snap(x + 12.2f), snap(y + (h - 8.0f * s) / 2.0f), s, color);
    }

    private void drawCarryOnLabel(GuiGraphics g, Font font, float alpha) {
        labelPair(g, font, "inventory.habitrain_core.ticket.carry_on", SLOT_X0, 109.0f,
                labelInk(alpha, .92f), alpha);
        // 行李架：槽位行两端的短黄铜挂杆（同时包纳槽位下方微缩编号标尺）
        GuiGeo geo = GuiGeo.begin(g);
        float y = SLOT_Y + 9.0f;
        int brass = RailArt.a(RailArt.BRASS_DIM, alpha * 0.8f);
        float rowRight = SLOT_X0 + SLOT_PITCH * 9.0f - 2.0f;
        if (!lightweight) {
            float[] rack = RailArt.chamfer(SLOT_X0 - 3, SLOT_Y - 1.6f, rowRight - SLOT_X0 + 6, 25.4f, 2);
            geo.convexV(rack, SLOT_Y - 1.6f, SLOT_Y + 23.8f, RailArt.a(0xFF050B1E, alpha), RailArt.a(0xFF1C2B4A, alpha));
            geo.outline(rack, 0.7f, brass);
            geo.line(SLOT_X0 - 1, SLOT_Y + 23.8f, rowRight + 1, SLOT_Y + 23.8f, 0.8f,
                    RailArt.a(RailArt.BRASS_LIGHT, 0.82f * alpha), brass);
        }
        geo.rect(PHOTO_X, y - 0.4f, SLOT_X0 - 3.0f, y + 0.4f, brass);
        geo.rect(rowRight + 3.0f, y - 0.4f, BODY_RIGHT, y + 0.4f, brass);
        geo.diamond(PHOTO_X, y, 1.4f, 1.4f, brass);
        geo.diamond(BODY_RIGHT, y, 1.4f, 1.4f, brass);
        geo.end();
    }

    private void drawStub(GuiGraphics g, Font font, long now, float alpha) {
        float left = shape.stubLeft();
        float right = TICKET_W - shape.inset() - 2.0f;
        float cx = (left + right) / 2.0f;
        Component time = texts.label("inventory.habitrain_core.ticket.time");
        float s = cs(time.getString(), 1.0f);
        TicketArt.drawCentered(g, font, time, snap(cx), 28.0f, s, labelInk(alpha, .9f));
        String date = clockText.date();
        if (!date.equals(dateString)) {
            dateString = date;
            dateLabel = Component.literal(date);
        }
        float ds = cs(date, 0.5f);
        TicketArt.drawCentered(g, font, dateLabel, snap(cx), 55.0f, ds, RailArt.a(PALETTE.inkSoft(), alpha));

        drawCheckStamp(g, font, cx, CHECK_Y, now, alpha);

        Component gate = texts.label("inventory.habitrain_core.ticket.gate");
        float gs = cs(gate.getString(), 1.0f);
        Component gateNo = gateLabel;
        float total = font.width(gate) * gs + 3.0f + font.width(gateNo) * gs;
        float gx = snap(cx - total / 2.0f);
        TicketArt.drawScaled(g, font, gate, gx, 106.0f, gs, labelInk(alpha, .9f));
        TicketArt.drawScaled(g, font, gateNo, gx + font.width(gate) * gs + 3.0f, 106.0f, gs,
                RailArt.a(RailArt.BRASS_LIGHT, alpha));

        GuiGeo geo = GuiGeo.begin(g);
        TicketArt.barcode(geo, left + 2.0f, 119.0f, right - left - 4.0f, 17.0f, serialHash(),
                RailArt.a(PALETTE.ink(), alpha * 0.8f));
        geo.end();
        String digits = serialDigits;
        float ss = cs(digits, 0.5f);
        TicketArt.drawCentered(g, font, serialNumber, snap(cx), 138.0f, ss,
                RailArt.a(PALETTE.inkSoft(), alpha * 0.8f));
    }

    /** 副券上的检票戳采用当前角色的票面样式，旁观者沿用冷银白/淡琥珀虚线双圈。 */
    private void drawCheckStamp(GuiGraphics g, Font font, float cx, float cy, long now, float alpha) {
        boolean on = participating == null || participating;
        long since = motionScale <= 0.01f ? Long.MAX_VALUE : participationChangedAt >= 0L ? now - participationChangedAt
                : reentryAt >= 0L ? Long.MAX_VALUE : now - openedAt - CHECK_AT_MS;
        if (since < 0L) {
            return;
        }
        float slam = since == Long.MAX_VALUE ? 1.0f : TransitionFx.clamp01(since / 160.0f);
        float impact = 1.0f + (1.0f - TransitionFx.easeOutCubic(slam)) * 0.9f;
        float a = alpha * TransitionFx.clamp01(slam * 2.5f);
        int ink = on ? 0xFFF56558 : 0xFFE2E8F5;
        var style = on ? ticketStyle() : null;
        int accentInk = on ? borderInk(style, 0xFFFFE5B0) : 0xFFE8C98A;
        float r = 18.0f;
        Component main = texts.label(on ? "inventory.habitrain_core.ticket.checked"
                : "inventory.habitrain_core.ticket.watching");
        String sub = secondaryLabels() ? texts.subtitle(on ? "inventory.habitrain_core.ticket.checked"
                : "inventory.habitrain_core.ticket.watching") : "";
        g.pose().pushPose();
        try {
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(style != null ? style.ticketStampAngleDeg() : on ? -5.5f : -3.5f));
        g.pose().scale(impact, impact, 1.0f);
        GuiGeo geo = GuiGeo.begin(g);
        geo.disc(0, 0, r + 0.6f, RailArt.a(0xFF0A132C, 0.42f * a));
        int c = RailArt.a(ink, 0.96f * a);
        int cAcc = RailArt.a(accentInk, 0.86f * a);
        if (on) {
            geo.ring(0, 0, r - 1.4f, r, c);
            geo.ring(0, 0, r - 3.1f, r - 2.4f, cAcc);
            geo.diamond(0, r - 5.4f, 1.2f, 1.2f, cAcc);
        } else {
            for (int i = 0; i < 18; i++) {
                float a0 = Mth.TWO_PI * i / 18.0f;
                geo.arc(0, 0, r - 1.15f, r, 1.0f, a0, a0 + Mth.TWO_PI / 30.0f, c, c);
            }
            geo.ring(0, 0, r - 3.1f, r - 2.5f, RailArt.a(accentInk, 0.65f * a));
        }
        // 轻微缺墨纹理（压低底色遮挡率，绝不吃掉笔划）
        if (!lightweight) {
            for (int i = 0; i < 10; i++) {
                float ang = TicketArt.hash(i * 7 + 3) * Mth.TWO_PI;
                float d = (0.55f + 0.42f * TicketArt.hash(i * 13 + 1)) * r;
                float size = 0.35f + TicketArt.hash(i * 5) * 0.5f;
                geo.rect(Mth.cos(ang) * d, Mth.sin(ang) * d, Mth.cos(ang) * d + size, Mth.sin(ang) * d + size,
                        RailArt.a(PALETTE.paperTop(), 0.28f * a));
            }
        }
        geo.end();
        float ms = Math.min(cs(main.getString(), 1.0f), (r * 2.0f - 5.5f) / Math.max(1, font.width(main)));
        int mainTextCol = on ? RailArt.a(0xFFFF8275, a) : RailArt.a(0xFFEDF2FC, a);
        TicketArt.drawCentered(g, font, main.copy().withStyle(ChatFormatting.BOLD), 0.0f,
                -6.2f * ms + (sub.isBlank() ? 2.4f : -0.4f), ms, mainTextCol);
        if (!sub.isBlank()) {
            float subScale = cs(sub, 0.5f);
            TicketArt.drawCentered(g, font, Component.literal(sub), 0.0f, 3.2f, subScale, cAcc);
        }
        } finally {
            g.pose().popPose();
        }
        if (on && slam < 1.0f && participationChangedAt >= 0L) {
            TicketArt.inkSplash(g, cx, cy, r * 1.4f, ink, slam, 5);
        }
    }

    /** 翻牌时钟：FlapBoard 内部用 scissor 裁切，必须在未缩放的 GUI 坐标里画；入场旋转结束后才出现。 */
    private void drawClock(GuiGraphics g, Font font, long now) {
        if (ticketRot != 0.0f) {
            return;
        }
        boolean due = reentryAt >= 0L || now - openedAt >= CLOCK_AT_MS;
        clock.set(due || motionScale <= 0.01f ? clockText.time() : "");
        int tileH = Math.max(5, Math.round(11.0f * k));
        int tileW = Math.round(tileH * 0.78f);
        int gap = Math.max(1, Math.round(k));
        float cx = (shape.stubLeft() + TICKET_W - shape.inset() - 2.0f) / 2.0f;
        int x = Math.round(ticketX + cx * k - clock.tileWidth(tileW, gap) / 2.0f);
        int y = Math.round(ticketY + 39.0f * k + (13.0f * k - tileH) / 2.0f);
        clock.render(g, font, x, y, tileW, tileH, gap, RailArt.CHAMPAGNE, RailArt.NIGHT_3, RailArt.NIGHT_1, ticketAlpha,
                !lightweight && motionScale > 0.01f);
    }

    /** 快捷栏槽位框：按物品实际落点（取整后的 GUI 坐标）画，保证与物品严格对齐；入场旋转期间随票面同轴旋转。 */
    private void drawSlotFrames(GuiGraphics g, long now, int mouseX, int mouseY) {
        LocalPlayer player = mc.player;
        int selected = player == null ? -1 : player.getInventory().selected;
        float size = 16.0f * k;
        float pad = 1.0f * k;
        boolean settled = ticketRot == 0.0f;
        if (!settled) {
            g.pose().pushPose();
        }
        try {
            if (!settled) {
                float pivotX = ticketX + TICKET_W * k / 2.0f;
                float pivotY = ticketY + TICKET_H * k / 2.0f;
                g.pose().translate(pivotX, pivotY, 0.0f);
                g.pose().mulPose(Axis.ZP.rotationDegrees(ticketRot));
                g.pose().translate(-pivotX, -pivotY, 0.0f);
            }
            GuiGeo geo = GuiGeo.begin(g);
            for (int i = 0; i < 9; i++) {
                float x = slotFrameX(ticketX, i, k);
                float y = slotFrameY(ticketY, k);
                boolean hover = settled && (spatial ? overSlot(i, mouseX, mouseY)
                        : mouseX >= x - pad && mouseX < x + size + pad
                        && mouseY >= y - pad && mouseY < y + size + pad);
                boolean sel = i == selected;
                geo.rectV(x - pad, y - pad, x + size + pad, y + size + pad, RailArt.a(RailArt.NIGHT_0, 0.62f * ticketAlpha),
                        RailArt.a(RailArt.NIGHT_1, 0.5f * ticketAlpha));
                geo.rect(x - pad, y - pad, x + size + pad, y - pad + 1.5f * k, RailArt.a(0xFF000000, 0.35f * ticketAlpha));
                if (!lightweight) {
                    geo.rectV(x, y, x + size, y + size, RailArt.a(0xFF000005, 0.6f * ticketAlpha),
                            RailArt.a(hover || sel ? RailArt.BRASS : 0xFF849ECB, (hover || sel ? 0.35f : 0.14f) * ticketAlpha));
                    if (spatialBlend > 0.01f) {
                        // Inset lip, with a reflected warm edge on the side away from the light.
                        float bevel = 1.8f * k;
                        float sb = spatialBlend * ticketAlpha;
                        geo.rectV(x, y, x + size, y + bevel, RailArt.a(0xFF030717, 0.74f * sb), 0x00030717);
                        geo.rectH(x, y, x + bevel, y + size, RailArt.a(0xFF030717, 0.60f * sb), 0x00030717);
                        int bounce = RailArt.a(RailArt.BRASS_LIGHT, (hover || sel ? .6f : .22f) * sb);
                        geo.rectH(x + size - bevel, y, x + size, y + size, 0x00FFDB92, bounce);
                        geo.rectV(x, y + size - bevel, x + size, y + size, 0x00FFDB92, bounce);
                    }
                    geo.line(x, y + size, x + size, y + size, 0.65f * k, RailArt.a(RailArt.CHAMPAGNE, 0.4f * ticketAlpha));
                }
                int edge = sel ? RailArt.a(RailArt.BRASS_LIGHT, ticketAlpha)
                        : RailArt.a(hover ? RailArt.BRASS : RailArt.BRASS_DIM, ticketAlpha * (hover ? 1.0f : 0.75f));
                geo.rectOutline(x - pad, y - pad, x + size + pad, y + size + pad, (sel ? 0.95f : 0.55f) * k, edge);
                if (sel) {
                    geo.rect(x + size * 0.2f, y - pad - 0.9f * k, x + size * 0.8f, y - pad,
                            RailArt.a(RailArt.CHAMPAGNE, ticketAlpha));
                }
            }
            geo.end();
            Font font = mc.font;
            float tiny = StampArt.crispDu("0", 0.5f, k) * k;
            for (int i = 0; i < 9; i++) {
                float x = slotFrameX(ticketX, i, k);
                float y = slotFrameY(ticketY, k);
                boolean sel = i == selected;
                int numColor = sel
                        ? RailArt.a(RailArt.CHAMPAGNE, ticketAlpha)
                        : RailArt.a(RailArt.TEXT_MUTED, 0.84f * ticketAlpha);
                TicketArt.drawCentered(g, font, TicketTextCache.HOTBAR_NUMBERS[i],
                        x + size / 2.0f, y + size + pad + 1.1f * k, tiny, numColor);
            }
            if (!lightweight && selected >= 0 && selected < 9) {
                GuiGeo glow = GuiGeo.glow(g);
                float x = slotFrameX(ticketX, selected, k);
                float y = slotFrameY(ticketY, k);
                float breathe = 0.75f + 0.25f * Mth.sin((now - openedAt) / 420.0f * motionScale);
                glow.softGlow(x + size / 2.0f, y + size / 2.0f, size * 0.9f, size * 0.9f, RailArt.BRASS_LIGHT,
                        Math.round(46 * breathe * ticketAlpha));
                glow.end();
            }
        } finally {
            if (!settled) {
                g.pose().popPose();
            }
        }
    }

    // ---------- 本局参与 ----------

    private void updateParticipation(long now) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        boolean current;
        try {
            current = ParticipationComponent.KEY.get(player.level()).isParticipating(player);
        } catch (RuntimeException e) {
            current = true;
        }
        if (participating != null && participating != current) {
            participationChangedAt = now;
            participationRequestedAt = -1L;
            if (current) {
                TicketSounds.postmark();
            } else {
                TicketSounds.punch();
            }
        }
        participating = current;
        if (participationRequestedAt >= 0L && now - participationRequestedAt > 2500L) {
            participationRequestedAt = -1L;
        }
    }

    private int participationPartAt(double mx, double my) {
        if (participation == null || ticketRot != 0.0f) {
            return -1;
        }
        for (int i = 0; i < 2; i++) {
            float[] b = participationBoxes[i];
            if (b[2] <= 0.0f) {
                continue;
            }
            float x0 = ticketX + b[0] * k;
            float y0 = ticketY + b[1] * k;
            if (mx >= x0 && mx < x0 + b[2] * k && my >= y0 && my < y0 + b[3] * k) {
                return i;
            }
        }
        return -1;
    }

    // ==================== 输入 ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!showing || failed || (button != 0 && button != 1)) {
            return false;
        }
        long now = Util.getMillis();
        if (button == 1) {
            if (ticketRot == 0.0f && pending == null && overFacingButton(mouseX, mouseY)) {
                keyboardIndex = -1;
                cycleViewMode(-1);
                return true;
            }
            return false;
        }
        keyboardIndex = -1;
        if (ticketRot != 0.0f || pending != null) {
            return isMouseOver(mouseX, mouseY);
        }
        int index = stampIndexAt(mouseX, mouseY);
        if (index >= 0) {
            clickStamp(stamps.get(index), now);
            return true;
        }
        if (pager[0] >= 0 && mouseY >= pager[1] && mouseY < pager[5]) {
            if (mouseX >= pager[0] && mouseX < pager[2]) {
                changePage(-1);
                return true;
            }
            if (mouseX >= pager[3] && mouseX < pager[4]) {
                changePage(1);
                return true;
            }
        }
        if (overFacingButton(mouseX, mouseY)) {
            cycleViewMode(1);
            return true;
        }
        int part = participationPartAt(mouseX, mouseY);
        if (part >= 0) {
            selectParticipation(part, now);
            return true;
        }
        return false;
    }

    private void selectParticipation(int part, long now) {
        boolean on = participating == null || participating;
        if (participation != null && participation.active && (part == 0) != on && participationRequestedAt < 0L) {
            participationRequestedAt = now;
            TicketSounds.punch();
            participation.onPress();
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!showing || failed) return false;
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            changePage(key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            keyboardIndex = Math.min(stamps.size() - 1, page * perPage);
            focused = true;
            return true;
        }
        boolean tab = key == GLFW.GLFW_KEY_TAB;
        boolean arrow = key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT
                || key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN;
        if (tab || focused && arrow) {
            int count = facingIndex() + (hasViewModeButton() ? 1 : 0);
            if (count == 0) return false;
            int direction = (tab && (modifiers & GLFW.GLFW_MOD_SHIFT) != 0)
                    || key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_UP ? -1 : 1;
            int next = keyboardIndex < 0 ? (direction < 0 ? count - 1 : page * perPage)
                    : Math.floorMod(keyboardIndex + direction, count);
            if (next < stamps.size() && next / perPage != page) changePage(next / perPage - page);
            keyboardIndex = next;
            focused = true;
            return true;
        }
        if (keyboardIndex >= 0 && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER
                || key == GLFW.GLFW_KEY_SPACE)) {
            if (keyboardIndex < stamps.size()) clickStamp(stamps.get(keyboardIndex), Util.getMillis());
            else if (hasViewModeButton() && keyboardIndex == facingIndex()) {
                if (!ClientKeyEdgeGuard.isRepeatEvent()) {
                    cycleViewMode((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1);
                }
            } else selectParticipation(keyboardIndex - stamps.size(), Util.getMillis());
            return true;
        }
        return false;
    }

    private void clickStamp(Stamp stamp, long now) {
        if (pending != null) {
            return;
        }
        if (isLocked(stamp)) {
            stamp.deniedAt = now;
            TicketSounds.denied();
            MenuPermissions.showDeniedMessage();
            return;
        }
        stamp.clickedAt = now;
        visited.add(stamp.key);
        TicketSounds.postmark();
        pending = stamp;
        pendingAt = now + ACTION_DELAY_MS;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!showing || failed || pages <= 1 || scrollY == 0.0) {
            return false;
        }
        changePage(scrollY < 0.0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        // 整张票及上下两排邮票的范围：滚轮在这里翻邮票页（Screen 只把滚轮交给鼠标下的子元素）
        return showing && mouseX >= ticketX - 12.0f * k && mouseX < ticketX + (TICKET_W + 12.0f) * k
                && mouseY >= ticketY - (PEEK_HOVER + 6.0f) * k && mouseY < ticketY + (TICKET_H + PEEK_HOVER + 16.0f) * k;
    }

    @Override
    public void setFocused(boolean focused) {
        this.focused = focused;
        if (!focused) {
            this.keyboardIndex = -1;
        }
    }

    @Override
    public boolean isFocused() {
        return focused;
    }

    @Override
    public NarrationPriority narrationPriority() {
        if (!showing) return NarrationPriority.NONE;
        return keyboardIndex >= 0 ? NarrationPriority.FOCUSED
                : hovered >= 0 || facingHovered ? NarrationPriority.HOVERED : NarrationPriority.NONE;
    }

    @Override
    public void updateNarration(NarrationElementOutput output) {
        int index = keyboardIndex >= 0 ? keyboardIndex : hovered;
        if (hasViewModeButton() && (index == facingIndex() || index < 0 && facingHovered)) {
            output.add(NarratedElementType.TITLE, texts.label(facingKey()));
            output.add(NarratedElementType.USAGE, texts.label(facingKey() + ".hint"));
            return;
        }
        if (index >= 0 && index < stamps.size()) {
            output.add(NarratedElementType.TITLE, stamps.get(index).label);
        } else if (keyboardIndex >= stamps.size()) {
            output.add(NarratedElementType.TITLE, texts.label(keyboardIndex == stamps.size()
                    ? "inventory.habitrain_core.ticket.join" : "inventory.habitrain_core.ticket.sit_out"));
        }
        output.add(NarratedElementType.USAGE, texts.label(index >= 0 && index < stamps.size()
                && stamps.get(index).source == modeButton ? "inventory.habitrain_core.ticket.mode.hint"
                : "inventory.habitrain_core.ticket.controls_pages"));
    }

    // ==================== 工具 ====================

    /** 在已缩放 k 的票面坐标里，按文字内容取整到屏幕像素的缩放。 */
    private float cs(String text, float desired) {
        return StampArt.crispDu(text, desired, k);
    }

    /** 票面坐标对齐到屏幕像素。 */
    private float snap(float du) {
        double gs = TicketArt.safeGuiScale();
        double unit = k * gs;
        return unit <= 0.0 ? du : (float) (Math.round(du * unit) / unit);
    }

    /** 小标签 + 另一种语言的宽字距副标签。 */
    private void labelPair(GuiGraphics g, Font font, String key, float x, float y, int color, float alpha) {
        Component label = texts.label(key);
        float s = cs(label.getString(), 1.0f);
        TicketArt.drawScaled(g, font, label, x, y, s, color);
        drawSub(g, font, texts.subtitle(key), x + font.width(label) * s + 3.0f, y, s, 0.5f,
                RailArt.a(PALETTE.inkSoft(), alpha * 0.6f));
    }

    private void drawSub(GuiGraphics g, Font font, String text, float x, float mainY, float mainScale, float desired,
                         int color) {
        if (!secondaryLabels() || text == null || text.isBlank()) {
            return;
        }
        float s = cs(text, desired);
        TicketArt.drawTrackedLeft(g, font, text, x, mainY + 8.0f * mainScale - 8.0f * s, s, color);
    }

    private boolean secondaryLabels() {
        return !spatial && k * TicketArt.safeGuiScale() >= 2.75;
    }

    private int serialHash() {
        LocalPlayer player = mc.player;
        return player == null ? 0 : player.getUUID().hashCode() * 31 + 17;
    }

    private void updatePassengerText() {
        LocalPlayer player = mc.player;
        UUID id = player == null ? null : player.getUUID();
        String name = player == null ? "" : player.getGameProfile().getName();
        if (Objects.equals(id, passengerId) && name.equals(passengerName)) return;
        passengerId = id;
        passengerName = name;
        int hash = id == null ? 0 : id.hashCode();
        serialDigits = String.format(Locale.ROOT, "%07d", Math.floorMod(serialHash(), 10_000_000));
        serialLabel = Component.literal("No." + serialDigits);
        serialNumber = Component.literal(serialDigits);
        carLabel = Component.literal(String.format(Locale.ROOT, "%02d", 1 + Math.floorMod(hash >>> 3, 8)));
        seatLabel = Component.literal((1 + Math.floorMod(hash >>> 7, 16)) + String.valueOf("ABCD".charAt(Math.floorMod(hash >>> 11, 4))));
        gateLabel = Component.literal(String.format(Locale.ROOT, "%02d", 1 + Math.floorMod(serialHash() >>> 5, 12)));
        nameLabel = Component.literal(name).withStyle(ChatFormatting.BOLD);
        revealedCharacters = -1;
    }

    private static float easeOutBack(float x) {
        float c1 = 1.5f;
        float c3 = c1 + 1.0f;
        float t = TransitionFx.clamp01(x) - 1.0f;
        return 1.0f + c3 * t * t * t + c1 * t * t;
    }

    /** 物品落入槽位：落下后轻弹一下。返回剩余高度比例（1 = 起点，0 = 落定）。 */
    private static float bounceDrop(float p) {
        if (p < 0.6f) {
            float t = p / 0.6f;
            return 1.0f - t * t;
        }
        float t = (p - 0.6f) / 0.4f;
        return Mth.sin(t * Mth.PI) * 0.18f;
    }

    static String keyOf(Button button) {
        String key = keyOf(button.getMessage());
        return key.isBlank() ? "icon_" + Integer.toHexString(System.identityHashCode(button)) : key;
    }

    static String keyOf(Component label) {
        ComponentContents contents = label.getContents();
        if (contents instanceof TranslatableContents translatable) {
            return translatable.getKey();
        }
        return label.getString();
    }

    /** 自有受限入口按键识别，其余管理员项沿用上游的红色标记。 */
    static boolean isRestricted(Component label) {
        String key = keyOf(label);
        if (TASK_SETTINGS_KEY.equals(key) || MAP_ROTATION_KEY.equals(key) || ROLE_ROSTER_KEY.equals(key)) return true;
        TextColor color = label.getStyle().getColor();
        return color != null && color.equals(TextColor.fromLegacyFormat(ChatFormatting.RED));
    }

    /**
     * 按翻译键的最后一段挑图标（上游键都带 {@code limited_inventory} 前缀，不能对整个键做包含判断）；
     * 未知的新菜单项用水晶。
     */
    static WireModels.Icon iconFor(String key) {
        if (TicketPerformanceButton.KEY.equals(key)) return WireModels.Icon.FEATHER;
        if (TicketShopStyleButton.KEY.equals(key)) return WireModels.Icon.TICKET;
        String full = key.toLowerCase(Locale.ROOT);
        String k = full.substring(full.lastIndexOf('.') + 1);
        if (k.contains("setting")) {
            return WireModels.Icon.GEAR;
        }
        if (k.equals("map_introduction")) {
            return WireModels.Icon.GLOBE;
        }
        if (k.equals("introduction")) {
            return WireModels.Icon.TOP_HAT;
        }
        if (k.contains("map")) {
            return WireModels.Icon.TURNTABLE;
        }
        if (k.contains("record")) {
            return WireModels.Icon.TROPHY;
        }
        if (k.contains("skin") || k.contains("wardrobe")) {
            return WireModels.Icon.DRESS_FORM;
        }
        if (k.contains("backpack") || k.contains("inventory") || k.contains("storage")) {
            return WireModels.Icon.SUITCASE;
        }
        if (k.contains("game_menu") || k.contains("manage")) {
            return WireModels.Icon.STOPWATCH;
        }
        if (k.contains("roster")) {
            return WireModels.Icon.CARDS;
        }
        if (k.contains("guess")) {
            return WireModels.Icon.MAGNIFIER;
        }
        if (k.contains("loot") || k.contains("lottery") || k.contains("gacha")) {
            return WireModels.Icon.GIFT;
        }
        if (k.contains("mail")) {
            return WireModels.Icon.ENVELOPE;
        }
        return WireModels.Icon.CRYSTAL;
    }

    static StampArt.Ink inkFor(String key, int index) {
        return switch (iconFor(key)) {
            case TOP_HAT -> StampArt.BURGUNDY;
            case GLOBE -> StampArt.SAPPHIRE;
            case TURNTABLE -> StampArt.TEAL;
            case TROPHY -> StampArt.OCHRE;
            case DRESS_FORM -> StampArt.PLUM;
            case SUITCASE -> StampArt.CHESTNUT;
            case GEAR -> StampArt.SLATE;
            case STOPWATCH -> StampArt.VERMILION;
            case CARDS -> StampArt.EMERALD;
            case MAGNIFIER -> StampArt.INDIGO;
            case FEATHER -> StampArt.TEAL;
            case TICKET -> StampArt.OCHRE;
            default -> StampArt.ROTATION[Math.floorMod(key.hashCode() + index, StampArt.ROTATION.length)];
        };
    }

    /** 一枚邮票：对应一个菜单动作（包括本地简洁模式）。 */
    private static final class Stamp {
        final Button source;
        Component label;
        final boolean restricted;
        final String key;
        final WireModels.Icon icon;
        final StampArt.Ink ink;
        final int number;
        final float tilt;
        float fan;
        StampArt.Face face;
        final StampArt.Cache art = new StampArt.Cache();
        boolean truncated;
        boolean locked;
        float hover;
        float yaw;
        long clickedAt = -1L;
        long deniedAt = -1L;
        // 本帧布局
        boolean shown;
        boolean top;
        float intro;
        float gx;
        float gy;

        Stamp(Button source, Component label, String key, WireModels.Icon icon, StampArt.Ink ink, int number) {
            this.source = source;
            this.label = label;
            this.restricted = isRestricted(label);
            this.key = key;
            this.icon = icon;
            this.ink = ink;
            this.number = number;
            this.tilt = (TicketArt.hash(key.hashCode()) - 0.5f) * 5.0f;
            this.yaw = TicketArt.hash(key.hashCode() * 3) * Mth.TWO_PI;
        }
    }
}
