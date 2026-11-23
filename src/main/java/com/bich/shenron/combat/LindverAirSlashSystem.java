package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

/**
 * Lindver Skill 2: a fast, straight, non-homing air slash.
 * 3000 points are an AI selection weight, NOT a cost from the 100 Rage cap.
 * One slash strikes the first enemy on its flight path for physical damage:
 * 50 + 15% of the victim's missing health at the precise impact tick.
 *
 * Server-side NBT state survives save/reload; hit detection sweeps the entire
 * travelled segment each tick to avoid tunnelling through fast-moving targets.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverAirSlashSystem {
    public static final int SKILL_TWO_WEIGHT = 3000;
    private static final double BASE_DAMAGE = 50.0D;
    private static final double MISSING_HEALTH_RATIO = 0.15D;
    private static final double SPEED_PER_TICK = 4.0D;
    private static final int MAX_FLIGHT_TICKS = 24;
    private static final double TARGET_SELECTION_RANGE = 64.0D;
    private static final double BLADE_RADIUS = 0.72D;
    private static final String SHOT_KEY = "ShenronVoidLindverAirSlash";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String DX = "DX";
    private static final String DY = "DY";
    private static final String DZ = "DZ";
    private static final String AGE = "Age";
    private static final DustParticleOptions SILVER =
            new DustParticleOptions(new Vector3f(0.82F, 0.91F, 1.0F), 1.45F);
    private static final DustParticleOptions VIOLET =
            new DustParticleOptions(new Vector3f(0.62F, 0.30F, 0.96F), 1.25F);

    private LindverAirSlashSystem() {}

    public static int selectionWeight(ServerLevel level, LindverEntity lindver,
                                      LivingEntity target) {
        return LindverCombatController.canBeginEarlySkill(level, lindver, 2)
                && LindverTacticalAI.isEnemy(level, lindver, target)
                && lindver.distanceToSqr(target) <= TARGET_SELECTION_RANGE * TARGET_SELECTION_RANGE
                && lindver.hasLineOfSight(target)
                && !lindver.getPersistentData().contains(SHOT_KEY, Tag.TAG_COMPOUND)
                ? SKILL_TWO_WEIGHT : 0;
    }

    /** Launch point at the polearm's forward side, not below the boss. */
    private static Vec3 launchOrigin(LindverEntity lindver, Vec3 direction) {
        return new Vec3(lindver.getX(),
                lindver.getY() + lindver.getBbHeight() * 0.60D, lindver.getZ())
                .add(direction.scale(Math.max(0.75D, lindver.getBbWidth() * 0.62D)));
    }

    /** Only called at cast/early telegraph. Never tracks after aim is locked. */
    public static Vec3 computeLockedDirection(LindverEntity lindver, LivingEntity target) {
        Vec3 from = new Vec3(lindver.getX(),
                lindver.getY() + lindver.getBbHeight() * 0.60D, lindver.getZ());
        Vec3 motion = target.getDeltaMovement();
        Vec3 lead = new Vec3(motion.x * 2.0D, motion.y * 1.0D, motion.z * 2.0D);
        if (lead.lengthSqr() > 1.44D) lead = lead.normalize().scale(1.2D);
        Vec3 delta = target.getBoundingBox().getCenter().add(lead).subtract(from);
        if (delta.lengthSqr() < 0.01D) return lindver.getLookAngle().normalize();
        return delta.normalize();
    }

    /** Server-authoritative projectile creation from an already locked vector. */
    public static void launch(ServerLevel level, LindverEntity lindver, Vec3 lockedDirection) {
        if (!lindver.isAlive() || lindver.level() != level || ShenronStunHandler.isStunned(lindver)
                || !LindverEarlySkillRules.validVector(lockedDirection.x, lockedDirection.y, lockedDirection.z)
                || lockedDirection.lengthSqr() < 0.01D
                || lindver.getPersistentData().contains(SHOT_KEY, Tag.TAG_COMPOUND)) return;
        Vec3 direction = lockedDirection.normalize();
        Vec3 origin = launchOrigin(lindver, direction);
        Vec3 chest = new Vec3(lindver.getX(), lindver.getY() + lindver.getBbHeight() * 0.60D, lindver.getZ());
        if (!LindverEarlySkillLifecycle.loaded(level, chest, origin, BLADE_RADIUS)
                || level.clip(new ClipContext(chest, origin, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, lindver)).getType() != HitResult.Type.MISS) return;
        CompoundTag shot = new CompoundTag();
        shot.putDouble(X, origin.x);
        shot.putDouble(Y, origin.y);
        shot.putDouble(Z, origin.z);
        shot.putDouble(DX, direction.x);
        shot.putDouble(DY, direction.y);
        shot.putDouble(DZ, direction.z);
        shot.putInt(AGE, 0);
        lindver.getPersistentData().put(SHOT_KEY, shot);
        LindverCombatController.recordNativeRelease(lindver,2);

        level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 1.4F, 0.78F);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                origin.x, origin.y, origin.z, 6,
                0.25D, 0.25D, 0.25D, 0.025D);
        level.sendParticles(SILVER, origin.x, origin.y, origin.z, 24,
                0.4D, 0.4D, 0.4D, 0.05D);
    }

    public static boolean hasPendingEffects(LindverEntity boss) {
        return boss.getPersistentData().contains(SHOT_KEY, Tag.TAG_COMPOUND);
    }

    public static void clear(LindverEntity boss) {
        boss.getPersistentData().remove(SHOT_KEY);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level)) return;
        CompoundTag data = lindver.getPersistentData();
        if (!data.contains(SHOT_KEY, Tag.TAG_COMPOUND)) return;
        if (!lindver.isAlive()) {
            data.remove(SHOT_KEY);
            return;
        }
        CompoundTag shot = data.getCompound(SHOT_KEY);
        int age = shot.getInt(AGE);
        if (age >= MAX_FLIGHT_TICKS) {
            data.remove(SHOT_KEY);
            return;
        }
        Vec3 from = new Vec3(shot.getDouble(X), shot.getDouble(Y), shot.getDouble(Z));
        Vec3 velocity = new Vec3(shot.getDouble(DX), shot.getDouble(DY), shot.getDouble(DZ));
        if (!LindverEarlySkillRules.validVector(from.x, from.y, from.z)
                || !LindverEarlySkillRules.validDirection(velocity.x, velocity.y, velocity.z)
                || age < 0) {
            data.remove(SHOT_KEY);
            return;
        }
        Vec3 to = from.add(velocity.scale(SPEED_PER_TICK * lindver.getAccelerationMultiplier()));

        if (!LindverEarlySkillLifecycle.loaded(level, from, to, BLADE_RADIUS)) {
            clear(lindver);
            return;
        }
        // Block collision first: do not damage a target standing behind walls.
        HitResult wall = level.clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lindver));
        Vec3 stop = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
        double maxHitDistanceSq = from.distanceToSqr(stop);

        LivingEntity hitEntity = null;
        Vec3 hitPoint = null;
        double nearestSq = maxHitDistanceSq + 0.00001D;
        AABB search = new AABB(from, stop).inflate(BLADE_RADIUS + 0.75D);
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, search,
                entity -> LindverTacticalAI.isEnemy(level, lindver, entity))) {
            // Inflated slash width must never let the attack clip through walls.
            HitResult occlusion = level.clip(new ClipContext(from,
                    candidate.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lindver));
            if (occlusion.getType() != HitResult.Type.MISS) continue;
            AABB collider = candidate.getBoundingBox().inflate(BLADE_RADIUS);
            Vec3 point = collider.contains(from) ? from : collider.clip(from, stop).orElse(null);
            if (point == null) continue;
            double distanceSq = from.distanceToSqr(point);
            if (distanceSq < nearestSq) {
                nearestSq = distanceSq;
                hitEntity = candidate;
                hitPoint = point;
            }
        }

        Vec3 visualStop = hitPoint != null ? hitPoint : stop;
        drawTravellingSlash(level, from, visualStop, velocity);
        if (hitEntity != null) {
            double missing = Math.max(0.0D,
                    hitEntity.getMaxHealth() - hitEntity.getHealth());
            float amount = (float) Math.min(Float.MAX_VALUE,
                    BASE_DAMAGE + missing * MISSING_HEALTH_RATIO);
            if (Float.isFinite(amount) && amount > 0.0F
                    && LindverCombatController.dealAttributedPhysicalDamage(
                            lindver, hitEntity, amount)) {
                LindverRageSystem.onSkillHit(lindver);
                level.sendParticles(ParticleTypes.CRIT,
                        hitPoint.x, hitPoint.y, hitPoint.z, 26,
                        0.55D, 0.45D, 0.55D, 0.14D);
                level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                        hitPoint.x, hitPoint.y, hitPoint.z, 8,
                        0.35D, 0.5D, 0.35D, 0.03D);
                level.playSound(null, hitPoint.x, hitPoint.y, hitPoint.z,
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.3F, 0.88F);
            }
            data.remove(SHOT_KEY); // Single-target impact: no repeat hits.
            return;
        }
        if (wall.getType() != HitResult.Type.MISS) {
            level.sendParticles(ParticleTypes.CLOUD,
                    stop.x, stop.y, stop.z, 11,
                    0.25D, 0.25D, 0.25D, 0.02D);
            data.remove(SHOT_KEY);
            return;
        }

        shot.putDouble(X, to.x);
        shot.putDouble(Y, to.y);
        shot.putDouble(Z, to.z);
        shot.putInt(AGE, age + 1);
        data.put(SHOT_KEY, shot);
    }

    private static void drawTravellingSlash(ServerLevel level, Vec3 from,
                                             Vec3 to, Vec3 direction) {
        Vec3 side = new Vec3(-direction.z, 0.0D, direction.x);
        if (side.lengthSqr() < 0.01D) side = new Vec3(1.0D, 0.0D, 0.0D);
        else side = side.normalize();
        for (int i = 0; i < 5; i++) {
            Vec3 point = from.lerp(to, (i + 1) / 5.0D);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    point.x, point.y, point.z, 1, 0.05D, 0.05D, 0.05D, 0.0D);
            level.sendParticles(SILVER, point.x, point.y, point.z,
                    2, 0.13D, 0.13D, 0.13D, 0.02D);
            Vec3 left = point.add(side.scale(0.56D));
            Vec3 right = point.subtract(side.scale(0.56D));
            level.sendParticles(VIOLET, left.x, left.y, left.z,
                    1, 0.06D, 0.06D, 0.06D, 0.0D);
            level.sendParticles(ParticleTypes.END_ROD, right.x, right.y, right.z,
                    1, 0.06D, 0.06D, 0.06D, 0.01D);
        }
    }
}
