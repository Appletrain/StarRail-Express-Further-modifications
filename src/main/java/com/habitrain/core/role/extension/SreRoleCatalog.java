package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v2.MechanicIds;
import io.wifi.starrailexpress.contract.match.PlayerRuleEvents;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.SkillTargetGuardApi;
import com.habitrain.core.api.role.v2.client.RoleClientExtensionApi;
import com.habitrain.core.api.role.v2.client.RoleSkinKind;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.habitrain.core.internal.FailurePolicy;
import com.habitrain.core.role.client.RoleClientExtensionRegistry;
import com.habitrain.core.role.legacy.LegacyRoleScan;
import com.habitrain.core.role.state.RuntimeRoleServer;
import io.wifi.starrailexpress.api.RoleCatalog;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.contract.role.RoleCatalogBridgeSpi;
import io.wifi.starrailexpress.contract.role.RoleCatalogBridgeSpi.TargetVerdict;
import io.wifi.starrailexpress.util.ShopEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.agmas.harpymodloader.commands.RoleCountManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** SRE consults this view on every read so lobby/round overlay swaps take effect immediately. */
abstract class SreRoleCatalog implements RoleCatalog {
    private static final Logger LOG = LoggerFactory.getLogger("habitrain_core/role_catalog");

    public static void install() {
        RoleCatalogBridgeSpi.installBridge((RoleExtensionServiceImpl)
                com.habitrain.core.api.role.v2.RoleExtensionApi.instance());
        // Initializers that ran before Core could not report their registrations to the listener.
        TMMRoles.ROLES.forEach((id, role) -> {
            if (!role.registeredNatively()) LegacyRoleScan.INSTANCE.record(id, "pre-bootstrap");
        });
        PlayerRuleEvents.ALLOW_TARGET.register((actor, target, interaction) -> {
            var role = SREGameWorldComponent.KEY.get(target.level()).getRole(target);
            return role == null || !MechanicIds.isImmune(target, role.identifier(), switch (interaction) {
                case DEVOUR -> MechanicIds.DEVOUR;
                case CUPID_LINK -> MechanicIds.CUPID_LINK;
            });
        });
        RoleCatalogBridgeSpi.registerTargetValidator(ctx -> {
            boolean blocked = ctx.clientSidePreview()
                    ? SkillTargetGuardApi.isClientTargetEntityBlocked(ctx.candidateTarget())
                    : SkillTargetGuardApi.isServerTargetBlocked(ctx.actor(), ctx.targetUuid());
            return blocked ? new TargetVerdict.Blocked(null) : TargetVerdict.ALLOWED;
        });
    }

    @Override public boolean allowNativeRole(ResourceLocation roleId) {
        return !ConfigManager.getInstance().blocksLegacyRoleNamespace(roleId.getNamespace());
    }

    @Override public boolean onLegacyRoleRegisterAttempt(ResourceLocation roleId) {
        if (roleId != null && !allowNativeRole(roleId)) return false;
        String source = StackWalker.getInstance().walk(stream -> stream
                .filter(frame -> !frame.getClassName().equals(SreRoleCatalog.class.getName()))
                .filter(frame -> !frame.getClassName().equals(RoleExtensionServiceImpl.class.getName()))
                .filter(frame -> !frame.getClassName().equals(TMMRoles.class.getName())
                        || "<clinit>".equals(frame.getMethodName()))
                .findFirst().map(StackWalker.StackFrame::getClassName).orElse("unknown"));
        LegacyRoleScan.INSTANCE.record(roleId, source);
        return true;
    }

    @Override public Component displayName(SRERole role) {
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        return overlay == null || overlay.namePatch() == null ? null
                : overlay.namePatch().getName(role, RuntimeRoleServer.INSTANCE.server());
    }

    @Override public Component description(SRERole role, Component base, boolean simple) {
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        if (overlay == null) return base;
        if (simple && overlay.simpleDescriptionPatch() != null) {
            return Objects.requireNonNull(overlay.simpleDescriptionPatch().apply(role, base));
        }
        if (!simple && overlay.descriptionPatch() != null) {
            return Objects.requireNonNull(overlay.descriptionPatch().apply(role, base));
        }
        return base;
    }

