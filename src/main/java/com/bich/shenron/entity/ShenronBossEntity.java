package com.bich.shenron.entity;

import com.bich.shenron.combat.InheritedSlashCut;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.UnknownRealmMusic;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.combat.ShenronRestorationRules;
import com.bich.shenron.combat.ShenronShieldSystem;
import com.bich.shenron.combat.ShenronDamageRules;
import com.bich.shenron.combat.ShenronCombatDamage;
import com.bich.shenron.combat.ShenronSilverAfterglow;
import com.bich.shenron.combat.ShenronPhase1ProjectileSystem;
import com.bich.shenron.combat.ShenronShieldEffects;
import com.bich.shenron.combat.ShenronStunHandler;
import com.bich.shenron.combat.ShenronPhase3SkillSystem;
import com.bich.shenron.combat.ShenronPhase4Controller;
import com.bich.shenron.combat.ServerWorldTasks;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.entity.ai.ShenronMeleeAttackGoal;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.entity.ai.ShenronUltimateGoal;
import com.bich.shenron.entity.ai.ShenronPhase1TacticalRules;
import com.bich.shenron.entity.ai.ShenronTacticalRules;
import com.bich.shenron.combat.VoidStrikePacket;
import com.bich.shenron.combat.InheritedHealVisual;
import com.bich.shenron.particle.CounterBurstOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;
import com.bich.shenron.combat.PhaseFourEncounterData;
import com.bich.shenron.combat.LindverPhaseFourRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

public class ShenronBossEntity extends Monster implements GeoEntity, com.bich.shenron.temporal.TemporalClockOwner {
    private static final EntityDataAccessor<Integer> DATA_ALTAR_ENCOUNTER =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_COVENANT_START =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);

    public void setAltarLayout(int layout) { entityData.set(DATA_ALTAR_ENCOUNTER, layout); }
    public int altarLayout() { return entityData.get(DATA_ALTAR_ENCOUNTER); }

    public boolean isCovenantSummoning() { return entityData.get(DATA_COVENANT_START) >= 0; }

    public double covenantAge(float partial) {
        return level().getGameTime() - entityData.get(DATA_COVENANT_START) + partial;
    }

    public void lockForCovenant(long start) {
        entityData.set(DATA_COVENANT_START, start);
        setNoAi(true);
        setInvulnerable(true);
        setNoGravity(true);
        noPhysics = true;
        setDeltaMovement(Vec3.ZERO);
        entityData.set(DATA_BOSS_MUSIC_ACTIVE, false);
    }

    public void faceCovenant(float yaw) {
        setYRot(yaw);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
    }

    public void releaseCovenant(ServerPlayer focus) {
        entityData.set(DATA_COVENANT_START, -1L);
        setNoAi(false);
        setInvulnerable(false);
        setNoGravity(false);
        noPhysics = false;
        setDeltaMovement(Vec3.ZERO);
        if (!isValidCombatTarget(focus) && level() instanceof ServerLevel level)
            focus = level.players().stream().filter(this::isValidCombatTarget)
                    .min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (isValidCombatTarget(focus)) setTargetFromBossLogic(focus);
        updateBossBar();
        updateShieldBossBar();
        updateBossMusicFlag();
    }

    public void releaseAltarTarget() {
        clearRelentlessPursuitTarget();
        setTargetFromBossLogic(null);
        getNavigation().stop();
    }

    public void syncAltarBossBars(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (com.bich.shenron.world.altar.AltarEncounter.watching(this, player)) {
                boolean joined = !bossEvent.getPlayers().contains(player);
                bossEvent.addPlayer(player);
                shieldBossEvent.addPlayer(player);
                if (joined) syncHud(player);
            } else {
                if (bossEvent.getPlayers().contains(player))
                    com.bich.shenron.hud.LindverHudPackets.stop(player, bossEvent);
                shieldBossEvent.removePlayer(player);
                bossEvent.removePlayer(player);
            }
        }
    }
    private final ShenronSilverAfterglow silverAfterglow = new ShenronSilverAfterglow();

    public void markSilverAfterglow(LivingEntity victim, int durationTicks, float strength) {
        silverAfterglow.apply(this, victim, durationTicks, strength);
    }

    public void markInheritedSlashAfterglow(LivingEntity victim, int durationTicks, float strength) {
        silverAfterglow.apply(this, victim, durationTicks, strength, true);
    }
    // AttributeFix (NeoForge 1.21.1) mo gioi han MAX_HEALTH cua vanilla 1024.
    public static final float PHASE_ONE_MAX_HEALTH = 1000.0F;
    public static final float PHASE_TWO_MAX_HEALTH = 1200.0F;
    public static final float PHASE_THREE_MAX_HEALTH = 2400.0F;
    public static final float PHASE_FOUR_MAX_HEALTH = 3600.0F;
    public static final float PHASE_FIVE_MAX_HEALTH = 6400.0F;
    public static final float MAX_HEALTH = PHASE_ONE_MAX_HEALTH;
    private static final float LEGACY_MAX_HEALTH = 400.0F;
    private static final float LEGACY_FOUNDATION_MAX_HEALTH = 3600.0F;
    private static final float SHADOW_STATS_FACTOR = 0.10F;
    private static final float PHASE3_SHADOW_HEALTH_FACTOR = 0.15F;
    private static final float PHASE3_SHADOW_STATS_FACTOR = 0.40F;
    private static final EntityDataAccessor<Boolean> DATA_SHADOW_CLONE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PHASE3_SHADOW_CLONE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_PHASE5_MIRROR =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    // Trạng thái phát nhạc boss
    private static final EntityDataAccessor<Boolean> DATA_BOSS_MUSIC_ACTIVE =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.BOOLEAN
            );
    private static final EntityDataAccessor<Boolean> DATA_DEATH_CINEMATIC =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.BOOLEAN
            );
    private static final EntityDataAccessor<Boolean> DATA_DEATH_CHARGING =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_DEATH_CHARGE_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_DEATH_LANDING =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_DEATH_EXPERIENCE_PAID =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_DEATH_CINEMATIC_TICKS =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.INT
            );
    // Client dùng để kiểm tra nhạc có được phép phát không
    public boolean isBossMusicActive() {

        return !this.isShadowClone()
                && this.entityData.get(DATA_BOSS_MUSIC_ACTIVE);
    }

    private static final EntityDataAccessor<Boolean> DATA_FINAL_RAGE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DATA_FINAL_RAGE_START =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_FINAL_RAGE_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> DATA_COMBAT_CUE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Long> DATA_SOCKET_CAST =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);

    private static final EntityDataAccessor<Integer> DATA_SLASH_POSE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private long slashPoseWorldTick = Long.MIN_VALUE;
    private long slashPoseReceipt = Long.MIN_VALUE;
    private static final EntityDataAccessor<Integer> DATA_HEAL_POSE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private long healPoseWorldTick = Long.MIN_VALUE;
    private long healPoseReceipt = Long.MIN_VALUE;

    public void setInheritedHealPose(int elapsed) {
        if (level().isClientSide) return;
        long now = level().getGameTime();
        int old = entityData.get(DATA_HEAL_POSE);
        int previous = old < 0 ? 0 : healPoseWorldTick == now ? old >> 5 : old & 31;
        healPoseWorldTick = now;
        entityData.set(DATA_HEAL_POSE, previous << 5 | elapsed);
        InheritedHealVisual.queuePose(this);
    }

    public void syncInheritedHealPose() {
        if (!(level() instanceof ServerLevel level)) return;
        level.getChunkSource().broadcast(this, new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(
                getId(), java.util.List.of(SynchedEntityData.DataValue.create(DATA_SOCKET_CAST, socketCastId()),
                        SynchedEntityData.DataValue.create(DATA_HEAL_POSE, entityData.get(DATA_HEAL_POSE)))));
    }

    public void setInheritedSlashPose(int elapsed, boolean basic) {
        if (level().isClientSide) return;
        long now = level().getGameTime();
        int old = entityData.get(DATA_SLASH_POSE);
        int previous = old < 0 ? 0 : slashPoseWorldTick == now ? (old >> 5) & 31 : old & 31;
        slashPoseWorldTick = now;
        entityData.set(DATA_SLASH_POSE, (basic ? 1 << 10 : 0) | (previous << 5) | elapsed);
        ShenronPhase1ProjectileSystem.queueSlashPose(this);
    }

    public void syncInheritedSlashPose() {
        if (!(level() instanceof ServerLevel level)) return;
        level.getChunkSource().broadcast(this, new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(
                getId(), java.util.List.of(SynchedEntityData.DataValue.create(DATA_SOCKET_CAST, socketCastId()),
                        SynchedEntityData.DataValue.create(DATA_SLASH_POSE, entityData.get(DATA_SLASH_POSE)))));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level().isClientSide) {
            if (DATA_SLASH_POSE.equals(key)) slashPoseReceipt = level().getGameTime();
            if (DATA_HEAL_POSE.equals(key)) healPoseReceipt = level().getGameTime();
        }
    }

    public float inheritedSlashReleaseFraction() {
        int frame = entityData.get(DATA_SLASH_POSE);
        if (frame < 0 || level().getGameTime() != slashPoseReceipt) return 0;
        int release = (frame & (1 << 10)) != 0 ? STRIKE_DURATION - STRIKE_HIT_TICK : InheritedSlashCut.RELEASE;
        int previous = (frame >> 5) & 31, current = frame & 31;
        if (previous >= release || current < release) return 0;
        // Leave room to draw the confirmed first travel segment after the hand reaches release.
        return Math.min(.85F, (release - previous) / (float) (current - previous));
    }

    public void beginSocketCast(String trigger) {
        beginSocketCast(trigger, getCombatPlaybackRate());
    }

    private int socketCastSequence;

    private void beginSocketCast(String trigger, float rate) {
        var cast = com.bich.shenron.combat.CastingSockets.ShenronCast.fromTrigger(trigger);
        long tick = com.bich.shenron.temporal.TemporalEntityTime.time(this);
        entityData.set(DATA_SOCKET_CAST, cast.clock(tick, rate, ++socketCastSequence));
        if (cast == com.bich.shenron.combat.CastingSockets.ShenronCast.HEAL) setInheritedHealPose(0);
        else clearInheritedHealPose();
    }

    private void clearInheritedHealPose() {
        if (!level().isClientSide && entityData.get(DATA_HEAL_POSE) >= 0) {
            entityData.set(DATA_HEAL_POSE, -1);
            InheritedHealVisual.queuePose(this);
        }
    }

    public void endSocketCast() {
        boolean healing = socketCast() == com.bich.shenron.combat.CastingSockets.ShenronCast.HEAL;
        entityData.set(DATA_SOCKET_CAST, 0L);
        clearInheritedHealPose();
        if (healing && !level().isClientSide) stopTriggeredAnim("attack_controller", InheritedHealVisual.CLIP);
        if (!level().isClientSide && entityData.get(DATA_SLASH_POSE) >= 0) {
            entityData.set(DATA_SLASH_POSE, -1);
            ShenronPhase1ProjectileSystem.queueSlashPose(this);
        }
    }

    public com.bich.shenron.combat.CastingSockets.ShenronCast socketCast() {
        return com.bich.shenron.combat.CastingSockets.ShenronCast.fromClock(entityData.get(DATA_SOCKET_CAST));
    }

    private int combatCueSequence;
    private com.bich.shenron.combat.ShenronCombatCue serverCombatCue;

    public boolean hasCombatCue(String skill) {
        return serverCombatCue != null && serverCombatCue.matches(skill)
                && serverCombatCue.stage() != com.bich.shenron.combat.ShenronCombatCue.Stage.CLEANUP;
    }

    public CompoundTag combatCue() { return entityData.get(DATA_COMBAT_CUE); }

    public void beginCombatCue(String skill, int duration, Vec3 focus) {
        if (level().isClientSide) return;
        int id = com.bich.shenron.combat.ShenronCombatCue.id(skill);
        if (id == 0) return;
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(this);
        long cast = level().getGameTime() * 8 + Math.floorMod(++combatCueSequence, 8);
        if (!Double.isFinite(focus.lengthSqr())) focus = position();
        serverCombatCue = new com.bich.shenron.combat.ShenronCombatCue(id, cast, now, now,
                com.bich.shenron.combat.ShenronCombatCue.Stage.PREPARATION,
                Math.clamp(duration, 1, 4800), getCombatPhase(), isFinalRage(), focus);
        entityData.set(DATA_COMBAT_CUE, serverCombatCue.write());
    }

    public void advanceCombatCue(String skill, com.bich.shenron.combat.ShenronCombatCue.Stage stage, Vec3 point) {
        if (level().isClientSide || serverCombatCue == null || !serverCombatCue.matches(skill)) return;
        var next = serverCombatCue.advance(stage, com.bich.shenron.temporal.TemporalEntityTime.time(this), point);
        if (next == serverCombatCue) return;
        serverCombatCue = next;
        entityData.set(DATA_COMBAT_CUE, next.write());
    }

    public long socketCastId() { return entityData.get(DATA_SOCKET_CAST); }

    public double socketCastAge(float partial) {
        if (socketCast() == com.bich.shenron.combat.CastingSockets.ShenronCast.HEAL) {
            int healFrame = entityData.get(DATA_HEAL_POSE);
            if (healFrame < 0) return 0;
            float blend = level().isClientSide && level().getGameTime() == healPoseReceipt ? partial : 1;
            return Mth.lerp(blend, healFrame >> 5, healFrame & 31);
        }
        int frame = entityData.get(DATA_SLASH_POSE);
        if (socketCast() == com.bich.shenron.combat.CastingSockets.ShenronCast.SLASH && frame >= 0) {
            boolean basic = (frame & (1 << 10)) != 0;
            int previous = (frame >> 5) & 31, current = frame & 31;
            int release = basic ? STRIKE_DURATION - STRIKE_HIT_TICK : InheritedSlashCut.RELEASE;
            float blend = level().isClientSide && level().getGameTime() == slashPoseReceipt ? partial : 1;
            float elapsed = Mth.lerp(blend, previous, current);
            if (previous < release && current >= release && blend < 1) {
                float screenRelease = Math.min(.85F, (release - previous) / (float) (current - previous));
                elapsed = blend <= screenRelease
                        ? Mth.lerp(blend / screenRelease, previous, release)
                        : Mth.lerp((blend - screenRelease) / (1 - screenRelease), release, current);
            }
            return InheritedSlashCut.poseAge(elapsed, release, basic ? STRIKE_DURATION : InheritedSlashCut.DURATION);
        }
        long clock = socketCastId();
        long start = com.bich.shenron.combat.CastingSockets.ShenronCast.startedAt(clock);
        double age = com.bich.shenron.temporal.TemporalEntityTime.time(this) - start
                + temporalRenderPartial(partial);
        return Math.max(0, age * com.bich.shenron.combat.CastingSockets.ShenronCast.playback(clock));
    }

    private static final EntityDataAccessor<Float> DATA_COMBAT_PLAYBACK =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT);
    public float getCombatPlaybackRate(){return isFinalRage()?(isSpecialSkillCasting()?entityData.get(DATA_COMBAT_PLAYBACK):com.bich.shenron.combat.RealityRules.RAGE_PLAYBACK):1F;}
    public void setCombatPlaybackRate(float rate){entityData.set(DATA_COMBAT_PLAYBACK,rate);}
    private boolean finalRageUsed, finalRageHealthWrite;
    private boolean finalRageCleanupPending;

    public enum FinalLifeState { NORMAL, FINAL_RAGE, DEATH_CINEMATIC, DEAD }

    /** Derived from the existing synchronized flags; no second competing state machine. */
    public FinalLifeState getFinalLifeState() {
        if (this.isRemoved() || this.dead) return FinalLifeState.DEAD;
        if (this.isDeathCharging() || this.isDeathLanding() || this.isDeathCinematic())
            return FinalLifeState.DEATH_CINEMATIC;
        return this.isFinalRage() ? FinalLifeState.FINAL_RAGE : FinalLifeState.NORMAL;
    }

    private long finalRageLastWorldTick = Long.MIN_VALUE;
    private DamageSource finalRageSource;
    public boolean isFinalRage() { return this.entityData.get(DATA_FINAL_RAGE); }
    public float getFinalRageProgress(float partial) {
        double elapsed = this.getFinalRageTicks() + Mth.clamp(partial, 0.0F, 1.0F);
        if (this.level().isClientSide && this.isFinalRage()) {
            // Entity metadata can arrive every few ticks; interpolate from the server clock.
            elapsed = Mth.clamp(this.level().getGameTime() - this.entityData.get(DATA_FINAL_RAGE_START)
                    + Mth.clamp(partial, 0.0F, 1.0F), elapsed, elapsed + 3D);
        }
        return com.bich.shenron.combat.RealityRules.rageProgress(elapsed);
    }
    public int getFinalRageTicks() { return this.entityData.get(DATA_FINAL_RAGE_TICKS); }

    /** No attack helper may outlive its cast or the current combat phase. */
    public boolean isCombatSuppressed() {
        if (isRestorationLocked() || punishmentActive()) return true;
        if (this.isCovenantSummoning() || this.isAwakening() || this.isPhase4()
                || this.isDeathCharging() || this.isDeathLanding() || this.isDeathCinematic()) return true;
        if (this.isShadowClone() && this.level() instanceof ServerLevel level) {
            return this.shadowOwner == null
                    || !(level.getEntity(this.shadowOwner) instanceof ShenronBossEntity owner)
                    || !owner.isAlive() || owner.isRemoved()
                    || owner.isAwakening() || owner.isDeathCharging() || owner.isDeathLanding()
                    || owner.isDeathCinematic() || owner.getCombatPhase() != this.shadowOwnerPhase
                    || stalePhase3Formation(owner);
        }
        return false;
    }

    private boolean beginFinalRage(DamageSource source) {
        if (this.level().isClientSide || !this.isPhase5() || this.isShadowClone() || this.finalRageUsed) return false;
        this.finalRageUsed = true;
        this.finalRageSource = source;
        if (source.getEntity() instanceof Player player) this.deathKiller = player.getUUID();
        this.entityData.set(DATA_FINAL_RAGE_START, this.level().getGameTime());
        this.entityData.set(DATA_FINAL_RAGE, true);
        this.entityData.set(DATA_FINAL_RAGE_TICKS, 0);
        this.finalRageLastWorldTick = this.level().getGameTime();
        this.dead = false; this.deathTime = 0;
        this.finalRageHealthWrite = true;
        try { this.setHealthFromBossLogic(1F); } finally { this.finalRageHealthWrite = false; }
        this.setInvulnerable(true);
        this.cancelSpecialsForFinalRage();
        // One last-stand reset at entry only; reload must retain cooldown work already spent.
        java.util.Arrays.fill(this.phase2SkillCooldownTicks, 0);
        this.phase2GlobalSkillCooldownTicks = 0;
        this.phase5Brain.opportunity.reset();
        com.bich.shenron.combat.ShenronFinalRage.track(this);
        if (this.level() instanceof ServerLevel level) level.playSound(null, this.blockPosition(),
                SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.5F, .55F);
        return true;
    }
    /** Only special leases are revoked. Ordinary casts, combos and targets survive. */
    private void cancelSpecialsForFinalRage() {
        // A stale/reloaded awakening must never reclaim AI or full-body ownership during Rage.
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, 0);
        this.entityData.set(DATA_PHASE3_AWAKENING, false);
        this.entityData.set(DATA_AWAKENING_TICKS, 0);
        // A committed Celestial terrain impact keeps its bounded saved work queue.
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortSpecialForBoss(this);
        com.bich.shenron.combat.ShenronAbsoluteCommand.abort(this);
        com.bich.shenron.combat.RealityInversion.abort(this);
        // Offensive Ultimate channels survive Rage entry/reload; death cleanup still owns their end.
        com.bich.shenron.temporal.TemporalDomain.abort(this);
        com.bich.shenron.combat.ShenronStunHandler.release(this);
        this.setTemporalEndTick(this.level().getGameTime());
        this.entityData.set(DATA_ULTIMATE_CASTING, false); this.ultimateCastTicks = 0;
        this.setNoAi(false);
        this.noPhysics = false;
        this.setPhase2FlightMovementLocked(false);
        this.setInvulnerable(true);
    }

    public void advanceFinalRage() {
        if (this.level().isClientSide || !this.isFinalRage()) return;
        long now = this.level().getGameTime();
        if (this.finalRageLastWorldTick == now) return;
        this.finalRageLastWorldTick = now;
        this.entityData.set(DATA_FINAL_RAGE_TICKS, Math.min(
                com.bich.shenron.combat.RealityRules.RAGE_TICKS, this.getFinalRageTicks() + 1));
        this.dead = false; this.deathTime = 0;
        float progress = this.getFinalRageProgress(0);
        this.finalRageHealthWrite = true;
        try { this.setHealthFromBossLogic(com.bich.shenron.combat.RealityRules.rageHealth(this.getMaxHealth(),
                this.getFinalRageTicks())); }
        finally { this.finalRageHealthWrite = false; }
        this.updateBossBar();
        if (progress < 1F) syncHud(null);
        if (progress >= 1F) {
            this.entityData.set(DATA_FINAL_RAGE, false);
            this.enforceCombatAttributes();
            Player killer = this.deathKiller == null ? null : this.level().getPlayerByUUID(this.deathKiller);
            DamageSource source = this.finalRageSource != null ? this.finalRageSource
                    : killer != null ? this.damageSources().playerAttack(killer) : this.damageSources().genericKill();
            this.finalRageSource = null;
            this.beginDeathSequence(source);
        }
    }

    public boolean isDeathCinematic() {
        return this.entityData.get(DATA_DEATH_CINEMATIC);
    }

    public boolean isDeathCharging() {
        return this.entityData.get(DATA_DEATH_CHARGING);
    }

    public int getDeathChargeTicks() {
        return this.entityData.get(DATA_DEATH_CHARGE_TICKS);
    }

    public boolean isDeathLanding() {
        return this.entityData.get(DATA_DEATH_LANDING);
    }

    public int getDeathCinematicTicks() {
        return this.entityData.get(DATA_DEATH_CINEMATIC_TICKS);
    }

    public Vec3 deathOrigin() {
        return new Vec3(this.deathCinematicStartX, this.deathCinematicGroundY, this.deathCinematicStartZ);
    }

    public double deathStartY() { return this.deathCinematicStartY; }
    public Vec3 deathDeparture() { return this.deathDeparture; }
    public float deathDepartureYaw() { return this.deathDepartureYaw; }
    public Vec3 deathRewardOrigin() {
        return Double.isFinite(deathRewardY)
                ? new Vec3(deathCinematicStartX, deathRewardY, deathCinematicStartZ) : deathOrigin();
    }
    public Vec3 deathExperienceOrigin() {
        if (deathXpSocket != null) return deathXpSocket;
        Vec3 feet = deathOrigin().add(0, ShenronDeathCinematic.rise(ShenronDeathCinematic.RELEASE), 0);
        return ShenronDeathHeadSocket.world(feet, this.getYRot(), this.getScale());
    }

    public int deathExperiencePaid() { return this.entityData.get(DATA_DEATH_EXPERIENCE_PAID); }

    public boolean isLastCovenant() {
        return this.isPhase5() && !this.isShadowClone() && this.isDeathCinematic();
    }


    // Server cập nhật trạng thái chiến đấu
    private void updateBossMusicFlag() {
        if (this.level() instanceof ServerLevel realm && realm.dimension().equals(UnknownRealm.KEY)) {
            if (this.isShadowClone() || this.isPhase5Mirror() || this.isCovenantSummoning()
                    || UnknownRealmMusic.latched(realm, this.getUUID())) return;
            LindverEntity body = this.isPhase4() ? this.getPhaseFourLindver() : null;
            if (this.isValidCombatTarget(this.getTarget())
                    || body != null && this.isValidCombatTarget(body.getTarget())) {
                UnknownRealmMusic.start(realm, this);
            }
            return;
        }

        // Bản sao bóng tối không có nhạc riêng
        if (this.isShadowClone()) {

            this.entityData.set(
                    DATA_BOSS_MUSIC_ACTIVE,
                    false
            );

            return;
        }

        LivingEntity target = this.getTarget();

        // Combat against mobs also has listeners (including creative testers).
        // Target validation still excludes allies, creative and spectator targets.
        boolean inCombat = this.isValidCombatTarget(target);
        if (this.isPhase4() && this.level() instanceof ServerLevel level
                && this.tickCount % 20 == 0) {
            LindverEntity body = this.getPhaseFourLindver();
            inCombat = (body != null && body.getTarget() != null
                    && body.getTarget().isAlive())
                    || !level.getEntitiesOfClass(ServerPlayer.class,
                    this.getBoundingBox().inflate(64.0D),
                    p -> p.isAlive() && !p.isSpectator()).isEmpty();
        }

        if (inCombat
                || (this.isAwakening()
                && this.bossMusicGraceTicks > 0)) {

            // 100 tick = 5 giây
            this.bossMusicGraceTicks = 100;

        } else if (this.bossMusicGraceTicks > 0) {

            this.bossMusicGraceTicks--;
        }

        boolean active =
                this.isAlive()
                        && this.bossMusicGraceTicks > 0;

        if (this.entityData.get(DATA_BOSS_MUSIC_ACTIVE) != active) {

            this.entityData.set(
                    DATA_BOSS_MUSIC_ACTIVE,
                    active
            );
        }
    }

    // Thời gian giữ nhạc khi boss tạm mất mục tiêu
    private int bossMusicGraceTicks = 0;
    private java.util.UUID shadowOwner;
    private int shadowOwnerPhase = 2;
    private long phase5MirrorExpiresAt;
    private double phase5MirrorFrozenDamageGrowth = 1.0D;
    // Two persistent slots: unloaded clones still occupy their slot.
    // A clone releases its slot only when it actually dies / is removed.
    private final Set<UUID> ownedPhase2Clones = new HashSet<>();
    private final Set<UUID> ownedPhase3Clones = new HashSet<>();
    // The owner deliberately receives a new token on load; clone tokens persist in ForgeData.
    private final UUID phase3FormationGeneration=UUID.randomUUID();
    private static final String PHASE3_FORMATION="ShenronPhase3Formation";
    private boolean stalePhase3Formation(ShenronBossEntity owner){
        return isPhase3Clone()&&shadowOwnerPhase==3
                &&(!getPersistentData().hasUUID(PHASE3_FORMATION)
                    ||!owner.phase3FormationGeneration.equals(getPersistentData().getUUID(PHASE3_FORMATION)));
    }

    public int getActivePhase2CloneCount(ServerLevel level) {
        if (this.isShadowClone()) return 0;
        // Include legacy clones created before this tracking system was added.
        for (ShenronBossEntity copy : level.getEntitiesOfClass(ShenronBossEntity.class,
                this.getBoundingBox().inflate(96.0D),
                e -> e.isAlive() && e.isShadowClone() && !e.isPhase3Clone()
                        && this.getUUID().equals(e.getShadowOwnerUUID()))) {
            ownedPhase2Clones.add(copy.getUUID());
        }
        ownedPhase2Clones.removeIf(id -> {
            Entity found = level.getEntity(id);
            return found != null && (!(found instanceof ShenronBossEntity c)
                    || !c.isAlive() || !c.isShadowClone() || c.isPhase3Clone()
                    || !this.getUUID().equals(c.getShadowOwnerUUID()));
        });
        return ownedPhase2Clones.size();
    }

    public void registerPhase2Clone(UUID id) {
        if (!this.isShadowClone() && id != null && ownedPhase2Clones.size() < 2) {
            ownedPhase2Clones.add(id);
        }
    }

    /** Preserve unloaded clone slots within the current owner lifetime. */
    public int getActivePhase3CloneCount(ServerLevel level) {
        if (this.isShadowClone()) return 0;
        for (ShenronBossEntity copy : level.getEntitiesOfClass(ShenronBossEntity.class,
                this.getBoundingBox().inflate(96.0D),
                e -> e.isAlive() && e.isPhase3Clone()
                        &&(!usesPhase3Tactics()||!e.stalePhase3Formation(this))
                        && this.getUUID().equals(e.getShadowOwnerUUID()))) {
            ownedPhase3Clones.add(copy.getUUID());
        }
        ownedPhase3Clones.removeIf(id -> {
            Entity found = level.getEntity(id);
            return found != null && (!(found instanceof ShenronBossEntity clone)
                    || !clone.isAlive() || !clone.isPhase3Clone()
                    ||(usesPhase3Tactics()&&clone.stalePhase3Formation(this))
                    || !this.getUUID().equals(clone.getShadowOwnerUUID()));
        });
        return ownedPhase3Clones.size();
    }

    public void registerPhase3Clone(UUID id) {
        if (!this.isShadowClone() && id != null && ownedPhase3Clones.size() < 4
                &&ownedPhase3Clones.add(id)&&usesPhase3Tactics()){
            // Reuse the vacant slot, including when another clone is unloaded.
            for(int slot=0;slot<4;slot++){
                String key="ShenronPhase3FormationSlot"+slot;
                if(getPersistentData().hasUUID(key)&&ownedPhase3Clones.contains(getPersistentData().getUUID(key)))continue;
                getPersistentData().putUUID(key,id);
                if(level() instanceof ServerLevel server&&server.getEntity(id) instanceof ShenronBossEntity copy){
                    copy.getPersistentData().putInt("ShenronPhase3Slot",slot);
                    copy.getPersistentData().putInt("ShenronPhase3Role",slot%3);
                }
                break;
            }
        }
    }

    private void unregisterFromShadowOwner() {
        if (!this.isShadowClone() || this.shadowOwner == null
                || !(this.level() instanceof ServerLevel level)) return;
        if (level.getEntity(this.shadowOwner) instanceof ShenronBossEntity owner) {
            owner.ownedPhase2Clones.remove(this.getUUID());
            owner.ownedPhase3Clones.remove(this.getUUID());
        }
    }
    /** Bounded registered formation lookup; never scans entities during skill selection. */
    public java.util.List<ShenronBossEntity> phase3CombatClones() {
        if(!(level() instanceof ServerLevel level))return java.util.List.of();
        java.util.List<ShenronBossEntity> result=new java.util.ArrayList<>(4);
        for(UUID id:java.util.List.copyOf(ownedPhase3Clones))
            if(level.getEntity(id) instanceof ShenronBossEntity copy&&copy.isAlive()&&!copy.isRemoved()
                    &&copy.isPhase3Clone()&&getUUID().equals(copy.getShadowOwnerUUID()))result.add(copy);
        return result;
    }

    /** Server-owned cosmetic departure event. Does not deal damage or grant XP. */
    public void dissipateShadowClone() {
        if (!this.isShadowClone() || this.level().isClientSide) return;
        this.emitShadowCloneDissolve();
        if (this.isPhase5Mirror()) com.bich.shenron.combat.ShenronPhase5Mirror.release(this);
        this.unregisterFromShadowOwner();
        this.discard();
    }

    private void emitShadowCloneDissolve() {
        if (this.isPhase5Mirror() || !(this.level() instanceof ServerLevel level)) return;
        if (this.isPhase3Clone()) {
            // One soul-dissolve mesh; Phase-2's original FX is untouched.
            level.sendParticles(new com.bich.shenron.particle.Phase3CloneOptions(
                            this.getId(), com.bich.shenron.particle.Phase3CloneOptions.DISSOLVE),
                    this.getX(), this.getY(), this.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            return;
        }
        level.sendParticles(com.bich.shenron.registry.ModParticles.SHADOW_CLONE_RING.get(),
                this.getX(), this.getY() + 0.13D, this.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(com.bich.shenron.registry.ModParticles.SHADOW_CLONE_SHARD.get(),
                this.getX(), this.getY() + this.getBbHeight() * 0.52D, this.getZ(),
                18, 0.55D, this.getBbHeight() * 0.45D, 0.55D, 0.065D);
    }

    public boolean isShadowClone() {
        return this.entityData.get(DATA_SHADOW_CLONE);
    }

    public boolean isPhase3Clone() {
        return this.isShadowClone() && this.entityData.get(DATA_PHASE3_SHADOW_CLONE);
    }

    public boolean isPhase5Mirror() {
        return this.entityData.get(DATA_PHASE5_MIRROR);
    }

    public boolean canUseFullPhase5Skills() {
        return this.isPhase5() && !this.isCombatSuppressed()
                && !this.isDeathCharging() && !this.isDeathLanding() && !this.isDeathCinematic()
                && (!this.isShadowClone() || this.isPhase5Mirror());
    }

    public long getPhase5MirrorExpiresAt() { return phase5MirrorExpiresAt; }
    /** Skill-8 copies borrow offensive, uncharged Phase-5 spells without gaining full boss privileges. */
    public boolean canUsePhase5Offense() {
        return canUseFullPhase5Skills() || isPhase5() && isPhase3Clone() && !isCombatSuppressed()
                && !isDeathCharging() && !isDeathLanding() && !isDeathCinematic();
    }

    /** Exact Phase-5 duplicate. Other Phase-2/3 shadow variants remain unchanged. */
    public void initializePhase5Mirror(ShenronBossEntity original, LivingEntity focus, long expiresAt) {
        if (this.level().isClientSide || original == null || original.isShadowClone()
                || !original.isPhase5() || expiresAt <= this.level().getGameTime()) return;
        this.entityData.set(DATA_SHADOW_CLONE, true);
        this.entityData.set(DATA_PHASE3_SHADOW_CLONE, false);
        this.entityData.set(DATA_PHASE5_MIRROR, true);
        this.entityData.set(DATA_PHASE, PHASE_FIVE);
        this.xpReward = 0;
        this.shadowOwner = original.getUUID();
        this.shadowOwnerPhase = PHASE_FIVE;
        this.phase5MirrorExpiresAt = expiresAt;
        this.phase5MirrorFrozenDamageGrowth = original.getAttackGrowthMultiplier();
        this.aliveGrowthTicks = original.aliveGrowthTicks;
        this.voidRageActive = original.voidRageActive;
        this.enforceMaximumHealth();
        copyShadowAttribute(original, Attributes.ATTACK_DAMAGE, 1.0F);
        copyShadowAttribute(original, Attributes.MOVEMENT_SPEED, 1.0F);
        copyShadowAttribute(original, Attributes.FLYING_SPEED, 1.0F);
        copyShadowAttribute(original, Attributes.ATTACK_SPEED, 1.0F);
        copyShadowAttribute(original, Attributes.ATTACK_KNOCKBACK, 1.0F);
        copyShadowAttribute(original, Attributes.ARMOR, 1.0F);
        copyShadowAttribute(original, Attributes.ARMOR_TOUGHNESS, 1.0F);
        copyShadowAttribute(original, Attributes.KNOCKBACK_RESISTANCE, 1.0F);
        copyShadowAttribute(original, Attributes.SCALE, 1.0F);
        this.entityData.set(DATA_SHIELD, original.getShield());
        this.setHealthFromBossLogic(original.getHealth());
        this.setTargetFromBossLogic(focus);
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.setAirborne(true);
        this.ensurePhase2FlightNavigation();
        this.setPersistenceRequired();
    }

    public java.util.UUID getShadowOwnerUUID() {
        return shadowOwner;
    }

    public float getAttackOutputScale() {
        return isPhase5Mirror() ? 1.0F : isPhase3Clone() ? PHASE3_SHADOW_STATS_FACTOR
                : (isShadowClone() ? SHADOW_STATS_FACTOR : 1.0F);
    }

    /** Clone keeps the phase-2 combat brain, but never gains the original's shield. */
    public void initializeShadowClone(ShenronBossEntity original) {
        if (this.level().isClientSide || original.isShadowClone()) return;
        this.entityData.set(DATA_SHADOW_CLONE, true);
        this.xpReward = 0;
        this.entityData.set(DATA_PHASE3_SHADOW_CLONE, false);
        this.entityData.set(DATA_PHASE, original.isPhase3() ? PHASE_THREE : PHASE_TWO);
        this.shadowOwner = original.getUUID();
        this.shadowOwnerPhase = original.getCombatPhase();
        this.getPersistentData().putLong("ShenronPhase2ShadowExpiresAt",
                this.level().getGameTime() + ShenronTacticalRules.Phase2.SHADOW_LIFETIME);
        this.aliveGrowthTicks = original.aliveGrowthTicks;
        this.entityData.set(DATA_SHIELD, 0.0F);
        this.enforceMaximumHealth();
        copyShadowAttribute(original, Attributes.ATTACK_DAMAGE, SHADOW_STATS_FACTOR);
        copyShadowAttribute(original, Attributes.MOVEMENT_SPEED, SHADOW_STATS_FACTOR);
        copyShadowAttribute(original, Attributes.FLYING_SPEED, SHADOW_STATS_FACTOR);
        copyShadowAttribute(original, Attributes.ARMOR, SHADOW_STATS_FACTOR);
        copyShadowAttribute(original, Attributes.KNOCKBACK_RESISTANCE, SHADOW_STATS_FACTOR);
        this.setHealthFromBossLogic(this.getMaxHealth());
        this.setTargetFromBossLogic(original.getTarget());
        this.setNoGravity(true);
        this.setAirborne(true);
        this.ensurePhase2FlightNavigation();
    }

    /** Phase 3 skill 8: four larger, faster and stronger attack-only shadows. */
    public void initializePhase3Clone(ShenronBossEntity original) {
        if (this.level().isClientSide || (original.isShadowClone() && !original.isPhase5Mirror())
                || !original.hasAdvancedCombatSkills()) return;
        this.entityData.set(DATA_SHADOW_CLONE, true);
        this.xpReward = 0;
        this.entityData.set(DATA_PHASE3_SHADOW_CLONE, true);
        this.entityData.set(DATA_PHASE, original.isPhase5() ? PHASE_FIVE : PHASE_THREE);
        this.shadowOwner = original.getUUID();
        this.shadowOwnerPhase = original.getCombatPhase();
        this.getPersistentData().putLong("ShenronPhase2ShadowExpiresAt",
                this.level().getGameTime() + ShenronTacticalRules.Phase2.SHADOW_LIFETIME);
        if(original.getCombatPhase()==3)getPersistentData().putUUID(PHASE3_FORMATION,original.phase3FormationGeneration);
        // Inherit the owner's growth before applying the clone damage factor.
        this.aliveGrowthTicks = original.aliveGrowthTicks;
        this.entityData.set(DATA_SHIELD, 0.0F);
        this.enforceMaximumHealth();
        copyShadowAttribute(original, Attributes.ATTACK_DAMAGE, PHASE3_SHADOW_STATS_FACTOR);
        copyShadowAttribute(original, Attributes.MOVEMENT_SPEED, 1.20F);
        copyShadowAttribute(original, Attributes.FLYING_SPEED, 1.20F);
        copyShadowAttribute(original, Attributes.ARMOR, 0.0F);
        copyShadowAttribute(original, Attributes.KNOCKBACK_RESISTANCE,
                PHASE3_SHADOW_STATS_FACTOR);
        AttributeInstance scale = this.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(1.5D);
        this.setHealthFromBossLogic(this.getMaxHealth());
        this.setTargetFromBossLogic(original.getTarget());
        this.setNoGravity(true);
        this.setAirborne(true);
        this.ensurePhase2FlightNavigation();
    }

    private void copyShadowAttribute(ShenronBossEntity original,
                                     net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
                                     float factor) {
        AttributeInstance instance = this.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(original.getAttributeValue(attribute) * factor);
        }
    }

    private final com.bich.shenron.entity.ai.ShenronCombatMemory combatMemory =
            new com.bich.shenron.entity.ai.ShenronCombatMemory();
    private int tacticalIdleTicks;
    private int tacticalMemoryPhase = -1;
    private UUID tacticalSlashTarget;
    private int tacticalSlashUntil;
    private com.bich.shenron.entity.ai.ShenronPhase1TacticalRules.Action lastPhase1Action;
    private final java.util.Map<Integer,com.bich.shenron.combat.SkillCoverage> phaseCoverage=new java.util.HashMap<>();
    public com.bich.shenron.combat.SkillCoverage getSkillCoverage(){
        if(isPhase1())return phase1Brain.coverage();
        return phaseCoverage.computeIfAbsent(getCombatPhase(),key->new com.bich.shenron.combat.SkillCoverage());
    }
    private final ShenronPhase1TacticalRules phase1Brain=new ShenronPhase1TacticalRules();
    private final ShenronTacticalRules.Phase2 phase2Brain=new ShenronTacticalRules.Phase2();
    private final ShenronTacticalRules.Phase3 phase3Brain=new ShenronTacticalRules.Phase3();
    private final ShenronTacticalRules.Phase5 phase5Brain=new ShenronTacticalRules.Phase5();
    private Vec3 phase3AimPoint;
    private int phase3NextGroupAttack;
    public boolean usesPhase3Tactics(){return getCombatPhase()==3&&!isAwakening()
            &&(!isShadowClone()||shadowOwnerPhase==3)&&!com.bich.shenron.command.ForceSkillTest.active(this);}
    public boolean usesPhase5Tactics(){return isPhase5()&&!isAwakening()&&!isCombatSuppressed()
            &&!com.bich.shenron.command.ForceSkillTest.active(this);}
    public boolean usesBattlefieldTactics(){return usesPhase3Tactics()||usesPhase5Tactics();}
    public boolean usesTacticalController(){return usesPhase2Tactics()||usesBattlefieldTactics();}
    public ShenronTacticalRules.Phase2 getCombatBrain(){return usesPhase5Tactics()?phase5Brain:usesPhase3Tactics()?phase3Brain:phase2Brain;}
    public ShenronTacticalRules.Phase5 getPhase5Brain(){return phase5Brain;}
    public ShenronTacticalRules.Phase3 getPhase3Brain(){return phase3Brain;}
    public Vec3 getPhase3AimPoint(){return usesBattlefieldTactics()?phase3AimPoint:null;}
    public void setPhase3AimPoint(Vec3 point){phase3AimPoint=point;}
    public int getPhase3CloneRole(){return getPersistentData().getInt("ShenronPhase3Role");}
    public boolean phase3GroupReady(){
        if(!usesBattlefieldTactics())return true;
        ShenronBossEntity owner=this;
        if(isShadowClone()){
            if(!(level() instanceof ServerLevel server)||shadowOwner==null
                    ||!(server.getEntity(shadowOwner) instanceof ShenronBossEntity original))return false;
            owner=original;
            if((!owner.usesBattlefieldTactics()&&!com.bich.shenron.command.ForceSkillTest.active(owner))
                    ||owner.isCombatSuppressed()||owner.isUltimateCasting()||stalePhase3Formation(owner))return false;
            // A bounded owner preparation window reserves the formation's control budget.
            // Copies keep moving; their existing fields retain their native lifetime.
            if(owner.getCombatBrain().opportunity.window())return false;
            String active=ShenronPhase2CombatGoal.getActiveSkillName(owner);
            if(isPhase5Mirror()&&"MIRROR".equals(owner.phase5Brain.combo())
                    &&("VOID_ORB".equals(owner.phase5Brain.next())||active.equals("VOID_ORB")))return false;
            if(ShenronTacticalRules.Phase3.controlSkill(active)||active.equals("GIANT_SWORD"))return false;
            if(usesPhase5Tactics()&&(com.bich.shenron.combat.ShenronPhase5Rules.ultimate(active)
                    ||com.bich.shenron.combat.ShenronPhase5Rules.hardControl(active)
                    ||active.equals("ABSOLUTE_COMMAND")))return false;
        }
        return owner.isAlive()&&owner.tickCount>=owner.phase3NextGroupAttack;
    }
    public boolean claimPhase3Attack(){
        if(!usesBattlefieldTactics())return true;
        if(!phase3GroupReady())return false;
        ShenronBossEntity owner=isShadowClone()?(ShenronBossEntity)((ServerLevel)level()).getEntity(shadowOwner):this;
        owner.phase3NextGroupAttack=owner.tickCount+ShenronTacticalRules.Phase3.GROUP_INTERVAL;
        return true;
    }
    private int nextPhase2Sample,phase2NextShadowAttack;
    private Vec3 phase2LastSeen,phase2CommittedAim;
    private UUID phase2ObservedTarget;
    public Vec3 getPhase2CommittedAim(){return usesTacticalController()?phase2CommittedAim:null;}
    public void setPhase2CommittedAim(Vec3 aim){phase2CommittedAim=aim;}
    public boolean usesPhase2Tactics(){return getCombatPhase()==2&&!isAwakening()
            &&(!isShadowClone()||shadowOwnerPhase==2)
            &&!com.bich.shenron.command.ForceSkillTest.active(this);}
    public ShenronTacticalRules.Phase2 getPhase2Brain(){return phase2Brain;}
    public Vec3 getPhase2LastSeen(){return phase2LastSeen;}
    public int getPhase2ShadowRole(){return getPersistentData().getInt("ShenronPhase2Flank");}
    public boolean claimPhase2ShadowAttack(){
        if(!usesPhase2Tactics()||!isShadowClone())return true;
        if(!(level() instanceof ServerLevel server)||shadowOwner==null
                ||!(server.getEntity(shadowOwner) instanceof ShenronBossEntity owner)||!owner.usesPhase2Tactics()
                ||!owner.isAlive()||owner.isCombatSuppressed()||owner.isUltimateCasting()
                ||owner.tickCount<owner.phase2NextShadowAttack)return false;
        String skill=ShenronPhase2CombatGoal.getActiveSkillName(owner);
        if(skill.equals("VOID_GRASP")||skill.equals("AREA_CURSE")||skill.equals("ABYSS_NOVA")||skill.equals("GIANT_SWORD"))return false;
        owner.phase2NextShadowAttack=owner.tickCount+ShenronTacticalRules.Phase2.SHADOW_INTERVAL;return true;
    }
    private void samplePhase2(LivingEntity focus){
        if(tickCount<nextPhase2Sample)return;nextPhase2Sample=tickCount+ShenronTacticalRules.Phase2.SAMPLE_TICKS;
        if(!focus.getUUID().equals(phase2ObservedTarget)){
            phase2ObservedTarget=focus.getUUID();phase2LastSeen=null;
        }
        boolean sight=hasLineOfSight(focus);
        Vec3 delta=focus.position().subtract(position()),radial=delta.multiply(1,0,1).normalize();
        Vec3 motion=sight?focus.getDeltaMovement():Vec3.ZERO;
        if(!Double.isFinite(motion.lengthSqr()))motion=Vec3.ZERO;
        boolean healing=sight&&focus.isUsingItem()&&(focus.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.EAT
                ||focus.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.DRINK);
        if(sight){
            phase2LastSeen=focus.position();double lateral=motion.x*radial.z-motion.z*radial.x;
            combatMemory.observeHabits(focus.getUUID(),tickCount,Math.abs(lateral)>.06?Math.signum(lateral):0,
                    motion.dot(radial)>.06,healing,motion.horizontalDistanceSqr()<.0025);
        }
        var context=new ShenronTacticalRules.Situation(delta.length(),Math.sqrt(delta.horizontalDistanceSqr()),delta.y,sight,
                getHealth()/Math.max(1F,getMaxHealth()),getShieldRatio(),sight&&focus.isBlocking(),
                motion.horizontalDistanceSqr()>.01,!focus.onGround()&&Math.abs(delta.y)>2,
                combatMemory.profile(focus.getUUID(),tickCount));
        if(usesPhase3Tactics())phase3Brain.evidence(focus.getAbsorptionAmount()>0,
                combatMemory.rangedPressure(focus.getUUID(),tickCount));
        if(usesPhase5Tactics()){
            phase5Brain.evidence(focus.getAbsorptionAmount()>0,combatMemory.rangedPressure(focus.getUUID(),tickCount));
            phase5Brain.sovereignEvidence(isFinalRage(),healing,sight?focus.getArmorValue():0);
        }
        getCombatBrain().observe(focus.getUUID(),context,combatMemory.habits(focus.getUUID(),tickCount),healing,
                ShenronStunHandler.isStunned(focus),phase1AngleTo(focus),isComboAttackActive()||isSpecialSkillCasting()||isUltimateCasting(),
                hasCounterattackRequest(),tickCount);
    }
    private ShenronPhase1TacticalRules.Context phase1Context;
    private int nextPhase1Sample;
    private Vec3 phase1Aim, phase1AttackOrigin, phase1LastSeen;
    private float phase1LockedYaw;
    private float phase1FacingYaw;
    private int phase1TurnTick=Integer.MIN_VALUE;
    private boolean phase1AimLocked;
    private float phase1ObservedHealth=Float.NaN;

    public ShenronPhase1TacticalRules getPhase1Brain(){return phase1Brain;}
    public Vec3 getPhase1CommittedAim(){return isPhase1()&&phase1AimLocked?phase1Aim:null;}
    public Vec3 getPhase1LastSeen(){return phase1LastSeen;}
    public boolean wantsPhase1Teleport(){return isPhase1()&&phase1Brain.teleport()!=ShenronPhase1TacticalRules.Teleport.NONE;}
    public boolean phase1EscapeTeleport(){return phase1Brain.teleport()==ShenronPhase1TacticalRules.Teleport.ESCAPE;}
    public void phase1TeleportStarted(){phase1Brain.teleportStarted(tickCount);}
    public void phase1TeleportFinished(boolean landed,boolean escape){phase1Brain.teleportFinished(tickCount,landed,escape);}

    private double phase1AngleTo(LivingEntity focus){
        float yaw=(float)Math.toDegrees(Math.atan2(-(focus.getX()-getX()),focus.getZ()-getZ()));
        return Math.abs(Mth.wrapDegrees(yaw-getYRot()));
    }
    /** Navigation may face a strafe waypoint; combat facing advances only once per entity tick. */
    private void turnPhase1Toward(float yaw){
        if(phase1TurnTick==Integer.MIN_VALUE)phase1FacingYaw=getYRot();
        if(phase1TurnTick!=tickCount){
            phase1FacingYaw=Mth.approachDegrees(phase1FacingYaw,yaw,(float)ShenronPhase1TacticalRules.TURN_RATE);
            phase1TurnTick=tickCount;
        }
        setYRot(phase1FacingYaw);yBodyRot=phase1FacingYaw;setYHeadRot(phase1FacingYaw);
    }
    private void samplePhase1(LivingEntity focus){
        if(tickCount<nextPhase1Sample)return;
        nextPhase1Sample=tickCount+ShenronPhase1TacticalRules.SAMPLE_INTERVAL;
        boolean same=phase1Context!=null&&phase1Context.target().equals(focus.getUUID());
        if(!same){phase1LastSeen=null;phase1ObservedHealth=Float.NaN;}
        boolean visible=hasLineOfSight(focus);
        if(visible)phase1LastSeen=focus.position();
        Vec3 radial=focus.position().subtract(position()).multiply(1,0,1).normalize();
        Vec3 motion=visible?focus.getDeltaMovement():Vec3.ZERO;
        if(!Double.isFinite(motion.lengthSqr()))motion=Vec3.ZERO;
        double retreat=motion.dot(radial),side=motion.x*radial.z-motion.z*radial.x;
        boolean healing=focus.isUsingItem()&&(focus.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.EAT
                ||focus.getUseItem().getUseAnimation()==net.minecraft.world.item.UseAnim.DRINK);
        healing|=same&&Float.isFinite(phase1ObservedHealth)&&focus.getHealth()>phase1ObservedHealth+.01F;
        if(visible)phase1ObservedHealth=focus.getHealth();
        boolean facing=focus.getLookAngle().dot(position().subtract(focus.position()).normalize())>.1;
        if(visible)combatMemory.observePhase1(focus.getUUID(),tickCount,Math.signum(side)*(Math.abs(side)>.06?1:0),
                retreat>.06,healing,motion.horizontalDistanceSqr()<.0025);
        var habits=combatMemory.habits(focus.getUUID(),tickCount);
        var learned=combatMemory.profile(focus.getUUID(),tickCount);
        phase1Context=new ShenronPhase1TacticalRules.Context(focus.getUUID(),distanceTo(focus),focus.getY()-getY(),
                visible,isWithinMeleeAttackRange(focus),phase1AngleTo(focus),
                getHealth()/Math.max(1F,getMaxHealth()),getShieldRatio(),(visible&&focus.isBlocking()&&facing)||learned.blocking()>=.35,
                motion.horizontalDistanceSqr()>.01,retreat>.06||habits.retreating()>.4,
                (visible&&healing)||habits.healing()>.35,habits.still()>.35,learned.dodges(),habits.lateralBias(),
                canStartRestoration(),isComboAttackActive()||isSpecialSkillCasting());
        phase1Brain.update(phase1Context,tickCount,getRandom().nextDouble());
    }

    private boolean beginPhase1Decision(){
        var action=phase1Brain.offered();LivingEntity focus=getTarget();
        if(action==null||phase1Context==null||!isAlive()||isCombatSuppressed()||!isValidCombatTarget(focus)
                ||!focus.getUUID().equals(phase1Context.target())||attackTicksRemaining>0||comboRecoveryTicks>0)return false;
        if (action == ShenronPhase1TacticalRules.Action.PHASE1_HEAL) {
            if (distanceTo(focus) < ShenronPhase1TacticalRules.SAFE_HEAL_RANGE
                    || distanceTo(focus) > ShenronPhase1TacticalRules.RANGED_RANGE
                    || ShenronStunHandler.isStunned(focus) || !canStartRestoration()) return false;
            phase1Brain.coverage().attempted(action.name());
            if (!restoration.begin(false)) {
                phase1Brain.coverage().failed(action.name(), "NO_RESTORATION_SITE");
                return false;
            }
            phase1Brain.started(action, phase1Context, tickCount);
            phase1Brain.coverage().release(action.name(), level().getGameTime());
            return true;
        } else if(!hasLineOfSight(focus)||distanceTo(focus)>ShenronPhase1TacticalRules.RANGED_RANGE)return false;
        if(action==ShenronPhase1TacticalRules.Action.VOID_SLASH
                &&(!isWithinMeleeAttackRange(focus)||phase1AngleTo(focus)>ShenronPhase1TacticalRules.START_ANGLE))return false;
        comboQueue.clear();comboFinisherArmed=false;
        phase1Brain.coverage().attempted(action.name());
        startAttack(AttackType.valueOf(action.name()),false);
        if(attackTicksRemaining<=0){phase1Brain.coverage().failed(action.name(),"NATIVE_START_REJECTED");return false;}
        phase1Brain.started(action,phase1Context,tickCount);
        phase1Brain.coverage().state(action.name()).lastCommittedAt=level().getGameTime();return true;
    }

    public com.bich.shenron.entity.ai.ShenronCombatMemory getCombatMemory() { return combatMemory; }

    private boolean usesPhase123Tactics() {
        return com.bich.shenron.entity.ai.ShenronTacticalRules.enabled(getCombatPhase())||usesPhase5Tactics();
    }

    private void clearPhase123Tactics() {
        phase5Brain.reset();
        phase3Brain.reset();phase3AimPoint=null;
        phase2Brain.reset();phase2LastSeen=null;phase2CommittedAim=null;nextPhase2Sample=0;
        phase1Brain.reset();phase1Context=null;phase1Aim=null;phase1LastSeen=null;nextPhase1Sample=0;phase1TurnTick=Integer.MIN_VALUE;
        combatMemory.clear();
        tacticalSlashTarget = null;
        tacticalIdleTicks = 0;
        lastPhase1Action = null;
        ShenronPhase2CombatGoal.resetTactics(this);
    }

    /** Called before vanilla's scheduler, so both combat goals see the same sample. */
    private void tickPhase123Tactics() {
        if ((!usesPhase123Tactics() && !canUseFullPhase5Skills()) || !isAlive() || isRemoved()
                || isDeathCharging() || isDeathLanding() || isDeathCinematic()) {
            if (tacticalMemoryPhase >= 0) clearPhase123Tactics();
            tacticalMemoryPhase = -1;
            return;
        }
        if (tacticalMemoryPhase != getCombatPhase()) {
            phase5Brain.reset();
            phase3Brain.reset();phase3AimPoint=null;
            phase2Brain.reset();phase2LastSeen=null;phase2CommittedAim=null;nextPhase2Sample=0;
            phase1Brain.reset();phase1Context=null;nextPhase1Sample=0;
            tacticalSlashTarget = null;
            combatMemory.cancelMelee();
            ShenronPhase2CombatGoal.resetTactics(this);
            tacticalMemoryPhase = getCombatPhase();
        }
        if (isAwakening() || isNoAi() || ShenronStunHandler.isStunned(this)) {
            if(isAwakening()||usesPhase2Tactics())phase2Brain.reset();
            if(isAwakening())phase3Brain.reset();else if(usesPhase3Tactics())phase3Brain.lostTarget(tickCount);
            if((isPhase1()||isAwakening())&&!com.bich.shenron.command.ForceSkillTest.active(this))phase1Brain.reset();
            tacticalSlashTarget = null;
            combatMemory.cancelMelee();
            return;
        }
        LivingEntity focus = getTarget();
        if (!isValidCombatTarget(focus) || focus.level() != level() || distanceToSqr(focus) > 96 * 96) {
            if(usesTacticalController()){getCombatBrain().lostTarget(tickCount);phase2LastSeen=null;nextPhase2Sample=0;}
            if(isPhase1()){phase1Brain.lostTarget();phase1Context=null;phase1LastSeen=null;nextPhase1Sample=0;}
            tacticalSlashTarget = null;
            combatMemory.expire(tickCount);
            if (++tacticalIdleTicks == 200) clearPhase123Tactics();
            return;
        }
        tacticalIdleTicks = 0;
        boolean usingRanged = focus.isUsingItem()
                && (focus.getUseItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                    || focus.getUseItem().getItem() instanceof net.minecraft.world.item.TridentItem);
        if((!isPhase1()&&!usesTacticalController())||hasLineOfSight(focus))combatMemory.observe(focus.getUUID(), tickCount, focus.isBlocking(), usingRanged,
                !focus.onGround() && (focus.isFallFlying() || focus.getY() - getY() > 2.5D));
        if(isPhase1())samplePhase1(focus);
        else if(usesTacticalController()){samplePhase2(focus);if(hasTacticalSlashRequest())tryTacticalSlash();}
        else if (hasTacticalSlashRequest()) tryTacticalSlash();
    }

    public void queueTacticalSlash(LivingEntity focus) {
        if (!usesPhase123Tactics() || !isValidCombatTarget(focus) || getTarget() != focus) return;
        tacticalSlashTarget = focus.getUUID();
        tacticalSlashUntil = tickCount + 35;
        openSpecialComboBreakWindow(isVoidRage() ? 3 : 7);
    }

    public boolean hasTacticalSlashRequest() {
        if (tacticalSlashTarget != null && (tickCount > tacticalSlashUntil
                || !usesPhase123Tactics() || !isValidCombatTarget(getTarget())
                || !tacticalSlashTarget.equals(getTarget().getUUID()) || isAwakening()
                || ShenronStunHandler.isStunned(this) || specialComboInterrupted)) {
            tacticalSlashTarget = null;
            consumeSpecialComboInterrupted();
        }
        return tacticalSlashTarget != null;
    }

    private boolean tryTacticalSlash() {
        if (!hasTacticalSlashRequest() || isSpecialSkillCasting() || isUltimateCasting()
                || attackTicksRemaining > 0 || comboRecoveryTicks > 0) return false;
        LivingEntity focus = getTarget();
        if (!hasLineOfSight(focus) || !isWithinMeleeAttackRange(focus)) return false;
        if(usesTacticalController()&&(!getCombatBrain().ready(tickCount)||phase1AngleTo(focus)>ShenronPhase1TacticalRules.START_ANGLE
                ||!claimPhase2ShadowAttack()||!claimPhase3Attack()))return false;
        tacticalSlashTarget = null;
        comboQueue.clear();
        comboFinisherArmed = false;
        startAttack(AttackType.VOID_SLASH, false);
        if(usesTacticalController())getCombatBrain().started("BASIC",tickCount);
        return true;
    }

    // Phase 2/3 switch between ground and aerial brains instead of hovering forever.
    private boolean flightNavigationInstalled;
    private boolean landingRequested;
    private int flightModeUntilTick;
    private int nextFlightDecisionTick;
    private int nextFlightDestinationTick;
    private int nextFlightTargetSearchTick;
    private int flightStuckTicks;
    private Vec3 previousFlightCheckPosition;
    private static final int TARGET_REASSESS_INTERVAL = 6;
    private static final double TACTICAL_TARGET_RANGE_SQR = 96.0D * 96.0D;
    private static final double PURSUIT_TELEPORT_TRIGGER_SQR = 28.0D * 28.0D;
    private static final double PURSUIT_TELEPORT_MIN_DISTANCE = 5.0D;
    private static final double PURSUIT_TELEPORT_MAX_DISTANCE = 8.5D;
    private static final int PURSUIT_TELEPORT_COOLDOWN_TICKS = 12;
    private static final int PURSUIT_RETRY_COOLDOWN_TICKS = 4;
    private static final int[] PURSUIT_HEIGHT_OFFSETS = {0, 1, -1, 2, -2, 3, -3};
    private final Map<UUID, Double> combatThreat = new HashMap<>();
    private int nextTacticalTargetTick;
    private int pursuitTeleportCooldownTicks;
    private int pursuitNoLineOfSightTicks;
    private int pursuitStuckTicks;
    private Vec3 previousPursuitCheckPosition;
    // Khac voi lastAttackerTarget, khoa nay duoc tao ca khi Boss tu phat hien
    // nguoi choi. UUID duoc giu qua unload/doi chieu va chi bo khi muc tieu chet.
    private LivingEntity relentlessPursuitTarget;
    private UUID relentlessPursuitTargetUuid;
    private boolean relentlessPursuitTargetIsPlayer;
    private int targetMutationAuthorizationDepth;
    private static final TicketType<UUID> PURSUIT_CHUNK_TICKET =
            TicketType.create("shenronvoid_pursuit", UUID::compareTo, 100);
    private boolean ownsPursuitForcedChunk;
    // Old saves used persistent /forceload chunks. New leases are UUID-owned
    // and expire after five seconds without a refresh, including at shutdown.
    private boolean pursuitUsesRegionTicket;
    private long pursuitForcedChunk = Long.MIN_VALUE;
    private String pursuitForcedChunkDimension = "";

    private void ensurePhase2FlightNavigation() {
        if (!this.isPhase2() || this.flightNavigationInstalled) return;
        this.getNavigation().stop();
        this.navigation = new FlyingPathNavigation(this, this.level());
        this.navigation.setCanFloat(true);
        this.moveControl = createCombatFlightControl();
        this.flightNavigationInstalled = true;
        this.nextFlightDestinationTick = 0;
        this.previousFlightCheckPosition = this.position();
        this.flightStuckTicks = 0;
        this.setNoGravity(true);
    }

    private void ensureGroundNavigation() {
        if (!this.flightNavigationInstalled) {
            this.setNoGravity(false);
            setAirborne(false);
            return;
        }
        this.getNavigation().stop();
        this.navigation = new GroundPathNavigation(this, this.level());
        this.navigation.setCanFloat(true);
        this.moveControl = new MoveControl(this);
        this.flightNavigationInstalled = false;
        this.nextFlightDestinationTick = 0;
        this.previousFlightCheckPosition = this.position();
        this.flightStuckTicks = 0;
        this.setNoGravity(false);
        setAirborne(false);
    }

    private void setAirborne(boolean airborne) {
        if (!this.level().isClientSide) {
            this.entityData.set(DATA_AIRBORNE, airborne);
        }
    }

    public boolean isAirborne() {
        return this.entityData.get(DATA_AIRBORNE);
    }

    private void beginTacticalFlight() {
        this.landingRequested = false;
        ensurePhase2FlightNavigation();
        setAirborne(true);
        this.setNoGravity(true);
        this.setDeltaMovement(this.getDeltaMovement().x, 0.28D,
                this.getDeltaMovement().z);
        this.flightModeUntilTick = this.tickCount + 90 + this.getRandom().nextInt(71);
        this.nextFlightDecisionTick = this.tickCount + 35;
    }

    private void beginTacticalLanding() {
        if (!this.flightNavigationInstalled) return;
        if (usesPhase123Tactics() && !canLandSafely()) return;
        this.landingRequested = true;
        this.getNavigation().stop();
        this.setNoGravity(false);
        this.nextFlightDecisionTick = this.tickCount + 30;
    }

    /** Called after the goal scheduler: steer with the aerial controller, never a ground velocity override. */
    /** Navigation owns velocity; an active cast owns facing, including in flight. */
    private FlyingMoveControl createCombatFlightControl() {
        return new FlyingMoveControl(this, 24, true) {
            @Override
            public void tick() {
                boolean castOwnsFacing = isBasicAttackMovementLocked() || isSpecialSkillCasting()
                        || isUltimateCasting();
                float yaw = getYRot();
                float body = yBodyRot;
                float head = getYHeadRot();
                super.tick();
                if (castOwnsFacing) {
                    setYRot(yaw);
                    setYBodyRot(body);
                    setYHeadRot(head);
                }
            }
        };
    }

    private void tickPhase2Flight() {
        if (!this.isPhase2() || this.isAwakening()) return;

        if (this.isShadowClone() && !this.flightNavigationInstalled) {
            beginTacticalFlight();
        }

        if (usesPhase123Tactics() && (phase2FlightMovementLocked || isUltimateCasting()
                || isNoAi() || ShenronStunHandler.isStunned(this))) {
            getNavigation().stop();
            getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0.0D);
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (this.landingRequested) {
            this.getNavigation().stop();
            this.setNoGravity(false);
            Vec3 motion = this.getDeltaMovement();
            this.setDeltaMovement(motion.x * 0.72D,
                    Math.min(motion.y, -0.08D), motion.z * 0.72D);
            if (this.onGround()) {
                this.landingRequested = false;
                ensureGroundNavigation();
                this.setDeltaMovement(Vec3.ZERO);
            }
            return;
        }

        if (isBasicAttackMovementLocked()) {
            holdBasicAttackPosition();
            return;
        }
        if (this.phase2FlightMovementLocked) {
            // THROAT_GRAB owns both positions. Do not let the normal orbit AI
            // enqueue another aerial waypoint while the victim is being held.
            this.getNavigation().stop();
            this.getMoveControl().setWantedPosition(
                    this.getX(), this.getY(), this.getZ(), 0.0D);
            this.setDeltaMovement(Vec3.ZERO);
            this.nextFlightDestinationTick = this.tickCount + 2;
            this.previousFlightCheckPosition = this.position();
            this.flightStuckTicks = 0;
            return;
        }

        if (this.isUltimateCasting()) {
            // Ultimate deliberately channels in place, but normal combat never freezes.
            this.getNavigation().stop();
            this.setDeltaMovement(this.getDeltaMovement().scale(0.65D));
            return;
        }

        LivingEntity focus = this.getTarget();
        if (!this.isValidCombatTarget(focus)) {
            this.setTargetFromBossLogic(null);
            focus = findFlightTarget();
            if (focus != null) this.setTargetFromBossLogic(focus);
        }

        if ((!this.isShadowClone() || this.isPhase5Mirror()) && this.tickCount >= this.nextFlightDecisionTick
                && !this.isSpecialSkillCasting() && !this.isUltimateCasting()) {
            if (!this.flightNavigationInstalled) {
                boolean tacticalTakeoff = focus != null && (
                        this.distanceToSqr(focus) > 12.0D * 12.0D
                                || Math.abs(focus.getY() - this.getY()) > 2.75D
                                || !this.hasLineOfSight(focus)
                                || this.getRandom().nextFloat() < 0.16F);
                if (tacticalTakeoff) beginTacticalFlight();
                else this.nextFlightDecisionTick = this.tickCount + 45
                        + this.getRandom().nextInt(46);
            } else if (this.tickCount >= this.flightModeUntilTick) {
                boolean stillNeedsAltitude = focus != null && (
                        this.distanceToSqr(focus) > 15.0D * 15.0D
                                || focus.getY() - this.getY() > 3.0D
                                || !this.hasLineOfSight(focus));
                if (!stillNeedsAltitude && this.getRandom().nextFloat() < 0.72F) {
                    beginTacticalLanding();
                    return;
                }
                this.flightModeUntilTick = this.tickCount + 55
                        + this.getRandom().nextInt(51);
                this.nextFlightDecisionTick = this.tickCount + 25;
            }
        }

        if (!this.flightNavigationInstalled) {
            this.setNoGravity(false);
            setAirborne(false);
            return;
        }

        this.setNoGravity(true);
        setAirborne(true);
        this.fallDistance = 0.0F;

        if (focus == null) {
            // No opponent: land and patrol on foot instead of idling in the sky.
            if (!this.isShadowClone() || this.isPhase5Mirror()) beginTacticalLanding();
            this.previousFlightCheckPosition = this.position();
            this.flightStuckTicks = 0;
            return;
        }

        Vec3 focusMotion = focus.getDeltaMovement();
        if(usesBattlefieldTactics()&&(!hasLineOfSight(focus)||!Double.isFinite(focusMotion.lengthSqr())))focusMotion=Vec3.ZERO;
        double motionSpeed = Math.sqrt(
                focusMotion.x * focusMotion.x + focusMotion.z * focusMotion.z);
        if (motionSpeed > 0.75D) {
            focusMotion = focusMotion.scale(0.75D / motionSpeed);
        }
        double rawHorizontalDistance = Math.sqrt(
                this.distanceToSqr(focus.getX(), this.getY(), focus.getZ()));
        double leadTicks = Mth.clamp(rawHorizontalDistance * 0.28D, 1.5D, 5.5D);
        if(usesBattlefieldTactics()){
            leadTicks=Math.min(leadTicks,ShenronTacticalRules.Phase2.PREDICTION_TICKS);
            if(focusMotion.lengthSqr()*leadTicks*leadTicks>ShenronTacticalRules.Phase2.MAX_LEAD*ShenronTacticalRules.Phase2.MAX_LEAD)
                focusMotion=focusMotion.normalize().scale(ShenronTacticalRules.Phase2.MAX_LEAD/leadTicks);
        }
        double predictedX = focus.getX() + focusMotion.x * leadTicks;
        double predictedZ = focus.getZ() + focusMotion.z * leadTicks;
        double predictedY = focus.getY() + Mth.clamp(focusMotion.y * 2.5D, -2.0D, 2.0D);
        if(usesBattlefieldTactics()&&!hasLineOfSight(focus)&&phase2LastSeen!=null){
            predictedX=phase2LastSeen.x;predictedY=phase2LastSeen.y;predictedZ=phase2LastSeen.z;
        }

        double relativeX = this.getX() - predictedX;
        double relativeZ = this.getZ() - predictedZ;
        double horizontalDistance = Math.sqrt(relativeX * relativeX + relativeZ * relativeZ);
        double altitude = usesPhase123Tactics() && hasTacticalSlashRequest() ? 0.0D
                : Math.max(2.6D, focus.getBbHeight() + 1.0D);
        boolean plannedFlight=usesTacticalController()&&getCombatBrain().opportunity.positioning();
        if(plannedFlight&&getCombatBrain().opportunity.range(7)<=6)altitude=0;
        double desiredY = Mth.clamp(predictedY + altitude,
                this.level().getMinBuildHeight() + 2.0D,
                this.level().getMaxBuildHeight() - 4.0D);

        // Pursue at range; within range, circle around the player instead of parking at 4 blocks.
        double aimX;
        double aimZ;
        if(plannedFlight){
            double invDistance=1.0D/Math.max(.01,horizontalDistance);
            double plannedRange=getCombatBrain().opportunity.range(7);
            aimX=predictedX+relativeX*invDistance*plannedRange;
            aimZ=predictedZ+relativeZ*invDistance*plannedRange;
        } else if (usesPhase123Tactics() && hasTacticalSlashRequest()) {
            double invDistance = 1.0D / Math.max(0.01D, horizontalDistance);
            aimX = predictedX + relativeX * invDistance * 1.7D;
            aimZ = predictedZ + relativeZ * invDistance * 1.7D;
        } else if (horizontalDistance > 12.0D) {
            double invDistance = 1.0D / Math.max(0.01D, horizontalDistance);
            aimX = predictedX + relativeX * invDistance * 5.2D;
            aimZ = predictedZ + relativeZ * invDistance * 5.2D;
        } else {
            double orbitRadius = this.isPhase3() ? 5.0D
                    : (this.getShieldRatio() < 0.30F ? 7.4D : 6.2D);
            double orbitDirection = this.isShadowClone() && !this.isPhase5Mirror() ? -1.0D
                    : ((this.getId() & 1) == 0 ? 1.0D : -1.0D);
            double orbitAngle = this.tickCount * 0.052D * orbitDirection
                    + this.getId() * 1.618D;
            if(usesPhase2Tactics()&&isShadowClone())orbitAngle=this.tickCount*.052D*orbitDirection+getPhase2ShadowRole()*Math.PI;
            if(usesBattlefieldTactics()&&isShadowClone()){
                int role=getPhase3CloneRole();orbitAngle=this.tickCount*.025D*(role==1?-1:1)
                        +getPersistentData().getInt("ShenronPhase3Slot")*Math.PI/2;
                orbitRadius=role==0?3:role==1?8:11;
            }
            aimX = predictedX + Math.cos(orbitAngle) * orbitRadius;
            aimZ = predictedZ + Math.sin(orbitAngle) * orbitRadius;
            if (!this.hasLineOfSight(focus)) {
                desiredY = Mth.clamp(desiredY + 2.5D,
                        this.level().getMinBuildHeight() + 2.0D,
                        this.level().getMaxBuildHeight() - 4.0D);
            }
        }

        double speed = this.isShadowClone() && !this.isPhase5Mirror() ? 0.92D
                : (this.isVoidRage() ? 1.36D : (this.isPhase3() ? 1.28D : 1.18D));
        if (horizontalDistance > 24.0D) speed *= 1.18D;
        if (this.isSpecialSkillCasting()) {
            // Skill goals stop the path navigator; direct flight steering still works.
            if (usesPhase123Tactics()) steerClearFlight(new Vec3(aimX, desiredY, aimZ), speed * 0.20D);
            else this.getMoveControl().setWantedPosition(aimX, desiredY, aimZ, speed * 0.20D);
        } else if (this.tickCount >= this.nextFlightDestinationTick
                || (!usesPhase123Tactics() && this.getNavigation().isDone())) {
            boolean foundPath = this.getNavigation().moveTo(aimX, desiredY, aimZ, speed);
            if (!foundPath) {
                // Flying pathfinding can fail over cliffs, caves and tall structures.
                if (usesPhase123Tactics()) steerClearFlight(new Vec3(aimX, desiredY, aimZ), speed);
                else this.getMoveControl().setWantedPosition(aimX, desiredY, aimZ, speed);
            }
            this.nextFlightDestinationTick = this.tickCount + 4;
        }

        if (this.tickCount % 20 == 0 && !this.isSpecialSkillCasting()) {
            if (this.previousFlightCheckPosition != null
                    && this.position().distanceToSqr(this.previousFlightCheckPosition) < 0.36D
                    && horizontalDistance > 10.0D) {
                this.flightStuckTicks += 20;
            } else {
                this.flightStuckTicks = 0;
            }
            this.previousFlightCheckPosition = this.position();
            if (this.flightStuckTicks >= 60 && tryUnstickFlight(focus)) {
                this.flightStuckTicks = 0;
                this.nextFlightDestinationTick = 0;
            }
        }
    }

    private boolean safeFlightBox(AABB box) {
        return com.bich.shenron.world.altar.AltarEncounter.fits(this, level(), box)
                && box.minY > level().getMinBuildHeight() && box.maxY < level().getMaxBuildHeight()
                && level().getWorldBorder().isWithinBounds(box)
                && level().hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                        BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && !level().containsAnyLiquid(box);
    }

    /** Require a clear, dry floor below before enabling gravity over caves/cliffs. */
    private boolean canLandSafely() {
        for (int drop = 0; drop <= 12; drop++) {
            BlockPos floor = BlockPos.containing(getX(), getY() - drop - 0.05D, getZ());
            if (!level().hasChunkAt(floor)) return false;
            if (level().getBlockState(floor).isFaceSturdy(level(), floor, Direction.UP)) {
                Vec3 offset = new Vec3(0, floor.getY() + 1.0D - getY(), 0);
                AABB landing = getBoundingBox().move(offset);
                return safeFlightBox(landing) && level().noCollision(this, landing)
                        && level().noCollision(this, getBoundingBox().expandTowards(offset));
            }
        }
        return false;
    }

    /** Local detours supplement FlyingPathNavigation; never steer straight into a wall. */
    private void steerClearFlight(Vec3 destination, double speed) {
        Vec3 delta = destination.subtract(position());
        if (delta.lengthSqr() < 0.01D) return;
        delta = delta.normalize().scale(Math.min(2.5D, delta.length()));
        for (int option = 0; option < 7; option++) {
            Vec3 step = switch (option) {
                case 1 -> delta.yRot((float) (Math.PI / 4));
                case 2 -> delta.yRot((float) (-Math.PI / 4));
                case 3 -> delta.yRot((float) (Math.PI / 2));
                case 4 -> delta.yRot((float) (-Math.PI / 2));
                case 5 -> new Vec3(0, 1.5D, 0);
                case 6 -> new Vec3(0, -1.0D, 0);
                default -> delta;
            };
            AABB swept = getBoundingBox().expandTowards(step);
            if (!safeFlightBox(swept) || !level().noCollision(this, swept)) continue;
            Vec3 waypoint = position().add(step);
            getMoveControl().setWantedPosition(waypoint.x, waypoint.y, waypoint.z, speed);
            return;
        }
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
        setDeltaMovement(getDeltaMovement().scale(0.6D));
    }

    private LivingEntity findFlightTarget() {
        if (this.relentlessPursuitTargetUuid != null) {
            LivingEntity pursued = this.resolveRelentlessPursuitTarget();
            return pursued != null && pursued.level() == this.level()
                    ? pursued : null;
        }
        LivingEntity tacticalTarget = this.selectBestThreatTarget(this.getTarget());
        if (tacticalTarget != null) {
            return tacticalTarget;
        }
        if (this.tickCount < this.nextFlightTargetSearchTick) {
            return null;
        }
        this.nextFlightTargetSearchTick = this.tickCount + 20 + this.getRandom().nextInt(11);

        LivingEntity closest = null;
        double distanceSqr = 64.0D * 64.0D;
        for (Player player : this.level().players()) {
            if (!this.isValidCombatTarget(player)) continue;
            double candidateDistance = this.distanceToSqr(player);
            if (candidateDistance < distanceSqr) {
                closest = player;
                distanceSqr = candidateDistance;
            }
        }
        return closest;
    }

    /** Stuck recovery uses collision-checked positions; never teleports into a wall. */
    private boolean tryUnstickFlight(LivingEntity focus) {
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = this.getRandom().nextDouble() * Math.PI * 2.0D;
            double radius = 5.0D + this.getRandom().nextDouble() * 3.0D;
            double x = focus.getX() + Math.cos(angle) * radius;
            double z = focus.getZ() + Math.sin(angle) * radius;
            double y = Mth.clamp(focus.getY() + 2.5D + this.getRandom().nextDouble() * 2.0D,
                    this.level().getMinBuildHeight() + 2.0D,
                    this.level().getMaxBuildHeight() - 4.0D);
            Vec3 offset = new Vec3(x - this.getX(), y - this.getY(), z - this.getZ());
            AABB destination = this.getBoundingBox().move(offset);
            if ((!usesPhase123Tactics() || safeFlightBox(destination))
                    && this.level().noCollision(this, destination)) {
                this.teleportTo(x, y, z);
                this.getNavigation().stop();
                this.setDeltaMovement(Vec3.ZERO);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (other instanceof net.minecraft.world.entity.monster.warden.Warden
                && com.bich.shenron.combat.ShenronWardenSummon.marked(other)
                && other.getPersistentData().hasUUID("ShenronWardenOwner")) {
            UUID ownerId=other.getPersistentData().getUUID("ShenronWardenOwner");
            if (ownerId.equals(this.getUUID())) return true;
            if (this.level() instanceof ServerLevel server
                    && server.getEntity(ownerId) instanceof ShenronBossEntity owner
                    && java.util.Objects.equals(this.getAllianceRootUUID(),owner.getAllianceRootUUID())) return true;
        }

        if (other instanceof LindverEntity lindver && lindver.isPhaseFiveShadow()
                && lindver.isAlliedTo(this)) return true;
        if (other instanceof ShenronBossEntity shenron) {
            UUID thisRoot = this.getAllianceRootUUID();
            UUID otherRoot = shenron.getAllianceRootUUID();
            if (thisRoot != null && thisRoot.equals(otherRoot)) return true;
        }
        return super.isAlliedTo(other);
    }

    public UUID getAllianceRootUUID() {
        if (!this.isShadowClone() || this.shadowOwner == null) return this.getUUID();
        if (this.level() instanceof ServerLevel level
                && level.getEntity(this.shadowOwner) instanceof ShenronBossEntity mirror
                && mirror.isPhase5Mirror() && mirror.shadowOwner != null)
            return mirror.shadowOwner;
        return this.shadowOwner;
    }

    /** Khoa MAX_HEALTH dung theo phase: modifier ngoai y muon deu bi xoa. */
    private void enforceMaximumHealth() {
        AttributeInstance maxHealth = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        if (!maxHealth.getModifiers().isEmpty()) {
            maxHealth.removeModifiers();
        }
        double expected = getConfiguredMaximumHealth();
        if (!Double.isFinite(maxHealth.getBaseValue())
                || Math.abs(maxHealth.getBaseValue() - expected) > 0.0001D) {
            maxHealth.setBaseValue(expected);
        }
    }

    /**
     * Lop tu sua cuoi cung sau tick/event cua mod khac. Ngoai viec khoa
     * MAX_HEALTH, no khoi phuc HP neu mot mod sua thang entity data thay vi
     * di qua hurt()/setHealth().
     */
    public void enforceCombatIntegrity() {
        if (this.level().isClientSide) return;
        enforceMaximumHealth();
        enforceCombatAttributes();
        if (!this.healthIntegrityArmed) return;

        float configuredMaximum = getConfiguredMaximumHealth();
        float current = this.getHealth();
        if (!Float.isFinite(current)) {
            setHealthFromBossLogic(Math.max(1.0F,
                    Math.min(configuredMaximum, this.lastAuthorizedHealth)));
            return;
        }
        if (current > configuredMaximum) {
            setHealthFromBossLogic(configuredMaximum);
            return;
        }
        if (Float.isFinite(this.lastAuthorizedHealth)
                && Math.abs(current - this.lastAuthorizedHealth) > 0.0001F
                && this.healthMutationAuthorizationDepth <= 0) {
            setHealthFromBossLogic(Math.min(
                    configuredMaximum, Math.max(1.0F, this.lastAuthorizedHealth)));
        } else if (!Float.isFinite(this.lastAuthorizedHealth)) {
            this.lastAuthorizedHealth = current;
        }
    }

    /** Ether is a distinct damage pool, never vanilla armor points. */
    private void enforceCombatAttributes() {
        // Phase-5 Mirror snapshots the original's movement/attack attributes
        // at creation. Reapplying the normal base-speed policy erases it.
        if (this.isPhase5Mirror()) return;
        AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            if (!armor.getModifiers().isEmpty()) armor.removeModifiers();
            if (armor.getBaseValue() != 0.0D) armor.setBaseValue(0.0D);
        }
        if (this.isShadowClone()) return;
        double speed = (this.isPhase2() ? 1.05D : 1.0D)
                * (this.hasShield() ? 1.0D : 1.20D);
        AttributeInstance movement = this.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeInstance flight = this.getAttribute(Attributes.FLYING_SPEED);
        if (movement != null) movement.setBaseValue(0.29D * speed);
        if (flight != null) flight.setBaseValue(0.32D * speed);
    }

    private void setHealthFromBossLogic(float health) {
        this.healthMutationAuthorizationDepth++;
        this.designedHealthWriteDepth++;
        try {
            this.setHealth(health);
        } finally {
            this.designedHealthWriteDepth--;
            this.healthMutationAuthorizationDepth--;
        }
    }

    /** Ordinary effects/mod hooks cannot create an unbounded heal loop. */
    @Override
    public void heal(float amount) {
        // Authored heals use the explicit entry point below, not arbitrary LivingHealEvent hooks.
    }

    public void healFromDesignedMechanic(float amount) {
        if (!this.level().isClientSide && !this.isCombatSuppressed() && this.isAlive()
                && Float.isFinite(amount) && amount > 0.0F) {
            this.setHealthFromBossLogic((float) Math.min(this.getMaxHealth(),
                    (double) this.getHealth() + amount));
        }
    }

    @Override
    public void setHealth(float requestedHealth) {
        if (!Float.isFinite(requestedHealth)) return;
        if (!this.level().isClientSide && this.isFinalRage() && !this.finalRageHealthWrite) return;

        // Trong constructor/load vanilla chua arm integrity, de MAX_HEALTH goc
        // xu ly. Moi thay doi gameplay sau do bi clamp theo phase that cua Boss.
        float maximum = this.healthIntegrityArmed
                || this.healthMutationAuthorizationDepth > 0
                ? getConfiguredMaximumHealth()
                : super.getMaxHealth();
        float clamped = Mth.clamp(requestedHealth, 0.0F, Math.max(1.0F, maximum));
        float before = this.getHealth();

        if (!this.level().isClientSide
                && this.healthMutationAuthorizationDepth > 0
                && Float.isFinite(this.damagePipelineHealthFloor)) {
            clamped = Math.max(clamped, this.damagePipelineHealthFloor);
        }

        // The hurt() authorization permits HP loss only. A reentrant event listener must
        // not use that same window to heal the boss; authored heals have a separate scope.
        if (!this.level().isClientSide && this.healthIntegrityArmed
                && this.designedHealthWriteDepth <= 0 && clamped > before) return;

        // Only vanilla damage and explicit boss mechanics may change health.
        if (!this.level().isClientSide && this.healthIntegrityArmed
                && this.healthMutationAuthorizationDepth <= 0
                && Math.abs(clamped - before) > 0.0001F) {
            return;
        }

        super.setHealth(clamped);
        if (!this.level().isClientSide
                && (this.healthMutationAuthorizationDepth > 0
                || !this.healthIntegrityArmed || clamped >= before)) {
            this.lastAuthorizedHealth = this.getHealth();
        }
    }

    private float getConfiguredMaximumHealth() {
        int phase = this.entityData.get(DATA_PHASE);
        float configured = switch (phase) {
            case PHASE_FIVE -> PHASE_FIVE_MAX_HEALTH;
            case PHASE_FOUR -> PHASE_FOUR_MAX_HEALTH;
            case PHASE_THREE -> PHASE_THREE_MAX_HEALTH;
            case AWAKENING, PHASE_TWO -> PHASE_TWO_MAX_HEALTH;
            default -> PHASE_ONE_MAX_HEALTH;
        };
        if (this.isPhase5Mirror()) return configured;
        if (this.isPhase3Clone()) return configured * PHASE3_SHADOW_HEALTH_FACTOR;
        return this.isShadowClone() ? configured * SHADOW_STATS_FACTOR : configured;
    }

    /** Gia tri bat bien ma Mixin tra ve cho LivingEntity#getMaxHealth(). */
    public float getLockedMaximumHealth() {
        return getConfiguredMaximumHealth();
    }

    /** Constructor/NBT vanilla duoc doc xong truoc khi bat khoa tuyet doi. */
    public boolean isMaximumHealthLockActive() {
        return this.healthIntegrityArmed || this.healthMutationAuthorizationDepth > 0;
    }

    // =====================================
// SHENRON V3 - VOID ARMOR
// =====================================

    // Gia tri giap duoc dong bo tu server sang client
    private static final EntityDataAccessor<Float> DATA_SHIELD =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.FLOAT
            );

    // GeckoLib chay tren client: phai dong bo trang thai cast de dung Idle/Walk.
    private static final EntityDataAccessor<Boolean> DATA_ULTIMATE_CASTING =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.BOOLEAN
            );

    // Phase power and flight state are independent. The client uses this flag
    // to select real ground locomotion after landing.
    private static final EntityDataAccessor<Boolean> DATA_AIRBORNE =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.BOOLEAN
            );

    // Bo dem hoi giap
    private int shieldRegenTicks = 0;
    private int shieldDamageLockTicks = 0;

    // Gioi han FX khi trung nhieu don lien tiep (khong anh huong Shield damage).
    private int shieldHitFxCooldownTicks = 0;

    // 20 tick khoa HP sau khi HP that su giam. Shield khong nhan noi tai nay.
    private int hpDamageLockTicks = 0;
    // HP bat tu rat ngan sau skill P2; Shield van co the bi tru.
    private int specialHpProtectionTicks = 0;
    // Chi hurt() va logic noi bo cua Boss moi duoc phep ha HP.
    private int healthMutationAuthorizationDepth;
    private int designedHealthWriteDepth;
    private boolean healthIntegrityArmed;
    private float lastAuthorizedHealth = Float.NaN;
    private float damagePipelineHealthFloor = Float.NEGATIVE_INFINITY;

    // Tang 0.001% sat thuong moi 20 tick (1 giay game), khong gioi han moc tang.
    // Luu vao NBT de khong reset khi unload chunk / vao lai the gioi.
    private static final int ATTACK_GROWTH_TICKS_PER_SECOND = 20;
    private static final double ATTACK_GROWTH_PER_SECOND = 0.00001D;
    private long aliveGrowthTicks = 0L;
    private long lastCombatWorldTick = Long.MIN_VALUE;

    // Nho ke vua danh Shenron, ke ca don bi Void Armor hap thu.
    private LivingEntity lastAttackerTarget;
    private UUID lastAttackerTargetUuid;

    /** He so sat thuong: 1 giay = +0.001% so voi sat thuong goc. */
    public double getAttackGrowthMultiplier() {
        if (this.isPhase5Mirror()) return this.phase5MirrorFrozenDamageGrowth;
        long secondsAlive = this.aliveGrowthTicks / ATTACK_GROWTH_TICKS_PER_SECOND;
        double growth = 1.0D + secondsAlive * ATTACK_GROWTH_PER_SECOND;
        double missingHp = this.getMaxHealth() > 0.0F
                ? Mth.clamp(1.0D - this.getHealth() / this.getMaxHealth(), 0.0D, 1.0D)
                : 0.0D;
        // Passive 2: +0.1% damage for every 1% of HP missing.
        return growth * (1.0D + missingHp * 0.10D)
                * (this.isPhase3() ? 1.10D : 1.0D);
    }

    // ==============================
    // ANIMATION
    // ==============================

    private static final RawAnimation IDLE_ANIMATION =
            RawAnimation.begin()
                    .thenLoop("animation.shenron.idle");

    private static final RawAnimation WALK_ANIMATION =
            RawAnimation.begin()
                    .thenLoop("animation.shenron.walk");
    private static final RawAnimation HOVER_ANIMATION =
            RawAnimation.begin()
                    .thenLoop("animation.shenron.hover");
    private static final RawAnimation FLY_ANIMATION =
            RawAnimation.begin()
                    .thenLoop("animation.shenron.fly");
    // Animation danh thuong
    private static final RawAnimation ATTACK_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.attack");
    private static final RawAnimation VOID_TELEPORT_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.phase2_teleport");

    private static final RawAnimation ABYSS_NOVA_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.abyss_nova");

    private static final RawAnimation VOID_GRASP_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.void_grasp");

    private static final RawAnimation DARK_METEOR_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.dark_meteor");

    private static final RawAnimation VOID_RAGE_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.void_rage");

    private static final RawAnimation COUNTER_BURST_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.counter_burst");

    // Day 24: animation phai duoc trigger tu server tren attack_controller.
    private static final RawAnimation VOID_ANNIHILATION_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.void_annihilation");
    private static final RawAnimation SKY_LASERS_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.sky_lasers");
    private static final RawAnimation SHADOW_CLONES_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.shadow_clones");
    private static final RawAnimation GIANT_SWORD_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.giant_sword");
    private static final RawAnimation AREA_CURSE_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.area_curse");
    private static final RawAnimation THROAT_GRAB_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.throat_grab");

    private static final RawAnimation INHERITED_HEAL_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.inherited_heal");
    private static final RawAnimation PHASE3_CLONES_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.phase3_clones");
    private static final RawAnimation TORNADO_FIELD_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.tornado_field");
    private static final RawAnimation BLACK_HOLE_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.black_hole");
    private static final RawAnimation AIR_SLASH_BARRAGE_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.air_slash_barrage");
    private static final RawAnimation GIANT_ARROW_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.giant_arrow");
    private static final RawAnimation RADIAL_SLASH_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.radial_slash");
    private static final RawAnimation REFLECT_SHIELD_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.reflect_shield");
    private static final RawAnimation PHASE3_BEAM_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.phase3_beam");
    private static final RawAnimation ABSORPTION_PUNISH_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.absorption_punish");
    private static final RawAnimation VOID_ORB_ANIMATION =
            RawAnimation.begin().thenPlayAndHold("animation.shenron.void_orb");

    private static final int ULTIMATE_COOLDOWN_TICKS = 900;
    private static final int RAGE_ULTIMATE_COOLDOWN_TICKS = 600;
    // Append-only order matches ShenronPhase2CombatGoal.Skill (skill 36 appended last).
    // Old 28-element cooldown arrays are read compatibly by the load loop below.
    private static final int PHASE2_SKILL_COUNT = 41;
    private static final int MAX_SAVED_SKILL_COOLDOWN = 12_000;
    private int ultimateCooldownTicks = 0;
    private int ultimateCastTicks = 0;
    private int hudCastDuration;
    private final com.bich.shenron.hud.LindverHudPackets.Publisher hudPublisher =
            new com.bich.shenron.hud.LindverHudPackets.Publisher();

    private void syncHud(ServerPlayer joined) {
        hudPublisher.update(this, bossEvent, hudCastDuration - ultimateCastTicks, joined);
    }
    private final int[] phase2SkillCooldownTicks = new int[PHASE2_SKILL_COUNT];
    private int phase2GlobalSkillCooldownTicks;
    private int phase2AntiCheeseCooldownTicks;
    // Goal P2 thong bao khi dang dung skill de Ultimate khong ngat giua don.
    private boolean phase2SkillCasting = false;
    private boolean phase2FlightMovementLocked = false;

    // Bo nho animation cua tung Boss
    private final AnimatableInstanceCache animationCache =
            GeckoLibUtil.createInstanceCache(this);
    // Cac loai ky nang Phase 1
    private enum AttackType {
        VOID_SLASH,
        ABYSS_STRIKE,
        VOID_PULSE,
        PHASE1_HEAL;

        boolean isProjectile() {
            return this == ABYSS_STRIKE || this == VOID_PULSE;
        }
    }

    // Thoi luong tung ky nang
    private static final int SLASH_DURATION = 16;
    private static final int STRIKE_DURATION = 22;
    private static final int PULSE_DURATION = 24;

    // Thoi diem gay sat thuong
    private static final int SLASH_HIT_TICK = 10;
    public static final int BASIC_RELEASE_TICK = SLASH_DURATION - SLASH_HIT_TICK;
    private static final int STRIKE_HIT_TICK = 8;
    private static final int PULSE_HIT_TICK = 10;

    private static final int PHASE1_SPECIAL_COOLDOWN = 0;
    private int phase1SpecialCooldownTicks = 0;
    private final ShenronPhase1ProjectileSystem phase1Projectiles =
            new ShenronPhase1ProjectileSystem();

    // Trang thai tan cong hien tai
    private AttackType currentAttack = AttackType.VOID_SLASH;

    // Ngay 23: hang doi cho phep noi 2-4 don ma khong gay damage chong.
    private final Deque<AttackType> comboQueue = new ArrayDeque<>();
    private boolean comboFinisherArmed = false;
    private boolean currentAttackIsFinisher = false;
    private boolean currentAttackImpactResolved = false;
    private int comboBreakWindowTicks = 0;
    private int comboRecoveryTicks = 0;
    private int specialComboBreakWindowTicks = 0;
    private boolean specialComboInterrupted = false;

    // So tick con lai
    private int attackTicksRemaining = 0;
    private LivingEntity basicAttackTarget;

    public boolean isBasicAttackMovementLocked() { return attackTicksRemaining > 0 && !isFinalRage(); }

    private void holdBasicAttackPosition() {
        if (isFinalRage()) return;
        getNavigation().stop();
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0.0D);
        Vec3 velocity = getDeltaMovement();
        setDeltaMovement(0.0D, isAirborne() ? 0.0D : velocity.y, 0.0D);
    }

    private void faceBasicAttackTarget() {
        boolean tacticalAim=isPhase1()||usesTacticalController();
        if(tacticalAim&&phase1AimLocked){phase1FacingYaw=phase1LockedYaw;phase1TurnTick=tickCount;
            setYRot(phase1LockedYaw);yBodyRot=phase1LockedYaw;setYHeadRot(phase1LockedYaw);return;}
        if (!isValidCombatTarget(basicAttackTarget) || currentAttackImpactResolved) return;
        double dx = basicAttackTarget.getX() - getX();
        double dz = basicAttackTarget.getZ() - getZ();
        if (dx * dx + dz * dz < 1.0E-6D) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        if(tacticalAim)turnPhase1Toward(yaw);
        else setYRot(Mth.rotateIfNecessary(getYRot(), yaw, 35.0F));
        yBodyRot = getYRot();
        setYHeadRot(getYRot());
        if(!tacticalAim)getLookControl().setLookAt(basicAttackTarget, 35.0F, 35.0F);
    }

    // Ngay 22: ghi nhan cac don danh lien tuc de kich hoat phan cong.
    private static final int COUNTER_HIT_WINDOW = 50;
    private static final int COUNTER_HITS_REQUIRED = 3;
    private int recentIncomingHits = 0;
    private int lastIncomingHitTick = -COUNTER_HIT_WINDOW;
    private int nextCounterReadyTick = 0;
    private boolean counterattackRequested = false;

    private static final RawAnimation ABYSS_STRIKE_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.abyss_strike");

    private static final RawAnimation VOID_PULSE_ANIMATION =
            RawAnimation.begin()
                    .thenPlay("animation.shenron.void_pulse");
    // =====================================
// SHENRON BOSS BAR
// =====================================

    private final ServerBossEvent bossEvent =
            new ServerBossEvent(
                    Component.translatable("boss.shenronvoid.name", "Shenron"),
                    BossEvent.BossBarColor.PURPLE,
                    BossEvent.BossBarOverlay.PROGRESS
            );

    // Thanh giap rieng. Gui Shield BossEvent truoc HP de no hien o ben tren.
    private final ServerBossEvent shieldBossEvent =
            new ServerBossEvent(
                    // Stable translation key lets the client replace only this bar.
                    Component.translatable("boss.shenronvoid.armor_marker"),
                    BossEvent.BossBarColor.WHITE,
                    BossEvent.BossBarOverlay.NOTCHED_10
            );



    public boolean beginComboAttack() {

        if (this.level().isClientSide || isRestorationLocked()) {
            return false;
        }

        // Khong cho tan cong trong luc dang bien hinh
        if (this.isAwakening() || this.isUltimateCasting()
                || this.isSpecialSkillCasting()) {
            return false;
        }

        if(isPhase1()&&!com.bich.shenron.command.ForceSkillTest.active(this))return beginPhase1Decision();

        if(usesTacticalController()&&(!getCombatBrain().basicReady(tickCount)||!isValidCombatTarget(getTarget())
                ||!isWithinMeleeAttackRange(getTarget())||phase1AngleTo(getTarget())>45))return false;

        if (usesPhase123Tactics() && hasTacticalSlashRequest()) return tryTacticalSlash();

        // Khong cho tan cong chong cheo
        if (this.attackTicksRemaining > 0 || this.comboRecoveryTicks > 0) {
            return false;
        }

        LivingEntity target = this.getTarget();

        if (target == null || !target.isAlive()) {
            return false;
        }

        double distance = this.distanceTo(target);
        double heightDifference = target.getY() - this.getY();
        boolean targetBlocking = target instanceof Player player
                && player.isBlocking();
        boolean targetMovingFast = target.getDeltaMovement()
                .horizontalDistanceSqr() > 0.045D;
        if (usesPhase123Tactics()) {
            var learned = combatMemory.profile(target.getUUID(), tickCount);
            targetBlocking |= learned.blocking() >= 0.35D;
            targetMovingFast |= learned.dodges() >= 2;
        }

        this.comboQueue.clear();
        this.comboFinisherArmed = this.isPhase2() && (!this.isShadowClone() || this.isPhase5Mirror());

        AttackType firstAttack;

        if (this.isShadowClone() && !this.isPhase5Mirror()) {
            // Shadows have only the two basic attacks; skill 1/2 are selected by the skill AI.
            firstAttack = distance > 3.6D ? AttackType.VOID_PULSE : AttackType.VOID_SLASH;
        } else if (this.isPhase1()) {
            var learned = combatMemory.profile(target.getUUID(), tickCount);
            var action = com.bich.shenron.entity.ai.ShenronPhase1TacticalRules.select(
                    distance, heightDifference,
                    1.0D - this.getHealth() / Math.max(1.0F, this.getMaxHealth()),
                    this.getShieldRatio(), this.canStartRestoration(), targetBlocking,
                    targetMovingFast, learned.dodges(), lastPhase1Action);
            lastPhase1Action = action;
            if (action == ShenronPhase1TacticalRules.Action.PHASE1_HEAL) {
                return restoration.begin(false);
            }
            firstAttack = switch (action) {
                case VOID_SLASH -> AttackType.VOID_SLASH;
                case ABYSS_STRIKE -> AttackType.ABYSS_STRIKE;
                case VOID_PULSE -> AttackType.VOID_PULSE;
                case PHASE1_HEAL -> AttackType.PHASE1_HEAL;
            };
            if (firstAttack == AttackType.VOID_SLASH && targetBlocking)
                this.comboQueue.addLast(AttackType.VOID_PULSE);
        } else if (targetBlocking) {
            // Pha the -> chem -> Void finisher.
            firstAttack = AttackType.ABYSS_STRIKE;
            this.comboQueue.addLast(AttackType.VOID_SLASH);
            this.comboQueue.addLast(AttackType.VOID_PULSE);
        } else if (distance > 3.8D || heightDifference > 2.0D
                || (distance > 2.8D && targetMovingFast)) {
            // Du doan huong chay, chan duong truoc khi ap sat.
            firstAttack = AttackType.VOID_PULSE;
            this.comboQueue.addLast(AttackType.VOID_SLASH);
            this.comboQueue.addLast(AttackType.ABYSS_STRIKE);
        } else {
            firstAttack = AttackType.VOID_SLASH;
            this.comboQueue.addLast(AttackType.ABYSS_STRIKE);
            this.comboQueue.addLast(AttackType.VOID_PULSE);
        }

        // Void Rage them mot don va doi thu tu ket thuc de kho hoc thuoc.
        if (this.isVoidRage()) {
            this.comboQueue.addFirst(
                    this.getRandom().nextBoolean()
                            ? AttackType.VOID_SLASH
                            : AttackType.ABYSS_STRIKE
            );
        }

        if(usesTacticalController()){
            if(!claimPhase2ShadowAttack()||!claimPhase3Attack()){
                // The queue was prepared above, but no native attack owns it yet.
                // Leaving it armed makes isComboAttackActive() block both brains forever.
                comboQueue.clear();comboFinisherArmed=false;return false;
            }
            while(comboQueue.size()>1)comboQueue.removeLast();
            getCombatBrain().started("BASIC",tickCount);
        }
        startAttack(firstAttack, false);

        return attackTicksRemaining>0;
    }

    private void startAttack(AttackType attack, boolean finisher) {
        if (isRestorationLocked()) return;
        if (attack == AttackType.PHASE1_HEAL) {
            if (isValidCombatTarget(getTarget())
                    && distanceTo(getTarget()) >= ShenronPhase1TacticalRules.SAFE_HEAL_RANGE) restoration.begin(false);
            return;
        }
        LivingEntity focus = getTarget();
        if (!isValidCombatTarget(focus)) { cancelComboAttack(); return; }
        if (attack.isProjectile() && !phase1Projectiles.canLaunch(this, focus)) {
            cancelComboAttack();
            return;
        }
        if (!com.bich.shenron.command.ForceSkillTest.active(this) && attack == AttackType.VOID_SLASH
                && (!isWithinMeleeAttackRange(focus) || !hasLineOfSight(focus))) {
            cancelComboAttack();
            if (usesPhase123Tactics()) queueTacticalSlash(focus);
            return;
        }
        basicAttackTarget = focus;
        if(usesBattlefieldTactics()){
            // A ranged cast may have changed yaw since the preceding basic attack.
            phase1FacingYaw=getYRot();phase1TurnTick=tickCount;
        }
        if(isPhase1()||usesTacticalController()){
            phase1Aim=null;phase1AimLocked=false;phase1AttackOrigin=focus.position();
            if(usesTacticalController())phase2CommittedAim=null;
        }
        currentAttackImpactResolved = false;
        holdBasicAttackPosition();
        faceBasicAttackTarget();
        if (usesPhase123Tactics() && attack == AttackType.VOID_SLASH && getTarget() != null) {
            combatMemory.beginMelee(getTarget().getUUID(), tickCount,
                    isWithinMeleeAttackRange(getTarget()) && hasLineOfSight(getTarget()));
        }
        this.currentAttack = attack;
        ArenaResonance.begin(this, resonanceFor(attack), attack == AttackType.PHASE1_HEAL ? position() : focus.position());
        this.currentAttackIsFinisher = finisher;
        this.currentAttackImpactResolved = false;
        this.attackTicksRemaining = switch (attack) {
            case VOID_SLASH -> SLASH_DURATION;
            case ABYSS_STRIKE -> STRIKE_DURATION;
            case VOID_PULSE -> PULSE_DURATION;
            case PHASE1_HEAL -> 0;
        };

        beginCombatCue(attack.name(), this.attackTicksRemaining, focus.position());
        String animationTrigger = switch (attack) {
            case VOID_SLASH -> "basic_attack";
            case ABYSS_STRIKE -> "abyss_strike";
            case VOID_PULSE -> "void_pulse";
            case PHASE1_HEAL -> InheritedHealVisual.CLIP;
        };
        beginSocketCast(animationTrigger, 1);
        if (attack == AttackType.ABYSS_STRIKE) setInheritedSlashPose(0, true);
        this.triggerAnim("attack_controller", animationTrigger);
    }

    private static ArenaResonanceProfile resonanceFor(AttackType attack) {
        if (attack == null) return null;
        return switch (attack) {
            case VOID_SLASH -> null;
            case ABYSS_STRIKE -> ArenaResonanceProfile.INHERITED_SLASH;
            case VOID_PULSE -> ArenaResonanceProfile.PHASE_ONE_ORBS;
            case PHASE1_HEAL -> ArenaResonanceProfile.INHERITED_HEAL;
        };
    }

    /** Huy don danh thuong khi mot tuyet ky uu tien cao bat dau. */
    public void cancelComboAttack() {
        boolean tracksPhase1 = isPhase1() && !com.bich.shenron.command.ForceSkillTest.active(this);
        if (attackTicksRemaining > 0) {
            endSocketCast();
            advanceCombatCue(currentAttack.name(), com.bich.shenron.combat.ShenronCombatCue.Stage.CLEANUP, null);
            ArenaResonance.finish(this, resonanceFor(currentAttack), false, 0);
            if (currentAttack.isProjectile() || tracksPhase1) stopTriggeredAnim("attack_controller", null);
        }
        if(usesTacticalController()&&attackTicksRemaining>0)getCombatBrain().interrupted(tickCount);
        if (tracksPhase1 && attackTicksRemaining > 0) {
            phase1Brain.coverage().finished(currentAttack.name(),false,false);
            phase1Brain.interrupted(tickCount);
        }
        phase1Aim=null;phase1AimLocked=false;
        if(usesTacticalController())phase2CommittedAim=null;
        if (combatMemory != null) combatMemory.cancelMelee();
        this.attackTicksRemaining = 0;
        this.basicAttackTarget = null;
        this.comboQueue.clear();
        this.comboFinisherArmed = false;
        this.currentAttackIsFinisher = false;
        this.currentAttackImpactResolved = false;
        this.comboBreakWindowTicks = 0;
    }

    /** Chi server duoc cap nhat trang thai skill P2. */
    public void setPhase2SkillCasting(boolean casting) {
        if (!this.level().isClientSide) {
            this.phase2SkillCasting = casting;
        }
    }

    /** Lock used by skills that position both Shenron and another entity. */
    public void setPhase2FlightMovementLocked(boolean locked) {
        if (!this.level().isClientSide) {
            this.phase2FlightMovementLocked = locked && !this.isFinalRage();
            if (this.phase2FlightMovementLocked) {
                this.getNavigation().stop();
                this.getMoveControl().setWantedPosition(
                        this.getX(), this.getY(), this.getZ(), 0.0D);
                this.setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    public boolean isPhase2SkillReady(int skillIndex) {
        return skillIndex >= 0 && skillIndex < this.phase2SkillCooldownTicks.length
                && (this.isFinalRage() || this.phase2SkillCooldownTicks[skillIndex] <= 0);
    }

    public void setPhase2SkillCooldown(int skillIndex, int ticks) {
        if (skillIndex >= 0 && skillIndex < this.phase2SkillCooldownTicks.length) {
            this.phase2SkillCooldownTicks[skillIndex] = Mth.clamp(
                    this.isFinalRage() ? 0 : ticks, 0, MAX_SAVED_SKILL_COOLDOWN);
        }
    }

    public boolean isPhase2GlobalSkillReady() {
        return this.isFinalRage() || this.phase2GlobalSkillCooldownTicks <= 0;
    }

    public void setPhase2GlobalSkillCooldown(int ticks) {
        this.phase2GlobalSkillCooldownTicks = Mth.clamp(
                this.isFinalRage() ? 0 : ticks, 0, MAX_SAVED_SKILL_COOLDOWN);
    }

    public boolean isPhase2AntiCheeseReady() {
        return this.phase2AntiCheeseCooldownTicks <= 0;
    }

    public void setPhase2AntiCheeseCooldown(int ticks) {
        this.phase2AntiCheeseCooldownTicks = Mth.clamp(
                ticks, 0, MAX_SAVED_SKILL_COOLDOWN);
    }

    /** Shared target contract for all boss skills and area attacks. */
    public boolean isValidCombatTarget(LivingEntity candidate) {
        return isEligiblePursuitTarget(candidate)
                && candidate.level() == this.level();
    }

    /** Target selector/mod ngoai khong the doi con moi sau khi UUID da khoa. */
    @Override
    public void setTarget(LivingEntity candidate) {
        if (candidate != null && !com.bich.shenron.world.altar.AltarEncounter.affects(this, candidate)) return;
        if (!this.level().isClientSide && !this.isPhase1() && this.healthIntegrityArmed
                && this.targetMutationAuthorizationDepth <= 0) {
            if (this.isAwakening()) return;
            if (this.relentlessPursuitTargetUuid != null) {
                if (candidate == null
                        || !this.relentlessPursuitTargetUuid.equals(candidate.getUUID())) {
                    return;
                }
            } else if (isEligiblePursuitTarget(candidate)) {
                this.lockRelentlessPursuitTarget(candidate, false);
            }
        }
        super.setTarget(candidate);
    }

    /** Tam doi Mob.target cho cinematic/teleport nhung khong xoa UUID khoa. */
    private void setTargetFromBossLogic(LivingEntity candidate) {
        this.targetMutationAuthorizationDepth++;
        try {
            super.setTarget(candidate);
        } finally {
            this.targetMutationAuthorizationDepth--;
        }
    }

    /** Dieu kien muc tieu khong phu thuoc chieu, dung de truy duoi lien chieu. */
    private boolean isEligiblePursuitTarget(LivingEntity candidate) {
        // Khong de AI khoa vao instance cu cua nguoi choi da logout.
        if (candidate instanceof ServerPlayer player
                && !this.level().isClientSide
                && (this.level().getServer() == null
                || this.level().getServer().getPlayerList().getPlayer(
                player.getUUID()) != player)) {
            return false;
        }
        return candidate != null && com.bich.shenron.world.altar.AltarEncounter.affects(this, candidate)
                && candidate != this
                && candidate.isAlive()
                && !candidate.isRemoved()
                && !this.isAlliedTo(candidate) && !candidate.isAlliedTo(this)
                && !(candidate instanceof Player player
                && (player.isCreative() || player.isSpectator()));
    }

    /** Khong chen Ultimate vao giua mot skill P2 dang thuc hien. */
    public boolean canStartVoidUltimate() {
        if (isRestorationLocked()) return false;
        if(usesPhase3Tactics()&&(isShadowClone()||!phase3GroupReady()
                ||!com.bich.shenron.combat.ShenronPhase3SkillSystem.tacticalCapacity(this,"ULTIMATE")))return false;
        return !this.level().isClientSide
                && this.isAlive()
                && !this.isShadowClone()
                && !this.isFinalRage()
                && this.isPhase2()
                && !this.isAwakening()
                && !this.isUltimateCasting()
                && !this.isSpecialSkillCasting()
                && !this.isComboAttackActive()
                && this.phase2GlobalSkillCooldownTicks <= 0
                && (!usesTacticalController()||(getCombatBrain().ready(tickCount)&&getCombatBrain().controlOpen(tickCount)
                    &&getCombatBrain().next()==null&&isValidCombatTarget(getTarget())&&!ShenronStunHandler.isStunned(getTarget())))
                && this.ultimateCooldownTicks <= 0;
    }

    /** Duoc goi duy nhat tu ShenronUltimateGoal.start(). */
    public void startVoidUltimate(int castDurationTicks) {
        if (!this.canStartVoidUltimate() || castDurationTicks <= 0) {
            return;
        }

        this.cancelComboAttack();
        this.counterattackRequested = false;
        this.entityData.set(DATA_ULTIMATE_CASTING, true);
        beginSocketCast("void_annihilation", 1);
        this.ultimateCastTicks = castDurationTicks;
        this.hudCastDuration = castDurationTicks;
        this.ultimateCooldownTicks = this.isVoidRage()
                ? RAGE_ULTIMATE_COOLDOWN_TICKS
                : ULTIMATE_COOLDOWN_TICKS;
        this.getNavigation().stop();
    }

    public boolean isUltimateCasting() {
        return this.entityData.get(DATA_ULTIMATE_CASTING);
    }

    public boolean isSpecialSkillCasting() {
        return com.bich.shenron.combat.ShenronScythe.active(this)
                || com.bich.shenron.combat.ShenronAbsoluteCommand.casting(this)
                || this.phase2SkillCasting
                || com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(this)!=null;
    }

    public boolean isComboAttackActive() {
        return this.attackTicksRemaining > 0 || !this.comboQueue.isEmpty();
    }

    /** Ket thuc ca khi animation bi dung som, khong tao damage lan hai. */
    public void finishVoidUltimate() {
        if (this.level().isClientSide) {
            return;
        }
        this.entityData.set(DATA_ULTIMATE_CASTING, false);
        if (this.socketCast() == com.bich.shenron.combat.CastingSockets.ShenronCast.ULTIMATE) endSocketCast();
        this.ultimateCastTicks = 0;
    }

    /**
     * Goi mot lan cho moi damage event hop le, ke ca khi Void Armor hap thu don.
     * Ba don trong 2.5 giay se tao mot yeu cau phan cong co cooldown rieng.
     */
    public void rememberLastAttacker(DamageSource source) {
        if (this.level().isClientSide || !this.isAlive() || this.isAwakening()) {
            return;
        }
        if (source.getEntity() instanceof LivingEntity attacker
                && this.isValidLastAttacker(attacker)) {
            this.lastAttackerTarget = attacker;
            this.lastAttackerTargetUuid = attacker.getUUID();
            if (this.isPhase4()) return;
            // Ke vua tan cong Shenron luon tro thanh muc tieu truy duoi uu tien.
            if(!isPhase1())this.lockRelentlessPursuitTarget(attacker, true);
            this.addCombatThreat(attacker, 28.0D);
            this.nextTacticalTargetTick = 0;
            this.tickSmartTargetAim();
        }
    }

    public void recordIncomingAttack(DamageSource source, float resistedDamage) {
        if (this.level().isClientSide || !this.isAlive()
                || this.isAwakening()
                || !Float.isFinite(resistedDamage) || resistedDamage <= 0.0F) {
            return;
        }

        if (!(source.getEntity() instanceof LivingEntity attacker)
                || !this.isValidLastAttacker(attacker)) {
            return;
        }

        // Phase 1 va Phase 2 deu aim vao ke vua danh minh gan nhat.
        this.rememberLastAttacker(source);
        this.addCombatThreat(attacker, Math.min(160.0D, resistedDamage * 2.5D));

        // Logic Counter/Combo Break van chi duoc kich hoat o Phase 2.
        if (!this.isPhase2() || this.isUltimateCasting() || restorationStunned()) {
            return;
        }

        // Combo Break: chi don nang trong cua so mo, khi Shield da vo, moi
        // ngat duoc combo. Don nhe va spam hit khong the khoa AI vinh vien.
        if (this.attackTicksRemaining > 0
                && this.comboBreakWindowTicks > 0
                && !this.hasShield()
                && Float.isFinite(resistedDamage)
                && resistedDamage >= 10.0F) {
            breakActiveCombo();
        }

        if (this.specialComboBreakWindowTicks > 0
                && !this.hasShield()
                && Float.isFinite(resistedDamage)
                && resistedDamage >= 10.0F) {
            this.specialComboInterrupted = true;
            this.specialComboBreakWindowTicks = 0;
        }

        if (this.tickCount - this.lastIncomingHitTick > COUNTER_HIT_WINDOW) {
            this.recentIncomingHits = 0;
            if(usesPhase2Tactics())this.counterattackRequested=false;
        }

        this.lastIncomingHitTick = this.tickCount;
        this.recentIncomingHits++;

        // Show the three parry charges only while the independent request
        // cooldown is ready; the hit/window and cooldown rules are unchanged.
        if (this.tickCount >= this.nextCounterReadyTick
                && this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(new CounterBurstOptions(
                            this.getId(), CounterBurstOptions.STORED_HIT,
                            Math.min(this.recentIncomingHits, COUNTER_HITS_REQUIRED), 1.4F),
                    this.getX(), this.getY(), this.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }

        if (this.recentIncomingHits >= COUNTER_HITS_REQUIRED
                && this.tickCount >= this.nextCounterReadyTick) {
            this.counterattackRequested = true;
            this.recentIncomingHits = 0;
            this.nextCounterReadyTick = this.tickCount
                    + (this.isVoidRage() ? 65 : 100);

            this.setTargetFromBossLogic(attacker);
        }
    }

    private boolean isValidLastAttacker(LivingEntity attacker) {
        return this.isValidCombatTarget(attacker);
    }

    private void lockRelentlessPursuitTarget(LivingEntity candidate, boolean force) {
        if (!this.isValidCombatTarget(candidate)) return;
        if (!force && this.relentlessPursuitTargetUuid != null) return;
        if (this.relentlessPursuitTargetUuid != null
                && !this.relentlessPursuitTargetUuid.equals(candidate.getUUID())) {
            this.releasePursuitChunkTicket();
        }
        this.relentlessPursuitTarget = candidate;
        this.relentlessPursuitTargetUuid = candidate.getUUID();
        this.relentlessPursuitTargetIsPlayer = candidate instanceof Player;
        this.pursuitNoLineOfSightTicks = 0;
        this.maintainPursuitChunkTicket();
    }

    private void clearRelentlessPursuitTarget() {
        UUID oldTarget = this.relentlessPursuitTargetUuid;
        this.relentlessPursuitTarget = null;
        this.relentlessPursuitTargetUuid = null;
        this.relentlessPursuitTargetIsPlayer = false;
        this.pursuitNoLineOfSightTicks = 0;
        this.releasePursuitChunkTicket();
        if (oldTarget != null) {
            this.combatThreat.remove(oldTarget);
            if (this.getTarget() != null
                    && oldTarget.equals(this.getTarget().getUUID())) {
                this.setTargetFromBossLogic(null);
                this.getNavigation().stop();
            }
        }
        if (oldTarget != null && oldTarget.equals(this.lastAttackerTargetUuid)) {
            this.lastAttackerTarget = null;
            this.lastAttackerTargetUuid = null;
        }
    }

    /** Giu dung mot chunk cua Boss ticking de duoi duoc player da doi chieu. */
    private void maintainPursuitChunkTicket() {
        if (this.level().isClientSide || this.isShadowClone()) return;
        if (com.bich.shenron.world.altar.AltarEncounter.bound(this)) {
            this.releasePursuitChunkTicket();
            return;
        }
        if (this.relentlessPursuitTargetUuid == null
                || !this.isEligiblePursuitTarget(this.relentlessPursuitTarget)) {
            this.releasePursuitChunkTicket();
            return;
        }
        if (!(this.level() instanceof ServerLevel serverLevel)) return;

        long currentChunk = ChunkPos.asLong(this.getBlockX() >> 4, this.getBlockZ() >> 4);
        String currentDimension = serverLevel.dimension().location().toString();
        boolean sameTicket = this.ownsPursuitForcedChunk && this.pursuitUsesRegionTicket
                && this.pursuitForcedChunk == currentChunk
                && currentDimension.equals(this.pursuitForcedChunkDimension);
        if (sameTicket && this.tickCount % 20 != 0) return;

        if (!sameTicket) this.releasePursuitChunkTicket();
        ServerWorldTasks.enqueue(serverLevel, () -> {
            // The entity may die, change phase/dimension or move before Post.
            if (this.isRemoved() || !this.isAlive() || this.level() != serverLevel
                    || this.isPhase4() || this.relentlessPursuitTargetUuid == null
                    || !this.isEligiblePursuitTarget(this.relentlessPursuitTarget)
                    || ChunkPos.asLong(this.getBlockX() >> 4, this.getBlockZ() >> 4) != currentChunk) return;
            serverLevel.getChunkSource().addRegionTicket(PURSUIT_CHUNK_TICKET,
                    new ChunkPos(currentChunk), 2, this.getUUID(), true);
            this.ownsPursuitForcedChunk = true;
            this.pursuitUsesRegionTicket = true;
            this.pursuitForcedChunk = currentChunk;
            this.pursuitForcedChunkDimension = currentDimension;
        });
    }

    private void releasePursuitChunkTicket() {
        if (!this.ownsPursuitForcedChunk || this.level().getServer() == null) {
            this.ownsPursuitForcedChunk = false;
            this.pursuitUsesRegionTicket = false;
            this.pursuitForcedChunk = Long.MIN_VALUE;
            this.pursuitForcedChunkDimension = "";
            return;
        }

        // Revoke local ownership BEFORE scheduling a callback. Never let a
        // nested removal release the same lease or read a newer chunk field.
        long releasedChunk = this.pursuitForcedChunk;
        String releasedDimension = this.pursuitForcedChunkDimension;
        boolean regionTicket = this.pursuitUsesRegionTicket;
        UUID ticketOwner = this.getUUID();
        this.ownsPursuitForcedChunk = false;
        this.pursuitUsesRegionTicket = false;
        this.pursuitForcedChunk = Long.MIN_VALUE;
        this.pursuitForcedChunkDimension = "";
        ResourceLocation dimensionId = ResourceLocation.tryParse(releasedDimension);
        if (dimensionId != null) {
            ResourceKey<Level> dimensionKey = ResourceKey.create(
                    Registries.DIMENSION, dimensionId);
            ServerLevel forcedLevel = this.level().getServer().getLevel(dimensionKey);
            if (forcedLevel != null) {
                ServerWorldTasks.enqueue(forcedLevel, () -> {
                    if (regionTicket) {
                        forcedLevel.getChunkSource().removeRegionTicket(PURSUIT_CHUNK_TICKET,
                                new ChunkPos(releasedChunk), 2, ticketOwner, true);
                    } else {
                        // One-time migration of the persistent chunk recorded
                        // by previous versions, outside the unload callback.
                        forcedLevel.setChunkForced(ChunkPos.getX(releasedChunk),
                                ChunkPos.getZ(releasedChunk), false);
                    }
                });
            }
        }
    }

    /** Player chet: bo khoa; logout/creative: tam ngung va nha forced chunk. */
    private LivingEntity resolveRelentlessPursuitTarget() {
        if (this.relentlessPursuitTargetUuid == null
                || this.level().getServer() == null) {
            this.releasePursuitChunkTicket();
            return null;
        }

        if (com.bich.shenron.world.altar.AltarEncounter.bound(this) && level() instanceof ServerLevel arena) {
            if (arena.getEntity(this.relentlessPursuitTargetUuid) instanceof LivingEntity living && isValidCombatTarget(living)) {
                this.relentlessPursuitTarget = living;
                return living;
            }
            clearRelentlessPursuitTarget();
            return null;
        }
        if (this.relentlessPursuitTargetIsPlayer) {
            ServerPlayer online = this.level().getServer().getPlayerList()
                    .getPlayer(this.relentlessPursuitTargetUuid);
            // Respawn co the thay player object truoc khi Boss tick tiep.
            if (this.relentlessPursuitTarget != null
                    && !this.relentlessPursuitTarget.isAlive()) {
                this.clearRelentlessPursuitTarget();
                return null;
            }
            if (online == null) {
                this.relentlessPursuitTarget = null;
                this.releasePursuitChunkTicket();
                return null;
            }
            if (!online.isAlive()) {
                this.clearRelentlessPursuitTarget();
                return null;
            }
            if (!this.isEligiblePursuitTarget(online)) {
                this.relentlessPursuitTarget = null;
                this.releasePursuitChunkTicket();
                return null;
            }
            this.relentlessPursuitTarget = online;
            return online;
        }

        if (this.relentlessPursuitTarget != null) {
            if (!this.relentlessPursuitTarget.isAlive()) {
                this.clearRelentlessPursuitTarget();
                return null;
            }
            if (isEligiblePursuitTarget(this.relentlessPursuitTarget)) {
                return this.relentlessPursuitTarget;
            }
            // Mob unload: giu UUID nhung nha chunk.
            this.relentlessPursuitTarget = null;
        }

        // Tuong thich NBT cu chua luu player flag.
        ServerPlayer onlinePlayer = this.level().getServer().getPlayerList()
                .getPlayer(this.relentlessPursuitTargetUuid);
        if (onlinePlayer != null) {
            this.relentlessPursuitTargetIsPlayer = true;
            if (!onlinePlayer.isAlive()) {
                this.clearRelentlessPursuitTarget();
                return null;
            }
            if (isEligiblePursuitTarget(onlinePlayer)) {
                this.relentlessPursuitTarget = onlinePlayer;
                return onlinePlayer;
            }
            this.releasePursuitChunkTicket();
            return null;
        }

        for (ServerLevel level : this.level().getServer().getAllLevels()) {
            Entity resolved = level.getEntity(this.relentlessPursuitTargetUuid);
            if (resolved instanceof LivingEntity living) {
                if (!living.isAlive()) {
                    clearRelentlessPursuitTarget();
                    return null;
                }
                if (isEligiblePursuitTarget(living)) {
                    this.relentlessPursuitTarget = living;
                    return living;
                }
            }
        }
        this.releasePursuitChunkTicket();
        return null;
    }

    private void addCombatThreat(LivingEntity attacker, double amount) {
        if (!this.isValidCombatTarget(attacker) || !Double.isFinite(amount) || amount <= 0.0D) {
            return;
        }
        this.combatThreat.merge(attacker.getUUID(), amount, Double::sum);
    }

    private LivingEntity selectBestThreatTarget(LivingEntity currentTarget) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return null;
        }

        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Map.Entry<UUID, Double> entry : this.combatThreat.entrySet()) {
            Entity entity = serverLevel.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity candidate)
                    || !this.isValidCombatTarget(candidate)
                    || this.distanceToSqr(candidate) > TACTICAL_TARGET_RANGE_SQR) {
                continue;
            }
            double distance = Math.sqrt(this.distanceToSqr(candidate));
            double healthRatio = candidate.getHealth() / Math.max(1.0F, candidate.getMaxHealth());
            double score = entry.getValue()
                    + Math.max(0.0D, 96.0D - distance) * 0.7D
                    + (this.hasLineOfSight(candidate) ? 22.0D : 0.0D)
                    + (healthRatio <= 0.30D ? 24.0D : 0.0D)
                    + (candidate instanceof Player ? 10.0D : 0.0D)
                    + (candidate == currentTarget ? 38.0D : 0.0D)
                    + (candidate == this.lastAttackerTarget ? 85.0D : 0.0D);
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }

        if (best == null && this.isValidLastAttacker(this.lastAttackerTarget)) {
            best = this.lastAttackerTarget;
        }
        return best;
    }

    private void decayCombatThreat() {
        if (!(this.level() instanceof ServerLevel serverLevel)) return;
        var iterator = this.combatThreat.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Double> entry = iterator.next();
            Entity entity = serverLevel.getEntity(entry.getKey());
            double decayed = entry.getValue() * 0.92D;
            if (!(entity instanceof LivingEntity candidate)
                    || !this.isValidCombatTarget(candidate)
                    || this.distanceToSqr(candidate) > TACTICAL_TARGET_RANGE_SQR
                    || decayed < 1.0D) {
                iterator.remove();
            } else {
                entry.setValue(decayed);
            }
        }
    }

    /** Threat scoring keeps a stable target while still reacting quickly to dangerous attackers. */
    private void tickSmartTargetAim() {
        if (this.isBasicAttackMovementLocked()) {
            faceBasicAttackTarget();
            return;
        }
        if (this.isAwakening() || this.isUltimateCasting()
                || this.isSpecialSkillCasting()) {
            return;
        }

        if(isPhase1()&&!com.bich.shenron.command.ForceSkillTest.active(this)){
            LivingEntity focus=getTarget();
            if(tickCount>=nextTacticalTargetTick){
                nextTacticalTargetTick=tickCount+TARGET_REASSESS_INTERVAL;
                decayCombatThreat();
                LivingEntity best=selectBestThreatTarget(isValidCombatTarget(focus)?focus:null);
                if(best!=null){setTargetFromBossLogic(best);focus=best;}
                else if(!isValidCombatTarget(focus)){setTargetFromBossLogic(null);focus=null;}
            }
            if(isValidCombatTarget(focus)&&hasLineOfSight(focus)){
                float yaw=(float)Math.toDegrees(Math.atan2(-(focus.getX()-getX()),focus.getZ()-getZ()));
                // MoveControl must face the retreat waypoint while creating ranged/heal spacing.
                // Forcing the body back toward the enemy here reverses forward locomotion each tick.
                if(!getNavigation().isDone()&&phase1Brain.desiredRange()>distanceTo(focus)+1)
                    phase1TurnTick=Integer.MIN_VALUE;
                else turnPhase1Toward(yaw);
            }
            return;
        }

        // TargetSelector co the vua tim thay mot player moi. Khoa ngay UUID cua
        // muc tieu dau tien de khoang cach, mat tam nhin va doi chieu khong xoa no.
        LivingEntity current = this.getTarget();
        if (this.relentlessPursuitTargetUuid == null && this.isValidCombatTarget(current)) {
            this.lockRelentlessPursuitTarget(current, false);
        }

        LivingEntity pursued = this.resolveRelentlessPursuitTarget();
        if (pursued != null) {
            if (pursued.level() == this.level()) {
                if (this.getTarget() != pursued) this.setTargetFromBossLogic(pursued);
                this.getLookControl().setLookAt(pursued, 60.0F, 60.0F);
            } else if (this.getTarget() != null) {
                // Mob.target khong duoc giu entity thuoc level khac. Pursuit se
                // dat lai target ngay sau khi teleport thanh cong.
                this.setTargetFromBossLogic(null);
            }
            return;
        }
        if (this.relentlessPursuitTargetUuid != null) {
            // Muc tieu dang logout/unload/creative: khong tu y doi sang nguoi khac.
            if (this.getTarget() != null) this.setTargetFromBossLogic(null);
            return;
        }

        boolean currentValid = this.isValidCombatTarget(current)
                && this.distanceToSqr(current) <= TACTICAL_TARGET_RANGE_SQR;
        if (currentValid && this.tickCount < this.nextTacticalTargetTick) {
            this.getLookControl().setLookAt(current, 60.0F, 60.0F);
            return;
        }

        this.nextTacticalTargetTick = this.tickCount + TARGET_REASSESS_INTERVAL;
        if (this.tickCount % 20 == 0) {
            this.decayCombatThreat();
        }

        LivingEntity best = this.selectBestThreatTarget(current);
        if (best != null) {
            if (current != best) this.setTargetFromBossLogic(best);
            this.lockRelentlessPursuitTarget(best, false);
            this.getLookControl().setLookAt(best, 60.0F, 60.0F);
        } else if (!currentValid) {
            this.setTargetFromBossLogic(null);
        }
    }

    /** Anti-escape dung chung cho moi phase. */
    private void tickRelentlessPursuit() {
        if (this.level().isClientSide || !this.isAlive()) return;
        if(isPhase1())return; // The Phase-1 FSM owns bounded, telegraphed relocation.
        if (this.pursuitTeleportCooldownTicks > 0) this.pursuitTeleportCooldownTicks--;

        LivingEntity current = this.getTarget();
        if (this.relentlessPursuitTargetUuid == null && this.isValidCombatTarget(current)) {
            this.lockRelentlessPursuitTarget(current, false);
        }
        LivingEntity pursued = this.resolveRelentlessPursuitTarget();
        if (pursued == null) {
            this.pursuitNoLineOfSightTicks = 0;
            this.pursuitStuckTicks = 0;
            this.previousPursuitCheckPosition = null;
            this.releasePursuitChunkTicket();
            if (this.relentlessPursuitTargetUuid != null
                    && this.getTarget() != null) {
                this.setTargetFromBossLogic(null);
                this.getNavigation().stop();
            }
            return;
        }
        this.maintainPursuitChunkTicket();
        if (this.isAwakening() || this.phase2FlightMovementLocked
                || this.isUltimateCasting() || this.isSpecialSkillCasting()
                || this.isComboAttackActive()) {
            this.pursuitStuckTicks = 0;
            this.previousPursuitCheckPosition = this.position();
            return;
        }

        if (pursued.level() != this.level()) {
            // Clone khong bo chu nhan de duoi qua chieu khac.
            if (this.isShadowClone()) {
                clearRelentlessPursuitTarget();
                return;
            }
            if (this.pursuitTeleportCooldownTicks > 0
                    || !(pursued.level() instanceof ServerLevel targetLevel)) return;

            Vec3 destination = findPursuitTeleportDestination(targetLevel, pursued);
            if (destination == null) {
                this.pursuitTeleportCooldownTicks = PURSUIT_RETRY_COOLDOWN_TICKS;
                return;
            }

            ServerLevel oldLevel = (ServerLevel) this.level();
            Vec3 departure = this.position();
            this.getNavigation().stop();
            this.setTargetFromBossLogic(null);
            boolean changedDimension = this.teleportTo(
                    targetLevel, destination.x, destination.y, destination.z,
                    java.util.Set.of(), this.getYRot(), this.getXRot());
            if (!changedDimension) {
                this.pursuitTeleportCooldownTicks = PURSUIT_RETRY_COOLDOWN_TICKS;
                return;
            }

            rebuildNavigationAfterDimensionTeleport();
            this.maintainPursuitChunkTicket();
            this.setDeltaMovement(Vec3.ZERO);
            this.setTargetFromBossLogic(pursued);
            this.getLookControl().setLookAt(pursued, 90.0F, 90.0F);
            oldLevel.sendParticles(ParticleTypes.END_ROD, departure.x, departure.y + getBbHeight() * .5, departure.z,
                    28, .5D, .8D, .5D, .12D);
            targetLevel.sendParticles(ParticleTypes.FLASH, getX(), getY() + getBbHeight() * .5, getZ(),
                    1, 0, 0, 0, 0);
            targetLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.15F, 0.75F);
            this.pursuitNoLineOfSightTicks = 0;
            this.pursuitStuckTicks = 0;
            this.previousPursuitCheckPosition = this.position();
            this.pursuitTeleportCooldownTicks = PURSUIT_TELEPORT_COOLDOWN_TICKS;
            return;
        }

        if (this.getTarget() != pursued) this.setTargetFromBossLogic(pursued);
        if (this.hasLineOfSight(pursued)) this.pursuitNoLineOfSightTicks = 0;
        else this.pursuitNoLineOfSightTicks = Math.min(
                200, this.pursuitNoLineOfSightTicks + 1);

        double pursuitDistanceSqr = this.distanceToSqr(pursued);
        if (this.tickCount % 5 == 0) {
            Vec3 currentPosition = this.position();
            if (this.previousPursuitCheckPosition != null
                    && pursuitDistanceSqr > 10.0D * 10.0D
                    && !this.getNavigation().isDone()
                    && currentPosition.distanceToSqr(this.previousPursuitCheckPosition) < 0.04D) {
                this.pursuitStuckTicks = Math.min(60, this.pursuitStuckTicks + 5);
            } else {
                this.pursuitStuckTicks = Math.max(0, this.pursuitStuckTicks - 8);
            }
            this.previousPursuitCheckPosition = currentPosition;
        }

        boolean tooFar = pursuitDistanceSqr > PURSUIT_TELEPORT_TRIGGER_SQR;
        boolean hiddenTooLong = this.pursuitNoLineOfSightTicks >= 30
                && pursuitDistanceSqr > (usesPhase123Tactics() ? 16.0D : 100.0D);
        boolean pathStalled = this.pursuitStuckTicks >= 20;
        if (this.pursuitTeleportCooldownTicks > 0
                || (!tooFar && !hiddenTooLong && !pathStalled)
                || !(this.level() instanceof ServerLevel serverLevel)) return;

        Vec3 destination = findPursuitTeleportDestination(serverLevel, pursued);
        if (destination == null) {
            this.pursuitTeleportCooldownTicks = PURSUIT_RETRY_COOLDOWN_TICKS;
            return;
        }
        Vec3 departure = this.position();
        this.teleportTo(destination.x, destination.y, destination.z);
        if (this.position().distanceToSqr(destination) < .01) publishCombatBlink(serverLevel, departure);
        this.setDeltaMovement(Vec3.ZERO);
        this.getNavigation().stop();
        this.setTargetFromBossLogic(pursued);
        this.getLookControl().setLookAt(pursued, 90.0F, 90.0F);
        serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.85F);
        this.pursuitNoLineOfSightTicks = 0;
        this.pursuitStuckTicks = 0;
        this.previousPursuitCheckPosition = this.position();
        this.pursuitTeleportCooldownTicks = PURSUIT_TELEPORT_COOLDOWN_TICKS;
    }

    /** Teleport lien chieu phai tao lai navigation bang Level moi. */
    private void publishCombatBlink(ServerLevel level, Vec3 departure) {
        level.sendParticles(ParticleTypes.END_ROD, departure.x, departure.y + getBbHeight() * .5, departure.z,
                24, .45D, .75D, .45D, .10D);
    }

    private void rebuildNavigationAfterDimensionTeleport() {
        boolean keepFlying = this.isPhase2() && (this.isAirborne() || this.landingRequested);
        if (keepFlying) {
            this.navigation = new FlyingPathNavigation(this, this.level());
            this.navigation.setCanFloat(true);
            this.moveControl = createCombatFlightControl();
            this.flightNavigationInstalled = true;
            this.landingRequested = false;
            this.setNoGravity(true);
            this.setAirborne(true);
        } else {
            this.navigation = new GroundPathNavigation(this, this.level());
            this.navigation.setCanFloat(true);
            this.moveControl = new MoveControl(this);
            this.flightNavigationInstalled = false;
            this.landingRequested = false;
            this.setNoGravity(false);
            this.setAirborne(false);
        }
        this.nextFlightDestinationTick = 0;
        this.nextFlightDecisionTick = this.tickCount + 20;
        this.previousFlightCheckPosition = this.position();
        this.flightStuckTicks = 0;
    }

    private Vec3 findPursuitTeleportDestination(ServerLevel level, LivingEntity pursued) {
        Vec3 movement = pursued.getDeltaMovement();
        Vec3 center = pursued.position().add(
                Mth.clamp(movement.x * 2.0D, -2.0D, 2.0D), 0.0D,
                Mth.clamp(movement.z * 2.0D, -2.0D, 2.0D));
        int centerY = Mth.floor(pursued.getY());
        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = this.getRandom().nextDouble() * Math.PI * 2.0D;
            double radius = PURSUIT_TELEPORT_MIN_DISTANCE
                    + this.getRandom().nextDouble()
                    * (PURSUIT_TELEPORT_MAX_DISTANCE - PURSUIT_TELEPORT_MIN_DISTANCE);
            double x = center.x + Math.cos(angle) * radius;
            double z = center.z + Math.sin(angle) * radius;
            for (int offset : PURSUIT_HEIGHT_OFFSETS) {
                int y = centerY + offset;
                BlockPos feet = BlockPos.containing(x, y, z);
                BlockPos floor = feet.below();
                boolean requiresFloor = usesPhase123Tactics() ? !this.isAirborne()
                        : !this.isPhase2() && pursued.onGround();
                if (y <= level.getMinBuildHeight()
                        || y + this.getBbHeight() >= level.getMaxBuildHeight()
                        || !level.hasChunkAt(feet)
                        || !level.getWorldBorder().isWithinBounds(feet)
                        || (requiresFloor && !level.getBlockState(floor)
                        .isFaceSturdy(level, floor, Direction.UP))
                        || !level.getFluidState(feet).isEmpty()
                        || !level.getFluidState(feet.above()).isEmpty()) continue;
                AABB box = this.getBoundingBox().move(
                        x - this.getX(), y - this.getY(), z - this.getZ());
                boolean safe = !usesPhase123Tactics()
                        || (level.getWorldBorder().isWithinBounds(box)
                            && level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                                BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                            && !level.containsAnyLiquid(box));
                if (safe && level.noCollision(this, box)
                        && !box.intersects(pursued.getBoundingBox().inflate(0.75D))) {
                    return new Vec3(x, y, z);
                }
            }
        }
        return null;
    }

    public boolean hasCounterattackRequest() {
        return this.counterattackRequested
                &&(!usesPhase2Tactics()||tickCount-lastIncomingHitTick<=COUNTER_HIT_WINDOW);
    }

    public boolean consumeCounterattackRequest() {
        if (!this.hasCounterattackRequest()) {
            return false;
        }
        this.counterattackRequested = false;
        return true;
    }

    private void breakActiveCombo() {
        if (this.attackTicksRemaining <= 0) {
            return;
        }

        this.cancelComboAttack();
        this.comboRecoveryTicks = this.isVoidRage() ? 12 : (this.isPhase2() ? 24 : 32);
        this.getNavigation().stop();

        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 1.0D, this.getZ(),
                    35, .8D, .9D, .8D, .12D);
            serverLevel.playSound(
                    null,
                    this.getX(), this.getY(), this.getZ(),
                    SoundEvents.SHIELD_BREAK,
                    SoundSource.HOSTILE,
                    1.0F,
                    0.7F
            );
        }
    }

    public void openSpecialComboBreakWindow(int ticks) {
        if (!this.level().isClientSide && ticks > 0) {
            this.specialComboInterrupted = false;
            this.specialComboBreakWindowTicks = Math.max(
                    this.specialComboBreakWindowTicks,
                    ticks
            );
        }
    }

    public boolean consumeSpecialComboInterrupted() {
        boolean interrupted = this.specialComboInterrupted;
        this.specialComboInterrupted = false;
        this.specialComboBreakWindowTicks = 0;
        return interrupted;
    }

    // ==============================
    // CONSTRUCTOR
    // ==============================
    // ===============================
// SHENRON - PHASE SYSTEM
// ===============================

    // Cac trang thai cua Shenron
    private static final EntityDataAccessor<Long> RESTORATION_END =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> RESTORATION_STUN_END =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> RESTORATION_COUNT =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private final ShenronRestorationRitual restoration = new ShenronRestorationRitual(this);

    public ShenronRestorationRitual restoration() { return restoration; }
    void syncRestoration(int count, long end, long stunEnd) {
        entityData.set(RESTORATION_COUNT, count);
        entityData.set(RESTORATION_END, end);
        entityData.set(RESTORATION_STUN_END, stunEnd);
    }
    public int restorationCount() { return entityData.get(RESTORATION_COUNT); }
    public long restorationRemaining() { return Math.max(0, entityData.get(RESTORATION_END) - level().getGameTime()); }
    public long restorationStunRemaining() { return Math.max(0, entityData.get(RESTORATION_STUN_END) - level().getGameTime()); }
    public boolean isRestoring() { return entityData.get(RESTORATION_END) != 0; }
    public boolean restorationStunned() { return !isPhase5() && restorationStunRemaining() > 0; }
    public boolean isRestorationLocked() { return isRestoring() || entityData.get(RESTORATION_STUN_END) != 0; }

    // No persistent NoAI, Invulnerable or NoGravity flag for an interruptible channel.
    @Override public boolean isEffectiveAi() {
        return super.isEffectiveAi() && (restoration == null || !isRestorationLocked());
    }

    private ShenronTacticalRules.Phase2 restorationBrain(int phase) {
        return switch (phase) {
            case 5 -> phase5Brain;
            case 3 -> phase3Brain;
            default -> phase2Brain;
        };
    }

    void cancelRestorationCast(int castPhase) {
        if (level().isClientSide) return;
        stopTriggeredAnim("attack_controller", "inherited_heal");
        String key = castPhase == 1 ? "PHASE1_HEAL" : "INHERITED_HEAL";
        (castPhase == 1 ? phase1Brain.coverage() : phaseCoverage.computeIfAbsent(castPhase, keyPhase -> new com.bich.shenron.combat.SkillCoverage())).finished(key, false, false);
        ArenaResonance.finish(this, ArenaResonanceProfile.INHERITED_HEAL, false, 0);
        if (castPhase == 1) phase1Brain.interrupted(tickCount);
        else restorationBrain(castPhase).interrupted(tickCount);
    }

    void finishRestoration(boolean success) {
        if (level().isClientSide) return;
        stopTriggeredAnim("attack_controller", "inherited_heal");
        if (success) {
            float before = getHealth();
            setHealthFromBossLogic(ShenronRestorationRules.healed(before, getMaxHealth()));
            float restored = getHealth() - before;
            if (restored > 0) {
                ArenaResonance.impact(this, ArenaResonanceProfile.INHERITED_HEAL, position());
                InheritedHealVisual.healed(this, restored, getMaxHealth());
            }
        }
        ArenaResonance.finish(this, ArenaResonanceProfile.INHERITED_HEAL, success, 0);
        String key = isPhase1() ? "PHASE1_HEAL" : "INHERITED_HEAL";
        getSkillCoverage().finished(key, success, false);
        if (isPhase1()) phase1Brain.finished(tickCount, false);
        else if (isPhase5() && !success) phase5Brain.resumeAfterRestoration(tickCount);
        else restorationBrain(getCombatPhase()).finished(key, success, false, false, tickCount);
    }

    private static final int PHASE_ONE = 0;
    private static final int AWAKENING = 1;
    private static final int PHASE_TWO = 2;
    private static final int PHASE_THREE = 3;
    private static final int PHASE_FOUR = 4;
    private static final int PHASE_FIVE = 5;
    private static final float PHASE_FOUR_MAX_SHIELD = 24000.0F;
    private static final float PHASE_TWO_MAX_SHIELD = 6000.0F;
    private static final float PHASE_THREE_MAX_SHIELD = 12000.0F;
    // Phase 5 uses its dedicated 64,000-point Ether shield.
    private static final float PHASE_FIVE_MAX_SHIELD = 64000.0F;
    private static final int PHASE4_CHANT_TICKS = 100;
    private static final int PHASE4_CROSS_FADE_TICKS = LindverEntity.SUMMON_DURATION_TICKS;
    private static final int PHASE4_SUMMON_TOTAL_TICKS =
            PHASE4_CHANT_TICKS + PHASE4_CROSS_FADE_TICKS;
    private UUID phase4LindverUUID;
    private LindverEntity phase4BodyHandle;
    private BlockPos phase4BodyLastPos;
    private BlockPos phase4RecoveryTicket;
    private long phase4RecoveryStarted,phase4RecoveryRetry;
    private long phase4NextSpawnTick;
    private Vec3 phase4RitualOrigin;
    private float phase4RitualFacing;
    private int phase4CueMask;
    private UUID phase4FocusIntent;
    private static final EntityDataAccessor<java.util.Optional<UUID>> DATA_INVOCATION_GENERATION=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<java.util.Optional<UUID>> DATA_INVOCATION_BODY=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_INVOCATION_BODY_ID=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<java.util.Optional<BlockPos>> DATA_INVOCATION_GROUND=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Boolean> DATA_INVOCATION_PAUSED=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DATA_INVOCATION_DIMENSION=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.STRING);

    // Dong bo trang thai tu Server sang Client
    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(
                    ShenronBossEntity.class,
                    EntityDataSerializers.INT
            );
    private static final EntityDataAccessor<Boolean> DATA_PHASE3_AWAKENING =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_PHASE4_SUMMON_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);

    // Thoi gian thuc tinh: 200 tick = 10 giay
    private static final int AWAKENING_DURATION = 200;

    // Bat dau gam va bung nang luong tu giay 8.2
    private static final int AWAKENING_ROAR_TICK = 164;
    private static final double AWAKENING_CINEMATIC_RADIUS = 48.0D;

    // Bat dau bay len tu giay 6, cao toi da 1.5 block
    private static final int AWAKENING_ASCEND_START_TICK = 120;
    private static final double AWAKENING_ASCEND_HEIGHT = 1.5D;
    private static final double AWAKENING_ASCEND_SPEED = 0.035D;

    private static final EntityDataAccessor<Integer> DATA_PHASE5_AWAKENING_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);

    // 0 outside the 12-second charge; synced for late-tracking animation.
    private static final EntityDataAccessor<Integer> DATA_ANNIHILATION_CHARGE_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);

    public int getAnnihilationChargeTicks() {
        return this.entityData.get(DATA_ANNIHILATION_CHARGE_TICKS);
    }

    private static final EntityDataAccessor<Long> DATA_TEMPORAL_END =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);

    public float getOrbitalShieldDurability(int slot) {
        return slot >= 0 && slot < DATA_ORBITAL_SHIELDS.size()
                ? this.entityData.get(DATA_ORBITAL_SHIELDS.get(slot)) : 0.0F;
    }
    public void setOrbitalShieldDurability(int slot, float value) {
        if (!this.level().isClientSide && slot >= 0 && slot < DATA_ORBITAL_SHIELDS.size())
            this.entityData.set(DATA_ORBITAL_SHIELDS.get(slot),
                    com.bich.shenron.combat.ShenronOrbitalShieldRules.clamp(value));
    }
    public boolean hasOrbitalShields() {
        for (int i = 0; i < DATA_ORBITAL_SHIELDS.size(); i++)
            if (this.getOrbitalShieldDurability(i) > 0.0F) return true;
        return false;
    }
    public long getOrbitalShieldBorn() { return this.entityData.get(DATA_ORBITAL_BORN); }
    public void setOrbitalShieldBorn(long tick) {
        if (!this.level().isClientSide) this.entityData.set(DATA_ORBITAL_BORN, tick);
    }
    public long getOrbitalShieldHit() { return this.entityData.get(DATA_ORBITAL_HIT); }
    public void setOrbitalShieldHit(long value) {
        if (!this.level().isClientSide) this.entityData.set(DATA_ORBITAL_HIT, value);
    }

    private int temporalClientSteps = 1;
    public void setTemporalClientSteps(int steps) { this.temporalClientSteps = steps; }
    public float temporalRenderPartial(float partial) {
        return partial * this.temporalClientSteps - (this.temporalClientSteps - 1);
    }
    private static final EntityDataAccessor<Long> DATA_ABSOLUTE_COMMAND_START =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final RawAnimation ABSOLUTE_COMMAND_ANIMATION =
            RawAnimation.begin().thenPlayAndHold("animation.shenron.absolute_command_v2");

    public void setAbsoluteCommandStart(long tick) { entityData.set(DATA_ABSOLUTE_COMMAND_START, tick); }

    public long getTemporalEndTick() { return this.entityData.get(DATA_TEMPORAL_END); }
    public void setTemporalEndTick(long value) {
        if (!(this.level() instanceof ServerLevel serverLevel) || this.getTemporalEndTick() == value) return;
        this.entityData.set(DATA_TEMPORAL_END, value);
        // Send activation/expiration immediately instead of waiting for the normal tracker interval.
        serverLevel.getChunkSource().broadcast(this,
                new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(this.getId(),
                        java.util.List.of(SynchedEntityData.DataValue.create(DATA_TEMPORAL_END, value))));
    }

    public boolean isAnnihilationCharging() {
        return this.isPhase5() && this.getAnnihilationChargeTicks() > 0;
    }

    /** Server-only; intentionally not saved across world reloads. */
    public void setAnnihilationChargeTicks(int ticks) {
        if (this.level().isClientSide) return;
        int safeTicks = Mth.clamp(ticks, 0, 240);
        this.entityData.set(DATA_ANNIHILATION_CHARGE_TICKS, safeTicks);
        if (safeTicks > 0) this.setInvulnerable(true);
        else if (!this.isPhase4() && !this.isFinalRage() && !this.isAwakening() && !this.isDeathCharging()
                && !this.isDeathCinematic() && !this.isDeathLanding()) this.setInvulnerable(false);
    }

    private static final EntityDataAccessor<java.util.Optional<UUID>> DATA_SHIELD_BAR_UUID =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    private static final java.util.List<EntityDataAccessor<Float>> DATA_ORBITAL_SHIELDS = java.util.List.of(
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT),
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT),
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT),
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT),
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT));
    private static final EntityDataAccessor<Long> DATA_ORBITAL_BORN =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_ORBITAL_HIT =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> DATA_DOMAIN_OFFSET =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    @Override public long temporalOffset() { return this.entityData.get(DATA_DOMAIN_OFFSET); }
    @Override public void temporalOffset(long value) { this.entityData.set(DATA_DOMAIN_OFFSET, Math.max(0L,value)); }


    private static final EntityDataAccessor<Long> DATA_SCYTHE_START = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> DATA_SCYTHE_YAW = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_SCYTHE_GROUND = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SCYTHE_LOCKED = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> DATA_SCYTHE_ANCHOR = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Float> DATA_SCYTHE_FLOOR = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_GRAB_AGE = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_GRAB_SAMPLE = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<org.joml.Vector3f> DATA_GRAB_OFFSET = SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.VECTOR3);
    private int throatGrabPhase;

    public void updateThroatGrabPose(int age) {
        entityData.set(DATA_GRAB_AGE, age);
        entityData.set(DATA_GRAB_SAMPLE, level().getGameTime());
        if (age == 0) {
            throatGrabPhase = getCombatPhase();
            entityData.set(DATA_GRAB_OFFSET, new org.joml.Vector3f());
        }
    }

    public double throatGrabAge(float partial) {
        int age = entityData.get(DATA_GRAB_AGE);
        if (age < 0) return -1;
        long elapsed = Math.max(0, level().getGameTime() - entityData.get(DATA_GRAB_SAMPLE));
        if (age >= com.bich.shenron.combat.ThroatGrabPose.THROW) return age + elapsed + partial;
        if (!level().isClientSide) return age + partial;
        double rate = com.bich.shenron.temporal.TemporalDominion.rate(this);
        return Math.clamp(age + (Math.min(2, elapsed) + partial) * rate, 0,
                com.bich.shenron.combat.ThroatGrabPose.THROW - .001);
    }

    public void setThroatGrabOffset(Vec3 offset) {
        entityData.set(DATA_GRAB_OFFSET, offset.toVector3f());
    }

    public Vec3 throatGrabPalm(Vec3 origin, float yaw, double age) {
        return com.bich.shenron.combat.CastingSockets.shenron(com.bich.shenron.combat.CastingSockets.form(this),
                origin, yaw, getScale(), "throat_grab", age,
                com.bich.shenron.combat.CastingSockets.Socket.PALM_R).point();
    }

    public Vec3 throatGrabFeet(LivingEntity victim, double age) {
        var offset = entityData.get(DATA_GRAB_OFFSET);
        int catchAge = com.bich.shenron.combat.ThroatGrabPose.CATCH;
        double blend = 1 - com.bich.shenron.combat.ThroatGrabPose.ease(age, catchAge, catchAge + 6);
        return throatGrabPalm(position(), getYRot(), age)
                .add(offset.x() * blend, offset.y() * blend
                        - com.bich.shenron.combat.ThroatGrabPose.throatHeight(victim), offset.z() * blend);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        if (passenger instanceof LivingEntity living && entityData.get(DATA_GRAB_AGE) >= 0) {
            Vec3 feet = throatGrabFeet(living, Math.min(com.bich.shenron.combat.ThroatGrabPose.THROW, throatGrabAge(0)));
            move.accept(passenger, feet.x, feet.y, feet.z);
        } else super.positionRider(passenger, move);
    }

    @Override public boolean shouldRiderSit() { return entityData.get(DATA_GRAB_AGE) < 0; }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return entityData.get(DATA_GRAB_AGE) >= 0 ? passenger.position() : super.getDismountLocationForPassenger(passenger);
    }
    public float getScytheFloor(){return entityData.get(DATA_SCYTHE_FLOOR);}
    public void setScytheFloor(float value){if(!level().isClientSide)entityData.set(DATA_SCYTHE_FLOOR,value);}
    public void setScytheStart(long value){if(!level().isClientSide)entityData.set(DATA_SCYTHE_START,value);}
    public void setScytheYaw(float value){if(!level().isClientSide)entityData.set(DATA_SCYTHE_YAW,value);}
    public float getScytheYaw(){return entityData.get(DATA_SCYTHE_YAW);}
    public long getScytheStart(){return entityData.get(DATA_SCYTHE_START);}
    public boolean getScytheGroundImpact(){return entityData.get(DATA_SCYTHE_GROUND);}
    public void setScytheGroundImpact(boolean value){if(!level().isClientSide)entityData.set(DATA_SCYTHE_GROUND,value);}
    public void setScytheLocked(boolean value){if(!level().isClientSide)entityData.set(DATA_SCYTHE_LOCKED,value);}
    public void setScytheAnchor(Vec3 p){if(!level().isClientSide){var tag=new CompoundTag();tag.putDouble("X",p.x);tag.putDouble("Y",p.y);tag.putDouble("Z",p.z);entityData.set(DATA_SCYTHE_ANCHOR,tag);}}
    public Vec3 getScytheAnchor(){var tag=entityData.get(DATA_SCYTHE_ANCHOR);return tag.contains("X")?new Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z")):position();}
    public double scytheAge(float partial){long start=entityData.get(DATA_SCYTHE_START);return start<0?-1:level().getGameTime()-start+partial;}
    public boolean isScytheCharging(){double age=scytheAge(0);return age>=0&&age<120;}
    public boolean isScytheMovementLocked(){return entityData.get(DATA_SCYTHE_LOCKED)&&com.bich.shenron.combat.ShenronScythe.active(this)&&isAlive()&&!isDeathCharging()&&!isDeathCinematic()&&!isDeathLanding();}
    @Override public boolean canUsePortal(boolean allowPassengers) {
        return !isRestorationLocked() && super.canUsePortal(allowPassengers);
    }

    @Override public boolean canChangeDimensions(Level from, Level to) {
        return !isRestorationLocked() && super.canChangeDimensions(from, to);
    }

    @Override public void travel(Vec3 input){if(isRestorationLocked() || isScytheMovementLocked()){setDeltaMovement(Vec3.ZERO);return;}super.travel(input);}
    @Override public void move(net.minecraft.world.entity.MoverType type,Vec3 motion){if(!isRestorationLocked() && !isScytheMovementLocked())super.move(type,motion);}
    @Override public void teleportTo(double x,double y,double z){
        if(!isRestorationLocked()&&!isScytheMovementLocked()&&com.bich.shenron.world.altar.AltarEncounter.canTeleport(this,level(),new Vec3(x,y,z)))
            super.teleportTo(x,y,z);
    }
    @Override public boolean teleportTo(ServerLevel level,double x,double y,double z,java.util.Set<net.minecraft.world.entity.RelativeMovement> relatives,float yaw,float pitch){
        return !isRestorationLocked()&&!isScytheMovementLocked()&&com.bich.shenron.world.altar.AltarEncounter.canTeleport(this,level,new Vec3(x,y,z))
                &&super.teleportTo(level,x,y,z,relatives,yaw,pitch);
    }

    public java.util.Optional<UUID> getShieldHudId() { return this.entityData.get(DATA_SHIELD_BAR_UUID); }

    private double cinematicRenderPartial;
    private int presentedCinematicKind;
    /** Client renderer bookkeeping only: no gameplay state or clock. */
    public boolean cinematicPoseBoundary(){
        int kind=!hasCinematicPose()?0:isPhaseFiveAwakening()?5:isPhaseFourSummoning()?4:isPhase3Awakening()?3:2;
        if(kind==presentedCinematicKind)return false;
        presentedCinematicKind=kind;return true;
    }
    public boolean isSilverAwakening(){return hasCinematicPose() && getCinematicDuration()==200;}
    public boolean hasCinematicPose(){
        return !isFinalRage() && !isDeathCharging() && !isDeathLanding() && !isDeathCinematic()
                && (isAwakening() || isPhaseFourSummoning());
    }
    public boolean shouldRenderSovereign(){
        return isAlive() && !isRemoved() && isPhase5() && (!isShadowClone() || isPhase5Mirror())
                && !isDeathCharging() && !isDeathLanding() && !isDeathCinematic();
    }
    public int getCinematicDuration(){
        return isPhaseFiveAwakening() || isPhase3Awakening()?400
                : isPhaseFourSummoning()?PHASE4_SUMMON_TOTAL_TICKS
                : this.entityData.get(DATA_PHASE)==AWAKENING?AWAKENING_DURATION:0;
    }
    public int getCinematicElapsed(){
        return isPhaseFiveAwakening()?getPhaseFiveAwakeningTicks()
                : isPhase3Awakening()?this.entityData.get(DATA_PHASE3_AWAKENING_TICKS)
                : isPhaseFourSummoning()?getPhaseFourSummonTicks()
                : this.entityData.get(DATA_PHASE)==AWAKENING?this.entityData.get(DATA_AWAKENING_TICKS):0;
    }

    // Identity changes only at entry/fallback, not every tick. Vanilla rotation packets carry angles.
    private static final EntityDataAccessor<java.util.Optional<UUID>> DATA_AWAKENING_GAZE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private float awakeningGazeBody, awakeningGazeHead, awakeningGazePitch;
    private long awakeningGazeWorldTick = Long.MIN_VALUE;
    private int awakeningGazeAbsentTicks;
    private boolean awakeningGazeInitialized;

    public java.util.Optional<UUID> getAwakeningGazeTargetUUID() { return entityData.get(DATA_AWAKENING_GAZE); }

    public boolean hasAwakeningGaze() {
        return hasCinematicPose() && !isInvisible() && !isShadowClone();
    }

    private boolean validAwakeningGazePlayer(net.minecraft.world.entity.player.Player player) {
        return player != null && player.level() == level() && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && distanceToSqr(player) <= 128.0D * 128.0D;
    }

    private net.minecraft.world.entity.player.Player nearestAwakeningGazePlayer() {
        net.minecraft.world.entity.player.Player best = null;
        double distance = Double.MAX_VALUE;
        for (var player : level().players()) if (validAwakeningGazePlayer(player)) {
            double candidate = distanceToSqr(player);
            if (candidate < distance) { distance = candidate; best = player; }
        }
        return best;
    }

    private void beginAwakeningGaze(Entity preferred) {
        if (level().isClientSide) return;
        var player = preferred instanceof net.minecraft.world.entity.player.Player p && validAwakeningGazePlayer(p)
                ? p : nearestAwakeningGazePlayer();
        entityData.set(DATA_AWAKENING_GAZE, player == null ? java.util.Optional.empty() : java.util.Optional.of(player.getUUID()));
        awakeningGazeBody = yBodyRot; awakeningGazeHead = getYHeadRot(); awakeningGazePitch = getXRot();
        awakeningGazeInitialized = true; awakeningGazeAbsentTicks = 0;
        awakeningGazeWorldTick = level().getGameTime();
    }

    private void clearAwakeningGaze() {
        if (level().isClientSide) return;
        entityData.set(DATA_AWAKENING_GAZE, java.util.Optional.empty());
        awakeningGazeInitialized = false; awakeningGazeWorldTick = Long.MIN_VALUE;
    }

    private void tickAwakeningGaze() {
        if (!hasAwakeningGaze()) { clearAwakeningGaze(); return; }
        if (!awakeningGazeInitialized) beginAwakeningGaze(null);
        long now = level().getGameTime();
        if (awakeningGazeWorldTick != now) {
            awakeningGazeWorldTick = now;
            var player = getAwakeningGazeTargetUUID().map(level()::getPlayerByUUID).orElse(null);
            if (!validAwakeningGazePlayer(player)) {
                player = nearestAwakeningGazePlayer();
                entityData.set(DATA_AWAKENING_GAZE, player == null ? java.util.Optional.empty() : java.util.Optional.of(player.getUUID()));
            }
            if (player != null) {
                awakeningGazeAbsentTicks = 0;
                Vec3 delta = player.getEyePosition().subtract(getEyePosition());
                float yaw = delta.horizontalDistanceSqr() < 1.0E-8 ? awakeningGazeHead
                        : (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
                float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
                float offset = Mth.wrapDegrees(yaw - awakeningGazeBody);
                // The body supports a sustained wide look; the head never turns around its own neck.
                if (Math.abs(offset) > 45.0F)
                    awakeningGazeBody = Mth.approachDegrees(awakeningGazeBody, yaw - Math.copySign(45.0F, offset), 8.0F);
                awakeningGazeHead = Mth.approachDegrees(awakeningGazeHead, yaw, 12.0F);
                awakeningGazeHead = awakeningGazeBody + Mth.clamp(Mth.wrapDegrees(awakeningGazeHead - awakeningGazeBody), -70, 70);
                awakeningGazePitch = Mth.approachDegrees(awakeningGazePitch, Mth.clamp(pitch, -80, 80), 8);
            } else if (++awakeningGazeAbsentTicks > 20) {
                awakeningGazeHead = Mth.approachDegrees(awakeningGazeHead, awakeningGazeBody, 4);
                awakeningGazePitch = Mth.approachDegrees(awakeningGazePitch, 0, 3);
            }
        }
        // Also reapply after an entity tick that follows the world-clock cinematic hook.
        setYRot(awakeningGazeBody); yBodyRot = awakeningGazeBody;
        setYHeadRot(awakeningGazeHead); setXRot(awakeningGazePitch);
    }
    public float getCinematicTicks(float partial){
        int elapsed=getCinematicElapsed(),duration=getCinematicDuration();
        // The materialization boundary may be waiting for a legal, loaded Lindver.
        boolean blocked=isPhaseFourSummoning() && (elapsed==PHASE4_CHANT_TICKS||isInvocationPaused()
                ||level().isClientSide&&elapsed>=100&&entityData.get(DATA_INVOCATION_BODY).isPresent()&&getInvocationBody()==null);
        if(blocked)return elapsed;
        float sampled=com.bich.shenron.combat.ShenronCinematicPresentation.sample(elapsed,duration,
                entityData.get(DATA_CINEMATIC_SAMPLE),level().getGameTime(),partial,level().isClientSide,blocked);
        return isPhaseFourSummoning()?Math.min(sampled,entityData.get(DATA_INVOCATION_BODY).isEmpty()?100:139.999F):sampled;
    }
    /** Advances only cinematic work; temporal combat rates and Final Rage remain independent. */
    public void advanceCinematicTimeline(){
        advanceCinematicTimeline(false);
    }
    public void advanceCinematicTimeline(boolean entityTickSkipped){
        if(level().isClientSide || !isAlive() || isRemoved())return;
        if(!hasCinematicPose()){clearAwakeningGaze();return;}
        long now=level().getGameTime();
        if(entityData.get(DATA_CINEMATIC_SAMPLE)==now){tickAwakeningGaze();return;}
        entityData.set(DATA_CINEMATIC_SAMPLE,now);
        if(entityTickSkipped && (isPhase3Awakening() || entityData.get(DATA_PHASE)==AWAKENING)){
            // Vanilla movement did not run: retain the authored ascent speed on this world step.
            move(net.minecraft.world.entity.MoverType.SELF,getDeltaMovement().multiply(0,1,0));
            fallDistance=0;
        }
        if(isPhase4() && level() instanceof ServerLevel level)tickPhaseFour(level);
        else if(isPhaseFiveAwakening())tickPhaseFiveAwakening();
        else tickPhaseSystem();
        if (entityTickSkipped) syncHud(null);
        tickAwakeningGaze();
    }

    public boolean isPhaseFiveAwakening() {
        return this.isPhase5() && this.entityData.get(DATA_PHASE5_AWAKENING_TICKS) > 0;
    }

    public static final int PHASE5_AWAKENING_DURATION = com.bich.shenron.combat.ShenronPhase5Rules.DURATION;
    private double phase5AnchorX, phase5AnchorZ;
    private float phase5Facing;
    private int rebirthCueMask;
    private static final EntityDataAccessor<CompoundTag> DATA_REBIRTH_ANCHOR=SynchedEntityData.defineId(ShenronBossEntity.class,EntityDataSerializers.COMPOUND_TAG);

    public boolean canRenderRebirth(){return shouldRenderSovereign()&&!isShadowClone()&&isPhaseFiveAwakening();}
    public boolean claimRebirthCue(int bit){
        if(level().isClientSide||!canRenderRebirth()||bit<0||bit>18||(rebirthCueMask&(1<<bit))!=0)return false;
        rebirthCueMask|=1<<bit;return true;
    }
    public Vec3 getRebirthAnchor(){
        var tag=entityData.get(DATA_REBIRTH_ANCHOR);
        return tag.contains("X")?new Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"))
                :new Vec3(phase5AnchorX,awakeningStartY,phase5AnchorZ);
    }
    public LindverEntity getRebirthBody(){
        var tag=entityData.get(DATA_REBIRTH_ANCHOR);if(!tag.hasUUID("Body"))return null;
        Entity found=level() instanceof ServerLevel server?server.getEntity(tag.getUUID("Body")):level().getEntity(entityData.get(DATA_INVOCATION_BODY_ID));
        if(!(found instanceof LindverEntity body)||body.isRemoved()||!body.getUUID().equals(tag.getUUID("Body"))||!body.isPhaseFourFarewell())return null;
        UUID owner=level().isClientSide?body.getInvocationOwnerUUID():body.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG);
        if(!getUUID().equals(owner))return null;
        if(!level().isClientSide)entityData.set(DATA_INVOCATION_BODY_ID,body.getId());return body;
    }
    public Vec3 getRebirthSoulOrigin(float partial){
        var body=getRebirthBody();if(body!=null)return body.getPosition(partial);
        var tag=entityData.get(DATA_REBIRTH_ANCHOR);Vec3 anchor=getRebirthAnchor();
        if(!tag.contains("LX"))return anchor;
        return new Vec3(tag.getDouble("LX"),tag.getDouble("LY"),tag.getDouble("LZ")).lerp(anchor,
                com.bich.shenron.combat.ShenronPhase5Rules.between(getCinematicTicks(partial),0,24));
    }
    public void syncRebirthFarewell(int tick){
        if(tick>60)return;var body=getRebirthBody();if(body!=null)body.synchronizeFarewellClock(tick);
    }
    private int phase5PullTicks;
    private int phase5ShieldMendTicks;
    private long phase5ShieldBrokenAt = Long.MIN_VALUE;
    private long phase5LastShieldWorldTick = Long.MIN_VALUE;

    public int getPhaseFiveAwakeningTicks() {
        return this.isPhaseFiveAwakening()
                ? PHASE5_AWAKENING_DURATION - this.entityData.get(DATA_PHASE5_AWAKENING_TICKS) : 0;
    }

    /** The committed cinematic clock also owns HP, including a paused invocation. */
    public float getDisplayedBossHealth() {
        int duration = this.getCinematicDuration();
        return duration > 0 && !this.isFinalRage()
                ? this.getMaxHealth() * Mth.clamp(this.getCinematicElapsed() / (float) duration, 0.0F, 1.0F)
                : this.getHealth();
    }

    private void syncAwakeningHealth() {
        if (!this.level().isClientSide && this.hasCinematicPose())
            this.setHealthFromBossLogic(Math.max(1.0F, this.getDisplayedBossHealth()));
    }

    public int getShieldRegenerationDelay() {
        return isPhase5()?com.bich.shenron.combat.ShenronPhase5Rules.SHIELD_BREAK_DELAY:ShenronShieldSystem.REGEN_DELAY_TICKS;
    }

    private static final EntityDataAccessor<Integer> PUNISHMENT_TICK =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> PUNISHMENT_BEAMS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.COMPOUND_TAG);
    public void publishBeamFloors(int wave,int[] floors) {
        var tag=new CompoundTag();
        tag.putInt("Wave",wave);
        tag.putIntArray("Floors",floors);
        entityData.set(PUNISHMENT_BEAMS,tag);
    }
    public CompoundTag beamFloors() { return entityData.get(PUNISHMENT_BEAMS); }

    public int punishmentTick() { return entityData.get(PUNISHMENT_TICK); }
    public boolean punishmentActive() { return isPhase5() && punishmentTick() >= 0; }

    private void tickPhaseFiveAwakening() {
        int remaining = this.entityData.get(DATA_PHASE5_AWAKENING_TICKS);
        int elapsed = PHASE5_AWAKENING_DURATION - remaining + 1;
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.cancelComboAttack();
        this.setDeltaMovement(Vec3.ZERO);
        this.fallDistance = 0.0F;
        this.setPos(this.phase5AnchorX, this.awakeningStartY
                + (punishmentActive() ? 0 : com.bich.shenron.combat.ShenronPhase5Rules.elevation(elapsed)), this.phase5AnchorZ);
        this.setYRot(this.phase5Facing);
        this.setYHeadRot(this.phase5Facing);
        this.yBodyRot = this.phase5Facing;
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, remaining - 1);
        this.setHealthFromBossLogic(Math.max(1.0F,
                this.getMaxHealth() * Mth.clamp(elapsed / (float) PHASE5_AWAKENING_DURATION, 0.0F, 1.0F)));
        if (this.level() instanceof ServerLevel level) {
            com.bich.shenron.combat.ShenronPhase5Ritual.tick(level, this, elapsed);
        }
        if (remaining == 1) {
            this.entityData.set(DATA_AWAKENING_TICKS, 0);
            this.setHealthFromBossLogic(this.getMaxHealth());
            this.shieldRegenTicks = 0;
            this.restoreFullShield();
            this.setNoAi(false);
            this.noPhysics = false;
            this.setInvulnerable(false);
            this.setAirborne(true);
            this.ensurePhase2FlightNavigation();
            this.nextFlightDecisionTick = this.tickCount + 20;
            this.phase5PullTicks = 0;
            this.resetAllSkillCooldownsForCommand();
            // Release started at tick 380; combat/Shield become available at tick 400.
            // Never replay the release sound, or call the damaging combat shockwave here.
        }
    }

    private static final EntityDataAccessor<Integer> DATA_AWAKENING_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_PHASE3_AWAKENING_TICKS =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.INT);
    // Snapshot timestamp and once-per-world-tick guard, never an independent elapsed counter.
    private static final EntityDataAccessor<Long> DATA_CINEMATIC_SAMPLE =
            SynchedEntityData.defineId(ShenronBossEntity.class, EntityDataSerializers.LONG);
    private double awakeningStartY = 0.0D;
    private static final int PHASE3_AWAKENING_DURATION = 400;

    private double phase3AwakeningStartY;

    public ShenronBossEntity(
            EntityType<? extends ShenronBossEntity> type,
            Level level
    ) {
        super(type, level);

        this.xpReward = 1000;
        if (!this.level().isClientSide)
            this.entityData.set(DATA_SHIELD_BAR_UUID, java.util.Optional.of(this.shieldBossEvent.getId()));
        this.setPersistenceRequired();
        this.enforceMaximumHealth();
        this.lastAuthorizedHealth = this.getHealth();
        this.healthIntegrityArmed = true;
    }

    // ==============================
    // THONG SO BOSS
    // ==============================

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.ATTACK_SPEED, 4.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.29D)
                // FlyingMoveControl queries this attribute when Shenron takes off.
                // Monster does not register it by default, unlike vanilla flying mobs.
                .add(Attributes.FLYING_SPEED, 0.32D)
                .add(Attributes.SCALE, 1.0D)
                .add(Attributes.FOLLOW_RANGE, 40.0D)
                .add(Attributes.ARMOR, 0.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8D);
    }
    // Shenron dang o Phase 1
    public boolean isPhase1() {
        return this.entityData.get(DATA_PHASE) == PHASE_ONE;
    }

    // Shenron dang thuc tinh
    public boolean isAwakening() {
        return this.entityData.get(DATA_PHASE) == AWAKENING
                || this.entityData.get(DATA_PHASE3_AWAKENING) || this.isPhaseFiveAwakening();
    }

    public boolean isPhase3Awakening() {
        return this.entityData.get(DATA_PHASE3_AWAKENING);
    }

    // Phase 3 inherits the movement, survival, animations and basic attacks of Phase 2.
    public boolean isPhase2() {
        int phase = this.entityData.get(DATA_PHASE);
        return phase == PHASE_TWO || phase == PHASE_THREE || phase == PHASE_FIVE;
    }

    public boolean isPhase3() {
        return this.entityData.get(DATA_PHASE) == PHASE_THREE;
    }

    public boolean isPhase4() {
        return this.entityData.get(DATA_PHASE) == PHASE_FOUR;
    }

    public boolean isPhaseFourSummoning() {
        return this.isPhase4()
                && this.entityData.get(DATA_PHASE4_SUMMON_TICKS)
                < PHASE4_SUMMON_TOTAL_TICKS;
    }

    public int getPhaseFourSummonTicks() {
        return this.entityData.get(DATA_PHASE4_SUMMON_TICKS);
    }

    public boolean isPhase5() {
        return this.entityData.get(DATA_PHASE) == PHASE_FIVE;
    }

    /** Phase 5 inherits the authored advanced attacks with its own selection rules. */
    public boolean hasAdvancedCombatSkills() {
        return this.isPhase3() || this.isPhase5();
    }

    public int getCombatPhase() {
        return this.isPhase5() ? PHASE_FIVE
                : this.isPhase4() ? PHASE_FOUR
                : this.isPhase3() ? PHASE_THREE
                : (this.isPhase2() ? PHASE_TWO : PHASE_ONE);
    }

    /** Initialize a fresh command replacement directly; natural combat transitions stay cinematic. */
    public boolean configurePhaseForCommand(int phase, LivingEntity focus) {
        if (!(this.level() instanceof ServerLevel level) || this.isRemoved()
                || !this.isAlive() || this.isShadowClone() || phase < 1 || phase > 5
                || this.tickCount != 0) return false;
        this.getPersistentData().remove("ShenronVoidCommandTargetPhase");
        if (isRestorationLocked()) restoration.abort();
        this.entityData.set(DATA_PHASE, phase == 1 ? PHASE_ONE : phase);
        this.phase4FocusIntent=phase==4&&isValidCombatTarget(focus)?focus.getUUID():null;
        this.entityData.set(DATA_PHASE3_AWAKENING, false);
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, 0);
        this.entityData.set(DATA_PHASE4_SUMMON_TICKS, PHASE4_SUMMON_TOTAL_TICKS);
        this.entityData.set(DATA_AWAKENING_TICKS, 0);
        this.entityData.set(DATA_PHASE3_AWAKENING_TICKS, 0);
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(this.getMaxHealth());
        this.restoreFullShield();
        this.resetAllSkillCooldownsForCommand();
        if (this.isPhase2()) {
            this.ensurePhase2FlightNavigation();
            this.setAirborne(true);
            this.nextFlightDecisionTick = this.tickCount + 20;
        } else {
            this.ensureGroundNavigation();
        }
        this.setNoAi(this.isPhase4());
        this.setInvisible(this.isPhase4());
        this.setInvulnerable(this.isPhase4());
        this.setNoGravity(this.isPhase4() || this.isPhase2());
        this.noPhysics = this.isPhase4();
        this.setDeltaMovement(Vec3.ZERO);
        this.fallDistance = 0;
        if (this.isValidCombatTarget(focus)) {
            this.lastAttackerTarget = focus;
            this.lastAttackerTargetUuid = focus.getUUID();
            if (!this.isPhase4()) this.setCommandTarget(focus);
        }
        // The shared spawning path sees a completed summon clock: Lindver starts combat immediately.
        if (this.isPhase4() && !this.spawnPhaseFourLindver(level)) return false;
        this.updateBossMusicFlag();
        this.updateBossBar();
        this.updateShieldBossBar();
        return true;
    }

    public boolean setCommandTarget(LivingEntity target) {
        if (!this.isValidCombatTarget(target) || this.isAwakening() || this.isPhase4())
            return false;
        this.clearRelentlessPursuitTarget();
        this.lockRelentlessPursuitTarget(target, true);
        this.setTargetFromBossLogic(target);
        return true;
    }

    public void resetAllSkillCooldownsForCommand() {
        if (this.level().isClientSide) return;
        this.ultimateCooldownTicks = 0;
        this.phase1SpecialCooldownTicks = 0;
        this.phase2GlobalSkillCooldownTicks = 0;
        this.phase2AntiCheeseCooldownTicks = 0;
        this.nextCounterReadyTick = 0;
        java.util.Arrays.fill(this.phase2SkillCooldownTicks, 0);
    }

    public boolean beginBasicCommandTest(String name) {
        if (!com.bich.shenron.command.ForceSkillTest.active(this)
                || com.bich.shenron.command.ForceSkillTest.isRestorationSkill(name)) return false;
        AttackType attack = switch (name.toUpperCase(java.util.Locale.ROOT)) {
            case "VOID_SLASH", "SLASH" -> AttackType.VOID_SLASH;
            case "ABYSS_STRIKE", "STRIKE" -> AttackType.ABYSS_STRIKE;
            case "VOID_PULSE", "PULSE" -> AttackType.VOID_PULSE;
            default -> null;
        };
        if (attack == null) return false;
        startAttack(attack, false);
        return attackTicksRemaining > 0;
    }

    public void clearCommandSkillTestEffects() {
        ShenronPhase2CombatGoal.abortForBoss(this);
        com.bich.shenron.combat.ShenronAbsoluteCommand.abort(this);
        com.bich.shenron.combat.RealityInversion.abort(this);
        com.bich.shenron.combat.CelestialAnnihilation.abort(this);
        com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.cancelAll(this);
        com.bich.shenron.temporal.TemporalDomain.abort(this);
        com.bich.shenron.combat.ShenronPhase5MeteorShower.cancel(this);
        com.bich.shenron.combat.ShenronScythe.stop(this);
        com.bich.shenron.combat.ShenronPhase3SkillSystem.clearForBoss(this);
        com.bich.shenron.combat.ShenronPhase5Thunderstorm.clear(this);
        com.bich.shenron.combat.ShenronAbyssVortex.abort(this);
        this.setTemporalEndTick(this.level().getGameTime());
        phase1Projectiles.clear(this);
        cancelComboAttack();
        finishVoidUltimate();
        dismissOwnedCombatSummons();
    }

    public void prepareCommandSkillTest(LivingEntity focus, boolean preservePhase) {
        clearCommandSkillTestEffects();
        if (!preservePhase) this.entityData.set(DATA_PHASE, PHASE_FIVE);
        this.entityData.set(DATA_PHASE3_AWAKENING, false);
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, 0);
        this.entityData.set(DATA_FINAL_RAGE, false);
        this.entityData.set(DATA_DEATH_CHARGING, false);
        this.entityData.set(DATA_DEATH_CINEMATIC, false);
        this.entityData.set(DATA_DEATH_LANDING, false);
        this.setNoAi(true);
        this.setInvisible(false);
        this.setInvulnerable(false);
        this.noPhysics = false;
        this.setTargetFromBossLogic(focus);
        this.getNavigation().stop();
    }

    public boolean forceSkillForCommand(String rawName) {
        if (rawName == null || this.level().isClientSide || !this.isAlive()
                || this.isAwakening() || this.isPhase4() || this.isUltimateCasting()
                || this.isSpecialSkillCasting() || this.isComboAttackActive()
                || ShenronStunHandler.isStunned(this)) return false;
        String name = rawName.trim().replace('-', '_')
                .toUpperCase(java.util.Locale.ROOT);
        if (com.bich.shenron.command.ForceSkillTest.isRestorationSkill(name)) return restoration.begin(true);
        if (isRestorationLocked()) return false;
        if (this.isFinalRage() && (name.equals("VOID_PULSE") || name.equals("PULSE"))) {
            startAttack(AttackType.VOID_PULSE, false);
            return attackTicksRemaining > 0;
        }
        if (this.isPhase1()) {
            AttackType attack = switch (name) {
                case "VOID_SLASH", "SLASH" -> AttackType.VOID_SLASH;
                case "ABYSS_STRIKE", "STRIKE" -> AttackType.ABYSS_STRIKE;
                case "VOID_PULSE", "PULSE" -> AttackType.VOID_PULSE;
                default -> null;
            };
            if (attack == null && "VOID_TELEPORT".equals(name))
                return ShenronPhase2CombatGoal.requestForcedSkill(this, name);
            if (attack == null || !this.isValidCombatTarget(this.getTarget())) return false;
            this.cancelComboAttack();
            this.comboQueue.clear();
            this.startAttack(attack, false);
            return true;
        }
        return ShenronPhase2CombatGoal.requestForcedSkill(this, name);
    }

    /** A lethal hit against Phase 2 starts Phase 3, not a death/loot event. */
    public boolean enterPhaseThreeInsteadOfDying(DamageSource source) {
        if (this.level().isClientSide || this.isRemoved() || this.isShadowClone()
                || this.entityData.get(DATA_PHASE) != PHASE_TWO
                || source.is(DamageTypes.GENERIC_KILL)) {
            return false;
        }

        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(this);
        if (isRestorationLocked()) restoration.abort();
        this.entityData.set(DATA_PHASE, PHASE_THREE);
        this.entityData.set(DATA_PHASE3_AWAKENING, true);
        this.entityData.set(DATA_CINEMATIC_SAMPLE, this.level().getGameTime());
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(1.0F);
        this.restoreFullShield();
        this.hpDamageLockTicks = 0;
        this.specialHpProtectionTicks = 0;
        this.shieldRegenTicks = 0;
        this.counterattackRequested = false;
        this.cancelComboAttack();
        this.phase1Projectiles.clear(this);
        this.phase2SkillCasting = false;
        this.phase2FlightMovementLocked = false;
        this.ultimateCastTicks = 0;
        this.ultimateCooldownTicks = 0;
        this.entityData.set(DATA_ULTIMATE_CASTING, false);
        this.getNavigation().stop();
        this.entityData.set(DATA_PHASE3_AWAKENING_TICKS, 0);
        this.phase3AwakeningStartY = this.getY();
        this.setTargetFromBossLogic(null);
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.setInvulnerable(true);

        if (this.level() instanceof ServerLevel level) {
            // Shadows from Phase 2 cannot continue fighting in Phase 3.
            for (ShenronBossEntity copy : level.getEntitiesOfClass(
                    ShenronBossEntity.class, this.getBoundingBox().inflate(96.0D),
                    e -> e.isShadowClone() && this.getUUID().equals(e.getShadowOwnerUUID()))) {
                copy.discard();
            }
            this.ownedPhase2Clones.clear();
            level.sendParticles(ParticleTypes.FLASH,
                    this.getX(), this.getY() + 1.2D, this.getZ(),
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.7F, 0.58F);
        }
        this.stopTriggeredAnim("attack_controller", null);
        beginAwakeningGaze(source.getEntity());
        return true;
    }

    /** A lethal Phase-3 hit starts a five-second invocation before Lindver forms. */
    public boolean enterPhaseFourInsteadOfDying(DamageSource source) {
        if (this.level().isClientSide || this.isRemoved() || this.isShadowClone()
                || !this.isPhase3() || source.is(DamageTypes.GENERIC_KILL)) return false;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(this);
        if (isRestorationLocked()) restoration.abort();
        this.entityData.set(DATA_PHASE, PHASE_FOUR);
        this.rememberLastAttacker(source);
        this.entityData.set(DATA_PHASE3_AWAKENING, false);
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(1.0F);
        this.restoreFullShield();
        this.hpDamageLockTicks = 0;
        this.specialHpProtectionTicks = 0;
        this.shieldRegenTicks = 0;
        this.counterattackRequested = false;
        this.cancelComboAttack();
        this.phase1Projectiles.clear(this);
        this.phase2SkillCasting = false;
        this.phase2FlightMovementLocked = false;
        this.ultimateCastTicks = 0;
        this.entityData.set(DATA_ULTIMATE_CASTING, false);
        this.releasePursuitChunkTicket();
        this.releasePhaseFourRecoveryTicket();
        this.phase4LindverUUID = null;
        this.phase4BodyHandle = null;
        this.phase4BodyLastPos = null;
        this.phase4NextSpawnTick = 0L;
        this.entityData.set(DATA_PHASE4_SUMMON_TICKS, 0);
        phase4RitualOrigin=position();phase4RitualFacing=getYRot();phase4CueMask=0;
        entityData.set(DATA_INVOCATION_DIMENSION,level().dimension().location().toString());
        entityData.set(DATA_INVOCATION_GENERATION,java.util.Optional.of(UUID.randomUUID()));
        entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.empty());entityData.set(DATA_INVOCATION_BODY,java.util.Optional.empty());
        entityData.set(DATA_INVOCATION_BODY_ID,-1);entityData.set(DATA_INVOCATION_PAUSED,false);
        this.entityData.set(DATA_CINEMATIC_SAMPLE, this.level().getGameTime());
        if (!this.isValidLastAttacker(this.lastAttackerTarget)
                && this.isValidCombatTarget(this.getTarget())) {
            this.lastAttackerTarget = this.getTarget();
            this.lastAttackerTargetUuid = this.getTarget().getUUID();
        }
        phase4FocusIntent=null;
        if(level() instanceof ServerLevel level){LivingEntity intended=phaseFourFocus(level);if(intended!=null)phase4FocusIntent=intended.getUUID();}
        this.setTargetFromBossLogic(null);
        this.clearRelentlessPursuitTarget();
        this.getNavigation().stop();
        this.stopTriggeredAnim("attack_controller", null);
        ShenronPhase3SkillSystem.clearForBoss(this);
        // Every old clone has a mismatched owner phase and must dissolve on
        // re-load; do not reserve its slot into the next encounter.
        this.ownedPhase2Clones.clear();
        this.ownedPhase3Clones.clear();
        this.setNoAi(true);
        this.setInvisible(false);
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level() instanceof ServerLevel level) {
            for (ShenronBossEntity clone : level.getEntitiesOfClass(
                    ShenronBossEntity.class, this.getBoundingBox().inflate(128.0D),
                    e -> e.isShadowClone() && this.getUUID().equals(e.getShadowOwnerUUID()))) {
                clone.dissipateShadowClone();
            }
            invocationCue(level,0,SoundEvents.ENCHANTMENT_TABLE_USE,position(),.7F,.8F);
            ShenronPhase4Controller.stripBeneficialEffects(level, this);
        }
        // Reuse Shenron's ritual pose: the first seven seconds cover the
        // five-second chant and the two-second Lindver/Shenron cross-fade.
        this.stopTriggeredAnim("attack_controller", null);
        beginAwakeningGaze(source.getEntity());
        updateBossBar();
        updateShieldBossBar();
        return true;
    }

    public UUID getPhaseFourLindverUUID() {
        return level().isClientSide?entityData.get(DATA_INVOCATION_BODY).orElse(null):this.phase4LindverUUID;
    }

    /** Repair only an unclaimed reciprocal slot; never steal a different body's UUID. */
    public boolean bindPhaseFourBody(LindverEntity body) {
        if (this.level().isClientSide || !this.isAlive() || !this.isPhase4()
                || body.level() != this.level() || !body.isAlive()
                || !body.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                || !this.getUUID().equals(body.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG))
                || (this.phase4LindverUUID != null && !this.phase4LindverUUID.equals(body.getUUID())))
            return false;
        this.phase4LindverUUID = body.getUUID();
        this.phase4BodyHandle = body;
        this.phase4BodyLastPos = body.blockPosition();
        body.setPhaseFourOwnerHandle(this);
        publishInvocationBody(body);
        return true;
    }

    private boolean isCurrentPhaseFourBody(LindverEntity body) {
        return body != null && !body.isRemoved() && body.isAlive() && body.level() == this.level()
                && body.getUUID().equals(this.phase4LindverUUID)
                && body.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                && this.getUUID().equals(body.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG));
    }

    public LindverEntity getPhaseFourLindver() {
        if (!this.isPhase4() || this.phase4LindverUUID == null
                || !(this.level() instanceof ServerLevel level)) return null;
        if (isCurrentPhaseFourBody(this.phase4BodyHandle)){publishInvocationBody(this.phase4BodyHandle);return this.phase4BodyHandle;}
        Entity found = level.getEntity(this.phase4LindverUUID);
        this.phase4BodyHandle = found instanceof LindverEntity body && isCurrentPhaseFourBody(body)
                ? body : null;
        if(this.phase4BodyHandle!=null)publishInvocationBody(this.phase4BodyHandle);
        return this.phase4BodyHandle;
    }

    public void trackPhaseFourBody(LindverEntity body) {
        if (!this.isPhase4() || !body.getUUID().equals(this.phase4LindverUUID)) return;
        this.phase4BodyLastPos = body.blockPosition();
        if(!isPhaseFourSummoning()&&isInvisible())this.setPos(body.getX(), body.getY(), body.getZ());
        publishInvocationBody(body);
        // Lindver is the sole damage authority during Phase 4. Mirror its
        // observed HP/armor onto the untargetable owner for save/status/UI,
        // without running the owner's hurt/shield-damage pipeline again.
        float linkedHp = isPhaseFourSummoning() ? Math.max(1.0F, getDisplayedBossHealth()) : body.getHealth();
        if (linkedHp > 0.0F && Float.isFinite(linkedHp)
                && Math.abs(this.getHealth() - linkedHp) > 0.001F)
            this.setHealthFromBossLogic(linkedHp);
        float linkedShield = body.getBossShield();
        if (Float.isFinite(linkedShield)
                && Math.abs(this.getShield() - linkedShield) > 0.001F)
            this.entityData.set(DATA_SHIELD,
                    Mth.clamp(linkedShield, 0.0F, PHASE_FOUR_MAX_SHIELD));
    }

    private LivingEntity phaseFourFocus(ServerLevel level) {
        if(phase4FocusIntent!=null&&level.getEntity(phase4FocusIntent) instanceof LivingEntity intended&&isValidCombatTarget(intended))return intended;
        if (this.isValidLastAttacker(this.lastAttackerTarget)) return this.lastAttackerTarget;
        if (this.lastAttackerTargetUuid != null
                && level.getEntity(this.lastAttackerTargetUuid) instanceof LivingEntity target
                && this.isValidLastAttacker(target)) return target;
        return this.isValidCombatTarget(this.getTarget()) ? this.getTarget() : null;
    }

    private void releasePhaseFourRecoveryTicket() {
        this.phase4RecoveryStarted=0;
        if (this.phase4RecoveryTicket != null && this.level() instanceof ServerLevel level) {
            BlockPos released = this.phase4RecoveryTicket;
            this.phase4RecoveryTicket = null;
            ServerWorldTasks.enqueue(level, () -> level.getChunkSource().removeRegionTicket(
                    TicketType.PORTAL, new ChunkPos(released), 2, released));
        }
        this.phase4RecoveryTicket = null;
    }

    /** Entity section unload does not always call Entity.remove(). */
    public void releaseChunkTicketsOnUnload() {
        if (this.level().isClientSide) return;
        this.releasePhaseFourRecoveryTicket();
        this.releasePursuitChunkTicket();
    }

    /** Recover entity data first; elapsed time alone never permits a replacement. */
    private void recoverPhaseFourBody(ServerLevel level) {
        if (PhaseFourEncounterData.get(level).hasDied(this.phase4LindverUUID, this.getUUID())) {
            onLindverKilled(this.phase4LindverUUID);
            return;
        }
        if (PhaseFourEncounterData.get(level).hasBeenDiscarded(this.phase4LindverUUID, this.getUUID())) {
            onPhaseFourBodyDiscarded(this.phase4LindverUUID);
            return;
        }
        if (LindverPhaseFourRules.resolve(this.phase4LindverUUID != null, false)
                == LindverPhaseFourRules.BodyAction.CREATE) {
            spawnPhaseFourLindver(level);
            return;
        }
        // A missing lookup, even in a loaded region, is not proof of death or deletion.
        // Retain the identity indefinitely; never spawn a second boss on a timeout.
        long recoveryNow=level.getGameTime();
        if(recoveryNow<this.phase4RecoveryRetry)return;
        if(this.phase4RecoveryStarted==0)this.phase4RecoveryStarted=recoveryNow;
        if(recoveryNow-this.phase4RecoveryStarted>=80){
            releasePhaseFourRecoveryTicket();this.phase4RecoveryRetry=recoveryNow+100;return;
        }
        if (this.phase4RecoveryTicket != null && recoveryNow % 20 != 0) return;
        BlockPos at = this.phase4BodyLastPos == null ? this.blockPosition() : this.phase4BodyLastPos;
        if (!at.equals(this.phase4RecoveryTicket)) releasePhaseFourRecoveryTicket();
        this.phase4RecoveryTicket = at.immutable();
        // Vanilla's timed portal ticket expires even if the owner disappears.
        ServerWorldTasks.enqueue(level, () -> {
            if (!this.isRemoved() && this.isAlive() && this.level() == level
                    && this.isPhase4() && at.equals(this.phase4RecoveryTicket))
                level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(at), 2, at);
        });
    }

    private boolean spawnPhaseFourLindver(ServerLevel level) {
        if (!this.isPhase4()) return false;
        if (getPhaseFourLindver() != null) return true;
        if (this.phase4LindverUUID != null) {
            recoverPhaseFourBody(level);
            return false;
        }
        boolean recoveringEncounter = this.phase4BodyLastPos != null;
        long now = level.getGameTime();
        if (now < this.phase4NextSpawnTick) return false;
        this.phase4NextSpawnTick = now + 20L;
        LindverEntity lindver = ModEntities.LINDVER.get().create(level);
        if (lindver == null) return false;
        com.bich.shenron.world.altar.AltarEncounter.inherit(this, lindver);
        lindver.refreshDimensions(); // Ground validation must use the actual initialized scale, before the first entity tick.
        lindver.moveTo(this.getX(), this.getY(), this.getZ(), this.getYRot(), 0.0F);
        LivingEntity focus = phaseFourFocus(level);
        if (focus == null)
            focus = com.bich.shenron.combat.LindverTacticalAI.selectTarget(level, lindver, null);
        BlockPos proposed=getInvocationGround();
        if(proposed!=null&&!com.bich.shenron.combat.LindverTacticalAI.canStandAt(level,lindver,Vec3.atBottomCenterOf(proposed))){
            entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.empty());proposed=null;
        }
        Vec3 ground=proposed!=null&&com.bich.shenron.combat.LindverTacticalAI.canStandAt(level,lindver,Vec3.atBottomCenterOf(proposed))?Vec3.atBottomCenterOf(proposed):findInvocationGround(level,lindver,focus);
        if (ground == null && focus != null)
            ground = ShenronPhase4Controller.findGround(level, lindver, focus.position());
        if (ground == null) return false;
        float facing=focus==null?this.getYRot():(float)Math.toDegrees(Math.atan2(-(focus.getX()-ground.x),focus.getZ()-ground.z));
        lindver.moveTo(ground.x, ground.y, ground.z, facing, 0.0F);
        lindver.yBodyRot=facing;lindver.setYHeadRot(facing);
        lindver.getPersistentData().putUUID(ShenronPhase4Controller.OWNER_TAG, this.getUUID());
        lindver.getPersistentData().putLong(ShenronPhase4Controller.OWNER_POS_TAG, this.blockPosition().asLong());
        // Publish both halves before EntityJoinLevelEvent listeners can inspect them.
        this.phase4LindverUUID = lindver.getUUID();
        lindver.setPhaseFourOwnerHandle(this);
        BlockPos previousLastPos=this.phase4BodyLastPos;
        this.phase4BodyLastPos = lindver.blockPosition();
        LindverCombatController.configurePhaseFourBoss(lindver);
        // A discarded/unloaded avatar may be rebuilt, but never as a full-HP
        // heal exploit. The owner retains the last mirrored encounter values.
        if (recoveringEncounter)
            lindver.restorePhaseFourEncounter(this.getHealth(), this.getShield());
        int materializeTicks = Math.max(0, PHASE4_SUMMON_TOTAL_TICKS - this.getPhaseFourSummonTicks());
        if (materializeTicks > 0) lindver.beginLinkedMaterialization(this,materializeTicks);
        if (level.addFreshEntity(lindver)) {
            this.phase4BodyHandle = lindver;
            publishInvocationBody(lindver);
            entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.of(lindver.blockPosition()));
            if(materializeTicks==0)LindverCombatController.inheritFocus(level, lindver, focus);
            else invocationCue(level,2,SoundEvents.WITHER_SPAWN,lindver.position(),1.2F,.7F);
            return true;
        }
        this.phase4LindverUUID = null;
        this.phase4BodyHandle = null;
        this.phase4BodyLastPos=previousLastPos;
        entityData.set(DATA_INVOCATION_BODY,java.util.Optional.empty());entityData.set(DATA_INVOCATION_BODY_ID,-1);
        lindver.getPersistentData().remove(ShenronPhase4Controller.OWNER_TAG);
        lindver.getPersistentData().remove(ShenronPhase4Controller.OWNER_POS_TAG);
        lindver.setPhaseFourOwnerHandle(null);lindver.discard();
        return false;
    }

    public boolean isInvocationPaused(){return entityData.get(DATA_INVOCATION_PAUSED);}
    public UUID getInvocationGeneration(){return entityData.get(DATA_INVOCATION_GENERATION).orElse(getUUID());}
    public BlockPos getInvocationGround(){return level().dimension().location().toString().equals(entityData.get(DATA_INVOCATION_DIMENSION))?entityData.get(DATA_INVOCATION_GROUND).orElse(null):null;}
    public LindverEntity getInvocationBody(){
        if(!level().isClientSide)return getPhaseFourLindver();
        Entity found=level().getEntity(entityData.get(DATA_INVOCATION_BODY_ID));
        return found instanceof LindverEntity body&&body.isAlive()&&!body.isRemoved()
                &&entityData.get(DATA_INVOCATION_BODY).filter(body.getUUID()::equals).isPresent()
                &&getUUID().equals(body.getInvocationOwnerUUID())?body:null;
    }
    private void publishInvocationBody(LindverEntity body){
        entityData.set(DATA_INVOCATION_BODY,java.util.Optional.of(body.getUUID()));entityData.set(DATA_INVOCATION_BODY_ID,body.getId());
        body.publishInvocationOwner(this);
    }
    private Vec3 findInvocationGround(ServerLevel level,LindverEntity body,LivingEntity focus){
        com.bich.shenron.world.altar.AltarEncounter.inherit(this, body);
        Vec3 desired=position().add(Vec3.directionFromRotation(0,phase4RitualFacing).scale(6));
        Vec3 ground=ShenronPhase4Controller.findGround(level,body,Vec3.atBottomCenterOf(BlockPos.containing(desired)));
        if(ground==null)ground=ShenronPhase4Controller.findGround(level,body,Vec3.atBottomCenterOf(blockPosition()));
        if(ground==null&&focus!=null)ground=ShenronPhase4Controller.findGround(level,body,Vec3.atBottomCenterOf(focus.blockPosition()));
        return ground;
    }
    private void invocationCue(ServerLevel level,int bit,net.minecraft.sounds.SoundEvent sound,Vec3 at,float volume,float pitch){
        if((phase4CueMask&(1<<bit))!=0)return;phase4CueMask|=1<<bit;
        level.playSound(null,at.x,at.y,at.z,sound,SoundSource.HOSTILE,volume,pitch);
    }
    /** Also reconciles an older body chunk loaded after the owner's committed handoff. No heal or cue replay. */
    public void commitInvocationBody(LindverEntity body){
        if(level() instanceof ServerLevel level&&isPhase4()&&getPhaseFourSummonTicks()>=140
                &&isCurrentPhaseFourBody(body)&&body.isLinkedMaterializing()){
            // Remove the ritual HUD before Lindver can publish its combat HUD.
            updateBossBar();updateShieldBossBar();
            body.commitMaterialization();LindverCombatController.inheritFocus(level,body,phaseFourFocus(level));
        }
    }
    private void tickPhaseFour(ServerLevel level) {
        setInvulnerable(true);setNoAi(true);setNoGravity(true);noPhysics=true;
        getNavigation().stop();setDeltaMovement(Vec3.ZERO);
        int t=getPhaseFourSummonTicks();
        if(!level.dimension().location().toString().equals(entityData.get(DATA_INVOCATION_DIMENSION))){
            entityData.set(DATA_INVOCATION_DIMENSION,level.dimension().location().toString());
            entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.empty());
            phase4RitualOrigin=position();phase4RitualFacing=getYRot();
        }
        if(t<140){
            setInvisible(false);
            if(phase4RitualOrigin==null){phase4RitualOrigin=position();phase4RitualFacing=getYRot();}
            setPos(phase4RitualOrigin);setYRot(phase4RitualFacing);setYHeadRot(phase4RitualFacing);yBodyRot=phase4RitualFacing;
            if(t>=20&&t<100&&getInvocationGround()==null&&level.getGameTime()>=phase4NextSpawnTick){
                phase4NextSpawnTick=level.getGameTime()+20;
                LindverEntity probe=ModEntities.LINDVER.get().create(level);
                if(probe!=null){probe.refreshDimensions();Vec3 site=findInvocationGround(level,probe,phaseFourFocus(level));
                    if(site!=null)entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.of(BlockPos.containing(site)));}
            }
            LindverEntity body=null;
            if(t>=100){
                body=getPhaseFourLindver();
                if(body==null){entityData.set(DATA_INVOCATION_PAUSED,true);spawnPhaseFourLindver(level);return;}
                if(!body.isLinkedMaterializing())body.beginLinkedMaterialization(this,140-t);
                // Ground edits never grant combat to an incomplete invocation. Re-site this UUID only.
                if(!com.bich.shenron.combat.LindverTacticalAI.canStandAt(level,body,body.position())){
                    entityData.set(DATA_INVOCATION_PAUSED,true);
                    if(level.getGameTime()>=phase4NextSpawnTick){phase4NextSpawnTick=level.getGameTime()+20;
                        Vec3 safe=findInvocationGround(level,body,phaseFourFocus(level));
                        if(safe!=null){body.moveMaterializationAnchor(safe);entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.of(BlockPos.containing(safe)));}}
                    return;
                }
            }
            entityData.set(DATA_INVOCATION_PAUSED,false);
            int next=t+1;entityData.set(DATA_PHASE4_SUMMON_TICKS,next);
            setHealthFromBossLogic(Math.max(1.0F, getMaxHealth() * next / PHASE4_SUMMON_TOTAL_TICKS));
            if(next>=20)invocationCue(level,1,SoundEvents.AMETHYST_BLOCK_CHIME,position().add(0,1,0),.5F,1);
            if(next==100)spawnPhaseFourLindver(level);
            if(body!=null){body.syncMaterialization(this);
                if(next>=110)invocationCue(level,3,SoundEvents.ENDERMAN_TELEPORT,body.position().add(0,1.5,0),.6F,1);
                if(next>=120)invocationCue(level,4,SoundEvents.ENDER_DRAGON_FLAP,body.position(),.9F,.85F);
                if(next==140){setInvisible(true);commitInvocationBody(body);
                    invocationCue(level,5,SoundEvents.BEACON_ACTIVATE,body.position(),.8F,.9F);
                    entityData.set(DATA_INVOCATION_GROUND,java.util.Optional.empty());}
            }
        }else{
            setInvisible(true);LindverEntity body=getPhaseFourLindver();
            if(body==null)recoverPhaseFourBody(level);else{releasePhaseFourRecoveryTicket();
                commitInvocationBody(body);}
        }
        if(tickCount%5==0)ShenronPhase4Controller.stripBeneficialEffects(level,this);
    }

    /** Also called for native Lindver deaths not caused by our own pipeline. */
    public void onLindverKilled(UUID lindverId) {
        if (this.level() instanceof ServerLevel level
                && LindverPhaseFourRules.canAdvance(this.isPhase4(), this.phase4LindverUUID, lindverId,
                    PhaseFourEncounterData.get(level).hasDied(lindverId, this.getUUID()))) enterPhaseFive();
    }

    /** A confirmed discard is not a kill or chunk unload: replace it next tick. */
    public void onPhaseFourBodyDiscarded(UUID lindverId) {
        if (!this.isPhase4() || !(this.level() instanceof ServerLevel level)
                || this.phase4LindverUUID == null
                || !this.phase4LindverUUID.equals(lindverId)) return;
        if (PhaseFourEncounterData.get(level).hasDied(lindverId, this.getUUID())) {
            onLindverKilled(lindverId);
            return;
        }
        this.phase4BodyHandle = null;
        this.phase4LindverUUID = null;
        this.phase4NextSpawnTick = level.getGameTime() + 1L;
        releasePhaseFourRecoveryTicket();
    }

    /** Lindver kneels first, then Shenron materializes and completes a twenty-second ritual. */
    private void enterPhaseFive() {
        if (!this.isPhase4() || this.level().isClientSide) return;
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(this);
        CompoundTag rebirth=new CompoundTag();rebirthCueMask=0;
        Entity gazeAttacker = null;
        // Capture the actual dead body before clearing the reciprocal combat slot.
        if (this.level() instanceof ServerLevel level && this.phase4LindverUUID != null
                && level.getEntity(this.phase4LindverUUID) instanceof LindverEntity body) {
            DamageSource lastDamage = body.getLastDamageSource();
            gazeAttacker = lastDamage == null ? body.getLastHurtByMob() : lastDamage.getEntity();
            Vec3 ritualOrigin = body.getFarewellAnchor();
            Vec3 source=body.getFarewellStart();rebirth.putDouble("LX",source.x);rebirth.putDouble("LY",source.y);rebirth.putDouble("LZ",source.z);
            rebirth.putUUID("Body",body.getUUID());entityData.set(DATA_INVOCATION_BODY_ID,body.getId());
            this.setPos(ritualOrigin.x, ritualOrigin.y, ritualOrigin.z);
            this.setYRot(body.getYRot());
            this.setYHeadRot(body.getYRot());
            this.yBodyRot = body.getYRot();
        }
        releasePhaseFourRecoveryTicket();
        this.phase4LindverUUID = null;
        this.phase4BodyHandle = null;
        beginPhaseFiveRitual(rebirth, gazeAttacker);
    }

    public void beginHeavenlyPunishmentTest() {
        if (!com.bich.shenron.command.ForceSkillTest.active(this)) throw new IllegalStateException("Missing test session");
        entityData.set(PUNISHMENT_TICK,-1);
        rebirthCueMask=0;
        beginPhaseFiveRitual(new CompoundTag(),getTarget());
    }

    private void beginPhaseFiveRitual(CompoundTag rebirth, Entity gazeAttacker) {
        this.entityData.set(DATA_PHASE, PHASE_FIVE);
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(1.0F);
        this.setShield(0.0F);
        this.hpDamageLockTicks = 0;
        this.specialHpProtectionTicks = 0;
        this.shieldRegenTicks = 0;
        this.setInvulnerable(false);
        this.setInvisible(false);
        this.setNoAi(false);
        this.noPhysics = false;
        this.setNoGravity(false);
        this.phase2SkillCasting = false;
        this.phase2FlightMovementLocked = false;
        this.setAirborne(true);
        this.ensurePhase2FlightNavigation();
        this.phase5PullTicks = 0;
        this.phase5ShieldMendTicks = 0;
        this.resetAllSkillCooldownsForCommand();
        // Lindver owns the first three seconds of the transition.
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, PHASE5_AWAKENING_DURATION);
        if (punishmentTick() == -1) entityData.set(PUNISHMENT_TICK, 0);
        this.entityData.set(DATA_CINEMATIC_SAMPLE, this.level().getGameTime());
        this.entityData.set(DATA_AWAKENING_TICKS, 0);
        this.awakeningStartY = this.getY();
        this.phase5AnchorX = this.getX();
        this.phase5AnchorZ = this.getZ();
        this.phase5Facing = this.getYRot();
        rebirth.putDouble("X",phase5AnchorX);rebirth.putDouble("Y",awakeningStartY);rebirth.putDouble("Z",phase5AnchorZ);
        entityData.set(DATA_REBIRTH_ANCHOR,rebirth);syncRebirthFarewell(0);
        beginAwakeningGaze(gazeAttacker);
        this.noPhysics = true;
        this.setNoAi(true);
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.stopTriggeredAnim("attack_controller", null);
        updateBossBar();
        updateShieldBossBar();
    }

    // Chi tick hoat anh thuc tinh. Phase 1 khong con tu chuyen o moc 30% HP.
    // Phase 1 chi chuyen khi nhan don ket lieu (LivingDamageEvent.Pre).
    private void tickPhaseSystem() {

        if (this.level().isClientSide) {
            return;
        }

        if (this.isPhase3Awakening()) {
            tickPhase3Awakening();
        } else if (this.isAwakening()) {
            tickAwakening();
        }
    }

    private void tickPhase3Awakening() {
        this.entityData.set(DATA_PHASE3_AWAKENING_TICKS, this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) + 1);
        syncAwakeningHealth();
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.cancelComboAttack();
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.setDeltaMovement(0.0D,
                this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) >= 120 && this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) <= 260
                        && this.getY() < this.phase3AwakeningStartY + 4.0D ? 0.032D : 0.0D,
                0.0D);
        spawnPhase3AwakeningEffects();
        if (this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) >= PHASE3_AWAKENING_DURATION) {
            finishPhase3Awakening();
        }
    }

    private void spawnPhase3AwakeningEffects() {
        if (!(this.level() instanceof ServerLevel level)) return;
        double progress = this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) / (double) PHASE3_AWAKENING_DURATION;
        if (this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) == 80
                || this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) == 180
                || this.entityData.get(DATA_PHASE3_AWAKENING_TICKS) == 300) {
            level.playSound(
                    null,
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    SoundEvents.WARDEN_SONIC_BOOM,
                    SoundSource.HOSTILE,
                    1.5F,
                    (float) (0.72D + progress * 0.35D)
            );
        }
    }

    private void finishPhase3Awakening() {
        this.entityData.set(DATA_PHASE3_AWAKENING, false);
        this.entityData.set(DATA_PHASE3_AWAKENING_TICKS, 0);
        this.setInvulnerable(false);
        this.setHealthFromBossLogic(this.getMaxHealth());
        this.restoreFullShield();
        this.setAirborne(true);
        this.setNoGravity(true);
        this.ensurePhase2FlightNavigation();
        this.nextFlightDecisionTick = this.tickCount + 20;
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                    this.getX(), this.getY() + 1.5D, this.getZ(),
                    1, 2.5D, 2.0D, 2.5D, 0.2D);
            level.sendParticles(ParticleTypes.END_ROD,
                    this.getX(), this.getY() + 1.5D, this.getZ(),
                    24, 5.5D, 4.0D, 5.5D, 0.35D);
            level.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.2F, 0.82F);
        }
    }

    /** Phase 3: 10% chance to cancel an attack and blink eight blocks away. */
    public boolean tryPhase3Dodge(DamageSource source) {
        if (isRestorationLocked()) return false;
        Entity attacker = source == null ? null : source.getEntity();
        if (this.level().isClientSide || (!this.isPhase3() && !this.isPhase5()) || this.isAwakening()
                || this.isShadowClone() || this.getRandom().nextFloat() >= 0.10F
                || attacker == null) {
            return false;
        }
        Vec3 away = this.position().subtract(attacker.position());
        away = new Vec3(away.x, 0.0D, away.z);
        if (away.lengthSqr() < 0.001D) {
            Vec3 look = this.getLookAngle();
            away = new Vec3(-look.x, 0.0D, -look.z);
        }
        away = away.normalize();
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = (attempt / 2 + 1) * Math.toRadians(8.0D)
                    * (attempt % 2 == 0 ? 1.0D : -1.0D);
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double dx = away.x * cos - away.z * sin;
            double dz = away.x * sin + away.z * cos;
            double x = this.getX() + dx * 8.0D;
            double z = this.getZ() + dz * 8.0D;
            double y = this.getY();
            BlockPos pos = BlockPos.containing(x, y, z);
            AABB candidate = this.getBoundingBox().move(
                    x - this.getX(), y - this.getY(), z - this.getZ());
            if (this.level().hasChunkAt(pos)
                    && this.level().getWorldBorder().isWithinBounds(pos)
                    && this.level().noCollision(this, candidate)) {
                Vec3 departure = this.position();
                this.teleportTo(x, y, z);
                if (this.level() instanceof ServerLevel level && this.position().distanceToSqr(x, y, z) < .01)
                    publishCombatBlink(level, departure);
                this.setDeltaMovement(Vec3.ZERO);
                this.level().playSound(null, x, y, z,
                        SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.25F);
                return true;
            }
        }
        return false;
    }

    /**
     * Phase 1 bi danh bai: khong chet, khong rot loot/XP, thay vao do thuc tinh.
     * Duoc goi truoc khi tru HP hoac tu die() nhu duong du phong.
     */
    public boolean awakenInsteadOfDying(DamageSource source) {
        if (this.level().isClientSide || this.isRemoved() || !this.isPhase1()
                || source.is(DamageTypes.GENERIC_KILL)) {
            return false;
        }

        // Phase 2 co HP va giap day du, khong mang theo khoa damage cua Phase 1.
        this.hpDamageLockTicks = 0;
        this.specialHpProtectionTicks = 0;

        startAwakening();
        beginAwakeningGaze(source.getEntity());
        return true;
    }

    // Bat dau animation bien hinh 10 giay
    private void startAwakening() {
        if (isRestorationLocked()) restoration.abort();
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(this);
        this.entityData.set(DATA_PHASE, AWAKENING);
        this.entityData.set(DATA_CINEMATIC_SAMPLE, this.level().getGameTime());
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(1.0F);
        this.restoreFullShield();
        this.phase1Projectiles.clear(this);
        this.entityData.set(DATA_AWAKENING_TICKS, 0);
        this.awakeningStartY = this.getY();
        // Bat tu trong suot qua trinh thuc tinh.
        this.setInvulnerable(true);

        // Huy don danh dang thuc hien va dung AI di chuyen
        this.cancelComboAttack();
        this.counterattackRequested = false;
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.setNoGravity(true);
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);

        this.stopTriggeredAnim("attack_controller", null);
    }

    // Chay moi tick trong 10 giay bien hinh
    private void tickAwakening() {

        this.entityData.set(DATA_AWAKENING_TICKS, this.entityData.get(DATA_AWAKENING_TICKS) + 1);
        syncAwakeningHealth();

        // Giu Shenron tai cho va dieu khien qua trinh bay len
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.cancelComboAttack();
        updateAwakeningFlight();

        spawnAwakeningEffects();

        if (this.entityData.get(DATA_AWAKENING_TICKS) >= AWAKENING_DURATION) {
            finishAwakening();
        }
    }

    // Sau khi roi khoi tu the quy, bay cham len va lo lung khi gam
    private void updateAwakeningFlight() {

        double verticalSpeed = 0.0D;
        double targetY = this.awakeningStartY
                + AWAKENING_ASCEND_HEIGHT;

        if (this.entityData.get(DATA_AWAKENING_TICKS) >= AWAKENING_ASCEND_START_TICK
                && this.getY() < targetY) {

            // Khong bay vuot qua do cao muc tieu o tick cuoi
            verticalSpeed = Math.min(
                    AWAKENING_ASCEND_SPEED,
                    targetY - this.getY()
            );
        }

        this.setDeltaMovement(
                0.0D,
                verticalSpeed,
                0.0D
        );
    }

    // ==============================
    // SHIELD - SERVER AUTHORITATIVE
    // ==============================
    public float getShield() {
        return this.isShadowClone() && !this.isPhase5Mirror()
                ? 0.0F : this.entityData.get(DATA_SHIELD);
    }
    public float getMaxShield() {
        if (this.isShadowClone() && !this.isPhase5Mirror()) return 0.0F;
        if (this.isPhase4()) return PHASE_FOUR_MAX_SHIELD;
        if (this.isPhase5()) return PHASE_FIVE_MAX_SHIELD;
        if (this.isPhase3()) return PHASE_THREE_MAX_SHIELD;
        if (this.isPhase2()) return PHASE_TWO_MAX_SHIELD;
        return ShenronShieldSystem.MAX_SHIELD;
    }
    public void setShield(float amount) {

        // Chi server duoc thay doi giap
        if (this.level().isClientSide || !Float.isFinite(amount)
                || (this.isShadowClone() && !this.isPhase5Mirror())) {
            return;
        }

        if (this.isAnnihilationCharging() && amount < this.getShield()) return;

        float oldShield = this.getShield();
        if (this.isPhase5() && oldShield <= 0.0F && this.shieldRegenTicks > 0
                && amount > 0.0F) return;

        float newShield =
                ShenronShieldSystem.clampShield(amount, this.getMaxShield());

        this.entityData.set(DATA_SHIELD, newShield);

        // Giap vua bi pha vo
        if (oldShield > 0.0F && newShield <= 0.0F) {
            this.phase5ShieldBrokenAt = this.level().getGameTime();
            this.shieldRegenTicks = this.getShieldRegenerationDelay();
            this.hpDamageLockTicks = Math.max(this.hpDamageLockTicks, ShenronDamageRules.HP_LOCK_TICKS);

            // Chi phat hieu ung mot lan khi vuot qua moc giap = 0.
            this.spawnShieldBreakEffects();
        }

        // Neu giap duoc hoi day, huy bo dem
        if (newShield >= this.getMaxShield()) {

            this.shieldRegenTicks = 0;

            // Chi phat FX 1 lan khi Shield da vo va vua hoi day.
            if (oldShield <= 0.0F) {
                ShenronShieldEffects.onShieldRegenerated(this);
            }
        }
    }
    public void healShield(float amount) {

        if (this.level().isClientSide || this.isCombatSuppressed()
                || !Float.isFinite(amount) || amount <= 0.0F) {
            return;
        }

        this.setShield(
                this.getShield() + amount
        );
    }
    /** Skill 26 restores 24 shield even during the broken-shield recovery window. */
    public void healShieldFromMeteorShower() {
        if (this.level().isClientSide || !this.canUseFullPhase5Skills() || !this.isAlive()) return;
        // Explicit skill recovery may bypass the ordinary regen lock.
        if (this.getShield() <= 0.0F) {
            this.shieldRegenTicks = 0;
            this.phase5ShieldMendTicks = 0;
        }
        this.healShield(24.0F);
    }

    /** Skill 27 is useful whenever any shield is missing, including a broken shield. */
    public boolean canCastPhase5ShieldRestoration() {
        if (com.bich.shenron.command.ForceSkillTest.active(this)) return true;
        return !this.level().isClientSide && this.canUseFullPhase5Skills()
                && this.isAlive() && !this.isRemoved() && !this.isAwakening()
                && !this.isDeathCharging() && !this.isDeathLanding() && !this.isDeathCinematic()
                && this.getMaxShield() > 0.0F && this.getShield() < this.getMaxShield();
    }

    /** Apply once at cast START; this skill never modifies health or other cooldowns. */
    public boolean castPhase5ShieldRestoration() {
        if (!this.canCastPhase5ShieldRestoration()
                || !(this.level() instanceof ServerLevel serverLevel)) return false;
        if (this.getShield() <= 0.0F) {
            this.shieldRegenTicks = 0;
            this.phase5ShieldMendTicks = 0;
        }
        // healShield uses the existing authoritative maximum-shield clamp.
        this.healShield(this.getMaxShield() * 0.20F);
        serverLevel.playSound(null, this.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 0.9F, 1.25F);
        return true;
    }

    public void restoreFullShield() {
        if (this.level().isClientSide || (this.isShadowClone() && !this.isPhase5Mirror())) {
            return;
        }

        this.setShield(
                this.getMaxShield()
        );
    }
    public boolean hasShield() {

        return this.getShield() > 0.0F;
    }

    /** Dung cho damage event: sau khi HP mat, chi khoa HP trong 1 giay. */
    public boolean isHpDamageLocked() {
        return this.hpDamageLockTicks > 0;
    }

    public boolean hasSpecialHpProtection() {
        return this.specialHpProtectionTicks > 0;
    }

    public void grantSpecialHpProtection(int ticks) {
        if (!this.level().isClientSide && this.isPhase2() && ticks > 0) {
            this.specialHpProtectionTicks = Math.max(
                    this.specialHpProtectionTicks, Math.min(ticks, 12)
            );
        }
    }

    /** Chi goi khi LivingDamageEvent.Post xac nhan HP thuc su da giam. */
    public void markHpDamaged() {
        if (!this.level().isClientSide && this.isAlive()) {
            this.hpDamageLockTicks = ShenronDamageRules.HP_LOCK_TICKS;
        }
    }

    /** Hieu ung co hai khong the duoc them bang luong thong thuong. */
    private static boolean isNegativeEffect(MobEffectInstance effect) {
        return effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
                || effect.getEffect().equals(MobEffects.BAD_OMEN)
                || effect.getEffect().equals(MobEffects.RAID_OMEN)
                || effect.getEffect().equals(MobEffects.TRIAL_OMEN);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        if (isNegativeEffect(effect)) {
            return false;
        }
        return super.canBeAffected(effect);
    }

    /** One shared cap for shield deduction and counterattack bookkeeping. */
    public float calculateIncomingShieldDamage(float incomingDamage) {
        return ShenronShieldSystem.calculateShieldDamage(incomingDamage, this.getMaxShield(),
                isPhase5()?com.bich.shenron.combat.ShenronPhase5Rules.SHIELD_HIT_CAP:ShenronShieldSystem.DAMAGE_CAP_PERCENT,
                restorationStunned());
    }

    /**
     * Raw shield damage, capped at 10% of the current phase maximum.
     * True nghia la don nay da duoc Shield hap thu va HP phai duoc bao ve.
     * Chi goi tu LivingIncomingDamageEvent tren server (khong goi trong hurt()).
     */
    public boolean tryAbsorbIncomingDamage(float incomingDamage) {
        return tryAbsorbIncomingDamage(incomingDamage, null);
    }

    public boolean tryAbsorbIncomingDamage(float incomingDamage, Vec3 source) {
        return tryAbsorbIncomingDamage(incomingDamage, source, null);
    }

    public boolean tryAbsorbIncomingDamage(float incomingDamage, Vec3 source, DamageSource hit) {
        if (isRestoring()) return false;
        if (this.level().isClientSide || !this.isAlive()
                || this.isAwakening() || !this.hasShield()) {
            return false;
        }
        if (this.shieldDamageLockTicks > 0) return true;

        float shieldDamage = this.calculateIncomingShieldDamage(incomingDamage);
        if (shieldDamage <= 0.0F) {
            return false;
        }

        float before = getShield();
        setShield(before - shieldDamage);
        float after = getShield();
        float lost = Math.max(0.0F, before - after);
        if (lost == 0.0F) return false;
        shieldDamageLockTicks = ShenronShieldSystem.DAMAGE_INTERVAL_TICKS;

        boolean penetrated = false;
        if (hit != null) {
            recordIncomingAttack(hit, lost);
            penetrated = applyEtherPenetration(hit, ShenronRestorationRules.penetration(before, after));
        }
        if (shieldHitFxCooldownTicks <= 0 && !isRemoved()) {
            ShenronShieldEffects.onShieldHit(this, source, lost, penetrated);
            shieldHitFxCooldownTicks = 5;
        }
        return true;
    }

    /** Authorized direct write inside the original hit. Never re-enter hurt/reflect/counter. */
    private boolean applyEtherPenetration(DamageSource source, float damage) {
        if (level().isClientSide || healthMutationAuthorizationDepth <= 0 || source == null
                || damage <= 0 || !Float.isFinite(damage) || isRestoring()
                || isAwakening() || isPhase4() || isFinalRage() || hasSpecialHpProtection()
                || isAnnihilationCharging() || isDeathCharging() || isDeathCinematic() || isDeathLanding()
                || isInvulnerableTo(source) || !isAlive() || isRemoved() || isPhase5Mirror() || isCovenantSummoning()
                || punishmentActive()) return false;
        if (com.bich.shenron.command.CommandImmortality.blocksHealthLoss(this)) {
            com.bich.shenron.command.CommandImmortality.record(this, damage);
            return false;
        }
        float previous = damagePipelineHealthFloor;
        damagePipelineHealthFloor = Float.NEGATIVE_INFINITY;
        healthMutationAuthorizationDepth++;
        try {
            float before = getHealth();
            if (damage >= before) {
                die(source);
                return false; // The transition owns lethal-hit presentation.
            }
            setHealthFromBossLogic(before - damage);
            if (getHealth() >= before) return false;
            markHpDamaged();
            return true;
        } finally {
            healthMutationAuthorizationDepth--;
            damagePipelineHealthFloor = previous;
        }
    }

    // Hieu ung pha giap, chay dung mot lan tren server.
    private void spawnShieldBreakEffects() {
        ShenronShieldEffects.onShieldBreak(this);
    }
    public float getShieldRatio() {

        return ShenronShieldSystem.getShieldRatio(
                this.getShield(), this.getMaxShield()
        );
    }
    private void tickShieldRegeneration() {
        if (isRestoring()) return;
        if (this.level().isClientSide || (this.isShadowClone() && !this.isPhase5Mirror())
                || this.isAwakening() || this.isPhase4()) return;
        if(isPhase5()){
            long now=level().getGameTime();
            if(phase5LastShieldWorldTick==now)return;
            phase5LastShieldWorldTick=now;
        }
        if (this.shieldRegenTicks > 0) {
            if (this.phase5ShieldBrokenAt == this.level().getGameTime()) return;
            this.phase5ShieldMendTicks = 0;
            if (--this.shieldRegenTicks == 0) this.restoreFullShield();
            return;
        }
        if (this.isPhase5() && this.hasShield() && this.getShield() < this.getMaxShield()) {
            if (++this.phase5ShieldMendTicks >= com.bich.shenron.combat.ShenronPhase5Rules.SHIELD_MEND_INTERVAL) {
                this.phase5ShieldMendTicks = 0;
                this.healShield(com.bich.shenron.combat.ShenronPhase5Rules.SHIELD_MEND);
            }
        } else {
            this.phase5ShieldMendTicks = 0;
        }
    }
    private void spawnAwakeningEffects() {

        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        // Staged white/silver pulses match the authored pose changes.
        if (this.entityData.get(DATA_AWAKENING_TICKS) == 1 || this.entityData.get(DATA_AWAKENING_TICKS) == 72
                || this.entityData.get(DATA_AWAKENING_TICKS) == 120 || this.entityData.get(DATA_AWAKENING_TICKS) == 188) {
            serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                    this.entityData.get(DATA_AWAKENING_TICKS) < 120 ? SoundEvents.BEACON_POWER_SELECT
                            : SoundEvents.BEACON_ACTIVATE,
                    SoundSource.HOSTILE, 1.25F,
                    this.entityData.get(DATA_AWAKENING_TICKS) < 120 ? 0.72F : 1.12F);
        }

        // 8.2s: roar pose and sonic impact.
        if (this.entityData.get(DATA_AWAKENING_TICKS) == AWAKENING_ROAR_TICK) {
            double centerY = this.getY() + this.getBbHeight() * 0.52D;
            serverLevel.sendParticles(ParticleTypes.FLASH,
                    this.getX(), centerY + 0.35D, this.getZ(),
                    2, 0.0D, 0.0D, 0.0D, 0.0D);
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    this.getX(), centerY, this.getZ(),
                    110, 2.4D, 2.0D, 2.4D, 0.28D);
            serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2.0F, 0.72F);
            serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 1.45F, 0.88F);
        }
    }

    // Ket thuc animation va chuyen sang Phase 2
    private void finishAwakening() {

        this.entityData.set(DATA_PHASE, PHASE_TWO);
        this.enforceMaximumHealth();
        this.setHealthFromBossLogic(this.getMaxHealth());
        this.restoreFullShield();
        this.entityData.set(DATA_AWAKENING_TICKS, 0);
        // Phase 2 nhan sat thuong binh thuong tro lai.
        this.setInvulnerable(false);
        this.getNavigation().stop();
        // Begin Phase 2 grounded. Tactical AI takes off only when altitude matters.
        this.landingRequested = false;
        this.ensureGroundNavigation();
        this.setNoGravity(false);
        this.nextFlightDecisionTick = this.tickCount + 35;

        if (this.level() instanceof ServerLevel serverLevel) {
            for (ServerPlayer player : serverLevel.getEntitiesOfClass(
                    ServerPlayer.class,
                    this.getBoundingBox().inflate(AWAKENING_CINEMATIC_RADIUS),
                    candidate -> candidate.isAlive())) {
                ShenronStunHandler.release(player);
            }
        }

        // Ngay 22: vua thuc tinh xong thi bung mot lan song xung kich.
        // Chi day player, khong pha block va khong gay damage.
        performAwakeningShockwave();
        com.bich.shenron.combat.SilverAwakeningReceipt.send(this);

        this.setDeltaMovement(Vec3.ZERO);
    }

    private void performAwakeningShockwave() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        final double radius = 10.0D;

        serverLevel.sendParticles(
                ParticleTypes.EXPLOSION_EMITTER,
                this.getX(),
                this.getY() + 1.0D,
                this.getZ(),
                1,
                0.0D, 0.0D, 0.0D,
                0.0D
        );
        serverLevel.sendParticles(
                ParticleTypes.POOF,
                this.getX(),
                this.getY() + 1.0D,
                this.getZ(),
                80,
                2.0D, 1.3D, 2.0D,
                0.18D
        );
        serverLevel.sendParticles(
                ParticleTypes.END_ROD,
                this.getX(),
                this.getY() + 1.0D,
                this.getZ(),
                120,
                2.3D, 1.6D, 2.3D,
                0.25D
        );

        serverLevel.playSound(
                null,
                this.getX(),
                this.getY(),
                this.getZ(),
                SoundEvents.GENERIC_EXPLODE,
                SoundSource.HOSTILE,
                2.0F,
                0.65F
        );

        AABB blastArea = this.getBoundingBox().inflate(radius, 5.0D, radius);

        for (Player player : serverLevel.getEntitiesOfClass(
                Player.class,
                blastArea,
                candidate -> candidate.isAlive()
                        && !candidate.isCreative()
                        && !candidate.isSpectator()
        )) {
            double dx = player.getX() - this.getX();
            double dz = player.getZ() - this.getZ();
            double horizontalDistance = Math.sqrt(dx * dx + dz * dz);

            if (horizontalDistance > radius) {
                continue;
            }

            // Neu player dung ngay duoi Shenron, chon mot huong ngau nhien.
            if (horizontalDistance < 0.001D) {
                double angle = this.getRandom().nextDouble() * Math.PI * 2.0D;
                dx = Math.cos(angle);
                dz = Math.sin(angle);
                horizontalDistance = 1.0D;
            }

            double distanceFactor = 1.0D
                    - Mth.clamp(horizontalDistance / radius, 0.0D, 1.0D);
            double horizontalStrength = 2.2D + distanceFactor * 1.8D;
            double verticalStrength = 0.65D + distanceFactor * 0.30D;

            Vec3 knockbackVelocity = new Vec3(
                    dx / horizontalDistance * horizontalStrength,
                    Math.max(player.getDeltaMovement().y, verticalStrength),
                    dz / horizontalDistance * horizontalStrength
            );

            player.setDeltaMovement(knockbackVelocity);
            player.hurtMarked = true;
        }
    }

    private static final RawAnimation AWAKENING_ANIMATION =
            RawAnimation.begin()
                    .thenPlayAndHold("animation.shenron.awaken");
    private static final RawAnimation PHASE3_AWAKENING_ANIMATION =
            RawAnimation.begin().thenPlayAndHold("animation.shenron.phase3_awaken");
    // Legacy non-Sovereign death controller. Phase 5 has one absolute Java pose owner.
    private static final RawAnimation DEATH_CINEMATIC_ANIMATION =
            RawAnimation.begin().thenPlay("animation.shenron.death_cinematic");
    private static final int DEATH_CHARGE_DURATION = 200; // 10 seconds, 20 TPS
    private static final int DEATH_SHOCKWAVE_DURATION = 40; // radial propagation for 2 seconds
    private static final int DEATH_CINEMATIC_DURATION = 400;
    private static final int DEATH_COLLAPSE_END_TICK = 120;
    private static final int DEATH_FLOAT_START_TICK = 120;
    private static final int DEATH_FLOAT_END_TICK = 180;
    private static final double DEATH_FLOAT_HEIGHT = 7.0D;
    // End-game boss reward: exactly ten million genuine experience points.
    private static final int DEATH_REWARD_EXPERIENCE = ShenronDeathCinematic.EXPERIENCE;
    // 800 unique-valued physical XP orbs over five seconds. Vanilla cannot
    // merge equal-valued orbs (none are equal), and ~75% fewer live entities
    // than the previous 3,200-orb version keeps frame times much smoother.
    // Client-friendly silver / green particles reinforce the spectacle.
    private static final int DEATH_REWARD_WAVES = 50;
    private static final int DEATH_REWARD_ORBS_PER_WAVE = 16;
    private static final int DEATH_REWARD_START_TICK = DEATH_CINEMATIC_DURATION;
    private static final int DEATH_REWARD_INTERVAL_TICKS = 2;
    // Keep the boss for a few extra ticks to synchronize the final visual and
    // reward. The falling XP orbs remain after the boss is removed.
    private static final int DEATH_REWARD_END_TICK =
            DEATH_REWARD_START_TICK + DEATH_REWARD_WAVES * DEATH_REWARD_INTERVAL_TICKS + 2;
    private static final int DEATH_REWARD_FAILSAFE_TICK = DEATH_REWARD_END_TICK + 200;
    private java.util.UUID deathWitness;
    private java.util.UUID deathKiller;
    private int deathCinematicTicks;
    private int deathChargeTicks;
    private int deathShockwaveTicks;
    private int deathRewardWavesEmitted;
    private int deathRewardOrbsEmitted;
    private int deathRewardExperienceGranted;
    private int deathLandingTicks;
    private double deathCinematicStartX;
    private double deathCinematicStartY;
    private double deathCinematicStartZ;
    private double deathCinematicGroundY;
    private Vec3 deathDeparture;
    private float deathDepartureYaw;
    private double deathRewardY = Double.NaN;
    private Vec3 deathXpSocket;
    private boolean deathCleanupPending;
    private DamageSource pendingDeathSource;

    // ==============================
    // AI CHIEN DAU
    // ==============================
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        super.lerpTo(x, y, z, yaw, pitch, this.level().isClientSide
                && com.bich.shenron.temporal.TemporalDominion.active(this) ? steps * 3 : steps);
    }

    @Override
    public void lerpHeadTo(float yaw, int steps) {
        super.lerpHeadTo(yaw, this.level().isClientSide
                && com.bich.shenron.temporal.TemporalDominion.active(this) ? steps * 3 : steps);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(RESTORATION_END, 0L);
        builder.define(RESTORATION_STUN_END, 0L);
        builder.define(RESTORATION_COUNT, 0);
        builder.define(PUNISHMENT_TICK, -1);
        builder.define(PUNISHMENT_BEAMS,new CompoundTag());
        builder.define(DATA_ALTAR_ENCOUNTER, 0);
        builder.define(DATA_COVENANT_START, -1L);
        builder.define(DATA_FINAL_RAGE, false);
        builder.define(DATA_AWAKENING_GAZE, java.util.Optional.empty());
        builder.define(DATA_COMBAT_PLAYBACK, 1F);
        builder.define(DATA_SOCKET_CAST, 0L);
        builder.define(DATA_COMBAT_CUE, new CompoundTag());
        builder.define(DATA_SLASH_POSE, -1);
        builder.define(DATA_HEAL_POSE, -1);
        builder.define(DATA_FINAL_RAGE_TICKS, 0);
        builder.define(DATA_FINAL_RAGE_START, 0L);

        builder.define(DATA_PHASE, PHASE_ONE);
        builder.define(DATA_SHADOW_CLONE, false);
        builder.define(DATA_PHASE3_SHADOW_CLONE, false);
        builder.define(DATA_PHASE5_MIRROR, false);
        builder.define(DATA_PHASE3_AWAKENING, false);
        builder.define(DATA_PHASE5_AWAKENING_TICKS, 0);
        builder.define(DATA_ANNIHILATION_CHARGE_TICKS, 0);
        builder.define(DATA_TEMPORAL_END, 0L);
        builder.define(DATA_ABSOLUTE_COMMAND_START, -1L);
        for (var field : DATA_ORBITAL_SHIELDS) builder.define(field, 0.0F);
        builder.define(DATA_ORBITAL_BORN, 0L);
        builder.define(DATA_ORBITAL_HIT, -1L);
        builder.define(DATA_DOMAIN_OFFSET, 0L);
        builder.define(DATA_SCYTHE_START, -1L);
        builder.define(DATA_SCYTHE_YAW, 0F);
        builder.define(DATA_SCYTHE_FLOOR, 0F);
        builder.define(DATA_GRAB_AGE, -1);
        builder.define(DATA_GRAB_SAMPLE, 0L);
        builder.define(DATA_GRAB_OFFSET, new org.joml.Vector3f());
        builder.define(DATA_SCYTHE_GROUND, false);
        builder.define(DATA_SCYTHE_LOCKED, false);
        builder.define(DATA_SCYTHE_ANCHOR, new CompoundTag());
        builder.define(DATA_SHIELD_BAR_UUID, java.util.Optional.empty());
        builder.define(DATA_PHASE4_SUMMON_TICKS, PHASE4_SUMMON_TOTAL_TICKS);
        builder.define(DATA_INVOCATION_GENERATION,java.util.Optional.empty());
        builder.define(DATA_INVOCATION_BODY,java.util.Optional.empty());builder.define(DATA_INVOCATION_BODY_ID,-1);
        builder.define(DATA_INVOCATION_GROUND,java.util.Optional.empty());builder.define(DATA_INVOCATION_PAUSED,false);
        builder.define(DATA_INVOCATION_DIMENSION,"");
        builder.define(DATA_REBIRTH_ANCHOR,new CompoundTag());
        builder.define(DATA_AWAKENING_TICKS, 0);
        builder.define(DATA_PHASE3_AWAKENING_TICKS, 0);
        builder.define(DATA_CINEMATIC_SAMPLE, Long.MIN_VALUE);
        builder.define(DATA_ULTIMATE_CASTING, false);
        builder.define(DATA_AIRBORNE, false);
        builder.define(DATA_DEATH_CINEMATIC, false);
        builder.define(DATA_DEATH_CHARGING, false);
        builder.define(DATA_DEATH_CHARGE_TICKS, 0);
        builder.define(DATA_DEATH_LANDING, false);
        builder.define(DATA_DEATH_CINEMATIC_TICKS, 0);
        builder.define(DATA_DEATH_EXPERIENCE_PAID, 0);
        builder.define(
                DATA_SHIELD,
                ShenronShieldSystem.MAX_SHIELD
        );
        builder.define(DATA_BOSS_MUSIC_ACTIVE, false);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        restoration.save(tag);
        tag.putInt("HeavenlyPunishment", punishmentTick());
        if (punishmentActive()) tag.put("HeavenlyBeams",beamFloors().copy());
        if (isCovenantSummoning()) tag.putLong("CovenantStart", entityData.get(DATA_COVENANT_START));
        if (hasAwakeningGaze()) {
            getAwakeningGazeTargetUUID().ifPresent(id -> tag.putUUID("ShenronAwakeningGaze", id));
            tag.putFloat("ShenronAwakeningGazeBody", awakeningGazeBody);
            tag.putFloat("ShenronAwakeningGazeHead", awakeningGazeHead);
            tag.putFloat("ShenronAwakeningGazePitch", awakeningGazePitch);
        }
        var coverageTag=new CompoundTag();
        coverageTag.put("1",com.bich.shenron.combat.SkillCoverageData.save(phase1Brain.coverage(),getUUID()));
        phaseCoverage.forEach((phase,progress)->coverageTag.put(Integer.toString(phase),
                com.bich.shenron.combat.SkillCoverageData.save(progress,getUUID())));
        tag.put(com.bich.shenron.combat.SkillCoverageData.TAG,coverageTag);
        tag.putBoolean("ShenronFinalRageUsed", this.finalRageUsed);
        tag.putBoolean("ShenronFinalRageActive", this.isFinalRage());
        tag.putInt("ShenronFinalRageTicks", this.getFinalRageTicks());
        tag.putInt("ShenronFinalRageDuration", com.bich.shenron.combat.RealityRules.RAGE_TICKS);
        tag.putLong("ShenronFinalRageStart", this.entityData.get(DATA_FINAL_RAGE_START));
        tag.putLong("ShenronBossTemporalOffset", this.temporalOffset());
        for (int i = 0; i < DATA_ORBITAL_SHIELDS.size(); i++)
            tag.putFloat("ShenronOrbitalShield" + i, this.getOrbitalShieldDurability(i));
        tag.putLong("ShenronOrbitalBorn", this.getOrbitalShieldBorn());
        tag.putBoolean("Shenron3600HealthInitialized", true);
        tag.putFloat("ShenronConfiguredMaxHealth", this.getMaxHealth());
        tag.putBoolean("ShenronShadowClone", isShadowClone());
        tag.putBoolean("ShenronPhase3ShadowClone", isPhase3Clone());
        tag.putBoolean("ShenronPhase5Mirror", isPhase5Mirror());
        if (isPhase5Mirror()) {
            tag.putLong("ShenronPhase5MirrorExpiresAt", phase5MirrorExpiresAt);
            tag.putDouble("ShenronPhase5MirrorFrozenDamageGrowth", phase5MirrorFrozenDamageGrowth);
        }
        if (shadowOwner != null) tag.putUUID("ShenronShadowOwner", shadowOwner);
        if (isShadowClone()) tag.putInt("ShenronShadowOwnerPhase", shadowOwnerPhase);
        int cloneSlot = 0;
        for (UUID id : ownedPhase2Clones) {
            if (cloneSlot >= 2) break;
            tag.putUUID("ShenronOwnedPhase2Clone" + cloneSlot++, id);
        }
        cloneSlot = 0;
        for (UUID id : ownedPhase3Clones) {
            if (cloneSlot >= 4) break;
            tag.putUUID("ShenronOwnedPhase3Clone" + cloneSlot++, id);
        }
        tag.putLong("ShenronAliveGrowthTicks", this.aliveGrowthTicks);
        if (this.lastAttackerTargetUuid != null) {
            tag.putUUID("ShenronLastAttacker", this.lastAttackerTargetUuid);
        }
        if (this.relentlessPursuitTargetUuid != null) {
            tag.putUUID("ShenronRelentlessPursuitTarget",
                    this.relentlessPursuitTargetUuid);
            tag.putBoolean("ShenronPursuitTargetIsPlayer",
                    this.relentlessPursuitTargetIsPlayer);
        }
        tag.putInt("ShenronPursuitTeleportCooldown", this.pursuitTeleportCooldownTicks);
        boolean legacyForcedChunk = this.ownsPursuitForcedChunk && !this.pursuitUsesRegionTicket;
        tag.putBoolean("ShenronOwnsPursuitForcedChunk", legacyForcedChunk);
        if (legacyForcedChunk) {
            tag.putLong("ShenronPursuitForcedChunk", this.pursuitForcedChunk);
            tag.putString("ShenronPursuitForcedChunkDimension",
                    this.pursuitForcedChunkDimension);
        }
        tag.putFloat("ShenronShield", this.getShield());

        tag.putInt(
                "ShenronShieldRegenTicks",
                this.shieldRegenTicks
        );
        tag.putFloat("ShenronConfiguredMaxShield", this.getMaxShield());
        tag.putInt("ShenronShieldDamageLockTicks", this.shieldDamageLockTicks);

        tag.putInt("ShenronHpDamageLockTicks", this.hpDamageLockTicks);
        tag.putInt("ShenronSpecialHpProtectionTicks", this.specialHpProtectionTicks);
        tag.putInt("ShenronUltimateCooldownTicks", this.ultimateCooldownTicks);
        tag.putInt("ShenronPhase1SpecialCooldownTicks", this.phase1SpecialCooldownTicks);
        if(isPhase1()){
            var cooldowns=phase1Brain.cooldowns(tickCount);
            tag.putInt("ShenronPhase1PulseDelay",cooldowns.pulse());
            tag.putInt("ShenronPhase1StrikeDelay",cooldowns.strike());
            tag.putInt("ShenronPhase1TeleportDelay",cooldowns.teleport());
        }
        tag.putIntArray("ShenronPhase2SkillCooldowns", this.phase2SkillCooldownTicks);
        if(usesPhase5Tactics()){
            var delays=phase5Brain.cooldowns(tickCount);
            tag.putInt("ShenronPhase5ComboDelay",delays.combo());tag.putInt("ShenronPhase5ControlDelay",delays.control());
            tag.putInt("ShenronPhase5SlashDelay",delays.slash());tag.putIntArray("ShenronPhase5DefenseDelay",phase5Brain.defenseCooldowns(tickCount));
        }
        if(usesPhase3Tactics()){
            var delays=phase3Brain.cooldowns(tickCount);
            tag.putInt("ShenronPhase3ComboDelay",delays.combo());
            tag.putInt("ShenronPhase3ControlDelay",delays.control());
            tag.putInt("ShenronPhase3SlashDelay",delays.slash());
        }
        if(usesPhase2Tactics()){
            var delays=phase2Brain.cooldowns(tickCount);
            tag.putInt("ShenronPhase2ComboDelay",delays.combo());
            tag.putInt("ShenronPhase2ControlDelay",delays.control());
            tag.putInt("ShenronPhase2SlashDelay",delays.slash());
        }
        tag.putInt("ShenronPhase2GlobalCooldown", this.phase2GlobalSkillCooldownTicks);
        tag.putInt("ShenronPhase2AntiCheeseCooldown", this.phase2AntiCheeseCooldownTicks);

        tag.putInt("ShenronAwakeningTicks", this.entityData.get(DATA_AWAKENING_TICKS));
        tag.putLong("ShenronCinematicSample", this.entityData.get(DATA_CINEMATIC_SAMPLE));
        tag.putDouble("ShenronAwakeningStartY", this.awakeningStartY);
        // Persist completed work. Legacy Phase-2 saves remain completed.
        tag.putBoolean("ShenronPhase3Awakening", this.isPhase3Awakening());
        tag.putInt("ShenronPhase3AwakeningTicks", this.entityData.get(DATA_PHASE3_AWAKENING_TICKS));
        tag.putDouble("ShenronPhase3AwakeningStartY", this.phase3AwakeningStartY);
        tag.putInt("ShenronPhase5AwakeningRemaining", this.entityData.get(DATA_PHASE5_AWAKENING_TICKS));
        tag.putInt("ShenronRebirthCueMask",rebirthCueMask);tag.put("ShenronRebirthAnchor",entityData.get(DATA_REBIRTH_ANCHOR).copy());
        tag.putDouble("ShenronPhase5AwakeningStartY", this.awakeningStartY);
        tag.putDouble("ShenronPhase5AnchorX", this.phase5AnchorX);
        tag.putDouble("ShenronPhase5AnchorZ", this.phase5AnchorZ);
        tag.putFloat("ShenronPhase5Facing", this.phase5Facing);
        tag.putInt("ShenronPhase5PullTicks", this.phase5PullTicks);
        tag.putInt("ShenronPhase5MendTicks", this.phase5ShieldMendTicks);
        tag.putLong("ShenronPhase5ShieldBrokenAt", this.phase5ShieldBrokenAt);
        tag.putLong("ShenronPhase5ShieldWorldTick",this.phase5LastShieldWorldTick);
        tag.putInt("ShenronPhase4SummonTicks", this.getPhaseFourSummonTicks());
        tag.putInt("InvocationCues",phase4CueMask);tag.putBoolean("InvocationPaused",isInvocationPaused());
        if(phase4FocusIntent!=null)tag.putUUID("InvocationFocus",phase4FocusIntent);
        tag.putString("InvocationDimension",entityData.get(DATA_INVOCATION_DIMENSION));
        tag.putUUID("InvocationGeneration",getInvocationGeneration());
        if(phase4RitualOrigin!=null){tag.putDouble("InvocationSX",phase4RitualOrigin.x);tag.putDouble("InvocationSY",phase4RitualOrigin.y);tag.putDouble("InvocationSZ",phase4RitualOrigin.z);tag.putFloat("InvocationFacing",phase4RitualFacing);}
        if(getInvocationGround()!=null)tag.putLong("InvocationGround",getInvocationGround().asLong());
        int phaseToSave = this.entityData.get(DATA_PHASE);

        tag.putInt("ShenronPhase", phaseToSave);
        if (this.phase4LindverUUID != null) {
            tag.putUUID("ShenronPhase4Lindver", this.phase4LindverUUID);
        }
        if (this.phase4BodyLastPos != null)
            tag.putLong("ShenronPhase4BodyPos", this.phase4BodyLastPos.asLong());
        tag.putBoolean("ShenronVoidRage", this.voidRageActive);
        tag.putInt("ShenronDeathTimelineVersion", this.isPhase5() ? 5 : 4);
        if (deathWitness != null) tag.putUUID("ShenronDeathWitness", deathWitness);
        if (deathKiller != null) tag.putUUID("ShenronDeathKiller", deathKiller);
        tag.putBoolean("ShenronDeathCinematic", this.isDeathCinematic());
        tag.putBoolean("ShenronDeathCharging", this.isDeathCharging());
        tag.putInt("ShenronDeathChargeTicks", this.deathChargeTicks);
        tag.putInt("ShenronDeathShockwaveTicks", this.deathShockwaveTicks);
        tag.putInt("ShenronDeathCinematicTicks", this.deathCinematicTicks);
        tag.putBoolean("ShenronDeathLanding", this.isDeathLanding());
        tag.putInt("ShenronDeathRewardWavesEmitted", this.deathRewardWavesEmitted);
        tag.putInt("ShenronDeathRewardOrbsEmitted", this.deathRewardOrbsEmitted);
        tag.putInt("ShenronDeathRewardExperiencePaid", this.deathRewardExperienceGranted);
        tag.putInt("ShenronDeathRewardFormat", this.isPhase5() ? 5 : 4);
        tag.putInt("ShenronDeathLandingTicks", this.deathLandingTicks);
        tag.putDouble("ShenronDeathStartX", this.deathCinematicStartX);
        tag.putDouble("ShenronDeathStartY", this.deathCinematicStartY);
        tag.putDouble("ShenronDeathStartZ", this.deathCinematicStartZ);
        tag.putDouble("ShenronDeathGroundY", this.deathCinematicGroundY);
        if (Double.isFinite(this.deathRewardY)) tag.putDouble("ShenronDeathRewardY", this.deathRewardY);
        if (deathXpSocket != null) {
            tag.putDouble("ShenronDeathXpX", deathXpSocket.x);
            tag.putDouble("ShenronDeathXpY", deathXpSocket.y);
            tag.putDouble("ShenronDeathXpZ", deathXpSocket.z);
        }
        if (this.deathDeparture != null) {
            tag.putFloat("ShenronDeathDepartureYaw", this.deathDepartureYaw);
            tag.putDouble("ShenronDeathDepartureX", this.deathDeparture.x);
            tag.putDouble("ShenronDeathDepartureY", this.deathDeparture.y);
            tag.putDouble("ShenronDeathDepartureZ", this.deathDeparture.z);
        }
    }
    /** Phase 4's invisible bookkeeping entity must not obstruct its attack body. */
    @Override
    public boolean isPickable() {
        return !this.isCovenantSummoning() && !this.isPhase4() && super.isPickable();
    }

    @Override
    public boolean isPushable() {
        return !this.isCovenantSummoning() && !this.isPhase4() && !this.isFinalRage() && super.isPushable();
    }

    @Override
    public boolean canBeCollidedWith() {
        return !this.isCovenantSummoning() && !this.isPhase4() && super.canBeCollidedWith();
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return !this.isPhase4() && super.canCollideWith(other);
    }

    @Override
    public void push(Entity other) {
        if (!this.isPhase4() && !this.isFinalRage()) super.push(other);
    }

    @Override
    public void push(double x, double y, double z) {
        if (!this.isFinalRage()) super.push(x, y, z);
    }

    @Override
    public void knockback(double strength, double x, double z) {
        if (!this.isFinalRage()) super.knockback(strength, x, z);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (isRestoring() && !source.is(DamageTypes.GENERIC_KILL)) return true;
        // Chan ngay tai Entity, truoc moi event/reduction cua vanilla va mod.
        if (this.isFinalRage()) return true;
        if (this.isPhase5Mirror()) return true;
        if (this.isAnnihilationCharging()) return true;
        if (this.isPhase4()) return true;
        if (ShenronDamageRules.isImmuneDamage(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source == null) return false;
        if (!level().isClientSide && isRestorationLocked()) restoration.advance();
        if (isRestoring() && !source.is(DamageTypes.GENERIC_KILL)) return false;
        if (punishmentActive()) return false;
        if (this.level().isClientSide || this.isCovenantSummoning()) return false;
        if (!level().isClientSide && usesPhase123Tactics() && Float.isFinite(amount) && amount > 0
                && (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                    ||usesPhase3Tactics()&&(source.is(DamageTypes.MAGIC)||source.is(DamageTypes.INDIRECT_MAGIC)))
                && source.getEntity() instanceof LivingEntity attacker && isValidCombatTarget(attacker))
            combatMemory.incomingRanged(attacker.getUUID(), tickCount);
        if (this.isFinalRage()) return false;
        if(com.bich.shenron.combat.ShenronSwordDamage.blocksReturn(this,source)) return false;
        if (this.isPhase4()) return false;
        if (this.isDeathCharging() || this.isDeathCinematic() || this.isDeathLanding()) return false;
        // Reject invalid/ally hits before touching any shield pool.
        if (!Float.isFinite(amount) || amount <= 0.0F) return false;
        if (ShenronDamageRules.isSelfInflicted(source, this)) {
            this.rememberLastAttacker(source);
            return false;
        }
        if (this.isAwakening() && !source.is(DamageTypes.GENERIC_KILL)) return false;
        // Preserve the original hit for orbital shields, Ether and reflection.
        // Only the HP pipeline below is capped to 100.
        float unabsorbed = com.bich.shenron.combat.ShenronOrbitalShields.absorb(this, source, amount);
        if (Float.isFinite(amount) && unabsorbed < amount) {
            if (unabsorbed <= 0.0F) return true;
            amount = unabsorbed;
        }
        // Magic must be allowed to break an orbital ward even when the body is immune.
        if (ShenronDamageRules.isImmuneDamage(source)) {
            this.rememberLastAttacker(source);
            return false;
        }
        if (this.isPhase5Mirror()) return false;
        if (this.isAnnihilationCharging()) return false;

        float previousHealthFloor = this.damagePipelineHealthFloor;
        if (!source.is(DamageTypes.GENERIC_KILL)) {
            this.damagePipelineHealthFloor = Math.max(0.0F,
                    this.getHealth() - ShenronDamageRules.healthBudget(amount, restorationStunned()));
        }
        this.healthMutationAuthorizationDepth++;
        try {
            return super.hurt(source, amount);
        } finally {
            this.healthMutationAuthorizationDepth--;
            this.damagePipelineHealthFloor = previousHealthFloor;
            if (!this.level().isClientSide && this.isAlive()) {
                this.enforceCombatIntegrity();
            }
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        // Tam mo khoa de vanilla doc dung HP/attribute cu, dong thoi nap truoc
        // phase/clone de buoc chuan hoa ngay sau do co du du lieu.
        this.healthIntegrityArmed = false;
        this.entityData.set(DATA_SHADOW_CLONE, tag.getBoolean("ShenronShadowClone"));
        this.entityData.set(DATA_PHASE3_SHADOW_CLONE,
                tag.getBoolean("ShenronPhase3ShadowClone"));
        this.entityData.set(DATA_PHASE5_MIRROR, tag.getBoolean("ShenronPhase5Mirror"));
        this.xpReward = this.isShadowClone() ? 0 : 1000;
        int savedPhase = tag.contains("ShenronPhase")
                ? Mth.clamp(tag.getInt("ShenronPhase"), PHASE_ONE, PHASE_FIVE)
                : PHASE_ONE;
        this.entityData.set(DATA_PHASE,
                savedPhase);
        boolean resumeAwakening = savedPhase == AWAKENING && !this.isShadowClone();
        this.phase4LindverUUID = savedPhase == PHASE_FOUR
                ? (tag.hasUUID("ShenronPhase4Lindver")
                    ? tag.getUUID("ShenronPhase4Lindver")
                    : (tag.hasUUID("ShenronPhase4Warden")
                        ? tag.getUUID("ShenronPhase4Warden") : null))
                : null;
        this.phase4BodyHandle = null;
        this.phase4NextSpawnTick = 0L;
        this.phase4BodyLastPos = tag.contains("ShenronPhase4BodyPos")
                ? BlockPos.of(tag.getLong("ShenronPhase4BodyPos")) : this.blockPosition();
        super.readAdditionalSaveData(tag);
        entityData.set(PUNISHMENT_TICK, tag.contains("HeavenlyPunishment") ? tag.getInt("HeavenlyPunishment") : -1);
        entityData.set(PUNISHMENT_BEAMS,tag.getCompound("HeavenlyBeams"));
        if (tag.contains("CovenantStart", net.minecraft.nbt.Tag.TAG_LONG)) lockForCovenant(tag.getLong("CovenantStart"));
        phaseCoverage.clear();
        var coverageTag=tag.getCompound(com.bich.shenron.combat.SkillCoverageData.TAG);
        phase1Brain.restoreCoverage(com.bich.shenron.combat.SkillCoverageData.load(coverageTag.getCompound("1"),getUUID()));
        for(int phase=2;phase<=5;phase++)phaseCoverage.put(phase,
                com.bich.shenron.combat.SkillCoverageData.load(coverageTag.getCompound(Integer.toString(phase)),getUUID()));
        this.temporalOffset(tag.contains("ShenronBossTemporalOffset") ? tag.getLong("ShenronBossTemporalOffset")
                : this.getPersistentData().getLong("ShenronTemporalSkippedTicks"));
        for (int i = 0; i < DATA_ORBITAL_SHIELDS.size(); i++)
            this.setOrbitalShieldDurability(i, tag.getFloat("ShenronOrbitalShield" + i));
        this.setOrbitalShieldBorn(tag.getLong("ShenronOrbitalBorn"));
        this.setOrbitalShieldHit(-1L);

        this.entityData.set(DATA_SHADOW_CLONE, tag.getBoolean("ShenronShadowClone"));
        this.entityData.set(DATA_PHASE3_SHADOW_CLONE,
                tag.getBoolean("ShenronPhase3ShadowClone"));
        this.entityData.set(DATA_PHASE5_MIRROR, tag.getBoolean("ShenronPhase5Mirror"));
        this.phase5MirrorExpiresAt = tag.getLong("ShenronPhase5MirrorExpiresAt");
        this.phase5MirrorFrozenDamageGrowth = tag.contains("ShenronPhase5MirrorFrozenDamageGrowth")
                ? Math.max(1.0D, tag.getDouble("ShenronPhase5MirrorFrozenDamageGrowth")) : 1.0D;
        this.shadowOwner = tag.hasUUID("ShenronShadowOwner")
                ? tag.getUUID("ShenronShadowOwner") : null;
        this.ownedPhase2Clones.clear();
        for (int i = 0; i < 2; i++) {
            String key = "ShenronOwnedPhase2Clone" + i;
            if (tag.hasUUID(key)) this.ownedPhase2Clones.add(tag.getUUID(key));
        }
        this.ownedPhase3Clones.clear();
        for (int i = 0; i < 4; i++) {
            String key = "ShenronOwnedPhase3Clone" + i;
            if (tag.hasUUID(key)) this.ownedPhase3Clones.add(tag.getUUID(key));
        }
        this.shadowOwnerPhase = Mth.clamp(
                tag.contains("ShenronShadowOwnerPhase")
                        ? tag.getInt("ShenronShadowOwnerPhase") : PHASE_TWO,
                PHASE_TWO, PHASE_FIVE);
        if (this.isPhase3Clone()) {
            AttributeInstance scale = this.getAttribute(Attributes.SCALE);
            if (scale != null) scale.setBaseValue(1.5D);
        }

        this.entityData.set(DATA_PHASE,
                savedPhase);
        this.entityData.set(DATA_PHASE4_SUMMON_TICKS,
                savedPhase == PHASE_FOUR
                        ? Mth.clamp(tag.contains("ShenronPhase4SummonTicks")
                                ? tag.getInt("ShenronPhase4SummonTicks")
                                : PHASE4_SUMMON_TOTAL_TICKS,
                                0, PHASE4_SUMMON_TOTAL_TICKS)
                        : PHASE4_SUMMON_TOTAL_TICKS);
        this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, savedPhase == PHASE_FIVE
                ? Mth.clamp(tag.getInt("ShenronPhase5AwakeningRemaining"), 0, PHASE5_AWAKENING_DURATION) : 0);
        int migratedTick=getPhaseFourSummonTicks();
        phase4FocusIntent=tag.hasUUID("InvocationFocus")?tag.getUUID("InvocationFocus"):null;
        entityData.set(DATA_INVOCATION_DIMENSION,tag.contains("InvocationDimension")?tag.getString("InvocationDimension"):level().dimension().location().toString());
        int migratedCues=1|(migratedTick>=20?2:0)|(migratedTick>100||tag.hasUUID("ShenronPhase4Lindver")?4:0)
                |(migratedTick>=110?8:0)|(migratedTick>=120?16:0)|(migratedTick>=140?32:0);
        phase4CueMask=tag.contains("InvocationCues")?tag.getInt("InvocationCues"):migratedCues;
        entityData.set(DATA_INVOCATION_GENERATION,java.util.Optional.of(tag.hasUUID("InvocationGeneration")?tag.getUUID("InvocationGeneration"):getUUID()));
        entityData.set(DATA_INVOCATION_GROUND,tag.contains("InvocationGround")?java.util.Optional.of(BlockPos.of(tag.getLong("InvocationGround"))):java.util.Optional.empty());
        entityData.set(DATA_INVOCATION_PAUSED,isPhaseFourSummoning());
        phase4RitualOrigin=tag.contains("InvocationSX")?new Vec3(tag.getDouble("InvocationSX"),tag.getDouble("InvocationSY"),tag.getDouble("InvocationSZ")):position();
        phase4RitualFacing=tag.contains("InvocationFacing")?tag.getFloat("InvocationFacing"):getYRot();
        rebirthCueMask=tag.contains("ShenronRebirthCueMask")?tag.getInt("ShenronRebirthCueMask"):com.bich.shenron.combat.ShenronPhase5Ritual.committedMask(getPhaseFiveAwakeningTicks());
        entityData.set(DATA_REBIRTH_ANCHOR,tag.getCompound("ShenronRebirthAnchor").copy());
        boolean resumePhase5Awakening = this.isPhaseFiveAwakening();
        this.phase5PullTicks = this.isPhase5()
                ? Mth.clamp(tag.getInt("ShenronPhase5PullTicks"), 0, 40) : 0;
        this.phase5ShieldMendTicks = Mth.clamp(tag.getInt("ShenronPhase5MendTicks"), 0, 9);
        this.phase5ShieldBrokenAt = tag.contains("ShenronPhase5ShieldBrokenAt")
                ? tag.getLong("ShenronPhase5ShieldBrokenAt") : Long.MIN_VALUE;
        this.phase5LastShieldWorldTick=tag.contains("ShenronPhase5ShieldWorldTick")?tag.getLong("ShenronPhase5ShieldWorldTick"):Long.MIN_VALUE;
        boolean resumePhase3Awakening = savedPhase == PHASE_THREE
                && !this.isShadowClone() && tag.getBoolean("ShenronPhase3Awakening");
        this.entityData.set(DATA_PHASE3_AWAKENING, resumePhase3Awakening);

        // Bao toan ty le HP khi nang cap save cu sang HP rieng tung phase.
        // Vanilla has already clamped its temporary HP against loaded attributes. Read the
        // authoritative saved value instead, or high-HP phases lose health on every reload.
        float savedHealth = tag.contains("Health") ? tag.getFloat("Health") : this.getHealth();
        if (!Float.isFinite(savedHealth)) savedHealth = getConfiguredMaximumHealth();
        float savedMaximumHealth;
        if (tag.contains("ShenronConfiguredMaxHealth")) {
            savedMaximumHealth = Math.max(
                    1.0F, tag.getFloat("ShenronConfiguredMaxHealth"));
        } else if (tag.getBoolean("Shenron3600HealthInitialized")) {
            savedMaximumHealth = LEGACY_FOUNDATION_MAX_HEALTH
                    * (this.isShadowClone() ? SHADOW_STATS_FACTOR : 1.0F);
        } else {
            savedMaximumHealth = LEGACY_MAX_HEALTH
                    * (this.isShadowClone() ? SHADOW_STATS_FACTOR : 1.0F);
        }
        if (!Float.isFinite(savedMaximumHealth) || savedMaximumHealth <= 0.0F)
            savedMaximumHealth = getConfiguredMaximumHealth();
        this.enforceMaximumHealth();
        float healthRatio = Mth.clamp(
                savedHealth / savedMaximumHealth, 0.0F, 1.0F);
        this.setHealthFromBossLogic(getConfiguredMaximumHealth() * healthRatio);
        // Moi trang thai cu chua co key se bat dau tu 0; NBT am bi loai bo.
        this.aliveGrowthTicks = Math.max(0L, tag.getLong("ShenronAliveGrowthTicks"));
        this.lastAttackerTargetUuid = tag.hasUUID("ShenronLastAttacker")
                ? tag.getUUID("ShenronLastAttacker") : null;
        this.lastAttackerTarget = null;
        // Save cu tu dong nang cap bang muc tieu attacker da co.
        this.relentlessPursuitTargetUuid = tag.hasUUID("ShenronRelentlessPursuitTarget")
                ? tag.getUUID("ShenronRelentlessPursuitTarget")
                : this.lastAttackerTargetUuid;
        this.relentlessPursuitTarget = null;
        this.relentlessPursuitTargetIsPlayer = tag.getBoolean(
                "ShenronPursuitTargetIsPlayer");
        this.pursuitTeleportCooldownTicks = Mth.clamp(
                tag.getInt("ShenronPursuitTeleportCooldown"),
                0, PURSUIT_TELEPORT_COOLDOWN_TICKS);
        this.ownsPursuitForcedChunk = tag.getBoolean(
                "ShenronOwnsPursuitForcedChunk");
        this.pursuitUsesRegionTicket = false;
        this.pursuitForcedChunk = this.ownsPursuitForcedChunk
                ? tag.getLong("ShenronPursuitForcedChunk") : Long.MIN_VALUE;
        this.pursuitForcedChunkDimension = this.ownsPursuitForcedChunk
                ? tag.getString("ShenronPursuitForcedChunkDimension") : "";
        // Tai luong giap
        float legacyMaxShield = tag.contains("ShenronConfiguredMaxShield")
                ? Math.max(1.0F, tag.getFloat("ShenronConfiguredMaxShield"))
                : (this.isPhase4() ? PHASE_FOUR_MAX_SHIELD : 1000.0F);
        float savedShield = tag.contains("ShenronShield")
                ? tag.getFloat("ShenronShield")
                : legacyMaxShield;
        float migratedShield = this.isShadowClone() && !this.isPhase5Mirror() ? 0.0F
                : savedShield / legacyMaxShield * this.getMaxShield();

        this.entityData.set(
                DATA_SHIELD,
                ShenronShieldSystem.clampShield(migratedShield, this.getMaxShield())
        );
        this.shieldDamageLockTicks = Mth.clamp(
                tag.getInt("ShenronShieldDamageLockTicks"), 0,
                ShenronShieldSystem.DAMAGE_INTERVAL_TICKS);

// Tai thoi gian hoi giap
        this.shieldRegenTicks = Mth.clamp(
                tag.getInt("ShenronShieldRegenTicks"),
                0,
                this.getShieldRegenerationDelay()
        );

        this.hpDamageLockTicks = Mth.clamp(
                tag.getInt("ShenronHpDamageLockTicks"),
                0,
                ShenronDamageRules.HP_LOCK_TICKS
        );
        this.specialHpProtectionTicks = Mth.clamp(
                tag.getInt("ShenronSpecialHpProtectionTicks"), 0, 12
        );
        this.ultimateCooldownTicks = Mth.clamp(
                tag.getInt("ShenronUltimateCooldownTicks"),
                0, ULTIMATE_COOLDOWN_TICKS
        );
        this.phase1SpecialCooldownTicks = Mth.clamp(
                tag.getInt("ShenronPhase1SpecialCooldownTicks"),
                0, PHASE1_SPECIAL_COOLDOWN
        );
        int[] savedSkillCooldowns = tag.getIntArray("ShenronPhase2SkillCooldowns");
        for (int i = 0; i < this.phase2SkillCooldownTicks.length; i++) {
            this.phase2SkillCooldownTicks[i] = i < savedSkillCooldowns.length
                    ? Mth.clamp(savedSkillCooldowns[i], 0, MAX_SAVED_SKILL_COOLDOWN)
                    : 0;
        }
        this.phase2GlobalSkillCooldownTicks = Mth.clamp(
                tag.getInt("ShenronPhase2GlobalCooldown"),
                0, MAX_SAVED_SKILL_COOLDOWN
        );
        this.phase2AntiCheeseCooldownTicks = Mth.clamp(
                tag.getInt("ShenronPhase2AntiCheeseCooldown"),
                0, MAX_SAVED_SKILL_COOLDOWN
        );
        // Giua luc cast ma unload world: khong giu trang thai casting mai mai.
        this.entityData.set(DATA_ULTIMATE_CASTING, false);
        this.ultimateCastTicks = 0;
        this.phase2SkillCasting = false;
        this.phase2FlightMovementLocked = false;

// Neu giap da vo ma khong co timer,
// bat dau lai chu ky hoi giap
        if (this.getShield() <= 0.0F
                && this.shieldRegenTicks == 0) {

            this.shieldRegenTicks = this.getShieldRegenerationDelay();
        }
        this.voidRageActive = tag.getBoolean("ShenronVoidRage");

        this.entityData.set(DATA_AWAKENING_TICKS, resumeAwakening
                ? Mth.clamp(tag.getInt("ShenronAwakeningTicks"), 0, AWAKENING_DURATION - 1) : 0);
        this.entityData.set(DATA_CINEMATIC_SAMPLE, tag.getLong("ShenronCinematicSample") == this.level().getGameTime()
                ? this.level().getGameTime() : this.level().getGameTime() - 1);
        this.entityData.set(DATA_PHASE3_AWAKENING_TICKS, resumePhase3Awakening
                ? Mth.clamp(tag.getInt("ShenronPhase3AwakeningTicks"),
                0, PHASE3_AWAKENING_DURATION - 1) : 0);
        this.phase3AwakeningStartY = tag.contains("ShenronPhase3AwakeningStartY")
                ? tag.getDouble("ShenronPhase3AwakeningStartY") : this.getY();
        this.awakeningStartY = resumeAwakening && tag.contains("ShenronAwakeningStartY")
                ? tag.getDouble("ShenronAwakeningStartY")
                : resumePhase5Awakening && tag.contains("ShenronPhase5AwakeningStartY")
                ? tag.getDouble("ShenronPhase5AwakeningStartY") : this.getY();
        this.phase5AnchorX = tag.contains("ShenronPhase5AnchorX")
                ? tag.getDouble("ShenronPhase5AnchorX") : this.getX();
        this.phase5AnchorZ = tag.contains("ShenronPhase5AnchorZ")
                ? tag.getDouble("ShenronPhase5AnchorZ") : this.getZ();
        this.phase5Facing = tag.contains("ShenronPhase5Facing")
                ? tag.getFloat("ShenronPhase5Facing") : this.getYRot();
        if(isPhase5()&&!entityData.get(DATA_REBIRTH_ANCHOR).contains("X")){
            var anchor=new CompoundTag();anchor.putDouble("X",phase5AnchorX);anchor.putDouble("Y",awakeningStartY);anchor.putDouble("Z",phase5AnchorZ);
            entityData.set(DATA_REBIRTH_ANCHOR,anchor);
        }
        this.entityData.set(DATA_AIRBORNE, false);
        this.flightNavigationInstalled = false;
        this.landingRequested = false;
        this.deathWitness = tag.hasUUID("ShenronDeathWitness") ? tag.getUUID("ShenronDeathWitness") : null;
        this.deathKiller = tag.hasUUID("ShenronDeathKiller") ? tag.getUUID("ShenronDeathKiller") : null;
        boolean resumeDeathCinematic = !this.isShadowClone()
                && tag.getBoolean("ShenronDeathCinematic");
        boolean resumeDeathLanding = !this.isShadowClone()
                && tag.getBoolean("ShenronDeathLanding") && !resumeDeathCinematic;
        boolean resumeDeathCharging = !this.isShadowClone()
                && tag.getBoolean("ShenronDeathCharging")
                && !resumeDeathCinematic && !resumeDeathLanding;
        this.entityData.set(DATA_DEATH_CINEMATIC, resumeDeathCinematic);
        this.entityData.set(DATA_DEATH_LANDING, resumeDeathLanding);
        this.entityData.set(DATA_DEATH_CHARGING, resumeDeathCharging);
        this.deathChargeTicks = resumeDeathCharging
                ? Mth.clamp(tag.getInt("ShenronDeathChargeTicks"), 0, DEATH_CHARGE_DURATION - 1)
                : 0;
        this.entityData.set(DATA_DEATH_CHARGE_TICKS, this.deathChargeTicks);
        // Resume the actual server timeline: resetting to zero after reload
        // previously replayed the entire death and could desync XP/credits.
        this.deathCinematicTicks = resumeDeathCinematic
                ? Mth.clamp(tag.getInt("ShenronDeathCinematicTicks"), 0,
                this.isPhase5() && tag.getInt("ShenronDeathTimelineVersion") >= 4
                        ? ShenronDeathCinematic.END - 1 : DEATH_REWARD_FAILSAFE_TICK) : 0;
        // Version 2 inserted forty invisible ticks before XP. Keep already-paid
        // rewards and their progress when moving back to the disappearance tick.
        if (resumeDeathCinematic && tag.getInt("ShenronDeathTimelineVersion") == 2
                && this.deathCinematicTicks >= DEATH_CINEMATIC_DURATION)
            this.deathCinematicTicks = Math.max(DEATH_CINEMATIC_DURATION, this.deathCinematicTicks - 40);
        if (this.isPhase5() && tag.getInt("ShenronDeathTimelineVersion") < 4
                && (resumeDeathCinematic || resumeDeathCharging || resumeDeathLanding)) {
            this.deathCinematicTicks = resumeDeathCinematic
                    ? Math.min(ShenronDeathCinematic.END - 1, this.deathCinematicTicks < DEATH_CINEMATIC_DURATION
                        ? ShenronDeathCinematic.TREMBLE + this.deathCinematicTicks * 520 / DEATH_CINEMATIC_DURATION
                        : ShenronDeathCinematic.DISSOLVE + this.deathCinematicTicks - DEATH_CINEMATIC_DURATION)
                    : this.deathChargeTicks * ShenronDeathCinematic.TREMBLE / DEATH_CHARGE_DURATION;
            resumeDeathCinematic = true;
            resumeDeathCharging = resumeDeathLanding = false;
            this.entityData.set(DATA_DEATH_CINEMATIC, true);
            this.entityData.set(DATA_DEATH_CHARGING, false);
            this.entityData.set(DATA_DEATH_LANDING, false);
        }
        this.deathShockwaveTicks = resumeDeathCinematic
                ? Mth.clamp(tag.getInt("ShenronDeathShockwaveTicks"), 0,
                        DEATH_SHOCKWAVE_DURATION) : 0;
        // Save the actual XP total, not just an orb count: older versions
        // used different numbers and values of orbs for the same 10M prize.
        int rewardFormat = tag.getInt("ShenronDeathRewardFormat");
        int oldWaves = Mth.clamp(tag.getInt("ShenronDeathRewardWavesEmitted"),
                0, DEATH_REWARD_WAVES);
        int savedOrbs = tag.contains("ShenronDeathRewardOrbsEmitted")
                ? tag.getInt("ShenronDeathRewardOrbsEmitted")
                : oldWaves * (rewardFormat >= 4 ? DEATH_REWARD_ORBS_PER_WAVE
                        : rewardFormat == 3 ? 64 : rewardFormat == 2 ? 200 : 12);
        int totalNewOrbs = this.deathRewardWaves() * DEATH_REWARD_ORBS_PER_WAVE;
        int restoredOrbs;
        int alreadyPaid;
        if (rewardFormat >= 4) {
            int previousLimit = rewardFormat == 4 ? 800 : totalNewOrbs;
            int counted = Mth.clamp(savedOrbs, 0, previousLimit);
            alreadyPaid = tag.contains("ShenronDeathRewardExperiencePaid")
                    ? Mth.clamp(tag.getInt("ShenronDeathRewardExperiencePaid"),
                            0, DEATH_REWARD_EXPERIENCE)
                    : rewardFormat == 4 ? getDeathExperienceGranted(counted)
                    : counted / 2 * 62_500 + ((counted & 1) == 0 ? 0 : 30_500 + counted / 2);
            restoredOrbs = previousLimit == totalNewOrbs ? counted
                    : (int) ((long) alreadyPaid * totalNewOrbs / DEATH_REWARD_EXPERIENCE);
        } else {
            // Keep real XP already paid by old reward formats when migrating:
            // 3 = 3,200 distinct orbs, 2 = 10,000 orbs, 1 = 120 orbs.
            int oldCount = Mth.clamp(savedOrbs, 0,
                    rewardFormat == 3 ? 3_200 : rewardFormat == 2 ? 10_000 : 120);
            alreadyPaid = rewardFormat == 3
                    ? (tag.contains("ShenronDeathRewardExperiencePaid")
                        ? Mth.clamp(tag.getInt("ShenronDeathRewardExperiencePaid"),
                                0, DEATH_REWARD_EXPERIENCE)
                        : oldCount / 2 * 6_250
                            + ((oldCount & 1) != 0 ? 1_525 + oldCount / 2 : 0))
                    : rewardFormat == 2
                        ? oldCount / 2 * 2_000
                            + ((oldCount & 1) != 0
                                ? 900 + ((oldCount / 2) % 101) : 0)
                        : (int) ((long) oldCount * DEATH_REWARD_EXPERIENCE / 120L);
            restoredOrbs = (int) ((long) alreadyPaid * totalNewOrbs
                    / DEATH_REWARD_EXPERIENCE);
        }
        this.deathRewardExperienceGranted = resumeDeathCinematic ? alreadyPaid : 0;
        this.entityData.set(DATA_DEATH_EXPERIENCE_PAID, this.isPhase5() ? this.deathRewardExperienceGranted : 0);
        this.deathRewardOrbsEmitted = resumeDeathCinematic ? restoredOrbs : 0;
        this.deathRewardWavesEmitted =
                this.deathRewardOrbsEmitted / DEATH_REWARD_ORBS_PER_WAVE;
        this.entityData.set(DATA_DEATH_CINEMATIC_TICKS, this.deathCinematicTicks);
        this.deathLandingTicks = resumeDeathLanding
                ? Math.max(0, tag.getInt("ShenronDeathLandingTicks")) : 0;
        this.deathCinematicStartX = tag.contains("ShenronDeathStartX")
                ? tag.getDouble("ShenronDeathStartX") : this.getX();
        this.deathCinematicStartY = tag.contains("ShenronDeathStartY")
                ? tag.getDouble("ShenronDeathStartY") : this.getY();
        this.deathCinematicStartZ = tag.contains("ShenronDeathStartZ")
                ? tag.getDouble("ShenronDeathStartZ") : this.getZ();
        this.deathCinematicGroundY = tag.contains("ShenronDeathGroundY")
                ? tag.getDouble("ShenronDeathGroundY") : this.deathCinematicStartY;
        this.deathDeparture = tag.contains("ShenronDeathDepartureX")
                ? new Vec3(tag.getDouble("ShenronDeathDepartureX"), tag.getDouble("ShenronDeathDepartureY"),
                        tag.getDouble("ShenronDeathDepartureZ")) : null;
        this.deathDepartureYaw = tag.contains("ShenronDeathDepartureYaw")
                ? tag.getFloat("ShenronDeathDepartureYaw") : this.getYRot();
        this.deathRewardY = tag.contains("ShenronDeathRewardY") ? tag.getDouble("ShenronDeathRewardY") : Double.NaN;
        this.deathXpSocket = tag.contains("ShenronDeathXpY")
                ? new Vec3(tag.getDouble("ShenronDeathXpX"), tag.getDouble("ShenronDeathXpY"), tag.getDouble("ShenronDeathXpZ")) : null;
        this.pendingDeathSource = null;
        this.deathCleanupPending = resumeDeathCinematic || resumeDeathLanding || resumeDeathCharging;
        if (resumeDeathCinematic || resumeDeathLanding || resumeDeathCharging) {
            this.setHealthFromBossLogic(1.0F);
            this.setNoAi(true);
            this.noPhysics = resumeDeathCinematic || resumeDeathCharging;
            this.phase2FlightMovementLocked = false;
            this.getNavigation().stop();
            if (resumeDeathCinematic) {
                this.setPos(this.deathCinematicStartX,
                        this.getDeathSceneY(this.deathCinematicTicks),
                        this.deathCinematicStartZ);
            }
        }
        this.setNoGravity(this.isPhase4() || resumeAwakening || resumePhase3Awakening || resumePhase5Awakening
                || resumeDeathCinematic || resumeDeathCharging);
        // Restore locks only for active lifecycle states, never arbitrary saved flags.
        this.setInvulnerable(this.isPhase4() || resumeAwakening || resumePhase3Awakening || resumePhase5Awakening || resumeDeathCinematic
                || resumeDeathLanding || resumeDeathCharging || this.isPhase5Mirror());
        this.setInvisible(this.isPhase4() && !this.isPhaseFourSummoning());
        this.setNoAi(this.isPhase4() || resumePhase5Awakening || resumeDeathCinematic
                || resumeDeathLanding || resumeDeathCharging);
        this.noPhysics = this.isPhase4() || resumePhase5Awakening || resumeDeathCinematic || resumeDeathCharging;
        this.enforceMaximumHealth();
        this.lastAuthorizedHealth = this.getHealth();
        this.finalRageUsed = tag.getBoolean("ShenronFinalRageUsed");
        boolean resumeRage = tag.getBoolean("ShenronFinalRageActive") && this.isPhase5() && !this.isShadowClone()
                && !resumeDeathCinematic && !resumeDeathLanding && !resumeDeathCharging;
        this.entityData.set(DATA_FINAL_RAGE, resumeRage);
        // Store work completed, never an absolute deadline: unloaded time must not heal the boss.
        int savedRageTicks = tag.contains("ShenronFinalRageTicks")
                ? com.bich.shenron.combat.RealityRules.restoreRageTicks(tag.getInt("ShenronFinalRageTicks"),
                        tag.getInt("ShenronFinalRageDuration"))
                : Mth.clamp(Math.round(healthRatio * com.bich.shenron.combat.RealityRules.RAGE_TICKS),
                        0, com.bich.shenron.combat.RealityRules.RAGE_TICKS);
        this.entityData.set(DATA_FINAL_RAGE_TICKS, resumeRage ? savedRageTicks : 0);
        this.entityData.set(DATA_FINAL_RAGE_START, this.level().getGameTime() - savedRageTicks);
        this.finalRageLastWorldTick = this.level().getGameTime();
        if (resumeRage) {
            this.entityData.set(DATA_PHASE5_AWAKENING_TICKS, 0);
            this.entityData.set(DATA_PHASE3_AWAKENING, false);
            this.entityData.set(DATA_AWAKENING_TICKS, 0);
            this.noPhysics = false;
            this.finalRageUsed = true; this.dead = false; this.deathTime = 0;
            this.finalRageHealthWrite = true;
            try { this.setHealthFromBossLogic(com.bich.shenron.combat.RealityRules.rageHealth(
                    this.getConfiguredMaximumHealth(), savedRageTicks)); }
            finally { this.finalRageHealthWrite = false; }
            this.setNoAi(false); this.setInvulnerable(true);
            this.finalRageCleanupPending = true;
        }
        // Reconcile legacy saves that stored full HP during an unfinished ritual.
        syncAwakeningHealth();
        if(usesPhase5Tactics()){
            phase5Brain.reset();phase3AimPoint=null;phase2LastSeen=null;nextPhase2Sample=0;
            phase5Brain.restoreCooldowns(tickCount,tag.getInt("ShenronPhase5ComboDelay"),
                    tag.getInt("ShenronPhase5ControlDelay"),tag.getInt("ShenronPhase5SlashDelay"));
            phase5Brain.restoreDefense(tickCount,tag.getIntArray("ShenronPhase5DefenseDelay"));
            tacticalMemoryPhase=getCombatPhase();
        }
        if(isPhase1()){
            phase1Brain.reset();phase1Context=null;phase1LastSeen=null;phase1Aim=null;phase1AimLocked=false;
            phase1TurnTick=Integer.MIN_VALUE;
            phase1Brain.restoreCooldowns(tickCount,tag.getInt("ShenronPhase1PulseDelay"),
                    tag.getInt("ShenronPhase1StrikeDelay"),tag.getInt("ShenronPhase1TeleportDelay"));
            tacticalMemoryPhase=getCombatPhase();nextPhase1Sample=0;
        }
        if(usesPhase2Tactics()){
            phase2Brain.reset();phase2LastSeen=null;phase2CommittedAim=null;phase2ObservedTarget=null;nextPhase2Sample=0;
            phase2Brain.restoreCooldowns(tickCount,tag.getInt("ShenronPhase2ComboDelay"),
                    tag.getInt("ShenronPhase2ControlDelay"),tag.getInt("ShenronPhase2SlashDelay"));
            tacticalMemoryPhase=getCombatPhase();
        }
        if(usesPhase3Tactics()){
            phase3Brain.reset();phase3AimPoint=null;phase2LastSeen=null;nextPhase2Sample=0;
            if(!isShadowClone())ownedPhase3Clones.clear();
            phase3Brain.restoreCooldowns(tickCount,tag.getInt("ShenronPhase3ComboDelay"),
                    tag.getInt("ShenronPhase3ControlDelay"),tag.getInt("ShenronPhase3SlashDelay"));
            tacticalMemoryPhase=getCombatPhase();
        }
        this.healthIntegrityArmed = true;
        if (hasAwakeningGaze()) {
            entityData.set(DATA_AWAKENING_GAZE, tag.hasUUID("ShenronAwakeningGaze")
                    ? java.util.Optional.of(tag.getUUID("ShenronAwakeningGaze")) : java.util.Optional.empty());
            awakeningGazeBody = tag.contains("ShenronAwakeningGazeBody")
                    ? tag.getFloat("ShenronAwakeningGazeBody") : getYRot();
            if (!Float.isFinite(awakeningGazeBody)) awakeningGazeBody = getYRot();
            awakeningGazeHead = tag.contains("ShenronAwakeningGazeHead") ? tag.getFloat("ShenronAwakeningGazeHead") : getYHeadRot();
            awakeningGazePitch = tag.contains("ShenronAwakeningGazePitch") ? tag.getFloat("ShenronAwakeningGazePitch") : getXRot();
            if (!Float.isFinite(awakeningGazeHead)) awakeningGazeHead = awakeningGazeBody;
            if (!Float.isFinite(awakeningGazePitch)) awakeningGazePitch = 0;
            awakeningGazeInitialized = true; awakeningGazeWorldTick = Long.MIN_VALUE;
        } else clearAwakeningGaze();
        if (!level().isClientSide) restoration.load(tag);
    }
    @Override
    public void tick() {
        if (!level().isClientSide && isRestorationLocked()) {
            restoration.advance();
            restoration.pin();
        }
        if (punishmentActive() && level() instanceof ServerLevel arena) {
            int elapsed = punishmentTick();
            setNoAi(true);
            setNoGravity(true);
            setInvulnerable(true);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            super.tick();
            if (isPhaseFiveAwakening()) advanceCinematicTimeline();
            setPos(getRebirthAnchor());
            setDeltaMovement(Vec3.ZERO);
            com.bich.shenron.combat.HeavenlyPunishment.tick(arena, this, elapsed);
            boolean finished = elapsed + 1 >= com.bich.shenron.combat.HeavenlyPunishment.duration();
            entityData.set(PUNISHMENT_TICK, finished ? -2 : elapsed + 1);
            if (finished) entityData.set(PUNISHMENT_BEAMS,new CompoundTag());
            setInvulnerable(!finished);
            setNoAi(!finished);
            if (finished) ensurePhase2FlightNavigation();
            updateBossBar();
            updateShieldBossBar();
            return;
        }
        if (!level().isClientSide) {
            double grabAge = throatGrabAge(0);
            if (grabAge >= com.bich.shenron.combat.ThroatGrabPose.DURATION || grabAge >= 0
                    && (!isAlive() || isCombatSuppressed() || getCombatPhase() != throatGrabPhase)) {
                ejectPassengers();
                updateThroatGrabPose(-1);
            } else if (grabAge < 0 && isVehicle()) {
                // A chunk save can retain a mob passenger. A grab never resumes from disk.
                ejectPassengers();
            }
        }
        if (isCovenantSummoning()) {
            if (!level().isClientSide) {
                var core = com.bich.shenron.world.altar.AltarEncounter.anchor();
                if (position().distanceToSqr(core) > .00001) setPos(core);
                setDeltaMovement(Vec3.ZERO);
            }
            super.tick();
            return;
        }
        if(!level().isClientSide&&isShadowClone()&&!isPhase5Mirror()){
            long expiry=getPersistentData().getLong("ShenronPhase2ShadowExpiresAt");
            if(expiry<=0)getPersistentData().putLong("ShenronPhase2ShadowExpiresAt",
                    level().getGameTime()+ShenronTacticalRules.Phase2.SHADOW_LIFETIME);
            else if(level().getGameTime()>=expiry){dissipateShadowClone();return;}
        }
        if (!this.level().isClientSide && this.isPhase5Mirror()
                && (this.level().getGameTime() >= this.phase5MirrorExpiresAt
                    || this.phase5MirrorExpiresAt <= 0L)) {
            this.dissipateShadowClone();
            return;
        }
        // A lethal hit may have already primed vanilla's client death timer
        // before the synchronized 20-second cinematic flag arrives. Vanilla
        // normally removes a living entity after 20 death ticks (one second).
        // Keep the real Shenron entity alive and renderable until OUR final
        // cinematic cleanup, rather than leaving a server-only light show.
        if ((this.isDeathCharging() || this.isDeathCinematic() || this.isDeathLanding())
                && this.deathTime != 0) {
            this.deathTime = 0;
        }
        if (!this.level().isClientSide) {
            this.enforceMaximumHealth();
            if (this.isPhase4() || this.isPhaseFiveAwakening()) {
                // Enforce BEFORE vanilla goals/movement, not one tick afterwards.
                this.setNoAi(true);
                this.setNoGravity(true);
                this.noPhysics = true;
                this.setInvulnerable(true);
                this.setDeltaMovement(Vec3.ZERO);
                this.getNavigation().stop();
            }
            if (this.isDeathCharging()) {
                this.setNoAi(true);
                this.setNoGravity(true);
                this.noPhysics = true;
            } else if (this.isDeathCinematic()) {
                this.setNoAi(true);
                this.setNoGravity(true);
                this.noPhysics = true;
            } else if (this.isDeathLanding()) {
                this.setNoAi(true);
                this.setNoGravity(false);
                this.noPhysics = false;
            }
            if (this.phase2FlightMovementLocked) {
                this.getNavigation().stop();
                this.getMoveControl().setWantedPosition(
                        this.getX(), this.getY(), this.getZ(), 0.0D);
                this.setDeltaMovement(Vec3.ZERO);
            }
        }
        if (!this.level().isClientSide && !isRestorationLocked()) tickPhase123Tactics();
        double beforeVanillaY = this.getY();
        super.tick();

        if (!this.level().isClientSide) {
            // Dong cua so can thiep ben trong super.tick() truoc khi AI Boss chay.
            this.enforceCombatIntegrity();
            if (isRestorationLocked()) restoration.pin();
            com.bich.shenron.combat.ShenronOrbitalShields.tick(this);
            if (this.isFinalRage()) {
                if (this.finalRageCleanupPending) {
                    this.finalRageCleanupPending = false;
                    this.cancelSpecialsForFinalRage();
                }
            }
            if (this.isDeathCharging()) {
                this.tickDeathCharge();
                return;
            }
            if (this.isDeathLanding()) {
                this.tickDeathLanding(beforeVanillaY);
                return;
            }
            if (this.isDeathCinematic()) {
                this.tickDeathCinematic();
                return;
            }
        }

        if (!this.level().isClientSide && this.isAlive()) {
            boolean worldCombatStep = this.lastCombatWorldTick != this.level().getGameTime();
            if (worldCombatStep) this.lastCombatWorldTick = this.level().getGameTime();
            if (this.isShadowClone()) {
                if (this.shadowOwner == null
                        || !(this.level() instanceof ServerLevel currentLevel)
                        || !(currentLevel.getEntity(this.shadowOwner) instanceof ShenronBossEntity owner)
                        || !owner.isAlive()
                        || owner.isDeathCharging() || owner.isDeathLanding() || owner.isDeathCinematic()
                        || (owner.isShadowClone() && !owner.isPhase5Mirror())
                        || owner.getCombatPhase() != this.shadowOwnerPhase
                        || stalePhase3Formation(owner)
                        || (this.isPhase5Mirror() && (owner.isAwakening()
                            || owner.isDeathCharging() || owner.isDeathCinematic()
                            || owner.isDeathLanding()))) {
                    this.dissipateShadowClone();
                    return;
                }
            }
            if (this.isPhase4() && this.level() instanceof ServerLevel serverLevel) {
                if (worldCombatStep && this.aliveGrowthTicks < Long.MAX_VALUE) this.aliveGrowthTicks++;
                if (worldCombatStep && this.hpDamageLockTicks > 0 && this.phase5ShieldBrokenAt != this.level().getGameTime()) this.hpDamageLockTicks--;
                if (worldCombatStep && this.shieldDamageLockTicks > 0) this.shieldDamageLockTicks--;
                if(isPhaseFourSummoning())advanceCinematicTimeline();
                else tickPhaseFour(serverLevel);
                tickShieldRegeneration();
                updateBossMusicFlag();
                updateBossBar();
                updateShieldBossBar();
                return;
            }
            if (this.isPhaseFiveAwakening()) {
                advanceCinematicTimeline();
                updateBossMusicFlag();
                updateBossBar();
                updateShieldBossBar();
                return;
            }
            if (!isRestorationLocked() && this.isPhase5() && this.phase5PullTicks > 0
                    && this.level() instanceof ServerLevel level) {
                com.bich.shenron.combat.ShenronPhase5Ritual.pullPlayers(level, this);
                this.phase5PullTicks--;
            }
            // AI target goal co the doi ve player gan nhat: khoi phuc uu tien
            // cho ke tan cong cuoi cung sau moi tick AI tren server.
            if (!isRestorationLocked()) {
                this.tickSmartTargetAim();
                this.tickRelentlessPursuit();
                tickPhase2Flight();
            }

            // Dem tick tren server, khong tran so nguyen neu ton tai rat lau.
            if (worldCombatStep && this.aliveGrowthTicks < Long.MAX_VALUE) {
                this.aliveGrowthTicks++;
            }

            if (worldCombatStep && this.shieldHitFxCooldownTicks > 0) {
                this.shieldHitFxCooldownTicks--;
            }
            if (worldCombatStep && this.shieldDamageLockTicks > 0) this.shieldDamageLockTicks--;

            // Khoa HP trong 20 tick sau lan mat HP gan nhat; Shield khong bi khoa.
            if (worldCombatStep && this.hpDamageLockTicks > 0 && this.phase5ShieldBrokenAt != this.level().getGameTime()) {
                this.hpDamageLockTicks--;
            }

            // Neu NBT/thuoc/mod khac chen hieu ung xau, xoa ngay tren server.
            for (MobEffectInstance effect : List.copyOf(this.getActiveEffects())) {
                if (isNegativeEffect(effect)) {
                    this.removeEffect(effect.getEffect());
                }
            }
            this.clearFire();
            this.setAirSupply(this.getMaxAirSupply());
            this.fallDistance = 0.0F;
            if (this.specialHpProtectionTicks > 0) {
                this.specialHpProtectionTicks--;
            }
            if (this.ultimateCooldownTicks > 0) {
                this.ultimateCooldownTicks--;
            }
            if (this.phase1SpecialCooldownTicks > 0) {
                this.phase1SpecialCooldownTicks--;
            }
            for (int i = 0; i < this.phase2SkillCooldownTicks.length; i++) {
                if (this.phase2SkillCooldownTicks[i] > 0) {
                    this.phase2SkillCooldownTicks[i]--;
                }
            }
            if (this.phase2GlobalSkillCooldownTicks > 0) {
                this.phase2GlobalSkillCooldownTicks--;
            }
            if (this.phase2AntiCheeseCooldownTicks > 0) {
                this.phase2AntiCheeseCooldownTicks--;
            }
            this.phase1Projectiles.tick(this);
            this.silverAfterglow.tick(this);
            if (this.ultimateCastTicks > 0) {
                this.ultimateCastTicks--;
                if (this.ultimateCastTicks <= 0) {
                    this.entityData.set(DATA_ULTIMATE_CASTING, false);
                }
            }

            // Ngay 12: BẮT BUỘC gọi mỗi tick để chuyển Phase 1 -> Awakening.
            advanceCinematicTimeline();

            // Cập nhật nhạc chiến đấu
            updateBossMusicFlag();

            // Ngay 13: Chi hoat dong trong Phase 2.
            tickVoidRage();

            // Buff chien dau duoc cap theo phase, lam moi nhe moi 2 giay.
            tickBeneficialCombatEffects();

            // Ngay 14: Sau khi Shield = 0, 200 tick sau se nap lai.
            tickShieldRegeneration();

            // Ngay 17: FX phan biet Shield dang con va da vo.
            ShenronShieldEffects.tickAura(this);

            // Ngay 11: Cap nhat mau, HP, va trang thai.
            if (!this.isShadowClone()) updateBossBar();

            // Thanh Shield: cap nhat tien trinh va so giap moi tick.
            if (!this.isShadowClone()) updateShieldBossBar();
        }
    }

    @Override
    protected void tickDeath() {
        if (this.isFinalRage()) { this.deathTime = 0; return; }
        if (!this.isDeathCharging() && !this.isDeathCinematic() && !this.isDeathLanding()
                && this.getHealth() <= 0 && this.beginFinalRage(this.damageSources().genericKill())) return;
        if (this.isDeathCharging() || this.isDeathCinematic() || this.isDeathLanding()) {
            this.deathTime = 0;
            return;
        }
        super.tickDeath();
    }

    @Override
    protected void registerGoals() {

        // Boi khi o duoi nuoc
        this.goalSelector.addGoal(
                1, new FloatGoal(this) {
                    @Override
                    public boolean canUse() {
                        return ShenronBossEntity.this.isPhase1()
                                && !ShenronBossEntity.this.isBasicAttackMovementLocked()
                                && !ShenronBossEntity.this.isSpecialSkillCasting()
                                && !ShenronBossEntity.this.isUltimateCasting() && super.canUse();
                    }
                }
        );

        // Uu tien Ultimate; khong cat ngang skill P2 vi canStart... da khoa.
        this.goalSelector.addGoal(
                2, new ShenronUltimateGoal(this)
        );

        // Truy duoi va tan cong bang AI Shenron moi
        // Uu tien tuyet ky Phase 2
        this.goalSelector.addGoal(
                3,
                new ShenronPhase2CombatGoal(this)
        );

        // Combo cu la don danh thuong
        this.goalSelector.addGoal(
                4,
                new ShenronMeleeAttackGoal(this, 1.0D, true)
        );

        // Di chuyen ngau nhien
        this.goalSelector.addGoal(
                5, new WaterAvoidingRandomStrollGoal(this, 0.8D) {
                    @Override
                    public boolean canUse() {
                        return ShenronBossEntity.this.isPhase1() && super.canUse();
                    }

                    @Override
                    public boolean canContinueToUse() {
                        return ShenronBossEntity.this.isPhase1() && super.canContinueToUse();
                    }
                }
        );

        // Nhin nguoi choi
        this.goalSelector.addGoal(
                6, new LookAtPlayerGoal(this, Player.class, 32.0F)
        );

        this.goalSelector.addGoal(
                7, new RandomLookAroundGoal(this)
        );

        // Phan cong ke tan cong Boss
        this.targetSelector.addGoal(
                1, new HurtByTargetGoal(this)
        );

        // Tu dong tim nguoi choi
        this.targetSelector.addGoal(
                2, new NearestAttackableTargetGoal<>(
                        this, Player.class, false
                )
        );
    }

    // ==============================
    // GECKOLIB ANIMATION CONTROLLER
    // ==============================

    @Override
    public void registerControllers(
            AnimatableManager.ControllerRegistrar controllers
    ) {

        // Idle va Walk
        controllers.add(new AnimationController<>(
                this,
                "movement_controller",
                5,
                state -> {

                    // Idle/Walk khong duoc tranh bone voi animation bien hinh
                    if (this.isDeathCharging() || this.isDeathCinematic()
                            || this.hasCinematicPose() || this.isUltimateCasting()
                            || this.isSpecialSkillCasting() || this.isComboAttackActive()
                            || this.isAnnihilationCharging()
                            || com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(this)!=null) {
                        return PlayState.STOP;
                    }

                    if (this.isDeathLanding()) {
                        return state.setAndContinue(HOVER_ANIMATION);
                    }

                    if (this.isPhase2() && this.isAirborne()) {
                        return state.setAndContinue(
                                state.isMoving() ? FLY_ANIMATION : HOVER_ANIMATION);
                    }

                    return state.setAndContinue(
                            state.isMoving() ? WALK_ANIMATION : IDLE_ANIMATION);
                }
        ).setAnimationSpeedHandler(state -> this.isFinalRage()?(double)com.bich.shenron.combat.RealityRules.RAGE_PLAYBACK:1D));

        controllers.add(new AnimationController<>(
                this,
                "death_controller",
                0,
                state -> this.isDeathCinematic() && !this.isPhase5()
                        ? state.setAndContinue(DEATH_CINEMATIC_ANIMATION)
                        : PlayState.STOP
        ));

        controllers.add(new AnimationController<ShenronBossEntity>(this, "awakening_controller", 0, state -> {
            cinematicRenderPartial=state.getPartialTick();
            if(!hasCinematicPose())return PlayState.STOP;
            return state.setAndContinue(isPhaseFiveAwakening()
                    ? RawAnimation.begin().thenPlayAndHold("animation.shenron.phase5_awaken")
                    : isPhase3Awakening()?PHASE3_AWAKENING_ANIMATION:isPhaseFourSummoning()?
                        RawAnimation.begin().thenPlayAndHold("animation.shenron.phase4_summon"):AWAKENING_ANIMATION);
        }) {
            @Override protected double adjustTick(double tick){
                double local=super.adjustTick(tick);
                return getAnimationState()==State.RUNNING
                        ? isSilverAwakening()?com.bich.shenron.combat.SilverAwakeningRules.sourceTick(
                            getCinematicTicks((float)cinematicRenderPartial))
                            :getCinematicTicks((float)cinematicRenderPartial) : local;
            }
        });

        // Cac ky nang tan cong
        controllers.add(new AnimationController<ShenronBossEntity>(
                        this,
                        "attack_controller",
                        2,
                        state -> state.getAnimatable().entityData.get(DATA_ABSOLUTE_COMMAND_START) >= 0
                                ? state.setAndContinue(ABSOLUTE_COMMAND_ANIMATION) : PlayState.STOP
                ) {
                    private float partial;

                    @Override
                    public void process(software.bernie.geckolib.model.GeoModel<ShenronBossEntity> model,
                                        software.bernie.geckolib.animation.AnimationState<ShenronBossEntity> state,
                                        java.util.Map<String, software.bernie.geckolib.cache.object.GeoBone> bones,
                                        java.util.Map<String, software.bernie.geckolib.animation.state.BoneSnapshot> snapshots,
                                        double seekTime, boolean crashOnMissingBone) {
                        partial = (float) state.getPartialTick();
                        super.process(model, state, bones, snapshots, seekTime, crashOnMissingBone);
                    }

                    @Override protected double adjustTick(double tick) {
                        double local = super.adjustTick(tick);
                        if (getAnimationState() == State.RUNNING && socketCast().ordinal() != 0)
                            return socketCastAge(partial);
                        long start = entityData.get(DATA_ABSOLUTE_COMMAND_START);
                        if (start >= 0 && getAnimationState() == State.RUNNING)
                            return Math.clamp(level().getGameTime() - start + cinematicRenderPartial, 0,
                                    com.bich.shenron.combat.AbsoluteCommandRules.CAST_TICKS);
                        return local;
                    }
                }
                        .triggerableAnim(
                                "basic_attack",
                                ATTACK_ANIMATION
                        )
                        .triggerableAnim(
                                "abyss_strike",
                                ABYSS_STRIKE_ANIMATION
                        )
                        .triggerableAnim(
                                "void_pulse",
                                VOID_PULSE_ANIMATION
                        )
                        .triggerableAnim(
                                "void_teleport", VOID_TELEPORT_ANIMATION)
                        .triggerableAnim(
                                "abyss_nova", ABYSS_NOVA_ANIMATION)
                        .triggerableAnim(
                                "void_grasp", VOID_GRASP_ANIMATION)
                        .triggerableAnim(
                                "random_teleport", VOID_GRASP_ANIMATION)
                        .triggerableAnim(
                                "dark_meteor", DARK_METEOR_ANIMATION)
                        .triggerableAnim(
                                "void_rage", VOID_RAGE_ANIMATION)
                        .triggerableAnim(
                                "counter_burst", COUNTER_BURST_ANIMATION)
                        .triggerableAnim(
                                "void_annihilation", VOID_ANNIHILATION_ANIMATION)
                        .triggerableAnim(
                                "sky_lasers", SKY_LASERS_ANIMATION)
                        .triggerableAnim(
                                "meteor_shower", RawAnimation.begin().thenPlay("animation.shenron.meteor_shower"))
                        .triggerableAnim(
                                "thunderstorm", RawAnimation.begin().thenPlay("animation.shenron.thunderstorm"))
                        .triggerableAnim(
                                "shadow_clones", SHADOW_CLONES_ANIMATION)
                        .triggerableAnim("lindver_shadow", RawAnimation.begin().thenPlay("animation.shenron.lindver_shadow"))
                        .triggerableAnim("lindver_shadow_ultimate", RawAnimation.begin().thenPlay("animation.shenron.lindver_shadow_ultimate"))
                        .triggerableAnim("giant_shadow", RawAnimation.begin().thenPlay("animation.shenron.giant_shadow"))
                        .triggerableAnim("phase5_mirror", RawAnimation.begin().thenPlay("animation.shenron.phase5_mirror"))
                        .triggerableAnim("warden_summon", RawAnimation.begin().thenPlay("animation.shenron.warden_summon"))
                        .triggerableAnim(
                                "giant_sword", GIANT_SWORD_ANIMATION)
                        .triggerableAnim(
                                "area_curse", AREA_CURSE_ANIMATION)
                        .triggerableAnim(
                                "throat_grab", THROAT_GRAB_ANIMATION)
                        .triggerableAnim(
                                "inherited_heal", INHERITED_HEAL_ANIMATION)
                        .triggerableAnim(
                                "shield_restoration", INHERITED_HEAL_ANIMATION)
                        .triggerableAnim(
                                "phase3_clones", PHASE3_CLONES_ANIMATION)
                        .triggerableAnim(
                                "tornado_field", TORNADO_FIELD_ANIMATION)
                        .triggerableAnim(
                                "black_hole", BLACK_HOLE_ANIMATION)
                        .triggerableAnim(
                                "air_slash_barrage", AIR_SLASH_BARRAGE_ANIMATION)
                        .triggerableAnim(
                                "giant_arrow", GIANT_ARROW_ANIMATION)
                        .triggerableAnim(
                                "radial_slash", RADIAL_SLASH_ANIMATION)
                        .triggerableAnim(
                                "reflect_shield", REFLECT_SHIELD_ANIMATION)
                        .triggerableAnim(
                                "orbital_shields", RawAnimation.begin().thenPlay("animation.shenron.orbital_shields"))
                        .triggerableAnim(
                                "temporal_domain", RawAnimation.begin().thenPlay("animation.shenron.temporal_domain"))
                        .triggerableAnim(
                                "reality_inversion", RawAnimation.begin().thenPlay("animation.shenron.reality_inversion"))
                        .triggerableAnim(
                                "abyss_vortex", RawAnimation.begin().thenPlay("animation.shenron.abyss_vortex"))
                        .triggerableAnim(
                                "celestial_annihilation", RawAnimation.begin().thenPlay("animation.shenron.celestial_annihilation"))
                        .triggerableAnim("abyss_scythe",RawAnimation.begin().thenPlay("animation.shenron.abyss_scythe"))
                        .triggerableAnim(
                                "phase3_beam", PHASE3_BEAM_ANIMATION)
                        .triggerableAnim(
                                "absorption_punish", ABSORPTION_PUNISH_ANIMATION)
                        .triggerableAnim(
                                "void_orb", VOID_ORB_ANIMATION)
                        .triggerableAnim("injury_punch", RawAnimation.begin().thenPlay("animation.shenron.injury_punch"))
                        .triggerableAnim("absolute_annihilation", RawAnimation.begin()
                                .thenPlayAndHold("animation.shenron.absolute_annihilation"))
                        .setAnimationSpeedHandler(state -> (double)this.getCombatPlaybackRate())
        );
    }
    private boolean voidRageActive = false;
    public boolean isVoidRage() {
        return this.isFinalRage() || this.voidRageActive;
    }
    private void tickVoidRage() {

        if (this.level().isClientSide || !this.isPhase2() || this.isShadowClone() || this.isFinalRage() || this.isAwakening()) {
            return;
        }

        float healthRatio = this.getHealth() / this.getMaxHealth();

        if (!voidRageActive && healthRatio <= 0.15F) {

            voidRageActive = true;

            this.triggerAnim(
                    "attack_controller",
                    "void_rage"
            );

            this.level().playSound(
                    null,
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    SoundEvents.WITHER_SPAWN,
                    SoundSource.HOSTILE,
                    1.5F,
                    0.6F
            );
        }

    }

    // Hieu ung co loi theo cap chien dau. Khong hien particle/icon de giu hinh
    // anh Void Armor sach va tranh che model; cac cap duoc gioi han de vua suc.
    private void tickBeneficialCombatEffects() {
        if (this.isAwakening() || this.tickCount % 40 != 0) {
            return;
        }

        // Khang moi truong phu hop voi mot Void boss.
        addHiddenCombatEffect(MobEffects.FIRE_RESISTANCE, 0);
        addHiddenCombatEffect(MobEffects.WATER_BREATHING, 0);

        // No hidden Speed/Strength/Resistance/Regeneration buffs: those would
        // distort the exact +5%, +20%, passive-1 and passive-2 formulas.
    }

    private void addHiddenCombatEffect(
            net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
            int amplifier
    ) {
        this.addEffect(new MobEffectInstance(
                effect,
                120,
                amplifier,
                false,
                false,
                false
        ));
    }
    private void performVoidSlash() {
        LivingEntity target = this.basicAttackTarget;
        if (!isValidCombatTarget(target)) return;
        float yaw = getYRot();
        Vec3 origin = com.bich.shenron.combat.CastingSockets.shenron(this, "attack",
                BASIC_RELEASE_TICK, com.bich.shenron.combat.CastingSockets.Socket.FIST_R).point();
        Vec3 toward = target.position().subtract(position());
        Vec3 facing = Vec3.directionFromRotation(0, yaw);
        boolean tactical = isPhase1() || usesTacticalController();
        double minimumDot = tactical
                ? toward.horizontalDistance() * Math.cos(Math.toRadians(ShenronPhase1TacticalRules.SLASH_HALF_ANGLE))
                : 0.0D;
        boolean inReach = isWithinMeleeAttackRange(target);
        boolean visible = hasLineOfSight(target);
        if (usesPhase123Tactics()) combatMemory.resolveMelee(target.getUUID(), tickCount,
                !inReach || !visible || (tactical && phase1AngleTo(target) > ShenronPhase1TacticalRules.SLASH_HALF_ANGLE));

        Vec3 contact = null;
        boolean finisher = currentAttackIsFinisher;
        boolean rageFinisher = finisher && isVoidRage();
        if (inReach && visible && (!finisher || distanceTo(target) <= 5.5D)
                && toward.x * facing.x + toward.z * facing.z >= minimumDot) {
            var bounds = target.getBoundingBox();
            Vec3 surface = bounds.clip(origin, bounds.getCenter()).orElse(bounds.getCenter());
            if (level().clip(new net.minecraft.world.level.ClipContext(origin, surface,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, this)).getType()
                    == net.minecraft.world.phys.HitResult.Type.MISS && ShenronCombatDamage.hitVoidStrike(this, target)) {
                contact = surface;
                if (finisher) {
                    markSilverAfterglow(target, 48, rageFinisher ? 1.05F : .8F);
                    applyComboFinisherControl(target, rageFinisher, false);
                } else {
                    triggerWhiteImpact(target, 1.0D, false);
                    markSilverAfterglow(target, 36, 0.6F);
                }
            }
        }
        com.bich.shenron.combat.CastingDebug.trace(this, origin, contact, 0);
        VoidStrikePacket.send(this, origin, yaw, contact);
    }

    /** One shared launcher keeps Phase 1 and inherited Phase 2 slash visuals/damage identical. */
    private int launchAbyssStrikeVolley(LivingEntity target) {
        if ((this.isPhase1() || this.isPhase2()) && target != null && target.isAlive()) {
            // The same projectile system owns 1-6 slashes, movement, impacts and mixed damage.
            return this.phase1Projectiles.launchSlashVolley(
                    this, target, 1 + this.getRandom().nextInt(6));
        }
        return 0;
    }

    public float inheritedSlashYaw(Vec3 aim) {
        Vec3 offset = aim.subtract(position());
        return offset.horizontalDistanceSqr() > 1e-6
                ? (float) Math.toDegrees(Math.atan2(-offset.x, offset.z)) : getYRot();
    }

    /** Phase 2 uses the target locked by its skill goal, not a newly acquired target. */
    public boolean castInheritedPhase2Slash(LivingEntity target) {
        return this.isPhase2()&&launchAbyssStrikeVolley(target)>0;
    }

    public void castInheritedPhase2Heal() {
        if (canCastInheritedPhase2Heal()) restoration.begin(false);
    }

    public boolean canCastInheritedPhase2Heal() {
        LivingEntity target = getTarget();
        return isPhase2() && canStartRestoration() && isValidCombatTarget(target)
                && distanceTo(target) >= ShenronTacticalRules.Phase2.SAFE_HEAL_RANGE
                && !ShenronStunHandler.isStunned(target);
    }

    private boolean canStartRestoration() {
        return getHealth() < getMaxHealth() && restoration.available();
    }

    // Hieu ung va cham trang dung chung cho tat ca ky nang
    private void triggerWhiteImpact(
            LivingEntity target,
            double knockbackStrength
    ) {
        triggerWhiteImpact(target, knockbackStrength, true);
    }

    private void triggerWhiteImpact(
            LivingEntity target,
            double knockbackStrength,
            boolean spawnOldImpactParticles
    ) {

        if (spawnOldImpactParticles && this.level() instanceof ServerLevel serverLevel) {

            double effectY = target.getY()
                    + target.getBbHeight() * 0.5D;

            serverLevel.sendParticles(
                    ParticleTypes.CLOUD,
                    target.getX(),
                    effectY,
                    target.getZ(),
                    24,
                    0.55D,
                    0.65D,
                    0.55D,
                    0.08D
            );

            serverLevel.sendParticles(
                    ParticleTypes.POOF,
                    target.getX(),
                    effectY,
                    target.getZ(),
                    12,
                    0.35D,
                    0.45D,
                    0.35D,
                    0.05D
            );
        }

        // Day muc tieu ra xa Shenron nhu hieu ung cu
        double knockbackX = this.getX() - target.getX();
        double knockbackZ = this.getZ() - target.getZ();

        if (knockbackX * knockbackX
                + knockbackZ * knockbackZ > 0.0001D) {

            target.knockback(
                    knockbackStrength,
                    knockbackX,
                    knockbackZ
            );
        }
    }

    private void updateBossBar() {
        float maxHealth = this.getMaxHealth();
        if (maxHealth <= 0.0F) {
            return;
        }

        // Tinh phan tram mau
        float healthRatio = this.getDisplayedBossHealth() / maxHealth;

        // Gioi han gia tri trong khoang 0 den 1
        healthRatio = Mth.clamp(
                healthRatio,
                0.0F,
                1.0F
        );

        // Cap nhat do dai thanh mau
        this.bossEvent.setProgress(healthRatio);

        // Thanh HP chi hien thi duy nhat ten Boss.
        Component newTitle = Component.translatable("boss.shenronvoid.name", this.isPhase4() ? "Lindver" : "Shenron");

        if (!this.bossEvent.getName().equals(newTitle)) {
            this.bossEvent.setName(newTitle);
        }

        // Preserve vanilla bar styles. The combined HUD reads phase from its snapshot.
        this.bossEvent.setOverlay(this.isPhase4()
                ? BossEvent.BossBarOverlay.NOTCHED_12
                : (this.isPhase5() ? BossEvent.BossBarOverlay.NOTCHED_10
                : (this.isPhase3() ? BossEvent.BossBarOverlay.NOTCHED_20
                : BossEvent.BossBarOverlay.PROGRESS)));
        this.bossEvent.setVisible(!this.isPhase4() || this.isPhaseFourSummoning());

        // Phase 3 is a stable rage color; the animated HUD supplies the pulse.
        if (this.isPhase4()) {
            this.bossEvent.setColor(BossEvent.BossBarColor.WHITE);
        } else if (this.isPhase3()) {
            this.bossEvent.setColor(BossEvent.BossBarColor.RED);
        } else if (this.isAwakening() || this.isVoidRage()) {

            this.bossEvent.setColor(
                    BossEvent.BossBarColor.RED
            );

        } else if (this.isPhase2()) {

            this.bossEvent.setColor(
                    BossEvent.BossBarColor.PINK
            );

        } else {

            this.bossEvent.setColor(
                    BossEvent.BossBarColor.PURPLE
            );
        }
    }

    private void updateShieldBossBar() {
        this.shieldBossEvent.setVisible(!this.isPhase4() || this.isPhaseFourSummoning());
        // Shield da dong bo qua DATA_SHIELD; Boss Bar chi hien thi.
        float shieldRatio = Mth.clamp(this.getShieldRatio(), 0.0F, 1.0F);
        this.shieldBossEvent.setProgress(shieldRatio);

        // Dong bo tong trang cua Void Armor o ca trang thai con/vo giap.
        this.shieldBossEvent.setColor(BossEvent.BossBarColor.WHITE);
        syncHud(null);
    }
    /**
     * Finisher thay the impact cua don cuoi, khong cong them sau don thuong.
     * Nho vay moi animation chi tao dung mot lan hurt() va khong double damage.
     */
    private void performComboFinisher() {
        LivingEntity target = this.basicAttackTarget;

        if (!isValidCombatTarget(target)
                || this.distanceTo(target) > 5.5D
                || !this.getSensing().hasLineOfSight(target)) {
            return;
        }

        boolean rageFinisher = this.isVoidRage();
        boolean hitSuccess = ShenronCombatDamage.hit(
                this,
                target,
                ShenronCombatDamage.Kind.VOID_MAGIC,
                rageFinisher ? 1.15F : 0.90F
        );

        if (!hitSuccess) {
            return;
        }

        markSilverAfterglow(target, 48, rageFinisher ? 1.05F : 0.8F);

        if (this.level() instanceof ServerLevel serverLevel) {
            double effectY = target.getY() + target.getBbHeight() * 0.5D;
            serverLevel.sendParticles(
                    ParticleTypes.END_ROD,
                    target.getX(), effectY, target.getZ(),
                    rageFinisher ? 75 : 50,
                    0.8D, 0.9D, 0.8D,
                    0.12D
            );
            serverLevel.sendParticles(
                    ParticleTypes.EXPLOSION,
                    target.getX(), effectY, target.getZ(),
                    rageFinisher ? 4 : 2,
                    0.35D, 0.45D, 0.35D,
                    0.02D
            );
            serverLevel.playSound(
                    null,
                    target.getX(), target.getY(), target.getZ(),
                    SoundEvents.GENERIC_EXPLODE,
                    SoundSource.HOSTILE,
                    rageFinisher ? 1.4F : 1.0F,
                    rageFinisher ? 0.55F : 0.8F
            );
        }

        applyComboFinisherControl(target, rageFinisher, true);
    }

    private void applyComboFinisherControl(LivingEntity target, boolean rageFinisher, boolean legacyParticles) {
        AltarEffects.apply(this, target, new MobEffectInstance(
                MobEffects.MOVEMENT_SLOWDOWN,
                rageFinisher ? 60 : 40,
                rageFinisher ? 1 : 0,
                false,
                true
        ));

        if (rageFinisher) {
            Vec3 velocity = target.getDeltaMovement();
            target.setDeltaMovement(
                    velocity.x * 0.25D,
                    Math.max(1.05D, velocity.y),
                    velocity.z * 0.25D
            );
            if (target instanceof Player player) {
                player.hurtMarked = true;
            }
        } else {
            triggerWhiteImpact(target, 2.2D, legacyParticles);
        }
    }

    // ==============================
    // ANIMATION CACHE
    // ==============================

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animationCache;
    }

    /** Stop every attack once; the Sovereign farewell never locks the camera. */
    private void prepareDeathSequence(DamageSource source) {
        if (source.getEntity() instanceof Player player) this.deathKiller = player.getUUID();
        Player witness = source.getEntity() instanceof Player p ? p
                : this.getTarget() instanceof Player p ? p : null;
        if (witness != null && witness.isAlive() && !witness.isSpectator()) deathWitness = witness.getUUID();
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(this);
        com.bich.shenron.combat.ShenronAbsoluteCommand.abort(this);
        com.bich.shenron.combat.RealityInversion.abort(this);
        com.bich.shenron.combat.CelestialAnnihilation.abort(this);
        com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.cancelAll(this);
        com.bich.shenron.temporal.TemporalDomain.abort(this);
        this.setTemporalEndTick(this.level().getGameTime());
        com.bich.shenron.combat.ShenronPhase5MeteorShower.cancel(this);
        com.bich.shenron.combat.ShenronScythe.stop(this);
        this.pendingDeathSource = source;
        this.entityData.set(DATA_BOSS_MUSIC_ACTIVE, false);
        this.entityData.set(DATA_SHIELD, 0.0F);
        this.setHealthFromBossLogic(1.0F);
        if (this.level() instanceof ServerLevel level) UnknownRealmMusic.start(level, this);
        this.setInvulnerable(true);
        this.setInvisible(false);
        this.setNoAi(true);
        this.getNavigation().stop();
        // GeckoLib-triggered skills outlive AI goals unless explicitly stopped.
        // Phase 5 is posed after every controller from its synchronized death timeline.
        this.stopTriggeredAnim("attack_controller", null);
        this.setTargetFromBossLogic(null);
        this.clearRelentlessPursuitTarget();
        this.cancelComboAttack();
        this.phase1Projectiles.clear(this);
        this.phase2SkillCasting = false;
        this.phase2FlightMovementLocked = false;
        this.ultimateCastTicks = 0;
        this.entityData.set(DATA_ULTIMATE_CASTING, false);
        ShenronPhase3SkillSystem.clearForBoss(this);
        this.dismissOwnedCombatSummons(true);
        this.bossEvent.setProgress(0.0F);
        this.shieldBossEvent.setProgress(0.0F);
    }

    /** Remove only entities owned by this boss when combat can no longer continue. */
    private void dismissOwnedCombatSummons() {
        dismissOwnedCombatSummons(false);
    }

    private void dismissOwnedCombatSummons(boolean death) {
        if (!(this.level() instanceof ServerLevel level)) return;
        java.util.List<Entity> owned = new java.util.ArrayList<>();
        Iterable<Entity> candidates = level.getAllEntities();
        if (death) {
            Vec3 entry = deathDeparture == null ? this.position() : deathDeparture;
            var area = new net.minecraft.world.phys.AABB(entry, this.position()).inflate(192, 160, 192);
            candidates = level.getEntities(this, area, entity -> !entity.isRemoved());
        }
        for (Entity entity : candidates) {
            if (entity == this) continue;
            boolean ours = entity instanceof ShenronBossEntity copy
                    && copy.isShadowClone() && this.getUUID().equals(copy.getShadowOwnerUUID());
            ours |= entity instanceof LindverEntity shade
                    && com.bich.shenron.combat.ShenronPhase5LindverShadow.belongsTo(shade, this);
            ours |= entity instanceof ShenronGiantSwordEntity sword && sword.getCasterId() == this.getId();
            ours |= entity instanceof ShenronGiantShadowEntity giant && giant.isOwnedBy(this);
            ours |= entity instanceof ShenronAbyssVortexEntity vortex && this.getUUID().equals(vortex.ownerUUID());
            ours |= entity instanceof net.minecraft.world.entity.projectile.Projectile shot
                    && shot.getOwner() != null && this.getUUID().equals(shot.getOwner().getUUID());
            ours |= entity.getPersistentData().hasUUID("ShenronWardenOwner")
                    && this.getUUID().equals(entity.getPersistentData().getUUID("ShenronWardenOwner"));
            if (ours) owned.add(entity);
        }
        for (Entity entity : owned) {
            if (entity instanceof ShenronBossEntity copy) copy.dissipateShadowClone();
            else if (entity instanceof LindverEntity shade) {
                if (shade.isPhaseFiveUltimateShadow())
                    com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.dissolve(level, shade);
                else com.bich.shenron.combat.ShenronPhase5LindverShadow.dissolve(level, shade);
            } else entity.discard();
        }
    }

    /** Fatal hit -> land if airborne -> charge -> full twenty-second death animation. */
    private void beginDeathSequence(DamageSource source) {
        if (this.level().isClientSide || this.isShadowClone() || this.isPhase5Mirror() || this.isFinalRage()
                || this.isDeathCharging() || this.isDeathCinematic() || this.isDeathLanding()) return;
        prepareDeathSequence(source);
        if (this.isPhase5()) {
            this.setYRot(this.yBodyRot);
            this.setAirborne(false);
            if (this.level() instanceof ServerLevel level && AltarEncounter.ownsEncounter(this)) {
                Vec3 altar = AltarEncounter.anchor();
                this.deathDeparture = this.position();
                this.deathDepartureYaw = this.getYRot();
                this.setDeltaMovement(Vec3.ZERO);
                this.setNoGravity(true);
                this.noPhysics = true;
                level.getChunkAt(BlockPos.containing(altar));
                Player witness = this.deathWitness == null ? null : level.getPlayerByUUID(this.deathWitness);
                if (witness != null && witness.isAlive() && witness.distanceToSqr(altar) > .01) {
                    Vec3 direction = witness.position().subtract(altar);
                    this.setYRot((float) (Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90));
                }
                this.setXRot(0);
                this.setYBodyRot(this.getYRot());
                this.setYHeadRot(this.getYRot());
                super.teleportTo(altar.x, altar.y, altar.z);
                this.setOldPosAndRot();
            }
            startDeathCinematic();
            if (this.level() instanceof ServerLevel level) UnknownRealmMusic.updateLocalDeath(level, this);
        } else if (hasDeathGroundSupport()) startDeathCharge();
        else {
            this.deathLandingTicks = 0;
            this.entityData.set(DATA_DEATH_LANDING, true);
            this.setAirborne(false);
            this.setNoGravity(false);
            this.noPhysics = false;
            this.fallDistance = 0;
            this.setDeltaMovement(0, -.12, 0);
        }
    }

    private boolean hasDeathGroundSupport() {
        // onGround can still describe the last flight frame. Test real collision
        // beneath the feet, including slabs/cave floors, not another living entity.
        AABB box = this.getBoundingBox();
        AABB feet = new AABB(box.minX + .01, box.minY - .04, box.minZ + .01,
                box.maxX - .01, box.minY + .001, box.maxZ - .01);
        return this.level().getBlockCollisions(this, feet).iterator().hasNext();
    }

    private void startDeathCharge() {
        this.entityData.set(DATA_DEATH_LANDING, false);
        this.deathChargeTicks = 0;
        this.deathShockwaveTicks = 0;
        // Entity Rotation is persisted; body yaw itself is not. Align them so
        // reloading a supported death pose cannot rotate the feet to an old aim.
        this.setYRot(this.yBodyRot);
        this.entityData.set(DATA_DEATH_CHARGING, true);
        this.entityData.set(DATA_DEATH_CHARGE_TICKS, 0);
        this.setNoAi(true);
        this.setNoGravity(true);
        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level() instanceof ServerLevel level) {
            ShenronDeathCinematic.startCharge(level, this, DEATH_CHARGE_DURATION);
        }
    }

    /** Server owns this timer: clear the charge flag before detonating once. */
    private void tickDeathCharge() {
        if (!(this.level() instanceof ServerLevel level)) return;
        this.getNavigation().stop();
        this.setDeltaMovement(Vec3.ZERO);
        this.updateDeathGaze(this.deathChargeTicks >= 100 && this.deathChargeTicks < 160);
        this.deathChargeTicks = Math.min(DEATH_CHARGE_DURATION, this.deathChargeTicks + 1);
        this.entityData.set(DATA_DEATH_CHARGE_TICKS, this.deathChargeTicks);
        ShenronDeathCinematic.tickCharge(level, this, this.deathChargeTicks,
                DEATH_CHARGE_DURATION);
        if (this.deathChargeTicks == DEATH_CHARGE_DURATION) {
            this.entityData.set(DATA_DEATH_CHARGING, false);
            ShenronDeathCinematic.detonate(level, this, DEATH_SHOCKWAVE_DURATION);
            startDeathCinematic();
        }
    }

    private void tickDeathLanding(double beforeVanillaY) {
        if (!(this.level() instanceof ServerLevel level)) return;
        this.deathLandingTicks++;
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.setNoGravity(false);
        this.noPhysics = false;
        this.fallDistance = 0.0F;
        if (hasDeathGroundSupport()) {
            this.setDeltaMovement(Vec3.ZERO);
            level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.16D,
                    this.getZ(), 42, 1.2D, 0.08D, 1.2D, 0.085D);
            level.playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.35F, 0.65F);
            startDeathCharge();
        } else {
            Vec3 velocity = this.getDeltaMovement();
            boolean stalled = Math.abs(this.getY() - beforeVanillaY) < 1.0E-6D;
            this.setDeltaMovement(0.0D, Math.max(-1.5D,
                    Math.min(-0.12D, stalled ? -.12D - .08D * this.deathLandingTicks : velocity.y)), 0.0D);
            // NoAI can skip LivingEntity.travel entirely. Supply exactly one
            // collision-resolved movement only when vanilla did not move us.
            if (stalled) this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
            // Never teleport to a heightmap surface (which may be a roof above
            // this corpse), or disappear while still falling toward real ground.
            // Only a fall out of a genuinely empty world needs a terminal fallback.
            if (this.getY() < level.getMinBuildHeight() - 16) startDeathCharge();
        }
    }

    private void startDeathCinematic() {
        if (this.level().isClientSide || this.isDeathCinematic()) return;
        this.entityData.set(DATA_DEATH_CHARGING, false);
        this.deathCinematicTicks = 0;
        this.deathRewardWavesEmitted = 0;
        this.deathRewardOrbsEmitted = 0;
        this.deathRewardExperienceGranted = 0;
        this.deathXpSocket = null;
        this.entityData.set(DATA_DEATH_EXPERIENCE_PAID, 0);
        this.deathCinematicStartX = this.getX();
        this.deathCinematicStartY = this.getY();
        this.deathCinematicStartZ = this.getZ();
        // The old 64-block ground search could drop a flying boss dozens of
        // blocks out of camera view as soon as the cinematic began. Keep the
        // corpse near the actual killing blow; settle onto the floor only
        // when that floor is already directly beneath its feet.
        double nearbyFloor = this.findDeathGroundY();
        this.deathCinematicGroundY = this.deathDeparture == null
                && this.deathCinematicStartY - nearbyFloor <= (this.isPhase5() ? 36 : 1.5)
                ? Math.min(this.deathCinematicStartY, nearbyFloor) : this.deathCinematicStartY;
        this.deathRewardY = this.isPhase5() ? this.deathDeparture == null
                ? this.findDeathGroundY(Math.max(64, Mth.floor(this.getY()) - this.level().getMinBuildHeight() + 2))
                : this.deathCinematicGroundY : Double.NaN;
        this.entityData.set(DATA_DEATH_LANDING, false);
        this.entityData.set(DATA_DEATH_CINEMATIC, true);
        this.entityData.set(DATA_DEATH_CINEMATIC_TICKS, 0);
        this.setInvulnerable(true);
        this.setNoAi(true);
        this.setNoGravity(true);
        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);

        this.bossEvent.setProgress(0.0F);
        this.shieldBossEvent.setProgress(0.0F);
        this.bossEvent.setVisible(true);
        this.shieldBossEvent.setVisible(true);
        syncHud(null);
    }

    private void tickDeathCinematic() {
        if (!(this.level() instanceof ServerLevel level)) return;
        if (deathCleanupPending) {
            deathCleanupPending = false;
            this.dismissOwnedCombatSummons(true);
        }
        if (this.isLastCovenant()) {
            if (!UnknownRealmMusic.latched(level, this.getUUID())) UnknownRealmMusic.start(level, this);
            int tick = ++this.deathCinematicTicks;
            this.entityData.set(DATA_DEATH_CINEMATIC_TICKS, tick);
            syncHud(null);
            this.getNavigation().stop();
            this.setTargetFromBossLogic(null);
            this.setDeltaMovement(Vec3.ZERO);
            this.setPos(this.deathCinematicStartX, this.getDeathSceneY(tick), this.deathCinematicStartZ);
            if (tick >= ShenronDeathCinematic.FAREWELL && tick < ShenronDeathCinematic.SILENCE)
                this.updateDeathGaze(true);
            if (tick >= ShenronDeathCinematic.DISSOLVE) {
                this.bossEvent.setVisible(false);
                this.shieldBossEvent.setVisible(false);
                if (tick < ShenronDeathCinematic.END) this.tickDeathExperienceWaves(level);
            }
            if (tick >= ShenronDeathCinematic.END) {
                while (this.deathRewardWavesEmitted < ShenronDeathCinematic.XP_WAVES) {
                    int wave = this.deathRewardWavesEmitted;
                    this.tickDeathExperienceWaves(level);
                    if (wave == this.deathRewardWavesEmitted) break;
                }
                int remaining = DEATH_REWARD_EXPERIENCE - this.deathRewardExperienceGranted;
                if (remaining > 0) {
                    ShenronDeathCinematic.deferExperience(level, this.getUUID(), this.deathKiller,
                            this.deathRewardOrigin(), remaining);
                    this.deathRewardExperienceGranted += remaining;
                    this.entityData.set(DATA_DEATH_EXPERIENCE_PAID, this.deathRewardExperienceGranted);
                }
                var completed = ShenronMusicPacket.sample(this);
                this.finishDeathCinematic();
                UnknownRealmMusic.finishDeath(level, this, completed);
            } else if (tick % 20 == 0 || tick >= ShenronDeathCinematic.DISSOLVE
                    && (tick - ShenronDeathCinematic.DISSOLVE) % ShenronDeathCinematic.XP_INTERVAL == 0) {
                UnknownRealmMusic.updateLocalDeath(level, this);
            }
            return;
        }
        this.updateDeathGaze(this.deathCinematicTicks >= 350 && this.deathCinematicTicks < 390);
        this.deathCinematicTicks = Math.min(
                DEATH_REWARD_FAILSAFE_TICK, this.deathCinematicTicks + 1);
        this.entityData.set(DATA_DEATH_CINEMATIC_TICKS, this.deathCinematicTicks);
        this.getNavigation().stop();
        this.setTargetFromBossLogic(null);
        this.setDeltaMovement(Vec3.ZERO);

        this.setPos(this.deathCinematicStartX,
                this.getDeathSceneY(this.deathCinematicTicks),
                this.deathCinematicStartZ);
        // Persist the cosmetic wave age for compatibility with older saves.
        this.deathShockwaveTicks = Math.min(DEATH_SHOCKWAVE_DURATION, this.deathCinematicTicks);
        if (this.deathCinematicTicks <= DEATH_CINEMATIC_DURATION) {
            ShenronDeathCinematic.tick(level, this, this.deathCinematicTicks);
        }
        if (this.deathCinematicTicks >= DEATH_REWARD_START_TICK) {
            this.tickDeathExperienceWaves(level);
        }
        if (this.deathCinematicTicks >= DEATH_CINEMATIC_DURATION) {
            this.bossEvent.setVisible(false);
            this.shieldBossEvent.setVisible(false);
        }
        if (this.deathCinematicTicks >= DEATH_REWARD_END_TICK
                && this.deathRewardWavesEmitted == DEATH_REWARD_WAVES) {
            finishDeathCinematic();
        } else if (this.deathCinematicTicks >= DEATH_REWARD_FAILSAFE_TICK) {
            // A third-party mod can cancel orb creation. Never leave Shenron
            // immortal at 1 HP forever if that happens.
            completeBlockedDeathReward(level);
            finishDeathCinematic();
        }
    }

    /** Follow the current death sequence from floor settlement through levitation. */
    private double getDeathSceneY(int tick) {
        if (this.isLastCovenant()) {
            return Mth.lerp(ShenronDeathCinematic.smooth(tick, 0, 68), this.deathCinematicStartY, this.deathCinematicGroundY)
                    + ShenronDeathCinematic.rise(tick);
        }
        double settle = smoothDeathMotion(
                tick / (double) DEATH_COLLAPSE_END_TICK);
        double lieY = Mth.lerp(settle, this.deathCinematicStartY,
                this.deathCinematicGroundY);
        double ascent = smoothDeathMotion(
                (tick - DEATH_FLOAT_START_TICK)
                        / (double) (DEATH_FLOAT_END_TICK - DEATH_FLOAT_START_TICK));
        return lieY + DEATH_FLOAT_HEIGHT * ascent;
    }

    /** Vanilla rotation packets carry the gaze; the remembered winner survives chunk reloads. */
    private void updateDeathGaze(boolean active) {
        if (!active) return;
        java.util.UUID preferred = this.deathKiller != null ? this.deathKiller : this.deathWitness;
        Player winner = preferred == null ? null : this.level().getPlayerByUUID(preferred);
        if (winner == null || !winner.isAlive() || winner.isSpectator() || winner.distanceToSqr(this) > 96 * 96) {
            winner = ((ServerLevel)this.level()).players().stream()
                    .filter(p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(this) <= 96 * 96)
                    .filter(p -> !AltarEncounter.bound(this) || AltarEncounter.participant(p))
                    .min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
            if (winner == null) return;
        }
        Vec3 delta = winner.getEyePosition().subtract(this.position().add(0, 1.5, 0));
        float yaw = (float)(Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        // Keep the support pose anchored. Turning the whole body to follow a
        // moving witness made the planted feet swivel during the collapse.
        float relativeYaw = Mth.clamp(Mth.wrapDegrees(yaw - this.yBodyRot), -55, 55);
        this.setYHeadRot(Mth.approachDegrees(this.getYHeadRot(), this.yBodyRot + relativeYaw, 2.5F));
        float pitch = (float)-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        this.setXRot(Mth.approachDegrees(this.getXRot(), Mth.clamp(pitch, -35, 35), 1.5F));
    }

    private static double smoothDeathMotion(double value) {
        double t = Mth.clamp(value, 0.0D, 1.0D);
        return t * t * (3.0D - 2.0D * t);
    }

    private double findDeathGroundY() {
        return this.findDeathGroundY(64);
    }

    private double findDeathGroundY(int maxDepth) {
        if (!(this.level() instanceof ServerLevel level)) return this.getY();
        BlockPos.MutableBlockPos test = new BlockPos.MutableBlockPos();
        int x = Mth.floor(this.getX());
        int z = Mth.floor(this.getZ());
        int fromY = Math.min(Mth.floor(this.getY() - .001), level.getMaxBuildHeight() - 1);
        for (int delta = 0; delta < maxDepth; delta++) {
            int y = fromY - delta;
            if (y < level.getMinBuildHeight()) break;
            test.set(x, y, z);
            var shape = level.getBlockState(test).getCollisionShape(level, test);
            if (!shape.isEmpty()) {
                // Use the actual surface, including slabs and other
                // non-full blocks, for the vertical XP landing column.
                return y + shape.max(Direction.Axis.Y);
            }
        }
        return this.getY();
    }

    private void completeBlockedDeathReward(ServerLevel level) {
        int expectedOrbs = this.deathRewardWaves() * DEATH_REWARD_ORBS_PER_WAVE;
        int remaining = DEATH_REWARD_EXPERIENCE - this.deathRewardExperienceGranted;
        if (remaining <= 0) return;

        // Keep the original winner eligible for direct payout after a reload.
        ServerPlayer recipient = this.deathKiller == null ? null : level.getServer().getPlayerList().getPlayer(this.deathKiller);
        if (recipient == null || !recipient.isAlive())
            recipient = level.players().stream().filter(ServerPlayer::isAlive)
                    .filter(p -> !p.isSpectator()).min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if (recipient != null) {
            recipient.giveExperiencePoints(remaining);
        } else {
            double y = this.getDeathSceneY(this.isLastCovenant()
                    ? ShenronDeathCinematic.RELEASE : DEATH_CINEMATIC_DURATION);
            while (remaining > 0) {
                int amount = Math.min(Short.MAX_VALUE, remaining);
                var orb = new ExperienceOrb(level, this.deathCinematicStartX, y, this.deathCinematicStartZ, amount);
                if (!level.addFreshEntity(orb)) {
                    ShenronDeathCinematic.deferExperience(level, this.getUUID(), this.deathKiller,
                            this.deathRewardOrigin(), remaining);
                    break;
                }
                remaining -= amount;
            }
        }
        this.deathRewardOrbsEmitted = expectedOrbs;
        this.deathRewardWavesEmitted = this.deathRewardWaves();
        this.deathRewardExperienceGranted = DEATH_REWARD_EXPERIENCE;
    }

    /**
     * 400 pairs of distinct experience values, 25,000 XP per pair. These
     * 800 values are all unique (11,800..12,199 and 12,801..13,200), so
     * Minecraft will not merge the rain into an opaque pile of equal-value
     * orbs. All values are under the signed-short NBT limit (32,767).
     */
    private static int getDeathOrbExperience(int orbIndex) {
        int pair = orbIndex / 2;
        return (orbIndex & 1) == 0 ? 11_800 + pair : 13_200 - pair;
    }

    private static int getDeathExperienceGranted(int emittedOrbs) {
        int pairs = emittedOrbs / 2;
        return pairs * 25_000
                + ((emittedOrbs & 1) != 0 ? 11_800 + pairs : 0);
    }

    private int deathRewardWaves() {
        return this.isPhase5() ? ShenronDeathCinematic.XP_WAVES : DEATH_REWARD_WAVES;
    }

    /** Drop real XP with a bounded wave count and NBT-safe orb values. */
    private void tickDeathExperienceWaves(ServerLevel level) {
        int waves = this.deathRewardWaves();
        if (this.deathRewardWavesEmitted >= waves) return;
        boolean covenant = this.isLastCovenant();
        int dueTick = covenant ? ShenronDeathCinematic.rewardTick(this.deathRewardWavesEmitted)
                : DEATH_REWARD_START_TICK + this.deathRewardWavesEmitted * DEATH_REWARD_INTERVAL_TICKS;
        if (this.deathCinematicTicks < dueTick) return;

        int wave = this.deathRewardWavesEmitted;
        double vanishY = covenant ? 0 : this.getDeathSceneY(DEATH_CINEMATIC_DURATION);
        if (covenant && deathXpSocket == null) deathXpSocket = deathExperienceOrigin();
        // Track each successful orb, not only each full wave. If another mod
        // vetoes an entity spawn, resume from the missing orb next tick.
        for (int i = this.deathRewardOrbsEmitted % DEATH_REWARD_ORBS_PER_WAVE;
             i < DEATH_REWARD_ORBS_PER_WAVE; i++) {
            int orbIndex = wave * DEATH_REWARD_ORBS_PER_WAVE + i;
            int amountPerOrb = covenant ? ((orbIndex & 1) == 0 ? 30_500 + orbIndex / 2 : 32_000 - orbIndex / 2)
                    : getDeathOrbExperience(orbIndex);
            int remaining = DEATH_REWARD_EXPERIENCE
                    - this.deathRewardExperienceGranted;
            // Migrated saves may have paid different amounts per wave.
            int outstandingOrbs = waves * DEATH_REWARD_ORBS_PER_WAVE - orbIndex;
            int maximum = Math.min(remaining, Short.MAX_VALUE);
            int minimum = Mth.clamp(remaining - (outstandingOrbs - 1) * Short.MAX_VALUE, 0, maximum);
            amountPerOrb = Mth.clamp(amountPerOrb, minimum, maximum);
            if (amountPerOrb <= 0) {
                this.deathRewardOrbsEmitted++;
                continue;
            }
            // Recover a wave if the chunk's orbs were saved ahead of the actor's progress.
            var orbId = covenant ? java.util.UUID.nameUUIDFromBytes((this.getUUID() + "/death-xp/" + orbIndex)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)) : null;
            if (orbId == null || !(level.getEntity(orbId) instanceof ExperienceOrb)) {
                ExperienceOrb orb;
                if (covenant) {
                    Vec3 at = deathXpSocket;
                    orb = new ExperienceOrb(level, at.x, at.y, at.z, amountPerOrb);
                    orb.setUUID(orbId);
                    orb.setDeltaMovement(ShenronDeathHeadSocket.velocity(this.getUUID(), wave, orbIndex));
                } else {
                    double angle = level.random.nextDouble() * Math.TAU;
                    double radius = Math.sqrt(level.random.nextDouble()) * .7;
                    double outward = .06 + level.random.nextDouble() * .58;
                    double vertical = -.04 + level.random.nextDouble() * .43;
                    orb = new ExperienceOrb(level, this.deathCinematicStartX + Math.cos(angle) * radius,
                            vanishY + (level.random.nextDouble() - .5) * 1.3,
                            this.deathCinematicStartZ + Math.sin(angle) * radius, amountPerOrb);
                    orb.setDeltaMovement(Math.cos(angle) * outward, vertical, Math.sin(angle) * outward);
                }
                if (!level.addFreshEntity(orb)) return;
            }
            this.deathRewardOrbsEmitted++;
            this.deathRewardExperienceGranted += amountPerOrb;
            if (covenant) this.entityData.set(DATA_DEATH_EXPERIENCE_PAID, this.deathRewardExperienceGranted);
        }
        this.deathRewardWavesEmitted++;
        if (!covenant) ShenronDeathCinematic.spawnRewardBurst(level,
                new Vec3(this.deathCinematicStartX, vanishY, this.deathCinematicStartZ), wave);
    }

    private void finishDeathCinematic() {
        if (!(this.level() instanceof ServerLevel level)) return;
        this.entityData.set(DATA_BOSS_MUSIC_ACTIVE, false);
        this.bossEvent.setVisible(false);
        this.shieldBossEvent.setVisible(false);
        Vec3 drop = this.isLastCovenant() ? this.deathRewardOrigin() : this.deathOrigin();
        this.setPos(drop.x, drop.y, drop.z);
        Player killer = this.deathKiller == null ? null : level.getPlayerByUUID(this.deathKiller);
        DamageSource source = killer != null && (this.pendingDeathSource == null
                || this.isLastCovenant() && this.pendingDeathSource.getEntity() == null)
                ? this.damageSources().playerAttack(killer)
                : this.pendingDeathSource != null ? this.pendingDeathSource : this.damageSources().genericKill();
        if (killer instanceof ServerPlayer player) {
            this.lastHurtByPlayer = player;
            this.lastHurtByPlayerTime = 100;
        }
        this.pendingDeathSource = null;
        // The sequence has already paid its experience reward.
        this.xpReward = 0;
        super.setHealth(0.0F);
        super.die(source);
        this.remove(RemovalReason.KILLED);
    }

    @Override
    public void die(DamageSource source) {
        if (punishmentActive()) return;
        if (this.isCovenantSummoning()) return;
        if (com.bich.shenron.command.CommandImmortality.blocksHealthLoss(this)) return;
        if (this.isFinalRage()) return;

        if (this.isDeathCharging() || this.isDeathCinematic() || this.isDeathLanding()) return;
        if (this.isPhase4()) {
            this.setHealthFromBossLogic(Math.max(1.0F, this.getHealth()));
            return;
        }

        // Chan mod goi thang die() de ne hurt/event. Chi damage hop le dang
        // chay trong hurt(), hoac /kill quan tri, moi duoc ket lieu Boss.
        if (ShenronDamageRules.isImmuneDamage(source)
                || (!source.is(DamageTypes.GENERIC_KILL)
                && this.healthMutationAuthorizationDepth <= 0)) {
            if (!this.level().isClientSide) {
                this.setHealthFromBossLogic(Math.max(1.0F,
                        Math.min(getConfiguredMaximumHealth(),
                                Float.isFinite(this.lastAuthorizedHealth)
                                        ? this.lastAuthorizedHealth
                                        : getConfiguredMaximumHealth())));
                this.enforceCombatIntegrity();
            }
            return;
        }

        restoration.abort();
        // Damage hop le chi duoc chuyen phase, khong tao death/loot som.
        if (this.awakenInsteadOfDying(source)
                || this.enterPhaseThreeInsteadOfDying(source)
                || this.enterPhaseFourInsteadOfDying(source)) {
            return;
        }

        if (this.isShadowClone()) {
            this.emitShadowCloneDissolve();
            this.unregisterFromShadowOwner();
            this.clearRelentlessPursuitTarget();
            super.die(source);
            return;
        }
        if (!this.beginFinalRage(source)) beginDeathSequence(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide) {
            if (reason.shouldDestroy()) restoration.abort();
            else restoration.detach(false);
            if (usesPhase123Tactics()) {
                ShenronPhase2CombatGoal.abortForBoss(this);
                cancelComboAttack();
            }
            clearPhase123Tactics();
            releasePhaseFourRecoveryTicket();
            // Unload and dimension changes also surrender their chunk lease.
            this.releasePursuitChunkTicket();
        }
        if (!this.level().isClientSide && reason.shouldDestroy()) {
            if (this.isPhase5Mirror()) {
                if (!this.isRemoved()) com.bich.shenron.combat.Phase5MirrorVisualPacket.emit(this,
                        com.bich.shenron.combat.Phase5MirrorVisualPacket.Stage.SHATTER, this.level().getGameTime());
                com.bich.shenron.combat.ShenronPhase5Mirror.release(this);
            }
            LindverEntity body = this.getPhaseFourLindver();
            this.phase4LindverUUID = null;
            this.phase4BodyHandle = null;
            if (body != null && this.level() instanceof ServerLevel level) {
                LindverCombatController.suspendLinkedBody(level, body);
                body.discard();
            }
            if (this.isShadowClone()) this.unregisterFromShadowOwner();
        }
        super.remove(reason);
    }
    @Override
    public void startSeenByPlayer(ServerPlayer player) {

        super.startSeenByPlayer(player);
        if (this.isShadowClone() || !com.bich.shenron.world.altar.AltarEncounter.watching(this, player)) return;

        // The HP event anchors the combined HUD. Keep the shield marker for compatibility.
        this.bossEvent.addPlayer(player);
        this.shieldBossEvent.addPlayer(player);
        syncHud(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {

        super.stopSeenByPlayer(player);
        if (this.isShadowClone()) return;

        // Remove in reverse registration order.
        this.shieldBossEvent.removePlayer(player);
        com.bich.shenron.hud.LindverHudPackets.stop(player, bossEvent);
        this.bossEvent.removePlayer(player);
    }
    @Override
    public void aiStep() {
        if (isRestorationLocked()) {
            super.aiStep();
            return;
        }

        super.aiStep();
        if (punishmentActive()) return;

        if (this.level().isClientSide || isCovenantSummoning()) {
            return;
        }

        tickBasicCombat();
        if(this.isFinalRage())for(int i=1;i<com.bich.shenron.combat.RealityRules.RAGE_PLAYBACK;i++)tickBasicCombat();
    }

    private void tickBasicCombat() {

        if (this.comboRecoveryTicks > 0) {
            this.comboRecoveryTicks--;
        }
        if (this.comboBreakWindowTicks > 0) {
            this.comboBreakWindowTicks--;
        }
        if (this.specialComboBreakWindowTicks > 0) {
            this.specialComboBreakWindowTicks--;
        }

        if (this.attackTicksRemaining <= 0) {
            return;
        }

        if (!isValidCombatTarget(basicAttackTarget) || isCombatSuppressed()
                || com.bich.shenron.combat.ShenronStunHandler.isStunned(this)
                ||((isPhase1()||usesTacticalController())&&getTarget()!=basicAttackTarget)) {
            cancelComboAttack();
            return;
        }
        holdBasicAttackPosition();
        faceBasicAttackTarget();
        this.attackTicksRemaining--;
        if (this.attackTicksRemaining == 0) {
            endSocketCast();
            if (currentAttack == AttackType.ABYSS_STRIKE) stopTriggeredAnim("attack_controller", "abyss_strike");
        } else if (currentAttack == AttackType.ABYSS_STRIKE) {
            setInheritedSlashPose(STRIKE_DURATION - attackTicksRemaining, true);
        }

        int impactTick = switch (this.currentAttack) {
            case VOID_SLASH -> SLASH_HIT_TICK;
            case ABYSS_STRIKE -> STRIKE_HIT_TICK;
            case VOID_PULSE -> PULSE_HIT_TICK;
            case PHASE1_HEAL -> 0;
        };

        if((isPhase1()||usesTacticalController())&&!phase1AimLocked&&attackTicksRemaining<=impactTick+ShenronPhase1TacticalRules.AIM_LOCK_BEFORE_IMPACT){
            phase1AimLocked=true;phase1LockedYaw=getYRot();
            if (currentAttack == AttackType.VOID_PULSE) {
                phase1Aim = ShenronPhase1ProjectileSystem.predictBulletAim(
                        this, basicAttackTarget, attackTicksRemaining - impactTick);
            } else {
                Vec3 lead=basicAttackTarget.getDeltaMovement().scale(Math.min(ShenronPhase1TacticalRules.MAX_LEAD,
                        distanceTo(basicAttackTarget)/3D));
                if(lead.lengthSqr()>ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE*ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE)
                    lead=lead.normalize().scale(ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE);
                phase1Aim=basicAttackTarget.getEyePosition().add(lead);
            }
            if (currentAttack == AttackType.ABYSS_STRIKE) {
                phase1LockedYaw = inheritedSlashYaw(phase1Aim);
                faceBasicAttackTarget();
            }
            if(usesTacticalController())phase2CommittedAim=phase1Aim;
        }

        // Mot animation -> mot impact tick -> toi da mot lan gay damage.
        if (!this.currentAttackImpactResolved
                && this.attackTicksRemaining == impactTick) {
            this.currentAttackImpactResolved = true;
            boolean tracksRelease = isPhase1() && phase1Brain.coverage().state(currentAttack.name()).active;
            if (currentAttack.isProjectile()) {
                boolean released = currentAttack == AttackType.VOID_PULSE
                        ? phase1Projectiles.launch(this, basicAttackTarget, false)
                        : launchAbyssStrikeVolley(basicAttackTarget) > 0;
                if (!released) {
                    com.bich.shenron.command.ForceSkillTest.projectileFailed(this, currentAttack.name());
                    cancelComboAttack();
                    comboRecoveryTicks = isPhase1() ? ShenronPhase1TacticalRules.RECOVERY_TICKS
                            : isFinalRage() ? 0 : isVoidRage() ? 2 : 4;
                    return;
                }
                if (tracksRelease) phase1Brain.coverage().release(currentAttack.name(), level().getGameTime());
            } else if (this.currentAttackIsFinisher && currentAttack != AttackType.VOID_SLASH) {
                performComboFinisher();
            } else if (currentAttack == AttackType.VOID_SLASH) {
                performVoidSlash();
                if (tracksRelease) phase1Brain.coverage().release(currentAttack.name(), level().getGameTime());
            }

            advanceCombatCue(currentAttack.name(), com.bich.shenron.combat.ShenronCombatCue.Stage.RELEASE, null);

            // Day la thoi diem nguoi choi co the danh tra de ngat combo.
            this.comboBreakWindowTicks = this.isVoidRage()
                    ? 2
                    : (this.isPhase2() ? 5 : 8);
        }

        if (this.attackTicksRemaining > 0) {
            return;
        }

        int flight = currentAttack.isProjectile() ? 60 : 0;
        advanceCombatCue(currentAttack.name(), com.bich.shenron.combat.ShenronCombatCue.Stage.AFTERMATH, null);
        ArenaResonance.finish(this, resonanceFor(currentAttack), true, flight);
        if(isPhase1()){
            boolean escaped=!isValidCombatTarget(basicAttackTarget)||!hasLineOfSight(basicAttackTarget)
                    ||(currentAttack==AttackType.VOID_SLASH&&(!isWithinMeleeAttackRange(basicAttackTarget)
                        ||phase1AngleTo(basicAttackTarget)>ShenronPhase1TacticalRules.SLASH_HALF_ANGLE))
                    ||(phase1AttackOrigin!=null&&basicAttackTarget.position().distanceToSqr(phase1AttackOrigin)>4);
            phase1Brain.coverage().finished(currentAttack.name(),true,false);
            phase1Brain.finished(tickCount,escaped);comboQueue.clear();comboFinisherArmed=false;
            comboRecoveryTicks=escaped?ShenronPhase1TacticalRules.RECOVERY_TICKS:ShenronPhase1TacticalRules.FOLLOW_UP_TICKS;
            phase1Aim=null;phase1AimLocked=false;
            return;
        }

        LivingEntity target = this.getTarget();
        double continueRange = this.isPhase2() ? 6.5D : 4.5D;
        boolean targetEscaped = target == null
                || !target.isAlive()
                || this.distanceTo(target) > continueRange
                || !this.getSensing().hasLineOfSight(target);

        // Combo Break bang ne: ra khoi tam/duong nhin truoc don tiep theo.
        if (targetEscaped || this.comboQueue.isEmpty()) {
            if(usesTacticalController())getCombatBrain().finished("BASIC",!targetEscaped,false,false,tickCount);
            this.comboQueue.clear();
            this.comboFinisherArmed = false;
            this.currentAttackIsFinisher = false;
            this.comboRecoveryTicks = this.isFinalRage() ? 0 : (this.isVoidRage() ? 2 : 4);
            return;
        }

        AttackType followUp = this.comboQueue.removeFirst();
        boolean isLastAttack = this.comboQueue.isEmpty();
        startAttack(followUp, this.comboFinisherArmed && isLastAttack);
    }
}


