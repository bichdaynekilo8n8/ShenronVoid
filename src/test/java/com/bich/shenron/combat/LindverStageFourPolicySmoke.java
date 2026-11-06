package com.bich.shenron.combat;

import java.util.UUID;

/** JDK-only smoke test; also executable without NeoForge/Gradle. */
public final class LindverStageFourPolicySmoke {
    private static int checks;
    private static void check(boolean pass, String message) {
        checks++;
        if (!pass) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] weights = new int[14];
        for (int i = 0; i < 14; i++) weights[i] = 10;
        for (int i = 0; i < 14; i++) {
            check(LindverSkillSelectionRules.choose(i * 10, weights) == i,
                    "Skill weight " + i);
            weights[i] = 0;
            check(LindverSkillSelectionRules.choose(i * 10, weights) != i,
                    "Disabled skill " + i);
            weights[i] = 10;
        }
        check(LindverSkillSelectionRules.choose(140, weights) == -1, "Out-of-range roll");
        check(LindverSkillSelectionRules.eligibleWeight(100, 1, false) == 0, "Cooldown");
        check(LindverPassiveRules.firstHitOfCast(1, 0), "First Rage hit");
        check(!LindverPassiveRules.firstHitOfCast(1, 1), "No double Rage");
        UUID caster = UUID.randomUUID(), other = UUID.randomUUID();
        check(LindverPassiveRules.nextMark(6, 1000, 500, caster, caster, 501) == 7,
                "Mark burst");
        check(LindverPassiveRules.nextMark(0, 502, 501, caster, caster, 501) == -1,
                "Mark tombstone");
        check(LindverPassiveRules.nextMark(4, 600, 500, caster, other, 501) == 1,
                "Independent caster");
        check(LindverPassiveRules.burstDamage(1000, 500) == 90.0D, "Missing HP damage");
        check(LindverPassiveRules.missingHealthPercent(2250, 3000) == 25, "HP acceleration");
        check(LindverPassiveRules.missingHealthPercent(3000, 3000) == 0, "Full HP speed");
        UUID body = UUID.randomUUID();
        check(LindverPhaseFourRules.resolve(true, false)
                == LindverPhaseFourRules.BodyAction.LOAD, "Chunk unload never duplicates");
        check(!LindverPhaseFourRules.canAdvance(true, body, body, false), "No phantom win");
        check(LindverPhaseFourRules.canAdvance(true, body, body, true), "Confirmed death");
        check(!LindverPhaseFourRules.canAdvance(false, body, body, true), "Exactly once");
        System.out.println("PASS: " + checks + " Lindver Phase 4 policy checks.");
    }
}
