package com.bich.shenron.entity;

import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.combat.LindverEnderDragonShadowSystem;
import com.bich.shenron.combat.LindverRageSystem;
import com.bich.shenron.combat.LindverTacticalAI;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 13's exact vanilla Ender Dragon silhouette. The custom entity type is
 * unsaved and invulnerable; all authoritative damage is attributed to Lindver.
 * Its fixed vector ignores collision, while block destruction follows the
 * vanilla dragon-immune tag and the mobGriefing gamerule.
 */
public final class LindverEnderDragonShadowEntity extends EnderDragon {
    public static final double MAX_DISTANCE = 64.0D;
    public static final double FLIGHT_SPEED = 1.15D;
    public static final float VISUAL_SCALE = 1.2F;

    private static final double HITBOX_HORIZONTAL = 3.8D;
    private static final double HITBOX_VERTICAL = 2.8D;
    private static final double BREAK_HORIZONTAL = 2.6D;
    private static final double BREAK_VERTICAL = 2.1D;
    private static final int MAX_BLOCKS_PER_TICK = 256;

    private static final EntityDataAccessor<Float> FLIGHT_X =
            SynchedEntityData.defineId(LindverEnderDragonShadowEntity.class,
                    EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FLIGHT_Y =
            SynchedEntityData.defineId(LindverEnderDragonShadowEntity.class,
                    EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FLIGHT_Z =
            SynchedEntityData.defineId(LindverEnderDragonShadowEntity.class,
                    EntityDataSerializers.FLOAT);

    private final Set<UUID> struckVictims = new HashSet<>();
    private LindverEntity caster;
    private double travelled;
    private boolean rageRewarded;
    private boolean finishing;

    public LindverEnderDragonShadowEntity(EntityType<? extends EnderDragon> type,
                                          Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setNoAi(true);
        this.setSilent(true);
        this.setInvulnerable(true);
        this.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
    }

    public static LindverEnderDragonShadowEntity launch(ServerLevel level,
                                                         LindverEntity owner,
                                                         Vec3 direction) {
        if (!owner.isAlive() || !finite(direction) || direction.lengthSqr() < 0.01D)
            return null;
        net.minecraft.world.entity.boss.enderdragon.EnderDragon created =
                ModEntities.LINDVER_ENDER_DRAGON_SHADOW.get().create(level);
        if (!(created instanceof LindverEnderDragonShadowEntity shadow)) return null;

        Vec3 forward = direction.normalize();
        Vec3 origin = new Vec3(owner.getX(),
                owner.getY() + owner.getBbHeight() * 0.72D, owner.getZ())
                .add(forward.scale(4.0D));
        shadow.caster = owner;
        shadow.setFlightDirection(forward);
        shadow.moveTo(origin.x, origin.y, origin.z,
                yawFrom(forward), pitchFrom(forward));
        shadow.setDeltaMovement(forward.scale(FLIGHT_SPEED));
        return level.addFreshEntity(shadow) ? shadow : null;
    }

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y)
                && Double.isFinite(vector.z);
    }

    private static float yawFrom(Vec3 direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    private static float pitchFrom(Vec3 direction) {
        return (float) Math.toDegrees(-Math.atan2(direction.y,
                Math.max(0.001D, direction.horizontalDistance())));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FLIGHT_X, 0.0F);
        builder.define(FLIGHT_Y, 0.0F);
        builder.define(FLIGHT_Z, 1.0F);
    }

    private void setFlightDirection(Vec3 direction) {
        this.entityData.set(FLIGHT_X, (float) direction.x);
        this.entityData.set(FLIGHT_Y, (float) direction.y);
        this.entityData.set(FLIGHT_Z, (float) direction.z);
    }

