package com.habitrain.core.game.sre.task;

import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.config.MinigameConfigEntry;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.cca.SREPlayerMinigameTaskComponent;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

public final class CoreMinigameAssignment implements SREPlayerMinigameTaskComponent.AssignmentPolicy {
    @Override public boolean enabled(String id, AreasWorldComponent areas) {
        return ConfigManager.getInstance().isMinigameEnabledForMap(id, areas.mapName == null ? "" : areas.mapName);
    }

    @Override public String select(AreasWorldComponent areas, Player player) {
        Iterable<String> availableIds = areas.availableMinigameIds;
        String mapName = areas.mapName == null ? "" : areas.mapName;
        if (availableIds == null || player == null) {
            return null;
        }
        ConfigManager cfgMgr = ConfigManager.getInstance();
        List<String> candidates = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        float totalWeight = 0f;
        for (String id : availableIds) {
            if (id == null || id.isEmpty() || !cfgMgr.isMinigameEnabledForMap(id, mapName)) {
                continue;
            }
            MinigameConfigEntry entry = cfgMgr.getMinigameConfig(id);
            float w = entry != null ? entry.getRefreshWeight() : 1.0f;
            if (w <= 0f) {
                continue;
            }
            candidates.add(id);
            weights.add(w);
            totalWeight += w;
        }
        if (candidates.isEmpty() || totalWeight <= 0f) {
            return null;
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        float roll = player.getRandom().nextFloat() * totalWeight;
        float acc = 0f;
        for (int i = 0; i < candidates.size(); i++) {
            acc += weights.get(i);
            if (roll <= acc) {
                return candidates.get(i);
            }
        }
        return candidates.get(candidates.size() - 1);
    }
}
