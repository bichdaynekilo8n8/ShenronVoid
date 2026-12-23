package com.bich.shenron.entity.ai;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Per-boss, server-only observations; never retains entities or persists into NBT. */
public final class ShenronCombatMemory {
    public static final int CAPACITY = 32;
    public static final int EXPIRY_TICKS = 600;
    public static final int RANGED_HIT_WINDOW=80, RANGED_HITS_REQUIRED=3, RANGED_PRESSURE_SPAN=10;
    public record Profile(int dodges, double blocking, double ranged, double airborne) {
        public static final Profile EMPTY = new Profile(0, 0, 0, 0);
    }
    public record Habits(double lateralBias,double retreating,double healing,double still) {
        public static final Habits EMPTY=new Habits(0,0,0,0);
    }
    /** Observable rates in blocks per tick, relative to the caster and target line. */
    public record Motion(double radial, double lateral, double vertical) {
        public static final Motion STILL = new Motion(0, 0, 0);
    }
    private static final class Entry {
        long seen, sampled = Long.MIN_VALUE, lastDodge = Long.MIN_VALUE, meleeUntil;
        int dodges;
        int rangedHits;
        long lastRanged=Long.MIN_VALUE;
        long rangedPrevious=Long.MIN_VALUE,rangedOldest=Long.MIN_VALUE,rangedStarted;
        double blocking, ranged, airborne;
        long phase1Sample=Long.MIN_VALUE;
        double lateral,retreating,healing,still;
        long motionSample = Long.MIN_VALUE;
        Motion motion = Motion.STILL;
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
    public void observePhase1(UUID id,long now,double lateral,boolean retreating,boolean healing,boolean still){
        observeHabits(id,now,lateral,retreating,healing,still);
    }
    public void observeHabits(UUID id,long now,double lateral,boolean retreating,boolean healing,boolean still){
        Entry e=entry(id,now);
        if(e.phase1Sample!=Long.MIN_VALUE&&now-e.phase1Sample<5)return;
        e.phase1Sample=now;
        e.lateral=e.lateral*.85+Math.max(-1,Math.min(1,Double.isFinite(lateral)?lateral:0))*.15;
        e.retreating=learn(e.retreating,retreating);e.healing=learn(e.healing,healing);e.still=learn(e.still,still);
    }
    public Habits habits(UUID id,long now){
        expire(now);Entry e=entries.get(id);if(e==null||e.phase1Sample==Long.MIN_VALUE)return Habits.EMPTY;
        double fade=Math.max(0,1-(now-e.phase1Sample)/240D);
        if(fade<=0)return Habits.EMPTY;
        return new Habits(e.lateral*fade,e.retreating*fade,e.healing*fade,e.still*fade);
    }
    public Motion observeMotion(UUID id, long now, boolean visible, double radial, double lateral, double vertical) {
        if (!visible || !Double.isFinite(radial + lateral + vertical)) return Motion.STILL;
        Entry entry = entry(id, now);
        Motion measured = new Motion(Math.clamp(radial, -1.25, 1.25), Math.clamp(lateral, -1.25, 1.25),
                Math.clamp(vertical, -1.25, 1.25));
        long elapsed = entry.motionSample == Long.MIN_VALUE ? 32 : now - entry.motionSample;
        if (elapsed >= 2) {
            double blend = elapsed >= 12 ? 1 : .55;
            Motion previous = entry.motion;
            entry.motion = new Motion(previous.radial() + (measured.radial() - previous.radial()) * blend,
                    previous.lateral() + (measured.lateral() - previous.lateral()) * blend,
                    previous.vertical() + (measured.vertical() - previous.vertical()) * blend);
            entry.motionSample = now;
        }
        return entry.motion;
    }

    public void incomingRanged(UUID id, long now) {
        Entry e = entry(id, now);
        if (now == e.lastRanged) return;
        if(e.lastRanged==Long.MIN_VALUE||now-e.lastRanged>RANGED_HIT_WINDOW){e.rangedHits=0;e.rangedStarted=now;}
        e.rangedOldest=e.rangedPrevious;e.rangedPrevious=e.lastRanged;
        e.rangedHits=Math.min(6,e.rangedHits+1);
        e.lastRanged=now;
        e.ranged = Math.min(1, e.ranged + 0.25D);
    }
    public boolean rangedPressure(UUID id,long now){
        Entry e=entries.get(id);return e!=null&&e.rangedHits>=RANGED_HITS_REQUIRED&&now>=e.lastRanged
                &&now-e.lastRanged<=RANGED_HIT_WINDOW&&e.lastRanged-e.rangedOldest<=RANGED_HIT_WINDOW
                &&e.lastRanged-e.rangedStarted>=RANGED_PRESSURE_SPAN;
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
