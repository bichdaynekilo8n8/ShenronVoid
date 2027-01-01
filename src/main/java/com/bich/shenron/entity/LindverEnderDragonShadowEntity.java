package com.bich.shenron.entity;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverDragonShadowFlight;
import com.bich.shenron.combat.LindverDragonShadowFlight.Point;
import com.bich.shenron.combat.LindverDragonShadowFlight.Segment;
import com.bich.shenron.combat.LindverEnderDragonShadowSystem;
import com.bich.shenron.combat.LindverVfxCuePacket;
import com.bich.shenron.combat.LindverRageSystem;
import com.bich.shenron.combat.LindverTacticalAI;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Skill 13 only. A short-lived Entity, never a dragon/Mob/multipart entity.
 * The server owns flight, swept damage and terrain destruction. The client
 * only interpolates the tracked position and draws the energy dragon.
 */
public final class LindverEnderDragonShadowEntity extends Entity implements GeoEntity, com.bich.shenron.temporal.TemporalClockOwner {
    private static final RawAnimation FLIGHT = RawAnimation.begin().thenLoop("animation.lindver_dragon.flight");
    private static final RawAnimation DISSOLVE = RawAnimation.begin().thenPlayAndHold("animation.lindver_dragon.dissolve");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "shadow_flight", 2,
                state -> state.setAndContinue(isDissolving() ? DISSOLVE : FLIGHT)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }

    private static final EntityDataAccessor<Long> DATA_TEMPORAL_OFFSET=SynchedEntityData.defineId(
            LindverEnderDragonShadowEntity.class,EntityDataSerializers.LONG);
    @Override public long temporalOffset() { return entityData.get(DATA_TEMPORAL_OFFSET); }
    @Override public void temporalOffset(long value) { entityData.set(DATA_TEMPORAL_OFFSET,value); }

    public static final double MAX_DISTANCE = LindverDragonShadowFlight.MAX_DISTANCE;
    public static final double FLIGHT_SPEED = LindverDragonShadowFlight.SPEED;
    public static final float VISUAL_SCALE = 1.2F;
    public static final int DISSOLVE_TICKS = 8;
    public static final int MAX_LIFETIME = LindverDragonShadowFlight.FLIGHT_TICKS + DISSOLVE_TICKS + 20;
    private static final double HITBOX_HORIZONTAL = 3.8D;
    private static final double HITBOX_VERTICAL = 2.8D;
    private static final double BREAK_HORIZONTAL = 2.6D;
    private static final double BREAK_VERTICAL = 2.1D;
    private static final int MAX_BLOCKS_PER_TICK = 256;
    private static final EntityDataAccessor<Boolean> INHERITED = SynchedEntityData.defineId(
            LindverEnderDragonShadowEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> LAUNCH_TIME = SynchedEntityData.defineId(
            LindverEnderDragonShadowEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DISSOLVE_TIME = SynchedEntityData.defineId(
            LindverEnderDragonShadowEntity.class, EntityDataSerializers.LONG);

    private LindverEntity caster;
    private LindverDragonShadowFlight flight;
    private boolean rageRewarded;
    private long clientDissolveTime = -1L;
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;

    public LindverEnderDragonShadowEntity(EntityType<? extends LindverEnderDragonShadowEntity> type,
                                          Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
    }

    public static LindverEnderDragonShadowEntity launch(ServerLevel level, LindverEntity owner,
                                                         Vec3 direction) {
        if (owner == null || !owner.isAlive() || owner.isRemoved() || owner.level() != level
                || !validDirection(direction)) return null;
        Vec3 forward = direction.normalize();
        Vec3 origin = new Vec3(owner.getX(), owner.getY() + owner.getBbHeight() * 0.72D,
                owner.getZ()).add(forward.scale(2.0D));
        if (!ChunkAvailability.hasChunk(level, BlockPos.containing(origin))) return null;
        LindverEnderDragonShadowEntity shadow = ModEntities.LINDVER_ENDER_DRAGON_SHADOW.get().create(level);
        if (shadow == null) return null;
        shadow.caster = owner;
        shadow.entityData.set(INHERITED, owner.isPhaseFiveShadow());
        shadow.flight = new LindverDragonShadowFlight(point(origin), point(forward));
        shadow.entityData.set(LAUNCH_TIME, com.bich.shenron.temporal.TemporalEntityTime.time(shadow));
        shadow.moveTo(origin.x, origin.y, origin.z,
                (float) Math.toDegrees(Math.atan2(-forward.x, forward.z)),
                (float) Math.toDegrees(-Math.atan2(forward.y, forward.horizontalDistance())));
        shadow.setDeltaMovement(forward.scale(FLIGHT_SPEED));
        return level.addFreshEntity(AltarEncounter.inherit(owner, shadow)) ? shadow : null;
    }

    private static Point point(Vec3 v) { return new Point(v.x, v.y, v.z); }
    private static Vec3 vector(Point p) { return new Vec3(p.x(), p.y(), p.z()); }
    private static boolean validDirection(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y)
                && Double.isFinite(v.z) && Double.isFinite(v.lengthSqr()) && v.lengthSqr() > 1.0E-8D;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TEMPORAL_OFFSET,0L);
        builder.define(LAUNCH_TIME, 0L);
        builder.define(INHERITED, false);
        builder.define(DISSOLVE_TIME, -1L);
    }

    public boolean isInherited() { return entityData.get(INHERITED); }

    public boolean isDissolving() { return entityData.get(DISSOLVE_TIME) >= 0L; }
    public boolean isOwnedBy(LindverEntity owner) { return caster == owner; }

    public float getVisualAge(float partialTick) {
        return (float) Math.max(0.0D, com.bich.shenron.temporal.TemporalEntityTime.time(this) - entityData.get(LAUNCH_TIME) + partialTick);
    }

    public float getOpacity(float partialTick) {
        float fadeIn = Mth.clamp(getVisualAge(partialTick) / 4.0F, 0.0F, 1.0F);
        long fadeStart = level().isClientSide && clientDissolveTime >= 0L
                ? clientDissolveTime : entityData.get(DISSOLVE_TIME);
        float fadeOut = isDissolving() ? Mth.clamp(1.0F
                - (com.bich.shenron.temporal.TemporalEntityTime.time(this) - fadeStart + partialTick) / DISSOLVE_TICKS,
                0.0F, 1.0F) : 1.0F;
        return 0.56F * fadeIn * fadeOut;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (level().isClientSide && DISSOLVE_TIME.equals(accessor) && isDissolving())
            // Start the visual fade on receipt; high ping must not consume its entire eight-tick window.
            clientDissolveTime = com.bich.shenron.temporal.TemporalEntityTime.time(this);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        // Entity has no Mob interpolation; explicitly smooth the tracked position.
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 2;
        setYRot(yaw);
        setXRot(pitch);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lerpSteps > 0) {
                setPos(getX() + (lerpX - getX()) / lerpSteps,
                        getY() + (lerpY - getY()) / lerpSteps,
                        getZ() + (lerpZ - getZ()) / lerpSteps);
                --lerpSteps;
            }
            return;
        }
        if (!(level() instanceof ServerLevel server)) return;
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(this);
        if (isDissolving()) {
            setDeltaMovement(Vec3.ZERO);
            if (now - entityData.get(DISSOLVE_TIME) >= DISSOLVE_TICKS) discard();
            return;
        }
        if (flight == null || !LindverEnderDragonShadowSystem.ownsActiveShadow(server, caster, this)
                || now - entityData.get(LAUNCH_TIME) > MAX_LIFETIME) {
            beginDissolve();
            return;
        }
        Segment segment = flight.advance();
        if (segment == null) {
            beginDissolve();
            return;
        }
        Vec3 from = vector(segment.from());
        Vec3 to = vector(segment.to());
        AABB swept = new AABB(from, to).inflate(HITBOX_HORIZONTAL, HITBOX_VERTICAL, HITBOX_HORIZONTAL);
        if (to.y < server.getMinBuildHeight() || to.y >= server.getMaxBuildHeight()
                || !server.getWorldBorder().isWithinBounds(BlockPos.containing(to))
                || !chunksLoaded(server, swept)) {
            beginDissolve(); // Never load/generate or force-ticket a destination chunk.
            return;
        }
        setPos(to.x, to.y, to.z);
        setDeltaMovement(to.subtract(from));
        damageAlongPath(server, segment, swept);
        // A damage event can synchronously kill/remove/stun the caster or change its action.
        if (!LindverEnderDragonShadowSystem.ownsActiveShadow(server, caster, this)) {
            beginDissolve();
            return;
        }
        breakBlocksAlongPath(server, segment, from, to);
        if (!LindverEnderDragonShadowSystem.ownsActiveShadow(server, caster, this)) {
            beginDissolve();
            return;
        }
        if (tickCount % 10 == 0) server.playSound(null, blockPosition(),
                SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 1.2F, 0.8F);
        if (flight.isFinished()) beginDissolve();
    }

    private static boolean chunksLoaded(ServerLevel level, AABB area) {
        int minX = Mth.floor(area.minX) >> 4;
        int maxX = Mth.floor(area.maxX) >> 4;
        int minZ = Mth.floor(area.minZ) >> 4;
        int maxZ = Mth.floor(area.maxZ) >> 4;
        for (int x = minX; x <= maxX; x++)
            for (int z = minZ; z <= maxZ; z++)
                if (!level.getChunkSource().hasChunk(x, z)) return false;
        return true;
    }

    private static boolean intersects(Segment segment, AABB box, double horizontal, double vertical) {
        return LindverDragonShadowFlight.intersects(segment,
                box.minX - horizontal, box.minY - vertical, box.minZ - horizontal,
                box.maxX + horizontal, box.maxY + vertical, box.maxZ + horizontal);
    }

    private void damageAlongPath(ServerLevel level, Segment segment, AABB swept) {
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, swept,
                entity -> !flight.hasStruck(entity.getUUID())
                        && LindverTacticalAI.isEnemy(level, caster, entity))) {
            if (!LindverEnderDragonShadowSystem.ownsActiveShadow(level, caster, this)) return;
            if (!intersects(segment, victim.getBoundingBox(), HITBOX_HORIZONTAL, HITBOX_VERTICAL)
                    || !flight.claimVictim(victim.getUUID())) continue;
            if (!LindverCombatController.dealDragonShadowPhysicalDamage(caster, victim,
                    LindverDragonShadowFlight.baseDamage(victim.getMaxHealth()))) continue;
            if (!LindverEnderDragonShadowSystem.ownsActiveShadow(level, caster, this)) return;
            if (!rageRewarded) {
                rageRewarded = true;
                LindverRageSystem.onSkillHit(caster);
            }
            Vec3 hit = victim.getBoundingBox().getCenter();
            if (!isInherited())
                LindverVfxCuePacket.emit(level, this, LindverVfxCuePacket.Cue.SHADOW_CONTACT,
                        tickCount, victim.getId(), hit, Vec3.directionFromRotation(getXRot(), getYRot()));
        }
    }

    private void breakBlocksAlongPath(ServerLevel level, Segment segment, Vec3 from, Vec3 to) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                || !EventHooks.canEntityGrief(level, caster)) return;
        AABB area = new AABB(from, to).inflate(BREAK_HORIZONTAL, BREAK_VERTICAL, BREAK_HORIZONTAL);
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(area.minY));
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(area.maxY));
        int destroyed = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(area.minX); x <= Mth.floor(area.maxX); x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = Mth.floor(area.minZ); z <= Mth.floor(area.maxZ); z++) {
                    cursor.set(x, y, z);
                    if (!intersects(segment, new AABB(cursor), BREAK_HORIZONTAL, BREAK_VERTICAL)) continue;
                    if (!LindverEnderDragonShadowSystem.ownsActiveShadow(level, caster, this)) return;
                    if (!ChunkAvailability.hasChunk(level, cursor) || !level.getWorldBorder().isWithinBounds(cursor)) continue;
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir() || state.is(BlockTags.DRAGON_IMMUNE)
                            || state.is(BlockTags.DRAGON_TRANSPARENT) || state.hasBlockEntity()
                            || !state.getFluidState().isEmpty() || state.getDestroySpeed(level, cursor) < 0.0F
                            || !state.canEntityDestroy(level, cursor, this)) continue;
                    BlockPos pos = cursor.immutable();
                    if (!EventHooks.onEntityDestroyBlock(caster, pos, state)) continue;
                    if (!LindverEnderDragonShadowSystem.ownsActiveShadow(level, caster, this)) return;
                    if (!ChunkAvailability.hasChunk(level, pos) || level.getBlockState(pos) != state) continue;
                    if (level.destroyBlock(pos, false, caster) && ++destroyed >= MAX_BLOCKS_PER_TICK) return;
                }
            }
        }
    }

    /** Idempotent completion/cancellation. No further hits after the fade starts. */
    public void beginDissolve() {
        if (level().isClientSide || isDissolving() || isRemoved()) return;
        entityData.set(DISSOLVE_TIME, com.bich.shenron.temporal.TemporalEntityTime.time(this));
        setDeltaMovement(Vec3.ZERO);
        LindverEnderDragonShadowSystem.onShadowFinished(caster, this);
    }

    /** Unload also uses this path; Entity.remove() is not guaranteed to be called. */
    public void detachedFromLevel() {
        LindverEnderDragonShadowSystem.onShadowFinished(caster, this);
        caster = null;
        flight = null;
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 256.0D * 256.0D; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(16.0D); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
}
