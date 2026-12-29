package com.bich.shenron.world.fracture;

public final class FractureTimeline {
    public static final int SKY = 200;
    // SKY is the vanilla death callback. All scene offsets start at that callback.
    public static final int VICTORY = 100, ASSEMBLY = 200, CLAIM = 440, END = 600;
    public static final int STILL = 400, HEART = 700, ECLIPSE = 960, SILENCE = 1200,
            BREACH = 1300, ROAR = 1500, CLOSE = 1640, TRUTH = 1720, RETURN_END = 1800;

    public static boolean crossed(long previous, long now, long mark) {
        return previous < mark && now >= mark;
    }

    public static double pulse(double age, int beat) {
        return smooth(age, beat - 1, beat + 2) * (1 - smooth(age, beat + 2, beat + 17));
    }

    public static double heartbeat(double t) {
        return .42 * pulse(t, 706) + .68 * pulse(t, 805) + pulse(t, 899);
    }

    public static double eclipse(double t) {
        return smooth(t, ECLIPSE, SILENCE) * (1 - smooth(t, CLOSE, RETURN_END));
    }

    public static double mix(double t, boolean environment) {
        if (t < 0) return 1;
        double hush = smooth(t, 1192, 1200) * (1 - smooth(t, 1286, 1294));
        double quiet = environment ? smooth(t, STILL, 650) * (1 - smooth(t, CLOSE, RETURN_END)) : 0;
        return (1 - hush) * (1 - quiet);
    }

    private FractureTimeline() { }

    public static double smooth(double tick, double from, double to) {
        double t = Math.clamp((tick - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
