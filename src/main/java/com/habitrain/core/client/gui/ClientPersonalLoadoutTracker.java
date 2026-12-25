package com.habitrain.core.client.gui;

import com.habitrain.core.client.EliminatedRestPromptState;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleClient;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 客户端本局随身物品快照跟踪器。
 *
 * <p>在对局活跃且本地玩家存活（非旁观、非创造、非淘汰、非休息区）期间，持续记录本地玩家背包、副手与护甲栏中的
 * 非空物品副本（完整保留自定义名称与 Lore）。当玩家死亡掉落道具或进入 {@code /rest} 休息区清空随身物品后，
 * 自动冻结生前快照并在职业档案册中回退展示，使玩家在死亡后仍可查看自己本局持有过的物品及说明。</p>
 */
@Environment(EnvType.CLIENT)
public final class ClientPersonalLoadoutTracker {

    public record CapturedItem(ItemStack stack, boolean fromDeathSnapshot) {
    }

    private static List<ItemStack> lastAliveStacks = List.of();
    private static @Nullable ResourceLocation lastSnapshotRoleId;

    private ClientPersonalLoadoutTracker() {
    }

    public static void clear() {
        lastAliveStacks = List.of();
        lastSnapshotRoleId = null;
    }

    public static void tick(@Nullable Minecraft mc) {
        if (mc == null || mc.player == null || !RoleArchiveCatalog.isGameRunning()) {
            return;
        }
        Player player = mc.player;
        if (!isAliveParticipantForSnapshot(player)) {
            return;
        }
        captureAliveSnapshot(player);
    }

    public static List<CapturedItem> captureVisibleLoadout(@Nullable Minecraft mc) {
        if (mc == null || mc.player == null || !RoleArchiveCatalog.isGameRunning()) {
            return List.of();
        }
        Player player = mc.player;
        if (isAliveParticipantForSnapshot(player)) {
            captureAliveSnapshot(player);
            return mergeLoadoutEntries(lastAliveStacks, List.of(),
                    ClientPersonalLoadoutTracker::stackIdentityKey,
                    (stack, fromSnap) -> new CapturedItem(stack.copy(), fromSnap));
        }
        List<ItemStack> remainingLive = extractInventoryStacks(player);
        return mergeLoadoutEntries(remainingLive, lastAliveStacks,
                ClientPersonalLoadoutTracker::stackIdentityKey,
                (stack, fromSnap) -> new CapturedItem(stack.copy(), fromSnap));
    }

    static boolean shouldSnapshotAlive(boolean gameRunning, boolean hasRole, boolean spectator,
                                       boolean creative, boolean eliminated, boolean resting) {
        return gameRunning && hasRole && !spectator && !creative && !eliminated && !resting;
    }

    static <T, R> List<R> mergeLoadoutEntries(@Nullable List<T> liveEntries,
                                              @Nullable List<T> frozenEntries,
                                              Function<T, String> keyExtractor,
                                              BiFunction<T, Boolean, R> factory) {
        Map<String, R> merged = new LinkedHashMap<>();
        if (liveEntries != null) {
            for (T entry : liveEntries) {
                if (entry == null) continue;
                String key = keyExtractor.apply(entry);
                if (key == null || key.isEmpty()) continue;
                merged.putIfAbsent(key, factory.apply(entry, false));
            }
        }
        if (frozenEntries != null) {
            for (T entry : frozenEntries) {
                if (entry == null) continue;
                String key = keyExtractor.apply(entry);
                if (key == null || key.isEmpty()) continue;
                merged.putIfAbsent(key, factory.apply(entry, true));
            }
        }
        return List.copyOf(merged.values());
    }

    static String stackIdentityKey(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String name = stack.getHoverName().getString();
        return itemId + "|" + name;
    }

    private static boolean isAliveParticipantForSnapshot(Player player) {
        SRERole role = RoleClient.game() != null ? RoleClient.game().getRole(player) : null;
        return shouldSnapshotAlive(
                RoleArchiveCatalog.isGameRunning(),
                role != null,
                player.isSpectator(),
                player.isCreative(),
                EliminatedRestPromptState.isEliminated(),
                EliminatedRestPromptState.isResting());
    }

    private static void captureAliveSnapshot(Player player) {
        SRERole role = RoleClient.game() != null ? RoleClient.game().getRole(player) : null;
        ResourceLocation roleId = role != null ? role.identifier() : null;
        List<ItemStack> current = extractInventoryStacks(player);
        if (!current.isEmpty() || !java.util.Objects.equals(roleId, lastSnapshotRoleId)) {
            lastAliveStacks = current;
            lastSnapshotRoleId = roleId;
        }
    }

    private static List<ItemStack> extractInventoryStacks(Player player) {
        Inventory inv = player.getInventory();
        if (inv == null) return List.of();
        List<ItemStack> out = new ArrayList<>();
        appendNonEmpty(out, inv.items);
        appendNonEmpty(out, inv.offhand);
        appendNonEmpty(out, inv.armor);
        return out;
    }

    private static void appendNonEmpty(List<ItemStack> target, List<ItemStack> source) {
        for (ItemStack stack : source) {
            if (stack != null && !stack.isEmpty()) {
                target.add(stack.copy());
            }
        }
    }
}
