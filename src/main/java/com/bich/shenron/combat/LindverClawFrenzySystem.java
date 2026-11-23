package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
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
 * Skill 8 (AI weight 300), exclusively available below 30% effective HP:
 * one straight lunge, two rooted claw hits and a vertical pounce. A single
 * victim is locked on cast; none of the four hits retargets or homes.
 * Damage is attributed to Lindver's Void type and may stack Death Mark.
 */
public final class LindverClawFrenzySystem {
    public static final int SELECTION_WEIGHT = 300;
    public static final double FINISH_TICK = 65.0D;

    private static final double LUNGE_END = 9.0D;
    private static final double SECOND_START = 12.0D;
    private static final double SECOND_HIT = 21.0D;
    private static final double THIRD_START = 24.0D;
    private static final double THIRD_HIT = 33.0D;
    private static final double POUNCE_START = 35.0D;
    private static final double POUNCE_IMPACT = 58.0D;
    private static final double MAX_START_DISTANCE = 15.0D;
    private static final double CLAW_REACH = 4.9D;
    private static final double POUNCE_REACH = 3.4D;

    private static final String ACTIVE = "ShenronVoidLindverClawActive";
    private static final String REWARDED = "ShenronVoidLindverClawRewarded";
    private static final String IMPACTED = "ShenronVoidLindverClawImpacted";
    private static final String OLD_NO_GRAVITY = "ShenronVoidLindverClawOldNoGravity";
    private static final String START_X = "ShenronVoidLindverClawStartX";
    private static final String START_Y = "ShenronVoidLindverClawStartY";
    private static final String START_Z = "ShenronVoidLindverClawStartZ";
    private static final String LAND_X = "ShenronVoidLindverClawLandX";
    private static final String LAND_Y = "ShenronVoidLindverClawLandY";
    private static final String LAND_Z = "ShenronVoidLindverClawLandZ";
    private static final String POUNCE_HEIGHT = "ShenronVoidLindverClawPounceHeight";

    private static final DustParticleOptions VOID_CLAW = new DustParticleOptions(
            new Vector3f(0.70F, 0.09F, 0.85F), 1.45F);
    private static final DustParticleOptions CLAW_EDGE = new DustParticleOptions(
            new Vector3f(0.95F, 0.70F, 1.0F), 1.05F);

    private LindverClawFrenzySystem() { }

