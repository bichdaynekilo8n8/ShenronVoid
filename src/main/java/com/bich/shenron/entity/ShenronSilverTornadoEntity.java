package com.bich.shenron.entity;

import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.combat.ShenronPhase3SkillSystem;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import java.util.UUID;

/**
 * Purely visual 30-second tornado. The server-side hazard system remains the
 * single authority for damage, knockback and lifetime.
 */
public final class ShenronSilverTornadoEntity extends Entity {
    public static final int DURATION_TICKS = 600;
    private static final String OWNER_TAG = "ShenronTornadoOwner";
    private static final EntityDataAccessor<Integer> HAZARD_AGE =
            SynchedEntityData.defineId(ShenronSilverTornadoEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> CLOCK_TICK =
            SynchedEntityData.defineId(ShenronSilverTornadoEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> CLOCK_RATE =
            SynchedEntityData.defineId(ShenronSilverTornadoEntity.class, EntityDataSerializers.FLOAT);
    private UUID ownerId;

    public ShenronSilverTornadoEntity(EntityType<? extends ShenronSilverTornadoEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ShenronSilverTornadoEntity create(Level level, ShenronBossEntity owner,
                                                      double x, double y, double z) {
        ShenronSilverTornadoEntity tornado = new ShenronSilverTornadoEntity(ModEntities.SILVER_TORNADO.get(), level);
        tornado.setPos(x, y, z);
        tornado.ownerId = owner.getUUID();
        tornado.syncClock(0, TemporalDominion.rateAt(level, x, y, z), true);
        return tornado;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(HAZARD_AGE, 0);
        builder.define(CLOCK_TICK, 0L);
        builder.define(CLOCK_RATE, 1.0F);
    }

    public void syncClock(int age, double rate, boolean checkpoint) {
        float lastRate = entityData.get(CLOCK_RATE);
        long now = level().getGameTime();
        // Bound metadata traffic during the gradual Temporal Domain slowdown.
        if (!checkpoint && now - entityData.get(CLOCK_TICK) < 20
                && Math.abs(rate - lastRate) < 0.125 && (rate == 0) == (lastRate == 0)) return;
        entityData.set(HAZARD_AGE, age);
        entityData.set(CLOCK_TICK, now);
        entityData.set(CLOCK_RATE, (float) rate);
    }

    public float visualAge(float partialTick) {
        double elapsed = Math.clamp(level().getGameTime() - entityData.get(CLOCK_TICK) + partialTick, 0, 20);
        return (float) Math.min(DURATION_TICKS - 0.01, entityData.get(HAZARD_AGE) + elapsed * entityData.get(CLOCK_RATE));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        ownerId = tag.hasUUID(OWNER_TAG) ? tag.getUUID(OWNER_TAG) : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerId != null) tag.putUUID(OWNER_TAG, ownerId);
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (!level().isClientSide && (tickCount <= 1 || tickCount % 20 == 0)) {
            // Hazards are intentionally ephemeral across chunk unload. A
            // reloaded visual without a live, matching owner is only debris.
            if (!(level() instanceof ServerLevel server) || ownerId == null
                    || !(server.getEntity(ownerId) instanceof ShenronBossEntity boss)
                    || !ShenronPhase3SkillSystem.ownsTornadoVisual(boss, getUUID())) {
                discard();
                return;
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
