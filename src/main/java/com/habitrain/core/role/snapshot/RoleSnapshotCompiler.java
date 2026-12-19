package com.habitrain.core.role.snapshot;

import com.habitrain.core.api.role.v3.EffectiveRole;
import com.habitrain.core.api.role.v3.EffectiveRoleProfile;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.api.role.v3.RoleSnapshotId;
import com.habitrain.core.api.role.v3.definition.ReplacementIdentity;
import com.habitrain.core.api.role.v3.definition.RoleReplacement;
import com.habitrain.core.role.catalog.MapRoleLookup;
import com.habitrain.core.role.catalog.RawRoleLookup;
import com.habitrain.core.role.extension.RoleBaselineStore;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.api.role.v3.CompiledModifyOverlay;
import com.habitrain.core.role.extension.RoleExtensionCompiler;
import com.habitrain.core.role.behavior.RoleHookRegistry;
import com.habitrain.core.api.role.v3.action.RoleActionApi;
import com.habitrain.core.role.action.RoleActionServiceImpl;
import com.habitrain.core.role.config.RoleExtensionConfigService;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.registry.RolePackView;
import io.wifi.starrailexpress.contract.role.RolePackDefaults;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Compiles an immutable {@link RoleSnapshot} from the v3 role extension registry
 * and a raw role source.
 *
 * <p>Applies the same effective-view rules as the catalog: visible roles are
 * patched by v3 {@code MODIFY}, v3 {@code REPLACE} targets are hidden and their
 * compiled replacements surface, and v3 {@code ALIAS} entries become redirects.
 * Pure: never touches {@code TMMRoles} or writes an {@code SRERole}; the raw
 * source is injected as a {@link RawRoleLookup} and all MODIFY results are
 * captured in immutable {@link EffectiveRoleProfile}s for later activation.
 */
public final class RoleSnapshotCompiler {

    private RoleSnapshotCompiler() {}

    /**
     * Compiles a snapshot from the given raw role map.
     *
     * @param id       the snapshot id
     * @param rawRoles the raw upstream role map
     */
    public static RoleSnapshot compile(RoleSnapshotId id, Map<ResourceLocation, SRERole> rawRoles) {
        return compile(id, new MapRoleLookup(rawRoles));
    }

    /**
     * Compiles a snapshot from the given raw role source.
     *
     * @param id     the snapshot id
     * @param lookup the raw upstream role source
     */
    public static RoleSnapshot compile(RoleSnapshotId id, RawRoleLookup lookup) {
        captureBaselines(lookup);
        var packs = RolePackView.current();
        Map<ResourceLocation, EffectiveRole> roles = compileEffectiveRoles(lookup, packs);
        Map<ResourceLocation, ResourceLocation> aliases = compileAliases(roles, packs);
        Set<ResourceLocation> replacedTargets = compileReplacedTargets(roles);
        Set<RoleSnapshot.BehaviorEntry> behavior = new LinkedHashSet<>();
        var rawIds = lookup.all().stream().filter(java.util.Objects::nonNull).map(SRERole::identifier)
                .filter(java.util.Objects::nonNull).toList();
        for (var entry : com.habitrain.core.role.extension.RoleConflictAnalyzer.analyze(rawIds)) {
            if (entry.status() == com.habitrain.core.role.extension.EntryStatus.ACTIVE) {
                behavior.add(new RoleSnapshot.BehaviorEntry(entry.providerId(), entry.entryId()));
            }
        }
        for (var byRole : RoleHookRegistry.INSTANCE.entryView().values()) {
            for (var entries : byRole.values()) {
                for (var entry : entries) {
                    if (RoleExtensionConfigService.INSTANCE.gateFor(entry.providerId(), entry.entryId())
                            == RoleExtensionConfigService.EntryGate.ENABLED) {
                        behavior.add(new RoleSnapshot.BehaviorEntry(entry.providerId(), entry.entryId()));
                    }
                }
            }
        }
        for (var entry : ((RoleActionServiceImpl) RoleActionApi.instance()).declarations()) {
            if (RoleExtensionConfigService.INSTANCE.gateFor(entry.providerId(), entry.entryId())
                    == RoleExtensionConfigService.EntryGate.ENABLED) {
                behavior.add(new RoleSnapshot.BehaviorEntry(entry.providerId(), entry.entryId()));
            }
        }
        for (var entry : ((com.habitrain.core.role.state.RoleStateServiceImpl)
                com.habitrain.core.api.role.v3.state.RoleStateApi.instance()).snapshotForTransaction().specs()) {
            if (RoleExtensionConfigService.INSTANCE.gateFor(entry.providerId(), entry.entryId())
                    == RoleExtensionConfigService.EntryGate.ENABLED) {
                behavior.add(new RoleSnapshot.BehaviorEntry(entry.providerId(), entry.entryId()));
            }
        }
        var capabilities = ((com.habitrain.core.role.capability.RoleCapabilityServiceImpl)
                com.habitrain.core.api.role.v3.capability.RoleCapabilityApi.instance()).snapshotForTransaction();
        java.util.stream.Stream.concat(capabilities.voices().values().stream(), capabilities.chats().values().stream())
                .filter(entry -> RoleExtensionConfigService.INSTANCE.gateFor(entry.providerId(), entry.entryId())
                        == RoleExtensionConfigService.EntryGate.ENABLED)
                .forEach(entry -> behavior.add(new RoleSnapshot.BehaviorEntry(entry.providerId(), entry.entryId())));
        RoleSnapshot snapshot = new RoleSnapshot(id, roles, aliases, replacedTargets, behavior,
                RoleExtensionConfigService.INSTANCE.isAllowGlobalHooks());
        com.habitrain.core.role.book.RoleBookResolver.freeze(snapshot);
        return snapshot;
    }

