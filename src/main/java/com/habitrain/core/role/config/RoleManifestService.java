package com.habitrain.core.role.config;

import com.habitrain.core.api.role.v3.RoleExtensionApi;
import com.habitrain.core.api.role.v3.RoleSnapshot;
import com.habitrain.core.network.RoleSnapshotPayload;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds the server's role-extension manifest (fix-doc §14.2). Called at join and
 * re-broadcast after every {@code roleExtensionsV2} config change so clients can
 * compare hashes and provider versions. The heavy lifting is pure
 * ({@link RoleManifestHashes}, {@link RoleManifest}); this class only gathers
 * live state from the registry, the snapshot manager and the config service.
 */
public final class RoleManifestService {

    private RoleManifestService() {}

    /**
     * The capability set the v3 platform fully supports in this release
     * (audit P1-2: granular client capabilities replace the coarse
     * {@code client_ext}, so a provider can tell what is actually consumed).
     * {@code client_hud} is stable only for the TEXT/BADGE kinds the stock
     * client actually renders.
     */
    public static final Set<String> CAPABILITIES = Set.of(
            "add", "modify", "replace", "alias", "state", "action", "hooks",
            "client_hud", "client_instinct", "client_skin",
            "client_name_render", "client_screen");

    /**
     * Capabilities that are registered and diagnosable but not fully backed by
     * a stock visual model. ICON/PROGRESS/COOLDOWN/CHARGE HUD kinds currently
     * use text fallback rendering ({@code client_hud_visual}). Advertised
     * separately so no provider mistakes a stored declaration for a delivered
     * feature.
     */
    public static final Set<String> EXPERIMENTAL_CAPABILITIES = Set.of("client_hud_visual");

    private static volatile @org.jetbrains.annotations.Nullable RoleManifest roundManifest;

    /**
     * Captures the active round's manifest before a mid-round config change
     * mutates the live config/compiled entries, so players who join mid-round
     * receive the manifest matching the active round snapshot.
     */
    public static void freezeRoundManifestIfNeeded() {
        if ((RoleSnapshotManager.INSTANCE.round() != null || RoleSnapshotManager.INSTANCE.lastEnded() != null)
                && roundManifest == null) {
            roundManifest = buildLive(null);
        }
    }

    public static void clearRoundManifest() {
        roundManifest = null;
    }

    public static RoleManifest build() {
        return build(null);
    }

    // The JOIN projection already contains the full declaration hash and the live config JSON.
    // A frozen round (including settlement) always overrides those live values.
    static RoleManifest build(RoleSnapshotPayload projection) {
        if (RoleSnapshotManager.INSTANCE.round() != null || RoleSnapshotManager.INSTANCE.lastEnded() != null) {
            RoleManifest frozen = roundManifest;
            if (frozen != null) {
                return frozen;
            }
        }
        return buildLive(projection);
    }

    private static RoleManifest buildLive(RoleSnapshotPayload projection) {
        String coreApi = RoleExtensionApi.instance().apiVersion();
        List<RoleProviderManifest> providers = providers();
        RoleSnapshot lobbySnap = RoleSnapshotManager.INSTANCE.lobby();
        String lobby = lobbySnap == null ? "none" : lobbySnap.id().toString();
        RoleSnapshot round = RoleSnapshotManager.INSTANCE.round();
        String roundId = round == null ? null : round.id().toString();
        String definitionHash = projection == null ? RoleManifestHashes.definitionHash() : projection.definitionHash();
        String presentationHash = RoleManifestHashes.presentationHash(RoleSnapshotManager.INSTANCE.current());
        String configJson = projection == null ? RoleExtensionConfigService.INSTANCE.toJsonString() : projection.configJson();
        return new RoleManifest(coreApi, providers, CAPABILITIES,
                definitionHash, lobby, roundId, presentationHash, configJson,
                EXPERIMENTAL_CAPABILITIES);
    }

    /**
     * The authoritative provider list (audit P1-4): every provider whose
     * registration transaction committed, whatever declaration types it used,
     * with {@code requiredClient} taken from the provider's own explicit
     * declaration — never guessed from entrypoint presence.
     */
    private static List<RoleProviderManifest> providers() {
        Set<String> ids = new LinkedHashSet<>(RoleExtensionRegistry.INSTANCE.providerIds());
        Set<String> required = RoleExtensionRegistry.INSTANCE.requiredClientProviderIds();
        List<RoleProviderManifest> out = new ArrayList<>();
        for (String providerId : ids) {
            out.add(new RoleProviderManifest(providerId, versionOf(providerId),
                    required.contains(providerId)));
        }
        return out;
    }

    private static String versionOf(String providerId) {
        try {
            var container = FabricLoader.getInstance().getModContainer(providerId);
            return container.map(mc -> mc.getMetadata().getVersion().getFriendlyString()).orElse("");
        } catch (Throwable t) {
            return "";
        }
    }
}
