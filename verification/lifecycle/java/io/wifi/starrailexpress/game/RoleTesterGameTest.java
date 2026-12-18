package io.wifi.starrailexpress.game;

import com.habitrain.core.game.sre.testing.RoleTester;
import com.habitrain.core.game.sre.testing.TestRound;
import com.habitrain.core.network.RoleTesterPackets.Action;
import com.habitrain.core.network.RoleTesterPackets.Request;
import com.habitrain.core.scene.item.HabiAdminItems;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.SREAbilityPlayerComponent;
import io.wifi.starrailexpress.cca.SREGameTimeComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.cca.SREPlayerShopComponent;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class RoleTesterGameTest implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE, batch = "core_role_tester")
    public void soloRound(GameTestHelper helper) {
        var world = helper.getLevel();
        var game = SREGameWorldComponent.KEY.get(world);
        var mode = game.getGameMode();
        var clock = SREGameTimeComponent.KEY.get(world);
        int reset = clock.getResetTime();
        var list = world.getServer().getPlayerList();
        try (var player = new LifecycleGameTest.TestPlayer(world, "tester")) {
            var id = player.getUUID();
            var bag = player.getInventory();
            bag.setItem(0, HabiAdminItems.ROLE_TESTER.getDefaultInstance());
            bag.setItem(3, new ItemStack(Items.EMERALD, 17));
            var pos = player.position();
            RoleTester.handle(player, new Request(Action.START, id, ""));
            helper.assertTrue(!game.isRunning(), "non-OP started a round");
            list.getOps().add(new net.minecraft.server.players.ServerOpListEntry(player.getGameProfile(), 2, false));
            try {
                helper.assertTrue(player.hasPermissions(2), "test player needs OP2");
                com.habitrain.core.config.MenuGateService.add(player.getGameProfile().getName(), id.toString());
                helper.assertTrue(!com.habitrain.core.api.menu.MenuGateApi.isBlocked(player, world.getServer()), "menu blocked");
                RoleTester.handle(player, new Request(Action.START, id, ""));
                helper.assertTrue(game.isRunning() && clock.getTime() == 108000, "start or duration " + game.getGameStatus() + " " + clock.getTime()
                        + " " + com.habitrain.core.game.sre.match.ServerMatchContext.GATE.snapshot() + " lobby="
                        + io.wifi.starrailexpress.SRE.isLobby + " starting=" + GameUtils.isStartingGame);
                helper.assertTrue(!game.getGameMode().enablePlayAreaDetections(), "train bounds active");
                helper.assertTrue(!game.getGameMode().hasSafeTime() && !game.getGameMode().isInOpeningSafeTime(world)
                        && !player.hasEffect(org.agmas.noellesroles.init.ModEffects.SAFE_TIME)
                        && !player.hasEffect(org.agmas.noellesroles.init.ModEffects.SKILL_BANED)
                        && !player.getCooldowns().isOnCooldown(io.wifi.starrailexpress.index.TMMItems.KNIFE),
                        "tester applied opening protections");
                helper.assertTrue(!TestRound.start(world), "duplicate start");
                helper.assertTrue(pos.equals(player.position()) && bag.getItem(3).is(Items.EMERALD)
                        && bag.getItem(3).getCount() == 17 && player.isHolding(HabiAdminItems.ROLE_TESTER), "position or bag");
                game.serverTick();
                helper.assertTrue(game.getGameStatus() == SREGameWorldComponent.GameStatus.ACTIVE, "solo auto win");
                var role = game.getRole(player) == TMMRoles.CIVILIAN ? TMMRoles.KILLER : TMMRoles.CIVILIAN;
                RoleTester.handle(player, new Request(Action.ASSIGN, id, role.identifier().toString()));
                helper.assertTrue(game.getRole(player) == role, "role assignment");
                var shop = SREPlayerShopComponent.KEY.get(player);
                int balance = shop.balance;
                bag.selected = 3;
                RoleTester.handle(player, new Request(Action.COINS, id, ""));
                helper.assertTrue(shop.balance == balance, "tool required");
                bag.selected = 0;
                RoleTester.handle(player, new Request(Action.COINS, id, ""));
                helper.assertTrue(shop.balance == balance + 1000, "coins");
                shop.setPurchaseCooldown(Items.APPLE, 100);
                player.getCooldowns().addCooldown(Items.APPLE, 100);
                var ability = SREAbilityPlayerComponent.KEY.get(player);
                ability.cooldown = 100;
                RoleTester.handle(player, new Request(Action.SHOP, id, ""));
                helper.assertTrue(shop.getPurchaseCooldownRemainingTicks(Items.APPLE) == 0
                        && player.getCooldowns().isOnCooldown(Items.APPLE) && ability.cooldown == 100, "isolated shop reset");
                RoleTester.handle(player, new Request(Action.ALL, id, ""));
                helper.assertTrue(!player.getCooldowns().isOnCooldown(Items.APPLE) && ability.cooldown == 0, "all cooldowns");
                RoleTester.handle(player, new Request(Action.STOP, id, ""));
                helper.assertTrue(!game.isRunning() && pos.equals(player.position()) && player.isHolding(HabiAdminItems.ROLE_TESTER), "stop");
                helper.assertTrue(game.getGameMode() == mode && clock.getResetTime() == reset, "settings leaked");
            } finally {
                if (game.isRunning()) GameUtils.finalizeGame(world);
                com.habitrain.core.config.MenuGateService.removeByUuid(id);
                list.deop(player.getGameProfile());
            }
        }
        helper.succeed();
    }
}
