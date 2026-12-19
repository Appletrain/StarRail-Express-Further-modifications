package com.habitrain.core.role.extension;

import com.habitrain.core.api.CoreApi;
import com.habitrain.core.api.role.v3.RoleExtensionApi;
import com.habitrain.core.api.role.v3.definition.ReplacementIdentity;
import com.habitrain.core.api.role.v3.skill.RoleSkillSpec;
import com.habitrain.core.internal.CoreLifecycleScope;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import io.wifi.starrailexpress.api.registry.RoleBootstrap;
import io.wifi.starrailexpress.api.registry.RolePacks;
import io.wifi.starrailexpress.api.registry.RoleSkills;
import net.minecraft.server.MinecraftServer;
import java.util.Objects;

/** Core owns state, hook and overlay transactions. Only SRE discovers providers and publishes role IDs. */
public final class RoleExtensionServiceImpl extends SreRoleCatalog implements RoleExtensionApi {
    private boolean loaded;

    @Override public String apiVersion() { return CoreApi.ROLE_API_VERSION; }

    public synchronized void bootstrap() {
        if (!CoreLifecycleScope.isActive() || loaded) return;
        loaded = true;
        CoreLifecycleScope.runUnprivileged(() -> RolePacks.bootstrapExtensions(new Host()));
        var registry = RoleExtensionRegistry.INSTANCE;
        registry.registerDeclaredSkills();
        for (var patch : registry.getPatches()) {
            if (patch.skills() != null) RoleSkills.capture(patch.target().location(),
                    patch.skills().skills().stream().map(s -> s.definition()).filter(Objects::nonNull).toList());
        }
        registry.getManagedRoles().forEach((id, role) ->
                RoleSkills.capture(id, io.wifi.starrailexpress.api.RoleSkill.getDefinitions(id)));
        registry.getCompiledReplacements().forEach((id, role) ->
                RoleSkills.capture(id, io.wifi.starrailexpress.api.RoleSkill.getDefinitions(id)));
        // A pack still needs its static handlers when config disables its replacement at startup.
        for (var replacement : registry.getReplacements()) {
            if (replacement.identity() != ReplacementIdentity.NEW_ID_WITH_ALIAS) continue;
            var definition = replacement.replacement();
            var id = definition.key().location();
            if (RolePacks.available(id) && registry.compiledReplacement(replacement) == null) {
                RoleSkills.capture(id, definition.skills().stream().map(RoleSkillSpec::definition)
                        .filter(Objects::nonNull).toList());
            }
        }
    }

    private static final class Host implements RolePacks.Host {
        @Override public RolePacks.Session open(String provider) {
            var transaction = RoleExtensionRegistry.INSTANCE.begin(provider);
            var bindings = new ScopedRoleBindings(transaction);
            return new RolePacks.Session() {
                @Override public Object service() { return bindings; }
                @Override public void commit(boolean requiresClient, RoleBootstrap.Context context) {
                    transaction.setRequiresClient(requiresClient);
                    transaction.commit(context);
                }
                @Override public void prepare(boolean requiresClient, RoleBootstrap.Context context) {
                    transaction.setRequiresClient(requiresClient);
                    transaction.prepare(context);
                }
                @Override public void publish(java.util.Set<net.minecraft.resources.ResourceLocation> rejected) {
                    transaction.publish(rejected);
                }
                @Override public void complete() { transaction.complete(); }
                @Override public void rollback() { transaction.rollback(); }
            };
        }
        @Override public boolean locked() {
            var snapshots = RoleSnapshotManager.INSTANCE;
            return snapshots.round() != null || snapshots.lastEnded() != null;
        }
        @Override public boolean activate(long revision) {
            if (RoleSnapshotManager.INSTANCE.lobby() == null) return false;
            RoleExtensionLifecycleHandler.recompileAndPublish();
            return true;
        }
        @Override public boolean pairedSync() { return true; }
        @Override public void changed(MinecraftServer server) {
            if (RoleSnapshotManager.INSTANCE.lobby() != null)
                com.habitrain.core.role.behavior.RoleEventDispatcher.broadcastRoleSnapshots(server);
        }
    }
}
