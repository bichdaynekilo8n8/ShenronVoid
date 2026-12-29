package com.bich.shenron.reborn.monster.ai;

final class AntiCheese {
    private AntiCheese() {}

    static double pressure(CombatMemory.Profile p, boolean tower, boolean portal, boolean roof) {
        double terrain = tower || portal ? 1.35 : 1;
        return Math.min(1, terrain*p.camp + .55*p.heal + .35*p.ranged + (roof ? .32 : 0));
    }

    static boolean retreat(CombatMemory.Profile p, double distance, boolean blastNearby) {
        return distance < 19 && (blastNearby || p.blast > .45);
    }
}