    private record Prepared(long tick, java.util.UUID target, Vec3 start, Vec3 targetAt, AttackPlan plan) { }
    private static final java.util.Map<LindverEntity, Prepared> PLANS = new java.util.WeakHashMap<>();
    private record AttackPlan(Vec3 from, Vec3 land, double leapHeight) { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    /** Threshold always reads the attacking Lindver's own HP. */
    public static boolean isBelowThirtyPercent(LindverEntity caster) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster)) return true;
        if (caster == null || !caster.isAlive()) return false;
        float maxHealth = caster.getMaxHealth();
        float health = caster.getHealth();
        return Float.isFinite(maxHealth) && Float.isFinite(health)
                && maxHealth > 0.0F && health > 0.0F
                && (double) health < (double) maxHealth * 0.30D;
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 8)
                || !isBelowThirtyPercent(caster) || isActive(caster)
                || !LindverTacticalAI.isEnemy(level, caster, target)) return 0;
        return prepare(level, caster, target) == null ? 0 : SELECTION_WEIGHT;
    }

    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!LindverCombatController.canBeginMidSkill(level, caster, 8)
                || !isBelowThirtyPercent(caster) || isActive(caster)
                || !LindverTacticalAI.isEnemy(level, caster, target)) return false;
        AttackPlan plan = prepare(level, caster, target);
        PLANS.remove(caster);
        if (plan == null) return false;
        CompoundTag data = caster.getPersistentData();
        putPosition(data, plan.from, START_X, START_Y, START_Z);
        putPosition(data, plan.land, LAND_X, LAND_Y, LAND_Z);
        data.putDouble(POUNCE_HEIGHT, plan.leapHeight);
        data.putBoolean(OLD_NO_GRAVITY, caster.isNoGravity());
        data.putBoolean(REWARDED, false);
        data.putBoolean(IMPACTED, false);
        data.putBoolean(ACTIVE, true);
        caster.getNavigation().stop();
        caster.setDeltaMovement(Vec3.ZERO);
        caster.setCombatAnimationActive(true);
        caster.setNoGravity(true);
        caster.setClawStage(1);
        caster.setMidSkillPose(LindverMidSkillRules.CLAW_ONE);
        Vec3 heading = target.position().subtract(plan.from);
        float yaw = (float) LindverMidSkillRules.yaw(heading.x, heading.z);
        caster.setYRot(yaw);
        caster.setYBodyRot(yaw);
        caster.setYHeadRot(yaw);
        caster.fallDistance = 0.0F;
        LindverRageSystem.onSkillCast(caster);
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.25F);
        return true;
    }

    /** Called by the one HP-accelerated Lindver attack clock each server tick. */
    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!isActive(caster)) return;
        if (!LindverMidSkillSupport.validCaster(level, caster, target)) { finish(caster); return; }
        CompoundTag data = caster.getPersistentData();
        Vec3 start = getPosition(data, START_X, START_Y, START_Z);
        Vec3 land = getPosition(data, LAND_X, LAND_Y, LAND_Z);
        double height = data.getDouble(POUNCE_HEIGHT);
        if (!finite(start) || !finite(land) || height < 2.0D || height > 5.0D) {
            finish(caster);
            return;
        }

        // Stage 1: a committed dash to the original victim's position.
        // The destination never updates with the victim's later movement.
        if (previous < LUNGE_END) {
            double t = Mth.clamp(elapsed / LUNGE_END, 0.0D, 1.0D);
            double eased = t * t * (3.0D - 2.0D * t);
            if (!moveSafely(level, caster, start.lerp(land, eased))) {
                finish(caster);
                return;
            }
        }
        if(crossed(previous,elapsed,LUNGE_END))LindverCombatController.recordNativeRelease(caster,8);
        if (crossed(previous, elapsed, LUNGE_END))
            clawHit(level, caster, target, 1, 10.0D, 0.0D);

        if (crossed(previous, elapsed, SECOND_START)) {
            caster.setClawStage(2);
            caster.setMidSkillPose(LindverMidSkillRules.CLAW_TWO);
        }
        if (crossed(previous, elapsed, SECOND_HIT))
            clawHit(level, caster, target, 2, 8.0D, 0.0D);

        if (crossed(previous, elapsed, THIRD_START)) {
            caster.setClawStage(3);
            caster.setMidSkillPose(LindverMidSkillRules.CLAW_THREE);
        }
        if (crossed(previous, elapsed, THIRD_HIT))
            clawHit(level, caster, target, 3, 12.0D, 0.0D);

        if (crossed(previous, elapsed, POUNCE_START)) {
            caster.setClawStage(4);
            caster.setMidSkillPose(LindverMidSkillRules.CLAW_POUNCE);
            caster.setNoGravity(true);
            caster.setOnGround(false);
            level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                    SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 1.25F, 0.95F);
        }
        if (elapsed >= POUNCE_START && !data.getBoolean(IMPACTED)) {
            double progress = Mth.clamp((elapsed - POUNCE_START)
                    / (POUNCE_IMPACT - POUNCE_START), 0.0D, 1.0D);
            Vec3 to = land.add(0.0D, height * Math.sin(progress * Math.PI), 0.0D);
            if (!moveSafely(level, caster, to)) {
                finish(caster);
                return;
            }
            caster.setNoGravity(true);
            caster.setDeltaMovement(Vec3.ZERO);
            if (elapsed < POUNCE_IMPACT) caster.setOnGround(false);
        }
        if (crossed(previous, elapsed, POUNCE_IMPACT) && !data.getBoolean(IMPACTED)) {
            data.putBoolean(IMPACTED, true);
            caster.setNoGravity(false);
            caster.fallDistance = 0.0F;
            caster.setMidSkillPose(LindverMidSkillRules.CLAW_LAND);
            clawHit(level, caster, target, 4, 24.0D, 0.05D);
            level.sendParticles(ParticleTypes.EXPLOSION, land.x, land.y + 0.15D,
                    land.z, 6, 0.7D, 0.18D, 0.7D, 0.01D);
            level.sendParticles(CLAW_EDGE, land.x, land.y + 0.28D,
                    land.z, 53, 1.9D, 0.25D, 1.9D, 0.07D);
            level.sendParticles(ParticleTypes.CLOUD, land.x, land.y + 0.25D,
                    land.z, 31, 1.8D, 0.22D, 1.8D, 0.1D);
            level.playSound(null, land.x, land.y, land.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.3F, 0.85F);
        }

        caster.setDeltaMovement(Vec3.ZERO);
        if (caster.tickCount % 3 == 0) emitClawAura(level, caster, elapsed);
    }

    private static boolean crossed(double previous, double elapsed, double threshold) {
        return LindverMidSkillRules.crossed(previous, elapsed, threshold);
    }

    /** Every strike has its own real hit test and separate Void damage event. */
    private static void clawHit(ServerLevel level, LindverEntity caster,
                                LivingEntity target, int stage, double base,
                                double missingHpRatio) {
        if (!LindverTacticalAI.isEnemy(level, caster, target)) return;
        double maxReach = stage == 4 ? POUNCE_REACH : CLAW_REACH;
        Vec3 from = caster.position();
        Vec3 offset = target.position().subtract(from);
        if (offset.horizontalDistanceSqr() > maxReach * maxReach
                || target.getBoundingBox().maxY < caster.getY() - 0.55D
                || target.getBoundingBox().minY > caster.getY() + 3.2D) return;

        if (stage < 4) {
            // Fixed facing from the initial cast. Swipe 1/2 and the thrust
            // can be side-stepped; no teleport or auto-aim between strikes.
            Vec3 flat = new Vec3(offset.x, 0.0D, offset.z);
            if (flat.lengthSqr() > 0.01D) {
                float yaw = caster.getYRot();
                double rad = Math.toRadians(yaw);
                Vec3 forward = new Vec3(-Math.sin(rad), 0.0D, Math.cos(rad));
                if (forward.dot(flat.normalize()) < 0.22D) return;
            }
        }
        Vec3 eye = caster.position().add(0.0D, caster.getEyeHeight() * 0.86D, 0.0D);
        if (level.clip(new ClipContext(eye, target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getType() != HitResult.Type.MISS) return;

        double missing = Math.max(0.0D, target.getMaxHealth() - target.getHealth());
        float damage = (float) Math.min(Float.MAX_VALUE, base + missingHpRatio * missing);
        int oldFrames = target.invulnerableTime;
        boolean landed;
        try {
            target.invulnerableTime = 0;
            landed = LindverCombatController.dealAttributedDamage(caster, target,
                    caster.damageSources().source(ModDamageTypes.SHENRON_VOID, caster), damage);
        } finally {
            target.invulnerableTime = Math.max(oldFrames, target.invulnerableTime);
        }
        if (!landed) return;
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(REWARDED)) {
            data.putBoolean(REWARDED, true);
            LindverRageSystem.onSkillHit(caster);
        }
        Vec3 at = target.getBoundingBox().getCenter();
        level.sendParticles(stage == 4 ? ParticleTypes.EXPLOSION : ParticleTypes.ENCHANTED_HIT,
                at.x, at.y, at.z, stage == 4 ? 5 : 20,
                0.4D, 0.45D, 0.4D, 0.07D);
        level.sendParticles(VOID_CLAW, at.x, at.y, at.z,
                22, 0.4D, 0.55D, 0.4D, 0.055D);
        level.playSound(null, at.x, at.y, at.z,
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE,
                1.1F, 1.12F - stage * 0.12F);
    }

    /** Visual wraps the LEFT wrist rather than hovering in front of the face. */
    private static void emitClawAura(ServerLevel level, LindverEntity caster,
                                     double elapsed) {
        double rad = Math.toRadians(caster.getYRot());
        Vec3 left = new Vec3(-Math.cos(rad), 0.0D, -Math.sin(rad));
        Vec3 forward = new Vec3(-Math.sin(rad), 0.0D, Math.cos(rad));
        Vec3 wrist = caster.position().add(left.scale(0.80D))
                .add(forward.scale(0.25D)).add(0.0D, 1.6D, 0.0D);
        double spread = elapsed >= POUNCE_START ? 0.65D : 0.44D;
        level.sendParticles(VOID_CLAW, wrist.x, wrist.y, wrist.z,
                8, spread, 0.40D, spread, 0.028D);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, wrist.x, wrist.y, wrist.z,
                3, spread, 0.34D, spread, 0.015D);
        level.sendParticles(CLAW_EDGE, wrist.x, wrist.y, wrist.z,
                3, spread * 0.65D, 0.30D, spread * 0.65D, 0.01D);
    }

    private static AttackPlan prepare(ServerLevel level, LindverEntity caster, LivingEntity target) {
        Prepared saved = PLANS.get(caster);
        if (saved != null && saved.tick == com.bich.shenron.temporal.TemporalEntityTime.time(caster) && saved.target.equals(target.getUUID())
                && saved.start.equals(caster.position()) && saved.targetAt.equals(target.position())) return saved.plan;
        AttackPlan plan = makePlan(level, caster, target);
        PLANS.put(caster, new Prepared(com.bich.shenron.temporal.TemporalEntityTime.time(caster), target.getUUID(), caster.position(), target.position(), plan));
        return plan;
    }

    /** Verify the entire straight dash and enough headroom for the last pounce. */
    private static AttackPlan makePlan(ServerLevel level, LindverEntity caster,
                                       LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(caster))
            return new AttackPlan(caster.position(), target.position(), 3.0D);
        if (!LindverTacticalAI.isEnemy(level, caster, target)
                || caster.distanceToSqr(target) > MAX_START_DISTANCE * MAX_START_DISTANCE
                || !caster.hasLineOfSight(target) || !caster.onGround()) return null;
        Vec3 from = caster.position();
        Vec3 difference = target.position().subtract(from);
        Vec3 horizontal = new Vec3(difference.x, 0.0D, difference.z);
        if (horizontal.lengthSqr() < 1.0E-4D) return null;
        // Do not reverse the lunge when an enemy is already inside the stand-off distance.
        Vec3 plan = LindverMidSkillRules.canLunge(horizontal.length())
                ? target.position().subtract(horizontal.normalize().scale(2.05D)) : from;
        Vec3 scanStart = plan.add(0.0D, 0.30D, 0.0D);
        Vec3 scanEnd = plan.add(0.0D, -7.0D, 0.0D);
        if (!level.hasChunkAt(BlockPos.containing(scanStart))
                || !level.hasChunkAt(BlockPos.containing(scanEnd))) return null;
        HitResult floor = level.clip(new ClipContext(scanStart, scanEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (floor.getType() == HitResult.Type.MISS) return null;
        Vec3 landing = new Vec3(plan.x, floor.getLocation().y + 0.035D, plan.z);
        if (!finite(landing) || Math.abs(landing.y - from.y) > 2.5D
                || !LindverMidSkillSupport.safeFloor(level, caster, landing)) return null;

        AABB dash = caster.getBoundingBox().expandTowards(landing.subtract(from));
        if (!LindverMidSkillSupport.loaded(level, dash)) return null;
        int segments = Math.max(1, (int) Math.ceil(from.distanceTo(landing) / 0.26D));
        if (!level.noCollision(caster, dash)) {
            for (int i = 1; i <= segments; i++) {
                Vec3 point = from.lerp(landing, i / (double) segments);
                if (!level.noCollision(caster, caster.getBoundingBox().move(point.subtract(from)))) return null;
            }
        }
        AABB landed = caster.getBoundingBox().move(landing.subtract(from));
        for (double height : new double[] {4.0D, 3.0D, 2.4D}) {
            AABB column = landed.expandTowards(0, height, 0);
            if (LindverMidSkillSupport.loaded(level, column) && level.noCollision(caster, column))
                return new AttackPlan(from, landing, height);
        }
        return null;
    }

    private static boolean moveSafely(ServerLevel level, LindverEntity caster, Vec3 to) {
        return LindverMidSkillSupport.move(level, caster, to);
    }

    private static void putPosition(CompoundTag tag, Vec3 pos,
                                    String x, String y, String z) {
        tag.putDouble(x, pos.x);
        tag.putDouble(y, pos.y);
        tag.putDouble(z, pos.z);
    }

    private static Vec3 getPosition(CompoundTag tag, String x, String y, String z) {
        return new Vec3(tag.getDouble(x), tag.getDouble(y), tag.getDouble(z));
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y)
                && Double.isFinite(point.z);
    }

    public static void finish(LindverEntity caster) {
        PLANS.remove(caster);
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        caster.setNoGravity(false);
        caster.fallDistance = 0.0F;
        caster.setCombatAnimationActive(false);
        caster.setMidSkillPose(LindverMidSkillRules.NONE);
        caster.setClawStage(0);
        caster.setDeltaMovement(Vec3.ZERO);
        data.remove(ACTIVE);
        data.remove(REWARDED);
        data.remove(IMPACTED);
        data.remove(OLD_NO_GRAVITY);
        data.remove(START_X);
        data.remove(START_Y);
        data.remove(START_Z);
        data.remove(LAND_X);
        data.remove(LAND_Y);
        data.remove(LAND_Z);
        data.remove(POUNCE_HEIGHT);
    }

}
