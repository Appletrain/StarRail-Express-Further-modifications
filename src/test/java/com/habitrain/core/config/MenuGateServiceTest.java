package com.habitrain.core.config;

import com.habitrain.core.api.menu.MenuGateApi;
import com.habitrain.core.persist.AtomicJsonFiles;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuGateServiceTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @TempDir
    Path tmp;

    private Path file;

    @BeforeEach
    void setUp() {
        file = tmp.resolve("habitrain_menu_gate.json");
        MenuGateService.setFileForTests(file);
    }

    @AfterEach
    void tearDown() {
        MenuGateService.setFileForTests(null);
    }

    @Test
    void offlineAddWithoutUuidIsRejected() {
        assertFalse(MenuGateService.add("Steve", ""));
        assertFalse(MenuGateService.add("Steve", null));
        assertFalse(MenuGateService.add("Steve", "not-a-uuid"));
        assertTrue(MenuGateService.getAllowed().isEmpty());
        assertFalse(Files.isRegularFile(file));
    }

    @Test
    void addRequiresUuidAndWritesAtomically() throws Exception {
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        assertEquals(1, MenuGateService.getAllowed().size());
        assertEquals(STEVE.toString(), MenuGateService.getAllowed().get(0).getUuid());
        assertTrue(Files.isRegularFile(file));
        String body = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(body.contains(STEVE.toString()));
        assertFalse(Files.exists(file.resolveSibling("habitrain_menu_gate.json.tmp")));
    }

    @Test
    void firstLoadOfCorruptFileDoesNotWriteEmptyAllowList() throws Exception {
        Files.writeString(file, "{not-json", StandardCharsets.UTF_8);
        MenuGateService.load();

        assertTrue(MenuGateService.isEnabled());
        assertTrue(MenuGateService.getAllowed().isEmpty());
        assertFalse(Files.isRegularFile(file), "坏档不得被空允许列表覆盖");
    }

    @Test
    void loadCorruptKeepsLastGoodMemoryAndDoesNotWriteEmptyList() throws Exception {
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        Files.deleteIfExists(AtomicJsonFiles.bakPath(file));
        Files.writeString(file, "{", StandardCharsets.UTF_8);

        MenuGateService.load();

        assertEquals(1, MenuGateService.getAllowed().size());
        assertEquals("Steve", MenuGateService.getAllowed().get(0).getName());
        assertFalse(Files.isRegularFile(file), "坏档隔离后不得写回空名单");
    }

    @Test
    void saveFailureRollsBackInMemoryChange() throws Exception {
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        Files.createDirectory(AtomicJsonFiles.bakPath(file));

        assertFalse(MenuGateService.setEnabled(false));
        assertTrue(MenuGateService.isEnabled());
        assertFalse(MenuGateService.add("Alex", "00000000-0000-0000-0000-000000000002"));
        assertEquals(1, MenuGateService.getAllowed().size());
    }

    @Test
    void isBlockedMatchesLotteryBridgeSemantics() {
        assertFalse(MenuGateService.isBlocked((ServerPlayer) null));
        assertFalse(MenuGateApi.isBlocked(null));
        assertFalse(MenuGateApi.isAllowed(null));
        assertTrue(MenuGateApi.isEnabled());

        assertFalse(MenuGateService.isBlockedOnDedicated(false, false));
        assertFalse(MenuGateService.isBlockedOnDedicated(false, true));
        assertTrue(MenuGateService.isBlockedOnDedicated(true, false));
        assertFalse(MenuGateService.isBlockedOnDedicated(true, true));

        assertTrue(MenuGateService.setEnabled(false));
        assertFalse(MenuGateApi.isEnabled());
        assertFalse(MenuGateService.isBlockedOnDedicated(true, false));
    }

    @Test
    void structuralCorruptionWithoutBackupPreservesLastGoodGateState() throws Exception {
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        assertTrue(MenuGateService.isEnabled());
        Files.deleteIfExists(AtomicJsonFiles.bakPath(file));

        // 1) allowed is not an array (object instead of array)
        Files.writeString(file, "{\"enabled\": true, \"allowed\": {}}", StandardCharsets.UTF_8);
        MenuGateService.load();
        assertTrue(MenuGateService.isEnabled());
        assertEquals(1, MenuGateService.getAllowed().size());
        assertEquals(STEVE.toString(), MenuGateService.getAllowed().get(0).getUuid());
        assertFalse(Files.isRegularFile(file), "结构损坏主档应被隔离");

        // 2) enabled is a non-boolean primitive ("false" string would have been coerced by Gson getAsBoolean!)
        Files.writeString(file, "{\"enabled\": \"false\", \"allowed\": []}", StandardCharsets.UTF_8);
        MenuGateService.load();
        assertTrue(MenuGateService.isEnabled(), "字符串型 enabled 不得关闭门控");
        assertEquals(1, MenuGateService.getAllowed().size(), "坏档不得清空原允许名单");

        // 3) allowed contains malformed entry (non-object or invalid UUID)
        Files.writeString(file, "{\"enabled\": true, \"allowed\": [{\"name\": \"Bob\", \"uuid\": \"bad-uuid\"}]}", StandardCharsets.UTF_8);
        MenuGateService.load();
        assertTrue(MenuGateService.isEnabled());
        assertEquals(1, MenuGateService.getAllowed().size());
        assertEquals(STEVE.toString(), MenuGateService.getAllowed().get(0).getUuid());
    }

    @Test
    void structuralCorruptionFallsBackToValidBackup() throws Exception {
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        // Trigger a second save so .bak contains the valid gate snapshot
        assertTrue(MenuGateService.save());
        assertTrue(Files.isRegularFile(AtomicJsonFiles.bakPath(file)));

        // Corrupt primary with syntactically valid JSON but wrong schema
        Files.writeString(file, "{\"enabled\": \"false\", \"allowed\": \"oops\"}", StandardCharsets.UTF_8);
        MenuGateService.load();

        assertTrue(MenuGateService.isEnabled());
        assertEquals(1, MenuGateService.getAllowed().size());
        assertEquals(STEVE.toString(), MenuGateService.getAllowed().get(0).getUuid());
        assertTrue(Files.isRegularFile(file), "从 .bak 恢复后应重写有效主档");
    }

    @Test
    void mapGateToggleAllowlistAndFullMenuInheritance() {
        UUID alex = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID bob = UUID.fromString("00000000-0000-0000-0000-000000000003");

        assertTrue(MenuGateService.isMapGateEnabled());
        assertTrue(MenuGateService.add("Steve", STEVE.toString()));
        assertTrue(MenuGateService.addMapAllowed("Alex", alex.toString()));

        // Steve is in full allowlist -> inherits map access without being in mapAllowed directly
        assertTrue(MenuGateService.isAllowed(STEVE, "Steve"));
        assertFalse(MenuGateService.isInMapAllowed(STEVE, "Steve"));
        assertTrue(MenuGateService.isMapAllowed(STEVE, "Steve"));

        // Alex is only in mapAllowed -> map access granted, full menu access denied
        assertFalse(MenuGateService.isAllowed(alex, "Alex"));
        assertTrue(MenuGateService.isInMapAllowed(alex, "Alex"));
        assertTrue(MenuGateService.isMapAllowed(alex, "Alex"));

        // Bob is in neither
        assertFalse(MenuGateService.isMapAllowed(bob, "Bob"));
        assertTrue(MenuGateService.isMapBlockedOnDedicated(true, true, false));
        assertFalse(MenuGateService.isMapBlockedOnDedicated(true, true, true));
        assertFalse(MenuGateService.isMapBlockedOnDedicated(true, false, false));
        assertFalse(MenuGateService.isMapBlockedOnDedicated(false, true, false));

        // Remove from mapAllowed works and persists
        assertTrue(MenuGateService.removeMapAllowed("Alex"));
        assertFalse(MenuGateService.isMapAllowed(alex, "Alex"));
        assertTrue(MenuGateService.setMapGateEnabled(false));
        assertFalse(MenuGateService.isMapGateEnabled());
    }

    @Test
    void legacyJsonWithoutMapGateFieldsLoadsWithSafeDefaults() throws Exception {
        Files.writeString(file,
                "{\"enabled\":true,\"allowed\":[{\"name\":\"Steve\",\"uuid\":\"" + STEVE + "\"}]}",
                StandardCharsets.UTF_8);
        MenuGateService.load();

        assertTrue(MenuGateService.isEnabled());
        assertTrue(MenuGateService.isMapGateEnabled(), "旧档缺失 mapGateEnabled 时默认开启地图门控");
        assertEquals(1, MenuGateService.getAllowed().size());
        assertTrue(MenuGateService.getMapAllowed().isEmpty());
        assertTrue(MenuGateService.isMapAllowed(STEVE, "Steve"));
    }

    @Test
    void malformedMapGateFieldsAreRejectedWithoutWipingGoodState() throws Exception {
        UUID alex = UUID.fromString("00000000-0000-0000-0000-000000000002");
        assertTrue(MenuGateService.addMapAllowed("Alex", alex.toString()));
        Files.deleteIfExists(AtomicJsonFiles.bakPath(file));

        Files.writeString(file,
                "{\"enabled\":true,\"allowed\":[],\"mapGateEnabled\":\"false\",\"mapAllowed\":[]}",
                StandardCharsets.UTF_8);
        MenuGateService.load();
        assertTrue(MenuGateService.isMapGateEnabled());
        assertEquals(1, MenuGateService.getMapAllowed().size());

        Files.writeString(file,
                "{\"enabled\":true,\"allowed\":[],\"mapGateEnabled\":true,\"mapAllowed\":[{\"name\":\"Bad\",\"uuid\":\"nope\"}]}",
                StandardCharsets.UTF_8);
        MenuGateService.load();
        assertEquals(1, MenuGateService.getMapAllowed().size());
        assertEquals(alex.toString(), MenuGateService.getMapAllowed().get(0).getUuid());
    }

    @Test
    void enableWithOperatorPreventsSelfLockoutAndRollsBackOnIoError() throws Exception {
        assertTrue(MenuGateService.setEnabled(false));
        assertFalse(MenuGateService.isAllowed(STEVE, "Steve"));

        assertTrue(MenuGateService.enableWithOperator("Steve", STEVE.toString()));
        assertTrue(MenuGateService.isEnabled());
        assertTrue(MenuGateService.isAllowed(STEVE, "Steve"));

        // Failure rollback when save fails
        assertTrue(MenuGateService.setEnabled(false));
        UUID alex = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Files.deleteIfExists(AtomicJsonFiles.bakPath(file));
        Files.createDirectory(AtomicJsonFiles.bakPath(file));
        assertFalse(MenuGateService.enableWithOperator("Alex", alex.toString()));
        assertFalse(MenuGateService.isEnabled());
        assertFalse(MenuGateService.isAllowed(alex, "Alex"));
    }

    @Test
    void permissionManagementRequiresOp3AndFullGateOrSingleplayerOwner() {
        // Singleplayer owner always allowed
        assertTrue(MenuGateService.canManagePermissions(false, true, false, true, false));
        // Non-OP3 denied on dedicated and LAN
        assertFalse(MenuGateService.canManagePermissions(false, false, true, true, true));
        assertFalse(MenuGateService.canManagePermissions(false, false, true, false, false));
        assertFalse(MenuGateService.canManagePermissions(false, false, false, true, true));
        // OP3 on dedicated requires full menu gate (or gate off)
        assertFalse(MenuGateService.canManagePermissions(true, false, true, true, false));
        assertTrue(MenuGateService.canManagePermissions(true, false, true, true, true));
        assertTrue(MenuGateService.canManagePermissions(true, false, true, false, false));
        // OP3 on LAN non-dedicated allowed
        assertTrue(MenuGateService.canManagePermissions(true, false, false, true, false));

        // Self-target check for self-lockout guard
        assertTrue(MenuGateAdminService.isSelfTarget(STEVE, "Steve", STEVE.toString()));
        assertTrue(MenuGateAdminService.isSelfTarget(STEVE, "Steve", "steve"));
        assertFalse(MenuGateAdminService.isSelfTarget(STEVE, "Steve", "Alex"));
    }
}
