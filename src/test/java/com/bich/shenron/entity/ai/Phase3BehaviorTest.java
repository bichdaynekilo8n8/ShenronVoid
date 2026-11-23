package com.bich.shenron.entity.ai;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static com.bich.shenron.entity.ai.ShenronTacticalRules.*;
import static org.junit.jupiter.api.Assertions.*;

class Phase3BehaviorTest {
    private final UUID id=UUID.randomUUID();
    private final ShenronCombatMemory.Habits empty=ShenronCombatMemory.Habits.EMPTY;
    private Situation sample(double distance,boolean sight,boolean flying){
        return new Situation(distance,distance,0,sight,1,.8,false,true,flying,ShenronCombatMemory.Profile.EMPTY);
    }
    private void observe(Phase3 brain,Situation s,long now){brain.observe(id,s,empty,false,false,0,false,false,now);}
    private Phase3 brain(){var b=new Phase3();observe(b,sample(6,true,false),0);observe(b,sample(6,true,false),10);return b;}
    private void finish(Phase3 b,String skill,boolean hit,long now){b.started(skill,now-20);b.finished(skill,true,hit,false,now);}
    @Test void usesExistingLifecycleWithHysteresisAndSustainedEvidence(){
        var b=brain();observe(b,sample(20,true,true),15);
        assertEquals(Phase3.Tactic.ANALYZE,b.tactic());
        observe(b,sample(6,true,false),20);assertEquals(Phase3.Tactic.ANALYZE,b.tactic());
        for(int t=25;t<=45;t+=5)observe(b,sample(20,true,true),t);
        assertEquals(Phase3.Tactic.ZONE_CONTROL,b.tactic());
        b.evidence(false,true);observe(b,sample(6,true,false),50);
        assertEquals(Phase3.Tactic.ZONE_CONTROL,b.tactic(),"hold time prevents immediate counter switching");
        for(int t=55;t<=110;t+=5)observe(b,sample(6,true,false),t);
        assertEquals(Phase3.Tactic.COUNTER,b.tactic());
    }
    @Test void reflectionNeedsThreeRealRangedHitsInTheMemoryWindow(){
        var m=new ShenronCombatMemory();m.incomingRanged(id,0);assertFalse(m.rangedPressure(id,0));
        m.incomingRanged(id,10);assertFalse(m.rangedPressure(id,10));m.incomingRanged(id,20);
        assertTrue(m.rangedPressure(id,25));assertFalse(m.rangedPressure(id,101));
        m.incomingRanged(id,102);assertFalse(m.rangedPressure(id,102));
        var b=brain();assertFalse(b.eligible("REFLECT_SHIELD",sample(10,true,false),false,0,10));
        b.evidence(false,true);assertTrue(b.eligible("REFLECT_SHIELD",sample(10,true,false),false,0,10));
    }
    @Test void absorptionPunishAndGrabUseRealServerContext(){
        var b=brain();assertFalse(b.eligible("ABSORPTION_PUNISH",sample(10,true,false),false,0,10));
        b.evidence(true,false);assertTrue(b.eligible("ABSORPTION_PUNISH",sample(10,true,false),false,0,10));
        assertFalse(b.eligible("ABSORPTION_PUNISH",sample(10,false,false),false,0,10));
        assertFalse(b.eligible("THROAT_GRAB",sample(5,true,false),false,0,10));
        assertFalse(b.eligible("THROAT_GRAB",sample(2,true,false),false,80,10));
        assertTrue(b.eligible("THROAT_GRAB",sample(2,true,false),false,20,10));
    }
    @Test void aSingleMultiHitSpellOrSparseHitsDoNotCountAsSustainedPressure(){
        var m=new ShenronCombatMemory();
        for(int i=0;i<6;i++)m.incomingRanged(id,0);
        assertFalse(m.rangedPressure(id,0));
        m.incomingRanged(id,1);m.incomingRanged(id,2);assertFalse(m.rangedPressure(id,20));
        m.incomingRanged(id,15);assertTrue(m.rangedPressure(id,15));
        var other=UUID.randomUUID();m.incomingRanged(other,0);m.incomingRanged(other,79);m.incomingRanged(other,158);
        assertFalse(m.rangedPressure(other,158),"three sparse hits must fit in the observation window");
    }
    @Test void missedGrabNeverCreatesBarrageAndSuccessfulThrowStillRecovers(){
        var b=brain();finish(b,"THROAT_GRAB",false,60);assertNull(b.next());assertFalse(b.ready(67));assertTrue(b.ready(68));
        finish(b,"THROAT_GRAB",true,300);assertEquals("AIR_SLASH_BARRAGE",b.next());
        observe(b,sample(20,true,false),330);assertTrue(b.ready(330));
        assertFalse(b.eligible("BLACK_HOLE",sample(20,true,false),false,0,330));
        observe(b,sample(20,true,false),340);observe(b,sample(20,true,false),360);observe(b,sample(20,true,false),370);
        assertTrue(b.ready(370));assertEquals("AIR_SLASH_BARRAGE",b.next());
    }
    @Test void encircleComboNeedsAnActualFieldAndEndsAfterBarrage(){
        var b=brain();finish(b,"PHASE3_CLONES",true,60);assertEquals("TORNADO_FIELD",b.next());
        finish(b,"TORNADO_FIELD",false,140);assertNull(b.next());
        finish(b,"PHASE3_CLONES",true,400);finish(b,"TORNADO_FIELD",true,480);
        assertEquals("AIR_SLASH_BARRAGE",b.next());finish(b,"AIR_SLASH_BARRAGE",false,560);
        assertNull(b.next());assertNull(b.combo());
    }
    @Test void curseCannotChainIntoBlackHoleBeforeAnEscapeWindow(){
        var b=brain();finish(b,"AREA_CURSE",true,60);assertEquals("BLACK_HOLE",b.next());
        assertFalse(b.eligible("BLACK_HOLE",sample(10,true,false),true,0,100));
        assertFalse(b.eligible("BLACK_HOLE",sample(10,true,false),false,0,120));
        assertTrue(b.ready(149));
        assertTrue(b.eligible("PHASE3_BEAM",sample(10,true,false),false,0,149));
        observe(b,sample(10,true,false),150);observe(b,sample(10,true,false),170);observe(b,sample(10,true,false),180);
        assertTrue(b.ready(180));assertTrue(b.eligible("BLACK_HOLE",sample(10,true,false),false,0,180));
    }
    @Test void airborneAndCirclingCountersStayContextual(){
        var b=brain();assertFalse(b.eligible("GIANT_ARROW",sample(3,true,false),false,0,10));
        assertTrue(b.eligible("GIANT_ARROW",sample(3,true,true),false,0,10));
        assertFalse(b.eligible("RADIAL_SLASH",sample(20,true,false),false,0,10));
        assertFalse(b.eligible("VOID_ORB",sample(3,true,false),false,0,10));
        assertFalse(b.eligible("GIANT_ARROW",sample(20,false,true),false,0,10));
    }
    @Test void interruptsTargetsTimeoutAndReloadDiscardComboButRetainDelays(){
        var b=brain();finish(b,"THROAT_GRAB",true,60);b.interrupted(70);assertNull(b.next());
        finish(b,"PHASE3_CLONES",true,400);observe(b,sample(10,true,false),600);assertNull(b.next());
        finish(b,"AREA_CURSE",true,800);var delays=b.cooldowns(810);var loaded=new Phase3();
        loaded.restoreCooldowns(0,delays.combo(),delays.control(),delays.slash());
        assertFalse(loaded.controlOpen(0));assertNull(loaded.next());assertEquals(Phase3.Tactic.ANALYZE,loaded.tactic());
        b.observe(UUID.randomUUID(),sample(5,true,false),empty,false,false,0,false,false,820);assertNull(b.next());
        b.lostTarget(830);assertFalse(b.ready(900));b.reset();assertEquals(ShenronPhase1TacticalRules.State.IDLE,b.state());
    }
}
