package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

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

/** Server-owned channel: live charge aim, then an immutable firing direction. */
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
        final Vec3 anchor;
        Vec3 origin;
        Vec3 direction;
        double[][] axes;
        boolean locked;
        final boolean nativeAim;
        final long started;
        final boolean previousNoGravity;
        long lastTick;
        Beam(ServerLevel level, LindverEntity caster, LivingEntity target, Vec3 origin, Vec3 direction) {
            this.caster = caster; this.level = level; this.victim = target.getUUID();
            this.anchor = caster.position(); this.origin = origin;
            this.started = com.bich.shenron.temporal.TemporalEntityTime.time(caster); this.lastTick = started;
            this.previousNoGravity = caster.isNoGravity();
            this.nativeAim = usesNativeAim(caster);
            aim(direction);
        }

        void aim(Vec3 next) {
            // Match the VECTOR3 wire precision before deriving either visuals or hit axes.
            direction = new Vec3((float) next.x, (float) next.y, (float) next.z).normalize();
            Vec3 side = direction.cross(Math.abs(direction.y) > 0.99D
                    ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            Vec3 up = side.cross(direction).normalize();
            axes = new double[][]{{side.x, side.y, side.z}, {up.x, up.y, up.z},
                    {direction.x, direction.y, direction.z}};
        }
    }

    private static boolean usesNativeAim(LindverEntity caster) {
        return caster.isPhaseFiveUltimateShadow() || LindverTacticalAI.adaptive(caster);
    }

    static Vec3 origin(LindverEntity caster) {
        return caster.position().add(socketOffset(caster, caster.getLookAngle(), 0, false));
    }

    public static double clipTick(boolean fire, double age) {
        return fire ? Math.max(0, age - CHARGE_TICKS) % 6 : Math.clamp(age, 0, CHARGE_TICKS);
    }

    public static float rootRecoil(double age) {
        double fireAge = age - CHARGE_TICKS;
        return fireAge < 0 ? 0 : .62F * (float) (Math.exp(-(fireAge % 10) * .67)
                * Math.clamp((TOTAL_TICKS - age) / 9, 0, 1));
    }

    public static Vec3 socketOffset(LindverEntity caster, Vec3 direction, double age, boolean fire) {
        return laserSocket(caster, direction, age, fire, CastingSockets.Socket.MOUTH).subtract(caster.position());
    }

    private static Vec3 laserSocket(LindverEntity caster, Vec3 direction, double age,
                                    boolean fire, CastingSockets.Socket socket) {
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        float pitch = (float) -Math.asin(Math.clamp(direction.y, -1, 1));
        return CastingSockets.lindver(caster, fire ? "ultimate_fire" : "ultimate_charge", clipTick(fire, age),
                socket, yaw, pitch, 0, rootRecoil(age)).point();
    }

    public static boolean canStart(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster)) return true;
        return level != null && caster != null && caster.level() == level && caster.isAlive()
                && !caster.isRemoved() && !(caster.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(caster)) && !(caster.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(caster))
                && !ShenronStunHandler.isStunned(caster)
                && !LindverCombatController.hasActiveAttack(caster)
                && !caster.isPhaseFiveShadow()
                && LindverRageSystem.getRage(caster) == 100
                && com.bich.shenron.temporal.TemporalEntityTime.time(caster) >= caster.getPersistentData().getLong(COOLDOWN)
                && !CHANNELS.containsKey(caster.getUUID())
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= 36.0D * 36.0D
                && caster.hasLineOfSight(target);
    }

    public static boolean start(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (!canStart(level, caster, target)) return false;
        return startChannel(level, caster, target, false);
    }

    /** Owned one-shot entry; the summoned shade brings its own full Rage charge. */
    static boolean startShadow(ServerLevel level, LindverEntity caster, LivingEntity target) {
        if (level == null || caster == null || caster.level() != level || !caster.isAlive()
                || caster.isRemoved() || (caster.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(caster)) || (caster.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(caster))
                || ShenronStunHandler.isStunned(caster) || LindverCombatController.hasActiveAttack(caster)
                || CHANNELS.containsKey(caster.getUUID())
                || !ShenronPhase5LindverUltimateShadow.canBegin(level, caster, target)
                || !LindverTacticalAI.isEnemy(level, caster, target)
                || caster.distanceToSqr(target) > LindverUltimateLaserRules.RANGE * LindverUltimateLaserRules.RANGE
                || !caster.hasLineOfSight(target)) return false;
        return startChannel(level, caster, target, true);
    }

    private static boolean startChannel(ServerLevel level, LindverEntity caster, LivingEntity target, boolean shadow) {
        Vec3 origin = origin(caster);
        Vec3 aim = target.getBoundingBox().getCenter().subtract(origin);
        if (!Double.isFinite(aim.lengthSqr()) || aim.lengthSqr() < 1.0E-5D) return false;
        if(usesNativeAim(caster)&&Double.isFinite(caster.getLookAngle().lengthSqr())
                &&caster.getLookAngle().lengthSqr()>.01)aim=caster.getLookAngle();
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && !LindverRageSystem.consumeUltimate(caster)) return false;
        // Spending 100 Rage and earning +2 for the committed cast are two
        // distinct operations. Every caster owns its resource, including a shade.
        LindverRageSystem.onSkillCast(caster);
        if (shadow) ShenronPhase5LindverUltimateShadow.markStarted(caster);
        Beam beam = new Beam(level, caster, target, origin, aim.normalize());
        beam.origin = socketOffset(caster, beam.direction, 0, false).add(beam.anchor);
        CHANNELS.put(caster.getUUID(), beam);
        ArenaResonance.begin(caster, ArenaResonanceProfile.LINDVER_ULTIMATE_LASER, visibleEnd(beam, 0));
        // Persist at acceptance: unloading/reloading cannot refund Rage or bypass recovery.
        caster.getPersistentData().putLong(COOLDOWN,
                beam.started + TOTAL_TICKS + LindverUltimateLaserRules.COOLDOWN_TICKS);
        caster.beginUltimateLaser(beam.direction, (float) (beam.origin.y - beam.anchor.y),
                (float) beam.origin.distanceTo(visibleEnd(beam, 0)), beam.started);
        LindverCombatController.publishLaserFrame(caster, 0, false);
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
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(caster) - beam.started;
        LivingEntity victim = level.getEntity(beam.victim) instanceof LivingEntity found
                ? found : null;
        boolean validTarget = victim != null && !victim.isRemoved()
                && LindverTacticalAI.isEnemy(level, caster, victim);
        boolean inChargeRange = validTarget && caster.distanceToSqr(victim)
                <= LindverUltimateLaserRules.RANGE * LindverUltimateLaserRules.RANGE;
        boolean invalidTarget = !com.bich.shenron.command.ForceSkillTest.active(caster)
                && !ShenronPhase5LindverUltimateShadow.keepsRageTime(caster)
                && LindverUltimateLaserRules.mustCancelForTarget(
                age, validTarget, inChargeRange);
        if (level != beam.level || !caster.isAlive() || caster.isRemoved() || (caster.isNoAi() && !com.bich.shenron.command.ForceSkillTest.active(caster))
                || (caster.isSummoning() && !com.bich.shenron.command.ForceSkillTest.active(caster)) || ShenronStunHandler.isStunned(caster)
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
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(caster);
        if (now <= beam.lastTick) return;
        // Claim this world tick BEFORE any damage callback can reenter the channel.
        beam.lastTick = now;
        long age = now - beam.started;
        if (!beam.locked) {
            // Sample after entity movement, once per world tick, including the release boundary.
            // If a tick was skipped, retain the last charge sample rather than track during fire.
            boolean nativeAI=beam.nativeAim;
            long lock=nativeAI?LindverUltimateLaserRules.NATIVE_AIM_LOCK_TICKS:CHARGE_TICKS;
            if (age <= lock) {
                if (level.getEntity(beam.victim) instanceof LivingEntity target
                        && (!ShenronPhase5LindverUltimateShadow.keepsRageTime(caster)
                            || LindverTacticalAI.isEnemy(level, caster, target))) {
                    Vec3 aim = target.getBoundingBox().getCenter().subtract(beam.origin);
                    // An overlapping target has no unique bearing: preserve the last valid direction.
                    if (Double.isFinite(aim.lengthSqr()) && aim.lengthSqr() >= 1.0E-5D)
                        if(!nativeAI)beam.aim(aim.normalize());
                        else if(caster.hasLineOfSight(target)){
                            Vec3 desired=aim.normalize();
                            double angle=Math.acos(net.minecraft.util.Mth.clamp(beam.direction.dot(desired),-1,1));
                            double blend=angle<1e-6?1:Math.min(1,Math.toRadians(LindverSkillSelectionRules.AIM_TURN_DEGREES)/angle);
                            Vec3 next=beam.direction.lerp(desired,blend);
                            if(next.lengthSqr()>1e-8)beam.aim(next.normalize());
                        }
                }
            }
            if (age >= lock) {
                beam.locked = true;
                caster.setUltimateLaserAimLocked(true);
            }
        }
        hold(caster, beam);
        beam.origin = beam.anchor.add(socketOffset(caster, beam.direction, age, LindverUltimateLaserRules.firing(age)));
        Vec3 end = visibleEnd(beam, age);
        caster.updateUltimateLaser(LindverUltimateLaserRules.firing(age) ? 2 : 1, beam.direction,
                (float) beam.origin.distanceTo(end));
        LindverCombatController.publishLaserFrame(caster, (int) age, false);
        if (LindverUltimateLaserRules.firing(age)) {
            ArenaResonance.beam(caster, ArenaResonanceProfile.LINDVER_ULTIMATE_LASER, beam.origin, end);
            LindverCombatController.recordNativeRelease(caster,14);
        }
        if (age == CHARGE_TICKS)
            level.playSound(null, caster.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL,
                    SoundSource.HOSTILE, 2.0F, 0.65F);
        // Only six possible world ages: 100,110,120,130,140,150. No catch-up bursts.
        if (LindverUltimateLaserRules.pulse(age)) {
            CastingDebug.trace(caster, beam.origin, end, LindverUltimateLaserRules.RADIUS);
            pulse(level, caster, beam, end);
        }
        if (age % 10 == 0 && !caster.isPhaseFiveShadow())
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, beam.origin.x, beam.origin.y, beam.origin.z,
                    8, .12D, .12D, .12D, 0.04D);
    }

    private static Vec3 visibleEnd(Beam beam, long age) {
        Vec3 chest = laserSocket(beam.caster, beam.direction, age, LindverUltimateLaserRules.firing(age),
                CastingSockets.Socket.CHEST);
        if (beam.level.clip(new ClipContext(chest, beam.origin, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, beam.caster)).getType() == HitResult.Type.BLOCK) return beam.origin;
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
        if (length < 1e-4) return;
        Vec3 center = beam.origin.lerp(end, 0.5D);
        AABB broad = new AABB(beam.origin, end).inflate(LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, broad,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
            if (!isActive(caster)) break; // Death/removal during a hit cancels the remaining batch.
            AABB box = target.getBoundingBox();
            if (!LindverUltimateLaserRules.intersects(new double[]{center.x, center.y, center.z},
                    beam.axes, length, new double[]{box.minX, box.minY, box.minZ},
                    new double[]{box.maxX, box.maxY, box.maxZ})) continue;
            // Beam width must not leak damage around the clipped wall endpoint.
            if (level.clip(new ClipContext(beam.origin, box.getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType()
                    == HitResult.Type.BLOCK) continue;
            boolean landed = LindverCombatController.dealUltimateVoidDamage(caster, target, source,
                    LindverUltimateLaserRules.damage(target.getMaxHealth()));
            // Raw Void damage intentionally skips LivingDamageEvent; explicitly
            // award the same once-per-cast Rage and Death Mark as ordinary hits.
            if (landed) {
                LindverRageSystem.onSkillHit(caster);
                LindverDeathMarkSystem.onDirectVoidHit(level, caster, target);
            }
        }
    }

    public static void finish(LindverEntity caster) {
        Beam beam = CHANNELS.get(caster.getUUID());
        boolean complete = false;
        if (beam != null && beam.caster == caster) {
            CHANNELS.remove(caster.getUUID());
            complete = caster.isAlive() && !ShenronStunHandler.isStunned(caster)
                    && com.bich.shenron.temporal.TemporalEntityTime.time(caster) - beam.started >= TOTAL_TICKS;
            LindverCombatController.recordNativeOutcome(caster,14,complete);
            caster.setNoGravity(beam.previousNoGravity);
            caster.setDeltaMovement(Vec3.ZERO); caster.setXRot(0); caster.fallDistance = 0;
        }
        boolean active = caster.getUltimateLaserPhase() != 0;
        caster.endUltimateLaser();
        if (active) LindverCombatController.publishLaserFrame(caster, 0, complete);
    }

    public static void levelUnloaded(ServerLevel level) {
        for (Beam beam : java.util.List.copyOf(CHANNELS.values()))
            if (beam.level == level) LindverCombatController.cancelUltimate(beam.caster);
    }
}
