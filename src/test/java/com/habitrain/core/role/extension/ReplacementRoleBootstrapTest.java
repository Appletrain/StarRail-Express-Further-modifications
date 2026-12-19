package com.habitrain.core.role.extension;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.definition.ReplacementIdentity;
import com.habitrain.core.api.role.v3.definition.RoleCompatibilityProfile;
import com.habitrain.core.api.role.v3.definition.RoleDefinition;
import com.habitrain.core.api.role.v3.definition.RoleFactionProfile;
import com.habitrain.core.api.role.v3.definition.RolePresentation;
import com.habitrain.core.api.role.v3.definition.RoleReplacement;
import com.habitrain.core.api.role.v3.definition.RoleSpawnProfile;
import com.habitrain.core.api.role.v3.skill.RoleSkillSpec;
import com.habitrain.core.api.role.v3.state.RoleStateApi;
import com.habitrain.core.api.role.v3.state.RoleStateSpec;
import com.habitrain.core.role.state.RoleStateServiceImpl;
import com.habitrain.core.game.sre.role.SreRoleResolver;
import com.habitrain.core.role.catalog.RoleCatalogImpl;
import com.habitrain.core.role.config.RoleExtensionConfigService;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import io.wifi.starrailexpress.api.NormalRole;
import io.wifi.starrailexpress.api.RoleSkill;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.TMMRoles;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.impl.metadata.BuiltinModMetadata;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Uses real upstream role/skill tables, without ever starting a Minecraft server. */
class ReplacementRoleBootstrapTest {
    private static final String PROVIDER = "replacement_bootstrap_test";
    private static final ResourceLocation TARGET = ResourceLocation.parse("upstream:remote_original");
    private static final ResourceLocation REPLACEMENT = ResourceLocation.parse(PROVIDER + ":remote_role");
    private final RoleExtensionRegistry registry = RoleExtensionRegistry.INSTANCE;
    private RoleExtensionRegistry.RegistrationSnapshot before;
    @TempDir
    static Path configDirectory;
    private static Object previousConfigDir;
    private static Object previousSreContainer;
    private static boolean hadSreContainer;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void bootstrapGameRegistries() throws ReflectiveOperationException {
        // SRE's role-table initializer reads its AutoConfig files even without a game launch.
        var loader = FabricLoader.getInstance();
        var configDir = loader.getClass().getDeclaredField("configDir");
        configDir.setAccessible(true);
        previousConfigDir = configDir.get(loader);
        configDir.set(loader, configDirectory);
        var metadata = new BuiltinModMetadata.Builder("starrailexpress", "4.3.0").build();
        var container = (ModContainer) Proxy.newProxyInstance(ModContainer.class.getClassLoader(),
                new Class<?>[]{ModContainer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getMetadata")) return metadata;
                    throw new AssertionError("Unexpected loader query: " + method.getName());
                });
        var modMapField = loader.getClass().getDeclaredField("modMap");
        modMapField.setAccessible(true);
        Map<String, Object> modMap = (Map<String, Object>) modMapField.get(loader);
        hadSreContainer = modMap.containsKey("starrailexpress");
        previousSreContainer = modMap.put("starrailexpress", container);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterAll
    @SuppressWarnings("unchecked")
    static void restoreFabricLoaderState() throws ReflectiveOperationException {
        var loader = FabricLoader.getInstance();
        var configDir = loader.getClass().getDeclaredField("configDir");
        configDir.setAccessible(true);
        configDir.set(loader, previousConfigDir);
        var modMapField = loader.getClass().getDeclaredField("modMap");
        modMapField.setAccessible(true);
        Map<String, Object> modMap = (Map<String, Object>) modMapField.get(loader);
        if (hadSreContainer) {
            modMap.put("starrailexpress", previousSreContainer);
        } else {
            modMap.remove("starrailexpress");
        }
    }

    @BeforeEach
    void setUp() {
        before = registry.snapshotForTransaction();
        RoleExtensionConfigService.INSTANCE.resetForTests();
        RoleSnapshotManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RoleSkill.unregister(TARGET);
        RoleSkill.unregister(REPLACEMENT);
        registry.restoreTransactionSnapshot(before);
        RoleExtensionConfigService.INSTANCE.resetForTests();
        RoleSnapshotManager.INSTANCE.clear();
    }

    @Test
    void abortAfterCorePublicationRestoresAllDeclarationsAndReplacementIdentities() {
        var service = (RoleStateServiceImpl) RoleStateApi.instance();
        var tx = registry.begin(PROVIDER);
        tx.replace(replacement(ReplacementIdentity.NEW_ID_WITH_ALIAS, REPLACEMENT));
        var key = tx.state(RoleStateSpec.of(PROVIDER, "late_abort", Integer.class)
                .role(RoleKey.of(REPLACEMENT)).build());
        var bound = new java.util.ArrayList<SRERole>();
        tx.prepare(RoleTestBindings.context(bound::add));
        assertEquals(1, bound.size());
        assertNull(service.spec(key));
        assertFalse(registry.isNewIdReplacementRoleId(REPLACEMENT));
        tx.publish(java.util.Set.of());
        assertNotNull(service.spec(key));
        assertTrue(registry.isNewIdReplacementRoleId(REPLACEMENT));
        tx.rollback();
        tx.rollback();
        assertNull(service.spec(key));
        assertEquals(before, registry.snapshotForTransaction());
    }

    @Test
    void oneInvalidDescriptorExcludesItsBehaviorAndStateWithoutDroppingSiblings() {
        var service = (RoleStateServiceImpl) RoleStateApi.instance();
        var stateBefore = service.snapshotForTransaction();
        var tx = registry.begin(PROVIDER);
        var good = ResourceLocation.fromNamespaceAndPath(PROVIDER, "valid_sibling");
        for (var id : java.util.List.of(good, REPLACEMENT)) {
            new ScopedRoleBindings(tx).bind(new NormalRole(id, 0xffffff, true, false, SRERole.MoodType.REAL, 20, false));
        }
        var invalid = tx.state(RoleStateSpec.of(PROVIDER, "invalid_state", Integer.class)
                .role(RoleKey.of(REPLACEMENT)).build());
        var valid = tx.state(RoleStateSpec.of(PROVIDER, "valid_state", Integer.class).role(RoleKey.of(good)).build());
        try {
            tx.prepare(RoleTestBindings.context(ignored -> {}));
            tx.publish(java.util.Set.of(REPLACEMENT));
            tx.complete();
            tx.rollback();
            assertNull(service.spec(invalid));
            assertNotNull(service.spec(valid));
            assertFalse(registry.isAdded(REPLACEMENT));
            assertTrue(registry.isAdded(good));
        } finally {
            service.restoreTransactionSnapshot(stateBefore);
        }
    }

    @Test
    void failedFactoryCommitCannotPublishRoleStateOrSkills() {
        var service = (RoleStateServiceImpl) RoleStateApi.instance();
        var beforeState = service.snapshotForTransaction();
        var skillId = ResourceLocation.parse(PROVIDER + ":rollback_skill");
        var key = RoleKey.of(REPLACEMENT);
        var duplicate = RoleStateSpec.of(PROVIDER, "occupied", Integer.class).role(key).build();
        try {
            var original = RoleTestBindings.register(service, duplicate);
            var tx = registry.begin(PROVIDER);
            var role = new NormalRole(REPLACEMENT, 0xff6464c8, false, true, SRERole.MoodType.FAKE, 20, true);
            var skill = RoleSkillSpec.self(skillId, "test.rollback", 60, false, player -> true);
            new ScopedRoleBindings(tx).bind(RoleDefinition.builderFromRole(role).skill(skill).build());
            var staged = tx.state(RoleStateSpec.of(PROVIDER, "fresh", Integer.class).role(key).build());
            tx.state(duplicate); // Fails after the role and first state have been written.
            var failure = assertThrows(IllegalArgumentException.class, () -> RoleTestBindings.commit(tx));
            assertTrue(failure.getMessage().contains("Duplicate role state"), failure::getMessage);
            registry.registerDeclaredSkills();
            assertNull(TMMRoles.ROLES.get(REPLACEMENT));
            assertNull(service.spec(staged));
            assertSame(duplicate, service.spec(original));
            assertTrue(RoleSkill.getDefinitions(role).isEmpty());
            assertTrue(RoleSkill.getSkillEntry(skillId).isEmpty());
        } finally {
            service.restoreTransactionSnapshot(beforeState);
        }
    }

    @Test
    void snakeFruitUsesManagedBindingAndKeepsItsOwnShop() {
        var tx = registry.begin("habitrain_core");
        var registrar = new ScopedRoleBindings(tx);
        var role = registrar.bind(CoreRoleExtensionProvider.snakeFruitDefinition());
        RoleTestBindings.commit(tx);
        assertNotNull(role);
        assertTrue(role.isInnocent());
        assertFalse(role.canUseKiller());
        assertFalse(role.isNeutrals());
        assertTrue(role.canSeeCoin());
        assertEquals("habitrain_core:snake_fruit", role.identifier().toString());
        assertSame(role, registry.getManagedRoles().get(role.identifier()));
        assertFalse(TMMRoles.ROLES.containsKey(role.identifier()), "Binding without data cannot publish a role");
        var shop = role.getShopEntries();
        assertEquals(1, shop.size());
        assertEquals(150, shop.getFirst().price());
        assertTrue(com.habitrain.core.game.sre.role.HabiRoleItems.isRedApple(shop.getFirst().stack()));
    }

    @Test
    void replacementBindsBeforeItsIdCanBePublished() {
        var declaration = replacement(ReplacementIdentity.NEW_ID_WITH_ALIAS, REPLACEMENT);
        var tx = registry.begin(PROVIDER);
        tx.replace(declaration);
        var bound = new java.util.ArrayList<SRERole>();
        RoleTestBindings.commit(tx, bound::add);
        assertEquals(1, bound.size());
        assertEquals(REPLACEMENT, bound.getFirst().identifier());
        assertNull(TMMRoles.getRole(REPLACEMENT));
        assertNull(registry.compiledReplacement(declaration), "Binding must not activate a replacement");
        registry.registerDeclaredSkills();
        assertSame(bound.getFirst(), registry.compiledReplacement(declaration));
        assertEquals(List.of(declaration.replacement().skills().getFirst().definition()),
                RoleSkill.getDefinitions(REPLACEMENT));
    }

    @Test
    void newIdReplacementAndSkillsResolveOnRemoteClientBeforeServerFreeze() {
        assertRemoteClientPublication(ReplacementIdentity.NEW_ID_WITH_ALIAS, REPLACEMENT);
    }

    @Test
    void preservedIdReplacementAndSkillsResolveWithoutAnyPriorAdd() {
        assertRemoteClientPublication(ReplacementIdentity.KEEP_CANONICAL_ID, TARGET);
    }

    @Test
    void conflictingReplacementsRemainInactiveDuringCommonInitialization() {
        RoleReplacement first = replacement(ReplacementIdentity.NEW_ID_WITH_ALIAS, REPLACEMENT);
        RoleReplacement second = RoleReplacement.builder(RoleKey.of(TARGET), first.replacement())
                .identity(ReplacementIdentity.NEW_ID_WITH_ALIAS).entryKey("second").build();
        registry.replace(PROVIDER, first);
        registry.replace(PROVIDER, second);

        registry.registerDeclaredSkills();

        assertNull(registry.compiledReplacement(first));
        assertNull(TMMRoles.getRole(REPLACEMENT));
        assertTrue(RoleSkill.getDefinitions(REPLACEMENT).isEmpty());
        assertSame(TMMRoles.getRole(TARGET), SreRoleResolver.resolveStoredId(TARGET.toString()));
    }

    private void assertRemoteClientPublication(ReplacementIdentity identity, ResourceLocation id) {
        RoleReplacement declaration = replacement(identity, id);
        registry.replace(PROVIDER, declaration);

        // This is the publication path called after all common provider transactions.
        // Remote clients never invoke SERVER_STARTED / registry.freeze().
        registry.registerDeclaredSkills();

        ManagedSRERole live = registry.compiledReplacement(declaration);
        assertNotNull(live, "Common initialization must compile REPLACE roles before a server starts");
        if (identity == ReplacementIdentity.NEW_ID_WITH_ALIAS) {
            assertNull(TMMRoles.getRole(id), "A replacement without its data file cannot publish an ID");
        }
        // Stand in for the validated files delivered by the server. This fixture cannot write the global catalog.
        var raw = new java.util.LinkedHashMap<ResourceLocation, SRERole>();
        raw.put(TARGET, new NormalRole(TARGET, 0xffffff, true, false, SRERole.MoodType.REAL, 20, true));
        if (identity == ReplacementIdentity.NEW_ID_WITH_ALIAS) raw.put(id, live);
        var lookup = new com.habitrain.core.role.catalog.MapRoleLookup(raw);
        var catalog = new RoleCatalogImpl(lookup);
        assertSame(live, catalog.find(RoleKey.of(TARGET)).orElseThrow().role());
        assertSame(live, catalog.find(RoleKey.of(id)).orElseThrow().role());
        assertSame(live, SreRoleResolver.resolveStoredId(TARGET.toString(), lookup));
        assertSame(live, SreRoleResolver.resolveStoredId(id.toString(), lookup));
        assertSame(live, SreRoleResolver.resolveStoredId(TARGET.getPath(), lookup));
        var skill = declaration.replacement().skills().getFirst().definition();
        assertEquals(List.of(skill), RoleSkill.getDefinitions(live));
        assertEquals(id, RoleSkill.getSkillEntry(skill.id()).orElseThrow().roleId());

        registry.registerDeclaredSkills();
        assertSame(live, registry.compiledReplacement(declaration));
        assertEquals(List.of(skill), RoleSkill.getDefinitions(live));
        // Preparing client handles must not close the common registration phase.
        registry.begin(PROVIDER).rollback();
    }

    private static RoleReplacement replacement(ReplacementIdentity identity, ResourceLocation id) {
        var skill = RoleSkill.skill(ResourceLocation.parse(PROVIDER + ":remote_skill"),
                        "test.remote_skill", ctx -> true).showOnHud(true).build();
        var definition = RoleDefinition.builder(RoleKey.of(id))
                .presentation(RolePresentation.builder().build())
                .faction(RoleFactionProfile.builder().killer().build())
                .spawn(RoleSpawnProfile.builder().build())
                .compatibility(RoleCompatibilityProfile.builder().build())
                .maxSprintTime(20).skill(RoleSkillSpec.of(skill)).build();
        return RoleReplacement.builder(RoleKey.of(TARGET), definition)
                .identity(identity).entryKey("remote_replace").build();
    }
}
