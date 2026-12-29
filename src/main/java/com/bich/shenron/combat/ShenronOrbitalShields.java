package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/** Server authority. The five orbiting wards intercept body-bound attacks without collidable entities. */
public final class ShenronOrbitalShields {
    private ShenronOrbitalShields() { }

    public static boolean valid(ShenronBossEntity boss) {
        return boss.canUseFullPhase5Skills() && boss.isAlive() && !boss.isRemoved()
                && !boss.isAwakening() && !boss.isDeathCharging()
                && !boss.isDeathLanding() && !boss.isDeathCinematic();
    }
    public static boolean canSummon(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return !boss.level().isClientSide && valid(boss) && !boss.hasOrbitalShields();
    }
    public static boolean summon(ShenronBossEntity boss) {
        if (!canSummon(boss) || !(boss.level() instanceof ServerLevel level)) return false;
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++)
            boss.setOrbitalShieldDurability(i, ShenronOrbitalShieldRules.MAX_DURABILITY);
        boss.setOrbitalShieldBorn(level.getGameTime());
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) {
            Vec3 p = position(boss, com.bich.shenron.temporal.TemporalEntityTime.time(boss), i);
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z,
                    10, 0.45D, 0.8D, 0.45D, 0.045D);
        }
        level.playSound(null, boss.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 1.2F, 0.8F);
        return true;
    }
    public static double radius(ShenronBossEntity boss) {
        return Math.max(2.2D, boss.getBbWidth() * 0.65D + 1.0D);
    }
    public static Vec3 position(ShenronBossEntity boss, double tick, int slot) {
        double angle = ShenronOrbitalShieldRules.angle(tick, slot);
        return boss.position().add(Math.cos(angle) * radius(boss),
                boss.getBbHeight() * 0.55D + Math.sin(angle * 2) * 0.12D,
                Math.sin(angle) * radius(boss));
    }

    /** Returns the unabsorbed part of this attack. A hit damages exactly one live ward. */
    public static float absorb(ShenronBossEntity boss, DamageSource source, float amount) {
        if (!(boss.level() instanceof ServerLevel level) || !valid(boss) || !boss.hasOrbitalShields()
                || source == null || !Float.isFinite(amount) || amount <= 0.0F
                || source.is(DamageTypes.GENERIC_KILL) || ShenronDamageRules.isSelfInflicted(source, boss))
            return amount;
        Entity attacker = source.getEntity();
        Entity direct = source.getDirectEntity();
        if ((attacker != null && (boss.isAlliedTo(attacker) || attacker.isAlliedTo(boss)))
                || (direct != null && (boss.isAlliedTo(direct) || direct.isAlliedTo(boss)))) return amount;
        boolean magic = source.is(Tags.DamageTypes.IS_MAGIC);
        boolean physical = source.is(Tags.DamageTypes.IS_PHYSICAL) || source.is(DamageTypeTags.IS_EXPLOSION);
        // Ordinary environmental immunities remain unchanged. Magic must reach the wards even
        // though Shenron's underlying body can be immune to its bypasses-armor damage type.
        if (!magic && (!physical || ShenronDamageRules.isImmuneDamage(source))) return amount;
        Vec3 origin = source.getSourcePosition();
        double targetAngle = origin == null ? 0.0D
                : Math.atan2(origin.z - boss.getZ(), origin.x - boss.getX());
        int slot = -1;
        double closest = Double.MAX_VALUE;
        for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) {
            if (boss.getOrbitalShieldDurability(i) <= 0.0F) continue;
            double angle = ShenronOrbitalShieldRules.angle(com.bich.shenron.temporal.TemporalEntityTime.time(boss), i);
            double distance = 1.0D - Math.cos(angle - targetAngle);
            if (distance < closest) { closest = distance; slot = i; }
        }
        if (slot < 0) return amount;
        float before = boss.getOrbitalShieldDurability(slot);
        float after = ShenronOrbitalShieldRules.durabilityAfter(before, amount, magic);
        long previousHit = boss.getOrbitalShieldHit();
        boss.setOrbitalShieldDurability(slot, after);
        boss.setOrbitalShieldHit(level.getGameTime() * 8L + slot);
        boss.rememberLastAttacker(source);
        // At most one ordinary impact burst per boss/tick; each real shatter still gets its own FX.
        if (after == 0.0F || previousHit < 0L || previousHit / 8L != level.getGameTime()) {
            Vec3 p = position(boss, com.bich.shenron.temporal.TemporalEntityTime.time(boss), slot);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z,
                    after == 0.0F ? 24 : 7, 0.5D, 0.8D, 0.5D, after == 0.0F ? 0.13D : 0.035D);
            if (after == 0.0F)
                level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z,
                        16, 0.6D, 0.9D, 0.6D, 0.12D);
            level.playSound(null, p.x, p.y, p.z,
                    after == 0.0F ? SoundEvents.AMETHYST_BLOCK_BREAK : SoundEvents.SHIELD_BLOCK,
                    SoundSource.HOSTILE, after == 0.0F ? 1.0F : 0.55F,
                    after == 0.0F ? 0.75F : 1.35F);
        }
        return ShenronOrbitalShieldRules.overflow(before, amount, magic);
    }

    public static void tick(ShenronBossEntity boss) {
        if (!boss.level().isClientSide && !valid(boss) && boss.hasOrbitalShields())
            for (int i = 0; i < ShenronOrbitalShieldRules.COUNT; i++) boss.setOrbitalShieldDurability(i, 0);
    }
}
