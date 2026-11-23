package com.bich.shenron.combat;

/** Analytic pose in baked Gecko coordinates: +Y up, -Z forward, radians, pixel positions.
 * The blade and hand share one rotation chain. The held layer uses the grip offset and half turn.
 */
public final class ShenronSwordPose {
    public static final String[] BONES={"root","pelvis","waist","body","chest","neck","head",
            "right_shoulder","right_arm","right_elbow","right_forearm","right_wrist","right_hand",
            "left_shoulder","left_arm","left_elbow","left_forearm","left_wrist","left_hand",
            "right_hip","right_leg","right_knee","right_lower_leg","right_ankle","right_foot",
            "left_hip","left_leg","left_knee","left_lower_leg","left_ankle","left_foot"};
    public record Point(double x,double y,double z) { }
    public record ScytheJoint(String bone, float pitch, float yaw, float roll) { }
    public record ScytheFrame(float weight, ScytheJoint[] joints) { }
    public record Frame(double[] pitch,double rootY,double pelvisY,Point grip,Point tip,double handAngle) {
        /** Lower edge of the actual tip face, after the wrist and grip half turn. */
        public Point contactTip() {
            double edge = Math.copySign(ShenronSwordRules.TIP_HALF_DEPTH_PIXELS, Math.sin(handAngle));
            return new Point(tip.x(), tip.y() - edge * Math.sin(handAngle),
                    tip.z() + edge * Math.cos(handAngle));
        }
    }
    private ShenronSwordPose() { }
    private static double rad(double degrees) { return Math.toRadians(degrees); }
    private static double mix(double a,double b,double t) { return a+(b-a)*t; }

    public static ScytheFrame sampleScythe(double age) {
        double load = ShenronSwordRules.between(age, 24, 108);
        double follow = ScythePose.cut(age);
        double twist = mix(28 * load, -37, follow);
        float weight = (float) (ShenronSwordRules.between(age, 0, 20) * ScythePose.opacity(age));
        return new ScytheFrame(weight, new ScytheJoint[] {
                joint("waist", 3, twist * .25, mix(3, -4, follow)),
                joint("body", 7, twist * .42, mix(4, -5, follow)),
                joint("chest", 0, twist * .33, 0),
                joint("neck", -3, -twist * .35, 0),
                joint("head", -6, -twist * .65, 0),
                joint("right_shoulder", 2, mix(8, -12, follow), mix(12, -8, follow)),
                joint("right_arm", mix(47, 70, follow), mix(16, -12, follow), mix(30, 8, follow)),
                joint("right_elbow", mix(61, 38, follow), 0, 0),
                joint("right_forearm", 0, 0, 0),
                joint("right_wrist", -8, 0, 0),
                joint("right_hand", 0, 0, 0),
                joint("left_shoulder", 5, mix(12 * load, -18, follow), mix(-15, 8, follow)),
                joint("left_arm", mix(59 + 9 * load, 84, follow), mix(10, -24, follow), mix(-32, 18, follow)),
                joint("left_elbow", mix(40, 24, follow), 0, 0),
                joint("left_forearm", 0, mix(10, -12, follow), 0),
                joint("left_wrist", 4, 0, mix(-12, 14, follow)),
                joint("left_hand", 0, 0, 0)
        });
    }

    private static ScytheJoint joint(String bone, double pitch, double yaw, double roll) {
        return new ScytheJoint(bone, (float) rad(pitch), (float) rad(yaw), (float) rad(roll));
    }

