package com.habitrain.core.client.gui;

import com.habitrain.core.game.sre.role.SreRoleResolver;
import io.wifi.starrailexpress.api.AreasSettings;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.data.ClientSponsorCache;
import io.wifi.starrailexpress.client.util.PinYinUtils;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.game.roles.SpecialGameModeRoles;
import io.wifi.starrailexpress.index.TMMDescItems;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import org.agmas.harpymodloader.SREDisableManager;
import org.agmas.harpymodloader.component.WorldModifierComponent;
import org.agmas.harpymodloader.modded_murder.PlayerRoleWeightManager;
import org.agmas.harpymodloader.modifiers.HMLModifiers;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.agmas.noellesroles.Noellesroles;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.agmas.noellesroles.init.RoleShopHandler;
import org.agmas.noellesroles.role.ModMeetingRoles;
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
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * 乘员名录的数据目录、筛选规则、历史栈与视觉配色解析。
 *
 * <p>完整承接原上游角色介绍的全部 9 大分类、模式切换、标签筛选、拼音/ID 检索、
 * 孤儿角色隐藏、商店注册兜底以及 {@code habitrain-core} 的 {@link SreRoleResolver} 可见性过滤。</p>
 */
@Environment(EnvType.CLIENT)
public final class RoleArchiveCatalog {

    public enum FilterMode {
        ALL("screen.roleintroduce.mode.all", 0xFF4BE3F5),
        CURRENT("screen.roleintroduce.mode.current", 0xFF3CE39D),
        MURDER("screen.roleintroduce.mode.murder", 0xFFFF5E78),
        FILTER("screen.roleintroduce.mode.flag", 0xFFFFBE55);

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

    public static final List<Category> CATEGORIES = List.of(
            new Category("all", "screen.roleintroduce.category.all", 0xFF7CC8FF, item -> true),
            new Category("innocent", "display.type.role.innocent", 0xFF3CE39D,
                    item -> item instanceof SRERole r && isInnocentType(PlayerRoleWeightManager.getRoleType(r))),
            new Category("vigilante", "display.type.role.vigilante", 0xFF38D6F5,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 5),
            new Category("neutral", "display.type.role.neutral", 0xFFFFCA57,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 2),
            new Category("neutral_killer", "display.type.role.neutral_for_killer", 0xFFD17BFF,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 3),
            new Category("killer", "display.type.role.killer", 0xFFFF5268,
                    item -> item instanceof SRERole r && PlayerRoleWeightManager.getRoleType(r) == 4),
            new Category("modifier", "screen.roleintroduce.category.modifier", 0xFF9188FF,
                    item -> item instanceof SREModifier),
            new Category("item", "screen.roleintroduce.category.item", 0xFFFF9E5E,
                    item -> item instanceof Item),
            new Category("other", "screen.roleintroduce.category.other", 0xFFFF7EB6,
                    item -> (item instanceof Item it && ClientSponsorCache.isSponsorPlush(it))
                            || item instanceof AreasSettings)
    );

