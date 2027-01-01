package com.bich.shenron.entity;

import com.bich.shenron.combat.LindverAirSlashSystem;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverMovementPolicy;
import com.bich.shenron.combat.LindverWingFlightRules;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.combat.LindverShadowTrapSystem;
import com.bich.shenron.combat.LindverImpaleSystem;
import com.bich.shenron.combat.LindverMovementPolicy.State;
import com.bich.shenron.combat.ShenronStunHandler;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import com.bich.shenron.combat.LindverAerialAssaultSystem;
import com.bich.shenron.combat.LindverClawFrenzySystem;
import com.bich.shenron.combat.LindverDiveSlamSystem;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import com.bich.shenron.combat.LindverSwordStormSystem;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Map;

/**
 * Grounded spear fighter with skill-owned temporary flight. No inherited vibration brain, digging,
 * darkness pulse or sonic attack behavior is ever constructed.
 */
public final class LindverEntity extends Monster implements GeoEntity, com.bich.shenron.temporal.TemporalClockOwner {
    private static final EntityDataAccessor<Long> DATA_TEMPORAL_OFFSET=SynchedEntityData.defineId(
            LindverEntity.class,EntityDataSerializers.LONG);
    @Override public long temporalOffset() { return entityData.get(DATA_TEMPORAL_OFFSET); }
    @Override public void temporalOffset(long value) { entityData.set(DATA_TEMPORAL_OFFSET,value); }

