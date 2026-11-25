package com.bich.shenron.entity;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.combat.ShenronSwordCastSupport;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.combat.ShenronSwordEffects;
import com.bich.shenron.combat.ShenronPhase5GiantShadow;
import com.bich.shenron.combat.ShenronShadowRules;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Skill 20: fixed feet, native sword animation, one attributed cleave, then dissolve. */
public final class ShenronGiantShadowEntity extends Entity implements GeoEntity, com.bich.shenron.temporal.TemporalClockOwner {
    private static final EntityDataAccessor<Long> DATA_TEMPORAL_OFFSET=SynchedEntityData.defineId(
            ShenronGiantShadowEntity.class,EntityDataSerializers.LONG);
    @Override public long temporalOffset() { return entityData.get(DATA_TEMPORAL_OFFSET); }
    @Override public void temporalOffset(long value) { entityData.set(DATA_TEMPORAL_OFFSET,value); }

    private static final EntityDataAccessor<Long> BORN = SynchedEntityData.defineId(
            ShenronGiantShadowEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> FLOOR = SynchedEntityData.defineId(
            ShenronGiantShadowEntity.class, EntityDataSerializers.FLOAT);
    private ShenronSwordCastSupport.Contact contact;
    public float floorPixels() { return entityData.get(FLOOR); }
    private static final RawAnimation CLEAVE = RawAnimation.begin()
            .thenPlayAndHold("animation.shenron.giant_sword");
    private static final DustParticleOptions WARNING = new DustParticleOptions(new Vector3f(.62F, .34F, .96F), 2.0F);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private ShenronBossEntity caster;
    private LivingEntity victim;
    private Vec3 anchor = Vec3.ZERO;
    private Vec3 facing = new Vec3(0, 0, 1);
    private boolean impacted;
    private float animationPartial;

    public ShenronGiantShadowEntity(EntityType<? extends ShenronGiantShadowEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public void initialize(ShenronBossEntity owner, LivingEntity target) {
        caster = owner;
        victim = target;
        anchor = ShenronSwordCastSupport.groundedAnchor((ServerLevel)level(),owner.position());
        setPos(anchor.x, anchor.y, anchor.z);
        entityData.set(BORN, com.bich.shenron.temporal.TemporalEntityTime.time(this));
        aimAtTarget();
    }

    public boolean isOwnedBy(ShenronBossEntity owner) { return caster == owner; }
    public float elapsed(float partial) {
        return Math.max(0, com.bich.shenron.temporal.TemporalEntityTime.time(this) - entityData.get(BORN)) + partial;
    }
    public float opacity(float partial) { return ShenronShadowRules.opacity(elapsed(partial)); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TEMPORAL_OFFSET,0L); builder.define(BORN, 0L); builder.define(FLOOR,0F); }

    private void aimAtTarget() {
        Vec3 delta = victim.position().add(victim.getDeltaMovement().scale(2.0D)).subtract(anchor);
        Vec3 horizontal = new Vec3(delta.x, 0, delta.z);
        if (horizontal.lengthSqr() > .0001D) facing = horizontal.normalize();
        float wanted=(float)Math.toDegrees(Math.atan2(-facing.x,facing.z));
        float yaw=tickCount==0?wanted:net.minecraft.util.Mth.approachDegrees(getYRot(),wanted,6);
        setYRot(yaw);
        double a=Math.toRadians(yaw);facing=new Vec3(-Math.sin(a),0,Math.cos(a));
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel level)) return;
        if (caster == null || caster.isRemoved() || !caster.isAlive() || caster.level() != level
                || !caster.canUseFullPhase5Skills() || caster.isAwakening()
                || caster.isDeathCharging() || caster.isDeathCinematic() || caster.isDeathLanding()
                || !ShenronPhase5GiantShadow.ownsActive(caster, this)) {
            dissolve(); return;
        }
        int age = (int) elapsed(0);
        if (age < ShenronShadowRules.IMPACT_TICK && !caster.isValidCombatTarget(victim)) {
            dissolve(); return;
        }
        setPos(anchor.x, anchor.y, anchor.z);
        // Last tracking update is the lock frame. No turning during the downstroke.
        if (age <= ShenronShadowRules.LOCK_TICK) aimAtTarget();
        if (contact == null || age <= ShenronSwordRules.LOCK) {
            contact=ShenronSwordCastSupport.contact(level,anchor,facing,ShenronShadowRules.GIANT_SCALE);
            entityData.set(FLOOR,(float)contact.floorPixels());
        }
        if(age<ShenronSwordRules.IMPACT) ShenronSwordEffects.charge(level,anchor,facing,
                ShenronShadowRules.GIANT_SCALE,age,floorPixels(),ShenronShadowRules.MULTIPLIER);
        if(!impacted && age>=ShenronSwordRules.IMPACT) {
            impacted=true;
            ArenaResonance.impact(caster, ArenaResonanceProfile.GIANT_SHADOW, contact.point());
            ShenronSwordCastSupport.impact(level,caster,anchor,facing,ShenronShadowRules.MULTIPLIER);
            ShenronSwordEffects.impact(level,anchor,facing,ShenronShadowRules.GIANT_SCALE,
                    ShenronShadowRules.MULTIPLIER,contact);
        }
        if(age>=ShenronSwordRules.IMPACT) ShenronSwordEffects.dissolve(level,anchor,facing,
                ShenronShadowRules.GIANT_SCALE,age,floorPixels());
        if(age>=ShenronShadowRules.END_TICK)dissolve();
    }

    private void dissolve() {
        if (caster != null) ShenronPhase5GiantShadow.release(caster, this);
        discard();
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 512.0D * 512.0D; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<ShenronGiantShadowEntity>(this, "giant_shadow_cleave", 0, state -> {
            animationPartial = state.getPartialTick();
            return state.setAndContinue(CLEAVE);
        }) {
            @Override
            protected double adjustTick(double tick) {
                double local = super.adjustTick(tick);
                // A client entering tracking range mid-cast must see the current
                // downstroke, rather than restarting a ten-second charge.
                return getAnimationState() == State.RUNNING
                        ? ShenronGiantShadowEntity.this.elapsed(animationPartial) : local;
            }
        });
    }
}
