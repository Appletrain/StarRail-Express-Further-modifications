package com.habitrain.core.game.sre.replay;

import com.habitrain.core.api.match.replay.LastMatchReplay;
import com.habitrain.core.api.match.replay.LastMatchReplay.Kind;
import com.habitrain.core.api.match.replay.ReplayEntityTrack.EntityKind;
import com.habitrain.core.api.match.replay.ReplaySkillEvent;
import io.wifi.starrailexpress.content.entity.StickyGrenadeEntity;
import io.wifi.starrailexpress.content.entity.TimedGrenadeEntity;
import io.wifi.starrailexpress.contract.combat.ProjectileImpactEvents;
import io.wifi.starrailexpress.contract.combat.WeaponCombatEvents;
import io.wifi.starrailexpress.contract.record.MatchRecordStorageSpi;
import io.wifi.starrailexpress.contract.record.ReplayTelemetryEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.agmas.noellesroles.content.entity.IncendiaryGrenadeEntity;
import org.agmas.noellesroles.content.entity.SlimeGrenadeEntity;

import java.util.UUID;

/** Convert confirmed engine events to the existing replay wire format. */
public final class ReplayTelemetry implements ReplayTelemetryEvents.Listener {
    private ReplayTelemetry() {}

    public static void register() {
        ReplayTelemetryEvents.EVENT.register(new ReplayTelemetry());
        MatchRecordStorageSpi.BEFORE_STORE.register((level, fallback) -> {
            var id = MatchReplayRecorder.recordId(level);
            if (id != null) return id.toString();
            MatchReplayRecorder.noteUnrecordedMatch(level, fallback);
            return fallback;
        });
        ProjectileImpactEvents.GRENADE_EXPLODE.register(ReplayTelemetry::explosion);
        ProjectileImpactEvents.C4_DETONATED.register((level, center, source) ->
                MatchReplayRecorder.spatial(level, Kind.BOMB_DETONATE, source == null ? null : source.getUUID(),
                        null, source == null ? null : source.position(), center, "c4", 0));
        // Authoritative OnRevolverUsed takes precedence over this fallback in the same tick.
        WeaponCombatEvents.AFTER_GUN_FIRED.register(WeaponCombatEvents.PHASE_TELEMETRY, (ctx, result, killed) ->
                MatchReplayRecorder.shot(ctx.shooter(), result.resolvedTarget(),
                        ctx.weaponTypeId().getPath().equals("sniper_rifle") ? 200 : 30, false));
    }

    private static void explosion(Projectile grenade, Vec3 at) {
        if (!(grenade.level() instanceof ServerLevel level)) return;
        var owner = grenade.getOwner();
        UUID actor = owner == null ? null : owner.getUUID();
        String type = grenade instanceof StickyGrenadeEntity ? "sticky_grenade"
                : grenade instanceof TimedGrenadeEntity ? "timed_grenade"
                : BuiltInRegistries.ENTITY_TYPE.getKey(grenade.getType()).toString();
        MatchReplayRecorder.spatial(level, Kind.GRENADE_EXPLOSION, actor, null,
                owner == null ? null : owner.position(), at, type, 0);
        if (grenade instanceof IncendiaryGrenadeEntity)
            MatchReplayRecorder.recordZone(level, EntityKind.ZONE_FIRE, type, actor, at, 4.0f, 160);
        else if (grenade instanceof SlimeGrenadeEntity)
            MatchReplayRecorder.recordZone(level, EntityKind.ZONE_SLIME, type, actor, at, 4.5f, 200);
    }

    @Override public void gunDrop(ServerPlayer player) { MatchReplayRecorder.gunDrop(player); }

    @Override public void poison(ServerPlayer player, UUID actor) {
        var level = player.serverLevel();
        var source = actor == null ? null : level.getPlayerByUUID(actor);
        MatchReplayRecorder.spatial(level, Kind.POISON, actor, player.getUUID(),
                source == null ? null : source.position(), player.position(), "applied", 0);
    }

    @Override public void skill(ServerPlayer player, UUID target, ResourceLocation id) {
        var level = player.serverLevel();
        var victim = target == null ? null : level.getPlayerByUUID(target);
        Vec3 to = victim == null ? null : victim.position();
        MatchReplayRecorder.spatial(level, Kind.SKILL_RELEASE, player.getUUID(), target, player.position(), to,
                id.toString(), LastMatchReplay.SUCCESS);
        MatchReplayRecorder.recordSkillEvent(level, player, target, id.toString(),
                "", ReplaySkillEvent.CAT_ROLE_SKILL, player.position(), to, 40);
    }

    @Override public void smoke(ServerLevel level, Vec3 at, double radius, int ticks) {
        MatchReplayRecorder.recordZone(level, EntityKind.ZONE_SMOKE, "noellesroles:smoke_zone",
                null, at, (float) radius, ticks);
    }

    @Override public void planted(ServerLevel level, UUID planter, UUID carrier, Vec3 at) {
        var actor = planter == null ? null : level.getPlayerByUUID(planter);
        MatchReplayRecorder.spatial(level, Kind.BOMB_PLANT, planter, carrier,
                actor == null ? null : actor.position(), at, carrier == null ? "c4_thrown" : "c4", 0);
    }

    @Override public void defused(ServerPlayer player, Vec3 at) {
        MatchReplayRecorder.spatial(player.serverLevel(), Kind.BOMB_DEFUSE, player.getUUID(),
                null, player.position(), at, "c4", 0);
    }
}
