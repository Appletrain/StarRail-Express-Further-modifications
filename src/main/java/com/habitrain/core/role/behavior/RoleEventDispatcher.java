package com.habitrain.core.role.behavior;

import com.habitrain.core.role.extension.RoleWinHookSupport;

import com.habitrain.core.api.role.v3.RoleKey;
import com.habitrain.core.api.role.v3.RoleSnapshotId;
import com.habitrain.core.role.snapshot.RoleSnapshotManager;
import com.habitrain.core.api.role.v3.behavior.Decision;
import com.habitrain.core.api.role.v3.behavior.RoleCombatHooks;
import com.habitrain.core.api.role.v3.behavior.RoleHookContext;
import com.habitrain.core.api.role.v3.behavior.RoleInteractionHooks;
import com.habitrain.core.api.role.v3.behavior.RoleLifecycleHooks;
import com.habitrain.core.api.role.v3.behavior.RoleMeetingHooks;
import com.habitrain.core.api.role.v3.behavior.RoleScope;
import com.habitrain.core.api.role.v3.behavior.RoleShopHooks;
import com.habitrain.core.api.role.v3.behavior.RoleTaskHooks;
import com.habitrain.core.api.role.v3.behavior.RoleTickHooks;
import com.habitrain.core.api.role.v3.behavior.RoleWinHooks;
import com.habitrain.core.api.role.v3.behavior.WinOutcome;
import com.habitrain.core.api.role.v3.behavior.WinPatch;
import com.habitrain.core.api.role.v3.behavior.WinPatchOp;
import com.habitrain.core.api.role.v3.state.ResetCause;
import com.habitrain.core.api.role.v3.state.RoleStateApi;
import io.wifi.starrailexpress.api.SRERole;
import io.wifi.starrailexpress.api.TMMRoles;
import io.wifi.starrailexpress.cca.SREGameRoundEndComponent;
import io.wifi.starrailexpress.cca.SREGameWorldComponent;
import io.wifi.starrailexpress.content.entity.PlayerBodyEntity;
import io.wifi.starrailexpress.event.AllowGameEnd;
import io.wifi.starrailexpress.event.AfterShieldAllowPlayerDeath;
import io.wifi.starrailexpress.event.AfterShieldAllowPlayerDeathWithKiller;
import io.wifi.starrailexpress.event.AllowPlayerPunching;
import io.wifi.starrailexpress.event.OnPlayerKilledPlayerIdentifier;
import io.wifi.starrailexpress.event.OnShieldBroken;
import io.wifi.starrailexpress.event.ShouldGiveKillerBalance;
import io.wifi.starrailexpress.util.TrueFalseResult;
import io.wifi.starrailexpress.event.AllowPlayerDeath;
import io.wifi.starrailexpress.event.AllowPlayerDeathWithKiller;
import io.wifi.starrailexpress.event.MeetingEndEvent;
import io.wifi.starrailexpress.event.MeetingStartEvent;
import io.wifi.starrailexpress.event.MeetingVoteOutEvent;
import io.wifi.starrailexpress.event.OnDeathWithBody;
import io.wifi.starrailexpress.event.OnGameEnd;
import io.wifi.starrailexpress.event.OnGameStarted;
import io.wifi.starrailexpress.event.OnGameTrueStarted;
import io.wifi.starrailexpress.event.OnPlayerDeath;
import io.wifi.starrailexpress.event.OnPlayerDeathWithKiller;
import io.wifi.starrailexpress.game.GameUtils;
import io.wifi.starrailexpress.util.ShopEntry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import org.agmas.harpymodloader.events.ModdedRoleAssigned;
import org.agmas.harpymodloader.events.OnGamePlayerRolesConfirm;
import org.agmas.noellesroles.utils.RoleUtils;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Central managed event dispatcher for the v3 role platform.
 *
 * <p>Core registers exactly one global listener per SRE/Fabric event; each
 * listener resolves the relevant player's current role and dispatches to that
 * role's managed {@link ManagedHookEntry}s. Providers never add permanent
 * listeners to the global bus.
 *
 * <p>Entries are ordered per {@code (role, hookType)} (fix-doc §8.1) and never
 * merged across providers, so two providers hooking the same category for the
 * same role both execute in stable order. Broadcast hooks are gated by their
 * registered {@link RoleScope} against the frozen round snapshot (fix-doc §9.2):
 * a role with no active holder / not in the round does not run restricted hooks.
 * Each {@code (role, hookType, provider, entry)} slot has its own circuit breaker,
 * cleared when the snapshot changes (fix-doc §9.4).
 */
public final class RoleEventDispatcher {

    public static final RoleEventDispatcher INSTANCE = new RoleEventDispatcher();
    private static final Logger LOGGER = LoggerFactory.getLogger("RoleEventDispatcher");
    private static final int CIRCUIT_THRESHOLD = 5;
    /** Default per-hook budget (2 ms). Over-budget is recorded; it does not trip the breaker. */
    public static final long DEFAULT_BUDGET_NANOS = 2_000_000L;

    private final RoleHookRegistry registry = RoleHookRegistry.INSTANCE;
    private final java.util.concurrent.atomic.AtomicLong circuitEpoch = new java.util.concurrent.atomic.AtomicLong(1L);
    private volatile boolean listenersRegistered;
    private volatile Supplier<RoleSnapshotId> snapshotProvider = () -> new RoleSnapshotId(0);
    private volatile HookGates hookGates = RoleScopeEvaluator.LENIENT;
    private volatile RoleSnapshotId lastSeenSnapshot;
    private java.util.function.Function<Player, CurrentRoleLookup> roleLookup = RoleEventDispatcher::lookupCurrentRole;

    private RoleEventDispatcher() {}

    /** Overrides the snapshot source (used by core at runtime; defaults to a no-op for tests). */
    public void setSnapshotProvider(Supplier<RoleSnapshotId> provider) {
        this.snapshotProvider = provider;
    }

    /** Overrides the scope gate (core binds a snapshot-backed one at runtime). */
    public void setHookGates(@Nullable HookGates gates) {
        this.hookGates = gates == null ? RoleScopeEvaluator.LENIENT : gates;
    }

    // ------------------------------------------------------------------
    // Dispatch methods (testable: take the role directly)
    // ------------------------------------------------------------------

    @FunctionalInterface
    private interface ParticipantConsumer {
        void accept(ManagedHookEntry entry, RoleHookContext ctx);
    }

    @FunctionalInterface
    private interface ParticipantDecisionFn {
        Decision apply(ManagedHookEntry entry, RoleHookContext ctx);
    }

    @FunctionalInterface
    private interface ParticipantInteractionFn {
        InteractionResult apply(ManagedHookEntry entry, RoleHookContext ctx);
    }

    @FunctionalInterface
    private interface BroadcastConsumer {
        void accept(ManagedHookEntry entry, RoleHookContext ctx);
    }

    private void forEachParticipant(HookType type, String hookName, @Nullable RoleKey eventRole,
                                    @Nullable ServerPlayer eventPlayer, @Nullable ServerPlayer killer,
                                    @Nullable ServerPlayer victim, @Nullable Entity target,
                                    ParticipantConsumer fn) {
        List<ScopedEntry> entries = participantEntries(type, eventRole, eventPlayer, killer, victim, target);
        if (entries.isEmpty()) return;
        ServerPlayer targetPlayer = target instanceof ServerPlayer sp ? sp : null;
        for (ScopedEntry selected : entries) {
            ManagedHookEntry e = selected.entry();
            if (!isEnabled(e)) continue;
            RoleHookContext ctx = ctxCombat(e.role(), selected.holder(), killer, victim, targetPlayer);
            invoke(e, hookName, () -> fn.accept(e, ctx));
        }
    }

    private Decision foldParticipantDecision(HookType type, String hookName, Decision fallback,
                                             @Nullable RoleKey eventRole, @Nullable ServerPlayer eventPlayer,
                                             @Nullable ServerPlayer killer, @Nullable ServerPlayer victim,
                                             @Nullable Entity target, ParticipantDecisionFn fn) {
        List<ScopedEntry> entries = participantEntries(type, eventRole, eventPlayer, killer, victim, target);
        if (entries.isEmpty()) return Decision.PASS;
        ServerPlayer targetPlayer = target instanceof ServerPlayer sp ? sp : null;
        Decision acc = Decision.PASS;
        for (ScopedEntry selected : entries) {
            ManagedHookEntry e = selected.entry();
            if (!isEnabled(e)) continue;
            RoleHookContext ctx = ctxCombat(e.role(), selected.holder(), killer, victim, targetPlayer);
            acc = Decision.merge(acc, invokeDecision(e, hookName, () -> fn.apply(e, ctx), fallback));
        }
        return acc;
    }

