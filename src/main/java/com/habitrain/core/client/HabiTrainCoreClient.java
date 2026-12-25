package com.habitrain.core.client;

import com.habitrain.core.client.config.ClientVisualPreferences;
import com.habitrain.core.client.role.sre.HabiRoleClientHooks;
import com.habitrain.core.HabiTrainCore;
import com.habitrain.core.client.render.TaskOverlayDrawer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * 哈比列车任务API - 客户端初始化（组装类）。
 * <p>
 * 实例化并注册所有客户端 module，自身不承载业务逻辑：
 * <ul>
 *   <li>{@link NetworkReceiverRegistrar} - S2C 网络接收器注册</li>
 *   <li>{@link ShaderMonitor} - Iris 光影包实时监测</li>
 *   <li>{@link HudRegistrar} - HUD 叠加层与快捷键注册</li>
 *   <li>{@link ClientLifecycleHandler} - JOIN/DISCONNECT/游戏结束/配置保存生命周期</li>
 * </ul>
 * <p>
 * 光影监测状态存放于 {@link ClientStateHolder}。
 */
@Environment(EnvType.CLIENT)
public class HabiTrainCoreClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        io.wifi.starrailexpress.contract.client.ClientUiFeatureFlags.setBuiltinIntroOverlayEnabled(false);
        CorePresentation.register();
        io.wifi.starrailexpress.client.gui.screen.ingame.LimitedInventoryScreen.setScreenFactory(
                com.habitrain.core.client.gui.TicketInventoryScreen::new);
        org.agmas.noellesroles.client.PlayerPaginationHelper.setLayout(
                new com.habitrain.core.client.gui.PlayerSelectionShopLayout());
        com.habitrain.core.client.gui.TicketInventoryLayer.registerPanels();
        // A built-in patch loads above normal mod assets; root assets alone may
        // lose to SRE's own language file in the production resource stack.
        boolean languagePatch = net.fabricmc.fabric.api.resource.ResourceManagerHelper.registerBuiltinResourcePack(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("habitrain_core", "language_fixes"),
                net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("habitrain_core").orElseThrow(),
                net.minecraft.network.chat.Component.literal("HabiTrain Core - Language fixes"),
                net.fabricmc.fabric.api.resource.ResourcePackActivationType.ALWAYS_ENABLED);
        if (!languagePatch) {
            throw new IllegalStateException("HabiTrain Core language compatibility pack is missing");
        }
        com.habitrain.core.config.ConfigManager.getInstance().installClientSession();
        com.habitrain.core.client.config.ClientConfigSubmission.init();
        // 审核 A2/B14：装配客户端侧 SPI（场景渲染运行时 + 菜单门控客户端状态）。
        // 与主入口一致，只在 core 生命周期作用域内生效。
        com.habitrain.core.internal.CoreLifecycleScope.run(() -> {
            com.habitrain.core.api.spi.CoreSpi.installSceneClient(
                    com.habitrain.core.scene.client.SceneRenderRuntime.getInstance());
            com.habitrain.core.api.spi.CoreSpi.installMenuGateClient(
                    com.habitrain.core.client.menu.MenuGateClientBridgeImpl.INSTANCE);
            com.habitrain.core.api.spi.RoleSpi.installClientExtension(
                    com.habitrain.core.role.client.RoleClientExtensionRegistry::new);
            com.habitrain.core.api.spi.RoleSpi.installActionClient(
                    () -> com.habitrain.core.client.role.RoleActionClientSession.INSTANCE);
            com.habitrain.core.api.spi.RoleSpi.installStateClient(
                    () -> com.habitrain.core.client.role.RoleStateClientService.INSTANCE);
            com.habitrain.core.api.spi.RoleSpi.installScreenClient(
                    () -> com.habitrain.core.client.role.RoleScreenDispatcher.INSTANCE);
        });
        com.habitrain.core.client.config.ClientVisualPreferences.load();
        io.wifi.starrailexpress.contract.client.NocturnalDesignTokens.bindLowMotionProvider(ClientVisualPreferences::isLowMotionEnabled);
        // Kick off async 5-stem WAV decode & CPU sprite rasterization early so frame 0 renders immediately
        com.habitrain.core.client.title.HabiBootAudioEngine.getInstance().preloadAsync();
        com.habitrain.core.client.title.HabiKineticAtlas.getInstance().preloadAsync();
        // 结算纪念车票的做旧/燃烧与 MVP 人像着色器
        com.habitrain.core.client.gui.TicketShaders.register();
        com.habitrain.core.client.gui.SpatialInventoryController.register();
        com.habitrain.core.scene.client.SceneShaders.register();
        io.wifi.utils.client.betterrender.OptimizedTextRenderer.setFrameObserver(
                new com.habitrain.core.scene.client.replay.ReplayHudCapture());
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.START.register(
                com.habitrain.core.scene.client.SceneCameraShakeRenderer::apply);
        HabiTrainCore.LOGGER.info("哈比列车任务API 客户端初始化完成");

        // S2C 网络接收器注册
        new NetworkReceiverRegistrar();

        // Iris 光影包实时监测（轮询检测切换）
        ShaderMonitor shaderMonitor = new ShaderMonitor();

        // HUD 叠加层 + 快捷键注册
        new HudRegistrar();
        EliminatedRestPromptState.registerLifecycle();
        SpectatorRoleFactionHud.register();

        // 任务点统一在世界渲染 END 阶段（Iris finalizeLevelRendering 之后）直绘，避免被光影后处理或深度缓冲掩盖。
        TaskOverlayDrawer.registerFinalPass();

        // 移动场景系统：世界渲染与配置器 HUD
        // Match SRE's proven scene-preview pass: the terrain/depth buffer is complete here,
        // while the context matrix still expects an explicit -camera world translation.
        // 场景网格构建的主驱动：每帧一次。必须挂在 render(context) 之后而不是它内部——
        // render 是 synchronized 且在没有活动场景时会提前返回，而预取构建在那种情况下
        // 依然要推进，也不该在渲染期间嵌套进入场景运行时的同步块。
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            com.habitrain.core.scene.client.SceneRenderRuntime.getInstance().render(context);
            com.habitrain.core.scene.client.SceneBuildScheduler.getInstance().pump();
        });
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_TRANSLUCENT.register(
                context -> com.habitrain.core.scene.client.SceneToolSelectionRenderer.getInstance().render(context));
        // 上局结算看板：方块上一层的木质沙盘、同步回放与荣誉屏（自带视锥/距离裁剪与网格生命周期）
        com.habitrain.core.scene.client.replay.ReplayBoardRenderer.init();
        com.habitrain.core.scene.client.SceneToolHud.init();
        com.habitrain.core.client.gui.scene.SceneOriginPlacementController.init();
        com.habitrain.core.scene.client.SceneViewDistanceWarningController.getInstance().init();
        // 分片请求超时判定与退避重试需要一个与帧率无关的固定节奏。
        com.habitrain.core.scene.client.SceneClientTicker.init();
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
                .registerReloadListener(new com.habitrain.core.scene.client.SceneResourceReloadListener());
        com.habitrain.core.scene.client.compat.builtin.BuiltinClientSceneAdapters.registerClient();

        // 投稿职业客户端钩子（替罪羊本能伪装、懒惰沉睡暂停帷幕等）
        HabiRoleClientHooks.init();
        com.habitrain.core.client.tailor.DollTailorClient.init();
        com.habitrain.core.client.idiot.IdiotClient.init();
        com.habitrain.core.client.drone.DroneOperatorClient.init();
        com.habitrain.core.client.role.RoleClientExtensionHooks.init();

        // 角色动作客户端结果 API：注册超时 tick
        com.habitrain.core.client.role.RoleActionClientSession.INSTANCE.registerTick();

        // 苹果星夜·列车乘员档案册（接管已从上游移除的 RoleIntroduceScreen）与双阶段死亡/旁观 Tab 乘员点名舱单
        org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry.register(
                com.habitrain.core.client.gui.AppleRoleArchiveScreen::new);
        org.agmas.noellesroles.client.screen.RoleIntroScreenRegistry.setSuppressDefaultInventoryIntroOverlay(true);
        io.wifi.starrailexpress.client.gui.SleeperModalChrome.setLowMotionSupplier(
                com.habitrain.core.client.config.ClientVisualPreferences::isLowMotionEnabled);
        io.wifi.starrailexpress.client.gui.SleeperModalChrome.setLowMotionToggleHandler(() -> {
            com.habitrain.core.client.config.ClientVisualPreferences.toggleLowMotion();
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.48f, 0.20f));
            }
        });
        // 星夜快车 ESC 乘务暂停中枢 -> L2 哈比列车配置中心（严格遵守专用服务器 MenuAccessGuard 门控契约）
        io.wifi.starrailexpress.client.gui.screen.NocturnalPauseConsole.setConfigCenterPredicate(() -> true);
        io.wifi.starrailexpress.client.gui.screen.NocturnalPauseConsole.setConfigCenterOpener(parent -> {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            if (com.habitrain.core.client.gui.menu.MenuPermissions.canOpenFullModMenu()) {
                mc.setScreen(new com.habitrain.core.client.gui.menu.ConfigMenuScreen(parent));
            } else {
                mc.setScreen(new io.wifi.ConfigCompact.ui.SettingMenuScreen(parent, true));
            }
        });
        com.habitrain.core.client.gui.PassengerManifestController.init();

        // 航线勘察图鉴（MapIntroduceScreen）零耦合档案提供器与请求桥接
        io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen.setSyncRequester(
                com.habitrain.core.client.cache.ClientMapIntroCache::requestSyncIfNeeded);
        io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen.setProfileProvider(mapId -> {
            String customName = com.habitrain.core.client.cache.ClientMapIntroCache.getCustomDisplayName(mapId);
            String desc = com.habitrain.core.client.cache.ClientMapIntroCache.getDescription(mapId);
            java.util.List<String> tags = com.habitrain.core.client.cache.ClientMapIntroCache.getTags(mapId);
            byte[] previewBytes = com.habitrain.core.client.cache.ClientMapIntroCache.getPreviewBytes(mapId);
            com.habitrain.core.client.gui.MapVotePreviewCache.Decoded decoded =
                    com.habitrain.core.client.gui.MapVotePreviewCache.getOrDecode(mapId, previewBytes);
            io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen.PreviewTexture previewTex = decoded != null
                    ? new io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen.PreviewTexture(
                            decoded.texture(), decoded.width(), decoded.height())
                    : null;
            boolean pending = previewTex == null
                    && previewBytes != null && previewBytes.length > 0
                    && com.habitrain.core.client.gui.MapVotePreviewCache.isPending(mapId);
            return new io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen.MapProfileData(
                    (customName == null || customName.isBlank()) ? null : customName,
                    (desc == null || desc.isBlank()) ? null : desc,
                    tags != null ? tags : java.util.List.of(),
                    com.habitrain.core.client.cache.ClientMapIntroCache.getEffectiveMinPlayers(mapId),
                    com.habitrain.core.client.cache.ClientMapIntroCache.getEffectiveMaxPlayers(mapId),
                    previewTex,
                    pending
            );
        });

        // 生命周期事件处理（JOIN / DISCONNECT / 游戏结束 / 配置保存回调）
        new ClientLifecycleHandler(shaderMonitor);
        com.habitrain.core.scene.client.replay.ReplayAudioSelfTest.initIfRequested();
        com.habitrain.core.client.gui.RoleArchiveScreenshotSelfTest.initIfRequested();
        com.habitrain.core.client.gui.PassengerManifestScreenshotSelfTest.initIfRequested();
        com.habitrain.core.client.gui.MapIntroduceScreenshotSelfTest.initIfRequested();
        com.habitrain.core.client.gui.MatchAnimationScreenshotSelfTest.initIfRequested();

        // 注：SREClient.cachedHighLightMap 由 InstinctCacheFixMixin 在 <clinit> 统一替换为 ConcurrentHashMap；
        //     字幕报幕客户端接收由 SRE 原生注册（SREClient）。
    }
}
