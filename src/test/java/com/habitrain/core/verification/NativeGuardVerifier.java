package com.habitrain.core.verification;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;

/** Verify the native guard, role, lifecycle and task calls in both named and remapped SRE. */
public final class NativeGuardVerifier {
    private NativeGuardVerifier() {}
    @FunctionalInterface public interface Classes { ClassNode read(String name) throws Exception; }
    private record Hook(String type, String method, String owner, String call, String event) {
        Hook(String type, String method, String owner, String call) {
            this(type, method, owner, call, null);
        }
    }

    private static final String SRE = "io/wifi/starrailexpress/";
    private static final String NR = "org/agmas/noellesroles/";
    private static final String GAME = SRE + "game/GameUtils";
    private static final String MODE = SRE + "game/modes/SREMurderGameMode";
    private static final String TASK = SRE + "cca/SREPlayerTaskComponent";
    private static final String POLICY = SRE + "api/TaskGenerationPolicy";
    private static final String ROSTER = SRE + "api/PlayerParticipationFilter";
    private static final String CATALOG = SRE + "api/RoleCatalog";
    private static final String TARGET = SRE + "contract/role/RoleCatalogBridgeSpi";
    private static final String LIFE = SRE + "contract/match/GameLifecycleEvents$";
    private static final String DEATH = SRE + "contract/combat/PlayerEliminationEvents$";

