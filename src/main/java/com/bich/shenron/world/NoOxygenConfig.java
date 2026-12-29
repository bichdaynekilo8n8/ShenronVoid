package com.bich.shenron.world;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class NoOxygenConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue DAMAGE;
    public static final ModConfigSpec.IntValue INTERVAL_TICKS;

    static {
        var builder = new ModConfigSpec.Builder();
        DAMAGE = builder.comment("Health points per No Oxygen pulse. Two points equal one heart. Zero disables damage.")
                .defineInRange("damage", 1.0, 0.0, 1024.0);
        INTERVAL_TICKS = builder.comment("Active Survival or Adventure ticks between damage pulses in The Unknown Realm.")
                .defineInRange("intervalTicks", 600, 1, 72000);
        SPEC = builder.build();
    }

    private NoOxygenConfig() { }
}
