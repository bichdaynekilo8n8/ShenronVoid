package com.bich.shenron.world.fracture;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.LivingEntity;
import java.util.HashMap;
import java.util.UUID;

/** A cast and all of its children share this receipt, never a lookup of the currently playing skill. */
public final class AbyssalOutcome {
    enum Result { PENDING, HIT, UTILITY, MISS, INTERRUPTED }

    /** Encounter-local control leases. Only the remaining immunity survives an encounter reload. */
    static final class Controls {
        private static final int LIMIT = 64;
        private record Hold(long cast, long release, long until) {}
        private final HashMap<UUID, Hold> holds = new HashMap<>();

        boolean immune(UUID id, long now) {
            var hold = holds.get(id);
            return hold != null && now < hold.until;
        }
        boolean protectedFrom(UUID id, long cast, long now) {
            var hold = holds.get(id);
            return hold != null && hold.cast != cast && now < hold.release + 6;
        }
        boolean acquire(UUID id, long cast, long now, int duration) {
            if (immune(id, now)) return false;
            if (holds.size() >= LIMIT) holds.values().removeIf(h -> h.until <= now);
            if (holds.size() >= LIMIT) return false;
            long release = now + duration;
            holds.put(id, new Hold(cast, release, release + 50));
            return true;
        }
        void release(UUID id, long cast, long now) {
            var hold = holds.get(id);
            if (hold != null && hold.cast == cast && now < hold.release)
                holds.put(id, new Hold(cast, now, now + 50));
        }
        void save(CompoundTag tag) {
            if (holds.isEmpty()) return;
            var list = new ListTag();
            holds.forEach((uuid, hold) -> {
                var item = new CompoundTag();
                item.putUUID("Victim", uuid);
                item.putLong("Until", hold.until);
                list.add(item);
            });
            tag.put("AbyssalControl", list);
        }
        void load(CompoundTag tag) {
            var list = tag.getList("AbyssalControl", 10);
            for (int i = 0; i < Math.min(LIMIT, list.size()); i++) {
                var item = list.getCompound(i);
                if (item.hasUUID("Victim")) holds.put(item.getUUID("Victim"), new Hold(-1, -100, item.getLong("Until")));
            }
        }
    }

    final AbyssalProfile profile;
    final int skill, phase, chain;
    final long cast, epoch;
    private final Controls controls;
    private final HashMap<UUID, Double> victims = new HashMap<>();
    private record HitBudget(int count, float raw, long last) {}
    private final HashMap<UUID, HitBudget> hits = new HashMap<>();
    long until;
    double damage, displacement;
    private boolean utility, primaryUtility, closed;
    private Result result = Result.PENDING;

    AbyssalOutcome(AbyssalProfile profile, int skill, int phase, int chain, long cast, long epoch, Controls controls) {
        this.profile = profile;
        this.skill = skill;
        this.phase = phase;
        this.chain = chain;
        this.cast = cast;
        this.epoch = epoch;
        this.controls = controls;
    }

    void waitFor(long expires) { if (!closed) until = Math.max(until, expires); }

    public boolean grab(LivingEntity victim, int ticks) {
        long now = victim.level().getGameTime();
        if (closed || !controls.acquire(victim.getUUID(), cast, now, ticks)) return false;
        utility(victim.getUUID());
        return true;
    }

    public void release(LivingEntity victim) {
        controls.release(victim.getUUID(), cast, victim.level().getGameTime());
    }

    public boolean protectedTarget(LivingEntity victim) {
        return controls.protectedFrom(victim.getUUID(), cast, victim.level().getGameTime());
    }

    public boolean is(int skill) { return this.skill == skill; }

    float permitted(UUID id, float amount, long now) {
        var hit = hits.get(id);
        int count = hit == null ? 0 : hit.count;
        int limit = switch (skill) {
            case AbyssalCombat.REND, AbyssalCombat.FISSURE, AbyssalCombat.ENCLOSURE, AbyssalCombat.CASCADE -> 2;
            case AbyssalCombat.BEAM -> 6;
            case AbyssalCombat.BARRAGE -> phase == 3 ? 4 : 3;
            default -> Integer.MAX_VALUE;
        };
        if (count >= limit || hit == null && hits.size() >= 64) return 0;
        if ((skill == AbyssalCombat.CASCADE || skill == AbyssalCombat.REND) && hit != null && now - hit.last < 14) return 0;
        if (skill != AbyssalCombat.HEART) return amount;
        float used = hit == null ? 0 : hit.raw;
        return Math.min(amount, Math.max(0, damageScale * 48 - used));
    }

    private float damageScale = 1;
    void damageScale(float scale) { damageScale = scale; }

    public float permitted(LivingEntity victim, float amount) {
        return permitted(victim.getUUID(), amount, victim.level().getGameTime());
    }

    void damageAccepted(UUID id, float amount, long now) {
        var old = hits.get(id);
        hits.put(id, old == null ? new HitBudget(1,amount,now) : new HitBudget(old.count+1,old.raw+amount,now));
    }

    public void damageAccepted(LivingEntity victim, float amount) {
        switch (skill) {
            case AbyssalCombat.REND, AbyssalCombat.FISSURE, AbyssalCombat.ENCLOSURE, AbyssalCombat.CASCADE, AbyssalCombat.BEAM,
                 AbyssalCombat.BARRAGE, AbyssalCombat.HEART -> damageAccepted(victim.getUUID(), amount, victim.level().getGameTime());
        }
    }

    public void applied(LivingEntity victim, float before) {
        record(victim.getUUID(), before - victim.getHealth());
    }

    void record(UUID id, double amount) {
        if (closed || !Double.isFinite(amount) || amount <= 0) return;
        if (victims.size() < 32 || victims.containsKey(id) || profile.id.equals(id)) victims.merge(id, amount, Double::sum);
        damage += amount;
    }

    public void displaced(LivingEntity victim, double distance) {
        if (closed || distance < .05) return;
        displacement += distance;
        utility(victim.getUUID());
    }

    void utility(UUID id) {
        if (closed) return;
        utility = true;
        primaryUtility |= profile.id.equals(id);
    }

    double primaryDamage() { return victims.getOrDefault(profile.id, 0d); }
    int victimCount() { return victims.size(); }
    boolean primarySuccess() { return primaryDamage() > 0 || primaryUtility; }
    boolean success() { return result == Result.HIT || result == Result.UTILITY; }
    Result result() { return result; }

    Result resolve(long now, boolean interrupted) {
        if (closed || result != Result.PENDING) return result;
        if (interrupted) result = Result.INTERRUPTED;
        else if (damage > 0) result = Result.HIT;
        else if (utility) result = Result.UTILITY;
        else if (now >= until) result = Result.MISS;
        if (result != Result.PENDING) {
            String reason = switch (result) {
                case HIT -> "hit";
                case UTILITY -> "utility";
                case INTERRUPTED -> "interrupted";
                default -> "miss";
            };
            // Secondary victims matter for AoE value, but cannot grant a combo on an untouched opponent.
            double primary = primaryDamage();
            profile.result(skill, now, primary + Math.min(12, (damage - primary) * .35), success(), reason);
            if (!success() || now >= until) closed = true;
        }
        return result;
    }

    void close() { closed = true; }
}
