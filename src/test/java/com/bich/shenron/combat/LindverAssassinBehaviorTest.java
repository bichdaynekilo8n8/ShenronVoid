package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static com.bich.shenron.combat.LindverSkillSelectionRules.*;
import static org.junit.jupiter.api.Assertions.*;

class LindverAssassinBehaviorTest {
    private final UUID target=UUID.randomUUID();
    private Context c(double range,int rage,int marks,boolean moving,boolean healing,boolean stunned,double angle){
        return new Context(target,range,0,true,moving,false,healing,moving,0,1,rage,marks,stunned,angle);
    }
    private Behavior brain(){var b=new Behavior();b.observe(c(10,0,0,true,false,false,0),false,0);
        b.observe(c(10,0,0,true,false,false,0),false,10);return b;}
    @Test void rangedMeleeAndClawHaveRealSpatialAndHealthGates(){
        var b=brain();assertFalse(b.eligible(-1,c(12,0,0,false,false,false,0),10));
        assertFalse(b.eligible(2,c(8,0,0,false,false,false,160),10));
        assertFalse(b.eligible(8,c(5,0,0,false,false,false,0),10));
        var low=new Context(target,5,0,true,true,false,false,false,0,.29,0,0,false,0);
        assertTrue(b.eligible(8,low,10));assertFalse(b.eligible(6,c(12,0,0,true,false,false,0),10));
        assertTrue(b.eligible(6,c(12,0,0,true,true,false,0),10));
    }
    @Test void fullRageKeepsPressureOptionsWhenTheNativeUltimateChannelIsUnavailable(){
        var b=brain();assertFalse(b.eligible(14,c(12,99,6,true,false,false,0),10));
        assertTrue(b.eligible(14,c(12,100,6,true,false,false,0),10));
        assertTrue(b.eligible(14,c(12,100,6,true,false,true,0),10));
        assertTrue(b.eligible(2,c(12,100,6,true,false,true,0),10));
        assertFalse(b.eligible(14,c(12,100,6,true,false,false,90),10));
        assertFalse(b.eligible(1,c(10,98,0,true,false,false,0),10));
    }
    @Test void swordChainSlashHasRecoveryAndCanBeCancelled(){
        var b=brain();b.started(5,10);b.finished(5,true,114);assertEquals(4,b.next());
        b.observe(c(10,0,0,true,false,false,0),false,121);
        assertFalse(b.ready(121));
        b.observe(c(10,0,0,true,false,false,0),false,123);
        assertTrue(b.ready(123));
        b.observe(c(10,0,0,true,false,false,0),false,130);assertTrue(b.ready(130));
        b.observe(c(10,0,0,true,false,false,0),false,145);b.observe(c(10,0,0,true,false,false,0),false,155);
        assertTrue(b.ready(155));b.started(4,155);assertEquals(CombatState.CHAIN,b.state());
        b.finished(4,true,249);assertEquals(2,b.next());b.interrupted(250);assertEquals(0,b.next());
    }
    @Test void volleyDiveAndBuffFollowupsNeverForceLaser(){
        var b=brain();b.started(3,10);b.finished(3,true,71);assertEquals(7,b.next());
        b.started(7,120);b.finished(7,true,170);assertEquals(0,b.next());
        b.started(1,500);b.finished(1,true,500);assertEquals(2,b.next());
        b.observe(c(12,70,0,true,false,false,0),false,510);assertEquals(0,b.next());assertEquals(Intent.RAGE_PREPARE,b.intent());
    }
    @Test void trapMissDoesNotQueueAndHitWaitsForEscape(){
        var b=brain();b.started(9,10);b.finished(9,true,22);assertEquals(0,b.next());
        assertTrue(b.eligible(2,c(9,0,0,true,false,false,0),30),"missed trap does not impose hit-only control grace");
        b.trapHit(UUID.randomUUID(),30);assertEquals(0,b.next());
        b.trapHit(target,35);assertEquals(11,b.next());
        assertFalse(b.eligible(11,c(9,0,0,true,false,true,0),90));
        assertFalse(b.eligible(11,c(9,0,0,true,false,false,0),100));
        assertTrue(b.eligible(2,c(9,0,0,true,false,false,0),100),"damage can continue during the control lockout");
        assertTrue(b.eligible(11,c(9,0,0,true,false,false,0),116));
    }
    @Test void comboTimeoutTargetSwapAndInterruptReleaseEveryState(){
        var b=brain();b.started(5,10);b.finished(5,true,114);
        b.observe(c(10,0,0,true,false,false,0),false,500);assertEquals(0,b.next());
        b.started(3,510);b.finished(3,false,520);assertEquals(0,b.next());
        b.observe(new Context(UUID.randomUUID(),10,0,true,true,false,false,false,0,1,0,0,false,0),false,530);
        assertEquals(0,b.next());b.lost(540);assertFalse(b.ready(600));b.reset();assertEquals(CombatState.OBSERVE,b.state());
    }
    @Test void marksChangePriorityWithoutGrantingFreeHitsOrResource(){
        var b=brain();double probe=b.weight(2,c(10,0,0,true,false,false,0),10);
        assertTrue(probe>b.weight(2,c(10,0,4,true,false,false,0),10));
        assertTrue(b.weight(4,c(10,0,5,true,false,false,0),10)>b.weight(4,c(10,0,1,true,false,false,0),10));
        assertEquals(90,LindverUltimateLaserRules.NATIVE_AIM_LOCK_TICKS);
        assertEquals(100,LindverUltimateLaserRules.CHARGE_TICKS);assertEquals(60,LindverUltimateLaserRules.FIRE_TICKS);
    }
}
