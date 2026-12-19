package com.habitrain.core.role.rules;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class FlowerGiftsTest {
    private final UUID target = UUID.randomUUID();
    private final FlowerGifts gifts = new FlowerGifts();

    @Test void motionRestartsTheFiveSecondsAndSavingDoesNotDuplicateTheReward() {
        var awards = new AtomicInteger();
        gifts.track(target, Vec3.ZERO);
        for (int i = 0; i < 99; i++) gifts.tick(id -> id, id -> Vec3.ZERO, id -> awards.incrementAndGet());
        for (int i = 0; i < 100; i++) gifts.tick(id -> id, id -> new Vec3(1, 0, 0), id -> awards.incrementAndGet());
        assertEquals(0, awards.get());
        var saved = new CompoundTag();
        gifts.writeToNbt(saved, 50);
        assertEquals(Set.of("StillTicks", "Rewarded", "ShieldFloors", "Highlights"), saved.getAllKeys());
        var restored = new FlowerGifts();
        restored.readFromNbt(saved);
        restored.tick(id -> id, id -> Vec3.ZERO, id -> awards.incrementAndGet());
        restored.writeToNbt(saved, 51);
        gifts.readFromNbt(saved);
        gifts.tick(id -> id, id -> Vec3.ZERO, id -> awards.incrementAndGet());
        assertEquals(1, awards.get());
    }

    @Test void unspentShieldFloorsAndOwnerOnlyHighlightsRemainSeparate() {
        gifts.addShield(target, 2);
        gifts.addShield(target, 3);
        gifts.observeShields(id -> null);
        assertEquals(2, gifts.intactShields(target));
        gifts.observeShields(id -> 3);
        gifts.observeShields(id -> 5);
        assertEquals(1, gifts.intactShields(target));
        gifts.highlight(target, 15);
        var sync = new CompoundTag();
        gifts.writeToSyncNbt(sync, 15);
        assertEquals(Set.of("Highlights"), sync.getAllKeys());
        var owner = new FlowerGifts();
        owner.readFromSyncNbt(sync);
        assertTrue(owner.highlights(target, 1214));
        assertFalse(owner.highlights(target, 1215));
        assertEquals(0, owner.intactShields(target));
        assertTrue(gifts.clear());
        assertFalse(gifts.clear());
        assertTrue(gifts.recipients().isEmpty());
    }
}
