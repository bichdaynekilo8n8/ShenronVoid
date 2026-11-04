package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-owned channel. No target tracking, accelerated clock or catch-up damage. */
public final class LindverUltimateLaserSystem {
    public static final int CHARGE_TICKS = LindverUltimateLaserRules.CHARGE_TICKS;
    public static final int FIRE_TICKS = LindverUltimateLaserRules.FIRE_TICKS;
    public static final int TOTAL_TICKS = LindverUltimateLaserRules.TOTAL_TICKS;
    private static final String COOLDOWN = "ShenronVoidLindverUltimateReadyAt";
    private static final Map<UUID, Beam> CHANNELS = new HashMap<>();
    private LindverUltimateLaserSystem() { }

    private static final class Beam {
        final LindverEntity caster;
        final ServerLevel level;
        final UUID victim;
        final Vec3 anchor, origin, direction;
        final double[][] axes;
        final long started;
        final boolean previousNoGravity;
        long lastTick;
        Beam(ServerLevel level, LindverEntity caster, LivingEntity target, Vec3 origin, Vec3 direction) {
            this.caster = caster; this.level = level; this.victim = target.getUUID();
            this.anchor = caster.position(); this.origin = origin; this.direction = direction;
            this.started = level.getGameTime(); this.lastTick = started;
            this.previousNoGravity = caster.isNoGravity();
            Vec3 side = direction.cross(Math.abs(direction.y) > 0.99D
                    ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            Vec3 up = side.cross(direction).normalize();
            axes = new double[][]{{side.x, side.y, side.z}, {up.x, up.y, up.z},
                    {direction.x, direction.y, direction.z}};
        }
    }

    public static boolean canStart(ServerLevel level, LindverEntity caster, LivingEntity target) {
        return level != null && caster != null && caster.level() == level && caster.isAlive()
                && !caster.isRemoved() && !caster.isNoAi() && !caster.isSummoning()
                && !ShenronStunHandler.isStunned(caster)
                && !LindverCombatController.hasActiveAttack(caster)
                && LindverRageSystem.getRage(caster) == 100
                && level.getGameTime() >= caster.getPersistentData().getLong(COOLDOWN)
                && !CHANNELS.containsKey(caster.getUUID())
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= 36.0D * 36.0D
                && caster.hasLineOfSight(target);
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (!canStart(level, caster, target)) return false;
        Vec3 origin = caster.position().add(0, caster.getBbHeight() * 0.65D, 0);
        Vec3 aim = target.getBoundingBox().getCenter().subtract(origin);
        if (!Double.isFinite(aim.lengthSqr()) || aim.lengthSqr() < 1.0E-5D) return false;
        if (!LindverRageSystem.consumeUltimate(caster)) return false;
        Beam beam = new Beam(level, caster, target, origin, aim.normalize());
        CHANNELS.put(caster.getUUID(), beam);
        // Persist at acceptance: unloading/reloading cannot refund Rage or bypass recovery.
        caster.getPersistentData().putLong(COOLDOWN,
                beam.started + TOTAL_TICKS + LindverUltimateLaserRules.COOLDOWN_TICKS);
        caster.beginUltimateLaser(beam.direction, (float) (origin.y - beam.anchor.y),
                (float) origin.distanceTo(visibleEnd(beam)), beam.started);
        hold(caster, beam);
        level.playSound(null, caster.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 1.8F, 0.55F);
        return true;
    }

    /** Existing operator cooldown reset also covers the dedicated Ultimate gate. */
    public static void resetCooldownForCommand(LindverEntity caster) {
        if (!caster.level().isClientSide && !isActive(caster))
            caster.getPersistentData().putLong(COOLDOWN, 0L);
    }

    public static boolean isActive(LindverEntity caster) {
        Beam beam = CHANNELS.get(caster.getUUID());
        return beam != null && beam.caster == caster;
    }

    /** Called before vanilla movement as well as by the combat action. */
    public static void validate(ServerLevel level, LindverEntity caster) {
        Beam beam = CHANNELS.get(caster.getUUID());
        if (beam == null || beam.caster != caster) return;
        long age = level.getGameTime() - beam.started;
        boolean invalidTarget = age < CHARGE_TICKS
                && (!(level.getEntity(beam.victim) instanceof LivingEntity target)
                    || !LindverTacticalAI.isEnemy(level, caster, target));
        if (level != beam.level || !caster.isAlive() || caster.isRemoved() || caster.isNoAi()
                || caster.isSummoning() || ShenronStunHandler.isStunned(caster)
                || LindverCombatController.getCurrentSkillId(caster) != 14
                || age < 0 || age >= TOTAL_TICKS || invalidTarget
                // External teleport interrupts instead of snapping back across terrain/dimensions.
                || caster.position().distanceToSqr(beam.anchor) > 0.25D) {
            LindverCombatController.cancelUltimate(caster);
            return;
        }
        hold(caster, beam);
    }

