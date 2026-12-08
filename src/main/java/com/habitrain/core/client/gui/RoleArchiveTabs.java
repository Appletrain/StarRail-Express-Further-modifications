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
 * 乘员名录右侧「黑漆展柜」中的多页签内容。
 *
 * <p>覆盖简介（使命牌 / 不可随机警示 / 简述 / 标签）、详细介绍、专属商店（餐车菜单式）、
 * 初始行李（行李牌网格）、故事、设定、关联跳转、地图规则账本，以及 {@code habitrain-core}
 * Role v2 扩展书页（{@code REPLACE} 完全接管、{@code MODIFY} 紧随追加）。</p>
 *
 * <p>所有页面通过 {@link Ctx#reveal(int)} 获得按屏幕位置错峰的入场进度：
 * 越靠下的内容越晚浮现，形成自上而下的“金线展开”节奏。</p>
 */
@Environment(EnvType.CLIENT)
final class RoleArchiveTabs {

    static final int SECTION_H = 16;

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

        /** 按内容在视口中的纵向位置错峰浮现（0..1）。 */
        float reveal(int localY) {
            if (lightweight) return 1.0f;
            float onScreen = Math.max(0.0f, localY - vp.scroll());
            float t = (revealMs - onScreen * 0.85f) / 260.0f;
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

    /** 与帧率无关的逐行悬停缓动。 */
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

    static List<Tab> buildFor(Object entry, Consumer<Object> navigator) {
        List<Tab> tabs = new ArrayList<>();
        if (entry == null) return tabs;

        if (entry instanceof AreasSettings settings) {
            tabs.add(new MapSettingsTab(settings));
            return tabs;
        }

        tabs.add(new IntroTab(entry));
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

        String type = RoleArchiveCatalog.objectType(entry);
        String path = RoleArchiveCatalog.objectPath(entry);
        String storyKey = "star.story." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(storyKey)) {
            tabs.add(new NarrativeTab(Component.translatable("screen.roleintroduce.detail.story"),
                    "CHRONICLE", 0xFFF0C66E, storyKey));
        }
        String settingsKey = "star.settings." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(settingsKey)) {
            tabs.add(new NarrativeTab(Component.translatable("screen.roleintroduce.detail.settings"),
                    "SPECIFICATION", 0xFF7FC8E6, settingsKey));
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

    // ==================== 1. 简介：使命牌 + 警示 + 简述 + 标签 ====================

    private static final class IntroTab implements Tab {
        private record Chip(Component text, int x, int y, int w, int h) {}

        private final Object entry;
        private int cachedW = -1;
        private int totalH;
        private List<FormattedCharSequence> goalLines = List.of();
        private List<FormattedCharSequence> warnLines = List.of();
        private List<FormattedCharSequence> summaryLines = List.of();
        private List<Chip> chips = List.of();
        private int goalBoxY, goalBoxH, warnY, warnH, summaryHeaderY, summaryY, flagsHeaderY, endY;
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
            return DecoArt.GOLD_LIGHT;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 3;
            int innerW = Math.max(40, width - 4);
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
            goalLines = font.split(goal, innerW - 24);
            goalBoxY = y;
            goalBoxH = Math.max(22, goalLines.size() * lineH + 12);
            y += goalBoxH + 8;

            if (entry instanceof SRERole role && !role.canBeRandomedDefination()) {
                warnLines = font.split(Component.translatable("screen.roleintroduce.role.cant_be_randomed"), innerW - 28);
                warnY = y;
                warnH = Math.max(18, warnLines.size() * lineH + 8);
                y += warnH + 8;
            } else {
                warnLines = List.of();
                warnH = 0;
            }

            List<FormattedCharSequence> body = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info) {
                body.addAll(font.split(info.getSimpleDescription(), innerW - 12));
            } else if (entry instanceof Item item) {
                Minecraft mc = Minecraft.getInstance();
                try {
                    TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
                    Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
                    for (Component line : item.getDefaultInstance().getTooltipLines(ctx, mc.player, flag)) {
                        body.addAll(font.split(line, innerW - 12));
                    }
                } catch (Exception e) {
                    body.addAll(font.split(Component.translatable("screen.roleintroduce.error", e.getMessage())
                            .withStyle(ChatFormatting.RED), innerW - 12));
                }
            }
            summaryLines = body;
            summaryHeaderY = y;
            y += SECTION_H;
            summaryY = y;
            y += Math.max(1, summaryLines.size()) * lineH + 8;

            List<Chip> out = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info && !info.getFlags().isEmpty()) {
                flagsHeaderY = y;
                y += SECTION_H;
                int cx = 0;
                int cy = y;
                int chipH = 14;
                for (String flag : info.getFlags()) {
                    Component name = FlagUtils.getFlagName(flag);
                    int cw = Math.min(innerW, font.width(name) + 18);
                    if (cx + cw > innerW && cx > 0) {
                        cx = 0;
                        cy += chipH + 4;
                    }
                    out.add(new Chip(name, cx, cy, cw, chipH));
                    cx += cw + 4;
                }
                y = cy + chipH + 8;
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

            // 使命
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w,
                    Component.translatable("screen.habitrain_core.role_archive.goal"), "OBJECTIVE", accent, c.alpha() * r0);

            float rg = c.reveal(goalBoxY);
            int gy = base + goalBoxY + rise(rg);
            if (c.visible(gy, goalBoxH)) {
                float al = c.alpha() * rg;
                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.steppedFill(geo, x, gy, w, goalBoxH, 2.5f,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, accent, 0.16f), 0.96f * al),
                        DecoArt.a(DecoArt.LACQUER_2, 0.96f * al));
                geo.outline(DecoArt.steppedOutline(x, gy, w, goalBoxH, 2.5f), 0.8f, DecoArt.a(DecoArt.GOLD, 0.5f * al));
                geo.rect(x + 5, gy + 5, x + 7, gy + goalBoxH - 5, DecoArt.a(accent, al));
                DecoArt.fan(geo, x + w - 5, gy + goalBoxH - 5, Math.min(14.0f, goalBoxH - 8.0f),
                        Mth.PI, Mth.PI * 1.5f, 5, accent, 0.45f * al);
                geo.end();
                int ty = gy + 7;
                for (FormattedCharSequence line : goalLines) {
                    DecoArt.text(c.g(), font, line, x + 13, ty, DecoArt.a(DecoArt.IVORY, al), false);
                    ty += lineH;
                }
            }

            // 不可随机警示
            if (warnH > 0) {
                float rw = c.reveal(warnY);
                int wy = base + warnY + rise(rw);
                if (c.visible(wy, warnH)) {
                    float al = c.alpha() * rw;
                    GuiGeo geo = GuiGeo.begin(c.g());
                    float[] box = RailArt.chamfer(x, wy, w, warnH, 3.0f);
                    geo.convexV(box, wy, wy + warnH, DecoArt.a(DecoArt.RUBY_DEEP, 0.95f * al),
                            DecoArt.a(DecoArt.mix(DecoArt.RUBY_DEEP, DecoArt.LACQUER_0, 0.4f), 0.95f * al));
                    geo.outline(box, 0.8f, DecoArt.a(DecoArt.RUBY, 0.75f * al));
                    float my = wy + warnH * 0.5f;
                    for (int i = 0; i < 2; i++) {
                        float cx = x + 6 + i * 4;
                        geo.line(cx, my - 3, cx + 3, my, 1.0f, DecoArt.a(DecoArt.RUBY, al));
                        geo.line(cx + 3, my, cx, my + 3, 1.0f, DecoArt.a(DecoArt.RUBY, al));
                    }
                    geo.end();
                    int ty = wy + 5;
                    for (FormattedCharSequence line : warnLines) {
                        DecoArt.text(c.g(), font, line, x + 20, ty, DecoArt.a(0xFFFFC4CA, al), false);
                        ty += lineH;
                    }
                }
            }

            // 简述
            float rs = c.reveal(summaryHeaderY);
            section(c.g(), font, x, base + summaryHeaderY + rise(rs), w,
                    Component.translatable("screen.roleintroduce.detail.simple_description"), "SUMMARY", accent, c.alpha() * rs);
            paragraph(c, summaryLines, x, summaryY, lineH, accent);

            // 标签
            if (flagsHeaderY >= 0 && !chips.isEmpty()) {
                float rf = c.reveal(flagsHeaderY);
                section(c.g(), font, x, base + flagsHeaderY + rise(rf), w,
                        Component.translatable("screen.roleintroduce.detail.flags"), "TAGS", DecoArt.GOLD, c.alpha() * rf);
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
                    float[] pill = RailArt.chamfer(cx, cy, chip.w(), chip.h(), 4.0f);
                    geo.convexV(pill, cy, cy + chip.h(),
                            DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, DecoArt.GOLD, 0.10f * hv[i]), 0.95f * al),
                            DecoArt.a(DecoArt.LACQUER_2, 0.95f * al));
                    geo.outline(pill, 0.7f, DecoArt.a(DecoArt.mix(DecoArt.GOLD_DEEP, DecoArt.GOLD_LIGHT, 0.4f + 0.6f * hv[i]),
                            (0.6f + 0.4f * hv[i]) * al));
                    geo.diamond(cx + 7, cy + chip.h() * 0.5f, 1.8f, 1.8f, DecoArt.a(DecoArt.GOLD_LIGHT, 0.9f * al));
                }
                geo.end();
                for (int i = 0; i < chips.size(); i++) {
                    Chip chip = chips.get(i);
                    float rc = c.reveal(chip.y());
                    int cy = base + chip.y() + rise(rc);
                    if (!c.visible(cy, chip.h())) continue;
                    DecoArt.text(c.g(), font, TicketArt.fit(font, chip.text(), chip.w() - 14), x + chip.x() + 12, cy + 3,
                            DecoArt.a(DecoArt.mix(DecoArt.IVORY_DIM, DecoArt.IVORY, hv[i]), c.alpha() * rc), false);
                }
            }
            endMark(c, x + w / 2, endY);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 2. 详细介绍 ====================

    private static final class DescriptionTab implements Tab {
        private final Object entry;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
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
            return 0xFF8AD4F0;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            lines = font.split(RoleUtils.getRoleOrModifierOrItemDescription(entry), Math.max(40, width - 16));
            totalH = SECTION_H + Math.max(1, lines.size()) * (font.lineHeight + 3) + 26;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 3;
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title(), "DOSSIER",
                    RoleArchiveCatalog.accentColor(entry), c.alpha() * r);
            paragraph(c, lines, c.vp().x(), SECTION_H, lineH, accentColor());
            endMark(c, c.vp().x() + c.vp().w() / 2, SECTION_H + Math.max(1, lines.size()) * lineH + 10);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 3. 专属商店：餐车菜单 ====================

    private static final class ShopTab implements Tab {
        private static final int ROW_H = 26;
        private static final int GAP = 3;

        private final SRERole role;
        private final List<ShopEntry> entries;
        private final Consumer<Object> navigator;
        private final HoverTrack hover = new HoverTrack();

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
            return 0xFFF2C95C;
        }

        @Override
        public void layout(Font font, int width) {
        }

        private int rowTop(int i) {
            return SECTION_H + 2 + i * (ROW_H + GAP);
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            int x = vp.x();
            int w = vp.w();
            int base = vp.baseY();
            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w, title(), "BILL OF FARE", accentColor(), c.alpha() * r0);

            int hovered = hoveredIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
            float[] hv = hover.step(entries.size(), hovered, c.lightweight());

            for (int i = 0; i < entries.size(); i++) {
                float r = c.reveal(rowTop(i));
                int ry = base + rowTop(i) + rise(r);
                if (!c.visible(ry, ROW_H)) continue;
                float al = c.alpha() * r;
                ShopEntry entry = entries.get(i);
                ItemStack stack = entry.stack();
                int price = ShopPriceClientCache.overrideBasePrice(role.getIdentifier(), i, stack, entry.price());
                Component priceComp = Component.translatable("screen.roleintroduce.shop.price", price);
                int pw = Math.min(w / 3, font.width(priceComp) + 14);
                float px = x + w - pw - 4 - hv[i] * 2.0f;
                float py = ry + (ROW_H - 14) * 0.5f;
                Component name = TicketArt.fit(font, stack.getHoverName(), Math.max(20, px - (x + 32) - 10));
                int nameW = font.width(name);

                GuiGeo geo = GuiGeo.begin(c.g());
                geo.rectH(x, ry, x + w, ry + ROW_H,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, accentColor(), 0.10f * hv[i]), (0.55f + 0.35f * hv[i]) * al),
                        DecoArt.a(DecoArt.LACQUER_2, (0.35f + 0.25f * hv[i]) * al));
                DecoArt.goldFade(geo, x, x + w * (0.35f + 0.65f * hv[i]), ry + ROW_H - 0.5f, 0.8f, (0.25f + 0.55f * hv[i]) * al, true);
                // 物品槽
                float[] slot = RailArt.chamfer(x + 4, ry + 3, 20, 20, 3.0f);
                geo.convexV(slot, ry + 3, ry + 23, DecoArt.a(DecoArt.LACQUER_1, al), DecoArt.a(DecoArt.LACQUER_0, al));
                geo.outline(slot, 0.7f, DecoArt.a(hv[i] > 0.3f ? DecoArt.GOLD_LIGHT : DecoArt.GOLD, 0.65f * al));
                // 菜单引导点
                float dotStart = x + 32 + nameW + 5;
                float dotEnd = px - 5;
                for (float dx = dotStart; dx < dotEnd; dx += 3.0f) {
                    geo.rect(dx, ry + 10, dx + 1, ry + 11, DecoArt.a(DecoArt.GOLD, 0.35f * al));
                }
                // 价格铭牌（悬停时金箔填充）
                float[] plaque = RailArt.chamfer(px, py, pw, 14, 3.0f);
                geo.convexV(plaque, py, py + 14,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_2, DecoArt.GOLD_LIGHT, hv[i] * 0.9f), al),
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_1, DecoArt.GOLD, hv[i] * 0.9f), al));
                geo.outline(plaque, 0.8f, DecoArt.a(DecoArt.GOLD_LIGHT, 0.85f * al));
                geo.end();

                if (r > 0.6f) {
                    c.g().renderItem(stack, x + 6, ry + 5);
                }
                DecoArt.text(c.g(), font, name, x + 32, ry + 5, DecoArt.a(DecoArt.IVORY, al), false);
                DecoArt.text(c.g(), font, TicketArt.fit(font,
                                Component.literal(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()), Math.max(20, px - x - 40)),
                        x + 32, ry + 15, DecoArt.a(DecoArt.MUTED, al), false);
                int priceCol = DecoArt.mix(DecoArt.GOLD_LIGHT, DecoArt.LACQUER_0, hv[i]);
                DecoArt.centered(c.g(), font, TicketArt.fit(font, priceComp, pw - 6), px + pw * 0.5f, py + 3,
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
            if (!interactive || !vp.contains(mx, my)) return -1;
            int rel = my - vp.baseY() - SECTION_H - 2;
            if (rel < 0) return -1;
            int idx = rel / (ROW_H + GAP);
            return idx < entries.size() && rel % (ROW_H + GAP) < ROW_H ? idx : -1;
        }

        @Override
        public int contentHeight() {
            return SECTION_H + 8 + entries.size() * (ROW_H + GAP);
        }
    }

    // ==================== 4. 初始行李：行李牌网格 ====================

    private static final class InitialItemsTab implements Tab {
        private static final int TILE_H = 26;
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
            return 0xFF6ED8A8;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            tipLines = font.split(Component.translatable("screen.roleintroduce.detail.initial_item.tip"), Math.max(40, width - 8));
            gridY = SECTION_H + (tipLines.isEmpty() ? 2 : tipLines.size() * (font.lineHeight + 2) + 6);
            cols = Mth.clamp(width / 128, 1, 3);
            tileW = Math.max(40, (width - (cols - 1) * GAP) / cols);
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
            section(c.g(), font, x, base + rise(r0), vp.w(), title(), "LUGGAGE", accentColor(), c.alpha() * r0);
            int ty = base + SECTION_H;
            for (FormattedCharSequence line : tipLines) {
                DecoArt.text(c.g(), font, line, x + 2, ty, DecoArt.a(DecoArt.MUTED, c.alpha() * r0), false);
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
                float lift = hv[i] * 1.5f;

                GuiGeo geo = GuiGeo.begin(c.g());
                float[] tile = RailArt.chamfer(tx, tyy - lift, tileW, TILE_H, 4.0f);
                geo.convexV(tile, tyy - lift, tyy - lift + TILE_H,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, accentColor(), 0.12f * hv[i]), 0.95f * al),
                        DecoArt.a(DecoArt.LACQUER_2, 0.95f * al));
                geo.outline(tile, 0.8f, DecoArt.a(DecoArt.mix(DecoArt.GOLD_DEEP, DecoArt.GOLD_LIGHT, 0.35f + 0.65f * hv[i]),
                        (0.6f + 0.4f * hv[i]) * al));
                // 行李牌穿绳孔
                geo.ring(tx + tileW - 7, tyy - lift + 6, 1.4f, 2.3f, DecoArt.a(DecoArt.GOLD, 0.7f * al));
                geo.rect(tx + 4, tyy - lift + 4, tx + 24, tyy - lift + 22, DecoArt.a(DecoArt.LACQUER_0, 0.8f * al));
                geo.end();
                if (r > 0.6f) {
                    c.g().renderItem(stack, tx + 6, Math.round(tyy - lift) + 5);
                }
                int maxW = Math.max(20, tileW - 40);
                DecoArt.text(c.g(), font, TicketArt.fit(font, stack.getHoverName(), maxW), tx + 28, tyy - lift + 4,
                        DecoArt.a(DecoArt.IVORY, al), false);
                DecoArt.text(c.g(), font, TicketArt.fit(font,
                                Component.literal(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()), maxW),
                        tx + 28, tyy - lift + 14, DecoArt.a(DecoArt.MUTED, al), false);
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
            return gridY + rows * (TILE_H + GAP) + 6;
        }
    }

    // ==================== 5. 故事 / 设定长文 ====================

    private static final class NarrativeTab implements Tab {
        private final Component title;
        private final String code;
        private final int accent;
        private final String langKey;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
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
            lines = font.split(Component.translatable(langKey), Math.max(40, width - 16));
            totalH = SECTION_H + Math.max(1, lines.size()) * (font.lineHeight + 4) + 26;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 4;
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title, code, accent, c.alpha() * r);
            paragraph(c, lines, c.vp().x(), SECTION_H, lineH, accent);
            endMark(c, c.vp().x() + c.vp().w() / 2, SECTION_H + Math.max(1, lines.size()) * lineH + 10);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 6. 关联：宝石连结卡 ====================

    private static final class RelatedTab implements Tab {
        private static final int ROW_H = 24;
        private static final int GAP = 3;

        private record Group(Component title, String code, int color, List<Object> items) {}

        private record Row(Object item, int y, int color, int index) {}

        private final List<Group> groups = new ArrayList<>();
        private final List<Row> rows = new ArrayList<>();
        private final List<int[]> headers = new ArrayList<>();
        private final Consumer<Object> navigator;
        private final HoverTrack hover = new HoverTrack();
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

            addGroup(occ, Component.translatable("screen.roleintroduce.related.occupation"), "CO-SPAWN", 0xFF52D394);
            addGroup(opp, Component.translatable("screen.roleintroduce.related.opposite"), "OPPOSING", 0xFFE84A5E);
            Component otherTitle = (occ.isEmpty() && opp.isEmpty())
                    ? Component.translatable("screen.roleintroduce.related.other.only")
                    : Component.translatable("screen.roleintroduce.related.other");
            addGroup(other, otherTitle, "LINKED", 0xFF5CCBEA);
            addGroup(mods, Component.translatable("screen.roleintroduce.related.modifiers"), "MODIFIERS", 0xFFB88CF2);

            int y = 0;
            for (int gi = 0; gi < groups.size(); gi++) {
                Group group = groups.get(gi);
                headers.add(new int[]{gi, y});
                y += SECTION_H + 2;
                int idx = 1;
                for (Object item : group.items()) {
                    rows.add(new Row(item, y, group.color(), idx++));
                    y += ROW_H + GAP;
                }
                y += 6;
            }
            totalH = y + 4;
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
            return 0xFFD490E0;
        }

        @Override
        public void layout(Font font, int width) {
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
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
            float[] hv = hover.step(rows.size(), hovered, c.lightweight());
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                float r = c.reveal(row.y());
                int ry = base + row.y() + rise(r);
                if (!c.visible(ry, ROW_H)) continue;
                float al = c.alpha() * r;
                int itemCol = RoleArchiveCatalog.accentColor(row.item());
                float shift = hv[i] * 3.0f;

                GuiGeo geo = GuiGeo.begin(c.g());
                geo.rectH(x, ry, x + w, ry + ROW_H,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_3, itemCol, 0.14f + 0.12f * hv[i]), (0.6f + 0.3f * hv[i]) * al),
                        DecoArt.a(DecoArt.LACQUER_2, 0.35f * al));
                geo.rect(x, ry, x + 1.5f, ry + ROW_H, DecoArt.a(row.color(), al));
                DecoArt.goldFade(geo, x, x + w * (0.3f + 0.7f * hv[i]), ry + ROW_H - 0.5f, 0.7f, (0.2f + 0.6f * hv[i]) * al, true);
                DecoArt.jewel(geo, x + 13 + shift, ry + ROW_H * 0.5f, 8.5f, itemCol, hv[i], al);
                float ax = x + w - 9 + shift;
                float ay = ry + ROW_H * 0.5f;
                geo.line(ax - 3, ay - 3.5f, ax, ay, 1.0f, DecoArt.a(DecoArt.GOLD_LIGHT, (0.5f + 0.5f * hv[i]) * al));
                geo.line(ax, ay, ax - 3, ay + 3.5f, 1.0f, DecoArt.a(DecoArt.GOLD_LIGHT, (0.5f + 0.5f * hv[i]) * al));
                geo.end();

                Component name = RoleUtils.getRoleOrModifierOrItemName(row.item());
                String mono = DecoArt.monogram(name.getString());
                DecoArt.text(c.g(), font, mono, x + 13 + shift - font.width(mono) / 2.0f, ry + ROW_H * 0.5f - 4,
                        DecoArt.a(DecoArt.mix(itemCol, DecoArt.IVORY, 0.45f), al), false);
                int maxW = Math.max(20, w - 46);
                DecoArt.text(c.g(), font, TicketArt.fit(font, name, maxW), x + 27 + shift, ry + 3,
                        DecoArt.a(DecoArt.mix(DecoArt.IVORY, itemCol, 0.25f), al), false);
                DecoArt.text(c.g(), font, TicketArt.fit(font, Component.literal(RoleArchiveCatalog.safeIdentifierString(row.item())), maxW),
                        x + 27 + shift, ry + 13, DecoArt.a(DecoArt.MUTED, al), false);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int idx = hoveredIndex(vp, (int) mouseX, (int) mouseY, true);
            if (idx >= 0) {
                navigator.accept(rows.get(idx).item());
                return true;
            }
            return false;
        }

        private int hoveredIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my)) return -1;
            int rel = my - vp.baseY();
            for (int i = 0; i < rows.size(); i++) {
                int top = rows.get(i).y();
                if (rel >= top && rel < top + ROW_H) return i;
            }
            return -1;
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 7. 地图规则账本 ====================

    private static final class MapSettingsTab implements Tab {
        private static final int ROW_H = 18;

        private record Row(Component label, Component value, int badgeColor) {}

        private final List<Row> rows = new ArrayList<>();
        private final List<Component> bannedLines = new ArrayList<>();
        private int cachedW = -1;
        private List<FormattedCharSequence> wrappedBanned = List.of();
        private int bannedHeaderY;
        private int totalH;

        MapSettingsTab(AreasSettings settings) {
            addBool("canJump", settings.canJump);
            addBool("canSwim", settings.canSwim && settings.canSimpleSwim && settings.canUnderWater);
            addBool("canInLava", settings.canInLava);
            addBool("enableOxygenDrowning", settings.enableOxygenDrowning);
            rows.add(new Row(Component.translatable("sre.map_helper.settings.mapStatusBar"),
                    Component.translatableWithFallback("sre.map_helper.settings.mapStatusBar." + settings.mapStatusBar.name(),
                            settings.mapStatusBar.name()), 0xFF5CCBEA));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.fallToDeathHeight"),
                    settings.fallToDeathHeight > 0 ? Component.literal(String.valueOf(settings.fallToDeathHeight))
                            : Component.translatable("screen.detail.areas_settings.none"), DecoArt.GOLD));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.gravityModifier"),
                    settings.gravityModifier != 0 ? Component.literal(String.valueOf(settings.gravityModifier))
                            : Component.translatable("screen.detail.areas_settings.none"), DecoArt.GOLD));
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
                    enabled ? DecoArt.JADE : DecoArt.RUBY));
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.map_areas_settings");
        }

        @Override
        public int accentColor() {
            return DecoArt.JADE;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            List<FormattedCharSequence> wrapped = new ArrayList<>();
            for (Component c : bannedLines) {
                wrapped.addAll(font.split(c, Math.max(40, width - 12)));
            }
            wrappedBanned = wrapped;
            bannedHeaderY = SECTION_H + 2 + rows.size() * ROW_H + 8;
            totalH = wrappedBanned.isEmpty() ? bannedHeaderY + 6
                    : bannedHeaderY + SECTION_H + wrappedBanned.size() * (font.lineHeight + 3) + 8;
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
            section(c.g(), font, x, base + rise(r0), w, title(), "ROUTE MANIFEST", accentColor(), c.alpha() * r0);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                int local = SECTION_H + 2 + i * ROW_H;
                float r = c.reveal(local);
                int ry = base + local + rise(r);
                if (!c.visible(ry, ROW_H)) continue;
                float al = c.alpha() * r;
                Component label = TicketArt.fit(font, row.label(), w * 0.6f);
                int labelW = font.width(label);
                int vw = Math.min(w / 2, font.width(row.value()) + 14);
                float vx = x + w - vw - 2;

                GuiGeo geo = GuiGeo.begin(c.g());
                if ((i & 1) == 0) {
                    geo.rect(x, ry, x + w, ry + ROW_H - 1, DecoArt.a(DecoArt.LACQUER_3, 0.45f * al));
                }
                for (float dx = x + 8 + labelW + 5; dx < vx - 5; dx += 3.0f) {
                    geo.rect(dx, ry + 9, dx + 1, ry + 10, DecoArt.a(DecoArt.GOLD, 0.3f * al));
                }
                float[] pill = RailArt.chamfer(vx, ry + 2, vw, ROW_H - 5, 3.0f);
                geo.convexV(pill, ry + 2, ry + ROW_H - 3,
                        DecoArt.a(DecoArt.mix(DecoArt.LACQUER_2, row.badgeColor(), 0.22f), al),
                        DecoArt.a(DecoArt.LACQUER_1, al));
                geo.outline(pill, 0.7f, DecoArt.a(row.badgeColor(), 0.8f * al));
                geo.end();
                DecoArt.text(c.g(), font, label, x + 6, ry + 5, DecoArt.a(DecoArt.IVORY_DIM, al), false);
                DecoArt.centered(c.g(), font, TicketArt.fit(font, row.value(), vw - 6), vx + vw * 0.5f, ry + 4,
                        DecoArt.a(row.badgeColor(), al), false);
            }
            if (!wrappedBanned.isEmpty()) {
                float rb = c.reveal(bannedHeaderY);
                section(c.g(), font, x, base + bannedHeaderY + rise(rb), w,
                        Component.translatable("sre.map_helper.settings.bannedBlock"), "RESTRICTED", DecoArt.RUBY, c.alpha() * rb);
                paragraph(c, wrappedBanned, x, bannedHeaderY + SECTION_H, font.lineHeight + 3, DecoArt.RUBY);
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
            return 0xFFE6B655;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            lines.clear();
            offsets.clear();
            int lineH = font.lineHeight + 3;
            int y = SECTION_H;
            List<Component> paragraphs = page.paragraphs();
            for (int i = 0; i < paragraphs.size(); i++) {
                for (FormattedCharSequence seq : font.split(paragraphs.get(i), Math.max(40, width - 16))) {
                    lines.add(seq);
                    offsets.add(y);
                    y += lineH;
                }
                if (i + 1 < paragraphs.size()) y += PARAGRAPH_GAP;
            }
            totalH = y + 26;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int x = c.vp().x();
            int base = c.vp().baseY();
            float r0 = c.reveal(0);
            section(c.g(), c.font(), x, base + rise(r0), c.vp().w(), page.title(), "EXTENSION", accentColor(), c.alpha() * r0);
            int lineH = c.font().lineHeight + 3;
            if (!lines.isEmpty()) {
                int top = offsets.get(0);
                int bottom = offsets.get(offsets.size() - 1) + lineH;
                float rr = c.reveal(top);
                GuiGeo geo = GuiGeo.begin(c.g());
                DecoArt.goldVFade(geo, x + 3, base + top - 2, base + bottom, 1.0f, accentColor(), 0.55f * c.alpha() * rr);
                geo.end();
            }
            for (int i = 0; i < lines.size(); i++) {
                int local = offsets.get(i);
                float r = c.reveal(local);
                int ty = base + local + rise(r);
                if (c.visible(ty, lineH)) {
                    DecoArt.text(c.g(), c.font(), lines.get(i), x + 10, ty, DecoArt.a(DecoArt.IVORY, c.alpha() * r), false);
                }
            }
            endMark(c, x + c.vp().w() / 2, totalH - 16);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 公共装饰 ====================

    /** 入场时的上浮位移（像素）。 */
    private static int rise(float reveal) {
        return Math.round((1.0f - reveal) * 8.0f);
    }

    /** 节标题：宝石菱形 + 粗体标题 + 渐隐金线 + 宽字距英文代号。 */
    static void section(GuiGraphics g, Font font, int x, int y, int w, Component title, String code, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        Component bold = title.copy().withStyle(ChatFormatting.BOLD);
        int titleW = font.width(bold);
        float codeScale = TicketArt.crispAscii(0.6f);
        float codeW = code == null || code.isEmpty() ? 0.0f : DecoArt.trackedWidth(font, code, codeScale);
        float ruleStart = x + 12 + titleW + 6;
        float ruleEnd = x + w - (codeW > 0 ? codeW + 8 : 2);
        boolean showCode = codeW > 0 && ruleEnd - ruleStart > 10;
        if (!showCode) ruleEnd = x + w - 2;

        GuiGeo geo = GuiGeo.begin(g);
        geo.diamond(x + 4, y + 4.5f, 3.6f, 3.6f, DecoArt.a(accent, alpha));
        geo.diamond(x + 4, y + 4.5f, 1.4f, 1.4f, DecoArt.a(DecoArt.LACQUER_0, alpha));
        DecoArt.goldFade(geo, ruleStart, ruleEnd, y + 4.5f, 0.8f, 0.75f * alpha, true);
        geo.end();
        DecoArt.text(g, font, bold, x + 12, y, DecoArt.a(DecoArt.IVORY, alpha), false);
        if (showCode) {
            DecoArt.tracked(g, font, code, x + w - codeW, y + 2, codeScale, DecoArt.a(DecoArt.MUTED, alpha));
        }
    }

    /** 带左侧金色竖线的正文段落（逐行错峰浮现）。 */
    private static void paragraph(Ctx c, List<FormattedCharSequence> lines, int x, int localTop, int lineH, int accent) {
        if (lines.isEmpty()) return;
        int base = c.vp().baseY();
        float rr = c.reveal(localTop);
        GuiGeo geo = GuiGeo.begin(c.g());
        DecoArt.goldVFade(geo, x + 3, base + localTop - 2, base + localTop + lines.size() * lineH, 1.0f,
                accent, 0.55f * c.alpha() * rr);
        geo.end();
        for (int i = 0; i < lines.size(); i++) {
            int local = localTop + i * lineH;
            float r = c.reveal(local);
            int ty = base + local + rise(r);
            if (c.visible(ty, lineH)) {
                DecoArt.text(c.g(), c.font(), lines.get(i), x + 10, ty, DecoArt.a(DecoArt.IVORY, c.alpha() * r), false);
            }
        }
    }

    private static void endMark(Ctx c, int cx, int localY) {
        float r = c.reveal(localY);
        int y = c.vp().baseY() + localY + rise(r);
        if (!c.visible(y - 3, 6)) return;
        GuiGeo geo = GuiGeo.begin(c.g());
        DecoArt.endMark(geo, cx, y, 0.8f * c.alpha() * r);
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
