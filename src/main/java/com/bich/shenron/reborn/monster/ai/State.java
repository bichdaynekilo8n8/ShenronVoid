package com.bich.shenron.reborn.monster.ai;

public enum State {
    OBSERVE, MANEUVER, PREPARE, COMMIT, EXECUTE, EXIT, RECOVERY, TRANSITION;

    public enum Result { RUNNING, COMPLETED, CANCELLED, FAILED, INTERRUPTED }
    public enum Flight {
        PATROL, HIGH_ALTITUDE_ORBIT, LOW_ALTITUDE_HUNT, TOWER_WEAVING, SAFE_LANDING, SAFE_TAKEOFF, EMERGENCY_ESCAPE,
        TACTICAL_ORBIT, INTERCEPT, PURSUIT, DIVE_ATTACK, EVASIVE_FLIGHT, STRAFING,
        REPOSITION, CRYSTAL_DEFENSE, TACTICAL_RETREAT, GROUND_COMBAT, RECOVERY
    }

    static int interval(int phase) {
        return phase == 1 ? 6 : phase == 2 ? 3 : 2;
    }

    public static Result approach(long elapsed, boolean ready) {
        if (elapsed >= 120) return Result.FAILED;
        return ready ? Result.COMPLETED : Result.RUNNING;
    }
}
