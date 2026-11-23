package com.bich.shenron.entity;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.LindverShadowChainSystem;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverShadowTrapSystem;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * A no-save, no-collision Lindver mesh for the shadow chain and Skill 9 trap.
 * Damage, stun and Death Mark are always attributed to the caster.
 */
public final class LindverShadeEntity extends Entity implements GeoEntity, com.bich.shenron.temporal.TemporalClockOwner {
    private static final EntityDataAccessor<Long> DATA_TEMPORAL_OFFSET=SynchedEntityData.defineId(
            LindverShadeEntity.class,EntityDataSerializers.LONG);
    @Override public long temporalOffset() { return entityData.get(DATA_TEMPORAL_OFFSET); }
    @Override public void temporalOffset(long value) { entityData.set(DATA_TEMPORAL_OFFSET,value); }

    private static final EntityDataAccessor<Boolean> SHADOW =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> PLAYBACK_SPEED =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> TRAP_END =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> TRAP =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> CHAIN_STAGE =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> CHAIN_SCALE =
            SynchedEntityData.defineId(LindverShadeEntity.class, EntityDataSerializers.FLOAT);
    private static final RawAnimation CHAIN_LONG = RawAnimation.begin().thenPlayAndHold("animation.lindver.chain_dash_long");
    private static final RawAnimation CHAIN_CROSS = RawAnimation.begin().thenPlayAndHold("animation.lindver.chain_dash_cross");
    private static final RawAnimation CHAIN_DIVE = RawAnimation.begin().thenPlayAndHold("animation.lindver.chain_dive");
    private static final RawAnimation TRAP_IDLE =
            RawAnimation.begin().thenLoop("animation.lindver.trap_decoy");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private LindverEntity caster;
    private Vec3 start = Vec3.ZERO;
    private Vec3 finish = Vec3.ZERO;
    private Vec3 impact = Vec3.ZERO;
    private int lifetime = 1;
    private int elapsed;
    private int trapCast;


    public LindverShadeEntity(EntityType<? extends LindverShadeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static LindverShadeEntity chainDash(ServerLevel level, LindverEntity owner,
                                               Vec3 from, Vec3 impact, Vec3 to,
                                               int stage, boolean shadow) {
        if (!owner.isAlive() || !finite(from) || !finite(impact) || !finite(to)
                || stage < 1 || stage > 5) return null;
        LindverShadeEntity visual = ModEntities.LINDVER_SHADE.get().create(level);
        if (visual == null) return null;
        visual.caster = owner;
        visual.start = from;
        visual.impact = impact;
        visual.finish = to;
        visual.entityData.set(CHAIN_STAGE, stage);
        visual.entityData.set(CHAIN_SCALE, owner.getScale());
        visual.entityData.set(SHADOW, shadow);
        visual.entityData.set(PLAYBACK_SPEED, (float) owner.getAccelerationMultiplier());
        visual.setPos(from.x, from.y, from.z);
        Vec3 direction = impact.subtract(from);
        float yaw = direction.horizontalDistanceSqr() > 0.001D
                ? (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)) : owner.getYRot();
        visual.setYRot(yaw);
        visual.yRotO = yaw;
        return level.addFreshEntity(AltarEncounter.inherit(owner, visual)) ? visual : null;
    }

    /** Stationary six-second decoy, managed independently of Skill 4. */
    public static LindverShadeEntity trap(ServerLevel level, LindverEntity owner,
                                         Vec3 at, int cast) {
        if (!owner.isAlive() || !finite(at)) return null;
        LindverShadeEntity visual = ModEntities.LINDVER_SHADE.get().create(level);
        if (visual == null) return null;
        visual.caster = owner;
        visual.start = at;
        visual.finish = at;
        visual.lifetime = LindverShadowTrapSystem.TRAP_DURATION_TICKS;
        visual.trapCast = cast;
        visual.entityData.set(TRAP_END, com.bich.shenron.temporal.TemporalEntityTime.time(visual) + LindverShadowTrapSystem.TRAP_DURATION_TICKS);
        visual.entityData.set(CHAIN_SCALE, owner.getScale());
        visual.entityData.set(SHADOW, true);
        visual.entityData.set(TRAP, true);
        visual.entityData.set(PLAYBACK_SPEED, 1.0F);
        visual.setPos(at.x, at.y, at.z);
        visual.setYRot(owner.getYRot());
        return level.addFreshEntity(AltarEncounter.inherit(owner, visual)) ? visual : null;
    }

