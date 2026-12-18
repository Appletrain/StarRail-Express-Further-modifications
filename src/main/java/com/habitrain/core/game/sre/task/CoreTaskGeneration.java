package com.habitrain.core.game.sre.task;

import com.habitrain.core.api.GameModeRegistry;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.task.TaskManager;
import io.wifi.starrailexpress.api.TaskGenerationPolicy;
import io.wifi.starrailexpress.cca.AreasWorldComponent;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent.Task;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent.TrainTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** One flat weighted draw, with built-in mirror tasks excluded from the DLC pool. */
public final class CoreTaskGeneration implements TaskGenerationPolicy {
    private static final Set<String> BUILTIN_SRE_TASK_IDS = SreTaskMirrors.ids();

    @Override public boolean forceSleep(Player player) {
        return player instanceof ServerPlayer serverPlayer && SlothComponent.KEY.get(serverPlayer).hasForcedSleepTask();
    }

    @Override public TrainTask select(SREPlayerTaskComponent component, Set<String> disabled,
                                      Set<String> enabledScenes, Function<Task, TrainTask> originalFactory) {
        Player player = component.getPlayer();
        var manager = TaskManager.getInstance();
        String map = manager.getCurrentMapName(player);
        var category = manager.getCurrentGameModeCategory(player);
        var active = player.level() instanceof ServerLevel level
                ? GameModeRegistry.getActiveForLevel(level).orElse(null) : null;
        float mood = component.playerMoodComponent == null ? 1f : component.playerMoodComponent.getMood();
        var entries = new ArrayList<Map.Entry<Object, Float>>();
        float total = TaskWeightCalculator.addOriginalTasks(entries, mood, disabled, map, manager,
                active, player, component.tasks, component.timesGotten, BUILTIN_SRE_TASK_IDS, enabledScenes);
        total += DlcTaskPoolBuilder.addDlcTasks(entries, manager, map, category, disabled,
                active, player, BUILTIN_SRE_TASK_IDS);
        return TaskSelector.weightedSelect(entries, total, player, originalFactory,
                def -> DlcTaskTracker.createAndTrackDlcTask(def, player));
    }

    @Override public void reset(Player player) {
        if (player != null) TaskManager.getInstance().cancelAllTrackedTasks(player);
    }
    @Override public void tick(Player player) {
        if (player != null) PerPlayerTaskTicker.tick(player);
    }
    @Override public boolean exerciseFloor(Block block) { return ExerciseTaskBlocks.isExerciseFloor(block); }
    @Override public void mapLoaded(ServerLevel level, boolean success) {
        CustomTaskBlockScanner.onMapLoadFinished(level, success);
    }
    @Override public void taskBlocksReady(ServerLevel level, AreasWorldComponent areas) {
        if (level != null) CustomTaskBlockScanner.ensureCurrent(level, areas);
    }
}
