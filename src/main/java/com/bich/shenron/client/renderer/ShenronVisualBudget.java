package com.bich.shenron.client.renderer;

/** Side-effect-free visual budgets: never used by combat, damage, or AI. */
public final class ShenronVisualBudget {
    private ShenronVisualBudget() { }

    static int skillLimit(PhotonSkillVfx.Priority priority) {
        return switch (priority) {
            case DECORATION -> 100;
            case BODY -> 384;
            case CUE -> 448;
        };
    }

    static boolean visible(PhotonSkillVfx.Priority priority, boolean reduced, double distance, double reach) {
        if (priority == PhotonSkillVfx.Priority.DECORATION) return !reduced && distance <= 48 + reach;
        return distance <= 116 + reach;
    }

    /** Distant effects retain their silhouette without rendering every detail. */
    public static int segments(double distanceSquared) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0) return 0;
        if (distanceSquared <= 72.0D * 72.0D) return 64;
        if (distanceSquared <= 128.0D * 128.0D) return 32;
        return distanceSquared <= 160.0D * 160.0D ? 16 : 0;
    }

    /** Warning -> committed effect -> release, with no residual frame after expiry. */
    public static float envelope(double age, double duration, double fadeIn, double fadeOut) {
        if (!Double.isFinite(age) || !Double.isFinite(duration) || duration <= 0
                || age < 0 || age >= duration) return 0.0F;
        double arrival = fadeIn > 0 ? Math.min(1.0D, age / fadeIn) : 1.0D;
        double departure = fadeOut > 0 ? Math.min(1.0D, (duration - age) / fadeOut) : 1.0D;
        return (float) Math.max(0.0D, Math.min(arrival, departure));
    }

    public static int alpha(int fullAlpha, float envelope) {
        if (!Float.isFinite(envelope)) return 0;
        return Math.max(0, Math.min(255, Math.round(Math.max(0, fullAlpha)
                * Math.max(0.0F, Math.min(1.0F, envelope)))));
    }
}
