package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.BEDConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private final ModConfigSpec.DoubleValue difficulty, aggression, adaptation, horizon, cooldown, speed;
    private final ModConfigSpec.BooleanValue debug;
    private final ModConfigSpec.IntValue stall;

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
        b.pop(2);
    }

    double learning(int phase) {
        return BEDConfig.num(adaptation)*BEDConfig.num(difficulty)*(phase == 1 ? .32 : phase == 2 ? .72 : 1);
    }
    double prediction(int phase) {
        return Math.min(18, BEDConfig.num(horizon)*BEDConfig.num(difficulty)*(.46 + phase*.18));
    }
    double pace() { return BEDConfig.num(aggression); }
    double recovery() { return BEDConfig.num(cooldown)/Math.sqrt(pace()); }
    public double speed() { return BEDConfig.num(speed); }
    int stall() { return BEDConfig.num(stall); }
    boolean debug() { return BEDConfig.on(debug); }
}
