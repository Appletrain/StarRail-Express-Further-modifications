package com.habitrain.core.api.client.input;

import net.minecraft.client.player.Input;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.ToIntFunction;

/** 客户端输入锁按位合并，任意 HUD 静默源均可暂时隐藏游戏层。 */
public final class ClientInputLockApi {

    public static final int LOCK_NONE             = 0;
    public static final int LOCK_MOVEMENT         = 1 << 0;
    public static final int LOCK_JUMP             = 1 << 1;
    public static final int LOCK_FORCE_SNEAK      = 1 << 2;
    public static final int LOCK_CAMERA_ROTATION  = 1 << 3;
    public static final int LOCK_HOTBAR_SWITCH    = 1 << 4;
    public static final int LOCK_ATTACK_AND_USE   = 1 << 5;
    public static final int LOCK_INVENTORY_SCREEN = 1 << 6;
    public static final int LOCK_CHAT_INPUT       = 1 << 7;

    public static final int LOCK_SNEAK            = 1 << 8;
    public static final int FORCE_JUMP            = 1 << 9;

    /** 常用预设组合：完全昏迷/被吞噬状态 */
    public static final int PRESET_INCAPACITATED =
            LOCK_MOVEMENT | LOCK_JUMP | LOCK_CAMERA_ROTATION | LOCK_HOTBAR_SWITCH
                    | LOCK_ATTACK_AND_USE | LOCK_INVENTORY_SCREEN | LOCK_CHAT_INPUT;

    private static final Map<ResourceLocation, ToIntFunction<LocalPlayer>> INPUT_LOCK_PROVIDERS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, BooleanSupplier> HUD_SUPPRESSORS = new ConcurrentHashMap<>();

    /** 标准右下角角色 HUD 避让抬升像素高度（替代 fengliang CoreCompat 反射探测） */
    public static final int BOTTOM_RIGHT_HUD_LIFT_PX = 34;

    public interface MouseButton {
        boolean consume(LocalPlayer player, int button, int action, int modifiers);
    }
    /** Consume one attack press after global input locks. A handled press counts as a successful attack. */
    public interface Attack { boolean consume(LocalPlayer player); }
    public static final Event<Attack> START_ATTACK = EventFactory.createArrayBacked(Attack.class,
            listeners -> player -> {
                for (var listener : listeners) if (listener.consume(player)) return true;
                return false;
            });

    public interface Scroll {
        boolean consume(LocalPlayer player, double horizontal, double vertical);
    }

    /** Gameplay only. Stop at the first consumer so one click cannot activate two abilities. */
    public static final Event<MouseButton> MOUSE_BUTTON = EventFactory.createArrayBacked(MouseButton.class,
            listeners -> (player, button, action, mods) -> {
                for (var listener : listeners) if (listener.consume(player, button, action, mods)) return true;
                return false;
            });
    public static final Event<Scroll> SCROLL = EventFactory.createArrayBacked(Scroll.class,
            listeners -> (player, x, y) -> {
                for (var listener : listeners) if (listener.consume(player, x, y)) return true;
                return false;
            });

    private ClientInputLockApi() {}

    /** 注册动态输入锁提供器（返回当前对 LocalPlayer 生效的 LOCK_* 位掩码按位或结果） */
    public static void registerInputLock(ResourceLocation lockId, ToIntFunction<LocalPlayer> activeMaskEvaluator) {
        Objects.requireNonNull(lockId, "lockId");
        Objects.requireNonNull(activeMaskEvaluator, "activeMaskEvaluator");
        INPUT_LOCK_PROVIDERS.put(lockId, activeMaskEvaluator);
    }

    /** 由 L2 唯一原版输入薄 Adapter 每帧聚合查询 */
    public static int computeActiveLockMask(LocalPlayer player) {
        if (player == null) {
            return LOCK_NONE;
        }
        int combinedMask = LOCK_NONE;
        for (ToIntFunction<LocalPlayer> provider : INPUT_LOCK_PROVIDERS.values()) {
            combinedMask |= provider.applyAsInt(player);
        }
        return combinedMask;
    }

    public static boolean isLocked(LocalPlayer player, int flag) {
        return (computeActiveLockMask(player) & flag) != 0;
    }

    /** 注册全局角色 HUD 静默源（如无人机 FPV 激活、投票开局撕票转场、结算余烬演出） */
    public static void registerHudSuppressor(ResourceLocation suppressorId, BooleanSupplier shouldSuppressHud) {
        Objects.requireNonNull(suppressorId, "suppressorId");
        Objects.requireNonNull(shouldSuppressHud, "shouldSuppressHud");
        HUD_SUPPRESSORS.put(suppressorId, shouldSuppressHud);
    }

    /** 所有上下游角色 HUD 渲染前首行调用：为 true 时一键跳过绘制 */
    public static boolean isGameplayHudSuppressed() {
        for (BooleanSupplier suppressor : HUD_SUPPRESSORS.values()) {
            if (suppressor.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }

    public interface Delay { boolean defer(Runnable action); }
    public interface MouseDelta { double[] transform(double dx, double dy); }
    private static final java.util.List<UnaryOperator<BooleanSupplier>> inventoryFilters = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.List<MouseDelta> movement = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.List<java.util.function.Consumer<Input>> keyboard = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.List<Delay> delays = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void registerInventoryFilter(UnaryOperator<BooleanSupplier> filter) { inventoryFilters.add(filter); }
    public static boolean inventoryClick(BooleanSupplier vanilla) {
        for (var filter : inventoryFilters) vanilla = filter.apply(vanilla);
        return vanilla.getAsBoolean();
    }
    public static void registerDelay(Delay action, MouseDelta look, java.util.function.Consumer<Input> move) {
        delays.add(action);
        movement.add(look);
        keyboard.add(move);
    }
    public static boolean defer(Runnable action) {
        for (var delay : delays) if (delay.defer(action)) return true;
        return false;
    }
    public static void applyMovement(Input input) { for (var move : keyboard) move.accept(input); }
    public static double[] applyLook(double x, double y) {
        double[] result = null;
        for (var look : movement) {
            var changed = look.transform(x, y);
            if (changed != null) {
                result = changed;
                x = changed[0];
                y = changed[1];
            }
        }
        return result;
    }

    /** Null denotes a melee attack. This does not intercept block or entity interactions. */
    private static java.util.function.Predicate<net.minecraft.world.InteractionHand> itemBlocked = hand -> false;
    public static void registerItemBlocker(java.util.function.Predicate<net.minecraft.world.InteractionHand> rule) {
        itemBlocked = itemBlocked.or(rule);
    }
    public static boolean blocksItem(net.minecraft.world.InteractionHand hand) { return itemBlocked.test(hand); }
}
