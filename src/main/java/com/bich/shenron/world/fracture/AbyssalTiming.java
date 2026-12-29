package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.WRConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import static com.bich.shenron.world.fracture.AbyssalCombat.*;

/** One immutable set of Warden timings per synchronized guardian server configuration. */
public final class AbyssalTiming {
    private AbyssalTiming() {}

    public record Phase(double directDamage, double repeatedDamage, double navigationSpeed, double animationSpeed,
                        double cooldownScale, int recoveryMin, int recoveryMax, int decisionTicks, int navigationTicks,
                        int aimTicks, int targetHold, int stuckTicks, int maxCombo, int fullRecovery) {
        public int cooldown(int base) {
            return base <= 0 ? 0 : Math.max(1, (int)Math.round(base * cooldownScale));
        }

        public double damage(int skill) {
            return switch (logical(skill)) {
                case SWIPE, SPIKES, GRASP, HARVEST, TOTEMS, BEAM, SEIZE, FISSURE, BARRAGE, ENCLOSURE, CASCADE -> repeatedDamage;
                default -> directDamage;
            };
        }
    }

    private static final Phase[] DEFAULTS = {
            new Phase(1, 1, 1, 1, 1, 22, 32, 6, 12, 6, 38, 30, 2, 36),
            new Phase(1.20, 1.10, 1.18, 1.15, .85, 14, 22, 4, 8, 4, 30, 22, 3, 30),
            new Phase(1.40, 1.20, 1.40, 1.30, .72, 9, 15, 3, 6, 2, 22, 16, 4, 24)
    };
    private static final Values[] VALUES = new Values[3];
    private static final Table INITIAL = new Table(DEFAULTS);
    private static volatile Table table = INITIAL;

    private static final class Table {
        final Phase[] phases;
        final Timeline[][] tracks = new Timeline[3][STATE_COUNT];
        Table(Phase[] phases) {
            this.phases = phases;
            for (int p = 0; p < 3; ++p)
                for (int s = 0; s < STATE_COUNT; ++s) tracks[p][s] = track(s, p + 1, phases[p].animationSpeed);
        }
    }

    public static Phase phase(int phase) { return table.phases[Math.clamp(phase, 1, 3) - 1]; }

    public static Timeline timeline(int state, int phase) {
        return table.tracks[Math.clamp(phase, 1, 3) - 1][state >= 0 && state < STATE_COUNT ? state : NONE];
    }

    public static net.minecraft.world.phys.Vec3 chest(net.minecraft.world.phys.Vec3 feet) { return feet.add(0,2.2,0); }

    public static int barrageShots(int phase) { return Math.clamp(phase,2,3)+1; }

    /** Pulse index is zero-based. Returns -1 when this cast has no such pulse. */
    public static int pulse(int state, int phase, int index) {
        if (index < 0) return -1;
        var timeline = timeline(state,phase);
        return switch (state) {
            case BARRAGE -> index < barrageShots(phase) ? timeline.release()+barrageInterval(phase)*index : -1;
            case CASCADE -> index < 3 ? timeline.release()+14*index : index == 3 ? 68 : -1;
            case HEART -> index < 3 ? timeline.release()+15*index : -1;
            case SWIPE -> index == 0 ? timeline.release() : index == 1 ? timeline.at(26) : -1;
            case REND -> index == 0 ? timeline.release() : index == 1 && phase >= 3 ? timeline.at(34) : -1;
            default -> index == 0 ? timeline.impact() : -1;
        };
    }

    public static int barrageInterval(int phase) { return phase >= 3 ? 10 : 12; }

    public static int duration(int state, int phase) { return timeline(state, phase).duration(); }
    public static double sample(int state, int phase, double elapsed) { return timeline(state, phase).sample(elapsed); }

    public static int state(GuardianAttack attack, boolean impact) {
        if (impact && attack == GuardianAttack.LEAP) return LEAP_LAND;
        if (impact && attack == GuardianAttack.BURROW) return EMERGE_ATTACK;
        for (int i = 0; i < CLIPS.length; ++i) if (CLIPS[i] == attack) return i;
        return NONE;
    }

    /** All public milestones are server ticks. Authored frame zero runs on the cast's first server tick. */
    public static final class Timeline {
        private final int lock, release, impact, activeEnd, end;
        private final int[] at, frames;

