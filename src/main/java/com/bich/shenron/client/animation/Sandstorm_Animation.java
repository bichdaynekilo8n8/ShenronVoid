package com.bich.shenron.client.animation;

/** Standalone replacement for the supplied four-channel Lionfish animation. */
public final class Sandstorm_Animation {
    private static final int TRANSITION_TICKS = 7;
    private Sandstorm_Animation() { }

    public static float visibility(float age, int duration) {
        float grow = smooth(Math.min(1.0F, age / TRANSITION_TICKS));
        float shrink = smooth(Math.min(1.0F, (duration - age) / TRANSITION_TICKS));
        return Math.max(0.0F, Math.min(grow, shrink));
    }

    public static float rotation(float age, int strand) {
        return (float) ((age / TRANSITION_TICKS) * (Math.PI * 2.0D) + strand * Math.PI * 0.5D);
    }

    public static float rise(float age, int strand) {
        return (float) (0.22D * Math.sin(age * 0.24D + strand * 0.8D));
    }

    private static float smooth(float t) {
        return t * t * (3.0F - 2.0F * t);
    }
}
