package com.bich.shenron.world.fracture;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import static com.bich.shenron.world.fracture.GuardianCombatConfig.*;

/** Immutable, server-configured snapshots. An in-flight attack keeps the profile it started with. */
public record WitherPhaseProfile(int phase, double damage, double cooldownScale, double windupScale,
                                 int decision, int recovery, int sideCooldown, double speed, double acceleration,
                                 double bodyTurn, double headTurn, double chargeSpeed, int maxCombo) {
    private static final WitherPhaseProfile[] DEFAULTS = {
            new WitherPhaseProfile(1, 1, 1, 1, 5, 12, 52, .62, .075, 12, 15, 0, 2),
            new WitherPhaseProfile(2, 1.2, .82, .85, 4, 9, 40, .74, .095, 15, 19, 1.65, 3),
            new WitherPhaseProfile(3, 1.4, .65, .70, 3, 6, 30, .88, .12, 18, 23, 1.95, 4)
    };
    private static final Values[] VALUES = new Values[3];
    private record Table(WitherPhaseProfile[] phases, float second, float third) {}
    private static final Table INITIAL = new Table(DEFAULTS, .70F, .35F);
    private static volatile Table profiles = INITIAL;
    private static ModConfigSpec.DoubleValue phaseTwoHealth, phaseThreeHealth;

    public static WitherPhaseProfile of(int phase) {
        return profiles.phases[Math.clamp(phase, 1, 3) - 1];
    }

    static int advance(float ratio, int previous) {
        var snapshot = profiles;
        return Math.max(Math.clamp(previous, 1, 3), ratio <= snapshot.third ? 3 : ratio <= snapshot.second ? 2 : 1);
    }

    public static boolean powered(float ratio, boolean latched) {
        return ratio <= .50F || latched && ratio < .53F;
    }

    int cooldown(GuardianAttack skill) {
        int base = GuardianCombatConfig.cooldown(skill);
        if (skill == GuardianAttack.LIGHTNING)
            base = Math.max(base, SPEC.isLoaded() ? LIGHTNING_INTERVAL.get() : 480);
        return Math.max(1, (int)Math.round(base * cooldownScale));
    }

    int windup(GuardianAttack skill, boolean dangerous) {
        int minimum = switch (skill) {
            case CHARGE -> 12;
            case SKULLS -> dangerous ? 20 : 10;
            case LASER -> 32;
            case BARRAGE -> 34;
            case POSSESSION -> 16;
            case LIGHTNING -> 18;
            default -> 0;
        };
        int base = skill == GuardianAttack.SKULLS && !dangerous ? 20 : skill.windup;
        return Math.max(minimum, (int)Math.round(base * windupScale));
    }

    static void define(ModConfigSpec.Builder builder) {
        phaseTwoHealth = builder.defineInRange("phaseTwoHealth", .70, .10, .99);
        phaseThreeHealth = builder.comment("Fraction of max health, capped below phaseTwoHealth.")
                .defineInRange("phaseThreeHealth", .35, .01, .98);
        for (int i = 0; i < 3; i++) VALUES[i] = new Values(builder, DEFAULTS[i]);
    }

    static void register(IEventBus bus) {
        bus.addListener((ModConfigEvent.Loading e) -> refresh(e));
        bus.addListener((ModConfigEvent.Reloading e) -> refresh(e));
        bus.addListener((ModConfigEvent.Unloading e) -> {
            if (e.getConfig().getSpec() == SPEC) profiles = INITIAL;
        });
    }

    private static void refresh(ModConfigEvent e) {
        if (e.getConfig().getSpec() != SPEC) return;
        float second = phaseTwoHealth.get().floatValue();
        profiles = new Table(new WitherPhaseProfile[]{VALUES[0].read(1), VALUES[1].read(2), VALUES[2].read(3)},
                second, Math.min(second - .01F, phaseThreeHealth.get().floatValue()));
    }

    // Existing witherAI keys remain authoritative for phase one, chargeSpeed for the first charge phase.
    private static final class Values {
        final ModConfigSpec.DoubleValue damage, cooldown, windup, speed, acceleration, body, head, charge;
        final ModConfigSpec.IntValue decision, recovery, side, combo;

        Values(ModConfigSpec.Builder b, WitherPhaseProfile p) {
            boolean first = p.phase == 1;
            b.push("phase" + p.phase);
            var stats = stats(RelicEnergy.DESTRUCTION);
            damage = first ? b.defineInRange("damage", p.damage, .1, 5)
                    : p.phase == 2 ? stats.phaseTwo() : stats.phaseThree();
            cooldown = b.defineInRange("cooldownMultiplier", p.cooldownScale, .25, 3);
            windup = b.defineInRange("windupMultiplier", p.windupScale, .4, 2);
            speed = first ? SPEED : b.defineInRange("flightSpeed", p.speed, .12, 1.2);
            acceleration = first ? ACCELERATION : b.defineInRange("acceleration", p.acceleration, .015, .25);
            body = first ? TURN : b.defineInRange("turnDegrees", p.bodyTurn, 3, 32);
            head = first ? HEAD_TURN : b.defineInRange("headDegrees", p.headTurn, 4, 32);
            charge = p.phase == 3 ? b.defineInRange("chargeSpeed", p.chargeSpeed, .6, 2.5) : RUSH_SPEED;
            decision = first ? DECISION : b.defineInRange("decisionTicks", p.decision, 2, 12);
            recovery = first ? GLOBAL_DELAY : b.defineInRange("recoveryTicks", p.recovery, 4, 40);
            side = first ? SIDE_DELAY : b.defineInRange("sideHeadCooldown", p.sideCooldown, 20, 120);
            combo = b.defineInRange("maxCombo", p.maxCombo, 1, 6);
            b.pop();
        }

        WitherPhaseProfile read(int phase) {
            return new WitherPhaseProfile(phase, damage.get(), cooldown.get(), windup.get(), decision.get(),
                    recovery.get(), side.get(), speed.get(), acceleration.get(), body.get(), head.get(),
                    phase == 1 ? 0 : charge.get(), combo.get());
        }
    }
}
