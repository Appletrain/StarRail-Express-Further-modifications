package com.habitrain.core.client;

import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.client.RoleClientExtensionApi;
import com.habitrain.core.api.role.v2.definition.RolePatch;
import com.habitrain.core.role.extension.ManagedRoleEntry;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.client.SREClient;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** The default sheriff only gains killer vision from explicit v2 grants. */
final class SheriffInstinctPolicy {
    private SheriffInstinctPolicy() {}

    static boolean suppress() {
        SREGameWorldComponent game = SREClient.gameComponent;
        if (game == null) return false;
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        SRERole role = game.getRole(player);
        return role != null && java.util.Objects.equals(role.identifier(),
                io.wifi.starrailexpress.api.TMMRoles.VIGILANTE.identifier())
                && !SREClient.isPlayerSpectatingOrCreative() && !hasExplicitInstinctGrant(role);
    }

    private static volatile ResourceLocation cachedRoleId;
    private static volatile long cachedClientRev = -1L;
    private static volatile java.util.List<ManagedRoleEntry<?>> cachedEntries;
    private static volatile Object cachedSnapshot;
    private static volatile Object cachedPayload;
    private static volatile boolean cachedGrant;

    private static boolean hasExplicitInstinctGrant(SRERole role) {
        ResourceLocation id = role.identifier();
        if (id == null) {
            return false;
        }
        RoleClientExtensionApi clientApi = RoleClientExtensionApi.instance();
        long clientRev = clientApi instanceof com.habitrain.core.role.client.RoleClientExtensionRegistry reg
                ? reg.revision() : -2L;
        java.util.List<ManagedRoleEntry<?>> entries = RoleExtensionRegistry.INSTANCE.getCompiledEntries();
        Object snap = com.habitrain.core.role.snapshot.RoleSnapshotManager.INSTANCE.current();
        Object payload = null;
        try {
            payload = com.habitrain.core.client.role.RoleSnapshotState.INSTANCE.get();
        } catch (Throwable ignored) {
        }
        if (clientRev >= 0L
                && clientRev == cachedClientRev
                && entries == cachedEntries
                && snap == cachedSnapshot
                && payload == cachedPayload
                && id.equals(cachedRoleId)) {
            return cachedGrant;
        }
        RoleKey key = RoleKey.of(id);
        boolean grant = false;
        if (!(clientApi instanceof com.habitrain.core.role.client.RoleClientExtensionRegistry reg) || reg.hasInstincts()) {
            grant = !clientApi.instinctsFor(key).isEmpty();
        }
        if (!grant) {
            for (ManagedRoleEntry<?> entry : entries) {
                if (entry.target() != null && entry.target().equals(key) && entry.declaration() instanceof RolePatch patch) {
                    if (patch.canUseInstinct() != null && Boolean.TRUE.equals(patch.canUseInstinct().value())) {
                        grant = true;
                        break;
                    }
                }
            }
        }
        if (clientRev >= 0L) {
            cachedRoleId = id;
            cachedClientRev = clientRev;
            cachedEntries = entries;
            cachedSnapshot = snap;
            cachedPayload = payload;
            cachedGrant = grant;
        }
        return grant;
    }
}
