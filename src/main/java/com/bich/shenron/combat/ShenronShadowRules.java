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

    /** Native skills 2-13 are offensive, including chain, trap and dragon shadow. */
    public static boolean isLindverAttack(int skill) {
        return skill >= 2 && skill <= 13;
    }

    /** World-time leases remain bounded even while Temporal Dominion slows an entity. */
    public static boolean leaseExpired(long now, long born, long lifetime) {
        return lifetime <= 0 || now < born || now - born >= lifetime;
    }

    /** Returns an index into weights; nonpositive entries are never selected. */
    public static int weightedIndex(int[] weights, int roll) {
        if (weights == null || roll < 0) return -1;
        for (int index = 0; index < weights.length; index++) {
            int weight = Math.max(0, weights[index]);
            if (roll < weight) return index;
            roll -= weight;
        }
        return -1;
    }

    /** Same sector test as the native giant sword; only the linear dimensions grow. */
    public static boolean insideCleave(double dx, double dz, double minY, double maxY,
                                       double forwardX, double forwardZ) {
        return ShenronSwordRules.inSector(dx,dz,minY,maxY,forwardX,forwardZ,MULTIPLIER);
    }

    public static float opacity(float elapsed) {
        return (float)(.5 * ShenronSwordRules.opacity(elapsed));
    }
}
