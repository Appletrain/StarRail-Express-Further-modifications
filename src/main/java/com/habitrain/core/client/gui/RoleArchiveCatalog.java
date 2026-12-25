package com.habitrain.core.client.gui;

import com.habitrain.core.api.role.v3.client.RoleArchiveVisibility;

import com.habitrain.core.game.sre.role.SreRoleResolver;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleClient;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.data.ClientSponsorCache;
import io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.game.roles.SpecialGameModeRoles;
import io.wifi.starrailexpress.index.TMMDescItems;
import io.wifi.starrailexpress.index.TMMItems;
import io.wifi.starrailexpress.util.ShopEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.agmas.noellesroles.utils.FlagUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.agmas.harpymodloader.SREDisableManager;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.HMLModifiers;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.Noellesroles;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.agmas.noellesroles.init.RoleInitialItems;
import org.agmas.noellesroles.init.RoleShopHandler;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * 乘员机密卷宗的数据目录、筛选规则、历史栈、复古火漆色板与「角色代表道具 / 自定义肖像」解析。
 *
 * <p>完整保留 9 大分类、模式切换、标签筛选、拼音/ID 检索、孤儿角色隐藏与历史跳转栈；
 * 同时自动从 {@link RoleInitialItems}、专属车票商店及列车侦探实物池提取每个角色的标志性代表道具
 * （附带运行时模型有效性校验，杜绝紫黑缺失方块），彻底破解 50+ 扩展角色共用 5 张 {@code 14×17} 心情笑脸贴图导致的「列表脸盲症」。</p>
 */
@Environment(EnvType.CLIENT)
public final class RoleArchiveCatalog {

    public enum FilterMode {
        ALL("screen.roleintroduce.mode.all", 0xFFD0A658),
        CURRENT("screen.roleintroduce.mode.current", 0xFF2E7D5B),
        MURDER("screen.roleintroduce.mode.murder", 0xFFA62B38),
        FILTER("screen.roleintroduce.mode.flag", 0xFFC68B34);

        public final String labelKey;
        public final int color;

        FilterMode(String labelKey, int color) {
            this.labelKey = labelKey;
            this.color = color;
        }
    }

    public record Category(String id, String labelKey, int accentColor, Predicate<Object> filter) {
    }

    public record HistoryStep(Object entry, int tabIndex) {
    }

    /**
     * 玩家本局实际持有或生前携带的物品条目（完整保留 ItemStack 的自定义名称、Lore 与数量，并提供稳定的值相等语义）。
     */
    public static final class CarriedItemEntry {
        private final ItemStack stack;
        private final boolean fromDeathSnapshot;
        private final String stableKey;

        public CarriedItemEntry(ItemStack stack, boolean fromDeathSnapshot) {
            this.stack = stack == null ? ItemStack.EMPTY : stack.copy();
            this.fromDeathSnapshot = fromDeathSnapshot;
            this.stableKey = ClientPersonalLoadoutTracker.stackIdentityKey(this.stack);
        }

        public ItemStack stack() {
            return stack.copy();
        }

        public Item item() {
            return stack.getItem();
        }

        public Component displayName() {
            return stack.isEmpty() ? Component.empty() : stack.getHoverName();
        }

        public boolean fromDeathSnapshot() {
            return fromDeathSnapshot;
        }

