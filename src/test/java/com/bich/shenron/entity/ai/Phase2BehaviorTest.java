package com.bich.shenron.entity.ai;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static com.bich.shenron.entity.ai.ShenronTacticalRules.*;
import static org.junit.jupiter.api.Assertions.*;

class Phase2BehaviorTest {
    private final UUID target = UUID.randomUUID();
    private final ShenronCombatMemory.Habits empty = ShenronCombatMemory.Habits.EMPTY;

    private Situation context(double range, boolean sight, boolean moving, boolean blocking, double hp) {
        return new Situation(range, range, 0, sight, hp, .6, blocking, moving, false,
                ShenronCombatMemory.Profile.EMPTY);
    }
    private Phase2 brain() {
        var brain = new Phase2();
        observe(brain, 0); observe(brain, 10);
        assertTrue(brain.ready(10));
        return brain;
    }
    private void observe(Phase2 brain, long tick) {
        brain.observe(target, context(5, true, true, false, 1), empty, false, false, 0, false, false, tick);
    }
    private void finish(Phase2 brain, String skill, boolean landed, boolean reacted, long tick) {
        brain.started(skill, tick - 20);
        brain.finished(skill, true, landed, reacted, tick);
    }
    @Test void strategiesRespondToObservedPressureAndPlayerBehavior() {
        assertEquals(Strategy.PRESSURE, Phase2.choose(context(5,true,true,false,1),empty,false,false));
        assertEquals(Strategy.COUNTER, Phase2.choose(context(5,true,true,false,1),empty,false,true));
        assertEquals(Strategy.RECOVER, Phase2.choose(context(5,true,true,false,.3),empty,false,false));
        assertEquals(Strategy.ZONE_CONTROL, Phase2.choose(context(20,false,true,false,1),empty,false,false));
        assertEquals(Strategy.PUNISH, Phase2.choose(context(5,true,true,false,1),empty,true,false));
        assertEquals(Strategy.PUNISH, Phase2.choose(context(5,true,true,true,1),empty,false,false));
        assertEquals(Strategy.TRAP, Phase2.choose(context(5,true,true,false,1),
                new ShenronCombatMemory.Habits(-.8,.7,0,0),false,false));
    }
    @Test void meteorRequiresAReactionAndGraspMustLandBeforeNova() {
        var b = brain();
        finish(b,"DARK_METEOR",false,false,60); assertNull(b.next());
        finish(b,"DARK_METEOR",false,true,300); assertEquals("VOID_GRASP",b.next());
        finish(b,"VOID_GRASP",false,true,380); assertNull(b.next()); assertFalse(b.plannedNova());
        finish(b,"VOID_GRASP",true,false,620); assertEquals("ABYSS_NOVA",b.next()); assertTrue(b.plannedNova());
        assertFalse(b.eligible("ABYSS_NOVA",context(8,true,true,false,1),false,0,650));
        assertFalse(b.eligible("ABYSS_NOVA",context(4,false,true,false,1),false,0,650));
        finish(b,"ABYSS_NOVA",false,false,680); assertNull(b.next()); assertNull(b.combo());
    }
    @Test void rangedComboRechecksSlashReachFacingAndCooldown() {
        var b=brain();
        finish(b,"SHADOW_CLONES",false,false,60); assertEquals("VOID_TELEPORT",b.next());
        finish(b,"VOID_TELEPORT",true,false,140); assertEquals("INHERITED_SLASH",b.next());
        assertFalse(b.eligible("INHERITED_SLASH",context(18,true,true,false,1),false,0,180));
        assertFalse(b.eligible("INHERITED_SLASH",context(5,true,true,false,1),false,90,180));
        assertTrue(b.eligible("INHERITED_SLASH",context(5,true,true,false,1),false,20,180));
        finish(b,"INHERITED_SLASH",true,false,200); assertNull(b.next());
        assertFalse(b.eligible("INHERITED_SLASH",context(5,true,true,false,1),false,0,203));
        assertTrue(b.eligible("INHERITED_SLASH",context(5,true,true,false,1),false,0,204));
    }
    @Test void failedTeleportAndExpiredPlansReleaseTheCombo() {
        var b=brain();finish(b,"SHADOW_CLONES",false,false,60);
        finish(b,"VOID_TELEPORT",false,false,120);
        assertNull(b.next());
        assertNull(b.combo(),"failed reposition must release the plan immediately");
        finish(b,"SHADOW_CLONES",false,false,400);observe(b,600);
        assertNull(b.next());assertNull(b.combo());
    }
    @Test void lasersDoNotGuaranteeSwordAndControlHasAGracePeriod() {
        var b=brain();finish(b,"SKY_LASERS",false,true,80);assertEquals("GIANT_SWORD",b.next());
        assertFalse(b.eligible("GIANT_SWORD",context(10,true,true,false,1),false,0,140));
        assertTrue(b.eligible("GIANT_SWORD",context(10,true,false,false,1),false,0,140));
        b.started("AREA_CURSE",150);b.finished("AREA_CURSE",true,true,false,182);
        for(String skill:new String[]{"VOID_GRASP","AREA_CURSE","GIANT_SWORD"})
            assertFalse(b.eligible(skill,context(5,true,false,true,1),false,0,220));
        assertFalse(b.controlOpen(220)); assertNull(b.next());
        assertTrue(b.controlOpen(311));
        assertFalse(b.eligible("COUNTER_BURST",context(5,true,true,false,1),false,0,311));
    }
    @Test void healingRequiresMissingHealthAndSafeDistance() {
        var b=brain();
        assertFalse(b.eligible("INHERITED_HEAL",context(3,true,false,false,.3),false,0,20));
        assertFalse(b.eligible("INHERITED_HEAL",context(10,true,false,false,.9),false,0,20));
        assertTrue(b.eligible("INHERITED_HEAL",context(10,true,false,false,.4),false,0,20));
    }
    @Test void successfulCastChainsPromptlyButInterruptStillRecovers() {
        var b=brain();finish(b,"DARK_METEOR",false,true,60);
        assertFalse(b.ready(67));assertTrue(b.ready(68));observe(b,80);
        assertEquals(ShenronPhase1TacticalRules.State.OBSERVE,b.state());assertTrue(b.ready(80));
        observe(b,100);assertTrue(b.ready(100));observe(b,110);assertTrue(b.ready(110));
        b.started("VOID_GRASP",111);b.interrupted(120);
        for(int now=125;now<=180;now+=5)observe(b,now);
        assertTrue(b.ready(180));assertNull(b.next());
        b.lostTarget(181);assertFalse(b.ready(200));assertEquals(ShenronPhase1TacticalRules.State.IDLE,b.state());
        b.reset();observe(b,210);observe(b,220);assertTrue(b.ready(220));
    }
    @Test void targetChangeAndInvalidObservationCancelOldPlans() {
        var b=brain();finish(b,"SHADOW_CLONES",false,false,60);
        b.observe(UUID.randomUUID(),context(5,true,true,false,1),empty,false,false,0,false,false,100);
        assertNull(b.next());assertNull(b.combo());assertFalse(b.ready(100));
        b.observe(target,context(Double.NaN,true,true,false,1),empty,false,false,0,false,false,120);
        assertEquals(ShenronPhase1TacticalRules.State.IDLE,b.state());
    }
    @Test void contextWeightsFavorTacticsWithoutRepeatingTheSameMove() {
        var b=brain();var s=context(5,true,true,false,1);
        assertTrue(b.weight("VOID_TELEPORT",s,20)>b.weight("INHERITED_SLASH",s,20));
        double before=b.weight("DARK_METEOR",s,20);
        finish(b,"DARK_METEOR",false,false,60);
        assertTrue(b.weight("DARK_METEOR",s,100)<before);
    }
    @Test void sampledStrategyIsReadyEvenWhenSchedulerRunsBetweenSamples() {
        var b=new Phase2();
        b.observe(target,context(20,true,true,false,1),empty,false,false,0,false,false,0);
        b.observe(target,context(20,true,true,false,1),empty,false,false,0,false,false,5);
        assertTrue(b.ready(8));
        assertEquals(Strategy.ZONE_CONTROL,b.strategy());
        b.started("DARK_METEOR",8);b.finished("DARK_METEOR",true,false,false,56);
        b.observe(target,context(4,true,true,false,.3),empty,false,false,0,false,false,60);
        assertEquals(Strategy.RECOVER,b.strategy(),"recovery also updates the movement strategy");
        assertFalse(b.ready(60));assertTrue(b.ready(64),"strategy adds no idle after the eight-tick recovery");
        assertFalse(b.eligible("INHERITED_HEAL",context(4,true,true,false,.3),false,0,60));
    }
    @Test void reloadPreservesCooldownsWithoutRestoringAnActivePlan() {
        var b=brain();finish(b,"SHADOW_CLONES",false,false,60);b.started("VOID_GRASP",80);
        var delays=b.cooldowns(90);var loaded=new Phase2();
        loaded.restoreCooldowns(0,delays.combo(),delays.control(),delays.slash());
        assertFalse(loaded.controlOpen(0));assertNull(loaded.next());
        assertEquals(ShenronPhase1TacticalRules.State.IDLE,loaded.state());
        loaded.lostTarget(10);assertFalse(loaded.controlOpen(20));
        assertTrue(loaded.controlOpen(151));
    }
}
