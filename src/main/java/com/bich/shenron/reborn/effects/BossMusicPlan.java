package com.bich.shenron.reborn.effects;

/** One continuous theme per successful relic awakening, including the opening cinematic. */
public enum BossMusicPlan {
    // Leave a short margin before the first audible samples of the original Vorbis streams.
    ABYSSAL("music.abyssal_warden", 270), WITHER("music.wither", 6370), DRAGON("sigmadragontheme", 175);

    public final String key;

    public final int leadInMillis;

    BossMusicPlan(String key, int leadInMillis) {
        this.key = key;
        this.leadInMillis = leadInMillis;
    }

    public static boolean active(long started, long now, boolean alive) {
        return started >= 0 && now >= started && alive;
    }
}
