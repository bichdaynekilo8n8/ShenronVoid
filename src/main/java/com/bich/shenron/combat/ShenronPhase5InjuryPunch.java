package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Cast-local effects; the existing Goal owns timing/cancellation. No extra ticking entity or task. */
public final class ShenronPhase5InjuryPunch {
    private ShenronPhase5InjuryPunch() { }
    public static void tick(ServerLevel level, ShenronBossEntity boss, LivingEntity target, int elapsed) {
        if (!boss.canUseFullPhase5Skills() || boss.isAwakening() || !boss.isAlive()) return;
        if (elapsed < ShenronInjuryRules.CHARGE_TICKS) {
            pull(level, boss);
            if (elapsed % 5 == 0)
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, boss.getX(), boss.getY() + 1.2,
                        boss.getZ(), 6, .65, .55, .65, .035);
            if (elapsed % 20 == 0)
                level.playSound(null, boss.blockPosition(), SoundEvents.WARDEN_HEARTBEAT,
                        SoundSource.HOSTILE, 1.2F, .65F + elapsed * .005F);
        }
        if (elapsed != ShenronInjuryRules.IMPACT_TICK) return;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"INJURY_PUNCH");
        Vec3 forward = boss.getLookAngle();
        Vec3 attackOrigin=boss.position().add(0,1.25,0);
        ArenaResonance.impact(boss, ArenaResonanceProfile.INJURY_PUNCH, boss.position().add(forward.scale(2)));
        Vec3 fist = attackOrigin.add(forward.scale(1.2));
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, fist.x, fist.y, fist.z,
                1, 0, 0, 0, 0);
        level.playSound(null, boss.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG,
                SoundSource.HOSTILE, 1.8F, .65F);
        // A single physical hit. Existing Injury can amplify it; the newly earned stack follows the hit.
        if (target != null && ShenronPhase5AbsoluteAnnihilation.distanceSquaredToBox(
                        attackOrigin,target.getBoundingBox()) <= ShenronInjuryRules.REACH * ShenronInjuryRules.REACH
                && (!boss.usesPhase5Tactics()||forward.dot(target.getBoundingBox().getCenter().subtract(attackOrigin).normalize())>=Math.cos(Math.toRadians(55)))
                && level.clip(new net.minecraft.world.level.ClipContext(attackOrigin,target.getBoundingBox().getCenter(),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,boss))
                        .getType()==net.minecraft.world.phys.HitResult.Type.MISS
                && ShenronCombatDamage.hitInjuryPunch(boss, target)) {
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.confirmedPhase5Hit(boss,"INJURY_PUNCH",target);
            ShenronInjuryEffect.apply(boss, target, ShenronInjuryRules.EFFECT_TICKS);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * .6,
                    target.getZ(), 12, .3, .3, .3, .06);
        }
    }

    private static void pull(ServerLevel level, ShenronBossEntity boss) {
        double radius = ShenronInjuryRules.PULL_RADIUS;
        Vec3 center = boss.position().add(0, .8, 0);
        // Living mobs, dropped items and projectiles are all movable entities; the caster/allies are excluded.
        for (Entity entity : level.getEntities(boss, boss.getBoundingBox().inflate(radius),
                e -> !e.isRemoved() && !e.isSpectator() && !e.isPassenger() && !boss.isAlliedTo(e)
                        && com.bich.shenron.world.altar.AltarEncounter.affects(boss, e))) {
            if (entity instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (boss.distanceToSqr(entity) > radius * radius || !boss.hasLineOfSight(entity)) continue;
            Vec3 delta = center.subtract(entity.position());
            double distance = delta.length();
            if (distance < 1.6) continue;
            Vec3 old = entity.getDeltaMovement();
            Vec3 velocity = old.add(delta.scale(Math.min(.095, (distance - 1.6) * .018) / distance));
            double horizontal = velocity.horizontalDistance();
            if (horizontal > .55) velocity = new Vec3(velocity.x * .55 / horizontal, velocity.y, velocity.z * .55 / horizontal);
            entity.setDeltaMovement(new Vec3(velocity.x, Math.max(-.25, Math.min(.22, velocity.y)), velocity.z));
            entity.hurtMarked = true;
        }
    }
}
