package com.bich.shenron.combat;

import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

/** Real survival ServerPlayer targeting; no mock calls to pursuitTick/blinkNear. */
@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class LindverPursuitGameTests {
    @SuppressWarnings("unchecked") private static Map<UUID,ServerPlayer> online(ServerLevel level) {
        try {var f=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");f.setAccessible(true);return (Map<UUID,ServerPlayer>)f.get(level.getServer().getPlayerList());}
        catch(Exception e){throw new AssertionError(e);}
    }
    static Vec3 ground(GameTestHelper h,int offset,int radius) {
        var p=h.absolutePos(new BlockPos(offset,100,3));
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)h.getLevel().setBlock(p.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(p.getX()-radius)>>4;x<=(p.getX()+radius)>>4;x++)for(int z=(p.getZ()-radius)>>4;z<=(p.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
        return Vec3.atBottomCenterOf(p);
    }
    static FakePlayer player(ServerLevel l,Vec3 at,UUID id) {
        var p=new FakePlayer(l,new GameProfile(id,"PursuitAudit"));p.setGameMode(GameType.SURVIVAL);p.setNoGravity(true);p.setPos(at);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100000);p.setHealth(100000);online(l).put(id,p);l.addNewPlayer(p);return p;
    }
    static LindverEntity body(ServerLevel l,Vec3 at,ServerPlayer p) {
        var b=ModEntities.LINDVER.get().create(l);b.setPos(at);LindverCombatController.configureStandalone(b);l.addFreshEntity(b);
        b.setOnGround(true);b.setTarget(p);LindverCombatController.inheritFocus(l,b,p);return b;
    }
    static void close(ServerLevel l,LindverEntity b,ServerPlayer p){b.discard();online(l).remove(p.getUUID());l.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);}
    @GameTest(template="empty",timeoutTicks=300)
    public static void everyNonLaserSkillReleasesEmergencyThroughItsNativeLifecycle(GameTestHelper h) {
        var bodies=new ArrayList<LindverEntity>();var victims=new ArrayList<ServerPlayer>();boolean[] arrived=new boolean[13];
        for(int id=1;id<=13;id++){
            Vec3 at=ground(h,30003+id*1024,16),to=ground(h,30515+id*1024,16);var p=player(h.getLevel(),at.add(id==8?4:8,0,0),UUID.randomUUID());var b=body(h.getLevel(),at,p);b.setHealth(250);
            h.assertTrue(LindverCombatController.forceSkillForCommand(h.getLevel(),b,p,id),"native skill starts before escape: "+id);p.setPos(to);bodies.add(b);victims.add(p);
        }
        h.onEachTick(()->{
            boolean complete=true;
            for(int i=0;i<13;i++){
                var b=bodies.get(i);var p=victims.get(i);
                if(!arrived[i]&&b.distanceTo(p)<12){
                    h.assertTrue(!LindverCombatController.hasActiveAttack(b),"native finish releases the old action for skill "+(i+1));
                    h.assertTrue(LindverRageSystem.getRage(b)>=2,"rescue does not reset cast Rage: "+(i+1));
                    arrived[i]=true;close(h.getLevel(),b,p);
                }
                complete&=arrived[i];
            }
            if(complete){System.out.println("PURSUIT_ALL_CASTS_PASS ids=1..13 nativeCleanup=true ragePreserved=true actualPosition=true");h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=110)
    public static void thresholdUsesWorldTimeAndReleasesTickets(GameTestHelper h) {
        var at=ground(h,23003,45);var p=player(h.getLevel(),at.add(4,0,0),UUID.randomUUID());var b=body(h.getLevel(),at,p);var old=BlockPos.containing(at);
        for(int d=-2;d<=2;d++)for(int y=0;y<5;y++)for(int side:new int[]{-2,2}){
            h.getLevel().setBlock(old.offset(d,y,side),Blocks.OBSIDIAN.defaultBlockState(),2);h.getLevel().setBlock(old.offset(side,y,d),Blocks.OBSIDIAN.defaultBlockState(),2);
        }
        var departure=new Vec3[1];h.runAfterDelay(25,()->{
            departure[0]=b.position();var anchor=BlockPos.containing(departure[0]);
            for(int d=-2;d<=2;d++)for(int y=0;y<5;y++)for(int side:new int[]{-2,2}){
                h.getLevel().setBlock(anchor.offset(d,y,side),Blocks.OBSIDIAN.defaultBlockState(),2);h.getLevel().setBlock(anchor.offset(side,y,d),Blocks.OBSIDIAN.defaultBlockState(),2);
            }
            p.setPos(departure[0].add(30,0,0));
        });
        h.runAfterDelay(43,()->h.assertTrue(b.position().distanceTo(departure[0])<3,"30-block rescue cannot bypass its 20-world-tick observation window"));
        h.runAfterDelay(65,()->{
            h.assertTrue(b.distanceTo(p)<12,"30-block sustained escape actually teleports after observation");
            h.assertTrue(LindverTacticalAI.describePursuit(b).contains("Tickets 0"),"successful rescue releases all source/owner/destination leases");
            close(h.getLevel(),b,p);System.out.println("PURSUIT_THRESHOLD_PASS observation=20 worldTicks=true tickets=0 actualPosition=true");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=300)
    public static void unsafeLiquidArrivalRetriesWithoutLeakingTickets(GameTestHelper h) {
        var at=ground(h,25003,20);var to=ground(h,25515,20);var c=BlockPos.containing(to);
        for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)for(int y=0;y<5;y++)h.getLevel().setBlock(c.offset(x,y,z),Blocks.LAVA.defaultBlockState(),2);
        var p=player(h.getLevel(),to,UUID.randomUUID());var b=body(h.getLevel(),at,p);
        h.runAfterDelay(80,()->{
            h.assertTrue(b.distanceTo(p)>400,"no emergency destination may be inside lava");
            h.assertTrue(LindverTacticalAI.describePursuit(b).contains("Tickets 0"),"a failed safe-position search releases temporary tickets");
        });
        h.runAfterDelay(110,()->{
            for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)for(int y=0;y<5;y++)h.getLevel().setBlock(c.offset(x,y,z),Blocks.AIR.defaultBlockState(),2);
            h.succeedWhen(()->{h.assertTrue(b.distanceTo(p)<12&&h.getLevel().noCollision(b),"retry actually reaches the newly safe destination");close(h.getLevel(),b,p);System.out.println("PURSUIT_SAFETY_PASS unsafeRefused=true retry=true ticketsReleased=true actualPosition=true");});
        });
    }
    @GameTest(template="empty",timeoutTicks=140)
    public static void survivalPlayerWakesNonTickingSource(GameTestHelper h)throws Exception {
        var at=ground(h,7003,20);var to=ground(h,7515,20);var p=player(h.getLevel(),to,UUID.randomUUID());var b=body(h.getLevel(),at,p);
        var f=ServerLevel.class.getDeclaredField("entityManager");f.setAccessible(true);Object manager=f.get(h.getLevel());
        manager.getClass().getMethod("updateChunkStatus",net.minecraft.world.level.ChunkPos.class,FullChunkStatus.class).invoke(manager,new net.minecraft.world.level.ChunkPos(b.blockPosition()),FullChunkStatus.FULL);
        h.assertTrue(!h.getLevel().isPositionEntityTicking(b.blockPosition()),"source really stops entity simulation");
        h.runAfterDelay(80,()->{h.assertTrue(b.distanceTo(p)<12&&b.position().distanceTo(at)>490,"world clock really moves a non-ticking body to survival player");close(h.getLevel(),b,p);System.out.println("PURSUIT_NON_TICKING_PASS actualPosition=true");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=170)
    public static void reconnectResolvesTheNewSurvivalPlayerInstance(GameTestHelper h) {
        var at=ground(h,9003,20);var to=ground(h,9515,20);UUID id=UUID.randomUUID();var p=player(h.getLevel(),at.add(5,0,0),id);var b=body(h.getLevel(),at,p);
        online(h.getLevel()).remove(id);h.getLevel().removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
        var replacement=new FakePlayer[1];h.runAfterDelay(45,()->replacement[0]=player(h.getLevel(),to,id));
        h.runAfterDelay(110,()->{h.assertTrue(b.distanceTo(replacement[0])<12&&b.getTarget()==replacement[0],"reconnect retains UUID and resolves the new player instance");close(h.getLevel(),b,replacement[0]);System.out.println("PURSUIT_RECONNECT_PASS uuidRetained=true actualPosition=true");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=150)
    public static void highFlyingSurvivalPlayerHasCollisionSafeArrival(GameTestHelper h) {
        var at=ground(h,11003,20);var to=ground(h,11515,20).add(0,40,0);var p=player(h.getLevel(),to,UUID.randomUUID());p.getAbilities().mayfly=true;p.getAbilities().flying=true;var b=body(h.getLevel(),at,p);
        h.runAfterDelay(25,()->{h.assertTrue(b.distanceTo(p)<12&&h.getLevel().noCollision(b),"flying player is reached above verified safe ground, not embedded or placed in void: "+b.distanceTo(p));close(h.getLevel(),b,p);System.out.println("PURSUIT_FLYING_PASS height=40 actualPosition=true collision=false");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=220)
    public static void laserFinishesBeforeRescueWithoutLosingItsLifecycle(GameTestHelper h)throws Exception {
        var at=ground(h,13003,20);var to=ground(h,13515,20);var p=player(h.getLevel(),at.add(8,0,0),UUID.randomUUID());var b=body(h.getLevel(),at,p);
        LindverRageSystem.setRageForCommand(b,100);h.assertTrue(LindverCombatController.forceSkillForCommand(h.getLevel(),b,p,14),"native Rage-gated Laser starts");
        h.runAfterDelay(80,()->h.assertTrue(LindverUltimateLaserSystem.isActive(b),"native five-second Laser charge remains active"));
        h.runAfterDelay(105,()->{
            p.setPos(to);h.getLevel().getChunkSource().move(p);
            var floor=BlockPos.containing(at);
            // Remove every fixture/player entity-ticking ticket at the old source. Only the
            // coordinator's finite cast lease may keep it simulating until its Laser finishes.
            h.getLevel().getChunkSource().addRegionTicket(TicketType.PORTAL,new net.minecraft.world.level.ChunkPos(floor),1,floor);
            for(int x=(floor.getX()-20)>>4;x<=(floor.getX()+20)>>4;x++)for(int z=(floor.getZ()-20)>>4;z<=(floor.getZ()+20)>>4;z++)h.getLevel().setChunkForced(x,z,false);
        });
        h.runAfterDelay(130,()->h.assertTrue(LindverUltimateLaserSystem.isActive(b)&&b.distanceTo(p)>500&&h.getLevel().isPositionEntityTicking(b.blockPosition())&&LindverTacticalAI.describePursuit(b).contains("Tickets 1"),"cast lease keeps an out-of-range source ticking; active="+LindverUltimateLaserSystem.isActive(b)+" distance="+b.distanceTo(p)+LindverTacticalAI.describePursuit(b)));
        h.runAfterDelay(190,()->{h.assertTrue(!LindverUltimateLaserSystem.isActive(b)&&b.distanceTo(p)<12,"Laser finishes then actual rescue occurs; distance="+b.distanceTo(p)+" active="+LindverUltimateLaserSystem.isActive(b)+LindverTacticalAI.describePursuit(b));h.getLevel().getChunkSource().removeRegionTicket(TicketType.PORTAL,new net.minecraft.world.level.ChunkPos(BlockPos.containing(at)),1,BlockPos.containing(at));close(h.getLevel(),b,p);System.out.println("PURSUIT_LASER_PASS committedLifecycle=true outsidePlayerSimulation=true sourceKeptTicking=true actualPosition=true");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=190)
    public static void linkedOwnerUnloadRetainsTheSameBodyAndResources(GameTestHelper h) {
        var at=ground(h,15003,20);var to=ground(h,15515,20);var l=h.getLevel();var owner=ModEntities.SHENRON.get().create(l);owner.configurePhaseForCommand(4,null);owner.setPos(at);l.addFreshEntity(owner);
        var p=player(l,to,UUID.randomUUID());var b=ModEntities.LINDVER.get().create(l);b.setPos(at);b.getPersistentData().putUUID(ShenronPhase4Controller.OWNER_TAG,owner.getUUID());
        b.getPersistentData().putLong(ShenronPhase4Controller.OWNER_POS_TAG,owner.blockPosition().asLong());h.assertTrue(owner.bindPhaseFourBody(b),"bind exactly one avatar");LindverCombatController.configurePhaseFourBoss(b);l.addFreshEntity(b);LindverCombatController.inheritFocus(l,b,p);b.setTarget(p);
        b.restorePhaseFourEncounter(2510,17000);LindverRageSystem.setRageForCommand(b,38);var saved=owner.saveWithoutId(new net.minecraft.nbt.CompoundTag());owner.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var restored=new ShenronBossEntity[1];h.runAfterDelay(30,()->{restored[0]=ModEntities.SHENRON.get().create(l);restored[0].load(saved);l.addFreshEntity(restored[0]);});
        h.runAfterDelay(110,()->{var root=restored[0];h.assertTrue(b.distanceTo(p)<12&&root.distanceTo(b)<4,"restored owner and same avatar actually follow survival player");
            h.assertTrue(root.isPhase4()&&root.isInvisible()&&root.isInvulnerable()&&root.getPhaseFourLindverUUID().equals(b.getUUID())&&ShenronPhase4Controller.findOwner(b)==root,"reciprocal identity and hidden invulnerable Phase 4 survive");
            h.assertTrue(b.getHealth()==2510&&b.getBossShield()==17000&&LindverRageSystem.getRage(b)>=38,"no HP/Ether/Rage reset");
            int count=0;for(Entity e:l.getAllEntities())if(e instanceof LindverEntity other&&other.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)&&other.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG).equals(root.getUUID()))count++;
            h.assertTrue(count==1,"no duplicate avatar");root.discard();close(l,b,p);System.out.println("PURSUIT_LINKED_PASS ownerReload=true identity=true hp=2510 ether=17000 ragePreserved=true actualPosition=true");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=300)
    public static void serverRestartRecoversSavedLinkedEncounter(GameTestHelper h) {
        String stage=System.getProperty("shenron.pursuitRestart","");if(stage.isEmpty()){h.succeed();return;}
        UUID bodyId=UUID.fromString("c649cb48-b9f0-4f86-a2e3-292642c6ba01"),rootId=UUID.fromString("c649cb48-b9f0-4f86-a2e3-292642c6ba02"),playerId=UUID.fromString("c649cb48-b9f0-4f86-a2e3-292642c6ba03");
        var l=h.getLevel();
        if(stage.equals("write")){
            Vec3 at=ground(h,20003,20);var root=ModEntities.SHENRON.get().create(l);root.setUUID(rootId);root.configurePhaseForCommand(4,null);root.setPos(at);l.addFreshEntity(root);
            var p=player(l,at.add(8,0,0),playerId);var b=ModEntities.LINDVER.get().create(l);b.setUUID(bodyId);b.setPos(at);
            b.getPersistentData().putUUID(ShenronPhase4Controller.OWNER_TAG,rootId);b.getPersistentData().putLong(ShenronPhase4Controller.OWNER_POS_TAG,root.blockPosition().asLong());h.assertTrue(root.bindPhaseFourBody(b),"checkpoint binds original body");
            LindverCombatController.configurePhaseFourBoss(b);l.addFreshEntity(b);b.setTarget(p);LindverCombatController.inheritFocus(l,b,p);
            h.runAfterDelay(15,()->{
                LindverCombatController.interruptForPursuit(l,b);b.restorePhaseFourEncounter(2510,17000);LindverRageSystem.setRageForCommand(b,38);root.trackPhaseFourBody(b);
                h.assertTrue(PhaseFourEncounterData.get(l).pursuits().stream().anyMatch(e->e.body().equals(bodyId)&&e.target().equals(playerId)),"pursuit checkpoint is durable SavedData, not only entity memory");
                online(l).remove(playerId);l.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
                var floor=BlockPos.containing(at);for(int x=(floor.getX()-20)>>4;x<=(floor.getX()+20)>>4;x++)for(int z=(floor.getZ()-20)>>4;z<=(floor.getZ()+20)>>4;z++)l.setChunkForced(x,z,false);
                System.out.println("PURSUIT_RESTART_CHECKPOINT_PASS uuid="+bodyId+" hp=2510 ether=17000 rage=38 sourceChunksUnforced=true");h.succeed();
            });return;
        }
        var receipt=PhaseFourEncounterData.get(l).pursuits().stream().filter(e->e.body().equals(bodyId)).findFirst().orElseThrow(()->new AssertionError("separate previous server process must write checkpoint first"));
        var destination=receipt.position().offset(512,0,0);
        for(int x=-20;x<=20;x++)for(int z=-20;z<=20;z++)l.setBlock(destination.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(destination.getX()-20)>>4;x<=(destination.getX()+20)>>4;x++)for(int z=(destination.getZ()-20)>>4;z<=(destination.getZ()+20)>>4;z++)l.setChunkForced(x,z,true);
        h.assertTrue(!l.isPositionEntityTicking(receipt.position()),"original source is outside simulation after a real process restart");
        var p=player(l,Vec3.atBottomCenterOf(destination),playerId);
        try{
            var source=l.getServer().createCommandSourceStack().withLevel(l).withPosition(p.position()).withEntity(p).withPermission(2);
            h.assertTrue(l.getServer().getCommands().getDispatcher().execute("sv boss info",source)==1,"boss info diagnoses the saved pursuit before its body is loaded");
        }catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){throw new AssertionError(e);}
        h.succeedWhen(()->{
            Entity found=l.getEntity(bodyId);h.assertTrue(found instanceof LindverEntity,"world tracker loads the original saved body");var b=(LindverEntity)found;
            h.assertTrue(b.distanceTo(p)<12,"saved body actually appears near reconnected survival player");
            var root=ShenronPhase4Controller.findOwner(b);h.assertTrue(root!=null&&root.getUUID().equals(rootId)&&root.isPhase4()&&root.getPhaseFourLindverUUID().equals(bodyId),"same reciprocal encounter survives full server restart");
            h.assertTrue(b.getHealth()==2510&&b.getBossShield()==17000&&LindverRageSystem.getRage(b)>=38,"saved HP/Ether/Rage are preserved");root.discard();close(l,b,p);System.out.println("PURSUIT_RESTART_READ_PASS separateProcess=true originalUUID=true actualPosition=true hp=2510 ether=17000 ragePreserved=true");
        });
    }
    @GameTest(template="empty",timeoutTicks=1200)
    public static void survivalPlayerEscapesAcrossAllDistances(GameTestHelper h) {
        var at=ground(h,1003,24);var p=player(h.getLevel(),at.add(0,0,4),UUID.randomUUID());var b=body(h.getLevel(),at,p);
        int[] distances={30,64,128,256,512};var state=new Object(){int age,stage;Vec3 departure;};
        h.onEachTick(()->{
            int age=++state.age;
            if(age%225==1){state.departure=b.position();Vec3 to=state.departure.add(distances[state.stage],0,0);var feet=BlockPos.containing(to);
                // Keep the old route blocked so >28 blocks really persists for the required 20 ticks.
                var old=BlockPos.containing(state.departure);for(int d=-2;d<=2;d++)for(int y=0;y<5;y++)for(int side:new int[]{-2,2}){
                    h.getLevel().setBlock(old.offset(d,y,side),Blocks.OBSIDIAN.defaultBlockState(),2);
                    h.getLevel().setBlock(old.offset(side,y,d),Blocks.OBSIDIAN.defaultBlockState(),2);
                }
                for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)h.getLevel().setBlock(feet.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
                for(int x=(feet.getX()-12)>>4;x<=(feet.getX()+12)>>4;x++)for(int z=(feet.getZ()-12)>>4;z<=(feet.getZ()+12)>>4;z++)h.getLevel().setChunkForced(x,z,true);
                p.setPos(to);p.setDeltaMovement(Vec3.ZERO);
            }
            if(age%225==210){h.assertTrue(b.distanceTo(p)<12&&b.position().distanceTo(state.departure)>15,"body really reappears near survival player at "+distances[state.stage]+" blocks; actual="+b.distanceTo(p));
                if(++state.stage==distances.length){close(h.getLevel(),b,p);System.out.println("PURSUIT_SURVIVAL_PASS distances=30,64,128,256,512 actualPosition=true");h.succeed();}}
        });
    }
    @GameTest(template="empty",timeoutTicks=140)
    public static void longAerialCastCannotBlockEmergencyForever(GameTestHelper h) {
        var at=ground(h,3003,24);var to=ground(h,3515,24);var p=player(h.getLevel(),at.add(8,0,0),UUID.randomUUID());var b=body(h.getLevel(),at,p);
        h.assertTrue(LindverCombatController.forceSkillForCommand(h.getLevel(),b,p,12),"real Aerial Assault starts");p.setPos(to);
        h.runAfterDelay(80,()->{h.assertTrue(b.distanceTo(p)<12,"active 40-second cast cannot pin body at old location; actual="+b.distanceTo(p));close(h.getLevel(),b,p);System.out.println("PURSUIT_CAST_PASS actualPosition=true");h.succeed();});
    }
    @GameTest(template="empty",timeoutTicks=140)
    public static void emergencyDoesNotRequireSightThroughWalls(GameTestHelper h) {
        var at=ground(h,5003,24);var to=ground(h,5515,24);var p=player(h.getLevel(),at.add(8,0,0),UUID.randomUUID());var b=body(h.getLevel(),at,p);
        var c=BlockPos.containing(to);for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int y=0;y<7;y++)if(Math.abs(x)==3||Math.abs(z)==3||y==6)h.getLevel().setBlock(c.offset(x,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);
        p.setPos(to);h.runAfterDelay(80,()->{h.assertTrue(b.distanceTo(p)<12,"safe landing outside a sealed wall must not require LOS; actual="+b.distanceTo(p));h.assertTrue(h.getLevel().noCollision(b),"body does not intersect blocks");close(h.getLevel(),b,p);System.out.println("PURSUIT_WALL_PASS actualPosition=true collision=false");h.succeed();});
    }
}
