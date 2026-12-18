package com.habitrain.core.client.title;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import java.util.Locale;

public final class WorldEntryScreens {
    private WorldEntryScreens() {}

    public static boolean render(Screen screen, int mouseX, int mouseY) {
        if (!(screen instanceof ConnectScreen || screen instanceof ProgressScreen
                || screen instanceof LevelLoadingScreen || screen instanceof ReceivingLevelScreen)) return false;
        if (!HabiKineticUiController.isKineticLoadingEnabled()) return false;
        Minecraft mc = Minecraft.getInstance();
        HabiWorldEntrySession session = HabiWorldEntrySession.getInstance();
        if (screen instanceof ConnectScreen connect) {
            session.ensureActiveForWorldScreen(mc, "远程服务器", "REMOTE SERVER // LINKING");
            session.reportConnectStatus(connect.status);
        } else if (screen instanceof ProgressScreen progress) {
            if (!session.isActive()) return false;
            if (HabiWorldEntrySession.isWorldSavingMessage(progress.header)) {
                session.abort(mc, false);
                return false;
            }
            session.reportConnectStatus(progress.stage != null ? progress.stage : progress.header);
        } else if (screen instanceof LevelLoadingScreen loading) {
            session.ensureActiveForWorldScreen(mc, "本地世界", "LOCAL WORLD // SPAWN RAIL");
            if (loading.progressListener != null) session.reportChunkGeneration(loading.progressListener);
        } else if (screen instanceof ReceivingLevelScreen receiving) {
            String tag = routeTag(mc);
            session.ensureActiveForWorldScreen(mc, routeName(mc), tag + " // EXPRESS 01");
            session.reportReceivingLevel(receiving.levelReceived != null && receiving.levelReceived.getAsBoolean(), tag);
        }
        HabiKineticUiController.getInstance().renderWorldEntryScreen(mc, mouseX, mouseY);
        if ((screen instanceof LevelLoadingScreen loading && loading.done)
                || (screen instanceof ReceivingLevelScreen && (session.shouldCloseReceivingScreen() || !session.isActive()))) {
            screen.onClose();
        }
        return true;
    }

    public static void abort(ConnectScreen screen) {
        ConnectScreenAbortSync.abort(screen, () -> screen.aborted = true, () -> {
            var future = screen.channelFuture;
            screen.channelFuture = null;
            if (future != null) future.cancel(true);
        }, () -> {
            var connection = screen.connection;
            if (connection != null) connection.disconnect(ConnectScreen.ABORT_CONNECTION);
        }, () -> Minecraft.getInstance().setScreen(screen.parent));
    }

    private static String routeName(Minecraft minecraft) {
        if (minecraft != null) {
            if (minecraft.getCurrentServer() != null && minecraft.getCurrentServer().name != null
                    && !minecraft.getCurrentServer().name.isBlank()) {
                return minecraft.getCurrentServer().name.trim();
            }
            if (minecraft.getSingleplayerServer() != null) {
                return minecraft.getSingleplayerServer().getWorldData().getLevelName();
            }
        }
        return "星夜轨网";
    }

    private static String routeTag(Minecraft minecraft) {
        if (minecraft != null) {
            if (minecraft.getCurrentServer() != null && minecraft.getCurrentServer().name != null) {
                String srv = minecraft.getCurrentServer().name.trim();
                if (!srv.isEmpty() && srv.length() <= 22 && srv.chars().allMatch(c -> c >= 32 && c < 127)) {
                    return srv.toUpperCase(Locale.ROOT);
                }
                return "REMOTE SERVER";
            }
            if (minecraft.getSingleplayerServer() != null) {
                return "LOCAL WORLD";
            }
        }
        return "WORLD TRANSFER";
    }
}
