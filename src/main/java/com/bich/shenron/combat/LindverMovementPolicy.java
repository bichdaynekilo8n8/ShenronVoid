package com.bich.shenron.combat;

/** Pure movement decisions. No attack weights, timings or damage live here. */
public final class LindverMovementPolicy {
    public enum State {
        IDLE, APPROACH, RETREAT, HOLD, ORBIT, EVADE, LANDING, SKILL, SUMMONING, STUNNED
    }

    private LindverMovementPolicy() {}

    /** Hysteresis prevents alternating approach/retreat at the edge of spear range. */
    public static State choose(State previous, double distance, double heightDifference,
                               boolean visible, boolean evade, boolean orbit) {
        if (!Double.isFinite(distance) || !Double.isFinite(heightDifference)) return State.IDLE;
        if (evade && distance < 7.0D && visible) return State.EVADE;
        if (Math.abs(heightDifference) > 1.6D || !visible) return State.APPROACH;
        if (distance < 4.8D || (previous == State.RETREAT && distance < 5.3D))
            return State.RETREAT;
        if (distance > 6.2D || (previous == State.APPROACH && distance > 5.8D))
            return State.APPROACH;
        return orbit ? State.ORBIT : State.HOLD;
    }

    public static boolean useRunAnimation(boolean wasRunning, double speed) {
        return Double.isFinite(speed) && speed > (wasRunning ? 0.22D : 0.28D);
    }
}
