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
import io.wifi.starrailexpress.rules.ReplayRules;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.agmas.harpymodloader.events.ModdedRoleAssigned;
import org.agmas.harpymodloader.events.ModdedRoleRemoved;
import org.agmas.noellesroles.component.DeathPenaltyComponent;
import org.jetbrains.annotations.Nullable;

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
        // Initial role sync can precede the first penalty projection for a new spectator.
        ReplayRules.cantSendReplay.add(viewer -> GameUtils.isPlayerSpectator(viewer)
                && !isExemptId(viewer.getUUID()) && active(viewer.serverLevel())
                && countEffectiveLust(viewer.serverLevel(), null) > 0);
        OnPlayerDeath.EVENT.register((player, reason) -> onDeath(player));
        OnGameStarted.EVENT.register(LustRestrictionService::resetRound);
        OnGameEnd.EVENT.register((level, game) -> resetRound(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ROUNDS.clear();
            DEATH_MATCHES.clear();
        });
        // The event projection is checked against the full scan every tick, including silent role changes.
        ServerTickEvents.END_SERVER_TICK.register(LustRestrictionService::reconcile);
        ModdedRoleAssigned.EVENT.register((player, role) -> refresh(player.serverLevel(), null));
        ModdedRoleRemoved.EVENT.register((player, role) -> {
            if (role == SevenSins.LUST && player instanceof ServerPlayer serverPlayer) {
                refresh(serverPlayer.serverLevel(), null);
            }
        });
        com.habitrain.core.internal.ServerDisconnect.round((handler, server) -> {
            ServerPlayer leaving = handler.player;
            // The departing player can still be in both player lists.
            refresh(leaving.serverLevel(), leaving);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            if (com.habitrain.core.internal.FakePlayerGuards.isFakePlayer(player)) {
                return;
            }
            var match = DEATH_MATCHES.get(player.getUUID());
            if (match == null) {
                if (active(player.serverLevel()) && GameUtils.isPlayerSpectator(player)) {
                    onPenaltyHandled(player.serverLevel(), List.of(player));
                } else {
                    setHidden(player, false, 0, false);
                    refresh(player.serverLevel(), null);
                }
            } else {
                ServerLevel level = server.getLevel(match);
                if (level != null) refresh(level, null);
                else setHidden(player, false, 0, false);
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
        recordDeath(dimension, playerId, false);
    }

    /** Count a recovery only if this scan actually inserted the death for this match. */
    static synchronized boolean recordDeath(@Nullable ResourceKey<Level> dimension, @Nullable UUID playerId,
                                            boolean recovered) {
        if (dimension == null || playerId == null) return false;
        // Spectator checks during a rest transfer must not move an existing death to the lobby.
        if (DEATH_MATCHES.containsKey(playerId)) return false;
        var state = ROUNDS.computeIfAbsent(dimension, ignored -> new LustRestrictionState());
        state.died(playerId);
        if (recovered) state.recoveredDeath();
        // Publish the lookup key last. Readers never see a newly claimed death without its state.
        DEATH_MATCHES.put(playerId, dimension);
        return true;
    }

    private static int countEffectiveLust(ServerLevel level, @Nullable ServerPlayer leaving) {
        int count = 0;
        var game = SREGameWorldComponent.KEY.get(level);
        for (var entry : game.roleView().entrySet()) {
            if (!HabiRoles.sameRole(entry.getValue(), SevenSins.LUST)) continue;
            var player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null && player != leaving && isEffectiveLust(level, player)) count++;
        }
        return count;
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
        recordDeath(level.dimension(), player.getUUID(), false);
        refresh(level, null);
    }

    /** Re-judging spectators must not create a new death or discard an existing exemption. */
    public static void onPenaltyHandled(Level level, List<? extends Player> victims) {
        if (!(level instanceof ServerLevel match) || !active(match)) return;
        int owners = countEffectiveLust(match, null);
        for (Player victim : victims) {
            if (!(victim instanceof ServerPlayer viewer) || !eliminatedParticipant(match, victim)) continue;
            recordDeath(match.dimension(), viewer.getUUID(), false);
            // During JOIN the connecting entity may not yet be enumerable in the player list.
            if (match.dimension().equals(DEATH_MATCHES.get(viewer.getUUID()))) {
                setHidden(viewer, owners > 0 && !isExemptId(viewer.getUUID()), owners, true);
            }
        }
        refresh(match, null);
    }

    // A mid-round spectator can join without a role. Protect their very first role view too.
    private static boolean eliminatedParticipant(ServerLevel match, Player player) {
        return player.level() == match && !player.isCreative()
                && (GameUtils.isPlayerSpectator(player) || (GameUtils.isPlayerEliminated(player)
                && SREGameWorldComponent.KEY.get(match).getRole(player) != null));
    }

    /** Called only by actual revival paths, never by init/clear, login or rest occupancy. */
    public static void onRevival(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.isCreative()
                || EliminatedRestAreaService.isEnteringRest(player)
                || EliminatedRestAreaService.isResting(player)) return;
        boolean revived = clearDeathOnRevival(player.getUUID());
        setHidden(player, false, 0, false);
        if (revived || isEffectiveLust(player.serverLevel(), player)) refresh(player.serverLevel(), null);
    }

    private static void resetRound(ServerLevel level) {
        var state = ROUNDS.remove(level.dimension());
        if (state != null) {
            HabiTrainCore.LOGGER.info("[LustRestriction] match={}, recoveredDeaths={}, repairedFlags={}",
                    level.dimension(), state.recoveredDeaths(), state.repairedFlags());
        }
        Set<UUID> reset = new HashSet<>();
        DEATH_MATCHES.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(level.dimension())) return false;
            reset.add(entry.getKey());
            return true;
        });
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (reset.contains(player.getUUID()) || player.level() == level && !isConfirmedDead(player)) {
                setHidden(player, false, 0, false);
            }
        }
    }

    private static void refresh(ServerLevel level, @Nullable ServerPlayer leaving) {
        if (ROUNDS.containsKey(level.dimension()) && active(level)) project(level, leaving, false);
    }

    private static void project(ServerLevel level, @Nullable ServerPlayer leaving, boolean scan) {
        var state = roundState(level.dimension());
        if (state == null) return;
        int count = countEffectiveLust(level, leaving);
        // Look up the original match, even for a replacement entity or someone in the rest dimension.
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (player == leaving || !level.dimension().equals(DEATH_MATCHES.get(id))) continue;
            boolean changed = setHidden(player, state.hidden(id, count > 0), count, true);
            if (scan && changed) state.repairedFlag();
        }
    }

    private static void reconcile(MinecraftServer server) {
        if (!ROUNDS.isEmpty()) {
            ROUNDS.keySet().removeIf(dimension -> server.getLevel(dimension) == null);
        }
        if (!DEATH_MATCHES.isEmpty()) {
            DEATH_MATCHES.entrySet().removeIf(entry -> {
                if (server.getLevel(entry.getValue()) != null) return false;
                var player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) setHidden(player, false, 0, false);
                return true;
            });
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (!active(level)) {
                if (ROUNDS.containsKey(level.dimension())) resetRound(level);
                continue;
            }
            // Covers joining an existing match and death paths that did not emit OnPlayerDeath.
            for (ServerPlayer player : level.players()) {
                if (!isConfirmedDeadId(player.getUUID()) && eliminatedParticipant(level, player)) {
                    recordDeath(level.dimension(), player.getUUID(), true);
                }
            }
            project(level, null, true);
        }
    }

    /** Invoked exclusively by the successful existing penalty-stop command branch. */
    public static void adminExempt(DeathPenaltyComponent penalty) {
        if (penalty == null || !(penalty.getPlayer() instanceof ServerPlayer player)) return;
        // Ignore a stale command against an old entity or a penalty slot removed by a revival.
        if (DeathPenaltyComponent.KEY.peek(player) != penalty
                || player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) != player) return;
        UUID playerId = player.getUUID();
        ServerLevel level = player.serverLevel();
        if (!isConfirmedDead(player) && active(level) && eliminatedParticipant(level, player)) {
            recordDeath(level.dimension(), playerId, false);
        }
        if (markExemptId(playerId)) {
            // The upstream command syncs its own fields. Only a changed Lust flag needs another update.
            setHidden(player, false, 0, false);
            HabiTrainCore.LOGGER.info("[LustRestriction] admin exemption: player={}, match={}, upstreamExpiry={}, camera={}, position={}",
                    playerId, DEATH_MATCHES.get(playerId), penalty.penaltyExpiry,
                    penalty.limitCameraUUID, penalty.limitPos);
        }
    }

    public static Component adminFeedback(ServerPlayer player) {
        if (player == null || !isExemptId(player.getUUID())) {
            return Component.translatable("message.habitrain_core.sin_lust.admin_not_eliminated");
        }
        var penalty = DeathPenaltyComponent.KEY.peek(player);
        long nowTick = player.level().getGameTime();
        return Component.translatable(penalty != null && (penalty.identityRestrictions.hidden(penalty.penaltyExpiry != 0, nowTick)
                || penalty.limitCameraUUID != null || penalty.limitPos != null)
                ? "message.habitrain_core.sin_lust.admin_other_restrictions"
                : "message.habitrain_core.sin_lust.admin_exempt");
    }

    private static boolean setHidden(ServerPlayer player, boolean hidden, int owners, boolean allowNotify) {
        var penalty = DeathPenaltyComponent.KEY.peek(player);
        if (penalty == null) {
            if (!hidden) return false;
            // A reconnect can have no upstream penalty slot at all. Allocate only for a positive write.
            penalty = DeathPenaltyComponent.KEY.getOrCreate(player);
        }
        UUID playerId = player.getUUID();
        var match = DEATH_MATCHES.get(playerId);
        var state = roundState(match);
        long number = state == null ? 0 : state.deathNumber(playerId);
        var flags = penalty.identityRestrictions;
        boolean changed = flags.includes(SYNC_KEY) != hidden;
        if (!changed && (!hidden || flags.deathNumber(SYNC_KEY) == number)) return false;
        flags.set(SYNC_KEY, hidden, number);
        if (!changed) return false;
        HabiTrainCore.LOGGER.info("[LustRestriction] source={}, death={}, player={}, match={}, hidden={}, effectiveLust={}, upstreamExpiry={}, camera={}, position={}",
                SYNC_KEY, number, playerId, match, hidden, owners,
                penalty.penaltyExpiry, penalty.limitCameraUUID, penalty.limitPos);
        if (allowNotify) {
            if (hidden) {
                if (state == null || state.markNotifiedHidden(playerId)) {
                    player.sendSystemMessage(Component.translatable("message.habitrain_core.sin_lust.death_hidden"), true);
                }
            } else {
                long nowTick = player.level().getGameTime();
                if (penalty.penaltyExpiry == 0 && !flags.hidden(false, nowTick)
                        && (state == null || state.hasNotifiedHidden(playerId))) {
                    player.sendSystemMessage(Component.translatable("message.habitrain_core.sin_lust.death_unhidden"), true);
                }
            }
        }
        return true;
    }
}
