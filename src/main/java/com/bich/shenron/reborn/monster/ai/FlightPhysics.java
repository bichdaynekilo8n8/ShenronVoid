package com.bich.shenron.reborn.monster.ai;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** One fixed step in the horizontal velocity frame. Units are blocks and degrees per server tick. */
final class FlightPhysics {
    private double thrust, lift, wingCycle;
    private float angular;
    private int recovery;
    private boolean diving;
    Vec3 velocity=Vec3.ZERO;
    float turnRate() { return angular; }

    void reset() {
        thrust=lift=angular=recovery=0;
        wingCycle=0;
        diving=false;
        velocity=Vec3.ZERO;
    }

    static double braking(double speed) {
        return speed*speed/(2*.145)+speed*4;
    }

    FlightPose advance(FlightPose p,Vec3 old,Vec3 delta,float aim,double speed,boolean evade,boolean brake) {
        double h=old.horizontalDistance(), range=delta.horizontalDistance();
        float course=range<.15 ? aim : FlightController.yaw(delta);
        float bearing=h<.08 ? p.yaw() : FlightController.yaw(old);
        // Recovery or a scripted strafe can hand off lateral drift. Yaw stays angular-rate limited.
        if(Math.abs(Mth.wrapDegrees(bearing-p.yaw()))>26) bearing=p.yaw();
        float error=Mth.wrapDegrees(course-bearing);
        // Keep the turn side across the wrap seam and steer away from a single constrained wing.
        if(Math.abs(error)>171 && Math.abs(angular)>1) error=Math.copySign(Math.abs(error),angular);
        if(range>5) error+=6*(p.left()-p.right());
        boolean dive=delta.y<-.7*range && delta.y<-.8;
        if(diving && !dive && p.pitch()<-18) recovery=9;
        diving=dive;
        double authority=evade ? .167 : Math.clamp(.145 - .014 * h, .126, .145);
        float limit=(float)Math.min(8.4,Math.toDegrees(authority/Math.max(.18,h)));
        float wanted=Mth.clamp(error*.31f,-limit,limit);
        angular=Mth.approach(angular,wanted,evade?1.8f:1.04f);
        float heading=Mth.wrapDegrees(bearing+Mth.clamp(angular,-limit,limit));
        double corner=Math.clamp((126-Math.abs(error))/85,.13,1);
        double distance=delta.length();
        double cruise = Math.min(speed, Math.min(distance * .32, Math.sqrt(.25 * distance)));
        double target=brake?0:cruise*corner*range/Math.max(distance,.01);
        double drag=.023*h*h;
        wingCycle=(wingCycle+.29+.05*Math.min(1.8,h))%(2*Math.PI);
        double drive=Math.clamp((target-h)*2.5+Math.max(0,delta.y)/20,0,1);
        double pulse=drive*Math.max(0,Math.sin(wingCycle));
        double forward=Math.clamp((target-h)*.51 + .015*pulse,-.146,.112);
        thrust+=Math.clamp(forward+drag-thrust,-.047,.047);
        double next=Math.max(0,h+thrust-drag);
        // Brake descent closer to the low waypoint so inertia cannot carry the body through the floor.
        double vertical = brake ? 0 : Math.clamp(cruise * delta.y / Math.max(.01, distance),
                -Math.sqrt(.22 * Math.max(0, -delta.y)), .55);
        double weight=.072;
        double support=(.045*Math.min(1,h*h)+.014*pulse)*Math.cos(Math.toRadians(p.bank()));
        double climb=Math.clamp((vertical-old.y)*.46,-.14,.145);
        lift+=Math.clamp(weight+climb-support-lift,-.048,.048);
        double vy=old.y+lift+support-weight;
        double angle=Math.toRadians(heading);
        velocity=new Vec3(Math.sin(angle)*next,vy,-Math.cos(angle)*next);
        double slip=dive?5:evade?25:next>1?8:10;
        float align=Mth.wrapDegrees(heading-p.yaw());
        float turn=Mth.clamp(align*.74f,-limit,limit);
        if(next>.12) turn+=(float)Math.copySign(Math.max(0,Math.abs(align-turn)-slip),align-turn);
        turn=Mth.clamp(turn,-10.5f,10.5f);
        // Anticipate the new radius before yaw catches up. atan(v²/(g*r)) saturates at high speed.
        float lead=Mth.lerp(.48f,angular,wanted);
        double lateral=next*Math.toRadians(lead);
        double bank=Math.toDegrees(Math.atan2(lateral,.131));
        bank+=4.5*(p.left()-p.right());
        boolean recovering=recovery>0;
        if(recovering) recovery--;
        return p.steer(turn,aim,velocity,next-h,lead,recovering,false,-bank);
    }
}
