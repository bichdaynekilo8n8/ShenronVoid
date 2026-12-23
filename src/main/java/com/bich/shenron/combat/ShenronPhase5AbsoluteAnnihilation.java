package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.ShenronDeathWaveOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Phase-5 skill 22. The Goal owns exactly 240 charge ticks. The separate
 * server-side wave outlives that cast for exactly 40 ticks and cannot get
 * canceled merely because its original target died or the next skill starts.
 * No chunks are loaded and no world blocks or player data are deleted.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "shenronvoid")
public final class ShenronPhase5AbsoluteAnnihilation {
    @net.neoforged.bus.api.SubscribeEvent
    public static void worldTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (event.getLevel().isClientSide) return;
        for (ShenronBossEntity boss : java.util.List.copyOf(WAVES.keySet())) {
            if (boss.level() == event.getLevel()) tickWave(boss);
        }
    }

    public static final int CHARGE_TICKS = 240;
    public static final int WAVE_TICKS = 40;
    public static final double RADIUS = 64.0D;
    private static final double PULL_RADIUS = 64.0D;
    private static final String RAGE_CHARGE = "ShenronRageAbsoluteCharge";
    private static final String RAGE_RELEASED = "ShenronRageAbsoluteReleased";

    // Weak keys plus onLeave/phase checks prevent abandoned waves from retaining bosses.
    private static final Map<ShenronBossEntity, Wave> WAVES = new WeakHashMap<>();
    private static final Map<ShenronBossEntity, ChargeState> CHARGES = new WeakHashMap<>();
    private static final DustParticleOptions VIOLET = new DustParticleOptions(
            new Vector3f(0.54F, 0.19F, 0.99F), 1.6F);

    private ShenronPhase5AbsoluteAnnihilation() { }
    public static boolean active(ShenronBossEntity boss){return CHARGES.containsKey(boss)||WAVES.containsKey(boss);}
    public static boolean releasedInRage(ShenronBossEntity boss) { return boss.getPersistentData().getBoolean(RAGE_RELEASED); }
    public static int remainingCharge(ShenronBossEntity boss) {
        return boss.isFinalRage() ? CHARGE_TICKS - Math.clamp(boss.getPersistentData().getInt(RAGE_CHARGE), 0, CHARGE_TICKS - 1)
                : CHARGE_TICKS;
    }

    public static boolean canStart(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return boss != null
                && boss.level() instanceof ServerLevel && boss.isAlive()
                && !boss.isRemoved() && boss.canUseFullPhase5Skills()
                && !boss.isAwakening() && !boss.isDeathCharging()
                && !boss.isDeathCinematic() && !boss.isDeathLanding()
                && boss.getMaxHealth() > 0.0F
                && (boss.isFinalRage() ? !releasedInRage(boss) && RealityRules.rageWindow(boss.getFinalRageTicks(),remainingCharge(boss),
                        RealityRules.ragePlayback("ABSOLUTE_ANNIHILATION"),WAVE_TICKS)
                        : boss.getHealth() < boss.getMaxHealth() * 0.50F)
                && !boss.isAnnihilationCharging() && !CHARGES.containsKey(boss)
                && !WAVES.containsKey(boss);
    }

    public static void begin(ServerLevel level, ShenronBossEntity boss) {
        if (!canStart(boss) || boss.level() != level) return;
        CHARGES.put(boss, new ChargeState(boss.position(), boss.isNoGravity()));
        boss.setAnnihilationChargeTicks(CHARGE_TICKS - remainingCharge(boss) + 1);
        boss.setNoGravity(true);
        boss.setDeltaMovement(Vec3.ZERO);
        int rate = boss.isFinalRage() ? RealityRules.ragePlayback("ABSOLUTE_ANNIHILATION") : 1;
        int presentationTicks = (remainingCharge(boss) + rate - 1) / rate;
        level.sendParticles(new ShenronDeathWaveOptions(boss.getId(),
                        ShenronDeathWaveOptions.ANNIHILATION_CHARGE, presentationTicks, 0.0F, 6.0F),
                boss.getX(), boss.getY(), boss.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, boss.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 2.0F, 0.42F);
    }

    /** elapsed = 0 .. 239, inclusive; detonation occurs on the 240th goal tick. */
    public static void chargeTick(ServerLevel level, ShenronBossEntity boss, int elapsed) {
        ChargeState charge = CHARGES.get(boss);
        if (charge == null || !boss.isAnnihilationCharging() || !boss.canUseFullPhase5Skills()
                || boss.isRemoved() || !boss.isAlive() || boss.isAwakening()) {
            abortCharge(boss);
            return;
        }
        int tick = Mth.clamp(elapsed + 1, 1, CHARGE_TICKS);
        if (boss.isFinalRage()) boss.getPersistentData().putInt(RAGE_CHARGE, tick);
        boss.setAnnihilationChargeTicks(tick);
        boss.setNoGravity(true);
        boss.setPos(charge.anchor.x, charge.anchor.y, charge.anchor.z);
        boss.getNavigation().stop();
        boss.setDeltaMovement(Vec3.ZERO);
        pull(level, boss, tick);

        if (tick % 10 == 0) {
            double intensity = tick / (double) CHARGE_TICKS;
            Vec3 palm = CastingSockets.shenron(boss, "absolute_annihilation", tick,
                    CastingSockets.Socket.PALM_R).point();
            level.sendParticles(VIOLET, palm.x, palm.y, palm.z, 6 + (int) (12 * intensity),
                    .12 * boss.getScale(), .12 * boss.getScale(), .12 * boss.getScale(), .02D);
        }
        if (tick % 40 == 0) {
            level.playSound(null, boss.blockPosition(), SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.HOSTILE, 1.3F + tick / 240.0F,
                    0.5F + 0.8F * tick / CHARGE_TICKS);
        }
        if (tick == CHARGE_TICKS) detonate(level, boss);
    }

    private static void pull(ServerLevel level, ShenronBossEntity boss, int tick) {
        Vec3 center = boss.position().add(0.0D, 1.05D, 0.0D);
        double strength = 0.045D + 0.24D * (tick / (double) CHARGE_TICKS);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(center, center).inflate(PULL_RADIUS),
                e -> eligible(boss, e))) {
            Vec3 direction = center.subtract(victim.position().add(0.0D, victim.getBbHeight() * 0.5D, 0.0D));
            double distance = direction.length();
            if (distance < 1.7D || distance > PULL_RADIUS) continue;
            double force = strength * Mth.clamp((distance - 1.7D) / 8.0D, 0.25D, 1.0D);
            Vec3 velocity = victim.getDeltaMovement().scale(0.82D)
                    .add(direction.scale(force / distance));
            double speed = velocity.length();
            if (speed > 0.92D) velocity = velocity.scale(0.92D / speed);
            victim.setDeltaMovement(velocity);
            victim.hurtMarked = true;
        }
    }

    private static void detonate(ServerLevel level, ShenronBossEntity boss) {
        // Invulnerability ends BEFORE spawning the wave; the wave never damages the boss.
        abortCharge(boss);
        if (boss.isFinalRage()) boss.getPersistentData().putBoolean(RAGE_RELEASED, true);
        WAVES.put(boss, new Wave(boss.position().add(0, boss.getBbHeight() * 0.5D, 0), level));
        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"ABSOLUTE_ANNIHILATION");
        Wave wave = WAVES.get(boss);
        Vec3 center = wave.center;
        level.sendParticles(new ShenronDeathWaveOptions(boss.getId(),
                        ShenronDeathWaveOptions.ANNIHILATION_WAVE, WAVE_TICKS, 0.0F, (float) RADIUS),
                center.x, center.y, center.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 2, 0, 0, 0, 0);
        level.playSound(null, boss.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.HOSTILE, 4.0F, 0.45F);
        level.playSound(null, boss.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                SoundSource.HOSTILE, 3.0F, 0.58F);
    }

    /** Invoked after the entity tick independently of the AI Goal's lifetime. */
    public static void tickWave(ShenronBossEntity boss) {
        Wave wave = WAVES.get(boss);
        if (wave == null) return;
        ServerLevel level = wave.level.get();
        if (level == null || !boss.isAlive() || boss.isRemoved() || !boss.isPhase5()
                || boss.isDeathCharging() || boss.isDeathLanding() || boss.isDeathCinematic()
                || boss.isAwakening() || boss.level() != level) {
            WAVES.remove(boss);
            return;
        }
        if (!boss.isFinalRage() && !wave.clock.advance(boss, wave.center)) return;
        int step = ++wave.ticks;
        double outer = RADIUS * step / WAVE_TICKS;
        double inner = RADIUS * (step - 1) / WAVE_TICKS;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(wave.center, wave.center).inflate(outer + 3.0D),
                entity -> eligible(boss, entity) && !wave.hit.contains(entity.getUUID()))) {
            // Sphere/AABB contact (including the actual width/height of large mobs).
            AABB bounds = victim.getBoundingBox();
            double nearest = distanceSquaredToBox(wave.center, bounds);
            double farthest = farthestSquaredToBox(wave.center, bounds);
            if (nearest <= outer * outer && farthest >= inner * inner
                    && wave.hit.add(victim.getUUID())) annihilate(level, boss, victim);
        }
        if (step >= WAVE_TICKS) WAVES.remove(boss);
    }

    static double distanceSquaredToBox(Vec3 point, AABB box) {
        double dx = Math.max(Math.max(box.minX - point.x, 0.0D), point.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - point.y, 0.0D), point.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - point.z, 0.0D), point.z - box.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    static double farthestSquaredToBox(Vec3 point, AABB box) {
        double dx = Math.max(Math.abs(box.minX - point.x), Math.abs(box.maxX - point.x));
        double dy = Math.max(Math.abs(box.minY - point.y), Math.abs(box.maxY - point.y));
        double dz = Math.max(Math.abs(box.minZ - point.z), Math.abs(box.maxZ - point.z));
        return dx * dx + dy * dy + dz * dz;
    }

    private static void annihilate(ServerLevel level, ShenronBossEntity boss, LivingEntity victim) {
        if (!boss.canUseFullPhase5Skills() || boss.isCombatSuppressed() || !eligible(boss, victim)) return;
        var source = boss.damageSources().source(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL, boss);
        if (victim instanceof ServerPlayer player) {
            // Vanilla's lethal damage source drives the real player death/respawn pipeline.
            player.hurt(source, Float.MAX_VALUE);
            // Preserve the normal death event and respawn route even when an
            // unrelated mod swallows the initial lethal damage callback.
            if (!com.bich.shenron.command.CommandImmortality.enabled(player) && player.isAlive() && boss.canUseFullPhase5Skills() && !boss.isCombatSuppressed()) {
                player.setHealth(0.0F);
                player.die(source);
            }
        } else {
            // Give ordinary mobs a genuine death event/loot; remove modded unkillable
            // non-player entities safely if their damage hooks reject generic_kill.
            victim.hurt(source, Float.MAX_VALUE);
            if (!com.bich.shenron.command.CommandImmortality.enabled(victim) && victim.isAlive() && !victim.isRemoved()
                    && boss.canUseFullPhase5Skills() && !boss.isCombatSuppressed()) victim.discard();
        }
    }

    private static boolean eligible(ShenronBossEntity boss, LivingEntity entity) {
        if (entity == null || entity == boss || !entity.isAlive() || entity.isRemoved()
                || entity.level() != boss.level() || entity.isSpectator()
                || !com.bich.shenron.world.altar.AltarEncounter.affects(boss, entity)
                || (entity instanceof Player player && player.isCreative())) return false;
        // Real Lindver, independent Lindver, every clone/shadow Shenron and
        // any mod-provided teammate are categorically protected in both directions.
        return !(entity instanceof ShenronBossEntity) && !(entity instanceof LindverEntity)
                && !boss.isAlliedTo(entity) && !entity.isAlliedTo(boss);
    }

    public static void abortCharge(ShenronBossEntity boss) {
        if (boss == null) return;
        ChargeState charge = CHARGES.remove(boss);
        if (boss.getAnnihilationChargeTicks() > 0) boss.setAnnihilationChargeTicks(0);
        if (charge != null && boss.isPhase5() && !boss.isAwakening()
                && !boss.isDeathCharging() && !boss.isDeathCinematic() && !boss.isDeathLanding()) {
            boss.setNoGravity(charge.wasNoGravity);
            boss.setDeltaMovement(Vec3.ZERO);
        }
    }

    /** Fatal transitions cancel the independent 40-tick wave as well as its charge. */
    public static void cancelAll(ShenronBossEntity boss) {
        if (boss == null) return;
        WAVES.remove(boss);
        abortCharge(boss);
    }

    public static void onLeave(ShenronBossEntity boss) {
        abortCharge(boss);
        WAVES.remove(boss);
    }

    private static final class Wave {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private final Vec3 center;
        // A WeakHashMap value must not strongly retain its boss's ServerLevel:
        // Level -> loaded boss -> weak-map key would otherwise form a GC cycle.
        private final java.lang.ref.WeakReference<ServerLevel> level;
        private final Set<UUID> hit = new HashSet<>();
        private int ticks;

        private Wave(Vec3 center, ServerLevel level) {
            this.center = center;
            this.level = new java.lang.ref.WeakReference<>(level);
        }
    }

    private record ChargeState(Vec3 anchor, boolean wasNoGravity) { }
}
