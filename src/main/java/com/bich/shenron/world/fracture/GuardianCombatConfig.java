package com.bich.shenron.world.fracture;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.Locale;

public final class GuardianCombatConfig {
    public static final ModConfigSpec SPEC;
    private record Tuning(ModConfigSpec.BooleanValue enabled, ModConfigSpec.IntValue cooldown,
                          ModConfigSpec.DoubleValue range, ModConfigSpec.DoubleValue damage) { }
    private static final EnumMap<GuardianAttack, Tuning> ATTACKS = new EnumMap<>(GuardianAttack.class);
    private static final ModConfigSpec.IntValue MINIONS;
    private static final ModConfigSpec.DoubleValue STEAL;
    static final ModConfigSpec.DoubleValue SPEED, ACCELERATION, TURN, PURSUIT, LASER_TURN, PRECISION,
            BLUE_DAMAGE, REFLECT_DAMAGE, SPLASH, BLUE_SPLASH, RUSH_SPEED, SIGHT, HEAD_TURN, LIGHTNING_FINALE;
    static final ModConfigSpec.IntValue LOCAL_CAP, WORLD_CAP, LASER_INTERVAL, DECISION, GLOBAL_DELAY,
            SIDE_DELAY, GROUND_TICKS, LIGHTNING_INTERVAL, COMBO_DELAY;
    static final ModConfigSpec.BooleanValue DEBUG;

    public static boolean balanced(net.minecraft.world.entity.ai.attributes.AttributeInstance instance) {
        return instance.hasModifier(GuardianEncounter.ATTRIBUTES);
    }
    static final List<Holder<Attribute>> ATTRIBUTES = List.of(Attributes.MAX_HEALTH, Attributes.ARMOR,
            Attributes.ARMOR_TOUGHNESS, Attributes.ATTACK_DAMAGE, Attributes.KNOCKBACK_RESISTANCE);
    private static final EnumMap<RelicEnergy, Stats> STATS = new EnumMap<>(RelicEnergy.class);

    record Stats(ModConfigSpec.DoubleValue hp, ModConfigSpec.DoubleValue armor, ModConfigSpec.DoubleValue toughness,
                 ModConfigSpec.DoubleValue attack, ModConfigSpec.DoubleValue phaseTwo, ModConfigSpec.DoubleValue phaseThree) {
        double value(Holder<Attribute> attribute, int players) {
            if (attribute.equals(Attributes.MAX_HEALTH)) return Math.min(1_000_000, hp.get() * (1 + .5 * (players - 1)));
            if (attribute.equals(Attributes.ARMOR)) return armor.get();
            if (attribute.equals(Attributes.ARMOR_TOUGHNESS)) return toughness.get();
            if (attribute.equals(Attributes.ATTACK_DAMAGE)) return attack.get();
            return 1;
        }
    }

    private static void stats(ModConfigSpec.Builder builder, RelicEnergy energy, double hp, double armor,
                              double toughness, double attack, double second, double third) {
        builder.push(energy.key());
        STATS.put(energy, new Stats(builder.defineInRange("maxHealth", hp, 20, 100_000),
                builder.defineInRange("armor", armor, 0, 30), builder.defineInRange("toughness", toughness, 0, 20),
                builder.defineInRange("attackDamage", attack, 0, 200),
                energy == RelicEnergy.ETERNITY ? null : builder.defineInRange("phaseTwoDamage", second, .1, 5),
                energy == RelicEnergy.ETERNITY ? null : builder.defineInRange("phaseThreeDamage", third, .1, 5)));
        builder.pop();
    }

    public static void addAttributes(net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent event) {
        for (var type : List.of(net.minecraft.world.entity.EntityType.WARDEN, net.minecraft.world.entity.EntityType.WITHER,
                net.minecraft.world.entity.EntityType.ENDER_DRAGON)) {
            for (var attribute : ATTRIBUTES)
                if (!event.has(type, attribute)) event.add(type, attribute);
        }
    }

    static Stats stats(RelicEnergy energy) { return STATS.get(energy); }

    public static float scaled(RelicEnergy energy, int phase, float damage) {
        if (energy == RelicEnergy.ABYSSAL) return (float)(damage * AbyssalTiming.phase(phase).directDamage());
        if (energy == RelicEnergy.DESTRUCTION) return (float)(damage * WitherPhaseProfile.of(phase).damage());
        if (phase == 1) return damage;
        var multiplier = phase == 2 ? com.bich.shenron.reborn.BEDConfig.DRAGON_PHASE2_DAMAGE
                : com.bich.shenron.reborn.BEDConfig.DRAGON_PHASE3_DAMAGE;
        return damage * (float)com.bich.shenron.reborn.BEDConfig.num(multiplier);
    }

