package com.bich.shenron.client.event;

/** Dependency-free decisions shared by playback and regression checks. */
public final class ShenronMusicRules {
    public static final int RETRY_TICKS = 40;

    private ShenronMusicRules() { }

    public static int trackGroup(int phase) {
        return phase == 4 ? 4 : phase == 5 ? 5 : 1;
    }

    public static boolean shouldRestart(boolean sameBoss, boolean sameTrack,
                                        boolean stopped, boolean active, int elapsed) {
        return !sameBoss || !sameTrack || stopped || (!active && elapsed >= RETRY_TICKS);
    }
}
