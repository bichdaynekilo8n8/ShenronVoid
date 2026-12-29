package com.bich.shenron.entity;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverSwordStormSystem;
import com.bich.shenron.combat.LindverMidSkillSupport;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.combat.LindverTacticalAI;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A visible, authoritative Skill 5 sword. Before release it orbits Lindver;
 * afterward it travels in one locked line, piercing multiple distinct enemies.
 * It never breaks blocks and can never deal damage on the client.
 */
public final class LindverMagicSwordEntity extends Entity implements GeoEntity {
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(
            LindverMagicSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(
            LindverMagicSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> YAW = SynchedEntityData.defineId(
            LindverMagicSwordEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(
            LindverMagicSwordEntity.class, EntityDataSerializers.FLOAT);
    private static final double PROJECTILE_SPEED = 2.45D;
    private static final double MAX_TRAVEL = 48.0D;
    private static final int MAX_FLIGHT_TICKS = 32;
    private static final double HIT_RADIUS = 0.48D;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Set<UUID> pierced = new HashSet<>();
    private static final EntityDataAccessor<Boolean> SHENRON_VISUALS = SynchedEntityData.defineId(
            LindverMagicSwordEntity.class, EntityDataSerializers.BOOLEAN);

    public boolean usesShenronCombatVisuals() { return entityData.get(SHENRON_VISUALS); }

    private LindverEntity caster;
    private int castNumber;
    private Vec3 flightDirection = Vec3.ZERO;
    private int flightTicks;
    private double traveled;

    public LindverMagicSwordEntity(EntityType<? extends LindverMagicSwordEntity> type,
                                   Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static LindverMagicSwordEntity summon(ServerLevel level, LindverEntity owner,
                                                  int slot, int cast) {
        LindverMagicSwordEntity sword = ModEntities.LINDVER_MAGIC_SWORD.get().create(level);
        if (sword == null) return null;
        sword.caster = owner;
        sword.entityData.set(SHENRON_VISUALS, owner.usesShenronCombatVisuals());
        sword.castNumber = cast;
        sword.entityData.set(SLOT, slot);
        sword.setPos(owner.getX(), owner.getY() + 1.7D, owner.getZ());
        return level.addFreshEntity(AltarEncounter.inherit(owner, sword)) ? sword : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(MODE, 0);
        builder.define(SLOT, 0);
        builder.define(YAW, 0.0F);
        builder.define(PITCH, 0.0F);
        builder.define(SHENRON_VISUALS, false);
    }

    public boolean isLaunched() { return entityData.get(MODE) == 1; }
    public int getSlot() { return entityData.get(SLOT); }
    public float getFacingYaw() { return entityData.get(YAW); }
    public float getFacingPitch() { return entityData.get(PITCH); }
    public boolean isOwnedBy(LindverEntity owner) { return caster == owner; }
    public boolean isOwnedBy(LindverEntity owner, int cast) {
        return caster == owner && castNumber == cast;
    }

    /** Update only while the weapon is still circulating around Lindver. */
    public void orbitAt(Vec3 position, Vec3 tangentialDirection) {
        if (level().isClientSide || isRemoved() || isLaunched()
                || !LindverMidSkillRules.finite(position.x, position.y, position.z)) return;
        setPos(position.x, position.y, position.z);
        setFacing(tangentialDirection);
    }

    /** One-time direction lock: there is no continuous tracking or retargeting. */
    public boolean launch(Vec3 direction) {
        if (level().isClientSide || isRemoved() || isLaunched()
                || !Double.isFinite(direction.x) || !Double.isFinite(direction.y)
                || !Double.isFinite(direction.z) || direction.lengthSqr() < 1.0E-6D)
            return false;
        flightDirection = direction.normalize();
        entityData.set(MODE, 1);
        setFacing(flightDirection);
        flightTicks = 0;
        traveled = 0.0D;
        return true;
    }

    private void setFacing(Vec3 direction) {
        Vec3 normal = direction.normalize();
        if (normal.lengthSqr() < 0.001D) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-normal.x, normal.z));
        float pitch = (float) Math.toDegrees(-Math.asin(
                Math.max(-1.0D, Math.min(1.0D, normal.y))));
        entityData.set(YAW, yaw);
        entityData.set(PITCH, pitch);
        setYRot(yaw);
        setXRot(pitch);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) return;
        if (!(level() instanceof ServerLevel level) || caster == null
                || !caster.isAlive() || caster.isRemoved() || caster.level() != level || tickCount > 150) {
            discard();
            return;
        }
        if (!isLaunched()) {
            if (!LindverSwordStormSystem.isActive(caster)) discard();
            return;
        }
        if (++flightTicks > MAX_FLIGHT_TICKS || traveled >= MAX_TRAVEL
                || flightDirection.lengthSqr() < 0.99D) {
            discard();
            return;
        }
        double step = Math.min(MAX_TRAVEL - traveled,
                PROJECTILE_SPEED * caster.getAccelerationMultiplier());
        Vec3 from = position();
        Vec3 desired = from.add(flightDirection.scale(step));
        if (!LindverMidSkillSupport.loaded(level, new AABB(from, desired).inflate(HIT_RADIUS + 0.6D))) {
            discard();
            return;
        }
        HitResult wall = level.clip(new ClipContext(from, desired,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 to = wall.getType() == HitResult.Type.MISS ? desired : wall.getLocation();
        AABB swept = new AABB(from, to).inflate(HIT_RADIUS + 0.6D);
        List<LivingEntity> potential = level.getEntitiesOfClass(LivingEntity.class,
                swept, entity -> LindverTacticalAI.isEnemy(level, caster, entity));
        potential.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(from)));
        for (LivingEntity target : potential) {
            AABB collider = target.getBoundingBox().inflate(HIT_RADIUS);
            if (pierced.contains(target.getUUID())
                    || (!collider.contains(from) && collider.clip(from, to).isEmpty())) continue;
            // The widened blade collider must not leak through an adjacent wall.
            if (level.clip(new ClipContext(from, target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType()
                    != HitResult.Type.MISS) continue;
            pierced.add(target.getUUID());
            double currentHealth = Math.max(0.0D, target.getHealth());
            float amount = (float) Math.min(Float.MAX_VALUE,
                    12.0D + currentHealth * 0.08D);
            int previousIFrames = target.invulnerableTime;
            boolean hit;
            try {
                // Multiple swords are separate hits, even inside vanilla i-frames.
                target.invulnerableTime = 0;
                hit = LindverCombatController.dealAttributedDamage(caster, target,
                        caster.damageSources().source(DamageTypes.MAGIC, caster), amount);
            } finally {
                target.invulnerableTime = Math.max(previousIFrames, target.invulnerableTime);
            }
            if (hit) {
                LindverSwordStormSystem.onSwordHit(caster, castNumber);
                Vec3 impact = target.getBoundingBox().getCenter();
                level.sendParticles(ParticleTypes.ENCHANTED_HIT, impact.x, impact.y, impact.z,
                        20, 0.35D, 0.45D, 0.35D, 0.12D);
                level.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z,
                        7, 0.28D, 0.35D, 0.28D, 0.04D);
            }
        }
        if (flightTicks % 2 == 0) {
        Vec3 trail = from.lerp(to, 0.5D);
        level.sendParticles(ParticleTypes.END_ROD, trail.x, trail.y, trail.z,
                5, 0.12D, 0.12D, 0.12D, 0.015D);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, trail.x, trail.y, trail.z,
                3, 0.16D, 0.16D, 0.16D, 0.01D);
        }
        if (wall.getType() != HitResult.Type.MISS) {
            level.sendParticles(ParticleTypes.ENCHANTED_HIT, to.x, to.y, to.z,
                    11, 0.22D, 0.22D, 0.22D, 0.06D);
            level.playSound(null, to.x, to.y, to.z, SoundEvents.AMETHYST_BLOCK_HIT,
                    SoundSource.HOSTILE, 0.7F, 1.12F);
            discard();
        } else {
            setPos(desired.x, desired.y, desired.z);
            traveled += step;
        }
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 120.0D * 120.0D;
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
        registrar.add(new AnimationController<>(this, "magic_sword", 0,
                state -> PlayState.STOP));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
