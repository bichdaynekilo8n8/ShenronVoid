package com.bich.shenron.combat;

/** Shared mechanics and visual bounds for the Phase 3 hazards. */
public final class ShenronPhase3HazardRules {
    public static final double TORNADO_HALF_WIDTH = 3.5D;
    public static final double TORNADO_BELOW_BASE = 2.0D;
    public static final double TORNADO_ABOVE_BASE = 10.0D;
    public static final double TORNADO_CORE_RADIUS = 1.75D;
    public static final int TORNADO_DAMAGE_INTERVAL = 10;
    public static final int BLACK_HOLE_TICKS = 140;
    public static final int BLACK_HOLE_COLLAPSE_TICKS = 12;
    public static final int BLACK_HOLE_QUIET_TICKS = 3;
    public static final double BLACK_HOLE_PULL_RADIUS = 4.0D;
    public static final double BLACK_HOLE_BLAST_RADIUS = 8.0D;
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
