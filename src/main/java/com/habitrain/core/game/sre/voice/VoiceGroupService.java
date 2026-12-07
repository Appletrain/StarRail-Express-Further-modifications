package com.habitrain.core.game.sre.voice;

import com.habitrain.core.game.sre.mode.RepairModeManager;
import com.habitrain.core.game.sre.mode.SREGameModeBase;
import com.habitrain.core.game.sre.mode.SREGameModeState;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.mojang.brigadier.context.CommandContext;
import io.wifi.starrailexpress.game.GameUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 语音群组服务 — 处理 /habi_group 命令的临时语音群组创建、玩家加入逻辑、大厅群组操作及淘汰观战群组隔离保障。
 * 所有直接触碰 {@code de.maxhenkel.voicechat.api.*} 与 {@code TrainVoicePlugin} 的字节码引用均隔离在静态内部类
 * {@link Impl} 中，外部方法先经过 {@link VoiceChatPresence#isLoaded()} 守卫，彻底杜绝未安装 Simple Voice Chat 时的
 * {@link NoClassDefFoundError} 类加载崩溃。
 */
public final class VoiceGroupService {
    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|VoiceGroupService");

    private VoiceGroupService() {}

    public static boolean isServerApiReady() {
        if (!VoiceChatPresence.isLoaded()) {
            return false;
        }
        try {
            return Impl.isServerApiReady();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean tryAddPlayerToLobbyGroup(SREGameModeState state, UUID lobbyGroupId, UUID playerUUID) {
        if (!isServerApiReady()) {
            return false;
        }
        try {
            return Impl.tryAddPlayerToLobbyGroup(state, lobbyGroupId, playerUUID);
        } catch (Throwable t) {
            LOGGER.error("[VoiceGroup] failed to set group for player {}", playerUUID, t);
            return false;
        }
    }

    public static int leaveLobbyGroupForAllOnline(MinecraftServer server, UUID lobbyGroupId) {
        if (server == null || !isServerApiReady()) {
            return 0;
        }
        try {
            return Impl.leaveLobbyGroupForAllOnline(server, lobbyGroupId);
        } catch (Throwable t) {
            LOGGER.debug("[VoiceGroup] failed to leave lobby group", t);
            return 0;
        }
    }

    public static boolean isPlayerInLobbyGroup(UUID playerId, UUID lobbyGroupId) {
        if (playerId == null || !isServerApiReady()) {
            return false;
        }
        try {
            return Impl.isPlayerInLobbyGroup(playerId, lobbyGroupId);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 确保已淘汰/休息区玩家处于 {@code Group.Type.NORMAL} 的 {@code Train Spectators} 语音群组中：
     * 组内可以交流，并能听到组外活人的距离语音，但组内发言不向组外广播。
     * NORMAL 同时适用于冒险模式的休息区玩家；ISOLATED 会阻断收听活人，OPEN 则允许向组外传声。
     * 重连后待 SVC UDP 握手完成时自动补入群组。
     */
    public static void ensureSpectatorVoiceGroup(UUID playerId) {
        if (playerId == null || !VoiceChatPresence.isLoaded()) {
            return;
        }
        try {
            Impl.ensureSpectatorVoiceGroup(playerId);
        } catch (Throwable t) {
            LOGGER.debug("[VoiceGroupService] ensureSpectatorVoiceGroup failed for {}: {}", playerId, t.toString());
        }
    }

    /**
     * 安全移出观战语音群组（仅在安装了 voicechat 时执行）。
     */
    public static void resetPlayerVoiceGroup(UUID playerId) {
        if (playerId == null || !VoiceChatPresence.isLoaded()) {
            return;
        }
        try {
            Impl.resetPlayerVoiceGroup(playerId);
        } catch (Throwable t) {
            LOGGER.debug("[VoiceGroupService] resetPlayerVoiceGroup failed for {}: {}", playerId, t.toString());
        }
    }

    /**
     * 执行 /habi_group 命令：将范围内玩家加入临时语音群组。
     */
    public static int executeInstantGroup(CommandContext<CommandSourceStack> context, int range) {
        // 审核 B25：显式的可选依赖守卫（voicechat 只在 fabric.mod.json 里 suggests）。
        if (!VoiceChatPresence.isLoaded()) {
            context.getSource().sendFailure(Component.translatable("message.habitrain_core.voice.unavailable"));
            return 0;
        }
        CommandSourceStack source = context.getSource();
        ServerPlayer sender = source.getPlayer();
        if (sender == null) {
            source.sendFailure(Component.translatable("message.habitrain_core.voice.players_only"));
            return 0;
        }
        MinecraftServer srv = source.getServer();
        if ((srv != null && SREGameModeBase.isAnySreGameStartingOrRunning(srv))
                || GameUtils.isGameRunning(sender)
                || RepairModeManager.isRepairer(sender)) {
            source.sendFailure(Component.translatable("message.habitrain_core.voice.match_running"));
            return 0;
        }
        try {
            return Impl.executeInstantGroup(source, sender, srv, range);
        } catch (Throwable t) {
            LOGGER.warn("执行 /habi_group 时发生异常", t);
            source.sendFailure(Component.translatable("message.habitrain_core.voice.unavailable"));
            return 0;
        }
    }

    private static final class Impl {
        private Impl() {}

        static boolean isServerApiReady() {
            return !io.wifi.starrailexpress.compat.TrainVoicePlugin.isVoiceChatMissing()
                    && io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API != null;
        }

        static boolean tryAddPlayerToLobbyGroup(SREGameModeState state, UUID lobbyGroupId, UUID playerUUID) {
            de.maxhenkel.voicechat.api.VoicechatServerApi api = io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API;
            if (api == null) return false;
            de.maxhenkel.voicechat.api.VoicechatConnection connection = api.getConnectionOf(playerUUID);
            if (connection == null) return false;

            de.maxhenkel.voicechat.api.Group current = connection.getGroup();
            if (current != null) {
                if (lobbyGroupId.equals(current.getId())) {
                    return true;
                }
                // 保留玩家通过 /habi_group 自建的临时群组，不被周期性大厅重同步覆盖
                if (!io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP_ID.equals(current.getId())) {
                    return true;
                }
            }

            de.maxhenkel.voicechat.api.Group lobbyGroup =
                    state.getLobbyGroup() instanceof de.maxhenkel.voicechat.api.Group existing ? existing : null;
            if (lobbyGroup == null) {
                lobbyGroup = api.groupBuilder()
                        .setId(lobbyGroupId)
                        .setName("LobbyChat")
                        .setPersistent(true)
                        .setType(de.maxhenkel.voicechat.api.Group.Type.OPEN)
                        .setHidden(false)
                        .build();
                state.setLobbyGroup(lobbyGroup);
            }
            connection.setGroup(lobbyGroup);
            LOGGER.info("[VoiceGroup] successfully added {} to lobby group", playerUUID);
            return true;
        }

        static int leaveLobbyGroupForAllOnline(MinecraftServer server, UUID lobbyGroupId) {
            de.maxhenkel.voicechat.api.VoicechatServerApi api = io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API;
            if (api == null) return 0;
            int left = 0;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                try {
                    de.maxhenkel.voicechat.api.VoicechatConnection connection = api.getConnectionOf(player.getUUID());
                    if (connection == null) continue;
                    de.maxhenkel.voicechat.api.Group group = connection.getGroup();
                    if (group != null && lobbyGroupId.equals(group.getId())) {
                        connection.setGroup(null);
                        left++;
                    }
                } catch (Exception e) {
                    LOGGER.debug("[VoiceGroup] failed to leave lobby group for {}", player.getUUID(), e);
                }
            }
            return left;
        }

        static boolean isPlayerInLobbyGroup(UUID playerId, UUID lobbyGroupId) {
            de.maxhenkel.voicechat.api.VoicechatServerApi api = io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API;
            if (api == null) return false;
            de.maxhenkel.voicechat.api.VoicechatConnection connection = api.getConnectionOf(playerId);
            if (connection == null) {
                return false;
            }
            de.maxhenkel.voicechat.api.Group group = connection.getGroup();
            return group != null && lobbyGroupId.equals(group.getId());
        }

        static void ensureSpectatorVoiceGroup(UUID playerId) {
            if (io.wifi.starrailexpress.compat.TrainVoicePlugin.isVoiceChatMissing()
                    || io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API == null) {
                return;
            }
            de.maxhenkel.voicechat.api.VoicechatServerApi api = io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API;
            de.maxhenkel.voicechat.api.VoicechatConnection conn = api.getConnectionOf(playerId);
            if (conn == null) {
                return;
            }
            if (io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP == null
                    || io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP.getType() != de.maxhenkel.voicechat.api.Group.Type.NORMAL) {
                io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP = api.groupBuilder()
                        .setHidden(true)
                        .setId(io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP_ID)
                        .setName("Train Spectators")
                        .setPersistent(true)
                        .setType(de.maxhenkel.voicechat.api.Group.Type.NORMAL)
                        .build();
            }
            de.maxhenkel.voicechat.api.Group current = conn.getGroup();
            if (io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP != null && (current == null
                    || !io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP_ID.equals(current.getId())
                    || current.getType() != de.maxhenkel.voicechat.api.Group.Type.NORMAL)) {
                conn.setGroup(io.wifi.starrailexpress.compat.TrainVoicePlugin.GROUP);
            }
        }

        static void resetPlayerVoiceGroup(UUID playerId) {
            io.wifi.starrailexpress.compat.TrainVoicePlugin.resetPlayer(playerId);
        }

        static int executeInstantGroup(CommandSourceStack source, ServerPlayer sender, MinecraftServer srv, int range) {
            if (io.wifi.starrailexpress.compat.TrainVoicePlugin.isVoiceChatMissing()
                    || io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API == null) {
                source.sendFailure(Component.translatable("message.habitrain_core.voice.not_ready"));
                return 0;
            }
            de.maxhenkel.voicechat.api.VoicechatServerApi api = io.wifi.starrailexpress.compat.TrainVoicePlugin.SERVER_API;
            if (api.getConnectionOf(sender.getUUID()) == null) {
                source.sendFailure(Component.translatable("message.habitrain_core.voice.not_connected"));
                return 0;
            }
            boolean senderEliminated = GameUtils.isPlayerEliminated(sender);
            boolean senderResting = EliminatedRestAreaService.isResting(sender);
            List<ServerPlayer> nearby = new ArrayList<>();
            if (srv != null) {
                for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
                    if (p.getUUID().equals(sender.getUUID())) continue;
                    if (!p.level().dimension().equals(sender.level().dimension())) continue;
                    if (RepairModeManager.isRepairer(p)) continue;
                    if (GameUtils.isPlayerEliminated(p) != senderEliminated) continue;
                    if (EliminatedRestAreaService.isResting(p) != senderResting) continue;
                    if (p.distanceToSqr(sender) <= (double) range * range) {
                        nearby.add(p);
                    }
                }
            }
            if (nearby.isEmpty()) {
                source.sendSuccess(() -> Component.translatable("message.habitrain_core.voice.no_nearby", range), true);
                return 0;
            }
            de.maxhenkel.voicechat.api.Group tempGroup;
            try {
                tempGroup = api.groupBuilder()
                        .setId(UUID.randomUUID()).setName("临时群组")
                        .setPersistent(false).setType(de.maxhenkel.voicechat.api.Group.Type.OPEN).setHidden(false).build();
            } catch (Exception e) {
                source.sendFailure(Component.translatable("message.habitrain_core.voice.create_failed"));
                return 0;
            }
            try {
                de.maxhenkel.voicechat.api.VoicechatConnection conn = api.getConnectionOf(sender.getUUID());
                if (conn != null) conn.setGroup(tempGroup);
            } catch (Exception e) {
                LOGGER.warn("将发送者加入临时语音群组时失败", e);
            }
            int count = 0;
            for (ServerPlayer p : nearby) {
                try {
                    de.maxhenkel.voicechat.api.VoicechatConnection conn = api.getConnectionOf(p.getUUID());
                    if (conn != null) {
                        conn.setGroup(tempGroup);
                        count++;
                    }
                } catch (Exception e) {
                    LOGGER.warn("将附近玩家加入临时语音群组时失败", e);
                }
            }
            final int finalCount = count;
            source.sendSuccess(() -> Component.translatable("message.habitrain_core.voice.nearby_added", finalCount, range), true);
            Component notify = Component.translatable("message.habitrain_core.voice.joined");
            for (ServerPlayer p : nearby) {
                if (api.getConnectionOf(p.getUUID()) != null) p.sendSystemMessage(notify);
            }
            LOGGER.info("[HabiGroup] {} 执行 /habi_group {}，{} 名玩家", sender.getName().getString(), range, count);
            return count;
        }
    }
}
