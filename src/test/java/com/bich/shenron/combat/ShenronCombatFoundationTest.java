package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Boundary regressions for the arithmetic actually used by the server damage pipeline. */
class ShenronCombatFoundationTest {
    @Test void finalRageBlocksExactlyTheDocumentedSpecialMarkers() {
        assertTrue(RealityRules.special("ABSOLUTE_COMMAND"));
        assertTrue(RealityRules.special("REALITY_INVERSION"));
        for(String ordinary : new String[]{"INHERITED_SLASH", "GIANT_SWORD", "LINDVER_SHADOW_ULTIMATE",
                "ABSOLUTE_ANNIHILATION", "CELESTIAL_ANNIHILATION", "TEMPORAL_DOMINION", "TEMPORAL_DOMAIN"})
            assertFalse(RealityRules.special(ordinary), ordinary);
    }
    @Test void etherUsesPercentageLimitIndependentlyOfHealthCap() {
        assertEquals(0.10F, ShenronShieldSystem.DAMAGE_CAP_PERCENT);
        assertEquals(0.10F, ShenronShieldSystem.PHASE_FIVE_DAMAGE_CAP_PERCENT);
        assertEquals(50F, ShenronShieldSystem.calculateShieldDamage(1000F, 500F), 0.0001F);
        assertEquals(640F, ShenronShieldSystem.calculateShieldDamage(1000F, 6400F));
        assertEquals(7F, ShenronShieldSystem.calculateShieldDamage(7F, 500F));
        assertEquals(300F, ShenronShieldSystem.calculateShieldDamage(Float.MAX_VALUE, 3000F));
    }

    @Test void invalidDamageNeverBecomesHealing() {
        for (float value : new float[]{-1F, 0F, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            assertEquals(0F, ShenronDamageRules.capIncomingDamage(value));
            assertEquals(0F, ShenronShieldSystem.calculateShieldDamage(value, 1000F));
            assertEquals(0F, ShenronDamageRules.applyPassiveOneToHealth(value, 500F, 1000F));
        }
    }

    @Test void resistanceDoesNotReduceShieldAndIsAppliedOnceToHealth() {
        float incoming = ShenronDamageRules.capIncomingDamage(5000F);
        assertEquals(100F, ShenronShieldSystem.calculateShieldDamage(incoming, 1000F));
        assertEquals(55F, ShenronDamageRules.applyPassiveOneToHealth(incoming, 500F, 1000F), 0.0001F);
        assertEquals(19F, ShenronDamageRules.applyPassiveOneToHealth(incoming, 100F, 1000F), 0.0001F);
        assertEquals(100F, ShenronDamageRules.applyPassiveOneToHealth(incoming, 1000F, 1000F));
    }

    @Test void rageHealthIsMonotonicAndNeverFinishesBeforeTick400() {
        float previous = 0F;
        for (int tick = 0; tick <= 400; tick++) {
            float health = RealityRules.rageHealth(6400F, tick);
            assertTrue(Float.isFinite(health) && health >= previous && health <= 6400F);
            if (tick < 400) assertTrue(health < 6400F);
            previous = health;
        }
        assertEquals(6400F, previous);
        for (int second = 1; second <= 20; second++)
            assertEquals(6400F * second * 0.05F, RealityRules.rageHealth(6400F, second * 20), 0.001F);
    }
    @Test void rageInvalidClockCannotPoisonHealthOrBossbar() {
        assertEquals(0F, RealityRules.rageProgress(Double.NaN));
        assertEquals(1F, RealityRules.rageHealth(6400F, Double.NaN));
        assertEquals(1F, RealityRules.rageHealth(6400F, -20));
        assertEquals(6400F, RealityRules.rageHealth(6400F, Double.POSITIVE_INFINITY));
        assertEquals(1F, RealityRules.rageHealth(Float.NaN, 20));
    }

    @Test void percentageCapCannotBeRaisedByCaller() {
        assertEquals(50F, ShenronShieldSystem.calculateShieldDamage(100F, 500F, 1F), .0001F);
        assertEquals(0F, ShenronShieldSystem.calculateShieldDamage(100F, Float.NaN));
        assertEquals(0F, ShenronShieldSystem.calculateShieldDamage(100F, 1000F, Float.POSITIVE_INFINITY));
        assertEquals(0F, ShenronShieldSystem.clampShield(Float.NaN, 1000F));
    }
    @Test void taskQueueKeepsConcurrentProducersAndDefersReentrantWork() throws Exception {
        TickTaskQueue queue = new TickTaskQueue();
        var seen = java.util.concurrent.ConcurrentHashMap.<Integer>newKeySet();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int producer = 0; producer < 4; producer++) {
                int offset = producer * 500;
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 500; i++) {
                        int id = offset + i;
                        queue.add(() -> assertTrue(seen.add(id), "task executed twice"));
                    }
                }));
            }
            for (var future : futures) future.get();
        }
        var batch = queue.takeBatch();
        assertEquals(2000, batch.size());
        batch.forEach(Runnable::run);
        assertEquals(2000, seen.size());
        assertTrue(queue.takeBatch().isEmpty());
        queue.add(() -> queue.add(() -> seen.add(2000)));
        queue.takeBatch().forEach(Runnable::run);
        assertFalse(seen.contains(2000));
        queue.takeBatch().forEach(Runnable::run);
        assertTrue(seen.contains(2000));
    }
}
