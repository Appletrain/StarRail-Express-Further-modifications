package com.habitrain.core.client.gui;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.role.RoleIntroduceScreenRefreshAccess;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry;
import org.agmas.noellesroles.utils.FlagUtils;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 星轨快车 · 夜行乘员名录（替代上游 {@code RoleIntroduceScreen}）。
 *
 * <p>视觉主题为 1920 年代「装饰艺术（Art Deco）夜行列车」：黑漆底、金箔线、阵营宝石色。</p>
 * <ul>
 *   <li><b>进入</b>：两扇漆面车厢门在门缝金光中向两侧滑开，金线沿阶梯角框自顶部向两侧描绘，
 *       标题字距由宽收拢，九大分类逐个落位，名录卡片与档案依次浮现。</li>
 *   <li><b>浏览</b>：分类拱顶石滑块、选中滑轨、档案徽章回弹与放射纹旋转、切换扫光、
 *       页签下划线弹性滑动、正文按位置错峰浮现，所有缓动与帧率无关。</li>
 *   <li><b>关闭</b>：内容向两侧收拢，车厢门合拢并在门缝闪光后整体淡出，再交还上一界面。</li>
 * </ul>
 * <p>{@code F6} 简洁模式（与背包共享）或「屏幕效果」为 0 时关闭全部动效，界面即开即关。</p>
 */
@Environment(EnvType.CLIENT)
public final class AppleRoleArchiveScreen extends Screen implements RoleIntroduceScreenRefreshAccess {

    private static final int SCROLL_W = 4;
    private static final int SCROLL_MIN_THUMB = 16;
    private static final String SUBTITLE = "STAR RAIL EXPRESS  \u00B7  CREW REGISTRY";

    // 时间轴（毫秒）
    private static final long DOOR_HOLD_MS = 110L;
    private static final long DOOR_OPEN_MS = 540L;
    private static final long REVEAL_AT = 230L;
    private static final long CLOSE_RETRACT_MS = 170L;
    private static final long CLOSE_DOOR_AT = 60L;
    private static final long CLOSE_DOOR_MS = 270L;
    private static final long CLOSE_FADE_AT = 340L;
    private static final long CLOSE_FADE_MS = 150L;
    private static final long HERO_SWITCH_MS = 480L;

    private static final int BTN_BACK = 0;
    private static final int BTN_PERF = 1;
    private static final int BTN_CLOSE = 2;

    private final @Nullable Screen parent;
    private final RoleArchiveCatalog catalog = new RoleArchiveCatalog();

    private @Nullable Object selectedEntry;
    private final List<RoleArchiveTabs.Tab> detailTabs = new ArrayList<>();
    private int activeTabIndex;

    // 滚动
    private float listScroll;
    private float listTargetScroll;
    private float maxListScroll;
    private float detailScroll;
    private float detailTargetScroll;
    private float maxDetailScroll;
    private boolean draggingListSb;
    private boolean draggingDetailSb;
    private double dragStartY;
    private float dragStartScroll;

    // 时钟
    private long openedAtMs = -1L;
    private long lastFrameMs = -1L;
    private long closingAtMs = -1L;
    private long selectedAtMs = -1L;
    private long tabSwitchedAtMs = -1L;
    private long listChangedAtMs = -1L;
    private boolean closeDispatched;

    // 动画量
    private int currentAccent = DecoArt.GOLD;
    private float parallaxX;
    private float parallaxY;
    private float displayCount = -1.0f;
    private float gliderY = -1.0f;
    private boolean snapGlider = true;
    private float catUnderX = -1.0f;
    private float catUnderW;
    private float modePillX = -1.0f;
    private float modePillW;
    private float tabUnderX = -1.0f;
    private float tabUnderW;
    private float searchFocusAnim;
    private float backAnim;
    private float filterAnim;
    private final float[] catHover = new float[RoleArchiveCatalog.CATEGORIES.size()];
    private final float[] modeHover = new float[RoleArchiveCatalog.FilterMode.values().length];
    private final float[] tabHover = new float[16];
    private final float[] btnHover = new float[3];
    private final float[] fBtnHover = new float[4];
    private final Map<Object, Float> cardHover = new HashMap<>();
    private boolean lightweight;
    private float motionScale = 1.0f;

    // 平移偏移（scissor 不随 pose 变换，需手动叠加）
    private int offX;
    private int offY;

    // 控件与布局
    private EditBox searchBox;
    private boolean compact;
    private int stageX, stageW, headerY, headerH, catY, catH, footerH;
    private int panelY, panelH, pad;
    private int leftX, leftW, rightX, rightW;
    private int searchX, searchY, searchW, searchH, clearX, clearY, clearSize;
    private int listX, listY, listW, listH, listSbX, cardH, cardGap;
    private int modeX, modeY, modeW, modeH;
    private int heroX, heroY, heroW, heroH;
    private int tabX, tabY, tabW, tabH;
    private int wellX, wellY, wellW, wellH;
    private int contentX, contentY, contentW, contentH, detailSbX;
    private int backX, perfX, closeX, btnY, btnH, backW, perfW, closeW;

