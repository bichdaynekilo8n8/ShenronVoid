package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ai.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

/** Optional real-server fixtures, excluded from the release JAR. */
@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class Phase2GameTests {
    private static void platform(GameTestHelper h, BlockPos at, int radius) {
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
    }
    private static ShenronBossEntity boss(GameTestHelper h,Vec3 pos,boolean noAi) {
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(2,null);
        b.setPos(pos);b.setNoAi(noAi);b.setNoGravity(noAi);h.getLevel().addFreshEntity(b);return b;
    }
    private static Pig pig(GameTestHelper h,Vec3 pos,boolean immortal) {
        var p=EntityType.PIG.create(h.getLevel());p.setPos(pos);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);
        if(immortal)com.bich.shenron.command.CommandImmortality.set(p,true);return p;
    }
    private static void field(Object object,String name,Object value) {
        try{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static Object field(Object object,String name) {
        try{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private static ShenronPhase2CombatGoal cast(ShenronBossEntity b,LivingEntity target,String skill) {
        var goal=ShenronPhase2CombatGoal.commandGoal(b);b.setTarget(target);field(goal,"target",target);
        try{Class type=Class.forName(ShenronPhase2CombatGoal.class.getName()+"$Skill");
            var m=ShenronPhase2CombatGoal.class.getDeclaredMethod("activateSkill",type,boolean.class);m.setAccessible(true);
            m.invoke(goal,Enum.valueOf(type,skill),false);return goal;
        }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static void hp(ShenronBossEntity b,float hp) {
        try{var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);m.setAccessible(true);m.invoke(b,hp);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static void invoke(Object object,String name,Class<?>[] types,Object... args){
        try{var m=object.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(object,args);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void multiplayerAndLifecycle(GameTestHelper h)throws Exception {
        BlockPos at=h.absolutePos(new BlockPos(603,100,3));platform(h,at,15);
        var level=h.getLevel();
        var map=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");map.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)map.get(level.getServer().getPlayerList());
        var a=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase2A"));
        var b=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase2B"));
        for(var p:List.of(a,b)){
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setNoGravity(true);
            p.setPos(Vec3.atBottomCenterOf(at).add(p==a?5:-5,0,0));online.put(p.getUUID(),p);level.addNewPlayer(p);
            com.bich.shenron.command.CommandImmortality.set(p,true);
        }
        var boss=boss(h,Vec3.atBottomCenterOf(at),true);var goal=cast(boss,a,"INHERITED_SLASH");
        h.assertTrue(goal.canContinueToUse(),"initial online target valid");
        boss.rememberLastAttacker(b.damageSources().playerAttack(b));
        boss.setTarget(b);
        h.assertTrue(boss.getTarget()==b&&!goal.canContinueToUse(),"authorized attacker switch cancels original cast");goal.stop();
        h.assertTrue(boss.getPhase2CommittedAim()==null&&!boss.isSpecialSkillCasting(),"cancel releases aim and cast channel");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"single hit cannot trigger counter");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"two hits cannot trigger counter");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(boss.consumeCounterattackRequest(),"third pressure hit requests counter");
        for(int i=0;i<3;i++)boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"request cooldown prevents repeated counters");
        online.remove(a.getUUID());boss.setTarget(a);
        h.assertTrue(!boss.isValidCombatTarget(a),"disconnected online identity is rejected");boss.setTarget(b);
        boss.getPhase2Brain().started("AREA_CURSE",boss.tickCount);
        var tag=boss.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(level);loaded.load(tag);
        h.assertTrue(!loaded.getPhase2Brain().controlOpen(loaded.tickCount)&&loaded.getPhase2Brain().next()==null,"reload retains control grace without stale combo");loaded.discard();
        boss.setShield(0);field(boss,"hpDamageLockTicks",0);field(boss,"specialHpProtectionTicks",0);
        hp(boss,1);boss.invulnerableTime=0;boss.getRandom().setSeed(0);
        boss.hurt(b.damageSources().playerAttack(b),100);
        h.assertTrue(!boss.usesPhase2Tactics(),"lethal hit transitions out of Phase 2");
        h.runAfterDelay(5,()->{
            h.assertTrue(boss.getPhase2Brain().next()==null&&!boss.getPhase2Brain().ready(boss.tickCount),"phase transition clears tactical intent");
            boss.discard();for(var p:List.of(a,b)){online.remove(p.getUUID());level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);}
            System.out.println("PHASE2_MULTIPLAYER_PASS targetSwap=true disconnect=true counterThreshold=3 reloadGrace=true phaseChange=true");h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=350)
    public static void executorSafety(GameTestHelper h) {
        BlockPos at=h.absolutePos(new BlockPos(3,100,3));platform(h,at,35);
        var miss=boss(h,Vec3.atBottomCenterOf(at).add(-20,0,0),true);
        var missed=pig(h,miss.position().add(8,0,0),false);var grasp=cast(miss,missed,"VOID_GRASP");
        var heal=boss(h,Vec3.atBottomCenterOf(at).add(0,0,-20),true);hp(heal,heal.getMaxHealth()*.4F);
        var pressure=pig(h,heal.position().add(10,0,0),true);float before=heal.getHealth();
        var healing=cast(heal,pressure,"INHERITED_HEAL");
        var swordBoss=boss(h,Vec3.atBottomCenterOf(at).add(0,0,15),true);
        var dodger=pig(h,swordBoss.position().add(0,0,8),false);var swordCast=cast(swordBoss,dodger,"GIANT_SWORD");
        var meteorBoss=boss(h,Vec3.atBottomCenterOf(at).add(20,0,-15),true);
        var runner=pig(h,meteorBoss.position().add(0,0,8),true);runner.setDeltaMovement(100,0,0);
        var meteor=cast(meteorBoss,runner,"DARK_METEOR");
        Vec3[] locked=((Vec3[])field(meteor,"meteorPositions")).clone();
        h.assertTrue(locked[0].distanceTo(runner.position())<1.6,"prediction lead stays bounded at extreme velocity");
        var clonesBoss=boss(h,Vec3.atBottomCenterOf(at).add(-20,0,20),true);
        var cloneTarget=pig(h,clonesBoss.position().add(8,0,0),true);var clones=cast(clonesBoss,cloneTarget,"SHADOW_CLONES");
        var state=new Object(){int tick;float lockedYaw;boolean lockedSword;ShenronBossEntity lifetimeProbe;};
        BlockPos probeAt=at.offset(128,0,0);platform(h,probeAt,15);
        var laserBoss=boss(h,Vec3.atBottomCenterOf(probeAt),true);
        var laserDodger=pig(h,laserBoss.position().add(5,0,0),false);var laser=cast(laserBoss,laserDodger,"SKY_LASERS");
        invoke(laser,"telegraphSkyLaser",new Class<?>[]{net.minecraft.server.level.ServerLevel.class},h.getLevel());
        Object warning=((List<?>)field(laser,"pendingLasers")).getFirst();Vec3 laserPoint=(Vec3)field(warning,"position");
        laserDodger.setPos(laserPoint.add(8,0,0));
        var hitBoss=boss(h,Vec3.atBottomCenterOf(probeAt).add(0,0,-10),true);
        var hitTarget=pig(h,hitBoss.position().add(2.5,0,0),false);var hitGrasp=cast(hitBoss,hitTarget,"VOID_GRASP");
        h.onEachTick(()->{
            int t=++state.tick;
            if(t<=35){
                if(hitGrasp.commandTestRunning()){
                    hitGrasp.tick();
                    if((int)field(hitGrasp,"remainingTicks")==0){
                        hitGrasp.stop();h.assertTrue(hitBoss.getPhase2Brain().plannedNova(),"actual Grasp hit permits a delayed Nova plan");
                        h.assertTrue(!hitBoss.isSpecialSkillCasting(),"successful Grasp still releases cast channel for recovery");
                    }
                }
                invoke(laser,"tickPendingSkyLasers",new Class<?>[]{net.minecraft.server.level.ServerLevel.class},h.getLevel());
                if(!((List<?>)field(laser,"pendingLasers")).isEmpty())
                    h.assertTrue(laserPoint.equals(field(warning,"position")),"laser warning remains fixed after dodge");
            }
            if(t==5)pressure.setPos(heal.position().add(1,0,0));
            if(t<=35){miss.setDeltaMovement(Vec3.ZERO);grasp.tick();healing.tick();clones.tick();}
            if(t<=52){runner.setDeltaMovement(Vec3.ZERO);meteor.tick();
                h.assertTrue(Arrays.equals(locked,(Vec3[])field(meteor,"meteorPositions")),"meteor warning positions do not track after activation");}
            swordCast.tick();
            var sword=ShenronGiantSwordEntity.findFor(swordBoss);
            if(sword!=null&&sword.isLocked()&&!state.lockedSword){
                state.lockedSword=true;state.lockedYaw=sword.getFacingYaw();
                Vec3 forward=Vec3.directionFromRotation(0,state.lockedYaw);
                dodger.setPos(swordBoss.position().add(forward.scale(-8)));dodger.setDeltaMovement(Vec3.ZERO);
            }
            if(state.lockedSword&&sword!=null)h.assertTrue(sword.getFacingYaw()==state.lockedYaw,"sword cannot turn after commit");
            if(t==36){
                h.assertTrue(hitTarget.getHealth()<10000,"Grasp hit probe took authored damage");
                h.assertTrue(laserDodger.getHealth()==10000,"leaving the laser warning avoids damage");
                hitGrasp.stop();laser.stop();hitBoss.discard();hitTarget.discard();laserBoss.discard();laserDodger.discard();
                grasp.stop();healing.stop();clones.stop();
                h.assertTrue(missed.getHealth()==10000,"Grasp miss causes no remote damage");
                h.assertTrue(!miss.getPhase2Brain().plannedNova(),"Grasp miss does not queue Nova");
                h.assertTrue(heal.getHealth()==before,"approaching the caster prevents heal impact");
                var copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,clonesBoss.getBoundingBox().inflate(30),ShenronBossEntity::isShadowClone);
                h.assertTrue(copies.size()==2,"clones cap is two");
                h.assertTrue(copies.get(0).getPhase2ShadowRole()!=copies.get(1).getPhase2ShadowRole(),"opposite flank roles");
                clonesBoss.setNoAi(false);int claims=0;
                for(var copy:copies)if(copy.claimPhase2ShadowAttack())claims++;
                h.assertTrue(claims<=1,"shared clone attack slot excludes simultaneous starts");
                state.lifetimeProbe=copies.getFirst();state.lifetimeProbe.setNoAi(true);clonesBoss.setNoAi(true);
                copies.get(1).discard();
            }
            if(t==55)meteor.stop();
            if(t==260){
                h.assertTrue(state.lifetimeProbe!=null&&!state.lifetimeProbe.isRemoved(),"90-second clone remains alive at tick 260");
                state.lifetimeProbe.dissipateShadowClone();
                h.assertTrue(clonesBoss.getActivePhase2CloneCount(h.getLevel())==0,"explicit cancellation releases the persistent clone slot");
                clonesBoss.discard();cloneTarget.discard();
                h.assertTrue(state.lockedSword,"sword reached authored direction lock");
                h.assertTrue(dodger.getHealth()==10000,"dodging behind committed sword avoids impact");
                swordCast.stop();
                for(var entity:List.of(miss,missed,heal,pressure,swordBoss,dodger,meteorBoss,runner))entity.discard();
                System.out.println("PHASE2_EXECUTOR_PASS graspMiss=true healInterrupted=true swordDodge=true meteorLocked=true clonesCapped=true");h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=1150)
    public static void autonomousTactics(GameTestHelper h) {
        BlockPos at=h.absolutePos(new BlockPos(303,100,3));platform(h,at,32);
        Vec3 center=Vec3.atBottomCenterOf(at);var b=boss(h,center,false);
        var target=EntityType.HUSK.create(h.getLevel());target.setPos(center.add(10,0,0));target.setNoAi(true);
        target.setPersistenceRequired();h.getLevel().addFreshEntity(target);com.bich.shenron.command.CommandImmortality.set(target,true);b.setTarget(target);
        var other=pig(h,center.add(-10,0,0),true);
        var state=new Object(){int tick,moves,castTicks,hops;Vec3 last=b.position();
            Set<String> skills=new HashSet<>();Set<ShenronTacticalRules.Strategy> strategies=EnumSet.noneOf(ShenronTacticalRules.Strategy.class);
            Set<ShenronPhase1TacticalRules.State> states=EnumSet.noneOf(ShenronPhase1TacticalRules.State.class);};
        h.onEachTick(()->{
            int t=++state.tick;
            if(t<900){
                h.assertTrue(b.isAlive()&&b.usesPhase2Tactics()&&!b.isNoAi(),"normal Phase 2 keeps server AI");
                state.strategies.add(b.getPhase2Brain().strategy());state.states.add(b.getPhase2Brain().state());
                String skill=ShenronPhase2CombatGoal.getActiveSkillName(b);
                if(!skill.equals("IDLE")){state.skills.add(skill);state.castTicks++;}
                double moved=b.position().distanceToSqr(state.last);if(moved>.001)state.moves++;
                if(moved>16){state.hops++;h.assertTrue(h.getLevel().noCollision(b,b.getBoundingBox())
                        &&!h.getLevel().containsAnyLiquid(b.getBoundingBox()),"teleport destination clear and dry");}
                state.last=b.position();
                if(t<100){target.setPos(center.add(10,0,0));target.setDeltaMovement(Vec3.ZERO);}
                else if(t<180){target.setPos(b.position().add(1,0,0));target.setDeltaMovement(Vec3.ZERO);}
                else if(t<280){target.setPos(center.add(20,0,Math.sin(t*.08)*8));target.setDeltaMovement(.15,0,.16);}
                else if(t<380){target.setPos(center.add(12,0,Math.sin(t*.15)*8));target.setDeltaMovement(0,0,t<330?.2:-.2);}
                else if(t<460){target.setPos(center.add(12,7,0));target.setNoGravity(true);target.setDeltaMovement(Vec3.ZERO);}
                else if(t==460){target.setNoGravity(false);target.setPos(center.add(9,0,0));
                    target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
                else if(t==540){target.stopUsingItem();target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
                else if(t==590){target.stopUsingItem();target.setPos(center.add(15,0,0));
                    for(int y=0;y<6;y++)for(int z=-5;z<=5;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);}
                else if(t==680){hp(b,b.getMaxHealth()*.35F);target.setPos(b.position().add(1,0,0));}
                else if(t==730)target.setPos(b.position().add(11,0,0));
                else if(t==790){b.rememberLastAttacker(other.damageSources().mobAttack(other));}
                if(t==830){var saved=b.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(saved);
                    h.assertTrue(loaded.getPhase2Brain().state()==ShenronPhase1TacticalRules.State.IDLE&&loaded.getPhase2Brain().next()==null,"load discards active tactical plan");loaded.discard();}
            }else if(t==900){
                h.assertTrue(state.moves>60&&state.castTicks>100,"sustained navigation and casting "+state.moves+"/"+state.castTicks);
                h.assertTrue(state.skills.size()>=3,"context selects varied existing skills: "+state.skills);
                h.assertTrue(state.states.contains(ShenronPhase1TacticalRules.State.RECOVERY)&&state.states.contains(ShenronPhase1TacticalRules.State.REPOSITION),"counterplay windows reached");
                h.assertTrue(state.strategies.size()>=3,"strategy adapts to scenarios: "+state.strategies);
                h.assertTrue(state.hops<35,"bounded teleport frequency");
                b.discard();target.discard();other.discard();
                System.out.println("PHASE2_AI_PASS moves="+state.moves+" castTicks="+state.castTicks+" hops="+state.hops+" skills="+state.skills+" strategies="+state.strategies+" states="+state.states);h.succeed();
            }
        });
    }
}
