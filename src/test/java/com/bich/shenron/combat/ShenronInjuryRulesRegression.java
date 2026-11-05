package com.bich.shenron.combat;

/** Dependency-free arithmetic regression for the actual production rules. */
public final class ShenronInjuryRulesRegression {
    public static void main(String[] args) {
        check(ShenronInjuryRules.CHARGE_TICKS == 80);
        check(ShenronInjuryRules.IMPACT_TICK > 80);
        check(ShenronInjuryRules.DURATION_TICKS > ShenronInjuryRules.IMPACT_TICK);
        check(ShenronInjuryRules.EFFECT_TICKS == 160);
        check(ShenronInjuryRules.baseDamage(20) == 82);
        check(ShenronInjuryRules.baseDamage(1000) == 180);
        check(ShenronInjuryRules.baseDamage(-1) == 80);
        check(ShenronInjuryRules.baseDamage(Double.NaN) == 80);
        int amplifier = -1;
        for (int hits = 1; hits <= 100; hits++) {
            amplifier = ShenronInjuryRules.nextAmplifier(amplifier);
            check(amplifier == Math.min(9, hits - 1));
            check(Math.abs(ShenronInjuryRules.receivedMultiplier(amplifier)
                    - (1 + Math.min(10, hits) * .3)) < .00001);
        }
        check(ShenronInjuryRules.receivedMultiplier(9) == 4);
        check(ShenronInjuryRules.receivedMultiplier(Integer.MAX_VALUE) == 4);
        check(ShenronInjuryRules.nextAmplifier(Integer.MAX_VALUE) == 9);
        check(ShenronPhase5Rules.skillWeight("INJURY_PUNCH") == 890);
        check(ShenronPhase5Rules.skillWeight("INHERITED_SLASH") == 3000);
        System.out.println("PASS: 4-second charge, 8-second status, base damage, 10-stack cap and 890 weight");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
}
