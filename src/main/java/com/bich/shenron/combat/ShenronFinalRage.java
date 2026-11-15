package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.util.*;

/** Final rage advances once per real level tick, including under time-domain slowdowns. */
@EventBusSubscriber(modid="shenronvoid")
public final class ShenronFinalRage {
    private static final Map<ServerLevel,Set<UUID>> ACTIVE=new WeakHashMap<>();
    private static final net.minecraft.server.level.TicketType<UUID> TICKET=
            net.minecraft.server.level.TicketType.create("shenron_final_rage",UUID::compareTo,60);
    private static final Map<ServerLevel,Map<UUID,net.minecraft.world.level.ChunkPos>> TICKETS=new WeakHashMap<>();
    private ShenronFinalRage(){ }
    private static void ticket(ShenronBossEntity b,boolean refresh){
        if(!(b.level() instanceof ServerLevel level))return;
        var tickets=TICKETS.computeIfAbsent(level,k->new HashMap<>());
        var current=new net.minecraft.world.level.ChunkPos(b.blockPosition());var previous=tickets.get(b.getUUID());
        if(refresh||!current.equals(previous)||level.getGameTime()%20==0){
            level.getChunkSource().addRegionTicket(TICKET,current,2,b.getUUID());tickets.put(b.getUUID(),current);
            if(previous!=null&&!previous.equals(current))level.getChunkSource().removeRegionTicket(TICKET,previous,2,b.getUUID());
        }
    }
    private static void release(ServerLevel level,UUID id){
        var tickets=TICKETS.get(level);if(tickets==null)return;var chunk=tickets.remove(id);
        if(chunk!=null)level.getChunkSource().removeRegionTicket(TICKET,chunk,2,id);
        if(tickets.isEmpty())TICKETS.remove(level);
    }
    public static void track(ShenronBossEntity b){if(b.level() instanceof ServerLevel l){ACTIVE.computeIfAbsent(l,k->new HashSet<>()).add(b.getUUID());ticket(b,true);}}
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        if(!(e.getLevel() instanceof ServerLevel l))return;var ids=ACTIVE.get(l);if(ids==null)return;
        for(UUID id:List.copyOf(ids)){
            // Tracking can briefly stop without an unload (section/visibility changes).
            if (!(l.getEntity(id) instanceof ShenronBossEntity b)) continue;
            if (!b.isFinalRage()) { ids.remove(id); release(l,id); continue; }
            // Keep this one combatant simulating for its bounded 400-tick lease, even if a player runs away.
            ticket(b,false);
            b.advanceFinalRage();
            if(!b.isFinalRage()){ids.remove(id);release(l,id);}
            if(l.getGameTime()%4==0&&b.isFinalRage())l.sendParticles(ParticleTypes.FLAME,b.getX(),b.getY()+1.3,b.getZ(),8,.75,1,.75,.035);
        }
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){if(e.getEntity() instanceof ShenronBossEntity b&&b.isFinalRage())track(b);}
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){if(e.getEntity().isRemoved() && e.getLevel() instanceof ServerLevel l){
        UUID id=e.getEntity().getUUID();var ids=ACTIVE.get(l);if(ids!=null)ids.remove(id);
        ServerWorldTasks.enqueue(l,()->{
            // A same-tick NBT reload may already have renewed the same UUID's lease.
            if(!(l.getEntity(id) instanceof ShenronBossEntity restored)||!restored.isFinalRage())release(l,id);
        });
    }}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){ACTIVE.remove(e.getLevel());TICKETS.remove(e.getLevel());}
}
