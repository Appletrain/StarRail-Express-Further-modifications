package com.habitrain.core.api.spi;

import com.habitrain.core.api.PlayerSyncApi;
import net.minecraft.server.MinecraftServer;
import java.util.Optional;

@FunctionalInterface
public interface PlayerSyncBridge {
    Optional<PlayerSyncApi.Snapshot> snapshot(MinecraftServer server);
}
