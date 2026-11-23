package com.bich.shenron.entity.ai;

import com.bich.shenron.combat.ShenronPhase5Rules;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.bich.shenron.entity.ai.ShenronTacticalRules.*;

class Phase5BehaviorTest {
    @Test void ordinaryClonesBorrowUnchargedOffenseWithoutBossPrivileges(){
        for(String skill:List.of("SKY_LASERS","TORNADO_FIELD","BLACK_HOLE","AIR_SLASH_BARRAGE","THUNDERSTORM","METEOR_SHOWER","ABYSS_VORTEX"))
            assertTrue(ShenronPhase5Rules.cloneOffense(skill),skill);
        for(String skill:List.of("INHERITED_HEAL","SHIELD_RESTORATION","GIANT_SWORD","GIANT_ARROW","VOID_ORB","INJURY_PUNCH",
                "ABSOLUTE_ANNIHILATION","ABYSS_SCYTHE","CELESTIAL_ANNIHILATION","WARDEN_SUMMON","PHASE5_MIRROR"))
            assertFalse(ShenronPhase5Rules.cloneOffense(skill),skill);
    }
    @Test void shieldTimingAndCapsRemainExplicit(){
        assertEquals(480,ShenronPhase5Rules.SHIELD_BREAK_DELAY);assertEquals(10,ShenronPhase5Rules.SHIELD_MEND_INTERVAL);
        assertEquals(2F,ShenronPhase5Rules.SHIELD_MEND);assertEquals(.10F,ShenronPhase5Rules.SHIELD_HIT_CAP);assertEquals(.05F,ShenronPhase5Rules.HEALTH_HIT_CAP);
    }
    final UUID target=UUID.randomUUID();
    Situation sample(double d){return new Situation(d,d,0,true,.6,.8,false,true,false,ShenronCombatMemory.Profile.EMPTY);}
    Phase5 brain(){var b=new Phase5();b.observe(target,sample(16),ShenronCombatMemory.Habits.EMPTY,false,false,0,false,false,0);return b;}
    void finish(Phase5 b,String skill,boolean landed,long t){b.started(skill,t-30);b.finished(skill,true,landed,true,t);}
    @Test void stableIdsHaveExactlyOneEmptySlot(){
        assertEquals(36,ShenronPhase5Rules.commandNames().length);assertNull(ShenronPhase5Rules.commandForId(4));
        int count=0;for(int i=1;i<=36;i++)if(ShenronPhase5Rules.commandForId(i)!=null){count++;assertTrue(ShenronPhase5Rules.skillWeight(ShenronPhase5Rules.commandForId(i).toUpperCase(Locale.ROOT))>0);}assertEquals(35,count);
    }
    @Test void hardConstraintsAreSymmetricAndCoverBothCasters(){
        for(String u:List.of("ABSOLUTE_ANNIHILATION","CELESTIAL_ANNIHILATION")){
            assertFalse(ShenronPhase5Rules.allowed(u,Set.of("TEMPORAL_DOMAIN"),false));
            assertFalse(ShenronPhase5Rules.allowed("TEMPORAL_DOMAIN",Set.of(u),false));
            assertFalse(ShenronPhase5Rules.allowed("TEMPORAL_DOMINION",Set.of(u),false));
        }
        for(var pair:List.of(List.of("TEMPORAL_DOMAIN","TEMPORAL_DOMINION"),List.of("ABSOLUTE_COMMAND","AREA_CURSE"),List.of("REALITY_INVERSION","BLACK_HOLE")))
            for(int i=0;i<2;i++)assertFalse(ShenronPhase5Rules.allowed(pair.get(i),Set.of(pair.get(1-i)),false));
        assertFalse(ShenronPhase5Rules.allowed("ABYSS_VORTEX",Set.of("PHASE5_MIRROR","METEOR_SHOWER"),false));
        assertFalse(ShenronPhase5Rules.allowed("REALITY_INVERSION",Set.of(),true));
        assertTrue(ShenronPhase5Rules.allowed("AIR_SLASH_BARRAGE",Set.of("TEMPORAL_DOMINION"),false));
    }
    @Test void chaseAndTimePlansRequireRecoveryAndExpire(){
        var b=brain();finish(b,"VOID_ORB",true,40);assertEquals("AIR_SLASH_BARRAGE",b.next());assertFalse(b.ready(47));assertTrue(b.ready(48));
        finish(b,"AIR_SLASH_BARRAGE",true,100);assertEquals("INHERITED_SLASH",b.next());
        assertFalse(b.eligible("INHERITED_SLASH",sample(16),false,0,120));
        b.observe(target,sample(16),ShenronCombatMemory.Habits.EMPTY,false,false,0,false,false,400);assertNull(b.next());
        finish(b,"TEMPORAL_DOMINION",true,500);assertEquals("VOID_ORB",b.next());finish(b,"VOID_ORB",true,560);assertEquals("PHASE3_BEAM",b.next());
    }
    @Test void formationMirrorInversionAndDefensePlans(){
        var b=brain();finish(b,"LINDVER_SHADOW",true,40);assertEquals("TORNADO_FIELD",b.next());
        finish(b,"TORNADO_FIELD",false,100);assertNull(b.next());
        finish(b,"PHASE5_MIRROR",true,500);assertEquals("VOID_ORB",b.next());finish(b,"VOID_ORB",true,560);assertNull(b.next());
        finish(b,"REALITY_INVERSION",true,900);assertEquals("VOID_ORB",b.next());
        finish(b,"ORBITAL_SHIELDS",true,1300);assertEquals("RANDOM_TELEPORT",b.next());
        finish(b,"RANDOM_TELEPORT",false,1380);assertNull(b.next());
        finish(b,"ORBITAL_SHIELDS",true,1700);finish(b,"RANDOM_TELEPORT",true,1780);assertEquals("INJURY_PUNCH",b.next());
    }
    @Test void failedPlansLoseWeightThenForgetAndConfirmedHitsRepairConfidence(){
        var b=brain();double initial=b.weight("AIR_SLASH_BARRAGE",sample(16),20);
        finish(b,"AIR_SLASH_BARRAGE",false,40);double failed=b.weight("AIR_SLASH_BARRAGE",sample(16),41);
        assertTrue(failed<initial);b.confirmedHit("AIR_SLASH_BARRAGE");assertTrue(b.weight("AIR_SLASH_BARRAGE",sample(16),42)>failed);
        b.interrupted(45);assertNull(b.next());
    }
    @Test void rageSuppressesPassiveActionsWithoutBlockingMovementAndOffense(){
        var b=brain();b.sovereignEvidence(true,false,0);
        for(String passive:List.of("INHERITED_HEAL","SHIELD_RESTORATION","ORBITAL_SHIELDS","REFLECT_SHIELD"))assertFalse(b.eligible(passive,sample(16),false,0,20));
        assertEquals(2.8,b.desiredRange());assertTrue(b.eligible("AIR_SLASH_BARRAGE",sample(16),false,0,20));
        finish(b,"AIR_SLASH_BARRAGE",false,40);assertFalse(b.ready(41));assertTrue(b.ready(42));
    }
    @Test void defenseChainHasDamageOpportunityAndTargetChangesCancelPlans(){
        var b=brain();b.evidence(false,true);finish(b,"REFLECT_SHIELD",true,40);finish(b,"ORBITAL_SHIELDS",true,80);
        assertFalse(b.eligible("SHIELD_RESTORATION",sample(16),false,0,90));
        assertTrue(b.eligible("AIR_SLASH_BARRAGE",sample(16),false,0,90));
        b.observe(UUID.randomUUID(),sample(16),ShenronCombatMemory.Habits.EMPTY,false,false,0,false,false,100);assertNull(b.next());
    }
}
