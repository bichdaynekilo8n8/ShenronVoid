package com.bich.shenron.temporal;

import com.bich.shenron.ShenronMod;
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
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return !boss.isFinalRage() && !boss.level().isClientSide && valid(boss) && !active(boss);
    }
    public static boolean begin(ShenronBossEntity boss) {
        if (!canStart(boss)) return false;
        track(boss);
        boss.setTemporalEndTick(boss.level().getGameTime() + TemporalClock.DURATION);
        ShenronMod.LOGGER.debug("[P0/Temporal] Dominion started: boss={}, endsAt={}",
                boss.getUUID(), boss.getTemporalEndTick());
        ((ServerLevel) boss.level()).playSound(null, boss.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 2.5F, 0.65F);
        return true;
    }
    private static synchronized void track(ShenronBossEntity boss) {
        BOSSES.computeIfAbsent(boss.level(), ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(boss);
    }
    private static synchronized boolean containsDominion23(Level level, double x, double y, double z) {
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        if (bosses == null) return false;
        for (ShenronBossEntity boss : bosses) {
            if (active(boss) && com.bich.shenron.world.altar.AltarEncounter.affectsAt(boss,level,x,y,z) && TemporalClock.contains(x - boss.getX(), y - boss.getY(), z - boss.getZ())) return true;
        }
        return false;
    }
    public static boolean contains(Level level, double x, double y, double z) {
        return containsDominion23(level,x,y,z) || TemporalDomain.strongest(level,x,y,z,null)!=null;
    }
    public static boolean contains(Level level, Vec3 position) {
        return contains(level, position.x, position.y, position.z);
    }
    public static double rateAt(Level level,double x,double y,double z) {
        double rate=containsDominion23(level,x,y,z)?.5D:1.0D;
        var f=TemporalDomain.strongest(level,x,y,z,null);
        return f==null?rate:Math.min(rate,TemporalDomainClock.rate(level.getGameTime()-f.activeStart()));
    }
    public static double rate(Entity entity) {
        if(keepsFinalRageTime(entity))return 1;
        if(TemporalDomain.ownerActive(entity))return 1;
        boolean immune23=entity instanceof ShenronBossEntity boss&&active(boss);
        double rate=!immune23&&containsDominion23(entity.level(),entity.getX(),entity.getY(),entity.getZ())?.5D:1D;
        var f=TemporalDomain.strongest(entity.level(),entity.getX(),entity.getY(),entity.getZ(),entity);
        return f==null?rate:Math.min(rate,TemporalDomainClock.rate(entity.level().getGameTime()-f.activeStart()));
    }
    public static boolean frozen(Level level, BlockPos pos) {
        return skipAt(level,pos.getX()+.5D,pos.getY()+.5D,pos.getZ()+.5D);
    }
    public static boolean skipAt(Level level,double x,double y,double z) {
        boolean half=containsDominion23(level,x,y,z);
        var f=TemporalDomain.strongest(level,x,y,z,null);
        return skipFrame(level.getGameTime(),half,f);
    }
    private static boolean skipFrame(long now,boolean half,TemporalDomain.Field f) {
        if(f==null)return half&&!TemporalClock.advances(now);
        long age=now-f.activeStart();
        return TemporalDomainClock.shouldSkip(age,now,half);
    }
    public static boolean slowed(Entity entity) { return rate(entity)<1D; }
    public static boolean accelerated(ShenronBossEntity boss) {
        return active(boss)&&!TemporalDomain.affected(boss);
    }
    private static final Map<Entity,Frame> FRAMES=new WeakHashMap<>();
    private static final class Frame {long last=Long.MIN_VALUE;int next=1;}
    public static synchronized boolean skip(Entity entity) {
        if(keepsFinalRageTime(entity)){FRAMES.remove(entity);return false;}
        if(TemporalDomain.ownerActive(entity)){FRAMES.remove(entity);return false;}
        long now=entity.level().getGameTime();
        boolean immune23=entity instanceof ShenronBossEntity boss&&active(boss);
        boolean half=!immune23&&containsDominion23(entity.level(),entity.getX(),entity.getY(),entity.getZ());
        var f=TemporalDomain.strongest(entity.level(),entity.getX(),entity.getY(),entity.getZ(),entity);
        boolean skip=skipFrame(now,half,f);
        if(f==null)FRAMES.remove(entity);
        else if(!skip){
            Frame frame=FRAMES.computeIfAbsent(entity,k->new Frame());
            if(frame.last!=now){frame.last=now;frame.next=TemporalDomainClock.nextStep(now-f.activeStart(),now,half);}
        }
        return skip;
    }
    public static synchronized float partial(Entity entity,float partial) {
        if(keepsFinalRageTime(entity))return partial;
        if(TemporalDomain.ownerActive(entity))return partial;
        var f=TemporalDomain.strongest(entity.level(),entity.getX(),entity.getY(),entity.getZ(),entity);
        if(f==null)return slowed(entity)?(TemporalClock.advances(entity.level().getGameTime()-1)?0:.5F)+partial*.5F:partial;
        if(TemporalDomainClock.rate(entity.level().getGameTime()-f.activeStart())<=0)return 1;
        Frame frame=FRAMES.get(entity);
        if(frame==null)return partial;
        if(frame.next<0)return 1;
        return (float)Math.max(0,Math.min(1,(entity.level().getGameTime()-frame.last+(double)partial)/frame.next));
    }

    private static boolean keepsFinalRageTime(Entity entity) {
        return entity instanceof ShenronBossEntity boss && boss.isFinalRage()
                || com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.keepsRageTime(entity);
    }
    public static float partialAt(Level level,double x,double y,double z,float partial) {
        if(TemporalDomain.strongest(level,x,y,z,null)==null)
            return containsDominion23(level,x,y,z)?(TemporalClock.advances(level.getGameTime())?0:.5F)+partial*.5F:partial;
        double rate=rateAt(level,x,y,z);
        return (float)(1-rate+partial*rate);
    }
    public static synchronized boolean passengerAdvanced(Entity passenger) {
        long now = passenger.level().getGameTime();
        Long previous = PASSENGER_TICKS.put(passenger, now);
        return previous != null && previous == now;
    }
    public static synchronized boolean hasField(Level level) {
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        return TemporalDomain.hasField(level) || (bosses != null && bosses.stream().anyMatch(TemporalDominion::active));
    }
    public static synchronized it.unimi.dsi.fastutil.longs.LongSet chunks(Level level) {
        var chunks = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        Set<ShenronBossEntity> bosses = BOSSES.get(level);
        if (bosses != null) for (ShenronBossEntity boss : bosses) {
            if (!active(boss)) continue;
            int minX = net.minecraft.util.Mth.floor(boss.getX() - TemporalClock.RADIUS) >> 4;
            int maxX = net.minecraft.util.Mth.floor(boss.getX() + TemporalClock.RADIUS) >> 4;
            int minZ = net.minecraft.util.Mth.floor(boss.getZ() - TemporalClock.RADIUS) >> 4;
            int maxZ = net.minecraft.util.Mth.floor(boss.getZ() + TemporalClock.RADIUS) >> 4;
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
                chunks.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        }
        for(var f:TemporalDomain.fields(level)) {
            if(!f.active(level.getGameTime()))continue;
            int minX=net.minecraft.util.Mth.floor(f.center().getX()+.5-TemporalDomainClock.RADIUS)>>4;
            int maxX=net.minecraft.util.Mth.floor(f.center().getX()+.5+TemporalDomainClock.RADIUS)>>4;
            int minZ=net.minecraft.util.Mth.floor(f.center().getZ()+.5-TemporalDomainClock.RADIUS)>>4;
            int maxZ=net.minecraft.util.Mth.floor(f.center().getZ()+.5+TemporalDomainClock.RADIUS)>>4;
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)chunks.add(net.minecraft.world.level.ChunkPos.asLong(x,z));
        }
        return chunks;
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity boss) track(boss);
    }
    @SubscribeEvent public static synchronized void left(EntityLeaveLevelEvent event) {
        // Neither passenger deduplication nor interpolation may retain a
        // departed entity across dimension changes or chunk reloads.
        PASSENGER_TICKS.remove(event.getEntity());
        FRAMES.remove(event.getEntity());
        if (event.getEntity() instanceof ShenronBossEntity boss) {
            Set<ShenronBossEntity> bosses = BOSSES.get(event.getLevel());
            if (bosses != null) {
                bosses.remove(boss);
                if (bosses.isEmpty()) BOSSES.remove(event.getLevel());
            }
            // Chunk unload is a save boundary, not the end of the 240-tick lease.
            if (!event.getLevel().isClientSide
                    && boss.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK)
                boss.setTemporalEndTick(0);
        }
    }
    @SubscribeEvent public static synchronized void unload(LevelEvent.Unload event) {
        BOSSES.remove(event.getLevel());
        PASSENGER_TICKS.keySet().removeIf(entity -> entity.level() == event.getLevel());
        FRAMES.keySet().removeIf(entity -> entity.level() == event.getLevel());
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
            if (boss.getTemporalEndTick() != 0 && !active(boss)) {
                ShenronMod.LOGGER.debug("[P0/Temporal] Dominion ended: boss={}", boss.getUUID());
                boss.setTemporalEndTick(0);
            }
        }
    }
}
