package com.habitrain.core.role.config;

import com.habitrain.core.role.extension.RoleTestBindings;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.action.RoleActionApi;
import com.habitrain.core.api.role.v3.action.RoleActionDirection;
import com.habitrain.core.api.role.v3.action.RoleActionSpec;
import com.habitrain.core.api.role.v3.behavior.RoleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.capability.RoleCapabilityApi;
import com.habitrain.core.api.role.v3.capability.RoleVoicePolicy;
import com.habitrain.core.api.role.v3.definition.RolePatch;
import com.habitrain.core.api.role.v3.skill.RoleSkillPatch;
import com.habitrain.core.api.role.v3.skill.RoleSkillSpec;
import com.habitrain.core.api.role.v3.state.ResetCause;
import com.habitrain.core.api.role.v3.state.RoleStateApi;
import com.habitrain.core.api.role.v3.state.RoleStateSpec;
import com.habitrain.core.role.action.RoleActionServiceImpl;
import com.habitrain.core.role.behavior.RoleHookRegistry;
import com.habitrain.core.role.capability.RoleCapabilityServiceImpl;
import com.habitrain.core.role.extension.RoleExtensionRegistry;
import com.habitrain.core.role.extension.RoleRuntimeOverlayApplier;
import com.habitrain.core.role.state.RoleStateServiceImpl;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import io.wifi.starrailexpress.api.RoleSkill;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Audit P1-4: the full definition hash must cover declaration CONTENT (not just
 * entry ids), stay order-independent, and the manifest provider list must
 * include providers that only register hooks/state/action/voice/chat.
 */
class RoleManifestDefinitionCollectorTest {

    private static final RoleKey ROLE = RoleKey.of("habitrain_core", "test_role");

    @Test
    void serverProviderAndEntryTogglesDoNotChangeTheStaticDeclarationHash() throws Exception {
        var definition = com.habitrain.core.api.role.v3.definition.RoleDefinition.builder(ROLE)
                .presentation(com.habitrain.core.api.role.v3.definition.RolePresentation.builder().build())
                .faction(com.habitrain.core.api.role.v3.definition.RoleFactionProfile.builder().innocent().build())
                .spawn(com.habitrain.core.api.role.v3.definition.RoleSpawnProfile.builder().build())
                .compatibility(com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile.builder().build())
                .maxSprintTime(20).build();
        var managed = new LinkedHashMap<net.minecraft.resources.ResourceLocation, io.wifi.starrailexpress.api.SRERole>();
        managed.put(ROLE.location(), com.habitrain.core.role.extension.ManagedSRERole.from(definition));
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "managedRoles", managed);
        assertEquals(com.habitrain.core.role.extension.EntryStatus.ACTIVE,
                RoleExtensionRegistry.INSTANCE.managedEntries().getFirst().status());
        String enabled = RoleManifestHashes.definitionHash();

        RoleExtensionConfigService.INSTANCE.setProviderEnabled("habitrain_core", false);
        assertEquals(com.habitrain.core.role.extension.EntryStatus.DISABLED,
                RoleExtensionRegistry.INSTANCE.managedEntries().getFirst().status());
        assertEquals(enabled, RoleManifestHashes.definitionHash());