    public static Frame sample(double time,double groundPixels) {
        time=Math.max(0,Math.min(ShenronSwordRules.END,time));
        double ready=ShenronSwordRules.between(time,0,20);
        double raise=ShenronSwordRules.between(time,38,92);
        double load=ShenronSwordRules.between(time,170,184);
        double cut=ShenronSwordRules.downstroke(time);
        double recover=ShenronSwordRules.between(time,ShenronSwordRules.FADE_END,ShenronSwordRules.END);
        double hold=1-recover;
        double breath=Math.sin(time*.065)*.7*ShenronSwordRules.between(time,80,105)*(1-load);
        double waist=rad(mix(2*ready,-8,cut))*hold;
        double torso=rad(mix((2+4*raise+4*load+breath)*ready,-24,cut))*hold;
        // Keep the longer Sovereign pommel away from the head during the lift.
        double arm=rad(mix(mix(76,94,raise)+2*load,80,cut))*ready*hold;
        double elbow=rad(mix(mix(61,37,raise)+2*load,8,cut))*ready*hold;
        double drop=(1.0*ready+.4*load+1.0*cut)*hold;
        double[] p=new double[BONES.length];
        p[2]=waist;p[3]=torso;
        p[5]=-waist*.35-torso*.25;p[6]=-waist*.4-torso*.55;
        p[8]=arm;p[9]=elbow;
        // No yaw/roll on the right chain: a strict sagittal downstroke.
        double upper=waist+torso+arm,fore=upper+elbow;
        double yBase=12+.5*ready*hold-drop+10*Math.cos(waist+torso)-4*Math.cos(upper)-5*Math.cos(fore);
        double gripDepth = ShenronSwordRules.GRIP_DEPTH_OFFSET_PIXELS;
        double tipDepth = gripDepth + ShenronSwordRules.TIP_HALF_DEPTH_PIXELS;
        double finalAngle=contactAngle(groundPixels, tipDepth);
        double desired=mix(Math.PI,finalAngle,cut);
        double hand=ready*hold*desired;
        p[11]=mix(rad(35)*ready*hold,hand-fore,ShenronSwordRules.between(time,14,24));
        hand=fore+p[11];
        double gripY=yBase-.5*Math.cos(hand)-gripDepth*Math.sin(hand);
        double gripZ=10*Math.sin(waist+torso)-4*Math.sin(upper)-5*Math.sin(fore)-.5*Math.sin(hand)
                +gripDepth*Math.cos(hand);
        p[14]=rad((32*ready+26*raise-35*cut))*hold;
        p[15]=rad((48*ready+12*raise+20*cut))*hold;
        p[17]=rad(-10*ready)*hold;
        // Two-bone leg IK keeps both soles on the floor throughout the weight shift.
        leg(p,20,21,23,drop,1.8*ready*hold);
        leg(p,26,27,29,drop,-2.6*ready*hold);
        double gripX = 6 + ShenronSwordRules.GRIP_SIDE_OFFSET_PIXELS;
        Point grip=new Point(gripX,gripY,gripZ);
        double length=ShenronSwordRules.REACH_PIXELS;
        Point tip=new Point(gripX,gripY-length*Math.cos(hand),gripZ-length*Math.sin(hand));
        return new Frame(p,.5*ready*hold,-drop,grip,tip,hand);
    }
    private static double contactAngle(double groundPixels, double tipDepth) {
        // Final upper-body pose, before any recovery. Solve grip + blade against the actual surface.
        double torso=rad(-32),upper=torso+rad(80),fore=upper+rad(8);
        double y=12.5-2.4+10*Math.cos(torso)-4*Math.cos(upper)-5*Math.cos(fore);
        double reach = ShenronSwordRules.REACH_PIXELS + .5;
        double ratio = (y-groundPixels) / Math.hypot(reach, tipDepth);
        return Math.atan2(tipDepth, reach) + Math.acos(Math.max(-.98, Math.min(.98, ratio)));
    }
    private static void leg(double[] p,int hip,int knee,int ankle,double drop,double z) {
        if(drop<1e-8 && Math.abs(z)<1e-8) {p[hip]=p[knee]=p[ankle]=0;return;}
        double y=11-drop,d=Math.min(10.999999,Math.hypot(y,z));
        double bend=Math.acos(Math.max(-1,Math.min(1,(d*d-36-25)/60)));
        double a=Math.atan2(-z,y)+Math.acos(Math.max(-1,Math.min(1,(36+d*d-25)/(12*d))));
        p[hip]=a;p[knee]=-bend;p[ankle]=bend-a;
    }
}