    private final int[] catRectX = new int[RoleArchiveCatalog.CATEGORIES.size()];
    private final int[] catRectW = new int[RoleArchiveCatalog.CATEGORIES.size()];
    private final int[] modeRectX = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] modeRectW = new int[RoleArchiveCatalog.FilterMode.values().length];
    private final int[] tabRectX = new int[16];
    private final int[] tabRectW = new int[16];

    // 标签筛选面板
    private boolean filterOpen;
    private final LinkedHashMap<String, Component> allFlagOptions = new LinkedHashMap<>();
    private final List<String> visibleFlagKeys = new ArrayList<>();
    private final Set<String> draftFlags = new LinkedHashSet<>();
    private EditBox filterSearchBox;
    private float filterScroll;
    private float filterMaxScroll;
    private int fModalX, fModalY, fModalW, fModalH;
    private int fSearchX, fSearchY, fSearchW, fSearchH;
    private int fListX, fListY, fListW, fListH;
    private int fBtnAllX, fBtnClearX, fBtnCancelX, fBtnApplyX, fBtnY, fBtnW, fBtnH;
    private static final int F_ROW_H = 18;
    private static final int F_ROW_STRIDE = 20;

    public AppleRoleArchiveScreen(RoleIntroScreenRegistry.Request request) {
        super(Component.translatable("screen.habitrain_core.role_archive.title"));
        this.parent = request != null ? request.parent() : null;
        if (request != null) {
            if (request.initialRole() != null) {
                this.selectedEntry = catalog.normalizeEntry(request.initialRole());
            } else if (request.initialModifier() != null) {
                this.selectedEntry = request.initialModifier();
            }
            if (request.preferCurrentMode() && RoleArchiveCatalog.isGameRunning()) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.CURRENT);
            }
        }
    }

    // ==================== 生命周期 ====================

    @Override
    protected void init() {
        super.init();
        if (catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT
                && !RoleArchiveCatalog.canUseCurrentMode(this.minecraft)) {
            catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
        }
        computeLayout();
        initSearchBoxes();

        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);

        // 外部显式指定的角色在「当前」模式下不可见时，回退到全部模式保证立即可见
        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (!catalog.filteredEntries().contains(selectedEntry)
                    && catalog.mode() == RoleArchiveCatalog.FilterMode.CURRENT) {
                catalog.setMode(RoleArchiveCatalog.FilterMode.ALL);
                catalog.refresh(this.minecraft);
            }
        }
        if (selectedEntry == null && !catalog.filteredEntries().isEmpty()) {
            selectedEntry = catalog.filteredEntries().get(0);
        }
        recomputeListScrollBounds();
        rebuildTabs(Mth.clamp(activeTabIndex, 0, 15), false);
        scrollSelectedIntoView(true);
        snapGlider = true;
    }

    private void computeLayout() {
        compact = this.height <= 270 || this.width <= 440;
        int margin = compact ? 6 : 14;
        stageW = Math.max(260, Math.min(this.width - margin * 2, 860));
        stageX = (this.width - stageW) / 2;

        headerY = compact ? 3 : 7;
        headerH = compact ? 20 : 26;
        catY = headerY + headerH + (compact ? 2 : 4);
        catH = compact ? 16 : 19;
        panelY = catY + catH + (compact ? 5 : 8);
        footerH = compact ? 11 : 15;
        panelH = Math.max(110, this.height - panelY - footerH - 3);
        pad = compact ? 5 : 7;

        leftW = Mth.clamp(Math.round(stageW * 0.31f), 118, 232);
        int gap = compact ? 6 : 10;
        leftX = stageX;
        rightX = leftX + leftW + gap;
        rightW = Math.max(130, stageW - leftW - gap);

        // 左栏：搜索 / 名录 / 模式
        searchX = leftX + pad;
        searchY = panelY + pad;
        searchW = leftW - pad * 2;
        searchH = compact ? 14 : 16;
        clearSize = 10;
        clearX = searchX + searchW - clearSize - 2;
        clearY = searchY + (searchH - clearSize) / 2;
        modeH = compact ? 14 : 16;
        modeX = leftX + pad;
        modeW = leftW - pad * 2;
        modeY = panelY + panelH - pad - modeH;
        cardH = compact ? 24 : 28;
        cardGap = compact ? 2 : 3;
        listX = leftX + pad;
        listY = searchY + searchH + (compact ? 4 : 6);
        listW = Math.max(40, leftW - pad * 2 - SCROLL_W - 3);
        listH = Math.max(30, modeY - (compact ? 4 : 6) - listY);
        listSbX = leftX + leftW - pad - SCROLL_W;

        // 右栏：档案头 / 页签 / 展柜
        heroX = rightX + pad;
        heroY = panelY + pad;
        heroW = rightW - pad * 2;
        heroH = compact ? 40 : 58;
        tabX = heroX;
        tabY = heroY + heroH + (compact ? 3 : 5);
        tabW = heroW;
        tabH = compact ? 14 : 16;
        wellX = heroX;
        wellY = tabY + tabH + (compact ? 3 : 4);
        wellW = heroW;
        wellH = Math.max(36, panelY + panelH - pad - wellY);
        contentX = wellX + 8;
        contentY = wellY + 6;
        contentW = Math.max(40, wellW - 16 - SCROLL_W - 2);
        contentH = Math.max(20, wellH - 12);
        detailSbX = wellX + wellW - 5 - SCROLL_W;

        // 顶栏按钮
        btnH = 16;
        btnY = headerY + (headerH - btnH) / 2;
        closeW = 16;
        closeX = stageX + stageW - closeW;
        perfW = compact ? 44 : 62;
        perfX = closeX - perfW - 4;
        backW = compact ? 50 : 66;
        backX = perfX - backW - 4;

        // 标签筛选面板
        fModalW = Math.min(stageW - 24, 340);
        fModalH = Math.min(this.height - 24, 270);
        fModalX = (this.width - fModalW) / 2;
        fModalY = (this.height - fModalH) / 2;
        fSearchX = fModalX + 14;
        fSearchY = fModalY + 34;
        fSearchW = fModalW - 28;
        fSearchH = 14;
        fListX = fModalX + 12;
        fListY = fSearchY + fSearchH + 6;
        fListW = fModalW - 24;
        fBtnH = 16;
        fBtnY = fModalY + fModalH - fBtnH - 9;
        fListH = Math.max(40, fBtnY - 6 - fListY);
        fBtnW = (fModalW - 24 - 12) / 4;
        fBtnAllX = fModalX + 12;
        fBtnClearX = fBtnAllX + fBtnW + 4;
        fBtnCancelX = fBtnClearX + fBtnW + 4;
        fBtnApplyX = fBtnCancelX + fBtnW + 4;

        catUnderX = -1.0f;
        modePillX = -1.0f;
        tabUnderX = -1.0f;
    }

    private void initSearchBoxes() {
        String existing = searchBox != null ? searchBox.getValue() : catalog.searchQuery();
        if (searchBox != null) removeWidget(searchBox);
        searchBox = new EditBox(this.font, searchX + 15, searchY + (searchH - 8) / 2,
                Math.max(20, searchW - 30), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setTextColor(DecoArt.IVORY);
        searchBox.setValue(existing);
        searchBox.setResponder(this::onSearchChanged);
        addWidget(searchBox);

        String existingFilter = filterSearchBox != null ? filterSearchBox.getValue() : "";
        if (filterSearchBox != null) removeWidget(filterSearchBox);
        filterSearchBox = new EditBox(this.font, fSearchX + 15, fSearchY + (fSearchH - 8) / 2,
                Math.max(40, fSearchW - 20), 10, Component.translatable("screen.noellesroles.search.placeholder"));
        filterSearchBox.setBordered(false);
        filterSearchBox.setMaxLength(48);
        filterSearchBox.setHint(Component.translatable("screen.noellesroles.search.placeholder").withStyle(ChatFormatting.DARK_GRAY));
        filterSearchBox.setTextColor(DecoArt.IVORY);
        filterSearchBox.setValue(existingFilter);
        filterSearchBox.setResponder(text -> refreshVisibleFlagKeys());
        filterSearchBox.visible = filterOpen;
        filterSearchBox.active = filterOpen;
        addWidget(filterSearchBox);
    }

    @Override
    public void habitrain$refreshRoleExtensions() {
        catalog.reloadAvailableRoles();
        catalog.refresh(this.minecraft);
        recomputeListScrollBounds();
        if (selectedEntry != null) {
            selectedEntry = catalog.normalizeEntry(selectedEntry);
            if (!catalog.filteredEntries().contains(selectedEntry) && !catalog.filteredEntries().isEmpty()) {
                selectedEntry = catalog.filteredEntries().get(0);
            }
        } else if (!catalog.filteredEntries().isEmpty()) {
            selectedEntry = catalog.filteredEntries().get(0);
        }
        rebuildTabs(activeTabIndex, false);
    }

    @Override
    public void onClose() {
        if (filterOpen) {
            closeFilterModal();
            return;
        }
        beginClose();
    }

    private void beginClose() {
        if (closingAtMs >= 0L || !animated()) {
            finishClose();
            return;
        }
        closingAtMs = Util.getMillis();
        if (searchBox != null) searchBox.setFocused(false);
        draggingListSb = false;
        draggingDetailSb = false;
        ArchiveSounds.doorsClose();
    }

    private void finishClose() {
        if (closeDispatched) return;
        closeDispatched = true;
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.minecraft.setScreen(parent);
        }
    }

    private boolean animated() {
        return motionScale > 0.01f;
    }

    private boolean interactive() {
        return closingAtMs < 0L && !filterOpen;
    }

    // ==================== 数据联动 ====================

    private void onSearchChanged(String text) {
        catalog.setSearchQuery(text);
        applyListChange(true);
        boolean emptySearch = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchBox.setTextColor(emptySearch ? DecoArt.RUBY : DecoArt.IVORY);
    }

    /** 分类 / 模式 / 搜索 / 标签变化后的统一刷新：重算列表、复位滚动、播放名录错峰入场。 */
    private void applyListChange(boolean clearHistory) {
        if (clearHistory) catalog.clearHistory();
        listTargetScroll = 0.0f;
        catalog.refresh(this.minecraft);
        recomputeListScrollBounds();
        listChangedAtMs = Util.getMillis();
        if (selectedEntry == null || !catalog.filteredEntries().contains(selectedEntry)) {
            catalog.clearHistory();
            selectEntry(catalog.filteredEntries().isEmpty() ? null : catalog.filteredEntries().get(0), false, false);
        }
        scrollSelectedIntoView(true);
        snapGlider = true;
    }

    private void setCategory(int index) {
        if (index == catalog.categoryIndex()) return;
        catalog.setCategoryIndex(index);
        applyListChange(false);
        ArchiveSounds.category();
    }

    private void setMode(RoleArchiveCatalog.FilterMode mode) {
        if (mode == RoleArchiveCatalog.FilterMode.FILTER) {
            openFilterModal();
            return;
        }
        if (catalog.mode() == mode) return;
        catalog.setMode(mode);
        applyListChange(true);
        ArchiveSounds.toggle();
    }

    private void recomputeListScrollBounds() {
        int stride = cardH + cardGap;
        int totalH = Math.max(0, catalog.filteredEntries().size() * stride - cardGap);
        maxListScroll = Math.max(0.0f, totalH - listH);
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, maxListScroll);
        listScroll = Mth.clamp(listScroll, 0.0f, maxListScroll);
    }

    private void recomputeDetailScrollBounds() {
        if (activeTabIndex >= 0 && activeTabIndex < detailTabs.size()) {
            RoleArchiveTabs.Tab tab = detailTabs.get(activeTabIndex);
            tab.layout(this.font, contentW);
            maxDetailScroll = Math.max(0.0f, tab.contentHeight() - contentH);
        } else {
            maxDetailScroll = 0.0f;
        }
        detailTargetScroll = Mth.clamp(detailTargetScroll, 0.0f, maxDetailScroll);
        detailScroll = Mth.clamp(detailScroll, 0.0f, maxDetailScroll);
    }

    private void selectEntry(@Nullable Object next, boolean playSound, boolean pushHistory) {
        Object normalized = catalog.normalizeEntry(next);
        if (pushHistory && selectedEntry != null && normalized != null && !normalized.equals(selectedEntry)) {
            catalog.pushHistory(selectedEntry, activeTabIndex);
        }
        boolean changed = normalized != null ? !normalized.equals(selectedEntry) : selectedEntry != null;
        if (!changed) return;
        selectedEntry = normalized;
        selectedAtMs = Util.getMillis();
        if (playSound) {
            if (pushHistory) {
                ArchiveSounds.link();
            } else {
                ArchiveSounds.select(Math.max(0, catalog.filteredEntries().indexOf(normalized)));
            }
        }
        rebuildTabs(0, false);
    }

    private void rebuildTabs(int desiredTab, boolean playSound) {
        detailTabs.clear();
        if (selectedEntry != null) {
            detailTabs.addAll(RoleArchiveTabs.buildFor(selectedEntry, this::navigateCrossLink));
        }
        activeTabIndex = detailTabs.isEmpty() ? 0 : Mth.clamp(desiredTab, 0, detailTabs.size() - 1);
        detailScroll = 0.0f;
        detailTargetScroll = 0.0f;
        tabSwitchedAtMs = Math.max(tabSwitchedAtMs, Util.getMillis());
        recomputeDetailScrollBounds();
        if (playSound) ArchiveSounds.tab();
    }

    private void switchTab(int next) {
        if (next == activeTabIndex || next < 0 || next >= detailTabs.size()) return;
        activeTabIndex = next;
        detailScroll = 0.0f;
        detailTargetScroll = 0.0f;
        tabSwitchedAtMs = Util.getMillis();
        recomputeDetailScrollBounds();
        ArchiveSounds.tab();
    }

    private void navigateCrossLink(Object target) {
        if (target == null) return;
        selectEntry(target, true, true);
        scrollSelectedIntoView(false);
    }

    private void goBackHistory() {
        RoleArchiveCatalog.HistoryStep step = catalog.popHistory();
        if (step == null) return;
        selectedEntry = catalog.normalizeEntry(step.entry());
        selectedAtMs = Util.getMillis();
        rebuildTabs(step.tabIndex(), false);
        scrollSelectedIntoView(false);
        ArchiveSounds.back();
    }

    private void scrollSelectedIntoView(boolean snap) {
        if (selectedEntry == null) return;
        int idx = catalog.filteredEntries().indexOf(selectedEntry);
        if (idx < 0) return;
        float top = idx * (cardH + cardGap);
        float bottom = top + cardH;
        if (top < listTargetScroll) {
            listTargetScroll = top;
        } else if (bottom > listTargetScroll + listH) {
            listTargetScroll = bottom - listH;
        }
        listTargetScroll = Mth.clamp(listTargetScroll, 0.0f, maxListScroll);
        if (snap) listScroll = listTargetScroll;
    }

    private void toggleLightweightMode() {
        boolean next = !ClientVisualPreferences.isLightweightInventory();
        ClientVisualPreferences.setLightweightInventory(next);
        lightweight = next;
        ArchiveSounds.toggle();
    }

    // ==================== 渲染管线 ====================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        long now = Util.getMillis();
        lightweight = ClientVisualPreferences.isLightweightInventory();
        motionScale = lightweight ? 0.0f : (this.minecraft != null
                ? this.minecraft.options.screenEffectScale().get().floatValue() : 1.0f);
        boolean anim = animated();

        if (openedAtMs < 0L) {
            openedAtMs = now;
            long base = anim ? now + REVEAL_AT : now;
            listChangedAtMs = base + 120L;
            selectedAtMs = base + 140L;
            tabSwitchedAtMs = base + 300L;
            if (anim) ArchiveSounds.doorsOpen();
        }
        float dt = lastFrameMs < 0L ? 0.016f : Mth.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.08f);
        lastFrameMs = now;
        long t = now - openedAtMs;
        float timeSec = t / 1000.0f;

        // ---- 进入 / 关闭时间轴 ----
        float doorsOpen = anim ? DecoArt.easeInOutCubic(DecoArt.window(t, DOOR_HOLD_MS, DOOR_OPEN_MS)) : 1.0f;
        float seam = !anim ? 0.0f : (t < DOOR_HOLD_MS
                ? DecoArt.easeOutCubic(DecoArt.window(t, 0L, DOOR_HOLD_MS))
                : 1.0f - DecoArt.window(t, DOOR_HOLD_MS, 360L));
        float retract = 0.0f;
        float closeFade = 0.0f;
        if (closingAtMs >= 0L) {
            long ct = now - closingAtMs;
            retract = anim ? DecoArt.easeInCubic(DecoArt.window(ct, 0L, CLOSE_RETRACT_MS)) : 1.0f;
            float shut = DecoArt.easeInOutCubic(DecoArt.window(ct, CLOSE_DOOR_AT, CLOSE_DOOR_MS));
            doorsOpen = Math.min(doorsOpen, 1.0f - shut);
            seam = Math.max(seam, DecoArt.bump(DecoArt.window(ct, CLOSE_DOOR_AT + CLOSE_DOOR_MS - 70L, 200L)));
            closeFade = DecoArt.window(ct, CLOSE_FADE_AT, CLOSE_FADE_MS);
            if (ct >= CLOSE_FADE_AT + CLOSE_FADE_MS && !closeDispatched && this.minecraft != null) {
                this.minecraft.tell(this::finishClose);
            }
        }
        float overlay = 1.0f - closeFade;
        float content = (1.0f - retract) * overlay;

        // ---- 平滑量 ----
        currentAccent = DecoArt.mix(currentAccent, RoleArchiveCatalog.accentColor(selectedEntry), Math.min(1.0f, dt * 9.0f));
        float tnx = Mth.clamp(mouseX / (float) Math.max(1, this.width) * 2.0f - 1.0f, -1.0f, 1.0f);
        float tny = Mth.clamp(mouseY / (float) Math.max(1, this.height) * 2.0f - 1.0f, -1.0f, 1.0f);
        parallaxX = DecoArt.approach(parallaxX, anim ? tnx : 0.0f, dt, 4.0f);
        parallaxY = DecoArt.approach(parallaxY, anim ? tny : 0.0f, dt, 4.0f);
        int targetCount = catalog.filteredEntries().size();
        displayCount = (displayCount < 0.0f || !anim) ? targetCount : DecoArt.approach(displayCount, targetCount, dt, 12.0f);
        filterAnim = anim ? DecoArt.approach(filterAnim, filterOpen ? 1.0f : 0.0f, dt, 16.0f) : (filterOpen ? 1.0f : 0.0f);
        stepScrolls(dt);

        // ---- 1) 原版底层（局内模糊世界 / 标题全景） + 2) 黑漆舞台 ----
        this.renderBackground(g, mouseX, mouseY, delta);
        RoleArchiveBackdrop.render(g, this.width, this.height, timeSec, overlay, parallaxX, parallaxY,
                currentAccent, heroX + heroH * 0.5f, heroY + heroH * 0.5f, lightweight);

        // ---- 3) 内容层 ----
        if (content > 0.01f) {
            boolean live = interactive();
            int hmx = live ? mouseX : -10000;
            int hmy = live ? mouseY : -10000;

            float headerIn = anim ? DecoArt.easeOutCubic(DecoArt.window(t, REVEAL_AT, 420L)) : 1.0f;
            int hdy = Math.round(-(1.0f - headerIn) * 8.0f - retract * 10.0f);
            pushOffset(g, 0, hdy);
            renderHeader(g, hmx, hmy - hdy, timeSec, dt, content * headerIn, headerIn);
            popOffset(g, 0, hdy);

            int cdy = Math.round(-retract * 6.0f);
            pushOffset(g, 0, cdy);
            renderCategories(g, hmx, hmy - cdy, t, dt, content);
            popOffset(g, 0, cdy);

            float panelIn = anim ? DecoArt.easeOutCubic(DecoArt.window(t, REVEAL_AT + 40L, 520L)) : 1.0f;
            float frameTrace = anim ? DecoArt.easeInOutCubic(DecoArt.window(t, REVEAL_AT + 20L, 660L)) : 1.0f;
            int ldx = Math.round(-(1.0f - panelIn) * 22.0f - retract * 26.0f);
            pushOffset(g, ldx, 0);
            renderLeftPanel(g, hmx - ldx, hmy, delta, now, timeSec, dt, content * panelIn, frameTrace);
            popOffset(g, ldx, 0);

            int rdx = Math.round((1.0f - panelIn) * 22.0f + retract * 26.0f);
            pushOffset(g, rdx, 0);
            renderRightPanel(g, hmx - rdx, hmy, now, timeSec, dt, content * panelIn, frameTrace);
            popOffset(g, rdx, 0);

            renderFooter(g, content * headerIn);

            if (live && ldx == 0 && rdx == 0 && activeTabIndex >= 0 && activeTabIndex < detailTabs.size()) {
                detailTabs.get(activeTabIndex).renderOverlay(pageCtx(g, mouseX, mouseY, 1.0f, now, true));
            }
        }

        // ---- 4) 标签筛选面板 ----
        if (filterAnim > 0.01f && overlay > 0.01f) {
            renderFilterModal(g, mouseX, mouseY, delta, dt, overlay);
        }

        // ---- 5) 漆面车厢门 ----
        if (anim && doorsOpen < 0.999f) {
            RoleArchiveBackdrop.doors(g, this.width, this.height, doorsOpen, seam, currentAccent, timeSec, overlay);
        }
    }

    private void stepScrolls(float dt) {
        if (!animated()) {
            listScroll = listTargetScroll;
            detailScroll = detailTargetScroll;
            return;
        }
        listScroll = DecoArt.approach(listScroll, listTargetScroll, dt, 16.0f);
        if (Math.abs(listTargetScroll - listScroll) < 0.25f) listScroll = listTargetScroll;
        detailScroll = DecoArt.approach(detailScroll, detailTargetScroll, dt, 16.0f);
        if (Math.abs(detailTargetScroll - detailScroll) < 0.25f) detailScroll = detailTargetScroll;
    }

    private void pushOffset(GuiGraphics g, int ox, int oy) {
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0f);
        offX += ox;
        offY += oy;
    }

    private void popOffset(GuiGraphics g, int ox, int oy) {
        g.pose().popPose();
        offX -= ox;
        offY -= oy;
    }

    private void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.flush();
        g.enableScissor(x0 + offX, y0 + offY, x1 + offX, y1 + offY);
    }

    private void endScissor(GuiGraphics g) {
        g.flush();
        g.disableScissor();
    }

    private float smooth(float current, float target, float dt, float rate) {
        return animated() ? DecoArt.approach(current, target, dt, rate) : target;
    }

    // ==================== 顶栏：标题徽 + 计数 + 操作铭牌 ====================

    private void renderHeader(GuiGraphics g, int mx, int my, float timeSec, float dt, float alpha, float headerIn) {
        if (alpha <= 0.01f) return;
        float cx = stageX + stageW * 0.5f;
        String titleText = this.title.getString();
        float scale = compact ? 1.0f : TicketArt.crisp(1.25f);
        float tracking = Mth.lerp(DecoArt.easeOutCubic(headerIn), 4.5f, 0.8f);
        float titleW = TransitionFx.trackedWidth(this.font, titleText, tracking) * scale;
        float ty = headerY + (compact ? (headerH - 8) / 2.0f : 2.0f);
        TransitionFx.drawTracked(g, this.font, titleText, cx, ty, scale, tracking, DecoArt.a(DecoArt.IVORY, alpha), 1.0f, 0.0f);
        if (!compact) {
            float ss = TicketArt.crispAscii(0.5f);
            float sw = DecoArt.trackedWidth(this.font, SUBTITLE, ss);
            DecoArt.tracked(g, this.font, SUBTITLE, cx - sw / 2.0f, headerY + 17, ss, DecoArt.a(DecoArt.GOLD, 0.85f * alpha));
        }

        // 左侧滚动计数
        float ns = compact ? 1.0f : TicketArt.crisp(1.25f);
        String num = String.format(Locale.ROOT, "%03d", Mth.clamp(Math.round(displayCount), 0, 999));
        float numW = this.font.width(num) * ns;
        float numY = headerY + (headerH - 8.0f * ns) / 2.0f;
        DecoArt.scaled(g, this.font, Component.literal(num), stageX + 2, numY, ns, DecoArt.a(DecoArt.GOLD_LIGHT, alpha), false);
        float tiny = TicketArt.crispAscii(0.5f);
        String total = "/ " + catalog.totalVisibleInAllCategories();
        float tinyW = Math.max(DecoArt.trackedWidth(this.font, "ENTRIES", tiny), DecoArt.trackedWidth(this.font, total, tiny));
        float tinyX = stageX + 2 + numW + 4;
        DecoArt.tracked(g, this.font, "ENTRIES", tinyX, headerY + headerH * 0.5f - 5.0f, tiny, DecoArt.a(DecoArt.MUTED, alpha));
        DecoArt.tracked(g, this.font, total, tinyX, headerY + headerH * 0.5f + 1.0f, tiny, DecoArt.a(DecoArt.FAINT, alpha * 1.4f));
        float counterRight = tinyX + tinyW;

        // 标题两侧向外生长的装饰金线 + 周期扫光
        boolean hasBack = catalog.hasHistory();
        backAnim = smooth(backAnim, hasBack ? 1.0f : 0.0f, dt, 14.0f);
        float buttonsLeft = backAnim > 0.01f ? backX : perfX;
        float leftInner = cx - titleW / 2.0f - 12.0f;
        float rightInner = cx + titleW / 2.0f + 12.0f;
        float leftOuter = counterRight + 12.0f;
        float rightOuter = buttonsLeft - 10.0f;
        float grow = DecoArt.easeOutCubic(headerIn);
        float lineY = headerY + headerH * 0.5f;
        GuiGeo geo = GuiGeo.begin(g);
        boolean leftOk = leftInner - leftOuter > 16.0f;
        boolean rightOk = rightOuter - rightInner > 16.0f;
        float lo = Mth.lerp(grow, leftInner, leftOuter);
        float ro = Mth.lerp(grow, rightInner, rightOuter);
        if (leftOk) {
            DecoArt.goldFade(geo, lo, leftInner - 6, lineY - 1.5f, 0.9f, alpha, false);
            DecoArt.goldFade(geo, lo + 14, leftInner - 6, lineY + 1.5f, 0.6f, 0.55f * alpha, false);
            geo.diamond(leftInner - 2.0f, lineY, 2.6f, 2.6f, DecoArt.a(DecoArt.GOLD_LIGHT, alpha));
        }
        if (rightOk) {
            DecoArt.goldFade(geo, rightInner + 6, ro, lineY - 1.5f, 0.9f, alpha, true);
            DecoArt.goldFade(geo, rightInner + 6, ro - 14, lineY + 1.5f, 0.6f, 0.55f * alpha, true);
            geo.diamond(rightInner + 2.0f, lineY, 2.6f, 2.6f, DecoArt.a(DecoArt.GOLD_LIGHT, alpha));
        }
        geo.end();
        if (!lightweight && (leftOk || rightOk)) {
            float cyc = (timeSec % 6.0f) / 1.5f;
            if (cyc < 1.0f) {
                float p = DecoArt.easeInOutCubic(cyc);
                int ga = Math.round(110 * alpha * DecoArt.bump(cyc));
                GuiGeo glow = GuiGeo.glow(g);
                if (leftOk) glow.softGlow(Mth.lerp(p, leftInner - 6, lo), lineY - 1.5f, 12.0f, 3.0f, DecoArt.GOLD_PALE, ga);
                if (rightOk) glow.softGlow(Mth.lerp(p, rightInner + 6, ro), lineY - 1.5f, 12.0f, 3.0f, DecoArt.GOLD_PALE, ga);
                glow.end();
            }
        }

        // 操作铭牌
        boolean live = interactive();
        btnHover[BTN_BACK] = smooth(btnHover[BTN_BACK], live && hasBack && inRect(mx, my, backX, btnY, backW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_PERF] = smooth(btnHover[BTN_PERF], live && inRect(mx, my, perfX, btnY, perfW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        btnHover[BTN_CLOSE] = smooth(btnHover[BTN_CLOSE], live && inRect(mx, my, closeX, btnY, closeW, btnH) ? 1.0f : 0.0f, dt, 18.0f);
        if (backAnim > 0.01f) {
            plaque(g, backX, btnY, backW, btnH,
                    Component.translatable("screen.habitrain_core.role_archive.back", catalog.historyDepth()),
                    btnHover[BTN_BACK], DecoArt.JADE, alpha * backAnim, false);
        }
        plaque(g, perfX, btnY, perfW, btnH, Component.translatable(lightweight
                        ? "screen.habitrain_core.role_archive.mode_light"
                        : "screen.habitrain_core.role_archive.mode_full"),
                btnHover[BTN_PERF], DecoArt.GOLD_LIGHT, alpha, false);
        plaque(g, closeX, btnY, closeW, btnH, null, btnHover[BTN_CLOSE], DecoArt.RUBY, alpha, false);
        GuiGeo x = GuiGeo.begin(g);
        float ccx = closeX + closeW * 0.5f;
        float ccy = btnY + btnH * 0.5f;
        int xc = DecoArt.a(DecoArt.mix(DecoArt.IVORY_DIM, DecoArt.RUBY, btnHover[BTN_CLOSE]), alpha);
        float r = 3.0f + btnHover[BTN_CLOSE] * 0.6f;
        x.line(ccx - r, ccy - r, ccx + r, ccy + r, 1.2f, xc);
        x.line(ccx - r, ccy + r, ccx + r, ccy - r, 1.2f, xc);
        x.end();
    }

    /** 切角铭牌按钮：黑漆底 / 金箔描边，悬停时染上强调色；filled 为金箔实心款。 */
    private void plaque(GuiGraphics g, int x, int y, int w, int h, @Nullable Component label,
                        float hover, int accent, float alpha, boolean filled) {
        if (alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);
        float[] box = RailArt.chamfer(x, y, w, h, 3.0f);
        int top = filled ? DecoArt.mix(DecoArt.GOLD_LIGHT, DecoArt.GOLD_PALE, hover * 0.5f)
                : DecoArt.mix(DecoArt.LACQUER_3, accent, 0.26f * hover);
        int bottom = filled ? DecoArt.mix(DecoArt.GOLD, DecoArt.GOLD_LIGHT, hover * 0.4f)
                : DecoArt.mix(DecoArt.LACQUER_1, accent, 0.10f * hover);
        geo.convexV(box, y, y + h, DecoArt.a(top, 0.96f * alpha), DecoArt.a(bottom, 0.96f * alpha));
        geo.outline(box, 0.8f, DecoArt.a(DecoArt.mix(DecoArt.GOLD, filled ? DecoArt.GOLD_PALE : accent, hover * 0.7f),
                (0.6f + 0.4f * hover) * alpha));
        geo.line(x + 3, y + 1.2f, x + w - 3, y + 1.2f, 0.5f, DecoArt.a(DecoArt.GOLD_PALE, (0.12f + 0.25f * hover) * alpha));
        geo.end();
        if (label != null) {
            int col = filled ? DecoArt.LACQUER_0 : DecoArt.mix(DecoArt.IVORY_DIM, DecoArt.IVORY, hover);
            DecoArt.centered(g, this.font, TicketArt.fit(this.font, label, w - 6), x + w * 0.5f, y + (h - 8) / 2.0f,
                    DecoArt.a(col, alpha), false);
        }
    }

    // ==================== 九大分类：拱顶石滑块 ====================

    private void renderCategories(GuiGraphics g, int mx, int my, long t, float dt, float alpha) {
        List<RoleArchiveCatalog.Category> cats = RoleArchiveCatalog.CATEGORIES;
        int n = cats.size();
        int avail = stageW - 12;
        float countScale = TicketArt.crispAscii(0.6f);

        // 逐级降级：符号+名称+计数 → 符号+名称 → 仅名称 → 压缩
        int level;
        int total = 0;
        int[] widths = new int[n];
        for (level = 0; level < 3; level++) {
            total = 0;
            for (int i = 0; i < n; i++) {
                widths[i] = naturalCatWidth(cats.get(i), level, countScale);
                total += widths[i];
            }
            if (total <= avail) break;
        }
        if (level >= 3) {
            level = 2;
            float k = avail / (float) Math.max(1, total);
            total = 0;
            for (int i = 0; i < n; i++) {
                widths[i] = Math.max(18, Math.round(widths[i] * k));
                total += widths[i];
            }
        }
        boolean showGlyph = level <= 1;
        boolean showCount = level == 0;
        int x = stageX + (stageW - total) / 2;
        for (int i = 0; i < n; i++) {
            catRectX[i] = x;
            catRectW[i] = widths[i];
            x += widths[i];
        }

        int active = catalog.categoryIndex();
        if (catUnderX < 0.0f || !animated()) {
            catUnderX = catRectX[active];
            catUnderW = catRectW[active];
        } else {
            catUnderX = DecoArt.approach(catUnderX, catRectX[active], dt, 15.0f);
            catUnderW = DecoArt.approach(catUnderW, catRectW[active], dt, 15.0f);
        }
        boolean live = interactive();
        for (int i = 0; i < n; i++) {
            boolean hov = live && inRect(mx, my, catRectX[i], catY - 2, catRectW[i], catH + 3);
            catHover[i] = smooth(catHover[i], (hov && i != active) ? 1.0f : 0.0f, dt, 18.0f);
        }

        float baseY = catY + catH - 0.5f;
        int actAccent = cats.get(active).accentColor();
        float activeIntro = catIntro(t, active);
        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.goldRule(geo, stageX + 8, stageX + stageW - 8, baseY, 0.8f, 0.45f * alpha);
        geo.diamond(stageX + 4, baseY, 2.2f, 2.2f, DecoArt.a(DecoArt.GOLD, 0.8f * alpha));
        geo.diamond(stageX + stageW - 4, baseY, 2.2f, 2.2f, DecoArt.a(DecoArt.GOLD, 0.8f * alpha));
        for (int i = 0; i < n; i++) {
            if (catHover[i] > 0.01f) {
                keystone(geo, catRectX[i], catRectW[i], cats.get(i).accentColor(), 0.4f * catHover[i] * alpha * catIntro(t, i));
            }
        }
        keystone(geo, catUnderX, catUnderW, actAccent, alpha * activeIntro);
        geo.end();

        GuiGeo glow = GuiGeo.glow(g);
        glow.rect(catUnderX + 2, baseY - 1.0f, catUnderX + catUnderW - 2, baseY + 1.0f, DecoArt.a(actAccent, 0.95f * alpha * activeIntro));
        glow.softGlow(catUnderX + catUnderW * 0.5f, baseY, catUnderW * 0.6f, 6.0f, actAccent, Math.round(80 * alpha * activeIntro));
        glow.end();

        GuiGeo glyphs = GuiGeo.begin(g);
        int[] dys = new int[n];
        for (int i = 0; i < n; i++) {
            float in = catIntro(t, i);
            dys[i] = Math.round((1.0f - Math.min(1.0f, in)) * -8.0f - catHover[i] * 1.0f);
            if (!showGlyph) continue;
            RoleArchiveCatalog.Category cat = cats.get(i);
            boolean act = i == active;
            float gx = catRectX[i] + 10.0f;
            float gy = catY + catH * 0.5f + dys[i];
            int col = act ? cat.accentColor() : DecoArt.mix(DecoArt.mix(cat.accentColor(), DecoArt.MUTED, 0.45f), cat.accentColor(), catHover[i]);
            DecoArt.categoryGlyph(glyphs, cat.id(), gx, gy, compact ? 3.2f : 3.8f, DecoArt.a(col, alpha * DecoArt.clamp01(in)));
        }
        glyphs.end();

        for (int i = 0; i < n; i++) {
            RoleArchiveCatalog.Category cat = cats.get(i);
            float in = DecoArt.clamp01(catIntro(t, i));
            float al = alpha * in;
            boolean act = i == active;
            Component label = Component.translatable(cat.labelKey());
            int count = catalog.countForCategory(cat);
            String countText = String.valueOf(count);
            float countW = showCount ? DecoArt.trackedWidth(this.font, countText, countScale) : 0.0f;
            int innerLeft = catRectX[i] + (showGlyph ? 17 : 6);
            int innerRight = catRectX[i] + catRectW[i] - 6 - (showCount ? Math.round(countW) + 3 : 0);
            Component fitted = TicketArt.fit(this.font, label, Math.max(8, innerRight - innerLeft));
            int labelCol = act ? DecoArt.IVORY : DecoArt.mix(DecoArt.MUTED, DecoArt.IVORY_DIM, 0.35f + 0.65f * catHover[i]);
            int ly = catY + (catH - 8) / 2 + 1 + dys[i];
            DecoArt.text(g, this.font, fitted, innerLeft, ly, DecoArt.a(labelCol, al), false);
            if (showCount) {
                int cc = count == 0 ? DecoArt.FAINT : (act ? DecoArt.GOLD_LIGHT : DecoArt.GOLD);
                DecoArt.tracked(g, this.font, countText, innerLeft + this.font.width(fitted) + 3, ly - 1, countScale,
                        DecoArt.a(cc, al * (count == 0 ? 1.2f : 0.85f)));
            }
        }
    }

    private float catIntro(long t, int i) {
        if (!animated()) return 1.0f;
        return DecoArt.easeOutBack(DecoArt.window(t, REVEAL_AT + 80L + i * 32L, 320L));
    }

    private int naturalCatWidth(RoleArchiveCatalog.Category cat, int level, float countScale) {
        int w = this.font.width(Component.translatable(cat.labelKey())) + 14;
        if (level <= 1) w += 12;
        if (level == 0) {
            w += Math.round(DecoArt.trackedWidth(this.font, String.valueOf(catalog.countForCategory(cat)), countScale)) + 4;
        }
        return w;
    }

    /** 拱顶石（上窄下宽的梯形）选中底座。 */
    private void keystone(GuiGeo geo, float x, float w, int accent, float alpha) {
        if (alpha <= 0.01f || w < 4.0f) return;
        float y0 = catY + 1.0f;
        float y1 = catY + catH;
        int top = DecoArt.a(DecoArt.mix(DecoArt.LACQUER_4, accent, 0.28f), 0.95f * alpha);
        int bottom = DecoArt.a(DecoArt.mix(DecoArt.LACQUER_2, accent, 0.12f), 0.95f * alpha);
        geo.quad(x + 3, y0, top, x, y1, bottom, x + w, y1, bottom, x + w - 3, y0, top);
        geo.line(x + 3, y0, x + w - 3, y0, 0.9f, DecoArt.a(DecoArt.GOLD_LIGHT, 0.85f * alpha));
        geo.line(x, y1, x + 3, y0, 0.8f, DecoArt.a(DecoArt.GOLD, 0.7f * alpha));
        geo.line(x + w - 3, y0, x + w, y1, 0.8f, DecoArt.a(DecoArt.GOLD, 0.7f * alpha));
    }

    // ==================== 左栏：搜索 + 名录 + 模式 ====================

    private void renderLeftPanel(GuiGraphics g, int mx, int my, float delta, long now, float timeSec,
                                 float dt, float alpha, float frameTrace) {
        if (alpha <= 0.01f) return;
        boolean live = interactive();

        GuiGeo frame = GuiGeo.begin(g);
        DecoArt.steppedFill(frame, leftX, panelY, leftW, panelH, 3.0f,
                DecoArt.a(DecoArt.LACQUER_2, 0.92f * alpha), DecoArt.a(DecoArt.LACQUER_1, 0.94f * alpha));
        DecoArt.trace(frame, DecoArt.steppedOutline(leftX, panelY, leftW, panelH, 3.0f), frameTrace, 1.0f,
                DecoArt.a(DecoArt.GOLD, 0.6f * alpha));
        DecoArt.cornerOrnaments(frame, leftX, panelY, leftW, panelH, 6.0f, DecoArt.GOLD, 0.55f * alpha * frameTrace);

        // 搜索：底线式输入槽
        boolean focused = searchBox != null && searchBox.isFocused();
        boolean empty = catalog.filteredEntries().isEmpty() && !catalog.searchQuery().isEmpty();
        searchFocusAnim = smooth(searchFocusAnim, focused ? 1.0f : 0.0f, dt, 14.0f);
        frame.rect(searchX, searchY, searchX + searchW, searchY + searchH, DecoArt.a(DecoArt.LACQUER_0, 0.55f * alpha));
        float uy = searchY + searchH - 0.5f;
        DecoArt.goldRule(frame, searchX, searchX + searchW, uy, 0.7f, 0.35f * alpha);
        if (searchFocusAnim > 0.01f || empty) {
            float half = searchW * 0.5f * (empty ? 1.0f : searchFocusAnim);
            int col = empty ? DecoArt.RUBY : DecoArt.GOLD_LIGHT;
            frame.rect(searchX + searchW * 0.5f - half, uy - 0.7f, searchX + searchW * 0.5f + half, uy + 0.7f, DecoArt.a(col, alpha));
        }
        float gx = searchX + 6.5f;
        float gy = searchY + searchH * 0.5f - 0.5f;
        int gcol = DecoArt.a(focused ? DecoArt.GOLD_LIGHT : DecoArt.GOLD, 0.9f * alpha);
        frame.ring(gx, gy, 2.2f, 3.1f, gcol);
        frame.line(gx + 2.2f, gy + 2.2f, gx + 4.6f, gy + 4.6f, 1.0f, gcol);
        if (!catalog.searchQuery().isEmpty()) {
            boolean hc = live && inRect(mx, my, clearX, clearY, clearSize, clearSize);
            float ccx = clearX + clearSize * 0.5f;
            float ccy = clearY + clearSize * 0.5f;
            int cc = DecoArt.a(hc ? DecoArt.RUBY : DecoArt.MUTED, alpha);
            frame.line(ccx - 2.5f, ccy - 2.5f, ccx + 2.5f, ccy + 2.5f, 1.0f, cc);
            frame.line(ccx - 2.5f, ccy + 2.5f, ccx + 2.5f, ccy - 2.5f, 1.0f, cc);
        }
        frame.end();
        if (searchBox != null && alpha > 0.5f) {
            searchBox.render(g, mx, my, delta);
        }

        renderRoster(g, mx, my, now, timeSec, dt, alpha);
        renderModeBar(g, mx, my, dt, alpha);
    }

    private void renderRoster(GuiGraphics g, int mx, int my, long now, float timeSec, float dt, float alpha) {
        List<Object> entries = catalog.filteredEntries();
        boolean live = interactive();
        int stride = cardH + cardGap;
        int selIdx = selectedEntry != null ? entries.indexOf(selectedEntry) : -1;
        if (selIdx >= 0) {
            float target = selIdx * stride;
            if (snapGlider || gliderY < 0.0f || !animated()) {
                gliderY = target;
                snapGlider = false;
            } else {
                gliderY = DecoArt.approach(gliderY, target, dt, 18.0f);
            }
        }
        int first = Math.max(0, (int) (listScroll / stride) - 1);
        int last = Math.min(entries.size() - 1, (int) ((listScroll + listH) / stride) + 1);
        long sinceChange = now - listChangedAtMs;
        float jewelR = cardH * 0.34f;

        scissor(g, listX - 2, listY, listX + listW + 2, listY + listH);
        try {
            // 第 1 遍：卡片底 + 悬停金线 + 停用斜纹
            GuiGeo bg = GuiGeo.begin(g);
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                boolean selected = i == selIdx;
                boolean hov = live && mx >= listX && mx < listX + listW
                        && my >= Math.max(listY, y) && my < Math.min(listY + listH, y + cardH);
                float hv = cardHover.getOrDefault(entry, 0.0f);
                hv = smooth(hv, hov && !selected ? 1.0f : 0.0f, dt, 18.0f);
                cardHover.put(entry, hv);
                float in = cardIntro(sinceChange, i - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -12.0f + hv * 2.0f;
                bg.rectH(x, y, x + listW, y + cardH,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, DecoArt.LACQUER_4, hv), (0.55f + 0.25f * hv) * al),
                        DecoArt.a(DecoArt.LACQUER_2, (0.35f + 0.2f * hv) * al));
                DecoArt.goldFade(bg, x, x + listW * (0.25f + 0.75f * hv), y + cardH - 0.5f, 0.7f, (0.18f + 0.6f * hv) * al, true);
                if (RoleArchiveCatalog.isDisabled(entry)) {
                    for (float hx = x - cardH; hx < x + listW; hx += 6.0f) {
                        float x0 = Math.max(x, hx);
                        float x1 = Math.min(x + listW, hx + cardH);
                        if (x1 - x0 < 1.0f) continue;
                        bg.line(x0, y + cardH - (x0 - hx), x1, y + cardH - (x1 - hx), 0.6f, DecoArt.a(DecoArt.RUBY, 0.16f * al));
                    }
                }
            }
            bg.end();

            // 第 2 遍：选中滑轨（弹性跟随）
            if (selIdx >= 0) {
                float gy = listY + gliderY - listScroll;
                float pulse = lightweight ? 1.0f : 0.88f + 0.12f * Mth.sin(timeSec * 3.0f);
                float in = cardIntro(sinceChange, selIdx - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -12.0f;
                float x1 = x + listW;
                int acc = currentAccent;
                GuiGeo gl = GuiGeo.begin(g);
                gl.rectH(x, gy, x1, gy + cardH, DecoArt.a(acc, 0.34f * pulse * al), DecoArt.a(acc, 0.04f * al));
                gl.rect(x, gy + 2, x + 2, gy + cardH - 2, DecoArt.a(acc, al));
                int gold = DecoArt.a(DecoArt.GOLD_LIGHT, 0.95f * al);
                gl.line(x, gy + 0.5f, x + 7, gy + 0.5f, 1.0f, gold);
                gl.line(x, gy + cardH - 0.5f, x + 7, gy + cardH - 0.5f, 1.0f, gold);
                gl.line(x1 - 0.5f, gy, x1 - 0.5f, gy + cardH, 1.0f, gold);
                gl.line(x1 - 7, gy + 0.5f, x1, gy + 0.5f, 1.0f, gold);
                gl.line(x1 - 7, gy + cardH - 0.5f, x1, gy + cardH - 0.5f, 1.0f, gold);
                float ax = x1 - 6.0f;
                float ay = gy + cardH * 0.5f;
                gl.tri(ax - 2.5f, ay - 3.0f, gold, ax + 1.0f, ay, gold, ax - 2.5f, ay + 3.0f, gold);
                gl.end();
            }

            // 第 3 遍：宝石徽
            GuiGeo jw = GuiGeo.begin(g);
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                float in = cardIntro(sinceChange, i - first);
                float x = listX + (1.0f - in) * -12.0f + hv * 2.0f;
                boolean sel = i == selIdx;
                DecoArt.jewel(jw, x + 5 + jewelR, y + cardH * 0.5f, jewelR,
                        RoleArchiveCatalog.accentColor(entry), sel ? 1.0f : hv, alpha * in);
            }
            jw.end();

            // 第 4 遍：字形 / 物品 / 文字
            float idxScale = TicketArt.crispAscii(0.5f);
            boolean showIndex = listW >= 124;
            for (int i = first; i <= last; i++) {
                Object entry = entries.get(i);
                float y = listY + i * stride - listScroll;
                float hv = cardHover.getOrDefault(entry, 0.0f);
                float in = cardIntro(sinceChange, i - first);
                float al = alpha * in;
                float x = listX + (1.0f - in) * -12.0f + hv * 2.0f;
                boolean sel = i == selIdx;
                int accent = RoleArchiveCatalog.accentColor(entry);
                float jcx = x + 5 + jewelR;
                float jcy = y + cardH * 0.5f;
                Component name = RoleUtils.getRoleOrModifierOrItemName(entry);
                if (entry instanceof Item || entry instanceof AreasSettings) {
                    if (in > 0.6f) {
                        ItemStack stack = entry instanceof Item item ? item.getDefaultInstance() : Items.FILLED_MAP.getDefaultInstance();
                        g.renderItem(stack, Math.round(jcx) - 8, Math.round(jcy) - 8);
                    }
                } else {
                    String mono = DecoArt.monogram(name.getString());
                    DecoArt.text(g, this.font, mono, jcx - this.font.width(mono) / 2.0f, jcy - 4.0f,
                            DecoArt.a(DecoArt.mix(accent, DecoArt.IVORY, sel ? 0.6f : 0.4f), al), false);
                }
                boolean disabled = RoleArchiveCatalog.isDisabled(entry);
                int textX = Math.round(x + 10 + jewelR * 2);
                int rightPad = sel ? 12 : 4;
                Component disTag = Component.translatable("screen.roleintroduce.disabled");
                int disW = disabled ? this.font.width(disTag) + 6 : 0;
                String idxText = String.format(Locale.ROOT, "%02d", i + 1);
                float idxW = showIndex && !disabled ? DecoArt.trackedWidth(this.font, idxText, idxScale) + 4 : 0.0f;
                int maxW = Math.max(16, Math.round(x + listW) - textX - rightPad - disW - Math.round(idxW));
                int nameCol = sel ? DecoArt.IVORY : DecoArt.mix(DecoArt.IVORY_DIM, DecoArt.IVORY, hv);
                DecoArt.text(g, this.font, TicketArt.fit(this.font, name, maxW), textX, y + cardH * 0.5f - 9, DecoArt.a(nameCol, al), false);
                Component sub = RoleArchiveCatalog.factionLabel(entry);
                String subText = sub.getString().isEmpty() ? RoleUtils.getRoleOrModifierOrItemTypeName(entry).getString() : sub.getString();
                DecoArt.text(g, this.font, TicketArt.fit(this.font, Component.literal(subText), maxW), textX, y + cardH * 0.5f + 1,
                        DecoArt.a(DecoArt.mix(DecoArt.MUTED, accent, sel ? 0.45f : 0.2f), al), false);
                if (disabled) {
                    int tx = Math.round(x + listW) - rightPad - disW;
                    int ty = Math.round(y + cardH * 0.5f - 5);
                    g.fill(tx, ty, tx + disW, ty + 10, DecoArt.a(DecoArt.RUBY_DEEP, 0.95f * al));
                    DecoArt.text(g, this.font, disTag, tx + 3, ty + 1, DecoArt.a(0xFFFFC8CE, al), false);
                } else if (showIndex) {
                    DecoArt.tracked(g, this.font, idxText, x + listW - rightPad - idxW + 2, y + cardH * 0.5f - 2, idxScale,
                            DecoArt.a(sel ? DecoArt.GOLD_LIGHT : DecoArt.FAINT, al * (sel ? 1.0f : 1.3f)));
                }
            }

            // 滚动边缘渐隐
            GuiGeo fade = GuiGeo.begin(g);
            if (listScroll > 1.0f) {
                fade.rectV(listX - 2, listY, listX + listW + 2, listY + 10,
                        DecoArt.a(DecoArt.LACQUER_2, 0.9f * alpha), DecoArt.a(DecoArt.LACQUER_2, 0.0f));
            }
            if (listScroll < maxListScroll - 1.0f) {
                fade.rectV(listX - 2, listY + listH - 10, listX + listW + 2, listY + listH,
                        DecoArt.a(DecoArt.LACQUER_1, 0.0f), DecoArt.a(DecoArt.LACQUER_1, 0.9f * alpha));
            }
            fade.end();
        } finally {
            endScissor(g);
        }

        if (entries.isEmpty()) {
            int cx = listX + listW / 2;
            int cy = listY + listH / 2 - 20;
            GuiGeo e = GuiGeo.begin(g);
            e.ring(cx, cy, 6.0f, 7.0f, DecoArt.a(DecoArt.RUBY, 0.8f * alpha));
            e.line(cx - 5, cy + 5, cx + 5, cy - 5, 1.0f, DecoArt.a(DecoArt.RUBY, 0.8f * alpha));
            e.end();
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty"), cx, cy + 13,
                    DecoArt.a(0xFFFF8A94, alpha), false);
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty.2"), cx, cy + 25,
                    DecoArt.a(DecoArt.MUTED, alpha), false);
            DecoArt.centered(g, this.font, Component.translatable("screen.noellesroles.search.empty.3"), cx, cy + 36,
                    DecoArt.a(DecoArt.MUTED, alpha), false);
        }

        int totalH = Math.max(1, entries.size() * stride);
        renderScrollbar(g, listSbX, listY, listH, listScroll, maxListScroll, totalH, mx, my, draggingListSb, alpha);
    }

    private float cardIntro(long sinceChange, int visibleIndex) {
        if (!animated()) return 1.0f;
        int k = Mth.clamp(visibleIndex, 0, 14);
        return DecoArt.easeOutCubic(DecoArt.window(sinceChange, k * 26L, 280L));
    }

    private void renderModeBar(GuiGraphics g, int mx, int my, float dt, float alpha) {
        List<RoleArchiveCatalog.FilterMode> visible = new ArrayList<>();
        for (RoleArchiveCatalog.FilterMode m : RoleArchiveCatalog.FilterMode.values()) {
            if (m == RoleArchiveCatalog.FilterMode.CURRENT && !RoleArchiveCatalog.canUseCurrentMode(this.minecraft)) continue;
            if (compact && m == RoleArchiveCatalog.FilterMode.MURDER) continue;
            visible.add(m);
        }
        java.util.Arrays.fill(modeRectW, 0);
        if (visible.isEmpty()) return;
        int segW = modeW / visible.size();
        int x = modeX;
        int activeX = -1;
        int activeW = 0;
        int activeColor = DecoArt.GOLD;
        for (RoleArchiveCatalog.FilterMode m : visible) {
            int ord = m.ordinal();
            int w = (m == visible.get(visible.size() - 1)) ? modeX + modeW - x : segW;
            modeRectX[ord] = x;
            modeRectW[ord] = w;
            if (catalog.mode() == m) {
                activeX = x;
                activeW = w;
                activeColor = m.color;
            }
            x += w;
        }
        if (activeX >= 0) {
            if (modePillX < 0.0f || !animated()) {
                modePillX = activeX;
                modePillW = activeW;
            } else {
                modePillX = DecoArt.approach(modePillX, activeX, dt, 16.0f);
                modePillW = DecoArt.approach(modePillW, activeW, dt, 16.0f);
            }
        }

        GuiGeo geo = GuiGeo.begin(g);
        float[] box = RailArt.chamfer(modeX, modeY, modeW, modeH, 3.0f);
        geo.convexV(box, modeY, modeY + modeH, DecoArt.a(DecoArt.LACQUER_0, 0.8f * alpha), DecoArt.a(DecoArt.LACQUER_1, 0.8f * alpha));
        geo.outline(box, 0.7f, DecoArt.a(DecoArt.GOLD, 0.4f * alpha));
        if (activeX >= 0) {
            float[] pill = RailArt.chamfer(modePillX + 1.5f, modeY + 1.5f, modePillW - 3.0f, modeH - 3.0f, 2.5f);
            geo.convexV(pill, modeY, modeY + modeH,
                    DecoArt.a(DecoArt.mix(DecoArt.LACQUER_4, activeColor, 0.42f), alpha),
                    DecoArt.a(DecoArt.mix(DecoArt.LACQUER_1, activeColor, 0.18f), alpha));
            geo.outline(pill, 0.8f, DecoArt.a(activeColor, 0.85f * alpha));
            geo.line(modePillX + 4, modeY + 2.5f, modePillX + modePillW - 4, modeY + 2.5f, 0.5f,
                    DecoArt.a(DecoArt.GOLD_PALE, 0.3f * alpha));
        }
        geo.end();
        boolean live = interactive();
        for (RoleArchiveCatalog.FilterMode m : visible) {
            int ord = m.ordinal();
            boolean act = catalog.mode() == m;
            boolean hov = live && inRect(mx, my, modeRectX[ord], modeY, modeRectW[ord], modeH);
            modeHover[ord] = smooth(modeHover[ord], hov && !act ? 1.0f : 0.0f, dt, 18.0f);
            Component label = Component.translatable(m.labelKey);
            if (m == RoleArchiveCatalog.FilterMode.FILTER && !catalog.filterFlags().isEmpty()) {
                label = Component.literal(label.getString() + "\u00B7" + catalog.filterFlags().size());
            }
            int col = act ? DecoArt.IVORY : DecoArt.mix(DecoArt.MUTED, DecoArt.IVORY_DIM, modeHover[ord]);
            DecoArt.centered(g, this.font, TicketArt.fit(this.font, label, modeRectW[ord] - 4),
                    modeRectX[ord] + modeRectW[ord] * 0.5f, modeY + (modeH - 8) / 2.0f, DecoArt.a(col, alpha), false);
        }
    }

    // ==================== 右栏：档案头 + 页签 + 展柜 ====================

    private void renderRightPanel(GuiGraphics g, int mx, int my, long now, float timeSec, float dt,
                                  float alpha, float frameTrace) {
        if (alpha <= 0.01f) return;
        GuiGeo frame = GuiGeo.begin(g);
        DecoArt.steppedFill(frame, rightX, panelY, rightW, panelH, 3.0f,
                DecoArt.a(DecoArt.LACQUER_2, 0.92f * alpha), DecoArt.a(DecoArt.LACQUER_1, 0.94f * alpha));
        DecoArt.trace(frame, DecoArt.steppedOutline(rightX, panelY, rightW, panelH, 3.0f), frameTrace, 1.0f,
                DecoArt.a(DecoArt.GOLD, 0.6f * alpha));
        DecoArt.cornerOrnaments(frame, rightX, panelY, rightW, panelH, 6.0f, DecoArt.GOLD, 0.55f * alpha * frameTrace);
        frame.end();

        renderHero(g, now, timeSec, alpha);
        if (selectedEntry == null) return;
        renderTabStrip(g, mx, my, now, dt, alpha);
        renderWell(g, mx, my, now, alpha, frameTrace);
    }

    private void renderHero(GuiGraphics g, long now, float timeSec, float alpha) {
        boolean anim = animated();
        float sw = (!anim || now >= selectedAtMs) ? (anim ? DecoArt.window(now - selectedAtMs, 0L, HERO_SWITCH_MS) : 1.0f) : 0.0f;
        boolean pending = anim && now < selectedAtMs;
        int accent = currentAccent;
        boolean disabled = RoleArchiveCatalog.isDisabled(selectedEntry);
        float medR = heroH * 0.38f;
        float mcx = heroX + 10 + medR;
        float mcy = heroY + heroH * 0.5f;
        float pop = pending ? 0.0f : (anim ? DecoArt.easeOutBack(DecoArt.window(now - selectedAtMs, 0L, 420L)) : 1.0f);
        float popScale = 0.7f + 0.3f * pop;

        GuiGeo bg = GuiGeo.begin(g);
        DecoArt.steppedFill(bg, heroX, heroY, heroW, heroH, 2.0f,
                DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, accent, 0.16f), 0.95f * alpha),
                DecoArt.a(DecoArt.LACQUER_2, 0.95f * alpha));
        bg.outline(DecoArt.steppedOutline(heroX, heroY, heroW, heroH, 2.0f), 0.8f, DecoArt.a(DecoArt.GOLD, 0.45f * alpha));
        bg.end();

        // 放射纹 + 阵营柔光 + 切换扫光（限定在档案头内）
        scissor(g, heroX + 1, heroY + 1, heroX + heroW - 1, heroY + heroH - 1);
        try {
            GuiGeo glow = GuiGeo.glow(g);
            float spin = anim ? (1.0f - DecoArt.easeOutCubic(sw)) * 1.4f : 0.0f;
            float rot = (lightweight ? 0.0f : timeSec * 0.12f) + spin;
            DecoArt.sunburst(glow, mcx, mcy, medR * 1.2f, heroW * 0.9f, 28, rot, accent, 0.17f * alpha, 0.07f * alpha);
            glow.softGlow(mcx, mcy, medR * 3.2f, medR * 2.6f, accent, Math.round(70 * alpha));
            if (anim && sw > 0.0f && sw < 1.0f && !lightweight) {
                float p = DecoArt.easeInOutCubic(sw);
                float bx = heroX - 40 + (heroW + 80) * p;
                int c = DecoArt.a(DecoArt.GOLD_PALE, 0.22f * DecoArt.bump(sw) * alpha);
                int z = DecoArt.a(DecoArt.GOLD_PALE, 0.0f);
                glow.quad(bx - 18, heroY + heroH, z, bx - 6, heroY, z, bx + 6, heroY, c, bx - 6, heroY + heroH, c);
                glow.quad(bx - 6, heroY + heroH, c, bx + 6, heroY, c, bx + 18, heroY, z, bx + 6, heroY + heroH, z);
            }
            glow.end();
        } finally {
            endScissor(g);
        }

        if (selectedEntry == null) {
            DecoArt.centered(g, this.font, Component.translatable("screen.roleintroduce.select_hint"),
                    heroX + heroW * 0.5f, heroY + heroH * 0.5f - 4, DecoArt.a(DecoArt.MUTED, alpha), false);
            return;
        }

        // 徽章：旋转刻度 + 金环 + 宝石底 + 首字 / 物品
        GuiGeo med = GuiGeo.begin(g);
        float r = medR * popScale;
        float bezelRot = lightweight ? 0.0f : timeSec * 0.35f + (1.0f - DecoArt.easeOutCubic(sw)) * 2.0f;
        int ringCol = disabled ? DecoArt.RUBY : DecoArt.GOLD_LIGHT;
        for (int i = 0; i < 12; i++) {
            float ang = bezelRot + i * Mth.TWO_PI / 12.0f;
            float br = r + 4.5f;
            float s = i % 3 == 0 ? 1.5f : 0.9f;
            med.diamond(mcx + Mth.cos(ang) * br, mcy + Mth.sin(ang) * br, s, s, DecoArt.a(DecoArt.GOLD, 0.85f * alpha * pop));
        }
        med.disc(mcx, mcy, r, r, DecoArt.a(DecoArt.mix(accent, DecoArt.LACQUER_1, 0.55f), alpha),
                DecoArt.a(DecoArt.LACQUER_0, alpha));
        med.ring(mcx, mcy, r, r + 1.3f, DecoArt.a(ringCol, alpha));
        med.ring(mcx, mcy, r * 0.80f, r * 0.84f, DecoArt.a(accent, 0.8f * alpha));
        med.end();
        float textScaleBase = Math.max(1.0f, (float) Math.floor(medR * 1.15f / 8.0f));
        if (selectedEntry instanceof Item || selectedEntry instanceof AreasSettings) {
            if (pop > 0.5f) {
                float is = Math.max(1.0f, (float) Math.floor(medR * 1.5f / 16.0f)) * popScale;
                ItemStack stack = selectedEntry instanceof Item item ? item.getDefaultInstance() : Items.FILLED_MAP.getDefaultInstance();
                g.pose().pushPose();
                g.pose().translate(mcx - 8.0f * is, mcy - 8.0f * is, 0.0f);
                g.pose().scale(is, is, 1.0f);
                g.renderItem(stack, 0, 0);
                g.pose().popPose();
            }
        } else {
            String mono = DecoArt.monogram(RoleUtils.getRoleOrModifierOrItemName(selectedEntry).getString());
            float ms = textScaleBase * popScale;
            float mw = this.font.width(mono) * ms;
            DecoArt.scaled(g, this.font, Component.literal(mono), mcx - mw / 2.0f, mcy - 3.5f * ms, ms,
                    DecoArt.a(DecoArt.mix(accent, DecoArt.IVORY, 0.55f), alpha * Math.min(1.0f, pop)), true);
        }

        // 右侧规格条
        List<Component> specs = new ArrayList<>();
        List<Integer> specColors = new ArrayList<>();
        specs.add(Component.translatable(disabled ? "screen.habitrain_core.role_archive.stub_disabled"
                : "screen.habitrain_core.role_archive.stub_enabled"));
        specColors.add(disabled ? DecoArt.RUBY : DecoArt.JADE);
        if (selectedEntry instanceof SRERole role) {
            boolean rnd = role.canBeRandomedDefination();
            specs.add(Component.translatable(rnd ? "screen.habitrain_core.role_archive.stub_random_yes"
                    : "screen.habitrain_core.role_archive.stub_random_no"));
            specColors.add(rnd ? DecoArt.JADE : DecoArt.RUBY);
            int shop = LimitedInventoryScreen.getRoleShopEntries(role).size();
            if (shop > 0) {
                specs.add(Component.translatable("screen.habitrain_core.role_archive.stub_shop", shop));
                specColors.add(DecoArt.GOLD);
            }
        } else {
            specs.add(Component.translatable("screen.habitrain_core.role_archive.stub_tabs", detailTabs.size()));
            specColors.add(DecoArt.GOLD);
        }
        int specW = 0;
        for (Component c : specs) specW = Math.max(specW, this.font.width(c));
        specW += 12;
        float tx = mcx + medR + 14;
        int specLines = compact ? 0 : Math.min(specs.size(), (heroH - 8) / 11);
        boolean showSpecs = !compact && specLines > 0 && heroX + heroW - 8 - specW - tx > 110;
        float textRight = showSpecs ? heroX + heroW - 12 - specW : heroX + heroW - 8;
        float avail = Math.max(30.0f, textRight - tx);

        // 文字块：英文代号 / 名称（擦除入场）/ 阵营 + ID
        float wipe = pending ? 0.0f : (anim ? DecoArt.easeOutCubic(DecoArt.window(now - selectedAtMs, 60L, 360L)) : 1.0f);
        float slide = (1.0f - wipe) * 8.0f;
        String code = RoleArchiveCatalog.factionEnglishCode(selectedEntry);
        if (disabled) code = "VOID \u00B7 " + code;
        float codeScale = TicketArt.crispAscii(0.6f);
        float codeY = heroY + (compact ? 4 : 7);
        Component name = RoleUtils.getRoleOrModifierOrItemName(selectedEntry);
        float nameScale = 1.0f;
        if (!compact) {
            float big = TicketArt.crisp(2.0f);
            float mid = TicketArt.crisp(1.5f);
            if (this.font.width(name) * big <= avail) nameScale = big;
            else if (this.font.width(name) * mid <= avail) nameScale = mid;
        }
        float nameY = compact ? heroY + 14 : heroY + 16 + (2.0f - Math.min(2.0f, nameScale)) * 4.0f;
        float metaY = heroY + heroH - (compact ? 11 : 13);

        scissor(g, Math.round(tx) - 2, heroY + 1, Math.round(tx + avail * wipe) + 2, heroY + heroH - 1);
        try {
            DecoArt.tracked(g, this.font, code, tx + slide, codeY, codeScale, DecoArt.a(disabled ? DecoArt.RUBY : accent, alpha));
            if (!compact) {
                float cw = DecoArt.trackedWidth(this.font, code, codeScale);
                Component type = RoleUtils.getRoleOrModifierOrItemTypeName(selectedEntry);
                DecoArt.text(g, this.font, TicketArt.fit(this.font, Component.literal(type.getString()), avail - cw - 10),
                        tx + slide + cw + 8, codeY - 2, DecoArt.a(DecoArt.MUTED, alpha), false);
            }
            Component fittedName = nameScale > 1.0f ? name : TicketArt.fit(this.font, name, avail);
            DecoArt.scaled(g, this.font, fittedName, tx + slide * 0.5f, nameY, nameScale, DecoArt.a(DecoArt.IVORY, alpha), true);

            GuiGeo meta = GuiGeo.begin(g);
            String catId = RoleArchiveCatalog.categoryIdOf(selectedEntry);
            DecoArt.categoryGlyph(meta, catId, tx + 4 + slide, metaY + 4, 3.6f, DecoArt.a(accent, alpha));
            meta.end();
            Component faction = RoleArchiveCatalog.factionLabel(selectedEntry);
            String factionText = faction.getString();
            float fx = tx + 12 + slide;
            if (!factionText.isEmpty()) {
                DecoArt.text(g, this.font, factionText, fx, metaY, DecoArt.a(DecoArt.mix(accent, DecoArt.IVORY, 0.3f), alpha), false);
                fx += this.font.width(factionText) + 5;
                GuiGeo dot = GuiGeo.begin(g);
                dot.diamond(fx, metaY + 4, 1.4f, 1.4f, DecoArt.a(DecoArt.GOLD, alpha));
                dot.end();
                fx += 5;
            }
            String id = RoleArchiveCatalog.safeIdentifierString(selectedEntry);
            DecoArt.text(g, this.font, TicketArt.fit(this.font, Component.literal(id), Math.max(10, tx + avail - fx)), fx, metaY,
                    DecoArt.a(DecoArt.MUTED, alpha), false);
        } finally {
            endScissor(g);
        }

        if (showSpecs) {
            float sx = heroX + heroW - 8 - specW;
            float totalSpecH = specLines * 11.0f;
            float sy = heroY + (heroH - totalSpecH) / 2.0f;
            GuiGeo sg = GuiGeo.begin(g);
            DecoArt.goldVFade(sg, sx - 5, heroY + 6, heroY + heroH - 6, 0.8f, DecoArt.GOLD, 0.6f * alpha);
            for (int i = 0; i < specLines; i++) {
                float in = anim ? DecoArt.easeOutCubic(DecoArt.window(now - selectedAtMs, 120L + i * 60L, 260L)) : 1.0f;
                sg.diamond(sx + 3, sy + i * 11 + 4, 2.2f, 2.2f, DecoArt.a(specColors.get(i), alpha * in));
            }
            sg.end();
            for (int i = 0; i < specLines; i++) {
                float in = anim ? DecoArt.easeOutCubic(DecoArt.window(now - selectedAtMs, 120L + i * 60L, 260L)) : 1.0f;
                DecoArt.text(g, this.font, specs.get(i), sx + 9 + (1.0f - in) * 6.0f, sy + i * 11,
                        DecoArt.a(DecoArt.IVORY_DIM, alpha * in), false);
            }
        }
    }

    private void renderTabStrip(GuiGraphics g, int mx, int my, long now, float dt, float alpha) {
        int count = Math.min(detailTabs.size(), tabRectX.length);
        java.util.Arrays.fill(tabRectW, 0);
        if (count == 0) return;
        int natural = 0;
        int[] widths = new int[count];
        for (int i = 0; i < count; i++) {
            widths[i] = this.font.width(detailTabs.get(i).title()) + 18;
            natural += widths[i];
        }
        if (natural > tabW) {
            int each = tabW / count;
            for (int i = 0; i < count; i++) widths[i] = each;
        }
        int x = tabX;
        for (int i = 0; i < count; i++) {
            tabRectX[i] = x;
            tabRectW[i] = widths[i];
            x += widths[i];
        }
        int act = Mth.clamp(activeTabIndex, 0, count - 1);
        if (tabUnderX < 0.0f || !animated()) {
            tabUnderX = tabRectX[act];
            tabUnderW = tabRectW[act];
        } else {
            tabUnderX = DecoArt.approach(tabUnderX, tabRectX[act], dt, 17.0f);
            tabUnderW = DecoArt.approach(tabUnderW, tabRectW[act], dt, 17.0f);
        }
        long sinceSel = now - selectedAtMs;
        boolean live = interactive();
        int accent = detailTabs.get(act).accentColor();
        float baseY = tabY + tabH - 0.5f;

        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.goldFade(geo, tabX, tabX + tabW, baseY, 0.8f, 0.45f * alpha, true);
        geo.rectV(tabUnderX, tabY, tabUnderX + tabUnderW, tabY + tabH,
                DecoArt.a(accent, 0.0f), DecoArt.a(accent, 0.16f * alpha));
        for (int i = 1; i < count; i++) {
            geo.diamond(tabRectX[i], tabY + tabH * 0.5f, 1.3f, 1.3f, DecoArt.a(DecoArt.FAINT, alpha * 1.3f));
        }
        geo.end();
        GuiGeo glow = GuiGeo.glow(g);
        glow.rect(tabUnderX + 3, baseY - 1.0f, tabUnderX + tabUnderW - 3, baseY + 1.0f, DecoArt.a(accent, alpha));
        glow.diamond(tabUnderX + tabUnderW * 0.5f, baseY, 2.4f, 2.4f, DecoArt.a(DecoArt.GOLD_PALE, alpha));
        glow.softGlow(tabUnderX + tabUnderW * 0.5f, baseY, tabUnderW * 0.55f, 5.0f, accent, Math.round(60 * alpha));
        glow.end();

        for (int i = 0; i < count; i++) {
            boolean active = i == act;
            boolean hov = live && inRect(mx, my, tabRectX[i], tabY, tabRectW[i], tabH);
            tabHover[i] = smooth(tabHover[i], hov && !active ? 1.0f : 0.0f, dt, 18.0f);
            float in = animated() ? DecoArt.easeOutCubic(DecoArt.window(sinceSel, 80L + i * 40L, 260L)) : 1.0f;
            int col = active ? DecoArt.IVORY : DecoArt.mix(DecoArt.MUTED, DecoArt.IVORY_DIM, tabHover[i]);
            Component label = TicketArt.fit(this.font, detailTabs.get(i).title(), tabRectW[i] - 6);
            DecoArt.centered(g, this.font, label, tabRectX[i] + tabRectW[i] * 0.5f,
                    tabY + (tabH - 8) / 2.0f + (1.0f - in) * 4.0f - tabHover[i], DecoArt.a(col, alpha * in), false);
        }
    }

    private void renderWell(GuiGraphics g, int mx, int my, long now, float alpha, float frameTrace) {
        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.steppedFill(geo, wellX, wellY, wellW, wellH, 2.5f,
                DecoArt.a(DecoArt.LACQUER_1, 0.94f * alpha), DecoArt.a(DecoArt.LACQUER_0, 0.96f * alpha));
        geo.outline(DecoArt.steppedOutline(wellX, wellY, wellW, wellH, 2.5f), 0.7f, DecoArt.a(DecoArt.GOLD, 0.3f * alpha));
        DecoArt.cornerOrnaments(geo, wellX, wellY, wellW, wellH, 4.0f, DecoArt.GOLD, 0.45f * alpha * frameTrace);
        geo.end();
        if (activeTabIndex < 0 || activeTabIndex >= detailTabs.size()) return;
        RoleArchiveTabs.Tab tab = detailTabs.get(activeTabIndex);
        recomputeDetailScrollBounds();

        scissor(g, contentX - 1, contentY, contentX + contentW + 2, contentY + contentH);
        try {
            tab.render(pageCtx(g, mx, my, alpha, now, interactive()));
            GuiGeo fade = GuiGeo.begin(g);
            if (detailScroll > 1.0f) {
                fade.rectV(contentX - 1, contentY, contentX + contentW + 2, contentY + 10,
                        DecoArt.a(DecoArt.LACQUER_1, 0.95f * alpha), DecoArt.a(DecoArt.LACQUER_1, 0.0f));
            }
            if (detailScroll < maxDetailScroll - 1.0f) {
                fade.rectV(contentX - 1, contentY + contentH - 12, contentX + contentW + 2, contentY + contentH,
                        DecoArt.a(DecoArt.LACQUER_0, 0.0f), DecoArt.a(DecoArt.LACQUER_0, 0.95f * alpha));
            }
            fade.end();
        } finally {
            endScissor(g);
        }
        renderScrollbar(g, detailSbX, contentY, contentH, detailScroll, maxDetailScroll,
                Math.max(1, tab.contentHeight()), mx, my, draggingDetailSb, alpha);
    }

    private RoleArchiveTabs.Ctx pageCtx(GuiGraphics g, int mx, int my, float alpha, long now, boolean live) {
        float revealMs = animated() ? (now - tabSwitchedAtMs) : 100000.0f;
        RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(contentX, contentY, contentW, contentH, detailScroll);
        return new RoleArchiveTabs.Ctx(g, this.font, this.minecraft, vp, mx, my, alpha, revealMs, !animated(), live);
    }

    /** 细金轨 + 菱尖滑块的滚动条。 */
    private void renderScrollbar(GuiGraphics g, int x, int y, int h, float scroll, float maxScroll,
                                 int totalH, int mx, int my, boolean dragging, float alpha) {
        if (maxScroll <= 0.5f || alpha <= 0.01f) return;
        GuiGeo geo = GuiGeo.begin(g);
        float cx = x + SCROLL_W * 0.5f;
        geo.line(cx, y, cx, y + h, 1.0f, DecoArt.a(DecoArt.GOLD, 0.18f * alpha));
        float ratio = Math.min(1.0f, h / (float) Math.max(1, totalH));
        float thumbH = Math.max(SCROLL_MIN_THUMB, h * ratio);
        float thumbY = y + (h - thumbH) * Mth.clamp(scroll / maxScroll, 0.0f, 1.0f);
        boolean hl = dragging || (interactive() && mx >= x - 2 && mx <= x + SCROLL_W + 2 && my >= thumbY && my <= thumbY + thumbH);
        int top = DecoArt.a(hl ? DecoArt.GOLD_PALE : DecoArt.GOLD_LIGHT, 0.95f * alpha);
        int bottom = DecoArt.a(hl ? DecoArt.GOLD_LIGHT : DecoArt.GOLD, 0.95f * alpha);
        float hw = SCROLL_W * 0.5f;
        geo.rectV(cx - hw * 0.7f, thumbY + hw, cx + hw * 0.7f, thumbY + thumbH - hw, top, bottom);
        geo.diamond(cx, thumbY + hw, hw, hw, top);
        geo.diamond(cx, thumbY + thumbH - hw, hw, hw, bottom);
        geo.end();
    }

    private void renderFooter(GuiGraphics g, float alpha) {
        if (alpha <= 0.01f) return;
        Component hint = Component.translatable("screen.habitrain_core.role_archive.footer_hint");
        Component fitted = TicketArt.fit(this.font, hint, stageW - 40);
        int w = this.font.width(fitted);
        float cx = this.width * 0.5f;
        float y = this.height - footerH + (footerH - 8) / 2.0f;
        GuiGeo geo = GuiGeo.begin(g);
        geo.diamond(cx - w / 2.0f - 8, y + 4, 1.8f, 1.8f, DecoArt.a(DecoArt.GOLD, 0.7f * alpha));
        geo.diamond(cx + w / 2.0f + 8, y + 4, 1.8f, 1.8f, DecoArt.a(DecoArt.GOLD, 0.7f * alpha));
        geo.end();
        DecoArt.centered(g, this.font, fitted, cx, y, DecoArt.a(DecoArt.MUTED, 0.85f * alpha), false);
    }

    // ==================== 标签筛选面板 ====================

    private void openFilterModal() {
        allFlagOptions.clear();
        allFlagOptions.put("inner.enable", Component.translatable("screen.roleintroduce.flag.inner.enable"));
        allFlagOptions.put("inner.disable", Component.translatable("screen.roleintroduce.flag.inner.disable"));
        for (String flag : FlagUtils.getAllFlagsSorted()) {
            allFlagOptions.put(flag, FlagUtils.getFlagName(flag));
        }
        draftFlags.clear();
        draftFlags.addAll(catalog.filterFlags());
        filterOpen = true;
        filterScroll = 0.0f;
        java.util.Arrays.fill(fBtnHover, 0.0f);
        if (searchBox != null) searchBox.setFocused(false);
        if (filterSearchBox != null) {
            filterSearchBox.setValue("");
            filterSearchBox.visible = true;
            filterSearchBox.active = true;
            filterSearchBox.setFocused(true);
            setFocused(filterSearchBox);
        }
        refreshVisibleFlagKeys();
        ArchiveSounds.toggle();
    }

    private void closeFilterModal() {
        filterOpen = false;
        if (filterSearchBox != null) {
            filterSearchBox.visible = false;
            filterSearchBox.active = false;
            filterSearchBox.setFocused(false);
        }
        ArchiveSounds.category();
    }

    private void applyFilterDraft() {
        catalog.setFilterFlags(draftFlags);
        catalog.setMode(draftFlags.isEmpty() ? RoleArchiveCatalog.FilterMode.ALL : RoleArchiveCatalog.FilterMode.FILTER);
        filterOpen = false;
        if (filterSearchBox != null) {
            filterSearchBox.visible = false;
            filterSearchBox.active = false;
            filterSearchBox.setFocused(false);
        }
        applyListChange(true);
        ArchiveSounds.apply();
    }

    private void refreshVisibleFlagKeys() {
        visibleFlagKeys.clear();
        String q = filterSearchBox != null ? filterSearchBox.getValue() : "";
        for (Map.Entry<String, Component> e : allFlagOptions.entrySet()) {
            if (RoleArchiveCatalog.matchesSearch(q, e.getValue().getString(), e.getKey(), PinYinUtils::contains)) {
                visibleFlagKeys.add(e.getKey());
            }
        }
        filterMaxScroll = Math.max(0.0f, visibleFlagKeys.size() * F_ROW_STRIDE - fListH);
        filterScroll = Mth.clamp(filterScroll, 0.0f, filterMaxScroll);
    }

    private void renderFilterModal(GuiGraphics g, int mouseX, int mouseY, float delta, float dt, float overlay) {
        float p = DecoArt.easeOutCubic(filterAnim) * overlay;
        int oy = Math.round((1.0f - DecoArt.easeOutCubic(filterAnim)) * 14.0f);
        boolean live = filterOpen && closingAtMs < 0L;
        int mx = live ? mouseX : -10000;
        int my = live ? mouseY - oy : -10000;

        g.pose().pushPose();
        g.pose().translate(0.0f, 0.0f, 300.0f);
        try {
            GuiGeo dim = GuiGeo.begin(g);
            dim.rect(0, 0, this.width, this.height, DecoArt.a(DecoArt.LACQUER_0, 0.72f * p));
            dim.end();

            pushOffset(g, 0, oy);
            try {
                GuiGeo geo = GuiGeo.begin(g);
                DecoArt.steppedFill(geo, fModalX, fModalY, fModalW, fModalH, 3.0f,
                        DecoArt.a(DecoArt.LACQUER_3, 0.98f * p), DecoArt.a(DecoArt.LACQUER_1, 0.98f * p));
                DecoArt.trace(geo, DecoArt.steppedOutline(fModalX, fModalY, fModalW, fModalH, 3.0f), p, 1.0f,
                        DecoArt.a(DecoArt.GOLD_LIGHT, 0.8f * p));
                DecoArt.cornerOrnaments(geo, fModalX, fModalY, fModalW, fModalH, 6.0f, DecoArt.GOLD, 0.6f * p);
                float fcx = fModalX + fModalW * 0.5f;
                DecoArt.fan(geo, fcx, fModalY + 17, 9.0f, Mth.PI, Mth.TWO_PI, 8, DecoArt.GOLD_LIGHT, 0.9f * p);
                // 搜索槽
                geo.rect(fSearchX, fSearchY, fSearchX + fSearchW, fSearchY + fSearchH, DecoArt.a(DecoArt.LACQUER_0, 0.6f * p));
                DecoArt.goldRule(geo, fSearchX, fSearchX + fSearchW, fSearchY + fSearchH - 0.5f, 0.8f, 0.6f * p);
                float gx = fSearchX + 6.5f;
                float gy = fSearchY + fSearchH * 0.5f - 0.5f;
                geo.ring(gx, gy, 2.2f, 3.1f, DecoArt.a(DecoArt.GOLD_LIGHT, p));
                geo.line(gx + 2.2f, gy + 2.2f, gx + 4.6f, gy + 4.6f, 1.0f, DecoArt.a(DecoArt.GOLD_LIGHT, p));
                geo.end();

                Component title = Component.translatable("screen.filter_selection.title");
                DecoArt.centered(g, this.font, title, fcx, fModalY + 21, DecoArt.a(DecoArt.IVORY, p), false);
                Component sel = Component.translatable("screen.habitrain_core.role_archive.filter_selected", draftFlags.size());
                DecoArt.text(g, this.font, sel, fModalX + fModalW - 12 - this.font.width(sel), fModalY + 21,
                        DecoArt.a(DecoArt.GOLD, p), false);
                if (filterSearchBox != null && p > 0.5f) {
                    filterSearchBox.render(g, mx, my, delta);
                }

                scissor(g, fListX, fListY, fListX + fListW, fListY + fListH);
                try {
                    GuiGeo rows = GuiGeo.begin(g);
                    for (int i = 0; i < visibleFlagKeys.size(); i++) {
                        int ry = fListY + i * F_ROW_STRIDE - Math.round(filterScroll);
                        if (ry + F_ROW_H < fListY || ry > fListY + fListH) continue;
                        boolean checked = draftFlags.contains(visibleFlagKeys.get(i));
                        boolean hover = inRect(mx, my, fListX, Math.max(fListY, ry), fListW - 8,
                                Math.min(fListY + fListH, ry + F_ROW_H) - Math.max(fListY, ry));
                        float[] row = RailArt.chamfer(fListX + 1, ry, fListW - 10, F_ROW_H, 3.0f);
                        int top = checked ? DecoArt.mix(DecoArt.LACQUER_4, DecoArt.GOLD, 0.18f)
                                : (hover ? DecoArt.LACQUER_4 : DecoArt.LACQUER_2);
                        rows.convexV(row, ry, ry + F_ROW_H, DecoArt.a(top, 0.95f * p), DecoArt.a(DecoArt.LACQUER_1, 0.95f * p));
                        rows.outline(row, 0.7f, DecoArt.a(checked ? DecoArt.GOLD_LIGHT : DecoArt.GOLD_DEEP,
                                (checked ? 0.95f : 0.7f) * p));
                        float dx = fListX + 11;
                        float dy = ry + F_ROW_H * 0.5f;
                        rows.diamondOutline(dx, dy, 4.2f, 4.2f, 0.9f, DecoArt.a(checked ? DecoArt.GOLD_LIGHT : DecoArt.MUTED, p));
                        if (checked) rows.diamond(dx, dy, 2.6f, 2.6f, DecoArt.a(DecoArt.GOLD_LIGHT, p));
                    }
                    rows.end();
                    for (int i = 0; i < visibleFlagKeys.size(); i++) {
                        int ry = fListY + i * F_ROW_STRIDE - Math.round(filterScroll);
                        if (ry + F_ROW_H < fListY || ry > fListY + fListH) continue;
                        String key = visibleFlagKeys.get(i);
                        boolean checked = draftFlags.contains(key);
                        Component label = allFlagOptions.getOrDefault(key, Component.literal(key));
                        DecoArt.text(g, this.font, TicketArt.fit(this.font, label, fListW - 34), fListX + 20, ry + 5,
                                DecoArt.a(checked ? DecoArt.IVORY : DecoArt.IVORY_DIM, p), false);
                    }
                } finally {
                    endScissor(g);
                }
                renderScrollbar(g, fListX + fListW - SCROLL_W, fListY, fListH, filterScroll, filterMaxScroll,
                        Math.max(1, visibleFlagKeys.size() * F_ROW_STRIDE), live ? mouseX : -10000, my, false, p);

                int[] bx = {fBtnAllX, fBtnClearX, fBtnCancelX, fBtnApplyX};
                Component[] labels = {
                        Component.translatable("screen.filter_selection.select_all"),
                        Component.translatable("screen.filter_selection.deselect_all"),
                        Component.translatable("gui.cancel"),
                        Component.translatable("gui.done")
                };
                for (int i = 0; i < 4; i++) {
                    fBtnHover[i] = smooth(fBtnHover[i], inRect(mx, my, bx[i], fBtnY, fBtnW, fBtnH) ? 1.0f : 0.0f, dt, 18.0f);
                    plaque(g, bx[i], fBtnY, fBtnW, fBtnH, labels[i], fBtnHover[i],
                            i == 3 ? DecoArt.GOLD_LIGHT : DecoArt.GOLD, p, i == 3);
                }
            } finally {
                popOffset(g, 0, oy);
            }
        } finally {
            g.pose().popPose();
        }
    }

    private boolean handleFilterClick(double mx, double my, int button) {
        if (button != 0) return true;
        int x = (int) mx;
        int y = (int) my;
        if (!inRect(x, y, fModalX, fModalY, fModalW, fModalH)) {
            closeFilterModal();
            return true;
        }
        if (inRect(x, y, fSearchX, fSearchY, fSearchW, fSearchH)) {
            if (filterSearchBox != null) {
                filterSearchBox.setFocused(true);
                setFocused(filterSearchBox);
                filterSearchBox.mouseClicked(mx, my, button);
            }
            return true;
        }
        if (inRect(x, y, fBtnAllX, fBtnY, fBtnW, fBtnH)) {
            draftFlags.addAll(visibleFlagKeys);
            ArchiveSounds.toggle();
            return true;
        }
        if (inRect(x, y, fBtnClearX, fBtnY, fBtnW, fBtnH)) {
            draftFlags.clear();
            ArchiveSounds.toggle();
            return true;
        }
        if (inRect(x, y, fBtnCancelX, fBtnY, fBtnW, fBtnH)) {
            closeFilterModal();
            return true;
        }
        if (inRect(x, y, fBtnApplyX, fBtnY, fBtnW, fBtnH)) {
            applyFilterDraft();
            return true;
        }
        if (inRect(x, y, fListX, fListY, fListW - 8, fListH)) {
            int relY = y - fListY + Math.round(filterScroll);
            int idx = relY / F_ROW_STRIDE;
            if (relY >= 0 && idx < visibleFlagKeys.size() && (relY % F_ROW_STRIDE) < F_ROW_H) {
                String key = visibleFlagKeys.get(idx);
                if (!draftFlags.remove(key)) draftFlags.add(key);
                ArchiveSounds.toggle();
                return true;
            }
        }
        return true;
    }

    // ==================== 交互输入 ====================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) return handleFilterClick(mx, my, button);
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = (int) mx;
        int y = (int) my;

        if (inRect(x, y, closeX, btnY, closeW, btnH)) {
            beginClose();
            return true;
        }
        if (inRect(x, y, perfX, btnY, perfW, btnH)) {
            toggleLightweightMode();
            return true;
        }
        if (catalog.hasHistory() && inRect(x, y, backX, btnY, backW, btnH)) {
            goBackHistory();
            return true;
        }
        if (!catalog.searchQuery().isEmpty() && inRect(x, y, clearX, clearY, clearSize, clearSize)) {
            if (searchBox != null) searchBox.setValue("");
            ArchiveSounds.toggle();
            return true;
        }
        if (inRect(x, y, searchX, searchY, searchW, searchH)) {
            if (searchBox != null) {
                searchBox.setFocused(true);
                setFocused(searchBox);
                searchBox.mouseClicked(mx, my, button);
            }
            return true;
        } else if (searchBox != null) {
            searchBox.setFocused(false);
        }

        for (int i = 0; i < RoleArchiveCatalog.CATEGORIES.size(); i++) {
            if (catRectW[i] > 0 && inRect(x, y, catRectX[i], catY - 2, catRectW[i], catH + 3)) {
                setCategory(i);
                return true;
            }
        }
        for (RoleArchiveCatalog.FilterMode m : RoleArchiveCatalog.FilterMode.values()) {
            int ord = m.ordinal();
            if (modeRectW[ord] > 0 && inRect(x, y, modeRectX[ord], modeY, modeRectW[ord], modeH)) {
                setMode(m);
                return true;
            }
        }
        if (inRect(x, y, listX, listY, listW, listH)) {
            List<Object> entries = catalog.filteredEntries();
            float relY = (float) my - listY + listScroll;
            int stride = cardH + cardGap;
            int idx = (int) (relY / stride);
            if (relY >= 0 && idx < entries.size() && (relY % stride) < cardH) {
                catalog.clearHistory();
                selectEntry(entries.get(idx), true, false);
                return true;
            }
        }
        if (maxListScroll > 0.5f && inRect(x, y, listSbX - 2, listY, SCROLL_W + 4, listH)) {
            draggingListSb = true;
            dragStartY = my;
            dragStartScroll = listTargetScroll;
            return true;
        }
        int tabCount = Math.min(detailTabs.size(), tabRectX.length);
        for (int i = 0; i < tabCount; i++) {
            if (tabRectW[i] > 0 && inRect(x, y, tabRectX[i], tabY, tabRectW[i], tabH)) {
                switchTab(i);
                return true;
            }
        }
        if (maxDetailScroll > 0.5f && inRect(x, y, detailSbX - 2, contentY, SCROLL_W + 4, contentH)) {
            draggingDetailSb = true;
            dragStartY = my;
            dragStartScroll = detailTargetScroll;
            return true;
        }
        if (selectedEntry != null && activeTabIndex >= 0 && activeTabIndex < detailTabs.size()
                && inRect(x, y, contentX, contentY, contentW, contentH)) {
            RoleArchiveTabs.Viewport vp = new RoleArchiveTabs.Viewport(contentX, contentY, contentW, contentH, detailScroll);
            if (detailTabs.get(activeTabIndex).mouseClicked(mx, my, button, vp)) {
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (closingAtMs >= 0L) return true;
        if (draggingListSb && maxListScroll > 0.5f) {
            int totalH = Math.max(1, catalog.filteredEntries().size() * (cardH + cardGap));
            float thumbH = Math.max(SCROLL_MIN_THUMB, listH * Math.min(1.0f, listH / (float) totalH));
            float track = Math.max(1.0f, listH - thumbH);
            listTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxListScroll), 0.0f, maxListScroll);
            listScroll = listTargetScroll;
            return true;
        }
        if (draggingDetailSb && maxDetailScroll > 0.5f && activeTabIndex < detailTabs.size()) {
            int totalH = Math.max(1, detailTabs.get(activeTabIndex).contentHeight());
            float thumbH = Math.max(SCROLL_MIN_THUMB, contentH * Math.min(1.0f, contentH / (float) totalH));
            float track = Math.max(1.0f, contentH - thumbH);
            detailTargetScroll = Mth.clamp(dragStartScroll + (float) ((my - dragStartY) / track * maxDetailScroll), 0.0f, maxDetailScroll);
            detailScroll = detailTargetScroll;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingListSb = false;
        draggingDetailSb = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            filterScroll = Mth.clamp(filterScroll - (float) scrollY * 26.0f, 0.0f, filterMaxScroll);
            return true;
        }
        if (inRect((int) mx, (int) my, leftX, panelY, leftW, panelH)) {
            listTargetScroll = Mth.clamp(listTargetScroll - (float) scrollY * (cardH + cardGap) * 1.15f, 0.0f, maxListScroll);
            return true;
        }
        if (inRect((int) mx, (int) my, rightX, panelY, rightW, panelH)) {
            detailTargetScroll = Mth.clamp(detailTargetScroll - (float) scrollY * 34.0f, 0.0f, maxDetailScroll);
            return true;
        }
        if (inRect((int) mx, (int) my, stageX, catY - 2, stageW, catH + 3)) {
            int next = Mth.clamp(catalog.categoryIndex() + (scrollY < 0 ? 1 : -1), 0, RoleArchiveCatalog.CATEGORIES.size() - 1);
            setCategory(next);
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyFilterDraft();
                return true;
            }
            if (filterSearchBox != null) filterSearchBox.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        boolean searchFocused = searchBox != null && searchBox.isFocused();
        if ((keyCode == GLFW.GLFW_KEY_F && hasControlDown()) || (keyCode == GLFW.GLFW_KEY_SLASH && !searchFocused)) {
            if (searchBox != null) {
                searchBox.setFocused(true);
                setFocused(searchBox);
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F6) {
            toggleLightweightMode();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !searchFocused && catalog.hasHistory()) {
            goBackHistory();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            if (!detailTabs.isEmpty()) {
                int d = keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
                switchTab(Math.floorMod(activeTabIndex + d, detailTabs.size()));
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
            List<Object> entries = catalog.filteredEntries();
            if (!entries.isEmpty()) {
                int cur = entries.indexOf(selectedEntry);
                int next = Mth.clamp((cur < 0 ? 0 : cur) + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1), 0, entries.size() - 1);
                catalog.clearHistory();
                selectEntry(entries.get(next), true, false);
                scrollSelectedIntoView(false);
            }
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) && !searchFocused) {
            int next = Mth.clamp(catalog.categoryIndex() + (keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1),
                    0, RoleArchiveCatalog.CATEGORIES.size() - 1);
            setCategory(next);
            return true;
        }
        if (searchFocused && searchBox.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (closingAtMs >= 0L) return true;
        if (filterOpen) {
            return filterSearchBox != null && filterSearchBox.charTyped(codePoint, modifiers);
        }
        if (searchBox != null && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    private static boolean inRect(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
