package com.bich.shenron.combat;

import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.temporal.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.*;
import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class CinematicTimelineGameTests {
    private static Vec3 arena(GameTestHelper h,int x){
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(x,100,3));
        for(int a=-24;a<=24;a++)for(int z=-24;z<=24;z++)
            h.getLevel().setBlock(at.offset(a,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int a=(at.getX()-24)>>4;a<=(at.getX()+24)>>4;a++)
            for(int z=(at.getZ()-24)>>4;z<=(at.getZ()+24)>>4;z++)h.getLevel().setChunkForced(a,z,true);
        return Vec3.atBottomCenterOf(at);
    }
    private static ShenronBossEntity boss(GameTestHelper h,int phase,Vec3 at){
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.setPos(at);
        h.assertTrue(b.configurePhaseForCommand(phase,null),"initial phase fixture");
        h.getLevel().addFreshEntity(b);return b;
    }
    private static ShenronBossEntity reload(GameTestHelper h,ShenronBossEntity b){
        CompoundTag saved=b.saveWithoutId(new CompoundTag());UUID id=b.getUUID();
        b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(saved);
        h.assertTrue(loaded.getUUID().equals(id),"owner UUID survives unload/load");
        h.getLevel().addFreshEntity(loaded);return loaded;
    }
    private static void snapshot(GameTestHelper h,ShenronBossEntity b){
        // Exercises the actual spawn/tracking metadata, not a replayed trigger or NBT-only proxy.
        var replica=ModEntities.SHENRON.get().create(h.getLevel());
        replica.getEntityData().assignValues(b.getEntityData().getNonDefaultValues());
        h.assertTrue(replica.getCinematicElapsed()==b.getCinematicElapsed(),"late tracking carries elapsed");
        h.assertTrue(replica.getCinematicDuration()==b.getCinematicDuration(),"late tracking carries kind");
        h.assertTrue(replica.hasCinematicPose(),"late tracking owns full body");
        h.assertTrue(Math.abs(replica.getCinematicTicks(.5F)-b.getCinematicElapsed()-.5F)<.001,"render partial tick");
    }
    private static void transition(GameTestHelper h,ShenronBossEntity b,int destination){
        var source=b.damageSources().mobAttack(b);
        boolean entered=switch(destination){
            case 2->b.awakenInsteadOfDying(source);
            case 3->b.enterPhaseThreeInsteadOfDying(source);
            case 4->b.enterPhaseFourInsteadOfDying(source);
            default->false;
        };
        h.assertTrue(entered,"natural transition handler starts");
        h.assertTrue(b.getDisplayedBossHealth()==0 && b.getHealth()==1,"exact zero HUD with safe server HP at entry");
    }
    static void awakeningHealth(GameTestHelper h,ShenronBossEntity b,int elapsed,int duration) {
        float expected=b.getMaxHealth()*elapsed/duration;
        h.assertTrue(Math.abs(b.getDisplayedBossHealth()-expected)<.002F,"linear HUD HP at tick "+elapsed+": "+b.getDisplayedBossHealth()+" expected "+expected);
        h.assertTrue(Math.abs(b.getHealth()-Math.max(1,expected))<.002F,"real server HP follows awakening at tick "+elapsed);
        h.assertTrue(b.isAlive()&&!b.isDeadOrDying(),"awakening never enters vanilla death");
        float hp=b.getHealth();b.enforceCombatIntegrity();
        h.assertTrue(b.getHealth()==hp,"health integrity accepts authored recovery");
        if(b.hasCinematicPose()){
            h.assertTrue(!b.hurt(b.damageSources().mobAttack(b),9999)&&b.getHealth()==hp,"awakening rejects damage");
            h.assertTrue(b.getTarget()==null,"awakening does not fight");
        }
        try {
            var update=ShenronBossEntity.class.getDeclaredMethod("updateBossBar");update.setAccessible(true);update.invoke(b);
            var field=ShenronBossEntity.class.getDeclaredField("bossEvent");field.setAccessible(true);
            var bar=(net.minecraft.server.level.ServerBossEvent)field.get(b);
            h.assertTrue(bar.getName().getSiblings().isEmpty(),"bossbar has no HP or phase suffix");
            var name=(net.minecraft.network.chat.contents.TranslatableContents)bar.getName().getContents();
            h.assertTrue(name.getKey().equals("boss.shenronvoid.name"),"original HUD marker retained");
            h.assertTrue(name.getArgs().length==1&&name.getArgs()[0].equals(b.isPhase4()?"Lindver":"Shenron"),"only the current fighter name is sent");
            h.assertTrue(Math.abs(bar.getProgress()-elapsed/(float)duration)<.0001F,"boss packet HP follows committed clock");
            h.assertTrue(bar.isVisible()==(!b.isPhase4()||b.isPhaseFourSummoning()),"owner HUD only during its ritual or combat");
        } catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void timeline(GameTestHelper h,int phase,int offset,boolean temporal,boolean domain){
        Vec3 at=arena(h,offset);var initial=boss(h,phase-1,at);
        if(phase==5){
            var body=initial.getPhaseFourLindver();
            h.assertTrue(body!=null,"valid reciprocal Lindver");
            body.setHealth(0);body.die(body.damageSources().mobAttack(initial));
        }else transition(h,initial,phase);
        ShenronBossEntity field=temporal?boss(h,5,at.add(8,0,0)):null;
        if(field!=null){field.setNoAi(true);
            h.assertTrue(domain?TemporalDomain.beginCharge(field):TemporalDominion.begin(field),"real temporal field starts");}
        int duration=phase==2?200:400;
        var state=new Object(){ShenronBossEntity b=initial;long start=Long.MIN_VALUE;int last=-1;boolean[] saved=new boolean[3];int sounds;long castStart;boolean slowed, handedOff;};
        Consumer<PlayLevelSoundEvent.AtPosition> sound=e->{
            if(e.getLevel()!=h.getLevel() || e.getPosition().distanceToSqr(state.b.position())>144 || e.getSound()==null)return;
            var type=e.getSound().value();
            if(phase==2 && type==SoundEvents.WITHER_SPAWN && Math.abs(e.getOriginalPitch()-.88F)<.001
                    ||phase==3 && type==SoundEvents.WITHER_SPAWN && Math.abs(e.getOriginalPitch()-.82F)<.001
                    ||phase==5 && type==ModSounds.SOVEREIGN_RELEASE.get() && e.getOriginalVolume()==3F)state.sounds++;
        };
        NeoForge.EVENT_BUS.addListener(sound);
        h.onEachTick(()->{
            var b=state.b;
            if(field!=null && domain)TemporalDomain.chargeTick(field);
            if(phase==5 && !b.isPhase5())return; // Actual native death receipt starts the ritual.
            int elapsed=b.getCinematicElapsed();long now=h.getLevel().getGameTime();
            // Forced chunk tickets can take a frame to become entity-ticking; unloaded work is paused.
            if(state.start==Long.MIN_VALUE && elapsed==0){awakeningHealth(h,b,0,duration);return;}
            if(state.start==Long.MIN_VALUE){
                state.start=now-elapsed;
                // The native death receipt can arrive during the owner's tick. The cast uses entity ticks.
                if(phase==5)state.castStart=now-b.punishmentTick();
            }
            if(field!=null && TemporalDominion.rate(b)<1)state.slowed=true;
            if(b.hasCinematicPose()){
                awakeningHealth(h,b,elapsed,duration);
                h.assertTrue(elapsed>=state.last,"HP never regresses");
                h.assertTrue(Math.abs(elapsed-(now-state.start))<=1,"cinematic follows world ticks, including temporal skip: "+elapsed+" / "+(now-state.start));
                h.assertTrue(b.isInvulnerable(),"active cinematic remains protected");
                if(phase==5){h.assertTrue(b.shouldRenderSovereign(),"ritual render gate opens");
                    h.assertTrue(!b.canUseFullPhase5Skills() && b.isCombatSuppressed(),"presentation does not open combat");
                    h.assertTrue(b.getShield()==0,"no early shield grant");}
                for(int i=0;i<3;i++)if(!state.saved[i] && elapsed>=duration*(i+1)/4){
                    state.saved[i]=true;snapshot(h,b);
                    Vec3 position=b.position();var saved=b.saveWithoutId(new CompoundTag());
                    state.b=reload(h,b);
                    awakeningHealth(h,state.b,elapsed,duration);
                    h.assertTrue(state.b.getCinematicElapsed()==elapsed,"reload at "+(25*(i+1))+"% retains work");
                    h.assertTrue(state.b.position().distanceToSqr(position)<1e-8,"reload retains anchor/position");
                    String anchor=phase==3?"ShenronPhase3AwakeningStartY":phase==5?"ShenronPhase5AwakeningStartY":"ShenronAwakeningStartY";
                    h.assertTrue(state.b.saveWithoutId(new CompoundTag()).getDouble(anchor)==saved.getDouble(anchor),"ascent anchor survives");
                    break;
                }
                state.last=elapsed;return;
            }
            if(!state.handedOff) {
                state.handedOff=true;
                h.assertTrue(b.getHealth()==b.getMaxHealth() && b.getShield()==b.getMaxShield()
                        && b.getDisplayedBossHealth()==b.getMaxHealth(), "full HUD at ritual handoff");
                NeoForge.EVENT_BUS.unregister(sound);
                if(phase==5) h.assertTrue(b.punishmentActive() && b.punishmentTick()==now-state.castStart,
                        "cast follows its original clock at handoff: "+b.punishmentTick()+" / "+(now-state.castStart));
                h.assertTrue(now-state.start>=duration-1 && now-state.start<=duration+2,"exact handoff duration");
            }
            if(phase==5 && b.punishmentActive()) {
                h.assertTrue(b.isInvulnerable() && b.isNoAi() && !b.hasCinematicPose(), "only the live cast owns the locks");
                return;
            }
            if(phase==5) h.assertTrue(now-state.castStart==HeavenlyPunishment.duration(), "full cast duration: "+(now-state.castStart));
            for(boolean saved:state.saved)h.assertTrue(saved,"all three reload checkpoints executed");
            h.assertTrue(state.sounds==1,"one-shot milestone not repeated across reload: "+state.sounds);
            h.assertTrue(!b.isInvulnerable() && !b.isInvisible() && !b.isNoAi() && !b.noPhysics,"no stale lifecycle locks");
            h.assertTrue(b.getHealth()==b.getMaxHealth() && b.getShield()==b.getMaxShield(),"baseline handoff HP/shield");
            h.assertTrue(b.getDisplayedBossHealth()==b.getMaxHealth(),"100 percent HUD at handoff");
            if(phase==2)h.assertTrue(!b.isNoGravity(),"Phase 2 exits grounded");
            if(temporal)h.assertTrue(state.slowed,"real temporal slowdown observed");
            if(field!=null)field.discard();b.discard();h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=450) public static void phase2Reload25_50_75(GameTestHelper h){timeline(h,2,3,false,false);}
    @GameTest(template="empty",timeoutTicks=650) public static void phase3Reload25_50_75(GameTestHelper h){timeline(h,3,203,false,false);}
    @GameTest(template="empty",timeoutTicks=1000) public static void phase5Reload25_50_75(GameTestHelper h){timeline(h,5,403,false,false);}
    @GameTest(template="empty",timeoutTicks=650) public static void phase3UnderDominion23(GameTestHelper h){timeline(h,3,603,true,false);}
    @GameTest(template="empty",timeoutTicks=650) public static void phase3UnderDomain30(GameTestHelper h){timeline(h,3,803,true,true);}

    @GameTest(template="empty",timeoutTicks=260)
    public static void temporalRitualAscentMatchesItsTimeline(GameTestHelper h){
        Vec3 at=arena(h,1803),normalAt=arena(h,2003);
        var slowed=boss(h,2,at);var normal=boss(h,2,normalAt);
        transition(h,slowed,3);transition(h,normal,3);
        var field=boss(h,5,at.add(8,0,0));field.setNoAi(true);
        h.assertTrue(TemporalDominion.begin(field),"real half-speed field");
        var state=new Object(){double slowHeight=Double.NaN,normalHeight=Double.NaN;};
        h.onEachTick(()->{
            // Different forced chunks can start ticking on different frames. Compare each actor
            // at committed t200, not merely in the same wall-clock callback.
            if(slowed.getCinematicElapsed()==200)state.slowHeight=slowed.getY()-at.y;
            if(normal.getCinematicElapsed()==200)state.normalHeight=normal.getY()-normalAt.y;
            if(Double.isNaN(state.slowHeight)||Double.isNaN(state.normalHeight))return;
            h.assertTrue(Math.abs(state.slowHeight-state.normalHeight)<.07,
                    "same cinematic tick must have same ascent: "+state.slowHeight+" / "+state.normalHeight);
            field.discard();slowed.discard();normal.discard();h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=300)
    public static void phase4OwnerBodyReloadAndOneShot(GameTestHelper h){
        Vec3 at=arena(h,1003);var initial=boss(h,3,at);transition(h,initial,4);
        var state=new Object(){ShenronBossEntity b=initial;boolean[] saved=new boolean[3];UUID body;int sounds;};
        Consumer<PlayLevelSoundEvent.AtPosition> sound=e->{if(e.getLevel()==h.getLevel() && e.getSound()!=null
                && e.getSound().value()==SoundEvents.WITHER_SPAWN && Math.abs(e.getOriginalPitch()-.7F)<.001
                && e.getPosition().distanceToSqr(at)<144)state.sounds++;};
        NeoForge.EVENT_BUS.addListener(sound);
        h.onEachTick(()->{
            var b=state.b;int t=b.getPhaseFourSummonTicks();
            for(int i=0;i<3;i++)if(!state.saved[i] && t>=35*(i+1)){
                state.saved[i]=true;snapshot(h,b);var body=b.getPhaseFourLindver();
                if(body!=null){
                    state.body=body.getUUID();CompoundTag bodySave=body.saveWithoutId(new CompoundTag());
                    body.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    // Body first, then owner: neither missing half is a death or a new encounter.
                    var restored=ModEntities.LINDVER.get().create(h.getLevel());restored.load(bodySave);h.getLevel().addFreshEntity(restored);
                }
                state.b=reload(h,b);h.assertTrue(state.b.getPhaseFourSummonTicks()==t,"P4 elapsed resumes");
                if(state.body!=null)h.assertTrue(state.body.equals(state.b.getPhaseFourLindverUUID()),"owner retains exact body UUID");
                return;
            }
            if(t<140)return;
            h.assertTrue(state.sounds==1,"materialization one-shot exactly once");
            h.assertTrue(b.isInvisible() && !b.hasCinematicPose(),"owner hides only after ritual completion");
            var body=b.getPhaseFourLindver();h.assertTrue(body!=null,"valid body required at handoff");
            var bodies=h.getLevel().getEntitiesOfClass(LindverEntity.class,b.getBoundingBox().inflate(50),
                    e->e.getPersistentData().hasUUID(ShenronPhase4Controller.OWNER_TAG)
                            && b.getUUID().equals(e.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG)));
            h.assertTrue(bodies.size()==1,"one owner, one Lindver");
            h.assertTrue(ShenronPhase4Controller.findOwner(body)==b,"reciprocal owner restored");
            NeoForge.EVENT_BUS.unregister(sound);b.discard();h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=350)
    public static void blockedSummonDoesNotReplayMilestone(GameTestHelper h){
        Vec3 floor=arena(h,1203),at=floor.add(0,80,0);var initial=boss(h,3,at);transition(h,initial,4);
        long started=h.getLevel().getGameTime();
        var state=new Object(){ShenronBossEntity b=initial;int sounds;boolean loaded,ground;};
        Consumer<PlayLevelSoundEvent.AtPosition> sound=e->{if(e.getLevel()==h.getLevel() && e.getSound()!=null
                && e.getSound().value()==SoundEvents.WITHER_SPAWN && Math.abs(e.getOriginalPitch()-.7F)<.001
                && e.getPosition().distanceToSqr(at)<144)state.sounds++;};
        NeoForge.EVENT_BUS.addListener(sound);
        h.onEachTick(()->{
            long age=h.getLevel().getGameTime()-started;var b=state.b;
            if(age>=130 && !state.loaded){
                h.assertTrue(b.getPhaseFourSummonTicks()==100 && b.getPhaseFourLindverUUID()==null,"no ground: ritual waits at materialization");
                h.assertTrue(state.sounds==0,"failed retries emit no materialization milestone");
                state.b=reload(h,b);state.loaded=true;return;
            }
            if(age>=160 && !state.ground){state.ground=true;BlockPos pos=BlockPos.containing(at);
                for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)h.getLevel().setBlock(pos.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);}
            if(age>=230){
                h.assertTrue(b.getPhaseFourSummonTicks()==140 && b.getPhaseFourLindver()!=null,"resumes after safe ground becomes available");
                h.assertTrue(state.sounds==1,"exactly one successful materialization after reload/retries");
                NeoForge.EVENT_BUS.unregister(sound);b.discard();h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=1000)
    public static void finalRageReload25_50_75NeverOwnsCinematicPose(GameTestHelper h){
        Vec3 at=arena(h,1403);var initial=boss(h,5,at);initial.die(initial.damageSources().genericKill());
        long started=h.getLevel().getGameTime();
        var state=new Object(){ShenronBossEntity b=initial;boolean[] saved=new boolean[3];};
        h.onEachTick(()->{
            var b=state.b;int t=b.getFinalRageTicks();
            if(b.isFinalRage()){
                h.assertTrue(!b.hasCinematicPose() && !b.isCombatSuppressed() && !b.isNoAi() && !b.noPhysics,"Rage retains combat ownership");
                for(int i=0;i<3;i++)if(!state.saved[i] && t>=RealityRules.RAGE_TICKS*(i+1)/4){
                    state.saved[i]=true;CompoundTag save=b.saveWithoutId(new CompoundTag());
                    if(i==1)save.putInt("ShenronPhase5AwakeningRemaining",300); // Legacy stale cinematic metadata.
                    b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    state.b=ModEntities.SHENRON.get().create(h.getLevel());state.b.load(save);h.getLevel().addFreshEntity(state.b);
                    h.assertTrue(state.b.getFinalRageTicks()==t && !state.b.hasCinematicPose() && !state.b.isAwakening(),"Rage resumes, stale ritual cleared");return;
                }
            }else{
                h.assertTrue(t==RealityRules.RAGE_TICKS && b.isDeathCinematic() && b.isCombatSuppressed(),"Rage hands off to existing death sequence at tick 900");
                h.assertTrue(h.getLevel().getGameTime()-started<=RealityRules.RAGE_TICKS+4,"reload does not restart Rage");
                for(boolean saved:state.saved)h.assertTrue(saved,"all Rage reload checkpoints");
                b.discard();h.succeed();
            }
        });
    }
}
