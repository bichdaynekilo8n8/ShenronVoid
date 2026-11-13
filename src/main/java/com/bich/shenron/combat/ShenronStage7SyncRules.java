package com.bich.shenron.combat;

/** Pure network gating on REAL server world ticks; independent of accelerated AI ticks. */
public final class ShenronStage7SyncRules {
    private ShenronStage7SyncRules() { }

    /** Keep moving field visuals current; stationary ones need only a rare heartbeat. */
    public static boolean fieldUpdate(long now, long lastSent, double distanceSquared) {
        return lastSent < 0 || now < lastSent || now - lastSent >= 40
                || (Double.isFinite(distanceSquared) && distanceSquared >= 4.0D);
    }

    /** Reject delayed starts after a stop, old casts and expired snapshots. */
    public static boolean acceptFieldStart(long now, long start, long end,
                                           long currentStart, long cancelledStart) {
        return start >= 0 && end > now && start <= end
                && start >= currentStart && start > cancelledStart;
    }

    /** Immediately notify laser phase and armor break; otherwise coalesce HUD deltas. */
    public static boolean lindverHudUpdate(long now, long lastSent,
                                           float previousArmor, float previousMaximum,
                                           int previousLaser, float armor, float maximum, int laser) {
        if (lastSent < 0 || now < lastSent) return true;
        if (previousLaser != laser || (previousArmor > 0 && armor <= 0)) return true;
        if (now - lastSent >= 40) return true;
        return now - lastSent >= 5 && (Math.abs(previousArmor - armor) >= 0.01F
                || Math.abs(previousMaximum - maximum) >= 0.01F);
    }
}
