package com.habitrain.core.api.role.v2;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * 标准跨模组角色机制免疫标签注册与查询中心（置于 L2 habitrain_core sourceSets.api）。
 *
 * <p>彻底根治跨兄弟角色包软兼容 Mixin 反模式：
 * <ul>
 *   <li>Paths-Role-Addon 灵梦只需注册免疫 {@link #DUEL}, {@link #DEVOUR}, {@link #CUPID_LINK}, {@link #OOB_FORCE_KILL}，
 *       即可直接物理删除 {@code pathsrole.cowboy.mixins.json} 与 {@code pathsrole.habi_role_port.mixins.json}！</li>
 *   <li>habi-role-port 德古拉注册免疫 {@link #HANDCUFFS}，直接删除 {@code VampireHandcuffImmunityMixin}。</li>
 * </ul>
 */
public final class MechanicIds {

    public static final ResourceLocation HANDCUFFS      = id("handcuffs");
    public static final ResourceLocation DUEL           = id("western_duel");
    public static final ResourceLocation DEVOUR         = id("pelican_or_taotie_devour");
    public static final ResourceLocation CUPID_LINK     = id("cupid_link");
    public static final ResourceLocation POISON         = id("food_or_syringe_poison");
    public static final ResourceLocation DEATH_PENALTY  = id("death_penalty");
    public static final ResourceLocation OOB_FORCE_KILL = id("out_of_bounds_force_kill");
    public static final ResourceLocation INSTINCT_SCAN  = id("instinct_highlight_scan");

    private static final Map<ResourceLocation, Set<ResourceLocation>> STATIC_ROLE_IMMUNITIES = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, BiPredicate<Player, ResourceLocation>> DYNAMIC_GUARDS = new ConcurrentHashMap<>();

    private MechanicIds() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("habitrain_core", path);
    }

    /** 角色注册期声明静态机制免疫集合 */
    public static void registerRoleImmunities(ResourceLocation roleId, Set<ResourceLocation> mechanicIds) {
        Objects.requireNonNull(roleId, "roleId");
        Objects.requireNonNull(mechanicIds, "mechanicIds");
        STATIC_ROLE_IMMUNITIES.put(roleId, Set.copyOf(mechanicIds));
    }

    /** 注册条件动态免疫断言（例如：仅在灵梦结界激活或特定阶段期间免疫） */
    public static void registerDynamicImmunity(
            ResourceLocation guardId,
            BiPredicate<Player, ResourceLocation> isImmunePredicate
    ) {
        Objects.requireNonNull(guardId, "guardId");
        Objects.requireNonNull(isImmunePredicate, "isImmunePredicate");
        DYNAMIC_GUARDS.put(guardId, isImmunePredicate);
    }

    /** 任意模组发起机制前统一调用查询，无需 import 对方角色包任何类 */
    public static boolean isImmune(Player target, ResourceLocation targetCurrentRoleId, ResourceLocation mechanicId) {
        Set<ResourceLocation> staticSet = STATIC_ROLE_IMMUNITIES.getOrDefault(targetCurrentRoleId, Collections.emptySet());
        if (staticSet.contains(mechanicId)) {
            return true;
        }
        for (BiPredicate<Player, ResourceLocation> dynamicGuard : DYNAMIC_GUARDS.values()) {
            if (dynamicGuard.test(target, mechanicId)) {
                return true;
            }
        }
        return false;
    }
}
