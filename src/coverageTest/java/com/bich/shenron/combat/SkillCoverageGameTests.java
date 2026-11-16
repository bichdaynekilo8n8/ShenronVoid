package com.bich.shenron.combat;

import com.bich.shenron.command.ForceSkillTest;
import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class SkillCoverageGameTests {
    @GameTest(template="empty",timeoutTicks=30)
    public static void deniedFormationLeaseCannotLeaveAnOrphanBasicCombo(GameTestHelper h){
        Vec3 at=arena(h,3503);var b=boss(h,3,at);b.setNoAi(true);var p=target(h,at.add(0,0,1.5));b.setTarget(p);
        var s=new com.bich.shenron.entity.ai.ShenronTacticalRules.Situation(1.5,1.5,0,true,1,1,false,false,false,
                com.bich.shenron.entity.ai.ShenronCombatMemory.Profile.EMPTY);
        b.getCombatBrain().observe(p.getUUID(),s,com.bich.shenron.entity.ai.ShenronCombatMemory.Habits.EMPTY,false,false,0,false,false,0);
        b.tickCount=40;
        b.getCombatBrain().observe(p.getUUID(),s,com.bich.shenron.entity.ai.ShenronCombatMemory.Habits.EMPTY,false,false,0,false,false,40);
        h.assertTrue(b.getCombatBrain().basicReady(40),"a real melee decision is ready");
        h.assertTrue(b.claimPhase3Attack(),"another formation action owns the shared lease");
        h.assertTrue(!b.beginComboAttack(),"native start rejects the occupied lease");
        h.assertTrue(!b.isComboAttackActive(),"rejected native start must release the prepared queue");
        b.discard();p.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=6500)
    public static void absoluteCommandHasNaturalOnlinePlayerOpportunity(GameTestHelper h)throws Exception{
        var level=h.getLevel();Vec3 at=arena(h,4703);var b=boss(h,5,at);b.getRandom().setSeed(534+Long.getLong("shenron.director.seed",0));
        var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");field.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(java.util.Map<java.util.UUID,net.minecraft.server.level.ServerPlayer>)field.get(level.getServer().getPlayerList());
        var players=new java.util.ArrayList<net.neoforged.neoforge.common.util.FakePlayer>();
        for(int i=0;i<2;i++){
            var p=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Director"+i));
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setNoGravity(true);p.setPos(at.add(i==0?12:-12,0,0));
            p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);
            online.put(p.getUUID(),p);level.addNewPlayer(p);com.bich.shenron.command.CommandImmortality.set(p,true);players.add(p);
        }
        b.setTarget(players.getFirst());var state=new Object(){int age;};
        h.onEachTick(()->{
            int age=++state.age;
            keepTicking(h,b);
            for(int i=0;i<players.size();i++){
                var p=players.get(i);p.setPos(at.add(i==0?12:-12,0,0));p.setDeltaMovement(Vec3.ZERO);p.setHealth(p.getMaxHealth());
            }
            if(b.getSkillCoverage().uses("ABSOLUTE_COMMAND")>0||age==6400){
                int uses=b.getSkillCoverage().uses("ABSOLUTE_COMMAND");
                System.out.println("DIRECTOR_ONLINE_P5 ABSOLUTE_COMMAND="+uses+" age="+age+" blocked="+b.getSkillCoverage().state("ABSOLUTE_COMMAND").blocked);
                b.discard();for(var p:players){online.remove(p.getUUID());level.removePlayerImmediately(p,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);}
                h.assertTrue(uses>0,"natural command needs actual registered online subjects");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=50)
    public static void meteorNativeReleaseDoesNotConflictWithItsOwnPose(GameTestHelper h){release(h,"METEOR_SHOWER",3203);}
    @GameTest(template="empty",timeoutTicks=50)
    public static void vortexNativeReleaseDoesNotConflictWithItsOwnPose(GameTestHelper h){release(h,"ABYSS_VORTEX",3303);}
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void release(GameTestHelper h,String name,int offset){
        Vec3 at=arena(h,offset);var b=boss(h,5,at);b.setNoAi(true);
        var p=target(h,at.add(0,0,12));b.setTarget(p);
        h.assertTrue(!ShenronPhase5Mirror.conflicts(b,name),"native opening is initially legal");
        try{
            var goal=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.commandGoal(b);
            Class skill=Class.forName("com.bich.shenron.entity.ai.ShenronPhase2CombatGoal$Skill");
            var target=goal.getClass().getDeclaredField("target");target.setAccessible(true);target.set(goal,p);
            var activate=goal.getClass().getDeclaredMethod("activateSkill",skill,boolean.class);activate.setAccessible(true);
            activate.invoke(goal,Enum.valueOf(skill,name),false);
            h.assertTrue(!ShenronPhase5Mirror.conflicts(b,name),"own summoning pose is not a pre-existing field");
            for(int i=0;i<35;i++)goal.tick();
            h.assertTrue(b.getSkillCoverage().uses(name)==1,"native release must commit exactly once");
            h.assertTrue(ShenronPhase5Mirror.conflicts(b,name),"actual persistent field still prevents duplicates");
            goal.stop();
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        b.discard();p.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=2600)
    public static void phase1CreatesPulseOpeningAgainstStationaryMeleeTarget(GameTestHelper h){
        Vec3 at=arena(h,903);var b=boss(h,1,at);var p=target(h,at.add(0,0,1.5));b.setTarget(p);
        var state=new Object(){int age;};
        h.onEachTick(()->{
            p.setPos(at.add(0,0,1.5));p.setDeltaMovement(Vec3.ZERO);p.setHealth(p.getMaxHealth());
            if(++state.age==2500){
                var c=b.getSkillCoverage();
                System.out.println("DIRECTOR_P1_STATIONARY slash="+c.uses("VOID_SLASH")+" strike="+c.uses("ABYSS_STRIKE")+" pulse="+c.uses("VOID_PULSE"));
                h.assertTrue(c.uses("VOID_SLASH")>=2,"melee remains reachable");
                h.assertTrue(c.uses("ABYSS_STRIKE")>=2,"strike repeats beyond initial coverage");
                h.assertTrue(c.uses("VOID_PULSE")>=2,"boss creates ranged openings without target retreat");
                b.discard();p.discard();h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=8500)
    public static void phase2LongFightScriptedRanges(GameTestHelper h){longFight(h,2,8000,1103,
            new String[]{"INHERITED_SLASH","INHERITED_HEAL","SKY_LASERS","SHADOW_CLONES","GIANT_SWORD",
                    "AREA_CURSE","ABYSS_NOVA","VOID_GRASP","DARK_METEOR","VOID_TELEPORT","COUNTER_BURST"});}
    @GameTest(template="empty",timeoutTicks=14500)
    public static void phase3LongFightScriptedRanges(GameTestHelper h){longFight(h,3,14000,1403,
            new String[]{"INHERITED_SLASH","INHERITED_HEAL","SKY_LASERS","GIANT_SWORD","AREA_CURSE",
                    "THROAT_GRAB","PHASE3_CLONES","TORNADO_FIELD","BLACK_HOLE","AIR_SLASH_BARRAGE",
                    "GIANT_ARROW","RADIAL_SLASH","PHASE3_BEAM","VOID_ORB","ABSORPTION_PUNISH",
                    "VOID_TELEPORT","ABYSS_NOVA","VOID_GRASP","DARK_METEOR","COUNTER_BURST","REFLECT_SHIELD"});}
    @GameTest(template="empty",timeoutTicks=20500)
    public static void lindverLongFightCoversFourteenNativeSkills(GameTestHelper h){
        Vec3 at=arena(h,2003,96);var b=ModEntities.LINDVER.get().create(h.getLevel());
        LindverCombatController.configureStandalone(b);b.setPos(at);b.getRandom().setSeed(404+Long.getLong("shenron.director.seed",0));
        b.setHealth(b.getMaxHealth()*.2F);h.getLevel().addFreshEntity(b);
        var p=target(h,at.add(0,0,8));com.bich.shenron.command.CommandImmortality.set(p,true);b.setTarget(p);
        var state=new Object(){int age;};
        h.onEachTick(()->{
            int age=++state.age;keepTicking(h,b);p.setHealth(p.getMaxHealth());
            if(age%600==1)p.setPos(at.add(0,0,(age/600)%2==0?5:18));
            if(age==20000){
                var c=SkillCoverageData.load(b.getPersistentData().getCompound(SkillCoverageData.TAG),b.getUUID());
                java.util.List<String> missing=new java.util.ArrayList<>();StringBuilder counts=new StringBuilder("DIRECTOR_LONG_P4");
                for(int id=1;id<=14;id++){String name=Integer.toString(id);counts.append(' ').append(id).append('=').append(c.uses(name));
                    if(c.uses(name)==0)missing.add(name+":"+c.state(name).blocked+":offers="+c.state(name).offered+":attempts="+c.state(name).attempted);}
                System.out.println(counts+" entityAge="+b.tickCount+" distance="+b.distanceTo(p)
                        +" skill="+LindverCombatController.getCurrentSkillId(b)+" alive="+b.isAlive()
                        +" removed="+b.isRemoved()+" y="+b.getY());b.discard();p.discard();
                metrics(c,4);
                h.assertTrue(missing.isEmpty(),"missing Lindver native casts: "+missing);h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=18500)
    public static void phase5LongFightScriptedResourcesAndProjectiles(GameTestHelper h){
        String[] names=java.util.Arrays.stream(ShenronPhase5Rules.commandNames()).filter(s->!s.isEmpty())
                .map(s->s.toUpperCase(java.util.Locale.ROOT)).filter(s->!s.equals("ABSOLUTE_COMMAND"))
                .toArray(String[]::new);
        longFight(h,5,18000,2503,names);
    }
    private static void longFight(GameTestHelper h,int phase,int duration,int offset,String[] required){
        Vec3 at=arena(h,offset);var b=boss(h,phase,at);b.getRandom().setSeed(phase*103L+Long.getLong("shenron.director.seed",0));
        var p=target(h,at.add(0,0,10));b.setTarget(p);com.bich.shenron.command.CommandImmortality.set(p,true);
        p.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(1000000);p.setAbsorptionAmount(1000000);
        var state=new Object(){int age;};
        java.util.Map<String,double[]> plans=new java.util.HashMap<>();
        h.onEachTick(()->{
            int age=++state.age;
            String plan=b.getCombatBrain().opportunity.skill();
            keepTicking(h,b);
            if(plan!=null){double[] stats=plans.computeIfAbsent(plan,k->new double[]{1000,0,1000,0});
                stats[0]=Math.min(stats[0],b.distanceTo(p));stats[1]=Math.max(stats[1],b.distanceTo(p));
                stats[2]=Math.min(stats[2],Math.abs(b.getY()-p.getY()));stats[3]++;}
            if(age%5==1&&!b.isSpecialSkillCasting()&&!b.isComboAttackActive()){
                double range=switch((age/600)%3){case 0->1.5;case 1->5.5;default->15;};
                if(phase>=2){
                    Vec3 facing=b.getLookAngle().multiply(1,0,1).normalize();
                    p.setPos(new Vec3(Math.max(at.x-20,Math.min(at.x+20,b.getX()+facing.x*range)),at.y+.25,
                            Math.max(at.z-20,Math.min(at.z+20,b.getZ()+facing.z*range))));
                }else p.setPos(at.add(0,0,range));}
            p.setDeltaMovement(Vec3.ZERO);p.setHealth(p.getMaxHealth());p.setAbsorptionAmount(1000000);
            if(age%500==1){
                float health=phase==5?(age<6000?.7F:age<12000?.4F:.08F):.7F;
                hp(b,b.getMaxHealth()*health);
                if(phase==5)b.setShield(b.getMaxShield()*.4F);
            }
            if(age%25==0){
                var arrow=EntityType.ARROW.create(h.getLevel());arrow.setOwner(p);
                arrow.setPos(p.getEyePosition());arrow.setBaseDamage(.1);
                Vec3 delta=b.getEyePosition().subtract(p.getEyePosition());
                arrow.shoot(delta.x,delta.y,delta.z,2F,0);h.getLevel().addFreshEntity(arrow);
            }
            if(age==duration){
                var c=b.getSkillCoverage();StringBuilder counts=new StringBuilder("DIRECTOR_LONG_P"+phase);
                java.util.List<String> missing=new java.util.ArrayList<>();
                for(String name:required){counts.append(' ').append(name).append('=').append(c.uses(name))
                        .append("/offers:").append(c.state(name).offered).append("/attempts:").append(c.state(name).attempted);
                    if(c.uses(name)==0)missing.add(name+":"+c.state(name).blocked);}
                System.out.println(counts+" alive="+b.isAlive()+" phase="+b.getCombatPhase()+" sameTarget="+(b.getTarget()==p)
                        +" targetAlive="+p.isAlive()+" distance="+b.distanceTo(p)+" bossY="+b.getY()
                        +" cast="+com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(b)
                        +" brain="+b.getCombatBrain().state()+" entityAge="+b.tickCount+" special="+b.isSpecialSkillCasting()
                        +" combo="+b.isComboAttackActive()+" ultimate="+b.isUltimateCasting()
                        +" stunned="+ShenronStunHandler.isStunned(b));b.discard();p.discard();
                plans.forEach((name,stats)->System.out.println("PLAN_P"+phase+" "+name+" "+java.util.Arrays.toString(stats)));
                metrics(c,phase);
                h.assertTrue(missing.isEmpty(),"missing native casts: "+missing);h.succeed();
            }
        });
    }
    private static Vec3 arena(GameTestHelper h,int offset){
        return arena(h,offset,24);
    }
    private static Vec3 arena(GameTestHelper h,int offset,int radius){
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(offset,100,3));
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
        return Vec3.atBottomCenterOf(at);
    }
    private static void metrics(SkillCoverage coverage,int phase){
        int distinct=0,casts=0,failed=0,completed=0;
        for(String skill:coverage.skills()){
            var s=coverage.state(skill);if(s.uses>0)distinct++;casts+=s.uses;failed+=s.failed;completed+=s.completed;
        }
        System.out.println("DIRECTOR_METRICS_P"+phase+" distinct="+distinct+" casts="+casts+" completed="+completed
                +" failedStarts="+failed+" longestRepeat="+coverage.longestStreak());
    }
    private static void keepTicking(GameTestHelper h,net.minecraft.world.entity.Mob b){
        if(h.getLevel().isPositionEntityTicking(b.blockPosition()))return;
        int x=b.blockPosition().getX()>>4,z=b.blockPosition().getZ()>>4;
        int phase=b instanceof ShenronBossEntity shenron?shenron.getCombatPhase():4;
        System.out.println("DIRECTOR_FIXTURE_NON_TICKING phase="+phase+" age="+b.tickCount+" chunk="+x+","+z);
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)h.getLevel().setChunkForced(x+dx,z+dz,true);
    }
    private static Pig target(GameTestHelper h,Vec3 at){
        Pig p=EntityType.PIG.create(h.getLevel());p.setPos(at);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);
        h.getLevel().addFreshEntity(p);return p;
    }
    private static ShenronBossEntity boss(GameTestHelper h,int phase,Vec3 at){
        var b=ModEntities.SHENRON.get().create(h.getLevel());
        h.assertTrue(b.configurePhaseForCommand(phase,null),"phase fixture");
        b.setPos(at);b.setYRot(0);b.setYHeadRot(0);b.yBodyRot=0;h.getLevel().addFreshEntity(b);return b;
    }
    private static void hp(ShenronBossEntity b,float hp){
        try{var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);
            m.setAccessible(true);m.invoke(b,hp);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void phase1HealNaturalStartAndSaveLoad(GameTestHelper h){
        Vec3 at=arena(h,3);var b=boss(h,1,at);var p=target(h,at.add(0,0,12));b.setTarget(p);
        hp(b,b.getMaxHealth()*.4F);
        h.succeedWhen(()->{
            h.assertTrue(b.getSkillCoverage().uses("PHASE1_HEAL")>0,"natural Heal starts");
            CompoundTag saved=b.saveWithoutId(new CompoundTag());
            var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(saved);
            h.assertTrue(loaded.getUUID().equals(b.getUUID()),"UUID survives");
            h.assertTrue(loaded.getSkillCoverage().uses("PHASE1_HEAL")==1,"entity NBT survives load");
            loaded.setTarget(null);loaded.getPhase1Brain().lostTarget();
            loaded.setTarget(p);h.assertTrue(loaded.getSkillCoverage().uses("PHASE1_HEAL")==1,"target changes retain coverage");
            b.discard();p.discard();
        });
    }
    @GameTest(template="empty",timeoutTicks=160)
    public static void phase1TeleportUsesSameCoverage(GameTestHelper h){
        Vec3 at=arena(h,103);var b=boss(h,1,at);var p=target(h,at.add(0,0,20));b.setTarget(p);
        h.succeedWhen(()->{
            h.assertTrue(b.getSkillCoverage().uses("VOID_TELEPORT")>0,"separate Goal records natural teleport");
            h.assertTrue(b.getPhase1Brain().coverage()==b.getSkillCoverage(),"both systems share phase progress");
            b.discard();p.discard();
        });
    }
    private static void heavy(GameTestHelper h,int phase,int offset){
        Vec3 at=arena(h,offset);var b=boss(h,phase,at);var p=target(h,at.add(0,0,10));b.setTarget(p);
        b.getSkillCoverage().restore("GIANT_SWORD",0,4);
        h.succeedWhen(()->{
            h.assertTrue(b.getSkillCoverage().uses("GIANT_SWORD")>0,"eligible low-score sword starts naturally");
            h.assertTrue(b.isSpecialSkillCasting(),"native cast owns animation lock");
            b.discard();p.discard();
        });
    }
    @GameTest(template="empty",timeoutTicks=600)
    public static void phase2HeavyCoverage(GameTestHelper h){heavy(h,2,203);}
    @GameTest(template="empty",timeoutTicks=600)
    public static void phase3InheritedHeavyCoverage(GameTestHelper h){heavy(h,3,303);}

    @GameTest(template="empty",timeoutTicks=240)
    public static void phase4UltimateNeedsRageAndRecordsRealStart(GameTestHelper h){
        Vec3 at=arena(h,403);var b=ModEntities.LINDVER.get().create(h.getLevel());
        LindverCombatController.configureStandalone(b);b.setPos(at);b.setYRot(0);b.setYHeadRot(0);b.yBodyRot=0;
        var p=target(h,at.add(0,0,12));b.setTarget(p);h.getLevel().addFreshEntity(b);
        h.assertTrue(!LindverUltimateLaserSystem.canStart(h.getLevel(),b,p),"zero Rage blocks Ultimate");
        h.assertTrue(!LindverUltimateLaserSystem.start(h.getLevel(),b,p),"failed cast");
        h.assertTrue(SkillCoverageData.load(b.getPersistentData().getCompound(SkillCoverageData.TAG),b.getUUID()).uses("14")==0,"failed cast is not used");
        LindverRageSystem.setRageForCommand(b,100);
        h.succeedWhen(()->{
            var coverage=SkillCoverageData.load(b.getPersistentData().getCompound(SkillCoverageData.TAG),b.getUUID());
            h.assertTrue(coverage.uses("14")==1,"natural Ultimate committed once");
            h.assertTrue(coverage.state("14").attempted==1&&coverage.state("14").offered==1,"native ultimate records its real opportunity and attempt");
            h.assertTrue(LindverRageSystem.getRage(b)==2,"100 Rage paid, original +2 committed-cast reward retained");
            h.assertTrue(LindverCombatController.getCurrentSkillId(b)==14,"laser owns native channel");
            b.discard();p.discard();
        });
    }
    @GameTest(template="empty",timeoutTicks=240)
    public static void phase5RareUltimateBeatsBasicAndCommandIsIndependent(GameTestHelper h){
        Vec3 at=arena(h,503);var b=boss(h,5,at);var p=target(h,at.add(0,0,12));b.setTarget(p);
        h.assertTrue(ShenronPhase5Rules.commandForId(4)==null,"excluded inherited #4 stays excluded");
        h.succeedWhen(()->{
            h.assertTrue(b.getSkillCoverage().uses("LINDVER_SHADOW_ULTIMATE")>0,"rare ultimate starts naturally");
            h.assertTrue(b.getSkillCoverage().uses("SHADOW_CLONES")==0,"no excluded skill");
            b.setNoAi(true);var before=SkillCoverageData.save(b.getSkillCoverage(),b.getUUID());
            // ForceSkillTest snapshots/restores the entity; coverage must remain natural-only.
            com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.abortForBoss(b);
            var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
            h.assertTrue(ForceSkillTest.start(source,b,"INHERITED_SLASH"),"command test starts independently");
            ForceSkillTest.finish(b.getUUID());
            h.assertTrue(before.equals(SkillCoverageData.save(b.getSkillCoverage(),b.getUUID())),"command preserves natural progress");
            b.discard();p.discard();
        });
    }
    @GameTest(template="empty",timeoutTicks=40)
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void rejectedPhase5BeginKeepsCoverageDebt(GameTestHelper h){
        Vec3 at=arena(h,603);var b=boss(h,5,at);b.setNoAi(true);
        var p=target(h,at.add(0,0,12));b.setTarget(p);
        b.getSkillCoverage().restore("CELESTIAL_ANNIHILATION",0,4);
        h.assertTrue(!b.canCastInheritedPhase2Heal(),"full HP forbids inherited Heal");
        h.assertTrue(!CelestialAnnihilation.canStart(b),"Celestial requires original low-HP/Dominion conditions");
        try{
            var goal=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.commandGoal(b);
            Class skill=Class.forName("com.bich.shenron.entity.ai.ShenronPhase2CombatGoal$Skill");
            var activate=goal.getClass().getDeclaredMethod("activateSkill",skill,boolean.class);
            activate.setAccessible(true);activate.invoke(goal,Enum.valueOf(skill,"CELESTIAL_ANNIHILATION"),false);
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        h.assertTrue(b.getSkillCoverage().uses("CELESTIAL_ANNIHILATION")==0,"rejected native begin is not a use");
        h.assertTrue(b.getSkillCoverage().misses("CELESTIAL_ANNIHILATION")==4,"failed begin retains priority");
        h.assertTrue(!CelestialAnnihilation.casting(b),"no illegal cinematic");
        b.discard();p.discard();h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=40)
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void failedSummonAfterWindupIsNotCoverage(GameTestHelper h){
        Vec3 at=arena(h,703);var b=boss(h,5,at);b.setNoAi(true);
        // Target floats over empty air outside the platform: no legal shade spawn floor.
        var p=target(h,at.add(0,30,12));b.setTarget(p);
        b.getSkillCoverage().restore("LINDVER_SHADOW_ULTIMATE",0,4);
        try{
            var goal=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.commandGoal(b);
            Class skill=Class.forName("com.bich.shenron.entity.ai.ShenronPhase2CombatGoal$Skill");
            var targetField=goal.getClass().getDeclaredField("target");targetField.setAccessible(true);targetField.set(goal,p);
            var activate=goal.getClass().getDeclaredMethod("activateSkill",skill,boolean.class);
            activate.setAccessible(true);activate.invoke(goal,Enum.valueOf(skill,"LINDVER_SHADOW_ULTIMATE"),false);
            h.assertTrue(b.getSkillCoverage().uses("LINDVER_SHADOW_ULTIMATE")==0,"animation acceptance alone is not summon success");
            goal.tick();
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        h.assertTrue(b.getSkillCoverage().uses("LINDVER_SHADOW_ULTIMATE")==0,"failed safe placement cannot count");
        h.assertTrue(b.getSkillCoverage().misses("LINDVER_SHADOW_ULTIMATE")==4,"failed summon retains debt");
        b.discard();p.discard();h.succeed();
    }
}
