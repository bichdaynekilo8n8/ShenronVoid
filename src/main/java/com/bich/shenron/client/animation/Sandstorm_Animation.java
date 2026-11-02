package com.bich.shenron.client.animation;

/** Smooth, fully client-side cyclone timing; never changes hazard lifetime. */
public final class Sandstorm_Animation {
    private static final int TRANSITION_TICKS = 20;
    private Sandstorm_Animation() { }

    public static float visibility(float age, int duration) {
        float grow = smooth(Math.min(1.0F, age / TRANSITION_TICKS));
        float shrink = smooth(Math.min(1.0F, (duration - age) / TRANSITION_TICKS));
        return Math.max(0.0F, Math.min(grow, shrink));
    }

    public static float rotation(float age, int strand) {
        return (float) (age * 0.172D + strand * Math.PI * 0.5D);
    }

    public static float rise(float age, int strand) {
        return (float) (0.16D * Math.sin(age * 0.105D + strand * 0.85D));
    }

    private static float smooth(float t) {
        return t * t * (3.0F - 2.0F * t);
    }
}
