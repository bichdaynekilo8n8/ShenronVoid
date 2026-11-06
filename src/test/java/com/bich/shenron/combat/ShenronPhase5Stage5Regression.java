package com.bich.shenron.combat;

import com.bich.shenron.temporal.TemporalClock;

/** Dependency-free regression checks; run with Java 17+ until the full NeoForge build is available. */
public final class ShenronPhase5Stage5Regression {
    private static int assertions;

    private ShenronPhase5Stage5Regression() { }

    public static void main(String[] args) {
        // A: designer's Phase-5 selection weights and inherited attacks remain intact.
        check(ShenronPhase5Rules.skillWeight("INHERITED_SLASH") == 3000, "slash weight");
        check(ShenronPhase5Rules.skillWeight("INHERITED_HEAL") == 70, "heal weight");
        check(ShenronPhase5Rules.skillWeight("PHASE3_CLONES") == 400, "Phase-3 inheritance");
        check(ShenronPhase5Rules.skillWeight("SHADOW_CLONES") == 0, "no Phase-2 shadow duplication");

        // B: each listed summon is selectable, skill 19 roulette respects actual weights.
        for (String name : new String[]{"LINDVER_SHADOW", "GIANT_SHADOW", "LINDVER_SHADOW_ULTIMATE",
                "PHASE5_MIRROR", "WARDEN_SUMMON"})
            check(ShenronPhase5Rules.skillWeight(name) > 0, name + " missing");
        int[] weighted = {0, 3, 0, 7};
        for (int roll = 0; roll < 10; roll++)
            check(ShenronShadowRules.weightedIndex(weighted, roll) == (roll < 3 ? 1 : 3),
                    "shadow selection " + roll);
        check(ShenronShadowRules.weightedIndex(weighted, 10) == -1, "roll overflow");
        check(ShenronShadowRules.weightedIndex(weighted, -1) == -1, "negative roll");
        check(ShenronShadowRules.weightedIndex(new int[]{0, -5}, 0) == -1, "ineligible skill");
        check(!ShenronShadowRules.leaseExpired(1100, 1000, 101), "before expiry");
        check(ShenronShadowRules.leaseExpired(1101, 1000, 101), "exact expiry");
        check(ShenronShadowRules.leaseExpired(900, 1000, 101), "negative/reloaded clock");

        // C: the most expensive attacks are retained with their original base priorities.
        check(ShenronPhase5Rules.skillWeight("ABSOLUTE_ANNIHILATION") == 20, "skill 22");
        check(ShenronPhase5Rules.skillWeight("METEOR_SHOWER") == 400, "skill 26");
        check(ShenronPhase5Rules.skillWeight("CELESTIAL_ANNIHILATION") == 1, "skill 33");
        check(ShenronPhase5Rules.skillWeight("ABYSS_VORTEX") == 440, "skill 35");

        // D: 12-second world-time field, 140-tick inversion, rate reflection and Rage.
        check(TemporalClock.DURATION == 240, "skill 23 duration");
        check(TemporalClock.active(120, 360), "active interval");
        check(!TemporalClock.active(360, 360), "expired interval");
        check(RealityRules.INVERSION_TICKS == 140, "skill 36 duration");
        check(RealityRules.reflectedRate(0.4, 0.6) > 0.199999
                && RealityRules.reflectedRate(0.4, 0.6) < 0.200001, "speed buff reverses");
        check(RealityRules.reflectedRate(0.4, 0.1) > 0.699999
                && RealityRules.reflectedRate(0.4, 0.1) < 0.700001, "slow effect reverses");
        check(RealityRules.reflectedRate(0.2, 0.8) == 0.0, "rate never negative");
        check(RealityRules.reflectedRate(Double.NaN, 1.0) == 1.0, "invalid base safe");
        check(RealityRules.reflectedDamage(10.0F, 3.0F) == 17.0F, "defense reversal");
        check(RealityRules.rageHealth(6400.0F, 400) == 6400.0F, "Final Rage unaffected");

        System.out.println("ShenronPhase5Stage5Regression: PASS (" + assertions + " checks)");
    }

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
}
