package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.LindverEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Lindver Skill 7 (weight 1000): take off, follow a prevalidated jump arc,
 * and smash into a LOCKED landing spot. No homing, midair teleport or block
 * destruction. Only the original victim can be damaged, once at contact.
 */
public final class LindverDiveSlamSystem {
    public static final int SELECTION_WEIGHT = 1000;
    public static final double FINISH_TICK = 36.0D;
    private static final double LAND_TICK = 32.0D;
    private static final double SPEAR_TICK = 25.0D;
    private static final double MAX_CAST_RANGE = 22.0D;
    private static final double ATTACK_RADIUS = 2.65D;
    private static final String ACTIVE = "ShenronVoidLindverDiveSlamActive";
    private static final String IMPACTED = "ShenronVoidLindverDiveSlamImpacted";
    private static final String OLD_GRAVITY = "ShenronVoidLindverDiveSlamOldNoGravity";
    private static final String START_X = "ShenronVoidLindverDiveSlamStartX";
    private static final String START_Y = "ShenronVoidLindverDiveSlamStartY";
    private static final String START_Z = "ShenronVoidLindverDiveSlamStartZ";
    private static final String LAND_X = "ShenronVoidLindverDiveSlamLandX";
    private static final String LAND_Y = "ShenronVoidLindverDiveSlamLandY";
    private static final String LAND_Z = "ShenronVoidLindverDiveSlamLandZ";
    private static final String HEIGHT = "ShenronVoidLindverDiveSlamHeight";

    private static final DustParticleOptions VIOLET = new DustParticleOptions(
            new Vector3f(0.46F, 0.15F, 0.83F), 1.5F);
    private static final DustParticleOptions SILVER = new DustParticleOptions(
            new Vector3f(0.85F, 0.79F, 1.0F), 1.2F);

    private LindverDiveSlamSystem() { }

