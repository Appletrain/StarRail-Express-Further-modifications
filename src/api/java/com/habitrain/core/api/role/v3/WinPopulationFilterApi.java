package com.habitrain.core.api.role.v3;

import io.wifi.starrailexpress.contract.match.PlayerRuleEvents;
import net.minecraft.server.level.ServerPlayer;
import java.util.function.Predicate;

/** Changes the elimination census only, leaving income and other player processing intact. */
public final class WinPopulationFilterApi {
    private WinPopulationFilterApi() {}
    public static void register(Predicate<ServerPlayer> include) {
        PlayerRuleEvents.WIN_POPULATION.register(include::test);
    }
}
