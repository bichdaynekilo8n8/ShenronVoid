package com.bich.shenron.combat;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Durable, bounded work queue. Never generates or force-loads chunks, drops loot, or spins waiting for light. */
public final class CelestialTerrain extends SavedData {
    private static final Factory<CelestialTerrain> FACTORY=new Factory<>(CelestialTerrain::new,CelestialTerrain::load);
    private final List<Job> jobs=new ArrayList<>();
    private final Set<Long> lighting=new HashSet<>();
    private static final class Job {
        UUID owner;BlockPos center;boolean cancelled;final LinkedHashMap<Long,Integer> chunks=new LinkedHashMap<>();
        Job(UUID owner,BlockPos p){this.owner=owner;center=p;}
    }
    public static CelestialTerrain get(ServerLevel level){return level.getDataStorage().computeIfAbsent(FACTORY,"shenronvoid_celestial_terrain");}
    public boolean pending(UUID owner){return jobs.stream().anyMatch(j->j.owner.equals(owner)&&!j.cancelled);}
    public void cancel(UUID owner) {
        // Stop destruction, but finish lighting for any slice already changed.
        for (Job job : List.copyOf(jobs)) if (job.owner.equals(owner)) {
            job.cancelled = true;
            job.chunks.entrySet().removeIf(entry -> entry.getValue() == 0);
            if (job.chunks.isEmpty()) jobs.remove(job);
            setDirty();
        }
    }
    public void enqueue(UUID owner,BlockPos center){
        if(pending(owner))return;
        Job job=new Job(owner,center);List<ChunkPos> positions=new ArrayList<>();
        for(int x=(center.getX()-256)>>4;x<=((center.getX()+256)>>4);x++)
            for(int z=(center.getZ()-256)>>4;z<=((center.getZ()+256)>>4);z++){
                ChunkPos p=new ChunkPos(x,z);
                if(minDistance(center,p.getMinBlockX(),center.getY(),p.getMinBlockZ(),p.getMaxBlockX(),center.getY(),p.getMaxBlockZ())<=65536)positions.add(p);
            }
        positions.sort(Comparator.comparingDouble(p->Math.pow(p.getMiddleBlockX()-center.getX(),2)+Math.pow(p.getMiddleBlockZ()-center.getZ(),2)));
        for(var p:positions)job.chunks.put(p.toLong(),0);
        jobs.add(job);setDirty();
    }
    private static double minDistance(BlockPos c,int x,int y,int z,int ex,int ey,int ez){
        double dx=Math.max(x-c.getX(),Math.max(0,c.getX()-ex)),dy=Math.max(y-c.getY(),Math.max(0,c.getY()-ey)),dz=Math.max(z-c.getZ(),Math.max(0,c.getZ()-ez));
        return dx*dx+dy*dy+dz*dz;
    }
    private static boolean inside(BlockPos c,int x,int y,int z,int ex,int ey,int ez){
        double dx=Math.max(Math.abs(x-c.getX()),Math.abs(ex-c.getX())),dy=Math.max(Math.abs(y-c.getY()),Math.abs(ey-c.getY())),dz=Math.max(Math.abs(z-c.getZ()),Math.abs(ez-c.getZ()));
        return dx*dx+dy*dy+dz*dz<=65536;
    }
    public void tick(ServerLevel level){
        if(jobs.isEmpty()||lighting.size()>=6)return;
        long deadline=System.nanoTime()+4_000_000L;int scans=0;
        outer:for(Job job:List.copyOf(jobs))for(var entry:new ArrayList<>(job.chunks.entrySet())){
            if (!jobs.contains(job)) break;
            if(System.nanoTime()>deadline||scans>=32768||lighting.size()>=6)break outer;
            ChunkPos cp=new ChunkPos(entry.getKey());
            LevelChunk chunk=level.getChunkSource().getChunkNow(cp.x,cp.z);if(chunk==null||lighting.contains(cp.toLong()))continue;
            int cursor=entry.getValue(),total=chunk.getSectionsCount()*4096;
            while(cursor<total&&scans<32768&&jobs.contains(job)&&!job.cancelled){
                int sectionIndex=cursor>>12,local=cursor&4095;
                var section=chunk.getSections()[sectionIndex];
                int sx=cp.getMinBlockX(),sy=level.getMinBuildHeight()+sectionIndex*16,sz=cp.getMinBlockZ();
                if(local==0){
                    if(section.hasOnlyAir()||minDistance(job.center,sx,sy,sz,sx+15,sy+15,sz+15)>65536){cursor+=4096;continue;}
                    if(inside(job.center,sx,sy,sz,sx+15,sy+15,sz+15)){
                        boolean[] safe={true};BlockPos probe=new BlockPos(sx,sy,sz);
                        section.getStates().getAll(state->{
                            if(!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")
                                    ||state.hasBlockEntity()||state.getDestroySpeed(level,probe)<0)safe[0]=false;
                        });
                        if(safe[0]){
                            chunk.getSections()[sectionIndex]=new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,Blocks.AIR.defaultBlockState(),PalettedContainer.Strategy.SECTION_STATES),section.getBiomes());
                            level.getChunkSource().getLightEngine().updateSectionStatus(SectionPos.of(sx>>4,sy>>4,sz>>4),true);
                            cursor+=4096;scans+=32;chunk.setUnsaved(true);continue;
                        }
                    }
                }
                int x=local&15,z=(local>>4)&15,y=(local>>8)&15;
                BlockPos pos=new BlockPos(sx+x,sy+y,sz+z);BlockState state=section.getBlockState(x,y,z);
                if(!state.isAir()&&pos.distSqr(job.center)<=65536&&state.getDestroySpeed(level,pos)>=0){
                    if(state.hasBlockEntity())chunk.removeBlockEntity(pos);
                    if(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft"))section.setBlockState(x,y,z,Blocks.AIR.defaultBlockState());
                    else level.setBlock(pos,Blocks.AIR.defaultBlockState(),48);
                    chunk.setUnsaved(true);
                }
                cursor++;scans++;
                if((scans&63)==0&&System.nanoTime()>deadline)break;
            }
            entry.setValue(cursor);setDirty();
            // A save/unload may happen between slices: never serialize stale heightmaps as correct lighting.
            Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
            chunk.initializeLightSources();chunk.setLightCorrect(false);
            if(cursor>=total||job.cancelled){
                // A negative cursor is a completion receipt, retained until asynchronous relighting finishes.
                entry.setValue(-1);lighting.add(cp.toLong());
                Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));chunk.initializeLightSources();
                var engine=level.getChunkSource().getLightEngine();
                ((com.bich.shenron.mixin.CelestialLightAccess)engine).shenron$clearChunkLight(cp);
                engine.waitForPendingTasks(cp.x,cp.z).thenCompose(v->engine.initializeLight(chunk,false)).thenCompose(c->engine.lightChunk(c,false)).whenComplete((c,error)->level.getServer().execute(()->{
                    lighting.remove(cp.toLong());
                    if(error!=null){job.chunks.put(cp.toLong(),0);setDirty();return;}
                    job.chunks.remove(cp.toLong());if(job.chunks.isEmpty())jobs.remove(job);setDirty();
                    if(level.getChunkSource().getChunkNow(cp.x,cp.z)==chunk){
                        var packet=new ClientboundLevelChunkWithLightPacket(chunk,engine,null,null);
                        for(var player:level.getChunkSource().chunkMap.getPlayers(cp,false))player.connection.send(packet);
                    }
                }));
            }
        }
    }
    private static CelestialTerrain load(CompoundTag tag,HolderLookup.Provider registries){
        var data=new CelestialTerrain();var list=tag.getList("Jobs",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){
            var n=list.getCompound(i);if(!n.hasUUID("Owner"))continue;
            Job job=new Job(n.getUUID("Owner"),BlockPos.of(n.getLong("Center")));job.cancelled=n.getBoolean("Cancelled");var chunks=n.getList("Chunks",Tag.TAG_COMPOUND);
            for(int j=0;j<chunks.size();j++){var c=chunks.getCompound(j);job.chunks.put(c.getLong("Pos"),Math.max(0,c.getInt("Cursor")));}
            if(!job.chunks.isEmpty())data.jobs.add(job);
        }return data;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        ListTag list=new ListTag();for(Job job:jobs){var n=new CompoundTag();n.putUUID("Owner",job.owner);n.putLong("Center",job.center.asLong());n.putBoolean("Cancelled",job.cancelled);ListTag chunks=new ListTag();
            job.chunks.forEach((key,cursor)->{var c=new CompoundTag();c.putLong("Pos",key);c.putInt("Cursor",Math.max(0,cursor));chunks.add(c);});n.put("Chunks",chunks);list.add(n);
        }tag.put("Jobs",list);return tag;
    }
}
