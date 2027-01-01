package com.bich.shenron.entity;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.combat.AbyssVortexRules;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.UUID;

/** A tracked, saved visual anchor. Gameplay is stepped once per level tick by ShenronAbyssVortex. */
public final class ShenronAbyssVortexEntity extends Entity {
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(ShenronAbyssVortexEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(ShenronAbyssVortexEntity.class, EntityDataSerializers.LONG);
    private UUID owner;
    private int lerpSteps;
    private double targetX, targetY, targetZ;
    public ShenronAbyssVortexEntity(EntityType<? extends ShenronAbyssVortexEntity> type, Level level) {
        super(type, level); noPhysics = true; setNoGravity(true);
    }
    public void initialize(UUID owner, long now) {
        this.owner = owner; entityData.set(START, now); entityData.set(END, now + AbyssVortexRules.DURATION);
    }
    public UUID ownerUUID() { return owner; }
    public long end() { return entityData.get(END); }
    public double age(float partial) { return level().getGameTime() + partial - entityData.get(START); }
    public double visibility(float partial) {
        return AbyssVortexRules.envelope(age(partial), end() - level().getGameTime() - partial);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(START, 0L); b.define(END, 0L); }
    @Override protected void addAdditionalSaveData(CompoundTag n) {
        if (owner != null) n.putUUID("Owner", owner);
        n.putLong("Start", entityData.get(START)); n.putLong("End", end());
    }
    @Override protected void readAdditionalSaveData(CompoundTag n) {
        owner = n.hasUUID("Owner") ? n.getUUID("Owner") : null;
        entityData.set(START, n.getLong("Start")); entityData.set(END, n.getLong("End"));
    }
    /** Top collision surface, including slabs/snow; never requests an unloaded chunk. */
    public static double ground(Level level, double x, double z) {
        BlockPos column = BlockPos.containing(x, 0, z);
        if (!ChunkAvailability.hasChunk(level, column) || !level.getWorldBorder().isWithinBounds(column)) return Double.NaN;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        for (int y = top - 1; y >= level.getMinBuildHeight(); y--) {
            BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
            var shape = level.getBlockState(pos).getCollisionShape(level, pos);
            double localX = x - column.getX(), localZ = z - column.getZ(), highest = -1;
            for (var box : shape.toAabbs()) if (localX >= box.minX && localX <= box.maxX
                    && localZ >= box.minZ && localZ <= box.maxZ) highest = Math.max(highest, box.maxY);
            if (highest >= 0) return y + highest;
        }
        return Double.NaN;
    }
    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        targetX = x; targetY = y; targetZ = z; lerpSteps = Math.max(1, steps);
    }
    @Override public void tick() {
        super.tick(); setDeltaMovement(0, 0, 0);
        if (!level().isClientSide) return;
        if (lerpSteps > 0) {
            double x = getX() + (targetX - getX()) / lerpSteps;
            double z = getZ() + (targetZ - getZ()) / lerpSteps;
            double ground = ground(level(), x, z);
            setPos(x, Double.isFinite(ground) ? ground : getY() + (targetY - getY()) / lerpSteps, z);
            lerpSteps--;
        }
        double visible = visibility(0); if (visible <= 0 || tickCount % 2 != 0) return;
        for (int i = 0; i < 3; i++) {
            double h = random.nextDouble() * AbyssVortexRules.HEIGHT;
            double radius = AbyssVortexRules.coreRadius(h) * visible;
            double a = age(0) * .17D + i * 2.1D + random.nextDouble();
            level().addParticle(ModParticles.SANDSTORM_MIST.get(),
                    getX() + Math.cos(a) * radius, getY() + h * visible, getZ() + Math.sin(a) * radius,
                    -Math.sin(a) * .3D, .12D, Math.cos(a) * .3D);
            if (i == 0) level().addParticle(ParticleTypes.ELECTRIC_SPARK,
                    getX() + Math.cos(a) * radius, getY() + h * visible, getZ() + Math.sin(a) * radius,
                    -Math.sin(a) * .1D, .06D, Math.cos(a) * .1D);
        }
        double a = age(0) * .21D, r = (4 + random.nextDouble() * 32) * visible;
        level().addParticle(ParticleTypes.CLOUD, getX() + Math.cos(a) * r,
                getY() + .6D + random.nextDouble() * 2, getZ() + Math.sin(a) * r,
                -Math.cos(a) * .35D - Math.sin(a) * .1D, .03D, -Math.sin(a) * .35D + Math.cos(a) * .1D);
        if (tickCount % 4 == 0) {
            BlockPos floor = BlockPos.containing(getX(), getY() - .1D, getZ());
            var state = level().getBlockState(floor);
            if (!state.isAir()) level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    getX() + Math.cos(a) * 2.8D, getY() + .2D, getZ() + Math.sin(a) * 2.8D,
                    -Math.sin(a) * .25D, .15D, Math.cos(a) * .25D);
        }
    }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 192D * 192D; }
}
