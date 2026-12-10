package com.habitrain.core.game.sre.mode;

import com.habitrain.core.api.GameModeIds;
import com.habitrain.core.api.GameModeRegistry;
import com.habitrain.core.api.TaskCategory;
import com.habitrain.core.game.AbstractGameMode;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Objects;

/**
 * Lightweight Core {@link com.habitrain.core.api.GameMode} bridge for native SRE game modes
 * other than {@link SREMurderMode}.
 *
 * <p>Deliberately extends {@link AbstractGameMode} rather than {@link SREGameModeBase} so
 * one-time static SRE event/task-mirror initialization stays exclusively owned by
 * {@link SREMurderMode} while each bridged mode uniquely matches its upstream
 * {@link io.wifi.starrailexpress.api.GameMode#identifier}.</p>
 */
public final class SREBridgedGameMode extends AbstractGameMode {

    private static final List<TaskCategory> MURDER_FAMILY_TASK_CATEGORIES =
            List.of(TaskCategory.MURDER, TaskCategory.ALL);
    private static final List<TaskCategory> GENERAL_TASK_CATEGORIES =
            List.of(TaskCategory.ALL);

    private final String modeId;
    private final String displayName;
    private final ResourceLocation sreIdentifier;
    private final List<TaskCategory> taskCategories;

    public SREBridgedGameMode(
            String modeId,
            String displayName,
            ResourceLocation sreIdentifier,
            List<TaskCategory> taskCategories) {
        this.modeId = Objects.requireNonNull(modeId, "modeId");
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.sreIdentifier = Objects.requireNonNull(sreIdentifier, "sreIdentifier");
        this.taskCategories = List.copyOf(Objects.requireNonNull(taskCategories, "taskCategories"));
    }

    public static void registerRestoredModes(String modId) {
        registerOne(modId, GameModeIds.ROLE_ROTATION, "职业轮选模式", MURDER_FAMILY_TASK_CATEGORIES);
        registerOne(modId, GameModeIds.TNT_TAG, "烫手的山芋模式", GENERAL_TASK_CATEGORIES);
        registerOne(modId, GameModeIds.EVIL_WAR, "邪恶战争", MURDER_FAMILY_TASK_CATEGORIES);
        registerOne(modId, GameModeIds.SUPER_LOOSE_END, "超级亡命徒模式", GENERAL_TASK_CATEGORIES);
        registerOne(modId, GameModeIds.GAMBLER, "赌徒模式", MURDER_FAMILY_TASK_CATEGORIES);
        registerOne(modId, GameModeIds.ROLE_PICK, "阳光自选模式", MURDER_FAMILY_TASK_CATEGORIES);
    }

    private static void registerOne(
            String modId,
            String shortId,
            String displayName,
            List<TaskCategory> categories) {
        ResourceLocation sreId = ResourceLocation.parse(shortId);
        GameModeRegistry.register(modId, shortId,
                new SREBridgedGameMode(shortId, displayName, sreId, categories));
    }

    @Override
    public String getId() {
        return modeId;
    }

    @Override
    public String getDisplayName() {
        return displayName;
    }

    public ResourceLocation getSreIdentifier() {
        return sreIdentifier;
    }

    @Override
    public List<TaskCategory> getTaskCategories() {
        return taskCategories;
    }

    @Override
    public boolean isActive(ServerLevel level) {
        if (level == null) {
            return false;
        }
        try {
            SREGameWorldComponent gw = SREGameWorldComponent.KEY.get(level);
            return gw != null
                    && gw.isRunning()
                    && gw.getGameMode() != null
                    && sreIdentifier.equals(gw.getGameMode().identifier);
        } catch (Exception e) {
            return false;
        }
    }
}
