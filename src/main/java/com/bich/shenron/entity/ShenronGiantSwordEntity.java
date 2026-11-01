package com.bich.shenron.entity;

import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.entity.ai.ShenronGiantSwordEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Only the visible GIANT_SWORD, never a second damage source or hitbox.
 * Its cast progress and frozen direction come from ShenronPhase2CombatGoal.
 * The visible mesh is attached to the right_item bone in Shenron's renderer,
 * so its hilt never leaves the animated hand during the vertical cleave.
 */
public final class ShenronGiantSwordEntity extends Entity implements GeoEntity {
    public static final int CAST_TICKS = 200;
    public static final int SWING_TICKS = 20;
    public static final double START_PIVOT_HEIGHT = 2.7D;
    public static final double IMPACT_PIVOT_HEIGHT = 6.8D; // fallback if no ground is loaded
    public static final double IMPACT_FORWARD_DISTANCE = 2.5D;
    // The tip is y=107.2 pixels=6.7 blocks above the root in the geo file.
    public static final double MODEL_BLADE_LENGTH = 6.7D;
    public static final int AFTERMATH_TICKS = 32;
    private static final EntityDataAccessor<Integer> ELAPSED_TICKS =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> FACING_YAW =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> LOCKED =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> IMPACTED =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> AFTERMATH_AGE =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CASTER_ID =
            SynchedEntityData.defineId(ShenronGiantSwordEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation SUMMON =
            RawAnimation.begin().thenPlay("animation.shenron.giant_sword.summon");
    private static final RawAnimation DISSOLVE =
            RawAnimation.begin().thenPlay("animation.shenron.giant_sword.dissolve");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private ShenronBossEntity caster;

    public ShenronGiantSwordEntity(EntityType<? extends ShenronGiantSwordEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** Instantiated only by the server when GIANT_SWORD begins. */
    public static ShenronGiantSwordEntity summon(ServerLevel level, ShenronBossEntity caster,
                                                 Vec3 direction) {
        ShenronGiantSwordEntity sword = new ShenronGiantSwordEntity(
                ModEntities.GIANT_SWORD.get(), level);
        sword.caster = caster;
        sword.entityData.set(CASTER_ID, caster.getId());
        // The sword is a synchronized cast-state carrier; its visible mesh is
        // rendered by the boss's right_item bone, not at this entity origin.
        sword.setPos(caster.getX(), caster.getY() + 1.3D, caster.getZ());
        sword.updateFacing(direction);
        return level.addFreshEntity(sword) ? sword : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ELAPSED_TICKS, 0);
        builder.define(FACING_YAW, 0.0F);
        builder.define(LOCKED, false);
        builder.define(IMPACTED, false);
        builder.define(AFTERMATH_AGE, 0);
        builder.define(CASTER_ID, -1);
    }

    /** A one-way server update; never uses target position after lock. */
    public void updateCast(ShenronBossEntity owner, Vec3 origin, Vec3 direction,
                           int elapsed, boolean isLocked) {
        if (level().isClientSide || isRemoved() || isImpacted()) return;
        if (caster != owner) {
            discard();
            return;
        }
        entityData.set(ELAPSED_TICKS, Mth.clamp(elapsed, 0, CAST_TICKS));
        entityData.set(LOCKED, isLocked);
        updateFacing(direction);

        // Never launch a second, free-flying sword away from Shenron. Keep its
        // tracking entity by its owner while the actual 3D mesh remains bound
        // to the animated right-hand bone on the client.
        setPos(origin.x, origin.y + 1.3D, origin.z);
    }

    /** 20 locked ticks: first frame is upright, the hit frame is fully tip-down. */
    public static float swingEase(float castElapsed) {
        float fraction = Mth.clamp((castElapsed - (CAST_TICKS - SWING_TICKS))
                / (SWING_TICKS - 1.0F), 0.0F, 1.0F);
        return fraction * fraction * (3.0F - 2.0F * fraction);
    }

    /**
     * Choose the real contact surface, since a Phase 2 Shenron can be flying.
     * Never load a new chunk solely to position the visual sword.
     * The returned height is relative to the original attack origin.
     */
    public static double resolveImpactPivotHeight(ServerLevel level, Vec3 origin,
                                                  Vec3 horizontalDirection) {
        Vec3 landing = origin.add(horizontalDirection.scale(IMPACT_FORWARD_DISTANCE));
        BlockPos sample = BlockPos.containing(landing);
        if (!level.hasChunkAt(sample)) return IMPACT_PIVOT_HEIGHT;
        int x = sample.getX();
        int z = sample.getZ();
        int top = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(origin.y + 7.0D));
        int bottom = Math.max(level.getMinBuildHeight(), Mth.floor(origin.y - 10.0D));
        BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos();
        for (int y = top; y >= bottom; y--) {
            block.set(x, y, z);
            var shape = level.getBlockState(block).getCollisionShape(level, block);
            if (!shape.isEmpty()) {
                double surfaceY = y + shape.max(Direction.Axis.Y);
                return surfaceY + MODEL_BLADE_LENGTH + 0.08D - origin.y;
            }
        }
        return IMPACT_PIVOT_HEIGHT;
    }

    private void updateFacing(Vec3 direction) {
        Vec3 horizontal = new Vec3(direction.x, 0, direction.z);
        if (horizontal.lengthSqr() < 0.0001D) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-horizontal.x, horizontal.z));
        if (Math.abs(Mth.wrapDegrees(yaw - entityData.get(FACING_YAW))) > 0.1F) {
            entityData.set(FACING_YAW, yaw);
        }
        setYRot(yaw);
    }

    public int getCastElapsed() { return entityData.get(ELAPSED_TICKS); }
    public float getFacingYaw() { return entityData.get(FACING_YAW); }
    public boolean isLocked() { return entityData.get(LOCKED); }
    public boolean isImpacted() { return entityData.get(IMPACTED); }
    public int getAftermathAge() { return entityData.get(AFTERMATH_AGE); }
    public int getCasterId() { return entityData.get(CASTER_ID); }

    /** Keeps the blade attached while it dissolves into smoke after the hit. */
    public void finishImpact() {
        if (level().isClientSide || isRemoved()) return;
        entityData.set(ELAPSED_TICKS, CAST_TICKS);
        beginDissolve();
    }

    /** Interrupted casts must dissolve as well, never abruptly pop out. */
    public void beginDissolve() {
        if (level().isClientSide || isRemoved() || isImpacted()) return;
        entityData.set(IMPACTED, true);
        entityData.set(AFTERMATH_AGE, 0);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) return;
        if (isImpacted()) {
            int age = getAftermathAge() + 1;
            entityData.set(AFTERMATH_AGE, age);
            if (level() instanceof ServerLevel serverLevel && caster != null) {
                ShenronGiantSwordEffects.dissolve(serverLevel, caster, age);
            }
            if (age >= AFTERMATH_TICKS) discard();
        } else if (caster == null || !caster.isAlive() || caster.isRemoved()
                || tickCount > CAST_TICKS + 8) {
            // Fail-safe when the caster, Goal, or chunk disappears.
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
        controllers.add(new AnimationController<>(this, "giant_sword", 0, state -> {
            state.setAndContinue(isImpacted() ? DISSOLVE : SUMMON);
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
