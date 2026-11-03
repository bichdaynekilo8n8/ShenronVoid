package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Private-Rage-only ultimate. 5s visible windup, 36-block locked beam,
 * 3s sustained firing with exactly one damage check every 10 world ticks.
 * The predicted line NEVER tracks its target after casting begins.
 */
public final class LindverUltimateLaserSystem {
    public static final int CHARGE_TICKS = 100;
    public static final int FIRE_TICKS = 60;
    public static final int TOTAL_TICKS = CHARGE_TICKS + FIRE_TICKS;
    private static final double RANGE = 36.0D;
    private static final double BEAM_RADIUS = 1.35D;
    private static final DustParticleOptions CHARGE =
            new DustParticleOptions(new Vector3f(1.0F, 0.18F, 0.28F), 1.45F);
    private static final DustParticleOptions CORE =
            new DustParticleOptions(new Vector3f(0.99F, 0.78F, 0.96F), 2.8F);
    private static final DustParticleOptions EDGE =
            new DustParticleOptions(new Vector3f(0.64F, 0.025F, 0.98F), 2.0F);
    private static final Map<UUID, Beam> CHANNELS = new HashMap<>();

    private LindverUltimateLaserSystem() { }

    private static final class Beam {
        final Vec3 anchor;
        final Vec3 origin;
        final Vec3 direction;
        int ticks;
        Beam(Vec3 anchor, Vec3 origin, Vec3 direction) {
            this.anchor = anchor;
            this.origin = origin;
            this.direction = direction;
        }
    }

