package com.bich.shenron.client.event;

/** Dependency-free decisions shared by playback and regression checks. */
public final class ShenronMusicRules {
    public static final int RETRY_TICKS = 40;

    private ShenronMusicRules() { }

    public static int trackGroup(int phase) {
        return phase == 4 ? 4 : phase == 5 ? 5 : 1;
    }

    public static int audiblePhase(int phase, boolean beforeInvocationHandoff, boolean beforeRebirthHandoff) {
        if (beforeInvocationHandoff) return 3;
        if (beforeRebirthHandoff) return 4;
        return phase;
    }

    public static boolean shouldRestart(boolean sameBoss, boolean sameTrack,
                                        boolean stopped, boolean active, int elapsed) {
        // A streamed sound can report stopped or temporarily inactive during
        // asynchronous startup; retry only after the backoff, never each tick.
        return !sameBoss || !sameTrack
                || ((stopped || !active) && elapsed >= RETRY_TICKS);
    }
}
