package com.habitrain.core.client;

import com.habitrain.core.client.drone.DroneFpvHudRenderer;
import com.habitrain.core.client.gui.GameEndOverlayState;
import com.habitrain.core.client.gui.LustRevivalScreen;
import com.habitrain.core.client.gui.MapResetProgressHud;
import com.habitrain.core.client.gui.OptionVoteState;
import com.habitrain.core.client.gui.PassengerManifestController;
import com.habitrain.core.client.gui.RoundStartRelayController;
import com.habitrain.core.client.gui.RoundWelcomeHudRenderer;
import com.habitrain.core.client.gui.VoteLaunchOverlayState;
import com.habitrain.core.client.gui.VoteLaunchSession;
import com.habitrain.core.client.render.BlackoutChoreographyController;
import com.habitrain.core.client.role.sre.WrathBoilerHudRenderer;
import io.wifi.starrailexpress.client.gui.screen.NocturnalPauseConsole;

/**
 * Decides which client session caches may be wiped at JOIN / DISCONNECT / game end,
 * and centralizes deterministic UI controller resets across world switches inside the same JVM.
 *
 * <p>Client indexes are independent of the server index. INIT clears the old
 * connection before snapshots arrive; JOIN must preserve those snapshots.
 */
public final class ClientSessionResetPolicy {

    private ClientSessionResetPolicy() {}

    public static void resetInventory() {
        com.habitrain.core.client.gui.SpatialInventoryController.reset();
    }

    public static boolean clearEspCachesOnJoin(boolean integratedHost) {
        return false;
    }

    public static boolean clearEspCachesOnDisconnect(boolean integratedHost) {
        return true;
    }

    public static boolean clearEspCachesOnGameFinished() {
        return true;
    }

    /** Menu permissions, role mirrors and handshake belong to the connection, not a round. */
    public static boolean clearConnectionState(boolean matchFinished) {
        return !matchFinished;
    }

    /** Dedicated clients must restore {@code habitrain_core.json} after a server sync. */
    public static boolean reloadLocalConfigOnDisconnect(boolean integratedHost) {
        return !integratedHost;
    }

    /**
     * Resets transient round UI controllers cleanly without touching server-authoritative state.
     */
    public static void resetRoundControllers(boolean matchFinished) {
        resetInventory();
        RoundWelcomeHudRenderer.clear();
        RoundStartRelayController.reset();
        BlackoutChoreographyController.resetSessionState();
        WrathBoilerHudRenderer.reset();
        WrathBoilerHudRenderer.clearAuditState();
        SpectatorRoleFactionHud.reset();
        DroneFpvHudRenderer.clearAuditState();
        LustRevivalScreen.clearAuditPactPreview();
        NocturnalPauseConsole.clearPauseAuditSeek();
        NocturnalPauseConsole.clearAuditContextOverride();
        if (!matchFinished) {
            GameEndOverlayState.clear();
            OptionVoteState.clear();
            VoteLaunchSession.clear();
            VoteLaunchOverlayState.clear();
            MapResetProgressHud.reset();
            PassengerManifestController.reset();
            com.habitrain.core.client.cache.ClientServerMapConfigSession.clear();
            com.habitrain.core.client.cache.ClientMenuGateAdminSession.clear();
        }
    }
}
