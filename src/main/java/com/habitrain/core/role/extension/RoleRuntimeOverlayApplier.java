package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v3.CompiledModifyOverlay;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.api.role.v3.definition.RoleRelationProfile;
import io.wifi.starrailexpress.api.RoleSkill;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleRelations;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Materializes a v3 {@code MODIFY} overlay onto the ORIGINAL role object
 * (fix-doc §5.3). The role keeps its identity, component key and subclass
 * behavior; only the public spawn fields are written, relations are linked onto
 * the same object, the unified skill table is atomically replaced, and the
 * getter-based values stay available through {@link RoleOverlayAccessor}.
 *
 * <p>All operations are idempotent: {@link RoleBaselineStore} captures the
 * pristine object once, so repeated {@code applyModifiesAndReturn} calls converge
 * to the same final values and {@code restoreAll}/{@code serverStop} remove all
 * residue.
 */
public final class RoleRuntimeOverlayApplier {


    /** Unified-skill read/write seam; the runtime default reads {@code RoleSkill}. */
    public interface SkillBackend {
        List<RoleSkill.Definition> definitions(ResourceLocation roleId);

        void replace(ResourceLocation roleId, List<RoleSkill.Definition> definitions);
    }

    /** Runtime backend bound to the upstream {@code RoleSkill} table. */
    public static final class RoleSkillBackend implements SkillBackend {
        @Override
        public List<RoleSkill.Definition> definitions(ResourceLocation roleId) {
            return roleId == null ? List.of() : RoleSkill.registeredDefinitions(roleId);
        }

        @Override
        public void replace(ResourceLocation roleId, List<RoleSkill.Definition> definitions) {
            if (roleId == null) {
                return;
            }
            List<RoleSkill.Definition> safe = definitions == null ? List.of() : List.copyOf(definitions);
            if (safe.isEmpty()) {
                RoleSkill.unregisterUnified(roleId);
            } else {
                RoleSkill.register(roleId, safe.toArray(RoleSkill.Definition[]::new));
            }
        }
    }

    /** Runtime backend bound to the upstream {@code RoleSkill} table. */
    static final SkillBackend RUNTIME_SKILL_BACKEND = new RoleSkillBackend();
    private static volatile @Nullable Function<RoleKey, SRERole> relationResolver;

    private RoleRuntimeOverlayApplier() {}

    /**
     * Binds a different skill backend (unit tests inject a Map-backed one).
     * The binding lives in {@link RoleBaselineStore} so the snapshot compiler
     * and the runtime applier always read the same unified skill table.
     */
    public static void setSkillBackend(@Nullable SkillBackend backend) {
        RoleBaselineStore.setSkillBackend(backend);
    }

    /**
     * Binds how relation {@link RoleKey}s resolve to roles when linking MODIFY
     * relation patches. {@code null} (default) skips physical linking; consumers
     * then read the overlay's relation keys.
     */
    public static void setRelationResolver(@Nullable Function<RoleKey, SRERole> resolver) {
        relationResolver = resolver;
    }

    /**
     * The new core of {@code RoleExtensionRegistry.applyModifies}: returns the
     * ORIGINAL role object (never a wrapper), having written the four public
     * spawn fields, linked relations and replaced skills per the folded overlay.
     * Only config-enabled patches are folded (fix-doc §13.1).
     */
    public static SRERole applyModifiesAndReturn(SRERole role) {
        if (role == null) {
            return role;
        }
        return applyModifiesAndReturnConfigured(role,
                RoleExtensionRegistry.INSTANCE.configuredPatchesFor(role.identifier()));
    }

    /**
     * {@link #applyModifiesAndReturn(SRERole)} against an explicit configured patch
     * list (patches paired with entryIds so config conflict winners apply).
     */
    public static SRERole applyModifiesAndReturnConfigured(SRERole role, @Nullable List<ConfiguredPatch> patches) {
        if (role == null || role.identifier() == null) {
            return role;
        }
        if (patches == null || patches.isEmpty()) {
            RoleBaselineStore.restore(role, RoleBaselineStore.skillBackend());
            RoleOverlayAccessor.remove(role);
            return role;
        }
        RoleBaseline baseline = RoleBaselineStore.getOrCapture(role);
        CompiledModifyOverlay overlay = RoleExtensionCompiler.compileModifyOverlayConfigured(role, patches, baseline);
        return materialize(role, baseline, overlay);
    }

    /** {@link #applyModifiesAndReturn(SRERole)} against an explicit bare patch list (unit tests / legacy callers). */
    public static SRERole applyModifiesAndReturn(SRERole role, @Nullable List<RolePatch> patches) {
        if (role == null || role.identifier() == null) {
            return role;
        }
        if (patches == null || patches.isEmpty()) {
            RoleBaselineStore.restore(role, RoleBaselineStore.skillBackend());
            RoleOverlayAccessor.remove(role);
            return role;
        }
        RoleBaseline baseline = RoleBaselineStore.getOrCapture(role);
        CompiledModifyOverlay overlay = RoleExtensionCompiler.compileModifyOverlay(role, patches, baseline);
        return materialize(role, baseline, overlay);
    }