        RoleExtensionConfigService.INSTANCE.setProviderEnabled("habitrain_core", true);
        RoleExtensionConfigService.INSTANCE.setEntryEnabled(ROLE.toString(), false);
        assertEquals(com.habitrain.core.role.extension.EntryStatus.DISABLED,
                RoleExtensionRegistry.INSTANCE.managedEntries().getFirst().status());
        assertEquals(enabled, RoleManifestHashes.definitionHash());
    }

    @BeforeEach
    void reset() throws Exception {
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "managedRoles", new LinkedHashMap<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "compiledReplacements", new LinkedHashMap<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "patches", new ArrayList<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "replacements", new ArrayList<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "aliases", new ArrayList<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "replacementByTarget", new LinkedHashMap<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "registeredEntryIds", new LinkedHashSet<>());
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "frozen", false);
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "tmmAccessible", false);
        setField(RoleHookRegistry.class, RoleHookRegistry.INSTANCE, "hooks", new LinkedHashMap<>());
        setField(RoleHookRegistry.class, RoleHookRegistry.INSTANCE, "frozen", false);
        ((RoleActionServiceImpl) RoleActionApi.instance()).clear(true);
        ((RoleStateServiceImpl) RoleStateApi.instance()).clear(true);
        ((RoleCapabilityServiceImpl) RoleCapabilityApi.instance()).clear();
        RoleExtensionConfigService.INSTANCE.resetForTests();
        RoleSnapshotManager.INSTANCE.clear();
        RoleRuntimeOverlayApplier.clear();
    }

    @Test
    void hashDistinguishesInheritedPickupFromExplicitDenial() throws Exception {
        var inherited = com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile.builder().build();
        var denied = com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile.builder()
                .canPickUpRevolver(false).build();
        var definition = com.habitrain.core.api.role.v3.definition.RoleDefinition.builder(ROLE)
                .presentation(com.habitrain.core.api.role.v3.definition.RolePresentation.builder().build())
                .faction(com.habitrain.core.api.role.v3.definition.RoleFactionProfile.builder().innocent().build())
                .spawn(com.habitrain.core.api.role.v3.definition.RoleSpawnProfile.builder().build())
                .maxSprintTime(20);
        var managed = new LinkedHashMap<net.minecraft.resources.ResourceLocation, io.wifi.starrailexpress.api.SRERole>();
        managed.put(ROLE.location(), com.habitrain.core.role.extension.ManagedSRERole.from(
                definition.compatibility(inherited).build()));
        setField(RoleExtensionRegistry.class, RoleExtensionRegistry.INSTANCE, "managedRoles", managed);
        String inheritedHash = RoleManifestHashes.definitionHash();

        managed.put(ROLE.location(), com.habitrain.core.role.extension.ManagedSRERole.from(
                definition.compatibility(denied).build()));
        assertNotEquals(inheritedHash, RoleManifestHashes.definitionHash(),
                "inheriting innocent pickup and explicitly forbidding it are different declarations");
    }

    @Test
    void hashChangesWhenModifyContentChanges() {
        RoleTestBindings.modify("habitrain_core",
                RolePatch.builder(ROLE).entryKey("a").defaultMax(RolePatch.IntPatch.set(2)).build());
        String two = RoleManifestHashes.definitionHash();
        RoleTestBindings.modify("habitrain_core",
                RolePatch.builder(ROLE).entryKey("b").defaultMax(RolePatch.IntPatch.set(3)).build());
        String three = RoleManifestHashes.definitionHash();
        assertNotEquals(two, three,
                "the same entry id but a different patch value must change the hash");

        // Deterministic: recomputing with the same state yields the same hash.
        assertEquals(three, RoleManifestHashes.definitionHash());
    }

    @Test
    void hashIsOrderIndependentAcrossDeclarations() throws Exception {
        RoleTestBindings.modify("habitrain_core",
                RolePatch.builder(ROLE).entryKey("x").defaultMax(RolePatch.IntPatch.set(2)).build());
        RoleTestBindings.modify("othermod",
                RolePatch.builder(ROLE).entryKey("y").innocent(RolePatch.BooleanPatch.set(true)).build());
        String forward = RoleManifestHashes.definitionHash();

        // Same declarations, reversed registration order -> sorted rows must match.
        reset();
        RoleTestBindings.modify("othermod",
                RolePatch.builder(ROLE).entryKey("y").innocent(RolePatch.BooleanPatch.set(true)).build());
        RoleTestBindings.modify("habitrain_core",
                RolePatch.builder(ROLE).entryKey("x").defaultMax(RolePatch.IntPatch.set(2)).build());
        String reversed = RoleManifestHashes.definitionHash();
        assertEquals(forward, reversed, "sorted canonical rows must be order-independent");
    }

    @Test
    void distinctInstancesAgreeWhileChangingAnnouncementModeIsDetected() throws Exception {
        String first = skillDeclaration(true);
        reset();
        assertEquals(first, skillDeclaration(true));
        reset();
        assertNotEquals(first, skillDeclaration(false));
    }

    private String skillDeclaration(boolean announce) {
        var skill = RoleSkill.skill(ROLE.location(), "test.skill", context -> true).announceToSelf(announce).build();
        RoleTestBindings.modify("habitrain_core", RolePatch.builder(ROLE).entryKey("skill")
                .skills(RoleSkillPatch.append(RoleSkillSpec.of(skill))).build());
        return RoleManifestHashes.definitionHash();
    }

    @Test
    void stateTypesUseTheReleaseSpellingAndRetainClassAndArrayIdentity() {
        UnaryOperator<String> mapping = name -> name.equals(CompoundTag.class.getName())
                ? "net.minecraft.class_2487" : name;
        assertEquals("net.minecraft.class_2487",
                RoleManifestDefinitionCollector.stateTypeName(CompoundTag.class, mapping));
        assertEquals("[[Lnet.minecraft.class_2487;",
                RoleManifestDefinitionCollector.stateTypeName(CompoundTag[][].class, mapping));
        assertNotEquals(RoleManifestDefinitionCollector.stateTypeName(CompoundTag.class, mapping),
                RoleManifestDefinitionCollector.stateTypeName(ListTag.class, mapping));
        for (Class<?> type : List.of(int.class, byte[][].class, String[].class, RoleKey.class)) {
            assertEquals(type.getName(), RoleManifestDefinitionCollector.stateTypeName(type, name -> {
                throw new AssertionError("Unexpected mapping of " + name);
            }));
        }
    }

    @Test
    void stateResetCausesHaveStableNamesAndOrder() {
        var state = RoleStateSpec.of("state_provider", "souls", Integer.class).role(ROLE)
                .resetOn(ResetCause.ROUND_END, ResetCause.ROLE_LOST, ResetCause.ROLE_ASSIGNED)
                .defaultValue(() -> 0).build();
        ((RoleStateServiceImpl) RoleStateApi.instance()).registerManaged(
                RoleTestBindings.owner("state_provider"), "state_provider:souls", state);
        assertTrue(RoleManifestDefinitionCollector.canonicalRows().stream()
                .anyMatch(row -> row.contains(":[ROLE_ASSIGNED, ROLE_LOST, ROUND_END]:")));
    }

    @Test
    void hashCoversHooksActionsStateAndPolicies() {
        String baseline = RoleManifestHashes.definitionHash();

        RoleTestBindings.hook(ROLE, RoleScope.HOLDER, "hook_provider", "hook_entry",
                com.habitrain.core.api.role.v3.definition.PatchPriority.NORMAL,
                RoleHooks.builder().interaction(new com.habitrain.core.api.role.v3.behavior.RoleInteractionHooks() {})
                        .build());
        assertNotEquals(baseline, RoleManifestHashes.definitionHash(),
                "a behavior hook declaration must be part of the definition hash");

        ((RoleActionServiceImpl) RoleActionApi.instance()).registerManaged(RoleTestBindings.owner("act_provider"), "act_provider:kick", RoleActionSpec.of("act_provider", "kick").role(ROLE)
                .direction(RoleActionDirection.S2C).build());
        assertNotEquals(baseline, RoleManifestHashes.definitionHash(),
                "an action schema must be part of the definition hash");

        ((RoleStateServiceImpl) RoleStateApi.instance()).registerManaged(RoleTestBindings.owner("state_provider"), "state_provider:souls", RoleStateSpec.of("state_provider", "souls", Integer.class).role(ROLE)
                .defaultValue(() -> 0).build());
        assertNotEquals(baseline, RoleManifestHashes.definitionHash(),
                "a state schema must be part of the definition hash");

        ((RoleCapabilityServiceImpl) RoleCapabilityApi.instance()).registerVoice(RoleTestBindings.owner("voice_provider"), "voice_provider:silence", RoleVoicePolicy.of("voice_provider", "silence").role(ROLE).muteSend().build());
        assertNotEquals(baseline, RoleManifestHashes.definitionHash(),
                "a voice policy must be part of the definition hash");
    }

    @Test
    void hooksOnlyProviderAppearsInManifestProviderList() {
        // Audit P1-4: a provider registering ONLY hooks (no ADD/MODIFY/REPLACE/ALIAS)
        // must still surface in the manifest provider list.
        var tx = RoleTestBindings.begin("hooks_only");
        tx.hooks(ROLE, RoleScope.HOLDER, RoleHooks.builder()
                .interaction(new com.habitrain.core.api.role.v3.behavior.RoleInteractionHooks() {}).build());
        RoleTestBindings.commit(tx);

        assertTrue(RoleExtensionRegistry.INSTANCE.providerIds().contains("hooks_only"),
                "hooks-only providers must be published by their transaction");
        assertTrue(RoleManifestService.build().providers().stream()
                        .anyMatch(p -> p.providerId().equals("hooks_only")),
                "hooks-only providers must appear in the manifest");
    }

    @Test
    void requiredClientProviderIsPublishedAndManifested() {
        var tx = RoleTestBindings.begin("client_facing");
        tx.setRequiresClient(true);
        tx.modify(RolePatch.builder(ROLE).entryKey("a").defaultMax(RolePatch.IntPatch.set(2)).build());
        RoleTestBindings.commit(tx);

        assertTrue(RoleExtensionRegistry.INSTANCE.requiredClientProviderIds().contains("client_facing"));
        var row = RoleManifestService.build().providers().stream()
                .filter(p -> p.providerId().equals("client_facing")).findFirst().orElseThrow();
        assertTrue(row.requiredClient(), "explicit requiresClient() must reach the manifest");
    }

    private static void setField(Class<?> clazz, Object target, String name, Object value)
            throws Exception {
        Field field = clazz.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
