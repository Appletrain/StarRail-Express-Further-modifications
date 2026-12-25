package com.habitrain.core.api.spi;

import net.minecraft.server.level.ServerPlayer;

/**
 * 服务端菜单门控桥接接口（SPI）。
 *
 * <p>对应实现 {@code config.MenuGateService}（静态方法，故由一个薄适配器
 * {@code config.MenuGateBridgeImpl} 装配）。去掉 {@code api.menu → config}
 * 反向依赖（审核 A2）。
 */
public interface MenuGateBridge {

    /** 门控总开关是否打开（与服务端是否为专用服务器无关）。 */
    default boolean isEnabled() {
        return false;
    }

    /**
     * 名单查询：该玩家是否在允许名单里。
     *
     * <p><b>这不是门禁判定</b>——专用服务器 + 门控关闭时它仍可能返回 {@code false}。
     * 门禁判定请用 {@link #isBlocked(ServerPlayer)}。
     */
    default boolean isAllowed(ServerPlayer player) {
        return false;
    }

    /**
     * 门禁判定：该玩家是否必须被拒绝菜单/配置写入。
     * 非专用服务器、门控关闭、或玩家为 {@code null} → {@code false}。
     */
    default boolean isBlocked(ServerPlayer player) {
        return false;
    }

    /** 背包地图设置独立门控开关是否打开（与服务端是否为专用服务器无关）。 */
    default boolean isMapGateEnabled() {
        return isEnabled();
    }

    /** 有效地图权限名单查询：已在完整白名单或地图独立白名单中。 */
    default boolean isMapAllowed(ServerPlayer player) {
        return isAllowed(player);
    }

    /** 背包地图设置门禁判定：专用服且地图门控开启且未在任一白名单中时返回 {@code true}。 */
    default boolean isMapBlocked(ServerPlayer player) {
        return isBlocked(player);
    }
}
