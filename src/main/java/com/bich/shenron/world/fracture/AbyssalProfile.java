package com.bich.shenron.world.fracture;

import net.minecraft.world.phys.Vec3;
import java.util.UUID;

import static com.bich.shenron.world.fracture.AbyssalCombat.*;
import static com.bich.shenron.world.fracture.WitherFlight.limit;

/** One encounter, one opponent. Positions are samples from the senses, never live entity references. */
final class AbyssalProfile {
    enum Style { MELEE, RANGED, AERIAL, DEFENSIVE, RUNNER, CAMPER, CHEESER, HYBRID }
    enum Signal {
        DODGE_LEFT, DODGE_RIGHT, JUMP, SHIELD, HEAL, RANGED, KITE, CAMP, COUNTER, TELEPORT;
        final int mask = 1 << ordinal();
    }
    static final int HISTORY = 10;
    // Events in the same tick share a slot. A hit from an unseen shooter has no motion sample.
    private static final class Sample {
        long tick;
        int flags;
        Vec3 position, speed, acceleration;
    }

    private final Sample[] history = new Sample[HISTORY];
    private int newest, size;
    private boolean blocking;
    private final byte[] streaks = new byte[STATE_COUNT];
    final UUID id;
    Vec3 last, velocity = Vec3.ZERO, acceleration = Vec3.ZERO;
    long vibration = -1000;
    long heard = -1000, updated, attacked = -1000, countered = -1000, lastHit = -1000, analyzed = -1000;
    double confidence, threat, preferred, dodge, vertical, counterTiming, reliability;
    double melee, ranged, shots, shield, healing, running, flying, camping, pillar, cover, teleports, failures;
    boolean grounded, gliding, obstructed;
    private final long[] attacks = new long[8];
    private int head, count;
    private final double[] success = new double[STATE_COUNT], misses = new double[STATE_COUNT];
    private final long[] resultAt = new long[STATE_COUNT];
    String reason = "new";

    AbyssalProfile(UUID id, long now) { this.id = id; updated = now; }

    int historySize() { return size; }

    private Sample slot(long now) {
        if (size > 0 && history[newest].tick == now) return history[newest];
        newest = (newest + 1) % HISTORY;
        size = Math.min(HISTORY, size + 1);
        Sample s = history[newest];
        if (s == null) history[newest] = s = new Sample();
        s.flags = 0;
        s.tick = now;
        s.position = s.speed = s.acceleration = null;
        return s;
    }

    boolean signal(Signal kind, long now) {
        Sample s = slot(now);
        if ((s.flags & kind.mask) != 0) return false;
        s.flags |= kind.mask;
        return true;
    }

    boolean recent(Signal kind, long now, int ticks) {
        for (int i = 0; i < size; i++) {
            Sample s = history[(newest + HISTORY - i) % HISTORY];
            if (now - s.tick > ticks) break;
            if (now >= s.tick && (s.flags & kind.mask) != 0) return true;
        }
        return false;
    }

    boolean fresh(long now) { return last != null && now >= heard && now - heard <= 28 && confidence >= .25; }

    double certainty(long now) {
        if (obstructed || !fresh(now)) return 0;
        return confidence * reliability * Math.clamp(1 - (now - heard) / 32., 0, 1);
    }

    void decay(long now) {
        if (now <= updated) return;
        long dt = now - updated;
        double f = Math.pow(.994, dt);
        threat *= f;
        melee *= f; ranged *= f; shots *= f; shield *= f; healing *= f; running *= f;
        flying *= f; camping *= f; pillar *= f; cover *= f; teleports *= f; failures *= f;
        counterTiming *= f;
        confidence *= Math.pow(.983, dt);
        updated = now;
    }

