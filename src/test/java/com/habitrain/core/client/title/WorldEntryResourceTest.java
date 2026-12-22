package com.habitrain.core.client.title;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldEntryResourceTest {
    // A real join on a pending future would hang the render loop. Fail immediately instead.
    private static final class PendingBake extends CompletableFuture<Object> {
        @Override public Object join() { throw new AssertionError("Waiting for world-entry textures"); }
    }

    private static <T> T fresh(Class<T> type) throws Exception {
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static java.lang.reflect.Field field(Object owner, String name) throws Exception {
        var f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static PendingBake startPending(Object atlas, String target) throws Exception {
        var generation = (AtomicInteger) field(atlas, "generation").get(atlas);
        field(atlas, "preloadStartedGen").setInt(atlas, generation.get());
        var pending = new PendingBake();
        field(atlas, target).set(atlas, pending);
        return pending;
    }

    @Test
    void coldReconnectCanRenderWhileAnyOfTheThreePacksIsPending() throws Exception {
        var base = fresh(HabiKineticAtlas.class);
        var tunnel = fresh(HabiTunnelAtlas.class);
        var zero = startPending(base, "zeroCpuFuture");
        var station = startPending(base, "st01CpuFuture");
        var tierA = startPending(tunnel, "tierACpuFuture");
        for (int frame = 0; frame < 10; frame++) {
            assertEquals(0.0, base.pumpWorldEntryUploads(1.5));
            assertEquals(0.0, tunnel.pumpWorldEntryUploads(base, 1.5, 2));
        }
        assertFalse(base.isReady());
        field(base, "zeroReady").setBoolean(base, true);
        assertEquals(0.0, base.pumpWorldEntryUploads(1.5));
        assertFalse(base.isStation01Ready());
        assertFalse(tunnel.isTierAReady());
        assertFalse(zero.isDone() || station.isDone() || tierA.isDone());
        base.dispose();
        tunnel.dispose();
        assertTrue(zero.isCancelled() && station.isCancelled() && tierA.isCancelled());
    }

    @Test
    @SuppressWarnings("unchecked")
    void oldBakerFinishingAfterDisposalCannotPopulateNextSession() throws Exception {
        var atlas = fresh(HabiTunnelAtlas.class);
        var slots = field(atlas, "pendingFloating");
        for (int round = 0; round < 10; round++) {
            var previous = (AtomicReferenceArray<Object>) slots.get(atlas);
            var pending = startPending(atlas, "tierBCpuFuture");
            atlas.dispose();
            previous.set(0, new Object());
            assertTrue(pending.isCancelled());
            assertNull(((AtomicReferenceArray<?>) slots.get(atlas)).get(0));
            assertFalse(atlas.hasAnyFloatingAssets());
        }
    }

    @Test
    void coldFallbackRevealsTheWorldEvenIfTheBakerNeverFinishes() {
        var session = HabiWorldEntrySession.getInstance();
        session.resetForTest();
        session.setAudioEnabledForTest(false);
        try {
            session.beginDirectTunnel("test", "local");
            session.reportReceivingLevel(true, "local");
            double previous = 1.0;
            boolean faded = false;
            for (int i = 0; i < 120 && session.isActive(); i++) {
                double alpha = HabiKineticUiController.entryProgressOpacity(session);
                if (session.getPhase() != HabiWorldEntrySession.Phase.END
                        || session.getPhaseT() < HabiWorldEntrySession.END_PORTAL_START) assertEquals(1.0, alpha);
                assertTrue(alpha >= 0 && alpha <= previous);
                if (alpha > 0 && alpha < 1) faded = true;
                previous = alpha;
                session.step(.05, true, null);
            }
            assertTrue(faded);
            assertEquals(0.0, previous);
            assertFalse(session.isActive());
        } finally {
            session.resetForTest();
            HabiLoadingPerfMonitor.getInstance().resetForTest();
        }
    }

    @Test
    void interruptedJoinKeepsConfirmationAndTitleResources() {
        assertTrue(HabiWorldEntrySession.finishJoinOnAbort(true, false, false));
        assertFalse(HabiWorldEntrySession.finishJoinOnAbort(true, false, true));
        assertFalse(HabiWorldEntrySession.finishJoinOnAbort(true, true, false));
        assertFalse(HabiWorldEntrySession.finishJoinOnAbort(false, false, false));
    }

    @Test
    void joiningReleasesCachedTitleActions() throws Exception {
        var ui = fresh(HabiKineticUiController.class);
        var entries = field(ui, "cachedTitleEntries");
        entries.set(ui, List.of(new HabiStationSceneRenderer.MenuItemData(
                net.minecraft.network.chat.Component.literal("menu"), () -> {})));
        ui.onWorldJoinedOrShutdown(false);
        assertTrue(((List<?>) entries.get(ui)).isEmpty());
    }
}
