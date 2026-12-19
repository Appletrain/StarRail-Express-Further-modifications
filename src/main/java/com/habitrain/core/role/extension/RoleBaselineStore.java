package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.definition.RoleRelationProfile;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.role.RoleRelations;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Function;

/**
 * Captures and restores the pristine {@link RoleBaseline} per role object
 * (fix-doc §4.5). Capture happens exactly once per object; {@code restore} writes
 * the captured spawn fields, relation collections and skill table back so a
 * disabled or reverted patch leaves no residue.
 */
public final class RoleBaselineStore {

    private static final IdentityHashMap<SRERole, RoleBaseline> BASELINES = new IdentityHashMap<>();
    private static final IdentityHashMap<SRERole, RoleRelations> RELATION_SNAPSHOTS = new IdentityHashMap<>();

    /**
     * The process-wide unified-skill backend, shared by the snapshot compiler
     * (baseline capture during compile) and the runtime applier (materialization
     * and restore). {@code null} means the runtime {@code RoleSkill} table.
     */
    private static volatile @Nullable RoleRuntimeOverlayApplier.SkillBackend skillBackendOverride;

    private RoleBaselineStore() {}

    /** The effective skill backend: the test override when bound, else the runtime default. */
    public static RoleRuntimeOverlayApplier.SkillBackend skillBackend() {
        RoleRuntimeOverlayApplier.SkillBackend bound = skillBackendOverride;
        return bound != null ? bound : RoleRuntimeOverlayApplier.RUNTIME_SKILL_BACKEND;
    }

    /** Binds a different skill backend (unit tests inject a Map-backed one); {@code null} restores the runtime default. */
    public static void setSkillBackend(@Nullable RoleRuntimeOverlayApplier.SkillBackend backend) {
        skillBackendOverride = backend;
    }

    /**
     * Captures the relation graph before a v3 relation write. Upstream relation
     * setters mutate both ends (occupationed, opposing, related), so restoring
     * only the target role would leave reverse references behind. This captures
     * the target plus every resolved counterpart that the relation profile can
     * touch, once per object, and {@link #restoreAll} restores all of them.
     */
    public static synchronized void captureRelationGraph(SRERole self, RoleRelationProfile profile,
                                            Function<RoleKey, SRERole> resolve) {
        if (self == null || profile == null) {
            return;
        }
        var current = RoleRelations.capture(self);
        RELATION_SNAPSHOTS.putIfAbsent(self, current);
        for (SRERole existing : current.occupation()) {
            if (existing != null) captureRelation(existing);
        }
        for (SRERole existing : current.opposing()) {
            if (existing != null) captureRelation(existing);
        }
        for (SRERole existing : current.related()) {
            if (existing != null) captureRelation(existing);
        }
        if (resolve == null) {
            return;
        }
        for (RoleKey key : profile.occupation()) {
            SRERole other = resolve.apply(key);
            if (other != null) {
                captureRelation(other);
            }
        }
        for (RoleKey key : profile.opposing()) {
            SRERole other = resolve.apply(key);
            if (other != null) {
                captureRelation(other);
            }
        }
        for (RoleKey key : profile.related()) {
            SRERole other = resolve.apply(key);
            if (other != null) {
                captureRelation(other);
            }
        }
    }

    private static synchronized void captureRelation(SRERole role) {
        if (role == null || RELATION_SNAPSHOTS.containsKey(role)) {
            return;
        }
        RELATION_SNAPSHOTS.put(role, RoleRelations.capture(role));
    }

    private static synchronized void restoreRelations() {
        RELATION_SNAPSHOTS.values().forEach(RoleRelations::restore);
    }

    /**
     * The captured baseline for {@code role} using the shared
     * {@link #skillBackend()}, capturing it now on first use. Identity-keyed:
     * the first capture of an object is its pristine baseline; later captures
     * (even after an overlay mutated the live role) return the same pristine
     * values, which is what makes compile → activate → compile free of
     * patch accumulation.
     */
    public static synchronized RoleBaseline getOrCapture(SRERole role) {
        return getOrCapture(role, skillBackend());
    }

