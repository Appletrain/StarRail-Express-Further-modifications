package com.habitrain.core.role.capability;

import com.habitrain.core.api.role.v2.RoleCatalogApi;
import com.habitrain.core.api.role.v2.RoleKey;
import com.habitrain.core.api.role.v2.capability.RoleCapabilityApi;
import com.habitrain.core.api.role.v2.capability.RoleCapabilityKey;
import com.habitrain.core.api.role.v2.capability.RoleCapabilityStatus;
import com.habitrain.core.game.sre.replay.MatchVoiceRecorder;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.agmas.noellesroles.content.item.RadioItem;
import org.agmas.noellesroles.game.roles.neutral.commander.CommanderHandler;
import org.agmas.noellesroles.role.ModRoles;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;

/** World access belongs exclusively to the server thread; UDP readers see one immutable revision. */
public final class ServerVoicePermissions {
    private static volatile VoicePermissionSnapshot current = VoicePermissionSnapshot.EMPTY;
    private static volatile boolean accepting = true;
    private ServerVoicePermissions() {}
    public static VoicePermissionSnapshot current() { return current; }
    public static void clear() { current = VoicePermissionSnapshot.EMPTY; }
    public static void start() { clear(); accepting = true; }
    public static void stop() { accepting = false; clear(); }
    public static void remove(UUID playerId) {
        var previous = current;
        if (previous == VoicePermissionSnapshot.EMPTY || previous == VoicePermissionSnapshot.PASS_THROUGH) {
            return;
        }
        if (!previous.players().containsKey(playerId) && !previous.privateChannels().contains(playerId)) {
            return;
        }
        var players = new HashMap<>(previous.players());
        players.remove(playerId);
        Set<UUID> privateChannels = previous.privateChannels();
        if (privateChannels.contains(playerId)) {
            var mutable = new HashSet<>(privateChannels);
            mutable.remove(playerId);
            privateChannels = mutable;
        }
        current = new VoicePermissionSnapshot(players, previous.policies(), privateChannels);
    }
    public static void refresh(MinecraftServer server) {
        if (!accepting) return;
        if (!server.isSameThread()) throw new IllegalStateException("Voice snapshot requires server thread");
        try {
            publish(server);
        } catch (RuntimeException failure) {
            clear();
            com.habitrain.core.HabiTrainCore.LOGGER.error("Cannot publish voice permission snapshot", failure);
        }
    }
    private static void publish(MinecraftServer server) {
        var capability = RoleCapabilityApi.instance();
        if (!(capability instanceof RoleCapabilityServiceImpl service)) { clear(); return; }
        var policies = service.enabledVoicePolicies();
        boolean recording = MatchVoiceRecorder.isRecording();
        boolean voiceAvailable = service.status(RoleCapabilityKey.VOICE) == RoleCapabilityStatus.AVAILABLE;
        if (policies.isEmpty() && !recording) {
            current = voiceAvailable ? VoicePermissionSnapshot.PASS_THROUGH : VoicePermissionSnapshot.EMPTY;
            return;
        }
        var serverPlayers = server.getPlayerList().getPlayers();
        if (serverPlayers.isEmpty() && RadioItem.RADIO_GROUP.isEmpty()) {
            current = policies.isEmpty() && voiceAvailable
                    ? VoicePermissionSnapshot.PASS_THROUGH
                    : VoicePermissionSnapshot.EMPTY;
            return;
        }
        var previous = current;
        var prevPlayers = previous.players();
        boolean needPositions = false;
        for (var policy : policies) {
            if (policy != null && policy.maxDistance() > 0) {
                needPositions = true;
                break;
            }
        }
        var players = new HashMap<UUID, VoicePermissionSnapshot.Participant>(Math.max(4, serverPlayers.size() * 2));
        Set<UUID> privateChannels = RadioItem.RADIO_GROUP.isEmpty() ? null : new HashSet<>(RadioItem.RADIO_GROUP);
        java.util.List<UUID> pendingKillerChannel = null;
        var dimStrings = new IdentityHashMap<ServerLevel, String>(4);
        var killerChannelOpen = false;
        int reusedParticipants = 0;
        var catalog = RoleCatalogApi.instance();
        for (var player : serverPlayers) {
            try {
                UUID id = player.getUUID();
                ServerLevel level = player.serverLevel();
                var game = SREGameWorldComponent.KEY.maybeGet(level).orElse(null);
                var role = game != null ? game.getRole(player) : null;
                if (game != null && game.isRole(player, ModRoles.COMMANDER)) {
                    var ability = SREAbilityPlayerComponent.KEY.maybeGet(player).orElse(null);
                    if (ability != null && ability.status == 1) {
                        if (privateChannels == null) privateChannels = new HashSet<>();
                        privateChannels.add(id);
                        if (!killerChannelOpen) {
                            killerChannelOpen = true;
                            if (pendingKillerChannel != null) {
                                privateChannels.addAll(pendingKillerChannel);
                                pendingKillerChannel = null;
                            }
                        }
                    }
                }
                if (role != null && CommanderHandler.canUseKillerChannel(role)) {
                    if (killerChannelOpen) {
                        if (privateChannels == null) privateChannels = new HashSet<>();
                        privateChannels.add(id);
                    } else {
                        if (pendingKillerChannel == null) pendingKillerChannel = new java.util.ArrayList<>(4);
                        pendingKillerChannel.add(id);
                    }
                }
                RoleKey key = role == null ? null : catalog.canonicalize(role.identifier());
                UUID group = service.groupOf(id);
                String dimStr = dimStrings.computeIfAbsent(level, l -> l.dimension().location().toString());
                double px = needPositions ? Math.rint(player.getX() * 8.0) * 0.125 : 0.0;
                double py = needPositions ? Math.rint(player.getY() * 8.0) * 0.125 : 0.0;
                double pz = needPositions ? Math.rint(player.getZ() * 8.0) * 0.125 : 0.0;
                var prev = prevPlayers.get(id);
                if (prev != null
                        && java.util.Objects.equals(prev.role(), key)
                        && java.util.Objects.equals(prev.group(), group)
                        && prev.dimension().equals(dimStr)
                        && Double.compare(prev.x(), px) == 0
                        && Double.compare(prev.y(), py) == 0
                        && Double.compare(prev.z(), pz) == 0) {
                    players.put(id, prev);
                    reusedParticipants++;
                } else {
                    players.put(id, new VoicePermissionSnapshot.Participant(key, group, dimStr, px, py, pz));
                }
            } catch (RuntimeException failure) {
                com.habitrain.core.HabiTrainCore.LOGGER.warn("Cannot refresh voice permissions for {}", player.getUUID(), failure);
            }
        }
        Set<UUID> effectivePrivate = privateChannels == null ? Set.of() : privateChannels;
        if (!previous.isPassThrough()
                && previous != VoicePermissionSnapshot.EMPTY
                && reusedParticipants == players.size()
                && prevPlayers.size() == players.size()
                && previous.policies().equals(policies)
                && previous.privateChannels().equals(effectivePrivate)) {
            return;
        }
        current = new VoicePermissionSnapshot(players, policies, effectivePrivate);
    }
}
