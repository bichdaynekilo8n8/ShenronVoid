package com.bich.shenron.combat;

/** Pure rules shared by the live channel, renderer and standalone regressions. */
public final class LindverUltimateLaserRules {
    public static final int CHARGE_TICKS = 100, FIRE_TICKS = 60, TOTAL_TICKS = 160;
    public static final int NATIVE_AIM_LOCK_TICKS=CHARGE_TICKS-10;
    public static final int PULSE_INTERVAL = 10, COOLDOWN_TICKS = 200;
    public static final double RANGE = 36.0D, RADIUS = 1.35D;
    private LindverUltimateLaserRules() { }

    public static boolean firing(long age) { return age >= CHARGE_TICKS && age < TOTAL_TICKS; }
    public static boolean pulse(long age) { return firing(age) && (age - CHARGE_TICKS) % PULSE_INTERVAL == 0; }
    /** A vanished/dead target cancels even after the bearing was locked. */
    public static boolean mustCancelForTarget(long age, boolean validTarget, boolean inChargeRange) {
        return !validTarget || (age <= CHARGE_TICKS && !inChargeRange);
    }
    public static float damage(float maximumHealth) {
        return (float) Math.min(Float.MAX_VALUE,
                99.0D + 0.99D * (Float.isFinite(maximumHealth) ? Math.max(0.0D, maximumHealth) : 0.0D));
    }
    /** Absorption consumes the SAME pulse budget; never subtract the full value twice. */
    public static float healthAfter(float health, float absorption, float amount) {
        return Math.max(0.0F, health - Math.max(0.0F, amount - Math.max(0.0F, absorption)));
    }

    /** Exact separating-axis test: finite beam prism vs world AABB, including start-inside. */
    public static boolean intersects(double[] center, double[][] axes, double length,
                                     double[] boxMin, double[] boxMax) {
        if (length <= 0.0D) return false;
        double[] half = {RADIUS, RADIUS, length * 0.5D};
        double[] boxHalf = new double[3], delta = new double[3];
        for (int i = 0; i < 3; i++) {
            boxHalf[i] = (boxMax[i] - boxMin[i]) * 0.5D;
            delta[i] = (boxMax[i] + boxMin[i]) * 0.5D - center[i];
        }
        for (int i = 0; i < 3; i++) {
            double[] world = new double[3]; world[i] = 1.0D;
            if (separated(world, delta, half, axes, boxHalf)) return false;
            if (separated(axes[i], delta, half, axes, boxHalf)) return false;
            for (int j = 0; j < 3; j++) {
                double[] other = new double[3]; other[j] = 1.0D;
                double[] cross = {axes[i][1]*other[2]-axes[i][2]*other[1],
                        axes[i][2]*other[0]-axes[i][0]*other[2],
                        axes[i][0]*other[1]-axes[i][1]*other[0]};
                if (separated(cross, delta, half, axes, boxHalf)) return false;
            }
        }
        return true;
    }
    private static boolean separated(double[] axis, double[] delta, double[] half,
                                      double[][] axes, double[] boxHalf) {
        double projection = 0, beamRadius = 0, boxRadius = 0;
        for (int i = 0; i < 3; i++) {
            projection += delta[i]*axis[i];
            boxRadius += boxHalf[i]*Math.abs(axis[i]);
            double dot = 0;
            for (int j = 0; j < 3; j++) dot += axes[i][j]*axis[j];
            beamRadius += half[i]*Math.abs(dot);
        }
        return Math.abs(projection) > beamRadius + boxRadius + 1.0E-7D;
    }
}