    /**
     * The single authoritative effective-directory compilation (fix-doc §6.1):
     * raw baselines minus hidden {@code REPLACE} targets, then v3
     * replacements surfaced exactly once each, keyed by canonical id. A
     * duplicate canonical id is a compile diagnostic, never a silent overwrite.
     */
    public static Map<ResourceLocation, EffectiveRole> compileEffectiveRoles(RawRoleLookup lookup) {
        return compileEffectiveRoles(lookup, RolePackView.current());
    }

    private static Map<ResourceLocation, EffectiveRole> compileEffectiveRoles(RawRoleLookup lookup, RolePackView packs) {
        Map<ResourceLocation, EffectiveRole> roles = new LinkedHashMap<>();
        for (SRERole role : lookup.all()) {
            if (role == null || role.identifier() == null) {
                continue;
            }
            ResourceLocation rid = role.identifier();
            if (isHiddenTarget(rid)) {
                continue; // active v3 REPLACE target is hidden; its replacement surfaces below
            }
            if (RoleExtensionRegistry.INSTANCE.isActiveReplacementRoleId(rid)) {
                continue; // active v3 REPLACE replacement surfaces below
            }
            if (RoleExtensionRegistry.INSTANCE.isNewIdReplacementRoleId(rid)) {
                continue; // disabled NEW_ID_WITH_ALIAS replacement must not leak as a baseline role
            }
            if (RoleExtensionRegistry.INSTANCE.isAdded(rid)
                    && !RoleExtensionRegistry.INSTANCE.isAddedActive(rid)) {
                continue; // config-disabled v3 ADD stays out of the effective view
            }
            EffectiveRole.Source source = sourceFor(rid);
            CompiledModifyOverlay overlay = compileOverlay(role, rid, null);
            if (overlay != null) {
                source = EffectiveRole.Source.MODIFIED;
            }
            EffectiveRoleProfile profile = effectiveProfile(RoleKey.of(rid), role, source, overlay, packs);
            roles.put(rid, new EffectiveRole(profile, role, overlay));
        }

        // v3 REPLACE replacements surface exactly once (config-enabled only), with
        // MODIFY folded on top. Hidden targets were skipped in the baseline loop,
        // so KEEP_CANONICAL_ID (replacement id == target id) needs no removal here.
        for (RoleReplacement repl : RoleExtensionRegistry.INSTANCE.activeReplacements()) {
            SRERole surfaced = RoleExtensionRegistry.INSTANCE.compiledReplacement(repl);
            if (surfaced == null || surfaced.identifier() == null) {
                continue;
            }
            ResourceLocation cid = surfaced.identifier();
            if (!repl.target().location().equals(cid) && isHiddenTarget(cid)) {
                continue; // intermediate role in a REPLACE -> REPLACE chain stays hidden
            }
            java.util.List<com.habitrain.core.role.extension.ConfiguredPatch> patches =
                    RoleExtensionRegistry.INSTANCE.configuredPatchesForReplacement(
                            repl.target().location(), cid);
            CompiledModifyOverlay overlay = RoleExtensionCompiler.compileModifyOverlayConfigured(
                    surfaced, patches, RoleBaselineStore.getOrCapture(surfaced));
            EffectiveRoleProfile profile = effectiveProfile(
                    RoleKey.of(cid), surfaced, EffectiveRole.Source.REPLACEMENT, overlay, packs);
            roles.put(cid, new EffectiveRole(profile, surfaced, overlay));
        }

        return roles;
    }

