package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronPhase4Controller;
import com.bich.shenron.combat.LindverSwordStormSystem;
import com.bich.shenron.combat.LindverDiveSlamSystem;
import com.bich.shenron.combat.LindverClawFrenzySystem;
import com.bich.shenron.combat.LindverHomingBarrageSystem;
import net.minecraft.core.Holder;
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
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Dedicated ground-based Lindver boss. No inherited vibration brain, digging,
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

    public LindverEntity(EntityType<? extends LindverEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.32D)
                // Retain flying-speed scaling for any flight mechanic enabled
                // later; Lindver's current ordinary movement is ground-based.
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
        GroundPathNavigation path = new GroundPathNavigation(this, level);
        path.setCanOpenDoors(false);
        return path;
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
            // locomotion when the hit/combo clip owns those bones.
            if (this.entityData.get(DATA_COMBAT_ANIMATING))
                return software.bernie.geckolib.animation.PlayState.STOP;
            // Skill 10 pauses the whole boss upright in midair while shooting.
            if (this.entityData.get(DATA_ENERGY_HOVER))
                return state.setAndContinue(IDLE);
            if (!this.onGround()) return state.setAndContinue(FLY);
            if (state.isMoving())
                return state.setAndContinue(this.getDeltaMovement().horizontalDistanceSqr() > 0.12D
                        ? RUN : WALK);
            return state.setAndContinue(IDLE);
        }).setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_attack", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("spear_strike", ATTACK)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_impale", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("impale", IMPALE)
                .setAnimationSpeedHandler(state -> 1.0D));
        controllers.add(new AnimationController<>(this, "lindver_parry", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("wing_parry", WING_PARRY)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        // These four clips only animate the left claw and supporting torso.
        // The ordinary movement controller remains active during the combo.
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

    /** A dedicated thrust/hold/throw polearm animation; no Warden logic. */
    public void animateImpale() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_impale", "impale");
    }

    public void animateWingParry() {
        if (!this.level().isClientSide && this.isAlive())
            this.triggerAnim("lindver_parry", "wing_parry");
    }

    /** Client-synchronized enlarged left claw; 0 = normal model. */
    public int getClawStage() {
        return this.entityData.get(DATA_CLAW_STAGE);
    }

    public void setClawStage(int stage) {
        if (!this.level().isClientSide) {
            int safe = Mth.clamp(stage, 0, 4);
            if (this.entityData.get(DATA_CLAW_STAGE) != safe)
                this.entityData.set(DATA_CLAW_STAGE, safe);
        }
    }

    public void animateClawStrike(int stage) {
        if (this.level().isClientSide || !this.isAlive()) return;
        switch (stage) {
            case 1 -> this.triggerAnim("lindver_claw", "claw_1");
            case 2 -> this.triggerAnim("lindver_claw", "claw_2");
            case 3 -> this.triggerAnim("lindver_claw", "claw_3");
            case 4 -> this.triggerAnim("lindver_claw", "claw_4");
            default -> { }
        }
    }

    public void setCombatAnimationActive(boolean active) {
        if (!this.level().isClientSide
                && this.entityData.get(DATA_COMBAT_ANIMATING) != active)
            this.entityData.set(DATA_COMBAT_ANIMATING, active);
    }

    public boolean isCombatAnimationActive() {
        return this.entityData.get(DATA_COMBAT_ANIMATING);
    }

    /** Synchronized standing pose for the five hovering projectile volleys. */
    public void setEnergyBarrageHover(boolean hovering) {
        if (!this.level().isClientSide
                && this.entityData.get(DATA_ENERGY_HOVER) != hovering)
            this.entityData.set(DATA_ENERGY_HOVER, hovering);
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
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            // Only committed movement skills may temporarily cancel gravity.
            if (this.isNoGravity() && !LindverSwordStormSystem.isActive(this)
                    && !LindverDiveSlamSystem.isActive(this)
                    && !LindverClawFrenzySystem.isActive(this)
                    && !LindverHomingBarrageSystem.isActive(this))
                this.setNoGravity(false);
            refreshAcceleration();
        }
        super.tick();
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