    // Returns true for newly acquired contact or a meaningful change, not every footstep.
    boolean observe(long now, Vec3 pos, Vec3 origin, double strength, boolean blocked, boolean ground,
                    boolean glide, boolean guarding, boolean teleport) {
        if (now < heard || now == heard && (teleport ? recent(Signal.TELEPORT, now, 0) : blocked && !obstructed)) return false;
        decay(now);
        long dt = now - heard;
        Vec3 delta = last == null ? Vec3.ZERO : pos.subtract(last);
        boolean change = !fresh(now) || obstructed != blocked || !blocked && (guarding != blocking || glide != gliding);
        double bound = 4 + dt * 1.9;
        boolean warp = teleport || last != null && dt > 0 && dt <= 36 && delta.lengthSqr() > bound * bound;
        if (warp || dt > 36) {
            size = 0;
            velocity = acceleration = Vec3.ZERO;
            reliability = dodge = vertical = 0;
            running = camping = 0;
            change = true;
            if (warp) {
                teleports += 1;
                signal(Signal.TELEPORT, now);
            }
        } else if (blocked || obstructed) {
            // Crossing muffled two-block cells is not evidence of real acceleration.
            velocity = acceleration = Vec3.ZERO;
            reliability = dodge = 0;
        } else if (dt > 0) {
            Vec3 sample = limit(delta.scale(1.0 / dt), 1.9);
            boolean turn = sample.dot(velocity) < -.008 || sample.distanceToSqr(velocity) > .49;
            boolean stopped = sample.horizontalDistanceSqr() < .0016 && velocity.horizontalDistanceSqr() > .008;
            change |= turn || stopped || !ground && grounded && sample.y > .1;
            acceleration = turn || stopped ? Vec3.ZERO : limit(sample.subtract(velocity).scale(1.0 / dt), .035);
            reliability = stopped ? 0 : turn ? .15 : Math.min(1, reliability + .32);
            velocity = stopped ? new Vec3(0, sample.y, 0) : turn ? sample.scale(.5) : velocity.lerp(sample, .72);
            var radial = pos.subtract(origin).multiply(1, 0, 1).normalize();
            double side = radial.x * sample.z - radial.z * sample.x;
            if (Math.abs(side) > .09) signal(side > 0 ? Signal.DODGE_RIGHT : Signal.DODGE_LEFT, now);
            dodge = turn || stopped ? 0 : .78 * dodge + .22 * Math.clamp(side * 5, -1, 1);
            vertical = vertical * .8 + .2 * Math.abs(sample.y);
            if (sample.dot(radial) > .11) {
                running += Math.min(dt, 12) * .09;
                signal(Signal.KITE, now);
            }
            if (sample.horizontalDistanceSqr() < .0016 && ground) {
                camping += Math.min(dt, 12) * .08;
                if (camping >= 2) signal(Signal.CAMP, now);
            } else camping *= .72;
        }
        last = pos;
        heard = now;
        grounded = !blocked && ground;
        gliding = !blocked && glide;
        blocking = !blocked && guarding;
        obstructed = blocked;
        confidence = blocked ? Math.min(.55, strength) : Math.min(1, Math.max(confidence * .72, strength) + .05);
        Sample current = slot(now);
        current.position = pos;
        if (!blocked) {
            current.speed = velocity;
            current.acceleration = acceleration;
        }
        boolean shieldRaised = blocking && !recent(Signal.SHIELD, now, 8);
        if (blocking) signal(Signal.SHIELD, now);
        if (now - analyzed >= 8 || shieldRaised) {
            analyzed = now;
            double distance = pos.distanceTo(origin);
            preferred = preferred == 0 ? distance : .86 * preferred + .14 * distance;
            if (blocking) shield++;
            if (blocked) cover++;
            else if (glide || !ground && pos.y > origin.y + 2 && velocity.y > -.18) flying++;
            if (grounded && pos.y > origin.y + 3) pillar++;
        }
        return change;
    }

    void attack(long now, double damage, boolean projectile, double range, long recoveryStart) {
        decay(now);
        if (now != attacked) {
            attacks[head++ & 7] = now;
            count = Math.min(8, count + 1);
            if (projectile || range > 6) ranged++; else melee++;
            if (projectile && signal(Signal.RANGED, now)) shots++;
            if (now >= recoveryStart && now - recoveryStart < 40) {
                signal(Signal.COUNTER, now);
                counterTiming = .7 * counterTiming + .3 * (40 - (now - recoveryStart)) / 40;
            }
        }
        attacked = now;
        threat = Math.min(160, threat + 5 + Math.min(40, damage) * 1.35);
    }

    int burst(long now) {
        int n = 0;
        for (int i = 0; i < count; i++) if (now - attacks[i] <= 100) n++;
        return n;
    }

