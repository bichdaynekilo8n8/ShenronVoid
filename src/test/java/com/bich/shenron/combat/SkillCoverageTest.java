package com.bich.shenron.combat;

import com.bich.shenron.entity.ai.ShenronPhase1TacticalRules;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SkillCoverageTest {
    @Test void nativeCastCountsOnlyOnceAndAnInterruptedWindupKeepsDebt(){
        SkillCoverage c=new SkillCoverage();
        c.restore("14",0,8);
        c.offered("14");c.attempted("14");c.begin("14");
        assertEquals(0,c.uses("14"));
        c.finished("14",false,false);
        assertEquals(1,c.state("14").failed);
        assertEquals(8,c.misses("14"));

        c.offered("14");c.attempted("14");c.begin("14");
        c.release("14",50);c.release("14",51);
        c.finished("14",true,false);c.finished("14",true,false);
        assertEquals(2,c.state("14").started);
        assertEquals(1,c.uses("14"));
        assertEquals(1,c.state("14").completed);
        assertEquals(50,c.state("14").lastCommittedAt);
    }
    @Test void everyLegalSkillDebutsPromptlyEvenAgainstAPreparedHighWeightFavorite(){
        String[] pool=Arrays.stream(ShenronPhase5Rules.commandNames()).filter(s->!s.isEmpty())
                .map(s->s.toUpperCase(Locale.ROOT)).toArray(String[]::new);
        int[] weights=new int[pool.length];Arrays.fill(weights,1);weights[0]=100000;
        for(int seed=0;seed<16;seed++){
            SkillCoverage coverage=new SkillCoverage();Random random=new Random(seed);
            for(int turn=0;turn<pool.length*2;turn++){
                int pick=coverage.choose(pool,weights,new boolean[pool.length],random.nextDouble(),pool[0]);
                coverage.started(pool[pick]);
            }
            for(String skill:pool)assertTrue(coverage.uses(skill)>0,"starved legal skill "+skill+" seed="+seed);
            assertTrue(coverage.longestStreak()<=2,"a favorite cannot monopolize the cast channel");
        }
    }
    // Keep the previous IDE/Gradle method filter valid and verify old four-miss save data.
    @Test void fourMissesReserveNextEligibleOpeningAndFailedStartKeepsDebt(){
        SkillCoverage c=new SkillCoverage();String[] pool={"basic","rare"};int[] weights={10000,1};
        c.started("basic");c.restore("rare",0,4);
        assertEquals(1,c.choose(pool,weights,new boolean[2]));
        int debt=c.misses("rare");c.attempted("rare");c.failed("rare","NO_SAFE_FLOOR");
        assertEquals(0,c.uses("rare"));
        for(int retry=0;retry<2;retry++){
            assertEquals(0,c.choose(pool,weights,new boolean[2]));
            assertEquals(debt,c.misses("rare"));
        }
        assertEquals(1,c.choose(pool,weights,new boolean[2]));
        c.started("rare");assertEquals(0,c.misses("rare"));
        c.restore("rare",1,4);c.started("basic");
        assertEquals(1,c.choose(pool,weights,new boolean[2]),"coverage remains active after the first use");
    }
    @Test void longBattlesRemainDiverseAcrossSeedsAndExtremeWeights(){
        for(int seed=0;seed<32;seed++){
            Random random=new Random(seed);SkillCoverage c=new SkillCoverage();
            String[] names=Arrays.stream(ShenronPhase5Rules.commandNames()).filter(s->!s.isEmpty()).toArray(String[]::new);
            int[] weights=new int[names.length];Arrays.fill(weights,1);weights[0]=100000;
            int longest=0;
            for(int turn=0;turn<4096;turn++){
                int pick=c.choose(names,weights,new boolean[names.length],random.nextDouble());
                assertTrue(pick>=0);c.attempted(names[pick]);c.started(names[pick]);c.finished(names[pick],true,false);
                longest=Math.max(longest,c.streak());
                if(turn==2047)for(String name:names)assertTrue(c.uses(name)>0,name);
            }
            for(String name:names)assertTrue(c.uses(name)>20,"continued use: "+name);
            assertTrue(longest<=3,"repeat streak "+longest);
            if(seed==0)System.out.println("DIRECTOR seeds=32 decisions=4096 distinct="+names.length+
                    " minUses="+Arrays.stream(names).mapToInt(c::uses).min().orElseThrow()+" longestRepeat="+longest);
        }
    }
    @Test void failedStartsBackOffWithoutClaimingUseOrLosingDebt(){
        SkillCoverage c=new SkillCoverage();String[] pool={"basic","rare"};int[] weights={10000,1};
        c.restore("rare",0,20);assertEquals(1,c.choose(pool,weights,new boolean[2]));
        c.attempted("rare");c.failed("rare","NO_SAFE_FLOOR");
        assertEquals(0,c.uses("rare"));assertEquals(1,c.state("rare").failed);
        for(int i=0;i<2;i++)assertEquals(0,c.choose(pool,weights,new boolean[2]));
        assertEquals(1,c.choose(pool,weights,new boolean[2]));
        c.started("rare");assertEquals(0,c.misses("rare"));assertEquals("",c.state("rare").blocked);
    }
    @Test void closedWindowsNeverAccumulateEligibilityAndRareReopensAfterPreviousUse(){
        SkillCoverage c=new SkillCoverage();String[] pool={"Heal","Ultimate","Summon"};boolean[] rare={true,true,true};
        c.started("Ultimate");
        for(int i=0;i<100;i++)assertEquals(-1,c.choose(pool,new int[3],rare));
        for(String skill:pool){assertEquals(0,c.misses(skill));assertEquals(0,c.state(skill).eligible);}
        assertEquals(1,c.choose(pool,new int[]{0,1,0},rare));
        assertEquals(1,c.uses("Ultimate"));assertEquals(1,c.state("Ultimate").offered);
    }
    @Test void nbtRoundTripAndDifferentBodyCannotClaimProgress(){
        UUID owner=UUID.randomUUID();SkillCoverage c=new SkillCoverage();
        c.attempted("heal");c.started("heal",1234);c.finished("heal",true,true);
        c.choose(new String[]{"ultimate"},new int[]{1},new boolean[1]);
        c.attempted("ultimate");c.failed("ultimate","CONTROL_LOCK");
        CompoundTag tag=SkillCoverageData.save(c,owner);
        var loaded=SkillCoverageData.load(tag.copy(),owner);
        assertEquals(tag,SkillCoverageData.save(loaded,owner));
        assertEquals(1234,loaded.state("heal").lastCommittedAt);assertEquals(c.decisions(),loaded.decisions());
        assertEquals(1,loaded.state("heal").completed);assertEquals(1,loaded.state("heal").hits);
        assertEquals(0,SkillCoverageData.load(tag,UUID.randomUUID()).uses("heal"));
        CompoundTag legacy=new CompoundTag();legacy.putUUID("Owner",owner);
        CompoundTag skill=new CompoundTag();skill.putInt("Uses",2);skill.putInt("Misses",4);legacy.put("heal",skill);
        assertEquals(2,SkillCoverageData.load(legacy,owner).uses("heal"));
    }
    @Test void targetLossAndInterruptKeepPhaseCoverage(){
        var brain=new ShenronPhase1TacticalRules();brain.coverage().started("VOID_SLASH");
        brain.coverage().choose(new String[]{"VOID_PULSE"},new int[]{1},new boolean[1]);
        brain.lostTarget();brain.reset();brain.interrupted(100);
        assertEquals(1,brain.coverage().uses("VOID_SLASH"));assertEquals(1,brain.coverage().misses("VOID_PULSE"));
    }
    @Test void combosDoNotSuspendLindverOpportunityAccounting(){
        SkillCoverage c=new SkillCoverage();int[] scores=new int[14];Arrays.fill(scores,1);scores[13]=10000;
        for(int turn=0;turn<512;turn++){
            int pick=LindverSkillSelectionRules.chooseCoverage(scores,c,true);
            c.started(LindverSkillSelectionRules.coverageSkill(pick));
        }
        for(int id=1;id<=13;id++)assertTrue(c.uses(Integer.toString(id))>5,"Lindver #"+id);
    }
    @Test void phase5HasExactly35MappedIdsAndKeepsFourAbsent(){
        assertNull(ShenronPhase5Rules.commandForId(4));
        assertEquals(35,Arrays.stream(ShenronPhase5Rules.commandNames()).filter(s->!s.isEmpty()).distinct().count());
    }
    @Test void hardGatesAndRejectedNativeStartsNeverBecomeCasts(){
        SkillCoverage c=new SkillCoverage();String[] pool={"basic","conditional"};
        for(int i=0;i<100;i++)assertEquals(0,c.choose(pool,new int[]{3000,0},new boolean[]{false,true}));
        assertEquals(0,c.misses("conditional"));assertEquals(0,c.uses("conditional"));
        c.restore("conditional",0,32);c.attempted("conditional");c.failed("conditional","NO_SAFE_PLACEMENT");
        assertEquals(0,c.choose(pool,new int[]{3000,1},new boolean[]{false,true}));
        assertEquals(32,c.misses("conditional"));assertEquals(0,c.uses("conditional"));
        assertEquals(1,c.state("conditional").failed);
        c.started("conditional");assertEquals(0,c.misses("conditional"));assertEquals(0,c.state("conditional").retry);
    }
    @Test void rareReturnGetsRecencyValueWithoutAccruingIllegalOffers(){
        SkillCoverage c=new SkillCoverage();String[] names={"basic","conditional"};
        for(int turn=0;turn<100;turn++){assertEquals(0,c.choose(names,new int[]{100000,0},new boolean[2]));c.started("basic");}
        assertEquals(0,c.misses("conditional"));assertEquals(0,c.state("conditional").offered);
        assertEquals(1,c.choose(names,new int[]{100000,1},new boolean[2]));
        assertEquals(0,c.uses("conditional"),"recency must never fabricate a cast");
    }
    @Test void movementPlansHaveProgressDeadlineBackoffAndCommitCancellation(){
        var p=new TacticalOpportunityPlan();p.prepare("ranged",15,2,0);assertEquals(15,p.range(3));
        p.update(4,20);p.update(4,61);assertFalse(p.active(),"stalled plan expires");
        p.prepare("ranged",15,4,62);assertFalse(p.active(),"retry backoff");
        p.prepare("ranged",15,4,162);assertTrue(p.active());p.committed("ranged",165);assertFalse(p.active());
        p.reset();p.prepare("melee",2,25,200);p.update(15,220);p.update(8,240);p.update(3,261);p.update(3,271);
        assertFalse(p.active(),"absolute timeout even with progress");
    }
    @Test void resourceWindowsKeepOrdinaryMovementAndExpire(){
        var p=new TacticalOpportunityPlan();p.prepareWindow("ABSOLUTE_COMMAND",100);
        assertTrue(p.window());assertFalse(p.positioning());assertEquals(7,p.range(7));
        assertFalse(p.needsMovement(40,10));p.update(40,699);assertTrue(p.active());
        p.update(40,700);assertFalse(p.active());p.prepareWindow("ABSOLUTE_COMMAND",701);assertFalse(p.active());
    }
    @Test void preparedComboKeepsItsNativeOpeningWhileOthersStillAge(){
        SkillCoverage c=new SkillCoverage();int[] weights=new int[14];Arrays.fill(weights,10);
        int pick=LindverSkillSelectionRules.chooseCoverage(weights,c,true,"4");
        assertEquals("4",LindverSkillSelectionRules.coverageSkill(pick));
        assertEquals(1,c.misses("2"));assertEquals(0,c.uses("4"));
        c.attempted("4");c.failed("4","CHANGED_GATE");
        assertNotEquals(pick,LindverSkillSelectionRules.chooseCoverage(weights,c,true,"4"));
    }
    @Test void aPreparedChainCannotOverrideStarvationOrMakeAThirdRepeat(){
        SkillCoverage c=new SkillCoverage();
        String[] skills={"INHERITED_SLASH","ABSOLUTE_COMMAND"};
        c.started(skills[0]);c.started(skills[0]);
        assertEquals(1,c.choose(skills,new int[]{2000,1},new boolean[2],.2,skills[0]));
        assertEquals(0,c.choose(skills,new int[]{2000,0},new boolean[2],.2,skills[0]));
        c.started(skills[1]);c.restore(skills[1],1,13);
        assertEquals(1,c.choose(skills,new int[]{2000,1},new boolean[2],.2,skills[0]));
    }
}