        public String stableKey() {
            return stableKey;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CarriedItemEntry other)) return false;
            return stableKey.equals(other.stableKey);
        }

        @Override
        public int hashCode() {
            return stableKey.hashCode();
        }
    }

    /** 降饱和复古火漆与黄铜标签色板（杜绝高饱和荧光青紫）。 */
    public static final List<Category> CATEGORIES = List.of(
            new Category("all", "screen.roleintroduce.category.all", 0xFFD0A658, item -> true),
            new Category("innocent", "display.type.role.innocent", 0xFF2E7D5B,
                    item -> item instanceof SRERole r && isInnocentType(PlayerRoleWeightManager.getRoleType(r))),
            new Category("vigilante", "display.type.role.vigilante", 0xFF2F5E8E,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 5),
            new Category("neutral", "display.type.role.neutral", 0xFFC68B34,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 2),
            new Category("neutral_killer", "display.type.role.neutral_for_killer", 0xFF7D4378,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 3),
            new Category("killer", "display.type.role.killer", 0xFFA62B38,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 4),
            new Category("modifier", "screen.roleintroduce.category.modifier", 0xFF6B5B95,
                    item -> item instanceof SREModifier),
            new Category("item", "screen.roleintroduce.category.item", 0xFFB56938,
                    item -> item instanceof Item || item instanceof CarriedItemEntry),
            new Category("other", "screen.roleintroduce.category.other", 0xFF9C5268,
                    item -> (item instanceof Item it && ClientSponsorCache.isSponsorPlush(it))
                            || (item instanceof CarriedItemEntry carried && ClientSponsorCache.isSponsorPlush(carried.item()))
                            || item instanceof AreasSettings)
    );

    /** 条目所属的首个具体分类 ID（跳过 {@code all}）。 */
    public static String categoryIdOf(@Nullable Object entry) {
        if (entry == null) return "all";
        if (entry instanceof Item it && ClientSponsorCache.isSponsorPlush(it)) return "other";
        if (entry instanceof CarriedItemEntry carried && ClientSponsorCache.isSponsorPlush(carried.item())) return "other";
        for (int i = 1; i < CATEGORIES.size(); i++) {
            Category c = CATEGORIES.get(i);
            try {
                if (c.filter().test(entry)) return c.id();
            } catch (Throwable ignored) {
            }
        }
        return "other";
    }

    /** 与对局开始后左上角 {@code HudMoodRenderer} 完全一致的五大阵营 GUI Sprite ID（原生比例 14x17）。 */
    public static final ResourceLocation SPRITE_INNOCENT =
            ResourceLocation.fromNamespaceAndPath("wathe", "hud/mood_happy");
    public static final ResourceLocation SPRITE_VIGILANTE =
            ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_vig");
    public static final ResourceLocation SPRITE_NEUTRAL =
            ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_neu");
    public static final ResourceLocation SPRITE_NEUTRAL_KILLER =
            ResourceLocation.fromNamespaceAndPath("noellesroles", "hud/mood_jester");
    public static final ResourceLocation SPRITE_KILLER =
            ResourceLocation.fromNamespaceAndPath("wathe", "hud/mood_killer");

    private static final ResourceLocation ICON_DEFAULT =
            ResourceLocation.fromNamespaceAndPath("wathe", "textures/gui/sprites/hud/mood_happy.png");
    private static final Map<Integer, ResourceLocation> ROLE_TYPE_SPRITES = Map.of(
            0, SPRITE_INNOCENT,
            1, SPRITE_INNOCENT,
            2, SPRITE_NEUTRAL,
            3, SPRITE_NEUTRAL_KILLER,
            4, SPRITE_KILLER,
            5, SPRITE_VIGILANTE
    );
    private static final Map<Integer, ResourceLocation> ROLE_TYPE_ICONS = Map.of(
            0, ResourceLocation.fromNamespaceAndPath("wathe", "textures/gui/sprites/hud/mood_happy.png"),
            1, ResourceLocation.fromNamespaceAndPath("wathe", "textures/gui/sprites/hud/mood_happy.png"),
            2, ResourceLocation.fromNamespaceAndPath("noellesroles", "textures/gui/sprites/hud/mood_neu.png"),
            3, ResourceLocation.fromNamespaceAndPath("noellesroles", "textures/gui/sprites/hud/mood_jester.png"),
            4, ResourceLocation.fromNamespaceAndPath("wathe", "textures/gui/sprites/hud/mood_killer.png"),
            5, ResourceLocation.fromNamespaceAndPath("noellesroles", "textures/gui/sprites/hud/mood_vig.png")
    );

    private static final int MAX_HISTORY = 32;

    private static @Nullable ResourceManager cachedPortraitManager;
    private static final Map<String, Optional<ResourceLocation>> PORTRAIT_CACHE = new HashMap<>();
    private static final Map<String, ItemStack> SIGNATURE_ITEM_CACHE = new HashMap<>();

    private final List<SRERole> availableRoles = new ArrayList<>();
    private final List<Object> filteredEntries = new ArrayList<>();
    private final Set<String> filterFlags = new LinkedHashSet<>();
    private final Deque<HistoryStep> history = new ArrayDeque<>();
    private final Map<String, Integer> categoryCounts = new HashMap<>();

    private FilterMode mode = FilterMode.ALL;
    private int categoryIndex = 0;
    private String searchQuery = "";
    private boolean hasExcludedRoleMatches;
    private @Nullable SRERole pinnedVisibleRole;

    public RoleArchiveCatalog() {
        ensureShopAndItemsRegistered();
        reloadAvailableRoles();
    }

    private static void ensureShopAndItemsRegistered() {
        try {
            if (!RoleShopHandler.haveRegistered) {
                RoleShopHandler.shopRegister();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (RoleInitialItems.INITIAL_ITEMS_MAP.isEmpty()) {
                RoleInitialItems.initializeInitialItems();
            }
        } catch (Throwable ignored) {
        }
    }

    public void reloadAvailableRoles() {
        availableRoles.clear();
        SIGNATURE_ITEM_CACHE.clear();
        List<SRERole> raw = Noellesroles.getAllRolesSorted(true);
        if (raw != null) {
            availableRoles.addAll(SreRoleResolver.visibleRegistryRoles(raw));
        }
    }

    static boolean visible(@Nullable SRERole role) {
        return role != null && (role.identifier() == null || RoleArchiveVisibility.isVisible(role.identifier()) && io.wifi.starrailexpress.api.registry.RolePackView.current().visible(role.identifier()));
    }

    public @Nullable Object normalizeEntry(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            if (!visible(role)) return null;
            SRERole resolved = SreRoleResolver.resolve(role);
            return resolved == null ? role : visible(resolved) ? resolved : null;
        }
        return entry;
    }

    public FilterMode mode() {
        return mode;
    }

    public void setMode(FilterMode nextMode) {
        this.mode = nextMode == null ? FilterMode.ALL : nextMode;
    }

    public int categoryIndex() {
        return categoryIndex;
    }

    public Category currentCategory() {
        return CATEGORIES.get(Math.max(0, Math.min(categoryIndex, CATEGORIES.size() - 1)));
    }

    public void setCategoryIndex(int idx) {
        this.categoryIndex = Math.max(0, Math.min(idx, CATEGORIES.size() - 1));
    }

    public String searchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(@Nullable String query) {
        this.searchQuery = query == null ? "" : query.trim();
    }

    public boolean hasExcludedRoleMatches() {
        return hasExcludedRoleMatches;
    }

    public Set<String> filterFlags() {
        return filterFlags;
    }

    public void setFilterFlags(Collection<String> nextFlags) {
        filterFlags.clear();
        if (nextFlags != null) {
            filterFlags.addAll(nextFlags);
        }
    }

    public void setPinnedVisibleRole(@Nullable SRERole role) {
        this.pinnedVisibleRole = visible(role) ? role : null;
    }

    public boolean hasActiveFilters() {
        return !searchQuery.isEmpty() || mode != FilterMode.ALL || !filterFlags.isEmpty() || categoryIndex != 0;
    }

    public void resetAllFilters() {
        this.searchQuery = "";
        clearSearchScope();
    }

    public void clearSearchScope() {
        this.mode = FilterMode.ALL;
        this.filterFlags.clear();
        this.categoryIndex = 0;
    }

    public List<Object> filteredEntries() {
        return filteredEntries;
    }

    public int totalVisibleInAllCategories() {
        return categoryCounts.getOrDefault("all", filteredEntries.size());
    }

    public int countForCategory(Category cat) {
        return categoryCounts.getOrDefault(cat.id(), 0);
    }

    public void pushHistory(@Nullable Object entry, int tabIndex) {
        if (entry == null) return;
        if (history.size() >= MAX_HISTORY) {
            history.removeFirst();
        }
        history.addLast(new HistoryStep(entry, tabIndex));
    }

    public @Nullable HistoryStep popHistory() {
        return history.isEmpty() ? null : history.removeLast();
    }

    public boolean hasHistory() {
        return !history.isEmpty();
    }

    public int historyDepth() {
        return history.size();
    }

    public void clearHistory() {
        history.clear();
    }

    public static boolean isGameRunning() {
        return RoleClient.game() != null && RoleClient.game().isRunning();
    }

    public static boolean canUseCurrentMode(@Nullable Minecraft mc) {
        return isGameRunning() && mc != null && mc.player != null
                && RoleClient.game().getRole(mc.player) != null;
    }

    public static @Nullable SRERole currentPlayerRole(@Nullable Minecraft mc) {
        if (!canUseCurrentMode(mc)) return null;
        return RoleClient.game().getRole(mc.player);
    }

    public static boolean isLocalPlayerRole(@Nullable Minecraft mc, @Nullable SRERole role) {
        if (role == null) return false;
        SRERole mine = currentPlayerRole(mc);
        return mine != null && RoleUtils.compareRole(mine, role);
    }

    static boolean canSeeHiddenSelfModifier(boolean isSpectatingOrCreative, boolean hasDeathPenalty) {
        return isSpectatingOrCreative && !hasDeathPenalty;
    }

    /** 采集本地玩家本局可见的自身词条（存活及死亡惩罚期间遵守上游隐藏词条隐私规则）。 */
    public static List<SREModifier> collectLocalPlayerModifiers(@Nullable Minecraft mc) {
        Player player = mc != null ? mc.player : null;
        if (player == null || RoleClient.modifiers() == null || !isGameRunning()) {
            return List.of();
        }
        boolean allowHidden = canSeeHiddenSelfModifier(
                GameUtils.isPlayerSpectatingOrCreative(player),
                DeathPenaltyComponent.hasPenalty(player));
        List<SREModifier> out = new ArrayList<>();
        for (SREModifier mod : HMLModifiers.MODIFIERS) {
            if (mod == null) continue;
            if (!allowHidden && WorldModifierComponent.isHiddenModifier(mod)) continue;
            if (RoleClient.modifiers().isModifier(player, mod)) {
                out.add(mod);
            }
        }
        return out;
    }

    /** 采集本地玩家本局随身持有或生前携带的物品（解除 TMMDescItems.introItems 白名单限制，死亡后自动回退生前快照）。 */
    public static List<CarriedItemEntry> collectLocalPlayerItems(@Nullable Minecraft mc) {
        List<ClientPersonalLoadoutTracker.CapturedItem> captured = ClientPersonalLoadoutTracker.captureVisibleLoadout(mc);
        if (captured.isEmpty()) {
            return List.of();
        }
        List<CarriedItemEntry> out = new ArrayList<>(captured.size());
        Set<String> seenKeys = new LinkedHashSet<>();
        for (ClientPersonalLoadoutTracker.CapturedItem item : captured) {
            if (item == null || item.stack().isEmpty()) continue;
            CarriedItemEntry entry = new CarriedItemEntry(item.stack(), item.fromDeathSnapshot());
            if (seenKeys.add(entry.stableKey())) {
                out.add(entry);
            }
        }
        return out;
    }

    public static Component displayNameOf(@Nullable Object entry) {
        if (entry instanceof CarriedItemEntry carried) {
            return carried.displayName();
        }
        return RoleUtils.getRoleOrModifierOrItemName(entry);
    }

    /** 重算所有符合当前模式与搜索词的条目，并刷新各分类角标计数与当前过滤列表。 */
    public void refresh(@Nullable Minecraft mc) {
        filteredEntries.clear();
        hasExcludedRoleMatches = false;
        categoryCounts.clear();
        for (Category c : CATEGORIES) {
            categoryCounts.put(c.id(), 0);
        }

        List<SRERole> matchingRoles = new ArrayList<>();
        Set<Object> seen = new LinkedHashSet<>();

        Category activeCat = currentCategory();
        for (SRERole role : availableRoles) {
            // Never use hidden roles for match counts or the wider-search hint.
            if (!visible(role) || shouldHideOrphanRole(mc, role)) continue;
            String name = RoleUtils.getRoleName(role).getString();
            String id = role.identifier() != null ? role.identifier().toString() : "";
            if (!matchesSearch(searchQuery, name, id, PinYinUtils::contains)) continue;
            boolean inMode = matchesRoleMode(mc, role);
            if (!searchQuery.isEmpty() && (!inMode || !activeCat.filter().test(role))) {
                hasExcludedRoleMatches = true;
            }
            if (inMode && seen.add(role)) matchingRoles.add(role);
        }
        if (mode == FilterMode.CURRENT) {
            SRERole liveRole = currentPlayerRole(mc);
            if (liveRole != null && visible(liveRole) && seen.stream().noneMatch(e -> e instanceof SRERole r && RoleUtils.compareRole(r, liveRole))) {
                String name = RoleUtils.getRoleName(liveRole).getString();
                String id = liveRole.identifier() != null ? liveRole.identifier().toString() : "";
                if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(liveRole)) {
                    matchingRoles.add(liveRole);
                }
            }
        }
        if (!searchQuery.isEmpty()) {
            // Stable for duplicate paths and all other matches. Modifiers and items still follow roles.
            matchingRoles.sort(java.util.Comparator.comparingInt(role -> identifierRank(searchQuery, role.identifier())));
        }

        List<Object> modeMatched = new ArrayList<>(matchingRoles);
        if (mode == FilterMode.CURRENT) {
            for (SREModifier mod : collectLocalPlayerModifiers(mc)) {
                String name = mod.getName().getString();
                String id = mod.identifier() != null ? mod.identifier().toString() : "";
                if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(mod)) {
                    modeMatched.add(mod);
                }
            }
            for (CarriedItemEntry carried : collectLocalPlayerItems(mc)) {
                String name = carried.displayName().getString();
                String baseName = carried.item().getDescription().getString();
                String id = BuiltInRegistries.ITEM.getKey(carried.item()).toString();
                boolean matched = matchesSearch(searchQuery, name, id, PinYinUtils::contains)
                        || (!baseName.equals(name) && matchesSearch(searchQuery, baseName, id, PinYinUtils::contains));
                if (matched && seen.add(carried)) {
                    modeMatched.add(carried);
                }
            }
        } else {
            for (SREModifier mod : HMLModifiers.MODIFIERS) {
                if (!matchesModifierMode(mc, mod)) continue;
                String name = mod.getName().getString();
                String id = mod.identifier() != null ? mod.identifier().toString() : "";
                if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(mod)) {
                    modeMatched.add(mod);
                }
            }

            for (Item item : TMMDescItems.introItems) {
                if (!matchesItemMode(mc, item)) continue;
                String name = item.getDescription().getString();
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(item)) {
                    modeMatched.add(item);
                }
            }
        }

        if (mode == FilterMode.CURRENT && SREClient.areaComponent != null && SREClient.areaComponent.areasSettings != null) {
            AreasSettings settings = SREClient.areaComponent.areasSettings;
            String name = Component.translatable("screen.roleintroduce.detail.map_areas_settings").getString();
            if (matchesSearch(searchQuery, name, "areas:areas_settings", PinYinUtils::contains) && seen.add(settings)) {
                modeMatched.add(settings);
            }
        }

        if (mode != FilterMode.CURRENT) {
            for (Item plush : ClientSponsorCache.getPlushItems()) {
                String name = plush.getDescription().getString();
                String id = BuiltInRegistries.ITEM.getKey(plush).toString();
                if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(plush)) {
                    modeMatched.add(plush);
                }
            }
        }

        for (Object item : modeMatched) {
            for (Category c : CATEGORIES) {
                if (c.filter().test(item)) {
                    categoryCounts.merge(c.id(), 1, Integer::sum);
                }
            }
            if (activeCat.filter().test(item)) {
                filteredEntries.add(item);
            }
        }
    }

    private boolean matchesRoleMode(@Nullable Minecraft mc, SRERole role) {
        return switch (mode) {
            case ALL -> true;
            case MURDER -> !role.isOtherModeRole();
            case FILTER -> role.isFlagWithInner(filterFlags);
            case CURRENT -> {
                Player player = mc != null ? mc.player : null;
                if (player == null || RoleClient.game() == null) yield false;
                SRERole nowRole = RoleClient.game().getRole(player);
                yield nowRole != null && RoleUtils.compareRole(role, nowRole);
            }
        };
    }

    private boolean shouldHideOrphanRole(@Nullable Minecraft mc, @Nullable SRERole role) {
        if (role == null) return true;
        boolean orphan = RoleUtils.compareRole(role, SpecialGameModeRoles.CUSTOM_PENDING);
        if (!orphan) return false;
        if (pinnedVisibleRole != null && RoleUtils.compareRole(role, pinnedVisibleRole)) {
            return false;
        }
        Player player = mc != null ? mc.player : null;
        if (player != null && RoleClient.game() != null && RoleClient.game().isRunning()) {
            SRERole currentRole = RoleClient.game().getRole(player);
            if (RoleUtils.compareRole(role, currentRole)) return false;
        }
        return true;
    }

    private boolean matchesModifierMode(@Nullable Minecraft mc, SREModifier mod) {
        return switch (mode) {
            case ALL -> true;
            case MURDER -> !mod.isOtherModeRole();
            case FILTER -> mod.isFlagWithInner(filterFlags);
            case CURRENT -> {
                Player player = mc != null ? mc.player : null;
                if (player == null || RoleClient.modifiers() == null) yield false;
                if (!canSeeHiddenSelfModifier(
                        GameUtils.isPlayerSpectatingOrCreative(player),
                        DeathPenaltyComponent.hasPenalty(player))) {
                    if (WorldModifierComponent.isHiddenModifier(mod)) yield false;
                }
                yield RoleClient.modifiers().isModifier(player, mod);
            }
        };
    }

    private boolean matchesItemMode(@Nullable Minecraft mc, Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        return switch (mode) {
            case ALL -> true;
            case MURDER -> !isRepairItem(path) && !isOtherModeItem(path);
            case FILTER -> filterFlags.isEmpty();
            case CURRENT -> {
                Player player = mc != null ? mc.player : null;
                yield player != null && player.getInventory() != null
                        && player.getInventory().hasAnyMatching(stack -> stack.is(item));
            }
        };
    }

    static boolean isRepairItem(String path) {
        return switch (path) {
            case "repair_toolbox", "spare_parts", "rescue_flare", "hunter_chain", "hunter_pulse",
                 "hunter_blink", "hunter_jammer", "smoke_pellet", "decoy_beacon", "escape_grapple" -> true;
            default -> false;
        };
    }

    static boolean isOtherModeItem(String path) {
        return switch (path) {
            case "magnifying_glass", "chewing", "clip", "steel_ball",
                 "reversing_card", "telephone", "hot_potato" -> true;
            default -> false;
        };
    }

    static boolean isInnocentType(int type) {
        return type == 0 || type == 1;
    }

    static int identifierRank(String query, @Nullable ResourceLocation id) {
        if (id == null || query.isBlank()) return 2;
        String term = query.trim();
        if (term.equalsIgnoreCase(id.toString())) return 0;
        return term.equalsIgnoreCase(id.getPath()) ? 1 : 2;
    }

    /** 纯函数检索判定：匹配中文名、ID 或拼音首字母/全拼。 */
    public static boolean matchesSearch(@Nullable String query, @Nullable String displayName,
                                        @Nullable String idString,
                                        @Nullable BiPredicate<String, String> pinyinMatcher) {
        if (query == null || query.isBlank()) return true;
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (displayName != null && displayName.toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (idString != null && idString.toLowerCase(Locale.ROOT).contains(needle)) return true;
        if (pinyinMatcher != null && displayName != null) {
            try {
                return pinyinMatcher.test(query.trim(), displayName);
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    // ==================== 阵营徽记、代表道具肖像与票纸色板 ====================

    public static ResourceLocation factionSpriteForRoleType(int roleType) {
        return ROLE_TYPE_SPRITES.getOrDefault(roleType, SPRITE_INNOCENT);
    }

    public static ResourceLocation factionTextureForRoleType(int roleType) {
        return ROLE_TYPE_ICONS.getOrDefault(roleType, ICON_DEFAULT);
    }

    public static @Nullable ResourceLocation factionSpriteFor(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return factionSpriteForRoleType(PlayerRoleWeightManager.getRoleType(role));
        }
        return null;
    }

    public static @Nullable ResourceLocation factionTextureFor(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return factionTextureForRoleType(PlayerRoleWeightManager.getRoleType(role));
        }
        return null;
    }

    public static @Nullable ResourceLocation categorySprite(@Nullable String categoryId) {
        if (categoryId == null) return null;
        return switch (categoryId) {
            case "innocent" -> SPRITE_INNOCENT;
            case "vigilante" -> SPRITE_VIGILANTE;
            case "neutral" -> SPRITE_NEUTRAL;
            case "neutral_killer" -> SPRITE_NEUTRAL_KILLER;
            case "killer" -> SPRITE_KILLER;
            default -> null;
        };
    }

    public static @Nullable ResourceLocation categoryTexture(@Nullable String categoryId) {
        if (categoryId == null) return null;
        return switch (categoryId) {
            case "innocent" -> ROLE_TYPE_ICONS.get(1);
            case "vigilante" -> ROLE_TYPE_ICONS.get(5);
            case "neutral" -> ROLE_TYPE_ICONS.get(2);
            case "neutral_killer" -> ROLE_TYPE_ICONS.get(3);
            case "killer" -> ROLE_TYPE_ICONS.get(4);
            default -> null;
        };
    }

    public static ResourceLocation iconFor(Object entry) {
        if (entry instanceof SRERole role) {
            return factionTextureForRoleType(PlayerRoleWeightManager.getRoleType(role));
        }
        return ICON_DEFAULT;
    }

    /**
     * 可选自定义角色肖像贴图探测（供子模组或资源包按 {@code assets/<ns>/textures/gui/role_portrait/<path>.png}
     * 或 {@code assets/habitrain_core/textures/gui/role_portrait/<ns>_<path>.png} 无缝注入独立插画肖像）。
     */
    public static @Nullable ResourceLocation customPortraitFor(@Nullable Object entry) {
        if (entry == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return null;
        ResourceManager rm = mc.getResourceManager();
        if (rm != cachedPortraitManager) {
            cachedPortraitManager = rm;
            PORTRAIT_CACHE.clear();
        }
        String key = safeIdentifierString(entry);
        Optional<ResourceLocation> cached = PORTRAIT_CACHE.get(key);
        if (cached != null) return cached.orElse(null);

        ResourceLocation found = null;
        try {
            ResourceLocation id = RoleUtils.getRoleOrModifierOrItemIdentifier(entry);
            if (id != null) {
                ResourceLocation direct = ResourceLocation.fromNamespaceAndPath(
                        id.getNamespace(), "textures/gui/role_portrait/" + id.getPath() + ".png");
                if (rm.getResource(direct).isPresent()) {
                    found = direct;
                } else {
                    ResourceLocation global = ResourceLocation.fromNamespaceAndPath(
                            "habitrain_core", "textures/gui/role_portrait/" + id.getNamespace() + "_" + id.getPath() + ".png");
                    if (rm.getResource(global).isPresent()) {
                        found = global;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        PORTRAIT_CACHE.put(key, Optional.ofNullable(found));
        return found;
    }

    /** 校验物品是否拥有有效烘焙模型（过滤任何缺失模型资源以杜绝紫黑块）。 */
    public static boolean hasRenderableItemModel(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getItemRenderer() == null || mc.getModelManager() == null) {
            return true;
        }
        try {
            BakedModel model = mc.getItemRenderer().getItemModelShaper().getItemModel(stack);
            return model != null && model != mc.getModelManager().getMissingModel();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 提取条目的标志性代表道具（装裱于中栏车票与右栏齿孔邮票框内，彻底根治 50+ 角色共用 5 张笑脸的脸盲症）：
     * <ol>
     *   <li>物品 / 地图规则：直接返回其对应物品或海图；</li>
     *   <li>角色初始物品（{@link RoleInitialItems#getInitialItemsForRole(SRERole)}）：优先取首件有效模型专属道具；</li>
     *   <li>角色专属商店（{@link LimitedInventoryScreen#getRoleShopEntries(SRERole)}）：取首件有效模型核心补给商品；</li>
     *   <li>同路径注册物品探测与列车悬疑实物池确定性回退（左轮、包厢钥匙、药水瓶、怀表、撬锁器、信函、乘车票等）。</li>
     * </ol>
     */
    public static ItemStack signatureItemFor(@Nullable Object entry) {
        if (entry == null) return ItemStack.EMPTY;
        try {
            if (entry instanceof CarriedItemEntry carried) {
                ItemStack direct = carried.stack();
                return hasRenderableItemModel(direct) ? direct : Items.PAPER.getDefaultInstance();
            }
            if (entry instanceof Item item) {
                ItemStack direct = item.getDefaultInstance();
                return hasRenderableItemModel(direct) ? direct : Items.PAPER.getDefaultInstance();
            }
            if (entry instanceof AreasSettings) {
                return Items.FILLED_MAP.getDefaultInstance();
            }
            String cacheKey = safeIdentifierString(entry);
            ItemStack cached = SIGNATURE_ITEM_CACHE.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            ensureShopAndItemsRegistered();

            if (entry instanceof SRERole role) {
                List<ItemStack> initial = RoleInitialItems.getInitialItemsForRole(role);
                ItemStack picked = pickBestStack(initial);
                if (!picked.isEmpty()) {
                    SIGNATURE_ITEM_CACHE.put(cacheKey, picked);
                    return picked;
                }
                List<ShopEntry> shop = LimitedInventoryScreen.getRoleShopEntries(role);
                if (shop != null && !shop.isEmpty()) {
                    for (ShopEntry se : shop) {
                        if (se != null && se.stack() != null && hasRenderableItemModel(se.stack())) {
                            ItemStack copy = se.stack().copy();
                            SIGNATURE_ITEM_CACHE.put(cacheKey, copy);
                            return copy;
                        }
                    }
                }
                ItemStack byPath = matchRegisteredItemByRolePath(role);
                if (!byPath.isEmpty()) {
                    SIGNATURE_ITEM_CACHE.put(cacheKey, byPath);
                    return byPath;
                }
                ItemStack fallback = fallbackDetectiveArtifact(PlayerRoleWeightManager.getRoleType(role), entrySeed(role));
                SIGNATURE_ITEM_CACHE.put(cacheKey, fallback);
                return fallback;
            }
            if (entry instanceof SREModifier mod) {
                Item fallbackItem = mod.killerOnly ? TMMItems.KNIFE
                        : (mod.civilianOnly ? TMMItems.ADMISSION_TICKET : Items.COMPASS);
                ItemStack stack = fallbackItem != null ? fallbackItem.getDefaultInstance() : Items.COMPASS.getDefaultInstance();
                if (!hasRenderableItemModel(stack)) {
                    stack = Items.COMPASS.getDefaultInstance();
                }
                SIGNATURE_ITEM_CACHE.put(cacheKey, stack);
                return stack;
            }
        } catch (Throwable ignored) {
        }
        return Items.CLOCK.getDefaultInstance();
    }

    private static ItemStack pickBestStack(@Nullable List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) return ItemStack.EMPTY;
        ItemStack firstValid = ItemStack.EMPTY;
        for (ItemStack s : stacks) {
            if (s == null || s.isEmpty() || !hasRenderableItemModel(s)) continue;
            if (firstValid.isEmpty()) firstValid = s.copy();
            String p = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
            if (!p.contains("coin") && !p.contains("money")) {
                return s.copy();
            }
        }
        return firstValid;
    }

    private static ItemStack matchRegisteredItemByRolePath(SRERole role) {
        ResourceLocation id = role.identifier();
        if (id == null) return ItemStack.EMPTY;
        String rolePath = id.getPath().toLowerCase(Locale.ROOT);
        if (rolePath.isEmpty()) return ItemStack.EMPTY;
        String[] candidates = {
                rolePath,
                rolePath + "_item",
                rolePath + "_weapon",
                rolePath + "_tool",
                rolePath + "_badge"
        };
        for (String ns : new String[]{id.getNamespace(), "noellesroles", "starrailexpress", "trainmurdermystery", "habitrain_core"}) {
            for (String cand : candidates) {
                ResourceLocation itemLoc = ResourceLocation.fromNamespaceAndPath(ns, cand);
                if (BuiltInRegistries.ITEM.containsKey(itemLoc)) {
                    Item item = BuiltInRegistries.ITEM.get(itemLoc);
                    if (item != Items.AIR) {
                        ItemStack stack = item.getDefaultInstance();
                        if (hasRenderableItemModel(stack)) {
                            return stack;
                        }
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack fallbackDetectiveArtifact(int roleType, int seed) {
        int idx = Math.floorMod(seed, 6);
        Item chosen = switch (roleType) {
            case 4 -> switch (idx) { // 杀手阵营：匕首、撬锁器、撬棍、袖珍手枪、定时雷、裹尸袋
                case 0 -> TMMItems.KNIFE;
                case 1 -> TMMItems.LOCKPICK;
                case 2 -> TMMItems.CROWBAR;
                case 3 -> TMMItems.DERRINGER;
                case 4 -> TMMItems.GRENADE;
                default -> TMMItems.BODY_BAG;
            };
            case 5 -> switch (idx % 4) { // 警长/义警阵营：左轮手枪、瞄准镜、望远镜、药水瓶
                case 0 -> TMMItems.REVOLVER;
                case 1 -> TMMItems.SCOPE;
                case 2 -> Items.SPYGLASS;
                default -> Items.POTION;
            };
            case 3 -> switch (idx % 4) { // 杀手方中立：伪装面具、爆竹、撬锁器、密信
                case 0 -> TMMItems.DISGUISE_1;
                case 1 -> TMMItems.FIRECRACKER;
                case 2 -> TMMItems.LOCKPICK;
                default -> TMMItems.LETTER;
            };
            case 2 -> switch (idx % 5) { // 独立中立：怀表、信函、罗盘、望远镜、铁门钥匙
                case 0 -> Items.CLOCK;
                case 1 -> TMMItems.LETTER;
                case 2 -> Items.COMPASS;
                case 3 -> Items.SPYGLASS;
                default -> TMMItems.IRON_DOOR_KEY;
            };
            default -> switch (idx) { // 平民乘客：包厢黄铜钥匙、乘车票、玻璃药瓶、怀表、便签、提灯
                case 0 -> TMMItems.KEY;
                case 1 -> TMMItems.ADMISSION_TICKET;
                case 2 -> Items.GLASS_BOTTLE;
                case 3 -> Items.CLOCK;
                case 4 -> TMMItems.NOTE;
                default -> Items.LANTERN;
            };
        };
        ItemStack stack = chosen != null ? chosen.getDefaultInstance() : Items.CLOCK.getDefaultInstance();
        return hasRenderableItemModel(stack) ? stack : Items.CLOCK.getDefaultInstance();
    }

    public static boolean isDisabled(@Nullable Object entry) {
        if (entry instanceof SRERole role) return SREDisableManager.isRoleDisabled(role);
        if (entry instanceof SREModifier mod) return SREDisableManager.isModifierDisabled(mod);
        return false;
    }

    /** 是否在中栏使用普尔曼勃艮第红打孔车票（杀手、杀手方中立及杀手限定修饰符使用深红防伪票，其余使用象牙白防伪票）。 */
    public static boolean isPullmanBurgundyTicket(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            int t = PlayerRoleWeightManager.getRoleType(role);
            return t == 4 || t == 3;
        }
        if (entry instanceof SREModifier mod) {
            return mod.killerOnly;
        }
        return false;
    }

    /** 齿孔邮票底纹油墨配色（复用 {@link StampArt.Ink} 复古凹版邮票色系）。 */
    public static StampArt.Ink stampInkFor(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return switch (PlayerRoleWeightManager.getRoleType(role)) {
                case 4 -> StampArt.BURGUNDY;
                case 5 -> StampArt.SAPPHIRE;
                case 2 -> StampArt.OCHRE;
                case 3 -> StampArt.PLUM;
                default -> StampArt.EMERALD;
            };
        }
        if (entry instanceof SREModifier mod) {
            return mod.killerOnly ? StampArt.VERMILION : StampArt.INDIGO;
        }
        if (entry instanceof AreasSettings) return StampArt.TEAL;
        return StampArt.CHESTNUT;
    }

    /** 象牙档案纸面上的高对比复古火漆强调色（压低明度、杜绝浅底看不清的荧光色）。 */
    public static int waxColorOnPaper(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return switch (PlayerRoleWeightManager.getRoleType(role)) {
                case 4 -> 0xFF8E202C;
                case 5 -> 0xFF234B78;
                case 2 -> 0xFF96641C;
                case 3 -> 0xFF6B3268;
                default -> 0xFF215E46;
            };
        }
        if (entry instanceof SREModifier mod) {
            return mod.killerOnly ? 0xFF8E202C : 0xFF4D3E78;
        }
        if (entry instanceof AreasSettings) return 0xFF215E46;
        return 0xFF7D4B22;
    }

    /** 深色皮革与黄铜部件上的强调色。 */
    public static int accentColor(@Nullable Object entry) {
        if (entry == null) return RailArt.BRASS;
        if (entry instanceof AreasSettings) return 0xFF3E9472;
        if (entry instanceof CarriedItemEntry carried) {
            return ClientSponsorCache.isSponsorPlush(carried.item()) ? 0xFFC2748A : 0xFFD08C54;
        }
        if (entry instanceof Item it && ClientSponsorCache.isSponsorPlush(it)) return 0xFFC2748A;
        if (entry instanceof Item) return 0xFFD08C54;
        int raw = RoleUtils.getRoleOrModifierColor(entry) & 0x00FFFFFF;
        if (raw == 0) return RailArt.BRASS;
        int lifted = NocturnalMotion.liftColorHsl(0xFF000000 | raw, 0.52f, 0.64f, 0.88f);
        return TransitionFx.mixRgb(lifted, RailArt.BRASS_LIGHT, 0.08f);
    }

    public static Component factionLabel(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return switch (PlayerRoleWeightManager.getRoleType(role)) {
                case 0, 1 -> Component.translatable("display.type.role.innocent").withStyle(ChatFormatting.GREEN);
                case 2 -> Component.translatable("display.type.role.neutral").withStyle(ChatFormatting.YELLOW);
                case 3 -> Component.translatable("display.type.role.neutral_for_killer").withStyle(ChatFormatting.LIGHT_PURPLE);
                case 4 -> Component.translatable("display.type.role.killer").withStyle(ChatFormatting.RED);
                case 5 -> Component.translatable("display.type.role.vigilante").withStyle(ChatFormatting.AQUA);
                default -> Component.literal("UNKNOWN");
            };
        }
        if (entry instanceof SREModifier) {
            return Component.translatable("screen.roleintroduce.category.modifier").withStyle(ChatFormatting.LIGHT_PURPLE);
        }
        if (entry instanceof CarriedItemEntry carried) {
            return Component.translatable(carried.fromDeathSnapshot()
                    ? "screen.habitrain_core.role_archive.item_before_death"
                    : "screen.habitrain_core.role_archive.item_carried").withStyle(ChatFormatting.GOLD);
        }
        if (entry instanceof Item it && ClientSponsorCache.isSponsorPlush(it)) {
            return Component.translatable("screen.roleintroduce.category.sponsor").withStyle(ChatFormatting.LIGHT_PURPLE);
        }
        if (entry instanceof Item) {
            return Component.translatable("screen.roleintroduce.category.item").withStyle(ChatFormatting.GOLD);
        }
        if (entry instanceof AreasSettings) {
            return Component.translatable("screen.roleintroduce.detail.map_areas_settings").withStyle(ChatFormatting.GREEN);
        }
        return Component.empty();
    }

    public static String factionEnglishCode(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            return switch (PlayerRoleWeightManager.getRoleType(role)) {
                case 0, 1 -> "PASSENGER";
                case 2 -> "INDEPENDENT";
                case 3 -> "ACCOMPLICE";
                case 4 -> "ASSAILANT";
                case 5 -> "MARSHAL";
                default -> "PASSENGER";
            };
        }
        if (entry instanceof SREModifier) return "MODIFIER";
        if (entry instanceof Item || entry instanceof CarriedItemEntry) return "BAGGAGE";
        if (entry instanceof AreasSettings) return "CARRIAGE RULES";
        return "DOSSIER";
    }

    public static String safeIdentifierString(@Nullable Object entry) {
        if (entry == null) return "habitrain:unknown";
        if (entry instanceof AreasSettings) {
            return "areas:" + RoleClient.mapNameOr("current_map");
        }
        if (entry instanceof CarriedItemEntry carried) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(carried.item());
            return id != null ? id.toString() : "habitrain:unknown";
        }
        try {
            ResourceLocation id = RoleUtils.getRoleOrModifierOrItemIdentifier(entry);
            return id != null ? id.toString() : "habitrain:unknown";
        } catch (Throwable ignored) {
            return "habitrain:unknown";
        }
    }

    public static String objectType(@Nullable Object entry) {
        if (entry instanceof Item || entry instanceof CarriedItemEntry) return "item";
        if (entry instanceof SREModifier) return "modifier";
        if (entry instanceof SRERole) return "role";
        return "unknown";
    }

    public static String objectPath(@Nullable Object entry) {
        if (entry == null) return "";
        try {
            if (entry instanceof CarriedItemEntry carried) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(carried.item());
                return id != null ? id.toLanguageKey() : "";
            }
            ResourceLocation id = RoleUtils.getRoleOrModifierOrItemIdentifier(entry);
            if (id == null) return "";
            return entry instanceof Item ? id.toLanguageKey() : id.getPath();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String namespaceOf(@Nullable Object entry) {
        String full = safeIdentifierString(entry);
        int idx = full.indexOf(':');
        return idx > 0 ? full.substring(0, idx) : full;
    }

    public static String serialCode(@Nullable String identifier) {
        int h = Math.abs((identifier == null ? "HT" : identifier).hashCode());
        return String.format(Locale.ROOT, "HT-%04d", h % 10000);
    }

    public static int entrySeed(@Nullable Object entry) {
        return safeIdentifierString(entry).hashCode() * 31 + 17;
    }

    public static boolean isUntranslatedInternalFlag(@Nullable String flag, @Nullable String resolvedText) {
        if (flag == null || flag.isBlank()) return true;
        if (!flag.startsWith("inner.")) return false;
        if (resolvedText == null || resolvedText.isBlank()) return true;
        String t = resolvedText.trim();
        String upper = t.toUpperCase(Locale.ROOT);
        String rawFallback = flag.toUpperCase(Locale.ROOT).replace('_', ' ');
        return upper.startsWith("INNER.")
                || upper.equals(rawFallback)
                || t.startsWith("screen.roleintroduce.flag.")
                || t.contains("inner.");
    }

    /**
     * 解析用户界面展示用的角色/修饰符标签名称：为缺失上游翻译的内部标签（如 {@code inner.role_self_select.disabled}）
     * 提供规范本地化文案，并自动过滤仍裸露英文路径的未知 {@code inner.*} 引擎内部标记。
     */
    public static @Nullable Component resolveDisplayFlagName(@Nullable String flag) {
        if (flag == null || flag.isBlank()) return null;
        if ("inner.role_self_select.disabled".equals(flag)) {
            return Component.translatable("screen.habitrain_core.role_archive.flag_self_select_disabled");
        }
        if ("inner.role_self_select.enabled".equals(flag)) {
            return Component.translatable("screen.habitrain_core.role_archive.flag_self_select_enabled");
        }
        String key = "screen.roleintroduce.flag." + flag;
        try {
            Language lang = Language.getInstance();
            if (lang != null && lang.has(key)) {
                return Component.translatable(key);
            }
        } catch (Throwable ignored) {
        }
        Component fallback = FlagUtils.getFlagName(flag);
        String text = fallback != null ? fallback.getString() : "";
        if (isUntranslatedInternalFlag(flag, text)) {
            return null;
        }
        return fallback;
    }
}
