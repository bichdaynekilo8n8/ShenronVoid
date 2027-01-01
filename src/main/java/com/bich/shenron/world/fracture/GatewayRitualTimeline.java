package com.bich.shenron.world.fracture;

/** All times are world ticks. Reopening has its own choreography and shared cue boundaries. */
public final class GatewayRitualTimeline {
    public static final int CLOSE = 100, FAILURE = 72;
    public enum Phase { AWAKENING, SEPARATION, ABYSSAL, DESTRUCTION, ETERNITY, CONVERGENCE, STRIKE, TEAR, STABILIZATION }
    private static final int[] FIRST = {0,160,400,480,560,700,1000,1200,1435,1500};
    private static final int[] REOPEN = {0,64,142,158,174,235,394,495,648,720};

    private GatewayRitualTimeline() {}

    public static int at(int duration, Phase phase) {
        return boundary(duration, phase.ordinal());
    }

    private static int boundary(int duration, int index) {
        if (duration == UnknownGateway.REOPEN_DURATION) return REOPEN[index];
        return duration == UnknownGateway.DURATION ? FIRST[index]
                : (int) Math.round(FIRST[index] * (double) duration / UnknownGateway.DURATION);
    }

    static int canonicalAge(int duration, int age) {
        if (age >= duration) return UnknownGateway.DURATION;
        for (var phase : Phase.values()) {
            int index = phase.ordinal();
            int sourceEnd = boundary(duration, index + 1);
            if (age < sourceEnd) {
                int sourceStart = boundary(duration, index);
                double fraction = (age - sourceStart) / (double)(sourceEnd - sourceStart);
                return FIRST[index] + (int)Math.round((FIRST[index + 1] - FIRST[index]) * fraction);
            }
        }
        return UnknownGateway.DURATION;
    }

    public static double progress(int duration, Phase phase, double tick) {
        return ease(tick, at(duration, phase), boundary(duration, phase.ordinal() + 1));
    }

    public static int strike(int duration) {
        return at(duration, Phase.STRIKE) + (duration == UnknownGateway.DURATION ? 108 : duration == 720 ? 62 : 22);
    }

    private static final Phase[] PILLARS = {Phase.ABYSSAL, Phase.DESTRUCTION, Phase.ETERNITY};

    public static int ignition(int duration, int lane) { return at(duration, PILLARS[lane]); }

    public static int departure(int duration, int lane) {
        return at(duration, Phase.SEPARATION) + (duration == 720 ? 7 : 11) * lane;
    }

    public static int landing(int duration, int lane) {
        return Math.min(ignition(duration, lane) - 6, departure(duration, lane) + (duration == 720 ? 62 : 198));
    }

    public static int prime(int duration) { return strike(duration) - 8; }

    public static double aperture(int duration, double tick) {
        int tear = at(duration, Phase.TEAR), full = at(duration, Phase.STABILIZATION);
        return .025 * ease(tick, strike(duration), tear) + .975 * ease(tick, tear, full);
    }

    public static double ease(double tick, double start, double end) {
        double t = Math.clamp((tick - start) / Math.max(1, end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
