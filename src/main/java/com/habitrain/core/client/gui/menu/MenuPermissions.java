package com.habitrain.core.client.gui.menu;

import com.habitrain.core.client.menu.MenuAccessGuard;
import com.habitrain.core.network.ConfigUpdateScope;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** 客户端配置编辑权限助手（替代旧 LiveConfigAccess）。 */
public final class MenuPermissions {
    public static final String PERMISSION_DENIED_KEY = "gui.habitrain_core.menu.permission_denied";

    private MenuPermissions() {}

    public static boolean canEditRemoteConfigs() {
        return canEditRemoteConfigs(ConfigUpdateContext.currentScope());
    }

    public static boolean canEditRemoteConfigs(ConfigUpdateScope scope) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return true;
        if (mc.getConnection() == null) return true;
        if (mc.getSingleplayerServer() != null) return true;
        if (mc.player == null || !mc.player.hasPermissions(2)) return false;
        if (scope == ConfigUpdateScope.FULL_MOD_MENU) {
            return MenuAccessGuard.isScreenAllowed();
        }
        if (scope == ConfigUpdateScope.BACKPACK_MAP_VOTE) {
            return MenuAccessGuard.isMapScreenAllowed() || MenuAccessGuard.isScreenAllowed();
        }
        return true;
    }

    /**
     * 当前客户端玩家是否可从 ESC 控制台 / ModMenu 直接打开完整哈比列车核心控制台
     * （单机、离线标题屏、局域网 OP2，或专用服务器 OP2 且通过 {@link MenuAccessGuard#isScreenAllowed()} 门控）。
     */
    public static boolean canOpenFullModMenu() {
        return canEditRemoteConfigs(ConfigUpdateScope.FULL_MOD_MENU);
    }

    /**
     * 当前客户端玩家是否可查看并操作 Mod Menu 第五项「权限设置」页面：
     * 离线标题屏与单机集成服房主放行；联机/专用服要求 OP3+ 且已通过服务器控制台的整体菜单门控授权。
     */
    public static boolean canAccessPermissionPage() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        if (mc.getConnection() == null) return true;
        if (mc.getSingleplayerServer() != null) return true;
        return mc.player != null && mc.player.hasPermissions(3) && MenuAccessGuard.isScreenAllowed();
    }

    /** SRE 背包中的任务点/轮换受限设置只要求 OP2，不受 Mod Menu 授权名单影响。 */
    public static boolean canAccessTaskSettings() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.player.hasPermissions(2);
    }

    /**
     * SRE 背包中的地图设置（地图轮换/投票/按人数抽图/地图配置）要求 OP2；
     * 专用服务器开启地图门控时需在地图白名单或完整菜单白名单中（或地图门控关闭）。
     */
    public static boolean canAccessMapSettings() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !mc.player.hasPermissions(2)) return false;
        if (mc.getSingleplayerServer() != null) return true;
        return MenuAccessGuard.isMapScreenAllowed() || MenuAccessGuard.isScreenAllowed();
    }

    public static void showDeniedMessage() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.displayClientMessage(
                    Component.translatable("gui.habitrain_core.menu.permission_denied")
                            .withStyle(ChatFormatting.RED),
                    true);
        }
    }
}
