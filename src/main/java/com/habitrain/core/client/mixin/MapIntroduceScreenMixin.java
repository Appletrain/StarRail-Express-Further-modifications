package com.habitrain.core.client.mixin;

import com.habitrain.core.client.cache.ClientMapIntroCache;
import io.wifi.starrailexpress.client.gui.screen.MapIntroduceScreen;
import io.wifi.starrailexpress.network.MapIntroSyncPayload;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 为 {@link MapIntroduceScreen} 提供 {@link ClientMapIntroCache} 本地缓存预填与热更 {@code INTRO_MERGE_MARKER}
 * 增量合并净化。
 *
 * <p>地图自定义中文名、标签胶囊、简介与预览 PNG 纹理已统一通过 L1 原生扩展契约
 * {@link MapIntroduceScreen#setProfileProvider(MapIntroduceScreen.MapProfileProvider)} 零反射提供，
 * 不再覆盖重绘右侧面板，彻底消除双边样式漂移与重复加载提示。</p>
 */
@Mixin(value = MapIntroduceScreen.class)
public abstract class MapIntroduceScreenMixin extends Screen {

    @Shadow(remap = false)
    public abstract boolean hasSyncedMapData();

    @Shadow(remap = false)
    public abstract void updateFromPacket(MapIntroSyncPayload payload);

    protected MapIntroduceScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void habitrain$autoFillAndRequestIntro(CallbackInfo ci) {
        if (ClientMapIntroCache.hasData() && !hasSyncedMapData()) {
            MapIntroSyncPayload cached = ClientMapIntroCache.getLatestPayload();
            if (cached != null) {
                updateFromPacket(cached);
            }
        }
        ClientMapIntroCache.requestSyncIfNeeded();
    }

    @Inject(method = "updateFromPacket", at = @At("HEAD"), cancellable = true, remap = false)
    private void habitrain$syncToCache(MapIntroSyncPayload payload, CallbackInfo ci) {
        if (payload != null) {
            boolean hadMarker = ClientMapIntroCache.hasMergeMarker(payload.maps());
            ClientMapIntroCache.update(payload);
            if (hadMarker) {
                MapIntroSyncPayload sanitized = ClientMapIntroCache.getLatestPayload();
                if (sanitized != null && sanitized != payload) {
                    updateFromPacket(sanitized);
                    ci.cancel();
                }
            }
        }
    }
}
