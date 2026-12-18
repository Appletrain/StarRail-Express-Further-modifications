package com.habitrain.core.game.sre.task;

import com.habitrain.core.api.TaskDefinition;
import com.habitrain.core.api.TaskRegistry;
import com.habitrain.core.config.ConfigManager;
import com.habitrain.core.config.TaskConfigEntry;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.component.MimeKillerComponent;
import com.habitrain.core.game.sre.role.sins.component.SlothComponent;
import com.habitrain.core.role.behavior.RoleEventDispatcher;
import io.wifi.starrailexpress.api.RoleMethodDispatcher;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.cca.SREPlayerMoodComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import io.wifi.starrailexpress.progression.ProgressionDataManager;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.wifi.starrailexpress.contract.economy.QuestEvents;
import io.wifi.starrailexpress.contract.economy.EconomyEvents.LedgerCategory;

public final class QuestRewardHooks {
    private static final Logger LOGGER = LoggerFactory.getLogger(QuestRewardHooks.class);
    private QuestRewardHooks() {}

    public static void register() {
        QuestEvents.TAKE_OVER_QUEST.register(QuestRewardHooks::takeOver);
        QuestEvents.AFTER_QUEST.register((player, quest, streak, parallel) -> {
            if (player != null && !player.level().isClientSide) postQuestEffects(player, quest, streak, parallel, false);
        });
        QuestEvents.AFTER_MINIGAME.register(MinigameRewardHooks::apply);
    }

    private static TaskConfigEntry findConfigForQuest(String quest) {
        if (quest == null) return null;

        String fullId = quest.contains(":") ? quest : "habitrain_core:" + quest;
        TaskConfigEntry config = ConfigManager.getInstance().getTaskConfig(fullId);

        if (config == null) {
            for (TaskDefinition def : TaskRegistry.getAll()) {
                if (def.getTaskId().equalsIgnoreCase(quest) || def.getDisplayName().equals(quest)) {
                    config = ConfigManager.getInstance().getTaskConfig(def.getFullId());
                    if (config != null) break;
                }
            }
        }

        return config;
    }


    private static boolean isMimeKiller(Player player) {
        try {
            return HabiRoles.isHabiRole(player, HabiRoles.MIME_KILLER);
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            return false;
        }
    }

    // The normal path already grants mood. Only a complete takeover applies the configured mood reward.
    private static void postQuestEffects(Player player, String quest, int taskStreak,
                                                   boolean isParallelTask, boolean headTakeover) {
        try {
            RoleEventDispatcher.INSTANCE.notifyFinishQuest(player, quest, taskStreak, isParallelTask);
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            LOGGER.debug("[Reward] v2 finish-quest hook failed", t);
        }
        try {
            SlothComponent.onAnyTaskFinished(player, quest);
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            LOGGER.debug("[Sloth] finish-quest tracking failed", t);
        }
        if (!headTakeover) {
            return;
        }
        try {
            TaskConfigEntry config = findConfigForQuest(quest);
            if (config == null || !config.hasEmotionReward) {
                return;
            }
            SREPlayerMoodComponent.KEY.maybeGet(player).ifPresent(mood -> {
                float actualReward = isParallelTask
                        ? config.emotionReward * 1.5f
                        : config.emotionReward;
                mood.addMood(actualReward);
                LOGGER.info("[Reward] 发放配置情绪奖励: {} (并列={}) 给 {}",
                        String.format(java.util.Locale.ROOT, "%.2f", actualReward), isParallelTask, player.getName().getString());
            });
        } catch (Exception e) {
            LOGGER.error("[Reward] 发放自定义情绪奖励失败", e);
        }
    }

    private static boolean takeOver(Player player, String quest, int taskStreak, boolean isParallelTask) {
        if (player == null || player.level() == null || player.level().isClientSide) return false;

        // 默剧杀手：可做任务但不加金币，并累计狂暴折扣
        if (isMimeKiller(player)) {
            SRERole role = RoleMethodDispatcher.getCurrentRole(player);
            // 在首次副作用前锁定接管分支，防止角色回调抛错后重入上游奖励流程
            QuestTakeoverExecutor.execute(
                    () -> ProgressionDataManager.onRoundQuestFinished(player, quest),
                    null,
                    role == null ? null : () -> role.onFinishQuest(player, quest),
                    () -> MimeKillerComponent.KEY.maybeGet(player).ifPresent(MimeKillerComponent::onTaskComplete),
                    () -> postQuestEffects(player, quest, taskStreak, isParallelTask, true),
                    "默剧杀手任务");
            LOGGER.info("[Reward] 默剧杀手任务无金币，狂暴折扣+50: {}", player.getName().getString());
            return true;
        }

        TaskConfigEntry config = findConfigForQuest(quest);

        // 配置自定义金币优先（所有模式）
        if (config != null && config.hasGoldReward) {
            if (SREPlayerShopComponent.KEY.maybeGet(player).isEmpty()) {
                return false;
            }
            SRERole role = RoleMethodDispatcher.getCurrentRole(player);
            // 在首次副作用前锁定唯一结算分支，并隔离角色回调异常
            QuestTakeoverExecutor.execute(
                    () -> ProgressionDataManager.onRoundQuestFinished(player, quest),
                    role == null ? null : () -> applyCustomGoldReward(player, role, config, taskStreak, isParallelTask),
                    role == null ? null : () -> role.onFinishQuest(player, quest),
                    null,
                    () -> postQuestEffects(player, quest, taskStreak, isParallelTask, true),
                    "自定义金币奖励");
            return true;
        }
        return false;
    }

    private static void applyCustomGoldReward(Player player, SRERole role, TaskConfigEntry config,
                                                        int taskStreak, boolean isParallelTask) {
        int streakBonus = Math.min(taskStreak * io.wifi.starrailexpress.game.GameConstants.STREAK_BONUS_PER_LEVEL,
                io.wifi.starrailexpress.game.GameConstants.MAX_STREAK_BONUS);
        float rewardMultiplier = isParallelTask
                ? io.wifi.starrailexpress.game.GameConstants.PARALLEL_TASK_REWARD_MULTIPLIER
                : 1f;
        if (role.isInnocent() || role.isNeutrals()) {
            int actualReward = (int) ((config.goldReward + streakBonus) * rewardMultiplier);
            SREPlayerShopComponent.KEY.maybeGet(player).ifPresent(shop -> {
                try (var ignored = shop.classify(LedgerCategory.QUEST_REWARD)) {
                    shop.addToBalance(actualReward);
                }
                LOGGER.info("[Reward] 自定义金币奖励 (替换SRE基础): {} (并列={}, 连击加成={}) 给 {}",
                        actualReward, isParallelTask, streakBonus, player.getName().getString());
            });
        } else if (role.isKiller() && !role.isNeutrals() && !role.isInnocent()) {
            // 对齐上游：杀手自身做伪装任务不拿基础任务金币，保持上游 killerTaskIncome 分支
            int killerGain = (int) (io.wifi.starrailexpress.SREConfig.instance().killerTaskIncome * rewardMultiplier);
            if (killerGain > 0) {
                player.level().players().forEach(a -> {
                    SRERole aRole = RoleMethodDispatcher.getCurrentRole(a);
                    if (aRole != null && aRole.canUseKiller() && !aRole.isNeutrals() && !aRole.isInnocent()) {
                        SREPlayerShopComponent.KEY.maybeGet(a).ifPresent(shop -> {
                            try (var ignored = shop.classify(LedgerCategory.QUEST_REWARD)) {
                                shop.addToBalance(killerGain);
                            }
                        });
                    }
                });
            }
        }
    }

}
