package com.habitrain.core.game.sre.role.sins;

import io.wifi.starrailexpress.content.item.api.SREItemProperties;
import io.wifi.starrailexpress.index.TMMItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.agmas.noellesroles.init.ModItems;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Keeps death-drop weapons available to Envy without consuming the victim's normal drops. */
public final class EnvyDeathLoot implements io.wifi.starrailexpress.api.GameMode.DeathScope {
    private static final ThreadLocal<Snapshot> CURRENT = new ThreadLocal<>();

    public EnvyDeathLoot() {}

    public static boolean preservesDrop(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(TMMItems.REVOLVER)
                || stack.is(ModItems.SCARLET_PERCEPTION_SWORD)
                || stack.is(TMMItems.NUNCHUCK)
                || stack.is(ModItems.BATON)
                || stack.is(TMMItems.SNIPER_RIFLE)
                || stack.is(Items.TRIDENT)
                || stack.is(Items.BOW)
                || stack.is(Items.CROSSBOW)
                || stack.is(TMMItems.DERRINGER)
                || stack.is(ModItems.BANDIT_REVOLVER)
                || stack.getItem() instanceof SREItemProperties.DropRevolverWhenDead
                || stack.getItem() instanceof SREItemProperties.DropWhenDead;
    }

    /** No reward is granted here: only the confirmed-kill hook may consume this snapshot. */
    @Override
    public void enter(Player victim, boolean forced) {
        List<ItemStack> weapons = new ArrayList<>();
        ItemStack pouch = ItemStack.EMPTY;
        int pouchSlot = -1;
        if (victim instanceof ServerPlayer dead) {
            for (int slot = 0; slot < dead.getInventory().getContainerSize(); slot++) {
                ItemStack stack = dead.getInventory().getItem(slot);
                if (preservesDrop(stack)) weapons.add(stack.copyWithCount(1));
                if (pouch.isEmpty()
                        && com.habitrain.core.game.sre.role.sins.item.GreedPouchItem.isBoundPouchOf(dead, stack)) {
                    pouch = stack.copy();
                    pouchSlot = slot;
                }
            }
        }
        CURRENT.set(new Snapshot(victim, weapons, pouch, pouchSlot, CURRENT.get()));
    }

    @Override
    public void exit() {
        Snapshot current = CURRENT.get();
        try {
            if (current.victim instanceof ServerPlayer dead && !current.pouch.isEmpty()) {
                com.habitrain.core.game.sre.role.sins.component.GreedComponent
                        .ensureSingleBoundPouch(dead, current.pouch, current.pouchSlot);
            }
        } finally {
            if (current.previous == null) CURRENT.remove();
            else CURRENT.set(current.previous);
        }
    }

    public static @Nullable List<ItemStack> weaponsFor(ServerPlayer victim) {
        Snapshot snapshot = CURRENT.get();
        return snapshot != null && snapshot.victim == victim
                ? snapshot.weapons : null;
    }

    private record Snapshot(Player victim, List<ItemStack> weapons, ItemStack pouch, int pouchSlot, Snapshot previous) {}
}
