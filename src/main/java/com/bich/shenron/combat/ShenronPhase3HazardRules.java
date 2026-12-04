package com.bich.shenron.combat;

/** Shared mechanics and visual bounds for the Phase 3 hazards. */
public final class ShenronPhase3HazardRules {
    public static final double TORNADO_HALF_WIDTH = 3.5D;
    public static final double TORNADO_BELOW_BASE = 2.0D;
    public static final double TORNADO_ABOVE_BASE = 10.0D;
    public static final double TORNADO_CORE_RADIUS = 1.75D;
    public static final int TORNADO_DAMAGE_INTERVAL = 10;
    public static final float TORNADO_MAGIC_DAMAGE = 6.0F;
    public static final int BLACK_HOLE_TICKS = 140;
    public static final int BLACK_HOLE_COLLAPSE_TICKS = 12;
    public static final int BLACK_HOLE_QUIET_TICKS = 3;
    public static final double BLACK_HOLE_PULL_RADIUS = 4.0D;
    public static final double BLACK_HOLE_BLAST_RADIUS = 8.0D;
    public static final double VOID_ORB_RANGE = 24.0D;
    public static final double VOID_ORB_SPEED = 0.45D;
    public static final double VOID_ORB_MUZZLE = 1.6D;
    public static final double VOID_ORB_INNER = 1.5D;
    public static final double VOID_ORB_MIDDLE = 3.0D;
    public static final double VOID_ORB_BLAST = 6.0D;
    private ShenronPhase3HazardRules() { }

    public static final float BLACK_HOLE_MAGIC_PER_TICK = 2.0F;
    public static final float BLACK_HOLE_VOID_PER_TICK = 1.0F;
    public static final double BLACK_HOLE_DETONATION_BASE = 10.0D;

    public static double voidOrbRadius(double travelled) {
        return 1.25D + 1.75D * Math.clamp(travelled / VOID_ORB_RANGE, 0, 1);
    }

    public static double explosionDamage(double actualDamage, int captured) {
        if (!Double.isFinite(actualDamage)) return 0.0D;
        return (BLACK_HOLE_DETONATION_BASE + 2.0D * Math.max(0.0D, actualDamage))
                * (1.0D + 0.40D * Math.max(0, captured));
    }
}
