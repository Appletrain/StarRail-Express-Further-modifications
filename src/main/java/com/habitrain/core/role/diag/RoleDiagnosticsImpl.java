package com.habitrain.core.role.diag;

import com.habitrain.core.api.role.v3.DiagnosticAlias;
import com.habitrain.core.api.role.v3.DiagnosticEntry;
import com.habitrain.core.api.role.v3.DiagnosticReport;
import com.habitrain.core.api.role.v3.DiagnosticSnapshot;
import com.habitrain.core.api.role.v3.DiagnosticStatus;
import com.habitrain.core.api.role.v3.RoleDiagnostics;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.api.role.v3.RoleSnapshotId;
import com.habitrain.core.api.role.v3.definition.RoleAlias;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.role.config.RoleExtensionConfigService;
import com.habitrain.core.role.extension.EntryStatus;
import com.habitrain.core.role.extension.ManagedRoleEntry;
import com.habitrain.core.role.extension.RoleExtensionCompiler;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import io.wifi.starrailexpress.api.registry.RoleDataPackReloadListener;
import io.wifi.starrailexpress.api.registry.RolePacks;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Default {@link RoleDiagnostics} implementation. Every v3 entry's status is a
 * <em>compiled</em> result (fix-doc §13.2) read from
 * {@link RoleExtensionRegistry#getCompiledEntries()}, which folds validation,
 * the v3 conflict analyzer and the live {@code roleExtensionsV2} config — the
 * diagnostic never guesses {@code ACTIVE} from mere registration.
 */
public final class RoleDiagnosticsImpl implements RoleDiagnostics {

    public RoleDiagnosticsImpl() {}

    @Override
    public DiagnosticReport report() {
        return new DiagnosticReport(providers(), entries(), aliases(), snapshotInfo());
    }

    @Override
    public List<DiagnosticEntry> entries() {
        List<DiagnosticEntry> out = new ArrayList<>();
        for (ManagedRoleEntry<?> entry : RoleExtensionRegistry.INSTANCE.getCompiledEntries()) {
            out.add(fromCompiled(entry));
        }
        out.addAll(invalidPacks(RolePacks.diagnostics().values()));
        for (var row : com.habitrain.core.role.behavior.RoleEventDispatcher.INSTANCE.perf()) {
            if (row.broken()) {
                out.add(new DiagnosticEntry("HOOK", row.role() + "#" + row.hook(), row.role(),
                        DiagnosticStatus.HOOK_CIRCUIT_BROKEN,
                        "circuit broken after " + row.failures() + " failures"));
            }
        }
        return List.copyOf(out);
    }

    /** Snapshot only the failure details. Callers cannot mutate the reload listener's JSON or registry. */
    static List<DiagnosticEntry> invalidPacks(java.util.Collection<RoleDataPackReloadListener.Entry> records) {
        return records.stream().filter(entry -> "INVALID".equals(entry.status()))
                .sorted(java.util.Comparator.comparing(RoleDataPackReloadListener.Entry::id))
                .map(entry -> new DiagnosticEntry("ROLE_DATA", entry.id().toString(), RoleKey.of(entry.id()),
                        DiagnosticStatus.INVALID, entry.errorDetail(), entry.codeProvider(), entry.id().toString(),
                        entry.lineage().isEmpty() ? null : String.join(" -> ", entry.lineage()), null, null))
                .toList();
    }

    /** Maps a compiled entry shell to a rich diagnostic row (§13.2). */
    private static DiagnosticEntry fromCompiled(ManagedRoleEntry<?> entry) {
        DiagnosticStatus status = toDiagnosticStatus(entry.status());
        String message = entry.statusMessage();
        if (status == DiagnosticStatus.ACTIVE) {
            if (entry.operation() == com.habitrain.core.role.extension.RoleOperation.REPLACE
                    && entry.declaration() instanceof com.habitrain.core.api.role.v3.definition.RoleReplacement repl
                    && RoleExtensionRegistry.INSTANCE.compiledReplacement(repl) == null) {
                status = DiagnosticStatus.INVALID;
                message = "replacement not compiled";
            }
            if (entry.operation() == com.habitrain.core.role.extension.RoleOperation.ALIAS
                    && entry.declaration() instanceof RoleAlias alias
                    && !aliasTargetExists(alias.to())) {
                status = DiagnosticStatus.INVALID;
                message = "alias target does not exist: " + alias.to();
            }
        }
        return new DiagnosticEntry(
                entry.operation() == null ? "ENTRY" : entry.operation().name(),
                entry.entryId(),
                entry.target(),
                status,
                message,
                entry.providerId(),
                entry.entryId(),
                enabledSource(entry),
                conflictFields(entry),
                definitionHash(entry));
    }

    private static DiagnosticStatus toDiagnosticStatus(EntryStatus status) {
        return switch (status) {
            case ACTIVE -> DiagnosticStatus.ACTIVE;
            case INVALID -> DiagnosticStatus.INVALID;
            case CONFLICT -> DiagnosticStatus.CONFLICT;
            case DISABLED -> DiagnosticStatus.DISABLED;
        };
    }

    private static String enabledSource(ManagedRoleEntry<?> entry) {
        return switch (RoleExtensionConfigService.INSTANCE.gateFor(entry.providerId(), entry.entryId())) {
            case ENABLED -> "active";
            case GLOBAL_DISABLED -> "global";
            case PROVIDER_DISABLED -> "provider";
            case ENTRY_DISABLED -> "entry";
        };
    }

    /** For a MODIFY entry, the fields that carry a configured conflict winner. */
    private static String conflictFields(ManagedRoleEntry<?> entry) {
        Object declaration = entry.declaration();
        if (!(declaration instanceof RolePatch patch)) {
            return null;
        }
        List<String> fields = new ArrayList<>();
        for (String field : RoleExtensionCompiler.fieldsSetBy(patch)) {
            if (RoleExtensionConfigService.INSTANCE.winnerFor(
                    patch.target().location(), field) != null) {
                fields.add(field);
            }
        }
        return fields.isEmpty() ? null : String.join(",", fields);
    }

    /**
     * 诊断条目的短指纹。
     *
     * <p><b>审核 R-21</b>：它与握手指纹（{@code RoleManifestHashes} 的 SHA-256）<b>同名但不同义</b>——
     * 这里只是 {@code Integer.toHexString(declaration.hashCode())}，对没有 {@code equals/hashCode}
     * 的 {@code RolePatch}/{@code RoleDefinition}/{@code RoleReplacement} 就是 identity hash，
     * <b>每次 JVM 启动都不同</b>。只可用于同一进程内的对比，不要跨进程比对或持久化。</p>
     */
    private static String definitionHash(ManagedRoleEntry<?> entry) {
        Object declaration = entry.declaration();
        if (declaration == null) {
            return null;
        }
        return Integer.toHexString(declaration.hashCode());
    }

    @Override
    public List<DiagnosticAlias> aliases() {
        List<DiagnosticAlias> out = new ArrayList<>();
        for (RoleAlias alias : RoleExtensionRegistry.INSTANCE.getAliases()) {
            boolean valid = aliasTargetExists(alias.to());
            out.add(new DiagnosticAlias(alias.from(), alias.to(), valid,
                    valid ? null : "alias target does not exist: " + alias.to()));
        }
        return out;
    }

    @Override
    public DiagnosticSnapshot snapshotInfo() {
        RoleSnapshot current = RoleSnapshotManager.INSTANCE.current();
        RoleSnapshot pending = RoleSnapshotManager.INSTANCE.pending();
        if (current == null) {
            return new DiagnosticSnapshot(new RoleSnapshotId(0), 0, 0, 0,
                    pending == null ? null : pending.id());
        }
        return new DiagnosticSnapshot(current.id(), current.roles().size(),
                current.replacedTargets().size(), current.aliases().size(),
                pending == null ? null : pending.id());
    }

    private Set<String> providers() {
        Set<String> out = new LinkedHashSet<>(RoleExtensionRegistry.INSTANCE.providerIds());
        out.addAll(RoleExtensionRegistry.INSTANCE.getProviders());
        return out;
    }

    private static boolean aliasTargetExists(RoleKey to) {
        RoleSnapshot current = RoleSnapshotManager.INSTANCE.current();
        if (current != null && current.isActive(to.location())) {
            return true;
        }
        return RoleExtensionRegistry.INSTANCE.isAdded(to.location())
                || RoleExtensionRegistry.INSTANCE.getCompiledReplacements().containsKey(to.location());
    }
}