    private static final List<Hook> HOOKS = List.of(
            new Hook(GAME, "startGame", GAME, "allowStart"),
            new Hook(GAME, "trueStartGame", GAME, "allowStart"),
            new Hook(GAME, "allowStart", LIFE + "StartReservation", "reserve", "RESERVE_START"),
            new Hook(GAME, "allowStart", LIFE + "AllowStart", "allow", "ALLOW_START"),
            new Hook(GAME, "trueStartGame", GAME, "resolveStart"),
            new Hook(GAME, "cancelPendingStart", GAME, "resolveStart"),
            new Hook(GAME, "resolveStart", LIFE + "StartResolution", "resolve", "START_RESOLVED"),
            new Hook(GAME, "resolveStart", LIFE + "StartFailure", "failed", "START_FAILED"),
            new Hook(GAME, "resolveStart", LIFE + "StartResult", "confirmed", "START_CONFIRMED"),
            new Hook(GAME, "finalizeGame", LIFE + "Finalization", "begin", "FINALIZE_ROUND"),
            new Hook(GAME, "finalizeGame", LIFE + "WorldAction", "run", "AFTER_WIN_STATS"),
            new Hook(GAME, "recordWinStats", LIFE + "PlayerOrder", "sort"),
            new Hook(GAME, "initializeGame", ROSTER, "isExcluded"),
            new Hook(GAME, "baseInitialize", ROSTER, "isExcluded"),
            new Hook(GAME, "resetPlayer", ROSTER, "isExcluded"),
            new Hook(GAME, "resetPlayerAfterGame", ROSTER, "isExcluded"),
            new Hook(MODE, "addPlayersToTeam", ROSTER, "isExcluded"),
            new Hook(SRE + "cca/SREGameWorldComponent", "serverTick", ROSTER, "isExcluded"),
            new Hook(SRE + "cca/SREGameWorldComponent", "setGameStatus", LIFE + "StatusChange", "changed"),
            new Hook(SRE + "PlayerJoinUtils", "adjustPlayerPosition", LIFE + "PlayerFlag", "test", "ON_CONFIRMED_ROSTER"),
            new Hook(GAME, "baseInitialize", LIFE + "PlayerFlag", "test", "KEEP_START_POSITION"),
            new Hook(GAME, "resetPlayerAfterGame", LIFE + "PlayerFlag", "test", "RESET_IN_PLACE"),
            new Hook(GAME, "resetPlayer", LIFE + "PlayerAction", "run", "PLAYER_RESET"),
            new Hook(GAME, "killPlayer", TARGET, "isInActivePlayZone"),
            new Hook(GAME, "killPlayer", DEATH + "BeforeKill", "check", "BEFORE_STANDARD_REQUEST"),
            new Hook(GAME, "killPlayer", DEATH + "BeforeKill", "check", "BEFORE_KILL"),
            new Hook(SRE + "api/GameMode", "killPlayer", DEATH + "AfterKill", "killed", "AFTER_KILL"),
            new Hook(GAME, "killPlayer", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerEliminated", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerEliminatedIgnoreShitSplit", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerSpectator", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerAliveAndSurvival", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerAliveAndSurvivalIgnoreShitSplit", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerAliveAndSurvivalIgnoreShitSplit", DEATH + "PlayerTest", "matches", "IS_STASHED"),
            new Hook(GAME, "isPlayerSpectatingOrCreative", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "isPlayerSpectatingOrCreativeIgnoreShitSplit", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(GAME, "revivePlayerToItsRoom", DEATH + "Revive", "revive", "BEFORE_REVIVE"),
            new Hook(GAME, "revivePlayerToItsRoom", DEATH + "Revive", "revive", "AFTER_REVIVE"),
            new Hook(GAME, "revivePlayer", DEATH + "Revive", "revive", "BEFORE_REVIVE"),
            new Hook(GAME, "revivePlayer", GAME, "finishRevival"),
            new Hook(GAME, "revivePlayerWithRole", GAME, "finishRevival"),
            new Hook(GAME, "finishRevival", DEATH + "Revive", "revive", "AFTER_REVIVE"),
            new Hook(TASK, "generateTask", POLICY, "forceSleep"),
            new Hook(TASK, "generateParallelTask", POLICY, "forceSleep"),
            new Hook(TASK, "generateTaskInternal", POLICY, "select"),
            new Hook(SRE + "game/MapManager", "loadMap", TASK, "onMapLoaded"),
            new Hook(NR + "utils/MapScanner", "scanAllTaskBlocks", TASK, "onTaskBlocksReady"),
            new Hook(NR + "utils/MapScannerManager", "loadOrScanAndSaveScannerArea", TASK, "onTaskBlocksReady"),
            new Hook(SRE + "api/SRERole", "getName", CATALOG, "displayName"),
            new Hook(SRE + "api/SRERole", "getShopEntries", CATALOG, "shop"),
            new Hook(SRE + "api/SRERole", "getDefaultItems", CATALOG, "initialItems"),
            new Hook(SRE + "api/SRERole", "getDescription", CATALOG, "description"),
            new Hook(SRE + "api/SRERole", "getNormalSkin", CATALOG, "skin"),
            new Hook(SRE + "game/ShopContent", "getShopEntries", CATALOG, "resolvedShop"),
            new Hook(SRE + "api/SkillExecutionService", "execute", DEATH + "PlayerTest", "matches", "IS_RESTING"),
            new Hook(SRE + "api/SkillExecutionService", "execute", DEATH + "PlayerTest", "matches", "RETURN_FROM_REST_FOR_SKILL"),
            new Hook(SRE + "api/SkillExecutionService", "roleAction", TARGET, "isBlocked"),
            new Hook(SRE + "api/SkillExecutionService", "unified", TARGET, "isBlocked"),
            new Hook(NR + "AbilityHandler", "executeTargeted", TARGET, "isBlocked"),
            new Hook(NR + "packet/CourierMailSendC2SPacket", "handle", TARGET, "isBlocked"),
            new Hook(NR + "packet/MercenaryContractSignC2SPacket", "handle", TARGET, "isBlocked"),
            new Hook(NR + "packet/RecorderC2SPacket", "handle", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/killer/executioner/ExecutionerPlayerComponent", "setTarget", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/killer/manipulator/ManipulatorPlayerComponent", "setTarget", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/killer/silencer/SilencerPlayerComponent", "startSkill", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/killer/swapper/SwapperPlayerComponent", "startSwap", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/killer/warlock/WarlockPlayerComponent", "tryOpenDomainOn", TARGET, "isBlocked"),
            new Hook(NR + "game/roles/neutral/voice_changer/VoiceChangerPlayerComponent", "markTarget", TARGET, "isBlocked"));

    public static int verify(Classes classes) throws Exception {
        var cache = new java.util.HashMap<String, ClassNode>();
        for (Hook hook : HOOKS) {
            ClassNode type = cache.get(hook.type());
            if (type == null) {
                type = classes.read(hook.type());
                cache.put(hook.type(), type);
            }
            boolean found = false;
            for (var method : type.methods) {
                if (!matchesBody(type, method, hook.method())) continue;
                boolean eventLoaded = hook.event() == null;
                for (var instruction : method.instructions) {
                    if (hook.event() != null && instruction instanceof FieldInsnNode field
                            && field.getOpcode() == Opcodes.GETSTATIC && hook.owner().startsWith(field.owner + "$")) {
                        eventLoaded = hook.event().equals(field.name);
                    }
                    if (eventLoaded && instruction instanceof MethodInsnNode call && call.owner.equals(hook.owner())
                            && call.name.equals(hook.call())) found = true;
                }
            }
            if (!found) throw new IllegalStateException("Required native hook missing " + hook);
        }
        return HOOKS.size();
    }

    /** MixinExtras @WrapMethod moves the existing body to a private copy with the original descriptor. */
    private static boolean matchesBody(ClassNode type, MethodNode method, String selector) {
        if (method.name.equals(selector)) return true;
        String prefix = selector + "$mixinextras$wrapped$";
        if ((method.access & Opcodes.ACC_PRIVATE) == 0 || !method.name.startsWith(prefix)
                || !method.name.substring(prefix.length()).matches("[0-9]+")) return false;
        return type.methods.stream().anyMatch(entry -> entry.name.equals(selector) && entry.desc.equals(method.desc)
                && (entry.access & Opcodes.ACC_STATIC) == (method.access & Opcodes.ACC_STATIC));
    }
}
