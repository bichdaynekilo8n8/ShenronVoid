package com.bich.shenron.world.fracture;

import java.util.Locale;

import static com.bich.shenron.world.fracture.AbyssalCombat.*;

/** Presentation coordinates and event lookup. The combat controller still owns hit resolution. */
public final class AbyssalCues {
    public enum Anchor { HEART, HEAD, LEFT_HORN, RIGHT_HORN, LEFT_FOOT, RIGHT_FOOT, LEFT_HAND, RIGHT_HAND, JAW, ROOT }
    public enum Shape { CLAW, BREAK, PRESSURE, SONIC, SPORES, BIND, SOUL, LINK }
    public record Design(Anchor anchor, Shape shape, double extent, int beats) {}

    private static final Design[] DESIGNS = new Design[STATE_COUNT];
    private static final String[] LABELS = new String[GuardianAttack.values().length];

    static {
        set(SWIPE,Anchor.RIGHT_HAND,Shape.CLAW,2.7,2);
        set(SLAM,Anchor.RIGHT_HAND,Shape.BREAK,3.6,1);
        set(ROAR,Anchor.JAW,Shape.PRESSURE,3.7,1);
        set(SONIC,Anchor.HEART,Shape.SONIC,2.3,1);
        set(SPIKES,Anchor.ROOT,Shape.SPORES,3.2,1);
        set(LEAP,Anchor.LEFT_FOOT,Shape.SOUL,2.3,1);
        set(LEAP_LAND,Anchor.ROOT,Shape.BREAK,4.7,1);
        set(ECHO,Anchor.LEFT_HORN,Shape.PRESSURE,3.0,2);
        set(SEIZE,Anchor.RIGHT_HAND,Shape.BIND,1.6,2);
        set(BURROW,Anchor.ROOT,Shape.SPORES,2.6,1);
        set(EMERGE_ATTACK,Anchor.ROOT,Shape.BREAK,3.5,2);
        set(GRASP,Anchor.LEFT_HAND,Shape.BIND,1.8,2);
        set(HARVEST,Anchor.HEART,Shape.SOUL,2.8,2);
        set(TOTEMS,Anchor.RIGHT_HORN,Shape.SPORES,2.5,1);
        set(BEAM,Anchor.HEART,Shape.SONIC,2.6,1);
        set(REND,Anchor.RIGHT_HAND,Shape.CLAW,3.3,2);
        set(FISSURE,Anchor.RIGHT_HAND,Shape.BREAK,4.1,1);
        set(BARRAGE,Anchor.HEART,Shape.SONIC,1.6,4);
        set(ENCLOSURE,Anchor.LEFT_HAND,Shape.BIND,3.1,1);
        set(CASCADE,Anchor.HEART,Shape.LINK,2.5,4);
        set(HEART,Anchor.HEART,Shape.SOUL,4.4,3);
        set(PHASE_ROAR,Anchor.HEART,Shape.PRESSURE,4.7,2);
        for (int skill : AbyssalTactics.SKILLS) {
            var attack = CLIPS[skill];
            LABELS[attack.ordinal()] = "attack.shenronvoid." + attack.name().toLowerCase(Locale.ROOT);
        }
    }

    private AbyssalCues() {}

    private static void set(int state, Anchor anchor, Shape shape, double size, int beats) {
        DESIGNS[state] = new Design(anchor,shape,size,beats);
    }

    public static Design design(int state) {
        return state >= 0 && state < DESIGNS.length ? DESIGNS[state] : null;
    }
    public static String label(GuardianAttack attack) { return LABELS[attack.ordinal()]; }

    public static int beat(int state, int phase, int index) {
        var t = AbyssalTiming.timeline(state,phase);
        return switch (state) {
            case ECHO, SEIZE, GRASP, HARVEST, EMERGE_ATTACK -> index == 0 ? t.release() : index == 1 ? t.impact() : -1;
            case PHASE_ROAR -> index == 0 ? t.release() : index == 1 ? t.activeEnd()-1 : -1;
            case SPIKES, LEAP, BURROW -> index == 0 ? t.release() : -1;
            default -> AbyssalTiming.pulse(state,phase,index);
        };
    }

    public static boolean confirmed(int state, int index, int cue) {
        return switch (state) {
            case SONIC, SPIKES, TOTEMS, FISSURE, ENCLOSURE -> cue > 0;
            case BARRAGE, CASCADE -> index == 3 && state == CASCADE ? cue != 0 : (cue & (1 << index)) != 0;
            case REND -> cue == 3 || index == 0 && cue != 0;
            case ECHO -> index == 0 || cue > 0;
            case SEIZE -> index == 0 ? cue == 1 || cue == 2 : cue == 2;
            case GRASP -> (cue & (1 << index)) != 0;
            case HARVEST -> cue > 0;
            case HEART -> cue >= index + 2;
            default -> true;
        };
    }

    public static double charge(int state, int phase, double age, int cue) {
        if (age < 0 || design(state) == null) return 0;
        var t = AbyssalTiming.timeline(state,phase);
        if (state == BARRAGE) {
            for (int i = 0; i < AbyssalTiming.barrageShots(phase); i++) {
                int fire = beat(state,phase,i);
                if (age < fire) return smooth((age - (i == 0 ? 0 : fire-7)) / (i == 0 ? fire : 7));
            }
            return 0;
        }
        if (state == REND && cue == 2 && age >= 28) return smooth((age-28)/6);
        if (state == BEAM && age >= t.release() && age < t.activeEnd()) return 1;
        if (state == HEART && age >= 30 && age < 70) return .52 + .48*smooth((age-30)/40);
        return age < t.release() ? smooth(age/Math.max(1,t.release())) : 0;
    }

    public static double recoil(int state, int phase, double age, int cue) {
        var design = design(state);
        if (design == null) return 0;
        double response = 0;
        for (int i = 0; i < design.beats(); i++) {
            int tick = beat(state,phase,i);
            if (tick >= 0 && age >= tick && confirmed(state,i,cue))
                response = Math.max(response,1-smooth((age-tick)/(state == HEART ? 11 : 7)));
        }
        return response;
    }

    private static double smooth(double x) {
        x = Math.clamp(x,0,1);
        return x*x*(3-2*x);
    }
}
