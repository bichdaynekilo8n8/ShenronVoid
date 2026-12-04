package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LindverCombatRulesTest {
    @Test
    void genericKillBypassesBarrageProtection() {
        assertFalse(LindverCombatRules.barrageBlocksDamage(true, true));
        assertTrue(LindverCombatRules.barrageBlocksDamage(false, true));
        assertFalse(LindverCombatRules.barrageBlocksDamage(false, false));
    }

    @Test
    void damageGateCoversExactlyFortyTicksAfterSuccessfulHit() {
        assertTrue(LindverCombatRules.damageGateActive(true, 139L, 100L, 40L));
        assertFalse(LindverCombatRules.damageGateActive(true, 140L, 100L, 40L));
        assertFalse(LindverCombatRules.damageGateActive(false, 101L, 100L, 40L));
        assertFalse(LindverCombatRules.damageGateActive(true, 90L, 100L, 40L));
    }

    @Test
    void phaseFiveRequiresConfirmedDeathOfTheExactBoss() {
        UUID expected = UUID.randomUUID();
        assertFalse(LindverPhaseFourRules.canAdvance(true, expected, expected, false));
        assertFalse(LindverPhaseFourRules.canAdvance(true, expected, UUID.randomUUID(), true));
        assertFalse(LindverPhaseFourRules.canAdvance(false, expected, expected, true));
        assertTrue(LindverPhaseFourRules.canAdvance(true, expected, expected, true));
    }

    @Test
    void stunAbortsOnlyCommittedAttacks() {
        assertTrue(LindverCombatRules.shouldAbortAttackForStun(true, 9));
        assertFalse(LindverCombatRules.shouldAbortAttackForStun(true, 0));
        assertFalse(LindverCombatRules.shouldAbortAttackForStun(false, 9));
    }

    @Test
    void nativeAttackValuePreservesExistingMeleeDamage() {
        assertEquals(20.0D,
                LindverCombatRules.scaleMeleeBase(20.0D, 36.0D), 1.0E-9D);
        assertEquals(40.0D,
                LindverCombatRules.scaleMeleeBase(20.0D, 72.0D), 1.0E-9D);
        assertEquals(0.0D,
                LindverCombatRules.scaleMeleeBase(20.0D, -5.0D), 1.0E-9D);
    }

    @Test
    void worldTimerExpiresOnBoundaryAndSurvivesEntityTickReset() {
        assertFalse(LindverCombatRules.timerExpired(149L, 150L));
        assertTrue(LindverCombatRules.timerExpired(150L, 150L));
        assertTrue(LindverCombatRules.timerExpired(151L, 150L));
    }

    @Test
    void blackHoleDetonationAddsTwiceTheActualDrainToTheBaseDamage() {
        assertEquals(10.0D, ShenronPhase3HazardRules.explosionDamage(0, 0), 1.0E-9D);
        assertEquals(90.0D,
                ShenronPhase3HazardRules.explosionDamage(40, 0), 1.0E-9D);
        assertEquals(0.0D,
                ShenronPhase3HazardRules.explosionDamage(Double.NaN, 0), 1.0E-9D);
    }

    @Test
    void blackHoleCountsEachCapturedObjectWithoutAnUnspecifiedCap() {
        assertEquals(90.0D,
                ShenronPhase3HazardRules.explosionDamage(40, -1), 1.0E-9D);
        assertEquals(198.0D,
                ShenronPhase3HazardRules.explosionDamage(40, 3), 1.0E-9D);
        assertEquals(36090.0D,
                ShenronPhase3HazardRules.explosionDamage(40, 1000), 1.0E-9D);
    }
}
