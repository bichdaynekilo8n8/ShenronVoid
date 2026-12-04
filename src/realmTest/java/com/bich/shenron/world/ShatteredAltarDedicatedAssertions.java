package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ShatteredAltar;
import com.bich.shenron.world.altar.ShatteredAltarData;
import com.bich.shenron.world.altar.ShatteredAltarGeneration;
import com.bich.shenron.world.altar.VoidColosseum;
import com.bich.shenron.world.altar.ArenaBoundary;
import com.bich.shenron.world.altar.CovenantPillars;
import com.bich.shenron.world.city.ShatteredCityLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Opt-in checks against actual loaded server chunks, excluded from the release JAR. */
final class ShatteredAltarDedicatedAssertions {
    private static final Set<Block> REMOVED_FIXTURES=Set.of(Blocks.IRON_BARS,Blocks.BARREL,Blocks.BLAST_FURNACE,
            Blocks.BOOKSHELF,Blocks.CRAFTING_TABLE,Blocks.DARK_OAK_FENCE,Blocks.DARK_OAK_SLAB,Blocks.DARK_OAK_PLANKS,
            Blocks.DARK_OAK_LOG,Blocks.DARK_OAK_LEAVES,Blocks.GRINDSTONE,Blocks.HAY_BLOCK,Blocks.PURPLE_BANNER,
            Blocks.PURPLE_BED,Blocks.PURPLE_CARPET,Blocks.SMITHING_TABLE,Blocks.SOUL_LANTERN,Blocks.WITHER_ROSE);

