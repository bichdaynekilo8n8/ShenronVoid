package com.bich.shenron.combat;

import com.bich.shenron.combat.LindverWingFlightRules.*;
import static com.bich.shenron.combat.LindverWingFlightRules.Mode.*;

/** Dependency-free production state-machine regression. Run through wing_animation_harness.py. */
public final class LindverWingFlightRegression {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++; if (!value) throw new AssertionError(message);
    }
    private static Sample sample(boolean ground, boolean power, boolean lift, boolean dive,
                                 boolean land, boolean disabled, boolean hidden, boolean blink,
                                 double y, double speed) {
        return new Sample(ground,power,lift,dive,land,disabled,hidden,blink,y,speed);
    }
    public static void main(String[] args) {
        for (long start : new long[]{0, 29, 12000, 1000000}) {
            Tracker t = new Tracker();
            for (int i=0;i<60;i++) check(t.update(start+i,sample(true,true,false,false,false,false,false,false,0,.3))==FOLDED,
                    "grounded gravity-locked claw/trap/laser never flaps");
            for (int i=0;i<9;i++) {
                long now=start+60+i;
                Sample up=sample(i==0,true,true,false,false,false,false,false,.2,0);
                check(t.update(now,up)==TAKEOFF,"nine world ticks including transition of visible takeoff");
                for(int duplicate=0;duplicate<5;duplicate++)check(t.update(now,up)==TAKEOFF,"duplicate cannot advance phase");
            }
            check(t.update(start+69,sample(false,true,true,false,false,false,false,false,.2,0))==CLIMB,"ascent from setPos displacement");
            check(t.update(start+70,sample(false,true,true,false,false,false,false,false,.02,0))==CLIMB,"climb hysteresis");
            for (int i=0;i<3;i++) t.update(start+71+i,sample(false,true,false,false,false,false,false,false,0,0));
            check(t.mode()==HOVER,"stable hover flaps even at zero velocity");
            check(t.update(start+74,sample(false,true,false,false,false,false,false,false,0,.2))==HOVER,"single horizontal sample does not restart the wing loop");
            t.update(start+75,sample(false,true,false,false,false,false,false,false,0,.2));
            check(t.update(start+76,sample(false,true,false,false,false,false,false,false,0,.2))==CRUISE,"confirmed horizontal flight");
            check(t.update(start+77,sample(false,true,false,false,false,false,false,false,0,.04))==CRUISE,"cruise hysteresis");
            check(t.update(start+78,sample(false,true,false,true,false,false,false,false,-.3,.2))==DIVE,"open aerodynamic dive");
            check(t.update(start+79,sample(false,true,false,false,true,false,false,false,-.3,.1))==BRAKE,"planned landing brakes before ground");
            check(t.update(start+80,sample(true,true,false,false,true,false,false,false,0,0))==BRAKE,"one ground contact does not fold wings");
            for(int i=0;i<8;i++)check(t.update(start+81+i,sample(true,true,false,false,true,false,false,false,0,0))==LAND,"eight ticks including transition to fold on actual support");
            check(t.update(start+89,sample(true,true,false,false,true,false,false,false,0,0))==FOLDED,"fully folded after landing");
            t.reset();
            check(t.update(start,sample(true,false,false,false,false,false,false,false,0,0))==FOLDED,"start grounded");
            for(int i=1;i<=2;i++)check(t.update(start+i,sample(false,false,false,false,false,false,false,false,-.01,.05))==FOLDED,"stair gap debounce");
            check(t.update(start+3,sample(false,false,false,false,false,false,false,false,-.2,0))==GLIDE,"real fall spreads wings without powered takeoff");
            check(t.update(start+4,sample(false,true,false,false,false,true,false,false,-.2,0))==GLIDE,"stun/NoAI cannot flap as powered flight");
            check(t.update(start+5,sample(false,true,true,false,false,false,true,false,.1,0))==FOLDED,"death/summon/fluid/passenger hides layer immediately");
            check(t.update(start+6,sample(true,true,true,false,false,false,false,true,40,40))==FOLDED,"teleport does not fake lift");
            check(t.update(start+7,sample(false,true,false,false,false,false,false,true,-40,40))==TAKEOFF,"teleport delta ignored while already airborne");
            check(t.update(start+8,sample(false,true,false,false,false,false,false,false,Double.NaN,0))==FOLDED,"nonfinite sample retires safely");
            check(t.update(start+9,sample(false,true,false,false,false,false,false,false,.1,Double.POSITIVE_INFINITY))==FOLDED,"infinite speed retires safely");
            check(t.update(start-1,sample(false,true,true,false,false,false,false,false,.2,0))==FOLDED,"clock rollback resets cosmetic history");
        }
        for(int mid=0;mid<=12;mid++)for(int late=0;late<=12;late++) {
            check(LindverWingFlightRules.liftIntent(mid,late)==(mid==1||mid==5||mid==11||late==2),"all ascent poses audited");
            check(LindverWingFlightRules.diveIntent(mid,late)==(mid==6||late==4),"all dive poses audited");
            check(LindverWingFlightRules.landingIntent(mid,late)==(mid==7||mid==12||late==5||late==12),"all landing poses audited");
        }
        for(int id=-100;id<=100;id++)check(Mode.fromId(id)!=null,"invalid packet mode cannot index array out of bounds");
        Tracker a=new Tracker(),b=new Tracker();
        for(int tick=0;tick<2000;tick++) {
            check(a.update(tick,sample(false,true,true,false,false,false,false,false,.2,.1)).airborne(),"long flight never returns to folded idle");
            check(b.update(tick,sample(true,true,false,false,false,false,false,false,0,0))==FOLDED,"another Lindver stays independent and grounded");
        }
        a.reset();check(a.mode()==FOLDED,"join/death/removal reset");
        var braking = new Tracker();
        for (int i=0;i<=14;i++)
            braking.update(i,sample(false,true,false,false,false,false,false,false,0,.42));
        check(braking.mode()==CRUISE,"stable forward flight before braking");
        check(braking.update(15,sample(false,true,false,false,false,false,false,false,0,.13))==BRAKE,
                "actual deceleration flares the wings without a landing pose");
        for (int i=16;i<20;i++) check(braking.update(i,sample(false,true,false,false,false,false,false,false,0,.02))==BRAKE,
                "brake mode does not flicker on the next tick");
        for (int i=20;i<24;i++) braking.update(i,sample(false,true,false,false,false,false,false,false,0,.02));
        check(braking.mode()==HOVER,"held brake settles into hover");
        var coasting = new Tracker();
        for (int i = 0; i < 13; i++)
            coasting.update(i, sample(false,true,false,false,false,false,false,false,0,.36));
        check(coasting.mode()==CRUISE, "powered cruise holds at normal forward speed");
        for (int i = 13; i < 16; i++)
            coasting.update(i, sample(false,true,false,false,false,false,false,false,0,.64));
        check(coasting.mode()==GLIDE, "fast level cruise can coast with its wings extended");
        for (int i = 16; i < 22; i++)
            check(coasting.update(i, sample(false,true,false,false,false,false,false,false,0,.48))==GLIDE,
                    "speed hysteresis holds glide through small changes in forward speed");
        check(coasting.update(22,sample(false,true,false,false,false,false,false,false,0,.13))==BRAKE,
                "rapid deceleration after a glide spreads the wings");
        System.out.println("PASS: "+checks+" production wing flight rule assertions.");
    }
}
