package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.action.RoleActionApi;
import com.habitrain.core.api.role.v3.action.RoleActionSpec;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.capability.RoleCapabilityApi;
import com.habitrain.core.api.role.v3.capability.RoleChatPolicy;
import com.habitrain.core.api.role.v3.capability.RoleVoicePolicy;
import com.habitrain.core.api.role.v3.definition.PatchPriority;
import com.habitrain.core.api.role.v3.definition.ReplacementIdentity;
import com.habitrain.core.api.role.v3.definition.RoleAlias;
import com.habitrain.core.api.role.v3.definition.RoleDefinition;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.api.role.v3.definition.RoleReplacement;
import com.habitrain.core.role.behavior.RoleHookRegistry;
import com.habitrain.core.role.action.RoleActionServiceImpl;
import com.habitrain.core.role.capability.RoleCapabilityServiceImpl;
import com.habitrain.core.role.state.RoleStateServiceImpl;
import com.habitrain.core.api.role.v3.state.RoleStateKey;
import com.habitrain.core.api.role.v3.state.RoleStateSpec;
import com.habitrain.core.api.role.v3.state.RoleStateApi;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.registry.RoleBootstrap;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One provider's staged role-extension declarations (fix-doc §7.2).
 *
 * <p>SRE checks the exact staged behavior instances against the native bindings and JSON.
 * Publish only accepted entries and retain the rollback handle until SRE confirms publication.
 */
public final class ProviderRegistrationTransaction {

    private static final Logger LOGGER = LoggerFactory.getLogger("ProviderRegistrationTransaction");

    private final String providerId;
    private final RoleExtensionRegistry registry;
    private final List<RoleDefinition> stagedAdds = new ArrayList<>();
    private final Map<ResourceLocation, SRERole> stagedAddRoles = new LinkedHashMap<>();
    private final List<RolePatch> stagedModifies = new ArrayList<>();
    private final List<RoleReplacement> stagedReplacements = new ArrayList<>();
    private final List<RoleAlias> stagedAliases = new ArrayList<>();
    private final List<StagedHooks> stagedHooks = new ArrayList<>();
    private final List<ManagedDeclaration<RoleStateSpec<?>>> stagedStates = new ArrayList<>();
    private final List<ManagedDeclaration<RoleActionSpec>> stagedActions = new ArrayList<>();
    private final List<ManagedDeclaration<RoleVoicePolicy>> stagedVoices = new ArrayList<>();
    private final List<ManagedDeclaration<RoleChatPolicy>> stagedChats = new ArrayList<>();
    private final Set<ResourceLocation> stagedStateKeys = new HashSet<>();
    private final Set<ResourceLocation> stagedActionIds = new HashSet<>();
    private final Set<ResourceLocation> stagedVoiceIds = new HashSet<>();
    private final Set<ResourceLocation> stagedChatIds = new HashSet<>();
    private int hookSeq;
    private final Set<String> stagedEntryIds = new HashSet<>();
    private enum Phase { OPEN, PREPARED, PUBLISHED, COMPLETE, ROLLED_BACK }
    private Phase phase = Phase.OPEN;
    private List<Runnable> undo = List.of();
    private final Map<RoleReplacement, ManagedSRERole> replacementRoles = new LinkedHashMap<>();
    private boolean requiresClient;

