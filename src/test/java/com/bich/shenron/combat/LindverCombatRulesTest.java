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
    void onlyCurrentPhaseFourAvatarSurvivesReconciliation() {
        UUID expected = UUID.randomUUID();
        assertFalse(LindverCombatRules.shouldRetireLinkedAvatar(
                true, expected, expected));
        assertTrue(LindverCombatRules.shouldRetireLinkedAvatar(
                true, expected, UUID.randomUUID()));
        assertTrue(LindverCombatRules.shouldRetireLinkedAvatar(
                false, expected, expected));
        assertTrue(LindverCombatRules.shouldRetireLinkedAvatar(
                true, null, expected));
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
    void blackHoleSplitsTotalDamageIntoTwoEqualComponents() {
        assertEquals(50.0D,
                LindverCombatRules.blackHoleDamageComponent(100.0D), 1.0E-9D);
        assertEquals(0.0D,
                LindverCombatRules.blackHoleDamageComponent(-10.0D), 1.0E-9D);
    }

    @Test
    void blackHoleCaptureMultiplierIsBounded() {
        assertEquals(1.0D,
                LindverCombatRules.blackHoleCapturedMultiplier(-1), 1.0E-9D);
        assertEquals(2.2D,
                LindverCombatRules.blackHoleCapturedMultiplier(3), 1.0E-9D);
        assertEquals(5.0D,
                LindverCombatRules.blackHoleCapturedMultiplier(1000), 1.0E-9D);
    }
}
