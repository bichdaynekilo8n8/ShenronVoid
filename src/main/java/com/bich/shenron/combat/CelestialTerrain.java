package com.bich.shenron.combat;

import com.bich.shenron.world.altar.AltarReconstruction;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Durable bounded queue, including asynchronously loaded/generated chunks; no loot or blocking light waits. */
public final class CelestialTerrain extends SavedData {
    private static final Factory<CelestialTerrain> FACTORY=new Factory<>(CelestialTerrain::new,CelestialTerrain::load);
    private final List<Job> jobs=new ArrayList<>();
    private final Set<Long> lighting=new HashSet<>();
    private static final TicketType<ChunkPos> TICKET=TicketType.create("shenron_celestial",Comparator.comparingLong(ChunkPos::toLong));
    private final Set<Long> held=new HashSet<>(),loading=new HashSet<>();
    private final Map<Long,Long> retryAfter=new HashMap<>();
    private boolean closed;
    private static final class Job {
        UUID owner;BlockPos center;boolean cancelled,warned,arena;long started=-1;final LinkedHashMap<Long,Integer> chunks=new LinkedHashMap<>();
        final Map<Long,Integer> altarProgress=new HashMap<>();
        Job(UUID owner,BlockPos p){this.owner=owner;center=p;}
    }
    public static CelestialTerrain get(ServerLevel level){return level.getDataStorage().computeIfAbsent(FACTORY,"shenronvoid_celestial_terrain");}
    public boolean pending(UUID owner){return jobs.stream().anyMatch(j->j.owner.equals(owner)&&!j.cancelled);}
    public int remainingChunks(UUID owner){return jobs.stream().filter(j->j.owner.equals(owner)).mapToInt(j->j.chunks.size()).sum();}
    public void releaseTickets(ServerLevel level){
        closed=true;
        for(long key:held){var cp=new ChunkPos(key);level.getChunkSource().removeRegionTicket(TICKET,cp,0,cp);}
        held.clear();loading.clear();retryAfter.clear();lighting.clear();
    }
    private void releaseChunk(ServerLevel level,long key){
        if(jobs.stream().anyMatch(j->j.chunks.containsKey(key)))return;
        if(held.remove(key)){var cp=new ChunkPos(key);level.getChunkSource().removeRegionTicket(TICKET,cp,0,cp);}
        retryAfter.remove(key);
    }
    private void request(ServerLevel level,ChunkPos cp){
        long key=cp.toLong();
        if(closed||loading.contains(key)||loading.size()>=4||held.size()>=12||level.getGameTime()<retryAfter.getOrDefault(key,0L))return;
        held.add(key);loading.add(key);
        var source=level.getChunkSource();source.addRegionTicket(TICKET,cp,0,cp);
        source.getChunkFuture(cp.x,cp.z,net.minecraft.world.level.chunk.status.ChunkStatus.FULL,true)
                .whenComplete((result,error)->level.getServer().execute(()->{
                    if(closed)return;
                    loading.remove(key);
                    if(jobs.stream().noneMatch(j->j.chunks.containsKey(key))){
                        held.remove(key);source.removeRegionTicket(TICKET,cp,0,cp);retryAfter.remove(key);return;
                    }
                    if(error!=null||source.getChunkNow(cp.x,cp.z)==null){
                        held.remove(key);source.removeRegionTicket(TICKET,cp,0,cp);
                        retryAfter.put(key,level.getGameTime()+100);
                        com.bich.shenron.ShenronMod.LOGGER.warn("Celestial chunk {} deferred; durable job will retry",cp,error);
                    }else releaseChunk(level,key);
                }));
    }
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
        enqueue(owner,center,null);
    }
    public void enqueue(UUID owner,BlockPos center,ServerLevel arena){
        if(pending(owner))return;
        Job job=new Job(owner,center);List<ChunkPos> positions=new ArrayList<>();
        job.arena=arena!=null;
        ArenaBoundary footprint=arena==null?null:AltarEncounter.boundary(arena);
        if(job.arena&&footprint==null)return;
        for(int x=(center.getX()-256)>>4;x<=((center.getX()+256)>>4);x++)
            for(int z=(center.getZ()-256)>>4;z<=((center.getZ()+256)>>4);z++){
                ChunkPos p=new ChunkPos(x,z);
                if(footprint!=null&&(!footprint.overlaps(p)||!AltarReconstruction.hasBlueprintInChunk(arena,x,z)))continue;
                if(minDistance(center,p.getMinBlockX(),center.getY(),p.getMinBlockZ(),p.getMaxBlockX(),center.getY(),p.getMaxBlockZ())<=65536)positions.add(p);
            }
        positions.sort(Comparator.comparingDouble(p->Math.pow(p.getMiddleBlockX()-center.getX(),2)+Math.pow(p.getMiddleBlockZ()-center.getZ(),2)));
        for(var p:positions)job.chunks.put(p.toLong(),0);
        if(!job.chunks.isEmpty()){jobs.add(job);setDirty();}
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
        if(closed)return;
        for(long key:List.copyOf(held))releaseChunk(level,key);
        if(jobs.isEmpty()||lighting.size()>=6)return;
        for(Job job:jobs){
            if(job.started<0){job.started=level.getGameTime();setDirty();}
            if(!job.cancelled&&!job.warned&&level.getGameTime()-job.started>=120){
                job.warned=true;setDirty();
                com.bich.shenron.ShenronMod.LOGGER.warn("Celestial terrain for {} continues beyond the 28s wave: {} chunks remain. Work is saved and will not be skipped.",job.owner,job.chunks.size());
            }
        }
        long deadline=System.nanoTime()+4_000_000L;int scans=0,fastSections=0,requests=0;
        outer:for(Job job:List.copyOf(jobs))for(var entry:new ArrayList<>(job.chunks.entrySet())){
            if (!jobs.contains(job)) break;
            if(System.nanoTime()>deadline||scans>=32768||lighting.size()>=6)break outer;
            ChunkPos cp=new ChunkPos(entry.getKey());
            if(lighting.contains(cp.toLong()))continue;
            if(level.getGameTime()<retryAfter.getOrDefault(cp.toLong(),0L))continue;
            LevelChunk chunk=level.getChunkSource().getChunkNow(cp.x,cp.z);
            if(chunk==null){if(requests++<4)request(level,cp);continue;}
            if(!held.contains(cp.toLong())){
                if(held.size()>=12)continue;
                held.add(cp.toLong());level.getChunkSource().addRegionTicket(TICKET,cp,0,cp);
            }
            int cursor=entry.getValue(),total=chunk.getSectionsCount()*4096;
            boolean altarChunk=AltarReconstruction.hasBlueprintInChunk(level,cp.x,cp.z);
            ArenaBoundary footprint=job.arena?AltarEncounter.boundary(level):null;
            int altarProgress=job.altarProgress.getOrDefault(cp.toLong(),0);
            while(cursor<total&&scans<32768&&jobs.contains(job)&&!job.cancelled){
                int sectionIndex=cursor>>12,local=cursor&4095;
                var section=chunk.getSections()[sectionIndex];
                int sx=cp.getMinBlockX(),sy=level.getMinBuildHeight()+sectionIndex*16,sz=cp.getMinBlockZ();
                // Arena sections can contain protected and recoverable blocks in the same palette.
                boolean altarSection=altarChunk&&AltarReconstruction.mayContainBlueprintInSection(level,cp.x,cp.z,sy);
                if(local==0){
                    if(section.hasOnlyAir()||minDistance(job.center,sx,sy,sz,sx+15,sy+15,sz+15)>65536
                            ||job.arena&&(footprint==null||!footprint.overlapsSection(sy)||!altarSection)){cursor+=4096;continue;}
                    if(!job.arena&&!altarSection&&!com.bich.shenron.world.fracture.DomainBoundary.overlaps(level,sx,sy,sz)&&fastSections<128&&inside(job.center,sx,sy,sz,sx+15,sy+15,sz+15)){
                        boolean[] safe={true};BlockPos probe=new BlockPos(sx,sy,sz);
                        section.getStates().getAll(state->{
                            if(!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")
                                    ||state.hasBlockEntity()||PoiTypes.forState(state).isPresent()
                                    ||!breakable(state,level,probe))safe[0]=false;
                        });
                        if(safe[0]){
                            chunk.getSections()[sectionIndex]=new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY,Blocks.AIR.defaultBlockState(),PalettedContainer.Strategy.SECTION_STATES),section.getBiomes());
                            level.getChunkSource().getLightEngine().updateSectionStatus(SectionPos.of(sx>>4,sy>>4,sz>>4),true);
                            cursor+=4096;scans+=32;fastSections++;chunk.setUnsaved(true);
                            if(System.nanoTime()>deadline)break;
                            continue;
                        }
                    }
                }
                int x=local&15,z=(local>>4)&15,y=(local>>8)&15;
                BlockPos pos=new BlockPos(sx+x,sy+y,sz+z);BlockState state=section.getBlockState(x,y,z);
                if(!state.isAir()&&!com.bich.shenron.world.fracture.DomainBoundary.protectedCell(level,pos)&&pos.distSqr(job.center)<=65536&&breakable(state,level,pos)){
                    if(job.arena){
                        if(footprint!=null&&footprint.contains(pos)&&AltarReconstruction.isBlueprintPosition(level,pos)
                                &&cursor>=altarProgress)
                            level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                    }else if(altarSection&&AltarReconstruction.isBlueprintPosition(level,pos)){
                        // The normal world write preserves core protection and reserves a repair at the moment of damage.
                        if(cursor>=altarProgress)level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                    }else{
                        if(state.hasBlockEntity())chunk.removeBlockEntity(pos);
                        if(PoiTypes.forState(state).isPresent())level.getPoiManager().remove(pos);
                        // Direct section writes intentionally bypass onRemove/drop/explosion hooks.
                        section.setBlockState(x,y,z,Blocks.AIR.defaultBlockState());
                        chunk.setUnsaved(true);
                    }
                }
                cursor++;scans++;
                if((scans&63)==0&&System.nanoTime()>deadline)break;
            }
            if(altarChunk&&cursor>altarProgress)job.altarProgress.put(cp.toLong(),cursor);
            entry.setValue(cursor);setDirty();
            // A save/unload may happen between slices: never serialize stale heightmaps as correct lighting.
            Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));
            chunk.initializeLightSources();chunk.setLightCorrect(false);
            if(cursor>=total||job.cancelled){
                if(chunk.getBlockTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<Block> ticks)
                    ticks.removeIf(t->chunk.getBlockState(t.pos()).isAir());
                if(chunk.getFluidTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<net.minecraft.world.level.material.Fluid> ticks)
                    ticks.removeIf(t->chunk.getBlockState(t.pos()).isAir());
                // A negative cursor is a completion receipt, retained until asynchronous relighting finishes.
                entry.setValue(-1);lighting.add(cp.toLong());
                Heightmap.primeHeightmaps(chunk,EnumSet.allOf(Heightmap.Types.class));chunk.initializeLightSources();
                var engine=level.getChunkSource().getLightEngine();
                ((com.bich.shenron.mixin.CelestialLightAccess)engine).shenron$clearChunkLight(cp);
                engine.waitForPendingTasks(cp.x,cp.z).thenCompose(v->engine.initializeLight(chunk,false)).thenCompose(c->engine.lightChunk(c,false)).whenComplete((c,error)->level.getServer().execute(()->{
                    if(closed)return;
                    lighting.remove(cp.toLong());
                    if(error!=null){
                        job.chunks.put(cp.toLong(),0);retryAfter.put(cp.toLong(),level.getGameTime()+100);setDirty();
                        com.bich.shenron.ShenronMod.LOGGER.warn("Celestial relight for {} failed; preserving chunk work for retry",cp,error);return;
                    }
                    job.chunks.remove(cp.toLong());job.altarProgress.remove(cp.toLong());if(job.chunks.isEmpty()){
                        jobs.remove(job);
                        com.bich.shenron.ShenronMod.LOGGER.info("Celestial terrain {} for {} in {} ticks after impact",job.cancelled?"cancel cleanup finished":"completed",job.owner,level.getGameTime()-job.started);
                    }setDirty();releaseChunk(level,cp.toLong());
                    if(level.getChunkSource().getChunkNow(cp.x,cp.z)==chunk){
                        var packet=new ClientboundLevelChunkWithLightPacket(chunk,engine,null,null);
                        for(var player:level.getChunkSource().chunkMap.getPlayers(cp,false))player.connection.send(packet);
                    }
                }));
            }
        }
    }
    static boolean breakable(BlockState state,ServerLevel level,BlockPos pos){
        return !state.is(Blocks.BEDROCK)&&!state.is(Blocks.BARRIER)&&state.getDestroySpeed(level,pos)>=0;
    }
    private static CelestialTerrain load(CompoundTag tag,HolderLookup.Provider registries){
        var data=new CelestialTerrain();var list=tag.getList("Jobs",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){
            var n=list.getCompound(i);if(!n.hasUUID("Owner"))continue;
            Job job=new Job(n.getUUID("Owner"),BlockPos.of(n.getLong("Center")));job.cancelled=n.getBoolean("Cancelled");job.arena=n.getBoolean("Arena");
            job.started=n.contains("Started")?n.getLong("Started"):-1;job.warned=n.getBoolean("Warned");var chunks=n.getList("Chunks",Tag.TAG_COMPOUND);
            // Chunk IO and SavedData IO are separate. Recheck unfinished chunks
            // after reload instead of trusting a cursor newer than the chunk's disk save.
            for(int j=0;j<chunks.size();j++){
                var c=chunks.getCompound(j);long key=c.getLong("Pos");job.chunks.put(key,0);
                if(c.contains("AltarCursor"))job.altarProgress.put(key,c.getInt("AltarCursor"));
            }
            if(!job.chunks.isEmpty())data.jobs.add(job);
        }return data;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        ListTag list=new ListTag();for(Job job:jobs){var n=new CompoundTag();n.putUUID("Owner",job.owner);n.putLong("Center",job.center.asLong());n.putBoolean("Cancelled",job.cancelled);n.putBoolean("Arena",job.arena);n.putLong("Started",job.started);n.putBoolean("Warned",job.warned);ListTag chunks=new ListTag();
            job.chunks.forEach((key,cursor)->{
                var c=new CompoundTag();c.putLong("Pos",key);c.putInt("Cursor",Math.max(0,cursor));
                if(job.altarProgress.containsKey(key))c.putInt("AltarCursor",job.altarProgress.get(key));
                chunks.add(c);
            });n.put("Chunks",chunks);list.add(n);
        }tag.put("Jobs",list);return tag;
    }
}
