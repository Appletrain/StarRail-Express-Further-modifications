package com.habitrain.core.api.role.v3;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleAssignmentProtectionApiTest {

    @AfterEach
    void cleanup() {
        RoleAssignmentProtectionApi.clearRound();
    }

    @Test
    void protectionRegistryTracksMarksSnapshotsAndClearsCleanly() {
        RoleAssignmentProtectionApi.clearRound();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        RoleAssignmentProtectionApi.markProtected(null);
        RoleAssignmentProtectionApi.markProtected(a);
        RoleAssignmentProtectionApi.markAllProtected(java.util.Arrays.asList(b, null, a));

        assertTrue(RoleAssignmentProtectionApi.isProtected(a));
        assertTrue(RoleAssignmentProtectionApi.isProtected(b));
        assertFalse(RoleAssignmentProtectionApi.isProtected(c));
        assertFalse(RoleAssignmentProtectionApi.isProtected(null));
        assertEquals(2, RoleAssignmentProtectionApi.snapshot().size());

        RoleAssignmentProtectionApi.clearRound();
        assertTrue(RoleAssignmentProtectionApi.snapshot().isEmpty());
        assertFalse(RoleAssignmentProtectionApi.isProtected(a));
    }

    @Test
    void roleExtensionEntrypointHasDefaultOnCommittedHook() {
        com.habitrain.core.api.role.v3.RoleBehaviorBootstrap entrypoint = registrar -> {};
        assertFalse(entrypoint.requiresClient());
        entrypoint.onCommitted();
    }
}
