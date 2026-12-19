package com.habitrain.core.api.role.v3;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RoleGuardContractTest {

    @AfterEach
    void tearDown() {
        SkillTargetGuardApi.clearAllForTests();
    }

    @Test
    void skillTargetGuardBlocksMatchingTargetAndPassesOthers() {
        UUID protectedId = UUID.randomUUID();
        UUID normalId = UUID.randomUUID();

        assertFalse(SkillTargetGuardApi.isServerTargetBlocked(null, protectedId));
        SkillTargetGuardApi.registerServerGuard((caster, target) -> protectedId.equals(target));
        SkillTargetGuardApi.registerClientUuidGuard(protectedId::equals);

        assertTrue(SkillTargetGuardApi.isServerTargetBlocked(null, protectedId));
        assertFalse(SkillTargetGuardApi.isServerTargetBlocked(null, normalId));
        assertTrue(SkillTargetGuardApi.isClientTargetUuidBlocked(protectedId));
        assertFalse(SkillTargetGuardApi.isClientTargetUuidBlocked(normalId));
    }

    @Test
    void c2sRateLimiterDelegatesToCorePreconditions() {
        UUID playerId = UUID.randomUUID();
        assertTrue(C2SValidationGuards.allowRateLimited(playerId, "core_v3_test", 30L));
        assertFalse(C2SValidationGuards.allowRateLimited(playerId, "core_v3_test", 30L));
    }
}
