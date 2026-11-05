package com.bich.shenron.combat;

/** Shared, side-independent contract for the two Phase-5 shadow casts. */
public final class ShenronShadowRules {
    public static final float GIANT_SCALE = 18.0F;
    public static final double MULTIPLIER = 15.0D;
    // Native skill 5 currently uses 30 blocks horizontally and vertically.
    public static final double RANGE = 30.0D * MULTIPLIER;
    public static final double VERTICAL_RANGE = 30.0D * MULTIPLIER;
    public static final double HALF_ANGLE = 18.0D;
    public static final int CAST_TICKS = 200;
    public static final int LOCK_TICK = 180;
    public static final int IMPACT_TICK = 199;
    public static final int FADE_TICKS = 32;
    public static final int END_TICK = ShenronSwordRules.FADE_END;

    private ShenronShadowRules() { }

    public static boolean isLindverAttack(int skill) { return skill >= 2 && skill <= 13; }

    /** Same sector test as the native giant sword; only the linear dimensions grow. */
    public static boolean insideCleave(double dx, double dz, double minY, double maxY,
                                       double forwardX, double forwardZ) {
        return ShenronSwordRules.inSector(dx,dz,minY,maxY,forwardX,forwardZ,MULTIPLIER);
    }

    public static float opacity(float elapsed) {
        return (float)(.5 * ShenronSwordRules.opacity(elapsed));
    }
}