        private Timeline(double speed, int lock, int release, int impact, int activeEnd, int end, int fixedFrom, int fixedTo, int... anchors) {
            this.lock = lock;
            this.release = release;
            this.impact = impact;
            this.activeEnd = activeEnd;
            this.end = end;
            at = new int[end + 1];
            // Time spent carrying, sweeping, listening, firing a barrage or in flight is wall-clock time.
            for (int f = 1; f <= end; ++f) {
                int fixed = Math.clamp(f - fixedFrom, 0, fixedTo - fixedFrom);
                at[f] = fixed + (int)Math.round((f - fixed) / speed);
            }
            int previousFrame = 0, previousTick = 0;
            for (int i = 0; i < anchors.length; i += 2) {
                int frame = anchors[i], tick = anchors[i+1];
                int offset = tick - at[frame];
                for (int f = previousFrame + 1; f < frame; f++)
                    at[f] = previousTick + (int)Math.round((tick - previousTick) * (f - previousFrame) / (double)(frame - previousFrame));
                for (int f = frame; f <= end; f++) at[f] += offset;
                previousFrame = frame;
                previousTick = tick;
            }
            frames = new int[at[end] + 1];
            for (int f = 0; f <= end; ++f) frames[at[f]] = f;
        }

        public int lock() { return lock < 0 ? -1 : at[lock]; }
        public int windup() { return release(); }
        public int release() { return at[release]; }
        public int impact() { return at[impact]; }
        public int activeEnd() { return at[activeEnd]; }
        public int recovery() { return duration() - activeEnd(); }
        public int duration() { return at[end]; }
        public int at(int frame) { return at[Math.clamp(frame, 0, end)]; }
        public int frame(int age) { return frames[Math.clamp(age, 0, duration())]; }
        int authoredLock() { return lock; }
        int authoredRelease() { return release; }
        int authoredImpact() { return impact; }
        int authoredActiveEnd() { return activeEnd; }
        int authoredEnd() { return end; }
        public double sample(double elapsed) {
            double t = Math.clamp(elapsed, 0, duration());
            int i = (int)t;
            return i == duration() ? end : frames[i] + (t - i) * (frames[i + 1] - frames[i]);
        }
    }

    // lock, release, impact, first recovery frame, end, fixed interval start/end.
    private static Timeline track(int state, int phase, double rate) {
        int p = phase - 1;
        return switch (state) {
            case SWIPE -> new Timeline(rate,10,12,12,27,40,0,0,12, new int[]{12,10,9}[p],26, new int[]{26,22,19}[p]);
            case ROAR -> new Timeline(rate,14,18,18,19,40,0,0,18,new int[]{18,16,14}[p]);
            case SLAM -> new Timeline(rate,18,24,24,40,50,0,0,24,new int[]{24,21,18}[p]);
            case SONIC -> new Timeline(rate,24,32,32,33,45,0,0,24,new int[]{24,20,16}[p],32,new int[]{32,28,24}[p]);
            case ECHO -> new Timeline(rate,20,20,44,45,50,20,44);
            case SPIKES -> new Timeline(rate,14,14,20,34,45,14,34,14,new int[]{14,12,10}[p]);
            case SEIZE -> new Timeline(rate,10,10,40,41,60,10,41,10,new int[]{10,10,9}[p]);
            case LEAP -> new Timeline(rate,10,10,29,29,60,10,60,10,new int[]{10,9,8}[p]);
            case LEAP_LAND -> new Timeline(rate,-1,0,0,18,30,0,0);
            case BURROW -> new Timeline(rate,25,25,25,110,111,25,111);
            case EMERGE_ATTACK -> new Timeline(rate,10,10,18,34,40,0,0);
            case BEAM -> new Timeline(rate,27,30,30,106,120,30,106,27,phase == 3 ? 24 : Math.min(27,(int)Math.round(27/rate)),30,phase == 3 ? 28 : (int)Math.round(30/rate));
            case TOTEMS -> new Timeline(rate,16,16,16,17,40,0,0,16,phase == 3 ? 13 : 16);
            case HARVEST -> new Timeline(rate,10,10,40,76,85,40,76,10,phase == 3 ? 8 : 10,40,new int[]{40,36,30}[p]);
            case GRASP -> new Timeline(rate,12,12,34,35,60,34,35,12,phase == 3 ? 9 : 10,34,new int[]{34,32,28}[p]);
            case REND -> new Timeline(1,12,16,16,36,48,0,0);
            case FISSURE -> new Timeline(1,16,22,22,43,56,0,0);
            case BARRAGE -> new Timeline(1,-1,26,26,phase == 3 ? 57 : 51,phase == 3 ? 70 : 65,0,0);
            case ENCLOSURE -> new Timeline(1,18,26,26,106,118,0,0);
            case CASCADE -> new Timeline(1,-1,30,30,74,92,0,0);
            case HEART -> new Timeline(1,-1,70,70,120,165,0,0);
            case STAGGER -> new Timeline(1,-1,0,0,70,70,0,0);
            case PHASE_ROAR -> new Timeline(1,-1,20,20,26,50,0,0);
            default -> new Timeline(1,-1,0,0,0,0,0,0);
        };
    }