    static void verify(ServerLevel level,int stage){
        var data=ShatteredAltarData.get(level);
        if(data.layoutVersion()==ShatteredAltar.VERSION){
            verifyLegacy(level,data);
            return;
        }
        int layout=data.layoutVersion();
        var arena=VoidColosseum.forLayout(layout);
        require(arena!=null,"Colosseum layout selected");
        boolean expanded=layout==VoidColosseum.VERSION;
        if(stage==0){
            verifyBlueprint(level,arena,layout);
            verifyOpenGates(level,expanded);
            verifyCornersAndSigil(level,expanded);
        }
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)
            require(data.version(x,z)==layout,"arrival generation receipt");
        require(level.getBlockState(BlockPos.ZERO).is(Blocks.BEDROCK),"real unbreakable core at origin");
        require(level.getBlockState(BlockPos.ZERO.above()).isAir(),"core is flush with the combat floor");
        require(level.getBlockState(new BlockPos(0,69,0)).isAir(),"no legacy arrival pad");
        var edit=new BlockPos(4,0,4);
        if(stage==0){
            require(level.getBlockState(edit).equals(arena.originalAt(edit)),"original combat floor placed");
            level.setBlock(edit,Blocks.GOLD_BLOCK.defaultBlockState(),18);
        }else require(level.getBlockState(edit).is(Blocks.GOLD_BLOCK),"edit survives complete restart");
        require(ShatteredAltarGeneration.generate(level,level.getChunk(0,0))==0,"generated chunk never replayed");
        require(level.getBlockState(edit).is(Blocks.GOLD_BLOCK),"idempotence preserves edits");
        for(int cx:expanded?new int[]{-9,8}:new int[]{-2,-3}){
            var chunk=level.getChunk(cx,0);
            ShatteredAltarGeneration.generate(level,chunk);
            require(data.version(cx,0)==layout,"remote receipt");
            require(arena.emit(cx,0,(pos,state)->
                    require(level.getBlockState(pos).equals(state),"chunk border or state differs at "+pos))>0,"remote module emitted");
        }
        int outside=expanded?-10:-6;
        var oldCourt=level.getChunk(outside,0);
        require(ShatteredAltarGeneration.generate(level,oldCourt)==0,"legacy court must not generate");
        require(level.getBlockState(new BlockPos(outside*16+9,3,6)).isAir(),"outside chunk stays void");
        require(data.version(outside,0)==0,"no receipt outside Colosseum");
        int clear=0;
        for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)
            if(arena.originalAt(new BlockPos(x,1,z)).isAir()
                    &&arena.originalAt(new BlockPos(x,4,z)).isAir()
                    &&UnknownRealm.safe(level,new Vec3(x+.5,1,z+.5)))clear++;
        require(clear>500,"open combat floor and headroom");

        var breaking=new BlockEvent.BreakEvent(level,BlockPos.ZERO,Blocks.BEDROCK.defaultBlockState(),null);
        ShatteredAltarGeneration.broken(breaking);
        require(breaking.isCanceled(),"core break is canceled");
        var explosion=new Explosion(level,null,0,0,0,1,false,Explosion.BlockInteraction.DESTROY,List.of(BlockPos.ZERO,edit));
        ShatteredAltarGeneration.exploded(new ExplosionEvent.Detonate(level,explosion,List.of()));
        require(!explosion.getToBlow().contains(BlockPos.ZERO)&&explosion.getToBlow().contains(edit),"explosion excludes only the core");

        Vec3 summon=new Vec3(0,1,0);
        // The command now starts the timed Covenant. Its full handoff is covered by the Covenant GameTest.
        var boss=AltarEncounter.summon(level,0);
        require(boss!=null&&boss.position().equals(summon)
                &&level.noBlockCollision(boss,boss.getBoundingBox()),"native summon fits above the core");
        boss.discard();
        ShenronMod.LOGGER.info("VOID_COLOSSEUM_PASS stage={} version={} clearCombatTiles={}",stage,data.layoutVersion(),clear);
    }
    private static void verifyLegacy(ServerLevel level,ShatteredAltarData data){
        require(data.version(0,0)==ShatteredAltar.VERSION,"legacy receipt retained");
        var core=BlockPos.ZERO;
        require(level.getBlockState(core).is(Blocks.BEDROCK),"legacy core retained");
        require(UnknownRealm.arrival(level).equals(core.above()),"legacy spawn retained");
        require(level.getBlockState(new BlockPos(4,-1,4)).is(Blocks.GOLD_BLOCK),"saved edit retained");
        int before=data.version(3,3);
        var chunk=level.getChunk(3,3);
        require(ShatteredAltarGeneration.generate(level,chunk)==0&&data.version(3,3)==before,
                "legacy save never receives a Colosseum module");
        var breaking=new BlockEvent.BreakEvent(level,core,Blocks.BEDROCK.defaultBlockState(),null);
        ShatteredAltarGeneration.broken(breaking);
        require(breaking.isCanceled(),"legacy core break is canceled");
        ShenronMod.LOGGER.info("VOID_COLOSSEUM_LEGACY_SAVE_PASS core=true editedBlock=true noUpgrade=true");
    }
    private static void verifyBlueprint(ServerLevel level,VoidColosseum blueprint,int layout){
        var order=new ArrayList<>(blueprint.occupiedChunks().stream().map(ChunkPos::new).toList());
        Collections.shuffle(order,new Random(21));
        var footprint=ArenaBoundary.forLayout(layout);
        var bounds=blueprint.bounds();
        boolean expanded=layout==VoidColosseum.VERSION;
        int radius=expanded?136:64;
        require(bounds.equals(new AABB(-radius,-5,-radius,radius,59,radius)),"actual blueprint bounds");
        int modules=0,blocks=0;
        for(var chunk:order){
            require(footprint.overlaps(chunk),"combat footprint includes each authored chunk");
            int count=blueprint.emit(chunk.x,chunk.z,(pos,state)->{
                require(pos.getX()>>4==chunk.x&&pos.getZ()>>4==chunk.z,"module stays inside its chunk");
                require(pos.getY()>=-5&&pos.getY()<=58&&!level.isOutsideBuildHeight(pos),"authored vertical bounds");
                require(blueprint.originalAt(pos).equals(state),"order-independent block lookup");
                require(footprint.contains(pos),"combat footprint includes each emitted block");
                require(!state.hasBlockEntity()&&!REMOVED_FIXTURES.contains(state.getBlock()),"arena is free of furnishings");
            });
            if(count>0)modules++;
            blocks+=count;
        }
        require(modules==(expanded?233:60)&&blocks==(expanded?597386:131013),"complete baked manifest");
        require(level.getEntitiesOfClass(ItemEntity.class,bounds).isEmpty(),"arena contains no dropped items");
        var pillars=CovenantPillars.forLayout(layout);
        require(pillars.size()==8&&pillars.stream().map(CovenantPillars.Pillar::crown).distinct().count()==8,
                "eight distinct Covenant crowns");
        for(var pillar:pillars)
            require(blueprint.originalAt(pillar.crown()).is(Blocks.SEA_LANTERN)
                    &&pillar.shaftBase()<pillar.crown().getY()&&pillar.shaftRadius()>=1.5,"crown and shaft geometry");
        if(expanded){
            verifyClearance(footprint);
            for(int x=-60;x<60;x++)for(int z=-60;z<60;z++)
                if((x+.5)*(x+.5)+(z+.5)*(z+.5)<60*60)
                    require(!blueprint.originalAt(new BlockPos(x,0,z)).isAir(),"continuous central combat floor");
            require(ArenaBoundary.visibleFrom(layout,new Vec3(128.5,1,.5),112)
                    &&!ArenaBoundary.visibleFrom(layout,new Vec3(128.5,100,.5),112),"edge visibility checks height");
        }
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++){
            var core=new BlockPos(x,0,z);
            require(VoidColosseum.core(core)&&level.getBlockState(core).is(Blocks.BEDROCK),"centered core across four chunks");
            require(level.getBlockState(core.above()).isAir()&&level.getBlockState(core.above(2)).isAir(),"decorative core removed");
        }
    }
    private static void verifyClearance(ArenaBoundary arena){
        var islands=new HashSet<ChunkPos>();
        var rotations=new HashSet<Integer>();
        for(int seed=0;seed<32;seed++){
            var plan=ShatteredCityLayout.plan(seed);
            rotations.add(plan.rotation());
            plan.placements().values().forEach(tiles->tiles.forEach(tile->{
                if(tile.cx()>=-13&&tile.cx()<13&&tile.cz()>=-13&&tile.cz()<13)
                    islands.add(new ChunkPos(tile.cx(),tile.cz()));
            }));
        }
        require(rotations.size()==4,"all Mosslorn rotations tested");
        double[] minimum={Double.POSITIVE_INFINITY};
        arena.forEachRow((z,first,last)->{
            for(var island:islands){
                int dx=Math.max(0,Math.max(island.getMinBlockX()-last-1,first-island.getMaxBlockX()-1));
                int dz=Math.max(0,Math.max(island.getMinBlockZ()-z-1,z-island.getMaxBlockZ()-1));
                minimum[0]=Math.min(minimum[0],dx*dx+dz*dz);
            }
        });
        require(minimum[0]==577,"actual horizontal clearance to an island chunk: "+Math.sqrt(minimum[0]));
    }
    private static BlockPos landmark(BlockPos authored,boolean expanded){
        if(!expanded)return authored;
        double x=authored.getX()+.5,z=authored.getZ()+.5;
        double edge=Math.max(Math.abs(x),Math.abs(z));
        double factor=(18+(edge-18)*118/46)/edge;
        return BlockPos.containing(x*factor,authored.getY(),z*factor);
    }
    private static void verifyCornersAndSigil(ServerLevel level,boolean expanded){
        for(int sx:new int[]{-1,1})for(int sz:new int[]{-1,1}){
            var corner=landmark(new BlockPos(sx>0?24:-25,0,sz*36),expanded);
            ShatteredAltarGeneration.generate(level,level.getChunkAt(corner));
            for(int y=1;y<=9;y++)require(level.getBlockState(corner.above(y)).isAir(),"open alcove headroom at "+corner);
            require(UnknownRealm.safe(level,Vec3.atBottomCenterOf(corner.above())),"solid arena pavement at "+corner);

            var rim=landmark(new BlockPos(sx>0?38:-39,12,sz>0?35:-36),expanded);
            ShatteredAltarGeneration.generate(level,level.getChunkAt(rim));
            require(!level.getBlockState(rim).isAir(),"original curved rim retained at "+rim);
        }
        for(BlockPos light:List.of(new BlockPos(0,0,12),new BlockPos(-1,0,-13),
                new BlockPos(9,0,0),new BlockPos(-10,0,-1),new BlockPos(1,0,0))){
            require(level.getBlockState(light).is(Blocks.PEARLESCENT_FROGLIGHT),"luminous sigil at "+light);
            require(level.getBlockState(light.above()).isAir(),"sigil stays flush at "+light);
        }
        require(level.getBlockState(BlockPos.ZERO).is(Blocks.BEDROCK),"protected focus inside sigil");
        ShenronMod.LOGGER.info("VOID_COLOSSEUM_CORNERS_AND_SIGIL_PASS corners=4 floor=0");
    }
    private static void verifyOpenGates(ServerLevel level,boolean expanded){
        for(Direction direction:Direction.Plane.HORIZONTAL){
            BlockPos gate=landmark(BlockPos.ZERO.relative(direction,52),expanded);
            Direction across=direction.getClockWise();
            int halfWidth=expanded?10:5;
            for(int span=-halfWidth;span<=halfWidth;span++){
                BlockPos lane=gate.relative(across,span);
                var chunk=level.getChunkAt(lane);
                ShatteredAltarGeneration.generate(level,chunk);
                for(int y=1;y<=10;y++){
                    require(level.getBlockState(lane.above(y)).isAir(),"blocked gate "+direction+" at "+lane.above(y));
                }
            }
            require(UnknownRealm.safe(level,Vec3.atBottomCenterOf(gate)),"walkable gate threshold "+direction);
        }
        ShenronMod.LOGGER.info("VOID_COLOSSEUM_OPEN_GATES_PASS gates=4 minimumWidth={} height=10",expanded?21:11);
    }
    private static void require(boolean condition,String message){if(!condition)throw new AssertionError("Void Colosseum: "+message);}
}
