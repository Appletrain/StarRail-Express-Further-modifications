package com.habitrain.core.role.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import io.wifi.starrailexpress.api.SRERole;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import org.agmas.noellesroles.config.SpawnInfoConfig;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One-time, idempotent migration for legacy {@code starrailexpress-spawninfo.json} entries
 * poisoned by the pre-fix {@link com.habitrain.core.api.role.v2.definition.RoleSpawnProfile.Builder}
 * defaults ({@code enableChance = 100} = 1% in SRE basis points, {@code minEnabledPlayer = 0},
 * {@code maxEnabledPlayer = 0} which blocked every match with {@code players.size() > 0}).
 *
 * <p>Tracks migrated role IDs in {@code config/habitrain_role_spawn_migration.json} so each
 * v2-managed role is migrated at most once and subsequent server-admin edits (even an intentional
 * {@code enableChance = 100}) are never overwritten.
 */
public final class LegacyV2SpawnInfoMigration {

    private static final Logger LOGGER = LoggerFactory.getLogger("habitrain_core|LegacySpawnMigration");
    private static final String STATE_FILE_NAME = "habitrain_role_spawn_migration.json";
    private static final int SCHEMA_VERSION = 1;
    private static final int LEGACY_BUGGY_ENABLE_CHANCE = 100;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private LegacyV2SpawnInfoMigration() {}

    /** Migrates persisted SpawnInfoConfig entries for all registered v2 ADD / REPLACE roles. */
    public static void migrateLoadedRoles() {
        Path stateFile = defaultStateFile();
        if (stateFile == null) {
            return;
        }
        try {
            SpawnInfoConfig config = SpawnInfoConfig.instance();
            if (config == null || config.roleDetails == null || config.roleDetails.maps == null) {
                return;
            }
            List<SRERole> v2Roles = new ArrayList<>();
            v2Roles.addAll(RoleExtensionRegistry.INSTANCE.getManagedRoles().values());
            v2Roles.addAll(RoleExtensionRegistry.INSTANCE.getCompiledReplacements().values());
            if (v2Roles.isEmpty()) {
                return;
            }
            Result result = migrate(v2Roles, config.roleDetails.maps, stateFile);
            if (!result.repairedRoleIds().isEmpty()) {
                SpawnInfoConfig.HANDLER.save();
                LOGGER.info(
                        "Migrated {} legacy v2 RoleSpawnProfile entry(ies) in starrailexpress-spawninfo.json: {}",
                        result.repairedRoleIds().size(),
                        result.repairedRoleIds());
            }
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            LOGGER.warn("Legacy v2 SpawnInfoConfig migration skipped due to error", t);
        }
    }

    /** Pure/testable migration entry point operating on explicit role list, config map, and state file. */
    public static Result migrate(Collection<? extends SRERole> v2Roles,
                                 Map<ResourceLocation, SpawnInfoConfig.SpawnInfo> configEntries,
                                 Path stateFile) {
        Set<String> migrated = loadMigratedRoles(stateFile);
        boolean stateChanged = false;
        List<String> repaired = new ArrayList<>();

        for (SRERole role : v2Roles) {
            if (role == null || role.identifier() == null) {
                continue;
            }
            String roleId = role.identifier().toString();
            if (migrated.contains(roleId)) {
                continue;
            }
            SpawnInfoConfig.SpawnInfo entry = configEntries.get(role.identifier());
            if (entry != null) {
                boolean entryChanged = false;
                if (role.defaultEnableMaxPlayerCount < 0 && entry.maxEnabledPlayer == 0) {
                    entry.maxEnabledPlayer = -1;
                    entryChanged = true;
                }
                if (role.defaultEnableNeedPlayerCount < 0 && entry.minEnabledPlayer == 0) {
                    entry.minEnabledPlayer = -1;
                    entryChanged = true;
                }
                if (role.defaultEnableChance < 0 && entry.enableChance == LEGACY_BUGGY_ENABLE_CHANCE) {
                    entry.enableChance = -1;
                    entryChanged = true;
                }
                if (entryChanged) {
                    if (role.canSetSpawnInfoInConfig() && role.spawnInfo != null) {
                        role.spawnInfo.minEnabledPlayer = entry.minEnabledPlayer;
                        role.spawnInfo.maxEnabledPlayer = entry.maxEnabledPlayer;
                        role.spawnInfo.enableChance = entry.enableChance;
                    }
                    repaired.add(roleId);
                }
            }
            migrated.add(roleId);
            stateChanged = true;
        }

        if (stateChanged) {
            saveMigratedRoles(stateFile, migrated);
        }
        return new Result(List.copyOf(repaired), stateChanged);
    }

    public record Result(List<String> repairedRoleIds, boolean stateFileUpdated) {}

    private static @Nullable Path defaultStateFile() {
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir();
            return configDir == null ? null : configDir.resolve(STATE_FILE_NAME);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Set<String> loadMigratedRoles(Path stateFile) {
        Set<String> result = new LinkedHashSet<>();
        if (stateFile == null || !Files.isRegularFile(stateFile)) {
            return result;
        }
        try {
            String raw = Files.readString(stateFile, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) {
                return result;
            }
            JsonObject obj = parsed.getAsJsonObject();
            JsonElement arr = obj.get("migratedRoles");
            if (arr != null && arr.isJsonArray()) {
                for (JsonElement el : arr.getAsJsonArray()) {
                    if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                        result.add(el.getAsString());
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to read {}: {}", stateFile.getFileName(), e.getMessage());
        }
        return result;
    }

    private static void saveMigratedRoles(Path stateFile, Set<String> migratedRoles) {
        if (stateFile == null) {
            return;
        }
        try {
            Path parent = stateFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            JsonObject root = new JsonObject();
            root.addProperty("schemaVersion", SCHEMA_VERSION);
            JsonArray arr = new JsonArray();
            for (String roleId : migratedRoles) {
                arr.add(roleId);
            }
            root.add("migratedRoles", arr);
            Files.writeString(stateFile, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Failed to write {}: {}", stateFile.getFileName(), e.getMessage());
        }
    }
}
