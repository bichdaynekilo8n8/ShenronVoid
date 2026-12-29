package com.bich.shenron.client.event;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class UnknownRealmAtmosphereConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.EnumValue<Quality> QUALITY;
    private static final ModConfigSpec.BooleanValue AMBIENT_SOUND;

    static {
        var builder = new ModConfigSpec.Builder();
        QUALITY = builder.comment("Unknown Realm atmosphere. LOW reduces the cached sky geometry and particles; OFF uses the original End-style atmosphere.")
                .defineEnum("quality", Quality.BALANCED);
        AMBIENT_SOUND = builder.comment("Play the occasional Unknown Realm wind, echoes and stone cracks.")
                .define("ambientSound", true);
        SPEC = builder.build();
    }

    private UnknownRealmAtmosphereConfig() { }

    static Quality quality() { return SPEC.isLoaded() ? QUALITY.get() : Quality.BALANCED; }

    static boolean enabled() { return quality() != Quality.OFF; }

    static boolean ambientSound() { return !SPEC.isLoaded() || AMBIENT_SOUND.get(); }

    enum Quality {
        OFF(0, 0, 0), LOW(8, 1, 0), BALANCED(5, 2, 1), HIGH(4, 3, 2);

        final int particleInterval;
        final int ambientParticles;
        final int altarParticles;

        Quality(int particleInterval, int ambientParticles, int altarParticles) {
            this.particleInterval = particleInterval;
            this.ambientParticles = ambientParticles;
            this.altarParticles = altarParticles;
        }
    }
}
