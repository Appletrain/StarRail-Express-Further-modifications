package com.habitrain.core.game.sre.role.component;

import io.wifi.starrailexpress.contract.economy.EconomyEvents.LedgerCategory;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.role.rules.FlowerGifts;
import com.habitrain.core.game.sre.role.HabiRoleItems;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.ServerAimTargeting;
import io.wifi.starrailexpress.api.RoleComponent;
import io.wifi.starrailexpress.api.RoleSkill;
import io.wifi.starrailexpress.cca.SREArmorPlayerComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.NotNull;
import org.ladysnake.cca.api.v3.component.ComponentKey;
import org.ladysnake.cca.api.v3.component.ComponentRegistry;
import org.ladysnake.cca.api.v3.component.tick.ServerTickingComponent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 卖花女：赠送花束、静止落叶计时、死亡回收赠花护盾。
 */
public final class FlowerGirlComponent implements RoleComponent, ServerTickingComponent {
    public static final ComponentKey<FlowerGirlComponent> KEY = ComponentRegistry.getOrCreate(
            HabiTrainCore.id("flower_girl"), FlowerGirlComponent.class);

    public static final int STILL_SECONDS = FlowerGifts.STILL_SECONDS;
    public static final int GLOW_SECONDS = FlowerGifts.GLOW_SECONDS;
    public static final int GOLD_REWARD = FlowerGifts.GOLD_REWARD;
    /** 赠送花束技能冷却（成功赠送 / 目标已有花束 共用）。 */
    public static final int GIFT_CD_SECONDS = FlowerGifts.GIFT_CD_SECONDS;
    public static final int MELEE_IMMUNE_SECONDS = FlowerGifts.MELEE_IMMUNE_SECONDS;
    public static final int PEPPER_SPRAY_CD_SECONDS = FlowerGifts.PEPPER_SPRAY_CD_SECONDS;

    private final Player player;

    private final FlowerGifts gifts = new FlowerGifts();

    /** 全服近战免疫截止 gameTime（按玩家 UUID 存于该组件所属卖花女不合适；用静态弱表） */
    private static final Map<UUID, Long> MELEE_IMMUNE_UNTIL = new ConcurrentHashMap<>();

