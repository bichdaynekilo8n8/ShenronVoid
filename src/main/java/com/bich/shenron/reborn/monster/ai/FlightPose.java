package com.bich.shenron.reborn.monster.ai;

import net.minecraft.util.Mth;
import com.bich.shenron.reborn.monster.BEDAttachments;
import com.bich.shenron.reborn.monster.FlightCue;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;

/** Indices and lever arms follow EnderDragon.tickPart. Pitch is positive on ascent. */
public record FlightPose(float yaw, float pitch, float look, float bank, float trail, float left, float right) {
    public FlightPose(float yaw,float pitch,float look,float bank,float trail) {
        this(yaw,pitch,look,bank,trail,0,0);
    }

    private static final double[] SHARE={.05,.10,.15,.20,.20,.30};
    public static double share(int joint) { return SHARE[joint]; }
    public static double elevation(EnderDragon d,net.minecraft.world.entity.Entity target) {
        double range=Math.hypot(target.getX()-d.getX(),target.getZ()-d.getZ());
        return Math.toDegrees(Math.atan2(target.getEyeY()-d.getY()-3.25,Math.max(1,range-4)));
    }

    public interface Client { FlightPose reborn$flight(); }

    public static FlightPose sample(EnderDragon d) {
        FlightPose view=((Client)d).reborn$flight();
        return view!=null ? view : receive(d,null);
    }

    public static FlightPose receive(EnderDragon d,FlightPose last) {
        FlightCue cue=d.getExistingDataOrNull(BEDAttachments.FLIGHT);
        if(cue==null) cue=FlightCue.NONE;
        float pitch=Mth.wrapDegrees(d.getXRot());
        FlightPose view=new FlightPose(d.getYRot(),pitch,cue.look(),cue.roll(),cue.trail(),cue.left(),cue.right());
        if(last==null || d.distanceToSqr(d.xo,d.yo,d.zo)>36) return view;
        return new FlightPose(view.yaw,pitch,Mth.approach(last.look,view.look,4),
                Mth.approach(last.bank,view.bank,4),Mth.approach(last.trail,view.trail,6),
                Mth.approach(last.left,view.left,.13f),Mth.approach(last.right,view.right,.13f));
    }

    int axes() {
        return (Math.round(bank*2)&255) | (Math.round(trail*2)&255)<<8 | (Math.round(look*2)&255)<<16
                | Math.round(left*15)<<24 | Math.round(right*15)<<28;
    }

    static FlightPose level(float yaw) { return new FlightPose(yaw,0,0,0,0); }

    public FlightPose steer(float turn,float aim,Vec3 velocity) {
        return steer(turn,aim,velocity,0,turn,false,false);
    }

    FlightPose steer(float turn,float aim,Vec3 velocity,double acceleration,float anticipate,boolean recovery,boolean ground) {
        double lean=-anticipate*(4.4+1.55*Math.min(velocity.horizontalDistance(),1.6));
        return steer(turn,aim,velocity,acceleration,anticipate,recovery,ground,lean);
    }

    FlightPose steer(float turn,float aim,Vec3 velocity,double acceleration,float anticipate,
                     boolean recovery,boolean ground,double targetBank) {
        double h=velocity.horizontalDistance();
        double climb=Math.toDegrees(Math.atan2(velocity.y,Math.max(.08,h)));
        boolean hover=h<.14 && Math.abs(velocity.y)<.15;
        boolean dive=climb < (pitch < -28 ? -26 : -35) && velocity.y<-.4;
        boolean brake=acceleration<-.06 && h>.16;
        double bend=Math.abs(anticipate);
        double angle=ground ? 0 : recovery ? Math.clamp(21+.4*climb,15,38)
                : dive ? Math.clamp(climb,-70,-35) : brake ? Math.clamp(20-acceleration*66,20,35)
                : hover ? 13 : velocity.y>.12 ? Math.clamp(climb,10,35)
                : velocity.y<-.10 ? Math.clamp(climb,-24,-5)
                : Math.clamp(.7*climb-(h>.88?3:0),-6,6);
        double limit=ground?0:hover?8:recovery?20:dive?15:brake?12:velocity.y>.12?20:bend>6?48:bend>2?40:15;
        double lean=Math.clamp(targetBank,-limit,limit);
        float heading=Mth.wrapDegrees(yaw+turn);
        float offset=Mth.clamp(Mth.wrapDegrees(aim-heading)+turn*.45f,-34,34);
        return new FlightPose(heading,pitch+(float)Math.clamp((angle-pitch)*.28,-5,5),
                Mth.approach(look,offset,4),bank+(float)Math.clamp((lean-bank)*.26,-4,4),
                Mth.clamp((trail-turn)*.86f,-44,44),left,right);
    }

    FlightPose clearance(float l,float r) {
        return new FlightPose(yaw,pitch,look,bank,trail,
                Mth.approach(left,l,l>left?.13f:.055f),Mth.approach(right,r,r>right?.13f:.055f));
    }

    FlightPose blend(FlightPose other, float t) {
        return new FlightPose(Mth.rotLerp(t, yaw, other.yaw), Mth.lerp(t, pitch, other.pitch),
                Mth.lerp(t, look, other.look), Mth.lerp(t, bank, other.bank), Mth.lerp(t, trail, other.trail),
                Mth.lerp(t,left,other.left),Mth.lerp(t,right,other.right));
    }

    public Vec3 wing(int side,double reach) {
        double roll=Math.toRadians(bank), h=Math.toRadians(yaw), incline=Math.toRadians(pitch);
        double fold=side<0?left:right;
        double arm=(.75+(reach-.75)*(1-.47*fold))*side;
        double behind=-1.875+(reach-.75)*.54*fold;
        double up=.31+arm*Math.sin(roll)+fold*.13*reach;
        double back=behind*Math.cos(incline)+up*Math.sin(incline);
        double width=arm*Math.cos(roll);
        return new Vec3(Math.cos(h)*width-Math.sin(h)*back,3.25+up*Math.cos(incline)-behind*Math.sin(incline),
                Math.sin(h)*width+Math.cos(h)*back);
    }

    public Vec3 offset(int index) {
        float a = yaw * Mth.DEG_TO_RAD, p = pitch * Mth.DEG_TO_RAD;
        float sin = Mth.sin(a), cos = Mth.cos(a);
        if (index <= 1) {
            float length = index == 0 ? 6.5f : 5.5f;
            float h = a + look * Mth.DEG_TO_RAD * (index == 0 ? 1 : .65f);
            return new Vec3(Mth.sin(h)*length*Mth.cos(p), 1 + Mth.sin(p)*length,
                    -Mth.cos(h)*length*Mth.cos(p));
        }
        if (index == 2) return new Vec3(sin*.5, 0, -cos*.5);
        if (index >= 6) {
            double arm = index == 6 ? 4.5-right*.85 : -4.5+left*.85;
            double reach=arm*Mth.cos(bank*Mth.DEG_TO_RAD);
            return new Vec3(cos*reach, Math.max(.15,2 + arm*Mth.sin(bank*Mth.DEG_TO_RAD)), sin*reach);
        }
        float length = 2*(index-2);
        float h = a + trail * Mth.DEG_TO_RAD * length/6;
        return new Vec3(-sin*1.5 - Mth.sin(h)*length, Math.max(.1, 1.5 - Mth.sin(p)*length),
                cos*1.5 + Mth.cos(h)*length);
    }

    public Vec3 point(EnderDragon d, int index) { return d.position().add(offset(index)); }
}
