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
    private static Vec3 arena(GameTestHelper h,int offset){
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(offset,100,3));
        for(int x=-24;x<=24;x++)for(int z=-24;z<=24;z++)
            h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-24)>>4;x<=(at.getX()+24)>>4;x++)
            for(int z=(at.getZ()-24)>>4;z<=(at.getZ()+24)>>4;z++)h.getLevel().setChunkForced(x,z,true);
        return Vec3.atBottomCenterOf(at);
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
