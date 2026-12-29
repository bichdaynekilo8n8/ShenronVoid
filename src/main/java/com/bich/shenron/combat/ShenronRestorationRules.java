package com.bich.shenron.combat;

import java.util.Arrays;

/** All deadlines use ServerLevel game time. No combat playback or entity tick counters. */
public final class ShenronRestorationRules {
    public static final int SWORDS = 4, DURATION = 480, STUN = 100, COOLDOWN = 3600;
    public static final double RADIUS = 18;
    public static final float BASE_HP = 400F;
    private ShenronRestorationRules() {}

    public static boolean allowed(int phase, boolean clone, boolean mirror) {
        return !clone && !mirror && (phase == 1 || phase == 2 || phase == 3 || phase == 5);
    }

    /** Sample within one quadrant. A small margin keeps adjacent guards and circles apart. */
    public static double angle(int quadrant, double sample) {
        return Math.toRadians(90 * quadrant + 6 + 78 * sample);
    }

    public static float maximum(int survivors) {
        return (float)(BASE_HP * Math.pow(1.08D, SWORDS - Math.clamp(survivors, 1, SWORDS)));
    }

    public static float healed(float current, float maximum) {
        return Math.min(maximum, current + (maximum - current) * .15F);
    }

    public static float amplify(float damage, boolean stunned) {
        if (!Float.isFinite(damage) || damage <= 0) return 0;
        return stunned ? (float)Math.min(Float.MAX_VALUE, damage * 1.3D) : damage;
    }

    public static float penetration(float before, float after) {
        return Float.isFinite(before) && Float.isFinite(after)
                ? Math.max(0, before - after) * .08F : 0;
    }

    /** One authoritative set of health pools per boss, including unloaded swords. */
    public static final class State {
        private final float[] hp = new float[SWORDS];
        private long end, stunEnd, readyAt;
        private int phase;
        public long end() { return end; }
        public long stunEnd() { return stunEnd; }
        public long readyAt() { return readyAt; }
        public int phase() { return phase; }
        public float health(int i) { return hp[i]; }
        public int count() {
            int n = 0;
            for (float h : hp) if (h > 0) n++;
            return n;
        }
        public boolean ready(long now) { return end == 0 && now >= stunEnd && now >= readyAt; }
        public boolean begin(long now, int phase) {
            if (!allowed(phase, false, false) || !ready(now)) return false;
            this.phase = phase;
            Arrays.fill(hp, BASE_HP);
            end = now + DURATION;
            stunEnd = 0;
            return true;
        }

        /** Only maximum HP grows. Damage already taken and current HP are preserved. */
        public boolean hit(long now, int i, float amount) {
            if (end <= now || i < 0 || i >= SWORDS || hp[i] <= 0
                    || !Float.isFinite(amount) || amount <= 0) return false;
            hp[i] = Math.max(0, hp[i] - Math.min(amount, maximum(count()) * .5F));
            if (count() == 0) {
                if (phase != 5) stunEnd = now + STUN;
                finish(now);
            }
            return true;
        }

        /** Returns true only on the single transition that awards healing. */
        public boolean complete(long now) {
            if (end == 0 || now < end || count() == 0) return false;
            finish(end);
            return true;
        }
        private void finish(long now) {
            readyAt = now + COOLDOWN;
            end = 0;
            Arrays.fill(hp, 0);
        }
        public void abort(long now) {
            if (end != 0) finish(now);
            stunEnd = 0;
        }
        public void resetCooldown() { if (end == 0) readyAt = 0; }

        /** Corrupt live snapshots fail closed, with no healing and no indefinite lock. */
        public boolean load(long now, int phase, long end, long stunEnd, long readyAt, float[] saved) {
            Arrays.fill(hp, 0);
            this.phase = phase;
            this.readyAt = Math.clamp(readyAt, 0L, now + COOLDOWN);
            this.stunEnd = phase != 5 && allowed(phase, false, false) && stunEnd > now
                    ? Math.min(stunEnd, now + STUN) : 0;
            this.end = 0;
            if (end == 0) return true;
            this.stunEnd = 0;
            if (end > 0 && end <= now + DURATION && allowed(phase, false, false)
                    && saved != null && saved.length == SWORDS) {
                boolean valid = false;
                for (float v : saved) {
                    if (!Float.isFinite(v) || v < 0 || v > BASE_HP) { valid = false; break; }
                    valid |= v > 0;
                }
                if (valid) {
                    System.arraycopy(saved, 0, hp, 0, SWORDS);
                    this.end = end;
                    return true;
                }
            }
            this.readyAt = now + COOLDOWN;
            return false;
        }
    }
}
