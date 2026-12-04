package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ServerWorldTasks;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Chunk-local placement over the void generator; no neighbouring chunks are generated. */
@EventBusSubscriber(modid=ShenronMod.MODID)
public final class ShatteredAltarGeneration {
    private static final Map<ServerLevel,Set<Long>> PENDING=new WeakHashMap<>();
    private ShatteredAltarGeneration() { }
    @SubscribeEvent public static void loaded(ChunkEvent.Load event){
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(UnknownRealm.KEY)){
            ChunkPos pos=event.getChunk().getPos();
            // Load fires before FULL promotion, possibly off-thread. Check the saved layout on the server thread.
            ServerWorldTasks.enqueue(level,()->{
                var data=ShatteredAltarData.get(level);
                var arena=VoidColosseum.forLayout(data.layoutVersion());
                if(data.layoutVersion()==0||arena!=null&&arena.affects(pos.x,pos.z)&&data.version(pos.x,pos.z)==0)
                    PENDING.computeIfAbsent(level,key->new LinkedHashSet<>()).add(pos.toLong());
            });
        }
    }
    @SubscribeEvent public static void chunkUnloaded(ChunkEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(UnknownRealm.KEY)){
            long key=event.getChunk().getPos().toLong();
            ServerWorldTasks.enqueue(level,()->{var pending=PENDING.get(level);if(pending!=null)pending.remove(key);});
        }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        for(var entry:PENDING.entrySet())if(entry.getKey().getServer()==event.getServer()){
            ServerLevel level=entry.getKey();var iterator=entry.getValue().iterator();int budget=2;
            if(ShatteredAltarData.get(level).layoutVersion()==0)continue;
            while(budget>0&&iterator.hasNext()){
                var pos=new ChunkPos(iterator.next());
                var chunk=level.getChunkSource().getChunkNow(pos.x,pos.z);
                if(chunk!=null){iterator.remove();generate(level,chunk);budget--;}
                // Retain requests still waiting for FULL promotion. Unload cancels them.
            }
        }
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event){PENDING.remove(event.getLevel());}

    /** Only the four arrival chunks are explicitly requested, to keep entry safe and immediate. */
    public static void ensureArrival(ServerLevel level){
        if(!level.dimension().equals(UnknownRealm.KEY))throw new IllegalArgumentException("Wrong dimension");
        var data=ShatteredAltarData.get(level);
        if(!VoidColosseum.isColosseum(data.layoutVersion()))return;
        for(int cx=-1;cx<=0;cx++)for(int cz=-1;cz<=0;cz++)if(data.version(cx,cz)==0)
            generate(level,level.getChunk(cx,cz));
    }
    public static int generate(ServerLevel level,LevelChunk chunk){
        ChunkPos pos=chunk.getPos();
        if(!level.dimension().equals(UnknownRealm.KEY))return 0;
        var data=ShatteredAltarData.get(level);
        var arena=VoidColosseum.forLayout(data.layoutVersion());
        if(arena==null||!arena.affects(pos.x,pos.z)||data.version(pos.x,pos.z)>0)return 0;
        if(!level.getServer().isSameThread()||level.getChunkSource().getChunkNow(pos.x,pos.z)!=chunk)
            throw new IllegalStateException("Altar placement requires a loaded FULL chunk on the server thread");
        // A pristine chunk can also be a previously queued void chunk saved before placement.
        for(var section:chunk.getSections())if(!section.hasOnlyAir())return 0;
        if(arena.bounds().minY<level.getMinBuildHeight()||arena.bounds().maxY>level.getMaxBuildHeight())
            throw new IllegalStateException("Colosseum exceeds the dimension height");
        int count=arena.emit(pos.x,pos.z,(block,state)->{
            if(block.getX()>>4!=pos.x||block.getZ()>>4!=pos.z)throw new IllegalStateException("Cross-chunk altar write");
            level.setBlock(block,state,18);
        });
        chunk.setUnsaved(true);data.generated(pos.x,pos.z);
        return count;
    }
    @SubscribeEvent public static void broken(BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof ServerLevel level&&AltarReconstruction.protectedFromBreak(level,event.getPos(),event.getState()))event.setCanceled(true);
    }
    @SubscribeEvent public static void exploded(ExplosionEvent.Detonate event){
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(UnknownRealm.KEY))
            event.getAffectedBlocks().removeIf(pos->AltarReconstruction.inArena(level,pos)
                    &&AltarReconstruction.protectedFromBreak(level,pos,level.getBlockState(pos)));
    }
}
