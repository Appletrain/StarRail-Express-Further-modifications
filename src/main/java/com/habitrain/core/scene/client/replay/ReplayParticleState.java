package com.habitrain.core.scene.client.replay;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.ParticleGroup;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.*;

public final class ReplayParticleState {
    public static void swap(ParticleEngine engine, ReplayParticleState state) {
        var world = engine.level; engine.level = state.level; state.level = world;
        var batch = engine.particles; engine.particles = state.particles; state.particles = batch;
        var emitters = engine.trackingEmitters; engine.trackingEmitters = state.emitters; state.emitters = emitters;
        var queue = engine.particlesToAdd; engine.particlesToAdd = state.pending; state.pending = queue;
        var counts = engine.trackedParticleCounts; engine.trackedParticleCounts = state.counts; state.counts = counts;
    }

    public static void clearVisuals(ParticleEngine engine) {
        engine.particles.clear();
        engine.particlesToAdd.clear();
        engine.trackingEmitters.clear();
        engine.trackedParticleCounts.clear();
    }
    public ClientLevel level;
    public Map<ParticleRenderType,Queue<Particle>> particles = new IdentityHashMap<>();
    public Queue<TrackingEmitter> emitters = new ArrayDeque<>();
    public Queue<Particle> pending = new ArrayDeque<>();
    public Object2IntOpenHashMap<ParticleGroup> counts = new Object2IntOpenHashMap<>();
    public void clear() { particles.clear(); emitters.clear(); pending.clear(); counts.clear(); }
}
