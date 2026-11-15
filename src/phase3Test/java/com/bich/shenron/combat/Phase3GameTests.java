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
public final class Phase3GameTests {
    private static void platform(GameTestHelper h, BlockPos at, int radius) {
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
    }
    private static ShenronBossEntity boss(GameTestHelper h,Vec3 pos,boolean noAi) {
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(3,null);
        field(b,"tacticalMemoryPhase",3);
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
    @SuppressWarnings({"unchecked","rawtypes"}) private static void basicSlash(ShenronBossEntity boss){
        try{Class type=Class.forName(ShenronBossEntity.class.getName()+"$AttackType");
            invoke(boss,"startAttack",new Class<?>[]{type,boolean.class},Enum.valueOf(type,"VOID_SLASH"),false);
        }catch(ClassNotFoundException ex){throw new AssertionError(ex);}
    }


    @SuppressWarnings("unchecked") private static Map<ShenronBossEntity,List<?>> hazards(String name){
        try{var f=ShenronPhase3SkillSystem.class.getDeclaredField(name);f.setAccessible(true);return (Map<ShenronBossEntity,List<?>>)f.get(null);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    @GameTest(template="empty",timeoutTicks=1250)
    public static void autonomousBattlefield(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(703,100,3));platform(h,at,38);Vec3 center=Vec3.atBottomCenterOf(at);
        var b=boss(h,center,false);var target=EntityType.HUSK.create(h.getLevel());
        target.setPos(center.add(12,0,0));target.setNoAi(true);target.setPersistenceRequired();h.getLevel().addFreshEntity(target);
        com.bich.shenron.command.CommandImmortality.set(target,true);b.setTarget(target);
        target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(1000);
        var other=pig(h,center.add(-12,0,0),true);
        var state=new Object(){int tick,moves,castTicks,starts;Vec3 last=b.position();String active="IDLE";
            Set<String> skills=new HashSet<>();Set<ShenronTacticalRules.Phase3.Tactic> tactics=EnumSet.noneOf(ShenronTacticalRules.Phase3.Tactic.class);
            Set<ShenronPhase1TacticalRules.State> states=EnumSet.noneOf(ShenronPhase1TacticalRules.State.class);};
        h.onEachTick(()->{
            int t=++state.tick;
            h.assertTrue(b.isAlive()&&b.usesPhase3Tactics()&&!b.isNoAi(),"Phase 3 remains server-authoritative and active");
            state.tactics.add(b.getPhase3Brain().tactic());state.states.add(b.getPhase3Brain().state());
            String active=ShenronPhase2CombatGoal.getActiveSkillName(b);
            if(!active.equals("IDLE")){
                state.castTicks++;state.skills.add(active);
                if(!active.equals(state.active)){
                    state.starts++;
                    if(active.equals("ABSORPTION_PUNISH"))h.assertTrue(b.getTarget().getAbsorptionAmount()>0,"punish selection requires actual absorption");
                    if(active.equals("REFLECT_SHIELD"))h.assertTrue(b.getCombatMemory().rangedPressure(b.getTarget().getUUID(),b.tickCount),"reflection selection needs repeated ranged evidence");
                }
            }
            state.active=active;
            if(b.position().distanceToSqr(state.last)>.001)state.moves++;state.last=b.position();
            var copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,b.getBoundingBox().inflate(70),ShenronBossEntity::isPhase3Clone);
            h.assertTrue(copies.size()<=4,"clone cap holds throughout combat");
            for(var copy:copies){
                String skill=ShenronPhase2CombatGoal.getActiveSkillName(copy);
                h.assertTrue(!ShenronTacticalRules.Phase3.controlSkill(skill)&&!copy.isUltimateCasting(),"clones cannot chain crowd control or Ultimate");
            }
            if(t<100){target.setPos(center.add(12,0,0));target.setDeltaMovement(Vec3.ZERO);}
            else if(t<180){target.setPos(new Vec3(b.getX()+1,center.y,b.getZ()));target.setDeltaMovement(Vec3.ZERO);}
            else if(t<300){target.setNoGravity(true);target.setPos(center.add(20,8,0));target.setDeltaMovement(.1,0,0);}
            else if(t<420){
                target.setNoGravity(false);target.setPos(center.add(18,0,0));target.setDeltaMovement(Vec3.ZERO);
                if(t%10==0)b.hurt(target.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC,target),.01F);
            }else if(t<550){target.setPos(center.add(Math.cos(t*.1)*10,0,Math.sin(t*.1)*10));target.setDeltaMovement(-Math.sin(t*.1)*.2,0,Math.cos(t*.1)*.2);}
            else if(t==550){target.setPos(center.add(15,0,0));for(int y=0;y<6;y++)for(int z=-5;z<=5;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);}
            else if(t==660){for(int y=0;y<6;y++)for(int z=-5;z<=5;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.AIR.defaultBlockState(),2);
                target.setAbsorptionAmount(500);target.setPos(center.add(13,0,0));}
            else if(t==750){target.setAbsorptionAmount(0);target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
            else if(t==820){target.stopUsingItem();hp(b,b.getMaxHealth()*.35F);target.setPos(new Vec3(b.getX()+1,center.y,b.getZ()));}
            else if(t==880)target.setPos(b.position().add(11,0,0));
            else if(t==930){b.rememberLastAttacker(other.damageSources().mobAttack(other));b.setTarget(other);}
            if(t==980){var saved=b.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(saved);
                h.assertTrue(loaded.getPhase3Brain().next()==null&&loaded.getPhase3Brain().state()==ShenronPhase1TacticalRules.State.IDLE,"load drops active combo");loaded.discard();}
            if(t==1080){
                h.assertTrue(state.moves>80&&state.castTicks>150,"continued movement/casting "+state.moves+"/"+state.castTicks);
                h.assertTrue(state.skills.size()>=4&&state.starts<35,"varied skills without spam: "+state.skills+" starts="+state.starts);
                h.assertTrue(state.tactics.size()>=3,"observed tactical adaptation: "+state.tactics);
                h.assertTrue(state.states.contains(ShenronPhase1TacticalRules.State.RECOVERY)&&state.states.contains(ShenronPhase1TacticalRules.State.REPOSITION),"recovery and reposition both exit");
                copies.forEach(Entity::discard);b.discard();target.discard();other.discard();
                System.out.println("PHASE3_AI_PASS moves="+state.moves+" castTicks="+state.castTicks+" starts="+state.starts+" skills="+state.skills+" tactics="+state.tactics+" states="+state.states);h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=110)
    public static void routesAndFormation(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(3,100,3));platform(h,at,28);
        var b=boss(h,Vec3.atBottomCenterOf(at),true);var target=pig(h,b.position().add(0,0,10),true);
        target.setNoGravity(false);target.setOnGround(true);b.setTarget(target);
        Vec3 escape=ShenronPhase3SkillSystem.prepareEscape(b,target,true);
        h.assertTrue(escape!=null,"open terrain has a swept escape route");
        ShenronPhase3SkillSystem.spawnTornadoField(b);
        List<?> fields=hazards("TORNADOES").getOrDefault(b,List.of());
        h.assertTrue(fields.size()==4,"authored tornado count is four: "+fields.size());
        Vec3 first=(Vec3)field(fields.getFirst(),"center"),second=(Vec3)field(fields.get(1),"center");
        h.assertTrue(first.distanceTo(second)>=13,"tornadoes split space instead of overlapping");
        for(int d=1;d<=10;d++){
            Vec3 point=target.position().add(escape.scale(d));
            h.assertTrue(point.distanceToSqr(first)>=25&&point.distanceToSqr(second)>=25,"reserved corridor avoids both tornadoes");
        }
        h.assertTrue(!ShenronPhase3SkillSystem.tacticalCapacity(b,"BLACK_HOLE")
                &&!ShenronPhase3SkillSystem.tacticalCapacity(b,"AREA_CURSE"),"active zone blocks another control field");
        var goal=ShenronPhase2CombatGoal.commandGoal(b);invoke(goal,"summonPhase3Shadows",new Class<?>[]{net.minecraft.server.level.ServerLevel.class},h.getLevel());
        var copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,b.getBoundingBox().inflate(30),ShenronBossEntity::isPhase3Clone);
        h.assertTrue(copies.size()==4,"four-clone cap");
        Set<Integer> roles=new HashSet<>(),slots=new HashSet<>();
        for(var copy:copies){copy.setNoAi(true);roles.add(copy.getPhase3CloneRole());slots.add(copy.getPersistentData().getInt("ShenronPhase3Slot"));
            h.assertTrue(!copy.canStartVoidUltimate(),"clones never start Ultimate");}
        h.assertTrue(roles.size()==3&&slots.size()==4,"three roles and four distinct formation slots");
        copies.stream().filter(copy->copy.getPhase3CloneRole()==2).findFirst().orElseThrow().discard();
        invoke(goal,"summonPhase3Shadows",new Class<?>[]{net.minecraft.server.level.ServerLevel.class},h.getLevel());
        copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,b.getBoundingBox().inflate(30),ShenronBossEntity::isPhase3Clone);
        roles.clear();slots.clear();for(var copy:copies){copy.setNoAi(true);roles.add(copy.getPhase3CloneRole());slots.add(copy.getPersistentData().getInt("ShenronPhase3Slot"));}
        h.assertTrue(copies.size()==4&&slots.size()==4&&roles.size()==3,"replacing the attack clone preserves distinct slots and all roles");
        b.setNoAi(false);int claims=0;for(var copy:copies)if(copy.claimPhase3Attack())claims++;
        h.assertTrue(claims==1,"only one clone receives a formation attack slot");b.setNoAi(true);
        ShenronPhase3SkillSystem.clearForBoss(b);b.castInheritedPhase2Slash(target);
        h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(b)>0
                &&ShenronPhase1ProjectileSystem.threatensEscape(b,target.getBoundingBox(),4),
                "existing inherited projectile flight participates in the timed escape forecast");
        h.assertTrue(!ShenronPhase3SkillSystem.tacticalCapacity(b,"THROAT_GRAB"),"cannot grab into an unresolved allied volley");

        BlockPos closed=at.offset(128,0,0);platform(h,closed,15);
        var trapped=pig(h,Vec3.atBottomCenterOf(closed),true);trapped.setNoGravity(false);trapped.setOnGround(true);
        var watcher=boss(h,trapped.position().add(0,0,-6),true);watcher.setTarget(trapped);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(Math.abs(x)==2||Math.abs(z)==2)
            for(int y=0;y<4;y++)h.getLevel().setBlock(closed.offset(x,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);
        h.assertTrue(ShenronPhase3SkillSystem.prepareEscape(watcher,trapped,true)==null,"sealed terrain rejects every route");
        ShenronPhase3SkillSystem.spawnTornadoField(watcher);
        h.assertTrue(ShenronPhase3SkillSystem.tacticalZones(watcher)==0,"cannot verify escape: cancel field");
        for(int z=2;z<=3;z++)for(int y=0;y<4;y++)h.getLevel().setBlock(closed.offset(0,y,z),Blocks.AIR.defaultBlockState(),2);
        h.assertTrue(ShenronPhase3SkillSystem.prepareEscape(watcher,trapped,true)!=null,"narrow one-block exit is recognized for pig body");
        var ownerTag=b.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var oldCloneTag=copies.getFirst().saveWithoutId(new net.minecraft.nbt.CompoundTag());
        b.discard();watcher.discard();trapped.discard();
        h.runAfterDelay(6,()->{
            var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(ownerTag);
            h.assertTrue(h.getLevel().addFreshEntity(loaded),"owner reload creates a fresh formation lifetime");
            h.assertTrue(loaded.getActivePhase3CloneCount(h.getLevel())==0,"stale unloaded clone IDs cannot occupy formation slots");
            var oldClone=ModEntities.SHENRON.get().create(h.getLevel());oldClone.load(oldCloneTag);
            h.assertTrue(oldClone.isCombatSuppressed(),"late-loaded clone from previous owner lifetime cannot attack");oldClone.discard();
            var freshGoal=ShenronPhase2CombatGoal.commandGoal(loaded);
            invoke(freshGoal,"summonPhase3Shadows",new Class<?>[]{net.minecraft.server.level.ServerLevel.class},h.getLevel());
            h.assertTrue(loaded.getActivePhase3CloneCount(h.getLevel())==4,"new formation can use exactly four slots after reload");
            for(var copy:h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,loaded.getBoundingBox().inflate(30),ShenronBossEntity::isPhase3Clone))copy.discard();
            loaded.discard();target.discard();
            System.out.println("PHASE3_ROUTES_PASS spread=4 sealedCancelled=true narrowEscape=true roles=3 slots=4 sharedAttack=true reloadFormation=true");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=250)
    public static void committedAimAndRecovery(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(303,100,3));platform(h,at,40);Vec3 center=Vec3.atBottomCenterOf(at);
        var beamBoss=boss(h,center,true);var beamTarget=pig(h,center.add(0,0,12),false);var beam=cast(beamBoss,beamTarget,"PHASE3_BEAM");
        Vec3 beamAim=beamBoss.getPhase3AimPoint();
        var barrageBoss=boss(h,center.add(-22,0,0),true);var barrageTarget=pig(h,barrageBoss.position().add(0,0,12),false);
        var barrage=cast(barrageBoss,barrageTarget,"AIR_SLASH_BARRAGE");
        var arrowBoss=boss(h,center.add(22,0,0),true);var arrowTarget=pig(h,arrowBoss.position().add(0,0,12),false);var arrow=cast(arrowBoss,arrowTarget,"GIANT_ARROW");
        var missBoss=boss(h,center.add(-22,0,-20),true);var missTarget=pig(h,missBoss.position().add(0,0,2.5),false);missBoss.setYRot(0);
        var miss=cast(missBoss,missTarget,"THROAT_GRAB");missTarget.setPos(missBoss.position().add(0,0,12));
        var reflectBoss=boss(h,center.add(22,0,-20),true);var attacker=pig(h,reflectBoss.position().add(0,0,12),true);
        var reflect=cast(reflectBoss,attacker,"REFLECT_SHIELD");
        h.assertTrue(!ShenronPhase3SkillSystem.tryReflectDamage(reflectBoss,attacker.damageSources().mobAttack(attacker),1),"reflection is inactive during telegraph");
        BlockPos extra=at.offset(128,0,0);platform(h,extra,45);
        var grabBoss=boss(h,Vec3.atBottomCenterOf(extra).add(0,0,-20),true);grabBoss.setYRot(0);
        var grabbed=pig(h,grabBoss.position().add(0,0,2.5),true);var grab=cast(grabBoss,grabbed,"THROAT_GRAB");
        var holeBoss=boss(h,Vec3.atBottomCenterOf(extra).add(0,0,20),true);
        var holeTarget=pig(h,holeBoss.position().add(0,0,12),false);var hole=cast(holeBoss,holeTarget,"BLACK_HOLE");
        Vec3 holeCenter=holeBoss.getPhase3AimPoint();h.assertTrue(holeCenter!=null,"black hole locks warned zone before activation");
        var orbBoss=boss(h,Vec3.atBottomCenterOf(extra).add(-25,0,-25),true);
        var orbTarget=pig(h,orbBoss.position().add(0,0,18),false);var orb=cast(orbBoss,orbTarget,"VOID_ORB");
        var absorptionBoss=boss(h,Vec3.atBottomCenterOf(extra).add(-25,0,0),true);
        var basicBoss=boss(h,Vec3.atBottomCenterOf(extra).add(25,0,-25),true);basicBoss.setYRot(90);
        field(basicBoss,"phase1FacingYaw",-90F);field(basicBoss,"phase1TurnTick",0);
        var basicTarget=pig(h,basicBoss.position().add(Vec3.directionFromRotation(0,90).scale(1.1)),false);
        basicBoss.setTarget(basicTarget);basicSlash(basicBoss);
        h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(basicBoss.getYRot()-90))<=18,"basic attack cannot snap to stale pre-cast facing");
        var absorptionTarget=pig(h,absorptionBoss.position().add(0,0,10),false);
        absorptionTarget.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(1000);absorptionTarget.setAbsorptionAmount(500);
        float combined=absorptionTarget.getHealth()+absorptionTarget.getAbsorptionAmount();
        ShenronPhase3SkillSystem.punishAbsorption(absorptionBoss,absorptionTarget);
        h.assertTrue(absorptionTarget.getHealth()+absorptionTarget.getAbsorptionAmount()<combined,"real absorption value drives punish damage");
        absorptionTarget.setAbsorptionAmount(0);float plain=absorptionTarget.getHealth();
        ShenronPhase3SkillSystem.punishAbsorption(absorptionBoss,absorptionTarget);
        h.assertTrue(absorptionTarget.getHealth()==plain,"zero absorption means no punish damage");
        var state=new Object(){int tick;Vec3 arrowAim;boolean thrown;};
        h.onEachTick(()->{
            int t=++state.tick;
            if(t==3){beamTarget.setPos(center.add(10,0,12));barrageTarget.setPos(barrageBoss.position().add(10,0,12));}
            if(t==5)holeTarget.setPos(holeTarget.position().add(8,0,0));
            if(t==74)orbTarget.setPos(orbTarget.position().add(8,0,0));
            if(t<=82)orb.tick();
            if(t==81)h.assertTrue(hazards("VOID_ORBS").getOrDefault(orbBoss,List.of()).size()==1,"orb occupies a flank lane while preserving an escape corridor");
            if(t<=32)hole.tick();
            if(t==22){
                var holes=hazards("BLACK_HOLES").getOrDefault(holeBoss,List.of());
                h.assertTrue(holes.size()==1&&holeCenter.equals(field(holes.getFirst(),"center")),"black hole spawns at the warning, not the new target position");
            }
            if(grab.commandTestRunning()){
                grab.tick();
                if((int)field(grab,"remainingTicks")==0){
                    grab.stop();state.thrown=true;
                    h.assertTrue("AIR_SLASH_BARRAGE".equals(grabBoss.getPhase3Brain().next())
                            &&grabBoss.getPhase3Brain().state()==ShenronPhase1TacticalRules.State.RECOVERY,
                            "successful throw plans barrage after recovery, without immediate cast");
                }
            }
            if(t<=31){beam.tick();if(beam.commandTestRunning())h.assertTrue(beamAim.equals(beamBoss.getPhase3AimPoint()),"beam keeps committed line");}
            if(t<=54)barrage.tick();
            if(t<=172){arrow.tick();
                if(t==153){state.arrowAim=arrowBoss.getPhase3AimPoint();h.assertTrue(state.arrowAim!=null,"arrow commits before release");}
                if(t==155)arrowTarget.setPos(arrowBoss.position().add(10,0,12));
                if(t>155&&arrow.commandTestRunning())h.assertTrue(state.arrowAim.equals(arrowBoss.getPhase3AimPoint()),"arrow does not correct after dodge");
            }
            if(t<=5)miss.tick();
            if(t==6){miss.stop();h.assertTrue(missBoss.getPhase3Brain().next()==null,"missed grab has no barrage follow-up");}
            if(t<=62)reflect.tick();
            if(t==12)h.assertTrue(ShenronPhase3SkillSystem.tryReflectDamage(reflectBoss,attacker.damageSources().mobAttack(attacker),1),"reflection activates after telegraph");
            if(t==200){
                h.assertTrue(state.thrown&&holeTarget.getHealth()==10000&&orbTarget.getHealth()==10000,"throw completed; black hole and orb escape remain safe");
                h.assertTrue(!ShenronPhase3SkillSystem.tryReflectDamage(reflectBoss,attacker.damageSources().mobAttack(attacker),1),"reflection expires on the server entity clock");
                h.assertTrue(beamTarget.getHealth()==10000&&barrageTarget.getHealth()==10000&&arrowTarget.getHealth()==10000,
                        "beam/barrage/arrow dodge HP "+beamTarget.getHealth()+"/"+barrageTarget.getHealth()+"/"+arrowTarget.getHealth());
                for(var g:List.of(beam,barrage,arrow,miss,reflect,grab,hole,orb))g.stop();
                for(var e:List.of(beamBoss,barrageBoss,arrowBoss,missBoss,reflectBoss,beamTarget,barrageTarget,arrowTarget,missTarget,attacker,
                        grabBoss,grabbed,holeBoss,holeTarget,orbBoss,orbTarget,absorptionBoss,absorptionTarget,basicBoss,basicTarget))e.discard();
                System.out.println("PHASE3_AIM_PASS beamDodge=true barrageDodge=true arrowDodge=true grabMiss=true throwRecovery=true blackHoleDodge=true reflectTelegraph=true absorption=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void multiplayerLifecycle(GameTestHelper h)throws Exception {
        BlockPos at=h.absolutePos(new BlockPos(603,100,3));platform(h,at,15);
        var level=h.getLevel();
        var map=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");map.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)map.get(level.getServer().getPlayerList());
        var a=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase3A"));
        var b=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase3B"));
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
        boss.getPhase3Brain().started("AREA_CURSE",boss.tickCount);
        var tag=boss.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(level);loaded.load(tag);
        h.assertTrue(!loaded.getPhase3Brain().controlOpen(loaded.tickCount)&&loaded.getPhase3Brain().next()==null,"reload retains control grace without stale combo");loaded.discard();
        boss.setShield(0);field(boss,"hpDamageLockTicks",0);field(boss,"specialHpProtectionTicks",0);
        hp(boss,1);boss.invulnerableTime=0;boss.getRandom().setSeed(0);
        boss.hurt(b.damageSources().playerAttack(b),100);
        h.assertTrue(!boss.usesPhase3Tactics(),"lethal hit transitions out of Phase 3");
        h.runAfterDelay(5,()->{
            h.assertTrue(boss.getPhase3Brain().next()==null&&!boss.getPhase3Brain().ready(boss.tickCount),"phase transition clears tactical intent");
            boss.discard();for(var p:List.of(a,b)){online.remove(p.getUUID());level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);}
            System.out.println("PHASE3_MULTIPLAYER_PASS targetSwap=true disconnect=true counterThreshold=3 reloadGrace=true phaseChange=true");h.succeed();
        });
    }

}
