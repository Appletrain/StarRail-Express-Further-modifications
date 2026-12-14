package com.habitrain.core.role.config;

import com.habitrain.core.api.role.v2.definition.RoleCompatibilityProfile;
import com.habitrain.core.api.role.v2.definition.RoleDefinition;
import com.habitrain.core.api.role.v2.definition.RoleFactionProfile;
import com.habitrain.core.api.role.v2.definition.RolePresentation;
import com.habitrain.core.api.role.v2.definition.RoleSpawnProfile;
import com.habitrain.core.role.extension.ManagedSRERole;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.agmas.noellesroles.config.SpawnInfoConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyV2SpawnInfoMigrationTest {

    private static final ResourceLocation DRONE_ID = ResourceLocation.parse("habitrain_core:drone_operator");
    private static final ResourceLocation SCAPEGOAT_ID = ResourceLocation.parse("habitrain_core:crime_scapegoat");
    private static final ResourceLocation TRAPPER_ID = ResourceLocation.parse("qihai:older_trapper");

    @Test
    void defaultSpawnProfileMatchesUpstreamUnboundedSentinels() {
        RoleSpawnProfile profile = RoleSpawnProfile.builder().build();
        assertEquals(1, profile.defaultMaxCount());
        assertEquals(-1, profile.defaultEnableChance());
        assertEquals(-1, profile.defaultEnableNeedPlayerCount());
        assertEquals(-1, profile.defaultEnableMaxPlayerCount());

        ManagedSRERole role = ManagedSRERole.from(RoleDefinition.builder(DRONE_ID)
                .presentation(RolePresentation.builder().color(0xFF00AAFF).build())
                .faction(RoleFactionProfile.builder().neutral().neutralForKiller().build())
                .spawn(RoleSpawnProfile.builder().defaultMax(1).build())
                .compatibility(RoleCompatibilityProfile.builder().canSeeCoin().build())
                .maxSprintTime(Integer.MAX_VALUE)
                .build());

        assertEquals(1, role.defaultMaxCount);
        assertEquals(-1, role.defaultEnableChance);
        assertEquals(-1, role.defaultEnableNeedPlayerCount);
        assertEquals(-1, role.defaultEnableMaxPlayerCount);
        assertEquals(1, role.spawnInfo.maxSpawn);
        assertEquals(-1, role.spawnInfo.enableChance);
        assertEquals(-1, role.spawnInfo.minEnabledPlayer);
        assertEquals(-1, role.spawnInfo.maxEnabledPlayer);

        // Must never return 0 for real match player counts (previously maxEnabledPlayer=0 forced 0).
        List<ServerPlayer> twelvePlayers = Collections.nCopies(12, null);
        for (int trial = 0; trial < 200; trial++) {
            assertEquals(1, role.getRoundMaxCount(null, null, twelvePlayers, "train"));
        }
    }

    @Test
    void migratesLegacyPoisonedEntriesOnceAndPreservesExplicitValues(@TempDir Path tempDir) {
        Path stateFile = tempDir.resolve("habitrain_role_spawn_migration.json");

        ManagedSRERole drone = buildRole(DRONE_ID, RoleSpawnProfile.builder().defaultMax(1).build());
        ManagedSRERole scapegoat = buildRole(SCAPEGOAT_ID,
                RoleSpawnProfile.builder().defaultMax(1).needPlayerCount(10).build());
        ManagedSRERole olderTrapper = buildRole(TRAPPER_ID,
                RoleSpawnProfile.builder().defaultMax(1).enableChance(10000).build());

        Map<ResourceLocation, SpawnInfoConfig.SpawnInfo> configMap = new LinkedHashMap<>();
        // Fully poisoned by pre-fix builder: min=0, max=0, chance=100
        configMap.put(DRONE_ID, new SpawnInfoConfig.SpawnInfo(0, 0, 100, 1, new ArrayList<>()));
        // Explicit min=10, poisoned max=0 and chance=100
        configMap.put(SCAPEGOAT_ID, new SpawnInfoConfig.SpawnInfo(10, 0, 100, 1, new ArrayList<>()));
        // Explicit chance=10000, poisoned min=0 and max=0
        configMap.put(TRAPPER_ID, new SpawnInfoConfig.SpawnInfo(0, 0, 10000, 1, new ArrayList<>()));

        LegacyV2SpawnInfoMigration.Result first = LegacyV2SpawnInfoMigration.migrate(
                List.of(drone, scapegoat, olderTrapper), configMap, stateFile);

        assertTrue(first.stateFileUpdated());
        assertEquals(List.of(DRONE_ID.toString(), SCAPEGOAT_ID.toString(), TRAPPER_ID.toString()),
                first.repairedRoleIds());

        // drone_operator: all three repaired to -1
        assertEquals(-1, configMap.get(DRONE_ID).minEnabledPlayer);
        assertEquals(-1, configMap.get(DRONE_ID).maxEnabledPlayer);
        assertEquals(-1, configMap.get(DRONE_ID).enableChance);
        assertEquals(1, configMap.get(DRONE_ID).maxSpawn);

        // crime_scapegoat: explicit min=10 preserved; max and chance repaired
        assertEquals(10, configMap.get(SCAPEGOAT_ID).minEnabledPlayer);
        assertEquals(-1, configMap.get(SCAPEGOAT_ID).maxEnabledPlayer);
        assertEquals(-1, configMap.get(SCAPEGOAT_ID).enableChance);

        // qihai:older_trapper: explicit chance=10000 preserved; min and max repaired
        assertEquals(-1, configMap.get(TRAPPER_ID).minEnabledPlayer);
        assertEquals(-1, configMap.get(TRAPPER_ID).maxEnabledPlayer);
        assertEquals(10000, configMap.get(TRAPPER_ID).enableChance);

        // Subsequent admin edit (e.g., intentionally setting enableChance=100) must NOT be reverted.
        configMap.get(DRONE_ID).enableChance = 100;
        LegacyV2SpawnInfoMigration.Result second = LegacyV2SpawnInfoMigration.migrate(
                List.of(drone, scapegoat, olderTrapper), configMap, stateFile);
        assertFalse(second.stateFileUpdated());
        assertTrue(second.repairedRoleIds().isEmpty());
        assertEquals(100, configMap.get(DRONE_ID).enableChance);
    }

    @Test
    void migratesPartiallyHandPatchedEntryWithChance100(@TempDir Path tempDir) {
        Path stateFile = tempDir.resolve("habitrain_role_spawn_migration.json");
        ManagedSRERole drone = buildRole(DRONE_ID, RoleSpawnProfile.builder().defaultMax(1).build());

        Map<ResourceLocation, SpawnInfoConfig.SpawnInfo> configMap = new LinkedHashMap<>();
        // Admin already fixed maxEnabledPlayer=-1 manually, but legacy enableChance=100 remained
        configMap.put(DRONE_ID, new SpawnInfoConfig.SpawnInfo(-1, -1, 100, 1, new ArrayList<>()));

        LegacyV2SpawnInfoMigration.Result result = LegacyV2SpawnInfoMigration.migrate(
                List.of(drone), configMap, stateFile);

        assertEquals(List.of(DRONE_ID.toString()), result.repairedRoleIds());
        assertEquals(-1, configMap.get(DRONE_ID).enableChance);
    }

    @Test
    void doesNotClobberDeliberateAdminOverrides(@TempDir Path tempDir) {
        Path stateFile = tempDir.resolve("habitrain_role_spawn_migration.json");
        ManagedSRERole drone = buildRole(DRONE_ID, RoleSpawnProfile.builder().defaultMax(1).build());

        Map<ResourceLocation, SpawnInfoConfig.SpawnInfo> configMap = new LinkedHashMap<>();
        configMap.put(DRONE_ID, new SpawnInfoConfig.SpawnInfo(8, 20, 5000, 0, new ArrayList<>()));

        LegacyV2SpawnInfoMigration.Result result = LegacyV2SpawnInfoMigration.migrate(
                List.of(drone), configMap, stateFile);

        assertTrue(result.repairedRoleIds().isEmpty());
        assertEquals(8, configMap.get(DRONE_ID).minEnabledPlayer);
        assertEquals(20, configMap.get(DRONE_ID).maxEnabledPlayer);
        assertEquals(5000, configMap.get(DRONE_ID).enableChance);
        assertEquals(0, configMap.get(DRONE_ID).maxSpawn);
    }

    private static ManagedSRERole buildRole(ResourceLocation id, RoleSpawnProfile spawn) {
        return ManagedSRERole.from(RoleDefinition.builder(id)
                .presentation(RolePresentation.builder().color(0xFF112233).build())
                .faction(RoleFactionProfile.builder().innocent().build())
                .spawn(spawn)
                .compatibility(RoleCompatibilityProfile.builder().canSeeCoin().build())
                .maxSprintTime(20)
                .build());
    }
}
