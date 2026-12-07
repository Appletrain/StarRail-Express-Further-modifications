package com.habitrain.core.game.sre.role;

import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/** Refreshes long-lived SRE role-card state after an override snapshot rebuild. */
public final class SreRoleRefreshService {
    private SreRoleRefreshService() {}

    public static void refreshServer(MinecraftServer server) {
        if (server == null) return;
        server.getAllLevels().forEach(SreRoleRefreshService::refreshLevel);
    }

    public static void refreshLevel(Level level) {}
}
