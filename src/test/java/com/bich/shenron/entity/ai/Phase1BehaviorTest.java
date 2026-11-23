package com.bich.shenron.entity.ai;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static com.bich.shenron.entity.ai.ShenronPhase1TacticalRules.*;
import static org.junit.jupiter.api.Assertions.*;

class Phase1BehaviorTest {
    private final UUID target=UUID.randomUUID();
    private Context c(double distance,boolean melee,double angle,boolean sight,boolean blocking,
                      boolean retreating,double health,boolean heal){
        return new Context(target,distance,0,sight,melee,angle,health,.6,blocking,
                retreating,retreating,false,!retreating,0,0,heal,false);
    }
    private Action choose(ShenronPhase1TacticalRules brain,Context c,double roll){
        brain.update(c,0,roll);brain.update(c,10,roll);return brain.offered();
    }
    @Test void slashRequiresRealReachVisibilityAndAlignment(){
        assertEquals(Action.VOID_SLASH,choose(new ShenronPhase1TacticalRules(),c(1.5,true,0,true,false,false,1,false),0));
        assertNotEquals(Action.VOID_SLASH,choose(new ShenronPhase1TacticalRules(),c(3,false,0,true,false,false,1,false),0));
        assertNotEquals(Action.VOID_SLASH,choose(new ShenronPhase1TacticalRules(),c(1.5,true,150,true,false,false,1,false),0));
        assertNull(choose(new ShenronPhase1TacticalRules(),c(1.5,true,0,false,false,false,1,false),0));
    }
    @Test void survivalCreatesAnOpeningBeforeHealing(){
        var brain=new ShenronPhase1TacticalRules();
        var close=c(2,true,0,true,false,false,.4,true);
        brain.update(close,0,0);assertNull(brain.offered());assertEquals(Teleport.ESCAPE,brain.teleport());
        brain.teleportStarted(1);brain.teleportFinished(21,true,true);
        brain.update(c(10,false,0,true,false,false,.4,true),30,0);
        assertEquals(Action.PHASE1_HEAL,brain.offered());
        brain.started(Action.PHASE1_HEAL,close,30);brain.finished(54,false);
        brain.update(c(2,true,0,true,false,false,.5,false),80,0);
        assertNotNull(brain.offered(),"a completed heal can immediately return to legal offense");
        assertNotEquals(Action.PHASE1_HEAL,brain.offered());
    }
    @Test void chaseHasATimeLimitAndNeverForcesAnOutOfRangeSlash(){
        var brain=new ShenronPhase1TacticalRules();var fleeing=c(12,false,0,true,false,true,1,false);
        assertEquals(Action.VOID_PULSE,choose(brain,fleeing,0));
        brain.started(Action.VOID_PULSE,fleeing,10);brain.finished(34,false);
        brain.update(fleeing,50,0);brain.update(fleeing,70,0);
        assertEquals(Teleport.CHASE,brain.teleport());
        brain.teleportStarted(70);brain.teleportFinished(90,true,false);
        brain.update(fleeing,100,0);assertNotEquals(Action.VOID_SLASH,brain.offered());
        brain.update(fleeing,125,0);assertEquals(Combo.NONE,brain.combo());
    }
    @Test void shieldReactionCanBeDodgedAndCancelsTheFollowUp(){
        var brain=new ShenronPhase1TacticalRules();var blocking=c(2,true,0,true,true,false,1,false);
        assertEquals(Action.ABYSS_STRIKE,choose(brain,blocking,.99));
        brain.started(Action.ABYSS_STRIKE,blocking,10);assertEquals(Combo.DEFENSE,brain.combo());
        brain.finished(32,true);assertEquals(Combo.NONE,brain.combo());assertEquals(State.RECOVERY,brain.state());
        brain.update(blocking,40,0);assertNull(brain.offered());
    }
    @Test void successfulAttacksChainWithoutLosingPulsePreparationAndCanReset(){
        var brain=new ShenronPhase1TacticalRules();var close=c(1.5,true,0,true,false,false,1,false);
        choose(brain,close,0);brain.started(Action.VOID_SLASH,close,10);
        brain.coverage().release("VOID_SLASH",20);brain.finished(26,false);
        brain.update(close,29,0);assertNull(brain.offered(),"four-tick follow-up boundary");
        brain.update(close,30,0);assertNotNull(brain.offered());
        Action followUp=brain.offered();brain.started(followUp,close,30);
        brain.coverage().release(followUp.name(),42);brain.finished(44,false);
        brain.update(close,45,0);assertNull(brain.offered());assertEquals(7,brain.desiredRange());
        var ranged=c(7,false,0,true,false,false,1,false);
        brain.update(ranged,46,0);brain.update(ranged,54,0);
        assertEquals(Action.VOID_PULSE,brain.offered(),"fast follow-ups still create a ranged opening");
        brain.update(null,150,0);assertEquals(State.IDLE,brain.state());
        brain.update(close,155,0);assertEquals(State.APPROACH,brain.state());
        assertEquals(7,brain.desiredRange(),"persistent history resumes a bounded Pulse opportunity");
        brain.interrupted(156);assertEquals(State.RECOVERY,brain.state());
        brain.update(close,200,0);brain.update(close,220,0);brain.update(close,235,0);
        assertNotEquals(State.ATTACK,brain.state());
        brain.reset();assertEquals(State.IDLE,brain.state());assertEquals(Combo.NONE,brain.combo());
    }
    @Test void memoryIsBoundedDecaysAndAdaptsWhenDodgeDirectionChanges(){
        var memory=new ShenronCombatMemory();
        for(int now=0;now<100;now+=5)memory.observePhase1(target,now,1,true,true,false);
        assertTrue(memory.habits(target,100).lateralBias()>.8);
        for(int now=100;now<200;now+=5)memory.observePhase1(target,now,-1,false,false,true);
        assertTrue(memory.habits(target,200).lateralBias()<-.8);
        assertTrue(memory.habits(target,200).healing()<.2);
        assertEquals(ShenronCombatMemory.Habits.EMPTY,memory.habits(UUID.randomUUID(),200));
        assertEquals(0,memory.habits(target,500).lateralBias());
        for(int i=0;i<100;i++)memory.observePhase1(UUID.randomUUID(),500,1,false,false,false);
        assertEquals(ShenronCombatMemory.CAPACITY,memory.size());
        memory.expire(1101);assertEquals(0,memory.size());
    }
    @Test void targetSwitchCancelsAComboInsteadOfTransferringItToAnotherPlayer(){
        var brain=new ShenronPhase1TacticalRules();var close=c(2,true,0,true,true,false,1,false);
        choose(brain,close,.99);brain.started(Action.ABYSS_STRIKE,close,10);brain.finished(32,false);
        var other=new Context(UUID.randomUUID(),2,0,true,true,0,1,1,false,false,false,false,true,0,0,false,false);
        brain.update(other,40,0);assertEquals(Combo.NONE,brain.combo());assertNull(brain.offered());
    }
    @Test void cooldownsSurviveTargetLossAndReloadWithoutSavingAnActiveCombo(){
        var brain=new ShenronPhase1TacticalRules();var fleeing=c(12,false,0,true,false,true,1,false);
        choose(brain,fleeing,0);brain.started(Action.VOID_PULSE,fleeing,10);brain.finished(34,false);
        var delays=brain.cooldowns(35);assertEquals(7,delays.pulse());
        brain.update(null,36,0);assertEquals(6,brain.cooldowns(36).pulse());
        var restored=new ShenronPhase1TacticalRules();restored.restoreCooldowns(0,delays.pulse(),0,0);
        assertEquals(State.IDLE,restored.state());assertEquals(Combo.NONE,restored.combo());
        restored.update(fleeing,0,0);restored.update(fleeing,6,0);
        assertNotEquals(Action.VOID_PULSE,restored.offered());
    }
    @Test void outOfRangeOrInvalidSamplesCannotSeizeTheAttackOrTeleportChannel(){
        var brain=new ShenronPhase1TacticalRules();
        brain.update(c(60,false,0,true,false,true,1,false),0,0);
        brain.update(c(60,false,0,true,false,true,1,false),20,0);
        assertNull(brain.offered());assertEquals(Teleport.NONE,brain.teleport());
        brain.update(c(Double.NaN,false,0,true,false,false,1,false),25,0);
        assertEquals(State.IDLE,brain.state());
        brain.update(c(2,true,Double.NaN,true,false,false,1,false),30,0);
        assertEquals(State.IDLE,brain.state());
    }
}
