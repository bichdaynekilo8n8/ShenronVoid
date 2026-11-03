package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Skill 12, weight 234. Server-controlled flying orbit for 40 REAL seconds.
 * Every dash locks a world-space destination before moving; energy shots also
 * travel straight, never seek the player and never damage the terrain.
 */
public final class LindverAerialAssaultSystem {
    public static final int SELECTION_WEIGHT = 234;
    public static final double FINISH_TICK = 800.0D;
    private static final DustParticleOptions AZURE =
            new DustParticleOptions(new Vector3f(0.18F, 0.68F, 1.0F), 1.4F);
    private static final DustParticleOptions PURPLE =
            new DustParticleOptions(new Vector3f(0.77F, 0.22F, 0.98F), 1.65F);
    private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();

    private LindverAerialAssaultSystem() { }

    private static final class Flight {
        int ticks;
        double maneuverTime;
        double nextAction = 38.0D;
        int dashTicks;
        int blockedTicks;
        int cast;
        boolean scored;
        double phase;
        Vec3 dashDestination = Vec3.ZERO;
        final ArrayList<Orb> orbs = new ArrayList<>();
    }

    private static final class Orb {
        Vec3 pos;
        final Vec3 heading;
        int ticks;
        Orb(Vec3 pos, Vec3 heading) {
            this.pos = pos;
            this.heading = heading;
        }
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(caster);
        // A standalone Lindver has no shield at all: it may still fly for
        // 40 seconds. Only linked Lindver must have an intact Shenron shield.
        return (LindverCombatController.isStandalone(caster)
                    || (owner != null && owner.isAlive() && owner.hasShield()))
                && !FLIGHTS.containsKey(caster.getUUID())
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= 36.0D * 36.0D
                ? SELECTION_WEIGHT : 0;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (selectionWeight(level, caster, target) == 0) return false;
        Flight flight = new Flight();
        flight.phase = caster.getRandom().nextDouble() * Math.PI * 2.0D;
        FLIGHTS.put(caster.getUUID(), flight);
        caster.getNavigation().stop();
        caster.setCombatAnimationActive(false);
        caster.setOnGround(false);
        caster.setNoGravity(true);
        caster.setDeltaMovement(Vec3.ZERO);
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, caster.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP,
                SoundSource.HOSTILE, 1.5F, 1.2F);
        return true;
    }

    public static boolean isActive(LindverEntity caster) {
        return FLIGHTS.containsKey(caster.getUUID());
    }

    /** This skill's clock is WORLD ticks (not sped up by the HP passive). */
    public static void advance(ServerLevel level, LindverEntity caster,
                               LivingEntity target) {
        Flight flight = FLIGHTS.get(caster.getUUID());
        if (flight == null) return;
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(caster);
        if ((!LindverCombatController.isStandalone(caster)
                && (owner == null || !owner.isAlive() || !owner.hasShield()))
                || !LindverTacticalAI.isEnemy(level, caster, target)
                || ++flight.ticks >= (int) FINISH_TICK) {
            finish(caster);
            return;
        }
        double acceleration = caster.getAccelerationMultiplier();
        flight.maneuverTime += acceleration;
        Vec3 center = target.getBoundingBox().getCenter();
        flight.phase += 0.065D * caster.getAccelerationMultiplier();
        double radius = 7.5D + Math.sin(flight.ticks * 0.04D) * 2.1D;
        double vertical = 4.2D + 1.7D * Math.sin(flight.ticks * 0.075D);
        Vec3 goal = center.add(Math.cos(flight.phase) * radius, vertical,
                Math.sin(flight.phase) * radius);

        boolean dashing = flight.dashTicks > 0;
        if (dashing) {
            // No homing: the position is a snapshot from the instant of dash.
            goal = flight.dashDestination;
            flight.dashTicks--;
        }
        Vec3 from = caster.position();
        Vec3 towards = goal.subtract(from);
        double distance = towards.length();
        double speed = (dashing ? 2.0D : 0.67D) * acceleration;
        boolean teleported = false;
        if (distance > 0.03D) {
            Vec3 motion = towards.scale(Math.min(1.0D, speed / distance));
            Vec3 candidate = from.add(motion);
            if (level.hasChunkAt(BlockPos.containing(candidate))
                    && level.noCollision(caster, caster.getBoundingBox().move(motion))) {
                caster.setPos(candidate.x, candidate.y, candidate.z);
                caster.setDeltaMovement(Vec3.ZERO);
                flight.blockedTicks = 0;
                if (motion.horizontalDistanceSqr() > 1.0E-4D) {
                    float wantedYaw = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
                    float yaw = Mth.approachDegrees(caster.getYRot(), wantedYaw,
                            (float) Math.min(42.0D, 18.0D * acceleration));
                    caster.setYRot(yaw);
                    caster.setYBodyRot(yaw);
                    caster.setYHeadRot(yaw);
                }
            } else {
                flight.blockedTicks++;
                if (flight.dashTicks > 0) flight.dashTicks = 0;
            }
        }
        // A straight orbit vector cannot solve rooms, pillars or cliff lips.
        // After a short visible stall, use the normal collision-checked blink
        // and resume the aerial pattern instead of freezing for forty seconds.
        if (flight.blockedTicks >= 8) {
            teleported = LindverTacticalAI.blinkNear(level, caster, target, false);
            flight.blockedTicks = 0;
            flight.phase += Math.PI * 0.5D;
        }
        caster.setNoGravity(true);
        caster.setOnGround(false);
        caster.getNavigation().stop();
        if (dashing && !teleported) {
            if (!flight.scored && target.getBoundingBox().inflate(1.0D)
                    .clip(from, caster.position()).isPresent()) {
                flight.scored = true;
                float damage = (float) Math.min(Float.MAX_VALUE,
                        24.0D + target.getMaxHealth() * 0.06D);
                if (LindverCombatController.dealAttributedPhysicalDamage(caster, target, damage)) {
                    LindverRageSystem.onSkillHit(caster);
                    level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z,
                            28, 0.65D, 0.65D, 0.65D, 0.16D);
                }
            }
        }
        if (flight.maneuverTime >= flight.nextAction) {
            flight.maneuverTime = 0;
            flight.nextAction = 24.0D + caster.getRandom().nextInt(22);
            flight.scored = false;
            if (caster.getRandom().nextBoolean()) {
                // Charge at the CURRENT location only; the enemy may move.
                flight.dashDestination = center;
                flight.dashTicks = 12;
                level.playSound(null, caster.blockPosition(), SoundEvents.TRIDENT_RIPTIDE_2.value(),
                        SoundSource.HOSTILE, 1.3F, 1.25F);
            } else {
                Vec3 origin = caster.position().add(0.0D, caster.getBbHeight() * 0.6D, 0.0D);
                Vec3 aim = center.subtract(origin);
                if (aim.lengthSqr() > 1.0E-6D) {
                    flight.orbs.add(new Orb(origin, aim.normalize()));
                    level.playSound(null, caster.blockPosition(), SoundEvents.BEACON_POWER_SELECT,
                            SoundSource.HOSTILE, 0.9F, 1.55F);
                }
            }
        }
        tickOrbs(level, caster, flight);
        if (flight.ticks % 3 == 0) {
            Vec3 trail = caster.position().add(0.0D, 1.0D, 0.0D);
            level.sendParticles(PURPLE, trail.x, trail.y, trail.z,
                    9, 0.55D, 0.4D, 0.55D, 0.03D);
            level.sendParticles(ParticleTypes.CLOUD, trail.x, trail.y, trail.z,
                    3, 0.3D, 0.25D, 0.3D, 0.03D);
        }
    }

    private static void tickOrbs(ServerLevel level, LindverEntity caster, Flight flight) {
        Iterator<Orb> iterator = flight.orbs.iterator();
        while (iterator.hasNext()) {
            Orb orb = iterator.next();
            Vec3 start = orb.pos;
            Vec3 end = start.add(orb.heading.scale(1.42D));
            if (++orb.ticks > 58 || !level.hasChunkAt(BlockPos.containing(end))) {
                iterator.remove();
                continue;
            }
            HitResult wall = level.clip(new ClipContext(start, end,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            Vec3 endVisible = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
            LivingEntity hit = null;
            double nearest = Double.POSITIVE_INFINITY;
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                    new AABB(start, endVisible).inflate(0.8D),
                    entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
                if (victim.getBoundingBox().inflate(0.55D).clip(start, endVisible).isPresent()) {
                    double measure = victim.distanceToSqr(start);
                    if (measure < nearest) {
                        nearest = measure;
                        hit = victim;
                    }
                }
            }
            level.sendParticles(AZURE, endVisible.x, endVisible.y, endVisible.z,
                    5, 0.22D, 0.22D, 0.22D, 0.035D);
            level.sendParticles(ParticleTypes.END_ROD, endVisible.x, endVisible.y,
                    endVisible.z, 2, 0.12D, 0.12D, 0.12D, 0.015D);
            if (hit != null || wall.getType() != HitResult.Type.MISS) {
                explode(level, caster, endVisible);
                iterator.remove();
            } else orb.pos = end;
        }
    }

    private static void explode(ServerLevel level, LindverEntity caster, Vec3 center) {
        // A magical spherical burst on contact, without block destruction.
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                3, 0.48D, 0.48D, 0.48D, 0.03D);
        level.sendParticles(PURPLE, center.x, center.y, center.z,
                38, 1.2D, 1.2D, 1.2D, 0.06D);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.85F, 1.45F);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(center, center).inflate(2.35D),
                entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
            if (!victim.getBoundingBox().inflate(2.35D).contains(center)) continue;
            float magic = (float) Math.min(Float.MAX_VALUE,
                    36.0D + victim.getMaxHealth() * 0.02D);
            boolean hit = LindverCombatController.dealAttributedDamage(caster, victim,
                    caster.damageSources().source(DamageTypes.MAGIC, caster), magic);
            // Separate void component: 2 true void points on top of magic damage.
            int invulnerable = victim.invulnerableTime;
            try {
                victim.invulnerableTime = 0;
                hit |= LindverCombatController.dealAttributedDamage(caster, victim,
                        caster.damageSources().source(ModDamageTypes.SHENRON_VOID, caster), 2.0F);
            } finally {
                victim.invulnerableTime = Math.max(invulnerable, victim.invulnerableTime);
            }
            if (hit) LindverRageSystem.onSkillHit(caster);
        }
    }

    public static void finish(LindverEntity caster) {
        FLIGHTS.remove(caster.getUUID());

        // Stop the skill's manually controlled flight.
        caster.setDeltaMovement(Vec3.ZERO);

        // Return to normal ground-based movement.
        caster.setNoGravity(false);

        caster.setCombatAnimationActive(false);

        caster.getNavigation().stop();
    }
}
