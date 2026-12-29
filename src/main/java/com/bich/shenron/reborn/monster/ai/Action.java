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
    RAIN("laser_rain", 30, Lane.SUPPORT);

    public enum Lane { LIGHT, HEAVY, REACTION, DEFENSE, SUPPORT }
    public final String key;
    public final int impact;
    public final Lane lane;

    Action(String key, int impact, Lane lane) {
        this.key = key;
        this.impact = impact;
        this.lane = lane;
    }

    public boolean melee() { return lane == Lane.REACTION; }
    public boolean projectile() { return this == PLASMA || this == FIREBALL; }
}