    /**
     * Captures a pristine baseline now for every non-null role with an id.
     * Called before the first v3 overlay activation (snapshot compile entry),
     * so a role that is mutated later always has an immutable baseline.
     */
    public static synchronized void captureAll(Collection<? extends SRERole> roles) {
        if (roles == null) {
            return;
        }
        for (SRERole role : roles) {
            if (role != null && role.identifier() != null) {
                getOrCapture(role);
            }
        }
    }

    /**
     * The captured baseline for {@code role}, capturing it now on first use.
     * {@code skillBackend} reads the unified skill table; a failure there (e.g.
     * an un-bootstrapped unit-test JVM) degrades to an empty skill snapshot.
     */
    public static synchronized RoleBaseline getOrCapture(SRERole role, RoleRuntimeOverlayApplier.SkillBackend skillBackend) {
        RoleBaseline existing = BASELINES.get(role);
        if (existing != null) {
            return existing;
        }
        var baseline = captureNow(role, skillBackend);
        BASELINES.put(role, baseline);
        return baseline;
    }

    private static RoleBaseline captureNow(SRERole role, RoleRuntimeOverlayApplier.SkillBackend skillBackend) {
        var skills = skillBackend == null ? null : skillBackend.definitions(role.identifier());
        return new RoleBaseline(
                role,
                role.defaultMaxCount,
                role.defaultEnableChance,
                role.defaultEnableNeedPlayerCount,
                role.defaultEnableMaxPlayerCount,
                role.getColor(),
                role.getMoodType(),
                role.isInnocent(),
                role.canUseKiller(),
                role.isNeutrals(),
                role.isVigilanteTeam(),
                role.canSeeCoin(),
                role.canPickUpRevolver(),
                role.canBeRandomedDefination(),
                role.getMaxSprintTime(),
                role.canSeeTime(),
                role.isNeutralForKiller(),
                role.isNeutralForInnocent(),
                role.isMafiaTeam(),
                role.canUseInstinct(),
                role.haveInstinctNightVision(),
                role.canSeeTeammateKillerRole(),
                role.isOtherModeRole(),
                role.getFlags().contains("inner.role_rotation.hidden"),
                role.getOccupiedRoleCount(),
                role.getSpecialMapRole(),
                new HashSet<>(role.getFlags()),
                RoleRelations.capture(role),
                skills == null ? List.of() : skills);
    }

