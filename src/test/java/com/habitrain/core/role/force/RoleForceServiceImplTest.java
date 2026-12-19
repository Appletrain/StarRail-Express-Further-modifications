package com.habitrain.core.role.force;

import com.habitrain.core.internal.FakePlayerGuards;
import com.habitrain.core.role.catalog.RoleCatalogImpl;
import io.wifi.starrailexpress.api.NormalRole;
import io.wifi.starrailexpress.api.SRERole;
import net.minecraft.resources.ResourceLocation;
import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleForceServiceImplTest {

    @Test
    void consumedUpstreamQueueRemovesStaleApiMarker() {
        UUID player = UUID.randomUUID();
        Set<UUID> queued = new HashSet<>();
        queued.add(player);

        assertFalse(RoleForceServiceImpl.reconcileQueueState(queued, player, false));
        assertFalse(queued.contains(player));
    }

    @Test
    void activeUpstreamQueueStillRejectsAnotherCard() {
        UUID player = UUID.randomUUID();
        Set<UUID> queued = new HashSet<>();
        queued.add(player);

        assertTrue(RoleForceServiceImpl.reconcileQueueState(queued, player, true));
        assertTrue(queued.contains(player));
    }

    @Test
    void selfSelectDisabledFlagBlocksQueueEligibility() {
        SRERole blocked = new NormalRole(ResourceLocation.fromNamespaceAndPath("test", "blocked"),
                0, true, false, SRERole.MoodType.REAL, 20, false);
        blocked.addFlag(RoleCompatibilityProfile.SELF_SELECT_DISABLED_FLAG);

        SRERole allowed = new NormalRole(ResourceLocation.fromNamespaceAndPath("test", "allowed"),
                0, true, false, SRERole.MoodType.REAL, 20, false);

        RoleCatalogImpl catalog = new RoleCatalogImpl(Map.of(
                blocked.identifier(), blocked,
                allowed.identifier(), allowed
        ));

        assertFalse(RoleForceServiceImpl.isSelfSelectable(RoleKey.of("test", "blocked"), blocked, catalog));
        assertTrue(RoleForceServiceImpl.isSelfSelectable(RoleKey.of("test", "allowed"), allowed, catalog));
        assertFalse(RoleForceServiceImpl.isSelfSelectable(RoleKey.of("test", "blocked"), blocked, null));
        assertFalse(FakePlayerGuards.isFakePlayer(null));
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(null, true));
    }

    @Test
    void skillTargetGuardAllowsCarpetBotsAndTrainingDummiesOutsideRealMatches() {
        // Real player: never blocked by fake-player guard
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of(), "net.minecraft.server.level.ServerPlayer", "ServerGamePacketListenerImpl", true));
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of(), "net.minecraft.server.level.ServerPlayer", "ServerGamePacketListenerImpl", false));

        // Carpet fake players: valid test targets both in matches and practice
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of(), "carpet.patches.EntityPlayerMPFake", "NetHandlerPlayServerFake", true));
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of(), "carpet.patches.EntityPlayerMPFake", "NetHandlerPlayServerFake", false));

        // QiHai training dummies: targetable in training ground, blocked during real matches
        assertFalse(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of("qihai_training_dummy"),
                "io.qihai.content.entity.TrainingDummyFakePlayer",
                "io.qihai.content.entity.DummyPlayPacketListener", false));
        assertTrue(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of("qihai_training_dummy"),
                "io.qihai.content.entity.TrainingDummyFakePlayer",
                "io.qihai.content.entity.DummyPlayPacketListener", true));

        // Generic Fabric FakePlayer and habitrain:fake_player remain blocked
        assertTrue(FakePlayerGuards.shouldBlockAsSkillTarget(
                true, Set.of(), "net.fabricmc.fabric.api.entity.FakePlayer", null, false));
        assertTrue(FakePlayerGuards.shouldBlockAsSkillTarget(
                false, Set.of(FakePlayerGuards.FAKE_PLAYER_TAG), "net.minecraft.server.level.ServerPlayer", null, false));
    }
}
