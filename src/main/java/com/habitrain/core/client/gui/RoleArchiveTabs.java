package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.book.RoleBookPage;
import com.habitrain.core.api.role.v3.book.RoleBookView;
import com.habitrain.core.client.role.RoleSnapshotState;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SREAbstractInfoClass;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleRelations;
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
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.init.RoleInitialItems;
import org.agmas.noellesroles.utils.MCItemsUtils;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 午夜卧铺 · 列车长机密乘务卷宗右栏多页签排版系统（象牙档案纸 + 深棕印刷油墨 + 零套娃开放网格）。
 *
 * <p>核心升级：</p>
 * <ul>
 *   <li><b>2 层容器上限</b>：砍去所有灰蓝斜切玻璃内框与发光胶囊，长文直接印在象牙档案纸上；</li>
 *   <li><b>一屏生死战术速查（简介页）</b>：同屏汇聚胜利目标、核心技能简报、2×2 Art Deco 双线装裱配装/核心商品卡、
 *       以及底部联排打孔撕票式补给存根条（窄栏自适应 2×2 双排）；</li>
 *   <li><b>同源撕票补给商店</b>：商店页签复用 {@link TicketArt} / {@link DecoArt} 蓝金撕票存根语言；</li>
 *   <li><b>浅底高对比油墨重映射与原色像素金币</b>：自动将上游为黑底设计的亮黄/亮青/纯白 {@code §} 颜色码重映射为高对比复古钢笔墨色，
 *       同时保持金币位图字形（{@code \uE781}）璀璨金色原貌。</li>
 * </ul>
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

        float reveal(int localY) {
            if (lightweight) return 1.0f;
            float maxOnScreen = Math.max(1.0f, vp.h());
            float settleBoundMs = 210.0f + maxOnScreen * 0.35f;
            if (revealMs >= settleBoundMs) return 1.0f;
            float onScreen = Mth.clamp(localY - vp.scroll(), 0.0f, maxOnScreen);
            float t = (revealMs - onScreen * 0.35f) / 210.0f;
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

        default Component shortBookmarkTitle() {
            return title();
        }

        int accentColor();

        void layout(Font font, int width);

        void render(Ctx c);

        default void renderOverlay(Ctx c) {
        }

        default boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            return false;
        }

        int contentHeight();
    }

    /** 与帧率无关的逐项悬停阻尼。 */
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
                values[i] = lightweight ? target : DecoArt.approach(values[i], target, dt, 18.0f);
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

        tabs.add(new IntroTab(entry, navigator));

        if (entry instanceof SRERole role) {
            Minecraft mc = safeMinecraft();
            if (RoleArchiveCatalog.isLocalPlayerRole(mc, role)) {
                List<SREModifier> myModifiers = RoleArchiveCatalog.collectLocalPlayerModifiers(mc);
                List<RoleArchiveCatalog.CarriedItemEntry> myItems = RoleArchiveCatalog.collectLocalPlayerItems(mc);
                if (!myModifiers.isEmpty() || !myItems.isEmpty()) {
                    tabs.add(new PersonalLoadoutTab(myModifiers, myItems, navigator));
                }
            }
        }

        String type = RoleArchiveCatalog.objectType(entry);
        String path = RoleArchiveCatalog.objectPath(entry);
        String storyKey = "star.story." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(storyKey)) {
            tabs.add(new NarrativeTab(
                    Component.translatable("screen.roleintroduce.detail.story"),
                    Component.translatable("screen.habitrain_core.role_archive.bookmark_story"),
                    "CHRONICLE", 0xFF6B3268, storyKey));
        }
        String settingsKey = "star.settings." + type + "." + path;
        if (!path.isEmpty() && Language.getInstance().has(settingsKey)) {
            tabs.add(new NarrativeTab(
                    Component.translatable("screen.roleintroduce.detail.settings"),
                    Component.translatable("screen.habitrain_core.role_archive.bookmark_settings"),
                    "REGULATION", 0xFF234B78, settingsKey));
        }

        tabs.add(new DescriptionTab(entry));

        if (entry instanceof SRERole role) {
            List<ShopEntry> shopEntries = LimitedInventoryScreen.getRoleShopEntries(role);
            if (shopEntries != null && !shopEntries.isEmpty()) {
                tabs.add(new ShopTab(role, shopEntries, navigator));
            }
            List<ItemStack> initialItems = safeInitialItems(role);
            if (!initialItems.isEmpty()) {
                tabs.add(new InitialItemsTab(initialItems, navigator));
            }
        }

        if (entry instanceof SREAbstractInfoClass info) {
            RelatedTab related = new RelatedTab(info, navigator);
            if (!related.isEmpty()) {
                tabs.add(related);
            }
        }

        if (entry instanceof SRERole role && role.identifier() != null) {
            RoleBookView book = RoleSnapshotState.INSTANCE.resolveBook(role.identifier());
            if (book.replaceAll() || !book.isEmpty()) {
                if (book.replaceAll()) {
                    tabs.clear();
                }
                for (RoleBookPage page : book.pages()) {
                    tabs.add(new ManagedRoleBookTab(page));
                }
            }
        }
        return tabs;
    }

    private static List<ItemStack> safeInitialItems(SRERole role) {
        try {
            List<ItemStack> list = RoleInitialItems.getInitialItemsForRole(role);
            return list != null ? list : List.of();
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private static Component localizedIssuedItemSubtitle(ItemStack stack, @Nullable Minecraft mc) {
        Component base = Component.translatable("screen.habitrain_core.role_archive.gear_initial");
        if (mc != null && mc.options != null && mc.options.advancedItemTooltips && stack != null && !stack.isEmpty()) {
            String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            return Component.literal(base.getString() + " \u00B7 " + path);
        }
        return base;
    }

    // ==================== 1. 简介页：一屏战术速查 + 2x2 Art Deco 道具装裱卡 + 底部联排撕票存根 ====================

    private static final class IntroTab implements Tab {
        private static final int COUPON_ROW_H = 22;
        private static final int COUPON_ROW_GAP = 4;

        private record GearCard(ItemStack stack, Component subtitle, @Nullable Component priceBadge,
                                boolean richBadge, Object jumpTarget) {}
        private record TraitTag(Component text, int x, int y, int w, int h) {}

        private final Object entry;
        private final Consumer<Object> navigator;
        private final List<GearCard> gearCards = new ArrayList<>();
        private final List<DecoArt.CouponStub> couponStubs = new ArrayList<>();
        private final HoverTrack gearHover = new HoverTrack();

        private int cachedW = -1;
        private int totalH;
        private List<FormattedCharSequence> goalLines = List.of();
        private List<FormattedCharSequence> summaryLines = List.of();
        private List<TraitTag> traits = List.of();

        private int goalBoxY, goalBoxH;
        private int summaryHeaderY, summaryBodyY, summaryBodyH;
        private int gearHeaderY, gearGridY, gearCols = 2, gearCardW = 100, gearCardH = 56, gearGridH;
        private int couponY, couponH, couponCols = 4, couponRows = 1;
        private int traitsHeaderY;

        IntroTab(Object entry, Consumer<Object> navigator) {
            this.entry = entry;
            this.navigator = navigator;
            collectTacticalGear();
        }

        private void collectTacticalGear() {
            gearCards.clear();
            couponStubs.clear();
            if (entry instanceof SRERole role) {
                List<ItemStack> init = safeInitialItems(role);
                for (ItemStack st : init) {
                    if (st == null || st.isEmpty()) continue;
                    if (gearCards.size() < 4) {
                        gearCards.add(new GearCard(st.copy(),
                                Component.translatable("screen.habitrain_core.role_archive.gear_initial"),
                                st.getCount() > 1 ? Component.literal("x" + st.getCount()) : null,
                                false,
                                st.getItem()));
                    }
                    if (couponStubs.size() < 4) {
                        couponStubs.add(new DecoArt.CouponStub(st.copy(),
                                String.format(Locale.ROOT, "INIT-%02d", couponStubs.size() + 1),
                                Component.translatable("screen.habitrain_core.role_archive.coupon_issued"),
                                false,
                                st.getItem()));
                    }
                }
                List<ShopEntry> shop = LimitedInventoryScreen.getRoleShopEntries(role);
                if (shop != null) {
                    for (int i = 0; i < shop.size(); i++) {
                        ShopEntry se = shop.get(i);
                        if (se == null || se.stack() == null || se.stack().isEmpty()) continue;
                        ItemStack st = se.stack();
                        int price = ShopPriceClientCache.overrideBasePrice(role.getIdentifier(), i, st, se.price());
                        if (gearCards.size() < 4) {
                            gearCards.add(new GearCard(st.copy(),
                                    Component.translatable("screen.habitrain_core.role_archive.shop_slot", i + 1),
                                    DecoArt.priceWithGoldCoin(price, 0x94241C),
                                    true,
                                    st.getItem()));
                        }
                        if (couponStubs.size() < 4) {
                            couponStubs.add(new DecoArt.CouponStub(st.copy(),
                                    String.format(Locale.ROOT, "SUP-%02d", i + 1),
                                    DecoArt.priceWithGoldCoin(price, DecoArt.PAPER_INK_TITLE),
                                    true,
                                    st.getItem()));
                        }
                    }
                }
                if (gearCards.isEmpty()) {
                    ItemStack sig = RoleArchiveCatalog.signatureItemFor(role);
                    if (!sig.isEmpty()) {
                        gearCards.add(new GearCard(sig,
                                Component.translatable("screen.habitrain_core.role_archive.gear_emblem"),
                                null, false, sig.getItem()));
                    }
                }
            } else if (entry instanceof RoleArchiveCatalog.CarriedItemEntry carried) {
                ItemStack st = carried.stack();
                Component sub = Component.translatable(carried.fromDeathSnapshot()
                        ? "screen.habitrain_core.role_archive.item_before_death"
                        : "screen.habitrain_core.role_archive.item_carried");
                Component countBadge = st.getCount() > 1 ? Component.literal("x" + st.getCount()) : null;
                gearCards.add(new GearCard(st, sub, countBadge, false, null));
            } else if (entry instanceof Item item) {
                ItemStack st = item.getDefaultInstance();
                Minecraft mc = safeMinecraft();
                Component sub = (mc != null && mc.options != null && mc.options.advancedItemTooltips)
                        ? Component.literal(BuiltInRegistries.ITEM.getKey(item).toString())
                        : RoleArchiveCatalog.factionLabel(item);
                gearCards.add(new GearCard(st, sub, null, false, null));
            }
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.intro");
        }

        @Override
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_intro");
        }

        @Override
        public int accentColor() {
            return RoleArchiveCatalog.waxColorOnPaper(entry);
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 4;
            int innerW = Math.max(40, width - 2);
            int y = 0;

            Component rawGoal;
            if (entry instanceof SRERole role) {
                rawGoal = role.getGoal();
            } else if (entry instanceof RoleArchiveCatalog.CarriedItemEntry carried) {
                rawGoal = carried.displayName();
            } else if (entry instanceof Item item) {
                rawGoal = item.getDescription();
            } else if (entry instanceof SREModifier mod) {
                rawGoal = mod.getName();
            } else {
                rawGoal = Component.empty();
            }
            Component inkGoal = editorialInk(rawGoal, DecoArt.PAPER_INK_TITLE);
            y += SECTION_H + 2;
            goalLines = font.split(inkGoal, Math.max(24, innerW - 20));
            goalBoxY = y;
            goalBoxH = Math.max(22, goalLines.size() * lineH + 10);
            y += goalBoxH + 10;

            if (!gearCards.isEmpty()) {
                gearHeaderY = y;
                y += SECTION_H + 2;
                gearGridY = y;
                gearCols = (innerW >= 176 && gearCards.size() >= 2) ? 2 : 1;
                int gap = 6;
                gearCardW = Math.max(64, (innerW - (gearCols - 1) * gap) / gearCols);
                // Balanced editorial specimen-card aspect ratio (prevents excessively tall empty boxes on wide desktop panels)
                gearCardH = Mth.clamp(Math.round(gearCardW * 0.34f + 16.0f), 52, 64);
                int rows = (gearCards.size() + gearCols - 1) / gearCols;
                gearGridH = rows * gearCardH + Math.max(0, rows - 1) * gap;
                y += gearGridH + 6;

                if (!couponStubs.isEmpty()) {
                    couponY = y;
                    couponCols = width < 212 ? 2 : 4;
                    int shownStubs = Math.min(4, couponStubs.size());
                    couponRows = (couponCols == 2 && shownStubs > 2) ? 2 : 1;
                    couponH = couponRows * COUPON_ROW_H + Math.max(0, couponRows - 1) * COUPON_ROW_GAP;
                    y += couponH + 10;
                } else {
                    couponH = 0;
                    couponRows = 0;
                }
            } else {
                gearHeaderY = -1;
                gearGridH = 0;
                couponH = 0;
                couponRows = 0;
            }

            List<FormattedCharSequence> body = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info) {
                Component simple = info.getSimpleDescription();
                if (simple != null && !simple.getString().isBlank()) {
                    body.addAll(font.split(editorialInk(simple, DecoArt.PAPER_INK_BODY),
                            Math.max(24, innerW - 8)));
                }
            } else if (entry instanceof RoleArchiveCatalog.CarriedItemEntry carried) {
                appendStackTooltipLines(body, carried.stack(), font, Math.max(24, innerW - 8));
            } else if (entry instanceof Item item) {
                appendStackTooltipLines(body, item.getDefaultInstance(), font, Math.max(24, innerW - 8));
            }
            summaryLines = body;
            if (!summaryLines.isEmpty()) {
                summaryHeaderY = y;
                y += SECTION_H;
                summaryBodyY = y;
                summaryBodyH = summaryLines.size() * lineH + 3;
                y += summaryBodyH + 6;
            } else {
                summaryHeaderY = -1;
                summaryBodyH = 0;
            }

            List<TraitTag> out = new ArrayList<>();
            if (entry instanceof SREAbstractInfoClass info && !info.getFlags().isEmpty()) {
                int headerCandidateY = y;
                int cx = 0;
                int cy = y + SECTION_H;
                int tagH = 14;
                for (String flag : info.getFlags()) {
                    Component resolved = RoleArchiveCatalog.resolveDisplayFlagName(flag);
                    if (resolved == null) continue;
                    Component name = editorialInk(resolved, DecoArt.PAPER_INK_SEPIA);
                    int cw = Math.min(innerW, font.width(name) + 14);
                    if (cx + cw > innerW && cx > 0) {
                        cx = 0;
                        cy += tagH + 4;
                    }
                    out.add(new TraitTag(name, cx, cy, cw, tagH));
                    cx += cw + 5;
                }
                if (!out.isEmpty()) {
                    traitsHeaderY = headerCandidateY;
                    y = cy + tagH + 8;
                } else {
                    traitsHeaderY = -1;
                }
            } else {
                traitsHeaderY = -1;
            }
            traits = out;
            totalH = y + 4;
        }

        private int gearCardX(int i) {
            return (i % gearCols) * (gearCardW + 6);
        }

        private int gearCardY(int i) {
            return gearGridY + (i / gearCols) * (gearCardH + 6);
        }

        @Override
        public void render(Ctx c) {
            Font font = c.font();
            Viewport vp = c.vp();
            layout(font, vp.w());
            int lineH = font.lineHeight + 4;
            int x = vp.x();
            int w = vp.w();
            int base = vp.baseY();
            int wax = accentColor();

            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w,
                    Component.translatable("screen.habitrain_core.role_archive.goal"), "DIRECTIVE", wax, c.alpha() * r0);

            float rg = c.reveal(goalBoxY);
            int gy = base + goalBoxY + rise(rg);
            if (c.visible(gy, goalBoxH)) {
                float al = c.alpha() * rg;
                float dark = ArchiveMaterial.lampDarkness();
                float fluo = ArchiveMaterial.fluorescenceStrength();
                int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
                int boxTint = dark > 0.004f ? DecoArt.mix(DecoArt.PAPER_TINT, 0xFFB8CCE6, dark * 0.85f) : DecoArt.PAPER_TINT;
                float tintPeakA = (0.56f - 0.34f * dark) * al;
                int barCol = fluo > 0.004f ? DecoArt.mix(wax, fluoRgb, fluo * 0.52f) : wax;
                GuiGeo geo = GuiGeo.begin(c.g());
                geo.rectH(x + 3.5f, gy + 0.5f, x + w - 4.0f, gy + goalBoxH - 0.5f,
                        DecoArt.a(boxTint, tintPeakA),
                        DecoArt.a(boxTint, 0.03f * al));
                float cyMid = gy + goalBoxH * 0.5f;
                int waxTop = DecoArt.a(barCol, 0.14f * al);
                int waxPeak = DecoArt.a(barCol, 0.92f * al);
                geo.quad(x + 1.8f, gy + 1.5f, waxTop, x + 3.0f, cyMid, waxPeak,
                        x + 1.8f, cyMid, waxPeak, x + 1.2f, gy + 1.5f, waxTop);
                geo.quad(x + 1.8f, cyMid, waxPeak, x + 3.0f, cyMid, waxPeak,
                        x + 1.8f, gy + goalBoxH - 1.5f, waxTop, x + 1.2f, gy + goalBoxH - 1.5f, waxTop);
                geo.diamond(x + 2.1f, cyMid, 1.8f, 1.8f, DecoArt.a(barCol, 0.94f * al));
                DecoArt.taperedHorizQuad(geo, x + 5.0f, x + Math.min(w - 8.0f, w * 0.72f), gy + goalBoxH,
                        0.28f, DecoArt.paperRuleCol(), 0.40f * al);
                geo.end();
                if (fluo > 0.004f) {
                    GuiGeo dGlow = GuiGeo.glow(c.g());
                    dGlow.softGlow(x + 2.1f, cyMid, 5.2f, Math.max(6.0f, goalBoxH * 0.44f),
                            fluoRgb, Math.min(255, Math.round(28.0f * fluo * al)));
                    dGlow.end();
                }
                int ty = gy + 6;
                int goalInk = DecoArt.paperInkTitle();
                for (FormattedCharSequence line : goalLines) {
                    DecoArt.text(c.g(), font, line, x + 10, ty, DecoArt.a(goalInk, al), false);
                    ty += lineH;
                }
            }

            if (summaryHeaderY >= 0 && !summaryLines.isEmpty()) {
                float rs = c.reveal(summaryHeaderY);
                section(c.g(), font, x, base + summaryHeaderY + rise(rs), w,
                        Component.translatable("screen.roleintroduce.detail.simple_description"), "TACTICAL BRIEF", wax, c.alpha() * rs);
                openPaperText(c, summaryLines, x + 3, summaryBodyY, lineH, DecoArt.PAPER_INK_BODY);
            }

            if (gearHeaderY >= 0 && !gearCards.isEmpty()) {
                float rk = c.reveal(gearHeaderY);
                section(c.g(), font, x, base + gearHeaderY + rise(rk), w,
                        Component.translatable("screen.habitrain_core.role_archive.tactical_gear"), "LOADOUT & COUPONS", wax, c.alpha() * rk);

                int hovGear = hoveredGearIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
                float[] hv = gearHover.step(gearCards.size(), hovGear, c.lightweight());
                for (int i = 0; i < gearCards.size(); i++) {
                    GearCard gc = gearCards.get(i);
                    int ly = gearCardY(i);
                    float rc = c.reveal(ly);
                    int cy = base + ly + rise(rc);
                    if (!c.visible(cy, gearCardH)) continue;
                    DecoArt.drawArtDecoItemCard(c.g(), font, gc.stack(), gc.subtitle(), gc.priceBadge(), gc.richBadge(),
                            x + gearCardX(i), cy, gearCardW, gearCardH, hv[i], rc, c.alpha() * rc, c.lightweight());
                }

                if (couponH > 0 && !couponStubs.isEmpty()) {
                    int hovStub = hoveredCouponIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
                    for (int row = 0; row < couponRows; row++) {
                        int localRowY = couponY + row * (COUPON_ROW_H + COUPON_ROW_GAP);
                        float rcp = c.reveal(localRowY);
                        int cpy = base + localRowY + rise(rcp);
                        if (c.visible(cpy, COUPON_ROW_H)) {
                            DecoArt.drawPerforatedCouponStrip(c.g(), font, couponStubs,
                                    row * couponCols, couponCols, x, cpy, w, COUPON_ROW_H,
                                    hovStub, c.alpha() * rcp, c.lightweight());
                        }
                    }
                }
            }

            if (traitsHeaderY >= 0 && !traits.isEmpty()) {
                float rf = c.reveal(traitsHeaderY);
                section(c.g(), font, x, base + traitsHeaderY + rise(rf), w,
                        Component.translatable("screen.roleintroduce.detail.flags"), "TRAITS", wax, c.alpha() * rf);
                float dark = ArchiveMaterial.lampDarkness();
                float fluo = ArchiveMaterial.fluorescenceStrength();
                int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
                GuiGeo geo = GuiGeo.begin(c.g());
                for (TraitTag tag : traits) {
                    float rc = c.reveal(tag.y());
                    int cy = base + tag.y() + rise(rc);
                    if (!c.visible(cy, tag.h())) continue;
                    float al = c.alpha() * rc;
                    int cx = x + tag.x();
                    int cardTop = DecoArt.PAPER_CARD_TOP;
                    int cardBot = DecoArt.PAPER_CARD_BOT;
                    int ruleCol = DecoArt.paperRuleCol();
                    int pipCol = fluo > 0.004f ? DecoArt.mix(wax, fluoRgb, fluo * 0.50f) : wax;
                    if (dark > 0.004f) {
                        float moon = Mth.clamp(ArchiveMaterial.evalMoonlightLocal(cx + tag.w() * 0.5f, cy + tag.h() * 0.5f), 0.0f, 1.0f);
                        cardTop = DecoArt.mix(cardTop, DecoArt.mix(0xFF889BB9, 0xFFE6EFFB, moon), dark * 0.85f);
                        cardBot = DecoArt.mix(cardBot, DecoArt.mix(0xFF778AA8, 0xFFD6E3F4, moon), dark * 0.85f);
                    }
                    DecoArt.softChamferBox(geo, cx, cy, tag.w(), tag.h(), 2.6f,
                            DecoArt.a(cardTop, 0.84f * al),
                            DecoArt.a(cardBot, 0.78f * al),
                            DecoArt.a(ruleCol, 0.68f * al), al);
                    geo.diamond(cx + 5.0f, cy + tag.h() * 0.5f, 1.35f, 1.35f, DecoArt.a(pipCol, 0.86f * al));
                }
                geo.end();
                for (TraitTag tag : traits) {
                    float rc = c.reveal(tag.y());
                    int cy = base + tag.y() + rise(rc);
                    if (!c.visible(cy, tag.h())) continue;
                    DecoArt.text(c.g(), font, TicketArt.fit(font, tag.text(), tag.w() - 12),
                            x + tag.x() + 9, cy + 3, DecoArt.a(DecoArt.paperInkSepia(), c.alpha() * rc), false);
                }
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int gIdx = hoveredGearIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (gIdx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), gearCards.get(gIdx).stack(),
                        c.mouseX(), c.mouseY(), c.vp().w());
                return;
            }
            int cIdx = hoveredCouponIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (cIdx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), couponStubs.get(cIdx).stack(),
                        c.mouseX(), c.mouseY(), c.vp().w());
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int gIdx = hoveredGearIndex(vp, (int) mouseX, (int) mouseY, true);
            if (gIdx >= 0 && gearCards.get(gIdx).jumpTarget() != null) {
                navigator.accept(gearCards.get(gIdx).jumpTarget());
                return true;
            }
            int cIdx = hoveredCouponIndex(vp, (int) mouseX, (int) mouseY, true);
            if (cIdx >= 0 && couponStubs.get(cIdx).jumpTarget() != null) {
                navigator.accept(couponStubs.get(cIdx).jumpTarget());
                return true;
            }
            return false;
        }

        private int hoveredGearIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0 || gearCards.isEmpty()) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY();
            for (int i = 0; i < gearCards.size(); i++) {
                int gx = gearCardX(i);
                int gy = gearCardY(i);
                if (relX >= gx && relX < gx + gearCardW && relY >= gy && relY < gy + gearCardH) {
                    return i;
                }
            }
            return -1;
        }

        private int hoveredCouponIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0 || couponH <= 0 || couponStubs.isEmpty()) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY() - couponY;
            if (relX < 0 || relX >= vp.w() || relY < 0 || relY >= couponH) return -1;
            int strideY = COUPON_ROW_H + COUPON_ROW_GAP;
            int row = relY / strideY;
            if (row >= couponRows || relY % strideY >= COUPON_ROW_H) return -1;
            int col = Math.min(couponCols - 1, (int) (relX / (vp.w() / (float) couponCols)));
            int idx = row * couponCols + col;
            return idx >= 0 && idx < Math.min(4, couponStubs.size()) ? idx : -1;
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 2. 详细介绍：开放式深棕油墨档案正文 ====================

    private static final class DescriptionTab implements Tab {
        private final Object entry;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
        private int bodyH;
        private int totalH;

        DescriptionTab(Object entry) {
            this.entry = entry;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.description");
        }

        @Override
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_description");
        }

        @Override
        public int accentColor() {
            return RoleArchiveCatalog.waxColorOnPaper(entry);
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 4;
            int wrapW = Math.max(40, width - 10);
            if (entry instanceof RoleArchiveCatalog.CarriedItemEntry carried) {
                Component raw = RoleUtils.getRoleOrModifierOrItemDescription(carried.item());
                String rawStr = raw != null ? raw.getString().trim() : "";
                boolean hasDedicatedDesc = !rawStr.isEmpty()
                        && !rawStr.startsWith("info.screen.")
                        && !rawStr.startsWith("item.")
                        && !rawStr.startsWith("block.");
                if (hasDedicatedDesc) {
                    lines = font.split(editorialInk(raw, DecoArt.PAPER_INK_BODY), wrapW);
                } else {
                    List<FormattedCharSequence> fallback = new ArrayList<>();
                    appendStackTooltipLines(fallback, carried.stack(), font, wrapW);
                    lines = fallback.isEmpty()
                            ? font.split(editorialInk(carried.displayName(), DecoArt.PAPER_INK_BODY), wrapW)
                            : fallback;
                }
            } else {
                Component raw = RoleUtils.getRoleOrModifierOrItemDescription(entry);
                lines = font.split(editorialInk(raw, DecoArt.PAPER_INK_BODY), wrapW);
            }
            bodyH = Math.max(20, Math.max(1, lines.size()) * lineH + 4);
            totalH = SECTION_H + bodyH + 6;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 4;
            int wax = accentColor();
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title(), "DOSSIER RECORD",
                    wax, c.alpha() * r);
            openPaperText(c, lines, c.vp().x() + 4, SECTION_H + 2, lineH, DecoArt.PAPER_INK_BODY);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 3. 专属商店：与局内车票商店同源的蓝金撕票补给单 ====================

    private static final class ShopTab implements Tab {
        private static final int CARD_H = 29;
        private static final int GAP = 5;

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
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_shop");
        }

        @Override
        public int accentColor() {
            return 0xFF243D78;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            cols = width >= 290 && entries.size() >= 2 ? 2 : 1;
            cardW = Math.max(64, (width - (cols - 1) * GAP) / cols);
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
            section(c.g(), font, x, base + rise(r0), vp.w(), title(), "ORDNANCE & RATION TICKETS",
                    accentColor(), c.alpha() * r0);

            int hovered = hoveredIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
            float[] hv = hover.step(entries.size(), hovered, c.lightweight());

            for (int i = 0; i < entries.size(); i++) {
                int localY = cardY(i);
                float r = c.reveal(localY);
                int cx = x + cardX(i);
                int cy = base + localY + rise(r);
                if (!c.visible(cy, CARD_H)) continue;
                ShopEntry entry = entries.get(i);
                ItemStack stack = entry.stack();
                int price = ShopPriceClientCache.overrideBasePrice(role.getIdentifier(), i, stack, entry.price());
                Component priceComp = DecoArt.priceWithGoldCoin(price, 0x94241C);
                DecoArt.drawSupplyTearTicket(c.g(), font, stack, i, priceComp, cx, cy, cardW, CARD_H,
                        hv[i], r, c.alpha() * r, c.lightweight());
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int idx = hoveredIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (idx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), entries.get(idx).stack(),
                        c.mouseX(), c.mouseY(), c.vp().w());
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

    // ==================== 4. 初始物品：Art Deco 双线回纹装裱道具网格 ====================

    private static final class InitialItemsTab implements Tab {
        private static final int TILE_H = 34;
        private static final int GAP = 6;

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
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_initial_item");
        }

        @Override
        public int accentColor() {
            return 0xFF215E46;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            Component tip = editorialInk(Component.translatable("screen.roleintroduce.detail.initial_item.tip"),
                    DecoArt.PAPER_INK_SEPIA);
            tipLines = font.split(tip, Math.max(40, width - 8));
            gridY = SECTION_H + (tipLines.isEmpty() ? 2 : tipLines.size() * (font.lineHeight + 2) + 6);
            cols = width >= 190 && entries.size() >= 2 ? 2 : 1;
            tileW = Math.max(60, (width - (cols - 1) * GAP) / cols);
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
            section(c.g(), font, x, base + rise(r0), vp.w(), title(), "ISSUED BAGGAGE", accentColor(), c.alpha() * r0);
            int ty = base + SECTION_H;
            for (FormattedCharSequence line : tipLines) {
                DecoArt.text(c.g(), font, line, x + 3, ty, DecoArt.a(DecoArt.PAPER_INK_MUTED, c.alpha() * r0), false);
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
                Component sub = localizedIssuedItemSubtitle(stack, c.mc());
                Component countBadge = stack.getCount() > 1 ? Component.literal("x" + stack.getCount()) : null;
                DecoArt.drawArtDecoItemCard(c.g(), font, stack, sub, countBadge, false,
                        tx, tyy, tileW, TILE_H, hv[i], r, c.alpha() * r, c.lightweight());
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int idx = hoveredIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (idx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), entries.get(idx),
                        c.mouseX(), c.mouseY(), c.vp().w());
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

    // ==================== 5. 故事 / 设定长文：开放式书籍纸墨排版 ====================

    private static final class NarrativeTab implements Tab {
        private final Component title;
        private final Component shortTitle;
        private final String code;
        private final int accent;
        private final String langKey;
        private int cachedW = -1;
        private List<FormattedCharSequence> lines = List.of();
        private int bodyH;
        private int totalH;

        NarrativeTab(Component title, Component shortTitle, String code, int accent, String langKey) {
            this.title = title;
            this.shortTitle = shortTitle;
            this.code = code;
            this.accent = accent;
            this.langKey = langKey;
        }

        @Override
        public Component title() {
            return title;
        }

        @Override
        public Component shortBookmarkTitle() {
            return shortTitle;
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
            lines = font.split(editorialInk(Component.translatable(langKey), DecoArt.PAPER_INK_BODY),
                    Math.max(40, width - 10));
            bodyH = Math.max(20, Math.max(1, lines.size()) * lineH + 4);
            totalH = SECTION_H + bodyH + 6;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int lineH = c.font().lineHeight + 4;
            float r = c.reveal(0);
            section(c.g(), c.font(), c.vp().x(), c.vp().baseY() + rise(r), c.vp().w(), title, code, accent, c.alpha() * r);
            openPaperText(c, lines, c.vp().x() + 4, SECTION_H + 2, lineH, DecoArt.PAPER_INK_BODY);
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 6. 关联内容：平铺式微型防伪打孔关联车票 ====================

    private static final class RelatedTab implements Tab {
        private static final int ROW_H = 30;
        private static final int GAP = 5;

        private record Group(Component title, String code, int color, List<Object> items) {}
        private record CardSlot(Object item, int index, int x, int y, int w) {}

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
                other.addAll(RoleRelations.capture(role).occupiedBy());
                if (role.getOpposingRoles() != null) opp.addAll(role.getOpposingRoles());
            }
            if (info.getRelatedRoles() != null) other.addAll(info.getRelatedRoles());
            if (info.getRelatedModifiers() != null) mods.addAll(info.getRelatedModifiers());

            addGroup(occ, Component.translatable("screen.roleintroduce.related.occupation"), "CO-SPAWN", 0xFF215E46);
            addGroup(opp, Component.translatable("screen.roleintroduce.related.opposite"), "ADVERSARY", 0xFF8E202C);
            Component otherTitle = (occ.isEmpty() && opp.isEmpty())
                    ? Component.translatable("screen.roleintroduce.related.other.only")
                    : Component.translatable("screen.roleintroduce.related.other");
            addGroup(other, otherTitle, "CROSS-REF", 0xFF234B78);
            addGroup(mods, Component.translatable("screen.roleintroduce.related.modifiers"), "MODIFIERS", 0xFF6B3268);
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
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_related");
        }

        @Override
        public int accentColor() {
            return 0xFF6B3268;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            cards.clear();
            headers.clear();
            int cols = width >= 280 ? 2 : 1;
            int cardW = Math.max(64, (width - (cols - 1) * GAP) / cols);
            int y = 0;
            for (int gi = 0; gi < groups.size(); gi++) {
                Group group = groups.get(gi);
                headers.add(new int[]{gi, y});
                y += SECTION_H + 2;
                List<Object> items = group.items();
                for (int i = 0; i < items.size(); i++) {
                    int col = i % cols;
                    int row = i / cols;
                    cards.add(new CardSlot(items.get(i), i, col * (cardW + GAP), y + row * (ROW_H + GAP), cardW));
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
                // Pass stackedCascade = false so flat grid tickets center text cleanly without colliding with top border!
                DecoArt.drawRosterTicket(c.g(), font, slot.item(), slot.index(),
                        cx, cy, slot.w(), ROW_H, false, hv[i], 0.0f, c.alpha() * r, c.lightweight(), false);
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

    // ==================== 7. 地图规则台账表 ====================

    private static final class MapSettingsTab implements Tab {
        private static final int ROW_H = 18;

        private record Row(Component label, Component value, int inkColor) {}

        private final List<Row> rows = new ArrayList<>();
        private final List<Component> bannedLines = new ArrayList<>();
        private int cachedW = -1;
        private List<FormattedCharSequence> wrappedBanned = List.of();
        private int bannedHeaderY;
        private int bannedBodyH;
        private int totalH;

        MapSettingsTab(AreasSettings settings) {
            addBool("canJump", settings.canJump);
            addBool("canSwim", settings.canSwim && settings.canSimpleSwim && settings.canUnderWater);
            addBool("canInLava", settings.canInLava);
            addBool("enableOxygenDrowning", settings.enableOxygenDrowning);
            rows.add(new Row(Component.translatable("sre.map_helper.settings.mapStatusBar"),
                    Component.translatableWithFallback("sre.map_helper.settings.mapStatusBar." + settings.mapStatusBar.name(),
                            settings.mapStatusBar.name()), 0xFF234B78));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.fallToDeathHeight"),
                    settings.fallToDeathHeight > 0 ? Component.literal(String.valueOf(settings.fallToDeathHeight))
                            : Component.translatable("screen.detail.areas_settings.none"), 0xFF8A5812));
            rows.add(new Row(Component.translatable("sre.map_helper.settings.gravityModifier"),
                    settings.gravityModifier != 0 ? Component.literal(String.valueOf(settings.gravityModifier))
                            : Component.translatable("screen.detail.areas_settings.none"), 0xFF8A5812));
            addBool("minigameQuestEnabled", settings.minigameQuestEnabled);
            addBool("meetingEnabled", settings.meetingEnabled);
            addBool("bellMeetingEnabled", settings.meetingEnabled && settings.bellMeetingEnabled);

            if (settings.bannedBlock != null && !settings.bannedBlock.isEmpty()) {
                for (var info : settings.bannedBlock) {
                    var block = MCItemsUtils.getBlockById(info.blockId()).orElse(null);
                    if (block != null) {
                        bannedLines.add(editorialInk(Component.translatable("screen.detail.areas_settings.banned_blocks",
                                block.getName(),
                                info.deathTimeForKillers(), info.deathTimeForInnocent()), DecoArt.PAPER_INK_BODY));
                    }
                }
            }
        }

        private void addBool(String key, boolean enabled) {
            rows.add(new Row(Component.translatable("sre.map_helper.settings." + key),
                    Component.translatable("screen.detail.areas_settings." + (enabled ? "yes" : "no")),
                    enabled ? 0xFF1F6346 : DecoArt.POSTMARK_RED));
        }

        @Override
        public Component title() {
            return Component.translatable("screen.roleintroduce.detail.map_areas_settings");
        }

        @Override
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_map_settings");
        }

        @Override
        public int accentColor() {
            return 0xFF215E46;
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
            bannedBodyH = Math.max(18, wrappedBanned.size() * (font.lineHeight + 3) + 6);
            totalH = wrappedBanned.isEmpty() ? bannedHeaderY + 6
                    : bannedHeaderY + SECTION_H + bannedBodyH + 12;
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
            section(c.g(), font, x, base + rise(r0), w, title(), "CARRIAGE LEDGER", accentColor(), c.alpha() * r0);
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                int local = SECTION_H + 2 + i * ROW_H;
                float r = c.reveal(local);
                int ry = base + local + rise(r);
                if (!c.visible(ry, ROW_H)) continue;
                float al = c.alpha() * r;
                GuiGeo geo = GuiGeo.begin(c.g());
                if ((i & 1) == 0) {
                    float[] rowPoly = RailArt.chamfer(x, ry, w, ROW_H - 1, 2.0f);
                    int tint = DecoArt.a(DecoArt.PAPER_TINT, 0.44f * al);
                    geo.convexV(rowPoly, ry, ry + ROW_H - 1, tint, tint);
                }
                DecoArt.taperedHorizQuad(geo, x + 2.0f, x + w - 2.0f, ry + ROW_H - 1, 0.28f,
                        DecoArt.PAPER_RULE, 0.45f * al);
                geo.end();
                Component label = TicketArt.fit(font, editorialInk(row.label(), DecoArt.PAPER_INK_BODY), w * 0.65f);
                DecoArt.text(c.g(), font, label, x + 5, ry + 4, DecoArt.a(DecoArt.PAPER_INK_BODY, al), false);
                Component val = row.value().copy().withStyle(ChatFormatting.BOLD);
                DecoArt.text(c.g(), font, val, x + w - 5 - font.width(val), ry + 4, DecoArt.a(row.inkColor(), al), false);
            }
            if (!wrappedBanned.isEmpty()) {
                float rb = c.reveal(bannedHeaderY);
                section(c.g(), font, x, base + bannedHeaderY + rise(rb), w,
                        Component.translatable("sre.map_helper.settings.bannedBlock"), "PROHIBITED", DecoArt.POSTMARK_RED, c.alpha() * rb);
                openPaperText(c, wrappedBanned, x + 4, bannedHeaderY + SECTION_H + 2, font.lineHeight + 3, DecoArt.PAPER_INK_BODY);
            }
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 8. 角色 V3 扩展书页 ====================

    private static final class ManagedRoleBookTab implements Tab {
        private static final int PARAGRAPH_GAP = 6;

        private final RoleBookPage page;
        private int cachedW = -1;
        private final List<FormattedCharSequence> lines = new ArrayList<>();
        private final List<Integer> offsets = new ArrayList<>();
        private int bodyH;
        private int totalH;

        ManagedRoleBookTab(RoleBookPage page) {
            this.page = page;
        }

        @Override
        public Component title() {
            return page.title();
        }

        @Override
        public int accentColor() {
            return 0xFF7D5A24;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            lines.clear();
            offsets.clear();
            int lineH = font.lineHeight + 3;
            int y = 2;
            List<Component> paragraphs = page.paragraphs();
            for (int i = 0; i < paragraphs.size(); i++) {
                Component inkPara = editorialInk(paragraphs.get(i), DecoArt.PAPER_INK_BODY);
                for (FormattedCharSequence seq : font.split(inkPara, Math.max(40, width - 10))) {
                    lines.add(seq);
                    offsets.add(y);
                    y += lineH;
                }
                if (i + 1 < paragraphs.size()) y += PARAGRAPH_GAP;
            }
            bodyH = Math.max(20, y + 4);
            totalH = SECTION_H + bodyH + 6;
        }

        @Override
        public void render(Ctx c) {
            layout(c.font(), c.vp().w());
            int x = c.vp().x();
            int w = c.vp().w();
            int base = c.vp().baseY();
            float r0 = c.reveal(0);
            section(c.g(), c.font(), x, base + rise(r0), w, page.title(), "APPENDIX", accentColor(), c.alpha() * r0);

            int lineH = c.font().lineHeight + 3;
            for (int i = 0; i < lines.size(); i++) {
                int local = SECTION_H + offsets.get(i);
                float r = c.reveal(local);
                int ty = base + local + rise(r);
                if (c.visible(ty, lineH)) {
                    DecoArt.text(c.g(), c.font(), lines.get(i), x + 4, ty,
                            DecoArt.a(DecoArt.PAPER_INK_BODY, c.alpha() * r), false);
                }
            }
        }

        @Override
        public int contentHeight() {
            return totalH;
        }
    }

    // ==================== 9. 纸墨社论标题线、无框正文与浅底墨色重映射 ====================

    private static int rise(float reveal) {
        // Pure opacity fade without vertical text sliding
        return 0;
    }

    static void section(GuiGraphics g, Font font, int x, int y, int w,
                        Component title, String code, int accent, float alpha) {
        if (alpha <= 0.01f) return;
        Component bold = Component.literal(title.getString()).withStyle(ChatFormatting.BOLD);
        int titleW = font.width(bold);
        float codeScale = DecoArt.oswaldScale(0.65f);
        boolean allowCode = w >= 220 && code != null && !code.isEmpty();
        Component codeComp = allowCode ? DecoArt.oswald(code) : Component.empty();
        float codeW = allowCode ? font.width(codeComp) * codeScale : 0.0f;
        float rightPad = 3.5f;
        float ruleStart = x + 11 + titleW + 7.0f;
        float ruleEnd = x + w - rightPad - (codeW > 0 ? codeW + 7.0f : 0.0f);
        boolean showCode = allowCode && ruleEnd - ruleStart > 14.0f;
        if (!showCode) ruleEnd = x + w - rightPad;

        float fluo = ArchiveMaterial.fluorescenceStrength();
        int fluoRgb = ArchiveMaterial.detailFluorescentRgb();
        int emblemCol = fluo > 0.004f ? DecoArt.mix(accent, fluoRgb, fluo * 0.55f) : accent;
        int ruleCol = DecoArt.paperRuleCol();
        GuiGeo geo = GuiGeo.begin(g);
        // Single crisp left diamond emblem + clean tapered hairline rule (eliminating the redundant second ring after title)
        geo.ring(x + 4.2f, y + 4.3f, 1.75f, 2.45f, DecoArt.a(emblemCol, 0.65f * alpha));
        geo.diamond(x + 4.2f, y + 4.3f, 1.30f, 1.30f, DecoArt.a(emblemCol, 0.96f * alpha));
        if (ruleEnd > ruleStart + 4.0f) {
            DecoArt.taperedHorizQuad(geo, ruleStart, ruleEnd, y + 4.5f,
                    0.34f, ruleCol, 0.72f * alpha);
            geo.diamond(ruleEnd - 1.4f, y + 4.5f, 1.05f, 0.85f, DecoArt.a(emblemCol, 0.62f * alpha));
        }
        geo.end();
        if (fluo > 0.004f) {
            GuiGeo secGlow = GuiGeo.glow(g);
            secGlow.softGlow(x + 4.2f, y + 4.3f, 4.8f, 4.8f, fluoRgb,
                    Math.min(255, Math.round(28.0f * fluo * alpha)));
            if (ruleEnd > ruleStart + 4.0f) {
                secGlow.softGlow(ruleEnd - 1.4f, y + 4.5f, 3.6f, 3.2f, fluoRgb,
                        Math.min(255, Math.round(18.0f * fluo * alpha)));
            }
            secGlow.end();
        }
        DecoArt.text(g, font, bold, x + 11, y, DecoArt.a(DecoArt.paperInkTitle(), alpha), false);
        if (showCode) {
            DecoArt.scaled(g, font, codeComp, x + w - rightPad - codeW, y + 1.0f, codeScale,
                    DecoArt.a(DecoArt.paperInkMuted(), 0.88f * alpha), false);
        }
    }

    private static void openPaperText(Ctx c, List<FormattedCharSequence> lines,
                                      int x, int localTop, int lineH, int inkColor) {
        int base = c.vp().baseY();
        for (int i = 0; i < lines.size(); i++) {
            int local = localTop + i * lineH;
            float r = c.reveal(local);
            int ty = base + local + rise(r);
            if (c.visible(ty, lineH)) {
                DecoArt.text(c.g(), c.font(), lines.get(i), x, ty, DecoArt.a(inkColor, c.alpha() * r), false);
            }
        }
    }

    /**
     * 将上游为暗黑聊天框编写的 {@link Component} 高亮色（如纯白 {@code §f}、刺眼亮黄 {@code §e}、荧光青 {@code §b}）
     * 无损重映射为象牙档案纸（{@code 0xFFF4EAD2}）上的高对比复古钢笔墨色，保留全部粗体/斜体/语义区分度。
     */
    static Component editorialInk(@Nullable Component src, int defaultInk) {
        if (src == null) return Component.empty();
        MutableComponent out = Component.empty();
        src.visit((style, segment) -> {
            if (segment != null && !segment.isEmpty()) {
                out.append(Component.literal(segment).withStyle(remapStyleForPaper(style, defaultInk)));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private static Style remapStyleForPaper(Style style, int defaultInk) {
        TextColor tc = style.getColor();
        int rgb;
        if (tc == null) {
            rgb = defaultInk & 0x00FFFFFF;
        } else {
            int raw = tc.getValue() & 0x00FFFFFF;
            rgb = switch (raw) {
                case 0xFFFFFF, 0xF2F7FF -> defaultInk & 0x00FFFFFF;       // 纯白 -> 深棕正文墨
                case 0xAAAAAA -> DecoArt.PAPER_INK_SEPIA & 0x00FFFFFF;    // 浅灰 -> 暖棕副墨
                case 0x555555 -> 0x4A3A24;                                // 深灰 -> 浓褐墨
                case 0xFFFF55, 0xFFAA00 -> 0x8A520A;                      // 亮黄/金 -> 琥珀古铜墨
                case 0x55FFFF, 0x00AAAA, 0x5555FF -> 0x1D4A78;            // 亮青/蓝 -> 普鲁士蓝钢笔墨
                case 0x55FF55, 0x00AA00 -> 0x1B5E41;                      // 亮绿 -> 松林墨绿
                case 0xFF5555, 0xAA0000 -> 0x941E26;                      // 亮红 -> 朱红批注墨
                case 0xFF55FF, 0xAA00AA -> 0x662763;                      // 亮品红 -> 拜占庭紫墨
                default -> {
                    int r = (raw >>> 16) & 0xFF;
                    int g = (raw >>> 8) & 0xFF;
                    int b = raw & 0xFF;
                    float lum = 0.299f * r + 0.587f * g + 0.114f * b;
                    if (lum > 118.0f) {
                        float darken = Mth.clamp((lum - 95.0f) / 160.0f, 0.30f, 0.68f);
                        yield TransitionFx.mixRgb(0xFF000000 | raw, defaultInk, darken) & 0x00FFFFFF;
                    }
                    yield raw;
                }
            };
        }
        return style.withColor(TextColor.fromRgb(rgb));
    }

    // ==================== 8.5 本局个人词条与随身/生前物品（内嵌于玩家自身职业档案） ====================

    private static final class PersonalLoadoutTab implements Tab {
        private static final int ITEM_HEADER_H = 34;
        private static final int ITEM_GAP = 6;
        private static final int MOD_GAP = 6;

        private record ModBlock(SREModifier modifier, Component name, List<FormattedCharSequence> descLines,
                                int y, int h, int accent) {}
        private record ItemBlock(RoleArchiveCatalog.CarriedItemEntry entry, List<FormattedCharSequence> summaryLines,
                                 int x, int y, int w, int totalH) {}

        private final List<SREModifier> modifiers;
        private final List<RoleArchiveCatalog.CarriedItemEntry> items;
        private final Consumer<Object> navigator;
        private final HoverTrack modHover = new HoverTrack();
        private final HoverTrack itemHover = new HoverTrack();

        private int cachedW = -1;
        private int totalH;
        private int modSectionY = -1;
        private int itemSectionY = -1;
        private List<ModBlock> modBlocks = List.of();
        private List<ItemBlock> itemBlocks = List.of();

        PersonalLoadoutTab(List<SREModifier> modifiers,
                           List<RoleArchiveCatalog.CarriedItemEntry> items,
                           Consumer<Object> navigator) {
            this.modifiers = List.copyOf(modifiers);
            this.items = List.copyOf(items);
            this.navigator = navigator;
        }

        @Override
        public Component title() {
            return Component.translatable("screen.habitrain_core.role_archive.personal_loadout");
        }

        @Override
        public Component shortBookmarkTitle() {
            return Component.translatable("screen.habitrain_core.role_archive.bookmark_my_loadout");
        }

        @Override
        public int accentColor() {
            return 0xFF215E46;
        }

        @Override
        public void layout(Font font, int width) {
            if (cachedW == width) return;
            cachedW = width;
            int lineH = font.lineHeight + 3;
            int innerW = Math.max(48, width - 2);
            int y = SECTION_H + 4;

            List<ModBlock> builtMods = new ArrayList<>();
            if (!modifiers.isEmpty()) {
                modSectionY = y;
                y += SECTION_H + 2;
                int descWrapW = Math.max(36, innerW - 18);
                for (SREModifier mod : modifiers) {
                    Component name = mod.getName();
                    Component rawDesc = mod.getSimpleDescription();
                    if (rawDesc == null || rawDesc.getString().isBlank()) {
                        rawDesc = RoleUtils.getRoleOrModifierOrItemDescription(mod);
                    }
                    List<FormattedCharSequence> wrapped = rawDesc != null && !rawDesc.getString().isBlank()
                            ? font.split(editorialInk(rawDesc, DecoArt.PAPER_INK_BODY), descWrapW)
                            : List.of();
                    int shownLines = Math.min(4, wrapped.size());
                    List<FormattedCharSequence> clipped = shownLines == wrapped.size()
                            ? wrapped : wrapped.subList(0, shownLines);
                    int blockH = 18 + shownLines * lineH + (shownLines > 0 ? 5 : 2);
                    builtMods.add(new ModBlock(mod, name, clipped, y, blockH, RoleArchiveCatalog.waxColorOnPaper(mod)));
                    y += blockH + MOD_GAP;
                }
                y += 4;
            } else {
                modSectionY = -1;
            }
            modBlocks = builtMods;

            List<ItemBlock> builtItems = new ArrayList<>();
            if (!items.isEmpty()) {
                itemSectionY = y;
                y += SECTION_H + 3;
                int cols = innerW >= 210 && items.size() >= 2 ? 2 : 1;
                int colW = Math.max(68, (innerW - (cols - 1) * ITEM_GAP) / cols);
                int summaryWrapW = Math.max(40, colW - 16);
                int rowY = y;
                for (int i = 0; i < items.size(); i += cols) {
                    int rowMaxH = ITEM_HEADER_H + 4;
                    int end = Math.min(items.size(), i + cols);
                    List<List<FormattedCharSequence>> rowSummaries = new ArrayList<>(end - i);
                    for (int j = i; j < end; j++) {
                        List<FormattedCharSequence> summary = buildItemSummaryLines(items.get(j), font, summaryWrapW);
                        rowSummaries.add(summary);
                        int h = ITEM_HEADER_H + (summary.isEmpty() ? 4 : 8 + summary.size() * lineH + 4);
                        if (h > rowMaxH) rowMaxH = h;
                    }
                    for (int j = i; j < end; j++) {
                        int col = j - i;
                        int cx = col * (colW + ITEM_GAP);
                        builtItems.add(new ItemBlock(items.get(j), rowSummaries.get(col), cx, rowY, colW, rowMaxH));
                    }
                    rowY += rowMaxH + ITEM_GAP;
                }
                y = rowY + 2;
            } else {
                itemSectionY = -1;
            }
            itemBlocks = builtItems;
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
            int lineH = font.lineHeight + 3;

            float r0 = c.reveal(0);
            section(c.g(), font, x, base + rise(r0), w, title(), "PERSONAL DOSSIER", accentColor(), c.alpha() * r0);

            if (modSectionY >= 0 && !modBlocks.isEmpty()) {
                float rm = c.reveal(modSectionY);
                section(c.g(), font, x, base + modSectionY + rise(rm), w,
                        Component.translatable("screen.habitrain_core.role_archive.my_modifiers"),
                        "MODIFIERS", 0xFF6B3268, c.alpha() * rm);

                int hovMod = hoveredModIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
                float[] hv = modHover.step(modBlocks.size(), hovMod, c.lightweight());
                for (int i = 0; i < modBlocks.size(); i++) {
                    ModBlock mb = modBlocks.get(i);
                    float r = c.reveal(mb.y());
                    int by = base + mb.y() + rise(r);
                    if (!c.visible(by, mb.h())) continue;
                    float al = c.alpha() * r;
                    int bgTop = DecoArt.mix(DecoArt.PAPER_CARD_TOP, DecoArt.PAPER_CREAM, 0.25f + hv[i] * 0.45f);
                    int bgBot = DecoArt.mix(DecoArt.PAPER_CARD_BOT, DecoArt.PAPER_CARD_TOP, 0.25f + hv[i] * 0.45f);
                    int rule = DecoArt.mix(DecoArt.paperRuleCol(), mb.accent(), 0.22f + hv[i] * 0.48f);
                    GuiGeo geo = GuiGeo.begin(c.g());
                    DecoArt.softChamferBox(geo, x + 1, by, w - 2, mb.h(), 3.0f,
                            DecoArt.a(bgTop, 0.88f * al), DecoArt.a(bgBot, 0.82f * al), DecoArt.a(rule, 0.78f * al), al);
                    geo.rect(x + 2.2f, by + 3.0f, x + 4.4f, by + mb.h() - 3.0f, DecoArt.a(mb.accent(), 0.90f * al));
                    geo.end();

                    Component boldName = Component.literal(mb.name().getString()).withStyle(ChatFormatting.BOLD);
                    Component hint = Component.literal("▸");
                    int hintW = font.width(hint);
                    DecoArt.text(c.g(), font, TicketArt.fit(font, boldName, Math.max(24, w - 22 - hintW)),
                            x + 9, by + 4, DecoArt.a(DecoArt.paperInkTitle(), al), false);
                    DecoArt.text(c.g(), font, hint, x + w - 8 - hintW, by + 4,
                            DecoArt.a(DecoArt.mix(DecoArt.paperInkMuted(), mb.accent(), hv[i]), al), false);

                    int ty = by + 16;
                    for (FormattedCharSequence line : mb.descLines()) {
                        DecoArt.text(c.g(), font, line, x + 9, ty, DecoArt.a(DecoArt.PAPER_INK_BODY, al), false);
                        ty += lineH;
                    }
                }
            }

            if (itemSectionY >= 0 && !itemBlocks.isEmpty()) {
                float ri = c.reveal(itemSectionY);
                section(c.g(), font, x, base + itemSectionY + rise(ri), w,
                        Component.translatable("screen.habitrain_core.role_archive.my_items"),
                        "CARRIED BAGGAGE", 0xFF7D4B22, c.alpha() * ri);

                int hovItem = hoveredItemIndex(vp, c.mouseX(), c.mouseY(), c.interactive());
                float[] hv = itemHover.step(itemBlocks.size(), hovItem, c.lightweight());
                for (int i = 0; i < itemBlocks.size(); i++) {
                    ItemBlock ib = itemBlocks.get(i);
                    float r = c.reveal(ib.y());
                    int bx = x + ib.x();
                    int by = base + ib.y() + rise(r);
                    if (!c.visible(by, ib.totalH())) continue;
                    float al = c.alpha() * r;
                    ItemStack stack = ib.entry().stack();
                    int accent = ib.entry().fromDeathSnapshot() ? 0xFF7D4B22 : 0xFF215E46;
                    int bgTop = DecoArt.mix(DecoArt.PAPER_CARD_TOP, DecoArt.PAPER_CREAM, 0.25f + hv[i] * 0.45f);
                    int bgBot = DecoArt.mix(DecoArt.PAPER_CARD_BOT, DecoArt.PAPER_CARD_TOP, 0.25f + hv[i] * 0.45f);
                    int rule = DecoArt.mix(DecoArt.paperRuleCol(), accent, 0.24f + hv[i] * 0.48f);

                    GuiGeo geo = GuiGeo.begin(c.g());
                    DecoArt.softChamferBox(geo, bx + 1, by, ib.w() - 2, ib.totalH(), 3.0f,
                            DecoArt.a(bgTop, 0.90f * al), DecoArt.a(bgBot, 0.84f * al), DecoArt.a(rule, 0.82f * al), al);
                    geo.rect(bx + 2.2f, by + 3.0f, bx + 4.4f, by + ib.totalH() - 3.0f, DecoArt.a(accent, 0.88f * al));
                    if (!ib.summaryLines().isEmpty()) {
                        float divY = by + ITEM_HEADER_H + 1.0f;
                        geo.rect(bx + 8.0f, divY, bx + ib.w() - 8.0f, divY + 0.7f,
                                DecoArt.a(DecoArt.paperRuleCol(), 0.55f * al));
                    }
                    geo.end();

                    if (!stack.isEmpty()) {
                        c.g().renderItem(stack, bx + 9, by + 9);
                    }
                    int textX = bx + 30;
                    int textMaxW = Math.max(24, ib.w() - 40);
                    Component titleText = Component.literal(ib.entry().displayName().getString())
                            .withStyle(ChatFormatting.BOLD);
                    Component hint = stack.getCount() > 1
                            ? Component.literal("x" + stack.getCount() + " ▸")
                            : Component.literal("▸");
                    int hintW = font.width(hint);
                    DecoArt.text(c.g(), font, TicketArt.fit(font, titleText, Math.max(18, textMaxW - hintW - 4)),
                            textX, by + 7, DecoArt.a(DecoArt.paperInkTitle(), al), false);
                    DecoArt.text(c.g(), font, hint, bx + ib.w() - 8 - hintW, by + 7,
                            DecoArt.a(DecoArt.mix(DecoArt.paperInkMuted(), accent, hv[i]), al), false);

                    Component sub = Component.translatable(ib.entry().fromDeathSnapshot()
                            ? "screen.habitrain_core.role_archive.item_before_death"
                            : "screen.habitrain_core.role_archive.item_carried");
                    DecoArt.text(c.g(), font, TicketArt.fit(font, sub, textMaxW),
                            textX, by + 19, DecoArt.a(accent, 0.90f * al), false);

                    int ty = by + ITEM_HEADER_H + 6;
                    for (FormattedCharSequence line : ib.summaryLines()) {
                        DecoArt.text(c.g(), font, line, bx + 8, ty, DecoArt.a(DecoArt.PAPER_INK_BODY, al), false);
                        ty += lineH;
                    }
                }
            }
        }

        @Override
        public void renderOverlay(Ctx c) {
            int idx = hoveredItemIndex(c.vp(), c.mouseX(), c.mouseY(), c.interactive());
            if (idx >= 0) {
                renderItemTooltipSafely(c.g(), c.font(), c.mc(), itemBlocks.get(idx).entry().stack(),
                        c.mouseX(), c.mouseY(), c.vp().w());
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, Viewport vp) {
            if (button != 0) return false;
            int mIdx = hoveredModIndex(vp, (int) mouseX, (int) mouseY, true);
            if (mIdx >= 0) {
                navigator.accept(modBlocks.get(mIdx).modifier());
                return true;
            }
            int iIdx = hoveredItemIndex(vp, (int) mouseX, (int) mouseY, true);
            if (iIdx >= 0) {
                navigator.accept(itemBlocks.get(iIdx).entry());
                return true;
            }
            return false;
        }

        private int hoveredModIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0 || modBlocks.isEmpty()) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY();
            if (relX < 0 || relX >= vp.w()) return -1;
            for (int i = 0; i < modBlocks.size(); i++) {
                ModBlock mb = modBlocks.get(i);
                if (relY >= mb.y() && relY < mb.y() + mb.h()) return i;
            }
            return -1;
        }

        private int hoveredItemIndex(Viewport vp, int mx, int my, boolean interactive) {
            if (!interactive || !vp.contains(mx, my) || cachedW < 0 || itemBlocks.isEmpty()) return -1;
            int relX = mx - vp.x();
            int relY = my - vp.baseY();
            for (int i = 0; i < itemBlocks.size(); i++) {
                ItemBlock ib = itemBlocks.get(i);
                if (relX >= ib.x() && relX < ib.x() + ib.w() && relY >= ib.y() && relY < ib.y() + ib.totalH()) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int contentHeight() {
            return totalH;
        }

        private static List<FormattedCharSequence> buildItemSummaryLines(RoleArchiveCatalog.CarriedItemEntry entry,
                                                                         Font font, int maxW) {
            ItemStack stack = entry.stack();
            Minecraft mc = safeMinecraft();
            List<FormattedCharSequence> out = new ArrayList<>();
            if (mc != null && !stack.isEmpty()) {
                try {
                    Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
                    List<Component> tipLines = stack.getTooltipLines(ctx, mc.player, TooltipFlag.NORMAL);
                    for (int i = 1; i < tipLines.size() && out.size() < 3; i++) {
                        Component line = tipLines.get(i);
                        if (line == null || line.getString().isBlank()) continue;
                        for (FormattedCharSequence seq : font.split(editorialInk(line, DecoArt.PAPER_INK_BODY), maxW)) {
                            out.add(seq);
                            if (out.size() >= 3) break;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (out.isEmpty()) {
                try {
                    Component raw = RoleUtils.getRoleOrModifierOrItemDescription(entry.item());
                    String s = raw != null ? raw.getString().trim() : "";
                    if (!s.isEmpty() && !s.startsWith("info.screen.") && !s.startsWith("item.") && !s.startsWith("block.")) {
                        for (FormattedCharSequence seq : font.split(editorialInk(raw, DecoArt.PAPER_INK_BODY), maxW)) {
                            out.add(seq);
                            if (out.size() >= 3) break;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return out;
        }
    }

    private static @Nullable Minecraft safeMinecraft() {
        try {
            return Minecraft.getInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void appendStackTooltipLines(List<FormattedCharSequence> target,
                                                ItemStack stack, Font font, int maxW) {
        if (stack == null || stack.isEmpty()) return;
        Minecraft mc = safeMinecraft();
        if (mc == null) return;
        try {
            TooltipFlag flag = mc.options != null && mc.options.advancedItemTooltips
                    ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
            Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
            for (Component line : stack.getTooltipLines(ctx, mc.player, flag)) {
                target.addAll(font.split(editorialInk(line, DecoArt.PAPER_INK_BODY), maxW));
            }
        } catch (Exception e) {
            target.addAll(font.split(Component.literal(String.valueOf(e.getMessage())), maxW));
        }
    }

    private static void renderItemTooltipSafely(GuiGraphics g, Font font, Minecraft mc,
                                                @Nullable ItemStack stack, int mouseX, int mouseY, int maxW) {
        if (stack == null || stack.isEmpty() || mc == null) return;
        try {
            TooltipFlag flag = mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
            Item.TooltipContext ctx = mc.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(mc.level);
            List<Component> lines = stack.getTooltipLines(ctx, mc.player, flag);
            g.renderTooltip(font, lines, stack.getTooltipImage(), mouseX, mouseY);
            g.flush();
        } catch (Exception e) {
            g.renderTooltip(font, font.split(Component.translatable("screen.roleintroduce.error", e.getMessage()),
                    Math.max(120, maxW)), mouseX, mouseY);
            g.flush();
        }
    }
}