    private static EffectiveRoleProfile effectiveProfile(RoleKey key, SRERole role, EffectiveRole.Source source,
                                                         CompiledModifyOverlay overlay, RolePackView packs) {
        var profile = buildBaseProfile(key, role, source);
        if (overlay != null) {
            profile = profile.withOverlay(overlay);
        } else if (com.habitrain.core.role.extension.RoleOverlayAccessor.isModified(role)) {
            profile = profile.withOverlay(RoleExtensionCompiler.pristine(role));
        }
        var pack = packs.defaults(role);
        if (pack == null) return profile;
        var baseline = RoleBaselineStore.getOrCapture(role);
        var requested = overlay == null
                ? new RolePackDefaults.Team(baseline.innocent(), baseline.canUseKiller(), baseline.vigilanteTeam(),
                        baseline.neutral(), baseline.neutralForKiller(), baseline.neutralForInnocent())
                : new RolePackDefaults.Team(overlay.innocent(), overlay.canUseKiller(), overlay.vigilanteTeam(),
                        overlay.neutral(), overlay.neutralForKiller(), overlay.neutralForInnocent());
        var team = pack.resolve(requested);
        return profile.toBuilder().defaultMax(pack.maxCount()).needPlayerCount(pack.minPlayers())
                .innocent(team.innocent()).canUseKiller(team.canUseKiller()).vigilanteTeam(team.vigilanteTeam())
                .neutral(team.neutral()).neutralForKiller(team.neutralForKiller())
                .neutralForInnocent(team.neutralForInnocent()).build();
    }

    private static EffectiveRoleProfile buildBaseProfile(
            RoleKey key, SRERole role, EffectiveRole.Source source) {
        if (role instanceof com.habitrain.core.role.extension.ManagedSRERole mm) {
            boolean twoWay = mm.relationProfile() == null || mm.relationProfile().opposingTwoWay();
            java.util.List<com.habitrain.core.api.role.v3.skill.RoleSkillSpec> skills = mm.skills();
            return EffectiveRoleProfile.from(key, role, source, twoWay, skills, !skills.isEmpty());
        }
        return EffectiveRoleProfile.from(key, role, source);
    }

    /**
     * Captures pristine baselines for every role the snapshot may modify before
     * ANY fold/activation: all raw upstream roles (MODIFY/ALIAS/REPLACE targets)
     * plus every compiled replacement surface role. {@link RoleBaselineStore}
     * is identity-keyed, so this runs exactly once per object; a later overlay
     * activation mutating the live role can no longer pollute the next compile
     * (fix for the audit's compile → activate → compile accumulation).
     */
    private static void captureBaselines(RawRoleLookup lookup) {
        java.util.List<SRERole> roles = new java.util.ArrayList<>();
        for (SRERole role : lookup.all()) {
            if (role != null && role.identifier() != null) {
                roles.add(role);
            }
        }
        for (var compiled : RoleExtensionRegistry.INSTANCE.getCompiledReplacements().values()) {
            if (compiled != null && compiled.identifier() != null) {
                roles.add(compiled);
            }
        }
        RoleBaselineStore.captureAll(roles);
    }

