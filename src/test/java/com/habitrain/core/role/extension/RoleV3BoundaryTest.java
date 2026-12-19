package com.habitrain.core.role.extension;

import com.habitrain.core.api.CoreApi;
import com.habitrain.core.api.role.v3.RoleExtensionApi;
import com.habitrain.core.api.role.v3.RoleBehaviorBootstrap;
import com.habitrain.core.api.role.v3.RoleClientBehaviorBootstrap;
import com.habitrain.core.api.role.v3.definition.RoleDefinition;
import io.wifi.starrailexpress.api.RoleSkill;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.api.registry.RoleBootstrap;
import io.wifi.starrailexpress.api.registry.RoleClientBootstrap;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RoleV3BoundaryTest {
    @Test void onlyV3IsAdvertisedAndNoRetiredProvidersArePackaged() {
        assertEquals("3.0", CoreApi.roleApiVersion());
        assertTrue(CoreApi.capabilityVersions().keySet().containsAll(Set.of("role.v3", "role.v3.override")));
        for (var key : Set.of("role.v1", "role.v2", "role.v2.override")) {
            assertFalse(CoreApi.supports(key));
            assertFalse(CoreApi.capabilityVersions().containsKey(key));
        }
        assertTrue(RoleBootstrap.class.isAssignableFrom(RoleBehaviorBootstrap.class));
        assertTrue(RoleClientBootstrap.class.isAssignableFrom(RoleClientBehaviorBootstrap.class));
        for (String type : Set.of("RoleExtensionEntrypoint", "RoleExtensionRegistrar", "RoleExtensionApi",
                "client/RoleClientExtensionEntrypoint", "client/RoleClientExtensionRegistrar",
                "client/RoleClientExtensionApi", "definition/RoleDefinition", "RoleKey")) {
            assertNull(getClass().getResource("/com/habitrain/core/api/role/v2/" + type + ".class"), type);
        }
    }

    @Test void noRetiredRegistrationMethodsAreExposedEvenWithoutCallers() {
        assertNoPublicMethods(TMMRoles.class, "register", "registerRole", "registerBuiltin");
        assertNoPublicMethods(SRERole.class, "registerAs");
        assertNoPublicMethods(RoleSkill.class, "registerLegacy");
        assertNoPublicMethods(RoleDefinition.class, "fromRole");
        assertNoPublicMethods(RoleExtensionApi.class, "registrar", "loadProviders", "register");
        assertNoPublicMethods(RoleExtensionRegistry.class, "begin", "modify", "replace", "alias", "registerAdd");
    }

    private static void assertNoPublicMethods(Class<?> type, String... names) {
        var forbidden = Set.of(names);
        for (var method : type.getMethods()) {
            assertFalse(forbidden.contains(method.getName()), method::toString);
        }
    }

    @Test void onlyDiscoveryCanOpenAndCommitBindings() {
        assertThrows(NoSuchMethodException.class, () ->
                ProviderRegistrationTransaction.class.getDeclaredMethod("commit"));
        var transaction = RoleTestBindings.owner("boundary");
        assertThrows(NullPointerException.class, () -> transaction.commit(null));
        transaction.rollback();
        assertThrows(IllegalStateException.class, () -> transaction.setRequiresClient(true));
    }
}
