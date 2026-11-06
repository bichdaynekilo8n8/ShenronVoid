package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Boundary regressions for the arithmetic actually used by the server damage pipeline. */
class ShenronCombatFoundationTest {
    @Test void shieldUsesGlobalAndPercentageLimitsTogether() {
        assertEquals(0.12F, ShenronShieldSystem.DAMAGE_CAP_PERCENT);
        assertEquals(0.12F, ShenronShieldSystem.PHASE_FIVE_DAMAGE_CAP_PERCENT);
        assertEquals(60F, ShenronShieldSystem.calculateShieldDamage(1000F, 500F), 0.0001F);
        assertEquals(100F, ShenronShieldSystem.calculateShieldDamage(1000F, 6400F));
        assertEquals(7F, ShenronShieldSystem.calculateShieldDamage(7F, 500F));
        assertEquals(100F, ShenronShieldSystem.calculateShieldDamage(Float.MAX_VALUE, 3000F));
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
}