    /**
     * Canonical-id redirects: v3 {@code ALIAS} entries and NEW_ID_WITH_ALIAS replaces.
     */
    public static Map<ResourceLocation, ResourceLocation> compileAliases(
            Map<ResourceLocation, EffectiveRole> roles) {
        return compileAliases(roles, RolePackView.current());
    }

    private static Map<ResourceLocation, ResourceLocation> compileAliases(
            Map<ResourceLocation, EffectiveRole> roles, RolePackView packs) {
        Map<ResourceLocation, ResourceLocation> aliases = new LinkedHashMap<>();
        packs.aliases().forEach((from, to) -> {
            if (roles.containsKey(to)) aliases.put(from, to);
        });
        for (ResourceLocation from : RoleExtensionRegistry.INSTANCE.activeAliases().stream()
                .map(a -> a.from().location()).toList()) {
            ResourceLocation canonical = RoleExtensionRegistry.INSTANCE.resolveAlias(from);
            if (canonical != null) {
                aliases.put(from, canonical);
            }
        }
        for (RoleReplacement repl : RoleExtensionRegistry.INSTANCE.activeReplacements()) {
            if (repl.identity() == ReplacementIdentity.NEW_ID_WITH_ALIAS) {
                ResourceLocation from = repl.target().location();
                ResourceLocation canonical = RoleExtensionRegistry.INSTANCE.resolveAlias(from);
                if (canonical == null) {
                    canonical = repl.replacement().key().location();
                }
                if (roles.containsKey(canonical)) {
                    aliases.put(from, canonical);
                }
            }
        }
        return aliases;
    }

    /** Every active v3 {@code REPLACE} target id, for the {@code includeReplaced} view. */
    public static Set<ResourceLocation> compileReplacedTargets(Map<ResourceLocation, EffectiveRole> roles) {
        Set<ResourceLocation> targets = new LinkedHashSet<>();
        for (RoleReplacement repl : RoleExtensionRegistry.INSTANCE.activeReplacements()) {
            targets.add(repl.target().location());
        }
        return targets;
    }

    private static boolean isHiddenTarget(ResourceLocation rid) {
        return RoleExtensionRegistry.INSTANCE.isActiveReplaced(rid);
    }

    /** Folds configured v3 patches without materializing them onto {@code role}. */
    private static CompiledModifyOverlay compileOverlay(SRERole role, ResourceLocation id,
                                                         @org.jetbrains.annotations.Nullable
                                                         java.util.List<com.habitrain.core.role.extension.ConfiguredPatch> extra) {
        java.util.List<com.habitrain.core.role.extension.ConfiguredPatch> patches = new java.util.ArrayList<>();
        if (extra != null) {
            patches.addAll(extra);
        }
        patches.addAll(RoleExtensionRegistry.INSTANCE.configuredPatchesFor(id));
        // Always fold from the captured pristine baseline, never from the live
        // (possibly overlay-mutated) role object.
        return RoleExtensionCompiler.compileModifyOverlayConfigured(
                role, patches, RoleBaselineStore.getOrCapture(role));
    }

    /**
     * Unified source priority (fix-doc §6.3): REPLACEMENT > ADDED > MODIFIED >
     * BASELINE. Replaced targets and replacement ids never reach this
     * from the baseline loop (they are skipped or surfaced with an explicit
     * {@code REPLACEMENT} source).
     */
    private static EffectiveRole.Source sourceFor(ResourceLocation id) {
        if (RoleExtensionRegistry.INSTANCE.isAdded(id)) {
            return EffectiveRole.Source.ADDED;
        }
        if (RoleExtensionRegistry.INSTANCE.isActiveModified(id)) {
            return EffectiveRole.Source.MODIFIED;
        }
        return EffectiveRole.Source.BASELINE;
    }
}
