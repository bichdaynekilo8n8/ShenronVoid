package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronPhase4Controller;
import com.bich.shenron.combat.LindverCombatController;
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
 * Dedicated flying Lindver boss. No inherited vibration brain, digging,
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

    private final AnimatableInstanceCache geckoCache = GeckoLibUtil.createInstanceCache(this);

    public LindverEntity(
            EntityType<? extends LindverEntity> type,
            Level level
    ) {
        super(type, level);

        // Normal combat uses Minecraft's ground movement controller.
        // Airborne skills temporarily control flight themselves.
        this.setNoGravity(false);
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

        return navigation;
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
            if (!this.onGround()) return state.setAndContinue(FLY);
            if (state.isMoving())
                return state.setAndContinue(this.getDeltaMovement().horizontalDistanceSqr() > 0.12D
                        ? RUN : WALK);
            return state.setAndContinue(IDLE);
        }).setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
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
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            // Old world saves may contain a vanilla NoGravity=false tag.
            // Restore normal gravity outside airborne skills.
            // Also repairs the persistent NoGravity state from older saves.
            if (!isAirborneSkillActive() && this.isNoGravity()) {
                this.setNoGravity(false);
            }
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