    /** 条目所属的首个具体分类 ID（跳过 {@code all}），用于在详情与分类栏定位对应标识。 */
    public static String categoryIdOf(@Nullable Object entry) {
        if (entry == null) return "all";
        if (entry instanceof Item it && ClientSponsorCache.isSponsorPlush(it)) return "other";
        for (int i = 1; i < CATEGORIES.size(); i++) {
            Category c = CATEGORIES.get(i);
            try {
                if (c.filter().test(entry)) return c.id();
            } catch (Throwable ignored) {
                // 分类判定依赖上游运行时数据，异常时回退到通用符号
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

    private final List<SRERole> availableRoles = new ArrayList<>();
    private final List<Object> filteredEntries = new ArrayList<>();
    private final Set<String> filterFlags = new LinkedHashSet<>();
    private final Deque<HistoryStep> history = new ArrayDeque<>();
    private final Map<String, Integer> categoryCounts = new HashMap<>();

    private FilterMode mode = FilterMode.ALL;
    private int categoryIndex = 0;
    private String searchQuery = "";

    public RoleArchiveCatalog() {
        ensureShopRegistered();
        reloadAvailableRoles();
    }

    private static void ensureShopRegistered() {
        if (!RoleShopHandler.haveRegistered) {
            RoleShopHandler.shopRegister();
        }
    }

    public void reloadAvailableRoles() {
        availableRoles.clear();
        List<SRERole> raw = Noellesroles.getAllRolesSorted(true);
        if (raw != null) {
            availableRoles.addAll(SreRoleResolver.visibleRegistryRoles(raw));
        }
    }

    public @Nullable Object normalizeEntry(@Nullable Object entry) {
        if (entry instanceof SRERole role) {
            SRERole resolved = SreRoleResolver.resolve(role);
            return resolved != null ? resolved : role;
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

    public Set<String> filterFlags() {
        return filterFlags;
    }

    public void setFilterFlags(Collection<String> nextFlags) {
        filterFlags.clear();
        if (nextFlags != null) {
            filterFlags.addAll(nextFlags);
        }
    }

    public boolean hasActiveFilters() {
        return !searchQuery.isEmpty() || mode != FilterMode.ALL || !filterFlags.isEmpty() || categoryIndex != 0;
    }

    public void resetAllFilters() {
        this.searchQuery = "";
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
        return SREClient.gameComponent != null && SREClient.gameComponent.isRunning();
    }

    public static boolean canUseCurrentMode(@Nullable Minecraft mc) {
        return isGameRunning() && mc != null && mc.player != null
                && SREClient.gameComponent.getRole(mc.player) != null;
    }

    /** 重算所有符合当前模式与搜索词的条目，并刷新各分类角标计数与当前过滤列表。 */
    public void refresh(@Nullable Minecraft mc) {
        filteredEntries.clear();
        categoryCounts.clear();
        for (Category c : CATEGORIES) {
            categoryCounts.put(c.id(), 0);
        }

        List<Object> modeMatched = new ArrayList<>();
        Set<Object> seen = new LinkedHashSet<>();

        for (SRERole role : availableRoles) {
            if (!matchesRoleMode(mc, role) || shouldHideOrphanRole(mc, role)) continue;
            String name = RoleUtils.getRoleName(role).getString();
            String id = role.identifier() != null ? role.identifier().toString() : "";
            if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(role)) {
                modeMatched.add(role);
            }
        }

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

        if (mode == FilterMode.CURRENT && SREClient.areaComponent != null && SREClient.areaComponent.areasSettings != null) {
            AreasSettings settings = SREClient.areaComponent.areasSettings;
            String name = Component.translatable("screen.roleintroduce.detail.map_areas_settings").getString();
            if (matchesSearch(searchQuery, name, "areas:areas_settings", PinYinUtils::contains) && seen.add(settings)) {
                modeMatched.add(settings);
            }
        }

        for (Item plush : ClientSponsorCache.getPlushItems()) {
            String name = plush.getDescription().getString();
            String id = BuiltInRegistries.ITEM.getKey(plush).toString();
            if (matchesSearch(searchQuery, name, id, PinYinUtils::contains) && seen.add(plush)) {
                modeMatched.add(plush);
            }
        }

        Category activeCat = currentCategory();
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
                if (player == null || SREClient.gameComponent == null) yield false;
                SRERole nowRole = SREClient.gameComponent.getRole(player);
                yield nowRole != null && RoleUtils.compareRole(role, nowRole);
            }
        };
    }

    private boolean shouldHideOrphanRole(@Nullable Minecraft mc, @Nullable SRERole role) {
        if (role == null) return true;
        boolean orphan = RoleUtils.compareRole(role, ModMeetingRoles.MISSIONARY)
                || RoleUtils.compareRole(role, SpecialGameModeRoles.CUSTOM_PENDING)
                || RoleUtils.compareRole(role, SpecialGameModeRoles.SEEKER)
                || RoleUtils.compareRole(role, SpecialGameModeRoles.DIRT);
        if (!orphan) return false;
        Player player = mc != null ? mc.player : null;
        if (player != null && SREClient.gameComponent != null && SREClient.gameComponent.isRunning()) {
            SRERole currentRole = SREClient.gameComponent.getRole(player);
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
                if (player == null || SREClient.modifierComponent == null) yield false;
                if (!(GameUtils.isPlayerSpectatingOrCreative(player) && !DeathPenaltyComponent.hasStrictPenalty(player))) {
                    if (WorldModifierComponent.isHiddenModifier(mod)) yield false;
                }
                yield SREClient.modifierComponent.isModifier(player, mod);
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

    // ==================== 视觉元信息映射 ====================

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

    public static boolean isDisabled(@Nullable Object entry) {
        if (entry instanceof SRERole role) return SREDisableManager.isRoleDisabled(role);
        if (entry instanceof SREModifier mod) return SREDisableManager.isModifierDisabled(mod);
        return false;
    }

    public static int accentColor(@Nullable Object entry) {
        if (entry == null) return DecoArt.CYAN;
        if (entry instanceof AreasSettings) return DecoArt.EMERALD;
        if (entry instanceof Item it && ClientSponsorCache.isSponsorPlush(it)) return 0xFFFF7EB6;
        if (entry instanceof Item) return 0xFFFF9E5E;
        int raw = RoleUtils.getRoleOrModifierColor(entry) & 0x00FFFFFF;
        if (raw == 0) return DecoArt.CYAN_SOFT;
        // 避免过暗角色色在冷灰蓝磨砂底上发闷，向冷瓷白提亮下限
        int r = (raw >>> 16) & 0xFF;
        int g = (raw >>> 8) & 0xFF;
        int b = raw & 0xFF;
        if (r + g + b < 135) {
            return TransitionFx.mixRgb(0xFF000000 | raw, DecoArt.CYAN_SOFT, 0.42f);
        }
        return 0xFF000000 | raw;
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
                case 0, 1 -> "INNOCENT";
                case 2 -> "NEUTRAL";
                case 3 -> "ALLIED";
                case 4 -> "KILLER";
                case 5 -> "VIGILANTE";
                default -> "PASSENGER";
            };
        }
        if (entry instanceof SREModifier) return "MODIFIER";
        if (entry instanceof Item) return "CARRY-ON";
        if (entry instanceof AreasSettings) return "ROUTE MAP";
        return "ARCHIVE";
    }

    public static String safeIdentifierString(@Nullable Object entry) {
        if (entry == null) return "habitrain:unknown";
        if (entry instanceof AreasSettings) {
            String mapName = (SREClient.areaComponent != null && SREClient.areaComponent.mapName != null
                    && !SREClient.areaComponent.mapName.isBlank())
                    ? SREClient.areaComponent.mapName
                    : "current_map";
            return "areas:" + mapName;
        }
        try {
            ResourceLocation id = RoleUtils.getRoleOrModifierOrItemIdentifier(entry);
            return id != null ? id.toString() : "habitrain:unknown";
        } catch (Throwable ignored) {
            return "habitrain:unknown";
        }
    }

    public static String objectType(@Nullable Object entry) {
        if (entry instanceof Item) return "item";
        if (entry instanceof SREModifier) return "modifier";
        if (entry instanceof SRERole) return "role";
        return "unknown";
    }

    public static String objectPath(@Nullable Object entry) {
        if (entry == null) return "";
        try {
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
}
