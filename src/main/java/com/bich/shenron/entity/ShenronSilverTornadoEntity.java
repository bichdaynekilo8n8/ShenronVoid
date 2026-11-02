package com.bich.shenron.entity;

import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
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
            // Only this visual entity emits continuous motes. The gameplay
            // hazard remains server-authoritative and lasts exactly 600 ticks.
            float visibility = Math.min(1.0F, Math.min(
                    tickCount / 20.0F, (DURATION_TICKS - tickCount) / 20.0F));
            if (visibility <= 0.0F) return;
            if (tickCount % 4 == 0) {
                double angle = tickCount * 0.172D + random.nextDouble() * Math.PI * 2.0D;
                double height = 0.5D + random.nextDouble() * 8.9D;
                double radius = (0.57D + height * 0.235D) * visibility;
                level().addParticle(ModParticles.STORM_TRAIL.get(),
                        getX(), getY(), getZ(), radius, height, angle);
            }
            if (tickCount % 7 == 0) {
                double angle = tickCount * 0.15D + random.nextDouble() * Math.PI * 2.0D;
                double height = random.nextDouble() * 9.2D;
                double radius = (0.50D + height * 0.24D) * visibility;
                level().addParticle(ModParticles.SANDSTORM_MIST.get(),
                        getX() + Math.cos(angle) * radius, getY() + height,
                        getZ() + Math.sin(angle) * radius,
                        -Math.sin(angle) * 0.085D, 0.045D,
                        Math.cos(angle) * 0.085D);
            }
            if (tickCount % 11 == 0) {
                double height = 0.9D + random.nextDouble() * 8.1D;
                double angle = tickCount * 0.18D + random.nextDouble() * Math.PI * 2.0D;
                double radius = (0.50D + height * 0.22D) * visibility;
                level().addParticle(ParticleTypes.END_ROD,
                        getX() + Math.cos(angle) * radius, getY() + height,
                        getZ() + Math.sin(angle) * radius,
                        0.0D, 0.018D, 0.0D);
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
