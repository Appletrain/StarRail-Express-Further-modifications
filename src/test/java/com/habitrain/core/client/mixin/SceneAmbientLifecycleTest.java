package com.habitrain.core.client.mixin;

import com.habitrain.core.client.RepairModeClientState;
import com.habitrain.core.client.gui.VoteLaunchOverlayState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import static org.junit.jupiter.api.Assertions.*;

class SceneAmbientLifecycleTest {
    private static final class Loop extends io.wifi.starrailexpress.client.util.MyBackgroundAmbientLoop {
        Loop() {
            super(null, SoundEvent.createVariableRangeEvent(ResourceLocation.parse("test:train")),
                    SoundSource.AMBIENT, 0.6f, player -> true, 5, 5);
        }
        float volume() { return volume; }
    }

    @org.junit.jupiter.api.BeforeAll
    static void registerLaunchRule() {
        io.wifi.starrailexpress.contract.client.HudVisibilityGate.register(layer ->
                layer == io.wifi.starrailexpress.contract.client.HudVisibilityGate.Layer.AMBIENCE
                        && VoteLaunchOverlayState.isAmbientSoundBlockingNow());
    }

    @AfterEach
    void reset() {
        RepairModeClientState.reset();
        VoteLaunchOverlayState.clear();
    }

    @Test
    void cancelledTransitionDropsBothGracePeriodsImmediately() throws Exception {
        VoteLaunchOverlayState.scheduleGrace(7000L);
        VoteLaunchOverlayState.scheduleAmbientSoundGrace(7000L);
        assertTrue(VoteLaunchOverlayState.isBlockingNow());
        assertTrue(VoteLaunchOverlayState.isAmbientSoundBlockingNow());
        VoteLaunchOverlayState.setActive(true);
        VoteLaunchOverlayState.clear();
        VoteLaunchOverlayState.clear();
        assertFalse(VoteLaunchOverlayState.isBlockingNow());
        assertFalse(VoteLaunchOverlayState.isAmbientSoundBlockingNow());
        assertFalse(ambientBlocked());
    }

    @Test
    void newLoopStartsSilentButRemainsEligibleForPlayback() throws Exception {
        var sound = new Loop();
        assertEquals(0.0f, sound.volume());
        assertTrue(sound.canStartSilent());
        assertFalse(sound.isStopped());
    }

    @Test
    void launchStopsAlreadyPlayingLoopInsteadOfOnlyBlockingNewSounds() throws Exception {
        var sound = new Loop();
        VoteLaunchOverlayState.setActive(true);
        sound.tick();
        assertEquals(0.0f, sound.volume());
        assertTrue(sound.isStopped());
    }

    @Test
    void normalAmbienceContinuesOutsideLaunchAndRepair() throws Exception {
        var sound = new Loop();
        assertFalse(ambientBlocked());
        assertFalse(sound.isStopped());
        assertEquals(0.0f, sound.volume());
    }

    @Test
    void shadowFieldsAndInjectedMethodsExistInActualUpstreamDependency() throws Exception {
        ClassNode ambience = read("MyBackgroundAmbience");
        assertTrue(ambience.fields.stream().anyMatch(f -> f.name.equals("predicate")
                && f.desc.equals("Ldev/doctor4t/ratatouille/client/util/ambience/BackgroundAmbience$PlayPredicate;")));
        assertTrue(ambience.fields.stream().anyMatch(f -> f.name.equals("soundInstance")
                && f.desc.equals("Lnet/minecraft/client/resources/sounds/SoundInstance;")));
        assertTrue(ambience.methods.stream().anyMatch(m -> m.name.equals("tryStarting")
                && m.desc.equals("(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/client/sounds/SoundManager;)Z")));
        ClassNode loop = read("MyBackgroundAmbientLoop");
        assertTrue(loop.methods.stream().anyMatch(m -> m.name.equals("tick") && m.desc.equals("()V")));
        assertEquals(1, loop.methods.stream().filter(m -> m.name.equals("<init>")).count());
    }

    private static boolean ambientBlocked() {
        return io.wifi.starrailexpress.contract.client.HudVisibilityGate.suppressed(
                io.wifi.starrailexpress.contract.client.HudVisibilityGate.Layer.AMBIENCE);
    }

    private ClassNode read(String name) throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream(
                "io/wifi/starrailexpress/client/util/" + name + ".class")) {
            assertNotNull(stream);
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
