package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ServerWorldTasks;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.StairsShape;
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

/** GD03A chunk-local placement over GD02's void generator; no neighbouring chunks are generated. */
@EventBusSubscriber(modid=ShenronMod.MODID)
public final class ShatteredAltarGeneration {
    private static final Map<ServerLevel,Set<Long>> PENDING=new WeakHashMap<>();
    private ShatteredAltarGeneration() { }
    @SubscribeEvent public static void loaded(ChunkEvent.Load event){
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(UnknownRealm.KEY)){
            ChunkPos pos=event.getChunk().getPos();
            if(ShatteredAltar.blueprint().affects(pos.x,pos.z))
                // Load fires before FULL promotion, possibly off-thread. Never touch a Level there.
                ServerWorldTasks.enqueue(level,()->PENDING.computeIfAbsent(level,key->new LinkedHashSet<>()).add(pos.toLong()));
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
        for(int cx=-1;cx<=0;cx++)for(int cz=-1;cz<=0;cz++)if(data.version(cx,cz)==0)
            generate(level,level.getChunk(cx,cz));
    }
    public static int generate(ServerLevel level,LevelChunk chunk){
        ChunkPos pos=chunk.getPos();
        if(!level.dimension().equals(UnknownRealm.KEY)||!ShatteredAltar.blueprint().affects(pos.x,pos.z))return 0;
        if(level.getChunkSource().getChunkNow(pos.x,pos.z)!=chunk)throw new IllegalStateException("Altar placement requires a loaded FULL chunk");
        var data=ShatteredAltarData.get(level);if(data.version(pos.x,pos.z)>0)return 0;
        // Migrate only the canonical GD02 bedrock test layer, within this permitted chunk.
        if(pos.x>=-1&&pos.x<=0&&pos.z>=-1&&pos.z<=0)
            for(int x=Math.max(-8,pos.getMinBlockX());x<=Math.min(8,pos.getMaxBlockX());x++)
                for(int z=Math.max(-8,pos.getMinBlockZ());z<=Math.min(8,pos.getMaxBlockZ());z++){
                    var old=new BlockPos(x,69,z);
                    if(chunk.getBlockState(old).is(Blocks.BEDROCK))level.setBlock(old,Blocks.AIR.defaultBlockState(),18);
                }
        int[] count={0};
        ShatteredAltar.blueprint().bake(pos.x,pos.z).emit((x,y,z,material,zone)->{
            if(x>>4!=pos.x||z>>4!=pos.z)throw new IllegalStateException("Cross-chunk altar write");
            level.setBlock(new BlockPos(x,y,z),States.BLOCKS[material.ordinal()],18);count[0]++;
        });
        chunk.setUnsaved(true);data.generated(pos.x,pos.z);
        return count[0];
    }
    private static boolean core(BlockPos pos){return Math.abs(pos.getX())<=16&&Math.abs(pos.getZ())<=16&&pos.getY()>=-16&&pos.getY()<=3
            &&ShatteredAltar.blueprint().originalAt(pos.getX(),pos.getY(),pos.getZ()).zone()==AltarGeometry.Zone.CORE;}
    @SubscribeEvent public static void broken(BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(UnknownRealm.KEY)&&core(event.getPos()))event.setCanceled(true);
    }
    @SubscribeEvent public static void exploded(ExplosionEvent.Detonate event){
        if(event.getLevel().dimension().equals(UnknownRealm.KEY))event.getAffectedBlocks().removeIf(ShatteredAltarGeneration::core);
    }
    private static final class States {
        private static final BlockState[] BLOCKS=create();
        private static BlockState[] create(){var materials=AltarGeometry.Material.values();var states=new BlockState[materials.length];
            for(var material:materials)states[material.ordinal()]=switch(material){
                case AIR -> Blocks.AIR.defaultBlockState();case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
                case BLACKSTONE -> Blocks.BLACKSTONE.defaultBlockState();case BLACKSTONE_BRICKS -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                case CRACKED_BLACKSTONE -> Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState();case BASALT -> Blocks.BASALT.defaultBlockState();
                case POLISHED_BASALT -> Blocks.POLISHED_BASALT.defaultBlockState();case STONE_BRICKS -> Blocks.STONE_BRICKS.defaultBlockState();
                case CRACKED_STONE -> Blocks.CRACKED_STONE_BRICKS.defaultBlockState();case COBBLESTONE -> Blocks.COBBLESTONE.defaultBlockState();
                case ANDESITE -> Blocks.ANDESITE.defaultBlockState();case CHISELED_STONE -> Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
                case STAIRS_NORTH,DARK_STAIRS_NORTH -> stairs(material,Direction.NORTH);
                case STAIRS_SOUTH,DARK_STAIRS_SOUTH -> stairs(material,Direction.SOUTH);
                case STAIRS_EAST,DARK_STAIRS_EAST -> stairs(material,Direction.EAST);
                case STAIRS_WEST,DARK_STAIRS_WEST -> stairs(material,Direction.WEST);
            };return states;}
        private static BlockState stairs(AltarGeometry.Material material,Direction direction){
            var block=material.name().startsWith("DARK_")?Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS:Blocks.STONE_BRICK_STAIRS;
            return block.defaultBlockState().setValue(StairBlock.FACING,direction).setValue(StairBlock.SHAPE,StairsShape.STRAIGHT);
        }
    }
}
