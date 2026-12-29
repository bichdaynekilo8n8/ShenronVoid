package com.bich.shenron.entity;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import com.bich.shenron.combat.LindverHomingBarragePacket;
import com.bich.shenron.combat.LindverHomingBarragePacket.Stage;
import com.bich.shenron.combat.LindverTacticalAI;
import com.bich.shenron.combat.LindverMidSkillSupport;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * A separate, no-save, server-authoritative homing orb. Every orb is a real
 * independently colliding projectile. Only tracked snapshots drive the client mesh and trail.
 */
public final class LindverHomingOrbEntity extends Entity {
    private static final double SPEED = 1.38D;
    private static final double HIT_RADIUS = 0.46D;
    private static final double MAX_DISTANCE = 65.0D;
    private static final int MAX_LIFETIME = 76;
    private static final int MAX_TRAIL_POINTS = 7;

    private static final EntityDataAccessor<Boolean> SHENRON_VISUALS = SynchedEntityData.defineId(
            LindverHomingOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private LindverEntity caster;

    public boolean usesShenronCombatVisuals() { return entityData.get(SHENRON_VISUALS); }
    private UUID targetId;
    private Vec3 direction = Vec3.ZERO;
    private int cast;
    private double traveled;
    private Vec3 pendingPosition;
    private float pendingYaw, pendingPitch;
    private Vec3[] trail;
    private int trailHead, trailSize;

    public LindverHomingOrbEntity(EntityType<? extends LindverHomingOrbEntity> type,
                                  Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static boolean launch(ServerLevel level, LindverEntity owner,
                                 LivingEntity target, Vec3 position,
                                 Vec3 initialDirection, int cast) {
        if (!owner.isAlive() || owner.level() != level || !LindverTacticalAI.isEnemy(level, owner, target)
                || !LindverLateSkillRules.finite(position.x, position.y, position.z)
                || !LindverLateSkillRules.finite(initialDirection.x, initialDirection.y, initialDirection.z)
                || initialDirection.lengthSqr() < 1.0E-6D) return false;
        Vec3 eye = owner.position().add(0, owner.getBbHeight() * 0.72D, 0);
        if (!LindverMidSkillSupport.loaded(level, new AABB(eye, position).inflate(HIT_RADIUS))) return false;
        HitResult wall = level.clip(new ClipContext(eye, position, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        if (wall.getType() != HitResult.Type.MISS) position = wall.getLocation().subtract(initialDirection.normalize().scale(.02D));
        LindverHomingOrbEntity orb = ModEntities.LINDVER_HOMING_ORB.get().create(level);
        if (orb == null) return false;
        orb.caster = owner;
        orb.entityData.set(SHENRON_VISUALS, owner.usesShenronCombatVisuals());
        orb.targetId = target.getUUID();
        orb.direction = initialDirection.normalize();
        orb.cast = cast;
        orb.updateFlightRotation();
        orb.setPos(position.x, position.y, position.z);
        if (!level.addFreshEntity(AltarEncounter.inherit(owner, orb))) return false;
        LindverHomingBarrageSystem.trackOrb(owner, orb);
        return true;
    }

    public boolean isOwnedBy(LindverEntity owner) { return caster == owner; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SHENRON_VISUALS, false);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (!level().isClientSide) {
            super.lerpTo(x, y, z, yaw, pitch, steps);
            return;
        }
        // The tracker sends one snapshot per tick. Let getPosition(partial) interpolate
        // from the previous tick rather than snapping as base Entity#lerpTo does.
        pendingPosition = new Vec3(x, y, z);
        pendingYaw = yaw;
        pendingPitch = pitch;
    }

    private void advanceClientSnapshot() {
        if (pendingPosition == null) return;
        Vec3 previous = position();
        double jump = previous.distanceToSqr(pendingPosition);
        if (jump > 64) {
            trailSize = 0;
            setPos(pendingPosition);
            setOldPosAndRot();
        } else if (jump > 1e-6) {
            if (trail == null) trail = new Vec3[MAX_TRAIL_POINTS];
            trailHead = (trailHead + MAX_TRAIL_POINTS - 1) % MAX_TRAIL_POINTS;
            trail[trailHead] = previous;
            trailSize = Math.min(trailSize + 1, MAX_TRAIL_POINTS);
            setPos(pendingPosition);
        }
        setYRot(pendingYaw);
        setXRot(pendingPitch);
        pendingPosition = null;
    }

    public Vec3 visualDirection(float partial) {
        return Vec3.directionFromRotation(Mth.lerp(partial, xRotO, getXRot()), Mth.rotLerp(partial, yRotO, getYRot()));
    }

    public int trailSize() { return trailSize; }

    public Vec3 trailPoint(int index) { return trail[(trailHead + index) % MAX_TRAIL_POINTS]; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            advanceClientSnapshot();
            return;
        }
        if (!(level() instanceof ServerLevel server) || caster == null
                || !caster.isAlive() || caster.isRemoved() || caster.level() != server
                || tickCount > MAX_LIFETIME || traveled >= MAX_DISTANCE) {
            discard();
            return;
        }

        if (!(targetId != null && server.getEntity(targetId) instanceof LivingEntity trackedTarget
                && LindverTacticalAI.isEnemy(server, caster, trackedTarget))) { discard(); return; }
        {
            LivingEntity target = trackedTarget;
            Vec3 desired = target.getBoundingBox().getCenter().subtract(position());
            if (desired.lengthSqr() > 1.0E-6D) {
                // Smooth steering each server tick. This is intentionally the
                // ONLY homing mechanic in Skill 10; the final slam locks aim.
                double turn = Math.min(0.56D, 0.32D * caster.getAccelerationMultiplier());
                if(com.bich.shenron.combat.LindverTacticalAI.adaptive(caster)){
                    double angle=Math.acos(net.minecraft.util.Mth.clamp(direction.dot(desired.normalize()),-1,1));
                    turn=angle<1e-6?1:Math.min(1,Math.toRadians(com.bich.shenron.combat.LindverSkillSelectionRules.ORB_TURN_DEGREES)/angle);
                }
                Vec3 steered = direction.scale(1.0D - turn)
                        .add(desired.normalize().scale(turn));
                if (steered.lengthSqr() > 1.0E-6D)
                    direction = steered.normalize();
            }
        }
        double speed = SPEED * caster.getAccelerationMultiplier();
        Vec3 from = position();
        Vec3 desiredEnd = from.add(direction.scale(Math.min(speed,
                MAX_DISTANCE - traveled)));
        if (!LindverMidSkillSupport.loaded(server, new AABB(from, desiredEnd).inflate(HIT_RADIUS + 0.6D))) {
            discard();
            return;
        }
        BlockHitResult wall = server.clip(new ClipContext(from, desiredEnd,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? desiredEnd : wall.getLocation();
        AABB sweep = new AABB(from, end).inflate(HIT_RADIUS + 0.6D);
        List<LivingEntity> targets = server.getEntitiesOfClass(LivingEntity.class, sweep,
                entity -> LindverTacticalAI.isEnemy(server, caster, entity));
        LivingEntity nearestVictim = null;
        Vec3 contact = null;
        double nearest = from.distanceToSqr(end) + 1e-6D;
        for (LivingEntity victim : targets) {
            AABB collider = victim.getBoundingBox().inflate(HIT_RADIUS);
            Vec3 point = collider.contains(from) ? from : collider.clip(from, end).orElse(null);
            if (point == null || from.distanceToSqr(point) >= nearest) continue;
            if (server.clip(new ClipContext(from, victim.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            nearest = from.distanceToSqr(point); nearestVictim = victim; contact = point;
        }
        if (nearestVictim != null) {
            discard(); // Retire before damage callbacks can reenter this projectile.
            impact(server, nearestVictim, contact);
            return;
        }
        if (wall.getType() != HitResult.Type.MISS) {
            discard();
            LindverHomingBarragePacket.emit(server, this, Stage.BLOCK, end, Vec3.atLowerCornerOf(wall.getDirection().getNormal()), 0);
            impactSound(server, end);
            return;
        }
        traveled += from.distanceTo(desiredEnd);
        updateFlightRotation();
        setPos(desiredEnd.x, desiredEnd.y, desiredEnd.z);
    }

    private void updateFlightRotation() {
        setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        setXRot((float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
    }

    private void impact(ServerLevel server, LivingEntity victim, Vec3 point) {
        // Target maximum HP is the missing base in the user's '12 + 4%' rule.
        float amount = (float) Math.min(Float.MAX_VALUE,
                12.0D + 0.04D * Math.max(0.0D, victim.getMaxHealth()));
        int oldIFrames = victim.invulnerableTime;
        boolean hit;
        try {
            // Twenty-five individual orbs must not be suppressed by vanilla
            // hurt-resistance frames between different projectile contacts.
            victim.invulnerableTime = 0;
            hit = LindverCombatController.dealAttributedDamage(caster, victim,
                    caster.damageSources().source(DamageTypes.MAGIC, caster), amount);
        } finally {
            victim.invulnerableTime = Math.max(oldIFrames, victim.invulnerableTime);
        }
        if (hit) LindverHomingBarrageSystem.onOrbHit(caster, cast);
        LindverHomingBarragePacket.emit(server, this, Stage.TARGET, point, direction, hit ? 1 : 0);
        impactSound(server, victim.getBoundingBox().getCenter());
    }

    private static void impactSound(ServerLevel server, Vec3 where) {
        server.playSound(null, where.x, where.y, where.z,
                SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 0.6F, 1.3F);
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0D * 128.0D;
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
}
