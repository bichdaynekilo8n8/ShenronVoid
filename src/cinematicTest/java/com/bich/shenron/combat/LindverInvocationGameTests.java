package com.bich.shenron.combat;

import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.*;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class LindverInvocationGameTests {
    private static ShenronBossEntity owner(GameTestHelper h,int x,int height){
        var at=h.absolutePos(new BlockPos(x,100,3));
        for(int a=-32;a<=32;a++)for(int z=-32;z<=32;z++)h.getLevel().setBlock(at.offset(a,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int a=(at.getX()-32)>>4;a<=(at.getX()+32)>>4;a++)for(int z=(at.getZ()-32)>>4;z<=(at.getZ()+32)>>4;z++)h.getLevel().setChunkForced(a,z,true);
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(3,null);b.setPos(Vec3.atBottomCenterOf(at).add(0,height,0));h.getLevel().addFreshEntity(b);
        h.assertTrue(b.enterPhaseFourInsteadOfDying(b.damageSources().mobAttack(b)),"natural invocation starts");
        h.assertTrue(b.getDisplayedBossHealth()==0&&b.getHealth()==1,"invocation starts at zero HUD with safe HP");return b;
    }
    private static ShenronBossEntity reload(GameTestHelper h,ShenronBossEntity b){
        var tag=b.saveWithoutId(new CompoundTag());if(b.getPhaseFourSummonTicks()==87){tag.remove("InvocationCues");tag.putString("InvocationDimension","minecraft:the_nether");}b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var next=ModEntities.SHENRON.get().create(h.getLevel());next.load(tag);if(b.getPhaseFourSummonTicks()==87)h.assertTrue(next.getInvocationGround()==null,"ground anchor from another dimension is rejected");h.getLevel().addFreshEntity(next);return next;
    }
    private static LindverEntity reloadBody(GameTestHelper h,CompoundTag tag){
        var b=ModEntities.LINDVER.get().create(h.getLevel());b.load(tag);h.getLevel().addFreshEntity(b);return b;
    }
    @GameTest(template="empty",timeoutTicks=450)
    public static void invocationHighGroundReloadAndExactHandoff(GameTestHelper h){
        var initial=owner(h,5003,40);Vec3 origin=initial.position();
        var state=new Object(){ShenronBossEntity b=initial;boolean[] saved=new boolean[4];UUID body;int breach,wing,handoff;};
        Consumer<PlayLevelSoundEvent.AtPosition> listener=e->{
            if(e.getLevel()!=h.getLevel()||e.getSound()==null||e.getPosition().distanceToSqr(origin)>10000)return;
            if(e.getSound().value()==SoundEvents.WITHER_SPAWN)state.breach++;
            if(e.getSound().value()==SoundEvents.ENDER_DRAGON_FLAP)state.wing++;
            if(e.getSound().value()==SoundEvents.BEACON_ACTIVATE)state.handoff++;
        };
        NeoForge.EVENT_BUS.addListener(listener);
        h.onEachTick(()->{
            var b=state.b;int t=b.getPhaseFourSummonTicks();var body=b.getPhaseFourLindver();
            if(t<140){
                CinematicTimelineGameTests.awakeningHealth(h,b,t,140);
                h.assertTrue(b.position().distanceToSqr(origin)<1e-8,"visible owner never snaps to body");
                h.assertTrue(b.isNoAi()&&b.isInvulnerable()&&!b.isInvisible(),"owner ritual locks");
                if(t<100)h.assertTrue(body==null,"no premature Lindver");
                if(body!=null){
                    h.assertTrue(Math.abs(body.getHealth()-body.getMaxHealth()*t/140)<.002F,"real Lindver HP joins invocation without a jump");
                    try {
                        var bars=LindverCombatController.class.getDeclaredField("SOLO_BARS");bars.setAccessible(true);
                        h.assertTrue(!((java.util.Map<?,?>)bars.get(null)).containsKey(body.getUUID()),"no second bossbar during invocation");
                    }catch(ReflectiveOperationException e){throw new AssertionError(e);}
                    if(state.body==null)state.body=body.getUUID();h.assertTrue(state.body.equals(body.getUUID()),"one body UUID");
                    h.assertTrue(body.isSummoning()&&body.isLinkedMaterializing(),"gate held until owner commit");
                    h.assertTrue(ShenronPhase4Controller.findOwner(body)==b,"reciprocal link");
                    h.assertTrue(origin.distanceTo(body.position())>=35,"portal/body are at actual lower ground");
                    float hp=body.getHealth(),shield=body.getBossShield();body.hurt(b.damageSources().mobAttack(b),9999);
                    h.assertTrue(body.getHealth()==hp&&body.getBossShield()==shield,"materialization damage immunity");
                }
                int[] points={10,87,111,139};
                for(int i=0;i<4;i++)if(!state.saved[i]&&t>=points[i]){
                    state.saved[i]=true;
                    var replica=ModEntities.SHENRON.get().create(h.getLevel());replica.getEntityData().assignValues(b.getEntityData().getNonDefaultValues());
                    h.assertTrue(replica.getInvocationGeneration().equals(b.getInvocationGeneration())&&replica.getPhaseFourSummonTicks()==t,"late metadata contains generation and committed time");
                    if(body!=null){
                        var bodyReplica=ModEntities.LINDVER.get().create(h.getLevel());bodyReplica.getEntityData().assignValues(body.getEntityData().getNonDefaultValues());
                        h.assertTrue(bodyReplica.getInvocationOwnerUUID().equals(b.getUUID())&&bodyReplica.isSummoning(),"body tracking metadata retains reciprocal UUID and gate");
                        if(t==139){body.tick();body.tick();body.tick();h.assertTrue(body.isSummoning()&&b.getPhaseFourSummonTicks()==139,"body tick order cannot independently open combat");}
                    }
                    if(body!=null){var tag=body.saveWithoutId(new CompoundTag());body.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);reloadBody(h,tag);}
                    UUID generation=b.getInvocationGeneration();state.b=reload(h,b);
                    h.assertTrue(generation.equals(state.b.getInvocationGeneration())&&state.b.getPhaseFourSummonTicks()==t,"generation/clock survives reload");return;
                }
                return;
            }
            h.assertTrue(body!=null&&!body.isSummoning()&&!body.isNoAi(),"body gets combat at 140");
            h.assertTrue(b.isInvisible()&&b.isNoAi()&&b.isInvulnerable()&&b.isPhase4(),"owner remains passive Phase 4");
            h.assertTrue(state.breach==1&&state.wing==1&&state.handoff==1,"cue mask prevents replay");
            for(boolean saved:state.saved)h.assertTrue(saved,"reload checkpoint executed");
            h.assertTrue(body.getHealth()==3600&&body.getBossShield()==24000,"original vital stats");
            NeoForge.EVENT_BUS.unregister(listener);b.discard();h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=600)
    public static void invocationWaitGroundAndCanceledAddRollBack(GameTestHelper h){
        var b=owner(h,5303,100);Vec3 origin=b.position();
        var state=new Object(){long waiting=-1;boolean ground,safe,fullSize;int canceled,breach;};
        Consumer<EntityJoinLevelEvent> cancel=e->{if(e.getEntity() instanceof LindverEntity body&&b.getUUID().equals(body.getPersistentData().getUUID(ShenronPhase4Controller.OWNER_TAG))&&state.canceled==0){
            state.safe=LindverTacticalAI.canStandAt(h.getLevel(),body,body.position());state.fullSize=body.getBbHeight()>=2.99F;state.canceled++;e.setCanceled(true);
        }};
        Consumer<PlayLevelSoundEvent.AtPosition> sounds=e->{if(e.getLevel()==h.getLevel()&&e.getSound()!=null&&e.getSound().value()==SoundEvents.WITHER_SPAWN&&e.getPosition().distanceToSqr(origin)<10000)state.breach++;};
        NeoForge.EVENT_BUS.addListener(cancel);NeoForge.EVENT_BUS.addListener(sounds);
        h.onEachTick(()->{
            int t=b.getPhaseFourSummonTicks();long now=h.getLevel().getGameTime();
            if(t==100&&state.waiting<0)state.waiting=now;
            if(state.waiting>=0&&!state.ground){
                h.assertTrue(Math.abs(b.getDisplayedBossHealth()/b.getMaxHealth()-100F/140)<.0001F,"WAIT freezes HP with invocation");
                h.assertTrue(t==100&&b.getCinematicTicks(.75F)==100,"WAIT holds exact frame 5 seconds");
                h.assertTrue(b.getPhaseFourLindverUUID()==null&&state.breach==0&&!b.isInvisible(),"no identity or cue while no ground");
                if(now-state.waiting>=200){state.ground=true;BlockPos floor=b.blockPosition();
                    for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)h.getLevel().setBlock(floor.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
                    // A 2.5-block tunnel cannot contain the actual 3-block, scale-1.2 Lindver. Search must use an opening.
                    for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
                        h.getLevel().setBlock(floor.offset(x,2,z),Blocks.STONE_SLAB.defaultBlockState().setValue(
                                net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP),2);
                        for(int y=3;y<=6;y++)h.getLevel().setBlock(floor.offset(x,y,z),Blocks.STONE.defaultBlockState(),2);
                    }
                }
            }
            if(state.canceled==1&&b.getPhaseFourLindverUUID()==null){
                h.assertTrue(state.safe&&state.fullSize,"ground chosen collision-safe at actual full scale before add");
                var tag=b.saveWithoutId(new CompoundTag());h.assertTrue(!tag.hasUUID("ShenronPhase4Lindver")&&!tag.contains("ShenronPhase4BodyPos"),"failed add rolls back identity AND last-pos");
            }
            if(t>=140){h.assertTrue(state.canceled==1&&state.breach==1&&b.getPhaseFourLindver()!=null,"one successful body after retry");
                NeoForge.EVENT_BUS.unregister(cancel);NeoForge.EVENT_BUS.unregister(sounds);b.discard();h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=430)
    public static void invocationMissingBodyFreezesAndDoesNotHeal(GameTestHelper h){
        var b=owner(h,5603,0);var state=new Object(){CompoundTag saved;long unloaded;UUID id;int stopped;boolean resumed;};
        h.onEachTick(()->{
            int t=b.getPhaseFourSummonTicks();
            if(state.saved==null&&t>=121&&t<140){
                var body=b.getPhaseFourLindver();body.restorePhaseFourEncounter(700,3500);b.trackPhaseFourBody(body);
                state.id=body.getUUID();state.saved=body.saveWithoutId(new CompoundTag());state.stopped=t;
                body.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);state.unloaded=h.getLevel().getGameTime();return;
            }
            if(state.saved!=null&&!state.resumed){
                h.assertTrue(b.getPhaseFourSummonTicks()==state.stopped&&b.getPhaseFourLindverUUID().equals(state.id),"WAIT_BODY freezes with same UUID");
                h.assertTrue(b.getCinematicTicks(.9F)==state.stopped,"no partial/extrapolated pose drift while body absent");
                if(h.getLevel().getGameTime()-state.unloaded>=60){reloadBody(h,state.saved);state.resumed=true;}return;
            }
            if(t>=140){var body=b.getPhaseFourLindver();h.assertTrue(state.resumed&&body.getUUID().equals(state.id),"old body restored");
                h.assertTrue(body.getHealth()==3600&&body.getBossShield()==3500,"authored awakening completes HP without healing shield");
                h.assertTrue(!body.isSummoning()&&!body.isNoAi(),"resumes own AI");b.discard();h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=430)
    public static void twoInvocationsRemainIndependentAndOnlyDeathAdvances(GameTestHelper h){
        var a=owner(h,5903,0);var b=owner(h,6031,0);
        var state=new Object(){boolean killed;long death;LindverEntity first;};
        h.onEachTick(()->{
            if(a.getPhaseFourSummonTicks()<140||b.getPhaseFourSummonTicks()<140)return;
            var second=b.getPhaseFourLindver();
            h.assertTrue(second!=null&&ShenronPhase4Controller.findOwner(second)==b&&b.isPhase4(),"second encounter unaffected");
            if(!state.killed){
                state.first=a.getPhaseFourLindver();h.assertTrue(state.first!=null&&!state.first.getUUID().equals(second.getUUID()),"separate body identities");
                h.assertTrue(!a.bindPhaseFourBody(second)&&!b.bindPhaseFourBody(state.first),"reciprocal slots cannot be stolen");
                h.assertTrue(a.isPhase4()&&b.isPhase4(),"T140 is not victory");
                h.assertTrue(state.first.hurt(state.first.damageSources().genericKill(),Float.MAX_VALUE),"native death path accepts admin kill");
                state.killed=true;state.death=h.getLevel().getGameTime();return;
            }
            if(h.getLevel().getGameTime()-state.death>=70){
                h.assertTrue(a.isPhase5()&&a.isPhaseFiveAwakening(),"matching death receipt preserves farewell then Phase 5 awakening");
                h.assertTrue(!second.isSummoning()&&!second.isNoAi()&&b.getPhaseFourLindverUUID().equals(second.getUUID()),"other body's combat remains active");
                a.discard();b.discard();h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=350)
    public static void adminDeathDuringMaterializeClearsPoseAndKeepsFarewell(GameTestHelper h){
        var owner=owner(h,6323,20);var state=new Object(){LindverEntity body;long death;};
        h.onEachTick(()->{
            if(state.body==null){
                if(owner.getPhaseFourSummonTicks()<110)return;
                state.body=owner.getPhaseFourLindver();
                h.assertTrue(state.body.isSummoning(),"admin exception exercised inside materialization");
                h.assertTrue(state.body.hurt(state.body.damageSources().genericKill(),Float.MAX_VALUE),"existing admin kill exception");
                state.death=h.getLevel().getGameTime();return;
            }
            if(h.getLevel().getGameTime()-state.death>=70){
                h.assertTrue(owner.isPhase5()&&owner.isPhaseFiveAwakening(),"farewell/death receipt still reaches Phase 5");
                h.assertTrue(!state.body.isLinkedMaterializing()&&!state.body.isSummoning(),"materialization flags cannot leak into farewell");
                owner.discard();h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=350)
    public static void staleBodyChunkAtCommittedHandoffKeepsFocus(GameTestHelper h){
        var owner=owner(h,6503,0);
        var target=net.minecraft.world.entity.EntityType.HUSK.create(h.getLevel());target.setNoAi(true);target.setPersistenceRequired();target.setPos(owner.position().add(0,0,12));h.getLevel().addFreshEntity(target);
        owner.configurePhaseForCommand(3,target);h.assertTrue(owner.enterPhaseFourInsteadOfDying(target.damageSources().mobAttack(target)),"focus intent at lethal transition");
        var state=new Object(){CompoundTag older;boolean restored;};
        h.onEachTick(()->{
            int t=owner.getPhaseFourSummonTicks();
            if(t==139&&state.older==null)state.older=owner.getPhaseFourLindver().saveWithoutId(new CompoundTag());
            if(t<140)return;
            if(!state.restored){
                h.assertTrue(state.older!=null,"old body snapshot captured before commit");
                owner.getPhaseFourLindver().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);var body=reloadBody(h,state.older);
                h.assertTrue(body.isSummoning(),"older body chunk still carries materialization latch");
                body.tick(); // Body may be first after load; release must include focus intent, not just clear immunity.
                h.assertTrue(!body.isSummoning()&&body.getTarget()==target,"committed owner releases old snapshot with valid focus");
                state.restored=true;owner.discard();target.discard();h.succeed();
            }
        });
    }
}
