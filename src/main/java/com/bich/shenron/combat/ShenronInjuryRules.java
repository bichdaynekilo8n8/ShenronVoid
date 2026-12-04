package com.bich.shenron.combat;

/** Shared balance and bounded arithmetic for Phase-5 skill 18. */
public final class ShenronInjuryRules {
    public static final int CHARGE_TICKS = 80;
    public static final int IMPACT_TICK = 84;
    public static final int DURATION_TICKS = 100;
    public static final int EFFECT_TICKS = 160;
    public static final int MAX_STACKS = 10;
    public static final double PULL_RADIUS = 16;
    public static final double REACH = 4.5;
    public static final double HIT_HALF_ANGLE = Math.toRadians(55);
    private ShenronInjuryRules() { }
    public static int nextAmplifier(int previous) {
        return previous < 0 ? 0 : Math.min(MAX_STACKS - 1, Math.min(MAX_STACKS - 1, previous) + 1);
    }
    public static float receivedMultiplier(int amplifier) {
        return 1.0F + .30F * (Math.max(0, Math.min(MAX_STACKS - 1, amplifier)) + 1);
    }
    public static double baseDamage(double maximumHealth) {
        return 80 + (Double.isFinite(maximumHealth) ? Math.max(0, maximumHealth) * .10 : 0);
    }
}
