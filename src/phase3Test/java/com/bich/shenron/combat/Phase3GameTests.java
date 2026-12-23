package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.bich.shenron.entity.ai.*;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModDamageTypes;
import com.bich.shenron.registry.ModMobEffects;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
                h.assertTrue(state.states.contains(ShenronPhase1TacticalRules.State.OBSERVE)
                                && state.states.contains(ShenronPhase1TacticalRules.State.APPROACH),
                        "director resumes observing and approaching after casts: " + state.states);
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
        var centers = fields.stream().map(storm -> (Vec3) field(storm, "center")).toList();
        for (int i = 0; i < centers.size(); i++) {
            Vec3 center = centers.get(i);
            h.assertTrue(Math.abs(center.x - b.getX()) <= 18 && Math.abs(center.z - b.getZ()) <= 18,
                    "Every center is inside the 36x36 caster-centered square");
            for (Vec3 otherCenter : centers.subList(0, i))
                h.assertTrue(Math.max(Math.abs(center.x - otherCenter.x), Math.abs(center.z - otherCenter.z)) >= 7,
                        "Adjacent pull footprints do not overlap");
            for (int d = 0; d <= 10; d++) {
                Vec3 point = target.position().add(escape.scale(d));
                h.assertTrue(Math.max(Math.abs(point.x - center.x), Math.abs(point.z - center.z)) >= 4,
                        "Random columns leave the reserved escape corridor free");
            }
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
        var grabbed=pig(h,grabBoss.position().add(0,0,2.5),true);grabbed.setNoGravity(false);
        var grab=cast(grabBoss,grabbed,"THROAT_GRAB");
        var holeBoss=boss(h,Vec3.atBottomCenterOf(extra).add(0,0,20),true);
        var holeTarget=pig(h,holeBoss.position().add(0,0,12),false);var hole=cast(holeBoss,holeTarget,"BLACK_HOLE");
        Vec3 holeCenter=holeBoss.getPhase3AimPoint();h.assertTrue(holeCenter!=null,"black hole warns the initial target location");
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
        var state=new Object(){int tick;Vec3 arrowAim, releasePoint;boolean thrown;int heldTicks;double peak;float holeHealthAfterEscape;};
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
                h.assertTrue(holes.size()==1 && !holeCenter.equals(field(holes.getFirst(),"center"))
                        && holeBoss.getPhase3AimPoint().equals(field(holes.getFirst(),"center")),
                        "Black Hole tracks the moving target while charging and stays at the release position");
                state.holeHealthAfterEscape = holeTarget.getHealth();
                holeTarget.setPos(holeTarget.position().add(11, 0, 0));
                holeTarget.setDeltaMovement(Vec3.ZERO);
            }
            if(grab.commandTestRunning()){
                grab.tick();
                if (grabbed.getVehicle() == grabBoss) {
                    state.heldTicks++;
                    state.peak = Math.max(state.peak, grabbed.getY() - center.y);
                    var expected = grabBoss.throatGrabFeet(grabbed, grabBoss.throatGrabAge(0));
                    h.assertTrue(grabbed.position().distanceToSqr(expected) < .0001, "held target follows the right-hand attachment");
                }
                if((int)field(grab,"remainingTicks")==0){
                    String followUpState = " target=" + (grabBoss.getTarget() == grabbed)
                            + " landed=" + field(grab,"comboLanded") + " released=" + field(grab,"coverageRecorded")
                            + " phase=" + grabBoss.getCombatPhase() + " tactical=" + grabBoss.usesPhase3Tactics();
                    grab.stop();state.thrown=true;
                    state.releasePoint = grabbed.position();
                    grabbed.setNoAi(false);
                    h.assertTrue(grabbed.getVehicle() == null && state.heldTicks >= 90 && state.peak > .6
                                    && grabbed.getDeltaMovement().horizontalDistance() > 1,
                            "Abyssal Chokehold completed at tick " + t + ", held=" + state.heldTicks + ", lift=" + state.peak
                                    + ", caster=" + grabBoss.position() + ", target=" + grabbed.position());
                    h.assertTrue("AIR_SLASH_BARRAGE".equals(grabBoss.getPhase3Brain().next())
                            &&grabBoss.getPhase3Brain().state()==ShenronPhase1TacticalRules.State.OBSERVE
                            && !grabBoss.getPhase3Brain().ready(grabBoss.tickCount),
                            "successful throw plans barrage after recovery, without immediate cast"
                                    + followUpState + " next=" + grabBoss.getPhase3Brain().next()
                                    + " state=" + grabBoss.getPhase3Brain().state());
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
                h.assertTrue(state.thrown && state.holeHealthAfterEscape < 10000
                        && holeTarget.getHealth() == state.holeHealthAfterEscape && orbTarget.getHealth() == 10000,
                        "Throw completed; escaping the planted Black Hole stops further damage and Orb remains dodgeable");
                h.assertTrue(grabbed.onGround() && grabbed.position().subtract(state.releasePoint).horizontalDistance() > 2
                                && !grabbed.getPersistentData().contains("ShenronThrownBy"),
                        "released victim lands after a real forward flight and clears the throw receipt: "
                                + grabbed.position().subtract(state.releasePoint) + ", ground=" + grabbed.onGround()
                                + ", hits=" + grabbed.getPersistentData().getLong("ShenronImmortalHits"));
                h.assertTrue(grabbed.getPersistentData().getLong("ShenronImmortalHits") == 11,
                        "ten choke pulses and one terrain impact retain their native damage calls");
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
    @GameTest(template = "empty", batch = "phase3_absorption")
    @SuppressWarnings("unchecked")
    public static void absorptionPunishSendsOneConfirmedLoss(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        Vec3 center = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 3, 3)));
        var caster = boss(h, center, true);
        var victim = pig(h, center.add(0, 0, 6), false);
        victim.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(32);
        var observerProfile = new GameProfile(UUID.randomUUID(), "AbsorptionTest");
        var observer = new ServerPlayer(level.getServer(), level, observerProfile, ClientInformation.createDefault());
        observer.setPos(center);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        List<AbsorptionPunishPacket> cues = new ArrayList<>();
        new ServerGamePacketListenerImpl(level.getServer(), connection, observer,
                CommonListenerCookie.createInitial(observerProfile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof AbsorptionPunishPacket cue) cues.add(cue);
            }
        };
        // Capture the server's actual broadcast with a listener that needs no client login.
        var playersField = PlayerList.class.getDeclaredField("players");
        playersField.setAccessible(true);
        var players = (List<ServerPlayer>) playersField.get(level.getServer().getPlayerList());
        players.add(observer);
        float bossHealth = caster.getHealth(), bossAbsorption = caster.getAbsorptionAmount();
        try {
            ShenronPhase3SkillSystem.punishAbsorption(caster, victim);
            h.assertTrue(cues.isEmpty(), "A target with zero Absorption has no impact cue");

            victim.setAbsorptionAmount(16);
            victim.setInvulnerable(true);
            ShenronPhase3SkillSystem.punishAbsorption(caster, victim);
            h.assertTrue(cues.isEmpty() && victim.getAbsorptionAmount() == 16, "A rejected hit has no impact cue");
            victim.setInvulnerable(false);

            var clone = boss(h, center.add(2, 0, 0), true);
            try {
                clone.initializeShadowClone(caster);
                ShenronPhase3SkillSystem.punishAbsorption(clone, victim);
                float removed = 16 - victim.getAbsorptionAmount();
                h.assertTrue(removed > 0 && removed < 16 && cues.size() == 1 && cues.getFirst().removed() == removed,
                        "Partial absorption loss sends one cue with the actual amount");
            } finally {
                clone.discard();
            }

            victim.invulnerableTime = 0;
            victim.hurt(caster.damageSources().source(ModDamageTypes.SHENRON_VOID, caster), 2);
            h.assertTrue(cues.size() == 1, "Other Void damage cannot trigger the Skill 16 cue");

            victim.setAbsorptionAmount(4);
            victim.setHealth(.1F);
            victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            Vec3 impact = victim.getBoundingBox().getCenter();
            ShenronPhase3SkillSystem.punishAbsorption(caster, victim);
            h.assertTrue(victim.isAlive() && victim.getAbsorptionAmount() > 4, "Totem grants new Absorption after the hit");
            h.assertTrue(cues.size() == 2 && cues.getLast().removed() == 4 && cues.getLast().source().equals(impact),
                    "Totem replacement does not change the amount or location of the confirmed impact");
            h.assertTrue(caster.getHealth() == bossHealth && caster.getAbsorptionAmount() == bossAbsorption,
                    "The drain remains cosmetic for Shenron");
        } finally {
            players.remove(observer);
            channel.finishAndReleaseAll();
            caster.discard();
            victim.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "phase3_void_orb")
    @SuppressWarnings("unchecked")
    public static void voidOrbSweepsShapesAndImpactsOnce(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(1103, 100, 3));
        platform(h, base, 30);
        Vec3 origin = Vec3.atBottomCenterOf(base);
        var caster = boss(h, origin, true);
        var target = pig(h, origin.add(0, 0, 22), false);
        caster.setTarget(target);
        var profile = new GameProfile(UUID.randomUUID(), "VoidOrbObserver");
        var observer = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        observer.setPos(origin);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        List<VoidOrbPacket> packets = new ArrayList<>();
        new ServerGamePacketListenerImpl(level.getServer(), connection, observer,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof VoidOrbPacket orb) packets.add(orb);
            }
        };
        var playersField = PlayerList.class.getDeclaredField("players");
        playersField.setAccessible(true);
        var players = (List<ServerPlayer>) playersField.get(level.getServer().getPlayerList());
        var advance = ShenronPhase3SkillSystem.class.getDeclaredMethod("tickVoidOrbs",
                net.minecraft.server.level.ServerLevel.class, ShenronBossEntity.class);
        advance.setAccessible(true);
        List<LivingEntity> subjects = new ArrayList<>();
        players.add(observer);
        try {
            h.assertTrue(com.bich.shenron.command.ForceSkillTest.start(level.getServer().createCommandSourceStack(),
                    caster, "VOID_ORB"), "Normal Skill 17 executor accepts the cast");
            double rayY = base.getY() + 2.75;
            var muzzle = CastingSockets.shenron(caster, "void_orb", 79, CastingSockets.Socket.DUAL_PALM).point();
            caster.setPos(caster.position().add(0, rayY - muzzle.y, 0));
            muzzle = CastingSockets.shenron(caster, "void_orb", 79, CastingSockets.Socket.DUAL_PALM).point();
            target.setPos(muzzle.x, rayY - target.getEyeHeight(), origin.z + 22);
            caster.setPhase3AimPoint(new Vec3(muzzle.x, rayY, origin.z + 22));
            BlockPos slab = base.offset(0, 2, 3), wall = base.offset(0, 2, 9);
            level.setBlockAndUpdate(slab, Blocks.STONE_SLAB.defaultBlockState());
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            Vec3 impact = new Vec3(muzzle.x, rayY, wall.getZ());
            var corner = pig(h, impact.add(5.7, 0, 5.7), false);
            corner.setPos(corner.position().add(0, -.5 * corner.getBbHeight(), 0));
            var outside = pig(h, impact.add(6.15, 0, 0), false);
            var pulsed = pig(h, new Vec3(muzzle.x + .65, rayY, origin.z + 6.1), false);
            subjects.addAll(List.of(corner, outside, pulsed));
            double scale = caster.getAttackGrowthMultiplier() * caster.getAttackOutputScale();

            ShenronPhase3SkillSystem.chargeVoidOrb(caster, target, 0);
            ShenronPhase3SkillSystem.chargeVoidOrb(caster, target, .9);
            ShenronPhase3SkillSystem.launchVoidOrb(caster, target);
            for (int tick = 1; tick <= 20; tick++) {
                advance.invoke(null, level, caster);
                if (tick == 10) h.assertTrue(Math.abs(pulsed.getHealth() - (10000 - 10 * scale)) < .01,
                        "The scheduled pull pulse stays at 10 ticks, HP=" + pulsed.getHealth() + ", cue=" + packets.getLast());
            }

            var terminal = packets.stream().filter(p -> p.stage() == VoidOrbPacket.Stage.IMPACT).toList();
            h.assertTrue(terminal.size() == 1 && terminal.getFirst().to().distanceTo(impact) < 1e-5,
                    "The ray passes above the slab and produces one impact on the exact wall face");
            h.assertTrue(packets.stream().allMatch(p -> p.cast().equals(terminal.getFirst().cast())),
                    "Charge, flight and impact share one cast ID");
            h.assertTrue(packets.stream().filter(p -> p.stage() == VoidOrbPacket.Stage.FLIGHT && p.progress() > 0)
                    .allMatch(p -> Math.abs(p.from().distanceTo(p.to()) - ShenronPhase3HazardRules.VOID_ORB_SPEED) < 1e-5),
                    "Confirmed flight segments preserve the original speed");
            h.assertTrue(Math.abs(corner.getHealth() - (10000 - 1050 * scale)) < .01 && outside.getHealth() == 10000,
                    "The diagonal corner is inside the cubic blast and a point beyond one axis is outside");
            h.assertTrue(level.getBlockState(wall).is(Blocks.STONE) && level.getBlockState(slab).is(Blocks.STONE_SLAB),
                    "Impact does not break terrain");

            packets.clear();
            BlockPos muzzleWall = base.offset(0, 2, 1);
            level.setBlockAndUpdate(muzzleWall, Blocks.STONE.defaultBlockState());
            ShenronPhase3SkillSystem.launchVoidOrb(caster, target);
            advance.invoke(null, level, caster);
            var contact = packets.getLast();
            h.assertTrue(contact.stage() == VoidOrbPacket.Stage.IMPACT && contact.to().z == muzzleWall.getZ(),
                    "The orb cannot spawn through an adjacent muzzle block");

            level.setBlockAndUpdate(muzzleWall, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            packets.clear();
            ShenronPhase3SkillSystem.launchVoidOrb(caster, target);
            for (int tick = 0; tick < 55; tick++) advance.invoke(null, level, caster);
            var ranged = packets.getLast();
            h.assertTrue(ranged.stage() == VoidOrbPacket.Stage.IMPACT
                            && ranged.progress() == ShenronPhase3HazardRules.VOID_ORB_RANGE,
                    "The orb travels through targets and terminates at its original range");
        } finally {
            players.remove(observer);
            channel.finishAndReleaseAll();
            com.bich.shenron.command.ForceSkillTest.finish(caster.getUUID());
            caster.discard();
            target.discard();
            subjects.forEach(Entity::discard);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "shenron_casting")
    public static void socketCastClockAndCancellation(GameTestHelper h) {
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 10, 3)));
        var b = boss(h, at, true);
        b.beginSocketCast("giant_arrow");
        var release = CastingSockets.shenron(b, "giant_arrow", CastingSockets.ARROW_RELEASE, CastingSockets.Socket.PALM_L);
        b.setPos(at.add(1, 5, 2));
        h.assertTrue(CastingSockets.shenron(b, "giant_arrow", CastingSockets.ARROW_RELEASE,
                CastingSockets.Socket.PALM_L).point().distanceTo(release.point().add(1, 5, 2)) < .0001,
                "release recalculates after flight or teleport");
        h.runAfterDelay(3, () -> {
            h.assertTrue(b.socketCastAge(0) == 3, "socket clock follows the live server");
            b.endSocketCast();
            h.assertTrue(CastingSockets.interpolated(b, CastingSockets.Socket.PALM_L, 0) == null,
                    "no pending charge after cancellation");
            b.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "phase3_beam")
    public static void beamPreservesPiercingAndCover(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1620, 100, 3));
        platform(h, at, 44);
        var level = h.getLevel();
        var caster = boss(h, Vec3.atBottomCenterOf(at), true);
        Vec3 eye = caster.getEyePosition();
        Vec3 feet = eye.add(0, -0.52, 0);
        var near = pig(h, feet.add(0, 0, 5), false);
        var far = pig(h, feet.add(0, 0, 9), false);
        var covered = pig(h, feet.add(0, 0, 15), false);
        var outOfRange = pig(h, feet.add(0, 0, 39), false);
        var ally = pig(h, feet.add(0, 0, 3), false);
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("beam_allies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        caster.setTarget(covered);
        caster.setPhase3AimPoint(eye.add(0, 0, 15));
        BlockPos wall = BlockPos.containing(eye.add(0, 0, 11));
        for (int y = -1; y <= 1; y++) level.setBlock(wall.above(y), Blocks.OBSIDIAN.defaultBlockState(), 2);
        float hp = near.getHealth(), rearHp = far.getHealth(), safeHp = covered.getHealth();
        float distantHp = outOfRange.getHealth(), allyHp = ally.getHealth();

        ShenronPhase3SkillSystem.fireBeam(caster, covered);
        h.assertTrue(near.getHealth() < hp && far.getHealth() < rearHp,
                "The first eligible target does not absorb the native piercing beam");
        h.assertTrue(covered.getHealth() == safeHp && ally.getHealth() == allyHp,
                "Solid cover and allied status still protect targets");
        for (int y = -1; y <= 1; y++) level.setBlock(wall.above(y), Blocks.AIR.defaultBlockState(), 2);
        ShenronPhase3SkillSystem.fireBeam(caster, covered);
        h.assertTrue(covered.getHealth() < safeHp && outOfRange.getHealth() == distantHp,
                "Removing cover exposes the target but does not extend the 36-block range");
        for (var entity : List.of(caster, near, far, covered, outOfRange, ally)) entity.discard();
        scoreboard.removePlayerTeam(team);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "phase3_curse", timeoutTicks = 300)
    public static void areaCurseUsesExistingBoundsAndTiming(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1700, 100, 3));
        platform(h, at, 22);
        // The fixture drives the Goal synchronously. It needs loaded entity
        // sections, even when distant chunks have not begun autonomous ticking.
        h.startSequence().thenWaitUntil(() -> {
            for (int x : new int[]{0, 14, 16}) for (int z : new int[]{0, 8, 14})
                h.assertTrue(h.getLevel().hasChunkAt(at.offset(x, 0, z)),
                        "Curse fixtures must be in loaded chunks");
        }).thenExecute(() -> checkAreaCurse(h, at));
    }

    private static void checkAreaCurse(GameTestHelper h, BlockPos at) {
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var caster = boss(h, origin, true);
        var center = pig(h, origin.add(0, 0, 8), false);
        var corner = pig(h, origin.add(14.35, 0, 14.35), false);
        var outside = pig(h, origin.add(15.75, 0, 0), false);
        var above = pig(h, origin.add(0, caster.getBbHeight() + 15.75, 0), false);
        var ally = pig(h, origin.add(4, 0, 0), false);
        var scoreboard = h.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("area_curse_allies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);

        var interruptedCaster = boss(h, origin.add(-2, 0, 0), true);
        var cancelled = cast(interruptedCaster, center, "AREA_CURSE");
        for (int i = 0; i < 6; i++) cancelled.tick();
        h.assertTrue(field(cancelled, "areaCurseVisual") != null, "Charge cue exists before impact");
        cancelled.stop();
        h.assertTrue(field(cancelled, "areaCurseVisual") == null && !ShenronStunHandler.isStunned(center),
                "Interrupted windup drops its cue and never applies the curse");
        interruptedCaster.discard();

        var goal = cast(caster, center, "AREA_CURSE");
        while ((int) field(goal, "remainingTicks") > AreaCurseRules.IMPACT_REMAINING
                && goal.commandTestRunning()) goal.tick();
        h.assertTrue(goal.commandTestRunning() && (int) field(goal, "remainingTicks") == AreaCurseRules.IMPACT_REMAINING,
                "Native cast reaches its release tick");
        h.assertTrue(!ShenronStunHandler.isStunned(center) && !ShenronStunHandler.isStunned(corner),
                "No status before the authoritative impact tick");
        goal.tick();
        for (var victim : List.of(center, corner)) {
            var slow = victim.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            var weak = victim.getEffect(MobEffects.WEAKNESS);
            h.assertTrue(slow != null && slow.getDuration() == 60 && slow.getAmplifier() == 9
                    && weak != null && weak.getDuration() == 400 && weak.getAmplifier() == 9
                    && victim.getPersistentData().getInt("ShenronStunTicks") == 60
                    && victim.getPersistentData().getInt("ShenronStunStrength") == 10,
                    "Authored statuses on release at " + victim.position().subtract(origin) + ": "
                            + slow + ", " + weak + ", stun " + victim.getPersistentData().getInt("ShenronStunTicks"));
            h.assertTrue(victim.getHealth() == 10000, "Area Curse does not deal damage");
        }
        for (var exempt : List.of(outside, above, ally))
            h.assertTrue(!ShenronStunHandler.isStunned(exempt) && !exempt.hasEffect(MobEffects.WEAKNESS),
                    "Allies and victims outside the native volume are exempt");
        h.assertTrue(field(goal, "areaCurseVisual") == null, "Release consumes the pre-impact cue");
        goal.stop();
        for (var entity : List.of(caster, center, corner, outside, above, ally)) entity.discard();
        scoreboard.removePlayerTeam(team);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "phase3_tornado", timeoutTicks = 680)
    public static void tornadoFieldCoverAndClock(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1540, 100, 3));
        platform(h, at, 34);
        var level = h.getLevel();
        var caster = boss(h, Vec3.atBottomCenterOf(at).add(0, 4, 0), true);
        var target = pig(h, Vec3.atBottomCenterOf(at).add(0, 0, 10), true);
        target.setNoGravity(false);
        target.setOnGround(true);
        caster.setTarget(target);
        ShenronPhase3SkillSystem.spawnTornadoField(caster);
        var storms = hazards("TORNADOES").getOrDefault(caster, List.of());
        h.assertTrue(storms.size() == 4, "Phase 3 still spawns four tornadoes");
        var first = storms.getFirst();
        Vec3 center = (Vec3) field(first, "center");
        UUID id = (UUID) field(first, "visualId");
        var visual = (ShenronSilverTornadoEntity) level.getEntity(id);
        h.assertTrue(visual != null, "Each live hazard has a tracked visual");
        h.assertTrue(center.y == at.getY() && visual.position().equals(center),
                "The airborne caster places the visual and hazard on the ground");

        BlockPos cover = BlockPos.containing(center.add(1.70, 0, 0));
        for (int y = 0; y < 5; y++) for (int z = -1; z <= 1; z++)
            level.setBlock(cover.offset(0, y, z), Blocks.OBSIDIAN.defaultBlockState(), 2);
        var sheltered = pig(h, center.add(3.0, 0, 0), false);
        var exposed = pig(h, center.add(-3.0, 0, -3.0), false);
        var ally = pig(h, center.add(-2, 0, 2), false);
        var core = pig(h, center, false);
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("tornado_field_allies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        Vec3 shelteredStart = sheltered.position(), exposedStart = exposed.position(), allyStart = ally.position();
        float shelteredHealth = sheltered.getHealth(), exposedHealth = exposed.getHealth(), allyHealth = ally.getHealth();
        int[] coreLeftAtTick = {-1};

        h.runAfterDelay(2, () -> h.assertTrue(exposed.getDeltaMovement().dot(center.subtract(exposedStart)) > 0,
                "Open corner of the square footprint receives inward motion"));
        h.runAfterDelay(9, () -> h.assertTrue(exposed.getHealth() == exposedHealth,
                "No damage before the first half-second interval"));
        h.runAfterDelay(12, () -> {
            h.assertTrue(exposed.getHealth() == exposedHealth - 6, "First pulse deals exactly 6 magic");
            h.assertTrue(sheltered.getHealth() == shelteredHealth && sheltered.position().distanceToSqr(shelteredStart) < 0.01,
                    "A solid wall blocks pull and damage");
            h.assertTrue(ally.getHealth() == allyHealth && ally.position().distanceToSqr(allyStart) < 0.01,
                    "Allies receive neither pull nor damage");
            var slow = core.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            var vortex = core.getEffect(ModMobEffects.VORTEX);
            h.assertTrue(slow != null && slow.getAmplifier() == 0 && slow.getDuration() >= 199
                    && vortex != null && vortex.getDuration() >= 199,
                    "Remaining in the center refreshes Slowness I and Vortex to 10 seconds");
            core.setPos(Vec3.atBottomCenterOf(at).add(0, 16, 0));
            core.setDeltaMovement(Vec3.ZERO);
            coreLeftAtTick[0] = core.tickCount;
            for (int y = 0; y < 5; y++) for (int z = -1; z <= 1; z++)
                level.setBlock(cover.offset(0, y, z), Blocks.AIR.defaultBlockState(), 2);
        });
        h.runAfterDelay(24, () -> {
            h.assertTrue(exposed.getHealth() == exposedHealth - 12 && sheltered.getHealth() == shelteredHealth - 6,
                    "The second pulse adds exactly 6 and exposes the target after cover is removed");
            for (var entity : List.of(sheltered, exposed, ally)) entity.discard();
            scoreboard.removePlayerTeam(team);
            level.setBlock(BlockPos.containing(center).below(), Blocks.STONE_SLAB.defaultBlockState(), 2);
        });
        h.runAfterDelay(26, () -> h.assertTrue(visual.getY() == center.y - .5
                        && ((Vec3) field(first, "center")).y == visual.getY(),
                "Removing half a block snaps the hazard and its visual to the slab's collision surface"));
        h.runAfterDelay(205, () -> h.assertTrue(core.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && core.hasEffect(ModMobEffects.VORTEX), "Both debuffs linger after exiting the center"));
        h.onEachTick(() -> {
            if (coreLeftAtTick[0] < 0 || core.isRemoved()
                    || core.tickCount - coreLeftAtTick[0] < AbyssVortexRules.EFFECT_DURATION + 1) return;
            h.assertTrue(!core.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Slowness expires after 200 entity ticks");
            h.assertTrue(!core.hasEffect(ModMobEffects.VORTEX), "Vortex expires after leaving the center");
            core.discard();
        });
        h.runAfterDelay(599, () -> {
            h.assertTrue(core.isRemoved(), "The core victim completed its status expiry checks");
            h.assertTrue(level.getEntity(id) == visual, "Visual survives with the hazard through its last second");
            int age = ShenronSilverTornadoEntity.DURATION_TICKS - (int) field(first, "remainingTicks");
            h.assertTrue(Math.abs(age - visual.visualAge(0)) <= 1, "Tracked age matches server work ticks");
        });
        h.runAfterDelay(601, () -> {
            h.assertTrue(level.getEntity(id) == null && hazards("TORNADOES").getOrDefault(caster, List.of()).isEmpty(),
                    "Remaining visuals and hazard state expire after 600 work ticks");
            ShenronPhase3SkillSystem.spawnTornadoField(caster);
            h.assertTrue(hazards("TORNADOES").getOrDefault(caster, List.of()).size() == 4,
                    "Expiry releases the cast's slots");
            h.assertTrue(caster.enterPhaseFourInsteadOfDying(caster.damageSources().mobAttack(target)),
                    "Lethal Phase 3 damage transitions the caster to Phase 4");
        });
        h.runAfterDelay(605, () -> {
            h.assertTrue(hazards("TORNADOES").getOrDefault(caster, List.of()).isEmpty(), "Phase change clears the field");
            caster.discard();
            target.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "phase3_black_hole", timeoutTicks = 190)
    public static void blackHoleLifetimeAndAllies(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1470, 100, 3));
        platform(h, at, 25);
        var level = h.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var caster = boss(h, origin, true);
        var target = pig(h, origin.add(0, 0, 12), false);
        target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(12);
        target.setAbsorptionAmount(12);
        var goal = cast(caster, target, "BLACK_HOLE");
        h.assertTrue(ShenronPhase3SkillSystem.blackHoleCenter(target).equals(caster.getPhase3AimPoint()),
                "Charge starts at the target");
        Vec3 releasePosition = target.position().add(0, 0, 7);
        Vec3 center = releasePosition.add(0, target.getBbHeight() * .45, 0);
        var pulled = pig(h, center.add(-3, 0, 3), false);
        var ally = pig(h, center.add(2, 0, 0), false);
        var blastOnly = pig(h, center.add(6, 0, 0), false);
        var outsideSphere = pig(h, center.add(7, 0, 7), false);
        var item = new ItemEntity(level, center.x + 3, center.y, center.z - 3, new ItemStack(Items.COBBLESTONE));
        item.setNoGravity(true);
        item.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(item);
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("black_hole_allies");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        Vec3 allyStart = ally.position();
        float pulledHealth = pulled.getHealth(), allyHealth = ally.getHealth();
        float blastHealth = blastOnly.getHealth(), outsideHealth = outsideSphere.getHealth();
        blastOnly.getAttribute(Attributes.ARMOR).setBaseValue(20);

        var state = new Object() {
            int tick, firstTick, firstRemaining;
            Object hole;
            double closest = pulled.position().distanceToSqr(center);
            boolean inwardVelocity, pulledItem, checkedFirstTwoPulses;
        };
        h.onEachTick(() -> {
            if (++state.tick == 5) {
                target.setPos(releasePosition);
                target.setDeltaMovement(Vec3.ZERO);
            }
            if (state.tick < 16) pulled.invulnerableTime = 40;
            if (state.tick <= 30) goal.tick();
            var holes = hazards("BLACK_HOLES").getOrDefault(caster, List.of());
            if (!holes.isEmpty()) {
                state.hole = holes.getFirst();
                int remaining = (int) field(state.hole, "remainingTicks");
                if (state.firstTick == 0) {
                    state.firstTick = state.tick;
                    state.firstRemaining = remaining;
                    h.assertTrue(remaining >= 139, "Observation begins with the full 140-tick hazard");
                    h.assertTrue(center.equals(field(state.hole, "center")),
                            "Black Hole is planted where the target moved before release");
                }
                if (remaining == 138) {
                    h.assertTrue(pulled.getHealth() == pulledHealth - 6, "Two consecutive ticks pierce the victim's i-frames");
                    h.assertTrue(target.getAbsorptionAmount() == 6, "Both damage components count against absorption");
                    state.checkedFirstTwoPulses = true;
                }
                Vec3 toward = center.subtract(pulled.position());
                state.closest = Math.min(state.closest, toward.lengthSqr());
                state.inwardVelocity |= pulled.getDeltaMovement().dot(toward) > 0.05;
                state.pulledItem |= item.getDeltaMovement().dot(center.subtract(item.position())) > 0.05;
                h.assertTrue(blastOnly.getHealth() == blastHealth, "Blast-only target stays safe during suction");
                return;
            }
            if (state.firstTick == 0) return;
            h.assertTrue(state.tick - state.firstTick == state.firstRemaining, "Blast occurs on the final suction tick");
            h.assertTrue(pulled.getHealth() < pulledHealth && (state.inwardVelocity || state.closest < 3),
                    "Hostile target is pulled and damaged: hp=" + pulled.getHealth() + "/" + pulledHealth
                            + " nearest distance squared=" + state.closest);
            h.assertTrue(state.checkedFirstTwoPulses && state.pulledItem, "The hazard pulls objects and applies both damage components");
            h.assertTrue(field(state.hole, "capturedEntities").equals(Set.of(target.getUUID(), pulled.getUUID(), item.getUUID())),
                    "Both enemies and the dropped item count once; allies and blast-only victims do not count");
            h.assertTrue((double) field(state.hole, "damageDealt") == 840, "140 ticks deal 840 actual HP and absorption damage");
            h.assertTrue(blastOnly.getHealth() == blastHealth - 3718,
                    "Blast applies (10 + 2 x 840) x (1 + .4 x 3) once as magic explosion damage");
            h.assertTrue(outsideSphere.getHealth() == outsideHealth, "Blast respects the spherical boundary");
            h.assertTrue(ally.getHealth() == allyHealth && ally.position().distanceToSqr(allyStart) < 0.01,
                    "The caster's ally receives neither pull nor damage");
            goal.stop();
            for (var entity : List.of(caster, target, pulled, ally, blastOnly, outsideSphere, item)) entity.discard();
            scoreboard.removePlayerTeam(team);
            h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void chokeholdSafety(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(1210, 100, 3));
        platform(h, at, 16);
        var level = h.getLevel();
        var center = Vec3.atBottomCenterOf(at);
        var blocked = boss(h, center, true);
        blocked.setYRot(0);
        var hidden = pig(h, center.add(0, 0, 2.6), true);
        for (int y = 0; y < 3; y++) level.setBlockAndUpdate(at.offset(0, y, 1), Blocks.OBSIDIAN.defaultBlockState());
        var blockedCast = cast(blocked, hidden, "THROAT_GRAB");
        var interrupt = boss(h, center.add(8, 0, 0), true);
        interrupt.setYRot(0);
        var passenger = pig(h, interrupt.position().add(0, 0, 2.5), true);
        passenger.setNoGravity(false);
        var interruptCast = cast(interrupt, passenger, "THROAT_GRAB");
        var elapsed = new int[1];
        h.onEachTick(() -> {
            int tick = ++elapsed[0];
            if (blockedCast.commandTestRunning()) blockedCast.tick();
            if (interruptCast.commandTestRunning()) interruptCast.tick();
            h.assertTrue(hidden.getVehicle() == null && blocked.position().distanceToSqr(center) < .0001
                    && hidden.getPersistentData().getLong("ShenronImmortalHits") == 0, "solid wall prevents contact and damage");
            if (tick == 15) {
                h.assertTrue(passenger.getVehicle() == interrupt && passenger.getY() > center.y + .4,
                        "unobstructed victim is lifted at the hand before interruption");
                h.assertTrue(interrupt.enterPhaseFourInsteadOfDying(interrupt.damageSources().mobAttack(passenger)),
                        "The real Phase 3 to Phase 4 transition interrupts a held cast");
            }
            if (tick == 21) {
                h.assertTrue(passenger.getVehicle() == null && !passenger.isNoGravity() && interrupt.throatGrabAge(0) < 0,
                        "phase change clears the grab without leaving an abnormal physics flag");
                blockedCast.stop();
                interruptCast.stop();
                for (var entity : List.of(blocked, hidden, interrupt, passenger)) entity.discard();
                h.succeed();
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
