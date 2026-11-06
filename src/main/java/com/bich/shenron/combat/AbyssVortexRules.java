package com.bich.shenron.combat;

/** Shared, dependency-free geometry for the rendered funnel and server hit tests. */
public final class AbyssVortexRules {
    public static final int DURATION = 1200, EFFECT_DURATION = 200, DAMAGE_INTERVAL = 10;
    public static final double PULL_RADIUS = 40, HEIGHT = 28, SPEED = .045D;
    public static final float DAMAGE = 12F;
    private AbyssVortexRules() { }
    public static double envelope(double age, double remaining) {
        double t = Math.max(0, Math.min(1, Math.min(age / 20D, remaining / 20D)));
        return t * t * (3 - 2 * t);
    }
    public static double coreRadius(double height) { return 3 + 7.5D * Math.max(0, Math.min(1, height / HEIGHT)); }
    public static double pull(double distance) {
        double t = Math.max(0, Math.min(1, 1 - distance / PULL_RADIUS));
        return .008D * t + .18D * t * t;
    }
    public static double horizontalDistanceSqr(double x, double z, double minX, double maxX, double minZ, double maxZ) {
        double dx = Math.max(minX - x, Math.max(0, x - maxX));
        double dz = Math.max(minZ - z, Math.max(0, z - maxZ));
        return dx * dx + dz * dz;
    }
    public static boolean coreIntersects(double distanceSqr, double minY, double maxY, double visibility) {
        if (maxY < 0 || minY > HEIGHT * visibility || visibility <= 0) return false;
        double radius = coreRadius(Math.min(HEIGHT, maxY / visibility)) * visibility;
        return distanceSqr <= radius * radius;
    }
}
