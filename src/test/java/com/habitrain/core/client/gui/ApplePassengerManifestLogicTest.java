package com.habitrain.core.client.gui;

import com.google.gson.JsonParser;
import com.habitrain.core.client.gui.ApplePassengerManifestView.CardSubLayout;
import com.habitrain.core.client.gui.ApplePassengerManifestView.ManifestGeometry;
import com.habitrain.core.client.gui.ApplePassengerManifestView.TagBounds;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.FilterTab;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.MouseInterceptOutcome;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Stage;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.StageMachineState;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.TargetAccess;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.Tier;
import com.habitrain.core.client.gui.PassengerRoleVisibilityPolicy.ViewerContext;
import net.minecraft.resources.ResourceLocation;
import org.agmas.harpymodloader.modifiers.SREModifier;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 覆盖列车乘员点名舱单（Passenger &amp; Crew Manifest）全部核心契约的单元测试：
 * <ol>
 *   <li>三级防泄密可见性门禁（{@code FULL_MANIFEST_VISIBLE} / {@code SCOPED_VISIBLE} / {@code CLASSIFIED}）与防侧信道锁死；</li>
 *   <li>双阶段零跳变交互状态机、左/右键吞点击解锁、{@code tabHeldOnEnter} 防误关锁存与局中复活秒退；</li>
 *   <li>8 / 16 / 40 人多分辨率响应式网格与 {@code <=2} / {@code >=3} 词条行李吊牌不越界几何；</li>
 *   <li>{@link AppleRoleArchiveScreen} 从乘员舱单点击直达右栏详情（{@code Detail Focus}）契约；</li>
 *   <li>新增客户端 Mixin 注册与字节码选择器校验，以及 {@code SparseRoleSlotKey#getNullable} 只读无分配字节码审计。</li>
 * </ol>
 */
class ApplePassengerManifestLogicTest {

    private static final UUID SELF_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_A = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_KILLER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    private static ViewerContext freeSpectatorViewer() {
        return new ViewerContext(
                SELF_ID,
                false, // inLobby
                true,  // gameRunning
                0,     // roundEndBannerTicks
                true,  // hasRetainedRoles
                true,  // shouldRenderVanillaHud
                true,  // spectatingOrCreative
                true,  // rawSpectator
                false, // rawCreative
                false, // aliveAndSurvival
                false, // resting
                false, // hasDeathPenalty
                false, // hasLooseEndPenalty
                false, // pelicanStashed
                false, // splitPersonalityAliveOrReviving
                false, // splitPersonalityKeyBlocked
                false, // pilotingDroneFpv
                false, // selfIsKillerTeam
                false  // selfCanSeeKillerTeammate
        );
    }

    @Test
    void freeSpectatorRestAreaCreativeAndPostRoundGrantFullManifestVisibility() {
        ViewerContext freeSpec = freeSpectatorViewer();
        assertTrue(PassengerRoleVisibilityPolicy.shouldTakeOverTab(freeSpec));
        assertEquals(Tier.FULL_MANIFEST_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(freeSpec));
        assertEquals(TargetAccess.FULL,
                PassengerRoleVisibilityPolicy.evaluateTargetAccess(freeSpec, Tier.FULL_MANIFEST_VISIBLE, OTHER_A, false));

        // /rest 淘汰休息区（GameType.ADVENTURE，但 resting == true）
        ViewerContext restingPlayer = new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                false, false, false, false, true,
                false, false, false, false, false, false,
                false, false
        );
        assertTrue(PassengerRoleVisibilityPolicy.shouldTakeOverTab(restingPlayer));
        assertEquals(Tier.FULL_MANIFEST_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(restingPlayer));
        assertFalse(PassengerRoleVisibilityPolicy.canPossessTarget(restingPlayer, OTHER_A, true),
                "Rest-area adventure player must not get spectator possession teleport button");

        // 赛后结算回看横幅期（!gameRunning && roundEndBannerTicks > 0 && hasRetainedRoles）
        ViewerContext postRound = new ViewerContext(
                SELF_ID, false, false, 140, true, false,
                false, false, false, true, false,
                false, false, false, false, false, false,
                false, false
        );
        assertTrue(PassengerRoleVisibilityPolicy.shouldTakeOverTab(postRound));
        assertEquals(Tier.FULL_MANIFEST_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(postRound));
    }

    @Test
    void aliveParticipantLobbyAndDroneFpvNeverTakeOverOrLeakManifest() {
        // 正常存活参赛玩家（或局中刚被复活回 Alive + Survival 的第一帧）
        ViewerContext alivePlayer = new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                false, false, false, true, false,
                false, false, false, false, false, false,
                false, false
        );
        assertFalse(PassengerRoleVisibilityPolicy.shouldTakeOverTab(alivePlayer));
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(alivePlayer));

        // 大厅等待态
        ViewerContext lobbySpec = new ViewerContext(
                SELF_ID, true, false, 0, false, true,
                true, true, false, false, false,
                false, false, false, false, false, false,
                false, false
        );
        assertFalse(PassengerRoleVisibilityPolicy.shouldTakeOverTab(lobbySpec));

        // 无人机 FPV 图传操控期间绝对禁止触发舱单或授予透视权
        ViewerContext droneFpv = new ViewerContext(
                SELF_ID, false, true, 0, true, true,
                true, true, false, false, false,
                false, false, false, false, false, true,
                true, true
        );
        assertFalse(PassengerRoleVisibilityPolicy.shouldTakeOverTab(droneFpv));
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(droneFpv));
        assertEquals(TargetAccess.CLASSIFIED,
                PassengerRoleVisibilityPolicy.evaluateTargetAccess(droneFpv, Tier.SCOPED_VISIBLE, OTHER_KILLER, true));
    }

    @Test
    void deathPenaltyLooseEndPelicanAndSplitPersonalityStrictlyDowngradeToScopedBlindSeal() {
        // 1. 死亡惩罚期（如阴谋家存活锁视角/禁言）
        ViewerContext deathPenalty = new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                true, true, false, false, false,
                true, false, false, false, false, false,
                false, false
        );
        assertTrue(PassengerRoleVisibilityPolicy.shouldTakeOverTab(deathPenalty),
                "Strict death-penalty spectator still gets clean blind-sealed manifest instead of broken vanilla Tab");
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(deathPenalty));

        // 查看自身：主职业可见，仅非隐藏词条可见，隐藏词条不可见
        TargetAccess selfAccess = PassengerRoleVisibilityPolicy.evaluateTargetAccess(
                deathPenalty, Tier.SCOPED_VISIBLE, SELF_ID, false);
        assertTrue(selfAccess.primaryRoleVisible());
        assertTrue(selfAccess.canSeeModifier(false));
        assertFalse(selfAccess.canSeeModifier(true));

        // 查看他人（含隐藏杀手）：一律 CLASSIFIED 盲封
        assertEquals(TargetAccess.CLASSIFIED,
                PassengerRoleVisibilityPolicy.evaluateTargetAccess(deathPenalty, Tier.SCOPED_VISIBLE, OTHER_KILLER, true));
        assertFalse(PassengerRoleVisibilityPolicy.canPossessTarget(deathPenalty, OTHER_A, true));

        // 2. 难民待复活惩罚（LooseEndPenalty）
        ViewerContext looseEnd = new ViewerContext(
                SELF_ID, false, true, 0, true, true,
                true, true, false, false, false,
                false, true, false, false, false, false,
                false, false
        );
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(looseEnd));

        // 3. 被鹈鹕吞入腹中切旁观（杀手被吞时可认出杀手同伙主职业，但绝不可看全场或同伙词条）
        ViewerContext stashedKiller = new ViewerContext(
                SELF_ID, false, true, 0, true, true,
                true, true, false, false, false,
                false, false, true, false, false, false,
                true, true
        );
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(stashedKiller));
        TargetAccess teammateAccess = PassengerRoleVisibilityPolicy.evaluateTargetAccess(
                stashedKiller, Tier.SCOPED_VISIBLE, OTHER_KILLER, true);
        assertEquals(TargetAccess.KILLER_TEAMMATE_SCOPED, teammateAccess);
        assertTrue(teammateAccess.primaryRoleVisible());
        assertFalse(teammateAccess.canSeeModifier(false), "Killer teammate recognition must never expose modifiers");
        assertEquals(TargetAccess.CLASSIFIED,
                PassengerRoleVisibilityPolicy.evaluateTargetAccess(stashedKiller, Tier.SCOPED_VISIBLE, OTHER_A, false));

        // 4. 双重人格另一人格仍存活/待复活时的后台旁观态
        ViewerContext splitBackground = new ViewerContext(
                SELF_ID, false, true, 0, true, false,
                true, true, false, false, false,
                false, false, false, true, false, false,
                false, false
        );
        assertEquals(Tier.SCOPED_VISIBLE, PassengerRoleVisibilityPolicy.evaluateGlobalTier(splitBackground));
        assertFalse(PassengerRoleVisibilityPolicy.canPossessTarget(splitBackground, OTHER_A, true));
    }

    @Test
    void scopedTierHidesFactionFiltersAndPreventsSearchSideChannelLeakage() {
        assertFalse(PassengerRoleVisibilityPolicy.areFactionStatsAndFiltersVisible(Tier.SCOPED_VISIBLE));
        assertEquals(List.of(FilterTab.ALL, FilterTab.ALIVE, FilterTab.ELIMINATED),
                PassengerRoleVisibilityPolicy.visibleFilterTabs(Tier.SCOPED_VISIBLE));
        assertEquals(FilterTab.ALL,
                PassengerRoleVisibilityPolicy.sanitizeFilterTab(Tier.SCOPED_VISIBLE, FilterTab.KILLER));
        assertEquals(FilterTab.ALL,
                PassengerRoleVisibilityPolicy.sanitizeFilterTab(Tier.SCOPED_VISIBLE, FilterTab.MODIFIED));
        assertEquals(FilterTab.ELIMINATED,
                PassengerRoleVisibilityPolicy.sanitizeFilterTab(Tier.SCOPED_VISIBLE, FilterTab.ELIMINATED));

        // 对 CLASSIFIED 盲封玩家，即使有人尝试搜“杀手”或“恋人”，绝不能命中其隐藏身份，但仍可按玩家名字检索
        assertFalse(PassengerRoleVisibilityPolicy.matchesManifestSearch(
                "杀手", "VelvetRaven", OTHER_KILLER.toString(),
                TargetAccess.CLASSIFIED, "默剧杀手", "habitrain_core:mime_killer", "杀手",
                List.of("恋人", "lovers"), null));
        assertTrue(PassengerRoleVisibilityPolicy.matchesManifestSearch(
                "velvet", "VelvetRaven", OTHER_KILLER.toString(),
                TargetAccess.CLASSIFIED, null, null, null, List.of(), null));

        // 对 FULL_MANIFEST_VISIBLE 公开玩家，支持职业名、阵营、词条及拼音匹配器
        assertTrue(PassengerRoleVisibilityPolicy.matchesManifestSearch(
                "mjss", "VelvetRaven", OTHER_KILLER.toString(),
                TargetAccess.FULL, "默剧杀手", "habitrain_core:mime_killer", "杀手",
                List.of("恋人"), (q, text) -> "mjss".equals(q) && "默剧杀手".equals(text)));
    }

    @Test
    void twoStageStateMachineSwallowsUnlockClickLatchesHeldTabAndForceExitsOnRevival() {
        StageMachineState state = StageMachineState.INITIAL;

        // 1. 按住 Tab -> 进入纯 HUD 速览态
        state = PassengerRoleVisibilityPolicy.stepHudPeekGate(state, true, true, true, true);
        assertEquals(Stage.HUD_PEEK, state.stage());
        assertFalse(state.tabHeldOnEnter());

        // 2. 松开 Tab 未点鼠标 -> HUD 160ms 合卷退场 -> 回到 DORMANT
        state = PassengerRoleVisibilityPolicy.stepHudPeekGate(state, true, true, false, false);
        assertEquals(Stage.HUD_CLOSING, state.stage());
        state = PassengerRoleVisibilityPolicy.stepHudPeekGate(state, true, true, false, true);
        assertEquals(Stage.DORMANT, state.stage());

        // 3. 再次按住 Tab 期间按下左键或右键 -> 立即吞掉原始点击并无缝升级为 INTERACTIVE_SCREEN（tabHeldOnEnter = true）
        state = PassengerRoleVisibilityPolicy.stepHudPeekGate(state, true, true, true, true);
        assertEquals(Stage.HUD_PEEK, state.stage());

        // 中键按下或松开事件不应误触发解锁
        MouseInterceptOutcome middleClick = PassengerRoleVisibilityPolicy.onRawMousePress(
                state, true, true, true, 2, 1);
        assertFalse(middleClick.consumeRawClick());
        assertEquals(Stage.HUD_PEEK, middleClick.nextState().stage());

        MouseInterceptOutcome rightPress = PassengerRoleVisibilityPolicy.onRawMousePress(
                state, true, true, true, 1, 1);
        assertTrue(rightPress.consumeRawClick());
        assertTrue(rightPress.openInteractiveScreen());
        state = rightPress.nextState();
        assertEquals(Stage.INTERACTIVE_SCREEN, state.stage());
        assertTrue(state.tabHeldOnEnter());

        // 4. 手指尚未松开进入时的 Tab，OS 触发 GLFW_REPEAT 连发 keyPressed(Tab) -> 严禁误关刚解锁的界面！
        state = PassengerRoleVisibilityPolicy.onTabKeyPressedInScreen(state, false);
        assertEquals(Stage.INTERACTIVE_SCREEN, state.stage());
        assertTrue(state.tabHeldOnEnter());

        // 5. 手指首次松开 Tab -> 仅复位 tabHeldOnEnter = false，界面依然稳稳驻留
        state = PassengerRoleVisibilityPolicy.onTabKeyReleasedInScreen(state);
        assertEquals(Stage.INTERACTIVE_SCREEN, state.stage());
        assertFalse(state.tabHeldOnEnter());

        // 6. 搜索框聚焦期间按 Tab 不关闭界面；失焦后再按一次 Tab 正常触发 SCREEN_CLOSING
        assertEquals(Stage.INTERACTIVE_SCREEN,
                PassengerRoleVisibilityPolicy.onTabKeyPressedInScreen(state, true).stage());
        StageMachineState closing = PassengerRoleVisibilityPolicy.onTabKeyPressedInScreen(state, false);
        assertEquals(Stage.SCREEN_CLOSING, closing.stage());

        // 7. 局中突然被医师/难民机制复活（takeoverAllowed = false）-> 任意阶段立即强制归零退场
        StageMachineState revivedExit = PassengerRoleVisibilityPolicy.stepHudPeekGate(
                new StageMachineState(Stage.INTERACTIVE_SCREEN, false), false, false, true, false);
        assertEquals(Stage.DORMANT, revivedExit.stage());
    }

    @Test
    void responsiveGeometryAndModifierTagsNeverOverflowAcrossPlayerCountsAndResolutions() {
        int[][] resolutions = {
                {640, 360}, // 1080p @ GUI Scale 3
                {960, 540}, // 1080p @ GUI Scale 2
                {854, 480}, // 常见窗口化
                {427, 240}  // 紧凑高缩放窗口
        };
        int[] playerCounts = {8, 16, 40};

        List<SREModifier> fiveMods = List.of(
                dummyModifier("mod_a"),
                dummyModifier("mod_b"),
                dummyModifier("mod_c"),
                dummyModifier("mod_d"),
                dummyModifier("mod_e")
        );

        for (int[] res : resolutions) {
            int sw = res[0];
            int sh = res[1];
            for (int count : playerCounts) {
                ManifestGeometry geo = ApplePassengerManifestView.solveGeometry(sw, sh, count);
                assertTrue(geo.ledgerX() >= 0 && geo.ledgerY() >= 0);
                assertTrue(geo.ledgerX() + geo.ledgerW() <= sw);
                assertTrue(geo.footerY() + geo.footerH() <= sh);
                assertTrue(geo.columns() >= 1 && geo.columns() <= 3);
                assertTrue(geo.cardW() >= 120 && geo.cardH() >= 38);

                if (!geo.compact()) {
                    float lampRight = ArchiveLamp.baseOuterRightScreenX(sw, sh);
                    assertTrue(geo.ledgerX() >= Math.round(lampRight) + 16,
                            "Ledger must preserve >=16px clearance from top-left 3D brass lamp base");
                }
                if (sw >= 960 && count >= 16) {
                    assertEquals(3, geo.columns(), "Desktop wide layout should use 3 columns for 16+ players");
                }
                if (count == 40) {
                    assertTrue(geo.maxScrollFor(40) > 0.5f, "40-player roster must enable smooth vertical scrolling");
                }

                // 验证每列卡片及内部词条行李吊牌严格不越出网格与右联边界
                for (int idx = 0; idx < Math.min(count, geo.columns()); idx++) {
                    int cx = geo.cardX(idx);
                    assertTrue(cx >= geo.gridX());
                    assertTrue(cx + geo.cardW() <= geo.gridX() + geo.gridW() + 1);

                    CardSubLayout sub = ApplePassengerManifestView.solveCardSubLayout(
                            cx, geo.gridY(), geo.cardW(), geo.cardH(), true, true);
                    assertTrue(sub.nameMaxW() >= 24);
                    assertTrue(sub.rightX() + sub.rightW() <= cx + geo.cardW());

                    List<TagBounds> twoTags = ApplePassengerManifestView.solveModifierTagBounds(
                            null, sub, fiveMods.subList(0, 2));
                    assertEquals(2, twoTags.size());
                    for (TagBounds tb : twoTags) {
                        assertNotNull(tb.modifier());
                        assertTrue(tb.x() >= sub.modRowX());
                        assertTrue(tb.x() + tb.w() <= sub.modRowX() + sub.modRowW() + 1);
                    }

                    List<TagBounds> overflowTags = ApplePassengerManifestView.solveModifierTagBounds(
                            null, sub, fiveMods);
                    assertEquals(3, overflowTags.size(), ">=3 modifiers must render 2 tags + 1 folded +N tag");
                    assertNull(overflowTags.get(2).modifier());
                    assertEquals(3, overflowTags.get(2).overflowExtraCount());
                    assertTrue(overflowTags.get(2).x() + overflowTags.get(2).w() <= sub.modRowX() + sub.modRowW() + 1);
                }
            }
        }
    }

    @Test
    void roleArchiveStartsDirectlyInDetailStageWhenOpenedFromPassengerManifest() {
        // 原有 3 参数契约保持兼容
        assertTrue(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, true, true));

        // 从乘员舱单点击职业或词条跳转（含局内及赛后结算横幅期）：直接进入右栏 Detail Focus
        assertTrue(AppleRoleArchiveScreen.shouldStartInDetailStage(true, false, true, true, true));
        assertTrue(AppleRoleArchiveScreen.shouldStartInDetailStage(false, false, true, true, true),
                "Post-round jump from Passenger Manifest must also land directly in Detail Focus");

        // 主菜单 / 大厅常规浏览保持默认左侧分类筛选视角
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(false, false, true, false, true));
        assertFalse(AppleRoleArchiveScreen.shouldStartInDetailStage(true, true, true, true, false));
    }

    @Test
    void passengerManifestMixinsResolveTargetsAndEnforceReadOnlyGetNullableBytecode() throws Exception {
        List<String> manifestMixins = List.of(
                "PassengerManifestGuiMixin",
                "PassengerManifestMouseMixin",
                "PassengerManifestTimeHudYieldMixin"
        );

        Set<String> configured = new HashSet<>();
        String pkg;
        try (var in = getClass().getClassLoader().getResourceAsStream("habitrain_core.client.mixins.json")) {
            assertNotNull(in, "habitrain_core.client.mixins.json missing");
            var json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            pkg = json.get("package").getAsString().replace('.', '/');
            for (var el : json.getAsJsonArray("client")) {
                configured.add(el.getAsString());
            }
        }

        for (String name : manifestMixins) {
            assertTrue(configured.contains(name), "Missing from habitrain_core.client.mixins.json: " + name);
            ClassNode mixin = readClass(pkg + "/" + name);
            List<String> targets = extractTargets(mixin);
            assertFalse(targets.isEmpty(), "No @Mixin target on " + name);

            for (String target : targets) {
                ClassNode targetNode = readClass(target);
                for (FieldNode field : mixin.fields) {
                    if (hasAnnotation(field.visibleAnnotations, field.invisibleAnnotations,
                            "Lorg/spongepowered/asm/mixin/Shadow;")) {
                        assertTrue(targetNode.fields.stream().anyMatch(
                                        f -> field.name.equals(f.name) && field.desc.equals(f.desc)),
                                name + " @Shadow field missing in " + target + ": " + field.name);
                    }
                }
                for (MethodNode method : mixin.methods) {
                    if (!"<init>".equals(method.name) && !"<clinit>".equals(method.name)) {
                        assertTrue(method.name.startsWith("habitrain$"),
                                name + " method must use habitrain$ prefix: " + method.name);
                    }
                    for (AnnotationNode ann : allAnnotations(method.visibleAnnotations, method.invisibleAnnotations)) {
                        if ("Lorg/spongepowered/asm/mixin/injection/Inject;".equals(ann.desc)
                                || "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;".equals(ann.desc)) {
                            @SuppressWarnings("unchecked")
                            List<String> selectors = (List<String>) annotationValue(ann, "method");
                            assertNotNull(selectors);
                            for (String sel : selectors) {
                                assertTrue(targetNode.methods.stream().anyMatch(
                                                m -> sel.equals(m.name) || sel.equals(m.name + m.desc)),
                                        name + "#" + method.name + " target missing in " + target + ": " + sel);
                            }
                        }
                    }
                }
            }
        }

        // 字节码级铁律审计：PassengerManifestController 与 ApplePassengerManifestView 严禁调用 SparseRoleSlotKey#get/maybeGet
        // 或会隐式分配 SplitPersonality 槽位的 GameUtils#isPlayerSpectatingOrCreative / isPlayerAliveAndSurvival
        for (String cls : List.of(
                "com/habitrain/core/client/gui/PassengerManifestController",
                "com/habitrain/core/client/gui/ApplePassengerManifestView")) {
            ClassNode node = readClass(cls);
            for (MethodNode m : node.methods) {
                for (var insn : m.instructions) {
                    if (insn instanceof MethodInsnNode call) {
                        if ("io/wifi/starrailexpress/api/SparseRoleSlotKey".equals(call.owner)) {
                            assertEquals("getNullable", call.name,
                                    cls + "#" + m.name + " must only invoke SparseRoleSlotKey#getNullable, found: " + call.name);
                        }
                        if ("io/wifi/starrailexpress/game/GameUtils".equals(call.owner)) {
                            assertNotEquals("isPlayerSpectatingOrCreative", call.name,
                                    cls + "#" + m.name + " must not call GameUtils#isPlayerSpectatingOrCreative (allocates slot)");
                            assertNotEquals("isPlayerAliveAndSurvival", call.name,
                                    cls + "#" + m.name + " must not call GameUtils#isPlayerAliveAndSurvival (allocates slot)");
                        }
                    }
                }
            }
        }
    }

    private static SREModifier dummyModifier(String path) {
        return new SREModifier(ResourceLocation.fromNamespaceAndPath("habitrain_core", path), 0xFFD0A658, List.of(), List.of(), false, false);
    }

    private static List<String> extractTargets(ClassNode mixin) {
        List<String> targets = new ArrayList<>();
        for (AnnotationNode ann : allAnnotations(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
            if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc)) continue;
            if (annotationValue(ann, "value") instanceof List<?> types) {
                for (Object t : types) targets.add(((Type) t).getInternalName());
            }
        }
        return targets;
    }

    private static boolean hasAnnotation(List<AnnotationNode> vis, List<AnnotationNode> invis, String desc) {
        return allAnnotations(vis, invis).stream().anyMatch(a -> desc.equals(a.desc));
    }

    private static List<AnnotationNode> allAnnotations(List<AnnotationNode> vis, List<AnnotationNode> invis) {
        List<AnnotationNode> out = new ArrayList<>();
        if (vis != null) out.addAll(vis);
        if (invis != null) out.addAll(invis);
        return out;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values != null) {
            for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                if (key.equals(ann.values.get(i))) return ann.values.get(i + 1);
            }
        }
        return null;
    }

    private static ClassNode readClass(String internalName) throws Exception {
        try (var in = ApplePassengerManifestLogicTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Class not found: " + internalName);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
