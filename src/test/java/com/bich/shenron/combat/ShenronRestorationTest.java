package com.bich.shenron.combat;

import com.bich.shenron.hud.LindverHudSyncPayload;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static com.bich.shenron.combat.ShenronRestorationRules.*;
import static org.junit.jupiter.api.Assertions.*;

class ShenronRestorationTest {
    private static State started(int phase) {
        State s = new State();
        assertTrue(s.begin(100,phase));
        assertEquals(4,s.count());
        assertEquals(580,s.end());
        return s;
    }

    @Test void phasesClonesAndNumber() {
        for (int p=0;p<=6;p++) {
            assertEquals(p==1 || p==2 || p==3 || p==5, allowed(p,false,false));
            assertFalse(allowed(p,true,false));
            assertFalse(allowed(p,true,true));
            assertFalse(allowed(p,false,true));
        }
        assertFalse(ShenronPhase5Rules.cloneOffense("INHERITED_HEAL"));
        assertEquals("inherited_heal", ShenronPhase5Rules.commandForId(2));
        assertFalse(new State().begin(0,4));
    }

    @Test void quadrantsRadiusAndSpacing() {
        Random rand = new Random(981234);
        for (int k=0;k<2500;k++) {
            double[] x=new double[4], z=new double[4];
            for (int i=0;i<4;i++) {
                double a=angle(i,rand.nextDouble());
                assertEquals(i,(int)(a/(Math.PI/2)));
                x[i]=RADIUS*Math.cos(a); z[i]=RADIUS*Math.sin(a);
                assertEquals(18,Math.hypot(x[i],z[i]),1e-10);
                for (int j=0;j<i;j++) assertTrue(Math.hypot(x[i]-x[j],z[i]-z[j])>3.24);
            }
        }
    }

    @Test void exactCapGrowthAndSimultaneousHits() {
        State s=started(1);
        float[] maxima={400,432,466.56F,503.8848F};
        for (int i=0;i<4;i++) {
            float max=maximum(s.count());
            assertEquals(maxima[i],max,.0001F);
            assertTrue(s.hit(110,i,Float.MAX_VALUE));
            assertEquals(400-max/2,s.health(i),.0001F);
            assertTrue(s.hit(110,i,Float.MAX_VALUE));
            assertFalse(s.hit(110,i,1));
            assertEquals(3-i,s.count());
        }
        assertEquals(0,s.end());
        assertEquals(210,s.stunEnd());
        assertEquals(3710,s.readyAt());
        assertFalse(s.complete(580));
    }

    @Test void damagedSwordKeepsCurrentHealth() {
        State s=started(2);
        assertTrue(s.hit(105,2,40));
        for(int i=0;i<2;i++)s.hit(106,0,10000);
        assertEquals(360,s.health(2));
        assertTrue(s.hit(107,2,10000));
        assertEquals(144,s.health(2));
        for (float bad : new float[]{-1,0,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY})
            assertFalse(s.hit(108,2,bad));
        assertFalse(s.hit(108,-1,20)); assertFalse(s.hit(108,4,20));
    }

    @Test void timeoutOnceEvenAtTriplePlaybackAndLastSwordSurvives() {
        State s=started(2);
        for(int i=0;i<3;i++)for(int hit=0;hit<2;hit++)s.hit(201,i,10000);
        for(int t=100;t<580;t++)for(int step=0;step<3;step++) {
            assertFalse(s.begin(t,2)); assertFalse(s.complete(t));
        }
        assertTrue(s.hit(579,3,50));
        assertFalse(s.hit(580,3,10000));
        assertTrue(s.complete(580)); assertFalse(s.complete(580));
        assertEquals(0,s.stunEnd()); assertEquals(0,s.count());
        assertFalse(s.ready(4179)); assertTrue(s.begin(4180,3));
        assertEquals(575F,healed(500,1000));
        assertEquals(320F,healed(200,1000));
        assertEquals(6400F,healed(6400,6400));
    }

