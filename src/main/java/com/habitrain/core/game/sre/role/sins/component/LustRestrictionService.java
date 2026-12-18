package com.habitrain.core.game.sre.role.sins.component;

import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.game.sre.rest.EliminatedRestAreaService;
import com.habitrain.core.game.sre.role.HabiRoles;
import com.habitrain.core.game.sre.role.sins.SevenSins;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.event.OnGameEnd;
import io.wifi.starrailexpress.event.OnGameStarted;
import io.wifi.starrailexpress.event.OnPlayerDeath;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.api.SREGameModes;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reconciles only Lust's identity-hiding contribution after all death/role/rest transitions finish. */
public final class LustRestrictionService {
    private static final Map<ResourceKey<Level>, LustRestrictionState> ROUNDS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, ResourceKey<Level>> DEATH_MATCHES =
            new java.util.concurrent.ConcurrentHashMap<>();

    private LustRestrictionService() {}

    static final String SYNC_KEY = "habitrain_core:lust_identity_hidden";

    public static void init() {
        io.wifi.starrailexpress.contract.combat.IdentityRestrictions.register(SYNC_KEY);
        OnPlayerDeath.EVENT.register((player, reason) -> onDeath(player));
        OnGameStarted.EVENT.register(LustRestrictionService::resetRound);
        OnGameEnd.EVENT.register((level, game) -> resetRound(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ROUNDS.clear();
            DEATH_MATCHES.clear();
        });
        // Observe source changes every tick, but write/sync only when the derived flag changes.
        // END_SERVER_TICK also covers role changes, disconnects and dimension/rest transfers.
        ServerTickEvents.END_SERVER_TICK.register(LustRestrictionService::reconcile);
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            if (com.habitrain.core.internal.FakePlayerGuards.isFakePlayer(player)) {
                return;
            }
            if (player != null && !DEATH_MATCHES.containsKey(player.getUUID())) {
                setHidden(player, false, 0);
            }
        });
    }

    private static boolean active(ServerLevel level) {
        var game = SREGameWorldComponent.KEY.get(level);
        return game != null && game.getGameStatus() == SREGameWorldComponent.GameStatus.ACTIVE
                && game.getGameMode() != null;
    }

    private static @Nullable LustRestrictionState roundState(@Nullable ResourceKey<Level> match) {
        return match == null ? null : ROUNDS.get(match);
    }

    static void recordDeath(@Nullable ResourceKey<Level> dimension, @Nullable UUID playerId) {
        if (dimension == null || playerId == null) return;
        ROUNDS.computeIfAbsent(dimension, ignored -> new LustRestrictionState()).died(playerId);
        DEATH_MATCHES.put(playerId, dimension);
    }

    static boolean isConfirmedDeadId(@Nullable UUID playerId) {
        if (playerId == null) return false;
        var state = roundState(DEATH_MATCHES.get(playerId));
        return state != null && state.isDead(playerId);
    }

    static boolean clearDeathOnRevival(@Nullable UUID playerId) {
        if (playerId == null) return false;
        var state = roundState(DEATH_MATCHES.remove(playerId));
        if (state == null) return false;
        state.revived(playerId);
        return true;
    }

    static boolean markExemptId(@Nullable UUID playerId) {
        if (playerId == null) return false;
        var state = roundState(DEATH_MATCHES.get(playerId));
        return state != null && state.exempt(playerId);
    }

    static boolean isExemptId(@Nullable UUID playerId) {
        if (playerId == null) return false;
        var state = roundState(DEATH_MATCHES.get(playerId));
        return state != null && state.isExempt(playerId);
    }

    static void resetTablesForTest() {
        ROUNDS.clear();
        DEATH_MATCHES.clear();
    }

    public static boolean isConfirmedDead(Player player) {
        if (player == null || player.level() == null || player.level().isClientSide()) return false;
        return isConfirmedDeadId(player.getUUID());
    }

    public static boolean isEffectiveLust(ServerLevel level, Player player) {
        return active(level) && player instanceof ServerPlayer online && player.level() == level
                && level.getServer().getPlayerList().getPlayer(player.getUUID()) == online
                && !EliminatedRestAreaService.isResting(online)
                && LustComponent.isAliveParticipant(player)
                && HabiRoles.isHabiRole(player, SevenSins.LUST);
    }

    public static void onDeath(Player player) {
        if (player == null || !(player.level() instanceof ServerLevel level) || !active(level)
                || SREGameWorldComponent.KEY.get(level).getRole(player) == null) return;
        recordDeath(level.dimension(), player.getUUID());
    }

    /** Re-judging spectators must not create a new death or discard an existing exemption. */
    public static void onPenaltyHandled(Level level, List<? extends Player> victims) {
        if (!(level instanceof ServerLevel match) || !active(match)) return;
        for (Player victim : victims) {
            if (!victim.isCreative() && GameUtils.isPlayerEliminated(victim)) onDeath(victim);
        }
    }

    /** Called only by actual revival paths, never by init/clear, login or rest occupancy. */
    public static void onRevival(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.isCreative()
                || EliminatedRestAreaService.isEnteringRest(player)
                || EliminatedRestAreaService.isResting(player)) return;
        clearDeathOnRevival(player.getUUID());
        setHidden(player, false, 0);
    }

    private static void resetRound(ServerLevel level) {
        ROUNDS.remove(level.dimension());
        Set<UUID> reset = new HashSet<>();
        DEATH_MATCHES.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(level.dimension())) return false;
            reset.add(entry.getKey());
            return true;
        });
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (reset.contains(player.getUUID()) || player.level() == level) setHidden(player, false, 0);
        }
    }

    private static void reconcile(MinecraftServer server) {
        if (!ROUNDS.isEmpty()) {
            ROUNDS.keySet().removeIf(dimension -> server.getLevel(dimension) == null);
        }
        if (!DEATH_MATCHES.isEmpty()) {
            DEATH_MATCHES.values().removeIf(dimension -> server.getLevel(dimension) == null);
        }
        Map<ResourceKey<Level>, Integer> owners = null;
        for (ServerLevel level : server.getAllLevels()) {
            if (!active(level)) {
                if (ROUNDS.containsKey(level.dimension())) resetRound(level);
                continue;
            }
            // Covers joining an existing match and death paths that did not emit OnPlayerDeath.
            List<ServerPlayer> levelPlayers = level.players();
            onPenaltyHandled(level, levelPlayers);
            int count = 0;
            for (ServerPlayer player : levelPlayers) {
                if (isEffectiveLust(level, player)) count++;
            }
            if (owners == null) owners = new HashMap<>(4);
            owners.put(level.dimension(), count);
        }
        if (DEATH_MATCHES.isEmpty()) {
            return;
        }
        // Offline deaths stay in the round table. Reconnected entities receive the same death's flag.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var match = DEATH_MATCHES.get(player.getUUID());
            if (match == null) continue;
            var state = roundState(match);
            int count = owners == null ? 0 : owners.getOrDefault(match, 0);
            setHidden(player, state != null && state.hidden(player.getUUID(), count > 0), count);
        }
    }

    /** Invoked exclusively by the successful existing penalty-stop command branch. */
    public static void adminExempt(DeathPenaltyComponent penalty) {
        if (penalty == null || !(penalty.getPlayer() instanceof ServerPlayer player)) return;
        if (!isConfirmedDead(player) && !player.isCreative() && GameUtils.isPlayerEliminated(player)) onDeath(player);
        UUID playerId = player.getUUID();
        if (markExemptId(playerId)) {
            setHidden(player, false, 0);
            // Also send the current upstream fields if the Lust flag was already clear.
            penalty.sync();
            HabiTrainCore.LOGGER.info("[LustRestriction] admin exemption: player={}, match={}, upstreamExpiry={}, camera={}, position={}",
                    playerId, playerId == null ? null : DEATH_MATCHES.get(playerId), penalty.penaltyExpiry,
                    penalty.limitCameraUUID, penalty.limitPos);
        }
    }

    public static Component adminFeedback(ServerPlayer player) {
        if (player == null || !isExemptId(player.getUUID())) {
            return Component.translatable("message.habitrain_core.sin_lust.admin_not_eliminated");
        }
        var penalty = DeathPenaltyComponent.KEY.get(player);
        return Component.translatable(penalty.penaltyExpiry != 0 || penalty.limitCameraUUID != null || penalty.limitPos != null
                ? "message.habitrain_core.sin_lust.admin_other_restrictions"
                : "message.habitrain_core.sin_lust.admin_exempt");
    }

    private static void setHidden(ServerPlayer player, boolean hidden, int owners) {
        var penalty = DeathPenaltyComponent.KEY.getNullable(player);
        if (penalty == null || penalty.identityRestrictions.includes(SYNC_KEY) == hidden) return;
        penalty.identityRestrictions.set(SYNC_KEY, hidden);
        UUID playerId = player.getUUID();
        HabiTrainCore.LOGGER.info("[LustRestriction] player={}, match={}, hidden={}, effectiveLust={}, upstreamExpiry={}, camera={}, position={}",
                playerId, playerId == null ? null : DEATH_MATCHES.get(playerId), hidden, owners,
                penalty.penaltyExpiry, penalty.limitCameraUUID, penalty.limitPos);
        if (hidden || penalty.penaltyExpiry == 0) {
            player.sendSystemMessage(Component.translatable(hidden
                    ? "message.habitrain_core.sin_lust.death_hidden"
                    : "message.habitrain_core.sin_lust.death_unhidden"));
        }
    }
}