    private record Prepared(long tick, java.util.UUID target, Vec3 start, Vec3 targetAt, JumpPlan plan) { }
    private static final java.util.Map<LindverEntity, Prepared> PLANS = new java.util.WeakHashMap<>();
    private record JumpPlan(Vec3 start, Vec3 land, double height) { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 7)
                || !LindverTacticalAI.isEnemy(level, caster, target)) return 0;
        return prepare(level, caster, target) == null ? 0 : SELECTION_WEIGHT;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 7)
                || !LindverTacticalAI.isEnemy(level, caster, target)) return false;
        JumpPlan plan = prepare(level, caster, target);
        PLANS.remove(caster);
        if (plan == null) return false;
        CompoundTag data = caster.getPersistentData();
        data.putDouble(START_X, plan.start.x);
        data.putDouble(START_Y, plan.start.y);
        data.putDouble(START_Z, plan.start.z);
        data.putDouble(LAND_X, plan.land.x);
        data.putDouble(LAND_Y, plan.land.y);
        data.putDouble(LAND_Z, plan.land.z);
        data.putDouble(HEIGHT, plan.height);
        data.putBoolean(OLD_GRAVITY, caster.isNoGravity());
        data.putBoolean(IMPACTED, false);
        data.putBoolean(ACTIVE, true);
        caster.getNavigation().stop();
        caster.setNoGravity(true);
        caster.setOnGround(false);
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(true);
        caster.setMidSkillPose(LindverMidSkillRules.DIVE_FLIGHT);
        float yaw = (float) LindverMidSkillRules.yaw(plan.land.x - plan.start.x, plan.land.z - plan.start.z);
        caster.setYRot(yaw);
        caster.setYBodyRot(yaw);
        caster.setYHeadRot(yaw);
        caster.fallDistance = 0.0F;
        LindverRageSystem.onSkillCast(caster);

        level.sendParticles(ParticleTypes.CLOUD, caster.getX(), caster.getY() + 0.15D,
                caster.getZ(), 27, 0.65D, 0.16D, 0.65D, 0.06D);
        level.sendParticles(VIOLET, caster.getX(), caster.getY() + 1.0D,
                caster.getZ(), 26, 0.7D, 1.05D, 0.7D, 0.05D);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 1.25F, 0.78F);
        return true;
    }

    /** Used by the existing HP-accelerated single attack clock. */
    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        if (!LindverMidSkillSupport.validCaster(level, caster, target)) { finish(caster); return; }
        CompoundTag data = caster.getPersistentData();
        if (data.getBoolean(IMPACTED)) return;
        Vec3 start = readPoint(data, START_X, START_Y, START_Z);
        Vec3 landing = readPoint(data, LAND_X, LAND_Y, LAND_Z);
        double height = data.getDouble(HEIGHT);
        if (!valid(start) || !valid(landing) || height < 2.0D || height > 7.0D) {
            finish(caster);
            return;
        }

        // A series of short collision-tested moves prevents crossing walls or
        // tunneling through an edge when low HP accelerates the action clock.
        double fromT = Mth.clamp(previous / LAND_TICK, 0.0D, 1.0D);
        double toT = Mth.clamp(elapsed / LAND_TICK, 0.0D, 1.0D);
        int substeps = Math.max(1, (int) Math.ceil((toT - fromT) / 0.035D));
        for (int i = 1; i <= substeps && toT > fromT; i++) {
            double t = fromT + (toT - fromT) * i / substeps;
            Vec3 next = arc(start, landing, height, t);
            if (!LindverMidSkillSupport.move(level, caster, next)) {
                finish(caster);
                return;
            }
        }

        caster.setNoGravity(true);
        caster.setDeltaMovement(Vec3.ZERO);
        if (elapsed < LAND_TICK) caster.setOnGround(false);

        if (previous < SPEAR_TICK && elapsed >= SPEAR_TICK) {
            caster.setCombatAnimationActive(true);
            caster.setMidSkillPose(LindverMidSkillRules.DIVE_STRIKE);
            level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.5F, 0.65F);
        }
        if (caster.tickCount % 3 == 0 && elapsed < LAND_TICK) {
            Vec3 aura = caster.position().add(0.0D, 1.1D, 0.0D);
            level.sendParticles(VIOLET, aura.x, aura.y, aura.z,
                    8, 0.5D, 0.65D, 0.5D, 0.025D);
            level.sendParticles(ParticleTypes.END_ROD, aura.x, aura.y, aura.z,
                    3, 0.34D, 0.35D, 0.34D, 0.02D);
        }
        // A stationary warning ring makes the locked impact location readable
        // to players. Its center never follows the moving target.
        if (caster.tickCount % 4 == 0 && elapsed >= 6.0D && elapsed < LAND_TICK) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI * 2.0D / 16.0D;
                double radius = ATTACK_RADIUS - 0.18D;
                level.sendParticles(i % 2 == 0 ? VIOLET : SILVER,
                        landing.x + Math.cos(angle) * radius,
                        landing.y + 0.15D,
                        landing.z + Math.sin(angle) * radius,
                        1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
        if (previous < LAND_TICK && elapsed >= LAND_TICK) {
            LindverCombatController.recordNativeRelease(caster,7);
            data.putBoolean(IMPACTED, true); // Exactly one hit, even across save/reload.
            caster.setNoGravity(false);
            caster.fallDistance = 0.0F;
            caster.setMidSkillPose(LindverMidSkillRules.DIVE_LAND);
            impact(level, caster, target, landing);
        }
    }

    private static void impact(ServerLevel level, LindverEntity caster,
                               LivingEntity target, Vec3 landing) {
        ArenaResonance.impact(caster, ArenaResonanceProfile.LINDVER_DIVE_SLAM, landing);
        // This burst is purely cosmetic for bystanders: the selected victim
        // must still be inside the LOCKED area at the instant Lindver lands.
        level.sendParticles(ParticleTypes.EXPLOSION, landing.x, landing.y + 0.2D,
                landing.z, 7, 0.75D, 0.18D, 0.75D, 0.03D);
        level.sendParticles(ParticleTypes.CLOUD, landing.x, landing.y + 0.3D,
                landing.z, 62, 1.65D, 0.28D, 1.65D, 0.13D);
        level.sendParticles(SILVER, landing.x, landing.y + 0.35D,
                landing.z, 44, 2.0D, 0.35D, 2.0D, 0.095D);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, landing.x, landing.y + 0.65D,
                landing.z, 12, 1.15D, 0.25D, 1.15D, 0.03D);
        level.playSound(null, landing.x, landing.y, landing.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.55F, 0.72F);

        if (!LindverTacticalAI.isEnemy(level, caster, target)) return;
        double dx = target.getX() - landing.x;
        double dz = target.getZ() - landing.z;
        if (dx * dx + dz * dz > ATTACK_RADIUS * ATTACK_RADIUS
                || target.getBoundingBox().maxY < landing.y - 0.4D
                || target.getBoundingBox().minY > landing.y + 3.0D) return;
        Vec3 origin = landing.add(0.0D, 1.0D, 0.0D);
        if (level.clip(new ClipContext(origin, target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getType() != HitResult.Type.MISS) return;

        float damage = (float) Math.min(Float.MAX_VALUE,
                90.0D + 0.08D * Math.max(0.0D, target.getHealth()));
        int previousIFrames = target.invulnerableTime;
        boolean hit;
        try {
            target.invulnerableTime = 0;
            hit = LindverCombatController.dealAttributedPhysicalDamage(
                    caster, target, damage);
        } finally {
            target.invulnerableTime = Math.max(previousIFrames, target.invulnerableTime);
        }
        if (hit) {
            LindverRageSystem.onSkillHit(caster);
            Vec3 at = target.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z,
                    34, 0.6D, 0.8D, 0.6D, 0.12D);
        }
    }

    private static JumpPlan prepare(ServerLevel level, LindverEntity caster, LivingEntity target) {
        Prepared saved = PLANS.get(caster);
        if (saved != null && saved.tick == com.bich.shenron.temporal.TemporalEntityTime.time(caster) && saved.target.equals(target.getUUID())
                && saved.start.equals(caster.position()) && saved.targetAt.equals(target.position())) return saved.plan;
        JumpPlan plan = calculateJump(level, caster, target);
        PLANS.put(caster, new Prepared(com.bich.shenron.temporal.TemporalEntityTime.time(caster), target.getUUID(), caster.position(), target.position(), plan));
        return plan;
    }

    /** The launch and landing points are computed exactly once, at cast time. */
    private static JumpPlan calculateJump(ServerLevel level, LindverEntity caster,
                                          LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster))
            return new JumpPlan(caster.position(), target.position(), 5.3D);
        if (!LindverTacticalAI.isEnemy(level, caster, target)
                || isActive(caster) || !caster.onGround()
                || caster.distanceToSqr(target) > MAX_CAST_RANGE * MAX_CAST_RANGE
                || caster.distanceToSqr(target) < 3.0D * 3.0D
                || !caster.hasLineOfSight(target)) return null;
        Vec3 start = caster.position();
        Vec3 delta = target.position().subtract(start);
        Vec3 flat = new Vec3(delta.x, 0.0D, delta.z);
        if (flat.lengthSqr() < 1.0E-4D) return null;
        Vec3 planned = target.position().subtract(flat.normalize().scale(1.75D));
        Vec3 from = planned.add(0.0D, 0.25D, 0.0D);
        Vec3 to = planned.add(0.0D, -10.0D, 0.0D);
        if (!level.hasChunkAt(BlockPos.containing(from))
                || !level.hasChunkAt(BlockPos.containing(to))) return null;
        HitResult floor = level.clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (floor.getType() == HitResult.Type.MISS) return null;
        Vec3 landing = new Vec3(planned.x, floor.getLocation().y + 0.03D, planned.z);
        if (!valid(landing) || Math.abs(landing.y - start.y) > 4.0D
                || !LindverMidSkillSupport.safeFloor(level, caster, landing)) return null;
        for (double height : new double[] {5.3D, 4.1D, 3.0D}) {
            if (arcIsClear(level, caster, start, landing, height))
                return new JumpPlan(start, landing, height);
        }
        return null;
    }

    private static boolean arcIsClear(ServerLevel level, LindverEntity caster,
                                      Vec3 start, Vec3 landing, double height) {
        AABB volume = caster.getBoundingBox().expandTowards(landing.subtract(start)).expandTowards(0, height, 0);
        if (!LindverMidSkillSupport.loaded(level, volume)) return false;
        int samples = LindverMidSkillRules.arcSamples(start.distanceTo(landing), height);
        for (int i = 1; i <= samples; i++) {
            Vec3 at = arc(start, landing, height, i / (double) samples);
            AABB atBox = caster.getBoundingBox().move(at.subtract(start));
            if (!level.noCollision(caster, atBox)) return false;
        }
        return true;
    }

    private static Vec3 arc(Vec3 start, Vec3 landing, double height, double t) {
        double eased = LindverMidSkillRules.smooth(t);
        // Rising and landing smoothly, with the peak close to the midpoint.
        return start.lerp(landing, eased).add(0.0D,
                LindverMidSkillRules.arcHeight(height, t), 0.0D);
    }

    private static Vec3 readPoint(CompoundTag data, String x, String y, String z) {
        return new Vec3(data.getDouble(x), data.getDouble(y), data.getDouble(z));
    }

    private static boolean valid(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y)
                && Double.isFinite(point.z);
    }

    /** Called on completion, interruption, loss of target and death. */
    public static void finish(LindverEntity caster) {
        PLANS.remove(caster);
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        caster.setNoGravity(false);
        caster.fallDistance = 0.0F;
        caster.setMidSkillPose(LindverMidSkillRules.NONE);
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(false);
        data.remove(ACTIVE);
        data.remove(IMPACTED);
        data.remove(OLD_GRAVITY);
        data.remove(START_X);
        data.remove(START_Y);
        data.remove(START_Z);
        data.remove(LAND_X);
        data.remove(LAND_Y);
        data.remove(LAND_Z);
        data.remove(HEIGHT);
    }

}
