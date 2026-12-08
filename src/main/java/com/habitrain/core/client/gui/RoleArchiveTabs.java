package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v2.book.RoleBookPage;
import com.habitrain.core.api.role.v2.book.RoleBookView;
import com.habitrain.core.client.role.RoleSnapshotState;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SREAbstractInfoClass;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.shop.client.ShopPriceClientCache;
import io.wifi.starrailexpress.util.ShopEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.init.RoleInitialItems;
import org.agmas.noellesroles.utils.FlagUtils;
import org.agmas.noellesroles.utils.MCItemsUtils;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * 星穹棱镜 · 乘员观测台右栏「角色具体详情」的多页签模块化内容。
 *
 * <p>采用深空磨砂岩蓝卡片、冷铂冰青细线与模块化双列装备网格，完整承载：
 * 简介（核心目标卡 / 不可随机警示 / 战术简报 / 特性胶囊）、详细档案、专属补给商店、
 * 初始装备模块、编年故事、设定规范、关联拓扑（全部使用局内左上角阵营标识作为头像）、
 * 地图规则矩阵以及 {@code habitrain-core} Role v2 扩展书页（{@code REPLACE} / {@code MODIFY}）。</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveTabs {

    static final int SECTION_H = 17;

    /** 页面滚动视口。 */
    record Viewport(int x, int y, int w, int h, float scroll) {
        int baseY() {
            return y - Math.round(scroll);
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** 单帧渲染上下文。 */
    record Ctx(GuiGraphics g, Font font, Minecraft mc, Viewport vp, int mouseX, int mouseY,
               float alpha, float revealMs, boolean lightweight, boolean interactive) {

        float reveal(int localY) {
            if (lightweight) return 1.0f;
            float onScreen = Math.max(0.0f, localY - vp.scroll());
            float t = (revealMs - onScreen * 0.72f) / 240.0f;
            return DecoArt.easeOutCubic(DecoArt.clamp01(t));
        }

        boolean visible(int top, int height) {
            return top + height >= vp.y() && top <= vp.y() + vp.h();
        }

        boolean hover(float x0, float y0, float x1, float y1) {
            return interactive && vp.contains(mouseX, mouseY)
                    && mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1;
        }
    }

    interface Tab {
        Component title();

        int accentColor();

        void layout(Font font, int width);

        void render(Ctx c);

        /** 在 scissor 外绘制物品悬浮提示，避免被裁切。 */
        default void renderOverlay(Ctx c) {
        }

        default boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            return false;
        }

        int contentHeight();
    }

    /** 与帧率无关的逐项悬停缓动。 */
    private static final class HoverTrack {
        private float[] values = new float[0];
        private long lastMs = -1L;

        float[] step(int count, int hovered, boolean lightweight) {
            if (values.length != count) values = new float[count];
            long now = Util.getMillis();
            float dt = lastMs < 0L ? 0.016f : Mth.clamp((now - lastMs) / 1000.0f, 0.0f, 0.1f);
            lastMs = now;
            for (int i = 0; i < count; i++) {
                float target = i == hovered ? 1.0f : 0.0f;
                values[i] = lightweight ? target : DecoArt.approach(values[i], target, dt, 16.0f);
            }
            return values;
        }
    }

    private RoleArchiveTabs() {
    }

    /** 角色详情页签的标准从左往右排列顺序：简介 → 故事 → 设定 → 详细介绍 → 商店 → 初始物品（→ 关联内容）。 */
    static final List<String> STANDARD_TAB_KEYS = List.of(
            "screen.roleintroduce.detail.intro",
            "screen.roleintroduce.detail.story",
            "screen.roleintroduce.detail.settings",
            "screen.roleintroduce.detail.description",
            "screen.roleintroduce.detail.shop",
            "screen.roleintroduce.detail.initial_item",
            "screen.roleintroduce.detail.related"
    );

    static List<Tab> buildFor(Object entry, Consumer<Object> navigator) {
        List<Tab> tabs = new ArrayList<>();
        if (entry == null) return tabs;

        if (entry instanceof AreasSettings settings) {
            tabs.add(new MapSettingsTab(settings));
            return tabs;
        }

        // 严格从左至右排序：1. 简介 → 2. 故事 → 3. 设定 → 4. 详细介绍 → 5. 商店 → 6. 初始物品 → 7. 关联内容
        tabs.add(new IntroTab(entry));

        String type = RoleArchiveCatalog.objectType(entry);
        String path = RoleArchiveCatalog.objectPath(entry);
        String storyKey = "star.story." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(storyKey)) {
            tabs.add(new NarrativeTab(Component.translatable("screen.roleintroduce.detail.story"),
                    "CHRONICLE", DecoArt.VIOLET, storyKey));
        }
        String settingsKey = "star.settings." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(settingsKey)) {
            tabs.add(new NarrativeTab(Component.translatable("screen.roleintroduce.detail.settings"),
                    "SPECIFICATION", DecoArt.CYAN_SOFT, settingsKey));
        }

        tabs.add(new DescriptionTab(entry));

        if (entry instanceof SRERole role) {
            List<ShopEntry> shopEntries = LimitedInventoryScreen.getRoleShopEntries(role);
            if (shopEntries != null && !shopEntries.isEmpty()) {
                tabs.add(new ShopTab(role, shopEntries, navigator));
            }
            List<ItemStack> initialItems = RoleInitialItems.getInitialItemsForRole(role);
            if (initialItems != null && !initialItems.isEmpty()) {
                tabs.add(new InitialItemsTab(initialItems, navigator));
            }
        }

        if (entry instanceof SREAbstractInfoClass info) {
            RelatedTab related = new RelatedTab(info, navigator);
            if (!related.isEmpty()) {
                tabs.add(related);
            }
        }

        // 原生融合 habitrain-core Role v2 扩展书页（REPLACE 完全接管，MODIFY 紧跟追加）
        if (entry instanceof SRERole role && role.identifier() != null) {
            RoleBookView v2 = RoleSnapshotState.INSTANCE.resolveBook(role.identifier());
            if (v2.replaceAll() || !v2.isEmpty()) {
                if (v2.replaceAll()) {
                    tabs.clear();
                }
                for (RoleBookPage page : v2.pages()) {
                    tabs.add(new RoleBookV2Tab(page));
                }
            }
        }
        return tabs;
    }

    // ==================== 1. 简介：核心目标卡 + 警示 + 战术简报 + 特性胶囊 ====================

    private static final class IntroTab implements Tab {
        private record Chip(Component text, int x, int y, int w, int h) {}

        private final Object entry;
        private int cachedW = -1;
        private int totalH;
        private List<FormattedCharSequence> goalLines = List.of();
        private List<FormattedCharSequence> warnLines = List.of();
        private List<FormattedCharSequence> summaryLines = List.of();
        private List<Chip> chips = List.of();
        private int goalBoxY, goalBoxH, warnY, warnH, summaryHeaderY, summaryCardY, summaryCardH, flagsHeaderY, endY;
        private final HoverTrack chipHover = new HoverTrack();

        IntroTab(Object entry) {
            this.entry = entry;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.intro");
        }

        @Override
        public int accentColor() {
            return DecoArt.CYAN;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 3;
            int innerW = Math.max(40, width - 2);
            int y = 0;

            Component goal;
            if (entry instanceof SRERole role) {
                goal = role.getGoal();
            } else if (entry instanceof Item item) {
                goal = item.getDescription();
            } else if (entry instanceof SREModifier mod) {
                goal = mod.getName();
            } else {
                goal = Component.empty();
            }
            y += SECTION_H;
            goalLines = font.split(goal, Math.max(24, innerW - 22));
            goalBoxY = y;
            goalBoxH = Math.max(24, goalLines.size() * lineH + 14);
            y += goalBoxH + 9;

            if (entry instanceof SRERole role && !role.canBeRandomedDefination()) {
                warnLines = font.split(Component.translatable("screen.roleintroduce.role.cant_be_randomed"),
                        Math.max(24, innerW - 26));
                warnY = y;
                warnH = Math.max(20, warnLines.size() * lineH + 10);
                y += warnH + 9;
            } else {
                warnLines = List.of();
                warnH = 0;
            }

            List<FormattedCharSequence> body = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info) {
                body.addAll(font.split(info.getSimpleDescription(), Math.max(24, innerW - 20)));
            } else if (entry instanceof Item item) {
                Minecraft mc = Minecraft.getInstance();
                try {
                    TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
                    Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
                    for (Component line : item.getDefaultInstance().getTooltipLines(ctx, mc.player, flag)) {
                        body.addAll(font.split(line, Math.max(24, innerW - 20)));
                    }
                } catch (Exception e) {
                    body.addAll(font.split(Component.translatable("screen.roleintroduce.error", e.getMessage())
                            .withStyle(ChatFormatting.RED), Math.max(24, innerW - 20)));
                }
            }
            summaryLines = body;
            summaryHeaderY = y;
            y += SECTION_H;
            summaryCardY = y;
            summaryCardH = Math.max(22, Math.max(1, summaryLines.size()) * lineH + 12);
            y += summaryCardH + 10;

            List<Chip> out = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info && !info.getFlags().isEmpty()) {
                flagsHeaderY = y;
                y += SECTION_H;
                int cx = 0;
                int cy = y;
                int chipH = 15;
                for (String flag : info.getFlags()) {
                    Component name = FlagUtils.getFlagName(flag);
                    int cw = Math.min(innerW, font.width(name) + 18);
                    if (cx + cw > innerW && cx > 0) {
                        cx = 0;
                        cy += chipH + 4;
                    }
                    out.add(new Chip(name, cx, cy, cw, chipH));
                    cx += cw + 5;
                }
                y = cy + chipH + 10;
            } else {
                flagsHeaderY = -1;
            }
            chips = out;
            endY = y + 4;
            totalH = y + 14;
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int lineH = font.lineHeight + 3;
            int x = vp.x();
            int w = vp.w();
            int base = vp.baseY();
            int accent = RoleArchiveCatalog.accentColor(entry);

            // 1) 核心目标卡
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w,
                    Component.translatable("screen.habitrain_core.role_archive.goal"), "DIRECTIVE", accent, c.alpha() * r0);

            float rg = c.reveal(goalBoxY);
            int gy = base + goalBoxY + rise(rg);
            if (c.visible(gy, goalBoxH)) {
                float al = c.alpha() * rg;
                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPanel(geo, x, gy, w, goalBoxH, 5.0f, 5.0f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, accent, 0.20f), 0.94f * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.96f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, accent, 0.45f), 0.78f * al),
                        0.85f, 0.16f * al);
                DecoArt.prismBar(geo, x + 4.5f, gy + 5.5f, gy + goalBoxH - 5.5f, 2.2f, accent, al);
                DecoArt.techBrackets(geo, x, gy, w, goalBoxH, 6.0f, accent, 0.55f * al);
                geo.end();
                int ty = gy + 7;
                for (FormattedCharSequence line : goalLines) {
                    DecoArt.text(c.g(), font, line, x + 13, ty, DecoArt.a(DecoArt.INK_BRIGHT, al), false);
                    ty += lineH;
                }
            }

            // 2) 不可随机警示胶囊
            if (warnH > 0) {
                float rw = c.reveal(warnY);
                int wy = base + warnY + rise(rw);
                if (c.visible(wy, warnH)) {
                    float al = c.alpha() * rw;
                    GuiGeo geo = GuiGeo.begin(c.g());
                    DecoArt.glassPanel(geo, x, wy, w, warnH, 4.0f, 4.0f,
                            DecoArt.a(DecoArt.CORAL_DEEP, 0.94f * al),
                            DecoArt.a(DecoArt.mix(DecoArt.CORAL_DEEP, DecoArt.VOID_0, 0.45f), 0.95f * al),
                            DecoArt.a(DecoArt.CORAL, 0.78f * al),
                            0.8f, 0.08f * al);
                    float my = wy + warnH * 0.5f;
                    geo.diamondOutline(x + 10.0f, my, 4.0f, 4.0f, 0.85f, DecoArt.a(DecoArt.CORAL, al));
                    geo.rect(x + 9.4f, my - 1.5f, x + 10.6f, my + 1.5f, DecoArt.a(DecoArt.SPECULAR, al));
                    geo.end();
                    int ty = wy + 6;
                    for (FormattedCharSequence line : warnLines) {
                        DecoArt.text(c.g(), font, line, x + 19, ty, DecoArt.a(0xFFFFD0D8, al), false);
                        ty += lineH;
                    }
                }
            }

            // 3) 战术简报卡
            float rs = c.reveal(summaryHeaderY);
            section(c.g(), font, x, base + summaryHeaderY + rise(rs), w,
                    Component.translatable("screen.roleintroduce.detail.simple_description"), "BRIEFING", DecoArt.CYAN_SOFT, c.alpha() * rs);
            readingSheet(c, summaryLines, x, summaryCardY, w, summaryCardH, lineH, DecoArt.CYAN_SOFT);

            // 4) 特性标签胶囊
            if (flagsHeaderY >= 0 && !chips.isEmpty()) {
                float rf = c.reveal(flagsHeaderY);
                section(c.g(), font, x, base + flagsHeaderY + rise(rf), w,
                        Component.translatable("screen.roleintroduce.detail.flags"), "TRAITS", DecoArt.VIOLET, c.alpha() * rf);
                int hovered = -1;
                for (int i = 0; i < chips.size(); i++) {
                    Chip chip = chips.get(i);
                    int cy = base + chip.y();
                    if (c.hover(x + chip.x(), cy, x + chip.x() + chip.w(), cy + chip.h())) hovered = i;
                }
                float[] hv = chipHover.step(chips.size(), hovered, c.lightweight());
                GuiGeo geo = GuiGeo.begin(c.g());
                for (int i = 0; i < chips.size(); i++) {
                    Chip chip = chips.get(i);
                    float rc = c.reveal(chip.y());
                    int cy = base + chip.y() + rise(rc);
                    if (!c.visible(cy, chip.h())) continue;
                    float al = c.alpha() * rc;
                    int cx = x + chip.x();
                    DecoArt.glassPill(geo, cx, cy, chip.w(), chip.h(), 3.5f,
                            DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, accent, 0.14f + 0.16f * hv[i]), 0.92f * al),
                            DecoArt.a(DecoArt.SLATE_1, 0.94f * al),
                            DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, DecoArt.CYAN, 0.3f + 0.7f * hv[i]), (0.65f + 0.35f * hv[i]) * al),
                            0.75f);
                    geo.diamond(cx + 6.5f, cy + chip.h() * 0.5f, 1.7f, 1.7f,
                            DecoArt.a(DecoArt.mix(accent, DecoArt.CYAN, 0.4f + 0.6f * hv[i]), al));
                }
                geo.end();
                for (int i = 0; i < chips.size(); i++) {
                    Chip chip = chips.get(i);
                    float rc = c.reveal(chip.y());
                    int cy = base + chip.y() + rise(rc);
                    if (!c.visible(cy, chip.h())) continue;
                    DecoArt.text(c.g(), font, TicketArt.fit(font, chip.text(), chip.w() - 14), x + chip.x() + 12, cy + 4,
                            DecoArt.a(DecoArt.mix(DecoArt.INK_SOFT, DecoArt.INK_BRIGHT, hv[i]), c.alpha() * rc), false);
                }
            }
            endMark(c, x + w / 2, endY, accent);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 2. 详细介绍：完整档案卡 ====================

    private static final class DescriptionTab implements Tab {
        private final Object entry;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
        private int cardH;
        private int totalH;

        DescriptionTab(Object entry) {
            this.entry = entry;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.description");
        }

        @Override
        public int accentColor() {
            return DecoArt.CYAN_SOFT;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 3;
            lines = font.split(RoleUtils.getRoleOrModifierOrItemDescription(entry), Math.max(40, width - 22));
            cardH = Math.max(24, Math.max(1, lines.size()) * lineH + 14);
            totalH = SECTION_H + cardH + 24;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 3;
            int accent = RoleArchiveCatalog.accentColor(entry);
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title(), "DOSSIER",
                    accent, c.alpha() * r);
            readingSheet(c, lines, c.vp().x(), SECTION_H, c.vp().w(), cardH, lineH, accent);
            endMark(c, c.vp().x() + c.vp().w() / 2, SECTION_H + cardH + 10, accent);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 3. 专属商店：响应式战术补给舱 ====================

    private static final class ShopTab implements Tab {
        private static final int CARD_H = 28;
        private static final int GAP = 4;

        private final SRERole role;
        private final List<ShopEntry> entries;
        private final Consumer<Object> navigator;
        private final HoverTrack hover = new HoverTrack();
        private int cachedW = -1;
        private int cols = 1;
        private int cardW = 120;

        ShopTab(SRERole role, List<ShopEntry> entries, Consumer<Object> navigator) {
            this.role = role;
            this.entries = List.copyOf(entries);
            this.navigator = navigator;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.shop");
        }

        @Override
        public int accentColor() {
            return DecoArt.AMBER;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            cols = width >= 310 && entries.size() >= 2 ? 2 : 1;
            cardW = Math.max(60, (width - (cols - 1) * GAP) / cols);
        }

        private int cardX(int i) {
            return (i % cols) * (cardW + GAP);
        }

        private int cardY(int i) {
            return SECTION_H + 2 + (i / cols) * (CARD_H + GAP);
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int x = vp.x();
            int base = vp.baseY();
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), vp.w(), title(), "SUPPLY DEPOT", accentColor(), c.alpha() * r0);

            int hovered = hoveredIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
            float[] hv = hover.step(entries.size(), hovered, c.lightweight());

            for (int i = 0; i < entries.size(); i++) {
                int localY = cardY(i);
                float r = c.reveal(localY);
                int cx = x + cardX(i);
                int cy = base + localY + rise(r);
                if (!c.visible(cy, CARD_H)) continue;
                float al = c.alpha() * r;
                ShopEntry entry = entries.get(i);
                ItemStack stack = entry.stack();
                int price = ShopPriceClientCache.overrideBasePrice(role.getIdentifier(), i, stack, entry.price());
                Component priceComp = Component.translatable("screen.roleintroduce.shop.price", price);
                int pw = Math.min(cardW / 2, font.width(priceComp) + 12);
                float px = cx + cardW - pw - 5;
                float py = cy + (CARD_H - 14) * 0.5f;
                int textMaxW = Math.max(18, Math.round(px) - (cx + 30) - 5);

                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPanel(geo, cx, cy, cardW, CARD_H, 4.0f, 4.0f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, DecoArt.SLATE_3, hv[i]), (0.86f + 0.12f * hv[i]) * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.94f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, DecoArt.AMBER, 0.25f + 0.75f * hv[i]), (0.65f + 0.35f * hv[i]) * al),
                        0.8f, 0.12f * al);
                DecoArt.prismBar(geo, cx + 2.5f, cy + 5.0f, cy + CARD_H - 5.0f, 1.6f,
                        DecoArt.mix(DecoArt.EDGE_BRIGHT, DecoArt.AMBER, hv[i]), (0.5f + 0.5f * hv[i]) * al);
                // 物品凹槽
                DecoArt.glassPill(geo, cx + 7, cy + 4, 20, 20, 3.0f,
                        DecoArt.a(DecoArt.VOID_0, 0.92f * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.92f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_SUBTLE, DecoArt.AMBER, 0.55f * hv[i]), 0.85f * al),
                        0.7f);
                // 价格棱镜胶囊
                DecoArt.glassPill(geo, px, py, pw, 14, 3.0f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_1, DecoArt.AMBER, 0.22f + 0.65f * hv[i]), 0.95f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.VOID_0, DecoArt.AMBER, 0.10f + 0.48f * hv[i]), 0.95f * al),
                        DecoArt.a(DecoArt.AMBER, (0.75f + 0.25f * hv[i]) * al),
                        0.8f);
                geo.end();

                if (r > 0.55f) {
                    c.g().renderItem(stack, cx + 9, cy + 6);
                }
                DecoArt.text(c.g(), font, TicketArt.fit(font, stack.getHoverName(), textMaxW), cx + 31, cy + 5,
                        DecoArt.a(DecoArt.INK_BRIGHT, al), false);
                DecoArt.text(c.g(), font, TicketArt.fit(font,
                                Component.literal(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()), textMaxW),
                        cx + 31, cy + 15, DecoArt.a(DecoArt.INK_MUTED, al), false);
                int priceCol = hv[i] > 0.55f ? DecoArt.VOID_0 : DecoArt.AMBER;
                DecoArt.centered(c.g(), font, TicketArt.fit(font, priceComp, pw - 4), px + pw * 0.5f, py + 3,
                        DecoArt.a(priceCol, al), false);
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int idx = hoveredIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (idx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), entries.get(idx).stack(), c.mouseX(), c.mouseY(), c.vp().w());
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int idx = hoveredIndex(vp, (int) mouseX, (int) mouseY, true);
            if (idx >= 0) {
                navigator.accept(entries.get(idx).stack().getItem());
                return true;
            }
            return false;
        }

        private int hoveredIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY() - (SECTION_H + 2);
            if (relX < 0 || relY < 0) return -1;
            int col = relX / (cardW + GAP);
            int row = relY / (CARD_H + GAP);
            if (col >= cols || relX % (cardW + GAP) >= cardW || relY % (CARD_H + GAP) >= CARD_H) return -1;
            int idx = row * cols + col;
            return idx < entries.size() ? idx : -1;
        }

        @Override
        public int contentHeight() {
            int rows = (entries.size() + Math.max(1, cols) - 1) / Math.max(1, cols);
            return SECTION_H + 8 + rows * (CARD_H + GAP);
        }
    }

    // ==================== 4. 初始物品：配装模块网格 ====================

    private static final class InitialItemsTab implements Tab {
        private static final int TILE_H = 28;
        private static final int GAP = 4;

        private final List<ItemStack> entries;
        private final Consumer<Object> navigator;
        private final HoverTrack hover = new HoverTrack();
        private int cachedW = -1;
        private List<FormattedCharSequence> tipLines = List.of();
        private int gridY;
        private int cols = 1;
        private int tileW = 100;

        InitialItemsTab(List<ItemStack> entries, Consumer<Object> navigator) {
            this.entries = List.copyOf(entries);
            this.navigator = navigator;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.initial_item");
        }

        @Override
        public int accentColor() {
            return DecoArt.EMERALD;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            tipLines = font.split(Component.translatable("screen.roleintroduce.detail.initial_item.tip"), Math.max(40, width - 8));
            gridY = SECTION_H + (tipLines.isEmpty() ? 2 : tipLines.size() * (font.lineHeight + 2) + 6);
            cols = Mth.clamp(width / 132, 1, 3);
            tileW = Math.max(44, (width - (cols - 1) * GAP) / cols);
        }

        private int tileX(int i) {
            return (i % cols) * (tileW + GAP);
        }

        private int tileY(int i) {
            return gridY + (i / cols) * (TILE_H + GAP);
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int x = vp.x();
            int base = vp.baseY();
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), vp.w(), title(), "LOADOUT", accentColor(), c.alpha() * r0);
            int ty = base + SECTION_H;
            for (FormattedCharSequence line : tipLines) {
                DecoArt.text(c.g(), font, line, x + 2, ty, DecoArt.a(DecoArt.INK_MUTED, c.alpha() * r0), false);
                ty += font.lineHeight + 2;
            }

            int hovered = hoveredIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
            float[] hv = hover.step(entries.size(), hovered, c.lightweight());
            for (int i = 0; i < entries.size(); i++) {
                ItemStack stack = entries.get(i);
                if (stack == null) continue;
                float r = c.reveal(tileY(i));
                int tx = x + tileX(i);
                int tyy = base + tileY(i) + rise(r);
                if (!c.visible(tyy, TILE_H)) continue;
                float al = c.alpha() * r;
                float lift = hv[i] * 1.2f;

                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPanel(geo, tx, tyy - lift, tileW, TILE_H, 4.0f, 4.0f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, accentColor(), 0.14f * hv[i]), 0.94f * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.96f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, accentColor(), 0.3f + 0.7f * hv[i]), (0.65f + 0.35f * hv[i]) * al),
                        0.8f, 0.12f * al);
                DecoArt.glassPill(geo, tx + 5, tyy - lift + 4, 20, 20, 3.0f,
                        DecoArt.a(DecoArt.VOID_0, 0.9f * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.9f * al),
                        DecoArt.a(DecoArt.EDGE_SUBTLE, 0.8f * al),
                        0.65f);
                geo.diamond(tx + tileW - 6.5f, tyy - lift + 6.5f, 1.6f, 1.6f,
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_BRIGHT, accentColor(), hv[i]), 0.85f * al));
                geo.end();
                if (r > 0.55f) {
                    c.g().renderItem(stack, tx + 7, Math.round(tyy - lift) + 6);
                }
                int maxW = Math.max(20, tileW - 38);
                DecoArt.text(c.g(), font, TicketArt.fit(font, stack.getHoverName(), maxW), tx + 29, tyy - lift + 5,
                        DecoArt.a(DecoArt.INK_BRIGHT, al), false);
                DecoArt.text(c.g(), font, TicketArt.fit(font,
                                Component.literal(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()), maxW),
                        tx + 29, tyy - lift + 15, DecoArt.a(DecoArt.INK_MUTED, al), false);
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int idx = hoveredIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (idx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), entries.get(idx), c.mouseX(), c.mouseY(), c.vp().w());
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int idx = hoveredIndex(vp, (int) mouseX, (int) mouseY, true);
            if (idx >= 0) {
                ItemStack stack = entries.get(idx);
                if (stack != null && !stack.isEmpty()) {
                    navigator.accept(stack.getItem());
                    return true;
                }
            }
            return false;
        }

        private int hoveredIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY() - gridY;
            if (relX < 0 || relY < 0) return -1;
            int col = relX / (tileW + GAP);
            int row = relY / (TILE_H + GAP);
            if (col >= cols || relX % (tileW + GAP) >= tileW || relY % (TILE_H + GAP) >= TILE_H) return -1;
            int idx = row * cols + col;
            return idx < entries.size() ? idx : -1;
        }

        @Override
        public int contentHeight() {
            int rows = (entries.size() + Math.max(1, cols) - 1) / Math.max(1, cols);
            return gridY + rows * (TILE_H + GAP) + 8;
        }
    }

    // ==================== 5. 故事 / 设定长文：观测阅览舱 ====================

    private static final class NarrativeTab implements Tab {
        private final Component title;
        private final String code;
        private final int accent;
        private final String langKey;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
        private int cardH;
        private int totalH;

        NarrativeTab(Component title, String code, int accent, String langKey) {
            this.title = title;
            this.code = code;
            this.accent = accent;
            this.langKey = langKey;
        }

        @Override
        public Component title() {
            return title;
        }

        @Override
        public int accentColor() {
            return accent;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 4;
            lines = font.split(Component.translatable(langKey), Math.max(40, width - 22));
            cardH = Math.max(24, Math.max(1, lines.size()) * lineH + 14);
            totalH = SECTION_H + cardH + 24;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 4;
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title, code, accent, c.alpha() * r);
            readingSheet(c, lines, c.vp().x(), SECTION_H, c.vp().w(), cardH, lineH, accent);
            endMark(c, c.vp().x() + c.vp().w() / 2, SECTION_H + cardH + 10, accent);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 6. 关联拓扑：阵营徽记连结卡 ====================

    private static final class RelatedTab implements Tab {
        private static final int ROW_H = 28;
        private static final int GAP = 4;

        private record Group(Component title, String code, int color, List<Object> items) {}

        private record CardSlot(Object item, int x, int y, int w, int color) {}

        private final List<Group> groups = new ArrayList<>();
        private final List<CardSlot> cards = new ArrayList<>();
        private final List<int[]> headers = new ArrayList<>();
        private final Consumer<Object> navigator;
        private final HoverTrack hover = new HoverTrack();
        private int cachedW = -1;
        private int totalH;

        RelatedTab(SREAbstractInfoClass info, Consumer<Object> navigator) {
            this.navigator = navigator;
            LinkedHashSet<Object> occ = new LinkedHashSet<>();
            LinkedHashSet<Object> opp = new LinkedHashSet<>();
            LinkedHashSet<Object> other = new LinkedHashSet<>();
            LinkedHashSet<Object> mods = new LinkedHashSet<>();
            if (info instanceof SRERole role) {
                if (role.getoccupationRoles() != null) occ.addAll(role.getoccupationRoles());
                if (role.occupationedRoles != null) other.addAll(role.occupationedRoles);
                if (role.getOpposingRoles() != null) opp.addAll(role.getOpposingRoles());
            }
            if (info.getRelatedRoles() != null) other.addAll(info.getRelatedRoles());
            if (info.getRelatedModifiers() != null) mods.addAll(info.getRelatedModifiers());

            addGroup(occ, Component.translatable("screen.roleintroduce.related.occupation"), "CO-SPAWN", DecoArt.EMERALD);
            addGroup(opp, Component.translatable("screen.roleintroduce.related.opposite"), "OPPOSING", DecoArt.CORAL);
            Component otherTitle = (occ.isEmpty() && opp.isEmpty())
                    ? Component.translatable("screen.roleintroduce.related.other.only")
                    : Component.translatable("screen.roleintroduce.related.other");
            addGroup(other, otherTitle, "LINKED", DecoArt.CYAN);
            addGroup(mods, Component.translatable("screen.roleintroduce.related.modifiers"), "MODIFIERS", DecoArt.VIOLET);
        }

        private void addGroup(Collection<?> src, Component title, String code, int color) {
            if (src.isEmpty()) return;
            groups.add(new Group(title, code, color, new ArrayList<>(src)));
        }

        boolean isEmpty() {
            return groups.isEmpty();
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.related");
        }

        @Override
        public int accentColor() {
            return DecoArt.VIOLET;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            cards.clear();
            headers.clear();
            int cols = width >= 300 ? 2 : 1;
            int cardW = Math.max(60, (width - (cols - 1) * GAP) / cols);
            int y = 0;
            for (int gi = 0; gi < groups.size(); gi++) {
                Group group = groups.get(gi);
                headers.add(new int[]{gi, y});
                y += SECTION_H + 2;
                List<Object> items = group.items();
                for (int i = 0; i < items.size(); i++) {
                    int col = i % cols;
                    int row = i / cols;
                    cards.add(new CardSlot(items.get(i), col * (cardW + GAP), y + row * (ROW_H + GAP), cardW, group.color()));
                }
                int rows = (items.size() + cols - 1) / cols;
                y += rows * (ROW_H + GAP) + 6;
            }
            totalH = y + 4;
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int x = vp.x();
            int w = vp.w();
            int base = vp.baseY();
            for (int[] h : headers) {
                Group group = groups.get(h[0]);
                float r = c.reveal(h[1]);
                int hy = base + h[1] + rise(r);
                if (c.visible(hy, SECTION_H)) {
                    section(c.g(), font, x, hy, w, group.title(), group.code(), group.color(), c.alpha() * r);
                }
            }
            int hovered = hoveredIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
            float[] hv = hover.step(cards.size(), hovered, c.lightweight());
            for (int i = 0; i < cards.size(); i++) {
                CardSlot slot = cards.get(i);
                float r = c.reveal(slot.y());
                int cx = x + slot.x();
                int cy = base + slot.y() + rise(r);
                if (!c.visible(cy, ROW_H)) continue;
                float al = c.alpha() * r;
                int itemCol = RoleArchiveCatalog.accentColor(slot.item());
                float shift = hv[i] * 1.5f;
                float podCx = cx + 15.0f;
                float podCy = cy + ROW_H * 0.5f;

                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPanel(geo, cx, cy, slot.w(), ROW_H, 4.0f, 4.0f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_2, itemCol, 0.12f + 0.16f * hv[i]), (0.86f + 0.12f * hv[i]) * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.94f * al),
                        DecoArt.a(DecoArt.mix(DecoArt.EDGE_CRISP, itemCol, 0.35f + 0.65f * hv[i]), (0.65f + 0.35f * hv[i]) * al),
                        0.8f, 0.12f * al);
                DecoArt.prismBar(geo, cx + 2.2f, cy + 5.0f, cy + ROW_H - 5.0f, 1.8f, slot.color(), al);
                DecoArt.hexPod(geo, podCx, podCy, 9.2f, 10.6f, itemCol, hv[i], al);
                float ax = cx + slot.w() - 8.0f + shift;
                float ay = cy + ROW_H * 0.5f;
                int arrowCol = DecoArt.a(DecoArt.mix(DecoArt.INK_MUTED, DecoArt.CYAN, hv[i]), (0.65f + 0.35f * hv[i]) * al);
                geo.line(ax - 3.0f, ay - 3.2f, ax, ay, 1.0f, arrowCol);
                geo.line(ax, ay, ax - 3.0f, ay + 3.2f, 1.0f, arrowCol);
                geo.end();

                // 使用与局内左上角一致的阵营像素标识（或修饰符/物品徽记）作为关联卡片头像
                DecoArt.entryAvatar(c.g(), slot.item(), podCx, podCy, 15.0f, 1.0f, al);

                Component name = RoleUtils.getRoleOrModifierOrItemName(slot.item());
                int maxW = Math.max(20, slot.w() - 44);
                DecoArt.text(c.g(), font, TicketArt.fit(font, name, maxW), cx + 29 + shift * 0.5f, cy + 5,
                        DecoArt.a(DecoArt.mix(DecoArt.INK_BRIGHT, itemCol, 0.18f), al), false);
                Component faction = RoleArchiveCatalog.factionLabel(slot.item());
                String sub = faction.getString().isEmpty()
                        ? RoleArchiveCatalog.safeIdentifierString(slot.item())
                        : faction.getString();
                DecoArt.text(c.g(), font, TicketArt.fit(font, Component.literal(sub), maxW), cx + 29 + shift * 0.5f, cy + 15,
                        DecoArt.a(DecoArt.INK_MUTED, al), false);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int idx = hoveredIndex(vp, (int) mouseX, (int) mouseY, true);
            if (idx >= 0) {
                navigator.accept(cards.get(idx).item());
                return true;
            }
            return false;
        }

        private int hoveredIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY();
            for (int i = 0; i < cards.size(); i++) {
                CardSlot s = cards.get(i);
                if (relX >= s.x() && relX < s.x() + s.w() && relY >= s.y() && relY < s.y() + ROW_H) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 7. 地图规则矩阵 ====================

    private static final class MapSettingsTab implements Tab {
        private static final int ROW_H = 19;

        private record Row(Component label, Component value, int badgeColor) {}

        private final List<Row> rows = new ArrayList<>();
        private final List<Component> bannedLines = new ArrayList<>();
        private int cachedW = -1;
        private List<FormattedCharSequence> wrappedBanned = List.of();
        private int bannedHeaderY;
        private int bannedCardH;
        private int totalH;

        MapSettingsTab(AreasSettings settings) {
            addBool("canJump", settings.canJump);
            addBool("canSwim", settings.canSwim && settings.canSimpleSwim && settings.canUnderWater);
            addBool("canInLava", settings.canInLava);
            addBool("enableOxygenDrowning", settings.enableOxygenDrowning);
            rows.add(new Row(Component.translatable("sre.map_helper.settings.mapStatusBar"),
                    Component.translatableWithFallback("sre.map_helper.settings.mapStatusBar." + settings.mapStatusBar.name(),
                            settings.mapStatusBar.name()), DecoArt.CYAN));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.fallToDeathHeight"),
                    settings.fallToDeathHeight > 0 ? Component.literal(String.valueOf(settings.fallToDeathHeight))
                            : Component.translatable("screen.detail.areas_settings.none"), DecoArt.AMBER));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.gravityModifier"),
                    settings.gravityModifier != 0 ? Component.literal(String.valueOf(settings.gravityModifier))
                            : Component.translatable("screen.detail.areas_settings.none"), DecoArt.AMBER));
            addBool("minigameQuestEnabled", settings.minigameQuestEnabled);
            addBool("meetingEnabled", settings.meetingEnabled);
            addBool("bellMeetingEnabled", settings.meetingEnabled && settings.bellMeetingEnabled);

            if (settings.bannedBlock != null && !settings.bannedBlock.isEmpty()) {
                for (var info : settings.bannedBlock) {
                    var block = MCItemsUtils.getBlockById(info.blockId()).orElse(null);
                    if (block != null) {
                        bannedLines.add(Component.translatable("screen.detail.areas_settings.banned_blocks",
                                block.getName().withStyle(ChatFormatting.AQUA),
                                info.deathTimeForKillers(), info.deathTimeForInnocent()));
                    }
                }
            }
        }

        private void addBool(String key, boolean enabled) {
            rows.add(new Row(Component.translatable("sre.map_helper.settings." + key),
                    Component.translatable("screen.detail.areas_settings." + (enabled ? "yes" : "no")),
                    enabled ? DecoArt.EMERALD : DecoArt.CORAL));
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.map_areas_settings");
        }

        @Override
        public int accentColor() {
            return DecoArt.EMERALD;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            List<FormattedCharSequence> wrapped = new ArrayList<>();
            for (Component c : bannedLines) {
                wrapped.addAll(font.split(c, Math.max(40, width - 22)));
            }
            wrappedBanned = wrapped;
            bannedHeaderY = SECTION_H + 2 + rows.size() * ROW_H + 10;
            bannedCardH = Math.max(22, wrappedBanned.size() * (font.lineHeight + 3) + 12);
            totalH = wrappedBanned.isEmpty() ? bannedHeaderY + 6
                    : bannedHeaderY + SECTION_H + bannedCardH + 12;
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int x = vp.x();
            int w = vp.w();
            int base = vp.baseY();
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w, title(), "SECTOR RULES", accentColor(), c.alpha() * r0);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                int local = SECTION_H + 2 + i * ROW_H;
                float r = c.reveal(local);
                int ry = base + local + rise(r);
                if (!c.visible(ry, ROW_H)) continue;
                float al = c.alpha() * r;
                Component label = TicketArt.fit(font, row.label(), w * 0.6f);
                int vw = Math.min(w / 2, font.width(row.value()) + 14);
                float vx = x + w - vw - 4;

                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPill(geo, x, ry, w, ROW_H - 2, 3.0f,
                        DecoArt.a((i & 1) == 0 ? DecoArt.SLATE_2 : DecoArt.SLATE_1, 0.72f * al),
                        DecoArt.a(DecoArt.SLATE_0, 0.78f * al),
                        DecoArt.a(DecoArt.EDGE_SUBTLE, 0.65f * al),
                        0.6f);
                DecoArt.glassPill(geo, vx, ry + 2, vw, ROW_H - 6, 2.5f,
                        DecoArt.a(DecoArt.mix(DecoArt.SLATE_1, row.badgeColor(), 0.24f), 0.95f * al),
                        DecoArt.a(DecoArt.VOID_0, 0.95f * al),
                        DecoArt.a(row.badgeColor(), 0.8f * al),
                        0.7f);
                geo.end();
                DecoArt.text(c.g(), font, label, x + 8, ry + 5, DecoArt.a(DecoArt.INK_SOFT, al), false);
                DecoArt.centered(c.g(), font, TicketArt.fit(font, row.value(), vw - 6), vx + vw * 0.5f, ry + 4,
                        DecoArt.a(row.badgeColor(), al), false);
            }
            if (!wrappedBanned.isEmpty()) {
                float rb = c.reveal(bannedHeaderY);
                section(c.g(), font, x, base + bannedHeaderY + rise(rb), w,
                        Component.translatable("sre.map_helper.settings.bannedBlock"), "RESTRICTED", DecoArt.CORAL, c.alpha() * rb);
                readingSheet(c, wrappedBanned, x, bannedHeaderY + SECTION_H, w, bannedCardH, font.lineHeight + 3, DecoArt.CORAL);
            }
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 8. Role v2 扩展书页 ====================

    private static final class RoleBookV2Tab implements Tab {
        private static final int PARAGRAPH_GAP = 6;

        private final RoleBookPage page;
        private int cachedW = -1;
        private final List<FormattedCharSequence> lines = new ArrayList<>();
        private final List<Integer> offsets = new ArrayList<>();
        private int cardH;
        private int totalH;

        RoleBookV2Tab(RoleBookPage page) {
            this.page = page;
        }

        @Override
        public Component title() {
            return page.title();
        }

        @Override
        public int accentColor() {
            return DecoArt.CYAN;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            lines.clear();
            offsets.clear();
            int lineH = font.lineHeight + 3;
            int y = 7;
            List<Component> paragraphs = page.paragraphs();
            for (int i = 0; i < paragraphs.size(); i++) {
                for (FormattedCharSequence seq : font.split(paragraphs.get(i), Math.max(40, width - 22))) {
                    lines.add(seq);
                    offsets.add(y);
                    y += lineH;
                }
                if (i + 1 < paragraphs.size()) y += PARAGRAPH_GAP;
            }
            cardH = Math.max(24, y + 7);
            totalH = SECTION_H + cardH + 24;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int x = c.vp().x();
            int w = c.vp().w();
            int base = c.vp().baseY();
            float r0 = c.reveal(0);
            section(c.g(), c.font(), x, base + rise(r0), w, page.title(), "EXTENSION", accentColor(), c.alpha() * r0);

            float rc = c.reveal(SECTION_H);
            int cy = base + SECTION_H + rise(rc);
            if (c.visible(cy, cardH)) {
                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.glassPanel(geo, x, cy, w, cardH, 4.5f, 4.5f,
                        DecoArt.a(DecoArt.SLATE_1, 0.82f * c.alpha() * rc),
                        DecoArt.a(DecoArt.SLATE_0, 0.90f * c.alpha() * rc),
                        DecoArt.a(DecoArt.EDGE_SUBTLE, 0.85f * c.alpha() * rc),
                        0.75f, 0.08f * c.alpha() * rc);
                DecoArt.verticalFade(geo, x + 5.0f, cy + 5.0f, cy + cardH - 5.0f, 1.4f, accentColor(), 0.7f * c.alpha() * rc);
                geo.end();
            }

            int lineH = c.font().lineHeight + 3;
            for (int i = 0; i < lines.size(); i++) {
                int local = SECTION_H + offsets.get(i);
                float r = c.reveal(local);
                int ty = base + local + rise(r);
                if (c.visible(ty, lineH)) {
                    DecoArt.text(c.g(), c.font(), lines.get(i), x + 12, ty, DecoArt.a(DecoArt.INK_BRIGHT, c.alpha() * r), false);
                }
            }
            endMark(c, x + w / 2, SECTION_H + cardH + 10, accentColor());
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 公共装饰 ====================

    private static int rise(float reveal) {
        return Math.round((1.0f - reveal) * 7.0f);
    }

    /** 节标题：四芒星棱镜节点 + 粗体标题 + 冷铂激光渐隐线 + 宽字距遥测代号。 */
    static void section(GuiGraphics g, Font font, int x, int y, int w, Component title, String code, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        Component bold = title.copy().withStyle(ChatFormatting.BOLD);
        int titleW = font.width(bold);
        float codeScale = TicketArt.crispAscii(0.55f);
        float codeW = code == null || code.isEmpty() ? 0.0f : DecoArt.trackedWidth(font, code, codeScale);
        float ruleStart = x + 12 + titleW + 6;
        float ruleEnd = x + w - (codeW > 0 ? codeW + 8 : 2);
        boolean showCode = codeW > 0 && ruleEnd - ruleStart > 10;
        if (!showCode) ruleEnd = x + w - 2;

        GuiGeo geo = GuiGeo.begin(g);
        DecoArt.starMote(geo, x + 4.5f, y + 4.5f, 3.8f, DecoArt.a(accent, alpha));
        DecoArt.laserFade(geo, ruleStart, ruleEnd, y + 4.5f, 0.75f, DecoArt.mix(accent, DecoArt.EDGE_BRIGHT, 0.55f), 0.65f * alpha, true);
        geo.end();
        DecoArt.text(g, font, bold, x + 12, y, DecoArt.a(DecoArt.INK_BRIGHT, alpha), false);
        if (showCode) {
            DecoArt.tracked(g, font, code, x + w - codeW, y + 2, codeScale, DecoArt.a(DecoArt.INK_FAINT, alpha * 1.25f));
        }
    }

    /** 磨砂岩蓝阅览底板 + 左侧冷光导轨 + 逐行错峰浮现正文。 */
    private static void readingSheet(Ctx c, List<FormattedCharSequence> lines, int x, int localTop,
                                     int w, int cardH, int lineH, int accent) {
        int base = c.vp().baseY();
        float rr = c.reveal(localTop);
        int cy = base + localTop + rise(rr);
        if (c.visible(cy, cardH)) {
            float al = c.alpha() * rr;
            GuiGeo geo = GuiGeo.begin(c.g());
            DecoArt.glassPanel(geo, x, cy, w, cardH, 4.5f, 4.5f,
                    DecoArt.a(DecoArt.SLATE_1, 0.80f * al),
                    DecoArt.a(DecoArt.SLATE_0, 0.90f * al),
                    DecoArt.a(DecoArt.EDGE_SUBTLE, 0.85f * al),
                    0.75f, 0.08f * al);
            DecoArt.verticalFade(geo, x + 5.0f, cy + 5.0f, cy + cardH - 5.0f, 1.4f, accent, 0.72f * al);
            geo.end();
        }
        for (int i = 0; i < lines.size(); i++) {
            int local = localTop + 7 + i * lineH;
            float r = c.reveal(local);
            int ty = base + local + rise(r);
            if (c.visible(ty, lineH)) {
                DecoArt.text(c.g(), c.font(), lines.get(i), x + 12, ty, DecoArt.a(DecoArt.INK_BRIGHT, c.alpha() * r), false);
            }
        }
    }

    private static void endMark(Ctx c, int cx, int localY, int accent) {
        float r = c.reveal(localY);
        int y = c.vp().baseY() + localY + rise(r);
        if (!c.visible(y - 4, 8)) return;
        GuiGeo geo = GuiGeo.begin(c.g());
        DecoArt.endMark(geo, cx, y, accent, 0.85f * c.alpha() * r);
        geo.end();
    }

    private static void renderItemTooltipSafely(GuiGraphics g, Font font, Minecraft mc,
                                                @Nullable ItemStack stack, int mouseX, int mouseY, int maxW) {
        if (stack == null || stack.isEmpty() || mc == null) return;
        try {
            TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
            Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
            List<Component> lines = stack.getTooltipLines(ctx, mc.player, flag);
            g.renderTooltip(font, lines, stack.getTooltipImage(), mouseX, mouseY);
        } catch (Exception e) {
            g.renderTooltip(font, font.split(Component.translatable("screen.roleintroduce.error", e.getMessage()),
                    Math.max(120, maxW)), mouseX, mouseY);
        }
    }
}
