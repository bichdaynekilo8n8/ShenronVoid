package com.bich.shenron.entity;

import com.bich.shenron.combat.ShenronWardenSummon;
import com.bich.shenron.combat.WardenSummonVisualPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Skill 31 uses Warden's brain, damage, sounds and dimensions with a separate rig. */
public final class WardenMinionEntity extends Warden implements GeoEntity {
    private static final EntityDataAccessor<Long> POSE_SINCE =
            SynchedEntityData.defineId(WardenMinionEntity.class, EntityDataSerializers.LONG);
    private static final int MELEE_EVENT = 4, SONIC_EVENT = 62;
    private static final int SWING_TICKS = 8, HURT_TICKS = 10;
    // The inherited SonicBoom behavior fires at tick 34 in its 60-tick action.
    public static final int SONIC_FIRE_TICK = 34;
    private static final int SONIC_TICKS = 60;

    private static final RawAnimation IDLE = loop("idle"), WALK = loop("walk"), RUN = loop("run");
    private static final RawAnimation SWING = action("swing"), HURT = action("hurt"), DEATH = action("death");
    private static final RawAnimation EMERGE = action("emerge"), DIG = action("dig");
    private static final RawAnimation ROAR = action("roar"), SNIFF = action("sniff"), SONIC = action("sonic");

    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private int lastSwing = Integer.MIN_VALUE / 2, lastSonic = Integer.MIN_VALUE / 2;
    private int lastHurt = Integer.MIN_VALUE / 2;
    private float animationPartial;
    private WardenSummonVisualPacket summoningPortal;

    public WardenMinionEntity(EntityType<? extends WardenMinionEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(POSE_SINCE, -1L);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_POSE.equals(key) && level() instanceof ServerLevel level) {
            entityData.set(POSE_SINCE, level.getGameTime());
            if (summoningPortal != null && !hasPose(Pose.EMERGING)) {
                if (isAlive()) WardenSummonVisualPacket.publish(level, this, WardenSummonVisualPacket.Stage.SEAL,
                        summoningPortal.feet());
                summoningPortal = null;
            }
        }
    }

    public void openSummoningPortal(ServerLevel level) {
        summoningPortal = WardenSummonVisualPacket.publish(level, this, WardenSummonVisualPacket.Stage.OPEN, position());
    }

    public void sendSummoningPortal(ServerPlayer player) {
        if (summoningPortal != null) summoningPortal.sendOpenTo(player);
    }

    @Override
    protected ResourceKey<LootTable> getDefaultLootTable() {
        return EntityType.WARDEN.getDefaultLootTable();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(2, .5, 2);
    }

    @Override
    public void handleEntityEvent(byte id) {
        super.handleEntityEvent(id);
        if (id == MELEE_EVENT) lastSwing = tickCount;
        if (id == SONIC_EVENT) lastSonic = tickCount;
    }

    @Override
    public void handleDamageEvent(DamageSource source) {
        super.handleDamageEvent(source);
        lastHurt = tickCount;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        // Vanilla's dirt emitter reads this clock, normally advanced by the vanilla renderer.
        if (hasPose(Pose.EMERGING)) emergeAnimationState.updateTime(tickCount, 1);
        if (hasPose(Pose.DIGGING)) diggingAnimationState.updateTime(tickCount, 1);
        if (isInvisible()) return;
        if (isDeadOrDying()) {
            if (deathTime == 15) {
                for (int i = 0; i < 5; i++) {
                    level().addParticle(ParticleTypes.SCULK_SOUL, getRandomX(.8), getY() + .5, getRandomZ(.8), 0, .05, 0);
                }
            }
            return;
        }
        int poseAge = poseAge();
        if (hasPose(Pose.EMERGING) && poseAge < 48 && poseAge % 6 == 0) {
            level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getRandomX(1.4), getY() + .12, getRandomZ(1.4), 0, .04, 0);
        }
        if (tickCount - lastSwing == 1) {
            Vec3 forward = Vec3.directionFromRotation(0, yBodyRot);
            Vec3 point = position().add(forward.scale(1.2)).add(-forward.z * .5, 1.22, forward.x * .5);
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y + .09 * i, point.z,
                        .18 * forward.x, .02 * i, .18 * forward.z);
            }
        }
        int sonicAge = tickCount - lastSonic;
        if (sonicAge >= 0 && sonicAge < SONIC_FIRE_TICK && sonicAge % 8 == 0) {
            Vec3 chest = position().add(getAttachments().get(EntityAttachment.WARDEN_CHEST, 0, getYRot()));
            level().addParticle(ParticleTypes.SCULK_SOUL, chest.x, chest.y, chest.z, 0, .04, 0);
        }
    }

    public int swingVisualAge() { return tickCount - lastSwing; }
    public int sonicVisualAge() { return tickCount - lastSonic; }

    private int poseAge() {
        long since = entityData.get(POSE_SINCE);
        return since < 0 ? 0 : (int) Math.max(0, level().getGameTime() - since);
    }

    public double summoningPoseAge(float partial) {
        long since = entityData.get(POSE_SINCE);
        return since < 0 ? ShenronWardenSummon.EMERGENCE_TICKS : Math.max(0, level().getGameTime() - since + partial);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animations;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<WardenMinionEntity>(this, "body", 1, this::selectAnimation) {
            @Override
            protected double adjustTick(double tick) {
                double local = super.adjustTick(tick);
                int age = actionAge();
                return getAnimationState() == State.RUNNING && age >= 0 ? age + animationPartial : local;
            }
        });
    }

    private PlayState selectAnimation(AnimationState<WardenMinionEntity> state) {
        animationPartial = state.getPartialTick();
        if (isDeadOrDying()) return state.setAndContinue(DEATH);
        RawAnimation pose = switch (getPose()) {
            case EMERGING -> EMERGE;
            case DIGGING -> DIG;
            case ROARING -> ROAR;
            case SNIFFING -> SNIFF;
            default -> null;
        };
        if (pose != null) return state.setAndContinue(pose);
        if (tickCount - lastSonic < SONIC_TICKS) return state.setAndContinue(SONIC);
        if (tickCount - lastSwing < SWING_TICKS) return state.setAndContinue(SWING);
        if (tickCount - lastHurt < HURT_TICKS) return state.setAndContinue(HURT);
        float stride = state.getLimbSwingAmount();
        return state.setAndContinue(stride < .08F ? IDLE : stride < .57F ? WALK : RUN);
    }

    private int actionAge() {
        if (isDeadOrDying()) return deathTime;
        return switch (getPose()) {
            case EMERGING, DIGGING, ROARING, SNIFFING -> poseAge();
            default -> {
                int sonic = tickCount - lastSonic, swing = tickCount - lastSwing, hurt = tickCount - lastHurt;
                yield sonic < SONIC_TICKS ? sonic : swing < SWING_TICKS ? swing : hurt < HURT_TICKS ? hurt : -1;
            }
        };
    }

    private static RawAnimation loop(String name) {
        return RawAnimation.begin().thenLoop("animation.warden_minion." + name);
    }

    private static RawAnimation action(String name) {
        return RawAnimation.begin().thenPlayAndHold("animation.warden_minion." + name);
    }
}