    private InteractionResult firstParticipantInteraction(HookType type, String hookName,
                                                          @Nullable RoleKey eventRole, @Nullable ServerPlayer eventPlayer,
                                                          @Nullable Entity target, ParticipantInteractionFn fn) {
        List<ScopedEntry> entries = participantEntries(type, eventRole, eventPlayer, null, null, target);
        if (entries.isEmpty()) return InteractionResult.PASS;
        ServerPlayer targetPlayer = target instanceof ServerPlayer sp ? sp : null;
        for (ScopedEntry selected : entries) {
            ManagedHookEntry e = selected.entry();
            if (!isEnabled(e)) continue;
            RoleHookContext ctx = ctxCombat(e.role(), selected.holder(), null, null, targetPlayer);
            InteractionResult next = invokeResult(e, hookName, () -> fn.apply(e, ctx), InteractionResult.PASS);
            if (next != InteractionResult.PASS) return next;
        }
        return InteractionResult.PASS;
    }

    private void forEachBroadcast(List<ManagedHookEntry> entries, String hookName, @Nullable ServerLevel level,
                                  BroadcastConsumer fn) {
        if (entries.isEmpty()) return;
        for (ManagedHookEntry e : entries) {
            if (!inScope(e, level)) continue;
            RoleHookContext ctx = ctxBroadcast(e, level);
            invoke(e, hookName, () -> fn.accept(e, ctx));
        }
    }

