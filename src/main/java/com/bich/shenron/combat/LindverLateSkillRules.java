package com.bich.shenron.combat;

/** World-time and animation decisions for Lindver Skill 9-12. */
public final class LindverLateSkillRules {
    public static final int NONE=0, TRAP_STEP=1, BARRAGE_RISE=2, BARRAGE_HOVER=3,
            BARRAGE_DIVE=4, BARRAGE_LAND=5, IMPALE_RUSH=6, IMPALE_HOLD=7,
            IMPALE_THROW=8, AERIAL_ORBIT=9, AERIAL_DASH=10, AERIAL_SHOT=11, AERIAL_LAND=12;
    public static final int AERIAL_WORLD_TICKS=800;
    public static final int LANDING_START=776;
    private LindverLateSkillRules() {}
    public static boolean aerialExpired(long now,long start) { return now<start||now-start>=AERIAL_WORLD_TICKS; }
    public static boolean trapExpired(long now,long start) { return now<start||now-start>=120L; }
    public static boolean newWorldTick(long now,long previous) { return now>previous; }
    public static boolean shieldAllowsAerial(boolean standalone,boolean ownerAlive,boolean shield) {
        return standalone || (ownerAlive && shield);
    }
    public static boolean samePin(java.util.UUID caster,java.util.UUID pinOwner,int cast,int pinCast) {
        return caster != null && caster.equals(pinOwner) && cast == pinCast;
    }
    public static boolean landing(long elapsed) { return elapsed>=LANDING_START; }
    public static boolean holdHit(long held,boolean alreadyHit) { return held>=30&&held<60&&!alreadyHit; }
    public static boolean holdFinished(long held) { return held<0||held>=60; }
    public static boolean finite(double x,double y,double z) { return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z); }
    public static boolean crossed(double previous,double elapsed,double tick) { return Double.isFinite(previous)&&Double.isFinite(elapsed)&&previous<tick&&elapsed>=tick; }
    public static double smooth(double t) { t=Math.max(0,Math.min(1,t));return t*t*(3-2*t); }
}
