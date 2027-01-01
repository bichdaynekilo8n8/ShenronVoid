package com.bich.shenron.world.fracture;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.*;

/** One chunk, split into section palettes. Index zero is outside the volume, including on restore. */
final class DomainSnapshot {
    final ChunkPos pos;
    final DomainLayout layout;
    final int bottom;
    final int[] high = new int[256], roof = new int[256];
    final byte[] design;
    final ArrayList<BlockState> palette = new ArrayList<>();
    final int[][] original;
    private final Map<BlockPos,CompoundTag> entities = new HashMap<>();
    private final Map<BlockPos,Integer> poi = new HashMap<>();
    private ListTag blocks, fluids;
    private static final net.minecraft.tags.TagKey<Block> PROTECTED=net.minecraft.tags.TagKey.create(
            Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("shenronvoid","domain_protected"));
    private static final DomainLayout.Tile[] TILES = DomainLayout.Tile.values();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    boolean changed, started;

    DomainSnapshot(DomainLayout layout, ChunkPos pos) {
        this.layout=layout;
        this.pos=pos;
        bottom=layout.floor()-layout.thickness();
        original=new int[((bottom&15)+layout.height()+15)>>4][];
        design=new byte[layout.height()*256];
        palette.add(null);
    }

    void plan() {
        DomainLayout.Brush brush=(beat,x,y,z,tile)->design[((y+layout.thickness())<<8)
                | ((z+layout.z()&15)<<4) | (x+layout.x()&15)]=(byte)(tile.ordinal()+1);
        for(int k=0;k<256;k++) {
            int x=pos.getMinBlockX()+(k&15)-layout.x(), z=pos.getMinBlockZ()+(k>>4)-layout.z();
            double distance=Math.hypot(x+.5,z+.5);
            if(distance>layout.radius()) continue;
            high[k]=layout.outerRoof(distance)+layout.thickness();
            roof[k]=distance>layout.inner()?0:layout.roof(distance)+layout.thickness();
            layout.paint(x,z,brush);
        }
    }

    private int index(int k,int y) { return (((bottom+y)&15)<<8)|k; }
    private int section(int y) { return ((bottom&15)+y)>>4; }
    private BlockPos at(int k,int y) { return cursor.set(pos.getMinBlockX()+(k&15),bottom+y,pos.getMinBlockZ()+(k>>4)); }
    private boolean contains(BlockPos p) {
        int k=(p.getX()&15)|((p.getZ()&15)<<4);
        return p.getY()>=bottom && p.getY()<bottom+high[k];
    }
    private BlockState original(int k,int y) {
        return palette.get(original[section(y)][index(k,y)]);
    }
    private BlockState target(int k,int y) {
        int tile=design[(y<<8)|k];
        if(tile!=0) return DomainBlocks.state(TILES[tile-1]);
        return DomainGenerator.structure(layout,y,roof[k]);
    }
    // The available occupancy predicates cannot return the exact ticket count needed by rollback.
    @SuppressWarnings("deprecation")
    private static int freePoiTickets(PoiManager manager, BlockPos pos) {
        return manager.getFreeTickets(pos);
    }

    private static void require(boolean ok,Object at) {
        if(!ok) throw new IllegalStateException("Unsafe domain snapshot at "+at);
    }

