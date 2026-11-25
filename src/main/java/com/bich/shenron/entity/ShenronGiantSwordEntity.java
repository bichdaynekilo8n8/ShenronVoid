package com.bich.shenron.entity;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.combat.EarthshatterRiders;
import com.bich.shenron.combat.EarthshatterSurface;
import com.bich.shenron.combat.EarthshatterWave;
import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.ShenronSwordCastSupport;
import com.bich.shenron.combat.ShenronSwordEffects;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Authoritative cast clock/contact; the sole mesh is attached to the real hand grip. */
public final class ShenronGiantSwordEntity extends Entity implements GeoEntity {
    public static final int CAST_TICKS=200, SWING_TICKS=20, AFTERMATH_TICKS=32;
    public static final double MODEL_BLADE_LENGTH=ShenronSwordRules.REACH_PIXELS/16;
    private static final EntityDataAccessor<Integer> CASTER=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> CAST_TIME=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> CAST_AGE=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> BORN=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> YAW=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FLOOR=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CANCELED_AT=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> CANCEL_BORN=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> IMPACTED=SynchedEntityData.defineId(ShenronGiantSwordEntity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> GROUND_IMPACT = SynchedEntityData.defineId(
            ShenronGiantSwordEntity.class, EntityDataSerializers.COMPOUND_TAG);
    public record GroundImpact(Vec3 point, long tick, int phase) { }
    private final AnimatableInstanceCache cache=GeckoLibUtil.createInstanceCache(this);
    private ShenronBossEntity caster;
    private Vec3 initial=Vec3.ZERO,anchor=Vec3.ZERO,forward=new Vec3(0,0,1);
    private boolean originalGravity,restored;
    private long advancedAt=Long.MIN_VALUE;
    private ShenronSwordCastSupport.Contact contact;
    private EarthshatterSurface earthshatterSurface;
    public ShenronGiantSwordEntity(EntityType<? extends ShenronGiantSwordEntity> type,Level level) {
        super(type,level);noPhysics=true;setNoGravity(true);
    }
    public static ShenronGiantSwordEntity summon(ServerLevel level,ShenronBossEntity caster,Vec3 direction) {
        ShenronGiantSwordEntity sword=ModEntities.GIANT_SWORD.get().create(level);
        if(sword==null)return null;
        sword.caster=caster;sword.initial=caster.position();
        sword.anchor=ShenronSwordCastSupport.groundedAnchor(level,sword.initial);
        sword.originalGravity=caster.isNoGravity();
        sword.entityData.set(CAST_TIME,level.getGameTime());
        sword.entityData.set(CASTER,caster.getId());sword.entityData.set(BORN,(long)caster.tickCount);
        sword.face(direction,false);sword.setPos(caster.getX(),caster.getY()+1.3,caster.getZ());
        if(!level.addFreshEntity(AltarEncounter.inherit(caster, sword)))return null;
        caster.setNoGravity(true);
        return sword;
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(CASTER,-1);b.define(BORN,0L);b.define(CAST_AGE,0);b.define(CAST_TIME,0L);b.define(YAW,0F);b.define(FLOOR,0F);
        b.define(CANCELED_AT,-1F);b.define(CANCEL_BORN,0L);b.define(IMPACTED,false);
        b.define(GROUND_IMPACT, new CompoundTag());
    }
    public static ShenronGiantSwordEntity findFor(ShenronBossEntity owner) {
        ShenronGiantSwordEntity dissolving = null;
        for(var sword:owner.level().getEntitiesOfClass(ShenronGiantSwordEntity.class,owner.getBoundingBox().inflate(5),
                s->!s.isRemoved()&&s.getCasterId()==owner.getId())) {
            if (!sword.canceled()) return sword;
            dissolving = sword;
        }
        return dissolving;
    }
    public float elapsed(float partial) {
        Entity owner = level().getEntity(getCasterId());
        if (owner == null) return 0;
        float rate = owner instanceof ShenronBossEntity boss
                && com.bich.shenron.temporal.TemporalDominion.active(boss) ? 3 : 1;
        if (!level().isClientSide) return Math.max(0, owner.tickCount - entityData.get(BORN)) + partial * rate;
        long sampleTime=entityData.get(CAST_TIME);
        long prediction=sampleTime==0?0:Math.max(0,level().getGameTime()-sampleTime);
        return entityData.get(CAST_AGE) + (prediction + partial) * rate;
    }
    public float poseTime(float partial) { return canceled()?entityData.get(CANCELED_AT):elapsed(partial); }
    public float floorPixels() { return entityData.get(FLOOR); }
    public boolean canceled() { return entityData.get(CANCELED_AT)>=0; }
    private float cancelAge(float partial) { return Math.max(0,level().getGameTime()-entityData.get(CANCEL_BORN))+partial; }
    public float poseWeight(float partial) { return canceled()?(float)(1-ShenronSwordRules.between(cancelAge(partial),0,16)):1; }
    public float opacity(float partial) { return canceled()?(float)(1-ShenronSwordRules.between(cancelAge(partial),0,12)):(float)ShenronSwordRules.opacity(elapsed(partial)); }
    public int getCasterId() { return entityData.get(CASTER); }
    public int getCastElapsed() { return (int)Math.min(CAST_TICKS,poseTime(0)); }
    public float getFacingYaw() { return entityData.get(YAW); }
    public boolean isLocked() { return poseTime(0)>=ShenronSwordRules.LOCK; }
    public boolean isImpacted() { return entityData.get(IMPACTED); }
    public GroundImpact groundImpact() {
        var data = entityData.get(GROUND_IMPACT);
        return data.isEmpty() ? null : new GroundImpact(
                new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z")),
                data.getLong("Tick"), data.getInt("Phase"));
    }

    public double earthshatterAge(GroundImpact impact, float partial) {
        // The sword lifetime can advance faster in Temporal Dominion.
        return Math.max(level().getGameTime() - impact.tick() + partial, elapsed(partial) - ShenronSwordRules.IMPACT);
    }

    public ShenronBossEntity earthshatterOwner(GroundImpact impact) {
        if (impact == null || isRemoved() || earthshatterAge(impact, 0) > EarthshatterWave.DURATION
                || !level().hasChunkAt(BlockPos.containing(impact.point()))) return null;
        return level().getEntity(getCasterId()) instanceof ShenronBossEntity boss
                && boss.isAlive() && !boss.isCombatSuppressed() && boss.getCombatPhase() == impact.phase() ? boss : null;
    }

    public EarthshatterSurface earthshatterSurface(GroundImpact impact, ShenronBossEntity owner) {
        if (earthshatterSurface == null) earthshatterSurface = EarthshatterSurface.capture(level(), impact.point(),
                pos -> AltarEncounter.affectsAt(owner, level(), pos.getX() + .5, pos.getY(), pos.getZ() + .5));
        return earthshatterSurface;
    }
    public int getAftermathAge() { return Math.max(0,(int)elapsed(0)-ShenronSwordRules.IMPACT); }
    public static float swingEase(float elapsed) { return (float)ShenronSwordRules.downstroke(elapsed); }
    public boolean advanceCast(LivingEntity target) {
        if(!(level() instanceof ServerLevel level)||isRemoved()||canceled())return false;
        if(caster!=null&&advancedAt==caster.tickCount)return true;
        advancedAt=caster==null?Long.MIN_VALUE:caster.tickCount;
        int age=(int)elapsed(0);
        entityData.set(CAST_AGE,age);
        entityData.set(CAST_TIME,level.getGameTime());
        if(caster==null||!caster.isAlive()||caster.isRemoved()||caster.isCombatSuppressed()
                ||caster.isDeathCharging()||caster.isDeathCinematic()||caster.isDeathLanding()
                ||(!isImpacted()&&!com.bich.shenron.command.ForceSkillTest.active(caster)
                    &&(!caster.hasShield()||!caster.isValidCombatTarget(target)))) {
            beginDissolve();return false;
        }
        Vec3 at=initial.lerp(anchor,ShenronSwordRules.between(age,0,38));
        if(!level.noCollision(caster,caster.getBoundingBox().move(at.subtract(caster.position())))) {
            beginDissolve();return false;
        }
        caster.setPos(at.x,at.y,at.z);caster.setDeltaMovement(Vec3.ZERO);caster.setNoGravity(true);
        caster.fallDistance=0;
        setPos(at.x,at.y+1.3,at.z);
        if(age<=ShenronSwordRules.LOCK&&target!=null){
            Vec3 lead=target.getDeltaMovement().scale(2);
            if(caster.usesTacticalController()){
                double maximum=com.bich.shenron.entity.ai.ShenronTacticalRules.Phase2.MAX_LEAD;
                if(!Double.isFinite(lead.lengthSqr()))lead=Vec3.ZERO;
                else if(lead.lengthSqr()>maximum*maximum)lead=lead.normalize().scale(maximum);
            }
            face(target.position().add(lead).subtract(at),true);
        }
        caster.setYRot(getFacingYaw());caster.setYBodyRot(getFacingYaw());caster.setYHeadRot(getFacingYaw());
        double scale=ShenronSwordRules.NATIVE_SCALE*caster.getScale();
        if(contact==null||age<=ShenronSwordRules.LOCK) {
            contact=ShenronSwordCastSupport.contact(level,at,forward,scale);
            entityData.set(FLOOR,(float)contact.floorPixels());
            if (age >= ShenronSwordRules.LOCK) ArenaResonance.aim(caster, ArenaResonanceProfile.GIANT_SWORD, contact.point());
        }
        if(age<ShenronSwordRules.IMPACT) ShenronSwordEffects.charge(level,at,forward,scale,age,floorPixels(),1);
        if(!isImpacted()&&age>=ShenronSwordRules.IMPACT) {
            entityData.set(IMPACTED,true); // Latch before callbacks, never a second damage scan.
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(caster,"GIANT_SWORD");
            ArenaResonance.impact(caster, ArenaResonanceProfile.GIANT_SWORD, contact.point());
            ShenronSwordCastSupport.impact(level,caster,at,forward,1);
            boolean grounded = ShenronSwordCastSupport.hasGroundContact(level, contact);
            if (grounded) {
                var data = new CompoundTag();
                data.putDouble("X", contact.point().x);
                data.putDouble("Y", contact.point().y);
                data.putDouble("Z", contact.point().z);
                data.putLong("Tick", level.getGameTime());
                data.putInt("Phase", caster.getCombatPhase());
                entityData.set(GROUND_IMPACT, data);
                EarthshatterRiders.start(level, this);
            }
            ShenronSwordEffects.earthshatterImpact(level, contact.point(), grounded);
        }
        if(age>=ShenronSwordRules.IMPACT)ShenronSwordEffects.dissolve(level,at,forward,scale,age,floorPixels());
        return true;
    }
    private void face(Vec3 direction,boolean smooth) {
        if(direction.horizontalDistanceSqr()<.0001)return;
        float yaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        if(smooth)yaw=Mth.approachDegrees(getFacingYaw(),yaw,6);
        entityData.set(YAW,yaw);double a=Math.toRadians(yaw);
        forward=new Vec3(-Math.sin(a),0,Math.cos(a));
    }
    public void beginDissolve() {
        if(level().isClientSide||isRemoved()||canceled())return;
        // Natural completion retains the contact/recovery pose; interruptions blend out.
        if(elapsed(0)>=ShenronSwordRules.END) {restoreGravity();discard();return;}
        entityData.set(CANCELED_AT,elapsed(0));entityData.set(CANCEL_BORN,level().getGameTime());
        restoreGravity();
    }
    private void restoreGravity() {
        if(!restored&&caster!=null) {
            restored=true;
            if(!caster.isRemoved()&&!caster.isAwakening()&&!caster.isPhase4()
                    &&!caster.isDeathCharging()&&!caster.isDeathCinematic()&&!caster.isDeathLanding())
                caster.setNoGravity(originalGravity);
        }
    }
    @Override public void tick() {
        super.tick();setDeltaMovement(Vec3.ZERO);
        if(level().isClientSide)return;
        if(caster==null||caster.isRemoved()||!caster.isAlive()||caster.level()!=level()) {restoreGravity();discard();return;}
        setPos(caster.getX(),caster.getY()+1.3,caster.getZ());
        // A confirmed contact finishes its floor motion even if the target dies during the strike.
        if ((canceled() ? cancelAge(0) >= 16 : elapsed(0) >= ShenronSwordRules.END)
                && earthshatterOwner(groundImpact()) == null) { restoreGravity(); discard(); }
    }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) { }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