    /** Dispatches a death-gate decision; {@code DENY} prevents the death. */
    public Decision dispatchAllowDeath(RoleKey role, @Nullable ServerPlayer player,
                                       ResourceLocation deathReason) {
        return foldParticipantDecision(HookType.COMBAT_ALLOW_DEATH, "allowDeath", Decision.DENY,
                role, player, null, player, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).allowDeath(player, deathReason, ctx));
    }

    public void dispatchShieldBroken(RoleKey role, ServerPlayer victim, @Nullable ServerPlayer killer) {
        forEachParticipant(HookType.COMBAT_SHIELD_BROKEN, "onShieldBroken", role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onShieldBroken(victim, killer, ctx));
    }

    public Decision dispatchAfterShieldDeath(RoleKey role, ServerPlayer victim, ResourceLocation reason) {
        return foldParticipantDecision(HookType.COMBAT_AFTER_SHIELD_DEATH, "afterShieldAllowDeath", Decision.DENY,
                role, victim, null, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).afterShieldAllowDeath(victim, reason, ctx));
    }

    public Decision dispatchAfterShieldDeathByKiller(RoleKey role, ServerPlayer victim,
                                                      @Nullable ServerPlayer killer, ResourceLocation reason) {
        return foldParticipantDecision(HookType.COMBAT_AFTER_SHIELD_BY_KILLER, "afterShieldAllowDeathByKiller",
                Decision.DENY, role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).afterShieldAllowDeathByKiller(victim, killer, reason, ctx));
    }

    public void dispatchDeathByKiller(RoleKey role, ServerPlayer victim, @Nullable ServerPlayer killer,
                                      ResourceLocation reason) {
        forEachParticipant(HookType.COMBAT_DEATH_BY_KILLER, "onDeathByKiller", role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onDeathByKiller(victim, killer, reason, ctx));
    }

    public void dispatchKillAttributed(RoleKey role, ServerPlayer victim, ServerPlayer killer, ResourceLocation reason) {
        forEachParticipant(HookType.COMBAT_KILL_ATTRIBUTED, "onKillAttributed", role, killer, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onKillAttributed(victim, killer, reason, ctx));
    }

    public Decision dispatchAllowPunching(RoleKey role, ServerPlayer player) {
        return foldParticipantDecision(HookType.COMBAT_ALLOW_PUNCHING, "allowPunching", Decision.PASS,
                role, player, null, null, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).allowPunching(player, ctx));
    }

    public Decision dispatchKillerReward(RoleKey role, ServerPlayer victim, @Nullable ServerPlayer killer,
                                         ResourceLocation reason) {
        return foldParticipantDecision(HookType.COMBAT_KILLER_REWARD, "killerReward", Decision.PASS,
                role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).killerReward(victim, killer, reason, ctx));
    }

    /** Dispatches a death notification. */
    public void dispatchOnDeath(RoleKey role, @Nullable ServerPlayer player,
                                ResourceLocation deathReason) {
        forEachParticipant(HookType.COMBAT_ON_DEATH, "onDeath", role, player, null, player, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onDeath(player, deathReason, ctx));
    }

    /** Dispatches a kill notification for the killer's role after death is confirmed. */
    public void dispatchOnKill(RoleKey role, @Nullable ServerPlayer victim,
                               @Nullable ServerPlayer killer,
                               @Nullable ResourceLocation deathReason) {
        forEachParticipant(HookType.COMBAT_ON_KILL, "onKill", role, killer, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onKill(victim, killer, deathReason, ctx));
    }

    /** Dispatches a killer-present death-gate for the victim's role; {@code DENY} prevents death. */
    public Decision dispatchAllowDeathByKiller(RoleKey role, @Nullable ServerPlayer victim,
                                               @Nullable ServerPlayer killer,
                                               ResourceLocation deathReason) {
        return foldParticipantDecision(HookType.COMBAT_ALLOW_DEATH_BY_KILLER, "allowDeathByKiller", Decision.DENY,
                role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).allowDeathByKiller(victim, killer, deathReason, ctx));
    }

    /** Dispatches a killer-side death gate after the victim-side gate; {@code DENY} prevents death. */
    public Decision dispatchAllowKillByKiller(RoleKey role, @Nullable ServerPlayer victim,
                                              @Nullable ServerPlayer killer,
                                              ResourceLocation deathReason) {
        return foldParticipantDecision(HookType.COMBAT_ALLOW_KILL_BY_KILLER, "allowKillByKiller", Decision.DENY,
                role, killer, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).allowKillByKiller(victim, killer, deathReason, ctx));
    }

    /** Broadcasts a death to every in-scope combat hook's {@code onAnyDeath}. */
    public void dispatchOnAnyDeath(@Nullable ServerPlayer dead, ResourceLocation deathReason) {
        List<ManagedHookEntry> all = registry.allEntries(HookType.COMBAT_ON_ANY_DEATH);
        if (all.isEmpty()) return;
        ServerLevel level = levelOf(dead);
        RoleKey deadRole = null;
        boolean deadRoleResolved = false;
        for (ManagedHookEntry e : all) {
            if (!isEnabled(e)) continue;
            if (e.scope() == RoleScope.VICTIM) {
                if (!deadRoleResolved) {
                    deadRole = currentRole(dead);
                    deadRoleResolved = true;
                }
                if (!e.role().equals(deadRole)) continue;
            } else if (!inScope(e, level)) {
                continue;
            }
            if ((e.scope() == RoleScope.HOLDER || e.scope() == RoleScope.ANY_ACTIVE_HOLDER)
                    && hookGates instanceof RuntimeHookGates rtg && level != null) {
                List<ServerPlayer> allHolders = rtg.holders(e.role(), level);
                if (!allHolders.isEmpty()) {
                    for (ServerPlayer h : allHolders) {
                        RoleHookContext ctx = ctxCombat(e.role(), h, null, dead, null);
                        invoke(e, "onAnyDeath",
                                () -> ((RoleCombatHooks) e.callback()).onAnyDeath(dead, deathReason, ctx));
                    }
                    continue;
                }
            }
            RoleHookContext ctx = ctxCombat(e.role(), e.scope() == RoleScope.VICTIM ? dead : scopedHolder(e, level), null, dead, null);
            invoke(e, "onAnyDeath",
                    () -> ((RoleCombatHooks) e.callback()).onAnyDeath(dead, deathReason, ctx));
        }
    }

    /** Dispatches a corpse notification to the role observing the body (victim or killer). */
    public void dispatchOnDeathWithBody(RoleKey role, @Nullable ServerPlayer victim,
                                        @Nullable ServerPlayer killer,
                                        ResourceLocation deathReason,
                                        @Nullable PlayerBodyEntity body) {
        forEachParticipant(HookType.COMBAT_ON_DEATH_WITH_BODY, "onDeathWithBody", role, victim, killer, victim, null,
                (e, ctx) -> ((RoleCombatHooks) e.callback()).onDeathWithBody(victim, killer, deathReason, body, ctx));
    }

    /** Dispatches an item-use interaction; first non-{@code PASS} wins. */
    public InteractionResult dispatchUseItem(RoleKey role, @Nullable ServerPlayer player,
                                             ItemStack stack, InteractionHand hand) {
        return firstParticipantInteraction(HookType.INTERACTION_USE_ITEM, "useItem", role, player, null,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).useItem(player, stack, hand, ctx));
    }

    /** Dispatches an entity-use interaction (audit P1-5); first non-{@code PASS} wins. */
    public InteractionResult dispatchUseEntity(RoleKey role, @Nullable ServerPlayer player,
                                               Entity target, InteractionHand hand) {
        return firstParticipantInteraction(HookType.INTERACTION_USE_ENTITY, "useEntity", role, player, target,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).useEntity(player, target, hand, ctx));
    }

    /** Dispatches a block-use interaction (audit P1-5); first non-{@code PASS} wins. */
    public InteractionResult dispatchUseBlock(RoleKey role, @Nullable ServerPlayer player,
                                              BlockHitResult hit, InteractionHand hand) {
        return firstParticipantInteraction(HookType.INTERACTION_USE_BLOCK, "useBlock", role, player, null,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).useBlock(player, hit, hand, ctx));
    }

    /** Dispatches an entity-attack interaction (audit P0-3); first non-{@code PASS} wins. */
    public InteractionResult dispatchAttackEntity(RoleKey role, @Nullable ServerPlayer player,
                                                  Entity target, InteractionHand hand) {
        return firstParticipantInteraction(HookType.INTERACTION_ATTACK_ENTITY, "attackEntity", role, player, target,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).attackEntity(player, target, hand, ctx));
    }

    /** Dispatches a block-attack interaction (audit P0-3). */
    public InteractionResult dispatchAttackBlock(RoleKey role, @Nullable ServerPlayer player,
                                                 BlockPos pos, InteractionHand hand) {
        return firstParticipantInteraction(HookType.INTERACTION_ATTACK_BLOCK, "attackBlock", role, player, null,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).attackBlock(player, pos, hand, ctx));
    }

    /** Dispatches a block-break notification for the breaker's role (audit P0-3). */
    public void dispatchBreakBlock(RoleKey role, @Nullable ServerPlayer player, BlockPos pos) {
        forEachParticipant(HookType.INTERACTION_BLOCK_BREAK, "breakBlock", role, player, null, null, null,
                (e, ctx) -> ((RoleInteractionHooks) e.callback()).breakBlock(player, pos, ctx));
    }

    /** Dispatches a buy-gate decision for the buyer's role; {@code DENY} cancels purchase. */
    public Decision dispatchAllowBuy(RoleKey role, @Nullable ServerPlayer buyer,
                                     @Nullable ShopEntry entry, int index, int price) {
        return foldParticipantDecision(HookType.SHOP_ALLOW_BUY, "allowBuy", Decision.PASS,
                role, buyer, null, null, null,
                (e, ctx) -> ((RoleShopHooks) e.callback()).allowBuy(buyer, entry, index, price, ctx));
    }

    /** Dispatches a successful-buy notification for the buyer's role. */
    public void dispatchOnBuy(RoleKey role, @Nullable ServerPlayer buyer,
                              @Nullable ShopEntry entry, int index, int price) {
        forEachParticipant(HookType.SHOP_ON_BUY, "onBuy", role, buyer, null, null, null,
                (e, ctx) -> ((RoleShopHooks) e.callback()).onBuy(buyer, entry, index, price, ctx));
    }

    /** Broadcasts a successful buy to every in-scope shop hook's {@code onAnyBuy}. */
    public void dispatchOnAnyBuy(@Nullable ServerPlayer buyer, @Nullable ShopEntry entry,
                                 int index, int price) {
        forEachBroadcast(registry.allEntries(HookType.SHOP_ON_ANY_BUY), "onAnyBuy", levelOf(buyer),
                (e, ctx) -> ((RoleShopHooks) e.callback()).onAnyBuy(buyer, entry, index, price, ctx));
    }

    /** Runtime entry used by the shop mixin. */
    public Decision gateBuy(@Nullable Player buyer, @Nullable ShopEntry entry, int index, int price) {
        if (registry.allEntries(HookType.SHOP_ALLOW_BUY).isEmpty()) return Decision.PASS;
        return dispatchAllowBuy(currentRole(buyer), asServer(buyer), entry, index, price);
    }

    /** Runtime entry used by the shop mixin after a successful debit. */
    public void notifyBuy(@Nullable Player buyer, @Nullable ShopEntry entry, int index, int price) {
        boolean hasOwn = !registry.allEntries(HookType.SHOP_ON_BUY).isEmpty();
        boolean hasAny = !registry.allEntries(HookType.SHOP_ON_ANY_BUY).isEmpty();
        if (!hasOwn && !hasAny) return;
        ServerPlayer serverBuyer = asServer(buyer);
        if (hasOwn) dispatchOnBuy(currentRole(buyer), serverBuyer, entry, index, price);
        if (hasAny) dispatchOnAnyBuy(serverBuyer, entry, index, price);
    }

    /** Dispatches a finish-quest notification for the holder's role. */
    public void dispatchOnFinishQuest(RoleKey role, @Nullable ServerPlayer player,
                                      @Nullable String quest, int taskStreak, boolean parallel) {
        forEachParticipant(HookType.TASK_ON_FINISH_QUEST, "onFinishQuest", role, player, null, null, null,
                (e, ctx) -> ((RoleTaskHooks) e.callback()).onFinishQuest(player, quest, taskStreak, parallel, ctx));
    }

    /** Runtime entry used by the finish-quest mixin. */
    public void notifyFinishQuest(@Nullable Player player, @Nullable String quest,
                                  int taskStreak, boolean parallel) {
        if (registry.allEntries(HookType.TASK_ON_FINISH_QUEST).isEmpty()) return;
        dispatchOnFinishQuest(currentRole(player), asServer(player), quest, taskStreak, parallel);
    }

    /** Broadcasts a meeting-start notification to every in-scope role. */
    public void dispatchOnMeetingStart(@Nullable ServerLevel level, @Nullable ServerPlayer reporter) {
        forEachBroadcast(registry.allEntries(HookType.MEETING_ON_START), "onMeetingStart", level,
                (e, ctx) -> ((RoleMeetingHooks) e.callback()).onMeetingStart(level, reporter, ctx));
    }

    /** Broadcasts a meeting-end notification to every in-scope role. */
    public void dispatchOnMeetingEnd(@Nullable ServerLevel level) {
        forEachBroadcast(registry.allEntries(HookType.MEETING_ON_END), "onMeetingEnd", level,
                (e, ctx) -> ((RoleMeetingHooks) e.callback()).onMeetingEnd(level, ctx));
    }

    /** Dispatches a vote-out gate for the voted player's role; {@code DENY} blocks ejection. */
    public Decision dispatchAllowVoteOut(RoleKey role, @Nullable ServerPlayer voted) {
        return foldParticipantDecision(HookType.MEETING_ALLOW_VOTE_OUT, "allowVoteOut", Decision.DENY,
                role, voted, null, voted, voted,
                (e, ctx) -> ((RoleMeetingHooks) e.callback()).allowVoteOut(voted, ctx));
    }

    /**
     * Folds {@code allowGameEnd} across every in-scope win entry.
     * {@link Decision#DENY} wins.
     */
    public Decision dispatchAllowGameEnd(@Nullable ServerLevel level, @Nullable String proposed,
                                         boolean loose) {
        Decision acc = Decision.PASS;
        for (ManagedHookEntry e : registry.allEntries(HookType.WIN_ALLOW_GAME_END)) {
            if (!inScope(e, level)) {
                continue;
            }
            RoleHookContext ctx = ctxWin(e.role(), level, proposed, loose, null, scopedHolder(e, level));
            Decision next = invokeDecision(e, "allowGameEnd",
                    () -> ((RoleWinHooks) e.callback()).allowGameEnd(level, proposed, loose, ctx),
                    Decision.DENY);
            acc = Decision.merge(acc, next);
        }
        return acc;
    }

    /**
     * Folds {@code evaluateWin} across every in-scope win entry.
     * Declare/replace overwrite; add/remove mutate.
     */
    public WinPatch dispatchEvaluateWin(@Nullable ServerLevel level, @Nullable String proposed,
                                        boolean loose) {
        WinPatch acc = WinPatch.noChange();
        for (ManagedHookEntry e : registry.allEntries(HookType.WIN_EVALUATE_WIN)) {
            if (!inScope(e, level)) {
                continue;
            }
            RoleHookContext ctx = ctxWin(e.role(), level, proposed, loose, null, scopedHolder(e, level));
            WinPatch next = invokeResult(e, "evaluateWin",
                    () -> ((RoleWinHooks) e.callback()).evaluateWin(level, proposed, loose, ctx),
                    WinPatch.noChange());
            acc = WinPatch.merge(acc, next);
        }
        return acc;
    }

    /** Broadcasts a read-only settlement notification to every in-scope win hook. */
    public void dispatchAfterWinnersFinalized(@Nullable ServerLevel level, WinOutcome outcome) {
        WinOutcome locked = outcome == null ? WinOutcome.empty() : outcome;
        for (ManagedHookEntry e : registry.allEntries(HookType.WIN_AFTER_WINNERS_FINALIZED)) {
            if (!inScope(e, level)) {
                continue;
            }
            RoleHookContext ctx = ctxWin(e.role(), level, null, false, locked, scopedHolder(e, level));
            invoke(e, "afterWinnersFinalized",
                    () -> ((RoleWinHooks) e.callback()).afterWinnersFinalized(level, locked, ctx));
        }
    }

    /**
     * The unified victory fold used by the SRE murder chain. Order: v3 {@code allowGameEnd}, v3 {@code evaluateWin}, then
     * (when the gate is not DENY and v3 did not declare winners) the v3
     * RolePatch win-hook overlay. Callers read {@link WinFoldResult#denied()} and
     * {@link WinFoldResult#hasPatch()} according to their chain's semantics.
     */
    public WinFoldResult foldWin(@Nullable ServerLevel level, @Nullable String proposed, boolean loose) {
        Decision gate = dispatchAllowGameEnd(level, proposed, loose);
        WinPatch patch = dispatchEvaluateWin(level, proposed, loose);
        WinPatch overlay = WinPatch.noChange();
        if (gate != Decision.DENY && (patch == null || patch.op() == WinPatchOp.NO_CHANGE)) {
            overlay = RoleWinHookSupport.evaluateAsPatch(level);
        }
        return new WinFoldResult(gate, WinFoldResult.overlayPatch(gate, patch, overlay));
    }

    /** Dispatches an assignment notification. */
    public void dispatchOnAssigned(RoleKey role, @Nullable ServerPlayer player) {
        resetState(player, role, ResetCause.ROLE_ASSIGNED);
        forEachParticipant(HookType.LIFECYCLE_ON_ASSIGNED, "onAssigned", role, player, null, null, null,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onAssigned(player, ctx));
    }

    /** Dispatches a role-loss notification. */
    public void dispatchOnLost(RoleKey role, @Nullable ServerPlayer player) {
        forEachParticipant(HookType.LIFECYCLE_ON_LOST, "onLost", role, player, null, null, null,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onLost(player, ctx));
    }

    /** Dispatches a game-start notification for one role. */
    public void dispatchOnGameStart(RoleKey role, @Nullable ServerLevel level) {
        forEachBroadcast(registry.entries(role, HookType.LIFECYCLE_ON_GAME_START), "onGameStart", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onGameStart(level, ctx));
    }

    /** Broadcasts game-start to every in-scope lifecycle entry. */
    public void dispatchOnGameStartAll(@Nullable ServerLevel level) {
        forEachBroadcast(registry.allEntries(HookType.LIFECYCLE_ON_GAME_START), "onGameStart", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onGameStart(level, ctx));
    }

    /** Broadcasts game-true-start to every in-scope lifecycle entry. */
    public void dispatchOnGameTrueStartAll(@Nullable ServerLevel level) {
        forEachBroadcast(registry.allEntries(HookType.LIFECYCLE_ON_GAME_TRUE_START), "onGameTrueStart", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onGameTrueStart(level, ctx));
    }

    /** Broadcasts the mutable role-confirm map to every in-scope lifecycle entry. */
    public void dispatchOnRolesConfirmAll(@Nullable ServerLevel level,
                                          Map<Player, SRERole> roles) {
        forEachBroadcast(registry.allEntries(HookType.LIFECYCLE_ON_ROLES_CONFIRM), "onRolesConfirm", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onRolesConfirm(level, roles, ctx));
    }

    /** Dispatches a game-end notification for one role. */
    public void dispatchOnGameEnd(RoleKey role, @Nullable ServerLevel level) {
        forEachBroadcast(registry.entries(role, HookType.LIFECYCLE_ON_GAME_END), "onGameEnd", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onGameEnd(level, ctx));
    }

    /** Broadcasts game-end to every in-scope lifecycle entry. */
    public void dispatchOnGameEndAll(@Nullable ServerLevel level) {
        forEachBroadcast(registry.allEntries(HookType.LIFECYCLE_ON_GAME_END), "onGameEnd", level,
                (e, ctx) -> ((RoleLifecycleHooks) e.callback()).onGameEnd(level, ctx));
    }

    /** Dispatches a server-tick notification for one role. */
    public void dispatchServerTick(RoleKey role, MinecraftServer server) {
        forEachBroadcast(registry.entries(role, HookType.TICK_ON_SERVER_TICK), "onServerTick", resolveActiveTickLevel(server),
                (e, ctx) -> ((RoleTickHooks) e.callback()).onServerTick(server, ctx));
    }

    /** Broadcasts a server-tick notification to every in-scope tick entry. */
    public void dispatchServerTickAll(MinecraftServer server) {
        flushPendingSnapshotActivation(server);
        java.util.List<ManagedHookEntry> entries = registry.allEntries(HookType.TICK_ON_SERVER_TICK);
        if (entries.isEmpty()) {
            return;
        }
        ServerLevel level = resolveActiveTickLevel(server);
        long tick = server == null ? 0L : server.getTickCount();
        long epoch = activeCircuitEpoch();
        var snapshot = RoleSnapshotManager.INSTANCE.current();
        for (int i = 0, n = entries.size(); i < n; i++) {
            ManagedHookEntry e = entries.get(i);
            if (!inScope(e, level, snapshot)) {
                continue;
            }
            invokeTick(e, epoch, tick, server, level);
        }
    }

    /** Evaluates tickInterval() and onServerTick() inside the same circuit-breaker & failure isolation. */
    private void invokeTick(ManagedHookEntry e, long epoch, long tick, MinecraftServer server, @Nullable ServerLevel level) {
        if (e.isCircuitBroken(epoch)) {
            return;
        }
        long start = 0L;
        try {
            if (!(e.callback() instanceof RoleTickHooks hooks)) {
                return;
            }
            int rawInterval = hooks.tickInterval();
            int interval = rawInterval < 1 ? 1 : rawInterval;
            if (interval > 1 && (tick % interval) != 0) {
                return;
            }
            start = System.nanoTime();
            RoleHookContext ctx = ctxBroadcast(e, level);
            hooks.onServerTick(server, ctx);
            e.recordSuccess(epoch, System.nanoTime() - start, DEFAULT_BUDGET_NANOS);
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            long elapsed = start == 0L ? 0L : System.nanoTime() - start;
            e.recordFailure(epoch, elapsed, DEFAULT_BUDGET_NANOS);
            LOGGER.error("Hook onServerTick for {} failed (provider={}, entry={})",
                    e.role(), e.providerId(), e.entryId(), t);
        }
    }

    // ------------------------------------------------------------------
    // Global listeners (runtime)
    // ------------------------------------------------------------------

    /** Registers the single global listener per event. Idempotent. */
    public synchronized void registerGlobalListeners() {
        if (listenersRegistered) {
            return;
        }
        listenersRegistered = true;

        AllowPlayerDeath.EVENT.register((player, deathReason) -> {
            CurrentRoleLookup lookup = roleLookup.apply(player);
            if (lookup.failed()) {
                return false;
            }
            return dispatchAllowDeath(lookup.role(), asServer(player), deathReason) != Decision.DENY;
        });

        AllowPlayerDeathWithKiller.EVENT.register(this::allowDeathWithKiller);

        OnShieldBroken.EVENT.register((victim, killer) -> {
            if (victim instanceof ServerPlayer sp) dispatchShieldBroken(currentRole(victim), sp, asServer(killer));
        });
        AfterShieldAllowPlayerDeath.EVENT.register((victim, reason) -> !(victim instanceof ServerPlayer sp)
                || dispatchAfterShieldDeath(currentRole(victim), sp, reason) != Decision.DENY);
        AfterShieldAllowPlayerDeathWithKiller.EVENT.register((victim, killer, reason) ->
                !(victim instanceof ServerPlayer sp) || dispatchAfterShieldDeathByKiller(
                        currentRole(victim), sp, asServer(killer), reason) != Decision.DENY);
        AllowPlayerPunching.EVENT.register(player -> player instanceof ServerPlayer sp
                && dispatchAllowPunching(currentRole(player), sp) == Decision.ALLOW);
        ShouldGiveKillerBalance.EVENT.register((victim, killer, reason) -> {
            if (!(victim instanceof ServerPlayer sp)) return TrueFalseResult.PASS;
            return switch (dispatchKillerReward(currentRole(victim), sp, asServer(killer), reason)) {
                case DENY -> TrueFalseResult.FALSE;
                case ALLOW -> TrueFalseResult.TRUE;
                case PASS -> TrueFalseResult.PASS;
            };
        });
        OnPlayerKilledPlayerIdentifier.EVENT.register((victim, killer, reason) -> {
            if (killer != null) dispatchKillAttributed(currentRole(killer), victim, killer, reason);
        });

        OnPlayerDeath.EVENT.register((player, deathReason) -> {
            ServerPlayer dead = asServer(player);
            RoleKey role = currentRole(player);
            dispatchOnDeath(role, dead, deathReason);
            dispatchOnAnyDeath(dead, deathReason);
        });

        OnPlayerDeathWithKiller.EVENT.register((victim, killer, deathReason) -> {
            RoleKey killerRole = currentRole(killer);
            if (victim instanceof ServerPlayer sp) {
                dispatchDeathByKiller(currentRole(victim), sp, asServer(killer), deathReason);
            }
            dispatchOnKill(killerRole, asServer(victim), asServer(killer), deathReason);
        });

        OnDeathWithBody.EVENT.register((victim, killer, deathReason, body) -> {
            RoleKey victimRole = currentRole(victim);
            ServerPlayer dead = asServer(victim);
            ServerPlayer killerSp = asServer(killer);
            dispatchOnDeathWithBody(victimRole, dead, killerSp, deathReason, body);
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (world.isClientSide || registry.allEntries(HookType.INTERACTION_USE_ITEM).isEmpty()) {
                return InteractionResultHolder.pass(stack);
            }
            RoleKey role = currentRole(player);
            InteractionResult result = dispatchUseItem(role, asServer(player), stack, hand);
            if (result == InteractionResult.PASS) {
                return InteractionResultHolder.pass(stack);
            }
            return new InteractionResultHolder<>(result, player.getItemInHand(hand));
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide || registry.allEntries(HookType.INTERACTION_USE_ENTITY).isEmpty()) {
                return InteractionResult.PASS;
            }
            return dispatchUseEntity(currentRole(player), asServer(player), entity, hand);
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide || registry.allEntries(HookType.INTERACTION_USE_BLOCK).isEmpty()) {
                return InteractionResult.PASS;
            }
            return dispatchUseBlock(currentRole(player), asServer(player), hitResult, hand);
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide || registry.allEntries(HookType.INTERACTION_ATTACK_ENTITY).isEmpty()) {
                return InteractionResult.PASS;
            }
            return attackEntity(player, entity, hand);
        });

        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (world.isClientSide || registry.allEntries(HookType.INTERACTION_ATTACK_BLOCK).isEmpty()) {
                return InteractionResult.PASS;
            }
            return dispatchAttackBlock(currentRole(player), asServer(player), pos, hand);
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world.isClientSide || !(player instanceof ServerPlayer sp)
                    || registry.allEntries(HookType.INTERACTION_BLOCK_BREAK).isEmpty()) {
                return;
            }
            dispatchBreakBlock(currentRole(player), sp, pos);
        });

        OnGameStarted.EVENT.register(level -> {
            invalidateHookGates();
            resetCircuits();
            com.habitrain.core.role.snapshot.RoleSnapshotManager.INSTANCE.beginRound();
            resetState(null, null, ResetCause.ROUND_START);
            dispatchOnGameStartAll(level);
            broadcastRoleSnapshots(level == null ? null : level.getServer());
        });

        OnGameTrueStarted.EVENT.register(this::dispatchOnGameTrueStartAll);

        // Audit P0-3: role-confirm mutator runs after default-phase self-select/protection hooks
        // so protected sin slots are visible to SevenSinsMutex regardless of mod load order.
        ResourceLocation postConfirmPhase = ResourceLocation.fromNamespaceAndPath("habitrain_core", "post_confirm_mutex");
        OnGamePlayerRolesConfirm.EVENT.addPhaseOrdering(
                net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, postConfirmPhase);
        OnGamePlayerRolesConfirm.EVENT.register(postConfirmPhase, (level, roleAssignments) -> {
            invalidateHookGates();
            dispatchOnRolesConfirmAll(level, roleAssignments);
        });

        OnGameEnd.EVENT.register((level, gameWorldComponent) -> {
            WinPatch pendingWin = getPendingWinPatch(level);
            if (pendingWin != null && !isPostStatsWinnerPatch(pendingWin) && hasWinnerListMutations(pendingWin)) {
                clearPendingWinPatch(level);
                applyCustomWinners(level, pendingWin);
            }
        });

        com.habitrain.core.game.sre.match.MatchEventBridge.WINNERS_FINALIZED.register((level, settlement) -> {
            // Use the same immutable winners that addons consume, after recordWinStats.
            WinOutcome metadata = readWinOutcome(level);
            dispatchAfterWinnersFinalized(level, new WinOutcome(metadata.status(),
                    List.copyOf(settlement.winners()), metadata.reason()));
        });
        com.habitrain.core.game.sre.match.MatchEventBridge.CLEANUP.register((level, published) -> {
            try {
                dispatchOnGameEndAll(level);
            } finally {
                invalidateHookGates();
                clearPendingWinPatch(level);
                try { resetState(null, null, ResetCause.ROUND_END); }
                finally {
                    RoleSnapshotManager.INSTANCE.endRound();
                    RoleSnapshotManager.INSTANCE.scheduleActivatePendingNextTick();
                }
            }
        });

        // Sole habitrain AllowGameEnd listener. RolePatch overlay is input to
        // foldWin; DENY maps to NONE (do not end). applyWinPatch is the only SRE
        // writer of SREGameRoundEndComponent on this chain.
        AllowGameEnd.EVENT.register((level, proposed, loose) -> {
            String name = proposed == null ? null : proposed.name();
            WinFoldResult fold = foldWin(level, name, loose);
            if (fold.denied()) {
                return GameUtils.WinStatus.NONE;
            }
            return applyWinPatch(level, fold.patch());
        });

        MeetingStartEvent.EVENT.register((level, reporter) -> dispatchOnMeetingStart(level, reporter));
        MeetingEndEvent.EVENT.register(this::dispatchOnMeetingEnd);
        MeetingVoteOutEvent.EVENT.register((level, player) -> {
            CurrentRoleLookup lookup = roleLookup.apply(player);
            if (lookup.failed()) {
                return false;
            }
            return dispatchAllowVoteOut(lookup.role(), asServer(player)) != Decision.DENY;
        });

        ModdedRoleAssigned.EVENT.register((player, role) -> {
            invalidateHookGates();
            if (player instanceof ServerPlayer sp && role != null && role.identifier() != null) {
                dispatchOnAssigned(RoleKey.of(role.identifier()), sp);
            }
        });

        org.agmas.harpymodloader.events.ModdedRoleRemoved.EVENT.register((player, role) -> {
            invalidateHookGates();
            if (SUPPRESS_REMOVED_DISPATCH.get() != player
                    && player instanceof ServerPlayer sp && role != null && role.identifier() != null) {
                dispatchOnLost(RoleKey.of(role.identifier()), sp);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(this::dispatchServerTickAll);

        LOGGER.info("RoleEventDispatcher registered global listeners");
    }

    private static final ThreadLocal<ServerPlayer> SUPPRESS_REMOVED_DISPATCH = new ThreadLocal<>();

    public static void runWithoutModdedRoleRemovedDispatch(ServerPlayer player, Runnable action) {
        var prev = SUPPRESS_REMOVED_DISPATCH.get();
        SUPPRESS_REMOVED_DISPATCH.set(player);
        try {
            action.run();
        } finally {
            if (prev == null) SUPPRESS_REMOVED_DISPATCH.remove();
            else SUPPRESS_REMOVED_DISPATCH.set(prev);
        }
    }

    /** Actual SRE combat adapter, shared by the registered event and service regression tests. */
    public boolean allowDeathWithKiller(@Nullable Player victim, @Nullable Player killer,
                                        ResourceLocation reason) {
        CurrentRoleLookup victimRole = roleLookup.apply(victim);
        CurrentRoleLookup killerRole = roleLookup.apply(killer);
        if (victimRole.failed() || killerRole.failed()) return false;
        Decision victimGate = dispatchAllowDeathByKiller(victimRole.role(), asServer(victim), asServer(killer), reason);
        Decision killerGate = dispatchAllowKillByKiller(killerRole.role(), asServer(victim), asServer(killer), reason);
        return Decision.merge(victimGate, killerGate) != Decision.DENY;
    }

    /** Actual Fabric attack adapter: one event, all participant scopes, no role-id-based deduplication. */
    public InteractionResult attackEntity(@Nullable Player attacker, @Nullable Entity target, InteractionHand hand) {
        return dispatchAttackEntity(currentRole(attacker), asServer(attacker), target, hand);
    }

    private static @Nullable ServerPlayer asServer(Player player) {
        return player instanceof ServerPlayer sp ? sp : null;
    }

    /** Distinguishes CCA lookup failure from "player has no role". */
    record CurrentRoleLookup(@Nullable RoleKey role, boolean failed) {
        static CurrentRoleLookup ok(@Nullable RoleKey role) {
            return new CurrentRoleLookup(role, false);
        }

        static CurrentRoleLookup failure() {
            return new CurrentRoleLookup(null, true);
        }
    }

    private @Nullable RoleKey currentRole(Player player) {
        CurrentRoleLookup lookup = roleLookup.apply(player);
        return lookup.failed() ? null : lookup.role();
    }

    static CurrentRoleLookup lookupCurrentRole(Player player) {
        if (player == null || player.level() == null) {
            return CurrentRoleLookup.ok(null);
        }
        try {
            SREGameWorldComponent game = SREGameWorldComponent.KEY.get(player.level());
            if (game == null) {
                return CurrentRoleLookup.ok(null);
            }
            SRERole role = game.getRole(player);
            if (role == null || role.identifier() == null) {
                return CurrentRoleLookup.ok(null);
            }
            return CurrentRoleLookup.ok(RoleKey.of(role.identifier()));
        } catch (Throwable t) {
            LOGGER.warn("currentRole lookup failed for {}", player.getUUID(), t);
            return CurrentRoleLookup.failure();
        }
    }

    private static @Nullable ServerLevel levelOf(@Nullable Player player) {
        return player != null && player.level() instanceof ServerLevel sl ? sl : null;
    }

    private static @Nullable ServerLevel resolveActiveTickLevel(@Nullable MinecraftServer server) {
        if (server == null) {
            return null;
        }
        try {
            for (ServerLevel candidate : server.getAllLevels()) {
                if (com.habitrain.core.api.GameModeRegistry.isActiveInLevel(candidate)) {
                    return candidate;
                }
                SREGameWorldComponent gw = SREGameWorldComponent.KEY.get(candidate);
                if (gw != null && gw.isRunning()) {
                    return candidate;
                }
            }
            return server.overworld();
        } catch (Throwable t) {
            return null;
        }
    }

    private void invalidateHookGates() {
        if (hookGates instanceof RuntimeHookGates rtg) {
            rtg.invalidate();
        }
    }

    private boolean inScope(ManagedHookEntry e, @Nullable ServerLevel level) {
        return inScope(e, level, RoleSnapshotManager.INSTANCE.current());
    }

    private boolean inScope(ManagedHookEntry e, @Nullable ServerLevel level,
                            @Nullable com.habitrain.core.api.role.v3.RoleSnapshot snapshot) {
        return isEnabled(e, snapshot) && RoleScopeEvaluator.evaluate(e.scope(), e.role(), level, hookGates, snapshot);
    }

    private @Nullable ServerPlayer scopedHolder(ManagedHookEntry entry, @Nullable ServerLevel level) {
        return entry.scope() == RoleScope.HOLDER || entry.scope() == RoleScope.ANY_ACTIVE_HOLDER
                ? hookGates.holder(entry.role(), level) : null;
    }

    /** One declaration can have distinct holder participants even when they share a role id. */
    private record ScopedEntry(ManagedHookEntry entry, @Nullable ServerPlayer holder) {}

    private List<ScopedEntry> participantEntries(HookType type, @Nullable RoleKey eventRole,
                                                @Nullable ServerPlayer eventPlayer,
                                                @Nullable ServerPlayer killer, @Nullable ServerPlayer victim,
                                                @Nullable Entity target) {
        List<ManagedHookEntry> all = registry.allEntries(type);
        if (all.isEmpty()) return List.of();
        List<ScopedEntry> selected = null;
        ServerLevel level = levelOf(eventPlayer != null ? eventPlayer : victim != null ? victim : killer);
        for (ManagedHookEntry entry : all) {
            if (!isEnabled(entry) || !type.supportsScope(entry.scope())) continue;
            switch (entry.scope()) {
                case HOLDER -> {
                    selected = addParticipant(selected, entry, eventPlayer, eventRole);
                    if (type == HookType.COMBAT_ON_DEATH_WITH_BODY && killer != eventPlayer) {
                        selected = addParticipant(selected, entry, killer, null);
                    }
                }
                case KILLER -> selected = addParticipant(selected, entry, killer, null);
                case VICTIM -> selected = addParticipant(selected, entry, victim, null);
                case TARGET -> selected = addParticipant(selected, entry, target instanceof ServerPlayer sp ? sp : null, null);
                case ANY_ACTIVE_HOLDER, ROUND_PRESENT, GLOBAL_WHILE_ENABLED -> {
                    if (inScope(entry, level)) {
                        if (selected == null) selected = new ArrayList<>(4);
                        selected.add(new ScopedEntry(entry, scopedHolder(entry, level)));
                    }
                }
            }
        }
        return selected == null ? List.of() : selected;
    }

    private List<ScopedEntry> addParticipant(@Nullable List<ScopedEntry> selected, ManagedHookEntry entry,
                                             @Nullable ServerPlayer holder, @Nullable RoleKey knownRole) {
        RoleKey actual = knownRole != null ? knownRole : holder == null ? null : currentRole(holder);
        if (entry.role().equals(actual)) {
            if (selected == null) selected = new ArrayList<>(4);
            selected.add(new ScopedEntry(entry, holder));
        }
        return selected;
    }

    /**
     * Provider and entry gates come from the frozen snapshot whenever one is
     * published.  The live config is only the pre-snapshot bootstrap fallback,
     * so a NEXT_ROUND edit cannot alter an active round's hook behavior.
     */
    private static boolean isEnabled(ManagedHookEntry entry) {
        return isEnabled(entry, RoleSnapshotManager.INSTANCE.current());
    }

    private static boolean isEnabled(ManagedHookEntry entry,
                                     @Nullable com.habitrain.core.api.role.v3.RoleSnapshot snapshot) {
        if (snapshot != null) {
            return snapshot.isBehaviorEntryEnabled(entry.providerId(), entry.entryId());
        }
        return com.habitrain.core.role.config.RoleExtensionConfigService.INSTANCE
                .gateFor(entry.providerId(), entry.entryId())
                == com.habitrain.core.role.config.RoleExtensionConfigService.EntryGate.ENABLED;
    }

    private RoleHookContext ctxBroadcast(ManagedHookEntry entry, @Nullable ServerLevel level) {
        return new RoleHookContext(entry.role(), snapshotProvider.get(),
                level == null ? null : level.getServer(), level, scopedHolder(entry, level), null, null, null);
    }

    private RoleHookContext ctxCombat(RoleKey role, @Nullable ServerPlayer holder,
                                      @Nullable ServerPlayer killer, @Nullable ServerPlayer victim,
                                      @Nullable ServerPlayer target) {
        ServerLevel level = null;
        if (holder != null) {
            level = holder.serverLevel();
        } else if (victim != null) {
            level = victim.serverLevel();
        } else if (killer != null) {
            level = killer.serverLevel();
        }
        return new RoleHookContext(role, snapshotProvider.get(),
                level == null ? null : level.getServer(), level, holder, killer, victim, target);
    }

    private RoleHookContext ctxWin(RoleKey role, @Nullable ServerLevel level,
                                   @Nullable String proposed, boolean loose,
                                   @Nullable WinOutcome outcome, @Nullable ServerPlayer holder) {
        return new RoleHookContext(role, snapshotProvider.get(),
                level == null ? null : level.getServer(), level,
                holder, null, null, null, Map.of(), proposed, loose, outcome);
    }

    private static final java.util.concurrent.ConcurrentHashMap<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, WinPatch> PENDING_WIN_PATCHES =
            new java.util.concurrent.ConcurrentHashMap<>(4);
    private static volatile @Nullable WinPatch nullLevelWinPatch;

    private static @Nullable WinPatch getPendingWinPatch(@Nullable ServerLevel level) {
        if (level == null || level.dimension() == null) return nullLevelWinPatch;
        return PENDING_WIN_PATCHES.get(level.dimension());
    }

    private static void setPendingWinPatch(@Nullable ServerLevel level, @Nullable WinPatch patch) {
        if (level == null || level.dimension() == null) {
            nullLevelWinPatch = patch;
        } else if (patch == null) {
            PENDING_WIN_PATCHES.remove(level.dimension());
        } else {
            PENDING_WIN_PATCHES.put(level.dimension(), patch);
        }
    }

    private static void clearPendingWinPatch(@Nullable ServerLevel level) {
        setPendingWinPatch(level, null);
    }

    /**
     * Translates a folded {@link WinPatch} into an upstream {@link GameUtils.WinStatus}.
     * Writes custom winners onto the round-end component when the patch is custom,
     * including {@code RoleUtils.customWinnerWin} / {@code CustomWinnerID} for SRE
     * roles that resolve from {@link WinPatch#customId()}.
     */
    /** True when a folded WinPatch carries player-level winner mutations (including additive winners on a faction win). */
    public static boolean hasWinnerListMutations(@Nullable WinPatch patch) {
        if (patch == null || patch.op() == WinPatchOp.NO_CHANGE) return false;
        if (patch.op() == WinPatchOp.DECLARE_FACTION_WIN) {
            return !patch.winners().isEmpty();
        }
        return true;
    }

    /**
     * True when the patch mutates player winners relative to upstream's baseline faction winners,
     * so it must be applied AFTER {@code GameMode#recordWinStats} populates baseline faction wins.
     */
    public static boolean isPostStatsWinnerPatch(@Nullable WinPatch patch) {
        if (patch == null || patch.winners().isEmpty()) return false;
        return switch (patch.op()) {
            case ADD_WINNER, REMOVE_WINNER, DECLARE_FACTION_WIN -> true;
            default -> false;
        };
    }

    /**
     * Applies any pending post-stats winner list mutation (e.g. additive winners folded onto
     * {@code DECLARE_FACTION_WIN}) after baseline faction winners have been written to roundEnd.
     */
    public void applyPendingPostStatsWinPatch(@Nullable ServerLevel level) {
        WinPatch pending = getPendingWinPatch(level);
        if (pending == null || !isPostStatsWinnerPatch(pending)) {
            return;
        }
        clearPendingWinPatch(level);
        applyCustomWinners(level, pending);
    }

    private static GameUtils.WinStatus applyWinPatch(@Nullable ServerLevel level, @Nullable WinPatch patch) {
        if (patch == null || patch.op() == WinPatchOp.NO_CHANGE) {
            return GameUtils.WinStatus.NOT_MODIFY;
        }
        return switch (patch.op()) {
            case DECLARE_CUSTOM, REPLACE_WINNERS, ADD_WINNER, REMOVE_WINNER -> {
                if (!applyCustomWinners(level, patch)) {
                    yield GameUtils.WinStatus.NONE;
                }
                setPendingWinPatch(level, patch);
                if (patch.op() == WinPatchOp.ADD_WINNER || patch.op() == WinPatchOp.REMOVE_WINNER) {
                    yield GameUtils.WinStatus.NOT_MODIFY;
                }
                yield GameUtils.WinStatus.CUSTOM;
            }
            case DECLARE_FACTION_WIN -> {
                if (!patch.winners().isEmpty()) {
                    setPendingWinPatch(level, patch);
                }
                yield factionStatus(patch.faction());
            }
            case NO_CHANGE -> GameUtils.WinStatus.NOT_MODIFY;
        };
    }

    private static GameUtils.WinStatus factionStatus(@Nullable String faction) {
        if (faction == null || faction.isBlank()) {
            return GameUtils.WinStatus.CUSTOM;
        }
        String key = faction.trim().toUpperCase(Locale.ROOT);
        return switch (key) {
            case "KILLER", "KILLERS", "BAD" -> GameUtils.WinStatus.KILLERS;
            case "INNOCENT", "INNOCENTS", "PASSENGER", "PASSENGERS", "GOOD" -> GameUtils.WinStatus.PASSENGERS;
            case "TIME" -> GameUtils.WinStatus.TIME;
            case "LOVERS" -> GameUtils.WinStatus.LOVERS;
            default -> {
                try {
                    yield GameUtils.WinStatus.valueOf(key);
                } catch (IllegalArgumentException ignored) {
                    yield GameUtils.WinStatus.CUSTOM;
                }
            }
        };
    }

    /** @return false when level/roundEnd is missing or the write throws */
    public static boolean applyCustomWinners(@Nullable ServerLevel level, WinPatch patch) {
        if (level == null || patch == null) {
            return false;
        }
        try {
            SREGameRoundEndComponent roundEnd = SREGameRoundEndComponent.KEY.get(level);
            if (roundEnd == null) {
                return false;
            }
            if (roundEnd.CustomWinnerPlayers == null) {
                roundEnd.CustomWinnerPlayers = new ArrayList<>();
            }
            switch (patch.op()) {
                case DECLARE_CUSTOM, REPLACE_WINNERS -> {
                    roundEnd.CustomWinnerPlayers.clear();
                    roundEnd.CustomWinnerPlayers.addAll(patch.winners());
                    for (UUID id : patch.winners()) {
                        if (id != null) {
                            roundEnd.setPlayerWin(id, true);
                        }
                    }
                }
                case ADD_WINNER, DECLARE_FACTION_WIN -> {
                    for (UUID id : patch.winners()) {
                        if (id != null) {
                            if (!roundEnd.CustomWinnerPlayers.contains(id)) {
                                roundEnd.CustomWinnerPlayers.add(id);
                            }
                            roundEnd.setPlayerWin(id, true);
                        }
                    }
                }
                case REMOVE_WINNER -> {
                    for (UUID id : patch.winners()) {
                        if (id != null) {
                            roundEnd.CustomWinnerPlayers.remove(id);
                            roundEnd.setPlayerWin(id, false);
                        }
                    }
                }
                default -> {
                }
            }
            if (patch.customId() != null && !patch.customId().isBlank()) {
                ResourceLocation parsedId = ResourceLocation.tryParse(patch.customId());
                roundEnd.CustomWinnerID = (parsedId != null && patch.customId().indexOf(':') >= 0)
                        ? parsedId.getPath() : patch.customId();
            }
            if (patch.reason() != null && !patch.reason().isBlank()) {
                roundEnd.CustomWinnerSubtitle = Component.literal(patch.reason());
            }
            applySreCustomWinnerHelper(level, roundEnd, patch);
            roundEnd.sync();
            return true;
        } catch (Throwable t) {
            LOGGER.warn("failed to apply custom winners from WinPatch", t);
            return false;
        }
    }

    /**
     * Applies {@code RoleUtils.customWinnerWin}
     * plus restoring the role path as {@code CustomWinnerID}. Only runs
     * when {@code customId} resolves to a TMM role (declarative RolePatch overlay). v3
     * sin ids such as {@code sin_pride} are left to {@code CustomWinnerRole.win()}.
     */
    private static void applySreCustomWinnerHelper(ServerLevel level, SREGameRoundEndComponent roundEnd,
                                                   WinPatch patch) {
        if (patch.customId() == null || patch.customId().isBlank()) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(patch.customId());
        if (id == null) {
            return;
        }
        try {
            SRERole role = TMMRoles.getRole(id);
            if (role == null || role.identifier() == null) {
                return;
            }
            RoleUtils.customWinnerWin(level, role.identifier().getPath(), role.getColor());
            roundEnd.CustomWinnerID = role.identifier().getPath();
        } catch (Throwable t) {
            LOGGER.warn("failed to invoke RoleUtils.customWinnerWin for {}", id, t);
        }
    }

    private static void flushPendingSnapshotActivation(@Nullable MinecraftServer server) {
        if (!RoleSnapshotManager.INSTANCE.tickActivatePendingIfDue()) {
            return;
        }
        broadcastRoleSnapshots(server);
    }

    public static void broadcastRoleSnapshots(@Nullable MinecraftServer server) {
        if (server == null) {
            return;
        }
        try {
            com.habitrain.core.network.RoleSnapshotPayload.broadcastToAll(server);
            com.habitrain.core.network.RoleManifestPayload.broadcastToAll(server);
            // Definition broadcasts do not contain values. Complete permission-
            // filtered state snapshots preserve surviving slots and revoke stale
            // provider/tracking permissions at each round/snapshot transition.
            if (RoleStateApi.instance() instanceof com.habitrain.core.role.state.RoleStateServiceImpl state) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    try { state.sendCurrentStateTo(player.getUUID()); }
                    catch (Throwable failure) { LOGGER.warn("role state snapshot refresh failed for {}", player.getUUID(), failure); }
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("failed to broadcast role snapshot/manifest", t);
        }
    }

    private static WinOutcome readWinOutcome(@Nullable ServerLevel level) {
        if (level == null) {
            return WinOutcome.empty();
        }
        try {
            SREGameRoundEndComponent roundEnd = SREGameRoundEndComponent.KEY.get(level);
            if (roundEnd == null) {
                return WinOutcome.empty();
            }
            String status = roundEnd.getWinStatus() == null ? null : roundEnd.getWinStatus().name();
            List<UUID> winners = new ArrayList<>();
            if (roundEnd.CustomWinnerPlayers != null) {
                winners.addAll(roundEnd.CustomWinnerPlayers);
            }
            String reason = roundEnd.CustomWinnerID;
            if ((reason == null || reason.isBlank()) && roundEnd.CustomWinnerSubtitle != null) {
                reason = roundEnd.CustomWinnerSubtitle.getString();
            }
            return new WinOutcome(status, winners, reason);
        } catch (Throwable t) {
            LOGGER.debug("failed to read win outcome", t);
            return WinOutcome.empty();
        }
    }

    private static void resetState(@Nullable ServerPlayer player, @Nullable RoleKey role, ResetCause cause) {
        try {
            RoleStateApi.instance().reset(player, role, cause);
        } catch (Throwable t) {
            LOGGER.warn("role-state reset {} for {} failed", cause, role, t);
        }
    }

    // ------------------------------------------------------------------
    // Isolation + inline O(1) epoch-stamped circuit breaker
    // ------------------------------------------------------------------

    private void invoke(ManagedHookEntry e, String hookName, Runnable action) {
        long epoch = activeCircuitEpoch();
        if (e.isCircuitBroken(epoch)) {
            return;
        }
        long start = System.nanoTime();
        try {
            action.run();
            e.recordSuccess(epoch, System.nanoTime() - start);
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            e.recordFailure(epoch, System.nanoTime() - start);
            LOGGER.error("Hook {} for {} failed (provider={}, entry={})",
                    hookName, e.role(), e.providerId(), e.entryId(), t);
        }
    }

    private <T> T invokeResult(ManagedHookEntry e, String hookName, Supplier<T> action, T fallback) {
        long epoch = activeCircuitEpoch();
        if (e.isCircuitBroken(epoch)) {
            return fallback;
        }
        long start = System.nanoTime();
        try {
            T value = action.get();
            e.recordSuccess(epoch, System.nanoTime() - start);
            return value == null ? fallback : value;
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            e.recordFailure(epoch, System.nanoTime() - start);
            LOGGER.error("Hook {} for {} failed (provider={}, entry={})",
                    hookName, e.role(), e.providerId(), e.entryId(), t);
            return fallback;
        }
    }

    private Decision invokeDecision(ManagedHookEntry e, String hookName, Supplier<Decision> action,
                                    Decision fallback) {
        long epoch = activeCircuitEpoch();
        if (e.isCircuitBroken(epoch)) {
            return Decision.PASS;
        }
        long start = System.nanoTime();
        try {
            Decision d = action.get();
            e.recordSuccess(epoch, System.nanoTime() - start);
            return d == null ? fallback : d;
        } catch (Throwable t) {
            com.habitrain.core.internal.FailurePolicy.rethrowIfFatal(t);
            e.recordFailure(epoch, System.nanoTime() - start);
            LOGGER.error("Hook {} for {} failed (provider={}, entry={})",
                    hookName, e.role(), e.providerId(), e.entryId(), t);
            return fallback;
        }
    }

    private long activeCircuitEpoch() {
        try {
            RoleSnapshotId current = snapshotProvider.get();
            if (current != null && !current.equals(lastSeenSnapshot)) {
                synchronized (this) {
                    if (!current.equals(lastSeenSnapshot)) {
                        lastSeenSnapshot = current;
                        return circuitEpoch.incrementAndGet();
                    }
                }
            }
        } catch (Throwable ignored) {
            // A failing snapshot supplier must not break dispatch.
        }
        return circuitEpoch.get();
    }

    /** Snapshot of every observed hook for {@code /habitrain roleapi perf}. */
    public List<com.habitrain.core.api.role.v3.HookPerfEntry> perf() {
        long epoch = activeCircuitEpoch();
        List<com.habitrain.core.api.role.v3.HookPerfEntry> out = new ArrayList<>();
        for (Map<HookType, List<ManagedHookEntry>> byType : registry.entryView().values()) {
            for (List<ManagedHookEntry> list : byType.values()) {
                for (ManagedHookEntry entry : list) {
                    var snap = entry.snapshotPerf(epoch, DEFAULT_BUDGET_NANOS);
                    if (snap != null) {
                        out.add(snap);
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    public List<String> describePerf() {
        List<String> lines = new ArrayList<>();
        List<com.habitrain.core.api.role.v3.HookPerfEntry> rows = new ArrayList<>(perf());
        rows.sort(java.util.Comparator.comparingLong(com.habitrain.core.api.role.v3.HookPerfEntry::totalNanos)
                .reversed()
                .thenComparing(r -> r.role().toString())
                .thenComparing(com.habitrain.core.api.role.v3.HookPerfEntry::hook));
        long broken = 0L;
        long totalNanosAll = 0L;
        for (com.habitrain.core.api.role.v3.HookPerfEntry row : rows) {
            if (row.broken()) broken++;
            totalNanosAll += row.totalNanos();
        }
        lines.add("perf hooks=" + rows.size() + " broken=" + broken
                + " totalMs=" + String.format(java.util.Locale.ROOT, "%.3f", totalNanosAll / 1_000_000.0D)
                + " budgetNs=" + DEFAULT_BUDGET_NANOS);
        if (rows.isEmpty()) {
            lines.add("  (none)");
            return lines;
        }
        for (com.habitrain.core.api.role.v3.HookPerfEntry row : rows) {
            lines.add("  " + row.role() + " " + row.hook()
                    + " provider=" + row.providerId() + " entry=" + row.entryId()
                    + " calls=" + row.invocations()
                    + " totalNs=" + row.totalNanos()
                    + " avgNs=" + row.avgNanos()
                    + " p50Ns=" + row.p50Nanos()
                    + " p95Ns=" + row.p95Nanos()
                    + " p99Ns=" + row.p99Nanos()
                    + " maxNs=" + row.maxNanos()
                    + " lastNs=" + row.lastNanos()
                    + " overBudget=" + row.overBudgetCount()
                    + " fail=" + row.failures()
                    + (row.broken() ? " BROKEN" : "")
                    + (row.lastNanos() > row.budgetNanos() || row.p99Nanos() > row.budgetNanos() ? " OVER_BUDGET" : ""));
        }
        return lines;
    }

    /** Clears every circuit in O(1). Called at round start so a trip is per-round, not process-wide. */
    public void resetCircuits() {
        circuitEpoch.incrementAndGet();
        PENDING_WIN_PATCHES.clear();
        nullLevelWinPatch = null;
    }
}
