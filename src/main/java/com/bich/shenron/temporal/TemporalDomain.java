package com.bich.shenron.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Skill 30. Main-thread snapshots; no global tick-rate changes, scanning entities or loading chunks. */
@EventBusSubscriber(modid="shenronvoid")
public final class TemporalDomain {
    private static final String PRESENT="ShenronDomainPresent", CAST="ShenronDomainCast", START="ShenronDomainStart", CENTER="ShenronDomainCenter";
    private static final Map<Level,Map<UUID,Field>> FIELDS=new WeakHashMap<>();
    private TemporalDomain(){ }
    public record Field(UUID owner, BlockPos center, long castStart, long activeStart, int altarLayout){
        public boolean active(long now){return TemporalDomainClock.active(now,activeStart);}
        public boolean charging(){return activeStart<0 && castStart>=0;}
        public boolean contains(double x,double z){return TemporalDomainClock.contains(x-center.getX()-.5,z-center.getZ()-.5);}
        public boolean contains(double x,double y,double z){
            var arena=com.bich.shenron.world.altar.ArenaBoundary.forLayout(altarLayout);
            return contains(x,z)&&(arena==null||arena.contains(BlockPos.containing(x,y,z)));
        }
    }
    public static synchronized List<Field> fields(Level level){
        var map=FIELDS.get(level);return map==null?List.of():List.copyOf(map.values());
    }
    private static synchronized Field own(Entity entity){
        var map=FIELDS.get(entity.level());return map==null?null:map.get(entity.getUUID());
    }
    public static boolean ownerActive(Entity entity){var f=own(entity);return f!=null&&f.active(entity.level().getGameTime());}
    public static boolean charging(ShenronBossEntity boss){var f=own(boss);return f!=null&&f.charging();}
    public static boolean active(ShenronBossEntity boss){return ownerActive(boss)&&TemporalDominion.valid(boss);}
    public static synchronized Field strongest(Level level,double x,double y,double z,Entity subject){
        if(subject!=null&&ownerActive(subject))return null;
        var map=FIELDS.get(level);if(map==null)return null;
        long now=level.getGameTime();Field best=null;
        for(var f:map.values())if(f.active(now)&&f.contains(x,y,z)
                &&(subject==null||!f.owner.equals(subject.getUUID()))
                &&(best==null||f.activeStart<best.activeStart))best=f;
        return best;
    }
    public static boolean affected(Entity entity){return strongest(entity.level(),entity.getX(),entity.getY(),entity.getZ(),entity)!=null;}
    public static boolean hasField(Level level){
        long now=level.getGameTime();for(var f:fields(level))if(f.active(now))return true;return false;
    }
    public static boolean canStart(ShenronBossEntity boss){
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        var f=own(boss);return !boss.isFinalRage()&&!boss.level().isClientSide&&TemporalDominion.valid(boss)
                &&(f==null||(!f.charging()&&!f.active(boss.level().getGameTime())));
    }
    private static synchronized void put(Level level,Field field){
        FIELDS.computeIfAbsent(level,k->new HashMap<>()).put(field.owner,field);
    }
    private static void save(ShenronBossEntity boss,Field f){
        var tag=boss.getPersistentData();tag.putBoolean(PRESENT,true);tag.putLong(CAST,f.castStart);
        tag.putLong(START,f.activeStart);tag.putLong(CENTER,f.center.asLong());
    }
    private static TemporalDomainPacket packet(Level level,Field f,boolean present){
        return new TemporalDomainPacket(level.dimension().location(),f.owner,f.center,f.castStart,f.activeStart,f.altarLayout,present);
    }
    private static void broadcast(ServerLevel level,Field f,boolean present){
        PacketDistributor.sendToPlayersInDimension(level,packet(level,f,present));
    }
    public static boolean beginCharge(ShenronBossEntity boss){
        if(!canStart(boss))return false;
        var level=(ServerLevel)boss.level();
        Field f=new Field(boss.getUUID(),boss.blockPosition().immutable(),level.getGameTime(),-1L,
                com.bich.shenron.world.altar.AltarEncounter.layout(boss));
        put(level,f);save(boss,f);broadcast(level,f,true);
        level.playSound(null,boss.blockPosition(),SoundEvents.BEACON_POWER_SELECT,SoundSource.HOSTILE,1.8F,.65F);
        return true;
    }
    /** Called by the Goal even under skill 23's extra substeps: 160 REAL server ticks. */
    public static int chargeTick(ShenronBossEntity boss){
        Field f=own(boss);if(f==null||!f.charging())return 0;
        long now=boss.level().getGameTime();int remaining=(int)Math.max(0,TemporalDomainClock.CAST-(now-f.castStart));
        if(remaining==0){
            Field active=new Field(f.owner,f.center,f.castStart,now,f.altarLayout);
            put(boss.level(),active);save(boss,active);broadcast((ServerLevel)boss.level(),active,true);
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(boss,"TEMPORAL_DOMAIN");
            ((ServerLevel)boss.level()).playSound(null,f.center,SoundEvents.BEACON_ACTIVATE,SoundSource.HOSTILE,3F,.5F);
        }
        return remaining;
    }
    private static synchronized void remove(Level level,UUID id){var m=FIELDS.get(level);if(m!=null){m.remove(id);if(m.isEmpty())FIELDS.remove(level);}}
    private static void stop(ServerLevel level,Field f){
        remove(level,f.owner);
        var owner=level.getEntity(f.owner);if(owner!=null)owner.getPersistentData().remove(PRESENT);
        broadcast(level,f,false);
    }
    public static void abort(ShenronBossEntity boss){Field f=own(boss);if(f!=null&&boss.level() instanceof ServerLevel l)stop(l,f);}
    public static void abortCharge(ShenronBossEntity boss){
        Field f=own(boss);if(f!=null&&f.charging()&&boss.level() instanceof ServerLevel level)stop(level,f);
    }
    public static synchronized void accept(Level level,TemporalDomainPacket packet){
        if(packet.present()){
            // Bound malformed timers; the normal activation/expiry clock is entirely local after sync.
            if(packet.castStart()<0 || packet.activeStart() < -1)return;
            put(level,new Field(packet.owner(),packet.center(),packet.castStart(),packet.activeStart(),packet.altarLayout()));
        }else remove(level,packet.owner());
    }
    private static void send(ServerPlayer player){
        for(var f:fields(player.level()))PacketDistributor.sendToPlayer(player,packet(player.level(),f,true));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){if(e.getEntity() instanceof ServerPlayer p)send(p);}
    @SubscribeEvent public static void joined(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel level)||!(e.getEntity() instanceof ShenronBossEntity boss))return;
        var t=boss.getPersistentData();if(!t.getBoolean(PRESENT))return;
        long start=t.getLong(START);
        if(!TemporalDominion.valid(boss)||!TemporalDomainClock.active(level.getGameTime(),start)){t.remove(PRESENT);return;}
        Field f=new Field(boss.getUUID(),BlockPos.of(t.getLong(CENTER)),t.getLong(CAST),start,
                com.bich.shenron.world.altar.AltarEncounter.layout(boss));
        put(level,f);broadcast(level,f,true);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel level)||!(e.getEntity() instanceof ShenronBossEntity boss))return;
        Field f=own(boss);if(f==null)return;
        remove(level,f.owner);broadcast(level,f,false);
        if(f.charging()||boss.getRemovalReason()!=Entity.RemovalReason.UNLOADED_TO_CHUNK)boss.getPersistentData().remove(PRESENT);
    }
    @SubscribeEvent public static synchronized void unload(LevelEvent.Unload e){FIELDS.remove(e.getLevel());}
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        Level level=e.getLevel();
        for(var f:fields(level)){
            if(level instanceof ServerLevel server){
                var owner=server.getEntity(f.owner);
                if(!(owner instanceof ShenronBossEntity boss)||!TemporalDominion.valid(boss)
                        ||(f.charging()&&level.getGameTime()-f.castStart>TemporalDomainClock.CAST+20)
                        ||(!f.charging()&&!f.active(level.getGameTime())))stop(server,f);
            }else if(!f.charging()&&level.getGameTime()>=f.activeStart+TemporalDomainClock.DURATION)remove(level,f.owner);
        }
    }
}
