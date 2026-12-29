package com.bich.shenron.reborn.client;

public final class EpicBossBar {
    private EpicBossBar() {}

    // Shared with the original dragon sky, zipline and effects.
    public static boolean fighting() { return BossMusic.dragonNearby(); }
}
