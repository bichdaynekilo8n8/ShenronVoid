package com.bich.shenron.combat;

public final class PunishmentTimeline {
    public static final int WARNING = 8, CONDENSE = 4, STRIKE = 3, RESIDUE = 24;
    public static final int LEAD = WARNING + CONDENSE + STRIKE, TAIL = RESIDUE;
    public static final int HARD = 12, DISORIENTED = 24, RECOVERED = 30, IMMUNITY = 40;

    public enum Pattern { RAIN, SWEEP, PURSUIT, APOCALYPSE, VERDICT }

    private PunishmentTimeline() {}

    public static double time(double tick, int charge, int rain) {
        return tick < charge ? 400 * tick / charge : 400 + 400 * (tick - charge) / rain;
    }

    public static Pattern pattern(int tick, int rain) {
        return Pattern.values()[Math.clamp(tick * 5 / rain, 0, 4)];
    }

    public static double fade(double tick, double start, double end) {
        double fraction = Math.clamp((tick - start) / (end - start), 0, 1);
        return fraction * fraction * (3 - 2 * fraction);
    }

    public static boolean hard(int age) { return age >= 0 && age < HARD; }
    public static boolean grounds(int age) { return age >= 0 && age < DISORIENTED; }
    public static boolean immune(long sinceImpact) { return sinceImpact >= 0 && sinceImpact < HARD + IMMUNITY; }
}