    private static SRERole materialize(SRERole role, RoleBaseline baseline, CompiledModifyOverlay overlay) {
        return materialize(role, baseline, overlay, overlay);
    }

    private static SRERole materialize(SRERole role, RoleBaseline baseline, CompiledModifyOverlay requested,
                                       CompiledModifyOverlay overlay) {
        applyRoleFields(role, baseline, requested, overlay);
        linkRelations(role, baseline, overlay);
        replaceSkills(role.identifier(), overlay);
        RoleOverlayAccessor.set(role, overlay);
        return role;
    }

    /**
     * Materializes every modified role of the snapshot onto its original object.
     * Restores the previous overlay's writes first, so toggling snapshots never
     * accumulates. Called when a lobby/round/pending snapshot becomes current.
     */
    public static void activate(@Nullable RoleSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        captureRelationGraphForSnapshot(snapshot);
        RoleBaselineStore.transition(snapshot, () -> activateChecked(snapshot));
    }

    private static void activateChecked(RoleSnapshot snapshot) {
        restoreAll();
        linkActiveRelations();
        for (var er : snapshot.effectiveRoles()) {
            SRERole role = er.role();
            if (role == null || role.identifier() == null) {
                continue;
            }
            CompiledModifyOverlay overlay = er.modifyOverlay();
            if (overlay != null) {
                RoleBaseline baseline = RoleBaselineStore.getOrCapture(role);
                var resolved = overlay;
                if (io.wifi.starrailexpress.api.registry.RolePacks.defaults(role) != null) {
                    // Keep the declared relation, hook and skill patches, including explicit removals.
                    var profile = er.profile();
                    resolved = overlay.toBuilder().defaultMax(profile.defaultMax()).needPlayerCount(profile.needPlayerCount())
                            .innocent(profile.innocent()).canUseKiller(profile.canUseKiller())
                            .vigilanteTeam(profile.vigilanteTeam()).neutral(profile.neutral())
                            .neutralForKiller(profile.neutralForKiller()).neutralForInnocent(profile.neutralForInnocent())
                            .build();
                }
                materialize(role, baseline, overlay, resolved);
            }
        }
        // A restored Java baseline must not erase the pack promoted for this lobby.
        io.wifi.starrailexpress.api.registry.RolePacks.refreshDefaults();
        try {
            net.minecraft.server.MinecraftServer server =
                    com.habitrain.core.role.state.RuntimeRoleServer.INSTANCE.server();
            if (server != null) {
                com.habitrain.core.game.sre.role.SreRoleRefreshService.refreshServer(server);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void captureRelationGraphForSnapshot(RoleSnapshot snapshot) {
        Function<RoleKey, SRERole> resolver = relationResolver;
        if (resolver == null) {
            return;
        }
        for (var link : RoleExtensionRegistry.INSTANCE.activeRelationLinks()) {
            RoleBaselineStore.captureRelationGraph(link.role(), link.profile(), resolver);
        }
        for (var er : snapshot.effectiveRoles()) {
            CompiledModifyOverlay overlay = er.modifyOverlay();
            SRERole role = er.role();
            if (overlay == null || role == null) {
                continue;
            }
            if (!overlay.hasRelationKeys() && !RoleRelations.capture(role).hasOutgoing()) {
                continue;
            }
            RoleRelationProfile profile = new RoleRelationProfile(
                    overlay.occupationKeys(), overlay.opposingKeys(), overlay.relatedKeys(),
                    overlay.opposingTwoWay());
            RoleBaselineStore.captureRelationGraph(role, profile, resolver);
        }
    }

    private static void linkActiveRelations() {
        Function<RoleKey, SRERole> resolver = relationResolver;
        if (resolver == null) {
            return;
        }
        for (var link : RoleExtensionRegistry.INSTANCE.activeRelationLinks()) {
            RoleExtensionCompiler.linkRelations(link.role(), link.profile(), resolver);
        }
    }

    /** Restores every captured baseline (values back to pristine, overlays dropped). */
    public static void restoreAll() {
        RoleBaselineStore.restoreAll(RoleBaselineStore.skillBackend());
        RoleOverlayAccessor.clear();
    }

    /** Server-stop cleanup: restore baselines and drop all session state. */
    public static void serverStop() {
        restoreAll();
        RoleBaselineStore.clear();
    }

    /** Test isolation: drop baselines, overlays and any injected seam. */
    public static void clear() {
        RoleBaselineStore.clear();
        RoleOverlayAccessor.clear();
        relationResolver = null;
    }

    /**
     * Writes every public v3 MODIFY field through SRERole's own mutators.  This
     * is deliberately broader than spawn fields: gameplay consumers call the
     * upstream getters directly, so retaining values only in an overlay map is
     * not sufficient.  {@link RoleBaselineStore} captures the matching values
     * before the first write and restores them on a snapshot transition.
     */
    private static void applyRoleFields(SRERole role, @Nullable RoleBaseline baseline,
                                        CompiledModifyOverlay requested, CompiledModifyOverlay overlay) {
        role.setColor(overlay.color());
        role.setMoodType(overlay.mood());
        role.setInnocent(overlay.innocent());
        role.setCanUseKiller(overlay.canUseKiller());
        role.setVigilanteTeam(overlay.vigilanteTeam());
        // A MODIFY changing a default also resets the configured value, even if the pack
        // overrides that default again. Preserve that side effect with a single setter.
        if (baseline == null || requested.defaultMax() != baseline.defaultMaxCount()
                || role.defaultMaxCount != overlay.defaultMax()) {
            role.setDefaultMax(overlay.defaultMax());
        }
        if (baseline == null || overlay.enableChance() != baseline.defaultEnableChance()
                || role.defaultEnableChance != overlay.enableChance()) {
            role.setDefaultEnableChance(overlay.enableChance());
        }
        if (baseline == null || requested.needPlayerCount() != baseline.defaultEnableNeedPlayerCount()
                || role.defaultEnableNeedPlayerCount != overlay.needPlayerCount()) {
            role.setDefaultEnableNeededPlayerCount(overlay.needPlayerCount());
        }
        if (baseline == null || overlay.maxPlayerCount() != baseline.defaultEnableMaxPlayerCount()
                || role.defaultEnableMaxPlayerCount != overlay.maxPlayerCount()) {
            role.setDefaultEnableMaxPlayerCount(overlay.maxPlayerCount());
        }
        role.setCanSeeCoin(overlay.canSeeCoin());
        role.setCanPickUpRevolver(overlay.canPickUpRevolver());
        role.setCanBeRandomedByOtherRoles(overlay.canBeRandomed());
        role.setMaxSprintTime(overlay.maxSprintTime());
        role.setCanSeeTime(overlay.canSeeTime());
        role.setNeutralForKiller(overlay.neutralForKiller());
        role.setNeutralForInnocent(overlay.neutralForInnocent());
        // These two upstream setters force the neutral bit on, so set the
        // explicit final value afterwards instead of letting setter order leak
        // into the compiled profile.
        role.setNeutrals(overlay.neutral());
        role.setMafiaTeam(overlay.mafiaTeam());
        role.setCanUseInstinct(overlay.canUseInstinct());
        role.setInstinctNightVision(overlay.instinctNightVision());
        role.setCanSeeTeammateKillerRole(overlay.canSeeTeammateKiller());
        role.setOtherModeRole(overlay.otherModeRole());
        role.setHiddenForRoleRotation(overlay.hiddenForRotation());
        if (!overlay.canBeSelfSelected()) {
            role.addFlag(com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile.SELF_SELECT_DISABLED_FLAG);
        } else {
            role.removeFlag(com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile.SELF_SELECT_DISABLED_FLAG);
        }
        role.setOccupiedRoleCount(overlay.occupiedRoleCount());
        role.setSpecialMapRole(overlay.specialMapRole());
        // Static/functional patches (colorProvider, flagsPatch, spawnInfoPatch) were already folded
        // once in priority order by RoleExtensionCompiler into the compiled scalar fields above;
        // do not re-invoke them here or earlier functional patches would clobber later scalar overrides.
    }

    private static void linkRelations(SRERole role, @Nullable RoleBaseline baseline, CompiledModifyOverlay overlay) {
        Function<RoleKey, SRERole> resolver = relationResolver;
        if (resolver == null) {
            return;
        }
        RoleRelationProfile profile = new RoleRelationProfile(
                overlay.occupationKeys(), overlay.opposingKeys(), overlay.relatedKeys(),
                overlay.opposingTwoWay());
        RoleBaselineStore.captureRelationGraph(role, profile, resolver);
        RoleExtensionCompiler.syncModifiedRelations(role, baseline, profile, resolver);
    }

    private static void replaceSkills(ResourceLocation roleId, CompiledModifyOverlay overlay) {
        List<RoleSkill.Definition> defs = new ArrayList<>();
        for (var spec : overlay.skills()) {
            if (spec != null && spec.definition() != null) {
                defs.add(spec.definition());
            }
        }
        if (!overlay.skillsSpecified()) {
            return;
        }
        RoleBaselineStore.skillBackend().replace(roleId, defs);
    }
}
