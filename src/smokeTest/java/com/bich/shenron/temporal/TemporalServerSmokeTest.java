package com.bich.shenron.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Opt-in destructive test world: ./gradlew runServer -PtemporalSmokeTest. Never included in normal builds. */
@EventBusSubscriber(modid="shenronvoid")
public final class TemporalServerSmokeTest {
    private static ServerLevel level;
    private static ShenronBossEntity boss, overlap;
    private static Pig inside, outside;
    private static com.bich.shenron.entity.LindverEntity lindver;
    private static long lindverClock;
    private static int lindverAge;
    private static Snowball shot;
    private static long start=-1, end;
    private static int initialInside, initialOutside, initialShot, expectedSlow, bossBase;
    private static boolean scheduled, finished;
    private static long insideLampOff=-1, outsideLampOff=-1;
    private static final BlockPos FURNACE=new BlockPos(8,200,0), IN_LAMP=new BlockPos(10,200,0), OUT_LAMP=new BlockPos(42,200,0);
    private static void check(boolean value,String message) {
        if(!value)throw new IllegalStateException("TEMPORAL_SMOKE_FAIL: "+message);
    }
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        level=event.getServer().overworld();
        for(var actor:level.getAllEntities())
            if(actor instanceof ShenronBossEntity||actor instanceof com.bich.shenron.entity.LindverEntity||actor instanceof Pig||actor instanceof Snowball)actor.discard();
        for(int x=-1;x<=3;x++)for(int z=-1;z<=1;z++){level.setChunkForced(x,z,true);level.getChunk(x,z);}
        boss=spawnBoss(0,0);overlap=spawnBoss(0,6);
        lindver=ModEntities.LINDVER.get().create(level);check(lindver!=null,"create Lindver");
        com.bich.shenron.combat.LindverCombatController.configureStandalone(lindver);
        lindver.beginSummoning(200);lindver.setPos(6,200,6);lindver.setNoGravity(true);level.addFreshEntity(lindver);
        inside=EntityType.PIG.create(level);outside=EntityType.PIG.create(level);
        check(inside!=null&&outside!=null,"create pigs");
        inside.setPos(2,200,0);outside.setPos(42,200,3);
        inside.setNoAi(true);outside.setNoAi(true);inside.setNoGravity(true);outside.setNoGravity(true);
        level.addFreshEntity(inside);level.addFreshEntity(outside);
        shot=EntityType.SNOWBALL.create(level);check(shot!=null,"create projectile");
        shot.setPos(4,202,4);shot.setNoGravity(true);level.addFreshEntity(shot);
        level.setBlockAndUpdate(FURNACE,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(FURNACE,Blocks.FURNACE.defaultBlockState());
        FurnaceBlockEntity furnace=(FurnaceBlockEntity)level.getBlockEntity(FURNACE);

    }
    private static ShenronBossEntity spawnBoss(double x,double z) {
        ShenronBossEntity b=ModEntities.SHENRON.get().create(level);check(b!=null,"create boss");
        b.setPos(x,200,z);check(b.configurePhaseForCommand(5,null),"configure phase 5");
        b.setNoAi(true);b.setNoGravity(true);level.addFreshEntity(b);return b;
    }
    @SubscribeEvent public static void beforeBoss(EntityTickEvent.Pre event) {
        if(event.getEntity()==lindver){lindver.beginSummoning(200);lindver.setPos(6,200,6);lindver.setNoGravity(true);}
        if(event.getEntity()==boss||event.getEntity()==overlap) {
            ShenronBossEntity actor=(ShenronBossEntity)event.getEntity();
            actor.setPos(0,200,actor==boss?0:6);actor.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            actor.setNoGravity(true);actor.setNoAi(true);
        }
        if(event.getEntity()!=boss||start>=0||boss.tickCount<25)return;
        System.out.println("TEMPORAL_FIXTURE: inside="+inside.tickCount+"/"+level.isPositionEntityTicking(inside.blockPosition())+" outside="+outside.tickCount+"/"+level.isPositionEntityTicking(outside.blockPosition())+" removed="+outside.isRemoved()+" health="+outside.getHealth());
        bossBase=boss.tickCount-1;
        FurnaceBlockEntity furnace=(FurnaceBlockEntity)level.getBlockEntity(FURNACE);
        furnace.setItem(0,new ItemStack(Items.RAW_IRON,2));furnace.setItem(1,new ItemStack(Items.COAL,2));
        check(TemporalDominion.begin(boss),"first activation");
        start=level.getGameTime();end=boss.getTemporalEndTick();
        check(end-start==240,"real duration");
        check(!TemporalDominion.begin(boss),"reentry must not extend or stack");
        check(TemporalDominion.begin(overlap),"overlap activation");
        check(TemporalDominion.slowed(inside)&&!TemporalDominion.slowed(outside),"spatial selection");
    }
    @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
    public static void anchor(EntityTickEvent.Post event) {
        if(event.getEntity()==boss||event.getEntity()==overlap) {
            var actor=(ShenronBossEntity)event.getEntity();
            actor.setPos(0,200,actor==boss?0:6);actor.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
    }
    @SubscribeEvent public static void afterLevel(LevelTickEvent.Post event) {
        if(event.getLevel()!=level||start<0||finished)return;
        long now=level.getGameTime(),age=now-start;
        if(age==0) {
            lindverClock=TemporalEntityTime.time(lindver);lindverAge=lindver.tickCount;
            initialInside=inside.tickCount;initialOutside=outside.tickCount;initialShot=shot.tickCount;
            check(boss.tickCount-bossBase==3,"activation tick must finish all three substeps: "+boss.tickCount);
        }
        if(!scheduled) {
            scheduled=true;
            level.setBlockAndUpdate(IN_LAMP,Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT,true));
            level.setBlockAndUpdate(OUT_LAMP,Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT,true));
            level.scheduleTick(IN_LAMP,Blocks.REDSTONE_LAMP,20);level.scheduleTick(OUT_LAMP,Blocks.REDSTONE_LAMP,20);
        }
        if(insideLampOff<0&&!level.getBlockState(IN_LAMP).getValue(RedstoneLampBlock.LIT))insideLampOff=age;
        if(outsideLampOff<0&&!level.getBlockState(OUT_LAMP).getValue(RedstoneLampBlock.LIT))outsideLampOff=age;
        if(age>0&&age<240) {
            if(TemporalClock.advances(now))expectedSlow++;
            check(boss.tickCount-bossBase==(age+1)*3,"boss tick budget at "+age+": "+boss.tickCount);
            check(TemporalEntityTime.time(lindver)-lindverClock==expectedSlow,"Lindver absolute clock at "+age);
            check(lindver.tickCount-lindverAge==expectedSlow,"Lindver native tick clock at "+age);
            check(inside.tickCount-initialInside==expectedSlow,"mob clock/overlap at "+age);
            check(shot.tickCount-initialShot==expectedSlow,"projectile clock at "+age);
            check(outside.tickCount-initialOutside==age,"outside clock at "+age+" actual="+(outside.tickCount-initialOutside)+" slowed="+TemporalDominion.slowed(outside)+" position="+outside.position()+" removed="+outside.isRemoved()+" ticking="+level.isPositionEntityTicking(outside.blockPosition())+" initial="+initialOutside+" bosses="+boss.position()+"/"+overlap.position());
        }
        if(age==239) {
            int cook=level.getBlockEntity(FURNACE).saveWithFullMetadata(level.registryAccess()).getShort("CookTime");
            check(cook>=118&&cook<=121,"furnace regional clock: "+cook);
            check(insideLampOff>=39&&insideLampOff<=41,"scheduled inside delay: "+insideLampOff);
            check(outsideLampOff==20,"scheduled outside delay: "+outsideLampOff);
            System.out.println("TEMPORAL_SMOKE_BUDGET_PASS: boss=720; mobs/projectile=50%; outside=100%; furnace="+cook+"; Lindver clock=50%; lamps="+insideLampOff+"/"+outsideLampOff);
        }
        if(age==240) {
            check(!TemporalDominion.active(boss)&&!TemporalDominion.active(overlap),"expiry");
            check(boss.tickCount-bossBase==721,"normal tick restored at deadline");
            check(TemporalDominion.begin(boss),"recast after expiry");
            boss.discard();check(!TemporalDominion.slowed(inside),"owner removal immediately clears field");
        }
        if(age==243) {
            finished=true;
            System.out.println("TEMPORAL_SMOKE_PASS: expiration, nonstacking, overlap, removal and restoration");
            event.getLevel().getServer().halt(false);
        }
    }
}
