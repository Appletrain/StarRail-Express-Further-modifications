package com.habitrain.core.api.role.v2.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** 背包交互面板。客户端初始化时按 ID 注册，票夹按顺序和当前玩家状态筛选。 */
public sealed interface RoleInventoryPanelSpec
        permits RoleInventoryPanelSpec.PlayerAvatarGridSpec, RoleInventoryPanelSpec.ActionToolbarSpec {

    ResourceLocation panelId();

    int sortOrder();

    Predicate<LocalPlayer> visibilityPredicate();

    /** 模式 A：40 人自动分页玩家头像选择网格（支持状态角标叠加与点击回调发包） */
    record PlayerAvatarGridSpec(
            ResourceLocation panelId,
            int sortOrder,
            Component headerTitle,
            Predicate<LocalPlayer> visibilityPredicate,
            PlayerCandidateFilter candidateFilter,
            AvatarBadgeRenderer badgeRenderer,
            BiConsumer<LocalPlayer, UUID> onCandidateClicked
    ) implements RoleInventoryPanelSpec {
        public PlayerAvatarGridSpec {
            Objects.requireNonNull(panelId);
            Objects.requireNonNull(headerTitle);
            Objects.requireNonNull(visibilityPredicate);
            Objects.requireNonNull(candidateFilter);
            Objects.requireNonNull(badgeRenderer);
            Objects.requireNonNull(onCandidateClicked);
        }
    }

    /** 模式 B：角色专属动作按钮工具栏（支持动态启停与冷却文案） */
    record ActionToolbarSpec(
            ResourceLocation panelId,
            int sortOrder,
            Predicate<LocalPlayer> visibilityPredicate,
            List<ActionButtonDef> buttons
    ) implements RoleInventoryPanelSpec {
        public ActionToolbarSpec {
            Objects.requireNonNull(panelId);
            Objects.requireNonNull(visibilityPredicate);
            buttons = List.copyOf(buttons);
        }
    }

    @FunctionalInterface
    interface PlayerCandidateFilter {
        boolean test(LocalPlayer self, UUID candidateUuid, boolean candidateAlive);
    }

    @FunctionalInterface
    interface AvatarBadgeRenderer {
        AvatarBadgeRenderer NONE = (g, id, x, y, size) -> {};

        void renderBadge(GuiGraphics graphics, UUID candidateUuid, int avatarX, int avatarY, int avatarSize);
    }

    record ActionButtonDef(
            ResourceLocation buttonId,
            Component label,
            Predicate<LocalPlayer> enabledPredicate,
            Runnable clientClickHandler
    ) {
        public ActionButtonDef {
            Objects.requireNonNull(buttonId);
            Objects.requireNonNull(label);
            Objects.requireNonNull(enabledPredicate);
            Objects.requireNonNull(clientClickHandler);
        }
    }

    /** 客户端面板全局注册中心 */
    /** Optional native widget for panels with separate primary and secondary click behavior. */
    interface AvatarWidgetFactory {
        net.minecraft.client.gui.components.Button create(net.minecraft.client.gui.screens.Screen screen,
                int x, int y, net.minecraft.client.multiplayer.PlayerInfo player);
    }

    interface LiveAvatar {
        void syncCustomSeatState();
    }

    final class Registry {
        private static final Map<ResourceLocation, AvatarWidgetFactory> WIDGETS = new ConcurrentHashMap<>();

        public static void register(PlayerAvatarGridSpec spec, AvatarWidgetFactory factory) {
            Objects.requireNonNull(factory);
            register(spec);
            WIDGETS.put(spec.panelId(), factory);
        }

        public static AvatarWidgetFactory widgetFactory(PlayerAvatarGridSpec spec) {
            return WIDGETS.get(spec.panelId());
        }

        private static final Map<ResourceLocation, RoleInventoryPanelSpec> PANELS = new ConcurrentHashMap<>();

        private Registry() {}

        public static void register(RoleInventoryPanelSpec spec) {
            Objects.requireNonNull(spec, "spec");
            WIDGETS.remove(spec.panelId());
            PANELS.put(spec.panelId(), spec);
        }

        public static List<RoleInventoryPanelSpec> getVisiblePanels(LocalPlayer player) {
            if (player == null) {
                return Collections.emptyList();
            }
            List<RoleInventoryPanelSpec> matched = new ArrayList<>();
            for (RoleInventoryPanelSpec spec : PANELS.values()) {
                if (spec.visibilityPredicate().test(player)) {
                    matched.add(spec);
                }
            }
            matched.sort(Comparator.comparingInt(RoleInventoryPanelSpec::sortOrder)
                    .thenComparing(s -> s.panelId().toString()));
            return matched;
        }
    }
}