    public FlowerGirlComponent(Player player) {
        this.player = player;
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    public static void setMeleeImmune(Player target, long untilGameTime) {
        if (target != null) {
            MELEE_IMMUNE_UNTIL.put(target.getUUID(), untilGameTime);
        }
    }

    public static boolean isMeleeImmune(Player target) {
        if (target == null || target.level() == null) return false;
        Long until = MELEE_IMMUNE_UNTIL.get(target.getUUID());
        if (until == null) return false;
        if (target.level().getGameTime() >= until) {
            MELEE_IMMUNE_UNTIL.remove(target.getUUID());
            return false;
        }
        return true;
    }

    public static void clearMeleeImmune() {
        MELEE_IMMUNE_UNTIL.clear();
    }

    public static boolean useGift(RoleSkill.RoleSkillContext ctx) {
        ServerPlayer self = ctx.player();
        if (self == null || self.isSpectator()) return false;
        if (!HabiRoles.isHabiRole(self, HabiRoles.FLOWER_GIRL)) return false;

        ServerPlayer target = resolveTarget(self, ctx.target());
        if (target == null || target.getUUID().equals(self.getUUID())) {
            return false;
        }
        if (!HabiRoleItems.consumeBouquet(self)) {
            return false;
        }

        FlowerGirlComponent comp = KEY.get(self);
        if (HabiRoleItems.playerHasBouquet(target)) {
            // 已有花束：消耗花束；技能 CD 由注册 cooldownSeconds(30) 结算
            return true;
        }

        // 目标获得花束物品
        org.agmas.noellesroles.utils.RoleUtils.giveOrDropItem(target, HabiRoleItems.createBouquet(1));

        // 馨香护盾
        try {
            SREArmorPlayerComponent armor = SREArmorPlayerComponent.KEY.get(target);
            if (armor != null) {
                int floor = armor.getArmor();
                armor.addArmor();
                if (comp != null) {
                    comp.gifts.addShield(target.getUUID(), floor);
                }
            }
        } catch (Throwable ignored) {}

        // 追踪静止
        if (comp != null) {
            comp.gifts.track(target.getUUID(), target.position());
        }
        return true;
    }

    private static ServerPlayer resolveTarget(ServerPlayer self, UUID targetId) {
        return ServerAimTargeting.resolve(self, targetId, 6.0D);
    }

    @Override
    public void serverTick() {
        if (!(player instanceof ServerPlayer self) || self.level().isClientSide) return;
        if (!HabiRoles.isHabiRole(self, HabiRoles.FLOWER_GIRL)) return;

        pruneConsumedShields(self.level());

        gifts.tick(id -> self.level().getPlayerByUUID(id) instanceof ServerPlayer target
                        && !target.isSpectator() ? target : null,
                ServerPlayer::position, target -> onStillReward(self, target));
    }

    private void onStillReward(ServerPlayer flowerGirl, ServerPlayer target) {
        // 落叶
        tryPlaceFallenLeaves(target);
        // 金币
        try {
            SREPlayerShopComponent shop = SREPlayerShopComponent.KEY.get(flowerGirl);
            if (shop != null) shop.award(GOLD_REWARD, LedgerCategory.MODIFIER_EFFECT);
        } catch (Throwable ignored) {}
        // 透视轮廓 60s
        gifts.highlight(target.getUUID(), target.level().getGameTime());
        sync();
    }

    private static void tryPlaceFallenLeaves(ServerPlayer target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        Block block = BuiltInRegistries.BLOCK.get(HabiRoleItems.FALLEN_LEAVES_ID);
        if (block == null || block == Blocks.AIR) return;
        BlockPos feet = target.blockPosition();
        BlockPos above = feet.above();
        // 覆盖脚下方块：优先放在 feet，若 feet 已被非空气半砖/地毯占用则尝试 feet.above()
        if (level.getBlockState(feet).canBeReplaced()) {
            level.setBlock(feet, block.defaultBlockState(), 3);
        } else if (level.getBlockState(above).canBeReplaced()) {
            level.setBlock(above, block.defaultBlockState(), 3);
        }
    }

    /** 卖花女死亡：仅回收其赠花对象的花束、馨香护盾与发光。 */
    public static void revokeGifts(ServerPlayer flowerGirl) {
        if (flowerGirl == null || !(flowerGirl.level() instanceof ServerLevel level)) return;
        FlowerGirlComponent comp;
        try {
            comp = KEY.get(flowerGirl);
        } catch (Throwable ignored) {
            return;
        }
        comp.pruneConsumedShields(level);
        for (UUID id : comp.gifts.recipients()) {
            if (!(level.getPlayerByUUID(id) instanceof ServerPlayer p)) continue;
            boolean otherFlowerGirlGifted = isGiftedByOtherAliveFlowerGirl(level, flowerGirl, id);
            // 移除此卖花女赠送的花束物品
            if (!otherFlowerGirlGifted) {
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    if (HabiRoleItems.isBouquet(p.getInventory().getItem(i))) {
                        p.getInventory().setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
                    }
                }
            } else {
                HabiRoleItems.consumeBouquet(p);
            }
            // 只收回尚未消耗的馨香护盾层，不动其他来源的护盾
            int intact = comp.gifts.intactShields(id);
            if (intact > 0) {
                try {
                    SREArmorPlayerComponent armor = SREArmorPlayerComponent.KEY.get(p);
                    if (armor != null) armor.removeArmor(Math.min(intact, armor.getArmor()));
                } catch (Throwable ignored) {}
            }
        }
        comp.gifts.clear();
        comp.sync();
        MELEE_IMMUNE_UNTIL.remove(flowerGirl.getUUID());
    }

    private static boolean isGiftedByOtherAliveFlowerGirl(ServerLevel level, ServerPlayer dying, UUID targetId) {
        for (ServerPlayer sp : level.players()) {
            if (sp == dying || !ServerAimTargeting.isAliveParticipant(sp)) continue;
            if (!HabiRoles.isHabiRole(sp, HabiRoles.FLOWER_GIRL)) continue;
            try {
                FlowerGirlComponent other = KEY.get(sp);
                if (other != null && other.gifts.recipients().contains(targetId)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** 护盾数已跌到垫底层数及以下的馨香护盾层视为已消耗，移出追踪。目标离线时保持原状。 */
    private void pruneConsumedShields(net.minecraft.world.level.Level level) {
        gifts.observeShields(id -> {
            if (!(level.getPlayerByUUID(id) instanceof ServerPlayer target)) return null;
            try {
                return SREArmorPlayerComponent.KEY.get(target).getArmor();
            } catch (Throwable ignored) {
                return null;
            }
        });
    }

    @Override
    public void init() {
        clear();
    }

    @Override
    public void clear() {
        if (gifts.clear()) sync();
    }

    public boolean highlights(UUID target) {
        return gifts.highlights(target, player.level().getGameTime());
    }

    public void sync() {
        if (player instanceof ServerPlayer) KEY.sync(player);
    }

    @Override
    public void writeToSyncNbt(@NotNull CompoundTag tag, HolderLookup.Provider registryLookup) {
        gifts.writeToSyncNbt(tag, player.level().getGameTime());
    }

    @Override
    public void readFromSyncNbt(@NotNull CompoundTag tag, HolderLookup.Provider registryLookup) {
        gifts.readFromSyncNbt(tag);
    }

    @Override
    public void writeToNbt(@NotNull CompoundTag tag, HolderLookup.Provider registryLookup) {
        gifts.writeToNbt(tag, player.level().getGameTime());
    }

    @Override
    public void readFromNbt(@NotNull CompoundTag tag, HolderLookup.Provider registryLookup) {
        gifts.readFromNbt(tag);
    }
}
