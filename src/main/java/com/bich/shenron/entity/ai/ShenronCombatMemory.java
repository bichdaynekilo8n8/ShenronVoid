package com.bich.shenron.entity.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Per-boss, server-only observations; never retains entities or persists into NBT. */
public final class ShenronCombatMemory {
    public static final int CAPACITY = 32;
    public static final int EXPIRY_TICKS = 600;
    public record Profile(int dodges, double blocking, double ranged, double airborne) {
        public static final Profile EMPTY = new Profile(0, 0, 0, 0);
    }
    private static final class Entry {
        long seen, sampled = Long.MIN_VALUE, lastDodge = Long.MIN_VALUE, meleeUntil;
        int dodges;
        double blocking, ranged, airborne;
    }
    private final Map<UUID, Entry> entries = new LinkedHashMap<>(16, 0.75F, true);

    private Entry entry(UUID id, long now) {
        expire(now);
        Entry e = entries.computeIfAbsent(id, ignored -> new Entry());
        e.seen = now;
        while (entries.size() > CAPACITY) entries.remove(entries.keySet().iterator().next());
        return e;
    }

    public void observe(UUID id, long now, boolean blocking, boolean ranged, boolean airborne) {
        Entry e = entry(id, now);
        if (e.sampled != Long.MIN_VALUE && now - e.sampled < 5) return;
        e.sampled = now;
        e.blocking = learn(e.blocking, blocking);
        e.ranged = learn(e.ranged, ranged);
        e.airborne = learn(e.airborne, airborne);
        if (e.lastDodge != Long.MIN_VALUE && now - e.lastDodge > 240) e.dodges = 0;
    }
    private static double learn(double old, boolean observed) {
        return old * 0.90D + (observed ? 0.10D : 0.0D);
    }
    public void incomingRanged(UUID id, long now) {
        Entry e = entry(id, now);
        e.ranged = Math.min(1, e.ranged + 0.25D);
    }
    /** Only a slash that could reach at windup can count as a subsequent dodge. */
    public void beginMelee(UUID id, long now, boolean inThreat) {
        entry(id, now).meleeUntil = inThreat ? now + 30 : 0;
    }
    public void resolveMelee(UUID id, long now, boolean escaped) {
        Entry e = entries.get(id);
        if (e == null || e.meleeUntil == 0) return;
        if (now <= e.meleeUntil && escaped) {
            if (e.lastDodge == Long.MIN_VALUE || now - e.lastDodge > 240) e.dodges = 0;
            e.dodges = Math.min(6, e.dodges + 1);
            e.lastDodge = now;
        } else e.dodges = 0;
        e.meleeUntil = 0;
    }
    /** Caller owns one warning/impact pair that initially covered this target. */
    public void resolveTelegraph(UUID id, long now, boolean escaped) {
        Entry e = entry(id, now);
        if (e.lastDodge == Long.MIN_VALUE || now - e.lastDodge > 240) e.dodges = 0;
        e.dodges = escaped ? Math.min(6, e.dodges + 1) : 0;
        if (escaped) e.lastDodge = now;
    }
    public void cancelMelee() { for (Entry e : entries.values()) e.meleeUntil = 0; }
    public Profile profile(UUID id, long now) {
        expire(now);
        Entry e = entries.get(id);
        return e == null ? Profile.EMPTY : new Profile(
                e.lastDodge != Long.MIN_VALUE && now - e.lastDodge <= 240 ? e.dodges : 0,
                e.blocking, e.ranged, e.airborne);
    }
    public void expire(long now) {
        entries.values().removeIf(e -> now < e.seen || now - e.seen >= EXPIRY_TICKS);
    }
    public int size() { return entries.size(); }
    public void clear() { entries.clear(); }
}