    /** A transition can touch both ends of a relation and roles absent from the new snapshot. */
    static synchronized void transition(com.habitrain.core.api.role.v3.RoleSnapshot snapshot, Runnable activate) {
        var backend = skillBackend();
        var roles = java.util.Collections.newSetFromMap(new IdentityHashMap<SRERole, Boolean>());
        roles.addAll(BASELINES.keySet());
        roles.addAll(RELATION_SNAPSHOTS.keySet());
        for (var effective : snapshot.effectiveRoles()) {
            if (effective.role() != null) roles.add(effective.role());
        }
        var undo = new ArrayList<Runnable>(roles.size());
        for (var role : roles) {
            var previous = captureNow(role, backend);
            var defaults = role.checkpointPackDefaults();
            var overlay = RoleOverlayAccessor.currentOverlay(role);
            undo.add(() -> {
                try {
                    restore(role, backend, previous);
                } finally {
                    defaults.run();
                    if (overlay != null) RoleOverlayAccessor.set(role, overlay);
                }
            });
        }
        try {
            activate.run();
        } catch (RuntimeException | Error failure) {
            RoleOverlayAccessor.clear();
            for (var restore : undo) {
                try { restore.run(); }
                catch (RuntimeException | Error rollback) {
                    if (rollback != failure) failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
    }

    /** The captured baseline, or {@code null} if this object was never captured. */
    public static synchronized RoleBaseline baseline(SRERole role) {
        return BASELINES.get(role);
    }

    /** Restores the baseline values onto the object and keeps the baseline for reuse. */
    public static synchronized void restore(SRERole role, RoleRuntimeOverlayApplier.SkillBackend skillBackend) {
        RoleBaseline baseline = BASELINES.get(role);
        if (baseline == null || role != baseline.role()) {
            return;
        }
        restore(role, skillBackend, baseline);
    }

    private static void restore(SRERole role, RoleRuntimeOverlayApplier.SkillBackend skillBackend, RoleBaseline baseline) {
        if (role.defaultMaxCount != baseline.defaultMaxCount()) {
            role.setDefaultMax(baseline.defaultMaxCount());
        }
        role.defaultMaxCount = baseline.defaultMaxCount();
        if (role.defaultEnableChance != baseline.defaultEnableChance()) {
            role.setDefaultEnableChance(baseline.defaultEnableChance());
        }
        role.defaultEnableChance = baseline.defaultEnableChance();
        if (role.defaultEnableNeedPlayerCount != baseline.defaultEnableNeedPlayerCount()) {
            role.setDefaultEnableNeededPlayerCount(baseline.defaultEnableNeedPlayerCount());
        }
        role.defaultEnableNeedPlayerCount = baseline.defaultEnableNeedPlayerCount();
        if (role.defaultEnableMaxPlayerCount != baseline.defaultEnableMaxPlayerCount()) {
            role.setDefaultEnableMaxPlayerCount(baseline.defaultEnableMaxPlayerCount());
        }
        role.defaultEnableMaxPlayerCount = baseline.defaultEnableMaxPlayerCount();
        // The default fields and the configured SpawnInfo are independent.
        // Upstream setters mutate both, so restore the configured values last.
        role.spawnInfo = baseline.spawnInfo();
        role.setColor(baseline.color());
        role.setMoodType(baseline.mood());
        role.setInnocent(baseline.innocent());
        role.setCanUseKiller(baseline.canUseKiller());
        role.setVigilanteTeam(baseline.vigilanteTeam());
        role.setCanSeeCoin(baseline.canSeeCoin());
        role.setCanPickUpRevolver(baseline.canPickUpRevolver());
        role.setCanBeRandomedByOtherRoles(baseline.canBeRandomed());
        role.setMaxSprintTime(baseline.maxSprintTime());
        role.setCanSeeTime(baseline.canSeeTime());
        role.setNeutralForKiller(baseline.neutralForKiller());
        role.setNeutralForInnocent(baseline.neutralForInnocent());
        role.setNeutrals(baseline.neutral());
        role.setMafiaTeam(baseline.mafiaTeam());
        role.setCanUseInstinct(baseline.canUseInstinct());
        role.setInstinctNightVision(baseline.instinctNightVision());
        role.setCanSeeTeammateKillerRole(baseline.canSeeTeammateKiller());
        role.setOtherModeRole(baseline.otherModeRole());
        role.setHiddenForRoleRotation(baseline.hiddenForRotation());
        role.setOccupiedRoleCount(baseline.occupiedRoleCount());
        role.setSpecialMapRole(baseline.specialMapRole());
        // Some upstream fluent setters unconditionally add their marker flags.
        // Restore the exact baseline after using them so a disabled overlay has
        // no residual rotation/mafia/other-mode visibility state.
        role.getFlags().clear();
        role.getFlags().addAll(baseline.flags());
        baseline.relations().restoreBaseline();
        if (skillBackend != null && !baseline.skills().equals(skillBackend.definitions(role.identifier()))) {
            skillBackend.replace(role.identifier(), baseline.skills());
        }
    }

    /** Restores every captured object, keeping the baselines for later re-activation. */
    public static synchronized void restoreAll(RoleRuntimeOverlayApplier.SkillBackend skillBackend) {
        for (SRERole role : new ArrayList<>(BASELINES.keySet())) {
            restore(role, skillBackend);
        }
        restoreRelations();
    }

    /** Drops every captured baseline and restores the runtime skill backend (server stop, test isolation). */
    public static synchronized void clear() {
        BASELINES.clear();
        RELATION_SNAPSHOTS.clear();
        skillBackendOverride = null;
    }
}
