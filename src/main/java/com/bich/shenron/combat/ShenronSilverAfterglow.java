package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-side silver energy left by a confirmed hit. One entry per victim per boss. */
public final class ShenronSilverAfterglow {
    private static final int PERIOD = 12;
    private static final int MAX_VICTIMS = 24;

    private static final class Mark {
        private int expiresAt;
        private int nextPulse;
        private float strength;
        private boolean slash;

        private Mark(int now, int duration, float strength, boolean slash) {
            this.expiresAt = now + duration;
            this.nextPulse = now + PERIOD;
            this.strength = strength;
            this.slash = slash;
        }
    }

    private final Map<UUID, Mark> marks = new HashMap<>();

    /** The initial skill hit is separate; reapplication refreshes, never stacks. */
    public void apply(ShenronBossEntity boss, LivingEntity victim, int duration, float strength) {
        apply(boss, victim, duration, strength, false);
    }

    public void apply(ShenronBossEntity boss, LivingEntity victim, int duration, float strength, boolean slash) {
        if (!(boss.level() instanceof ServerLevel) || boss.isCombatSuppressed()
                || !boss.isValidCombatTarget(victim) || duration <= 0
                || !Float.isFinite(strength) || strength <= 0) return;
        int now = boss.tickCount;
        int boundedDuration = Math.min(duration, 100);
        float boundedStrength = Math.min(strength, 1.6F);
        Mark existing = marks.get(victim.getUUID());
        if (existing != null) {
            existing.expiresAt = Math.max(existing.expiresAt, now + boundedDuration);
            existing.strength = Math.max(existing.strength, boundedStrength);
            existing.slash = slash;
        } else if (marks.size() < MAX_VICTIMS) {
            marks.put(victim.getUUID(), new Mark(now, boundedDuration, boundedStrength, slash));
        }
    }

    public void clear() { marks.clear(); }

    public void tick(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level) || !boss.isAlive() || boss.isRemoved() || boss.isCombatSuppressed()) {
            marks.clear();
            return;
        }
        // Damage callbacks can apply another mark; new marks wait one tick.
        for (Map.Entry<UUID, Mark> entry : List.copyOf(marks.entrySet())) {
            Mark mark = entry.getValue();
            if (marks.get(entry.getKey()) != mark) continue;
            Entity found = level.getEntity(entry.getKey());
            if (boss.tickCount > mark.expiresAt || !(found instanceof LivingEntity victim)
                    || !boss.isValidCombatTarget(victim)) {
                marks.remove(entry.getKey(), mark);
                continue;
            }
            if (boss.tickCount < mark.nextPulse) continue;
            mark.nextPulse += PERIOD;
            double base = Math.min(6.0D, 2.0D + victim.getMaxHealth() * 0.0075D);
            double amount = base * mark.strength
                    * Math.min(2.0D, boss.getAttackGrowthMultiplier())
                    * boss.getAttackOutputScale();
            if (Double.isFinite(amount) && amount > 0
                    && victim.hurt(boss.damageSources().source(DamageTypes.MAGIC, boss),
                    (float) Math.min(amount, 12.0D))) {
                var center = victim.getBoundingBox().getCenter();
                SkillMomentPacket.instant(level, SkillMomentPacket.Kind.AFTERGLOW, victim.getId(),
                        boss.position(), center, victim.getBbWidth() * .55F);
            }
        }
    }
}
