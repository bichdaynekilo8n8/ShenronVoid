package com.bich.shenron.world.fracture.abyssal;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WRConfig {
    public static ModConfigSpec.DoubleValue damageMultiplier;
    public static ModConfigSpec.DoubleValue maxSingleHitFraction;
    public static ModConfigSpec.DoubleValue projectileDamageReduction;
    public static ModConfigSpec.DoubleValue slamRadius;
    public static ModConfigSpec.BooleanValue enableBurrow;
    public static ModConfigSpec.BooleanValue enableBeam;
    public static ModConfigSpec.BooleanValue enableEcho;
    public static ModConfigSpec.BooleanValue enableSeize;
    public static ModConfigSpec.BooleanValue enableLeap;
    public static ModConfigSpec.BooleanValue enableGrasp;
    public static ModConfigSpec.BooleanValue enableHarvest;
    public static ModConfigSpec.BooleanValue enableTotems;
    public static ModConfigSpec.BooleanValue enableSpikes;
    public static ModConfigSpec.BooleanValue enableMinions;
    public static ModConfigSpec.IntValue minionsPerSummon;
    public static ModConfigSpec.IntValue maxMinions;
    public static ModConfigSpec.DoubleValue staggerDamageMultiplier;

    public static ModConfigSpec.IntValue memoryTicks, navigationTicks, decisionTicks, switchTicks, spawnLifetime;
    public static ModConfigSpec.DoubleValue prediction;
    public static ModConfigSpec.BooleanValue debugAI;

    public static void define(ModConfigSpec.Builder builder) {
        builder.push("abyssal");
        damageMultiplier = builder.defineInRange("damageMultiplier", 1.0, 0.1, 10.0);
        maxSingleHitFraction = builder.defineInRange("maxSingleHitFraction", 0.08, 0.01, 1.0);
        projectileDamageReduction = builder.defineInRange("projectileDamageReduction", 0.4, 0.0, 1.0);
        slamRadius = builder.defineInRange("slamRadius", 9.0, 3.0, 24.0);
        enableBurrow = builder.define("enableBurrow", true);
        enableBeam = builder.define("enableBeam", true);
        enableEcho = builder.define("enableEcho", true);
        enableSeize = builder.define("enableSeize", true);
        enableLeap = builder.define("enableLeap", true);
        enableGrasp = builder.define("enableGrasp", true);
        enableHarvest = builder.define("enableHarvest", true);
        enableTotems = builder.define("enableTotems", true);
        enableSpikes = builder.define("enableSpikes", true);
        enableMinions = builder.define("enableMinions", true);
        minionsPerSummon = builder.defineInRange("minionsPerSummon", 3, 0, 12);
        maxMinions = builder.defineInRange("maxMinions", 6, 0, 24);
        staggerDamageMultiplier = builder.defineInRange("staggerDamageMultiplier", 1.6, 1.0, 5.0);
        builder.push("predator");
        memoryTicks = builder.defineInRange("memoryTicks", 320, 100, 1200);
        navigationTicks = builder.defineInRange("navigationTicks", 12, 4, 40);
        decisionTicks = builder.defineInRange("decisionTicks", 6, 2, 30);
        switchTicks = builder.defineInRange("switchTicks", 38, 10, 120);
        spawnLifetime = builder.defineInRange("spawnLifetime", 2400, 600, 12000);
        prediction = builder.defineInRange("prediction", .83, .1, .95);
        debugAI = builder.define("debug", false);
        com.bich.shenron.world.fracture.AbyssalTiming.define(builder);
        builder.pop();
        builder.pop();
    }
}
