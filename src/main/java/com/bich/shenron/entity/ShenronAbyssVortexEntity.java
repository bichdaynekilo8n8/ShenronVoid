package com.bich.shenron.entity;

import com.bich.shenron.combat.AbyssVortexRules;
import net.minecraft.core.BlockPos;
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
        if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) return Double.NaN;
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
    }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 192D * 192D; }
}
