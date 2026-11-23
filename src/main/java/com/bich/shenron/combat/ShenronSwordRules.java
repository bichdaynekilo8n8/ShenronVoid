package com.bich.shenron.combat;

/** One timeline and unit convention for GIANT_SWORD and GIANT_SHADOW. */
public final class ShenronSwordRules {
    public static final int LOCK = 180;
    public static final int SWING = 184;
    public static final int IMPACT = 199;
    public static final int FADE_END = 231;
    public static final int END = 248;
    public static final double NATIVE_SCALE = 1.2D;
    // Void Sovereign Blade is centered on its authored grip at y=-6.
    public static final double TIP_PIXELS = 62.0D;
    public static final double REACH_PIXELS = 104.304D;
    public static final double WEAPON_SCALE = REACH_PIXELS / TIP_PIXELS;
    public static final float BLADE_ROLL_DEGREES = 90.0F;
    // After the grip-axis quarter turn, native X (tip half-width .35) is
    // the depth in the cutting plane. Native Z thickness no longer sets contact.
    public static final double TIP_HALF_DEPTH_PIXELS = .35D * WEAPON_SCALE;
    public static final double GRIP_SIDE_OFFSET_PIXELS = 1.5D;
    public static final double GRIP_DEPTH_OFFSET_PIXELS = 1.9D;
    public static final double RANGE = 30.0D;
    public static final double HEIGHT = 30.0D;
    public static final double HALF_ANGLE = 18.0D;
    private ShenronSwordRules() { }

    public static double smooth(double value) {
        double x=Math.max(0,Math.min(1,value));
        return x*x*x*(x*(x*6-15)+10);
    }
    public static double between(double time,double from,double to) { return smooth((time-from)/(to-from)); }
    /** Starts slowly, accelerates late, arrests at contact without crossing the floor. */
    public static double downstroke(double time) {
        double x=Math.max(0,Math.min(1,(time-SWING)/(IMPACT-SWING)));
        return x*x*x*(4-3*x);
    }
    public static double formation(double time) { return between(time,20,64); }
    public static double opacity(double time) { return 1-between(time,IMPACT+4,FADE_END); }
    public static double componentDamage(double targetHp,double bossHp,double multiplier) {
        if (!Double.isFinite(targetHp)||!Double.isFinite(bossHp)||!Double.isFinite(multiplier)
                || targetHp<0||bossHp<0||multiplier<=0) return 0;
        return Math.min(Float.MAX_VALUE,(1000+targetHp+bossHp)*multiplier);
    }
    public static boolean inSector(double dx,double dz,double minY,double maxY,
                                    double fx,double fz,double multiplier) {
        if (!Double.isFinite(dx)||!Double.isFinite(dz)||!Double.isFinite(minY)||!Double.isFinite(maxY)
                || !Double.isFinite(fx)||!Double.isFinite(fz)||!Double.isFinite(multiplier)||multiplier<=0) return false;
        double d=Math.hypot(dx,dz), f=Math.hypot(fx,fz);
        return f>1e-8 && d<=RANGE*multiplier && maxY>=-HEIGHT*multiplier && minY<=HEIGHT*multiplier
                && (d<.001||(dx*fx+dz*fz)/(d*f)>=Math.cos(Math.toRadians(HALF_ANGLE))-1e-12);
    }
}
