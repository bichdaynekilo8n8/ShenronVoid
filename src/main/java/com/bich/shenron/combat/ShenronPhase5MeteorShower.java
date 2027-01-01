package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.DarkMeteorOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Skill 26. One level-clock scheduler; no projectile entities, explosions or chunk tickets. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronPhase5MeteorShower {
    public static final int CAST_TICKS = 48;
    public static final int RELEASE_TICK = 20;
    public static final int DURATION = 1200;
    public static final float RADIUS = 6.0F;
    private static final int WARNING_TICKS = 28;
    private static final int FALL_TICKS = 8;
    private static final int SPAWN_INTERVAL = 5;
    private static final int METEORS_PER_WAVE = 2;
    private static final int MAX_PENDING = 16;
    private static final String END_KEY = "ShenronMeteorShowerEnd";
    // Values contain only UUIDs/coordinates, never a strong reference to the level or boss.
    private static final Map<ServerLevel, Map<UUID, Shower>> SHOWERS = new WeakHashMap<>();

    private ShenronPhase5MeteorShower() { }

    private static boolean valid(ShenronBossEntity boss) {
        return boss != null && boss.level() instanceof ServerLevel
                && boss.isAlive() && !boss.isRemoved() && boss.canUsePhase5Offense()
                && !boss.isAwakening() && !boss.isDeathCharging()
                && !boss.isDeathLanding() && !boss.isDeathCinematic();
    }

    public static boolean active(ShenronBossEntity boss) {
        if (!valid(boss)) return false;
        long remaining = boss.getPersistentData().getLong(END_KEY) - boss.level().getGameTime();
        return remaining > 0 && remaining <= DURATION;
    }

    public static boolean canStart(ShenronBossEntity boss) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return valid(boss) && !active(boss)
                && !ShenronPhase5Mirror.conflicts(boss, "METEOR_SHOWER");
    }

    public static boolean begin(ShenronBossEntity boss) {
        if (!canStart(boss)) return false;
        ServerLevel level = (ServerLevel) boss.level();
        long now = level.getGameTime();
        long end = now + DURATION;
        boss.getPersistentData().putLong(END_KEY, end);
        SHOWERS.computeIfAbsent(level, ignored -> new HashMap<>())
                .put(boss.getUUID(), new Shower(end, now, boss.getId()));
        level.playSound(null, boss.blockPosition(), SoundEvents.WITHER_SPAWN,
                SoundSource.HOSTILE, 1.6F, 0.65F);
        level.sendParticles(ParticleTypes.FLASH, boss.getX(), boss.getEyeY(), boss.getZ(),
                1, 0, 0, 0, 0);
        return true;
    }

    /** The brief summoning pose ends normally; the rain then shares no Goal/animation locks. */
    public static void castTick(ServerLevel level, ShenronBossEntity boss, int elapsed) {
        if (!valid(boss)) return;
        if (elapsed < RELEASE_TICK && elapsed % 4 == 0) {
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    boss.getX(), boss.getEyeY() + 1.0D, boss.getZ(),
                    12, 0.6D, 0.5D, 0.6D, 0.04D);
            level.sendParticles(ParticleTypes.FLAME,
                    boss.getX(), boss.getEyeY() + 1.0D, boss.getZ(),
                    6, 0.35D, 0.25D, 0.35D, 0.025D);
        }
        if (elapsed == RELEASE_TICK) begin(boss);
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Map<UUID, Shower> showers = SHOWERS.get(level);
        if (showers == null) return;
        long now = level.getGameTime();
        // A damage hook may remove the caster and fire EntityLeaveLevelEvent reentrantly.
        // Iterate a snapshot so that cleanup cannot invalidate this iteration.
        for (var entry : new ArrayList<>(showers.entrySet())) {
            Entity entity = level.getEntity(entry.getKey());
            Shower shower = entry.getValue();
            if (!(entity instanceof ShenronBossEntity boss) || !valid(boss)
                    || now >= shower.end) {
                if (entity instanceof ShenronBossEntity boss) boss.getPersistentData().remove(END_KEY);
                cancelVisuals(level, shower);
                showers.remove(entry.getKey());
                continue;
            }
            // Never catch up in a burst after chunk loading, a lag spike or time acceleration.
            if (now >= shower.nextSpawn && now + WARNING_TICKS < shower.end) {
                shower.nextSpawn = now + SPAWN_INTERVAL;
                for (int i = 0; i < METEORS_PER_WAVE && shower.pending.size() < MAX_PENDING; i++)
                    schedule(level, boss, shower, now);
            }
            var meteors = shower.pending.iterator();
            while (meteors.hasNext() && valid(boss) && boss.level() == level && showers.get(entry.getKey()) == shower) {
                Meteor meteor = meteors.next();
                BlockPos pos = BlockPos.containing(meteor.point);
                if (!ChunkAvailability.hasChunk(level, pos)) {
                    visual(level, shower, meteor, DarkMeteorOptions.CANCEL);
                    meteors.remove();
                } else if (!meteor.clock.advance(boss, meteor.point)) {
                    meteor.impactAt++;
                    if ((now & 3) == 0 || meteor.impactAt - now <= 3) {
                        visual(level, shower, meteor, DarkMeteorOptions.WARNING);
                        if (meteor.falling) visual(level, shower, meteor, DarkMeteorOptions.FALLING);
                    }
                } else if (now >= meteor.impactAt) {
                    meteors.remove();
                    visual(level, shower, meteor, DarkMeteorOptions.IMPACT);
                    impact(level, boss, meteor.point);
                } else if (!meteor.falling && now >= meteor.impactAt - FALL_TICKS) {
                    meteor.falling = true;
                    visual(level, shower, meteor, DarkMeteorOptions.FALLING);
                } else if (((now + meteor.slot) & 7) == 0) {
                    visual(level, shower, meteor, DarkMeteorOptions.WARNING);
                    if (meteor.falling) visual(level, shower, meteor, DarkMeteorOptions.FALLING);
                }
            }
        }
        if (showers.isEmpty()) SHOWERS.remove(level);
    }

    private static void schedule(ServerLevel level, ShenronBossEntity boss, Shower shower, long now) {
        // Uniform square, centered on Shenron's CURRENT position; pending impacts stay locked.
        double x = boss.getX() + (boss.getRandom().nextDouble() - 0.5D) * 100.0D;
        double z = boss.getZ() + (boss.getRandom().nextDouble() - 0.5D) * 100.0D;
        BlockPos column = BlockPos.containing(x, boss.getY(), z);
        if (!ChunkAvailability.hasChunk(level, column) || !level.getWorldBorder().isWithinBounds(column)) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        if (y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight() - 13) return;
        Vec3 point = new Vec3(x, y + 0.02D, z);
        var meteor = new Meteor(point, now + WARNING_TICKS, shower.nextSlot++);
        shower.pending.add(meteor);
        visual(level, shower, meteor, DarkMeteorOptions.WARNING);
    }

    private static void visual(ServerLevel level, Shower shower, Meteor meteor, int stage) {
        int duration = stage == DarkMeteorOptions.FALLING ? FALL_TICKS : stage == DarkMeteorOptions.IMPACT ? 20 : WARNING_TICKS;
        var options = new DarkMeteorOptions(stage, meteor.slot, RADIUS, meteor.impactAt,
                shower.caster, shower.start, duration, 0, 1);
        Vec3 point = meteor.point;
        var packet = new ClientboundLevelParticlesPacket(options, true,
                point.x, point.y, point.z, 0, 0, 0, 0, 1);
        for (var player : level.players()) {
            // The standard 32-block audience still sees combat telegraphs on Minimal.
            if (player.blockPosition().closerToCenterThan(point, stage == DarkMeteorOptions.CANCEL ? 48 : 32))
                player.connection.send(packet);
        }
    }

    private static void impact(ServerLevel level, ShenronBossEntity boss, Vec3 point) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.METEOR_SHOWER, point);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.HOSTILE, 1.4F, 0.65F + boss.getRandom().nextFloat() * 0.25F);
        boolean hit = false;
        AABB area = new AABB(point.x - RADIUS, point.y - RADIUS, point.z - RADIUS,
                point.x + RADIUS, point.y + RADIUS, point.z + RADIUS);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                boss::isValidCombatTarget)) {
            // Sphere vs hitbox, rather than a 12x12x12 damage cube or foot-position distance.
            AABB box = victim.getBoundingBox();
            double dx = Math.max(box.minX - point.x, Math.max(0.0D, point.x - box.maxX));
            double dy = Math.max(box.minY - point.y, Math.max(0.0D, point.y - box.maxY));
            double dz = Math.max(box.minZ - point.z, Math.max(0.0D, point.z - box.maxZ));
            if (dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS)
                hit = ShenronCombatDamage.hitMeteorShower(boss, victim) || hit;
        }
        // Exactly once per meteor, regardless of how many victims or damage components hit.
        if (hit && valid(boss)) boss.healShieldFromMeteorShower();
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ShenronBossEntity boss)) return;
        if (active(boss)) {
            // Pending visuals are ephemeral; resume the remaining lease without replaying old hits.
            SHOWERS.computeIfAbsent(level, ignored -> new HashMap<>()).put(boss.getUUID(),
                    new Shower(boss.getPersistentData().getLong(END_KEY), level.getGameTime(), boss.getId()));
        } else {
            boss.getPersistentData().remove(END_KEY);
        }
    }

    /** Explicit cast cancellation must erase both the runtime queue and its reload lease. */
    public static void cancel(ShenronBossEntity boss) {
        if (boss.level() instanceof ServerLevel level) {
            Map<UUID, Shower> showers = SHOWERS.get(level);
            if (showers != null) {
                cancelVisuals(level, showers.remove(boss.getUUID()));
                if (showers.isEmpty()) SHOWERS.remove(level);
            }
            boss.getPersistentData().remove(END_KEY);
        }
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ShenronBossEntity boss)) return;
        Map<UUID, Shower> showers = SHOWERS.get(level);
        if (showers != null) {
            cancelVisuals(level, showers.remove(boss.getUUID()));
            if (showers.isEmpty()) SHOWERS.remove(level);
        }
        if (boss.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK)
            boss.getPersistentData().remove(END_KEY);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) SHOWERS.remove(level);
    }

    private static void cancelVisuals(ServerLevel level, Shower shower) {
        if (shower == null) return;
        for (var meteor : shower.pending) visual(level, shower, meteor, DarkMeteorOptions.CANCEL);
    }

    private static final class Shower {
        final long end, start;
        final int caster;
        int nextSlot;
        long nextSpawn;
        final List<Meteor> pending = new ArrayList<>(MAX_PENDING);
        Shower(long end, long now, int caster) {
            this.end = end;
            this.start = now;
            this.caster = caster;
            this.nextSpawn = now;
        }
    }

    private static final class Meteor {
        final Vec3 point;
        final int slot;
        long impactAt;
        final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        boolean falling;
        Meteor(Vec3 point, long impactAt, int slot) { this.point = point; this.impactAt = impactAt; this.slot = slot; }
    }
}
