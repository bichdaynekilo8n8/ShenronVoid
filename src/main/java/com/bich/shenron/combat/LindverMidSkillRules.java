package com.bich.shenron.combat;

/** Skill 5-8 movement/timing math. Damage and selection weights stay in their systems. */
public final class LindverMidSkillRules {
    public static final int NONE=0, STORM_RISE=1, STORM_HOVER=2, FALL_CHARGE=3,
            FALL_RELEASE=4, DIVE_FLIGHT=5, DIVE_STRIKE=6, DIVE_LAND=7,
            CLAW_ONE=8, CLAW_TWO=9, CLAW_THREE=10, CLAW_POUNCE=11, CLAW_LAND=12;
    private LindverMidSkillRules() {}
    public static boolean finite(double x,double y,double z) {
        return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z);
    }
    public static boolean crossed(double previous,double elapsed,double tick) {
        return Double.isFinite(previous)&&Double.isFinite(elapsed)&&previous<tick&&elapsed>=tick;
    }
    public static double smooth(double t) { t=Math.max(0,Math.min(1,t));return t*t*(3-2*t); }
    public static double arcHeight(double height,double t) { return height*4*t*(1-t); }
    public static int arcSamples(double distance,double height) {
        return Math.min(80,Math.max(16,(int)Math.ceil((distance+2*height)/0.40D)));
    }
    public static double yaw(double dx,double dz) { return Math.toDegrees(Math.atan2(-dx,dz)); }
    public static boolean canLunge(double distance) { return Double.isFinite(distance)&&distance>2.05D; }
}