    private static final EntityDataAccessor<CompoundTag> DATA_POWER_AURA =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.COMPOUND_TAG);

    private static final EntityDataAccessor<Boolean> DATA_RAGE_VISUAL =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);

    public boolean hasRageVisual() { return entityData.get(DATA_RAGE_VISUAL); }
    public void setRageVisual(boolean active) { entityData.set(DATA_RAGE_VISUAL, active); }

    public record PowerAura(long start, long end, Vec3 wave) { }

    public float powerAuraWingPulse(float partial) {
        var aura = entityData.get(DATA_POWER_AURA);
        if (!aura.contains("Start")) return 0;
        double age = level().getGameTime() - aura.getLong("Start") + partial;
        if (age < 0 || age > 18) return 0;
        return (float) (Math.sin(age * .62) * Math.sin(Math.PI * age / 18) * .045);
    }

    public PowerAura powerAura() {
        CompoundTag tag = entityData.get(DATA_POWER_AURA);
        if (!tag.contains("Start")) return null;
        Vec3 wave = tag.contains("WaveX") ? new Vec3(tag.getDouble("WaveX"), tag.getDouble("WaveY"), tag.getDouble("WaveZ")) : null;
        return new PowerAura(tag.getLong("Start"), tag.getLong("End"), wave);
    }

    public void setPowerAura(long start, long end, Vec3 wave) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Start", start);
        tag.putLong("End", end);
        if (wave != null) {
            tag.putDouble("WaveX", wave.x);
            tag.putDouble("WaveY", wave.y);
            tag.putDouble("WaveZ", wave.z);
        }
        entityData.set(DATA_POWER_AURA, tag);
    }

    public void clearPowerAura() { entityData.set(DATA_POWER_AURA, new CompoundTag()); }

    /** Synced render flag; skill 19 uses the same rig, AI and combat state as Lindver. */
    private static final EntityDataAccessor<Boolean> DATA_PHASE5_SHADOW =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> DATA_PHASE5_ULTIMATE_SHADOW =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Long> DATA_PHANTOM_BORN =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.LONG);

    public boolean isPhaseFiveUltimateShadow() { return entityData.get(DATA_PHASE5_ULTIMATE_SHADOW); }

    public long getPhantomBorn() { return entityData.get(DATA_PHANTOM_BORN); }

    public void markPhantomAppearance() {
        if (!level().isClientSide) entityData.set(DATA_PHANTOM_BORN, level().getGameTime());
    }

    public void setPhaseFiveUltimateShadow(boolean shadow) {
        if (!level().isClientSide) entityData.set(DATA_PHASE5_ULTIMATE_SHADOW, shadow);
    }

    @Override
    public void move(net.minecraft.world.entity.MoverType type, Vec3 movement) {
        if (isPhaseFiveUltimateShadow()) {
            setDeltaMovement(Vec3.ZERO);
            fallDistance = 0;
            return;
        }
        super.move(type, movement);
    }

    public boolean isPhaseFiveShadow() { return entityData.get(DATA_PHASE5_SHADOW); }

    public void setPhaseFiveShadow(boolean shadow) {
        if (!level().isClientSide) entityData.set(DATA_PHASE5_SHADOW, shadow);
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (isPhaseFiveShadow()) {
            if (other instanceof LindverEntity) return true;
            if (other instanceof ShenronBossEntity shenron) {
                var data = getPersistentData();
                if (data.hasUUID(com.bich.shenron.combat.ShenronPhase5LindverShadow.OWNER)) {
                    java.util.UUID root = data.getUUID(
                            com.bich.shenron.combat.ShenronPhase5LindverShadow.OWNER);
                    if (level() instanceof net.minecraft.server.level.ServerLevel level
                            && level.getEntity(root) instanceof ShenronBossEntity owner
                            && owner.isPhase5Mirror()) {
                        root = owner.getAllianceRootUUID();
                    }
                    return root.equals(shenron.getAllianceRootUUID());
                }
            }
        }
        return super.isAlliedTo(other);
    }
    private static final EntityDataAccessor<Float> DATA_BOSS_MAX_HEALTH =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_ACCELERATION_PERCENT =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_COMBAT_ANIMATING =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CLAW_STAGE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ENERGY_HOVER =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_SUMMON_TICKS =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MOVEMENT_STATE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SKILL_FLIGHT =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_EARLY_SKILL_POSE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_AIR_SLASH_TIME =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_AIR_SLASH_YAW =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.FLOAT);
    private static final RawAnimation POWER_POSE = RawAnimation.begin().thenPlayAndHold("animation.lindver.power_buff");
    private static final RawAnimation AIR_SLASH_POSE = RawAnimation.begin().thenPlayAndHold("animation.lindver.air_slash");
    private static final RawAnimation DRAGON_CHARGE_POSE = RawAnimation.begin().thenLoop("animation.lindver.dragon_charge");
    private static final RawAnimation DRAGON_RELEASE_POSE = RawAnimation.begin().thenPlayAndHold("animation.lindver.dragon_release");
    private static final RawAnimation SHADOW_VANISH_POSE = RawAnimation.begin().thenPlayAndHold("animation.lindver.shadow_vanish");
    private static final EntityDataAccessor<Integer> DATA_MID_SKILL_POSE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation[] MID_POSES = {
        null,
        RawAnimation.begin().thenPlayAndHold("animation.lindver.storm_rise"),
        RawAnimation.begin().thenLoop("animation.lindver.storm_hover"),
        RawAnimation.begin().thenLoop("animation.lindver.falling_charge"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.falling_release"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.dive_flight"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.dive_strike"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.dive_land"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.frenzy_one"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.frenzy_two"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.frenzy_three"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.frenzy_pounce"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.frenzy_land")
    };
    private static final EntityDataAccessor<Integer> DATA_LATE_SKILL_POSE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation[] LATE_POSES = {
        null,
        RawAnimation.begin().thenPlayAndHold("animation.lindver.trap_step"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.barrage_rise"),
        RawAnimation.begin().thenLoop("animation.lindver.barrage_hover"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.barrage_dive"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.barrage_land"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.impale_rush"),
        RawAnimation.begin().thenLoop("animation.lindver.impale_hold"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.impale_throw"),
        RawAnimation.begin().thenLoop("animation.lindver.aerial_orbit"),
        RawAnimation.begin().thenLoop("animation.lindver.aerial_dash"),
        RawAnimation.begin().thenLoop("animation.lindver.aerial_shot"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.aerial_land")
    };
    private static final EntityDataAccessor<Integer> DATA_LASER_PHASE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3f> DATA_LASER_DIRECTION =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> DATA_LASER_HEIGHT =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_LASER_LENGTH =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> DATA_LASER_START =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.LONG);
    private static final RawAnimation LASER_CHARGE = RawAnimation.begin().thenPlayAndHold("animation.lindver.ultimate_charge");
    private static final RawAnimation LASER_FIRE = RawAnimation.begin().thenLoop("animation.lindver.ultimate_fire");

    public int getUltimateLaserPhase() { return entityData.get(DATA_LASER_PHASE); }
    public org.joml.Vector3f getUltimateLaserDirection() { return new org.joml.Vector3f(entityData.get(DATA_LASER_DIRECTION)); }
    public float getUltimateLaserHeight() { return entityData.get(DATA_LASER_HEIGHT); }
    public float getUltimateLaserLength() { return entityData.get(DATA_LASER_LENGTH); }
    public long getUltimateLaserStart() { return entityData.get(DATA_LASER_START); }
    private static final EntityDataAccessor<Boolean> DATA_LASER_LOCKED =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.BOOLEAN);
    public boolean isUltimateLaserAimLocked() { return entityData.get(DATA_LASER_LOCKED); }
    public void setUltimateLaserAimLocked(boolean locked) { entityData.set(DATA_LASER_LOCKED, locked); }
    public void beginUltimateLaser(net.minecraft.world.phys.Vec3 direction, float height, float length, long started) {
        if (level().isClientSide) return;
        entityData.set(DATA_LASER_DIRECTION, new org.joml.Vector3f((float) direction.x, (float) direction.y, (float) direction.z));
        entityData.set(DATA_LASER_HEIGHT, height);
        entityData.set(DATA_LASER_LENGTH, length);
        entityData.set(DATA_LASER_START, started);
        setUltimateLaserAimLocked(false);
        entityData.set(DATA_LASER_PHASE, 1);
        setCombatAnimationActive(true);
    }
    public void updateUltimateLaser(int phase, Vec3 direction, float length) {
        if (level().isClientSide) return;
        // All beam fields are sent together by the normal synced-entity-data packet.
        entityData.set(DATA_LASER_DIRECTION, new org.joml.Vector3f(
                (float) direction.x, (float) direction.y, (float) direction.z));
        entityData.set(DATA_LASER_LENGTH, length);
        entityData.set(DATA_LASER_PHASE, phase);
    }
    public void endUltimateLaser() {
        if (level().isClientSide || getUltimateLaserPhase() == 0) return;
        entityData.set(DATA_LASER_PHASE, 0);
        setUltimateLaserAimLocked(false);
        entityData.set(DATA_LASER_LENGTH, 0.0F);
        setCombatAnimationActive(false);
    }

    private double laserRenderPartial;
    private Vec3 previousLaserDirection;
    private int laserDirectionReceivedTick;
    private float previousAirSlashTime;
    private float clientAirSlashTime;
    private int airSlashTimeReceivedTick;
    private boolean airSlashReleaseReceived;
    private float previousAirSlashYaw;
    private float clientAirSlashYaw;
    private int airSlashYawReceivedTick;

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (level().isClientSide && DATA_AIR_SLASH_TIME.equals(key)) {
            float time = entityData.get(DATA_AIR_SLASH_TIME);
            previousAirSlashTime = Math.min(clientAirSlashTime, time);
            clientAirSlashTime = time;
            airSlashTimeReceivedTick = tickCount;
            if (time == 0.0F) airSlashReleaseReceived = false;
        }
        if (level().isClientSide && DATA_EARLY_SKILL_POSE.equals(key)
                && getEarlySkillPose() != LindverEarlySkillRules.POSE_AIR_SLASH)
            airSlashReleaseReceived = false;
        if (level().isClientSide && DATA_AIR_SLASH_YAW.equals(key)) {
            previousAirSlashYaw = getAirSlashTime(1.0F) <= 0 ? yBodyRot : clientAirSlashYaw;
            clientAirSlashYaw = entityData.get(DATA_AIR_SLASH_YAW);
            airSlashYawReceivedTick = tickCount;
        }
        // Capture the current displayed bearing before accepting the next server sample.
        // Rotation packets have a separate interpolation clock, so never use them for the beam pose.
        if (level().isClientSide && DATA_LASER_DIRECTION.equals(key)) {
            previousLaserDirection = clientLaserDirection;
            laserDirectionReceivedTick = tickCount;
            var value = getUltimateLaserDirection();
            clientLaserDirection = new Vec3(value.x, value.y, value.z).normalize();
        }
        if (level().isClientSide && (DATA_LASER_START.equals(key)
                || (DATA_LASER_PHASE.equals(key) && getUltimateLaserPhase() == 0))) {
            previousLaserDirection = null;
            if (getUltimateLaserPhase() == 0) clientLaserDirection = null;
        }
        super.onSyncedDataUpdated(key);
    }

    private Vec3 clientLaserDirection;

    /** One visual bearing for body, head, stance and warning. No client target prediction. */
    public Vec3 getVisualUltimateLaserDirection(float partialTick) {
        var value = getUltimateLaserDirection();
        Vec3 current = new Vec3(value.x, value.y, value.z).normalize();
        // Firing must snap to the released server bearing, then remain absolutely fixed.
        if (getUltimateLaserPhase() != 1 || previousLaserDirection == null) return current;
        float blend = Mth.clamp(tickCount - laserDirectionReceivedTick + partialTick, 0.0F, 1.0F);
        // Interpolate angles rather than vectors: opposite bearings must never collapse to zero.
        float fromYaw = (float) Math.toDegrees(Math.atan2(-previousLaserDirection.x, previousLaserDirection.z));
        float toYaw = (float) Math.toDegrees(Math.atan2(-current.x, current.z));
        double yaw = Math.toRadians(Mth.rotLerp(blend, fromYaw, toYaw));
        double pitch = Mth.lerp(blend, Math.asin(Mth.clamp(previousLaserDirection.y, -1.0D, 1.0D)),
                Math.asin(Mth.clamp(current.y, -1.0D, 1.0D)));
        double horizontal = Math.cos(pitch);
        return new Vec3(-Math.sin(yaw) * horizontal, Math.sin(pitch), Math.cos(yaw) * horizontal);
    }

    private float visualClawScale = 1.0F;
    private float previousClawScale = 1.0F;
    public static final int SUMMON_DURATION_TICKS = 40;
    private static final EntityDataAccessor<Boolean> DATA_INVOCATION_LINKED=SynchedEntityData.defineId(LindverEntity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<java.util.Optional<java.util.UUID>> DATA_INVOCATION_OWNER=SynchedEntityData.defineId(LindverEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_INVOCATION_OWNER_ID=SynchedEntityData.defineId(LindverEntity.class,EntityDataSerializers.INT);
    private Vec3 materializationAnchor;private float materializationFacing;private boolean materializationGravity;
    private double materializationPartial;
    private static final ResourceLocation ACCELERATION_ID =
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_evolution_acceleration");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lindver.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lindver.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.lindver.run");
    private static final RawAnimation STAGGER = RawAnimation.begin().thenLoop("animation.lindver.stagger");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.lindver.fly");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.lindver.spear_attack");
    private static final RawAnimation IMPALE = RawAnimation.begin().thenPlay("animation.lindver.impale");
    private static final RawAnimation WING_PARRY = RawAnimation.begin().thenPlay("animation.lindver.wing_parry");
    private static final RawAnimation CLAW_ONE = RawAnimation.begin().thenPlay("animation.lindver.claw_1");
    private static final RawAnimation CLAW_TWO = RawAnimation.begin().thenPlay("animation.lindver.claw_2");
    private static final RawAnimation CLAW_THREE = RawAnimation.begin().thenPlay("animation.lindver.claw_3");
    private static final RawAnimation CLAW_FOUR = RawAnimation.begin().thenPlay("animation.lindver.claw_4");
    private static final RawAnimation PHASE4_FAREWELL = RawAnimation.begin()
            .thenPlayAndHold("animation.lindver.phase4_farewell");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.lindver.death");
    private static final EntityDataAccessor<Integer> DATA_WING_FLIGHT_MODE =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final RawAnimation[] WING_FLIGHT_ANIMATIONS = {
        null,
        RawAnimation.begin().thenPlay("animation.lindver.wings_takeoff").thenLoop("animation.lindver.wings_climb"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_climb"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_hover"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_cruise"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_dive"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_brake"),
        RawAnimation.begin().thenPlayAndHold("animation.lindver.wings_land"),
        RawAnimation.begin().thenLoop("animation.lindver.wings_glide")
    };
    private final com.bich.shenron.combat.LindverSecondaryMotion secondaryMotion =
            new com.bich.shenron.combat.LindverSecondaryMotion();
    private boolean flightWingsRendering;
    private boolean wingParryRendering;
    private boolean authoredActionRendering;

    public com.bich.shenron.combat.LindverSecondaryMotion getSecondaryMotion() { return secondaryMotion; }
    public boolean rendersFlightWings() { return flightWingsRendering; }
    public boolean rendersWingParry() { return wingParryRendering; }
    public boolean usesLocomotionOffsets() { return !authoredActionRendering && hasLocomotionPose(); }
    private boolean hasLocomotionPose() {
        return !isCombatAnimationActive() && getEarlySkillPose() == 0
                && getMidSkillPose() == 0 && getLateSkillPose() == 0;
    }

    private final LindverWingFlightRules.Tracker wingFlight = new LindverWingFlightRules.Tracker();
    private double wingPreviousX, wingPreviousY, wingPreviousZ;
    private long wingPreviousTick = Long.MIN_VALUE;
    private boolean wingJumpPending;

    public LindverWingFlightRules.Mode getWingFlightMode() {
        return LindverWingFlightRules.Mode.fromId(entityData.get(DATA_WING_FLIGHT_MODE));
    }

    public void resetWingAnimation() {
        if (level().isClientSide) return;
        wingFlight.reset(); wingPreviousTick = Long.MIN_VALUE;
        entityData.set(DATA_WING_FLIGHT_MODE, LindverWingFlightRules.Mode.FOLDED.ordinal());
    }

    /** Cosmetic sampling only; actual displacement includes skills which use setPos + ZERO velocity. */
    public void refreshWingAnimation() {
        if (level().isClientSide) return;
        if (isPhaseFiveUltimateShadow()) { resetWingAnimation(); return; }
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(this);
        if (now == wingPreviousTick) return;
        boolean initial = wingPreviousTick == Long.MIN_VALUE;
        double dx = initial ? 0 : getX() - wingPreviousX;
        double dy = initial ? 0 : getY() - wingPreviousY;
        double dz = initial ? 0 : getZ() - wingPreviousZ;
        boolean teleported = !initial && LindverWingFlightRules.discontinuous(dx, dy, dz, now - wingPreviousTick);
        wingPreviousX = getX(); wingPreviousY = getY(); wingPreviousZ = getZ(); wingPreviousTick = now;
        // onGround can remain stale after skill-owned setPos. Test a thin slab under the feet.
        var box = getBoundingBox();
        var feet = new net.minecraft.world.phys.AABB(box.minX + 0.02D, box.minY - 0.10D,
                box.minZ + 0.02D, box.maxX - 0.02D, box.minY + 0.001D, box.maxZ - 0.02D);
        boolean hidden = isDeadOrDying() || isRemoved() || isSummoning()
                || isInWaterOrBubble() || isInLava() || isPassenger();
        boolean supported = !hidden && level().getBlockCollisions(this, feet).iterator().hasNext();
        int mid = getMidSkillPose(), late = getLateSkillPose();
        var mode = wingFlight.update(now, new LindverWingFlightRules.Sample(supported,
                isAirborneSkillActive() || isNoGravity(),
                LindverWingFlightRules.liftIntent(mid, late),
                LindverWingFlightRules.diveIntent(mid, late),
                LindverWingFlightRules.landingIntent(mid, late),
                isNoAi() || ShenronStunHandler.isStunned(this), hidden, teleported,
                dy, Math.hypot(dx, dz)));
        entityData.set(DATA_WING_FLIGHT_MODE, mode.ordinal());
    }

    /** Consume the position after vanilla interpolation, once per client tick. */
    public void refreshClientWingAnimation() {
        if (!level().isClientSide) return;
        boolean snapped = wingJumpPending;
        if (snapped) {
            wingJumpPending = false;
            setOldPosAndRot();
        }
        var mode = getWingFlightMode();
        boolean supported = mode == LindverWingFlightRules.Mode.LAND
                || onGround() && (!mode.airborne() || mode == LindverWingFlightRules.Mode.TAKEOFF);
        secondaryMotion.samplePosition(tickCount, mode,
                isDeadOrDying() || isRemoved() || isSummoning() || isInWaterOrBubble() || isInLava() || isPassenger(),
                supported, hasLocomotionPose() || getLateSkillPose() == LindverLateSkillRules.AERIAL_ORBIT,
                snapped, getScale(),
                getX(), getY(), getZ(), yBodyRot, -Mth.wrapDegrees(getYHeadRot() - yBodyRot), -getXRot());
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        // Preserve the normal native interpolation. A discontinuous flight correction must not
        // sweep the visual rig through the path between its old and new location.
        boolean jump = level().isClientSide && distanceToSqr(x, y, z) > 64;
        if (jump) wingJumpPending = true;
        super.lerpTo(x, y, z, yaw, pitch, jump ? 1 : steps);
    }

    // Server-only runtime handle. UUIDs remain authoritative and are saved normally.
    private ShenronBossEntity phaseFourOwner;
    /** Local HP ceiling, synchronized independently of Shenron. */
    public float getBossMaximumHealth() { return this.entityData.get(DATA_BOSS_MAX_HEALTH); }

    public void setBossMaximumHealth(float maximum) {
        if (!level().isClientSide)
            this.entityData.set(DATA_BOSS_MAX_HEALTH,
                    Float.isFinite(maximum) && maximum > 0.0F ? maximum : 0.0F);
    }

    public ShenronBossEntity getPhaseFourOwnerHandle() { return phaseFourOwner; }

    public void setPhaseFourOwnerHandle(ShenronBossEntity owner) {
        if (!level().isClientSide) phaseFourOwner = owner;
    }

    public static final float PHASE_FOUR_HEALTH = 3600.0F;
    public static final float PHASE_FOUR_SHIELD = 24000.0F;
    private float bossShield;
    private int shieldRegenTicks;

    public boolean isPhaseFourBoss() { return getBossMaximumHealth() > 0.0F; }
    public float getBossShield() { return bossShield; }
    public float getBossMaxShield() { return isPhaseFourBoss() ? PHASE_FOUR_SHIELD : 0.0F; }

    /** Replacement after a confirmed discard inherits the encounter's last HP/armor. */
    public void restorePhaseFourEncounter(float health, float shield) {
        if (level().isClientSide || !isPhaseFourBoss()
                || !Float.isFinite(health) || !Float.isFinite(shield)) return;
        this.setHealth(com.bich.shenron.combat.LindverPhaseFourRules.restoredVitality(
                health, PHASE_FOUR_HEALTH, 1.0F));
        this.bossShield = com.bich.shenron.combat.LindverPhaseFourRules.restoredVitality(
                shield, PHASE_FOUR_SHIELD, 0.0F);
        this.shieldRegenTicks = this.bossShield <= 0.0F
                ? com.bich.shenron.combat.ShenronShieldSystem.REGEN_DELAY_TICKS : 0;
    }

    /** Used once at creation, or once to migrate an old avatar save. */
    public void initializePhaseFourBoss() {
        if (isPhaseFourBoss() && getPersistentData().getBoolean("ShenronVoidIndependentLindver")) {
            // Loading a world can restore stale attributes from an older version.
            // Repair the ceiling without restoring HP, shield or skill cooldowns.
            float previousMaximum = getBossMaximumHealth();
            float ratio = getHealth() / Math.max(1.0F, previousMaximum);
            setBossMaximumHealth(PHASE_FOUR_HEALTH);
            var maximum = getAttribute(Attributes.MAX_HEALTH);
            if (maximum != null && maximum.getBaseValue() != PHASE_FOUR_HEALTH)
                maximum.setBaseValue(PHASE_FOUR_HEALTH);
            if (previousMaximum != PHASE_FOUR_HEALTH)
                setHealth(Mth.clamp(ratio, 0.0F, 1.0F) * PHASE_FOUR_HEALTH);
            // Migrate the former 3000/2500 avatar without refilling a damaged/broken pool.
            if (previousMaximum == 3000.0F)
                bossShield = Mth.clamp(bossShield / 2500.0F, 0.0F, 1.0F) * PHASE_FOUR_SHIELD;
            return;
        }
        float ratio = getHealth() / Math.max(1.0F, getMaxHealth());
        boolean migrating = isPhaseFourBoss();
        setBossMaximumHealth(PHASE_FOUR_HEALTH);
        var maximum = getAttribute(Attributes.MAX_HEALTH);
        if (maximum != null) maximum.setBaseValue(PHASE_FOUR_HEALTH);
        setHealth(migrating ? Mth.clamp(ratio, 0.0F, 1.0F) * PHASE_FOUR_HEALTH : PHASE_FOUR_HEALTH);
        bossShield = PHASE_FOUR_SHIELD;
        shieldRegenTicks = 0;
        getPersistentData().putBoolean("ShenronVoidIndependentLindver", true);
    }

    /** Shield damage never spills into HP. No owner state is consulted. */
    public boolean absorbBossShield(float amount) {
        if (level().isClientSide || bossShield <= 0.0F || !Float.isFinite(amount) || amount <= 0.0F)
            return false;
        bossShield = Math.max(0.0F, bossShield - Math.min(amount, PHASE_FOUR_SHIELD * 0.10F));
        if (bossShield == 0.0F)
            shieldRegenTicks = com.bich.shenron.combat.ShenronShieldSystem.REGEN_DELAY_TICKS;
        return true;
    }

    private final AnimatableInstanceCache geckoCache = GeckoLibUtil.createInstanceCache(this);

    public LindverEntity(
            EntityType<? extends LindverEntity> type,
            Level level
    ) {
        super(type, level);

        // Normal combat uses Minecraft's ground movement controller.
        // Airborne skills temporarily control flight themselves.
        this.setNoGravity(false);
        this.moveControl = new MoveControl(this) {
            @Override
            public void tick() {
                if (!isGroundMovementAllowed() || !onGround() || getNavigation().isDone()) {
                    // A stopped PathNavigation alone leaves one pending MOVE_TO.
                    this.operation = Operation.WAIT;
                    LindverEntity.this.setSpeed(0.0F);
                    LindverEntity.this.setZza(0.0F);
                    LindverEntity.this.setXxa(0.0F);
                    return;
                }
                float previousYaw = LindverEntity.this.getYRot();
                super.tick();
                float desiredYaw = LindverEntity.this.getYRot();
                float turn = Math.abs(Mth.wrapDegrees(desiredYaw - previousYaw));
                LindverEntity.this.setYRot(Mth.approachDegrees(previousYaw, desiredYaw, 18.0F));
                if (turn > 35.0F) LindverEntity.this.setSpeed(LindverEntity.this.getSpeed() * 0.35F);
            }
        };
        this.lookControl = new LookControl(this) {
            @Override
            public void tick() {
                if (isGroundMovementAllowed()) super.tick();
                else LindverEntity.this.setYHeadRot(LindverEntity.this.getYRot());
            }
        };
        this.setPathfindingMalus(PathType.WATER, -1.0F);
        this.setPathfindingMalus(PathType.LAVA, -1.0F);
        this.setPathfindingMalus(PathType.DAMAGE_FIRE, -1.0F);
        this.setPathfindingMalus(PathType.DANGER_FIRE, -1.0F);
        this.setPathfindingMalus(PathType.DAMAGE_OTHER, -1.0F);
        this.setPathfindingMalus(PathType.POWDER_SNOW, -1.0F);
        this.setPathfindingMalus(PathType.DANGER_POWDER_SNOW, -1.0F);
        this.setPathfindingMalus(PathType.DANGER_OTHER, -1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.32D)
                .add(Attributes.FLYING_SPEED, 0.28D)
                .add(Attributes.ATTACK_DAMAGE, 36.0D)
                .add(Attributes.ATTACK_SPEED, 4.0D)
                .add(Attributes.ARMOR, 14.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8D)
                .add(Attributes.SCALE, 1.2D)
                .add(Attributes.FOLLOW_RANGE, 128.0D);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        GroundPathNavigation navigation =
                new GroundPathNavigation(this, level);

        navigation.setCanOpenDoors(false);
        navigation.setCanFloat(false);

        return navigation;
    }

    /** Navigation owns ground yaw; a committed skill owns all three yaw values. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                if (!isGroundMovementAllowed()) {
                    setYBodyRot(getYRot());
                    setYHeadRot(getYRot());
                    return;
                }
                boolean navigating = !getNavigation().isDone();
                LivingEntity target = getTarget();
                if (!navigating && target != null && target.isAlive()) {
                    double dx = target.getX() - getX();
                    double dz = target.getZ() - getZ();
                    if (dx * dx + dz * dz > 0.0025D) {
                        float aim = (float) Math.toDegrees(Math.atan2(-dx, dz));
                        setYRot(Mth.approachDegrees(getYRot(), aim, 10.0F));
                    }
                }
                // Never rotate a forward walk to face the victim while retreating/orbiting.
                setYBodyRot(Mth.approachDegrees(yBodyRot, getYRot(), 18.0F));
                float offset = Mth.clamp(Mth.wrapDegrees(getYHeadRot() - yBodyRot), -65.0F, 65.0F);
                setYHeadRot(yBodyRot + offset);
            }
        };
    }

    public boolean isGroundMovementAllowed() {
        return isAlive() && !isNoAi() && !isSummoning() && !isPhaseFiveUltimateShadow()
                && getUltimateLaserPhase() == 0
                && !ShenronStunHandler.isStunned(this)
                && !LindverCombatController.hasActiveAttack(this);
    }

    public State getMovementState() {
        State[] states = State.values();
        return states[Mth.clamp(this.entityData.get(DATA_MOVEMENT_STATE), 0, states.length - 1)];
    }

    public void setMovementState(State state) {
        if (!level().isClientSide) this.entityData.set(DATA_MOVEMENT_STATE, state.ordinal());
    }

    /** Called at handoff as well as before vanilla's AI controllers run. */
    public void refreshMovementOwnership() {
        if (level().isClientSide) return;
        boolean flight = isAirborneSkillActive();
        this.entityData.set(DATA_SKILL_FLIGHT, flight);
        if (!flight && !com.bich.shenron.combat.LindverUltimateLaserSystem.isActive(this)
                && !LindverShadowTrapSystem.isActive(this) && !LindverImpaleSystem.isRushing(this))
            setNoGravity(com.bich.shenron.combat.LindverTacticalAI.pursuitHoverActive(this));
        if (!isGroundMovementAllowed()) {
            getNavigation().stop();
            setZza(0.0F);
            setXxa(0.0F);
            setSpeed(0.0F);
            setMovementState(isSummoning() ? State.SUMMONING
                    : ShenronStunHandler.isStunned(this) ? State.STUNNED : State.SKILL);
        } else if (!onGround()) {
            getNavigation().stop();
            setMovementState(State.LANDING);
        } else if (getMovementState() == State.SKILL
                || getMovementState() == State.LANDING
                || getMovementState() == State.SUMMONING
                || getMovementState() == State.STUNNED) {
            setMovementState(State.IDLE);
        }
    }

    @Override
    protected void registerGoals() {
        // Native combat controller owns target selection, movement and strikes.
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(flightPoseController("lindver_movement", 5, FLY, state -> {
            if (this.isDeadOrDying()) return state.setAndContinue(
                    isPhaseFourFarewell() ? PHASE4_FAREWELL : DEATH);
            // The sourced animation moves the whole YSM skeleton: suppress
            // idle and flight when the hit/combo clip owns those bones.
            if (isLinkedMaterializing() || getUltimateLaserPhase() != 0 || this.entityData.get(DATA_COMBAT_ANIMATING)
                    || getEarlySkillPose() != LindverEarlySkillRules.POSE_NONE
                    || getMidSkillPose() != LindverMidSkillRules.NONE
                    || getLateSkillPose() != LindverLateSkillRules.NONE)
                return software.bernie.geckolib.animation.PlayState.STOP;
            if (getMovementState() == State.STUNNED) return state.setAndContinue(STAGGER);
            if (getWingFlightMode().airborne()) return state.setAndContinue(FLY);
            if (this.entityData.get(DATA_ENERGY_HOVER)) return state.setAndContinue(IDLE);
            if (secondaryMotion.movingOnGround())
                return state.setAndContinue(secondaryMotion.runningOnGround() ? RUN : WALK);
            return state.setAndContinue(IDLE);
        }).setAnimationSpeedHandler(state -> {
            if (isDeadOrDying() || getMovementState() == State.STUNNED || getWingFlightMode().airborne()
                    || secondaryMotion.movingOnGround()) return 1.0D;
            return getAccelerationMultiplier();
        }));
        controllers.add(new AnimationController<LindverEntity>(this, "lindver_early_skill", 0, state -> {
            int pose = getEarlySkillPose();
            if (pose == LindverEarlySkillRules.POSE_NONE || isDeadOrDying() || isLinkedMaterializing()
                    || getUltimateLaserPhase() != 0 || getLateSkillPose() != 0 || getMidSkillPose() != 0) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(switch (pose) {
                case LindverEarlySkillRules.POSE_POWER -> POWER_POSE;
                case LindverEarlySkillRules.POSE_AIR_SLASH -> AIR_SLASH_POSE;
                case LindverEarlySkillRules.POSE_DRAGON_CHARGE -> DRAGON_CHARGE_POSE;
                case LindverEarlySkillRules.POSE_DRAGON_RELEASE -> DRAGON_RELEASE_POSE;
                default -> SHADOW_VANISH_POSE;
            });
        }) {
            private float partialTick;

            @Override
            public void process(GeoModel<LindverEntity> model, AnimationState<LindverEntity> state,
                                Map<String, GeoBone> bones, Map<String, BoneSnapshot> snapshots,
                                double seekTime, boolean crashOnMissingBone) {
                partialTick = (float) state.getPartialTick();
                super.process(model, state, bones, snapshots, seekTime, crashOnMissingBone);
            }

            @Override
            protected double adjustTick(double tick) {
                double localTick = super.adjustTick(tick);
                if (getAnimationState() != AnimationController.State.RUNNING) return localTick;
                return switch (getEarlySkillPose()) {
                    case LindverEarlySkillRules.POSE_AIR_SLASH -> LindverAirSlashSystem.clipTick(getAirSlashTime(partialTick));
                    case LindverEarlySkillRules.POSE_DRAGON_CHARGE -> earlyPoseAge(partialTick) % 50;
                    case LindverEarlySkillRules.POSE_DRAGON_RELEASE -> earlyPoseAge(partialTick);
                    default -> localTick;
                };
            }
        }.setAnimationSpeedHandler(state -> getEarlySkillPose() == LindverEarlySkillRules.POSE_SHADOW_CHAIN
                ? getAccelerationMultiplier() : 1.0D));
        controllers.add(new AnimationController<>(this, "lindver_mid_skill", 0, state -> {
            int pose = getMidSkillPose();
            if (pose == LindverMidSkillRules.NONE || isDeadOrDying() || isLinkedMaterializing()
                    || getUltimateLaserPhase() != 0 || getLateSkillPose() != 0) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(MID_POSES[pose]);
        }).setAnimationSpeedHandler(state -> getMidSkillPose() == LindverMidSkillRules.FALL_CHARGE
                || getMidSkillPose() == LindverMidSkillRules.FALL_RELEASE ? 1.0D : getAccelerationMultiplier()));
        controllers.add(flightPoseController("lindver_late_skill", 0, LATE_POSES[LindverLateSkillRules.AERIAL_ORBIT], state -> {
            int pose = getLateSkillPose();
            if (pose == 0 || isDeadOrDying() || isLinkedMaterializing() || getUltimateLaserPhase() != 0) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(LATE_POSES[pose]);
        }).setAnimationSpeedHandler(state -> getLateSkillPose() >= LindverLateSkillRules.AERIAL_ORBIT
                || getLateSkillPose() == LindverLateSkillRules.IMPALE_HOLD
                || getLateSkillPose() == LindverLateSkillRules.IMPALE_THROW ? 1.0D : getAccelerationMultiplier()));
        controllers.add(new AnimationController<LindverEntity>(this, "lindver_ultimate", 0, state -> {
            if (getUltimateLaserPhase() == 0 || isDeadOrDying() || isLinkedMaterializing()) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            laserRenderPartial = state.getPartialTick();
            return state.setAndContinue(getUltimateLaserPhase() == 1 ? LASER_CHARGE : LASER_FIRE);
        }) {
            @Override
            protected double adjustTick(double tick) {
                double local = super.adjustTick(tick);
                if (getAnimationState() != State.RUNNING || getUltimateLaserPhase() == 0) return local;
                double age = com.bich.shenron.temporal.TemporalEntityTime.time(LindverEntity.this)
                        - getUltimateLaserStart() + laserRenderPartial;
                return com.bich.shenron.combat.LindverUltimateLaserSystem.clipTick(getUltimateLaserPhase() == 2, age);
            }
        }.setAnimationSpeedHandler(state -> 1.0D));
        // One full-body trigger owner. A higher priority synchronized state interrupts it.
        var action = new AnimationController<LindverEntity>(this, "lindver_action", 0, state -> {
                    if (isDeadOrDying() || isLinkedMaterializing() || getUltimateLaserPhase() != 0
                            || getEarlySkillPose() != 0 || getMidSkillPose() != 0 || getLateSkillPose() != 0)
                        return software.bernie.geckolib.animation.PlayState.STOP;
                    return state.getController().isPlayingTriggeredAnimation()
                            ? software.bernie.geckolib.animation.PlayState.CONTINUE
                            : software.bernie.geckolib.animation.PlayState.STOP;
                }).receiveTriggeredAnimations()
                .triggerableAnim("spear_strike", ATTACK)
                .triggerableAnim("impale", IMPALE)
                .triggerableAnim("wing_parry", WING_PARRY)
                .triggerableAnim("claw_1", CLAW_ONE)
                .triggerableAnim("claw_2", CLAW_TWO)
                .triggerableAnim("claw_3", CLAW_THREE)
                .triggerableAnim("claw_4", CLAW_FOUR)
                .setAnimationSpeedHandler(state ->
                        LindverCombatController.getAttackAnimationSpeed(this));
        controllers.add(action);
        controllers.add(new AnimationController<LindverEntity>(this,"lindver_materialize",0,state->{
            materializationPartial=state.getPartialTick();
            return isLinkedMaterializing()&&!isDeadOrDying()?state.setAndContinue(
                    RawAnimation.begin().thenPlayAndHold("animation.lindver.phase4_materialize")):software.bernie.geckolib.animation.PlayState.STOP;
        }){
            @Override protected double adjustTick(double tick){
                double local=super.adjustTick(tick);
                return getAnimationState()==software.bernie.geckolib.animation.AnimationController.State.RUNNING?getMaterializationTicks((float)materializationPartial):local;
            }
        });
        // Last writer for wing channels while flying. Cinematics and parry retain their authored pose.
        controllers.add(new AnimationController<>(this, "lindver_flight_wings", LindverWingFlightRules.POSE_BLEND_TICKS, state -> {
            int mode = getWingFlightMode().ordinal();
            authoredActionRendering = action.isPlayingTriggeredAnimation();
            wingParryRendering = authoredActionRendering && action.getCurrentRawAnimation() == WING_PARRY;
            flightWingsRendering = mode != 0 && !isDeadOrDying() && !isSummoning() && !isLinkedMaterializing()
                    && !isPhaseFourFarewell() && getUltimateLaserPhase() == 0
                    && !wingParryRendering;
            if (!flightWingsRendering) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(WING_FLIGHT_ANIMATIONS[mode]);
        }).setAnimationSpeedHandler(state -> 1.0D));
    }

    private AnimationController<LindverEntity> flightPoseController(
            String name, int blend, RawAnimation steady, AnimationController.AnimationStateHandler<LindverEntity> handler) {
        return new AnimationController<LindverEntity>(this, name, blend, handler) {
            private float partial;

            @Override
            public void process(GeoModel<LindverEntity> model, AnimationState<LindverEntity> state,
                                Map<String, GeoBone> bones, Map<String, BoneSnapshot> snapshots,
                                double seekTime, boolean crashOnMissingBone) {
                partial = (float) state.getPartialTick();
                super.process(model, state, bones, snapshots, seekTime, crashOnMissingBone);
            }

            @Override
            protected double adjustTick(double tick) {
                double local = super.adjustTick(tick);
                var clip = getCurrentAnimation();
                if (clip != null && getAnimationState() == AnimationController.State.RUNNING) {
                    var raw = getCurrentRawAnimation();
                    if (raw == steady) return secondaryMotion.flightPhase(partial) * clip.animation().length();
                    if (raw == LATE_POSES[LindverLateSkillRules.BARRAGE_HOVER])
                        return latePoseAge(partial) * getAccelerationMultiplier() % clip.animation().length();
                    if (raw == LATE_POSES[LindverLateSkillRules.AERIAL_SHOT]
                            || raw == LATE_POSES[LindverLateSkillRules.IMPALE_HOLD])
                        return latePoseAge(partial) % clip.animation().length();
                    if (steady == FLY && (raw == WALK || raw == RUN))
                        return secondaryMotion.gaitPhase(partial) * clip.animation().length();
                }
                return local;
            }
        };
    }

    private static final EntityDataAccessor<Long> DATA_EARLY_POSE_START =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_LATE_POSE_START =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.LONG);

    public double earlyPoseAge(float partial) {
        return Math.max(0, com.bich.shenron.temporal.TemporalEntityTime.time(this)
                - entityData.get(DATA_EARLY_POSE_START) + partial);
    }

    public double latePoseAge(float partial) {
        return Math.max(0, com.bich.shenron.temporal.TemporalEntityTime.time(this)
                - entityData.get(DATA_LATE_POSE_START) + partial);
    }

    /** Synced explicitly; client-side persistent NBT is not the server action clock. */
    public int getEarlySkillPose() {
        return this.entityData.get(DATA_EARLY_SKILL_POSE);
    }

    public float getAirSlashTime(float partialTick) {
        if (!level().isClientSide) return entityData.get(DATA_AIR_SLASH_TIME);
        float elapsed = tickCount > airSlashTimeReceivedTick + 1 ? clientAirSlashTime
                : Mth.lerp(partialTick, previousAirSlashTime, clientAirSlashTime);
        return airSlashReleaseReceived ? Math.max(elapsed, (float) LindverAirSlashSystem.RELEASE_TICK) : elapsed;
    }

    public void onAirSlashReleaseReceived() {
        if (level().isClientSide && getEarlySkillPose() == LindverEarlySkillRules.POSE_AIR_SLASH)
            airSlashReleaseReceived = true;
    }

    public float getVisualAirSlashYaw(float partialTick) {
        return tickCount > airSlashYawReceivedTick + 1 ? clientAirSlashYaw
                : Mth.rotLerp(partialTick, previousAirSlashYaw, clientAirSlashYaw);
    }

    public void setAirSlashPose(double elapsed, float yaw) {
        if (!level().isClientSide) {
            entityData.set(DATA_AIR_SLASH_TIME, (float) elapsed);
            entityData.set(DATA_AIR_SLASH_YAW, yaw);
        }
    }

    public void setEarlySkillPose(int pose) {
        int next = Mth.clamp(pose, LindverEarlySkillRules.POSE_NONE, LindverEarlySkillRules.POSE_SHADOW_CHAIN);
        if (!level().isClientSide && getEarlySkillPose() != next) {
            entityData.set(DATA_EARLY_POSE_START, com.bich.shenron.temporal.TemporalEntityTime.time(this));
            entityData.set(DATA_EARLY_SKILL_POSE, next);
        }
    }

    public int getLateSkillPose() { return this.entityData.get(DATA_LATE_SKILL_POSE); }
    public void setLateSkillPose(int pose) {
        int next = Mth.clamp(pose, 0, LATE_POSES.length - 1);
        if (!level().isClientSide && getLateSkillPose() != next) {
            entityData.set(DATA_LATE_POSE_START, com.bich.shenron.temporal.TemporalEntityTime.time(this));
            entityData.set(DATA_LATE_SKILL_POSE, next);
        }
    }

    public float getVisualClawScale(float partialTick) {
        return Mth.lerp(partialTick, previousClawScale, visualClawScale);
    }

    public int getMidSkillPose() { return this.entityData.get(DATA_MID_SKILL_POSE); }

    public void setMidSkillPose(int pose) {
        if (!level().isClientSide)
            this.entityData.set(DATA_MID_SKILL_POSE, Mth.clamp(pose, 0, MID_POSES.length - 1));
    }

    /** Server-selected strike; the client never selects a gameplay action. */
    public void animateSpearStrike() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_action", "spear_strike");
    }

    public void animateWingParry() {
        if (getUltimateLaserPhase() != 0) return;
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_action", "wing_parry");
    }

    public void animateImpale() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_action", "impale");
    }

    public int getClawStage() {
        return this.entityData.get(DATA_CLAW_STAGE);
    }

    public void setClawStage(int stage) {
        if (!this.level().isClientSide)
            this.entityData.set(DATA_CLAW_STAGE, Mth.clamp(stage, 0, 4));
    }

    public void animateClawStrike(int stage) {
        if (!this.level().isClientSide && this.isAlive()) {
            int safeStage = Mth.clamp(stage, 1, 4);
            this.triggerAnim("lindver_action", "claw_" + safeStage);
        }
    }

    public void setEnergyBarrageHover(boolean hovering) {
        if (!this.level().isClientSide
                && this.entityData.get(DATA_ENERGY_HOVER) != hovering)
            this.entityData.set(DATA_ENERGY_HOVER, hovering);
    }

    public void setCombatAnimationActive(boolean active) {
        if (!this.level().isClientSide
                && this.entityData.get(DATA_COMBAT_ANIMATING) != active)
            this.entityData.set(DATA_COMBAT_ANIMATING, active);
    }

    public boolean isCombatAnimationActive() {
        return this.entityData.get(DATA_COMBAT_ANIMATING);
    }

    private boolean isAirborneSkillActive() {
        return LindverAerialAssaultSystem.isActive(this)
                || LindverClawFrenzySystem.isActive(this)
                || LindverDiveSlamSystem.isActive(this)
                || LindverHomingBarrageSystem.isActive(this)
                || LindverSwordStormSystem.isActive(this);
    }

    /** Phase-4 materialization: visible, stationary and immune until fully formed. */
    public void beginSummoning(int ticks) {
        if (this.level().isClientSide) return;
        this.entityData.set(DATA_SUMMON_TICKS,
                Mth.clamp(ticks, 0, SUMMON_DURATION_TICKS));
        this.getNavigation().stop();
        this.setTarget(null);
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);
        this.setCombatAnimationActive(false);
    }

    public boolean isLinkedMaterializing(){return entityData.get(DATA_INVOCATION_LINKED)&&!isPhaseFiveShadow()&&!isPhaseFourFarewell();}
    public boolean usesShenronCombatVisuals() {
        return isPhaseFiveShadow() || isPhaseFiveUltimateShadow() || getInvocationOwnerUUID() != null;
    }

    public java.util.UUID getInvocationOwnerUUID(){return entityData.get(DATA_INVOCATION_OWNER).orElse(null);}
    public void publishInvocationOwner(ShenronBossEntity owner){
        entityData.set(DATA_INVOCATION_OWNER,java.util.Optional.of(owner.getUUID()));entityData.set(DATA_INVOCATION_OWNER_ID,owner.getId());
    }
    public ShenronBossEntity getInvocationOwner(){
        if(!level().isClientSide)return com.bich.shenron.combat.ShenronPhase4Controller.findOwner(this);
        Entity found=level().getEntity(entityData.get(DATA_INVOCATION_OWNER_ID));
        return found instanceof ShenronBossEntity owner&&owner.isPhase4()&&owner.getUUID().equals(getInvocationOwnerUUID())
                &&owner.getInvocationBody()==this?owner:null;
    }
    public float getMaterializationTicks(float partial){
        var owner=getInvocationOwner();
        if(owner!=null&&owner.getPhaseFourSummonTicks()>=140)return 40;
        return owner==null?Math.clamp(40-getSummonTicksRemaining(),0,40):Math.clamp(owner.getCinematicTicks(partial)-100,0,40);
    }
    public void beginLinkedMaterialization(ShenronBossEntity owner,int ticks){
        if(level().isClientSide)return;
        if(!isLinkedMaterializing()){materializationAnchor=position();materializationFacing=getYRot();materializationGravity=isNoGravity();}
        publishInvocationOwner(owner);entityData.set(DATA_INVOCATION_LINKED,true);beginSummoning(ticks);setNoGravity(true);
        syncMaterialization(owner);
        stopTriggeredAnim("lindver_action",null);
    }
    public void syncMaterialization(ShenronBossEntity owner){
        publishInvocationOwner(owner);entityData.set(DATA_SUMMON_TICKS,Math.clamp(140-owner.getPhaseFourSummonTicks(),1,40));
        // The owner's existing invocation clock pauses together with materialization.
        if (!level().isClientSide)
            setHealth(Math.max(1.0F, getMaxHealth() * Math.clamp(owner.getPhaseFourSummonTicks() / 140.0F, 0.0F, 1.0F)));
    }
    public void moveMaterializationAnchor(Vec3 at){materializationAnchor=at;setPos(at);}
    public void commitMaterialization(){
        if(level().isClientSide||!entityData.get(DATA_INVOCATION_LINKED))return;
        entityData.set(DATA_INVOCATION_LINKED,false);entityData.set(DATA_SUMMON_TICKS,0);
        setNoGravity(materializationGravity);materializationAnchor=null;refreshMovementOwnership();
    }
    private void holdMaterialization(){
        getNavigation().stop();setTarget(null);setDeltaMovement(Vec3.ZERO);fallDistance=0;setNoGravity(true);
        if(materializationAnchor==null){materializationAnchor=position();materializationFacing=getYRot();}
        setPos(materializationAnchor);setYRot(materializationFacing);setYHeadRot(materializationFacing);yBodyRot=materializationFacing;
    }

    public boolean isSummoning() {
        return this.entityData.get(DATA_SUMMON_TICKS) > 0||isLinkedMaterializing();
    }

    public int getSummonTicksRemaining() {
        return this.entityData.get(DATA_SUMMON_TICKS);
    }

    public float getSummonProgress(float partialTick) {
        if(isLinkedMaterializing())return getMaterializationTicks(partialTick)/40F;
        if (!isSummoning()) return 1.0F;
        float remaining = Math.max(0.0F, getSummonTicksRemaining() - partialTick);
        float progress = 1.0F - remaining / (float) SUMMON_DURATION_TICKS;
        return Mth.clamp(progress, 0.0F, 1.0F);
    }

    @Override
    public boolean doHurtTarget(Entity victim) {
        // Exactly one damage pipeline in LindverCombatController.
        return false;
    }

    @Override
    public void teleportTo(double x, double y, double z) {
        if (com.bich.shenron.world.altar.AltarEncounter.canTeleport(this, level(), new Vec3(x, y, z)))
            super.teleportTo(x, y, z);
    }


    /** +1% action speed per full 1% of this Lindver's own missing HP. */
    private int calculateMissingHealthPercent() {
        return com.bich.shenron.combat.LindverPassiveRules.missingHealthPercent(
                this.getHealth(), this.getMaxHealth());
    }

    /** Synced to clients: animation playback uses exactly the server HP tier. */
    public int getAccelerationPercent() {
        return this.entityData.get(DATA_ACCELERATION_PERCENT);
    }

    public double getAccelerationMultiplier() {
        return 1.0D + getAccelerationPercent() / 100.0D;
    }

    /** For later Lindver skills: time-based cooldowns scale without changing TPS. */
    public int accelerateCooldownTicks(int normalTicks) {
        return Math.max(1, (int) Math.ceil(normalTicks / getAccelerationMultiplier()));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TEMPORAL_OFFSET,0L);
        super.defineSynchedData(builder);
        builder.define(DATA_RAGE_VISUAL, false);
        builder.define(DATA_POWER_AURA, new CompoundTag());
        builder.define(DATA_PHASE5_SHADOW, false);
        builder.define(DATA_PHASE5_ULTIMATE_SHADOW, false);
        builder.define(DATA_PHANTOM_BORN, -1L);
        builder.define(DATA_BOSS_MAX_HEALTH, 0.0F);
        builder.define(DATA_ACCELERATION_PERCENT, 0);
        builder.define(DATA_COMBAT_ANIMATING, false);
        builder.define(DATA_CLAW_STAGE, 0);
        builder.define(DATA_ENERGY_HOVER, false);
        builder.define(DATA_SUMMON_TICKS, 0);
        builder.define(DATA_INVOCATION_LINKED,false);builder.define(DATA_INVOCATION_OWNER,java.util.Optional.empty());builder.define(DATA_INVOCATION_OWNER_ID,-1);
        builder.define(DATA_MOVEMENT_STATE, State.IDLE.ordinal());
        builder.define(DATA_SKILL_FLIGHT, false);
        builder.define(DATA_EARLY_SKILL_POSE, LindverEarlySkillRules.POSE_NONE);
        builder.define(DATA_EARLY_POSE_START, 0L);
        builder.define(DATA_LATE_POSE_START, 0L);
        builder.define(DATA_AIR_SLASH_TIME, 0.0F);
        builder.define(DATA_AIR_SLASH_YAW, 0.0F);
        builder.define(DATA_MID_SKILL_POSE, LindverMidSkillRules.NONE);
        builder.define(DATA_LATE_SKILL_POSE, LindverLateSkillRules.NONE);
        builder.define(DATA_LASER_PHASE, 0);
        builder.define(DATA_LASER_DIRECTION, new org.joml.Vector3f(0, 0, 1));
        builder.define(DATA_LASER_HEIGHT, 0.0F);
        builder.define(DATA_LASER_LENGTH, 0.0F);
        builder.define(DATA_LASER_START, 0L);
        builder.define(DATA_LASER_LOCKED, false);
        builder.define(DATA_WING_FLIGHT_MODE, LindverWingFlightRules.Mode.FOLDED.ordinal());
        builder.define(DATA_FAREWELL_TICKS, 0);
    }

    private static final EntityDataAccessor<Integer> DATA_FAREWELL_TICKS =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);

    private Vec3 farewellStart, farewellAnchor;

    /** Stable ritual origin even when Lindver dies while flying. */
    public Vec3 getFarewellAnchor() { resolveFarewellAnchor();return farewellAnchor == null ? this.position() : farewellAnchor; }
    private void resolveFarewellAnchor(){
        if(farewellStart==null&&isPhaseFourFarewell()&&level() instanceof ServerLevel level
                &&getPersistentData().hasUUID(com.bich.shenron.combat.ShenronPhase4Controller.OWNER_TAG)){
            Vec3 ground=com.bich.shenron.combat.ShenronPhase4Controller.findGround(level,this,position());
            farewellStart=position();farewellAnchor=ground==null?farewellStart:ground;
        }
    }
    public Vec3 getFarewellStart(){return farewellStart==null?position():farewellStart;}
    public void synchronizeFarewellClock(int tick){if(!level().isClientSide&&isPhaseFourFarewell())entityData.set(DATA_FAREWELL_TICKS,Math.clamp(tick,0,60));}

    public int getFarewellTicks() { return this.entityData.get(DATA_FAREWELL_TICKS); }

    public boolean isPhaseFourFarewell() {
        return this.isDeadOrDying() && this.getBossMaximumHealth() > 0.0F;
    }

    @Override
    protected void tickDeath() {
        if(!level().isClientSide&&entityData.get(DATA_INVOCATION_LINKED)){
            entityData.set(DATA_INVOCATION_LINKED,false);entityData.set(DATA_SUMMON_TICKS,0);materializationAnchor=null;
        }
        if (!isPhaseFourFarewell()) {
            super.tickDeath();
            return;
        }
        this.setDeltaMovement(Vec3.ZERO);
        this.getNavigation().stop();
        this.setNoGravity(true);
        this.fallDistance = 0.0F;
        // Prevent super.tick's movement/body rotation from changing the farewell pose.
        this.setNoAi(true);
        if (!this.level().isClientSide && this.level() instanceof ServerLevel level) {
            int tick = getFarewellTicks();
            resolveFarewellAnchor();
            if (this.getPersistentData().hasUUID(com.bich.shenron.combat.ShenronPhase4Controller.OWNER_TAG)
                    && level.getEntity(this.getPersistentData().getUUID(
                            com.bich.shenron.combat.ShenronPhase4Controller.OWNER_TAG))
                            instanceof ShenronBossEntity owner && owner.isPhase5()) {
                // Reconcile a body chunk loaded after the owner's ritual already advanced.
                tick = owner.isPhaseFiveAwakening()?owner.getPhaseFiveAwakeningTicks():60;
            }else tick = Math.min(60, tick + 1);
            this.entityData.set(DATA_FAREWELL_TICKS, tick);
            if (farewellStart != null && farewellAnchor != null) {
                Vec3 at = farewellStart.lerp(farewellAnchor,
                        com.bich.shenron.combat.ShenronPhase5Rules.between(tick, 0, 24));
                this.setPos(at.x, at.y, at.z);
            }
            this.deathTime = tick;
            // Invoke vanilla once for its normal experience/removal, never duplicate rewards.
            if (tick >= 60) {
                this.deathTime = 19;
                super.tickDeath();
            }
        } else {
            // Vanilla's local timer is not the cinematic clock (late-tracking clients differ).
            this.deathTime = Math.max(1, getFarewellTicks());
        }
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            // Reconcile before any native movement/AI callback, including a legacy body loaded first.
            if(getPersistentData().hasUUID(com.bich.shenron.combat.ShenronPhase4Controller.OWNER_TAG)&&!isPhaseFiveShadow()){
                var owner=com.bich.shenron.combat.ShenronPhase4Controller.findOwner(this);
                if(owner!=null&&owner.isPhaseFourSummoning()){
                    if(!isLinkedMaterializing())beginLinkedMaterialization(owner,140-owner.getPhaseFourSummonTicks());
                    syncMaterialization(owner);
                }else if(owner!=null&&owner.isInvisible()&&owner.getPhaseFourSummonTicks()>=140&&isLinkedMaterializing())owner.commitInvocationBody(this);
            }
            refreshMovementOwnership();
            refreshAcceleration();
            if (shieldRegenTicks > 0 && --shieldRegenTicks == 0 && isPhaseFourBoss())
                bossShield = PHASE_FOUR_SHIELD;
            if (isSummoning()) {
                this.getNavigation().stop();
                this.setTarget(null);
                this.setDeltaMovement(0.0D, 0.0D, 0.0D);
                this.fallDistance = 0.0F;
                int remaining=Math.max(0,getSummonTicksRemaining()-1);
                if(isLinkedMaterializing()){
                    var owner=com.bich.shenron.combat.ShenronPhase4Controller.findOwner(this);
                    if(owner!=null){publishInvocationOwner(owner);
                        remaining=Math.clamp(140-owner.getPhaseFourSummonTicks(),1,40);}
                    else remaining=Math.max(1,getSummonTicksRemaining());
                    holdMaterialization();
                }
                this.entityData.set(DATA_SUMMON_TICKS,remaining);
            }
        }
        if (isDeadOrDying() && deathTime <= 1) {
            this.stopTriggeredAnim("lindver_action", null);
        }
        super.tick();
        if(!level().isClientSide&&isLinkedMaterializing())holdMaterialization();
        if (level().isClientSide && getUltimateLaserPhase() != 0) {
            Vec3 direction = getVisualUltimateLaserDirection(1.0F);
            float aimYaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            setYRot(aimYaw); setYBodyRot(aimYaw); setYHeadRot(aimYaw);
            setXRot((float) -Math.toDegrees(Math.asin(Mth.clamp(direction.y, -1.0D, 1.0D))));
        }
        if (level().isClientSide) {
            previousClawScale = visualClawScale;
            float targetScale = isDeadOrDying() || getClawStage() == 0 ? 1.0F
                    : getClawStage() == 4 ? 2.05F : 1.8F;
            visualClawScale = Mth.approach(visualClawScale, targetScale, 0.35F);
            if (isDeadOrDying()) previousClawScale = visualClawScale = 1.0F;
        }
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (isSummoning() && !source.is(DamageTypes.GENERIC_KILL)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putLong("ShenronTemporalClockOffset",temporalOffset());
        tag.putBoolean("ShenronVoidP5LindverShadow", isPhaseFiveShadow());
        tag.putBoolean("ShenronVoidP5LindverUltimateShadow", isPhaseFiveUltimateShadow());
        tag.putInt("ShenronVoidLindverSummonTicks", getSummonTicksRemaining());
        tag.putBoolean("InvocationLinked",entityData.get(DATA_INVOCATION_LINKED));tag.putBoolean("InvocationGravity",materializationGravity);
        if(materializationAnchor!=null){tag.putDouble("InvocationLX",materializationAnchor.x);tag.putDouble("InvocationLY",materializationAnchor.y);tag.putDouble("InvocationLZ",materializationAnchor.z);tag.putFloat("InvocationFacing",materializationFacing);}
        tag.putInt("ShenronVoidLindverFarewellTicks", getFarewellTicks());
        if (farewellStart != null && farewellAnchor != null) {
            tag.putDouble("ShenronFarewellStartX", farewellStart.x);
            tag.putDouble("ShenronFarewellStartY", farewellStart.y);
            tag.putDouble("ShenronFarewellStartZ", farewellStart.z);
            tag.putDouble("ShenronFarewellAnchorX", farewellAnchor.x);
            tag.putDouble("ShenronFarewellAnchorY", farewellAnchor.y);
            tag.putDouble("ShenronFarewellAnchorZ", farewellAnchor.z);
        }
        tag.putFloat("ShenronVoidLindverBossMaxHealth", getBossMaximumHealth());
        tag.putFloat("ShenronVoidLindverBossShield", bossShield);
        tag.putInt("ShenronVoidLindverShieldRegen", shieldRegenTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        // Restore the HP ceiling before vanilla reads/clamps the saved health.
        float maximum = tag.contains("ShenronVoidLindverBossMaxHealth")
                ? tag.getFloat("ShenronVoidLindverBossMaxHealth")
                : tag.getFloat("ShenronVoidLindverLinkedMaxHealth");
        setBossMaximumHealth(maximum);
        phaseFourOwner = null;
        super.readAdditionalSaveData(tag);
        temporalOffset(Math.max(0,tag.getLong("ShenronTemporalClockOffset")));
        this.entityData.set(DATA_PHASE5_SHADOW, tag.getBoolean("ShenronVoidP5LindverShadow"));
        this.entityData.set(DATA_PHASE5_ULTIMATE_SHADOW, tag.getBoolean("ShenronVoidP5LindverUltimateShadow"));
        this.entityData.set(DATA_FAREWELL_TICKS, Mth.clamp(
                tag.getInt("ShenronVoidLindverFarewellTicks"), 0, 59));
        if (tag.contains("ShenronFarewellStartX")) {
            farewellStart = new Vec3(tag.getDouble("ShenronFarewellStartX"),
                    tag.getDouble("ShenronFarewellStartY"), tag.getDouble("ShenronFarewellStartZ"));
            farewellAnchor = new Vec3(tag.getDouble("ShenronFarewellAnchorX"),
                    tag.getDouble("ShenronFarewellAnchorY"), tag.getDouble("ShenronFarewellAnchorZ"));
        } else { farewellStart = null; farewellAnchor = null; }
        if (isPhaseFourFarewell()) this.deathTime = Math.max(1, getFarewellTicks());
        float savedShield = tag.getFloat("ShenronVoidLindverBossShield");
        bossShield = Float.isFinite(savedShield) ? Mth.clamp(savedShield, 0.0F, getBossMaxShield()) : 0.0F;
        shieldRegenTicks = Mth.clamp(tag.getInt("ShenronVoidLindverShieldRegen"), 0,
                com.bich.shenron.combat.ShenronShieldSystem.REGEN_DELAY_TICKS);
        this.entityData.set(DATA_SUMMON_TICKS, Mth.clamp(
                tag.getInt("ShenronVoidLindverSummonTicks"),
                0, SUMMON_DURATION_TICKS));
        boolean linked=tag.getBoolean("InvocationLinked")||getSummonTicksRemaining()>0&&getPersistentData().hasUUID(com.bich.shenron.combat.ShenronPhase4Controller.OWNER_TAG);
        entityData.set(DATA_INVOCATION_LINKED,linked);materializationGravity=tag.getBoolean("InvocationGravity");
        materializationAnchor=tag.contains("InvocationLX")?new Vec3(tag.getDouble("InvocationLX"),tag.getDouble("InvocationLY"),tag.getDouble("InvocationLZ")):null;
        materializationFacing=tag.getFloat("InvocationFacing");
    }

    private void refreshAcceleration() {
        int tier = calculateMissingHealthPercent();
        if (tier != getAccelerationPercent()) {
            this.entityData.set(DATA_ACCELERATION_PERCENT, tier);
        }
        double bonus = tier * 0.01D;
        updateAccelerationModifier(Attributes.MOVEMENT_SPEED, bonus);
        updateAccelerationModifier(Attributes.FLYING_SPEED, bonus);
        updateAccelerationModifier(Attributes.ATTACK_SPEED, bonus);
    }

    private void updateAccelerationModifier(Holder<Attribute> type, double bonus) {
        AttributeInstance attribute = this.getAttribute(type);
        if (attribute == null) return;
        AttributeModifier old = attribute.getModifier(ACCELERATION_ID);
        if (old != null && Math.abs(old.amount() - bonus) < 1.0E-7D) return;
        if (old != null) attribute.removeModifier(ACCELERATION_ID);
        if (bonus > 0.0D) {
            attribute.addTransientModifier(new AttributeModifier(ACCELERATION_ID, bonus,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geckoCache;
    }
}
