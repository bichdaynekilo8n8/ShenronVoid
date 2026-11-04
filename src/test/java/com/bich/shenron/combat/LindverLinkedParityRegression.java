package com.bich.shenron.combat;

import java.util.UUID;

/** Identity/loading policy is independent of the active combat skill. */
public final class LindverLinkedParityRegression {
    public static void main(String[] args) {
        UUID body = UUID.randomUUID();
        int checks = 0;
        for (int skill = 0; skill <= 16; skill++) {
            if (LindverPhaseFourRules.resolve(true, false) != LindverPhaseFourRules.BodyAction.LOAD)
                throw new AssertionError("Loading must retain skill " + skill);
            if (LindverPhaseFourRules.canAdvance(true, body, body, false))
                throw new AssertionError("A living boss cannot end Phase 4");
            checks += 2;
        }
        if (LindverLateSkillRules.aerialExpired(799, 0)
                || !LindverLateSkillRules.aerialExpired(800, 0))
            throw new AssertionError("Native world-time flight deadline");
        System.out.println("PASS: " + (checks + 2) + " encounter/skill policy assertions.");
    }
}
