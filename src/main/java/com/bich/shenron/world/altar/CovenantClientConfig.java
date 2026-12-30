package com.bich.shenron.world.altar;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CovenantClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REDUCED;
    public enum RealityQuality {
        LOW(400,64), MEDIUM(1000,128), HIGH(2000,192), ULTRA(4000,256),
        DEFAULT(1000,128); // Existing configuration files
        public final int particles, range;
        RealityQuality(int particles, int range) { this.particles = particles; this.range = range; }
    }
    public static final ModConfigSpec.BooleanValue ADAPTIVE_FPS;
    public static final ModConfigSpec.IntValue DYNAMIC_LIGHT_BUDGET;
    public enum VisualQuality {
        LOW, MEDIUM, HIGH, ULTRA, BALANCED, CINEMATIC;

        public VisualQuality canonical() {
            return this == BALANCED ? MEDIUM : this == CINEMATIC ? ULTRA : this;
        }
    }
    public enum ShaderEnhancements { AUTO, OFF, SAFE }
    public enum GuardianQuality { LOW, MEDIUM, HIGH, ULTRA }
    public static final ModConfigSpec.EnumValue<VisualQuality> VISUAL_QUALITY;
    public static final ModConfigSpec.EnumValue<ShaderEnhancements> SHADER_ENHANCEMENTS;
    public static final ModConfigSpec.DoubleValue PARTICLE_DENSITY, ATMOSPHERE_INTENSITY, EMISSIVE_INTENSITY;
    public static final ModConfigSpec.EnumValue<GuardianQuality> GUARDIAN_QUALITY, DOMAIN_QUALITY;
    public static final ModConfigSpec.BooleanValue ABYSSAL_MUSIC;
    public static final ModConfigSpec.DoubleValue ABYSSAL_SHAKE;
    public static final ModConfigSpec.DoubleValue GUARDIAN_AURA;
    public static final ModConfigSpec.BooleanValue REALITY_EFFECTS, REALITY_DISTORTION, REALITY_SHAKE, REALITY_REDUCED_FLASH;
    public static final ModConfigSpec.EnumValue<RealityQuality> REALITY_PARTICLES, REALITY_LIGHTNING;
    public static final ModConfigSpec.DoubleValue REALITY_VOLUME;
    public static final ModConfigSpec.IntValue REALITY_RANGE;
    public enum GatewayQuality {
        LOW(400, 96, 1, 5), MEDIUM(900, 144, 2, 3), HIGH(1800, 210, 3, 2), ULTRA(3500, 240, 5, 1);
        public final int particles, distance, arcs, lightTicks;
        GatewayQuality(int particles, int distance, int arcs, int lightTicks) {
            this.particles = particles;
            this.distance = distance;
            this.arcs = arcs;
            this.lightTicks = lightTicks;
        }
    }
    public static final ModConfigSpec.EnumValue<GatewayQuality> GATEWAY_QUALITY;
    public static final ModConfigSpec.DoubleValue GATEWAY_SHAKE;
    public static final ModConfigSpec.BooleanValue GATEWAY_LIGHTS, GATEWAY_REDUCED_FLASH;
    public static final ModConfigSpec.DoubleValue AUDIO_MASTER, AUDIO_COMBAT, AUDIO_RELIC, AUDIO_RITUAL, AUDIO_PORTAL,
            AUDIO_THUNDER, AUDIO_ENVIRONMENT, AUDIO_REALM, AUDIO_WHISPERS, AUDIO_RANGE, AUDIO_PEAK;
    public static final ModConfigSpec.BooleanValue REDUCE_BASS, REDUCE_HORROR;

    static {
        var builder = new ModConfigSpec.Builder();
        REDUCED = builder.comment("Lower ritual mesh detail and particles, and disable ritual camera shake.")
                .define("reducedEffects", false);
        builder.push("cinematicMaterials");
        VISUAL_QUALITY = builder.defineEnum("visualQuality", VisualQuality.MEDIUM);
        SHADER_ENHANCEMENTS = builder.comment("SAFE keeps color-only post effects and skips depth sampling. OFF disables cinematic post effects.")
                .defineEnum("shaderEnhancements", ShaderEnhancements.AUTO);
        DYNAMIC_LIGHT_BUDGET = builder.comment("Maximum simultaneous emissive halos, including the gateway. Zero disables them.")
                .defineInRange("dynamicLightBudget", 20, 0, 48);
        PARTICLE_DENSITY = builder.defineInRange("particleDensity", .75, 0, 1);
        ATMOSPHERE_INTENSITY = builder.defineInRange("atmosphereIntensity", .78, 0, 1);
        EMISSIVE_INTENSITY = builder.defineInRange("emissiveIntensity", .82, 0, 1);
        builder.pop();
        builder.push("guardianCombat");
        ABYSSAL_MUSIC = builder.define("abyssalMusic", true);
        ABYSSAL_SHAKE = builder.defineInRange("abyssalShake", 1.0, 0.0, 1.0);
        GUARDIAN_QUALITY = builder.defineEnum("quality", GuardianQuality.MEDIUM);
        DOMAIN_QUALITY = builder.defineEnum("domainQuality", GuardianQuality.MEDIUM);
        GUARDIAN_AURA = builder.defineInRange("auraIntensity", .85, 0, 1);
        builder.pop();
        builder.push("realityPhenomena");
        REALITY_EFFECTS = builder.define("enabled", true);
        REALITY_DISTORTION = builder.define("distortion", true);
        REALITY_SHAKE = builder.define("cameraShake", true);
        REALITY_REDUCED_FLASH = builder.define("reducedFlashing", false);
        ADAPTIVE_FPS = builder.define("adaptiveFPS", true);
        REALITY_PARTICLES = builder.defineEnum("particleQuality", RealityQuality.MEDIUM);
        REALITY_LIGHTNING = builder.defineEnum("lightningQuality", RealityQuality.MEDIUM);
        REALITY_VOLUME = builder.defineInRange("volume", .8, 0, 1);
        REALITY_RANGE = builder.defineInRange("renderDistance", 256, 64, 350);
        builder.pop();
        builder.push("unknownGateway");
        GATEWAY_QUALITY = builder.defineEnum("quality", GatewayQuality.HIGH);
        GATEWAY_LIGHTS = builder.define("dynamicLighting", true);
        GATEWAY_REDUCED_FLASH = builder.define("reducedFlashing", false);
        GATEWAY_SHAKE = builder.defineInRange("cameraShakeScale", .8, 0, 1);
        builder.pop();
        builder.push("cinematicAudio");
        AUDIO_MASTER = builder.translation("shenronvoid.configuration.cinematicAudio.master")
                .defineInRange("master", 1.0, 0, 1);
        AUDIO_COMBAT = builder.defineInRange("combat", 1.0, 0.0, 1.0);
        AUDIO_RELIC = builder.translation("shenronvoid.configuration.cinematicAudio.relic")
                .defineInRange("relic", .75, 0, 1);
        AUDIO_RITUAL = builder.translation("shenronvoid.configuration.cinematicAudio.ritual")
                .defineInRange("ritual", .90, 0, 1);
        AUDIO_PORTAL = builder.translation("shenronvoid.configuration.cinematicAudio.portal")
                .defineInRange("portal", .40, 0, 1);
        AUDIO_THUNDER = builder.translation("shenronvoid.configuration.cinematicAudio.thunder")
                .defineInRange("thunder", .75, 0, 1);
        AUDIO_ENVIRONMENT = builder.translation("shenronvoid.configuration.cinematicAudio.environment")
                .defineInRange("environment", .55, 0, 1);
        AUDIO_REALM = builder.translation("shenronvoid.configuration.cinematicAudio.unknownRealm")
                .defineInRange("unknownRealm", .50, 0, 1);
        AUDIO_WHISPERS = builder.translation("shenronvoid.configuration.cinematicAudio.whispers")
                .defineInRange("whispers", .25, 0, 1);
        REDUCE_BASS = builder.translation("shenronvoid.configuration.cinematicAudio.reduceBass")
                .define("reduceBass", false);
        REDUCE_HORROR = builder.translation("shenronvoid.configuration.cinematicAudio.reduceHorror")
                .define("reduceHorror", false);
        AUDIO_RANGE = builder.translation("shenronvoid.configuration.cinematicAudio.dynamicRange")
                .defineInRange("dynamicRange", 1.0, 0, 1);
        AUDIO_PEAK = builder.translation("shenronvoid.configuration.cinematicAudio.peakLimit")
                .defineInRange("peakLimit", .95, .1, 1);
        builder.pop();
        SPEC = builder.build();
    }

    private CovenantClientConfig() { }
}
