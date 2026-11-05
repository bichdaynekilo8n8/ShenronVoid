package com.bich.shenron.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Main-thread, per-level spatial clock. Overlapping fields form a union, never a product. */
@EventBusSubscriber(modid = "shenronvoid")
public final class TemporalDominion {
    private static final Map<Level, Set<ShenronBossEntity>> BOSSES = new WeakHashMap<>();
    private static final Map<Entity, Long> PASSENGER_TICKS = new WeakHashMap<>();
    private TemporalDominion() { }

    public static boolean valid(ShenronBossEntity boss) {
        return boss.isAlive() && !boss.isRemoved() && boss.canUseFullPhase5Skills()
                && !boss.isAwakening() && !boss.isDeathCharging()
                && !boss.isDeathLanding() && !boss.isDeathCinematic();
    }
    public static boolean active(ShenronBossEntity boss) {
        return valid(boss) && TemporalClock.active(boss.level().getGameTime(), boss.getTemporalEndTick());
    }
    public static boolean canStart(ShenronBossEntity boss) {
        return !boss.level().isClientSide && valid(boss) && !active(boss);
    }
    public static boolean begin(ShenronBossEntity boss) {
        if (!canStart(boss)) return false;
        track(boss);
        boss.setTemporalEndTick(boss.level().getGameTime() + TemporalClock.DURATION);
        ((ServerLevel) boss.level()).playSound(null, boss.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 2.5F, 0.65F);
        return true;
    }
    private static synchronized void track(ShenronBossEntity boss) {
        BOSSES.computeIfAbsent(boss.level(), ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(boss);
    }
    public static synchronized boolean contains(Level level, double x, double y, double z) {
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        if (bosses == null) return false;
        for (ShenronBossEntity boss : bosses) {
            if (active(boss) && TemporalClock.contains(x - boss.getX(), y - boss.getY(), z - boss.getZ())) return true;
        }
        return false;
    }
    public static boolean contains(Level level, Vec3 position) {
        return contains(level, position.x, position.y, position.z);
    }
    public static boolean frozen(Level level, BlockPos pos) {
        return !TemporalClock.advances(level.getGameTime())
                && contains(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
    }
    public static boolean slowed(Entity entity) {
        if (entity instanceof ShenronBossEntity boss && active(boss)) return false;
        return contains(entity.level(), entity.getX(), entity.getY(), entity.getZ());
    }
    public static boolean skip(Entity entity) {
        return !TemporalClock.advances(entity.level().getGameTime()) && slowed(entity);
    }
    public static synchronized boolean passengerAdvanced(Entity passenger) {
        long now = passenger.level().getGameTime();
        Long previous = PASSENGER_TICKS.put(passenger, now);
        return previous != null && previous == now;
    }
    public static synchronized boolean hasField(Level level) {
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        return bosses != null && bosses.stream().anyMatch(TemporalDominion::active);
    }
    public static synchronized it.unimi.dsi.fastutil.longs.LongSet chunks(Level level) {
        var chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        if (bosses == null) return chunks;
        for (ShenronBossEntity boss : bosses) {
            if (!active(boss)) continue;
            int minX = net.minecraft.util.Mth.floor(boss.getX() - TemporalClock.RADIUS) >> 4;
            int maxX = net.minecraft.util.Mth.floor(boss.getX() + TemporalClock.RADIUS) >> 4;
            int minZ = net.minecraft.util.Mth.floor(boss.getZ() - TemporalClock.RADIUS) >> 4;
            int maxZ = net.minecraft.util.Mth.floor(boss.getZ() + TemporalClock.RADIUS) >> 4;
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
                chunks.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        }
        return chunks;
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss) track(boss);
    }
    @SubscribeEvent public static synchronized void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss) {
            Set<ShenronBossEntity> bosses = BOSSES.get(event.getLevel());
            if (bosses != null) bosses.remove(boss);
            if (!event.getLevel().isClientSide) boss.setTemporalEndTick(0);
        }
    }
    @SubscribeEvent public static synchronized void unload(LevelEvent.Unload event) {
        BOSSES.remove(event.getLevel());
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post event) {
        if (event.getLevel().isClientSide) return;
        Set<ShenronBossEntity> bosses;
        synchronized (TemporalDominion.class) {
            Set<ShenronBossEntity> found = BOSSES.get(event.getLevel());
            if (found == null) return;
            bosses = Set.copyOf(found);
        }
        for (ShenronBossEntity boss : bosses) {
            if (boss.getTemporalEndTick() != 0 && !active(boss)) boss.setTemporalEndTick(0);
        }
    }
}
