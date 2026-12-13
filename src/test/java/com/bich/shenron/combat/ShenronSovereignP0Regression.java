package com.bich.shenron.combat;

import com.bich.shenron.temporal.TemporalClock;
import com.bich.shenron.temporal.TemporalDomainClock;

import java.util.HashSet;
import java.util.Set;

/** Bootstrap-free Phase-5 contracts. World and multiplayer tests still require NeoForge. */
public final class ShenronSovereignP0Regression {
    private static int checks;
    private ShenronSovereignP0Regression() { }

    private static void check(boolean ok, String context) {
        checks++;
        if (!ok) throw new AssertionError(context);
    }

    public static void main(String[] args) {
        String[] names = ShenronPhase5Rules.commandNames();
        check(names.length == 36, "Phase 5 numbered catalog");
        Set<String> unique = new HashSet<>();
        for (int id = 1; id <= names.length; id++) {
            String name = ShenronPhase5Rules.commandForId(id);
            if (id == 4) {
                check(name == null, "old Phase-2 shadow is not inherited");
                continue;
            }
            check(name != null && unique.add(name), "unique valid skill #" + id);
            check(ShenronPhase5Rules.skillWeight(name.toUpperCase(java.util.Locale.ROOT)) > 0,
                    "nonzero priority #" + id);
        }
        check(ShenronPhase5Rules.commandForId(0) == null, "invalid ID 0");
        check(ShenronPhase5Rules.commandForId(37) == null, "invalid ID 37");
        check("phase5_mirror".equals(ShenronPhase5Rules.commandForId(25)), "skill 25");
        check("absolute_command".equals(ShenronPhase5Rules.commandForId(34)), "skill 34");
        check("reality_inversion".equals(ShenronPhase5Rules.commandForId(36)), "skill 36");

        int[] mask = new int[12];
        for (int skill = 2; skill <= 13; skill++) {
            boolean legal = ShenronShadowRules.isLindverAttack(skill);
            check(legal,
                    "allow native offensive skill " + skill);
            mask[skill - 2] = legal ? 1 : 0;
        }
        for (int pick = 0; pick < 12; pick++) {
            int index = ShenronShadowRules.weightedIndex(mask, pick);
            check(index >= 0 && ShenronShadowRules.isLindverAttack(index + 2),
                    "skill 19 selects an allowed native attack");
        }
        check(!ShenronShadowRules.isLindverAttack(14), "native ultimate forbidden in shade");
        check(ShenronPhase5Rules.sameMirrorSkill("GIANT_SWORD", "QUEUED_GIANT_SWORD"),
                "queued mirror collision");
        check(ShenronPhase5Rules.sameMirrorSkill("GIANT_SWORD", "GIANT_SWORD"),
                "active mirror collision");
        check(!ShenronPhase5Rules.sameMirrorSkill("GIANT_SWORD", "SKY_LASERS"),
                "independent sibling skills allowed");

        check(AbsoluteCommandRules.COMMAND_COUNT == 10, "all ten absolute commands");
        check(AbsoluteCommandRules.ENFORCEMENT_TICKS == 100 && AbsoluteCommandRules.CAST_TICKS == 180,
                "100-tick enforcement within the 180-tick cast");
        check(AbsoluteCommandRules.PENALTY_TICKS == 600, "600-tick restoration lease");
        check(AbsoluteCommandRules.inside(64, -64), "128-by-128 footprint boundary");
        check(!AbsoluteCommandRules.inside(64.01, 0), "outside command footprint");
        check(AbsoluteCommandRules.healthEscrow(20, 20) == 10, "50 percent max HP escrow");
        check(AbsoluteCommandRules.healthEscrow(20, 6) == 5, "never remove last HP");
        check(AbsoluteCommandRules.healthEscrow(Float.NaN, 20) == 0,
                "invalid maximum cannot drain HP");

        check(TemporalClock.DURATION == 240, "skill 23 keeps its 240 world ticks");
        check(TemporalDomainClock.CAST == 160, "skill 30 uses 160 real charge ticks");
        check(TemporalDomainClock.DURATION == 120, "skill 30 lease expires");
        check(RealityRules.INVERSION_TICKS == 140, "skill 36 exactly 140 ticks");
        for (int age = 0; age < 200; age++) {
            boolean slowing = age < TemporalDomainClock.DURATION;
            check(TemporalDomainClock.active(age, 0) == slowing,
                    "time-30 boundary " + age);
            double rate = TemporalDomainClock.rate(age);
            check(Double.isFinite(rate) && rate >= 0 && rate <= 1,
                    "time-30 finite rate " + age);
            if (age >= TemporalDomainClock.RAMP && age < TemporalDomainClock.DURATION)
                check(TemporalDomainClock.shouldSkip(age, age, false),
                        "time-30 complete freeze " + age);
            if (age >= TemporalDomainClock.DURATION)
                check(!TemporalDomainClock.shouldSkip(age, age, false),
                        "time-30 releases slowed entities " + age);
        }
        check(RealityRules.reflectedRate(0.4, 0.6) > 0.19D,
                "skill 36 reflects movement without stored modifiers");
        check(RealityRules.rageHealth(5000, 900) == 5000,
                "Final Rage recovers to full without Phase-5 side effects");
        System.out.println("Shenron Sovereign P0: PASS (" + checks + " checks)");
    }
}
