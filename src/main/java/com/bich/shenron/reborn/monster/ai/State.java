package com.bich.shenron.reborn.monster.ai;

public enum State {
    OBSERVE, MANEUVER, PREPARE, COMMIT, EXECUTE, EXIT, RECOVERY, TRANSITION;

    public enum Result { RUNNING, COMPLETED, CANCELLED, FAILED, INTERRUPTED }
    public enum Flight {
        PATROL, HIGH_ALTITUDE_ORBIT, LOW_ALTITUDE_HUNT, TOWER_WEAVING, SAFE_LANDING, SAFE_TAKEOFF, EMERGENCY_ESCAPE,
        TACTICAL_ORBIT, INTERCEPT, PURSUIT, DIVE_ATTACK, EVASIVE_FLIGHT, STRAFING,
        REPOSITION, CRYSTAL_DEFENSE, TACTICAL_RETREAT, GROUND_COMBAT, RECOVERY
    }

    static int interval(int phase, long seed) {
        return switch (phase) {
            case 1 -> 8 + Math.floorMod(seed, 3);
            case 2 -> 5 + Math.floorMod(seed, 4);
            default -> 4 + Math.floorMod(seed, 2);
        };
    }

    public static Result approach(long elapsed, boolean ready) {
        if (elapsed >= 120) return Result.FAILED;
        return ready ? Result.COMPLETED : Result.RUNNING;
    }
}
