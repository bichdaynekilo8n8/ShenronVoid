package com.bich.shenron.entity.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShenronCombatSpatialPolicyTest {
    private static ShenronTacticalRules.Situation at(double horizontal, double height, boolean sight) {
        return new ShenronTacticalRules.Situation(Math.hypot(horizontal, height), horizontal,
                height, sight, 0.35, 0.2, false, true, height > 2, 3,
                ShenronCombatMemory.Profile.EMPTY);
    }

    @Test void curseSelectionMatchesItsActualBoxInEveryInheritedPhase() {
        assertTrue(ShenronTacticalRules.suitable("AREA_CURSE", at(15, 15, true)));
        assertFalse(ShenronTacticalRules.suitable("AREA_CURSE", at(15.01, 0, true)));
        assertFalse(ShenronTacticalRules.suitable("AREA_CURSE", at(0, 15.01, true)));
    }

    @Test void pursuitDoesNotOfferGroundControlAgainstHighFlyingTargets() {
        assertFalse(ShenronTacticalRules.suitable("ABYSS_NOVA", at(3, 8, true)));
        assertFalse(ShenronTacticalRules.suitable("COUNTER_BURST", at(3, 8, true)));
        assertFalse(ShenronTacticalRules.suitable("RADIAL_SLASH", at(3, 8, true)));
        assertTrue(ShenronTacticalRules.suitable("PHASE3_BEAM", at(3, 8, true)));
    }

    @Test void rangedAttacksRespectVisibilityAndRealRange() {
        for (String skill : new String[]{"INHERITED_SLASH", "AIR_SLASH_BARRAGE",
                "GIANT_ARROW", "PHASE3_BEAM", "VOID_ORB"}) {
            assertFalse(ShenronTacticalRules.suitable(skill, at(10, 0, false)), skill);
            assertFalse(ShenronTacticalRules.suitable(skill, at(49, 0, true)), skill);
            assertTrue(ShenronTacticalRules.suitable(skill, at(10, 0, true)), skill);
        }
    }

    @Test void invalidSpatialSamplesCannotStartSkills() {
        assertFalse(ShenronTacticalRules.suitable("AREA_CURSE", at(Double.NaN, 0, true)));
        assertFalse(ShenronTacticalRules.suitable("VOID_ORB", at(Double.POSITIVE_INFINITY, 0, true)));
        assertFalse(ShenronTacticalRules.suitable("AREA_CURSE", at(-1, 0, true)));
    }
}
