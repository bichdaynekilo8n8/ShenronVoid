package com.bich.shenron.reborn.monster.ai;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Observations only. No entity, world or input references survive a sample. */
final class CombatMemory {
    static final int CAP = 64, WINDOW = 600;
    private final LinkedHashMap<UUID, Profile> profiles = new LinkedHashMap<>(CAP, .75f, true);

    Profile get(UUID id, long now) {
        Profile p = profiles.get(id);
        if (p == null || now - p.touched > WINDOW || now < p.touched) {
            if (p == null && profiles.size() >= CAP) profiles.pollFirstEntry();
            profiles.put(id, p = new Profile());
        }
        p.touched = now;
        return p;
    }

    void prune(long now) {
        profiles.values().removeIf(p -> now - p.touched > WINDOW || p.touched > now);
    }

    static final class Profile {
        long touched, seen = -1, updated = -1;
        double x, y, z, vx, vy, vz, ax, ay, az, hp;
        double dodge, airborne, ranged, close, heal, blind, camp, flight, shield;
        double focus, crystal, orb, blast, damage, cover;
        private double anchorX, anchorZ;
        private final double[] outcomes = new double[Action.values().length];
        private final long[] recorded = new long[outcomes.length];

        void decay(long now) {
            if (updated == now) return;
            if (updated >= 0) {
                double dt = Math.min(WINDOW, now - updated);
                double fast = Math.exp(-dt / 95), slow = Math.exp(-dt / 170);
                damage *= fast;
                blast *= fast;
                heal *= fast;
                crystal *= slow;
                orb *= slow;
                focus *= slow;
                cover *= slow;
            }
            updated = now;
        }

        void observe(long now, double px, double py, double pz, double health, double rx, double rz,
                     boolean wings, boolean bow, boolean melee, boolean blocking, boolean behind) {
            decay(now);
            long dt = now - seen;
            if (dt <= 0 && seen >= 0) return;
            boolean fresh = seen < 0 || dt > 16;
            double dx = px - x, dy = py - y, dz = pz - z;
            if (fresh || dx*dx + dy*dy + dz*dz > 16.0 * dt * dt) {
                vx = vy = vz = ax = ay = az = camp = 0;
                anchorX = px;
                anchorZ = pz;
            } else {
                double u = dx / dt, v = dy / dt, w = dz / dt;
                ax = (u - vx) / dt;
                ay = (v - vy) / dt;
                az = (w - vz) / dt;
                vx = u;
                vy = v;
                vz = w;
                if (health > hp + .1) heal = Math.min(1, heal + .45);
                double drift = Math.hypot(px - anchorX, pz - anchorZ);
                if (drift > 3 || Math.abs(v) > .45) {
                    anchorX = px;
                    anchorZ = pz;
                    camp *= .35;
                } else camp = Math.min(1, camp + dt / 90.0);
            }
            double keep = seen < 0 ? 0 : Math.exp(-Math.max(1, dt) / 58.0);
            double speed = Math.max(.16, Math.hypot(vx, vz));
            dodge = keep*dodge + (1-keep)*(rx*vz - rz*vx)/speed;
            flight = keep*flight + (1-keep)*Math.max(0, (rx*vx + rz*vz)/speed);
            airborne = keep*airborne + (wings ? 1-keep : 0);
            ranged = keep*ranged + (bow ? 1-keep : 0);
            close = keep*close + (melee ? 1-keep : 0);
            shield = keep*shield + (blocking ? 1-keep : 0);
            blind = keep*blind + (behind ? 1-keep : 0);
            x = px; y = py; z = pz; hp = health; seen = now;
        }

        double success(Action a, long now) {
            long age = now - recorded[a.ordinal()];
            return age > WINDOW || age < 0 ? 0 : outcomes[a.ordinal()] * Math.exp(-age / 210.0);
        }

        void outcome(Action a, long now, boolean hit) {
            outcomes[a.ordinal()] = success(a, now)*.62 + (hit ? .38 : -.38);
            recorded[a.ordinal()] = now;
        }
    }
}
