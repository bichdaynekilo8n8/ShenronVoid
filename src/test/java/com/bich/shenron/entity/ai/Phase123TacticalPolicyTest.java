package com.bich.shenron.entity.ai;

import com.bich.shenron.combat.ShenronPhase3HazardRules;
import java.util.UUID;

/** Standalone regression smoke tests: run with `java ...Phase123TacticalPolicyTest`. */
public final class Phase123TacticalPolicyTest {
    private Phase123TacticalPolicyTest() { }
    private static int checks;

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }

    public static void main(String[] args) {
        var close = ShenronPhase1TacticalRules.select(2.5, 0, 0, 1, false,
                false, false, 0, null);
        check(close == ShenronPhase1TacticalRules.Action.VOID_SLASH, "close-range slash");
        check(ShenronPhase1TacticalRules.select(2.5, 0, 0, 1, false,
                true, false, 0, close) == ShenronPhase1TacticalRules.Action.ABYSS_STRIKE,
                "blocking counter");
        check(ShenronPhase1TacticalRules.select(18, 4, 0, 1, false,
                false, true, 0, null) == ShenronPhase1TacticalRules.Action.VOID_PULSE,
                "flying/distant opponent");
        check(ShenronPhase1TacticalRules.select(10, 0, 0.51, 0.2, true,
                false, false, 0, null) == ShenronPhase1TacticalRules.Action.PHASE1_HEAL,
                "urgent healing at safe distance");
        check(ShenronPhase1TacticalRules.select(2, 0, 0.51, 0.2, true,
                false, false, 0, null) != ShenronPhase1TacticalRules.Action.PHASE1_HEAL,
                "close pressure prevents healing");
        check(ShenronPhase1TacticalRules.select(2, 0, 0.51, 0.2, false,
                false, false, 0, null) != ShenronPhase1TacticalRules.Action.PHASE1_HEAL,
                "healing cooldown");

        ShenronCombatMemory memory = new ShenronCombatMemory();
        UUID target = UUID.randomUUID();
        memory.observe(target, 10, true, false, false);
        memory.beginMelee(target, 12, true);
        memory.resolveMelee(target, 16, true);
        memory.resolveTelegraph(target, 20, true);
        check(memory.profile(target, 21).dodges() == 2, "learn repeated dodges");
        check(memory.profile(target, 621).equals(ShenronCombatMemory.Profile.EMPTY),
                "expire stale memory");
        check(memory.size() == 0, "release old targets");

        var learned = new ShenronCombatMemory.Profile(3, 0.6, 0.5, 0.6);
        var single = new ShenronTacticalRules.Situation(8, 8, 0, true,
                0.35, 0.2, true, true, false, 1, learned);
        var crowd = new ShenronTacticalRules.Situation(8, 8, 0, true,
                0.35, 0.2, true, true, false, 4, learned);
        check(ShenronTacticalRules.utility("AREA_CURSE", crowd)
                > ShenronTacticalRules.utility("AREA_CURSE", single), "crowd control");
        check(ShenronTacticalRules.utility("GIANT_SWORD", crowd) < 1.0,
                "discourage unprotected sword casts");
        check(!ShenronTacticalRules.suitable("ABYSS_NOVA", single),
                "reject out-of-range nova");
        check(ShenronTacticalRules.suitable("INHERITED_SLASH", single),
                "inherited slash range");
        check(!ShenronTacticalRules.canChain(3, 2, true, true,
                true, false, true, true, 100, 120), "reject cross-phase chain");
        check(!ShenronTacticalRules.canChain(3, 3, true, false,
                true, false, true, true, 100, 120), "reject cooldown bypass");
        check(!ShenronTacticalRules.canChain(3, 3, true, true,
                true, true, true, true, 100, 120), "reject interrupted combos");
        check(ShenronTacticalRules.canChain(3, 3, true, true,
                true, false, true, true, 100, 120), "permit valid synergy");

        check(ShenronPhase3HazardRules.BLACK_HOLE_MAGIC_PER_TICK == 2.0D,
                "original magic pulse");
        check(ShenronPhase3HazardRules.BLACK_HOLE_VOID_PER_TICK == 1.0D,
                "original void pulse");
        check(Math.abs(ShenronPhase3HazardRules.explosionDamage(40, 3)
                - (10 + 80) * 2.2D) < 1.0E-8, "phase3 detonation formula");
        check(ShenronPhase3HazardRules.explosionDamage(Double.NaN, 2) == 0.0D,
                "reject invalid accumulated damage");
        System.out.println("Phase 1-3 tactical policy: PASS (" + checks + " checks)");
    }
}