    @Test void interruptionAndPhaseFive() {
        for(int p:new int[]{1,2,3,5}) {
            State s=started(p);
            for(int i=0;i<4;i++)for(int hit=0;hit<2;hit++)assertTrue(s.hit(579,i,10000));
            assertEquals(p==5?0:679,s.stunEnd());
            assertFalse(s.complete(580)); assertFalse(s.ready(4178));
            assertTrue(s.ready(4179)); assertFalse(s.hit(580,1,1000));
        }
    }

    @Test void saveLoadPreservesDamageTimeAndCooldown() {
        State first=started(3);
        first.hit(130,0,300); first.hit(131,0,300); first.hit(132,1,150);
        float[] hp={first.health(0),first.health(1),first.health(2),first.health(3)};
        State second=new State();
        assertTrue(second.load(320,3,first.end(),0,0,hp));
        assertEquals(3,second.count()); assertEquals(250,second.health(1));
        assertEquals(432,maximum(second.count()));
        assertFalse(second.complete(579)); assertTrue(second.complete(640));
        assertEquals(4180,second.readyAt());
        assertTrue(first.load(740,3,0,0,second.readyAt(),null));
        assertFalse(first.ready(4179)); assertTrue(first.ready(4180));
        assertTrue(second.load(140,3,0,200,3700,null));
        assertEquals(200,second.stunEnd());
        assertTrue(second.load(140,5,0,200,3700,null));
        assertEquals(0,second.stunEnd());
    }

    @Test void malformedSaveAndTransitionCannotHoldAiOrAwardHeal() {
        State s=started(1);
        s.abort(140); assertEquals(0,s.count()); assertEquals(0,s.stunEnd());
        assertFalse(s.complete(580)); assertEquals(3740,s.readyAt());
        for (float[] bad : new float[][]{null,{},new float[4],{400,-1,0,0},{Float.NaN,0,0,0},{405,0,0,0}}) {
            assertFalse(s.load(200,2,400,0,0,bad));
            assertEquals(0,s.end()); assertFalse(s.complete(500)); assertEquals(3800,s.readyAt());
        }
        assertFalse(s.load(200,2,Long.MAX_VALUE,0,0,new float[]{400,400,400,400}));
    }

    @Test void damageAndCapAreScaledOnce() {
        assertEquals(130,ShenronDamageRules.healthBudget(10000,true));
        assertEquals(65,ShenronDamageRules.healthBudget(50,true));
        assertEquals(100,ShenronDamageRules.healthBudget(200,false));
        assertEquals(71.5F,ShenronDamageRules.applyPassiveOneToHealth(
                ShenronDamageRules.healthBudget(500,true),500,1000),.0001F);
        assertEquals(390,ShenronShieldSystem.calculateShieldDamage(100000,3000,.1F,true));
        assertEquals(13,ShenronShieldSystem.calculateShieldDamage(10,3000,.1F,true));
        assertEquals(300,ShenronShieldSystem.calculateShieldDamage(100000,3000,.1F,false));
        assertEquals(0,ShenronShieldSystem.calculateShieldDamage(Float.NaN,3000,.1F,true));
    }

    @Test void etherUsesOnlyNetLossEvenOnBreak() {
        assertEquals(80,penetration(1700,700));
        assertEquals(0,penetration(1800,1800)); assertEquals(0,penetration(30,50));
        assertEquals(.8F,penetration(10,0),1e-5F);
        assertEquals(512,penetration(64000,57600));
        assertEquals(31.2F,penetration(3000,3000-ShenronShieldSystem.calculateShieldDamage(800,3000,.1F,true)),1e-4F);
    }

    @Test void hudClockRoundsUpAndKeepsCount() {
        UUID id=UUID.randomUUID();
        for(int t=1;t<=480;t++) for(int n=1;n<=4;n++) {
            var sample=new LindverHudSyncPayload(id,id,.4F,.5F,5,LindverHudSyncPayload.LOCKED,
                    LindverHudSyncPayload.restorationClock(t,n),0);
            assertTrue(sample.restoring()); assertEquals(n,sample.restorationSwords());
            assertEquals((t+19)/20,sample.restorationSeconds());
        }
        assertFalse(new LindverHudSyncPayload(id,id,.5F,1,4,3,43,0).restoring());
    }
}