    double pressure(long now) {
        double spam = Math.min(shots, burst(now)) + Math.min(2, running * .25);
        double exploit = Math.max(Math.min(camping, pillar + cover), Math.min(failures + cover, ranged));
        double repeat = Math.max(Math.min(shield, melee + ranged) * .75, Math.max(healing, teleports * 1.4));
        double escalation = Math.max(Math.max(spam, exploit), Math.max(repeat, Math.min(flying, ranged + 1)));
        return Math.clamp((escalation - 1.8) * .32, 0, 1) * confidence * (now - countered < 60 ? .35 : 1);
    }

    Style style(long now) {
        if (pressure(now) > .65) return Style.CHEESER;
        if (flying >= 2 && !grounded) return Style.AERIAL;
        if (running > 2.4 && running > camping) return Style.RUNNER;
        if (camping > 3 && camping > running) return Style.CAMPER;
        if (shield + healing > 2) return Style.DEFENSIVE;
        if (ranged > melee * 1.4 + .6) return Style.RANGED;
        if (melee > ranged * 1.4 + .6) return Style.MELEE;
        return Style.HYBRID;
    }

    double score(Vec3 origin, long now) {
        double distance = last.distanceTo(origin);
        double danger = burst(now) * 3 + Math.min(7, healing * 3) + Math.min(5, melee + ranged)
                + (recent(Signal.COUNTER, now, 40) ? counterTiming * 5 : 0);
        double reach = Math.max(0, 24 - distance * .48) - Math.min(12, failures * 3)
                - (obstructed ? 5 : 0) - Math.min(8, Math.abs(origin.y - last.y) * .6);
        return (threat + danger) * (.25 + .75 * confidence) + confidence * 23 + reach
                - Math.min(50, (now - heard) * .42);
    }

    Vec3 forecast(double ticks, int phase, long now, double precision) {
        double trust = certainty(now) * Math.clamp(precision, 0, 1);
        if (ticks <= 0 || trust <= 0 || velocity.lengthSqr() < 1e-6) return last;
        double t = Math.min(ticks + Math.min(6, now - heard), 6 + phase * 5) * (.37 + .19 * phase);
        // Trust sustained momentum over a lone noisy acceleration sample.
        Vec3 motion = velocity;
        double accelWeight = 1;
        for (int i = 1, n = 0; i < size && n < 3; i++) {
            Sample past = history[(newest + HISTORY - i) % HISTORY];
            if (now - past.tick > 20) break;
            if (past.position == null) continue;
            if (past.speed == null || past.speed.dot(velocity) <= 0) break;
            if (past.acceleration.dot(acceleration) < 0) accelWeight *= .35;
            motion = motion.lerp(past.speed, .16 / ++n);
        }
        Vec3 lead = motion.scale(t).add(acceleration.scale(accelWeight * Math.min(32, .5 * t * t)));
        if (grounded) lead = lead.multiply(1, 0, 1);
        else if (!gliding && flying < 2) lead = lead.add(0, -.04 * Math.pow(Math.min(t, 9), 2), 0);
        if (phase > 1 && velocity.horizontalDistanceSqr() > .01)
            lead = lead.add(new Vec3(-velocity.z, 0, velocity.x).normalize().scale(dodge * .35));
        return last.add(limit(lead, 1 + phase * 1.65).scale(trust));
    }

    void result(int skill, long now, double damage, boolean useful, String why) {
        if ("interrupted".equals(why) || "no release".equals(why)) {
            reason = why;
            return;
        }
        streaks[skill] = useful ? 0 : (byte)Math.min(8, missStreak(skill, now) + 1);
        double f = Math.pow(.997, Math.max(0, now - resultAt[skill]));
        resultAt[skill] = now;
        reason = why;
        success[skill] = success[skill] * .55 * f + (useful ? 3 + Math.min(7, damage * .35) : 0);
        misses[skill] = useful ? 0 : Math.min(24, misses[skill] * f + 9);
        if (damage > 0) lastHit = now;
    }

    int missStreak(int skill, long now) {
        return now - resultAt[skill] <= 300 ? streaks[skill] : 0;
    }

    double effectiveness(int skill, long now) {
        return (success[skill] - misses[skill]) * Math.pow(.997, Math.max(0, now - resultAt[skill]));
    }
}
