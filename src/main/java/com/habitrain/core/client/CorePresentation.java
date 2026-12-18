package com.habitrain.core.client;

import com.habitrain.core.client.cache.ClientMapIntroCache;
import com.habitrain.core.client.gui.AppleInventoryPlayerStrip;
import com.habitrain.core.client.gui.InventoryShopLayoutAccess;
import io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen;
import net.minecraft.client.gui.screens.Screen;
import org.agmas.noellesroles.client.RoleScreenHelper;
import org.agmas.noellesroles.client.TaskBlockOverlayRenderer;
import com.habitrain.core.client.render.CustomTaskBlockRenderer;

import com.habitrain.core.scene.client.replay.ReplayForegroundWorld;
import com.habitrain.core.scene.client.replay.ReplayVisualClient;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.UUID;
import com.habitrain.core.api.client.input.ClientInputLockApi;
import com.habitrain.core.client.drone.DroneOperatorClient;
import com.habitrain.core.client.gui.*;
import com.habitrain.core.client.gui.menu.ConfigMenuScreen;
import com.habitrain.core.client.idiot.IdiotVisualScreen;
import com.habitrain.core.client.render.TaskOverlayDrawer;
import com.habitrain.core.client.role.RoleScreen;
import com.habitrain.core.client.tailor.DollTailorClient;
import com.habitrain.core.client.util.TaskTextNormalizer;
import com.habitrain.core.game.sre.role.tailor.TailorDollEntity;
import com.habitrain.core.scene.client.replay.ReplayHistoryScreen;
import io.wifi.starrailexpress.cca.SREPlayerTaskComponent;
import io.wifi.starrailexpress.client.SREClient;
import io.wifi.starrailexpress.client.gui.ClientPresentation;
import io.wifi.starrailexpress.client.gui.RoleAnnouncementTexts.RoleAnnouncementText;
import io.wifi.starrailexpress.content.block.CameraBlock;
import io.wifi.starrailexpress.content.block.SecurityMonitorBlock;
import io.wifi.starrailexpress.content.block.api.TaskInstinctShowableInterface;
import io.wifi.starrailexpress.contract.client.HudVisibilityGate;
import io.wifi.starrailexpress.index.TMMSounds;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.agmas.noellesroles.client.NoellesrolesClient;

import java.util.OptionalInt;

final class CorePresentation implements ClientPresentation {
    static void register() {
        TaskBlockOverlayRenderer.AFTER.register(CustomTaskBlockRenderer::render);
        RoleScreenHelper.installHint((drawer, graphics, point, host) -> {
            if (host instanceof Screen screen) {
                if (InventoryShopLayoutAccess.isStripManagedScreen(screen)) {
                    AppleInventoryPlayerStrip.captureExtraDrawerHint(screen, graphics, sink -> drawer.accept(sink, point));
                    return;
                }
                point.y = InventoryShopLayoutAccess.centerY(screen);
            }
            drawer.accept(graphics, point);
        });
        MapIntroduceScreen.installCache(payload -> {
            if (payload == null) return null;
            boolean merge = ClientMapIntroCache.hasMergeMarker(payload.maps());
            ClientMapIntroCache.update(payload);
            var latest = ClientMapIntroCache.getLatestPayload();
            return merge && latest != null ? latest : payload;
        }, screen -> {
            if (ClientMapIntroCache.hasData() && !screen.hasSyncedMapData()) {
                var cached = ClientMapIntroCache.getLatestPayload();
                if (cached != null) screen.updateFromPacket(cached);
            }
            ClientMapIntroCache.requestSyncIfNeeded();
        });
        ClientPresentation.install(new CorePresentation());
        ClientInputLockApi.registerHudSuppressor(ResourceLocation.fromNamespaceAndPath("habitrain_core", "drone"),
                DroneOperatorClient::isCameraControlledByDrone);
        HudVisibilityGate.register(CorePresentation::suppressed);
        ClientInputLockApi.registerInputLock(ResourceLocation.fromNamespaceAndPath("habitrain_core", "drone"),
                player -> DroneOperatorClient.isPilotingFpv() ? ClientInputLockApi.PRESET_INCAPACITATED : 0);
        ClientInputLockApi.registerInputLock(ResourceLocation.fromNamespaceAndPath("habitrain_core", "doll_tailor"),
                player -> DollTailorClient.casting() ? ClientInputLockApi.LOCK_MOVEMENT | ClientInputLockApi.LOCK_JUMP : 0);
        ClientInputLockApi.registerInputLock(ResourceLocation.fromNamespaceAndPath("habitrain_core", "sloth"),
                player -> com.habitrain.core.game.sre.role.sins.component.SlothComponent.isSleepingSloth(player)
                        ? ClientInputLockApi.LOCK_INVENTORY_SCREEN | ClientInputLockApi.LOCK_CHAT_INPUT : 0);
    }