    @Override public boolean hasSimpleDescription(SRERole role) {
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        return overlay != null && overlay.simpleDescriptionPatch() != null;
    }

    @Override public List<ItemStack> initialItems(SRERole role, Player player) {
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        if (overlay == null || overlay.defaultItemsPatch() == null) return null;
        var server = player == null ? null : player.getServer();
        try {
            return overlay.defaultItemsPatch().getDefaultItems(role,
                    server == null ? RuntimeRoleServer.INSTANCE.server() : server);
        } catch (Throwable failure) {
            FailurePolicy.rethrowIfFatal(failure);
            LOG.warn("Failed to apply default items for {}", role.identifier(), failure);
            return null;
        }
    }

    @Override public List<ShopEntry> shop(SRERole role) {
        SRERole effective = SreRoleResolver.resolve(role);
        if (effective != null && effective != role) return effective.getShopEntries();
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        if (overlay != null && overlay.shopPatch() != null) {
            try {
                var entries = overlay.shopPatch().getShopEntries(role, RuntimeRoleServer.INSTANCE.server());
                return entries == null ? null : List.copyOf(entries);
            } catch (Throwable failure) {
                FailurePolicy.rethrowIfFatal(failure);
                LOG.error("Shop patch failed for {}", role.identifier(), failure);
            }
        }
        return null;
    }

    @Override public List<ShopEntry> resolvedShop(ResourceLocation roleId, List<ShopEntry> base) {
        if (roleId == null) return base;
        SRERole raw = TMMRoles.getRole(roleId);
        SRERole role = SreRoleResolver.resolveV2(roleId, raw);
        if (role == null) role = raw;
        if (role == null) return base;
        if (role != raw) {
            var replacement = role.getShopEntries();
            base = replacement == null ? List.of() : List.copyOf(replacement);
        }
        var overlay = RoleOverlayAccessor.currentOverlay(role);
        if (overlay == null || overlay.shopTransform() == null) return base;
        try {
            return List.copyOf(overlay.shopTransform().transform(role, RuntimeRoleServer.INSTANCE.server(),
                    base == null ? List.of() : List.copyOf(base)));
        } catch (Throwable failure) {
            FailurePolicy.rethrowIfFatal(failure);
            LOG.error("Shop transform failed for {}", roleId, failure);
            return base;
        }
    }

    @Override public ResourceLocation skin(SRERole role, Player player, boolean psycho, boolean slim) {
        if (role.identifier() == null || FabricLoader.getInstance().getEnvironmentType() != EnvType.CLIENT) return null;
        try {
            var registry = (RoleClientExtensionRegistry) RoleClientExtensionApi.instance();
            var spec = registry.skinFor(RoleKey.of(role.identifier()), psycho ? RoleSkinKind.PSYCHO : RoleSkinKind.NORMAL);
            return spec == null ? null : spec.texture(slim);
        } catch (Throwable failure) {
            FailurePolicy.rethrowIfFatal(failure);
            return null;
        }
    }

    @Override public ResourceLocation canonicalizeRoleId(ResourceLocation roleId) {
        var effective = SreRoleResolver.resolveV2(roleId);
        return effective == null ? roleId : effective.identifier();
    }

    @Override public List<SRERole> visible(Collection<SRERole> roles) {
        return SreRoleResolver.visibleRegistryRoles(roles);
    }
    @Override public SRERole selected(SRERole role) { return SreRoleResolver.resolve(role); }
    @Override public List<SRERole> selectedRoles(List<SRERole> roles) {
        return SreRoleResolver.resolveSelection(roles);
    }
    @Override public SRERole resolveOrOriginal(SRERole role) { return SreRoleResolver.resolveOrOriginal(role); }
    @Override public int vigilanteCount(int players, int vanilla) {
        int forced = RoleCountManager.forcedVigilanteCount;
        if (forced >= 0) return Math.min(forced, players);
        return players / Math.max(1, ConfigManager.getInstance().getSheriffCountDivisor());
    }
}
