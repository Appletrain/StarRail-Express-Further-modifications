package com.habitrain.core.scene.server;

import com.habitrain.core.api.scene.SceneInstanceSpec;
import com.habitrain.core.api.scene.model.SceneInstance;
import com.habitrain.core.scene.network.SceneInstancesS2C;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class S6SceneAllocationAndRetentionTest {

    private static final UUID P1 = UUID.randomUUID();
    private static final UUID P2 = UUID.randomUUID();
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void permanentInstancesSkipExpirationWorkAndTimedTransitionsStayExact() {
        CountingRuntime runtime = new CountingRuntime();
        SceneInstanceService service = new SceneInstanceService(runtime);

        // Permanent instance (durationTicks = -1) must not enter expiringInstances
        assertTrue(service.spawn(SceneInstanceSpec.builder("s6:perm")
                .assetKey("asset_a").dimension(OVERWORLD).priority(10).tag("bg").build()).isSuccess());
        assertEquals(0, service.expiringCountForTest());

        runtime.gameTimeLookups.set(0);
        for (int tick = 0; tick < 200; tick++) {
            assertEquals(0, service.expireDueUsingRuntime());
        }
        assertEquals(0, runtime.gameTimeLookups.get(),
                "Permanent-only instances must take zero-lookup fast path in expiration check");

        // Mutating permanent -> timed registers in expiring index
        assertTrue(service.mutate("s6:perm", b -> b.durationTicks(50)));
        assertEquals(1, service.expiringCountForTest());
        assertEquals(0, service.expireDueUsingRuntime());

        // Mutating timed -> permanent removes from expiring index
        assertTrue(service.mutate("s6:perm", b -> b.durationTicks(-1)));
        assertEquals(0, service.expiringCountForTest());

        // Spawn timed instance + move dimension + expire accurately
        assertTrue(service.spawn(SceneInstanceSpec.builder("s6:timed")
                .assetKey("asset_b").dimension(OVERWORLD).durationTicks(40).priority(5).tag("fx").build()).isSuccess());
        assertEquals(1, service.expiringCountForTest());
        assertTrue(service.moveToDimension("s6:timed", NETHER));
        assertEquals(1, service.expiringCountForTest());

        runtime.times.put(NETHER, 1039L);
        assertEquals(0, service.expireDueUsingRuntime());
        assertTrue(service.exists("s6:timed"));

        runtime.times.put(NETHER, 1040L);
        assertEquals(1, service.expireDueUsingRuntime());
        assertFalse(service.exists("s6:timed"));
        assertEquals(0, service.expiringCountForTest());

        // Filtering preserves priority ordering without double-copying
        assertTrue(service.spawn(SceneInstanceSpec.builder("s6:low")
                .assetKey("asset_a").dimension(OVERWORLD).priority(1).owner("mod_a").tag("bg").build()).isSuccess());
        List<SceneInstance> inOverworld = service.byDimension(OVERWORLD);
        assertEquals(List.of("s6:low", "s6:perm"), inOverworld.stream().map(SceneInstance::id).toList());
        assertEquals(List.of("s6:low", "s6:perm"), service.byTag("bg").stream().map(SceneInstance::id).toList());
        assertEquals(List.of("s6:low"), service.byOwner("mod_a").stream().map(SceneInstance::id).toList());

        // Broadcast shares a single immutable upsert payload instance across recipients
        List<SceneInstancesS2C> p1Msgs = runtime.messages.get(P1);
        List<SceneInstancesS2C> p2Msgs = runtime.messages.get(P2);
        assertNotNull(p1Msgs);
        assertNotNull(p2Msgs);
        assertSame(p1Msgs.getLast(), p2Msgs.getLast(),
                "broadcastUpsert should reuse one immutable SceneInstancesS2C payload across recipients");
    }

    @Test
    void tenConsecutiveRoundsLeaveZeroRetainedSceneInstancesOrExpiringEntries() {
        CountingRuntime runtime = new CountingRuntime();
        SceneInstanceService service = new SceneInstanceService(runtime);

        for (int round = 0; round < 10; round++) {
            long baseTime = 1000L + round * 500L;
            runtime.times.put(OVERWORLD, baseTime);
            for (int i = 0; i < 8; i++) {
                String id = "round" + round + ":scene_" + i;
                var spec = SceneInstanceSpec.builder(id)
                        .assetKey("asset_" + i)
                        .dimension(OVERWORLD)
                        .priority(i)
                        .durationTicks(i % 2 == 0 ? 100 : -1)
                        .build();
                assertTrue(service.spawn(spec).isSuccess());
            }
            assertEquals(8, service.count());
            assertEquals(4, service.expiringCountForTest());

            runtime.times.put(OVERWORLD, baseTime + 100L);
            assertEquals(4, service.expireDueUsingRuntime());
            assertEquals(4, service.count());
            assertEquals(0, service.expiringCountForTest());

            service.onPlayerDisconnect(P1);
            service.onPlayerDisconnect(P2);
            service.shutdown();
            assertEquals(0, service.count());
            assertEquals(0, service.expiringCountForTest());
            assertTrue(service.all().isEmpty());
        }
    }

    @Test
    void bytecodeGuardsEnforceZeroPerTickAllocationsInSceneAndScannerHotpaths() throws Exception {
        assertMethodDoesNotAllocate(
                "com/habitrain/core/scene/server/SceneInstanceService.class",
                "expireInstances",
                "java/util/HashMap");
        assertMethodDoesNotCall(
                "com/habitrain/core/scene/server/SceneInstanceService.class",
                "checkDimensionDrift",
                "net/minecraft/resources/ResourceLocation",
                "toString");
        assertMethodDoesNotAllocate(
                "com/habitrain/core/game/sre/task/CustomTaskBlockScanner$Session.class",
                "tick",
                "java/util/ArrayList");
        assertMethodDoesNotCall(
                "com/habitrain/core/scene/client/SceneRenderRuntime.class",
                "tickDynamicInstances",
                "com/habitrain/core/api/scene/model/SceneInstance",
                "profile");
        assertMethodCalls(
                "com/habitrain/core/scene/client/SceneRenderRuntime.class",
                "tickDynamicInstances",
                "com/habitrain/core/api/scene/model/SceneInstance",
                "profileRaw");
        assertMethodHasNoDoubleArrayAllocation(
                "com/habitrain/core/scene/client/SceneRenderRuntime.class",
                "resolveAnchorPosition");
    }

    private static void assertMethodDoesNotAllocate(String resource, String methodName, String forbiddenType) throws Exception {
        List<String> hits = new ArrayList<>();
        try (InputStream in = S6SceneAllocationAndRetentionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing resource: " + resource);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!name.equals(methodName)) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            if (opcode == Opcodes.NEW && type.equals(forbiddenType)) {
                                hits.add(type);
                            }
                        }
                    };
                }
            }, 0);
        }
        assertTrue(hits.isEmpty(), resource + "#" + methodName + " must not allocate " + forbiddenType);
    }

    private static void assertMethodHasNoDoubleArrayAllocation(String resource, String methodName) throws Exception {
        boolean[] found = {false};
        try (InputStream in = S6SceneAllocationAndRetentionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing resource: " + resource);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!name.equals(methodName)) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitIntInsn(int opcode, int operand) {
                            if (opcode == Opcodes.NEWARRAY && operand == Opcodes.T_DOUBLE) {
                                found[0] = true;
                            }
                        }
                    };
                }
            }, 0);
        }
        assertFalse(found[0], resource + "#" + methodName + " must reuse scratch double[] instead of allocating");
    }

    private static void assertMethodDoesNotCall(String resource, String methodName, String owner, String callName) throws Exception {
        List<String> hits = new ArrayList<>();
        try (InputStream in = S6SceneAllocationAndRetentionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing resource: " + resource);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!name.equals(methodName)) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String o, String n, String d, boolean itf) {
                            if (o.equals(owner) && n.equals(callName)) hits.add(o + "#" + n);
                        }
                    };
                }
            }, 0);
        }
        assertTrue(hits.isEmpty(), resource + "#" + methodName + " must not call " + owner + "#" + callName);
    }

    private static void assertMethodCalls(String resource, String methodName, String owner, String callName) throws Exception {
        boolean[] found = {false};
        try (InputStream in = S6SceneAllocationAndRetentionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing resource: " + resource);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!name.equals(methodName)) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String o, String n, String d, boolean itf) {
                            if (o.equals(owner) && n.equals(callName)) found[0] = true;
                        }
                    };
                }
            }, 0);
        }
        assertTrue(found[0], resource + "#" + methodName + " must call " + owner + "#" + callName);
    }

    private static final class CountingRuntime implements SceneInstanceService.RuntimeAccess {
        final Map<String, Long> times = new HashMap<>(Map.of(OVERWORLD, 100L, NETHER, 1000L));
        final Map<UUID, List<SceneInstancesS2C>> messages = new HashMap<>();
        final AtomicInteger gameTimeLookups = new AtomicInteger();

        @Override public boolean globalEnabled() { return true; }
        @Override public Long gameTime(String dimension) {
            gameTimeLookups.incrementAndGet();
            return times.get(dimension);
        }
        @Override public List<SceneInstanceService.Recipient> recipients() {
            return List.of(
                    new SceneInstanceService.Recipient(P1, OVERWORLD),
                    new SceneInstanceService.Recipient(P2, OVERWORLD));
        }
        @Override public String assetHash(String assetKey) { return ""; }
        @Override public boolean send(UUID player, SceneInstancesS2C payload) {
            messages.computeIfAbsent(player, ignored -> new ArrayList<>()).add(payload);
            return true;
        }
        @Override public void manifest(UUID player, SceneInstance instance) {}
    }
}