    private static void hold(LindverEntity caster, Beam beam) {
        caster.getNavigation().stop(); caster.setNoGravity(true);
        caster.setDeltaMovement(Vec3.ZERO); caster.setPos(beam.anchor.x, beam.anchor.y, beam.anchor.z);
        caster.setSpeed(0); caster.setZza(0); caster.setXxa(0); caster.fallDistance = 0;
        float yaw = (float) Math.toDegrees(Math.atan2(-beam.direction.x, beam.direction.z));
        caster.setYRot(yaw); caster.setYBodyRot(yaw); caster.setYHeadRot(yaw);
        caster.setXRot((float) -Math.toDegrees(Math.asin(beam.direction.y)));
    }

    public static void advance(ServerLevel level, LindverEntity caster) {
        validate(level, caster);
        Beam beam = CHANNELS.get(caster.getUUID());
        if (beam == null || beam.caster != caster) return;
        long now = level.getGameTime();
        if (now <= beam.lastTick) return;
        // Claim this world tick BEFORE any damage callback can reenter the channel.
        beam.lastTick = now;
        long age = now - beam.started;
        Vec3 end = visibleEnd(beam);
        caster.updateUltimateLaser(LindverUltimateLaserRules.firing(age) ? 2 : 1,
                (float) beam.origin.distanceTo(end));
        if (age == CHARGE_TICKS)
            level.playSound(null, caster.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                    SoundSource.HOSTILE, 2.0F, 0.65F);
        // Only six possible world ages: 100,110,120,130,140,150. No catch-up bursts.
        if (LindverUltimateLaserRules.pulse(age)) pulse(level, caster, beam, end);
        if (age % 10 == 0)
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, beam.origin.x, beam.origin.y, beam.origin.z,
                    8, 0.55D, 0.55D, 0.55D, 0.04D);
    }

    private static Vec3 visibleEnd(Beam beam) {
        double length = 0;
        // Check the WHOLE path, not just the destination. Never load an intervening chunk.
        for (double d = 0; d <= LindverUltimateLaserRules.RANGE; d += 1.0D) {
            if (!beam.level.hasChunkAt(BlockPos.containing(beam.origin.add(beam.direction.scale(d))))) break;
            length = d;
        }
        Vec3 destination = beam.origin.add(beam.direction.scale(length));
        HitResult wall = beam.level.clip(new ClipContext(beam.origin, destination,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, beam.caster));
        return wall.getType() == HitResult.Type.MISS ? destination : wall.getLocation();
    }

    private static void pulse(ServerLevel level, LindverEntity caster, Beam beam, Vec3 end) {
        DamageSource source = caster.damageSources().source(ModDamageTypes.SHENRON_VOID, caster);
        double length = beam.origin.distanceTo(end);
        Vec3 center = beam.origin.lerp(end, 0.5D);
        AABB broad = new AABB(beam.origin, end).inflate(LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, broad,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
            if (!isActive(caster)) break; // Death/removal during a hit cancels the remaining batch.
            AABB box = target.getBoundingBox();
            if (!LindverUltimateLaserRules.intersects(new double[]{center.x, center.y, center.z},
                    beam.axes, length, new double[]{box.minX, box.minY, box.minZ},
                    new double[]{box.maxX, box.maxY, box.maxZ})) continue;
            LindverCombatController.dealUltimateVoidDamage(caster, target, source,
                    LindverUltimateLaserRules.damage(target.getMaxHealth()));
        }
    }

    public static void finish(LindverEntity caster) {
        Beam beam = CHANNELS.get(caster.getUUID());
        if (beam != null && beam.caster == caster) {
            CHANNELS.remove(caster.getUUID());
            caster.setNoGravity(beam.previousNoGravity);
            caster.setDeltaMovement(Vec3.ZERO); caster.setXRot(0); caster.fallDistance = 0;
        }
        caster.endUltimateLaser();
    }

    public static void levelUnloaded(ServerLevel level) {
        for (Beam beam : java.util.List.copyOf(CHANNELS.values()))
            if (beam.level == level) LindverCombatController.cancelUltimate(beam.caster);
    }
}