    public static boolean canStart(ServerLevel level, LindverEntity caster,
                                   LivingEntity target) {
        return LindverRageSystem.getRage(caster) >= 100
                && !CHANNELS.containsKey(caster.getUUID())
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= 36.0D * 36.0D
                && caster.hasLineOfSight(target);
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!canStart(level, caster, target)) return false;
        // Lead by at most 12 ticks: a visible 5-second lock lets players dodge.
        Vec3 origin = caster.position().add(0.0D, caster.getBbHeight() * 0.65D, 0.0D);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        Vec3 velocity = target.getDeltaMovement();
        Vec3 predicted = targetCenter.add(velocity.scale(12.0D));
        Vec3 aim = predicted.subtract(origin);
        if (aim.lengthSqr() < 1.0E-5D) return false;
        if (!LindverRageSystem.consumeUltimate(caster)) return false;
        CHANNELS.put(caster.getUUID(), new Beam(caster.position(), origin, aim.normalize()));
        caster.getNavigation().stop();
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(false);
        level.playSound(null, caster.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 1.8F, 0.55F);
        return true;
    }

    public static boolean isActive(LindverEntity caster) {
        return CHANNELS.containsKey(caster.getUUID());
    }

    public static void advance(ServerLevel level, LindverEntity caster) {
        Beam beam = CHANNELS.get(caster.getUUID());
        if (beam == null) return;
        if (++beam.ticks > TOTAL_TICKS || !caster.isAlive()) {
            finish(caster);
            return;
        }
        // A stationary channel throughout both charging AND firing.
        caster.getNavigation().stop();
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setPos(beam.anchor.x, beam.anchor.y, beam.anchor.z);
        double yaw = Math.toDegrees(Math.atan2(-beam.direction.x, beam.direction.z));
        caster.setYRot((float) yaw);
        caster.setYBodyRot((float) yaw);
        caster.setYHeadRot((float) yaw);
        Vec3 end = visibleEnd(level, caster, beam);
        boolean firing = beam.ticks > CHARGE_TICKS;
        if (!firing) {
            // Permanent warning ray along the exact final trajectory. There is
            // no surprise late aim correction, tracking or guaranteed impact.
            if (beam.ticks % 2 == 0) drawLine(level, beam.origin, end, CHARGE, 1);
            if (beam.ticks % 10 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        beam.origin.x, beam.origin.y, beam.origin.z,
                        18, 0.8D, 0.8D, 0.8D, 0.09D);
            }
            if (beam.ticks == CHARGE_TICKS) {
                level.playSound(null, caster.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                        SoundSource.HOSTILE, 2.0F, 0.65F);
            }
        } else {
            // Visible at 10 Hz with particle lifetime overlap, without
            // spamming the server with hundreds of packets every tick.
            if (beam.ticks % 2 == 0) {
                drawLine(level, beam.origin, end, CORE, 1);
                drawLine(level, beam.origin, end, EDGE, 1);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z,
                        19, 1.1D, 1.1D, 1.1D, 0.13D);
            }
            // Six pulses: firing ticks 1,11,21,31,41,51.
            if ((beam.ticks - CHARGE_TICKS - 1) % 10 == 0)
                pulse(level, caster, beam.origin, end);
            if (beam.ticks == TOTAL_TICKS) finish(caster);
        }
    }

    private static Vec3 visibleEnd(ServerLevel level, LindverEntity caster, Beam beam) {
        Vec3 destination = beam.origin.add(beam.direction.scale(RANGE));
        // Never force-load chunks; the ray stays within loaded terrain.
        if (!level.hasChunkAt(BlockPos.containing(destination))) {
            double distance = RANGE;
            while (distance > 0.0D) {
                destination = beam.origin.add(beam.direction.scale(distance));
                if (level.hasChunkAt(BlockPos.containing(destination))) break;
                distance -= 2.0D;
            }
        }
        HitResult wall = level.clip(new ClipContext(beam.origin, destination,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return wall.getType() == HitResult.Type.MISS ? destination : wall.getLocation();
    }

    private static void drawLine(ServerLevel level, Vec3 from, Vec3 to,
                                 DustParticleOptions color, int density) {
        double length = from.distanceTo(to);
        int samples = Math.max(1, (int) (length * density));
        for (int i = 0; i <= samples; i++) {
            Vec3 position = from.lerp(to, (double) i / samples);
            level.sendParticles(color, position.x, position.y, position.z,
                    1, 0.035D, 0.035D, 0.035D, 0.0D);
        }
    }

    private static void pulse(ServerLevel level, LindverEntity caster,
                              Vec3 start, Vec3 end) {
        DamageSource voidSource = caster.damageSources().source(
                ModDamageTypes.SHENRON_VOID, caster);
        AABB line = new AABB(start, end).inflate(BEAM_RADIUS + 1.0D);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, line,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
            if (target.getBoundingBox().inflate(BEAM_RADIUS).clip(start, end).isEmpty())
                continue;
            float hpBefore = target.getHealth();
            float amount = (float) Math.min(1.0E9D,
                    99.0D + 0.99D * Math.max(0.0D, target.getMaxHealth()));
            // In contrast to Lindver's 100-damage *incoming* gate, the beam
            // applies its complete void value on each pulse. Normal vanilla
            // invulnerability frames are deliberately bypassed here.
            int frames = target.invulnerableTime;
            boolean hit;
            try {
                target.invulnerableTime = 0;
                hit = LindverCombatController.dealAttributedDamage(caster, target,
                        voidSource, amount);
            } finally {
                target.invulnerableTime = Math.max(frames, target.invulnerableTime);
            }
            // Honor the user's explicit 'ignore damage cap' rule even for
            // targets whose own boss pre-damage handler caps individual hits.
            // This follow-up drains only any shortfall from the same pulse.
            if (target.isAlive() && hpBefore > 0.0F) {
                float desired = Math.max(0.0F, hpBefore - amount);
                if (target.getHealth() > desired) {
                    target.setHealth(desired);
                    if (desired == 0.0F) target.die(voidSource);
                    hit = true;
                }
            }
            if (hit) {
                level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D,
                        target.getZ(), 35, 0.65D, 0.8D, 0.65D, 0.2D);
            }
        }
    }

    public static void finish(LindverEntity caster) {
        CHANNELS.remove(caster.getUUID());
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(false);
    }
}
