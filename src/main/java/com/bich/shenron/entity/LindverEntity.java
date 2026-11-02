package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronPhase4Controller;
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
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Lindver keeps the existing Warden-based Phase 4 combat logic, but has its own
 * entity type, GeckoLib skeleton and renderer. Ordinary Wardens are untouched.
 */
public final class LindverEntity extends Warden implements GeoEntity {
    private static final EntityDataAccessor<Integer> DATA_ACCELERATION_PERCENT =
            SynchedEntityData.defineId(LindverEntity.class, EntityDataSerializers.INT);
    private static final ResourceLocation ACCELERATION_ID =
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_evolution_acceleration");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.lindver.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.lindver.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.lindver.run");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.lindver.fly");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.lindver.spear_attack");
    private static final RawAnimation WING_PARRY = RawAnimation.begin().thenPlay("animation.lindver.wing_parry");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("animation.lindver.death");

    private final AnimatableInstanceCache geckoCache = GeckoLibUtil.createInstanceCache(this);

    public LindverEntity(EntityType<? extends LindverEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "lindver_movement", 4, state -> {
            if (this.isDeadOrDying()) return state.setAndContinue(DEATH);
            if (!this.onGround() && this.getDeltaMovement().y > -0.35D)
                return state.setAndContinue(FLY);
            if (state.isMoving())
                return state.setAndContinue(this.getDeltaMovement().horizontalDistanceSqr() > 0.12D
                        ? RUN : WALK);
            return state.setAndContinue(IDLE);
        }).setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_attack", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("spear_strike", ATTACK)
                .setAnimationSpeedHandler(state -> getAccelerationMultiplier()));
        controllers.add(new AnimationController<>(this, "lindver_parry", 0,
                state -> software.bernie.geckolib.animation.PlayState.STOP)
                .triggerableAnim("wing_parry", WING_PARRY)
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

    @Override
    public boolean doHurtTarget(Entity victim) {
        // Lindver spear AI owns hit timing, avoiding a second Warden melee hit.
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
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) refreshAcceleration();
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
