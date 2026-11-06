package com.bich.shenron.combat;

/** Per-owner caps prevent recasting an active Phase-3 field into an unbounded stack. */
public final class ShenronHazardCapacity {
    public static final int TORNADOES = 4;
    public static final int BLACK_HOLES = 1;
    private ShenronHazardCapacity() { }

    public static int available(int active, int maximum) {
        return Math.max(0, maximum - Math.max(0, active));
    }
}
