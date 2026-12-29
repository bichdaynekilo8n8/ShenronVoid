package com.bich.shenron.reborn.monster.ai;

import java.util.UUID;

final class ThreatTracker {
    enum Event { DAMAGE, CRYSTAL, ORB, BLAST }
    final CombatMemory memory = new CombatMemory();

    void record(UUID id, long now, Event event, double strength) {
        var p = memory.get(id, now);
        p.decay(now);
        switch (event) {
            case DAMAGE -> p.damage = Math.min(48, p.damage + Math.min(24, strength));
            case CRYSTAL -> p.crystal = Math.min(1, p.crystal + strength);
            case ORB -> p.orb = Math.min(1, p.orb + strength);
            case BLAST -> p.blast = Math.min(1, p.blast + strength);
        }
    }

    static double score(CombatMemory.Profile p, double distance, double access, double chance, boolean immediate) {
        return 12 + 19 * access + 15 * chance + 16 / (1 + distance / 32)
                + .72*p.damage + 26*p.crystal + 21*p.orb + 10*p.blast + 9*p.heal + 4*p.cover
                + 4*p.ranged + 5*p.blind + (immediate ? 12 : 0) - 24*p.focus;
    }
}