    ProviderRegistrationTransaction(String providerId, RoleExtensionRegistry registry) {
        this.providerId = Objects.requireNonNull(providerId, "providerId");
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /** The provider mod id that owns every declaration staged here. */
    public String providerId() {
        return providerId;
    }

    /**
     * Declares that this provider ships client-side role content (HUD /
     * instinct / skins) and therefore must be present AND loaded on the client
     * (audit P1-4). Set by the entrypoint loader from
     * {@code RoleBehaviorBootstrap.requiresClient()}.
     */
    public void setRequiresClient(boolean requiresClient) {
        ensureOpen();
        this.requiresClient = requiresClient;
    }

    /**
     * Stages an {@code ADD} role. The id namespace must equal the provider id
     * (strict ownership, replacing the looser "loaded mod" check). Compiles the
     * definition without touching {@code TMMRoles}.
     */
    public SRERole add(RoleDefinition def) {
        ensureOpen();
        Objects.requireNonNull(def, "def");
        ResourceLocation id = def.key().location();
        if (!id.getNamespace().equals(providerId)) {
            throw new IllegalArgumentException(
                    "ADD role id " + id + " must be in the provider's namespace " + providerId);
        }
        if (stagedAddRoles.containsKey(id) || registry.isAdded(id)
                || registry.isNewIdReplacementRoleId(id)
                || stagedReplacements.stream().anyMatch(r -> r.identity() == ReplacementIdentity.NEW_ID_WITH_ALIAS
                        && id.equals(r.replacement().key().location()))) {
            throw new IllegalArgumentException("ADD role already registered: " + id);
        }
        SRERole role = ManagedSRERole.compile(def);
        stagedAdds.add(def);
        stagedAddRoles.put(id, role);
        return role;
    }

    /** Stages a reversible {@code MODIFY} patch. */
    public void modify(RolePatch patch) {
        ensureOpen();
        Objects.requireNonNull(patch, "patch");
        RoleExtensionRegistry.validateEntryKey(providerId, patch.entryKey());
        String entryId = RoleExtensionRegistry.entryId(providerId, patch);
        if (!stagedEntryIds.add(entryId) || registry.isEntryIdRegistered(entryId)) {
            throw new IllegalArgumentException("Duplicate MODIFY entryId: " + entryId
                    + "; set a distinct entryKey for each declaration");
        }
        stagedModifies.add(patch);
    }

    /** Stages a {@code REPLACE} operation. Multiple candidates may claim the same target (audit P2-1). */
    public void replace(RoleReplacement replacement) {
        ensureOpen();
        Objects.requireNonNull(replacement, "replacement");
        RoleExtensionRegistry.validateReplacementIdentity(providerId, replacement);
        if (replacement.identity() == ReplacementIdentity.NEW_ID_WITH_ALIAS) {
            ResourceLocation rid = replacement.replacement().key().location();
            if (stagedAddRoles.containsKey(rid) || registry.isAdded(rid)
                    || registry.isNewIdReplacementRoleId(rid)
                    || stagedReplacements.stream().anyMatch(r -> r.identity() == ReplacementIdentity.NEW_ID_WITH_ALIAS
                            && rid.equals(r.replacement().key().location()))) {
                throw new IllegalArgumentException("NEW_ID_WITH_ALIAS replacement id already registered: " + rid);
            }
        }
        RoleExtensionRegistry.validateEntryKey(providerId, replacement.entryKey());
        String entryId = RoleExtensionRegistry.entryId(providerId, replacement);
        if (!stagedEntryIds.add(entryId) || registry.isEntryIdRegistered(entryId)) {
            throw new IllegalArgumentException("Duplicate REPLACE entryId: " + entryId
                    + "; set a distinct entryKey for each declaration");
        }
        stagedReplacements.add(replacement);
    }

    /** Stages an {@code ALIAS} redirect. The canonical target must be in the provider's namespace. */
    public void alias(RoleAlias alias) {
        ensureOpen();
        Objects.requireNonNull(alias, "alias");
        if (!alias.to().namespace().equals(providerId)) {
            throw new IllegalArgumentException("Alias target " + alias.to()
                    + " must be in the provider's namespace " + providerId);
        }
        String entryId = RoleExtensionRegistry.entryId(providerId, alias);
        if (!stagedEntryIds.add(entryId) || registry.isEntryIdRegistered(entryId)) {
            throw new IllegalArgumentException("Duplicate ALIAS entryId: " + entryId);
        }
        stagedAliases.add(alias);
    }

    /**
     * Stages managed behavior hooks for a role. The provider id is captured from
     * the transaction and a provider-local entry id is assigned, so a provider's
     * hooks survive as their own ordered entry (never merged away) and roll back
     * with the rest of the transaction.
     */
    public void hooks(RoleKey role, RoleScope scope, RoleHooks hooks) {
        ensureOpen();
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(hooks, "hooks");
        if (hooks.isEmpty()) {
            return;
        }
        String entryId = providerId + "$hooks:" + role + "#" + (++hookSeq);
        stagedHooks.add(new StagedHooks(role, scope, hooks, entryId));
    }

    /**
     * Stages a provider-owned state schema instead of immediately mutating the
     * singleton. Ownership (provider + config entry id) is captured so runtime
     * gating, diagnostics and the manifest see one source of truth (audit P1-2).
     */
    public <T> RoleStateKey<T> state(RoleStateSpec<T> spec) {
        ensureOpen();
        Objects.requireNonNull(spec, "spec");
        requireOwnedId("state", spec.id());
        if (!stagedStateKeys.add(spec.id())) {
            throw new IllegalArgumentException("Duplicate staged role state: " + spec.id());
        }
        stagedStates.add(new ManagedDeclaration<>(providerId, spec.id().toString(), spec.role(), spec));
        return new RoleStateKey<>(spec.id(), spec.role(), spec.type());
    }

    /**
     * Stages a provider-owned action schema instead of immediately mutating the
     * singleton. Ownership (provider + config entry id) is captured so runtime
     * gating, diagnostics and the manifest see one source of truth (audit P1-2).
     */
    public RoleActionSpec action(RoleActionSpec spec) {
        ensureOpen();
        Objects.requireNonNull(spec, "spec");
        requireOwnedId("action", spec.id());
        if (!stagedActionIds.add(spec.id())) {
            throw new IllegalArgumentException("Duplicate staged role action: " + spec.id());
        }
        stagedActions.add(new ManagedDeclaration<>(providerId, spec.id().toString(), spec.role(), spec));
        return spec;
    }

    public RoleVoicePolicy voice(RoleVoicePolicy policy) {
        ensureOpen();
        Objects.requireNonNull(policy, "policy");
        requireOwnedId("voice policy", policy.id());
        if (!stagedVoiceIds.add(policy.id())) {
            throw new IllegalArgumentException("Duplicate staged voice policy: " + policy.id());
        }
        stagedVoices.add(new ManagedDeclaration<>(providerId, policy.id().toString(), policy.role(), policy));
        return policy;
    }

    public RoleChatPolicy chat(RoleChatPolicy policy) {
        ensureOpen();
        Objects.requireNonNull(policy, "policy");
        requireOwnedId("chat policy", policy.id());
        if (!stagedChatIds.add(policy.id())) {
            throw new IllegalArgumentException("Duplicate staged chat policy: " + policy.id());
        }
        stagedChats.add(new ManagedDeclaration<>(providerId, policy.id().toString(), policy.role(), policy));
        return policy;
    }

    /** Standalone commit for callers without a two-phase host. */
    void commit(RoleBootstrap.Context context) {
        prepare(context);
        publish(Set.of());
        complete();
    }

    void prepare(RoleBootstrap.Context context) {
        ensureOpen();
        Objects.requireNonNull(context, "SRE bootstrap context");
        phase = Phase.PREPARED;
        stagedAddRoles.values().forEach(context::bindBehavior);
        for (var replacement : stagedReplacements) {
            if (replacement.identity() == ReplacementIdentity.NEW_ID_WITH_ALIAS) {
                var compiled = RoleExtensionCompiler.compileReplacement(replacement);
                replacementRoles.put(replacement, compiled);
                context.bindBehavior(compiled);
            }
        }
    }

    private void exclude(Set<ResourceLocation> rejected) {
        if (rejected.isEmpty()) return;
        java.util.function.Predicate<RoleKey> invalid = key -> key != null && rejected.contains(key.location());
        stagedAdds.removeIf(entry -> invalid.test(entry.key()));
        stagedModifies.removeIf(entry -> invalid.test(entry.target()));
        stagedReplacements.removeIf(entry -> invalid.test(entry.target()) || invalid.test(entry.replacement().key()));
        stagedAliases.removeIf(entry -> invalid.test(entry.from()) || invalid.test(entry.to()));
        stagedHooks.removeIf(entry -> invalid.test(entry.role()));
        stagedStates.removeIf(entry -> invalid.test(entry.role()));
        stagedActions.removeIf(entry -> invalid.test(entry.role()));
        stagedVoices.removeIf(entry -> invalid.test(entry.role()));
        stagedChats.removeIf(entry -> invalid.test(entry.role()));
    }

    void publish(Set<ResourceLocation> rejected) {
        if (phase != Phase.PREPARED) throw new IllegalStateException("Provider is not prepared: " + providerId);
        exclude(rejected);
        var roleSnapshot = registry.snapshotForTransaction();
        RoleHookRegistry.RegistrationSnapshot hookSnapshot = RoleHookRegistry.INSTANCE.snapshotForTransaction();
        RoleStateServiceImpl stateService = stateService();
        RoleActionServiceImpl actionService = actionService();
        RoleCapabilityServiceImpl capabilityService = capabilityService();
        RoleStateServiceImpl.RegistrationSnapshot stateSnapshot = stateService.snapshotForTransaction();
        RoleActionServiceImpl.RegistrationSnapshot actionSnapshot = actionService.snapshotForTransaction();
        RoleCapabilityServiceImpl.RegistrationSnapshot capabilitySnapshot = capabilityService.snapshotForTransaction();
        undo = List.of(() -> capabilityService.restoreTransactionSnapshot(capabilitySnapshot),
                () -> actionService.restoreTransactionSnapshot(actionSnapshot),
                () -> stateService.restoreTransactionSnapshot(stateSnapshot),
                () -> RoleHookRegistry.INSTANCE.restoreTransactionSnapshot(hookSnapshot),
                () -> registry.restoreTransactionSnapshot(roleSnapshot));
        try {
            for (RoleDefinition def : stagedAdds) {
                registry.registerAdd(stagedAddRoles.get(def.key().location()), def);
            }
            for (RolePatch patch : stagedModifies) {
                registry.modify(providerId, patch);
            }
            for (RoleReplacement replacement : stagedReplacements) {
                registry.replace(providerId, replacement);
                var role = replacementRoles.get(replacement);
                if (role != null) registry.retainBehavior(replacement, role);
            }
            for (RoleAlias alias : stagedAliases) {
                registry.alias(providerId, alias);
            }
            for (StagedHooks h : stagedHooks) {
                RoleHookRegistry.INSTANCE.register(h.role(), h.scope(), this, h.entryId(),
                        PatchPriority.NORMAL, h.hooks());
            }
            for (ManagedDeclaration<RoleStateSpec<?>> decl : stagedStates) {
                registerState(stateService, decl);
            }
            for (ManagedDeclaration<RoleActionSpec> decl : stagedActions) {
                actionService.registerManaged(this, decl.entryId(), decl.declaration());
            }
            for (ManagedDeclaration<RoleVoicePolicy> decl : stagedVoices) {
                capabilityService.registerVoice(this, decl.entryId(), decl.declaration());
            }
            for (ManagedDeclaration<RoleChatPolicy> decl : stagedChats) {
                capabilityService.registerChat(this, decl.entryId(), decl.declaration());
            }
            registry.noteProvider(providerId, requiresClient);
            phase = Phase.PUBLISHED;
        } catch (RuntimeException | Error failure) {
            try {
                rollback();
            } catch (RuntimeException | Error secondary) {
                if (failure != secondary) failure.addSuppressed(secondary);
            }
            throw failure;
        }
    }

    void complete() {
        if (phase != Phase.PUBLISHED) throw new IllegalStateException("Provider is not published: " + providerId);
        phase = Phase.COMPLETE;
        undo = List.of();
        LOGGER.info("Committed role extension declarations for provider {}", providerId);
    }

    public void rollback() {
        if (phase == Phase.COMPLETE || phase == Phase.ROLLED_BACK) return;
        phase = Phase.ROLLED_BACK;
        var restore = undo;
        undo = List.of();
        var errors = new IllegalStateException("Failed to roll back provider " + providerId);
        for (var step : restore) {
            try {
                step.run();
            } catch (RuntimeException | AssertionError failure) {
                errors.addSuppressed(failure);
            }
        }
        if (errors.getSuppressed().length != 0) throw errors;
        LOGGER.info("Rolled back role extension declarations for provider {}", providerId);
    }

    private void ensureOpen() {
        if (phase != Phase.OPEN) throw new IllegalStateException("Transaction for provider " + providerId + " is already closed");
    }

    private void requireOwnedId(String kind, ResourceLocation id) {
        if (id == null || !providerId.equals(id.getNamespace())) {
            throw new IllegalArgumentException(kind + " id " + id
                    + " must be in the provider namespace " + providerId);
        }
    }

    private static RoleStateServiceImpl stateService() {
        return (RoleStateServiceImpl) RoleStateApi.instance();
    }

    private static RoleActionServiceImpl actionService() {
        return (RoleActionServiceImpl) RoleActionApi.instance();
    }

    private static RoleCapabilityServiceImpl capabilityService() {
        return (RoleCapabilityServiceImpl) RoleCapabilityApi.instance();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void registerState(RoleStateServiceImpl service,
                                      ManagedDeclaration<RoleStateSpec<?>> decl) {
        service.registerManaged(this, decl.entryId(), (RoleStateSpec) decl.declaration());
    }

    private record StagedHooks(RoleKey role, RoleScope scope, RoleHooks hooks, String entryId) {}
}