    public static void define(ModConfigSpec.Builder builder) {
        for (int i = 0; i < VALUES.length; i++) VALUES[i] = new Values(builder, i);
    }

    public static void register(IEventBus bus) {
        bus.addListener((ModConfigEvent.Loading event) -> read(event));
        bus.addListener((ModConfigEvent.Reloading event) -> read(event));
        bus.addListener((ModConfigEvent.Unloading event) -> {
            if (event.getConfig().getSpec() == GuardianCombatConfig.SPEC) table = INITIAL;
        });
    }

    private static void read(ModConfigEvent event) {
        if (event.getConfig().getSpec() != GuardianCombatConfig.SPEC) return;
        var stats = GuardianCombatConfig.stats(RelicEnergy.ABYSSAL);
        table = new Table(new Phase[]{VALUES[0].read(VALUES[0].direct.get()),
                VALUES[1].read(stats.phaseTwo().get()), VALUES[2].read(stats.phaseThree().get())});
    }

    private static final class Values {
        final ModConfigSpec.DoubleValue direct, repeated, speed, animation, cooldown;
        final ModConfigSpec.IntValue min, max, decision, navigation, aim, hold, stuck, combo, recovery;
        Values(ModConfigSpec.Builder b, int index) {
            var p = DEFAULTS[index];
            b.push("phase" + (index + 1));
            // Preserve the existing phase 2/3 damage keys and phase 1 predator settings.
            direct = index == 0 ? b.defineInRange("directDamage", p.directDamage, .1, 5) : null;
            repeated = b.defineInRange("repeatedDamage", p.repeatedDamage, .1, 5);
            speed = b.defineInRange("navigationSpeed", p.navigationSpeed, .5, 2);
            animation = b.defineInRange("animationSpeed", p.animationSpeed, 1, 1.6);
            cooldown = b.defineInRange("cooldownScale", p.cooldownScale, .2, 3);
            min = b.defineInRange("recoveryMin", p.recoveryMin, 3, 160);
            max = b.defineInRange("recoveryMax", p.recoveryMax, 3, 160);
            decision = index == 0 ? WRConfig.decisionTicks : b.defineInRange("decisionTicks", p.decisionTicks, 2, 30);
            navigation = index == 0 ? WRConfig.navigationTicks : b.defineInRange("navigationTicks", p.navigationTicks, 4, 40);
            hold = index == 0 ? WRConfig.switchTicks : b.defineInRange("switchTicks", p.targetHold, 10, 120);
            aim = b.defineInRange("aimTicks", p.aimTicks, 1, 20);
            stuck = b.defineInRange("stuckTicks", p.stuckTicks, 8, 80);
            combo = b.defineInRange("maxCombo", p.maxCombo, 1, 4);
            recovery = b.defineInRange("fullRecovery", p.fullRecovery, 6, 160);
            b.pop();
        }
        Phase read(double directDamage) {
            return new Phase(directDamage, repeated.get(), speed.get(), animation.get(), cooldown.get(),
                    min.get(), Math.max(min.get(), max.get()), decision.get(), navigation.get(), aim.get(),
                    hold.get(), stuck.get(), combo.get(), recovery.get());
        }
    }
}
