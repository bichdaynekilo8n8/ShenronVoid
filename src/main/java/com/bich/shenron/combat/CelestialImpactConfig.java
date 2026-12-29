package com.bich.shenron.combat;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Local accessibility preferences; never synced from the server. */
public final class CelestialImpactConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue INTENSITY;
    public static final ModConfigSpec.BooleanValue FLASH;
    static {
        var builder = new ModConfigSpec.Builder();
        INTENSITY = builder.comment("Skill 33 cinematic intensity. 0 disables the added effect.")
                .defineInRange("intensity", 1.0, 0.0, 1.0);
        FLASH = builder.comment("Increase the brief, localized impact highlight.",
                        "False keeps the subdued world-space shockwave. Original skill VFX are unaffected.")
                .define("flash", true);
        SPEC = builder.build();
    }
    private CelestialImpactConfig() { }
}
