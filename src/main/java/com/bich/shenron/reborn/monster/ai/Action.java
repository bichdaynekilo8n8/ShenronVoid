package com.bich.shenron.reborn.monster.ai;

/** Animation key, keyframe of the first effect and shared recovery lane. */
public enum Action {
    FIREBALL("attack_fireball", 11, Lane.LIGHT),
    BITE("attack_charge", 19, Lane.LIGHT),
    BUFFET("wing_buffet", 9, Lane.REACTION),
    SWEEP("tail_sweep", 14, Lane.REACTION),
    RAPT("rapt", 18, Lane.HEAVY),
    FRACAS("fracas", 23, Lane.HEAVY),
    GALE("wing_gale", 20, Lane.DEFENSE),
    PLASMA("plasma_barrage", 20, Lane.HEAVY),
    LASER("crystal_laser", 20, Lane.HEAVY),
    ORB("void_orb", 19, Lane.SUPPORT),
    RAIN("laser_rain", 30, Lane.SUPPORT),
    VOID_STRAFING_RUN("void_strafing_run", 28, 78, 1, 19, Lane.LIGHT),
    ECLIPSE_DIVE("eclipse_dive", 32, 83, 1, 24, Lane.HEAVY),
    CRYSTAL_RESONANCE("crystal_resonance", 44, 79, 2, 35, Lane.HEAVY),
    VOID_CYCLONE("void_cyclone", 99, 121, 2, 38, Lane.DEFENSE),
    ABYSSAL_SWEEP("abyssal_sweep", 24, 105, 2, 30, Lane.HEAVY),
    PREDATORS_FEINT("predators_feint", 29, 68, 2, 26, Lane.LIGHT),
    ETERNITY_CROSS("eternity_cross", 53, 125, 3, 50, Lane.HEAVY),
    FALL_OF_ETERNITY("fall_of_eternity", 72, 288, 3, 60, Lane.HEAVY);

    public enum Lane { LIGHT, HEAVY, REACTION, DEFENSE, SUPPORT }
    public final String key;
    public final int impact;
    public final Lane lane;
    public final int duration, minPhase, cooldown;

    Action(String key,int impact,int duration,int minPhase,int cooldown,Lane lane) {
        this.key=key;
        this.impact=impact;
        this.duration=duration;
        this.minPhase=minPhase;
        this.cooldown=cooldown;
        this.lane=lane;
    }

    Action(String key, int impact, Lane lane) {
        this(key,impact,0,thisPhase(key),0,lane);
    }

    private static int thisPhase(String key) {
        return switch (key) {
            case "laser_rain" -> 3;
            case "crystal_laser", "void_orb" -> 2;
            default -> 1;
        };
    }

    private static final Action[] ACTIONS = values();

    public static Action byKey(String key) {
        for (Action action : ACTIONS) if (action.key.equals(key)) return action;
        return null;
    }

    public boolean maneuver() { return duration>0; }
    public boolean movingCast() {
        return this==VOID_STRAFING_RUN || this==ECLIPSE_DIVE || this==VOID_CYCLONE
                || this==ABYSSAL_SWEEP || this==PREDATORS_FEINT || this==FALL_OF_ETERNITY;
    }
    public boolean goldenWindow() { return this==FALL_OF_ETERNITY || this==ETERNITY_CROSS || this==VOID_CYCLONE; }

    public boolean melee() { return lane == Lane.REACTION; }
    public boolean projectile() {
        return this==PLASMA || this==FIREBALL || this==VOID_STRAFING_RUN || this==PREDATORS_FEINT;
    }
}
