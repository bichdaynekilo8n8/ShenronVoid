package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.BEDConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private final ModConfigSpec.DoubleValue difficulty, aggression, adaptation, horizon, cooldown, speed;
    private final ModConfigSpec.BooleanValue debug;
    private final ModConfigSpec.IntValue stall;
    private final java.util.EnumMap<Action,ModConfigSpec.BooleanValue> moves=new java.util.EnumMap<>(Action.class);

    public Config(ModConfigSpec.Builder b) {
        b.push("ender_dragon.intelligence");
        difficulty = b.defineInRange("difficulty", 1.0, .5, 1.5);
        aggression = b.defineInRange("aggression", 1.0, .5, 1.5);
        adaptation = b.defineInRange("adaptation", 1.0, 0.0, 1.5);
        horizon = b.defineInRange("prediction_ticks", 13.0, 0.0, 18.0);
        cooldown = b.defineInRange("cooldown_scale", 1.0, .65, 3.0);
        speed = b.defineInRange("flight_speed", 1.25, .65, 1.8);
        stall = b.defineInRange("stall_interval_ticks", 5, 4, 10);
        debug = b.define("debug", false);
        b.push("maneuvers");
        for (Action a:Action.values()) if (a.maneuver()) moves.put(a,b.define(a.key,true));
        b.pop(3);
    }

    double learning(int phase) {
        return BEDConfig.num(adaptation)*BEDConfig.num(difficulty)*(phase == 1 ? .35 : phase == 2 ? .70 : 1);
    }
    double prediction(int phase) {
        return Math.min(phase==1?9:phase==2?13:18,
                BEDConfig.num(horizon)*BEDConfig.num(difficulty)*(phase==1?.62:phase==2?.90:1.23));
    }
    double pace() { return BEDConfig.num(aggression); }
    double recovery() { return BEDConfig.num(cooldown)/Math.sqrt(pace()); }
    public boolean enabled(Action a) { return !a.maneuver() || BEDConfig.on(moves.get(a)); }

    public static double patrolSpeed(int phase) { return phase==1?1.15:phase==2?1.40:1.65; }
    public static double diveSpeed(int phase) { return phase==1?1.85:phase==2?2.25:2.65; }
    public static double cooldownScale(int phase) { return phase==1?1:phase==2?.55:.25; }

    public double flightSpeed(int phase) { return patrolSpeed(phase)*speed()/1.25; }
    public double attackSpeed(int phase) { return diveSpeed(phase)*speed()/1.25; }
    public double speed() { return BEDConfig.num(speed); }
    int stall() { return BEDConfig.num(stall); }
    boolean debug() { return BEDConfig.on(debug); }
}