    private Vec3 getFlightDirection() {
        Vec3 direction = new Vec3(this.entityData.get(FLIGHT_X),
                this.entityData.get(FLIGHT_Y), this.entityData.get(FLIGHT_Z));
        return finite(direction) && direction.lengthSqr() > 0.01D
                ? direction.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    @Override
    public void tick() {
        // The client keeps vanilla flight history/wing animation. The server
        // deliberately runs only Entity.baseTick(): this prevents vanilla
        // dragon contact damage, boss-fight AI and its unbounded block pass.
        this.setNoAi(true);
        this.setInvulnerable(true);
        this.noPhysics = true;
        this.getPhaseManager().setPhase(EnderDragonPhase.HOVERING);
        this.setDeltaMovement(Vec3.ZERO);
        Vec3 direction = getFlightDirection();
        if (this.level().isClientSide) {
            super.tick();
            this.setYRot(yawFrom(direction));
            this.setXRot(pitchFrom(direction));
            this.setYBodyRot(this.getYRot());
            this.setYHeadRot(this.getYRot());
            return;
        }
        this.baseTick();
        this.setYRot(yawFrom(direction));
        this.setXRot(pitchFrom(direction));
        this.setYBodyRot(this.getYRot());
        this.setYHeadRot(this.getYRot());
        this.setDeltaMovement(direction.scale(FLIGHT_SPEED));

        if (!(this.level() instanceof ServerLevel level)
                || caster == null || !caster.isAlive() || caster.isRemoved()) {
            finishShadow();
            return;
        }

        Vec3 from = this.position();
        Vec3 to = from.add(direction.scale(FLIGHT_SPEED));
        if (!level.hasChunkAt(BlockPos.containing(to))) {
            finishShadow();
            return;
        }

        this.setPos(to.x, to.y, to.z);
        this.travelled += from.distanceTo(to);
        damageAlongPath(level, from, to);
        breakBlocksAlongPath(level, from, to);
        emitTrail(level, from, to);

        if ((this.tickCount & 7) == 0) {
            level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP,
                    SoundSource.HOSTILE, 1.35F, 0.72F + this.random.nextFloat() * 0.08F);
        }
        if (this.travelled + 1.0E-4D >= MAX_DISTANCE) finishShadow();
    }

    private void damageAlongPath(ServerLevel level, Vec3 from, Vec3 to) {
        AABB swept = new AABB(from, to).inflate(HITBOX_HORIZONTAL,
                HITBOX_VERTICAL, HITBOX_HORIZONTAL);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, swept,
                entity -> LindverTacticalAI.isEnemy(level, caster, entity)
                        && !struckVictims.contains(entity.getUUID()))) {
            struckVictims.add(victim.getUUID());
            float damage = (float) Math.min(Float.MAX_VALUE,
                    30.0D + Math.max(0.0D, victim.getMaxHealth()) * 0.02D);
            if (!LindverCombatController.dealAttributedPhysicalDamage(caster, victim, damage))
                continue;
            if (!rageRewarded) {
                LindverRageSystem.onSkillHit(caster);
                rageRewarded = true;
            }
            Vec3 impact = victim.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    impact.x, impact.y, impact.z, 38,
                    0.75D, 0.75D, 0.75D, 0.12D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    impact.x, impact.y, impact.z, 28,
                    0.65D, 0.65D, 0.65D, 0.18D);
            level.playSound(null, victim.blockPosition(), SoundEvents.ENDER_DRAGON_HURT,
                    SoundSource.HOSTILE, 1.1F, 0.88F);
        }
    }

    private void breakBlocksAlongPath(ServerLevel level, Vec3 from, Vec3 to) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        AABB area = new AABB(from, to).inflate(BREAK_HORIZONTAL,
                BREAK_VERTICAL, BREAK_HORIZONTAL);
        int minX = Mth.floor(area.minX);
        int minY = Math.max(level.getMinBuildHeight(), Mth.floor(area.minY));
        int minZ = Mth.floor(area.minZ);
        int maxX = Mth.floor(area.maxX);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(area.maxY));
        int maxZ = Mth.floor(area.maxZ);
        int destroyed = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        outer:
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (!level.hasChunkAt(cursor)) continue;
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir() || state.is(BlockTags.DRAGON_IMMUNE)
                            || state.getDestroySpeed(level, cursor) < 0.0F) continue;
                    if (level.destroyBlock(cursor, false, caster)
                            && ++destroyed >= MAX_BLOCKS_PER_TICK) break outer;
                }
            }
        }
    }

    private void emitTrail(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        for (int step = 0; step < 4; step++) {
            Vec3 point = from.add(delta.scale((step + 0.5D) / 4.0D));
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    point.x, point.y, point.z, 8,
                    1.6D, 1.0D, 1.6D, 0.045D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    point.x, point.y, point.z, 5,
                    1.35D, 0.85D, 1.35D, 0.08D);
        }
    }

    private void finishShadow() {
        if (finishing) return;
        finishing = true;
        if (!this.level().isClientSide && this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    this.getX(), this.getY(), this.getZ(), 90,
                    2.4D, 1.7D, 2.4D, 0.18D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    this.getX(), this.getY(), this.getZ(), 70,
                    2.0D, 1.4D, 2.0D, 0.24D);
            LindverEnderDragonShadowSystem.onShadowFinished(caster, this);
        }
        this.discard();
    }

    public boolean isOwnedBy(LindverEntity owner) {
        return this.caster == owner;
    }

    /** The visual must never create a second boss bar. */
    @Override
    public void startSeenByPlayer(ServerPlayer player) { }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) { }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isAttackable() { return false; }
}
