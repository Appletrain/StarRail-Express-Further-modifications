package com.habitrain.core.role.rules;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** Per-giver progress, unspent shield layers and the owner-only highlight view. */
public final class FlowerGifts {
    public static final int BOUQUET_PRICE = 200;
    public static final int SPRAY_PRICE = 150;
    public static final int STILL_SECONDS = 5;
    public static final int GLOW_SECONDS = 60;
    public static final int GOLD_REWARD = 50;
    /** 赠送花束技能冷却（成功赠送 / 目标已有花束 共用）。 */
    public static final int GIFT_CD_SECONDS = 30;
    public static final int MELEE_IMMUNE_SECONDS = 5;
    public static final int PEPPER_SPRAY_CD_SECONDS = 30;

    /** 目标 UUID → 已静止 tick 计数（仅当此卖花女赠送后追踪） */
    private final Map<UUID, Integer> stillTicks = new HashMap<>();
    private final Map<UUID, Vec3> lastPos = new HashMap<>();
    private final Map<UUID, Boolean> rewarded = new HashMap<>();
    private final Map<UUID, Long> rewardedGlowUntil = new HashMap<>();
    /**
     * 目标 UUID → 各层未消耗馨香护盾的"垫底层数"（赠花前目标已有的护盾层数）。
     * 护盾按栈处理：后加的层先被消耗，目标护盾数跌到 ≤ 垫底层数即视为该层馨香护盾已消耗。
     * 护盾可能经由击杀抵挡、狙击、限时盾到期等多条上游路径被扣减，故每 tick 观察层数而非拦截扣减调用。
     */
    private final Map<UUID, List<Integer>> shieldFloors = new HashMap<>();

    public void track(UUID target, Vec3 position) {
        stillTicks.put(target, 0);
        lastPos.put(target, position);
        rewarded.put(target, false);
    }

    public void addShield(UUID target, int floor) {
        shieldFloors.computeIfAbsent(target, ignored -> new ArrayList<>()).add(floor);
    }

    public void observeShields(Function<UUID, Integer> remaining) {
        shieldFloors.forEach((id, floors) -> {
            if (floors.isEmpty()) return;
            var current = remaining.apply(id);
            if (current != null) floors.removeIf(floor -> current <= floor);
        });
    }

    public int intactShields(UUID target) {
        return shieldFloors.getOrDefault(target, List.of()).size();
    }

    public Set<UUID> recipients() {
        var ids = new HashSet<>(rewarded.keySet());
        ids.addAll(shieldFloors.keySet());
        return ids;
    }

    public <T> void tick(Function<UUID, T> participant, Function<T, Vec3> position, Consumer<T> award) {
        var iterator = stillTicks.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var id = entry.getKey();
            if (Boolean.TRUE.equals(rewarded.get(id))) continue;
            var target = participant.apply(id);
            if (target == null) {
                iterator.remove();
                lastPos.remove(id);
                continue;
            }
            Vec3 current = position.apply(target);
            Vec3 previous = lastPos.put(id, current);
            int ticks = previous == null || previous.distanceToSqr(current) < 0.01 ? entry.getValue() + 1 : 0;
            entry.setValue(ticks);
            if (ticks >= STILL_SECONDS * 20) {
                award.accept(target);
                rewarded.put(id, true);
            }
        }
    }

    public void highlight(UUID target, long now) {
        rewardedGlowUntil.put(target, now + GLOW_SECONDS * 20L);
    }

    public boolean highlights(UUID target, long now) {
        return rewardedGlowUntil.getOrDefault(target, 0L) > now;
    }

    public boolean clear() {
        shieldFloors.clear();
        stillTicks.clear();
        lastPos.clear();
        rewarded.clear();
        boolean changed = !rewardedGlowUntil.isEmpty();
        rewardedGlowUntil.clear();
        return changed;
    }

    // RoleComponent.shouldSyncWith limits this view to the giver.
    public void writeToSyncNbt(CompoundTag tag, long now) {
        ListTag entries = new ListTag();
        rewardedGlowUntil.forEach((id, until) -> {
            if (!highlights(id, now)) return;
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Id", id);
            entry.putLong("Until", until);
            entries.add(entry);
        });
        tag.put("Highlights", entries);
    }

    public void readFromSyncNbt(CompoundTag tag) {
        rewardedGlowUntil.clear();
        ListTag entries = tag.getList("Highlights", 10);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (entry.hasUUID("Id")) rewardedGlowUntil.put(entry.getUUID("Id"), entry.getLong("Until"));
        }
    }

    public void writeToNbt(CompoundTag tag, long now) {
        ListTag still = new ListTag();
        for (Map.Entry<UUID, Integer> e : stillTicks.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            CompoundTag line = new CompoundTag();
            line.putUUID("Id", e.getKey());
            line.putInt("Ticks", e.getValue());
            still.add(line);
        }
        tag.put("StillTicks", still);
        ListTag rewardedTag = new ListTag();
        for (Map.Entry<UUID, Boolean> e : rewarded.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            CompoundTag line = new CompoundTag();
            line.putUUID("Id", e.getKey());
            line.putBoolean("Rewarded", e.getValue());
            rewardedTag.add(line);
        }
        tag.put("Rewarded", rewardedTag);
        ListTag shieldTag = new ListTag();
        for (Map.Entry<UUID, List<Integer>> e : shieldFloors.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            CompoundTag line = new CompoundTag();
            line.putUUID("Id", e.getKey());
            line.putIntArray("Floors", e.getValue());
            shieldTag.add(line);
        }
        tag.put("ShieldFloors", shieldTag);
        writeToSyncNbt(tag, now);
    }

    public void readFromNbt(CompoundTag tag) {
        shieldFloors.clear();
        stillTicks.clear();
        lastPos.clear();
        rewarded.clear();
        readFromSyncNbt(tag);
        if (tag.contains("ShieldFloors", Tag.TAG_LIST)) {
            ListTag shieldTag = tag.getList("ShieldFloors", Tag.TAG_COMPOUND);
            for (int i = 0; i < shieldTag.size(); i++) {
                CompoundTag line = shieldTag.getCompound(i);
                if (!line.hasUUID("Id")) continue;
                List<Integer> floors = new ArrayList<>();
                for (int floor : line.getIntArray("Floors")) floors.add(floor);
                shieldFloors.put(line.getUUID("Id"), floors);
            }
        }
        if (tag.contains("StillTicks", Tag.TAG_LIST)) {
            ListTag still = tag.getList("StillTicks", Tag.TAG_COMPOUND);
            for (int i = 0; i < still.size(); i++) {
                CompoundTag line = still.getCompound(i);
                if (!line.hasUUID("Id")) continue;
                stillTicks.put(line.getUUID("Id"), line.getInt("Ticks"));
            }
        }
        if (tag.contains("Rewarded", Tag.TAG_LIST)) {
            ListTag rewardedTag = tag.getList("Rewarded", Tag.TAG_COMPOUND);
            for (int i = 0; i < rewardedTag.size(); i++) {
                CompoundTag line = rewardedTag.getCompound(i);
                if (!line.hasUUID("Id")) continue;
                rewarded.put(line.getUUID("Id"), line.getBoolean("Rewarded"));
            }
        }
    }
}