    CompoundTag capture(ServerLevel level,LevelChunk chunk) {
        var lookup=new IdentityHashMap<BlockState,Integer>();
        var names=new ListTag();
        var data=new CompoundTag();
        data.putLong("Chunk",pos.toLong());
        for(int k=0;k<256;k++) for(int y=0;y<high[k];y++) {
            var p=at(k,y);
            var state=chunk.getBlockState(p);
            Integer id=lookup.get(state);
            if(id==null) {
                require(!state.is(PROTECTED) && !state.is(Blocks.BEDROCK) && !state.is(Blocks.MOVING_PISTON)
                        && !state.is(Blocks.REINFORCED_DEEPSLATE),p);
                require(state.getDestroySpeed(level,p)>=0 && !state.is(Blocks.NETHER_PORTAL),p);
                names.add(NbtUtils.writeBlockState(state));
                id=palette.size();
                palette.add(state);
                lookup.put(state,id);
            }
            int sy=section(y);
            if(original[sy]==null) original[sy]=new int[4096];
            original[sy][index(k,y)]=id;
            if(state.hasBlockEntity()) {
                if(state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE)
                        !=net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
                    var other=p.relative(ChestBlock.getConnectedDirection(state));
                    require(layout.contains(other.getX(),other.getY(),other.getZ()),p);
                }
                var be=chunk.getBlockEntity(p);
                require(be!=null && !be.isRemoved(),p);
                var tag=be.saveWithFullMetadata(level.registryAccess());
                var copy=BlockEntity.loadStatic(p.immutable(),state,tag.copy(),level.registryAccess());
                require(copy!=null && tag.equals(copy.saveWithFullMetadata(level.registryAccess())),p);
                entities.put(p.immutable(),tag);
            }
            if(PoiTypes.forState(state).isPresent() && level.getPoiManager().getType(p).isPresent())
                poi.put(p.immutable(),freePoiTickets(level.getPoiManager(), p));
        }
        var bes=new ListTag();
        entities.values().forEach(bes::add);
        data.put("BE",bes);
        var points=new ListTag();
        poi.forEach((p,n)->{
            var t=new CompoundTag();
            t.putLong("Pos",p.asLong()); t.putInt("Free",n); points.add(t);
        });
        data.put("Poi",points);
        data.put("Palette",names);
        for(int i=0;i<original.length;i++) if(original[i]!=null) data.putIntArray("S"+i,original[i]);
        blocks=saveTicks((LevelChunkTicks<Block>)chunk.getBlockTicks(),BuiltInRegistries.BLOCK,level.getGameTime());
        fluids=saveTicks((LevelChunkTicks<Fluid>)chunk.getFluidTicks(),BuiltInRegistries.FLUID,level.getGameTime());
        data.put("Blocks",blocks);
        data.put("Fluids",fluids);
        return data;
    }

    private <T> ListTag saveTicks(LevelChunkTicks<T> ticks,Registry<T> registry,long now) {
        ListTag saved=new ListTag();
        ticks.getAll().filter(t->contains(t.pos())).sorted(ScheduledTick.DRAIN_ORDER).forEach(t->
                saved.add(SavedTick.saveTick(t,b->registry.getKey(b).toString(),now)));
        return saved;
    }

    void load(ServerLevel level,CompoundTag data) {
        require(data.getLong("Chunk")==pos.toLong(),pos);
        palette.clear(); palette.add(null);
        for(var entry:data.getList("Palette",Tag.TAG_COMPOUND)) {
            var state=NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK),(CompoundTag)entry);
            require(NbtUtils.writeBlockState(state).equals(entry),entry);
            palette.add(state);
        }
        for(int i=0;i<original.length;i++) original[i]=data.getIntArray("S"+i);
        for(int k=0;k<256;k++) for(int y=0;y<high[k];y++) require(original(k,y)!=null,pos);
        for(var entry:data.getList("BE",Tag.TAG_COMPOUND)) {
            var t=(CompoundTag)entry;
            entities.put(BlockEntity.getPosFromTag(t),t);
        }
        for(var entry:data.getList("Poi",Tag.TAG_COMPOUND)) {
            var t=(CompoundTag)entry;
            poi.put(BlockPos.of(t.getLong("Pos")),t.getInt("Free"));
        }
        blocks=data.getList("Blocks",Tag.TAG_COMPOUND);
        fluids=data.getList("Fluids",Tag.TAG_COMPOUND);
    }

    void clearTicks(LevelChunk chunk) {
        ((LevelChunkTicks<Block>)chunk.getBlockTicks()).removeIf(t->contains(t.pos()));
        ((LevelChunkTicks<Fluid>)chunk.getFluidTicks()).removeIf(t->contains(t.pos()));
    }

    void apply(ServerLevel level,LevelChunk chunk,int k,int lo,int hi,boolean restore) {
        if(!started) {
            clearTicks(chunk);
            started=true;
        }
        for(int y=lo;y<hi;y++) {
            BlockPos p=at(k,y);
            BlockState next=restore?original(k,y):target(k,y);
            var section=chunk.getSection(level.getSectionIndex(p.getY()));
            int x=k&15,z=k>>4,h=p.getY()&15;
            var old=section.getBlockState(x,h,z);
            if(next==old && !old.hasBlockEntity()) continue;
            if(old.hasBlockEntity()) chunk.removeBlockEntity(p);
            if(PoiTypes.forState(old).isPresent()) level.getPoiManager().remove(p.immutable());
            boolean empty=section.hasOnlyAir();
            section.setBlockState(x,h,z,next);
            if(empty!=section.hasOnlyAir()) level.getChunkSource().getLightEngine()
                    .updateSectionStatus(SectionPos.of(p),section.hasOnlyAir());
            for(var map:chunk.getHeightmaps()) map.getValue().update(x,p.getY(),z,next);
            if(next.hasBlockEntity()) {
                var be=restore?BlockEntity.loadStatic(p.immutable(),next,entities.get(p).copy(),level.registryAccess())
                        :((EntityBlock)next.getBlock()).newBlockEntity(p.immutable(),next);
                require(be!=null,p);
                chunk.addAndRegisterBlockEntity(be);
            }
            changed=true;
        }
        if(changed) chunk.setUnsaved(true);
    }

    void finish(ServerLevel level,LevelChunk chunk,boolean restore) {
        if(restore) {
            clearTicks(chunk);
            for(var entry:poi.entrySet()) {
                BlockPos p=entry.getKey();
                var type=PoiTypes.forState(chunk.getBlockState(p)).orElseThrow();
                var manager=level.getPoiManager();
                if(manager.getType(p).isPresent()) manager.remove(p);
                manager.add(p,type);
                for(int i=type.value().maxTickets();i>entry.getValue();i--)
                    require(manager.take(type::equals,(t,at)->at.equals(p),p,1).isPresent(),p);
                require(freePoiTickets(manager, p)==entry.getValue(),p);
            }
            restoreTicks(level,blocks,BuiltInRegistries.BLOCK,level.getBlockTicks());
            restoreTicks(level,fluids,BuiltInRegistries.FLUID,level.getFluidTicks());
        }
        for(int k=0;k<256;k++) for(int y=0;y<high[k];y++) {
            var p=at(k,y);
            require(chunk.getBlockState(p)==(restore?original(k,y):target(k,y)),p);
        }
        if(restore) entities.forEach((p,t)->{
            var be=chunk.getBlockEntity(p);
            require(be!=null && t.equals(be.saveWithFullMetadata(level.registryAccess())),p);
        });
        chunk.initializeLightSources();
        chunk.setLightCorrect(false);
        chunk.setUnsaved(true);
    }

    private <T> void restoreTicks(ServerLevel level,ListTag list,Registry<T> registry,LevelTicks<T> ticks) {
        for(var tag:list) {
            var tick=SavedTick.loadTick((CompoundTag)tag,id->registry.getOptional(ResourceLocation.parse(id))).orElseThrow();
            ticks.schedule(tick.unpack(level.getGameTime(),level.nextSubTickCount()));
            require(ticks.hasScheduledTick(tick.pos(),tick.type()),tick.pos());
        }
    }
}
