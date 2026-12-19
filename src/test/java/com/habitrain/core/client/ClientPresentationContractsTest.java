package com.habitrain.core.client;

import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.api.client.session.ClientSessionLifecycle;
import com.habitrain.core.api.client.session.ClientSessionLifecycle.ResetTrigger;
import com.habitrain.core.api.client.session.ClientSessionLifecycle.SessionResetContext;
import com.habitrain.core.api.role.v3.client.RoleInventoryPanelSpec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ClientPresentationContractsTest {
    @Test
    void staleNetworkWorkExpiresAtConnectionBoundariesAndEachConsumerRunsIndependently() {
        long previous = ClientSessionLifecycle.currentGenerationId();
        var failOnce = new AtomicBoolean(true);
        var received = new ArrayList<SessionResetContext>();
        ClientSessionLifecycle.registerParticipant("failing-test", ctx -> {
            if (failOnce.getAndSet(false)) throw new IllegalStateException("test failure");
        });
        ClientSessionLifecycle.registerParticipant("observer-test", received::add);
        ClientSessionLifecycle.dispatchReset(ResetTrigger.CONNECTION_INIT, true);
        long current = ClientSessionLifecycle.currentGenerationId();
        assertFalse(ClientSessionLifecycle.isGenerationValid(previous));
        ClientSessionLifecycle.dispatchReset(ResetTrigger.REPLAY_ENTER, true);
        ClientSessionLifecycle.dispatchReset(ResetTrigger.REPLAY_EXIT, true);
        ClientSessionLifecycle.dispatchReset(ResetTrigger.ROUND_ENDED, true);
        assertTrue(ClientSessionLifecycle.isGenerationValid(current));
        ClientSessionLifecycle.dispatchReset(ResetTrigger.DISCONNECT, false);
        assertFalse(ClientSessionLifecycle.isGenerationValid(current));
        assertEquals(List.of(
                new SessionResetContext(ResetTrigger.CONNECTION_INIT, true, current),
                new SessionResetContext(ResetTrigger.REPLAY_ENTER, true, current),
                new SessionResetContext(ResetTrigger.REPLAY_EXIT, true, current),
                new SessionResetContext(ResetTrigger.ROUND_ENDED, true, current),
                new SessionResetContext(ResetTrigger.DISCONNECT, false, current + 1)
        ), received);
    }

    @Test
    void inputAndPanelsAreInactiveBeforeJoiningAndHudRulesCanBeReplacedById() {
        assertEquals(ClientInputLockApi.LOCK_NONE, ClientInputLockApi.computeActiveLockMask(null));
        assertTrue(RoleInventoryPanelSpec.Registry.getVisiblePanels(null).isEmpty());
        var key = ResourceLocation.fromNamespaceAndPath("test", "hud");
        ClientInputLockApi.registerHudSuppressor(key, () -> true);
        try {
            assertTrue(ClientInputLockApi.isGameplayHudSuppressed());
            assertTrue(CorePresentation.suppressed(io.wifi.starrailexpress.contract.client.HudVisibilityGate.Layer.SKILLS));
        } finally {
            ClientInputLockApi.registerHudSuppressor(key, () -> false);
        }
        assertFalse(ClientInputLockApi.isGameplayHudSuppressed());
    }
}
