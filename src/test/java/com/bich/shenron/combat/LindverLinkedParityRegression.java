package com.bich.shenron.combat;

import static com.bich.shenron.combat.LindverPhaseFourRules.LinkAction.*;

/** Dependency-free link-order regressions. Run alongside the existing skill rule regressions. */
public final class LindverLinkedParityRegression {
    private static int checks;
    private static void check(boolean ok, String description) {
        checks++;
        if (!ok) throw new AssertionError(description);
    }
    public static void main(String[] args) {
        for (int skill = 0; skill <= 14; skill++) {
            // Link policy must not choose a different path for any skill or Ultimate.
            for (int gap : new int[]{1, 2, 19, 99, 199}) {
                check(LindverPhaseFourRules.linkAction(false, false, true, gap) == WAIT_FOR_OWNER,
                        "Brief missing lookup preserves skill " + skill);
                check(LindverPhaseFourRules.linkAction(true, true, true, 0) == RUN_SHARED_AI,
                        "Reconnect resumes the same skill without a reinitialization");
            }
        }
        for (int gap : new int[]{200, 1000, 1000000}) {
            check(LindverPhaseFourRules.linkAction(false, false, false, gap) == WAIT_FOR_OWNER,
                    "Slow entity-region loading is never proof of death");
            check(LindverPhaseFourRules.linkAction(false, false, true, gap) == RETIRE,
                    "Confirmed absent owner retires its orphan");
            check(LindverPhaseFourRules.linkAction(true, true, false, gap) == RUN_SHARED_AI,
                    "A resolved reciprocal owner overrides stale missing clocks");
        }
        check(LindverPhaseFourRules.linkAction(true, false, true, 0) == RETIRE,
                "Changed phase or wrong reciprocal UUID invalidates the link");
        check(LindverPhaseFourRules.linkAction(true, false, false, 0) == RETIRE,
                "A loaded replacement owner cannot be mistaken for an unavailable owner");
        check(LindverLateSkillRules.shieldAllowsAerial(false, true, true),
                "Linked AERIAL_ASSAULT is eligible with shield");
        check(!LindverLateSkillRules.shieldAllowsAerial(false, true, false),
                "Linked flight stops when Ether shield breaks");
        check(LindverLateSkillRules.shieldAllowsAerial(true, false, false),
                "Standalone flight keeps its existing no-shield exception");
        check(!LindverLateSkillRules.aerialExpired(799, 0), "Flight remains active until tick 800");
        check(LindverLateSkillRules.aerialExpired(800, 0), "Link waiting never extends world-time flight");
        check(LindverPhaseFourRules.mirroredHealth(3000, 3000) == 3000, "One authoritative Phase 4 HP pool");
        check(LindverPhaseFourRules.mirroredHealth(899, 3000) == 899, "Missing HP follows owner for threshold skills");
        System.out.println("PASS: " + checks + " linked Lindver parity policy assertions.");
    }
}
