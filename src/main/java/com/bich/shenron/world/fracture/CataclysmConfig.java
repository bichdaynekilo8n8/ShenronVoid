package com.bich.shenron.world.fracture;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.Locale;

import static com.bich.shenron.world.fracture.FracturePacket.Kind;

public final class CataclysmConfig {
    static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    static final ModConfigSpec.BooleanValue TERRAIN = BUILDER.comment("Allow falling ceiling fragments to dislodge loose gravel. No drops.")
            .define("terrainDestruction", false);
    static final ModConfigSpec.DoubleValue CAP = BUILDER.defineInRange("maxDamagePerSecond", 16., 0., 100.);
    static final ModConfigSpec.DoubleValue FORCE = BUILDER.defineInRange("forceMultiplier", 1., 0., 2.);
    static final ModConfigSpec.IntValue RAIN_EXPOSURE = BUILDER.defineInRange("rainExposureTicks",12,4,80);
    static final ModConfigSpec.IntValue FOG = BUILDER.defineInRange("fogExposureTicks", 80, 40, 600);
    static final EnumMap<Kind, Hit> HITS = new EnumMap<>(Kind.class);
    static final Hit SPLASH = new Hit("thunder_splash", "storm", 2, 4);
    public static final ModConfigSpec SPEC;

    static {
        add(Kind.VOID_THUNDERSTORM,"storm",6,14);
        add(Kind.VOID_FOG,"blight",1,2);
        add(Kind.BLACK_RAIN,"blight",1,2);
        add(Kind.SHADOW_INVASION,"specter",3,5);
        add(Kind.INFERNAL_ERUPTION,"magma",8,14);
        add(Kind.HELLFIRE_STORM,"magma",2,4);
        add(Kind.SOUL_ESCAPE,"specter",2,4);
        add(Kind.NETHER_CEILING_FRACTURE,"debris",4,10);
        add(Kind.LAVA_REVERSAL,"magma",4,8);
        add(Kind.VOID_HEARTBEAT,"pressure",2,4);
        add(Kind.ABYSS_LIGHTNING,"storm",8,14);
        add(Kind.VOID_SINGULARITY,"gravity",2,4);
        add(Kind.ABYSSAL_WATCHER,"gaze",4,6);
        add(Kind.REALITY_COLLAPSE,"rupture",8,16);
        add(Kind.TREMOR,"debris",2,4);
        add(Kind.CRACK,"rupture",3,6);
        SPEC = BUILDER.build();
    }

    private static void add(Kind kind, String type, int min, int max) {
        HITS.put(kind, new Hit(kind.name().toLowerCase(Locale.ROOT), type, min, max));
    }

    record Hit(ResourceKey<DamageType> type, ModConfigSpec.DoubleValue min, ModConfigSpec.DoubleValue max) {
        Hit(String path, String type, int low, int high) {
            this(ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("shenronvoid", "fracture_" + type)),
                    BUILDER.defineInRange(path + ".minimumHP", (double)low, 0, 100),
                    BUILDER.defineInRange(path + ".maximumHP", (double)high, 0, 100));
        }
        double damage(double roll) {
            double top = max.get();
            return top - (top - Math.min(min.get(),top)) * (1 - roll);
        }
    }

    private CataclysmConfig() {}
}
