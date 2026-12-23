package com.bich.shenron.entity;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.combat.LindverFallingSwordSystem;
import com.bich.shenron.combat.LindverMidSkillSupport;
import com.bich.shenron.combat.LindverMidSkillRules;
import net.minecraft.world.phys.AABB;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Server-owned visual sword for Skill 6. Uses the real 3D giant sword asset,
 * always points its blade down, and owns only the fall/contact timing.
 * Actual damage is applied ONCE by LindverFallingSwordSystem.
 */
public final class LindverFallingSwordEntity extends Entity implements GeoEntity {
    public static final float FULL_SCALE = 1.35F;
    // Keep server contact geometry; renderer offsets Lindver's native grip to this tip path.
    public static final double BLADE_LENGTH = LindverWeaponDefinition.CONTACT_LENGTH * FULL_SCALE;
    public static final double ROOT_OFFSET = BLADE_LENGTH + 10.0D;
    private static final double DROP_SPEED = 2.2D;
    public static final int DISSOLVE_TICKS = 18;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(
            LindverFallingSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> PROGRESS = SynchedEntityData.defineId(
            LindverFallingSwordEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DISSOLVE_AGE = SynchedEntityData.defineId(
            LindverFallingSwordEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> LANDING_Y = SynchedEntityData.defineId(
            LindverFallingSwordEntity.class, EntityDataSerializers.FLOAT);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private LindverEntity caster;
    private java.util.UUID casterId;
    private boolean damageClaimed;
    private long born;
    private long unresolvedSince = -1;
    private Vec3 aim = Vec3.ZERO;
    private double groundHeight;
    private int castNumber;
    private float previousCharge = 0.03F;

    public LindverFallingSwordEntity(EntityType<? extends LindverFallingSwordEntity> type,
                                     Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static LindverFallingSwordEntity summon(ServerLevel level, LindverEntity owner,
                                                    Vec3 initialAim, int castNumber) {
        if (!owner.isAlive() || owner.level() != level
                || !LindverMidSkillRules.finite(initialAim.x, initialAim.y, initialAim.z)) return null;
        LindverFallingSwordEntity sword = ModEntities.LINDVER_FALLING_SWORD.get().create(level);
        if (sword == null) return null;
        sword.caster = owner;
        sword.casterId=owner.getUUID();sword.born=level.getGameTime();
        sword.castNumber = castNumber;
        sword.aim = initialAim;
        sword.setPos(initialAim.x, initialAim.y + ROOT_OFFSET, initialAim.z);
        return level.addFreshEntity(AltarEncounter.inherit(owner, sword)) ? sword : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, 0); // 0=charge, 1=drop, 2=embedded/dissolve
        builder.define(PROGRESS, 0.03F);
        builder.define(DISSOLVE_AGE, 0);
        builder.define(LANDING_Y, 0F);
    }

    public Vec3 getAim() { return aim; }
    public boolean isDropping() { return entityData.get(PHASE) == 1; }
    public boolean hasImpacted() { return entityData.get(PHASE) == 2; }
    public float getChargeProgress() { return entityData.get(PROGRESS); }
    public float getChargeProgress(float partialTick) {
        return Mth.lerp(partialTick, previousCharge, getChargeProgress());
    }
    public int getDissolveAge() { return entityData.get(DISSOLVE_AGE); }
    public double getVisualLandingY(float partial) {
        if (hasImpacted()) return getY() - BLADE_LENGTH;
        if (isDropping()) return entityData.get(LANDING_Y);
        return getPosition(partial).y - ROOT_OFFSET;
    }
    public boolean isOwnedBy(LindverEntity owner) { return owner!=null&&owner.getUUID().equals(casterId); }
    public int getCastNumber(){return castNumber;}
    public boolean claimImpactDamage(){if(damageClaimed||!hasImpacted())return false;damageClaimed=true;return true;}

    public void chargeAt(Vec3 position, double fraction) {
        if (level().isClientSide || entityData.get(PHASE) != 0
                || !Double.isFinite(position.x) || !Double.isFinite(position.y)
                || !Double.isFinite(position.z)) return;
        aim = position;
        entityData.set(PROGRESS, Mth.clamp((float) fraction, 0.03F, 1.0F));
        // The hilt stays far above the player's head as the blade forms.
        setPos(aim.x, aim.y + ROOT_OFFSET, aim.z);
    }

    public void release(ServerLevel level) {
        if (entityData.get(PHASE) != 0 || caster == null) return;
        entityData.set(PROGRESS, 1.0F);
        // Lock both X/Z and ground contact Y at the release instant.
        Vec3 from = aim.add(0.0D, 1.5D, 0.0D);
        Vec3 to = aim.add(0.0D, -14.0D, 0.0D);
        HitResult ground = level.clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        groundHeight = ground.getType() == HitResult.Type.MISS
                ? aim.y : ground.getLocation().y;
        entityData.set(LANDING_Y, (float) groundHeight);
        entityData.set(PHASE, 1);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) { previousCharge = getChargeProgress(); return; }
        if(level() instanceof ServerLevel level&&(caster==null||caster.isRemoved())&&casterId!=null
                &&level.getEntity(casterId) instanceof LindverEntity resolved)caster=resolved;
        if (caster == null && isDropping() && casterId != null && level() instanceof ServerLevel level) {
            // Entity load order can restore the released blade before its caster.
            if (unresolvedSince < 0) unresolvedSince = level.getGameTime();
            if (level.getGameTime() - unresolvedSince < 60 && level.getGameTime() - born <= 600) return;
        }
        if (!(level() instanceof ServerLevel server)
                || caster == null || !caster.isAlive() || caster.isRemoved() || caster.level() != server
                || server.getGameTime()-born>600) {
            discard();
            return;
        }
        if (hasImpacted()) {
            int age = getDissolveAge() + 1;
            entityData.set(DISSOLVE_AGE, age);
            float fade = Math.max(0.01F, 1.0F - age / (float) DISSOLVE_TICKS);
            if (age % 2 == 0)
                if (!caster.isPhaseFiveShadow()) server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        getX(), getY() - BLADE_LENGTH
                                + (LindverWeaponDefinition.NATIVE_TIP + LindverWeaponDefinition.NATIVE_HEEL)
                                * FULL_SCALE * LindverWeaponDefinition.FALLING_VISUAL_MULTIPLIER
                                * fade * 0.5D, getZ(),
                        14, 0.8D, 3.1D, 0.8D, 0.05D);
            if (age >= DISSOLVE_TICKS) discard();
            return;
        }
        if (!isDropping()&&!LindverFallingSwordSystem.isActive(caster)) { discard(); return; }
        if (!isDropping()) {
            if (!LindverFallingSwordSystem.isActive(caster)) discard();
            return;
        }
        double step = DROP_SPEED * caster.getAccelerationMultiplier();
        Vec3 tipFrom = position().add(0.0D, -BLADE_LENGTH, 0.0D);
        Vec3 tipTo = tipFrom.add(0.0D, -step, 0.0D);
        double halfWidth=1.544D*FULL_SCALE,halfDepth=.344D*FULL_SCALE;
        if (!LindverMidSkillSupport.loaded(server, new AABB(tipFrom, tipTo).inflate(halfWidth,.1,halfDepth))) {
            discard();
            return;
        }
        HitResult wall = server.clip(new ClipContext(tipFrom, tipTo,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        // Sweep the leading blade through entities as well as blocks; no tunneling past a head/body.
        Vec3 first=wall.getType()!=HitResult.Type.MISS?wall.getLocation():null;
        // Sweep the full leading face, including ledges missed by the centre ray.
        for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
            Vec3 offset=new Vec3(x*halfWidth,0,z*halfDepth);
            var edge=server.clip(new ClipContext(tipFrom.add(offset),tipTo.add(offset),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
            if (edge.getType()!=HitResult.Type.MISS && (first==null||edge.getLocation().y>first.y)) first=edge.getLocation();
        }
        for(var victim:server.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new AABB(tipFrom,tipTo).inflate(halfWidth,.1,halfDepth),e->com.bich.shenron.combat.LindverTacticalAI.isEnemy(server,caster,e))){
            AABB bounds=victim.getBoundingBox().inflate(halfWidth,.1,halfDepth);
            var contact=bounds.contains(tipFrom)?java.util.Optional.of(tipFrom):bounds.clip(tipFrom,tipTo);
            if(contact.isPresent()&&(first==null||tipFrom.distanceToSqr(contact.get())<tipFrom.distanceToSqr(first)))first=contact.get();
        }
        boolean madeContact = first!=null
                || tipTo.y <= groundHeight;
        double tipHeight = first!=null?first.y : Math.max(tipTo.y, groundHeight);
        setPos(getX(), tipHeight + BLADE_LENGTH, getZ());
        if (!caster.isPhaseFiveShadow()) server.sendParticles(ParticleTypes.END_ROD,
                getX(), tipHeight + 2.1D, getZ(),
                12, 0.5D, 2.6D, 0.5D, 0.06D);
        if (madeContact) {
            entityData.set(PHASE, 2); // Mutate BEFORE attributed damage.
            Vec3 impact = new Vec3(getX(), tipHeight, getZ());
            LindverFallingSwordSystem.impact(server, caster, impact, castNumber, getUUID());
        }
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0D * 160.0D;
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        casterId=tag.hasUUID("Caster")?tag.getUUID("Caster"):null;castNumber=tag.getInt("Cast");born=tag.getLong("Born");
        aim=new Vec3(tag.getDouble("AimX"),tag.getDouble("AimY"),tag.getDouble("AimZ"));groundHeight=tag.getDouble("Ground");
        entityData.set(LANDING_Y, (float) groundHeight);
        damageClaimed=tag.getBoolean("DamageClaimed");entityData.set(PHASE,Mth.clamp(tag.getInt("Phase"),0,2));
        entityData.set(PROGRESS,Mth.clamp(tag.getFloat("Progress"),.03F,1));entityData.set(DISSOLVE_AGE,tag.getInt("Dissolve"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if(casterId!=null)tag.putUUID("Caster",casterId);tag.putInt("Cast",castNumber);tag.putLong("Born",born);
        tag.putDouble("AimX",aim.x);tag.putDouble("AimY",aim.y);tag.putDouble("AimZ",aim.z);tag.putDouble("Ground",groundHeight);
        tag.putBoolean("DamageClaimed",damageClaimed);tag.putInt("Phase",entityData.get(PHASE));tag.putFloat("Progress",getChargeProgress());tag.putInt("Dissolve",getDissolveAge());
    }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "falling_giant_sword", 0,
                state -> PlayState.STOP));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
