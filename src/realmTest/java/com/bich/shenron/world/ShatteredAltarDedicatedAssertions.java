package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.ShatteredAltar;
import com.bich.shenron.world.altar.ShatteredAltarData;
import com.bich.shenron.world.altar.ShatteredAltarGeneration;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Opt-in checks against actual loaded server chunks, excluded from the release JAR. */
final class ShatteredAltarDedicatedAssertions {
    static void verify(ServerLevel level,int stage){
        var data=ShatteredAltarData.get(level);
        for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)
            require(data.version(x,z)==ShatteredAltar.VERSION,"arrival generation receipt");
        require(level.getBlockState(BlockPos.ZERO).is(Blocks.BEDROCK),"real unbreakable core at origin");
        require(level.getBlockState(new BlockPos(0,69,0)).isAir(),"legacy GD02 arrival floor removed");
        var edit=new BlockPos(4,-1,4);
        if(stage==0){
            require(level.getBlockState(edit).is(Blocks.BEDROCK),"original support placed");
            level.setBlock(edit,Blocks.GOLD_BLOCK.defaultBlockState(),18);
        }else require(level.getBlockState(edit).is(Blocks.GOLD_BLOCK),"edit survives complete restart");
        require(ShatteredAltarGeneration.generate(level,level.getChunk(0,0))==0,"generated chunk never replayed");
        require(level.getBlockState(edit).is(Blocks.GOLD_BLOCK),"idempotence preserves edits");
        var court=level.getChunk(-6,0);
        if(stage==0)require(ShatteredAltarGeneration.generate(level,court)>0,"remote court chunk placed");
        else require(ShatteredAltarGeneration.generate(level,court)==0,"remote receipt survives restart");
        require(!level.getBlockState(new BlockPos(-87,3,6)).isAir(),"western fighting floor exists");
        require(level.getBlockState(new BlockPos(-87,4,6)).isAir(),"western fighting headroom clear");
        var boundary=level.getChunk(-8,-8);
        ShatteredAltarGeneration.generate(level,boundary);
        require(level.getBlockState(new BlockPos(-127,0,-127)).isAir(),"outside circular envelope stays void");
        require(data.version(20,20)==0,"no generation receipt outside altar");
        ShenronMod.LOGGER.info("SHATTERED_ALTAR_GD03A_PASS stage={} core=true chunks=true idempotence=true restart={}",stage,stage>0);
    }
    private static void require(boolean condition,String message){if(!condition)throw new AssertionError("GD03A: "+message);}
}
