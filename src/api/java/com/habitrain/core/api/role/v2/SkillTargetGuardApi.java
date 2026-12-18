package com.habitrain.core.api.role.v2;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Unified server &amp; client skill-target immunity guard SPI (v2.1).
 * Allows roles such as {@code qihai:last_hope} to block targeted skills and packets
 * through a single registration instead of maintaining per-role/per-packet Mixins.
 */
public final class SkillTargetGuardApi {

    @FunctionalInterface
    public interface ServerTargetGuard {
        boolean shouldBlock(@Nullable Player caster, @Nullable UUID targetUuid);
    }

    private static final List<ServerTargetGuard> SERVER_GUARDS = new CopyOnWriteArrayList<>();
    private static final List<Predicate<UUID>> CLIENT_UUID_GUARDS = new CopyOnWriteArrayList<>();
    private static final List<Predicate<Entity>> CLIENT_ENTITY_GUARDS = new CopyOnWriteArrayList<>();

    private SkillTargetGuardApi() {}

    public static void registerServerGuard(ServerTargetGuard guard) {
        if (guard != null) {
            SERVER_GUARDS.add(guard);
        }
    }

    public static void registerClientUuidGuard(Predicate<UUID> guard) {
        if (guard != null) {
            CLIENT_UUID_GUARDS.add(guard);
        }
    }

    public static void registerClientEntityGuard(Predicate<Entity> guard) {
        if (guard != null) {
            CLIENT_ENTITY_GUARDS.add(guard);
        }
    }

    public static boolean isServerTargetBlocked(@Nullable Player caster, @Nullable UUID targetUuid) {
        if (targetUuid == null || SERVER_GUARDS.isEmpty()) return false;
        for (int i = 0, n = SERVER_GUARDS.size(); i < n; i++) {
            if (SERVER_GUARDS.get(i).shouldBlock(caster, targetUuid)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isClientTargetUuidBlocked(@Nullable UUID targetUuid) {
        if (targetUuid == null || CLIENT_UUID_GUARDS.isEmpty()) return false;
        for (int i = 0, n = CLIENT_UUID_GUARDS.size(); i < n; i++) {
            if (CLIENT_UUID_GUARDS.get(i).test(targetUuid)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isClientTargetEntityBlocked(@Nullable Entity entity) {
        if (entity == null) return false;
        for (int i = 0, n = CLIENT_ENTITY_GUARDS.size(); i < n; i++) {
            if (CLIENT_ENTITY_GUARDS.get(i).test(entity)) {
                return true;
            }
        }
        return isClientTargetUuidBlocked(entity.getUUID());
    }

    public static void clearAllForTests() {
        SERVER_GUARDS.clear();
        CLIENT_UUID_GUARDS.clear();
        CLIENT_ENTITY_GUARDS.clear();
    }
}