    static {
        var builder = new ModConfigSpec.Builder();
        com.bich.shenron.world.fracture.abyssal.WRConfig.define(builder);
        builder.push("endgameAttributes");
        stats(builder, RelicEnergy.ABYSSAL, 1800, 20, 12, 28, 1.20, 1.40);
        stats(builder, RelicEnergy.DESTRUCTION, 2200, 12, 8, 22, 1.20, 1.40);
        stats(builder, RelicEnergy.ETERNITY, 1500, 16, 10, 24, 1.5, 2);
        builder.pop();
        MINIONS = builder.defineInRange("summonCap", 4, 0, 8);
        STEAL = builder.defineInRange("reincarnatedLifeSteal", .5, 0, 1);
        for (var attack : GuardianAttack.values()) {
            if (attack.cooldown == 0 && attack != GuardianAttack.SWIPE && !attack.abyssalTechnique()) continue;
            boolean wither = attack.ordinal() >= GuardianAttack.LASER.ordinal() && attack.ordinal() <= GuardianAttack.LIGHTNING.ordinal();
            builder.push((wither ? "reincarnated_" : "") + attack.name().toLowerCase(Locale.ROOT));
            boolean abyssal = attack.ordinal() >= GuardianAttack.SWIPE.ordinal();
            ATTACKS.put(attack, new Tuning(builder.define("enabled", true),
                    builder.defineInRange("cooldown", attack.cooldown, attack.cooldown == 0 ? 0 : 20, 2400),
                    abyssal ? null : builder.defineInRange("range", attack.range, 1, wither ? 128 : 52),
                    builder.defineInRange("baseDamage", attack.damage, 0, 200)));
            builder.pop();
        }
        builder.push("witherAI");
        SPEED = builder.defineInRange("flightSpeed", .62, .12, 1.2);
        ACCELERATION = builder.defineInRange("acceleration", .075, .015, .25);
        TURN = builder.defineInRange("turnDegrees", 12., 3., 32.);
        HEAD_TURN = builder.defineInRange("headDegrees", 15., 4., 32.);
        SIGHT = builder.defineInRange("detection", 128., 32., 128.);
        PURSUIT = builder.defineInRange("chaseDistance", 35., 20., 60.);
        RUSH_SPEED = builder.defineInRange("chargeSpeed", 1.65, .6, 2.5);
        LASER_TURN = builder.defineInRange("laserDegrees", 3.5, .5, 7.);
        LASER_INTERVAL = builder.defineInRange("laserInterval", 10, 10, 40);
        PRECISION = builder.comment("Prediction difficulty. Does not scale health or damage.")
                .defineInRange("prediction", .78, .25, .95);
        BLUE_DAMAGE = builder.defineInRange("blueSkullBaseDamage", 30., 0., 30.);
        REFLECT_DAMAGE = builder.defineInRange("reflectedBaseDamage", 40., 0., 60.);
        SPLASH = builder.defineInRange("splashBaseDamage", 16., 0., 30.);
        BLUE_SPLASH = builder.defineInRange("blueSplashBaseDamage", 22., 0., 30.);
        LIGHTNING_FINALE = builder.defineInRange("lightningFinaleBaseDamage", 30., 0., 200.);
        LOCAL_CAP = builder.defineInRange("projectilesPerBoss", 48, 3, 192);
        WORLD_CAP = builder.defineInRange("projectilesPerServer", 96, 3, 384);
        DECISION = builder.defineInRange("decisionTicks", 5, 3, 12);
        GLOBAL_DELAY = builder.defineInRange("recoveryTicks", 12, 6, 40);
        SIDE_DELAY = builder.defineInRange("sideHeadCooldown", 52, 24, 120);
        LIGHTNING_INTERVAL = builder.defineInRange("minLightningInterval", 480, 200, 1800);
        GROUND_TICKS = builder.defineInRange("groundedTicks", 100, 20, 400);
        COMBO_DELAY = builder.defineInRange("comboCooldown", 200, 100, 600);
        DEBUG = builder.define("debug", false);
        WitherPhaseProfile.define(builder);
        builder.pop();
        DomainConfig.define(builder);
        SPEC = builder.build();
    }

    private GuardianCombatConfig() { }

    static boolean enabled(GuardianAttack attack) { return !SPEC.isLoaded() || !ATTACKS.containsKey(attack) || ATTACKS.get(attack).enabled.get(); }
    static int cooldown(GuardianAttack attack) { return SPEC.isLoaded() && ATTACKS.containsKey(attack) ? ATTACKS.get(attack).cooldown.get() : attack.cooldown; }
    static double range(GuardianAttack attack) {
        Tuning tuning = ATTACKS.get(attack);
        return tuning != null && tuning.range != null && SPEC.isLoaded() ? tuning.range.get() : attack.range;
    }
    static float damage(GuardianAttack attack) {
        Tuning tuning = ATTACKS.get(attack);
        return tuning != null && tuning.damage != null && SPEC.isLoaded() ? tuning.damage.get().floatValue() : (float) attack.damage;
    }
    static int minions() { return SPEC.isLoaded() ? MINIONS.get() : 4; }
    static double steal() { return SPEC.isLoaded() ? STEAL.get() : .5; }
}