    private static boolean finite(Vec3 pos) {
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z);
    }

    public boolean isChainOwnedBy(LindverEntity owner) { return !isTrap() && caster == owner; }
    public float getChainScale() { return this.entityData.get(CHAIN_SCALE); }

    public boolean isShadow() { return this.entityData.get(SHADOW); }
    public boolean isTrap() { return this.entityData.get(TRAP); }
    public long getTrapBornTick() { return this.entityData.get(TRAP_END) - LindverShadowTrapSystem.TRAP_DURATION_TICKS; }
    public int getTrapRemainingTicks() { return (int)Math.max(0, this.entityData.get(TRAP_END) - com.bich.shenron.temporal.TemporalEntityTime.time(this)); }
    public int getTrapCast() { return trapCast; }
    public boolean isTrapOwnedBy(LindverEntity owner) {
        return isTrap() && caster == owner;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TEMPORAL_OFFSET,0L);
        builder.define(SHADOW, true);
        builder.define(PLAYBACK_SPEED, 1.0F);
        builder.define(TRAP, false);
        builder.define(TRAP_END, 0L);
        builder.define(CHAIN_STAGE, 0);
        builder.define(CHAIN_SCALE, 1.0F);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (caster == null || !caster.isAlive() || caster.isRemoved()) {
            discard();
            return;
        }
        if (isTrap()) {
            if (caster.level() != level()) { discard(); return; }
            if (level() instanceof ServerLevel server)
                LindverShadowTrapSystem.tickTrap(server, this, caster);
            else discard();
            return;
        }
        if (!LindverShadowChainSystem.isActive(caster)) {
            discard();
            return;
        }
        int stage = this.entityData.get(CHAIN_STAGE);
        double clock = LindverCombatController.shadowChainElapsed(caster);
        double spawn = LindverEarlySkillRules.stageSpawn(stage);
        double end = spawn + LindverEarlySkillRules.stageDuration(stage);
        if (!Double.isFinite(clock) || clock < 0.0D || stage < 1 || stage > 5) {
            discard();
            return;
        }
        this.entityData.set(PLAYBACK_SPEED, (float) caster.getAccelerationMultiplier());
        elapsed++;
        double t = LindverEarlySkillRules.dashProgress(clock, spawn,
                LindverEarlySkillRules.stageHit(stage), end);
        Vec3 point = t <= 0.5D ? start.lerp(impact, t * 2.0D)
                : impact.lerp(finish, (t - 0.5D) * 2.0D);
        setPos(point.x, point.y, point.z);
        if (isShadow() && elapsed % 2 == 0 && level() instanceof ServerLevel server)
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL,
                    point.x, point.y + 1.1D, point.z,
                    7, 0.35D, 0.65D, 0.35D, 0.03D);
        if (clock >= end) {
            if (level() instanceof ServerLevel server)
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL,
                        point.x, point.y + 1.0D, point.z,
                        isShadow() ? 14 : 20, 0.35D, 0.7D, 0.35D, 0.05D);
            discard();
        }
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0D * 128.0D;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) { }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) { }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "lindver_shadow_dash", 0,
                state -> state.setAndContinue(isTrap() ? TRAP_IDLE
                        : switch (this.entityData.get(CHAIN_STAGE)) {
                            case 1 -> CHAIN_LONG;
                            case 5 -> CHAIN_DIVE;
                            default -> CHAIN_CROSS;
                        }))
                .setAnimationSpeedHandler(state -> this.entityData.get(PLAYBACK_SPEED).doubleValue()));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
