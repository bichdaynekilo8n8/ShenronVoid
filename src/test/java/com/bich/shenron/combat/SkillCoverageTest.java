package com.bich.shenron.combat;

import com.bich.shenron.entity.ai.ShenronPhase1TacticalRules;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.DynamicTest;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class SkillCoverageTest {
    private static final String[] PHASE2={"VOID_TELEPORT","ABYSS_NOVA","VOID_GRASP","DARK_METEOR",
            "COUNTER_BURST","INHERITED_SLASH","INHERITED_HEAL","SKY_LASERS","SHADOW_CLONES","GIANT_SWORD","AREA_CURSE"};
    private static final String[] PHASE3={"VOID_TELEPORT","ABYSS_NOVA","VOID_GRASP","DARK_METEOR",
            "COUNTER_BURST","INHERITED_SLASH","INHERITED_HEAL","SKY_LASERS","GIANT_SWORD","AREA_CURSE",
            "THROAT_GRAB","PHASE3_CLONES","TORNADO_FIELD","BLACK_HOLE","AIR_SLASH_BARRAGE","GIANT_ARROW",
            "RADIAL_SLASH","REFLECT_SHIELD","PHASE3_BEAM","ABSORPTION_PUNISH","VOID_ORB"};

    @TestFactory Stream<DynamicTest> allFivePhasePoolsEventuallyCoverEveryEligibleSkill() {
        String[] lindver=new String[14];for(int i=0;i<14;i++)lindver[i]=Integer.toString(i+1);
        String[] sovereign=Arrays.stream(ShenronPhase5Rules.commandNames()).filter(s->!s.isEmpty())
                .map(s->s.toUpperCase(Locale.ROOT)).toArray(String[]::new);
        String[][] phases={{"VOID_SLASH","ABYSS_STRIKE","VOID_PULSE","PHASE1_HEAL","VOID_TELEPORT"},
                PHASE2,PHASE3,lindver,sovereign};
        return java.util.stream.IntStream.range(0,5).mapToObj(p->DynamicTest.dynamicTest("Phase "+(p+1),()->{
            SkillCoverage c=new SkillCoverage();String[] pool=phases[p];int[] scores=new int[pool.length];
            Arrays.fill(scores,1);scores[0]=100_000;
            for(int turn=0;turn<pool.length+SkillCoverage.MAX_MISSES+1;turn++){
                int selected=c.choose(pool,scores,new boolean[pool.length]);
                if(selected<0)selected=0; // Original tactical selector always favors the dominant attack.
                c.started(pool[selected]);
            }
            for(String skill:pool)assertTrue(c.uses(skill)>0,skill);
            assertEquals(-1,c.choose(pool,scores,new boolean[pool.length]),"coverage switches off permanently");
        }));
    }

    @Test void fourMissesReserveNextEligibleOpeningAndFailedStartKeepsDebt(){
        SkillCoverage c=new SkillCoverage();String[] pool={"basic","rare"};int[] scores={10000,1};
        c.started("basic");
        for(int i=0;i<4;i++)assertEquals(-1,c.choose(pool,scores,new boolean[2]));
        assertEquals(1,c.choose(pool,scores,new boolean[2]));
        assertEquals(0,c.uses("rare")); // Chosen but begin() rejected: no started() callback.
        assertEquals(1,c.choose(pool,scores,new boolean[2]));
        c.started("rare");assertEquals(-1,c.choose(pool,scores,new boolean[2]));
    }

    @Test void eligibilityAlwaysWinsOverCoverageAndDebtSurvivesClosedWindows(){
        SkillCoverage c=new SkillCoverage();String[] pool={"Heal","Ultimate","Summon"};
        boolean[] rare={true,true,true};
        for(int i=0;i<100;i++)assertEquals(-1,c.choose(pool,new int[3],rare));
        for(String skill:pool)assertEquals(0,c.misses(skill));
        assertEquals(1,c.choose(pool,new int[]{0,1,0},rare));
        assertEquals(-1,c.choose(pool,new int[3],rare));
        assertEquals(1,c.misses("Ultimate"));
        assertEquals(0,c.uses("Ultimate"));
    }

    @Test void rareFirstOpportunityAndTacticalRankingAmongMissingSkills(){
        SkillCoverage c=new SkillCoverage();String[] pool={"basic","ultimate","heal"};
        assertEquals(2,c.choose(pool,new int[]{3000,1,70},new boolean[]{false,true,true}));
        c.started("heal");assertEquals(1,c.choose(pool,new int[]{3000,1,70},new boolean[]{false,true,true}));
    }

    @Test void nbtRoundTripAndDifferentBossCannotClaimProgress(){
        UUID boss=UUID.randomUUID();SkillCoverage c=new SkillCoverage();c.started("heal");
        c.choose(new String[]{"ultimate"},new int[]{1},new boolean[]{false});
        CompoundTag saved=SkillCoverageData.save(c,boss);
        SkillCoverage loaded=SkillCoverageData.load(saved.copy(),boss);
        assertEquals(1,loaded.uses("heal"));assertEquals(1,loaded.misses("ultimate"));
        SkillCoverage copy=SkillCoverageData.load(saved,UUID.randomUUID());
        assertEquals(0,copy.uses("heal"));assertEquals(0,copy.misses("ultimate"));
        assertEquals(0,new SkillCoverage().uses("heal"),"next phase starts independently");
    }

    @Test void phase1TargetLossResetAndInterruptRetainCoverage(){
        var brain=new ShenronPhase1TacticalRules();brain.coverage().started("VOID_SLASH");
        brain.coverage().choose(new String[]{"VOID_PULSE"},new int[]{1},new boolean[1]);
        brain.lostTarget();brain.reset();brain.interrupted(100);
        assertEquals(1,brain.coverage().uses("VOID_SLASH"));
        assertEquals(1,brain.coverage().misses("VOID_PULSE"));
    }

    @Test void lindverMappingComboAndFinishedPolicy(){
        SkillCoverage c=new SkillCoverage();int[] weights=new int[14];Arrays.fill(weights,1);weights[13]=10000;
        for(int turn=0;turn<18;turn++){
            int selected=LindverSkillSelectionRules.chooseCoverage(weights,c,false);
            c.started(LindverSkillSelectionRules.coverageSkill(selected));
        }
        for(int id=1;id<=13;id++)assertTrue(c.uses(Integer.toString(id))>0,"Lindver #"+id);
        assertEquals(13,LindverSkillSelectionRules.chooseCoverage(weights,c,false));
        SkillCoverage pending=new SkillCoverage();pending.restore("2",0,4);
        assertEquals(13,LindverSkillSelectionRules.chooseCoverage(weights,pending,true),"combo keeps original selector");
        assertEquals(4,pending.misses("2"));
    }

    @Test void phase5MappingExcludesFourAndReservesStrongestRareAttacks(){
        assertNull(ShenronPhase5Rules.commandForId(4));
        for(String skill:List.of("CELESTIAL_ANNIHILATION","ABSOLUTE_ANNIHILATION","LINDVER_SHADOW_ULTIMATE")){
            assertTrue(ShenronPhase5Rules.skillWeight(skill)>0);
            SkillCoverage c=new SkillCoverage();
            assertEquals(1,c.choose(new String[]{"INHERITED_SLASH",skill},
                    new int[]{3000,ShenronPhase5Rules.skillWeight(skill)},new boolean[]{false,true}));
        }
    }
}
