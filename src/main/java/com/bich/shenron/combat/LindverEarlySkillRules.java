package com.bich.shenron.combat;

/** Skill 1-4 timing and geometry rules, independent of Minecraft for regression tests. */
public final class LindverEarlySkillRules {
    public static final int POSE_NONE = 0;
    public static final int POSE_POWER = 1;
    public static final int POSE_AIR_SLASH = 2;
    public static final int POSE_DRAGON_CHARGE = 3;
    public static final int POSE_DRAGON_RELEASE = 4;
    public static final int POSE_SHADOW_CHAIN = 5;

    private LindverEarlySkillRules() {}

    public static boolean crossed(double previous, double elapsed, double frame) {
        return Double.isFinite(previous) && Double.isFinite(elapsed)
                && previous < frame && elapsed >= frame;
    }

    public static boolean validVector(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    public static boolean validDirection(double x, double y, double z) {
        double square = x * x + y * y + z * z;
        return validVector(x, y, z) && square >= 0.8D && square <= 1.2D;
    }

    /** Two legs: the mesh reaches the locked victim position exactly on the hit frame. */
    public static double dashProgress(double elapsed, double spawn, double hit, double end) {
        if (elapsed <= spawn) return 0.0D;
        if (elapsed >= end) return 1.0D;
        if (elapsed <= hit) return 0.5D * (elapsed - spawn) / (hit - spawn);
        return 0.5D + 0.5D * (elapsed - hit) / (end - hit);
    }

    public static int stageSpawn(int stage) {
        return switch (stage) { case 1 -> 5; case 2 -> 22; case 3 -> 39; case 4 -> 57; case 5 -> 77; default -> -1; };
    }

    public static int stageHit(int stage) {
        return switch (stage) { case 1 -> 11; case 2 -> 27; case 3 -> 44; case 4 -> 62; case 5 -> 86; default -> -1; };
    }

    public static int stageDuration(int stage) { return stage == 1 || stage == 5 ? 12 : 10; }

    public static boolean cloudHitReady(long now, long start, long end, boolean hasLast, long last) {
        return now >= start + 10L && now <= end && (!hasLast || now - last >= 10L);
    }
}
