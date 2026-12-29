package com.bich.shenron.entity;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.AltarSigil;
import com.bich.shenron.world.altar.AltarSigilPacket;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.SummoningCageGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** A saved machine. Only the installed copy has access to the realm's altar socket. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronSummoningCageEntity extends Entity implements GeoEntity {
    public static final float MODEL_SCALE = 2.0F;
    public static final float WIDTH = 3.75F * MODEL_SCALE;
    public static final float HEIGHT = 2.7F * MODEL_SCALE;
    private static final UUID ALTAR_ID = UUID.fromString("a7a85738-b916-41f9-943c-f0d2c118deca");
    private static final long ALTAR_CHUNK = ChunkPos.asLong(BlockPos.containing(AltarEncounter.anchor()));
    private static final EntityDataAccessor<Boolean> INSTALLED = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> AVAILABLE = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> STAGE_START = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> RESONANCE = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> RESONANCE_PHASE = SynchedEntityData.defineId(
            ShenronSummoningCageEntity.class, EntityDataSerializers.FLOAT);
    private static final AltarSigilPacket.Stage[] STAGES = AltarSigilPacket.Stage.values();
    private static final double TWEEN_TICKS = 8;
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);
    private float shapeYaw = Float.NaN;
    private Vec3 shapePosition;
    private VoxelShape base;
    private List<VoxelShape> claws = List.of();
    private List<VoxelShape> rings = List.of();
    private SummoningCageGeometry.Pose clawPose;
    private SummoningCageGeometry.Pose ringPose;

    public ShenronSummoningCageEntity(EntityType<? extends ShenronSummoningCageEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(INSTALLED, false);
        data.define(AVAILABLE, false);
        data.define(STAGE, AltarSigilPacket.Stage.DORMANT.ordinal());
        data.define(STAGE_START, 0L);
        data.define(RESONANCE, 0L);
        data.define(RESONANCE_PHASE, 0F);
    }

    public static ShenronSummoningCageEntity atAltar(Level level) {
        if (level instanceof ServerLevel server)
            return server.getEntity(ALTAR_ID) instanceof ShenronSummoningCageEntity cage ? cage : null;
        Vec3 center = AltarEncounter.anchor();
        return level.getEntitiesOfClass(ShenronSummoningCageEntity.class, new AABB(center, center).inflate(.1),
                ShenronSummoningCageEntity::installed).stream().findFirst().orElse(null);
    }

    public static void syncAltar(ServerLevel level, boolean hasCore, AltarSigilPacket scene) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return;
        var cage = atAltar(level);
        if (cage == null && hasCore && level.areEntitiesLoaded(ALTAR_CHUNK)) {
            cage = ModEntities.SHENRON_SUMMONING_CAGE.get().create(level);
            if (cage == null) return;
            cage.setUUID(ALTAR_ID);
            cage.setPos(AltarEncounter.anchor());
            cage.entityData.set(INSTALLED, true);
            cage.syncPose(level, scene);
            level.addFreshEntity(cage);
        } else if (cage != null) {
            cage.syncPose(level, scene);
        }
    }

    private void syncPose(ServerLevel level, AltarSigilPacket scene) {
        entityData.set(AVAILABLE, scene.available());
        entityData.set(STAGE, scene.stage().ordinal());
        entityData.set(STAGE_START, scene.since());
        double target = 0;
        if (scene.available() && scene.stage() == AltarSigilPacket.Stage.DORMANT) {
            var sigil = ModItems.SHATTERED_VOID_SIGIL.get();
            for (var player : level.players()) {
                if (player.isAlive() && !player.isSpectator()
                        && (player.getMainHandItem().is(sigil) || player.getOffhandItem().is(sigil)))
                    target = Math.max(target, AltarSigil.resonanceIntensity(player.distanceTo(this)));
            }
        }
        long current = entityData.get(RESONANCE);
        long quantized = Math.round(target * 255);
        if ((current & 255) != quantized) {
            long now = level.getGameTime();
            // Store the two endpoints and their clock together so the claw tween is the same on both sides.
            long from = Math.round(resonance(now) * 255);
            entityData.set(RESONANCE_PHASE, (float) (resonanceFlow(now, current) % (Math.TAU / .085)));
            entityData.set(RESONANCE, now << 16 | from << 8 | quantized);
        }
    }

    public static void hideForEncounter(ServerLevel level) {
        var cage = atAltar(level);
        if (cage != null) cage.entityData.set(AVAILABLE, false);
    }

    private double resonance(double now) {
        long packed = entityData.get(RESONANCE);
        double time = Math.clamp((now - (packed >>> 16)) / TWEEN_TICKS, 0, 1);
        return ((packed >>> 8 & 255) + ((packed & 255) - (packed >>> 8 & 255)) * time * time * (3 - 2 * time)) / 255;
    }

    private double resonanceFlow(double now, long packed) {
        double elapsed = Math.max(0, now - (packed >>> 16));
        double t = Math.min(elapsed / TWEEN_TICKS, 1);
        double from = (packed >>> 8 & 255) / 255.0, to = (packed & 255) / 255.0;
        // Integrate the smoothstep strength so the pulse retains its 1–3x tempo without resetting.
        double integrated = TWEEN_TICKS * (from * t + (to - from) * t * t * t * (1 - .5 * t))
                + to * Math.max(0, elapsed - TWEEN_TICKS);
        return entityData.get(RESONANCE_PHASE) + elapsed + 2 * integrated;
    }

    public AltarSigilPacket.Stage stage() { return STAGES[entityData.get(STAGE)]; }
    public long stageStart() { return entityData.get(STAGE_START); }

    public SummoningCageGeometry.Pose structure(float partial) {
        double now = level().getGameTime() + (double) partial;
        return SummoningCageGeometry.pose(stage(), stageStart(), now, resonance(now),
                resonanceFlow(now, entityData.get(RESONANCE)));
    }

    @SubscribeEvent
    public static void checkPlacement(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ShenronSummoningCageEntity cage)) return;
        Vec3 center = AltarEncounter.anchor();
        if (cage.installed()) {
            if (!level.dimension().equals(UnknownRealm.KEY) || !ALTAR_ID.equals(cage.getUUID())) {
                event.setCanceled(true);
                return;
            }
            cage.setPos(center);
        } else if (level.dimension().equals(UnknownRealm.KEY)
                && cage.getBoundingBox().intersects(cage.getType().getDimensions().makeBoundingBox(center))) {
            event.setCanceled(true);
            return;
        }
        if (!level.getEntitiesOfClass(ShenronSummoningCageEntity.class, cage.getBoundingBox(),
                other -> other != cage && other.blockPosition().equals(cage.blockPosition())).isEmpty())
            event.setCanceled(true);
    }

    public boolean installed() { return entityData.get(INSTALLED); }
    public boolean visibleMachine() {
        return !installed() || entityData.get(AVAILABLE) && (!level().isClientSide || CovenantPacket.scene(level()) == null);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        return AltarSigil.interactCage(this, player, hand);
    }

    @Override public boolean isPickable() { return isAlive() && installed() && visibleMachine(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return isAlive() && visibleMachine(); }
    @Override public boolean isNoGravity() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) {
        return visibleMachine() && distance <= AltarSigil.VIEW_DISTANCE * AltarSigil.VIEW_DISTANCE;
    }

    @Override public AABB getBoundingBoxForCulling() {
        // Animated claws and sigil fragments extend beyond the cage model during shatter.
        double horizontal = (installed() ? 6 : .5) * MODEL_SCALE;
        return getBoundingBox().inflate(horizontal, (installed() ? 7.5 : .5) * MODEL_SCALE, horizontal);
    }

    public void addCollisions(Entity mover, AABB query, Consumer<VoxelShape> output) {
        if (!canBeCollidedWith() || mover instanceof ShenronGiantSwordEntity) return;
        if (mover instanceof ShenronBossEntity boss && (boss.isCovenantSummoning()
                || installed() && !boss.isAddedToLevel() && boss.position().equals(AltarEncounter.anchor()))) return;
        Vec3 position = position();
        float yaw = getYRot();
        if (yaw != shapeYaw || !position.equals(shapePosition)) {
            shapeYaw = yaw;
            shapePosition = position;
            base = SummoningCageGeometry.base(yaw, MODEL_SCALE).move(position.x, position.y, position.z);
            clawPose = ringPose = null;
        }
        var pose = structure(0);
        if (!pose.equals(clawPose)) {
            clawPose = pose;
            claws = SummoningCageGeometry.claws(pose, yaw, MODEL_SCALE).stream()
                    .map(part -> part.move(position.x, position.y, position.z)).toList();
        }
        var ringMotion = pose.withoutResonance();
        if (!ringMotion.equals(ringPose)) {
            ringPose = ringMotion;
            rings = SummoningCageGeometry.rings(ringMotion, yaw, MODEL_SCALE).stream()
                    .map(part -> part.move(position.x, position.y, position.z)).toList();
        }
        var test = Shapes.create(query);
        if (intersects(base, query, test)) output.accept(base);
        for (var part : claws) if (intersects(part, query, test)) output.accept(part);
        for (var part : rings) if (intersects(part, query, test)) output.accept(part);
    }

    private static boolean intersects(VoxelShape shape, AABB query, VoxelShape test) {
        return !shape.isEmpty() && shape.bounds().intersects(query) && Shapes.joinIsNotEmpty(shape, test, BooleanOp.AND);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (installed() && !AltarEncounter.anchor().equals(position())) setPos(AltarEncounter.anchor());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(INSTALLED, tag.getBoolean("InstalledAtAltar") && ALTAR_ID.equals(getUUID()));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putBoolean("InstalledAtAltar", installed());
    }

    // The renderer samples the existing GeckoLib clips by the authoritative socket clock.
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animations; }
}
