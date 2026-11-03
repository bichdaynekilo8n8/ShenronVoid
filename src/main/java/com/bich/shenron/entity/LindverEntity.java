package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronPhase4Controller;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverMovementPolicy;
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
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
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
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Grounded spear fighter with skill-owned temporary flight. No inherited vibration brain, digging,
 * darkness pulse or sonic attack behavior is ever constructed.
 */
public final class LindverEntity extends Monster implements GeoEntity {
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
    private float visualClawScale = 1.0F;
    private float previousClawScale = 1.0F;
    private double visualGroundSpeed;
    private boolean runningAnimation;
    public static final int SUMMON_DURATION_TICKS = 40;
    private static final ResourceLocation ACCELERATION_ID =
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_evolution_acceleration");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lindver.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lindver.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.lindver.run");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.lindver.fly");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.lindver.spear_attack");
    private static final RawAnimation IMPALE = RawAnimation.begin().thenPlay("animation.lindver.impale");
    private static final RawAnimation WING_PARRY = RawAnimation.begin().thenPlay("animation.lindver.wing_parry");
    private static final RawAnimation CLAW_ONE = RawAnimation.begin().thenPlay("animation.lindver.claw_1");
    private static final RawAnimation CLAW_TWO = RawAnimation.begin().thenPlay("animation.lindver.claw_2");
    private static final RawAnimation CLAW_THREE = RawAnimation.begin().thenPlay("animation.lindver.claw_3");
    private static final RawAnimation CLAW_FOUR = RawAnimation.begin().thenPlay("animation.lindver.claw_4");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.lindver.death");

    // Server-only runtime handle. UUIDs remain authoritative and are saved normally.
    private ShenronBossEntity phaseFourOwner;

    public ShenronBossEntity getPhaseFourOwnerHandle() { return phaseFourOwner; }

    public void setPhaseFourOwnerHandle(ShenronBossEntity owner) {
        if (!level().isClientSide) phaseFourOwner = owner;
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
        return isAlive() && !isNoAi() && !isSummoning()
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
        if (!flight && !LindverShadowTrapSystem.isActive(this) && !LindverImpaleSystem.isRushing(this))
            setNoGravity(false);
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
        controllers.add(new AnimationController<>(this, "lindver_movement", 4, state -> {
            if (this.isDeadOrDying()) return state.setAndContinue(DEATH);
            // The sourced animation moves the whole YSM skeleton: suppress
            // idle and flight when the hit/combo clip owns those bones.
            if (this.entityData.get(DATA_COMBAT_ANIMATING))
                return software.bernie.geckolib.animation.PlayState.STOP;
            if (this.entityData.get(DATA_ENERGY_HOVER)) return state.setAndContinue(IDLE);
            if (this.entityData.get(DATA_SKILL_FLIGHT)) return state.setAndContinue(FLY);
            if (this.onGround() && visualGroundSpeed > 0.015D)
                return state.setAndContinue(runningAnimation ? RUN : WALK);
            return state.setAndContinue(IDLE);
        }).setAnimationSpeedHandler(state -> {
            if (this.entityData.get(DATA_SKILL_FLIGHT) || !this.onGround()
                    || visualGroundSpeed <= 0.015D) return getAccelerationMultiplier();
            // Actual displacement already includes the HP speed passive: do not multiply twice.
            double strideSpeed = (runningAnimation ? 0.30D : 0.18D) * this.getScale();
            return Mth.clamp(visualGroundSpeed / strideSpeed, 0.25D, 2.75D);
        }));
        controllers.add(new AnimationController<>(this, "lindver_early_skill", 0, state -> {
            int pose = getEarlySkillPose();
            if (pose == LindverEarlySkillRules.POSE_NONE || isDeadOrDying()) {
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
        }).setAnimationSpeedHandler(state ->
                getEarlySkillPose() == LindverEarlySkillRules.POSE_AIR_SLASH
                        || getEarlySkillPose() == LindverEarlySkillRules.POSE_SHADOW_CHAIN
                        ? getAccelerationMultiplier() : 1.0D));
        controllers.add(new AnimationController<>(this, "lindver_mid_skill", 0, state -> {
            int pose = getMidSkillPose();
            if (pose == LindverMidSkillRules.NONE || isDeadOrDying()) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(MID_POSES[pose]);
        }).setAnimationSpeedHandler(state -> getMidSkillPose() == LindverMidSkillRules.FALL_CHARGE
                || getMidSkillPose() == LindverMidSkillRules.FALL_RELEASE ? 1.0D : getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_late_skill", 0, state -> {
            int pose = getLateSkillPose();
            if (pose == 0 || isDeadOrDying()) {
                state.getController().forceAnimationReset();
                return software.bernie.geckolib.animation.PlayState.STOP;
            }
            return state.setAndContinue(LATE_POSES[pose]);
        }).setAnimationSpeedHandler(state -> getLateSkillPose() >= LindverLateSkillRules.AERIAL_ORBIT
                || getLateSkillPose() == LindverLateSkillRules.IMPALE_HOLD
                || getLateSkillPose() == LindverLateSkillRules.IMPALE_THROW ? 1.0D : getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_attack", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("spear_strike", ATTACK)
                .setAnimationSpeedHandler(state ->
                        LindverCombatController.getAttackAnimationSpeed(this)));
        controllers.add(new AnimationController<>(this, "lindver_impale", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("impale", IMPALE)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_parry", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("wing_parry", WING_PARRY)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_claw", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("claw_1", CLAW_ONE)
                .triggerableAnim("claw_2", CLAW_TWO)
                .triggerableAnim("claw_3", CLAW_THREE)
                .triggerableAnim("claw_4", CLAW_FOUR)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
    }

    /** Synced explicitly; client-side persistent NBT is not the server action clock. */
    public int getEarlySkillPose() {
        return this.entityData.get(DATA_EARLY_SKILL_POSE);
    }

    public void setEarlySkillPose(int pose) {
        if (!level().isClientSide)
            this.entityData.set(DATA_EARLY_SKILL_POSE,
                    Mth.clamp(pose, LindverEarlySkillRules.POSE_NONE, LindverEarlySkillRules.POSE_SHADOW_CHAIN));
    }

    public int getLateSkillPose() { return this.entityData.get(DATA_LATE_SKILL_POSE); }
    public void setLateSkillPose(int pose) {
        if (!level().isClientSide) this.entityData.set(DATA_LATE_SKILL_POSE, Mth.clamp(pose, 0, LATE_POSES.length - 1));
    }

    public float getVisualClawScale(float partialTick) {
        return Mth.lerp(partialTick, previousClawScale, visualClawScale);
    }

    public int getMidSkillPose() { return this.entityData.get(DATA_MID_SKILL_POSE); }

    public void setMidSkillPose(int pose) {
        if (!level().isClientSide)
            this.entityData.set(DATA_MID_SKILL_POSE, Mth.clamp(pose, 0, MID_POSES.length - 1));
    }

    /** Trigger exactly the hand-and-polearm animation supplied with the model. */
    public void animateSpearStrike() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_attack", "spear_strike");
    }

    public void animateWingParry() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_parry", "wing_parry");
    }

    public void animateImpale() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_impale", "impale");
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
            this.triggerAnim("lindver_claw", "claw_" + safeStage);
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

    public boolean isSummoning() {
        return this.entityData.get(DATA_SUMMON_TICKS) > 0;
    }

    public int getSummonTicksRemaining() {
        return this.entityData.get(DATA_SUMMON_TICKS);
    }

    public float getSummonProgress(float partialTick) {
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


    /**
     * +1% action speed per FULL 1% of HP missing. Linked Lindver uses the
     * invisible Shenron owner's HP, never its Shield; solo Lindver uses its own.
     */
    private int calculateMissingHealthPercent() {
        ShenronBossEntity owner = ShenronPhase4Controller.findOwner(this);
        float max = owner == null ? this.getMaxHealth() : owner.getMaxHealth();
        float hp = owner == null ? this.getHealth() : owner.getHealth();
        if (!Float.isFinite(max) || !Float.isFinite(hp) || max <= 0.0F) return 0;
        double missing = 100.0D * (1.0D - Mth.clamp(hp / max, 0.0F, 1.0F));
        return Mth.clamp((int) Math.floor(missing + 1.0E-6D), 0, 99);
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
        super.defineSynchedData(builder);
        builder.define(DATA_ACCELERATION_PERCENT, 0);
        builder.define(DATA_COMBAT_ANIMATING, false);
        builder.define(DATA_CLAW_STAGE, 0);
        builder.define(DATA_ENERGY_HOVER, false);
        builder.define(DATA_SUMMON_TICKS, 0);
        builder.define(DATA_MOVEMENT_STATE, State.IDLE.ordinal());
        builder.define(DATA_SKILL_FLIGHT, false);
        builder.define(DATA_EARLY_SKILL_POSE, LindverEarlySkillRules.POSE_NONE);
        builder.define(DATA_MID_SKILL_POSE, LindverMidSkillRules.NONE);
        builder.define(DATA_LATE_SKILL_POSE, LindverLateSkillRules.NONE);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            refreshMovementOwnership();
            refreshAcceleration();
            if (isSummoning()) {
                this.getNavigation().stop();
                this.setTarget(null);
                this.setDeltaMovement(0.0D, 0.0D, 0.0D);
                this.fallDistance = 0.0F;
                this.entityData.set(DATA_SUMMON_TICKS,
                        Math.max(0, getSummonTicksRemaining() - 1));
            }
        }
        super.tick();
        if (level().isClientSide) {
            previousClawScale = visualClawScale;
            float targetScale = isDeadOrDying() || getClawStage() == 0 ? 1.0F
                    : getClawStage() == 4 ? 2.05F : 1.8F;
            visualClawScale = Mth.approach(visualClawScale, targetScale, 0.35F);
            if (isDeadOrDying()) previousClawScale = visualClawScale = 1.0F;
            double dx = getX() - xo;
            double dz = getZ() - zo;
            double speed = Math.hypot(dx, dz);
            // Ignore teleports and airborne displacement; neither is a footstep.
            if (!onGround() || speed > 1.5D || isSummoning()
                    || isCombatAnimationActive() || this.entityData.get(DATA_SKILL_FLIGHT)) {
                visualGroundSpeed = 0.0D;
                runningAnimation = false;
            } else {
                visualGroundSpeed = speed < 0.004D ? 0.0D
                        : visualGroundSpeed * 0.45D + speed * 0.55D;
                runningAnimation = LindverMovementPolicy.useRunAnimation(
                        runningAnimation, visualGroundSpeed / getScale());
            }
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
        tag.putInt("ShenronVoidLindverSummonTicks", getSummonTicksRemaining());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.entityData.set(DATA_SUMMON_TICKS, Mth.clamp(
                tag.getInt("ShenronVoidLindverSummonTicks"),
                0, SUMMON_DURATION_TICKS));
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
