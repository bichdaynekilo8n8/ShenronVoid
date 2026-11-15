package com.bich.shenron.combat;

/** Pure Phase-3 Black Hole numbers; avoids sharing unrelated Lindver tuning. */
public final class ShenronPhase3HazardRules {
    public static final double TORNADO_CORE_RADIUS = 1.75D;
    private ShenronPhase3HazardRules() { }

    public static final double BLACK_HOLE_MAGIC_PER_TICK = 2.0D;
    public static final double BLACK_HOLE_VOID_PER_TICK = 1.0D;
    public static final double BLACK_HOLE_DETONATION_BASE = 10.0D;

    public static double explosionDamage(double attackScale, double actualDamage, int caughtEnemies) {
        if (!Double.isFinite(attackScale) || attackScale <= 0.0D
                || !Double.isFinite(actualDamage)) return 0.0D;
        return (BLACK_HOLE_DETONATION_BASE * attackScale + 2.0D * Math.max(0.0D, actualDamage))
                * (1.0D + 0.40D * Math.max(0, caughtEnemies));
    }
}
