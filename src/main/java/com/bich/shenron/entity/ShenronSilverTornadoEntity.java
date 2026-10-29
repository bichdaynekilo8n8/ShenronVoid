package com.bich.shenron.entity;

import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Purely visual 30-second tornado. The server-side hazard system remains the
 * single authority for damage, knockback and lifetime.
 */
public final class ShenronSilverTornadoEntity extends Entity {
    public static final int DURATION_TICKS = 600;

    public ShenronSilverTornadoEntity(EntityType<? extends ShenronSilverTornadoEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ShenronSilverTornadoEntity create(Level level, double x, double y, double z) {
        ShenronSilverTornadoEntity tornado = new ShenronSilverTornadoEntity(ModEntities.SILVER_TORNADO.get(), level);
        tornado.setPos(x, y, z);
        return tornado;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        // No extra synched fields: an instance always has the same lifespan.
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (tickCount >= DURATION_TICKS) {
            if (!level().isClientSide) discard();
            return;
        }
        if (level().isClientSide) {
            if (tickCount % 2 == 0) {
                double angle = tickCount * 0.42D + random.nextDouble() * Math.PI * 2.0D;
                double height = 0.5D + random.nextDouble() * 7.0D;
                double radius = 0.7D + height * 0.19D;
                level().addParticle(ModParticles.STORM_TRAIL.get(),
                        getX(), getY(), getZ(), radius, height, angle);
            }
            if (tickCount % 3 == 0) {
                double angle = tickCount * 0.38D + random.nextDouble() * Math.PI * 2.0D;
                double height = random.nextDouble() * 7.2D;
                double radius = 0.65D + height * 0.18D;
                level().addParticle(ModParticles.SANDSTORM_MIST.get(),
                        getX() + Math.cos(angle) * radius, getY() + height,
                        getZ() + Math.sin(angle) * radius,
                        -Math.sin(angle) * 0.12D, 0.05D,
                        Math.cos(angle) * 0.12D);
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0D * 128.0D;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
