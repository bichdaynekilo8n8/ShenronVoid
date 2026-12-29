package com.bich.shenron.client.renderer;

/** Unit conversions and curves used by both the ritual and persistent gateway. */
final class CinematicMix {
    private CinematicMix() {}
    private static final double[] METRES = {0, 2, 5, 10, 20, 30, 40};
    private static final double[] LEAK = {.85, .65, .40, .25, .12, .05, 0};

    static double leak(double metres) {
        for (int i = 1; i < METRES.length; i++) {
            if (metres <= METRES[i]) {
                double p = (Math.max(0, metres) - METRES[i-1]) / (METRES[i] - METRES[i-1]);
                return LEAK[i-1] + p * (LEAK[i] - LEAK[i-1]);
            }
        }
        return 0;
    }

    static int propagation(double metres) { return Math.max(0, (int)Math.round(metres * 20 / 343)); }

    static double doppler(double closingSpeedPerTick) {
        // Ignore corrections / teleports, constrain extreme near passes.
        return Math.abs(closingSpeedPerTick) > 5 ? 1 : Math.clamp(343 / (343 - 20 * closingSpeedPerTick), .86, 1.16);
    }

    static double rolloff(double distance, double range) {
        double q = Math.clamp(distance / range, 0, 1);
        return (1-q*q) / (1+1.65*q*q);
    }

    /** Only catch small corrections. Never replay the history of a newly observed scene. */
    static boolean crossed(int previous, int now, int cue) {
        return cue <= now && (previous < 0 ? cue == now : previous < cue && now - cue <= 2);
    }
}