    static boolean suppressed(HudVisibilityGate.Layer layer) {
        return switch (layer) {
            case HOTBAR, CROSSHAIR, EFFECTS, COINS, SKILLS, INFO_LINES -> ClientInputLockApi.isGameplayHudSuppressed();
            case TIMER -> ClientInputLockApi.isGameplayHudSuppressed() || PassengerManifestController.isManifestOverlayVisible();
            case MOOD, MINIGAME -> ClientInputLockApi.isGameplayHudSuppressed() || PassengerManifestController.shouldYieldTopLeftMoodHud();
            case WELCOME -> true;
            case CHAT -> false;
            case FADE -> RepairModeClientState.isLocalRepairer() || VoteLaunchOverlayState.isBlockingNow()
                    || GameEndOverlayState.isBlockingNow();
            case INTRO_CAMERA -> RepairModeClientState.isLocalRepairer() || VoteLaunchOverlayState.isBlockingNow();
            case AMBIENCE -> RepairModeClientState.isLocalRepairer() || VoteLaunchOverlayState.isAmbientSoundBlockingNow();
            case LOW_SANITY -> false;
            case INSTINCT -> SheriffInstinctPolicy.suppress();
            case LOBBY -> MapResetProgressHud.isOccupyingTop()
                    || TicketInventoryLayer.isOccupyingScreen()
                    || VoteLaunchOverlayState.isActive()
                    || OptionVoteScreen.isOccupyingTopHud()
                    || GameEndTransitionScreen.shouldYieldLobbyTopHud()
                    || RoleScreen.isOccupyingTopHud()
                    || LustRevivalScreen.isOccupyingTopHud()
                    || IdiotVisualScreen.isOccupyingTopHud()
                    || ConfigMenuScreen.isOccupyingTopHud()
                    || ReplayHistoryScreen.isOccupyingTopHud();
        };
    }

    @Override
    public void clearWelcome() {
        RoundWelcomeAudio.stop();
        RoundWelcomeHudRenderer.clear();
    }

    @Override public void startWelcome(RoleAnnouncementText role) { RoundWelcomeHudRenderer.onUpstreamStartWelcome(role); }
    @Override public void tickWelcome() { RoundWelcomeHudRenderer.afterUpstreamTick(); }
    @Override public void showWelcome(RoleAnnouncementText role) { RoundWelcomeHudRenderer.setAnnouncedRole(role); }

    @Override
    public boolean allowSound(SoundEvent sound, Level level, RoleAnnouncementText role) {
        if ((sound == TMMSounds.UI_PIANO_WIN || sound == TMMSounds.UI_PIANO_LOSE)
                && Minecraft.getInstance().screen instanceof GameEndTransitionScreen transition
                && transition.hasSettlementAudio()) return false;
        return RoundWelcomeAudio.allowOriginal(sound, level, role);
    }

    @Override
    public Component taskLabel(SREPlayerTaskComponent.TrainTask task, Component original) {
        var game = SREClient.gameComponent;
        var player = Minecraft.getInstance().player;
        var role = game == null || player == null ? null : game.getRole(player);
        boolean killer = SREClient.isKiller() && (role == null || !role.isVigilanteTeam());
        return TaskTextNormalizer.composeHudTaskLine(killer, task);
    }

    @Override
    public OptionalInt highlight(Entity target, boolean cached) {
        if (cached && ReplayForegroundWorld.rendering()) return ReplayForegroundWorld.outline(target);
        if (!cached && DollTailorClient.resolving()) return null;
        if (DollTailorClient.hidden(target)) return OptionalInt.empty();
        return target instanceof TailorDollEntity doll ? DollTailorClient.highlight(doll) : null;
    }

    @Override
    public void recordHighlight(Entity target, OptionalInt color) {
        if (!ReplayForegroundWorld.rendering()) ReplayVisualClient.saw(target, color);
    }

    @Override
    public boolean looseEndPenalty(boolean original) {
        return ReplayForegroundWorld.rendering() ? ReplayForegroundWorld.looseEnd() : original;
    }

    @Override
    public PlayerInfo replaySkin(UUID id) {
        return ReplayForegroundWorld.rendering() ? ReplayForegroundWorld.bodySkin(id) : null;
    }

    @Override
    public void beginTaskOverlay() {
        if (InstinctColorHelper.isDirty()) InstinctColorHelper.rebuildOverrides();
    }

    @Override
    public boolean drawTaskOverlay(WorldRenderContext context, BlockPos pos, int argb, float alpha) {
        var color = new java.awt.Color(argb, true);
        Integer type = NoellesrolesClient.taskBlocks.get(pos);
        if (type != null) {
            var world = context.world();
            var block = world == null ? null : world.getBlockState(pos).getBlock();
            if (block != null && !SREClient.isPlayerSpectatingOrCreative()
                    && (block instanceof SecurityMonitorBlock || block instanceof CameraBlock || type == 11)) return true;
            if (!(block instanceof TaskInstinctShowableInterface)) {
                color = InstinctColorHelper.getOverrideColors().getOrDefault(type, color);
            }
        }
        return TaskOverlayDrawer.queueUpstreamOverlay(context, pos, color, alpha, TaskOverlayDrawer.DEFAULT_LINE_WIDTH);
    }
}
